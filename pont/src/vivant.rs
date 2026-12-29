//! Héberger en direct : la partie d'un jeu qui tourne devient un univers. Le moteur donne ses formes, ses murs, puis à chaque image la place de ce qui bouge ;
//! ici, tout le reste : le format, le réseau, les invitations, la marche des visiteurs, ce qui a changé et pour qui. Les règles du jeu restent dans le jeu.
//! Repère du moteur : mètres, Y vers le haut, main droite. L'univers, lui, a sa porte en 0 : on décale ici, le moteur n'en sait rien.
use crate::{interne, sur, texte, Monde};
use nexus_scene::{brut::{self, Brut}, choses::{Chose, PoseOs, SOLIDE}, forme::Forme, hote, lecture::Sommet, monde, pas::{self, Boite, Commande, Corps, Reglages}, serveur::{self, Envoi, Neuves, Options, Ouvert, Porte, Scene, Univers}};
use serde_json::{json, Value};
use std::{collections::{BTreeMap, HashMap, VecDeque}, ffi::{c_char, CString}, ptr, sync::{Arc, Mutex}, time::{Duration, Instant}};

#[repr(C)] #[derive(Clone, Copy)] pub struct CMatiere { pub couleur: [f32; 4], pub lueur: [f32; 3], pub metal: f32, pub rugueux: f32, pub seuil: f32, /** Ce qu'a rendu nx_vivant_image ; −1 : aucune. */ pub image: i32, pub fondu: u8, pub double_face: u8, pub nu: u8, pub rien: u8 }
#[repr(C)] #[derive(Clone, Copy)] pub struct CPart { pub debut: u32, pub n: u32, pub matiere: u32 }
#[repr(C)] #[derive(Clone, Copy)] pub struct COs { pub parent: i32, pub p: [f32; 3], pub q: [f32; 4], pub e: [f32; 3], pub inverse: [f32; 12] }
#[repr(C)] pub struct CForme { pub sommets: *const Sommet, pub n: u32, pub indices: *const u32, pub ni: u32, pub parts: *const CPart, pub np: u32, pub matieres: *const CMatiere, pub nm: u32, pub os: *const COs, pub nos: u32, /** quatre par point */ pub liens: *const u16, pub poids: *const f32 }
#[repr(C)] #[derive(Clone, Copy)] pub struct CChose { pub id: u16, pub drapeaux: u16, /** Ce qu'a rendu nx_vivant_forme. */ pub forme: u32, pub p: [f32; 3], pub q: [f32; 4], pub e: [f32; 3], /** Sa boîte solide, dans les axes du monde, autour de p. */ pub bas: [f32; 3], pub haut: [f32; 3], pub os: u32, pub n_os: u32 }
#[repr(C)] #[derive(Clone, Copy)] pub struct CLumiere { pub p: [f32; 3], pub couleur: [f32; 3], pub force: f32, pub portee: f32, pub soleil: u32 }
#[repr(C)] #[derive(Clone, Copy, Default, Debug)] pub struct Visiteur { pub id: u32, pub p: [f32; 3], pub v: [f32; 3], pub lacet: f32, pub allure: u32, pub boutons: u32 }
/// Les bornes d'une scène ; le moteur demande avant de donner.
const FORMES: usize = 500; const IMAGES: usize = 250; const FIXES: usize = 100_000; const COTE: u32 = 1024;

#[derive(Default)] struct Partage { version: u64, quand: Option<Instant>, choses: Vec<Chose>, os: Vec<PoseOs>, dernieres: HashMap<u16, ([f32; 3], Instant, [f32; 3])>, neuves: Neuves, venus: BTreeMap<u16, Visiteur>, gestes: VecDeque<Value>, /** place, lacet, « le lui a-t-on dit ? » */ places: HashMap<u16, ([f64; 3], Option<f32>, bool)>, dire: Vec<(Option<u16>, Value)>, ouvert: Option<Ouvert>, souci: String, sons: Vec<(usize, Option<[f32; 3]>, f32, f32)> }
type P = Arc<Mutex<Partage>>;
/// Une forme rangée : son rang dans `decor.choses`, et quels os du moteur elle a gardés.
struct Rangee { nom: String, chose: u16, os: Vec<usize> }
pub struct Vivant { p: P, fin: Arc<tokio::sync::Notify>, texte: CString, venus: Vec<Visiteur>, o: Value, origine: [f64; 3], yaw: f64, scene: Option<Scene>, formes: Vec<Rangee>, images: Vec<String>, sons: usize, fixes: Vec<Value>, lumieres: Vec<Value>, cibles: Vec<Value>, tri: Vec<[[f64; 3]; 3]>, boites: Vec<Boite>, monde: *const Monde, visees: Arc<Mutex<Vec<(String, [f64; 3], f64)>>> }

fn liste<'a, T>(p: *const T, n: u32) -> &'a [T] { if p.is_null() || n == 0 { &[] } else { unsafe { std::slice::from_raw_parts(p, n as usize) } } }
fn a(x: f64) -> f64 { (x * 1e4).round() / 1e4 }
impl Vivant { fn ouvert(&self) -> bool { self.scene.is_none() } fn ici(&self, p: [f32; 3]) -> [f64; 3] { std::array::from_fn(|i| p[i] as f64 - self.origine[i]) } }

struct Chez { scene: Mutex<Option<Scene>>, p: P, origine: [f64; 3], version: u64, heure: f64, choses: Vec<Chose>, os: Vec<PoseOs>, murs: Vec<Boite>, vus: HashMap<u16, (f32, u8)>, visees: Arc<Mutex<Vec<(String, [f64; 3], f64)>>>, noms: HashMap<u16, String> }
impl Chez { fn dit(&self, v: Value) { let mut p = self.p.lock().unwrap(); if p.gestes.len() < 256 { p.gestes.push_back(v); } } }
impl Univers for Chez {
    fn scene(&self) -> Scene { self.scene.lock().unwrap().take().unwrap_or_default() }
    fn tour(&mut self, t: f64, e: &mut Envoi) {
        let mut p = self.p.lock().unwrap(); if p.version != self.version { self.version = p.version; self.choses.clone_from(&p.choses); self.os.clone_from(&p.os); self.heure = t - p.quand.map_or(0.0, |q| q.elapsed().as_secs_f64()).min(0.25); self.murs = self.choses.iter().filter(|c| c.drapeaux & SOLIDE != 0).map(|c| c.boite()).collect(); }
        for (qui, v) in p.dire.drain(..) { match qui { Some(q) => e.un.push((q, v)), None => e.tous.push(v) } }
        let s: Vec<Value> = p.sons.drain(..).map(|(s, q, v, d)| json!([s, q.map(|q| q.map(|x| a(x as f64))), v, d, t])).collect(); if !s.is_empty() { e.tous.push(json!({"t": "e", "s": s})); }
        let p = &mut *p; p.places.retain(|q, _| p.venus.contains_key(q)); for (q, (p, l, dit)) in &mut p.places { *dit = true; let mut v = json!({"t": "place", "p": p}); if let Some(l) = l { v["lacet"] = json!(l); } e.un.push((*q, v)); }
    }
    fn neuves(&mut self) -> Option<Neuves> { let mut p = self.p.lock().unwrap(); if p.neuves.formes.is_empty() && p.neuves.images.is_empty() { None } else { Some(std::mem::take(&mut p.neuves)) } }
    fn etat(&self, _: f64) -> Vec<Value> { vec![] }
    fn vitesse(&self, _: u16) -> f64 { 0.0 }
    fn choses(&self, _: u16) -> Option<(u64, f64, &[Chose], &[PoseOs])> { Some((self.version, self.heure, &self.choses, &self.os)) }
    fn arrive(&mut self, qui: u16, visiteur: &str, _: &str) { self.noms.insert(qui, visiteur.into()); self.dit(json!({"quoi": "regarde", "qui": qui, "visiteur": visiteur})); }
    fn entre(&mut self, qui: u16, _: &mut Corps, _: f32, _: f64, _: &mut Envoi) { let v = self.noms.get(&qui).cloned().unwrap_or_default(); self.dit(json!({"quoi": "entre", "qui": qui, "visiteur": v})); }
    fn marche(&mut self, qui: u16, c: &mut Corps, k: &Commande, s: &Scene, _: f64) {
        let pres: Vec<Boite> = self.murs.iter().filter(|b| (0..3).all(|i| b.a[i] - 4.0 < c.p[i] && b.b[i] + 4.0 > c.p[i])).cloned().collect(); pas::pas_choses(c, k, &s.reglages, &s.boites, &pres, &|_| 0.0);
        // tombé hors du monde : le moteur l'apprend, et il revient à l'arrivée (serveur.rs)
        if c.p[1] < s.fond { self.dit(json!({"quoi": "tombe", "qui": qui})); } self.vus.insert(qui, (k.lacet, k.boutons));
    }
    fn corrige(&mut self, qui: u16, c: &mut Corps) { let mut p = self.p.lock().unwrap(); if let Some((q, ..)) = p.places.get(&qui).copied().filter(|x| x.2) { p.places.remove(&qui); *c = Corps { p: q, sol: true, ..Default::default() }; } let allure = if !c.sol { 2 } else if c.v[0].hypot(c.v[2]) > 0.4 { 1 } else { 0 }; let (lacet, boutons) = self.vus.get(&qui).copied().unwrap_or((0.0, 0)); p.venus.insert(qui, Visiteur { id: qui as u32, p: std::array::from_fn(|i| (c.p[i] + self.origine[i]) as f32), v: std::array::from_fn(|i| (c.v[i] + c.porte[i]) as f32), lacet, allure, boutons: boutons as u32 }); }
    fn sort(&mut self, qui: u16, _: f64, _: &mut Envoi) { let mut p = self.p.lock().unwrap(); p.venus.remove(&qui); p.places.remove(&qui); drop(p); self.vus.remove(&qui); self.dit(json!({"quoi": "sort", "qui": qui})); }
    fn parti(&mut self, qui: u16) { self.noms.remove(&qui); }
    /// Tout vient de lui : une cible n'est transmise au jeu que s'il est à portée.
    fn geste(&mut self, qui: u16, c: &Corps, _: f64, g: &Value, _: &mut Envoi) {
        if let Some(m) = g["menu"].as_str() { self.dit(json!({"quoi": "menu", "qui": qui, "menu": m.chars().take(40).collect::<String>(), "bouton": g["bouton"].as_str().unwrap_or("").chars().take(40).collect::<String>()})); return; }
        let Some(k) = g["cible"].as_str() else { return }; let l = self.visees.lock().unwrap(); let Some((_, p, r)) = l.iter().find(|x| x.0 == k) else { return }; let d = (0..3).map(|i| (p[i] - c.p[i] - if i == 1 { 1.0 } else { 0.0 }).powi(2)).sum::<f64>().sqrt(); if d < r + 5.0 { drop(l); self.dit(json!({"quoi": "agit", "qui": qui, "cible": k})); }
    }
}

/// `options` : {nom, id, invitation, nouveau_code, seul, voisins: {nom: clé} (un serveur réglé à la main), porte: [x, y, z], yaw (degrés, par où l'on arrive), ciel, brouillard, voyageur: {marche, course, saut, gravite, …}}.
#[no_mangle] pub extern "C" fn nx_vivant_creer(m: *mut Monde, options: *const c_char) -> *mut Vivant { let monde = m as *const Monde; sur(m, ptr::null_mut(), |_| {
    let o: Value = serde_json::from_str(texte(options)).unwrap_or(Value::Null); let n = |i: usize| o["porte"][i].as_f64().filter(|x| x.is_finite()).unwrap_or(0.0); let origine = [n(0), n(1), n(2)]; let yaw = o["yaw"].as_f64().filter(|x| x.is_finite()).unwrap_or(0.0).rem_euclid(360.0);
    let mut scene = Scene::default(); scene.formes.insert("voyageur".into(), monde::voyageur());
    Box::into_raw(Box::new(Vivant { p: Default::default(), fin: Default::default(), texte: Default::default(), venus: vec![], o, origine, yaw, scene: Some(scene), formes: vec![], images: vec![], sons: 0, fixes: vec![], lumieres: vec![], cibles: vec![], tri: vec![], boites: vec![], monde, visees: Default::default() })) }) }

/// Quatre octets par point. Rend son numéro, ou −1 si la scène est pleine. Se donne aussi pendant la partie.
#[no_mangle] pub extern "C" fn nx_vivant_image(v: *mut Vivant, l: u32, h: u32, rgba: *const u8) -> i32 { sur(v, -1, |v| {
    if v.images.len() >= IMAGES || rgba.is_null() || l > 16384 || h > 16384 { return -1; } let Ok(b) = brut::png(l, h, liste(rgba, l * h * 4), COTE) else { return -1 }; let n = format!("m{}", v.images.len()); if let Some(s) = &mut v.scene { s.images.insert(n.clone(), b); } else { v.p.lock().unwrap().neuves.images.insert(n.clone(), b); } v.images.push(n); v.images.len() as i32 - 1 }) }
/// Rend son numéro, ou −1 : trop de formes, ou abîmée. Se donne aussi pendant la partie : les visiteurs la reçoivent aussitôt.
#[no_mangle] pub extern "C" fn nx_vivant_forme(v: *mut Vivant, f: *const CForme) -> i32 { if f.is_null() { return -1; } let f = unsafe { &*f }; sur(v, -1, |v| {
    if v.formes.len() >= FORMES { return -1; } let mut b = Brut { sommets: liste(f.sommets, f.n).to_vec(), indices: liste(f.indices, f.ni).to_vec(), parts: liste(f.parts, f.np).iter().map(|p| (p.debut, p.n, p.matiere)).collect(), ..Default::default() };
    b.matieres = liste(f.matieres, f.nm).iter().map(|m| brut::Matiere { couleur: m.couleur, lueur: m.lueur, metal: m.metal, rugueux: m.rugueux, seuil: m.seuil, image: usize::try_from(m.image).ok().and_then(|i| v.images.get(i).cloned()), fondu: m.fondu != 0, double: m.double_face != 0, nu: m.nu != 0 }).collect();
    if f.nos > 0 && !f.liens.is_null() && !f.poids.is_null() { b.os = liste(f.os, f.nos).iter().map(|o| brut::Os { parent: o.parent, p: o.p, q: o.q, e: o.e, inverse: o.inverse }).collect(); let (l, w) = (liste(f.liens, f.n * 4), liste(f.poids, f.n * 4)); b.liens = l.chunks(4).zip(w.chunks(4)).map(|(l, w)| (l.try_into().unwrap(), w.try_into().unwrap())).collect(); }
    let r = b.ranger_os().and_then(|os| Ok((os, b.forme()?))); let (os, forme): (Vec<usize>, Forme) = match r { Ok(x) => x, Err(e) => { v.p.lock().unwrap().souci = format!("une forme laissée : {e}"); return -1; } };
    let nom = format!("f{:03}", v.formes.len()); let chose = v.formes.len() as u16; if let Some(s) = &mut v.scene { s.formes.insert(nom.clone(), forme); } else { let mut p = v.p.lock().unwrap(); p.neuves.formes.insert(nom.clone(), forme); p.neuves.choses.push(nom.clone()); } v.formes.push(Rangee { nom, chose, os }); chose as i32 }) }
/// Une chose qui ne bougera jamais. `m` : trois lignes de quatre. Faux : trop tard ou trop. L'échelle doit être la même partout ; sinon, donner la forme déjà étirée.
#[no_mangle] pub extern "C" fn nx_vivant_fixe(v: *mut Vivant, forme: u32, m: *const f32) -> bool { if m.is_null() { return false; } let m = liste(m, 12); sur(v, false, |v| {
    if v.ouvert() || v.fixes.len() >= FIXES || m.iter().any(|x| !x.is_finite()) { return false; } let Some(f) = v.formes.get(forme as usize) else { return false }; let e = (m[0] * m[0] + m[4] * m[4] + m[8] * m[8]).sqrt(); if e < 1e-4 { return false; } let q = quaternion(std::array::from_fn(|i| m[i / 3 * 4 + i % 3] / e)); let p = v.ici([m[3], m[7], m[11]]);
    v.fixes.push(json!({"f": f.nom, "p": p.map(a), "r": q.map(|x| a(x as f64)), "e": a(e as f64)})); true }) }
fn quaternion(m: [f32; 9]) -> [f32; 4] { let t = m[0] + m[4] + m[8]; nexus_scene::forme::droit(if t > 0.0 { let s = (t + 1.0).sqrt() * 2.0; [(m[7] - m[5]) / s, (m[2] - m[6]) / s, (m[3] - m[1]) / s, s / 4.0] } else if m[0] > m[4] && m[0] > m[8] { let s = (1.0 + m[0] - m[4] - m[8]).sqrt() * 2.0; [s / 4.0, (m[1] + m[3]) / s, (m[2] + m[6]) / s, (m[7] - m[5]) / s] } else if m[4] > m[8] { let s = (1.0 + m[4] - m[0] - m[8]).sqrt() * 2.0; [(m[1] + m[3]) / s, s / 4.0, (m[5] + m[7]) / s, (m[2] - m[6]) / s] } else { let s = (1.0 + m[8] - m[0] - m[4]).sqrt() * 2.0; [(m[2] + m[6]) / s, (m[5] + m[7]) / s, s / 4.0, (m[3] - m[1]) / s] }) }
/// Les murs et les sols qui ne bougent pas : des triangles, neuf nombres chacun, déjà à leur place. Avant l'ouverture.
#[no_mangle] pub extern "C" fn nx_vivant_murs(v: *mut Vivant, t: *const f32, n: u32) { sur(v, (), |v| { if v.ouvert() { return; } for t in liste(t, n * 9).chunks_exact(9) { if t.iter().all(|x| x.is_finite() && x.abs() < 1e5) { v.tri.push([0, 3, 6].map(|k| v.ici([t[k], t[k + 1], t[k + 2]]))); } } }) }
/// Des murs déjà en boîtes, droites dans les axes du monde : six nombres chacune, le coin bas puis le coin haut. Pour un moteur qui sait tailler lui-même ses grands sols, au pas qu'il veut. S'ajoutent aux triangles. Avant l'ouverture.
#[no_mangle] pub extern "C" fn nx_vivant_boites(v: *mut Vivant, b: *const f32, n: u32) { sur(v, (), |v| { if v.ouvert() { return; } for b in liste(b, n * 6).chunks_exact(6) { if v.boites.len() >= monde::BOITES * 2 { return; } if b.iter().all(|x| x.is_finite() && x.abs() < 1e5) && (0..3).all(|i| b[i] < b[i + 3]) { let x = Boite { a: v.ici([b[0], b[1], b[2]]), b: v.ici([b[3], b[4], b[5]]), h: 0, dir: [0.0; 3] }; v.boites.push(x); } } }) }
#[no_mangle] pub extern "C" fn nx_vivant_lumiere(v: *mut Vivant, l: *const CLumiere) { if l.is_null() { return; } let l = unsafe { *l }; sur(v, (), |v| { if v.lumieres.len() < 500 { let p = if l.soleil != 0 { l.p.map(|x| x as f64) } else { v.ici(l.p) }.map(a); v.lumieres.push(json!({"genre": if l.soleil != 0 { "soleil" } else { "point" }, if l.soleil != 0 { "dir" } else { "p" }: p, "couleur": l.couleur.map(|x| x.clamp(0.0, 1.0)), "force": l.force, "portee": l.portee})); } }) }
/// Une voix, 16 bits. Rend son numéro, ou −1. Avant l'ouverture.
#[no_mangle] pub extern "C" fn nx_vivant_son(v: *mut Vivant, hz: u32, ondes: *const i16, n: u32) -> i32 { sur(v, -1, |v| { let i = v.sons; if i >= 200 || n == 0 { return -1; } let Some(s) = &mut v.scene else { return -1 }; s.sons.insert(format!("s{i:03}"), brut::wav(hz, liste(ondes, n))); v.sons += 1; i as i32 }) }
/// Ce dont un visiteur peut se servir. `id` revient tel quel dans le geste. Avant l'ouverture.
#[no_mangle] pub extern "C" fn nx_vivant_cible(v: *mut Vivant, id: *const c_char, p: *const f32, r: f32, mot: *const c_char) { let (id, mot) = (texte(id).to_string(), texte(mot).to_string()); let p: [f32; 3] = std::array::from_fn(|i| unsafe { *p.add(i) }); sur(v, (), |v| { if v.ouvert() || v.cibles.len() >= 4000 || id.is_empty() || id.chars().count() > 40 { return; } let p = v.ici(p); v.cibles.push(json!({"id": id, "p": p.map(a), "r": r.clamp(0.1, 20.0), "texte": mot})); v.visees.lock().unwrap().push((id, p, r as f64)); }) }

/// Tout est donné : l'univers s'ouvre, en arrière-plan (les murs peuvent demander quelques secondes). nx_vivant_etat dit la suite.
#[no_mangle] pub extern "C" fn nx_vivant_ouvrir(v: *mut Vivant) -> bool { sur(v, false, |v| {
    let Some(mut s) = v.scene.take() else { return false }; let m = unsafe { &*v.monde }; let o = v.o.clone(); let x = |k: &str, d: f64, lo: f64, hi: f64| o["voyageur"][k].as_f64().filter(|x| x.is_finite()).unwrap_or(d).clamp(lo, hi); let d = Reglages::default();
    s.reglages = Reglages { largeur: x("largeur", d.largeur, 0.1, 4.0), hauteur: x("hauteur", d.hauteur, 0.3, 8.0), oeil: x("oeil", d.oeil, 0.1, 8.0), marche: x("marche", d.marche, 0.0, 60.0), course: x("course", d.course, 0.0, 60.0), saut: x("saut", d.saut, 0.0, 60.0), gravite: x("gravite", d.gravite, 0.0, 200.0), marche_haute: x("marche_haute", d.marche_haute, 0.0, 4.0), ..d };
    if !v.lumieres.iter().any(|l| l["genre"] == "soleil") && o["sans_soleil"] != json!(true) { v.lumieres.insert(0, json!({"genre": "soleil", "dir": [-0.45, -0.75, 0.48], "couleur": [1.0, 0.95, 0.86], "force": 3.0})); }
    let nom: String = o["nom"].as_str().unwrap_or("Un jeu").chars().filter(|c| !c.is_control()).take(40).collect(); s.nom = nom.clone(); s.voyageur = "voyageur"; s.commandes = json!([{"id": "agir", "nom": "Utiliser"}]); /* « yaw » est le côté où l'on se tient ; une porte de scène regarde celui qui arrive par l'autre bout, on en sort donc à l'opposé */ s.portes = vec![Porte { id: "jeu", p: [0.0; 3], yaw: (v.yaw + 180.0).rem_euclid(360.0) }]; let (si, co) = v.yaw.to_radians().sin_cos(); s.depart = [-si * 1.5, 0.05, co * 1.5];
    s.decor = json!({"instances": std::mem::take(&mut v.fixes), "lumieres": v.lumieres, "cibles": v.cibles, "choses": v.formes.iter().map(|f| f.nom.clone()).collect::<Vec<_>>()}); for k in ["ciel", "brouillard"] { if o[k].is_object() { s.decor[k] = o[k].clone(); } }
    // l'image du ciel : le rang d'une nx_vivant_image
    if let Some(n) = o["ciel"]["image"].as_u64() { match v.images.get(n as usize) { Some(i) => s.decor["ciel"]["image"] = json!(i), None => { s.decor["ciel"].as_object_mut().unwrap().remove("image"); } } }
    let (p, fin, (tri, donnees), origine, visees, salon, seul) = (v.p.clone(), v.fin.clone(), (std::mem::take(&mut v.tri), std::mem::take(&mut v.boites)), v.origine, v.visees.clone(), m.salon.clone(), m.seul || o["seul"] == json!(true));
    m.rt.spawn(async move { let q = p.clone(); let r: Result<(), String> = async {
        let (boites, gros) = tokio::task::spawn_blocking(move || -> Result<_, String> { let (mut b, gros) = if tri.is_empty() { (vec![], 0.0) } else { monde::solides(&tri, Some([0.0, 0.0])).map_err(|e| e.to_string())? }; b.extend(donnees); Ok((b, gros)) }).await.map_err(|e| e.to_string())??; if monde::sol(&boites, [0.0; 3], 1.5).is_none() { return Err("la porte n'est pas posée sur un sol".into()); }
        // de grosses boîtes font de hautes marches d'une pente douce : on les monte sans sauter
        if gros >= 0.75 { s.reglages.marche_haute = s.reglages.marche_haute.max(gros * 0.6); }
        // le plus haut sol sous un corps, à un mètre près : dans une pente, on naît dessus, jamais dedans
        let l = s.reglages.largeur / 2.0 - 0.01; let haut = |p: [f64; 3]| boites.iter().filter(|b| b.a[0] < p[0] + l && b.b[0] > p[0] - l && b.a[2] < p[2] + l && b.b[2] > p[2] - l && (b.b[1] - p[1]).abs() <= 1.0).map(|b| b.b[1]).reduce(f64::max); let y = haut([0.0; 3]).unwrap_or(0.0); for q in &mut s.portes { q.p[1] = y; } let d = s.depart; s.depart[1] += haut([d[0], y, d[2]]).unwrap_or(y); s.boites = boites;
        let q = p.clone(); let mut r = Options { id: hote::court(o["id"].as_str().unwrap_or(&nom)), ecoute: o["ecoute"].as_str().unwrap_or("127.0.0.1:0").into(), nom: Some(nom), salon, interne: Some(interne()), arreter: Some(fin), ouvert: Some(Box::new(move |x| q.lock().unwrap().ouvert = Some(x))), ..Default::default() };
        if !seul { hote::chez_soi(&mut r, o["invitation"] != json!(false), o["nouveau_code"] == json!(true)).map_err(|e| e.to_string())?; } else { r.interne = None; }
        for (k, x) in o["voisins"].as_object().into_iter().flatten() { if let Some(x) = x.as_str() { r.voisins.insert(k.clone(), x.into()); } }
        let u = Chez { scene: Mutex::new(Some(s)), p: p.clone(), origine, version: 0, heure: 0.0, choses: vec![], os: vec![], murs: vec![], vus: HashMap::new(), visees, noms: HashMap::new() }; serveur::servir(Box::new(u), r).await.map_err(|e| e.to_string()) }.await;
        let mut q = q.lock().unwrap(); q.ouvert = None; q.venus.clear(); if let Err(e) = r { q.souci = e; } }); true }) }

/// À chaque image du jeu (ou moins souvent) : tout ce qui bouge en ce moment, en entier. Ce qui n'y est plus disparaît chez les visiteurs. `os` : la place de chaque os par rapport à son parent, dans l'ordre donné à nx_vivant_forme.
#[no_mangle] pub extern "C" fn nx_vivant_choses(v: *mut Vivant, l: *const CChose, n: u32, os: *const PoseOs, nos: u32) { sur(v, (), |v| {
    let (l, os) = (liste(l, n), liste(os, nos)); let ici = Instant::now(); let mut p = v.p.lock().unwrap(); let p = &mut *p; p.choses.clear(); p.os.clear();
    for c in l { let Some(f) = v.formes.get(c.forme as usize) else { continue }; if p.choses.len() >= nexus_scene::choses::CHOSES || c.p.iter().chain(&c.q).chain(&c.e).chain(&c.bas).chain(&c.haut).any(|x| !x.is_finite()) { continue; } let q: [f32; 3] = std::array::from_fn(|i| (c.p[i] as f64 - v.origine[i]) as f32); if q.iter().any(|x| x.abs() > 9e4) { continue; }
        // sa vitesse : ce qu'elle a fait en un dixième de seconde
        let mut vit = [0.0; 3]; if c.drapeaux & SOLIDE as u16 != 0 { let d = p.dernieres.entry(c.id).or_insert((q, ici, [0.0; 3])); let dt = (ici - d.1).as_secs_f32(); if c.drapeaux & 2 != 0 || dt > 0.5 { *d = (q, ici, [0.0; 3]); } else if dt >= 0.045 { *d = (q, ici, std::array::from_fn(|i| ((q[i] - d.0[i]) / dt).clamp(-100.0, 100.0))); } vit = d.2; }
        let de = p.os.len() as u32; if c.n_os > 0 { for i in &f.os { if let Some(o) = os.get(c.os as usize + i).filter(|_| *i < c.n_os as usize) { p.os.push(PoseOs { p: o.p.map(|x| if x.is_finite() { x } else { 0.0 }), q: nexus_scene::forme::droit(o.q.map(|x| if x.is_finite() { x } else { 0.0 })) }); } } }
        p.choses.push(Chose { id: c.id, f: f.chose, drapeaux: c.drapeaux as u8 & 3, p: q, q: nexus_scene::forme::droit(c.q), e: c.e, v: vit, bas: c.bas, haut: c.haut, os: (de, p.os.len() as u32 - de) }); }
    p.version += 1; p.quand = Some(ici); if p.version % 512 == 0 { let la: std::collections::HashSet<u16> = p.choses.iter().map(|c| c.id).collect(); p.dernieres.retain(|k, _| la.contains(k)); } }) }
/// Un bruit, maintenant. `p` nul : dans la tête de tous.
#[no_mangle] pub extern "C" fn nx_vivant_bruit(v: *mut Vivant, son: u32, p: *const f32, volume: f32, portee: f32) { sur(v, (), |v| { if son as usize >= v.sons { return; } let q = (!p.is_null()).then(|| { let q = v.ici(std::array::from_fn(|i| unsafe { *p.add(i) })); q.map(|x| x as f32) }); let mut p = v.p.lock().unwrap(); if p.sons.len() < 32 && volume.is_finite() && portee.is_finite() { p.sons.push((son as usize, q, volume, portee)); } }) }
/// Les visiteurs qui marchent ici. Bon jusqu'à l'appel suivant.
#[no_mangle] pub extern "C" fn nx_vivant_venus(v: *mut Vivant, n: *mut u32) -> *const Visiteur { unsafe { *n = 0; } sur(v, ptr::null(), |v| { v.venus = v.p.lock().unwrap().venus.values().copied().collect(); unsafe { *n = v.venus.len() as u32; } v.venus.as_ptr() }) }
/// Ce qu'a fait un visiteur, un à la fois, ou nul : {quoi, qui, …} ; quoi : regarde, entre, sort (visiteur : le même nom à chaque visite), agit (cible), menu (menu, bouton), tombe.
#[no_mangle] pub extern "C" fn nx_vivant_geste(v: *mut Vivant) -> *const c_char { sur(v, ptr::null(), |v| { let Some(g) = v.p.lock().unwrap().gestes.pop_front() else { return ptr::null() }; v.texte = CString::new(g.to_string()).unwrap_or_default(); v.texte.as_ptr() }) }
/// Les règles du jeu le déplacent. `lacet` : pas un nombre, il garde le sien.
#[no_mangle] pub extern "C" fn nx_vivant_placer(v: *mut Vivant, qui: u32, p: *const f32, lacet: f32) { let q: [f32; 3] = std::array::from_fn(|i| unsafe { *p.add(i) }); sur(v, (), |v| { if q.iter().all(|x| x.is_finite()) { let q = v.ici(q); v.p.lock().unwrap().places.insert(qui as u16, (q, lacet.is_finite().then_some(lacet), false)); } }) }
/// Un message du protocole (menu, voile, calques…), à lui ou, si `qui` est 0, à tous.
#[no_mangle] pub extern "C" fn nx_vivant_dire(v: *mut Vivant, qui: u32, json: *const c_char) { let j = serde_json::from_str::<Value>(texte(json)).ok().filter(|j| matches!(j["t"].as_str(), Some("menu" | "voile" | "corps" | "regard" | "calques"))); sur(v, (), |v| if let Some(j) = j { let mut p = v.p.lock().unwrap(); if p.dire.len() < 256 { p.dire.push(((qui != 0).then_some(qui as u16), j)); } }) }
/// {ouvert, invitation, nom, cle, port, souci, venus, formes, images, choses}
#[no_mangle] pub extern "C" fn nx_vivant_etat(v: *mut Vivant) -> *const c_char { sur(v, ptr::null(), |v| { let p = v.p.lock().unwrap(); let o = p.ouvert.clone().unwrap_or_default(); let j = json!({"ouvert": p.ouvert.is_some(), "invitation": o.invitation, "nom": o.nom, "cle": o.cle, "port": o.port, "souci": p.souci, "venus": p.venus.len(), "formes": v.formes.len(), "images": v.images.len(), "choses": p.choses.len()}); drop(p); v.texte = CString::new(j.to_string()).unwrap_or_default(); v.texte.as_ptr() }) }
/// Ferme : les visiteurs rentrent chez eux.
#[no_mangle] pub extern "C" fn nx_vivant_fermer(v: *mut Vivant) { if !v.is_null() { let v = unsafe { Box::from_raw(v) }; v.fin.notify_one(); let t = Instant::now(); while v.p.lock().map_or(false, |p| p.ouvert.is_some()) && t.elapsed() < Duration::from_millis(700) { std::thread::sleep(Duration::from_millis(5)); } } }
