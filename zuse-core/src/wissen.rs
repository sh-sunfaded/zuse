//! 事実・規則（正・負）・個体・語彙の管理。

use std::collections::{BTreeMap, BTreeSet};

use crate::morphologie::{Lexikon};
use crate::tfs::{Atom, Genus, Pos, Spur, Term};

/// 個体。{ id, lemma, genus }。
#[derive(Debug, Clone, PartialEq, Eq)]
pub struct Individuum {
    pub id: String,
    pub lemma: String,
    pub genus: Genus,
}

/// 事実。{ prädikat, args, polarität, quelle }。
#[derive(Debug, Clone, PartialEq, Eq)]
pub struct Fakt {
    pub praedikat: String,
    pub args: Vec<String>,
    pub polaritaet: bool,
    pub quelle: String,
}

/// 規則。{ kopf, körper, negativ, quelle }。
#[derive(Debug, Clone, PartialEq, Eq)]
pub struct Regel {
    pub kopf: Atom,
    pub koerper: Vec<Atom>,
    pub negativ: bool,
    pub quelle: String,
}

/// 知識ベース。状態はすべてここに集約される。
pub struct Wissen {
    pub lexikon: Lexikon,
    pub fakt: Vec<Fakt>,
    pub regeln: Vec<Regel>,
    pub individuen: BTreeMap<String, Individuum>,
    pub zaehler: BTreeMap<String, usize>,
    pub spur: Vec<Spur>,
    pub trace: bool,
    pub offen: bool,
    pub letzte_lesarten: Option<(String, String)>,
    pub letzter_beweis: Vec<String>,
    /// Definiere で拡張された語彙（Vergiss alles。でも保持）。
    pub erweiterungen: BTreeSet<String>,
}

impl Wissen {
    /// 初期セッション。lexikon.json を埋め込み資産から読み込む。
    /// core は panic しないので、解析失敗時は空の語彙に倒す（ユニットテストで構文を検証する）。
    pub fn neu() -> Self {
        let lexikon: Lexikon =
            serde_json::from_str(include_str!("../lexikon.json")).unwrap_or_default();
        Wissen {
            lexikon,
            fakt: Vec::new(),
            regeln: Vec::new(),
            individuen: BTreeMap::new(),
            zaehler: BTreeMap::new(),
            spur: Vec::new(),
            trace: false,
            offen: false,
            letzte_lesarten: None,
            letzter_beweis: Vec::new(),
            erweiterungen: BTreeSet::new(),
        }
    }

    /// 新規個体の id を発行する。語頭の衝突しない最短接頭辞 + "_" + 連番。
    /// 例: Hund→h_1, Katze→k_1, Knochen→kn_1（k が Katze で使用済みのため）。
    pub fn neuer_id(&mut self, lemma: &str, genus: Genus) -> String {
        let lower = lemma.to_lowercase();
        let chars: Vec<char> = lower.chars().collect();
        let mut prefix_len = 1usize;
        while prefix_len < chars.len() {
            let prefix: String = chars.iter().take(prefix_len).collect();
            let kollidiert = self
                .individuen
                .values()
                .any(|i| i.lemma != lemma && i.lemma.to_lowercase().starts_with(&prefix));
            if !kollidiert {
                break;
            }
            prefix_len += 1;
        }
        let prefix: String = chars.iter().take(prefix_len).collect();
        let n = self.zaehler.get(&prefix).copied().unwrap_or(0) + 1;
        self.zaehler.insert(prefix.clone(), n);
        let id = format!("{prefix}_{n}");
        self.individuen.insert(
            id.clone(),
            Individuum {
                id: id.clone(),
                lemma: lemma.to_string(),
                genus,
            },
        );
        id
    }

    /// 同一レンマの既知個体を探す。
    pub fn finde_individuen(&self, lemma: &str) -> Vec<&Individuum> {
        self.individuen
            .values()
            .filter(|i| i.lemma == lemma)
            .collect()
    }

    /// 事実が「種類事実」（1項で述語がその個体の名詞レンマの小文字）かどうか。
    pub fn ist_sortal(&self, f: &Fakt) -> bool {
        if f.args.len() == 1
            && let Some(ind) = self.individuen.get(f.args.first().map(String::as_str).unwrap_or("")) {
                return ind.lemma.to_lowercase() == f.praedikat;
            }
        false
    }

    /// 述語名（活用形）から動詞レンマを逆引きする。
    pub fn verb_lemma(&self, praedikat: &str) -> Option<String> {
        for (key, lexem) in &self.lexikon {
            if lexem.pos == Pos::Verb
                && let Some(flex) = &lexem.flex
                    && flex.praes.sg3 == praedikat {
                        return Some(key.clone());
                    }
        }
        None
    }

    /// 述語が名詞の種類述語（名詞レンマの小文字）かどうか。
    pub fn ist_nomen_praedikat(&self, praedikat: &str) -> bool {
        self.lexikon
            .iter()
            .any(|(k, l)| l.pos == Pos::Nomen && k.to_lowercase() == praedikat)
    }

    /// 名詞レンマから種類述語名を得る。
    pub fn sortal_praedikat(lemma: &str) -> String {
        lemma.to_lowercase()
    }

    /// 事実の重複登録は無視する。
    pub fn fakt_registrieren(&mut self, f: Fakt) {
        let vorhanden = self.fakt.iter().any(|g| {
            g.praedikat == f.praedikat && g.args == f.args && g.polaritaet == f.polaritaet
        });
        if !vorhanden {
            self.fakt.push(f);
        }
    }

    /// Vergiss alles。: 事実・規則・個体を全消去（語彙の拡張は保持）。
    pub fn vergiss_alles(&mut self) {
        self.fakt.clear();
        self.regeln.clear();
        self.individuen.clear();
        self.zaehler.clear();
        self.letzte_lesarten = None;
        self.letzter_beweis.clear();
    }

    /// 個体 id から Term を作る。
    pub fn term(id: &str) -> Term {
        Term::Konst(id.to_string())
    }
}

impl Default for Wissen {
    fn default() -> Self {
        Self::neu()
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn lexikon_json_valid() {
        let l: Lexikon = serde_json::from_str(include_str!("../lexikon.json")).unwrap();
        assert!(l.contains_key("jagen"));
        assert!(l.contains_key("Hund"));
    }

    #[test]
    fn id_generation_deterministic() {
        let mut w = Wissen::neu();
        let h = w.neuer_id("Hund", Genus::M);
        let k = w.neuer_id("Katze", Genus::F);
        let kn = w.neuer_id("Knochen", Genus::M);
        let m = w.neuer_id("Maus", Genus::F);
        assert_eq!(h, "h_1");
        assert_eq!(k, "k_1");
        assert_eq!(kn, "kn_1");
        assert_eq!(m, "m_1");
    }
}
