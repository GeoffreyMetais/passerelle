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

    def _copy_domain_repo(self, tmp_dir: Path) -> Path:
        root = self._copy_minimal_repo(tmp_dir)
        domain_dirs = [
            Path("client/core/domain/src/commonMain/kotlin/fr/passerelle/client/core/domain"),
            Path("client/core/platform/src/commonMain/kotlin/fr/passerelle/client/core/platform"),
            Path("ios/PasserelleKit/Sources/PasserelleDomain"),
        ]
        for rel_dir in domain_dirs:
            src_dir = REPO_ROOT / rel_dir
            if src_dir.is_dir():
                for src_file in src_dir.rglob("*"):
                    if src_file.is_file():
                        dest = root / src_file.relative_to(REPO_ROOT)
                        dest.parent.mkdir(parents=True, exist_ok=True)
                        shutil.copy2(src_file, dest)
        return root

    def test_cli_filters_domain_parity_check(self) -> None:
        exit_code = check_client_parity.main(
            ["--repo-root", str(REPO_ROOT), "--checks", "domain_parity"]
        )
        self.assertEqual(exit_code, 0)

    def test_missing_app_error_case_fails_domain_parity_check(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = self._copy_domain_repo(Path(tmp))
            app_error_swift = (
                root / "ios/PasserelleKit/Sources/PasserelleDomain/Error/AppError.swift"
            )
            self.assertTrue(app_error_swift.is_file())
            lines = app_error_swift.read_text(encoding="utf-8").splitlines()
            filtered = [line for line in lines if "case quotaExceeded" not in line]
            app_error_swift.write_text("\n".join(filtered) + "\n", encoding="utf-8")

            results = check_client_parity.run_checks(root, ["domain_parity"])
            self.assertEqual(len(results), 1)
            self.assertFalse(results[0].passed)
            joined = "\n".join(results[0].errors)
            self.assertIn("quotaExceeded", joined)

    def test_mismatched_api_token_scope_wire_value_fails_domain_parity_check(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = self._copy_domain_repo(Path(tmp))
            api_token_swift = (
                root / "ios/PasserelleKit/Sources/PasserelleDomain/Model/ApiTokenModels.swift"
            )
            self.assertTrue(api_token_swift.is_file())
            original = api_token_swift.read_text(encoding="utf-8")
            mutated = original.replace("files:read", "files:wrong", 1)
            self.assertNotEqual(original, mutated)
            api_token_swift.write_text(mutated, encoding="utf-8")

            results = check_client_parity.run_checks(root, ["domain_parity"])
            self.assertEqual(len(results), 1)
            self.assertFalse(results[0].passed)
            joined = "\n".join(results[0].errors)
            self.assertIn("ApiTokenScope", joined)

    def test_missing_audit_event_type_fails_domain_parity_check(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = self._copy_domain_repo(Path(tmp))
            admin_ops_swift = (
                root / "ios/PasserelleKit/Sources/PasserelleDomain/Model/AdminOpsModels.swift"
            )
            self.assertTrue(admin_ops_swift.is_file())
            lines = admin_ops_swift.read_text(encoding="utf-8").splitlines()
            filtered = [line for line in lines if '"auth.login_failed"' not in line]
            admin_ops_swift.write_text("\n".join(filtered) + "\n", encoding="utf-8")

            results = check_client_parity.run_checks(root, ["domain_parity"])
            self.assertEqual(len(results), 1)
            self.assertFalse(results[0].passed)
            joined = "\n".join(results[0].errors)
            self.assertIn("auth.login_failed", joined)

    def _copy_api_contract_repo(self, tmp_dir: Path) -> Path:
        root = self._copy_domain_repo(tmp_dir)
        files_and_dirs = [
            Path("docs/API_CONTRACT.md"),
            Path("client/core/data/src/commonMain/kotlin/fr/passerelle/client/core/data/remote/HttpClientFactory.kt"),
            Path("client/core/data/src/commonMain/kotlin/fr/passerelle/client/core/data/repository"),
            Path("ios/PasserelleKit/Sources/PasserelleData/Remote/APIEndpoints.swift"),
            Path("ios/PasserelleKit/Sources/PasserelleData/Remote/PasserelleAPIClient.swift"),
        ]
        for rel in files_and_dirs:
            src = REPO_ROOT / rel
            if src.is_dir():
                for src_file in src.rglob("*"):
                    if src_file.is_file():
                        dest = root / src_file.relative_to(REPO_ROOT)
                        dest.parent.mkdir(parents=True, exist_ok=True)
                        shutil.copy2(src_file, dest)
            elif src.is_file():
                dest = root / rel
                dest.parent.mkdir(parents=True, exist_ok=True)
                shutil.copy2(src, dest)
        return root

    def test_cli_filters_api_contract_parity_check(self) -> None:
        exit_code = check_client_parity.main(
            ["--repo-root", str(REPO_ROOT), "--checks", "api_contract_parity"]
        )
        self.assertEqual(exit_code, 0)

    def test_missing_endpoint_fails_api_contract_parity_check(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = self._copy_api_contract_repo(Path(tmp))
            endpoints_swift = (
                root / "ios/PasserelleKit/Sources/PasserelleData/Remote/APIEndpoints.swift"
            )
            self.assertTrue(endpoints_swift.is_file())
            original = endpoints_swift.read_text(encoding="utf-8")
            mutated = original.replace("/api/v1/shares/collection", "/api/v1/shares/removed", 1)
            self.assertNotEqual(original, mutated)
            endpoints_swift.write_text(mutated, encoding="utf-8")

            results = check_client_parity.run_checks(root, ["api_contract_parity"])
            self.assertEqual(len(results), 1)
            self.assertFalse(results[0].passed)
            joined = "\n".join(results[0].errors)
            self.assertIn("/api/v1/shares/collection", joined)

    def test_missing_error_code_fails_api_contract_parity_check(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = self._copy_api_contract_repo(Path(tmp))
            api_client_swift = (
                root / "ios/PasserelleKit/Sources/PasserelleData/Remote/PasserelleAPIClient.swift"
            )
            self.assertTrue(api_client_swift.is_file())
            lines = api_client_swift.read_text(encoding="utf-8").splitlines()
            filtered = [line for line in lines if '"QUOTA_EXCEEDED"' not in line]
            self.assertNotEqual(len(lines), len(filtered))
            api_client_swift.write_text("\n".join(filtered) + "\n", encoding="utf-8")

            results = check_client_parity.run_checks(root, ["api_contract_parity"])
            self.assertEqual(len(results), 1)
            self.assertFalse(results[0].passed)
            joined = "\n".join(results[0].errors)
            self.assertIn("QUOTA_EXCEEDED", joined)

    def _copy_presentation_parity_repo(self, tmp_dir: Path) -> Path:
        root = self._copy_domain_repo(tmp_dir)
        files = [
            Path("client/core/designsystem/src/commonMain/composeResources/values/strings.xml"),
            Path("client/core/designsystem/src/commonMain/composeResources/values-en/strings.xml"),
            Path("client/core/designsystem/src/commonMain/kotlin/fr/passerelle/client/core/designsystem/error/UiError.kt"),
            Path("ios/PasserelleKit/Sources/PasserellePresentation/Resources/fr.lproj/Localizable.strings"),
            Path("ios/PasserelleKit/Sources/PasserellePresentation/Resources/en.lproj/Localizable.strings"),
            Path("ios/PasserelleKit/Sources/PasserellePresentation/Error/UiError.swift"),
        ]
        for rel in files:
            src = REPO_ROOT / rel
            if src.is_file():
                dest = root / rel
                dest.parent.mkdir(parents=True, exist_ok=True)
                shutil.copy2(src, dest)
        return root

    def test_cli_filters_localization_parity_check(self) -> None:
        exit_code = check_client_parity.main(
            ["--repo-root", str(REPO_ROOT), "--checks", "localization_parity"]
        )
        self.assertEqual(exit_code, 0)

    def test_missing_localization_key_fails_localization_parity_check(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = self._copy_presentation_parity_repo(Path(tmp))
            en_strings = (
                root
                / "ios/PasserelleKit/Sources/PasserellePresentation/Resources/en.lproj/Localizable.strings"
            )
            self.assertTrue(en_strings.is_file())
            lines = en_strings.read_text(encoding="utf-8").splitlines()
            filtered = [line for line in lines if '"nav_files"' not in line]
            self.assertNotEqual(len(lines), len(filtered))
            en_strings.write_text("\n".join(filtered) + "\n", encoding="utf-8")

            results = check_client_parity.run_checks(root, ["localization_parity"])
            self.assertEqual(len(results), 1)
            self.assertFalse(results[0].passed)
            joined = "\n".join(results[0].errors)
            self.assertIn("nav_files", joined)

    def test_invalid_strings_syntax_fails_localization_parity_check(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = self._copy_presentation_parity_repo(Path(tmp))
            fr_strings = (
                root
                / "ios/PasserelleKit/Sources/PasserellePresentation/Resources/fr.lproj/Localizable.strings"
            )
            self.assertTrue(fr_strings.is_file())
            original = fr_strings.read_text(encoding="utf-8")
            fr_strings.write_text(original + '"broken_line" = "unterminated\n', encoding="utf-8")

            results = check_client_parity.run_checks(root, ["localization_parity"])
            self.assertEqual(len(results), 1)
            self.assertFalse(results[0].passed)

    def test_cli_filters_ui_error_parity_check(self) -> None:
        exit_code = check_client_parity.main(
            ["--repo-root", str(REPO_ROOT), "--checks", "ui_error_parity"]
        )
        self.assertEqual(exit_code, 0)

    def test_missing_error_message_key_fails_ui_error_parity_check(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = self._copy_presentation_parity_repo(Path(tmp))
            ui_error_swift = (
                root / "ios/PasserelleKit/Sources/PasserellePresentation/Error/UiError.swift"
            )
            self.assertTrue(ui_error_swift.is_file())
            lines = ui_error_swift.read_text(encoding="utf-8").splitlines()
            filtered = [line for line in lines if "case securityKeyUnsupported" not in line]
            self.assertNotEqual(len(lines), len(filtered))
            ui_error_swift.write_text("\n".join(filtered) + "\n", encoding="utf-8")

            results = check_client_parity.run_checks(root, ["ui_error_parity"])
            self.assertEqual(len(results), 1)
            self.assertFalse(results[0].passed)
            joined = "\n".join(results[0].errors)
            self.assertIn("securityKeyUnsupported", joined)

    def _copy_feature_contracts_repo(self, tmp_dir: Path) -> Path:
        root = self._copy_presentation_parity_repo(tmp_dir)
        files = [
            Path("client/feature/auth/src/commonMain/kotlin/fr/passerelle/client/feature/auth/presentation/AuthContract.kt"),
            Path("client/feature/files/src/commonMain/kotlin/fr/passerelle/client/feature/files/presentation/FilesContract.kt"),
            Path("client/feature/shares/src/commonMain/kotlin/fr/passerelle/client/feature/shares/presentation/SharesContract.kt"),
            Path("client/feature/settings/src/commonMain/kotlin/fr/passerelle/client/feature/settings/presentation/SettingsContract.kt"),
            Path("ios/PasserelleKit/Sources/PasserellePresentation/Auth/AuthContract.swift"),
            Path("ios/PasserelleKit/Sources/PasserellePresentation/Files/FilesContract.swift"),
            Path("ios/PasserelleKit/Sources/PasserellePresentation/Shares/SharesContract.swift"),
            Path("ios/PasserelleKit/Sources/PasserellePresentation/Settings/SettingsContract.swift"),
        ]
        for rel in files:
            src = REPO_ROOT / rel
            if src.is_file():
                dest = root / rel
                dest.parent.mkdir(parents=True, exist_ok=True)
                shutil.copy2(src, dest)
        return root

    def test_cli_filters_feature_contracts_parity_check(self) -> None:
        exit_code = check_client_parity.main(
            ["--repo-root", str(REPO_ROOT), "--checks", "feature_contracts_parity"]
        )
        self.assertEqual(exit_code, 0)

    def test_missing_settings_section_fails_feature_contracts_parity_check(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = self._copy_feature_contracts_repo(Path(tmp))
            settings_swift = (
                root / "ios/PasserelleKit/Sources/PasserellePresentation/Settings/SettingsContract.swift"
            )
            self.assertTrue(settings_swift.is_file())
            lines = settings_swift.read_text(encoding="utf-8").splitlines()
            filtered = [line for line in lines if "case webhooks" not in line]
            self.assertNotEqual(len(lines), len(filtered))
            settings_swift.write_text("\n".join(filtered) + "\n", encoding="utf-8")

            results = check_client_parity.run_checks(root, ["feature_contracts_parity"])
            self.assertEqual(len(results), 1)
            self.assertFalse(results[0].passed)
            joined = "\n".join(results[0].errors)
            self.assertIn("SettingsSection", joined)
            self.assertIn("webhooks", joined)

    def test_mismatched_expiry_preset_seconds_fails_feature_contracts_parity_check(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = self._copy_feature_contracts_repo(Path(tmp))
            files_swift = (
                root / "ios/PasserelleKit/Sources/PasserellePresentation/Files/FilesContract.swift"
            )
            self.assertTrue(files_swift.is_file())
            original = files_swift.read_text(encoding="utf-8")
            mutated = original.replace("3600", "7200", 1)
            self.assertNotEqual(original, mutated)
            files_swift.write_text(mutated, encoding="utf-8")

            results = check_client_parity.run_checks(root, ["feature_contracts_parity"])
            self.assertEqual(len(results), 1)
            self.assertFalse(results[0].passed)
            joined = "\n".join(results[0].errors)
            self.assertIn("ExpiryPreset", joined)
            self.assertIn("oneHour", joined)

    def _copy_design_system_repo(self, tmp_dir: Path) -> Path:
        root = self._copy_minimal_repo(tmp_dir)
        k_pills = Path(
            "client/core/designsystem/src/commonMain/kotlin/fr/passerelle/client/core/designsystem/component/PasserellePills.kt"
        )
        dest_k = root / k_pills
        dest_k.parent.mkdir(parents=True, exist_ok=True)
        shutil.copy2(REPO_ROOT / k_pills, dest_k)

        s_ds_dir = REPO_ROOT / "ios/PasserelleKit/Sources/PasserelleDesignSystem"
        if s_ds_dir.is_dir():
            for src_file in s_ds_dir.rglob("*.swift"):
                dest = root / src_file.relative_to(REPO_ROOT)
                dest.parent.mkdir(parents=True, exist_ok=True)
                shutil.copy2(src_file, dest)
        return root

    def test_cli_filters_design_system_parity_check(self) -> None:
        exit_code = check_client_parity.main(
            ["--repo-root", str(REPO_ROOT), "--checks", "design_system_parity"]
        )
        self.assertEqual(exit_code, 0)

    def test_missing_status_tone_fails_design_system_parity_check(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = self._copy_design_system_repo(Path(tmp))
            specs_swift = (
                root / "ios/PasserelleKit/Sources/PasserelleDesignSystem/Tokens/PasserelleStyleSpecs.swift"
            )
            self.assertTrue(specs_swift.is_file())
            lines = specs_swift.read_text(encoding="utf-8").splitlines()
            filtered = [line for line in lines if "case danger" not in line]
            self.assertNotEqual(len(lines), len(filtered))
            specs_swift.write_text("\n".join(filtered) + "\n", encoding="utf-8")

            results = check_client_parity.run_checks(root, ["design_system_parity"])
            self.assertEqual(len(results), 1)
            self.assertFalse(results[0].passed)
            joined = "\n".join(results[0].errors)
            self.assertIn("PasserelleStatusTone", joined)
            self.assertIn("danger", joined)

    def test_missing_design_system_component_fails_design_system_parity_check(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = self._copy_design_system_repo(Path(tmp))
            qr_swift = (
                root / "ios/PasserelleKit/Sources/PasserelleDesignSystem/Components/PasserelleQrCodeView.swift"
            )
            self.assertTrue(qr_swift.is_file())
            qr_swift.unlink()

            results = check_client_parity.run_checks(root, ["design_system_parity"])
            self.assertEqual(len(results), 1)
            self.assertFalse(results[0].passed)
            joined = "\n".join(results[0].errors)
            self.assertIn("PasserelleQrCodeView", joined)

    def test_unguarded_liquid_glass_fails_design_system_parity_check(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = self._copy_design_system_repo(Path(tmp))
            glass_swift = (
                root / "ios/PasserelleKit/Sources/PasserelleDesignSystem/Glass/PasserelleLiquidGlass.swift"
            )
            self.assertTrue(glass_swift.is_file())
            original = glass_swift.read_text(encoding="utf-8")
            mutated = original.replace("#if compiler(>=6.2)", "#if true")
            self.assertNotEqual(original, mutated)
            glass_swift.write_text(mutated, encoding="utf-8")

            results = check_client_parity.run_checks(root, ["design_system_parity"])
            self.assertEqual(len(results), 1)
            self.assertFalse(results[0].passed)
            joined = "\n".join(results[0].errors)
            self.assertIn("compiler(>=6.2)", joined)

    def _copy_app_screens_repo(self, tmp_dir: Path) -> Path:
        root = self._copy_feature_contracts_repo(tmp_dir)
        app_sources_dir = REPO_ROOT / "ios/PasserelleApp/Sources"
        if app_sources_dir.is_dir():
            for src_file in app_sources_dir.rglob("*.swift"):
                dest = root / src_file.relative_to(REPO_ROOT)
                dest.parent.mkdir(parents=True, exist_ok=True)
                shutil.copy2(src_file, dest)
        return root

    def test_cli_filters_app_screens_parity_check(self) -> None:
        exit_code = check_client_parity.main(
            ["--repo-root", str(REPO_ROOT), "--checks", "app_screens_parity"]
        )
        self.assertEqual(exit_code, 0)

    def test_missing_required_app_screen_fails_app_screens_parity_check(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = self._copy_app_screens_repo(Path(tmp))
            shares_view = root / "ios/PasserelleApp/Sources/Features/Shares/SharesView.swift"
            if shares_view.is_file():
                shares_view.unlink()

            results = check_client_parity.run_checks(root, ["app_screens_parity"])
            self.assertEqual(len(results), 1)
            self.assertFalse(results[0].passed)
            joined = "\n".join(results[0].errors)
            self.assertIn("SharesView.swift", joined)

    def test_missing_device_class_fails_app_screens_parity_check(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = self._copy_app_screens_repo(Path(tmp))
            root_view = root / "ios/PasserelleApp/Sources/App/PasserelleRootView.swift"
            self.assertTrue(root_view.is_file())
            original = root_view.read_text(encoding="utf-8")
            mutated = original.replace("iPhoneDuoUnfolded", "removedPosture").replace(
                "duoHingeGutter", "removedGutter"
            )
            self.assertNotEqual(original, mutated)
            root_view.write_text(mutated, encoding="utf-8")

            results = check_client_parity.run_checks(root, ["app_screens_parity"])
            self.assertEqual(len(results), 1)
            self.assertFalse(results[0].passed)
            joined = "\n".join(results[0].errors)
            self.assertIn("iPhoneDuoUnfolded", joined)

    def test_missing_settings_section_rendering_fails_app_screens_parity_check(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = self._copy_app_screens_repo(Path(tmp))
            sections_views = (
                root / "ios/PasserelleApp/Sources/Features/Settings/SettingsSectionsViews.swift"
            )
            settings_view = (
                root / "ios/PasserelleApp/Sources/Features/Settings/SettingsView.swift"
            )
            self.assertTrue(sections_views.is_file())
            self.assertTrue(settings_view.is_file())
            for path in (sections_views, settings_view):
                text = path.read_text(encoding="utf-8")
                path.write_text(text.replace(".webhooks", ".removedSection"), encoding="utf-8")

            results = check_client_parity.run_checks(root, ["app_screens_parity"])
            self.assertEqual(len(results), 1)
            self.assertFalse(results[0].passed)
            joined = "\n".join(results[0].errors)
            self.assertIn("webhooks", joined)

    def test_unguarded_ios26_api_in_app_fails_app_screens_parity_check(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = self._copy_app_screens_repo(Path(tmp))
            root_view = root / "ios/PasserelleApp/Sources/App/PasserelleRootView.swift"
            self.assertTrue(root_view.is_file())
            original = root_view.read_text(encoding="utf-8")
            mutated = original.replace("#if compiler(>=6.2)", "#if true")
            self.assertNotEqual(original, mutated)
            root_view.write_text(mutated, encoding="utf-8")

            results = check_client_parity.run_checks(root, ["app_screens_parity"])
            self.assertEqual(len(results), 1)
            self.assertFalse(results[0].passed)
            joined = "\n".join(results[0].errors)
            self.assertIn("compiler(>=6.2)", joined)

    def _copy_ci_workflow_repo(self, tmp_dir: Path) -> Path:
        root = self._copy_minimal_repo(tmp_dir)
        ci_rel = Path(".github/workflows/ci.yml")
        src = REPO_ROOT / ci_rel
        if src.is_file():
            dest = root / ci_rel
            dest.parent.mkdir(parents=True, exist_ok=True)
            shutil.copy2(src, dest)
        return root

    def test_cli_filters_ci_workflow_parity_check(self) -> None:
        exit_code = check_client_parity.main(
            ["--repo-root", str(REPO_ROOT), "--checks", "ci_workflow_parity"]
        )
        self.assertEqual(exit_code, 0)

    def test_missing_client_ios_job_fails_ci_workflow_parity_check(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = self._copy_ci_workflow_repo(Path(tmp))
            ci_file = root / ".github/workflows/ci.yml"
            self.assertTrue(ci_file.is_file())
            original = ci_file.read_text(encoding="utf-8")
            ci_file.write_text(
                original.replace("client-ios:", "client-removed:"), encoding="utf-8"
            )

            results = check_client_parity.run_checks(root, ["ci_workflow_parity"])
            self.assertEqual(len(results), 1)
            self.assertFalse(results[0].passed)
            joined = "\n".join(results[0].errors)
            self.assertIn("client-ios:", joined)

    def test_missing_swift_test_step_fails_ci_workflow_parity_check(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = self._copy_ci_workflow_repo(Path(tmp))
            ci_file = root / ".github/workflows/ci.yml"
            self.assertTrue(ci_file.is_file())
            original = ci_file.read_text(encoding="utf-8")
            ci_file.write_text(
                original.replace(
                    "swift test --package-path ios/PasserelleKit", "echo skipped"
                ),
                encoding="utf-8",
            )

            results = check_client_parity.run_checks(root, ["ci_workflow_parity"])
            self.assertEqual(len(results), 1)
            self.assertFalse(results[0].passed)
            joined = "\n".join(results[0].errors)
            self.assertIn("swift test --package-path ios/PasserelleKit", joined)

    def test_older_macos_runner_fails_ci_workflow_parity_check(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = self._copy_ci_workflow_repo(Path(tmp))
            ci_file = root / ".github/workflows/ci.yml"
            self.assertTrue(ci_file.is_file())
            original = ci_file.read_text(encoding="utf-8")
            ci_file.write_text(
                original.replace("xcode-27", "macos-26"),
                encoding="utf-8",
            )

            results = check_client_parity.run_checks(root, ["ci_workflow_parity"])
            self.assertEqual(len(results), 1)
            self.assertFalse(results[0].passed)
            joined = "\n".join(results[0].errors)
            self.assertIn("xcode-27", joined)

    def test_missing_glass_button_modifiers_fail_design_system_parity_check(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = self._copy_design_system_repo(Path(tmp))
            glass_swift = (
                root / "ios/PasserelleKit/Sources/PasserelleDesignSystem/Glass/PasserelleLiquidGlass.swift"
            )
            self.assertTrue(glass_swift.is_file())
            original = glass_swift.read_text(encoding="utf-8")
            mutated = original.replace(".glassProminent", ".borderedProminent")
            glass_swift.write_text(mutated, encoding="utf-8")

            results = check_client_parity.run_checks(root, ["design_system_parity"])
            self.assertEqual(len(results), 1)
            self.assertFalse(results[0].passed)
            joined = "\n".join(results[0].errors)
            self.assertIn(".glassProminent", joined)

    def test_missing_settings_icon_badge_fails_design_system_parity_check(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = self._copy_design_system_repo(Path(tmp))
            pills_swift = (
                root / "ios/PasserelleKit/Sources/PasserelleDesignSystem/Components/PasserellePills.swift"
            )
            self.assertTrue(pills_swift.is_file())
            original = pills_swift.read_text(encoding="utf-8")
            mutated = original.replace("PasserelleSettingsIconBadge", "RemovedSettingsBadge")
            pills_swift.write_text(mutated, encoding="utf-8")

            results = check_client_parity.run_checks(root, ["design_system_parity"])
            self.assertEqual(len(results), 1)
            self.assertFalse(results[0].passed)
            joined = "\n".join(results[0].errors)
            self.assertIn("PasserelleSettingsIconBadge", joined)

    def test_missing_atmospheric_backdrop_fails_design_system_parity_check(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = self._copy_design_system_repo(Path(tmp))
            glass_swift = (
                root / "ios/PasserelleKit/Sources/PasserelleDesignSystem/Glass/PasserelleLiquidGlass.swift"
            )
            self.assertTrue(glass_swift.is_file())
            original = glass_swift.read_text(encoding="utf-8")
            mutated = original.replace("PasserelleAtmosphericBackdrop", "RemovedBackdrop")
            glass_swift.write_text(mutated, encoding="utf-8")

            results = check_client_parity.run_checks(root, ["design_system_parity"])
            self.assertEqual(len(results), 1)
            self.assertFalse(results[0].passed)
            joined = "\n".join(results[0].errors)
            self.assertIn("PasserelleAtmosphericBackdrop", joined)

    def test_unguarded_glass_button_style_fails_design_system_parity_check(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = self._copy_design_system_repo(Path(tmp))
            glass_swift = (
                root / "ios/PasserelleKit/Sources/PasserelleDesignSystem/Glass/PasserelleLiquidGlass.swift"
            )
            self.assertTrue(glass_swift.is_file())
            original = glass_swift.read_text(encoding="utf-8")
            marker = "public struct PasserelleProminentGlassButtonModifier"
            idx = original.index(marker)
            head = original[:idx]
            tail = original[idx:].replace("#if compiler(>=6.2)", "#if true", 1)
            self.assertNotEqual(original, head + tail)
            glass_swift.write_text(head + tail, encoding="utf-8")

            results = check_client_parity.run_checks(root, ["design_system_parity"])
            self.assertEqual(len(results), 1)
            self.assertFalse(results[0].passed)
            joined = "\n".join(results[0].errors)
            self.assertIn("compiler(>=6.2)", joined)


if __name__ == "__main__":
    unittest.main()
