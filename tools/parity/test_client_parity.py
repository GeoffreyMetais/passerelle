import shutil
import sys
import tempfile
import unittest
from pathlib import Path

PARITY_DIR = Path(__file__).resolve().parent
REPO_ROOT = PARITY_DIR.parent.parent
if str(PARITY_DIR) not in sys.path:
    sys.path.insert(0, str(PARITY_DIR))

import check_client_parity  # noqa: E402


class ClientParityTests(unittest.TestCase):
    def test_real_repository_passes_all_parity_checks(self) -> None:
        results = check_client_parity.run_checks(REPO_ROOT)
        self.assertTrue(results, "Expected at least one parity check result")
        for result in results:
            self.assertTrue(
                result.passed,
                msg=f"Check {result.name} failed on repo: {result.errors}",
            )
        exit_code = check_client_parity.main(["--repo-root", str(REPO_ROOT)])
        self.assertEqual(exit_code, 0)

    def test_cli_filters_specific_checks(self) -> None:
        exit_code = check_client_parity.main(
            ["--repo-root", str(REPO_ROOT), "--checks", "design_tokens"]
        )
        self.assertEqual(exit_code, 0)

    def _copy_minimal_repo(self, tmp_dir: Path) -> Path:
        kotlin_rel = Path(
            "client/core/designsystem/src/commonMain/kotlin/fr/passerelle/client/core/designsystem/theme/PasserelleTheme.kt"
        )
        swift_rel = Path(
            "ios/PasserelleKit/Sources/PasserelleDesignTokens/PasserelleDesignTokens.swift"
        )
        for rel in (kotlin_rel, swift_rel):
            dest = tmp_dir / rel
            dest.parent.mkdir(parents=True, exist_ok=True)
            shutil.copy2(REPO_ROOT / rel, dest)
        return tmp_dir

    def test_mutated_color_hex_fails_design_tokens_check(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = self._copy_minimal_repo(Path(tmp))
            swift_file = (
                root
                / "ios/PasserelleKit/Sources/PasserelleDesignTokens/PasserelleDesignTokens.swift"
            )
            original = swift_file.read_text(encoding="utf-8")
            mutated = original.replace("0x1D4ED8", "0xDEADBEEF"[:8], 1)
            self.assertNotEqual(original, mutated)
            swift_file.write_text(mutated, encoding="utf-8")

            results = check_client_parity.run_checks(root, ["design_tokens"])
            self.assertEqual(len(results), 1)
            self.assertFalse(results[0].passed)
            joined = "\n".join(results[0].errors)
            self.assertIn("primary", joined)

    def test_missing_spacing_token_fails_design_tokens_check(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = self._copy_minimal_repo(Path(tmp))
            swift_file = (
                root
                / "ios/PasserelleKit/Sources/PasserelleDesignTokens/PasserelleDesignTokens.swift"
            )
            lines = swift_file.read_text(encoding="utf-8").splitlines()
            filtered = [line for line in lines if "let xxl" not in line]
            swift_file.write_text("\n".join(filtered) + "\n", encoding="utf-8")

            results = check_client_parity.run_checks(root, ["design_tokens"])
            self.assertEqual(len(results), 1)
            self.assertFalse(results[0].passed)
            joined = "\n".join(results[0].errors)
            self.assertIn("xxl", joined)

    def test_swiftui_import_in_core_module_fails_swift_architecture_check(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = self._copy_minimal_repo(Path(tmp))
            domain_file = (
                root / "ios/PasserelleKit/Sources/PasserelleDomain/SampleEntity.swift"
            )
            domain_file.parent.mkdir(parents=True, exist_ok=True)
            domain_file.write_text(
                "import SwiftUI\n\npublic struct SampleEntity: Sendable {}\n",
                encoding="utf-8",
            )

            results = check_client_parity.run_checks(root, ["swift_architecture"])
            self.assertEqual(len(results), 1)
            self.assertFalse(results[0].passed)
            joined = "\n".join(results[0].errors)
            self.assertIn("SwiftUI", joined)
            self.assertIn("PasserelleDomain", joined)

    def test_hardcoded_hex_outside_tokens_fails_swift_architecture_check(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = self._copy_minimal_repo(Path(tmp))
            ui_file = (
                root / "ios/PasserelleKit/Sources/PasserelleUI/SampleView.swift"
            )
            ui_file.parent.mkdir(parents=True, exist_ok=True)
            ui_file.write_text(
                "import SwiftUI\n\nlet badHex: UInt32 = 0x1D4ED8\n",
                encoding="utf-8",
            )

            results = check_client_parity.run_checks(root, ["swift_architecture"])
            self.assertEqual(len(results), 1)
            self.assertFalse(results[0].passed)
            joined = "\n".join(results[0].errors)
            self.assertIn("0x1D4ED8", joined)

    def test_force_try_or_force_cast_fails_swift_architecture_check(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = self._copy_minimal_repo(Path(tmp))
            data_file = (
                root / "ios/PasserelleKit/Sources/PasserelleData/BadClient.swift"
            )
            data_file.parent.mkdir(parents=True, exist_ok=True)
            data_file.write_text(
                "func bad() -> Int { return try! throwingFn() }\n",
                encoding="utf-8",
            )

            results = check_client_parity.run_checks(root, ["swift_architecture"])
            self.assertEqual(len(results), 1)
            self.assertFalse(results[0].passed)
            joined = "\n".join(results[0].errors)
            self.assertIn("try!", joined)


if __name__ == "__main__":
    unittest.main()
