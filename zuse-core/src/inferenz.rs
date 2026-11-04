//! SLD導出・単一化・NAF・導出深さ制限・証明木。

use std::collections::BTreeSet;

use crate::antwort::Antwort;
use crate::fehler::Fehler;
use crate::qlf::Qlf;
use crate::tfs::{apply_atom, unifiziere, Atom, Subst, Term};
use crate::wissen::{Fakt, Wissen};
use crate::parser::Wh;

/// 導出深さの固定上限（READMEに明記）。この深さでループを検出したら E600。
pub const MAX_TIEFE: usize = 100;

/// 証明木の1ノード。
#[derive(Debug, Clone)]
pub struct Beweis {
    pub ziel: Atom,
    pub fakten: BTreeSet<usize>,
    pub regeln: BTreeSet<usize>,
    pub lokal: bool,
    pub subst: Subst,
}

/// 目標アトムの証明をすべて求める。polaritaet=false なら陰性事実・陰性規則を探す。
pub fn beweise(
    ziel: &Atom,
    polaritaet: bool,
    wissen: &Wissen,
    lokal: &[Fakt],
) -> Result<Vec<Beweis>, Fehler> {
    let mut proofs: Vec<Beweis> = Vec::new();
    let mut pfad: Vec<String> = Vec::new();
    sld(
        ziel,
        polaritaet,
        wissen,
        lokal,
        &mut Subst::new(),
        0,
        &mut pfad,
        &mut proofs,
    )?;
    Ok(proofs)
}

fn fakt_atom(f: &Fakt) -> Atom {
    Atom {
        praedikat: f.praedikat.clone(),
        args: f.args.iter().map(|a| Term::Konst(a.clone())).collect(),
    }
}

#[allow(clippy::too_many_arguments)]
fn sld(
    ziel: &Atom,
    polaritaet: bool,
    wissen: &Wissen,
    lokal: &[Fakt],
    subst: &mut Subst,
    tiefe: usize,
    pfad: &mut Vec<String>,
    proofs: &mut Vec<Beweis>,
) -> Result<(), Fehler> {
    if tiefe > MAX_TIEFE {
        return Err(Fehler::e600(None));
    }
    let key = format!("{ziel}|{polaritaet}");
    if pfad.contains(&key) {
        return Ok(()); // ループ枝刈り
    }
    pfad.push(key);
    for (i, f) in wissen.fakt.iter().enumerate() {
        if f.polaritaet != polaritaet {
            continue;
        }
        let mut s2 = subst.clone();
        if unifiziere(ziel, &fakt_atom(f), &mut s2) {
            proofs.push(Beweis {
                ziel: apply_atom(&s2, ziel),
                fakten: BTreeSet::from([i]),
                regeln: BTreeSet::new(),
                lokal: false,
                subst: s2,
            });
        }
    }
    for f in lokal {
        if f.polaritaet != polaritaet {
            continue;
        }
        let mut s2 = subst.clone();
        if unifiziere(ziel, &fakt_atom(f), &mut s2) {
            proofs.push(Beweis {
                ziel: apply_atom(&s2, ziel),
                fakten: BTreeSet::new(),
                regeln: BTreeSet::new(),
                lokal: true,
                subst: s2,
            });
        }
    }
    for (i, r) in wissen.regeln.iter().enumerate() {
        if r.negativ != !polaritaet {
            continue;
        }
        let mut s2 = subst.clone();
        if !unifiziere(ziel, &r.kopf, &mut s2) {
            continue;
        }
        let mut agg = Beweis {
            ziel: apply_atom(&s2, ziel),
            fakten: BTreeSet::new(),
            regeln: BTreeSet::from([i]),
            lokal: false,
            subst: s2.clone(),
        };
        let mut ok = true;
        for body in &r.koerper {
            let body_atom = apply_atom(&s2, body);
            let mut teil: Vec<Beweis> = Vec::new();
            sld(
                &body_atom,
                true,
                wissen,
                lokal,
                &mut s2,
                tiefe + 1,
                pfad,
                &mut teil,
            )?;
            if teil.is_empty() {
                ok = false;
                break;
            }
            for t in &teil {
                agg.fakten.extend(t.fakten.iter().copied());
                agg.regeln.extend(t.regeln.iter().copied());
                if t.lokal {
                    agg.lokal = true;
                }
            }
        }
        if ok {
            agg.subst = s2;
            proofs.push(agg);
        }
    }
    pfad.pop();
    Ok(())
}

/// 質問に応答する（Belnap四値 / W質問）。証明木を Wissen に記録する。
pub fn frage_beantworten(
    qlf: &Qlf,
    wh: Option<&Wh>,
    wissen: &mut Wissen,
    lokal: &[Fakt],
) -> Result<Antwort, Fehler> {
    let pos = beweise(&qlf.atom, true, wissen, lokal)?;
    let neg = beweise(&qlf.atom, false, wissen, lokal)?;
    let antwort = if let Some(wh) = wh {
        crate::antwort::wh_antwort(&qlf.atom, &pos, wh, wissen)
    } else {
        crate::antwort::belnap_antwort(&pos, &neg, wissen)
    };
    // 証明木の記録（Zeig den Beweis。用）
    let mut zeilen: Vec<String> = Vec::new();
    for p in pos.iter().chain(neg.iter()) {
        zeilen.push(format!("|- {}", p.ziel));
        for i in &p.fakten {
            if let Some(f) = wissen.fakt.get(*i) {
                zeilen.push(format!("   Fakt: {}{}", f.praedikat, args_text(f)));
            }
        }
        for i in &p.regeln {
            if let Some(r) = wissen.regeln.get(*i) {
                zeilen.push(format!("   Regel: {}", r.quelle));
            }
        }
    }
    if pos.is_empty() && neg.is_empty() {
        zeilen.push("kein Beweis".to_string());
    }
    wissen.letzter_beweis = zeilen;
    Ok(antwort)
}

fn args_text(f: &Fakt) -> String {
    if f.args.is_empty() {
        return String::new();
    }
    format!("({})", f.args.join(","))
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::tfs::Genus;

    fn wissen_mit_fakt() -> Wissen {
        let mut w = Wissen::neu();
        let id = w.neuer_id("Hund", Genus::M);
        w.fakt_registrieren(Fakt {
            praedikat: "jagt".into(),
            args: vec![id.clone(), "k_1".into()],
            polaritaet: true,
            quelle: "Der Hund jagt die Katze.".into(),
        });
        w
    }

    #[test]
    fn sld_fact() {
        let w = wissen_mit_fakt();
        let ziel = Atom::neu("jagt", vec![Term::Konst("h_1".into()), Term::Konst("k_1".into())]);
        let proofs = beweise(&ziel, true, &w, &[]).unwrap();
        assert_eq!(proofs.len(), 1);
        let ziel2 = Atom::neu("jagt", vec![Term::Konst("h_1".into()), Term::Konst("m_1".into())]);
        assert!(beweise(&ziel2, true, &w, &[]).unwrap().is_empty());
    }

    #[test]
    fn naf_negative_only() {
        let mut w = wissen_mit_fakt();
        w.fakt_registrieren(Fakt {
            praedikat: "jagt".into(),
            args: vec!["h_1".into(), "k_1".into()],
            polaritaet: false,
            quelle: "Der Hund jagt die Katze nicht.".into(),
        });
        let ziel = Atom::neu("jagt", vec![Term::Konst("h_1".into()), Term::Konst("k_1".into())]);
        assert!(beweise(&ziel, true, &w, &[]).unwrap().len() == 1);
        assert!(beweise(&ziel, false, &w, &[]).unwrap().len() == 1);
    }
}
