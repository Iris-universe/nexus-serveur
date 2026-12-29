//! Un vrai logiciel derrière une porte : l'écran virtuel d'une seule application enfermée, en direct, à la souris et au clavier (docs/PLAT.md).
//! nexus-logiciel --bureau DOSSIER [--proprietaire VISITEUR] [--partage] [options de tous les univers]
//!   --bureau        ce que partage la boîte de l'application (logiciel.sh) : son image (Xvfb_screen0) et sa prise (x/X7)
//!   --proprietaire  le seul qui voit et touche ; sans ça, le premier à regarder le devient, gardé dans DOSSIER-proprietaire
//!   --partage       les autres voient aussi, sans toucher
//! L'application n'a ni réseau, ni fichiers d'ici, ni rien du vrai bureau : elle ne connaît que cet écran.
#[cfg(not(unix))]
fn main() { eprintln!("Il faut Linux : l'écran virtuel est celui de X11.") }
#[cfg(unix)]
#[path = "toile.rs"] #[allow(dead_code)]
mod toile;
#[cfg(unix)]
#[path = "bureau.rs"]
mod bureau;

#[cfg(unix)]
#[tokio::main]
async fn main() {
    use nexus_scene::{forme::*, hote, pas::{Boite, Corps, Reglages}, serveur::*}; use serde_json::{json, Value}; use std::collections::{BTreeMap, HashMap};
    /// Combien de points partent d'un coup : une image entière en plusieurs fois, plutôt qu'un tour qui traîne.
    const PAQUET: usize = 700_000;
    /// En mètres : la largeur de l'écran.
    const LARGE: f32 = 3.2;
    #[derive(Default)] struct Vu { version: u64, seq: u32, visiteur: String, dedans: bool, bas: Vec<Entree>, octets: u64, images: u32 }
    struct Logiciel { b: bureau::Bureau, nom: String, proprio: String, garde: std::path::PathBuf, partage: bool, vus: HashMap<u16, Vu>, bilan: std::time::Instant }
    impl Logiciel { fn a_lui(&self, q: u16) -> bool { self.vus.get(&q).is_some_and(|v| !v.visiteur.is_empty() && v.visiteur == self.proprio) } }
    impl Univers for Logiciel {
        fn scene(&self) -> Scene {
            let (l, h) = (LARGE, LARGE * self.b.h as f32 / self.b.l as f32); let mut formes: BTreeMap<String, Forme> = BTreeMap::new();
            // l'écran et sa lueur tout autour : une seule surface, donc jamais de bord ni de vide ; dessous, le même dans un sol qui reflète
            let mut f = Forme::new(vec![Matiere { nue: true, ..Matiere::new("ecran", 0.0, 1.0).image("ecran") }], |d, _| { let (x, y) = (60.0f32, 40.0f32); let bas = -SOL - h / 2.0; let u = |x: f32| x / l + 0.5; let v = |y: f32| 0.5 - y / h;
                d.carreau([[-x, bas, 0.0], [x, bas, 0.0], [x, y, 0.0], [-x, y, 0.0]], [0.0, 0.0, 1.0], [[u(-x), v(bas)], [u(x), v(bas)], [u(x), v(y)], [u(-x), v(y)]]); let m = 2.0 * bas;
                d.carreau([[-x, m - y, 0.0], [x, m - y, 0.0], [x, bas, 0.0], [-x, bas, 0.0]], [0.0, 0.0, 1.0], [[u(-x), v(y)], [u(x), v(y)], [u(x), v(bas)], [u(-x), v(bas)]]); });
            f.niveaux.truncate(1); for m in &mut f.niveaux[0].mailles { let n = m.c.len(); for c in &mut m.c[n / 2..] { c[3] = 90; } } formes.insert("ecran".into(), f);
            // l'image d'attente : un rideau, que ceux qui n'y ont pas droit gardent
            let mut t = toile::Toile::new(64, 36); for y in 0..36 { for x in 0..64 { t.p(x, y, toile::mele(toile::c(0x1c2736), toile::c(0x2b3b52), (y as f32 / 36.0) * 0.6 + 0.4 * (x as f32 / 64.0))); } } let images = BTreeMap::from([("ecran".to_string(), t.png())]);
            let milieu = SOL + h / 2.0; let mur = |a, b| Boite { a, b, h: 0, dir: [0.0; 3] };
            Scene { nom: self.nom.clone(), formes, images, reglages_images: BTreeMap::from([("ecran".to_string(), json!({"halo": true}))]).into_iter().collect(), boites: vec![mur([-3.0, -1.0, -0.5], [3.0, 0.0, 3.0])], voyageur: "", depart: [0.0, 0.05, 0.4], reglages: Reglages::default(),
                portes: vec![Porte { id: "ecran", p: [0.0, 0.0, 0.6], yaw: 180.0 }], commandes: json!([]),
                plat: Some(json!({"p": [0.0, milieu, 0.0], "axe": [1, 0, 0], "haut": h, "loin": 0, "epais": 0, "duree": 0.8, "portes": {"ecran": {"passe": "grandir"}}, "ecran": {"image": "ecran", "l": self.b.l, "h": self.b.h, "large": l, "haut": h}})),
                decor: json!({"instances": [{"f": "ecran", "p": [0.0, milieu, 0.0]}], "horloges": [[1, 1.0]], "ciel": {"haut": [0.02, 0.03, 0.05], "horizon": [0.03, 0.04, 0.06], "bas": [0.01, 0.015, 0.02]}, "brouillard": {"couleur": [0.02, 0.03, 0.05], "debut": 500, "fin": 600}}), ..Default::default() }
        }
        fn tour(&mut self, _: f64, _: &mut Envoi) { if self.vus.keys().any(|q| self.partage || self.a_lui(*q)) { self.b.regarder(); }
            if self.bilan.elapsed().as_secs() >= 10 { self.bilan = std::time::Instant::now(); for (q, v) in &mut self.vus { if v.images > 0 { println!("visiteur {q} : {} images et {} Ko en 10 s, lecture de l'écran {:.1} ms", v.images, v.octets / 1024, self.b.ms); } v.images = 0; v.octets = 0; } } }
        fn arrive(&mut self, qui: u16, visiteur: &str, _: &str) { if self.proprio.is_empty() && visiteur.len() == 64 { self.proprio = visiteur.into(); if let Err(e) = std::fs::write(&self.garde, visiteur) { eprintln!("propriétaire pas gardé : {e}"); } println!("cet écran a trouvé son propriétaire"); } self.vus.insert(qui, Vu { visiteur: visiteur.into(), ..Default::default() }); }
        fn parti(&mut self, qui: u16) { self.lacher(qui); self.vus.remove(&qui); }
        fn entre(&mut self, qui: u16, _: &mut Corps, _: f32, _: f64, _: &mut Envoi) { if let Some(v) = self.vus.get_mut(&qui) { v.dedans = true; } }
        fn sort(&mut self, qui: u16, _: f64, _: &mut Envoi) { self.lacher(qui); if let Some(v) = self.vus.get_mut(&qui) { v.dedans = false; } }
        fn entrer(&self, _: &str) -> &'static [&'static str] { &["simple", "tablette"] }
        fn faille(&self, _: u16, _: &Corps) -> bool { false }
        fn entree(&mut self, qui: u16, l: &[Entree]) {
            if !self.a_lui(qui) { return; } let Some(v) = self.vus.get_mut(&qui) else { return }; if !v.dedans { return; }
            for e in l { match *e { Entree::Bouton(_, true) | Entree::Touche(_, true) => { if v.bas.len() < 32 && !v.bas.contains(e) { v.bas.push(*e); } } Entree::Bouton(b, false) => v.bas.retain(|x| *x != Entree::Bouton(b, true)), Entree::Touche(s, false) => v.bas.retain(|x| *x != Entree::Touche(s, true)), _ => {} } self.b.jouer(e); } self.b.envoyer();
        }
        fn ecran(&mut self, qui: u16, vu: u32) -> Option<Vec<u8>> {
            if !self.partage && !self.a_lui(qui) { return None; } let v = self.vus.get_mut(&qui)?; if v.seq.wrapping_sub(vu) >= 2 { return None; }
            let (m, version) = self.b.changes(v.version, PAQUET)?; v.version = version; v.seq += 1; v.images += 1; let mut b = vec![6u8]; b.extend(v.seq.to_le_bytes()); b.extend(m); v.octets += b.len() as u64; Some(b)
        }
        fn geste(&mut self, _: u16, _: &Corps, _: f64, _: &Value, _: &mut Envoi) {}
        fn etat(&self, _: f64) -> Vec<Value> { vec![] }
        fn vitesse(&self, _: u16) -> f64 { 1.0 }
    }
    impl Logiciel { /** Il s'en va : rien ne reste enfoncé derrière lui. */ fn lacher(&mut self, qui: u16) { if let Some(v) = self.vus.get_mut(&qui) { for e in std::mem::take(&mut v.bas) { self.b.jouer(&match e { Entree::Bouton(b, _) => Entree::Bouton(b, false), Entree::Touche(s, _) => Entree::Touche(s, false), x => x }); } self.b.envoyer(); } } }
    /// Le bas de l'écran, au-dessus du sol.
    const SOL: f32 = 0.55;
    let a: Vec<String> = std::env::args().skip(1).collect(); let v = |n: &str| a.windows(2).find(|w| w[0] == n).map(|w| w[1].clone()); let Some(d) = v("--bureau") else { eprintln!("il manque --bureau DOSSIER (voir jeux/plat/logiciel.sh)"); std::process::exit(2) };
    let b = match bureau::Bureau::ouvrir(std::path::Path::new(&d)) { Ok(b) => b, Err(e) => { eprintln!("l'écran de l'application ne s'ouvre pas : {e}"); std::process::exit(1) } }; println!("écran {}x{}", b.l, b.h);
    let garde = std::path::PathBuf::from(format!("{}-proprietaire", d.trim_end_matches('/'))); let proprio = v("--proprietaire").or_else(|| std::fs::read_to_string(&garde).ok()).unwrap_or_default().trim().to_string();
    let u = Logiciel { b, nom: v("--titre").unwrap_or("Un logiciel".into()), proprio, garde, partage: a.iter().any(|x| x == "--partage"), vus: HashMap::new(), bilan: std::time::Instant::now() };
    hote::heberger(Box::new(u), "logiciel", &a, None).await
}
