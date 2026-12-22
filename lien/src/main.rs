//! nexus-lien : relie deux univers de machine à machine. L'identité d'un univers est sa clé publique ; aucun serveur au milieu n'est obligatoire.
//!
//! nexus-lien FICHIER_CLE [--relais-seul] [--sans-local]     le jeu lui parle ligne par ligne :
//!   servir GENRE ADRESSE:PORT   ce qui arrive ici pour GENRE (jeu, courrier) va à cette adresse locale   → servi GENRE
//!   vers CLE GENRE              une adresse locale qui mène chez CLE                                      → porte CLE GENRE PORT
//!   cle CLE                     le secret commun avec CLE, calculé des deux côtés sans jamais voyager      → cle CLE SECRET
//!   chemin CLE                  par où ça passe                                                            → chemin CLE direct|relais|rien MS
//!   bloquer CLE / accepter CLE
//!   annoncer SALON              se dire présent à tous, sans serveur : un tableau dans le réseau distribué de BitTorrent → annonce SALON, puis « vu CLE » à chaque univers trouvé
//! Il s'arrête quand le jeu ferme son entrée.
use curve25519_dalek::{edwards::CompressedEdwardsY, scalar::{clamp_integer, Scalar}};
use iroh::{endpoint::{presets, Connection, RecvStream, SendStream}, Endpoint, EndpointId, SecretKey, Watcher};
use futures_util::StreamExt;
use n0_mainline::{Dht, MutableItem, SigningKey};
use sha2::{Digest, Sha256, Sha512};
use std::{collections::{HashMap, HashSet}, net::SocketAddr, sync::Arc, time::Duration};
use tokio::{io::{AsyncBufReadExt, AsyncReadExt, AsyncWriteExt, BufReader}, net::{TcpListener, TcpStream}, sync::Mutex, time::timeout};

type Rien = Result<(), Box<dyn std::error::Error + Send + Sync>>;
const ALPN: &[u8] = b"nexus/lien/1";
const GENRES: [&str; 2] = ["jeu", "courrier"];

const CASES: u8 = 8;
/// Une ligne du tableau : la clé, puis la minute où elle a été écrite. 27 lignes tiennent dans une case (1000 octets au plus).
const LIGNE: usize = 36;
fn minute() -> u32 { (std::time::SystemTime::now().duration_since(std::time::UNIX_EPOCH).unwrap_or_default().as_secs() / 60) as u32 }
/// Celles d'il y a moins d'une heure.
fn fraiches(v: &[u8], m: u32) -> Vec<([u8; 32], u32)> { v.chunks_exact(LIGNE).filter_map(|l| Some((l[..32].try_into().ok()?, u32::from_be_bytes(l[32..].try_into().ok()?)))).filter(|(_, t)| *t <= m + 5 && m.saturating_sub(*t) < 60).collect() }

/// Le tableau : quelques cases que tout le monde peut lire et réécrire (leur clé se déduit du nom du salon). Chacun y ajoute sa ligne et garde celles des autres.
/// N'importe qui peut y écrire n'importe quoi : ce n'est qu'une liste de gens à aller voir, et seul celui qui a la clé privée peut répondre.
async fn tableau(moi: [u8; 32], salon: String) {
    let Ok(dht) = Dht::builder().build() else { return }; let k = SigningKey::from_bytes(&Sha256::digest(format!("nexus/tableau/1/{salon}")).into()); let public = k.verifying_key().to_bytes();
    let mut dits: HashMap<[u8; 32], u32> = HashMap::new(); let ma = moi[0] % CASES; let mut tour = 0u64;
    loop {
        let m = minute(); let mut lues = tokio::task::JoinSet::new();
        for c in 0..CASES { let d = dht.clone(); lues.spawn(async move {
            // les nœuds ne répondent pas tous la même version : on les réunit
            let (mut l, mut seq) = (HashMap::new(), None); let Ok(mut r) = d.get_mutable(&public, Some(&[c]), None).await else { return (c, vec![], seq) }; let fin = tokio::time::Instant::now() + Duration::from_secs(20);
            while let Ok(Some(i)) = tokio::time::timeout_at(fin, r.next()).await { seq = seq.max(Some(i.seq())); for (q, t) in fraiches(i.value(), m) { let x = l.entry(q).or_insert(t); *x = t.max(*x); } }
            (c, l.into_iter().collect::<Vec<_>>(), seq) }); }
        while let Some(Ok((c, mut l, vue))) = lues.join_next().await {
            // redit au plus une fois par demi-heure
            for (q, _) in &l { if *q != moi && dits.get(q).is_none_or(|t| m - t >= 30) { dits.insert(*q, m); dire(format!("vu {}", hex::encode(q))); } }
            if c == ma { l.retain(|x| x.0 != moi); l.sort_by_key(|x| std::cmp::Reverse(x.1)); l.insert(0, (moi, m)); l.truncate(27); let v: Vec<u8> = l.iter().flat_map(|(q, t)| q.iter().copied().chain(t.to_be_bytes())).collect();
                let maintenant = std::time::SystemTime::now().duration_since(std::time::UNIX_EPOCH).unwrap_or_default().as_secs() as i64; let seq = maintenant.max(vue.map_or(0, |x| x.saturating_add(1))); let r = dht.put_mutable(MutableItem::new(&k, &v, seq, Some(&[c])), None).await; eprintln!("tableau : {} lignes, {}", l.len(), if r.is_ok() { "écrit" } else { "pas écrit" }); }
        }
        dits.retain(|_, t| m - *t < 120); tour += 1;
        // vite au début (on vient d'ouvrir), puis toutes les 8 à 12 min ; décalé selon la clé pour ne pas écrire tous ensemble
        tokio::time::sleep(Duration::from_secs(if tour < 4 { 25 } else { 480 + moi[1] as u64 })).await;
    }
}

struct Lien {
    ici: Endpoint,
    cle: SecretKey,
    servis: Mutex<HashMap<u8, SocketAddr>>,
    portes: Mutex<HashMap<(EndpointId, u8), u16>>,
    lignes: Mutex<HashMap<EndpointId, Connection>>,
    /// Ceux qui nous ont appelés.
    venus: Mutex<Vec<Connection>>,
    bloques: Mutex<HashSet<EndpointId>>,
    tableau: Mutex<Option<tokio::task::JoinHandle<()>>>,
}

fn dire(s: String) { use std::io::Write; let mut o = std::io::stdout().lock(); let _ = writeln!(o, "{s}"); let _ = o.flush(); }
fn genre(s: &str) -> Option<u8> { GENRES.iter().position(|g| *g == s).map(|i| i as u8) }

fn charger(f: &str) -> std::io::Result<SecretKey> {
    if let Ok(t) = std::fs::read_to_string(f) {
        let b: [u8; 32] = hex::decode(t.trim()).ok().and_then(|v| v.try_into().ok()).ok_or_else(|| std::io::Error::other("clé illisible"))?;
        return Ok(SecretKey::from_bytes(&b));
    }
    let k = SecretKey::generate();
    let mut o = std::fs::OpenOptions::new(); o.write(true).create_new(true);
    #[cfg(unix)] { use std::os::unix::fs::OpenOptionsExt; o.mode(0o600); }
    use std::io::Write; let mut w = o.open(f)?; writeln!(w, "{}", hex::encode(k.to_bytes()))?; w.sync_all()?; Ok(k)
}

/// Diffie-Hellman entre les deux clés : les mêmes 32 octets des deux côtés.
fn commun(moi: &SecretKey, lui: &EndpointId) -> Option<String> {
    let h = Sha512::digest(moi.to_bytes()); let x = Scalar::from_bytes_mod_order(clamp_integer(h[..32].try_into().ok()?));
    let p = CompressedEdwardsY(*lui.as_bytes()).decompress()?; if p.is_small_order() { return None; }
    let (a, b) = (*moi.public().as_bytes(), *lui.as_bytes()); let (a, b) = if a < b { (a, b) } else { (b, a) };
    Some(hex::encode(Sha256::new().chain_update(b"nexus/paire/1").chain_update((p.to_montgomery() * x).as_bytes()).chain_update(a).chain_update(b).finalize()))
}

/// Deux flux bout à bout. Quand un côté a fini de parler, l'autre peut encore finir sa phrase.
async fn relier(t: TcpStream, mut s: SendStream, mut r: RecvStream) {
    let _ = t.set_nodelay(true); let (mut tr, mut tw) = t.into_split();
    let aller = async { let _ = tokio::io::copy(&mut tr, &mut s).await; let _ = s.finish(); };
    let retour = async { let _ = tokio::io::copy(&mut r, &mut tw).await; let _ = tw.shutdown().await; };
    tokio::join!(aller, retour);
}

impl Lien {
    async fn ligne(&self, k: EndpointId) -> Result<Connection, Box<dyn std::error::Error + Send + Sync>> {
        if let Some(c) = self.lignes.lock().await.get(&k) { if c.close_reason().is_none() { return Ok(c.clone()); } }
        let c = timeout(Duration::from_secs(12), self.ici.connect(k, ALPN)).await??; self.lignes.lock().await.insert(k, c.clone()); Ok(c)
    }
    async fn sortir(self: Arc<Self>, k: EndpointId, g: u8, t: TcpStream) -> Rien {
        let c = self.ligne(k).await?; let (mut s, r) = timeout(Duration::from_secs(8), c.open_bi()).await??; s.write_all(&[g]).await?; relier(t, s, r).await; Ok(())
    }
    /// Un petit port sur cette machine seulement, qui mène chez l'autre.
    async fn porte(self: &Arc<Self>, k: EndpointId, g: u8) -> std::io::Result<u16> {
        let mut p = self.portes.lock().await; if let Some(n) = p.get(&(k, g)) { return Ok(*n); }
        let l = TcpListener::bind("127.0.0.1:0").await?; let n = l.local_addr()?.port(); p.insert((k, g), n); let moi = self.clone();
        tokio::spawn(async move { while let Ok((t, _)) = l.accept().await { let m = moi.clone(); tokio::spawn(async move { if let Err(e) = m.sortir(k, g, t).await { eprintln!("vers {k} : {e}"); } }); } }); Ok(n)
    }
    async fn accueillir(self: Arc<Self>, c: Connection) -> Rien {
        let k = c.remote_id(); if self.bloques.lock().await.contains(&k) { c.close(1u32.into(), b"non"); return Ok(()); }
        { let mut v = self.venus.lock().await; v.retain(|x| x.close_reason().is_none()); v.push(c.clone()); }
        while let Ok((s, mut r)) = c.accept_bi().await {
            let m = self.clone();
            tokio::spawn(async move { let Ok(g) = r.read_u8().await else { return }; let Some(a) = m.servis.lock().await.get(&g).copied() else { return }; if let Ok(Ok(t)) = timeout(Duration::from_secs(3), TcpStream::connect(a)).await { relier(t, s, r).await } });
        }
        Ok(())
    }
    async fn ordre(self: &Arc<Self>, l: &str) -> Option<String> {
        let m: Vec<&str> = l.split_whitespace().collect(); let k = |i: usize| m.get(i).and_then(|x| x.parse::<EndpointId>().ok());
        Some(match *m.first()? {
            "servir" => { let g = genre(m.get(1)?)?; self.servis.lock().await.insert(g, m.get(2)?.parse().ok()?); format!("servi {}", m[1]) }
            "vers" => { let (k, g) = (k(1)?, genre(m.get(2)?)?); format!("porte {} {} {}", m[1], m[2], self.porte(k, g).await.ok()?) }
            "cle" => format!("cle {} {}", m[1], commun(&self.cle, &k(1)?)?),
            "bloquer" => { let k = k(1)?; self.bloques.lock().await.insert(k); if let Some(c) = self.lignes.lock().await.remove(&k) { c.close(1u32.into(), b"non"); } for c in self.venus.lock().await.iter().filter(|c| c.remote_id() == k) { c.close(1u32.into(), b"non"); } format!("bloque {}", m[1]) }
            "accepter" => { self.bloques.lock().await.remove(&k(1)?); format!("accepte {}", m[1]) }
            "annoncer" => { let s = m.get(1)?.to_string(); let mut t = self.tableau.lock().await; if let Some(h) = t.take() { h.abort(); } *t = Some(tokio::spawn(tableau(*self.ici.id().as_bytes(), s))); format!("annonce {}", m[1]) }
            "chemin" => { let c = self.ligne(k(1)?).await.ok(); let p = c.as_ref().and_then(|c| c.paths().iter().find(|p| p.is_selected()).map(|p| (p.is_ip(), p.stats().rtt.as_millis())));
                match p { Some((ip, ms)) => format!("chemin {} {} {ms}", m[1], if ip { "direct" } else { "relais" }), None => format!("chemin {} rien 0", m[1]) } }
            _ => return None,
        })
    }
}

#[tokio::main]
async fn main() -> Rien {
    let a: Vec<String> = std::env::args().skip(1).collect(); let Some(f) = a.iter().find(|x| !x.starts_with("--")) else { eprintln!("nexus-lien FICHIER_CLE [--relais-seul]"); std::process::exit(2) };
    let cle = charger(f)?; let relais = a.iter().any(|x| x == "--relais-seul");
    // trois façons de se trouver, chacune suffit : l'annuaire d'iroh, le réseau distribué de BitTorrent, le réseau de la maison
    let mut b = Endpoint::builder(presets::N0).secret_key(cle.clone()).alpns(vec![ALPN.to_vec()]).address_lookup(iroh_mainline_address_lookup::DhtAddressLookup::builder().secret_key(cle.clone())); // --sans-local : ne pas s'annoncer sur le réseau de la maison
    if !a.iter().any(|x| x == "--sans-local") { b = b.address_lookup(iroh_mdns_address_lookup::MdnsAddressLookup::builder().service_name("nexus")); }
    if relais { b = b.clear_ip_transports(); }
    let ici = b.bind().await?; dire(format!("moi {}", ici.id()));
    let m = Arc::new(Lien { ici: ici.clone(), cle, servis: Default::default(), portes: Default::default(), lignes: Default::default(), venus: Default::default(), bloques: Default::default(), tableau: Default::default() });
    { let i = ici.clone(); tokio::spawn(async move { i.online().await; dire(format!("pret {}", i.watch_addr().get().ip_addrs().count())); }); }
    { let m = m.clone(); tokio::spawn(async move { while let Some(x) = m.ici.accept().await { let m = m.clone(); tokio::spawn(async move { if let Ok(c) = x.await { let _ = m.accueillir(c).await; } }); } }); }
    let mut l = BufReader::new(tokio::io::stdin()).lines();
    while let Ok(Some(x)) = l.next_line().await { let m = m.clone(); tokio::spawn(async move { let r = m.ordre(&x).await; dire(r.unwrap_or_else(|| format!("non {x}"))); }); }
    let _ = timeout(Duration::from_secs(3), ici.close()).await; Ok(())
}
