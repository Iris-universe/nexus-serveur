//! Un monde 3D fait ailleurs (Godot, Blender, Unity, three.js…) devient un univers : un fichier glTF 2.0, `.glb` ou `.gltf`.
//! On en tire les formes, les images (en PNG), les lumières, les murs et les sols où l'on marche, le départ et la porte.
//! Pris au nom des objets, comme dans Godot : `porte` ou `porte_NOM` (sa place, et devant soi en sortant), `depart` ; `…-colonly` = solide et invisible, `…-nocol` = visible et traversé.
use crate::{forme::{Dessin, Forme, Matiere}, pas::{Boite, Reglages}, serveur::{Porte, Scene}};
use serde_json::{json, Value};
use std::{collections::{BTreeMap, HashMap}, path::Path};

type R<T> = Result<T, String>;
type M = [[f64; 4]; 4]; // colonnes
const UN: M = [[1.0, 0.0, 0.0, 0.0], [0.0, 1.0, 0.0, 0.0], [0.0, 0.0, 1.0, 0.0], [0.0, 0.0, 0.0, 1.0]];
/// Les bornes du jeu qui nous reçoit (Scene.java, Forme.java), avec un peu de marge.
pub const SOMMETS: usize = 3_000_000; pub const BOITES: usize = 24_000; const FORMES: usize = 400; const PAR_FORME: usize = 200_000; const POINTS: u64 = 128 << 20;

fn fois(a: &M, b: &M) -> M { let mut r = [[0.0; 4]; 4]; for c in 0..4 { for l in 0..4 { r[c][l] = (0..4).map(|k| a[k][l] * b[c][k]).sum(); } } r }
fn point(m: &M, p: [f64; 3]) -> [f64; 3] { [0, 1, 2].map(|l| m[0][l] * p[0] + m[1][l] * p[1] + m[2][l] * p[2] + m[3][l]) }
fn sens(m: &M, p: [f64; 3]) -> [f64; 3] { [0, 1, 2].map(|l| m[0][l] * p[0] + m[1][l] * p[1] + m[2][l] * p[2]) }
fn moins(a: [f64; 3], b: [f64; 3]) -> [f64; 3] { [a[0] - b[0], a[1] - b[1], a[2] - b[2]] }
fn croix(a: [f64; 3], b: [f64; 3]) -> [f64; 3] { [a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]] }
fn long(a: [f64; 3]) -> f64 { (a[0] * a[0] + a[1] * a[1] + a[2] * a[2]).sqrt() }
fn trs(n: &Value) -> M {
    let v = |k: &str, d: &[f64]| -> Vec<f64> { n[k].as_array().map(|a| a.iter().map(|x| x.as_f64().unwrap_or(0.0)).collect::<Vec<_>>()).filter(|a| a.len() == d.len()).unwrap_or(d.to_vec()) };
    if n["matrix"].is_array() { let m = v("matrix", &[1.0, 0.0, 0.0, 0.0, 0.0, 1.0, 0.0, 0.0, 0.0, 0.0, 1.0, 0.0, 0.0, 0.0, 0.0, 1.0]); return [0, 1, 2, 3].map(|c| [m[c * 4], m[c * 4 + 1], m[c * 4 + 2], m[c * 4 + 3]]); }
    let (t, q, s) = (v("translation", &[0.0; 3]), v("rotation", &[0.0, 0.0, 0.0, 1.0]), v("scale", &[1.0; 3])); let (x, y, z, w) = (q[0], q[1], q[2], q[3]);
    [[(1.0 - 2.0 * (y * y + z * z)) * s[0], 2.0 * (x * y + z * w) * s[0], 2.0 * (x * z - y * w) * s[0], 0.0], [2.0 * (x * y - z * w) * s[1], (1.0 - 2.0 * (x * x + z * z)) * s[1], 2.0 * (y * z + x * w) * s[1], 0.0], [2.0 * (x * z + y * w) * s[2], 2.0 * (y * z - x * w) * s[2], (1.0 - 2.0 * (x * x + y * y)) * s[2], 0.0], [t[0], t[1], t[2], 1.0]]
}

/// Le fichier : son JSON et ses octets.
struct Gltf { j: Value, tampons: Vec<Vec<u8>>, dossier: std::path::PathBuf }
fn b64(s: &str) -> Vec<u8> { let mut r = vec![]; let (mut a, mut n) = (0u32, 0); for c in s.bytes() { let v = match c { b'A'..=b'Z' => c - b'A', b'a'..=b'z' => c - b'a' + 26, b'0'..=b'9' => c - b'0' + 52, b'+' | b'-' => 62, b'/' | b'_' => 63, _ => continue }; a = a << 6 | v as u32; n += 6; if n >= 8 { n -= 8; r.push((a >> n) as u8); } } r }
impl Gltf {
    fn lire(f: &Path) -> R<Self> {
        let b = std::fs::read(f).map_err(|e| format!("{} : {e}", f.display()))?; let dossier = f.parent().unwrap_or(Path::new(".")).to_path_buf(); let (mut j, mut bin) = (Value::Null, None);
        if b.starts_with(b"glTF") { let mut i = 12; while i + 8 <= b.len() { let n = u32::from_le_bytes(b[i..i + 4].try_into().unwrap()) as usize; let d = b.get(i + 8..i + 8 + n).ok_or("fichier coupé")?; match &b[i + 4..i + 8] { b"JSON" => j = serde_json::from_slice(d).map_err(|e| e.to_string())?, b"BIN\0" => bin = Some(d.to_vec()), _ => {} } i += 8 + n; } } else { j = serde_json::from_slice(&b).map_err(|e| format!("ni .glb ni .gltf : {e}"))?; }
        for e in j["extensionsRequired"].as_array().into_iter().flatten().filter_map(|x| x.as_str()) { if matches!(e, "KHR_draco_mesh_compression" | "EXT_meshopt_compression" | "KHR_texture_basisu") { return Err(format!("{e} : exporte sans compression, le nexus compresse lui-même")); } }
        let mut g = Self { j, tampons: vec![], dossier }; let l = g.j["buffers"].as_array().cloned().unwrap_or_default(); for x in &l { let t = match x["uri"].as_str() { Some(u) => g.fichier(u)?, None => bin.take().ok_or("données absentes")? }; g.tampons.push(t); } Ok(g)
    }
    /// Un fichier d'à côté : jamais hors du dossier.
    fn fichier(&self, u: &str) -> R<Vec<u8>> { if let Some(d) = u.strip_prefix("data:") { return Ok(b64(d.split_once(',').ok_or("data:")?.1)); } let u = u.replace("%20", " "); let p = Path::new(&u); if p.is_absolute() || u.contains("://") || p.components().any(|c| matches!(c, std::path::Component::ParentDir)) { return Err(format!("{u} : hors du dossier")); } std::fs::read(self.dossier.join(p)).map_err(|e| format!("{u} : {e}")) }
    fn vue(&self, i: &Value) -> R<(&[u8], usize)> { let v = &self.j["bufferViews"][i.as_u64().ok_or("vue")? as usize]; let n = |k: &str| v[k].as_u64().unwrap_or(0) as usize; let t = self.tampons.get(n("buffer")).ok_or("tampon")?; Ok((t.get(n("byteOffset")..n("byteOffset") + n("byteLength")).ok_or("vue hors du fichier")?, n("byteStride"))) }
    /// Une suite de nombres : k par élément.
    fn suite(&self, i: &Value) -> R<(usize, Vec<f64>)> {
        let a = &self.j["accessors"][i.as_u64().ok_or("suite")? as usize]; if a["sparse"].is_object() { return Err("suites creuses (sparse) : exporte sans".into()); } let k = match a["type"].as_str() { Some("SCALAR") => 1, Some("VEC2") => 2, Some("VEC3") => 3, Some("VEC4") => 4, _ => return Err("suite".into()) }; let n = a["count"].as_u64().unwrap_or(0) as usize; if n > 20_000_000 { return Err("trop de points".into()); }
        let ty = a["componentType"].as_u64().unwrap_or(0); let o = match ty { 5120 | 5121 => 1, 5122 | 5123 => 2, 5125 | 5126 => 4, _ => return Err("nombres inconnus".into()) }; if a["bufferView"].is_null() { return Ok((k, vec![0.0; n * k])); } let (d, pas) = self.vue(&a["bufferView"])?; let pas = if pas == 0 { o * k } else { pas }; let de = a["byteOffset"].as_u64().unwrap_or(0) as usize; let norme = a["normalized"] == json!(true);
        if n > 0 && de + (n - 1) * pas + o * k > d.len() { return Err("suite hors du fichier".into()); } let mut r = Vec::with_capacity(n * k);
        for e in 0..n { for c in 0..k { let p = de + e * pas + c * o; let x = match ty { 5120 => { let x = d[p] as i8 as f64; if norme { (x / 127.0).max(-1.0) } else { x } } 5121 => d[p] as f64 / if norme { 255.0 } else { 1.0 }, 5122 => { let x = i16::from_le_bytes([d[p], d[p + 1]]) as f64; if norme { (x / 32767.0).max(-1.0) } else { x } } 5123 => u16::from_le_bytes([d[p], d[p + 1]]) as f64 / if norme { 65535.0 } else { 1.0 }, 5125 => u32::from_le_bytes(d[p..p + 4].try_into().unwrap()) as f64, _ => f32::from_le_bytes(d[p..p + 4].try_into().unwrap()) as f64 }; r.push(if x.is_finite() { x } else { 0.0 }); } } Ok((k, r))
    }
}

/// Un morceau d'objet, dans son repère à lui.
struct Morceau { p: Vec<[f64; 3]>, n: Vec<[f64; 3]>, uv: Vec<[f32; 2]>, c: Vec<[u8; 4]>, i: Vec<u32>, matiere: usize }
/// Ce qu'on a trouvé en lisant, à dire à celui qui le branche.
#[derive(Default, Debug)] pub struct Bilan { pub sommets: usize, pub triangles: usize, pub objets: usize, pub boites: usize, pub finesse: f64, pub porte_trouvee: bool, pub laisses: Vec<String> }

fn srgb(x: f64) -> u8 { let x = x.clamp(0.0, 1.0); ((if x <= 0.0031308 { x * 12.92 } else { 1.055 * x.powf(1.0 / 2.4) - 0.055 }) * 255.0).round() as u8 }
fn nombres<const N: usize>(v: &Value, d: [f64; N]) -> [f64; N] { let mut r = d; if let Some(a) = v.as_array() { for (i, x) in a.iter().take(N).enumerate() { r[i] = x.as_f64().unwrap_or(d[i]); } } r }

/// Lit le monde. `plus` : le `univers.json` à côté, qui a toujours raison sur ce qu'on devine.
pub fn lire(f: &Path, plus: &Value) -> R<(Scene, Bilan)> { lire_avec(f, plus, "i", false) }
/// Une seule forme, avec ses images (leurs noms commencent par `prefixe`) : ce que `instances` peut poser et faire bouger.
pub fn forme(f: &Path, prefixe: &str) -> R<(Forme, BTreeMap<String, Vec<u8>>)> { let (mut s, _) = lire_avec(f, &Value::Null, prefixe, true)?; Ok((s.formes.remove("seule").ok_or("vide")?, s.images)) }
fn lire_avec(f: &Path, plus: &Value, prefixe: &str, seule: bool) -> R<(Scene, Bilan)> {
    let g = Gltf::lire(f)?; let mut bilan = Bilan::default(); let j = &g.j; let mut laisse = |s: &str| if !bilan.laisses.iter().any(|x| x == s) { bilan.laisses.push(s.into()) };
    if j["animations"].as_array().is_some_and(|a| !a.is_empty()) { laisse("les animations (le monde est montré immobile ; ce qui bouge se dit par le programme)"); } if j["skins"].as_array().is_some_and(|a| !a.is_empty()) { laisse("les squelettes (posés au repos)"); }
    // --- les images : en PNG, 2048 de côté au plus, moins s'il y en a beaucoup
    let mut images = BTreeMap::new(); let tex: Vec<Option<usize>> = j["textures"].as_array().into_iter().flatten().map(|t| t["extensions"]["EXT_texture_webp"]["source"].as_u64().or(t["source"].as_u64()).map(|x| x as usize)).collect();
    let mut servies: Vec<usize> = j["materials"].as_array().into_iter().flatten().filter_map(|m| tex.get(m["pbrMetallicRoughness"]["baseColorTexture"]["index"].as_u64()? as usize).copied().flatten()).collect(); servies.sort(); servies.dedup(); if servies.len() > 250 { return Err(format!("{} images de couleur : 250 au plus", servies.len())); }
    let mut lues = vec![]; for i in &servies { let x = &j["images"][*i]; let b = match x["uri"].as_str() { Some(u) => g.fichier(u)?, None => g.vue(&x["bufferView"])?.0.to_vec() }; let im = image::load_from_memory(&b).map_err(|e| format!("image {} : {e}", x["name"].as_str().unwrap_or("?")))?; lues.push((*i, im)); }
    let total: u64 = lues.iter().map(|(_, m)| m.width().min(2048) as u64 * m.height().min(2048) as u64).sum(); let cote = if total > POINTS { (2048.0 * (POINTS as f64 / total as f64).sqrt()) as u32 } else { 2048 }.max(64);
    let mut trous = HashMap::new(); for (i, im) in lues { let im = if im.width() > cote || im.height() > cote { im.resize(cote, cote, image::imageops::FilterType::Triangle) } else { im }; trous.insert(i, im.color().has_alpha()); let mut b = std::io::Cursor::new(vec![]); let r = if im.color().has_alpha() { image::DynamicImage::from(im.to_rgba8()).write_to(&mut b, image::ImageFormat::Png) } else { image::DynamicImage::from(im.to_rgb8()).write_to(&mut b, image::ImageFormat::Png) }; r.map_err(|e| e.to_string())?; images.insert(format!("{prefixe}{i}"), b.into_inner()); }
    // --- les matières
    let mut matieres = vec![]; let mut teintes = vec![]; let mut uvs = vec![];
    for m in j["materials"].as_array().into_iter().flatten() {
        let p = &m["pbrMetallicRoughness"]; let c = nombres(&p["baseColorFactor"], [1.0; 4]); let t = &p["baseColorTexture"]; let im = t["index"].as_u64().and_then(|i| *tex.get(i as usize)?); let mode = m["alphaMode"].as_str().unwrap_or("OPAQUE"); let l = nombres(&m["emissiveFactor"], [0.0; 3]); let nue = m["extensions"]["KHR_materials_unlit"].is_object();
        if m["emissiveTexture"].is_object() || m["normalTexture"].is_object() { laisse("les images de relief et de lueur (la couleur seule est gardée)"); }
        let mut x = Matiere::new(Box::leak(m["name"].as_str().unwrap_or("").chars().take(40).collect::<String>().into_boxed_str()), p["metallicFactor"].as_f64().unwrap_or(1.0) as f32, p["roughnessFactor"].as_f64().unwrap_or(1.0) as f32); if p["metallicRoughnessTexture"].is_object() { x.metal = 0.0; x.rugueux = x.rugueux.min(0.85); }
        if let Some(i) = im { x.image = Some(Box::leak(format!("{prefixe}{i}").into_boxed_str())); } if m["emissiveTexture"].is_null() && l != [0.0; 3] { x.lueur = l.map(|v| v as f32); x.force = m["extensions"]["KHR_materials_emissive_strength"]["emissiveStrength"].as_f64().unwrap_or(1.0) as f32; }
        if mode == "BLEND" { if im.is_some_and(|i| trous[&i]) && c[3] > 0.99 { x.coupe = 0.5; } else { x.alpha = c[3] as f32; } } else if mode == "MASK" { x.coupe = m["alphaCutoff"].as_f64().unwrap_or(0.5) as f32; } x.double = m["doubleSided"] == json!(true); x.nue = nue; matieres.push(x); teintes.push(c);
        let e = &t["extensions"]["KHR_texture_transform"]; uvs.push((nombres(&e["offset"], [0.0; 2]), nombres(&e["scale"], [1.0; 2]), e["rotation"].as_f64().unwrap_or(0.0), e["texCoord"].as_u64().or(t["texCoord"].as_u64()).unwrap_or(0)));
    }
    let defaut = matieres.len(); matieres.push(Matiere::new("", 0.0, 0.8)); teintes.push([1.0; 4]); uvs.push(([0.0; 2], [1.0; 2], 0.0, 0));
    // --- les objets
    let mut objets: Vec<Vec<Morceau>> = vec![];
    for m in j["meshes"].as_array().into_iter().flatten() { let mut l = vec![]; for p in m["primitives"].as_array().into_iter().flatten() {
        let mode = p["mode"].as_u64().unwrap_or(4); if mode < 4 { laisse("les points et les traits"); continue; } let a = &p["attributes"]; let (k, q) = g.suite(&a["POSITION"])?; if k != 3 { return Err("places".into()); } let p3 = |v: &[f64]| -> Vec<[f64; 3]> { v.chunks_exact(3).map(|x| [x[0], x[1], x[2]]).collect() }; let pos = p3(&q); let nb = pos.len(); let mat = p["material"].as_u64().map_or(defaut, |x| (x as usize).min(defaut));
        let n = if a["NORMAL"].is_null() { vec![] } else { p3(&g.suite(&a["NORMAL"])?.1) }; let (o, e, r, canal) = uvs[mat]; let cle = format!("TEXCOORD_{canal}"); let uv = if a[&cle].is_null() { vec![[0.0; 2]; nb] } else { let (s, c) = r.sin_cos(); g.suite(&a[&cle])?.1.chunks_exact(2).map(|x| { let (u, v) = (x[0] * e[0], x[1] * e[1]); [(u * c + v * s + o[0]) as f32, (-u * s + v * c + o[1]) as f32] }).collect() };
        let t = teintes[mat]; let c = if a["COLOR_0"].is_null() { vec![[srgb(t[0]), srgb(t[1]), srgb(t[2]), 255]; nb] } else { let (k, q) = g.suite(&a["COLOR_0"])?; q.chunks_exact(k).map(|x| [srgb(x[0] * t[0]), srgb(x[1] * t[1]), srgb(x[2] * t[2]), 255]).collect() };
        let i: Vec<u32> = if p["indices"].is_null() { (0..nb as u32).collect() } else { g.suite(&p["indices"])?.1.iter().map(|x| *x as u32).collect() }; let i: Vec<u32> = match mode { 5 => i.windows(3).enumerate().flat_map(|(k, x)| if k % 2 == 0 { [x[0], x[1], x[2]] } else { [x[1], x[0], x[2]] }).collect(), 6 => i.windows(2).skip(1).flat_map(|x| [i[0], x[0], x[1]]).collect(), _ => i };
        if i.iter().any(|x| *x as usize >= nb) || uv.len() != nb || c.len() != nb { return Err("un objet est abîmé".into()); }
        // sans normales : celles des triangles, donc des points à eux
        let mut m = if n.len() == nb { Morceau { p: pos, n, uv, c, i, matiere: mat } } else { let mut m = Morceau { p: vec![], n: vec![], uv: vec![], c: vec![], i: vec![], matiere: mat }; for t in i.chunks_exact(3) { let q = [0, 1, 2].map(|k| pos[t[k] as usize]); let n = croix(moins(q[1], q[0]), moins(q[2], q[0])); for k in 0..3 { m.i.push(m.p.len() as u32); m.p.push(q[k]); m.n.push(n); m.uv.push(uv[t[k] as usize]); m.c.push(c[t[k] as usize]); } } m }; m.i.truncate(m.i.len() / 3 * 3); l.push(m); } objets.push(l); }
    // --- qui est où
    let noeuds = j["nodes"].as_array().cloned().unwrap_or_default(); let racines: Vec<usize> = match j["scenes"][j["scene"].as_u64().unwrap_or(0) as usize]["nodes"].as_array() { Some(a) => a.iter().filter_map(|x| x.as_u64()).map(|x| x as usize).collect(), None => (0..noeuds.len()).collect() };
    let echelle = plus["echelle"].as_f64().unwrap_or(1.0); let mut pile: Vec<(usize, M, usize)> = racines.into_iter().map(|i| (i, [[echelle, 0.0, 0.0, 0.0], [0.0, echelle, 0.0, 0.0], [0.0, 0.0, echelle, 0.0], UN[3]], 0)).collect(); let mut poses: Vec<(usize, M, bool, bool)> = vec![]; let (mut portes, mut depart, mut lumieres) = (vec![], None, vec![]); let mut vus = 0;
    while let Some((i, m, prof)) = pile.pop() {
        vus += 1; if vus > 200_000 || prof > 200 { return Err("arbre d'objets trop grand".into()); } let Some(n) = noeuds.get(i) else { continue }; let m = fois(&m, &trs(n)); let nom = n["name"].as_str().unwrap_or("").to_lowercase(); let ici = point(&m, [0.0; 3]);
        // devant un objet : +Z en glTF, comme pour nos portes ; lacet 0 = +Z, en tournant vers -X
        let lacet = || { let d = sens(&m, [0.0, 0.0, 1.0]); (-d[0]).atan2(d[2]).to_degrees() }; if nom == "porte" || nom.starts_with("porte_") { let id = if nom == "porte" { "monde".to_string() } else { crate::hote::court(&nom[6..]) }; portes.push((id, ici, lacet())); } else if nom == "depart" { depart = Some(ici); }
        else if let Some(k) = n["mesh"].as_u64() { if (k as usize) < objets.len() { let cache = nom.ends_with("-colonly") || nom.ends_with("-convcolonly"); poses.push((k as usize, m, !cache, !nom.ends_with("-nocol"))); } }
        if let Some(l) = n["extensions"]["KHR_lights_punctual"]["light"].as_u64() { let l = &j["extensions"]["KHR_lights_punctual"]["lights"][l as usize]; let c = nombres(&l["color"], [1.0; 3]); let f = l["intensity"].as_f64().unwrap_or(1.0); if l["type"] == "directional" { let d = sens(&m, [0.0, 0.0, -1.0]); lumieres.insert(0, json!({"genre": "soleil", "dir": d, "couleur": c, "force": if f > 20.0 { 3.4 } else { (f * 1.1).clamp(0.5, 6.0) }})); } else { lumieres.push(json!({"genre": "point", "p": ici, "couleur": c, "force": (f / if f > 60.0 { 54.0 } else { 1.0 }).clamp(0.2, 60.0), "portee": l["range"].as_f64().unwrap_or(14.0).clamp(1.0, 60.0)})); } }
        for e in n["children"].as_array().into_iter().flatten().filter_map(|x| x.as_u64()) { pile.push((e as usize, m, prof + 1)); }
    }
    if poses.is_empty() { return Err("aucun objet dans ce monde".into()); }
    let soleils = lumieres.iter().filter(|l| l["genre"] == "soleil").count(); if soleils > 1 { laisse("les soleils en trop"); lumieres.drain(1..soleils); } if lumieres.len() > 500 { laisse("les lumières au-delà de 500"); lumieres.truncate(500); }
    // --- les formes : un objet répété est partagé ; le reste est fondu, par carrés de terrain
    let mut combien = vec![0; objets.len()]; for p in poses.iter().filter(|p| p.2) { combien[p.0] += 1; } let sommets = |k: usize| objets[k].iter().map(|m| m.p.len()).sum::<usize>(); let droite = |m: &M| { let e = [0, 1, 2].map(|c| long([m[c][0], m[c][1], m[c][2]])); let r = [0, 1, 2].map(|c| [m[c][0] / e[0], m[c][1] / e[0], m[c][2] / e[0]]); let x = croix(r[0], r[1]); (e.iter().all(|x| (x / e[0] - 1.0).abs() < 1e-3 && *x > 1e-3) && x[0] * r[2][0] + x[1] * r[2][1] + x[2] * r[2][2] > 0.99).then_some((e[0], r)) };
    let (mut formes, mut instances) = (BTreeMap::new(), vec![]); let mut partages: Vec<usize> = (0..objets.len()).filter(|k| combien[*k] > 3 && sommets(*k) > 60 && sommets(*k) < PAR_FORME).collect(); partages.sort_by_key(|k| std::cmp::Reverse(combien[*k] * sommets(*k))); partages.truncate(FORMES / 2);
    let (mut lo, mut hi) = ([f64::MAX; 3], [f64::MIN; 3]); for (k, m, voir, _) in &poses { if *voir { for q in &objets[*k] { for p in q.p.iter() { let x = point(m, *p); for i in 0..3 { lo[i] = lo[i].min(x[i]); hi[i] = hi[i].max(x[i]); } } } } } if lo[0] > hi[0] { return Err("rien de visible dans ce monde".into()); }
    let remplir = |d: &mut Dessin, q: &Morceau, t: &[u32], m: &M| {
        while d.mailles.len() <= q.matiere { d.mailles.push(Default::default()); } let l = &mut d.mailles[q.matiere]; let det = { let x = croix([m[0][0], m[0][1], m[0][2]], [m[1][0], m[1][1], m[1][2]]); x[0] * m[2][0] + x[1] * m[2][1] + x[2] * m[2][2] }; let (a, b, c) = ([m[0][0], m[0][1], m[0][2]], [m[1][0], m[1][1], m[1][2]], [m[2][0], m[2][1], m[2][2]]); let co = [croix(b, c), croix(c, a), croix(a, b)]; let s = if det < 0.0 { -1.0 } else { 1.0 };
        let mut rang: HashMap<u32, u32> = HashMap::new(); for t in t.chunks_exact(3) { let t = if det < 0.0 { [t[0], t[2], t[1]] } else { [t[0], t[1], t[2]] }; for i in t { let k = *rang.entry(i).or_insert_with(|| { let i = i as usize; let n = q.n[i]; let n = [0, 1, 2].map(|l| ((co[0][l] * n[0] + co[1][l] * n[1] + co[2][l] * n[2]) * s) as f32); l.p.push(point(m, q.p[i]).map(|x| x as f32)); l.n.push(crate::forme::unite(n)); l.uv.push(q.uv[i]); l.c.push(q.c[i]); l.os.push(0); l.p.len() as u32 - 1 }); l.i.push(k); } }
    };
    if seule { let mut d = Dessin::new(); for (k, m, voir, _) in &poses { if *voir { for q in &objets[*k] { remplir(&mut d, q, &q.i, m); } } } let n = d.mailles.iter().map(|m| m.p.len()).sum::<usize>(); if n > 500_000 { return Err(format!("{n} sommets : trop pour une forme")); } return Ok((Scene { formes: [("seule".to_string(), Forme { matieres, niveaux: vec![d], ..Default::default() })].into(), images, ..Default::default() }, bilan)); }
    let mut finir = |nom: String, d: Dessin| { bilan.sommets += d.mailles.iter().map(|m| m.p.len()).sum::<usize>(); formes.insert(nom, Forme { matieres: matieres.clone(), niveaux: vec![d], ..Default::default() }); };
    for k in &partages { let mut d = Dessin::new(); for q in &objets[*k] { remplir(&mut d, q, &q.i, &UN); } finir(format!("o{k}"), d); }
    let surface = (hi[0] - lo[0]).max(1.0) * (hi[2] - lo[2]).max(1.0); let carre = (surface / (FORMES as f64 / 4.0)).sqrt().max(12.0); let mut tas: BTreeMap<(i32, i32, u32), (Dessin, usize)> = BTreeMap::new(); let mut plein: HashMap<(i32, i32), u32> = HashMap::new();
    for (k, m, voir, _) in &poses { if !voir { continue; } for q in &objets[*k] { bilan.triangles += q.i.len() / 3; } bilan.objets += 1;
        if partages.contains(k) { if let Some((e, r)) = droite(m) { let (a, b, c) = (r[0], r[1], r[2]); let t = a[0] + b[1] + c[2]; let q = if t > 0.0 { let s = (t + 1.0).sqrt() * 2.0; [(b[2] - c[1]) / s, (c[0] - a[2]) / s, (a[1] - b[0]) / s, s / 4.0] } else if a[0] > b[1] && a[0] > c[2] { let s = (1.0 + a[0] - b[1] - c[2]).sqrt() * 2.0; [s / 4.0, (b[0] + a[1]) / s, (c[0] + a[2]) / s, (b[2] - c[1]) / s] } else if b[1] > c[2] { let s = (1.0 + b[1] - a[0] - c[2]).sqrt() * 2.0; [(b[0] + a[1]) / s, s / 4.0, (c[1] + b[2]) / s, (c[0] - a[2]) / s] } else { let s = (1.0 + c[2] - a[0] - b[1]).sqrt() * 2.0; [(c[0] + a[2]) / s, (c[1] + b[2]) / s, s / 4.0, (a[1] - b[0]) / s] }; instances.push(json!({"f": format!("o{k}"), "p": [m[3][0], m[3][1], m[3][2]], "r": q, "e": e})); continue; } }
        for q in &objets[*k] { let mut par: BTreeMap<(i32, i32), Vec<u32>> = BTreeMap::new(); for t in q.i.chunks_exact(3) { let c = t.iter().map(|i| point(m, q.p[*i as usize])).fold([0.0; 2], |a, p| [a[0] + p[0] / 3.0, a[1] + p[2] / 3.0]); par.entry((((c[0] - lo[0]) / carre) as i32, ((c[1] - lo[2]) / carre) as i32)).or_default().extend(t); }
            for (c, l) in par { for l in l.chunks(PAR_FORME) { let n = plein.entry(c).or_insert(0); if tas.get(&(c.0, c.1, *n)).is_some_and(|x| x.1 + l.len() > PAR_FORME) { *n += 1; } let x = tas.entry((c.0, c.1, *n)).or_insert_with(|| (Dessin::new(), 0)); x.1 += l.len(); remplir(&mut x.0, q, l, m); } } } }
    for ((a, b, c), (d, _)) in tas { let n = format!("t{a}_{b}_{c}"); instances.push(json!({"f": n, "p": [0, 0, 0]})); finir(n, d); }
    if bilan.sommets > SOMMETS { return Err(format!("{} sommets : {SOMMETS} au plus, simplifie les objets les plus lourds", bilan.sommets)); } if formes.len() > 500 || instances.len() > 100_000 { return Err("trop d'objets différents".into()); }
    // --- où l'on marche
    let boites = if let Some(a) = plus["boites"].as_array() { a.iter().map(|b| { let b = nombres(b, [0.0; 6]); Boite { a: [b[0], b[1], b[2]], b: [b[3], b[4], b[5]], h: 0, dir: [0.0; 3] } }).collect() } else {
        let seuls = poses.iter().any(|p| !p.2); if seuls { poses.retain(|p| !p.2); } let mut tri = vec![]; for (k, m, _, dur) in &poses { if !dur { continue; } for q in &objets[*k] { for t in q.i.chunks_exact(3) { tri.push([0, 1, 2].map(|i| point(m, q.p[t[i] as usize]))); } } } let centre = portes.first().map(|p| [p.1[0], p.1[2]]); let (b, f) = solides(&tri, centre)?; bilan.finesse = f; b };
    bilan.boites = boites.len(); let r = Reglages::default();
    // --- la porte et le départ
    for p in plus["portes"].as_array().into_iter().flatten() { let id = p["id"].as_str().unwrap_or("monde").to_string(); portes.retain(|x| x.0 != id); portes.push((id, nombres(&p["p"], [0.0; 3]), p["yaw"].as_f64().unwrap_or(0.0))); }
    let (mut la, mut lb) = (lo, hi); for i in [0, 2] { la[i] = la[i].max(boites.iter().map(|b: &Boite| b.a[i]).fold(f64::MAX, f64::min)); lb[i] = lb[i].min(boites.iter().map(|b| b.b[i]).fold(f64::MIN, f64::max)); } if hi[0] - lo[0] > 420.0 || hi[2] - lo[2] > 420.0 { bilan.laisses.push("ce qui est loin se voit, mais on ne marche que dans un carré de 400 m autour de la porte".into()); }
    if portes.is_empty() { let (p, y) = trouver(&boites, la, lb).ok_or("aucun endroit plat et dégagé pour la porte : pose un objet vide nommé « porte »")?; portes.push(("monde".into(), p, y)); } else { bilan.porte_trouvee = true; } portes.sort_by(|a, b| a.0.cmp(&b.0)); portes.dedup_by(|a, b| a.0 == b.0); portes.truncate(64);
    for p in &mut portes { if let Some(y) = sol(&boites, p.1, 1.5) { p.1[1] = y; } }
    let (_, q, y) = &portes[0]; let (s, c) = y.to_radians().sin_cos(); let depart = plus["depart"].as_array().map(|_| nombres(&plus["depart"], [0.0; 3])).or(depart).unwrap_or([q[0] - s * 2.0, q[1] + 0.05, q[2] + c * 2.0]);
    if soleils == 0 && plus["decor"]["lumieres"].is_null() { lumieres.insert(0, json!({"genre": "soleil", "dir": [-0.45, -0.75, 0.48], "couleur": [1.0, 0.95, 0.86], "force": 3.0})); }
    let mut decor = json!({"instances": instances, "lumieres": lumieres, "ciel": {"haut": [0.16, 0.34, 0.66], "horizon": [0.66, 0.78, 0.9], "bas": [0.3, 0.33, 0.36]}}); if let Value::Object(d) = &plus["decor"] { for (k, v) in d { if k == "instances" { decor[k].as_array_mut().unwrap().extend(v.as_array().cloned().unwrap_or_default()); } else { decor[k] = v.clone(); } } }
    formes.insert("voyageur".into(), voyageur());
    let nom = plus["nom"].as_str().map(String::from).unwrap_or_else(|| f.file_stem().map_or("Un monde".into(), |x| x.to_string_lossy().into_owned())); let sons = BTreeMap::new();
    Ok((Scene { nom: nom.chars().take(40).collect(), formes, images, sons, decor, boites, reglages: r, depart, portes: portes.into_iter().map(|(id, p, yaw)| Porte { id: Box::leak(id.into_boxed_str()), p, yaw }).collect(), voyageur: "voyageur", commandes: json!([{"id": "agir", "nom": "Utiliser"}]), tic: crate::tic::Etre::lire(&plus["tic"]), ..Default::default() }, bilan))
}
/// Les autres visiteurs : une silhouette simple.
pub fn voyageur() -> Forme { Forme::new(vec![Matiere::new("corps", 0.0, 0.7)], |d, l| { let n = [14, 10, 6][l]; d.teinte(0x3d6fb4).tourne([0.0; 3], 1, &[(0.0, 0.0), (0.2, 0.02), (0.27, 0.7), (0.24, 1.3), (0.0, 1.42)], n); d.teinte(0xe8c9a4).boule([0.0, 1.6, 0.0], 0.19, n); }) }

/// Le sol sous un point, à `h` mètres près.
pub fn sol(b: &[Boite], p: [f64; 3], h: f64) -> Option<f64> { b.iter().filter(|b| b.a[0] <= p[0] && b.b[0] >= p[0] && b.a[2] <= p[2] && b.b[2] >= p[2] && (b.b[1] - p[1]).abs() <= h).map(|b| b.b[1]).min_by(|x, y| (x - p[1]).abs().total_cmp(&(y - p[1]).abs())) }
fn libre(b: &[Boite], a: [f64; 3], z: [f64; 3]) -> bool { !b.iter().any(|b| (0..3).all(|i| b.a[i] < z[i] && b.b[i] > a[i])) }
/// Un endroit plat, dégagé et à ciel ouvert si possible, près du milieu : là où l'on pose la porte.
fn trouver(b: &[Boite], lo: [f64; 3], hi: [f64; 3]) -> Option<([f64; 3], f64)> {
    let mi = [(lo[0] + hi[0]) / 2.0, (lo[2] + hi[2]) / 2.0]; let grand = (hi[0] - lo[0]).max(hi[2] - lo[2]).max(1.0); let pas = (grand / 40.0).max(1.0); let mut mieux: Option<(f64, [f64; 3], f64)> = None;
    // par carrés de 4 m, chacun avec ce qui l'entoure à 2 m : on ne regarde que le voisinage
    let mut g: HashMap<(i32, i32), Vec<Boite>> = HashMap::new(); let k = |x: f64| (x / 4.0).floor() as i32; for x in b { for u in k(x.a[0] - 2.0)..=k(x.b[0] + 2.0) { for v in k(x.a[2] - 2.0)..=k(x.b[2] + 2.0) { g.entry((u, v)).or_default().push(x.clone()); } } } let vide = vec![]; let pres = |x: f64, z: f64| g.get(&(k(x), k(z))).unwrap_or(&vide);
    for i in 0..=40 { for k in 0..=40 { let (x, z) = (lo[0] + pas * i as f64, lo[2] + pas * k as f64); if x > hi[0] || z > hi[2] { continue; } let b = pres(x, z); let mut l: Vec<f64> = b.iter().filter(|b| b.a[0] <= x && b.b[0] >= x && b.a[2] <= z && b.b[2] >= z).map(|b| b.b[1]).collect(); l.sort_by(|a, b| a.total_cmp(b)); l.dedup_by(|a, b| (*a - *b).abs() < 0.3);
        for y in l { if !libre(b, [x - 1.6, y + 0.45, z - 1.6], [x + 1.6, y + 3.2, z + 1.6]) { continue; } let tenu = [(-1.3, -1.3), (1.3, -1.3), (-1.3, 1.3), (1.3, 1.3)].iter().filter(|(u, v)| sol(b, [x + u, y, z + v], 0.4).is_some()).count(); if tenu < 4 { continue; } let ciel = libre(b, [x - 0.3, y + 3.0, z - 0.3], [x + 0.3, 1e6, z + 0.3]);
            // la porte regarde du côté où il y a le plus de place à parcourir
            let (mut meilleur, mut yaw) = (0.0, 0.0); for a in 0..8 { let g = a as f64 * 45.0; let (s, c) = g.to_radians().sin_cos(); let mut d = 0.0; let mut h = y; for q in 1..=20 { let (u, v) = (x - s * q as f64, z + c * q as f64); let b = pres(u, v); let Some(n) = sol(b, [u, h, v], 0.6) else { break }; if !libre(b, [u - 0.4, n + 0.6, v - 0.4], [u + 0.4, n + 1.8, v + 0.4]) { break; } h = n; d = q as f64; } if d > meilleur { meilleur = d; yaw = g; } }
            let note = meilleur + if ciel { 8.0 } else { 0.0 } - ((x - mi[0]).hypot(z - mi[1])) / grand * 16.0; if meilleur >= 3.0 && mieux.is_none_or(|m| note > m.0) { mieux = Some((note, [x, y, z], yaw)); } } } } mieux.map(|m| (m.1, m.2))
}

/// Les triangles deviennent des boîtes où l'on marche et se cogne. Au plus fin d'abord ; plus gros si ça en fait trop.
pub fn solides(tri: &[[[f64; 3]; 3]], centre: Option<[f64; 2]>) -> R<(Vec<Boite>, f64)> {
    // un monde immense : on marche dans un carré de 400 m, autour de la porte ou du gros des objets ; au-delà, on voit, mais on tombe et on revient au départ
    let grand = |t: &[[f64; 3]; 3]| (0..3).step_by(2).any(|i| (0..3).map(|k| t[k][i]).fold(f64::MIN, f64::max) - (0..3).map(|k| t[k][i]).fold(f64::MAX, f64::min) > 64.0); let mut bord = [[f64::MIN, f64::MAX]; 2];
    for (k, i) in [(0, 0), (1, 2)] { let mut l: Vec<f64> = tri.iter().filter(|t| !grand(t)).flat_map(|t| t.iter().map(move |p| p[i])).collect(); l.sort_by(|a, b| a.total_cmp(b)); let (a, z, m) = if l.is_empty() { (-70.0, 70.0, 0.0) } else { (l[0], l[l.len() - 1], l[l.len() / 2]) }; let m = centre.map_or(m, |c| c[k]); bord[k] = [(a - 30.0).max(m - 200.0), (z + 30.0).min(m + 200.0)]; }
    let mut court = Vec::with_capacity(tri.len()); for t in tri { if [(0, 0), (1, 2)].iter().all(|(k, i)| t.iter().all(|p| p[*i] >= bord[*k][0] && p[*i] <= bord[*k][1])) { court.push(*t); continue; } let mut p = t.to_vec(); for (k, i) in [(0, 0), (1, 2)] { p = couper(&p, i, bord[k][0], 1.0); p = couper(&p, i, bord[k][1], -1.0); } for k in 2..p.len() { court.push([p[0], p[k - 1], p[k]]); } } let tri = &court[..];
    // fin près de la porte, plus gros au loin : on y passe moins, et le jeu refait ses pas contre toutes ces boîtes
    let mi = centre.unwrap_or([(bord[0][0] + bord[0][1]) / 2.0, (bord[1][0] + bord[1][1]) / 2.0]); let zone = |r: f64, dedans: bool| -> Vec<[[f64; 3]; 3]> { tri.iter().filter(|t| ((t[0][0] - mi[0]).abs().max((t[0][2] - mi[1]).abs()) < r) == dedans).copied().collect() };
    // ce qui est plat ou droit se regroupe ; une pente fait une boîte par case : inutile d'essayer trop fin
    let trop = |l: &[[[f64; 3]; 3]], f: f64| { let (mut a, mut p) = (0.0, 0.0); for t in l { let n = croix(moins(t[1], t[0]), moins(t[2], t[0])); let x = long(n) / 2.0; a += x; if n.iter().all(|c| c.abs() < x * 1.999) { p += x; } } a / (f * f) > 6e6 || p / (f * f) > 2.5 * BOITES as f64 };
    for f in [0.25, 0.35, 0.5] { if trop(tri, f) { continue; } let b = boites(tri, f); if b.len() <= BOITES { return Ok((b, f)); } }
    // tous les réglages à la fois ; le plus fin qui tient gagne
    let l: Vec<_> = std::thread::scope(|e| { let t: Vec<_> = [(1e9, 0.75, 0.75), (90.0, 0.5, 2.0), (60.0, 0.5, 3.0), (60.0, 0.75, 4.0), (40.0, 1.0, 5.0), (40.0, 1.5, 8.0)].into_iter().map(|(r, f, g)| { let (zone, trop) = (&zone, &trop); e.spawn(move || { let (x, y) = (zone(r, true), zone(r, false)); if trop(&x, f) || trop(&y, g) { return None; } let mut b = boites(&x, f); b.extend(boites(&y, g)); Some((b, f)) }) }).collect(); t.into_iter().filter_map(|t| t.join().ok()?).collect() });
    let mut mieux = None; for x in l { if x.0.len() <= BOITES { mieux = mieux.or(Some(x)); break; } if x.0.len() < 2 * BOITES && mieux.is_none() { mieux = Some(x); } }
    mieux.ok_or("trop de murs et de sols : donne des formes simples nommées « …-colonly »".into())
}
type Cle = (i32, i32, i32, u8, i32);
fn boites(tri: &[[[f64; 3]; 3]], f: f64) -> Vec<Boite> {
    let h = f.max(0.5); let mut c: HashMap<Cle, [[f64; 3]; 2]> = HashMap::new(); let pas = [f, h, f]; let ep = if f > 0.5 { f / 2.0 } else { 0.0 }; // de grandes cases : une roche aux mille facettes n'y fait plus une boîte par facette
    for t in tri {
        let n = croix(moins(t[1], t[0]), moins(t[2], t[0])); let l = long(n); if l < 1e-9 { continue; } let a = n.map(|x| (x / l).abs()); let axe = if a[1] > 0.6 { 1 } else if a[0] > a[2] { 0 } else { 2 };
        // on coupe le triangle par tranches sur x, puis z, puis y
        let mut l = vec![(t.to_vec(), [0i32; 3])]; for q in [0, 2, 1] { let mut m = vec![]; for (p, k) in l { let (lo, hi) = p.iter().fold((f64::MAX, f64::MIN), |a, v| (a.0.min(v[q]), a.1.max(v[q]))); let (i0, i1) = ((lo / pas[q] + 1e-6).floor() as i32, ((hi / pas[q] - 1e-6).floor() as i32).max((lo / pas[q] + 1e-6).floor() as i32)); for i in i0..=i1 { let mut d = p.clone(); if i > i0 { d = couper(&d, q, i as f64 * pas[q], 1.0); } if i < i1 { d = couper(&d, q, (i + 1) as f64 * pas[q], -1.0); } if d.len() > 2 { let mut k = k; k[q] = i; m.push((d, k)); } } } l = m; }
        for (p, k) in l { let (mut lo, mut hi) = ([f64::MAX; 3], [f64::MIN; 3]); for v in &p { for i in 0..3 { lo[i] = lo[i].min(v[i]); hi[i] = hi[i].max(v[i]); } } let plan = ((lo[axe] + hi[axe]) / 2.0 / if axe == 1 { ep.max(0.25) } else { ep.max(0.12) }).round() as i32; let e = c.entry((k[0], k[1], k[2], axe as u8, plan)).or_insert([lo, hi]); for i in 0..3 { e[0][i] = e[0][i].min(lo[i]); e[1][i] = e[1][i].max(hi[i]); } }
    }
    // des nombres ronds, pour que les voisines se rejoignent ; les pentes d'autant plus rondes que les cases sont grandes
    let g = (f / 8.0).max(0.03125); let r = |x: f64, g: f64| (x / g).round() as i32; let mut b: Vec<[i32; 6]> = c.values().map(|[a, z]| { let mut q = [r(a[0], 1.0 / 32.0), r(a[1], g), r(a[2], 1.0 / 32.0), r(z[0], 1.0 / 32.0), r(z[1], g), r(z[2], 1.0 / 32.0)]; for i in [0, 2] { if q[i] == q[i + 3] { q[i + 3] += 1; } } q }).collect();
    b.sort(); b.dedup();
    // deux boîtes qui se touchent et ont le même flanc n'en font qu'une : le long de x, de z, de y, tant que ça sert
    for tour in 0..6 { let avant = b.len(); for q in [0, 2, 1] { let (u, w) = ((q + 1) % 3, (q + 2) % 3); b.sort_by_key(|x| (x[u], x[u + 3], x[w], x[w + 3], x[q], x[q + 3])); let mut m: Vec<[i32; 6]> = Vec::with_capacity(b.len()); for x in &b { if let Some(d) = m.last_mut() { if d[u] == x[u] && d[u + 3] == x[u + 3] && d[w] == x[w] && d[w + 3] == x[w + 3] && x[q] <= d[q + 3] { d[q + 3] = d[q + 3].max(x[q + 3]); continue; } } m.push(*x); } b = m; } if b.len() == avant && tour > 0 { break; } }
    // un sol fait au moins 10 cm : on ne passe pas à travers en tombant vite
    b.into_iter().map(|x| { let y = x[4] as f64 * g; Boite { a: [x[0] as f64 / 32.0, (x[1] as f64 * g).min(y - 0.1), x[2] as f64 / 32.0], b: [x[3] as f64 / 32.0, y, x[5] as f64 / 32.0], h: 0, dir: [0.0; 3] } }).collect()
}
fn couper(p: &[[f64; 3]], q: usize, x: f64, s: f64) -> Vec<[f64; 3]> { let mut r = vec![]; for i in 0..p.len() { let (a, b) = (p[i], p[(i + 1) % p.len()]); let (da, db) = ((a[q] - x) * s, (b[q] - x) * s); if da >= 0.0 { r.push(a); } if (da > 0.0 && db < 0.0) || (da < 0.0 && db > 0.0) { let t = da / (da - db); let mut c = [0, 1, 2].map(|k| a[k] + (b[k] - a[k]) * t); c[q] = x; r.push(c); } } r }

#[cfg(test)] mod essais {
    use super::*; use crate::pas::{pas, Commande, Corps};
    fn mur(a: [f64; 3], b: [f64; 3], c: [f64; 3], d: [f64; 3]) -> Vec<[[f64; 3]; 3]> { vec![[a, b, c], [a, c, d]] }
    /// Un sol, un mur percé d'une porte de 90 cm, une pente : on passe la porte, on monte la pente, on ne traverse rien.
    #[test] fn on_marche_dessus() {
        let mut t = mur([-10.0, 0.0, -10.0], [10.0, 0.0, -10.0], [10.0, 0.0, 10.0], [-10.0, 0.0, 10.0]); for (a, b, y) in [(-10.0, -0.45, 0.0), (0.45, 10.0, 0.0), (-0.45, 0.45, 2.1)] { t.extend(mur([a, y, 3.0], [b, y, 3.0], [b, 3.0, 3.0], [a, 3.0, 3.0])); } t.extend(mur([-2.0, 0.0, 5.0], [2.0, 0.0, 5.0], [2.0, 2.0, 9.0], [-2.0, 2.0, 9.0]));
        let (b, f) = solides(&t, None).unwrap(); assert_eq!(f, 0.25); assert!(b.len() < 120, "{} boîtes", b.len()); let r = Reglages::default();
        let aller = |x: f64, n: u32| { let mut c = Corps { p: [x, 1.0, 0.0], ..Default::default() }; for i in 0..n { pas(&mut c, &Commande { seq: i, avance: 127, ..Default::default() }, &r, &b, &|_| 0.0); } c };
        let c = aller(0.0, 118); assert!(c.p[2] > 8.0 && c.p[1] > 1.4 && c.sol, "{c:?}"); let c = aller(3.0, 120); assert!(c.p[2] < 2.8 && c.p[1].abs() < 0.05, "{c:?}");
    }
}
