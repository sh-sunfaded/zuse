//! エラー型。§10.1 の全コードを variant として列挙する（#[non_exhaustive] は付けない）。
//! 構造は { code, art, text, position? }。ユーザーに見えるのは text のみ。

use std::fmt;

use thiserror::Error;

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum FehlerArt {
    Lexikon,
    Syntax,
    Kongruenz,
    Valenz,
    Makro,
    Referenz,
    Ausfuehrung,
    Inferenz,
}

impl FehlerArt {
    pub fn name(self) -> &'static str {
        match self {
            FehlerArt::Lexikon => "Lexikon",
            FehlerArt::Syntax => "Syntax",
            FehlerArt::Kongruenz => "Kongruenz",
            FehlerArt::Valenz => "Valenz",
            FehlerArt::Makro => "Makro",
            FehlerArt::Referenz => "Referenz",
            FehlerArt::Ausfuehrung => "Ausführung",
            FehlerArt::Inferenz => "Inferenz",
        }
    }
}

impl fmt::Display for FehlerArt {
    fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
        f.write_str(self.name())
    }
}

/// ドイツ語引用符 „…" (開き U+201E、閉じ ASCII ")。
pub fn zitat(s: &str) -> String {
    format!("„{s}\"")
}

/// 全エラーコードを variant として持つエラー enum。exhaustive match を強制する。
#[derive(Debug, Clone, Error, PartialEq, Eq)]
pub enum Fehler {
    #[error("{text}")]
    E100 {
        text: String,
        position: Option<usize>,
    },
    #[error("{text}")]
    E200 {
        text: String,
        position: Option<usize>,
    },
    #[error("{text}")]
    E201 {
        text: String,
        position: Option<usize>,
    },
    #[error("{text}")]
    E202 {
        text: String,
        position: Option<usize>,
    },
    #[error("{text}")]
    E210 {
        text: String,
        position: Option<usize>,
    },
    #[error("{text}")]
    E300 {
        text: String,
        position: Option<usize>,
    },
    #[error("{text}")]
    E301 {
        text: String,
        position: Option<usize>,
    },
    #[error("{text}")]
    E310 {
        text: String,
        position: Option<usize>,
    },
    #[error("{text}")]
    E400 {
        text: String,
        position: Option<usize>,
    },
    #[error("{text}")]
    E401 {
        text: String,
        position: Option<usize>,
    },
    #[error("{text}")]
    E500 {
        text: String,
        position: Option<usize>,
    },
    #[error("{text}")]
    E600 {
        text: String,
        position: Option<usize>,
    },
}

impl Fehler {
    pub fn code(&self) -> &'static str {
        match self {
            Fehler::E100 { .. } => "E100",
            Fehler::E200 { .. } => "E200",
            Fehler::E201 { .. } => "E201",
            Fehler::E202 { .. } => "E202",
            Fehler::E210 { .. } => "E210",
            Fehler::E300 { .. } => "E300",
            Fehler::E301 { .. } => "E301",
            Fehler::E310 { .. } => "E310",
            Fehler::E400 { .. } => "E400",
            Fehler::E401 { .. } => "E401",
            Fehler::E500 { .. } => "E500",
            Fehler::E600 { .. } => "E600",
        }
    }

    pub fn art(&self) -> FehlerArt {
        match self {
            Fehler::E100 { .. } => FehlerArt::Lexikon,
            Fehler::E200 { .. } | Fehler::E201 { .. } | Fehler::E202 { .. } => FehlerArt::Syntax,
            Fehler::E210 { .. } => FehlerArt::Kongruenz,
            Fehler::E300 { .. } | Fehler::E301 { .. } => FehlerArt::Valenz,
            Fehler::E310 { .. } => FehlerArt::Makro,
            Fehler::E400 { .. } | Fehler::E401 { .. } => FehlerArt::Referenz,
            Fehler::E500 { .. } => FehlerArt::Ausfuehrung,
            Fehler::E600 { .. } => FehlerArt::Inferenz,
        }
    }

    pub fn text(&self) -> &str {
        match self {
            Fehler::E100 { text, .. }
            | Fehler::E200 { text, .. }
            | Fehler::E201 { text, .. }
            | Fehler::E202 { text, .. }
            | Fehler::E210 { text, .. }
            | Fehler::E300 { text, .. }
            | Fehler::E301 { text, .. }
            | Fehler::E310 { text, .. }
            | Fehler::E400 { text, .. }
            | Fehler::E401 { text, .. }
            | Fehler::E500 { text, .. }
            | Fehler::E600 { text, .. } => text,
        }
    }

    pub fn position(&self) -> Option<usize> {
        match self {
            Fehler::E100 { position, .. }
            | Fehler::E200 { position, .. }
            | Fehler::E201 { position, .. }
            | Fehler::E202 { position, .. }
            | Fehler::E210 { position, .. }
            | Fehler::E300 { position, .. }
            | Fehler::E301 { position, .. }
            | Fehler::E310 { position, .. }
            | Fehler::E400 { position, .. }
            | Fehler::E401 { position, .. }
            | Fehler::E500 { position, .. }
            | Fehler::E600 { position, .. } => *position,
        }
    }

    pub fn e100(wort: &str, position: Option<usize>) -> Self {
        Fehler::E100 {
            text: format!(
                "Ich kenne das Wort {} nicht. Definiere es zuerst mit {}.",
                zitat(wort),
                zitat(&format!("Definiere {wort} als …"))
            ),
            position,
        }
    }

    pub fn e200(position: Option<usize>) -> Self {
        Fehler::E200 {
            text: "Das Finite Verb muss an zweiter Stelle stehen.".to_string(),
            position,
        }
    }

    pub fn e201(position: Option<usize>) -> Self {
        Fehler::E201 {
            text: "Im Nebensatz steht das Finite Verb am Ende.".to_string(),
            position,
        }
    }

    pub fn e202(position: Option<usize>) -> Self {
        Fehler::E202 {
            text: "Eine Frage beginnt mit dem Verb oder einem W-Wort.".to_string(),
            position,
        }
    }

    pub fn e210(subjekt: &str, verbform: &str, position: Option<usize>) -> Self {
        Fehler::E210 {
            text: format!(
                "Das Subjekt {} und die Verbform {} passen nicht zusammen.",
                zitat(subjekt),
                zitat(verbform)
            ),
            position,
        }
    }

    pub fn e300(infinitiv: &str, casus: crate::tfs::Kasus, position: Option<usize>) -> Self {
        Fehler::E300 {
            text: format!(
                "Das Verb {} braucht ein {}.",
                zitat(infinitiv),
                casus.objekt_name()
            ),
            position,
        }
    }

    pub fn e301(infinitiv: &str, casus: crate::tfs::Kasus, position: Option<usize>) -> Self {
        Fehler::E301 {
            text: format!(
                "Zum Verb {} passt kein {}.",
                zitat(infinitiv),
                casus.objekt_name()
            ),
            position,
        }
    }

    pub fn e310(a: &str, b: &str, position: Option<usize>) -> Self {
        Fehler::E310 {
            text: format!(
                "Ich kann {} und {} nicht zu einer Aussage vereinigen.",
                zitat(a),
                zitat(b)
            ),
            position,
        }
    }

    pub fn e400(nomen: &str, anzahl: i64, plural: &str, position: Option<usize>) -> Self {
        let zahl = crate::antwort::zahl_zu_wort_klein(anzahl)
            .unwrap_or_else(|| anzahl.to_string());
        Fehler::E400 {
            text: format!("Welcher {nomen}? Ich kenne {zahl} {plural}."),
            position,
        }
    }

    /// Phase 2 用。variant と Display は定義するが、Phase 0+1 では到達不能。
    pub fn e401(position: Option<usize>) -> Self {
        Fehler::E401 {
            text: format!("Ich wei{}, wen du mit {} meinst.", "ß", zitat("er")),
            position,
        }
    }

    pub fn e500_durch_null(position: Option<usize>) -> Self {
        Fehler::E500 {
            text: "Ich kann nicht durch null teilen.".to_string(),
            position,
        }
    }

    pub fn e500_zu_gross(position: Option<usize>) -> Self {
        Fehler::E500 {
            text: "Diese Zahl ist zu groß.".to_string(),
            position,
        }
    }

    pub fn e600(position: Option<usize>) -> Self {
        Fehler::E600 {
            text: "Diese Frage führt zu einer zu langen Herleitung.".to_string(),
            position,
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn all_codes_variants() {
        let f = Fehler::e100("Auto", None);
        assert_eq!(f.code(), "E100");
        assert_eq!(f.art(), FehlerArt::Lexikon);
        assert_eq!(
            f.text(),
            "Ich kenne das Wort „Auto\" nicht. Definiere es zuerst mit „Definiere Auto als …\"."
        );
        let g = Fehler::e210("der Hund", "jagen", None);
        assert_eq!(
            g.text(),
            "Das Subjekt „der Hund\" und die Verbform „jagen\" passen nicht zusammen."
        );
        let h = Fehler::e300("beißen", crate::tfs::Kasus::Akk, None);
        assert_eq!(
            h.text(),
            "Das Verb „beißen\" braucht ein Akkusativobjekt."
        );
        //網羅性: 全 variant を code() が尽くすこと
        let alle = [
            Fehler::e100("x", None),
            Fehler::e200(None),
            Fehler::e201(None),
            Fehler::e202(None),
            Fehler::e210("a", "b", None),
            Fehler::e300("c", crate::tfs::Kasus::Nom, None),
            Fehler::e301("d", crate::tfs::Kasus::Dat, None),
            Fehler::e310("e", "f", None),
            Fehler::e400("Hund", 2, "Hunde", None),
            Fehler::e401(None),
            Fehler::e500_durch_null(None),
            Fehler::e600(None),
        ];
        let codes: Vec<&str> = alle.iter().map(|f| f.code()).collect();
        assert_eq!(
            codes,
            vec![
                "E100", "E200", "E201", "E202", "E210", "E300", "E301", "E310", "E400", "E401",
                "E500", "E600"
            ]
        );
    }
}
