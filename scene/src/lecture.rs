//! Lire la scène d'un univers : ce que le client reçoit, vérifié et borné comme dans le mod Minecraft (nexus.scene.Scene et Forme). Des données, jamais du code.
//! Rien d'un moteur ici : des listes de nombres, à dessiner par qui veut (pont/).
use crate::pas::{Boite, Ligne, Plan, Reglages, Salle};
use serde_json::Value;

pub type R<T> = Result<T, String>;
pub const OCTETS: usize = 24 << 20; pub const SOMMETS: usize = 1_500_000; const NOEUDS: usize = 512; const OS: usize = 64; const IMAGE: u32 = 2048;
pub type M = [f32; 12]; // trois lignes de quatre
pub const UN: M = [1., 0., 0., 0., 0., 1., 0., 0., 0., 0., 1., 0.];
pub fn mul(a: &M, b: &M) -> M { let mut r = [0.0; 12]; for i in 0..3 { for j in 0..4 { r[i * 4 + j] = a[i * 4] * b[j] + a[i * 4 + 1] * b[4 + j] + a[i * 4 + 2] * b[8 + j] + if j == 3 { a[i * 4 + 3] } else { 0.0 }; } } r }
pub fn trs(p: [f32; 3], q: [f32; 4], e: [f32; 3]) -> M {
    let n = (q[0] * q[0] + q[1] * q[1] + q[2] * q[2] + q[3] * q[3]).sqrt(); let [x, y, z, w] = if n < 1e-9 { [0.0, 0.0, 0.0, 1.0] } else { q.map(|v| v / n) };
    [(1. - 2. * (y * y + z * z)) * e[0], 2. * (x * y - z * w) * e[1], 2. * (x * z + y * w) * e[2], p[0], 2. * (x * y + z * w) * e[0], (1. - 2. * (x * x + z * z)) * e[1], 2. * (y * z - x * w) * e[2], p[1], 2. * (x * z - y * w) * e[0], 2. * (y * z + x * w) * e[1], (1. - 2. * (x * x + y * y)) * e[2], p[2]]
}
pub fn autour(axe: [f32; 3], a: f32) -> M { let (s, c) = (a / 2.0).sin_cos(); trs([0.0; 3], [axe[0] * s, axe[1] * s, axe[2] * s, c], [1.0; 3]) }
pub fn point(m: &M, p: [f32; 3]) -> [f32; 3] { std::array::from_fn(|i| m[i * 4] * p[0] + m[i * 4 + 1] * p[1] + m[i * 4 + 2] * p[2] + m[i * 4 + 3]) }

fn si(b: bool, s: &str) -> R<()> { if b { Ok(()) } else { Err(s.into()) } }
fn liste<'a>(o: &'a Value, k: &str, max: usize) -> R<&'a [Value]> { match &o[k] { Value::Null => Ok(&[]), Value::Array(a) if a.len() <= max => Ok(a), _ => Err(k.into()) } }
fn f(v: &Value) -> R<f32> { let x = v.as_f64().ok_or("nombre")? as f32; si(x.is_finite(), "nombre")?; Ok(x) }
fn n(o: &Value, k: &str, d: f32, a: f32, b: f32) -> R<f32> { if o[k].is_null() { Ok(d) } else { Ok(f(&o[k]).map_err(|_| k.to_string())?.clamp(a, b)) } }
fn l<const N: usize>(v: &Value, d: [f32; N], max: f32) -> R<[f32; N]> { if v.is_null() { return Ok(d); } let a = v.as_array().filter(|a| a.len() == N).ok_or("liste")?; let mut r = d; for i in 0..N { r[i] = f(&a[i])?.clamp(-max, max); } Ok(r) }
fn ent(o: &Value, k: &str, d: usize) -> R<usize> { if o[k].is_null() { Ok(d) } else { o[k].as_u64().map(|x| x as usize).ok_or(k.into()) } }
fn vrai(o: &Value, k: &str) -> bool { o[k].as_bool().unwrap_or(false) }
fn h(o: &Value) -> R<u16> { ent(o, "h", 0)?.try_into().map_err(|_| "horloge".into()) }
/// Un texte venu d'ailleurs : court, sans caractères cachés.
pub fn texte(s: &str, max: usize) -> String { s.chars().filter(|c| !c.is_control() && !matches!(*c as u32, 0xAD | 0xA7 | 0x200B..=0x200F | 0x202A..=0x202E | 0x2060..=0x206F | 0xFEFF)).collect::<String>().trim().chars().take(max).collect() }
fn unite(a: [f32; 3]) -> R<[f32; 3]> { let n = a.iter().map(|x| x * x).sum::<f32>().sqrt(); si(n > 1e-6, "direction nulle")?; Ok(a.map(|x| x / n)) }

// --- une forme ------------------------------------------------------------------------------------------------------------
/// `cases` : quatre horloges par sommet (monte, ancre de l'image, lumière, visible), 0 = aucune.
#[derive(Clone, Copy, Debug)] #[repr(C)] pub struct Sommet { pub p: [f32; 3], pub n: [f32; 3], pub uv: [f32; 2], pub c: [f32; 4], pub cases: [f32; 4] }
#[derive(Clone, Debug)] #[repr(C)] pub struct Matiere { pub couleur: [f32; 4], pub lueur: [f32; 3], pub metal: f32, pub rugueux: f32, /** Sous ce seuil d'opacité, un trou ; 0 : plein. */ pub seuil: f32, pub v_par_m: f32, /** Rang dans les images de la forme, puis dans celles de la scène une fois relié ; −1 : aucune. */ pub image: i32, pub fondu: u8, pub double: u8, pub nu: u8, pub ciel: u8 }
impl Default for Matiere { fn default() -> Self { Matiere { couleur: [1.0; 4], lueur: [0.0; 3], metal: 0.0, rugueux: 0.8, seuil: 0.0, v_par_m: 0.0, image: -1, fondu: 0, double: 0, nu: 0, ciel: 0 } } }
#[derive(Clone, Debug)] #[repr(C)] pub struct Part { pub debut: u32, pub n: u32, pub matiere: u32 }
#[derive(Clone, Debug, Default)] pub struct Niveau { pub sommets: Vec<Sommet>, pub indices: Vec<u32>, pub parts: Vec<Part> }
#[derive(Clone, Debug)] pub struct Os { pub parent: i32, pub p: [f32; 3], pub r: [f32; 4], pub e: [f32; 3], pub inverse: M }
#[derive(Clone, Debug)] pub struct Piste { os: usize, quoi: usize, t: Vec<f32>, v: Vec<f32>, marche: bool }
#[derive(Clone, Debug)] pub struct Animation { pub nom: String, pub duree: f32, pistes: Vec<Piste> }
/// Une forme rigide, ou un squelette : alors une suite de morceaux rigides, un par os (chaque sommet suit son os le plus fort). Un moteur n'a jamais que des morceaux à placer.
#[derive(Clone, Debug, Default)] pub struct Forme { pub morceaux: Vec<Vec<Niveau>>, pub seuils: Vec<f32>, pub matieres: Vec<Matiere>, pub images: Vec<String>, pub propres: Vec<Vec<u8>>, pub os: Vec<Os>, pub animations: Vec<Animation>, pub centre: [f32; 3], pub rayon: f32, pub cases: bool }

struct Suite<'a> { b: &'a [u8], n: usize, k: usize, genre: u64, pas: usize, ou: usize, norme: bool }
impl Suite<'_> {
    fn brut(&self, i: usize, c: usize) -> f32 { let t = match self.genre { 5120 | 5121 => 1, 5122 | 5123 => 2, _ => 4 }; let p = self.ou + i * self.pas + c * t; let b = &self.b[p..p + t]; let q = |x: f32, m: f32| if self.norme { (x / m).max(-1.0) } else { x };
        match self.genre { 5120 => q(b[0] as i8 as f32, 127.0), 5121 => q(b[0] as f32, 255.0), 5122 => q(i16::from_le_bytes([b[0], b[1]]) as f32, 32767.0), 5123 => q(u16::from_le_bytes([b[0], b[1]]) as f32, 65535.0), 5126 => f32::from_le_bytes(b.try_into().unwrap()), _ => u32::from_le_bytes(b.try_into().unwrap()) as f32 } }
    fn entier(&self, i: usize) -> R<u32> { let p = self.ou + i * self.pas; Ok(match self.genre { 5121 => self.b[p] as u32, 5123 => u16::from_le_bytes([self.b[p], self.b[p + 1]]) as u32, 5125 => u32::from_le_bytes(self.b[p..p + 4].try_into().unwrap()), _ => return Err("indices".into()) }) }
}
struct Lecteur<'a> { o: Value, bin: &'a [u8], matieres: Vec<Matiere>, n_os: usize, cases: bool, total: usize, indices: usize, vus: usize }
#[derive(Default)] struct Amas { l: Vec<(usize, Vec<Sommet>, Vec<u8>, Vec<u32>)> }
/// Le fichier désigné par un chemin de JSON : absent, c'est une erreur, pas une panique.
fn a<'a>(o: &'a Value, k: &str, i: usize) -> R<&'a Value> { o[k].get(i).ok_or_else(|| k.to_string()) }

impl<'a> Lecteur<'a> {
    fn vue(&self, i: usize) -> R<(usize, usize, usize)> { let v = a(&self.o, "bufferViews", i)?; si(ent(v, "buffer", 0)? == 0, "un seul bloc de données")?; let (d, t) = (ent(v, "byteOffset", 0)?, v["byteLength"].as_u64().ok_or("byteLength")? as usize); si(d.checked_add(t).is_some_and(|x| x <= self.bin.len()), "vue hors du fichier")?; Ok((d, t, ent(v, "byteStride", 0)?)) }
    fn suite(&self, i: usize, max: usize) -> R<Suite<'a>> {
        let q = a(&self.o, "accessors", i)?; si(q["sparse"].is_null(), "sparse")?; let (d, t, pas) = self.vue(q["bufferView"].as_u64().ok_or("bufferView")? as usize)?; let n = q["count"].as_u64().ok_or("count")? as usize; let genre = q["componentType"].as_u64().ok_or("componentType")?;
        let k = match q["type"].as_str() { Some("SCALAR") => 1, Some("VEC2") => 2, Some("VEC3") => 3, Some("VEC4") => 4, Some("MAT4") => 16, _ => return Err("type".into()) }; let o = match genre { 5120 | 5121 => 1, 5122 | 5123 => 2, 5125 | 5126 => 4, _ => return Err("nombre".into()) }; let pas = if pas == 0 { o * k } else { pas }; let q0 = ent(q, "byteOffset", 0)?;
        si(n <= max && pas >= o * k && pas <= 252 && q0 <= OCTETS && (n == 0 || q0 + (n - 1) * pas + o * k <= t), "suite hors du fichier")?; Ok(Suite { b: self.bin, n, k, genre, pas, ou: d + q0, norme: vrai(q, "normalized") })
    }
    fn attribut(&self, at: &Value, nom: &str, k: usize, n: usize) -> R<Option<Suite<'a>>> { if at[nom].is_null() { return Ok(None); } let s = self.suite(at[nom].as_u64().ok_or("attribut")? as usize, SOMMETS)?; si(s.k == k && s.n == n, nom)?; Ok(Some(s)) }
    fn lods(o: &Value) -> Option<&Vec<Value>> { o["extensions"]["MSFT_lod"]["ids"].as_array() }
    fn descendre(&mut self, i: usize, m: &M, niveau: usize, fond: usize, am: &mut Amas) -> R<()> {
        self.vus += 1; si(fond < 32 && self.vus <= NOEUDS * 6, "nœuds")?; let mut q = a(&self.o, "nodes", i)?.clone(); if niveau > 0 { if let Some(x) = Self::lods(&q) { if !x.is_empty() { let k = x[niveau.min(x.len()) - 1].as_u64().ok_or("lod")? as usize; q = a(&self.o, "nodes", k)?.clone(); } } }
        let t = mul(m, &place(&q)?); if let Some(k) = q["mesh"].as_u64() { let me = a(&self.o, "meshes", k as usize)?.clone(); si(me["extras"]["poses"].is_null(), "corps à poses")?; for p in liste(&me, "primitives", 256)? { self.maille(p, if q["skin"].is_null() { &t } else { &UN }, am)?; } }
        for e in liste(&q, "children", NOEUDS)? { self.descendre(e.as_u64().ok_or("nœud")? as usize, &t, niveau, fond + 1, am)?; } Ok(())
    }
    fn maille(&mut self, p: &Value, t: &M, am: &mut Amas) -> R<()> {
        si(ent(p, "mode", 4)? == 4, "triangles seulement")?; let at = &p["attributes"]; let q = self.suite(at["POSITION"].as_u64().ok_or("POSITION")? as usize, SOMMETS)?; si(q.k == 3 && am.l.len() < 256, "place")?; self.total += q.n; si(self.total <= SOMMETS, "trop de sommets")?; let ma = ent(p, "material", self.matieres.len() - 1)?; si(ma < self.matieres.len(), "matière")?;
        let nn = self.attribut(at, "NORMAL", 3, q.n)?; let uv = self.attribut(at, "TEXCOORD_0", 2, q.n)?; let c = if at["COLOR_0"].is_null() { None } else { Some(self.suite(at["COLOR_0"].as_u64().ok_or("couleurs")? as usize, SOMMETS)?) }; if let Some(c) = &c { si(c.n == q.n && (c.k == 3 || c.k == 4), "couleurs")?; }
        let (j, w) = if self.n_os > 0 { (self.attribut(at, "JOINTS_0", 4, q.n)?, self.attribut(at, "WEIGHTS_0", 4, q.n)?) } else { (None, None) }; let ca = if self.n_os > 0 { None } else { self.attribut(at, "_CASES", 4, q.n)? }; if let Some(s) = &ca { si(s.genre == 5123, "cases")?; self.cases = true; }
        let (mut so, mut os) = (Vec::with_capacity(q.n), vec![]);
        for i in 0..q.n {
            let v = point(t, std::array::from_fn(|k| q.brut(i, k))); si(v.iter().all(|x| x.is_finite() && x.abs() < 1e5), "place")?; let mut s = Sommet { p: v, n: [0.0; 3], uv: [0.0; 2], c: [1.0; 4], cases: [0.0; 4] };
            if let Some(x) = &nn { let y: [f32; 3] = std::array::from_fn(|k| x.brut(i, k)); let y: [f32; 3] = std::array::from_fn(|k| t[k * 4] * y[0] + t[k * 4 + 1] * y[1] + t[k * 4 + 2] * y[2]); s.n = unite(y).unwrap_or([0.0, 1.0, 0.0]); }
            if let Some(x) = &uv { for k in 0..2 { let y = x.brut(i, k); s.uv[k] = if y.is_finite() { y.clamp(-1e5, 1e5) } else { 0.0 }; } } if let Some(x) = &c { for k in 0..x.k { let y = x.brut(i, k); s.c[k] = if y.is_finite() { y.clamp(0.0, 1.0) } else { 0.0 }; } } if let Some(x) = &ca { for k in 0..4 { s.cases[k] = x.brut(i, k); } }
            if let (Some(j), Some(w)) = (&j, &w) { let k = (0..4).max_by(|a, b| w.brut(i, *a).total_cmp(&w.brut(i, *b))).unwrap(); let x = j.brut(i, k) as usize; si(x < self.n_os, "os")?; os.push(x as u8); } so.push(s);
        }
        let ix: Vec<u32> = if p["indices"].is_null() { si(q.n % 3 == 0, "indices")?; (0..q.n as u32).collect() } else { let x = self.suite(p["indices"].as_u64().ok_or("indices")? as usize, SOMMETS * 6)?; si(x.k == 1 && x.n % 3 == 0, "indices")?; let mut r = Vec::with_capacity(x.n); for i in 0..x.n { let y = x.entier(i)?; si((y as usize) < q.n, "indice hors de la forme")?; r.push(y); } r };
        self.indices += ix.len(); si(self.indices <= SOMMETS * 6, "trop de triangles")?;
        if nn.is_none() { for t in ix.chunks(3) { let [a, b, c] = [0, 1, 2].map(|k| so[t[k] as usize].p); let u: [f32; 3] = std::array::from_fn(|k| b[k] - a[k]); let w: [f32; 3] = std::array::from_fn(|k| c[k] - a[k]); let y = unite([u[1] * w[2] - u[2] * w[1], u[2] * w[0] - u[0] * w[2], u[0] * w[1] - u[1] * w[0]]).unwrap_or([0.0, 1.0, 0.0]); for k in t { so[*k as usize].n = y; } } }
        am.l.push((ma, so, os, ix)); Ok(())
    }
}
fn place(q: &Value) -> R<M> {
    if !q["matrix"].is_null() { let m: [f32; 16] = l(&q["matrix"], [0.0; 16], 1e6)?; return Ok(std::array::from_fn(|i| m[(i % 4) * 4 + i / 4])); }
    Ok(trs(l(&q["translation"], [0.0; 3], 1e5)?, l(&q["rotation"], [0.0, 0.0, 0.0, 1.0], 1.0)?, l(&q["scale"], [1.0; 3], 1e4)?))
}
impl Amas {
    /// `os` : seulement les triangles de cet os (celui de leur premier sommet).
    fn finir(&self, os: Option<u8>) -> Niveau {
        let mut r = Niveau::default(); let mut ordre: Vec<usize> = (0..self.l.len()).collect(); ordre.sort_by_key(|i| self.l[*i].0);
        for i in ordre { let (ma, so, o, ix) = &self.l[i]; let debut = r.indices.len() as u32; let mut rang = vec![u32::MAX; so.len()];
            for t in ix.chunks(3) { if os.is_some_and(|x| o.get(t[0] as usize).copied().unwrap_or(0) != x) { continue; } for k in t { let q = &mut rang[*k as usize]; if *q == u32::MAX { *q = r.sommets.len() as u32; r.sommets.push(so[*k as usize]); } r.indices.push(*q); } }
            let n = r.indices.len() as u32 - debut; if n == 0 { continue; } match r.parts.last_mut() { Some(p) if p.matiere == *ma as u32 => p.n += n, _ => r.parts.push(Part { debut, n, matiere: *ma as u32 }) } } r
    }
}
impl Forme {
    pub fn lire(b: &[u8]) -> R<Forme> { Self::dedans(b).map_err(|e| format!("forme refusée : {e}")) }
    fn dedans(b: &[u8]) -> R<Forme> {
        let u = |i: usize| u32::from_le_bytes(b[i..i + 4].try_into().unwrap()); si(b.len() >= 28 && b.len() <= OCTETS && u(0) == 0x4654_6C67 && u(4) == 2 && u(8) as usize == b.len(), "en-tête")?; let t = u(12) as usize; si(u(16) == 0x4E4F_534A && t > 0 && t <= (4 << 20).min(b.len() - 28), "json")?;
        let o: Value = serde_json::from_slice(&b[20..20 + t]).map_err(|_| "json")?; let m = u(20 + t) as usize; si(u(24 + t) == 0x004E_4942 && m <= b.len() - 28 - t, "données")?;
        for e in liste(&o, "extensionsRequired", 16)? { si(["KHR_mesh_quantization", "KHR_materials_emissive_strength", "KHR_materials_unlit", "MSFT_lod"].contains(&e.as_str().unwrap_or("")), "extension")?; }
        let mut x = Lecteur { o, bin: &b[28 + t..28 + t + m], matieres: vec![], n_os: 0, cases: false, total: 0, indices: 0, vus: 0 }; let mut r = Forme::default(); r.matieres(&x)?; x.matieres = r.matieres.clone(); let noeuds = liste(&x.o, "nodes", NOEUDS)?.to_vec(); if !x.o["skins"].is_null() { r.squelette(&x, &noeuds)?; x.n_os = r.os.len(); }
        let niv = 1 + noeuds.iter().filter_map(Lecteur::lods).map(|l| l.len()).max().unwrap_or(0); si(niv <= 6, "trop de niveaux")?; let racines = a(&x.o, "scenes", ent(&x.o, "scene", 0)?)?.clone(); r.morceaux = vec![vec![]; r.os.len().max(1)];
        for i in 0..niv { let mut am = Amas::default(); for e in liste(&racines, "nodes", NOEUDS)? { x.descendre(e.as_u64().ok_or("nœud")? as usize, &UN, i, 0, &mut am)?; } if r.os.is_empty() { r.morceaux[0].push(am.finir(None)); } else { for (k, m) in r.morceaux.iter_mut().enumerate() { m.push(am.finir(Some(k as u8))); } }
            if i == 0 { let (mut lo, mut hi) = ([1e9f32; 3], [-1e9f32; 3]); for s in am.l.iter().flat_map(|q| &q.1) { for k in 0..3 { lo[k] = lo[k].min(s.p[k]); hi[k] = hi[k].max(s.p[k]); } } si(am.l.iter().any(|q| !q.3.is_empty()), "vide")?; r.centre = std::array::from_fn(|k| (lo[k] + hi[k]) / 2.0); r.rayon = (0..3).map(|k| (hi[k] - lo[k]).powi(2)).sum::<f32>().sqrt() / 2.0; } }
        r.cases = x.cases; r.seuils = [0.16, 0.035, 0.012, 0.004, 0.001, 0.0][..niv].to_vec(); if let Some(c) = noeuds.iter().find_map(|q| q["extras"]["MSFT_screencoverage"].as_array()) { for (s, v) in r.seuils.iter_mut().zip(c) { *s = f(v)?.clamp(0.0, 1.0); } } r.seuils[niv - 1] = 0.0; Ok(r)
    }
    fn matieres(&mut self, x: &Lecteur) -> R<()> {
        let o = &x.o; let mut sources: Vec<i32> = vec![]; let mut points = 0u64;
        for e in liste(o, "images", 32)? { if let Some(u) = e["uri"].as_str() { let u = u.strip_prefix("scene:").filter(|u| u.len() < 44).ok_or("image ailleurs")?; sources.push(self.images.len() as i32); self.images.push(u.into()); }
            else { let (d, t, _) = x.vue(e["bufferView"].as_u64().ok_or("image")? as usize)?; let b = &x.bin[d..d + t]; let (l, h) = png(b)?; points += l as u64 * h as u64; si(points <= 16 << 20, "image trop grande")?; sources.push(-2 - self.propres.len() as i32); self.propres.push(b.to_vec()); } }
        let tex = liste(o, "textures", 64)?;
        for m in liste(o, "materials", 64)? { let p = &m["pbrMetallicRoughness"]; let mut i = -1; if !p["baseColorTexture"].is_null() { let k = p["baseColorTexture"]["index"].as_u64().ok_or("image")? as usize; i = *sources.get(tex.get(k).ok_or("image")?["source"].as_u64().ok_or("image")? as usize).ok_or("image")?; }
            let e = &m["extensions"]["KHR_materials_emissive_strength"]; let force = if e.is_null() { 1.0 } else { n(e, "emissiveStrength", 1.0, 0.0, 50.0)? }; let mode = m["alphaMode"].as_str().unwrap_or("OPAQUE"); let ex = &m["extras"]; let c: [f32; 4] = l(&p["baseColorFactor"], [1.0; 4], 1.0)?;
            self.matieres.push(Matiere { couleur: c.map(|v| v.max(0.0)), lueur: l(&m["emissiveFactor"], [0.0; 3], 1.0)?.map(|v: f32| v.max(0.0) * force), metal: n(p, "metallicFactor", 1.0, 0.0, 1.0)?, rugueux: n(p, "roughnessFactor", 1.0, 0.04, 1.0)?, seuil: if mode == "MASK" { n(m, "alphaCutoff", 0.5, 0.0, 1.0)? } else { 0.0 }, v_par_m: n(ex, "v_par_m", 0.0, -1e3, 1e3)?, image: i, fondu: (mode == "BLEND") as u8, double: vrai(m, "doubleSided") as u8, nu: !m["extensions"]["KHR_materials_unlit"].is_null() as u8, ciel: vrai(ex, "ciel") as u8 }); }
        self.matieres.push(Matiere::default()); Ok(())
    }
    fn squelette(&mut self, x: &Lecteur, noeuds: &[Value]) -> R<()> {
        let s = a(&x.o, "skins", 0)?; let j: Vec<usize> = liste(s, "joints", OS)?.iter().map(|v| v.as_u64().map(|k| k as usize).ok_or("os".to_string())).collect::<R<_>>()?; si(!j.is_empty(), "os")?; let q = |i: usize| noeuds.get(j[i]).ok_or("os".to_string());
        let inv = if s["inverseBindMatrices"].is_null() { None } else { let v = x.suite(s["inverseBindMatrices"].as_u64().ok_or("os")? as usize, OS)?; si(v.k == 16 && v.n == j.len() && v.genre == 5126, "os")?; Some(v) }; let mut parent = vec![-1i32; j.len()];
        for i in 0..j.len() { for e in liste(q(i)?, "children", NOEUDS)? { if let Some(k) = j.iter().position(|y| e.as_u64() == Some(*y as u64)) { si(parent[k] < 0, "os")?; parent[k] = i as i32; } } }
        for i in 0..j.len() { si(parent[i] < i as i32, "un os vient après son parent")?; let y = q(i)?; let inverse = match &inv { Some(v) => { let m: M = std::array::from_fn(|k| v.brut(i, (k % 4) * 4 + k / 4)); si(m.iter().all(|z| z.is_finite()), "os")?; m } None => UN }; self.os.push(Os { parent: parent[i], p: l(&y["translation"], [0.0; 3], 1e4)?, r: l(&y["rotation"], [0.0, 0.0, 0.0, 1.0], 1.0)?, e: l(&y["scale"], [1.0; 3], 1e3)?, inverse }); }
        let mut cles = 0; for an in liste(&x.o, "animations", 64)? { let (mut pistes, mut duree) = (vec![], 0.01f32); for c in liste(an, "channels", OS * 3)? { let t = &c["target"]; let e = a(an, "samplers", c["sampler"].as_u64().ok_or("piste")? as usize)?; let Some(k) = t["node"].as_u64().and_then(|y| j.iter().position(|z| *z as u64 == y)) else { continue }; let Some(quoi) = ["translation", "rotation", "scale"].iter().position(|z| t["path"] == *z) else { continue }; si(e["interpolation"] != "CUBICSPLINE", "CUBICSPLINE")?;
                let (u, v) = (x.suite(e["input"].as_u64().ok_or("piste")? as usize, 20000)?, x.suite(e["output"].as_u64().ok_or("piste")? as usize, 20000)?); cles += u.n; si(u.k == 1 && v.k == if quoi == 1 { 4 } else { 3 } && u.n == v.n && u.n > 0 && cles < 200_000, "piste")?; let tt: Vec<f32> = (0..u.n).map(|i| u.brut(i, 0)).collect(); si(tt.windows(2).all(|w| w[0] <= w[1]) && tt[0] >= 0.0 && tt[u.n - 1] < 3600.0, "piste")?; let vv: Vec<f32> = (0..v.n * v.k).map(|i| v.brut(i / v.k, i % v.k)).collect(); si(vv.iter().all(|z| z.is_finite()), "piste")?;
                duree = duree.max(tt[u.n - 1]); pistes.push(Piste { os: k, quoi, t: tt, v: vv, marche: e["interpolation"] == "STEP" }); } self.animations.push(Animation { nom: texte(an["name"].as_str().unwrap_or(""), 40), duree, pistes }); } Ok(())
    }
    /// Où est chaque morceau à l'instant t de cette animation ; un nom inconnu : au repos.
    pub fn poser(&self, nom: &str, t: f64) -> Vec<M> {
        if self.os.is_empty() { return vec![UN]; } let mut q: Vec<_> = self.os.iter().map(|o| (o.p, o.r, o.e)).collect();
        if let Some(an) = self.animations.iter().find(|x| x.nom == nom) { let s = t.rem_euclid(an.duree as f64) as f32; for p in &an.pistes { let i = p.t.partition_point(|x| *x <= s); let x = i.saturating_sub(1); let y = (x + 1).min(p.t.len() - 1); let g = if p.marche || y == x || i == 0 { 0.0 } else { ((s - p.t[x]) / (p.t[y] - p.t[x]).max(1e-6)).clamp(0.0, 1.0) };
            if p.quoi == 1 { let (a, b) = (&p.v[x * 4..x * 4 + 4], &p.v[y * 4..y * 4 + 4]); let d: f32 = (0..4).map(|k| a[k] * b[k]).sum(); let z = if d < 0.0 { -1.0 } else { 1.0 }; q[p.os].1 = std::array::from_fn(|k| a[k] + (b[k] * z - a[k]) * g); } else { let v = std::array::from_fn(|k| p.v[x * 3 + k] + (p.v[y * 3 + k] - p.v[x * 3 + k]) * g); if p.quoi == 0 { q[p.os].0 = v } else { q[p.os].2 = v } } } }
        let mut m: Vec<M> = Vec::with_capacity(q.len()); for (i, (p, r, e)) in q.into_iter().enumerate() { let k = trs(p, r, e); m.push(if self.os[i].parent >= 0 { mul(&m[self.os[i].parent as usize], &k) } else { k }); } m.iter().zip(&self.os).map(|(m, o)| mul(m, &o.inverse)).collect()
    }
}
/// PNG seulement ; sa taille se lit avant de l'ouvrir.
pub fn png(b: &[u8]) -> R<(u32, u32)> { si(b.len() >= 32 && b[..8] == [0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A] && &b[12..16] == b"IHDR", "image refusée")?; let u = |i: usize| u32::from_be_bytes(b[i..i + 4].try_into().unwrap()); let (l, h) = (u(16), u(20)); si(l > 0 && h > 0 && l <= IMAGE && h <= IMAGE, "image trop grande")?; Ok((l, h)) }
/// Rouge, vert, bleu, opacité : quatre octets par point.
pub fn ouvrir_png(b: &[u8]) -> R<(u32, u32, Vec<u8>)> {
    let (l, h) = png(b)?; let mut d = png::Decoder::new_with_limits(b, png::Limits { bytes: 64 << 20 }); d.set_transformations(png::Transformations::normalize_to_color8()); let mut r = d.read_info().map_err(|_| "image illisible")?; let mut t = vec![0; r.output_buffer_size()]; let i = r.next_frame(&mut t).map_err(|_| "image illisible")?; t.truncate(i.buffer_size());
    let s: Vec<u8> = match i.color_type { png::ColorType::Rgba => t, png::ColorType::Rgb => t.chunks(3).flat_map(|c| [c[0], c[1], c[2], 255]).collect(), png::ColorType::Grayscale => t.iter().flat_map(|c| [*c, *c, *c, 255]).collect(), png::ColorType::GrayscaleAlpha => t.chunks(2).flat_map(|c| [c[0], c[0], c[0], c[1]]).collect(), _ => return Err("image illisible".into()) }; si(s.len() == l as usize * h as usize * 4, "image illisible")?; Ok((l, h, s))
}
/// WAV 16 bits, une voix, 8 à 48 kHz : (fréquence, échantillons).
pub fn son(b: &[u8]) -> R<(u32, Vec<i16>)> { let u = |i: usize| u32::from_le_bytes(b[i..i + 4].try_into().unwrap()); let c = |i: usize| u16::from_le_bytes([b[i], b[i + 1]]); si(b.len() >= 46 && b.len() <= 1 << 20 && &b[..4] == b"RIFF" && &b[8..16] == b"WAVEfmt " && u(16) == 16 && c(20) == 1 && c(22) == 1 && (8000..=48000).contains(&u(24)) && c(34) == 16 && &b[36..40] == b"data" && u(40) as usize == b.len() - 44, "son refusé")?; Ok((u(24), b[44..].chunks_exact(2).map(|x| i16::from_le_bytes([x[0], x[1]])).collect())) }

// --- la scène -------------------------------------------------------------------------------------------------------------
#[derive(Clone, Debug, PartialEq)] pub enum Genre { Tourne, Va, Anim(String), Defile([f32; 2]), Place { si: i32, vaut: i32 } }
#[derive(Clone, Debug)] pub struct Mouvement { pub h: u16, pub genre: Genre, pub axe: [f32; 3], pub k: f32, pub ampl: f32 }
#[derive(Clone, Debug)] pub struct Instance { pub forme: usize, pub m: M, pub echelle: f32, pub teinte: [f32; 3], pub mouv: Option<Mouvement>, /** Le vrai modèle, chez qui a le jeu (docs/RESSOURCES.md) ; « ~nom » : caché chez lui. */ pub jeu: String, pub jeu_taille: [f32; 3] }
/// « jeu/Nom », rien d'autre : ce n'est jamais un chemin.
fn ressource(s: &str) -> String { let n = s.strip_prefix('~').unwrap_or(s); let mot = |x: &str, max| !x.is_empty() && x.len() <= max && x.bytes().all(|b| b.is_ascii_alphanumeric() || b == b'_' || b == b'-'); if n.split_once('/').is_some_and(|(a, b)| mot(a, 32) && mot(b, 100)) { s.into() } else { String::new() } }
#[derive(Clone, Debug)] pub struct Chemin { pub h: u16, pub points: Vec<[f32; 3]>, pub loin: Vec<f32> }
#[derive(Clone, Debug)] #[repr(C)] pub struct Lumiere { pub p: [f32; 3], pub couleur: [f32; 3], pub force: f32, pub portee: f32, pub h: u32, pub soleil: u32 }
#[derive(Clone, Debug)] pub struct Cible { pub id: String, pub p: [f32; 3], pub r: f32, pub texte: String }
#[derive(Clone, Debug)] pub struct Source { pub son: usize, pub p: [f32; 3], pub h: u16, pub volume: f32, pub portee: f32 }
#[derive(Clone, Debug)] pub struct Porte { pub id: String, pub p: [f64; 3], pub yaw: f64 }
#[derive(Clone, Copy, Debug)] pub struct Coupe { pub page: usize, pub x: f32, pub y: f32, pub l: f32, pub h: f32, pub ox: f32, pub oy: f32 }
#[derive(Clone, Debug, Default)] pub struct Figures { pub pages: Vec<usize>, pub coupes: Vec<Coupe>, pub vues: Vec<Vec<i32>>, pub m: [f32; 2], pub toile: [f32; 3] }
#[derive(Clone, Debug)] pub struct Lecture { pub net: bool, pub bord: bool, pub suite: Vec<String>, pub periode: f32 }
#[derive(Clone, Debug, Default)] pub struct Ciel { pub haut: [f32; 3], pub horizon: [f32; 3], pub bas: [f32; 3], pub image: i32, pub tours: f32, pub milieu: f32, pub hauteur: f32 }
#[derive(Clone, Debug, Default)] pub struct Scene {
    pub nom: String, pub moi: u32, pub formes: Vec<(String, String)>, pub images: Vec<(String, String, Lecture)>, pub sons: Vec<(String, String)>, pub f_decor: String, pub f_boites: String, pub f_figures: Option<String>, pub reglages: Reglages, pub forme_voyageur: Option<usize>, pub depart: [f64; 3], pub portes: Vec<Porte>, pub jeu: bool,
    pub instances: Vec<Instance>, pub chemins: Vec<Chemin>, pub convois: Vec<usize>, pub lumieres: Vec<Lumiere>, pub cibles: Vec<Cible>, pub sources: Vec<Source>, pub horloges: Vec<(u16, f64)>, pub ciel: Ciel, pub brume: [f32; 3], pub brume_debut: f32, pub brume_fin: f32, pub penombre: [f32; 3], pub boites: Vec<Boite>, pub plan: Option<Plan>, pub figures: Figures, pub poids: u64, /** Un monde de blocs (morceaux.rs) : de quoi sont faites ses faces. Vide : ce n'en est pas un. */ pub morceaux: Vec<Matiere>, /** Les formes que le message 5 désigne par leur rang (choses.rs). */ pub choses: Vec<usize> }
impl Scene {
    /// Une scène que ce lecteur ne sait pas montrer (corps à poses, monde de plans) se refuse avec un mot clair, au lieu d'être à moitié là.
    pub fn new(b: &Value) -> R<Scene> {
        si(b["scene"].as_u64() == Some(crate::serveur::VERSION as u64), "autre version")?; let mut s = Scene { nom: texte(b["nom"].as_str().ok_or("nom")?, 40), moi: b["moi"].as_u64().ok_or("moi")? as u32, ..Default::default() }; let mut poids = 0u64;
        let mut fichier = |o: &Value| -> R<String> { let e = o["sha"].as_str().filter(|e| e.len() == 64 && e.bytes().all(|c| c.is_ascii_digit() || (b'a'..=b'f').contains(&c))).ok_or("empreinte")?; let p = o["gz"].as_u64().ok_or("poids")?; poids += p; si(p <= OCTETS as u64 && poids <= 512 << 20, "poids")?; Ok(e.into()) };
        let carte = |k: &str, max: usize| -> R<Vec<(String, Value)>> { match &b[k] { Value::Null => Ok(vec![]), Value::Object(m) if m.len() <= max => Ok(m.iter().map(|(k, v)| (k.clone(), v.clone())).collect()), _ => Err(format!("{k} : trop")) } };
        for (k, v) in carte("formes", 512)? { let e = fichier(&v)?; s.formes.push((k, e)); }
        for (k, v) in carte("images", 256)? { let e = fichier(&v)?; let suite = liste(&v, "suite", 64)?.iter().filter_map(|x| x.as_str().map(String::from)).collect(); s.images.push((k, e, Lecture { net: vrai(&v, "net"), bord: vrai(&v, "bord"), suite, periode: n(&v, "periode", 1.0, 0.02, 1e4)? })); } for (k, v) in carte("sons", 256)? { let e = fichier(&v)?; s.sons.push((k, e)); }
        s.f_decor = fichier(&b["decor"])?; s.f_boites = fichier(&b["collisions"])?; if !b["figures"].is_null() { s.f_figures = Some(fichier(&b["figures"])?); } s.poids = poids;
        let v = &b["voyageur"]; let d = |k: &str, max: f64| -> R<f64> { v[k].as_f64().filter(|x| x.is_finite() && *x >= 0.0 && *x <= max).ok_or_else(|| k.to_string()) }; let ou = |k: &str, a: f64, z: f64, max: f64| if v[k].is_null() { Ok(a) } else { d(k, max).and_then(|x| if x < z { Err(k.to_string()) } else { Ok(x) }) };
        s.reglages = Reglages { largeur: ou("largeur", 0.6, 0.1, 4.0)?, hauteur: ou("hauteur", 1.8, 0.2, 8.0)?, oeil: ou("oeil", 1.62, 0.1, 8.0)?, marche: d("marche", 60.0)?, course: d("course", 60.0)?, saut: d("saut", 60.0)?, gravite: d("gravite", 200.0)?, accel_sol: d("accel_sol", 1000.0)?, accel_air: d("accel_air", 1000.0)?, marche_haute: d("marche_haute", 4.0)?, frottement: ou("frottement", 0.0, 0.0, 1.0)?, cote: ou("cote", 1.0, 0.0, 1.0)? };
        s.jeu = vrai(v, "jeu"); si(!vrai(v, "vise"), "ce monde demande une version plus récente du mod")?; s.forme_voyageur = s.formes.iter().position(|f| v["forme"] == *f.0); s.depart = l(&b["depart"], [0.0; 3], 1e5)?.map(|x| x as f64);
        for p in liste(b, "portes", 64)? { let q = p["p"].as_array().filter(|q| q.len() == 3).ok_or("porte")?; let mut x = [0.0; 3]; for i in 0..3 { x[i] = q[i].as_f64().filter(|y| y.is_finite() && y.abs() < 1e5).ok_or("porte")?; } s.portes.push(Porte { id: texte(p["id"].as_str().ok_or("porte")?, 40), p: x, yaw: n(p, "yaw", 0.0, -360.0, 360.0)? as f64 }); }
        s.ciel = Ciel { haut: [0.2, 0.35, 0.6], horizon: [0.7, 0.75, 0.8], bas: [0.3; 3], image: -1, tours: 1.0, milieu: 0.5, hauteur: 1.0 }; s.brume = [0.7, 0.75, 0.8]; s.brume_debut = 100.0; s.brume_fin = 1000.0; s.figures.m = [0.03; 2]; s.figures.toile = [320.0, 200.0, 1.2]; Ok(s)
    }
    /// Une image, une forme de plus, arrivées pendant la visite.
    pub fn image_neuve(&mut self, nom: &str, v: &Value) -> R<(usize, String)> { si(self.images.len() < 256 && nom.len() < 44 && !self.images.iter().any(|i| i.0 == nom), "image en trop")?; let e = empreinte(v)?; self.images.push((nom.into(), e.clone(), Lecture { net: vrai(v, "net"), bord: vrai(v, "bord"), suite: vec![], periode: 1.0 })); Ok((self.images.len() - 1, e)) }
    pub fn forme_neuve(&mut self, nom: &str, v: &Value) -> R<(usize, String)> { si(self.formes.len() < 512 && !self.formes.iter().any(|f| f.0 == nom), "forme en trop")?; let e = empreinte(v)?; self.formes.push((nom.into(), e.clone())); Ok((self.formes.len() - 1, e)) }
    pub fn forme(&self, v: &Value) -> R<usize> { self.formes.iter().position(|f| *v == *f.0).ok_or_else(|| "forme inconnue".into()) }
    fn image(&self, v: &Value) -> R<i32> { if self.images.is_empty() { return Ok(-1); } self.images.iter().position(|f| *v == *f.0).map(|i| i as i32).ok_or_else(|| "image inconnue".into()) }
    pub fn decor(&mut self, o: &Value) -> R<()> {
        for x in liste(o, "instances", 100_000)? { let e = n(x, "e", 1.0, 0.001, 1000.0)?; let q = if x["r"].is_null() { let a = -n(x, "yaw", 0.0, -1e4, 1e4)?.to_radians() / 2.0; [0.0, a.sin(), 0.0, a.cos()] } else { l(&x["r"], [0.0; 4], 1.0)? }; let i = Instance { forme: self.forme(&x["f"])?, m: trs(l(&x["p"], [0.0; 3], 1e5)?, q, [e; 3]), echelle: e, teinte: l(&x["teinte"], [1.0; 3], 4.0)?, mouv: if x["m"].is_null() { None } else { Some(mouvement(&x["m"])?) }, jeu: x["jeu"].as_str().or(x["jeu"]["nom"].as_str()).map(ressource).unwrap_or_default(), jeu_taille: l(&x["jeu"]["taille"], [0.0; 3], 1e3)? }; self.instances.push(i); }
        for x in liste(o, "chemins", 4096)? { let points = liste(x, "points", 1024)?.iter().map(|p| l(p, [0.0; 3], 1e5)).collect::<R<Vec<_>>>()?; si(points.len() >= 2, "chemin")?; let mut loin = vec![0.0f32]; for w in points.windows(2) { loin.push(loin.last().unwrap() + (0..3).map(|k| (w[1][k] - w[0][k]).powi(2)).sum::<f32>().sqrt()); } self.chemins.push(Chemin { h: h(x)?, points, loin }); }
        for x in liste(o, "convois", 256)? { let i = self.forme(x)?; self.convois.push(i); }
        for x in liste(o, "choses", 512)? { let i = self.forme(x)?; self.choses.push(i); }
        for x in liste(o, "lumieres", 512)? { let s = x["genre"] == "soleil"; let p = l(&x[if s { "dir" } else { "p" }], [0.0, -1.0, 0.0], 1e5)?; self.lumieres.push(Lumiere { p: if s { unite(p)? } else { p }, couleur: l(&x["couleur"], [1.0; 3], 1.0)?, force: n(x, "force", 1.0, 0.0, 100.0)?, portee: n(x, "portee", 10.0, 0.1, 200.0)?, h: h(x)? as u32, soleil: s as u32 }); }
        for x in liste(o, "sources", 512)? { let i = self.sons.iter().position(|s| x["son"] == *s.0).ok_or("son inconnu")?; self.sources.push(Source { son: i, p: l(&x["p"], [0.0; 3], 1e5)?, h: h(x)?, volume: n(x, "volume", 1.0, 0.0, 1.0)?, portee: n(x, "portee", 16.0, 0.5, 200.0)? }); }
        for x in liste(o, "cibles", 4096)? { self.cibles.push(Cible { id: texte(x["id"].as_str().ok_or("cible")?, 40), p: l(&x["p"], [0.0; 3], 1e5)?, r: n(x, "r", 0.5, 0.05, 20.0)?, texte: texte(x["texte"].as_str().unwrap_or(""), 60) }); }
        for x in liste(o, "horloges", 65536)? { let k = x[0].as_u64().filter(|k| *k < 65536).ok_or("horloge")?; self.horloges.push((k as u16, x[1].as_f64().filter(|y| y.is_finite()).ok_or("horloge")?)); }
        for x in liste(&o["morceaux"], "matieres", 64)? { let i = if x["image"].is_null() { -1 } else { self.image(&x["image"])? }; self.morceaux.push(crate::morceaux::matiere(x, i)); }
        let c = &o["ciel"]; if !c.is_null() { let k = &mut self.ciel; k.haut = l(&c["haut"], k.haut, 4.0)?; k.horizon = l(&c["horizon"], k.horizon, 4.0)?; k.bas = l(&c["bas"], k.bas, 4.0)?; k.tours = n(c, "tours", 1.0, 1.0, 64.0)?.round(); k.milieu = n(c, "milieu", 0.5, 0.0, 1.0)?; k.hauteur = n(c, "hauteur", 1.0, 0.05, 3.2)?; if !c["image"].is_null() { self.ciel.image = self.image(&c["image"])?; } }
        self.penombre = l(&o["penombre"], [0.0; 3], 1000.0)?; let b = &o["brouillard"]; if !b.is_null() { self.brume = l(&b["couleur"], self.brume, 4.0)?; self.brume_debut = n(b, "debut", 100.0, 0.0, 1e5)?; self.brume_fin = n(b, "fin", 1000.0, 1.0, 1e5)?.max(self.brume_debut + 1.0); } Ok(())
    }
    pub fn collisions(&mut self, v: &Value) -> R<()> {
        let bo = if v.is_array() { v } else { si(v["arbre"].is_null(), "ce monde demande une version plus récente du mod")?; &v["boites"] }; let vide = vec![]; let bo = if bo.is_null() { &vide } else { bo.as_array().ok_or("boîtes")? }; si(bo.len() <= 50_000, "boîtes")?;
        for x in bo { let q: Vec<f64> = x.as_array().ok_or("boîte")?.iter().map(|y| y.as_f64().filter(|y| y.is_finite() && y.abs() < 1e6).ok_or("boîte".to_string())).collect::<R<_>>()?; si(q.len() == 6 || q.len() == 10, "boîte")?; self.boites.push(Boite { a: [q[0], q[1], q[2]], b: [q[3], q[4], q[5]], h: if q.len() > 6 { q[6] as u16 } else { 0 }, dir: if q.len() > 6 { [q[7], q[8], q[9]] } else { [0.0; 3] } }); }
        let p = &v["plan"]; if !p.is_null() { let t = |x: &Value, k: usize| -> R<Vec<f64>> { let q: Vec<f64> = x.as_array().ok_or("plan")?.iter().filter_map(|y| y.as_f64().filter(|y| y.is_finite() && y.abs() < 1e6)).collect(); si(q.len() == k, "plan")?; Ok(q) }; let mut salles = vec![]; for x in liste(p, "salles", 16_384)? { let q = t(x, 4)?; si(q[2] >= 0.0 && q[2] < 65536.0 && q[3] >= 0.0 && q[3] < 65536.0, "plan")?; salles.push(Salle { sol: q[0], plafond: q[1], h_sol: q[2] as u16, h_plafond: q[3] as u16 }); }
            let k = salles.len() as f64; let mut lignes = vec![]; for x in liste(p, "lignes", 65_536)? { let q = t(x, 7)?; si(q[4] >= 0.0 && q[4] < k && q[5] >= -1.0 && q[5] < k, "plan")?; lignes.push(Ligne { a: [q[0], q[1]], b: [q[2], q[3]], devant: q[4] as i32, derriere: q[5] as i32, mur: q[6] != 0.0 }); }
            let (mut lo, mut hi) = ([1e9f64; 2], [-1e9f64; 2]); for z in &lignes { for p in [z.a, z.b] { for i in 0..2 { lo[i] = lo[i].min(p[i]); hi[i] = hi[i].max(p[i]); } } } si(lignes.is_empty() || (hi[0] - lo[0]) * (hi[1] - lo[1]) < 16.0 * 4e6, "plan trop grand")?; self.plan = Some(Plan::new(salles, lignes)); } Ok(())
    }
    pub fn lire_figures(&mut self, o: &Value) -> R<()> {
        let mut g = Figures { m: l(&o["m"], [0.03; 2], 10.0)?, toile: l(&o["toile"], [320.0, 200.0, 1.2], 1e4)?, ..Default::default() }; si(g.toile[0] >= 1.0 && g.toile[1] >= 1.0 && g.toile[2] > 0.1, "toile")?; for x in liste(o, "pages", 64)? { g.pages.push(self.image(x)?.max(0) as usize); }
        for x in liste(o, "coupes", 16_384)? { let q: [f32; 7] = l(x, [0.0; 7], 4096.0)?; si(x.is_array() && q[0] >= 0.0 && (q[0] as usize) < g.pages.len() && q[1] >= 0.0 && q[2] >= 0.0 && q[3] > 0.0 && q[4] > 0.0, "coupe")?; g.coupes.push(Coupe { page: q[0] as usize, x: q[1], y: q[2], l: q[3], h: q[4], ox: q[5], oy: q[6] }); }
        for x in liste(o, "figures", 16_384)? { let v: Vec<i32> = x.as_array().ok_or("vues")?.iter().map(|y| y.as_i64().filter(|c| (if *c < 0 { -c - 1 } else { *c }) < g.coupes.len() as i64).map(|c| c as i32).ok_or("vue".to_string())).collect::<R<_>>()?; si(!v.is_empty() && v.len() <= 32, "vues")?; g.vues.push(v); } self.figures = g; Ok(())
    }
}
fn empreinte(o: &Value) -> R<String> { let e = o["sha"].as_str().filter(|e| e.len() == 64 && e.bytes().all(|c| c.is_ascii_digit() || (b'a'..=b'f').contains(&c))).ok_or("empreinte")?; si(o["gz"].as_u64().is_some_and(|p| p <= OCTETS as u64), "poids")?; Ok(e.into()) }
fn mouvement(o: &Value) -> R<Mouvement> {
    let mut axe = l(&o["axe"], [0.0, 1.0, 0.0], 10.0)?; let mut k = 0.0; let q = h(o)?; let genre = match o["genre"].as_str() { Some("tourne") => Genre::Tourne, Some("va") => Genre::Va, Some("anim") => Genre::Anim(texte(o["nom"].as_str().unwrap_or(""), 40)), Some("defile") => Genre::Defile(l(&o["k"], [1.0, 0.0], 100.0)?), Some("place") => { si(q > 0 && q < 65533, "horloge")?; Genre::Place { si: n(o, "si", 1.0, 0.0, 255.0)? as i32, vaut: n(o, "vaut", 1.0, 0.0, 255.0)? as i32 } } _ => return Err("mouvement".into()) };
    if !matches!(genre, Genre::Defile(_)) { k = n(o, "k", 1.0, -1000.0, 1000.0)?; if !matches!(genre, Genre::Place { .. }) { axe = unite(axe)?; } } Ok(Mouvement { h: q, genre, axe, k, ampl: n(o, "ampl", 0.0, -1000.0, 1000.0)? })
}

#[cfg(test)] mod essais {
    /// Un nom de ressource n'est jamais un chemin.
    #[test] fn noms_de_ressources() { for bon in ["satisfactory/Build_ConstructorMk1_C", "~quake/imp-1"] { assert_eq!(super::ressource(bon), bon); } for mauvais in ["", "x", "/x", "satisfactory/", "satisfactory/../../secret", "satisfactory/a/b", "C:/x", "a/b.uasset", "a\\b/c", "a/é"] { assert_eq!(super::ressource(mauvais), "", "{mauvais}"); } }
    use super::*;
    /// Des fichiers abîmés ou piégés : refusés, jamais de panique.
    #[test] fn mechants() {
        let mut d = crate::forme::Dessin::new(); d.boite([0.0; 3], [1.0; 3], 0.1); let bon = crate::forme::Forme { niveaux: vec![d], ..crate::forme::Forme::new(vec![crate::forme::Matiere::new("m", 0.0, 0.5)], |d, _| { d.boite([0.0; 3], [1.0; 3], 0.1); }) }.glb(0, true);
        let f = Forme::lire(&bon).unwrap(); assert!(!f.morceaux[0][0].indices.is_empty() && f.rayon > 0.5); let mut x: u32 = 99; let mut h = move || { x ^= x << 13; x ^= x >> 17; x ^= x << 5; x as usize }; let mut refus = 0;
        for i in 0..4000 { let mut b = bon.clone(); match i % 3 { 0 => b.truncate(h() % bon.len()), 1 => for _ in 0..1 + h() % 6 { let k = h() % b.len(); b[k] = h() as u8; }, _ => { let j = 20 + h() % 600.min(b.len() - 20); if b[j].is_ascii_digit() { b[j] = b'0' + (h() % 10) as u8; } } } if Forme::lire(&b).is_err() { refus += 1; } } assert!(refus > 1000, "{refus}");
        for s in ["{}", "[]", "{\"scene\":1}", "{\"scene\":1,\"nom\":\"a\",\"moi\":1,\"decor\":{\"sha\":\"../../etc\",\"gz\":1}}"] { assert!(Scene::new(&serde_json::from_str(s).unwrap()).is_err()); }
        assert!(png(&[0; 40]).is_err()); assert!(son(&[0; 100]).is_err()); assert_eq!(texte("a\u{202e}b\u{7}c", 10), "abc");
    }
}
