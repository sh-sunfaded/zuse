//! 受け入れセッション（§11）: `zuse --datei <session>` の stdout が
//! `.erwartet` とバイト一致すること、3回実行でバイト同一であることを検証する。

use std::path::PathBuf;
use std::process::Command;

fn sessions_dir() -> PathBuf {
    PathBuf::from(env!("CARGO_MANIFEST_DIR")).join("../tests/sessions")
}

fn fuehre_aus(session: &str) -> Vec<u8> {
    let zuse = env!("CARGO_BIN_EXE_zuse");
    let datei = sessions_dir().join(format!("{session}.zuse"));
    let out = Command::new(zuse)
        .arg("--datei")
        .arg(&datei)
        .output()
        .expect("zuse の起動に失敗");
    assert!(out.status.success(), "zuse が失敗終了: {:?}", out.status);
    out.stdout
}

fn pruefe_session(session: &str) {
    let erwartet = std::fs::read(sessions_dir().join(format!("{session}.erwartet")))
        .expect("erwartet 読み込み失敗");
    let stdout = fuehre_aus(session);
    assert_eq!(
        stdout,
        erwartet,
        "セッション {session} の出力が期待出力とバイト一致しない"
    );
}

#[test]
fn phase0_bytes_exact() {
    pruefe_session("phase0");
}

#[test]
fn phase1_bytes_exact() {
    pruefe_session("phase1");
}

#[test]
fn determinismus_3回実行でバイト同一() {
    for session in ["phase0", "phase1"] {
        let a = fuehre_aus(session);
        let b = fuehre_aus(session);
        let c = fuehre_aus(session);
        assert_eq!(a, b, "{session}: 1回目と2回目が不一致");
        assert_eq!(b, c, "{session}: 2回目と3回目が不一致");
    }
}
