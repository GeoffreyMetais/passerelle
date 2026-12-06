//! Pure domain text normalization and multi-token search matching.

/// Normalizes text for case-insensitive and accent/diacritic-insensitive search matching.
pub fn normalize_search_text(input: &str) -> String {
    let mut out = String::with_capacity(input.len());
    for ch in input.chars() {
        // Skip Unicode combining diacritical marks (NFD decomposed accents).
        if ('\u{0300}'..='\u{036F}').contains(&ch) {
            continue;
        }
        for lower in ch.to_lowercase() {
            match lower {
                'à' | 'á' | 'â' | 'ã' | 'ä' | 'å' | 'ā' | 'ă' | 'ą' => out.push('a'),
                'ç' | 'ć' | 'ĉ' | 'ċ' | 'č' => out.push('c'),
                'ď' | 'đ' => out.push('d'),
                'è' | 'é' | 'ê' | 'ë' | 'ē' | 'ĕ' | 'ė' | 'ę' | 'ě' => out.push('e'),
                'ĝ' | 'ğ' | 'ġ' | 'ģ' => out.push('g'),
                'ĥ' | 'ħ' => out.push('h'),
                'ì' | 'í' | 'î' | 'ï' | 'ĩ' | 'ī' | 'ĭ' | 'į' | 'ı' => out.push('i'),
                'ĵ' => out.push('j'),
                'ķ' => out.push('k'),
                'ĺ' | 'ļ' | 'ľ' | 'ŀ' | 'ł' => out.push('l'),
                'ñ' | 'ń' | 'ņ' | 'ň' => out.push('n'),
                'ò' | 'ó' | 'ô' | 'õ' | 'ö' | 'ø' | 'ō' | 'ŏ' | 'ő' => out.push('o'),
                'ŕ' | 'ŗ' | 'ř' => out.push('r'),
                'ś' | 'ŝ' | 'ş' | 'š' => out.push('s'),
                'ţ' | 'ť' | 'ŧ' => out.push('t'),
                'ù' | 'ú' | 'û' | 'ü' | 'ũ' | 'ū' | 'ŭ' | 'ů' | 'ű' | 'ų' => {
                    out.push('u')
                }
                'ŵ' => out.push('w'),
                'ý' | 'ÿ' | 'ŷ' => out.push('y'),
                'ź' | 'ż' | 'ž' => out.push('z'),
                'æ' => out.push_str("ae"),
                'œ' => out.push_str("oe"),
                'ß' => out.push_str("ss"),
                other => out.push(other),
            }
        }
    }
    out
}

/// Splits a raw query into normalized whitespace-separated tokens and indicates whether
/// matching should target the full relative path (when any token contains `/`).
pub fn tokenize_query(raw_query: &str) -> (Vec<String>, bool) {
    let tokens: Vec<String> = raw_query
        .split_whitespace()
        .map(normalize_search_text)
        .filter(|t| !t.is_empty())
        .collect();
    let match_path = tokens.iter().any(|t| t.contains('/'));
    (tokens, match_path)
}

/// Checks whether pre-normalized filename / path match all normalized tokens.
pub fn matches_normalized(
    normalized_name: &str,
    normalized_path: &str,
    tokens: &[String],
    match_path: bool,
) -> bool {
    if tokens.is_empty() {
        return false;
    }
    let haystack = if match_path {
        normalized_path
    } else {
        normalized_name
    };
    tokens.iter().all(|token| haystack.contains(token.as_str()))
}

/// Convenience helper for matching raw filename and relative path against a raw query.
pub fn matches_search_query(name: &str, relative_path: &str, raw_query: &str) -> bool {
    let (tokens, match_path) = tokenize_query(raw_query);
    if tokens.is_empty() {
        return false;
    }
    let norm_name = normalize_search_text(name);
    let norm_path = normalize_search_text(relative_path);
    matches_normalized(&norm_name, &norm_path, &tokens, match_path)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn normalizes_accents_case_and_ligatures() {
        assert_eq!(
            normalize_search_text("Été_À_Çà_Œuvre.JPG"),
            "ete_a_ca_oeuvre.jpg"
        );
        assert_eq!(normalize_search_text("e\u{0301}te\u{0301}"), "ete");
    }

    #[test]
    fn matches_multi_tokens_on_name_and_path_when_slash_present() {
        assert!(matches_search_query(
            "Plage_Été_2025.jpg",
            "Photos/Été 2025/Plage_Été_2025.jpg",
            "plage ete"
        ));
        assert!(!matches_search_query(
            "notes.pdf",
            "Photos/Été 2025/notes.pdf",
            "photos notes"
        ));
        assert!(matches_search_query(
            "notes.pdf",
            "Photos/Été 2025/notes.pdf",
            "photos/ete notes"
        ));
    }
}
