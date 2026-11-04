//! QLF→DRS→Horn節への変換（量化・個体化・規則形成）。

use crate::fehler::Fehler;
use crate::makro::{expand_clause, ClauseSem, Kontext, Modus};
use crate::parser::{Befehl, Satz, Wh};
use crate::qlf::{Qlf, QuantorOp};
use crate::tfs::{apply_atom, Atom, Genus, Pos, Subst, Term};
use crate::wissen::{Fakt, Regel, Wissen};

/// 文の処理結果。
pub enum Aktion {
    /// Wissenへ登録済み（出力なし）
    Registriert,
    Frage {
        qlf: Qlf,
        wh: Option<Wh>,
        lokal: Vec<Fakt>,
    },
    Befehl(Befehl),
}

pub fn verarbeite(satz: &Satz, zeile: &str, wissen: &mut Wissen) -> Result<Aktion, Fehler> {
    match satz {
        Satz::Befehl(b) => Ok(Aktion::Befehl(b.clone())),
        Satz::Frage { wh, clause } => {
            let mut ctx = Kontext::neu(wissen, Modus::Frage);
            let sem = expand_clause(&mut ctx, clause, wh.as_ref())?;
            let lesarten = sem.qlf.lesarten();
            let lokal = std::mem::take(&mut ctx.lokal_fakt);
            let qlf = sem.qlf;
            drop(ctx);
            wissen.letzte_lesarten = Some(lesarten);
            Ok(Aktion::Frage {
                qlf,
                wh: wh.clone(),
                lokal,
            })
        }
        Satz::Deklarativ(clauses) => {
            if clauses.len() == 2
                && clauses.first().and_then(|c| c.konj.as_deref()) == Some("wenn")
            {
                // 条件文 → Horn規則（後方連鎖）
                let mut ctx = Kontext::neu(wissen, Modus::Regel);
                let Some(neben_clause) = clauses.first() else {
                    return Err(Fehler::e201(None));
                };
                let neben = expand_clause(&mut ctx, neben_clause, None)?;
                let Some(haupt_clause) = clauses.get(1) else {
                    return Err(Fehler::e201(None));
                };
                let haupt = expand_clause(&mut ctx, haupt_clause, None)?;
                let mut koerper: Vec<Atom> = neben
                    .qlf
                    .quantoren
                    .iter()
                    .map(|q| q.restrictor.clone())
                    .collect();
                koerper.push(neben.qlf.atom.clone());
                let regel = Regel {
                    kopf: haupt.qlf.atom.clone(),
                    koerper,
                    negativ: !haupt.qlf.polaritaet,
                    quelle: zeile.to_string(),
                };
                drop(ctx);
                wissen.regeln.push(regel);
                Ok(Aktion::Registriert)
            } else if clauses.len() >= 2 && clauses.first().map(|c| c.konj.is_some()).unwrap_or(false) {
                // weil/dass: 主節・従属節の内容をすべて事実として登録
                for clause in clauses {
                    let mut ctx = Kontext::neu(wissen, Modus::Deklarativ);
                    let sem = expand_clause(&mut ctx, clause, None)?;
                    let lesarten = sem.qlf.lesarten();
                    let fakten = registriere(ctx, sem);
                    for f in fakten {
                        wissen.fakt_registrieren(f);
                    }
                    wissen.letzte_lesarten = Some(lesarten);
                }
                Ok(Aktion::Registriert)
            } else {
                let Some(clause) = clauses.first() else {
                    return Ok(Aktion::Registriert);
                };
                let mut ctx = Kontext::neu(wissen, Modus::Deklarativ);
                let sem = expand_clause(&mut ctx, clause, None)?;
                let lesarten = sem.qlf.lesarten();
                let hat_exists = sem.qlf.quantoren.iter().any(|q| q.op == QuantorOp::Exists);
                let hat_quant = sem
                    .qlf
                    .quantoren
                    .iter()
                    .any(|q| q.op != QuantorOp::Exists);
                if hat_exists && sem.qlf.quantoren.len() > 1 {
                    // ∃ と他の量指定子の混在（例: Ein Hund jagt jede Katze。）は消黙
                    drop(ctx);
                    wissen.letzte_lesarten = Some(lesarten);
                    return Ok(Aktion::Registriert);
                }
                if hat_quant {
                    // 全称/否定量指定子のみ → 規則
                    let koerper: Vec<Atom> = sem
                        .qlf
                        .quantoren
                        .iter()
                        .map(|q| q.restrictor.clone())
                        .collect();
                    let negativ = !sem.qlf.polaritaet
                        || sem
                            .qlf
                            .quantoren
                            .iter()
                            .any(|q| q.op == QuantorOp::NotExists);
                    let regel = Regel {
                        kopf: sem.qlf.atom.clone(),
                        koerper,
                        negativ,
                        quelle: zeile.to_string(),
                    };
                    drop(ctx);
                    wissen.regeln.push(regel);
                    wissen.letzte_lesarten = Some(lesarten);
                    return Ok(Aktion::Registriert);
                }
                let fakten = registriere(ctx, sem);
                for f in fakten {
                    wissen.fakt_registrieren(f);
                }
                wissen.letzte_lesarten = Some(lesarten);
                Ok(Aktion::Registriert)
            }
        }
    }
}

/// 宣言文を事実として登録するための事实列を作る。∃変数は新規個体（定数）に置き換える。
fn registriere(mut ctx: Kontext, sem: ClauseSem) -> Vec<Fakt> {
    let mut neu: Vec<Fakt> = Vec::new();
    let mut subst: Subst = Subst::new();
    let mut ex: Vec<(String, String, Genus)> = Vec::new();
    for q in &sem.qlf.quantoren {
        if q.op == QuantorOp::Exists {
            let pred = &q.restrictor.praedikat;
            if let Some((k, l)) = ctx
                .wissen
                .lexikon
                .iter()
                .find(|(k, l)| l.pos == Pos::Nomen && k.to_lowercase() == *pred)
            {
                ex.push((q.var.clone(), k.clone(), l.genus.unwrap_or(Genus::N)));
            }
        }
    }
    let mut ex_fakten: Vec<Fakt> = Vec::new();
    for (var, key, genus) in ex {
        let id = ctx.neuer_id(&key, genus);
        subst.insert(var.clone(), Term::Konst(id.clone()));
        ex_fakten.push(Fakt {
            praedikat: Wissen::sortal_praedikat(&key),
            args: vec![id],
            polaritaet: true,
            quelle: sem.quelle.clone(),
        });
    }
    // 登録順: 定冠詞の自動個体化による種類事実 → 主事実 → ∃導入の種類事実
    neu.append(&mut ctx.neue_fakten);
    let atom = apply_atom(&subst, &sem.qlf.atom);
    let args: Vec<String> = atom
        .args
        .iter()
        .filter_map(|t| match t {
            Term::Konst(c) => Some(c.clone()),
            Term::Var(_) => None,
        })
        .collect();
    if args.len() == atom.args.len() {
        neu.push(Fakt {
            praedikat: atom.praedikat.clone(),
            args,
            polaritaet: sem.qlf.polaritaet,
            quelle: sem.quelle.clone(),
        });
    }
    neu.extend(ex_fakten);
    neu
}
