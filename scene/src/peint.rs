//! Des murs dont la lumière est peinte d'avance, et des modèles animés par poses : deux sortes de GLB avec nos propres données dedans.
//! Murs : `TEXCOORD_1` (où lire la lumière), `_ECART` (la couche suivante est à côté, plus loin de tant) et `_LAMPES` (quatre u16 par sommet, l'horloge de chaque couche, 0 = pas de couche).
//! Poses : `extras.poses` de la maille : toutes les places de tous les points, pose après pose ; le joueur mélange deux poses, sans squelette.
use crate::forme::{Dessin, Forme, V3};
use serde_json::{json, Value};

/// `lampes` : l'image des lumières ; `onde` : la surface d'un liquide ; `ciel` : une fenêtre sur le ciel ; `eclats` : là où l'image est à peine transparente (alpha 128 à 254), elle brille seule.
#[derive(Clone, PartialEq, Debug)] pub struct Peau { pub image: String, pub lampes: String, pub trous: bool, pub ciel: bool, pub onde: bool, pub double: bool, pub eclats: bool, pub alpha: f32 }
impl Default for Peau { fn default() -> Self { Peau { image: String::new(), lampes: String::new(), trous: false, ciel: false, onde: false, double: false, eclats: false, alpha: 1.0 } } }
/// Un polygone convexe, dans le sens qui tourne à gauche vu de devant : (place, image, lumière).
#[derive(Clone, Debug)] pub struct Face { pub coins: Vec<(V3, [f32; 2], [f32; 2])>, pub n: V3, pub peau: Peau, pub ecart: f32, pub lampes: [u16; 4] }
/// Un modèle : `poses` toutes à la suite, chacune `n` points (place, normale) ; `peaux` : une image par peau. `parts` : (triangles, peau de départ).
#[derive(Clone, Debug, Default)] pub struct Modele { pub n: usize, pub poses: Vec<(V3, V3)>, pub uv: Vec<[f32; 2]>, pub parts: Vec<(Vec<u32>, usize)>, pub peaux: Vec<Peau> }

const IMAGES: usize = 30;
#[derive(Default)] struct Glb { bin: Vec<u8>, vues: Vec<Value>, acc: Vec<Value> }
impl Glb {
    fn suite(&mut self, d: Vec<u8>, pas: usize, cible: u32, mut a: Value) -> usize { while self.bin.len() % 4 != 0 { self.bin.push(0); } let mut v = json!({"buffer": 0, "byteOffset": self.bin.len(), "byteLength": d.len()}); if pas > 0 { v["byteStride"] = json!(pas); } if cible > 0 { v["target"] = json!(cible); } self.bin.extend(d); a["bufferView"] = json!(self.vues.len()); self.vues.push(v); self.acc.push(a); self.acc.len() - 1 }
    fn f(&mut self, l: &[f32], k: usize, bornes: Option<(V3, V3)>) -> usize { let mut a = json!({"componentType": 5126, "count": l.len() / k, "type": (["", "SCALAR", "VEC2", "VEC3"][k])}); if let Some((lo, hi)) = bornes { a["min"] = json!(lo); a["max"] = json!(hi); } self.suite(l.iter().flat_map(|x| x.to_le_bytes()).collect(), k * 4, 34962, a) }
    fn normales(&mut self, l: &[V3]) -> usize { let n = l.len(); self.suite(l.iter().flat_map(|v| [(v[0] * 127.0) as i8 as u8, (v[1] * 127.0) as i8 as u8, (v[2] * 127.0) as i8 as u8, 0]).collect(), 4, 34962, json!({"componentType": 5120, "normalized": true, "count": n, "type": "VEC3"})) }
    fn indices(&mut self, l: &[u32]) -> usize { let n = l.len(); self.suite(l.iter().flat_map(|x| x.to_le_bytes()).collect(), 0, 34963, json!({"componentType": 5125, "count": n, "type": "SCALAR"})) }
    fn finir(mut self, prims: Vec<Value>, peaux: &[&Peau], extras: Option<Value>, boite: Dessin) -> Forme {
        let mut imgs: Vec<String> = vec![]; let mut rang = |n: &str| { let u = format!("scene:{n}"); imgs.iter().position(|x| *x == u).unwrap_or_else(|| { imgs.push(u); imgs.len() - 1 }) };
        let mats: Vec<Value> = peaux.iter().map(|p| { let mut m = json!({"pbrMetallicRoughness": {"metallicFactor": 0.0, "baseColorFactor": [1.0, 1.0, 1.0, p.alpha]}, "extensions": {"KHR_materials_unlit": {}}}); let mut ex = json!({}); if p.trous { m["alphaMode"] = json!("MASK"); } if p.alpha < 1.0 { m["alphaMode"] = json!("BLEND"); } if p.double || p.trous { m["doubleSided"] = json!(true); }
            if !p.image.is_empty() { m["pbrMetallicRoughness"]["baseColorTexture"] = json!({"index": rang(&p.image)}); } if !p.lampes.is_empty() { ex["lampes"] = json!(rang(&p.lampes)); } for (k, v) in [("ciel", p.ciel), ("onde", p.onde), ("eclats", p.eclats)] { if v { ex[k] = json!(true); } } m["extras"] = ex; m }).collect();
        while self.bin.len() % 4 != 0 { self.bin.push(0); } let mut maille = json!({"primitives": prims}); if let Some(e) = extras { maille["extras"] = e; }
        let mut o = json!({"asset": {"version": "2.0", "generator": "nexus-scene"}, "scene": 0, "scenes": [{"nodes": [0]}], "nodes": [{"mesh": 0}], "meshes": [maille], "materials": mats, "accessors": self.acc, "bufferViews": self.vues, "buffers": [{"byteLength": self.bin.len()}], "extensionsUsed": ["KHR_materials_unlit"]});
        if !imgs.is_empty() { o["textures"] = json!((0..imgs.len()).map(|i| json!({"source": i})).collect::<Vec<_>>()); o["images"] = json!(imgs.iter().map(|u| json!({"uri": u})).collect::<Vec<_>>()); }
        let mut j = o.to_string().into_bytes(); while j.len() % 4 != 0 { j.push(b' '); } let mut r = vec![]; r.extend(b"glTF"); r.extend(2u32.to_le_bytes()); r.extend((28 + j.len() as u32 + self.bin.len() as u32).to_le_bytes()); r.extend((j.len() as u32).to_le_bytes()); r.extend(b"JSON"); r.extend(&j); r.extend((self.bin.len() as u32).to_le_bytes()); r.extend(b"BIN\0"); r.extend(&self.bin);
        Forme { niveaux: vec![boite], brute: Some(r), ..Default::default() }
    }
}
fn boite(p: impl Iterator<Item = V3>) -> (V3, V3) { p.fold(([f32::MAX; 3], [f32::MIN; 3]), |(a, b), p| (std::array::from_fn(|i| a[i].min(p[i])), std::array::from_fn(|i| b[i].max(p[i])))) }

/// Range les faces par cubes de `cote` mètres : ce qu'on ne voit pas ne se dessine pas. 0 : une seule forme (un ascenseur, une porte), sauf s'il y a trop d'images.
pub fn murs(faces: &[Face], cote: f32) -> Vec<Forme> {
    let mut cubes: std::collections::BTreeMap<[i32; 3], Vec<&Face>> = Default::default();
    for f in faces { if f.coins.len() < 3 { continue; } let k = f.coins.len() as f32; let m = f.coins.iter().fold([0.0; 3], |a: V3, c| [a[0] + c.0[0] / k, a[1] + c.0[1] / k, a[2] + c.0[2] / k]); cubes.entry(if cote > 0.0 { m.map(|x| (x / cote).floor() as i32) } else { [0; 3] }).or_default().push(f); }
    let mut r = vec![];
    for q in cubes.values() {
        let mut peaux: Vec<&Peau> = vec![]; for f in q { if !peaux.contains(&&f.peau) { peaux.push(&f.peau); } }
        for l in peaux.chunks(IMAGES / 2) {
            let mut g = Glb::default(); let mut prims = vec![]; let mut bo = Dessin::new();
            for (im, peau) in l.iter().enumerate() {
                let (mut p, mut n, mut uv, mut lu, mut ec, mut la, mut i, mut s) = (vec![], vec![], vec![], vec![], vec![], vec![], vec![], 0u32);
                for f in q.iter().filter(|f| &f.peau == *peau) { for c in &f.coins { p.extend(c.0); n.push(f.n); uv.extend(c.1); lu.extend(c.2); ec.push(f.ecart); for h in f.lampes { la.extend(h.to_le_bytes()); } } for t in 1..f.coins.len() as u32 - 1 { i.extend([s, s + t, s + t + 1]); } s += f.coins.len() as u32; }
                let (lo, hi) = boite(p.chunks(3).map(|c| [c[0], c[1], c[2]])); bo.point(lo, [0.0, 1.0, 0.0], [0.0; 2]); bo.point(hi, [0.0, 1.0, 0.0], [0.0; 2]);
                let mut at = json!({"POSITION": g.f(&p, 3, Some((lo, hi))), "NORMAL": g.normales(&n), "TEXCOORD_0": g.f(&uv, 2, None)});
                if !peau.lampes.is_empty() { at["TEXCOORD_1"] = json!(g.f(&lu, 2, None)); at["_ECART"] = json!(g.f(&ec, 1, None)); at["_LAMPES"] = json!(g.suite(la, 8, 34962, json!({"componentType": 5123, "count": s, "type": "VEC4"}))); }
                prims.push(json!({"attributes": at, "indices": g.indices(&i), "material": im}));
            }
            r.push(g.finir(prims, l, None, bo));
        }
    }
    r
}
/// Huit octets par point et par pose : la place sur trois u16 dans la boîte du modèle, la normale pliée sur deux octets (octaèdre).
pub fn modele(m: &Modele) -> Forme {
    let (lo, hi) = boite(m.poses.iter().map(|x| x.0)); let e: V3 = std::array::from_fn(|i| (hi[i] - lo[i]).max(1e-4)); let mut g = Glb::default(); let mut b = Vec::with_capacity(m.poses.len() * 8);
    for (p, n) in &m.poses { for i in 0..3 { b.extend((((p[i] - lo[i]) / e[i] * 65535.0).round() as u16).to_le_bytes()); } let k = (n[0].abs() + n[1].abs() + n[2].abs()).max(1e-6); let (mut x, mut z) = (n[0] / k, n[2] / k); if n[1] < 0.0 { let s = |v: f32| if v < 0.0 { -1.0 } else { 1.0 }; let (a, c) = ((1.0 - z.abs()) * s(x), (1.0 - x.abs()) * s(z)); x = a; z = c; } b.extend([x, z].map(|v| ((v * 0.5 + 0.5) * 255.0).round() as u8)); }
    let po = g.suite(b, 0, 0, json!({"componentType": 5123, "count": m.poses.len(), "type": "VEC4"})); let un = &m.poses[..m.n]; let p: Vec<f32> = un.iter().flat_map(|x| x.0).collect(); let (a, z) = boite(un.iter().map(|x| x.0));
    let at = json!({"POSITION": g.f(&p, 3, Some((a, z))), "NORMAL": g.normales(&un.iter().map(|x| x.1).collect::<Vec<_>>()), "TEXCOORD_0": g.f(&m.uv.iter().flatten().copied().collect::<Vec<_>>(), 2, None)});
    let prims = m.parts.iter().map(|(i, s)| json!({"attributes": at, "indices": g.indices(i), "material": s})).collect(); let mut bo = Dessin::new(); bo.point(lo, [0.0, 1.0, 0.0], [0.0; 2]); bo.point(hi, [0.0, 1.0, 0.0], [0.0; 2]);
    g.finir(prims, &m.peaux.iter().collect::<Vec<_>>(), Some(json!({"poses": {"accesseur": po, "n": m.poses.len() / m.n.max(1), "a": lo, "b": std::array::from_fn::<f32, 3, _>(|i| lo[i] + e[i])}})), bo)
}
