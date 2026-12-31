//! Le socle : toute la Terre et tout l'univers, grossièrement, en rectangles à quatre dimensions.
//!
//! UN ASTRE EST COUPÉ EN TUILES, chacune en quatre plus petites, encore et encore ; mais seulement là où l'on sait quelque chose.
//! Une tuile = 64 × 64 colonnes pendant un certain temps. Dedans, un arbre de coupes (est, nord, temps) s'arrête dès que tout ce qui
//! reste a la même hauteur et la même couleur, à la tolérance près : chaque feuille est UN rectangle 4D (longitude, latitude, du fond
//! jusqu'à sa hauteur, d'un instant à un autre). Une plaine immense ou un fond de mer qui dure 90 millions d'années en font un seul.
//!
//! UN FICHIER .s4 = UNE BRANCHE. Ajouter un détail à un endroit ne réécrit que son fichier. Là où une tuile plus fine existe, elle
//! remplace la grossière ; là où rien n'existe, le grand rectangle d'au-dessus répond : il n'y a jamais de trou.
//!
//! LA PRÉCISION À L'ÉCRAN. La carte graphique calcule en `f32` (7 chiffres) : on ne lui donne jamais une grande position. Tout est
//! soustrait ici en `f64`, par rapport à la caméra et dans le repère de l'astre le plus proche, puis divisé par la distance regardée.

use crate::b4::{Bits, Ecrit, Lit};
use crate::ciel::{self, CORPS, V3, M3};
use std::collections::HashMap;

pub const N: usize = 64;
const ABIME: &str = "branche abîmée";

/// Un rectangle 4D d'une tuile : [x0, x1[ × [z0, z1[ × du fond à `h` × [t0, t1[. x vers l'est, z vers le nord.
#[derive(Clone, Copy, Debug, PartialEq)]
pub struct Rect {
    pub x: [u8; 2],
    pub z: [u8; 2],
    pub t: [u16; 2],
    /// hauteur, en code (voir `Tuile::metres`)
    pub h: i16,
    pub m: u8,
}

#[derive(Clone, Debug, Default)]
pub struct Tuile {
    pub corps: u8,
    pub niv: u8,
    pub x: u32,
    pub y: u32,
    /// 0 : hauteur = base + code × pas ; 1 : hauteur = signe × (code / 1,5)², fine près de la mer et large en altitude
    pub genre: u8,
    pub base: f32,
    pub pas: f32,
    /// les instants où quelque chose peut changer, en secondes depuis 1970 (T + 1 valeurs)
    pub bords: Vec<f64>,
    pub octets: Vec<u8>,
    pub pal: usize,
}
impl Tuile {
    pub fn metres(&self, code: f32) -> f32 {
        if self.genre == 1 { (code / 1.5) * (code / 1.5).abs() } else { self.base + code * self.pas }
    }
    /// ouest, sud, côté : en degrés
    pub fn boite(&self) -> (f64, f64, f64) {
        let c = 180.0 / (1u64 << self.niv) as f64;
        (-180.0 + self.x as f64 * c, -90.0 + self.y as f64 * c, c)
    }
    fn tranche(&self, t: f64) -> Option<usize> {
        let n = self.bords.len() - 1;
        (t >= self.bords[0] && t < self.bords[n]).then(|| self.bords.partition_point(|&b| b <= t) - 1)
    }
}

// --- mise en octets : le codeur arithmétique de b4.rs, avec des hauteurs en plus

struct Modele {
    ouvre: Vec<u16>,
    axe: [u16; 16],
    coupe: Vec<u16>,
    h: Vec<u16>,
    meme: [u16; 4],
    mat: Vec<u16>,
    der: i16,
    coul: u8,
}
impl Modele {
    fn neuf() -> Modele {
        Modele { ouvre: vec![1024; 32 * 4], axe: [1024; 16], coupe: vec![1024; 3 * 17 * 256], h: vec![1024; 16 + 16 * 64 + 2], meme: [1024; 4], mat: vec![1024; 64 * 64], der: 0, coul: 0 }
    }
    fn feuille(&mut self, c: &mut impl Bits, h: i16, m: u8) -> (i16, u8) {
        let d = h as i32 - self.der as i32;
        let mut x = 0;
        // la taille de l'écart (0 à 15 chiffres binaires), son signe, puis ses chiffres
        let n = c.arbre(&mut self.h[..16], 4, 32 - d.unsigned_abs().leading_zeros());
        if n > 0 {
            let s = c.bit(&mut self.h[16 + 16 * 64], (d < 0) as u32);
            x = 1u32;
            for i in (0..n - 1).rev() {
                let k = 16 + n as usize * 64 + if n - 2 - i < 5 { x as usize & 31 | 32 } else { i as usize & 31 };
                x = x << 1 | c.bit(&mut self.h[k], d.unsigned_abs() >> i & 1);
            }
            self.der = (self.der as i32 + if s != 0 { -(x as i32) } else { x as i32 }) as i16;
        }
        let pareil = (x == 0) as usize;
        if c.bit(&mut self.meme[pareil], (m == self.coul) as u32) == 0 {
            let o = self.coul as usize * 64;
            self.coul = c.arbre(&mut self.mat[o..o + 64], 6, m as u32) as u8;
        }
        (self.der, self.coul)
    }
}
/// un nœud à écrire : une feuille, ou une coupe et ses deux moitiés
pub enum Noeud {
    F(i16, u8),
    C(u8, u16, Box<(Noeud, Noeud)>),
}
type B3 = [[u16; 2]; 3];
/// Écrit (`s` donné) ou lit : le même code dans les deux sens.
fn parcours<C: Bits>(c: &mut C, m: &mut Modele, b: B3, pere: usize, s: Option<&Noeud>, o: &mut Vec<Rect>, prof: u32) -> Result<(), &'static str> {
    if c.trop_loin() || prof > 200 || o.len() > 2_000_000 {
        return Err(ABIME);
    }
    let l = b.map(|v| (v[1] - v[0]) as u32);
    let v = l[0] * l[1] * l[2];
    if v == 1 || c.bit(&mut m.ouvre[v.ilog2() as usize * 4 + pere], matches!(s, Some(Noeud::C(..))) as u32) == 0 {
        let (h, k) = if let Some(Noeud::F(h, k)) = s { (*h, *k) } else { (0, 0) };
        let (h, k) = m.feuille(c, h, k);
        o.push(Rect { x: [b[0][0] as u8, b[0][1] as u8], z: [b[1][0] as u8, b[1][1] as u8], t: b[2], h, m: k });
        return Ok(());
    }
    let (sa, sc, sf) = if let Some(Noeud::C(a, c, f)) = s { (*a as u32, *c as u32, Some(f)) } else { (0, 0, None) };
    let axe = c.arbre(&mut m.axe[pere * 4..pere * 4 + 4], 2, sa) as usize;
    if axe > 2 || l[axe] < 2 {
        return Err(ABIME);
    }
    let mut coupe = 1;
    if l[axe] > 2 {
        let n = 32 - (l[axe] - 2).leading_zeros();
        if n > 8 {
            return Err(ABIME);
        }
        let k = (axe * 17 + n as usize) * 256;
        coupe += c.arbre(&mut m.coupe[k..k + 256], n, sc.wrapping_sub(1));
    }
    if coupe >= l[axe] {
        return Err(ABIME);
    }
    let (mut g, mut d) = (b, b);
    g[axe][1] = b[axe][0] + coupe as u16;
    d[axe][0] = g[axe][1];
    parcours(c, m, g, axe, sf.map(|f| &f.0), o, prof + 1)?;
    parcours(c, m, d, axe, sf.map(|f| &f.1), o, prof + 1)
}
fn tout(t: usize) -> B3 {
    [[0, N as u16], [0, N as u16], [0, t as u16]]
}
pub fn ecrire_tuile(n: &Noeud, t: usize) -> (Vec<u8>, usize) {
    let mut c = Ecrit::neuf();
    let mut o = Vec::new();
    let _ = parcours(&mut c, &mut Modele::neuf(), tout(t), 3, Some(n), &mut o, 0);
    (c.fin(), o.len())
}
pub fn lire_tuile(o: &[u8], t: usize) -> Result<Vec<Rect>, &'static str> {
    let mut r = Vec::new();
    parcours(&mut Lit::neuf(o), &mut Modele::neuf(), tout(t), 3, None, &mut r, 0)?;
    Ok(r)
}

/// Des cases (hauteur en code, couleur) vers l'arbre : on coupe là où ça sépare le mieux, jusqu'à la tolérance.
pub struct Chantier<'a> {
    pub h: &'a [f32],
    pub c: &'a [u8],
    pub t: usize,
    pub pal: &'a [[f32; 3]],
    /// écart de hauteur permis (en code), écart de couleur permis (sur 255)
    pub tol: (f32, f32),
}
impl Chantier<'_> {
    pub fn ranger(&self) -> Noeud {
        self.noeud(tout(self.t))
    }
    fn noeud(&self, b: B3) -> Noeud {
        let l = b.map(|v| (v[1] - v[0]) as usize);
        let i = |x: usize, z: usize, t: usize| b[0][0] as usize + x + N * (b[1][0] as usize + z + N * (b[2][0] as usize + t));
        let (mut lo, mut hi, mut combien) = (f32::MAX, f32::MIN, [0u32; 64]);
        for t in 0..l[2] {
            for z in 0..l[1] {
                let k = i(0, z, t);
                for (&h, &c) in self.h[k..k + l[0]].iter().zip(&self.c[k..k + l[0]]) {
                    lo = lo.min(h);
                    hi = hi.max(h);
                    combien[c as usize] += 1;
                }
            }
        }
        let v = l[0] * l[1] * l[2];
        let m = (0..64).max_by_key(|&k| combien[k]).unwrap();
        let ecart = |a: usize, b: usize| (0..3).map(|k| (self.pal[a][k] - self.pal[b][k]).powi(2)).sum::<f32>();
        let (mut somme, mut pire) = (0.0f32, 0.0f32);
        for (k, &n) in combien.iter().enumerate() {
            if n > 0 && k != m {
                somme += n as f32 * ecart(k, m);
                pire = pire.max(ecart(k, m));
            }
        }
        let tc = self.tol.1 * self.tol.1;
        if v == 1 || (hi - lo <= 2.0 * self.tol.0 && somme <= tc * v as f32 && pire <= 9.0 * tc) {
            return Noeud::F(((lo + hi) / 2.0).round() as i16, m as u8);
        }
        // la meilleure coupe : celle qui laisse le moins d'écart de part et d'autre
        let mut s: [Vec<[f64; 4]>; 3] = std::array::from_fn(|k| vec![[0.0; 4]; l[k]]);
        let col: Vec<[f64; 3]> = self.pal.iter().map(|p| p.map(|x| (x / self.tol.1) as f64)).collect();
        for t in 0..l[2] {
            for z in 0..l[1] {
                let k = i(0, z, t);
                let mut ligne = [0.0; 4];
                for x in 0..l[0] {
                    let c = col[self.c[k + x] as usize];
                    let q = [(self.h[k + x] / self.tol.0) as f64, c[0], c[1], c[2]];
                    for j in 0..4 {
                        ligne[j] += q[j];
                        s[0][x][j] += q[j];
                    }
                }
                for j in 0..4 {
                    s[1][z][j] += ligne[j];
                    s[2][t][j] += ligne[j];
                }
            }
        }
        let mut mieux = (-1.0, 0, 1);
        for a in 0..3 {
            let par = (v / l[a]) as f64;
            let total: [f64; 4] = std::array::from_fn(|j| s[a].iter().map(|q| q[j]).sum());
            let mut g = [0.0; 4];
            for k in 1..l[a] {
                let (na, nb) = (par * k as f64, par * (l[a] - k) as f64);
                let mut gain = 0.0;
                for j in 0..4 {
                    g[j] += s[a][k - 1][j];
                    let d = g[j] / na - (total[j] - g[j]) / nb;
                    gain += d * d * na * nb / (na + nb);
                }
                if gain > mieux.0 {
                    mieux = (gain, a, k);
                }
            }
        }
        let (_, a, k) = mieux;
        let (mut g, mut d) = (b, b);
        g[a][1] = b[a][0] + k as u16;
        d[a][0] = g[a][1];
        Noeud::C(a as u8, k as u16, Box::new((self.noeud(g), self.noeud(d))))
    }
}

// --- un fichier .s4 : une palette, puis des tuiles qui se lisent chacune seule

fn vi(o: &mut Vec<u8>, v: usize) {
    crate::b4::varint(o, v as u32);
}
pub fn ecrire_branche(pal: &[[u8; 3]], tuiles: &[Tuile]) -> Vec<u8> {
    let mut o = vec![0xb4, b'S', 1, pal.len() as u8];
    o.extend(pal.iter().flatten());
    vi(&mut o, tuiles.len());
    for t in tuiles {
        o.extend([t.corps, t.niv, t.genre]);
        vi(&mut o, t.x as usize);
        vi(&mut o, t.y as usize);
        if t.genre == 0 {
            o.extend(t.base.to_le_bytes());
            o.extend(t.pas.to_le_bytes());
        }
        vi(&mut o, t.bords.len() - 1);
        o.extend(t.bords.iter().flat_map(|b| b.to_le_bytes()));
        vi(&mut o, t.octets.len());
        o.extend(&t.octets);
    }
    o
}
pub fn lire_branche(o: &[u8]) -> Result<(Vec<[u8; 3]>, Vec<Tuile>), &'static str> {
    if o.len() < 5 || o[..3] != [0xb4, b'S', 1] {
        return Err("pas une branche du socle");
    }
    struct L<'a>(&'a [u8], usize);
    impl<'a> L<'a> {
        fn n(&mut self, n: usize) -> Result<&'a [u8], &'static str> {
            let v = self.0.get(self.1..self.1.checked_add(n).ok_or(ABIME)?).ok_or(ABIME)?;
            self.1 += n;
            Ok(v)
        }
        fn v(&mut self) -> Result<usize, &'static str> {
            crate::b4::lire_varint(self.0, &mut self.1).map(|v| v as usize)
        }
    }
    let mut l = L(o, 4);
    let pal = l.n(3 * o[3] as usize)?.chunks_exact(3).map(|c| [c[0], c[1], c[2]]).collect();
    let mut r = Vec::new();
    for _ in 0..l.v()? {
        let q = l.n(3)?;
        let mut t = Tuile { corps: q[0], niv: q[1], genre: q[2], ..Default::default() };
        t.x = l.v()? as u32;
        t.y = l.v()? as u32;
        if t.corps as usize >= CORPS.len() || t.niv > 24 || t.x >= 2 << t.niv || t.y >= 1 << t.niv {
            return Err(ABIME);
        }
        if t.genre == 0 {
            t.base = f32::from_le_bytes(l.n(4)?.try_into().unwrap());
            t.pas = f32::from_le_bytes(l.n(4)?.try_into().unwrap());
        }
        let n = l.v()?;
        if n == 0 || n > 256 {
            return Err(ABIME);
        }
        t.bords = l.n(8 * (n + 1))?.chunks_exact(8).map(|v| f64::from_le_bytes(v.try_into().unwrap())).collect();
        if t.bords.windows(2).any(|w| !(w[0] < w[1])) {
            return Err(ABIME);
        }
        let n = l.v()?;
        t.octets = l.n(n)?.to_vec();
        r.push(t);
    }
    Ok((pal, r))
}

// --- le monde en mémoire, et ce qu'on en voit

const OBJECTIF: usize = 12;
pub const PARAMS: usize = 16;
/// la place d'un vrai lieu très détaillé : le bâti grossier s'y efface
#[derive(Clone, Copy)]
pub struct Masque {
    pub corps: u8,
    pub lon: f64,
    pub lat: f64,
    pub cap: f64,
    pub demi: [f64; 2],
    pub sol: f32,
    pub debut: f64,
}
struct Plaques {
    pas: f64,
    grille: Vec<u8>,
    n: usize,
    temps: usize,
    dt: f64,
    q: Vec<[f64; 4]>,
}
#[derive(Default)]
pub struct Socle {
    /// un objectif posé quelque part, par lequel on regarde : part (0 à 1), astre, longitude, latitude, altitude, droite (est nord haut), devant (est nord haut), focale
    pub objectif: [f64; OBJECTIF],
    pals: Vec<Vec<[u8; 3]>>,
    tuiles: Vec<Tuile>,
    ou: HashMap<(u8, u8, u32, u32), Vec<u32>>,
    lues: HashMap<u32, Vec<Rect>>,
    plaques: Option<Plaques>,
    pub masques: Vec<Masque>,
    /// le retard pris par chaque astre (rotation, orbite) quand le temps file trop vite pour qu'on le voie tourner
    retard: [[f64; 2]; 11],
    avant: Option<f64>,
    sol: f64,
    /// la hauteur que la caméra vise, et l'endroit pour lequel elle a été choisie : un toit qui apparaît ne la fait pas sauter
    cible: (f64, [f64; 4], f64),
    /// les tuiles déjà préparées, combien de nouvelles sont permises dans cette image, et s'il en manque encore
    pretes: std::collections::HashSet<u32>,
    quota: usize,
    attend: bool,
    /// le lieu regardé, dans le monde d'aujourd'hui, et sa plaque
    lieu: (V3, usize),
    vue: Option<Vue>,
}
/// tout ce qu'il faut pour placer quelque chose dans la dernière image
#[derive(Clone)]
struct Vue {
    t: f64,
    d: f64,
    ex: f64,
    corps: u8,
    /// centre de chaque astre moins la caméra (mètres), et sa rotation
    rel: [V3; 11],
    rot: [M3; 11],
    droite: V3,
    haut: V3,
    arriere: V3,
    f: f64,
    wh: [f64; 2],
    decale: f64,
}
fn doux(a: f64, b: f64, x: f64) -> f64 {
    let v = ((x - a) / (b - a)).clamp(0.0, 1.0);
    v * v * (3.0 - 2.0 * v)
}
/// d'une orientation à une autre, par le plus court chemin
fn entre(a: &M3, b: &M3, w: f64) -> M3 {
    if w <= 0.0 {
        return *a;
    }
    if w >= 1.0 {
        return *b;
    }
    let r = b.apres(&a.transposee());
    let cos = ((r.0 .0 + r.1 .1 + r.2 .2 - 1.0) / 2.0).clamp(-1.0, 1.0);
    let ax = V3(r.2 .1 - r.1 .2, r.0 .2 - r.2 .0, r.1 .0 - r.0 .1);
    let ax = if ax.long() < 1e-6 { if cos > 0.0 { return *b } else { V3(1.0 + r.0 .0, r.1 .0, r.2 .0 + 1e-9).unite() } } else { ax.unite() };
    let (s, c) = (cos.acos() * w).sin_cos();
    let col = |v: V3| v * c + ax.croix(v) * s + ax * (ax.scal(v) * (1.0 - c));
    let q = a.transposee();
    M3(col(q.0), col(q.1), col(q.2)).transposee()
}
fn quat(q: &[f64; 4], v: V3) -> V3 {
    let r = V3(q[1], q[2], q[3]);
    v + r.croix(r.croix(v) + v * q[0]) * 2.0
}
fn lonlat(v: V3) -> (f64, f64) {
    let v = v.unite();
    (v.1.atan2(v.0).to_degrees(), v.2.clamp(-1.0, 1.0).asin().to_degrees())
}

impl Plaques {
    fn lire(o: &[u8]) -> Option<Plaques> {
        let (pas, n, temps, dt) = (*o.first()? as usize, *o.get(1)? as usize, *o.get(2)? as usize, *o.get(3)? as f64);
        let g = (360 / pas) * (180 / pas);
        let q: Vec<[f64; 4]> = o.get(4 + g..)?.chunks_exact(8).map(|c| std::array::from_fn(|k| i16::from_le_bytes([c[2 * k], c[2 * k + 1]]) as f64 / 32000.0)).collect();
        (q.len() == n * temps).then(|| Plaques { pas: pas as f64, grille: o[4..4 + g].to_vec(), n, temps, dt, q })
    }
    fn dessous(&self, v: V3) -> usize {
        let (lo, la) = lonlat(v);
        let (w, h) = ((360.0 / self.pas) as usize, (180.0 / self.pas) as usize);
        self.grille[((la + 90.0) / self.pas).min(h as f64 - 1.0) as usize * w + ((lo + 180.0) / self.pas) as usize % w] as usize
    }
    /// la rotation d'une plaque il y a `t` secondes (négatif) : de sa place d'aujourd'hui à sa place d'alors
    fn tour(&self, p: usize, t: f64) -> [f64; 4] {
        let x = (-t / (ciel::AN * 1e6 * self.dt)).max(0.0);
        // les cartes d'aujourd'hui servent jusqu'à 2,5 millions d'années : jusque-là, rien ne dérive
        if p == 0 || x * self.dt < 2.5 {
            return [1.0, 0.0, 0.0, 0.0];
        }
        let lis = |i: usize| if i == 0 { [1.0, 0.0, 0.0, 0.0] } else { self.q[(p - 1) * self.temps + i.min(self.temps) - 1] };
        let (i, w) = (x as usize, x.fract());
        let (a, mut b) = (lis(i), lis(i + 1));
        if (0..4).map(|k| a[k] * b[k]).sum::<f64>() < 0.0 {
            b = b.map(|v| -v);
        }
        let q: [f64; 4] = std::array::from_fn(|k| a[k] * (1.0 - w) + b[k] * w);
        let n = q.iter().map(|v| v * v).sum::<f64>().sqrt();
        q.map(|v| v / n)
    }
}

/// une tuile à dessiner : son numéro, quels quarts (bits : sud-ouest, sud-est, nord-ouest, nord-est)
struct Pose {
    id: u32,
    quarts: u8,
    centre: V3,
    version: u32,
}
/// les astres sans relief connu : un grand rectangle par bande de latitude
const UNIS: u32 = 1 << 24;

impl Socle {
    pub fn charger(&mut self, o: &[u8]) -> Result<usize, &'static str> {
        let (pal, l) = lire_branche(o)?;
        let n = l.len();
        self.pals.push(pal);
        for mut t in l {
            t.pal = self.pals.len() - 1;
            self.ou.entry((t.corps, t.niv, t.x, t.y)).or_default().push(self.tuiles.len() as u32);
            self.tuiles.push(t);
        }
        Ok(n)
    }
    pub fn charger_plaques(&mut self, o: &[u8]) -> bool {
        self.plaques = Plaques::lire(o);
        self.plaques.is_some()
    }
    fn trouver(&self, k: (u8, u8, u32, u32), t: f64) -> Option<u32> {
        self.ou.get(&k)?.iter().rev().copied().find(|&i| self.tuiles[i as usize].tranche(t).is_some())
    }
    fn rects(&mut self, id: u32) -> &[Rect] {
        let t = &self.tuiles[id as usize];
        self.lues.entry(id).or_insert_with(|| lire_tuile(&t.octets, t.bords.len() - 1).unwrap_or_default())
    }
    /// combien de tuiles et de rectangles sont lus en ce moment
    pub fn compte(&self) -> (usize, usize) {
        (self.lues.len(), self.lues.values().map(|v| v.len()).sum())
    }
    /// La hauteur du sol, par la tuile la plus fine qui sait répondre ; et la taille de la case qui répond, en mètres.
    pub fn hauteur(&mut self, c: u8, lon: f64, lat: f64, t: f64) -> (f64, f64) {
        for niv in (0..=17u8).rev() {
            let cote = 180.0 / (1u64 << niv) as f64;
            let (fx, fy) = ((lon + 180.0).rem_euclid(360.0) / cote, (lat.clamp(-89.9999, 89.9999) + 90.0) / cote);
            let Some(id) = self.trouver((c, niv, fx as u32, fy as u32), t) else { continue };
            let s = self.tuiles[id as usize].tranche(t).unwrap() as u16;
            let (x, z) = ((fx.fract() * N as f64) as u8, (fy.fract() * N as f64) as u8);
            if let Some(r) = self.rects(id).iter().find(|r| r.x[0] <= x && x < r.x[1] && r.z[0] <= z && z < r.z[1] && r.t[0] <= s && s < r.t[1]).copied() {
                return (self.tuiles[id as usize].metres(r.h as f32) as f64, cote / N as f64 * ciel::CORPS[c as usize].a * 0.0174533);
            }
        }
        (0.0, 1e7)
    }

    /// Une image : où est la caméra, quoi dessiner. Voir `PARAMS` et la page pour l'ordre des nombres.
    pub fn image(&mut self, p: &[f64; PARAMS], o: &mut Vec<f64>) {
        let [t, dt, corps, mut lon, mut lat, logd, tour, dhaut, w, h, pied, tete, fenetre, finesse, saut, pose] = *p;
        let corps = (corps as usize).min(9) as u8;
        let k = &CORPS[corps as usize];
        let d = 10f64.powf(logd);
        // 1. les horloges : si la fenêtre de temps contient trop de tours, l'astre ne tourne plus à l'écran (sinon, ce serait un stroboscope)
        let saute = t - self.avant.replace(t).unwrap_or(t);
        let retard = self.retard[corps as usize][0];
        for (c, r) in self.retard.iter_mut().enumerate() {
            for (q, r) in r.iter_mut().enumerate() {
                let per = [CORPS[c].jour, CORPS[c].an][q] * 86400.0;
                let vif = 1.0 - doux(1.0, 1.9, (fenetre / per).log10());
                if saut > 0.5 && vif > 0.0 {
                    *r = 0.0;
                } else {
                    *r += (1.0 - vif) * saute;
                }
                if vif >= 1.0 {
                    *r %= per;
                    if r.abs() > per / 2.0 {
                        *r -= per * r.signum();
                    }
                    *r *= 0.86;
                    if r.abs() < 1e-3 {
                        *r = 0.0;
                    }
                }
            }
        }
        let ph = |s: &Socle, c: u8, q: usize| t - s.retard[c as usize][q];
        // 2. le lieu regardé : il suit sa plaque sur des millions d'années ; et loin de l'astre, la caméra cesse de tourner avec lui
        let loin = doux((k.a * 7.0).log10(), (k.a * 15.0).log10(), logd);
        let tourne = saute - (self.retard[corps as usize][0] - retard);
        if loin > 0.0 && saut < 0.5 && pose < 0.5 {
            let sens = if corps == 2 || corps == 8 { -1.0 } else { 1.0 };
            lon -= sens * loin * ((tourne / (k.jour * 86400.0)) % 1.0) * 360.0;
        }
        let ici = ciel::surface(corps, lon, lat, 0.0).unite();
        let terre = corps == ciel::TERRE;
        if let (true, Some(q)) = (terre, &self.plaques) {
            if pose > 0.5 || loin > 0.0 {
                // on vient de choisir cet endroit : quelle plaque le porte à cet instant ?
                self.lieu = (ici, 0);
                for i in 1..=q.n {
                    let r = q.tour(i, t);
                    let v = quat(&[r[0], -r[1], -r[2], -r[3]], ici);
                    if q.dessous(v) == i {
                        self.lieu = (v, i);
                        break;
                    }
                }
            } else {
                let v = quat(&q.tour(self.lieu.1, t), self.lieu.0);
                if (v - ici).long() > 1e-13 {
                    (lon, lat) = lonlat(V3(v.0, v.1, v.2 * (k.a / k.b).powi(2)));
                }
            }
        }
        lon = (lon + 180.0).rem_euclid(360.0) - 180.0;
        let (sol, case) = self.hauteur(corps, lon, lat, t);
        let ou = [corps as f64, lon, lat, logd];
        if ou.iter().zip(self.cible.1).any(|(a, b)| (a - b).abs() > 1e-9) || (sol - self.cible.0).abs() > 0.6 * d || case < 0.9 * self.cible.2 {
            self.cible = (sol, ou, case);
        }
        let vrai_sol = self.cible.0;
        self.quota = if saut > 0.5 { usize::MAX } else { 10 };
        self.attend = false;
        self.sol = if saut > 0.5 || pose > 1.5 { vrai_sol } else { self.sol + (vrai_sol - self.sol) * (1.0 - (-dt * 5.0).exp()) };
        // 3. où sont les astres ; tout se compte depuis le centre de l'astre regardé
        let pos: [V3; 11] = std::array::from_fn(|c| if c == 10 { V3::default() } else { ciel::position_a(c as u8, t, ph(self, if c == 4 { 3 } else { c as u8 }, 1)) });
        let mut pos = pos;
        pos[4] = pos[3] + ciel::lune_de_la_terre(ph(self, 4, 1));
        let moi = pos[corps as usize];
        let rot: [M3; 11] = std::array::from_fn(|c| ciel::rotation_a(c as u8, t, if c == 4 { ph(self, 4, 1) } else { ph(self, c as u8, 0) }));
        let r = rot[corps as usize];
        let ex = 1.0 + 13.0 * doux(4.9, 7.0, logd);
        let enh = ciel::est_nord_haut(lon, lat);
        let b0 = M3(r.fois(enh.0), r.fois(enh.1), r.fois(enh.2));
        // 4. ce qu'on regarde : un point du sol, puis l'astre, puis (pour la Lune) la Terre, puis le Soleil, puis la Voie lactée
        let gal = V3::default() - moi + ciel::vers_centre_galaxie() * (8178.0 * ciel::PC);
        let mut vise = r.fois(ciel::surface(corps, lon, lat, self.sol * ex)) * (1.0 - doux((2.0 * k.a).log10(), (12.0 * k.a).log10(), logd));
        if corps == ciel::LUNE {
            vise = vise + (pos[3] - moi - vise) * doux(8.2, 9.6, logd);
        }
        let orb = if corps == ciel::LUNE { ciel::UA } else if corps == 0 { 1e9 } else { k.orbite };
        let ws = doux((orb * 0.03).log10(), (orb * 2.0).log10(), logd);
        vise = vise + (V3::default() - moi - vise) * ws;
        let wg = doux(18.5, 20.6, logd);
        vise = vise + (gal - vise) * wg;
        // 5. l'orientation : est-nord-haut, puis le plan des planètes, puis le plan de la Voie lactée
        let u = ciel::ecl(V3(0.0, 0.0, 1.0));
        let e = V3(1.0, 0.0, 0.0);
        let bs = M3(e, u.croix(e), u);
        let (gu, ge) = (ciel::pole_galaxie(), ciel::vers_centre_galaxie());
        let ge = (ge - gu * ge.scal(gu)).unite();
        let bg = M3(ge, gu.croix(ge), gu);
        let b = entre(&entre(&b0, &bs, ws), &bg, wg);
        let globe = doux(5.2, 6.9, logd);
        let haut = (0.72 + (1.36 - 0.72) * globe + (0.5 - 1.36) * ws.max(wg) * globe + dhaut).clamp(0.06, 1.5);
        let ((st, ct), (sh, ch)) = (tour.sin_cos(), haut.sin_cos());
        let devant = b.1 * ct + b.0 * st;
        let droite = b.0 * ct - b.1 * st;
        let arriere = b.2 * sh - devant * ch;
        let mut cam = vise + arriere * d;
        // jamais sous le sol
        if logd < 6.5 {
            let q = r.transposee().fois(cam);
            let (lo, la) = lonlat(V3(q.0, q.1, q.2 * (k.a / k.b).powi(2)));
            let dessous = self.hauteur(corps, lo, la, t).0 * ex + d * 0.03 + 1.7;
            let fond = ciel::surface(corps, lo, la, 0.0);
            let alt = (q - fond).scal(ciel::est_nord_haut(lo, la).2);
            if alt < dessous {
                cam = cam + b0.2 * (dessous - alt);
            }
        }
        let mut monte = arriere.croix(droite);
        let vis = (h - pied - tete).max(120.0);
        let f = (1.0 / (19f64.to_radians()).tan()) * vis.min(w * 1.45) / h;
        let (mut droite, mut arriere, mut f) = (droite, arriere, f);
        let ob = self.objectif;
        if ob[0] > 0.0 && ob[1] as u8 == corps && logd < 4.4 {
            // on glisse de la vue ordinaire à l'œil de l'objectif : place, axes et champ ensemble
            let enh = ciel::est_nord_haut(ob[2], ob[3]);
            let dir = |i: usize| r.fois(enh.0 * ob[i] + enh.1 * ob[i + 1] + enh.2 * ob[i + 2]).unite();
            let (dr, ar) = (dir(5), dir(8) * -1.0);
            cam = cam + (r.fois(ciel::surface(corps, ob[2], ob[3], ob[4])) - cam) * ob[0];
            let m = entre(&M3(droite, monte, arriere), &M3(dr, ar.croix(dr), ar), ob[0]);
            (droite, monte, arriere) = (m.0, m.1, m.2);
            f *= (ob[11] / f).powf(ob[0]);
        }
        let vue = Vue { t, d, ex, corps, rel: std::array::from_fn(|c| pos[c] - moi - cam), rot, droite, haut: monte, arriere, f, wh: [w, h], decale: (pied - tete) / h };
        // le bord de l'univers est centré sur nous, et grandit avec l'univers
        let gros = ciel::taille(t);
        // 6. la sortie
        o.clear();
        o.extend([lon, lat, self.sol, ex, sol, case, gros, haut]);
        for v in [droite, monte, arriere] {
            o.extend([v.0, v.1, v.2]);
        }
        o.extend([f, vue.decale, d]);
        // la caméra depuis le Soleil (mètres), la caméra depuis le centre de la Voie lactée
        let depuis = cam + moi;
        let dg = cam - gal;
        o.extend([depuis.0, depuis.1, depuis.2, dg.0, dg.1, dg.2]);
        let combien = o.len() + 2;
        o.extend([self.cible.0, 0.0, 0.0]);
        // les astres, du plus loin au plus près
        let mut ordre: Vec<u8> = (0..10).filter(|&c| t >= CORPS[c as usize].ne).collect();
        ordre.sort_by(|a, b| vue.rel[*b as usize].long().total_cmp(&vue.rel[*a as usize].long()));
        if t > ciel::DEBUT + 372_000.0 * ciel::AN && logd > 24.0 {
            ordre.insert(0, ciel::FOND);
        }
        let mut n = 0.0;
        for c in ordre {
            let fond = c == ciel::FOND;
            let taille = if fond { gros * 1000.0 } else { 1.0 };
            let ray = CORPS[c as usize].a * taille;
            let rel = if fond { V3::default() - depuis } else { vue.rel[c as usize] };
            let dist = rel.long();
            let px = ray / dist * f * h / 2.0;
            let (sx, sy, devant) = vue.ecran(rel);
            o.extend([c as f64, sx, sy, if devant { 1.0 } else { 0.0 }, px, dist, ray]);
            let mut poses = Vec::new();
            if px > 1.0 || dist < ray * 3.0 {
                self.choisir(&vue, c, rel, taille, finesse, &mut poses);
            }
            // de près à loin : juste ce qu'il faut pour la précision de profondeur
            let sur = ((dist - ray) / d).max(0.0);
            let hors = ((dist * dist - (0.985 * ray).powi(2)).max(0.0)).sqrt() / d;
            let pres = if fond { 0.01 } else if c == corps && logd < 6.8 { 0.02 } else { (sur * 0.6).max(0.004) };
            let loin = if fond { (dist + ray) / d * 1.05 } else { (hors * 1.2 + ray * 0.09 / d).min((dist + ray * 1.05) / d) };
            let soleil = (pos[0] - pos[c.min(9) as usize]).unite();
            o.extend([pres, loin, soleil.0, soleil.1, soleil.2]);
            let m = &vue.rot[c as usize];
            for l in [m.0, m.1, m.2] {
                o.extend([l.0, l.1, l.2]);
            }
            o.extend([taille / d, poses.len() as f64]);
            for q in poses {
                let v = (rel + m.fois(q.centre * taille)) * (1.0 / d);
                o.extend([q.id as f64, q.quarts as f64, q.version as f64, v.0, v.1, v.2]);
            }
            n += 1.0;
        }
        o[combien] = n;
        o[combien - 1] = self.attend as u8 as f64;
        self.vue = Some(vue);
    }

    /// Les tuiles à dessiner pour un astre : on descend tant qu'une case ferait plus de `finesse` pixels à l'écran, et tant qu'on sait mieux.
    fn choisir(&mut self, v: &Vue, c: u8, rel: V3, taille: f64, finesse: f64, o: &mut Vec<Pose>) {
        for x in 0..2 {
            match self.trouver((c, 0, x, 0), v.t) {
                Some(id) => {
                    self.descendre(v, c, rel, taille, finesse, id, o);
                }
                None => o.push(Pose { id: UNIS + c as u32 * 2 + x, quarts: 15, centre: V3::default(), version: self.epoque(c, v.t) }),
            }
        }
    }
    /// la Terre d'avant toute carte : une boule de lave, puis un océan
    fn epoque(&self, c: u8, t: f64) -> u32 {
        (c == ciel::TERRE && t < -4.4e9 * ciel::AN) as u32
    }
    fn descendre(&mut self, v: &Vue, c: u8, rel: V3, taille: f64, finesse: f64, id: u32, o: &mut Vec<Pose>) {
        let q = &self.tuiles[id as usize];
        let (ou, su, cote) = q.boite();
        let (niv, x, y) = (q.niv, q.x, q.y);
        let centre = ciel::surface(c, ou + cote / 2.0, su + cote / 2.0, 0.0);
        let ray = CORPS[c as usize].a;
        let demi = if niv == 0 { ray * 1.45 } else { ray * (cote * 0.5f64).to_radians() * 1.45 } + 9000.0 * v.ex;
        let w = rel + v.rot[c as usize].fois(centre * taille);
        let (dist, demi) = (w.long(), demi * taille);
        if niv > 1 && c != ciel::FOND {
            // hors du champ, ou derrière l'horizon
            let cos = -(w.scal(v.arriere)) / dist;
            let champ = (1.0 / v.f * (1.0 + (v.wh[0] / v.wh[1]).powi(2)).sqrt() * (1.0 + v.decale.abs())).atan();
            if dist > demi && cos.clamp(-1.0, 1.0).acos() - (demi / dist).asin() > champ {
                return;
            }
            let (cam, n) = ((V3::default() - rel).long(), v.rot[c as usize].fois(centre).unite());
            let horizon = (ray * 0.997 / cam).min(1.0).acos() + (demi / ray).min(1.5) + (2.0 * 9000.0 * v.ex / ray).sqrt().min(0.4);
            if (V3::default() - rel).unite().scal(n).clamp(-1.0, 1.0).acos() > horizon {
                return;
            }
        }
        let case = ray * taille * cote.to_radians() / N as f64;
        let px = case / (dist - demi * 0.7).max(case) * v.f * v.wh[1] / 2.0;
        let mut quarts = 15;
        if px > finesse && niv < 24 {
            for k in 0..4u32 {
                if let Some(e) = self.trouver((c, niv + 1, 2 * x + (k & 1), 2 * y + (k >> 1)), v.t) {
                    // pas plus de quelques tuiles neuves par image : en attendant, la grosse case reste
                    if !self.pretes.contains(&e) {
                        if self.quota == 0 {
                            self.attend = true;
                            continue;
                        }
                        self.quota -= 1;
                        self.pretes.insert(e);
                    }
                    quarts &= !(1 << k);
                    self.descendre(v, c, rel, taille, finesse, e, o);
                }
            }
        }
        if quarts != 0 {
            let s = self.tuiles[id as usize].tranche(v.t).unwrap() as u32;
            let mer = if c == ciel::TERRE && v.t > -8e5 * ciel::AN { ((ciel::mer(v.t) / 4.0).round() * 4.0 + 512.0) as u32 } else { 512 };
            let cache = if niv < 11 { 0 } else { self.masques.iter().filter(|m| v.t >= m.debut).count() as u32 };
            o.push(Pose { id, quarts, centre, version: s | mer << 9 | cache << 20 });
        }
    }

    /// Ce que la carte graphique garde d'une tuile, à l'instant de la dernière image. Rend : 4 décalages de quarts + total, le fond,
    /// 65 × 4 et 65 × 4 nombres (les colonnes et les lignes), puis 3 nombres par rectangle : bornes, hauteur, couleur.
    pub fn donnees(&mut self, id: u32, o: &mut Vec<f32>) {
        o.clear();
        let t = self.vue.as_ref().map_or(0.0, |v| v.t);
        let (tuile, bandes) = if id >= UNIS { (Tuile { corps: ((id - UNIS) / 2) as u8, x: (id - UNIS) % 2, bords: vec![-1e30, 1e30], ..Default::default() }, true) } else { (self.tuiles[id as usize].clone(), false) };
        let c = tuile.corps;
        let k = &CORPS[c as usize];
        // (bornes, hauteur, couleur) avant découpe
        let mut l: Vec<([u8; 4], f32, [u8; 3])> = Vec::new();
        if bandes {
            let base = if self.epoque(c, t) == 1 { [214, 84, 34] } else { k.couleur };
            let n = match c { 6 => 13, 7 => 9, _ => 1 };
            for i in 0..n {
                let q = |i: usize| (N * i / n) as u8;
                let g = if i % 2 == 1 { 0.8 } else { 1.0 };
                l.push(([0, 64, q(i), q(i + 1)], 0.0, base.map(|v| (v as f32 * g) as u8)));
            }
        } else {
            let s = tuile.tranche(t).unwrap_or(0) as u16;
            let mer = if c == ciel::TERRE && t > -8e5 * ciel::AN { ((ciel::mer(t) / 4.0).round() * 4.0) as f32 } else { 0.0 };
            let (ou, su, cote) = tuile.boite();
            let pal = self.pals[tuile.pal].clone();
            let masques: Vec<Masque> = if tuile.niv < 11 { Vec::new() } else { self.masques.iter().filter(|m| m.corps == c && t >= m.debut).copied().collect() };
            for r in self.rects(id).to_vec() {
                if r.t[0] > s || s >= r.t[1] {
                    continue;
                }
                let mut h = tuile.metres(r.h as f32);
                let mut coul = pal.get(r.m as usize).copied().unwrap_or([128; 3]);
                if mer != 0.0 && h < 0.0 && h >= mer {
                    coul = [188, 180, 140];
                } else if h >= 0.0 && h < mer && tuile.niv < 12 {
                    coul = [109, 189, 214];
                }
                for m in &masques {
                    // la colonne tombe dans la place du vrai lieu : le sol nu seulement
                    let f = |a: u8, b: u8| (a as f64 + b as f64) / 2.0 / N as f64 * cote;
                    let (e, n) = ((ou + f(r.x[0], r.x[1]) - m.lon) * 111_320.0 * m.lat.to_radians().cos(), (su + f(r.z[0], r.z[1]) - m.lat) * 111_132.0);
                    let (sa, ca) = (-m.cap).to_radians().sin_cos();
                    if (ca * e + sa * n).abs() < m.demi[0] && (sa * e - ca * n).abs() < m.demi[1] {
                        h = h.min(m.sol);
                    }
                }
                l.push(([r.x[0], r.x[1], r.z[0], r.z[1]], h, coul));
            }
        }
        // une grande boîte posée sur une boule se coupe en morceaux de 5,6° au plus ; et rien ne traverse le milieu de la tuile
        let max = (2usize << tuile.niv.min(4)).min(32) as u8;
        let mut quarts: [Vec<[f32; 3]>; 4] = Default::default();
        for (b, h, c) in &l {
            let coupe = |a: u8, b: u8| {
                let mut v = vec![a];
                let mut x = a;
                while x < b {
                    x = (x / max * max + max).min(b);
                    v.push(x);
                }
                v
            };
            let (xs, zs) = (coupe(b[0], b[1]), coupe(b[2], b[3]));
            for zw in zs.windows(2) {
                for xw in xs.windows(2) {
                    let q = (xw[0] >= 32) as usize + 2 * (zw[0] >= 32) as usize;
                    quarts[q].push([f32::from_bits(u32::from_le_bytes([xw[0], xw[1], zw[0], zw[1]])), *h, f32::from_bits(u32::from_le_bytes([c[0], c[1], c[2], 255]))]);
                }
            }
        }
        let mut n = 0.0;
        for q in &quarts {
            o.push(n);
            n += q.len() as f32;
        }
        o.push(n);
        let bas = l.iter().map(|r| r.1).fold(f32::MAX, f32::min);
        o.push(bas - if tuile.niv > 12 { 12.0 } else { 120.0 + bas.abs() * 0.1 });
        let (ou, su, cote) = tuile.boite();
        let bord = |lat: f64| ciel::surface(c, 0.0, lat, 0.0);
        let (l0, p0) = ((ou + cote / 2.0).to_radians(), if bandes { V3(0.0, 0.0, 0.0) } else { bord(su + cote / 2.0) });
        for i in 0..=N {
            let a = (ou + cote * i as f64 / N as f64).to_radians();
            // cos a - cos l0, sans perdre de chiffres quand les deux se touchent
            let (dc, ds) = (-2.0 * ((a + l0) / 2.0).sin() * ((a - l0) / 2.0).sin(), 2.0 * ((a + l0) / 2.0).cos() * ((a - l0) / 2.0).sin());
            o.extend([a.cos(), a.sin(), p0.0 * dc, p0.0 * ds].map(|v| v as f32));
        }
        for i in 0..=N {
            let la = su + cote * i as f64 / N as f64;
            let q = bord(la);
            let (s, co) = la.to_radians().sin_cos();
            o.extend([q.0 - p0.0, q.2 - p0.2, co, s].map(|v| v as f32));
        }
        o.extend(quarts.iter().flatten().flatten());
    }

    /// Où tombe un point du sol dans la dernière image : écran (x, y), visible, distance ; puis sa place et ses axes (est tourné de
    /// `cap`, haut, l'autre) pour y dessiner un vrai lieu.
    pub fn point(&self, c: u8, lon: f64, lat: f64, alt: f64, cap: f64, o: &mut Vec<f64>) {
        o.clear();
        let Some(v) = &self.vue else { return };
        let m = &v.rot[c as usize];
        let ex = if c == v.corps { v.ex } else { 14.0 };
        let q = v.rel[c as usize] + m.fois(ciel::surface(c, lon, lat, alt * ex));
        let e = ciel::est_nord_haut(lon, lat);
        let (x, y, devant) = v.ecran(q);
        let n = m.fois(e.2);
        // caché par la boule ?
        let vu = devant && (q.unite().scal(n) < 0.03 * (alt.abs() * ex / 9000.0 + 0.2) || v.d < 5e4);
        let (sa, ca) = (-cap).to_radians().sin_cos();
        let (est, autre) = (m.fois(e.0 * ca + e.1 * sa), m.fois(e.0 * sa - e.1 * ca));
        let k = 1.0 / v.d;
        o.extend([x, y, if vu { 1.0 } else { 0.0 }, q.long()]);
        for w in [q * k, est * k, n * k, autre * k] {
            o.extend([w.0, w.1, w.2]);
        }
    }
}
impl Vue {
    /// pixels, depuis le coin en haut à gauche
    fn ecran(&self, q: V3) -> (f64, f64, bool) {
        let z = -q.scal(self.arriere);
        let (w, h) = (self.wh[0], self.wh[1]);
        let z1 = if z.abs() < 1e-9 { 1e-9 } else { z };
        ((q.scal(self.droite) / z1 * self.f * h / w + 1.0) * w / 2.0, (1.0 - q.scal(self.haut) / z1 * self.f - self.decale) * h / 2.0, z > 0.0)
    }
}

/// Les portes pour la page : on écrit dans `s_entree`, on appelle, on lit `s_sortie`.
mod portes {
    use super::*;
    use std::cell::RefCell;
    #[derive(Default)]
    struct Etat {
        s: Socle,
        e: Vec<u8>,
        o: Vec<f64>,
        f: Vec<f32>,
    }
    thread_local!(static E: RefCell<Etat> = RefCell::new(Etat::default()));
    #[no_mangle]
    pub extern "C" fn s_entree(n: i32) -> i32 {
        E.with_borrow_mut(|e| {
            e.e.clear();
            // aligné sur 8 octets : la page y pose des f64
            e.e.resize(n.clamp(0, 1 << 26) as usize + 8, 0);
            (e.e.as_ptr() as usize as i32 + 7) & !7
        })
    }
    fn lus(e: &Etat, n: usize) -> Vec<u8> {
        let d = (8 - e.e.as_ptr() as usize % 8) % 8;
        e.e[d..(d + n).min(e.e.len())].to_vec()
    }
    fn nombres(e: &Etat, n: usize) -> Vec<f64> {
        lus(e, n * 8).chunks_exact(8).map(|v| f64::from_le_bytes(v.try_into().unwrap())).collect()
    }
    /// quoi : 0 une branche .s4 (rend le nombre de tuiles), 1 les plaques. -1 si c'est abîmé.
    #[no_mangle]
    pub extern "C" fn s_charger(quoi: i32, n: i32) -> i32 {
        E.with_borrow_mut(|e| {
            let o = lus(e, n as usize);
            if quoi == 1 { if e.s.charger_plaques(&o) { 1 } else { -1 } } else { e.s.charger(&o).map_or(-1, |n| n as i32) }
        })
    }
    /// 16 nombres en entrée → la taille de la sortie (f64)
    #[no_mangle]
    pub extern "C" fn s_image() -> i32 {
        E.with_borrow_mut(|e| {
            let p = nombres(e, PARAMS);
            let mut o = std::mem::take(&mut e.o);
            e.s.image(&p.try_into().unwrap_or([0.0; PARAMS]), &mut o);
            e.o = o;
            e.o.len() as i32
        })
    }
    #[no_mangle]
    pub extern "C" fn s_sortie() -> i32 {
        E.with_borrow(|e| e.o.as_ptr() as usize as i32)
    }
    /// les données d'une tuile → leur nombre (f32), à lire dans `s_donnees`
    #[no_mangle]
    pub extern "C" fn s_tuile(id: i32) -> i32 {
        E.with_borrow_mut(|e| {
            let mut f = std::mem::take(&mut e.f);
            e.s.donnees(id as u32, &mut f);
            e.f = f;
            e.f.len() as i32
        })
    }
    #[no_mangle]
    pub extern "C" fn s_donnees() -> i32 {
        E.with_borrow(|e| e.f.as_ptr() as usize as i32)
    }
    /// entrée : astre, longitude, latitude, altitude, cap → 16 nombres
    #[no_mangle]
    pub extern "C" fn s_point() -> i32 {
        E.with_borrow_mut(|e| {
            let p = nombres(e, 5);
            let mut o = std::mem::take(&mut e.o);
            e.s.point(p[0] as u8, p[1], p[2], p[3], p[4], &mut o);
            e.o = o;
            e.o.len() as i32
        })
    }
    /// entrée : astre, longitude, latitude, cap, demi-largeur, demi-profondeur, sol, début. Dès cet instant, le bâti grossier s'y efface.
    #[no_mangle]
    pub extern "C" fn s_masque() {
        E.with_borrow_mut(|e| {
            let p = nombres(e, 8);
            e.s.masques.push(Masque { corps: p[0] as u8, lon: p[1], lat: p[2], cap: p[3], demi: [p[4], p[5]], sol: p[6] as f32, debut: p[7] });
        })
    }
    /// l'objectif par lequel on regarde : voir `Socle::objectif`
    #[no_mangle]
    pub extern "C" fn s_objectif() {
        E.with_borrow_mut(|e| {
            if let Ok(p) = nombres(e, OBJECTIF).try_into() {
                e.s.objectif = p;
            }
        })
    }
    /// l'orbite d'un astre à l'instant de la dernière image : n points (3 f32), en rayons d'orbite
    #[no_mangle]
    pub extern "C" fn s_orbite(c: i32, t: f64, n: i32) -> i32 {
        E.with_borrow_mut(|e| {
            let k = CORPS[c as usize].orbite;
            e.f = ciel::orbite(c as u8, t, n as usize).iter().flat_map(|v| [v.0 / k, v.1 / k, v.2 / k].map(|x| x as f32)).collect();
            e.f.len() as i32
        })
    }
    /// tuiles lues, rectangles lus
    #[no_mangle]
    pub extern "C" fn s_compte(q: i32) -> i32 {
        E.with_borrow(|e| if q == 0 { e.s.compte().0 as i32 } else { e.s.compte().1 as i32 })
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    fn branche(n: &str) -> Vec<u8> {
        let d = std::env::var("SOCLE").unwrap_or_else(|_| concat!(env!("CARGO_MANIFEST_DIR"), "/../../public/data/espace-temps/socle").into());
        std::fs::read(format!("{d}/{n}")).unwrap_or_else(|e| panic!("{d}/{n} : {e}"))
    }
    fn params(t: f64, lon: f64, lat: f64, logd: f64) -> [f64; PARAMS] {
        [t, 0.016, 3.0, lon, lat, logd, 0.3, 0.0, 390.0, 800.0, 150.0, 90.0, 3600.0, 4.0, 1.0, 2.0]
    }

    #[test]
    fn une_tuile_revient_pareille() {
        let mut g = 7u32;
        let mut hasard = || {
            g = g.wrapping_mul(1664525).wrapping_add(1013904223);
            g >> 16
        };
        let t = 5;
        let (mut h, mut c) = (vec![0f32; N * N * t], vec![0u8; N * N * t]);
        for _ in 0..60 {
            let (x, z, s, v) = (hasard() as usize % N, hasard() as usize % N, hasard() as usize % t, hasard() as f32 % 9000.0 - 4000.0);
            for i in s..t {
                for a in z..(z + 20).min(N) {
                    for b in x..(x + 15).min(N) {
                        h[b + N * (a + N * i)] = v;
                        c[b + N * (a + N * i)] = (v.abs() as usize % 40) as u8;
                    }
                }
            }
        }
        let pal: Vec<[f32; 3]> = (0..40).map(|i| [i as f32 * 6.0; 3]).collect();
        let n = Chantier { h: &h, c: &c, t, pal: &pal, tol: (0.4, 1.0) }.ranger();
        let (o, combien) = ecrire_tuile(&n, t);
        let r = lire_tuile(&o, t).unwrap();
        assert_eq!(r.len(), combien);
        let mut vus = vec![0; h.len()];
        for r in &r {
            for i in r.t[0]..r.t[1] {
                for a in r.z[0]..r.z[1] {
                    for b in r.x[0]..r.x[1] {
                        let k = b as usize + N * (a as usize + N * i as usize);
                        vus[k] += 1;
                        assert!((h[k] - r.h as f32).abs() <= 1.0);
                        assert_eq!(c[k], r.m);
                    }
                }
            }
        }
        assert!(vus.iter().all(|&v| v == 1), "chaque case a un rectangle, et un seul");
        // abîmé : jamais de panique
        for i in 0..o.len() {
            let mut a = o.clone();
            a[i] ^= 0x55;
            let _ = lire_tuile(&a, t);
            let _ = lire_tuile(&o[..i], t);
        }
    }

    /// Le trajet d'un coin de rue jusqu'à la carte graphique, refait en f32 comme dans le dessin, contre le calcul exact.
    #[test]
    fn un_mur_ne_se_decale_pas_a_l_ecran() {
        let mut s = Socle::default();
        s.charger(&branche("terre.s4")).unwrap();
        s.charger(&branche("terre-6.s4")).unwrap();
        s.charger(&branche("paris.s4")).unwrap();
        s.charger(&branche("paris-rues.s4")).unwrap();
        let (mut o, mut f) = (Vec::new(), Vec::new());
        let (mut pire, mut combien) = (0f64, 0);
        for (t, logd) in [(1.7987e9, 2.0), (1.7987e9 - 86400.0 * 9000.3, 2.0), (1.7987e9, 3.0), (-3.0e9, 2.3)] {
            let p = params(t, 2.3499, 48.853, logd);
            s.image(&p, &mut o);
            let v = s.vue.clone().unwrap();
            // la Terre est dessinée en dernier : ses tuiles finissent la liste
            let n = o.len();
            let mut k = n;
            let mut poses = Vec::new();
            while k >= 6 && o[k - 6] < s.tuiles.len() as f64 && o[k - 6].fract() == 0.0 && o[k - 5] > 0.0 && o[k - 5] < 16.0 && o[k - 5].fract() == 0.0 {
                poses.push([o[k - 6], o[k - 3], o[k - 2], o[k - 1]]);
                k -= 6;
            }
            for q in poses {
                let id = q[0] as u32;
                if s.tuiles[id as usize].niv < 15 {
                    continue;
                }
                s.donnees(id, &mut f);
                let (ou, su, cote) = s.tuiles[id as usize].boite();
                let (a, b) = (&f[6..6 + 65 * 4], &f[6 + 65 * 4..6 + 130 * 4]);
                let m = v.rot[3];
                let m32 = [m.0, m.1, m.2].map(|l| [l.0 as f32, l.1 as f32, l.2 as f32]);
                let e = (1.0 / v.d) as f32;
                for (i, j) in [(0usize, 0usize), (17, 40), (64, 64), (3, 61)] {
                    let h = 21.5f32;
                    let (a, b) = (&a[4 * i..4 * i + 4], &b[4 * j..4 * j + 4]);
                    let l = [a[2] + b[0] * a[0] + b[2] * a[0] * h, a[3] + b[0] * a[1] + b[2] * a[1] * h, b[1] + b[3] * h];
                    let ecran: [f32; 3] = std::array::from_fn(|r| q[1 + r] as f32 + e * (m32[r][0] * l[0] + m32[r][1] * l[1] + m32[r][2] * l[2]));
                    let vrai = v.rel[3] + m.fois(ciel::surface(3, ou + cote * i as f64 / 64.0, su + cote * j as f64 / 64.0, h as f64));
                    let vrai = [vrai.0, vrai.1, vrai.2];
                    for r in 0..3 {
                        pire = pire.max((ecran[r] as f64 * v.d - vrai[r]).abs());
                        combien += 1;
                    }
                }
            }
        }
        println!("à l'écran, un mur de Paris est à {:.3} mm près de sa vraie place ({combien} mesures)", pire * 1000.0);
        assert!(combien > 300 && pire < 0.002, "{pire} m, {combien}");
    }

    #[test]
    fn il_y_a_toujours_une_reponse() {
        let mut s = Socle::default();
        for n in ["terre.s4", "passe-0.s4", "passe-3.s4", "ancien.s4"] {
            s.charger(&branche(n)).unwrap();
        }
        assert!(s.charger_plaques(&branche("plaques.bin")));
        let mut o = Vec::new();
        for ma in [0.0, 1.0, 50.0, 200.0, 300.0, 700.0, 2500.0, 4450.0, 5000.0, 13000.0] {
            for logd in [1.0, 4.0, 7.3, 9.5, 11.5, 17.0, 20.0, 26.5] {
                s.image(&params(-ma * 1e6 * ciel::AN, 2.35, 48.85, logd), &mut o);
                assert!(o.iter().all(|v| v.is_finite()), "{ma} millions d'années, 10^{logd} m");
            }
        }
    }

    #[test]
    fn paris_derive_et_revient() {
        let mut s = Socle::default();
        assert!(s.charger_plaques(&branche("plaques.bin")));
        let mut o = Vec::new();
        s.image(&params(0.0, 2.35, 48.85, 6.0), &mut o);
        let mut q = params(-200e6 * ciel::AN, o[0], o[1], 6.0);
        q[15] = 0.0;
        s.image(&q, &mut o);
        // le service GPlates, avec le même modèle, dit 5,60° est et 36,32° nord
        assert!((o[0] - 5.5985).abs() < 0.3 && (o[1] - 36.3215).abs() < 0.3, "{} {}", o[0], o[1]);
        let mut q = params(0.0, o[0], o[1], 6.0);
        q[15] = 0.0;
        s.image(&q, &mut o);
        assert!((o[0] - 2.35).abs() < 1e-9 && (o[1] - 48.85).abs() < 1e-9, "{} {}", o[0], o[1]);
    }
}
