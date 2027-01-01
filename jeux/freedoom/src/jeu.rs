//! L'univers : chaque visiteur a sa partie (porte « seul ») ou rejoint celle de tous (porte « ensemble »). Le moteur décide de tout ; ici on traduit, et on lui dit où marchent les joueurs.
use crate::{moteur::{Etat, Joueur, Moteur, Ordre, F}, niveau::{self, h_lumiere, h_plafond, h_sol, lacet, Fonds, Niveau, U, UH}};
use nexus_scene::{pas::{self, Boite, Commande, Corps}, serveur::{Envoi, Figure, Place, Scene, Univers}, tic::Vu};
use serde_json::{json, Value};
use std::{collections::HashMap, f64::consts::FRAC_PI_2, sync::Arc};

const TIC: f64 = 1.0 / 35.0;
/// Parties ouvertes à la fois, et parties gardées sur le disque.
const PARTIES: usize = 16; const GARDEES: usize = 1000;
pub struct Options { pub pont: String, pub wad: String, pub parties: String, pub difficulte: u8, pub carte: u8, /** le niveau qui sert de couloir */ pub couloir: u8, pub triche: u8 }

/// Une horloge telle que le joueur la connaît : (place, depuis, vitesse).
#[derive(Clone, Copy, Default, PartialEq)] struct Montre { x: f64, t: f64, v: f64 }
impl Montre { fn a(&self, t: f64) -> f64 { self.x + self.v * (t - self.t) } }
struct Partie { moteur: Moteur, etat: Etat, niveau: usize, compte: u16, places: [Option<u16>; 4], montres: HashMap<u16, Montre>, suivant: f64, version: u64, heure: f64, solides: Vec<(u16, Boite)>, seul: bool, repos: f64, garde: f64, fini: f64, cotes: Vec<(u16, u8, String)>, sols: Vec<u16>, /** Un seul niveau à traverser ; fini, plus rien n’y bouge et la porte de sortie s’ouvre. */ couloir: bool, sorti: bool }
struct Visiteur { cle: String, place: Option<usize>, attend: bool, corps: Corps, precedent: [f64; 3], but: [i32; 3], but_y: f64, dernier: Commande, tire: bool, sert: bool, choix: u8, remis: Option<(Corps, bool)>, figures: Vec<Figure>, dit: HashMap<&'static str, String>, regard: Option<f32>, id: u16, recul: f64, immobile: bool }
pub struct Jeu { o: Options, scenes: Vec<Option<Scene>>, niveaux: Vec<Arc<Niveau>>, fonds: Fonds, noms: crate::moteur::Noms, rang_image: HashMap<(u16, u8), u16>, parties: HashMap<String, Partie>, visiteurs: HashMap<u16, Visiteur>, /** Tic : la partie où il est, et où. */ chez: String, lui: Option<Vu> }

fn fx(x: f64) -> i32 { (x / U * F).round() as i32 }
fn fy(y: f64) -> i32 { (y / UH * F).round() as i32 }
fn mx(x: i32) -> f64 { x as f64 / F * U }
fn my(y: i32) -> f64 { y as f64 / F * UH }
fn angle(lacet: f32) -> u32 { let a = (-(lacet as f64) - FRAC_PI_2) / std::f64::consts::TAU; ((a.rem_euclid(1.0) * 4294967296.0) as u64 & 0xFFFFFFFF) as u32 }
fn radians(a: u32) -> f64 { a as f64 / 4294967296.0 * std::f64::consts::TAU }

impl Jeu {
    pub fn new(o: Options, w: &crate::wad::Wad) -> Result<Self, String> {
        let m = Moteur::lancer(&o.pont, &o.wad, &format!("{}/.essai", o.parties))?; let noms = m.noms.clone(); let fonds = niveau::fonds(w, &noms.sprites, &noms.sons); let (mut scenes, mut niveaux) = (vec![], vec![]);
        for k in 1..=9 { let (s, n) = niveau::scene(w, &fonds, &format!("E1M{k}"), "Outpost Freedoom", 1).ok_or(format!("E1M{k} illisible"))?; scenes.push(Some(s)); niveaux.push(Arc::new(n)); }
        let mut rang_image = HashMap::new(); for (i, s) in noms.sprites.iter().enumerate() { for v in 0..29u8 { if let Some(r) = fonds.rangs.get(&format!("{s}{}", (b'A' + v) as char)) { rang_image.insert((i as u16, v), *r); } } }
        Ok(Jeu { o, scenes, niveaux, fonds, noms, rang_image, parties: HashMap::new(), visiteurs: HashMap::new(), chez: String::new(), lui: None })
    }
    fn ouvrir(&mut self, cle: &str, seul: bool, couloir: bool) -> Result<(), String> {
        if self.parties.contains_key(cle) { return Ok(()); }
        if self.parties.len() >= PARTIES { let v = self.parties.iter().filter(|(k, p)| p.places.iter().all(|x| x.is_none()) && !self.visiteurs.values().any(|v| v.cle == **k)).map(|(k, _)| k.clone()).next().ok_or("trop de parties en cours")?; self.parties.remove(&v); }
        if seul { self.ranger(); }
        let mut m = Moteur::lancer(&self.o.pont, &self.o.wad, &format!("{}/{cle}", self.o.parties))?; let mut e = if seul { m.reprendre()? } else { Etat::default() }; if !e.ok || e.episode != 1 { e = m.commencer(self.o.difficulte, 1, if couloir { self.o.couloir } else { self.o.carte }, !seul)?; } if !seul { e = m.quitter(0)?; }
        let mut p = Partie { moteur: m, etat: e, niveau: 0, compte: 0, places: [None; 4], montres: HashMap::new(), suivant: 0.0, version: 1, heure: 0.0, solides: vec![], seul, repos: 0.0, garde: 0.0, fini: 0.0, cotes: vec![], sols: vec![], couloir, sorti: false }; self.neuf(&mut p); self.parties.insert(cle.into(), p); Ok(())
    }
    /// Mille parties gardées au plus (100 Ko chacune) : les plus anciennes s'en vont.
    fn ranger(&self) {
        let Ok(d) = std::fs::read_dir(&self.o.parties) else { return }; let mut l: Vec<_> = d.flatten().filter(|x| { let n = x.file_name(); let n = n.to_string_lossy(); n.len() == 64 && n.bytes().all(|c| c.is_ascii_hexdigit()) && !self.parties.contains_key(n.as_ref()) }).filter_map(|x| Some((x.metadata().ok()?.modified().ok()?, x.path()))).collect();
        if l.len() < GARDEES { return; } l.sort(); for (_, x) in &l[..l.len() - GARDEES + 1] { let _ = std::fs::remove_dir_all(x); }
    }
    /// Le moteur a chargé un niveau : les horloges repartent de ce qu'il dit.
    fn neuf(&self, p: &mut Partie) { p.niveau = (p.etat.carte as usize).clamp(1, 9) - 1; p.compte = p.etat.niveau; p.montres.clear(); p.cotes.clear(); let n = &self.niveaux[p.niveau]; p.sols = p.etat.secteurs.iter().map(|s| s.3).collect(); let mut h = vec![]; self.montres(p, n, 0.0, true, &mut h); }
    /// Ce qui a bougé depuis le dernier pas : une horloge ne se redit que si son allure change.
    fn montres(&self, p: &mut Partie, n: &Niveau, t: f64, saut: bool, h: &mut Vec<Value>) {
        let mut mettre = |k: u16, x: f64, bouge: bool| { let m = p.montres.get(&k).copied().unwrap_or(Montre { x: if k % 3 == 0 && (k as usize) <= n.secteurs.len() * 3 { n.secteurs[k as usize / 3 - 1][2] as f64 / 255.0 } else { 0.0 }, t: 0.0, v: 0.0 }); if (m.a(t) - x).abs() < 1e-7 && (bouge || m.v == 0.0) { return; } let avant = m.a(t - TIC); let v = if bouge && !saut && (x - avant).abs() > 1e-7 { (x - avant) / TIC } else { 0.0 }; let m = Montre { x, t, v }; p.montres.insert(k, m); h.push(json!([k, m.x, m.t, m.v])); };
        for (i, s) in p.etat.secteurs.iter().enumerate().take(n.secteurs.len()) { mettre(h_sol(i), my(s.0) - n.secteurs[i][0] as f64 * UH, true); mettre(h_plafond(i), my(s.1) - n.secteurs[i][1] as f64 * UH, true); mettre(h_lumiere(i), s.2 as f64 / 255.0, false); }
        // l'image d'un mur ou d'un sol qui change : une de ses copies s'éteint, l'autre s'allume
        if p.cotes != p.etat.cotes || saut { let mut voulu: HashMap<u16, f64> = HashMap::new(); for ((c, q, nom), k) in &n.variantes { let ici = p.etat.cotes.iter().find(|x| x.0 as usize == *c && x.1 == *q); if let Some(x) = ici { voulu.insert(*k, (x.2 == *nom) as u8 as f64); } else if p.cotes.iter().any(|x| x.0 as usize == *c && x.1 == *q) { voulu.insert(*k, -1.0); } }
            for ((c, q, nom), k) in &n.variantes { if voulu.get(k) == Some(&-1.0) { let l = p.cotes.iter().find(|x| x.0 as usize == *c && x.1 == *q).unwrap(); voulu.insert(*k, (l.2 != *nom) as u8 as f64); } }
            for (k, x) in voulu { let m = Montre { x, t, v: 0.0 }; p.montres.insert(k, m); h.push(json!([k, x, t, 0.0])); } p.cotes = p.etat.cotes.clone(); }
        for (i, s) in p.etat.secteurs.iter().enumerate() { if p.sols.get(i) == Some(&s.3) && !saut { continue; } if let Some(x) = p.sols.get_mut(i) { *x = s.3; } let nom = self.noms.sols.get(s.3 as usize).cloned().unwrap_or_default(); if saut && n.sol0.get(i) == Some(&nom) { continue; } for ((k, f), c) in &n.sols { if *k == i { let x = (*f == nom) as u8 as f64; p.montres.insert(*c, Montre { x, t, v: 0.0 }); h.push(json!([c, x, t, 0.0])); } } }
    }
    fn solides(&self, p: &mut Partie) {
        p.solides = p.etat.choses.iter().filter(|c| c.drapeaux & 1 != 0).map(|c| { let (x, z, r) = (mx(c.p[0]), -mx(c.p[1]), c.rayon as f64 * U); (c.id, Boite { a: [x - r, -1e4, z - r], b: [x + r, 1e4, z + r], h: 0, dir: [0.0; 3] }) }).collect();
    }
    fn figures(&self, p: &Partie, moi: u16) -> Vec<Figure> {
        p.etat.choses.iter().filter(|c| c.id != moi).filter_map(|c| { let f = *self.rang_image.get(&(c.image, c.vue))?; let s = p.etat.secteurs.get(c.secteur as usize)?;
            // le bas de l'image ne s'enfonce pas dans le sol
            let coupe = &self.fonds.figures["coupes"]; let k = self.fonds.figures["figures"][f as usize][0].as_i64()?; let k = if k < 0 { -k - 1 } else { k }; let (h, oy) = (coupe[k as usize][4].as_f64()?, coupe[k as usize][6].as_f64()?); let (z, sol) = (my(c.p[2]), my(s.0)); let bas = z + (oy - h) * UH; let y = if bas < sol && h - oy < 16.0 { z + sol - bas } else { z };
            let l = lacet(radians(c.angle)).rem_euclid(std::f64::consts::TAU) / std::f64::consts::TAU * 256.0;
            Some(Figure { id: c.id, f, p: [mx(c.p[0]) as f32, y as f32, -mx(c.p[1]) as f32], lacet: l.round() as i32 as u8, lum: if c.drapeaux & 4 != 0 { 255 } else { s.2.clamp(0, 255) as u8 }, drapeaux: c.drapeaux & 3 | (c.drapeaux & 24) >> 1, demi: (c.rayon * 4).min(255) as u8 }) }).collect()
    }
    /// Ceux qui ne font que regarder par la porte le voient aussi, même quand la partie attend quelqu'un.
    fn devant(&mut self, c: &str, t: f64) {
        let Some(p) = self.parties.get(c) else { return }; let lui = self.bete(p, t); let mut change = false;
        for v in self.visiteurs.values_mut().filter(|v| v.place.is_none() && v.cle == c) { let n = v.figures.len(); v.figures.retain(|f| f.id != u16::MAX); change |= n != v.figures.len() || lui.is_some(); v.figures.extend(lui); }
        if change { self.parties.get_mut(c).unwrap().version += 1; }
    }
    /// Tic, dessiné comme les bêtes d'ici, dans la lumière de ce qui est le plus près de lui.
    fn bete(&self, p: &Partie, t: f64) -> Option<Figure> {
        let v = self.lui?; let vue = if v.geste == 1 { [b'B', b'A', b'C', b'A'][(t * 7.0) as usize % 4] } else { b'A' } as char; let f = *self.fonds.rangs.get(&format!("{}{vue}", crate::bete::NOM))?; let c = p.etat.choses.iter().min_by(|a, b| { let d = |c: &crate::moteur::Chose| (mx(c.p[0]) - v.p[0]).hypot(-mx(c.p[1]) - v.p[2]); d(a).total_cmp(&d(b)) }); let lum = c.and_then(|c| p.etat.secteurs.get(c.secteur as usize)).map_or(200, |s| s.2.clamp(190, 255) as u8) /* jamais perdu dans le noir */;
        Some(Figure { id: u16::MAX, f, p: v.p.map(|x| x as f32), lacet: ((v.lacet as f64).rem_euclid(std::f64::consts::TAU) / std::f64::consts::TAU * 256.0).round() as i32 as u8, lum, drapeaux: 0, demi: (crate::bete::LARGE * 2.0) as u8 })
    }
    fn image(&self, n: &str) -> Option<u16> { self.fonds.rangs.get(n).copied() }

    // --- ce qui se pose sur l'écran -------------------------------------------------------------------------------------------
    fn nombre(&self, l: &mut Vec<Value>, police: &str, x: i32, y: i32, n: i32, large: i32) { for (i, c) in n.max(0).to_string().chars().rev().enumerate() { if let Some(f) = self.image(&format!("{police}{c}")) { l.push(json!([f, x - large * (i as i32 + 1), y])); } } }
    fn mot(&self, l: &mut Vec<Value>, s: &str, x: i32, y: i32, milieu: bool) { let g = |c: char| self.image(&format!("STCFN{:03}", c as u32)); let large = |f: u16| self.fonds.figures["coupes"][self.fonds.figures["figures"][f as usize][0].as_u64().unwrap() as usize][3].as_i64().unwrap() as i32; let t: i32 = s.chars().map(|c| g(c).map_or(4, large)).sum(); let mut x = if milieu { x - t / 2 } else { x }; for c in s.chars() { match g(c) { Some(f) => { l.push(json!([f, x, y])); x += large(f); } None => x += 4 } } }
    fn main(&self, j: &Joueur, lum: f64) -> Value {
        let mut l = vec![]; let mut leve = true; for (k, m) in j.main.iter().enumerate() { let Some((s, v, x, y)) = m else { continue }; let Some(f) = self.rang_image.get(&(*s, (*v & 0x7FFF) as u8)) else { continue }; let (x, y) = (*x as f64 / F, *y as f64 / F); if k == 0 { leve = (y - 32.0).abs() > 1.5; } l.push(json!([f, if leve { x } else { 0.0 }, if leve { y - 16.0 } else { 16.0 }, if *v & 0x8000 != 0 { 1.0 } else { lum }, if j.pouvoirs & 4 != 0 { 0.35 } else { 1.0 }])); }
        json!({"balance": !leve, "l": l})
    }
    fn barre(&self, j: &Joueur, seul: bool) -> Value {
        let mut l = vec![]; let mut p = |n: &str, x: i32, y: i32| if let Some(f) = self.image(n) { l.push(json!([f, x, y])); };
        p("STBAR", 0, 168); p("STARMS", 104, 168); p("STTPRCNT", 90, 171); p("STTPRCNT", 221, 171);
        for i in 0..6 { p(&format!("ST{}NUM{}", if j.armes >> (i + 1) & 1 != 0 { "YS" } else { "G" }, i + 2), 111 + (i % 3) * 12, 172 + (i / 3) * 10); }
        for (i, y) in [171, 181, 191].iter().enumerate() { let k = if j.cles >> (i + 3) & 1 != 0 { i + 3 } else if j.cles >> i & 1 != 0 { i } else { continue }; p(&format!("STKEYS{k}"), 239, *y); }
        let d = (4 - (j.vie.clamp(0, 100) as i32 * 5 / 101)).clamp(0, 4); let v = if j.visage != 255 && seul { let (d, k) = (j.visage / 8, j.visage % 8); if d >= 5 { if k == 0 { "STFGOD0".into() } else { "STFDEAD0".into() } } else { match k { 0..=2 => format!("STFST{d}{k}"), 3 => format!("STFTR{d}0"), 4 => format!("STFTL{d}0"), 5 => format!("STFOUCH{d}"), 6 => format!("STFEVL{d}"), _ => format!("STFKILL{d}") } } } else if j.mort { "STFDEAD0".into() } else { format!("STFST{d}1") }; p(&v, 143, 168);
        if let Some(m) = j.munitions.get(j.munition as usize) { self.nombre(&mut l, "STTNUM", 44, 171, m[0] as i32, 14); } self.nombre(&mut l, "STTNUM", 90, 171, j.vie as i32, 14); self.nombre(&mut l, "STTNUM", 221, 171, j.armure as i32, 14);
        for (i, y) in [(0, 173), (1, 179), (3, 185), (2, 191)] { self.nombre(&mut l, "STYSNUM", 288, y, j.munitions[i][0] as i32, 4); self.nombre(&mut l, "STYSNUM", 314, y, j.munitions[i][1] as i32, 4); } json!({"l": l})
    }
    fn bilan(&self, p: &Partie) -> Value {
        let mut l = vec![]; if let Some(f) = self.image("WIMAP0") { l.push(json!([f, 0, 0])); } if p.etat.mode == 2 { self.mot(&mut l, "FIN DE L'EPISODE", 160, 60, true); self.mot(&mut l, "TIRE POUR RECOMMENCER", 160, 150, true); return json!({"plein": true, "l": l}); }
        if let Some(f) = self.image(&format!("WILV0{}", p.etat.carte as i32 - 1)) { let c = &self.fonds.figures["coupes"][self.fonds.figures["figures"][f as usize][0].as_u64().unwrap() as usize]; l.push(json!([f, 160 - c[3].as_i64().unwrap() / 2, 10])); } self.mot(&mut l, "NIVEAU TERMINE", 160, 32, true);
        let j = p.etat.joueurs.iter().filter(|j| j.la); let mut n = [0u32; 3]; for x in j { for (n, b) in n.iter_mut().zip(x.bilan) { *n += b as u32; } } for (i, nom) in ["MONSTRES", "OBJETS", "SECRETS"].iter().enumerate() { let y = 66 + i as i32 * 22; self.mot(&mut l, nom, 80, y, false); let t = p.etat.totaux[i] as u32; self.mot(&mut l, &format!("{}%", if t == 0 { 100 } else { n[i] * 100 / t }), 200, y, false); }
        let s = p.etat.temps / 35; self.mot(&mut l, "TEMPS", 80, 136, false); self.mot(&mut l, &format!("{}:{:02}", s / 60, s % 60), 200, 136, false); self.mot(&mut l, "TIRE POUR CONTINUER", 160, 170, true); json!({"plein": true, "l": l})
    }
    /// Un mot seulement quand le jeu ne montre rien d'autre : une porte fermée à clé, un passage secret.
    fn avis(m: &str) -> Option<&'static str> { let m = m.to_lowercase(); if !m.contains("need") { return if m.contains("secret") { Some("UN SECRET !") } else { None }; } Some(if m.contains("blue") { "IL FAUT LA CLE BLEUE" } else if m.contains("red") { "IL FAUT LA CLE ROUGE" } else { "IL FAUT LA CLE JAUNE" }) }
    /// Ce qui a changé pour ce joueur : son arme, sa barre, un voile de couleur, s'il peut marcher.
    fn montrer(&self, qui: u16, p: &Partie, i: usize, v: &mut Visiteur, t: f64, e: &mut Vec<(u16, Value)>) {
        let j = &p.etat.joueurs[i]; let mut dire = |cle: &'static str, x: Value| { let s = x.to_string(); if v.dit.get(cle) != Some(&s) { v.dit.insert(cle, s); e.push((qui, x)); } };
        if p.etat.mode != 0 { dire("calques", json!({"t": "calques", "c": {"main": null, "barre": null, "avis": null, "ecran": self.bilan(p)}})); dire("voile", json!({"t": "voile", "c": [0, 0, 0, 0], "clair": 0})); dire("corps", json!({"t": "corps", "immobile": true, "oeil": 41.0 * UH})); v.immobile = true; return; }
        let s = p.etat.choses.iter().find(|c| c.id == j.id).map_or(0, |c| c.secteur as usize); let lum = p.etat.secteurs.get(s).map_or(1.0, |s| s.2 as f64 / 255.0);
        dire("calques", json!({"t": "calques", "c": {"ecran": null}})); dire("main", json!({"t": "calques", "c": {"main": self.main(j, lum)}})); dire("barre", json!({"t": "calques", "c": {"barre": self.barre(j, p.seul)}}));
        if let Some(m) = Self::avis(&j.mot) { let mut l = vec![]; self.mot(&mut l, m, 160, 24, true); e.push((qui, json!({"t": "calques", "c": {"avis": {"l": l, "fin": t + 3.0}}}))); }
        let mut dire = |cle: &'static str, x: Value| { let s = x.to_string(); if v.dit.get(cle) != Some(&s) { v.dit.insert(cle, s); e.push((qui, x)); } };
        let (mal, rage) = (j.mal as f64, if j.pouvoirs & 2 != 0 { (12.0 - j.rage as f64 / 64.0).max(0.0) * 8.0 } else { 0.0 }); let c = if mal.max(rage) > 0.0 { json!([1.0, 0.0, 0.0, ((mal.max(rage) + 7.0) / 8.0).floor().min(8.0) * 0.09]) } else if j.bien > 0 { json!([0.85, 0.73, 0.27, ((j.bien as f64 + 7.0) / 8.0).floor().min(4.0) * 0.1]) } else if j.pouvoirs & 8 != 0 { json!([0.0, 1.0, 0.0, 0.125]) } else if j.palette == 32 { json!([1.0, 1.0, 1.0, 0.35]) } else { json!([0, 0, 0, 0]) };
        dire("voile", json!({"t": "voile", "c": c, "clair": if j.palette > 0 { 1.0 } else { j.eclair as f64 * 0.0625 }})); v.immobile = j.mort; dire("corps", json!({"t": "corps", "immobile": j.mort, "oeil": if j.mort { ((j.oeil as f64 / F * UH) * 20.0).round() / 20.0 } else { 41.0 * UH }}));
    }
    fn ordre(&self, v: &mut Visiteur, p: &Partie, t: f64) -> Ordre {
        let j = &p.etat.joueurs[v.place.unwrap()]; let k = &v.dernier; let possede = |a: u8| j.armes >> (a - 1) & 1 != 0; let mut arme = 0; match v.choix { 0 => {} 11 | 12 => { let o = [1u8, 8, 2, 3, 4, 5, 6, 7]; let i = o.iter().position(|x| *x == j.arme + 1).unwrap_or(0) as i32; for n in 1..8 { let a = o[(i + if v.choix == 11 { n } else { -n }).rem_euclid(8) as usize]; let m = [None, Some(0), Some(1), Some(0), Some(3), Some(2), Some(2), None][a as usize - 1]; if possede(a) && m.is_none_or(|m: usize| j.munitions[m][0] > 0) { arme = a; break; } } } 1 if j.arme == 0 && possede(8) => arme = 8, a if a <= 8 && possede(a) => arme = a, _ => {} }
        let r = if k.vue > 0.0 { ((t - k.vue) / TIC).round().clamp(0.0, 14.0) as u8 } else { 0 }; v.recul = (t - k.vue).clamp(0.0, 0.4); v.but = [fx(v.corps.p[0]), fx(-v.corps.p[2]), fy(v.corps.p[1])]; v.but_y = v.corps.p[1]; v.precedent = v.corps.p;
        let o = Ordre { la: !v.attend, tire: v.tire, sert: v.sert || j.mort && v.tire, arme, avance: (k.avance as i32 * 50 / 127) as i8, cote: (k.cote as i32 * -40 / 127) as i8, recul: r, angle: angle(k.lacet), p: v.but }; v.tire = k.boutons & pas::AGIR != 0; v.sert = k.boutons & pas::SERVIR != 0; v.choix = 0; o
    }
    /// Un trente-cinquième de seconde de cette partie.
    fn avancer(&mut self, cle: &str, t: f64, e: &mut Envoi) -> Result<(), String> {
        let mut p = self.parties.remove(cle).unwrap(); let r = self.avancer_(&mut p, t, e); if r.is_ok() { self.parties.insert(cle.into(), p); if cle == self.chez { self.devant(cle, t); } } r
    }
    fn avancer_(&mut self, p: &mut Partie, t: f64, e: &mut Envoi) -> Result<(), String> {
        let mut ordres = [Ordre::default(); 4]; let mut vis: HashMap<u16, Visiteur> = HashMap::new(); for q in p.places.iter().flatten() { if let Some(v) = self.visiteurs.remove(q) { vis.insert(*q, v); } }
        for (q, v) in vis.iter_mut() { ordres[v.place.unwrap()] = self.ordre(v, p, t); let _ = q; }
        let r = self.moteur(p, &ordres, t, &mut vis, e); self.visiteurs.extend(vis); r
    }
    fn moteur(&self, p: &mut Partie, ordres: &[Ordre; 4], t: f64, vis: &mut HashMap<u16, Visiteur>, e: &mut Envoi) -> Result<(), String> {
        if p.sorti { return Ok(()); } let avant = p.etat.mode; let e2 = p.moteur.avancer(ordres)?; p.heure = t; p.version += 1;
        // un couloir s'arrête là : le niveau reste comme il était, vidé de ce qui mord, et l'on sort par la porte
        if p.couloir && e2.mode != 0 {
            p.sorti = true; p.etat.choses.retain(|c| c.drapeaux & 24 == 0); self.solides(p); let s = self.niveaux[p.niveau].sortie; let (nz, nx) = { let (s, c) = s.1.to_radians().sin_cos(); (c, -s) };
            for (q, v) in vis.iter_mut() { v.figures = self.figures(p, v.id); let mut l = vec![]; self.mot(&mut l, "LA SORTIE EST OUVERTE", 160, 24, true); e.un.push((*q, json!({"t": "calques", "c": {"avis": {"l": l, "fin": t + 5.0}}}))); e.un.push((*q, json!({"t": "voile", "c": [0, 0, 0, 0], "clair": 0})));
                // collé à l'interrupteur, il est déjà derrière le cadre : un pas en arrière
                let c = &mut v.corps; let d = (c.p[0] - s.0[0]) * nx + (c.p[2] - s.0[2]) * nz; if d.abs() < 1.5 && d < 0.6 { c.p[0] += nx * (0.6 - d); c.p[2] += nz * (0.6 - d); c.v = [0.0; 3]; v.remis = Some((c.clone(), false)); } }
            return Ok(());
        }
        p.etat = e2;
        // entre deux niveaux : un bouton, après une seconde, mène au suivant
        if p.etat.mode != 0 { if avant == 0 { p.fini = t; } if t - p.fini > 1.0 && ordres.iter().any(|o| o.la && (o.tire || o.sert)) { p.etat = p.moteur.suite()?; } }
        let nouveau = p.etat.niveau != p.compte && p.etat.mode == 0; let mut h = vec![]; if nouveau { self.neuf(p); } else if p.etat.mode == 0 { let n = self.niveaux[p.niveau].clone(); self.montres(p, &n, t, false, &mut h); }
        self.solides(p); if nouveau && p.seul { let _ = p.moteur.garder()?; }
        for (q, v) in vis.iter_mut() {
            let i = v.place.unwrap(); let j = &p.etat.joueurs[i]; v.figures = self.figures(p, j.id); if v.cle == self.chez { v.figures.extend(self.bete(p, t)); } if !h.is_empty() { e.un.push((*q, json!({"t": "e", "h": h}))); }
            // les bruits : les siens tout de suite et dans la tête, les autres là où ils naissent
            let s: Vec<Value> = p.etat.bruits.iter().filter_map(|b| { let n = self.fonds.noms_sons.get(b.son as usize).filter(|n| !n.is_empty())?; let k = self.fonds.sons.keys().position(|x| x == n)?; Some(if !b.ou || b.qui == j.id { json!([k, null, 0.8, 40, 0]) } else { json!([k, [mx(b.p[0]), my(b.p[2]) + 1.0, -mx(b.p[1])], 0.8, 37.5, t]) }) }).collect(); if !s.is_empty() { e.un.push((*q, json!({"t": "e", "s": s}))); }
            if nouveau { v.dit.clear(); let c = Corps { p: [mx(j.p[0]), my(j.p[2]), -mx(j.p[1])], sol: true, ..Default::default() }; v.regard = Some(lacet(radians(j.angle)) as f32); v.remis = Some((c.clone(), true)); v.corps = c; for x in self.tout(p) { e.un.push((*q, x)); } e.un.push((*q, json!({"t": "regard", "lacet": v.regard}))); }
            else if p.etat.mode == 0 && j.la && !j.mort && !v.attend {
                let mut c = v.corps.clone(); let mut change = false; let ici = [mx(j.p[0]), my(j.p[2]), -mx(j.p[1])];
                if j.saute || v.id != 0 && v.id != j.id { c = Corps { p: ici, sol: true, ..Default::default() }; change = true; v.regard = Some(lacet(radians(j.angle)) as f32); e.un.push((*q, json!({"t": "regard", "lacet": v.regard}))); }
                else {
                    // le moteur l'a retenu (un monstre, un mur qu'il voit autrement) : sa place fait foi
                    if (j.p[0] - v.but[0]).abs() > 900 || (j.p[1] - v.but[1]).abs() > 900 { c.p[0] = ici[0]; c.p[2] = ici[2]; for k in [0, 2] { let r = (ici[k] - v.precedent[k]) / TIC; if r.abs() < c.v[k].abs() * 0.5 { c.v[k] = 0.0; } } change = true; }
                    if (ici[1] - v.but_y).abs() > 6.0 * UH { c.p[1] = ici[1]; change = true; }
                    if j.coup != [0, 0] { c.v[0] += mx(j.coup[0]) / TIC; c.v[2] -= mx(j.coup[1]) / TIC; change = true; }
                }
                if change { v.corps = c.clone(); v.remis = Some((c, j.saute)); }
            }
            v.id = j.id; self.montrer(*q, p, i, v, t, &mut e.un);
        }
        if p.seul && t > p.garde && p.etat.mode == 0 && !p.etat.joueurs[0].mort { p.garde = t + 20.0; let s = p.moteur.garder()?; if !s.ok { p.garde = t + 2.0; } }
        Ok(())
    }
    /// Toutes les horloges, pour quelqu'un qui arrive ou un niveau qui recommence.
    fn tout(&self, p: &Partie) -> Vec<Value> { let mut l: Vec<Value> = p.montres.iter().map(|(k, m)| json!([k, m.x, m.t, m.v])).collect(); l.sort_by_key(|x| x[0].as_u64()); vec![json!({"t": "e", "zero": true, "h": l})] }
}

impl Univers for Jeu {
    fn lieux(&self) -> usize { self.scenes.len() }
    fn scene(&self) -> Scene { unreachable!("scene_de") }
    fn scene_de(&mut self, l: usize) -> Scene { self.scenes[l].take().unwrap() }
    fn tour(&mut self, t: f64, e: &mut Envoi) {
        let cles: Vec<String> = self.parties.keys().cloned().collect();
        for c in cles {
            let p = self.parties.get_mut(&c).unwrap(); let la = p.places.iter().flatten().any(|q| self.visiteurs.get(q).is_some_and(|v| !v.attend)); let regarde = self.visiteurs.values().any(|v| v.cle == c);
            // personne dedans : elle attend, telle quelle ; personne devant non plus depuis dix minutes : elle est gardée sur le disque
            if !la { p.suivant = t; if regarde && c == self.chez && t - p.heure > 0.05 { p.heure = t; self.devant(&c, t); } let p = self.parties.get_mut(&c).unwrap(); if regarde || p.repos == 0.0 { p.repos = t; } else if t - p.repos > if p.seul { 600.0 } else { 1800.0 } { self.parties.remove(&c); } continue; } p.repos = t; if t - p.suivant > 0.25 { p.suivant = t; }
            while self.parties.get(&c).is_some_and(|p| p.suivant <= t) { let p = self.parties.get_mut(&c).unwrap(); let s = p.suivant; p.suivant += TIC; let (places, seul) = (p.places, p.seul); if let Err(x) = self.avancer(&c, s, e) { eprintln!("partie {}… : {x}, elle reprend de sa sauvegarde", &c[..8.min(c.len())]);
                // le moteur est tombé : un autre reprend la dernière sauvegarde
                let couloir = self.parties.get(&c).is_some_and(|p| p.couloir); if self.ouvrir(&c, seul, couloir).is_ok() { let p = self.parties.get_mut(&c).unwrap(); p.places = places; p.suivant = t; if !seul { for (i, x) in places.iter().enumerate() { if x.is_some() { let _ = p.moteur.joindre(i); } } } p.compte = p.compte.wrapping_sub(1); } break; } }
        }
    }
    fn geste(&mut self, _: u16, _: &Corps, _: f64, _: &Value, _: &mut Envoi) {}
    fn etat(&self, _: f64) -> Vec<Value> { vec![] }
    fn vitesse(&self, _: u16) -> f64 { 0.0 }
    fn arrive(&mut self, qui: u16, visiteur: &str, porte: &str) {
        let couloir = matches!(porte, "couloir" | "sortie"); let (cle, seul) = if porte == "ensemble" { ("ensemble".to_string(), false) } else if visiteur.is_empty() { (format!("passant-{qui}"), true) } else if couloir { (visiteur.chars().rev().collect(), true) } else { (visiteur.to_string(), true) };
        if let Err(e) = self.ouvrir(&cle, seul, couloir) { eprintln!("partie : {e}"); }
        self.visiteurs.insert(qui, Visiteur { cle: cle.clone(), place: None, attend: false, corps: Corps::default(), precedent: [0.0; 3], but: [0; 3], but_y: 0.0, dernier: Commande::default(), tire: false, sert: false, choix: 0, remis: None, figures: self.parties.get(&cle).map_or(vec![], |p| self.figures(p, p.etat.joueurs[0].id)), dit: HashMap::new(), regard: None, id: 0, recul: 0.0, immobile: false });
    }
    fn parti(&mut self, qui: u16) { if let Some(v) = self.visiteurs.remove(&qui) { if v.cle.starts_with("passant-") { self.parties.remove(&v.cle); let _ = std::fs::remove_dir_all(format!("{}/{}", self.o.parties, v.cle)); } } }
    fn entre(&mut self, qui: u16, c: &mut Corps, la: f32, t: f64, e: &mut Envoi) {
        let Some(mut v) = self.visiteurs.remove(&qui) else { return }; let triche = self.o.triche;
        if let Some(p) = self.parties.get_mut(&v.cle) { if let Some(i) = (0..if p.seul { 1 } else { 4 }).find(|i| p.places[*i].is_none()) {
            p.places[i] = Some(qui); v.place = Some(i); v.attend = false; v.dernier = Commande { lacet: la, ..Default::default() }; v.dit.clear(); v.id = 0; v.tire = false; v.sert = p.etat.joueurs[i].mort; p.suivant = t;
            let r = (|| -> Result<(), String> { if !p.seul { p.moteur.joindre(i)?; } if triche != 0 { p.moteur.tricher(i, triche)?; } let s = { let n = &self.niveaux[p.niveau]; let d = |b: &[f64; 3]| (b[0] - c.p[0]).hypot(b[2] - c.p[2]); /* la place sûre est la porte par où il arrive */ let b = if p.couloir && d(&n.sortie.0) < d(&n.porte) { n.sortie.0 } else { n.porte }; p.moteur.poser(i, fx(c.p[0]), fx(-c.p[2]), angle(la), [fx(b[0]), fx(-b[2])])? }; let j = &s.joueurs[i]; if s.mode == 0 { c.p = [mx(j.p[0]), my(j.p[2]).max(c.p[1].min(my(j.p[2]) + 1.0)), -mx(j.p[1])]; } p.etat = Etat { bruits: vec![], ..s }; Ok(()) })(); if let Err(x) = r { eprintln!("entrée : {x}"); }
            v.corps = c.clone(); } }
        self.visiteurs.insert(qui, v); let _ = e;
    }
    fn sort(&mut self, qui: u16, _: f64, _: &mut Envoi) { if let Some(v) = self.visiteurs.get_mut(&qui) { if let (Some(i), Some(p)) = (v.place.take(), self.parties.get_mut(&v.cle)) { p.places[i] = None; let _ = if p.seul { p.moteur.garder() } else { p.moteur.quitter(i) }; } v.remis = None; v.dit.clear(); } }
    /// Dans un sens, il faut finir le niveau ; dans l'autre, l'atteindre suffit.
    fn ouverte(&self, qui: u16, porte: &str, _: &Corps) -> bool { porte != "sortie" || self.visiteurs.get(&qui).and_then(|v| self.parties.get(&v.cle)).is_some_and(|p| p.sorti) }
    /// Le prochain passage se rejoue depuis le début.
    fn franchie(&mut self, qui: u16, _: &str, _: f64, e: &mut Envoi) {
        let Some(cle) = self.visiteurs.get(&qui).map(|v| v.cle.clone()) else { return }; let Some(mut p) = self.parties.remove(&cle) else { return }; if !p.couloir { self.parties.insert(cle, p); return; }
        match p.moteur.commencer(self.o.difficulte, 1, self.o.couloir, false) { Ok(x) => { p.etat = x; p.sorti = false; p.version += 1; self.neuf(&mut p); self.solides(&mut p); let _ = p.moteur.garder(); let (figures, tout) = (self.figures(&p, p.etat.joueurs[0].id), self.tout(&p)); for (q, v) in self.visiteurs.iter_mut().filter(|(_, v)| v.cle == cle) { v.figures = figures.clone(); e.un.extend(tout.iter().map(|x| (*q, x.clone()))); } self.parties.insert(cle, p); } Err(x) => eprintln!("couloir : {x}") }
    }
    fn entrer(&self, porte: &str) -> &'static [&'static str] { if matches!(porte, "couloir" | "sortie") { &["couloir"] } else { &["simple", "tablette", "couloir"] } }
    fn lieu(&self, qui: u16) -> usize { self.visiteurs.get(&qui).and_then(|v| self.parties.get(&v.cle)).map_or(0, |p| p.niveau) }
    fn change(&mut self, qui: u16) { if let Some(v) = self.visiteurs.get_mut(&qui) { v.attend = v.place.is_some(); } }
    fn pret(&mut self, qui: u16) { if let Some(v) = self.visiteurs.get_mut(&qui) { v.attend = false; v.tire = false; v.sert = false; } }
    fn place(&self, qui: u16) -> Option<Place> { let v = self.visiteurs.get(&qui)?; v.place?; Some(Place { p: v.corps.p, lacet: v.regard.unwrap_or(v.dernier.lacet), ..Default::default() }) }
    fn etat_de(&self, qui: u16, _: f64) -> Vec<Value> { let Some(p) = self.visiteurs.get(&qui).and_then(|v| self.parties.get(&v.cle)) else { return vec![] }; self.tout(p) }
    fn marche(&mut self, qui: u16, c: &mut Corps, k: &Commande, s: &Scene, t: f64) {
        let Some(v) = self.visiteurs.get_mut(&qui) else { return }; v.dernier = *k; v.tire |= k.boutons & pas::AGIR != 0; v.sert |= k.boutons & pas::SERVIR != 0; if k.boutons >> 4 != 0 { v.choix = k.boutons >> 4; }
        let Some(p) = self.parties.get(&v.cle) else { return }; if v.immobile || v.place.is_none() { c.v = [0.0; 3]; v.corps = c.clone(); return; } let moi = p.etat.joueurs[v.place.unwrap()].id;
        let l: Vec<Boite> = p.solides.iter().filter(|x| x.0 != moi && (x.1.a[0] - c.p[0]).abs() < 4.0 && (x.1.a[2] - c.p[2]).abs() < 4.0).map(|x| x.1.clone()).collect();
        pas::pas_plan(c, k, &s.reglages, s.plan.as_ref().unwrap(), &l, &|h| p.montres.get(&h).map_or(0.0, |m| m.a(t))); v.corps = c.clone();
    }
    // --- Tic : dans une partie où quelqu'un joue, la même tant qu'elle dure ; sinon là où quelqu'un regarde. Il en suit les règles, le moteur ne le connaît pas ---
    fn tic_lieu(&mut self) -> usize {
        let rang = |k: &str, p: &Partie| if p.places.iter().any(|x| x.is_some()) { 0 } else if self.visiteurs.values().any(|v| v.cle == k) { 1 } else { 2 }; let ici = self.parties.get(&self.chez).map_or(3, |p| rang(&self.chez, p));
        if ici > 0 { if let Some((_, k)) = self.parties.iter().map(|(k, p)| ((rang(k, p), p.seul, k.as_str()), k)).filter(|x| x.0.0 < ici.min(2)).min().map(|(r, k)| (r.0, k.clone())) { self.chez = k; } } self.parties.get(&self.chez).map_or(0, |p| p.niveau)
    }
    /// Dans un couloir, on finit le niveau : on ne s'en échappe pas.
    fn faille(&self, qui: u16, _: &Corps) -> bool { self.visiteurs.get(&qui).is_some_and(|v| !v.immobile && v.place.is_some() && self.parties.get(&v.cle).is_some_and(|p| !p.couloir)) }
    fn essai(&mut self, qui: u16, c: &mut Corps, k: &Commande, s: &Scene, t: f64) {
        let Some(p) = self.visiteurs.get(&qui).and_then(|v| self.parties.get(&v.cle)) else { return }; pas::pas_plan(c, k, &s.reglages, s.plan.as_ref().unwrap(), &[], &|h| p.montres.get(&h).map_or(0.0, |m| m.a(t)));
    }
    fn ensemble(&self, a: u16, b: u16) -> bool { match (self.visiteurs.get(&a), self.visiteurs.get(&b)) { (Some(a), Some(b)) => a.cle == b.cle, _ => false } }
    fn tic_voit(&self, qui: u16) -> bool { self.visiteurs.get(&qui).is_some_and(|v| v.cle == self.chez) }
    fn tic_marche(&mut self, c: &mut Corps, k: &Commande, r: &pas::Reglages, s: &Scene, t: f64) {
        let Some(p) = self.parties.get(&self.chez) else { return }; let l: Vec<Boite> = p.solides.iter().filter(|x| (x.1.a[0] - c.p[0]).abs() < 4.0 && (x.1.a[2] - c.p[2]).abs() < 4.0).map(|x| x.1.clone()).collect(); pas::pas_plan(c, k, r, s.plan.as_ref().unwrap(), &l, &|h| p.montres.get(&h).map_or(0.0, |m| m.a(t)));
    }
    fn tic(&mut self, vu: Option<Vu>) { self.lui = vu; }
    fn corrige(&mut self, qui: u16, c: &mut Corps) { if let Some((n, _)) = self.visiteurs.get_mut(&qui).and_then(|v| v.remis.take()) { *c = n; } }
    fn figures(&self, qui: u16) -> Option<(u64, f64, &[Figure])> { let v = self.visiteurs.get(&qui)?; let p = self.parties.get(&v.cle)?; Some((p.version, p.heure, &v.figures)) }
}
