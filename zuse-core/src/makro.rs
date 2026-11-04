//! マクロ型の定義と展開計算。MacroTyp は閉集合（12型）で、各型は struct に
//! serde で逆直列化する（deny_unknown_fields）。語彙JSONに実行可能コードは存在しない。

use serde::{Deserialize, Serialize};

use crate::tfs::Kasus;

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
#[serde(deny_unknown_fields)]
pub struct Slot {
    pub rolle: String,
    pub casus: Kasus,
    pub var: String,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
#[serde(deny_unknown_fields)]
pub struct PraedikatRahmen {
    pub praedikat: String,
    pub slots: Vec<Slot>,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
#[serde(deny_unknown_fields)]
pub struct Sortal {
    pub bedingung: String,
    pub genus: crate::tfs::Genus,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
#[serde(deny_unknown_fields)]
pub struct Referenz {}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
#[serde(deny_unknown_fields)]
pub struct Individuation {
    pub operator: String,
    pub var: String,
    pub neu: bool,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
#[serde(deny_unknown_fields)]
pub struct Eigenschaft {
    pub bedingung: String,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
#[serde(deny_unknown_fields)]
pub struct Modifikator {
    pub ziel: String,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
#[serde(deny_unknown_fields)]
pub struct Meta {
    pub kommando: String,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
#[serde(deny_unknown_fields)]
pub struct Universal {
    pub operator: String,
    pub var: String,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
#[serde(deny_unknown_fields)]
pub struct Negation {
    pub operator: String,
    pub var: String,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
#[serde(deny_unknown_fields)]
pub struct Pol {
    pub ziel: String,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
#[serde(deny_unknown_fields)]
pub struct KasusRahmen {
    pub praep: String,
    pub casus: Kasus,
}

/// Phase 2 用（未使用だが variant と serde 対応は定義しておく）。
#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
#[serde(deny_unknown_fields)]
pub struct Anapher {
    pub pronomen: String,
}

/// マクロ型の閉集合（12型）。JSONでは "typ" でタグ付けされる。
#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
#[serde(tag = "typ")]
pub enum MacroTyp {
    #[serde(rename = "Prädikat-Rahmen")]
    PraedikatRahmen(PraedikatRahmen),
    #[serde(rename = "Sortal")]
    Sortal(Sortal),
    #[serde(rename = "Referenz")]
    Referenz(Referenz),
    #[serde(rename = "Individuation")]
    Individuation(Individuation),
    #[serde(rename = "Eigenschaft")]
    Eigenschaft(Eigenschaft),
    #[serde(rename = "Modifikator")]
    Modifikator(Modifikator),
    #[serde(rename = "Meta")]
    Meta(Meta),
    #[serde(rename = "Universal")]
    Universal(Universal),
    #[serde(rename = "Negation")]
    Negation(Negation),
    #[serde(rename = "Pol")]
    Pol(Pol),
    #[serde(rename = "Kasus-Rahmen")]
    KasusRahmen(KasusRahmen),
    #[serde(rename = "Anapher")]
    Anapher(Anapher),
}

/// マクロラッパー。JSONでは {"typ": "…", …} の形。
#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
#[serde(transparent)]
pub struct Makro(pub MacroTyp);

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn twelve_types_defined() {
        let json = r#"{"typ":"Prädikat-Rahmen","praedikat":"jagt","slots":[{"rolle":"Subj","casus":"Nom","var":"?X"}]}"#;
        let m: Makro = serde_json::from_str(json).unwrap();
        assert!(matches!(m.0, MacroTyp::PraedikatRahmen(_)));
        let a: Makro = serde_json::from_str(r#"{"typ":"Anapher","pronomen":"er"}"#).unwrap();
        assert!(matches!(a.0, MacroTyp::Anapher(_)));
        // 未知の typ は拒否
        assert!(serde_json::from_str::<Makro>(r#"{"typ":"Geheim","x":1}"#).is_err());
        // deny_unknown_fields
        assert!(
            serde_json::from_str::<Makro>(r#"{"typ":"Referenz","extra":1}"#).is_err()
        );
    }
}

// ---------------------------------------------------------------------------
// 展開エンジン（規則1: スロット束縛, 2: 条件併合, 3: ストア, 5: 極性。4はPhase 2）
// ---------------------------------------------------------------------------

use std::collections::BTreeMap;

use crate::fehler::Fehler;
use crate::morphologie::{ArtikelArt, Lesart};
use crate::parser::{Clause, Konst, Np, Wh};
use crate::qlf::{Qlf, Quantor, QuantorOp};
use crate::tfs::{artikel_definit, Atom, Numerus, Term};
use crate::wissen::{Fakt, Individuum, Wissen};

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum Modus {
    Deklarativ,
    Frage,
    Regel,
}

/// 展開の文脈。質問では個体・事実をローカルにのみ置き、Wissenを変更しない。
pub struct Kontext<'a> {
    pub wissen: &'a mut Wissen,
    pub modus: Modus,
    pub lokal_ind: BTreeMap<String, Individuum>,
    pub lokal_zaehler: BTreeMap<String, usize>,
    pub lokal_fakt: Vec<Fakt>,
    pub neue_fakten: Vec<Fakt>,
    pub var_zaehler: usize,
    pub variablen_nach_lemma: BTreeMap<String, String>,
}

impl<'a> Kontext<'a> {
    pub fn neu(wissen: &'a mut Wissen, modus: Modus) -> Self {
        Kontext {
            wissen,
            modus,
            lokal_ind: BTreeMap::new(),
            lokal_zaehler: BTreeMap::new(),
            lokal_fakt: Vec::new(),
            neue_fakten: Vec::new(),
            var_zaehler: 0,
            variablen_nach_lemma: BTreeMap::new(),
        }
    }

    fn neue_variable(&mut self) -> String {
        self.var_zaehler += 1;
        format!("?v{}", self.var_zaehler)
    }

    pub fn neuer_id(&mut self, lemma: &str, genus: crate::tfs::Genus) -> String {
        if self.modus == Modus::Frage {
            let id = self.lokal_id(lemma, genus);
            return id;
        }
        self.wissen.neuer_id(lemma, genus)
    }

    fn lokal_id(&mut self, lemma: &str, genus: crate::tfs::Genus) -> String {
        let lower = lemma.to_lowercase();
        let chars: Vec<char> = lower.chars().collect();
        let mut prefix_len = 1usize;
        while prefix_len < chars.len() {
            let prefix: String = chars.iter().take(prefix_len).collect();
            let kollidiert = self
                .lokal_ind
                .values()
                .chain(self.wissen.individuen.values())
                .any(|i| i.lemma != lemma && i.lemma.to_lowercase().starts_with(&prefix));
            if !kollidiert {
                break;
            }
            prefix_len += 1;
        }
        let prefix: String = chars.iter().take(prefix_len).collect();
        let n = self.lokal_zaehler.get(&prefix).copied().unwrap_or(0) + 1;
        self.lokal_zaehler.insert(prefix.clone(), n);
        let id = format!("{prefix}_{n}");
        self.lokal_ind.insert(
            id.clone(),
            Individuum {
                id: id.clone(),
                lemma: lemma.to_string(),
                genus,
            },
        );
        id
    }

    fn finde(&self, lemma: &str) -> Vec<String> {
        let mut out: Vec<String> = self
            .lokal_ind
            .values()
            .filter(|i| i.lemma == lemma)
            .map(|i| i.id.clone())
            .collect();
        out.extend(
            self.wissen
                .finde_individuen(lemma)
                .into_iter()
                .map(|i| i.id.clone()),
        );
        out
    }

    fn sortal_atom(&self, lemma: &str, term: Term) -> Atom {
        Atom::neu(Wissen::sortal_praedikat(lemma), vec![term])
    }

    /// NP を項と量指定子に展開する。
    fn np_zu_term(
        &mut self,
        np: &Np,
        surface: usize,
    ) -> Result<(Term, Option<Quantor>), Fehler> {
        let lemma = np.nomen.lemma.clone();
        let genus = np
            .nomen
            .tfs
            .genus
            .ok_or_else(|| Fehler::e310(&lemma, "", None))?;
        match np.artikel_art() {
            Some(ArtikelArt::Definit) => {
                if self.modus == Modus::Regel
                    && let Some(v) = self.variablen_nach_lemma.get(&lemma) {
                        return Ok((Term::Var(v.clone()), None));
                    }
                let ids = self.finde(&lemma);
                match ids.len() {
                    0 => {
                        let id = self.neuer_id(&lemma, genus);
                        if self.modus != Modus::Regel {
                            let f = Fakt {
                                praedikat: Wissen::sortal_praedikat(&lemma),
                                args: vec![id.clone()],
                                polaritaet: true,
                                quelle: String::new(),
                            };
                            if self.modus == Modus::Frage {
                                self.lokal_fakt.push(f);
                            } else {
                                self.neue_fakten.push(f);
                            }
                        }
                        Ok((Term::Konst(id), None))
                    }
                    1 => Ok((Term::Konst(ids.into_iter().next().unwrap_or_default()), None)),
                    n => {
                        let plural = np
                            .nomen
                            .plural
                            .clone()
                            .unwrap_or_else(|| lemma.clone());
                        Err(Fehler::e400(
                            &lemma,
                            n as i64,
                            &plural,
                            Some(np.nomen.position),
                        ))
                    }
                }
            }
            Some(ArtikelArt::Indefinit) => {
                let v = self.neue_variable();
                if self.modus == Modus::Regel {
                    self.variablen_nach_lemma.insert(lemma.clone(), v.clone());
                }
                let q = Quantor {
                    op: QuantorOp::Exists,
                    var: v.clone(),
                    restrictor: self.sortal_atom(&lemma, Term::Var(v.clone())),
                    surface,
                };
                Ok((Term::Var(v), Some(q)))
            }
            Some(ArtikelArt::Universal) => {
                let v = self.neue_variable();
                if self.modus == Modus::Regel {
                    self.variablen_nach_lemma.insert(lemma.clone(), v.clone());
                }
                let q = Quantor {
                    op: QuantorOp::Forall,
                    var: v.clone(),
                    restrictor: self.sortal_atom(&lemma, Term::Var(v.clone())),
                    surface,
                };
                Ok((Term::Var(v), Some(q)))
            }
            Some(ArtikelArt::Negation) => {
                let v = self.neue_variable();
                if self.modus == Modus::Regel {
                    self.variablen_nach_lemma.insert(lemma.clone(), v.clone());
                }
                let q = Quantor {
                    op: QuantorOp::NotExists,
                    var: v.clone(),
                    restrictor: self.sortal_atom(&lemma, Term::Var(v.clone())),
                    surface,
                };
                Ok((Term::Var(v), Some(q)))
            }
            None => {
                let ids = self.finde(&lemma);
                match ids.len() {
                    1 => Ok((Term::Konst(ids.into_iter().next().unwrap_or_default()), None)),
                    _ => {
                        let id = self.neuer_id(&lemma, genus);
                        Ok((Term::Konst(id), None))
                    }
                }
            }
        }
    }
}

/// 1節の展開結果。
pub struct ClauseSem {
    pub qlf: Qlf,
    pub quelle: String,
}

fn konst_surface(k: &Konst) -> String {
    match k {
        Konst::Np(np) => np.surface(),
        Konst::Pp { np, .. } => np.surface(),
        Konst::Adv(a) => a.clone(),
        Konst::Adjektiv(l) => l.surface.clone(),
        Konst::Pronomen(l) => l.surface.clone(),
        Konst::Pol => "nicht".to_string(),
    }
}

fn klein_anfang(s: &str) -> String {
    let mut ch = s.chars();
    match ch.next() {
        Some(c) => c.to_lowercase().collect::<String>() + ch.as_str(),
        None => String::new(),
    }
}

fn gross_anfang(s: &str) -> String {
    let mut ch = s.chars();
    match ch.next() {
        Some(c) => c.to_uppercase().collect::<String>() + ch.as_str(),
        None => String::new(),
    }
}

/// 1節を展開する（役割振り分け＋TFS単一化＋マクロ展開）。
pub fn expand_clause(
    ctx: &mut Kontext,
    clause: &Clause,
    wh: Option<&Wh>,
) -> Result<ClauseSem, Fehler> {
    let alle: Vec<&Konst> = clause.vorfeld.iter().chain(clause.mittelfeld.iter()).collect();
    // 主語: Vorfeld優先で Nom を持つNP、なければ代名詞
    let subject_idx = alle
        .iter()
        .position(|k| matches!(k, Konst::Pronomen(_)))
        .or_else(|| {
            alle.iter()
                .position(|k| matches!(k, Konst::Np(np) if np.casus_kandidaten().contains(&Kasus::Nom)))
        });
    let Some(si) = subject_idx else {
        return Err(Fehler::e300(&clause.verb.lemma, Kasus::Nom, Some(clause.verb.position)));
    };
    let Some(subject_konst) = alle.get(si) else {
        return Err(Fehler::e300(&clause.verb.lemma, Kasus::Nom, Some(clause.verb.position)));
    };
    let subject_konst = *subject_konst;
    let (subject_np, subject_pronomen) = match subject_konst {
        Konst::Np(np) => (Some(np.clone()), false),
        Konst::Pronomen(_l) => (None, true),
        _ => (None, false),
    };
    // 主語と動詞の一致検査
    if let Some(ref np) = subject_np {
        if np.nomen.tfs.numerus == Some(Numerus::Pl) {
            let plural = np.nomen.plural.clone().unwrap_or_else(|| np.nomen.lemma.clone());
            return Err(Fehler::e400(&np.nomen.lemma, 2, &plural, Some(np.nomen.position)));
        }
        let subj_num = np.nomen.tfs.numerus.unwrap_or(Numerus::Sg);
        let verb_num = clause.verb.tfs.numerus.unwrap_or(Numerus::Sg);
        if subj_num != verb_num {
            return Err(Fehler::e210(
                &klein_anfang(&np.surface()),
                &clause.verb.surface,
                Some(clause.verb.position),
            ));
        }
    }
    // 主語以外の構成素を valenz スロットに割り当てる
    let valenz = clause.verb.valenz.clone();
    let copula = clause.verb.lemma == "sein";
    let mut slot_zu_term: BTreeMap<String, (Term, Option<Quantor>)> = BTreeMap::new();
    let mut slot_zu_surface: BTreeMap<String, String> = BTreeMap::new();
    let mut praedikativ: Option<Konst> = None;
    let mut surface_counter = 0usize;
    let mut used = vec![false; alle.len()];
    if let Some(u) = used.get_mut(si) {
        *u = true;
    }
    // まず主語の項を作る
    let mut subject_term: Option<Term> = None;
    let mut subject_quantor: Option<Quantor> = None;
    if let Some(ref np) = subject_np {
        let (t, q) = ctx.np_zu_term(np, surface_counter)?;
        surface_counter += 1;
        subject_term = Some(t);
        subject_quantor = q;
    }
    for (i, k) in alle.iter().enumerate() {
        if used.get(i).copied().unwrap_or(false) {
            continue;
        }
        match k {
            Konst::Np(np) => {
                if copula && praedikativ.is_none() && np.artikel_art().is_some() {
                    // sein の述語名詞
                    let (t, q) = ctx.np_zu_term(np, surface_counter)?;
                    surface_counter += 1;
                    if subject_pronomen {
                        subject_term = Some(t.clone());
                        subject_quantor = q.clone();
                    }
                    slot_zu_term.insert("Praedikativ".to_string(), (t, q));
                    praedikativ = Some((*k).clone());
                    if let Some(u) = used.get_mut(i) {
                    *u = true;
                }
                    continue;
                }
                let mut casus = np
                    .casus_kandidaten()
                    .into_iter()
                    .find(|c| *c != Kasus::Nom)
                    .unwrap_or(Kasus::Nom);
                if copula {
                    casus = Kasus::Nom;
                }
                let slot = valenz
                    .iter()
                    .find(|s| s.rolle != "Subj" && s.rolle != "Praedikativ" && s.praep.is_none() && s.casus == casus)
                    .or_else(|| {
                        valenz
                            .iter()
                            .find(|s| s.rolle != "Subj" && s.rolle != "Praedikativ" && s.praep.is_none())
                    });
                let Some(slot) = slot else {
                    return Err(Fehler::e301(
                        &clause.verb.lemma,
                        casus,
                        Some(np.nomen.position),
                    ));
                };
                if slot_zu_term.contains_key(&slot.rolle) {
                    return Err(Fehler::e301(&clause.verb.lemma, casus, Some(np.nomen.position)));
                }
                let (t, q) = ctx.np_zu_term(np, surface_counter)?;
                surface_counter += 1;
                slot_zu_term.insert(slot.rolle.clone(), (t, q));
                slot_zu_surface.insert(slot.rolle.clone(), np.surface());
                if let Some(u) = used.get_mut(i) {
                    *u = true;
                }
            }
            Konst::Pp { praep, casus, np } => {
                let slot = valenz
                    .iter()
                    .find(|s| s.praep.as_deref() == Some(praep.as_str()));
                let Some(slot) = slot else {
                    return Err(Fehler::e301(&clause.verb.lemma, *casus, Some(np.nomen.position)));
                };
                let (t, q) = ctx.np_zu_term(np, surface_counter)?;
                surface_counter += 1;
                slot_zu_term.insert(slot.rolle.clone(), (t, q));
                slot_zu_surface.insert(slot.rolle.clone(), np.surface());
                if let Some(u) = used.get_mut(i) {
                    *u = true;
                }
            }
            Konst::Adjektiv(l) => {
                if copula {
                    praedikativ = Some(Konst::Adjektiv(l.clone()));
                    if let Some(u) = used.get_mut(i) {
                    *u = true;
                }
                }
            }
            Konst::Adv(_) | Konst::Pronomen(_) | Konst::Pol => {}
        }
    }
    // 必須スロットの充足検査（wh が埋めるスロットは免除）
    for slot in &valenz {
        if slot.rolle == "Subj" {
            continue;
        }
        let wh_belegt = wh.map(|w| w.casus == slot.casus).unwrap_or(false);
        if !slot_zu_term.contains_key(&slot.rolle) && !wh_belegt && !(copula && slot.rolle == "Praedikativ" && praedikativ.is_some()) {
            if copula && slot.rolle == "Praedikativ" {
                return Err(Fehler::e300(&clause.verb.lemma, Kasus::Nom, Some(clause.verb.position)));
            }
            return Err(Fehler::e300(&clause.verb.lemma, slot.casus, Some(clause.verb.position)));
        }
    }
    // アトム構築
    let mut quantoren: Vec<Quantor> = Vec::new();
    if let Some(q) = subject_quantor.clone() {
        quantoren.push(q);
    }
    for (_, q) in slot_zu_term.values() {
        if let Some(q) = q {
            quantoren.push(q.clone());
        }
    }
    quantoren.sort_by_key(|q| q.surface);
    let atom = if copula {
        match &praedikativ {
            Some(Konst::Np(np)) => {
                let t = subject_term.clone().unwrap_or(Term::Var("?v0".into()));
                ctx.sortal_atom(&np.nomen.lemma, t)
            }
            Some(Konst::Adjektiv(l)) => {
                let t = subject_term.clone().unwrap_or(Term::Var("?v0".into()));
                Atom::neu(l.lemma.clone(), vec![t])
            }
            _ => {
                let t = subject_term.clone().unwrap_or(Term::Var("?v0".into()));
                Atom::neu(clause.verb.lemma.clone(), vec![t])
            }
        }
    } else {
        let makro = clause.verb.makro.clone();
        let Some(MacroTyp::PraedikatRahmen(rahmen)) = makro else {
            return Err(Fehler::e310(&clause.verb.surface, &clause.verb.lemma, None));
        };
        let mut args: Vec<Term> = Vec::new();
        for slot in &rahmen.slots {
            let term = if slot.rolle == "Subj" {
                subject_term.clone().unwrap_or(Term::Var("?v0".into()))
            } else {
                slot_zu_term
                    .get(&slot.rolle)
                    .map(|(t, _)| t.clone())
                    .unwrap_or(Term::Var(slot.var.clone()))
            };
            args.push(term);
        }
        // wh 変数の差し込み
        if let Some(wh) = wh {
            let wh_var = Term::Var("?wh".to_string());
            if wh.casus == Kasus::Nom {
                if let Some(a0) = args.first_mut() {
                    *a0 = wh_var;
                }
            } else {
                //該当する格のスロットを探して置換
                for (i, slot) in rahmen.slots.iter().enumerate() {
                    if slot.casus == wh.casus && slot.rolle != "Subj"
                        && let Some(a) = args.get_mut(i) {
                            *a = wh_var.clone();
                        }
                }
            }
        }
        Atom::neu(rahmen.praedikat.clone(), args)
    };
    let polaritaet = !clause.negiert;
    let qlf = Qlf {
        quantoren,
        atom,
        polaritaet,
    };
    // quelle（登録文の再構成: 入力の表層を保持）
    let mut quelle_teile: Vec<String> = Vec::new();
    if let Some(np) = &subject_np {
        quelle_teile.push(gross_anfang(&np.surface()));
    } else if let Konst::Pronomen(l) = subject_konst {
        quelle_teile.push(gross_anfang(&l.surface));
    }
    if copula {
        quelle_teile.push("ist".to_string());
        if let Some(p) = &praedikativ {
            quelle_teile.push(konst_surface(p));
        }
    } else {
        let sg3 = ctx
            .wissen
            .lexikon
            .get(&clause.verb.lemma)
            .and_then(|l| l.flex.as_ref().map(|f| f.praes.sg3.clone()))
            .unwrap_or_else(|| clause.verb.surface.clone());
        quelle_teile.push(sg3);
        for slot in &valenz {
            if slot.rolle == "Subj" {
                continue;
            }
            if let Some(s) = slot_zu_surface.get(&slot.rolle) {
                quelle_teile.push(s.clone());
            }
        }
    }
    if clause.negiert {
        quelle_teile.push("nicht".to_string());
    }
    let mut quelle = quelle_teile.join(" ");
    quelle.push('.');
    Ok(ClauseSem { qlf, quelle })
}

/// 定冠詞つきNPを個体参照して id を得る（Zeig alles über <NP> 用）。
pub fn referenz_id(wissen: &Wissen, np: &Np) -> Result<String, Fehler> {
    let ids = wissen.finde_individuen(&np.nomen.lemma);
    match ids.len() {
        1 => Ok(ids.into_iter().next().map(|i| i.id.clone()).unwrap_or_default()),
        0 => Err(Fehler::e400(
            &np.nomen.lemma,
            0,
            &np.nomen.plural.clone().unwrap_or_else(|| np.nomen.lemma.clone()),
            None,
        )),
        n => Err(Fehler::e400(
            &np.nomen.lemma,
            n as i64,
            &np.nomen.plural.clone().unwrap_or_else(|| np.nomen.lemma.clone()),
            None,
        )),
    }
}

pub fn _artikel_definit_unused() -> &'static str {
    artikel_definit(Kasus::Nom, crate::tfs::Genus::M, Numerus::Sg)
}

pub fn _lesart_unused(_l: Lesart) {}
