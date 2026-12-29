//! Un monde de blocs, par morceaux de 16 m : ses faces, ses murs. Il arrive au fil de la marche et chaque morceau peut changer (docs/MONDES.md).
//! Message binaire 4 : `4`, numéro (u32), puis rien (il n'y a plus rien là) ou les données, comprimées (zlib) :
//!   origine 3 × i32 (m) ; u16 noms, chacun : matière (u8), rouge, vert, bleu (u8), longueur (u8), nom (« minecraft/stone ») ;
//!   u32 faces, chacune 15 octets : nom (u16), sens (u8 : 0 −x, 1 +x, 2 −y, 3 +y, 4 −z, 5 +z, 6 une plante : deux plans croisés), lumière (u8), coins (u8 : 2 bits chacun), d, u0, v0, u1, v1 (u16, 1/256 m) ;
//!   u16 boîtes, chacune 6 × u16 (1/256 m).
//! Aucune image d'un jeu ne part : une couleur, un genre, un nom. Celui qui a ce jeu chez lui peut mettre ses propres images sur les noms.
use crate::{lecture::{Matiere, Niveau, Part, Sommet, R}, pas::Boite};
use std::{collections::HashMap, io::Read};

pub const TAILLE: i32 = 16; pub const MAX: usize = 20_000; const DEPLIE: usize = 4 << 20; const FACES: usize = 120_000; const K: f64 = 1.0 / 256.0;
#[derive(Clone, Debug, Default)] pub struct Morceau { pub origine: [i32; 3], pub niveau: Niveau, pub boites: Vec<Boite>, pub noms: Vec<String> }

fn lineaire(c: f32) -> f32 { if c <= 0.04045 { c / 12.92 } else { ((c + 0.055) / 1.055).powf(2.4) } }
struct L<'a>(&'a [u8]);
impl<'a> L<'a> { fn n(&mut self, n: usize) -> R<&'a [u8]> { if self.0.len() < n { return Err("morceau".into()); } let (a, b) = self.0.split_at(n); self.0 = b; Ok(a) } fn u8(&mut self) -> R<u8> { Ok(self.n(1)?[0]) } fn u16(&mut self) -> R<u16> { let b = self.n(2)?; Ok(u16::from_le_bytes([b[0], b[1]])) } fn u32(&mut self) -> R<u32> { Ok(u32::from_le_bytes(self.n(4)?.try_into().unwrap())) } }
/// Le numéro, et le morceau s'il en reste quelque chose. `b` commence après le `4`.
pub fn lire(b: &[u8], matieres: usize) -> R<(u32, Option<Morceau>)> {
    let mut l = L(b); let id = l.u32()?; if l.0.is_empty() { return Ok((id, None)); } let mut d = vec![]; flate2::read::ZlibDecoder::new(l.0).take(DEPLIE as u64 + 1).read_to_end(&mut d).map_err(|_| "morceau")?; if d.len() > DEPLIE { return Err("morceau trop gros".into()); }
    let mut l = L(&d); let mut m = Morceau::default(); for x in &mut m.origine { *x = l.u32()? as i32; if x.abs() > 60_000_000 { return Err("morceau".into()); } }
    let mut noms = vec![]; for _ in 0..l.u16()? { let ma = l.u8()? as u32; if ma as usize >= matieres { return Err("morceau : matière".into()); } let c = l.n(3)?; let c = [c[0], c[1], c[2]].map(|x| lineaire(x as f32 / 255.0)); let n = l.u8()? as usize; m.noms.push(crate::lecture::texte(std::str::from_utf8(l.n(n)?).map_err(|_| "morceau : nom")?, 120)); noms.push((ma, c)); }
    let n = l.u32()? as usize; if n > FACES { return Err("morceau : trop de faces".into()); } let mut faces: Vec<&[u8]> = (0..n).map(|_| l.n(15)).collect::<R<_>>()?; let nom = |f: &[u8]| u16::from_le_bytes([f[0], f[1]]) as usize; if faces.iter().any(|f| nom(f) >= noms.len() || f[2] > 6) { return Err("morceau : face".into()); } faces.sort_by_key(|f| noms[nom(f)].0);
    let r = &mut m.niveau; r.sommets.reserve(n * 4); r.indices.reserve(n * 6);
    for f in faces { let (ma, c) = noms[nom(f)]; let q: [f32; 5] = std::array::from_fn(|i| u16::from_le_bytes([f[5 + i * 2], f[6 + i * 2]]) as f32 * K as f32); let debut = r.indices.len() as u32;
        let lum = lineaire(f[3] as f32 / 255.0); let coin = |i: u8| [0.42, 0.6, 0.8, 1.0][(f[4] >> (i * 2) & 3) as usize] * lum; let mut poser = |p: [f32; 3], n: [f32; 3], uv: [f32; 2], k: f32| r.sommets.push(Sommet { p, n, uv, c: [c[0] * k, c[1] * k, c[2] * k, 1.0], cases: [0.0; 4] });
        if f[2] == 6 { let [x, y, z, l, h] = q; for (dx, dz) in [(l, l), (l, -l)] { let b = r.sommets.len() as u32; let mut poser = |p: [f32; 3], uv: [f32; 2], k: f32| r.sommets.push(Sommet { p, n: [0.0, 1.0, 0.0], uv, c: [c[0] * k, c[1] * k, c[2] * k, 1.0], cases: [0.0; 4] }); poser([x - dx, y, z - dz], [0.0, 1.0], lum * 0.7); poser([x + dx, y, z + dz], [1.0, 1.0], lum * 0.7); poser([x + dx, y + h, z + dz], [1.0, 0.0], lum); poser([x - dx, y + h, z - dz], [0.0, 0.0], lum); r.indices.extend([b, b + 1, b + 2, b, b + 2, b + 3]); } }
        else { let a = (f[2] / 2) as usize; let plus = f[2] & 1 == 1; let (u, v) = ((a + 1) % 3, (a + 2) % 3); let mut no = [0.0; 3]; no[a] = if plus { 1.0 } else { -1.0 }; let [d, u0, v0, u1, v1] = q;
            for (i, (x, y)) in [(u0, v0), (u1, v0), (u1, v1), (u0, v1)].into_iter().enumerate() { let mut p = [0.0; 3]; p[a] = d; p[u] = x; p[v] = y; let uv = match a { 0 => [p[2], -p[1]], 1 => [p[0], p[2]], _ => [p[0], -p[1]] }; poser(p, no, uv, coin(i as u8)); }
            // la diagonale suit les coins sombres : pas de pli visible
            let b = r.sommets.len() as u32 - 4; let s = |i: u8| f[4] >> (i * 2) & 3; let t: [u32; 6] = if s(0) + s(2) >= s(1) + s(3) { [0, 1, 2, 0, 2, 3] } else { [1, 2, 3, 1, 3, 0] }; if plus { r.indices.extend(t.map(|i| b + i)); } else { r.indices.extend(t.map(|i| b + i).chunks(3).flat_map(|t| [t[0], t[2], t[1]])); } }
        let n = r.indices.len() as u32 - debut; match r.parts.last_mut() { Some(p) if p.matiere == ma => p.n += n, _ => r.parts.push(Part { debut, n, matiere: ma }) } }
    let o = m.origine.map(|x| x as f64); for _ in 0..l.u16()? { let q: [f64; 6] = { let b = l.n(12)?; std::array::from_fn(|i| u16::from_le_bytes([b[i * 2], b[i * 2 + 1]]) as f64 * K + o[i % 3]) }; m.boites.push(Boite { a: [q[0], q[1], q[2]], b: [q[3], q[4], q[5]], h: 0, dir: [0.0; 3] }); } Ok((id, Some(m)))
}

/// Tous les morceaux qu'on a, rangés par place.
#[derive(Default)] pub struct Morceaux { pub l: HashMap<u32, Morceau>, places: HashMap<[i32; 3], u32>, /** Ceux qui ont changé depuis qu'on a regardé. */ pub neufs: Vec<u32>, pub recus: usize, pub octets: usize }
fn place(o: &[i32; 3]) -> [i32; 3] { o.map(|x| x.div_euclid(TAILLE)) }
impl Morceaux {
    pub fn mettre(&mut self, id: u32, m: Option<Morceau>) -> R<()> { if let Some(a) = self.l.remove(&id) { self.places.remove(&place(&a.origine)); } if let Some(m) = m { if self.l.len() >= MAX { return Err("trop de morceaux".into()); } self.places.insert(place(&m.origine), id); self.l.insert(id, m); } self.recus += 1; if !self.neufs.contains(&id) { self.neufs.push(id); } Ok(()) }
    pub fn vider(&mut self) { *self = Default::default(); }
    /// Les murs à portée d'un pas. Un même calcul des deux côtés : l'ordre ne compte pas.
    pub fn autour(&self, p: &[f64; 3], hauteur: f64) -> Vec<Boite> {
        let (a, b) = ([p[0] - 1.6, p[1] - 1.6, p[2] - 1.6], [p[0] + 1.6, p[1] + hauteur + 1.6, p[2] + 1.6]); let k = |x: f64| (x / TAILLE as f64).floor() as i32; let mut r = vec![];
        // un mur peut dépasser d'un bloc au-dessus de son morceau (une barrière)
        for x in k(a[0])..=k(b[0]) { for y in k(a[1] - 1.0)..=k(b[1]) { for z in k(a[2])..=k(b[2]) { if let Some(m) = self.places.get(&[x, y, z]).and_then(|i| self.l.get(i)) { r.extend(m.boites.iter().filter(|q| (0..3).all(|i| q.a[i] < b[i] && q.b[i] > a[i])).cloned()); } } } } r
    }
}
pub fn matiere(v: &serde_json::Value, image: i32) -> Matiere { let g = v["genre"].as_str().unwrap_or("plein"); let l = v["lueur"].as_f64().unwrap_or(0.0).clamp(0.0, 20.0) as f32; Matiere { image, couleur: [1.0, 1.0, 1.0, if g == "fondu" { v["opacite"].as_f64().unwrap_or(0.6).clamp(0.05, 1.0) as f32 } else { 1.0 }], lueur: [l; 3], rugueux: v["rugueux"].as_f64().unwrap_or(0.95).clamp(0.04, 1.0) as f32, seuil: if g == "troue" { 0.5 } else { 0.0 }, fondu: (g == "fondu") as u8, double: (g != "plein") as u8, ..Default::default() } }

#[cfg(test)] mod essais {
    use super::*; use std::io::Write;
    fn cube() -> Vec<u8> { let mut d = vec![]; for x in [32i32, -16, 0] { d.extend(x.to_le_bytes()); } d.extend(1u16.to_le_bytes()); d.extend([0, 128, 128, 128, 5]); d.extend(b"m/abc"); d.extend(6u32.to_le_bytes()); for s in 0..6u8 { d.extend(0u16.to_le_bytes()); d.extend([s, 255, 255]); for x in [if s & 1 == 1 { 256u16 } else { 0 }, 0, 0, 256, 256] { d.extend(x.to_le_bytes()); } } d.extend(1u16.to_le_bytes()); for x in [0u16, 0, 0, 256, 256, 256] { d.extend(x.to_le_bytes()); } d }
    fn serrer(d: &[u8]) -> Vec<u8> { let mut e = flate2::write::ZlibEncoder::new(vec![7, 0, 0, 0], flate2::Compression::fast()); e.write_all(d).unwrap(); e.finish().unwrap() }
    /// Un cube : ses six faces regardent dehors, son mur arrête, on tombe dessus et on s'y tient.
    #[test] fn un_cube() {
        let (id, m) = lire(&serrer(&cube()), 1).unwrap(); let m = m.unwrap(); assert_eq!((id, m.niveau.sommets.len(), m.niveau.indices.len(), m.boites.len()), (7, 24, 36, 1));
        for t in m.niveau.indices.chunks(3) { let [a, b, c] = [0, 1, 2].map(|k| m.niveau.sommets[t[k] as usize]); let u: [f32; 3] = std::array::from_fn(|i| b.p[i] - a.p[i]); let w: [f32; 3] = std::array::from_fn(|i| c.p[i] - a.p[i]); let n = [u[1] * w[2] - u[2] * w[1], u[2] * w[0] - u[0] * w[2], u[0] * w[1] - u[1] * w[0]]; assert!((0..3).map(|i| n[i] * a.n[i]).sum::<f32>() > 0.5); }
        let mut l = Morceaux::default(); l.mettre(7, Some(m)).unwrap(); let mut c = crate::pas::Corps { p: [32.5, -12.0, 0.5], ..Default::default() }; let r = crate::pas::Reglages::default(); for _ in 0..120 { let b = l.autour(&c.p, r.hauteur); crate::pas::pas(&mut c, &Default::default(), &r, &b, &|_| 0.0); } assert!(c.sol && (c.p[1] + 15.0).abs() < 1e-6, "{:?}", c.p); l.mettre(7, None).unwrap(); assert!(l.autour(&c.p, 1.8).is_empty());
    }
    #[test] fn mechants() { let b = cube(); let mut x = 12345u32; let mut h = move || { x ^= x << 13; x ^= x >> 17; x ^= x << 5; x as usize }; for i in 0..3000 { let mut c = b.clone(); if i % 2 == 0 { c.truncate(h() % b.len()); } else { for _ in 0..3 { let k = h() % c.len(); c[k] = h() as u8; } } let _ = lire(&serrer(&c), 1); let mut z = serrer(&b); let k = h() % z.len(); z[k] = h() as u8; let _ = lire(&z, 1); } assert!(lire(&[1, 2], 1).is_err()); }
}
