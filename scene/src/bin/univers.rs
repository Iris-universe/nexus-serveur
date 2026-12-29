//! univers : héberger un monde 3D, en commencer un neuf, vérifier celui d'un autre. Aucun code à écrire pour un monde qu'on visite ; un programme à côté, dans n'importe quel langage, pour qu'il s'y passe quelque chose.
use nexus_scene::{hote, monde, programme, verifier};
use serde_json::Value;
use std::path::{Path, PathBuf};


const AIDE: &str = "univers MONDE.glb|DOSSIER   l'ouvre à tous, sous son nom
univers voir MONDE.glb|DOSSIER   ce qu'on en comprend (murs, porte, ce qui est laissé), sans l'ouvrir
univers neuf NOM                 un univers de départ, dans le dossier NOM
univers verifier ADRESSE         ce qui est bon et ce qui manque : 127.0.0.1:26500, ou l'invitation nexus-CLÉ…

Un dossier : monde.glb (ou monde.gltf), univers.json et, si on veut, un programme. Voir docs/KIT.md.";

fn ouvrir(q: &str) -> Result<(nexus_scene::serveur::Scene, monde::Bilan, Value, PathBuf), String> {
    let q = Path::new(q); let (d, f) = if q.is_dir() { let f = ["monde.glb", "monde.gltf"].iter().map(|n| q.join(n)).find(|f| f.is_file()).ok_or(format!("{} : il manque monde.glb", q.display()))?; (q.to_path_buf(), f) } else { (q.parent().unwrap_or(Path::new(".")).to_path_buf(), q.to_path_buf()) };
    let j = d.join("univers.json"); let plus: Value = if q.is_dir() && j.is_file() { serde_json::from_slice(&std::fs::read(&j).map_err(|e| e.to_string())?).map_err(|e| format!("univers.json : {e}"))? } else { Value::Null };
    let (mut s, b) = monde::lire(&f, &plus)?; programme::sons(&d, &mut s)?; Ok((s, b, plus, d))
}
fn dire(s: &nexus_scene::serveur::Scene, b: &monde::Bilan) {
    println!("« {} » : {} objets, {} triangles, {} images, {} formes", s.nom, b.objets, b.triangles, s.images.len(), s.formes.len()); println!("murs et sols : {} boîtes, au plus fin {:.2} m", b.boites, b.finesse);
    for p in &s.portes { println!("porte « {} » en {:.1} {:.1} {:.1}, tournée de {:.0}°{}", p.id, p.p[0], p.p[1], p.p[2], p.yaw, if b.porte_trouvee { "" } else { " (choisie toute seule : un objet vide nommé « porte » la déplace)" }); } for l in &b.laisses { println!("laissé : {l}"); }
}
#[tokio::main]
async fn main() {
    let a: Vec<String> = std::env::args().skip(1).collect(); let mal = |e: String| -> ! { eprintln!("{e}"); std::process::exit(1) };
    match (a.first().map(|x| x.as_str()), a.get(1)) {
        (None | Some("--help" | "-h" | "aide"), _) => println!("{AIDE}\n\nEn ouvrant :\n{}", hote::AIDE),
        (Some("neuf"), Some(n)) => { if let Err(e) = programme::neuf(n) { mal(e) } }
        (Some("voir"), Some(q)) => match ouvrir(q) { Ok((s, b, ..)) => dire(&s, &b), Err(e) => mal(e) },
        (Some("verifier"), Some(q)) => std::process::exit(verifier::verifier(q).await),
        (Some(q), _) => { let (s, b, plus, d) = match ouvrir(q) { Ok(x) => x, Err(e) => mal(e) }; dire(&s, &b); let id = hote::court(plus["id"].as_str().unwrap_or(&s.nom)); let u = match programme::Monde::new(s, &plus, &d) { Ok(u) => u, Err(e) => mal(e) }; hote::heberger(Box::new(u), &id, &a[1..], Some(include_str!("../../web/index.html"))).await }
    }
}
