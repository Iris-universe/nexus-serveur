//! Un univers sur un port : `POST /etat` (le courrier signé du multivers), `GET /f/EMPREINTE` (formes, sons, décor), `/scene` (WebSocket), le reste : la page web.
//! Le serveur tient les règles : il refait chaque pas des voyageurs, et ne croit d'eux que leurs touches.
use crate::{bagage::{self, Bagage, Cle}, forme::{Forme, V3}, pas::{self, Boite, Commande, Corps, Reglages}};
use futures_util::{SinkExt, StreamExt};
use hmac::{Hmac, Mac};
use serde_json::{json, Value};
use sha2::{Digest, Sha256};
use std::{collections::{BTreeMap, HashMap, HashSet, VecDeque}, io::Write, sync::{Arc, Mutex}, time::Instant};
use tokio::{io::{AsyncBufReadExt, AsyncReadExt, AsyncWriteExt, BufReader}, net::{TcpListener, TcpStream}, sync::mpsc, time::{timeout, Duration}};
use tokio_tungstenite::tungstenite::{protocol::WebSocketConfig, Message};

pub const VERSION: u32 = 1;
const VISITEURS: usize = 32;

/// Où l'on passe. `p` : le bas du passage, au milieu ; `yaw` en degrés, 0 = le passage fait face à +Z.
#[derive(Clone)] pub struct Porte { pub id: &'static str, pub p: [f64; 3], pub yaw: f64 }

/// Tout ce qui ne change pas : des données.
pub struct Scene {
    pub nom: String, pub formes: BTreeMap<String, Forme>, /** PNG, 2048 points de côté au plus. */ pub images: BTreeMap<String, Vec<u8>>, /** WAV. */ pub sons: BTreeMap<String, Vec<u8>>,
    /** instances, chemins, lumieres, ciel, brouillard, particules, sources, cibles : voir docs/SCENE.md */ pub decor: Value,
    pub boites: Vec<Boite>, pub reglages: Reglages, pub depart: [f64; 3], pub portes: Vec<Porte>, pub voyageur: &'static str, pub commandes: Value,
}
/// Ce qui part vers les joueurs.
#[derive(Default)] pub struct Envoi { pub tous: Vec<Value>, pub un: Vec<(u16, Value)> }
pub trait Univers: Send + 'static {
    fn scene(&self) -> Scene;
    /// 60 fois par seconde.
    fn tour(&mut self, heure: f64, e: &mut Envoi);
    /// Un voyageur a utilisé quelque chose, ou touché un menu : `quoi` et `cible` viennent de lui, à vérifier.
    fn geste(&mut self, qui: u16, corps: &Corps, heure: f64, geste: &Value, e: &mut Envoi);
    /// Ce qu'un nouveau venu doit savoir.
    fn etat(&self, heure: f64) -> Vec<Value>;
    /// L'univers d'où il vient raconte quelque chose de lui (Bagage). Une copie : ses affaires sont restées là-bas. Arrive une fois, juste après son entrée ; souvent jamais.
    fn bagage(&mut self, _qui: u16, _b: &Bagage, _heure: f64, _e: &mut Envoi) {}
    /// Il s'en va, par la porte ou coupé. Ce qu'on rend ici ({"nexus:cadeau": […]}) est signé et donné à l'univers d'où il venait, qui en fait ce qu'il veut. Null : rien.
    fn sortie(&mut self, _qui: u16, _heure: f64, _e: &mut Envoi) -> Value { Value::Null }
    /// À quelle allure va une horloge en ce moment.
    fn vitesse(&self, h: u16) -> f64;
}

/// Quatre versions du même monde. `Plat` : pas de 3D, une couleur et une boîte par forme.
#[derive(Clone, Copy, PartialEq, Eq, Hash, Debug)] pub enum Version { Fine, Moyenne, Legere, Plate }
impl Version {
    /// Selon ce que l'appareil dit de lui-même.
    fn pour(c: &Value) -> Self {
        let n = |k: &str, d: f64| c[k].as_f64().unwrap_or(d); if c["trois_d"] == json!(false) { return Version::Plate; }
        let (m, t, k) = (n("memoire_mo", 4096.0), n("triangles", 1e6), n("debit_kbps", 20_000.0));
        if m < 1500.0 || t < 200_000.0 || k < 1500.0 { Version::Legere } else if m < 3000.0 || t < 800_000.0 || k < 6000.0 { Version::Moyenne } else { Version::Fine }
    }
}
struct Fichier { genre: &'static str, gz: Vec<u8> }
struct Session { tx: mpsc::Sender<Message>, corps: Option<Corps>, file: VecDeque<Commande>, ack: u32, lacet: f32, budget: f64, entree: Instant, vu: HashMap<u16, ([f32; 4], u8)>, gestes: f64, saute: u32, /** Tiré pour ce passage : le seul bagage qu'on lui prendra le redit. */ jeton: String, /** À qui répondre : sa clé, et le nombre qu'il attend. */ retour: Option<(String, String)> }
struct Etat { sessions: HashMap<u16, Session>, suivant: u16, univers: Box<dyn Univers> }
struct Maison { etat: Mutex<Etat>, fichiers: HashMap<String, Fichier>, bienvenue: HashMap<Version, Value>, scene: Scene, debut: Instant, id: String, page: Option<&'static str>, entree: Mutex<String>, voisins: HashMap<String, String>, lien: Mutex<Option<Lien>>, cle: Cle, /** clé publique d'un voisin → son nom, dits par lui dans son courrier signé */ signataires: Mutex<HashMap<String, String>> }
pub struct Options { pub id: String, pub ecoute: String, /** Où un joueur nous joint, si ce n'est pas par la liaison. */ pub adresse: String, /** voisin → clé partagée (voisins.json) */ pub voisins: HashMap<String, String>, /** nexus-lien et le fichier de clé. */ pub lien: Option<(String, String)>, pub page: Option<&'static str> }

fn empreinte(b: &[u8]) -> String { hex::encode(Sha256::digest(b)) }
fn gz(b: &[u8]) -> Vec<u8> { let mut e = flate2::write::GzEncoder::new(vec![], flate2::Compression::best()); e.write_all(b).unwrap(); e.finish().unwrap() }
fn sorties(p: [f64; 3]) -> [f64; 3] { p.map(|x| (x * 1000.0).round() / 1000.0) }

pub async fn servir(u: Box<dyn Univers>, o: Options) -> std::io::Result<()> {
    let scene = u.scene(); let mut fichiers = HashMap::new(); let mut bienvenue = HashMap::new();
    let mut ranger = |b: Vec<u8>, genre| { let e = empreinte(&b); let z = gz(&b); let r = json!({"sha": e, "octets": b.len(), "gz": z.len()}); fichiers.insert(e, Fichier { genre, gz: z }); r };
    let decor = ranger(scene.decor.to_string().into_bytes(), "application/json"); let sons: BTreeMap<_, _> = scene.sons.iter().map(|(k, b)| (k.clone(), ranger(b.clone(), "audio/wav"))).collect();
    let images: BTreeMap<_, _> = scene.images.iter().map(|(k, b)| (k.clone(), ranger(b.clone(), "image/png"))).collect();
    let r = &scene.reglages; let boites: Vec<_> = scene.boites.iter().map(|b| if b.h == 0 { json!([b.a[0], b.a[1], b.a[2], b.b[0], b.b[1], b.b[2]]) } else { json!([b.a[0], b.a[1], b.a[2], b.b[0], b.b[1], b.b[2], b.h, b.dir[0], b.dir[1], b.dir[2]]) }).collect(); let boites = ranger(json!(boites).to_string().into_bytes(), "application/json");
    for v in [Version::Fine, Version::Moyenne, Version::Legere, Version::Plate] {
        let mut poids = 0; let f: BTreeMap<_, _> = scene.formes.iter().map(|(k, f)| (k.clone(), match v {
            Version::Plate => { let [a, z] = f.boite(); let (mut s, mut n) = ([0u64; 3], 0u64); for c in f.niveaux.last().unwrap().mailles.iter().flat_map(|m| &m.c) { for i in 0..3 { s[i] += c[i] as u64; } n += 1; } json!({"boite": [a, z], "couleur": s.map(|x| x / n.max(1))}) }
            _ => { let b = ranger(f.glb(v as usize, v != Version::Legere), "model/gltf-binary"); poids += b["gz"].as_u64().unwrap(); b } })).collect();
        println!("version {v:?} : {} formes, {} Ko", f.len(), poids / 1024);
        bienvenue.insert(v, json!({"t": "bienvenue", "scene": VERSION, "univers": o.id, "nom": scene.nom, "version": format!("{v:?}").to_lowercase(), "formes": f, "images": if matches!(v, Version::Fine | Version::Moyenne) { json!(images) } else { json!({}) }, "sons": sons, "decor": decor, "collisions": boites, "depart": scene.depart, "voyageur": {"forme": scene.voyageur, "largeur": r.largeur, "hauteur": r.hauteur, "oeil": r.oeil, "marche": r.marche, "course": r.course, "saut": r.saut, "gravite": r.gravite, "accel_sol": r.accel_sol, "accel_air": r.accel_air, "marche_haute": r.marche_haute},
            "portes": scene.portes.iter().map(|p| json!({"id": p.id, "p": p.p, "yaw": p.yaw})).collect::<Vec<_>>(), "commandes": scene.commandes}));
    }
    let cle = Cle::ouvrir(o.lien.as_ref().map(|x| x.1.as_str()))?; let l = TcpListener::bind(&o.ecoute).await?; let port = l.local_addr()?.port(); println!("{} : {}", o.id, l.local_addr()?);
    let m = Arc::new(Maison { etat: Mutex::new(Etat { sessions: HashMap::new(), suivant: 1, univers: u }), fichiers, bienvenue, scene, debut: Instant::now(), id: o.id, page: o.page, entree: Mutex::new(if o.adresse.is_empty() { format!("scene:127.0.0.1:{port}") } else { format!("scene:{}", o.adresse) }), voisins: o.voisins, lien: Mutex::new(None), cle, signataires: Mutex::new(HashMap::new()) });
    if let Some((prog, cle)) = o.lien { let m = m.clone(); tokio::spawn(async move { if let Err(e) = lier(m, prog, cle, port).await { eprintln!("liaison : {e}"); } }); }
    { let m = m.clone(); std::thread::spawn(move || boucle(m)); }
    loop { let (t, _) = l.accept().await?; let m = m.clone(); tokio::spawn(async move { let _ = t.set_nodelay(true); if let Err(e) = recevoir(m, t).await { if std::env::var("BAVARD").is_ok() { eprintln!("{e}"); } } }); }
}

// --- la partie -------------------------------------------------------------------------------------------------------
fn boucle(m: Arc<Maison>) {
    let mut n = 0u64; let mut avant = 0.0;
    loop {
        n += 1; let but = n as f64 / 60.0; let ici = m.debut.elapsed().as_secs_f64(); if but > ici { std::thread::sleep(Duration::from_secs_f64(but - ici)); } else if ici - but > 0.5 { n = (ici * 60.0) as u64; }
        let h = m.debut.elapsed().as_secs_f64(); let dt = h - avant; avant = h; let mut g = m.etat.lock().unwrap(); let Etat { sessions, univers, .. } = &mut *g; let mut e = Envoi::default(); univers.tour(h, &mut e);
        for s in sessions.values_mut() { s.budget = (s.budget + dt * 60.0 * 1.03).min(45.0); s.gestes = (s.gestes + dt * 8.0).min(12.0); let Some(c) = &mut s.corps else { continue };
            // un pas par touche reçue, jamais plus que le temps écoulé : aller plus vite que les règles ne sert à rien
            while s.budget >= 1.0 { let Some(k) = s.file.pop_front() else { break }; s.budget -= 1.0; pas::pas(c, &k, &m.scene.reglages, &m.scene.boites, &|x| univers.vitesse(x)); s.ack = k.seq; s.lacet = k.lacet; if c.p[1] < -30.0 { *c = Corps { p: m.scene.depart, ..Default::default() }; } } }
        diffuser(sessions, e);
        if n % 3 == 0 && sessions.values().any(|s| s.corps.is_some()) {
            let tous: Vec<(u16, [f32; 4], u8)> = sessions.iter().filter_map(|(i, s)| s.corps.as_ref().map(|c| (*i, [c.p[0] as f32, c.p[1] as f32, c.p[2] as f32, s.lacet], if !c.sol { 2 } else if c.v[0].hypot(c.v[2]) > 0.4 { 1 } else { 0 }))).collect();
            for (i, s) in sessions.iter_mut() { let mut b = vec![1u8]; b.extend(h.to_le_bytes()); b.extend(s.ack.to_le_bytes()); match &s.corps { Some(c) => { b.push(1 | (c.sol as u8) << 1); for x in c.p.iter().chain(&c.v).chain(&c.porte) { b.extend(x.to_le_bytes()); } } None => b.push(0) }
                let l: Vec<_> = tous.iter().filter(|x| x.0 != *i && s.vu.get(&x.0) != Some(&(x.1, x.2))).collect(); if s.corps.is_none() && l.is_empty() { s.saute += 1; if s.saute < 20 { continue; } } s.saute = 0;
                b.extend((l.len() as u16).to_le_bytes()); for x in l { b.extend(x.0.to_le_bytes()); for v in x.1 { b.extend(v.to_le_bytes()); } b.push(x.2); s.vu.insert(x.0, (x.1, x.2)); } let _ = s.tx.try_send(Message::Binary(b)); }
        }
    }
}
fn diffuser(s: &mut HashMap<u16, Session>, e: Envoi) {
    let mut partis = vec![]; for v in e.tous { let t = v.to_string(); for (i, x) in s.iter() { if x.tx.try_send(Message::Text(t.clone())).is_err() { partis.push(*i); } } }
    for (i, v) in e.un { if let Some(x) = s.get(&i) { let _ = x.tx.try_send(Message::Text(v.to_string())); } }
    for i in partis { s.remove(&i); } // trop lent, ou déjà parti
}
fn tous(s: &mut HashMap<u16, Session>, v: Value) { diffuser(s, Envoi { tous: vec![v], un: vec![] }); }

// --- le réseau -------------------------------------------------------------------------------------------------------
type R<T = ()> = Result<T, Box<dyn std::error::Error + Send + Sync>>;
async fn recevoir(m: Arc<Maison>, mut t: TcpStream) -> R {
    let mut b = vec![0u8; 8192]; let fin = Instant::now() + Duration::from_secs(5);
    let n = loop { let n = timeout(Duration::from_secs(5), t.peek(&mut b)).await??; if n == 0 { return Ok(()); } if let Some(i) = b[..n].windows(4).position(|w| w == b"\r\n\r\n") { break i + 4; } if n == b.len() || Instant::now() > fin { return Err("en-têtes trop longs".into()); } tokio::time::sleep(Duration::from_millis(5)).await; };
    let tete = String::from_utf8_lossy(&b[..n]).into_owned(); let mut l = tete.split("\r\n"); let mut q = l.next().unwrap_or("").split(' '); let (verbe, chemin) = (q.next().unwrap_or("").to_string(), q.next().unwrap_or("/").to_string());
    let h: HashMap<String, String> = l.filter_map(|x| x.split_once(':')).map(|(k, v)| (k.to_lowercase(), v.trim().to_string())).collect(); let v = |k: &str| h.get(k).cloned().unwrap_or_default();
    if v("upgrade").eq_ignore_ascii_case("websocket") { return visite(m, t).await; }
    t.read_exact(&mut vec![0u8; n]).await?; let taille: usize = v("content-length").parse().unwrap_or(0); if taille > 262_144 { return repondre(&mut t, 413, "text/plain", "", b"").await; }
    let mut corps = vec![0u8; taille]; timeout(Duration::from_secs(10), t.read_exact(&mut corps)).await??; let chemin = chemin.split('?').next().unwrap_or("/");
    if verbe == "POST" { let (code, signe, rep) = courrier(&m, chemin, &v, &corps).await; return repondre(&mut t, code, "application/json", &format!("X-Nexus-Signe: {signe}\r\n"), rep.as_bytes()).await; }
    if let Some(f) = chemin.strip_prefix("/f/").and_then(|e| m.fichiers.get(e)) { return repondre(&mut t, 200, f.genre, "Content-Encoding: gzip\r\nCache-Control: public, max-age=31536000, immutable\r\n", &f.gz).await; }
    match (chemin, m.page) { ("/", Some(p)) => repondre(&mut t, 200, "text/html; charset=utf-8", "Content-Security-Policy: default-src 'self'; script-src 'unsafe-inline'; style-src 'unsafe-inline'; connect-src 'self' ws: wss:; img-src blob: data:\r\n", p.as_bytes()).await, _ => repondre(&mut t, 404, "text/plain", "", b"rien ici").await }
}
async fn repondre(t: &mut TcpStream, code: u16, genre: &str, plus: &str, b: &[u8]) -> R { t.write_all(format!("HTTP/1.1 {code} OK\r\nContent-Type: {genre}\r\nContent-Length: {}\r\n{plus}Connection: close\r\n\r\n", b.len()).as_bytes()).await?; t.write_all(b).await?; t.shutdown().await?; Ok(()) }

async fn visite(m: Arc<Maison>, t: TcpStream) -> R {
    let conf = WebSocketConfig { max_message_size: Some(36_000), max_frame_size: Some(36_000), ..Default::default() }; let ws = timeout(Duration::from_secs(5), tokio_tungstenite::accept_async_with_config(t, Some(conf))).await??; let (mut ecrit, mut lit) = ws.split();
    let b: Value = match timeout(Duration::from_secs(10), lit.next()).await? { Some(Ok(Message::Text(x))) => serde_json::from_str(&x)?, _ => return Ok(()) }; if b["t"] != "bonjour" || b["scene"].as_u64() != Some(VERSION as u64) { let _ = ecrit.send(Message::Text(json!({"t": "non", "mot": "Il faut une version plus récente"}).to_string())).await; return Ok(()); }
    let (tx, mut rx) = mpsc::channel::<Message>(256); let v = Version::pour(&b["cap"]);
    let moi = { let mut g = m.etat.lock().unwrap(); if g.sessions.len() >= VISITEURS { None } else {
        let mut i = g.suivant; while i == 0 || g.sessions.contains_key(&i) { i = i.wrapping_add(1); } g.suivant = i.wrapping_add(1); let h = m.debut.elapsed().as_secs_f64(); let mut w = m.bienvenue[&v].clone(); w["heure"] = json!(h); w["moi"] = json!(i); let jeton = bagage::nombre(); w["jeton"] = json!(jeton); let _ = tx.try_send(Message::Text(w.to_string()));
        for x in g.univers.etat(h) { let _ = tx.try_send(Message::Text(x.to_string())); } for (j, s) in &g.sessions { if s.corps.is_some() { let _ = tx.try_send(Message::Text(json!({"t": "voyageur", "id": j}).to_string())); } }
        g.sessions.insert(i, Session { tx: tx.clone(), corps: None, file: VecDeque::new(), ack: 0, lacet: 0.0, budget: 0.0, entree: Instant::now(), vu: HashMap::new(), gestes: 5.0, saute: 0, jeton, retour: None }); Some(i) } };
    let Some(moi) = moi else { let _ = ecrit.send(Message::Text(json!({"t": "non", "mot": "Il y a déjà trop de monde"}).to_string())).await; return Ok(()) }; drop(tx);
    let sortie = tokio::spawn(async move { while let Some(x) = rx.recv().await { if !matches!(timeout(Duration::from_secs(10), ecrit.send(x)).await, Ok(Ok(()))) { break; } } let _ = ecrit.close().await; });
    // sans un mot depuis 30 s, il n'est plus là
    while let Ok(Some(Ok(x))) = timeout(Duration::from_secs(30), lit.next()).await { let mut g = m.etat.lock().unwrap(); match x { Message::Binary(b) => { if !commandes(&mut g, moi, &b) { break; } } Message::Text(x) => { let Ok(v) = serde_json::from_str::<Value>(&x) else { break }; dit(&m, &mut g, moi, &v); } Message::Close(_) => break, _ => {} } if !g.sessions.contains_key(&moi) { break; } }
    { let mut g = m.etat.lock().unwrap(); if g.sessions.remove(&moi).is_some_and(|s| s.corps.is_some()) { let mut e = Envoi::default(); g.univers.sortie(moi, m.debut.elapsed().as_secs_f64(), &mut e); diffuser(&mut g.sessions, e); tous(&mut g.sessions, json!({"t": "part", "id": moi})); } } let _ = timeout(Duration::from_secs(2), sortie).await; Ok(())
}
/// 1, combien, puis pour chacune : numéro (4), avance, côté, boutons, lacet (4).
fn commandes(g: &mut Etat, moi: u16, b: &[u8]) -> bool {
    if b.len() < 2 || b[0] != 1 || b.len() != 2 + b[1] as usize * 11 { return false; } let Some(s) = g.sessions.get_mut(&moi) else { return false };
    for k in b[2..].chunks(11) { let c = Commande { seq: u32::from_le_bytes(k[..4].try_into().unwrap()), avance: k[4] as i8, cote: k[5] as i8, boutons: k[6], lacet: f32::from_le_bytes(k[7..].try_into().unwrap()) }; if !c.lacet.is_finite() || c.lacet.abs() > 1e4 { return false; } if s.file.len() < 120 && c.seq > s.file.back().map_or(s.ack, |x| x.seq) { s.file.push_back(c); } } true
}
fn trois(v: &Value) -> Option<[f64; 3]> { let a = v.as_array()?; let r = [a.first()?.as_f64()?, a.get(1)?.as_f64()?, a.get(2)?.as_f64()?]; r.iter().all(|x| x.is_finite() && x.abs() < 1e5).then_some(r) }
fn dit(m: &Maison, g: &mut Etat, moi: u16, v: &Value) {
    let h = m.debut.elapsed().as_secs_f64(); let Etat { sessions, univers, .. } = g;
    match v["t"].as_str() {
        Some("entre") => { let Some(s) = sessions.get_mut(&moi) else { return }; if s.corps.is_some() { return; } let mut c = Corps { p: m.scene.depart, ..Default::default() };
            // par une porte : là où il l'a traversée, à deux mètres près, sans élan impossible
            if let (Some(q), Some(p)) = (m.scene.portes.iter().find(|q| v["porte"] == q.id), trois(&v["p"])) { let loin = |a: f64, b: f64, x: f64| (a - b).clamp(-x, x) + b; c.p = [loin(p[0], q.p[0], 5.0), loin(p[1], q.p[1] + 4.0, 4.0), loin(p[2], q.p[2], 5.0)]; if let Some(e) = trois(&v["v"]) { c.v = e.map(|x| x.clamp(-10.0, 10.0)); } }
            s.corps = Some(c); s.ack = 0; s.file.clear(); s.entree = Instant::now(); s.lacet = v["lacet"].as_f64().unwrap_or(0.0) as f32; let _ = s.tx.try_send(Message::Text(json!({"t": "dedans"}).to_string())); for (i, x) in sessions.iter() { if *i != moi { let _ = x.tx.try_send(Message::Text(json!({"t": "voyageur", "id": moi}).to_string())); } } }
        Some("sors") => { if let Some(s) = sessions.get_mut(&moi) { if s.corps.take().is_some() { let mut e = Envoi::default(); let don = univers.sortie(moi, h, &mut e); if let Some((vers, pour)) = s.retour.take() { if don.as_object().is_some_and(|d| !d.is_empty()) { if let Some(b) = m.cle.ecrire(&m.scene.nom, &vers, &pour, "", &don, maintenant()) { let _ = s.tx.try_send(Message::Text(json!({"t": "bagage", "b": b}).to_string())); } } }
            s.jeton = bagage::nombre(); let _ = s.tx.try_send(Message::Text(json!({"t": "jeton", "jeton": s.jeton}).to_string())); diffuser(sessions, e); for x in sessions.values_mut() { x.vu.remove(&moi); } tous(sessions, json!({"t": "part", "id": moi})); } } }
        Some("geste") => { let Some(s) = sessions.get_mut(&moi) else { return }; let Some(c) = s.corps.clone() else { return }; if s.gestes < 1.0 { return; } s.gestes -= 1.0; let mut e = Envoi::default(); univers.geste(moi, &c, h, v, &mut e); diffuser(sessions, e); }
        Some("bagage") => { let Some(s) = sessions.get_mut(&moi) else { return }; if s.corps.is_none() || s.jeton.is_empty() { return; } let pour = std::mem::take(&mut s.jeton); // un seul essai par passage
            let Some(b) = v["b"].as_str().and_then(|b| m.cle.lire(b, &pour, maintenant(), |k| m.signataires.lock().unwrap().get(k).cloned())) else { return }; if !b.retour.is_empty() && b.retour.len() <= 64 { s.retour = Some((b.cle.clone(), b.retour.clone())); } let mut e = Envoi::default(); univers.bagage(moi, &b, h, &mut e); diffuser(sessions, e); }
        Some("echo") => { if let Some(s) = sessions.get(&moi) { let _ = s.tx.try_send(Message::Text(json!({"t": "echo", "n": v["n"], "heure": h}).to_string())); } }
        _ => {}
    }
}
fn maintenant() -> i64 { std::time::SystemTime::now().duration_since(std::time::UNIX_EPOCH).unwrap().as_millis() as i64 }
pub fn dire(p: [f64; 3]) -> Value { json!(sorties(p)) }
pub fn v3(p: [f64; 3]) -> V3 { p.map(|x| x as f32) }

// --- le courrier du multivers (nexus.Voisins) ----------------------------------------------------------------------------
fn signer(cle: &str, morceaux: [&str; 5], corps: &[u8]) -> String { let mut h = <Hmac<Sha256> as Mac>::new_from_slice(cle.as_bytes()).unwrap(); for x in morceaux { h.update(x.as_bytes()); h.update(b"\n"); } h.update(corps); hex::encode(h.finalize().into_bytes()) }
async fn courrier(m: &Maison, chemin: &str, v: &(dyn Fn(&str) -> String + Sync), corps: &[u8]) -> (u16, String, String) {
    let (de, t, n, cle, s) = (v("x-nexus-de"), v("x-nexus-heure"), v("x-nexus-numero"), v("x-nexus-cle"), v("x-nexus-signe")); let ici = maintenant();
    if (ici - t.parse::<i64>().unwrap_or(0)).abs() > 120_000 || n.len() != 36 { return (403, String::new(), String::new()); }
    let (secret, nous) = match m.voisins.get(&de) { Some(c) => (c.clone(), m.id.clone()), None => { let l = m.lien.lock().unwrap().clone(); let Some(l) = l else { return (403, String::new(), String::new()) }; if cle.len() != 64 || !cle.bytes().all(|c| c.is_ascii_hexdigit()) { return (403, String::new(), String::new()); } let Some(c) = l.commun(&cle).await else { return (403, String::new(), String::new()) }; (c, l.moi.clone()) } };
    // comparer les sceaux de deux signatures ne dit rien du temps passé
    if Sha256::digest(signer(&secret, [chemin, &t, &n, &de, &nous], corps)) != Sha256::digest(&s) { return (403, String::new(), String::new()); }
    // sa clé, dans un courrier que lui seul a pu signer : on saura reconnaître ses bagages
    if chemin == "/etat" { if let Some(k) = serde_json::from_slice::<Value>(corps).ok().and_then(|o| o["cle"].as_str().map(str::to_string)).filter(|k| k.len() == 64) { let mut s = m.signataires.lock().unwrap(); s.retain(|_, n| *n != de); if s.len() < 4096 { s.insert(k, de.clone()); } } }
    let (code, r) = match chemin { "/etat" => (200, json!({"id": m.id, "nom": m.scene.nom, "capacites": [format!("scene@{VERSION}")], "joueurs": false, "cle": m.cle.publique(), "entree": *m.entree.lock().unwrap(), "dimensions": [{"id": format!("scene:{}", m.scene.portes[0].id), "nom": m.scene.nom, "entrer": ["simple", "tablette"]}]}).to_string()), "/connus" => (200, "[]".into()), "/porte" | "/fermer" | "/attendu" => (200, "ok".into()), _ => (404, "?".into()) };
    (code, signer(&secret, ["reponse", &code.to_string(), &n, &nous, &de], r.as_bytes()), r)
}
/// nexus-lien, lancé à côté : il nous rend joignables par notre clé publique, à travers les box, sans rien ouvrir.
#[derive(Clone)] struct Lien { moi: String, ordres: mpsc::Sender<String>, cles: Arc<Mutex<HashMap<String, String>>>, demandes: Arc<Mutex<HashSet<String>>> }
impl Lien { async fn commun(&self, c: &str) -> Option<String> { for i in 0..60 { if let Some(x) = self.cles.lock().unwrap().get(c) { return Some(x.clone()); } if i == 0 { if self.demandes.lock().unwrap().len() > 4096 { return None; } self.demandes.lock().unwrap().insert(c.into()); let _ = self.ordres.send(format!("cle {c}")).await; } tokio::time::sleep(Duration::from_millis(50)).await; } None } }
async fn lier(m: Arc<Maison>, prog: String, cle: String, port: u16) -> R {
    let mut p = tokio::process::Command::new(prog).arg(cle).stdin(std::process::Stdio::piped()).stdout(std::process::Stdio::piped()).kill_on_drop(true).spawn()?; let mut o = p.stdin.take().unwrap(); let mut l = BufReader::new(p.stdout.take().unwrap()).lines(); let (tx, mut rx) = mpsc::channel::<String>(64);
    tokio::spawn(async move { while let Some(x) = rx.recv().await { if o.write_all(format!("{x}\n").as_bytes()).await.is_err() { break; } } });
    let cles: Arc<Mutex<HashMap<String, String>>> = Default::default();
    while let Some(x) = l.next_line().await? { let q: Vec<&str> = x.split(' ').collect(); match q[..] {
        ["moi", k] => { println!("clé {k}"); *m.lien.lock().unwrap() = Some(Lien { moi: k.into(), ordres: tx.clone(), cles: cles.clone(), demandes: Default::default() }); { let mut e = m.entree.lock().unwrap(); if e.starts_with("scene:127.0.0.1") { *e = format!("scene:lien:{k}"); } } for g in ["jeu", "courrier"] { tx.send(format!("servir {g} 127.0.0.1:{port}")).await?; } tx.send(format!("annoncer {}", std::env::var("SALON").unwrap_or("nexus".into()))).await?; }
        ["cle", k, s] => { cles.lock().unwrap().insert(k.into(), s.into()); } _ => {} } } Ok(())
}
