//! 決定論性テスト（§11 追加要件）: 同一セッションを2回 `interpretiere` で実行し、
//! 応答列が同一であることを検証する。

use std::path::PathBuf;

use zuse_core::{interpretiere, Antwort, Wissen};

fn sessions_dir() -> PathBuf {
    PathBuf::from(env!("CARGO_MANIFEST_DIR")).join("../tests/sessions")
}

fn session_laufen(session: &str) -> Vec<Antwort> {
    let inhalt = std::fs::read_to_string(sessions_dir().join(format!("{session}.zuse")))
        .expect("session 読み込み失敗");
    let mut wissen = Wissen::neu();
    let mut antworten = Vec::new();
    for zeile in inhalt.lines() {
        let z = zeile.trim_end();
        if z.is_empty() {
            continue;
        }
        let eingabe = z.strip_prefix("> ").unwrap_or(z);
        match interpretiere(eingabe, &mut wissen) {
            Ok(a) => antworten.push(a),
            Err(f) => antworten.push(Antwort::neu(vec![f.text().to_string()])),
        }
    }
    antworten
}

#[test]
fn session_twice_identical() {
    for session in ["phase0", "phase1"] {
        let a = session_laufen(session);
        let b = session_laufen(session);
        assert_eq!(a, b, "{session}: 2回の実行で応答列が異なる");
    }
}

#[test]
fn phase0_erwartetと応答が一致() {
    let erwartet = std::fs::read_to_string(sessions_dir().join("phase0.erwartet"))
        .expect("erwartet 読み込み失敗");
    let mut zeilen: Vec<String> = Vec::new();
    for a in session_laufen("phase0") {
        zeilen.extend(a.zeilen);
    }
    let mut stdout = String::new();
    for z in zeilen {
        stdout.push_str(&z);
        stdout.push('\n');
    }
    assert_eq!(stdout, erwartet);
}

#[test]
fn phase1_erwartetと応答が一致() {
    let erwartet = std::fs::read_to_string(sessions_dir().join("phase1.erwartet"))
        .expect("erwartet 読み込み失敗");
    let mut zeilen: Vec<String> = Vec::new();
    for a in session_laufen("phase1") {
        zeilen.extend(a.zeilen);
    }
    let mut stdout = String::new();
    for z in zeilen {
        stdout.push_str(&z);
        stdout.push('\n');
    }
    assert_eq!(stdout, erwartet);
}
