//! L'usine : un petit univers en exemple. Trois lignes qui tournent vraiment (foreuse → four → presse → réserve), sans une ligne de Minecraft.
//! usine [--ecoute 127.0.0.1:26500] [--id usine] [--adresse hote:port] [--voisin ID=CLE]… [--lien PROGRAMME --cle FICHIER]
//! usine --retard ECOUTE VERS MS : un fil plus long entre les deux, pour essayer (aller-retour de MS).
//! usine --poids : ce que pèse chaque forme. usine --ecrire DOSSIER : les formes en .glb, pour les ouvrir ailleurs.
use nexus_scene::{bagage::{self, Bagage}, forme::*, pas::{Boite, Corps, Reglages}, serveur::*};
use serde_json::{json, Value};
use std::{collections::{BTreeMap, HashMap}, f32::consts::TAU};

const ORANGE: u32 = 0xE8792B; const CREME: u32 = 0xE9E2D3; const SOMBRE: u32 = 0x2B3038; const ACIER: u32 = 0x9AA5AE; const CUIVRE: u32 = 0xC7693E; const TURQUOISE: u32 = 0x2FA79B; const JAUNE: u32 = 0xF2B632;
const LIGNES: usize = 3;
/// Tapis d'une ligne : minerai, lingots, plaques. Horloges : 1 + 10 × ligne + rang.
const TAPIS: usize = 3;
fn h(ligne: usize, rang: usize) -> u16 { (1 + 10 * ligne + rang) as u16 }
fn z(ligne: usize) -> f64 { 12.0 + 11.0 * ligne as f64 }

fn images() -> BTreeMap<String, Vec<u8>> {
    let tole = image(256, |x, y| { let (u, v) = (x as f32 / 256.0, y as f32 / 256.0); let g = 0.80 + 0.10 * bruit(u * 6.0, v * 6.0, 6) + 0.05 * bruit(u * 40.0, v * 40.0, 40); let r = if bruit(u * 3.0, v * 90.0, 90) > 0.72 { 0.88 } else { 1.0 }; let k = ((g * r).clamp(0.0, 1.0) * 255.0) as u8; [k, k, (k as f32 * 0.99) as u8] });
    let caoutchouc = image(128, |x, y| { let k = if y % 32 < 5 { 74 } else { 40 } + (bruit(x as f32 / 6.0, y as f32 / 6.0, 21) * 7.0) as i32; [k as u8, k as u8, (k + 3) as u8] });
    BTreeMap::from([("tole".into(), tole), ("caoutchouc".into(), caoutchouc)])
}
fn matieres() -> Vec<Matiere> {
    vec![Matiere::new("peinture", 0.1, 0.55).image("tole"), Matiere::new("metal", 0.85, 0.38).image("tole"), Matiere::new("lumiere", 0.0, 0.6).lueur([1.0, 0.72, 0.4], 2.4), Matiere::new("braise", 0.0, 0.9).lueur([1.0, 0.28, 0.05], 3.2), Matiere::new("roche", 0.0, 0.95), Matiere::new("tapis", 0.0, 0.9).image("caoutchouc"), Matiere::new("ecran", 0.0, 0.3).lueur([0.2, 0.9, 0.8], 1.8), Matiere::new("verre", 0.1, 0.08).alpha(0.32)]
}
const PEINT: usize = 0; const METAL: usize = 1; const LUMIERE: usize = 2; const BRAISE: usize = 3; const ROCHE: usize = 4; const RUBAN: usize = 5; const ECRAN: usize = 6; const VERRE: usize = 7;
/// Côtés d'un rond, et arête adoucie, selon le niveau.
fn n(l: usize, k: usize) -> usize { (k >> l).max(6) }
fn b(l: usize, x: f32) -> f32 { if l == 0 { x } else { 0.0 } }

/// Trois cailloux serrés.
fn roche(t: [u32; 3]) -> Forme { Forme::new(matieres(), move |d, l| { for (i, (x, z, r)) in [(-0.1f32, -0.08f32, 0.19f32), (0.13, 0.02, 0.16), (-0.02, 0.15, 0.14)].iter().enumerate() { let k = d.mailles.get(ROCHE).map_or(0, |m| m.p.len()); d.en(ROCHE).teinte(t[i]).boule([*x, r * 0.8, *z], *r, if l == 0 { 12 } else { 6 }); let m = &mut d.mailles[ROCHE]; for p in &mut m.p[k..] { let e = 1.0 + 0.22 * bruit(p[0] * 9.0 + i as f32 * 5.0, p[1] * 9.0 + p[2] * 7.0, 0); p[0] = x + (p[0] - x) * e; p[1] *= e; p[2] = z + (p[2] - z) * e; } } }) }
fn formes() -> BTreeMap<String, Forme> {
    let mut f = BTreeMap::new(); let mut a = |k: &str, x: Forme| { f.insert(k.to_string(), x); };
    a("dalle", Forme::new(matieres(), |d, l| { d.en(PEINT).teinte(0x8C9298); if l == 2 { d.boite([-2.0, -0.4, -2.0], [2.0, 0.0, 2.0], 0.0); return; } for i in 0..2 { for j in 0..2 { let (x, z) = (i as f32 * 2.0 - 2.0, j as f32 * 2.0 - 2.0); d.teinte(if (i + j) % 2 == 0 { 0x8C9298 } else { 0x848A91 }).boite([x + 0.015, -0.4, z + 0.015], [x + 1.985, 0.0, z + 1.985], b(l, 0.025)); if l == 0 { for (u, v) in [(0.15, 0.15), (1.85, 0.15), (0.15, 1.85), (1.85, 1.85)] { d.en(METAL).teinte(ACIER).cylindre([x + u, -0.005, z + v], 1, 0.045, 0.012, 8); d.en(PEINT); } } } } d.teinte(SOMBRE).boite([-1.99, -0.42, -1.99], [1.99, -0.06, 1.99], 0.0); }));
    a("garde", Forme::new(matieres(), |d, l| { d.en(PEINT).teinte(JAUNE); for x in [-1.95f32, 0.0] { d.boite([x - 0.04, 0.0, -0.04], [x + 0.04, 1.05, 0.04], b(l, 0.01)); } if l < 2 { d.tuyau(&[[-2.0, 1.08, 0.0], [2.0, 1.08, 0.0]], 0.045, n(l, 12), 1).tuyau(&[[-2.0, 0.58, 0.0], [2.0, 0.58, 0.0]], 0.03, n(l, 10), 1); } else { d.boite([-2.0, 1.04, -0.04], [2.0, 1.12, 0.04], 0.0); } d.teinte(SOMBRE).boite([-2.0, 0.0, -0.03], [2.0, 0.14, 0.03], 0.0); }));
    // un tapis de 2 m, qui avance vers +X
    a("tapis", Forme::new(matieres(), |d, l| { d.en(PEINT).teinte(ORANGE); for s in [-1.0f32, 1.0] { d.boite([-1.0, 0.38, s * 0.62 - 0.05], [1.0, 0.72, s * 0.62 + 0.05], b(l, 0.02)); } d.teinte(SOMBRE); for x in [-0.75f32, 0.75] { for s in [-1.0f32, 1.0] { d.boite([x - 0.06, 0.0, s * 0.55 - 0.06], [x + 0.06, 0.45, s * 0.55 + 0.06], b(l, 0.01)); } } if l < 2 { d.en(METAL).teinte(ACIER); for i in 0..if l == 0 { 5 } else { 3 } { let x = -0.8 + i as f32 * if l == 0 { 0.4 } else { 0.8 }; d.cylindre([x, 0.52, -0.57], 2, 0.07, 1.14, n(l, 14)); } } }));
    a("ruban", Forme::new(matieres(), |d, _| { d.en(RUBAN).teinte(0xffffff).face([[-1.0, 0.62, -0.57], [1.0, 0.62, -0.57], [1.0, 0.62, 0.57], [-1.0, 0.62, 0.57]], [0.0, 1.0, 0.0]); }));
    a("minerai", roche([0xA8552F, 0xB9683A, 0x8E4527]));
    a("lingot", Forme::new(matieres(), |d, l| { d.en(METAL).teinte(0xD98A5B).boite([-0.28, 0.0, -0.13], [0.28, 0.15, 0.13], b(l, 0.045)); if l == 0 { d.teinte(0xE7A377).boite([-0.17, 0.14, -0.06], [0.17, 0.16, 0.06], 0.01); } }));
    a("plaque", Forme::new(matieres(), |d, l| { for i in 0..if l == 2 { 1 } else { 3 } { let y = i as f32 * 0.055; let e = i as f32 * 0.02 - 0.02; d.en(METAL).teinte(0xD0835A).boite([-0.33 + e, y, -0.25], [0.33 + e, y + if l == 2 { 0.16 } else { 0.045 }, 0.25], b(l, 0.012)); } }));
    // la foreuse : un corps fixe, une tête qui tourne
    a("foreuse", Forme::new(matieres(), |d, l| { let m = n(l, 32); d.en(PEINT).teinte(SOMBRE).boite([-1.7, 0.0, -1.7], [1.7, 0.35, 1.7], b(l, 0.05)); for (x, z) in [(-1.4f32, -1.4f32), (1.4, -1.4), (-1.4, 1.4), (1.4, 1.4)] { d.teinte(ORANGE).tuyau(&[[x, 0.3, z], [x, 2.6, z], [x * 0.55, 3.7, z * 0.55]], 0.13, n(l, 14), if l == 0 { 6 } else { 2 }); }
        d.teinte(CREME).tourne([0.0, 0.0, 0.0], 1, &[(0.0, 3.2), (1.15, 3.2), (1.25, 3.35), (1.25, 4.35), (1.1, 4.55), (0.5, 4.7), (0.0, 4.7)], m); d.teinte(ORANGE).tourne([0.0, 0.0, 0.0], 1, &[(1.25, 3.7), (1.31, 3.72), (1.31, 3.98), (1.25, 4.0)], m); d.en(METAL).teinte(ACIER).tourne([0.0, 0.0, 0.0], 1, &[(0.42, 2.2), (0.42, 3.25)], m);
        d.en(PEINT).teinte(CREME).boite([1.2, 0.35, -0.6], [2.2, 1.35, 0.6], b(l, 0.06)); d.teinte(SOMBRE).boite([2.18, 0.62, -0.52], [2.24, 1.22, 0.52], 0.0); d.en(LUMIERE).teinte(0xffe0b0).boule([0.0, 4.78, 0.0], 0.14, n(l, 14)); if l < 2 { d.en(PEINT).teinte(ACIER).tuyau(&[[0.9, 4.2, 0.9], [1.6, 4.2, 1.6], [1.6, 0.3, 1.6]], 0.08, n(l, 12), 4); } }));
    a("meche", Forme::new(matieres(), |d, l| { d.en(METAL).teinte(ACIER).tourne([0.0; 3], 1, &[(0.0, 0.1), (0.12, 0.35), (0.3, 1.0), (0.34, 2.3)], n(l, 20)); if l < 2 { let t = if l == 0 { 40 } else { 16 }; let mut p = vec![]; for i in 0..=t { let k = i as f32 / t as f32; let g = k * TAU * 2.5; let r = 0.16 + 0.34 * k; p.push([g.cos() * r, 0.3 + k * 1.7, g.sin() * r]); } d.teinte(0xC9CED2).tuyau(&p, 0.075, n(l, 8), 1); } for i in 0..3 { let g = i as f32 * TAU / 3.0; d.en(PEINT).teinte(JAUNE).boite([g.cos() * 0.42 - 0.1, 2.0, g.sin() * 0.42 - 0.1], [g.cos() * 0.42 + 0.1, 2.25, g.sin() * 0.42 + 0.1], b(l, 0.02)); } }));
    a("four", Forme::new(matieres(), |d, l| { let m = n(l, 36); d.en(PEINT).teinte(SOMBRE).boite([-1.7, 0.0, -1.5], [1.7, 0.3, 1.5], b(l, 0.05)); d.teinte(CREME).tourne([0.0, 0.0, 0.0], 1, &[(1.32, 0.3), (1.4, 0.5), (1.4, 2.2), (1.15, 2.9), (0.62, 3.3), (0.5, 3.5), (0.5, 5.6), (0.58, 5.65), (0.58, 5.85), (0.42, 5.85), (0.42, 5.4), (0.0, 5.4)], m); for y in [0.72f32, 2.0] { d.teinte(ORANGE).tourne([0.0; 3], 1, &[(1.39, y), (1.47, y + 0.03), (1.47, y + 0.17), (1.39, y + 0.2)], m); }
        for s in [-1.0f32, 1.0] { d.teinte(SOMBRE).boite([s * 1.25, 0.3, -0.78], [s * 1.75, 1.5, 0.78], b(l, 0.06)); d.en(BRAISE).teinte(0xff7a30).boite([s * 1.7, 0.66, -0.56], [s * 1.76, 1.34, 0.56], 0.0); d.en(PEINT); } for i in 0..if l == 2 { 0 } else { 5 } { let g = -0.7 + i as f32 * 0.35; let (s, c) = (g.sin(), g.cos()); d.en(BRAISE).teinte(0xff9040).boite([s * 1.4 - 0.07, 1.15, -c * 1.4 - 0.03], [s * 1.4 + 0.07, 1.75, -c * 1.4 + 0.03], 0.0); } if l < 2 { d.en(METAL).teinte(CUIVRE).tuyau(&[[0.9, 2.5, 0.7], [1.5, 2.9, 1.1], [1.5, 0.2, 1.1]], 0.1, n(l, 12), 5).tuyau(&[[-0.9, 2.5, 0.7], [-1.5, 2.9, 1.1], [-1.5, 0.2, 1.1]], 0.1, n(l, 12), 5); } }));
    a("presse", Forme::new(matieres(), |d, l| { d.en(PEINT).teinte(SOMBRE).boite([-1.5, 0.0, -1.3], [1.5, 0.55, 1.3], b(l, 0.05)); for z in [-1.05f32, 1.05] { d.teinte(TURQUOISE).boite([-0.7, 0.5, z - 0.2], [0.7, 3.4, z + 0.2], b(l, 0.07)); } d.teinte(CREME).boite([-1.0, 3.0, -1.35], [1.0, 4.0, 1.35], b(l, 0.12)); d.en(METAL).teinte(ACIER).boite([-0.6, 0.5, -0.7], [0.6, 0.62, 0.7], b(l, 0.02)); d.en(ECRAN).teinte(0x80fff0).boite([-0.4, 3.3, -1.37], [0.4, 3.7, -1.35], 0.0); d.en(PEINT).teinte(SOMBRE); for s in [-1.0f32, 1.0] { d.boite([s * 1.3, 0.4, -0.6], [s * 1.6, 0.95, 0.6], b(l, 0.03)); } }));
    a("tete", Forme::new(matieres(), |d, l| { d.en(METAL).teinte(ACIER).cylindre([0.0, 0.5, 0.0], 1, 0.26, 1.8, n(l, 24)); d.en(PEINT).teinte(JAUNE).boite([-0.62, 0.12, -0.72], [0.62, 0.55, 0.72], b(l, 0.05)); d.en(METAL).teinte(SOMBRE).boite([-0.52, 0.0, -0.6], [0.52, 0.13, 0.6], b(l, 0.02)); }));
    a("reserve", Forme::new(matieres(), |d, l| { d.en(PEINT).teinte(SOMBRE).boite([-1.7, 0.0, -1.5], [1.7, 0.25, 1.5], b(l, 0.04)); d.teinte(TURQUOISE).boite([-1.6, 0.25, -1.4], [1.6, 3.0, 1.4], b(l, 0.08)); d.teinte(CREME).boite([-1.64, 2.5, -1.44], [1.64, 2.75, 1.44], b(l, 0.02)); if l < 2 { for i in 0..7 { let x = -1.35 + i as f32 * 0.45; for s in [-1.0f32, 1.0] { d.teinte(0x278E84).boite([x - 0.06, 0.4, s * 1.4 - 0.04], [x + 0.06, 2.4, s * 1.4 + 0.04], b(l, 0.02)); } } } d.teinte(SOMBRE).boite([-1.95, 0.4, -0.7], [-1.5, 1.4, 0.7], b(l, 0.05)); d.en(ECRAN).teinte(0x80fff0).boite([-0.6, 1.5, -1.47], [0.6, 2.1, -1.44], 0.0); }));
    a("cuve", Forme::new(matieres(), |d, l| { let m = n(l, 40); d.en(PEINT).teinte(CREME).tourne([0.0; 3], 1, &[(0.0, 0.5), (1.4, 0.5), (2.0, 1.1), (2.0, 6.2), (1.7, 7.0), (0.9, 7.5), (0.0, 7.65)], m); for y in [1.5f32, 3.8, 6.0] { d.teinte(ORANGE).tourne([0.0; 3], 1, &[(1.99, y), (2.06, y + 0.03), (2.06, y + 0.19), (1.99, y + 0.22)], m); } for i in 0..4 { let g = TAU * (i as f32 + 0.5) / 4.0; d.teinte(SOMBRE).boite([g.cos() * 1.5 - 0.15, 0.0, g.sin() * 1.5 - 0.15], [g.cos() * 1.5 + 0.15, 1.2, g.sin() * 1.5 + 0.15], b(l, 0.03)); } if l == 0 { for i in 0..16 { let y = 0.6 + i as f32 * 0.4; d.en(METAL).teinte(ACIER).boite([-0.25, y, -2.2], [0.25, y + 0.05, -2.14], 0.0); } for x in [-0.27f32, 0.27] { d.boite([x - 0.03, 0.2, -2.21], [x + 0.03, 7.0, -2.14], 0.0); } } }));
    a("cheminee", Forme::new(matieres(), |d, l| { let m = n(l, 32); d.en(PEINT).teinte(SOMBRE).tourne([0.0; 3], 1, &[(1.9, 0.0), (1.9, 0.8), (1.3, 1.6)], m).teinte(CREME).tourne([0.0; 3], 1, &[(1.3, 1.6), (0.95, 14.0)], m).teinte(ORANGE).tourne([0.0; 3], 1, &[(0.95, 14.0), (0.9, 16.4)], m).teinte(CREME).tourne([0.0; 3], 1, &[(0.9, 16.4), (0.88, 18.0), (1.0, 18.1), (1.0, 18.5), (0.7, 18.5), (0.7, 17.0), (0.0, 17.0)], m); d.en(LUMIERE).teinte(0xff5040).boule([1.05, 18.3, 0.0], 0.13, n(l, 12)); }));
    a("lampe", Forme::new(matieres(), |d, l| { d.en(PEINT).teinte(SOMBRE).cylindre([0.0; 3], 1, 0.22, 0.2, n(l, 16)).tuyau(&[[0.0, 0.1, 0.0], [0.0, 4.4, 0.0], [0.0, 4.4, 1.1]], 0.07, n(l, 12), if l == 0 { 8 } else { 3 }); d.teinte(ORANGE).tourne([0.0, 0.0, 1.1], 1, &[(0.4, 4.15), (0.36, 4.3), (0.12, 4.46), (0.0, 4.48)], n(l, 20)); d.en(LUMIERE).teinte(0xffe2b8).tourne([0.0, 0.0, 1.1], 1, &[(0.0, 4.16), (0.34, 4.18)], n(l, 20)); let m = d.mailles.last_mut().unwrap(); let _ = m; }));
    a("marche", Forme::new(matieres(), |d, l| { d.en(METAL).teinte(ACIER).boite([-1.0, -0.06, -0.2], [1.0, 0.0, 0.2], b(l, 0.015)); d.en(PEINT).teinte(JAUNE).boite([-1.0, -0.05, -0.215], [1.0, -0.005, -0.18], 0.0); }));
    a("passerelle", Forme::new(matieres(), |d, l| { d.en(PEINT).teinte(SOMBRE); for z in [-1.0f32, 0.94] { d.boite([-2.0, -0.3, z], [2.0, 0.0, z + 0.06], b(l, 0.01)); } d.en(METAL).teinte(ACIER); if l == 0 { for i in 0..20 { let x = -1.95 + i as f32 * 0.2; d.boite([x, -0.06, -0.95], [x + 0.13, 0.0, 0.95], 0.0); } } else { d.boite([-2.0, -0.06, -0.95], [2.0, 0.0, 0.95], 0.0); } }));
    a("pilier", Forme::new(matieres(), |d, l| { d.en(PEINT).teinte(SOMBRE).boite([-0.3, 0.0, -0.3], [0.3, 0.12, 0.3], b(l, 0.02)).teinte(ORANGE).boite([-0.12, 0.1, -0.12], [0.12, 3.75, 0.12], b(l, 0.03)); }));
    a("tuyau", Forme::new(matieres(), |d, l| { d.en(METAL).teinte(CUIVRE).tuyau(&[[-2.0, 0.0, 0.0], [2.0, 0.0, 0.0]], 0.16, n(l, 18), 1); if l < 2 { d.teinte(ACIER); for x in [-1.9f32, 1.78] { d.cylindre([x, 0.0, 0.0], 0, 0.23, 0.12, n(l, 18)); } } }));
    a("verriere", Forme::new(matieres(), |d, l| { d.en(PEINT).teinte(SOMBRE); for x in [-2.0f32, 1.92] { d.boite([x, 0.0, -0.04], [x + 0.08, 3.0, 0.04], b(l, 0.01)); } d.boite([-2.0, 2.92, -0.04], [2.0, 3.0, 0.04], 0.0); d.en(VERRE).teinte(0x9fd8e0).boite([-1.92, 0.0, -0.015], [1.92, 2.92, 0.015], 0.0); }));
    a("terre", Forme::new(matieres(), |d, l| { let c = |x: f32, z: f32| { let r = (x * x + z * z).sqrt(); let mut h = -4.5 + bruit(x / 46.0, z / 46.0, 0) * 3.2 + bruit(x / 15.0, z / 15.0, 0) * 0.7; let loin = ((r - 90.0) / 160.0).clamp(0.0, 1.0); let m = bruit(x / 95.0 + 7.3, z / 95.0 - 2.1, 0); let t = ((m - 0.12) * 9.0).clamp(0.0, 1.0); h += loin * (t * t * (3.0 - 2.0 * t)) * (38.0 + 14.0 * bruit(x / 60.0, z / 60.0, 0)); let strate = (h * 0.42 + bruit(x / 30.0, z / 30.0, 0)).rem_euclid(3.0); let k = if h > 3.0 { if strate < 1.0 { 0xB5583A } else if strate < 2.0 { 0xC9704A } else { 0xA84E38 } } else if bruit(x / 9.0, z / 9.0, 0) > 0.35 { 0xD9A06A } else { 0xCF915B }; (h, k) }; d.en(ROCHE).relief(620.0, [150, 90, 44][l], &c); }));
    a("rocher", Forme::new(matieres(), |d, l| { d.en(ROCHE).teinte(0x9C4A2D).boule([0.0, 0.3, 0.0], 1.6, [22, 12, 7][l]); for p in &mut d.mailles[ROCHE].p { let e = 1.0 + 0.3 * bruit(p[0] * 1.7, p[1] * 1.7 + p[2] * 1.3, 0); *p = [p[0] * e * 1.25, (p[1] * e * 0.62).max(-0.3), p[2] * e]; } }));
    a("bras", bras()); a("voyageur", voyageur()); a("robot", robot()); f
}
/// Un bras articulé : quatre os, une boucle de travail.
fn bras() -> Forme {
    let mut f = Forme::new(matieres(), |d, l| { let m = n(l, 24); d.en(PEINT).teinte(SOMBRE).cylindre([0.0; 3], 1, 0.6, 0.35, m); d.os = 1; d.teinte(ORANGE).cylindre([0.0, 0.35, 0.0], 1, 0.45, 0.6, m); d.cylindre([0.0, 1.0, -0.3], 2, 0.3, 0.6, m); d.os = 2; d.boite([-0.16, 1.0, -0.17], [0.16, 2.7, 0.17], b(l, 0.05)); d.teinte(SOMBRE).cylindre([0.0, 2.7, -0.27], 2, 0.25, 0.54, m); d.os = 3; d.teinte(ORANGE).boite([0.0, 2.58, -0.13], [1.5, 2.82, 0.13], b(l, 0.05)); d.os = 4; d.en(METAL).teinte(ACIER).cylindre([1.5, 2.35, 0.0], 1, 0.12, 0.4, m); d.boite([1.28, 2.2, -0.22], [1.72, 2.36, 0.22], b(l, 0.02)); for s in [-1.0f32, 1.0] { d.boite([1.36, 1.9, s * 0.18 - 0.03], [1.64, 2.24, s * 0.18 + 0.03], 0.0); } });
    f.os = vec![Os { nom: "pied", parent: None, p: [0.0; 3] }, Os { nom: "tour", parent: Some(0), p: [0.0, 0.35, 0.0] }, Os { nom: "bras", parent: Some(1), p: [0.0, 0.65, 0.0] }, Os { nom: "avant", parent: Some(2), p: [0.0, 1.7, 0.0] }, Os { nom: "pince", parent: Some(3), p: [1.5, 0.0, 0.0] }];
    let t = vec![0.0, 0.8, 1.2, 1.6, 2.6, 3.2, 3.6, 5.0]; let p = |os, v: [f32; 8], k: usize| Piste { os, place: false, t: t.clone(), v: v.iter().map(|x| { let mut r = [0.0; 3]; r[k] = *x; r }).collect() };
    f.animations = vec![Animation { nom: "travail", pistes: vec![p(1, [0.0, 0.0, 0.0, 0.0, 2.6, 2.6, 2.6, 0.0], 1), p(2, [0.0, -0.45, -0.45, -0.1, -0.1, -0.5, -0.1, 0.0], 2), p(3, [0.0, -0.35, -0.35, 0.25, 0.25, -0.3, 0.25, 0.0], 2), p(4, [0.0, 0.8, 0.8, -0.15, -0.15, 0.8, -0.15, 0.0], 2)] }]; f
}
/// Le voyageur vu par les autres : une combinaison, une visière. Il marche.
fn voyageur() -> Forme {
    let mut f = Forme::new(matieres(), |d, l| { let m = n(l, 20); d.en(PEINT); d.os = 1; d.teinte(CREME).tourne([0.0, 0.0, 0.0], 1, &[(0.0, 0.84), (0.17, 0.86), (0.2, 1.0), (0.24, 1.3), (0.19, 1.45), (0.0, 1.48)], m); d.teinte(ORANGE).boite([-0.17, 1.0, -0.33], [0.17, 1.42, -0.16], b(l, 0.05)); d.os = 2; d.teinte(CREME).boule([0.0, 1.63, 0.0], 0.185, m); d.en(ECRAN).teinte(0x40b8b0).boite([-0.12, 1.57, 0.1], [0.12, 1.7, 0.178], b(l, 0.03)); d.en(PEINT);
        for (k, s) in [(3u8, -1.0f32), (4, 1.0)] { d.os = k; d.teinte(CREME).tuyau(&[[s * 0.27, 1.38, 0.0], [s * 0.3, 1.1, 0.0], [s * 0.3, 0.82, 0.05]], 0.06, n(l, 12), 3); d.teinte(ORANGE).boule([s * 0.3, 0.78, 0.05], 0.075, n(l, 12)); } for (k, s) in [(5u8, -1.0f32), (6, 1.0)] { d.os = k; d.teinte(CREME).tuyau(&[[s * 0.11, 0.88, 0.0], [s * 0.115, 0.45, 0.0], [s * 0.115, 0.1, 0.0]], 0.085, n(l, 12), 2); d.teinte(SOMBRE).boite([s * 0.115 - 0.08, 0.0, -0.1], [s * 0.115 + 0.08, 0.13, 0.19], b(l, 0.03)); } });
    f.os = vec![Os { nom: "racine", parent: None, p: [0.0; 3] }, Os { nom: "torse", parent: Some(0), p: [0.0, 0.9, 0.0] }, Os { nom: "tete", parent: Some(1), p: [0.0, 0.57, 0.0] }, Os { nom: "main_d", parent: Some(1), p: [-0.27, 0.47, 0.0] }, Os { nom: "main_g", parent: Some(1), p: [0.27, 0.47, 0.0] }, Os { nom: "pied_d", parent: Some(0), p: [-0.11, 0.88, 0.0] }, Os { nom: "pied_g", parent: Some(0), p: [0.11, 0.88, 0.0] }];
    let onde = |os, a: f32, t: f32| Piste { os, place: false, t: (0..=8).map(|i| i as f32 / 8.0 * t).collect(), v: (0..=8).map(|i| [a * (i as f32 / 8.0 * TAU).sin(), 0.0, 0.0]).collect() }; let fixe = |os, x: f32| Piste { os, place: false, t: vec![0.0, 1.0], v: vec![[x, 0.0, 0.0]; 2] };
    f.animations = vec![Animation { nom: "repos", pistes: vec![onde(1, 0.02, 3.0), onde(3, 0.05, 3.0), onde(4, -0.05, 3.0)] }, Animation { nom: "marche", pistes: vec![onde(3, 0.7, 0.8), onde(4, -0.7, 0.8), onde(5, -0.75, 0.8), onde(6, 0.75, 0.8)] }, Animation { nom: "saut", pistes: vec![fixe(3, -0.6), fixe(4, -0.6), fixe(5, -0.5), fixe(6, 0.35)] }]; f
}
/// Le corps de Tic dans l'usine : un petit robot trapu, peint comme les machines. Son cadran est sa figure.
fn robot() -> Forme {
    let mut f = Forme::new(matieres(), |d, l| { let m = n(l, 20); d.os = 1; d.en(PEINT).teinte(CREME).boite([-0.24, 0.2, -0.2], [0.24, 0.66, 0.2], b(l, 0.05)); d.teinte(ORANGE).boite([-0.25, 0.27, -0.21], [0.25, 0.33, 0.21], b(l, 0.01)); d.teinte(SOMBRE).boite([-0.17, 0.38, -0.27], [0.17, 0.6, -0.19], b(l, 0.02)); for s in [-1.0f32, 1.0] { d.en(METAL).teinte(ACIER).cylindre([s * 0.27 - 0.03, 0.46, 0.0], 0, 0.06, 0.06, m); d.en(PEINT).teinte(ORANGE).tuyau(&[[s * 0.3, 0.46, 0.0], [s * 0.33, 0.34, 0.04], [s * 0.31, 0.26, 0.13]], 0.032, n(l, 10), 2); }
        d.en(PEINT).teinte(SOMBRE).cylindre([0.0, 0.66, 0.0], 1, 0.07, 0.04, m); if l < 2 { d.en(METAL).teinte(ACIER).tuyau(&[[0.0, 0.68, 0.0], [0.0, 0.86, 0.0]], 0.012, 6, 1); } d.en(LUMIERE).teinte(0xffb060).boule([0.0, 0.88, 0.0], 0.03, n(l, 12)); d.en(PEINT); nexus_scene::tic::cadran(d, [0.0, 0.47, 0.2], 0.15);
        for (k, s) in [(2u8, -1.0f32), (3, 1.0)] { d.os = k; d.en(PEINT).teinte(SOMBRE).boite([s * 0.13 - 0.08, 0.0, -0.12], [s * 0.13 + 0.08, 0.1, 0.16], b(l, 0.03)); d.en(METAL).teinte(ACIER).cylindre([s * 0.13, 0.08, 0.0], 1, 0.035, 0.14, n(l, 10)); } d.os = 0; });
    (f.os, f.animations) = nexus_scene::tic::gestes([0.0, 0.22, 0.0], [[-0.13, 0.2, 0.0], [0.13, 0.2, 0.0]]); f
}
/// Un son qui boucle : fabriqué, 16 bits, 22 050 Hz.
fn son(s: f32, f: impl Fn(f32) -> f32) -> Vec<u8> { let n = (22050.0 * s) as u32; let mut o = vec![]; o.extend(b"RIFF"); o.extend((36 + n * 2).to_le_bytes()); o.extend(b"WAVEfmt "); o.extend(16u32.to_le_bytes()); o.extend(1u16.to_le_bytes()); o.extend(1u16.to_le_bytes()); o.extend(22050u32.to_le_bytes()); o.extend(44100u32.to_le_bytes()); o.extend(2u16.to_le_bytes()); o.extend(16u16.to_le_bytes()); o.extend(b"data"); o.extend((n * 2).to_le_bytes()); for i in 0..n { o.extend(((f(i as f32 / 22050.0).clamp(-1.0, 1.0) * 32000.0) as i16).to_le_bytes()); } o }

struct Item { id: u32, quoi: u8, ligne: usize, rang: usize, depart: f64 }
#[derive(Clone, Copy)] struct Horloge { odo: f64, t0: f64, v: f64 }
impl Horloge { fn a(&self, t: f64) -> f64 { self.odo + self.v * (t - self.t0) } }
#[derive(Clone, Default)] struct Ligne { marche: bool, foreuse: f64, four: (u32, f64), presse: (u32, f64), reserve: u32 }
struct Usine { lignes: Vec<Ligne>, horloges: BTreeMap<u16, Horloge>, items: Vec<Item>, suivant: u32, dit: BTreeMap<u16, Horloge>, apports: BTreeMap<u16, Apport>, a_qui: HashMap<u32, u16>, pose: f64 }
const VITESSE: f64 = 1.6; const FORMES: [&str; 12] = ["minerai", "lingot", "plaque", "apport_fer", "apport_cuivre", "apport_or", "apport_charbon", "apport_diamant", "apport_emeraude", "apport_redstone", "apport_lapis", "apport"];
/// Le tapis des voyageurs : les minerais dont leur univers a parlé y passent, en copie. Un mot du bagage → une couleur ; un minerai inconnu est gris.
const APPORT: usize = LIGNES; const BOUT: (f64, f64) = (3.0, 13.0); const ZA: f64 = 5.0;
const TEINTES: [(&str, u32); 9] = [("fer", 0xD8AF93), ("cuivre", 0xE0734D), ("or", 0xFCDB4A), ("charbon", 0x232327), ("diamant", 0x5DECF5), ("emeraude", 0x17DD62), ("redstone", 0xFF2A1A), ("lapis", 0x2F5FD0), ("", 0xA8A8B0)];
/// Ce qu'un voyageur a apporté : de chez qui, quoi, ce qui attend son tour, ce qui est arrivé au bout.
struct Apport { de: String, noms: Vec<String>, file: Vec<u8>, livres: u32 }
/// D'où à où va chaque tapis (x), le long d'une ligne.
const BOUTS: [(f64, f64); TAPIS] = [(-15.6, -5.6), (-2.4, 5.6), (8.4, 16.4)];

impl Usine {
    fn new() -> Self { let mut u = Usine { lignes: vec![Ligne { marche: true, ..Default::default() }; LIGNES], horloges: BTreeMap::new(), items: vec![], suivant: 1, dit: BTreeMap::new(), apports: BTreeMap::new(), a_qui: HashMap::new(), pose: 0.0 }; u.horloges.insert(h(APPORT, 0), Horloge { odo: 0.0, t0: 0.0, v: 0.0 }); for l in 0..LIGNES { for r in 0..7 { u.horloges.insert(h(l, r), Horloge { odo: 0.0, t0: 0.0, v: 0.0 }); } }
        // elle tourne déjà depuis un moment quand on la découvre
        let mut e = Envoi::default(); for i in 0..60 * 45 { u.avancer(i as f64 / 60.0 - 45.0, &mut e); } u }
    fn regler(&mut self, k: u16, v: f64, t: f64) { let x = self.horloges.get_mut(&k).unwrap(); if x.v != v { *x = Horloge { odo: x.a(t), t0: t, v }; } }
    fn poser(&mut self, quoi: u8, ligne: usize, rang: usize, t: f64, e: &mut Vec<Value>) { let o = self.horloges[&h(ligne, rang)].a(t); e.push(json!([self.suivant, quoi, h(ligne, rang), (o * 1000.0).round() / 1000.0])); self.items.push(Item { id: self.suivant, quoi, ligne, rang, depart: o }); self.suivant = self.suivant.wrapping_add(1); }
    fn avancer(&mut self, t: f64, e: &mut Envoi) {
        let (mut neufs, mut finis) = (vec![], vec![]);
        for l in 0..LIGNES {
            let mut x = self.lignes[l].clone();
            // ce qui arrive au bout d'un tapis entre dans la machine, s'il y a la place ; sinon le tapis attend
            for r in 0..TAPIS { let k = h(l, r); let o = self.horloges[&k].a(t); let bout = BOUTS[r].1 - BOUTS[r].0; let place = match r { 0 => x.four.0 < 4, 1 => x.presse.0 < 4, _ => true }; let premier = self.items.iter().position(|i| i.ligne == l && i.rang == r && o - i.depart >= bout);
                if let (Some(i), true) = (premier, place) { finis.push(self.items.remove(i).id); match r { 0 => x.four.0 += 1, 1 => x.presse.0 += 1, _ => x.reserve += 1 } } self.regler(k, if premier.is_some() && !place || !x.marche { 0.0 } else { VITESSE }, t); }
            let libre = |u: &Self, r: usize| { let o = u.horloges[&h(l, r)].a(t); u.horloges[&h(l, r)].v > 0.0 && u.items.iter().filter(|i| i.ligne == l && i.rang == r).all(|i| o - i.depart > 0.9) };
            let fore = x.marche && self.horloges[&h(l, 0)].v > 0.0; if fore && t > x.foreuse && libre(self, 0) { self.poser(0, l, 0, t, &mut neufs); x.foreuse = t + 1.5 + 0.35 * l as f64; } self.regler(h(l, 3), if fore { 1.0 } else { 0.0 }, t);
            let four = x.marche && x.four.0 > 0; self.regler(h(l, 4), if four { 1.0 } else { 0.0 }, t); if !four { x.four.1 = t + 1.4; } else if t > x.four.1 && libre(self, 1) { x.four.0 -= 1; x.four.1 = t + 1.4; self.poser(1, l, 1, t, &mut neufs); }
            let presse = x.marche && x.presse.0 > 0; if !presse { x.presse.1 = t + 1.25; } self.regler(h(l, 5), if presse { 0.8 } else { 0.0 }, t); if presse && t > x.presse.1 && libre(self, 2) { x.presse.0 -= 1; x.presse.1 = t + 1.25; self.poser(2, l, 2, t, &mut neufs); }
            self.regler(h(l, 6), if x.marche { 1.0 } else { 0.0 }, t); self.lignes[l] = x;
        }
        self.apporter(t, &mut neufs, &mut finis); let hs = self.changes(); if !neufs.is_empty() || !finis.is_empty() || !hs.is_empty() { let mut m = json!({"t": "e"}); if !hs.is_empty() { m["h"] = json!(hs); } if !neufs.is_empty() { m["n"] = json!(neufs); } if !finis.is_empty() { m["x"] = json!(finis); } e.tous.push(m); }
    }
    /// Le tapis des voyageurs ne tourne que s'il porte quelque chose.
    fn apporter(&mut self, t: f64, neufs: &mut Vec<Value>, finis: &mut Vec<u32>) {
        let k = h(APPORT, 0); let o = self.horloges[&k].a(t); while let Some(i) = self.items.iter().position(|i| i.ligne == APPORT && o - i.depart >= BOUT.1 - BOUT.0) { let x = self.items.remove(i).id; finis.push(x); if let Some(a) = self.a_qui.remove(&x).and_then(|q| self.apports.get_mut(&q)) { a.livres += 1; } }
        let file = self.apports.iter().find(|(_, a)| !a.file.is_empty()).map(|(q, _)| *q); let reste = self.items.iter().any(|i| i.ligne == APPORT); self.regler(k, if file.is_some() || reste { VITESSE } else { 0.0 }, t);
        if let (Some(q), true) = (file, t > self.pose) { self.pose = t + 0.6; let quoi = self.apports.get_mut(&q).unwrap().file.remove(0); self.a_qui.insert(self.suivant, q); self.poser(quoi, APPORT, 0, t, neufs); }
    }
    fn menu_apport(&self, qui: u16) -> Value {
        let mut l = vec![]; match self.apports.get(&qui) { None => l.push(json!({"texte": "Ton univers ne m'a rien dit de toi"})), Some(a) => { l.push(json!({"texte": format!("« {} » dit que tu as :", a.de)})); l.extend(a.noms.iter().take(10).map(|n| json!({"texte": n}))); if a.noms.is_empty() { l.push(json!({"texte": "rien que je connaisse"})); } l.push(json!({"texte": format!("Passés au bout du tapis : {}", a.livres)})); if cadeau(a) > 0 { l.push(json!({"texte": format!("Pour toi, en sortant : {} plaques", cadeau(a))})); } } } json!({"t": "menu", "id": "apport", "titre": "Ce que tu apportes", "lignes": l})
    }
    /// Une horloge ne se dit que quand son allure change : entre deux, chacun la calcule.
    fn changes(&mut self) -> Vec<Value> { let mut r = vec![]; for (k, x) in &self.horloges { if self.dit.get(k).is_none_or(|y| y.v != x.v) { r.push(heure(*k, x)); } } self.dit = self.horloges.clone(); r }
    fn menu(&self, l: usize) -> Value { let x = &self.lignes[l]; json!({"t": "menu", "id": format!("ligne{l}"), "titre": format!("Ligne {}", l + 1), "lignes": [{"texte": if x.marche { "En marche" } else { "Arrêtée" }}, {"texte": format!("Minerai au four : {}", x.four.0)}, {"texte": format!("Lingots à la presse : {}", x.presse.0)}, {"texte": format!("Plaques en réserve : {}", x.reserve)}, {"bouton": "marche", "nom": if x.marche { "Arrêter la ligne" } else { "Relancer la ligne" }}]}) }
}
/// Une plaque pour deux minerais arrivés au bout, huit au plus.
fn cadeau(a: &Apport) -> u32 { a.livres.div_ceil(2).min(8) }
fn heure(k: u16, x: &Horloge) -> Value { json!([k, (x.odo * 10000.0).round() / 10000.0, (x.t0 * 10000.0).round() / 10000.0, x.v]) }

impl Univers for Usine {
    fn vitesse(&self, k: u16) -> f64 { self.horloges.get(&k).map_or(0.0, |x| x.v) }
    fn tour(&mut self, t: f64, e: &mut Envoi) { self.avancer(t, e); }
    fn etat(&self, _: f64) -> Vec<Value> { vec![json!({"t": "e", "tout": true, "h": self.horloges.iter().map(|(k, x)| heure(*k, x)).collect::<Vec<_>>(), "n": self.items.iter().map(|i| json!([i.id, i.quoi, h(i.ligne, i.rang), (i.depart * 1000.0).round() / 1000.0])).collect::<Vec<_>>()})] }
    fn geste(&mut self, qui: u16, c: &Corps, _: f64, g: &Value, e: &mut Envoi) {
        if g["cible"] == "apport" && (c.p[0] - 1.8).hypot(c.p[2] - 4.2) < 4.5 { e.un.push((qui, self.menu_apport(qui))); return; }
        let quoi = g["cible"].as_str().or(g["menu"].as_str()).unwrap_or(""); let Some(l) = quoi.strip_prefix("ligne").and_then(|x| x.parse::<usize>().ok()).filter(|l| *l < LIGNES) else { return };
        if (c.p[0] + 18.3).hypot(c.p[2] - z(l) + 3.2) > 4.5 { return; } if g["bouton"] == "marche" { self.lignes[l].marche ^= true; } e.un.push((qui, self.menu(l)));
    }
    /// Lire sans connaître le jeu d'où il vient : les mots disent « minerai », et de quoi. Quatre par sorte, seize en tout.
    fn bagage(&mut self, qui: u16, b: &Bagage, _: f64, _: &mut Envoi) {
        let o = b.objets("nexus:objets"); let mut file: Vec<u8> = vec![]; for x in o.iter().filter(|x| x.mots.iter().any(|m| m == "minerai")) { let k = TEINTES.iter().position(|(m, _)| x.mots.iter().any(|y| y == m)).unwrap_or(TEINTES.len() - 1); for _ in 0..x.nombre.min(4) { if file.len() < 16 { file.push(3 + k as u8); } } }
        println!("bagage de « {} » ({}) : {} choses, {} minerais sur le tapis", b.nom, b.voisin, o.len(), file.len()); self.apports.insert(qui, Apport { de: b.nom.clone(), noms: o.iter().map(|x| format!("{} × {}", x.nom, x.nombre)).collect(), file, livres: 0 });
    }
    fn sortie(&mut self, qui: u16, _: f64, _: &mut Envoi) -> Value {
        let Some(a) = self.apports.remove(&qui) else { return Value::Null }; let n = cadeau(&a); if n == 0 { return Value::Null; } println!("cadeau : {n} plaques pour un voyageur de « {} »", a.de);
        let png = image(16, |x, y| if (2..14).contains(&x) && (4..12).contains(&y) { if y < 6 { [0xE7, 0xA3, 0x77] } else { [0xD0, 0x83, 0x5A] } } else { [0x2B, 0x30, 0x38] }); json!({"nexus:cadeau": [{"id": "usine:plaque", "nom": "Plaque pressée", "nombre": n, "mots": ["metal", "plaque"], "couleur": "#d0835a", "image": bagage::image(&png)}]})
    }
    fn scene(&self) -> Scene {
        let mut i: Vec<Value> = vec![]; let mut bo: Vec<Boite> = vec![]; let mut bloc = |a: [f64; 3], b: [f64; 3]| bo.push(Boite { a, b, h: 0, dir: [0.0; 3] });
        let mut p = |f: &str, x: f64, y: f64, z: f64, yaw: f64| i.push(json!({"f": f, "p": dire([x, y, z]), "yaw": yaw}));
        // le sol : 60 × 60, bordé d'un garde-corps
        bloc([-28.0, -1.0, -24.0], [28.0, 0.0, 48.0]); for a in 0..14 { for b in 0..18 { p("dalle", -26.0 + 4.0 * a as f64, 0.0, -22.0 + 4.0 * b as f64, 0.0); } }
        for a in 0..14 { let x = -26.0 + 4.0 * a as f64; p("garde", x, 0.0, -23.9, 0.0); p("garde", x, 0.0, 47.9, 0.0); } for b in 0..18 { let z = -22.0 + 4.0 * b as f64; p("garde", -27.9, 0.0, z, 90.0); p("garde", 27.9, 0.0, z, 90.0); }
        for (a, b) in [([-28.0, 0.0, -24.0], [28.0, 3.0, -23.8]), ([-28.0, 0.0, 47.8], [28.0, 3.0, 48.0]), ([-28.0, 0.0, -24.0], [-27.8, 3.0, 48.0]), ([27.8, 0.0, -24.0], [28.0, 3.0, 48.0])] { bloc(a, b); }
        let (mut chemins, mut part, mut src, mut cib, mut lum) = (vec![], vec![], vec![], vec![], vec![json!({"genre": "soleil", "dir": [-0.52, -0.46, 0.72], "couleur": [1.0, 0.86, 0.68], "force": 3.4})]); let mut mobiles = vec![]; let mut tapis = vec![];
        for l in 0..LIGNES { let z = z(l);
            p("foreuse", -18.0, 0.0, z, 0.0); p("four", -4.0, 0.0, z, 0.0); p("presse", 7.0, 0.0, z, 0.0); p("reserve", 18.4, 0.0, z, 0.0); bloc([-19.7, 0.0, z - 1.7], [-15.8, 4.6, z + 1.7]); bloc([-5.7, 0.0, z - 1.5], [-2.3, 5.6, z + 1.5]); bloc([5.5, 0.0, z - 1.35], [8.5, 4.0, z + 1.35]); bloc([16.6, 0.0, z - 1.5], [20.1, 3.0, z + 1.5]);
            mobiles.push(json!({"f": "meche", "p": [-18.0, 0.15, z], "m": {"h": h(l, 3), "genre": "tourne", "axe": [0, 1, 0], "k": 5.0}})); mobiles.push(json!({"f": "tete", "p": [7.0, 0.95, z], "m": {"h": h(l, 5), "genre": "va", "axe": [0, 1, 0], "ampl": 1.25, "k": 1.0}})); mobiles.push(json!({"f": "bras", "p": [12.0, 0.0, z + 2.6], "yaw": 90.0 + 70.0 * l as f64, "m": {"h": h(l, 6), "genre": "anim", "nom": "travail", "k": 1.0}}));
            for (r, (a, b)) in BOUTS.iter().enumerate() { let k = ((b - a) / 2.0f64).round() as i32; for q in 0..k { let x = a + 1.0 + 2.0 * q as f64; p("tapis", x, 0.0, z, 0.0); mobiles.push(json!({"f": "ruban", "p": [x, 0.0, z], "m": {"h": h(l, r), "genre": "defile", "k": [-1.0, 0.0]}})); } chemins.push(json!({"h": h(l, r), "points": [[a, 0.62, z], [b, 0.62, z]]})); tapis.push(Boite { a: [*a, 0.0, z - 0.67], b: [*b, 0.62, z + 0.67], h: h(l, r), dir: [1.0, 0.0, 0.0] }); }
            part.push(json!({"p": [-4.0, 5.9, z], "h": h(l, 4), "debit": 9.0, "vie": 4.5, "v": [0.35, 1.3, 0.1], "hasard": 0.35, "taille": [0.45, 2.1], "couleur": [[0.34, 0.31, 0.30, 0.5], [0.55, 0.5, 0.47, 0.0]]})); part.push(json!({"p": [-18.0, 0.4, z], "h": h(l, 3), "debit": 22.0, "vie": 0.7, "v": [0.0, 1.6, 0.0], "hasard": 1.6, "gravite": 6.0, "taille": [0.07, 0.03], "couleur": [[1.0, 0.55, 0.2, 1.0], [0.6, 0.2, 0.1, 0.0]], "lueur": true}));
            src.push(json!({"son": "moteur", "p": [-18.0, 1.5, z], "h": h(l, 3), "volume": 0.5, "portee": 16.0})); src.push(json!({"son": "feu", "p": [-4.0, 1.0, z], "h": h(l, 4), "volume": 0.45, "portee": 12.0})); src.push(json!({"son": "presse", "p": [7.0, 1.0, z], "h": h(l, 5), "volume": 0.7, "portee": 18.0}));
            cib.push(json!({"id": format!("ligne{l}"), "p": [-18.3, 1.3, z - 3.2], "r": 0.7, "texte": format!("Ligne {}", l + 1)})); mobiles.push(json!({"f": "borne", "p": [-18.3, 0.0, z - 3.2], "yaw": 180.0})); lum.push(json!({"genre": "point", "p": [-4.0, 1.2, z - 2.0], "couleur": [1.0, 0.38, 0.1], "force": 7.0, "portee": 9.0, "h": h(l, 4)}));
            for x in [-11.0f64, 1.6, 12.6] { p("lampe", x, 0.0, z - 3.6, 0.0); lum.push(json!({"genre": "point", "p": [x, 4.0, z - 2.5], "couleur": [1.0, 0.74, 0.45], "force": 9.0, "portee": 11.0})); }
            for a in 0..7 { p("tuyau", -14.0 + 4.0 * a as f64, 0.3, z + 3.9, 0.0); } bloc([-16.0, 0.0, z + 3.7], [12.0, 0.5, z + 4.1]); bloc([11.4, 0.0, z + 2.0], [12.6, 2.5, z + 3.2]); bloc([-18.75, 0.0, z - 3.6], [-17.85, 1.3, z - 2.8]);
        }
        // le tapis des voyageurs, à gauche en entrant
        for q in 0..5 { let x = BOUT.0 + 1.0 + 2.0 * q as f64; p("tapis", x, 0.0, ZA, 0.0); mobiles.push(json!({"f": "ruban", "p": [x, 0.0, ZA], "m": {"h": h(APPORT, 0), "genre": "defile", "k": [-1.0, 0.0]}})); } chemins.push(json!({"h": h(APPORT, 0), "points": [[BOUT.0, 0.62, ZA], [BOUT.1, 0.62, ZA]]})); tapis.push(Boite { a: [BOUT.0, 0.0, ZA - 0.67], b: [BOUT.1, 0.62, ZA + 0.67], h: h(APPORT, 0), dir: [1.0, 0.0, 0.0] });
        p("reserve", 15.0, 0.0, ZA, 0.0); bloc([13.2, 0.0, ZA - 1.5], [16.7, 3.0, ZA + 1.5]); mobiles.push(json!({"f": "borne", "p": [1.8, 0.0, 4.2], "yaw": 180.0})); bloc([1.35, 0.0, 3.8], [2.25, 1.3, 4.6]); cib.push(json!({"id": "apport", "p": [1.8, 1.3, 4.2], "r": 0.7, "texte": "Ce que tu apportes"}));
        // la passerelle, son escalier, et d'où on voit tout
        for a in 0..9 { p("passerelle", 23.6, 4.0, -8.0 + 4.0 * a as f64, 90.0); p("garde", 24.6, 4.0, -8.0 + 4.0 * a as f64, 90.0); if a > 0 { p("garde", 22.6, 4.0, -8.0 + 4.0 * a as f64, 90.0); } p("pilier", 23.6, 0.0, -9.6 + 4.0 * a as f64, 0.0); } bloc([22.6, 3.75, -10.0], [24.6, 4.0, 26.0]); bloc([24.55, 4.0, -10.0], [24.7, 6.0, 26.0]); bloc([22.5, 4.0, -6.0], [22.65, 6.0, 26.0]); bloc([22.6, 4.0, 25.9], [24.6, 6.0, 26.0]); bloc([22.6, 4.0, -10.05], [24.6, 6.0, -9.95]);
        for k in 0..16 { let (x, y) = (22.4 - 0.36 * (15 - k) as f64, 0.25 * (k + 1) as f64); p("marche", x, y, -8.0, 90.0); bloc([x - 0.2, y - 0.25, -9.0], [x + 0.2, y, -7.0]); }
        for (x, z) in [(-23.0, -16.0), (-17.5, -18.5), (-23.0, 4.0)] { p("cuve", x, 0.0, z, 0.0); bloc([x - 1.7, 0.0, z - 1.7], [x + 1.7, 7.0, z + 1.7]); } for (x, z) in [(-40.0, 20.0), (-44.0, 31.0), (39.0, 44.0)] { p("cheminee", x, -4.6, z, 0.0); part.push(json!({"p": [x, 14.2, z], "debit": 5.0, "vie": 9.0, "v": [0.9, 1.5, 0.2], "hasard": 0.3, "taille": [1.1, 5.5], "couleur": [[0.42, 0.38, 0.36, 0.42], [0.62, 0.55, 0.5, 0.0]]})); }
        for a in 0..6 { let x = -14.0 + 4.0 * a as f64; p("verriere", x, 0.0, -14.0, 0.0); } bloc([-16.0, 0.0, -14.1], [8.0, 3.0, -13.9]); for (x, z) in [(-8.0, -10.0), (8.0, -10.0), (-10.0, -20.0), (10.0, -20.0)] { p("lampe", x, 0.0, z, 0.0); lum.push(json!({"genre": "point", "p": [x, 4.0, z + 1.1], "couleur": [1.0, 0.74, 0.45], "force": 9.0, "portee": 11.0})); }
        for k in 0..46 { let g = k as f64 * 2.399; let r = 44.0 + 3.1 * k as f64; let (x, z) = (g.cos() * r, g.sin() * r + 12.0); i.push(json!({"f": "rocher", "p": dire([x, -4.7 + bruit(x as f32 / 46.0, z as f32 / 46.0, 0) as f64 * 3.2, z]), "yaw": (g * 57.0) % 360.0, "e": 0.7 + (k % 5) as f64 * 0.45})); }
        i.push(json!({"f": "terre", "p": [0, 0, 0]})); i.extend(mobiles); bo.extend(tapis);
        // le grondement de toute l'usine : on l'entend dès l'arrivée, et par la porte
        src.push(json!({"son": "moteur", "p": [-6.0, 3.0, z(0)], "h": 0, "volume": 0.5, "portee": 60.0}));
        let decor = json!({"instances": i, "chemins": chemins, "convois": FORMES, "lumieres": lum, "particules": part, "sources": src, "cibles": cib,
            "ciel": {"haut": [0.13, 0.24, 0.42], "horizon": [0.98, 0.66, 0.42], "bas": [0.42, 0.26, 0.2], "astres": [{"dir": [0.55, 0.42, 0.72], "rayon": 9.0, "couleur": [0.86, 0.62, 0.5], "ombre": true}, {"dir": [-0.35, 0.62, 0.7], "rayon": 1.6, "couleur": [0.8, 0.82, 0.9], "ombre": true}]}, "brouillard": {"couleur": [0.93, 0.64, 0.45], "debut": 60.0, "fin": 620.0}});
        let mut fo = formes(); for (k, (_, c)) in TEINTES.iter().enumerate() { fo.insert(FORMES[3 + k].into(), roche([0x77777C, *c, *c])); } fo.insert("borne".into(), Forme::new(matieres(), |d, l| { d.en(PEINT).teinte(SOMBRE).boite([-0.4, 0.0, -0.3], [0.4, 0.15, 0.3], b(l, 0.03)).teinte(CREME).boite([-0.32, 0.15, -0.2], [0.32, 1.0, 0.2], b(l, 0.05)).teinte(ORANGE).boite([-0.42, 0.98, -0.12], [0.42, 1.5, 0.1], b(l, 0.04)); d.en(ECRAN).teinte(0x80fff0).boite([-0.35, 1.04, 0.1], [0.35, 1.44, 0.115], 0.0); }));
        let sons = BTreeMap::from([("moteur".to_string(), son(1.0, |t| 0.22 * (t * 55.0 * TAU).sin() + 0.13 * (t * 110.0 * TAU).sin() + 0.08 * (t * 221.0 * TAU).sin() * (t * 7.0 * TAU).sin() + 0.06 * bruit(t * 3000.0, 0.0, 3000))), ("feu".into(), son(2.0, |t| 0.3 * bruit(t * 700.0, 3.0, 1400) * (0.7 + 0.3 * bruit(t * 6.0, 9.0, 12)))), ("presse".into(), son(1.25, |t| { let c = |d: f32| if t > d { (-(t - d) * 22.0).exp() } else { 0.0 }; 0.75 * c(0.62) * ((t * 82.0 * TAU).sin() + 0.5 * bruit(t * 2400.0, 1.0, 0)) + 0.1 * bruit(t * 5000.0, 2.0, 0) * c(0.9) }))]);
        Scene { nom: "L'usine".into(), formes: fo, images: images(), sons, decor, boites: bo, reglages: Reglages::default(), tic: nexus_scene::tic::Etre { forme: "robot".into(), r: Reglages { largeur: 0.55, hauteur: 0.9, oeil: 0.5, marche: 2.0, course: 2.0, saut: 5.4, ..Default::default() }, ..Default::default() }, depart: [0.0, 0.05, -4.0], portes: vec![Porte { id: "minecraft", p: [0.0, 0.0, 0.0], yaw: 0.0 }, Porte { id: "sortie", p: [12.0, 0.0, -12.0], yaw: 0.0 }], voyageur: "voyageur", commandes: json!([{"id": "agir", "nom": "Utiliser"}]), ..Default::default() }
    }
}

#[tokio::main]
async fn main() -> std::io::Result<()> {
    let a: Vec<String> = std::env::args().skip(1).collect(); let v = |k: &str| a.iter().position(|x| x == k).and_then(|i| a.get(i + 1)).cloned();
    if a.iter().any(|x| x == "--help" || x == "-h") { println!("usine : l'usine, ouverte à tous depuis cette machine\n{}\nusine --poids | --ecrire DOSSIER", nexus_scene::hote::AIDE); return Ok(()); }
    if a.iter().any(|x| x == "--poids") { println!("{:12} {:>26} {:>10} {:>10}", "forme", "triangles par niveau", "fine", "légère"); let mut s = [0, 0]; for (k, f) in formes() { let (x, y) = (f.glb(0, true).len(), f.glb(2, false).len()); s[0] += x; s[1] += y; println!("{k:12} {:>26} {x:>10} {y:>10}", format!("{:?}", f.triangles())); } println!("en tout {s:?} octets"); return Ok(()); }
    if let Some(i) = a.iter().position(|x| x == "--retard") { return retard(&a[i + 1], &a[i + 2], a[i + 3].parse().unwrap()).await; }
    if let Some(d) = v("--ecrire") { for (k, f) in formes() { std::fs::write(format!("{d}/{k}.glb"), f.glb(0, true))?; } return Ok(()); }
    nexus_scene::hote::heberger(Box::new(Usine::new()), "usine", &a, Some(include_str!("../../web/index.html"))).await; Ok(())
}

/// Tout ce qui passe attend la moitié de l'aller-retour, dans chaque sens, sans changer d'ordre.
async fn retard(ecoute: &str, vers: &str, ms: u64) -> std::io::Result<()> {
    use tokio::{io::{AsyncReadExt, AsyncWriteExt}, net::*, sync::mpsc, time::{sleep_until, Duration, Instant}}; let l = TcpListener::bind(ecoute).await?;
    loop { let (a, _) = l.accept().await?; let b = TcpStream::connect(vers).await?; let _ = (a.set_nodelay(true), b.set_nodelay(true)); let ((ar, aw), (br, bw)) = (a.into_split(), b.into_split());
        for (mut r, mut w) in [(ar, bw), (br, aw)] { let (tx, mut rx) = mpsc::unbounded_channel::<(Instant, Vec<u8>)>(); tokio::spawn(async move { let mut b = vec![0; 65536]; while let Ok(n) = r.read(&mut b).await { if n == 0 || tx.send((Instant::now() + Duration::from_micros(ms * 500), b[..n].to_vec())).is_err() { break; } } }); tokio::spawn(async move { while let Some((t, b)) = rx.recv().await { sleep_until(t).await; if w.write_all(&b).await.is_err() { break; } } let _ = w.shutdown().await; }); } }
}
