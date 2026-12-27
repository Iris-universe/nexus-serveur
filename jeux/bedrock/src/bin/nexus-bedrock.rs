//! La porte du nexus, à côté de Minecraft Bedrock : rien n'est mis dans le jeu, une fenêtre transparente se pose dessus.
//! nexus-bedrock [--fenetre "Minecraft"] [--multivers] [--retard MS] [--dossier D] [--duree S] [--journal]
//! nexus-bedrock --essai DOSSIER : dessine sans fenêtre, et note d'où il regarde à chaque image (vues.jsonl)
//! nexus-bedrock --module : pas de fenêtre ; passe la place du joueur et la souris au module chargé dans le jeu.
#[cfg(not(windows))]
/// Ailleurs que sous Windows : tout sauf le dessin, pour essayer le proxy de bout en bout. Dit une ligne par étape ; dedans, marche 2 s vers l'avant puis revient à reculons.
fn main() {
    use nexus_bedrock::{etat::*, maintenant}; use serde_json::Value; use std::{net::UdpSocket, time::Duration};
    let port = UdpSocket::bind("127.0.0.1:26790").expect("déjà lancé ?"); port.set_nonblocking(true).unwrap(); let mut etat = Etat::new(&std::env::temp_dir().join("nexus-bedrock-essai"), true); let mut b = [0u8; 65536]; let (mut proxy, mut pret, mut dedans, mut depuis, mut vues, mut murs) = (None, false, false, 0.0, 0u32, 0usize);
    loop {
        while let Ok((n, de)) = port.recv_from(&mut b) { proxy = Some(de); if let Ok(m) = serde_json::from_slice::<Value>(&b[..n]) { etat.message(&m); } }
        let h = maintenant(); let t = Touches { avance: if h - depuis < 2000.0 { 1.0 } else { -1.0 }, ..Default::default() }; if let Some(v) = etat.image(h, if etat.dedans() { t } else { Touches::default() }) { if let Some(t) = v.trou { vues += 1; murs = murs.max(t.murs.len()); } }
        if etat.pret() != pret { pret = !pret; println!("PRET {pret}"); } if etat.dedans() != dedans { dedans = !dedans; depuis = h; println!("DEDANS {dedans} après {vues} vues de la porte, {murs} blocs devant au plus"); } if !etat.souci.is_empty() { println!("SOUCI {}", etat.souci); etat.souci.clear(); }
        for r in etat.reponses.drain(..) { if let Some(p) = proxy { let _ = port.send_to(r.to_string().as_bytes(), p); } } std::thread::sleep(Duration::from_millis(7));
    }
}

#[cfg(windows)]
fn main() -> windows::core::Result<()> {
    use nexus_bedrock::{dessin::Dessin, etat::*, fenetre::*, maintenant};
    use serde_json::{json, Value};
    use std::{net::{SocketAddr, UdpSocket}, time::Duration};
    let a: Vec<String> = std::env::args().collect(); let mot = |n: &str| a.iter().position(|x| x == n).and_then(|i| a.get(i + 1)).cloned(); let a_mot = |n: &str| a.iter().any(|x| x == n);
    if a_mot("--help") { println!("nexus-bedrock [--fenetre TITRE] [--multivers] [--retard MS] [--dossier D] [--duree S] [--journal] | --module"); return Ok(()); }
    let port = UdpSocket::bind("127.0.0.1:26790").expect("déjà lancé ?"); port.set_nonblocking(true).unwrap();
    let fin = maintenant() + mot("--duree").and_then(|s| s.parse::<f64>().ok()).map_or(1e15, |s| s * 1000.0); let mut b = [0u8; 65536]; let mut proxy: Option<SocketAddr> = None; let bouge = souris();
    if a_mot("--module") {
        let module: SocketAddr = "127.0.0.1:26791".parse().unwrap();
        while maintenant() < fin {
            let mut vu = false;
            while let Ok((n, de)) = port.recv_from(&mut b) { vu = true; if de == module { if let Some(p) = proxy { let _ = port.send_to(&b[..n], p); } } else { proxy = Some(de); let _ = port.send_to(&b[..n], module); } }
            for (h, x, y) in bouge.try_iter() { vu = true; let _ = port.send_to(json!({"t": "souris", "h": h, "x": x, "y": y}).to_string().as_bytes(), module); }
            if !vu { std::thread::sleep(Duration::from_millis(1)); }
        }
        return Ok(());
    }
    echelle_reelle(); let dossier = mot("--dossier").map_or_else(|| std::env::var_os("LOCALAPPDATA").map_or("nexus-bedrock".into(), |d| std::path::PathBuf::from(d).join("nexus-bedrock")), Into::into);
    let titre = mot("--fenetre").unwrap_or("Minecraft".into()); let mut etat = Etat::new(&dossier, !a_mot("--multivers")); etat.retard = mot("--retard").and_then(|s| s.parse().ok()).unwrap_or(0.0);
    let dev = carte()?; let mut d = Dessin::new(&dev)?; let mut trace = mot("--essai").map(|p| { let p = std::path::PathBuf::from(p); let _ = std::fs::create_dir_all(&p); (std::io::BufWriter::new(std::fs::File::create(p.join("vues.jsonl")).unwrap()), p, 0u32) }); let mut dessus = if trace.is_none() { Some(Dessus::new(&dev)?) } else { None }; let (mut images, mut calcul, mut dit, mut souci) = (0u32, 0.0, maintenant(), String::new());
    while maintenant() < fin {
        if let Some(d) = &dessus { d.messages(); }
        while let Ok((n, de)) = port.recv_from(&mut b) { proxy = Some(de); if let Ok(m) = serde_json::from_slice::<Value>(&b[..n]) { etat.message(&m); } }
        for (h, x, y) in bouge.try_iter() { etat.souris(h, x, y); }
        let w = jeu(&titre); let joue = trace.is_some() || w.is_some_and(joue); let ou = if trace.is_some() { Some((0, 0, 1280, 720)) } else { w.filter(|_| joue).and_then(surface) };
        let h = maintenant(); let vue = etat.image(h, if joue { touches() } else { Touches::default() });
        for r in etat.reponses.drain(..) { if let Some(p) = proxy { let _ = port.send_to(r.to_string().as_bytes(), p); } }
        match (vue, ou) {
            (Some(v), Some(ou)) => { if let Some(d) = &mut dessus { d.placer(ou)?; } let t = std::time::Instant::now(); d.vue(etat.visite, Some(&v), ou.2, ou.3)?; calcul += t.elapsed().as_secs_f64() * 1000.0; images += 1; if let Some(w) = &mut dessus { w.montrer(true); w.image(&d)?; }
                if let Some((f, p, n)) = &mut trace { use std::io::Write; let q = v.trou.as_ref(); let _ = writeln!(f, "{}", json!({"h": h, "oeil": q.map_or(v.oeil, |q| q.oeil), "lacet": q.map_or(v.lacet, |q| q.lacet), "tangage": v.tangage, "dedans": q.is_none()})); *n += 1; if *n % 200 == 0 { let (l, h, b) = d.lire()?; let _ = nexus_bedrock::dessin::bmp(&p.join(format!("cote-{n}.bmp")), l, h, &b); } std::thread::sleep(Duration::from_millis(6)); } }
            _ => { if let Some(d) = &mut dessus { d.montrer(false); } std::thread::sleep(Duration::from_millis(8)); }
        }
        if dessus.as_ref().is_some_and(|d| d.carte_perdue()) { return Err(windows::core::Error::from_thread()); }
        if etat.souci != souci { souci = etat.souci.clone(); if !souci.is_empty() { println!("{souci}"); } }
        if h - dit > 1000.0 { if a_mot("--journal") { println!("{}", json!({"images_s": images, "dessin_ms": if images > 0 { calcul / images as f64 } else { 0.0 }, "dessins": d.dessins, "pret": etat.pret(), "dedans": etat.dedans(), "gain": etat.regard.gain, "retard": etat.regard.retard})); } dit = h; images = 0; calcul = 0.0; }
    }
    Ok(())
}
