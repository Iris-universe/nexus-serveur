//! Un univers en briques devient un univers du nexus : petites planètes, une gravité par face, et le compte des briques qui ne bouge jamais. docs/BRIQUES.md
mod grille; mod monde;
use std::path::PathBuf;

const AIDE: &str = "nexus-briques [options]
  --garde FICHIER    où garder les briques d'une fois à l'autre (sinon : l'univers renaît à chaque ouverture)
  --hote FICHIER     hote.js, avec univers.js à côté de lui (au départ : à côté de ce programme) ; il faut Node";

#[tokio::main] async fn main() {
    let mut a: Vec<String> = std::env::args().skip(1).collect(); if a.iter().any(|x| x == "--help" || x == "-h") { println!("{AIDE}\n{}", nexus_scene::hote::AIDE); return; } let v = |a: &[String], k: &str| a.iter().position(|x| x == k).and_then(|i| a.get(i + 1)).cloned();
    let hote = v(&a, "--hote").map(PathBuf::from).or_else(|| Some(std::env::current_exe().ok()?.with_file_name("hote.js"))).filter(|p| p.is_file()); let Some(hote) = hote else { eprintln!("Il manque hote.js, à poser à côté de ce programme avec univers.js"); std::process::exit(1) };
    let m = match monde::Monde::ouvrir(hote, v(&a, "--garde").map(PathBuf::from)) { Ok(m) => m, Err(e) => { eprintln!("{e}"); std::process::exit(1) } }; let (b, n, o) = m.mesures(); println!("{b} briques, {n} morceaux, {} Ko pour les six sens", o / 1024);
    if !a.iter().any(|x| x == "--sans-tic") { a.push("--sans-tic".into()); } nexus_scene::hote::heberger(Box::new(m), "briques", &a, None).await;
}
