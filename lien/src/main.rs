//! nexus-lien FICHIER_CLE [--relais-seul] [--sans-local] : la liaison (lib.rs) en programme ; un ordre par ligne à l'entrée, une réponse par ligne à la sortie.
//! nexus-lien nid : le nid de Tic de cet univers (src/nid).
use nexus_lien::{tenir, Rien};
use tokio::io::{AsyncBufReadExt, BufReader};

fn dire(s: &str) { use std::io::Write; let mut o = std::io::stdout().lock(); let _ = writeln!(o, "{s}"); let _ = o.flush(); }

mod nid;

fn main() -> Rien { if std::env::args().nth(1).as_deref() == Some("nid") { std::process::exit(nid::vivre()); } relier_les_univers() }
#[tokio::main]
async fn relier_les_univers() -> Rien {
    let a: Vec<String> = std::env::args().skip(1).collect(); let la = |k: &str| a.iter().any(|x| x == k); let Some(f) = a.iter().find(|x| !x.starts_with("--")) else { eprintln!("nexus-lien FICHIER_CLE [--relais-seul]"); std::process::exit(2) };
    let (tx, ordres) = tokio::sync::mpsc::channel(64); let (dit, mut rx) = tokio::sync::mpsc::unbounded_channel::<String>();
    tokio::spawn(async move { while let Some(x) = rx.recv().await { dire(&x); } });
    tokio::spawn(async move { let mut l = BufReader::new(tokio::io::stdin()).lines(); while let Ok(Some(x)) = l.next_line().await { if tx.send(x).await.is_err() { break; } } });
    tenir(f, la("--relais-seul"), la("--sans-local"), ordres, dit).await
}
