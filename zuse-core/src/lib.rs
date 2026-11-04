//! Zuse コア: 正しいドイツ語1行を解釈・実行する対話型処理系。
//!
//! パイプライン: Tokenizer → Morphologie → Satztyp → Parser (TFS単一化)
//! → Makro (束縛・展開) → QLF (ストア/スコープ) → DRS → Inferenz (SLD/NAF) → Antwort
//!
//! 唯一の公開入口は [`interpretiere`]。

#![cfg_attr(
    not(test),
    deny(
        clippy::unwrap_used,
        clippy::expect_used,
        clippy::indexing_slicing
    )
)]

pub mod antwort;
pub mod drs;
pub mod fehler;
pub mod inferenz;
pub mod makro;
pub mod morphologie;
pub mod parser;
pub mod qlf;
pub mod satztyp;
pub mod semantik;
pub mod tfs;
pub mod tokenizer;
pub mod wissen;

pub use antwort::Antwort;
pub use fehler::Fehler;
pub use wissen::Wissen;

use tfs::Spur;

/// 唯一の入口。REPLも --datei もこの関数だけを呼ぶ。
pub fn interpretiere(zeile: &str, wissen: &mut Wissen) -> Result<Antwort, Fehler> {
    let mut spur: Vec<Spur> = Vec::new();
    let tokens = tokenizer::tokenisiere(zeile);
    if tokens.iter().all(|t| t.interp) {
        return Ok(Antwort::leer());
    }
    // Definiere は未知語を含むので形態素解析（E100）より先に処理する
    if let Some(first) = tokens.iter().find(|t| !t.interp)
        && first.text.eq_ignore_ascii_case("definiere") {
            let r = parser::parse_definiere(&tokens, wissen);
            wissen.spur.extend(spur);
            return r;
        }
    let ergebnis = pipeline(zeile, &tokens, wissen, &mut spur);
    wissen.spur.extend(spur);
    ergebnis
}

fn pipeline(
    zeile: &str,
    tokens: &[tokenizer::Token],
    wissen: &mut Wissen,
    spur: &mut Vec<Spur>,
) -> Result<Antwort, Fehler> {
    let lesarten = morphologie::analysiere(tokens, &wissen.lexikon)?;
    let morph_text: Vec<String> = lesarten
        .iter()
        .zip(tokens.iter())
        .filter(|(_, t)| !t.interp)
        .map(|(ls, t)| {
            let l = ls
                .first()
                .map(|l| l.lemma.clone())
                .unwrap_or_else(|| "?".to_string());
            format!("{}→{}", t.text, l)
        })
        .collect();
    spur.push(Spur {
        stufe: "Morphologie",
        text: morph_text.join(" · "),
    });
    let typ = satztyp::bestimme(tokens, &lesarten)?;
    spur.push(Spur {
        stufe: "Struktur",
        text: format!("{:?}", typ),
    });
    let satz = parser::parse(tokens, &lesarten, &typ)?;
    spur.push(Spur {
        stufe: "Makros",
        text: parser::struktur_text(&satz),
    });
    let aktion = semantik::verarbeite(&satz, zeile, wissen)?;
    match aktion {
        semantik::Aktion::Registriert => Ok(Antwort::leer()),
        semantik::Aktion::Befehl(b) => antwort::befehl_antwort(&b, wissen),
        semantik::Aktion::Frage { qlf, wh, lokal } => {
            spur.push(Spur {
                stufe: "Rollen",
                text: format!("Unifikation: {}", qlf.atom),
            });
            let drs = drs::Drs::aus_qlf(&qlf);
            spur.push(Spur {
                stufe: "Skopus",
                text: qlf.to_string(),
            });
            spur.push(Spur {
                stufe: "DRS",
                text: drs.to_string(),
            });
            let antwort = inferenz::frage_beantworten(&qlf, wh.as_ref(), wissen, &lokal)?;
            spur.push(Spur {
                stufe: "Inferenz",
                text: antwort.zeilen.first().cloned().unwrap_or_default(),
            });
            Ok(antwort)
        }
    }
}
