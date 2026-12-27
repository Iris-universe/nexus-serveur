//! Un pas du voyageur : 1/60 s. Le serveur décide avec ce calcul, le joueur le devine avec le même (Java : nexus.scene.Pas, web : pas.js).
//! `essais/pas.json` garde un long trajet : les trois langages doivent le refaire au milliardième près.

pub const D: f64 = 1.0 / 60.0;
const E: f64 = 1e-7;
pub const SAUT: u8 = 1;
pub const COURSE: u8 = 2;

#[derive(Clone, Debug)]
pub struct Reglages { pub largeur: f64, pub hauteur: f64, pub oeil: f64, pub marche: f64, pub course: f64, pub saut: f64, pub gravite: f64, pub accel_sol: f64, pub accel_air: f64, pub marche_haute: f64 }
impl Default for Reglages { fn default() -> Self { Self { largeur: 0.6, hauteur: 1.8, oeil: 1.62, marche: 4.6, course: 7.5, saut: 6.2, gravite: 18.0, accel_sol: 55.0, accel_air: 14.0, marche_haute: 0.55 } } }

/// Une boîte où l'on ne passe pas. `h` : l'horloge d'un tapis (0 = aucune) ; il emporte vers `dir`, à la vitesse de cette horloge.
#[derive(Clone, Debug)]
pub struct Boite { pub a: [f64; 3], pub b: [f64; 3], pub h: u16, pub dir: [f64; 3] }

/// `p` : le milieu des pieds. `porte` : la vitesse de ce qui le porte.
#[derive(Clone, Debug, Default)]
pub struct Corps { pub p: [f64; 3], pub v: [f64; 3], pub sol: bool, pub porte: [f64; 3] }

/// Lacet 0 = vers +Z, en tournant vers -X. `cote` positif = à gauche.
#[derive(Clone, Copy, Debug, Default)]
pub struct Commande { pub seq: u32, pub avance: i8, pub cote: i8, pub boutons: u8, pub lacet: f32 }

fn glisse(p: &[f64; 3], r: &Reglages, axe: usize, mut d: f64, boites: &[Boite]) -> (f64, Option<usize>) {
    let l = r.largeur / 2.0;
    let (a, b) = ([p[0] - l, p[1], p[2] - l], [p[0] + l, p[1] + r.hauteur, p[2] + l]);
    let (u, w) = ((axe + 1) % 3, (axe + 2) % 3);
    let mut qui = None;
    for (i, x) in boites.iter().enumerate() {
        if b[u] <= x.a[u] + E || a[u] >= x.b[u] - E || b[w] <= x.a[w] + E || a[w] >= x.b[w] - E { continue; }
        if d > 0.0 && b[axe] <= x.a[axe] + E { let m = (x.a[axe] - b[axe]).max(0.0); if m < d { d = m; qui = Some(i); } }
        if d < 0.0 && a[axe] >= x.b[axe] - E { let m = (x.b[axe] - a[axe]).min(0.0); if m > d { d = m; qui = Some(i); } }
    }
    (d, qui)
}

pub fn pas(c: &mut Corps, k: &Commande, r: &Reglages, boites: &[Boite], vitesse: &dyn Fn(u16) -> f64) {
    let (s, o) = (k.lacet as f64).sin_cos();
    let (mut a, mut g) = (k.avance as f64 / 127.0, k.cote as f64 / 127.0);
    let n = (a * a + g * g).sqrt();
    if n > 1.0 { a /= n; g /= n; }
    let v = if k.boutons & COURSE != 0 { r.course } else { r.marche };
    let (mut dx, mut dz) = ((-s * a + o * g) * v - c.v[0], (o * a + s * g) * v - c.v[2]);
    let (m, q) = (if c.sol { r.accel_sol } else { r.accel_air } * D, (dx * dx + dz * dz).sqrt());
    if q > m { dx *= m / q; dz *= m / q; }
    c.v[0] += dx; c.v[2] += dz;
    let au_sol = c.sol;
    if c.sol && k.boutons & SAUT != 0 {
        c.v[1] = r.saut; c.sol = false;
        for i in 0..3 { c.v[i] += c.porte[i]; } // il emporte l'élan du tapis
        c.porte = [0.0; 3];
    }
    c.v[1] = (c.v[1] - r.gravite * D).max(-60.0);
    let dy = c.v[1] * D;
    let (y, sous) = glisse(&c.p, r, 1, dy, boites);
    c.p[1] += y;
    c.sol = false;
    if let Some(i) = sous {
        c.v[1] = 0.0;
        if dy < 0.0 { c.sol = true; let b = &boites[i]; let v = if b.h != 0 { vitesse(b.h) } else { 0.0 }; c.porte = [b.dir[0] * v, b.dir[1] * v, b.dir[2] * v]; }
    } else { c.porte = [0.0; 3]; }
    let (dx, dz) = ((c.v[0] + c.porte[0]) * D, (c.v[2] + c.porte[2]) * D);
    let aller = |p: [f64; 3]| { let mut p = p; let (x, _) = glisse(&p, r, 0, dx, boites); p[0] += x; let (z, _) = glisse(&p, r, 2, dz, boites); p[2] += z; (p, x, z) };
    let (mut p, mut x, mut z) = aller(c.p);
    if (x != dx || z != dz) && (au_sol || c.sol) {
        // une marche : monter, avancer, redescendre ; gardé seulement si on va plus loin
        let mut h = c.p; let (m, _) = glisse(&h, r, 1, r.marche_haute, boites); h[1] += m;
        let (mut q, x2, z2) = aller(h); let (bas, _) = glisse(&q, r, 1, -m, boites); q[1] += bas;
        if x2 * x2 + z2 * z2 > x * x + z * z + 1e-12 { p = q; x = x2; z = z2; }
    }
    if x != dx { c.v[0] = 0.0; }
    if z != dz { c.v[2] = 0.0; }
    c.p = p;
}

#[cfg(test)]
mod essais {
    use super::*;
    use serde_json::json;
    fn monde() -> Vec<Boite> {
        let b = |a: [f64; 3], b: [f64; 3]| Boite { a, b, h: 0, dir: [0.0; 3] };
        let mut v = vec![b([-20.0, -1.0, -20.0], [20.0, 0.0, 20.0]), b([4.0, 0.0, -20.0], [4.5, 9.0, 20.0]), b([-9.0, 0.0, -20.0], [-8.0, 9.0, 20.0]), b([-9.0, 0.0, 7.0], [5.0, 9.0, 8.0]), b([-9.0, 0.0, -11.0], [5.0, 9.0, -10.0]), b([-3.0, 2.4, 2.0], [3.0, 2.6, 6.0])];
        for i in 0..6 { v.push(b([-8.0, 0.0, 3.0 + i as f64 * 0.5], [-5.0, 0.25 * (i + 1) as f64, 3.5 + i as f64 * 0.5])); }
        v.push(Boite { a: [-3.0, 0.0, -9.0], b: [3.0, 0.5, -7.0], h: 1, dir: [1.0, 0.0, 0.0] }); v
    }
    /// Refait le fichier commun aux trois langages (NEUF=1), ou vérifie qu'on le retrouve.
    #[test] fn trajet_commun() {
        let (r, m) = (Reglages::default(), monde()); let mut c = Corps { p: [0.0, 1.0, 0.0], ..Default::default() }; let mut x: u32 = 12345; let mut h = move || { x ^= x << 13; x ^= x >> 17; x ^= x << 5; x };
        let (mut ks, mut ps) = (vec![], vec![]); let mut k = Commande::default(); let (mut haut, mut porte, mut bute) = (0.0f64, 0, 0);
        for i in 0..6000u32 {
            if i % 40 == 0 { k = Commande { seq: i, avance: (h() % 255) as i8, cote: (h() % 255) as i8, boutons: (h() % 4) as u8, lacet: (h() % 6283) as f32 / 1000.0 }; }
            pas(&mut c, &k, &r, &m, &|_| 1.5); haut = haut.max(c.p[1]); porte += (c.porte[0] != 0.0) as u32; bute += (c.v[0] == 0.0) as u32;
            if i % 40 == 0 { ks.push(json!([k.avance, k.cote, k.boutons, k.lacet])); } if i % 40 == 39 { ps.push(json!(c.p)); }
        }
        assert!(haut > 1.2 && porte > 20 && bute > 20, "le trajet passe partout : {haut} {porte} {bute}");
        let f = concat!(env!("CARGO_MANIFEST_DIR"), "/essais/pas.json"); let bo: Vec<_> = m.iter().map(|b| json!([b.a, b.b, b.h, b.dir])).collect();
        if std::env::var("NEUF").is_ok() { std::fs::write(f, json!({"boites": bo, "vitesse": 1.5, "depart": [0.0, 1.0, 0.0], "tenues": 40, "commandes": ks, "positions": ps}).to_string()).unwrap(); }
        let v: serde_json::Value = serde_json::from_str(&std::fs::read_to_string(f).unwrap()).unwrap();
        for (a, b) in v["positions"].as_array().unwrap().iter().zip(&ps) { for i in 0..3 { assert!((a[i].as_f64().unwrap() - b[i].as_f64().unwrap()).abs() < 1e-9); } }
    }
    #[test] fn marche_et_mur() {
        let (r, m) = (Reglages::default(), monde()); let mut c = Corps { p: [-6.5, 0.0, 0.0], ..Default::default() };
        for _ in 0..90 { pas(&mut c, &Commande { avance: 127, ..Default::default() }, &r, &m, &|_| 0.0); } assert!(c.p[1] > 1.0 && c.p[2] > 4.0, "il monte l'escalier : {:?}", c.p);
        let mut c = Corps { p: [0.0, 0.0, 0.0], ..Default::default() }; for _ in 0..200 { pas(&mut c, &Commande { cote: 127, boutons: COURSE, ..Default::default() }, &r, &m, &|_| 0.0); } assert!((c.p[0] - 3.7).abs() < 1e-6, "le mur l'arrête : {:?}", c.p);
    }
}
