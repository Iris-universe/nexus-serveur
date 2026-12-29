//! Accueillir : un bout de la partie d'un jeu devient un univers. Le jeu dit ce qu'il y a autour de sa porte (des volumes, leur genre, leur teinte) ;
//! tout ce que le visiteur voit est dessiné ici, avec nos formes. Rien du jeu ne part : ni modèle, ni image, ni son.
//! Repère : la porte est en 0, on y arrive vers +Z. Genres : voir `Genre`.
use nexus_scene::{forme::{image, bruit, Dessin, Forme, Matiere, V3}, pas::{self, Boite, Commande, Corps, Reglages}, serveur::{self, Envoi, Options, Ouvert, Porte, Scene, Univers, GENS}, hote};
use serde_json::{json, Value};
use std::{collections::{BTreeMap, HashMap, HashSet, VecDeque}, ffi::{c_char, CString}, ptr, sync::{Arc, Mutex}, time::Duration};
use crate::{sur, texte, Monde};

/// Une chose de chez l'hôte. `p` : le milieu de sa base ; `q` : sa rotation ; `taille` : x, y (haut), z.
#[repr(C)] #[derive(Clone, Copy, Debug)] pub struct Corps3 { pub genre: u8, pub marche: u8, pub id: u16, pub p: [f32; 3], pub q: [f32; 4], pub taille: [f32; 3], pub couleur: [f32; 3], /** Rang (à partir de 1) dans `modeles` : son nom dans le jeu. 0 : aucun. */ pub modele: u32 }
#[repr(C)] #[derive(Clone, Copy, Debug, Default)] pub struct Venu { pub id: u32, pub p: [f32; 3], pub lacet: f32, pub allure: u32 }
/// 0 bloc · 1 machine · 2 four · 3 foreuse · 4 générateur · 5 coffre · 6 tapis · 7 tuyau · 8 poteau · 9 rampe (monte vers son +Z) · 10 détail qu'on traverse
pub const MACHINE: u8 = 1; pub const FOUR: u8 = 2; pub const FOREUSE: u8 = 3; pub const GENE: u8 = 4; pub const COFFRE: u8 = 5; pub const TAPIS: u8 = 6; pub const TUYAU: u8 = 7; pub const POTEAU: u8 = 8; pub const RAMPE: u8 = 9; pub const DETAIL: u8 = 10;
/// Au plus. Le jeu trie : le plus proche d'abord.
pub const CORPS: usize = 6000; const FORMES: usize = 240; const BOITES: usize = 40_000; const CLOCHE: [f64; 3] = [1.9, 0.0, 0.8];

#[derive(Default)] struct Partage { hote: Option<([f32; 3], f32, u8)>, venus: BTreeMap<u16, Venu>, marches: Vec<(u16, f32)>, gestes: VecDeque<Value>, permis: HashSet<String>, ouvert: Option<Ouvert>, souci: String }
pub struct Accueil { p: Arc<Mutex<Partage>>, fin: Arc<tokio::sync::Notify>, texte: CString, venus: Vec<Venu> }

const PEINT: usize = 0; const METAL: usize = 1; const LUEUR: usize = 2; const RUBAN: usize = 3; const TERRE: usize = 4;
fn matieres() -> Vec<Matiere> { vec![Matiere::new("peinture", 0.05, 0.6).image("grain"), Matiere::new("metal", 0.8, 0.4).image("grain"), Matiere::new("lueur", 0.0, 0.6).lueur([1.0, 0.55, 0.2], 2.0), Matiere::new("ruban", 0.0, 0.9).image("chevrons"), Matiere::new("terre", 0.0, 0.97).image("grain")] }
/// Un visiteur, et l'hôte : le même bonhomme, à nous.
fn voyageur() -> Forme { Forme::new(vec![Matiere::new("corps", 0.0, 0.7)], |d, l| { let n = [14, 10, 6][l]; d.teinte(0xE58A2E).tourne([0.0; 3], 1, &[(0.0, 0.0), (0.2, 0.02), (0.27, 0.7), (0.24, 1.3), (0.0, 1.42)], n); d.teinte(0xE9ECEE).boule([0.0, 1.6, 0.0], 0.2, n); d.teinte(0x2B3A46).boule([0.0, 1.62, 0.07], 0.155, n); d.teinte(0x33383D).boite([-0.16, 0.75, -0.36], [0.16, 1.25, -0.2], 0.0); }) }
fn hexa(c: [f32; 3]) -> u32 { c.iter().fold(0, |a, x| a << 8 | (x.clamp(0.0, 1.0) * 255.0) as u32) }
fn plus_sombre(c: u32, k: f32) -> u32 { (0..3).rev().fold(0, |a, i| a << 8 | (((c >> (i * 8)) & 255) as f32 * k).min(255.0) as u32) }
fn arete(l: usize, t: V3, x: f32) -> f32 { if l == 0 { x.min(t[0].min(t[1]).min(t[2]) * 0.2) } else { 0.0 } }

/// La forme d'une chose : nos dessins, étirés à sa taille.
fn dessiner(d: &mut Dessin, l: usize, g: u8, t: V3, c: u32) {
    let [x, y, z] = t.map(|v| v.max(0.02)); let (a, b) = (x / 2.0, z / 2.0); let m = x.min(z); let r = [18, 12, 8][l]; let sombre = 0x33383D; d.en(PEINT);
    match g {
        MACHINE | FOUR | GENE => {
            d.teinte(sombre).boite([-a, 0.0, -b], [a, y * 0.1, b], arete(l, t, 0.05)); d.teinte(c).boite([-a * 0.92, y * 0.1, -b * 0.86], [a * 0.92, y * 0.62, b * 0.86], arete(l, t, 0.12)); d.teinte(plus_sombre(c, 1.25)).boite([-a * 0.92, y * 0.44, -b * 0.88], [a * 0.92, y * 0.5, b * 0.88], 0.0);
            if g == MACHINE { d.en(METAL).teinte(0xB9BEC2).boite([-a * 0.6, y * 0.62, -b * 0.55], [a * 0.6, y * 0.8, b * 0.55], arete(l, t, 0.08)); d.en(PEINT).teinte(c).boite([-a * 0.95, y * 0.55, -b * 0.3], [-a * 0.7, y, b * 0.3], arete(l, t, 0.05)).boite([a * 0.7, y * 0.55, -b * 0.3], [a * 0.95, y, b * 0.3], arete(l, t, 0.05)); }
            else { let k = m * 0.17; d.en(METAL).teinte(0x8D9499).cylindre([-a * 0.45, y * 0.6, 0.0], 1, k, y * 0.4, r); if g == GENE { d.cylindre([a * 0.45, y * 0.6, 0.0], 1, k, y * 0.4, r); } else { d.en(PEINT).teinte(c).cylindre([a * 0.35, y * 0.6, 0.0], 1, k * 1.7, y * 0.22, r); } }
            if l < 2 { d.en(LUEUR).teinte(if g == MACHINE { 0x9FE8FF } else { 0xFFFFFF }).boite([-a * 0.5, y * 0.2, -b * 0.875], [a * 0.5, y * 0.32, -b * 0.85], 0.0); }
        }
        FOREUSE => { d.teinte(sombre).boite([-a, 0.0, -b], [a, y * 0.05, b], arete(l, t, 0.05)); let k = m * 0.05; d.teinte(c); for (i, j) in [(-1.0, -1.0), (1.0, -1.0), (-1.0, 1.0), (1.0, 1.0)] { d.tuyau(&[[i * a * 0.85, y * 0.04, j * b * 0.85], [i * a * 0.8, y * 0.6, j * b * 0.8], [i * a * 0.35, y * 0.85, j * b * 0.35]], k, r.min(10), if l == 0 { 3 } else { 1 }); } d.boite([-a * 0.5, y * 0.74, -b * 0.5], [a * 0.5, y, b * 0.5], arete(l, t, 0.1)); d.en(METAL).teinte(0x9AA0A4).cylindre([0.0, y * 0.25, 0.0], 1, m * 0.09, y * 0.5, r); }
        COFFRE => { d.teinte(c).boite([-a, 0.0, -b], [a, y, b], arete(l, t, 0.08)); d.teinte(plus_sombre(c, 0.6)); for k in [-0.62f32, 0.62] { d.boite([a * k - a * 0.06, -0.0, -b * 1.015], [a * k + a * 0.06, y * 1.01, b * 1.015], 0.0); } if l == 0 { d.en(METAL).teinte(0xC8CDD0).boite([-a * 0.2, y * 0.55, -b * 1.03], [a * 0.2, y * 0.7, -b], 0.0); } }
        TAPIS => { d.teinte(c); for s in [-1.0f32, 1.0] { d.boite([s * a * 0.94 - a * 0.06, y * 0.3, -b], [s * a * 0.94 + a * 0.06, y * 1.12, b], 0.0); } d.teinte(sombre).boite([-a * 0.88, y * 0.35, -b], [a * 0.88, y * 0.9, b], 0.0); }
        TUYAU => { d.teinte(c).tourne([0.0, y / 2.0, -b], 2, &[(y / 2.0, 0.0), (y / 2.0, z)], r); if l < 2 { d.en(METAL).teinte(0xA9AFB3).tourne([0.0, y / 2.0, -b], 2, &[(0.0, 0.0), (y * 0.6, 0.0), (y * 0.6, 0.12), (0.0, 0.12)], r); } }
        POTEAU => { let k = (m * 0.12).clamp(0.05, 0.25); d.en(METAL).teinte(0x7C8388).cylindre([0.0; 3], 1, k, y, r.min(10)); d.en(PEINT).teinte(c).boite([-a * 0.5, y * 0.86, -k], [a * 0.5, y * 0.94, k], 0.0); d.teinte(sombre).boite([-k * 2.0, 0.0, -k * 2.0], [k * 2.0, y * 0.05, k * 2.0], 0.0); }
        RAMPE => { let p = |i: f32, j: f32, h: f32| [i * a, h * y, j * b]; let n = (y * y + z * z).sqrt(); d.teinte(c).face([p(-1.0, -1.0, 0.0), p(1.0, -1.0, 0.0), p(1.0, 1.0, 1.0), p(-1.0, 1.0, 1.0)], [0.0, z / n, -y / n]); d.teinte(plus_sombre(c, 0.8)).face([p(-1.0, 1.0, 0.0), p(1.0, 1.0, 0.0), p(1.0, 1.0, 1.0), p(-1.0, 1.0, 1.0)], [0.0, 0.0, 1.0]);
            for s in [-1.0f32, 1.0] { let e = [s, 0.0, 0.0]; d.face([p(s, -1.0, 0.0), p(s, 1.0, 0.0), p(s, 1.0, 1.0), p(s, 1.0, 1.0)], e); } d.face([p(-1.0, -1.0, 0.0), p(1.0, -1.0, 0.0), p(1.0, 1.0, 0.0), p(-1.0, 1.0, 0.0)], [0.0, -1.0, 0.0]); }
        _ => { d.teinte(c).boite([-a, 0.0, -b], [a, y, b], arete(l, t, 0.04)); if g == 0 && l == 0 && x > 3.0 && z > 3.0 { d.teinte(plus_sombre(c, 0.82)); for k in 1..(x / 4.0).round().max(1.0) as i32 { let u = -a + k as f32 * x / (x / 4.0).round(); d.boite([u - 0.02, y, -b], [u + 0.02, y + 0.004, b], 0.0); } for k in 1..(z / 4.0).round().max(1.0) as i32 { let u = -b + k as f32 * z / (z / 4.0).round(); d.boite([-a, y, u - 0.02], [a, y + 0.004, u + 0.02], 0.0); } } }
    }
}
fn tourner(q: [f32; 4], v: [f64; 3]) -> [f64; 3] { let [x, y, z, w] = q.map(|k| k as f64); let t = [2.0 * (y * v[2] - z * v[1]), 2.0 * (z * v[0] - x * v[2]), 2.0 * (x * v[1] - y * v[0])]; [v[0] + w * t[0] + y * t[2] - z * t[1], v[1] + w * t[1] + z * t[0] - x * t[2], v[2] + w * t[2] + x * t[1] - y * t[0]] }

/// Ce qui arrête un visiteur : des boîtes droites. Une chose de biais est découpée ; une rampe devient des marches qu'on monte sans y penser.
fn solides(c: &Corps3, r: &mut Vec<Boite>) {
    if matches!(c.genre, DETAIL) || r.len() >= BOITES { return; } let t = c.taille.map(|x| x as f64); let p = c.p.map(|x| x as f64); let (ex, ey, ez) = (tourner(c.q, [1.0, 0.0, 0.0]), tourner(c.q, [0.0, 1.0, 0.0]), tourner(c.q, [0.0, 0.0, 1.0])); let droit = |v: [f64; 3]| v.iter().any(|x| x.abs() > 0.985);
    let h = if c.genre == TAPIS { c.id } else { 0 }; let mut mettre = |a: [f64; 3], b: [f64; 3]| {   // un morceau, dans son repère
        let mut lo = [f64::MAX; 3]; let mut hi = [f64::MIN; 3]; for k in 0..8 { let v = tourner(c.q, [if k & 1 == 0 { a[0] } else { b[0] }, if k & 2 == 0 { a[1] } else { b[1] }, if k & 4 == 0 { a[2] } else { b[2] }]); for i in 0..3 { lo[i] = lo[i].min(p[i] + v[i]); hi[i] = hi[i].max(p[i] + v[i]); } }
        if r.len() < BOITES { r.push(Boite { a: lo, b: hi, h, dir: ez }); } };
    let (a, b) = (t[0] / 2.0, t[2] / 2.0);
    if c.genre == RAMPE { let n = ((t[1] / 0.3).ceil() as usize).clamp(1, 40); for k in 0..n { let (u, v) = (k as f64 / n as f64, (k + 1) as f64 / n as f64); mettre([-a, 0.0, -b + u * t[2]], [a, v * t[1], b]); } return; }
    if droit(ex) && droit(ey) && droit(ez) { mettre([-a, 0.0, -b], [a, t[1], b]); return; }
    // de biais : des tranches, d'autant plus fines que la chose est petite
    let pas = (t[0].max(t[2]) / 12.0).max(0.25); let (nx, nz) = ((t[0] / pas).ceil().max(1.0) as usize, (t[2] / pas).ceil().max(1.0) as usize);
    for i in 0..nx { for k in 0..nz { mettre([-a + i as f64 * t[0] / nx as f64, 0.0, -b + k as f64 * t[2] / nz as f64], [-a + (i + 1) as f64 * t[0] / nx as f64, t[1], -b + (k + 1) as f64 * t[2] / nz as f64]); } }
}

/// Là où l'on arrive : 1,9 m de chaque côté de la porte, d'un mètre avant à 3 m après.
const PALIER: ([f64; 2], [f64; 2]) = ([-1.9, -1.0], [1.9, 3.0]);
/// Un vrai sol n'est jamais pile à la hauteur de la porte. Qui arrive les pieds dans une boîte, même d'un millimètre, la traverse et tombe sans fin :
/// on vide donc l'arrivée de tout ce qui dépasse, et on y met un sol exactement à zéro (la porte est posée sur du solide, le jeu l'a vérifié).
fn palier(r: &mut Vec<Boite>) {
    let (lo, hi) = PALIER; let mut n = Vec::with_capacity(r.len() + 32);
    for b in r.drain(..) {
        if b.b[1] <= 0.0 || b.a[1] >= 2.2 || b.b[0] <= lo[0] || b.a[0] >= hi[0] || b.b[2] <= lo[1] || b.a[2] >= hi[1] { n.push(b); continue; }
        let mut reste = |a: [f64; 3], c: [f64; 3]| if (0..3).all(|i| c[i] - a[i] > 1e-6) { n.push(Boite { a, b: c, h: b.h, dir: b.dir }); }; let (a, c) = (b.a, b.b); let (x0, x1) = (a[0].max(lo[0]), c[0].min(hi[0]));
        reste(a, [lo[0], c[1], c[2]]); reste([hi[0], a[1], a[2]], c); reste([x0, a[1], a[2]], [x1, c[1], lo[1]]); reste([x0, a[1], hi[1]], [x1, c[1], c[2]]);
        let (z0, z1) = (a[2].max(lo[1]), c[2].min(hi[1])); reste([x0, a[1], z0], [x1, 0.0, z1]); reste([x0, 2.2, z0], [x1, c[1], z1]);
    }
    n.push(Boite { a: [lo[0], -0.3, lo[1]], b: [hi[0], 0.0, hi[1]], h: 0, dir: [0.0; 3] }); *r = n;
}

/// Le terrain : une grille de hauteurs, un point par mètre, la porte au milieu. Pas un nombre : rien là.
struct Sol { cotes: usize, h: Vec<f32> }
impl Sol {
    /// Un trou de quelques mètres est un rayon qui n'a rien trouvé, pas un gouffre : ses bords le referment.
    fn boucher(&mut self) { let n = self.cotes as i64; for _ in 0..4 { let v = self.h.clone(); for j in 0..n { for i in 0..n { let k = (j * n + i) as usize; if v[k].is_finite() { continue; } let l: Vec<f32> = [(-1, 0), (1, 0), (0, -1), (0, 1)].iter().map(|d| (i + d.0, j + d.1)).filter(|q| q.0 >= 0 && q.1 >= 0 && q.0 < n && q.1 < n).map(|q| v[(q.1 * n + q.0) as usize]).filter(|x| x.is_finite()).collect(); if l.len() > 1 { self.h[k] = l.iter().sum::<f32>() / l.len() as f32; } } } } }
    fn a(&self, i: i64, j: i64) -> f32 { let n = self.cotes as i64; self.h[(j.clamp(0, n - 1) * n + i.clamp(0, n - 1)) as usize] }
    fn forme(&self) -> Forme { let n = self.cotes; let de = -(n as f32 - 1.0) / 2.0; Forme::new(matieres(), |d, l| { let pas = 1usize << l; d.en(TERRE); let v = |x: usize| x.min(n - 1); let mut rangs: HashMap<(usize, usize), u32> = HashMap::new();
        for j in (0..n).step_by(pas) { for i in (0..n).step_by(pas) { let c = [(v(i), v(j)), (v(i + pas), v(j)), (v(i + pas), v(j + pas)), (v(i), v(j + pas))]; if c.iter().any(|k| !self.a(k.0 as i64, k.1 as i64).is_finite()) || c[0].0 == c[1].0 || c[0].1 == c[2].1 { continue; }
            let q = c.map(|k| *rangs.entry(k).or_insert_with(|| { let (x, z) = (k.0 as i64, k.1 as i64); let f = |a: f32, b: f32| if a.is_finite() && b.is_finite() { a - b } else { 0.0 }; let g = nexus_scene::forme::unite([f(self.a(x - 1, z), self.a(x + 1, z)), 2.0, f(self.a(x, z - 1), self.a(x, z + 1))]); let (wx, wz) = (de + x as f32, de + z as f32); let b = bruit(wx * 0.17, wz * 0.17, 0); let pente = ((1.0 - g[1]) * 3.0).clamp(0.0, 1.0);
                let (h, r) = ([0x6F as f32, 0x7F as f32, 0x47 as f32], [0x8A as f32, 0x76 as f32, 0x5C as f32]); let t = (0..3).fold(0u32, |a, k| a << 8 | ((h[k] + (r[k] - h[k]) * pente) * (0.88 + 0.24 * b)).clamp(0.0, 255.0) as u32); d.teinte(t).point([wx, self.a(x, z), wz], g, [wx, wz]) }));
            let m = &mut d.mailles[TERRE]; m.i.extend([q[0], q[2], q[1], q[0], q[3], q[2]]); } } }) }
    /// Des plaques aussi grandes que possible, à 25 cm près : sous la hauteur qu'un pas franchit seul.
    fn solides(&self, r: &mut Vec<Boite>) { let n = self.cotes; let de = -(n as f64 - 1.0) / 2.0 - 0.5; let mut e = 0.25f64; loop {
        let k: Vec<i32> = self.h.iter().map(|h| if h.is_finite() { (*h as f64 / e).round() as i32 } else { i32::MIN }).collect(); let mut fait = vec![false; n * n]; let mut l = vec![];
        for j in 0..n { for i in 0..n { let v = k[j * n + i]; if fait[j * n + i] || v == i32::MIN { continue; } let mut x = i + 1; while x < n && !fait[j * n + x] && k[j * n + x] == v { x += 1; } let mut z = j + 1; while z < n && (i..x).all(|q| !fait[z * n + q] && k[z * n + q] == v) { z += 1; } for b in j..z { for a in i..x { fait[b * n + a] = true; } }
            let h = v as f64 * e; l.push(Boite { a: [de + i as f64, h - 3.0, de + j as f64], b: [de + x as f64, h, de + z as f64], h: 0, dir: [0.0; 3] }); } }
        if l.len() < 8000 || e > 0.5 { r.extend(l.into_iter().take(8000)); return; } e *= 1.5; } }
}

struct Horloge { odo: f64, t0: f64, v: f64 }
struct Chez { nom: String, noms: HashMap<u16, String>, modeles: Vec<String>, corps: Vec<Corps3>, sol: Option<Sol>, h: BTreeMap<u16, Horloge>, p: Arc<Mutex<Partage>>, lacets: HashMap<u16, f32>, sonne: f64, /** Qui vient de toucher à quoi : son menu suivra. */ touche: Vec<(u16, u16, f64)> }
impl Chez {
    fn dire(&self, k: u16) -> Value { let x = &self.h[&k]; json!([k, (x.odo * 1e4).round() / 1e4, x.t0, x.v]) }
    fn menu(&self, id: u16) -> Value { let marche = self.h.get(&id).is_some_and(|x| x.v > 0.0); let permis = self.p.lock().unwrap().permis.contains("machines"); let mut l = vec![json!({"texte": if marche { "En marche" } else { "Arrêtée" }})]; l.push(if permis { json!({"bouton": "change", "nom": if marche { "Arrêter" } else { "Relancer" }}) } else { json!({"texte": "Seul l'hôte peut s'en servir"}) }); json!({"t": "menu", "id": format!("m{id}"), "titre": self.noms.get(&id).cloned().unwrap_or("Machine".into()), "lignes": l}) }
}
fn anime(g: u8) -> bool { matches!(g, MACHINE | FOUR | FOREUSE | GENE) }
impl Univers for Chez {
    fn scene(&self) -> Scene {
        let mut formes: BTreeMap<String, Forme> = [("voyageur".to_string(), voyageur())].into(); let (mut i, mut lum, mut cib, mut boites) = (vec![], vec![json!({"genre": "soleil", "dir": [-0.45, -0.72, 0.42], "couleur": [1.0, 0.94, 0.84], "force": 3.0})], vec![], vec![]);
        if let Some(s) = &self.sol { formes.insert("sol".into(), s.forme()); i.push(json!({"f": "sol", "p": [0, 0, 0]})); s.solides(&mut boites); }
        let mut vues: HashMap<(u8, [i32; 3], u32), String> = HashMap::new(); let mut reste: Vec<&Corps3> = vec![]; let a = |x: f32| (x as f64 * 1000.0).round() / 1000.0;
        for c in &self.corps {
            solides(c, &mut boites); let mut t = c.taille; if matches!(c.genre, TAPIS | TUYAU) { t[2] = (t[2] * 2.0).ceil() / 2.0; } let k = (c.genre, t.map(|x| (x * 20.0).round() as i32), hexa(c.couleur) & 0xF8F8F8); let n = vues.len();
            let f = match vues.get(&k) { Some(f) => f.clone(), None if n < FORMES => { let f = format!("c{n}"); let (g, tt, co) = (c.genre, k.1.map(|x| x as f32 / 20.0), k.2); formes.insert(f.clone(), Forme::new(matieres(), |d, l| dessiner(d, l, g, tt, co))); vues.insert(k, f.clone()); f } None => { reste.push(c); continue } };
            let (p, q) = (c.p.map(a), c.q.map(a)); let nom = (c.modele as usize).checked_sub(1).and_then(|k| self.modeles.get(k)); let ni = |mut v: Value| { if let Some(n) = nom { v["jeu"] = json!(format!("~{n}")); } v }; let mut v = json!({"f": f, "p": p, "r": q}); if let Some(n) = nom { v["jeu"] = json!({"nom": n, "taille": c.taille.map(a)}); } i.push(v);
            if c.id == 0 { continue; } let haut = |y: f32| tourner(c.q, [0.0, y as f64, 0.0]); let m = c.taille[0].min(c.taille[2]);
            if c.genre == TAPIS { let f = format!("r{}", k.1.map(|x| x.to_string()).join("_")); if formes.len() < FORMES * 2 { let tt = k.1.map(|x| x as f32 / 20.0); formes.entry(f.clone()).or_insert_with(|| Forme::new(matieres(), |d, _| { let (x, y, z) = (tt[0] * 0.44, tt[1] * 0.95, tt[2] / 2.0); d.en(RUBAN).face([[-x, y, -z], [x, y, -z], [x, y, z], [-x, y, z]], [0.0, 1.0, 0.0]); })); if formes.contains_key(&f) { i.push(json!({"f": f, "p": p, "r": q, "m": {"h": c.id, "genre": "defile", "k": [0.0, -1.0]}})); } } }
            if anime(c.genre) { let v = (m * 0.5).clamp(0.4, 3.0); let e = |k: f32| a(v * k); let (f, y, gr) = if c.genre == FOREUSE { ("meche", c.taille[1] * 0.02, 1.0) } else { ("ventilo", c.taille[1] * 0.8, 0.8) }; let o = haut(y); i.push(ni(json!({"f": f, "p": [a(c.p[0] + o[0] as f32), a(c.p[1] + o[1] as f32), a(c.p[2] + o[2] as f32)], "r": q, "e": e(gr), "m": {"h": c.id, "genre": "tourne", "axe": [0, 1, 0], "k": 4.0}})));
                if lum.len() < 25 { let o = tourner(c.q, [0.0, c.taille[1] as f64 * 0.3, -c.taille[2] as f64 * 0.6]); lum.push(json!({"genre": "point", "p": [a(c.p[0] + o[0] as f32), a(c.p[1] + o[1] as f32), a(c.p[2] + o[2] as f32)], "couleur": if c.genre == MACHINE { [0.45, 0.85, 1.0] } else { [1.0, 0.5, 0.18] }, "force": 5.0, "portee": 8.0, "h": c.id})); }
                if cib.len() < 400 { let o = haut(1.3f32.min(c.taille[1] * 0.5)); cib.push(json!({"id": format!("m{}", c.id), "p": [a(c.p[0] + o[0] as f32), a(c.p[1] + o[1] as f32), a(c.p[2] + o[2] as f32)], "r": a((c.taille[0].max(c.taille[2]) * 0.55).clamp(0.8, 8.0)), "texte": self.noms.get(&c.id).cloned().unwrap_or("Machine".into())})); } }
        }
        // trop de tailles différentes : ce qui reste, le plus loin, est fondu par carrés de 16 m
        let mut carres: BTreeMap<(i32, i32), Vec<&Corps3>> = BTreeMap::new(); for c in reste { carres.entry(((c.p[0] / 16.0).floor() as i32, (c.p[2] / 16.0).floor() as i32)).or_default().push(c); }
        for ((x, z), l) in carres { let f = format!("l{x}_{z}"); formes.insert(f.clone(), Forme::new(matieres(), |d, _| for c in &l { let k: Vec<usize> = d.mailles.iter().map(|m| m.p.len()).collect(); dessiner(d, 2, c.genre, c.taille, hexa(c.couleur)); for (n, m) in d.mailles.iter_mut().enumerate() { for j in k.get(n).copied().unwrap_or(0)..m.p.len() { let v = tourner(c.q, m.p[j].map(|x| x as f64)); m.p[j] = std::array::from_fn(|q| v[q] as f32 + c.p[q]); m.n[j] = tourner(c.q, m.n[j].map(|x| x as f64)).map(|x| x as f32); } } })); i.push(json!({"f": f, "p": [0, 0, 0]})); }
        palier(&mut boites);
        formes.insert("ventilo".into(), Forme::new(matieres(), |d, l| { d.en(METAL).teinte(0xD5DADD).cylindre([0.0; 3], 1, 0.12, 0.16, [12, 8, 6][l]); for k in 0..4 { d.tour = k as f32 * std::f32::consts::FRAC_PI_2; d.teinte(if k == 0 { 0xE8963C } else { 0xB4BABE }).boite([0.1, 0.05, -0.12], [0.75, 0.1, 0.12], 0.0); } d.tour = 0.0; }));
        formes.insert("meche".into(), Forme::new(matieres(), |d, l| { d.en(METAL).teinte(0x8F9599).tourne([0.0; 3], 1, &[(0.02, 0.0), (0.35, 0.5), (0.3, 1.3), (0.0, 1.35)], [14, 10, 6][l]); for k in 0..3 { d.tour = k as f32 * 2.094; d.teinte(0xC9CED1).boite([0.2, 0.3, -0.05], [0.42, 0.95, 0.05], 0.0); } d.tour = 0.0; }));
        formes.insert("cloche".into(), Forme::new(matieres(), |d, l| { let r = [16, 10, 8][l]; d.en(PEINT).teinte(0x33383D).cylindre([0.0; 3], 1, 0.06, 1.05, r); d.en(METAL).teinte(0xE0B04A).tourne([0.0, 1.05, 0.0], 1, &[(0.2, 0.0), (0.17, 0.09), (0.08, 0.17), (0.0, 0.18)], r); }));
        i.push(json!({"f": "cloche", "p": CLOCHE})); cib.insert(0, json!({"id": "cloche", "p": [CLOCHE[0], 1.1, CLOCHE[2]], "r": 0.5, "texte": "Sonner"})); boites.push(Boite { a: [CLOCHE[0] - 0.12, 0.0, CLOCHE[2] - 0.12], b: [CLOCHE[0] + 0.12, 1.2, CLOCHE[2] + 0.12], h: 0, dir: [0.0; 3] });
        let images = [("grain".to_string(), image(128, |x, y| { let f = |a: u32, b: u32| ((x * a + y * b).wrapping_mul(2654435761) >> 27) as f32; let v = 226.0 + f(7919, 104729) * 0.7 + 8.0 * ((x as f32 * std::f32::consts::TAU / 64.0).sin() * (y as f32 * std::f32::consts::TAU / 128.0).cos()); [v.clamp(0.0, 255.0) as u8; 3] })), ("chevrons".into(), image(64, |x, y| { let k = (y as i32 + (x as i32 - 32).abs()).rem_euclid(64); if k < 12 { [0x8a, 0x84, 0x6a] } else { [0x3a, 0x3c, 0x40] } }))].into();
        Scene { nom: self.nom.clone(), formes, images, boites, portes: vec![Porte { id: "chez", p: [0.0; 3], yaw: 180.0 }], depart: [0.0, 0.05, 1.5], voyageur: "voyageur", reglages: Reglages::default(), commandes: json!([{"id": "agir", "nom": "Utiliser"}]),
            decor: json!({"instances": i, "lumieres": lum, "cibles": cib, "ciel": {"haut": [0.16, 0.34, 0.66], "horizon": [0.66, 0.78, 0.86], "bas": [0.35, 0.36, 0.33]}, "brouillard": {"couleur": [0.66, 0.78, 0.86], "debut": 60.0, "fin": 190.0}}), ..Default::default() }
    }
    fn tour(&mut self, t: f64, e: &mut Envoi) {
        let l = std::mem::take(&mut self.p.lock().unwrap().marches); let mut dit = vec![];
        for (k, v) in l { let v = (v as f64).clamp(0.0, 20.0); if let Some(x) = self.h.get_mut(&k) { if (x.v - v).abs() > 0.01 { x.odo += x.v * (t - x.t0); x.t0 = t; x.v = v; dit.push(k); } } }
        self.touche.retain(|x| t - x.2 < 3.0); let la: Vec<_> = self.touche.iter().filter(|x| dit.contains(&x.1)).map(|x| (x.0, x.1)).collect(); for (qui, id) in la { e.un.push((qui, self.menu(id))); self.touche.retain(|x| x.0 != qui); }
        if !dit.is_empty() { let h: Vec<_> = dit.into_iter().map(|k| self.dire(k)).collect(); e.tous.push(json!({"t": "e", "h": h})); }
    }
    fn etat(&self, _: f64) -> Vec<Value> { vec![json!({"t": "e", "h": self.h.keys().map(|k| self.dire(*k)).collect::<Vec<_>>()})] }
    fn vitesse(&self, h: u16) -> f64 { self.h.get(&h).map_or(0.0, |x| x.v) }
    fn gens(&self) -> Vec<(u16, [f32; 3], f32, u8)> { self.p.lock().unwrap().hote.map(|(p, l, a)| (GENS, p, l, a)).into_iter().collect() }
    fn marche(&mut self, qui: u16, c: &mut Corps, k: &Commande, s: &Scene, _: f64) { pas::pas(c, k, &s.reglages, &s.boites, &|x| self.vitesse(x)); self.lacets.insert(qui, k.lacet); }
    fn corrige(&mut self, qui: u16, c: &mut Corps) { let allure = if !c.sol { 2 } else if c.v[0].hypot(c.v[2]) > 0.4 { 1 } else { 0 }; self.p.lock().unwrap().venus.insert(qui, Venu { id: qui as u32, p: c.p.map(|x| x as f32), lacet: self.lacets.get(&qui).copied().unwrap_or(0.0), allure }); }
    fn sort(&mut self, qui: u16, _: f64, _: &mut Envoi) { self.p.lock().unwrap().venus.remove(&qui); self.lacets.remove(&qui); }
    fn parti(&mut self, qui: u16) { self.p.lock().unwrap().venus.remove(&qui); self.lacets.remove(&qui); }
    /// Tout vient de lui : on vérifie où il est, et ce que l'hôte permet au moment même.
    fn geste(&mut self, qui: u16, c: &Corps, heure: f64, g: &Value, e: &mut Envoi) {
        let quoi = g["cible"].as_str().or(g["menu"].as_str()).unwrap_or(""); let file = |p: &Mutex<Partage>, v: Value| { let mut p = p.lock().unwrap(); if p.gestes.len() < 32 { p.gestes.push_back(v); } };
        if quoi == "cloche" { if heure - self.sonne > 2.0 && (c.p[0] - CLOCHE[0]).hypot(c.p[2] - CLOCHE[2]) < 4.0 { self.sonne = heure; file(&self.p, json!({"quoi": "cloche", "qui": qui})); } return; }
        let Some(id) = quoi.strip_prefix('m').and_then(|x| x.parse::<u16>().ok()) else { return }; let Some(m) = self.corps.iter().find(|x| x.id == id && anime(x.genre)) else { return };
        if (c.p[0] - m.p[0] as f64).hypot(c.p[2] - m.p[2] as f64) > m.taille[0].max(m.taille[2]) as f64 + 5.0 { return; }
        if g["bouton"] == "change" && self.p.lock().unwrap().permis.contains("machines") { self.touche.retain(|x| x.0 != qui); self.touche.push((qui, id, heure)); file(&self.p, json!({"quoi": "machine", "id": id, "marche": self.vitesse(id) <= 0.0, "qui": qui})); return; } e.un.push((qui, self.menu(id)));
    }
}

/// `options` : {nom, invitation, nouveau_code, gestes: ["machines"], noms: {id: nom}, seul, id}. `sol` : cotes × cotes hauteurs, rangées par z puis x, la porte au milieu ; ou rien.
#[no_mangle] pub extern "C" fn nx_accueil_ouvrir(m: *mut Monde, options: *const c_char, l: *const Corps3, n: u32, sol: *const f32, cotes: u32) -> *mut Accueil {
    sur(m, ptr::null_mut(), |m| {
        let o: Value = serde_json::from_str(texte(options)).unwrap_or(Value::Null); let corps: Vec<Corps3> = if l.is_null() { vec![] } else { unsafe { std::slice::from_raw_parts(l, (n as usize).min(CORPS)) }.iter().filter(|c| c.p.iter().chain(&c.q).chain(&c.taille).chain(&c.couleur).all(|x| x.is_finite() && x.abs() < 1e4) && c.taille.iter().all(|x| *x > 0.0)).copied().collect() };
        let mut sol = if sol.is_null() || !(2..=257).contains(&cotes) { None } else { Some(Sol { cotes: cotes as usize, h: unsafe { std::slice::from_raw_parts(sol, (cotes * cotes) as usize) }.iter().map(|x| if x.is_finite() && x.abs() < 1000.0 { *x } else { f32::NAN }).collect() }) }; if let Some(s) = &mut sol { s.boucher(); }
        let p = Arc::new(Mutex::new(Partage { permis: permis(&o["gestes"]), ..Default::default() })); let nom: String = o["nom"].as_str().unwrap_or("Une usine").chars().filter(|c| !c.is_control()).take(40).collect();
        let u = Chez { nom: nom.clone(), modeles: o["modeles"].as_array().into_iter().flatten().take(2000).map(|x| x.as_str().unwrap_or("").to_string()).collect(), noms: o["noms"].as_object().into_iter().flatten().filter_map(|(k, v)| Some((k.parse().ok()?, v.as_str()?.chars().filter(|c| !c.is_control()).take(40).collect()))).collect(), h: corps.iter().filter(|c| c.id != 0).map(|c| (c.id, Horloge { odo: 0.0, t0: 0.0, v: if c.marche != 0 { 1.0 } else { 0.0 } })).collect(), corps, sol, p: p.clone(), lacets: HashMap::new(), sonne: -9.0, touche: vec![] };
        let fin = Arc::new(tokio::sync::Notify::new()); let q = p.clone(); let mut r = Options { id: o["id"].as_str().unwrap_or("satisfactory").into(), ecoute: "127.0.0.1:0".into(), nom: Some(nom), salon: m.salon.clone(), interne: Some(crate::interne()), arreter: Some(fin.clone()), ouvert: Some(Box::new(move |x| q.lock().unwrap().ouvert = Some(x))), ..Default::default() };
        let (invitation, nouveau, seul) = (o["invitation"] != json!(false), o["nouveau_code"] == json!(true), m.seul || o["seul"] == json!(true)); let q = p.clone();
        m.rt.spawn(async move { let r = async { if !seul { hote::chez_soi(&mut r, invitation, nouveau).map_err(|e| e.to_string())?; } else { r.interne = None; } serveur::servir(Box::new(u), r).await.map_err(|e| e.to_string()) }.await; let mut q = q.lock().unwrap(); q.ouvert = None; q.venus.clear(); if let Err(e) = r { q.souci = e; } });
        Box::into_raw(Box::new(Accueil { p, fin, texte: CString::default(), venus: vec![] }))
    })
}
fn permis(v: &Value) -> HashSet<String> { v.as_array().into_iter().flatten().filter_map(|x| x.as_str().map(String::from)).collect() }
/// Ferme : les visiteurs rentrent chez eux.
#[no_mangle] pub extern "C" fn nx_accueil_fermer(a: *mut Accueil) { if !a.is_null() { let a = unsafe { Box::from_raw(a) }; a.fin.notify_one(); let t = std::time::Instant::now(); while a.p.lock().map_or(false, |p| p.ouvert.is_some()) && t.elapsed() < Duration::from_millis(700) { std::thread::sleep(Duration::from_millis(5)); } } }
/// {"ouvert", "invitation", "nom", "cle", "port", "souci", "venus"}
#[no_mangle] pub extern "C" fn nx_accueil_etat(a: *mut Accueil) -> *const c_char { sur(a, ptr::null(), |a| { let p = a.p.lock().unwrap(); let o = p.ouvert.clone().unwrap_or_default(); let v = json!({"ouvert": p.ouvert.is_some(), "invitation": o.invitation, "nom": o.nom, "cle": o.cle, "port": o.port, "souci": p.souci, "venus": p.venus.len()}); drop(p); a.texte = CString::new(v.to_string()).unwrap_or_default(); a.texte.as_ptr() }) }
#[no_mangle] pub extern "C" fn nx_accueil_hote(a: *mut Accueil, p: *const f32, lacet: f32, allure: u32, la: bool) { sur(a, (), |a| { let v = unsafe { [*p, *p.add(1), *p.add(2)] }; a.p.lock().unwrap().hote = (la && lacet.is_finite() && v.iter().all(|x| x.is_finite() && x.abs() < 400.0)).then_some((v, lacet, allure.min(2) as u8)); }) }
/// L'allure d'une machine ou d'un tapis (m/s pour un tapis) ; 0 : arrêtée. Rien ne part si elle n'a pas changé.
#[no_mangle] pub extern "C" fn nx_accueil_marche(a: *mut Accueil, id: u16, allure: f32) { sur(a, (), |a| if allure.is_finite() { a.p.lock().unwrap().marches.push((id, allure)); }) }
#[no_mangle] pub extern "C" fn nx_accueil_venus(a: *mut Accueil, n: *mut u32) -> *const Venu { unsafe { *n = 0; } sur(a, ptr::null(), |a| { a.venus = a.p.lock().unwrap().venus.values().copied().collect(); unsafe { *n = a.venus.len() as u32; } a.venus.as_ptr() }) }
/// Un geste de visiteur, en JSON, ou rien : {quoi: "cloche"} ou {quoi: "machine", id, marche}. Déjà vérifié : permis, et assez près.
#[no_mangle] pub extern "C" fn nx_accueil_geste(a: *mut Accueil) -> *const c_char { sur(a, ptr::null(), |a| { let Some(g) = a.p.lock().unwrap().gestes.pop_front() else { return ptr::null() }; a.texte = CString::new(g.to_string()).unwrap_or_default(); a.texte.as_ptr() }) }
#[no_mangle] pub extern "C" fn nx_accueil_permettre(a: *mut Accueil, gestes: *const c_char) { let g = permis(&serde_json::from_str(texte(gestes)).unwrap_or(Value::Null)); sur(a, (), |a| a.p.lock().unwrap().permis = g) }

#[cfg(test)] mod essais { use super::*;
    fn chez(corps: Vec<Corps3>, h: impl Fn(f32, f32) -> f32) -> Chez { let n = 121usize; let mut sol = Sol { cotes: n, h: (0..n * n).map(|k| h((k % n) as f32 - 60.0, (k / n) as f32 - 60.0)).collect() }; sol.boucher(); Chez { nom: "essai".into(), noms: HashMap::new(), modeles: vec![], corps, sol: Some(sol), h: BTreeMap::new(), p: Default::default(), lacets: HashMap::new(), sonne: 0.0, touche: vec![] } }
    /// Il arrive, reste debout, puis marche tout droit : jamais il ne tombe.
    fn tient(c: Chez, quoi: &str) { let s = c.scene(); assert!(s.boites.len() <= 50_000, "{quoi} : {} boîtes", s.boites.len());
        for (x, z) in [(0.0, 0.0), (0.0, 1.5), (-1.2, 0.1), (1.2, 0.4)] { for lacet in [0.0f32, 0.6, -0.6] { let mut q = Corps { p: [x, if z > 1.0 { 0.05 } else { 0.0 }, z], ..Default::default() };
            for i in 0..240 { pas::pas(&mut q, &Commande { avance: if i < 60 { 0 } else { 127 }, lacet, ..Default::default() }, &s.reglages, &s.boites, &|_| 0.0); if i == 59 { assert!(q.sol && q.p[1].abs() < 0.06, "{quoi} : pas debout à l'arrivée, {:?}", q); } assert!(q.p[1] > -8.0, "{quoi} : tombe depuis {x},{z} : {:?}", q); } } } }
    fn dalle(i: i32, k: i32, deg: f32, y: f32) -> Corps3 { let r = deg.to_radians(); let (x, z) = (i as f32 * 8.0, k as f32 * 8.0); let d = r / 2.0; Corps3 { genre: 0, marche: 0, id: 0, p: [x * r.cos() + z * r.sin(), y - 1.0, -x * r.sin() + z * r.cos()], q: [0.0, d.sin(), 0.0, d.cos()], taille: [8.0, 1.0, 8.0], couleur: [0.5; 3], modele: 0 } }
    #[test] fn terrain_bossele() { for k in 0..12 { let f = k as f32; tient(chez(vec![], move |x, z| 0.4 * ((x + f) * 0.7).sin() * ((z - f) * 0.5).cos() + 0.02 * f), &format!("bosses {k}")); } }
    #[test] fn dalles_qui_depassent() { for deg in [0.0, 17.0, 45.0, 78.0] { for haut in [-0.02f32, 0.0, 0.004, 0.03, 0.12] { let l = (-6..7).flat_map(|i| (-6..7).map(move |k| dalle(i, k, deg, haut))).collect(); tient(chez(l, |_, _| f32::NAN), &format!("dalles à {deg}°, {haut} m")); } } }
    #[test] fn trous_du_sol() { tient(chez(vec![], |x, z| if (x as i32).rem_euclid(9) < 4 && (z as i32).rem_euclid(9) < 4 { f32::NAN } else { 0.1 }), "trous"); }
    #[test] fn rien_du_tout() { let s = chez(vec![], |_, _| f32::NAN).scene(); let mut q = Corps { p: s.depart, ..Default::default() }; for _ in 0..120 { pas::pas(&mut q, &Commande::default(), &s.reglages, &s.boites, &|_| 0.0); } assert!(q.sol); }
}
