//! 辞書引き＋活用表 → レンマとTFS { POS, Kasus, Genus, Numerus, Person, Tempus }。
//! 語彙は lexikon.json（リポジトリ資産）から serde で読み込む。

use std::collections::BTreeMap;

use serde::{Deserialize, Serialize};

use crate::fehler::Fehler;
use crate::makro::{Makro, MacroTyp};
use crate::tfs::{Genus, Kasus, Numerus, Person, Pos, Tempus, Tfs};
use crate::tokenizer::Token;

#[derive(Debug, Clone, PartialEq, Eq, Deserialize)]
#[serde(deny_unknown_fields)]
pub struct Konj {
    pub sg3: String,
    pub pl3: String,
}

#[derive(Debug, Clone, PartialEq, Eq, Deserialize)]
#[serde(deny_unknown_fields)]
pub struct Flex {
    pub praes: Konj,
    pub praet: Konj,
}

#[derive(Debug, Clone, PartialEq, Eq, Deserialize)]
#[serde(deny_unknown_fields)]
pub struct ValenzSlot {
    pub rolle: String,
    pub casus: Kasus,
    #[serde(default)]
    pub praep: Option<String>,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
pub enum ArtikelArt {
    #[serde(rename = "Definit")]
    Definit,
    #[serde(rename = "Indefinit")]
    Indefinit,
    #[serde(rename = "Universal")]
    Universal,
    #[serde(rename = "Negation")]
    Negation,
}

#[derive(Debug, Clone, PartialEq, Eq, Deserialize)]
#[serde(deny_unknown_fields)]
pub struct ArtikelLesart {
    pub casus: Kasus,
    #[serde(default)]
    pub genus: Option<Genus>,
    pub num: Numerus,
    pub art: ArtikelArt,
}

/// 語彙項目。
#[derive(Debug, Clone, PartialEq, Eq, Deserialize)]
#[serde(deny_unknown_fields)]
pub struct Lexem {
    pub pos: Pos,
    #[serde(default)]
    pub genus: Option<Genus>,
    #[serde(default)]
    pub plural: Option<String>,
    #[serde(default)]
    pub menschlich: bool,
    #[serde(default)]
    pub flex: Option<Flex>,
    #[serde(default)]
    pub valenz: Vec<ValenzSlot>,
    #[serde(default)]
    pub lesarten: Vec<ArtikelLesart>,
    #[serde(default)]
    pub wert: Option<i64>,
    #[serde(default)]
    pub casus: Option<Kasus>,
    #[serde(default)]
    pub praep_kasus: Option<Kasus>,
    #[serde(default)]
    pub sub: bool,
    #[serde(default)]
    pub makro: Option<Makro>,
}

pub type Lexikon = BTreeMap<String, Lexem>;

/// 形態素の読み（1トークンに複数ありうる）。
#[derive(Debug, Clone, PartialEq, Eq)]
pub struct Lesart {
    pub lemma: String,
    pub tfs: Tfs,
    pub surface: String,
    pub position: usize,
    pub makro: Option<MacroTyp>,
    pub valenz: Vec<ValenzSlot>,
    pub wert: Option<i64>,
    pub art: Option<ArtikelLesart>,
    pub plural: Option<String>,
    pub menschlich: bool,
}

impl Lesart {
    fn aus_lexem(lexem: &Lexem, lemma: &str, surface: &str, position: usize) -> Vec<Lesart> {
        let mut basis = Tfs::neu(lemma.to_string(), lexem.pos);
        basis.genus = lexem.genus;
        basis.casus = lexem.casus;
        if !lexem.lesarten.is_empty() {
            return lexem
                .lesarten
                .iter()
                .map(|l| {
                    let mut t = basis.clone();
                    t.casus = Some(l.casus);
                    t.genus = l.genus.or(lexem.genus);
                    t.numerus = Some(l.num);
                    Lesart {
                        lemma: lemma.to_string(),
                        tfs: t,
                        surface: surface.to_string(),
                        position,
                        makro: lexem.makro.as_ref().map(|m| m.0.clone()),
                        valenz: lexem.valenz.clone(),
                        wert: lexem.wert,
                        art: Some(l.clone()),
                        plural: lexem.plural.clone(),
                        menschlich: lexem.menschlich,
                    }
                })
                .collect();
        }
        basis.numerus = Some(Numerus::Sg);
        vec![Lesart {
            lemma: lemma.to_string(),
            tfs: basis,
            surface: surface.to_string(),
            position,
            makro: lexem.makro.as_ref().map(|m| m.0.clone()),
            valenz: lexem.valenz.clone(),
            wert: lexem.wert,
            art: None,
            plural: lexem.plural.clone(),
            menschlich: lexem.menschlich,
        }]
    }

    fn verb_form(lexem: &Lexem, lemma: &str, surface: &str, position: usize, tempus: Tempus, num: Numerus) -> Lesart {
        let mut t = Tfs::neu(lemma.to_string(), Pos::Verb);
        t.person = Some(Person::P3);
        t.tempus = Some(tempus);
        t.numerus = Some(num);
        Lesart {
            lemma: lemma.to_string(),
            tfs: t,
            surface: surface.to_string(),
            position,
            makro: lexem.makro.as_ref().map(|m| m.0.clone()),
            valenz: lexem.valenz.clone(),
            wert: None,
            art: None,
            plural: None,
            menschlich: false,
        }
    }
}

/// トークン列を形態素解析する。未知語は E100。
pub fn analysiere(tokens: &[Token], lex: &Lexikon) -> Result<Vec<Vec<Lesart>>, Fehler> {
    let mut out: Vec<Vec<Lesart>> = Vec::new();
    for tok in tokens {
        if tok.interp {
            out.push(Vec::new());
            continue;
        }
        let mut kandidaten: Vec<Lesart> = Vec::new();
        if tok.text.chars().all(|c| c.is_ascii_digit())
            && let Ok(w) = tok.text.parse::<i64>() {
                let mut t = Tfs::neu("Zahl".to_string(), Pos::Zahl);
                t.numerus = Some(Numerus::Sg);
                kandidaten.push(Lesart {
                    lemma: tok.text.clone(),
                    tfs: t,
                    surface: tok.text.clone(),
                    position: tok.position,
                    makro: None,
                    valenz: Vec::new(),
                    wert: Some(w),
                    art: None,
                    plural: None,
                    menschlich: false,
                });
            }
        let lower = tok.text.to_lowercase();
        for key in [tok.text.as_str(), lower.as_str()] {
            if let Some(lexem) = lex.get(key) {
                kandidaten.extend(Lesart::aus_lexem(lexem, key, &tok.text, tok.position));
            }
        }
        // 動詞の活用形を走査（BTreeMap順で決定的）
        for (key, lexem) in lex.iter() {
            if lexem.pos == Pos::Verb
                && let Some(flex) = &lexem.flex {
                    if flex.praes.sg3 == lower {
                        kandidaten.push(Lesart::verb_form(lexem, key, &tok.text, tok.position, Tempus::Praes, Numerus::Sg));
                    }
                    if flex.praes.pl3 == lower {
                        kandidaten.push(Lesart::verb_form(lexem, key, &tok.text, tok.position, Tempus::Praes, Numerus::Pl));
                    }
                    if flex.praet.sg3 == lower {
                        kandidaten.push(Lesart::verb_form(lexem, key, &tok.text, tok.position, Tempus::Praet, Numerus::Sg));
                    }
                    if flex.praet.pl3 == lower {
                        kandidaten.push(Lesart::verb_form(lexem, key, &tok.text, tok.position, Tempus::Praet, Numerus::Pl));
                    }
                }
            if lexem.pos == Pos::Nomen
                && lexem.plural.as_deref() == Some(tok.text.as_str()) {
                    let mut t = Tfs::neu(key.clone(), Pos::Nomen);
                    t.genus = lexem.genus;
                    t.numerus = Some(Numerus::Pl);
                    kandidaten.push(Lesart {
                        lemma: key.clone(),
                        tfs: t,
                        surface: tok.text.clone(),
                        position: tok.position,
                        makro: lexem.makro.as_ref().map(|m| m.0.clone()),
                        valenz: Vec::new(),
                        wert: None,
                        art: None,
                        plural: lexem.plural.clone(),
                        menschlich: lexem.menschlich,
                    });
                }
        }
        // 重複除去（決定的順序を保つ）
        type LeseKey = (String, Option<Kasus>, Option<Genus>, Option<Numerus>, Option<Tempus>, Option<ArtikelArt>);
        let mut seen: Vec<LeseKey> = Vec::new();
        kandidaten.retain(|k| {
            let key = (
                k.lemma.clone(),
                k.tfs.casus,
                k.tfs.genus,
                k.tfs.numerus,
                k.tfs.tempus,
                k.art.as_ref().map(|a| a.art),
            );
            if seen.contains(&key) {
                false
            } else {
                seen.push(key);
                true
            }
        });
        if kandidaten.is_empty() {
            return Err(Fehler::e100(&tok.text, Some(tok.position)));
        }
        out.push(kandidaten);
    }
    Ok(out)
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::wissen::Wissen;

    fn lex() -> Lexikon {
        Wissen::neu().lexikon
    }

    #[test]
    fn verb_forms() {
        let toks = crate::tokenizer::tokenisiere("Der Hund jagt die Katze.");
        let l = analysiere(&toks, &lex()).unwrap();
        let jagt = &l[2];
        assert!(jagt
            .iter()
            .any(|r| r.lemma == "jagen" && r.tfs.tempus == Some(Tempus::Praes) && r.tfs.numerus == Some(Numerus::Sg)));
    }

    #[test]
    fn article_ambiguity() {
        let toks = crate::tokenizer::tokenisiere("die");
        let l = analysiere(&toks, &lex()).unwrap();
        assert!(l[0].len() >= 3); // Nom.f / Akk.f / Pl
    }

    #[test]
    fn unknown_is_e100() {
        let toks = crate::tokenizer::tokenisiere("Das Auto fährt.");
        let e = analysiere(&toks, &lex()).unwrap_err();
        assert_eq!(e.code(), "E100");
    }

    #[test]
    fn plural_noun() {
        let toks = crate::tokenizer::tokenisiere("Hunde");
        let l = analysiere(&toks, &lex()).unwrap();
        assert!(l[0].iter().any(|r| r.tfs.numerus == Some(Numerus::Pl)));
    }
}
