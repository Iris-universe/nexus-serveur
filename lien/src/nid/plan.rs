//! --module plan:x,y — un ÉCRAN où son réseau le déplace (BOUGE.md « Les écrans »), à l'entier près comme
//! module_plan.py et nid.js (o.axes) : par axe une place entière 0..PLAN (40 de ses plus grands pas), départ au milieu ;
//! (fait "bouge" ((x v) …)) : place += v borné à ±100, puis aux bords ; il sent (axe bougé repoussé), repoussé =
//! bougé − demandé (le bord). Un axe que son réseau ne sort pas vaut 0. Aucun autre mouvement. Banc : banc_plan.py.

use super::tic::{self, V};

pub const PLAN: i64 = 4000;

pub struct Plan {
    pub axes: Vec<String>,
    pub place: Vec<i64>,
    pub senti: Vec<(i64, i64)>,
}

impl Plan {
    pub fn new(reglage: &str) -> Option<Plan> {
        let r = if reglage.is_empty() { "x,y" } else { reglage };
        let axes: Vec<String> = r.split(',').filter(|a| a.chars().next().is_some_and(char::is_alphabetic)).take(16).map(String::from).collect();
        if axes.is_empty() {
            return None;
        }
        let n = axes.len();
        Some(Plan { axes, place: vec![PLAN / 2; n], senti: vec![(0, 0); n] })
    }

    /// Un pas : v = ((axe v) …) tel que son programme l'a dit.
    pub fn pas(&mut self, v: &V) {
        let mut veut: Vec<(&str, i64)> = vec![];
        if let V::L(l) = v {
            for q in l.iter() {
                if let V::L(q) = q {
                    if let (2, Some(a), Some(V::N(x))) = (q.len(), q.first().and_then(V::chaine), q.get(1)) {
                        let d = x.clamp(-100.0, 100.0).trunc() as i64;
                        match veut.iter_mut().find(|(b, _)| *b == a) {
                            Some(w) => w.1 = d, // comme un dict : le dernier l'emporte
                            None => veut.push((a, d)),
                        }
                    }
                }
            }
        }
        for (i, a) in self.axes.iter().enumerate() {
            let d = veut.iter().find(|(b, _)| b == a).map(|w| w.1).unwrap_or(0);
            let n = (self.place[i] + d).clamp(0, PLAN);
            let b = n - self.place[i];
            self.place[i] = n;
            self.senti[i] = (b, b - d);
        }
    }

    /// L'entrée `axes` = ((nom bougé repoussé) …).
    pub fn entree(&self) -> V {
        tic::liste(self.axes.iter().zip(&self.senti).map(|(a, (b, r))| tic::liste(vec![tic::txt(a), V::N(*b as f64), V::N(*r as f64)])).collect())
    }

    /// montre.pos = {axe: ‰}.
    pub fn pos(&self) -> serde_json::Value {
        serde_json::Value::Object(self.axes.iter().zip(&self.place).map(|(a, p)| (a.clone(), serde_json::json!(p * 1000 / PLAN))).collect())
    }
}
