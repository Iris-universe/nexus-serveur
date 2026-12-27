//! Un bâtiment : des faces dont chaque coin suit des horloges. Une porte qui monte, un ascenseur, une lampe qui clignote ne coûtent qu'un nombre envoyé.
//! Écrit en GLB avec un attribut à nous, `_CASES` (quatre u16 par sommet, chacun le numéro d'une horloge, 0 = rien) :
//! `monte` déplace le sommet en hauteur ; `ancre` déplace ce à quoi l'image est accrochée ; `lumiere` l'éclaire (0 à 1) ; `visible` le montre (dès 0,5).
use crate::forme::{Dessin, Forme, V3};
use serde_json::json;

#[derive(Clone, Copy, Debug)] pub struct Coin { pub p: V3, pub uv: [f32; 2], pub monte: u16, pub ancre: u16 }
/// `image` : son nom, ou "" ; `trous` : ses points transparents ne se dessinent pas ; `ciel` : une fenêtre sur le ciel ; `v_par_m` : de combien l'image avance par mètre de hauteur.
#[derive(Clone, PartialEq, Debug)] pub struct Peau { pub image: String, pub trous: bool, pub ciel: bool, pub v_par_m: f32 }
/// Un polygone convexe, dans le sens qui tourne à gauche vu de devant ; `n` : où il regarde.
#[derive(Clone, Debug)] pub struct Face { pub coins: Vec<Coin>, pub n: V3, pub peau: Peau, pub lumiere: u16, pub visible: u16, /** Assombrit un peu : deux murs d'un coin se distinguent. */ pub teinte: f32 }

const IMAGES: usize = 30;
/// Range les faces par quartiers de `cote` mètres : ce qu'on ne voit pas ne se dessine pas.
pub fn formes(faces: &[Face], cote: f32) -> Vec<Forme> {
    let mut quartiers: std::collections::BTreeMap<(i32, i32), Vec<&Face>> = Default::default();
    for f in faces { let k = f.coins.len() as f32; let (x, z) = f.coins.iter().fold((0.0, 0.0), |a, c| (a.0 + c.p[0] / k, a.1 + c.p[2] / k)); quartiers.entry(((x / cote).floor() as i32, (z / cote).floor() as i32)).or_default().push(f); }
    let mut r = vec![];
    for q in quartiers.values() {
        let mut peaux: Vec<&Peau> = vec![]; for f in q { if !peaux.contains(&&f.peau) { peaux.push(&f.peau); } }
        for l in peaux.chunks(IMAGES) { r.push(ecrire(q, l)); }
    }
    r
}
fn ecrire(q: &[&Face], peaux: &[&Peau]) -> Forme {
    let (mut bin, mut vues, mut acc, mut prims, mut mats, mut imgs): (Vec<u8>, _, _, _, _, Vec<String>) = (vec![], vec![], vec![], vec![], vec![], vec![]); let mut boite = Dessin::new();
    for (im, peau) in peaux.iter().enumerate() {
        let (mut p, mut n, mut uv, mut k, mut co, mut i): (Vec<u8>, Vec<u8>, Vec<u8>, Vec<u8>, Vec<u8>, Vec<u32>) = Default::default(); let (mut lo, mut hi, mut s) = ([f32::MAX; 3], [f32::MIN; 3], 0u32);
        for f in q.iter().filter(|f| &f.peau == *peau) {
            for c in &f.coins { for x in 0..3 { lo[x] = lo[x].min(c.p[x]); hi[x] = hi[x].max(c.p[x]); p.extend(c.p[x].to_le_bytes()); } n.extend([(f.n[0] * 127.0) as i8 as u8, (f.n[1] * 127.0) as i8 as u8, (f.n[2] * 127.0) as i8 as u8, 0]); for x in c.uv { uv.extend(x.to_le_bytes()); } for x in [c.monte, c.ancre, f.lumiere, f.visible] { k.extend(x.to_le_bytes()); } let t = (f.teinte.clamp(0.0, 1.0) * 255.0) as u8; co.extend([t, t, t, 255]); }
            for t in 1..f.coins.len() as u32 - 1 { i.extend([s, s + t, s + t + 1]); } s += f.coins.len() as u32;
        }
        boite.point(lo, [0.0, 1.0, 0.0], [0.0; 2]); boite.point(hi, [0.0, 1.0, 0.0], [0.0; 2]);
        let mut ajoute = |d: &[u8], pas: usize, cible: u32, a: serde_json::Value| { let mut v = json!({"buffer": 0, "byteOffset": bin.len(), "byteLength": d.len(), "target": cible}); if pas > 0 { v["byteStride"] = json!(pas); } bin.extend(d); while bin.len() % 4 != 0 { bin.push(0); } let mut a = a; a["bufferView"] = json!(vues.len()); vues.push(v); acc.push(a); acc.len() - 1 };
        let at = json!({"POSITION": ajoute(&p, 12, 34962, json!({"componentType": 5126, "count": s, "type": "VEC3", "min": lo, "max": hi})), "NORMAL": ajoute(&n, 4, 34962, json!({"componentType": 5120, "normalized": true, "count": s, "type": "VEC3"})),
            "TEXCOORD_0": ajoute(&uv, 8, 34962, json!({"componentType": 5126, "count": s, "type": "VEC2"})), "COLOR_0": ajoute(&co, 4, 34962, json!({"componentType": 5121, "normalized": true, "count": s, "type": "VEC4"})), "_CASES": ajoute(&k, 8, 34962, json!({"componentType": 5123, "count": s, "type": "VEC4"}))});
        let b: Vec<u8> = i.iter().flat_map(|x| x.to_le_bytes()).collect(); let ix = ajoute(&b, 0, 34963, json!({"componentType": 5125, "count": i.len(), "type": "SCALAR"})); prims.push(json!({"attributes": at, "indices": ix, "material": im}));
        let mut m = json!({"pbrMetallicRoughness": {"metallicFactor": 0.0}, "extensions": {"KHR_materials_unlit": {}}, "extras": {"v_par_m": peau.v_par_m, "ciel": peau.ciel}}); if peau.trous { m["alphaMode"] = json!("MASK"); m["doubleSided"] = json!(true); }
        if !peau.image.is_empty() { imgs.push(format!("scene:{}", peau.image)); m["pbrMetallicRoughness"]["baseColorTexture"] = json!({"index": imgs.len() - 1}); } mats.push(m);
    }
    let mut o = json!({"asset": {"version": "2.0", "generator": "nexus-scene"}, "scene": 0, "scenes": [{"nodes": [0]}], "nodes": [{"mesh": 0}], "meshes": [{"primitives": prims}], "materials": mats, "accessors": acc, "bufferViews": vues, "buffers": [{"byteLength": bin.len()}], "extensionsUsed": ["KHR_materials_unlit"]});
    if !imgs.is_empty() { o["textures"] = json!((0..imgs.len()).map(|i| json!({"source": i})).collect::<Vec<_>>()); o["images"] = json!(imgs.iter().map(|u| json!({"uri": u})).collect::<Vec<_>>()); }
    let mut j = o.to_string().into_bytes(); while j.len() % 4 != 0 { j.push(b' '); }
    let mut r = vec![]; r.extend(b"glTF"); r.extend(2u32.to_le_bytes()); r.extend((28 + j.len() as u32 + bin.len() as u32).to_le_bytes()); r.extend((j.len() as u32).to_le_bytes()); r.extend(b"JSON"); r.extend(&j); r.extend((bin.len() as u32).to_le_bytes()); r.extend(b"BIN\0"); r.extend(&bin);
    Forme { niveaux: vec![boite], brute: Some(r), ..Default::default() }
}
