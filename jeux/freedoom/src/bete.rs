//! Le corps de Tic ici : un petit personnage dessiné comme les monstres, huit vues et la palette du jeu. Modelé et peint par ce fichier, rien d'emprunté. Il n'est pas dans le moteur : rien ne le blesse, rien ne le tue.
use crate::wad::Image;
pub const NOM: &str = "TIC_"; /// Sa taille, en unités du jeu.
pub const LARGE: f64 = 20.0; pub const HAUT: f64 = 28.0;
type P = [f64; 3];
fn boule(p: P, c: P, r: P) -> f64 { let q = [(p[0] - c[0]) / r[0], (p[1] - c[1]) / r[1], (p[2] - c[2]) / r[2]]; ((q[0] * q[0] + q[1] * q[1] + q[2] * q[2]).sqrt() - 1.0) * r[0].min(r[1]).min(r[2]) }
fn boite(p: P, a: P, b: P) -> f64 { (0..3).map(|i| (a[i] - p[i]).max(p[i] - b[i])).fold(f64::MIN, f64::max) }
/// La matière à cet endroit (devant, à sa gauche, en haut) et sa distance. `pas` : -1, 0, 1, le pied qui avance.
fn corps(p: P, pas: f64) -> (f64, [f64; 3]) {
    let l = pas.abs(); let mut m = (boule(p, [0.0, 0.0, 14.5 + l], [7.5, 9.0, 9.5]), [92.0, 128.0, 60.0]); let mut avec = |d: f64, c: [f64; 3]| if d < m.0 { m = (d, c); };
    for s in [-1.0, 1.0] { let a = s * pas * 4.0; avec(boite(p, [a - 3.5, s * 4.0 - 2.5, 0.0], [a + 4.5, s * 4.0 + 2.5, 6.5]), [70.0, 84.0, 44.0]); avec(boule(p, [-a * 0.7, s * 9.5, 13.0 + l], [2.0, 1.8, 4.5]), [80.0, 106.0, 50.0]); avec(boule(p, [0.0, s * 4.5, 25.0 + l], [1.6, 1.6, 3.0]), [214.0, 176.0, 60.0]); avec(boule(p, [6.2, s * 3.2, 21.3 + l], [1.6, 1.7, 1.5]), [250.0, 246.0, 230.0]); avec(boule(p, [7.6, s * 3.1, 21.3 + l], [0.9, 0.9, 0.9]), [18.0, 14.0, 12.0]); }
    // son cadran, le même partout
    let z = 13.5 + l; avec(boite(p, [5.0, -5.5, z - 5.5], [8.6, 5.5, z + 5.5]), [242.0, 150.0, 40.0]); avec(boite(p, [5.0, -4.0, z - 4.0], [9.2, 4.0, z + 4.0]), [255.0, 240.0, 210.0]); avec(boite(p, [5.0, -0.6, z - 0.6], [9.8, 0.6, z + 3.6]), [40.0, 26.0, 18.0]); avec(boite(p, [5.0, -0.6, z - 0.6], [9.8, 2.8, z + 0.6]), [40.0, 26.0, 18.0]); m
}
fn vue(r: usize, pas: f64, pal: &[[u8; 3]]) -> Image {
    let (s, c) = (r as f64 * std::f64::consts::FRAC_PI_4).sin_cos(); let (l, h) = (30usize, 32usize); let mut im = Image::vide(l, h); im.ox = l as i32 / 2; im.oy = h as i32 - 1;
    for y in 0..h { for x in 0..l {
        let (u, z) = (x as f64 + 0.5 - l as f64 / 2.0, (h - 1 - y) as f64 + 0.5); let en = |d: f64| [-u * s + d * c, u * c + d * s, z]; let mut d = 16.0; while d > -16.0 && corps(en(d), pas).0 > 0.0 { d -= 0.2; } if d <= -16.0 { continue; }
        let q = en(d); let (_, t) = corps(q, pas); let g = |i: usize| { let (mut a, mut b) = (q, q); a[i] += 0.3; b[i] -= 0.3; corps(a, pas).0 - corps(b, pas).0 }; let n = [g(0), g(1), g(2)]; let k = (n[0] * n[0] + n[1] * n[1] + n[2] * n[2]).sqrt().max(1e-6); let (nx, nd) = ((-n[0] * s + n[1] * c) / k, (n[0] * c + n[1] * s) / k);
        // la lumière vient d'en haut à gauche ; un grain d'un point sur deux, comme les dessins d'époque
        let e = 0.5 + 0.28 * nd.max(0.0) + 0.3 * (n[2] / k) - 0.12 * nx + if (x + y) % 2 == 0 { 0.03 } else { -0.03 }; let v = t.map(|a| (a * e.clamp(0.25, 1.0) * 1.12).min(255.0));
        im.p[y * l + x] = (0..pal.len()).min_by_key(|i| (0..3).map(|k| { let d = pal[*i][k] as f64 - v[k]; (d * d * [3.0, 4.0, 2.0][k]) as i64 }).sum::<i64>()).map(|i| i as u8);
    } }
    im
}
/// Posé (A), et deux pas (B, C), nommés comme les images du jeu.
pub fn images(pal: &[[u8; 3]]) -> Vec<(String, Image)> { ["A", "B", "C"].iter().zip([0.0, 1.0, -1.0]).flat_map(|(n, p)| (0..8).map(move |r| (format!("{NOM}{n}{}", r + 1), vue(r, p, pal)))).collect() }

#[cfg(test)]
mod essais {
    use super::*;
    /// Une planche des vingt-quatre vues, pour les regarder : PLANCHE=fichier.png cargo test
    #[test] fn planche() {
        let gris: Vec<[u8; 3]> = (0..216).map(|i| [(i % 6 * 51) as u8, (i / 6 % 6 * 51) as u8, (i / 36 * 51) as u8]).collect(); let pal = std::env::var("WAD").ok().and_then(|f| crate::wad::Wad::ouvrir(&f).ok()).map_or(gris, |w| w.palette.clone()); let l = images(&pal); assert_eq!(l.len(), 24); assert!(l.iter().all(|(_, i)| i.p.iter().flatten().count() > 250));
        let mut p = Image::vide(30 * 8, 32 * 3); for (k, (_, i)) in l.iter().enumerate() { for y in 0..32 { for x in 0..30 { p.p[(k / 8 * 32 + y) * 240 + k % 8 * 30 + x] = i.p[y * 30 + x]; } } } if let Ok(f) = std::env::var("PLANCHE") { std::fs::write(f, crate::wad::png(&p, &pal)).unwrap(); }
    }
}
