//! Human-readable TTL duration parser.

use crate::CliError;

/// Parses strings such as `30m`, `24h`, `7d`, `1w`, `3600s`, or raw seconds into positive seconds.
pub fn parse_duration_secs(input: &str) -> Result<u64, CliError> {
    let trimmed = input.trim();
    if trimmed.is_empty() {
        return Err(CliError::InvalidDuration(input.to_string()));
    }

    let (num_part, multiplier) = match trimmed.chars().last() {
        Some(ch) if ch.is_ascii_alphabetic() => {
            let unit = ch.to_ascii_lowercase();
            let factor = match unit {
                's' => 1u64,
                'm' => 60,
                'h' => 3_600,
                'd' => 86_400,
                'w' => 604_800,
                _ => return Err(CliError::InvalidDuration(input.to_string())),
            };
            (&trimmed[..trimmed.len() - ch.len_utf8()], factor)
        }
        Some(_) => (trimmed, 1u64),
        None => return Err(CliError::InvalidDuration(input.to_string())),
    };

    if num_part.is_empty() || !num_part.bytes().all(|b| b.is_ascii_digit()) {
        return Err(CliError::InvalidDuration(input.to_string()));
    }

    let value = num_part
        .parse::<u64>()
        .map_err(|_| CliError::InvalidDuration(input.to_string()))?;
    let total = value
        .checked_mul(multiplier)
        .ok_or_else(|| CliError::InvalidDuration(input.to_string()))?;

    if total == 0 {
        return Err(CliError::InvalidDuration(input.to_string()));
    }

    Ok(total)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn parses_valid_human_durations() {
        assert_eq!(parse_duration_secs("30m").ok(), Some(1_800));
        assert_eq!(parse_duration_secs("24h").ok(), Some(86_400));
        assert_eq!(parse_duration_secs("7d").ok(), Some(604_800));
        assert_eq!(parse_duration_secs("1w").ok(), Some(604_800));
        assert_eq!(parse_duration_secs("3600s").ok(), Some(3_600));
        assert_eq!(parse_duration_secs("120").ok(), Some(120));
        assert_eq!(parse_duration_secs(" 2H ").ok(), Some(7_200));
    }

    #[test]
    fn rejects_invalid_or_non_positive_durations() {
        assert!(parse_duration_secs("").is_err());
        assert!(parse_duration_secs("0").is_err());
        assert!(parse_duration_secs("0h").is_err());
        assert!(parse_duration_secs("-5m").is_err());
        assert!(parse_duration_secs("10x").is_err());
        assert!(parse_duration_secs("abc").is_err());
        assert!(parse_duration_secs("99999999999999999999w").is_err());
    }
}
