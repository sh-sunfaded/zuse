//! 素性構造 (TFS) と単一化。パーサーと意味論の両方から使う基礎型をここに置く。

use std::collections::BTreeMap;
use std::fmt;

use serde::{Deserialize, Serialize};

#[derive(Debug, Clone, Copy, PartialEq, Eq, PartialOrd, Ord, Hash, Serialize, Deserialize)]
pub enum Kasus {
    #[serde(rename = "Nom")]
    Nom,
    #[serde(rename = "Akk")]
    Akk,
    #[serde(rename = "Dat")]
    Dat,
}

impl Kasus {
    pub fn name(self) -> &'static str {
        match self {
            Kasus::Nom => "Nominativ",
            Kasus::Akk => "Akkusativ",
            Kasus::Dat => "Dativ",
        }
    }

    /// エラーメッセージで使う目的語名 (E300/E301)。
    pub fn objekt_name(self) -> &'static str {
        match self {
            Kasus::Nom => "Subjekt",
            Kasus::Akk => "Akkusativobjekt",
            Kasus::Dat => "Dativobjekt",
        }
    }
}

impl fmt::Display for Kasus {
    fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
        f.write_str(self.name())
    }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, PartialOrd, Ord, Hash, Serialize, Deserialize)]
pub enum Genus {
    #[serde(rename = "m")]
    M,
    #[serde(rename = "f")]
    F,
    #[serde(rename = "n")]
    N,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, PartialOrd, Ord, Hash, Serialize, Deserialize)]
pub enum Numerus {
    #[serde(rename = "Sg")]
    Sg,
    #[serde(rename = "Pl")]
    Pl,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, PartialOrd, Ord, Hash, Serialize, Deserialize)]
pub enum Person {
    #[serde(rename = "3")]
    P3,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, PartialOrd, Ord, Hash, Serialize, Deserialize)]
pub enum Tempus {
    #[serde(rename = "Praes")]
    Praes,
    #[serde(rename = "Praet")]
    Praet,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash, Serialize, Deserialize)]
pub enum Pos {
    #[serde(rename = "Verb")]
    Verb,
    #[serde(rename = "Nomen")]
    Nomen,
    #[serde(rename = "Artikel")]
    Artikel,
    #[serde(rename = "Adjektiv")]
    Adjektiv,
    #[serde(rename = "Adverb")]
    Adverb,
    #[serde(rename = "Partikel")]
    Partikel,
    #[serde(rename = "W")]
    W,
    #[serde(rename = "Konj")]
    Konj,
    #[serde(rename = "Präposition")]
    Praeposition,
    #[serde(rename = "Zahl")]
    Zahl,
    #[serde(rename = "Operator")]
    Operator,
    #[serde(rename = "Pronomen")]
    Pronomen,
    #[serde(rename = "Meta")]
    Meta,
}

/// 素性構造。品詞・格・性・数・人称・時制を保持する。
#[derive(Debug, Clone, PartialEq, Eq)]
pub struct Tfs {
    pub lemma: String,
    pub pos: Pos,
    pub casus: Option<Kasus>,
    pub genus: Option<Genus>,
    pub numerus: Option<Numerus>,
    pub person: Option<Person>,
    pub tempus: Option<Tempus>,
}

impl Tfs {
    pub fn neu(lemma: impl Into<String>, pos: Pos) -> Self {
        Tfs {
            lemma: lemma.into(),
            pos,
            casus: None,
            genus: None,
            numerus: None,
            person: None,
            tempus: None,
        }
    }

    /// 2つのTFSを単一化する。衝突があれば None。
    pub fn unifiziere(&self, other: &Tfs) -> Option<Tfs> {
        if self.pos != other.pos {
            return None;
        }
        let casus = match (self.casus, other.casus) {
            (Some(a), Some(b)) if a != b => return None,
            (Some(a), _) => Some(a),
            (_, Some(b)) => Some(b),
            (None, None) => None,
        };
        let genus = match (self.genus, other.genus) {
            (Some(a), Some(b)) if a != b => return None,
            (Some(a), _) => Some(a),
            (_, Some(b)) => Some(b),
            (None, None) => None,
        };
        let numerus = match (self.numerus, other.numerus) {
            (Some(a), Some(b)) if a != b => return None,
            (Some(a), _) => Some(a),
            (_, Some(b)) => Some(b),
            (None, None) => None,
        };
        let person = match (self.person, other.person) {
            (Some(a), Some(b)) if a != b => return None,
            (Some(a), _) => Some(a),
            (_, Some(b)) => Some(b),
            (None, None) => None,
        };
        let tempus = match (self.tempus, other.tempus) {
            (Some(a), Some(b)) if a != b => return None,
            (Some(a), _) => Some(a),
            (_, Some(b)) => Some(b),
            (None, None) => None,
        };
        Some(Tfs {
            lemma: self.lemma.clone(),
            pos: self.pos,
            casus,
            genus,
            numerus,
            person,
            tempus,
        })
    }
}

/// 定冠詞 (der/die/das/den/dem)。
pub fn artikel_definit(kasus: Kasus, genus: Genus, numerus: Numerus) -> &'static str {
    if numerus == Numerus::Pl {
        return match kasus {
            Kasus::Nom | Kasus::Akk => "die",
            Kasus::Dat => "den",
        };
    }
    match (kasus, genus) {
        (Kasus::Nom, Genus::M) => "der",
        (Kasus::Nom, Genus::F) => "die",
        (Kasus::Nom, Genus::N) => "das",
        (Kasus::Akk, Genus::M) => "den",
        (Kasus::Akk, Genus::F) => "die",
        (Kasus::Akk, Genus::N) => "das",
        (Kasus::Dat, Genus::M) => "dem",
        (Kasus::Dat, Genus::F) => "der",
        (Kasus::Dat, Genus::N) => "dem",
    }
}

/// 不定冠詞 (ein/eine/einen/einem/einer)。単数のみ。
pub fn artikel_indefinit(kasus: Kasus, genus: Genus) -> &'static str {
    match (kasus, genus) {
        (Kasus::Nom, Genus::M) => "ein",
        (Kasus::Nom, Genus::F) => "eine",
        (Kasus::Nom, Genus::N) => "ein",
        (Kasus::Akk, Genus::M) => "einen",
        (Kasus::Akk, Genus::F) => "eine",
        (Kasus::Akk, Genus::N) => "ein",
        (Kasus::Dat, Genus::M) => "einem",
        (Kasus::Dat, Genus::F) => "einer",
        (Kasus::Dat, Genus::N) => "einem",
    }
}

/// Horn節の項。
#[derive(Debug, Clone, PartialEq, Eq, PartialOrd, Ord, Hash)]
pub enum Term {
    Konst(String),
    Var(String),
}

impl fmt::Display for Term {
    fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
        match self {
            Term::Konst(c) => f.write_str(c),
            Term::Var(v) => f.write_str(v),
        }
    }
}

/// Horn節のアトム。
#[derive(Debug, Clone, PartialEq, Eq)]
pub struct Atom {
    pub praedikat: String,
    pub args: Vec<Term>,
}

impl Atom {
    pub fn neu(praedikat: impl Into<String>, args: Vec<Term>) -> Self {
        Atom {
            praedikat: praedikat.into(),
            args,
        }
    }
}

impl fmt::Display for Atom {
    fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
        write!(f, "{}", self.praedikat)?;
        if !self.args.is_empty() {
            write!(f, "(")?;
            for (i, a) in self.args.iter().enumerate() {
                if i > 0 {
                    write!(f, ",")?;
                }
                write!(f, "{a}")?;
            }
            write!(f, ")")?;
        }
        Ok(())
    }
}

pub type Subst = BTreeMap<String, Term>;

pub fn apply(subst: &Subst, term: &Term) -> Term {
    match term {
        Term::Var(v) => match subst.get(v) {
            Some(t) => apply(subst, t),
            None => term.clone(),
        },
        Term::Konst(_) => term.clone(),
    }
}

pub fn apply_atom(subst: &Subst, atom: &Atom) -> Atom {
    Atom {
        praedikat: atom.praedikat.clone(),
        args: atom.args.iter().map(|t| apply(subst, t)).collect(),
    }
}

/// 2つのアトムを単一化する (代入を更新)。成功すれば true。
pub fn unifiziere(a: &Atom, b: &Atom, subst: &mut Subst) -> bool {
    if a.praedikat != b.praedikat || a.args.len() != b.args.len() {
        return false;
    }
    for (ta, tb) in a.args.iter().zip(b.args.iter()) {
        if !unifiziere_term(ta, tb, subst) {
            return false;
        }
    }
    true
}

fn unifiziere_term(a: &Term, b: &Term, subst: &mut Subst) -> bool {
    match (a, b) {
        (Term::Var(v), t) | (t, Term::Var(v)) => {
            let bound = apply(subst, &Term::Var(v.clone()));
            match bound {
                Term::Var(w) if w == *v => {
                    subst.insert(v.clone(), t.clone());
                    true
                }
                other => unifiziere_term(&other, t, subst),
            }
        }
        (Term::Konst(x), Term::Konst(y)) => x == y,
    }
}

/// 1段階のトレース行。
#[derive(Debug, Clone)]
pub struct Spur {
    pub stufe: &'static str,
    pub text: String,
}

impl fmt::Display for Spur {
    fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
        write!(f, "[{}] {}", self.stufe, self.text)
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn artikel_tabelle() {
        assert_eq!(artikel_definit(Kasus::Nom, Genus::M, Numerus::Sg), "der");
        assert_eq!(artikel_definit(Kasus::Akk, Genus::M, Numerus::Sg), "den");
        assert_eq!(artikel_definit(Kasus::Dat, Genus::F, Numerus::Sg), "der");
        assert_eq!(artikel_definit(Kasus::Dat, Genus::M, Numerus::Pl), "den");
        assert_eq!(artikel_indefinit(Kasus::Akk, Genus::M), "einen");
        assert_eq!(artikel_indefinit(Kasus::Dat, Genus::F), "einer");
    }

    #[test]
    fn unifikation() {
        let mut a = Atom::neu("jagt", vec![Term::Var("X".into()), Term::Konst("k_1".into())]);
        let b = Atom::neu("jagt", vec![Term::Konst("h_1".into()), Term::Var("Y".into())]);
        let mut s = Subst::new();
        assert!(unifiziere(&a, &b, &mut s));
        a = apply_atom(&s, &a);
        assert_eq!(
            a.args,
            vec![Term::Konst("h_1".into()), Term::Konst("k_1".into())]
        );
        let c = Atom::neu("jagt", vec![Term::Konst("m_1".into()), Term::Var("Y".into())]);
        assert!(!unifiziere(&a, &c, &mut Subst::new()));
    }
}
