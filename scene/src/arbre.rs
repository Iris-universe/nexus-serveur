//! Un monde de murs dans tous les sens : pentes, étages, eau, portes et ascenseurs qui bougent. Des plans rangés en arbre ; chaque bout de l'arbre est vide, plein ou liquide.
//! Le serveur décide avec ce calcul, le joueur le devine avec le même (Java : nexus.scene.Arbre). `essais/arbre.json` garde un trajet que les deux doivent refaire au milliardième.
use crate::pas::{Boite, Commande, Corps, Reglages, AGIR, COURSE, D, SAUT};

pub const VIDE: i32 = -1; pub const PLEIN: i32 = -2; pub const EAU: i32 = -3; pub const VASE: i32 = -4; pub const LAVE: i32 = -5;
/// À quelle distance d'un mur on s'arrête.
const MARGE: f64 = 1.0 / 1024.0;
type V = [f64; 3];

/// `plan` : (n, d), devant quand n·p ≥ d. Les suites : un autre nœud, plus loin dans la liste, ou ce qu'il y a là (VIDE, PLEIN…).
#[derive(Clone, Copy, Debug)] pub struct Noeud { pub plan: [f64; 4], pub devant: i32, pub derriere: i32 }
/// `corps` : l'arbre où se déplace un point qui a déjà la taille du voyageur ; `point` : celui des liquides, ou VIDE.
/// `h` : quatre horloges qui se suivent, sa place (x, y, z) et ce qu'il est (1 se voit, 2 barre la route) ; 0 : fixe, toujours là. `a`, `b` : sa boîte, voyageur compris.
#[derive(Clone, Copy, Debug)] pub struct Volume { pub corps: i32, pub point: i32, pub h: u16, pub a: V, pub b: V }
#[derive(Clone, Debug, Default)] pub struct Arbre { pub noeuds: Vec<Noeud>, pub volumes: Vec<Volume>, /** Du bas des pieds au point qui voyage dans l'arbre. */ pub origine: f64, pub regles: Regles }
/// Comment on court, saute et nage ; le reste est dans `Reglages` (marche, course, saut, gravite, marche_haute).
#[derive(Clone, Copy, Debug)] pub struct Regles { pub frottement: f64, pub arret: f64, pub accel: f64, pub air: f64, pub nage: f64, pub monte: f64, pub coule: f64, pub sortie: f64 }
impl Default for Regles { fn default() -> Self { Regles { frottement: 4.0, arret: 3.0, accel: 10.0, air: 1.0, nage: 0.7, monte: 3.0, coule: 1.9, sortie: 9.5 } } }
/// Une horloge : où elle en est, à quelle allure.
pub type Montres<'a> = &'a dyn Fn(u16) -> (f64, f64);

#[derive(Clone, Copy)] struct Touche { t: f64, n: V, qui: i32, dedans: bool }
struct Trajet<'a> { noeuds: &'a [Noeud], p: V, d: V, sorti: bool, dedans: bool, t: f64, n: V }
impl Trajet<'_> {
    fn suivre(&mut self, i: i32, t0: f64, t1: f64, n: V) -> bool {
        if i < 0 { if i != PLEIN { self.sorti = true; return false; } if !self.sorti { self.dedans = true; return false; } self.t = t0; self.n = n; return true; }
        let q = self.noeuds[i as usize]; let f = q.plan; let a = f[0] * self.p[0] + f[1] * self.p[1] + f[2] * self.p[2] - f[3]; let v = f[0] * self.d[0] + f[1] * self.d[1] + f[2] * self.d[2]; let (d0, d1) = (a + v * t0, a + v * t1);
        if d0 >= 0.0 && d1 >= 0.0 { return self.suivre(q.devant, t0, t1, n); } if d0 < 0.0 && d1 < 0.0 { return self.suivre(q.derriere, t0, t1, n); }
        let m = (-a / v).max(t0).min(t1); let av = d0 >= 0.0;
        if self.suivre(if av { q.devant } else { q.derriere }, t0, m, n) { return true; } self.suivre(if av { q.derriere } else { q.devant }, m, t1, if av { [f[0], f[1], f[2]] } else { [-f[0], -f[1], -f[2]] })
    }
}
fn plus(a: V, b: V, k: f64) -> V { [a[0] + b[0] * k, a[1] + b[1] * k, a[2] + b[2] * k] }
fn point(a: V, b: V) -> f64 { a[0] * b[0] + a[1] * b[1] + a[2] * b[2] }

struct Ici<'a> { m: &'a Arbre, r: &'a Reglages, solides: &'a [Boite], h: Montres<'a> }
impl Ici<'_> {
    fn ou(&self, v: &Volume) -> Option<V> { if v.h == 0 { return Some([0.0; 3]); } let e = (self.h)(v.h + 3).0; if (e as i32) & 2 == 0 { return None; } Some([(self.h)(v.h).0, (self.h)(v.h + 1).0, (self.h)(v.h + 2).0]) }
    fn allure(&self, v: &Volume) -> V { if v.h == 0 { [0.0; 3] } else { [(self.h)(v.h).1, (self.h)(v.h + 1).1, (self.h)(v.h + 2).1] } }
    /// Où s'arrête un corps qui va de p à p + d. `seul` : contre ce volume seulement (−1 : tout).
    fn aller(&self, p: V, d: V, seul: i32) -> Touche {
        let mut r = Touche { t: 1.0, n: [0.0; 3], qui: -1, dedans: false };
        for (i, v) in self.m.volumes.iter().enumerate() {
            if seul >= 0 && seul != i as i32 { continue; } let Some(o) = self.ou(v) else { continue }; let q = [p[0] - o[0], p[1] + self.m.origine - o[1], p[2] - o[2]];
            if v.h != 0 && (0..3).any(|k| q[k].max(q[k] + d[k]) < v.a[k] || q[k].min(q[k] + d[k]) > v.b[k]) { continue; }
            let mut t = Trajet { noeuds: &self.m.noeuds, p: q, d, sorti: false, dedans: false, t: 1.0, n: [0.0; 3] }; let hit = t.suivre(v.corps, 0.0, 1.0, [0.0; 3]); if t.dedans { r.dedans = true; } if hit && t.t < r.t { r.t = t.t; r.n = t.n; r.qui = i as i32; }
        }
        if seul < 0 { let l = self.r.largeur / 2.0; for b in self.solides {
            let (a, z) = ([b.a[0] - l, b.a[1] - self.r.hauteur, b.a[2] - l], [b.b[0] + l, b.b[1], b.b[2] + l]); let (mut t0, mut t1, mut n) = (-1.0f64, 1.0f64, [0.0; 3]); let mut rate = false;
            for k in 0..3 { if d[k] == 0.0 { if p[k] <= a[k] || p[k] >= z[k] { rate = true; break; } continue; } let (u, w) = ((a[k] - p[k]) / d[k], (z[k] - p[k]) / d[k]); let (u, w) = if u < w { (u, w) } else { (w, u) }; if u > t0 { t0 = u; n = [0.0; 3]; n[k] = if d[k] > 0.0 { -1.0 } else { 1.0 }; } if w < t1 { t1 = w; } }
            if rate || t0 < -1e-9 || t0 >= t1 || t0 >= r.t { continue; } r.t = t0.max(0.0); r.n = n; r.qui = -2;
        } }
        if r.qui != -1 { let v = point(d, r.n); r.t = if v < 0.0 { (r.t + MARGE / v).max(0.0) } else { 0.0 }; } r
    }
    fn coince(&self, p: V, seul: i32) -> bool { self.aller(p, [0.0; 3], seul).dedans }
    /// Ce qu'il y a en ce point : VIDE, EAU, VASE, LAVE…
    fn la(&self, p: V) -> i32 { let mut r = VIDE; for v in &self.m.volumes { if v.point < 0 { continue; } let Some(o) = self.ou(v) else { continue }; let q = plus(p, o, -1.0); let mut i = v.point; while i >= 0 { let n = &self.m.noeuds[i as usize]; i = if n.plan[0] * q[0] + n.plan[1] * q[1] + n.plan[2] * q[2] >= n.plan[3] { n.devant } else { n.derriere }; } if i <= EAU && i >= LAVE { r = i; } } r }
    /// Glisser le long de ce qu'on touche. Rend (un mur ?, le sol ?).
    fn glisser(&self, p: &mut V, v: &mut V) -> (bool, bool) {
        let (mut mur, mut sol, mut reste, avant) = (false, false, D, *v); let mut plans: Vec<V> = vec![];
        for _ in 0..4 {
            if v[0] == 0.0 && v[1] == 0.0 && v[2] == 0.0 { break; } let d = [v[0] * reste, v[1] * reste, v[2] * reste]; let t = self.aller(*p, d, -1); *p = plus(*p, d, t.t); if t.qui == -1 { break; }
            if t.n[1] > 0.7 { sol = true; } else { mur = true; } reste -= reste * t.t; plans.push(t.n); let mut bon = None;
            for a in &plans { let q = plus(*v, *a, -point(*v, *a)); if plans.iter().all(|b| std::ptr::eq(a, b) || point(q, *b) >= -1e-9) { bon = Some(q); break; } }
            match bon { Some(q) => *v = q, None if plans.len() == 2 => { let (a, b) = (plans[0], plans[1]); let c = [a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]]; let g = point(c, c); if g < 1e-12 { *v = [0.0; 3]; break; } let k = point(c, *v) / g; *v = [c[0] * k, c[1] * k, c[2] * k]; } None => { *v = [0.0; 3]; break; } }
            if point(*v, avant) <= 0.0 { *v = [0.0; 3]; break; }
        }
        (mur, sol)
    }
}
/// Ce que ce pas a rencontré : dans l'eau jusqu'où (0 à 3), de quel liquide, et l'élan qu'un mur a arrêté.
#[derive(Clone, Copy, Debug, Default)] pub struct Rencontre { pub niveau: u8, pub fluide: i32, pub bute: V, pub saute: bool }

pub fn pas_arbre(c: &mut Corps, k: &Commande, r: &Reglages, m: &Arbre, solides: &[Boite], h: Montres) -> Rencontre {
    let w = Ici { m, r, solides, h }; let g = &m.regles; let mut f = Rencontre::default();
    // ce qui bouge l'emporte ou le pousse
    for (i, v) in m.volumes.iter().enumerate() {
        if v.h == 0 || w.ou(v).is_none() { continue; } let a = w.allure(v); if a == [0.0; 3] { continue; } let i = i as i32;
        if c.sol { let t = w.aller([c.p[0], c.p[1] + r.marche_haute, c.p[2]], [0.0, -2.0 * r.marche_haute, 0.0], i); if t.qui == i && t.n[1] > 0.7 { let y = c.p[1] + r.marche_haute - 2.0 * r.marche_haute * t.t; if a[1] != 0.0 && !w.coince([c.p[0], y, c.p[2]], 0) { c.p[1] = y; } let d = [a[0] * D, 0.0, a[2] * D]; if d[0] != 0.0 || d[2] != 0.0 { let t = w.aller(c.p, d, 0); c.p = plus(c.p, d, t.t); } } }
        if w.coince(c.p, i) { let g = point(a, a).sqrt(); for j in 1..=8 { let q = plus(c.p, a, j as f64 * 0.125 / g); if !w.coince(q, i) { if !w.coince(q, 0) { c.p = q; } break; } } }
    }
    if w.coince(c.p, -1) { 'x: for j in 1..=6 { let e = j as f64 / 32.0; for d in [[0.0, e, 0.0], [e, 0.0, 0.0], [-e, 0.0, 0.0], [0.0, 0.0, e], [0.0, 0.0, -e], [0.0, -e, 0.0]] { let q = plus(c.p, d, 1.0); if !w.coince(q, -1) { c.p = q; break 'x; } } } }
    // où est-il ?
    let bas = w.la([c.p[0], c.p[1] + 1.0 / 32.0, c.p[2]]); if bas != VIDE { f.niveau = 1; f.fluide = bas; if w.la([c.p[0], c.p[1] + r.hauteur / 2.0, c.p[2]]) != VIDE { f.niveau = 2; if w.la([c.p[0], c.p[1] + r.oeil, c.p[2]]) != VIDE { f.niveau = 3; } } }
    if c.v[1] > 5.6 { c.sol = false; } else { let t = w.aller(c.p, [0.0, -1.0 / 16.0, 0.0], -1); c.sol = t.qui != -1 && t.n[1] > 0.7; }
    let (s, o) = (k.lacet as f64).sin_cos(); let (a, b) = (k.avance as f64 / 127.0, k.cote as f64 / 127.0); let vite = if k.boutons & COURSE != 0 { r.course } else { r.marche }; let nage = f.niveau >= 2;
    let mut u = if nage { let (st, ct) = (k.tangage as f64).sin_cos(); [(-s * a * ct + o * b) * vite, a * st * vite, (o * a * ct + s * b) * vite] } else { [(-s * a + o * b) * vite, 0.0, (o * a + s * b) * vite] };
    if nage && a == 0.0 && b == 0.0 && k.boutons & SAUT == 0 { u[1] = -g.coule; }
    let mut l = point(u, u).sqrt(); if l > vite { u = [u[0] * vite / l, u[1] * vite / l, u[2] * vite / l]; l = vite; } let _ = AGIR;
    if nage {
        let e = point(c.v, c.v).sqrt(); let n = if e > 0.0 { (e - D * e * g.frottement).max(0.0) } else { 0.0 }; if e > 0.0 { let q = n / e; c.v = [c.v[0] * q, c.v[1] * q, c.v[2] * q]; }
        let l = l * g.nage; let p = l - n; if l > 0.0 && p > 0.0 { let q = (g.accel * l * D).min(p); let z = point(u, u).sqrt(); c.v = plus(c.v, u, q / z); }
        if k.boutons & SAUT != 0 { c.v[1] = c.v[1].max(g.monte); }
        // un bord devant, et de la place au-dessus : il se hisse
        if f.niveau == 2 && (a > 0.0 || k.boutons & SAUT != 0) { let d = [-s * 0.3, 0.0, o * 0.3]; if w.aller(c.p, d, -1).qui != -1 { let t = w.aller(c.p, [0.0, 1.5, 0.0], -1); if t.t > 0.5 { let q = [c.p[0], c.p[1] + 1.5 * t.t, c.p[2]]; if w.aller(q, d, -1).qui == -1 { c.v[1] = g.sortie; } } } }
        c.sol = false;
    } else {
        if c.sol && k.boutons & SAUT != 0 { c.v[1] = r.saut; c.sol = false; f.saute = true; }
        if c.sol { let e = (c.v[0] * c.v[0] + c.v[2] * c.v[2]).sqrt(); if e > 0.0 { let q = (e - D * e.max(g.arret) * g.frottement).max(0.0) / e; c.v[0] *= q; c.v[2] *= q; } }
        if l > 0.0 { let d = [u[0] / l, 0.0, u[2] / l]; let but = if c.sol { l } else { l.min(g.air) }; let p = but - point(c.v, d); if p > 0.0 { c.v = plus(c.v, d, (g.accel * l * D).min(p)); } }
        if !c.sol { c.v[1] = (c.v[1] - r.gravite * D).max(-60.0); } else { c.v[1] = 0.0; }
    }
    let (p0, v0, sol0) = (c.p, c.v, c.sol); let (mur, sol) = w.glisser(&mut c.p, &mut c.v); if sol { c.sol = true; }
    if mur { f.bute = v0; if sol0 || f.niveau > 0 {
        // une marche : monter, avancer, redescendre ; gardé seulement si on va plus loin
        let (pa, va) = (c.p, c.v); let mut p = p0; let t = w.aller(p, [0.0, r.marche_haute, 0.0], -1); let m = r.marche_haute * t.t; p[1] += m; let mut v = [v0[0], 0.0, v0[2]]; w.glisser(&mut p, &mut v); let t = w.aller(p, [0.0, -m, 0.0], -1); p[1] -= m * t.t; let loin = |q: V| (q[0] - p0[0]) * (q[0] - p0[0]) + (q[2] - p0[2]) * (q[2] - p0[2]);
        if t.qui != -1 && t.n[1] > 0.7 && loin(p) > loin(pa) + 1e-12 { c.p = p; c.v = [v[0], va[1], v[2]]; c.sol = true; } } }
    if c.v[1] <= 5.6 && !nage { let t = w.aller(c.p, [0.0, -1.0 / 16.0, 0.0], -1); if t.qui != -1 && t.n[1] > 0.7 { c.p[1] -= t.t / 16.0; c.sol = true; if c.v[1] < 0.0 { c.v[1] = 0.0; } c.porte = if t.qui > 0 { w.allure(&m.volumes[t.qui as usize]) } else { [0.0; 3] }; } else { c.sol = false; c.porte = [0.0; 3]; } } else { c.sol = false; c.porte = [0.0; 3]; }
    f
}

impl Arbre {
    /// Pour préparer un niveau : jusqu'où va un voyageur de p vers p + d (0 à 1), sans ce qui bouge ; 0 s'il est déjà dans un mur.
    pub fn place(&self, r: &Reglages, p: [f64; 3], d: [f64; 3]) -> f64 { let w = Ici { m: self, r, solides: &[], h: &|_| (0.0, 0.0) }; let t = w.aller(p, d, 0); if t.dedans { 0.0 } else { t.t } }
    /// Ce qu'il y a en ce point du monde : VIDE, EAU, VASE, LAVE.
    pub fn liquide(&self, r: &Reglages, h: Montres, p: [f64; 3]) -> i32 { Ici { m: self, r, solides: &[], h }.la(p) }
    /// Des blocs convexes, chacun fait de plans tournés vers dehors et déjà grossis à la taille du voyageur.
    pub fn des_blocs(blocs: &[Vec<[f64; 4]>]) -> Vec<Noeud> { let mut n = vec![]; let mut debut = 0; for (i, b) in blocs.iter().enumerate() { let suivant = if i + 1 == blocs.len() { VIDE } else { (debut + b.len()) as i32 }; for (k, p) in b.iter().enumerate() { n.push(Noeud { plan: *p, devant: suivant, derriere: if k + 1 == b.len() { PLEIN } else { (debut + k + 1) as i32 } }); } debut += b.len(); } n }
    pub fn en_json(&self) -> serde_json::Value {
        let mut plans: Vec<[f64; 4]> = vec![]; let mut rang = std::collections::HashMap::new(); let noeuds: Vec<_> = self.noeuds.iter().map(|n| { let k = *rang.entry(n.plan.map(f64::to_bits)).or_insert_with(|| { plans.push(n.plan); plans.len() - 1 }); serde_json::json!([k, n.devant, n.derriere]) }).collect(); let g = &self.regles;
        serde_json::json!({"origine": self.origine, "plans": plans, "noeuds": noeuds, "volumes": self.volumes.iter().map(|v| serde_json::json!([v.corps, v.point, v.h, v.a[0], v.a[1], v.a[2], v.b[0], v.b[1], v.b[2]])).collect::<Vec<_>>(), "regles": [g.frottement, g.arret, g.accel, g.air, g.nage, g.monte, g.coule, g.sortie]})
    }
}

#[cfg(test)] mod essais {
    use super::*; use serde_json::json;
    fn bloc(a: V, b: V) -> Vec<[f64; 4]> { vec![[1.0, 0.0, 0.0, b[0] + 0.5], [-1.0, 0.0, 0.0, 0.5 - a[0]], [0.0, 1.0, 0.0, b[1] + 0.75], [0.0, -1.0, 0.0, 1.0 - a[1]], [0.0, 0.0, 1.0, b[2] + 0.5], [0.0, 0.0, -1.0, 0.5 - a[2]]] }
    fn monde() -> (Arbre, Reglages, Vec<Boite>) {
        let mut l = vec![bloc([-20.0, -6.0, -20.0], [4.0, 0.0, 20.0]), bloc([12.0, -6.0, -20.0], [20.0, 0.0, 20.0]), bloc([4.0, -6.0, -20.0], [12.0, -4.0, 20.0]), bloc([-21.0, -6.0, -20.0], [-20.0, 9.0, 20.0]), bloc([20.0, -6.0, -20.0], [21.0, 9.0, 20.0]), bloc([-20.0, -6.0, -21.0], [20.0, 9.0, -20.0]), bloc([-20.0, -6.0, 20.0], [20.0, 9.0, 21.0]), bloc([-10.0, 3.0, -8.0], [-2.0, 3.5, 0.0])];
        for i in 0..6 { l.push(bloc([-8.0 + i as f64 * 0.7, 0.0, 4.0], [-7.0 + i as f64 * 0.7, 0.4 * (i + 1) as f64, 8.0])); }
        // une pente douce, une trop raide
        for (z, q) in [(-16.0, 0.5f64), (10.0, 2.0)] { let g = (1.0 + q * q).sqrt(); let mut b = bloc([-16.0, 0.0, z], [-8.0, 4.0, z + 4.0]); b.push([-q / g, 1.0 / g, 0.0, (q * 16.0 + 0.75 + 0.5 * q) / g]); l.push(b); }
        let mut n = Arbre::des_blocs(&l); let corps = 0; let eau = n.len() as i32; for (p, d) in [([0.0, 1.0, 0.0, -0.4], VIDE), ([1.0, 0.0, 0.0, 12.0], VIDE)] { let k = n.len() as i32; n.push(Noeud { plan: p, devant: d, derriere: k + 1 }); } n.push(Noeud { plan: [1.0, 0.0, 0.0, 4.0], devant: EAU, derriere: VIDE });
        let haut = n.len() as i32; for mut x in Arbre::des_blocs(&[bloc([-1.5, 0.0, -1.5], [1.5, 0.5, 1.5])]) { for y in [&mut x.devant, &mut x.derriere] { if *y >= 0 { *y += haut; } } n.push(x); }
        let v = |corps, point, h| Volume { corps, point, h, a: [-2.5, -1.5, -2.5], b: [2.5, 1.75, 2.5] }; let a = Arbre { noeuds: n, volumes: vec![v(corps, eau, 0), v(haut, VIDE, 1), v(haut, VIDE, 5)], origine: 0.75, regles: Regles::default() };
        (a, Reglages { largeur: 1.0, hauteur: 1.75, oeil: 1.4375, marche: 10.0, course: 6.25, saut: 8.4375, gravite: 25.0, marche_haute: 0.5625, ..Default::default() }, vec![Boite { a: [0.0, 0.0, 10.0], b: [1.0, 1.75, 11.0], h: 0, dir: [0.0; 3] }])
    }
    /// Un ascenseur (1 à 4) et un chariot (5 à 8), en triangle : exact dans les deux langages.
    fn montres(i: u32, h: u16) -> (f64, f64) { let t = i % 480; let (u, v) = if t < 240 { (t as f64, 1.0) } else { (480.0 - t as f64, -1.0) }; match h { 1 => (-1.0, 0.0), 2 => (u / 64.0, v * 60.0 / 64.0), 3 => (0.0, 0.0), 4 | 8 => (3.0, 0.0), 5 => (-16.0 + u / 32.0, v * 60.0 / 32.0), 6 => (0.0, 0.0), 7 => (2.0, 0.0), _ => (0.0, 0.0) } }
    #[test] fn trajet_arbre() {
        let (m, r, solides) = monde(); let mut c = Corps { p: [0.0, 1.0, 0.0], ..Default::default() }; let mut x: u32 = 4242; let mut hz = move || { x ^= x << 13; x ^= x >> 17; x ^= x << 5; x }; let (mut ks, mut ps) = (vec![], vec![]); let mut k = Commande::default(); let mut vus = [0u32; 8]; let mut haut = 0.0f64;
        for i in 0..24000u32 { if i % 40 == 0 { k = Commande { seq: i, avance: if hz() % 6 == 0 { (hz() % 255) as i8 } else { 127 }, cote: if hz() % 3 == 0 { (hz() % 255) as i8 } else { 0 }, boutons: (hz() % 3 == 0) as u8 | if hz() % 5 == 0 { 2 } else { 0 }, lacet: (hz() % 6283) as f32 / 1000.0, tangage: (hz() % 2400) as f32 / 1000.0 - 1.2, vue: 0.0, heure: 0.0 }; }
            let f = pas_arbre(&mut c, &k, &r, &m, &solides, &|h| montres(i, h)); vus[f.niveau as usize] += 1; vus[4] += (c.porte[1] != 0.0) as u32; vus[5] += (c.porte[0] != 0.0) as u32; vus[6] += f.saute as u32; haut = haut.max(c.p[1]);
            assert!(c.p[1] > -4.1 && c.p[0].abs() < 20.0 && c.p[2].abs() < 20.0, "sorti du monde au pas {i} : {c:?}"); if i % 40 == 0 { ks.push(json!([k.avance, k.cote, k.boutons, k.lacet, k.tangage])); } if i % 40 == 39 { ps.push(json!(c.p)); } }
        assert!(vus[..7].iter().all(|n| *n >= 20) && haut > 2.3, "il passe partout : {vus:?} {haut}");
        let f = concat!(env!("CARGO_MANIFEST_DIR"), "/essais/arbre.json"); if std::env::var("NEUF").is_ok() { std::fs::write(f, json!({"arbre": m.en_json(), "solides": [[0.0, 0.0, 10.0, 1.0, 1.75, 11.0]], "depart": [0.0, 1.0, 0.0], "tenues": 40, "commandes": ks, "positions": ps}).to_string()).unwrap(); }
        let v: serde_json::Value = serde_json::from_str(&std::fs::read_to_string(f).unwrap()).unwrap(); for (a, b) in v["positions"].as_array().unwrap().iter().zip(&ps) { for i in 0..3 { assert!((a[i].as_f64().unwrap() - b[i].as_f64().unwrap()).abs() < 1e-9); } }
    }
    #[test] fn pentes_et_marches() {
        let (m, r, _) = monde(); let va = |p: V, lacet: f32, n: u32| { let mut c = Corps { p, ..Default::default() }; for _ in 0..n { pas_arbre(&mut c, &Commande { avance: 127, lacet, ..Default::default() }, &r, &m, &[], &|h| if h % 4 == 0 { (0.0, 0.0) } else { (0.0, 0.0) }); } c }; let est = -std::f32::consts::FRAC_PI_2;
        let c = va([-17.5, 0.0, -14.0], est, 70); assert!(c.p[1] > 1.5, "il monte la pente douce : {c:?}"); let c = va([-17.5, 0.0, 12.0], est, 70); assert!(c.p[1] < 0.8, "pas la pente raide : {c:?}"); let c = va([-10.0, 0.0, 6.0], est, 40); assert!(c.p[1] > 1.1, "il monte les marches : {c:?}");
    }
    /// Immobile : l'ascenseur le monte et le redescend, le chariot l'emmène, une paroi qui vient le pousse sans l'avaler.
    #[test] fn ce_qui_bouge_emporte() {
        let (m, r, _) = monde(); let rien = Commande::default(); let mut c = Corps { p: [-1.0, 0.51, 0.0], ..Default::default() }; for i in 0..960 { pas_arbre(&mut c, &rien, &r, &m, &[], &|h| montres(i, h)); let y = montres(i, 2).0 + 0.5; assert!((c.p[1] - y).abs() < 0.05, "sur l'ascenseur au pas {i} : {c:?}, {y}"); }
        let mut c = Corps { p: [-16.0, 0.51, 2.0], ..Default::default() }; for i in 0..960 { pas_arbre(&mut c, &rien, &r, &m, &[], &|h| montres(i, h)); assert!((c.p[0] - montres(i, 5).0).abs() < 0.2, "sur le chariot au pas {i} : {c:?}"); }
        let mut c = Corps { p: [-13.0, 0.0, 2.0], ..Default::default() }; for i in 0..240 { pas_arbre(&mut c, &rien, &r, &m, &[], &|h| montres(i, h)); assert!(c.p[0] > montres(i, 5).0 + 1.9, "poussé au pas {i} : {c:?}"); }
    }
}
