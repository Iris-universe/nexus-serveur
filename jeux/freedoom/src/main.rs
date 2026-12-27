//! Un jeu derrière une porte : les niveaux de Freedoom (licence BSD), joués par un moteur à part (moteur/, GPL), montrés par le format de scène du nexus.
mod bete; mod jeu; mod moteur; mod niveau; mod wad;

#[tokio::main]
async fn main() {
    let a: Vec<String> = std::env::args().collect(); let v = |k: &str| a.iter().position(|x| x == k).and_then(|i| a.get(i + 1)).cloned();
    if a.iter().any(|x| x == "--help" || x == "-h") { println!("freedoom [--prets DOSSIER] [--parties DOSSIER] [--difficulte 0-4] [--carte 1-9] [--couloir 1-9]\n  --prets : pont et freedoom1.wad (moteur/preparer.sh) ; --triche N : pour les essais (1 tout avoir, 2 ne rien craindre)\n  Deux portes : « seul » (sa partie, retrouvée à chaque visite) et « ensemble » (jusqu'à quatre).\n  Un couloir : entrer par « couloir », finir le niveau --couloir (1), ressortir par « sortie » (docs/COULOIR.md).\n{}", nexus_scene::hote::AIDE); return; }
    let ici = std::env::var("HOME").unwrap_or_default(); let a_cote = std::env::current_exe().ok().and_then(|e| e.parent().map(|d| d.to_path_buf())).filter(|d| d.join("freedoom1.wad").is_file()).map(|d| d.to_string_lossy().into_owned()); let prets = v("--prets").or(a_cote).unwrap_or(format!("{ici}/.cache/nexus-jeu/pret")); let wad = format!("{prets}/freedoom1.wad"); let t = std::time::Instant::now();
    let w = match wad::Wad::ouvrir(&wad) { Ok(w) => w, Err(e) => { eprintln!("{wad} : {e} (lancer moteur/preparer.sh)"); std::process::exit(1) } };
    let j = match jeu::Jeu::new(jeu::Options { pont: format!("{prets}/pont{}", std::env::consts::EXE_SUFFIX), wad, parties: v("--parties").unwrap_or_else(|| if cfg!(windows) { nexus_scene::hote::dossier("freedoom").join("parties").to_string_lossy().into_owned() } else { format!("{ici}/.local/share/nexus-freedoom") }), difficulte: v("--difficulte").and_then(|x| x.parse().ok()).unwrap_or(2), carte: v("--carte").and_then(|x| x.parse().ok()).unwrap_or(1).clamp(1, 9), couloir: v("--couloir").and_then(|x| x.parse().ok()).unwrap_or(1).clamp(1, 9), triche: v("--triche").and_then(|x| x.parse().ok()).unwrap_or(0) }, &w) { Ok(j) => j, Err(e) => { eprintln!("{e}"); std::process::exit(1) } };
    println!("neuf niveaux lus en {} ms", t.elapsed().as_millis()); drop(w);
    nexus_scene::hote::heberger(Box::new(j), "freedoom", &a[1..], None).await;
}
