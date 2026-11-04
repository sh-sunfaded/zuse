//! 定動詞位置の検出（V1 / V2 / 終止符）と文型判定。

use crate::fehler::Fehler;
use crate::morphologie::Lesart;
use crate::tfs::Pos;
use crate::tokenizer::Token;

#[derive(Debug, Clone, PartialEq, Eq)]
pub enum Satztyp {
    /// 命令文（Berechne / Zeig … / Vergiss … / Hilfe / Ende）
    Befehl,
    /// 主文 V2（定動詞が2番目の構成素）
    V2,
    /// Yes/No質問 V1（定動詞が文頭）
    V1,
    /// W質問
    Wfrage,
    /// 前置された従属節（weil/dass/wenn …, 主節）
    Vorangestellt,
}

fn wort_indexe(tokens: &[Token]) -> Vec<usize> {
    tokens
        .iter()
        .enumerate()
        .filter(|(_, t)| !t.interp)
        .map(|(i, _)| i)
        .collect()
}

pub fn ist_finite_verb(lesarten: &[Lesart]) -> bool {
    lesarten
        .iter()
        .any(|l| l.tfs.pos == Pos::Verb && l.tfs.tempus.is_some())
}

pub fn bestimme(tokens: &[Token], lesarten: &[Vec<Lesart>]) -> Result<Satztyp, Fehler> {
    let worte = wort_indexe(tokens);
    let Some(first) = worte.first() else {
        return Ok(Satztyp::V2);
    };
    let Some(erste) = lesarten.get(*first) else {
        return Ok(Satztyp::V2);
    };
    if erste.iter().any(|l| l.tfs.pos == Pos::Meta) {
        return Ok(Satztyp::Befehl);
    }
    let letztes_punkt = tokens.iter().rev().find(|t| t.interp).map(|t| t.text.as_str());
    if tokens.last().map(|t| !t.interp).unwrap_or(true) {
        return Err(Fehler::e200(tokens.last().map(|t| t.position)));
    }
    if letztes_punkt == Some("?") {
        let Some(erste_lesarten) = lesarten.get(*first) else {
            return Err(Fehler::e202(tokens.get(*first).map(|t| t.position)));
        };
        if erste_lesarten.iter().any(|l| l.tfs.pos == Pos::W) {
            return Ok(Satztyp::Wfrage);
        }
        if ist_finite_verb(erste_lesarten) {
            return Ok(Satztyp::V1);
        }
        return Err(Fehler::e202(tokens.get(*first).map(|t| t.position)));
    }
    if erste.iter().any(|l| l.tfs.pos == Pos::Konj && l.tfs.lemma == "weil" || l.tfs.pos == Pos::Konj && l.tfs.lemma == "dass" || l.tfs.pos == Pos::Konj && l.tfs.lemma == "wenn") {
        return Ok(Satztyp::Vorangestellt);
    }
    // V2: 定動詞は2番目の構成素。語の途中で最初に現れた動詞が定動詞。
    for &w in worte.iter().skip(1) {
        if lesarten.get(w).is_some_and(|l| ist_finite_verb(l)) {
            return Ok(Satztyp::V2);
        }
    }
    // 前置動詞（V1語順）の平叙文（従属節後の主節など）も受理する
    if ist_finite_verb(erste) {
        return Ok(Satztyp::V1);
    }
    Err(Fehler::e200(
        tokens
            .get(*worte.get(1).unwrap_or(first))
            .map(|t| t.position),
    ))
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::morphologie::analysiere;
    use crate::tokenizer::tokenisiere;
    use crate::wissen::Wissen;

    fn bestimme_str(s: &str) -> Result<Satztyp, Fehler> {
        let w = Wissen::neu();
        let toks = tokenisiere(s);
        let l = analysiere(&toks, &w.lexikon)?;
        bestimme(&toks, &l)
    }

    #[test]
    fn satzarten() {
        assert_eq!(bestimme_str("Der Hund jagt die Katze.").unwrap(), Satztyp::V2);
        assert_eq!(bestimme_str("Jagt der Hund die Katze?").unwrap(), Satztyp::V1);
        assert_eq!(bestimme_str("Was jagt der Hund?").unwrap(), Satztyp::Wfrage);
        assert_eq!(bestimme_str("Zeig alle Fakten.").unwrap(), Satztyp::Befehl);
        assert_eq!(
            bestimme_str("Weil der Hund müde war, schlief der Hund.").unwrap(),
            Satztyp::Vorangestellt
        );
        assert_eq!(bestimme_str("Der Hund jagt die Katze").unwrap_err().code(), "E200");
        assert_eq!(bestimme_str("Der Hund die Katze jagt?").unwrap_err().code(), "E202");
    }
}
