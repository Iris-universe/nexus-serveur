//! Un petit monde 2D de plateforme, vrai en 3D : une tranche mince, des décors découpés posés de plus en plus loin. Toutes les images sont faites ici.
//! nexus-plat [options de tous les univers : --ecoute, --voisin…] ; nexus-plat --images DOSSIER : les images, pour les regarder.
//! Trois portes sur le même monde : « face » (on voit la tranche de face), « cote » (on la voit par le bout), « cadre » (une image plate derrière la porte).
mod toile;
use nexus_scene::{forme::*, hote, pas::{Boite, Corps, Reglages}, serveur::*};
use serde_json::{json, Value};
use std::collections::BTreeMap;
use toile::{c, crete, mele, sort, Toile, C};

/// Un point du dessin, en mètres.
const P: f32 = 1.0 / 16.0;
/// D'où l'on regarde quand tout est à plat. Un décor à la distance z grandit d'autant : ses points gardent la même taille à l'écran.
const LOIN: f32 = 40.0;
const EPAIS: f32 = 1.5;
/// Le sol : de x à x, à cette hauteur.
const SOLS: [(f32, f32, f32); 5] = [(-14.0, 14.0, 0.0), (17.0, 28.0, 1.0), (32.0, 47.0, 0.0), (47.0, 54.0, 2.0), (54.0, 76.0, 0.0)];
/// Des planches : x, x, dessus.
const PLANCHES: [(f32, f32, f32); 7] = [(7.0, 10.0, 2.4), (19.5, 22.5, 3.4), (24.0, 27.0, 5.4), (29.0, 31.0, 2.6), (36.0, 39.0, 2.4), (41.0, 44.0, 4.4), (58.0, 62.0, 2.4)];

struct Fond { nom: &'static str, z: f32, bas: f32, image: Toile }
fn fonds() -> Vec<Fond> {
    let mut l = vec![];
    let mut t = Toile::new(256, 48); for (i, (x, y, r)) in [(30, 26, 11), (44, 28, 9), (18, 30, 8), (120, 18, 9), (132, 20, 7), (109, 21, 6), (200, 30, 12), (216, 32, 9), (185, 33, 9), (229, 34, 6)].iter().enumerate() { let _ = i; t.boule(*x, *y, *r, [c(0xffffff), c(0xf4fbff), c(0xd6e9f3)]); } for y in 36..48 { for x in 0..256 { t.p(x, y, toile::RIEN); } }
    l.push(Fond { nom: "nuages", z: 420.0, bas: 58.0, image: t });
    // les monts, avec leur neige
    let mut t = Toile::new(256, 96); for x in 0..256 { let h = |x: i32| 10.0 + crete(x, 256, 3, &[(5, 52.0), (13, 16.0), (40, 5.0)]); let y0 = 96 - h(x) as i32; for y in y0..96 { let p = y - y0; let b = x + p / 2 - (sort(x / 3, y / 3) * 2.0) as i32; let pente = h(b + 3) - h(b - 3); let neige = h(x) > 46.0 && (p as f32) < (h(x) - 44.0) * 0.55 + sort(x / 2, 5) * 4.0; let v = match (neige, pente > 0.0) { (true, true) => 0xf6fbff, (true, false) => 0xc4d8ea, (_, true) => 0x8fb0cf, _ => 0x7699bf }; t.p(x, y, mele(c(v), c(0xb9d3df), (p as f32 / 80.0).powi(2) * 0.8)); } }
    l.push(Fond { nom: "monts", z: 220.0, bas: -8.0, image: t });
    let mut t = Toile::new(256, 72); for x in 0..256 { let y0 = 72 - (16.0 + crete(x, 256, 21, &[(4, 34.0), (11, 9.0)])) as i32; for y in y0..72 { let p = y - y0; let champ = ((x + (y - y0) * 2) / 22 + (y / 9)) % 3; let v = if p < 2 { 0xa9d68c } else { [0x8cc57f, 0x83bd7a, 0x94ca82][champ as usize] }; t.p(x, y, mele(c(v), c(0x6fae7c), p as f32 / 60.0)); } } for i in 0..16 { let x = i * 16 + (sort(i, 8) * 9.0) as i32; let y = 72 - (16.0 + crete(x, 256, 21, &[(4, 34.0), (11, 9.0)])) as i32; let r = 2 + (sort(i, 9) * 3.0) as i32; t.boule(x, y - 1, r, [c(0x7dbb74), c(0x5fa268), c(0x4d8c5d)]); }
    l.push(Fond { nom: "collines", z: 90.0, bas: -5.0, image: t });
    let mut t = Toile::new(256, 88); for pas in 0..2 { for i in 0..13 { let x = i * 256 / 13 + pas * 9 + (sort(i, 31 + pas) * 8.0) as i32; let h = 30 + pas * -10 + (sort(i, 41 + pas) * 26.0) as i32; let r = 9 + (sort(i, 51 + pas) * 6.0) as i32; let tons: [C; 3] = if pas == 0 { [c(0x5fa874), c(0x4b9268), c(0x3c7d5d)] } else { [c(0x4f9c69), c(0x3c8259), c(0x2f6e4f)] }; t.rect(x - 1, 88 - h, 3, h, c(0x3b6650)); t.boule(x, 88 - h, r, tons); t.boule(x - 5, 88 - h + 7, r - 3, tons); t.boule(x + 6, 88 - h + 6, r - 3, tons); } for x in 0..256 { let h = 14 - pas * 5 + (crete(x, 256, 61 + pas, &[(24, 6.0)])) as i32; t.rect(x, 88 - h, 1, h, if pas == 0 { c(0x3c7d5d) } else { c(0x2f6e4f) }); } }
    l.push(Fond { nom: "foret", z: 35.0, bas: -2.6, image: t });
    // les arbres d'à côté : écartés, on voit la forêt entre eux
    let mut t = Toile::new(256, 128); for (x, h, r) in [(28, 78, 17), (92, 62, 14), (150, 92, 19), (214, 70, 16)] { let tons = [c(0x78c255), c(0x4fa04a), c(0x36803f)]; for j in 0..h { let w = 3 + (j * 3 / h) + if j > h - 6 { 1 } else { 0 }; for i in -w..=w { t.p(x + i, 128 - h + j, if i < -w / 3 { c(0x9a6b45) } else if i < w / 2 { c(0x7d5237) } else { c(0x623f2d) }); } } t.boule(x, 128 - h - 4, r, tons).boule(x - r + 3, 128 - h + 8, r - 5, tons).boule(x + r - 2, 128 - h + 7, r - 5, tons).boule(x + 2, 128 - h + 9, r - 4, tons); }
    for x in 0..256 { let h = 9 + crete(x, 256, 71, &[(16, 9.0), (64, 4.0)]) as i32; for y in 0..h { t.p(x, 127 - y, if y > h - 3 { c(0x5aae4e) } else if (x + y) % 5 == 0 { c(0x34793f) } else { c(0x3f8c46) }); } }
    l.push(Fond { nom: "arbres", z: 12.0, bas: -1.4, image: t }); l
}
/// Les petites choses découpées : nom, dessin.
fn decoupes() -> Vec<(&'static str, Toile)> {
    let mut l = vec![]; let mut faire = |n, w, h, f: &dyn Fn(&mut Toile)| { let mut t = Toile::new(w, h); f(&mut t); l.push((n, t)); };
    faire("buisson", 34, 18, &|t| { let v = [c(0x8fd45f), c(0x55aa48), c(0x3a8a41)]; t.boule(9, 11, 7, v).boule(24, 11, 7, v).boule(16, 9, 8, v); for (x, y) in [(8, 8), (15, 5), (22, 9), (27, 11), (12, 13)] { t.rect(x, y, 2, 2, c(0xe8553f)); } });
    faire("herbes", 32, 10, &|t| { for x in 1..31 { let h = 2 + (sort(x, 77) * 7.0) as i32; for y in 0..h { t.p(x, 9 - y, if y == h - 1 { c(0x9be065) } else { c(0x5fb84a) }); } } });
    faire("fleurs", 26, 12, &|t| { for (i, x) in [3, 9, 15, 21].iter().enumerate() { let h = [7, 9, 6, 8][i]; t.rect(*x, 12 - h, 1, h, c(0x4b9c43)); let v = [c(0xffd84d), c(0xf07fb0), c(0xffffff), c(0xffd84d)][i]; t.rect(x - 1, 11 - h, 3, 1, v).rect(*x, 10 - h, 1, 3, v).p(*x, 11 - h, c(0xe8823a)); } });
    faire("champignon", 14, 14, &|t| { t.rect(5, 8, 4, 6, c(0xf3e6cf)).rect(8, 8, 1, 6, c(0xd2bfa2)).rect(3, 2, 8, 2, c(0xe0483c)).rect(1, 4, 12, 4, c(0xe0483c)).rect(1, 7, 12, 1, c(0xb0302f)).rect(3, 4, 2, 2, c(0xffffff)).rect(8, 3, 2, 2, c(0xffffff)).rect(10, 5, 2, 1, c(0xffffff)); });
    faire("panneau", 18, 20, &|t| { t.rect(8, 9, 2, 11, c(0x7d5237)).rect(1, 1, 16, 9, c(0xa9754a)).rect(1, 1, 16, 1, c(0xcb9560)).rect(1, 9, 16, 1, c(0x7d5237)).rect(4, 5, 8, 1, c(0x4f3323)).rect(10, 3, 1, 5, c(0x4f3323)).rect(11, 4, 1, 3, c(0x4f3323)); });
    faire("barriere", 48, 16, &|t| { for x in [3, 19, 35] { t.rect(x, 1, 4, 15, c(0xb98554)).rect(x + 3, 1, 1, 15, c(0x8a5c3a)).rect(x + 1, 0, 2, 1, c(0xd6a56f)); } t.rect(0, 4, 48, 2, c(0xcb9560)).rect(0, 10, 48, 2, c(0xcb9560)).rect(0, 6, 48, 1, c(0x8a5c3a)).rect(0, 12, 48, 1, c(0x8a5c3a)); });
    faire("piece", 12, 12, &|t| { for y in 0..12 { for x in 0..12 { let d = ((x as f32 - 5.5).powi(2) + (y as f32 - 5.5).powi(2)).sqrt(); if d < 6.0 { t.p(x, y, if d > 4.7 { c(0xd88a1e) } else if x < 5 && y < 6 { c(0xfff1a0) } else { c(0xffcb3d) }); } } } t.rect(5, 3, 2, 6, c(0xd88a1e)); });
    faire("moulin", 48, 84, &|t| { for y in 0..70 { let w = 11 + y * 7 / 70; for x in -w..=w { let v = if x < -w / 3 { 0xfaf0dc } else if x < w / 2 { 0xe9d8ba } else { 0xcbb591 }; t.p(24 + x, 14 + y, c(if (y % 9 == 8) && (x + y / 9 * 5) % 7 != 0 { 0xd3bf9b } else { v })); } } for y in 0..14 { for x in -(y + 1)..=(y + 1) { t.p(24 + x, y, if x < 0 { c(0xd45f45) } else { c(0xa8433a) }); } } t.rect(18, 66, 12, 18, c(0x6b4430)).rect(19, 67, 10, 17, c(0x875a3d)).rect(27, 75, 1, 2, c(0xffcb3d)); for (x, y) in [(20, 34), (20, 50)] { t.rect(x, y, 8, 8, c(0x6b4430)).rect(x + 1, y + 1, 6, 6, c(0x8fd0e8)).rect(x + 4, y + 1, 1, 6, c(0x6b4430)); } });
    faire("ailes", 80, 80, &|t| { for a in 0..4 { for r in 3..39 { for w in 0..9 { let v = if w == 0 { c(0x6b4430) } else if r < 9 { continue } else if r % 6 == 0 || w == 8 { c(0xb98554) } else { c(0xfff7e6) }; let (x, y) = match a { 0 => (r, -w), 1 => (w, r), 2 => (-r, w), _ => (-w, -r) }; t.p(40 + x - (a == 2 || a == 3) as i32, 40 + y - (a == 0 || a == 3) as i32, v); } } } t.rect(37, 37, 6, 6, c(0x6b4430)); });
    faire("oiseau", 16, 9, &|t| { t.lettres(0, 0, &["......bb........", "....bbbb........", "...bbbb.....ww..", "..wwwwwwwwwwwkw.", ".wwwwwwwwwwwwwoo", "w..wwwwwwwwww...", ".....wwwwww....."], &[('b', 0x4a6fa5), ('w', 0xfdfdfd), ('k', 0x222233), ('o', 0xf2a03d)]); });
    faire("eau", 64, 32, &|t| { for x in 0..64 { let y0 = (1.5 + 1.5 * (x as f32 / 64.0 * std::f32::consts::TAU * 2.0).sin()) as i32; for y in y0..32 { t.p(x, y, if y == y0 { c(0xe6fbff) } else if y == y0 + 1 { c(0x8fe0ee) } else if (x * 3 + y * 7) % 29 == 0 { c(0x66c5dc) } else { mele(c(0x3aa9cc), c(0x1f6f9c), y as f32 / 32.0) }); } } });
    faire("drapeau", 26, 52, &|t| { t.rect(3, 2, 2, 50, c(0xd8dde3)).rect(4, 2, 1, 50, c(0x9aa5ae)).rect(2, 0, 4, 2, c(0xffcb3d)); for y in 0..14 { let l = 20 - (y as i32 - 7).abs() * 2; t.rect(5, 3 + y, l, 1, if y < 7 { c(0x2fa79b) } else { c(0x237f78) }); } }); l
}
fn terre() -> Toile { let mut t = Toile::new(64, 64); for y in 0..64 { for x in 0..64 { let caillou = sort(x / 5, y / 4) > 0.86 && (x % 5 != 0) && (y % 4 != 0); let v = if caillou { c(0xa97a56) } else if sort(x, y) > 0.93 { c(0x7a4d34) } else { c(0x8c5b3d) }; t.p(x, y, mele(v, c(0x4a3040), (y as f32 / 63.0).powf(1.4))); } } for x in 0..64 { let h = 4 + (sort(x / 2, 3) * 4.0) as i32; for y in 0..h { t.p(x, y, if y == 0 { c(0xa6e36b) } else if y < h - 1 { c(0x6cc04a) } else { c(0x3f8c46) }); } } for x in 0..64 { t.p(x, 63, c(0x4a3040)); } t }
fn dessus() -> Toile { let mut t = Toile::new(32, 32); for y in 0..32 { for x in 0..32 { let r = sort(x, y + 200); t.p(x, y, c(if r > 0.93 { 0xa6e36b } else if r < 0.1 { 0x62b545 } else { 0x74c950 })); } } t }
fn bois() -> Toile { let mut t = Toile::new(32, 8); for y in 0..8 { for x in 0..32 { t.p(x, y, c(if y == 0 { 0xe0b07a } else if y == 7 { 0x7d5237 } else if x % 16 == 0 { 0x8a5c3a } else if sort(x / 3, y) > 0.8 { 0xb27c4d } else { 0xc48d5b })); } } t }

/// Le voyageur : un bonhomme de cubes d'un point. De côté, c'est exactement un dessin ; de près, il a un volume.
const PAL: [u32; 12] = [0x2b2340, 0xf2c39b, 0x5b3425, 0xd9483b, 0xa93434, 0x34507e, 0x263a5e, 0x5a3b2a, 0xe0a63c, 0x2fa79b, 0xffffff, 0xb77f22];
fn voyageur() -> Forme {
    let mut f = Forme::new(vec![Matiere { nue: true, ..Matiere::new("point", 0.0, 1.0).image("palette") }], |d, _| {
        // x : l'épaisseur, y : la hauteur, z : devant ; en points
        let mut b = |os: u8, col: usize, o: [f32; 3], a: V3, z: V3| { d.os = os; let u = [(col as f32 + 0.5) / 16.0, 0.5]; for x in 0..3 { let (u1, w) = ((x + 1) % 3, (x + 2) % 3); for s in 0..2 { let mut n = [0.0; 3]; n[x] = if s == 0 { -1.0 } else { 1.0 }; let q = [(0, 0), (1, 0), (1, 1), (0, 1)].map(|(i, j)| { let mut p = [0.0; 3]; p[x] = if s == 0 { a[x] } else { z[x] }; p[u1] = if i == 0 { a[u1] } else { z[u1] }; p[w] = if j == 0 { a[w] } else { z[w] }; std::array::from_fn(|k| (p[k] + o[k]) * P) }); let t = if x == 1 && s == 1 { 0xffffffu32 } else if x == 0 { 0xf4f4f4 } else { 0xe2e2e2 }; d.teinte(t); d.carreau(q, n, [u; 4]); } } }; let o = [0.0; 3];
        for (os, s) in [(1u8, 1.0f32), (2, -1.0)] { let (a, z) = if s > 0.0 { (0.4, 3.6) } else { (-3.6, -0.4) }; b(os, if s > 0.0 { 5 } else { 6 }, o, [a, 3.0, -2.0], [z, 10.0, 2.0]); b(os, 7, o, [a - 0.1, 0.0, -2.0], [z + 0.1, 3.0, 3.0]); }
        b(3, 3, o, [-4.0, 9.0, -3.0], [4.0, 18.0, 3.0]); b(3, 7, o, [-4.1, 9.0, -3.1], [4.1, 10.0, 3.1]); b(3, 8, o, [-3.0, 10.0, -6.0], [3.0, 17.0, -3.0]); b(3, 11, o, [-3.1, 13.0, -6.1], [3.1, 14.0, -3.0]);
        b(3, 1, o, [-4.0, 19.0, -4.0], [4.0, 27.0, 4.0]); b(3, 1, o, [-1.0, 21.0, 4.0], [1.0, 23.0, 5.0]); b(3, 2, o, [-4.2, 25.0, -5.0], [4.2, 28.0, 4.0]); b(3, 2, o, [-4.2, 20.0, -5.0], [4.2, 25.0, -2.0]); b(3, 2, o, [-4.2, 24.0, 3.0], [4.2, 26.0, 5.0]);
        for s in [-1.0f32, 1.0] { b(3, 0, o, [s * 4.05 - 0.1, 21.0, 2.0], [s * 4.05 + 0.1, 23.0, 3.0]); } for s in [-1.0f32, 1.0] { b(3, 0, o, [s * 2.0 - 0.5, 21.0, 3.9], [s * 2.0 + 0.5, 23.0, 4.05]); }
        b(3, 9, o, [-4.4, 17.0, -4.0], [4.4, 19.0, 4.0]); b(6, 9, o, [-1.4, 17.0, -8.0], [1.4, 19.0, -4.0]);
        for (os, s) in [(4u8, 1.0f32), (5, -1.0)] { let (a, z) = if s > 0.0 { (4.1, 6.4) } else { (-6.4, -4.1) }; b(os, 4, o, [a, 11.0, -1.0], [z, 17.0, 2.0]); b(os, 1, o, [a, 9.0, -1.0], [z, 11.0, 2.0]); }
    });
    f.niveaux.truncate(1); f.os = ["racine", "jambe_g", "jambe_d", "corps", "bras_g", "bras_d", "echarpe"].iter().enumerate().map(|(i, n)| Os { nom: n, parent: if i == 0 { None } else { Some(0) }, p: [0.0; 3] }).collect();
    // des poses franches, un point à la fois, comme un dessin animé : pas de position entre deux
    let suite = |nom, pas: f32, l: &[(usize, &[[f32; 2]])]| Animation { nom, pistes: l.iter().map(|(os, v)| { let (mut t, mut p) = (vec![], vec![]); for (i, [y, z]) in v.iter().enumerate() { for k in [0.0, pas - 0.001] { t.push(i as f32 * pas + k); p.push([0.0, y * P, z * P]); } } Piste { os: *os, place: true, t, v: p } }).collect() };
    f.animations = vec![suite("repos", 0.45, &[(3, &[[0.0, 0.0], [0.0, 0.0], [-1.0, 0.0], [-1.0, 0.0]]), (4, &[[0.0, 0.0], [0.0, 0.0], [-1.0, 0.0], [-1.0, 0.0]]), (5, &[[0.0, 0.0], [0.0, 0.0], [-1.0, 0.0], [-1.0, 0.0]]), (6, &[[0.0, 0.0], [-1.0, 0.0], [-2.0, 0.0], [-1.0, 0.0]])]),
        suite("marche", 0.085, &[(1, &[[0.0, 3.0], [0.0, 1.0], [0.0, -1.0], [0.0, -3.0], [2.0, -2.0], [2.0, 1.0]]), (2, &[[0.0, -3.0], [2.0, -2.0], [2.0, 1.0], [0.0, 3.0], [0.0, 1.0], [0.0, -1.0]]), (3, &[[0.0, 0.0], [1.0, 0.0], [1.0, 0.0], [0.0, 0.0], [1.0, 0.0], [1.0, 0.0]]), (4, &[[0.0, -3.0], [1.0, -1.0], [1.0, 1.0], [0.0, 3.0], [1.0, 1.0], [1.0, -1.0]]), (5, &[[0.0, 3.0], [1.0, 1.0], [1.0, -1.0], [0.0, -3.0], [1.0, -1.0], [1.0, 1.0]]), (6, &[[1.0, 0.0], [2.0, 0.0], [1.0, -1.0], [0.0, 0.0], [1.0, 0.0], [2.0, -1.0]])]),
        suite("saut", 0.3, &[(1, &[[1.0, 2.0], [1.0, 2.0]]), (2, &[[0.0, -3.0], [0.0, -3.0]]), (4, &[[4.0, 2.0], [4.0, 2.0]]), (5, &[[3.0, -2.0], [3.0, -2.0]]), (6, &[[2.0, 0.0], [3.0, 0.0]])])]; f
}

/// Un pavé de bois.
fn pave(d: &mut Dessin, a: V3, b: V3) { for x in 0..3 { let (u, v) = ((x + 1) % 3, (x + 2) % 3); for s in 0..2 { let mut n = [0.0; 3]; n[x] = s as f32 * 2.0 - 1.0; let q = [(0, 0), (1, 0), (1, 1), (0, 1)].map(|(i, j)| { let mut p = [0.0; 3]; p[x] = if s == 0 { a[x] } else { b[x] }; p[u] = if i == 0 { a[u] } else { b[u] }; p[v] = if j == 0 { a[v] } else { b[v] }; p }); let long = if b[1] - a[1] > b[0] - a[0] { 1 } else { 0 }; let t = q.map(|p| [p[long] / 2.0, if x == 2 { (p[1 - long] - a[1 - long]) / (b[1 - long] - a[1 - long]) } else { 0.4 }]); d.teinte([0xdcdcdc, 0xffffff, 0xffffff][x]).carreau(q, n, t); } } }

struct Monde;
/// Une carte découpée, le pied au milieu en bas.
fn carte(nom: &'static str, l: i32, h: i32) -> Forme { let (x, y) = (l as f32 * P / 2.0, h as f32 * P); let mut f = Forme::new(vec![Matiere { nue: true, double: true, coupe: 0.5, ..Matiere::new("carte", 0.0, 1.0).image(nom) }], |d, _| { d.carreau([[-x, 0.0, 0.0], [x, 0.0, 0.0], [x, y, 0.0], [-x, y, 0.0]], [0.0, 0.0, 1.0], [[0.0, 1.0], [1.0, 1.0], [1.0, 0.0], [0.0, 0.0]]); }); f.niveaux.truncate(1); f }
impl Monde {
    fn images() -> BTreeMap<String, Vec<u8>> { let mut m: BTreeMap<String, Vec<u8>> = fonds().into_iter().map(|f| (f.nom.to_string(), f.image.png())).collect(); for (n, t) in decoupes() { m.insert(n.into(), t.png()); } m.insert("terre".into(), terre().png()); m.insert("dessus".into(), dessus().png()); m.insert("bois".into(), bois().png()); let mut t = Toile::new(16, 1); for (i, v) in PAL.iter().enumerate() { t.p(i as i32, 0, c(*v)); } m.insert("palette".into(), t.png()); m }
}
impl Univers for Monde {
    fn scene(&self) -> Scene {
        let mut formes: BTreeMap<String, Forme> = BTreeMap::new(); let mut pose: Vec<Value> = vec![]; let nue = |n: &'static str, coupe: f32| Matiere { nue: true, coupe, ..Matiere::new("decor", 0.0, 1.0).image(n) };
        // chaque fond : une bande sans fin d'un côté, et la même de l'autre, qu'on ne voit que de l'intérieur (de l'extérieur, elle cacherait le jeu)
        for f in fonds() { let k = (LOIN + f.z) / LOIN * P; let (l, h) = (f.image.l as f32 * k, f.image.h as f32 * k); let n = (f.z * 9.0 / l).ceil().clamp(2.0, 60.0); let (x, bas) = (l * n, f.bas - f.z * 2.0 - 20.0); let (haut, u) = (f.bas + h, n * 2.0); let v = (haut - bas) / h; let nom = f.nom;
            let mut g = Forme::new(vec![nue(nom, 0.5)], |d, _| { d.carreau([[-x, bas, 0.0], [x, bas, 0.0], [x, haut, 0.0], [-x, haut, 0.0]], [0.0, 0.0, 1.0], [[0.0, v], [u, v], [u, 0.0], [0.0, 0.0]]); }); if nom == "nuages" { let b = f.bas; g = Forme::new(vec![nue(nom, 0.5)], |d, _| { d.carreau([[-x, b, 0.0], [x, b, 0.0], [x, haut, 0.0], [-x, haut, 0.0]], [0.0, 0.0, 1.0], [[0.0, 1.0], [u, 1.0], [u, 0.0], [0.0, 0.0]]); }); } g.niveaux.truncate(1); formes.insert(nom.into(), g);
            let bouge = json!({"h": 1, "genre": "defile", "k": [0.0015, 0.0]}); for (z, yaw) in [(-f.z, 0.0), (f.z, 180.0)] { let mut o = json!({"f": nom, "p": [30.0, 0.0, z], "yaw": yaw}); if nom == "nuages" { o["m"] = bouge.clone(); } pose.push(o); } }
        // deux talus, de chaque côté : le regard qui file le long de la tranche ne tombe jamais dans le vide. Penchés, ils tournent le dos à la vue plate
        { let mut f = Forme::new(vec![nue("dessus", 0.0)], |d, _| { for s in [-1.0f32, 1.0] { let n = [0.0, 1.0, -s * 0.43]; for i in -6..10 { let (a, b) = (i as f32 * 60.0, i as f32 * 60.0 + 60.0); d.teinte(0xb4c8a8).carreau([[a, -6.2, s * EPAIS], [b, -6.2, s * EPAIS], [b, -1.5, s * 12.2], [a, -1.5, s * 12.2]], n, [[a / 4.0, 0.0], [b / 4.0, 0.0], [b / 4.0, 3.0], [a / 4.0, 3.0]]); } } for i in -6..10 { let (a, b) = (i as f32 * 60.0, i as f32 * 60.0 + 60.0); d.teinte(0x7c8c74).carreau([[a, -6.2, -EPAIS], [b, -6.2, -EPAIS], [b, -6.2, EPAIS], [a, -6.2, EPAIS]], [0.0, 1.0, 0.0], [[a / 4.0, 0.0], [b / 4.0, 0.0], [b / 4.0, 0.75], [a / 4.0, 0.75]]); } }); f.niveaux.truncate(1); formes.insert("talus".into(), f); pose.push(json!({"f": "talus", "p": [0, 0, 0]})); }
        // les arches : du même bois que les planches, juste autour des portes
        { let mut f = Forme::new(vec![nue("bois", 0.0)], |d, _| { let (w, e, h, p) = (0.8f32, 0.14f32, 2.5f32, 0.09f32); for (a, b) in [([-w - e, 0.0, -p], [-w, h, p]), ([w, 0.0, -p], [w + e, h, p]), ([-w - e - 0.1, h, -p - 0.03], [w + e + 0.1, h + e, p + 0.03])] { pave(d, a, b); } }); f.niveaux.truncate(1); formes.insert("arche".into(), f); pose.push(json!({"f": "arche", "p": [3.0, 0, EPAIS - 0.02]})); pose.push(json!({"f": "arche", "p": [-6.0, 0, 0], "yaw": 90})); }
        let mut boites = vec![]; let mur = |a: [f32; 3], b: [f32; 3]| Boite { a: a.map(|x| x as f64), b: b.map(|x| x as f64), h: 0, dir: [0.0; 3] };
        for (i, (a, b, y)) in SOLS.iter().copied().enumerate() { let e = EPAIS; let mut f = Forme::new(vec![nue("terre", 0.0), nue("dessus", 0.0)], |d, _| { let bas = -24.0; let v = (y - bas) / 4.0; for (z, n) in [(e, 1.0), (-e, -1.0)] { d.en(0).teinte(0xffffff).carreau([[a, bas, z], [b, bas, z], [b, y, z], [a, y, z]], [0.0, 0.0, n], [[a / 4.0, v], [b / 4.0, v], [b / 4.0, 0.0], [a / 4.0, 0.0]]); } for (x, n) in [(a, -1.0), (b, 1.0)] { d.en(0).teinte(0xdcdcdc).carreau([[x, bas, -e], [x, bas, e], [x, y, e], [x, y, -e]], [n, 0.0, 0.0], [[-e / 4.0, v], [e / 4.0, v], [e / 4.0, 0.0], [-e / 4.0, 0.0]]); } d.en(1).teinte(0xffffff).carreau([[a, y, -e], [b, y, -e], [b, y, e], [a, y, e]], [0.0, 1.0, 0.0], [[a / 2.0, -e / 2.0], [b / 2.0, -e / 2.0], [b / 2.0, e / 2.0], [a / 2.0, e / 2.0]]); }); f.niveaux.truncate(1); let nom = format!("sol{i}"); pose.push(json!({"f": nom, "p": [0, 0, 0]})); formes.insert(nom, f); boites.push(mur([a, -24.0, -e], [b, y, e])); }
        for (i, (a, b, y)) in PLANCHES.iter().copied().enumerate() { let (e, h) = (1.0, 0.5); let mut f = Forme::new(vec![nue("bois", 0.0)], |d, _| { for (z, n) in [(e, 1.0), (-e, -1.0)] { d.teinte(0xffffff).carreau([[a, y - h, z], [b, y - h, z], [b, y, z], [a, y, z]], [0.0, 0.0, n], [[a / 2.0, 1.0], [b / 2.0, 1.0], [b / 2.0, 0.0], [a / 2.0, 0.0]]); } for (x, n) in [(a, -1.0), (b, 1.0)] { d.teinte(0xdcdcdc).carreau([[x, y - h, -e], [x, y - h, e], [x, y, e], [x, y, -e]], [n, 0.0, 0.0], [[0.1, 1.0], [0.9, 1.0], [0.9, 0.0], [0.1, 0.0]]); } for (k, n) in [(y, 1.0), (y - h, -1.0)] { d.teinte(if n > 0.0 { 0xffffff } else { 0xb8b8b8 }).carreau([[a, k, -e], [b, k, -e], [b, k, e], [a, k, e]], [0.0, n, 0.0], [[a / 2.0, 0.2], [b / 2.0, 0.2], [b / 2.0, 3.8], [a / 2.0, 3.8]]); } }); f.niveaux.truncate(1); let nom = format!("planche{i}"); pose.push(json!({"f": nom, "p": [0, 0, 0]})); formes.insert(nom, f); boites.push(mur([a, y - h, -e], [b, y, e])); }
        for (n, t) in decoupes() { formes.insert(n.into(), carte(n, t.l, t.h)); } formes.insert("voyageur".into(), voyageur());
        let sol = |x: f32| SOLS.iter().find(|s| s.0 <= x && x <= s.1).map_or(0.0, |s| s.2); let mut a = |n: &str, x: f32, z: f32| pose.push(json!({"f": n, "p": [x, sol(x), z]}));
        for i in 0..90 { let x = -13.5 + i as f32 + (sort(i, 5) - 0.5) * 0.6; if !SOLS.iter().any(|s| x > s.0 + 1.1 && x < s.1 - 1.1) { continue; } if [3.0, -6.0].iter().any(|p: &f32| (x - p).abs() < 1.7) { continue; } if sort(i, 1) > 0.35 { a("herbes", x, if sort(i, 2) > 0.5 { 1.3 } else { -1.3 }); } if sort(i, 3) > 0.72 { a("fleurs", x, -1.05 + 0.2 * sort(i, 4)); } if sort(i, 7) > 0.85 { a("champignon", x, 1.15); } }
        for x in [-10.0, 12.0, 19.0, 34.5, 45.0, 57.0, 66.0] { a("buisson", x, -1.2); } a("moulin", 41.0, -1.4); a("panneau", 5.6, -0.9); a("panneau", 33.4, -0.9); for x in [-1.6, 1.4, 22.0, 60.5, 63.5] { a("barriere", x, -1.25); } a("drapeau", 72.0, -0.8);
        pose.push(json!({"f": "ailes", "p": [41.0, 4.2, -1.32], "m": {"h": 1, "genre": "tourne", "axe": [0, 0, 1], "k": 0.7}}));
        for (x, y) in [(7.5, 3.0), (8.5, 3.0), (9.5, 3.0), (15.5, 2.2), (20.0, 4.0), (21.0, 4.0), (22.0, 4.0), (25.0, 6.0), (26.0, 6.0), (30.0, 3.3), (37.0, 3.0), (38.0, 3.0), (42.0, 5.0), (43.0, 5.0), (59.0, 3.0), (60.0, 3.0), (61.0, 3.0)] { pose.push(json!({"f": "piece", "p": [x, y, 0], "m": {"h": 1, "genre": "tourne", "axe": [0, 1, 0], "k": 2.6}})); }
        for (x, y, z, k, d) in [(10.0, 5.6, -6.0, 0.03, 50.0), (-5.0, 7.0, -9.0, 0.022, 70.0), (30.0, 6.4, -5.0, 0.028, 40.0)] { pose.push(json!({"f": "oiseau", "p": [x, y, z], "m": {"h": 1, "genre": "va", "axe": [1, 0, 0], "ampl": d, "k": k}})); }
        for (i, (x0, x1)) in [(14.0f32, 17.0f32), (28.0, 32.0)].into_iter().enumerate() { let (l, y, bas) = (x1 - x0, -0.7, -24.0); let mut f = Forme::new(vec![Matiere { double: true, ..nue("eau", 0.5) }], |d, _| { for z in [1.2f32, 0.2, -0.8] { d.teinte(0xffffff).carreau([[x0, bas, z], [x1, bas, z], [x1, y, z], [x0, y, z]], [0.0, 0.0, 1.0], [[z * 0.3, (y - bas) / 2.0], [z * 0.3 + l / 4.0, (y - bas) / 2.0], [z * 0.3 + l / 4.0, 0.0], [z * 0.3, 0.0]]); } }); f.niveaux.truncate(1); let nom = format!("eau{i}"); formes.insert(nom.clone(), f); pose.push(json!({"f": nom, "p": [0, 0, 0], "m": {"h": 1, "genre": "defile", "k": [0.12, 0.0]}})); }
        let images = Self::images(); let reglages_images = images.keys().map(|k| { let bord = fonds().iter().any(|f| f.nom == k) || ["terre", "eau"].contains(&k.as_str()); (k.clone(), json!({"fin": k != "palette", "net": k == "palette", "bord": bord})) }).collect();
        Scene { nom: "Le monde plat".into(), formes, images, reglages_images, boites, voyageur: "voyageur", depart: [1.0, 0.05, 0.0],
            reglages: Reglages { largeur: 0.6, hauteur: 1.75, oeil: 1.62, marche: 5.2, course: 7.6, saut: 9.4, gravite: 26.0, accel_sol: 60.0, accel_air: 30.0, ..Default::default() },
            portes: vec![Porte { id: "face", p: [3.0, 0.0, EPAIS as f64 - 0.02], yaw: 180.0 }, Porte { id: "cote", p: [-6.0, 0.0, 0.0], yaw: -90.0 }, Porte { id: "cadre", p: [3.0, 0.0, EPAIS as f64 - 0.02], yaw: 180.0 }], commandes: json!([]),
            plat: Some(json!({"p": [0, 0, 0], "axe": [1, 0, 0], "haut": 11.25, "loin": LOIN, "epais": 1.7, "points": 16, "bornes": [-13.5, -3.0, 75.5, 30.0], "duree": 0.8, "portes": {"face": {"passe": "aplatir"}, "cote": {"passe": "aplatir"}, "cadre": {"passe": "cadre", "recul": 0.7, "haut": 6.0}}})),
            decor: json!({"instances": pose, "horloges": [[1, 1.0]], "ciel": {"haut": [0.13, 0.45, 0.8], "horizon": [0.6, 0.85, 0.9], "bas": [0.2, 0.32, 0.26]}, "brouillard": {"couleur": [1, 1, 1], "debut": 50000, "fin": 60000}}), ..Default::default() }
    }
    fn tour(&mut self, _: f64, _: &mut Envoi) {}
    fn geste(&mut self, _: u16, _: &Corps, _: f64, _: &Value, _: &mut Envoi) {}
    fn etat(&self, _: f64) -> Vec<Value> { vec![] }
    fn vitesse(&self, h: u16) -> f64 { if h == 1 { 1.0 } else { 0.0 } }
}

#[tokio::main]
async fn main() {
    let a: Vec<String> = std::env::args().skip(1).collect(); if a.first().is_some_and(|x| x == "--images") { let d = std::path::Path::new(&a[1]); std::fs::create_dir_all(d).unwrap(); for (n, b) in Monde::images() { std::fs::write(d.join(n + ".png"), b).unwrap(); } return; }
    hote::heberger(Box::new(Monde), "plat", &a, None).await
}
