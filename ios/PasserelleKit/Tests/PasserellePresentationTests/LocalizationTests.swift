import Foundation
import Testing
@testable import PasserellePresentation

@Suite("Localization")
struct LocalizationTests {
    @Test("Resolves French and English keys including positional format arguments")
    func resolvesFrenchAndEnglishKeys() {
        #expect(PasserelleL10n.string(forKey: "nav_files", locale: "fr") == "Explorateur")
        #expect(PasserelleL10n.string(forKey: "nav_files", locale: "en") == "Explorer")
        #expect(PasserelleL10n.string(forKey: "files_empty_search", locale: "en", arguments: ["vacances"]) == #"No results for "vacances""#)
        #expect(PasserelleL10n.string(forKey: "shares_downloads_quota", locale: "fr", arguments: [Int64(3), Int64(10)]) == "3 / 10 téléchargements")
        #expect(PasserelleL10n.string(forKey: "upload_progress_label", locale: "en", arguments: [Int64(2), Int64(5), "photo.jpg"]) == "Uploading 2/5: photo.jpg")
    }

    @Test("Every ErrorMessageKey resolves to a non-empty string in both FR and EN")
    func allErrorKeysResolveInBothLocales() {
        for errorKey in ErrorMessageKey.allCases {
            let fr = PasserelleL10n.string(forKey: errorKey.localizationKey, locale: "fr")
            let en = PasserelleL10n.string(forKey: errorKey.localizationKey, locale: "en")
            #expect(!fr.isEmpty && fr != errorKey.localizationKey)
            #expect(!en.isEmpty && en != errorKey.localizationKey)
        }
    }
}
