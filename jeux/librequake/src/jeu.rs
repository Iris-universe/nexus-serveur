//! L'univers : chaque visiteur a sa partie (« seul »), rejoint celle de tous (« ensemble ») ou se bat contre les autres (« duel »). Le moteur décide de tout ; ici on traduit, et on lui dit où marchent les joueurs.
use crate::{lus::{ici, la, Paquets, U, V}, moteur::{Chose, Etat, Fait, Joueur, Moteur, Noms, Ordre}, niveau::{self, force, h_bloc, h_lampe, lacet, Carte, Etude, Fonds, REGLAGES}};
use nexus_scene::{arbre::{self, EAU, LAVE, VASE}, pas::{self, Boite, Commande, Corps}, serveur::{Envoi, Figure, Place, Pose, Scene, Univers}};
use serde_json::{json, Value};
use std::{collections::HashMap, sync::Arc};

const TIC: f64 = 1.0 / 60.0;
/// Parties ouvertes à la fois, et parties gardées sur le disque.
const PARTIES: usize = 16; const GARDEES: usize = 1000;
/// Les niveaux que LibreQuake n'a pas encore finis : vides, on passe au suivant.
const VIDES: [&str; 10] = ["lq_e1m6", "lq_e2m1", "lq_e2m6", "lq_e2m7", "lq_e3m5", "lq_e3m7", "lq_e4m2", "lq_e4m6", "lq_e4m7", "lq_e4m8"];
const EPISODE: [&str; 9] = ["lq_e0m1", "lq_e0m2", "lq_e0m3", "lq_e0m4", "lq_e0m5", "lq_e0m6", "lq_e0m7", "lq_e0m8", "start"];
pub struct Options { pub prets: String, pub parties: String, pub difficulte: u8, pub carte: String, pub cartes: String, pub triche: u8, /** pour les essais : où commence le premier niveau (x, y, z, angle, comme dans son fichier) */ pub depart: Option<[f32; 4]> }

/// Une horloge telle que le joueur la connaît : (place, depuis, vitesse).
#[derive(Clone, Copy, Default, PartialEq)] struct Montre { x: f64, t: f64, v: f64 }
impl Montre { fn a(&self, t: f64) -> f64 { self.x + self.v * (t - self.t) } }
struct Partie { moteur: Moteur, etat: Etat, noms: Noms, carte: Arc<Carte>, niveau: usize, compte: u16, places: [Option<u16>; 4], montres: HashMap<u16, Montre>, styles: Vec<String>, suivant: f64, version: u64, heure: f64, solides: Vec<(u16, Boite)>, corps: Vec<(Pose, Vec<usize>)>, eclats: Vec<(Figure, Vec<usize>)>, mode: u8, repos: f64, garde: f64, fini: f64, n: u64 }
struct Visiteur { cle: String, place: Option<usize>, attend: bool, corps: Corps, but: [f32; 3], bute: V, dernier: Commande, tire: bool, saute: bool, choix: u8, remis: Option<Corps>, poses: Vec<Pose>, figures: Vec<Figure>, dit: HashMap<&'static str, String>, regard: Option<[f32; 2]>, immobile: bool, rouge: f64, jaune: f64, mal: f64 }
pub struct Jeu { o: Options, scenes: Vec<Option<Scene>>, cartes: Vec<Arc<Carte>>, suites: HashMap<String, String>, fonds: Fonds, parties: HashMap<String, Partie>, visiteurs: HashMap<u16, Visiteur>, /** La partie où est Tic. */ chez: String }

fn dir(v: [f32; 3]) -> V { ici(v) }
fn arrondi(p: V) -> V { p.map(|x| (x * 1000.0).round() / 1000.0) }
fn tour(d: f32) -> u8 { (d as f64 / 360.0 * 256.0).round().rem_euclid(256.0) as u8 }
fn mode(porte: &str) -> u8 { match porte { "ensemble" => 1, "duel" => 2, _ => 0 } }

impl Jeu {
    pub fn combien(&self) -> usize { self.cartes.len() }
    pub fn porte(&self) -> String { let c = &self.cartes[self.rang(&self.o.carte).unwrap_or(0)]; format!("en {:.1} {:.1} {:.1}, regard {:.0}°", c.porte[0], c.porte[1], c.porte[2], c.lacet.to_degrees()) }
    pub fn new(o: Options, p: &Paquets) -> Result<Self, String> {
        let toutes: Vec<String> = EPISODE.iter().map(|s| s.to_string()).chain((1..=4).flat_map(|e| (1..=8).map(move |m| format!("lq_e{e}m{m}")))).chain(["lq_end".into()]).collect(); let mut suites = HashMap::new();
        for v in VIDES { if let Some(s) = p.lire(&format!("maps/{v}.bsp")).and_then(|b| crate::lus::Niveau::lire(b, None)).and_then(|n| n.entites.iter().find(|e| e.get("classname").is_some_and(|c| c == "trigger_changelevel")).and_then(|e| e.get("map").cloned())) { suites.insert(v.to_string(), s); } }
        let mut veut: Vec<String> = match &o.cartes[..] { "" => EPISODE.iter().map(|s| s.to_string()).collect(), "toutes" => toutes, l => l.split(',').map(|s| s.to_string()).collect() }; veut.retain(|c| !VIDES.contains(&&c[..]) && p.lire(&format!("maps/{c}.bsp")).is_some()); if !veut.contains(&o.carte) { veut.insert(0, o.carte.clone()); }
        let mut fonds = niveau::fonds(p).ok_or("images de l'écran illisibles")?; let (mut un, mut quatre) = (Moteur::lancer(&o.prets, &format!("{}/.essai", o.parties), 1)?, Moteur::lancer(&o.prets, &format!("{}/.essai", o.parties), 4)?); let (mut scenes, mut cartes) = (vec![], vec![]);
        for c in &veut { let mut e = Etude::default(); for (d, m) in [(1, 0), (0, 0), (2, 0), (3, 0), (o.difficulte, 1), (o.difficulte, 2)] { let q = if m == 0 { &mut un } else { &mut quatre }; let s = q.commencer(d, m, c)?; let Some(n) = s.noms else { continue }; e.noms.push(n); if m == 0 && d == 1 { let s = q.joindre(0)?; e.depart = s.joueurs[0].p; e.angle = s.joueurs[0].angles[1]; } }
            if let (Some(q), true) = (o.depart, *c == o.carte) { e.depart = [q[0], q[1], q[2]]; e.angle = q[3]; } let (s, c) = niveau::scene(p, &mut fonds, c, &e, "Rouille et Runes").ok_or(format!("{c} illisible"))?; scenes.push(Some(s)); cartes.push(Arc::new(c)); }
        Ok(Jeu { o, scenes, cartes, suites, fonds, parties: HashMap::new(), visiteurs: HashMap::new(), chez: String::new() })
    }
    fn rang(&self, c: &str) -> Option<usize> { self.cartes.iter().position(|x| x.nom == c) }
    /// Le niveau qui vient, sans ceux qui sont vides ; un niveau qu'on n'a pas ramène au premier.
    fn vers(&self, c: &str) -> String { let mut c = c.to_lowercase(); for _ in 0..8 { match self.suites.get(&c) { Some(s) => c = s.to_lowercase(), None => break } } if self.rang(&c).is_some() { c } else { self.o.carte.clone() } }
    fn ouvrir(&mut self, cle: &str, mode: u8) -> Result<(), String> {
        if self.parties.contains_key(cle) { return Ok(()); }
        if self.parties.len() >= PARTIES { let v = self.parties.iter().filter(|(k, p)| p.places.iter().all(|x| x.is_none()) && !self.visiteurs.values().any(|v| v.cle == **k)).map(|(k, _)| k.clone()).next().ok_or("trop de parties en cours")?; self.parties.remove(&v); }
        if mode == 0 { self.ranger(); }
        let mut m = Moteur::lancer(&self.o.prets, &format!("{}/{cle}", self.o.parties), if mode == 0 { 1 } else { 4 })?; let mut e = if mode == 0 { m.reprendre()? } else { Etat::default() }; if !e.ok || self.rang(&e.carte).is_none() { e = m.commencer(self.o.difficulte, mode, &self.o.carte)?; if mode == 0 { let n = e.noms.take(); e = m.joindre(0)?; e.noms = n; } }
        let mut p = Partie { moteur: m, etat: e, noms: Noms::default(), carte: self.cartes[0].clone(), niveau: 0, compte: 0, places: [None; 4], montres: HashMap::new(), styles: vec![], suivant: 0.0, version: 1, heure: 0.0, solides: vec![], corps: vec![], eclats: vec![], mode, repos: 0.0, garde: 0.0, fini: 0.0, n: 0 }; self.neuf(&mut p); self.decrire(&mut p); self.parties.insert(cle.into(), p); Ok(())
    }
    /// Mille parties gardées au plus : les plus anciennes s'en vont.
    fn ranger(&self) {
        let Ok(d) = std::fs::read_dir(&self.o.parties) else { return }; let mut l: Vec<_> = d.flatten().filter(|x| { let n = x.file_name(); let n = n.to_string_lossy(); n.len() == 64 && n.bytes().all(|c| c.is_ascii_hexdigit()) && !self.parties.contains_key(n.as_ref()) }).filter_map(|x| Some((x.metadata().ok()?.modified().ok()?, x.path()))).collect();
        if l.len() < GARDEES { return; } l.sort(); for (_, x) in &l[..l.len() - GARDEES + 1] { let _ = std::fs::remove_dir_all(x); }
    }
    /// Le moteur a chargé un niveau : les horloges repartent de ce qu'il dit.
    fn neuf(&self, p: &mut Partie) { if let Some(n) = p.etat.noms.take() { p.styles = n.styles.clone(); p.noms = n; } p.niveau = self.rang(&p.etat.carte).unwrap_or(0); p.carte = self.cartes[p.niveau].clone(); p.compte = p.etat.niveau; p.montres.clear(); let mut h = vec![]; self.montres(p, 0.0, &mut h); }
    /// Ce qui a bougé depuis le dernier pas : une horloge ne se redit que si son allure change.
    fn montres(&self, p: &mut Partie, t: f64, h: &mut Vec<Value>) {
        let mut mettre = |k: u16, x: f64, v: f64, juste: f64| { let m = p.montres.get(&k).copied().unwrap_or_default(); if (m.a(t) - x).abs() < juste && (m.v - v).abs() < 1e-6 { return; } let m = Montre { x, t, v }; p.montres.insert(k, m); h.push(json!([k, m.x, m.t, m.v])); }; let mut la_: Vec<u16> = vec![];
        for c in &p.etat.choses { let Some(k) = p.noms.modeles.get(c.modele as usize - 1).and_then(|m| m.strip_prefix('*')?.parse::<usize>().ok()) else { continue }; let b = h_bloc(k); la_.push(b); let (q, v) = (ici(c.p), if c.quoi & 3 == 2 { dir(c.a) } else { [0.0; 3] }); for i in 0..3 { mettre(b + i as u16, q[i], v[i], 2e-4); } mettre(b + 3, (1 | if c.quoi & 3 == 2 { 2 } else { 0 } | if c.image != 0 { 4 } else { 0 }) as f64, 0.0, 1e-6); }
        for v in p.carte.arbre.volumes.iter().filter(|v| v.h != 0 && !la_.contains(&v.h)) { mettre(v.h + 3, 0.0, 0.0, 1e-6); }
        for f in &p.etat.faits { if let Fait::Lampe { k, motif } = f { if let Some(s) = p.styles.get_mut(*k as usize) { *s = motif.clone(); } if *k >= 32 { mettre(h_lampe(*k), force(motif.bytes().next().unwrap_or(b'a')) as f64, 0.0, 1e-6); } } }
    }
    /// Ce qui est en volume, ce qui barre la route, et depuis où chaque chose se voit.
    fn decrire(&self, p: &mut Partie) {
        let (c, noms, styles, t) = (p.carte.clone(), &p.noms, &p.styles, p.heure); let vieux: HashMap<u16, Pose> = if p.n % 3 != 0 { p.corps.iter().filter(|x| x.0.drapeaux & 16 != 0).map(|x| (x.0.id, x.0)).collect() } else { HashMap::new() }; p.corps.clear(); p.eclats.clear(); p.solides.clear();
        let lampe = |k: u8| { let s = styles.get(k as usize).map_or("m", |s| &s[..]); if s.is_empty() { force(b'm') } else { s.bytes().map(force).sum::<f32>() / s.len() as f32 } };
        for x in &p.etat.choses {
            let Some(m) = noms.modeles.get(x.modele as usize - 1) else { continue }; if m.starts_with('*') { continue; } let mur = x.quoi & 3 == 1; let file = x.quoi & 8 != 0; let (a, b) = if mur { (x.a, x.b) } else { ([-12.0, -12.0, 0.0], [12.0, 12.0, 24.0]) }; let q = ici(x.p);
            if mur && !file { p.solides.push((x.id, Boite { a: [q[0] + a[0] as f64 * U, q[1] + a[2] as f64 * U, q[2] - b[1] as f64 * U], b: [q[0] + b[0] as f64 * U, q[1] + b[2] as f64 * U, q[2] - a[1] as f64 * U], h: 0, dir: [0.0; 3] })); }
            let mut f: Vec<usize> = (0..9).map(|k| c.n.feuille(if k == 8 { [x.p[0], x.p[1], x.p[2] + (a[2] + b[2]) / 2.0] } else { std::array::from_fn(|j| x.p[j] + if k >> j & 1 == 0 { a[j] } else { b[j] }) })).filter(|f| *f > 0).collect(); f.sort(); f.dedup();
            if let Some(s) = m.strip_prefix("progs/").and_then(|m| m.strip_suffix(".spr")) { if let Some(r) = self.fonds.rangs.get(&format!("{s}{}", x.image)) { p.eclats.push((Figure { id: x.id, f: *r, p: q.map(|v| v as f32), lacet: 0, lum: 255, drapeaux: 4, demi: 0 }, f)); } continue; }
            let (Some(r), Some(pr)) = (c.corps.get(m), self.fonds.pret(m)) else { continue }; let (de, nb, dt) = pr.images.get(x.image as usize).copied().unwrap_or((0, 1, 0.1)); let pose = de + if nb > 1 { (t / dt.max(0.05) as f64) as usize % nb } else { 0 };
            let brille = ["flame", "bolt", "s_light", "laser", "lavaball"].iter().any(|k| m.contains(k)); let lum = if brille { [255; 3] } else { c.n.eclaire([x.p[0], x.p[1], x.p[2] + 4.0], &lampe).map(|v| (v.clamp(16.0, 255.0) / 6.0).round() as u8 * 6) };
            let pose = Pose { id: x.id, f: *r, pose: pose.min(254) as u8, peau: x.peau, drapeaux: if mur && !file { 1 } else { 0 } | if (x.quoi & 4 != 0 || x.id <= 4) && x.quoi & 16 != 0 { 8 } else { 0 } | if file { 16 } else { 0 } | if x.effets & 12 != 0 { 32 } else { 0 }, p: q.map(|v| v as f32), angles: [tour(x.angles[1]), tour(x.angles[0]), tour(x.angles[2])], lum, boite: (b[0].clamp(0.0, 255.0) as u8, a[2].clamp(-128.0, 127.0) as i8, b[2].clamp(0.0, 255.0) as u8) };
            p.corps.push((vieux.get(&x.id).copied().filter(|v| v.f == pose.f).unwrap_or(pose), f));
        }
    }
    fn autour(&self, p: &Partie, moi: u16, oeil: [f32; 3]) -> (Vec<Pose>, Vec<Figure>) { let v = p.carte.n.vues(p.carte.n.feuille(oeil)); let vu = |f: &[usize]| v.is_empty() || f.is_empty() || f.iter().any(|k| v.get((k - 1) / 8).is_some_and(|b| b >> ((k - 1) % 8) & 1 != 0)); (p.corps.iter().filter(|x| x.0.id != moi && vu(&x.1)).map(|x| x.0).collect(), p.eclats.iter().filter(|x| vu(&x.1)).map(|x| x.0).collect()) }
    fn image(&self, n: &str) -> Option<u16> { self.fonds.rangs.get(n).copied() }

    // --- ce qui se pose sur l'écran -------------------------------------------------------------------------------------------
    fn mot(&self, l: &mut Vec<Value>, s: &str, x: i32, y: i32, milieu: bool) { for (k, s) in s.split('\n').enumerate() { let n = s.chars().count() as i32; let x = if milieu { x - n * 4 } else { x }; for (i, c) in s.chars().enumerate() { if c != ' ' { if let Some(f) = self.fonds.mot(c) { l.push(json!([f, x + i as i32 * 8, y + k as i32 * 8])); } } } } }
    fn barre(&self, p: &Partie, i: usize, douleur: bool) -> Value {
        let j = &p.etat.joueurs[i]; let mut l = vec![]; let o = j.objets; let a = |k: u32| o >> k & 1 != 0; let mut m = |n: &str, x: i32, y: i32| if let Some(f) = self.image(n) { l.push(json!([f, x, 216 + y])); }; m("ibar", 0, -24); m("sbar", 0, 0);
        for (k, n) in ["shotgun", "sshotgun", "nailgun", "snailgun", "rlaunch", "srlaunch", "lightng"].iter().enumerate() { if a(k as u32) { m(&format!("inv{}_{n}", if j.arme == 1 << k { "2" } else { "" }), k as i32 * 24, -16); } }
        for (k, n) in ["key1", "key2", "invis", "invuln", "suit", "quad"].iter().enumerate() { if a(17 + k as u32) { m(&format!("sb_{n}"), 192 + k as i32 * 16, -16); } } for k in 0..4 { if a(28 + k) { m(&format!("sb_sigil{}", k + 1), 288 + k as i32 * 8, -16); } }
        let mut nombre = |x: i32, n: i32, rouge: bool| { let s = n.clamp(0, 999).to_string(); for (k, c) in s.chars().enumerate() { m(&format!("{}num_{c}", if rouge { "a" } else { "" }), x + (3 - s.len() as i32 + k as i32) * 24, 0); } };
        nombre(24, if a(20) { 666 } else { j.armure as i32 }, a(20) || j.armure <= 25); nombre(136, j.vie as i32, j.vie <= 25); if j.arme != 4096 { nombre(248, j.munition as i32, j.munition <= 10); }
        if let Some(k) = (0..3).rev().find(|k| a(13 + k)) { m(&format!("sb_armor{}", k + 1), 0, 0); } if let Some(k) = (0..4).find(|k| a(8 + k)) { m(["sb_shells", "sb_nails", "sb_rocket", "sb_cells"][k as usize], 224, 0); }
        let f = match (a(19), a(20), a(22)) { (true, true, _) => "face_inv2".into(), (_, _, true) => "face_quad".into(), (true, ..) => "face_invis".into(), (_, true, _) => "face_invul2".into(), _ => { let k = 5 - (j.vie.clamp(0, 99) / 20); if douleur { format!("face_p{k}") } else { format!("face{k}") } } }; m(&f, 112, 0);
        for (k, n) in j.munitions.iter().enumerate() { let s = format!("{:3}", n.min(&999)); for (i, c) in s.bytes().enumerate() { if c != b' ' { if let Some(f) = self.image(&format!("c{}", 18 + c - b'0')) { l.push(json!([f, (6 * k as i32 + 1) * 8 - 2 + i as i32 * 8, 192])); } } } }
        if j.mort == 0 { if let Some(f) = self.fonds.mot('+') { l.push(json!([f, 156, 116])); } } if p.mode == 2 { let mut y = 8; for (k, x) in p.etat.joueurs.iter().enumerate().filter(|x| x.1.la) { self.mot(&mut l, &format!("{}{:3}", if k == i { ">" } else { " " }, x.points), 280, y, false); y += 10; } } json!({"l": l})
    }
    fn bilan(&self, p: &Partie) -> Value {
        let mut l = vec![]; self.mot(&mut l, &p.carte.n.monde("message").unwrap_or("").to_uppercase(), 160, 50, true); self.mot(&mut l, "NIVEAU TERMINE", 160, 74, true); let t = p.fini_temps(); let e = p.etat.totaux; for (k, (n, v)) in [("TEMPS", format!("{}:{:02}", t / 60, t % 60)), ("SECRETS", format!("{}/{}", e[2], e[0])), ("MONSTRES", format!("{}/{}", e[3], e[1]))].iter().enumerate() { self.mot(&mut l, n, 80, 100 + k as i32 * 16, false); self.mot(&mut l, v, 190, 100 + k as i32 * 16, false); } self.mot(&mut l, "TIRE POUR CONTINUER", 160, 170, true); json!({"plein": true, "l": l})
    }
    /// Un mot du niveau, en français quand on le connaît.
    fn avis(m: &str) -> String { let b = m.to_lowercase(); if b.contains("silver") && b.contains("need") { "IL FAUT LA CLE D'ARGENT".into() } else if b.contains("gold") && b.contains("need") { "IL FAUT LA CLE D'OR".into() } else if b.contains("found a secret") { "UN SECRET !".into() } else if b.contains("only one more") || b.contains("only 1 more") { "ENCORE UN".into() } else if let Some(n) = b.split_whitespace().find_map(|w| w.parse::<u8>().ok()).filter(|_| b.contains("more to go")) { format!("ENCORE {n}") } else if b.contains("there are more") { "IL Y EN A D'AUTRES".into() } else if b.contains("sequence completed") { "C'EST OUVERT !".into() } else { m.chars().filter(|c| c.is_ascii()).take(400).collect::<String>().trim_matches('\n').into() } }
    /// Ce qui a changé pour ce joueur : son arme, sa barre, un voile de couleur, s'il peut marcher.
    fn montrer(&self, qui: u16, p: &Partie, i: usize, v: &mut Visiteur, t: f64, e: &mut Vec<(u16, Value)>) {
        let j = &p.etat.joueurs[i]; let mut dire = |cle: &'static str, x: Value| { let s = x.to_string(); if v.dit.get(cle) != Some(&s) { v.dit.insert(cle, s); e.push((qui, x)); } };
        if j.entracte { dire("calques", json!({"t": "calques", "c": {"barre": null, "avis": null, "ecran": self.bilan(p)}})); dire("main", json!({"t": "tenu", "c": null})); dire("voile", json!({"t": "voile", "c": [0, 0, 0, 0], "clair": 0})); dire("corps", json!({"t": "corps", "immobile": true})); v.immobile = true; return; }
        let dt = TIC; if j.mal > 0 || j.sauve > 0 { v.rouge = (v.rouge + 3.0 * (j.mal as f64 / 2.0 + j.sauve as f64 / 2.0).max(10.0)).min(150.0); v.mal = t + 0.2; } v.rouge = (v.rouge - 150.0 * dt).max(0.0); if p.etat.faits.iter().any(|f| matches!(f, Fait::Dit { qui, genre: 3, mot } if *qui as usize == i && mot.starts_with("bf"))) { v.jaune = 50.0; } v.jaune = (v.jaune - 100.0 * dt).max(0.0);
        dire("calques", json!({"t": "calques", "c": {"ecran": null}})); dire("barre", json!({"t": "calques", "c": {"barre": self.barre(p, i, t < v.mal)}})); let nom = (j.main > 0).then(|| p.noms.modeles.get(j.main as usize - 1)).flatten(); let lu = p.carte.n.eclaire(j.p, &|k| if k < 32 { 1.0 } else { p.montres.get(&h_lampe(k)).map_or(1.0, |m| m.x as f32) }).map(|v| (v.clamp(24.0, 255.0) / 8.0).round() * 8.0);
        dire("main", json!({"t": "tenu", "c": nom.and_then(|m| Some(json!({"f": p.carte.corps.get(m)?, "pose": self.fonds.pret(m)?.images.get(j.image as usize)?.0, "lum": lu, "fondu": if j.objets >> 19 & 1 != 0 { 0.35 } else { 1.0 }})))}));
        let oeil = [v.corps.p[0], v.corps.p[1] + REGLAGES.oeil, v.corps.p[2]]; let liq = p.carte.arbre.liquide(&REGLAGES, &|h| p.montres.get(&h).map_or((0.0, 0.0), |m| (m.a(t), m.v)), oeil); let mut c = [0.0f64; 4]; let mut ajoute = |r: f64, g: f64, b: f64, a: f64| if a > 0.0 { let k = c[3]; let n = 1.0 - (1.0 - k) * (1.0 - a); let q = a / n; for (x, y) in c.iter_mut().zip([r, g, b]) { *x = *x * (1.0 - q) + y / 255.0 * q; } c[3] = n; };
        match liq { EAU => ajoute(130.0, 80.0, 50.0, 0.4), VASE => ajoute(0.0, 25.0, 5.0, 0.55), LAVE => ajoute(255.0, 80.0, 0.0, 0.55), _ => {} } let o = j.objets; if o >> 22 & 1 != 0 { ajoute(0.0, 0.0, 255.0, 0.12) } if o >> 21 & 1 != 0 { ajoute(0.0, 255.0, 0.0, 0.08) } if o >> 20 & 1 != 0 { ajoute(255.0, 255.0, 0.0, 0.12) } if o >> 19 & 1 != 0 { ajoute(100.0, 100.0, 100.0, 0.3) } ajoute(255.0, 0.0, 0.0, (v.rouge / 16.0).ceil() * 16.0 / 256.0); ajoute(215.0, 186.0, 69.0, (v.jaune / 16.0).ceil() * 16.0 / 256.0);
        dire("voile", json!({"t": "voile", "c": c.map(|x| (x * 100.0).round() / 100.0), "clair": 0})); let fixe = j.mort != 0 || !j.marche; dire("corps", json!({"t": "corps", "immobile": fixe, "oeil": if j.mort != 0 { ((j.oeil as f64 + 24.0) * U * 20.0).round() / 20.0 } else { REGLAGES.oeil }})); v.immobile = fixe;
    }
    fn ordre(&self, v: &mut Visiteur, t: f64) -> Ordre {
        let k = &v.dernier; let r = if k.vue > 0.0 { ((t - k.vue) / TIC).round().clamp(0.0, 30.0) as u8 } else { 0 }; let mut p = la(v.corps.p); p[2] += 24.0; v.but = p;
        let o = Ordre { la: !v.attend && !v.immobile, tire: v.tire, saute: v.saute, choix: match v.choix { 11 => 10, 12 => 12, c if c <= 8 => c, _ => 0 }, recul: r, sol: v.corps.sol, vise: [-k.tangage.to_degrees(), -k.lacet.to_degrees() - 90.0], p, v: la(v.corps.v), bute: la(v.bute) }; v.tire = k.boutons & pas::AGIR != 0; v.saute = k.boutons & pas::SAUT != 0; v.choix = 0; v.bute = [0.0; 3]; o
    }
    /// Ce que le jeu montre et fait entendre d'un coup : bruits, éclats, éclairs, explosions.
    fn faits(&self, p: &Partie, t: f64) -> (Vec<Value>, Vec<(u16, Value)>, Vec<Value>, Vec<Value>, Vec<Value>) {
        let (mut tous, mut siens, mut g, mut l, mut b) = (vec![], vec![], vec![], vec![], vec![]); let c = &p.carte; let teinte = |k: u8| self.fonds.pal.couleur(k).map(|x| (x as f64 / 255.0 * 1000.0).round() / 1000.0);
        let mut gerbe = |q: V, v: V, h: f64, gr: f64, n: u32, vie: f64, ta: [f64; 2], c: [f64; 3], lueur: bool| { let (q, v) = (arrondi(q), arrondi(v)); g.push(json!([q[0], q[1], q[2], v[0], v[1], v[2], h, gr, n, vie, ta[0], ta[1], c[0], c[1], c[2], lueur as u8, t])); }; let mut son = |s: &str, q: V| if let Some(k) = c.sons.get(s) { tous.push(json!([k, arrondi(q), 1.0, 31.25, t])); };
        let mut bruits = vec![]; for f in &p.etat.faits { match f {
            Fait::Bruit { qui, son, force, att, p: q, .. } => { let Some(k) = p.noms.sons.get((*son as usize).wrapping_sub(1)).and_then(|n| c.sons.get(n)) else { continue }; let v = (*force as f64 / 255.0 * 100.0).round() / 100.0; let ou = if *att > 0.0 { json!(arrondi(ici(*q))) } else { Value::Null }; let x = json!([k, ou, v, (31.25 / att.max(0.2) as f64).min(150.0), t]); if (1..=4).contains(qui) { siens.push((*qui - 1, x)); } else { bruits.push(x); } }
            Fait::Grains { p: q, v, couleur, n } => { let d = ici(*v).map(|x| x * 15.0); if *n == 255 { gerbe(ici(*q), [0.0; 3], 6.0, 2.0, 150, 0.7, [0.09, 0.03], [1.0, 0.6, 0.2], true); } else { gerbe(ici(*q), d, 0.9, 5.0, (*n as u32).min(60), 0.45, [0.035, 0.02], teinte(couleur & !7 | 3), false); } }
            Fait::Effet { genre, a, b: z, .. } => { let q = ici(*a); match genre { 0 | 1 => { gerbe(q, [0.0, 0.5, 0.0], 1.2, 5.0, 10 + *genre as u32 * 10, 0.4, [0.03, 0.015], [0.55, 0.5, 0.42], false); let k = (t * 60.0) as u64 % 5; son(["weapons/tink1.wav", "weapons/tink1.wav", "weapons/ric1.wav", "weapons/ric2.wav", "weapons/ric3.wav"][k as usize], q); } 2 => gerbe(q, [0.0, 0.5, 0.0], 1.2, 5.0, 20, 0.4, [0.03, 0.015], [0.5, 0.48, 0.42], false),
                3 | 12 => { gerbe(q, [0.0; 3], 7.0, 3.0, 160, 0.7, [0.1, 0.03], [1.0, 0.55, 0.15], true); gerbe(q, [0.0, 1.0, 0.0], 2.0, -1.0, 24, 1.1, [0.3, 0.9], [0.22, 0.2, 0.18], false); l.push(json!([q[0], q[1], q[2], 1.6, 1.0, 0.5, 11.0, 0.5, t])); son("weapons/r_exp3.wav", q); } 4 => { gerbe(q, [0.0; 3], 6.0, 3.0, 160, 0.9, [0.09, 0.04], [0.35, 0.1, 0.5], true); son("weapons/r_exp3.wav", q); }
                5 | 6 | 9 | 13 => { let z = ici(*z); b.push(json!([q[0], q[1], q[2], z[0], z[1], z[2], 0.45, 0.65, 1.0, 0.05, 0.12, t])); l.push(json!([z[0], z[1], z[2], 0.5, 0.7, 1.2, 6.0, 0.12, t])); } 7 => { gerbe(q, [0.0, 0.5, 0.0], 1.2, 5.0, 24, 0.5, [0.04, 0.02], [0.3, 0.75, 0.15], true); son("wizard/hit.wav", q); } 8 => { gerbe(q, [0.0, 0.5, 0.0], 1.2, 5.0, 20, 0.5, [0.04, 0.02], [1.0, 0.5, 0.1], true); son("hknight/hit.wav", q); }
                10 => gerbe(q, [0.0, 6.0, 0.0], 5.0, 9.0, 300, 1.8, [0.12, 0.06], [1.0, 0.4, 0.05], true), 11 => { gerbe(q, [0.0, 0.6, 0.0], 2.2, 0.0, 120, 0.6, [0.05, 0.02], [0.75, 0.8, 1.0], true); l.push(json!([q[0], q[1], q[2], 0.5, 0.6, 1.0, 6.0, 0.4, t])); } _ => {} } } _ => {} } }
        for x in p.etat.choses.iter().filter(|x| x.effets & 2 != 0) { let a = (x.angles[1] as f64).to_radians(); let q = ici(x.p); l.push(json!([((q[0] + a.cos() * 0.55) * 100.0).round() / 100.0, ((q[1] + 0.5) * 100.0).round() / 100.0, ((q[2] - a.sin() * 0.55) * 100.0).round() / 100.0, 1.2, 0.95, 0.5, 7.0, 0.1, t])); }
        tous.extend(bruits); (tous, siens, g, l, b)
    }
    fn avancer(&mut self, cle: &str, t: f64, e: &mut Envoi) -> Result<(), String> {
        let mut p = self.parties.remove(cle).unwrap(); let mut ordres = [Ordre::default(); 4]; let mut vis: HashMap<u16, Visiteur> = HashMap::new(); for q in p.places.iter().flatten() { if let Some(v) = self.visiteurs.remove(q) { vis.insert(*q, v); } }
        for v in vis.values_mut() { ordres[v.place.unwrap()] = self.ordre(v, t); }
        let r = self.jouer(&mut p, &ordres, t, &mut vis, e); let mut o = la(p.carte.porte); o[2] += 40.0; let vu = self.autour(&p, 0, o); for v in self.visiteurs.values_mut().filter(|v| v.cle == cle && v.place.is_none()) { (v.poses, v.figures) = vu.clone(); } self.visiteurs.extend(vis); if r.is_ok() { self.parties.insert(cle.into(), p); } r
    }
    /// Un soixantième de seconde de cette partie.
    fn jouer(&self, p: &mut Partie, ordres: &[Ordre; 4], t: f64, vis: &mut HashMap<u16, Visiteur>, e: &mut Envoi) -> Result<(), String> {
        let avant = p.etat.joueurs.iter().any(|j| j.entracte); p.etat = p.moteur.avancer(TIC as f32, ordres)?; p.heure = t; p.version += 1; p.n += 1;
        // le jeu veut un autre niveau : ils y vont tous, avec leurs armes
        if !p.etat.suite.is_empty() && p.etat.niveau == p.compte { let c = self.vers(&p.etat.suite); p.etat = p.moteur.suivant(&c)?; } if !p.etat.ok { return Err("niveau perdu".into()); } if !avant && p.etat.joueurs.iter().any(|j| j.entracte) { p.fini = p.etat.temps as f64; }
        let nouveau = p.etat.niveau != p.compte; let mut h = vec![]; if nouveau { self.neuf(p); } else { self.montres(p, t, &mut h); } self.decrire(p); if nouveau && p.mode == 0 { let _ = p.moteur.garder()?; }
        let (tous, siens, g, l, b) = if nouveau { Default::default() } else { self.faits(p, t) }; let mut commun = json!({"t": "e"}); for (k, x) in [("h", h), ("g", g), ("l", l), ("b", b)] { if !x.is_empty() { commun[k] = json!(x); } } let muet = commun.as_object().unwrap().len() == 1;
        for (q, v) in vis.iter_mut() {
            let i = v.place.unwrap(); let j: &Joueur = &p.etat.joueurs[i]; let mut o = j.p; o[2] += 22.0; (v.poses, v.figures) = self.autour(p, i as u16 + 1, o); if !muet { e.un.push((*q, commun.clone())); }
            // les siens dans la tête, les autres là où ils naissent
            let mut s = tous.clone(); for (k, x) in &siens { let mut x = x.clone(); if *k as usize == i { x[1] = Value::Null; x[4] = json!(0); } s.push(x); } if !s.is_empty() { s.truncate(24); e.un.push((*q, json!({"t": "e", "s": s}))); }
            for f in &p.etat.faits { if let Fait::Dit { qui, genre: 1 | 2, mot } = f { if *qui as usize == i || *qui == 255 { let mut l = vec![]; let m = Self::avis(mot); self.mot(&mut l, &m, 160, 84 - 4 * m.matches('\n').count() as i32, true); e.un.push((*q, json!({"t": "calques", "c": {"avis": {"l": l, "fin": t + 2.0 + m.len() as f64 * 0.03}}}))); } } }
            let mut pieds = j.p; pieds[2] -= 24.0; let la_ = ici(pieds); let regard = [lacet(j.angles[1] as f64) as f32, -j.angles[0].to_radians()];
            if nouveau { v.dit.clear(); let c = Corps { p: la_, sol: false, ..Default::default() }; v.regard = Some(regard); v.remis = Some(c.clone()); v.corps = c; v.tire = false; v.saute = false; v.rouge = 0.0; for x in self.tout(p) { e.un.push((*q, x)); } e.un.push((*q, json!({"t": "regard", "lacet": regard[0], "tangage": 0}))); }
            // revenu à la vie : là où le jeu l'a remis, pas là où il est tombé
            else if j.la && !ordres[i].la && v.immobile && !v.attend && j.mort == 0 && j.marche { let c = Corps { p: la_, sol: false, ..Default::default() }; v.remis = Some(c.clone()); v.corps = c; v.tire = false; v.saute = false; v.rouge = 0.0; v.regard = Some(regard); e.un.push((*q, json!({"t": "regard", "lacet": regard[0], "tangage": 0}))); }
            else if j.la && ordres[i].la && j.mort == 0 {
                let mut c = v.corps.clone(); let mut change = false; let loin = (0..3).any(|k| (j.p[k] - v.but[k]).abs() > 8.0); if j.remis || loin { c.p = la_; change = true; if loin { c.v = dir(j.v); c.sol = false; } } else if j.coup.iter().any(|x| x.abs() > 1.0) { let d = dir(j.coup); for k in 0..3 { c.v[k] += d[k]; } if d[1] > 0.1 { c.sol = false; } change = true; }
                if j.tourne { v.regard = Some(regard); e.un.push((*q, json!({"t": "regard", "lacet": regard[0], "tangage": regard[1]}))); } if change { v.corps = c.clone(); v.remis = Some(c); }
            }
            self.montrer(*q, p, i, v, t, &mut e.un);
        }
        if p.mode == 0 && t > p.garde && p.etat.joueurs[0].mort == 0 && !p.etat.joueurs[0].entracte { p.garde = t + 20.0; let s = p.moteur.garder()?; if !s.ok { p.garde = t + 2.0; } } Ok(())
    }
    /// Toutes les horloges, pour quelqu'un qui arrive ou un niveau qui recommence.
    fn tout(&self, p: &Partie) -> Vec<Value> { let mut l: Vec<Value> = p.montres.iter().map(|(k, m)| json!([k, m.x, m.t, m.v])).collect(); l.sort_by_key(|x| x[0].as_u64()); vec![json!({"t": "e", "zero": true, "h": l})] }
}
impl Partie { fn fini_temps(&self) -> u64 { self.fini as u64 } }

impl Univers for Jeu {
    fn lieux(&self) -> usize { self.scenes.len() }
    fn scene(&self) -> Scene { unreachable!("scene_de") }
    fn scene_de(&mut self, l: usize) -> Scene { self.scenes[l].take().unwrap() }
    fn tour(&mut self, t: f64, e: &mut Envoi) {
        let cles: Vec<String> = self.parties.keys().cloned().collect();
        for c in cles {
            let p = self.parties.get_mut(&c).unwrap(); let la = p.places.iter().flatten().any(|q| self.visiteurs.get(q).is_some_and(|v| !v.attend)); let regarde = self.visiteurs.values().any(|v| v.cle == c);
            // personne dedans : elle attend, telle quelle ; personne devant non plus depuis dix minutes : elle est gardée sur le disque
            if !la { p.suivant = t; if regarde || p.repos == 0.0 { p.repos = t; } else if t - p.repos > if p.mode == 0 { 600.0 } else { 1800.0 } { self.parties.remove(&c); } continue; } p.repos = t; if t - p.suivant > 0.25 { p.suivant = t; }
            while self.parties.get(&c).is_some_and(|p| p.suivant <= t) { let p = self.parties.get_mut(&c).unwrap(); let s = p.suivant; p.suivant += TIC; let (places, mode) = (p.places, p.mode); if let Err(x) = self.avancer(&c, s, e) { eprintln!("partie {}… : {x}, elle reprend de sa sauvegarde", &c[..8.min(c.len())]);
                // le moteur est tombé : un autre reprend la dernière sauvegarde
                self.parties.remove(&c); if self.ouvrir(&c, mode).is_ok() { let p = self.parties.get_mut(&c).unwrap(); p.places = places; p.suivant = t; if mode != 0 { for (i, x) in places.iter().enumerate() { if x.is_some() { let _ = p.moteur.joindre(i); } } } p.compte = p.compte.wrapping_sub(1); } break; } }
        }
    }
    fn geste(&mut self, _: u16, _: &Corps, _: f64, _: &Value, _: &mut Envoi) {}
    fn etat(&self, _: f64) -> Vec<Value> { vec![] }
    fn vitesse(&self, _: u16) -> f64 { 0.0 }
    fn arrive(&mut self, qui: u16, visiteur: &str, porte: &str) {
        let m = mode(porte); let cle = if m != 0 { porte.to_string() } else if visiteur.is_empty() { format!("passant-{qui}") } else { visiteur.to_string() };
        if let Err(e) = self.ouvrir(&cle, m) { eprintln!("partie : {e}"); }
        let (poses, figures) = self.parties.get(&cle).map_or((vec![], vec![]), |p| { let mut o = la(p.carte.porte); o[2] += 40.0; self.autour(p, if m == 0 { 1 } else { 0 }, o) });
        self.visiteurs.insert(qui, Visiteur { cle, place: None, attend: false, corps: Corps::default(), but: [0.0; 3], bute: [0.0; 3], dernier: Commande::default(), tire: false, saute: false, choix: 0, remis: None, poses, figures, dit: HashMap::new(), regard: None, immobile: false, rouge: 0.0, jaune: 0.0, mal: 0.0 });
    }
    fn parti(&mut self, qui: u16) { if let Some(v) = self.visiteurs.remove(&qui) { if v.cle.starts_with("passant-") { self.parties.remove(&v.cle); let _ = std::fs::remove_dir_all(format!("{}/{}", self.o.parties, v.cle)); } } }
    fn entre(&mut self, qui: u16, c: &mut Corps, la_: f32, t: f64, _: &mut Envoi) {
        let Some(mut v) = self.visiteurs.remove(&qui) else { return }; let triche = self.o.triche;
        if let Some(p) = self.parties.get_mut(&v.cle) { if let Some(i) = (0..if p.mode == 0 { 1 } else { 4 }).find(|i| p.places[*i].is_none()) {
            p.places[i] = Some(qui); v.place = Some(i); v.attend = false; v.dernier = Commande { lacet: la_, ..Default::default() }; v.dit.clear(); v.tire = false; v.saute = false; v.immobile = false; v.rouge = 0.0; v.jaune = 0.0; p.suivant = t;
            let mut r = || -> Result<(), String> { if p.mode != 0 { p.moteur.joindre(i)?; } if triche != 0 { p.moteur.tricher(i, triche)?; } let mut q = la(c.p); q[2] += 24.0; let mut s = p.moteur.poser(i, q, [0.0, -la_.to_degrees() - 90.0])?; let j = &s.joueurs[i]; if j.marche && j.mort == 0 { let mut q = j.p; q[2] -= 24.0; c.p = ici(q); } s.faits.clear(); s.noms = None; p.etat = s; Ok(()) }; if let Err(x) = r() { eprintln!("entrée : {x}"); }
            v.corps = c.clone(); } }
        self.visiteurs.insert(qui, v);
    }
    fn sort(&mut self, qui: u16, _: f64, _: &mut Envoi) { let mut mort = None; if let Some(v) = self.visiteurs.get_mut(&qui) { if let (Some(i), Some(p)) = (v.place.take(), self.parties.get_mut(&v.cle)) { p.places[i] = None; if p.mode == 0 && p.etat.joueurs[0].mort != 0 { mort = Some(v.cle.clone()); } let _ = if p.mode == 0 { p.moteur.garder() } else { p.moteur.quitter(i) }; } v.remis = None; v.dit.clear(); }
        // parti mort : sa dernière sauvegarde l'attend
        if let Some(c) = mort { self.parties.remove(&c); if let Err(e) = self.ouvrir(&c, 0) { eprintln!("partie : {e}"); } } }
    fn lieu(&self, qui: u16) -> usize { self.visiteurs.get(&qui).and_then(|v| self.parties.get(&v.cle)).map_or(0, |p| p.niveau) }
    fn change(&mut self, qui: u16) { if let Some(v) = self.visiteurs.get_mut(&qui) { v.attend = v.place.is_some(); } }
    fn pret(&mut self, qui: u16) { if let Some(v) = self.visiteurs.get_mut(&qui) { v.attend = false; v.tire = false; v.saute = false; } }
    fn place(&self, qui: u16) -> Option<Place> { let v = self.visiteurs.get(&qui)?; v.place?; Some(Place { p: v.corps.p, lacet: v.regard.map_or(v.dernier.lacet, |r| r[0]), ..Default::default() }) }
    fn etat_de(&self, qui: u16, _: f64) -> Vec<Value> { let Some(p) = self.visiteurs.get(&qui).and_then(|v| self.parties.get(&v.cle)) else { return vec![] }; self.tout(p) }
    fn marche(&mut self, qui: u16, c: &mut Corps, k: &Commande, s: &Scene, t: f64) {
        let Some(v) = self.visiteurs.get_mut(&qui) else { return }; v.dernier = *k; v.tire |= k.boutons & pas::AGIR != 0; v.saute |= k.boutons & pas::SAUT != 0; if k.boutons >> 4 != 0 { v.choix = k.boutons >> 4; }
        let Some(p) = self.parties.get(&v.cle) else { return }; if v.immobile || v.place.is_none() { c.v = [0.0; 3]; v.corps = c.clone(); return; } let moi = v.place.unwrap() as u16 + 1;
        let l: Vec<Boite> = p.solides.iter().filter(|x| x.0 != moi && (x.1.a[0] - c.p[0]).abs() < 5.0 && (x.1.a[2] - c.p[2]).abs() < 5.0).map(|x| x.1.clone()).collect();
        let quand = if k.heure == 0.0 { t } else { k.heure.clamp(t - 0.35, t + 0.1) }; let f = arbre::pas_arbre(c, k, &s.reglages, s.arbre.as_ref().unwrap(), &l, &|h| p.montres.get(&h).map_or((0.0, 0.0), |m| (m.a(quand), m.v))); if f.bute != [0.0; 3] { v.bute = f.bute; } v.corps = c.clone();
    }
    fn corrige(&mut self, qui: u16, c: &mut Corps) { if let Some(n) = self.visiteurs.get_mut(&qui).and_then(|v| v.remis.take()) { *c = n; } }
    // --- Tic : dans une partie où quelqu'un joue, la même tant qu'elle dure ; sinon là où quelqu'un regarde. Le moteur ne le connaît pas : rien ne le blesse ---
    fn tic_lieu(&mut self) -> usize {
        let rang = |k: &str, p: &Partie| if p.places.iter().any(|x| x.is_some()) { 0 } else if self.visiteurs.values().any(|v| v.cle == k) { 1 } else { 2 }; let ici = self.parties.get(&self.chez).map_or(3, |p| rang(&self.chez, p));
        if ici > 0 { if let Some(k) = self.parties.iter().map(|(k, p)| (rang(k, p), p.mode == 0, k)).filter(|x| x.0 < ici.min(2)).min().map(|x| x.2.clone()) { self.chez = k; } } self.parties.get(&self.chez).map_or(0, |p| p.niveau)
    }
    fn faille(&self, qui: u16, _: &Corps) -> bool { self.visiteurs.get(&qui).is_some_and(|v| !v.immobile && v.place.is_some()) }
    fn essai(&mut self, qui: u16, c: &mut Corps, k: &Commande, s: &Scene, t: f64) {
        let Some(p) = self.visiteurs.get(&qui).and_then(|v| self.parties.get(&v.cle)) else { return }; arbre::pas_arbre(c, k, &s.reglages, s.arbre.as_ref().unwrap(), &[], &|h| p.montres.get(&h).map_or((0.0, 0.0), |m| (m.a(t), m.v)));
    }
    fn ensemble(&self, a: u16, b: u16) -> bool { match (self.visiteurs.get(&a), self.visiteurs.get(&b)) { (Some(a), Some(b)) => a.cle == b.cle, _ => false } }
    fn tic_voit(&self, qui: u16) -> bool { self.visiteurs.get(&qui).is_some_and(|v| v.cle == self.chez) }
    fn tic_marche(&mut self, c: &mut Corps, k: &Commande, r: &pas::Reglages, s: &Scene, t: f64) {
        let (a, vide) = (s.arbre.as_ref().unwrap(), HashMap::new()); let (l, m): (Vec<Boite>, _) = self.parties.get(&self.chez).map_or((vec![], &vide), |p| (p.solides.iter().filter(|x| (x.1.a[0] - c.p[0]).abs() < 5.0 && (x.1.a[2] - c.p[2]).abs() < 5.0).map(|x| x.1.clone()).collect(), &p.montres));
        arbre::pas_arbre(c, k, r, a, &l, &|h| m.get(&h).map_or((0.0, 0.0), |m| (m.a(t), m.v)));
    }
    fn figures(&self, qui: u16) -> Option<(u64, f64, &[Figure])> { let v = self.visiteurs.get(&qui)?; let p = self.parties.get(&v.cle)?; Some((p.version, p.heure, &v.figures)) }
    fn poses(&self, qui: u16) -> Option<(u64, f64, &[Pose])> { let v = self.visiteurs.get(&qui)?; let p = self.parties.get(&v.cle)?; Some((p.version, p.heure, &v.poses)) }
}
const _: Option<Chose> = None;
