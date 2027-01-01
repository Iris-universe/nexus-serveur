//! Les ploxions du xerboxion qui sont un lieu, chacun derrière sa porte (docs/LIEUX.md). Ici, aucun n'a de nom : tout vient des fiches de `outils/lieux/relever.cjs`, une par ploxion.
//! La page fait le décor, chez chaque joueur ; cet univers ne tient que les gens, les murs et les portes.
use nexus_scene::{monde, pas::{Boite, Corps, Reglages}, serveur::{Envoi, Porte, Scene, Univers}, tic::Etre};
use serde_json::{json, Value};
use std::{collections::{BTreeMap, HashMap}, path::Path};

/// Un lieu, en mètres d'ici. `arrivee` : les pieds ; `vers` : où l'on regarde (unitaire, à plat).
struct Lieu { id: &'static str, nom: String, echelle: f64, arrivee: [f64; 3], vers: [f64; 2], vol: bool, boites: Vec<Boite> }
const LARGE: f64 = 0.35;
fn n3(v: &Value) -> Option<[f64; 3]> { let a = v.as_array()?; if a.len() != 3 { return None; } let mut r = [0.0; 3]; for i in 0..3 { r[i] = a[i].as_f64().filter(|x| x.is_finite() && x.abs() < 1e6)?; } Some(r) }
fn n6(v: &Value) -> Option<[f64; 6]> { let a = v.as_array()?; if a.len() != 6 { return None; } let (p, q) = (n3(&json!(a[..3]))?, n3(&json!(a[3..]))?); Some([p[0], p[1], p[2], q[0], q[1], q[2]]) }
fn mur(a: [f64; 3], b: [f64; 3]) -> Boite { Boite { a, b, h: 0, dir: [0.0; 3] } }

impl Lieu {
    /// Une fiche → un lieu. Ce que la déclaration ne dit pas se lit dans le monde : la caméra, le sol, l'étendue.
    fn lire(f: &Value) -> Result<Lieu, String> {
        let id = f["id"].as_str().filter(|s| !s.is_empty() && s.len() <= 64 && s.bytes().all(|c| c.is_ascii_lowercase() || c.is_ascii_digit() || c == b'-')).ok_or("pas d'id")?; if let Some(m) = f["non"].as_str() { return Err(m.into()); }
        let d = &f["declaration"]; let e = d["echelle"].as_f64().unwrap_or(1.0); if !(0.001..=1000.0).contains(&e) { return Err("echelle".into()); } let z = d["haut"] == "z";
        // de la page à ici : mètres, y vers le haut
        let pt = |p: [f64; 3]| { let p = if z { [p[0], p[2], -p[1]] } else { p }; [p[0] / e, p[1] / e, p[2] / e] };
        let bo = |b: [f64; 6]| { let (p, q) = (pt([b[0], b[1], b[2]]), pt([b[3], b[4], b[5]])); mur([p[0].min(q[0]), p[1].min(q[1]), p[2].min(q[2])], [p[0].max(q[0]), p[1].max(q[1]), p[2].max(q[2])]) };
        let camera = n3(&f["camera"]["pos"]).ok_or("pas de caméra")?; let tout = n6(&f["contenu"]).ok_or("pas de monde")?; let cam = pt(camera); let t = bo(tout);
        let rayon = d["rayon"].as_f64().unwrap_or(60.0).clamp(2.0, 2000.0); let voulu = n3(&d["arrivee"]).map(pt);
        let mut boites: Vec<Boite> = if d["murs"] == json!(false) { vec![] } else { f["boites"].as_array().into_iter().flatten().filter_map(n6).map(bo).filter(|b| (0..3).all(|i| b.b[i] - b.a[i] < 1e5)).take(20_000).collect() };
        // un plan n'a pas d'épaisseur : de quoi ne pas passer au travers
        for b in &mut boites { for i in 0..3 { if b.b[i] - b.a[i] < 0.1 { if i == 1 { b.a[1] = b.b[1] - 0.1 } else { let m = (b.a[i] + b.b[i]) / 2.0; b.a[i] = m - 0.05; b.b[i] = m + 0.05; } } } }
        let sol = d["sol"].as_f64().map(|y| y / e).unwrap_or(t.a[1].max(cam[1] - 60.0)); let p0 = voulu.unwrap_or(cam);
        let lim = n6(&d["bornes"]).map(bo).unwrap_or_else(|| { let r = rayon / e; let c = |i: usize| (t.a[i].max(p0[i] - r).min(p0[i] - 2.0), t.b[i].min(p0[i] + r).max(p0[i] + 2.0)); let ((xa, xb), (za, zb)) = (c(0), c(2)); mur([xa, sol, za], [xb, t.b[1].max(p0[1]) + 4.0, zb]) });
        // les pieds sur ce qu'il y a dessous : le plus haut appui sous le point voulu
        let sous = |p: [f64; 3]| boites.iter().filter(|b| p[0] + LARGE > b.a[0] && p[0] - LARGE < b.b[0] && p[2] + LARGE > b.a[2] && p[2] - LARGE < b.b[2] && b.b[1] <= p[1] + 0.6).map(|b| b.b[1]).fold(sol, f64::max);
        let arrivee = [p0[0], sous(p0), p0[2]]; if boites.iter().any(|b| { let p = arrivee; p[0] + LARGE > b.a[0] && p[0] - LARGE < b.b[0] && p[2] + LARGE > b.a[2] && p[2] - LARGE < b.b[2] && p[1] + 1.8 > b.a[1] && p[1] + 0.01 < b.b[1] }) { return Err(format!("on arriverait dans un mur, en {p0:?} : préciser « arrivee »")); }
        let g = n3(&d["regard"]).map(pt).map(|r| [r[0] - arrivee[0], r[2] - arrivee[2]]).or_else(|| n3(&f["camera"]["dir"]).map(|v| if z { [v[0], -v[1]] } else { [v[0], v[2]] })).filter(|v| v[0].hypot(v[1]) > 1e-4).unwrap_or([0.0, -1.0]); let l = g[0].hypot(g[1]);
        let (a, b) = (lim.a, lim.b); boites.push(mur([a[0] - 2.0, sol - 2.0, a[2] - 2.0], [b[0] + 2.0, sol, b[2] + 2.0])); boites.push(mur([a[0] - 2.0, b[1], a[2] - 2.0], [b[0] + 2.0, b[1] + 2.0, b[2] + 2.0]));
        for i in [0, 2] { for s in [false, true] { let (mut p, mut q) = ([a[0] - 2.0, sol - 2.0, a[2] - 2.0], [b[0] + 2.0, b[1] + 2.0, b[2] + 2.0]); if s { p[i] = b[i] } else { q[i] = a[i] } boites.push(mur(p, q)); } }
        Ok(Lieu { id: Box::leak(id.to_string().into_boxed_str()), nom: d["nom"].as_str().or(f["nom"].as_str()).unwrap_or(id).chars().take(40).collect(), echelle: e, arrivee, vers: [g[0] / l, g[1] / l], vol: d["vol"] == json!(true), boites })
    }
    fn scene(&self) -> Scene {
        let lacet = (-self.vers[0]).atan2(self.vers[1]).to_degrees(); let porte = Porte { id: self.id, p: self.arrivee, yaw: (lacet + 180.0).rem_euclid(360.0) };
        Scene { nom: self.nom.clone(), formes: BTreeMap::from([("voyageur".to_string(), monde::voyageur())]), decor: json!({"instances": [], "lumieres": [{"genre": "soleil", "dir": [-0.4, -0.7, -0.5], "couleur": [1.0, 0.97, 0.95], "force": 1.6}], "ciel": {"haut": [0.3, 0.3, 0.36], "horizon": [0.3, 0.3, 0.34], "bas": [0.15, 0.15, 0.17]}, "brouillard": {"couleur": [0.0, 0.0, 0.0], "debut": 900.0, "fin": 1000.0}}),
            boites: self.boites.clone(), reglages: if self.vol { Reglages { marche: 4.5, course: 10.0, accel_sol: 34.0, accel_air: 34.0, gravite: 0.0, vol: true, ..Default::default() } } else { Reglages::default() }, depart: self.arrivee, portes: vec![porte], voyageur: "voyageur", commandes: json!([]), page: json!({"id": format!("px/{}", self.id), "etage": 0, "echelle": self.echelle}), tic: Etre { accueille: false, ..Default::default() }, ..Default::default() }
    }
}
/// Toutes les fiches d'un dossier. `prepares` : aussi ceux dont l'auteur n'a pas encore ouvert la porte.
fn lire(dossier: &Path, prepares: bool) -> Vec<Lieu> {
    let mut f: Vec<_> = std::fs::read_dir(dossier).into_iter().flatten().flatten().map(|e| e.path()).filter(|p| p.extension().is_some_and(|e| e == "json")).collect(); f.sort(); let mut l = vec![];
    for p in f { let Some(v) = std::fs::read(&p).ok().and_then(|b| serde_json::from_slice::<Value>(&b).ok()) else { println!("{} : illisible", p.display()); continue }; let id = v["id"].as_str().unwrap_or("?").to_string(); if v["declare"] != json!(true) && !prepares { println!("{id} : son auteur ne l'a pas ouvert"); continue; }
        match Lieu::lire(&v) { Ok(x) => { println!("{id} : « {} », {} murs, arrivée {:.1?}, 1 m = {} de chez lui", x.nom, x.boites.len(), x.arrivee, x.echelle); l.push(x) } Err(e) => println!("{id} : {e}") } } l
}
struct Ploxions { l: Vec<Lieu>, ou: HashMap<u16, usize> }
impl Ploxions { fn vise(&self, porte: &str) -> usize { self.l.iter().position(|x| x.id == porte).unwrap_or(0) } }
impl Univers for Ploxions {
    fn lieux(&self) -> usize { self.l.len() }
    fn separes(&self) -> bool { true }
    fn scene(&self) -> Scene { self.l[0].scene() }
    fn scene_de(&mut self, n: usize) -> Scene { self.l[n].scene() }
    fn nom_porte(&self, porte: &str) -> Option<String> { Some(self.l[self.vise(porte)].nom.clone()) }
    fn tour(&mut self, _: f64, _: &mut Envoi) {}
    fn etat(&self, _: f64) -> Vec<Value> { vec![] }
    fn vitesse(&self, _: u16) -> f64 { 0.0 }
    fn geste(&mut self, _: u16, _: &Corps, _: f64, _: &Value, _: &mut Envoi) {}
    fn arrive(&mut self, qui: u16, _: &str, porte: &str) { let n = self.vise(porte); self.ou.insert(qui, n); }
    fn parti(&mut self, qui: u16) { self.ou.remove(&qui); }
    fn lieu(&self, qui: u16) -> usize { self.ou.get(&qui).copied().unwrap_or(0) }
}

#[tokio::main]
async fn main() {
    let mut a: Vec<String> = std::env::args().skip(1).collect(); if a.is_empty() || a.iter().any(|x| x == "--help" || x == "-h") { println!("lieux --fiches DOSSIER [--prepares] : les ploxions qui sont un lieu (docs/LIEUX.md)\n  --prepares         aussi ceux que leur auteur n'a pas encore ouverts : sur cette machine seulement\n{}", nexus_scene::hote::AIDE); return; }
    let d = a.iter().position(|x| x == "--fiches").and_then(|i| a.get(i + 1)).cloned().unwrap_or(".".into()); let p = a.iter().position(|x| x == "--prepares").map(|i| a.remove(i)).is_some();
    let l = lire(Path::new(&d), p); if l.is_empty() { eprintln!("aucun lieu ouvert dans {d}"); std::process::exit(2); } if p && !a.iter().any(|x| x == "--seul" || x == "--ecoute") { a.push("--seul".into()); }
    if p && a.iter().any(|x| x == "--lien" || x == "--joindre") { eprintln!("--prepares ne s'annonce à personne : ni --lien ni --joindre"); std::process::exit(2); }
    if !a.iter().any(|x| x == "--nom") { a.extend(["--nom".into(), "Les ploxions".into()]); } nexus_scene::hote::heberger(Box::new(Ploxions { l, ou: HashMap::new() }), "ploxions", &a, None).await
}

#[cfg(test)] mod essais { use super::*; use nexus_scene::pas::{self, Commande};
    fn fiche(d: Value) -> Value { json!({"id": "essai", "declaration": d, "contenu": [-10, 0, -10, 10, 5, 10], "camera": {"pos": [0, 3, 8], "dir": [0, -0.2, -0.98]}, "boites": [[-1, 0, -1, 1, 2, 1], [-10, 0, -10, 10, 0, 10]]}) }
    /// La plus courte des déclarations suffit : debout sous sa caméra, face à ce qu'elle regarde.
    #[test] fn une_ligne_suffit() { let l = Lieu::lire(&fiche(json!({"v": 1}))).unwrap(); assert_eq!(l.arrivee, [0.0, 0.0, 8.0]); assert!(l.vers[1] < -0.99); let s = l.scene(); assert!((s.portes[0].yaw - 0.0).abs() < 1e-6 || (s.portes[0].yaw - 360.0).abs() < 1e-6, "{}", s.portes[0].yaw); assert_eq!(s.page["id"], "px/essai"); }
    /// Le cube du milieu arrête, les bords aussi, et on ne tombe jamais.
    #[test] fn on_s_y_cogne() { let l = Lieu::lire(&fiche(json!({"v": 1}))).unwrap(); let s = l.scene(); for a in 0..16 { let mut c = Corps { p: l.arrivee, ..Default::default() }; for i in 0..1200 { pas::pas(&mut c, &Commande { avance: 127, lacet: a as f32 * 0.3927 + (i / 300) as f32, boutons: pas::COURSE, ..Default::default() }, &s.reglages, &s.boites, &|_| 0.0); assert!(c.p[1] > -0.01 && c.p[0].abs() < 10.1 && c.p[2].abs() < 10.1 && !(c.p[0].abs() < 1.2 && c.p[2].abs() < 1.2 && c.p[1] < 1.9), "{:?}", c.p); } } }
    /// Un monde où z monte, à une autre échelle, se retrouve debout et en mètres.
    #[test] fn z_en_haut() { let mut f = fiche(json!({"haut": "z", "echelle": 2, "arrivee": [4, 6, 0], "regard": [4, 20, 0]})); f["contenu"] = json!([-10, -10, 0, 10, 10, 5]); f["boites"] = json!([]); let l = Lieu::lire(&f).unwrap(); assert_eq!(l.arrivee, [2.0, 0.0, -3.0]); assert!(l.vers[1] < -0.99, "{:?}", l.vers); }
    #[test] fn refus() { let mut f = fiche(json!({"arrivee": [0, 0.5, 0]})); assert!(Lieu::lire(&f).is_err(), "dans le cube"); f["id"] = json!("../x"); assert!(Lieu::lire(&f).is_err()); f = fiche(json!({"echelle": 0})); assert!(Lieu::lire(&f).is_err()); }
    /// Toutes les vraies fiches : on y marche au hasard sans tomber ni entrer dans un mur.
    #[test] fn vraies_fiches() { let Ok(d) = std::env::var("FICHES") else { return }; let l = lire(Path::new(&d), true); assert!(!l.is_empty()); let mut a = 7u64; for x in &l { let s = x.scene(); let mut c = Corps { p: x.arrivee, ..Default::default() }; let (mut k, mut loin) = (Commande { avance: 127, ..Default::default() }, 0.0f64); for i in 0..60 * 120 { if i % 70 == 0 { a ^= a << 13; a ^= a >> 7; a ^= a << 17; k.lacet = (a % 628) as f32 / 100.0; k.boutons = if a & 1024 > 0 { pas::SAUT } else { 0 } | pas::COURSE; } pas::pas(&mut c, &k, &s.reglages, &s.boites, &|_| 0.0); loin = loin.max((c.p[0] - x.arrivee[0]).hypot(c.p[2] - x.arrivee[2])); let b = s.boites.iter().find(|b| (0..3).all(|i| c.p[i] + [0.28, 1.78, 0.28][i] > b.a[i] && c.p[i] + [-0.28, 0.02, -0.28][i] < b.b[i])); assert!(b.is_none(), "{} : dans {b:?} en {:?}", x.id, c.p); } println!("{} : au plus loin {loin:.0} m", x.id); assert!(loin > 3.0); } }
}
