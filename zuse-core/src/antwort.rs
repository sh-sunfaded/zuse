//! ドイツ語応答テンプレート（Belnap四値・語用切替・根拠文生成）。
//! 応答文字列を所有するのはこのモジュールと fehler.rs のみ。

use crate::fehler::Fehler;
use crate::inferenz::Beweis;
use crate::makro;
use crate::parser::{Befehl, Wh};
use crate::tfs::{artikel_definit, artikel_indefinit, Atom, Kasus, Numerus, Pos, Term};
use crate::wissen::{Fakt, Wissen};

/// 応答。内部設定は自由（例: 沈黙/文字列/複数行）。
#[derive(Debug, Clone, PartialEq, Eq)]
pub struct Antwort {
    pub zeilen: Vec<String>,
}

impl Antwort {
    pub fn neu(zeilen: Vec<String>) -> Self {
        Antwort { zeilen }
    }

    pub fn leer() -> Self {
        Antwort { zeilen: Vec::new() }
    }
}

pub fn klein_anfang(s: &str) -> String {
    let mut ch = s.chars();
    match ch.next() {
        Some(c) => c.to_lowercase().collect::<String>() + ch.as_str(),
        None => String::new(),
    }
}

pub fn gross_anfang(s: &str) -> String {
    let mut ch = s.chars();
    match ch.next() {
        Some(c) => c.to_uppercase().collect::<String>() + ch.as_str(),
        None => String::new(),
    }
}

// ---------------------------------------------------------------------------
// Belnap四値応答
// ---------------------------------------------------------------------------

pub fn belnap_antwort(pos: &[Beweis], neg: &[Beweis], wissen: &Wissen) -> Antwort {
    match (pos.is_empty(), neg.is_empty()) {
        (false, false) => Antwort::neu(vec![
            "Ja und nein.".to_string(),
            format!("Ja, denn {}.", denn_text(pos, wissen)),
            format!("Nein, denn {}.", denn_text(neg, wissen)),
        ]),
        (false, true) => {
            if grundzahl(pos, wissen) <= 1 {
                Antwort::neu(vec!["Ja.".to_string()])
            } else {
                Antwort::neu(vec![format!("Ja, denn {}.", denn_text(pos, wissen))])
            }
        }
        (true, false) => Antwort::neu(vec![format!(
            "Nein, denn {}.",
            denn_text(neg, wissen)
        )]),
        (true, true) => {
            if wissen.offen {
                Antwort::neu(vec!["Ich weiß es nicht.".to_string()])
            } else {
                Antwort::neu(vec!["Nein.".to_string()])
            }
        }
    }
}

/// 根拠の個数（種類事実は数えない）。
fn grundzahl(proofs: &[Beweis], wissen: &Wissen) -> usize {
    let mut fakten: std::collections::BTreeSet<usize> = Default::default();
    let mut regeln: std::collections::BTreeSet<usize> = Default::default();
    for p in proofs {
        fakten.extend(p.fakten.iter().copied());
        regeln.extend(p.regeln.iter().copied());
    }
    let f = fakten
        .iter()
        .filter(|i| {
            wissen
                .fakt
                .get(**i)
                .map(|f| !wissen.ist_sortal(f))
                .unwrap_or(false)
        })
        .count();
    f + regeln.len()
}

/// denn 根拠文: 事実（登録文を小文字で開始）＋規則（包括文）を ", und " で接続。
fn denn_text(proofs: &[Beweis], wissen: &Wissen) -> String {
    let mut fakten: std::collections::BTreeSet<usize> = Default::default();
    let mut regeln: std::collections::BTreeSet<usize> = Default::default();
    for p in proofs {
        fakten.extend(p.fakten.iter().copied());
        regeln.extend(p.regeln.iter().copied());
    }
    let mut texte: Vec<String> = Vec::new();
    for i in fakten {
        if let Some(f) = wissen.fakt.get(i)
            && !wissen.ist_sortal(f) {
                texte.push(klein_anfang(f.quelle.trim_end_matches('.')));
            }
    }
    for i in regeln {
        if let Some(r) = wissen.regeln.get(i) {
            if r.negativ {
                texte.push(klein_anfang(r.quelle.trim_end_matches('.')));
            } else {
                texte.push(regel_generic(r, wissen));
            }
        }
    }
    texte.dedup();
    texte.join(", und ")
}

/// 正の規則を包括文に再文する。例: glücklick(X) :- hund(X), hat(X,K), knochen(K)
/// → "jeder Hund mit einem Knochen ist glücklich"。
fn regel_generic(r: &crate::wissen::Regel, wissen: &Wissen) -> String {
    let subj = match r.kopf.args.first() {
        Some(Term::Var(v)) => Term::Var(v.clone()),
        _ => return klein_anfang(&r.quelle),
    };
    let mut noun: Option<String> = None;
    for b in &r.koerper {
        if b.args.len() == 1 && b.args.first() == Some(&subj) && wissen.ist_nomen_praedikat(&b.praedikat)
            && let Some((k, _)) = wissen
                .lexikon
                .iter()
                .find(|(k, l)| l.pos == Pos::Nomen && k.to_lowercase() == b.praedikat)
            {
                noun = Some(k.clone());
            }
    }
    let mut text = format!("jeder {}", noun.unwrap_or_else(|| "Ding".to_string()));
    for b in &r.koerper {
        if b.args.len() == 2 && b.args.first() == Some(&subj) {
            let Some(other) = b.args.get(1) else {
                continue;
            };
            let sortal = r.koerper.iter().find(|k| {
                k.args.len() == 1
                    && k.args.first() == Some(other)
                    && wissen.ist_nomen_praedikat(&k.praedikat)
            });
            if let Some(s) = sortal
                && let Some((k2, l2)) = wissen
                    .lexikon
                    .iter()
                    .find(|(k, l)| l.pos == Pos::Nomen && k.to_lowercase() == s.praedikat)
                {
                    let g = l2.genus.unwrap_or(crate::tfs::Genus::N);
                    text.push_str(&format!(" mit {} {}", artikel_indefinit(Kasus::Dat, g), k2));
                }
        }
    }
    if wissen
        .lexikon
        .iter()
        .any(|(k, l)| l.pos == Pos::Adjektiv && k == &r.kopf.praedikat)
    {
        text.push_str(&format!(" ist {}", r.kopf.praedikat));
    } else {
        text.push_str(&format!(" {}", r.kopf.praedikat));
    }
    text
}

// ---------------------------------------------------------------------------
// 事実・個体のドイツ語再文
// ---------------------------------------------------------------------------

fn np_text(id: &str, casus: Kasus, wissen: &Wissen) -> String {
    if let Some(ind) = wissen.individuen.get(id) {
        format!(
            "{} {}",
            artikel_definit(casus, ind.genus, Numerus::Sg),
            ind.lemma
        )
    } else {
        id.to_string()
    }
}

/// 事実を自然なドイツ語の文にする（Zeig alle Fakten。などの一覧用。既知個体は定冠詞）。
pub fn fakt_zu_satz(f: &Fakt, wissen: &Wissen) -> String {
    let Some(first) = f.args.first() else {
        return format!("{}.", f.praedikat);
    };
    let subj = np_text(first, Kasus::Nom, wissen);
    let mut s = if f.args.len() == 1 {
        if wissen.ist_nomen_praedikat(&f.praedikat) {
            let noun = wissen
                .lexikon
                .iter()
                .find(|(k, l)| l.pos == Pos::Nomen && k.to_lowercase() == f.praedikat)
                .map(|(k, _)| k.clone())
                .unwrap_or_else(|| f.praedikat.clone());
            let g = wissen
                .individuen
                .get(first)
                .map(|i| i.genus)
                .unwrap_or(crate::tfs::Genus::N);
            format!("{subj} ist {} {noun}", artikel_indefinit(Kasus::Nom, g))
        } else if wissen
            .lexikon
            .iter()
            .any(|(k, l)| l.pos == Pos::Adjektiv && k == &f.praedikat)
        {
            format!("{subj} ist {}", f.praedikat)
        } else {
            format!("{subj} {}", f.praedikat)
        }
    } else {
        let mut s = format!("{subj} {}", f.praedikat);
        if let Some(lemma) = wissen.verb_lemma(&f.praedikat)
            && let Some(lexem) = wissen.lexikon.get(&lemma) {
                let slots = lexem
                    .makro
                    .as_ref()
                    .and_then(|m| match &m.0 {
                        makro::MacroTyp::PraedikatRahmen(r) => Some(r.slots.clone()),
                        _ => None,
                    })
                    .unwrap_or_default();
                for (i, arg) in f.args.iter().enumerate().skip(1) {
                    let casus = slots
                        .get(i)
                        .map(|s| s.casus)
                        .unwrap_or(Kasus::Akk);
                    s.push(' ');
                    s.push_str(&np_text(arg, casus, wissen));
                }
            }
        s
    };
    if !f.polaritaet {
        s.push_str(" nicht");
    }
    s.push('.');
    gross_anfang(&s)
}

/// W質問への応答。完全文で応答し、複数個体は und で列挙。
pub fn wh_antwort(ziel: &Atom, pos: &[Beweis], wh: &Wh, wissen: &Wissen) -> Antwort {
    let mut loesungen: Vec<String> = Vec::new();
    for p in pos {
        if let Some(Term::Konst(c)) = p.subst.get("?wh") {
            let menschlich = wissen
                .individuen
                .get(c)
                .and_then(|i| wissen.lexikon.get(&i.lemma))
                .map(|l| l.menschlich)
                .unwrap_or(false);
            let passt = if wh.menschlich { menschlich } else { !menschlich };
            if passt && !loesungen.contains(c) {
                loesungen.push(c.clone());
            }
        }
    }
    if loesungen.is_empty() {
        return Antwort::neu(vec![if wh.menschlich {
            "Niemand.".to_string()
        } else {
            "Nichts.".to_string()
        }]);
    }
    let pred = &ziel.praedikat;
    let subj_term = ziel.args.first().cloned().unwrap_or(Term::Konst("?".into()));
    let obj_term = ziel.args.get(1).cloned();
    let satz = if wh.casus == Kasus::Nom {
        let subjs: Vec<String> = loesungen
            .iter()
            .map(|id| np_text(id, Kasus::Nom, wissen))
            .collect();
        let obj = match &obj_term {
            Some(Term::Konst(c)) => np_text(c, Kasus::Akk, wissen),
            _ => String::new(),
        };
        format!("{} {} {}.", subjs.join(" und "), pred, obj)
    } else {
        let subj = match &subj_term {
            Term::Konst(c) => np_text(c, Kasus::Nom, wissen),
            _ => String::new(),
        };
        let objs: Vec<String> = loesungen
            .iter()
            .map(|id| np_text(id, wh.casus, wissen))
            .collect();
        format!("{subj} {pred} {}.", objs.join(" und "))
    };
    Antwort::neu(vec![gross_anfang(&satz)])
}

// ---------------------------------------------------------------------------
// 命令文
// ---------------------------------------------------------------------------

pub fn befehl_antwort(b: &Befehl, wissen: &mut Wissen) -> Result<Antwort, Fehler> {
    match b {
        Befehl::Berechne(tokens) => berechne(tokens),
        Befehl::ZeigFakten => {
            if wissen.fakt.is_empty() {
                Ok(Antwort::neu(vec!["Nichts.".to_string()]))
            } else {
                Ok(Antwort::neu(
                    wissen.fakt.iter().map(|f| fakt_zu_satz(f, wissen)).collect(),
                ))
            }
        }
        Befehl::ZeigRegeln => {
            if wissen.regeln.is_empty() {
                Ok(Antwort::neu(vec!["Nichts.".to_string()]))
            } else {
                Ok(Antwort::neu(
                    wissen.regeln.iter().map(|r| r.quelle.clone()).collect(),
                ))
            }
        }
        Befehl::ZeigUeber(nps) => {
            let Some(np) = nps.first() else {
                return Err(Fehler::e310("Zeig", "alles", None));
            };
            let id = makro::referenz_id(wissen, np)?;
            let zeilen: Vec<String> = wissen
                .fakt
                .iter()
                .filter(|f| f.args.contains(&id))
                .map(|f| fakt_zu_satz(f, wissen))
                .collect();
            if zeilen.is_empty() {
                Ok(Antwort::neu(vec!["Nichts.".to_string()]))
            } else {
                Ok(Antwort::neu(zeilen))
            }
        }
        Befehl::ZeigBeweis => {
            if wissen.letzter_beweis.is_empty() {
                Ok(Antwort::neu(vec!["Nichts.".to_string()]))
            } else {
                Ok(Antwort::neu(wissen.letzter_beweis.clone()))
            }
        }
        Befehl::ZeigLesarten => match &wissen.letzte_lesarten {
            None => Ok(Antwort::neu(vec!["Nichts.".to_string()])),
            Some((s, o)) => {
                if s == o {
                    Ok(Antwort::neu(vec![format!("Standard: {s}")]))
                } else {
                    Ok(Antwort::neu(vec![format!("Standard: {s} · Offen: {o}")]))
                }
            }
        },
        Befehl::ZeigSchritt => {
            wissen.trace = !wissen.trace;
            Ok(Antwort::neu(vec!["Ok.".to_string()]))
        }
        Befehl::VergissAlles => {
            wissen.vergiss_alles();
            Ok(Antwort::neu(vec!["Ok.".to_string()]))
        }
        Befehl::Definiere(_) => Ok(Antwort::neu(vec!["Einverstanden.".to_string()])),
        Befehl::Hilfe => Ok(Antwort::neu(vec![
            "Berechne <Rechenausdruck>.".to_string(),
            "Zeig alle Fakten.".to_string(),
            "Zeig alle Regeln.".to_string(),
            "Zeig alles über <NP>.".to_string(),
            "Zeig den Beweis.".to_string(),
            "Zeig die Lesarten.".to_string(),
            "Zeig jeden Schritt.".to_string(),
            "Vergiss alles.".to_string(),
            "Definiere … als ….".to_string(),
            "Hilfe.".to_string(),
            "Ende.".to_string(),
        ])),
        Befehl::Ende => Ok(Antwort::neu(vec!["Auf Wiedersehen.".to_string()])),
    }
}

// ---------------------------------------------------------------------------
// 数詞（綴り字 0–9999 と四則演算）
// ---------------------------------------------------------------------------

const EINHEITEN: [&str; 10] = [
    "null", "eins", "zwei", "drei", "vier", "fünf", "sechs", "sieben", "acht", "neun",
];

fn einheit_fuer(u: i64) -> &'static str {
    if u == 1 {
        "ein"
    } else {
        EINHEITEN.get(u as usize).copied().unwrap_or("null")
    }
}

fn teen_wort(z: i64) -> Option<&'static str> {
    Some(match z {
        10 => "zehn",
        11 => "elf",
        12 => "zwölf",
        13 => "dreizehn",
        14 => "vierzehn",
        15 => "fünfzehn",
        16 => "sechzehn",
        17 => "siebzehn",
        18 => "achtzehn",
        19 => "neunzehn",
        _ => return None,
    })
}

fn zehner_wort(z: i64) -> Option<&'static str> {
    Some(match z {
        2 => "zwanzig",
        3 => "dreißig",
        4 => "vierzig",
        5 => "fünfzig",
        6 => "sechzig",
        7 => "siebzig",
        8 => "achtzig",
        9 => "neunzig",
        _ => return None,
    })
}

/// 0–9999 をドイツ語の綴り字にする（標準合成規則）。範囲外は None。
pub fn zahl_zu_wort(n: i64) -> Option<String> {
    if !(0..=9999).contains(&n) {
        return None;
    }
    if n == 0 {
        return Some("null".to_string());
    }
    let mut s = String::new();
    let t = n / 1000;
    if t > 0 {
        if t == 1 {
            s.push_str("tausend");
        } else {
            s.push_str(einheit_fuer(t));
            s.push_str("tausend");
        }
    }
    let h = (n / 100) % 10;
    if h > 0 {
        s.push_str(einheit_fuer(h));
        s.push_str("hundert");
    }
    let r = n % 100;
    if r > 0 {
        if r < 10 {
            s.push_str(EINHEITEN.get(r as usize).copied().unwrap_or("null"));
        } else if r < 20 {
            s.push_str(teen_wort(r)?);
        } else {
            let e = r % 10;
            if e > 0 {
                s.push_str(einheit_fuer(e));
                s.push_str("und");
                s.push_str(zehner_wort(r / 10)?);
            } else {
                s.push_str(zehner_wort(r / 10)?);
            }
        }
    }
    Some(s)
}

/// E400用の小文字数詞。
pub fn zahl_zu_wort_klein(n: i64) -> Option<String> {
    zahl_zu_wort(n)
}

fn morphem_wert(w: &str) -> Option<i64> {
    Some(match w {
        "null" => 0,
        "eins" | "ein" => 1,
        "zwei" => 2,
        "drei" => 3,
        "vier" => 4,
        "fünf" => 5,
        "sechs" => 6,
        "sieben" => 7,
        "acht" => 8,
        "neun" => 9,
        "zehn" => 10,
        "elf" => 11,
        "zwölf" => 12,
        "dreizehn" => 13,
        "vierzehn" => 14,
        "fünfzehn" => 15,
        "sechzehn" => 16,
        "siebzehn" => 17,
        "achtzehn" => 18,
        "neunzehn" => 19,
        "zwanzig" => 20,
        "dreißig" => 30,
        "vierzig" => 40,
        "fünfzig" => 50,
        "sechzig" => 60,
        "siebzig" => 70,
        "achtzig" => 80,
        "neunzig" => 90,
        _ => return None,
    })
}

fn ist_zahl_morphem(w: &str) -> bool {
    morphem_wert(w).is_some() || w == "hundert" || w == "tausend" || w == "und"
}

/// 単一の綴り字トークンを語素に分割（最長一致）。
fn split_zahlwort(w: &str) -> Option<Vec<String>> {
    let mut morpheme: Vec<&'static str> = vec![
        "neunzehn", "achtzehn", "siebzehn", "sechzehn", "fünfzehn", "vierzehn", "dreizehn",
        "neunzig", "achtzig", "siebzig", "sechzig", "fünfzig", "vierzig", "dreißig", "zwanzig",
        "hundert", "tausend", "zwölf", "sieben", "sechs", "fünf", "vier", "drei", "zwei", "eins",
        "neun", "acht", "zehn", "elf", "ein", "und", "null",
    ];
    morpheme.sort_by_key(|a| std::cmp::Reverse(a.chars().count()));
    let mut rest: Vec<char> = w.chars().collect();
    let mut out: Vec<String> = Vec::new();
    while !rest.is_empty() {
        let s: String = rest.iter().collect();
        let m = morpheme.iter().find(|m| s.starts_with(**m))?;
        out.push(m.to_string());
        let n = m.chars().count();
        rest.drain(..n);
    }
    Some(out)
}

/// 数詞（綴り字・複数語・合成語）を値にする。
pub fn worte_zu_zahl(worte: &[String]) -> Option<i64> {
    let mut morpheme: Vec<String> = Vec::new();
    for w in worte {
        if w.chars().all(|c| c.is_ascii_digit()) {
            return None; // 桁数字は別経路
        }
        morpheme.extend(split_zahlwort(w)?);
    }
    let mut total: i64 = 0;
    let mut current: i64 = 0;
    for m in &morpheme {
        match m.as_str() {
            "und" => {}
            "hundert" => {
                current = (if current == 0 { 1 } else { current }) * 100;
            }
            "tausend" => {
                current = (if current == 0 { 1 } else { current }) * 1000;
                total += current;
                current = 0;
            }
            _ => {
                current += morphem_wert(m)?;
            }
        }
    }
    Some(total + current)
}

/// `Berechne <式>.` の評価。優先度: mal/geteilt durch > plus/minus、左結合、i64 checked。
pub fn berechne(tokens: &[String]) -> Result<Antwort, Fehler> {
    let mut p = ExprParser { tokens, pos: 0 };
    let wert = p.ausdruck()?;
    if p.pos != tokens.len() {
        return Err(Fehler::e310(
            "Berechne",
            tokens.get(p.pos).map(String::as_str).unwrap_or(""),
            None,
        ));
    }
    if !(0..=9999).contains(&wert) {
        return Err(Fehler::e500_zu_gross(None));
    }
    let wort = zahl_zu_wort(wert).ok_or_else(|| Fehler::e500_zu_gross(None))?;
    Ok(Antwort::neu(vec![format!("{}.", gross_anfang(&wort))]))
}

struct ExprParser<'a> {
    tokens: &'a [String],
    pos: usize,
}

impl<'a> ExprParser<'a> {
    fn ausdruck(&mut self) -> Result<i64, Fehler> {
        let mut wert = self.term()?;
        while let Some(t) = self.tokens.get(self.pos) {
            if t == "plus" {
                self.pos += 1;
                wert = wert
                    .checked_add(self.term()?)
                    .ok_or_else(|| Fehler::e500_zu_gross(None))?;
            } else if t == "minus" {
                self.pos += 1;
                wert = wert
                    .checked_sub(self.term()?)
                    .ok_or_else(|| Fehler::e500_zu_gross(None))?;
            } else {
                break;
            }
        }
        Ok(wert)
    }

    fn term(&mut self) -> Result<i64, Fehler> {
        let mut wert = self.faktor()?;
        while let Some(t) = self.tokens.get(self.pos) {
            if t == "mal" {
                self.pos += 1;
                wert = wert
                    .checked_mul(self.faktor()?)
                    .ok_or_else(|| Fehler::e500_zu_gross(None))?;
            } else if t == "geteilt" {
                self.pos += 1;
                if self.tokens.get(self.pos).map(String::as_str) != Some("durch") {
                    return Err(Fehler::e310("geteilt", "durch", None));
                }
                self.pos += 1;
                let divisor = self.faktor()?;
                if divisor == 0 {
                    return Err(Fehler::e500_durch_null(None));
                }
                wert = wert
                    .checked_div(divisor)
                    .ok_or_else(|| Fehler::e500_zu_gross(None))?;
            } else {
                break;
            }
        }
        Ok(wert)
    }

    fn faktor(&mut self) -> Result<i64, Fehler> {
        let Some(t) = self.tokens.get(self.pos).cloned() else {
            return Err(Fehler::e310("Berechne", "", None));
        };
        if t.chars().all(|c| c.is_ascii_digit()) {
            self.pos += 1;
            return t
                .parse::<i64>()
                .map_err(|_| Fehler::e500_zu_gross(None));
        }
        if ist_zahl_morphem(&t) {
            let start = self.pos;
            while self
                .tokens
                .get(self.pos)
                .map(|x| ist_zahl_morphem(x))
                .unwrap_or(false)
            {
                self.pos += 1;
            }
            let slice = self
                .tokens
                .get(start..self.pos)
                .ok_or_else(|| Fehler::e310("Berechne", &t, None))?;
            return worte_zu_zahl(slice).ok_or_else(|| Fehler::e310("Berechne", &t, None));
        }
        Err(Fehler::e310("Berechne", &t, None))
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn number_words_0_to_9999() {
        assert_eq!(zahl_zu_wort(0).as_deref(), Some("null"));
        assert_eq!(zahl_zu_wort(1).as_deref(), Some("eins"));
        assert_eq!(zahl_zu_wort(21).as_deref(), Some("einundzwanzig"));
        assert_eq!(zahl_zu_wort(32).as_deref(), Some("zweiunddreißig"));
        assert_eq!(zahl_zu_wort(42).as_deref(), Some("zweiundvierzig"));
        assert_eq!(zahl_zu_wort(100).as_deref(), Some("einhundert"));
        assert_eq!(zahl_zu_wort(101).as_deref(), Some("einhunderteins"));
        assert_eq!(zahl_zu_wort(340).as_deref(), Some("dreihundertvierzig"));
        assert_eq!(zahl_zu_wort(1000).as_deref(), Some("tausend"));
        assert_eq!(
            zahl_zu_wort(9999).as_deref(),
            Some("neuntausendneunhundertneunundneunzig")
        );
        assert_eq!(zahl_zu_wort(10000), None);
        // 往復: 全0..9999で綴り字→値が一致
        for n in 0..=9999i64 {
            let w = zahl_zu_wort(n).unwrap();
            let back = worte_zu_zahl(std::slice::from_ref(&w)).unwrap();
            assert_eq!(back, n, "roundtrip {n} -> {w}");
        }
    }

    #[test]
    fn arithmetic_expr() {
        let toks: Vec<String> = vec!["sechs", "mal", "sieben"]
            .into_iter()
            .map(String::from)
            .collect();
        assert_eq!(berechne(&toks).unwrap().zeilen, vec!["Zweiundvierzig."]);
        let toks2: Vec<String> = vec!["zehn", "plus", "drei", "mal", "vier"]
            .into_iter()
            .map(String::from)
            .collect();
        assert_eq!(berechne(&toks2).unwrap().zeilen, vec!["Zweiundzwanzig."]);
        let toks3: Vec<String> = vec!["eins", "geteilt", "durch", "null"]
            .into_iter()
            .map(String::from)
            .collect();
        assert_eq!(
            berechne(&toks3).unwrap_err().text(),
            "Ich kann nicht durch null teilen."
        );
    }
}
