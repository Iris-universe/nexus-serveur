//! Un niveau devient une scène : murs à lumière peinte, arbre de collisions, portes et ascenseurs sur des horloges, modèles à poses, sons.
use crate::{lus::{self, ici, Image, Modele, Niveau, Palette, Paquets, U, V}, moteur::{Etat, Noms}};
use nexus_scene::{arbre::{self, Arbre, Volume, PLEIN, VIDE}, forme::{unite, Forme, V3}, pas::Reglages, peint::{self, Face, Peau}, serveur::{Porte, Scene}};
use serde_json::{json, Value};
use std::{collections::{BTreeMap, BTreeSet, HashMap}, sync::Arc};

/// Les horloges : 64 lampes, puis quatre par volume.
pub fn h_lampe(k: u8) -> u16 { 1 + k as u16 } pub fn h_bloc(k: usize) -> u16 { 65 + 4 * k as u16 }
pub fn force(c: u8) -> f32 { (c.clamp(b'a', b'z') - b'a') as f32 * 22.0 / 256.0 }
pub fn lacet(a: f64) -> f64 { -a.to_radians() - std::f64::consts::FRAC_PI_2 }
pub const REGLAGES: Reglages = Reglages { vol: false, flotte: false, largeur: 1.0, hauteur: 1.75, oeil: 46.0 * U, marche: 10.0, course: 6.25, saut: 8.4375, gravite: 25.0, accel_sol: 0.0, accel_air: 0.0, marche_haute: 0.5625, frottement: 0.0, cote: 1.0 };

/// Ce qu'un niveau a besoin de savoir du moteur : ses noms, ce qui est posé, et où l'on commence.
#[derive(Clone, Default)] pub struct Etude { pub noms: Vec<Noms>, pub depart: [f32; 3], pub angle: f32 }
pub struct Carte { pub nom: String, pub n: Niveau, pub arbre: Arc<Arbre>, pub depart: V, pub lacet: f64, pub porte: V, /** nom du modèle → son rang parmi les corps */ pub corps: HashMap<String, u16>, /** nom d'un bruit → son rang dans la scène */ pub sons: HashMap<String, u16>, pub styles: Vec<String> }
/// Ce que tous les niveaux partagent.
pub struct Fonds { pub pal: Palette, pub figures: Value, pub rangs: HashMap<String, u16>, page: Vec<u8>, modeles: HashMap<String, Arc<Pret>>, sons: HashMap<String, Arc<Vec<u8>>> }
pub struct Pret { pub forme: Forme, pub images_: Vec<(String, Vec<u8>)>, pub images: Vec<(usize, usize, f32)>, pub drapeaux: i32 }

pub fn fonds(p: &Paquets) -> Option<Fonds> {
    let pal = Palette::lire(p.lire("gfx/palette.lmp")?); let mut l: Vec<(String, Image, [i32; 2])> = lus::wad(p.lire("gfx.wad")?, &pal).into_iter().map(|(k, i)| (k, i, [0, 0])).collect();
    for s in ["s_explod", "s_light", "s_bubble"] { let Some(b) = p.lire(&format!("progs/{s}.spr")) else { continue }; let o = lus::O(b); let mut i = 36; for k in 0..o.i32(24) { if o.i32(i) != 0 { break; } let (x, y, w, h) = (o.i32(i + 4), o.i32(i + 8), o.i32(i + 12) as usize, o.i32(i + 16) as usize); l.push((format!("{s}{k}"), pal.image(w, h, o.part(i + 20, w * h).0, Some(255), false), [-x, y])); i += 20 + w * h; } }
    l.sort_by(|a, b| (b.1.h, &a.0).cmp(&(a.1.h, &b.0))); let large = 512; let (mut x, mut y, mut haut) = (0, 0, 0); let mut ou = vec![]; for (_, i, _) in &l { if x + i.l + 1 > large { x = 0; y += haut + 1; haut = 0; } ou.push((x, y)); x += i.l + 1; haut = haut.max(i.h); }
    let h = y + haut + 1; let mut page = Image { l: large, h, p: vec![[0; 4]; large * h] }; let (mut coupes, mut rangs) = (vec![], HashMap::new());
    for ((nom, i, o), (x, y)) in l.iter().zip(&ou) { for (k, c) in i.p.iter().enumerate() { page.p[(y + k / i.l) * large + x + k % i.l] = *c; } if nom == "conchars" { for c in 0..256 { rangs.insert(format!("c{c}"), coupes.len() as u16); coupes.push(json!([0, x + c % 16 * 8, y + c / 16 * 8, 8, 8, 0, 0])); } } else { rangs.insert(nom.clone(), coupes.len() as u16); coupes.push(json!([0, x, y, i.l, i.h, o[0], o[1]])); } }
    let figures = json!({"pages": ["ecran"], "figures": (0..coupes.len()).map(|i| [i]).collect::<Vec<_>>(), "coupes": coupes, "m": [U, U], "toile": [320, 240, 1]}); Some(Fonds { pal, figures, rangs, page: page.png(), modeles: HashMap::new(), sons: HashMap::new() })
}
fn nom_image(s: &str) -> String { format!("t {}", s.chars().filter(|c| !c.is_control()).collect::<String>()) }
/// Les images d'une texture : elle-même, ou toutes celles qui se suivent (+0, +1… puis +a, +b… une fois touchée).
fn suite(n: &Niveau, nom: &str, autre: bool) -> Option<Vec<String>> { let b = nom.strip_prefix('+')?.get(1..)?; let l: Vec<String> = (0..10u8).map(|k| format!("+{}{b}", (if autre { b'a' + k } else { b'0' + k }) as char)).take_while(|x| n.textures.iter().flatten().any(|t| &t.0 == x)).collect(); (!l.is_empty()).then_some(l) }

struct Lampes { l: Vec<Image>, x: usize, y: usize, haut: usize }
impl Lampes { fn place(&mut self, l: usize, h: usize) -> (usize, usize, usize) { const T: usize = 1024; if self.x + l > T { self.x = 0; self.y += self.haut; self.haut = 0; } if self.l.is_empty() || self.y + h > T * 2 { self.l.push(Image { l: T, h: T * 2, p: vec![[0, 0, 0, 255]; T * T * 2] }); self.x = 0; self.y = 0; self.haut = 0; } let r = (self.l.len() - 1, self.x, self.y); self.x += l; self.haut = self.haut.max(h); r } }

impl Fonds {
    /// Un modèle, préparé une seule fois pour tous les niveaux.
    fn modele(&mut self, p: &Paquets, nom: &str) -> Option<Arc<Pret>> {
        if let Some(m) = self.modeles.get(nom) { return Some(m.clone()); } let b = p.lire(nom)?; let court = nom.rsplit('/').next()?.split('.').next()?.to_string();
        let r = if nom.ends_with(".mdl") { let Modele { mut m, skins, images, drapeaux } = lus::modele(b, &self.pal)?; let images_: Vec<_> = skins.iter().enumerate().map(|(i, s)| (format!("m {court} {i}"), s.png())).collect(); m.peaux = images_.iter().map(|x| Peau { image: x.0.clone(), eclats: true, ..Default::default() }).collect(); Pret { forme: peint::modele(&m), images_, images, drapeaux } }
        else if nom.ends_with(".bsp") { let n = Niveau::lire(b, None)?; let mut m = peint::Modele::default(); let mut images_ = vec![]; let mut par: BTreeMap<usize, Vec<u32>> = BTreeMap::new();
            for f in &n.faces { let Some(Some(t)) = n.textures.get(f.texture) else { continue }; let s = m.poses.len() as u32; let nn = [f.n[0], f.n[2], -f.n[1]]; for c in f.coins.iter().rev() { let v = |k: usize| f.vs[k][0] * c[0] + f.vs[k][1] * c[1] + f.vs[k][2] * c[2] + f.vs[k][3]; m.poses.push((ici(*c).map(|x| x as f32), nn)); m.uv.push([v(0) / t.1 as f32, v(1) / t.2 as f32]); } let l = par.entry(f.texture).or_default(); for k in 1..f.coins.len() as u32 - 1 { l.extend([s, s + k, s + k + 1]); } }
            m.n = m.poses.len(); for (t, i) in par { let x = n.textures[t].as_ref()?; let image = format!("m {court} {}", m.peaux.len()); images_.push((image.clone(), self.pal.image(x.1, x.2, &x.3, None, true).png())); m.parts.push((i, m.peaux.len())); m.peaux.push(Peau { image, eclats: true, ..Default::default() }); } if m.n == 0 { return None; } Pret { forme: peint::modele(&m), images_, images: vec![(0, 1, 0.1)], drapeaux: 0 } }
        else { return None }; let r = Arc::new(r); self.modeles.insert(nom.into(), r.clone()); Some(r)
    }
    pub fn pret(&self, nom: &str) -> Option<&Arc<Pret>> { self.modeles.get(nom) }
    fn son(&mut self, p: &Paquets, nom: &str) -> Option<Arc<Vec<u8>>> { if let Some(s) = self.sons.get(nom) { return Some(s.clone()); } let s = Arc::new(lus::son(p.lire(&format!("sound/{nom}"))?)?); self.sons.insert(nom.into(), s.clone()); Some(s) }
    pub fn mot(&self, c: char) -> Option<u16> { self.rangs.get(&format!("c{}", c as u32)).copied() }
}
fn trainee(fl: i32) -> Value {
    let t = |debit: f32, vie: f32, taille: [f32; 2], c: [f32; 3], c1: [f32; 3], grav: f32, lueur: bool| json!({"debit": debit, "vie": vie, "taille": taille, "c0": [c[0], c[1], c[2], 0.8], "c1": [c1[0], c1[1], c1[2], 0.0], "gravite": grav, "hasard": 0.5, "lueur": lueur});
    if fl & 1 != 0 { t(5.0, 0.7, [0.09, 0.3], [0.9, 0.45, 0.12], [0.3, 0.3, 0.3], -0.6, false) } else if fl & 2 != 0 { t(4.0, 0.6, [0.07, 0.24], [0.45, 0.45, 0.45], [0.25, 0.25, 0.25], -0.6, false) } else if fl & 4 != 0 { t(6.0, 0.8, [0.05, 0.03], [0.5, 0.03, 0.02], [0.2, 0.0, 0.0], 6.0, false) } else if fl & 32 != 0 { t(3.0, 0.8, [0.05, 0.03], [0.45, 0.05, 0.02], [0.2, 0.0, 0.0], 6.0, false) }
    else if fl & 16 != 0 { t(4.0, 0.5, [0.05, 0.02], [0.5, 0.9, 0.2], [0.2, 0.5, 0.0], 0.0, true) } else if fl & 64 != 0 { t(4.0, 0.5, [0.06, 0.02], [1.0, 0.55, 0.1], [0.6, 0.1, 0.0], 0.0, true) } else if fl & 128 != 0 { t(5.0, 0.5, [0.07, 0.02], [0.7, 0.3, 1.0], [0.3, 0.0, 0.6], 0.0, true) } else { Value::Null }
}
/// L'arbre des plans : chaque suite plus loin que son père. `juge` dit ce que vaut un bout.
fn planter(l: &mut Vec<arbre::Noeud>, n: &Niveau, noeuds: &[lus::Noeud], tete: i32, juge: &dyn Fn(i32) -> i32) -> i32 {
    if tete < 0 { return juge(tete); } let q = noeuds[tete as usize]; let p = n.plans[q.plan]; let i = l.len(); l.push(arbre::Noeud { plan: [p[0] as f64, p[2] as f64, -(p[1] as f64), p[3] as f64 * U], devant: 0, derriere: 0 });
    let a = planter(l, n, noeuds, q.suites[0], juge); let b = planter(l, n, noeuds, q.suites[1], juge); if a < 0 && a == b { l.truncate(i); return a; } l[i].devant = a; l[i].derriere = b; i as i32
}
fn bouge(n: &Niveau) -> BTreeSet<usize> { n.entites.iter().skip(1).filter(|e| !e.get("classname").is_some_and(|c| c.starts_with("trigger_"))).filter_map(|e| e.get("model")?.strip_prefix('*')?.parse().ok()).filter(|k| *k > 0 && *k < n.blocs.len()).collect() }

pub fn scene(p: &Paquets, f: &mut Fonds, nom: &str, e: &Etude, titre: &str) -> Option<(Scene, Carte)> {
    let lit = p.lire(&format!("maps/{nom}.lit")).map(|b| b.to_vec()); let n = Niveau::lire(p.lire(&format!("maps/{nom}.bsp"))?, lit.as_deref())?; let nombre = |k: &str| n.monde(k).and_then(|s| s.split_whitespace().next()?.parse::<f32>().ok());
    let eau = nombre("wateralpha").or(nombre("_wateralpha")).unwrap_or(1.0).clamp(0.2, 1.0); let mut images: BTreeMap<String, Vec<u8>> = BTreeMap::new(); let mut regl: BTreeMap<String, Value> = BTreeMap::new(); let mut lampes = Lampes { l: vec![], x: 0, y: 0, haut: 0 };
    // --- les images
    let mut ciel = false; for t in n.textures.iter().flatten() { let (nom, l, h, d) = t; if *l > 2048 || *h > 2048 { continue; } if nom.starts_with("sky") { if !ciel { ciel = true; let m = l / 2; images.insert("ciel 0".into(), f.pal.image(*l, *h, d, None, false).coupe(m, 0, m, *h).png()); let mut i = f.pal.image(*l, *h, d, Some(0), false).coupe(0, 0, m, *h); let (mut s, mut k) = ([0u32; 3], 1); for c in i.p.iter().filter(|c| c[3] > 0) { for j in 0..3 { s[j] += c[j] as u32; } k += 1; } for c in i.p.iter_mut().filter(|c| c[3] == 0) { *c = [(s[0] / k) as u8, (s[1] / k) as u8, (s[2] / k) as u8, 0]; } images.insert("ciel 1".into(), i.png()); } continue; }
        images.insert(nom_image(nom), f.pal.image(*l, *h, d, nom.starts_with('{').then_some(255), !nom.starts_with(['*', '{'])).png()); if nom.starts_with('+') { let autre = nom.as_bytes().get(1).is_some_and(|c| c.is_ascii_alphabetic()); if let Some(s) = suite(&n, nom, autre) { if s.len() > 1 { regl.insert(nom_image(nom), json!({"suite": s.iter().map(|x| nom_image(x)).collect::<Vec<_>>(), "periode": 0.2})); } } } }
    // --- les murs
    let mut faces = |k: usize, touche: bool| -> Vec<Face> { let b = &n.blocs[k]; n.faces[b.faces.0..(b.faces.0 + b.faces.1).min(n.faces.len())].iter().filter_map(|q| {
        let (t, l, h, _) = n.textures.get(q.texture)?.as_ref()?; let v = |c: &[f32; 3], k: usize| q.vs[k][0] * c[0] + q.vs[k][1] * c[1] + q.vs[k][2] * c[2] + q.vs[k][3]; let est_ciel = t.starts_with("sky"); let liquide = t.starts_with('*'); let mut peau = Peau { image: if est_ciel { String::new() } else { nom_image(t) }, ciel: est_ciel, onde: liquide, double: liquide, trous: t.starts_with('{'), eclats: !t.starts_with(['*', '{']), alpha: if liquide && !t.contains("lava") && !t.contains("tele") { eau } else { 1.0 }, lampes: String::new() };
        if touche { if let Some(s) = suite(&n, t, true) { peau.image = nom_image(&s[0]); } } let (mut o, mut ecart, mut ou) = ([0i32; 2], 0.0, [0usize; 2]); let mut st = [0u16; 4];
        if !est_ciel && !liquide { let (a, t) = Niveau::cadre(q); let ns = q.styles.iter().take_while(|s| **s != 255).count(); let ns = if q.lum < 0 { 0 } else { ns }; let (i, x, y) = if t[0] * ns.max(1) > 1024 { return None } else { lampes.place(t[0] * ns.max(1), t[1]) }; for s in 0..ns { st[s] = h_lampe(q.styles[s]); for j in 0..t[0] * t[1] { let c = n.lumieres.get(q.lum as usize + s * t[0] * t[1] + j).copied().unwrap_or([0; 3]); lampes.l[i].p[(y + j / t[0]) * 1024 + x + s * t[0] + j % t[0]] = [c[0], c[1], c[2], 255]; } } o = a; ou = [x, y]; ecart = t[0] as f32 / 1024.0; peau.lampes = format!("lampes {i}"); }
        let coins = q.coins.iter().rev().map(|c| { let (s, t) = (v(c, 0), v(c, 1)); (ici(*c).map(|x| x as f32), [s / *l as f32, t / *h as f32], [(ou[0] as f32 + s / 16.0 - o[0] as f32 + 0.5) / 1024.0, (ou[1] as f32 + t / 16.0 - o[1] as f32 + 0.5) / 2048.0]) }).collect(); Some(Face { coins, n: [q.n[0], q.n[2], -q.n[1]], peau, ecart, lampes: st }) }).collect() };
    let mut formes: BTreeMap<String, Forme> = BTreeMap::new(); let mut inst = vec![]; for (i, x) in peint::murs(&faces(0, false), 16.0).into_iter().enumerate() { let k = format!("murs {i}"); inst.push(json!({"f": k})); formes.insert(k, x); }
    let fixes: BTreeMap<usize, V> = e.noms.iter().flat_map(|x| &x.fixes).filter_map(|x| Some((x.modele.strip_prefix('*')?.parse().ok()?, ici(x.p)))).collect(); let mobiles = bouge(&n);
    for k in &mobiles { let a = faces(*k, false); let deux = a.iter().any(|x| x.peau.image.strip_prefix("t ").is_some_and(|t| suite(&n, t, true).is_some_and(|s| nom_image(&s[0]) != x.peau.image))); if let Some(p) = fixes.get(k) { for (i, x) in peint::murs(&a, 0.0).into_iter().enumerate() { let c = format!("bloc {k} {i}"); inst.push(json!({"f": c, "p": p})); formes.insert(c, x); } continue; }
        for (v, l) in [(0, Some(a)), (1, deux.then(|| faces(*k, true)))] { for (i, x) in peint::murs(&l.unwrap_or_default(), 0.0).into_iter().enumerate() { let c = format!("bloc {k} {v} {i}"); inst.push(json!({"f": c, "m": {"genre": "place", "h": h_bloc(*k), "si": if deux { 5 } else { 1 }, "vaut": 1 + 4 * v}})); formes.insert(c, x); } } }
    // la dernière page de lumières ne garde que ce qui sert
    let bas = lampes.y + lampes.haut; let pages = lampes.l.len(); for (i, mut x) in lampes.l.into_iter().enumerate() { if i + 1 == pages { for c in &mut x.p[bas * 1024..] { *c = [0, 0, 0, 255]; } } images.insert(format!("lampes {i}"), x.png()); }
    // --- où l'on marche
    let mut a = Arbre { origine: 24.0 * U, ..Default::default() }; let plein = |c: i32| if c == -2 { PLEIN } else { VIDE }; let liquide = |c: i32| if (-5..=-3).contains(&c) { c } else { VIDE }; let feuille = |c: i32| liquide(n.feuilles.get((-1 - c) as usize).map_or(VIDE, |f| f.contenu));
    let mut vol = |k: usize, h: u16| { let b = &n.blocs[k]; let corps = planter(&mut a.noeuds, &n, &n.clips, b.tetes[1], &plein); let point = planter(&mut a.noeuds, &n, &n.noeuds, b.tetes[0], &feuille); let (lo, hi) = (b.mins, b.maxs); let m = 2.0; let (x, y) = (ici([lo[0] - 16.0 - m, hi[1] + 16.0 + m, lo[2] - 32.0 - m]), ici([hi[0] + 16.0 + m, lo[1] - 16.0 - m, hi[2] + 24.0 + m])); a.volumes.push(Volume { corps, point, h, a: x, b: y }); };
    vol(0, 0); for k in &mobiles { if !fixes.contains_key(k) { vol(*k, h_bloc(*k)); } } let arbre = Arc::new(a);
    // --- les modèles, les bruits
    let mut corps = HashMap::new(); let mut lc = vec![]; let noms: BTreeSet<&String> = e.noms.iter().flat_map(|x| &x.modeles).filter(|m| !m.starts_with('*') && **m != format!("maps/{nom}.bsp")).collect(); for m in noms { let Some(q) = f.modele(p, m) else { continue }; corps.insert(m.clone(), lc.len() as u16); let c = format!("corps {}", m.rsplit('/').next()?); let mut v = json!({"f": c}); if q.drapeaux & 8 != 0 { v["tourne"] = json!(true); } let t = trainee(q.drapeaux); if !t.is_null() { v["trainee"] = t; } if q.drapeaux & 1 != 0 { v["lumiere"] = json!([1.0, 0.6, 0.25, 6.0]); } lc.push(v); formes.insert(c, q.forme.clone()); for (k, b) in &q.images_ { images.insert(k.clone(), b.clone()); } }
    let mut sons: BTreeMap<String, Vec<u8>> = BTreeMap::new(); let mut voulus: BTreeSet<String> = e.noms.iter().flat_map(|x| x.sons.iter().chain(x.ambiances.iter().map(|a| &a.0))).cloned().collect(); for s in ["weapons/tink1.wav", "weapons/ric1.wav", "weapons/ric2.wav", "weapons/ric3.wav", "weapons/r_exp3.wav", "wizard/hit.wav", "hknight/hit.wav"] { voulus.insert(s.into()); } for s in voulus { if let Some(b) = f.son(p, &s) { sons.insert(s, b.to_vec()); } } let rs = sons.keys().enumerate().map(|(i, k)| (k.clone(), i as u16)).collect();
    // --- le départ, et la porte juste derrière
    let r = REGLAGES; let mut la = lacet(e.angle as f64); let mut d = ici(e.depart); d[1] -= 24.0 * U; d[1] -= 20.0 * arbre.place(&r, d, [0.0, -20.0, 0.0]); if let Some((q, l)) = au_sec(&arbre, &r, d, la) { d = q; la = l; } let dos = [la.sin(), 0.0, -la.cos()]; let cote = [la.cos(), 0.0, la.sin()]; let mut porte = d;
    for k in 1..=20 { let q = [d[0] + dos[0] * k as f64 * 0.125, d[1], d[2] + dos[2] * k as f64 * 0.125]; let h = [q[0], q[1] + 0.1, q[2]]; let bon = |v: [f64; 3], l: f64| arbre.place(&r, h, [v[0] * l, v[1] * l, v[2] * l]) > 0.99; if !(bon(dos, 0.2) && bon(cote, 1.0) && bon(cote, -1.0) && bon([0.0, 1.0, 0.0], 1.0) && !bon([0.0, -1.0, 0.0], 0.4)) { break; } porte = q; }
    // --- le reste
    let styles: Vec<String> = e.noms.first().map(|x| x.styles.clone()).unwrap_or_default(); let motifs: Vec<Value> = styles.iter().take(32).enumerate().map(|(i, s)| json!([h_lampe(i as u8), if s.is_empty() { vec![force(b'm')] } else { s.bytes().map(force).collect() }, 0.1])).collect(); let horloges: Vec<Value> = styles.iter().enumerate().skip(32).map(|(i, s)| json!([h_lampe(i as u8), force(s.bytes().next().unwrap_or(b'm'))])).collect();
    let mut vus = BTreeSet::new(); let mut poses = vec![]; for x in e.noms.iter().flat_map(|x| &x.fixes) { let Some(c) = corps.get(&x.modele) else { continue }; if !vus.insert(format!("{:?}{}", x.p, x.modele)) { continue; } let q = f.pret(&x.modele)?; let (de, nb, dt) = q.images.get(x.image as usize).copied().unwrap_or((0, 1, 0.1)); let l = n.eclaire(x.p, &|s| if s < 32 { 1.0 } else { 0.0 }); let feu = x.modele.contains("flame"); poses.push(json!({"f": c, "p": ici(x.p), "a": [x.angles[1], x.angles[0], x.angles[2]], "pose": de, "n": nb, "periode": dt.max(0.05), "peau": x.peau, "lum": if feu { [255.0; 3] } else { l.map(|v| v.min(255.0)) }})); }
    let mut va = BTreeSet::new(); let sources: Vec<Value> = e.noms.iter().flat_map(|x| &x.ambiances).filter(|a| va.insert(format!("{:?}", a))).filter(|a| sons.contains_key(&a.0)).map(|(s, q, v, att)| json!({"son": s, "p": ici(*q), "h": 0, "volume": v, "portee": (1000.0 / att.max(0.3) as f64 / 64.0 * U * 64.0).min(60.0)})).take(500).collect();
    let brume: Vec<f32> = n.monde("fog").map(|s| s.split_whitespace().filter_map(|x| x.parse().ok()).collect()).unwrap_or_default(); let mut decor = json!({"instances": inst, "corps": lc, "poses": poses, "sources": sources, "motifs": motifs, "horloges": horloges, "brouillard": {"debut": 900.0, "fin": 1000.0}, "ciel": {}}); if ciel { decor["ciel"] = json!({"nuages": ["ciel 0", "ciel 1"]}); } if brume.len() == 4 { decor["voilage"] = json!([brume[1], brume[2], brume[3], brume[0] * 0.5]); }
    images.insert("ecran".into(), f.page.clone()); regl.insert("ecran".into(), json!({"net": true, "page": true})); for i in 0..pages { regl.insert(format!("lampes {i}"), json!({"page": true})); }
    let yaw = (la.to_degrees() + 180.0).rem_euclid(360.0); let c = Carte { nom: nom.into(), arbre: arbre.clone(), depart: d, lacet: la, porte, corps, sons: rs, styles, n }; let _ = (unite as fn(V3) -> V3, None::<Etat>);
    Some((Scene { nom: titre.into(), formes, images, sons, decor, arbre: Some(arbre), reglages: r.clone(), depart: d, portes: ["seul", "ensemble", "duel"].map(|id| Porte { id, p: porte, yaw }).to_vec(), voyageur: "", commandes: json!([{"id": "agir", "nom": "Tirer"}]), reglages_images: regl, figures: Some(f.figures.clone()),
        // le corps de Tic : la petite bête du kit, avec le saut et la pesanteur d'ici
        tic: nexus_scene::tic::Etre { r: Reglages { marche: 3.4, course: 3.4, largeur: 0.5, hauteur: 0.7, oeil: 0.5, ..r }, ..Default::default() },
        plus: json!({"jeu": true, "vise": true, "balance": {"oeil": 0.05, "periode": 0.6, "main": [0.0, 1.0]}}), ..Default::default() }, c))
}

/// Un départ les pieds dans l'eau (ou dans le vide) : la porte se met sur la berge la plus proche, tournée vers ce qui se voit le plus loin.
fn au_sec(a: &Arbre, r: &nexus_scene::pas::Reglages, d: [f64; 3], la: f64) -> Option<([f64; 3], f64)> {
    let mouille = |q: [f64; 3]| a.liquide(r, &|_| (0.0, 0.0), [q[0], q[1] + 0.2, q[2]]) != VIDE; if !mouille(d) { return None; }
    let mut mieux: Option<(f64, [f64; 3], f64)> = None;
    for k in 0..24 { for i in 1..=32 { let (g, l) = (k as f64 * std::f64::consts::TAU / 24.0, i as f64 * 0.5); let v = [g.sin() * l, 0.0, -g.cos() * l];
        for haut in [0.6, 1.5, 3.0] { let h = [d[0], d[1] + haut, d[2]]; if a.place(r, d, [0.0, haut, 0.0]) < 0.99 || a.place(r, h, v) < 0.99 { continue; }
            let mut q = [h[0] + v[0], h[1], h[2] + v[2]]; let bas = a.place(r, q, [0.0, -6.0, 0.0]); if bas > 0.99 { continue; } q[1] -= 6.0 * bas; if mouille(q) { continue; }
            let c = [q[0], q[1] + 0.1, q[2]]; if a.place(r, c, [0.0, 1.0, 0.0]) < 0.99 || (0..8).any(|j| { let g = j as f64 * std::f64::consts::FRAC_PI_4; a.place(r, c, [g.sin(), 0.0, g.cos()]) < 0.99 }) { continue; }
            for j in 0..16 { let g = la + j as f64 * std::f64::consts::PI / 8.0; let loin = 20.0 * a.place(r, c, [-g.sin() * 20.0, 0.0, g.cos() * 20.0]); let n = loin - 0.6 * l; if mieux.as_ref().is_none_or(|m| n > m.0) { mieux = Some((n, q, g)); } } } } }
    mieux.map(|(_, q, g)| (q, g))
}
