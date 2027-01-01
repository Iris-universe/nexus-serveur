//! D'un niveau du WAD à une scène du nexus : des salles pour marcher, des faces pour voir, une horloge pour chaque hauteur et chaque lumière.
use crate::wad::{png, Carte, Image, Wad};
use nexus_scene::{batiment::{self, Coin, Face, Peau}, pas::{pas_plan, Commande, Corps, Ligne, Plan, Reglages, Salle}, serveur::{Porte, Scene}};
use serde_json::{json, Value};
use std::{collections::{BTreeMap, HashMap}, sync::Arc};

/// 32 unités font un mètre ; en hauteur, 20 % de plus : le jeu d'origine étirait son image d'autant.
pub const U: f64 = 1.0 / 32.0;
pub const UH: f64 = 1.2 / 32.0;
/// Un angle du moteur (radians, 0 = est, vers la gauche) ↔ un lacet de scène.
pub fn lacet(a: f64) -> f64 { -a - std::f64::consts::FRAC_PI_2 }

pub struct Niveau { pub plan: Arc<Plan>, pub depart: [f64; 3], pub lacet: f64, pub porte: [f64; 3], /** la porte devant l’interrupteur de fin, et de quel côté elle regarde (degrés) */ pub sortie: ([f64; 3], f64), pub secteurs: Vec<[i32; 3]>, /** (côté, partie, image) → l'horloge qui la montre */ pub variantes: HashMap<(usize, u8, String), u16>, /** (secteur, image) → pareil pour un sol */ pub sols: HashMap<(usize, String), u16>, pub sol0: Vec<String> }
pub fn h_sol(s: usize) -> u16 { 1 + 3 * s as u16 } pub fn h_plafond(s: usize) -> u16 { 2 + 3 * s as u16 } pub fn h_lumiere(s: usize) -> u16 { 3 + 3 * s as u16 }

/// Ce que tous les niveaux partagent.
pub struct Fonds { pub murs: HashMap<String, Image>, pub pages: BTreeMap<String, Vec<u8>>, pub figures: Value, pub rangs: HashMap<String, u16>, pub sons: BTreeMap<String, Vec<u8>>, pub noms_sons: Vec<String> }

/// Les suites d'images : premier et dernier nom, dans l'ordre du fichier.
const SUITES: &[(&str, &str)] = &[("NUKAGE1", "NUKAGE3"), ("FWATER1", "FWATER4"), ("SWATER1", "SWATER4"), ("LAVA1", "LAVA4"), ("BLOOD1", "BLOOD3"), ("RROCK05", "RROCK08"), ("SLIME01", "SLIME04"), ("SLIME05", "SLIME08"), ("SLIME09", "SLIME12"),
    ("BLODGR1", "BLODGR4"), ("SLADRIP1", "SLADRIP3"), ("BLODRIP1", "BLODRIP4"), ("FIREWALA", "FIREWALL"), ("GSTFONT1", "GSTFONT3"), ("FIRELAV3", "FIRELAVA"), ("FIREMAG1", "FIREMAG3"), ("FIREBLU1", "FIREBLU2"), ("ROCKRED1", "ROCKRED3"), ("BFALL1", "BFALL4"), ("SFALL1", "SFALL4"), ("WFALL1", "WFALL4"), ("DBRAIN1", "DBRAIN4")];
/// Les lignes qui changent l'image d'un sol en le bougeant.
const CHANGENT: &[i32] = &[9, 15, 20, 22, 37, 47, 59, 66, 67, 68, 84, 93, 95];

fn suite(noms: &[String], n: &str) -> Vec<String> { for (a, b) in SUITES { let (Some(a), Some(b)) = (noms.iter().position(|x| x == a), noms.iter().position(|x| x == b)) else { continue }; if a < b && b - a < 16 { if let Some(k) = noms[a..=b].iter().position(|x| x == n) { let l = &noms[a..=b]; return (0..l.len()).map(|i| l[(k + i) % l.len()].clone()).collect(); } } } vec![] }

pub fn scene(w: &Wad, f: &Fonds, carte: &str, titre: &str, n_ciel: usize) -> Option<(Scene, Niveau)> {
    let c = w.carte(carte)?; let ns = c.secteurs.len(); let mut cases = 3 * ns as u16 + 1; let ciel = "F_SKY1"; let noms_sols: Vec<String> = w.entre("F_START", "F_END").into_iter().map(|i| w.l[i].0.clone()).collect();
    let noms_murs: Vec<String> = { let mut v = vec![]; for t in ["TEXTURE1", "TEXTURE2"] { if let Some(b) = w.lire(t) { let n = i32::from_le_bytes(b[..4].try_into().unwrap()) as usize; for i in 0..n { let q = i32::from_le_bytes(b[4 + i * 4..8 + i * 4].try_into().unwrap()) as usize; v.push(b[q..q + 8].iter().take_while(|c| **c != 0).map(|c| *c as char).collect::<String>()); } } } v };
    let pt = |i: usize| [c.points[i][0] as f64 * U, -c.points[i][1] as f64 * U]; let sec = |k: usize| c.cotes[k].secteur;
    // --- marcher
    let salles = c.secteurs.iter().enumerate().map(|(i, s)| Salle { sol: s.sol as f64 * UH, plafond: s.plafond as f64 * UH, h_sol: h_sol(i), h_plafond: h_plafond(i) }).collect();
    let lignes = c.traits.iter().filter_map(|t| { let (a, b) = (pt(t.a), pt(t.b)); let d = t.cotes[0].map(sec)?; let e = t.cotes[1].map(sec); let mur = t.drapeaux & 1 != 0 || e.is_none(); if a == b || e == Some(d) && !mur { return None; } Some(Ligne { a, b, devant: d as i32, derriere: e.map_or(-1, |x| x as i32), mur }) }).collect();
    let plan = Arc::new(Plan::new(salles, lignes));
    // --- voir
    let mut faces: Vec<Face> = vec![]; let mut coulent: Vec<Face> = vec![]; let mut fenetres: Vec<Face> = vec![]; let mut images: BTreeMap<String, Vec<u8>> = f.pages.clone(); let mut regl: BTreeMap<String, Value> = f.pages.keys().map(|k| (k.clone(), json!({"net": true, "page": true}))).collect(); let mut variantes = HashMap::new(); let mut sols = HashMap::new(); let mut inits: Vec<(u16, f64)> = vec![];
    let mut voulues: Vec<(String, bool)> = vec![];
    let (hs, hp) = (|i: usize| c.secteurs[i].sol as f64 * UH, |i: usize| c.secteurs[i].plafond as f64 * UH);
    for t in &c.traits {
        for (q, co) in t.cotes.iter().enumerate() {
            let Some(co) = *co else { continue }; let k = &c.cotes[co]; let s = k.secteur; let autre = t.cotes[1 - q].map(sec); let (a, b) = if q == 0 { (t.a, t.b) } else { (t.b, t.a) }; let (pa, pb) = (pt(a), pt(b)); let lg = ((c.points[a][0] - c.points[b][0]) as f64).hypot((c.points[a][1] - c.points[b][1]) as f64); if lg == 0.0 { continue; }
            let d = [(pb[0] - pa[0]) / (lg * U), (pb[1] - pa[1]) / (lg * U)]; let n = [-d[1] as f32, 0.0, d[0] as f32]; let teinte = if d[1].abs() < 1e-6 { 0.9 } else if d[0].abs() < 1e-6 { 1.0 } else { 0.95 };
            // un panneau : deux hauteurs (chacune avec son horloge), et le point où l'image s'accroche
            let mut panneau = |part: u8, nom: &str, bas: (f64, u16), haut: (f64, u16), acc: (f64, u16), trous: bool, clip: Option<(f64, f64)>| {
                let essai = |nom: &str| f.murs.get(nom).map(|m| (m.l as f64, m.h as f64)); let Some((l, h)) = essai(nom) else { return };
                let mut poser = |nom: &str, l: f64, h: f64, visible: u16| {
                    let peau = Peau { image: format!("m-{nom}"), trous, ciel: false, v_par_m: if clip.is_some() { 0.0 } else { (1.0 / (h * UH)) as f32 } }; let v = |y: f64| ((acc.0 - y) / (h * UH) + k.oy as f64 / h) as f32; let u = |x: f64| ((x + k.ox as f64) / l) as f32;
                    let co = |p: [f64; 2], y: (f64, u16), x: f64| Coin { p: [p[0] as f32, y.0 as f32, p[1] as f32], uv: [u(x), v(y.0)], monte: y.1, ancre: acc.1 };
                    let face = Face { coins: vec![co(pa, bas, 0.0), co(pb, bas, lg), co(pb, haut, lg), co(pa, haut, 0.0)], n, peau, lumiere: h_lumiere(s), visible, teinte }; if t.special == 48 && q == 0 { coulent.push(face) } else { faces.push(face) } if !voulues.contains(&(nom.into(), false)) { voulues.push((nom.into(), false)); }
                };
                // un interrupteur a deux images : on fabrique les deux, une seule se voit
                let pair = match nom.get(..3) { Some("SW1") => Some(format!("SW2{}", &nom[3..])), Some("SW2") => Some(format!("SW1{}", &nom[3..])), _ => None }.filter(|x| f.murs.contains_key(x));
                match pair { Some(p) => { let (va, vb) = (cases, cases + 1); cases += 2; inits.push((va, 1.0)); inits.push((vb, 0.0)); variantes.insert((co, part, nom.to_string()), va); variantes.insert((co, part, p.clone()), vb); poser(nom, l, h, va); let (l, h) = essai(&p).unwrap(); poser(&p, l, h, vb); } None => poser(nom, l, h, 0) }
            };
            let (fs, fp) = ((hs(s), h_sol(s)), (hp(s), h_plafond(s))); let hm = |n: &str| f.murs.get(n).map_or(0.0, |m| m.h as f64 * UH);
            match autre {
                None => { if k.milieu != "-" { let acc = if t.drapeaux & 16 != 0 { (fs.0 + hm(&k.milieu), fs.1) } else { fp }; panneau(1, &k.milieu, fs, fp, acc, false, None); } }
                Some(o) => {
                    let (os, op) = ((hs(o), h_sol(o)), (hp(o), h_plafond(o))); let deux_ciels = c.secteurs[s].f_plafond == ciel && c.secteurs[o].f_plafond == ciel;
                    if deux_ciels { if op.0 < fp.0 { let z = |p: [f64; 2], y: (f64, u16)| Coin { p: [p[0] as f32, y.0 as f32, p[1] as f32], uv: [0.0; 2], monte: y.1, ancre: 0 }; fenetres.push(Face { coins: vec![z(pa, op), z(pb, op), z(pb, fp), z(pa, fp)], n, peau: Peau { image: String::new(), trous: false, ciel: true, v_par_m: 0.0 }, lumiere: 0, visible: 0, teinte: 1.0 }); } }
                    else if k.haut != "-" && s != o { let acc = if t.drapeaux & 8 != 0 { fp } else { (op.0 + hm(&k.haut), op.1) }; panneau(0, &k.haut, op, fp, acc, false, None); }
                    if k.bas != "-" && s != o { let acc = if t.drapeaux & 16 != 0 { fp } else { os }; panneau(2, &k.bas, fs, os, acc, false, None); }
                    // une grille au milieu : une seule hauteur d'image, rognée par l'ouverture
                    if k.milieu != "-" { let h = hm(&k.milieu); if h > 0.0 { let dy = k.oy as f64 * UH; let (bas, haut) = (if fs.0 > os.0 { fs } else { os }, if fp.0 < op.0 { fp } else { op }); let (y1, y0, ref_) = if t.drapeaux & 16 != 0 { (bas.0 + h + dy, bas.0 + dy, bas.1) } else { (haut.0 + dy, haut.0 + dy - h, haut.1) }; let (a0, a1) = (y0.max(bas.0), y1.min(haut.0)); if a1 > a0 { panneau(1, &k.milieu, (a0, ref_), (a1, ref_), (y1 - dy, ref_), true, Some((a0, a1))); } } }
                }
            }
        }
    }
    faces.extend(fenetres);
    // --- sols et plafonds : l'arbre du niveau découpe le plan en morceaux convexes
    let (mut lo, mut hi) = ([i32::MAX; 2], [i32::MIN; 2]); for p in &c.points { for i in 0..2 { lo[i] = lo[i].min(p[i]); hi[i] = hi[i].max(p[i]); } } let r = 64.0; let (x0, y0, x1, y1) = (lo[0] as f64 - r, lo[1] as f64 - r, hi[0] as f64 + r, hi[1] as f64 + r);
    let mut morceaux: Vec<(usize, Vec<[f64; 2]>)> = vec![]; let mut pile = vec![(c.noeuds.len().wrapping_sub(1) as u16, vec![[x0, y0], [x1, y0], [x1, y1], [x0, y1]])]; if c.noeuds.is_empty() { pile[0].0 = 0x8000; }
    while let Some((i, p)) = pile.pop() {
        if p.len() < 3 { continue; }
        if i & 0x8000 == 0 { let n = &c.noeuds[i as usize]; let d = droite(n.x as f64, n.y as f64, n.dx as f64, n.dy as f64); pile.push((n.enfants[0], couper(&p, d))); pile.push((n.enfants[1], couper(&p, [-d[0], -d[1], -d[2]]))); continue; }
        let (n, deb) = c.ssecteurs[(i & 0x7FFF) as usize]; let mut p = p; let mut s = None;
        for g in &c.segs[deb..deb + n] { let (a, b) = (c.points[g.0], c.points[g.1]); let t = &c.traits[g.2]; if s.is_none() { s = t.cotes[g.3].map(sec); }
            // la ligne entière plutôt que son bout : les bouts sont arrondis
            let (u, v) = (c.points[t.a], c.points[t.b]); let (dx, dy) = ((v[0] - u[0]) as f64, (v[1] - u[1]) as f64); let k = if g.3 == 0 { 1.0 } else { -1.0 }; if a != b { p = couper(&p, droite(u[0] as f64, u[1] as f64, dx * k, dy * k)); } }
        for q in p.iter_mut() { if let Some(v) = c.points.iter().find(|v| (v[0] as f64 - q[0]).abs() < 0.6 && (v[1] as f64 - q[1]).abs() < 0.6) { *q = [v[0] as f64, v[1] as f64]; } } p.dedup(); if p.len() > 2 && p[0] == p[p.len() - 1] { p.pop(); }
        if let (Some(s), true) = (s, p.len() > 2) { morceaux.push((s, p)); }
    }
    // les images qu'un sol peut prendre en bougeant
    let mut choix: Vec<Vec<String>> = c.secteurs.iter().map(|s| vec![s.f_sol.clone()]).collect();
    for t in c.traits.iter().filter(|t| CHANGENT.contains(&t.special)) { for (i, s) in c.secteurs.iter().enumerate().filter(|(_, s)| s.marque == t.marque && s.marque != 0) { let _ = s; let mut v: Vec<usize> = t.cotes[0].map(sec).into_iter().collect(); for u in &c.traits { if let [Some(a), Some(b)] = u.cotes { let (a, b) = (sec(a), sec(b)); if a == i { v.push(b); } if b == i { v.push(a); } } } for o in v { let f = c.secteurs[o].f_sol.clone(); if !choix[i].contains(&f) && f != ciel && choix[i].len() < 8 { choix[i].push(f); } } } }
    let mut vis: Vec<Vec<u16>> = choix.iter().map(|l| if l.len() < 2 { vec![0; l.len()] } else { l.iter().map(|_| { cases += 1; cases - 1 }).collect() }).collect();
    for (i, l) in choix.iter().enumerate() { if l.len() > 1 { for (k, n) in l.iter().enumerate() { inits.push((vis[i][k], (k == 0) as u8 as f64)); sols.insert((i, n.clone()), vis[i][k]); } } }
    for (s, p) in &morceaux {
        let q = &c.secteurs[*s]; let aire: f64 = (0..p.len()).map(|i| { let (a, b) = (p[i], p[(i + 1) % p.len()]); a[0] * b[1] - b[0] * a[1] }).sum(); if aire.abs() < 0.5 { continue; } let gauche = aire > 0.0;
        let mut plaque = |nom: &str, y: f64, h: u16, haut: bool, visible: u16| {
            let est_ciel = nom == ciel; if !est_ciel { if w.rang(nom).is_none() { return; } if !voulues.contains(&(nom.into(), true)) { voulues.push((nom.into(), true)); } }
            let mut coins: Vec<Coin> = p.iter().map(|a| Coin { p: [(a[0] * U) as f32, y as f32, (-a[1] * U) as f32], uv: [(a[0] / 64.0) as f32, (-a[1] / 64.0) as f32], monte: h, ancre: h }).collect(); if haut != gauche { coins.reverse(); }
            faces.push(Face { coins, n: [0.0, if haut { 1.0 } else { -1.0 }, 0.0], peau: Peau { image: if est_ciel { String::new() } else { format!("s-{nom}") }, trous: false, ciel: est_ciel, v_par_m: 0.0 }, lumiere: h_lumiere(*s), visible, teinte: 1.0 });
        };
        for (k, n) in choix[*s].iter().enumerate() { plaque(n, hs(*s), h_sol(*s), true, vis[*s][k]); } plaque(&q.f_plafond, hp(*s), h_plafond(*s), false, 0);
    }
    vis.clear();
    // --- les images, et celles qui se suivent
    let mut i = 0; while i < voulues.len() { let (n, sol) = voulues[i].clone(); i += 1; let id = format!("{}-{n}", if sol { "s" } else { "m" }); let im = if sol { w.sol(&n) } else { f.murs.get(&n).cloned() }; let Some(im) = im else { continue }; images.insert(id.clone(), png(&im, &w.palette)); let mut o = json!({"net": true});
        let l = suite(if sol { &noms_sols } else { &noms_murs }, &n); if l.len() > 1 { o["suite"] = json!(l.iter().map(|x| format!("{}-{x}", if sol { "s" } else { "m" })).collect::<Vec<_>>()); o["periode"] = json!(8.0 / 35.0); for x in l { if !voulues.contains(&(x.clone(), sol)) { voulues.push((x, sol)); } } } regl.insert(id, o); }
    let nc = format!("SKY{n_ciel}"); let im = f.murs.get(&nc)?; images.insert("ciel".into(), png(im, &w.palette)); regl.insert("ciel".into(), json!({"net": true, "bord": true}));
    let moyenne = |y: usize| { let mut s = [0u32; 3]; for x in 0..im.l { let p = im.p[y * im.l + x].unwrap_or(0) as usize; for i in 0..3 { s[i] += w.palette[p][i] as u32; } } s.map(|x| x as f64 / im.l as f64 / 255.0) };
    let mut fo = BTreeMap::new(); let mut inst = vec![]; for (i, x) in batiment::formes(&faces, 40.0).into_iter().enumerate() { let n = format!("n{i}"); inst.push(json!({"f": n})); fo.insert(n, x); }
    // un mur dont l'image avance : 35 points par seconde
    for (i, x) in coulent.iter().enumerate() { let n = format!("c{i}"); let l = f.murs.get(&x.peau.image[2..]).map_or(64.0, |m| m.l as f64); for q in batiment::formes(std::slice::from_ref(x), 1e6) { fo.insert(n.clone(), q); } inst.push(json!({"f": n, "m": {"genre": "defile", "h": 0, "k": [35.0 / l, 0.0]}})); }
    // --- le départ, et la porte juste derrière
    let d = c.choses.iter().find(|x| x.genre == 1)?; let la = lacet((d.angle as f64 / 45.0).round() * 45.0f64.to_radians()); let (dx, dz) = (-la.sin(), la.cos()); let (px, pz) = (d.x as f64 * U, -d.y as f64 * U); let zero = |_: u16| 0.0; let sol = plan.entre(px, pz, 0.5, &zero)?.0;
    // un mur plein à moins de r ?
    let mure = |x: f64, z: f64, r: f64| plan.lignes.iter().any(|q| (q.mur || q.derriere < 0 || q.devant < 0) && { let (a, b) = (q.a, q.b); let (dx, dz) = (b[0] - a[0], b[1] - a[1]); let k = (((x - a[0]) * dx + (z - a[1]) * dz) / (dx * dx + dz * dz)).clamp(0.0, 1.0); (a[0] + dx * k - x).hypot(a[1] + dz * k - z) < r });
    let mut porte = [px, sol, pz]; for k in (0..=15).rev() { let e = k as f64 * 0.125; let (x, z) = (px - dx * e, pz - dz * e); if (0..=k).all(|j| { let e = j as f64 * 0.125; !mure(px - dx * e, pz - dz * e, 0.8) && plan.entre(px - dx * e, pz - dz * e, 0.55, &zero).is_some_and(|q| q.0 == sol && q.1 - q.0 > 2.5) }) && plan.entre(x, z, 0.85, &zero).is_some_and(|q| q.0 == sol) { porte = [x, sol, z]; break; } }
    // --- la sortie : devant l'interrupteur (ou la ligne) qui finit le niveau, face à celui qui vient
    let reglages = Reglages { vol: false, flotte: false, largeur: 1.0, hauteur: 56.0 * UH, oeil: 41.0 * UH, marche: 1.5625 / 0.09375 * 35.0 * U, course: 1.5625 / 0.09375 * 35.0 * U / 2.0, saut: 0.0, gravite: 1225.0 * UH, accel_sol: 0.0, accel_air: 0.0, marche_haute: 24.0 * UH, frottement: 0.90625f64.powf(35.0 / 60.0), cote: 0.8 };
    let sortie = [11, 52].iter().find_map(|g| c.traits.iter().filter(|t| t.special == *g).find_map(|t| {
        let (a, b) = (c.points[t.a], c.points[t.b]); let (ax, az, bx, bz) = (a[0] as f64 * U, -a[1] as f64 * U, b[0] as f64 * U, -b[1] as f64 * U); let l = (bx - ax).hypot(bz - az).max(1e-6); let (nx, nz) = (-(bz - az) / l, (bx - ax) / l);
        let (x, z) = ((ax + bx) / 2.0, (az + bz) / 2.0); let pied = |r: f64| plan.entre(x + nx * r, z + nz * r, 0.5, &zero).filter(|q| q.1 - q.0 >= 56.0 * UH);
        // un interrupteur est souvent au fond d'une niche : on marche droit dessus, et la porte se met là où un corps entier la dépasse
        let r0 = [2.0, 1.6, 1.3, 1.0].into_iter().find(|r| pied(*r).is_some())?; let mut k = Corps { p: [x + nx * r0, pied(r0)?.0, z + nz * r0], sol: true, ..Default::default() }; let va = Commande { avance: 127, lacet: nx.atan2(-nz) as f32, ..Default::default() };
        for _ in 0..60 { pas_plan(&mut k, &va, &reglages, &plan, &[], &zero); } let r = ((k.p[0] - x) * nx + (k.p[2] - z) * nz + 0.2).clamp(0.6, 1.8);
        Some(([x + nx * r, pied(r.max(1.0))?.0, z + nz * r], (-nx).atan2(nz).to_degrees())) })).unwrap_or((porte, la.to_degrees()));
    let nv = Niveau { sortie, plan: plan.clone(), depart: [px, sol, pz], lacet: la, porte, secteurs: c.secteurs.iter().map(|s| [s.sol, s.plafond, s.lumiere]).collect(), variantes, sols, sol0: c.secteurs.iter().map(|s| s.f_sol.clone()).collect() };
    let mut h0: Vec<Value> = inits.iter().map(|(h, v)| json!([h, v])).collect(); for (i, s) in c.secteurs.iter().enumerate() { h0.push(json!([h_lumiere(i), s.lumiere as f64 / 255.0])); }
    let decor = json!({"instances": inst, "horloges": h0, "ciel": {"haut": moyenne(0), "horizon": moyenne(im.h / 2), "bas": moyenne(im.h - 1), "image": "ciel", "tours": 1024.0 / im.l as f64, "milieu": 0.78, "hauteur": 0.98}, "penombre": [2.0, 2.5, 2.0], "brouillard": {"couleur": [0, 0, 0], "debut": 900.0, "fin": 1000.0}});
    let _ = Carte { ..c };
    // une porte regarde celui qui arrive : on entre dos à son sens
    let porte_ = |id: &'static str| Porte { id, p: porte, yaw: (la.to_degrees() + 180.0).rem_euclid(360.0) };
    Some((Scene { nom: titre.into(), formes: fo, images, sons: f.sons.clone(), decor, boites: vec![], plan: Some(plan), depart: nv.depart, portes: vec![porte_("seul"), porte_("ensemble"), porte_("couloir"), Porte { id: "sortie", p: sortie.0, yaw: sortie.1.rem_euclid(360.0) }], voyageur: "", commandes: json!([{"id": "agir", "nom": "Tirer"}, {"id": "servir", "nom": "Ouvrir"}]), reglages_images: regl, figures: Some(f.figures.clone()),
        // le corps de Tic : les règles d'ici, donc pas de saut ; son dessin est une figure du jeu (bete.rs)
        tic: nexus_scene::tic::Etre { forme: String::new(), axes: "x,z".into(), r: Reglages { largeur: crate::bete::LARGE * U, hauteur: crate::bete::HAUT * UH, oeil: 20.0 * UH, marche: 3.4, course: 3.4, saut: 0.0, gravite: 1225.0 * UH, marche_haute: 24.0 * UH, ..Default::default() }, ..Default::default() },
        reglages,
        plus: json!({"jeu": true, "balance": {"oeil": 8.0 * UH, "periode": 20.0 / 35.0, "main": [16.0, 64.0 / 35.0]}}), ..Default::default() }, nv))
}
fn droite(x: f64, y: f64, dx: f64, dy: f64) -> [f64; 3] { let g = dx.hypot(dy).max(1e-9); [dy / g, -dx / g, (dy * x - dx * y) / g] }
/// Garde ce qui est à droite : n·p ≥ d.
fn couper(p: &[[f64; 2]], n: [f64; 3]) -> Vec<[f64; 2]> {
    let k = |a: [f64; 2]| n[0] * a[0] + n[1] * a[1] - n[2]; let mut r: Vec<[f64; 2]> = vec![];
    for i in 0..p.len() { let (a, b) = (p[i], p[(i + 1) % p.len()]); let (u, v) = (k(a), k(b)); if u >= -1e-6 { r.push(a); } if u > 1e-6 && v < -1e-6 || u < -1e-6 && v > 1e-6 { let t = u / (u - v); r.push([a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t]); } } r
}

/// Range toutes les petites images dans de grandes pages, et dit pour chaque nom où elle est.
pub fn fonds(w: &Wad, sprites: &[String], sons: &[String]) -> Fonds {
    let mut decoupes: Vec<(String, Image)> = vec![]; for i in w.entre("S_START", "S_END") { let n = w.l[i].0.clone(); if n.len() >= 6 && sprites.iter().any(|s| n.starts_with(s.as_str())) { if let Some(im) = w.image(i) { decoupes.push((n, im)); } } }
    for (n, _, _) in &w.l { let ok = n.starts_with("ST") && !n.starts_with("STEP") || ["WILV", "WINUM", "WIF", "WIOST", "WISCRT2", "WITIME", "WIPCNT", "WICOLON", "WIENTER", "WIMAP0"].iter().any(|p| n.starts_with(p)); if ok && !decoupes.iter().any(|x| x.0 == *n) { if let Some(im) = w.image_nom(n) { if im.l <= 1000 { decoupes.push((n.clone(), im)); } } } }
    decoupes.extend(crate::bete::images(&w.palette)); let sprites = &[sprites, &[crate::bete::NOM.to_string()]].concat();
    let mut ordre: Vec<usize> = (0..decoupes.len()).collect(); ordre.sort_by_key(|i| std::cmp::Reverse((decoupes[*i].1.h, decoupes[*i].1.l)));
    const P: usize = 2048; const J: usize = 2; let mut pages: Vec<Image> = vec![]; let (mut x, mut y, mut h) = (J, J, 0); let mut coupes = vec![Value::Null; decoupes.len()];
    for i in ordre { let im = &decoupes[i].1; if pages.is_empty() { pages.push(Image::vide(P, P)); } if x + im.l + J > P { x = J; y += h + J * 2; h = 0; } if y + im.h + J > P { pages.push(Image::vide(P, P)); x = J; y = J; h = 0; } let g = pages.last_mut().unwrap(); for v in 0..im.h { for u in 0..im.l { g.p[(y + v) * P + x + u] = im.p[v * im.l + u]; } } coupes[i] = json!([pages.len() - 1, x, y, im.l, im.h, im.ox, im.oy]); x += im.l + J * 2; h = h.max(im.h); }
    if let Some(d) = pages.last_mut() { d.h = (y + h + J).div_ceil(64) * 64; d.p.truncate(d.h * P); }
    // une figure : une vue, ou huit ; un rang négatif se lit en miroir
    let mut vues: BTreeMap<String, [Option<i64>; 9]> = BTreeMap::new(); let mut figures: Vec<Vec<i64>> = vec![]; let mut rangs = HashMap::new();
    for (i, (n, _)) in decoupes.iter().enumerate() { let b = n.as_bytes(); let sprite = sprites.iter().any(|s| n.starts_with(s.as_str())) && b.len() >= 6 && b[5].is_ascii_digit(); if sprite { for (k, m) in [(4, 1i64), (6, -1)] { if b.len() >= k + 2 { let v = vues.entry(format!("{}{}", &n[..4], b[k] as char)).or_default(); let r = (b[k + 1] - b'0') as usize; if r < 9 { v[r] = Some(if m > 0 { i as i64 } else { -(i as i64) - 1 }); } } } } else { rangs.insert(n.clone(), figures.len() as u16); figures.push(vec![i as i64]); } }
    for (n, v) in vues { let l = if let Some(x) = v[0] { vec![x] } else { let d = v.iter().flatten().next().copied().unwrap_or(0); (1..9).map(|k| v[k].unwrap_or(d)).collect() }; rangs.insert(n, figures.len() as u16); figures.push(l); }
    let noms: Vec<String> = (0..pages.len()).map(|i| format!("p{i}")).collect(); let pg = pages.iter().enumerate().map(|(i, p)| (format!("p{i}"), png(p, &w.palette))).collect();
    let mut s = BTreeMap::new(); let mut noms_sons = vec![]; for n in sons { let u = n.to_uppercase(); let q = [format!("DS{u}"), "DSPISTOL".into()].into_iter().find(|x| w.rang(x).is_some()).unwrap(); noms_sons.push(if n.is_empty() || u == "NONE" { String::new() } else { q.clone() }); if !n.is_empty() && u != "NONE" && !s.contains_key(&q) { if let Some(b) = w.son(&q) { s.insert(q, b); } } }
    Fonds { murs: w.murs(), pages: pg, figures: json!({"pages": noms, "coupes": coupes, "figures": figures, "m": [U, UH]}), rangs, sons: s, noms_sons }
}
