//! Des cases aux surfaces. Chaque face, chaque mur sait à quels instants il est là (un bit par instant) : toutes les dates d'un lieu tiennent dans une seule forme.
use std::collections::HashMap;

pub type Bits = u128;
/// Un rectangle plat : son axe (0 x, 1 y, 2 z), son sens, où il est, ses deux autres étendues (dans l'ordre des axes), sa couleur, quand il est là.
#[derive(Clone, Copy, Debug)] pub struct Face { pub axe: u8, pub plus: bool, pub ou: f32, pub a: [f32; 2], pub b: [f32; 2], pub c: [u8; 3], pub quand: Bits }
/// Une boîte où l'on ne passe pas, et quand.
#[derive(Clone, Copy, Debug)] pub struct Mur { pub a: [f32; 3], pub b: [f32; 3], pub quand: Bits }

/// Réunit en rectangles les cases voisines d'une grille qui ont la même clé. `f(x, y, x2, y2, clé)`.
pub fn reunir<K: PartialEq + Copy>(l: usize, h: usize, g: &mut [Option<K>], mut f: impl FnMut(usize, usize, usize, usize, K)) {
    for y in 0..h { let mut x = 0; while x < l { let Some(k) = g[y * l + x] else { x += 1; continue }; let mut x2 = x + 1; while x2 < l && g[y * l + x2] == Some(k) { x2 += 1; } let mut y2 = y + 1; while y2 < h && (x..x2).all(|i| g[y2 * l + i] == Some(k)) { y2 += 1; } for j in y..y2 { g[j * l + x..j * l + x2].fill(None); } f(x, y, x2, y2, k); x = x2; } }
}

/// Un bloc de cases avec toute son histoire. `m` : pour chaque case, le rang de son histoire ; `h` : chaque histoire, instant par instant.
pub struct Bloc { pub d: [usize; 3], pub t: usize, pub m: Vec<u32>, pub h: Vec<Vec<u8>> }
impl Bloc {
    /// `boites` : (de, à, matière) en x, y, z, instant.
    pub fn new(d: [usize; 3], t: usize, boites: impl Iterator<Item = ([usize; 4], [usize; 4], u8)>) -> Bloc {
        let n = d[0] * d[1] * d[2]; let mut par: Vec<u8> = vec![0; n * t];
        for (p, q, m) in boites { for z in p[2]..q[2].min(d[2]) { for y in p[1]..q[1].min(d[1]) { for x in p[0]..q[0].min(d[0]) { let i = ((z * d[1] + y) * d[0] + x) * t; par[i + p[3]..i + q[3].min(t)].fill(m); } } } }
        let mut rang: HashMap<&[u8], u32> = HashMap::new(); let mut m = Vec::with_capacity(n); for c in par.chunks_exact(t) { let k = rang.len() as u32; m.push(*rang.entry(c).or_insert(k)); }
        let mut h = vec![vec![]; rang.len()]; for (c, i) in rang { h[i as usize] = c.to_vec(); } Bloc { d, t, m, h }
    }
    fn i(&self, p: [usize; 3]) -> usize { (p[2] * self.d[1] + p[1]) * self.d[0] + p[0] }
    /// Les faces visibles. `decale` : à quel instant du lieu correspond son instant 0 ; `bas` : ce qu'il montre avant (jusqu'à `depuis`).
    pub fn faces(&self, c: f32, o: [f32; 3], couleurs: &[[u8; 3]], instants: &dyn Fn(usize) -> Bits, sortie: &mut Vec<Face>) {
        let quand: Vec<Bits> = (0..self.t).map(instants).collect();
        // pour chaque histoire : quelles matières, et quand ; et quand elle est pleine
        let par: Vec<Vec<(u8, Bits)>> = self.h.iter().map(|h| { let mut v: Vec<(u8, Bits)> = vec![]; for (i, m) in h.iter().enumerate() { if *m != 0 { match v.iter_mut().find(|x| x.0 == *m) { Some(x) => x.1 |= quand[i], None => v.push((*m, quand[i])) } } } v }).collect();
        let plein: Vec<Bits> = par.iter().map(|v| v.iter().fold(0, |a, x| a | x.1)).collect();
        for axe in 0..3 { let (u, w) = ((axe + 1) % 3, (axe + 2) % 3); let (u, w) = (u.min(w), u.max(w)); let (lu, lw) = (self.d[u], self.d[w]);
            for plus in [false, true] { for k in 0..self.d[axe] {
                // une case peut montrer plusieurs couleurs selon l'instant : une couche par couleur
                let mut couches: Vec<Vec<Option<(u8, Bits)>>> = vec![];
                for j in 0..lw { for i in 0..lu { let mut p = [0; 3]; p[axe] = k; p[u] = i; p[w] = j; let a = self.m[self.i(p)] as usize; if plein[a] == 0 { continue; }
                    let v = if plus { k + 1 < self.d[axe] } else { k > 0 }; let cache = if v { let mut q = p; if plus { q[axe] += 1 } else { q[axe] -= 1 } plein[self.m[self.i(q)] as usize] } else { 0 };
                    let mut n = 0; for (m, b) in &par[a] { let b = b & !cache; if b == 0 { continue; } if couches.len() <= n { couches.push(vec![None; lu * lw]); } couches[n][j * lu + i] = Some((*m, b)); n += 1; } } }
                let ou = o[axe] + (k + plus as usize) as f32 * c; for g in &mut couches { reunir(lu, lw, g, |x, y, x2, y2, (m, b)| sortie.push(Face { axe: axe as u8, plus, ou, a: [o[u] + x as f32 * c, o[w] + y as f32 * c], b: [o[u] + x2 as f32 * c, o[w] + y2 as f32 * c], c: couleurs.get(m as usize).copied().unwrap_or([128; 3]), quand: b })); }
            } } }
    }
    /// Les murs : les cases pleines réunies. Celles qu'on ne peut pas atteindre comptent comme on veut, donc on les réunit aux voisines.
    pub fn murs(&self, c: f32, o: [f32; 3], instants: &dyn Fn(usize) -> Bits, sortie: &mut Vec<Mur>) {
        let quand: Vec<Bits> = (0..self.t).map(instants).collect(); let plein: Vec<Bits> = self.h.iter().map(|h| h.iter().enumerate().filter(|x| *x.1 != 0).fold(0, |a, x| a | quand[x.0])).collect();
        let d = self.d; let mut g: Vec<Bits> = self.m.iter().map(|m| plein[*m as usize]).collect(); let tous = quand.iter().fold(0, |a, x| a | x);
        // enfermée de tous les côtés, tout le temps : jamais touchée
        let libre: Vec<bool> = (0..g.len()).map(|i| { let (x, y, z) = (i % d[0], i / d[0] % d[1], i / d[0] / d[1]); if x == 0 || y == 0 || z == 0 || x + 1 == d[0] || y + 1 == d[1] || z + 1 == d[2] { return false; } [i - 1, i + 1, i - d[0], i + d[0], i - d[0] * d[1], i + d[0] * d[1]].iter().all(|j| g[*j] == tous) }).collect();
        let mut fait = vec![false; g.len()]; let ix = |x: usize, y: usize, z: usize| (z * d[1] + y) * d[0] + x;
        for (i, l) in libre.iter().enumerate() { if *l { g[i] = tous; } }
        for z in 0..d[2] { for y in 0..d[1] { for x in 0..d[0] { let i = ix(x, y, z); if fait[i] || g[i] == 0 || libre[i] { continue; } let k = g[i];
            let bon = |i: usize, fait: &[bool]| g[i] == k && !fait[i]; let mut b = [x + 1, y + 1, z + 1];
            while b[0] < d[0] && bon(ix(b[0], y, z), &fait) { b[0] += 1; } while b[2] < d[2] && (x..b[0]).all(|x| bon(ix(x, y, b[2]), &fait)) { b[2] += 1; } while b[1] < d[1] && (z..b[2]).all(|z| (x..b[0]).all(|x| bon(ix(x, b[1], z), &fait))) { b[1] += 1; }
            for z in z..b[2] { for y in y..b[1] { for x in x..b[0] { fait[ix(x, y, z)] = true; } } }
            sortie.push(Mur { a: [o[0] + x as f32 * c, o[1] + y as f32 * c, o[2] + z as f32 * c], b: [o[0] + b[0] as f32 * c, o[1] + b[1] as f32 * c, o[2] + b[2] as f32 * c], quand: k }); } } }
    }
}

/// Un sol en colonnes, avec toute son histoire : `h[instant][case]` en décimètres, `c[instant][case]`.
pub struct Sol { pub d: [usize; 2], pub h: Vec<Vec<i16>>, pub c: Vec<Vec<[u8; 3]>>, pub quand: Vec<Bits> }
impl Sol {
    /// Pour chaque case, ce qu'elle montre et quand : les instants où rien ne change sont réunis.
    fn par<K: PartialEq + Copy>(&self, f: impl Fn(usize) -> Option<K>) -> Vec<(K, Bits)> { let mut v: Vec<(K, Bits)> = vec![]; for (t, q) in self.quand.iter().enumerate() { if let Some(k) = f(t) { match v.iter_mut().find(|x| x.0 == k) { Some(x) => x.1 |= q, None => v.push((k, *q)) } } } v }
    pub fn faces(&self, c: f32, o: [f32; 2], bas: i16, sortie: &mut Vec<Face>) {
        let [l, p] = self.d; let mut couches: Vec<Vec<Option<(i16, [u8; 3], Bits)>>> = vec![];
        for i in 0..l * p { for (n, ((h, k), b)) in self.par(|t| Some((self.h[t][i], self.c[t][i]))).into_iter().enumerate() { if couches.len() <= n { couches.push(vec![None; l * p]); } couches[n][i] = Some((h, k, b)); } }
        for g in &mut couches { reunir(l, p, g, |x, y, x2, y2, (h, k, b)| sortie.push(Face { axe: 1, plus: true, ou: h as f32 / 10.0, a: [o[0] + x as f32 * c, o[1] + y as f32 * c], b: [o[0] + x2 as f32 * c, o[1] + y2 as f32 * c], c: k, quand: b })); }
        // les côtés : là où la voisine est plus basse
        for axe in [0usize, 2] { for plus in [false, true] { let (n, m) = if axe == 0 { (l, p) } else { (p, l) };
            for k in 0..n { let mut lignes: Vec<Vec<Option<(i16, i16, [u8; 3], Bits)>>> = vec![]; for j in 0..m { let i = if axe == 0 { j * l + k } else { k * l + j }; let v = if plus { if k + 1 < n { Some(if axe == 0 { i + 1 } else { i + l }) } else { None } } else if k > 0 { Some(if axe == 0 { i - 1 } else { i - l }) } else { None };
                    for (r, ((a, b, k), q)) in self.par(|t| { let (h, w) = (self.h[t][i], v.map_or(bas, |v| self.h[t][v])); (h > w).then_some((w, h, self.c[t][i])) }).into_iter().enumerate() { if lignes.len() <= r { lignes.push(vec![None; m]); } lignes[r][j] = Some((a, b, k, q)); } }
                let ou = (if axe == 0 { o[0] } else { o[1] }) + (k + plus as usize) as f32 * c; let base = if axe == 0 { o[1] } else { o[0] };
                for g in &mut lignes { reunir(m, 1, g, |x, _, x2, _, (a, b, k, q)| { let (s, t) = ([base + x as f32 * c, base + x2 as f32 * c], [a as f32 / 10.0, b as f32 / 10.0]); let (a, b) = if axe == 0 { ([t[0], s[0]], [t[1], s[1]]) } else { ([s[0], t[0]], [s[1], t[1]]) }; sortie.push(Face { axe: axe as u8, plus, ou, a, b, c: k, quand: q }); }); } } } }
    }
    pub fn murs(&self, c: f32, o: [f32; 2], bas: f32, sortie: &mut Vec<Mur>) {
        let [l, p] = self.d; let mut couches: Vec<Vec<Option<(i16, Bits)>>> = vec![]; for i in 0..l * p { for (n, x) in self.par(|t| Some(self.h[t][i])).into_iter().enumerate() { if couches.len() <= n { couches.push(vec![None; l * p]); } couches[n][i] = Some(x); } }
        for g in &mut couches { reunir(l, p, g, |x, y, x2, y2, (h, b)| sortie.push(Mur { a: [o[0] + x as f32 * c, bas, o[1] + y as f32 * c], b: [o[0] + x2 as f32 * c, h as f32 / 10.0, o[1] + y2 as f32 * c], quand: b })); }
    }
}
