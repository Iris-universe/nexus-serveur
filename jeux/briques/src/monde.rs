//! L'univers vu du nexus : qui marche, dans quel sens est son haut, ce qu'il casse, pose et jette. Les trois lois sont tenues par hote.js, qui a la même `univers.js` que le jeu.
use crate::grille::{self as g, axe, couche, depuis, point, reel, retourner, tourner, vers, Grille, AXES, COEUR, F, P};
use nexus_scene::{choses::{Chose, PoseOs, SAUTE}, forme::{Forme, Matiere}, pas::{self, Boite, Commande, Corps, Reglages, D, SAUT}, serveur::{Envoi, Porte, Scene, Univers}};
use serde_json::{json, Value};
use std::{collections::{BTreeMap, HashMap}, io::{BufRead, BufReader, Write}, path::PathBuf, process::{Child, ChildStdin, Command, Stdio}, sync::mpsc::{channel, Receiver}, time::Duration};

/// Les nombres du jeu : même pesanteur, même saut ; on monte une brique en marchant.
const REGLES: Reglages = Reglages { largeur: 0.6, hauteur: 1.8, oeil: 1.62, marche: 5.2, course: 7.0, saut: 5.6, gravite: 10.0, accel_sol: 60.0, accel_air: 14.0, marche_haute: 1.05, frottement: 0.0, cote: 1.0 };
const MARGE: f64 = 0.6; const BRAS: f64 = 5.0; const JET: f64 = 0.1;

#[derive(Default)] struct Visiteur { cle: String, a: HashMap<P, u32>, dernier: u32, corps: Option<Corps>, lacet: f64, boutons: u8, /** Son haut : la copie où il est. */ up: usize, poche: [u32; 32], recharge: f64, fige: bool, mis: Option<Corps>, /** Il vient de basculer : (son lacet d'avant, celui d'après, combien de pas encore à traduire). */ traduit: Option<(f64, f64, u8)>, choses: Vec<Chose> }
pub struct Monde { enfant: Child, vers: Option<ChildStdin>, recu: Receiver<Value>, grille: Grille, visiteurs: BTreeMap<u16, Visiteur>, numeros: HashMap<P, u32>, vol: Vec<(u16, u8, F)>, porte: (F, usize), n: u64, pub compte: (u64, u64, u64), version: u64, heure: f64 }

impl Monde {
    pub fn ouvrir(hote: PathBuf, garde: Option<PathBuf>) -> Result<Self, String> {
        let mut c = Command::new(std::env::var("NODE").unwrap_or("node".into())); c.arg(&hote).stdin(Stdio::piped()).stdout(Stdio::piped()); if let Some(g) = garde { c.arg(g); } let mut enfant = c.spawn().map_err(|e| format!("node {} : {e}", hote.display()))?; let sortie = enfant.stdout.take().unwrap(); let vers = enfant.stdin.take(); let (tx, recu) = channel();
        std::thread::spawn(move || { for l in BufReader::new(sortie).lines() { let Ok(l) = l else { break }; if let Ok(v) = serde_json::from_str(&l) { if tx.send(v).is_err() { return; } } } eprintln!("Celui qui tient les briques s'est arrêté."); std::process::exit(1); });
        let v: Value = recu.recv_timeout(Duration::from_secs(20)).map_err(|_| "les briques n'arrivent pas")?; if v["t"] != "tout" { return Err("les briques n'arrivent pas".into()); } let trois = |v: &Value| -> F { std::array::from_fn(|i| v[i].as_f64().unwrap_or(0.0)) };
        let mut m = Monde { enfant, vers, recu, grille: Default::default(), visiteurs: Default::default(), numeros: Default::default(), vol: vec![], porte: (trois(&v["porte"]["p"]), v["porte"]["n"].as_u64().unwrap_or(4) as usize % 6), n: 0, compte: (0, v["total"].as_u64().unwrap_or(0), 0), version: 0, heure: 0.0 };
        m.changer(&v["l"]); while !m.grille.a_jour() { m.grille.refaire(500); } Ok(m)
    }
    fn changer(&mut self, l: &Value) { let l: Vec<i64> = l.as_array().into_iter().flatten().map(|x| x.as_i64().unwrap_or(0)).collect(); for c in l.chunks_exact(4) { self.grille.mettre([c[0] as i32, c[1] as i32, c[2] as i32], c[3]); } }
    fn dire(&mut self, v: Value) { if let Some(t) = self.vers.as_mut() { let _ = t.write_all(format!("{v}\n").as_bytes()).and_then(|_| t.flush()); } }
    pub fn mesures(&self) -> (usize, usize, usize) { (self.grille.m.len(), self.grille.morceaux.values().filter(|m| !m.octets.is_empty()).count(), self.grille.morceaux.values().map(|m| m.octets.len()).sum()) }
    /// Les murs autour, s'il a déjà tout ce qu'il faut pour y marcher.
    fn autour(&self, qui: u16, p: &F) -> Option<Vec<Boite>> {
        let v = self.visiteurs.get(&qui)?; let k = |x: f64| (x / 16.0).floor() as i32; let (a, b) = ([p[0] - 1.6, p[1] - 1.6, p[2] - 1.6], [p[0] + 1.6, p[1] + 3.4, p[2] + 1.6]); let mut r = vec![];
        for x in k(a[0])..=k(b[0]) { for y in k(a[1] - 1.0)..=k(b[1]) { for z in k(a[2])..=k(b[2]) { let q = [x, y, z]; let Some(m) = self.grille.morceaux.get(&q).filter(|m| !m.octets.is_empty()) else { continue }; v.a.get(&q)?; r.extend(m.murs.iter().filter(|q| (0..3).all(|i| q.a[i] < b[i] && q.b[i] > a[i])).cloned()); } } } Some(r)
    }
    /// À l'arête, le haut devient l'axe dominant depuis le cœur le plus proche, avec une marge pour ne pas trembler : la règle du jeu.
    fn basculer(&mut self, qui: u16, c: &mut Corps) -> Option<(f64, usize)> {
        let v = &self.visiteurs[&qui]; let up = v.up; let u = reel(AXES[up]); let pieds = depuis(up, c.p); let milieu: F = std::array::from_fn(|i| pieds[i] + u[i] * 0.9); let h = reel(self.grille.coeur(milieu)?); let d: F = std::array::from_fn(|i| milieu[i] - h[i]); let b = axe(d); if b == up || d[b / 2].abs() < point(d, u) + MARGE { return None; }
        let w = reel(AXES[b]); let p = (0..=14).find_map(|i| { let q: F = std::array::from_fn(|k| milieu[k] + w[k] * (i as f64 * 0.15 - 0.9)); (!self.grille.touche(q, b, REGLES.largeur, REGLES.hauteur)).then_some(q) })?;
        // ce qu'il regardait tourne avec lui, du plus petit angle : l'ancien haut va sur le nouveau
        let regard = retourner(up, [-v.lacet.sin(), 0.0, v.lacet.cos()]); let (ru, rw) = (point(regard, u), point(regard, w)); let r: F = if b / 2 == up / 2 { regard } else { std::array::from_fn(|i| regard[i] - ru * u[i] - rw * w[i] + ru * w[i] - rw * u[i]) }; let l = tourner(b, r);
        *c = Corps { p: vers(b, p), v: tourner(b, retourner(up, c.v)), ..Default::default() }; Some((-l[0]).atan2(l[2])).map(|l| (l, b))
    }
    fn marcher(&mut self, qui: u16, c: &mut Corps, k: &Commande) {
        let Some(b) = self.autour(qui, &c.p) else { return }; let Some(v) = self.visiteurs.get_mut(&qui) else { return }; if v.fige { return; } let mut k = *k;
        // les pas partis avant qu'il ne sache qu'il a basculé regardent encore comme avant
        if let Some((a, b, n)) = v.traduit { let loin = |x: f64| { let d = (k.lacet as f64 - x).rem_euclid(std::f64::consts::TAU); d.min(std::f64::consts::TAU - d) }; if n == 0 || loin(b) < loin(a) { v.traduit = None; } else { v.traduit = Some((a, b, n - 1)); k.lacet += (b - a) as f32; } } let k = &k; let en_l_air = !c.sol; pas::pas(c, k, &REGLES, &b, &|_| 0.0); let mut jet = None; v.recharge -= D;
        // loi 3 : le saut tenu en l'air jette une brique et pousse d'autant
        if k.boutons & SAUT != 0 { if en_l_air && v.recharge <= 0.0 { if let Some(q) = (0..31).max_by_key(|i| v.poche[*i]).filter(|i| v.poche[*i] > 0) { v.poche[q] -= 1; v.recharge = JET; let (s, o) = (k.lacet as f64).sin_cos(); let (a, g) = (k.avance as f64 / 127.0 * 0.55, k.cote as f64 / 127.0 * 0.55); let d = [-s * a + o * g, 1.0, o * a + s * g]; let n = point(d, d).sqrt(); let d = d.map(|x| x / n); for i in 0..3 { c.v[i] += d[i] * 1.6; } jet = Some((d, v.up)); } } else if !en_l_air { v.recharge = 0.28; } }
        v.corps = Some(c.clone()); v.lacet = k.lacet as f64; v.boutons = k.boutons;
        if let Some((d, up)) = jet { let p = depuis(up, [c.p[0] - d[0] * 0.9, c.p[1] + 0.9 - d[1] * 0.9, c.p[2] - d[2] * 0.9]); let w = retourner(up, std::array::from_fn(|i| c.v[i] - d[i] * 14.0)); self.dire(json!({"t": "jet", "q": qui, "p": p, "v": w})); }
    }
    fn ecouter(&mut self) {
        while let Ok(v) = self.recu.try_recv() { match v["t"].as_str().unwrap_or("") {
            "m" => self.changer(&v["l"]), "vol" => { self.vol = v["l"].as_array().into_iter().flatten().map(|b| (b[0].as_u64().unwrap_or(0) as u16, b[1].as_u64().unwrap_or(0) as u8, std::array::from_fn(|i| b[i + 2].as_f64().unwrap_or(0.0)))).collect(); self.version += 1; }
            "poche" => if let Some(x) = self.visiteurs.get_mut(&(v["q"].as_u64().unwrap_or(0) as u16)) { for i in 0..32 { x.poche[i] = v["n"][i].as_u64().unwrap_or(0) as u32; } }, "compte" => self.compte = (v["n"].as_u64().unwrap_or(0), v["total"].as_u64().unwrap_or(0), v["dehors"].as_u64().unwrap_or(0)), _ => {} } }
    }
    /// Ce que chacun voit bouger : les briques en vol, et ceux qui tiennent debout dans un autre sens que lui.
    fn montrer(&mut self) {
        let gens: Vec<(u16, usize, F, f64)> = self.visiteurs.iter().filter_map(|(i, v)| v.corps.as_ref().map(|c| (*i, v.up, depuis(v.up, c.p), v.lacet))).collect(); let vide = |id: u16, f: u16, p: F, q: [f32; 4]| Chose { id, f, drapeaux: 0, p: p.map(|x| x as f32), q, e: [1.0; 3], v: [0.0; 3], bas: [0.0; 3], haut: [0.0; 3], os: (0, 0) };
        for (i, v) in self.visiteurs.iter_mut() { let k = v.up; v.choses.clear(); for (id, c, p) in self.vol.iter().take(3000) { let a = self.heure as f32 * 7.0 + *id as f32; let (s, o) = (a / 2.0).sin_cos(); v.choses.push(vide(*id, g::couleur(*c) as u16, vers(k, *p), [0.6 * s, 0.64 * s, 0.48 * s, o])); } for (j, up, p, l) in &gens { if j != i && *up != k { v.choses.push(vide(60_001 + j % 5000, 15, vers(k, *p), couche(*up, k, *l))); } } if v.mis.is_some() { for c in &mut v.choses { c.drapeaux = SAUTE; } } }
    }
}
impl Drop for Monde { /** Il range ses briques en voyant qu'on ne lui parle plus. */ fn drop(&mut self) { self.vers = None; for _ in 0..60 { if matches!(self.enfant.try_wait(), Ok(Some(_))) { return; } std::thread::sleep(Duration::from_millis(50)); } let _ = self.enfant.kill(); } }

fn image(dessus: bool) -> Vec<u8> {
    const N: usize = 32; let mut b = vec![0u8; N * N * 4]; for y in 0..N { for x in 0..N { let d = x.min(y).min(N - 1 - x).min(N - 1 - y); let mut v = match d { 0 => 0.62, 1 => 0.86, _ => 1.0 }; if dessus { let r = ((x as f64 - 15.5).powi(2) + (y as f64 - 15.5).powi(2)).sqrt(); if r > 8.0 && r < 11.5 { v *= 0.88; } } let i = (y * N + x) * 4; b[i..i + 3].fill((v * 255.0) as u8); b[i + 3] = 255; } }
    let mut r = vec![]; { let mut e = png::Encoder::new(&mut r, N as u32, N as u32); e.set_color(png::ColorType::Rgba); e.set_depth(png::BitDepth::Eight); e.write_header().unwrap().write_image_data(&b).unwrap(); } r
}
fn formes() -> BTreeMap<String, Forme> {
    let m = || vec![Matiere::new("brique", 0.0, 0.35)]; let mut f = BTreeMap::new(); for (i, c) in g::COULEURS.iter().enumerate() { let c = *c; f.insert(format!("brique{i:02}"), Forme::new(m(), move |d, l| { d.teinte(c).boite([-0.5; 3], [0.5; 3], if l == 0 { 0.03 } else { 0.0 }); d.cylindre([0.0, 0.5, 0.0], 1, 0.3, 0.19, [14, 8, 5][l]); })); }
    // un bonhomme de briques, qui regarde vers +Z
    f.insert("voyageur".into(), Forme::new(m(), |d, l| { let e = if l == 0 { 0.02 } else { 0.0 }; let mut b = |c: u32, a: [f32; 3], z: [f32; 3]| { d.teinte(c).boite(a, z, e); }; b(0x0a63b8, [-0.27, 0.0, -0.14], [-0.01, 0.62, 0.14]); b(0x0a63b8, [0.01, 0.0, -0.14], [0.27, 0.62, 0.14]); b(0xc91a09, [-0.29, 0.62, -0.17], [0.29, 1.2, 0.17]); b(0xc91a09, [-0.43, 0.62, -0.13], [-0.3, 1.18, 0.13]); b(0xc91a09, [0.3, 0.62, -0.13], [0.43, 1.18, 0.13]); b(0xf2cd37, [-0.42, 0.5, -0.09], [-0.31, 0.61, 0.09]); b(0xf2cd37, [0.31, 0.5, -0.09], [0.42, 0.61, 0.09]); b(0x111111, [-0.11, 1.42, 0.2], [-0.06, 1.49, 0.235]); b(0x111111, [0.06, 1.42, 0.2], [0.11, 1.49, 0.235]); d.teinte(0xf2cd37).cylindre([0.0, 1.21, 0.0], 1, 0.22, 0.38, [18, 10, 6][l]); d.teinte(0xf2cd37).cylindre([0.0, 1.59, 0.0], 1, 0.11, 0.09, [12, 8, 5][l]); })); f
}

impl Univers for Monde {
    fn scene(&self) -> Scene {
        let p = vers(2, self.porte.0); let n = tourner(2, reel(AXES[self.porte.1])); let yaw = ((-n[0]).atan2(n[2]).to_degrees() + 180.0).rem_euclid(360.0); /* une porte regarde celui qui arrive */ let nuit = [0.02, 0.025, 0.06];
        let m = |i: &str| json!({"image": i, "genre": "plein", "rugueux": 0.35}); let mut choses: Vec<String> = (0..15).map(|i| format!("brique{i:02}")).collect(); choses.push("voyageur".into());
        Scene { nom: "Un univers en briques".into(), formes: formes(), images: [("cote".to_string(), image(false)), ("dessus".to_string(), image(true))].into(), reglages: REGLES, depart: std::array::from_fn(|i| p[i] + n[i] * 1.5 + if i == 1 { 0.05 } else { 0.0 }), portes: vec![Porte { id: "briques", p, yaw }], voyageur: "voyageur", commandes: json!([]), fond: -1e9, tic: nexus_scene::tic::Etre { accueille: false, ..Default::default() },
            decor: json!({"instances": [], "choses": choses, "lumieres": [{"genre": "soleil", "dir": [-0.58, -0.7, -0.4], "couleur": [1.0, 0.95, 0.84], "force": 2.6}], "ciel": {"haut": [0.16, 0.18, 0.3], "horizon": [0.1, 0.11, 0.2], "bas": [0.2, 0.19, 0.26]}, "brouillard": {"couleur": nuit, "debut": 150, "fin": 260}, "morceaux": {"taille": 16, "matieres": [m("cote"), m("dessus"), {"image": "cote", "genre": "plein", "lueur": 1.8}]}}), ..Default::default() }
    }
    fn etat(&self, _: f64) -> Vec<Value> { vec![] }
    fn vitesse(&self, _: u16) -> f64 { 0.0 }
    fn arrive(&mut self, qui: u16, cle: &str, _: &str) { self.visiteurs.insert(qui, Visiteur { cle: cle.into(), up: 2, fige: true, ..Default::default() }); }
    fn parti(&mut self, qui: u16) { self.visiteurs.remove(&qui); }
    fn entre(&mut self, qui: u16, c: &mut Corps, lacet: f32, _: f64, e: &mut Envoi) { let Some(v) = self.visiteurs.get_mut(&qui) else { return }; v.up = 2; v.corps = Some(c.clone()); v.lacet = lacet as f64; v.fige = true; let cle = v.cle.clone(); e.un.push((qui, json!({"t": "corps", "immobile": true}))); self.dire(json!({"t": "entre", "q": qui, "cle": cle})); }
    fn sort(&mut self, qui: u16, _: f64, _: &mut Envoi) { if let Some(v) = self.visiteurs.get_mut(&qui) { v.corps = None; v.up = 2; v.mis = None; v.poche = [0; 32]; } self.dire(json!({"t": "sort", "q": qui})); }
    fn tour(&mut self, h: f64, e: &mut Envoi) {
        self.n += 1; self.heure = h; self.ecouter(); self.grille.refaire(12); let dedans: Vec<u16> = self.visiteurs.iter().filter(|v| v.1.corps.is_some()).map(|v| *v.0).collect();
        for q in &dedans { let mut c = self.visiteurs[q].corps.clone().unwrap(); if let Some((lacet, up)) = self.basculer(*q, &mut c) { let v = self.visiteurs.get_mut(q).unwrap(); let de = v.up; v.traduit = Some((v.lacet, lacet, 60)); v.up = up; v.lacet = lacet; v.corps = Some(c.clone()); v.mis = Some(c.clone()); /* « bascule » : comment l'image a tourné, pour qui veut l'adoucir */ e.un.push((*q, json!({"t": "place", "p": c.p, "lacet": lacet, "bascule": couche(de, up, 0.0)}))); }
            let p = self.visiteurs[q].corps.as_ref().unwrap().p; let pret = self.autour(*q, &p).is_some(); let v = self.visiteurs.get_mut(q).unwrap(); if pret == v.fige { v.fige = !pret; e.un.push((*q, json!({"t": "corps", "immobile": !pret}))); } }
        if self.n % 3 == 0 { self.montrer(); if !dedans.is_empty() { self.version += 1; let l: Vec<Value> = dedans.iter().map(|q| { let v = &self.visiteurs[q]; let u = reel(AXES[v.up]); let p = depuis(v.up, v.corps.as_ref().unwrap().p); json!([q, p[0] + u[0] * 0.9, p[1] + u[1] * 0.9, p[2] + u[2] * 0.9, v.up]) }).collect(); self.dire(json!({"t": "place", "l": l})); } }
        if self.n % 3600 == 0 && !dedans.is_empty() { println!("{} briques sur {}, {} dehors, {} visiteurs", self.compte.0, self.compte.1, self.compte.2, dedans.len()); }
    }
    fn morceaux(&mut self, qui: u16, place: usize) -> Vec<Vec<u8>> {
        let Some(v) = self.visiteurs.get_mut(&qui) else { return vec![] }; if v.dernier == self.grille.version || place == 0 { return vec![]; } let o = v.corps.as_ref().map_or(vers(v.up, self.porte.0), |c| c.p); let numeros = &mut self.numeros;
        let mut l: Vec<(i64, P)> = self.grille.morceaux.iter().filter(|(k, m)| v.a.get(*k).map_or(!m.octets.is_empty(), |x| *x != m.version)).map(|(k, _)| ((0..3).map(|i| (k[i] as f64 * 16.0 + 8.0 - o[i]).powi(2)).sum::<f64>() as i64, *k)).collect(); l.sort_unstable(); let n = place.min(6); let fini = l.len() <= n; let mut r = vec![];
        for (_, k) in l.into_iter().take(n) { let m = &self.grille.morceaux[&k]; let suivant = numeros.len() as u32 + 1; let mut b = vec![4u8]; b.extend(numeros.entry(k).or_insert(suivant).to_le_bytes()); b.extend(&m.octets); v.a.insert(k, m.version); r.push(b); } if fini { v.dernier = self.grille.version; } r
    }
    fn marche(&mut self, qui: u16, c: &mut Corps, k: &Commande, _: &Scene, _: f64) { self.marcher(qui, c, k); }
    fn essai(&mut self, qui: u16, c: &mut Corps, k: &Commande, _: &Scene, _: f64) { if let Some(b) = self.autour(qui, &c.p) { pas::pas(c, k, &REGLES, &b, &|_| 0.0); } }
    fn corrige(&mut self, qui: u16, c: &mut Corps) { if let Some(n) = self.visiteurs.get_mut(&qui).and_then(|v| v.mis.take()) { *c = n; } }
    fn choses(&self, qui: u16) -> Option<(u64, f64, &[Chose], &[PoseOs])> { let v = self.visiteurs.get(&qui)?; Some((self.version.max(1), self.heure, &v.choses, &[])) }
    fn ensemble(&self, a: u16, b: u16) -> bool { matches!((self.visiteurs.get(&a), self.visiteurs.get(&b)), (Some(a), Some(b)) if a.up == b.up) }
    fn geste(&mut self, qui: u16, c: &Corps, _: f64, g: &Value, _: &mut Envoi) {
        if g["t"] != "main" { return; } let Some(v) = self.visiteurs.get(&qui).filter(|v| v.corps.is_some()) else { return }; let r: F = std::array::from_fn(|i| g["regard"][i].as_f64().unwrap_or(0.0)); let n = point(r, r).sqrt(); if !(n > 1e-6 && n.is_finite()) { return; }
        let up = v.up; let o = depuis(up, [c.p[0], c.p[1] + REGLES.oeil, c.p[2]]); let Some((b, avant)) = self.grille.viser(o, retourner(up, r.map(|x| x / n)), BRAS) else { return };
        match g["quoi"].as_str() { Some("casser") => if self.grille.m[&b] & 31 != COEUR { self.dire(json!({"t": "casser", "q": qui, "c": b})); }, Some("poser" | "ouvrir") => self.dire(json!({"t": "poser", "q": qui, "c": avant})), _ => {} }
    }
}
