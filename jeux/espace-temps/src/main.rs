//! L'espace-temps du xerboxion en univers du nexus : derrière chaque porte, un lieu ET une date (docs/ESPACE-TEMPS.md).
mod faces; mod forme; mod lieux; mod marche; mod monde; mod univers;

#[tokio::main]
async fn main() {
    let a: Vec<String> = std::env::args().collect(); if a.iter().any(|x| x == "--help" || x == "-h") { println!("nexus-espace-temps [--donnees DOSSIER] [--sonde]\n  --donnees : les lieux du ploxion (notre-dame.b4, vol3.b4, socle/*.s4) ; --sonde : les cuire, dire ce qu'ils pèsent, et finir\n  et les options de tout univers : --seul, --ecoute, --voisin, --joindre, --lien, --cle"); return; }
    let d = a.iter().position(|x| x == "--donnees").and_then(|i| a.get(i + 1)).cloned().or(std::env::current_exe().ok().and_then(|e| Some(e.parent()?.join("donnees"))).filter(|d| d.is_dir()).map(|d| d.to_string_lossy().into_owned())).unwrap_or("/srv/espace-temps/data".into());
    let t = std::time::Instant::now(); let l = match lieux::tous(std::path::Path::new(&d)) { Ok(l) => l, Err(e) => { eprintln!("{e}"); std::process::exit(1) } }; for x in &l { println!("{}", x.bilan); } println!("cuits en {} ms", t.elapsed().as_millis());
    if a.iter().any(|x| x == "--sonde") { return; } let mut o = a[1..].to_vec(); if !o.iter().any(|x| x == "--nom") { o.extend(["--nom".into(), "L'espace-temps".into()]); } nexus_scene::hote::heberger(Box::new(univers::EspaceTemps::new(l)), "espace-temps", &o, Some(include_str!("../../../scene/web/index.html"))).await;
}
