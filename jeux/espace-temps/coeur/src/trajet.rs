//! Ce qui bouge, tourne ou grandit : une forme, un début, une durée, et sa position, son angle et sa taille écrits comme des
//! FONCTIONS du temps (constante, droite, parabole, oscillation). Son idée du 31/12/2026 : sans ça, ce qui avance en biais
//! coûte un rectangle par pas, et ce qui tourne en coûte bien plus.
//!
//!  · Ce qui ne fait que se déplacer s'écrit comme avant, octet pour octet. L'angle et la taille ne coûtent qu'à celui qui les a.
//!  · Une forme peut durer : c'est un petit bout d'espace-temps dans le repère de l'objet. Ce qui n'y change pas est un long
//!    rectangle, ce qui change est corrigé là, donc un mouvement de vraie image, jamais exact, reste rangé à la case près.
//!  · La fonction peut avoir plusieurs morceaux (une « suite »). Une correction se pose par-dessus tout le reste.
//!
//! Tout ce qui tourne ou grandit est calculé en ENTIERS (virgule fixe, sinus compris) : la même case dans une page et en natif.
//! Les déplacements seuls gardent la règle d'avant : un résultat trop près d'une demi-case est refusé.
//! La recherche est dans suivre.rs (ce qui bouge exactement) et tourner.rs (le reste).

use crate::b4::{self, Arbre, Noeud, P4};

#[derive(Clone, Debug, PartialEq, Default)]
pub struct Fonction {
    /// 0 immobile, 1 droite, 2 parabole, 3 oscillation
    pub genre: u8,
    pub c: [i32; 4],
}
pub(crate) const ECHELLES: [[f64; 4]; 4] = [[1.0; 4], [64.0, 4096.0, 1.0, 1.0], [64.0, 4096.0, 262144.0, 1.0], [64.0, 64.0, 64.0, 65536.0]];
pub(crate) const NB: [usize; 4] = [1, 2, 3, 4];

impl Fonction {
    pub fn reglages(&self) -> Vec<f64> {
        (0..NB[self.genre as usize]).map(|k| self.c[k] as f64 / ECHELLES[self.genre as usize][k]).collect()
    }
    pub fn valeur(&self, i: f64) -> f64 {
        let c = self.reglages();
        match self.genre {
            0 => c[0],
            1 => c[0] + c[1] * i,
            2 => c[0] + c[1] * i + c[2] * i * i,
            _ => c[0] + c[1] * (c[3] * i).sin() + c[2] * (c[3] * i).cos(),
        }
    }
    pub(crate) fn de(genre: u8, v: &[f64]) -> Fonction {
        let mut c = [0; 4];
        for (k, x) in v.iter().enumerate() {
            c[k] = (x * ECHELLES[genre as usize][k]).round() as i32;
        }
        Fonction { genre, c }
    }
    fn exacte(&self, y: &[i32]) -> bool {
        y.iter().enumerate().all(|(i, &v)| {
            let x = self.valeur(i as f64) - v as f64;
            x > -0.499 && x < 0.499
        })
    }
    /// La plus simple qui passe exactement par ces positions, s'il y en a une.
    pub fn trouver(y: &[i32]) -> Option<Fonction> {
        let yf: Vec<f64> = y.iter().map(|&v| v as f64).collect();
        let essai = |g: u8, f: &[&dyn Fn(f64) -> f64], w: Option<f64>| {
            let mut c = moindres(&yf, f)?;
            c.extend(w);
            Some(Fonction::de(g, &c)).filter(|f| f.exacte(y))
        };
        let (un, i1, i2) = (|_: f64| 1.0, |i: f64| i, |i: f64| i * i);
        if y.iter().all(|&v| v == y[0]) {
            return Some(Fonction { genre: 0, c: [y[0], 0, 0, 0] });
        }
        if let Some(f) = essai(1, &[&un, &i1], None).or_else(|| essai(2, &[&un, &i1, &i2], None)) {
            return Some(f);
        }
        if y.len() <= 7 {
            return None;
        }
        let w = pulsation(&yf)?;
        essai(3, &[&un, &|i| (w * i).sin(), &|i| (w * i).cos()], Some(w))
    }
}

/// La pulsation de l'oscillation qui colle le mieux, s'il y en a une.
pub(crate) fn pulsation(y: &[f64]) -> Option<f64> {
        let un = |_: f64| 1.0;
        // d'abord la période qui colle le mieux, à gros pas, puis de plus en plus fin autour d'elle
        let ecart = |p: f64| {
            let w = std::f64::consts::TAU / p;
            let c = moindres(y, &[&un, &|i| (w * i).sin(), &|i| (w * i).cos()])?;
            Some(y.iter().enumerate().map(|(i, &v)| (c[0] + c[1] * (w * i as f64).sin() + c[2] * (w * i as f64).cos() - v).powi(2)).sum::<f64>())
        };
        let mieux = |l: &mut dyn Iterator<Item = f64>| l.filter_map(|p| Some((ecart(p)?, p))).min_by(|a, b| a.0.total_cmp(&b.0));
        let (mut e, mut p) = mieux(&mut (0..131).map(|k| 6.0 * 1.02f64.powi(k)))?;
        let mut pas = 0.01;
        while pas > 1e-5 && e < y.len() as f64 {
            if let Some(m) = mieux(&mut (-2..=2).map(|k| p * (1.0 + k as f64 * pas))) {
                (e, p) = m;
            }
            pas /= 2.5;
        }
        Some(std::f64::consts::TAU / p)
}

/// Les réglages qui passent au plus près (moindres carrés).
pub(crate) fn moindres(y: &[f64], f: &[&dyn Fn(f64) -> f64]) -> Option<Vec<f64>> {
    let k = f.len();
    let n = y.len();
    let mut a: Vec<Vec<f64>> = (0..k)
        .map(|r| {
            let mut l: Vec<f64> = (0..k).map(|c| (0..n).map(|i| f[r](i as f64) * f[c](i as f64)).sum()).collect();
            l.push((0..n).map(|i| f[r](i as f64) * y[i]).sum());
            l
        })
        .collect();
    for i in 0..k {
        let p = (i..k).max_by(|&x, &z| a[x][i].abs().total_cmp(&a[z][i].abs()))?;
        a.swap(i, p);
        if a[i][i].abs() < 1e-9 {
            return None;
        }
        for j in 0..k {
            if j != i {
                let r = a[j][i] / a[i][i];
                for c in i..=k {
                    a[j][c] -= r * a[i][c];
                }
            }
        }
    }
    Some((0..k).map(|i| a[i][k] / a[i][i]).collect())
}

/// Des réglages entiers → une valeur en 1/65536 (position en cases, taille) ou en 1/2^32 de tour (angle), sans un seul flottant.
#[derive(Clone, Copy, PartialEq)]
pub(crate) enum Role {
    Place,
    Angle,
    Taille,
}
impl Role {
    /// combien d'unités de réglage pour 1 (case, tour, fois) : constante et amplitudes, puis par instant, puis par instant²
    pub(crate) fn echelles(self) -> [f64; 3] {
        match self {
            Role::Place => [64.0, 4096.0, 262144.0],
            Role::Angle => [4096.0, 1048576.0, 67108864.0],
            Role::Taille => [4096.0, 1048576.0, 67108864.0],
        }
    }
}
const UN: i64 = 1 << 30;
/// sin(2π·a/2^32) en 1/2^30, exact aux quarts de tour.
pub(crate) fn sinus(a: u32) -> i64 {
    let (q, r) = (a >> 30, (a & 0x3fff_ffff) as i64);
    let u = if q & 1 == 1 { UN - r } else { r };
    let v = if u == 0 {
        0
    } else if u == UN {
        UN
    } else {
        // sin(π/2·u), série en u² : les coefficients de (π/2)^n/n! en 1/2^30
        let (c, mut s) = (u * u >> 30, -3864i64);
        for k in [172272, -5026995, 85569306, -693598668, 1686629713] {
            s = k + (s * c >> 30);
        }
        (s * u >> 30).min(UN)
    };
    if q & 2 == 2 { -v } else { v }
}
pub(crate) fn cosinus(a: u32) -> i64 {
    sinus(a.wrapping_add(1 << 30))
}
impl Fonction {
    pub(crate) fn de_role(role: Role, genre: u8, v: &[f64]) -> Fonction {
        let e = role.echelles();
        let mut c = [0; 4];
        for (k, x) in v.iter().enumerate() {
            c[k] = (x * if genre == 3 { if k == 3 { 65536.0 } else { e[0] } } else { e[k] }).round() as i32;
        }
        Fonction { genre, c }
    }
    pub(crate) fn reglages_role(&self, role: Role) -> Vec<f64> {
        let e = role.echelles();
        (0..NB[self.genre as usize]).map(|k| self.c[k] as f64 / if self.genre == 3 { if k == 3 { 65536.0 } else { e[0] } } else { e[k] }).collect()
    }
    pub(crate) fn fixe(&self, role: Role, i: u16) -> i64 {
        let (c, i) = (self.c.map(|v| v as i64), i as i64);
        // en 2^-40 près pour tous, puis ramené à l'unité du rôle
        let (h0, h1, h2, bas) = match role {
            Role::Place => (34, 28, 22, 24),
            Role::Angle => (28, 20, 14, 8),
            Role::Taille => (28, 20, 14, 24),
        };
        let v = |x: i64, h: u32| (x as i128) << h;
        let t = match self.genre {
            0 => v(c[0], h0),
            1 => v(c[0], h0) + v(c[1] * i, h1),
            2 => v(c[0], h0) + v(c[1] * i, h1) + ((c[2] as i128 * (i * i) as i128) << h2),
            _ => {
                // la pulsation est en 1/65536 radian par instant : 2^32 / (2π·65536) = 10430,3783…
                let p = ((c[3] as i128 * i as i128 * 44798133900177) >> 32) as u32;
                v(c[0], h0) + ((c[1] as i128 * sinus(p) as i128 + c[2] as i128 * cosinus(p) as i128) << h0 >> 30)
            }
        };
        (t >> bas) as i64
    }
}

/// Ce qui tourne ou grandit : autour d'un axe (0 largeur, 1 hauteur, 2 profondeur) et d'un point de la forme. La position du
/// trajet est alors celle de ce point.
#[derive(Clone, Debug, PartialEq, Default)]
pub struct Tour {
    pub axe: u8,
    /// en tours
    pub angle: Fonction,
    /// 1 = une case de la forme fait une case du monde
    pub taille: Fonction,
    /// en demi-cases de la forme ; None = son milieu
    pub centre: Option<[i32; 3]>,
}

/// L'objet à un instant : de quoi passer d'une case du monde à une case de la forme. Le tout en entiers.
#[derive(Clone, Copy)]
pub(crate) struct Pose {
    /// le point autour duquel ça tourne : dans le monde, et dans la forme (1/65536 de case)
    pub w: [i64; 3],
    pub c: [i64; 3],
    pub axe: usize,
    /// cos, sin et 1, divisés par la taille (1/2^24)
    pub m: [i64; 3],
    pub s: i64,
}
impl Pose {
    pub(crate) fn neuve(w: [i64; 3], angle: u32, s: i64, axe: u8, c: [i64; 3]) -> Pose {
        let s = s.clamp(1 << 10, 1 << 22);
        Pose { w, c, axe: axe as usize % 3, m: [(cosinus(angle) << 10) / s, (sinus(angle) << 10) / s, (UN << 10) / s], s }
    }
    /// une rangée de cases : où tombe la première (1/2^40 de case), et de combien on avance à chaque case
    #[inline]
    pub(crate) fn rangee(&self, p: [i32; 3]) -> ([i64; 3], [i64; 3]) {
        let f = |d: [i64; 3]| {
            let (u, v, a) = ((self.axe + 1) % 3, (self.axe + 2) % 3, self.axe);
            let mut o = [0; 3];
            o[u] = d[u] * self.m[0] + d[v] * self.m[1];
            o[v] = d[v] * self.m[0] - d[u] * self.m[1];
            o[a] = d[a] * self.m[2];
            o
        };
        let o = f(std::array::from_fn(|k| ((p[k] as i64) << 16) + 32768 - self.w[k]));
        (std::array::from_fn(|k| o[k] + (self.c[k] << 24)), f([65536, 0, 0]))
    }
    /// la boîte du monde (coupée à d) qui contient la forme de taille l
    pub(crate) fn boite(&self, l: &P4, d: &P4) -> ([i32; 3], [i32; 3]) {
        let e: [i64; 3] = std::array::from_fn(|k| ((self.c[k].abs().max((((l[k] as i64) << 16) - self.c[k]).abs()) as i128 * self.s as i128) >> 16) as i64);
        let (u, v) = ((self.axe + 1) % 3, (self.axe + 2) % 3);
        // le rond qui la contient dans le plan où elle tourne ; plus juste aux quarts de tour, mais une boîte trop grande ne change rien
        let r = if self.m[1] == 0 { [e[u], e[v]] } else if self.m[0] == 0 { [e[v], e[u]] } else { [(e[u] + e[v]).min(((e[u] as i128 * e[u] as i128 + e[v] as i128 * e[v] as i128) as f64).sqrt() as i64 + 65536); 2] };
        let mut r3 = e;
        (r3[u], r3[v]) = (r[0], r[1]);
        let b = |k: usize, x: i64| (x >> 16).clamp(0, d[k] as i64) as i32;
        (std::array::from_fn(|k| b(k, self.w[k] - r3[k])), std::array::from_fn(|k| b(k, self.w[k] + r3[k] + 65536 + 65535)))
    }
}

#[derive(Clone, Debug, PartialEq, Default)]
pub struct Trajet {
    pub forme: u32,
    pub debut: u16,
    pub duree: u16,
    pub f: [Fonction; 3],
    pub tour: Option<Tour>,
    /// continue le trajet d'avant : même forme, une autre fonction
    pub suite: bool,
    /// une correction : posée après tout le reste
    pub dessus: bool,
    /// l'instant de la forme à son début (0, sauf pour une suite)
    pub t0: u16,
}
impl Trajet {
    /// Où est l'objet, `i` instants après son début (s'il ne tourne pas).
    pub fn place(&self, i: u16) -> [i32; 3] {
        std::array::from_fn(|k| self.f[k].valeur(i as f64).round() as i32)
    }
    pub(crate) fn pose(&self, r: &Tour, l: &P4, i: u16) -> Pose {
        let c = r.centre.unwrap_or([l[0] as i32, l[1] as i32, l[2] as i32]).map(|v| (v as i64) << 15);
        let w = std::array::from_fn(|k| self.f[k].fixe(Role::Place, i).clamp(-(1 << 34), 1 << 34));
        Pose::neuve(w, r.angle.fixe(Role::Angle, i) as u32, r.taille.fixe(Role::Taille, i), r.axe, c)
    }
}

#[derive(Clone, Debug, Default)]
pub struct Trajets {
    /// une forme = un petit arbre ; son vide est transparent, VIDE_OPAQUE efface
    pub formes: Vec<Arbre>,
    pub l: Vec<Trajet>,
}
/// Dans une correction : « ici, c'est vide » (le vide simple d'une forme laisse voir le fond).
pub const VIDE_OPAQUE: u8 = b4::DEDUIT;
const TOURNE: u8 = 64;
const SUITE: u8 = 128;

impl Trajets {
    /// Combien de rectangles en tout (les pleins de chaque forme, une fois par objet).
    pub fn rectangles(&self) -> u32 {
        self.l.iter().filter(|t| !t.suite).map(|t| pleins(&self.formes[t.forme as usize]).count() as u32).sum()
    }

    /// Pose tout ce qui bouge par-dessus le fond ; `g` est la boîte de taille `d` posée en `ou` dans le monde.
    pub fn peindre_en(&self, g: &mut [u8], d: &P4, ou: [i32; 4]) {
        let mut cases: Vec<Option<Vec<u8>>> = vec![None; self.formes.len()];
        for passe in [false, true] {
            for t in self.l.iter().filter(|t| t.dessus == passe) {
                let a = &self.formes[t.forme as usize];
                let l = a.d();
                let (de, a_) = ((ou[3] - t.debut as i32).max(0), (ou[3] + d[3] as i32 - t.debut as i32).min(t.duree as i32));
                if let Some(r) = &t.tour {
                    let c = cases[t.forme as usize].get_or_insert_with(|| a.en_cases());
                    for i in de..a_ {
                        let mut p = t.pose(r, &l, i as u16);
                        for k in 0..3 {
                            p.w[k] -= (ou[k] as i64) << 16;
                        }
                        peindre_pose(g, d, (t.debut as i32 + i - ou[3]) as usize, &p, c, &l, if l[3] > 1 { t.t0 as usize + i as usize } else { 0 });
                    }
                    continue;
                }
                if l[3] > 1 {
                    // une forme qui dure : chacun de ses rectangles suit la fonction pendant sa propre durée
                    for f in pleins(a) {
                        let (x, y) = (f.p[3] as i32 - t.t0 as i32, f.q[3] as i32 - t.t0 as i32);
                        for i in x.max(de)..y.min(a_) {
                            poser(g, d, f, t, i, ou);
                        }
                    }
                } else {
                    for i in de..a_ {
                        for f in pleins(a) {
                            poser(g, d, f, t, i, ou);
                        }
                    }
                }
            }
        }
        fn poser(g: &mut [u8], d: &P4, f: &Noeud, t: &Trajet, i: i32, ou: [i32; 4]) {
            let p = t.place(i as u16);
            let o = t.debut as i32 + i - ou[3];
            let b = |c: &P4, e: i32| std::array::from_fn(|k| if k < 3 { c[k] as i32 + p[k] - ou[k] } else { o + e });
            let (a, b) = (b(&f.p, 0), b(&f.q, 1));
            if f.m == b4::INCONNU && !t.dessus {
                cacher(g, d, a, b);
            } else {
                b4::peindre_boite(g, d, a, b, if f.m == VIDE_OPAQUE { 0 } else { f.m });
            }
        }
    }
    /// Ce que chaque objet qui se déplace pose sur le fond, instant par instant : `f(position, tailles, étiquette dessous, étiquette posée)`.
    /// Ce qui tourne et les corrections n'y sont pas.
    pub fn couvrir(&self, fond: &Arbre, f: &mut dyn FnMut(P4, P4, u8, u8)) {
        fn chercher(a: &Arbre, i: u32, p: &P4, q: &P4, f: &mut dyn FnMut(P4, P4, u8)) {
            let n = &a.n[i as usize];
            if (0..4).any(|k| n.q[k] <= p[k] || q[k] <= n.p[k]) {
                return;
            }
            if n.axe == 4 {
                let u: P4 = std::array::from_fn(|k| n.p[k].max(p[k]));
                return f(u, std::array::from_fn(|k| n.q[k].min(q[k]) - u[k]), n.m);
            }
            chercher(a, n.a, p, q, f);
            chercher(a, n.b, p, q, f);
        }
        let d = fond.d();
        for t in self.l.iter().filter(|t| !t.dessus && t.tour.is_none()) {
            let a = &self.formes[t.forme as usize];
            let dure = a.d()[3] > 1;
            for n in pleins(a) {
                let (de, a_) = if dure { ((n.p[3] as i32 - t.t0 as i32).max(0), (n.q[3] as i32 - t.t0 as i32).min(t.duree as i32)) } else { (0, t.duree as i32) };
                for i in de..a_ {
                    let w = t.place(i as u16);
                    let o = t.debut as i32 + i;
                    let b = |c: &P4, e: i32| -> P4 { std::array::from_fn(|k| if k < 3 { (c[k] as i32 + w[k]).clamp(0, d[k] as i32) } else { (o + e).clamp(0, d[3] as i32) } as u16) };
                    let (p, q) = (b(&n.p, 0), b(&n.q, 1));
                    if (0..4).all(|k| p[k] < q[k]) {
                        chercher(fond, 0, &p, &q, &mut |p, l, m| f(p, l, m, if n.m == b4::INCONNU { cache(m) } else if n.m == VIDE_OPAQUE { 0 } else { n.m }));
                    }
                }
            }
        }
    }
    /// La boîte de la tranche de temps [a, b[ où ces trajets posent quelque chose, coupée à [p, p + l[ ; None s'ils n'y passent pas.
    pub fn touche(&self, a: i32, b: i32, p: [i32; 3], l: [i32; 3]) -> Option<([i32; 3], [i32; 3])> {
        let mut r: Option<([i32; 3], [i32; 3])> = None;
        for t in &self.l {
            let d = self.formes[t.forme as usize].d();
            for i in (a - t.debut as i32).max(0)..(b - t.debut as i32).min(t.duree as i32) {
                let (u, v) = if let Some(x) = &t.tour {
                    t.pose(x, &d, i as u16).boite(&d, &[u16::MAX; 4])
                } else {
                    let q = t.place(i as u16);
                    (q, std::array::from_fn(|k| q[k] + d[k] as i32))
                };
                let u: [i32; 3] = std::array::from_fn(|k| u[k].max(p[k]));
                let v: [i32; 3] = std::array::from_fn(|k| v[k].min(p[k] + l[k]));
                if (0..3).all(|k| u[k] < v[k]) {
                    r = Some(r.map_or((u, v), |(x, y)| (std::array::from_fn(|k| x[k].min(u[k])), std::array::from_fn(|k| y[k].max(v[k])))));
                }
            }
        }
        r
    }
    pub fn peindre(&self, g: &mut [u8], d: &P4) {
        self.peindre_en(g, d, [0; 4]);
    }

    pub fn ecrire(&self) -> Vec<u8> {
        let mut o = Vec::new();
        if self.l.is_empty() {
            return o;
        }
        b4::varint(&mut o, self.formes.len() as u32);
        for f in &self.formes {
            let d = f.d();
            // une forme qui dure commence par un 0, puis sa durée après ses trois côtés
            if d[3] > 1 {
                o.push(0);
            }
            for v in &d[..if d[3] > 1 { 4 } else { 3 }] {
                b4::varint(&mut o, *v as u32);
            }
            let c = b4::corps(f, 2);
            b4::varint(&mut o, c.len() as u32);
            o.extend(c);
        }
        b4::varint(&mut o, self.l.len() as u32);
        let mut avant = 0;
        for t in self.ranges() {
            let plus = t.tour.is_some() || t.dessus;
            o.push(t.f[0].genre | t.f[1].genre << 2 | t.f[2].genre << 4 | if plus { TOURNE } else { 0 } | if t.suite { SUITE } else { 0 });
            if plus {
                // axe, genre de l'angle, genre de la taille, un centre à lui, une correction
                let r = t.tour.clone().unwrap_or(Tour { axe: 3, ..Default::default() });
                o.push(r.axe | r.angle.genre << 2 | r.taille.genre << 4 | (r.centre.is_some() as u8) << 6 | (t.dessus as u8) << 7);
            }
            if !t.suite {
                b4::varint(&mut o, t.forme);
                b4::varint(&mut o, (t.debut - avant) as u32);
                avant = t.debut;
            }
            b4::varint(&mut o, t.duree as u32);
            let mut ecrit = |f: &Fonction| f.c[..NB[f.genre as usize]].iter().for_each(|v| b4::varint(&mut o, b4::zigzag(*v)));
            t.f.iter().for_each(&mut ecrit);
            if let Some(r) = &t.tour {
                ecrit(&r.angle);
                ecrit(&r.taille);
                r.centre.iter().flatten().for_each(|v| b4::varint(&mut o, b4::zigzag(*v)));
            }
        }
        o
    }
    /// Rangés par début (on n'écrit que l'écart), chaque suite derrière ce qu'elle continue. C'est aussi l'ordre où on les pose.
    pub(crate) fn ranges(&self) -> Vec<&Trajet> {
        let mut l: Vec<(u16, &Trajet)> = Vec::new();
        for t in &self.l {
            l.push((if t.suite { l.last().map_or(t.debut, |x| x.0) } else { t.debut }, t));
        }
        l.sort_by_key(|x| x.0);
        l.into_iter().map(|x| x.1).collect()
    }
    pub(crate) fn ranger(&mut self) {
        self.l = self.ranges().into_iter().cloned().collect();
    }

    pub fn lire(o: &[u8]) -> Result<Trajets, &'static str> {
        const ABIME: &str = "trajets abîmés";
        let mut i = 0;
        let mut r = Trajets::default();
        let n = b4::lire_varint(o, &mut i)?;
        let cote = |v: u32, max: u16| u16::try_from(v).ok().filter(|v| (1..=max).contains(v)).ok_or(ABIME);
        for _ in 0..n {
            let mut d = [1u16; 4];
            let v = b4::lire_varint(o, &mut i)?;
            if v == 0 {
                for v in &mut d {
                    *v = cote(b4::lire_varint(o, &mut i)?, b4::COTE_MAX as u16)?;
                }
            } else {
                d[0] = cote(v, 256)?;
                d[1] = cote(b4::lire_varint(o, &mut i)?, 256)?;
                d[2] = cote(b4::lire_varint(o, &mut i)?, 256)?;
            }
            let l = b4::lire_varint(o, &mut i)? as usize;
            r.formes.push(b4::lire_corps(o.get(i..i.checked_add(l).ok_or(ABIME)?).ok_or(ABIME)?, d, 2)?);
            i += l;
        }
        let (n, mut avant) = (b4::lire_varint(o, &mut i)?, 0u32);
        let octet = |i: &mut usize| {
            *i += 1;
            o.get(*i - 1).copied().ok_or(ABIME)
        };
        for _ in 0..n {
            let g = octet(&mut i)?;
            let e = if g & TOURNE != 0 { Some(octet(&mut i)?) } else { None };
            let (forme, debut, t0) = if g & SUITE != 0 {
                let t = r.l.last().ok_or(ABIME)?;
                (t.forme, t.debut as u32 + t.duree as u32, t.t0 as u32 + t.duree as u32)
            } else {
                let (f, e) = (b4::lire_varint(o, &mut i)?, b4::lire_varint(o, &mut i)?);
                avant = avant.checked_add(e).ok_or(ABIME)?;
                (f, avant, 0)
            };
            let duree = b4::lire_varint(o, &mut i)?;
            let l = r.formes.get(forme as usize).ok_or(ABIME)?.d();
            if debut + duree.min(4096) > 4096 || duree > 4096 || (l[3] > 1 && t0 + duree > l[3] as u32) {
                return Err(ABIME);
            }
            let fonction = |genre: u8, i: &mut usize| -> Result<Fonction, &'static str> {
                let mut f = Fonction { genre, c: [0; 4] };
                for c in 0..NB[genre as usize] {
                    f.c[c] = b4::dezigzag(b4::lire_varint(o, i)?);
                }
                Ok(f)
            };
            let f = [fonction(g & 3, &mut i)?, fonction(g >> 2 & 3, &mut i)?, fonction(g >> 4 & 3, &mut i)?];
            let tour = match e {
                Some(e) if e & 3 < 3 => {
                    if b4::cases(&l) > b4::CASES_MAX {
                        return Err(ABIME);
                    }
                    let (angle, taille) = (fonction(e >> 2 & 3, &mut i)?, fonction(e >> 4 & 3, &mut i)?);
                    let mut centre = None;
                    if e & 64 != 0 {
                        let mut c = [0; 3];
                        for v in &mut c {
                            *v = b4::dezigzag(b4::lire_varint(o, &mut i)?).clamp(-20000, 20000);
                        }
                        centre = Some(c);
                    }
                    Some(Tour { axe: e & 3, angle, taille, centre })
                }
                _ => None,
            };
            r.l.push(Trajet { forme, debut: debut as u16, duree: duree as u16, f, tour, suite: g & SUITE != 0, dessus: e.is_some_and(|e| e & 128 != 0), t0: t0 as u16 });
        }
        Ok(r)
    }
}

/// Une ombre d'ignorance passe devant : la matière du fond n'est plus vue, elle est déduite ; le vide devient inconnu.
fn cache(v: u8) -> u8 {
    if (1..b4::DEDUIT).contains(&v) { v + b4::DEDUIT } else if v == 0 { b4::INCONNU } else { v }
}
fn cacher(g: &mut [u8], d: &P4, a: [i32; 4], b: [i32; 4]) {
    let a: [usize; 4] = std::array::from_fn(|k| a[k].max(0) as usize);
    let b: [usize; 4] = std::array::from_fn(|k| b[k].clamp(0, d[k] as i32) as usize);
    let [x, y, z, _] = d.map(|v| v as usize);
    for t in a[3]..b[3] {
        for c in a[2]..b[2] {
            for r in a[1]..b[1] {
                let o = x * (r + y * (c + z * t));
                (a[0]..b[0]).for_each(|i| g[o + i] = cache(g[o + i]));
            }
        }
    }
}

/// Pose un instant d'une forme qui tourne : chaque case du monde demande à la forme ce qu'il y a en son milieu.
pub(crate) fn peindre_pose(g: &mut [u8], d: &P4, t: usize, p: &Pose, c: &[u8], l: &P4, tf: usize) {
    let (a, b) = p.boite(l, d);
    let [x, y, z, _] = d.map(|v| v as usize);
    let [lx, ly, lz, _] = l.map(|v| v as i64);
    let base = tf * (lx * ly * lz) as usize;
    for k in a[2]..b[2] {
        for j in a[1]..b[1] {
            let o = x * (j as usize + y * (k as usize + z * t));
            let (mut q, pas) = p.rangee([a[0], j, k]);
            for i in a[0]..b[0] {
                let v = [q[0] >> 40, q[1] >> 40, q[2] >> 40];
                if v[0] >= 0 && v[1] >= 0 && v[2] >= 0 && v[0] < lx && v[1] < ly && v[2] < lz {
                    let m = c[base + (v[0] + lx * (v[1] + ly * v[2])) as usize];
                    if m != 0 {
                        let v = &mut g[o + i as usize];
                        *v = if m == VIDE_OPAQUE { 0 } else if m == b4::INCONNU { cache(*v) } else { m };
                    }
                }
                (0..3).for_each(|k| q[k] += pas[k]);
            }
        }
    }
}

/// Les rectangles pleins d'une forme.
pub fn pleins(a: &Arbre) -> impl Iterator<Item = &Noeud> {
    a.feuilles().filter(|f| f.m != 0)
}
