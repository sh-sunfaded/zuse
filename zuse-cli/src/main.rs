//! zuse: REPL/バッチの入出力ループのみ。解析状態は持たない。
//! I/Oエラーもここで処理し、core は一切 panic しない。

use std::io::{BufRead, Write};
use std::path::PathBuf;
use std::process::ExitCode;

use clap::Parser;
use zuse_core::{interpretiere, Wissen};

#[derive(Parser, Debug)]
#[command(name = "zuse", version, about = "Zuse: ドイツ語1行対話処理系")]
struct Args {
    /// 7段トレースを stderr に表示
    #[arg(long)]
    trace: bool,
    /// NONE応答を「Ich weiß es nicht。」に切り替え（デフォルト閉世界=Nein。）
    #[arg(long)]
    offen: bool,
    /// バッチ実行。出力は応答のみ（各入力行に対する応答行。叙述文・規則文は無出力）
    #[arg(long, value_name = "skript.zuse")]
    datei: Option<PathBuf>,
}

fn main() -> ExitCode {
    let args = Args::parse();
    let mut wissen = Wissen::neu();
    wissen.trace = args.trace;
    wissen.offen = args.offen;
    let mut out = std::io::stdout().lock();
    let code = match &args.datei {
        Some(pfad) => batch(pfad, &mut wissen, &mut out),
        None => repl(&mut wissen, &mut out),
    };
    match code {
        Ok(()) => ExitCode::SUCCESS,
        Err(msg) => {
            eprintln!("{msg}");
            ExitCode::from(2)
        }
    }
}

/// 応答・エラー・トレースを出す共通処理。Ende。 で終了したら true。
fn verarbeite_zeile(
    zeile: &str,
    wissen: &mut Wissen,
    out: &mut impl Write,
) -> Result<bool, String> {
    let ende = zeile.trim().eq_ignore_ascii_case("Ende.");
    match interpretiere(zeile, wissen) {
        Ok(antwort) => {
            for z in &antwort.zeilen {
                writeln!(out, "{z}").map_err(|e| e.to_string())?;
            }
        }
        Err(f) => {
            writeln!(out, "{}", f.text()).map_err(|e| e.to_string())?;
        }
    }
    if wissen.trace {
        let spur = std::mem::take(&mut wissen.spur);
        for s in &spur {
            eprintln!("{s}");
        }
    }
    Ok(ende)
}

fn batch(pfad: &PathBuf, wissen: &mut Wissen, out: &mut impl Write) -> Result<(), String> {
    let inhalt = std::fs::read_to_string(pfad)
        .map_err(|e| format!("{} を読めません: {e}", pfad.display()))?;
    for zeile in inhalt.lines() {
        let z = zeile.trim_end();
        if z.is_empty() {
            continue;
        }
        let eingabe = z.strip_prefix("> ").unwrap_or(z);
        if verarbeite_zeile(eingabe, wissen, out)? {
            break;
        }
    }
    Ok(())
}

fn repl(wissen: &mut Wissen, out: &mut impl Write) -> Result<(), String> {
    let stdin = std::io::stdin();
    for zeile in stdin.lock().lines() {
        let zeile = zeile.map_err(|e| e.to_string())?;
        if zeile.trim().is_empty() {
            continue;
        }
        if verarbeite_zeile(&zeile, wissen, out)? {
            break;
        }
        out.flush().map_err(|e| e.to_string())?;
    }
    Ok(())
}
