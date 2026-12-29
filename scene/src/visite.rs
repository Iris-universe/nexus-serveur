//! Visiter un univers sans être Minecraft : la liaison, les fichiers, l'heure, notre voyageur deviné ici et corrigé là-bas, et la place de tout ce qui bouge.
//! Le même travail que nexus.scene.Visite (Java), sans une ligne d'un moteur : à chaque image, `tour`, `marcher`, puis on dessine les listes que rendent `mobiles`, `dresses` et `calques`.
use crate::{choses::{self, Choses}, lecture::*, morceaux::{self, Morceau, Morceaux}, pas::{self, Boite, Commande, Corps, D}};
use futures_util::{SinkExt, StreamExt};
use serde_json::{json, Map, Value};
use sha2::{Digest, Sha256};
use std::{collections::{HashMap, VecDeque}, io::Read, path::{Path, PathBuf}, sync::{atomic::{AtomicBool, AtomicUsize, Ordering::Relaxed}, mpsc, Arc}, time::Instant};
use tokio::{io::{AsyncReadExt, AsyncWriteExt}, net::TcpStream, runtime::Handle, time::{timeout, Duration}};
use tokio_tungstenite::tungstenite::{protocol::WebSocketConfig, Message};

/// Les créatures et les autres se voient un dixième de seconde en retard, pour glisser d'une place connue à la suivante.
pub const RETARD: f64 = 0.1;
const FILE: usize = 4096; const CACHE: u64 = 512 << 20;

#[derive(Clone, Debug, Default)] pub struct Demande { /** hôte:port */ pub adresse: String, pub cache: PathBuf, /** 64 lettres qui nous désignent chez cet univers et nulle part ailleurs. */ pub visiteur: String, pub porte: String, pub passe: String, /** trois_d, memoire_mo, triangles, debit_kbps */ pub cap: Value }
pub struct Image { pub l: u32, pub h: u32, pub rgba: Vec<u8> }
pub struct Son { pub hz: u32, pub ondes: Vec<i16> }
enum Recu { Texte(Value), Octets(Vec<u8>), Morceau(usize, u32, Option<Morceau>), Fichier(usize, Quoi), Fini(String) }
enum Quoi { Decor(Value), Boites(Value), Figures(Value), Image(usize, Image), Formes(Vec<usize>, Box<Forme>), Son(usize, Son) }

#[derive(Clone, Copy)] struct Horloge { odo: f64, t0: f64, v: f64 }
/// Une horloge avance d'elle-même : odo + v × (t − t0).
#[derive(Default)] pub struct Horloges { l: HashMap<u16, Horloge>, bases: HashMap<u16, f64>, pub max: u16 }
impl Horloges {
    pub fn a(&self, h: u16, t: f64) -> f64 { if h == 0 { return t; } match self.l.get(&h) { Some(x) => x.odo + x.v * (t - x.t0), None => self.bases.get(&h).copied().unwrap_or(0.0) } }
    pub fn vitesse(&self, h: u16) -> f64 { if h == 0 { 1.0 } else { self.l.get(&h).map_or(0.0, |x| x.v) } }
    fn mettre(&mut self, h: u16, odo: f64, t0: f64, v: f64) { if odo.is_finite() && t0.is_finite() && v.is_finite() && v.abs() < 1e4 { self.l.insert(h, Horloge { odo, t0, v }); self.max = self.max.max(h); } }
    /// Toutes à la fois, rangées par numéro : pour une carte graphique.
    pub fn toutes(&self, t: f64, f: &mut [f32]) -> usize { let n = f.len().min(self.max as usize + 1); f[..n].fill(0.0); for (h, x) in &self.bases { if (*h as usize) < n { f[*h as usize] = *x as f32; } } for (h, x) in &self.l { if (*h as usize) < n { f[*h as usize] = (x.odo + x.v * (t - x.t0)) as f32; } } n }
}
#[derive(Clone, Copy, Default)] struct Vu { h: f64, p: [f64; 3], lacet: f64, f: u16, lum: f32, etat: u8 }
struct Etre { l: VecDeque<Vu>, fin: f64, demi: f32, drapeaux: u8, n: usize, /** Sa forme, si elle n'est pas celle des voyageurs : Tic. */ forme: Option<usize> }
impl Etre { fn dire(&mut self, v: Vu) { if self.l.len() == 8 { self.l.pop_front(); } self.l.push_back(v); self.n += 1; }
    fn autour(&self, t: f64) -> (Option<Vu>, Option<Vu>) { (self.l.iter().filter(|x| x.h <= t).max_by(|a, b| a.h.total_cmp(&b.h)).copied(), self.l.iter().filter(|x| x.h > t).min_by(|a, b| a.h.total_cmp(&b.h)).copied()) } }
fn etre() -> Etre { Etre { l: VecDeque::new(), fin: 1e18, demi: 0.0, drapeaux: 0, n: 0, forme: None } }

/// Un morceau rigide à dessiner. `glisse` : de combien son image a défilé (u, v).
#[derive(Clone, Copy, Debug)] #[repr(C)] pub struct Mobile { pub forme: u32, pub morceau: u32, pub m: M, pub teinte: [f32; 3], pub glisse: [f32; 2] }
/// Une image dressée vers l'œil : `ou` le milieu bas de son point d'accroche, `cadre` gauche, bas, droite, haut en mètres, `uv` dans l'image de rang `image`.
#[derive(Clone, Copy, Debug)] #[repr(C)] pub struct Dresse { pub image: u32, pub drapeaux: u32, pub ou: [f32; 3], pub lum: f32, pub cadre: [f32; 4], pub uv: [f32; 4] }
/// Une image sur l'écran, en parts de sa hauteur, le milieu en bas de l'écran à x = 0 (`image` −1 : une couleur unie sur tout l'écran).
#[derive(Clone, Copy, Debug)] #[repr(C)] pub struct Calque { pub image: i32, pub cadre: [f32; 4], pub uv: [f32; 4], pub couleur: [f32; 4] }
#[derive(Clone, Copy, Debug)] #[repr(C)] pub struct Bruit { pub son: u32, pub dans_la_tete: u32, pub p: [f32; 3], pub volume: f32, pub portee: f32 }

struct Reglage { l: Vec<(usize, f32, f32, f32, f32)>, balance: bool, plein: bool, fin: f64 }
#[derive(Clone, Copy, PartialEq, Eq, Debug)] pub enum Etat { Charge, Prete, Rompue }

pub struct Visite {
    sort: tokio::sync::mpsc::Sender<Message>, recus: mpsc::Receiver<Recu>, envoi: mpsc::Sender<Recu>, attente: Arc<AtomicUsize>, dehors: Arc<AtomicBool>, main: Handle, demande: Arc<Demande>, debut: Instant,
    pub scene: Option<Scene>, pub formes: Vec<Option<Arc<Forme>>>, pub images: Vec<Option<Arc<Image>>>, pub sons: Vec<Option<Arc<Son>>>, pub horloges: Horloges, souci: Option<String>, tour_scene: usize, restent: usize, total: usize, tampon: Vec<Quoi>, /** Change quand l'univers change de lieu : tout est à redessiner. */ pub lieux: u32, chargee: bool, /** Les ressources que celui qui dessine a vraiment (docs/RESSOURCES.md) : leurs remplaçants se cachent. */ pub avoir: std::collections::HashSet<String>,
    ecarts: VecDeque<f64>, decalage: f64, signe: f64, trajet: f64, pub echo: f64,
    pub corps: Corps, avant: Corps, vrai: Corps, attentes: VecDeque<(Commande, f64)>, seq: u32, reste: f64, dernier: f64, pub voyage: bool, dedans: bool, ecart: [f64; 3], paquet: Vec<u8>, n_paquet: u8, pub corrections: u32, pub pire: f64, impulsions: u8, immobile: bool, oeil: f64, ici: Option<([f64; 3], f32)>, /** Où l'univers veut qu'on regarde, à prendre une fois. */ pub regard: Option<f32>,
    autres: HashMap<u16, Etre>, etres: HashMap<u16, Etre>, convois: HashMap<u32, (usize, u16, f64)>, calques: HashMap<&'static str, Reglage>, voile: [f32; 4], clair: f32, bruits: VecDeque<(Bruit, f64)>, pub menu: Option<Value>, /** Un monde de blocs : ce qu'on en a reçu. */ pub morceaux: Morceaux, /** Ce qui bouge librement. */ pub choses: Choses, dessine: f64,
}
fn chargeur(d: &Demande, e: &str) -> PathBuf { d.cache.join(e) }
/// Un fichier par son empreinte : du disque s'il y est encore intact, sinon de l'univers. Jamais plus que prévu une fois déplié.
async fn fichier(d: &Demande, e: &str) -> R<Vec<u8>> {
    let bon = |b: &[u8]| hex::encode(Sha256::digest(b)) == e; let f = chargeur(d, e); if let Ok(b) = std::fs::read(&f) { if b.len() <= OCTETS && bon(&b) { return Ok(b); } }
    let b = timeout(Duration::from_secs(60), async { let mut t = TcpStream::connect(&d.adresse).await.map_err(|e| e.to_string())?; t.write_all(format!("GET /f/{e} HTTP/1.1\r\nHost: nexus\r\nAccept-Encoding: gzip\r\nConnection: close\r\n\r\n").as_bytes()).await.map_err(|e| e.to_string())?; let mut b = vec![]; t.take(OCTETS as u64 + 65_536).read_to_end(&mut b).await.map_err(|e| e.to_string())?; Ok::<_, String>(b) }).await.map_err(|_| "trop lent")??;
    let i = b.windows(4).position(|w| w == b"\r\n\r\n").ok_or("réponse")?; let tete = String::from_utf8_lossy(&b[..i]).to_lowercase(); if tete.split(' ').nth(1) != Some("200") { return Err("fichier absent".into()); } let c = &b[i + 4..];
    let mut r = vec![]; if tete.contains("content-encoding: gzip") { flate2::read::GzDecoder::new(c).take(OCTETS as u64 + 1).read_to_end(&mut r).map_err(|e| e.to_string())?; } else { r = c.to_vec(); } if r.len() > OCTETS || !bon(&r) { return Err("fichier faux".into()); }
    static N: AtomicUsize = AtomicUsize::new(0); let _ = std::fs::create_dir_all(&d.cache); let t = f.with_extension(format!("{}-{}.tmp", std::process::id(), N.fetch_add(1, Relaxed))); if std::fs::write(&t, &r).is_ok() && std::fs::rename(&t, &f).is_err() { let _ = std::fs::remove_file(&t); } Ok(r)
}
/// Le cache ne dépasse pas 512 Mo : les plus vieux s'en vont.
pub fn ranger(d: &Path) { let Ok(l) = std::fs::read_dir(d) else { return }; let mut l: Vec<_> = l.flatten().filter(|e| { let n = e.file_name(); let n = n.to_string_lossy(); n.len() >= 64 && n.as_bytes()[..64].iter().all(|c| c.is_ascii_hexdigit()) }).filter_map(|e| { let m = e.metadata().ok()?; Some((m.modified().ok()?, m.len(), e.path())) }).collect(); l.sort_by_key(|x| std::cmp::Reverse(x.0)); let mut n = 0; for (_, t, p) in l { n += t; if n > CACHE { let _ = std::fs::remove_file(p); } } }

impl Visite {
    pub fn ouvrir(main: &Handle, d: Demande) -> Visite {
        let (sort, mut a_dire) = tokio::sync::mpsc::channel::<Message>(1024); let (envoi, recus) = mpsc::channel(); let attente = Arc::new(AtomicUsize::new(0)); let dehors = Arc::new(AtomicBool::new(false)); let d = Arc::new(d);
        let mut b = Map::from_iter([("t".into(), json!("bonjour")), ("scene".into(), json!(crate::serveur::VERSION)), ("cap".into(), { let mut c = d.cap.clone(); if c.is_object() { c["morceaux"] = json!(1); c["choses"] = json!(1); } c })]); for (k, v) in [("visiteur", &d.visiteur), ("porte", &d.porte), ("passe", &d.passe)] { if !v.is_empty() { b.insert(k.into(), json!(v)); } } let bonjour = Value::Object(b).to_string();
        { let (d, e, n, fin) = (d.clone(), envoi.clone(), attente.clone(), dehors.clone()); main.spawn(async move { let r = async {
            let t = timeout(Duration::from_secs(6), TcpStream::connect(&d.adresse)).await.map_err(|_| "Cet univers ne répond pas")?.map_err(|_| "Cet univers ne répond pas")?; let _ = t.set_nodelay(true); let c = WebSocketConfig { max_message_size: Some(4 << 20), max_frame_size: Some(4 << 20), ..Default::default() };
            let (mut ws, _) = timeout(Duration::from_secs(8), tokio_tungstenite::client_async_with_config("ws://nexus/scene", t, Some(c))).await.map_err(|_| "Cet univers ne répond pas")?.map_err(|_| "Cet univers ne répond pas")?; ws.send(Message::Text(bonjour)).await.map_err(|_| "La liaison s'est coupée")?;
            loop { tokio::select! { x = a_dire.recv() => match x { Some(m) => ws.send(m).await.map_err(|_| "La liaison s'est coupée")?, None => { let _ = ws.close(None).await; return Err("fermé") } }, x = ws.next() => { if fin.load(Relaxed) { return Err("fermé"); } let q = match x { Some(Ok(Message::Text(s))) => Recu::Texte(serde_json::from_str(&s).map_err(|_| "Message illisible")?), Some(Ok(Message::Binary(b))) if b.first() == Some(&4) => { let t = b.len(); let (id, m) = morceaux::lire(&b[1..], 64).map_err(|_| "Cet univers a envoyé quelque chose de faux")?; Recu::Morceau(t, id, m) } Some(Ok(Message::Binary(b))) => Recu::Octets(b), Some(Ok(Message::Close(_))) | None => return Err("Cet univers s'est fermé"), Some(Ok(_)) => continue, Some(Err(_)) => return Err("La liaison s'est coupée") }; if n.fetch_add(1, Relaxed) > FILE { return Err("Cet univers parle trop"); } if e.send(q).is_err() { return Err("fermé"); } } } }
        }.await; let r: Result<(), &str> = r; if let Err(m) = r { let _ = e.send(Recu::Fini(m.into())); } }); }
        Visite { sort, recus, envoi, attente, dehors, main: main.clone(), demande: d, debut: Instant::now(), scene: None, formes: vec![], images: vec![], sons: vec![], horloges: Default::default(), souci: None, tour_scene: 0, restent: 0, total: 1, tampon: vec![], lieux: 0, chargee: false, avoir: Default::default(), ecarts: VecDeque::new(), decalage: 0.0, signe: 0.0, trajet: -1.0, echo: -1.0,
            corps: Default::default(), avant: Default::default(), vrai: Default::default(), attentes: VecDeque::new(), seq: 0, reste: 0.0, dernier: 0.0, voyage: false, dedans: false, ecart: [0.0; 3], paquet: vec![], n_paquet: 0, corrections: 0, pire: 0.0, impulsions: 0, immobile: false, oeil: -1.0, ici: None, regard: None, autres: HashMap::new(), etres: HashMap::new(), convois: HashMap::new(), calques: HashMap::new(), voile: [0.0; 4], clair: 0.0, bruits: VecDeque::new(), menu: None, morceaux: Default::default(), choses: Default::default(), dessine: 0.0 }
    }
    fn maintenant(&self) -> f64 { self.debut.elapsed().as_secs_f64() }
    /// L'heure de l'univers.
    pub fn heure(&self) -> f64 { self.maintenant() + self.decalage }
    /// L'heure qu'il sera là-bas quand un pas fait maintenant y arrivera : ce qui porte nos pieds se dessine à cette heure.
    pub fn futur(&self) -> f64 { self.heure() + self.trajet.max(0.0) + 0.008 }
    pub fn etat(&self) -> Etat { if self.souci.is_some() { Etat::Rompue } else if self.chargee { Etat::Prete } else { Etat::Charge } }
    pub fn souci(&self) -> &str { self.souci.as_deref().unwrap_or("") }
    pub fn avancement(&self) -> f32 { if self.chargee { 1.0 } else if self.scene.is_none() { 0.0 } else { (0.05 + 0.9 * (1.0 - self.restent as f32 / self.total.max(1) as f32)).min(0.99) } }
    pub fn dedans(&self) -> bool { self.voyage && self.dedans }
    pub fn dire(&self, v: Value) { let _ = self.sort.try_send(Message::Text(v.to_string())); }
    pub fn sonder(&self) { self.dire(json!({"t": "echo", "n": self.maintenant()})); }

    // --- recevoir ---------------------------------------------------------------------------------------------------------
    /// À chaque image, sur le fil qui dessine.
    pub fn tour(&mut self) {
        if self.souci.is_some() { return; } let m = self.maintenant(); if self.scene.is_some() && m - self.signe > 5.0 { self.signe = m; self.sonder(); }
        while let Ok(x) = self.recus.try_recv() { let r = match x { Recu::Texte(v) => { self.attente.fetch_sub(1, Relaxed); self.recu(&v) } Recu::Octets(b) => { self.attente.fetch_sub(1, Relaxed); self.octets(&b) } Recu::Morceau(t, id, m) => { self.attente.fetch_sub(1, Relaxed); self.morceaux.octets += t; self.morceaux.mettre(id, m) } Recu::Fichier(t, q) => { if t == self.tour_scene { if self.chargee { self.neuve(q); } else { self.restent -= 1; self.tampon.push(q); } } Ok(()) } Recu::Fini(s) => { self.souci = Some(s); return; } }; if let Err(e) = r { self.souci = Some(format!("Cet univers a envoyé quelque chose de faux ({e})")); self.dehors.store(true, Relaxed); return; } }
        { let (t, m) = (self.futur(), self.maintenant()); self.choses.tour(t, m - self.dessine); self.dessine = m; }
        if !self.chargee && self.scene.is_some() && self.restent == 0 { if let Err(e) = self.monter() { self.souci = Some(format!("Cet univers a envoyé quelque chose de faux ({e})")); } }
    }
    fn lire(&mut self, e: String, f: impl FnOnce(&[u8]) -> R<Quoi> + Send + 'static) {
        self.restent += 1; self.total += 1; let (d, envoi, t, dehors) = (self.demande.clone(), self.envoi.clone(), self.tour_scene, self.dehors.clone());
        self.main.spawn(async move { if dehors.load(Relaxed) { return; } let q = match fichier(&d, &e).await { Ok(b) => tokio::task::spawn_blocking(move || std::panic::catch_unwind(std::panic::AssertUnwindSafe(|| f(&b))).unwrap_or(Err("fichier abîmé".into()))).await.unwrap_or(Err("fichier abîmé".into())), Err(_) => Err("Une partie de cet univers n'arrive pas".into()) }; let _ = envoi.send(match q { Ok(q) => Recu::Fichier(t, q), Err(e) => Recu::Fini(e) }); });
    }
    fn bienvenue(&mut self, o: &Value) -> R<()> {
        let s = Scene::new(o)?; if self.scene.is_some() { if !self.chargee { return Err("deux scènes à la fois".into()); } self.lieux += 1; } self.chargee = false; self.tour_scene += 1; self.restent = 0; self.total = 0; self.tampon.clear(); self.horloges = Default::default(); self.convois.clear(); self.etres.clear(); self.autres.clear(); self.bruits.clear(); self.attentes.clear(); self.morceaux.vider(); self.choses.vider(); self.dessine = self.maintenant();
        self.decaler(o["heure"].as_f64().filter(|x| x.is_finite()).ok_or("heure")?); self.sonder(); self.ici = None; if !o["ici"].is_null() { let q = &o["ici"]; let mut p = [0.0; 3]; for i in 0..3 { p[i] = q["p"][i].as_f64().filter(|x| x.is_finite() && x.abs() < 1e5).ok_or("place")?; } let la = q["lacet"].as_f64().unwrap_or(0.0) as f32; self.ici = Some((p, la)); self.regard = Some(la); }
        self.formes = vec![None; s.formes.len()]; self.images = (0..s.images.len()).map(|_| None).collect(); self.sons = (0..s.sons.len()).map(|_| None).collect();
        let js = |b: &[u8]| serde_json::from_slice::<Value>(b).map_err(|_| "json".to_string()); self.lire(s.f_decor.clone(), move |b| Ok(Quoi::Decor(js(b)?))); self.lire(s.f_boites.clone(), move |b| Ok(Quoi::Boites(js(b)?))); if let Some(f) = &s.f_figures { self.lire(f.clone(), move |b| Ok(Quoi::Figures(js(b)?))); }
        for (i, x) in s.images.iter().enumerate() { self.lire(x.1.clone(), move |b| { let (l, h, rgba) = ouvrir_png(b)?; Ok(Quoi::Image(i, Image { l, h, rgba })) }); } for (i, x) in s.sons.iter().enumerate() { self.lire(x.1.clone(), move |b| { let (hz, ondes) = son(b)?; Ok(Quoi::Son(i, Son { hz, ondes })) }); }
        let mut pareils: HashMap<String, Vec<usize>> = HashMap::new(); for (i, x) in s.formes.iter().enumerate() { pareils.entry(x.1.clone()).or_default().push(i); } for (e, l) in pareils { self.lire(e, move |b| Ok(Quoi::Formes(l, Box::new(Forme::lire(b)?)))); }
        self.scene = Some(s); Ok(())
    }
    /// Tout est arrivé : relier les morceaux, et y être.
    fn monter(&mut self) -> R<()> {
        let s = self.scene.as_mut().unwrap(); let mut t = std::mem::take(&mut self.tampon); t.sort_by_key(|q| !matches!(q, Quoi::Decor(_))); let mut propres: HashMap<String, i32> = HashMap::new();
        for q in t { match q { Quoi::Decor(v) => s.decor(&v)?, Quoi::Boites(v) => s.collisions(&v)?, Quoi::Figures(v) => s.lire_figures(&v)?, Quoi::Image(i, m) => self.images[i] = Some(Arc::new(m)), Quoi::Son(i, x) => self.sons[i] = Some(Arc::new(x)),
            Quoi::Formes(l, mut f) => { let mut rang = vec![]; for b in std::mem::take(&mut f.propres) { let e = hex::encode(Sha256::digest(&b)); let k = match propres.get(&e) { Some(k) => *k, None => { let (l, h, rgba) = ouvrir_png(&b)?; self.images.push(Some(Arc::new(Image { l, h, rgba }))); s.images.push((format!("#{e}"), e.clone(), Lecture { net: false, bord: false, suite: vec![], periode: 1.0 })); let k = self.images.len() as i32 - 1; propres.insert(e, k); k } }; rang.push(k); }
                let communes: Vec<i32> = f.images.iter().map(|n| s.images.iter().position(|x| x.0 == *n).map_or(-1, |i| i as i32)).collect(); for m in &mut f.matieres { m.image = match m.image { -1 => -1, i if i < -1 => rang[(-2 - i) as usize], i => communes[i as usize] }; } let f = Arc::new(*f); for i in l { self.formes[i] = Some(f.clone()); } } } }
        for (h, x) in &s.horloges { if *h > 0 { self.horloges.bases.insert(*h, *x); self.horloges.max = self.horloges.max.max(*h); } } self.chargee = true; if !s.choses.is_empty() { self.dire(json!({"t": "montre"})); }
        if self.voyage { if let Some((p, _)) = self.ici { self.placer(p); } self.dire(json!({"t": "pret", "seq": self.seq})); } Ok(())
    }
    fn placer(&mut self, p: [f64; 3]) { self.corps = Corps { p, sol: true, ..Default::default() }; self.avant = self.corps.clone(); self.vrai = self.corps.clone(); self.ecart = [0.0; 3]; self.reste = 0.0; self.dernier = self.maintenant(); self.attentes.clear(); self.paquet.clear(); self.n_paquet = 0; }
    fn decaler(&mut self, h: f64) { if self.ecarts.len() == 64 { self.ecarts.pop_front(); } self.ecarts.push_back(h - self.maintenant()); self.decalage = self.ecarts.iter().copied().fold(f64::MIN, f64::max); }
    fn recu(&mut self, o: &Value) -> R<()> {
        let id = |o: &Value| o["id"].as_u64().map(|x| x as u16).ok_or("id".to_string());
        match o["t"].as_str().ok_or("message")? {
            "bienvenue" => self.bienvenue(o)?, "non" => self.souci = Some(texte(o["mot"].as_str().unwrap_or(""), 80)), "dedans" => self.dedans = true, "menu" => self.menu = Some(o.clone()), "e" => self.evenement(o)?,
            "voyageur" => { let i = id(o)?; if self.autres.len() < 256 && self.scene.as_ref().is_some_and(|s| s.moi != i as u32) { let f = o["forme"].as_str().and_then(|n| self.scene.as_ref().unwrap().formes.iter().position(|x| x.0 == n)); self.autres.entry(i).or_insert_with(etre).forme = f; } } "part" => { self.autres.remove(&id(o)?); }
            "echo" => { let e = self.maintenant() - o["n"].as_f64().ok_or("echo")?; if (0.0..2.0).contains(&e) { self.echo = e * 1000.0; self.trajet = if self.trajet < 0.0 { e } else { self.trajet + (e - self.trajet) * 0.3 }; } }
            "regard" => { if let Some(l) = o["lacet"].as_f64().filter(|l| l.is_finite()) { self.regard = Some(l as f32); } } "voile" => { for i in 0..4 { self.voile[i] = o["c"][i].as_f64().unwrap_or(0.0).clamp(0.0, 1.0) as f32; } self.clair = o["clair"].as_f64().unwrap_or(0.0).clamp(0.0, 1.0) as f32; }
            "corps" => { self.immobile = o["immobile"] == json!(true); if let Some(x) = o["oeil"].as_f64() { self.oeil = x.clamp(0.05, 8.0); } } "calques" => self.lire_calques(&o["c"])?, "place" => { if let (Some(p), true) = (o["p"].as_array().filter(|p| p.len() == 3), self.voyage) { let q: Vec<f64> = p.iter().filter_map(|x| x.as_f64().filter(|x| x.is_finite() && x.abs() < 1e5)).collect(); if let Ok(q) = <[f64; 3]>::try_from(q) { self.placer(q); if let Some(l) = o["lacet"].as_f64().filter(|l| l.is_finite()) { self.regard = Some(l as f32); } } } } "formes" => self.neuves(o)?, _ => {}
        } Ok(())
    }
    /// Des formes et des images qui n'étaient pas là au début : le jeu d'en face vient de les créer.
    fn neuves(&mut self, o: &Value) -> R<()> {
        if !self.chargee { return Err("formes trop tôt".into()); } let (r, t) = (self.restent, self.total); let vide = Map::new(); let l = |k: &str| o[k].as_object().unwrap_or(&vide).clone();
        for (n, v) in l("images") { let (i, e) = self.scene.as_mut().unwrap().image_neuve(&n, &v)?; self.images.push(None); self.lire(e, move |b| { let (l, h, rgba) = ouvrir_png(b)?; Ok(Quoi::Image(i, Image { l, h, rgba })) }); } for (n, v) in l("formes") { let (i, e) = self.scene.as_mut().unwrap().forme_neuve(&n, &v)?; self.formes.push(None); self.lire(e, move |b| Ok(Quoi::Formes(vec![i], Box::new(Forme::lire(b)?)))); }
        (self.restent, self.total) = (r, t); for x in o["choses"].as_array().into_iter().flatten().take(64) { let s = self.scene.as_mut().unwrap(); if s.choses.len() >= 512 { return Err("choses".into()); } let i = s.forme(x)?; s.choses.push(i); } Ok(())
    }
    fn neuve(&mut self, q: Quoi) { match q { Quoi::Image(i, m) => self.images[i] = Some(Arc::new(m)), Quoi::Formes(l, mut f) => { let s = self.scene.as_ref().unwrap(); let communes: Vec<i32> = f.images.iter().map(|n| s.images.iter().position(|x| x.0 == *n).map_or(-1, |i| i as i32)).collect(); for m in &mut f.matieres { m.image = if m.image < 0 { -1 } else { communes[m.image as usize] }; } for i in l { self.formes[i] = Some(Arc::new((*f).clone())); } } _ => {} } }
    fn evenement(&mut self, o: &Value) -> R<()> {
        let x = |v: &Value| v.as_f64().filter(|x| x.is_finite()).ok_or("nombre".to_string()); let vide = vec![]; let l = |k: &str| o[k].as_array().unwrap_or(&vide); if !o["tout"].is_null() { self.convois.clear(); } if !o["zero"].is_null() { self.horloges.l.clear(); }
        for a in l("h") { self.horloges.mettre(x(&a[0])? as u16, x(&a[1])?, x(&a[2])?, x(&a[3])?); } for a in l("n") { if self.convois.len() < 20_000 { self.convois.insert(x(&a[0])? as u32, (x(&a[1])? as usize, x(&a[2])? as u16, x(&a[3])?)); } } for a in l("x") { self.convois.remove(&(x(a)? as u32)); }
        for a in l("s") { let s = x(&a[0])? as usize; if s >= self.sons.len() || self.bruits.len() >= 64 { continue; } let mut p = [0.0; 3]; if !a[1].is_null() { for i in 0..3 { p[i] = x(&a[1][i])? as f32; } } self.bruits.push_back((Bruit { son: s as u32, dans_la_tete: a[1].is_null() as u32, p, volume: x(&a[2])?.clamp(0.0, 1.0) as f32, portee: x(&a[3])?.clamp(0.5, 200.0) as f32 }, x(&a[4])?)); } Ok(())
    }
    fn octets(&mut self, b: &[u8]) -> R<()> {
        if self.scene.is_none() || b.is_empty() { return Err("message".into()); } let mut l = Octets(&b[1..]);
        match b[0] {
            1 => { let h = l.f64()?; self.decaler(h); let ack = l.u32()?; let k = l.u8()?; if k & 1 != 0 { for q in [&mut self.vrai.p, &mut self.vrai.v, &mut self.vrai.porte] { for x in q.iter_mut() { *x = l.f64()?; if x.abs() > 1e6 { return Err("place".into()); } } } self.vrai.sol = k & 2 != 0; if self.dedans && self.voyage && self.chargee { self.corriger(ack); } }
                for _ in 0..l.u16()? { let id = l.u16()?; let p = [l.f32()? as f64, l.f32()? as f64, l.f32()? as f64]; let lacet = l.f32()? as f64; let etat = l.u8()?; if let Some(e) = self.autres.get_mut(&id) { e.dire(Vu { h, p, lacet, etat, ..Default::default() }); } } }
            2 => { let h = l.f64()?; for _ in 0..l.u16()? { let (id, f) = (l.u16()?, l.u16()?); let p = [l.f32()? as f64, l.f32()? as f64, l.f32()? as f64]; let (la, lu, d, demi) = (l.u8()?, l.u8()?, l.u8()?, l.u8()?); if self.etres.len() >= 8192 && !self.etres.contains_key(&id) { continue; } let e = self.etres.entry(id).or_insert_with(etre); if e.fin < 1e17 { *e = etre(); } e.dire(Vu { h, p, lacet: la as f64 * std::f64::consts::PI / 128.0, f, lum: lu as f32 / 255.0, etat: d }); e.demi = demi as f32 / 128.0; e.drapeaux = d; }
                for _ in 0..l.u16()? { if let Some(e) = self.etres.get_mut(&l.u16()?) { e.fin = h; } } }
            3 => {} 5 => { if self.chargee { let n = self.scene.as_ref().unwrap().choses.len(); let t = self.futur(); self.choses.lire(&b[1..], n, t)?; } } _ => return Err("message".into()) } Ok(())
    }

    // --- notre voyageur -----------------------------------------------------------------------------------------------------
    /// Par cette porte ; `p` : les pieds, `v` : l'élan, dans la scène.
    pub fn entrer(&mut self, porte: Option<&str>, p: [f64; 3], v: [f64; 3], lacet: f32) { self.placer(p); self.corps.v = v; self.corps.sol = false; self.avant = self.corps.clone(); self.vrai = self.corps.clone(); self.seq = 0; self.voyage = true; self.dedans = false; self.regard = None; let mut o = json!({"t": "entre", "lacet": lacet}); if let Some(q) = porte { o["porte"] = json!(q); o["p"] = json!(p); o["v"] = json!(v); } self.dire(o); }
    pub fn sortir(&mut self) { self.voyage = false; self.dedans = false; self.menu = None; self.calques.clear(); self.voile = [0.0; 4]; self.clair = 0.0; self.immobile = false; self.oeil = -1.0; self.dire(json!({"t": "sors"})); }
    pub fn impulsion(&mut self, b: u8) { if b & 0xF0 != 0 { self.impulsions = self.impulsions & 15 | b & 0xF0; } self.impulsions |= b & 15; }
    fn un_pas(&mut self, k: &Commande, t: f64, solides: &[Boite]) { if self.immobile { return; } let s = self.scene.as_ref().unwrap(); let h = &self.horloges; match &s.plan { Some(p) => pas::pas_plan(&mut self.corps, k, &s.reglages, p, solides, &|x| h.a(x, t)), None if !s.morceaux.is_empty() => { let mut b = self.morceaux.autour(&self.corps.p, s.reglages.hauteur); b.extend(s.boites.iter().cloned()); pas::pas(&mut self.corps, k, &s.reglages, &b, &|x| h.vitesse(x)) } None => pas::pas_choses(&mut self.corps, k, &s.reglages, &s.boites, solides, &|x| h.vitesse(x)) } }
    fn solides(&self) -> Vec<Boite> { if self.scene.as_ref().unwrap().plan.is_none() { return if self.choses.combien() > 0 { self.choses.solides(&self.corps.p, self.futur()) } else { vec![] }; } self.etres.values().filter(|e| e.drapeaux & 1 != 0 && e.fin > 1e17).filter_map(|e| { let q = e.l.back()?; let d = e.demi as f64; ((q.p[0] - self.corps.p[0]).abs() <= 5.0 && (q.p[2] - self.corps.p[2]).abs() <= 5.0).then(|| Boite { a: [q.p[0] - d, -1e4, q.p[2] - d], b: [q.p[0] + d, 1e4, q.p[2] + d], h: 0, dir: [0.0; 3] }) }).collect() }
    /// Autant de pas de 1/60 s que le temps passé. `avance`, `cote` (à gauche) : −1 à 1 ; `b` : les boutons tenus (pas::SAUT, COURSE, AGIR, SERVIR).
    pub fn marcher(&mut self, avance: f32, cote: f32, b: u8, lacet: f32) {
        let t = self.maintenant(); let dt = t - self.dernier; self.dernier = t; if !self.chargee || !self.voyage { return; } self.reste = (self.reste + dt).min(0.25); let solides = self.solides(); let quand = self.futur();
        while self.reste >= D { self.reste -= D; self.seq += 1; let k = Commande { seq: self.seq, avance: (avance.clamp(-1.0, 1.0) * 127.0).round() as i8, cote: (cote.clamp(-1.0, 1.0) * 127.0).round() as i8, boutons: b | self.impulsions, lacet, ..Default::default() }; self.impulsions = 0; self.avant = self.corps.clone(); let q = quand - self.reste; self.attentes.push_back((k, q)); if self.attentes.len() > 180 { self.attentes.pop_front(); }
            self.un_pas(&k, q, &solides); let dy = self.corps.p[1] - self.avant.p[1]; if self.scene.as_ref().unwrap().plan.is_some() && self.corps.sol && dy > 0.12 { self.avant.p[1] += dy; self.ecart[1] -= dy; }
            self.paquet.extend(k.seq.to_le_bytes()); self.paquet.extend([k.avance as u8, k.cote as u8, k.boutons]); self.paquet.extend(k.lacet.to_le_bytes()); self.n_paquet += 1; if self.n_paquet >= 60 { self.partir(); } }
        if self.n_paquet > 0 { self.partir(); } let e = (-dt * 11.0).exp(); for x in &mut self.ecart { *x *= e; }
    }
    fn partir(&mut self) { let mut b = if self.scene.as_ref().unwrap().jeu { let mut b = vec![2, self.n_paquet]; b.extend((self.heure() - RETARD).to_le_bytes()); b } else { vec![1, self.n_paquet] }; b.append(&mut self.paquet); self.n_paquet = 0; let _ = self.sort.try_send(Message::Binary(b)); }
    /// L'univers dit où on était après la touche `ack` : on repart de là, on refait les suivantes, l'écart se résorbe sans saut visible.
    fn corriger(&mut self, ack: u32) {
        let x = self.corps.p; while self.attentes.front().is_some_and(|a| a.0.seq <= ack) { self.attentes.pop_front(); } if ack == 0 { return; } self.corps = self.vrai.clone(); let solides = self.solides(); for (k, t) in self.attentes.clone() { self.avant = self.corps.clone(); self.un_pas(&k, t, &solides); }
        let d: [f64; 3] = std::array::from_fn(|i| x[i] - self.corps.p[i]); let n = d.iter().map(|x| x * x).sum::<f64>().sqrt(); if n < 1e-6 { return; } self.corrections += 1; self.pire = self.pire.max(n); if n < 3.0 { for i in 0..3 { self.ecart[i] += d[i]; } } else { self.ecart = [0.0; 3]; }
    }
    pub fn pieds(&self) -> [f64; 3] { let k = self.reste / D; std::array::from_fn(|i| self.avant.p[i] + (self.corps.p[i] - self.avant.p[i]) * k + self.ecart[i]) }
    pub fn oeil(&self) -> f64 { if self.oeil > 0.0 { self.oeil } else { self.scene.as_ref().map_or(1.62, |s| s.reglages.oeil) } }

    // --- ce qui se dessine ----------------------------------------------------------------------------------------------------
    /// Ce qui ne bouge jamais, une fois.
    fn cache(&self, i: &crate::lecture::Instance) -> bool { !i.jeu.is_empty() && !self.avoir.is_empty() && self.avoir.contains(i.jeu.trim_start_matches('~')) }
    pub fn fixes(&self) -> Vec<Mobile> { let Some(s) = &self.scene else { return vec![] }; let mut r = vec![]; for i in s.instances.iter().filter(|i| i.mouv.is_none() && !self.cache(i)) { self.morceaux(&mut r, i.forme, i.m, i.teinte, [0.0; 2], "", 0.0); } r }
    fn morceaux(&self, r: &mut Vec<Mobile>, forme: usize, m: M, teinte: [f32; 3], glisse: [f32; 2], anim: &str, t: f64) { let Some(Some(f)) = self.formes.get(forme) else { return }; if f.os.is_empty() { r.push(Mobile { forme: forme as u32, morceau: 0, m, teinte, glisse }); return; } for (k, q) in f.poser(anim, t).iter().enumerate() { if !f.morceaux[k][0].indices.is_empty() { r.push(Mobile { forme: forme as u32, morceau: k as u32, m: mul(&m, q), teinte, glisse }); } } }
    /// Ce qui bouge, à l'heure `t`. Toujours dans le même ordre tant que rien n'arrive ni ne part.
    pub fn mobiles(&self, t: f64) -> Vec<Mobile> {
        let Some(s) = self.scene.as_ref().filter(|_| self.chargee) else { return vec![] }; let mut r = vec![]; let tour = std::f64::consts::TAU;
        for i in &s.instances { let Some(q) = &i.mouv else { continue }; if self.cache(i) { continue; } let o = self.horloges.a(q.h, t); let (mut m, mut g, mut an) = (i.m, [0.0; 2], ("", 0.0));
            match &q.genre { Genre::Tourne => m = mul(&m, &autour(q.axe, (o * q.k as f64 % tour) as f32)), Genre::Va => { let d = q.ampl * (0.5 - 0.5 * (o * q.k as f64 * tour).cos()) as f32; m = mul(&m, &trs(q.axe.map(|x| x * d), [0.0, 0.0, 0.0, 1.0], [1.0; 3])); } Genre::Anim(n) => an = (n, o * q.k as f64), Genre::Defile(k) => g = k.map(|k| (o * k as f64 % 64.0) as f32),
                Genre::Place { si, vaut } => { let u = self.futur(); if (self.horloges.a(q.h + 3, u) as i32 & si) != *vaut { continue; } m = mul(&trs(std::array::from_fn(|k| self.horloges.a(q.h + k as u16, u) as f32), [0.0, 0.0, 0.0, 1.0], [1.0; 3]), &m); } }
            self.morceaux(&mut r, i.forme, m, i.teinte, g, an.0, an.1); }
        let mut c: Vec<_> = self.convois.iter().collect(); c.sort_by_key(|x| *x.0); for (_, (f, h, d0)) in c { let (Some(forme), Some(q)) = (s.convois.get(*f), s.chemins.iter().find(|q| q.h == *h)) else { continue }; let d = ((self.horloges.a(*h, t) - d0) as f32).clamp(0.0, *q.loin.last().unwrap()); let k = q.loin.partition_point(|x| *x < d).clamp(1, q.loin.len() - 1); let (a, b) = (q.points[k - 1], q.points[k]); let g = (d - q.loin[k - 1]) / (q.loin[k] - q.loin[k - 1]).max(1e-6); let la = (a[2] - b[2]).atan2(b[0] - a[0]); self.morceaux(&mut r, *forme, trs(std::array::from_fn(|i| a[i] + (b[i] - a[i]) * g), [0.0, (la / 2.0).sin(), 0.0, (la / 2.0).cos()], [1.0; 3]), [1.0; 3], [0.0; 2], "", 0.0); }
        self.choses.dessiner(t, self.futur(), |f, m, os| { let f = s.choses[f as usize]; let Some(Some(k)) = self.formes.get(f) else { return }; if k.os.is_empty() { r.push(Mobile { forme: f as u32, morceau: 0, m, teinte: [1.0; 3], glisse: [0.0; 2] }); return; } for (i, q) in choses::poser(k, os).iter().enumerate() { if !k.morceaux[i][0].indices.is_empty() { r.push(Mobile { forme: f as u32, morceau: i as u32, m: mul(&m, q), teinte: [1.0; 3], glisse: [0.0; 2] }); } } });
        for (f, q) in self.gens(t) { if let Some(f) = f.or(s.forme_voyageur) { self.morceaux(&mut r, f, trs(q.p.map(|x| x as f32), [0.0, (-q.lacet / 2.0).sin() as f32, 0.0, (-q.lacet / 2.0).cos() as f32], [1.0; 3]), [1.0; 3], [0.0; 2], ["repos", "marche", "saut"][q.etat.min(2) as usize], t); } } r
    }
    fn gens(&self, t: f64) -> Vec<(Option<usize>, Vu)> { let mut l: Vec<_> = self.autres.iter().collect(); l.sort_by_key(|x| *x.0); let t = t - 0.12; l.into_iter().filter_map(|(_, e)| { let (a, b) = e.autour(t); let (Some(a), Some(b)) = (a.or(b), b.or(a)) else { return None }; let de = a.h.max(b.h - 0.06); let k = ((t - de) / (b.h - de).max(1e-6)).clamp(0.0, 1.0); let mut d = (b.lacet - a.lacet) % std::f64::consts::TAU; if d > std::f64::consts::PI { d -= std::f64::consts::TAU; } if d < -std::f64::consts::PI { d += std::f64::consts::TAU; } Some((e.forme, Vu { p: std::array::from_fn(|i| a.p[i] + (b.p[i] - a.p[i]) * k), lacet: a.lacet + d * k, ..a })) }).collect() }
    /// Où sont les autres : (place, lacet, allure).
    pub fn autres(&self) -> Vec<([f64; 3], f64, u8)> { self.gens(self.heure()).into_iter().map(|(_, v)| (v.p, v.lacet, v.etat)).collect() }
    /// Les images dressées, vues de cet œil.
    pub fn dresses(&mut self, oeil: [f64; 3], t: f64) -> Vec<Dresse> {
        let q = t - RETARD; self.etres.retain(|_, e| e.fin > q); let Some(s) = self.scene.as_ref().filter(|_| self.chargee) else { return vec![] }; let g = &s.figures; let mut l: Vec<_> = self.etres.iter().collect(); l.sort_by_key(|x| *x.0); let mut r = vec![];
        for (_, e) in l { let (a, b) = e.autour(q); let (a, k, b) = match (a, b) { (None, Some(b)) => { if e.n > 1 || b.h - q > RETARD * 0.5 { continue; } (b, 0.0, b) } (Some(a), Some(b)) => { let de = a.h.max(b.h - RETARD); let d2: f64 = (0..3).map(|i| (b.p[i] - a.p[i]).powi(2)).sum(); (a, if d2 < 9.0 { ((q - de) / (b.h - de).max(1e-6)).clamp(0.0, 1.0) } else { 0.0 }, b) } (Some(a), None) => (a, 0.0, a), _ => continue }; let p: [f64; 3] = std::array::from_fn(|i| a.p[i] + (b.p[i] - a.p[i]) * k);
            let Some(v) = g.vues.get(a.f as usize) else { continue }; let mut i = 0; if v.len() > 1 { let u = (p[0] - oeil[0]).atan2(-(p[2] - oeil[2])); i = (((a.lacet - u) / (std::f64::consts::TAU / v.len() as f64)).round() as i64).rem_euclid(v.len() as i64) as usize; } let c = v[i]; let miroir = c < 0; let c = g.coupes[if miroir { -c - 1 } else { c } as usize]; let im = g.pages[c.page]; let Some(Some(z)) = self.images.get(im) else { continue }; let (w, h) = (z.l as f32, z.h as f32); let (u0, u1) = (c.x / w, (c.x + c.l) / w);
            r.push(Dresse { image: im as u32, drapeaux: a.etat as u32, ou: p.map(|x| x as f32), lum: a.lum, cadre: [-c.ox * g.m[0], (c.oy - c.h) * g.m[1], (c.l - c.ox) * g.m[0], c.oy * g.m[1]], uv: if miroir { [u1, c.y / h, u0, (c.y + c.h) / h] } else { [u0, c.y / h, u1, (c.y + c.h) / h] } }); } r
    }
    fn lire_calques(&mut self, o: &Value) -> R<()> {
        for nom in ["main", "barre", "avis", "ecran"] { let c = &o[nom]; if o.get(nom).is_none() { continue; } if c.is_null() { self.calques.remove(nom); continue; } let l = c["l"].as_array().filter(|l| l.len() <= 512).ok_or("calque")?; let mut r = vec![]; for a in l { let x = |i: usize, d: f64| -> R<f32> { if a[i].is_null() { return Ok(d as f32); } a[i].as_f64().filter(|x| x.is_finite() && x.abs() <= 1e5).map(|x| x as f32).ok_or("calque".into()) }; r.push((x(0, 0.0)? as usize, x(1, 0.0)?, x(2, 0.0)?, x(3, 1.0)?, x(4, 1.0)?)); }
            self.calques.insert(nom, Reglage { l: r, balance: c["balance"] == json!(true), plein: c["plein"] == json!(true), fin: c["fin"].as_f64().unwrap_or(1e18) }); } Ok(())
    }
    /// Ce qui se pose sur l'écran quand on y est, du fond vers l'avant.
    pub fn calques(&self) -> Vec<Calque> {
        let mut r = vec![]; let Some(s) = &self.scene else { return r }; let g = &s.figures; let uni = |c: [f32; 4]| Calque { image: -1, cadre: [0.0; 4], uv: [0.0; 4], couleur: c }; if !self.chargee { r.push(uni([0.0, 0.0, 0.0, 1.0])); } let (t, mut voila) = (self.heure(), self.voile[3] <= 0.0); let sy = 1.0 / g.toile[1]; let sx = sy / g.toile[2]; let x0 = -g.toile[0] * sx / 2.0;
        for nom in ["main", "barre", "avis", "ecran"] { let Some(c) = self.calques.get(nom).filter(|c| c.fin > t) else { continue }; if !c.balance && !voila { r.push(uni(self.voile)); voila = true; } if c.plein { r.push(uni([0.0, 0.0, 0.0, 1.0])); }
            for (i, x, y, l, a) in &c.l { let Some(v) = g.vues.get(*i) else { continue }; let k = v[0]; let q = g.coupes[if k < 0 { -k - 1 } else { k } as usize]; let im = g.pages[q.page]; let Some(Some(z)) = self.images.get(im) else { continue }; let (w, h) = (z.l as f32, z.h as f32); let (x, y) = (x0 + (x - q.ox) * sx, (y - q.oy) * sy); let e = (l + if *l < 1.0 { self.clair } else { 0.0 }).min(1.0); r.push(Calque { image: im as i32, cadre: [x, y, x + q.l * sx, y + q.h * sy], uv: [q.x / w, q.y / h, (q.x + q.l) / w, (q.y + q.h) / h], couleur: [e, e, e, *a] }); } }
        if !voila { r.push(uni(self.voile)); } r
    }
    pub fn clair(&self) -> f32 { self.clair }
    /// Les bruits dont l'heure est venue.
    pub fn bruits(&mut self) -> Vec<Bruit> { let t = self.heure(); let mut r = vec![]; self.bruits.retain(|(b, h)| if *h <= t { if *h == 0.0 || t - h < 0.5 { r.push(*b); } false } else { true }); r }
    /// Ce qu'on a devant soi, à portée de main.
    pub fn cible(&self, oeil: [f64; 3], regard: [f64; 3]) -> Option<&Cible> { let mut m = (0.8, None); for c in &self.scene.as_ref()?.cibles { let v: [f64; 3] = std::array::from_fn(|i| c.p[i] as f64 - oeil[i]); let d = v.iter().map(|x| x * x).sum::<f64>().sqrt(); if d > 3.0 + c.r as f64 { continue; } let k = (0..3).map(|i| v[i] * regard[i]).sum::<f64>() / d.max(0.01) + c.r as f64 * 0.1; if k > m.0 { m = (k, Some(c)); } } m.1 }
    pub fn agir(&self, cible: &str) { self.dire(json!({"t": "geste", "cible": cible})); }
}
impl Drop for Visite { fn drop(&mut self) { self.dehors.store(true, Relaxed); } }

struct Octets<'a>(&'a [u8]);
impl Octets<'_> {
    fn n<const N: usize>(&mut self) -> R<[u8; N]> { if self.0.len() < N { return Err("message".into()); } let (a, b) = self.0.split_at(N); self.0 = b; Ok(a.try_into().unwrap()) }
    fn u8(&mut self) -> R<u8> { Ok(self.n::<1>()?[0]) } fn u16(&mut self) -> R<u16> { Ok(u16::from_le_bytes(self.n()?)) } fn u32(&mut self) -> R<u32> { Ok(u32::from_le_bytes(self.n()?)) }
    fn f32(&mut self) -> R<f32> { let x = f32::from_le_bytes(self.n()?); if x.is_finite() { Ok(x) } else { Err("nombre".into()) } } fn f64(&mut self) -> R<f64> { let x = f64::from_le_bytes(self.n()?); if x.is_finite() { Ok(x) } else { Err("nombre".into()) } }
}
