import Foundation
import Testing
@testable import PasserellePresentation

@Suite("FormatUtils")
struct FormatUtilsTests {
    @Test("fileSize matches KMP formatFileSize across nil, negative, bytes, and binary units")
    func fileSizeParity() {
        #expect(PasserelleFormat.fileSize(nil) == "")
        #expect(PasserelleFormat.fileSize(-1) == "")
        #expect(PasserelleFormat.fileSize(0) == "0 o")
        #expect(PasserelleFormat.fileSize(512) == "512 o")
        #expect(PasserelleFormat.fileSize(1024) == "1 Ko")
        #expect(PasserelleFormat.fileSize(1536) == "1.5 Ko")
        #expect(PasserelleFormat.fileSize(1024 * 1024) == "1 Mo")
        #expect(PasserelleFormat.fileSize(1_500_000_000) == "1.3 Go")
        #expect(PasserelleFormat.fileSize(2 * 1024 * 1024 * 1024 * 1024) == "2 To")
    }

    @Test("modifiedTimestamp formats date with zero-padded components in given time zone")
    func modifiedTimestampFormatting() throws {
        let date = Date(timeIntervalSince1970: 1_767_600_299) // 2026-01-05T08:04:59Z
        let utc = try #require(TimeZone(secondsFromGMT: 0))
        let plusOne = try #require(TimeZone(secondsFromGMT: 3600))

        #expect(PasserelleFormat.modifiedTimestamp(date, timeZone: utc) == "2026-01-05 08:04")
        #expect(PasserelleFormat.modifiedTimestamp(date, timeZone: plusOne) == "2026-01-05 09:04")
    }

    @Test("relativeDate formats past and future offsets in French and English")
    func relativeDateFormatting() {
        let base = Date(timeIntervalSince1970: 1_767_600_000)
        #expect(PasserelleFormat.relativeDate(base.addingTimeInterval(-10), relativeTo: base, locale: Locale(identifier: "en")) == "just now")
        #expect(PasserelleFormat.relativeDate(base.addingTimeInterval(-10), relativeTo: base, locale: Locale(identifier: "fr")) == "à l’instant")
        #expect(PasserelleFormat.relativeDate(base.addingTimeInterval(-120), relativeTo: base, locale: Locale(identifier: "en")) == "2m ago")
        #expect(PasserelleFormat.relativeDate(base.addingTimeInterval(7200), relativeTo: base, locale: Locale(identifier: "fr")) == "dans 2 h")
    }

    @Test("duration formats seconds, minutes, hours, and days cleanly")
    func durationFormatting() {
        #expect(PasserelleFormat.duration(seconds: 45) == "45s")
        #expect(PasserelleFormat.duration(seconds: 300) == "5m")
        #expect(PasserelleFormat.duration(seconds: 3600) == "1h")
        #expect(PasserelleFormat.duration(seconds: 5400) == "1h 30m")
        #expect(PasserelleFormat.duration(seconds: 86_400 * 7) == "7d")
    }
}
