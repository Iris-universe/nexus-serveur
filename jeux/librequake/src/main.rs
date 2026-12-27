//! Un jeu derrière une porte, en vraie 3D : les niveaux de LibreQuake (licence BSD), joués par un moteur à part (moteur/, GPL), montrés par le format de scène du nexus.
mod jeu; mod lus; mod moteur; mod niveau;

#[tokio::main]
async fn main() {
    let a: Vec<String> = std::env::args().collect(); let v = |k: &str| a.iter().position(|x| x == k).and_then(|i| a.get(i + 1)).cloned();
    if a.iter().any(|x| x == "--help" || x == "-h") { println!("librequake [--prets DOSSIER] [--parties DOSSIER] [--difficulte 0-3] [--carte NOM] [--cartes NOM,NOM…|toutes]\n  --prets : pont et id1/ (moteur/preparer.sh) ; --triche N : pour les essais (1 tout avoir, 2 ne rien craindre), --depart x,y,z,angle\n  Trois portes : « seul » (sa partie, retrouvée à chaque visite), « ensemble » (jusqu'à quatre contre les monstres), « duel » (les uns contre les autres).\n{}", nexus_scene::hote::AIDE); return; }
    let ici = std::env::var("HOME").unwrap_or_default(); let a_cote = std::env::current_exe().ok().and_then(|e| e.parent().map(|d| d.to_path_buf())).filter(|d| d.join("id1").is_dir()).map(|d| d.to_string_lossy().into_owned()); let prets = v("--prets").or(a_cote).unwrap_or(format!("{ici}/.cache/nexus-librequake/pret")); let t = std::time::Instant::now();
    let p = match lus::Paquets::ouvrir(&[format!("{prets}/id1/pak0.pak"), format!("{prets}/id1/pak1.pak")]) { Ok(p) => p, Err(e) => { eprintln!("{prets}/id1 : {e} (lancer moteur/preparer.sh)"); std::process::exit(1) } };
    let o = jeu::Options { prets, parties: v("--parties").unwrap_or_else(|| if cfg!(windows) { nexus_scene::hote::dossier("librequake").join("parties").to_string_lossy().into_owned() } else { format!("{ici}/.local/share/nexus-librequake") }), difficulte: v("--difficulte").and_then(|x| x.parse().ok()).unwrap_or(1).min(3), carte: v("--carte").unwrap_or("lq_e0m1".into()), cartes: v("--cartes").unwrap_or_default(), triche: v("--triche").and_then(|x| x.parse().ok()).unwrap_or(0), depart: v("--depart").and_then(|x| x.split(',').map(|k| k.parse().ok()).collect::<Option<Vec<f32>>>()?.try_into().ok()) };
    let j = match jeu::Jeu::new(o, &p) { Ok(j) => j, Err(e) => { eprintln!("{e}"); std::process::exit(1) } };
    println!("{} niveaux lus en {} ms, porte {}", j.combien(), t.elapsed().as_millis(), j.porte()); drop(p);
    nexus_scene::hote::heberger(Box::new(j), "librequake", &a[1..], None).await;
}
