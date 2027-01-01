import Foundation

/// Presentation formatting helpers synchronized with KMP `FormatUtils.kt` and file/audit timestamp formatters.
public enum PasserelleFormat: Sendable {
    public static func fileSize(_ bytes: Int64?) -> String {
        guard let bytes, bytes >= 0 else {
            return ""
        }
        if bytes < 1024 {
            return "\(bytes) o"
        }
        let units = ["Ko", "Mo", "Go", "To"]
        var value = Double(bytes)
        var unitIndex = -1
        while value >= 1024.0 && unitIndex < units.count - 1 {
            value /= 1024.0
            unitIndex += 1
        }
        let tenths = Int64(value * 10.0)
        let whole = tenths / 10
        let fraction = tenths % 10
        let text = fraction == 0 ? "\(whole)" : "\(whole).\(fraction)"
        return "\(text) \(units[unitIndex])"
    }

    public static func modifiedTimestamp(
        _ date: Date,
        timeZone: TimeZone = .current
    ) -> String {
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = timeZone
        let components = calendar.dateComponents([.year, .month, .day, .hour, .minute], from: date)
        let year = components.year ?? 1970
        let month = twoDigits(components.month ?? 1)
        let day = twoDigits(components.day ?? 1)
        let hour = twoDigits(components.hour ?? 0)
        let minute = twoDigits(components.minute ?? 0)
        return "\(year)-\(month)-\(day) \(hour):\(minute)"
    }

    public static func shortDate(
        _ date: Date,
        locale: Locale = .current,
        timeZone: TimeZone = .current
    ) -> String {
        let formatter = DateFormatter()
        formatter.calendar = Calendar(identifier: .gregorian)
        formatter.locale = locale
        formatter.timeZone = timeZone
        formatter.dateStyle = .medium
        formatter.timeStyle = .short
        return formatter.string(from: date)
    }

    public static func relativeDate(
        _ date: Date,
        relativeTo referenceDate: Date = Date(),
        locale: Locale = .current
    ) -> String {
        let deltaSeconds = Int64(date.timeIntervalSince(referenceDate))
        let absSeconds = deltaSeconds < 0 ? -deltaSeconds : deltaSeconds
        let isFrench = PasserelleLocale.resolve(from: locale) == .fr

        if absSeconds < 60 {
            return isFrench ? "à l’instant" : "just now"
        }
        let minutes = absSeconds / 60
        if minutes < 60 {
            if isFrench {
                return deltaSeconds >= 0 ? "dans \(minutes) min" : "il y a \(minutes) min"
            }
            return deltaSeconds >= 0 ? "in \(minutes)m" : "\(minutes)m ago"
        }
        let hours = minutes / 60
        if hours < 24 {
            if isFrench {
                return deltaSeconds >= 0 ? "dans \(hours) h" : "il y a \(hours) h"
            }
            return deltaSeconds >= 0 ? "in \(hours)h" : "\(hours)h ago"
        }
        let days = hours / 24
        if isFrench {
            return deltaSeconds >= 0 ? "dans \(days) j" : "il y a \(days) j"
        }
        return deltaSeconds >= 0 ? "in \(days)d" : "\(days)d ago"
    }

    public static func duration(seconds: Int64) -> String {
        let clamped = max(0, seconds)
        if clamped < 60 {
            return "\(clamped)s"
        }
        let totalMinutes = clamped / 60
        if totalMinutes < 60 {
            return "\(totalMinutes)m"
        }
        let totalHours = totalMinutes / 60
        let remainingMinutes = totalMinutes % 60
        if totalHours < 24 {
            return remainingMinutes == 0 ? "\(totalHours)h" : "\(totalHours)h \(remainingMinutes)m"
        }
        let days = totalHours / 24
        let remainingHours = totalHours % 24
        return remainingHours == 0 ? "\(days)d" : "\(days)d \(remainingHours)h"
    }

    private static func twoDigits(_ value: Int) -> String {
        value < 10 ? "0\(value)" : "\(value)"
    }
}
