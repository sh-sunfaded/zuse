//! DRS構築・アクセスビリティ・個体管理。（継続応答解決そのものはPhase 2）

use std::collections::BTreeSet;
use std::fmt;

use crate::qlf::Qlf;
use crate::tfs::Term;

/// Discourse Representation Structure。
#[derive(Debug, Clone, PartialEq, Eq)]
pub struct Drs {
    ///議論領域（個体の集合）。
    pub domain: BTreeSet<String>,
    /// 条件（論理式の文字列表現）。
    pub conditions: Vec<String>,
}

impl Drs {
    pub fn aus_qlf(qlf: &Qlf) -> Self {
        let mut domain = BTreeSet::new();
        let mut conditions = Vec::new();
        for q in &qlf.quantoren {
            for a in &q.restrictor.args {
                if let Term::Konst(c) = a {
                    domain.insert(c.clone());
                }
            }
        }
        for a in &qlf.atom.args {
            if let Term::Konst(c) = a {
                domain.insert(c.clone());
            }
        }
        let (std, _) = qlf.lesarten();
        conditions.push(std);
        Drs { domain, conditions }
    }
}

impl fmt::Display for Drs {
    fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
        let d: Vec<&str> = self.domain.iter().map(String::as_str).collect();
        let c: Vec<&str> = self.conditions.iter().map(String::as_str).collect();
        write!(f, "D={{{}}} · Con={{{}}}", d.join(", "), c.join(" · "))
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::qlf::{Quantor, QuantorOp};
    use crate::tfs::Atom;

    #[test]
    fn drs_build() {
        let qlf = Qlf {
            quantoren: vec![Quantor {
                op: QuantorOp::NotExists,
                var: "?1".into(),
                restrictor: Atom::neu("hund", vec![Term::Var("?1".into())]),
                surface: 0,
            }],
            atom: Atom::neu(
                "jagt",
                vec![Term::Var("?1".into()), Term::Konst("m_1".into())],
            ),
            polaritaet: false,
        };
        let drs = Drs::aus_qlf(&qlf);
        assert!(drs.domain.contains("m_1"));
        assert_eq!(drs.conditions.len(), 1);
    }
}
