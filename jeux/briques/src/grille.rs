//! Les briques, copiées de l'enfant qui tient les lois, et ce que chacun en voit. Six fois le même univers, tourné : une par sens du haut (docs/BRIQUES.md).
use flate2::{write::ZlibEncoder, Compression};
use nexus_scene::pas::Boite;
use std::{collections::{HashMap, HashSet}, io::Write};

pub type P = [i32; 3]; pub type F = [f64; 3];
pub const COEUR: u8 = 31; pub const ECART: i32 = 512; /** Un univers tient là-dedans, dans chaque sens. */ pub const BORD: i32 = 160;
pub const AXES: [P; 6] = [[1, 0, 0], [-1, 0, 0], [0, 1, 0], [0, -1, 0], [0, 0, 1], [0, 0, -1]];
/// Les couleurs du jeu, dans son ordre ; 14 : un cœur.
pub const COULEURS: [u32; 15] = [0x4b9f4a, 0x237841, 0x9b6a3f, 0xd9bb7b, 0xf4f4f4, 0x9fc3e9, 0x0a63b8, 0xc91a09, 0xf58a1f, 0xf2cd37, 0x6c6e68, 0x1b1b22, 0xe4adc8, 0x36c5d6, 0xffc850];
pub fn couleur(c: u8) -> usize { if c == COEUR { 14 } else { (c as usize).min(13) } }
pub fn axe(d: F) -> usize { let m = d.map(f64::abs); let i = if m[0] >= m[1] && m[0] >= m[2] { 0 } else if m[1] >= m[2] { 1 } else { 2 }; i * 2 + (d[i] < 0.0) as usize }
fn croix(a: F, b: F) -> F { [a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]] }
pub fn point(a: F, b: F) -> f64 { a[0] * b[0] + a[1] * b[1] + a[2] * b[2] }
pub fn reel(a: P) -> F { a.map(|x| x as f64) }

/// Les axes de chaque copie, vus de l'univers : droite, haut, devant (main droite).
fn base(k: usize) -> [F; 3] { let u = reel(AXES[k]); let z = if k / 2 == 2 { reel(AXES[0]) } else { reel(AXES[4]) }; [croix(u, z), u, z] }
pub fn tourner(k: usize, v: F) -> F { base(k).map(|a| point(a, v)) }
pub fn retourner(k: usize, v: F) -> F { let b = base(k); std::array::from_fn(|i| b[0][i] * v[0] + b[1][i] * v[1] + b[2][i] * v[2]) }
fn coin(k: usize) -> F { [(k as i32 * ECART) as f64 + 0.5, 0.5, 0.5] }
/// De l'univers à la copie `k`, et retour. Le milieu d'une brique y est au milieu d'une case d'un mètre.
pub fn vers(k: usize, p: F) -> F { let (q, c) = (tourner(k, p), coin(k)); std::array::from_fn(|i| q[i] + c[i]) }
pub fn depuis(k: usize, p: F) -> F { let c = coin(k); retourner(k, std::array::from_fn(|i| p[i] - c[i])) }
#[cfg(test)] pub fn copie(p: F) -> usize { ((p[0] / ECART as f64).round() as i32).clamp(0, 5) as usize }
fn case(k: usize, p: P) -> P { vers(k, reel(p)).map(|x| x.floor() as i32) }
fn origine(k: usize, c: P) -> P { depuis(k, c.map(|x| x as f64 + 0.5)).map(|x| x.round() as i32) }
/// Le quaternion qui couche un corps de la copie `de` comme on le voit dans la copie `la`, puis son lacet.
pub fn couche(de: usize, la: usize, lacet: f64) -> [f32; 4] {
    let m: [F; 3] = [[1.0, 0.0, 0.0], [0.0, 1.0, 0.0], [0.0, 0.0, 1.0]].map(|e| { let (s, c) = (-lacet).sin_cos(); let t = [e[0] * c + e[2] * s, e[1], -e[0] * s + e[2] * c]; tourner(la, retourner(de, t)) });
    let t = m[0][0] + m[1][1] + m[2][2]; let q = if t > 1e-6 { let s = (t + 1.0).sqrt() * 2.0; [(m[1][2] - m[2][1]) / s, (m[2][0] - m[0][2]) / s, (m[0][1] - m[1][0]) / s, s / 4.0] } else { let i = (0..3).fold(0, |a, b| if m[b][b] > m[a][a] { b } else { a }); let (j, k) = ((i + 1) % 3, (i + 2) % 3); let s = (1.0 + m[i][i] - m[j][j] - m[k][k]).max(1e-12).sqrt() * 2.0; let mut q = [0.0; 4]; q[i] = s / 4.0; q[j] = (m[i][j] + m[j][i]) / s; q[k] = (m[i][k] + m[k][i]) / s; q[3] = (m[j][k] - m[k][j]) / s; q }; q.map(|x| x as f32)
}

pub struct Morceau { pub version: u32, pub octets: Vec<u8>, pub murs: Vec<Boite> }
#[derive(Default)] pub struct Grille { pub m: HashMap<P, u8>, pub coeurs: Vec<P>, pub morceaux: HashMap<P, Morceau>, sales: HashSet<P>, pub version: u32 }
impl Grille {
    /// `b` : couleur et sens du tenon, comme univers.js ; -1 : plus rien.
    pub fn mettre(&mut self, p: P, b: i64) {
        if p.iter().any(|x| x.abs() >= BORD) { return; } let avant = if b < 0 { self.m.remove(&p) } else { self.m.insert(p, b as u8) }; if avant.is_some_and(|a| a & 31 == COEUR) { self.coeurs.retain(|c| *c != p); } if b >= 0 && b as u8 & 31 == COEUR { self.coeurs.push(p); }
        for k in 0..6 { let c = case(k, p); for d in [[0, 0, 0], [1, 0, 0], [-1, 0, 0], [0, 1, 0], [0, -1, 0], [0, 0, 1], [0, 0, -1]] { let q: P = std::array::from_fn(|i| (c[i] + d[i]).div_euclid(16)); self.sales.insert(q); } }
    }
    /// Refait ce qui a changé, au plus `n` morceaux à la fois.
    pub fn refaire(&mut self, n: usize) { let l: Vec<P> = self.sales.iter().take(n).copied().collect(); for c in l { self.sales.remove(&c); let k = ((c[0] * 16 + 8) as f64 / ECART as f64).round() as i32; let (o, m) = if (0..6).contains(&k) { self.mailler(k as usize, c) } else { Default::default() }; if o.is_empty() && !self.morceaux.contains_key(&c) { continue; } self.version += 1; self.morceaux.insert(c, Morceau { version: self.version, octets: o, murs: m }); } }
    pub fn a_jour(&self) -> bool { self.sales.is_empty() }
    fn mailler(&self, k: usize, c: P) -> (Vec<u8>, Vec<Boite>) {
        let o = c.map(|x| x * 16); let lire = |p: P| self.m.get(&origine(k, std::array::from_fn(|i| o[i] + p[i]))).copied(); let mut t = [None; 18 * 18 * 18]; let rang = |p: P| ((p[0] + 1) * 324 + (p[1] + 1) * 18 + p[2] + 1) as usize; let mut rien = true;
        for x in -1..17 { for y in -1..17 { for z in -1..17 { let b = lire([x, y, z]); if b.is_some() { rien = false; } t[rang([x, y, z])] = b; } } } if rien { return Default::default(); }
        // les noms : flancs et dessus de chaque couleur, puis le cœur qui brille
        let mut g = vec![]; for x in o { g.extend(x.to_le_bytes()); } g.extend(30u16.to_le_bytes()); for m in 0..2u8 { for (i, c) in COULEURS.iter().enumerate() { g.extend([if i == 14 { 2 } else { m }, (c >> 16) as u8, (c >> 8) as u8, *c as u8]); let n = "briques/brique"; g.push(n.len() as u8); g.extend(n.as_bytes()); } }
        let mut f: Vec<u8> = vec![]; let mut n = 0u32; let mut face = |nom: usize, sens: usize, q: [f64; 5]| { f.extend((nom as u16).to_le_bytes()); f.extend([sens as u8, 255, 255]); for x in q { f.extend(((x * 256.0).round() as u16).to_le_bytes()); } n += 1; };
        for s in 0..6 { let (a, plus) = (s / 2, s % 2 == 1); let (u, v) = ((a + 1) % 3, (a + 2) % 3); let e: P = std::array::from_fn(|i| if i == a { if plus { 1 } else { -1 } } else { 0 });
            for d in 0..16 { let mut g = [0usize; 256]; for y in 0..16 { for x in 0..16 { let mut p = [0; 3]; p[a] = d; p[u] = x; p[v] = y; let Some(b) = t[rang(p)] else { continue }; if t[rang(std::array::from_fn(|i| p[i] + e[i]))].is_some() { continue; } let h = tourner(k, reel(AXES[(b >> 5) as usize % 6])); g[(y * 16 + x) as usize] = 1 + couleur(b & 31) + if h[a].abs() > 0.5 { 15 } else { 0 }; } }
                for y in 0..16 { for x in 0..16 { let c = g[y * 16 + x]; if c == 0 { continue; } let (mut l, mut h) = (1, 1); while x + l < 16 && g[y * 16 + x + l] == c { l += 1; } while y + h < 16 && g[(y + h) * 16 + x..(y + h) * 16 + x + l].iter().all(|q| *q == c) { h += 1; } for i in 0..h { g[(y + i) * 16 + x..(y + i) * 16 + x + l].fill(0); } face(c - 1, s, [(d + plus as i32) as f64, x as f64, y as f64, (x + l) as f64, (y + h) as f64]); } } } }
        // un tenon dans chaque case vide que touche le haut d'une brique ; il se dessine, on ne s'y cogne pas
        for x in 0..16 { for y in 0..16 { for z in 0..16 { let p = [x, y, z]; if t[rang(p)].is_some() { continue; } for e in 0..6 { let e = AXES[e]; let Some(b) = t[rang(std::array::from_fn(|i| p[i] - e[i]))] else { continue }; let h = tourner(k, reel(AXES[(b >> 5) as usize % 6])).map(|x| x.round() as i32); if h != e { continue; } let ax = (0..3).find(|i| e[*i] != 0).unwrap(); let c = couleur(b & 31);
            let (mut bas, mut haut) = (p.map(|x| x as f64 + 0.25), p.map(|x| x as f64 + 0.75)); if e[ax] > 0 { bas[ax] = p[ax] as f64; haut[ax] = bas[ax] + 0.1875; } else { haut[ax] = p[ax] as f64 + 1.0; bas[ax] = haut[ax] - 0.1875; }
            for s in 0..6 { let (a, plus) = (s / 2, s % 2 == 1); if a == ax && plus != (e[ax] > 0) { continue; } let (u, v) = ((a + 1) % 3, (a + 2) % 3); face(c, s, [if plus { haut[a] } else { bas[a] }, bas[u], bas[v], haut[u], haut[v]]); } } } } }
        if n == 0 { return Default::default(); }
        g.extend(n.to_le_bytes()); g.extend(f);
        let mut plein = [false; 4096]; for x in 0..16 { for y in 0..16 { for z in 0..16 { plein[(y << 8 | z << 4 | x) as usize] = t[rang([x, y, z])].is_some(); } } } let mut murs = vec![]; let ligne = |p: &[bool], x: usize, y: usize, z: usize, l: usize| p[y << 8 | z << 4 | x..(y << 8 | z << 4 | x) + l].iter().all(|b| *b);
        for y in 0..16 { for z in 0..16 { for x in 0..16 { if !plein[y << 8 | z << 4 | x] { continue; } let (mut l, mut w, mut h) = (1, 1, 1); while x + l < 16 && plein[y << 8 | z << 4 | x + l] { l += 1; } while z + w < 16 && ligne(&plein, x, y, z + w, l) { w += 1; } while y + h < 16 && (0..w).all(|k| ligne(&plein, x, y + h, z + k, l)) { h += 1; } for b in 0..h { for k in 0..w { let i = (y + b) << 8 | (z + k) << 4 | x; plein[i..i + l].fill(false); } } murs.push([x, y, z, x + l, y + h, z + w]); } } }
        g.extend((murs.len() as u16).to_le_bytes()); let b = murs.iter().map(|m| { for x in m { g.extend((*x as u16 * 256).to_le_bytes()); } let r = |i: usize| (m[i] as i32 + o[i % 3]) as f64; Boite { a: [r(0), r(1), r(2)], b: [r(3), r(4), r(5)], h: 0, dir: [0.0; 3] } }).collect();
        let mut z = ZlibEncoder::new(vec![], Compression::new(4)); let _ = z.write_all(&g); (z.finish().unwrap_or_default(), b)
    }
    /// Un corps debout (`up`), ses pieds en `p`, est-il dans une brique ? Dans l'univers.
    pub fn touche(&self, pieds: F, up: usize, large: f64, haut: f64) -> bool { let u = reel(AXES[up]); let c: F = std::array::from_fn(|i| pieds[i] + u[i] * haut / 2.0); let d: F = std::array::from_fn(|i| if i == up / 2 { haut / 2.0 } else { large / 2.0 }); let (a, b): (P, P) = (std::array::from_fn(|i| (c[i] - d[i] + 1e-6).round() as i32), std::array::from_fn(|i| (c[i] + d[i] - 1e-6).round() as i32)); (a[0]..=b[0]).any(|x| (a[1]..=b[1]).any(|y| (a[2]..=b[2]).any(|z| self.m.contains_key(&[x, y, z])))) }
    pub fn coeur(&self, p: F) -> Option<P> { let d = |c: &P| (0..3).map(|i| (p[i] - c[i] as f64).abs()).fold(0.0, f64::max); self.coeurs.iter().min_by(|a, b| d(a).total_cmp(&d(b))).copied() }
    /// La première brique sur un rayon : (elle, la case d'avant).
    pub fn viser(&self, o: F, d: F, max: f64) -> Option<(P, P)> { let mut c = o.map(|x| x.round() as i32); let mut avant = c; let mut l = 0.0; while l <= max { if self.m.contains_key(&c) { return Some((c, avant)); } avant = c; let t: F = std::array::from_fn(|i| if d[i].abs() < 1e-9 { f64::MAX } else { (c[i] as f64 + 0.5 * d[i].signum() - o[i]) / d[i] }); let i = (0..3).fold(0, |a, b| if t[b] < t[a] { b } else { a }); l = t[i]; c[i] += d[i].signum() as i32; } None }
}

#[cfg(test)] mod essais {
    use super::*;
    #[test] fn six_sens() { for k in 0..6 { assert_eq!(tourner(k, reel(AXES[k])), [0.0, 1.0, 0.0]); let b = base(k); assert_eq!(croix(b[0], b[1]), b[2]); let p = [3, -7, 12]; assert_eq!(origine(k, case(k, p)), p); assert_eq!(copie(vers(k, [90.0, -90.0, 90.0])), k); let q = depuis(k, vers(k, [1.5, 2.25, -3.0])); assert!((q[0] - 1.5).abs() + (q[1] - 2.25).abs() + (q[2] + 3.0).abs() < 1e-9); } }
    /// Le quaternion fait la même chose que la matrice.
    #[test] fn couches() { for a in 0..6 { for b in 0..6 { for l in [0.0, 0.7, 2.4, -1.9] { let q = couche(a, b, l).map(|x| x as f64); assert!((q.iter().map(|x| x * x).sum::<f64>() - 1.0).abs() < 1e-5, "{a} {b} {q:?}"); let v = [0.2, 0.9, -0.4]; let u = [q[0], q[1], q[2]]; let t = croix(u, v).map(|x| 2.0 * x); let w = croix(u, t); let r: F = std::array::from_fn(|i| v[i] + q[3] * t[i] + w[i]); let (s, c) = (-l as f64).sin_cos(); let m = tourner(b, retourner(a, [v[0] * c + v[2] * s, v[1], -v[0] * s + v[2] * c])); for i in 0..3 { assert!((r[i] - m[i]).abs() < 1e-5, "{a} {b} {l} {r:?} {m:?}"); } } } } }
    #[test] fn une_brique() { let mut g = Grille::default(); g.mettre([3, 4, 5], 7 | 2 << 5); while !g.a_jour() { g.refaire(100); } let l: Vec<_> = g.morceaux.values().filter(|m| !m.octets.is_empty()).collect(); assert_eq!(l.len(), 6); for m in l { let (_, m) = nexus_scene::morceaux::lire(&[&[1, 0, 0, 0], &m.octets[..]].concat(), 3).unwrap(); let m = m.unwrap(); assert_eq!((m.boites.len(), m.niveau.sommets.len()), (1, 11 * 4)); } g.mettre([3, 4, 5], -1); while !g.a_jour() { g.refaire(100); } assert!(g.morceaux.values().all(|m| m.octets.is_empty())); }
}
