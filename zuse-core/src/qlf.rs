//! 量指定子ストレートとスコープ（未解決リストの管理）。
//! 逆スコープの読みは未解決リストに記録するが選択はしない（決定論的デフォルト=表層順）。
//! 観測は `Zeig die Lesarten.`。

use std::fmt;

use crate::tfs::{Atom, Term};

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum QuantorOp {
    Exists,
    Forall,
    NotExists,
}

impl QuantorOp {
    pub fn symbol(self) -> &'static str {
        match self {
            QuantorOp::Exists => "∃",
            QuantorOp::Forall => "∀",
            QuantorOp::NotExists => "¬∃",
        }
    }
}

/// ストアに蓄えられる量指定子。
#[derive(Debug, Clone, PartialEq, Eq)]
pub struct Quantor {
    pub op: QuantorOp,
    pub var: String,
    pub restrictor: Atom,
    /// 表層での出現順（0始まり）。
    pub surface: usize,
}

/// 量指定子論理形 (QLF)。
#[derive(Debug, Clone, PartialEq, Eq)]
pub struct Qlf {
    pub quantoren: Vec<Quantor>,
    pub atom: Atom,
    pub polaritaet: bool,
}

impl Qlf {
    ///論理式を文字列で表現する。変数名は表層順に x, y, z, …。
    pub fn render(&self, reihenfolge: &[usize]) -> String {
        let namen: Vec<char> = "xyzabcdefghijklmnopqrstuvw".chars().collect();
        let mut var_name: std::collections::BTreeMap<String, char> = Default::default();
        for q in &self.quantoren {
            let n = namen.get(var_name.len()).copied().unwrap_or('x');
            var_name.insert(q.var.clone(), n);
        }
        let body = self.render_atom(&self.atom, &var_name);
        let mut körder: Vec<(QuantorOp, char, &Quantor)> = Vec::new();
        for &i in reihenfolge {
            if let Some(q) = self.quantoren.get(i) {
                körder.push((q.op, var_name.get(&q.var).copied().unwrap_or('x'), q));
            }
        }
        let mut text = body;
        for (op, name, q) in körder.iter().rev() {
            let restr = self.render_atom(&q.restrictor, &var_name);
            let inner = match op {
                QuantorOp::Exists | QuantorOp::NotExists => format!("{restr} ∧ {text}"),
                QuantorOp::Forall => format!("{restr} → {text}"),
            };
            text = format!("{}{}({})", op.symbol(), name, inner);
        }
        if !self.polaritaet {
            text = format!("¬{text}");
        }
        text
    }

    fn render_atom(&self, a: &Atom, var_name: &std::collections::BTreeMap<String, char>) -> String {
        let args: Vec<String> = a
            .args
            .iter()
            .map(|t| match t {
                Term::Konst(c) => c.clone(),
                Term::Var(v) => var_name
                    .get(v)
                    .map(|c| c.to_string())
                    .unwrap_or_else(|| v.clone()),
            })
            .collect();
        format!("{}({})", a.praedikat, args.join(","))
    }

    /// 標準読み（表層順）と逆スコープ読み（オープン）を返す。
    pub fn lesarten(&self) -> (String, String) {
        let n = self.quantoren.len();
        let standard_idx: Vec<usize> = (0..n).collect();
        let standard = self.render(&standard_idx);
        let mut offen_idx: Vec<usize> = (0..n).rev().collect();
        if n > 1 {
            offen_idx = (0..n).rev().collect();
        }
        let offen = self.render(&offen_idx);
        (standard, offen)
    }
}

impl fmt::Display for Qlf {
    fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
        let (s, o) = self.lesarten();
        write!(f, "Standard: {s} · Offen: {o}")
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn scope_readings() {
        let qlf = Qlf {
            quantoren: vec![
                Quantor {
                    op: QuantorOp::Exists,
                    var: "?1".into(),
                    restrictor: Atom::neu("hund", vec![Term::Var("?1".into())]),
                    surface: 0,
                },
                Quantor {
                    op: QuantorOp::Forall,
                    var: "?2".into(),
                    restrictor: Atom::neu("katze", vec![Term::Var("?2".into())]),
                    surface: 1,
                },
            ],
            atom: Atom::neu(
                "jagt",
                vec![Term::Var("?1".into()), Term::Var("?2".into())],
            ),
            polaritaet: true,
        };
        let (s, o) = qlf.lesarten();
        assert_eq!(s, "∃x(hund(x) ∧ ∀y(katze(y) → jagt(x,y)))");
        assert_eq!(o, "∀y(katze(y) → ∃x(hund(x) ∧ jagt(x,y)))");
    }
}
