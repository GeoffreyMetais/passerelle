#!/usr/bin/env python3
"""Parity and architecture verification tool for Passerelle KMP & iOS clients."""

from __future__ import annotations

import argparse
from dataclasses import dataclass, field
from pathlib import Path
import re
import sys
from typing import Callable
import xml.etree.ElementTree as ET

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
KOTLIN_DOMAIN_DIR_REL = Path(
    "client/core/domain/src/commonMain/kotlin/fr/passerelle/client/core/domain"
)
KOTLIN_PLATFORM_CONTRACTS_REL = Path(
    "client/core/platform/src/commonMain/kotlin/fr/passerelle/client/core/platform/PlatformContracts.kt"
)
SWIFT_DOMAIN_DIR_REL = Path("ios/PasserelleKit/Sources/PasserelleDomain")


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


def _screaming_snake_to_camel(name: str) -> str:
    parts = [p.lower() for p in name.split("_") if p]
    if not parts:
        return ""
    return parts[0] + "".join(part.capitalize() for part in parts[1:])


def _pascal_to_camel(name: str) -> str:
    if not name:
        return ""
    return name[0].lower() + name[1:]


def _parse_kotlin_app_errors(text: str) -> set[str]:
    block = _extract_balanced_block(text, r"sealed\s+class\s+AppError\s*(\{)")
    if not block:
        return set()
    pattern = re.compile(r"\bdata\s+(?:object|class)\s+([A-Za-z0-9_]+)\b")
    return {_pascal_to_camel(m.group(1)) for m in pattern.finditer(block)}


def _parse_swift_app_errors(text: str) -> set[str]:
    block = _extract_balanced_block(text, r"public\s+enum\s+AppError\b[^{]*(\{)")
    if not block:
        return set()
    cases_section = re.split(r"\bpublic\s+var\b", block, maxsplit=1)[0]
    pattern = re.compile(r"^\s*case\s+([A-Za-z0-9_]+)\b", re.MULTILINE)
    return {m.group(1) for m in pattern.finditer(cases_section)}


def _parse_kotlin_string_enum(text: str, enum_name: str) -> dict[str, str]:
    block = _extract_balanced_block(text, rf"enum\s+class\s+{enum_name}\b[^{{]*(\{{)")
    if not block:
        return {}
    entries_section = block.split(";", 1)[0]
    pattern = re.compile(r'\b([A-Z0-9_]+)\s*\(\s*"([^"]+)"\s*\)')
    return {
        _screaming_snake_to_camel(m.group(1)): m.group(2)
        for m in pattern.finditer(entries_section)
    }


def _parse_kotlin_bare_enum(text: str, enum_name: str) -> dict[str, str]:
    block = _extract_balanced_block(text, rf"enum\s+class\s+{enum_name}\b[^{{]*(\{{)")
    if not block:
        return {}
    entries_section = block.split(";", 1)[0]
    pattern = re.compile(r"^\s*([A-Z0-9_]+)\s*,?\s*$", re.MULTILINE)
    return {
        _screaming_snake_to_camel(m.group(1)): m.group(1).lower()
        for m in pattern.finditer(entries_section)
    }


def _parse_swift_string_enum(text: str, enum_name: str) -> dict[str, str]:
    block = _extract_balanced_block(text, rf"public\s+enum\s+{enum_name}\b[^{{]*(\{{)")
    if not block:
        return {}
    pattern = re.compile(r'^\s*case\s+([A-Za-z0-9_]+)\s*=\s*"([^"]+)"', re.MULTILINE)
    return {m.group(1): m.group(2) for m in pattern.finditer(block)}


def _eval_long_product(expr: str) -> int | None:
    parts = [p.strip() for p in expr.split("*")]
    if not parts:
        return None
    total = 1
    for part in parts:
        cleaned = part.rstrip("lL").replace("_", "")
        if not cleaned.isdigit():
            return None
        total *= int(cleaned)
    return total


def _parse_kotlin_file_size_unit(text: str) -> dict[str, int]:
    block = _extract_balanced_block(text, r"enum\s+class\s+FileSizeUnit\b[^{]*(\{)")
    if not block:
        return {}
    entries_section = block.split(";", 1)[0]
    pattern = re.compile(r"\b([A-Z0-9_]+)\s*\(\s*([^)]+?)\s*\)")
    result: dict[str, int] = {}
    for m in pattern.finditer(entries_section):
        value = _eval_long_product(m.group(2))
        if value is not None:
            result[_screaming_snake_to_camel(m.group(1))] = value
    return result


def _parse_swift_file_size_unit(text: str) -> dict[str, int]:
    block = _extract_balanced_block(text, r"public\s+enum\s+FileSizeUnit\b[^{]*(\{)")
    if not block:
        return {}
    pattern = re.compile(r"^\s*case\s+([A-Za-z0-9_]+)\s*=\s*([0-9_]+)", re.MULTILINE)
    return {
        m.group(1): int(m.group(2).replace("_", ""))
        for m in pattern.finditer(block)
    }


def _parse_kotlin_audit_events(text: str) -> list[str]:
    block = _extract_balanced_block(
        text, r"KNOWN_AUDIT_EVENT_TYPES\s*:\s*List<String>\s*=\s*listOf\s*(\()"
    )
    if not block:
        return []
    return re.findall(r'"([^"]+)"', block)


def _parse_swift_audit_events(text: str) -> list[str]:
    block = _extract_balanced_block(text, r"public\s+enum\s+KnownAuditEventTypes\b[^{]*(\{)")
    if not block:
        return []
    array_match = re.search(r"all\s*:\s*\[String\]\s*=\s*\[(.*?)\]", block, re.DOTALL)
    if not array_match:
        return []
    return re.findall(r'"([^"]+)"', array_match.group(1))


def check_domain_parity(repo_root: Path) -> CheckResult:
    k_domain = repo_root / KOTLIN_DOMAIN_DIR_REL
    k_platform = repo_root / KOTLIN_PLATFORM_CONTRACTS_REL
    s_domain = repo_root / SWIFT_DOMAIN_DIR_REL
    errors: list[str] = []

    if not k_domain.is_dir():
        return CheckResult("domain_parity", False, [f"Missing Kotlin domain dir: {k_domain}"])
    if not k_platform.is_file():
        return CheckResult("domain_parity", False, [f"Missing Kotlin platform file: {k_platform}"])
    if not s_domain.is_dir():
        return CheckResult("domain_parity", False, [f"Missing Swift domain dir: {s_domain}"])

    k_app_error_path = k_domain / "error/AppError.kt"
    s_app_error_path = s_domain / "Error/AppError.swift"
    if not k_app_error_path.is_file():
        errors.append(f"Missing Kotlin AppError file: {k_app_error_path}")
    elif not s_app_error_path.is_file():
        errors.append(f"Missing Swift AppError file: {s_app_error_path}")
    else:
        k_cases = _parse_kotlin_app_errors(k_app_error_path.read_text(encoding="utf-8"))
        s_cases = _parse_swift_app_errors(s_app_error_path.read_text(encoding="utf-8"))
        if not k_cases:
            errors.append("AppError: failed to parse cases from Kotlin AppError.kt")
        elif not s_cases:
            errors.append("AppError: failed to parse cases from Swift AppError.swift")
        else:
            for case_name in sorted(k_cases - s_cases):
                errors.append(f"AppError.{case_name}: missing in Swift AppError.swift")
            for case_name in sorted(s_cases - k_cases):
                errors.append(f"AppError.{case_name}: extra case in Swift not present in Kotlin")

    k_models_text = (k_domain / "model/Models.kt").read_text(encoding="utf-8") if (k_domain / "model/Models.kt").is_file() else ""
    k_2fa_text = (k_domain / "model/TwoFactorModels.kt").read_text(encoding="utf-8") if (k_domain / "model/TwoFactorModels.kt").is_file() else ""
    k_admin_text = (k_domain / "model/AdminOpsModels.kt").read_text(encoding="utf-8") if (k_domain / "model/AdminOpsModels.kt").is_file() else ""
    k_token_text = (k_domain / "model/ApiTokenModels.kt").read_text(encoding="utf-8") if (k_domain / "model/ApiTokenModels.kt").is_file() else ""
    k_platform_text = k_platform.read_text(encoding="utf-8")
    k_size_text = (k_domain / "model/FileSizeUnit.kt").read_text(encoding="utf-8") if (k_domain / "model/FileSizeUnit.kt").is_file() else ""

    s_core_text = (s_domain / "Model/CoreModels.swift").read_text(encoding="utf-8") if (s_domain / "Model/CoreModels.swift").is_file() else ""
    s_2fa_text = (s_domain / "Model/TwoFactorModels.swift").read_text(encoding="utf-8") if (s_domain / "Model/TwoFactorModels.swift").is_file() else ""
    s_admin_text = (s_domain / "Model/AdminOpsModels.swift").read_text(encoding="utf-8") if (s_domain / "Model/AdminOpsModels.swift").is_file() else ""
    s_token_text = (s_domain / "Model/ApiTokenModels.swift").read_text(encoding="utf-8") if (s_domain / "Model/ApiTokenModels.swift").is_file() else ""
    s_platform_text = (s_domain / "Model/PlatformModels.swift").read_text(encoding="utf-8") if (s_domain / "Model/PlatformModels.swift").is_file() else ""
    s_size_text = (s_domain / "Model/FileSizeUnit.swift").read_text(encoding="utf-8") if (s_domain / "Model/FileSizeUnit.swift").is_file() else ""

    string_enum_specs = [
        ("UserRole", k_models_text, s_core_text, False),
        ("SortOption", k_models_text, s_core_text, False),
        ("SortDirection", k_models_text, s_core_text, False),
        ("FileCategory", k_models_text, s_core_text, False),
        ("ShareKind", k_models_text, s_core_text, False),
        ("EncryptionMode", k_models_text, s_core_text, False),
        ("TwoFactorMethod", k_2fa_text, s_2fa_text, False),
        ("WebhookPreset", k_admin_text, s_admin_text, False),
        ("ApiTokenScope", k_token_text, s_token_text, False),
        ("ThemeMode", k_platform_text, s_platform_text, True),
    ]
    for enum_name, k_text, s_text, is_bare in string_enum_specs:
        expected = (
            _parse_kotlin_bare_enum(k_text, enum_name)
            if is_bare
            else _parse_kotlin_string_enum(k_text, enum_name)
        )
        actual = _parse_swift_string_enum(s_text, enum_name)
        errors.extend(_compare_dicts(enum_name, expected, actual))

    errors.extend(
        _compare_dicts(
            "FileSizeUnit",
            _parse_kotlin_file_size_unit(k_size_text),
            _parse_swift_file_size_unit(s_size_text),
        )
    )

    k_audit_events = _parse_kotlin_audit_events(k_admin_text)
    s_audit_events = _parse_swift_audit_events(s_admin_text)
    if not k_audit_events:
        errors.append("KnownAuditEventTypes: failed to parse entries from Kotlin AdminOpsModels.kt")
    elif not s_audit_events:
        errors.append("KnownAuditEventTypes: failed to parse entries from Swift AdminOpsModels.swift")
    else:
        for evt in k_audit_events:
            if evt not in s_audit_events:
                errors.append(f"KnownAuditEventTypes: missing '{evt}' in Swift")
        for evt in s_audit_events:
            if evt not in k_audit_events:
                errors.append(f"KnownAuditEventTypes: extra '{evt}' in Swift")

    return CheckResult("domain_parity", not errors, errors)


KOTLIN_DATA_REPO_DIR_REL = Path(
    "client/core/data/src/commonMain/kotlin/fr/passerelle/client/core/data/repository"
)
KOTLIN_HTTP_CLIENT_FACTORY_REL = Path(
    "client/core/data/src/commonMain/kotlin/fr/passerelle/client/core/data/remote/HttpClientFactory.kt"
)
API_CONTRACT_DOC_REL = Path("docs/API_CONTRACT.md")
SWIFT_API_ENDPOINTS_REL = Path(
    "ios/PasserelleKit/Sources/PasserelleData/Remote/APIEndpoints.swift"
)
SWIFT_API_CLIENT_REL = Path(
    "ios/PasserelleKit/Sources/PasserelleData/Remote/PasserelleAPIClient.swift"
)


def _normalize_kotlin_route(route: str) -> str:
    return re.sub(r"\$(?:\{[^}]+\}|[A-Za-z0-9_]+)", "{id}", route)


def _normalize_swift_route(route: str) -> str:
    result: list[str] = []
    i = 0
    while i < len(route):
        if route[i : i + 2] == "\\(":
            depth = 1
            j = i + 2
            while j < len(route) and depth > 0:
                if route[j] == "(":
                    depth += 1
                elif route[j] == ")":
                    depth -= 1
                j += 1
            result.append("{id}")
            i = j
        else:
            result.append(route[i])
            i += 1
    return "".join(result)


def _extract_kotlin_api_routes(repo_root: Path) -> set[str]:
    routes: set[str] = set()
    kt_files: list[Path] = []
    repo_dir = repo_root / KOTLIN_DATA_REPO_DIR_REL
    if repo_dir.is_dir():
        kt_files.extend(sorted(repo_dir.rglob("*.kt")))
    http_factory = repo_root / KOTLIN_HTTP_CLIENT_FACTORY_REL
    if http_factory.is_file():
        kt_files.append(http_factory)

    route_re = re.compile(r'"\$[A-Za-z0-9_]+(/api/v1/[^"]+)"')
    for kt_file in kt_files:
        text = kt_file.read_text(encoding="utf-8")
        for match in route_re.finditer(text):
            routes.add(_normalize_kotlin_route(match.group(1)))
    return routes


def _extract_swift_api_routes(endpoints_path: Path) -> set[str]:
    text = endpoints_path.read_text(encoding="utf-8")
    route_re = re.compile(r'"(/api/v1/[^"]+)"')
    return {_normalize_swift_route(match.group(1)) for match in route_re.finditer(text)}


def _extract_kotlin_error_codes(http_factory_path: Path) -> set[str]:
    text = http_factory_path.read_text(encoding="utf-8")
    block = _extract_balanced_block(text, r"when\s*\(\s*dto\.code\s*\)\s*(\{)")
    if not block:
        return set()
    return set(re.findall(r'"([A-Z0-9_]+)"\s*->', block))


def _extract_contract_error_codes(contract_path: Path) -> set[str]:
    if not contract_path.is_file():
        return set()
    text = contract_path.read_text(encoding="utf-8")
    match = re.search(r"Standard codes:\s*([^\n]+)", text)
    if not match:
        return set()
    return set(re.findall(r"`([A-Z0-9_]+)`", match.group(1)))


def _extract_swift_error_codes(api_client_path: Path) -> set[str]:
    text = api_client_path.read_text(encoding="utf-8")
    block = _extract_balanced_block(text, r"switch\s+dto\.code\s*(\{)")
    if not block:
        return set()
    return set(re.findall(r'case\s+"([A-Z0-9_]+)"\s*:', block))


def check_api_contract_parity(repo_root: Path) -> CheckResult:
    errors: list[str] = []
    repo_dir = repo_root / KOTLIN_DATA_REPO_DIR_REL
    http_factory = repo_root / KOTLIN_HTTP_CLIENT_FACTORY_REL
    swift_endpoints = repo_root / SWIFT_API_ENDPOINTS_REL
    swift_client = repo_root / SWIFT_API_CLIENT_REL
    contract_doc = repo_root / API_CONTRACT_DOC_REL

    if not repo_dir.is_dir():
        return CheckResult("api_contract_parity", False, [f"Missing Kotlin repository dir: {repo_dir}"])
    if not http_factory.is_file():
        return CheckResult("api_contract_parity", False, [f"Missing Kotlin HttpClientFactory: {http_factory}"])
    if not swift_endpoints.is_file():
        return CheckResult("api_contract_parity", False, [f"Missing Swift APIEndpoints: {swift_endpoints}"])
    if not swift_client.is_file():
        return CheckResult("api_contract_parity", False, [f"Missing Swift PasserelleAPIClient: {swift_client}"])

    k_routes = _extract_kotlin_api_routes(repo_root)
    s_routes = _extract_swift_api_routes(swift_endpoints)
    if not k_routes:
        errors.append("API routes: failed to parse any /api/v1/ routes from Kotlin repositories")
    elif not s_routes:
        errors.append("API routes: failed to parse any /api/v1/ routes from Swift APIEndpoints.swift")
    else:
        for route in sorted(k_routes - s_routes):
            errors.append(f"API route '{route}' from KMP is missing in Swift APIEndpoints.swift")

    if '"/health"' not in swift_endpoints.read_text(encoding="utf-8"):
        errors.append("API route '/health' is missing in Swift APIEndpoints.swift")

    k_codes = _extract_kotlin_error_codes(http_factory)
    doc_codes = _extract_contract_error_codes(contract_doc)
    expected_codes = k_codes | doc_codes
    s_codes = _extract_swift_error_codes(swift_client)

    if not expected_codes:
        errors.append("API error codes: failed to parse expected error codes from Kotlin/API_CONTRACT")
    elif not s_codes:
        errors.append("API error codes: failed to parse mapped error codes from Swift PasserelleAPIClient.swift")
    else:
        for code in sorted(expected_codes - s_codes):
            errors.append(f"API error code '{code}' is missing in Swift PasserelleAPIClient.swift")

    return CheckResult("api_contract_parity", not errors, errors)


KOTLIN_FR_STRINGS_REL = Path(
    "client/core/designsystem/src/commonMain/composeResources/values/strings.xml"
)
KOTLIN_EN_STRINGS_REL = Path(
    "client/core/designsystem/src/commonMain/composeResources/values-en/strings.xml"
)
SWIFT_FR_STRINGS_REL = Path(
    "ios/PasserelleKit/Sources/PasserellePresentation/Resources/fr.lproj/Localizable.strings"
)
SWIFT_EN_STRINGS_REL = Path(
    "ios/PasserelleKit/Sources/PasserellePresentation/Resources/en.lproj/Localizable.strings"
)
KOTLIN_UI_ERROR_REL = Path(
    "client/core/designsystem/src/commonMain/kotlin/fr/passerelle/client/core/designsystem/error/UiError.kt"
)
SWIFT_UI_ERROR_REL = Path(
    "ios/PasserelleKit/Sources/PasserellePresentation/Error/UiError.swift"
)


def _parse_android_strings_xml(xml_path: Path) -> tuple[dict[str, str], list[str]]:
    errors: list[str] = []
    entries: dict[str, str] = {}
    try:
        root = ET.parse(xml_path).getroot()
    except ET.ParseError as exc:
        return {}, [f"{xml_path}: invalid XML ({exc})"]
    for el in root.findall("string"):
        name = el.attrib.get("name")
        if not name:
            errors.append(f"{xml_path}: <string> element missing 'name' attribute")
            continue
        if name in entries:
            errors.append(f"{xml_path}: duplicate string key '{name}'")
        entries[name] = el.text or ""
    return entries, errors


def _parse_apple_strings_file(strings_path: Path) -> tuple[dict[str, str], list[str]]:
    text = strings_path.read_text(encoding="utf-8")
    errors: list[str] = []
    entries: dict[str, str] = {}
    n = len(text)
    i = 0

    def skip_ws_and_comments() -> bool:
        nonlocal i
        while i < n:
            if text[i].isspace():
                i += 1
                continue
            if text[i : i + 2] == "/*":
                end = text.find("*/", i + 2)
                if end == -1:
                    errors.append(f"{strings_path}: unterminated /* comment")
                    i = n
                    return False
                i = end + 2
                continue
            if text[i : i + 2] == "//":
                end = text.find("\n", i + 2)
                i = n if end == -1 else end + 1
                continue
            break
        return True

    def read_quoted(context: str) -> str | None:
        nonlocal i
        if i >= n or text[i] != '"':
            errors.append(f"{strings_path}: expected opening quote for {context} at offset {i}")
            return None
        i += 1
        buf: list[str] = []
        while i < n:
            ch = text[i]
            if ch == '"':
                i += 1
                return "".join(buf)
            if ch == "\\":
                if i + 1 >= n:
                    errors.append(f"{strings_path}: trailing backslash in {context}")
                    return None
                nxt = text[i + 1]
                if nxt == "n":
                    buf.append("\n")
                elif nxt == "t":
                    buf.append("\t")
                elif nxt == "r":
                    buf.append("\r")
                else:
                    buf.append(nxt)
                i += 2
                continue
            if ch == "\n":
                errors.append(f"{strings_path}: unterminated string literal for {context}")
                return None
            buf.append(ch)
            i += 1
        errors.append(f"{strings_path}: unterminated string literal for {context}")
        return None

    while i < n:
        if not skip_ws_and_comments():
            break
        if i >= n:
            break
        key = read_quoted("key")
        if key is None:
            break
        if not skip_ws_and_comments():
            break
        if i >= n or text[i] != "=":
            errors.append(f"{strings_path}: expected '=' after key '{key}'")
            break
        i += 1
        if not skip_ws_and_comments():
            break
        val = read_quoted(f"value for '{key}'")
        if val is None:
            break
        if not skip_ws_and_comments():
            break
        if i >= n or text[i] != ";":
            errors.append(f"{strings_path}: expected ';' after value for key '{key}'")
            break
        i += 1
        if key in entries:
            errors.append(f"{strings_path}: duplicate key '{key}'")
        entries[key] = val

    return entries, errors


def check_localization_parity(repo_root: Path) -> CheckResult:
    k_fr_path = repo_root / KOTLIN_FR_STRINGS_REL
    k_en_path = repo_root / KOTLIN_EN_STRINGS_REL
    s_fr_path = repo_root / SWIFT_FR_STRINGS_REL
    s_en_path = repo_root / SWIFT_EN_STRINGS_REL
    errors: list[str] = []

    for label, path in (
        ("Kotlin FR strings.xml", k_fr_path),
        ("Kotlin EN strings.xml", k_en_path),
        ("Swift FR Localizable.strings", s_fr_path),
        ("Swift EN Localizable.strings", s_en_path),
    ):
        if not path.is_file():
            return CheckResult("localization_parity", False, [f"Missing {label}: {path}"])

    k_fr, k_fr_errs = _parse_android_strings_xml(k_fr_path)
    k_en, k_en_errs = _parse_android_strings_xml(k_en_path)
    s_fr, s_fr_errs = _parse_apple_strings_file(s_fr_path)
    s_en, s_en_errs = _parse_apple_strings_file(s_en_path)
    errors.extend(k_fr_errs)
    errors.extend(k_en_errs)
    errors.extend(s_fr_errs)
    errors.extend(s_en_errs)

    if not k_fr:
        errors.append("localization_parity: failed to parse keys from Kotlin FR strings.xml")
    if not k_en:
        errors.append("localization_parity: failed to parse keys from Kotlin EN strings.xml")
    if not s_fr:
        errors.append("localization_parity: failed to parse keys from Swift FR Localizable.strings")
    if not s_en:
        errors.append("localization_parity: failed to parse keys from Swift EN Localizable.strings")

    k_fr_keys = set(k_fr.keys())
    k_en_keys = set(k_en.keys())
    s_fr_keys = set(s_fr.keys())
    s_en_keys = set(s_en.keys())

    for key in sorted(k_fr_keys - k_en_keys):
        errors.append(f"localization.en_xml.{key}: present in values/strings.xml but missing in values-en/strings.xml")
    for key in sorted(k_en_keys - k_fr_keys):
        errors.append(f"localization.fr_xml.{key}: present in values-en/strings.xml but missing in values/strings.xml")

    for key in sorted(k_fr_keys - s_fr_keys):
        errors.append(f"localization.fr.{key}: missing in Swift fr.lproj/Localizable.strings")
    for key in sorted(s_fr_keys - k_fr_keys):
        errors.append(f"localization.fr.{key}: orphan key in Swift fr.lproj/Localizable.strings")

    for key in sorted(k_en_keys - s_en_keys):
        errors.append(f"localization.en.{key}: missing in Swift en.lproj/Localizable.strings")
    for key in sorted(s_en_keys - k_en_keys):
        errors.append(f"localization.en.{key}: orphan key in Swift en.lproj/Localizable.strings")

    # Ensure Android format specifiers were converted to Apple format specifiers
    unconverted_re = re.compile(r"%(?:\d+\$)?(?:s|d)\b")
    for lang, table in (("fr", s_fr), ("en", s_en)):
        for key, value in sorted(table.items()):
            if unconverted_re.search(value):
                errors.append(
                    f"localization.{lang}.{key}: unconverted Android format specifier in '{value}'"
                )

    return CheckResult("localization_parity", not errors, errors)


def _parse_kotlin_error_message_keys(text: str) -> dict[str, str]:
    enum_block = _extract_balanced_block(text, r"enum\s+class\s+ErrorMessageKey\s*(\{)")
    if not enum_block:
        return {}
    case_names = re.findall(r"^\s*([A-Z0-9_]+)\s*,?\s*$", enum_block, re.MULTILINE)
    resolve_block = _extract_balanced_block(text, r"fun\s+UiError\.resolveMessage\(\)\s*:\s*String\s*=\s*when\s*\(\s*key\s*\)\s*(\{)")
    res_map: dict[str, str] = {}
    if resolve_block:
        for match in re.finditer(
            r"ErrorMessageKey\.([A-Z0-9_]+)\s*->\s*stringResource\(\s*Res\.string\.([a-z0-9_]+)",
            resolve_block,
        ):
            res_map[match.group(1)] = match.group(2)

    return {
        _screaming_snake_to_camel(name): res_map.get(name, "")
        for name in case_names
    }


def check_ui_error_parity(repo_root: Path) -> CheckResult:
    k_path = repo_root / KOTLIN_UI_ERROR_REL
    s_path = repo_root / SWIFT_UI_ERROR_REL
    errors: list[str] = []

    if not k_path.is_file():
        return CheckResult("ui_error_parity", False, [f"Missing Kotlin UiError.kt: {k_path}"])
    if not s_path.is_file():
        return CheckResult("ui_error_parity", False, [f"Missing Swift UiError.swift: {s_path}"])

    k_keys = _parse_kotlin_error_message_keys(k_path.read_text(encoding="utf-8"))
    s_keys = _parse_swift_string_enum(s_path.read_text(encoding="utf-8"), "ErrorMessageKey")

    errors.extend(_compare_dicts("ErrorMessageKey", k_keys, s_keys))

    s_fr_path = repo_root / SWIFT_FR_STRINGS_REL
    s_en_path = repo_root / SWIFT_EN_STRINGS_REL
    if s_fr_path.is_file() and s_en_path.is_file():
        s_fr, _ = _parse_apple_strings_file(s_fr_path)
        s_en, _ = _parse_apple_strings_file(s_en_path)
        for case_name, l10n_key in sorted(s_keys.items()):
            if l10n_key not in s_fr:
                errors.append(f"ErrorMessageKey.{case_name}: missing localization key '{l10n_key}' in fr.lproj/Localizable.strings")
            if l10n_key not in s_en:
                errors.append(f"ErrorMessageKey.{case_name}: missing localization key '{l10n_key}' in en.lproj/Localizable.strings")

    return CheckResult("ui_error_parity", not errors, errors)


KOTLIN_AUTH_CONTRACT_REL = Path(
    "client/feature/auth/src/commonMain/kotlin/fr/passerelle/client/feature/auth/presentation/AuthContract.kt"
)
KOTLIN_FILES_CONTRACT_REL = Path(
    "client/feature/files/src/commonMain/kotlin/fr/passerelle/client/feature/files/presentation/FilesContract.kt"
)
KOTLIN_SHARES_CONTRACT_REL = Path(
    "client/feature/shares/src/commonMain/kotlin/fr/passerelle/client/feature/shares/presentation/SharesContract.kt"
)
KOTLIN_SETTINGS_CONTRACT_REL = Path(
    "client/feature/settings/src/commonMain/kotlin/fr/passerelle/client/feature/settings/presentation/SettingsContract.kt"
)

SWIFT_AUTH_CONTRACT_REL = Path(
    "ios/PasserelleKit/Sources/PasserellePresentation/Auth/AuthContract.swift"
)
SWIFT_FILES_CONTRACT_REL = Path(
    "ios/PasserelleKit/Sources/PasserellePresentation/Files/FilesContract.swift"
)
SWIFT_SHARES_CONTRACT_REL = Path(
    "ios/PasserelleKit/Sources/PasserellePresentation/Shares/SharesContract.swift"
)
SWIFT_SETTINGS_CONTRACT_REL = Path(
    "ios/PasserelleKit/Sources/PasserellePresentation/Settings/SettingsContract.swift"
)


def _parse_kotlin_bare_enum_names(text: str, enum_name: str) -> dict[str, str]:
    block = _extract_balanced_block(text, rf"enum\s+class\s+{enum_name}\b[^{{]*(\{{)")
    if not block:
        return {}
    entries_section = block.split(";", 1)[0]
    pattern = re.compile(r"^\s*([A-Z0-9_]+)\s*,?\s*$", re.MULTILINE)
    return {
        _screaming_snake_to_camel(m.group(1)): _screaming_snake_to_camel(m.group(1))
        for m in pattern.finditer(entries_section)
    }


def _parse_swift_bare_enum_names(text: str, enum_name: str) -> dict[str, str]:
    block = _extract_balanced_block(text, rf"public\s+enum\s+{enum_name}\b[^{{]*(\{{)")
    if not block:
        return {}
    pattern = re.compile(r"^\s*case\s+([A-Za-z0-9_]+)\b", re.MULTILINE)
    return {m.group(1): m.group(1) for m in pattern.finditer(block)}


def _parse_kotlin_nullable_int_enum(text: str, enum_name: str) -> dict[str, int | None]:
    block = _extract_balanced_block(text, rf"enum\s+class\s+{enum_name}\b[^{{]*(\{{)")
    if not block:
        return {}
    entries_section = block.split(";", 1)[0]
    pattern = re.compile(r"\b([A-Z0-9_]+)\s*\(\s*(null|[0-9_]+[lL]?)\s*\)")
    result: dict[str, int | None] = {}
    for m in pattern.finditer(entries_section):
        raw = m.group(2).strip()
        if raw == "null":
            val: int | None = None
        else:
            val = int(raw.rstrip("lL").replace("_", ""))
        result[_screaming_snake_to_camel(m.group(1))] = val
    return result


def _parse_swift_nullable_int_enum(
    text: str, enum_name: str, property_name: str
) -> dict[str, int | None]:
    block = _extract_balanced_block(text, rf"public\s+enum\s+{enum_name}\b[^{{]*(\{{)")
    if not block:
        return {}
    cases = re.findall(r"^\s*case\s+([A-Za-z0-9_]+)\b", block, re.MULTILINE)
    prop_block = _extract_balanced_block(
        block, rf"public\s+var\s+{property_name}\s*:\s*(?:Int64|Int)\?\s*(\{{)"
    )
    if not prop_block:
        return {}
    switch_block = _extract_balanced_block(prop_block, r"switch\s+self\s*(\{)")
    if not switch_block:
        return {}
    mapping: dict[str, int | None] = {}
    pattern = re.compile(
        r"case\s+\.([A-Za-z0-9_]+)\s*:\s*return\s+(nil|[0-9_]+)\b"
    )
    for m in pattern.finditer(switch_block):
        raw = m.group(2).strip()
        mapping[m.group(1)] = None if raw == "nil" else int(raw.replace("_", ""))
    return {c: mapping[c] for c in cases if c in mapping}


def check_feature_contracts_parity(repo_root: Path) -> CheckResult:
    file_pairs = [
        ("AuthContract", KOTLIN_AUTH_CONTRACT_REL, SWIFT_AUTH_CONTRACT_REL),
        ("FilesContract", KOTLIN_FILES_CONTRACT_REL, SWIFT_FILES_CONTRACT_REL),
        ("SharesContract", KOTLIN_SHARES_CONTRACT_REL, SWIFT_SHARES_CONTRACT_REL),
        ("SettingsContract", KOTLIN_SETTINGS_CONTRACT_REL, SWIFT_SETTINGS_CONTRACT_REL),
    ]
    errors: list[str] = []
    texts: dict[str, tuple[str, str]] = {}

    for label, k_rel, s_rel in file_pairs:
        k_path = repo_root / k_rel
        s_path = repo_root / s_rel
        if not k_path.is_file():
            errors.append(f"Missing Kotlin {label}: {k_path}")
        if not s_path.is_file():
            errors.append(f"Missing Swift {label}: {s_path}")
        if k_path.is_file() and s_path.is_file():
            texts[label] = (
                k_path.read_text(encoding="utf-8"),
                s_path.read_text(encoding="utf-8"),
            )

    if errors:
        return CheckResult("feature_contracts_parity", False, errors)

    bare_enum_specs = [
        ("AuthContract", "AuthMode"),
        ("FilesContract", "FilesViewMode"),
        ("FilesContract", "TransferMode"),
        ("FilesContract", "TextEditorViewMode"),
        ("SharesContract", "SharesTab"),
        ("SharesContract", "ShareFilter"),
        ("SettingsContract", "SettingsSection"),
    ]
    for contract_label, enum_name in bare_enum_specs:
        k_text, s_text = texts[contract_label]
        expected = _parse_kotlin_bare_enum_names(k_text, enum_name)
        actual = _parse_swift_bare_enum_names(s_text, enum_name)
        errors.extend(_compare_dicts(enum_name, expected, actual))

    k_files_text, s_files_text = texts["FilesContract"]
    errors.extend(
        _compare_dicts(
            "ExpiryPreset",
            _parse_kotlin_nullable_int_enum(k_files_text, "ExpiryPreset"),
            _parse_swift_nullable_int_enum(s_files_text, "ExpiryPreset", "seconds"),
        )
    )
    errors.extend(
        _compare_dicts(
            "QuotaPreset",
            _parse_kotlin_nullable_int_enum(k_files_text, "QuotaPreset"),
            _parse_swift_nullable_int_enum(s_files_text, "QuotaPreset", "limit"),
        )
    )

    return CheckResult("feature_contracts_parity", not errors, errors)


KOTLIN_PILLS_REL = Path(
    "client/core/designsystem/src/commonMain/kotlin/fr/passerelle/client/core/designsystem/component/PasserellePills.kt"
)
SWIFT_DESIGN_SYSTEM_DIR_REL = Path(
    "ios/PasserelleKit/Sources/PasserelleDesignSystem"
)
SWIFT_STYLE_SPECS_REL = Path(
    "ios/PasserelleKit/Sources/PasserelleDesignSystem/Tokens/PasserelleStyleSpecs.swift"
)
SWIFT_LIQUID_GLASS_REL = Path(
    "ios/PasserelleKit/Sources/PasserelleDesignSystem/Glass/PasserelleLiquidGlass.swift"
)
REQUIRED_DESIGN_SYSTEM_COMPONENTS = (
    "PasserelleBrandMark",
    "PasserelleReadOnlyPill",
    "PasserelleIconBadge",
    "PasserelleSettingsIconBadge",
    "PasserelleStatusPill",
    "PasserelleFilterPill",
    "PasserelleToolbarButton",
    "PasserelleSurfaceCard",
    "PasserelleActionStrip",
    "PasserelleSearchBar",
    "PasserellePasswordField",
    "PasserelleQrCodeView",
    "PasserelleAtmosphericBackdrop",
)

IOS26_API_RE = re.compile(
    r"(\.tabBarMinimizeBehavior\s*\(|\.glassEffect\s*\(|GlassEffectContainer\s*\(|\.buttonStyle\s*\(\s*\.(?:glassProminent|glass)\b)"
)


def _check_ios26_api_guards(text: str, rel_label: str) -> list[str]:
    errors: list[str] = []
    has_compiler_guard = False
    if_stack: list[str] = []
    unguarded_line_found = False
    in_block_comment = False
    found_api_usage = False

    for line in text.splitlines():
        stripped = line.strip()
        if in_block_comment:
            if "*/" in stripped:
                in_block_comment = False
            continue
        if stripped.startswith("/*"):
            if "*/" not in stripped[2:]:
                in_block_comment = True
            continue
        if stripped.startswith("//"):
            continue

        if stripped.startswith("#if "):
            if_stack.append(stripped[4:].strip())
        elif stripped.startswith("#elseif "):
            if if_stack:
                if_stack[-1] = stripped[8:].strip()
        elif stripped == "#else" or stripped.startswith("#else "):
            if if_stack:
                if_stack[-1] = f"!({if_stack[-1]})"
        elif stripped == "#endif" or stripped.startswith("#endif "):
            if if_stack:
                if_stack.pop()

        if IOS26_API_RE.search(line):
            found_api_usage = True
            if any("compiler(>=6.2)" in frame and not frame.startswith("!(") for frame in if_stack):
                has_compiler_guard = True
            else:
                unguarded_line_found = True

    if not found_api_usage:
        return errors

    if unguarded_line_found or not has_compiler_guard:
        errors.append(
            f"{rel_label}: iOS 26 API must be guarded with '#if compiler(>=6.2)'"
        )
    if not re.search(r"[#@]available\s*\(\s*iOS\s+26\.0", text):
        errors.append(
            f"{rel_label}: iOS 26 API must be availability-gated with 'iOS 26.0'"
        )
    return errors


def check_design_system_parity(repo_root: Path) -> CheckResult:
    k_pills_path = repo_root / KOTLIN_PILLS_REL
    s_ds_dir = repo_root / SWIFT_DESIGN_SYSTEM_DIR_REL
    s_specs_path = repo_root / SWIFT_STYLE_SPECS_REL
    s_glass_path = repo_root / SWIFT_LIQUID_GLASS_REL
    errors: list[str] = []

    if not k_pills_path.is_file():
        return CheckResult(
            "design_system_parity", False, [f"Missing Kotlin PasserellePills.kt: {k_pills_path}"]
        )
    if not s_ds_dir.is_dir():
        return CheckResult(
            "design_system_parity", False, [f"Missing Swift PasserelleDesignSystem dir: {s_ds_dir}"]
        )
    if not s_specs_path.is_file():
        errors.append(f"Missing Swift PasserelleStyleSpecs.swift: {s_specs_path}")
    else:
        k_tones = _parse_kotlin_bare_enum_names(
            k_pills_path.read_text(encoding="utf-8"), "PasserelleStatusTone"
        )
        s_tones = _parse_swift_bare_enum_names(
            s_specs_path.read_text(encoding="utf-8"), "PasserelleStatusTone"
        )
        errors.extend(_compare_dicts("PasserelleStatusTone", k_tones, s_tones))

    swift_files = sorted(s_ds_dir.rglob("*.swift"))
    combined_swift_source = "\n".join(
        path.read_text(encoding="utf-8") for path in swift_files
    )
    for component in REQUIRED_DESIGN_SYSTEM_COMPONENTS:
        if not re.search(rf"\bpublic\s+(?:struct|enum)\s+{component}\b", combined_swift_source):
            errors.append(
                f"DesignSystem component '{component}' is missing in {SWIFT_DESIGN_SYSTEM_DIR_REL}"
            )

    for swift_file in swift_files:
        rel_label = str(swift_file.relative_to(repo_root))
        errors.extend(_check_ios26_api_guards(swift_file.read_text(encoding="utf-8"), rel_label))

    if not s_glass_path.is_file():
        errors.append(f"Missing Swift PasserelleLiquidGlass.swift: {s_glass_path}")
    else:
        glass_text = s_glass_path.read_text(encoding="utf-8")
        if "#if canImport(SwiftUI)" not in glass_text:
            errors.append(
                "PasserelleLiquidGlass.swift: missing '#if canImport(SwiftUI)' guard for cross-platform SPM"
            )
        if ".glassEffect(" not in glass_text:
            errors.append(
                "PasserelleLiquidGlass.swift: missing iOS 26 '.glassEffect(' primitive"
            )
        if "GlassEffectContainer(" not in glass_text:
            errors.append(
                "PasserelleLiquidGlass.swift: missing iOS 26 'GlassEffectContainer(' primitive"
            )
        if "PasserelleProminentGlassButton" not in glass_text and "passerelleProminentGlassButton" not in glass_text:
            errors.append(
                "PasserelleLiquidGlass.swift: missing 'passerelleProminentGlassButton' helper"
            )
        if "passerelleGlassButton" not in glass_text:
            errors.append(
                "PasserelleLiquidGlass.swift: missing 'passerelleGlassButton' helper"
            )
        if ".buttonStyle(.glassProminent)" not in glass_text:
            errors.append(
                "PasserelleLiquidGlass.swift: missing iOS 26 '.buttonStyle(.glassProminent)' primitive"
            )
        if ".buttonStyle(.glass)" not in glass_text:
            errors.append(
                "PasserelleLiquidGlass.swift: missing iOS 26 '.buttonStyle(.glass)' primitive"
            )

    return CheckResult("design_system_parity", not errors, errors)


SWIFT_APP_SOURCES_DIR_REL = Path("ios/PasserelleApp/Sources")
REQUIRED_APP_SCREEN_FILES = (
    "Platform/KeychainSessionStore.swift",
    "Platform/UserDefaultsKeyValueStore.swift",
    "Platform/IOSPlatformActions.swift",
    "Platform/IOSWebAuthnSecurityKeyProvider.swift",
    "App/AppContainer.swift",
    "App/PasserelleApp.swift",
    "App/PasserelleRootView.swift",
    "Features/Auth/AuthView.swift",
    "Features/Auth/AuthTwoFactorViews.swift",
    "Features/Files/FilesView.swift",
    "Features/Files/FileItemViews.swift",
    "Features/Files/FileInspectorPanel.swift",
    "Features/Files/FileDialogsView.swift",
    "Features/Files/MarkdownPreviewView.swift",
    "Features/Shares/SharesView.swift",
    "Features/Shares/ShareCardView.swift",
    "Features/Shares/ShareDialogsView.swift",
    "Features/Settings/SettingsView.swift",
    "Features/Settings/SettingsSectionsViews.swift",
)


def check_app_screens_parity(repo_root: Path) -> CheckResult:
    app_dir = repo_root / SWIFT_APP_SOURCES_DIR_REL
    settings_contract_path = repo_root / SWIFT_SETTINGS_CONTRACT_REL
    errors: list[str] = []

    if not app_dir.is_dir():
        return CheckResult(
            "app_screens_parity", False, [f"Missing PasserelleApp Sources dir: {app_dir}"]
        )

    for rel_file in REQUIRED_APP_SCREEN_FILES:
        if not (app_dir / rel_file).is_file():
            errors.append(f"Missing required PasserelleApp file: {SWIFT_APP_SOURCES_DIR_REL / rel_file}")

    root_view_path = app_dir / "App/PasserelleRootView.swift"
    if root_view_path.is_file():
        root_text = root_view_path.read_text(encoding="utf-8")
        for token in (
            "PasserelleAdaptiveLayout.resolve(",
            ".iPhoneCompact",
            ".iPhoneDuoUnfolded",
            ".iPadExpanded",
            "duoHingeGutter",
            "NavigationSplitView",
            ".inspector(",
        ):
            if token not in root_text:
                errors.append(f"PasserelleRootView.swift: missing adaptive shell token '{token}'")

    settings_view_path = app_dir / "Features/Settings/SettingsView.swift"
    settings_sections_path = app_dir / "Features/Settings/SettingsSectionsViews.swift"
    if settings_contract_path.is_file():
        section_cases = _parse_swift_bare_enum_names(
            settings_contract_path.read_text(encoding="utf-8"), "SettingsSection"
        )
        if not section_cases:
            errors.append("SettingsContract.swift: failed to parse SettingsSection cases")
        else:
            if settings_view_path.is_file():
                sv_text = settings_view_path.read_text(encoding="utf-8")
                for case_name in sorted(section_cases):
                    if f".{case_name}" not in sv_text:
                        errors.append(f"SettingsView.swift: missing SettingsSection '.{case_name}'")
            if settings_sections_path.is_file():
                ss_text = settings_sections_path.read_text(encoding="utf-8")
                for case_name in sorted(section_cases):
                    if f".{case_name}" not in ss_text:
                        errors.append(
                            f"SettingsSectionsViews.swift: missing SettingsSection '.{case_name}'"
                        )

    platform_guards = {
        "Platform/KeychainSessionStore.swift": "#if canImport(Security)",
        "Platform/IOSPlatformActions.swift": "#if canImport(UIKit)",
        "Platform/IOSWebAuthnSecurityKeyProvider.swift": "#if canImport(AuthenticationServices)",
    }
    for rel_file, guard_token in platform_guards.items():
        path = app_dir / rel_file
        if path.is_file() and guard_token not in path.read_text(encoding="utf-8"):
            errors.append(f"{rel_file}: missing platform guard '{guard_token}'")

    for feature_entry in (
        "Features/Auth/AuthView.swift",
        "Features/Files/FilesView.swift",
        "Features/Shares/SharesView.swift",
        "Features/Settings/SettingsView.swift",
    ):
        path = app_dir / feature_entry
        if path.is_file() and "PasserelleL10n.string(forKey:" not in path.read_text(encoding="utf-8"):
            errors.append(f"{feature_entry}: expected localized UI strings via PasserelleL10n.string(forKey:)")

    print_re = re.compile(r"\bprint\s*\(")
    for swift_file in sorted(app_dir.rglob("*.swift")):
        rel_path = swift_file.relative_to(repo_root)
        text = swift_file.read_text(encoding="utf-8")
        if print_re.search(text):
            errors.append(f"{rel_path}: forbidden 'print(' call in production Swift code")
        errors.extend(_check_ios26_api_guards(text, str(rel_path)))

    return CheckResult("app_screens_parity", not errors, errors)


CI_WORKFLOW_REL = Path(".github/workflows/ci.yml")


def check_ci_workflow_parity(repo_root: Path) -> CheckResult:
    ci_path = repo_root / CI_WORKFLOW_REL
    if not ci_path.is_file():
        return CheckResult(
            "ci_workflow_parity", False, [f"Missing GitHub Actions CI workflow: {ci_path}"]
        )

    text = ci_path.read_text(encoding="utf-8")
    errors: list[str] = []

    required_tokens = (
        ("client-parity:", "missing 'client-parity' job"),
        ("python3 -m unittest discover -s tools/parity", "missing parity unit test step"),
        ("python3 tools/parity/check_client_parity.py", "missing check_client_parity.py step"),
        ("client-ios:", "missing 'client-ios' job"),
        ("macos-26", "client-ios job must target macos-26"),
        ("swiftlint lint --strict --config ios/.swiftlint.yml", "missing SwiftLint strict check"),
        ("swift test --package-path ios/PasserelleKit", "missing swift test step"),
        ("xcodegen generate --spec ios/project.yml --project ios", "missing xcodegen generate step"),
        ("xcodebuild build -project ios/Passerelle.xcodeproj -scheme PasserelleApp", "missing xcodebuild iOS Simulator step"),
    )
    for token, message in required_tokens:
        if token not in text:
            errors.append(f".github/workflows/ci.yml: {message} ('{token}')")

    return CheckResult("ci_workflow_parity", not errors, errors)


CHECKS: dict[str, Callable[[Path], CheckResult]] = {
    "design_tokens": check_design_tokens,
    "swift_architecture": check_swift_architecture,
    "domain_parity": check_domain_parity,
    "api_contract_parity": check_api_contract_parity,
    "localization_parity": check_localization_parity,
    "ui_error_parity": check_ui_error_parity,
    "feature_contracts_parity": check_feature_contracts_parity,
    "design_system_parity": check_design_system_parity,
    "app_screens_parity": check_app_screens_parity,
    "ci_workflow_parity": check_ci_workflow_parity,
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
