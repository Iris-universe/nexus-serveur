//! Lire un fichier WAD : ses morceaux, ses niveaux, ses images et ses sons. Écrit d'après la description publique du format (doomwiki.org), sans code du moteur.
use std::collections::HashMap;

pub struct Wad { o: Vec<u8>, pub l: Vec<(String, usize, usize)>, noms: HashMap<String, usize>, pub palette: Vec<[u8; 3]> }
fn u16a(b: &[u8], i: usize) -> u16 { u16::from_le_bytes([b[i], b[i + 1]]) }
fn i16a(b: &[u8], i: usize) -> i32 { i16::from_le_bytes([b[i], b[i + 1]]) as i32 }
fn i32a(b: &[u8], i: usize) -> i32 { i32::from_le_bytes(b[i..i + 4].try_into().unwrap()) }
fn nom(b: &[u8]) -> String { b.iter().take(8).take_while(|c| **c != 0).map(|c| c.to_ascii_uppercase() as char).collect() }

/// Une image : des rangs de palette, None = transparent ; (ox, oy) : où est son point d'accroche.
#[derive(Clone)] pub struct Image { pub l: usize, pub h: usize, pub ox: i32, pub oy: i32, pub p: Vec<Option<u8>> }
impl Image { pub fn vide(l: usize, h: usize) -> Self { Self { l, h, ox: 0, oy: 0, p: vec![None; l * h] } } }

pub struct Chose { pub x: i32, pub y: i32, pub angle: i32, pub genre: i32 }
pub struct Trait { pub a: usize, pub b: usize, pub drapeaux: i32, pub special: i32, pub marque: i32, pub cotes: [Option<usize>; 2] }
pub struct Cote { pub ox: i32, pub oy: i32, pub haut: String, pub bas: String, pub milieu: String, pub secteur: usize }
pub struct Secteur { pub sol: i32, pub plafond: i32, pub f_sol: String, pub f_plafond: String, pub lumiere: i32, pub marque: i32 }
pub struct Noeud { pub x: i32, pub y: i32, pub dx: i32, pub dy: i32, pub enfants: [u16; 2] }
pub struct Carte { pub choses: Vec<Chose>, pub traits: Vec<Trait>, pub cotes: Vec<Cote>, pub points: Vec<[i32; 2]>, pub segs: Vec<(usize, usize, usize, usize)>, pub ssecteurs: Vec<(usize, usize)>, pub noeuds: Vec<Noeud>, pub secteurs: Vec<Secteur> }

impl Wad {
    pub fn ouvrir(f: &str) -> std::io::Result<Self> {
        let o = std::fs::read(f)?; let faux = || std::io::Error::other("ce n'est pas un WAD"); if o.len() < 12 || &o[1..4] != b"WAD" { return Err(faux()); }
        let (n, d) = (i32a(&o, 4) as usize, i32a(&o, 8) as usize); if d + n * 16 > o.len() { return Err(faux()); }
        let l: Vec<_> = (0..n).map(|i| { let q = d + i * 16; (nom(&o[q + 8..q + 16]), i32a(&o, q) as usize, i32a(&o, q + 4) as usize) }).collect(); if l.iter().any(|x| x.1 + x.2 > o.len() && x.2 > 0) { return Err(faux()); }
        let noms = l.iter().enumerate().map(|(i, x)| (x.0.clone(), i)).collect(); let mut w = Wad { o, l, noms, palette: vec![] }; w.palette = w.lire("PLAYPAL").ok_or_else(faux)?[..768].chunks(3).map(|c| [c[0], c[1], c[2]]).collect(); Ok(w)
    }
    pub fn rang(&self, n: &str) -> Option<usize> { self.noms.get(n).copied() }
    pub fn morceau(&self, i: usize) -> &[u8] { let (_, a, l) = &self.l[i]; &self.o[*a..a + l] }
    pub fn lire(&self, n: &str) -> Option<&[u8]> { self.rang(n).map(|i| self.morceau(i)) }
    /// Les morceaux entre deux bornes (S_START, S_END).
    pub fn entre(&self, a: &str, b: &str) -> Vec<usize> { match (self.rang(a), self.rang(b)) { (Some(a), Some(b)) if a < b => (a + 1..b).filter(|i| self.l[*i].2 > 0).collect(), _ => vec![] } }
    /// Une image rangée par colonnes de points pleins.
    pub fn image(&self, i: usize) -> Option<Image> {
        let b = self.morceau(i); if b.len() < 8 { return None; } let (l, h) = (u16a(b, 0) as usize, u16a(b, 2) as usize); if l == 0 || h == 0 || l > 1024 || h > 1024 || b.len() < 8 + l * 4 { return None; }
        let mut r = Image { ox: i16a(b, 4), oy: i16a(b, 6), ..Image::vide(l, h) };
        for x in 0..l { let mut q = i32a(b, 8 + x * 4) as usize; let mut dernier = -1i32; loop { let y = *b.get(q)? as i32; if y == 255 { break; } let y = if y <= dernier { dernier + y } else { y }; dernier = y; let n = b[q + 1] as usize; for k in 0..n { let yy = y as usize + k; if yy < h { r.p[yy * l + x] = Some(*b.get(q + 3 + k)?); } } q += n + 4; } }
        Some(r)
    }
    pub fn image_nom(&self, n: &str) -> Option<Image> { self.image(self.rang(n)?) }
    /// Un sol : 64 × 64 points, sans en-tête.
    pub fn sol(&self, n: &str) -> Option<Image> { let b = self.lire(n)?; if b.len() < 4096 { return None; } Some(Image { p: b[..4096].iter().map(|x| Some(*x)).collect(), ..Image::vide(64, 64) }) }
    /// Les murs : des images faites de plusieurs pièces.
    pub fn murs(&self) -> HashMap<String, Image> {
        let pn = self.lire("PNAMES").unwrap_or(&[0; 4]); let pieces: Vec<Option<Image>> = (0..i32a(pn, 0) as usize).map(|i| self.image_nom(&nom(&pn[4 + i * 8..]))).collect(); let mut r = HashMap::new();
        for t in ["TEXTURE1", "TEXTURE2"] { let Some(b) = self.lire(t) else { continue }; for i in 0..i32a(b, 0) as usize { let q = i32a(b, 4 + i * 4) as usize; let (l, h) = (u16a(b, q + 12) as usize, u16a(b, q + 14) as usize); let mut m = Image::vide(l, h);
            for k in 0..u16a(b, q + 20) as usize { let z = q + 22 + k * 10; let (x0, y0) = (i16a(b, z), i16a(b, z + 2)); let Some(Some(p)) = pieces.get(u16a(b, z + 4) as usize) else { continue }; for y in 0..p.h { for x in 0..p.l { let (u, v) = (x as i32 + x0, y as i32 + y0); if u >= 0 && v >= 0 && (u as usize) < l && (v as usize) < h { if let Some(c) = p.p[y * p.l + x] { m.p[v as usize * l + u as usize] = Some(c); } } } } }
            r.entry(nom(&b[q..])).or_insert(m); } }
        r
    }
    /// Un son en WAV, 16 bits.
    pub fn son(&self, n: &str) -> Option<Vec<u8>> {
        let b = self.lire(n)?; if b.len() < 40 || u16a(b, 0) != 3 { return None; } let f = (u16a(b, 2) as u32).clamp(8000, 48000); let k = (i32a(b, 4) as usize).min(b.len() - 8); let d: Vec<u8> = b[24..(8 + k).saturating_sub(16).max(26)].iter().flat_map(|x| ((*x as i16 - 128) * 200).to_le_bytes()).collect();
        let mut r = b"RIFF".to_vec(); r.extend((36 + d.len() as u32).to_le_bytes()); r.extend(b"WAVEfmt "); r.extend(16u32.to_le_bytes()); r.extend(1u16.to_le_bytes()); r.extend(1u16.to_le_bytes()); r.extend(f.to_le_bytes()); r.extend((f * 2).to_le_bytes()); r.extend(2u16.to_le_bytes()); r.extend(16u16.to_le_bytes()); r.extend(b"data"); r.extend((d.len() as u32).to_le_bytes()); r.extend(d); Some(r)
    }
    pub fn carte(&self, n: &str) -> Option<Carte> {
        let i = self.rang(n)?; let m = |k: usize, nom: &str| -> Option<&[u8]> { if self.l.get(i + k)?.0 == nom { Some(self.morceau(i + k)) } else { None } }; let co = |x: u16| if x == 65535 { None } else { Some(x as usize) };
        Some(Carte {
            choses: m(1, "THINGS")?.chunks_exact(10).map(|b| Chose { x: i16a(b, 0), y: i16a(b, 2), angle: i16a(b, 4), genre: i16a(b, 6) }).collect(),
            traits: m(2, "LINEDEFS")?.chunks_exact(14).map(|b| Trait { a: u16a(b, 0) as usize, b: u16a(b, 2) as usize, drapeaux: i16a(b, 4), special: i16a(b, 6), marque: i16a(b, 8), cotes: [co(u16a(b, 10)), co(u16a(b, 12))] }).collect(),
            cotes: m(3, "SIDEDEFS")?.chunks_exact(30).map(|b| Cote { ox: i16a(b, 0), oy: i16a(b, 2), haut: nom(&b[4..]), bas: nom(&b[12..]), milieu: nom(&b[20..]), secteur: u16a(b, 28) as usize }).collect(),
            points: m(4, "VERTEXES")?.chunks_exact(4).map(|b| [i16a(b, 0), i16a(b, 2)]).collect(),
            segs: m(5, "SEGS")?.chunks_exact(12).map(|b| (u16a(b, 0) as usize, u16a(b, 2) as usize, u16a(b, 6) as usize, u16a(b, 8) as usize)).collect(),
            ssecteurs: m(6, "SSECTORS")?.chunks_exact(4).map(|b| (u16a(b, 0) as usize, u16a(b, 2) as usize)).collect(),
            noeuds: m(7, "NODES")?.chunks_exact(28).map(|b| Noeud { x: i16a(b, 0), y: i16a(b, 2), dx: i16a(b, 4), dy: i16a(b, 6), enfants: [u16a(b, 24), u16a(b, 26)] }).collect(),
            secteurs: m(8, "SECTORS")?.chunks_exact(26).map(|b| Secteur { sol: i16a(b, 0), plafond: i16a(b, 2), f_sol: nom(&b[4..]), f_plafond: nom(&b[12..]), lumiere: i16a(b, 20), marque: i16a(b, 24) }).collect(),
        })
    }
}

/// Un PNG à palette : quatre fois plus léger qu'en couleurs pleines. Le transparent prend un rang que l'image n'utilise pas.
pub fn png(i: &Image, pal: &[[u8; 3]]) -> Vec<u8> {
    let mut n = [0u32; 256]; for c in i.p.iter().flatten() { n[*c as usize] += 1; } let trous = i.p.iter().any(|c| c.is_none()); let libre = (0..256).min_by_key(|k| n[*k]).unwrap();
    let proche = if trous && n[libre] > 0 { let d = |k: usize| (0..3).map(|c| (pal[k][c] as i32 - pal[libre][c] as i32).pow(2)).sum::<i32>(); (0..256).filter(|k| *k != libre).min_by_key(|k| d(*k)).unwrap() } else { libre };
    let d: Vec<u8> = i.p.iter().map(|c| match c { None => libre as u8, Some(c) if trous && *c as usize == libre => proche as u8, Some(c) => *c }).collect(); let mut o = vec![];
    { let mut e = png::Encoder::new(&mut o, i.l as u32, i.h as u32); e.set_color(png::ColorType::Indexed); e.set_depth(png::BitDepth::Eight); e.set_palette(pal.concat()); if trous { let mut t = vec![255u8; 256]; t[libre] = 0; e.set_trns(t); } e.set_compression(png::Compression::Default); e.write_header().unwrap().write_image_data(&d).unwrap(); } o
}
