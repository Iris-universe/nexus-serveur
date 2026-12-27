//! Le nexus dans un autre jeu. Un moteur (Unreal, Unity…) lie cette bibliothèque et n'a plus qu'à dessiner des listes : tout le reste (réseau, fichiers, sécurité, pas, horloges) est ici.
//! L'interface C est dans `nexus_pont.h`. Toutes les fonctions se prennent sur un seul fil, celui du jeu ; aucune n'attend le réseau.
//! Une panique ne traverse jamais vers le jeu : l'appel rend « rien », et l'univers est déclaré rompu.
use nexus_scene::{hote::{self, Hote, Interne}, lecture::*, serveur::Options, visite::*};
use serde_json::{json, Value};
use std::{collections::HashMap, ffi::{c_char, CStr, CString}, panic::{catch_unwind, AssertUnwindSafe}, path::PathBuf, ptr, sync::{Arc, Mutex}};
use tokio::{runtime::Runtime, sync::mpsc};

/// Accueillir des visiteurs dans le jeu.
pub mod accueil;
/// Héberger la scène vivante d'un moteur de jeu.
pub mod vivant;

/// nexus-lien dans ce programme, sans exécutable à côté.
pub fn interne() -> Interne { Arc::new(|cle, relais, sans_local| { let (tx, ordres) = mpsc::channel(256); let (dit, rx) = mpsc::unbounded_channel(); tokio::spawn(async move { if let Err(e) = nexus_lien::tenir(&cle, relais, sans_local, ordres, dit).await { eprintln!("[nexus] liaison : {e}"); } }); (tx, rx) }) }

pub struct Monde { pub(crate) rt: Runtime, pub(crate) dossier: PathBuf, hote: Arc<Mutex<Option<Arc<Hote>>>>, garde: Arc<Mutex<Option<tokio::task::AbortHandle>>>, avis: Arc<Mutex<String>>, texte: CString, secret: [u8; 32], pub(crate) salon: Option<String>, pub(crate) seul: bool }
pub struct Visiteur { v: Option<Visite>, attend: Option<tokio::sync::oneshot::Receiver<Result<Demande, String>>>, souci: String, main: tokio::runtime::Handle, porte: String, texte: CString, mobiles: Vec<Mobile>, neufs: Vec<u32>, dresses: Vec<Dresse>, calques: Vec<Calque>, bruits: Vec<Bruit>, gens: Vec<[f32; 5]>, lumieres: Vec<Lumiere>, horloges: Vec<f32>, ressources: Vec<Ressource> }

pub(crate) fn texte<'a>(p: *const c_char) -> &'a str { if p.is_null() { "" } else { unsafe { CStr::from_ptr(p) }.to_str().unwrap_or("") } }
fn c(s: impl Into<Vec<u8>>) -> CString { let mut v: Vec<u8> = s.into(); v.retain(|x| *x != 0); CString::new(v).unwrap() }
pub(crate) fn sur<T, R>(p: *mut T, d: R, f: impl FnOnce(&mut T) -> R) -> R { if p.is_null() { return d; } catch_unwind(AssertUnwindSafe(|| f(unsafe { &mut *p }))).unwrap_or(d) }
fn secret(d: &std::path::Path) -> [u8; 32] { let f = d.join("voyageur.cle"); if let Ok(b) = std::fs::read(&f) { if let Ok(k) = b.try_into() { return k; } } let mut k = [0u8; 32]; let _ = getrandom::getrandom(&mut k); let _ = std::fs::write(f, k); k }

/// `dossier` : à nous seuls (clés, fichiers reçus). `options` : {"salon", "seul"}.
#[no_mangle] pub extern "C" fn nx_monde_ouvrir(dossier: *const c_char, options: *const c_char) -> *mut Monde {
    catch_unwind(|| { let d = PathBuf::from(texte(dossier)); let o: Value = serde_json::from_str(texte(options)).unwrap_or(Value::Null); std::fs::create_dir_all(d.join("recus")).ok()?; ranger(&d.join("recus")); let rt = tokio::runtime::Builder::new_multi_thread().worker_threads(2).thread_name("nexus").enable_all().build().ok()?;
        let m = Monde { secret: secret(&d), dossier: d.clone(), hote: Default::default(), garde: Default::default(), avis: Default::default(), texte: CString::default(), salon: o["salon"].as_str().map(String::from), seul: o["seul"] == json!(true), rt };
        if !m.seul { let (h, g, avis, salon) = (m.hote.clone(), m.garde.clone(), m.avis.clone(), m.salon.clone()); m.rt.spawn(async move { let o = Options { id: "voyageur".into(), lien: Some(("interne".into(), d.join("liaison.cle").to_string_lossy().into())), chez_soi: true, interne: Some(interne()), salon, ..Default::default() }; match hote::lier(&o, "voyageur", 0).await { Ok((x, _, e)) => { *h.lock().unwrap() = Some(x); *g.lock().unwrap() = Some(e); } Err(e) => *avis.lock().unwrap() = e.to_string() } }); }
        // des invitations posées à côté (../invitations.txt, une par ligne) : acceptées toutes seules, et redemandées tant que l'univers est fermé
        if !m.seul { let (h, f) = (m.hote.clone(), m.dossier.parent().unwrap_or(&m.dossier).join("invitations.txt")); m.rt.spawn(async move { loop {
            let l: Vec<String> = std::fs::read_to_string(&f).unwrap_or_default().lines().map(|x| x.trim().to_string()).filter(|x| x.starts_with("nexus-")).take(32).collect(); let x = h.lock().unwrap().clone();
            if let Some(x) = &x { let la: Vec<String> = x.ouverts().iter().filter_map(|u| u["cle"].as_str().map(String::from)).collect(); for i in l.iter().filter(|i| !la.iter().any(|k| i[6..].starts_with(k.as_str()))) { let _ = x.accepter(i).await; } }
            tokio::time::sleep(std::time::Duration::from_millis(if x.is_none() { 300 } else { 20_000 })).await; } }); }
        Some(Box::into_raw(Box::new(m))) }).ok().flatten().unwrap_or(ptr::null_mut())
}
#[no_mangle] pub extern "C" fn nx_monde_fermer(m: *mut Monde) { if !m.is_null() { let _ = catch_unwind(AssertUnwindSafe(|| { let m = unsafe { Box::from_raw(m) }; m.rt.shutdown_timeout(std::time::Duration::from_millis(800)); })); } }
/// {"cle", "pret", "avis", "univers": [{cle, nom, entree, portes}]}
#[no_mangle] pub extern "C" fn nx_monde_univers(m: *mut Monde) -> *const c_char { sur(m, ptr::null(), |m| { let h = m.hote.lock().unwrap().clone(); m.texte = c(json!({"pret": h.is_some(), "cle": h.as_ref().map(|h| h.moi.clone()), "avis": *m.avis.lock().unwrap(), "univers": h.map_or(vec![], |h| h.ouverts())}).to_string()); m.texte.as_ptr() }) }
/// Un code d'invitation : le résultat arrive dans « avis » (vide : accepté).
#[no_mangle] pub extern "C" fn nx_monde_inviter(m: *mut Monde, code: *const c_char) { sur(m, (), |m| { let (hote, s, avis) = (m.hote.clone(), texte(code).to_string(), m.avis.clone()); *avis.lock().unwrap() = "…".into(); m.rt.spawn(async move {
    // collée avant que la liaison soit ouverte : elle attend
    for _ in 0..150 { if hote.lock().unwrap().is_some() { break; } tokio::time::sleep(std::time::Duration::from_millis(100)).await; } let h = hote.lock().unwrap().clone();
    let r = match h { None => "la liaison ne s'ouvre pas".into(), Some(h) => h.accepter(&s).await.map(|_| String::new()).unwrap_or_else(|e| e.to_string()) }; *avis.lock().unwrap() = r; }); }) }

/// `entree` : « scene:lien:CLÉ[/PASSE]|PORTE », ou « scene:HÔTE:PORT|PORTE » pour un essai.
#[no_mangle] pub extern "C" fn nx_visite_ouvrir(m: *mut Monde, entree: *const c_char) -> *mut Visiteur {
    sur(m, ptr::null_mut(), |m| { let e = texte(entree).to_string(); let (ou, porte) = e.split_once('|').unwrap_or((&e, "")); let (ou, porte) = (ou.trim_start_matches("scene:").to_string(), porte.to_string()); let sans = ou.split('/').next().unwrap_or("").to_string();
        let visiteur = { use hmac::Mac; let mut h = <hmac::Hmac<sha2::Sha256> as Mac>::new_from_slice(&m.secret).unwrap(); h.update(sans.as_bytes()); hex::encode(h.finalize().into_bytes()) }; let mut d = Demande { cache: m.dossier.join("recus"), visiteur, porte: porte.clone(), cap: json!({"trois_d": true, "memoire_mo": 6000, "triangles": 1_500_000, "debit_kbps": 20_000}), ..Default::default() }; let (tx, rx) = tokio::sync::oneshot::channel(); let hote = m.hote.clone();
        m.rt.spawn(async move { let (genre, cle) = if let Some(k) = ou.strip_prefix("monde:") { ("scene", Some(k)) } else { ("jeu", ou.strip_prefix("lien:")) }; let r = async { match cle { Some(k) => { let (k, p) = k.split_once('/').unwrap_or((k, "")); if !hote::cle_bonne(k) { return Err("Cette adresse n'est pas un univers".to_string()); } d.passe = p.into(); let mut h = None; for _ in 0..200 { h = hote.lock().unwrap().clone(); if h.is_some() { break; } tokio::time::sleep(std::time::Duration::from_millis(100)).await; } let n = h.ok_or("La liaison ne démarre pas")?.vers(k, genre).await.ok_or("Cet univers ne répond pas")?; d.adresse = format!("127.0.0.1:{n}"); } None => d.adresse = ou.clone() } Ok(d) }.await; let _ = tx.send(r); });
        Box::into_raw(Box::new(Visiteur { v: None, attend: Some(rx), souci: String::new(), main: m.rt.handle().clone(), porte, texte: CString::default(), mobiles: vec![], neufs: vec![], dresses: vec![], calques: vec![], bruits: vec![], gens: vec![], lumieres: vec![], horloges: vec![], ressources: vec![] })) })
}
#[no_mangle] pub extern "C" fn nx_visite_fermer(v: *mut Visiteur) { if !v.is_null() { let _ = catch_unwind(AssertUnwindSafe(|| drop(unsafe { Box::from_raw(v) }))); } }
/// À chaque image. 0 : il arrive, 1 : il est là, 2 : rompu (nx_visite_souci dit pourquoi).
#[no_mangle] pub extern "C" fn nx_visite_tour(v: *mut Visiteur) -> i32 { sur(v, 2, |v| {
    if let Some(a) = &mut v.attend { match a.try_recv() { Ok(Ok(d)) => { v.v = Some(Visite::ouvrir(&v.main, d)); v.attend = None; } Ok(Err(e)) => { v.souci = e; v.attend = None; } Err(tokio::sync::oneshot::error::TryRecvError::Closed) => { v.souci = "La liaison s'est arrêtée".into(); v.attend = None; } _ => {} } }
    if !v.souci.is_empty() { return 2; } let Some(x) = &mut v.v else { return 0 }; let r = catch_unwind(AssertUnwindSafe(|| { x.tour(); x.etat() })); match r { Ok(Etat::Charge) => 0, Ok(Etat::Prete) => 1, Ok(Etat::Rompue) => { v.souci = x.souci().into(); 2 } Err(_) => { v.souci = "Cet univers a envoyé quelque chose de faux".into(); 2 } } }) }
#[no_mangle] pub extern "C" fn nx_visite_souci(v: *mut Visiteur) -> *const c_char { sur(v, ptr::null(), |v| { v.texte = c(v.souci.clone()); v.texte.as_ptr() }) }
#[no_mangle] pub extern "C" fn nx_visite_avancement(v: *mut Visiteur) -> f32 { sur(v, 0.0, |v| v.v.as_ref().map_or(0.0, |v| v.avancement())) }
/// Change quand l'univers change de lieu : redessiner tout.
#[no_mangle] pub extern "C" fn nx_visite_lieu(v: *mut Visiteur) -> u32 { sur(v, 0, |v| v.v.as_ref().map_or(0, |v| v.lieux)) }
#[no_mangle] pub extern "C" fn nx_visite_nom(v: *mut Visiteur) -> *const c_char { sur(v, ptr::null(), |v| { v.texte = c(v.v.as_ref().and_then(|v| v.scene.as_ref()).map_or(String::new(), |s| s.nom.clone())); v.texte.as_ptr() }) }

#[repr(C)] #[derive(Clone, Default)] pub struct Infos { pub formes: u32, pub images: u32, pub sons: u32, pub jeu: u32, pub porte: [f64; 3], pub yaw: f64, pub haut: [f32; 3], pub horizon: [f32; 3], pub bas: [f32; 3], pub ciel_image: i32, pub ciel_tours: f32, pub ciel_milieu: f32, pub ciel_hauteur: f32, pub brume: [f32; 3], pub brume_debut: f32, pub brume_fin: f32, pub penombre: [f32; 3], pub hauteur: f32, pub marche: f32, pub course: f32 }
#[no_mangle] pub extern "C" fn nx_visite_infos(v: *mut Visiteur, r: *mut Infos) -> bool { sur(v, false, |v| { let Some(x) = &v.v else { return false }; let Some(s) = &x.scene else { return false }; let q = s.portes.iter().find(|p| p.id == v.porte).or(s.portes.first()); if let Some(q) = q { v.porte = q.id.clone(); } let k = &s.ciel;
    unsafe { *r = Infos { formes: x.formes.len() as u32, images: x.images.len() as u32, sons: x.sons.len() as u32, jeu: s.jeu as u32, porte: q.map_or(s.depart, |q| q.p), yaw: q.map_or(0.0, |q| (q.yaw + 180.0).rem_euclid(360.0)) /* une porte regarde celui qui arrive ; ici, le sens où l'on entre */, haut: k.haut, horizon: k.horizon, bas: k.bas, ciel_image: k.image, ciel_tours: k.tours, ciel_milieu: k.milieu, ciel_hauteur: k.hauteur, brume: s.brume, brume_debut: s.brume_debut, brume_fin: s.brume_fin, penombre: s.penombre, hauteur: s.reglages.hauteur as f32, marche: s.reglages.marche as f32, course: s.reglages.course as f32 }; } true }) }

#[repr(C)] pub struct CForme { pub morceaux: u32, pub niveaux: u32, pub seuils: *const f32, pub n_matieres: u32, pub matieres: *const Matiere, pub cases: u32, pub centre: [f32; 3], pub rayon: f32 }
#[repr(C)] pub struct CMaille { pub sommets: *const Sommet, pub n: u32, pub indices: *const u32, pub ni: u32, pub parts: *const Part, pub np: u32 }
#[repr(C)] pub struct CImage { pub l: u32, pub h: u32, pub rgba: *const u8, pub net: u32, pub bord: u32, pub n_suite: u32, pub periode: f32 }
#[repr(C)] pub struct CSon { pub hz: u32, pub n: u32, pub ondes: *const i16 }
#[no_mangle] pub extern "C" fn nx_forme(v: *mut Visiteur, i: u32, r: *mut CForme) -> bool { sur(v, false, |v| { let Some(f) = v.v.as_ref().and_then(|v| v.formes.get(i as usize)?.as_ref()) else { return false }; unsafe { *r = CForme { morceaux: f.morceaux.len() as u32, niveaux: f.seuils.len() as u32, seuils: f.seuils.as_ptr(), n_matieres: f.matieres.len() as u32, matieres: f.matieres.as_ptr(), cases: f.cases as u32, centre: f.centre, rayon: f.rayon }; } true }) }
#[no_mangle] pub extern "C" fn nx_maille(v: *mut Visiteur, i: u32, morceau: u32, niveau: u32, r: *mut CMaille) -> bool { sur(v, false, |v| { let Some(n) = v.v.as_ref().and_then(|v| v.formes.get(i as usize)?.as_ref()?.morceaux.get(morceau as usize)?.get(niveau as usize)) else { return false }; unsafe { *r = CMaille { sommets: n.sommets.as_ptr(), n: n.sommets.len() as u32, indices: n.indices.as_ptr(), ni: n.indices.len() as u32, parts: n.parts.as_ptr(), np: n.parts.len() as u32 }; } true }) }
#[no_mangle] pub extern "C" fn nx_image(v: *mut Visiteur, i: u32, r: *mut CImage) -> bool { sur(v, false, |v| { let Some(x) = &v.v else { return false }; let (Some(Some(m)), Some(s)) = (x.images.get(i as usize), &x.scene) else { return false }; let l = &s.images[i as usize].2; unsafe { *r = CImage { l: m.l, h: m.h, rgba: m.rgba.as_ptr(), net: l.net as u32, bord: l.bord as u32, n_suite: l.suite.len() as u32, periode: l.periode }; } true }) }
/// L'image qui remplace celle-ci à cette heure (une eau, une torche) ; elle-même si elle ne change pas.
#[no_mangle] pub extern "C" fn nx_image_en_ce_moment(v: *mut Visiteur, i: u32) -> u32 { sur(v, i, |v| { let Some(x) = &v.v else { return i }; let Some(s) = &x.scene else { return i }; let Some(q) = s.images.get(i as usize).filter(|q| !q.2.suite.is_empty()) else { return i }; let k = (x.heure() / q.2.periode as f64).rem_euclid(q.2.suite.len() as f64) as usize; s.images.iter().position(|y| y.0 == q.2.suite[k.min(q.2.suite.len() - 1)]).map_or(i, |k| k as u32) }) }
#[no_mangle] pub extern "C" fn nx_son(v: *mut Visiteur, i: u32, r: *mut CSon) -> bool { sur(v, false, |v| { let Some(s) = v.v.as_ref().and_then(|v| v.sons.get(i as usize)?.as_ref()) else { return false }; unsafe { *r = CSon { hz: s.hz, n: s.ondes.len() as u32, ondes: s.ondes.as_ptr() }; } true }) }

/// De quoi sont faites les faces d'un monde de blocs. Rien : ce n'en est pas un.
#[no_mangle] pub extern "C" fn nx_morceaux_matieres(v: *mut Visiteur, n: *mut u32) -> *const Matiere { unsafe { *n = 0; } sur(v, ptr::null(), |v| v.v.as_ref().and_then(|x| x.scene.as_ref()).map_or(ptr::null(), |s| rendre(&s.morceaux, n))) }
/// Les morceaux qui ont changé depuis l'appel d'avant : à refaire, ou à enlever si `nx_morceau` dit non.
#[no_mangle] pub extern "C" fn nx_morceaux(v: *mut Visiteur, n: *mut u32) -> *const u32 { unsafe { *n = 0; } sur(v, ptr::null(), |v| { let Some(x) = &mut v.v else { return ptr::null() }; v.neufs = std::mem::take(&mut x.morceaux.neufs); rendre(&v.neufs, n) }) }
#[no_mangle] pub extern "C" fn nx_morceau(v: *mut Visiteur, id: u32, r: *mut CMaille, origine: *mut f64) -> bool { sur(v, false, |v| { let Some(m) = v.v.as_ref().and_then(|x| x.morceaux.l.get(&id)) else { return false }; let q = &m.niveau; unsafe { for i in 0..3 { *origine.add(i) = m.origine[i] as f64; } *r = CMaille { sommets: q.sommets.as_ptr(), n: q.sommets.len() as u32, indices: q.indices.as_ptr(), ni: q.indices.len() as u32, parts: q.parts.as_ptr(), np: q.parts.len() as u32 }; } true }) }

/// Pour les essais : combien de morceaux, d'octets reçus, et ce que contient chacun (ses noms).
/// Ce qui bouge librement : (combien, messages, octets).
pub fn choses(v: *mut Visiteur) -> Option<(usize, usize, usize)> { let c = &unsafe { v.as_mut() }?.v.as_ref()?.choses; Some((c.combien(), c.recus, c.octets)) }
pub fn morceaux(v: *mut Visiteur) -> Option<(usize, usize, usize, HashMap<u32, (Vec<String>, usize)>)> { let v = unsafe { v.as_mut() }?.v.as_ref()?; let m = &v.morceaux; Some((m.l.len(), m.recus, m.octets, m.l.iter().map(|(k, x)| (*k, (x.noms.clone(), x.niveau.indices.len() / 6))).collect())) }
fn rendre<T>(l: &[T], n: *mut u32) -> *const T { unsafe { *n = l.len() as u32; } if l.is_empty() { ptr::null() } else { l.as_ptr() } }
/// Tout ce qui ne bouge jamais.
#[no_mangle] pub extern "C" fn nx_fixes(v: *mut Visiteur, n: *mut u32) -> *const Mobile { unsafe { *n = 0; } sur(v, ptr::null(), |v| { v.mobiles = v.v.as_ref().map_or(vec![], |v| v.fixes()); rendre(&v.mobiles, n) }) }
/// Ce qui bouge, à cette image. Les listes restent bonnes jusqu'à l'appel suivant de la même fonction (nx_fixes et nx_mobiles partagent la leur).
/// Une chose que l'univers nomme dans un jeu : où elle serait, sa taille. Celui qui l'a dit `nx_avoir` avant `nx_fixes` ; sinon la forme fournie reste.
#[repr(C)] pub struct Ressource { pub nom: [u8; 136], pub m: [f32; 12], pub taille: [f32; 3] }
#[no_mangle] pub extern "C" fn nx_ressources(v: *mut Visiteur, n: *mut u32) -> *const Ressource { unsafe { *n = 0; } sur(v, ptr::null(), |v| { v.ressources = v.v.as_ref().and_then(|v| v.scene.as_ref()).map_or(vec![], |s| s.instances.iter().filter(|i| !i.jeu.is_empty() && !i.jeu.starts_with('~')).map(|i| { let mut nom = [0; 136]; nom[..i.jeu.len().min(135)].copy_from_slice(&i.jeu.as_bytes()[..i.jeu.len().min(135)]); Ressource { nom, m: i.m, taille: i.jeu_taille } }).collect()); rendre(&v.ressources, n) }) }
#[no_mangle] pub extern "C" fn nx_avoir(v: *mut Visiteur, nom: *const c_char) { let s = texte(nom).to_string(); sur(v, (), |v| if let Some(x) = &mut v.v { x.avoir.insert(s); }) }
#[no_mangle] pub extern "C" fn nx_mobiles(v: *mut Visiteur, n: *mut u32) -> *const Mobile { unsafe { *n = 0; } sur(v, ptr::null(), |v| { v.mobiles = v.v.as_ref().map_or(vec![], |v| v.mobiles(v.heure())); rendre(&v.mobiles, n) }) }
#[no_mangle] pub extern "C" fn nx_dresses(v: *mut Visiteur, oeil: *const f64, n: *mut u32) -> *const Dresse { unsafe { *n = 0; } let o = unsafe { [*oeil, *oeil.add(1), *oeil.add(2)] }; sur(v, ptr::null(), |v| { v.dresses = v.v.as_mut().map_or(vec![], |v| { let t = v.heure(); v.dresses(o, t) }); rendre(&v.dresses, n) }) }
#[no_mangle] pub extern "C" fn nx_calques(v: *mut Visiteur, n: *mut u32) -> *const Calque { unsafe { *n = 0; } sur(v, ptr::null(), |v| { v.calques = v.v.as_ref().map_or(vec![], |v| v.calques()); rendre(&v.calques, n) }) }
#[no_mangle] pub extern "C" fn nx_bruits(v: *mut Visiteur, n: *mut u32) -> *const Bruit { unsafe { *n = 0; } sur(v, ptr::null(), |v| { v.bruits = v.v.as_mut().map_or(vec![], |v| v.bruits()); rendre(&v.bruits, n) }) }
/// Les lampes et leur force en ce moment.
#[no_mangle] pub extern "C" fn nx_lumieres(v: *mut Visiteur, n: *mut u32) -> *const Lumiere { unsafe { *n = 0; } sur(v, ptr::null(), |v| { v.lumieres = v.v.as_ref().and_then(|x| Some((x, x.scene.as_ref()?))).map_or(vec![], |(x, s)| s.lumieres.iter().cloned().map(|mut l| { if l.h != 0 { l.force *= x.horloges.vitesse(l.h as u16).clamp(0.0, 1.0) as f32; } l }).collect()); rendre(&v.lumieres, n) }) }
/// Les horloges rangées par numéro, à l'heure où l'on marche : ce que `cases` désigne.
#[no_mangle] pub extern "C" fn nx_horloges(v: *mut Visiteur, n: *mut u32) -> *const f32 { unsafe { *n = 0; } sur(v, ptr::null(), |v| { let Some(x) = &v.v else { return ptr::null() }; v.horloges.resize(x.horloges.max as usize + 1, 0.0); x.horloges.toutes(x.futur(), &mut v.horloges); rendre(&v.horloges, n) }) }
#[no_mangle] pub extern "C" fn nx_clair(v: *mut Visiteur) -> f32 { sur(v, 0.0, |v| v.v.as_ref().map_or(0.0, |v| v.clair())) }

#[no_mangle] pub extern "C" fn nx_entrer(v: *mut Visiteur, p: *const f64, elan: *const f64, lacet: f32) { let t = |q: *const f64| unsafe { [*q, *q.add(1), *q.add(2)] }; let (p, e) = (t(p), t(elan)); sur(v, (), |v| { let porte = v.porte.clone(); if let Some(x) = &mut v.v { x.entrer(Some(&porte), p, e, lacet); } }) }
#[no_mangle] pub extern "C" fn nx_sortir(v: *mut Visiteur) { sur(v, (), |v| if let Some(x) = &mut v.v { x.sortir(); }) }
/// avance, côté (à gauche) : −1 à 1. boutons : 1 saut, 2 course, 4 agir, 8 se servir. lacet : 0 vers +Z, en tournant vers −X.
#[no_mangle] pub extern "C" fn nx_marcher(v: *mut Visiteur, avance: f32, cote: f32, boutons: u8, lacet: f32) { sur(v, (), |v| if let Some(x) = &mut v.v { if avance.is_finite() && cote.is_finite() && lacet.is_finite() { x.marcher(avance, cote, boutons, lacet); } }) }
/// Un bouton touché entre deux images ; dans les quatre bits du haut, un choix de 1 à 12.
#[no_mangle] pub extern "C" fn nx_impulsion(v: *mut Visiteur, boutons: u8) { sur(v, (), |v| if let Some(x) = &mut v.v { x.impulsion(boutons); }) }
/// Nos pieds, et la hauteur de l'œil en quatrième.
#[no_mangle] pub extern "C" fn nx_pieds(v: *mut Visiteur, r: *mut f64) { sur(v, (), |v| if let Some(x) = &v.v { let p = x.pieds(); for i in 0..3 { unsafe { *r.add(i) = p[i]; } } unsafe { *r.add(3) = x.oeil(); } }) }
/// Vrai une fois quand l'univers veut qu'on regarde ailleurs.
#[no_mangle] pub extern "C" fn nx_regard(v: *mut Visiteur, lacet: *mut f32) -> bool { sur(v, false, |v| match v.v.as_mut().and_then(|x| x.regard.take()) { Some(l) => { unsafe { *lacet = l; } true } None => false }) }
/// Ce qu'on a devant soi : son texte, ou null. `agir` : s'en servir.
#[no_mangle] pub extern "C" fn nx_cible(v: *mut Visiteur, oeil: *const f64, regard: *const f64, agir: bool) -> *const c_char { let t = |q: *const f64| unsafe { [*q, *q.add(1), *q.add(2)] }; let (o, d) = (t(oeil), t(regard)); sur(v, ptr::null(), |v| { let Some(x) = &v.v else { return ptr::null() }; let Some(q) = x.cible(o, d).cloned() else { return ptr::null() }; if agir { x.agir(&q.id); } v.texte = c(q.texte); v.texte.as_ptr() }) }
/// Sa main dans un monde de blocs : 0 ouvrir, 1 casser, 2 poser. L'univers cherche lui-même ce qu'elle touche, et fait ce que l'hôte permet.
#[no_mangle] pub extern "C" fn nx_main(v: *mut Visiteur, regard: *const f64, quoi: u8) { let r = unsafe { [*regard, *regard.add(1), *regard.add(2)] }; let q = ["ouvrir", "casser", "poser"][quoi.min(2) as usize]; sur(v, (), |v| if let Some(x) = v.v.as_ref().filter(|x| x.scene.as_ref().is_some_and(|s| !s.morceaux.is_empty())) { x.dire(json!({"t": "main", "quoi": q, "regard": r})); }) }
/// Un menu envoyé par l'univers, une fois (JSON), ou null. nx_bouton y répond.
#[no_mangle] pub extern "C" fn nx_menu(v: *mut Visiteur) -> *const c_char { sur(v, ptr::null(), |v| { let Some(m) = v.v.as_mut().and_then(|x| x.menu.take()) else { return ptr::null() }; v.texte = c(m.to_string()); v.texte.as_ptr() }) }
#[no_mangle] pub extern "C" fn nx_bouton(v: *mut Visiteur, menu: *const c_char, bouton: *const c_char) { let (m, b) = (texte(menu), texte(bouton)); sur(v, (), |v| if let Some(x) = &v.v { x.dire(json!({"t": "geste", "menu": m, "bouton": b})); }) }
/// Les autres, ici : x, y, z, lacet, allure.
#[no_mangle] pub extern "C" fn nx_autres(v: *mut Visiteur, n: *mut u32) -> *const [f32; 5] { unsafe { *n = 0; } sur(v, ptr::null(), |v| { v.gens = v.v.as_ref().map_or(vec![], |x| x.autres().into_iter().map(|(p, l, a)| [p[0] as f32, p[1] as f32, p[2] as f32, l as f32, a as f32]).collect()); rendre(&v.gens, n) }) }
/// Pour les essais : aller-retour (ms), pas corrigés, pire correction (m).
#[no_mangle] pub extern "C" fn nx_mesures(v: *mut Visiteur, r: *mut f64) { sur(v, (), |v| if let Some(x) = &v.v { unsafe { *r = x.echo; *r.add(1) = x.corrections as f64; *r.add(2) = x.pire; } }) }
