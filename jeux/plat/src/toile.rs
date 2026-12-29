//! Dessiner des images point par point : tout ce que montre le monde à plat est fait ici, en code.
pub type C = [u8; 4];
pub const RIEN: C = [0; 4];
pub const fn c(x: u32) -> C { [(x >> 16) as u8, (x >> 8) as u8, x as u8, 255] }
pub fn mele(a: C, b: C, k: f32) -> C { let k = k.clamp(0.0, 1.0); std::array::from_fn(|i| (a[i] as f32 + (b[i] as f32 - a[i] as f32) * k).round() as u8) }

/// Un hasard toujours pareil, de 0 à 1.
pub fn sort(x: i32, y: i32) -> f32 { let mut n = (x.wrapping_mul(374761393)).wrapping_add(y.wrapping_mul(668265263)).wrapping_add(1013904223) as u32; n = (n ^ n >> 13).wrapping_mul(1274126177); (n ^ n >> 16) as f32 / u32::MAX as f32 }
/// Une ligne de crête qui se referme sur elle-même tous les `p` points : 0 à 1.
pub fn crete(x: i32, p: i32, graine: i32, vagues: &[(i32, f32)]) -> f32 { vagues.iter().enumerate().map(|(i, (n, a))| { let f = x as f32 / p as f32 * *n as f32; let (k, t) = (f.floor() as i32, f.fract()); let t = t * t * (3.0 - 2.0 * t); let h = |k: i32| sort(k.rem_euclid(*n), graine + i as i32 * 97); a * (h(k) + (h(k + 1) - h(k)) * t) }).sum() }

pub struct Toile { pub l: i32, pub h: i32, pub d: Vec<C> }
impl Toile {
    pub fn new(l: i32, h: i32) -> Self { Self { l, h, d: vec![RIEN; (l * h) as usize] } }
    /// En largeur, l'image se répète : ce qui dépasse d'un côté revient de l'autre.
    pub fn p(&mut self, x: i32, y: i32, v: C) -> &mut Self { if y >= 0 && y < self.h { let i = (y * self.l + x.rem_euclid(self.l)) as usize; self.d[i] = v; } self }
    pub fn lire(&self, x: i32, y: i32) -> C { if y < 0 || y >= self.h { RIEN } else { self.d[(y * self.l + x.rem_euclid(self.l)) as usize] } }
    pub fn rect(&mut self, x: i32, y: i32, l: i32, h: i32, v: C) -> &mut Self { for j in y..y + h { for i in x..x + l { self.p(i, j, v); } } self }
    /// Une boule de feuillage : trois tons, éclairée d'en haut à gauche, bord dentelé.
    pub fn boule(&mut self, cx: i32, cy: i32, r: i32, tons: [C; 3]) -> &mut Self {
        for y in -r..=r { for x in -r..=r { let d = ((x * x + y * y) as f32).sqrt() + sort(cx + x, cy + y) * 1.6; if d > r as f32 { continue; } let l = (-x - y * 2) as f32 / r as f32 + sort(cy + y * 3, cx + x) * 0.5; self.p(cx + x, cy + y, if l > 1.15 { tons[0] } else if l > -0.75 { tons[1] } else { tons[2] }); } } self
    }
    /// Un dessin écrit en lettres : une ligne par rangée, une lettre par couleur, « . » pour rien.
    pub fn lettres(&mut self, x: i32, y: i32, l: &[&str], pal: &[(char, u32)]) -> &mut Self { for (j, r) in l.iter().enumerate() { for (i, k) in r.chars().enumerate() { if let Some(v) = pal.iter().find(|p| p.0 == k) { self.p(x + i as i32, y + j as i32, c(v.1)); } } } self }
    /// Les points vides prennent la couleur de leurs voisins : vue de loin ou de biais, l'image n'a pas de liseré noir.
    pub fn png(mut self) -> Vec<u8> {
        for _ in 0..6 { let a = Toile { l: self.l, h: self.h, d: self.d.clone() }; for y in 0..self.h { for x in 0..self.l { let v = a.lire(x, y); if v[3] != 0 || v[0] | v[1] | v[2] != 0 { continue; } let q: Vec<C> = [(1, 0), (-1, 0), (0, 1), (0, -1)].iter().map(|(i, j)| a.lire(x + i, y + j)).filter(|v| v[0] | v[1] | v[2] != 0).collect(); if q.is_empty() { continue; } let m: [u32; 3] = std::array::from_fn(|i| q.iter().map(|v| v[i] as u32).sum::<u32>() / q.len() as u32); self.p(x, y, [m[0] as u8, m[1] as u8, m[2] as u8, 0]); } } }
        let mut o = vec![]; { let mut e = png::Encoder::new(&mut o, self.l as u32, self.h as u32); e.set_color(png::ColorType::Rgba); e.set_depth(png::BitDepth::Eight); e.set_compression(png::Compression::Best); let d: Vec<u8> = self.d.into_iter().flatten().collect(); e.write_header().unwrap().write_image_data(&d).unwrap(); } o
    }
}
