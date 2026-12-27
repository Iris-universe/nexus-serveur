//! Un jeu derrière une porte : les niveaux de Freedoom (licence BSD), joués par un moteur à part (moteur/, GPL), montrés par le format de scène du nexus.
mod jeu; mod moteur; mod niveau; mod wad;
use nexus_scene::serveur;
use std::collections::HashMap;

#[tokio::main]
async fn main() {
    let a: Vec<String> = std::env::args().collect(); let v = |k: &str| a.iter().position(|x| x == k).and_then(|i| a.get(i + 1)).cloned();
    if a.iter().any(|x| x == "--help" || x == "-h") { println!("freedoom [--ecoute 127.0.0.1:26500] [--prets DOSSIER] [--parties DOSSIER] [--difficulte 0-4] [--carte 1-9] [--couloir 1-9] [--voisin ID=CLÉ] [--lien nexus-lien --cle FICHIER] [--adresse HÔTE:PORT]\n  --prets : pont et freedoom1.wad (moteur/preparer.sh) ; --triche N : pour les essais (1 tout avoir, 2 ne rien craindre)\n  Deux portes : « seul » (sa partie, retrouvée à chaque visite) et « ensemble » (jusqu'à quatre).\n  Un couloir : entrer par « couloir », finir le niveau --couloir (1), ressortir par « sortie » (docs/COULOIR.md)."); return; }
    let ici = std::env::var("HOME").unwrap_or_default(); let prets = v("--prets").unwrap_or(format!("{ici}/.cache/nexus-jeu/pret")); let wad = format!("{prets}/freedoom1.wad"); let t = std::time::Instant::now();
    let w = match wad::Wad::ouvrir(&wad) { Ok(w) => w, Err(e) => { eprintln!("{wad} : {e} (lancer moteur/preparer.sh)"); std::process::exit(1) } };
    let j = match jeu::Jeu::new(jeu::Options { pont: format!("{prets}/pont"), wad, parties: v("--parties").unwrap_or(format!("{ici}/.local/share/nexus-freedoom")), difficulte: v("--difficulte").and_then(|x| x.parse().ok()).unwrap_or(2), carte: v("--carte").and_then(|x| x.parse().ok()).unwrap_or(1).clamp(1, 9), couloir: v("--couloir").and_then(|x| x.parse().ok()).unwrap_or(1).clamp(1, 9), triche: v("--triche").and_then(|x| x.parse().ok()).unwrap_or(0) }, &w) { Ok(j) => j, Err(e) => { eprintln!("{e}"); std::process::exit(1) } };
    println!("neuf niveaux lus en {} ms", t.elapsed().as_millis()); drop(w);
    let voisins: HashMap<String, String> = a.windows(2).filter(|x| x[0] == "--voisin").filter_map(|x| x[1].split_once('=').map(|(a, b)| (a.to_string(), b.to_string()))).collect();
    let r = serveur::servir(Box::new(j), serveur::Options { id: v("--id").unwrap_or("freedoom".into()), ecoute: v("--ecoute").unwrap_or("127.0.0.1:26500".into()), adresse: v("--adresse").unwrap_or_default(), voisins, lien: v("--lien").zip(v("--cle")), page: None }).await;
    if let Err(e) = r { eprintln!("{e}"); std::process::exit(1); }
}
