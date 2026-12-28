//! Un univers entier est un nid de Tic. Rien à poser, rien à écrire : ce qui suit vient avec la bibliothèque.
//!
//! Tic est un vrai petit programme, et il n'y en a qu'un. Ici on ne le touche pas et on ne le lit même pas : `nexus-lien nid` le garde (le même que dans Minecraft, lien/src/nid)
//! et décide avec lui. Ce fichier répond à ses questions : quelles portes sont ouvertes, ce que son corps a senti, ce qu'il y a autour.
//! Il lui donne un **corps** dans la physique du lieu ([`Etre`]). L'univers dit ce que ce corps peut faire ; ce qu'il en fait vient de lui.
//! Ses voisins sont les univers d'où une porte est ouverte ici (`/toile`, redit toutes les 5 s) et en qui on a confiance.
use crate::{forme::{Dessin, Forme, Matiere, Os, Animation, Piste}, pas::{Commande, Corps, Reglages, SAUT}, serveur::Scene, suivi::Suivi};
use serde_json::{json, Value};
use std::{collections::{HashMap, HashSet, VecDeque}, io::Write, path::PathBuf, process::{Child, ChildStdin, Command, Stdio}, time::{Duration, Instant}};

/// Le corps que cet univers lui donne. Sans rien dire : une petite créature, aux pas du kit.
#[derive(Clone, Debug)]
pub struct Etre {
    /** Faux : cet univers ne le reçoit pas. */ pub accueille: bool,
    /** Une forme de la scène, avec les gestes « repos », « marche », « saut » si elle a des os. Vide : l'univers le montre à sa façon (`Univers::tic`). */ pub forme: String,
    /** Les directions qu'il a ici, parmi x, y, z. */ pub axes: String,
    /** Taille, vitesse (`marche`), saut, pesanteur, marche la plus haute. */ pub r: Reglages,
}
impl Default for Etre { fn default() -> Self { Self { accueille: true, forme: "tic".into(), axes: "x,y,z".into(), r: Reglages { largeur: 0.5, hauteur: 0.7, oeil: 0.5, marche: 2.2, course: 2.2, saut: 5.0, ..Default::default() } } } }
impl Etre {
    /// `"tic"` dans univers.json : false, ou {forme, axes, largeur, hauteur, marche, saut, gravite}.
    pub fn lire(v: &Value) -> Self {
        let mut e = Self::default(); if v == &json!(false) { e.accueille = false; } let n = |k: &str, d: f64, a: f64, b: f64| v[k].as_f64().filter(|x| x.is_finite()).unwrap_or(d).clamp(a, b);
        e.r = Reglages { largeur: n("largeur", e.r.largeur, 0.1, 4.0), hauteur: n("hauteur", e.r.hauteur, 0.1, 8.0), marche: n("marche", e.r.marche, 0.1, 20.0), saut: n("saut", e.r.saut, 0.0, 30.0), gravite: n("gravite", e.r.gravite, 0.0, 100.0), ..e.r }; e.r.course = e.r.marche;
        if let Some(f) = v["forme"].as_str() { e.forme = f.chars().take(40).collect(); } if let Some(a) = v["axes"].as_str() { e.axes = ["x", "y", "z"].into_iter().filter(|x| a.contains(x)).collect::<Vec<_>>().join(","); } e
    }
}
/// Où on le voit en ce moment. `geste` : 0 posé, 1 marche, 2 en l'air.
#[derive(Clone, Copy, Debug, PartialEq)] pub struct Vu { pub p: [f64; 3], pub lacet: f32, pub geste: u8 }

const AXES: [&str; 3] = ["x", "y", "z"]; const BAIL: f64 = 15.0; const PORTES: usize = 64; const PASSAGE: f64 = 0.9; const SORTIE: f64 = 0.6; const ENTEND: f64 = 24.0;
struct Ouverte { univers: String, porte: String, fin: f64 }
/// Il passe une porte : d'où, vers où, depuis quand.
struct Seuil { p: [f64; 3], yaw: f64, t0: f64, sort: bool, de: Option<[f64; 3]> }
pub(crate) struct Nid {
    moi: String, pub cle: String, pub port: u16, fichier: PathBuf, prog: PathBuf, enfant: Option<(Child, ChildStdin)>, lance: Option<Instant>,
    /// Les voisins réglés par l'hôte : les siens, donc de confiance. Les autres : seulement la maison de Tic, pour qu'il rentre toujours.
    siens: HashSet<String>, pub cles: HashMap<String, String>, maison: String,
    pub la: bool, pub route: bool, dit: f64, c: Corps, lacet: f32, lieu: usize, etre: Etre, veut: [f64; 3], voulu: f64, avant: ([f64; 3], f64), seuil: Option<Seuil>, cache: bool, geste: u8,
    portes: HashMap<String, Ouverte>, courrier: HashMap<String, VecDeque<Value>>, rates: HashMap<String, f64>, pub arret: bool,
    gens: Vec<(u16, [f64; 3], bool)>, suivi: Suivi, vus: usize, bruit: f64, sources: Vec<([f64; 3], u16, f64, f64)>, sons_lieu: usize,
}
fn t<'a>(v: &'a Value, k: &str) -> &'a str { v[k].as_str().unwrap_or("") }
fn loin(a: &[f64; 3], b: &[f64; 3]) -> f64 { ((a[0] - b[0]).powi(2) + (a[1] - b[1]).powi(2) + (a[2] - b[2]).powi(2)).sqrt() }
fn trois(v: &Value) -> Option<[f64; 3]> { Some([v[0].as_f64()?, v[1].as_f64()?, v[2].as_f64()?]) }
fn nom_bon(s: &str) -> bool { !s.is_empty() && s.len() <= 48 && s.bytes().all(|c| c.is_ascii_alphanumeric() || c == b'-' || c == b'_') }

impl Nid {
    /// `d` : son dossier. Il n'y a rien dedans tant que Tic n'est jamais venu.
    pub fn new(moi: &str, prog: PathBuf, d: PathBuf, siens: HashSet<String>, cle: String, port: u16) -> Self {
        let fichier = d.join(format!("{}.json", crate::hote::court(moi))); let cles = std::fs::read(d.join("cles.json")).ok().and_then(|b| serde_json::from_slice(&b).ok()).unwrap_or_default();
        let garde: Value = std::fs::read(&fichier).ok().and_then(|b| serde_json::from_slice(&b).ok()).unwrap_or(Value::Null); let maison = t(&garde, "maison").to_string();
        Self { moi: moi.into(), cle, port, fichier, prog, enfant: None, lance: None, siens, cles, maison, la: false, route: false, dit: 0.0, c: Corps::default(), lacet: 0.0, lieu: usize::MAX, etre: Etre::default(), veut: [0.0; 3], voulu: 0.0, avant: ([0.0; 3], 0.0), seuil: None, cache: false, geste: 0, portes: HashMap::new(), courrier: HashMap::new(), rates: HashMap::new(), arret: false, gens: vec![], suivi: Suivi::default(), vus: 0, bruit: 0.0, sources: vec![], sons_lieu: usize::MAX }
    }
    /// Il dort dans notre dossier, ou il y vit.
    pub fn occupe(&self) -> bool { std::fs::read(&self.fichier).ok().and_then(|b| serde_json::from_slice::<Value>(&b).ok()).is_some_and(|v| v["tic"].is_string()) }
    /// Son nid ne tourne que s'il sert : une porte ouverte, du courrier, ou lui.
    pub fn eveiller(&mut self) {
        if self.arret || self.enfant.as_mut().is_some_and(|e| matches!(e.0.try_wait(), Ok(None))) || self.lance.is_some_and(|l| l.elapsed() < Duration::from_secs(15)) { return; }
        if self.portes.is_empty() && self.courrier.values().all(|f| f.is_empty()) && !self.occupe() { return; }
        self.lance = Some(Instant::now()); let mut c = Command::new(&self.prog); c.arg("nid").stdin(Stdio::piped()).stdout(Stdio::null()); #[cfg(unix)] { use std::os::unix::process::CommandExt; c.process_group(0); }
        match c.spawn() { Ok(mut e) => { let mut i = e.stdin.take().unwrap(); let _ = writeln!(i, "{}", json!({"port": self.port, "cle": self.cle, "fichier": self.fichier.to_string_lossy()})).and_then(|_| i.flush()); self.enfant = Some((e, i)); } Err(e) => eprintln!("le nid de Tic ne démarre pas : {e}") }
    }
    /// On ferme : son nid écrit et s'arrête. Il y dort, entier, jusqu'à la prochaine ouverture.
    pub fn fermer(&mut self) -> Option<Child> { self.enfant.take().map(|(e, i)| { drop(i); e }) }

    // ── les portes ──
    /// Une porte est ouverte entre cet univers et le nôtre ; il le redit tant qu'elle l'est.
    pub fn porte(&mut self, de: &str, o: &Value, h: f64) -> bool {
        let q = t(o, "paire"); if q.len() != 36 || !nom_bon(de) || !self.portes.contains_key(q) && self.portes.len() >= PORTES { return false; } if self.portes.get(q).is_some_and(|p| p.univers != de) { return false; }
        let porte = t(&o["ou"], "dimension").rsplit(':').next().unwrap_or("").chars().take(40).collect(); self.portes.insert(q.into(), Ouverte { univers: de.into(), porte, fin: h + BAIL }); true
    }
    pub fn fermee(&mut self, de: &str, paire: &str) { if self.portes.get(paire).is_some_and(|p| p.univers == de) { self.portes.remove(paire); } }
    fn ouvertes(&self) -> Vec<String> { let mut l: Vec<String> = self.portes.values().map(|p| p.univers.clone()).collect(); l.sort(); l.dedup(); l }
    /// Où il a le droit d'aller d'ici : les univers réglés par l'hôte, et toujours chez lui.
    fn sur(&self, u: &str) -> bool { self.siens.contains(u) || !self.maison.is_empty() && u == self.maison }
    fn seuil(&self, u: &str, s: &Scene, h: f64, sort: bool) -> Option<Seuil> { let o = self.portes.values().filter(|p| p.univers == u).max_by(|a, b| a.fin.total_cmp(&b.fin)); let p = o.and_then(|o| s.portes.iter().find(|p| p.id == o.porte)).or(s.portes.first())?; 
        // l'autre bout l'a encore à l'image le temps qu'il entre : jamais deux corps à la fois
        let de = (sort && loin(&self.c.p, &p.p) < 4.0).then_some(self.c.p); Some(Seuil { p: p.p, yaw: p.yaw.to_radians(), t0: if sort { h } else { h + SORTIE }, sort, de }) }

    // ── le courrier d'un univers à l'autre ──
    /// Faux : ce message n'est jamais entré ici, l'autre peut le tenir pour certain.
    pub fn recevoir(&mut self, de: &str, m: &Value) -> bool {
        let g = t(m, "t"); if !nom_bon(de) || !["fiche", "tic", "as-tu", "recu", "refus", "ici"].contains(&g) { return false; }
        if g == "tic" { if self.arret || !self.portes.values().any(|p| p.univers == de) { return false; } if !self.la && !self.route { self.maison = t(m, "maison").chars().take(48).collect(); } }
        self.deposer(de, m.clone())
    }
    fn deposer(&mut self, de: &str, m: Value) -> bool { if self.courrier.len() >= 64 && !self.courrier.contains_key(de) { return false; } let f = self.courrier.entry(de.into()).or_default(); if f.len() >= 32 { return false; } f.push_back(m); true }
    /// Certain qu'il n'est jamais parti : son nid le réveille, et cette porte-là attend dix secondes.
    pub fn pas_parti(&mut self, u: &str, m: &Value, h: f64) { if t(m, "t") != "tic" { return; } self.deposer(u, json!({"t": "refus", "h": m["h"]})); self.rates.insert(u.into(), h + 10.0); }

    // ── ce que son nid demande, chaque seconde ──
    /// En retour : ce qu'il faut savoir ici, et le courrier à porter.
    pub fn repondre(&mut self, o: &Value, s: &Scene, h: f64) -> (Value, Vec<(String, Value)>) {
        let mut sortie = vec![]; for c in o["courrier"].as_array().into_iter().flatten().take(16) { let (u, m) = (t(c, "vers").to_string(), &c["msg"]); if t(m, "t") == "tic" && !(self.sur(&u) && self.portes.values().any(|p| p.univers == u)) { self.pas_parti(&u, m, h); } else { sortie.push((u, m.clone())); } }
        let (ici, la) = (o["ici"] == json!(true), self.la); self.route = o["route"].is_string(); let dt = h - self.avant.1; self.dit = h;
        if ici && !la { // il arrive : par la porte d'où il vient, ou là où on se pose d'habitude
            self.la = true; self.suivi = Suivi::default(); self.c = Corps { p: s.depart, ..Default::default() }; self.veut = [0.0; 3]; self.avant = (s.depart, h); let u = t(o, "venu"); if !u.is_empty() && self.portes.values().any(|p| p.univers == u) { self.seuil = self.seuil(u, s, h, false); } }
        if !ici && la { self.la = false; self.veut = [0.0; 3]; self.seuil = if self.route { self.seuil(t(o, "route"), s, h, true) } else { None }; }
        let ouv = self.ouvertes(); let bon: Vec<&String> = ouv.iter().filter(|u| self.sur(u) && self.rates.get(*u).is_none_or(|x| *x < h)).collect();
        let courrier: Vec<Value> = self.courrier.iter_mut().flat_map(|(u, f)| f.drain(..).map(|m| json!({"de": u, "msg": m})).collect::<Vec<_>>()).collect();
        let mut r = json!({"moi": self.moi, "lieux": ["univers"], "arret": self.arret, "internet": false, "entree": false, "portes": bon, "passages": bon, "entrees": ouv, "courrier": courrier, "vus": self.vus.min(3), "ecran": ""});
        if ici {
            let (p, v) = (self.c.p, self.etre.r.marche.max(0.1)); let haut = (self.etre.r.saut.powi(2) / (2.0 * self.etre.r.gravite.max(0.1))).max(0.2);
            // ce que son corps a fait depuis la dernière fois, sur chaque direction : (bougé, repoussé), en centièmes de son plus grand pas
            let axes: Vec<usize> = self.etre.axes.split(',').filter_map(|a| AXES.iter().position(|q| *q == a)).collect(); let fait = |i: usize| { let d = if i == 1 { haut } else { v * dt.clamp(0.2, 3.0) }; let b = ((p[i] - self.avant.0[i]) / d * 100.0).clamp(-100.0, 100.0); let q = self.veut[i]; let b = if (b - q).abs() <= 8.0 { q } else { b }; (b.round(), (b - q).round()) };
            let mut sens = vec![json!(["personnes", (2 * self.gens.iter().filter(|g| loin(&g.1, &p) < 10.0).count()).min(100)]), json!(["son", self.bruit.min(100.0).round()])]; if self.c.porte != [0.0; 3] { sens.push(json!(["mouvement", 60])); }
            r["moteur"] = json!(axes.iter().map(|i| { let (b, q) = fait(*i); json!([AXES[*i], b, q]) }).collect::<Vec<_>>()); r["sens"] = json!(sens);
            // une personne, vue de lui, chacune son tour (suivi.rs) : une chose sentie, pas un ordre
            let l: Vec<(u16, f64)> = self.gens.iter().map(|g| (g.0, loin(&g.1, &p))).collect(); let q = self.suivi.choisir(h, &l); if let Some(g) = self.gens.iter().find(|g| Some(g.0) == q) { r["suit"] = json!(axes.iter().map(|i| json!([AXES[*i], ((g.1[*i] - p[*i]) / if *i == 1 { haut } else { v } * 100.0).round().clamp(-4000.0, 4000.0)])).collect::<Vec<_>>()); }
            self.avant = (p, h); self.veut = [0.0; 3]; self.voulu = h;
            for q in o["bouge"].as_array().into_iter().flatten().take(8) { if let (Some(i), Some(x)) = (AXES.iter().position(|a| q[0] == *a), q[1].as_f64()) { if axes.contains(&i) && x.is_finite() { self.veut[i] = x.clamp(-100.0, 100.0); } } }
        }
        self.bruit *= 0.6f64.powf(dt.clamp(0.0, 3.0)); /* deux battements coup sur coup ne l'éteignent pas plus vite */ (r, sortie)
    }

    // ── son corps, soixante fois par seconde ──
    /// Un bruit vient de naître là.
    pub fn entendre(&mut self, v: &Value) { if !self.la || v["t"] != "e" { return; } for s in v["s"].as_array().into_iter().flatten() { let portee = s[3].as_f64().unwrap_or(0.0); if let Some(p) = trois(&s[1]) { if loin(&p, &self.c.p) < portee.min(ENTEND) { self.bruit = (self.bruit + 40.0 * s[2].as_f64().unwrap_or(0.0)).min(100.0); } } } }
    /// `gens` : les visiteurs de ce lieu, où ils sont, et s'ils marchent. `marche` : un pas dans la physique d'ici.
    pub fn tour(&mut self, h: f64, lieu: usize, s: &Scene, gens: Vec<(u16, [f64; 3], bool)>, vus: usize, allures: &HashMap<u16, f64>, marche: &mut dyn FnMut(&mut Corps, &Commande, &Reglages)) {
        self.gens = gens; self.vus = vus; self.portes.retain(|_, p| p.fin > h);
        if lieu != self.lieu { self.lieu = lieu; self.etre = s.tic.clone(); self.c = Corps { p: s.depart, ..Default::default() }; self.avant = (s.depart, h); self.seuil = None; }
        if self.sons_lieu != lieu { self.sons_lieu = lieu; self.sources = s.decor["sources"].as_array().into_iter().flatten().filter_map(|x| Some((trois(&x["p"])?, x["h"].as_u64().unwrap_or(0) as u16, x["volume"].as_f64().unwrap_or(1.0), x["portee"].as_f64().unwrap_or(8.0)))).collect(); }
        if h - self.dit > 8.0 { self.la = false; self.seuil = None; } // son nid s'est tu : on ne le montre plus
        if let Some(q) = &self.seuil { // la porte le porte : il en sort, ou il y entre
            let k = ((h - q.t0) / if q.sort { SORTIE } else { PASSAGE }).clamp(0.0, 1.0); self.cache = h < q.t0; let d = if q.sort { 1.2 - 1.6 * k } else { -0.4 + 1.6 * k }; let (x, z) = (q.yaw.sin(), -q.yaw.cos()); /* du côté qu'on voit par la porte, de l'autre monde */ self.c = Corps { p: if let Some(a) = q.de { std::array::from_fn(|i| a[i] + (q.p[i] + [x * -0.4, 0.02, z * -0.4][i] - a[i]) * k) } else { [q.p[0] + x * d, q.p[1] + 0.02, q.p[2] + z * d] }, sol: true, ..Default::default() }; self.lacet = if q.sort { q.yaw as f32 } else { (q.yaw + std::f64::consts::PI) as f32 }; self.geste = 1; self.avant = (self.c.p, h);
            if k >= 1.0 { self.seuil = None; } return; }
        if !self.la { return; }
        let proches = self.gens.iter().filter(|g| g.2 && loin(&g.1, &self.c.p) < 8.0).count(); let ambiant = self.sources.iter().filter(|q| q.1 == 0 || allures.get(&q.1).is_some_and(|v| *v != 0.0)).map(|q| 60.0 * q.2 * (1.0 - loin(&q.0, &self.c.p) / q.3)).fold(0.0, f64::max); self.bruit = self.bruit.max(ambiant).max(15.0 * proches.min(3) as f64);
        if h - self.voulu > 2.5 { self.veut = [0.0; 3]; }
        let (x, z) = (self.veut[0] / 100.0, self.veut[2] / 100.0); let n = x.hypot(z).min(1.0); if n > 0.02 { self.lacet = (-x).atan2(z) as f32; }
        let mut r = self.etre.r.clone(); let haut = self.veut[1] / 100.0; r.saut *= haut.max(0.0).sqrt(); let k = Commande { avance: (n * 127.0).round() as i8, boutons: if haut > 0.05 && r.saut > 0.0 { SAUT } else { 0 }, lacet: self.lacet, ..Default::default() };
        marche(&mut self.c, &k, &r); if !self.c.p.iter().chain(&self.c.v).all(|x| x.is_finite()) || self.c.p[1] < -30.0 && s.plan.is_none() && s.arbre.is_none() { self.c = Corps { p: s.depart, ..Default::default() }; } // tombé du monde : il repart, entier
        self.geste = if !self.c.sol { 2 } else if self.c.v[0].hypot(self.c.v[2]) > 0.15 { 1 } else { 0 };
    }
    pub fn vu(&self) -> Option<Vu> { (self.la && self.seuil.is_none() || self.seuil.is_some() && !self.cache).then_some(Vu { p: self.c.p, lacet: self.lacet, geste: self.geste }) }
    pub fn forme(&self) -> &str { &self.etre.forme }
    /// Les horloges de ce qui fait du bruit.
    pub fn horloges(&self) -> impl Iterator<Item = u16> + '_ { self.sources.iter().map(|q| q.1).filter(|h| *h != 0) }
    pub fn peut_partir(&self) -> bool { self.route || self.portes.values().any(|p| self.sur(&p.univers)) }

    // ── à qui répondre : la clé d'un univers venu par la liaison ; la première vue avec un nom le garde ──
    pub fn retenir(&mut self, de: &str, cle: &str) { if !nom_bon(de) || self.siens.contains(de) || self.cles.contains_key(de) || self.cles.len() >= 256 { return; } self.cles.insert(de.into(), cle.into()); let f = self.fichier.with_file_name("cles.json"); let _ = f.parent().map(std::fs::create_dir_all); let _ = crate::hote::ecrire(&f, json!(self.cles).to_string().as_bytes()); }
    pub fn connue(&self, de: &str, cle: &str, liaison: bool) -> bool { if liaison { self.cles.get(de).is_some_and(|k| k == cle) } else { self.siens.contains(de) } }
}

/// Ce qui le fait reconnaître partout, quel que soit son corps : son petit cadran carré, orange et crème, aux aiguilles sombres. Il regarde vers +Z.
pub fn cadran(d: &mut Dessin, o: [f32; 3], r: f32) {
    let e = r * 0.16; d.teinte(0xF2A43A).boite([o[0] - r, o[1] - r, o[2]], [o[0] + r, o[1] + r, o[2] + e], 0.0); d.teinte(0xFFF1D6).boite([o[0] - r * 0.76, o[1] - r * 0.76, o[2] + e], [o[0] + r * 0.76, o[1] + r * 0.76, o[2] + e * 1.4], 0.0);
    d.teinte(0x3A2A1E); let w = r * 0.1; d.boite([o[0] - w, o[1] - w, o[2] + e * 1.4], [o[0] + w, o[1] + r * 0.62, o[2] + e * 1.8], 0.0).boite([o[0] - w, o[1] - w, o[2] + e * 1.4], [o[0] + r * 0.45, o[1] + w, o[2] + e * 1.8], 0.0);
}
/// Trois gestes de marche pour un corps à deux pieds (os 1 : le corps, 2 et 3 : les pieds). C'est l'allure d'un pas, pas une décision : quand et où il marche vient de lui.
pub fn gestes(corps: [f32; 3], pieds: [[f32; 3]; 2]) -> (Vec<Os>, Vec<Animation>) {
    let os = vec![Os { nom: "racine", parent: None, p: [0.0; 3] }, Os { nom: "corps", parent: Some(0), p: corps }, Os { nom: "pied_d", parent: Some(0), p: pieds[0] }, Os { nom: "pied_g", parent: Some(0), p: pieds[1] }];
    let onde = |os, a: f32, t: f32, k: usize| Piste { os, place: false, t: (0..=8).map(|i| i as f32 / 8.0 * t).collect(), v: (0..=8).map(|i| { let mut r = [0.0; 3]; r[k] = a * (i as f32 / 8.0 * std::f32::consts::TAU).sin(); r }).collect() }; let fixe = |os, x: f32| Piste { os, place: false, t: vec![0.0, 1.0], v: vec![[x, 0.0, 0.0]; 2] };
    (os, vec![Animation { nom: "repos", pistes: vec![onde(1, 0.03, 2.6, 2)] }, Animation { nom: "marche", pistes: vec![onde(1, 0.09, 0.5, 2), onde(2, 0.8, 0.5, 0), onde(3, -0.8, 0.5, 0)] }, Animation { nom: "saut", pistes: vec![fixe(2, 0.5), fixe(3, -0.4)] }])
}
/// Le corps par défaut : une petite bête ronde sur deux pieds, son cadran sur le ventre.
pub fn creature() -> Forme {
    let mut f = Forme::new(vec![Matiere::new("corps", 0.0, 0.8)], |d, l| { let n = [18, 12, 7][l]; d.os = 1; d.teinte(0x4F9C94).tourne([0.0; 3], 1, &[(0.0, 0.1), (0.17, 0.12), (0.25, 0.3), (0.21, 0.5), (0.1, 0.61), (0.0, 0.63)], n); for s in [-1.0f32, 1.0] { d.teinte(0x3D817A).tuyau(&[[s * 0.1, 0.56, 0.0], [s * 0.15, 0.7, -0.02]], 0.035, n / 2 + 3, 1); d.teinte(0x20262B).boule([s * 0.075, 0.5, 0.185], 0.026, n / 2 + 3); } cadran(d, [0.0, 0.3, 0.235], 0.115);
        for (k, s) in [(2u8, -1.0f32), (3, 1.0)] { d.os = k; d.teinte(0x35716B).boite([s * 0.1 - 0.055, 0.0, -0.07], [s * 0.1 + 0.055, 0.14, 0.11], if l == 0 { 0.02 } else { 0.0 }); } d.os = 0; });
    (f.os, f.animations) = gestes([0.0, 0.12, 0.0], [[-0.1, 0.14, 0.0], [0.1, 0.14, 0.0]]); f
}

#[cfg(test)]
mod essais {
    use super::*;
    use crate::{pas::{self, Boite}, serveur::Porte};
    fn scene() -> Scene { let b = |a, b| Boite { a, b, h: 0, dir: [0.0; 3] }; Scene { boites: vec![b([-20.0, -1.0, -20.0], [20.0, 0.0, 20.0]), b([5.0, 0.0, -20.0], [6.0, 5.0, 20.0]), b([-4.0, 0.0, -20.0], [-3.0, 0.6, 20.0])], depart: [0.0, 0.0, 0.0], portes: vec![Porte { id: "p", p: [0.0, 0.0, -8.0], yaw: 0.0 }], ..Default::default() } }
    fn nid() -> Nid { let d = std::env::temp_dir().join(format!("tic-kit-{}", std::process::id())); Nid::new("ici", "/nulle/part".into(), d, HashSet::from(["ami".to_string()]), "k".into(), 0) }
    const P: &str = "00000000-0000-0000-0000-000000000001"; const Q: &str = "00000000-0000-0000-0000-000000000002";
    fn vivre(n: &mut Nid, s: &Scene, t: &mut f64, dure: f64, veut: Value) -> Value { let fin = *t + dure; let mut r = Value::Null; while *t < fin { r = n.repondre(&json!({"ici": true, "bouge": veut}), s, *t).0; for _ in 0..60 { *t += 1.0 / 60.0; n.tour(*t, 0, s, vec![], 0, &HashMap::new(), &mut |c, k, g| pas::pas(c, k, g, &s.boites, &|_| 0.0)); } } r }
    #[test] fn son_corps_obeit_au_lieu() {
        let (s, mut n, mut t) = (scene(), nid(), 0.0); let r = vivre(&mut n, &s, &mut t, 6.0, json!([["x", 100]])); let p = n.vu().unwrap().p; assert!((p[0] - 4.75).abs() < 0.01, "le mur l'arrête : {p:?}"); assert_eq!(r["moteur"][0], json!(["x", 0.0, -100.0]), "et il le sent");
        let r = vivre(&mut n, &s, &mut t, 2.0, json!([["x", -50]])); assert_eq!(r["moteur"][0], json!(["x", -50.0, 0.0]), "libre, il va à la vitesse voulue"); vivre(&mut n, &s, &mut t, 9.0, json!([["x", -100]])); assert!((n.vu().unwrap().p[0] + 2.75).abs() < 0.01, "une marche trop haute");
        vivre(&mut n, &s, &mut t, 4.0, json!([["x", -100], ["y", 100]])); assert!(n.vu().unwrap().p[0] < -3.0, "en sautant, il la passe"); vivre(&mut n, &s, &mut t, 30.0, json!([["x", -100]])); assert!(n.vu().unwrap().p[1] > -30.0, "tombé du monde, il repart");
    }
    #[test] fn sans_ordre_il_ne_bouge_pas() { let (s, mut n, mut t) = (scene(), nid(), 0.0); vivre(&mut n, &s, &mut t, 5.0, json!([])); assert_eq!(n.vu().unwrap().p, [0.0; 3]); }
    #[test] fn a_plusieurs_chacune_son_tour() {
        let (s, mut n) = (scene(), nid()); let gens = vec![(4, [4.0, 0.0, 10.0], false), (9, [4.0, 0.0, -12.0], false)]; let (mut t, mut pres, mut qui, mut dir) = (0.0, [0; 2], vec![], [0.0; 2]);
        for _ in 0..180 { let r = n.repondre(&json!({"ici": true, "bouge": [["x", dir[0]], ["z", dir[1]]]}), &s, t).0; if let Some(z) = r["suit"][2][1].as_f64() { let q = if (n.c.p[2] + z / 100.0 * 2.2 - 10.0).abs() < 0.1 { 4 } else { 9 }; if qui.last() != Some(&q) { qui.push(q); } dir = [r["suit"][0][1].as_f64().unwrap(), z]; } for (i, g) in gens.iter().enumerate() { if loin(&g.1, &n.c.p) < 2.0 { pres[i] += 1; } } for _ in 0..60 { t += 1.0 / 60.0; n.tour(t, 0, &s, gens.clone(), 2, &HashMap::new(), &mut |c, k, g| pas::pas(c, k, g, &s.boites, &|_| 0.0)); } }
        assert_eq!(qui, [4, 9, 4, 9], "la plus proche, puis l'autre"); assert!(pres.iter().all(|x| *x > 40), "il a tenu compagnie aux deux : {pres:?}");
    }
    #[test] fn les_portes_sont_ses_voisins() {
        let (s, mut n) = (scene(), nid()); let porte = |q: &str| json!({"paire": q, "ou": {"dimension": "scene:p"}}); let tic = |m: &str| json!({"t": "tic", "h": "00000000000000aa", "maison": m}); let sort = |u: &str| json!({"ici": false, "courrier": [{"vers": u, "msg": {"t": "tic", "h": "00000000000000bb"}}]});
        assert!(!n.recevoir("inconnu", &tic("inconnu")), "sans porte, il n'entre pas"); assert!(n.porte("inconnu", &porte(P), 0.0) && n.porte("ami", &porte(Q), 0.0) && !n.porte("voleur", &porte(P), 0.0));
        let r = n.repondre(&json!({}), &s, 0.0).0; assert_eq!((&r["portes"], &r["entrees"]), (&json!(["ami"]), &json!(["ami", "inconnu"])), "tous peuvent l'envoyer, il ne va que chez les siens");
        let (r, c) = n.repondre(&sort("inconnu"), &s, 0.0); assert!(c.is_empty(), "pas de confiance : il n'y va pas"); assert_eq!(r["courrier"][0]["msg"]["t"], "refus", "et il se réveille tout de suite"); assert_eq!(n.repondre(&sort("ami"), &s, 0.0).1.len(), 1);
        assert!(n.recevoir("inconnu", &tic("inconnu"))); assert_eq!(n.repondre(&json!({}), &s, 11.0).0["portes"], json!(["ami", "inconnu"]), "il rentre toujours chez lui");
        n.fermee("voleur", Q); assert_eq!(n.ouvertes().len(), 2); n.fermee("ami", Q); assert_eq!(n.ouvertes(), ["inconnu"]); n.tour(20.0, 0, &s, vec![], 0, &HashMap::new(), &mut |_, _, _| {}); assert!(n.ouvertes().is_empty(), "plus de nouvelles : fermée"); n.arret = true; assert!(n.porte("ami", &porte(Q), 20.0) && !n.recevoir("ami", &tic("ami")), "on ferme : il n'entre plus");
    }
    #[test] fn il_passe_par_la_porte() {
        let (s, mut n) = (scene(), nid()); n.porte("ami", &json!({"paire": P, "ou": {"dimension": "scene:p"}}), 1.0); let mut rien = |_: &mut Corps, _: &Commande, _: &Reglages| {}; n.tour(1.0, 0, &s, vec![], 0, &HashMap::new(), &mut rien); n.repondre(&json!({"ici": true, "venu": "ami"}), &s, 1.0); n.tour(1.01, 0, &s, vec![], 0, &HashMap::new(), &mut rien); assert!(n.vu().is_none(), "il est encore à l'autre bout"); n.tour(1.0 + SORTIE + 0.01, 0, &s, vec![], 0, &HashMap::new(), &mut rien); assert!(n.vu().unwrap().p[2] > -8.0); n.tour(2.8, 0, &s, vec![], 0, &HashMap::new(), &mut rien); assert!((n.vu().unwrap().p[2] + 9.2).abs() < 1e-6);
        n.repondre(&json!({"ici": false, "route": "ami"}), &s, 3.0); n.tour(3.01, 0, &s, vec![], 0, &HashMap::new(), &mut rien); assert!(n.vu().unwrap().p[2] < -9.0); n.tour(4.0, 0, &s, vec![], 0, &HashMap::new(), &mut rien); assert!(n.vu().is_none(), "parti");
    }
}
