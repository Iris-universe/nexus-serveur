//! Un univers sur un port : `POST /etat` (le courrier signé du multivers), `GET /f/EMPREINTE` (formes, sons, décor), `/scene` (WebSocket), le reste : la page web.
//! Le serveur tient les règles : il refait chaque pas des voyageurs, et ne croit d'eux que leurs touches.
use crate::{bagage::{self, Bagage, Cle}, arbre::Arbre, choses::{Chose, Dites, PoseOs}, hote::{self, Hote}, forme::{Forme, V3}, pas::{self, Boite, Commande, Corps, Plan, Reglages}, tic::{self, Etre, Vu}};
use futures_util::{SinkExt, StreamExt};
use hmac::{Hmac, Mac};
use serde_json::{json, Value};
use sha2::{Digest, Sha256};
use std::{collections::{BTreeMap, HashMap, HashSet, VecDeque}, io::Write, sync::{Arc, Mutex}, time::Instant};
use tokio::{io::{AsyncReadExt, AsyncWriteExt}, net::{TcpListener, TcpStream}, sync::mpsc, time::{timeout, Duration}};
use tokio_tungstenite::tungstenite::{protocol::WebSocketConfig, Message};

pub const VERSION: u32 = 1;
const VISITEURS: usize = 32;
/// Les numéros des visiteurs restent en dessous.
pub const GENS: u16 = 60_000;

/// Où l'on passe. `p` : le bas du passage, au milieu ; `yaw` en degrés, 0 = le passage fait face à +Z.
#[derive(Clone)] pub struct Porte { pub id: &'static str, pub p: [f64; 3], pub yaw: f64 }

/// Tout ce qui ne change pas : des données.
#[derive(Default)] pub struct Scene {
    pub nom: String, pub formes: BTreeMap<String, Forme>, /** PNG, 2048 points de côté au plus. */ pub images: BTreeMap<String, Vec<u8>>, /** WAV. */ pub sons: BTreeMap<String, Vec<u8>>,
    /** instances, chemins, lumieres, ciel, brouillard, particules, sources, cibles : voir docs/SCENE.md */ pub decor: Value,
    pub boites: Vec<Boite>, pub reglages: Reglages, pub depart: [f64; 3], pub portes: Vec<Porte>, pub voyageur: &'static str, pub commandes: Value,
    /** Des salles et des murs dans tous les sens, au lieu des boîtes. */ pub plan: Option<Arc<Plan>>, /** Ou un monde de plans, avec pentes, étages et eau. */ pub arbre: Option<Arc<Arbre>>, /** Comment se lit une image : {nom: {net, bord, suite, periode}}. */ pub reglages_images: BTreeMap<String, Value>,
    /** Les images découpées que `figures` et `calques` désignent par leur rang. */ pub figures: Option<Value>, /** Ajouté tel quel à « voyageur » : balance, jeu… */ pub plus: Value,
    /** Un monde à plat, ou un écran en direct : comment on y passe (docs/PLAT.md). */ pub plat: Option<Value>,
    /** Plus bas que ça, on est tombé : retour à `depart`. Calculé à l'ouverture. */ pub fond: f64,
    /** Le corps de Tic ici (tic.rs). Rien à dire pour qu'il puisse venir. */ pub tic: Etre,
}
/// Une image dressée face au joueur : une créature, un objet, un projectile. `f` : son rang dans `Scene.figures` ; `drapeaux` : 1 barre la route, 2 presque invisible, 4 file droit, 8 vit.
#[derive(Clone, Copy, PartialEq, Debug)] pub struct Figure { pub id: u16, pub f: u16, pub p: [f32; 3], pub lacet: u8, pub lum: u8, pub drapeaux: u8, pub demi: u8 }
/// Un corps en volume : `f` son rang dans `decor.corps`, `pose` et `peau` ce qu'il montre. `drapeaux` : 1 barre la route, 8 vit, 16 file (ses changements partent moins souvent), 32 éclaire. `angles` : lacet, tangage, roulis, en 1/256 de tour.
/// `boite` : demi-largeur, bas et haut autour de `p`, en 1/32 m.
#[derive(Clone, Copy, PartialEq, Debug)] pub struct Pose { pub id: u16, pub f: u16, pub pose: u8, pub peau: u8, pub drapeaux: u8, pub p: [f32; 3], pub angles: [u8; 3], pub lum: [u8; 3], pub boite: (u8, i8, u8) }
/// Ce que fait un visiteur sur l'écran d'un logiciel (docs/PLAT.md). x, y : des points de cet écran.
#[derive(Clone, Copy, Debug, PartialEq)] pub enum Entree { Souris(i16, i16), Bouton(u8, bool), Molette(i8), Touche(u32, bool) }
/// Où mettre un voyageur que l'univers déplace lui-même.
#[derive(Clone, Copy, Debug)] pub struct Place { pub p: [f64; 3], pub lacet: f32 }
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

    // --- pour un jeu : plusieurs lieux, une partie par visiteur, des créatures. Rien d'obligatoire. ---
    /// Combien de scènes ; `scene` est la première.
    fn lieux(&self) -> usize { 1 }
    fn scene_de(&mut self, _lieu: usize) -> Scene { self.scene() }
    /// Quelqu'un regarde par cette porte. `visiteur` : 64 lettres qui le désignent chez nous et nulle part ailleurs, ou rien.
    fn arrive(&mut self, _qui: u16, _visiteur: &str, _porte: &str) {}
    /// Il ne regarde plus.
    fn parti(&mut self, _qui: u16) {}
    /// Il passe la porte ; `corps` est déjà là où il l'a traversée.
    fn entre(&mut self, _qui: u16, _corps: &mut Corps, _lacet: f32, _heure: f64, _e: &mut Envoi) {}
    fn sort(&mut self, _qui: u16, _heure: f64, _e: &mut Envoi) {}
    fn lieu(&self, _qui: u16) -> usize { 0 }
    /// Son lieu vient de changer : il charge l'autre scène, ses pas ne comptent plus.
    fn change(&mut self, _qui: u16) {}
    /// Il l'a chargée.
    fn pret(&mut self, _qui: u16) {}
    fn place(&self, _qui: u16) -> Option<Place> { None }
    // --- pour un couloir : on entre par une porte, on ressort par une autre (docs/COULOIR.md) ---
    /// Cette porte-là s'ouvre-t-elle pour lui ? Fin d'un niveau, clé trouvée… Sans rien dire : il suffit de l'atteindre.
    fn ouverte(&self, _qui: u16, _porte: &str, _corps: &Corps) -> bool { true }
    /// Il est ressorti par cette porte ; `sort` suit.
    fn franchie(&mut self, _qui: u16, _porte: &str, _heure: f64, _e: &mut Envoi) {}
    /// Par quelles sortes de portes on entre ici : « simple », « tablette », « couloir ».
    fn entrer(&self, _porte: &str) -> &'static [&'static str] { &["simple", "tablette", "couloir"] }
    // --- une faille : le voyageur déchire l'air devant lui pour partir vers un autre univers (docs/FAILLES.md) ---
    /// En a-t-il le droit, là où il en est ? Où elle s'ouvre, la bibliothèque le cherche.
    fn faille(&self, _qui: u16, _corps: &Corps) -> bool { true }
    /// Un pas pour voir si la place est libre, dans la physique de sa partie à lui.
    fn essai(&mut self, _qui: u16, c: &mut Corps, k: &Commande, s: &Scene, heure: f64) { self.tic_marche(c, k, &s.reglages, s, heure); }
    /// Ces deux-là se voient-ils ? (même lieu, déjà vérifié)
    fn ensemble(&self, _a: u16, _b: u16) -> bool { true }
    fn etat_de(&self, _qui: u16, heure: f64) -> Vec<Value> { self.etat(heure) }
    /// Un pas de ce voyageur, d'après une touche. Le joueur le devine avec le même calcul.
    fn marche(&mut self, _qui: u16, c: &mut Corps, k: &Commande, s: &Scene, _heure: f64) { pas::pas(c, k, &s.reglages, &s.boites, &|x| self.vitesse(x)); }
    /// Après `tour` : ce que l'univers a changé à son corps (repoussé, retenu, déplacé).
    fn corrige(&mut self, _qui: u16, _c: &mut Corps) {}
    /// Ce qui bouge librement autour de lui : (numéro de version, heure, tout). Seuls les changements partent.
    fn figures(&self, _qui: u16) -> Option<(u64, f64, &[Figure])> { None }
    /// L'écran en direct (`Scene.plat.ecran`) : ce qui a changé depuis l'image que ce visiteur a déjà, prêt à partir ; `vu` : la dernière qu'il dit avoir montrée. None : rien de neuf, ou il n'a pas le droit de voir.
    fn ecran(&mut self, _qui: u16, _vu: u32) -> Option<Vec<u8>> { None }
    /// Sa souris et son clavier, seulement pendant qu'il est dedans.
    fn entree(&mut self, _qui: u16, _l: &[Entree]) {}
    /// Des gens que l'univers fait marcher lui-même, l'hôte par exemple : (numéro à partir de `GENS`, place, lacet, allure : 0 arrêté, 1 marche, 2 en l'air).
    fn gens(&self) -> Vec<(u16, [f32; 3], f32, u8)> { vec![] }
    /// Pareil, en volume.
    fn poses(&self, _qui: u16) -> Option<(u64, f64, &[Pose])> { None }

    /// Ce que le moteur d'un jeu fait bouger (choses.rs) : (numéro de version, heure, tout, les os). Seuls les changements partent.
    fn choses(&self, _qui: u16) -> Option<(u64, f64, &[Chose], &[PoseOs])> { None }
    /// Des formes et des images créées depuis l'ouverture ; `choses` : celles que le message 5 pourra nommer, à la suite.
    fn neuves(&mut self) -> Option<Neuves> { None }

    // --- Tic (tic.rs) : tout l'univers est son nid. Rien d'obligatoire. ---
    /// Le lieu où il est : une seule partie, un seul niveau à la fois.
    fn tic_lieu(&mut self) -> usize { 0 }
    /// Ce visiteur-là est-il au même endroit que lui ?
    fn tic_voit(&self, _qui: u16) -> bool { true }
    /// Un pas de son corps, dans la physique d'ici.
    fn tic_marche(&mut self, c: &mut Corps, k: &Commande, r: &Reglages, s: &Scene, _heure: f64) { match (&s.arbre, &s.plan) { (Some(a), _) => { crate::arbre::pas_arbre(c, k, r, a, &[], &|_| (0.0, 0.0)); } (_, Some(p)) => pas::pas_plan(c, k, r, p, &[], &|_| 0.0), _ => pas::pas(c, k, r, &s.boites, &|x| self.vitesse(x)) } }
    /// Où il est, pour un univers qui le montre à sa façon (`Etre::forme` vide). None : il n'est pas là.
    fn tic(&mut self, _vu: Option<Vu>) {}
}

#[derive(Default)] pub struct Neuves { pub formes: BTreeMap<String, Forme>, pub images: BTreeMap<String, Vec<u8>>, pub choses: Vec<String> }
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
#[derive(Clone)] struct Fichier { genre: &'static str, gz: Arc<Vec<u8>> }
struct Session { tx: mpsc::Sender<Message>, corps: Option<Corps>, file: VecDeque<Commande>, ack: u32, lacet: f32, budget: f64, entree: Instant, vu: HashMap<u16, ([f32; 4], u8)>, gestes: f64, saute: u32, /** Tiré pour ce passage : le seul bagage qu'on lui prendra le redit. */ jeton: String, /** À qui répondre : sa clé, et le nombre qu'il attend. */ retour: Option<(String, String)>, lieu: usize, genre: Version, attend: bool, figures: HashMap<u16, Figure>, version: u64, poses: HashMap<u16, Pose>, version_p: u64, tic: bool, passage: Option<Passage>, faille: Option<Faille>, ecran_vu: u32, /** Son client sait montrer ce qui bouge librement. */ choses: Option<Dites>, version_c: u64, /** Sa scène est chargée : on peut lui dire ce qui bouge. */ montre: bool }
/// Sa faille : où elle est, et jusqu'à quand on peut rentrer par elle.
struct Faille { q: Porte, fin: Instant }
/// Une traversée, dite par le Minecraft d'où il vient : son numéro, la porte de sortie, et de quoi signer pour ce Minecraft-là. Le voyageur porte nos mots, il ne peut pas les écrire.
struct Passage { de: String, nous: String, secret: String, numero: String, porte: String, ouverte: bool, /** Il dit être sorti : ses derniers pas se jouent, puis on regarde. */ sort: Option<Instant> }
impl Passage {
    fn dire(&self, quoi: &str) -> Value { let h = maintenant().to_string(); let c = format!("{quoi}\n{}", self.porte); json!({"t": "issue", "quoi": quoi, "porte": self.porte, "heure": h, "sceau": signer(&self.secret, ["issue", &h, &self.numero, &self.nous, &self.de], c.as_bytes())}) }
}
fn maintenant() -> i64 { std::time::SystemTime::now().duration_since(std::time::UNIX_EPOCH).unwrap().as_millis() as i64 }
struct Etat { sessions: HashMap<u16, Session>, suivant: u16, univers: Box<dyn Univers>, tic: Option<tic::Nid> }
struct Lieu { scene: Scene, bienvenue: HashMap<Version, Value> }
struct Maison { fini: std::sync::atomic::AtomicBool, etat: Mutex<Etat>, fichiers: Mutex<HashMap<String, Fichier>>, /** Ce qui est arrivé depuis l'ouverture, redit à chaque nouveau venu. */ plus: Mutex<Vec<String>>, lieux: Vec<Lieu>, debut: Instant, id: String, nom: String, page: Option<&'static str>, entree: String, voisins: HashMap<String, String>, joindre: HashMap<String, String>, hote: Option<Arc<Hote>>, failles: bool, poste: mpsc::UnboundedSender<(String, Value)>, cle: Cle, /** clé publique d'un voisin → son nom, dits par lui dans son courrier signé */ signataires: Mutex<HashMap<String, String>> }
impl Maison {
    fn dimensions(&self) -> Vec<Value> { let g = self.etat.lock().unwrap(); let s = &self.lieux[0].scene; s.portes.iter().map(|p| json!({"id": format!("scene:{}", p.id), "nom": self.nom, "entrer": g.univers.entrer(p.id)})).collect() }
    /// La clé partagée avec ce Minecraft, et notre nom pour lui. Celui qui voyage nous a fait signe avant : sa clé est déjà là.
    fn connu(&self, de: &str, cle: &str) -> Option<(String, String)> { if let Some(c) = self.voisins.get(de) { return Some((c.clone(), self.id.clone())); } let l = self.hote.as_ref()?; Some((l.deja(cle)?, l.moi.clone())) }
}
#[derive(Default)] pub struct Options { pub id: String, pub ecoute: String, /** Où un joueur nous joint, si ce n'est pas par la liaison. */ pub adresse: String, /** voisin → clé partagée (voisins.json) */ pub voisins: HashMap<String, String>, /** voisin → où le joindre : Tic peut alors rentrer chez lui par là. */ pub joindre: HashMap<String, String>, /** Tic ne vient pas ici. */ pub sans_tic: bool, /** Aucune faille ne s'ouvre d'ici. */ pub sans_failles: bool, /** nexus-lien et le fichier de clé. */ pub lien: Option<(String, String)>, pub page: Option<&'static str>,
    /** Le nom montré, sinon celui de la scène. */ pub nom: Option<String>, /** Hébergé par quelqu'un, sans réglage : hote.rs. */ pub chez_soi: bool, /** Sur invitation. */ pub code: Option<String>, pub relais: bool, pub salon: Option<String>, pub verrou: Option<std::fs::File>,
    /** La liaison sans programme à côté. */ pub interne: Option<hote::Interne>, /** Dans un autre programme : ce qui nous ferme, au lieu de Ctrl+C ; `servir` rend alors la main. */ pub arreter: Option<Arc<tokio::sync::Notify>>, /** Appelé une fois ouvert. */ pub ouvert: Option<Box<dyn FnOnce(Ouvert) + Send + Sync>> }
/// Ce qu'on peut dire d'un univers qui vient d'ouvrir. `invitation` : le code à donner, s'il est sur invitation.
#[derive(Clone, Debug, Default)] pub struct Ouvert { pub port: u16, pub cle: String, pub nom: String, pub invitation: Option<String> }

fn empreinte(b: &[u8]) -> String { hex::encode(Sha256::digest(b)) }
fn gz(b: &[u8]) -> Vec<u8> { let mut e = flate2::write::GzEncoder::new(vec![], flate2::Compression::best()); e.write_all(b).unwrap(); e.finish().unwrap() }
fn gz_vite(b: &[u8]) -> Vec<u8> { let mut e = flate2::write::GzEncoder::new(vec![], flate2::Compression::fast()); e.write_all(b).unwrap(); e.finish().unwrap() }
fn sorties(p: [f64; 3]) -> [f64; 3] { p.map(|x| (x * 1000.0).round() / 1000.0) }

pub async fn servir(mut u: Box<dyn Univers>, mut o: Options) -> std::io::Result<()> {
    let mut fichiers: HashMap<String, Fichier> = HashMap::new(); let mut lieux = vec![];
    let mut ranger = |b: Vec<u8>, genre| { let e = empreinte(&b); let n = fichiers.entry(e.clone()).or_insert_with(|| Fichier { genre, gz: Arc::new(gz(&b)) }).gz.len(); json!({"sha": e, "octets": b.len(), "gz": n}) };
    for lieu in 0..u.lieux() { let mut scene = u.scene_de(lieu); scene.fond = scene.boites.iter().map(|b| b.a[1] - 10.0).fold(-30.0, f64::min); if scene.tic.accueille && scene.tic.forme == "tic" { scene.formes.entry("tic".into()).or_insert_with(tic::creature); } let mut bienvenue = HashMap::new();
    let decor = ranger(scene.decor.to_string().into_bytes(), "application/json"); let sons: BTreeMap<_, _> = scene.sons.iter().map(|(k, b)| (k.clone(), ranger(b.clone(), "audio/wav"))).collect();
    let images: BTreeMap<_, _> = scene.images.iter().map(|(k, b)| { let mut v = ranger(b.clone(), "image/png"); if let Some(Value::Object(r)) = scene.reglages_images.get(k) { v.as_object_mut().unwrap().extend(r.clone()); } (k.clone(), v) }).collect();
    let r = &scene.reglages; let boites: Vec<_> = scene.boites.iter().map(|b| if b.h == 0 { json!([b.a[0], b.a[1], b.a[2], b.b[0], b.b[1], b.b[2]]) } else { json!([b.a[0], b.a[1], b.a[2], b.b[0], b.b[1], b.b[2], b.h, b.dir[0], b.dir[1], b.dir[2]]) }).collect(); let boites = ranger(match (&scene.plan, &scene.arbre) { (Some(p), _) => json!({"boites": boites, "plan": pas::en_json(p)}), (_, Some(a)) => json!({"boites": boites, "arbre": a.en_json()}), _ => json!(boites) }.to_string().into_bytes(), "application/json"); let figures = scene.figures.as_ref().map(|f| ranger(f.to_string().into_bytes(), "application/json"));
    for v in [Version::Fine, Version::Moyenne, Version::Legere, Version::Plate] {
        let mut poids = 0; let f: BTreeMap<_, _> = scene.formes.iter().map(|(k, f)| (k.clone(), match v {
            Version::Plate => { let [a, z] = f.boite(); let (mut s, mut n) = ([0u64; 3], 0u64); for c in f.niveaux.last().unwrap().mailles.iter().flat_map(|m| &m.c) { for i in 0..3 { s[i] += c[i] as u64; } n += 1; } json!({"boite": [a, z], "couleur": s.map(|x| x / n.max(1))}) }
            _ => { let b = ranger(f.glb(v as usize, v != Version::Legere), "model/gltf-binary"); poids += b["gz"].as_u64().unwrap(); b } })).collect();
        if lieu == 0 { println!("version {v:?} : {} formes, {} Ko", f.len(), poids / 1024); }
        let mut w = json!({"t": "bienvenue", "scene": VERSION, "univers": o.id, "nom": scene.nom, "version": format!("{v:?}").to_lowercase(), "formes": f, "images": if matches!(v, Version::Fine | Version::Moyenne) || v == Version::Legere && scene.decor["choses"].is_array() { json!(images) } else { json!({}) }, "sons": sons, "decor": decor, "collisions": boites, "depart": scene.depart, "voyageur": {"forme": scene.voyageur, "largeur": r.largeur, "hauteur": r.hauteur, "oeil": r.oeil, "marche": r.marche, "course": r.course, "saut": r.saut, "gravite": r.gravite, "accel_sol": r.accel_sol, "accel_air": r.accel_air, "marche_haute": r.marche_haute},
            "portes": scene.portes.iter().map(|p| json!({"id": p.id, "p": p.p, "yaw": p.yaw})).collect::<Vec<_>>(), "commandes": scene.commandes, "failles": !o.sans_failles}); if let Some(p) = &scene.plat { w["plat"] = p.clone(); }
        let m = w["voyageur"].as_object_mut().unwrap(); if r.frottement > 0.0 { m.insert("frottement".into(), json!(r.frottement)); m.insert("cote".into(), json!(r.cote)); } if let Value::Object(p) = &scene.plus { m.extend(p.clone()); } if let Some(f) = &figures { w["figures"] = f.clone(); } bienvenue.insert(v, w);
    }
    // tout est rangé : un univers de trente niveaux ne garde pas deux fois ses images
    scene.formes.clear(); scene.images.clear(); scene.sons.clear(); scene.decor = Value::Null; scene.figures = None;
    lieux.push(Lieu { scene, bienvenue }); }
    let l = TcpListener::bind(&o.ecoute).await?; let port = l.local_addr()?.port(); println!("{} : {}", o.id, l.local_addr()?); let nom = o.nom.clone().unwrap_or_else(|| lieux[0].scene.nom.clone());
    // la liaison d'abord : c'est elle qui donne notre identité
    let mut liaison = None; if o.lien.is_some() { match hote::lier(&o, &nom, port).await { Ok(x) => liaison = Some(x), Err(e) if o.chez_soi => return Err(std::io::Error::other(e.to_string())), Err(e) => eprintln!("liaison : {e}") } }
    let hote = liaison.as_ref().map(|x| x.0.clone()); let entree = if !o.adresse.is_empty() { format!("scene:{}", o.adresse) } else if let Some(h) = &hote { h.entree() } else { format!("scene:127.0.0.1:{port}") }; let (id, nom) = hote.as_ref().map_or((o.id.clone(), nom), |h| (h.id.clone(), h.nom.clone()));
    if let Some(h) = &hote { println!("clé {}", h.moi); if o.chez_soi { println!("\n  « {nom} » est ouvert{}.\n{}  Ctrl+C pour fermer : les visiteurs rentrent chez eux.\n", if h.code.is_some() { " sur invitation" } else { " à tous" }, match h.invitation() { Some(c) => format!("  Le code à donner : {c}\n  Dans Minecraft : /nexus multivers rejoindre CODE\n"), None => "  Il apparaît tout seul dans la tablette et les portails des autres.\n".into() }); } }
    // la même clé que la liaison, qui vient de la créer au besoin : c'est elle qui signe les bagages
    let cle = Cle::ouvrir(o.lien.as_ref().map(|x| x.1.as_str()))?;
    // Tic : son nid parle à un port à lui, sur cette machine seulement, avec une clé
    let nl = TcpListener::bind("127.0.0.1:0").await?; let nid = o.lien.as_ref().filter(|_| !o.sans_tic && o.interne.is_none() && lieux.iter().any(|l| l.scene.tic.accueille)).and_then(|(p, cle)| Some(tic::Nid::new(&id, p.into(), std::path::Path::new(cle).with_file_name("tic"), o.voisins.keys().cloned().collect(), hote::hasard(24).ok()?, nl.local_addr().ok()?.port())));
    let (poste, colis) = mpsc::unbounded_channel();
    let m = Arc::new(Maison { fini: false.into(), etat: Mutex::new(Etat { sessions: HashMap::new(), suivant: 1, univers: u, tic: nid }), joindre: o.joindre, poste, fichiers: Mutex::new(fichiers), plus: Default::default(), lieux, debut: Instant::now(), page: if o.code.is_some() { None } else { o.page }, id, nom, entree, voisins: o.voisins, hote, failles: !o.sans_failles, cle, signataires: Mutex::new(HashMap::new()) });
    { let m = m.clone(); std::thread::spawn(move || boucle(m)); }
    if m.etat.lock().unwrap().tic.is_some() { tokio::spawn(facteur(m.clone(), colis)); let m = m.clone(); tokio::spawn(async move { let mut b = tokio::time::interval(Duration::from_secs(1)); loop { tokio::select! {
        _ = b.tick() => if let Some(t) = &mut m.etat.lock().unwrap().tic { t.eveiller(); },
        x = nl.accept() => if let Ok((t, _)) = x { let m = m.clone(); tokio::spawn(async move { let _ = timeout(Duration::from_secs(8), ecouter_nid(m, t)).await; }); } } } }); }
    if let Some(f) = o.ouvert.take() { f(Ouvert { port, cle: m.hote.as_ref().map(|h| h.moi.clone()).unwrap_or_default(), nom: m.nom.clone(), invitation: m.hote.as_ref().and_then(|h| h.invitation()) }); }
    let chez_soi = o.chez_soi; let embarque = o.arreter.is_some(); let arreter = o.arreter.take(); let fin = { let m = m.clone(); async move {
        match arreter { Some(a) => a.notified().await, None => arret().await } if chez_soi && !embarque { println!("Fermeture…"); }
        // les visiteurs d'abord : leur jeu voit la ligne se fermer et les ramène à leur porte
        coucher(&m).await; m.fini.store(true, std::sync::atomic::Ordering::Relaxed); m.etat.lock().unwrap().sessions.clear(); if let Some((h, p, ecrit)) = liaison { if chez_soi { h.adieu().await; } tokio::time::sleep(Duration::from_millis(300)).await; ecrit.abort(); if let Some(mut p) = p { let _ = timeout(Duration::from_secs(4), p.wait()).await; } } if !embarque { std::process::exit(0); } } };
    let accueil =     async { loop { let (t, _) = l.accept().await?; let m = m.clone(); tokio::spawn(async move { let _ = t.set_nodelay(true); if let Err(e) = recevoir(m, t).await { if std::env::var("BAVARD").is_ok() { eprintln!("{e}"); } } }); } #[allow(unreachable_code)] Ok::<(), std::io::Error>(()) };
    tokio::select! { r = accueil => r, _ = fin => Ok(()) }
}

/// Ctrl+C, la fenêtre fermée, ou le système qui arrête le service.
async fn arret() {
    #[cfg(unix)] { let mut t = tokio::signal::unix::signal(tokio::signal::unix::SignalKind::terminate()).unwrap(); let mut f = tokio::signal::unix::signal(tokio::signal::unix::SignalKind::hangup()).unwrap(); tokio::select! { _ = tokio::signal::ctrl_c() => {} _ = t.recv() => {} _ = f.recv() => {} } }
    #[cfg(windows)] { let mut f = tokio::signal::windows::ctrl_close().unwrap(); let mut e = tokio::signal::windows::ctrl_shutdown().unwrap(); tokio::select! { _ = tokio::signal::ctrl_c() => {} _ = f.recv() => {} _ = e.recv() => {} } }
}

// --- la partie -------------------------------------------------------------------------------------------------------
fn boucle(m: Arc<Maison>) {
    let mut n = 0u64; let mut avant = 0.0;
    loop {
        if m.fini.load(std::sync::atomic::Ordering::Relaxed) { return; } n += 1; let but = n as f64 / 60.0; let ici = m.debut.elapsed().as_secs_f64(); if but > ici { std::thread::sleep(Duration::from_secs_f64(but - ici)); } else if ici - but > 0.5 { n = (ici * 60.0) as u64; }
        let h = m.debut.elapsed().as_secs_f64(); let dt = h - avant; avant = h; let mut g = m.etat.lock().unwrap(); let Etat { sessions, univers, tic, .. } = &mut *g; let mut e = Envoi::default(); univers.tour(h, &mut e);
        for (i, s) in sessions.iter_mut() { s.budget = (s.budget + dt * 60.0 * 1.03).min(45.0); s.gestes = (s.gestes + dt * 8.0).min(12.0); let ou = univers.lieu(*i);
            // un autre lieu : la même liaison, une autre scène ; ses pas ne comptent plus tant qu'il ne l'a pas chargée
            if ou != s.lieu { s.lieu = ou; s.file.clear(); s.figures.clear(); s.version = 0; s.poses.clear(); s.version_p = 0; s.faille = None; s.attend = s.corps.is_some(); s.tic = false; s.montre = false; univers.change(*i); accueillir(&m, &**univers, *i, s, h); }
            let Some(c) = &mut s.corps else { continue }; univers.corrige(*i, c); if s.attend { continue; } let scene = &m.lieux[ou].scene;
            // un pas par touche reçue, jamais plus que le temps écoulé : aller plus vite que les règles ne sert à rien
            while s.budget >= 1.0 { let Some(k) = s.file.pop_front() else { break }; s.budget -= 1.0; univers.marche(*i, c, &k, scene, h); s.ack = k.seq; s.lacet = k.lacet; if c.p[1] < scene.fond && scene.plan.is_none() && scene.arbre.is_none() { *c = Corps { p: scene.depart, ..Default::default() }; } } }
        // Tic : son corps fait un pas dans la même physique que tout le monde
        let mut vu = None; if let Some(t) = tic { let ou = univers.tic_lieu(); let scene = &m.lieux[ou].scene; for v in e.tous.iter().chain(e.un.iter().map(|x| &x.1)) { t.entendre(v); }
            let gens = sessions.iter().filter(|(i, s)| s.lieu == ou && univers.tic_voit(**i)).filter_map(|(i, s)| s.corps.as_ref().map(|c| (*i, c.p, c.v[0].hypot(c.v[2]) > 0.4))).collect(); let allures: HashMap<u16, f64> = if t.la && n % 30 == 0 { t.horloges().map(|x| (x, univers.vitesse(x))).collect() } else { HashMap::new() };
            t.tour(h, ou, scene, gens, sessions.len(), &allures, &mut |c, k, r| univers.tic_marche(c, k, r, scene, h)); vu = t.vu(); univers.tic(vu);
            for (i, s) in sessions.iter_mut() { let voit = !t.forme().is_empty() && vu.is_some() && s.lieu == ou && univers.tic_voit(*i); if voit != s.tic { s.tic = voit; s.vu.remove(&0); let _ = s.tx.try_send(Message::Text(if voit { json!({"t": "voyageur", "id": 0, "forme": t.forme()}) } else { json!({"t": "part", "id": 0}) }.to_string())); } } }
        if n % 15 == 0 { let t = Instant::now(); let l: Vec<u16> = sessions.iter().filter(|(_, s)| s.faille.as_ref().is_some_and(|f| f.fin < t)).map(|(i, _)| *i).collect(); for i in l { recoudre(sessions, i); } }
        let mut partis = vec![]; for (i, s) in sessions.iter_mut() { let (Some(c), Some(p)) = (&s.corps, &mut s.passage) else { continue };
            if let Some(fin) = p.sort { if (s.file.is_empty() || Instant::now() > fin) && !s.attend || Instant::now() > fin + Duration::from_secs(1) { let bon = p.ouverte && m.lieux[s.lieu].scene.portes.iter().any(|q| q.id == p.porte && devant(q, &c.p)); let _ = s.tx.try_send(Message::Text(p.dire(if bon { "franchie" } else { "refusee" }).to_string())); partis.push((*i, bon.then(|| p.porte.clone()))); } continue; }
            if n % 6 == 0 { let o = univers.ouverte(*i, &p.porte, c); if o != p.ouverte { p.ouverte = o; let _ = s.tx.try_send(Message::Text(p.dire(if o { "ouverte" } else { "fermee" }).to_string())); } } }
        for (i, porte) in partis { if let Some(p) = porte { univers.franchie(i, &p, h, &mut e); } partir(&m, sessions, &mut **univers, i, h, &mut e); }
        diffuser(sessions, e);
        for (i, s) in sessions.iter_mut() { if let Some((v, t, l)) = univers.figures(*i) { if v != s.version { s.version = v; montrer(s, t, l); } } if let Some((v, t, l)) = univers.poses(*i) { if v != s.version_p { s.version_p = v; montrer_poses(s, t, l); } } }
        for (i, s) in sessions.iter_mut() { if m.lieux[s.lieu].scene.plat.is_some() { if let Some(b) = univers.ecran(*i, s.ecran_vu) { let _ = s.tx.try_send(Message::Binary(b)); } } }
        if let Some(x) = univers.neuves() { ajouter(&m, sessions, x); }
        if n % 3 == 0 { for (i, s) in sessions.iter_mut() { if !s.montre || s.attend { continue; } if let Some((v, t, l, os)) = univers.choses(*i) { if v != s.version_c { s.version_c = v; let oeil = s.corps.as_ref().map_or(m.lieux[s.lieu].scene.depart, |c| c.p); if s.tx.capacity() > 8 { if let Some(b) = s.choses.as_mut().unwrap().ecrire(t, l, os, oeil) { let _ = s.tx.try_send(Message::Binary(b)); } } } } } }
        if n % 3 == 0 && (vu.is_some() || sessions.values().any(|s| s.corps.is_some())) { let lui = vu.map(|v| (0u16, [v.p[0] as f32, v.p[1] as f32, v.p[2] as f32, v.lacet], v.geste));
            let tous: Vec<(u16, [f32; 4], u8)> = sessions.iter().filter_map(|(i, s)| s.corps.as_ref().map(|c| (*i, [c.p[0] as f32, c.p[1] as f32, c.p[2] as f32, s.lacet], if !c.sol { 2 } else if c.v[0].hypot(c.v[2]) > 0.4 { 1 } else { 0 }))).chain(univers.gens().into_iter().filter(|g| g.0 >= GENS).map(|(i, p, l, a)| (i, [p[0], p[1], p[2], l], a))).collect();
            for (i, s) in sessions.iter_mut() { let mut b = vec![1u8]; b.extend(h.to_le_bytes()); b.extend(s.ack.to_le_bytes()); match &s.corps { Some(c) => { b.push(1 | (c.sol as u8) << 1); for x in c.p.iter().chain(&c.v).chain(&c.porte) { b.extend(x.to_le_bytes()); } } None => b.push(0) }
                let l: Vec<_> = tous.iter().chain(lui.iter().filter(|_| s.tic)).filter(|x| x.0 != *i && s.vu.get(&x.0) != Some(&(x.1, x.2))).collect(); if s.corps.is_none() && l.is_empty() { s.saute += 1; if s.saute < 20 { continue; } } s.saute = 0;
                b.extend((l.len() as u16).to_le_bytes()); for x in l { b.extend(x.0.to_le_bytes()); for v in x.1 { b.extend(v.to_le_bytes()); } b.push(x.2); s.vu.insert(x.0, (x.1, x.2)); } let _ = s.tx.try_send(Message::Binary(b)); }
        }
    }
}
/// Le jeu vient de créer des formes : rangées comme les autres, et dites à tout le monde. La compression se fait hors du fil qui joue.
fn ajouter(m: &Arc<Maison>, sessions: &mut HashMap<u16, Session>, x: Neuves) {
    let (mut l, mut t) = (vec![], json!({"t": "formes", "formes": {}, "images": {}, "choses": x.choses})); let ici = |b: Vec<u8>, genre| { let e = empreinte(&b); let z = gz_vite(&b); let v = json!({"sha": e, "octets": b.len(), "gz": z.len()}); (e, Fichier { genre, gz: Arc::new(z) }, v) };
    for (k, b) in x.images { let (e, f, v) = ici(b, "image/png"); l.push((e, f)); t["images"][k] = v; } for (k, f) in x.formes { let (e, f, v) = ici(f.glb(0, true), "model/gltf-binary"); l.push((e, f)); t["formes"][k] = v; }
    m.fichiers.lock().unwrap().extend(l); let t = t.to_string(); m.plus.lock().unwrap().push(t.clone()); for s in sessions.values().filter(|s| s.montre) { let _ = s.tx.try_send(Message::Text(t.clone())); }
}
/// Les figures qui ont changé depuis la dernière fois : 2, l'heure, combien, chacune, combien de parties, leurs numéros.
fn montrer(s: &mut Session, t: f64, l: &[Figure]) {
    let mut b = vec![2u8]; b.extend(t.to_le_bytes()); b.extend([0; 2]); let mut n = 0u16;
    for f in l { if s.figures.get(&f.id) == Some(f) { continue; } s.figures.insert(f.id, *f); n += 1; b.extend(f.id.to_le_bytes()); b.extend(f.f.to_le_bytes()); for x in f.p { b.extend(x.to_le_bytes()); } b.extend([f.lacet, f.lum, f.drapeaux, f.demi]); }
    b[9..11].copy_from_slice(&n.to_le_bytes()); let ici: HashSet<u16> = l.iter().map(|f| f.id).collect(); let partis: Vec<u16> = s.figures.keys().filter(|i| !ici.contains(i)).copied().collect();
    if n == 0 && partis.is_empty() { return; } b.extend((partis.len() as u16).to_le_bytes()); for i in partis { s.figures.remove(&i); b.extend(i.to_le_bytes()); } let _ = s.tx.try_send(Message::Binary(b));
}
/// 3, l'heure, combien, chacun (29 octets), combien de partis, leurs numéros.
fn montrer_poses(s: &mut Session, t: f64, l: &[Pose]) {
    let mut b = vec![3u8]; b.extend(t.to_le_bytes()); b.extend([0; 2]); let mut n = 0u16;
    for f in l { if s.poses.get(&f.id) == Some(f) { continue; } s.poses.insert(f.id, *f); n += 1; b.extend(f.id.to_le_bytes()); b.extend(f.f.to_le_bytes()); b.extend([f.pose, f.peau, f.drapeaux]); for x in f.p { b.extend(x.to_le_bytes()); } b.extend(f.angles); b.extend(f.lum); b.extend([f.boite.0, f.boite.1 as u8, f.boite.2]); }
    b[9..11].copy_from_slice(&n.to_le_bytes()); let ici: HashSet<u16> = l.iter().map(|f| f.id).collect(); let partis: Vec<u16> = s.poses.keys().filter(|i| !ici.contains(i)).copied().collect();
    if n == 0 && partis.is_empty() { return; } b.extend((partis.len() as u16).to_le_bytes()); for i in partis { s.poses.remove(&i); b.extend(i.to_le_bytes()); } let _ = s.tx.try_send(Message::Binary(b));
}
fn accueillir(m: &Maison, u: &dyn Univers, i: u16, s: &Session, h: f64) {
    let mut w = m.lieux[s.lieu].bienvenue[&s.genre].clone(); w["heure"] = json!(h); w["moi"] = json!(i); w["jeton"] = json!(s.jeton); if let Some(p) = u.place(i) { w["ici"] = json!({"p": p.p, "lacet": p.lacet}); }
    let _ = s.tx.try_send(Message::Text(w.to_string())); for x in u.etat_de(i, h) { let _ = s.tx.try_send(Message::Text(x.to_string())); }
}
fn diffuser(s: &mut HashMap<u16, Session>, e: Envoi) {
    let mut partis = vec![]; for v in e.tous { let t = v.to_string(); for (i, x) in s.iter() { if x.tx.try_send(Message::Text(t.clone())).is_err() { partis.push(*i); } } }
    for (i, v) in e.un { if let Some(x) = s.get(&i) { let _ = x.tx.try_send(Message::Text(v.to_string())); } }
    for i in partis { s.remove(&i); } // trop lent, ou déjà parti
}
/// À portée de ce passage : ses derniers pas l'ont mené au cadre, à un mètre près.
fn devant(q: &Porte, p: &[f64; 3]) -> bool { let (s, c) = q.yaw.to_radians().sin_cos(); let (x, y, z) = (p[0] - q.p[0], p[1] - q.p[1], p[2] - q.p[2]); (z * c - x * s).abs() < 1.2 && (x * c + z * s).abs() < 2.5 && y.abs() < 3.0 }
/// Il ne marche plus ici ; il regarde encore, ou s'en va.
fn partir(m: &Maison, sessions: &mut HashMap<u16, Session>, univers: &mut dyn Univers, i: u16, h: f64, e: &mut Envoi) { let Some(s) = sessions.get_mut(&i) else { return }; s.passage = None; if s.corps.take().is_none() { return; } s.attend = false; univers.sort(i, h, e);
    // ce que l'univers lui donne en partant, signé pour celui d'où il venait ; et un nombre neuf : l'ancien ne sert plus
    let don = univers.sortie(i, h, e); if let Some((vers, pour)) = s.retour.take() { if don.as_object().is_some_and(|d| !d.is_empty()) { if let Some(b) = m.cle.ecrire(&m.nom, &vers, &pour, "", &don, maintenant()) { let _ = s.tx.try_send(Message::Text(json!({"t": "bagage", "b": b}).to_string())); } } }
    s.jeton = bagage::nombre(); let _ = s.tx.try_send(Message::Text(json!({"t": "jeton", "jeton": s.jeton}).to_string()));
    println!("{i} est sorti"); for x in sessions.values_mut() { x.vu.remove(&i); } e.tous.push(json!({"t": "part", "id": i})); }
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
    let f = chemin.strip_prefix("/f/").and_then(|e| m.fichiers.lock().unwrap().get(e).cloned()); if let Some(f) = f { return repondre(&mut t, 200, f.genre, "Content-Encoding: gzip\r\nCache-Control: public, max-age=31536000, immutable\r\n", &f.gz).await; }
    match (chemin, m.page) { ("/", Some(p)) => repondre(&mut t, 200, "text/html; charset=utf-8", "Content-Security-Policy: default-src 'self'; script-src 'unsafe-inline'; style-src 'unsafe-inline'; connect-src 'self' ws: wss:; img-src blob: data:\r\n", p.as_bytes()).await, _ => repondre(&mut t, 404, "text/plain", "", b"rien ici").await }
}
async fn repondre(t: &mut TcpStream, code: u16, genre: &str, plus: &str, b: &[u8]) -> R { t.write_all(format!("HTTP/1.1 {code} OK\r\nContent-Type: {genre}\r\nContent-Length: {}\r\n{plus}Connection: close\r\n\r\n", b.len()).as_bytes()).await?; t.write_all(b).await?; t.shutdown().await?; Ok(()) }

async fn visite(m: Arc<Maison>, t: TcpStream) -> R {
    let conf = WebSocketConfig { max_message_size: Some(36_000), max_frame_size: Some(36_000), ..Default::default() }; let ws = timeout(Duration::from_secs(5), tokio_tungstenite::accept_async_with_config(t, Some(conf))).await??; let (mut ecrit, mut lit) = ws.split();
    let b: Value = match timeout(Duration::from_secs(10), lit.next()).await? { Some(Ok(Message::Text(x))) => serde_json::from_str(&x)?, _ => return Ok(()) }; if b["t"] != "bonjour" || b["scene"].as_u64() != Some(VERSION as u64) { let _ = ecrit.send(Message::Text(json!({"t": "non", "mot": "Il faut une version plus récente"}).to_string())).await; return Ok(()); }
    if let Some(p) = m.hote.as_ref().and_then(|h| h.passe()) { if Sha256::digest(b["passe"].as_str().unwrap_or("")) != Sha256::digest(&p) { let _ = ecrit.send(Message::Text(json!({"t": "non", "mot": "Cet univers est sur invitation"}).to_string())).await; return Ok(()); } }
    let (tx, mut rx) = mpsc::channel::<Message>(256); let v = Version::pour(&b["cap"]);
    let moi = { let mut g = m.etat.lock().unwrap(); if g.sessions.len() >= VISITEURS { None } else {
        let mut i = g.suivant; while i == 0 || i >= GENS || g.sessions.contains_key(&i) { i = i.wrapping_add(1); } g.suivant = i.wrapping_add(1); let h = m.debut.elapsed().as_secs_f64();
        let visiteur = b["visiteur"].as_str().filter(|x| x.len() == 64 && x.bytes().all(|c| c.is_ascii_hexdigit())).unwrap_or(""); let porte: String = b["porte"].as_str().unwrap_or("").chars().take(40).collect(); g.univers.arrive(i, visiteur, &porte);
        let s = Session { tx: tx.clone(), corps: None, file: VecDeque::new(), ack: 0, lacet: 0.0, budget: 0.0, entree: Instant::now(), vu: HashMap::new(), gestes: 5.0, saute: 0, lieu: g.univers.lieu(i), genre: v, attend: false, figures: HashMap::new(), version: 0, poses: HashMap::new(), version_p: 0, tic: false, passage: None, faille: None, ecran_vu: 0, choses: (b["cap"]["choses"].as_u64() == Some(1)).then(Default::default), version_c: 0, montre: false, jeton: bagage::nombre(), retour: None }; accueillir(&m, &*g.univers, i, &s, h); for (j, s) in &g.sessions { if s.corps.is_some() { let _ = tx.try_send(Message::Text(json!({"t": "voyageur", "id": j}).to_string())); } }
        for x in g.univers.gens() { let _ = tx.try_send(Message::Text(json!({"t": "voyageur", "id": x.0}).to_string())); } g.sessions.insert(i, s); Some(i) } };
    let Some(moi) = moi else { let _ = ecrit.send(Message::Text(json!({"t": "non", "mot": "Il y a déjà trop de monde"}).to_string())).await; return Ok(()) }; drop(tx);
    let sortie = tokio::spawn(async move { while let Some(x) = rx.recv().await { if !matches!(timeout(Duration::from_secs(10), ecrit.send(x)).await, Ok(Ok(()))) { break; } } let _ = ecrit.close().await; });
    // sans un mot depuis 30 s, il n'est plus là
    while let Ok(Some(Ok(x))) = timeout(Duration::from_secs(30), lit.next()).await { let mut g = m.etat.lock().unwrap(); match x { Message::Binary(b) => { if !commandes(&mut g, moi, &b) { break; } } Message::Text(x) => { let Ok(v) = serde_json::from_str::<Value>(&x) else { break }; dit(&m, &mut g, moi, &v); } Message::Close(_) => break, _ => {} } if !g.sessions.contains_key(&moi) { break; } }
    { let mut g = m.etat.lock().unwrap(); let Etat { sessions, univers, .. } = &mut *g; recoudre(sessions, moi); if sessions.remove(&moi).is_some_and(|s| s.corps.is_some()) { let mut e = Envoi::default(); let h = m.debut.elapsed().as_secs_f64(); univers.sort(moi, h, &mut e); univers.sortie(moi, h, &mut e); diffuser(sessions, e); tous(sessions, json!({"t": "part", "id": moi})); } univers.parti(moi); } let _ = timeout(Duration::from_secs(2), sortie).await; Ok(())
}
/// 1, combien, puis pour chacune : numéro (4), avance, côté, boutons, lacet (4). 2 : pareil, avec d'abord l'heure de ce qu'il voyait (8). 3 : comme 2, puis l'heure de son dernier pas (8), et le tangage (4) après chaque lacet.
fn commandes(g: &mut Etat, moi: u16, b: &[u8]) -> bool {
    // 5 : ce qu'il a vu de l'écran, puis sa souris et son clavier (8 octets chacun)
    if b.first() == Some(&5) { if b.len() < 5 || (b.len() - 5) % 8 != 0 || b.len() > 5 + 8 * 256 { return false; } let Etat { sessions, univers, .. } = g; let Some(s) = sessions.get_mut(&moi) else { return false }; s.ecran_vu = u32::from_le_bytes(b[1..5].try_into().unwrap()); if s.corps.is_none() || b.len() == 5 { return true; }
        let l: Vec<Entree> = b[5..].chunks(8).filter_map(|k| { let (x, y, c) = (i16::from_le_bytes([k[2], k[3]]), i16::from_le_bytes([k[4], k[5]]), u32::from_le_bytes(k[4..8].try_into().unwrap())); match k[0] { 0 => Some(Entree::Souris(x, y)), 1 => Some(Entree::Bouton(k[1] & 127, k[1] & 128 != 0)), 2 => Some(Entree::Molette(k[1] as i8)), 3 => Some(Entree::Touche(c, k[1] != 0)), _ => None } }).collect(); univers.entree(moi, &l); return true; }
    let pas = if b.first() == Some(&3) { 15 } else { 11 }; let d = match b.first() { Some(1) => 2, Some(2) => 10, Some(3) => 18, _ => return false }; if b.len() < d || b.len() != d + b[1] as usize * pas { return false; } let vue = if d >= 10 { f64::from_le_bytes(b[2..10].try_into().unwrap()) } else { 0.0 }; let heure = if d == 18 { f64::from_le_bytes(b[10..18].try_into().unwrap()) } else { 0.0 }; if !vue.is_finite() || !heure.is_finite() { return false; } let Some(s) = g.sessions.get_mut(&moi) else { return false };
    if s.attend { return true; } for (i, k) in b[d..].chunks(pas).enumerate() { let c = Commande { seq: u32::from_le_bytes(k[..4].try_into().unwrap()), avance: k[4] as i8, cote: k[5] as i8, boutons: k[6], lacet: f32::from_le_bytes(k[7..11].try_into().unwrap()), tangage: if pas == 15 { f32::from_le_bytes(k[11..].try_into().unwrap()).clamp(-1.58, 1.58) } else { 0.0 }, vue, heure: if d == 18 { heure - (b[1] as usize - 1 - i) as f64 * pas::D } else { 0.0 } }; if !c.tangage.is_finite() || !c.lacet.is_finite() || c.lacet.abs() > 1e4 { return false; } if s.file.len() < 120 && c.seq > s.file.back().map_or(s.ack, |x| x.seq) { s.file.push_back(c); } } true
}
/// Où une faille tient-elle devant lui ? On marche pour de bon jusque-là et un peu plus loin : s'il y arrive, la place est libre et le passage se franchit. Droit devant d'abord, puis de plus en plus à côté.
fn fendre(u: &mut dyn Univers, s: &Scene, qui: u16, c: &Corps, lacet: f64, h: f64) -> Option<([f64; 3], f64)> {
    // là où il la voit d'abord, et où le sol continue derrière elle ; à défaut, une marche ou un creux ; en dernier, dans son dos
    let (vue, dos): (&[f64], &[f64]) = (&[0.0, 25.0, -25.0, 45.0, -45.0], &[80.0, -80.0, 120.0, -120.0, 180.0]);
    for (angles, d, marche) in [(vue, 2.5, 0.35), (vue, 1.6, 0.35), (vue, 2.5, 1.0), (vue, 1.6, 1.0), (dos, 2.5, 0.35), (dos, 1.6, 0.35), (dos, 1.6, 1.0)] { for &a in angles {
        let l = lacet + a.to_radians(); let (x, z) = (-l.sin(), l.cos()); let mut b = Corps { p: c.p, sol: c.sol, ..Default::default() }; let mut la = None;
        for i in 0..150 { let k = Commande { seq: i + 1, avance: 90, lacet: l as f32, heure: h, ..Default::default() }; u.essai(qui, &mut b, &k, s, h); let loin = (b.p[0] - c.p[0]) * x + (b.p[2] - c.p[2]) * z; if la.is_none() && loin >= d { la = Some(b.p); } if loin >= d + 0.8 { break; } if i > 40 && loin < 0.1 { break; } }
        let loin = (b.p[0] - c.p[0]) * x + (b.p[2] - c.p[2]) * z; let Some(p) = la else { continue }; if loin < d + 0.8 || (p[1] - c.p[1]).abs() > 1.3 { continue; }
        // et là, on se pose : au bord d'un trou, on tomberait dessous
        for i in 0..40 { let k = Commande { seq: 200 + i, lacet: l as f32, heure: h, ..Default::default() }; u.essai(qui, &mut b, &k, s, h); } if !b.sol || (b.p[1] - p[1]).abs() > marche { continue; }
        // glisser le long d'un mur mène ailleurs que tout droit
        if ((p[0] - c.p[0]) * z - (p[2] - c.p[2]) * x).abs() > 0.3 { continue; } return Some((p, (l.to_degrees() + 180.0).rem_euclid(360.0)));
    } } None
}
/// Elle se referme : ceux qui la voyaient l'apprennent.
fn recoudre(s: &mut HashMap<u16, Session>, i: u16) { let Some(x) = s.get_mut(&i) else { return }; if x.faille.take().is_none() { return; } let v = json!({"t": "faille", "de": i, "fin": true}).to_string(); for (j, x) in s.iter() { if *j != i { let _ = x.tx.try_send(Message::Text(v.clone())); } } }
fn trois(v: &Value) -> Option<[f64; 3]> { let a = v.as_array()?; let r = [a.first()?.as_f64()?, a.get(1)?.as_f64()?, a.get(2)?.as_f64()?]; r.iter().all(|x| x.is_finite() && x.abs() < 1e5).then_some(r) }
fn dit(m: &Maison, g: &mut Etat, moi: u16, v: &Value) {
    let h = m.debut.elapsed().as_secs_f64(); let Etat { sessions, univers, .. } = g;
    match v["t"].as_str() {
        Some("entre") => { let Some(s) = sessions.get_mut(&moi) else { return }; if s.corps.is_some() { return; } let scene = &m.lieux[s.lieu].scene; let mut c = Corps { p: scene.depart, ..Default::default() };
            // par une porte : là où il l'a traversée, à deux mètres près, sans élan impossible
            if let (Some(q), Some(p)) = (if v["porte"] == "faille" { s.faille.as_ref().map(|f| &f.q) } else { scene.portes.iter().find(|q| v["porte"] == q.id) }, trois(&v["p"])) { let loin = |a: f64, b: f64, x: f64| (a - b).clamp(-x, x) + b; c.p = [loin(p[0], q.p[0], 5.0), loin(p[1], q.p[1] + 4.0, 4.0), loin(p[2], q.p[2], 5.0)]; if let Some(e) = trois(&v["v"]) { c.v = e.map(|x| x.clamp(-10.0, 10.0)); } }
            let mut e = Envoi::default(); let la = v["lacet"].as_f64().unwrap_or(0.0) as f32; univers.entre(moi, &mut c, if la.is_finite() { la } else { 0.0 }, h, &mut e); s.corps = Some(c); s.attend = false; println!("{moi} est entré"); s.ack = 0; s.file.clear(); s.entree = Instant::now(); s.lacet = v["lacet"].as_f64().unwrap_or(0.0) as f32; let _ = s.tx.try_send(Message::Text(json!({"t": "dedans"}).to_string())); for (i, x) in sessions.iter() { if *i != moi { let _ = x.tx.try_send(Message::Text(json!({"t": "voyageur", "id": moi}).to_string())); } } diffuser(sessions, e); }
        Some("montre") => { if let Some(s) = sessions.get_mut(&moi).filter(|s| s.choses.is_some()) { s.choses = Some(Dites::default()); s.version_c = 0; if !s.montre { for x in m.plus.lock().unwrap().iter() { let _ = s.tx.try_send(Message::Text(x.clone())); } } s.montre = true; } }
        Some("pret") => { if let Some(s) = sessions.get_mut(&moi) { if s.attend { s.attend = false; s.file.clear(); s.ack = v["seq"].as_u64().unwrap_or(0) as u32; univers.pret(moi); } } }
        // par la porte de sa traversée : on finit de jouer ses pas, et c'est nous qui disons s'il y est
        Some("sors") => { if let Some(p) = sessions.get_mut(&moi).and_then(|s| s.passage.as_mut()).filter(|p| v["porte"] == p.porte.as_str()) { p.sort.get_or_insert(Instant::now() + Duration::from_millis(1500)); return; } let mut e = Envoi::default(); partir(m, sessions, &mut **univers, moi, h, &mut e); diffuser(sessions, e); }
        Some("passage") => { let t = |k: &str| v[k].as_str().unwrap_or("").to_string(); let (de, numero, porte) = (t("de"), t("numero"), t("porte")); if numero.len() != 36 || de.len() > 64 || porte.len() > 40 { return; } let Some((secret, nous)) = m.connu(&de, &t("cle")) else { return }; if let Some(s) = sessions.get_mut(&moi) { if s.corps.is_some() && s.passage.is_none() { s.passage = Some(Passage { de, nous, secret, numero, porte, ouverte: false, sort: None }); } } }
        // il déchire l'air : on dit seulement si, et où ; ce qu'il y a derrière ne nous regarde pas
        Some("faille") => { let n = v["n"].clone(); if v["fin"] == json!(true) { recoudre(sessions, moi); return; } recoudre(sessions, moi); let Some(s) = sessions.get_mut(&moi) else { return }; if s.gestes < 1.0 { return; } s.gestes -= 1.0; let ou = s.lieu;
            let non = |s: &Session, mot: &str| { let _ = s.tx.try_send(Message::Text(json!({"t": "faille", "n": n, "non": mot}).to_string())); }; let Some(c) = s.corps.clone() else { return };
            if !m.failles || s.attend || s.passage.is_some() || !univers.faille(moi, &c) { non(s, "Rien ne se déchire ici"); return; } let la = v["lacet"].as_f64().filter(|x| x.is_finite()).unwrap_or(s.lacet as f64); let Some((p, yaw)) = fendre(&mut **univers, &m.lieux[ou].scene, moi, &c, la, h) else { non(s, "Pas la place ici"); return };
            let forme: String = v["forme"].as_str().unwrap_or("").chars().filter(|c| c.is_ascii_graphic()).take(1024).collect(); s.faille = Some(Faille { q: Porte { id: "faille", p, yaw }, fin: Instant::now() + Duration::from_secs(60) }); let _ = s.tx.try_send(Message::Text(json!({"t": "faille", "n": v["n"], "p": sorties(p), "yaw": yaw}).to_string()));
            let x = json!({"t": "faille", "de": moi, "p": sorties(p), "yaw": yaw, "forme": forme}).to_string(); for (j, s) in sessions.iter() { if *j != moi && s.lieu == ou && univers.ensemble(moi, *j) { let _ = s.tx.try_send(Message::Text(x.clone())); } } }
        Some("geste") => { let Some(s) = sessions.get_mut(&moi) else { return }; let Some(c) = s.corps.clone() else { return }; if s.gestes < 1.0 { return; } s.gestes -= 1.0; let mut e = Envoi::default(); univers.geste(moi, &c, h, v, &mut e); diffuser(sessions, e); }
        Some("bagage") => { let Some(s) = sessions.get_mut(&moi) else { return }; if s.corps.is_none() || s.jeton.is_empty() { return; } let pour = std::mem::take(&mut s.jeton); // un seul essai par passage
            let Some(b) = v["b"].as_str().and_then(|b| m.cle.lire(b, &pour, maintenant(), |k| m.signataires.lock().unwrap().get(k).cloned())) else { return }; if !b.retour.is_empty() && b.retour.len() <= 64 { s.retour = Some((b.cle.clone(), b.retour.clone())); } let mut e = Envoi::default(); univers.bagage(moi, &b, h, &mut e); diffuser(sessions, e); }
        Some("echo") => { if let Some(s) = sessions.get(&moi) { let _ = s.tx.try_send(Message::Text(json!({"t": "echo", "n": v["n"], "heure": h}).to_string())); } }
        _ => {}
    }
}
pub fn dire(p: [f64; 3]) -> Value { json!(sorties(p)) }
pub fn v3(p: [f64; 3]) -> V3 { p.map(|x| x as f32) }

// --- le courrier du multivers (nexus.Voisins) ----------------------------------------------------------------------------
pub(crate) fn signer(cle: &str, morceaux: [&str; 5], corps: &[u8]) -> String { let mut h = <Hmac<Sha256> as Mac>::new_from_slice(cle.as_bytes()).unwrap(); for x in morceaux { h.update(x.as_bytes()); h.update(b"\n"); } h.update(corps); hex::encode(h.finalize().into_bytes()) }
async fn courrier(m: &Maison, chemin: &str, v: &(dyn Fn(&str) -> String + Sync), corps: &[u8]) -> (u16, String, String) {
    let (de, t, n, cle, s) = (v("x-nexus-de"), v("x-nexus-heure"), v("x-nexus-numero"), v("x-nexus-cle"), v("x-nexus-signe")); let ici = maintenant();
    if (ici - t.parse::<i64>().unwrap_or(0)).abs() > 120_000 || n.len() != 36 { return (403, String::new(), String::new()); }
    let (secret, nous) = match m.voisins.get(&de) { Some(c) => (c.clone(), m.id.clone()), None => { let Some(l) = &m.hote else { return (403, String::new(), String::new()) }; if !hote::cle_bonne(&cle) { return (403, String::new(), String::new()); } let Some(c) = l.secret(&cle).await else { return (403, String::new(), String::new()) }; (c, l.moi.clone()) } };
    // comparer les sceaux de deux signatures ne dit rien du temps passé
    if Sha256::digest(signer(&secret, [chemin, &t, &n, &de, &nous], corps)) != Sha256::digest(&s) { return (403, String::new(), String::new()); }
    let hote = m.hote.as_ref().filter(|_| !m.voisins.contains_key(&de)); if hote.is_some_and(|h| !h.admis(&cle, chemin, corps)) { return (403, String::new(), String::new()); }
    // sa clé, dans un courrier que lui seul a pu signer : on saura reconnaître ses bagages. Après l'invitation : un inconnu n'inscrit rien, et son nom est sa clé, pas celui qu'il se donne.
    if chemin == "/etat" { if let Some(k) = serde_json::from_slice::<Value>(corps).ok().and_then(|o| o["cle"].as_str().map(str::to_string)).filter(|k| k.len() == 64) { let qui = if hote.is_some() { &cle } else { &de }; let mut s = m.signataires.lock().unwrap(); s.retain(|_, n| n != qui); if s.len() < 4096 { s.insert(k, qui.clone()); } } }
    // sa porte est ouverte : la clé sous laquelle lui répondre, et la seule qu'on écoutera sous ce nom
    let retenir = || if hote.is_some() { if let Some(t) = &mut m.etat.lock().unwrap().tic { t.retenir(&de, &cle); } };
    let (code, r) = match chemin { "/etat" => (200, json!({"id": m.id, "nom": m.nom, "prive": hote.is_some_and(|h| h.code.is_some()), "capacites": if m.failles { vec![format!("scene@{VERSION}"), "failles@1".into()] } else { vec![format!("scene@{VERSION}")] }, "joueurs": false, "cle": m.cle.publique(), "entree": m.entree, "dimensions": m.dimensions()}).to_string()), "/connus" => (200, hote.map_or("[]".into(), |h| h.connus(corps))), "/toile" => { retenir(); porte_dite(m, &de, corps) } "/nid" => { let v: Value = serde_json::from_slice(corps).unwrap_or(Value::Null); retenir(); if m.etat.lock().unwrap().tic.as_mut().is_some_and(|t| t.connue(&de, &cle, hote.is_some()) && t.recevoir(&de, &v)) { (200, "ok".into()) } else { (409, "non".into()) } }
        "/fermer" => { if let Some(t) = &mut m.etat.lock().unwrap().tic { t.fermee(&de, &String::from_utf8_lossy(corps)); } (200, "ok".into()) } "/porte" | "/attendu" => (200, "ok".into()), _ => (404, "?".into()) };
    (code, signer(&secret, ["reponse", &code.to_string(), &n, &nous, &de], r.as_bytes()), r)
}

// --- Tic : son nid, d'un côté ; les nids des autres univers, de l'autre (tic.rs) ---------------------------------------------------
/// Une porte est ouverte entre ce voisin et nous. On n'a rien d'autre à dire du réseau du jeu ; ses messages sont lus, pour qu'il ne les redise pas.
fn porte_dite(m: &Maison, de: &str, corps: &[u8]) -> (u16, String) {
    let Ok(o) = serde_json::from_slice::<Value>(corps) else { return (409, "?".into()) }; let h = m.debut.elapsed().as_secs_f64(); let mut g = m.etat.lock().unwrap(); if !g.tic.as_mut().is_some_and(|t| t.porte(de, &o, h)) { return (409, "pas de nid".into()); }
    (200, json!({"net": false, "vu": o["dernier"].as_i64().unwrap_or(0).max(0), "dernier": 0, "textos": []}).to_string())
}
/// Une question de son nid, sur cette machine.
async fn ecouter_nid(m: Arc<Maison>, mut t: TcpStream) -> R {
    let mut b = vec![]; let i = loop { if let Some(i) = b.windows(4).position(|w| w == b"\r\n\r\n") { break i + 4; } if b.len() > 8192 || t.read_buf(&mut b).await? == 0 { return Ok(()); } };
    let tete = String::from_utf8_lossy(&b[..i]).to_string(); let v = |k: &str| tete.lines().filter_map(|l| l.split_once(':')).find(|x| x.0.eq_ignore_ascii_case(k)).map_or("", |x| x.1.trim()).to_string(); let n: usize = v("content-length").parse().unwrap_or(0); if n > 2 << 20 { return Ok(()); }
    while b.len() < i + n { if t.read_buf(&mut b).await? == 0 { return Ok(()); } } let o: Value = serde_json::from_slice(&b[i..i + n])?;
    let r = { let h = m.debut.elapsed().as_secs_f64(); let mut g = m.etat.lock().unwrap(); let Etat { univers, tic, .. } = &mut *g; let ou = univers.tic_lieu(); tic.as_mut().filter(|t| Sha256::digest(v("x-nid-cle")) == Sha256::digest(&t.cle)).map(|t| t.repondre(&o, &m.lieux[ou].scene, h)) };
    let Some((r, courrier)) = r else { return repondre(&mut t, 403, "text/plain", "", b"").await }; for c in courrier { let _ = m.poste.send(c); } repondre(&mut t, 200, "application/json", "", r.to_string().as_bytes()).await
}
/// Porte le courrier de son nid chez les autres. Ce qui n'est sûrement pas parti lui revient ; dans le doute, son nid redemande.
async fn facteur(m: Arc<Maison>, mut colis: mpsc::UnboundedReceiver<(String, Value)>) {
    while let Some((u, v)) = colis.recv().await { let m = m.clone(); tokio::spawn(async move {
        let corps = v.to_string(); let cle = m.etat.lock().unwrap().tic.as_ref().and_then(|t| t.cles.get(&u).cloned());
        let r = if let (Some(url), Some(s)) = (m.joindre.get(&u), m.voisins.get(&u)) { hote::poster_a(url.strip_prefix("http://").unwrap_or(url).trim_end_matches('/'), s, &m.id, &u, "", "/nid", corps.as_bytes()).await } else if let (Some(h), Some(k)) = (&m.hote, cle) { h.poster(&k, "/nid", corps.as_bytes()).await } else { Ok((409, String::new())) };
        let jamais = match r { Ok((c, _)) => c == 409, Err(e) => e.downcast_ref::<std::io::Error>().is_some_and(|e| e.kind() == std::io::ErrorKind::ConnectionRefused) };
        if jamais { let h = m.debut.elapsed().as_secs_f64(); if let Some(t) = &mut m.etat.lock().unwrap().tic { t.pas_parti(&u, &v, h); } }
    }); }
}
/// On ferme : s'il est là et qu'une porte est ouverte, il a cinq secondes pour partir s'il en a envie. Sinon il dort ici, entier.
async fn coucher(m: &Maison) {
    let part = { let mut g = m.etat.lock().unwrap(); let Some(t) = &mut g.tic else { return }; t.arret = true; (t.la || t.route) && t.peut_partir() };
    if part { let fin = Instant::now() + Duration::from_secs(5); while Instant::now() < fin && m.etat.lock().unwrap().tic.as_ref().is_some_and(|t| t.la || t.route) { tokio::time::sleep(Duration::from_millis(50)).await; } }
    let e = m.etat.lock().unwrap().tic.as_mut().and_then(|t| t.fermer()); if let Some(mut e) = e { for _ in 0..80 { if !matches!(e.try_wait(), Ok(None)) { break; } tokio::time::sleep(Duration::from_millis(50)).await; } }
}
