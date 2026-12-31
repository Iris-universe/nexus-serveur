//! Le format .b4 : un bout d'espace-temps = des rectangles 4D (4 positions x y z t, 4 tailles, une matière, un état).
//!
//! Un arbre coupe la boîte en deux, toujours là où ça sépare le mieux les matières. Le même arbre donne tous les niveaux
//! de détail : garder N rectangles = ne faire que les N-1 coupes les plus utiles. Tout ouvert, c'est exact à la case près.
//!
//! Version 1 : 16 matières, 128 cases par côté. Portée de `page/bout.js`, octet pour octet (banc croisé : tests/croise.rs).
//! Version 2 : 64 couleurs, trois états (vu, déduit, inconnu), 4096 cases par côté, et une fiche qui dit OÙ (repère, ancre),
//! QUAND, à quelle ÉCHELLE (de l'univers au centimètre) et D'APRÈS QUOI (source, confiance). Un champ de fiche inconnu est
//! gardé et réécrit tel quel : une version future peut en ajouter sans casser celle-ci. Ce qui bouge peut être écrit comme une
//! fonction du temps, dans un champ de la fiche (trajet.rs).

/// Ce que porte une case : 0 = vide VU ; 1..=63 = une matière VUE ; 64 + m = la même matière, DÉDUITE ; 128 = INCONNU.
pub const VIDE: u8 = 0;
pub const DEDUIT: u8 = 64;
pub const INCONNU: u8 = 128;
const M: usize = 129;
pub const COTE_MAX: usize = 4096;
/// Au-delà, on ne pose jamais les cases une par une (l'arbre, lui, n'a pas cette limite).
pub const CASES_MAX: usize = 24_000_000;
const PROFONDEUR_MAX: usize = 1500;

pub type P4 = [u16; 4];
pub const POIDS_V1: [u8; 16] = [1, 2, 2, 2, 2, 5, 4, 4, 3, 4, 4, 8, 14, 2, 12, 12];
pub const COULEURS_V1: [u32; 16] = [
    0x000000, 0x6fae4a, 0x7a5a3c, 0x3f8fd6, 0x8d94a1, 0x8a5a34, 0x3f8a3c, 0xe0822e, 0xeef4fb, 0xecdcb8, 0xb8473d, 0xffd766, 0xff4d5e,
    0xe2cc8f, 0xf4f1ea, 0xff9a2e,
];

pub fn cases(d: &P4) -> usize {
    d.iter().map(|&v| v as usize).product()
}

/// Le poids de chaque étiquette : il ne change que l'ordre des coupes, jamais le contenu.
#[derive(Clone)]
pub struct Poids(pub [f64; M]);
impl Poids {
    pub fn v1(p: &[u8]) -> Poids {
        let mut o = [1.0; M];
        for (i, &v) in p.iter().take(16).enumerate() {
            o[i] = v as f64;
        }
        Poids(o)
    }
    pub fn de(p: Option<&[u8]>) -> Poids {
        let mut o = [3.0; M];
        o[0] = 1.0;
        for (i, &v) in p.unwrap_or(&[]).iter().take(64).enumerate() {
            o[i] = v.max(1) as f64;
        }
        for m in 0..64 {
            o[64 + m] = o[m];
        }
        o[INCONNU as usize] = 1.0;
        Poids(o)
    }
}

pub const NUL: u32 = u32::MAX;
#[derive(Clone, Copy, Debug)]
pub struct Noeud {
    pub p: P4,
    pub q: P4,
    /// 4 = feuille
    pub axe: u8,
    pub coupe: u16,
    pub a: u32,
    pub b: u32,
    /// la matière (feuille), ou la plus lourde du dedans (si on n'ouvre pas ce nœud)
    pub m: u8,
    pub g: f64,
    pub rang: u32,
}
impl Noeud {
    fn feuille(p: P4, q: P4, m: u8) -> Noeud {
        Noeud { p, q, axe: 4, coupe: 0, a: NUL, b: NUL, m, g: 0.0, rang: NUL }
    }
    pub fn taille(&self) -> u64 {
        (0..4).map(|k| (self.q[k] - self.p[k]) as u64).product()
    }
}

/// Un arbre rangé parent d'abord, puis tout « a », puis tout « b » : les enfants sont toujours après leur parent.
#[derive(Clone, Default, Debug)]
pub struct Arbre {
    pub n: Vec<Noeud>,
    /// nombre de rectangles quand tout est ouvert
    pub total: u32,
}

fn gini(h: &[u32], w: &[f64]) -> f64 {
    let (mut s, mut c) = (0.0, 0.0);
    for (v, p) in h.iter().zip(w) {
        let v = *v as f64 * p;
        s += v;
        c += v * v;
    }
    if s != 0.0 { s - c / s } else { 0.0 }
}

struct Chantier<'a> {
    g: &'a [u8],
    d: [usize; 4],
    w: &'a Poids,
    temps: f64,
}
#[derive(Default)]
struct Brouillon {
    h: Vec<u32>,
    a: Vec<u32>,
    b: Vec<u32>,
}

impl Chantier<'_> {
    fn noeud(&self, p: P4, q: P4, o: &mut Vec<Noeud>, br: &mut Brouillon, fils: u32) -> u32 {
        let l: [usize; 4] = std::array::from_fn(|k| (q[k] - p[k]) as usize);
        let [x, y, z, _] = self.d;
        let debut = |a: usize, b: usize, c: usize| p[0] as usize + x * (p[1] as usize + a + y * (p[2] as usize + b + z * (p[3] as usize + c)));
        // quelles matières ? (la plupart des petites boîtes n'en ont qu'une)
        let premier = self.g[debut(0, 0, 0)];
        let mut vues = [false; M];
        let mut une = true;
        for t in 0..l[3] {
            for c in 0..l[2] {
                for b in 0..l[1] {
                    let i = debut(b, c, t);
                    let ligne = &self.g[i..i + l[0]];
                    if une && ligne.iter().all(|&m| m == premier) {
                        continue;
                    }
                    une = false;
                    for &m in ligne {
                        vues[m as usize] = true;
                    }
                }
            }
        }
        let ici = o.len() as u32;
        o.push(Noeud::feuille(p, q, premier));
        if une {
            return ici;
        }
        vues[premier as usize] = true;
        let mut num = [0u8; M];
        let (mut noms, mut w) = (Vec::with_capacity(8), Vec::with_capacity(8));
        for m in 0..M {
            if vues[m] {
                num[m] = noms.len() as u8;
                noms.push(m as u8);
                w.push(self.w.0[m]);
            }
        }
        let n = noms.len();
        let dec = [0, l[0] * n, (l[0] + l[1]) * n, (l[0] + l[1] + l[2]) * n];
        br.h.clear();
        br.h.resize((l[0] + l[1] + l[2] + l[3]) * n, 0);
        let mut ligne = [0u32; M];
        for t in 0..l[3] {
            for c in 0..l[2] {
                for b in 0..l[1] {
                    let i = debut(b, c, t);
                    ligne[..n].fill(0);
                    for (a, &m) in self.g[i..i + l[0]].iter().enumerate() {
                        let m = num[m as usize] as usize;
                        br.h[a * n + m] += 1;
                        ligne[m] += 1;
                    }
                    for (m, &v) in ligne[..n].iter().enumerate() {
                        if v > 0 {
                            br.h[dec[1] + b * n + m] += v;
                            br.h[dec[2] + c * n + m] += v;
                            br.h[dec[3] + t * n + m] += v;
                        }
                    }
                }
            }
        }
        let mut h = vec![0u32; n];
        for (i, v) in br.h[..l[0] * n].iter().enumerate() {
            h[i % n] += v;
        }
        let g = gini(&h, &w);
        let (mut mieux, mut axe, mut coupe) = (f64::INFINITY, 4u8, 0u16);
        for k in 0..4 {
            br.a.clear();
            br.a.resize(n, 0);
            br.b.clear();
            br.b.extend_from_slice(&h);
            for c in 1..l[k] {
                for m in 0..n {
                    let v = br.h[dec[k] + (c - 1) * n + m];
                    br.a[m] += v;
                    br.b[m] -= v;
                }
                let e = -(g - gini(&br.a, &w) - gini(&br.b, &w)) * (if k == 3 { self.temps } else { 1.0 })
                    + 1e-6 * g * (c as f64 / l[k] as f64 - 0.5).abs();
                if e < mieux {
                    (mieux, axe, coupe) = (e, k as u8, p[k] + c as u16);
                }
            }
        }
        let (mut qa, mut pb) = (q, p);
        qa[axe as usize] = coupe;
        pb[axe as usize] = coupe;
        let (a, b);
        #[cfg(not(target_arch = "wasm32"))]
        if fils > 1 {
            let (mut oa, mut ob) = (Vec::new(), Vec::new());
            std::thread::scope(|s| {
                let f = std::thread::Builder::new().stack_size(64 << 20);
                let j = f.spawn_scoped(s, || { self.noeud(p, qa, &mut oa, &mut Brouillon::default(), fils / 2); }).unwrap();
                self.noeud(pb, q, &mut ob, br, fils - fils / 2);
                j.join().unwrap();
            });
            a = o.len() as u32;
            greffer_brut(o, &oa);
            b = o.len() as u32;
            greffer_brut(o, &ob);
        } else {
            a = self.noeud(p, qa, o, br, 1);
            b = self.noeud(pb, q, o, br, 1);
        }
        #[cfg(target_arch = "wasm32")]
        {
            a = self.noeud(p, qa, o, br, fils);
            b = self.noeud(pb, q, o, br, fils);
        }
        let i = &mut o[ici as usize];
        (i.axe, i.coupe, i.a, i.b) = (axe, coupe, a, b);
        ici
    }
}
#[cfg(not(target_arch = "wasm32"))]
fn greffer_brut(o: &mut Vec<Noeud>, s: &[Noeud]) {
    let d = o.len() as u32;
    o.extend(s.iter().map(|n| if n.axe < 4 { Noeud { a: n.a + d, b: n.b + d, ..*n } } else { *n }));
}

/// `g` : une étiquette par case, rangée x + X*(y + Y*(z + Z*t)). `temps` < 1 : couper le temps doit rapporter plus que couper l'espace.
pub fn construire(g: &[u8], d: &P4, w: &Poids, temps: f64, fils: u32) -> Arbre {
    assert_eq!(g.len(), cases(d));
    let c = Chantier { g, d: d.map(|v| v as usize), w, temps };
    let mut n = Vec::new();
    c.noeud([0; 4], *d, &mut n, &mut Brouillon::default(), fils);
    let mut a = Arbre { n, total: 0 };
    a.ordonner(w);
    a
}

/// La coupe gloutonne se fait piéger par ce qui clignote : plusieurs essais, on garde l'arbre le plus léger.
pub fn au_mieux(g: &[u8], d: &P4, w: &Poids, essais: &[f64], v: u8) -> Arbre {
    let mut mieux: Option<(usize, Arbre)> = None;
    for &k in essais {
        let a = construire(g, d, w, k, 1);
        let n = corps(&a.tailler(u32::MAX), v).len();
        if mieux.as_ref().is_none_or(|m| n < m.0) {
            mieux = Some((n, a));
        }
    }
    mieux.unwrap().1
}

impl Arbre {
    pub fn d(&self) -> P4 {
        self.n[0].q
    }

    /// Le poids de chaque nœud, sa matière principale, et le rang de chaque coupe : la plus utile d'abord.
    pub fn ordonner(&mut self, w: &Poids) {
        let mut pile: Vec<Vec<u32>> = Vec::new();
        let mut libres: Vec<Vec<u32>> = Vec::new();
        for i in (0..self.n.len()).rev() {
            let n = &mut self.n[i];
            if n.axe == 4 {
                let mut h = libres.pop().unwrap_or_else(|| vec![0; M]);
                h.fill(0);
                h[n.m as usize] = n.taille().min(u32::MAX as u64) as u32;
                n.g = 0.0;
                pile.push(h);
            } else {
                let mut a = pile.pop().unwrap();
                let b = pile.pop().unwrap();
                for (x, y) in a.iter_mut().zip(&b) {
                    *x = x.saturating_add(*y);
                }
                n.g = gini(&a, &w.0);
                if n.g < 1e-9 {
                    n.g = 0.0;
                }
                let (mut mieux, mut v) = (0u8, -1.0);
                for (m, &c) in a.iter().enumerate() {
                    let p = c as f64 * w.0[m];
                    if p > v {
                        (mieux, v) = (m as u8, p);
                    }
                }
                n.m = mieux;
                libres.push(b);
                pile.push(a);
            }
        }
        let mut l: Vec<u32> = (0..self.n.len() as u32).filter(|&i| self.n[i as usize].axe < 4).collect();
        l.sort_by(|&a, &b| self.n[b as usize].g.total_cmp(&self.n[a as usize].g).then(a.cmp(&b)));
        for (r, &i) in l.iter().enumerate() {
            self.n[i as usize].rang = r as u32;
        }
        self.total = l.len() as u32 + 1;
    }

    /// L'arbre réduit à `max` rectangles au plus (deux voisins de même matière se recollent).
    pub fn tailler(&self, max: u32) -> Arbre {
        fn f(s: &Arbre, i: u32, max: u32, o: &mut Vec<Noeud>) -> u32 {
            let n = &s.n[i as usize];
            let ici = o.len();
            o.push(Noeud::feuille(n.p, n.q, n.m));
            if n.axe == 4 || (max < u32::MAX && n.rang >= max.max(1) - 1) {
                return ici as u32;
            }
            let a = f(s, n.a, max, o);
            let b = f(s, n.b, max, o);
            let (x, y) = (o[a as usize], o[b as usize]);
            if x.axe == 4 && y.axe == 4 && x.m == y.m {
                o.truncate(ici + 1);
                o[ici].m = x.m;
            } else {
                let c = &mut o[ici];
                (c.axe, c.coupe, c.a, c.b) = (n.axe, n.coupe, a, b);
            }
            ici as u32
        }
        let mut n = Vec::new();
        f(self, 0, max, &mut n);
        let total = n.iter().filter(|x| x.axe == 4).count() as u32;
        Arbre { n, total }
    }

    /// Le même arbre avec une de ses coupes décalée d'une case, si elle a la place.
    pub(crate) fn decaler(&self, i: usize, sens: i32) -> Option<Arbre> {
        fn refaire(o: &mut Vec<Noeud>, i: usize, p: P4, q: P4) -> bool {
            (o[i].p, o[i].q) = (p, q);
            let n = o[i];
            if n.axe == 4 {
                return true;
            }
            let k = n.axe as usize;
            if n.coupe <= p[k] || n.coupe >= q[k] {
                return false;
            }
            let (mut qa, mut pb) = (q, p);
            qa[k] = n.coupe;
            pb[k] = n.coupe;
            refaire(o, n.a as usize, p, qa) && refaire(o, n.b as usize, pb, q)
        }
        let mut n = self.n.clone();
        n[i].coupe = (n[i].coupe as i32 + sens) as u16;
        let q = n[0].q;
        refaire(&mut n, 0, [0; 4], q).then_some(Arbre { n, total: self.total })
    }

    pub fn feuilles(&self) -> impl Iterator<Item = &Noeud> {
        self.n.iter().filter(|n| n.axe == 4)
    }

    /// Pose l'arbre dans des cases de taille `d`, décalé de `pos`, coupé au bord.
    pub fn peindre(&self, g: &mut [u8], d: &P4, pos: [i32; 4]) {
        for n in self.feuilles() {
            peindre_boite(g, d, std::array::from_fn(|k| n.p[k] as i32 + pos[k]), std::array::from_fn(|k| n.q[k] as i32 + pos[k]), n.m);
        }
    }
    pub fn en_cases(&self) -> Vec<u8> {
        let d = self.d();
        let mut g = vec![0; cases(&d)];
        self.peindre(&mut g, &d, [0; 4]);
        g
    }

    /// Le morceau [p, p + l[ de l'arbre, sans jamais poser les cases : marche sur un monde de n'importe quelle taille.
    pub fn morceau(&self, p: P4, l: P4) -> Arbre {
        let q: P4 = std::array::from_fn(|k| p[k] + l[k]);
        let mut n = Vec::new();
        copier(self, 0, p, q, std::array::from_fn(|k| -(p[k] as i32)), &|m| m, &mut n);
        Arbre { n, total: 0 }.tailler(u32::MAX)
    }

    /// Remplace ce qu'il y a dans la boîte posée en `pos` par le contenu de `s` (coupé au bord du monde).
    pub fn coller(&self, s: &Arbre, pos: P4, etiquette: &dyn Fn(u8) -> u8) -> Arbre {
        let (d, l) = (self.d(), s.d());
        let q: P4 = std::array::from_fn(|k| (pos[k] as u32 + l[k] as u32).min(d[k] as u32) as u16);
        let mut n = Vec::new();
        if (0..4).any(|k| q[k] <= pos[k]) {
            return self.clone();
        }
        greffe(self, 0, [0; 4], d, s, pos, q, etiquette, &mut n);
        Arbre { n, total: 0 }.tailler(u32::MAX)
    }
}

pub fn peindre_boite(g: &mut [u8], d: &P4, a: [i32; 4], b: [i32; 4], m: u8) {
    let a: [usize; 4] = std::array::from_fn(|k| a[k].max(0) as usize);
    let b: [usize; 4] = std::array::from_fn(|k| b[k].clamp(0, d[k] as i32) as usize);
    if (0..4).any(|k| b[k] <= a[k]) {
        return;
    }
    let [x, y, z, _] = d.map(|v| v as usize);
    for t in a[3]..b[3] {
        for c in a[2]..b[2] {
            for r in a[1]..b[1] {
                let o = x * (r + y * (c + z * t));
                g[o + a[0]..o + b[0]].fill(m);
            }
        }
    }
}

/// Recopie ce que `s` contient dans [p, q[ (dans ses positions à lui), décalé de `dec`.
fn copier(s: &Arbre, i: u32, p: P4, q: P4, dec: [i32; 4], m: &dyn Fn(u8) -> u8, o: &mut Vec<Noeud>) -> u32 {
    let mut i = i;
    loop {
        let n = &s.n[i as usize];
        if n.axe < 4 {
            let k = n.axe as usize;
            if q[k] <= n.coupe {
                i = n.a;
                continue;
            }
            if p[k] >= n.coupe {
                i = n.b;
                continue;
            }
            let ici = o.len() as u32;
            o.push(Noeud::feuille(decale(p, dec), decale(q, dec), 0));
            let (mut qa, mut pb) = (q, p);
            qa[k] = n.coupe;
            pb[k] = n.coupe;
            let a = copier(s, n.a, p, qa, dec, m, o);
            let b = copier(s, n.b, pb, q, dec, m, o);
            let c = &mut o[ici as usize];
            (c.axe, c.coupe, c.a, c.b) = (n.axe, (n.coupe as i32 + dec[k]) as u16, a, b);
            return ici;
        }
        o.push(Noeud::feuille(decale(p, dec), decale(q, dec), m(n.m)));
        return o.len() as u32 - 1;
    }
}
fn decale(p: P4, d: [i32; 4]) -> P4 {
    std::array::from_fn(|k| (p[k] as i32 + d[k]) as u16)
}

#[allow(clippy::too_many_arguments)]
fn greffe(monde: &Arbre, i: u32, p: P4, q: P4, s: &Arbre, sp: P4, sq: P4, m: &dyn Fn(u8) -> u8, o: &mut Vec<Noeud>) -> u32 {
    if (0..4).any(|k| q[k] <= sp[k] || p[k] >= sq[k]) {
        return copier(monde, i, p, q, [0; 4], &|m| m, o);
    }
    if (0..4).all(|k| p[k] >= sp[k] && q[k] <= sq[k]) {
        let v = |x: P4| -> P4 { std::array::from_fn(|k| x[k] - sp[k]) };
        return copier(s, 0, v(p), v(q), std::array::from_fn(|k| sp[k] as i32), m, o);
    }
    let n = &monde.n[i as usize];
    // couper où le monde coupait déjà ; sinon au bord de ce qu'on pose
    let (k, c, a, b) = if n.axe < 4 && n.coupe > p[n.axe as usize] && n.coupe < q[n.axe as usize] {
        (n.axe as usize, n.coupe, n.a, n.b)
    } else {
        let mut r = None;
        for k in 0..4 {
            for c in [sp[k], sq[k]] {
                if c > p[k] && c < q[k] {
                    r = r.or(Some((k, c, i, i)));
                }
            }
        }
        r.unwrap()
    };
    let ici = o.len() as u32;
    o.push(Noeud::feuille(p, q, 0));
    let (mut qa, mut pb) = (q, p);
    qa[k] = c;
    pb[k] = c;
    let a = greffe(monde, a, p, qa, s, sp, sq, m, o);
    let b = greffe(monde, b, pb, q, s, sp, sq, m, o);
    let e = &mut o[ici as usize];
    (e.axe, e.coupe, e.a, e.b) = (k as u8, c, a, b);
    ici
}

/// Prolonge ce qui n'a pas bougé : une case inconnue entre deux moments où la MÊME matière a été vue devient « déduite ».
/// Matière différente avant et après : ça reste inconnu, on n'invente pas. Le vide non plus ne se déduit pas : quelque chose
/// a pu y passer (c'est souvent ce qui cachait la vue). Rien n'est prolongé avant la première vue ni après la dernière.
pub fn deduire(g: &mut [u8], d: &P4) -> usize {
    let pas = d[0] as usize * d[1] as usize * d[2] as usize;
    let mut dernier = vec![(u16::MAX, 0u8); pas]; // l'instant et la matière de la dernière vue
    let mut n = 0;
    for t in 0..d[3] as usize {
        for i in 0..pas {
            let m = g[t * pas + i];
            if m >= DEDUIT {
                continue;
            }
            let (u, avant) = dernier[i];
            if m != VIDE && avant == m && u != u16::MAX {
                for e in u as usize + 1..t {
                    if g[e * pas + i] == INCONNU {
                        g[e * pas + i] = DEDUIT + m;
                        n += 1;
                    }
                }
            }
            dernier[i] = (t as u16, m);
        }
    }
    n
}

// --- mise en octets : codeur arithmétique binaire (façon LZMA), probabilités apprises en route

pub(crate) struct Ecrit {
    bas: u64,
    r: u32,
    c: u8,
    n: u32,
    o: Vec<u8>,
}
pub(crate) struct Lit<'a> {
    o: &'a [u8],
    i: usize,
    r: u32,
    v: u32,
}
pub(crate) trait Bits {
    fn bit(&mut self, p: &mut u16, b: u32) -> u32;
    /// le dernier paramètre ne sert qu'à l'écrivain : le lecteur l'ignore
    fn arbre(&mut self, p: &mut [u16], n: u32, v: u32) -> u32 {
        let mut k = 1usize;
        for i in (0..n).rev() {
            k = k * 2 + self.bit(&mut p[k], (v >> i) & 1) as usize;
        }
        k as u32 - (1 << n)
    }
    fn trop_loin(&self) -> bool {
        false
    }
}
impl Ecrit {
    pub(crate) fn neuf() -> Ecrit {
        Ecrit { bas: 0, r: u32::MAX, c: 0, n: 1, o: Vec::new() }
    }
    fn pousse(&mut self) {
        if self.bas < 0xff00_0000 || self.bas > 0xffff_ffff {
            let k = (self.bas >> 32) as u8;
            let mut c = self.c;
            while self.n > 0 {
                self.o.push(c.wrapping_add(k));
                c = 255;
                self.n -= 1;
            }
            self.c = (self.bas >> 24) as u8;
        }
        self.n += 1;
        self.bas = (self.bas & 0xff_ffff) << 8;
    }
    pub(crate) fn fin(mut self) -> Vec<u8> {
        for _ in 0..5 {
            self.pousse();
        }
        while self.o.len() > 1 && self.o.last() == Some(&0) {
            self.o.pop();
        }
        self.o.remove(0);
        self.o
    }
}
impl Bits for Ecrit {
    fn bit(&mut self, p: &mut u16, b: u32) -> u32 {
        let s = (self.r >> 11) * *p as u32;
        if b != 0 {
            self.bas += s as u64;
            self.r -= s;
            *p -= *p >> 4;
        } else {
            self.r = s;
            *p += (2048 - *p) >> 4;
        }
        while self.r < 1 << 24 {
            self.r <<= 8;
            self.pousse();
        }
        b
    }
}
impl<'a> Lit<'a> {
    pub(crate) fn neuf(o: &'a [u8]) -> Lit<'a> {
        let mut l = Lit { o, i: 0, r: u32::MAX, v: 0 };
        for _ in 0..4 {
            l.v = l.v << 8 | l.un();
        }
        l
    }
    fn un(&mut self) -> u32 {
        self.i += 1;
        self.o.get(self.i - 1).copied().unwrap_or(0) as u32
    }
}
impl Bits for Lit<'_> {
    fn bit(&mut self, p: &mut u16, _: u32) -> u32 {
        let s = (self.r >> 11) * *p as u32;
        let b = if self.v < s {
            self.r = s;
            *p += (2048 - *p) >> 4;
            0
        } else {
            self.v -= s;
            self.r -= s;
            *p -= *p >> 4;
            1
        };
        while self.r < 1 << 24 {
            self.r <<= 8;
            self.v = self.v << 8 | self.un();
        }
        b
    }
    fn trop_loin(&self) -> bool {
        self.i > self.o.len() + 8
    }
}

/// Ce que le codeur a appris jusqu'ici ; la version 2 apprend plus finement (elle sait de quoi la feuille d'avant était faite).
struct Modele {
    v: u8,
    ouvre: Vec<u16>,
    axe: [u16; 20],
    coupe: Vec<u16>,
    bas: [u16; 16],
    vide: [u16; 2],
    meme: [u16; 4],
    mat: Vec<u16>,
    genre: [[u16; 4]; 4],
    der: usize,
    plein: u8,
}
impl Modele {
    fn neuf(v: u8) -> Modele {
        Modele {
            v,
            ouvre: vec![1024; 64 * 5],
            axe: [1024; 20],
            coupe: vec![1024; 4 * 16 * 256],
            bas: [1024; 16],
            vide: [1024; 2],
            meme: [1024; 4],
            mat: vec![1024; 64 * 64],
            genre: [[1024; 4]; 4],
            der: 0,
            plein: 1,
        }
    }
    fn matiere(&mut self, c: &mut impl Bits, m: u8) -> u8 {
        if self.v == 1 {
            let x = if c.bit(&mut self.vide[(self.der != 0) as usize], (m != 0) as u32) != 0 {
                if c.bit(&mut self.meme[0], (m == self.plein) as u32) != 0 {
                    self.plein
                } else {
                    self.plein = c.arbre(&mut self.mat[..16], 4, m as u32) as u8;
                    self.plein
                }
            } else {
                0
            };
            self.der = x as usize;
            return x;
        }
        // 0 vide vu, 1 matière vue, 2 inconnu, 3 matière déduite
        let g = if m == INCONNU { 2 } else if m >= DEDUIT { 3 } else { (m != 0) as u32 };
        let g = c.arbre(&mut self.genre[self.der], 2, g);
        self.der = g as usize;
        if g & 1 == 0 {
            return if g == 0 { VIDE } else { INCONNU };
        }
        let x = if c.bit(&mut self.meme[self.der], (m & 63 == self.plein) as u32) != 0 {
            self.plein
        } else {
            let o = (self.plein as usize & 63) * 64;
            c.arbre(&mut self.mat[o..o + 64], 6, m as u32 & 63) as u8
        };
        self.plein = x;
        if g == 3 { DEDUIT + x } else { x }
    }
}

const ABIME: &str = "bout abîmé";

/// Écrit (`s` donné) ou lit (`s` = None) un nœud ; le même code dans les deux sens, donc ils ne peuvent pas diverger.
#[allow(clippy::too_many_arguments)]
fn parcours<C: Bits>(c: &mut C, m: &mut Modele, p: P4, q: P4, pere: usize, s: Option<(&Arbre, u32)>, o: &mut Vec<Noeud>, prof: usize) -> Result<u32, &'static str> {
    if c.trop_loin() {
        return Err("bout coupé");
    }
    if prof > PROFONDEUR_MAX || o.len() > 6_000_000 {
        return Err("bout trop grand");
    }
    let src = s.map(|(a, i)| a.n[i as usize]);
    let mut n = Noeud::feuille(p, q, 0);
    let v = n.taille();
    let mut ouvre = 0;
    if v > 1 {
        let ctx = v.ilog2() as usize + if m.v == 1 { 0 } else { 64 * pere };
        ouvre = c.bit(&mut m.ouvre[ctx], src.is_some_and(|n| n.axe < 4) as u32);
    }
    let ici = o.len() as u32;
    if ouvre == 0 {
        n.m = m.matiere(c, src.map_or(0, |n| n.m));
        if s.is_none() {
            o.push(n);
        }
        return Ok(ici);
    }
    let axe = c.arbre(&mut m.axe[pere * 4..pere * 4 + 4], 2, src.map_or(0, |n| n.axe as u32)) as usize;
    let l = (q[axe] - p[axe]) as u32;
    if l < 2 {
        return Err(ABIME);
    }
    let mut coupe = 0;
    if l > 2 {
        let b = 32 - (l - 2).leading_zeros();
        let dit = src.map_or(0, |n| (n.coupe - p[axe] - 1) as u32);
        let (haut, bas) = if b > 8 { (8, b - 8) } else { (b, 0) };
        let o = (axe * if m.v == 1 { 8 } else { 16 } + b as usize - 1) * 256;
        coupe = c.arbre(&mut m.coupe[o..o + 256], haut, dit >> bas);
        for i in (0..bas).rev() {
            coupe = coupe << 1 | c.bit(&mut m.bas[i as usize], dit >> i & 1);
        }
    }
    let coupe = p[axe] as u32 + 1 + coupe;
    if coupe >= q[axe] as u32 {
        return Err(ABIME);
    }
    let coupe = coupe as u16;
    if s.is_none() {
        o.push(n);
    }
    let (mut qa, mut pb) = (q, p);
    qa[axe] = coupe;
    pb[axe] = coupe;
    let a = parcours(c, m, p, qa, axe, s.map(|(t, _)| (t, src.unwrap().a)), o, prof + 1)?;
    let b = parcours(c, m, pb, q, axe, s.map(|(t, _)| (t, src.unwrap().b)), o, prof + 1)?;
    if s.is_none() {
        let e = &mut o[ici as usize];
        (e.axe, e.coupe, e.a, e.b) = (axe as u8, coupe, a, b);
    }
    Ok(ici)
}

pub(crate) fn corps(a: &Arbre, v: u8) -> Vec<u8> {
    let mut c = Ecrit::neuf();
    let _ = parcours(&mut c, &mut Modele::neuf(v), a.n[0].p, a.n[0].q, 4, Some((a, 0)), &mut Vec::new(), 0);
    c.fin()
}
pub(crate) fn lire_corps(o: &[u8], d: P4, v: u8) -> Result<Arbre, &'static str> {
    let mut n = Vec::new();
    parcours(&mut Lit::neuf(o), &mut Modele::neuf(v), [0; 4], d, 4, None, &mut n, 0)?;
    Ok(Arbre { n, total: 0 })
}

/// Écrit un arbre déjà taillé en version 1 (étiquettes 0..=15 seulement).
pub fn ecrire_v1(a: &Arbre, origine: [i32; 4]) -> Vec<u8> {
    let mut o = vec![0xb4, 1];
    o.extend(a.d().iter().map(|&v| v as u8));
    for v in origine {
        o.extend_from_slice(&(v as i16).to_le_bytes());
    }
    o.extend(corps(a, 1));
    o
}

/// Les champs de la fiche. Tous facultatifs ; l'ordre d'arrivée est gardé.
pub mod champ {
    /// 3 octets par couleur, à partir de la matière 1
    pub const COULEURS: u8 = 1;
    /// 1 octet : 0 libre, 1 Terre (elle tourne avec nous), 2 Lune, 3 Mars, 4 Soleil, 5 étoiles, 6 image (pas de profondeur) ; puis un nom libre
    pub const REPERE: u8 = 2;
    /// longitude, latitude (degrés), altitude (mètres), cap (degrés) : 4 × f64
    pub const ANCRE: u8 = 3;
    /// mètres par case, secondes par instant : 2 × f64
    pub const ECHELLE: u8 = 4;
    /// l'instant 0, en secondes depuis 1970 : f64 (−4e17 = le début de l'univers)
    pub const DEBUT: u8 = 5;
    pub const NOM: u8 = 6;
    pub const SOURCE: u8 = 7;
    /// 0 à 100
    pub const CONFIANCE: u8 = 8;
    /// incertitude de la position (mètres) et de la date (secondes) : 2 × f64
    pub const PRECISION: u8 = 9;
    /// jours depuis 1970 : u32
    pub const AJOUTE: u8 = 10;
    /// un octet par matière, pour l'ordre des coupes
    pub const POIDS: u8 = 11;
    /// ce qui bouge, par-dessus l'arbre : des formes et des fonctions du temps (voir trajet.rs)
    pub const TRAJETS: u8 = 12;
}

#[derive(Clone, Default, Debug, PartialEq)]
pub struct Fiche(pub Vec<(u8, Vec<u8>)>);
impl Fiche {
    pub fn lire(&self, c: u8) -> Option<&[u8]> {
        self.0.iter().find(|x| x.0 == c).map(|x| &x.1[..])
    }
    pub fn poser(&mut self, c: u8, v: Vec<u8>) {
        self.0.retain(|x| x.0 != c);
        if !v.is_empty() {
            self.0.push((c, v));
        }
    }
    pub fn texte(&self, c: u8) -> String {
        self.lire(c).map(|v| String::from_utf8_lossy(v).into_owned()).unwrap_or_default()
    }
    pub fn nombres(&self, c: u8) -> Vec<f64> {
        self.lire(c).unwrap_or(&[]).chunks_exact(8).map(|v| f64::from_le_bytes(v.try_into().unwrap())).collect()
    }
    pub fn poser_nombres(&mut self, c: u8, v: &[f64]) {
        self.poser(c, v.iter().flat_map(|x| x.to_le_bytes()).collect());
    }
    pub fn couleurs(&self) -> Vec<[u8; 3]> {
        self.lire(champ::COULEURS).unwrap_or(&[]).chunks_exact(3).take(63).map(|c| [c[0], c[1], c[2]]).collect()
    }
    pub fn poids(&self) -> Poids {
        Poids::de(self.lire(champ::POIDS))
    }
}

#[derive(Clone, Debug)]
pub struct Bout {
    pub fiche: Fiche,
    /// d'où il a été découpé, en cases de son monde
    pub origine: [i32; 4],
    pub arbre: Arbre,
}

pub(crate) fn varint(o: &mut Vec<u8>, mut v: u32) {
    while v > 127 {
        o.push(v as u8 | 128);
        v >>= 7;
    }
    o.push(v as u8);
}
pub(crate) fn lire_varint(o: &[u8], i: &mut usize) -> Result<u32, &'static str> {
    let mut v = 0u32;
    for k in 0..5 {
        let b = *o.get(*i).ok_or("bout coupé")?;
        *i += 1;
        v |= ((b & 127) as u32) << (7 * k);
        if b < 128 {
            return Ok(v);
        }
    }
    Err(ABIME)
}

pub(crate) fn zigzag(v: i32) -> u32 {
    ((v << 1) ^ (v >> 31)) as u32
}
pub(crate) fn dezigzag(x: u32) -> i32 {
    (x >> 1) as i32 ^ -((x & 1) as i32)
}

/// Écrit en version 2 l'arbre déjà taillé `a`, avec la fiche et l'origine données.
pub fn ecrire(fiche: &Fiche, origine: [i32; 4], a: &Arbre) -> Vec<u8> {
    let mut o = vec![0xb4, 2];
    for v in a.d() {
        varint(&mut o, v as u32);
    }
    for v in origine {
        varint(&mut o, zigzag(v));
    }
    for (c, v) in &fiche.0 {
        o.push(*c);
        varint(&mut o, v.len() as u32);
        o.extend_from_slice(v);
    }
    o.push(0);
    o.extend(corps(a, 2));
    o
}

/// Lit les deux versions. `inconnu` : le numéro que ce lieu en version 1 donnait à « jamais vu » (la version 1 n'avait pas d'état).
pub fn lire(o: &[u8], inconnu: Option<u8>) -> Result<Bout, &'static str> {
    let pas = "pas un bout d’espace-temps";
    if o.len() < 11 || o[0] != 0xb4 {
        return Err(pas);
    }
    let mut b = match o[1] {
        1 if o.len() >= 14 => {
            let d: P4 = std::array::from_fn(|k| o[2 + k] as u16);
            if d.iter().any(|&v| v == 0 || v > 128) || cases(&d) > 6_000_000 {
                return Err("bout trop grand");
            }
            let origine = std::array::from_fn(|k| i16::from_le_bytes([o[6 + 2 * k], o[7 + 2 * k]]) as i32);
            let mut a = lire_corps(&o[14..], d, 1)?;
            for n in &mut a.n {
                if n.axe == 4 && Some(n.m) == inconnu {
                    n.m = INCONNU;
                }
            }
            let mut fiche = Fiche::default();
            fiche.poser(champ::COULEURS, COULEURS_V1[1..].iter().flat_map(|c| [(c >> 16) as u8, (c >> 8) as u8, *c as u8]).collect());
            fiche.poser(champ::POIDS, POIDS_V1.to_vec());
            Bout { fiche, origine, arbre: a }
        }
        2 => {
            let mut i = 2;
            let mut d = [0u16; 4];
            for v in &mut d {
                let x = lire_varint(o, &mut i)?;
                if x == 0 || x > COTE_MAX as u32 {
                    return Err("bout trop grand");
                }
                *v = x as u16;
            }
            let mut origine = [0i32; 4];
            for v in &mut origine {
                *v = dezigzag(lire_varint(o, &mut i)?);
            }
            let mut fiche = Fiche::default();
            loop {
                let c = *o.get(i).ok_or("bout coupé")?;
                i += 1;
                if c == 0 {
                    break;
                }
                let n = lire_varint(o, &mut i)? as usize;
                let v = o.get(i..i.checked_add(n).ok_or(ABIME)?).ok_or("bout coupé")?;
                i += n;
                fiche.0.push((c, v.to_vec()));
            }
            Bout { fiche, origine, arbre: lire_corps(&o[i..], d, 2)? }
        }
        1 => return Err(pas),
        _ => return Err("ce bout vient d’une version plus récente"),
    };
    let w = b.fiche.poids();
    b.arbre.ordonner(&w);
    Ok(b)
}

/// Le plus de rectangles possible (sur `total`) qui passent encore l'essai `f`.
pub fn au_plus(total: u32, f: impl Fn(u32) -> bool) -> u32 {
    let (mut x, mut y) = (1, total);
    if f(u32::MAX) {
        return u32::MAX;
    }
    while y - x > 1 {
        let m = (x + y) / 2;
        if f(m) { x = m } else { y = m }
    }
    x
}
