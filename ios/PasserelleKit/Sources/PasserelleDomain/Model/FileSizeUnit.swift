import Foundation

public enum FileSizeUnit: Int64, Equatable, Sendable, CaseIterable {
    case kb = 1024
    case mb = 1_048_576
    case gb = 1_073_741_824

    public var bytesPerUnit: Int64 { rawValue }

    public static let defaultUnit: FileSizeUnit = .gb

    public func parseToBytes(_ input: String) -> Int64? {
        let trimmed = input.trimmingCharacters(in: .whitespacesAndNewlines)
        if trimmed.isEmpty {
            return nil
        }

        if let asLong = Int64(trimmed) {
            if asLong <= 0 {
                return asLong
            }
            if asLong > Int64.max / bytesPerUnit {
                return nil
            }
            return asLong * bytesPerUnit
        }

        guard let asDouble = Double(trimmed.replacingOccurrences(of: ",", with: ".")),
              asDouble.isFinite else {
            return nil
        }
        if asDouble <= 0.0 {
            return 0
        }

        let scaled = asDouble * Double(bytesPerUnit)
        guard scaled.isFinite, scaled < Double(Int64.max) else {
            return nil
        }
        let rounded = scaled.rounded(.toNearestOrAwayFromZero)
        guard rounded < Double(Int64.max) else {
            return nil
        }
        return max(1, Int64(rounded))
    }

    public static func fromBytes(_ bytes: Int64) -> (String, FileSizeUnit) {
        if bytes <= 0 {
            return ("", defaultUnit)
        }

        let descending: [FileSizeUnit] = [.gb, .mb, .kb]
        for unit in descending {
            if bytes >= unit.bytesPerUnit && bytes % unit.bytesPerUnit == 0 {
                return (String(bytes / unit.bytesPerUnit), unit)
            }
        }

        let unit = descending.first { bytes >= $0.bytesPerUnit } ?? .kb
        let roundedHundredths = Int64(((Double(bytes) / Double(unit.bytesPerUnit)) * 100.0).rounded(.toNearestOrAwayFromZero))
        let whole = roundedHundredths / 100
        let frac = roundedHundredths % 100
        let text: String
        if whole == 0 && frac == 0 {
            text = "1"
        } else if frac == 0 {
            text = "\(whole)"
        } else if frac % 10 == 0 {
            text = "\(whole).\(frac / 10)"
        } else {
            let paddedFrac = frac < 10 ? "0\(frac)" : "\(frac)"
            text = "\(whole).\(paddedFrac)"
        }
        return (text, unit)
    }
}
