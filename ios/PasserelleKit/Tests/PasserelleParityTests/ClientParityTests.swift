import Foundation
import PasserelleData
import PasserelleDesignSystem
import PasserelleDesignTokens
import PasserelleDomain
import PasserellePresentation
import Testing

@Suite("Cross-Client KMP Parity")
struct ClientParityTests {
    // MARK: - Repository Root Discovery

    private static func locateRepoRoot() throws -> URL {
        var current = URL(fileURLWithPath: #filePath).deletingLastPathComponent()
        let fileManager = FileManager.default
        for _ in 0..<12 {
            let clientDir = current.appendingPathComponent("client", isDirectory: true)
            let iosDir = current.appendingPathComponent("ios", isDirectory: true)
            var isClientDir: ObjCBool = false
            var isIosDir: ObjCBool = false
            if fileManager.fileExists(atPath: clientDir.path, isDirectory: &isClientDir),
               fileManager.fileExists(atPath: iosDir.path, isDirectory: &isIosDir),
               isClientDir.boolValue,
               isIosDir.boolValue {
                return current
            }
            let parent = current.deletingLastPathComponent()
            if parent.path == current.path {
                break
            }
            current = parent
        }
        throw ParityError.repoRootNotFound(#filePath)
    }

    private static func readFile(_ repoRoot: URL, relativePath: String) throws -> String {
        let fileUrl = repoRoot.appendingPathComponent(relativePath)
        return try String(contentsOf: fileUrl, encoding: .utf8)
    }

    // MARK: - 1. Design Tokens Parity (PasserelleTheme.kt <-> PasserelleDesignTokens)

    @Test("Light and Dark 35-role color palettes match PasserelleTheme.kt")
    func colorPalettesMatchKotlinTheme() throws {
        let root = try Self.locateRepoRoot()
        let kotlinTheme = try Self.readFile(
            root,
            relativePath: "client/core/designsystem/src/commonMain/kotlin/fr/passerelle/client/core/designsystem/theme/PasserelleTheme.kt"
        )

        let lightBlock = try #require(Self.extractBalancedBlock(kotlinTheme, marker: #"LightColorScheme\s*=\s*lightColorScheme\s*(\()"#))
        let darkBlock = try #require(Self.extractBalancedBlock(kotlinTheme, marker: #"DarkColorScheme\s*=\s*darkColorScheme\s*(\()"#))

        let kotlinLight = Self.parseKotlinColors(lightBlock)
        let kotlinDark = Self.parseKotlinColors(darkBlock)
        #expect(kotlinLight.count == 35)
        #expect(kotlinDark.count == 35)

        let swiftLight = Self.paletteColorDictionary(PasserelleColorPalette.light)
        let swiftDark = Self.paletteColorDictionary(PasserelleColorPalette.dark)

        #expect(swiftLight == kotlinLight)
        #expect(swiftDark == kotlinDark)
    }

    @Test("Spacing, Layout, and Shapes tokens match PasserelleTheme.kt")
    func spacingLayoutAndShapesMatchKotlinTheme() throws {
        let root = try Self.locateRepoRoot()
        let kotlinTheme = try Self.readFile(
            root,
            relativePath: "client/core/designsystem/src/commonMain/kotlin/fr/passerelle/client/core/designsystem/theme/PasserelleTheme.kt"
        )

        let spacingBlock = try #require(Self.extractBalancedBlock(kotlinTheme, marker: #"object\s+Spacing\s*(\{)"#))
        let kotlinSpacing = Self.parseKotlinFloatBlock(spacingBlock, unitSuffix: "dp")
        #expect(kotlinSpacing["xs"] == PasserelleSpacing.xs)
        #expect(kotlinSpacing["sm"] == PasserelleSpacing.sm)
        #expect(kotlinSpacing["md"] == PasserelleSpacing.md)
        #expect(kotlinSpacing["lg"] == PasserelleSpacing.lg)
        #expect(kotlinSpacing["xl"] == PasserelleSpacing.xl)
        #expect(kotlinSpacing["xxl"] == PasserelleSpacing.xxl)

        let layoutBlock = try #require(Self.extractBalancedBlock(kotlinTheme, marker: #"object\s+Layout\s*(\{)"#))
        let kotlinLayout = Self.parseKotlinFloatBlock(layoutBlock, unitSuffix: "dp")
        #expect(kotlinLayout["maxContentWidth"] == PasserelleLayout.maxContentWidth)
        #expect(kotlinLayout["maxFormWidth"] == PasserelleLayout.maxFormWidth)

        let shapesBlock = try #require(Self.extractBalancedBlock(kotlinTheme, marker: #"val\s+PasserelleShapes\s*=\s*Shapes\s*(\()"#))
        let kotlinShapes = Self.parseKotlinFloatBlock(shapesBlock, unitSuffix: "dp")
        #expect(kotlinShapes["extraSmall"] == PasserelleShapes.extraSmall)
        #expect(kotlinShapes["small"] == PasserelleShapes.small)
        #expect(kotlinShapes["medium"] == PasserelleShapes.medium)
        #expect(kotlinShapes["large"] == PasserelleShapes.large)
        #expect(kotlinShapes["extraLarge"] == PasserelleShapes.extraLarge)
    }

    // MARK: - 2. UiError ErrorMessageKey & L10n Parity

    @Test("ErrorMessageKey matches UiError.kt 1:1 and resolves non-empty FR & EN strings")
    func errorMessageKeysMatchAndResolveInFrenchAndEnglish() throws {
        let root = try Self.locateRepoRoot()
        let kotlinUiError = try Self.readFile(
            root,
            relativePath: "client/core/designsystem/src/commonMain/kotlin/fr/passerelle/client/core/designsystem/error/UiError.kt"
        )

        let enumBlock = try #require(Self.extractBalancedBlock(kotlinUiError, marker: #"enum\s+class\s+ErrorMessageKey\s*(\{)"#))
        let rawKotlinCases = Self.matches(in: enumBlock, pattern: #"^\s*([A-Z0-9_]+)\s*,?\s*$"#, options: [.anchorsMatchLines])
        let expectedCamelCases = Set(rawKotlinCases.map(Self.screamingSnakeToCamel))
        #expect(!expectedCamelCases.isEmpty)

        let swiftCaseNames = Set(ErrorMessageKey.allCases.map { String(describing: $0) })
        #expect(swiftCaseNames == expectedCamelCases)

        for key in ErrorMessageKey.allCases {
            let frValue = PasserelleL10n.string(forKey: key.localizationKey, locale: "fr")
            let enValue = PasserelleL10n.string(forKey: key.localizationKey, locale: "en")
            #expect(!frValue.isEmpty)
            #expect(!enValue.isEmpty)
            #expect(frValue != key.localizationKey)
            #expect(enValue != key.localizationKey)
        }
    }

    // MARK: - 3. Localization Keys Parity (values/strings.xml <-> *.lproj/Localizable.strings)

    @Test("French and English localization keys match Android strings.xml 1:1")
    func localizationKeysMatchKotlinXmlResources() throws {
        let root = try Self.locateRepoRoot()
        let kFrXml = try Self.readFile(
            root,
            relativePath: "client/core/designsystem/src/commonMain/composeResources/values/strings.xml"
        )
        let kEnXml = try Self.readFile(
            root,
            relativePath: "client/core/designsystem/src/commonMain/composeResources/values-en/strings.xml"
        )
        let sFrStrings = try Self.readFile(
            root,
            relativePath: "ios/PasserelleKit/Sources/PasserellePresentation/Resources/fr.lproj/Localizable.strings"
        )
        let sEnStrings = try Self.readFile(
            root,
            relativePath: "ios/PasserelleKit/Sources/PasserellePresentation/Resources/en.lproj/Localizable.strings"
        )

        let kFrKeys = Set(Self.matches(in: kFrXml, pattern: #"<string\s+name="([^"]+)""#))
        let kEnKeys = Set(Self.matches(in: kEnXml, pattern: #"<string\s+name="([^"]+)""#))
        let sFrKeys = Self.parseAppleStringsKeys(sFrStrings)
        let sEnKeys = Self.parseAppleStringsKeys(sEnStrings)

        #expect(!kFrKeys.isEmpty)
        #expect(kFrKeys == kEnKeys)
        #expect(sFrKeys == kFrKeys)
        #expect(sEnKeys == kEnKeys)
    }

    // MARK: - 4. Admin Audit Event Types Parity

    @Test("KnownAuditEventTypes.all matches AdminOpsModels.kt KNOWN_AUDIT_EVENT_TYPES 1:1")
    func auditEventTypesMatchKotlin() throws {
        let root = try Self.locateRepoRoot()
        let kotlinAdminOps = try Self.readFile(
            root,
            relativePath: "client/core/domain/src/commonMain/kotlin/fr/passerelle/client/core/domain/model/AdminOpsModels.kt"
        )

        let listBlock = try #require(
            Self.extractBalancedBlock(kotlinAdminOps, marker: #"KNOWN_AUDIT_EVENT_TYPES\s*:\s*List<String>\s*=\s*listOf\s*(\()"#)
        )
        let expectedEvents = Self.matches(in: listBlock, pattern: #""([^"]+)""#)
        #expect(!expectedEvents.isEmpty)
        #expect(KnownAuditEventTypes.all == expectedEvents)
    }

    // MARK: - 5. Settings Sections Parity

    @Test("availableSettingsSections matches SettingsContract.kt for admin (8) and user (3)")
    func settingsSectionsMatchKotlinContract() throws {
        let root = try Self.locateRepoRoot()
        let kotlinSettings = try Self.readFile(
            root,
            relativePath: "client/feature/settings/src/commonMain/kotlin/fr/passerelle/client/feature/settings/presentation/SettingsContract.kt"
        )

        let adminBlock = try #require(
            Self.extractBalancedBlock(kotlinSettings, marker: #"if\s*\(\s*isAdmin\s*\)\s*\{\s*listOf\s*(\()"#)
        )
        let userBlock = try #require(
            Self.extractBalancedBlock(kotlinSettings, marker: #"\}\s*else\s*\{\s*listOf\s*(\()"#)
        )

        let kotlinAdmin = Self.matches(in: adminBlock, pattern: #"SettingsSection\.([A-Z0-9_]+)"#)
            .map(Self.screamingSnakeToCamel)
        let kotlinUser = Self.matches(in: userBlock, pattern: #"SettingsSection\.([A-Z0-9_]+)"#)
            .map(Self.screamingSnakeToCamel)

        let swiftAdmin = availableSettingsSections(isAdmin: true).map(\.rawValue)
        let swiftUser = availableSettingsSections(isAdmin: false).map(\.rawValue)

        #expect(swiftAdmin.count == 8)
        #expect(swiftUser.count == 3)
        #expect(swiftAdmin == kotlinAdmin)
        #expect(swiftUser == kotlinUser)
    }

    // MARK: - 6. API Endpoints Parity

    @Test("APIEndpoints covers all core /api/v1/ routes from KMP repositories")
    func apiEndpointsCoverAllKotlinRoutes() throws {
        let root = try Self.locateRepoRoot()
        let kDataDir = root.appendingPathComponent(
            "client/core/data/src/commonMain/kotlin/fr/passerelle/client/core/data",
            isDirectory: true
        )

        let kotlinFiles = try Self.collectKotlinFiles(in: kDataDir)
        var kotlinRoutes: Set<String> = []
        for fileUrl in kotlinFiles {
            let content = try String(contentsOf: fileUrl, encoding: .utf8)
            for rawRoute in Self.matches(in: content, pattern: #""\$[A-Za-z0-9_]+(/api/v1/[^"]+)""#) {
                kotlinRoutes.insert(Self.normalizeKotlinRoute(rawRoute))
            }
        }

        #expect(!kotlinRoutes.isEmpty)

        let swiftRoutes: Set<String> = [
            APIEndpoints.authStatus,
            APIEndpoints.authSetup,
            APIEndpoints.authLogin,
            APIEndpoints.authRefresh,
            APIEndpoints.authLogout,
            APIEndpoints.authMe,
            APIEndpoints.authPassword,
            APIEndpoints.authSessions,
            APIEndpoints.authSession(id: "{id}").replacingOccurrences(of: "%7Bid%7D", with: "{id}"),
            APIEndpoints.invitePreview(token: "{id}").replacingOccurrences(of: "%7Bid%7D", with: "{id}"),
            APIEndpoints.inviteAccept(token: "{id}").replacingOccurrences(of: "%7Bid%7D", with: "{id}"),
            APIEndpoints.twoFactorVerify,
            APIEndpoints.twoFactorWebAuthnAuthenticateStart,
            APIEndpoints.twoFactorWebAuthnAuthenticateFinish,
            APIEndpoints.twoFactorOnboardingTotpSetup,
            APIEndpoints.twoFactorOnboardingTotpConfirm,
            APIEndpoints.twoFactorOnboardingWebAuthnStart,
            APIEndpoints.twoFactorOnboardingWebAuthnFinish,
            APIEndpoints.twoFactorStatus,
            APIEndpoints.twoFactorTotpSetup,
            APIEndpoints.twoFactorTotpConfirm,
            APIEndpoints.twoFactorTotpDisable,
            APIEndpoints.twoFactorRecoveryCodesRegenerate,
            APIEndpoints.twoFactorWebAuthnRegisterStart,
            APIEndpoints.twoFactorWebAuthnRegisterFinish,
            APIEndpoints.twoFactorSecurityKey(id: "{id}").replacingOccurrences(of: "%7Bid%7D", with: "{id}"),
            APIEndpoints.securityPolicy,
            APIEndpoints.files,
            APIEndpoints.filesSearch,
            APIEndpoints.filesThumbnail,
            APIEndpoints.filesContent,
            APIEndpoints.filesDownloadTicket,
            APIEndpoints.filesDownload,
            APIEndpoints.filesRename,
            APIEndpoints.filesDeletePreview,
            APIEndpoints.filesDelete,
            APIEndpoints.filesCopy,
            APIEndpoints.filesMove,
            APIEndpoints.filesMkdir,
            APIEndpoints.filesUpload,
            APIEndpoints.shares,
            APIEndpoints.sharesCollection,
            APIEndpoints.sharesText,
            APIEndpoints.sharesUpload,
            APIEndpoints.share(id: "{id}").replacingOccurrences(of: "%7Bid%7D", with: "{id}"),
            APIEndpoints.shareQr(id: "{id}").replacingOccurrences(of: "%7Bid%7D", with: "{id}"),
            APIEndpoints.fileRequests,
            APIEndpoints.fileRequest(id: "{id}").replacingOccurrences(of: "%7Bid%7D", with: "{id}"),
            APIEndpoints.fileRequestQr(id: "{id}").replacingOccurrences(of: "%7Bid%7D", with: "{id}"),
            APIEndpoints.roots,
            APIEndpoints.root(id: "{id}").replacingOccurrences(of: "%7Bid%7D", with: "{id}"),
            APIEndpoints.users,
            APIEndpoints.userInvites,
            APIEndpoints.user(id: "{id}").replacingOccurrences(of: "%7Bid%7D", with: "{id}"),
            APIEndpoints.userResetPassword(id: "{id}").replacingOccurrences(of: "%7Bid%7D", with: "{id}"),
            APIEndpoints.userResetTwoFactor(id: "{id}").replacingOccurrences(of: "%7Bid%7D", with: "{id}"),
            APIEndpoints.userInvite(id: "{id}").replacingOccurrences(of: "%7Bid%7D", with: "{id}"),
            APIEndpoints.apiTokens,
            APIEndpoints.apiToken(id: "{id}").replacingOccurrences(of: "%7Bid%7D", with: "{id}"),
            APIEndpoints.adminAudit,
            APIEndpoints.adminWebhooks,
            APIEndpoints.adminStorage,
            APIEndpoints.adminStorageCleanup,
            APIEndpoints.adminWebhook(id: "{id}").replacingOccurrences(of: "%7Bid%7D", with: "{id}"),
            APIEndpoints.adminWebhookTest(id: "{id}").replacingOccurrences(of: "%7Bid%7D", with: "{id}"),
        ]

        let missingRoutes = kotlinRoutes.subtracting(swiftRoutes).sorted()
        #expect(missingRoutes.isEmpty)
        #expect(APIEndpoints.health == "/health")
    }

    // MARK: - Helpers

    private enum ParityError: Error {
        case repoRootNotFound(String)
    }

    private static func extractBalancedBlock(_ text: String, marker: String) -> String? {
        guard let regex = try? NSRegularExpression(pattern: marker),
              let match = regex.firstMatch(in: text, range: NSRange(text.startIndex..., in: text)),
              match.numberOfRanges > 1,
              let parenRange = Range(match.range(at: 1), in: text) else {
            return nil
        }

        let openChar = text[parenRange.lowerBound]
        let closeChar: Character = openChar == "(" ? ")" : "}"
        var depth = 0
        var index = parenRange.lowerBound
        while index < text.endIndex {
            let ch = text[index]
            if ch == openChar {
                depth += 1
            } else if ch == closeChar {
                depth -= 1
                if depth == 0 {
                    let afterOpen = text.index(after: parenRange.lowerBound)
                    return String(text[afterOpen..<index])
                }
            }
            index = text.index(after: index)
        }
        return nil
    }

    private static func matches(
        in text: String,
        pattern: String,
        options: NSRegularExpression.Options = []
    ) -> [String] {
        guard let regex = try? NSRegularExpression(pattern: pattern, options: options) else {
            return []
        }
        let nsRange = NSRange(text.startIndex..., in: text)
        return regex.matches(in: text, range: nsRange).compactMap { match in
            guard match.numberOfRanges > 1,
                  let range = Range(match.range(at: 1), in: text) else {
                return nil
            }
            return String(text[range])
        }
    }

    private static func parseKotlinColors(_ block: String) -> [String: String] {
        guard let regex = try? NSRegularExpression(pattern: #"([A-Za-z0-9_]+)\s*=\s*Color\(0xFF([0-9A-Fa-f]{6})\)"#) else {
            return [:]
        }
        var result: [String: String] = [:]
        let nsRange = NSRange(block.startIndex..., in: block)
        for match in regex.matches(in: block, range: nsRange) {
            if let keyRange = Range(match.range(at: 1), in: block),
               let hexRange = Range(match.range(at: 2), in: block) {
                result[String(block[keyRange])] = "#" + String(block[hexRange]).uppercased()
            }
        }
        return result
    }

    private static func parseKotlinFloatBlock(_ block: String, unitSuffix: String) -> [String: Double] {
        let pattern = "(?:val\\s+)?([A-Za-z0-9_]+)\\s*=\\s*(?:RoundedCornerShape\\()?(\\d+(?:\\.\\d+)?)\\.\(unitSuffix)"
        guard let regex = try? NSRegularExpression(pattern: pattern) else {
            return [:]
        }
        var result: [String: Double] = [:]
        let nsRange = NSRange(block.startIndex..., in: block)
        for match in regex.matches(in: block, range: nsRange) {
            if let keyRange = Range(match.range(at: 1), in: block),
               let valRange = Range(match.range(at: 2), in: block),
               let value = Double(block[valRange]) {
                result[String(block[keyRange])] = value
            }
        }
        return result
    }

    private static func paletteColorDictionary(_ palette: PasserelleColorPalette) -> [String: String] {
        [
            "primary": palette.primary.hexString,
            "onPrimary": palette.onPrimary.hexString,
            "primaryContainer": palette.primaryContainer.hexString,
            "onPrimaryContainer": palette.onPrimaryContainer.hexString,
            "secondary": palette.secondary.hexString,
            "onSecondary": palette.onSecondary.hexString,
            "secondaryContainer": palette.secondaryContainer.hexString,
            "onSecondaryContainer": palette.onSecondaryContainer.hexString,
            "tertiary": palette.tertiary.hexString,
            "onTertiary": palette.onTertiary.hexString,
            "tertiaryContainer": palette.tertiaryContainer.hexString,
            "onTertiaryContainer": palette.onTertiaryContainer.hexString,
            "error": palette.error.hexString,
            "onError": palette.onError.hexString,
            "errorContainer": palette.errorContainer.hexString,
            "onErrorContainer": palette.onErrorContainer.hexString,
            "background": palette.background.hexString,
            "onBackground": palette.onBackground.hexString,
            "surface": palette.surface.hexString,
            "onSurface": palette.onSurface.hexString,
            "surfaceVariant": palette.surfaceVariant.hexString,
            "onSurfaceVariant": palette.onSurfaceVariant.hexString,
            "outline": palette.outline.hexString,
            "outlineVariant": palette.outlineVariant.hexString,
            "surfaceDim": palette.surfaceDim.hexString,
            "surfaceBright": palette.surfaceBright.hexString,
            "surfaceContainerLowest": palette.surfaceContainerLowest.hexString,
            "surfaceContainerLow": palette.surfaceContainerLow.hexString,
            "surfaceContainer": palette.surfaceContainer.hexString,
            "surfaceContainerHigh": palette.surfaceContainerHigh.hexString,
            "surfaceContainerHighest": palette.surfaceContainerHighest.hexString,
            "inverseSurface": palette.inverseSurface.hexString,
            "inverseOnSurface": palette.inverseOnSurface.hexString,
            "inversePrimary": palette.inversePrimary.hexString,
            "surfaceTint": palette.surfaceTint.hexString,
        ]
    }

    private static func screamingSnakeToCamel(_ raw: String) -> String {
        let parts = raw.split(separator: "_").map { $0.lowercased() }
        guard let first = parts.first else { return "" }
        let rest = parts.dropFirst().map { part -> String in
            guard let head = part.first else { return "" }
            return String(head).uppercased() + part.dropFirst()
        }
        return ([first] + rest).joined()
    }

    private static func parseAppleStringsKeys(_ content: String) -> Set<String> {
        let lines = content.components(separatedBy: .newlines)
        var keys: Set<String> = []
        for line in lines {
            let trimmed = line.trimmingCharacters(in: .whitespaces)
            if trimmed.isEmpty || trimmed.hasPrefix("/*") || trimmed.hasPrefix("//") {
                continue
            }
            if let key = matches(in: trimmed, pattern: #"^"([^"]+)"\s*="#).first {
                keys.insert(key)
            }
        }
        return keys
    }

    private static func collectKotlinFiles(in directory: URL) throws -> [URL] {
        let enumerator = FileManager.default.enumerator(
            at: directory,
            includingPropertiesForKeys: [.isRegularFileKey]
        )
        var files: [URL] = []
        while let next = enumerator?.nextObject() as? URL {
            if next.pathExtension == "kt" {
                files.append(next)
            }
        }
        return files
    }

    private static func normalizeKotlinRoute(_ route: String) -> String {
        guard let regex = try? NSRegularExpression(pattern: #"\$(?:\{[^}]+\}|[A-Za-z0-9_]+)"#) else {
            return route
        }
        let range = NSRange(route.startIndex..., in: route)
        return regex.stringByReplacingMatches(in: route, range: range, withTemplate: "{id}")
    }
}
