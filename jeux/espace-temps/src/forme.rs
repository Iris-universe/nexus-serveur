//! Des faces à une forme de scène (GLB). Chaque sommet dit quelle horloge le montre (`_CASES`, quatrième nombre) : c'est la carte graphique qui coupe l'espace-temps à la date du voyageur.
use crate::faces::{Bits, Face};
use nexus_scene::forme::{Dessin, Forme, Matiere};
use serde_json::json;

fn lineaire(c: u8) -> u16 { let c = c as f32 / 255.0; ((if c <= 0.04045 { c / 12.92 } else { ((c + 0.055) / 1.055).powf(2.4) }) * 65535.0).round() as u16 }
fn coins(f: &Face) -> [[f32; 3]; 4] { let x = f.axe as usize; let (u, w) = match x { 0 => (1, 2), 1 => (0, 2), _ => (0, 1) }; let c = |i: usize, j: usize| { let mut p = [0.0; 3]; p[x] = f.ou; p[u] = [f.a[0], f.b[0]][i]; p[w] = [f.a[1], f.b[1]][j]; p }; let l = [c(0, 0), c(1, 0), c(1, 1), c(0, 1)]; if f.plus == (x != 1) { l } else { [l[0], l[3], l[2], l[1]] } }

/// Les dalles se chevauchent d'un cheveu (`joint`) : sinon, là où trois se touchent, des points du fond percent.
/// `horloge` : celle qui montre une face ; 0 : toujours là.
pub fn forme(l: &[Face], joint: f32, horloge: &dyn Fn(Bits) -> u16) -> Forme {
    let l: Vec<Face> = l.iter().map(|f| Face { a: f.a.map(|x| x - joint), b: f.b.map(|x| x + joint), ..*f }).collect(); let l = &l[..];
    let (mut a, mut z) = ([f32::MAX; 3], [f32::MIN; 3]); for f in l { for p in coins(f) { for i in 0..3 { a[i] = a[i].min(p[i]); z[i] = z[i].max(p[i]); } } }
    let mi: [f32; 3] = std::array::from_fn(|i| (a[i] + z[i]) / 2.0); let k = (0..3).map(|i| (z[i] - a[i]) / 2.0).fold(1e-3, f32::max);
    let n = l.len() * 4; let (mut p, mut no, mut c, mut q, mut ix) = (Vec::with_capacity(n * 8), Vec::with_capacity(n * 4), Vec::with_capacity(n * 8), Vec::with_capacity(n * 8), Vec::with_capacity(l.len() * 24)); let (mut lo, mut hi) = ([i16::MAX; 3], [i16::MIN; 3]);
    for (r, f) in l.iter().enumerate() { let h = horloge(f.quand); let co = f.c.map(lineaire); let mut v = [0i8; 4]; v[f.axe as usize] = if f.plus { 127 } else { -127 };
        for s in coins(f) { for i in 0..3 { let x = ((s[i] - mi[i]) / k * 32767.0).round().clamp(-32767.0, 32767.0) as i16; lo[i] = lo[i].min(x); hi[i] = hi[i].max(x); p.extend(x.to_le_bytes()); } p.extend([0u8; 2]); no.extend(v.map(|x| x as u8)); for x in co { c.extend(x.to_le_bytes()); } c.extend(65535u16.to_le_bytes()); q.extend([0u8; 6]); q.extend(h.to_le_bytes()); }
        let b = r as u32 * 4; for x in [b, b + 1, b + 2, b, b + 2, b + 3] { ix.extend(x.to_le_bytes()); } }
    let mut bin: Vec<u8> = vec![]; let mut vues = vec![]; for (d, pas, cible) in [(&p, 8, 34962), (&no, 4, 34962), (&c, 8, 34962), (&q, 8, 34962), (&ix, 0, 34963)] { let mut v = json!({"buffer": 0, "byteOffset": bin.len(), "byteLength": d.len(), "target": cible}); if pas > 0 { v["byteStride"] = json!(pas); } vues.push(v); bin.extend(d); }
    let o = json!({"asset": {"version": "2.0", "generator": "nexus-espace-temps"}, "scene": 0, "scenes": [{"nodes": [0]}], "nodes": [{"mesh": 0, "translation": mi, "scale": [k, k, k]}], "extensionsUsed": ["KHR_mesh_quantization"], "extensionsRequired": ["KHR_mesh_quantization"],
        "materials": [{"name": "cases", "pbrMetallicRoughness": {"metallicFactor": 0.0, "roughnessFactor": 1.0}}], "meshes": [{"primitives": [{"attributes": {"POSITION": 0, "NORMAL": 1, "COLOR_0": 2, "_CASES": 3}, "indices": 4, "material": 0}]}],
        "accessors": [{"bufferView": 0, "componentType": 5122, "normalized": true, "count": n, "type": "VEC3", "min": lo, "max": hi}, {"bufferView": 1, "componentType": 5120, "normalized": true, "count": n, "type": "VEC3"}, {"bufferView": 2, "componentType": 5123, "normalized": true, "count": n, "type": "VEC4"}, {"bufferView": 3, "componentType": 5123, "count": n, "type": "VEC4"}, {"bufferView": 4, "componentType": 5125, "count": n / 4 * 6, "type": "SCALAR"}], "bufferViews": vues, "buffers": [{"byteLength": bin.len()}]});
    let mut j = o.to_string().into_bytes(); while j.len() % 4 != 0 { j.push(b' '); } let mut b = vec![]; for x in [0x46546C67u32, 2, (28 + j.len() + bin.len()) as u32, j.len() as u32, 0x4E4F534A] { b.extend(x.to_le_bytes()); } b.extend(&j); b.extend((bin.len() as u32).to_le_bytes()); b.extend(0x004E4942u32.to_le_bytes()); b.extend(&bin);
    // sa boîte, pour ceux qui n'ont pas de 3D
    let mut d = Dessin::new(); if let Some(f) = l.first() { d.couleur = f.c; } d.boite(a, z, 0.0); Forme { matieres: vec![Matiere::new("cases", 0.0, 1.0)], niveaux: vec![d], brute: Some(b), ..Default::default() }
}
/// Rangées par carrés, pour ne dessiner que ce qu'on voit : quatre fois plus grands chaque fois qu'on est quatre fois plus loin. Un sommet dit au plus 1,4 million des siens.
pub fn carres(l: Vec<Face>, cote: f32) -> Vec<Vec<Face>> { let mut m: std::collections::BTreeMap<(u8, i32, i32), Vec<Face>> = Default::default(); for f in l { let p = coins(&f); let c = |i: usize| (p[0][i] + p[2][i]) / 2.0; let (x, z) = (c(0), c(2)); let d = x.abs().max(z.abs()); let (mut k, mut t) = (0u8, cote); while d > t * 3.0 { t *= 4.0; k += 1; } m.entry((k, (x / t).floor() as i32, (z / t).floor() as i32)).or_default().push(f); } m.into_values().collect() }

#[cfg(test)] mod essais { use super::*;
    /// Une face se voit du côté où elle regarde.
    #[test] fn a_l_endroit() { for axe in 0..3u8 { for plus in [false, true] { let p = coins(&Face { axe, plus, ou: 1.0, a: [0.0; 2], b: [1.0; 2], c: [0; 3], quand: 1 }); let d = |a: [f32; 3], b: [f32; 3]| [b[0] - a[0], b[1] - a[1], b[2] - a[2]]; let (u, v) = (d(p[0], p[1]), d(p[0], p[2])); let n = [u[1] * v[2] - u[2] * v[1], u[2] * v[0] - u[0] * v[2], u[0] * v[1] - u[1] * v[0]]; assert!(n[axe as usize] * if plus { 1.0 } else { -1.0 } > 0.5, "axe {axe} {plus}"); } } }
}
