//! Un univers en dossier. `univers.json` dit ce que le monde ne dit pas ; `programme` est un programme à part, dans n'importe quel langage :
//! il lit une ligne de JSON par événement et répond de même. S'il s'arrête, le monde reste ouvert, sans vie.
use crate::{forme::{Dessin, Forme, Matiere}, monde, pas::{self, Commande, Corps}, serveur::{Envoi, Figure, Place, Scene, Univers}};
use serde_json::{json, Value};
use std::{collections::{BTreeMap, HashMap}, io::{BufRead, BufReader, Write}, path::Path, process::{Child, Command, Stdio}, sync::mpsc};

#[derive(Clone, Copy)] struct Horloge { odo: f64, t0: f64, v: f64 }
pub struct Monde { scene: Option<Scene>, horloges: BTreeMap<u16, Horloge>, joueurs: BTreeMap<u16, ([f64; 3], f32)>, places: HashMap<u16, Place>, enfant: Option<Child>, vers: Option<mpsc::SyncSender<String>>, de: Option<mpsc::Receiver<Value>>, dernier: f64 }

fn fichiers(d: &Path, ext: &str) -> Vec<(String, std::path::PathBuf)> { let mut l: Vec<_> = std::fs::read_dir(d).into_iter().flatten().flatten().map(|e| e.path()).filter(|p| p.extension().is_some_and(|e| e.eq_ignore_ascii_case(ext))).filter_map(|p| Some((p.file_stem()?.to_str()?.chars().take(40).collect(), p.clone()))).collect(); l.sort(); l }
/// Les sons (`sons/NOM.wav`) et les formes à part (`formes/NOM.glb`) du dossier.
pub fn sons(d: &Path, s: &mut Scene) -> Result<(), String> {
    for (n, p) in fichiers(&d.join("sons"), "wav") { s.sons.insert(n, std::fs::read(&p).map_err(|e| format!("{} : {e}", p.display()))?); }
    for (k, (n, p)) in fichiers(&d.join("formes"), "glb").into_iter().enumerate() { let (f, i) = monde::forme(&p, &format!("f{k}_")).map_err(|e| format!("{} : {e}", p.display()))?; s.formes.insert(n, f); s.images.extend(i); } Ok(())
}
fn lancer(p: &str, d: &Path) -> std::io::Result<Child> {
    let qui: Vec<Vec<&str>> = match Path::new(p).extension().and_then(|e| e.to_str()) { Some("py") => vec![vec!["python3", "-u"], vec!["python", "-u"], vec!["py", "-u"]], Some("js" | "mjs") => vec![vec!["node"]], _ => vec![vec![]] }; let mut e = std::io::Error::other("programme"); let f = d.join(p).canonicalize()?;
    for q in qui { let mut c = match q.first() { Some(x) => { let mut c = Command::new(x); c.args(&q[1..]).arg(&f); c } None => Command::new(&f) }; match c.current_dir(d).stdin(Stdio::piped()).stdout(Stdio::piped()).spawn() { Ok(c) => return Ok(c), Err(x) => e = x } } Err(e)
}
impl Monde {
    pub fn new(s: Scene, plus: &Value, d: &Path) -> Result<Self, String> {
        let horloges = s.decor["horloges"].as_array().into_iter().flatten().filter_map(|x| Some((x[0].as_u64()? as u16, Horloge { odo: 0.0, t0: 0.0, v: x[1].as_f64()? }))).collect(); let mut m = Self { scene: Some(s), horloges, joueurs: BTreeMap::new(), places: HashMap::new(), enfant: None, vers: None, de: None, dernier: 0.0 };
        if let Some(p) = plus["programme"].as_str() { let mut c = lancer(p, d).map_err(|e| format!("{p} : {e}"))?; let (a, b) = mpsc::sync_channel::<String>(1024); let (x, y) = mpsc::sync_channel(4096); let (mut i, o) = (c.stdin.take().unwrap(), c.stdout.take().unwrap());
            std::thread::spawn(move || { for l in b { if i.write_all(l.as_bytes()).and_then(|_| i.write_all(b"\n")).and_then(|_| i.flush()).is_err() { break; } } });
            std::thread::spawn(move || { for l in BufReader::new(o).lines() { let Ok(l) = l else { break }; if l.trim().is_empty() { continue; } match serde_json::from_str::<Value>(&l) { Ok(v) if v.is_object() => { if x.send(v).is_err() { return; } } _ => println!("programme : {l}") } } eprintln!("Le programme de cet univers s'est arrêté : le monde reste ouvert."); });
            m.enfant = Some(c); m.vers = Some(a); m.de = Some(y); } Ok(m)
    }
    fn dire(&self, v: Value) { if let Some(t) = &self.vers { let _ = t.try_send(v.to_string()); } }
    fn regler(&mut self, h: u16, v: f64, t: f64, e: &mut Envoi) { let x = self.horloges.entry(h).or_insert(Horloge { odo: 0.0, t0: t, v: 0.0 }); *x = Horloge { odo: x.odo + x.v * (t - x.t0), t0: t, v }; e.tous.push(json!({"t": "e", "h": [heure(h, x)]})); }
}
fn heure(k: u16, x: &Horloge) -> Value { json!([k, (x.odo * 1e4).round() / 1e4, (x.t0 * 1e4).round() / 1e4, x.v]) }
impl Drop for Monde { fn drop(&mut self) { if let Some(c) = &mut self.enfant { let _ = c.kill(); let _ = c.wait(); } } }
impl Univers for Monde {
    fn scene(&self) -> Scene { unreachable!() }
    fn scene_de(&mut self, _: usize) -> Scene { self.scene.take().expect("une seule fois") }
    fn tour(&mut self, t: f64, e: &mut Envoi) {
        let l: Vec<Value> = self.de.iter().flat_map(|r| r.try_iter().take(256)).collect();
        for v in l { let qui = v["qui"].as_u64().map(|x| x as u16); match v["t"].as_str() {
            Some("horloge") => { if let (Some(h), Some(x)) = (v["h"].as_u64(), v["v"].as_f64()) { if h < 65536 && x.is_finite() { self.regler(h as u16, x, t, e); } } }
            Some("place") => { let a: Vec<f64> = v["p"].as_array().into_iter().flatten().filter_map(|x| x.as_f64()).collect(); if let (Some(q), &[x, y, z]) = (qui, a.as_slice()) { self.places.insert(q, Place { p: [x, y, z], lacet: v["lacet"].as_f64().unwrap_or(0.0) as f32, ..Default::default() }); } }
            // le reste est un message du protocole (menu, voile, calques…), pour un joueur ou pour tous
            Some(_) => { let mut m = v.clone(); m.as_object_mut().unwrap().remove("qui"); match qui { Some(q) => e.un.push((q, m)), None => e.tous.push(m) } } None => {} } }
        if self.vers.is_some() && !self.joueurs.is_empty() && t - self.dernier >= 0.1 { self.dernier = t; self.dire(json!({"t": "tour", "heure": t, "joueurs": self.joueurs.iter().map(|(q, (p, l))| json!({"qui": q, "p": p, "lacet": l})).collect::<Vec<_>>()})); }
    }
    fn geste(&mut self, qui: u16, c: &Corps, _: f64, g: &Value, _: &mut Envoi) { let mut v = json!({"t": "geste", "qui": qui, "p": c.p}); for k in ["cible", "menu", "bouton"] { if let Some(x) = g[k].as_str() { v[k] = json!(x.chars().take(40).collect::<String>()); } } self.dire(v); }
    fn etat(&self, _: f64) -> Vec<Value> { if self.horloges.is_empty() { vec![] } else { vec![json!({"t": "e", "tout": true, "h": self.horloges.iter().map(|(k, x)| heure(*k, x)).collect::<Vec<_>>(), "n": []})] } }
    fn vitesse(&self, h: u16) -> f64 { self.horloges.get(&h).map_or(0.0, |x| x.v) }
    fn arrive(&mut self, qui: u16, visiteur: &str, porte: &str) { self.dire(json!({"t": "regarde", "qui": qui, "visiteur": visiteur, "porte": porte})); }
    fn entre(&mut self, qui: u16, c: &mut Corps, l: f32, _: f64, _: &mut Envoi) { self.joueurs.insert(qui, (c.p, l)); self.dire(json!({"t": "entre", "qui": qui, "p": c.p})); }
    fn sort(&mut self, qui: u16, _: f64, _: &mut Envoi) { self.joueurs.remove(&qui); self.places.remove(&qui); self.dire(json!({"t": "sort", "qui": qui})); }
    fn marche(&mut self, qui: u16, c: &mut Corps, k: &Commande, s: &Scene, _: f64) { pas::pas(c, k, &s.reglages, &s.boites, &|x| self.vitesse(x)); if let Some(j) = self.joueurs.get_mut(&qui) { *j = (c.p, k.lacet); } }
    fn corrige(&mut self, qui: u16, c: &mut Corps) { if let Some(p) = self.places.remove(&qui) { *c = Corps { p: p.p, ..Default::default() }; } }
    fn figures(&self, _: u16) -> Option<(u64, f64, &[Figure])> { None }
}

/// `univers neuf NOM` : un monde qui tourne déjà, à remplacer morceau par morceau.
pub fn neuf(nom: &str) -> Result<(), String> {
    let d = Path::new(nom); if d.exists() { return Err(format!("{nom} existe déjà")); } let e = |e: std::io::Error| e.to_string(); std::fs::create_dir_all(d.join("formes")).map_err(e)?; std::fs::create_dir_all(d.join("sons")).map_err(e)?;
    let une = |f: &dyn Fn(&mut Dessin)| { let mut x = Dessin::new(); f(&mut x); Forme { matieres: vec![Matiere::new("mat", 0.0, 0.85)], niveaux: vec![x], ..Default::default() }.glb(0, true) };
    let monde = une(&|x| { x.teinte(0x7fa65a).boite([-20.0, -0.5, -20.0], [20.0, 0.0, 20.0], 0.0).teinte(0xb9b2a3).boite([5.0, 0.0, 6.0], [9.0, 0.5, 10.0], 0.04).boite([6.0, 0.5, 7.0], [9.0, 1.0, 10.0], 0.04).boite([-0.25, 0.0, 8.7], [0.25, 1.0, 9.2], 0.04).teinte(0x8a6242).boite([-0.2, 0.0, 11.8], [0.2, 4.0, 12.2], 0.03); for (a, b) in [(-12.0, 9.0), (-9.0, -11.0), (13.0, -6.0), (14.0, 15.0), (-15.0, 0.0)] { x.teinte(0x6b4a30).cylindre([a, 0.0, b], 1, 0.22, 1.8, 10).teinte(0x3f7d43).boule([a, 2.7, b], 1.4, 12); } });
    let moulin = une(&|x| { x.teinte(0xf0e6cf); for k in 0..2 { let q = 2.6; if k == 0 { x.boite([-q, -0.18, -0.04], [q, 0.18, 0.04], 0.01); } else { x.boite([-0.18, -q, -0.04], [0.18, q, 0.04], 0.01); } } x.teinte(0xc8452f).boule([0.0; 3], 0.3, 12); });
    let titre: String = d.file_name().map_or(nom.into(), |x| x.to_string_lossy().into_owned()); let j = json!({"nom": titre, "programme": "programme.py", "depart": [0.0, 0.05, -4.0], "portes": [{"id": "monde", "p": [0.0, 0.0, -8.0], "yaw": 0.0}], "decor": {"horloges": [[1, 1.0]], "instances": [{"f": "moulin", "p": [0.0, 4.0, 11.6], "m": {"h": 1, "genre": "tourne", "axe": [0, 0, 1], "k": 1.2}}], "cibles": [{"id": "levier", "p": [0.0, 1.0, 9.0], "r": 0.6, "texte": "Le moulin"}]}});
    for (f, b) in [("monde.glb", monde), ("formes/moulin.glb", moulin), ("univers.json", serde_json::to_vec_pretty(&j).unwrap()), ("programme.py", include_bytes!("programme.py").to_vec())] { std::fs::write(d.join(f), b).map_err(e)?; }
    println!("{nom} est prêt :\n  univers {nom}                 l'ouvrir\n  {nom}/monde.glb               ton monde, exporté de Blender, Godot, Unity…\n  {nom}/formes/, sons/          ce qui bouge, ce qui s'entend\n  {nom}/univers.json            la porte, le départ, ce qui tourne, ce qu'on touche\n  {nom}/programme.py            ce qui se passe quand on touche (retire « programme » de univers.json si rien ne se passe)"); Ok(())
}
