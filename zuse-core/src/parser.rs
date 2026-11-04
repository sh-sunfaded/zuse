//! TFS単一化による構成素振り分け（制約ベース）。単一化失敗は E210/E300/E301 に分類して報告する。

use crate::fehler::Fehler;
use crate::makro::MacroTyp;
use crate::morphologie::{ArtikelArt, Lesart, Lexem, ValenzSlot};
use crate::satztyp::{ist_finite_verb, Satztyp};
use crate::tfs::{Genus, Kasus, Pos, Tfs};
use crate::tokenizer::Token;

/// 文のAST。
#[derive(Debug, Clone)]
pub enum Satz {
    Deklarativ(Vec<Clause>),
    Frage { wh: Option<Wh>, clause: Box<Clause> },
    Befehl(Befehl),
}

#[derive(Debug, Clone)]
pub struct Clause {
    pub konj: Option<String>,
    pub vorfeld: Vec<Konst>,
    pub verb: Lesart,
    pub mittelfeld: Vec<Konst>,
    pub negiert: bool,
}

#[derive(Debug, Clone, PartialEq)]
pub enum Konst {
    Np(Np),
    Pp { praep: String, casus: Kasus, np: Np },
    Adv(String),
    Adjektiv(Lesart),
    Pronomen(Lesart),
    Pol,
}

#[derive(Debug, Clone, PartialEq)]
pub struct Np {
    pub artikel: Vec<Lesart>,
    pub nomen: Lesart,
    pub adjektive: Vec<Lesart>,
}

#[derive(Debug, Clone)]
pub struct Wh {
    pub casus: Kasus,
    pub menschlich: bool,
    pub surface: String,
}

#[derive(Debug, Clone)]
pub enum Befehl {
    Berechne(Vec<String>),
    ZeigFakten,
    ZeigRegeln,
    ZeigUeber(Vec<Np>),
    ZeigBeweis,
    ZeigLesarten,
    ZeigSchritt,
    VergissAlles,
    Definiere(Vec<String>),
    Hilfe,
    Ende,
}

impl Np {
    /// 冠詞の読みのうち名詞の性と両立する格の候補。
    pub fn casus_kandidaten(&self) -> Vec<Kasus> {
        let genus = self.nomen.tfs.genus;
        let mut out: Vec<Kasus> = Vec::new();
        for a in &self.artikel {
            if let Some(l) = &a.art {
                let genus_ok = l.genus.is_none() || l.genus == genus;
                if genus_ok && !out.contains(&l.casus) {
                    out.push(l.casus);
                }
            }
        }
        if out.is_empty() {
            out.push(Kasus::Nom);
        }
        out
    }

    pub fn artikel_art(&self) -> Option<ArtikelArt> {
        self.artikel.first().and_then(|a| a.art.as_ref().map(|l| l.art))
    }

    /// 表層形 "Der Hund"（先頭小文字化は呼び出し側で行う）。
    pub fn surface(&self) -> String {
        let mut teile: Vec<String> = self
            .artikel
            .first()
            .map(|a| vec![a.surface.clone()])
            .unwrap_or_default();
        for adj in &self.adjektive {
            teile.push(adj.surface.clone());
        }
        teile.push(self.nomen.surface.clone());
        teile.join(" ")
    }
}

struct P<'a> {
    tokens: &'a [Token],
    lesarten: &'a [Vec<Lesart>],
    worte: Vec<usize>,
}

impl<'a> P<'a> {
    fn new(tokens: &'a [Token], lesarten: &'a [Vec<Lesart>]) -> Self {
        let worte = tokens
            .iter()
            .enumerate()
            .filter(|(_, t)| !t.interp)
            .map(|(i, _)| i)
            .collect();
        P {
            tokens,
            lesarten,
            worte,
        }
    }

    fn wort(&self, k: usize) -> Option<usize> {
        self.worte.get(k).copied()
    }

    fn lesarten_an(&self, token_idx: usize) -> &[Lesart] {
        self.lesarten
            .get(token_idx)
            .map(Vec::as_slice)
            .unwrap_or(&[])
    }

    fn hat_pos(&self, token_idx: usize, pos: Pos) -> bool {
        self.lesarten_an(token_idx).iter().any(|l| l.tfs.pos == pos)
    }

    /// 位置 k から名詞句を1つ読む。und 結合は複数返す。
    fn lies_np(&self, k: usize) -> Result<(Vec<Np>, usize), Fehler> {
        let mut pos = k;
        let mut ergebnisse: Vec<Np> = Vec::new();
        loop {
            let mut artikel: Vec<Lesart> = Vec::new();
            if let Some(t) = self.wort(pos)
                && self.hat_pos(t, Pos::Artikel) {
                    artikel = self
                        .lesarten_an(t)
                        .iter()
                        .filter(|l| l.tfs.pos == Pos::Artikel)
                        .cloned()
                        .collect();
                    pos += 1;
                }
            let mut adjektive: Vec<Lesart> = Vec::new();
            while let Some(t) = self.wort(pos) {
                if self.hat_pos(t, Pos::Adjektiv) {
                    if let Some(l) = self.lesarten_an(t).first() {
                    adjektive.push(l.clone());
                }
                    pos += 1;
                } else {
                    break;
                }
            }
            let Some(t) = self.wort(pos) else {
                return Err(Fehler::e200(None));
            };
            let nomen_kandidaten: Vec<&Lesart> = self
                .lesarten_an(t)
                .iter()
                .filter(|l| l.tfs.pos == Pos::Nomen)
                .collect();
            let Some(nomen) = nomen_kandidaten.first() else {
                return Err(Fehler::e200(self.tokens.get(t).map(|x| x.position)));
            };
            ergebnisse.push(Np {
                artikel,
                nomen: (*nomen).clone(),
                adjektive,
            });
            pos += 1;
            // und 結合（名詞句のみ）
            if let Some(u) = self.wort(pos)
                && self.hat_pos(u, Pos::Konj)
                    && self
                        .lesarten_an(u)
                        .first()
                        .map(|l| l.tfs.lemma == "und")
                        .unwrap_or(false)
                {
                    pos += 1;
                    continue;
                }
            break;
        }
        Ok((ergebnisse, pos))
    }

    /// 位置 k から構成素を1つ読む。
    fn lies_konst(&self, k: usize) -> Result<(Konst, usize), Fehler> {
        let Some(t) = self.wort(k) else {
            return Err(Fehler::e200(None));
        };
        let pos = self.tokens.get(t).map(|x| x.position).unwrap_or(0);
        if self.hat_pos(t, Pos::Praeposition) {
            let praep = self
                .lesarten_an(t)
                .first()
                .map(|l| l.tfs.lemma.clone())
                .unwrap_or_default();
            let casus = self
                .lesarten_an(t)
                .iter()
                .find_map(|l| l.tfs.casus)
                .unwrap_or(Kasus::Akk);
            let (nps, next) = self.lies_np(k + 1)?;
            let Some(np) = nps.into_iter().next() else {
                return Err(Fehler::e200(Some(pos)));
            };
            return Ok((Konst::Pp { praep, casus, np }, next));
        }
        if self.hat_pos(t, Pos::Pronomen) {
            let pron = self
                .lesarten_an(t)
                .iter()
                .find(|l| l.tfs.pos == Pos::Pronomen)
                .or_else(|| self.lesarten_an(t).first());
            let Some(pron) = pron else {
                return Err(Fehler::e200(Some(pos)));
            };
            return Ok((Konst::Pronomen(pron.clone()), k + 1));
        }
        if self.hat_pos(t, Pos::Artikel) || self.hat_pos(t, Pos::Nomen) {
            let (nps, next) = self.lies_np(k)?;
            let Some(np) = nps.into_iter().next() else {
                return Err(Fehler::e200(Some(pos)));
            };
            return Ok((Konst::Np(np), next));
        }
        if self.hat_pos(t, Pos::Adverb) {
            return Ok((
                Konst::Adv(
                self.lesarten_an(t)
                    .first()
                    .map(|l| l.surface.clone())
                    .unwrap_or_default(),
            ),
                k + 1,
            ));
        }
        if self.hat_pos(t, Pos::Adjektiv) {
            let Some(l) = self.lesarten_an(t).first() else {
                return Err(Fehler::e200(Some(pos)));
            };
            return Ok((Konst::Adjektiv(l.clone()), k + 1));
        }
        if self.hat_pos(t, Pos::Partikel)
            && self
                .lesarten_an(t)
                .first()
                .map(|l| l.tfs.lemma == "nicht")
                .unwrap_or(false)
        {
            return Ok((Konst::Pol, k + 1));
        }
        Err(Fehler::e200(Some(pos)))
    }

}

/// V2/V1の主節を読む。verb_first なら動詞が先頭。
fn lies_haupsatz(p: &P, ab: usize, verb_first: bool) -> Result<Clause, Fehler> {
    let (vorfeld, verb_idx, mut pos) = if verb_first {
        let Some(t) = p.wort(ab) else {
            return Err(Fehler::e200(None));
        };
        if !ist_finite_verb(p.lesarten_an(t)) {
            return Err(Fehler::e200(p.tokens.get(t).map(|x| x.position)));
        }
        (Vec::new(), t, ab + 1)
    } else {
        let mut vorfeld: Vec<Konst> = Vec::new();
        let mut k = ab;
        loop {
            let Some(t) = p.wort(k) else {
                return Err(Fehler::e200(None));
            };
            if ist_finite_verb(p.lesarten_an(t)) {
                break;
            }
            let (konst, next) = p.lies_konst(k)?;
            vorfeld.push(konst);
            k = next;
        }
        let Some(t) = p.wort(k) else {
            return Err(Fehler::e200(None));
        };
        (vorfeld, t, k + 1)
    };
    let verb = p
        .lesarten_an(verb_idx)
        .iter()
        .find(|l| l.tfs.pos == Pos::Verb && l.tfs.tempus.is_some())
        .cloned()
        .ok_or_else(|| Fehler::e200(p.tokens.get(verb_idx).map(|x| x.position)))?;
    let mut mittelfeld: Vec<Konst> = Vec::new();
    let mut negiert = false;
    while let Some(_t) = p.wort(pos) {
        if p.hat_pos(p.wort(pos).unwrap_or(0), Pos::Konj) {
            break;
        }
        let (konst, next) = p.lies_konst(pos)?;
        if konst == Konst::Pol {
            negiert = true;
        } else {
            mittelfeld.push(konst);
        }
        pos = next;
    }
    Ok(Clause {
        konj: None,
        vorfeld,
        verb,
        mittelfeld,
        negiert,
    })
}

/// 従属節（V-end: 定動詞が末尾）を読む。konj の直後から comma まで。
fn lies_nebensatz(p: &P, ab: usize, bis: usize, konj: &str) -> Result<Clause, Fehler> {
    // bis は comma のトークンindex。その間の最後の語が動詞でなければ E201
    let ende_wort = p
        .worte
        .iter()
        .copied().rfind(|&t| t < bis);
    let Some(t) = ende_wort else {
        return Err(Fehler::e201(None));
    };
    if !ist_finite_verb(p.lesarten_an(t)) {
        return Err(Fehler::e201(p.tokens.get(t).map(|x| x.position)));
    }
    let verb = p
        .lesarten_an(t)
        .iter()
        .find(|l| l.tfs.pos == Pos::Verb && l.tfs.tempus.is_some())
        .cloned()
        .ok_or_else(|| Fehler::e201(p.tokens.get(t).map(|x| x.position)))?;
    let mut konstituenten: Vec<Konst> = Vec::new();
    let mut negiert = false;
    let mut k = ab;
    while let Some(w) = p.wort(k) {
        if w >= t {
            break;
        }
        let (konst, next) = p.lies_konst(k)?;
        if konst == Konst::Pol {
            negiert = true;
        } else {
            konstituenten.push(konst);
        }
        k = next;
    }
    Ok(Clause {
        konj: Some(konj.to_string()),
        vorfeld: Vec::new(),
        verb,
        mittelfeld: konstituenten,
        negiert,
    })
}

pub fn parse(tokens: &[Token], lesarten: &[Vec<Lesart>], typ: &Satztyp) -> Result<Satz, Fehler> {
    let p = P::new(tokens, lesarten);
    match typ {
        Satztyp::Befehl => Ok(Satz::Befehl(lies_befehl(&p)?)),
        Satztyp::V2 => {
            let clause = lies_haupsatz(&p, 0, false)?;
            Ok(Satz::Deklarativ(vec![clause]))
        }
        Satztyp::V1 => {
            let clause = lies_haupsatz(&p, 0, true)?;
            Ok(Satz::Frage { wh: None, clause: Box::new(clause) })
        }
        Satztyp::Wfrage => {
            let Some(t0) = p.wort(0) else {
                return Err(Fehler::e202(None));
            };
            let w = p.lesarten_an(t0)
                .iter()
                .find(|l| l.tfs.pos == Pos::W)
                .cloned()
                .ok_or_else(|| Fehler::e202(p.tokens.get(t0).map(|x| x.position)))?;
            let wh = Wh {
                casus: w.tfs.casus.unwrap_or(Kasus::Akk),
                menschlich: w.menschlich,
                surface: w.surface.clone(),
            };
            let clause = lies_haupsatz(&p, 1, true)?;
            Ok(Satz::Frage {
                wh: Some(wh),
                clause: Box::new(clause),
            })
        }
        Satztyp::Vorangestellt => {
            let Some(t0) = p.wort(0) else {
                return Err(Fehler::e201(None));
            };
            let konj = p
            .lesarten_an(t0)
            .first()
            .map(|l| l.tfs.lemma.clone())
            .unwrap_or_default();
            let comma = tokens.iter().position(|t| t.interp && t.text == ",");
            let (neben, comma_idx) = match comma {
                Some(c) => (lies_nebensatz(&p, 1, c, &konj)?, Some(c)),
                None => (lies_nebensatz(&p, 1, tokens.len(), &konj)?, None),
            };
            let mut clauses = vec![neben];
            if let Some(c) = comma_idx {
                let wort_pos = p.worte.iter().position(|&w| w > c).unwrap_or(p.worte.len());
                if wort_pos < p.worte.len() {
                    let verb_first = p
                        .wort(wort_pos)
                        .map(|t| ist_finite_verb(p.lesarten_an(t)))
                        .unwrap_or(false);
                    let haupt = lies_haupsatz(&p, wort_pos, verb_first)?;
                    clauses.push(haupt);
                }
            }
            Ok(Satz::Deklarativ(clauses))
        }
    }
}

fn lies_befehl(p: &P) -> Result<Befehl, Fehler> {
    let Some(t0) = p.wort(0) else {
        return Err(Fehler::e200(None));
    };
    let kommando = p
        .lesarten_an(t0)
        .iter()
        .find_map(|l| match &l.makro {
            Some(MacroTyp::Meta(m)) => Some(m.kommando.clone()),
            _ => None,
        })
        .ok_or_else(|| Fehler::e200(p.tokens.get(t0).map(|x| x.position)))?;
    let rest: Vec<String> = (1..p.worte.len())
        .filter_map(|k| p.wort(k))
        .map(|t| p.tokens.get(t).map(|x| x.text.to_lowercase()).unwrap_or_default())
        .collect();
    match kommando.as_str() {
        "berechne" => Ok(Befehl::Berechne(rest)),
        "zeig" | "zeige" => match rest.first().map(String::as_str) {
            Some("alle") if rest.get(1).map(String::as_str) == Some("fakten") => Ok(Befehl::ZeigFakten),
            Some("alle") if rest.get(1).map(String::as_str) == Some("regeln") => Ok(Befehl::ZeigRegeln),
            Some(_) if rest.get(1).map(String::as_str) == Some("beweis") => Ok(Befehl::ZeigBeweis),
            Some(_) if rest.get(1).map(String::as_str) == Some("lesarten") => Ok(Befehl::ZeigLesarten),
            Some(_) if rest.get(1).map(String::as_str) == Some("schritt") => Ok(Befehl::ZeigSchritt),
            Some("alles") if rest.get(1).map(String::as_str) == Some("über") => {
                let np_pos = 3; // alles über <NP>
                if np_pos >= p.worte.len() {
                    return Err(Fehler::e310("Zeig", "alles", None));
                }
                let (nps, _) = p.lies_np(np_pos)?;
                Ok(Befehl::ZeigUeber(nps))
            }
            _ => Err(Fehler::e310("Zeig", rest.first().map(String::as_str).unwrap_or(""), None)),
        },
        "vergiss" if rest.first().map(String::as_str) == Some("alles") => Ok(Befehl::VergissAlles),
        "definiere" => Ok(Befehl::Definiere(rest)),
        "hilfe" => Ok(Befehl::Hilfe),
        "ende" => Ok(Befehl::Ende),
        _ => Err(Fehler::e310(&kommando, "", None)),
    }
}

/// Definiere … の標準形（§9）のみを受け付ける。語彙を拡張する。
pub fn parse_definiere(
    tokens: &[Token],
    wissen: &mut crate::wissen::Wissen,
) -> Result<crate::antwort::Antwort, Fehler> {
    let worte: Vec<&Token> = tokens.iter().filter(|t| !t.interp).collect();
    let Some(ziel) = worte.get(1) else {
        return Err(Fehler::e310("Definiere", "", None));
    };
    let ziel_text = ziel.text.clone();
    let muster: Vec<String> = worte
        .iter()
        .skip(2)
        .map(|t| t.text.to_lowercase())
        .collect();
    let praedikat = ziel_text.to_lowercase();
    let mut lexem: Option<Lexem> = None;
    if muster == vec!["als", "verb", "mit", "subjekt", "und", "akkusativobjekt"] {
        lexem = Some(verb_lexem(&ziel_text, vec![
            slot("Subj", Kasus::Nom, None, "?X"),
            slot("Obj", Kasus::Akk, None, "?Y"),
        ], &praedikat));
    } else if muster
        == vec![
            "als", "verb", "mit", "subjekt", "dativobjekt", "und", "akkusativobjekt",
        ]
    {
        lexem = Some(verb_lexem(&ziel_text, vec![
            slot("Subj", Kasus::Nom, None, "?X"),
            slot("DatObj", Kasus::Dat, None, "?Y"),
            slot("Obj", Kasus::Akk, None, "?Z"),
        ], &praedikat));
    } else if muster
        == vec![
            "als", "verb", "mit", "subjekt", "und", "präposition", "auf", "mit", "akkusativ",
        ]
    {
        lexem = Some(verb_lexem(&ziel_text, vec![
            slot("Subj", Kasus::Nom, None, "?X"),
            slot("auf", Kasus::Akk, Some("auf".to_string()), "?Y"),
        ], &praedikat));
    } else if muster == vec!["als", "substantiv", "im", "maskulinum"] {
        lexem = Some(nomen_lexem(&ziel_text, Genus::M, &praedikat));
    } else if muster == vec!["als", "substantiv", "im", "femininum"] {
        lexem = Some(nomen_lexem(&ziel_text, Genus::F, &praedikat));
    } else if muster == vec!["als", "substantiv", "im", "neutrum"] {
        lexem = Some(nomen_lexem(&ziel_text, Genus::N, &praedikat));
    } else if muster == vec!["als", "eigenschaftswort"] {
        lexem = Some(adjektiv_lexem(&ziel_text, &praedikat));
    }
    let Some(lexem) = lexem else {
        return Err(Fehler::e310("Definiere", &ziel_text, Some(ziel.position)));
    };
    wissen.lexikon.insert(ziel_text.clone(), lexem);
    wissen.erweiterungen.insert(ziel_text);
    Ok(crate::antwort::Antwort::neu(vec!["Einverstanden.".to_string()]))
}

fn slot(rolle: &str, casus: Kasus, praep: Option<String>, _var: &str) -> ValenzSlot {
    ValenzSlot {
        rolle: rolle.to_string(),
        casus,
        praep,
    }
}

fn verb_lexem(infinitiv: &str, valenz: Vec<ValenzSlot>, praedikat: &str) -> Lexem {
    use crate::makro::{Makro, PraedikatRahmen, Slot};
    let stem = infinitiv
        .strip_suffix("en")
        .unwrap_or(infinitiv)
        .to_string();
    let sg3 = if stem.ends_with('t') || stem.ends_with('d') {
        format!("{stem}et")
    } else {
        format!("{stem}t")
    };
    let slots: Vec<Slot> = valenz
        .iter()
        .enumerate()
        .map(|(i, s)| Slot {
            rolle: s.rolle.clone(),
            casus: s.casus,
            var: format!("?{}", (b'X' + i as u8) as char),
        })
        .collect();
    let _ = praedikat;
    Lexem {
        pos: Pos::Verb,
        genus: None,
        plural: None,
        menschlich: false,
        flex: Some(crate::morphologie::Flex {
            praes: crate::morphologie::Konj {
                sg3,
                pl3: infinitiv.to_string(),
            },
            praet: crate::morphologie::Konj {
                sg3: format!("{stem}te"),
                pl3: format!("{stem}ten"),
            },
        }),
        valenz,
        lesarten: Vec::new(),
        wert: None,
        casus: None,
        praep_kasus: None,
        sub: false,
        makro: Some(Makro(MacroTyp::PraedikatRahmen(PraedikatRahmen {
            praedikat: String::new(),
            slots,
        }))),
    }
}

fn nomen_lexem(lemma: &str, genus: Genus, praedikat: &str) -> Lexem {
    use crate::makro::{Makro, Sortal};
    Lexem {
        pos: Pos::Nomen,
        genus: Some(genus),
        plural: Some(format!("{lemma}e")),
        menschlich: false,
        flex: None,
        valenz: Vec::new(),
        lesarten: Vec::new(),
        wert: None,
        casus: None,
        praep_kasus: None,
        sub: false,
        makro: Some(Makro(MacroTyp::Sortal(Sortal {
            bedingung: format!("{praedikat}(?x)"),
            genus,
        }))),
    }
}

fn adjektiv_lexem(_lemma: &str, praedikat: &str) -> Lexem {
    use crate::makro::{Eigenschaft, Makro};
    Lexem {
        pos: Pos::Adjektiv,
        genus: None,
        plural: None,
        menschlich: false,
        flex: None,
        valenz: Vec::new(),
        lesarten: Vec::new(),
        wert: None,
        casus: None,
        praep_kasus: None,
        sub: false,
        makro: Some(Makro(MacroTyp::Eigenschaft(Eigenschaft {
            bedingung: format!("{praedikat}(?X)"),
        }))),
    }
}

/// 文の構造を人間可読に（トレース用）。
pub fn struktur_text(satz: &Satz) -> String {
    match satz {
        Satz::Deklarativ(clauses) => clauses
            .iter()
            .map(|c| {
                format!(
                    "{} Verb:{} Vorfeld:{} MF:{}",
                    c.konj.as_deref().unwrap_or("Hauptsatz"),
                    c.verb.surface,
                    c.vorfeld.len(),
                    c.mittelfeld.len()
                )
            })
            .collect::<Vec<_>>()
            .join(" | "),
        Satz::Frage { wh, clause } => format!(
            "Frage wh:{:?} Verb:{}",
            wh.as_ref().map(|w| w.surface.clone()),
            clause.verb.surface
        ),
        Satz::Befehl(_) => "Befehl".to_string(),
    }
}

#[allow(dead_code)]
fn _tfs_unused(_t: Tfs) {}
