#!/usr/bin/env python3
"""Parity and architecture verification tool for Passerelle KMP & iOS clients."""

from __future__ import annotations

import argparse
from dataclasses import dataclass, field
from pathlib import Path
import re
import sys
from typing import Callable

KOTLIN_THEME_REL = Path(
    "client/core/designsystem/src/commonMain/kotlin/fr/passerelle/client/core/designsystem/theme/PasserelleTheme.kt"
)
SWIFT_TOKENS_REL = Path(
    "ios/PasserelleKit/Sources/PasserelleDesignTokens/PasserelleDesignTokens.swift"
)
SWIFT_SOURCES_ROOTS = (
    Path("ios/PasserelleKit/Sources"),
    Path("ios/PasserelleApp/Sources"),
)
CORE_MODULES_NO_UI = frozenset(
    {
        "PasserelleDomain",
        "PasserelleData",
        "PasserelleDesignTokens",
        "PasserellePresentation",
    }
)


@dataclass(frozen=True)
class CheckResult:
    name: str
    passed: bool
    errors: list[str] = field(default_factory=list)


def _extract_balanced_block(text: str, marker_pattern: str) -> str | None:
    match = re.search(marker_pattern, text)
    if not match:
        return None
    open_char = match.group(1)
    close_char = ")" if open_char == "(" else "}"
    start_idx = match.end() - 1
    depth = 0
    for idx in range(start_idx, len(text)):
        ch = text[idx]
        if ch == open_char:
            depth += 1
        elif ch == close_char:
            depth -= 1
            if depth == 0:
                return text[start_idx + 1 : idx]
    return None


def _parse_kotlin_float_block(block: str, unit_suffix: str) -> dict[str, float]:
    pattern = re.compile(
        rf"(?:val\s+)?([A-Za-z0-9_]+)\s*=\s*(?:RoundedCornerShape\()?(\d+(?:\.\d+)?)\.{unit_suffix}"
    )
    return {m.group(1): float(m.group(2)) for m in pattern.finditer(block)}


def _parse_kotlin_colors(block: str) -> dict[str, str]:
    pattern = re.compile(r"([A-Za-z0-9_]+)\s*=\s*Color\(0xFF([0-9A-Fa-f]{6})\)")
    return {m.group(1): m.group(2).upper() for m in pattern.finditer(block)}


def _normalize_kotlin_font_weight(weight: str) -> str:
    mapping = {
        "Normal": "regular",
        "Medium": "medium",
        "SemiBold": "semibold",
        "Bold": "bold",
    }
    return mapping.get(weight, weight.lower())


def _parse_kotlin_typography(block: str) -> dict[str, tuple[float, float, str]]:
    pattern = re.compile(
        r"([A-Za-z0-9_]+)\s*=\s*TextStyle\(\s*"
        r"fontSize\s*=\s*(\d+(?:\.\d+)?)\.sp\s*,\s*"
        r"lineHeight\s*=\s*(\d+(?:\.\d+)?)\.sp\s*,\s*"
        r"fontWeight\s*=\s*FontWeight\.([A-Za-z0-9_]+)\s*,?\s*\)",
        re.DOTALL,
    )
    return {
        m.group(1): (
            float(m.group(2)),
            float(m.group(3)),
            _normalize_kotlin_font_weight(m.group(4)),
        )
        for m in pattern.finditer(block)
    }


def _parse_swift_float_block(block: str) -> dict[str, float]:
    pattern = re.compile(
        r"public\s+static\s+let\s+([A-Za-z0-9_]+)\s*:\s*Double\s*=\s*(\d+(?:\.\d+)?)"
    )
    return {m.group(1): float(m.group(2)) for m in pattern.finditer(block)}


def _parse_swift_colors(block: str) -> dict[str, str]:
    pattern = re.compile(
        r"([A-Za-z0-9_]+)\s*:\s*(?:PasserelleColorHex\.)?RGBHex\(value:\s*0x([0-9A-Fa-f]{6})\)"
    )
    return {m.group(1): m.group(2).upper() for m in pattern.finditer(block)}


def _parse_swift_typography(block: str) -> dict[str, tuple[float, float, str]]:
    pattern = re.compile(
        r"public\s+static\s+let\s+([A-Za-z0-9_]+)\s*=\s*PasserelleTextStyleToken\(\s*"
        r"fontSize\s*:\s*(\d+(?:\.\d+)?)\s*,\s*"
        r"lineHeight\s*:\s*(\d+(?:\.\d+)?)\s*,\s*"
        r"weight\s*:\s*\.([A-Za-z0-9_]+)\s*\)",
        re.DOTALL,
    )
    return {
        m.group(1): (float(m.group(2)), float(m.group(3)), m.group(4).lower())
        for m in pattern.finditer(block)
    }


def _compare_dicts(
    category: str,
    expected: dict[str, object],
    actual: dict[str, object],
    required_keys: set[str] | None = None,
) -> list[str]:
    errors: list[str] = []
    if not expected:
        errors.append(f"{category}: failed to parse expected tokens from Kotlin theme")
        return errors
    if not actual:
        errors.append(f"{category}: failed to parse actual tokens from Swift tokens")
        return errors

    keys_to_check = set(expected.keys())
    if required_keys is not None:
        missing_in_kotlin = sorted(required_keys - keys_to_check)
        if missing_in_kotlin:
            errors.append(
                f"{category}: missing expected keys in Kotlin source: {', '.join(missing_in_kotlin)}"
            )
        keys_to_check &= required_keys

    for key in sorted(keys_to_check):
        if key not in actual:
            errors.append(
                f"{category}.{key}: missing in Swift (expected {expected[key]!r})"
            )
        elif actual[key] != expected[key]:
            errors.append(
                f"{category}.{key}: mismatch — Kotlin={expected[key]!r}, Swift={actual[key]!r}"
            )

    if required_keys is None:
        extra = sorted(set(actual.keys()) - set(expected.keys()))
        for key in extra:
            errors.append(
                f"{category}.{key}: extra token in Swift not present in Kotlin ({actual[key]!r})"
            )
    return errors


def check_design_tokens(repo_root: Path) -> CheckResult:
    kotlin_path = repo_root / KOTLIN_THEME_REL
    swift_path = repo_root / SWIFT_TOKENS_REL
    errors: list[str] = []

    if not kotlin_path.is_file():
        return CheckResult(
            "design_tokens", False, [f"Missing Kotlin theme file: {kotlin_path}"]
        )
    if not swift_path.is_file():
        return CheckResult(
            "design_tokens", False, [f"Missing Swift tokens file: {swift_path}"]
        )

    kotlin_text = kotlin_path.read_text(encoding="utf-8")
    swift_text = swift_path.read_text(encoding="utf-8")

    # Spacing (all 6)
    k_spacing_block = _extract_balanced_block(kotlin_text, r"object\s+Spacing\s*(\{)")
    s_spacing_block = _extract_balanced_block(
        swift_text, r"enum\s+PasserelleSpacing[^{]*(\{)"
    )
    errors.extend(
        _compare_dicts(
            "Spacing",
            _parse_kotlin_float_block(k_spacing_block or "", "dp"),
            _parse_swift_float_block(s_spacing_block or ""),
        )
    )

    # Layout (maxContentWidth, maxFormWidth)
    k_layout_block = _extract_balanced_block(kotlin_text, r"object\s+Layout\s*(\{)")
    s_layout_block = _extract_balanced_block(
        swift_text, r"enum\s+PasserelleLayout[^{]*(\{)"
    )
    errors.extend(
        _compare_dicts(
            "Layout",
            _parse_kotlin_float_block(k_layout_block or "", "dp"),
            _parse_swift_float_block(s_layout_block or ""),
            required_keys={"maxContentWidth", "maxFormWidth"},
        )
    )

    # Shapes (all 5)
    k_shapes_block = _extract_balanced_block(
        kotlin_text, r"val\s+PasserelleShapes\s*=\s*Shapes\s*(\()"
    )
    s_shapes_block = _extract_balanced_block(
        swift_text, r"enum\s+PasserelleShapes[^{]*(\{)"
    )
    errors.extend(
        _compare_dicts(
            "Shapes",
            _parse_kotlin_float_block(k_shapes_block or "", "dp"),
            _parse_swift_float_block(s_shapes_block or ""),
        )
    )

    # LightColorScheme (all 35)
    k_light_block = _extract_balanced_block(
        kotlin_text, r"LightColorScheme\s*=\s*lightColorScheme\s*(\()"
    )
    s_light_block = _extract_balanced_block(
        swift_text, r"static\s+let\s+light\s*=\s*PasserelleColorPalette\s*(\()"
    )
    k_light = _parse_kotlin_colors(k_light_block or "")
    s_light = _parse_swift_colors(s_light_block or "")
    if len(k_light) != 35:
        errors.append(
            f"LightColorScheme: expected 35 color roles in Kotlin, found {len(k_light)}"
        )
    errors.extend(_compare_dicts("LightColorScheme", k_light, s_light))

    # DarkColorScheme (all 35)
    k_dark_block = _extract_balanced_block(
        kotlin_text, r"DarkColorScheme\s*=\s*darkColorScheme\s*(\()"
    )
    s_dark_block = _extract_balanced_block(
        swift_text, r"static\s+let\s+dark\s*=\s*PasserelleColorPalette\s*(\()"
    )
    k_dark = _parse_kotlin_colors(k_dark_block or "")
    s_dark = _parse_swift_colors(s_dark_block or "")
    if len(k_dark) != 35:
        errors.append(
            f"DarkColorScheme: expected 35 color roles in Kotlin, found {len(k_dark)}"
        )
    errors.extend(_compare_dicts("DarkColorScheme", k_dark, s_dark))

    # Typography (all 12)
    k_typo_block = _extract_balanced_block(
        kotlin_text, r"val\s+PasserelleTypography\s*=\s*Typography\s*(\()"
    )
    s_typo_block = _extract_balanced_block(
        swift_text, r"enum\s+PasserelleTypography[^{]*(\{)"
    )
    k_typo = _parse_kotlin_typography(k_typo_block or "")
    s_typo = _parse_swift_typography(s_typo_block or "")
    if len(k_typo) != 12:
        errors.append(
            f"Typography: expected 12 styles in Kotlin, found {len(k_typo)}"
        )
    errors.extend(_compare_dicts("Typography", k_typo, s_typo))

    return CheckResult("design_tokens", not errors, errors)


def check_swift_architecture(repo_root: Path) -> CheckResult:
    errors: list[str] = []
    swift_files: list[Path] = []
    for rel_root in SWIFT_SOURCES_ROOTS:
        root_dir = repo_root / rel_root
        if root_dir.is_dir():
            swift_files.extend(sorted(root_dir.rglob("*.swift")))

    ui_import_re = re.compile(r"^\s*import\s+(SwiftUI|UIKit)\b", re.MULTILINE)
    hex_literal_re = re.compile(r"0x[0-9A-Fa-f]{6}\b")
    force_op_re = re.compile(r"\b(try!|as!)")

    for file_path in swift_files:
        rel_path = file_path.relative_to(repo_root)
        parts = rel_path.parts
        text = file_path.read_text(encoding="utf-8")

        # Identify module name under Sources/<ModuleName>/...
        module_name: str | None = None
        if "Sources" in parts:
            src_idx = parts.index("Sources")
            if src_idx + 1 < len(parts):
                module_name = parts[src_idx + 1]

        if module_name in CORE_MODULES_NO_UI:
            for match in ui_import_re.finditer(text):
                errors.append(
                    f"{rel_path}: forbidden 'import {match.group(1)}' in core module {module_name}"
                )

        if module_name != "PasserelleDesignTokens":
            for match in hex_literal_re.finditer(text):
                errors.append(
                    f"{rel_path}: hardcoded hex color literal {match.group(0)} outside PasserelleDesignTokens"
                )

        for match in force_op_re.finditer(text):
            errors.append(
                f"{rel_path}: forbidden force operator '{match.group(1)}' in production Swift code"
            )

    return CheckResult("swift_architecture", not errors, errors)


CHECKS: dict[str, Callable[[Path], CheckResult]] = {
    "design_tokens": check_design_tokens,
    "swift_architecture": check_swift_architecture,
}


def run_checks(
    repo_root: Path, selected_checks: list[str] | None = None
) -> list[CheckResult]:
    names = selected_checks if selected_checks is not None else list(CHECKS.keys())
    results: list[CheckResult] = []
    for name in names:
        check_fn = CHECKS.get(name)
        if check_fn is None:
            results.append(
                CheckResult(name, False, [f"Unknown parity check: '{name}'"])
            )
        else:
            results.append(check_fn(repo_root))
    return results


def _parse_checks_arg(raw_checks: list[str] | None) -> list[str] | None:
    if not raw_checks:
        return None
    parsed: list[str] = []
    for item in raw_checks:
        for part in item.split(","):
            stripped = part.strip()
            if stripped:
                parsed.append(stripped)
    return parsed or None


def main(argv: list[str] | None = None) -> int:
    default_root = Path(__file__).resolve().parent.parent.parent
    parser = argparse.ArgumentParser(
        description="Verify parity and clean architecture rules between Passerelle clients."
    )
    parser.add_argument(
        "--repo-root",
        type=Path,
        default=default_root,
        help="Path to repository root (defaults to auto-detected root).",
    )
    parser.add_argument(
        "--checks",
        nargs="+",
        default=None,
        help=f"Subset of checks to run ({', '.join(CHECKS.keys())}).",
    )
    args = parser.parse_args(argv)
    selected = _parse_checks_arg(args.checks)
    results = run_checks(args.repo_root.resolve(), selected)

    all_passed = True
    for result in results:
        status = "PASS" if result.passed else "FAIL"
        print(f"[{status}] {result.name}")
        for error in result.errors:
            print(f"  - {error}")
        if not result.passed:
            all_passed = False

    return 0 if all_passed else 1


if __name__ == "__main__":
    sys.exit(main())
