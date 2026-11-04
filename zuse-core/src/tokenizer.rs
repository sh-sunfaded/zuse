//! 文の分割。正書法（ß・ウムラウト）は右密に入力どおり。

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct Token {
    pub text: String,
    pub position: usize,
    /// 句読点かどうか。
    pub interp: bool,
}

/// 文をトークン列に分割する。トークナイザは失敗しない。
pub fn tokenisiere(zeile: &str) -> Vec<Token> {
    let mut out: Vec<Token> = Vec::new();
    let mut cur = String::new();
    let mut start = 0usize;
    for (i, c) in zeile.char_indices() {
        if c.is_alphabetic() || c.is_ascii_digit() {
            if cur.is_empty() {
                start = i;
            }
            cur.push(c);
        } else {
            if !cur.is_empty() {
                out.push(Token {
                    text: std::mem::take(&mut cur),
                    position: start,
                    interp: false,
                });
            }
            if matches!(c, '.' | ',' | '!' | '?') {
                out.push(Token {
                    text: c.to_string(),
                    position: i,
                    interp: true,
                });
            }
        }
    }
    if !cur.is_empty() {
        out.push(Token {
            text: cur,
            position: start,
            interp: false,
        });
    }
    out
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn split_and_punct() {
        let toks = tokenisiere("Der Hund jagt die Katze.");
        let worte: Vec<&str> = toks
            .iter()
            .filter(|t| !t.interp)
            .map(|t| t.text.as_str())
            .collect();
        assert_eq!(worte, vec!["Der", "Hund", "jagt", "die", "Katze"]);
        assert_eq!(toks.last().map(|t| t.text.as_str()), Some("."));
    }

    #[test]
    fn orthography_verbatim() {
        let toks = tokenisiere("Die Katze beißt, oder?");
        let worte: Vec<&str> = toks
            .iter()
            .filter(|t| !t.interp)
            .map(|t| t.text.as_str())
            .collect();
        assert_eq!(worte, vec!["Die", "Katze", "beißt", "oder"]);
    }

    #[test]
    fn digits() {
        let toks = tokenisiere("Berechne 5 mal 3.");
        let worte: Vec<&str> = toks
            .iter()
            .filter(|t| !t.interp)
            .map(|t| t.text.as_str())
            .collect();
        assert_eq!(worte, vec!["Berechne", "5", "mal", "3"]);
    }
}
