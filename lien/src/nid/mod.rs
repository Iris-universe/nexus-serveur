//! nexus-lien nid : le nid de Tic d'un univers qui n'en a pas à lui. Lancé par le mod, il parle au jeu sur 127.0.0.1 et s'arrête quand le jeu ferme son entrée.
//!   première ligne reçue : {"port": …, "cle": "…", "fichier": "nexus/tic/hote.json"}
//! Tic y est un invité : il arrive par une porte, vit dans les appareils du jeu, et repart s'il en a envie. Rien ici ne le crée ni ne le copie.
//! Un passage (numéro h) finit toujours d'un seul côté : celui qui l'envoie l'endort et demande « as-tu h ? » jusqu'à un oui (il l'efface) ou un non (il se réveille).
//! Répondre non, c'est refuser h pour toujours. Tout tient dans UN fichier, remplacé d'un coup, écrit avant de répondre.
//! tic.rs, neurones.rs, ticz.rs, plan.rs : les mêmes que dans tic-bureau (MIT).
#[allow(dead_code)] pub mod neurones;
#[allow(dead_code)] pub mod plan;
#[allow(dead_code)] pub mod tic;
#[allow(dead_code)] pub mod ticz;
use serde_json::{json, Value};
use std::{collections::HashMap, io::{Read, Write}, net::TcpStream, path::{Path, PathBuf}, sync::mpsc::{channel, Receiver, RecvTimeoutError}, time::{Duration, Instant, SystemTime, UNIX_EPOCH}};
use tic::{Etat, V};

pub const PREND: usize = 98304;
const FRAIS: f64 = 30.0; const SECOURS: f64 = 600.0; const RETENUS: usize = 512;

/// Lui, quand il est ici.
struct Lui { etat: Etat, prog: String, sections: Vec<String>, arbre: Vec<V>, t: Instant, arrivee: bool }
impl Lui {
    fn lire(txt: &str) -> Option<Lui> { let f = tic::lire(txt).ok()?; let arbre = tic::analyser(&f.prog).ok()?; Some(Lui { etat: f.etat, prog: f.prog, sections: f.sections, arbre, t: Instant::now(), arrivee: true }) }
    fn texte(&self) -> String { tic::ecrire(&self.etat, &self.prog, &self.sections) }
}
/// Un voisin : ce que sa dernière fiche disait.
struct Voisin { prend: usize, force: f64, t: Instant }

pub struct Hote {
    f: PathBuf, lui: Option<Lui>,
    /// Son voyage : le numéro donné par sa maison, l'univers de sa maison, le nom qu'il donne à son nid de là-bas.
    voyage: (String, String, String),
    /// En route vers cet univers, sous ce numéro : il dort ici jusqu'à la réponse.
    route: Option<(String, String)>,
    recus: Vec<String>, refuses: Vec<String>, voisins: HashMap<String, Voisin>, pub rep: Value, vu: Instant, lieu: Option<String>, plan: Option<plan::Plan>, venu: String, /** Son ordre, pas encore parti ; puis celui que son corps suit. */ bouge: Option<Value>, suivi: Option<Value>, montre: Value, sec: Option<i64>, coupe: Option<Instant>, sauve: Instant, sortie: Vec<Value>, demande: Instant, nouvelles: Instant,
}
fn t<'a>(v: &'a Value, k: &str) -> &'a str { v.get(k).and_then(Value::as_str).unwrap_or("") }
fn noms(v: &Value, k: &str) -> Vec<String> { v.get(k).and_then(Value::as_array).map(|a| a.iter().filter_map(|x| x.as_str().map(String::from)).collect()).unwrap_or_default() }
fn numero(s: &str) -> bool { s.len() == 16 && s.bytes().all(|c| c.is_ascii_hexdigit()) }
fn nom_bon(s: &str) -> bool { !s.is_empty() && s.len() <= 48 && s.bytes().all(|c| c.is_ascii_alphanumeric() || c == b'-' || c == b'_') }
pub fn hasard() -> String { let mut b = [0u8; 8]; getrandom::fill(&mut b).expect("pas de hasard"); hex::encode(b) }
fn retenir(l: &mut Vec<String>, h: &str) { if !l.iter().any(|x| x == h) { l.push(h.into()); if l.len() > RETENUS { l.remove(0); } } }

impl Hote {
    /// Err : le fichier est là mais ne se lit pas. On n'écrit alors rien dessus : il y est peut-être.
    pub fn ouvrir(f: &Path) -> Result<Hote, String> {
        tic::limites(PREND); let il = Instant::now();
        let mut h = Hote { f: f.into(), lui: None, voyage: Default::default(), route: None, recus: vec![], refuses: vec![], voisins: HashMap::new(), rep: Value::Null, vu: il, lieu: None, plan: None, venu: String::new(), bouge: None, suivi: None, montre: Value::Null, sec: None, coupe: None, sauve: il, sortie: vec![], demande: il, nouvelles: il };
        let b = match std::fs::read_to_string(f) { Ok(b) => b, Err(e) if e.kind() == std::io::ErrorKind::NotFound => return Ok(h), Err(e) => return Err(e.to_string()) };
        let o: Value = serde_json::from_str(&b).map_err(|e| e.to_string())?; h.recus = noms(&o, "recus"); h.refuses = noms(&o, "refuses");
        if let Some(x) = o.get("tic").and_then(Value::as_str) { let mut l = Lui::lire(x).ok_or("son fichier ne se lit pas")?; l.arrivee = false; h.lui = Some(l); h.voyage = (t(&o, "n").into(), t(&o, "maison").into(), t(&o, "nid").into()); if let Some(r) = o.get("route").filter(|r| r.is_object()) { h.route = Some((t(r, "vers").into(), t(r, "h").into())); } }
        Ok(h)
    }
    /// Sur le disque pour de vrai, d'un seul coup.
    pub fn sauver(&mut self) -> std::io::Result<()> {
        let o = json!({"tic": self.lui.as_ref().map(Lui::texte), "n": self.voyage.0, "maison": self.voyage.1, "nid": self.voyage.2, "route": self.route.as_ref().map(|r| json!({"vers": r.0, "h": r.1})), "recus": self.recus, "refuses": self.refuses});
        if let Some(d) = self.f.parent() { std::fs::create_dir_all(d)?; } let p = self.f.with_extension("tmp"); { let mut w = std::fs::File::create(&p)?; w.write_all(o.to_string().as_bytes())?; w.sync_all()?; } std::fs::rename(&p, &self.f)?;
        #[cfg(unix)] if let Some(d) = self.f.parent() { std::fs::File::open(d)?.sync_all()?; } self.sauve = Instant::now(); Ok(())
    }
    pub fn ici(&self) -> bool { self.lui.is_some() && self.route.is_none() }
    pub fn occupe(&self) -> bool { self.lui.is_some() }
    fn vivant(&self) -> bool { self.rep.is_object() && self.vu.elapsed().as_secs_f64() < 20.0 }
    fn envoyer(&mut self, vers: &str, msg: Value) { if self.sortie.len() < 64 { self.sortie.push(json!({"vers": vers, "msg": msg})); } }
    /// Le nom qu'il donne à un univers : sa maison garde le nom qu'elle a pour lui.
    fn nom(&self, u: &str) -> String { if u == self.voyage.1 && !self.voyage.2.is_empty() { self.voyage.2.clone() } else { format!("univers-{u}") } }

    // ── les messages ──
    pub fn recevoir(&mut self, de: &str, m: &Value) {
        let h = t(m, "h").to_string();
        match t(m, "t") {
            "fiche" => { let n = |k: &str| m.get(k).and_then(Value::as_f64).unwrap_or(0.0); if self.voisins.len() < 256 || self.voisins.contains_key(de) { self.voisins.insert(de.into(), Voisin { prend: n("prend").clamp(0.0, 1e7) as usize, force: n("force").clamp(0.0, 4.0), t: Instant::now() }); } }
            "tic" if numero(&h) => { let oui = self.recus.contains(&h) || !self.refuses.contains(&h) && self.accueillir(de, m, &h); self.repondre(de, &h, oui); }
            "as-tu" if numero(&h) => { let oui = self.recus.contains(&h); self.repondre(de, &h, oui); }
            "recu" if self.route.as_ref().is_some_and(|r| r.0 == de && r.1 == h) => { eprintln!("il est arrivé chez {de}"); let (l, r, v) = (self.lui.take(), self.route.take(), std::mem::take(&mut self.voyage)); if self.sauver().is_err() { self.lui = l; self.route = r; self.voyage = v; } else { self.montre = Value::Null; self.lieu = None; } }
            "refus" if self.route.as_ref().is_some_and(|r| r.0 == de && r.1 == h) => { eprintln!("{de} n'en veut pas : il reste"); let r = self.route.take(); if self.sauver().is_err() { self.route = r; } else if let Some(l) = &mut self.lui { l.t = Instant::now(); } }
            _ => {}
        }
    }
    /// Un non est écrit avant d'être dit : ce numéro-là n'entrera plus jamais.
    fn repondre(&mut self, de: &str, h: &str, oui: bool) {
        if !oui && !self.refuses.iter().any(|x| x == h) { retenir(&mut self.refuses, h); if self.sauver().is_err() { self.refuses.retain(|x| x != h); return; } }
        self.envoyer(de, json!({"t": if oui { "recu" } else { "refus" }, "h": h}));
    }
    fn accueillir(&mut self, de: &str, m: &Value, h: &str) -> bool {
        let (n, maison, nid) = (t(m, "n"), t(m, "maison"), t(m, "nid")); if self.lui.is_some() || !numero(n) || !nom_bon(maison) || !nid.is_empty() && !nom_bon(nid) { return false; }
        let Some(l) = ticz::ouvrir_json(t(m, "fichier"), PREND).ok().and_then(|x| Lui::lire(&x)) else { return false };
        self.lui = Some(l); self.voyage = (n.into(), maison.into(), nid.into()); self.route = None; retenir(&mut self.recus, h);
        if self.sauver().is_err() { self.lui = None; self.recus.retain(|x| x != h); return false; }
        eprintln!("Tic arrive de chez {de}"); self.venu = de.into(); self.lieu = None; self.plan = None; self.sec = None; self.coupe = None; self.nouvelles = Instant::now() - Duration::from_secs(3600); true
    }

    // ── une seconde de sa vie ──
    fn ouverts(&self, taille: usize) -> Vec<(String, String)> {
        if !self.vivant() { return vec![]; } let perdu = noms(&self.rep, "lieux").is_empty() || self.coupe.is_some_and(|c| c.elapsed().as_secs_f64() > SECOURS);
        let mut l: Vec<_> = noms(&self.rep, if perdu { "passages" } else { "portes" }).into_iter().filter(|u| self.voisins.get(u).is_some_and(|v| v.t.elapsed().as_secs_f64() < FRAIS && v.prend >= taille)).map(|u| (self.nom(&u), u)).collect(); l.sort(); l
    }
    pub fn tourner(&mut self, arret: bool) {
        self.suivi = None; if !self.ici() { return; } let maintenant = Instant::now(); let mut l = self.lui.take().unwrap();
        let p = l.etat.n("propre") + maintenant.duration_since(l.t).as_secs_f64().min(60.0); l.etat.mettre("propre", V::N(p)); l.t = maintenant; let (h, m) = tic::heure(&l.etat); let ouv = self.ouverts(ticz::z(&l.texte()).len());
        let horloge = SystemTime::now().duration_since(UNIX_EPOCH).map_or(0.0, |d| d.as_secs_f64()); let d = tic::py_mod(l.etat.n("ne") + l.etat.n("propre") + l.etat.n("fuseau") - horloge, 60.0); if self.sec.is_none_or(|s| tic::py_mod(d - s as f64, 60.0).min(tic::py_mod(s as f64 - d, 60.0)) > 1.0) { self.sec = Some((d.round_ties_even() as i64).rem_euclid(60)); }
        let lieux = if self.vivant() { noms(&self.rep, "lieux") } else { vec![] }; if !self.lieu.as_ref().is_some_and(|x| lieux.contains(x)) { self.lieu = lieux.first().cloned(); }
        let ecran = t(&self.rep, "ecran").to_string(); if ecran.is_empty() { self.plan = None; } else if self.plan.as_ref().is_none_or(|p| p.axes.join(",") != ecran) { self.plan = plan::Plan::new(&ecran); }
        let ici = format!("univers-{}", t(&self.rep, "moi")); let paire = |a: &str, x: f64| tic::liste(vec![tic::txt(a), V::N(x)]); let mut ent: HashMap<String, V> = HashMap::new(); let mut e = |k: &str, v: V| { ent.insert(k.into(), v); };
        let force = self.force(); let mut od = vec![]; if force > 0.0 { od.push(paire(&ici, force)); } for (n, u) in &ouv { let f = self.voisins[u].force / 2.0; if f > 0.0 { od.push(paire(n, f)); } }
        let mut axes = match self.plan.as_ref().map(plan::Plan::entree) { Some(V::L(a)) => a.to_vec(), _ => vec![] };
        for q in self.rep.get("moteur").and_then(Value::as_array).into_iter().flatten().take(4) { if let (Some(a), Some(b), Some(r)) = (q.get(0).and_then(Value::as_str), q.get(1).and_then(Value::as_f64), q.get(2).and_then(Value::as_f64)) { axes.push(tic::liste(vec![tic::txt(a), V::N(b), V::N(r), tic::liste(if a == "avance" { vec![paire("borne", 100.0)] } else { vec![] })])); } }
        let bouger = !axes.is_empty(); let sens = self.rep.get("sens").filter(|s| s.as_array().is_some_and(|a| !a.is_empty()));
        e("ici", tic::txt(&ici)); e("heure", V::N(h as f64)); e("minute", V::N(m as f64)); e("tirage", V::N((u64::from_str_radix(&hasard(), 16).unwrap_or(0) % 1000) as f64)); e("arrivee", V::B(l.arrivee)); e("arret", V::B(arret)); e("ouverts", tic::liste(ouv.iter().map(|o| tic::txt(&o.0)).collect())); e("odeurs", tic::liste(od)); e("lieux", tic::liste(lieux.iter().map(|x| tic::txt(x)).collect())); e("lieu", self.lieu.as_deref().map_or(V::Rien, tic::txt)); e("autres", tic::liste(vec![])); e("pres", tic::liste(vec![]));
        if bouger { e("axes", tic::liste(axes)); } if let Some(s) = sens { e("sens", tic::depuis_json(s)); } if let Some(s) = self.suit() { e("suit", s); }
        l.arrivee = false; let (mut humeur, mut allure, mut part) = ("attend".to_string(), Value::Null, None);
        match tic::tour(&mut l.etat, &l.arbre, &ent, &["base".into(), "ecran".into()]) {
            Err(x) => eprintln!("tour raté : {}", x.0),
            Ok(actions) => for a in actions { match (a.first().and_then(V::chaine).unwrap_or(""), a.get(1)) {
                ("aller", Some(v)) => if part.is_none() { part = v.chaine().and_then(|v| ouv.iter().find(|o| o.0 == v)).map(|o| o.1.clone()); },
                ("lieu", Some(v)) => if let Some(v) = v.chaine().filter(|v| lieux.iter().any(|x| x == v)) { self.lieu = Some(v.into()); },
                ("montrer", Some(v)) => if let Ok(x) = tic::texte(v) { humeur = x; },
                ("bouge", Some(v @ V::L(_))) if bouger => { if let Some(p) = &mut self.plan { p.pas(v); } self.bouge = Some(tic::vers_json(v)); }
                ("allure", Some(v @ V::L(q))) if tic::longueur_json_py(v) < 4096 => allure = Value::Array(q.iter().take(40).map(tic::vers_json).collect()),
                _ => {}
            } },
        }
        self.lui = Some(l); if let Some(u) = part { self.partir(&u); return; }
        self.montre = json!({"ici": true, "humeur": humeur, "heure": format!("{h:02}:{m:02}"), "sec": self.sec, "lieu": self.lieu, "allure": allure, "pos": self.plan.as_ref().map(plan::Plan::pos)});
        if self.sauve.elapsed().as_secs() >= 10 { let _ = self.sauver(); }
    }
    /// Il s'endort ici, écrit sur le disque, puis seulement son double part.
    fn partir(&mut self, u: &str) {
        let h = hasard(); self.route = Some((u.into(), h.clone())); if self.sauver().is_err() { self.route = None; return; }
        let l = self.lui.as_ref().unwrap(); let mut e = l.etat.clone(); e.mettre("g", V::N(l.etat.n("g") + 1.0)); let f = ticz::json_z(&tic::ecrire(&e, &l.prog, &l.sections)); eprintln!("il part chez {u}");
        let (n, maison, nid) = self.voyage.clone(); self.envoyer(u, json!({"t": "tic", "h": h, "n": n, "maison": maison, "nid": nid, "fichier": f})); self.demande = Instant::now(); self.montre = Value::Null;
    }
    /// Le joueur le plus proche, vu de lui, sur ses axes d'ici : ((axe d) …), en centièmes de pas (PROTOCOLE de Tic). Le jeu ne le dit pas : rien.
    fn suit(&self) -> Option<V> {
        // un corps que le jeu mène (`moteur`) : le jeu a déjà compté en pas
        if let Some(q) = self.rep.get("suit").and_then(Value::as_array).filter(|_| self.vivant()) { let l: Vec<V> = q.iter().take(4).filter_map(|x| Some(tic::liste(vec![tic::txt(x.get(0)?.as_str().filter(|a| a.len() <= 8)?), V::N(x.get(1)?.as_f64()?.clamp(-4000.0, 4000.0).round())]))).collect(); return if l.is_empty() { None } else { Some(tic::liste(l)) }; }
        let (p, c) = (self.plan.as_ref()?, self.rep.get("cible")?); if !self.vivant() { return None; }
        let l: Vec<V> = p.axes.iter().zip(&p.place).filter_map(|(a, x)| Some(tic::liste(vec![tic::txt(a), V::N((c.get(a)?.as_i64()?.clamp(0, 1000) * plan::PLAN / 1000 - x) as f64)]))).collect(); if l.is_empty() { None } else { Some(tic::liste(l)) }
    }
    /// Le jeu l'a remis au bord d'une surface : il le sent comme un mur.
    fn replacer(&mut self) {
        let (Some(p), Some(c)) = (&mut self.plan, self.rep.get("place")) else { return };
        for (i, a) in p.axes.iter().enumerate() { if let (Some(v), Some(dit)) = (c.get(a).and_then(Value::as_i64), self.montre["pos"][a].as_i64()) { let n = (p.place[i] + (v.clamp(0, 1000) - dit) * plan::PLAN / 1000).clamp(0, plan::PLAN); let d = n - p.place[i]; p.place[i] = n; p.senti[i].0 += d; p.senti[i].1 += d; } }
    }
    fn force(&self) -> f64 { self.rep.get("vus").and_then(Value::as_f64).unwrap_or(0.0).clamp(0.0, 3.0) * 0.5 }

    // ── parler au jeu ──
    pub fn battement(&mut self) -> Value {
        if let Some((u, h)) = self.route.clone() { if self.demande.elapsed().as_secs() >= 4 { self.demande = Instant::now(); self.envoyer(&u, json!({"t": "as-tu", "h": h})); } }
        if self.ici() && !self.voyage.1.is_empty() && self.nouvelles.elapsed().as_secs() >= 60 { self.nouvelles = Instant::now(); let (n, maison, _) = self.voyage.clone(); self.envoyer(&maison, json!({"t": "ici", "n": n})); }
        let k = self.sortie.len().min(8); let courrier: Vec<Value> = self.sortie.drain(..k).collect(); let ici = self.ici();
        let mut m = json!({"ici": ici, "lieu": if ici { self.lieu.clone().unwrap_or_default() } else { String::new() }, "venu": self.venu, "courrier": courrier, "montre": if ici { self.montre.clone() } else { Value::Null }}); if let Some((u, _)) = &self.route { m["route"] = json!(u); } if let Some(b) = self.bouge.take() { self.suivi = Some(b); } if let (true, Some(b)) = (ici, &self.suivi) { m["bouge"] = b.clone(); } m
    }
    pub fn reponse(&mut self, r: Value) {
        self.rep = r; self.vu = Instant::now(); self.replacer(); let vide = |k: &str| noms(&self.rep, k).is_empty(); self.coupe = if self.ici() && !vide("lieux") && vide("portes") { self.coupe.or(Some(Instant::now())) } else { None };
        for c in self.rep.get("courrier").and_then(Value::as_array).cloned().unwrap_or_default().iter().take(64) { let de = t(c, "de").to_string(); if let (true, Some(m)) = (nom_bon(&de), c.get("msg").filter(|m| m.is_object())) { self.recevoir(&de, m); } }
    }
    fn parler(&mut self, jeu: &mut dyn FnMut(&Value) -> Option<Value>) {
        let m = self.battement(); match jeu(&m) { Some(r) => self.reponse(r), None => { // un oui perdu serait redemandé ; on le redit quand même
            for c in m["courrier"].as_array().into_iter().flatten() { if matches!(t(&c["msg"], "t"), "recu" | "refus") { self.sortie.insert(0, c.clone()); } } } }
    }
    /// Il décide, et son ordre part tout de suite. Au prochain battement, le jeu dit donc ce que CET ordre a fait ; parti une seconde plus tard,
    /// il se verrait toujours répondre pour l'ordre d'avant, et n'apprendrait pas ce que font ses gestes.
    fn vivre_une_seconde(&mut self, arret: bool, jeu: &mut dyn FnMut(&Value) -> Option<Value>) { self.tourner(arret); if self.bouge.is_some() && self.rep.get("moteur").is_some_and(|m| m.is_array()) { self.parler(jeu); } }
    /// Ses nouvelles à ceux dont la porte est ouverte : il y a une place ici, ou non.
    pub fn diffuser(&mut self) { let (prend, force) = (if self.occupe() { 0 } else { PREND }, self.force()); for u in noms(&self.rep, "entrees").into_iter().take(16) { self.envoyer(&u, json!({"t": "fiche", "prend": prend, "caps": ["z", "jeu"], "force": force})); } }
}

fn demander(port: u16, cle: &str, m: &Value) -> Option<Value> {
    let mut s = TcpStream::connect_timeout(&([127, 0, 0, 1], port).into(), Duration::from_secs(3)).ok()?; s.set_read_timeout(Some(Duration::from_secs(10))).ok()?; s.set_write_timeout(Some(Duration::from_secs(5))).ok()?; let b = m.to_string();
    s.write_all(format!("POST /nid HTTP/1.1\r\nHost: 127.0.0.1\r\nX-Nid-Cle: {cle}\r\nContent-Type: application/json\r\nContent-Length: {}\r\nConnection: close\r\n\r\n{b}", b.len()).as_bytes()).ok()?;
    let mut r = Vec::new(); s.take(8 << 20).read_to_end(&mut r).ok()?; let i = r.windows(4).position(|w| w == b"\r\n\r\n")?; if !r.starts_with(b"HTTP/1.1 200") { return None; } serde_json::from_slice(&r[i + 4..]).ok()
}

/// Attend au plus ce temps ; faux : le jeu a fermé notre entrée.
fn attendre(fin: &Receiver<()>, ms: u64) -> bool { !matches!(fin.recv_timeout(Duration::from_millis(ms)), Err(RecvTimeoutError::Disconnected)) }
pub fn vivre() -> i32 {
    let mut l = String::new(); if std::io::stdin().read_line(&mut l).is_err() { return 2; } let Ok(o) = serde_json::from_str::<Value>(&l) else { return 2 }; let port = o.get("port").and_then(Value::as_u64).unwrap_or(0) as u16; let cle = t(&o, "cle").to_string();
    let mut h = match Hote::ouvrir(Path::new(t(&o, "fichier"))) { Ok(h) => h, Err(e) => { eprintln!("{} : {e}. Rien n'y est touché", t(&o, "fichier")); return 1; } };
    let (ouvert, fin) = channel::<()>(); std::thread::spawn(move || { let mut b = [0u8; 256]; let mut i = std::io::stdin(); while matches!(i.read(&mut b), Ok(n) if n > 0) {} drop(ouvert); });
    let mut n = 0u64; eprintln!("nid prêt{}", if h.occupe() { ", Tic y dormait" } else { "" });
    loop {
        h.parler(&mut |m| demander(port, &cle, m)); let arret = h.rep.get("arret").and_then(Value::as_bool).unwrap_or(false); h.vivre_une_seconde(arret, &mut |m| demander(port, &cle, m)); if n % 5 == 0 { h.diffuser(); } n += 1;
        if !attendre(&fin, if arret || !h.sortie.is_empty() { 250 } else { 1000 }) { break; }
    }
    if h.occupe() { let _ = h.sauver(); } 0
}

#[cfg(test)]
mod essais {
    use super::*;
    const TIC: &str = "TIC 3\ng 1\nne 1796209200\npropre 0\nfuseau 3600\n%%\n(si ouverts (fait \"aller\" (premier ouverts)))\n(fait \"montrer\" \"attend\")\n";
    fn dossier() -> PathBuf { let d = std::env::temp_dir().join(format!("nid-essai-{}", hasard())); std::fs::create_dir_all(&d).unwrap(); d }
    fn tic_msg(h: &str) -> Value { json!({"t": "tic", "h": h, "n": "00000000000000aa", "maison": "m", "nid": "nexus", "fichier": ticz::json_z(TIC)}) }
    /// Des milliers de passages entre trois univers, avec messages perdus, doublés, en retard et arrêts nets : jamais deux éveillés, jamais zéro, et à la fin un seul.
    #[test] fn un_seul_quoi_qu_il_arrive() {
        let mut graine = 7u64; let mut de = |n: u64| { graine = graine.wrapping_mul(6364136223846793005).wrapping_add(1442695040888963407); (graine >> 33) % n }; let d = dossier(); let noms = ["a", "b", "c"]; let f: Vec<PathBuf> = noms.iter().map(|n| d.join(n).join("hote.json")).collect();
        let mut h: Vec<Hote> = f.iter().map(|f| Hote::ouvrir(f).unwrap()).collect(); h[0].recevoir("m", &tic_msg("00000000000000bb")); assert!(h[0].ici()); let mut fil: Vec<(usize, String, Value)> = vec![]; let mut voyages = 0;
        for tour in 0..6000 { let calme = tour > 5800;
            for i in 0..3 {
                if !calme && de(60) == 0 { h[i] = Hote::ouvrir(&f[i]).unwrap(); } // tué net
                let autres: Vec<&str> = noms.iter().enumerate().filter(|x| x.0 != i).map(|x| x.1).copied().collect(); h[i].rep = json!({"moi": noms[i], "lieux": ["x"], "portes": autres, "passages": autres, "entrees": autres}); h[i].vu = Instant::now(); h[i].diffuser(); let avant = h[i].route.is_some(); h[i].tourner(false); if !avant && h[i].route.is_some() { voyages += 1; } h[i].demande = Instant::now().checked_sub(Duration::from_secs(9)).unwrap();
                for c in h[i].battement()["courrier"].as_array().unwrap() { let j = noms.iter().position(|n| *n == t(c, "vers")); let Some(j) = j else { continue }; let k = if calme { 1 } else { [0, 1, 1, 1, 2][de(5) as usize] }; for _ in 0..k { fil.push((j, noms[i].into(), c["msg"].clone())); } }
            }
            while !fil.is_empty() && (calme || de(12) > 0) { let q = fil.remove(de(fil.len() as u64) as usize); h[q.0].recevoir(&q.1, &q.2); let e = h.iter().filter(|x| x.ici()).count(); assert!(e <= 1, "deux éveillés au tour {tour}"); assert!(h.iter().any(|x| x.occupe()), "perdu au tour {tour}"); }
        }
        assert!(voyages > 300, "{voyages} voyages"); for x in &mut h { x.rep = Value::Null; } for _ in 0..50 { for i in 0..3 { h[i].demande = Instant::now().checked_sub(Duration::from_secs(9)).unwrap(); for c in h[i].battement()["courrier"].as_array().unwrap() { if let Some(j) = noms.iter().position(|n| *n == t(c, "vers")) { let m = c["msg"].clone(); h[j].recevoir(noms[i], &m); } } } }
        assert_eq!(h.iter().filter(|x| x.occupe()).count(), 1); assert_eq!(h.iter().filter(|x| x.ici()).count(), 1); std::fs::remove_dir_all(d).unwrap();
    }
    #[test] fn il_sait_ou_est_le_joueur_et_reste_sur_la_surface() {
        let d = dossier(); let mut h = Hote::ouvrir(&d.join("hote.json")).unwrap(); let prog = "TIC 3\ng 1\nne 1796209200\npropre 0\nfuseau 3600\n%%\n(si suit (fait \"bouge\" suit))\n(fait \"montrer\" \"attend\")\n"; let mut m = tic_msg("00000000000000aa"); m["fichier"] = json!(ticz::json_z(prog)); h.recevoir("m", &m); assert!(h.ici());
        let rep = |c: Value| { let mut r = json!({"moi": "a", "lieux": ["x"], "ecran": "x,y"}); for (k, v) in c.as_object().unwrap() { r[k] = v.clone(); } r }; h.reponse(rep(json!({}))); h.tourner(false); assert_eq!(h.montre["pos"], json!({"x": 500, "y": 500})); assert!(h.suit().is_none());
        for _ in 0..30 { h.reponse(rep(json!({"cible": {"x": 900, "y": 400}}))); h.tourner(false); } assert_eq!(h.montre["pos"], json!({"x": 900, "y": 400}), "il se rapproche");
        h.reponse(rep(json!({"cible": {"x": 900, "y": 400}, "place": {"x": 700, "y": 400}}))); assert_eq!(h.plan.as_ref().unwrap().place, vec![2800, 1600]); assert_eq!(h.plan.as_ref().unwrap().senti[0], (-800, -800)); std::fs::remove_dir_all(d).unwrap();
    }
    #[test] fn dans_un_corps_que_le_jeu_mene() {
        let d = dossier(); let mut h = Hote::ouvrir(&d.join("hote.json")).unwrap(); let prog = "TIC 3\ng 1\nne 1796209200\npropre 0\nfuseau 3600\n%%\n(si suit (fait \"bouge\" suit))\n(fait \"montrer\" \"attend\")\n"; let mut m = tic_msg("00000000000000ab"); m["fichier"] = json!(ticz::json_z(prog)); h.recevoir("m", &m);
        h.reponse(json!({"moi": "a", "lieux": ["univers"], "ecran": "", "moteur": [["x", 0, 0], ["y", 0, 0], ["z", 0, 0]], "suit": [["x", 40], ["z", -9e9]]})); h.tourner(false); assert_eq!(h.battement()["bouge"], json!([["x", 40.0], ["z", -4000.0]])); std::fs::remove_dir_all(d).unwrap();
    }
    /// Un jeu qui répond comme les vrais : ce que son corps a fait depuis le dernier battement, avec l'ordre qu'il avait. Ce qu'on dit à Tic est ce que son DERNIER ordre a fait.
    #[test] fn l_ordre_et_sa_reponse_vont_ensemble() {
        let d = dossier(); let mut h = Hote::ouvrir(&d.join("hote.json")).unwrap(); let prog = "TIC 3\ng 1\nne 1796209200\npropre 0\nfuseau 3600\nk 0\n%%\n(mets k (si (> k 50) (- k 43) (+ k 17)))\n(fait \"bouge\" (liste (liste \"x\" k)))\n(fait \"montrer\" \"attend\")\n"; let mut m = tic_msg("00000000000000ab"); m["fichier"] = json!(ticz::json_z(prog)); h.recevoir("m", &m); assert!(h.ici());
        let (ordre, temps) = (std::cell::Cell::new(0.0), std::cell::Cell::new(0.0)); let mut jeu = |m: &Value| { let f = ordre.get() * temps.take(); ordre.set(m["bouge"][0][1].as_f64().unwrap_or(0.0)); Some(json!({"moi": "a", "lieux": ["univers"], "ecran": "", "moteur": [["x", f, 0]]})) };
        for n in 0..20 {
            let k = h.lui.as_ref().unwrap().etat.n("k"); h.parler(&mut jeu); assert_eq!(h.rep["moteur"][0][1], json!(k), "tour {n}"); if n > 0 { assert_eq!(ordre.get(), k, "entre les deux battements, son corps continue"); }
            h.vivre_une_seconde(false, &mut jeu); assert_eq!(ordre.get(), h.lui.as_ref().unwrap().etat.n("k"), "son ordre est déjà parti"); temps.set(1.0);
        }
        h.lui = None; assert!(h.battement().get("bouge").is_none(), "parti, plus d'ordre"); std::fs::remove_dir_all(d).unwrap();
    }
    #[test] fn on_ne_lui_fait_pas_avaler_n_importe_quoi() {
        let d = dossier(); let mut h = Hote::ouvrir(&d.join("hote.json")).unwrap(); let mut m = tic_msg("00000000000000cc"); m["fichier"] = json!(ticz::json_z(&"a".repeat(900_000))); h.recevoir("x", &m); assert!(!h.occupe()); h.recevoir("x", &tic_msg("00000000000000cc")); assert!(!h.occupe(), "un numéro refusé entre quand même");
        h.recevoir("x", &json!({"t": "as-tu", "h": "00000000000000dd"})); h.recevoir("x", &tic_msg("00000000000000dd")); assert!(!h.occupe(), "un envoi arrivé après le non"); h.recevoir("x", &tic_msg("00000000000000ee")); assert!(h.ici()); h.recevoir("y", &tic_msg("00000000000000ff")); assert_eq!(h.recus.len(), 1, "deux à la fois");
        std::fs::write(d.join("hote.json"), "{abîmé").unwrap(); assert!(Hote::ouvrir(&d.join("hote.json")).is_err()); std::fs::remove_dir_all(d).unwrap();
    }
}
