//! Lire les fichiers du jeu : paquets, niveaux, modèles, images, sons. Les formats sont publics ; rien ici ne vient d'un moteur.
use std::collections::HashMap;

pub const U: f64 = 1.0 / 32.0;
pub type V = [f64; 3];
/// Du jeu (x devant, y à gauche, z en haut) à la scène (y en haut), en mètres.
pub fn ici(p: [f32; 3]) -> V { [p[0] as f64 * U, p[2] as f64 * U, -p[1] as f64 * U] }
pub fn la(p: V) -> [f32; 3] { [(p[0] / U) as f32, (-p[2] / U) as f32, (p[1] / U) as f32] }
fn dir(p: [f32; 3]) -> [f32; 3] { [p[0], p[2], -p[1]] }

#[derive(Clone, Copy)] pub struct O<'a>(pub &'a [u8]);
impl<'a> O<'a> {
    pub fn i32(&self, o: usize) -> i32 { self.0.get(o..o + 4).map_or(0, |b| i32::from_le_bytes(b.try_into().unwrap())) }
    pub fn i16(&self, o: usize) -> i16 { self.0.get(o..o + 2).map_or(0, |b| i16::from_le_bytes(b.try_into().unwrap())) } pub fn u16(&self, o: usize) -> u16 { self.i16(o) as u16 }
    pub fn f(&self, o: usize) -> f32 { f32::from_bits(self.i32(o) as u32) } pub fn f3(&self, o: usize) -> [f32; 3] { [self.f(o), self.f(o + 4), self.f(o + 8)] } pub fn u8(&self, o: usize) -> u8 { self.0.get(o).copied().unwrap_or(0) }
    pub fn part(&self, o: usize, n: usize) -> O<'a> { O(self.0.get(o..(o + n).min(self.0.len())).unwrap_or(&[])) }
    pub fn nom(&self, o: usize, n: usize) -> String { self.part(o, n).0.iter().take_while(|c| **c != 0).map(|c| (*c as char).to_ascii_lowercase()).collect() }
}
pub struct Paquets(HashMap<String, Vec<u8>>);
impl Paquets {
    /// Les derniers l'emportent sur les premiers.
    pub fn ouvrir(chemins: &[String]) -> std::io::Result<Self> { let mut m = HashMap::new(); for c in chemins { let b = std::fs::read(c)?; let o = O(&b); if &b[..4.min(b.len())] != b"PACK" { return Err(std::io::Error::other(format!("{c} n'est pas un paquet"))); } let (d, n) = (o.i32(4) as usize, o.i32(8) as usize / 64); for i in 0..n { let e = d + i * 64; m.insert(o.nom(e, 56), o.part(o.i32(e + 56) as usize, o.i32(e + 60) as usize).0.to_vec()); } } Ok(Paquets(m)) }
    pub fn lire(&self, n: &str) -> Option<&[u8]> { self.0.get(&n.to_lowercase()).map(|b| &b[..]) }
}

#[derive(Clone, Default)] pub struct Image { pub l: usize, pub h: usize, pub p: Vec<[u8; 4]> }
impl Image {
    pub fn png(&self) -> Vec<u8> { let mut o = vec![]; { let mut e = png::Encoder::new(&mut o, self.l as u32, self.h as u32); let plein = self.p.iter().all(|c| c[3] == 255); e.set_color(if plein { png::ColorType::Rgb } else { png::ColorType::Rgba }); e.set_depth(png::BitDepth::Eight); let d: Vec<u8> = if plein { self.p.iter().flat_map(|c| [c[0], c[1], c[2]]).collect() } else { self.p.iter().flatten().copied().collect() }; e.write_header().unwrap().write_image_data(&d).unwrap(); } o }
    pub fn coupe(&self, x: usize, y: usize, l: usize, h: usize) -> Image { Image { l, h, p: (0..l * h).map(|i| self.p[(y + i / l) * self.l + x + i % l]).collect() } }
    fn moitie(&self) -> Image { let (l, h) = (self.l / 2, self.h / 2); Image { l, h, p: (0..l * h).map(|i| self.p[i / l * 2 * self.l + i % l * 2]).collect() } }
}
pub struct Palette(Vec<[u8; 3]>);
impl Palette {
    pub fn lire(b: &[u8]) -> Self { Palette(b.chunks(3).map(|c| [c[0], c[1], c[2]]).collect()) }
    pub fn couleur(&self, i: u8) -> [u8; 3] { self.0.get(i as usize).copied().unwrap_or([255, 0, 255]) }
    /// `vide` : l'indice transparent. Les 32 dernières couleurs brillent seules : alpha 200.
    pub fn image(&self, l: usize, h: usize, d: &[u8], vide: Option<u8>, eclats: bool) -> Image { Image { l, h, p: (0..l * h).map(|i| { let c = d.get(i).copied().unwrap_or(0); let q = self.couleur(c); if vide == Some(c) { [0, 0, 0, 0] } else { [q[0], q[1], q[2], if eclats && c >= 224 { 200 } else { 255 }] } }).collect() } }
}
/// Les images d'un .wad ou d'un .lmp de l'écran.
pub fn wad(b: &[u8], pal: &Palette) -> HashMap<String, Image> {
    let o = O(b); let mut r = HashMap::new(); let (n, d) = (o.i32(4) as usize, o.i32(8) as usize);
    for i in 0..n { let e = d + i * 32; let (a, t, nom) = (o.i32(e) as usize, o.i32(e + 4) as usize, o.nom(e + 16, 16)); let q = o.part(a, t); if nom == "conchars" { r.insert(nom, pal.image(128, 128, q.0, Some(0), false)); } else if o.u8(e + 12) == 66 { r.insert(nom, pal.image(q.i32(0) as usize, q.i32(4) as usize, &q.0[8..], Some(255), false)); } } r
}
/// Un son à une voix, 16 bits, comme le mod les veut ; et s'il se répète.
pub fn son(b: &[u8]) -> Option<Vec<u8>> {
    let o = O(b); let (mut i, mut f, mut d) = (12, None, None); while i + 8 <= b.len() { let t = o.i32(i + 4) as usize; match &b[i..i + 4] { b"fmt " => f = Some((o.u16(i + 10), o.i32(i + 12), o.u16(i + 22))), b"data" => { d = Some(o.part(i + 8, t).0); } _ => {} } i += 8 + t + (t & 1); }
    let ((voix, hz, bits), d) = (f?, d?); if !(8000..=48000).contains(&hz) { return None; } let p = (bits as usize / 8 * voix as usize).max(1);
    let max = hz as usize * 10; let s: Vec<i16> = d.chunks_exact(p).take(max).map(|c| if bits == 8 { (c[0] as i16 - 128) << 8 } else { i16::from_le_bytes([c[0], c[1]]) }).collect(); let l = s.len() * 2; if l < 2 || l + 44 > 1 << 20 { return None; }
    let mut r = b"RIFF".to_vec(); r.extend((36 + l as u32).to_le_bytes()); r.extend(b"WAVEfmt "); r.extend(16u32.to_le_bytes()); r.extend([1, 0, 1, 0]); r.extend(hz.to_le_bytes()); r.extend((hz * 2).to_le_bytes()); r.extend([2, 0, 16, 0]); r.extend(b"data"); r.extend((l as u32).to_le_bytes()); for x in s { r.extend(x.to_le_bytes()); } Some(r)
}

// --- les niveaux ----------------------------------------------------------------------------------------------------------
#[derive(Clone, Default)] pub struct Face { pub coins: Vec<[f32; 3]>, pub n: [f32; 3], pub texture: usize, pub vs: [[f32; 4]; 2], pub special: bool, pub styles: [u8; 4], pub lum: i32 }
#[derive(Clone, Copy)] pub struct Noeud { pub plan: usize, pub suites: [i32; 2], pub faces: (usize, usize) }
#[derive(Clone, Copy)] pub struct Feuille { pub contenu: i32, pub vis: i32 }
#[derive(Clone, Copy)] pub struct Bloc { pub mins: [f32; 3], pub maxs: [f32; 3], pub tetes: [i32; 4], pub faces: (usize, usize), pub feuilles: usize }
#[derive(Default)] pub struct Niveau { pub entites: Vec<HashMap<String, String>>, pub plans: Vec<[f32; 4]>, pub textures: Vec<Option<(String, usize, usize, Vec<u8>)>>, pub faces: Vec<Face>, pub noeuds: Vec<Noeud>, pub clips: Vec<Noeud>, pub feuilles: Vec<Feuille>, pub blocs: Vec<Bloc>, pub vis: Vec<u8>, pub lumieres: Vec<[u8; 3]> }
impl Niveau {
    pub fn lire(b: &[u8], lit: Option<&[u8]>) -> Option<Niveau> {
        let o = O(b); let v = o.i32(0); let grand = v == 0x32505342; if v != 29 && !grand { return None; } let morceau = |i: usize| o.part(o.i32(4 + i * 8) as usize, o.i32(8 + i * 8) as usize); let mut n = Niveau::default();
        n.entites = entites(&String::from_utf8_lossy(morceau(0).0)); let p = morceau(1); n.plans = (0..p.0.len() / 20).map(|i| { let q = p.f3(i * 20); [q[0], q[1], q[2], p.f(i * 20 + 12)] }).collect();
        let t = morceau(2); for i in 0..t.i32(0) as usize { let a = t.i32(4 + i * 4); if a < 0 { n.textures.push(None); continue; } let q = t.part(a as usize, usize::MAX / 4); let (l, h, d) = (q.i32(16) as usize, q.i32(20) as usize, q.i32(24) as usize); n.textures.push((l * h > 0 && d > 0).then(|| (q.nom(0, 16), l, h, q.part(d, l * h).0.to_vec()))); }
        let (s, a, su, ti) = (morceau(3), morceau(12), morceau(13), morceau(6)); let coin = |k: usize| -> [f32; 3] { let e = su.i32(k * 4); let (e, c) = (e.unsigned_abs() as usize, (e < 0) as usize); let x = if grand { a.i32(e * 8 + c * 4) as usize } else { a.u16(e * 4 + c * 2) as usize }; s.f3(x * 12) };
        let f = morceau(7); let pas = if grand { 28 } else { 20 }; n.faces = (0..f.0.len() / pas).map(|i| { let e = i * pas; let (pl, cote, de, nb, tx, st, lu) = if grand { (f.i32(e) as usize, f.i32(e + 4), f.i32(e + 8) as usize, f.i32(e + 12) as usize, f.i32(e + 16) as usize, e + 20, f.i32(e + 24)) } else { (f.u16(e) as usize, f.i16(e + 2) as i32, f.i32(e + 4) as usize, f.u16(e + 8) as usize, f.u16(e + 10) as usize, e + 12, f.i32(e + 16)) };
            let q = n.plans.get(pl).copied().unwrap_or([0.0, 0.0, 1.0, 0.0]); let g = if cote != 0 { -1.0 } else { 1.0 }; let tx = tx * 40; Face { coins: (de..de + nb).map(coin).collect(), n: [q[0] * g, q[1] * g, q[2] * g], texture: ti.i32(tx + 32) as usize, vs: [0, 16].map(|k| [0, 4, 8, 12].map(|j| ti.f(tx + k + j))), special: ti.i32(tx + 36) & 1 != 0, styles: [0, 1, 2, 3].map(|k| f.u8(st + k)), lum: lu } }).collect();
        let q = morceau(5); let pas = if grand { 44 } else { 24 }; n.noeuds = (0..q.0.len() / pas).map(|i| { let e = i * pas; if grand { Noeud { plan: q.i32(e) as usize, suites: [q.i32(e + 4), q.i32(e + 8)], faces: (q.i32(e + 36) as usize, q.i32(e + 40) as usize) } } else { Noeud { plan: q.i32(e) as usize, suites: [q.i16(e + 4) as i32, q.i16(e + 6) as i32], faces: (q.u16(e + 20) as usize, q.u16(e + 22) as usize) } } }).collect();
        let q = morceau(9); let pas = if grand { 12 } else { 8 }; let nb = q.0.len() / pas; let suite = |x: i32| if !grand && x < 0 { let u = x as i16 as u16 as i32; if (u as usize) < nb { u } else { u - 65536 } } else { x }; n.clips = (0..nb).map(|i| { let e = i * pas; Noeud { plan: q.i32(e) as usize, suites: if grand { [q.i32(e + 4), q.i32(e + 8)] } else { [suite(q.i16(e + 4) as i32), suite(q.i16(e + 6) as i32)] }, faces: (0, 0) } }).collect();
        let q = morceau(10); let pas = if grand { 44 } else { 28 }; n.feuilles = (0..q.0.len() / pas).map(|i| Feuille { contenu: q.i32(i * pas), vis: q.i32(i * pas + 4) }).collect();
        let q = morceau(14); n.blocs = (0..q.0.len() / 64).map(|i| { let e = i * 64; Bloc { mins: q.f3(e), maxs: q.f3(e + 12), tetes: [0, 1, 2, 3].map(|k| q.i32(e + 36 + k * 4)), feuilles: q.i32(e + 52) as usize, faces: (q.i32(e + 56) as usize, q.i32(e + 60) as usize) } }).collect(); n.vis = morceau(4).0.to_vec();
        let g = morceau(8).0; n.lumieres = match lit.filter(|l| l.len() >= 8 + g.len() * 3 && &l[..4] == b"QLIT") { Some(l) => l[8..].chunks_exact(3).map(|c| [c[0], c[1], c[2]]).collect(), None => g.iter().map(|x| [*x; 3]).collect() }; if n.blocs.is_empty() { None } else { Some(n) }
    }
    pub fn monde(&self, k: &str) -> Option<&str> { self.entites.first()?.get(k).map(|s| &s[..]) }
    pub fn feuille(&self, p: [f32; 3]) -> usize { let mut i = self.blocs[0].tetes[0]; while i >= 0 { let n = &self.noeuds[i as usize]; let q = self.plans[n.plan]; i = n.suites[if q[0] * p[0] + q[1] * p[1] + q[2] * p[2] - q[3] >= 0.0 { 0 } else { 1 }]; } (-1 - i) as usize }
    /// Ce qu'on peut voir depuis cette feuille : un bit par feuille ; vide = tout.
    pub fn vues(&self, f: usize) -> Vec<u8> { let Some(x) = self.feuilles.get(f) else { return vec![] }; if f == 0 || x.vis < 0 || self.vis.is_empty() { return vec![]; } let n = self.blocs[0].feuilles.div_ceil(8); let mut r = Vec::with_capacity(n); let mut i = x.vis as usize; while r.len() < n { match self.vis.get(i) { None => return vec![], Some(0) => { r.resize((r.len() + self.vis.get(i + 1).copied().unwrap_or(1) as usize).min(n), 0); i += 2; } Some(b) => { r.push(*b); i += 1; } } } r }
    /// La taille de la lumière peinte d'une face, en points de 16 unités, et son coin.
    pub fn cadre(f: &Face) -> ([i32; 2], [usize; 2]) { let mut a = [0; 2]; let mut t = [0; 2]; for k in 0..2 { let v = f.vs[k]; let (mut lo, mut hi) = (f64::MAX, f64::MIN); for p in &f.coins { let s = p[0] as f64 * v[0] as f64 + p[1] as f64 * v[1] as f64 + p[2] as f64 * v[2] as f64 + v[3] as f64; lo = lo.min(s); hi = hi.max(s); } a[k] = (lo / 16.0).floor() as i32; t[k] = ((hi / 16.0).ceil() as i32 - a[k] + 1).max(1) as usize; } (a, t) }
    /// La lumière du sol sous ce point (0 à 255, comme peinte), avec la force actuelle de chaque lampe.
    pub fn eclaire(&self, p: [f32; 3], force: &dyn Fn(u8) -> f32) -> [f32; 3] { let mut b = p; b[2] -= 2048.0; self.sous(self.blocs[0].tetes[0], p, b, force).unwrap_or([0.0; 3]) }
    fn sous(&self, i: i32, a: [f32; 3], b: [f32; 3], force: &dyn Fn(u8) -> f32) -> Option<[f32; 3]> {
        if i < 0 { return None; } let n = self.noeuds[i as usize]; let q = self.plans[n.plan]; let d = |p: [f32; 3]| q[0] * p[0] + q[1] * p[1] + q[2] * p[2] - q[3]; let (x, y) = (d(a), d(b)); let c = (x < 0.0) as usize; if (y < 0.0) == (x < 0.0) { return self.sous(n.suites[c], a, b, force); }
        let k = x / (x - y); let m = std::array::from_fn(|j| a[j] + (b[j] - a[j]) * k); if let Some(r) = self.sous(n.suites[c], a, m, force) { return Some(r); }
        for f in &self.faces[n.faces.0..(n.faces.0 + n.faces.1).min(self.faces.len())] { if f.special || f.lum < 0 { continue; } let (o, t) = Self::cadre(f); let st: [f32; 2] = std::array::from_fn(|j| { let v = f.vs[j]; (m[0] * v[0] + m[1] * v[1] + m[2] * v[2] + v[3]) / 16.0 - o[j] as f32 }); if st[0] < 0.0 || st[1] < 0.0 || st[0] > (t[0] - 1) as f32 || st[1] > (t[1] - 1) as f32 { continue; }
            let (u, w) = (st[0] as usize, st[1] as usize); let mut r = [0.0; 3]; for (j, s) in f.styles.iter().enumerate() { if *s == 255 { break; } let g = force(*s); let l = |x: usize, y: usize| self.lumieres.get(f.lum as usize + j * t[0] * t[1] + y.min(t[1] - 1) * t[0] + x.min(t[0] - 1)).copied().unwrap_or([0; 3]); let (e, h) = (st[0] - u as f32, st[1] - w as f32); let (a, b, c, d) = (l(u, w), l(u + 1, w), l(u, w + 1), l(u + 1, w + 1)); for i in 0..3 { r[i] += g * ((a[i] as f32 * (1.0 - e) + b[i] as f32 * e) * (1.0 - h) + (c[i] as f32 * (1.0 - e) + d[i] as f32 * e) * h); } } return Some(r); }
        self.sous(n.suites[1 - c], m, b, force)
    }
}
fn entites(s: &str) -> Vec<HashMap<String, String>> { let mut r = vec![]; let mut e = HashMap::new(); let mut cle: Option<String> = None; let mut it = s.chars(); while let Some(c) = it.next() { match c { '{' => { e = HashMap::new(); cle = None; } '}' => r.push(std::mem::take(&mut e)), '"' => { let m: String = it.by_ref().take_while(|c| *c != '"').collect(); match cle.take() { None => cle = Some(m), Some(k) => { e.insert(k, m); } } } _ => {} } } r }

// --- les modèles animés ---------------------------------------------------------------------------------------------------------
/// `images` : pour chaque numéro d'image du jeu, (première pose, combien, secondes par pose).
pub struct Modele { pub m: nexus_scene::peint::Modele, pub skins: Vec<Image>, pub images: Vec<(usize, usize, f32)>, pub drapeaux: i32 }
pub fn modele(b: &[u8], pal: &Palette) -> Option<Modele> {
    let o = O(b); if b.get(..4)? != b"IDPO" || o.i32(4) != 6 { return None; } let (e, d) = (o.f3(8), o.f3(20)); let (ns, l, h, nv, nt, nf, fl) = (o.i32(48), o.i32(52) as usize, o.i32(56) as usize, o.i32(60) as usize, o.i32(64) as usize, o.i32(68), o.i32(76)); let mut i = 84; let mut skins = vec![];
    for _ in 0..ns { let n = if o.i32(i) == 0 { i += 4; 1 } else { let n = o.i32(i + 4) as usize; i += 8 + n * 4; n }; let mut s = pal.image(l, h, o.part(i, l * h).0, None, true); if l > 2048 { s = s.moitie(); } skins.push(s); i += n * l * h; }
    let st: Vec<[i32; 3]> = (0..nv).map(|k| [0, 4, 8].map(|j| o.i32(i + k * 12 + j))).collect(); i += nv * 12; let tri: Vec<[i32; 4]> = (0..nt).map(|k| [0, 4, 8, 12].map(|j| o.i32(i + k * 16 + j))).collect(); i += nt * 16;
    // un point sur la couture a deux places dans l'image
    let mut rang = HashMap::new(); let mut points: Vec<usize> = vec![]; let mut uv = vec![]; let mut ix = vec![]; for t in &tri { for k in [1, 3, 2] { let v = t[k] as usize; let s = *st.get(v)?; let dos = t[0] == 0 && s[0] != 0; ix.push(*rang.entry((v, dos)).or_insert_with(|| { points.push(v); uv.push([(s[1] as f32 + if dos { l as f32 / 2.0 } else { 0.0 } + 0.5) / l as f32, (s[2] as f32 + 0.5) / h as f32]); points.len() as u32 - 1 })); } }
    let mut poses = vec![]; let mut images = vec![]; for _ in 0..nf { let (n, dt) = if o.i32(i) == 0 { i += 4; (1, 0.1) } else { let n = o.i32(i + 4) as usize; let t = o.f(i + 16); i += 16 + n * 4; (n, t) }; images.push((poses.len() / points.len().max(1), n, dt)); for _ in 0..n { i += 24; let v = o.part(i, nv * 4); i += nv * 4; for p in &points { let q: [f32; 3] = std::array::from_fn(|k| (v.u8(p * 4 + k) as f32 * e[k] + d[k]) * U as f32); poses.push((dir(q), [0.0f32; 3])); } } }
    let n = points.len(); if n == 0 || poses.is_empty() { return None; } let np = (poses.len() / n).min(255); poses.truncate(np * n);
    // les normales : celles des triangles, pose par pose, les deux côtés d'une couture ensemble
    for q in poses.chunks_mut(n) { let mut s = vec![[0.0f32; 3]; nv]; for t in ix.chunks(3) { let [a, b, c] = [t[0], t[1], t[2]].map(|x| q[x as usize].0); let (u, w) = ([b[0] - a[0], b[1] - a[1], b[2] - a[2]], [c[0] - a[0], c[1] - a[1], c[2] - a[2]]); let g = [u[1] * w[2] - u[2] * w[1], u[2] * w[0] - u[0] * w[2], u[0] * w[1] - u[1] * w[0]]; for x in t { for k in 0..3 { s[points[*x as usize]][k] += g[k]; } } } for (x, p) in q.iter_mut().zip(&points) { x.1 = nexus_scene::forme::unite(s[*p]); } }
    Some(Modele { m: nexus_scene::peint::Modele { n, poses, uv, parts: vec![(ix, 0)], peaux: vec![] }, skins, images, drapeaux: fl })
}
