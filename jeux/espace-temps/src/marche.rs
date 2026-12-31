//! Où l'on peut marcher, à chaque date. Un endroit d'où l'on ne saurait pas revenir (le fleuve entre ses quais, un trou de chantier) est connu d'avance : on n'y reste jamais coincé.
use crate::faces::{Bits, Bloc, Mur, Sol};
use nexus_scene::pas::{Boite, Corps, Reglages};
use std::collections::VecDeque;

/// Tous les murs d'un lieu, rangés par carrés.
#[derive(Default)] pub struct Murs { pub l: Vec<Mur>, x: f64, z: f64, n: [usize; 2], c: Vec<Vec<u32>> }
const COTE: f64 = 4.0;
impl Murs {
    pub fn new(l: Vec<Mur>) -> Self {
        let b = |i: usize| (l.iter().map(|m| m.a[i]).fold(f32::MAX, f32::min) as f64, l.iter().map(|m| m.b[i]).fold(f32::MIN, f32::max) as f64); let ((x, x1), (z, z1)) = (b(0), b(2)); let n = [((x1 - x) / COTE) as usize + 1, ((z1 - z) / COTE) as usize + 1]; let mut c = vec![vec![]; n[0] * n[1]];
        for (i, m) in l.iter().enumerate() { let k = |v: f32, o: f64, n: usize| (((v as f64 - o) / COTE).max(0.0) as usize).min(n - 1); for q in k(m.a[2], z, n[1])..=k(m.b[2], z, n[1]) { for p in k(m.a[0], x, n[0])..=k(m.b[0], x, n[0]) { c[q * n[0] + p].push(i as u32); } } } Murs { l, x, z, n, c }
    }
    /// Ceux d'à côté, à cet instant.
    pub fn pres(&self, p: [f64; 3], quand: Bits) -> Vec<Boite> {
        let k = |v: f64, o: f64, n: usize| (((v - o) / COTE).max(0.0) as usize).min(n - 1); let mut v: Vec<u32> = vec![]; let r = 2.0;
        for q in k(p[2] - r, self.z, self.n[1])..=k(p[2] + r, self.z, self.n[1]) { for w in k(p[0] - r, self.x, self.n[0])..=k(p[0] + r, self.x, self.n[0]) { v.extend(self.c[q * self.n[0] + w].iter().filter(|i| { let m = &self.l[**i as usize]; m.quand & quand != 0 && (m.a[0] as f64) < p[0] + r && (m.b[0] as f64) > p[0] - r && (m.a[2] as f64) < p[2] + r && (m.b[2] as f64) > p[2] - r && (m.a[1] as f64) < p[1] + 5.0 && (m.b[1] as f64) > p[1] - 5.0 })); } } v.sort_unstable(); v.dedup(); v.into_iter().map(|i| boite(&self.l[i as usize], 0)).collect()
    }
    pub fn dedans(&self, p: [f64; 3], r: &Reglages, quand: Bits) -> bool { let l = r.largeur / 2.0 - 1e-6; self.pres(p, quand).iter().any(|b| p[0] - l < b.b[0] && p[0] + l > b.a[0] && p[2] - l < b.b[2] && p[2] + l > b.a[2] && p[1] + 1e-6 < b.b[1] && p[1] + r.hauteur - 1e-6 > b.a[1]) }
}
/// Le même nombre des deux côtés : celui qu'on écrit pour le joueur est celui avec lequel on compte.
pub fn boite(m: &Mur, h: u16) -> Boite { let r = |v: [f32; 3]| v.map(|x| (x as f64 * 1000.0).round() / 1000.0); Boite { a: r(m.a), b: r(m.b), h, dir: [0.0; 3] } }

/// Les sols où l'on tient debout, case par case : (hauteur, quand on y tient, quand on sait en revenir).
pub struct Sols { /** À combien d'un sol connu on est encore dessus. */ pub jeu: f64, pub n: usize, pub c: f64, pub demi: f64, pub l: Vec<Vec<(f32, Bits, Bits)>> }
const DEBOUT: f32 = 1.85; /// Ce qu'on monte d'un pas.
pub const MARCHE: f32 = 1.02; // le sol de Paris est connu au mètre
impl Sols {
    /// `bloc` : le lieu fin, son coin (en cases du sol), son bas, et l'instant de son histoire à chaque instant du lieu (None : pas encore là). `depart` : d'où l'on vient. `eau` : plus bas que ça, on ne tient pas.
    pub fn new(sol: &Sol, c: f64, instants: usize, bloc: Option<(&Bloc, [usize; 2], f32, &dyn Fn(usize) -> Option<usize>)>, bord: usize, depart: [f64; 2], eau: f32) -> Sols {
        let n = sol.d[0]; let demi = n as f64 * c / 2.0; let mut l: Vec<Vec<(f32, Bits, Bits)>> = vec![vec![]; n * n]; let mut avant: Option<(usize, Option<usize>)> = None; let mut der: Vec<(u32, f32, bool)> = vec![];
        for t in 0..instants { let q: Bits = 1 << t; let s = sol.quand.iter().position(|b| b & q != 0).unwrap(); let b = bloc.as_ref().and_then(|b| b.3(t)); let cle = (s, b);
            if avant != Some(cle) { avant = Some(cle); let h = &sol.h[s];
                // les étages de chaque case, et la place libre au-dessus
                let mut e: Vec<(u32, f32, f32)> = vec![]; let mut de = vec![0u32; n * n + 1];
                for i in 0..n * n { de[i] = e.len() as u32; let (x, z) = (i % n, i / n); if x < bord || z < bord || x >= n - bord || z >= n - bord { continue; } let g = h[i] as f32 / 10.0; let mut dessus = g; let mut p = vec![];
                    if let (Some((bl, o, bas, _)), Some(b)) = (&bloc, b) { if x >= o[0] && z >= o[1] && x < o[0] + bl.d[0] && z < o[1] + bl.d[2] { for y in 0..bl.d[1] { if bl.h[bl.m[((z - o[1]) * bl.d[1] + y) * bl.d[0] + x - o[0]] as usize][b] != 0 { let (a, w) = (bas + y as f32 * c as f32, bas + (y + 1) as f32 * c as f32); if a > dessus { p.push((dessus, a)); } dessus = dessus.max(w); } } } } p.push((dessus, 1e9)); for (a, b) in p { if b - a >= DEBOUT && a > eau { e.push((i as u32, a, b)); } } }
                de[n * n] = e.len() as u32; let passe = |a: &(u32, f32, f32), b: &(u32, f32, f32)| b.1 - a.1 <= MARCHE && { let y = a.1.max(b.1); y + DEBOUT <= a.2 && y + DEBOUT <= b.2 };
                // à rebours, depuis la porte : d'où peut-on y arriver ?
                let mut bon = vec![false; e.len()]; let mut f = VecDeque::new(); let k = |v: f64| ((v + demi) / c) as usize; let i = k(depart[1]) * n + k(depart[0]); if let Some(j) = (de[i]..de[i + 1]).last() { bon[j as usize] = true; f.push_back(j); }
                while let Some(j) = f.pop_front() { let b = e[j as usize]; let i = b.0 as usize; for v in [i - 1, i + 1, i - n, i + n] { for a in de[v]..de[v + 1] { if !bon[a as usize] && passe(&e[a as usize], &b) { bon[a as usize] = true; f.push_back(a); } } } }
                der = e.iter().zip(&bon).map(|(e, b)| (e.0, e.1, *b)).collect(); }
            for (i, y, b) in &der { let v = &mut l[*i as usize]; match v.iter_mut().find(|x| x.0 == *y) { Some(x) => { x.1 |= q; if *b { x.2 |= q; } } None => v.push((*y, q, if *b { q } else { 0 })) } } }
        Sols { jeu: 0.12, n, c, demi, l }
    }
    fn case(&self, x: f64, z: f64) -> Option<usize> { let k = |v: f64| { let i = (v + self.demi) / self.c; (i >= 0.0 && i < self.n as f64).then_some(i as usize) }; Some(k(z)? * self.n + k(x)?) }
    /// Debout ici, sait-on en revenir ? On est sur le plus haut des sols que les pieds touchent.
    pub fn sur(&self, p: [f64; 3], large: f64, quand: Bits) -> bool { let r = large / 2.0; [(0.0, 0.0), (-r, -r), (-r, r), (r, -r), (r, r)].iter().filter_map(|(x, z)| self.case(p[0] + x, p[2] + z)).any(|i| self.l[i].iter().any(|e| e.2 & quand != 0 && (e.0 as f64 - p[1]).abs() < self.jeu)) }
    /// L'endroit sûr le plus proche, au milieu d'une case.
    pub fn proche(&self, p: [f64; 3], quand: Bits, bon: &dyn Fn([f64; 3]) -> bool) -> Option<[f64; 3]> {
        let k = |v: f64| (((v + self.demi) / self.c) as i64).clamp(0, self.n as i64 - 1); let (cx, cz) = (k(p[0]), k(p[2])); let mut m: Option<(f64, [f64; 3])> = None;
        for r in 0..self.n as i64 { if m.is_some_and(|m| m.0 < ((r - 1).max(0) as f64 * self.c).powi(2)) { break; }
            for z in cz - r..=cz + r { for x in cx - r..=cx + r { if (x - cx).abs().max((z - cz).abs()) != r || x < 0 || z < 0 || x >= self.n as i64 || z >= self.n as i64 { continue; }
                for e in &self.l[z as usize * self.n + x as usize] { if e.2 & quand == 0 { continue; } let q = [(x as f64 + 0.5) * self.c - self.demi, e.0 as f64 + 0.01, (z as f64 + 0.5) * self.c - self.demi]; let d = (q[0] - p[0]).powi(2) + (q[2] - p[2]).powi(2) + (q[1] - p[1]).powi(2) * 0.5; if m.is_none_or(|m| d < m.0) && bon(q) { m = Some((d, q)); } } } } }
        m.map(|x| x.1)
    }
}
pub fn debout(p: [f64; 3]) -> Corps { Corps { p, ..Default::default() } }
