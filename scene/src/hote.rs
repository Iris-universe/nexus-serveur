//! Héberger son univers chez soi : ni port à ouvrir, ni adresse à donner, ni fichier à remplir.
//! nexus-lien tourne à côté : il donne une clé publique, traverse les box, et tient le tableau où les univers ouverts se disent présents.
//! Ici : retrouver ce programme, garder la clé, saluer les autres univers (ils nous voient alors tout de suite), et n'admettre que les invités si l'hôte le veut.
use crate::serveur::{signer, Options, Univers};
use serde_json::{json, Map, Value};
use std::{collections::{HashMap, HashSet}, path::{Path, PathBuf}, sync::{Arc, Mutex}, time::{SystemTime, UNIX_EPOCH}};
use tokio::{io::{AsyncBufReadExt, AsyncReadExt, AsyncWriteExt, BufReader}, net::TcpStream, process::Child, sync::{mpsc, oneshot}, time::{timeout, Duration}};

type R<T = ()> = Result<T, Box<dyn std::error::Error + Send + Sync>>;
const CONNUS: usize = 256;

pub fn cle_bonne(c: &str) -> bool { c.len() == 64 && c.bytes().all(|x| matches!(x, b'0'..=b'9' | b'a'..=b'f')) }
pub(crate) fn hasard(n: usize) -> R<String> { let mut b = vec![0u8; n]; getrandom::getrandom(&mut b).map_err(|e| e.to_string())?; Ok(hex::encode(b)) }
/// Un nom court, sans accent ni espace, pour l'identifiant.
pub fn court(nom: &str) -> String {
    let mut r = String::new(); for c in nom.to_lowercase().chars() { let c = match c { 'à' | 'â' | 'ä' => 'a', 'é' | 'è' | 'ê' | 'ë' => 'e', 'î' | 'ï' => 'i', 'ô' | 'ö' => 'o', 'ù' | 'û' | 'ü' => 'u', 'ç' => 'c', c if c.is_ascii_alphanumeric() => c, _ => '_' }; if c != '_' || !r.is_empty() && !r.ends_with('_') { r.push(c); } }
    r.truncate(20); let r = r.trim_end_matches('_'); if r.is_empty() { "univers".into() } else { r.into() }
}
/// Ce qui reste d'une fois à l'autre : la clé, les univers rencontrés, le code d'invitation. Un dossier par univers.
pub fn dossier(id: &str) -> PathBuf {
    if let Ok(d) = std::env::var("NEXUS_UNIVERS") { return PathBuf::from(d).join(id); }
    let base = std::env::var_os("APPDATA").or_else(|| std::env::var_os("XDG_DATA_HOME")).map(PathBuf::from).or_else(|| std::env::var_os("HOME").map(|h| PathBuf::from(h).join(".local/share"))).unwrap_or_else(|| ".".into()); base.join("nexus-univers").join(id)
}
/// nexus-lien : à côté de ce programme, sinon dans le PATH ; NEXUS_LIEN pour un autre.
pub fn programme() -> Option<PathBuf> {
    if let Some(p) = std::env::var_os("NEXUS_LIEN") { return Some(p.into()); } let nom = if cfg!(windows) { "nexus-lien.exe" } else { "nexus-lien" };
    let ici = std::env::current_exe().ok().and_then(|e| Some(e.parent()?.join(nom))); ici.into_iter().chain(std::env::split_paths(&std::env::var_os("PATH").unwrap_or_default()).map(|d| d.join(nom))).find(|p| p.is_file())
}

pub const AIDE: &str = "  --nom NOM          le nom que les autres verront
  --invitation       seulement ceux à qui tu donnes le code affiché (sinon : ouvert à tous)
  --nouveau-code     un autre code ; l'ancien et ceux qui l'avaient ne passent plus
  --relais           toujours par un relais : les visiteurs ne voient pas ton adresse
  --salon SALON      un autre lieu de rencontre que celui de tous (essais)
  --sans-tic         Tic ne vient pas ici (sinon tout l'univers est un nid pour lui)
  --sans-failles     personne n'ouvre de faille d'ici vers un autre univers (docs/FAILLES.md)
  --seul             sur cette machine seulement, sans rejoindre le multivers
Pour un serveur déjà réglé : --ecoute ADRESSE:PORT, --adresse HÔTE:PORT, --voisin ID=CLÉ, --joindre ID=http://HÔTE:PORT, --lien PROGRAMME --cle FICHIER, --id ID";

/// La ligne de commande, la même pour tous les univers. Sans option : hébergé chez soi, ouvert à tous.
pub fn options(id: &str, a: &[String]) -> R<Options> {
    let v = |k: &str| a.iter().position(|x| x == k).and_then(|i| a.get(i + 1)).cloned(); let la = |k: &str| a.iter().any(|x| x == k);
    let voisins: HashMap<String, String> = a.windows(2).filter(|w| w[0] == "--voisin").filter_map(|w| w[1].split_once('=')).map(|(x, y)| (x.into(), y.into())).collect();
    let joindre = a.windows(2).filter(|w| w[0] == "--joindre").filter_map(|w| w[1].split_once('=')).map(|(x, y)| (x.into(), y.into())).collect();
    let mut o = Options { joindre, sans_tic: la("--sans-tic"), sans_failles: la("--sans-failles"), id: v("--id").unwrap_or(id.into()), ecoute: v("--ecoute").unwrap_or(if la("--seul") && std::net::TcpListener::bind("127.0.0.1:26500").is_ok() { "127.0.0.1:26500".into() } else { "127.0.0.1:0".into() }), adresse: v("--adresse").unwrap_or_default(), voisins, lien: v("--lien").zip(v("--cle")), nom: v("--nom"), relais: la("--relais"), salon: v("--salon").or(std::env::var("SALON").ok()), ..Default::default() };
    if la("--seul") || la("--ecoute") || !o.voisins.is_empty() || o.lien.is_some() { return Ok(o); }
    chez_soi(&mut o, la("--invitation"), la("--nouveau-code"))?; Ok(o)
}
/// La liaison dans ce programme même, au lieu de nexus-lien à côté : (fichier de clé, relais seul, sans s'annoncer dans la maison) → de quoi lui parler et l'écouter.
pub type Interne = Arc<dyn Fn(String, bool, bool) -> (mpsc::Sender<String>, mpsc::UnboundedReceiver<String>) + Send + Sync>;
/// Hébergé sur cette machine, sans réglage : la clé, le verrou, le code d'invitation.
pub fn chez_soi(o: &mut Options, invitation: bool, nouveau: bool) -> R {
    let p = if o.interne.is_some() { PathBuf::from("interne") } else { let Some(p) = programme() else { return Err("il manque nexus-lien, à poser à côté de ce programme (ou --seul pour rester sur cette machine)".into()) }; p };
    let d = dossier(&court(&o.id)); std::fs::create_dir_all(&d)?; let verrou = std::fs::File::create(d.join("verrou"))?; if verrou.try_lock().is_err() { return Err(format!("« {} » est déjà ouvert sur cette machine (--id AUTRE pour en ouvrir un deuxième)", o.id).into()); } o.verrou = Some(verrou); o.lien = Some((p.to_string_lossy().into(), d.join("univers.cle").to_string_lossy().into())); o.chez_soi = true;
    if invitation || nouveau {
        let f = d.join("invitation"); if nouveau { let _ = std::fs::remove_file(d.join("invites.json")); }
        let c = match std::fs::read_to_string(&f) { Ok(c) if c.trim().len() == 32 && !nouveau => c.trim().to_string(), _ => { let c = hasard(16)?; ecrire(&f, c.as_bytes())?; c } }; o.code = Some(c);
    }
    Ok(())
}
/// Tout le reste d'un `main` : lire les options, héberger, dire quoi faire si ça ne part pas.
pub async fn heberger(u: Box<dyn Univers>, id: &str, a: &[String], page: Option<&'static str>) {
    let r: R = async { let mut o = options(id, a)?; o.page = page; crate::serveur::servir(u, o).await?; Ok(()) }.await;
    if let Err(e) = r { eprintln!("{e}"); if cfg!(windows) { eprintln!("(Entrée pour fermer)"); let _ = std::io::stdin().read_line(&mut String::new()); } std::process::exit(1); }
}
/// D'un coup ou pas du tout, et lisible par nous seuls.
pub(crate) fn ecrire(f: &Path, b: &[u8]) -> std::io::Result<()> {
    let t = f.with_extension("neuf"); let _ = std::fs::remove_file(&t); let mut o = std::fs::OpenOptions::new(); o.write(true).create_new(true); #[cfg(unix)] { use std::os::unix::fs::OpenOptionsExt; o.mode(0o600); }
    use std::io::Write; let mut w = o.open(&t)?; w.write_all(b)?; w.sync_all()?; std::fs::rename(t, f)
}

/// Un courrier signé, et sa réponse vérifiée. `a` : le nom sous lequel l'autre signe (sa clé, par la liaison) ; `cle` : la nôtre, ou rien.
pub(crate) async fn poster_a(ou: &str, secret: &str, de: &str, a: &str, cle: &str, chemin: &str, corps: &[u8]) -> R<(u16, String)> {
    let (t, h) = (SystemTime::now().duration_since(UNIX_EPOCH)?.as_millis().to_string(), hasard(16)?); let n = format!("{}-{}-{}-{}-{}", &h[..8], &h[8..12], &h[12..16], &h[16..20], &h[20..]);
    let s = signer(secret, [chemin, &t, &n, de, a], corps); let mut c = timeout(Duration::from_secs(4), TcpStream::connect(ou)).await??;
    c.write_all(format!("POST {chemin} HTTP/1.1\r\nHost: nexus\r\nConnection: close\r\nContent-Length: {}\r\nX-Nexus-De: {}\r\nX-Nexus-Heure: {t}\r\nX-Nexus-Numero: {n}\r\nX-Nexus-Cle: {}\r\nX-Nexus-Signe: {s}\r\n\r\n", corps.len(), de, cle).as_bytes()).await?; c.write_all(corps).await?;
    let mut b = vec![]; timeout(Duration::from_secs(15), c.take(300_000).read_to_end(&mut b)).await??; let i = b.windows(4).position(|w| w == b"\r\n\r\n").ok_or("réponse")?; let tete = String::from_utf8_lossy(&b[..i]).to_lowercase(); let corps = &b[i + 4..];
    let code: u16 = tete.split(' ').nth(1).ok_or("réponse")?.parse()?; let signe = tete.lines().find_map(|l| l.strip_prefix("x-nexus-signe:")).unwrap_or("").trim(); if signe != signer(secret, ["reponse", &code.to_string(), &n, a, de], corps) { return Err(format!("{code}, mal signé").into()); } Ok((code, String::from_utf8_lossy(corps).into()))
}

/// La liaison en marche.
pub struct Hote {
    pub moi: String, pub id: String, pub nom: String, /** Le code d'invitation : None = ouvert à tous. */ pub code: Option<String>,
    ordres: mpsc::Sender<String>, attentes: Mutex<HashMap<String, Vec<oneshot::Sender<String>>>>, secrets: Mutex<HashMap<String, String>>,
    connus: Mutex<Map<String, Value>>, en_cours: Mutex<HashSet<String>>, f_connus: Option<PathBuf>,
}
impl Hote {
    /// Ce que les joueurs reçoivent pour entrer : la clé et, sur invitation, un laissez-passer qui n'est pas le code.
    pub fn entree(&self) -> String { match self.passe() { Some(p) => format!("scene:lien:{}/{p}", self.moi), None => format!("scene:lien:{}", self.moi) } }
    pub fn passe(&self) -> Option<String> { use sha2::Digest; self.code.as_ref().map(|c| hex::encode(&sha2::Sha256::digest(format!("nexus/passe/1/{c}"))[..8])) }
    pub fn invitation(&self) -> Option<String> { self.code.as_ref().map(|c| format!("nexus-{}-{c}", self.moi)) }
    async fn demander(&self, ordre: String, cle: String) -> Option<String> {
        let (tx, rx) = oneshot::channel(); { let mut a = self.attentes.lock().unwrap(); if a.len() > 1024 { return None; } a.entry(cle.clone()).or_default().push(tx); }
        if self.ordres.send(ordre).await.is_err() { return None; } let r = timeout(Duration::from_secs(5), rx).await; if r.is_err() { self.attentes.lock().unwrap().remove(&cle); } r.ok()?.ok()
    }
    /// Un port d'ici qui mène chez cette clé.
    pub async fn vers(&self, k: &str, genre: &str) -> Option<u16> { self.demander(format!("vers {k} {genre}"), format!("porte {k} {genre}")).await?.parse().ok() }
    /// La clé partagée avec celui-ci, s'il nous a déjà fait signe.
    pub fn deja(&self, c: &str) -> Option<String> { self.secrets.lock().unwrap().get(c).cloned() }
    /// Le secret partagé avec cette clé ; il ne voyage jamais.
    pub async fn secret(&self, c: &str) -> Option<String> {
        if let Some(s) = self.secrets.lock().unwrap().get(c) { return Some(s.clone()); } let s = self.demander(format!("cle {c}"), format!("cle {c}")).await?;
        let mut m = self.secrets.lock().unwrap(); if m.len() > 4096 { m.clear(); } m.insert(c.into(), s.clone()); Some(s)
    }
    /// Un courrier signé, et sa réponse vérifiée.
    pub async fn poster(&self, k: &str, chemin: &str, corps: &[u8]) -> R<(u16, String)> {
        let secret = self.secret(k).await.ok_or("clé")?; let port: u16 = self.vers(k, "courrier").await.ok_or("porte")?;
        poster_a(&format!("127.0.0.1:{port}"), &secret, &self.id, k, &self.moi, chemin, corps).await
    }
    /// Va dire bonjour : l'autre vérifie notre signature, et nous met dans sa liste de portes.
    pub fn saluer(self: &Arc<Self>, k: &str) {
        if k == self.moi || !cle_bonne(k) { return; } { let mut e = self.en_cours.lock().unwrap(); if e.len() > 32 || !e.insert(k.into()) { return; } } let (h, k) = (self.clone(), k.to_string());
        tokio::spawn(async move { if let Err(e) = h.visiter(&k).await { if std::env::var("BAVARD").is_ok() { eprintln!("{} : {e}", &k[..8]); } } h.en_cours.lock().unwrap().remove(&k); });
    }
    async fn visiter(self: &Arc<Self>, k: &str) -> R {
        let (code, r) = self.poster(k, "/etat", b"").await?; if code != 200 { return Err(format!("réponse {code}").into()); } let o: Value = serde_json::from_str(&r)?; let prive = o["prive"] == json!(true); let nom: String = o["nom"].as_str().unwrap_or("?").chars().filter(|c| !c.is_control()).take(40).collect(); let neuf = self.retenir(k, &nom, prive); self.offre(k, &o); if neuf { println!("Rencontré : {nom}"); }
        // de proche en proche ; sur invitation, on ne parle de personne à personne
        if self.code.is_none() && neuf { let (c, r) = self.poster(k, "/connus", self.liste().as_bytes()).await?; if c == 200 { self.apprendre(r.as_bytes()); } } Ok(())
    }
    /// Ce qu'on peut visiter chez lui. Son adresse est toujours sa clé : personne ne nous envoie ailleurs.
    fn offre(&self, k: &str, o: &Value) {
        // un jeu qui a déjà son entrée à lui (Minecraft) dit à part comment on le visite sans l'avoir : « visite » (docs/MONDES.md)
        let sait = |q: &str| o["capacites"].as_array().is_some_and(|c| c.iter().any(|x| x == q)); let (o, par) = if sait("scene@1") { (o, "lien") } else if sait("visite@1") && o["visite"].is_object() { (&o["visite"], "monde") } else { return };
        let passe = o["entree"].as_str().and_then(|e| e.strip_prefix("scene:lien:")).and_then(|e| e.split_once('/')).filter(|x| x.0 == k && x.1.len() <= 64 && x.1.bytes().all(|c| c.is_ascii_hexdigit())).map_or(String::new(), |x| format!("/{}", x.1));
        let portes: Vec<String> = o["dimensions"].as_array().into_iter().flatten().take(16).filter_map(|d| d["id"].as_str()?.strip_prefix("scene:").map(|p| p.chars().filter(|c| !c.is_control()).take(40).collect())).collect(); if let Some(x) = self.connus.lock().unwrap().get_mut(k) { x["entree"] = json!(format!("scene:{par}:{k}{passe}")); x["portes"] = json!(portes); }
    }
    /// Les univers ouverts en ce moment où l'on peut aller : [{cle, nom, entree, portes}].
    pub fn ouverts(&self) -> Vec<Value> { self.connus.lock().unwrap().iter().filter(|x| x.1["la"] == json!(true) && x.1["entree"].is_string()).map(|(k, x)| json!({"cle": k, "nom": x["nom"], "entree": x["entree"], "portes": x["portes"]})).collect() }
    /// Une invitation reçue (nexus-CLÉ ou nexus-CLÉ-CODE) : se présenter avec le code.
    pub async fn accepter(self: &Arc<Self>, i: &str) -> R { let (k, code) = i.trim().trim_start_matches("nexus-").split_once('-').unwrap_or((i.trim().trim_start_matches("nexus-"), "")); if !cle_bonne(k) || code.len() > 64 { return Err("ce code n'est pas une invitation".into()); } let (c, r) = self.poster(k, "/etat", code.as_bytes()).await.map_err(|_| "cet univers ne répond pas")?; if c != 200 { return Err("cette invitation ne passe plus".into()); } let o: Value = serde_json::from_str(&r)?; self.retenir(k, &o["nom"].as_str().unwrap_or("?").chars().filter(|c| !c.is_control()).take(40).collect::<String>(), true); self.offre(k, &o); Ok(()) }
    /// Vrai si on ne l'avait pas vu depuis qu'on est ouvert.
    fn retenir(&self, k: &str, nom: &str, prive: bool) -> bool {
        let t = SystemTime::now().duration_since(UNIX_EPOCH).unwrap().as_secs(); let mut c = self.connus.lock().unwrap(); let neuf = c.get(k).is_none_or(|x| x["la"] != json!(true)); if !neuf { return false; }
        while c.len() >= CONNUS { let Some(v) = c.iter().min_by_key(|x| x.1["vu"].as_u64()).map(|x| x.0.clone()) else { break }; c.remove(&v); } c.insert(k.into(), json!({"nom": nom, "vu": t, "la": true, "prive": prive}));
        if let Some(f) = &self.f_connus { let m: Map<String, Value> = c.iter().map(|(k, v)| (k.clone(), json!({"nom": v["nom"], "vu": v["vu"], "prive": v["prive"]}))).collect(); if let Err(e) = ecrire(f, Value::Object(m).to_string().as_bytes()) { eprintln!("{} : {e}", f.display()); } } true
    }
    fn liste(&self) -> String { json!(self.connus.lock().unwrap().iter().filter(|x| x.1["la"] == json!(true) && x.1["prive"] != json!(true)).map(|x| x.0).take(48).collect::<Vec<_>>()).to_string() }
    /// Quelqu'un nous dit qui il connaît : on va les voir ; on répond de même.
    pub fn connus(self: &Arc<Self>, b: &[u8]) -> String { if self.code.is_some() || self.f_connus.is_none() { return "[]".into(); } self.apprendre(b); self.liste() }
    fn apprendre(self: &Arc<Self>, b: &[u8]) { let Ok(Value::Array(l)) = serde_json::from_slice::<Value>(b) else { return }; for k in l.iter().take(48).filter_map(|x| x.as_str()) { if cle_bonne(k) && self.connus.lock().unwrap().get(k).is_none_or(|x| x["la"] != json!(true)) { self.saluer(k); } } }
    /// Cet univers peut-il nous voir ? Sa signature est déjà vérifiée. Sur invitation : il montre le code une fois, puis sa clé suffit.
    pub fn admis(&self, k: &str, chemin: &str, corps: &[u8]) -> bool {
        let Some(c) = &self.code else { return true }; if self.connus.lock().unwrap().contains_key(k) { return true; }
        if chemin != "/etat" || corps != c.as_bytes() { return false; } self.retenir(k, "invité", true); println!("Invitation acceptée"); true
    }
    /// On s'en va : ceux qui nous connaissent nous retirent tout de suite de leur liste.
    pub async fn adieu(self: &Arc<Self>) { let l: Vec<String> = self.connus.lock().unwrap().iter().filter(|x| x.1["la"] == json!(true)).map(|x| x.0.clone()).take(32).collect(); let t: Vec<_> = l.into_iter().map(|k| { let h = self.clone(); tokio::spawn(async move { let _ = timeout(Duration::from_millis(1500), h.poster(&k, "/adieu", b"")).await; }) }).collect(); for x in t { let _ = x.await; } }
}

/// Lance nexus-lien et le met sur notre port. Rend la liaison dès que la clé est connue, et de quoi l'arrêter proprement.
pub async fn lier(o: &Options, nom: &str, port: u16) -> R<(Arc<Hote>, Option<Child>, tokio::task::AbortHandle)> {
    let (prog, cle) = o.lien.clone().unwrap(); let sans_local = std::env::var_os("SANS_LOCAL").is_some(); let (tx, mut recu, p, ecrit);
    if let Some(f) = &o.interne { let (a, b) = f(cle.clone(), o.relais, sans_local); tx = a; recu = b; p = None; ecrit = tokio::spawn(async {}).abort_handle(); } else {
    let mut c = tokio::process::Command::new(&prog); c.arg(&cle); if o.relais { c.arg("--relais-seul"); } if sans_local { c.arg("--sans-local"); }
    c.stdin(std::process::Stdio::piped()).stdout(std::process::Stdio::piped()).stderr(if std::env::var("BAVARD").is_ok() { std::process::Stdio::inherit() } else { std::process::Stdio::null() }).kill_on_drop(true);
    #[cfg(unix)] c.process_group(0); // Ctrl+C est pour nous : à nous de l'arrêter, une fois les visiteurs prévenus
    let mut q = c.spawn().map_err(|e| format!("{prog} : {e}"))?; let mut entree = q.stdin.take().unwrap(); let mut l = BufReader::new(q.stdout.take().unwrap()).lines(); let (a, mut rx) = mpsc::channel::<String>(256); let (dit, b) = mpsc::unbounded_channel();
    tokio::spawn(async move { while let Ok(Some(x)) = l.next_line().await { if dit.send(x).is_err() { break; } } });
    ecrit = tokio::spawn(async move { while let Some(x) = rx.recv().await { if entree.write_all(format!("{x}\n").as_bytes()).await.is_err() { break; } } }).abort_handle(); tx = a; recu = b; p = Some(q);
    }
    let moi = loop { let x = timeout(Duration::from_secs(20), recu.recv()).await.map_err(|_| "la liaison ne démarre pas")?.ok_or("la liaison s'est arrêtée")?; if let Some(k) = x.strip_prefix("moi ") { break k.to_string(); } }; if !cle_bonne(&moi) { return Err("clé illisible".into()); }
    // chez soi, le nom d'un univers finit par le début de sa clé : deux usines ne se confondent pas
    let id = if o.chez_soi { format!("{}_{}", court(&o.id), &moi[..8]) } else { o.id.clone() }; let nom = if o.chez_soi && o.nom.is_none() { format!("{nom} · {}", &moi[..4]) } else { nom.into() };
    let f = o.chez_soi.then(|| Path::new(&cle).with_file_name(if o.code.is_some() { "invites.json" } else { "connus.json" })); let connus: Map<String, Value> = f.as_ref().and_then(|f| serde_json::from_slice(&std::fs::read(f).ok()?).ok()).unwrap_or_default();
    let h = Arc::new(Hote { moi, id, nom, code: o.code.clone(), ordres: tx.clone(), attentes: Default::default(), secrets: Default::default(), connus: Mutex::new(connus), en_cours: Default::default(), f_connus: f });
    { let h = h.clone(); tokio::spawn(async move { while let Some(x) = recu.recv().await { let q: Vec<&str> = x.split(' ').collect(); match q[..] {
        ["cle", k, s] => h.repondu(format!("cle {k}"), s), ["porte", k, g, n] => h.repondu(format!("porte {k} {g}"), n), ["vu", k] if h.f_connus.is_some() && h.code.is_none() => h.saluer(k), _ => {} } }
        eprintln!("La liaison s'est arrêtée : plus personne ne peut venir. Relance cet univers."); }); }
    if port > 0 { for g in ["jeu", "courrier"] { tx.send(format!("servir {g} 127.0.0.1:{port}")).await?; } }
    if h.code.is_none() && o.salon.as_deref() != Some("") { tx.send(format!("{} {}", if port > 0 { "annoncer" } else { "ecouter" }, o.salon.as_deref().unwrap_or("nexus"))).await?; }
    // ceux d'avant n'attendent pas le tableau
    if h.f_connus.is_some() { let l: Vec<String> = h.connus.lock().unwrap().keys().cloned().collect(); for k in l.into_iter().take(32) { h.saluer(&k); } } Ok((h, p, ecrit))
}
impl Hote { fn repondu(&self, k: String, v: &str) { for x in self.attentes.lock().unwrap().remove(&k).unwrap_or_default() { let _ = x.send(v.into()); } } }

#[cfg(test)] mod essais {
    #[test] fn noms() { assert_eq!(super::court("L'usine d'Éloïse !"), "l_usine_d_eloise"); assert_eq!(super::court("***"), "univers"); assert_eq!(super::court("un nom vraiment bien trop long"), "un_nom_vraiment_bien"); }
}
