//! Un pas du voyageur : 1/60 s. Le serveur décide avec ce calcul, le joueur le devine avec le même (Java : nexus.scene.Pas, web : pas.js).
//! `essais/pas.json` garde un long trajet : les trois langages doivent le refaire au milliardième près.

pub const D: f64 = 1.0 / 60.0;
const E: f64 = 1e-7;
pub const SAUT: u8 = 1;
pub const COURSE: u8 = 2;
/// Pour les jeux : l'action principale (clic gauche), se servir, puis un choix de 1 à 12 dans les quatre bits du haut (7 premiers : les chiffres ; 11 et 12 : la molette).
pub const AGIR: u8 = 4;
pub const SERVIR: u8 = 8;

#[derive(Clone, Debug)]
pub struct Reglages { pub largeur: f64, pub hauteur: f64, pub oeil: f64, pub marche: f64, pub course: f64, pub saut: f64, pub gravite: f64, pub accel_sol: f64, pub accel_air: f64, pub marche_haute: f64,
    /// Dans un `Plan` seulement. `frottement` : ce qui reste de l'élan après un pas au sol (0 à 1). `cote` : la vitesse de côté, en part de celle de face.
    pub frottement: f64, pub cote: f64,
    /// On vole : `SAUT` monte, `SERVIR` descend, rien ne pèse.
    pub vol: bool,
    /// Rien ne pèse : on se pousse vers où l'on regarde, l'élan reste, les parois renvoient un peu. `accel_air` : la poussée ; `marche`, `course` : jusqu'où l'élan monte. Va avec `vol`, pour qui ne le connaît pas.
    pub flotte: bool }
impl Default for Reglages { fn default() -> Self { Self { largeur: 0.6, hauteur: 1.8, oeil: 1.62, marche: 4.6, course: 7.5, saut: 6.2, gravite: 18.0, accel_sol: 55.0, accel_air: 14.0, marche_haute: 0.55, frottement: 0.0, cote: 1.0, vol: false, flotte: false } } }

/// Une boîte où l'on ne passe pas. `h` : l'horloge d'un tapis (0 = aucune) ; il emporte vers `dir`, à la vitesse de cette horloge.
#[derive(Clone, Debug)]
pub struct Boite { pub a: [f64; 3], pub b: [f64; 3], pub h: u16, pub dir: [f64; 3] }

/// `p` : le milieu des pieds. `porte` : la vitesse de ce qui le porte.
#[derive(Clone, Debug, Default)]
pub struct Corps { pub p: [f64; 3], pub v: [f64; 3], pub sol: bool, pub porte: [f64; 3] }

/// Lacet 0 = vers +Z, en tournant vers -X. `cote` positif = à gauche.
#[derive(Clone, Copy, Debug, Default)]
pub struct Commande { pub seq: u32, pub avance: i8, pub cote: i8, pub boutons: u8, pub lacet: f32, /** Où l'on vise, vers le haut : pour nager et tirer. */ pub tangage: f32, /** L'heure de ce que le joueur voyait : pour juger un tir. Le serveur seul la garde. */ pub vue: f64, /** L'heure de ce pas pour lui : ce qui bouge y est au même endroit que quand il l'a fait. Zéro s'il ne l'a pas dite. */ pub heure: f64 }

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
    if r.flotte { return flotter(c, k, r, boites); }
    if r.vol { return voler(c, k, r, boites); }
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

fn voler(c: &mut Corps, k: &Commande, r: &Reglages, boites: &[Boite]) {
    let (s, o) = (k.lacet as f64).sin_cos();
    let (mut a, mut g) = (k.avance as f64 / 127.0, k.cote as f64 / 127.0);
    let n = (a * a + g * g).sqrt(); if n > 1.0 { a /= n; g /= n; }
    let v = if k.boutons & COURSE != 0 { r.course } else { r.marche };
    let m = (k.boutons & SAUT != 0) as i32 as f64 - (k.boutons & SERVIR != 0) as i32 as f64;
    let mut d = [(-s * a + o * g) * v - c.v[0], m * v * 0.75 - c.v[1], (o * a + s * g) * v - c.v[2]];
    let (q, x) = ((d[0] * d[0] + d[1] * d[1] + d[2] * d[2]).sqrt(), r.accel_air * D);
    if q > x { for e in &mut d { *e *= x / q; } }
    c.sol = false;
    for i in [1, 0, 2] { c.v[i] += d[i]; c.porte[i] = 0.0; let e = c.v[i] * D; let (f, _) = glisse(&c.p, r, i, e, boites); c.p[i] += f; if f != e { c.v[i] = 0.0; } }
}

/// Ce que l'élan perd en une seconde : presque rien.
const USURE: f64 = 0.6;
/// Ce qu'une paroi rend de l'élan qui la touche.
const RENVOI: f64 = 0.25;
fn flotter(c: &mut Corps, k: &Commande, r: &Reglages, boites: &[Boite]) {
    let ((s, o), (t, h)) = ((k.lacet as f64).sin_cos(), (k.tangage as f64).sin_cos());
    let (a, g) = (k.avance as f64 / 127.0, k.cote as f64 / 127.0);
    let m = (k.boutons & SAUT != 0) as i32 as f64 - (k.boutons & SERVIR != 0) as i32 as f64;
    let mut d = [-s * h * a + o * g, t * a + m, o * h * a + s * g];
    let n = (d[0] * d[0] + d[1] * d[1] + d[2] * d[2]).sqrt(); if n > 1.0 { for e in &mut d { *e /= n; } }
    for i in 0..3 { c.v[i] = (c.v[i] + d[i] * r.accel_air * D) * (1.0 - USURE * D); }
    let (q, v) = ((c.v[0] * c.v[0] + c.v[1] * c.v[1] + c.v[2] * c.v[2]).sqrt(), if k.boutons & COURSE != 0 { r.course } else { r.marche });
    // au-delà, l'élan pris en courant s'use plus vite, sans coup de frein
    if q > v { let x = (v / q).max(1.0 - 3.0 * D); for e in &mut c.v { *e *= x; } }
    if n == 0.0 && q < 0.015 { c.v = [0.0; 3]; }
    c.sol = false;
    for i in [1, 0, 2] { c.porte[i] = 0.0; let e = c.v[i] * D; let (f, _) = glisse(&c.p, r, i, e, boites); c.p[i] += f; if f != e { c.v[i] *= -RENVOI; } }
}

// --- un étage de salles --------------------------------------------------------------------------------------------------
/// Une salle : son sol et son plafond ; `h_*` : l'horloge qui les monte ou les descend (0 : fixe).
#[derive(Clone, Copy, Debug)]
pub struct Salle { pub sol: f64, pub plafond: f64, pub h_sol: u16, pub h_plafond: u16 }
/// Une ligne droite entre deux points (x, z). `devant` : la salle du côté (−dz, dx) ; `derriere` : l'autre, ou −1. `mur` : ne se passe jamais.
#[derive(Clone, Copy, Debug)]
pub struct Ligne { pub a: [f64; 2], pub b: [f64; 2], pub devant: i32, pub derriere: i32, pub mur: bool }
/// Des murs dans tous les sens, des sols et des plafonds de hauteurs différentes, qui bougent : ce que des boîtes droites ne savent pas dire.
#[derive(Clone, Debug, Default)]
pub struct Plan { pub salles: Vec<Salle>, pub lignes: Vec<Ligne>, x: f64, z: f64, nx: i32, nz: i32, cases: Vec<Vec<u32>> }
const CASE: f64 = 4.0;
/// À quelle distance d'un mur on s'arrête : ce qui juge ensuite avec d'autres nombres nous croit toujours dehors.
const MARGE: f64 = 1e-4;
const TOL: f64 = 1e-6;

impl Plan {
    pub fn new(salles: Vec<Salle>, lignes: Vec<Ligne>) -> Self {
        let (mut a, mut b) = ([1e9f64; 2], [-1e9f64; 2]);
        for l in &lignes { for p in [l.a, l.b] { for i in 0..2 { a[i] = a[i].min(p[i]); b[i] = b[i].max(p[i]); } } }
        if lignes.is_empty() { a = [0.0; 2]; b = a; }
        let (nx, nz) = (((b[0] - a[0]) / CASE).floor() as i32 + 1, ((b[1] - a[1]) / CASE).floor() as i32 + 1);
        let mut p = Plan { salles, lignes, x: a[0], z: a[1], nx, nz, cases: vec![vec![]; (nx * nz) as usize] };
        for i in 0..p.lignes.len() {
            let l = p.lignes[i];
            let (x0, x1, z0, z1) = (p.cx(l.a[0].min(l.b[0])), p.cx(l.a[0].max(l.b[0])), p.cz(l.a[1].min(l.b[1])), p.cz(l.a[1].max(l.b[1])));
            for z in z0..=z1 { for x in x0..=x1 { p.cases[(z * nx + x) as usize].push(i as u32); } }
        }
        p
    }
    fn cx(&self, x: f64) -> i32 { (((x - self.x) / CASE).floor() as i32).clamp(0, self.nx - 1) }
    fn cz(&self, z: f64) -> i32 { (((z - self.z) / CASE).floor() as i32).clamp(0, self.nz - 1) }
    /// Les lignes des cases que ce rectangle touche, chacune une fois, dans l'ordre.
    fn autour(&self, x0: f64, z0: f64, x1: f64, z1: f64) -> Vec<u32> {
        let mut r = vec![];
        for z in self.cz(z0)..=self.cz(z1) { for x in self.cx(x0)..=self.cx(x1) { r.extend_from_slice(&self.cases[(z * self.nx + x) as usize]); } }
        r.sort_unstable(); r.dedup(); r
    }
    /// La salle où est ce point : celle que regarde le premier mur vers les x négatifs. −1 : dehors.
    pub fn salle(&self, x: f64, z: f64) -> i32 {
        if self.lignes.is_empty() { return -1; }
        let (mut mieux, mut r) = (-1e18, -1);
        let cz = self.cz(z); let mut cx = self.cx(x);
        while cx >= 0 {
            for &i in &self.cases[(cz * self.nx + cx) as usize] {
                let l = &self.lignes[i as usize];
                if (l.a[1] > z) == (l.b[1] > z) { continue; }
                let q = l.a[0] + (l.b[0] - l.a[0]) * (z - l.a[1]) / (l.b[1] - l.a[1]);
                if q <= x && q > mieux { mieux = q; r = if l.b[1] < l.a[1] { l.devant } else { l.derriere }; }
            }
            if mieux >= self.x + cx as f64 * CASE { break; }
            cx -= 1;
        }
        r
    }
    fn sol(&self, s: i32, h: &dyn Fn(u16) -> f64) -> f64 { let s = &self.salles[s as usize]; if s.h_sol == 0 { s.sol } else { s.sol + h(s.h_sol) } }
    fn plafond(&self, s: i32, h: &dyn Fn(u16) -> f64) -> f64 { let s = &self.salles[s as usize]; if s.h_plafond == 0 { s.plafond } else { s.plafond + h(s.h_plafond) } }
    /// Ce qui porte ce corps, et ce qu'il a au-dessus de lui : le plus haut des sols et le plus bas des plafonds qu'il touche.
    pub fn entre(&self, x: f64, z: f64, l: f64, h: &dyn Fn(u16) -> f64) -> Option<(f64, f64)> {
        let c = self.salle(x, z); let (mut s, mut p) = if c < 0 { (-1e18, 1e18) } else { (self.sol(c, h), self.plafond(c, h)) };
        for i in self.autour(x - l, z - l, x + l, z + l) {
            let q = &self.lignes[i as usize]; if q.derriere < 0 || q.mur || q.devant < 0 { continue; }
            let f = facettes(q.a, q.b, l); if f.iter().any(|n| n[0] * x + n[1] * z - n[2] >= -TOL) { continue; }
            for k in [q.devant, q.derriere] { s = s.max(self.sol(k, h)); p = p.min(self.plafond(k, h)); }
        }
        if s < -1e17 { None } else { Some((s, p)) }
    }
}
pub fn en_json(p: &Plan) -> serde_json::Value {
    serde_json::json!({"salles": p.salles.iter().map(|s| serde_json::json!([s.sol, s.plafond, s.h_sol, s.h_plafond])).collect::<Vec<_>>(), "lignes": p.lignes.iter().map(|l| serde_json::json!([l.a[0], l.a[1], l.b[0], l.b[1], l.devant, l.derriere, l.mur as u8])).collect::<Vec<_>>()})
}
/// Un segment épaissi par un carré de demi-côté `l` : six demi-plans (nx, nz, c), dehors quand n·p > c.
fn facettes(a: [f64; 2], b: [f64; 2], l: f64) -> [[f64; 3]; 6] {
    let (dx, dz) = (b[0] - a[0], b[1] - a[1]); let g = (dx * dx + dz * dz).sqrt().max(1e-12); let (nx, nz) = (-dz / g, dx / g); let c = l * (nx.abs() + nz.abs()); let d = nx * a[0] + nz * a[1];
    [[nx, nz, d + c], [-nx, -nz, c - d], [1.0, 0.0, a[0].max(b[0]) + l], [-1.0, 0.0, l - a[0].min(b[0])], [0.0, 1.0, a[1].max(b[1]) + l], [0.0, -1.0, l - a[1].min(b[1])]]
}
/// Quand ce point, en allant de (rx, rz), entre-t-il dans ce volume ? (part du trajet, normale). Déjà dedans : il ne peut que ressortir.
fn entree(f: &[[f64; 3]], p: [f64; 2], r: [f64; 2]) -> Option<(f64, [f64; 2])> {
    let (mut t, mut fin, mut n) = (-1.0, 1e18, [0.0; 2]); let (mut pres, mut qui) = (-1e18, [0.0; 2]);
    for q in f {
        let (d, v) = (q[0] * p[0] + q[1] * p[1] - q[2], q[0] * r[0] + q[1] * r[1]);
        if d > pres { pres = d; qui = [q[0], q[1]]; }
        if d > -TOL { if v > -1e-12 { return None; } let k = d.max(0.0) / -v; if k > t { t = k; n = [q[0], q[1]]; } } else if v > 0.0 { fin = f64::min(fin, -d / v); }
    }
    if t < 0.0 { return if qui[0] * r[0] + qui[1] * r[1] < -1e-12 { Some((0.0, qui)) } else { None }; }
    if t <= fin && t <= 1.0 { Some((t, n)) } else { None }
}

/// Un pas parmi des salles : l'élan s'use au sol, on glisse le long des murs, on monte les marches. `solides` : ce qui barre la route en ce moment (choses, créatures).
pub fn pas_plan(c: &mut Corps, k: &Commande, r: &Reglages, plan: &Plan, solides: &[Boite], h: &dyn Fn(u16) -> f64) {
    let (s, o) = (k.lacet as f64).sin_cos();
    let (a, g) = (k.avance as f64 / 127.0, k.cote as f64 / 127.0 * r.cote);
    let v = if k.boutons & COURSE != 0 { r.course } else { r.marche };
    let l = r.largeur / 2.0;
    // le sol a pu bouger sous lui
    if let Some((f, _)) = plan.entre(c.p[0], c.p[2], l, h) { if f > c.p[1] || c.sol && c.p[1] - f <= 0.16 { c.p[1] = f; c.sol = true; } }
    if c.sol {
        c.v[0] = c.v[0] * r.frottement + (-s * a + o * g) * v * (1.0 - r.frottement);
        c.v[2] = c.v[2] * r.frottement + (o * a + s * g) * v * (1.0 - r.frottement);
        c.v[1] = 0.0;
        if a == 0.0 && g == 0.0 && c.v[0] * c.v[0] + c.v[2] * c.v[2] < 0.004 { c.v[0] = 0.0; c.v[2] = 0.0; }
    }
    let n = (((c.v[0] * c.v[0] + c.v[2] * c.v[2]).sqrt() * D / 0.12).ceil() as i32).clamp(1, 40);
    for _ in 0..n {
        let mut m = [c.v[0] * D / n as f64, c.v[2] * D / n as f64];
        if m[0] == 0.0 && m[1] == 0.0 { break; }
        for _ in 0..4 {
            let (x, z) = (c.p[0], c.p[2]); let e = l + MARGE; let mut t = 1.0; let mut qui: Option<[f64; 2]> = None;
            for i in plan.autour(x.min(x + m[0]) - e - 0.01, z.min(z + m[1]) - e - 0.01, x.max(x + m[0]) + e + 0.01, z.max(z + m[1]) + e + 0.01) {
                let q = &plan.lignes[i as usize];
                if q.derriere >= 0 && q.devant >= 0 && !q.mur {
                    let bas = plan.sol(q.devant, h).max(plan.sol(q.derriere, h)); let haut = plan.plafond(q.devant, h).min(plan.plafond(q.derriere, h));
                    if haut - bas >= r.hauteur - TOL && haut - c.p[1] >= r.hauteur - TOL && bas - c.p[1] <= r.marche_haute + TOL { continue; }
                }
                if let Some((u, w)) = entree(&facettes(q.a, q.b, e), [x, z], m) { if u < t || qui.is_none() { t = u; qui = Some(w); } }
            }
            for b in solides {
                if c.p[1] >= b.b[1] || c.p[1] + r.hauteur <= b.a[1] { continue; }
                let f = [[1.0, 0.0, b.b[0] + e], [-1.0, 0.0, e - b.a[0]], [0.0, 1.0, b.b[2] + e], [0.0, -1.0, e - b.a[2]]];
                if let Some((u, w)) = entree(&f, [x, z], m) { if u < t || qui.is_none() { t = u; qui = Some(w); } }
            }
            c.p[0] += m[0] * t; c.p[2] += m[1] * t;
            let Some(w) = qui else { break };
            m = [m[0] * (1.0 - t), m[1] * (1.0 - t)];
            let q = m[0] * w[0] + m[1] * w[1]; if q < 0.0 { m[0] -= w[0] * q; m[1] -= w[1] * q; }
            let q = c.v[0] * w[0] + c.v[2] * w[1]; if q < 0.0 { c.v[0] -= w[0] * q; c.v[2] -= w[1] * q; }
            if m[0].abs() + m[1].abs() < 1e-9 { break; }
        }
        if let Some((f, _)) = plan.entre(c.p[0], c.p[2], l, h) { if f > c.p[1] { c.p[1] = f; c.sol = true; c.v[1] = 0.0; } }
    }
    let Some((f, p)) = plan.entre(c.p[0], c.p[2], l, h) else { return };
    if c.p[1] > f + 1e-9 { c.sol = false; c.v[1] = (c.v[1] - r.gravite * D).max(-60.0); c.p[1] += c.v[1] * D; if c.p[1] <= f { c.p[1] = f; c.v[1] = 0.0; c.sol = true; } } else { c.sol = true; c.v[1] = 0.0; }
    if c.p[1] + r.hauteur > p && p - r.hauteur >= f { c.p[1] = p - r.hauteur; }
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
            if i % 40 == 0 { k = Commande { seq: i, avance: (h() % 255) as i8, cote: (h() % 255) as i8, boutons: (h() % 4) as u8, lacet: (h() % 6283) as f32 / 1000.0, ..Default::default() }; }
            pas(&mut c, &k, &r, &m, &|_| 1.5); haut = haut.max(c.p[1]); porte += (c.porte[0] != 0.0) as u32; bute += (c.v[0] == 0.0) as u32;
            if i % 40 == 0 { ks.push(json!([k.avance, k.cote, k.boutons, k.lacet])); } if i % 40 == 39 { ps.push(json!(c.p)); }
        }
        assert!(haut > 1.2 && porte > 20 && bute > 20, "le trajet passe partout : {haut} {porte} {bute}");
        let f = concat!(env!("CARGO_MANIFEST_DIR"), "/essais/pas.json"); let bo: Vec<_> = m.iter().map(|b| json!([b.a, b.b, b.h, b.dir])).collect();
        if std::env::var("NEUF").is_ok() { std::fs::write(f, json!({"boites": bo, "vitesse": 1.5, "depart": [0.0, 1.0, 0.0], "tenues": 40, "commandes": ks, "positions": ps}).to_string()).unwrap(); }
        let v: serde_json::Value = serde_json::from_str(&std::fs::read_to_string(f).unwrap()).unwrap();
        for (a, b) in v["positions"].as_array().unwrap().iter().zip(&ps) { for i in 0..3 { assert!((a[i].as_f64().unwrap() - b[i].as_f64().unwrap()).abs() < 1e-9); } }
    }
    /// Le même trajet en flottant, pour les trois langages.
    #[test] fn trajet_flotte() {
        let b = |a: [f64; 3], b: [f64; 3]| Boite { a, b, h: 0, dir: [0.0; 3] };
        let m = vec![b([-3.0, -3.0, -6.0], [3.0, -2.0, 6.0]), b([-3.0, 2.0, -6.0], [3.0, 3.0, 6.0]), b([-3.0, -2.0, -6.0], [-2.0, 2.0, 6.0]), b([2.0, -2.0, -6.0], [3.0, 2.0, 6.0]), b([-2.0, -2.0, -6.0], [2.0, 2.0, -5.0]), b([-2.0, -2.0, 5.0], [2.0, 2.0, 6.0]), b([-2.0, -2.0, 0.0], [-0.9, 2.0, 0.2]), b([0.9, -2.0, 0.0], [2.0, 2.0, 0.2])];
        let r = Reglages { largeur: 0.5, hauteur: 0.5, oeil: 0.25, marche: 1.9, course: 3.4, accel_air: 2.6, vol: true, flotte: true, ..Default::default() };
        let mut c = Corps { p: [0.0, 0.0, -2.0], ..Default::default() }; let mut x: u32 = 4321; let mut h = move || { x ^= x << 13; x ^= x >> 17; x ^= x << 5; x }; let (mut ks, mut ps) = (vec![], vec![]); let mut k = Commande::default(); let (mut avant, mut apres, mut vite, mut renvois) = (0, 0, 0.0f64, 0);
        for i in 0..24000u32 {
            if i % 40 == 0 { k = Commande { seq: i, avance: if h() % 3 == 0 { 0 } else { (h() % 255) as i8 }, cote: if h() % 2 == 0 { 0 } else { (h() % 255) as i8 }, boutons: [0, 0, 1, 2, 8, 3][(h() % 6) as usize], lacet: (h() % 6283) as f32 / 1000.0, tangage: (h() % 3000) as f32 / 1000.0 - 1.5, ..Default::default() }; }
            let v = c.v; pas(&mut c, &k, &r, &m, &|_| 0.0); assert!(c.p[0].abs() <= 1.75 + 1e-6 && c.p[1] >= -2.0 - 1e-6 && c.p[1] <= 1.5 + 1e-6 && c.p[2].abs() <= 4.75 + 1e-6, "sorti au pas {i} : {c:?}");
            if c.p[2] < 0.0 { avant += 1 } else { apres += 1 } vite = vite.max(c.v.iter().map(|x| x * x).sum::<f64>().sqrt()); renvois += (0..3).any(|i| v[i] * c.v[i] < 0.0 && c.v[i].abs() > 0.1) as u32;
            if i % 40 == 0 { ks.push(json!([k.avance, k.cote, k.boutons, k.lacet, k.tangage])); } if i % 40 == 39 { ps.push(json!(c.p)); }
        }
        assert!(avant > 500 && apres > 500 && vite > 1.2 && vite < 3.5 && renvois > 10, "il passe partout : {avant} {apres} {vite} {renvois}");
        let f = concat!(env!("CARGO_MANIFEST_DIR"), "/essais/flotte.json"); if std::env::var("NEUF").is_ok() { std::fs::write(f, json!({"boites": m.iter().map(|b| json!([b.a, b.b, 0, [0, 0, 0]])).collect::<Vec<_>>(), "reglages": [0.5, 0.5, 0.25, 1.9, 3.4, 2.6], "depart": [0.0, 0.0, -2.0], "tenues": 40, "commandes": ks, "positions": ps}).to_string()).unwrap(); }
        let v: serde_json::Value = serde_json::from_str(&std::fs::read_to_string(f).unwrap()).unwrap(); for (a, b) in v["positions"].as_array().unwrap().iter().zip(&ps) { for i in 0..3 { assert!((a[i].as_f64().unwrap() - b[i].as_f64().unwrap()).abs() < 1e-9); } }
        // lâché, il dérive longtemps puis s'arrête
        let mut c = Corps { p: [0.0, 0.0, -4.0], v: [0.0, 0.0, 1.0], ..Default::default() }; for _ in 0..60 { pas(&mut c, &Commande::default(), &r, &m, &|_| 0.0); } assert!(c.v[2] > 0.5); for _ in 0..1200 { pas(&mut c, &Commande::default(), &r, &m, &|_| 0.0); } assert!(c.v == [0.0; 3]);
    }
    /// Des salles au hasard : même fichier pour le Java. Une porte et un ascenseur y bougent.
    fn etage() -> (Plan, Vec<Boite>) {
        let p = [[0.0, 0.0], [10.0, 0.0], [14.0, 5.0], [10.0, 11.0], [0.0, 11.0], [-3.0, 6.0], [20.0, 0.0], [22.0, 9.0], [16.0, 14.0]];
        let s = |sol, plafond, h_sol, h_plafond| Salle { sol, plafond, h_sol, h_plafond }; let l = |a: usize, b: usize, devant, derriere, mur| Ligne { a: p[a], b: p[b], devant, derriere, mur };
        // devant = le côté (−dz, dx) : dans ce sens de tour, l'intérieur
        let mut v = vec![l(0, 1, 0, -1, false), l(1, 2, 0, 1, false), l(2, 3, 0, 1, false), l(3, 4, 0, -1, false), l(4, 5, 0, 2, false), l(5, 0, 0, -1, false), l(1, 6, 1, -1, false), l(6, 7, 1, -1, false), l(7, 8, 1, -1, false), l(8, 3, 1, -1, false)];
        let q = [[-3.0, 6.0], [0.0, 11.0], [-7.0, 12.0], [-9.0, 7.0]]; for i in 1..4 { v.push(Ligne { a: q[i], b: q[(i + 1) % 4], devant: 2, derriere: -1, mur: false }); }
        let t = [[3.0, 3.0], [6.0, 3.5], [5.5, 6.0], [3.5, 6.5]]; for i in 0..4 { v.push(Ligne { a: t[i], b: t[(i + 1) % 4], devant: 3, derriere: 0, mur: false }); }
        (Plan::new(vec![s(0.0, 4.0, 0, 0), s(0.5, 3.5, 1, 0), s(-0.6, 0.0, 0, 2), s(0.7, 4.0, 0, 0)], v), vec![Boite { a: [8.0, -99.0, 7.0], b: [9.0, 99.0, 8.0], h: 0, dir: [0.0; 3] }])
    }
    #[test] fn trajet_plan() {
        let r = Reglages { largeur: 1.0, hauteur: 2.1, marche: 18.0, course: 9.0, saut: 0.0, gravite: 46.0, marche_haute: 0.9, frottement: 0.944, cote: 0.8, ..Default::default() }; let (plan, solides) = etage();
        let mut c = Corps { p: [2.0, 0.0, 8.0], ..Default::default() }; let mut x: u32 = 777; let mut hz = move || { x ^= x << 13; x ^= x >> 17; x ^= x << 5; x }; let (mut ks, mut ps) = (vec![], vec![]); let mut k = Commande::default(); let mut vues = [0; 4];
        for i in 0..12000u32 { if i % 40 == 0 { k = Commande { seq: i, avance: if hz() % 8 == 0 { (hz() % 255) as i8 } else { 127 }, cote: if hz() % 3 == 0 { (hz() % 255) as i8 } else { 0 }, boutons: if hz() % 5 == 0 { 2 } else { 0 }, lacet: (hz() % 6283) as f32 / 1000.0, ..Default::default() }; }
            // aller et retour en triangle : exact dans les deux langages
            let t = (i % 600) as f64; let u = if t < 300.0 { t } else { 600.0 - t }; pas_plan(&mut c, &k, &r, &plan, &solides, &|h| if h == 1 { u / 200.0 - 0.5 } else { u / 100.0 });
            let q = plan.salle(c.p[0], c.p[2]); assert!(q >= 0, "sorti de l'étage au pas {i} : {c:?}"); vues[q as usize] += 1;
            if i % 40 == 0 { ks.push(json!([k.avance, k.cote, k.boutons, k.lacet])); } if i % 40 == 39 { ps.push(json!(c.p)); } }
        assert!(vues.iter().all(|n| *n > 100), "il passe dans toutes les salles : {vues:?}");
        let f = concat!(env!("CARGO_MANIFEST_DIR"), "/essais/plan.json"); if std::env::var("NEUF").is_ok() { std::fs::write(f, json!({"plan": en_json(&plan), "solides": [[8.0, -99.0, 7.0, 9.0, 99.0, 8.0]], "depart": [2.0, 0.0, 8.0], "tenues": 40, "commandes": ks, "positions": ps}).to_string()).unwrap(); }
        let v: serde_json::Value = serde_json::from_str(&std::fs::read_to_string(f).unwrap()).unwrap(); for (a, b) in v["positions"].as_array().unwrap().iter().zip(&ps) { for i in 0..3 { assert!((a[i].as_f64().unwrap() - b[i].as_f64().unwrap()).abs() < 1e-9); } }
    }
    #[test] fn marche_et_mur() {
        let (r, m) = (Reglages::default(), monde()); let mut c = Corps { p: [-6.5, 0.0, 0.0], ..Default::default() };
        for _ in 0..90 { pas(&mut c, &Commande { avance: 127, ..Default::default() }, &r, &m, &|_| 0.0); } assert!(c.p[1] > 1.0 && c.p[2] > 4.0, "il monte l'escalier : {:?}", c.p);
        let mut c = Corps { p: [0.0, 0.0, 0.0], ..Default::default() }; for _ in 0..200 { pas(&mut c, &Commande { cote: 127, boutons: COURSE, ..Default::default() }, &r, &m, &|_| 0.0); } assert!((c.p[0] - 3.7).abs() < 1e-6, "le mur l'arrête : {:?}", c.p);
    }
}
