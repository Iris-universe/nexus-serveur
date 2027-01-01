//! Les lieux de l'espace-temps, cuits une fois au lancement. Ajouter un lieu = une ligne dans `tous` (et ses portes).
use crate::{faces::*, forme, marche::{self, Murs, Sols, MARCHE}, monde::*};
use nexus_scene::{forme::Forme, monde::voyageur, pas::{Boite, Reglages}, serveur::{Porte, Scene}, tic::Etre};
use serde_json::{json, Value};
use std::{collections::{BTreeMap, HashMap}, path::Path};

/// L'horloge qui dit à quel instant on est (son rang), et celle du chemin de ce qui vole. Celles des faces suivent.
pub const H_INSTANT: u16 = 1; pub const H_CHEMIN: u16 = 2; const H_PALES: u16 = 3; const H_FACES: u16 = 16;
/// Une porte vise un lieu ET une date.
#[derive(Clone)] pub struct Vise { pub id: &'static str, pub nom: String, pub instant: usize }
/// Ce qui se joue pour de vrai, à sa vitesse, sur un lieu : `d` secondes, puis ça recommence.
pub struct Vol { pub duree: f64, /** le chemin parcouru, tous les dixièmes de seconde */ pub loin: Vec<f64>, pub pales: [f64; 2], pub pas: f64 }
pub struct Lieu { pub nom: &'static str, pub noms: Vec<String>, pub portes: Vec<Vise>, pub porte: ([f64; 3], f64), pub depart: [f64; 3], pub murs: Murs, pub sols: Sols, pub horloges: HashMap<Bits, u16>, pub reglages: Reglages, pub vol: Option<Vol>, pub defaut: usize, pub scene: Option<Scene>, pub bilan: String, /** les dates qu'on propose d'un mot */ pub scene_temps: Vec<(usize, String)>, pub borne: [f64; 3], /** sans pesanteur, et le temps y coule (station.rs) */ pub station: Option<crate::station::Station> }

/// Un anneau de sol, en cases de `c` mètres jusqu'à `demi` ; vide au milieu jusqu'à `trou`.
struct Anneau { c: f64, n: usize, trou: f64, niveaux: &'static [u8], /** hauteurs arrondies à tant de décimètres, couleurs à tant de crans : de loin, rien ne s'y voit et tout se réunit */ rond: (i16, u8) }
/// `y0` : l'altitude qui vaut zéro ici. `place` : la place d'un lieu fin (demi-côtés, premier instant) : le bâti grossier s'y efface.
fn sol(g: &Gros, r: &Repere, a: &Anneau, y0: f64, quand: &[f64], place: Option<([f64; 2], usize)>) -> Sol {
    let (n, c) = (a.n, a.c); let demi = n as f64 * c / 2.0; let (mut hs, mut cs, mut qs): (Vec<Vec<i16>>, Vec<Vec<[u8; 3]>>, Vec<Bits>) = (vec![], vec![], vec![]);
    for (t, &q) in quand.iter().enumerate() {
        if t > 0 && !g.change(quand[t - 1], q) && place.is_none_or(|p| p.1 != t) { *qs.last_mut().unwrap() |= 1 << t; continue; }
        let (mut h, mut co) = (vec![i16::MIN; n * n], vec![[96u8, 94, 88]; n * n]);
        for niv in a.niveaux { for (b, y, k) in g.colonnes(*niv, q) {
            let p: [[f64; 2]; 4] = [(b[0], b[1]), (b[2], b[1]), (b[2], b[3]), (b[0], b[3])].map(|(x, z)| r.ici(x, z)); let bo = |a: usize| (p.iter().map(|q| q[a]).fold(f64::MAX, f64::min), p.iter().map(|q| q[a]).fold(f64::MIN, f64::max)); let ((x0, x1), (z0, z1)) = (bo(0), bo(1)); if x1 < -demi || x0 > demi || z1 < -demi || z0 > demi { continue; }
            let hy0 = |h: i16| (h as f64 / a.rond.0 as f64).round() as i16 * a.rond.0; let k = k.map(|x| { let q = a.rond.1; (x / q).saturating_mul(q).saturating_add(q / 2) }); let ix = |v: f64| (((v + demi) / c).max(0.0) as usize).min(n - 1); let hy = hy0(((y - y0) * 10.0).round().clamp(-30000.0, 30000.0) as i16);
            for z in ix(z0)..=ix(z1) { for x in ix(x0)..=ix(x1) { let m = [(x as f64 + 0.5) * c - demi, (z as f64 + 0.5) * c - demi]; if m[0].abs().max(m[1].abs()) < a.trou { continue; }
                let mut s = 0; for i in 0..4 { let (a, b) = (p[i], p[(i + 1) % 4]); s += if (b[0] - a[0]) * (m[1] - a[1]) - (b[1] - a[1]) * (m[0] - a[0]) >= 0.0 { 1 } else { -1 }; } if s != 4 && s != -4 { continue; }
                let i = z * n + x; h[i] = match place { Some((d, de)) if t >= de && m[0].abs() < d[0] && m[1].abs() < d[1] => hy.min(0), _ => hy }; co[i] = k; } } } }
        hs.push(h); cs.push(co); qs.push(1 << t); }
    // une case que personne ne couvre prend le sol d'à côté : jamais de trou
    for (h, co) in hs.iter_mut().zip(&mut cs) { for i in 0..n * n { if h[i] != i16::MIN { continue; } let (x, z) = (i % n, i / n); let m = [(x as f64 + 0.5) * c - demi, (z as f64 + 0.5) * c - demi]; if m[0].abs().max(m[1].abs()) < a.trou { continue; } let v = if x > 0 && h[i - 1] != i16::MIN { Some(i - 1) } else if z > 0 && h[i - n] != i16::MIN { Some(i - n) } else { None }; if let Some(v) = v { h[i] = h[v]; co[i] = co[v]; } else { h[i] = 0; } } }
    Sol { d: [n, n], h: hs, c: cs, quand: qs }
}
/// Les anneaux au-delà de la marche : on les voit, on n'y va pas.
fn lointain(g: &Gros, r: &Repere, l: &[Anneau], y0: f64, quand: &[f64], bas: i16) -> Vec<Face> {
    let mut v = vec![]; for a in l { let s = sol(g, r, a, y0, quand, None); let demi = a.n as f64 * a.c / 2.0; let mut f = vec![]; s.faces(a.c as f32, [-demi as f32; 2], bas, &mut f);
        // le milieu, où rien n'est posé, ne se dessine pas
        let t = a.trou as f32 - 0.01; v.extend(f.into_iter().filter(|f| f.axe != 1 || f.a[0] < -t || f.a[1] < -t || f.b[0] > t || f.b[1] > t || f.ou.abs() > 1e-3)); } v
}

struct Pret { faces: Vec<Face>, murs: Vec<Mur>, sols: Sols, porte: [f64; 3], yaw: f64 }
struct Decor { ciel: Value, soleil: [f64; 3], force: f64, teinte: [f64; 3], brume: Value }
#[allow(clippy::too_many_arguments)]
fn monter(nom: &'static str, titre: &str, p: Pret, d: Decor, noms: Vec<String>, marques: Vec<(usize, &str)>, portes: Vec<Vise>, defaut: usize, reglages: Reglages, vol: Option<(Vol, Vec<[f32; 3]>, BTreeMap<String, Forme>, [usize; 2])>) -> Lieu {
    let n = noms.len(); let tous: Bits = if n >= 128 { !0 } else { (1 << n) - 1 }; let mut horloges: HashMap<Bits, u16> = HashMap::new();
    for q in p.faces.iter().map(|f| f.quand).chain(p.murs.iter().map(|m| m.quand)) { if q != tous { let k = H_FACES + horloges.len() as u16; horloges.entry(q).or_insert(k); } }
    let h = |q: Bits| if q == tous { 0 } else { horloges[&q] }; let nf = p.faces.len(); let mut formes = BTreeMap::from([("voyageur".to_string(), voyageur())]); let mut inst = vec![];
    for (i, c) in forme::carres(p.faces, 64.0).iter().enumerate() { let k = format!("c{i}"); inst.push(json!({"f": k, "p": [0, 0, 0]})); let loin = c[0].a[0].abs().max(c[0].a[1].abs()).max(20.0); formes.insert(k, forme::forme(c, loin / 12_000.0, &h)); }
    let (fixes, temporaires): (Vec<_>, Vec<_>) = p.murs.iter().partition(|m| m.quand == tous); let mut boites: Vec<Boite> = fixes.iter().map(|m| marche::boite(m, 0)).collect(); let temporaires: Vec<Boite> = temporaires.iter().map(|m| marche::boite(m, h(m.quand))).collect();
    // le bout du monde : on ne le dépasse pas
    let mut murs = p.murs.clone(); let b = (p.sols.demi - 3.0) as f32; for s in [-1.0f32, 1.0] { let (a, z) = if s < 0.0 { (-b - 3.0, -b) } else { (b, b + 3.0) }; for (a, z) in [([a, -100.0, -b - 3.0], [z, 400.0, b + 3.0]), ([-b - 3.0, -100.0, a], [b + 3.0, 400.0, z])] { let m = Mur { a, b: z, quand: tous }; boites.push(marche::boite(&m, 0)); murs.push(m); } }
    let bilan = format!("{nom} : {n} dates, {nf} faces en {} morceaux, {} murs ({} qui changent), {} histoires", inst.len(), murs.len(), temporaires.len(), horloges.len());
    // ce que chaque horloge vaut tant que rien n'est dit : la date par défaut
    let mut base = vec![json!([H_INSTANT, defaut]), json!([H_CHEMIN, 0])]; base.extend(horloges.iter().map(|(q, h)| json!([h, (q >> defaut & 1) as u8])));
    let (c, s) = (p.yaw.to_radians().cos(), p.yaw.to_radians().sin()); let q = p.porte; // la borne du temps, à droite de celui qui arrive : pour les jeux qui n'ont pas encore le ruban
    let borne = [q[0] - c * 2.6 + s * 1.5, q[1], q[2] - s * 2.6 - c * 1.5]; let borne = [borne[0], p.sols.proche([borne[0], q[1], borne[2]], tous, &|_| true).map_or(q[1], |p| p[1] - 0.01), borne[2]];
    let mut decor = json!({"instances": inst, "horloges": base, "lumieres": [{"genre": "soleil", "dir": d.soleil, "couleur": d.teinte, "force": d.force}], "ciel": d.ciel, "brouillard": d.brume, "cibles": [{"id": "temps", "p": [borne[0], borne[1] + 1.1, borne[2]], "r": 0.6, "texte": "Changer de date"}]});
    formes.insert("borne".into(), Forme::new(vec![nexus_scene::forme::Matiere::new("borne", 0.3, 0.5), nexus_scene::forme::Matiere::new("lueur", 0.0, 0.6).lueur([1.0, 0.62, 0.25], 1.4)], |d, _| { d.teinte(0x2a3242).boite([-0.09, 0.0, -0.09], [0.09, 1.05, 0.09], 0.02); d.en(1).teinte(0xffb454).boite([-0.16, 1.05, -0.05], [0.16, 1.17, 0.05], 0.02); })); decor["instances"].as_array_mut().unwrap().push(json!({"f": "borne", "p": borne, "yaw": p.yaw}));
    let vol = vol.map(|(v, chemin, f, quels)| { decor["chemins"] = json!([{"h": H_CHEMIN, "points": chemin, "droit": true}]); let l: Vec<&String> = f.keys().collect(); decor["convois"] = json!(l); decor["motifs"] = json!((0..8).map(|i| json!([H_PALES + i, (0..8).map(|k| (k == i) as u8).collect::<Vec<_>>(), 0.02])).collect::<Vec<_>>()); let _ = quels; formes.extend(f); v });
    let temps = json!({"h": H_INSTANT, "noms": noms, "marques": marques.iter().map(|(i, n)| json!({"i": i, "nom": n})).collect::<Vec<_>>()}); let depart = [q[0] - s * -2.0, q[1] + 0.05, q[2] - c * 2.0];
    let scene = Scene { nom: titre.into(), formes, decor, boites, temporaires, temps, reglages: reglages.clone(), depart, portes: portes.iter().map(|v| Porte { id: v.id, p: q, yaw: p.yaw }).collect(), voyageur: "voyageur", commandes: json!([]), tic: Etre { accueille: nom == "paris", ..Default::default() }, ..Default::default() };
    Lieu { nom, noms, portes, porte: (q, p.yaw), depart, murs: Murs::new(murs), sols: p.sols, horloges, reglages, vol, defaut, scene: Some(scene), bilan, scene_temps: marques.iter().map(|(i, n)| (*i, n.to_string())).collect(), borne, station: None }
}
/// Une place dégagée à toutes ces dates, la plus proche d'ici, la plus plate possible sur 5 m. Sa hauteur est celle du plus haut des sols qui l'entourent : on n'y arrive jamais les pieds dans une bosse.
fn degagee(s: &Sol, c: f64, autour: [f64; 2], libre: &dyn Fn(usize, usize) -> bool) -> [f64; 3] {
    let n = s.d[0] as i64; let demi = n as f64 * c / 2.0; let r = (2.5 / c).ceil() as i64; let k = |v: f64| ((v + demi) / c) as i64; let (cx, cz) = (k(autour[0]), k(autour[1]));
    for ecart in [1, 2, 4, 10] { let mut m: Option<(f64, [f64; 3])> = None;
        for z in 20..n - 20 { for x in 20..n - 20 { let d = ((x - cx) as f64).hypot((z - cz) as f64) * c; if d > 25.0 || m.is_some_and(|m| m.0 <= d) { continue; } let (mut a, mut b, mut bon) = (i16::MAX, i16::MIN, true);
            for j in -r..=r { for i in -r..=r { let q = ((z + j) * n + x + i) as usize; for h in &s.h { a = a.min(h[q]); b = b.max(h[q]); } bon &= libre((x + i) as usize, (z + j) as usize); } } if bon && b - a <= ecart { m = Some((d, [(x as f64 + 0.5) * c - demi, b as f64 / 10.0, (z as f64 + 0.5) * c - demi])); } } }
        if let Some(m) = m { return m.1; } }
    panic!("aucune place dégagée autour de {autour:?}")
}
fn vise(id: &'static str, nom: &str, instant: usize) -> Vise { Vise { id, nom: nom.into(), instant } }

// --- Paris : du Moyen Âge à aujourd'hui, autour de Notre-Dame ----------------------------------------------------------------
fn paris(d: &Path) -> R<Lieu> {
    const Y0: f64 = 34.0; let nd = Fin::lire(&d.join("notre-dame.b4"))?; let mut g = Gros::default(); for f in ["paris", "paris-rues"] { g.charger(&d.join(format!("socle/{f}.s4")))?; }
    let vieux = [1450, 1600, 1700, 1800, 1830, 1850, 1870, 1890, 1910, 1930, 1950, 1965, 1980, 1995]; let mut quand: Vec<f64> = vieux.iter().map(|a| an(*a, 1, 2)).collect(); let k0 = quand.len(); let fin0 = vieux.iter().position(|a| *a >= 1864).unwrap(); quand.extend((0..nd.d[3]).map(|i| nd.debut + nd.pas * (i as f64 + 0.5)));
    let mut noms: Vec<String> = vieux.iter().map(|a| if *a < 1800 { format!("vers {a}") } else { a.to_string() }).collect(); noms.extend(quand[k0..].iter().map(|t| { let (a, m) = date(*t); if (4..=9).contains(&m) { format!("été {a}") } else { let a = if m >= 10 { a } else { a - 1 }; format!("hiver {a}-{}", a + 1) } }));
    let bl = Bloc::new([nd.d[0], nd.d[1], nd.d[2]], nd.d[3], nd.pleins()); let bits = move |i: usize| if i == 0 { (fin0..=k0).fold(0, |a: Bits, x| a | 1 << x) } else { 1 << (k0 + i) };
    let c = nd.c; let cf = c as f32; let coin = [-(nd.d[0] as f32) * cf / 2.0, -4.0, -(nd.d[2] as f32) * cf / 2.0]; let (mut faces, mut murs) = (vec![], vec![]); bl.faces(cf, coin, &nd.couleurs, &bits, &mut faces); bl.murs(cf, coin, &bits, &mut murs);
    // les cases du sol sont celles du lieu fin : même taille, même alignement
    let r = Repere::new(nd.lon, nd.lat, nd.cap, TERRE); let n = 412 + nd.d[0] % 2; let impair = [nd.d[0] % 2, nd.d[2] % 2]; let decale = [0.0, if impair[1] != impair[0] { c / 2.0 } else { 0.0 }]; let r2 = r; let place = Some(([nd.d[0] as f64 * c / 2.0, nd.d[2] as f64 * c / 2.0], fin0));
    // une demi-case d'écart en z : on déplace le lieu fin plutôt que de couper les cases
    if decale[1] != 0.0 { for f in &mut faces { let z = decale[1] as f32; if f.axe == 2 { f.ou += z } else { f.a[1] += z; f.b[1] += z } } for m in &mut murs { m.a[2] += decale[1] as f32; m.b[2] += decale[1] as f32; } }
    let s = sol(&g, &r2, &Anneau { c, n, trou: 0.0, niveaux: &[15, 16, 17], rond: (1, 4) }, Y0, &quand, place); let demi = n as f64 * c / 2.0; s.faces(cf, [-demi as f32; 2], -600, &mut faces); s.murs(cf, [-demi as f32; 2], -60.0, &mut murs);
    let l = [Anneau { c: c * 4.0, n: 412, trou: demi, niveaux: &[14, 15, 16], rond: (10, 16) }, Anneau { c: c * 16.0, n: 412, trou: demi * 4.0, niveaux: &[11, 12, 13, 14], rond: (30, 24) }, Anneau { c: c * 128.0, n: 206, trou: demi * 16.0, niveaux: &[7, 8, 9, 10, 11], rond: (100, 32) }]; faces.extend(lointain(&g, &r2, &l, Y0, &quand, -900));
    let o = [((demi + coin[0] as f64) / c).round() as usize, ((demi + coin[2] as f64 + decale[1]) / c).round() as usize]; let dedans = |t: usize| if t < fin0 { None } else { Some(t.saturating_sub(k0)) };
    let place = degagee(&s, c, [0.0, -118.0], &|x, z| !(x >= o[0] && z >= o[1] && x < o[0] + bl.d[0] && z < o[1] + bl.d[2]));
    let sols = Sols::new(&s, c, quand.len(), Some((&bl, o, coin[1], &dedans)), 4, [place[0], place[2] + 2.0], -6.5);
    let rang = |a: i64, m: i64| quand.iter().position(|t| *t > an(a, m, 1)).unwrap_or(quand.len() - 1); let feu = k0 + 37; let auj = quand.len() - 1; let _ = rang;
    Ok(monter("paris", "Paris, dans le temps", Pret { faces, murs, sols, porte: place, yaw: 180.0 }, Decor { ciel: json!({"haut": [0.26, 0.38, 0.56], "horizon": [0.72, 0.77, 0.8], "bas": [0.4, 0.39, 0.36]}), soleil: [0.58, -0.7, 0.5], force: 3.2, teinte: [1.0, 0.91, 0.76], brume: json!({"couleur": [0.7, 0.76, 0.8], "debut": 1500.0, "fin": 22000.0}) },
        noms, vec![(0, "1450"), (5, "1850"), (k0, "2001"), (feu - 1, "avant l'incendie"), (feu, "après l'incendie"), (auj, "aujourd'hui")],
        vec![vise("aujourd-hui", "Notre-Dame, aujourd'hui", auj), vise("2001", "Notre-Dame, 2001", k0), vise("incendie", "Notre-Dame, après l'incendie", feu), vise("1450", "Paris vers 1450", 0)], auj, Reglages { marche_haute: MARCHE as f64 + 0.03, ..Default::default() }, None))
}

// --- Mars : le troisième vol d'Ingenuity, à sa vitesse --------------------------------------------------------------------------
fn mars(d: &Path) -> R<Lieu> {
    let v = Fin::lire(&d.join("vol3.b4"))?; let mut g = Gros::default(); for f in ["r-jezero", "jezero-sol"] { g.charger(&d.join(format!("socle/{f}.s4")))?; } let (l, h, p) = (v.d[0], v.d[1], v.d[2]); let c = v.c as f32;
    // le sol en colonnes ; ce qui a du vide dessous (le rover) en vraies cases
    let mut haut = vec![0u8; l * p]; let mut col = vec![0u8; l * p]; let mut cou = vec![0u8; l * p]; for (a, b, m) in v.pleins() { for z in a[2]..b[2] { for x in a[0]..b[0] { let i = z * l + x; col[i] += (b[1] - a[1]) as u8; if b[1] as u8 > haut[i] { haut[i] = b[1] as u8; cou[i] = m; } } } }
    let creux: Vec<usize> = (0..l * p).filter(|i| col[*i] != haut[*i]).collect(); let bo = |f: &dyn Fn(usize) -> usize| (creux.iter().map(|i| f(*i)).min().unwrap_or(0).saturating_sub(4), creux.iter().map(|i| f(*i)).max().unwrap_or(0) + 5); let ((x0, x1), (z0, z1)) = (bo(&|i| i % l), bo(&|i| i / l)); let (x1, z1) = (x1.min(l), z1.min(p));
    let coin = [-(l as f32) * c / 2.0, 0.0, -(p as f32) * c / 2.0]; let (mut faces, mut murs) = (vec![], vec![]);
    let bl = Bloc::new([x1 - x0, h, z1 - z0], 1, v.pleins().filter(|(a, b, _)| a[0] < x1 && b[0] > x0 && a[2] < z1 && b[2] > z0).map(|(a, b, m)| ([a[0].max(x0) - x0, a[1], a[2].max(z0) - z0, 0], [b[0].min(x1) - x0, b[1], b[2].min(z1) - z0, 1], m)));
    let duree = v.pas * v.d[3] as f64; let n = (duree / 5.0) as usize; let tous: Bits = (1 << n) - 1; let o = [coin[0] + x0 as f32 * c, 0.0, coin[2] + z0 as f32 * c]; let mut fb = vec![]; bl.faces(c, o, &v.couleurs, &|_| tous, &mut fb); faces.extend(fb.into_iter().filter(|f| f.axe == 1 || f.ou > o[f.axe as usize] + 0.01 && f.ou < o[f.axe as usize] + (if f.axe == 0 { x1 - x0 } else { z1 - z0 }) as f32 * c - 0.01)); bl.murs(c, o, &|_| tous, &mut murs);
    // sous le rover, les colonnes n'ont que leur pied : le bloc fait le reste
    let hs: Vec<i16> = (0..l * p).map(|i| { let (x, z) = (i % l, i / l); if x >= x0 && x < x1 && z >= z0 && z < z1 { 0 } else { haut[i] as i16 } }).collect(); let s = Sol { d: [l, p], h: vec![hs], c: vec![cou.iter().map(|m| v.couleurs[*m as usize]).collect()], quand: vec![tous] };
    let (mut fs, mut ms) = (vec![], vec![]); s.faces(c, [coin[0], coin[2]], 0, &mut fs); s.murs(c, [coin[0], coin[2]], -100.0, &mut ms); let k = |v: f32| v * 10.0 * c; // les hauteurs y sont en cases
    let trou = |x: f32, z: f32| x > o[0] && z > o[2] && x < o[0] + (x1 - x0) as f32 * c && z < o[2] + (z1 - z0) as f32 * c;
    faces.extend(fs.into_iter().filter_map(|mut f| { match f.axe { 1 => { if trou((f.a[0] + f.b[0]) / 2.0, (f.a[1] + f.b[1]) / 2.0) && f.ou == 0.0 { return None; } f.ou = k(f.ou) } 0 => { f.a[0] = k(f.a[0]); f.b[0] = k(f.b[0]) } _ => { f.a[1] = k(f.a[1]); f.b[1] = k(f.b[1]) } } Some(f) })); murs.extend(ms.into_iter().map(|mut m| { m.b[1] = k(m.b[1]); m }));
    // autour : le cratère vu d'orbite
    let y0 = -2571.0; let r = Repere::new(v.lon, v.lat, v.cap, MARS); let demi = [l as f64 * v.c / 2.0, p as f64 * v.c / 2.0]; let quand = vec![v.debut; 1]; let mut loin = vec![];
    for a in [Anneau { c: 1.0, n: 400, trou: 0.0, niveaux: &[15, 16, 17], rond: (2, 8) }, Anneau { c: 8.0, n: 400, trou: 200.0, niveaux: &[12, 13, 14, 15], rond: (10, 12) }, Anneau { c: 100.0, n: 300, trou: 1600.0, niveaux: &[8, 9, 10, 11, 12], rond: (100, 12) }] { let mut s = sol(&g, &r, &a, y0, &quand, None); s.quand = vec![tous]; let dm = a.n as f64 * a.c / 2.0;
        // sous le lieu fin, le grossier descend d'un mètre et demi : il ne perce jamais
        if a.trou == 0.0 { for i in 0..a.n * a.n { let (x, z) = ((i % a.n) as f64 + 0.5 - dm, (i / a.n) as f64 + 0.5 - dm); if x.abs() < demi[0] && z.abs() < demi[1] { s.h[0][i] = -30; } } } let mut f = vec![]; s.faces(a.c as f32, [-dm as f32; 2], -900, &mut f); let t = a.trou as f32 - 0.01; loin.extend(f.into_iter().filter(|f| f.axe != 1 || a.trou == 0.0 || f.a[0] < -t || f.a[1] < -t || f.b[0] > t || f.b[1] > t)); } faces.extend(loin);
    // l'hélicoptère : sa place, dixième par dixième, puis ses pales
    let corps: Vec<[f64; 3]> = (0..v.d[3]).map(|t| { let q = v.trajets.l.iter().find(|x| x.forme == 0 && !x.dessus && t >= x.debut as usize && t < (x.debut + x.duree) as usize).map(|x| x.place((t - x.debut as usize) as u16)).unwrap_or([0; 3]); q.map(|x| x as f64) }).collect();
    let lisse: Vec<[f64; 3]> = (0..corps.len()).map(|t| { let (a, b) = (t.saturating_sub(3), (t + 4).min(corps.len())); std::array::from_fn(|i| corps[a..b].iter().map(|q| q[i]).sum::<f64>() / (b - a) as f64) }).collect();
    let ici = |q: [f64; 3]| [(q[0] * v.c) as f32 + coin[0], (q[1] * v.c) as f32, (q[2] * v.c) as f32 + coin[2]]; let mut chemin = vec![ici(lisse[0])]; let mut loin = vec![0.0f64]; for q in &lisse[1..] { let a = *chemin.last().unwrap(); let b = ici(*q); let e = ((b[0] - a[0]).powi(2) + (b[1] - a[1]).powi(2) + (b[2] - a[2]).powi(2)).sqrt() as f64; let der = *loin.last().unwrap(); if e > 0.004 { chemin.push(b); loin.push(der + e); } else { loin.push(der); } }
    let pose = |f: usize| -> [f32; 3] { let x = v.trajets.l.iter().find(|x| x.forme == f as u32 && !x.dessus).unwrap(); let (q, b) = (x.place(0), corps[x.debut as usize]); std::array::from_fn(|i| ((q[i] as f64 - b[i]) * v.c) as f32) };
    let mut morceau = |f: usize, quand: u16| -> Vec<(Vec<Face>, u16)> { let a = &v.trajets.formes[f]; let d = a.d().map(|x| x as usize); let b = Bloc::new([d[0], d[1], d[2]], 1, a.feuilles().filter(|n| n.m & 63 != 0).map(|n| (n.p.map(|x| x as usize), n.q.map(|x| x as usize), n.m & 63))); let mut l = vec![]; b.faces(c, if f == 0 { [0.0; 3] } else { pose(f) }, &v.couleurs, &|_| 1, &mut l); vec![(l, quand)] };
    // arrêté : une seule pose ; en vol : huit poses qui se suivent, montrées tour à tour par le jeu lui-même
    let ens = |l: Vec<(Vec<Face>, u16)>| { let l: Vec<Face> = l.into_iter().flat_map(|(f, q)| f.into_iter().map(move |mut x| { x.quand = q as Bits; x })).collect(); forme::forme(&l, 0.0, &|q| q as u16) };
    let mut arrete = morceau(0, 0); arrete.extend(morceau(1, 0)); arrete.extend(morceau(9, 0)); let mut vole = morceau(0, 0); for i in 0..8 { vole.extend(morceau(1 + i, H_PALES + i as u16)); vole.extend(morceau(9 + i, H_PALES + i as u16)); } let formes = BTreeMap::from([("arrete".to_string(), ens(arrete)), ("vole".to_string(), ens(vole))]);
    let en_l_air: Vec<usize> = (0..corps.len()).filter(|t| corps[*t][1] > corps[0][1] + 1.0).collect(); let pales = [en_l_air[0] as f64 * v.pas - 5.0, *en_l_air.last().unwrap() as f64 * v.pas + 2.0];
    // on arrive à dix mètres de lui, le vol devant soi ; les sols, sur une grille plus lâche que les cases
    let pas = 0.5; let nn = (demi[0].min(demi[1]) * 2.0 / pas) as usize; let dm = nn as f64 * pas / 2.0; let hg: Vec<i16> = (0..nn * nn).map(|i| { let (x, z) = ((i % nn) as f64 * pas - dm, (i / nn) as f64 * pas - dm); let (a, b) = (((x + demi[0]) / v.c) as usize, ((z + demi[1]) / v.c) as usize); let mut m = 0; for j in 0..18 { for i in 0..18 { m = m.max(haut[(b + j).saturating_sub(4).min(p - 1) * l + (a + i).saturating_sub(4).min(l - 1)]); } } (m as f64 * v.c * 10.0).ceil() as i16 }).collect();
    let gs = Sol { d: [nn, nn], h: vec![hg], c: vec![vec![]], quand: vec![tous] }; let q = ici(corps[0]); let place = degagee(&gs, pas, [q[0] as f64 + 5.0, q[2] as f64 + 10.0], &|_, _| true); let mut sols = Sols::new(&gs, pas, n, None, 6, [place[0], place[2]], -1e9);
    sols.jeu = 1.0; let noms = (0..n).map(|i| format!("25 avril 2021, vol à {} s", i * 5)).collect();
    let vol = Vol { duree, loin, pales, pas: v.pas }; let _ = tous;
    Ok(monter("mars", "Mars, le cratère Jezero", Pret { faces, murs, sols, porte: place, yaw: 0.0 }, Decor { ciel: json!({"haut": [0.5, 0.36, 0.26], "horizon": [0.72, 0.52, 0.36], "bas": [0.42, 0.28, 0.2]}), soleil: [-0.45, -0.75, -0.3], force: 2.4, teinte: [1.0, 0.92, 0.82], brume: json!({"couleur": [0.7, 0.5, 0.35], "debut": 1500.0, "fin": 25000.0}) },
        noms, vec![(1, "décollage"), (10, "au plus loin"), (17, "atterrissage")], vec![vise("vol-mars", "Mars, le vol d'Ingenuity", 0)], 0, Reglages { gravite: 6.8, marche_haute: 0.55, ..Default::default() }, Some((vol, chemin, formes, [0, 1]))))
}

// --- Lausanne : la Riponne et la cathédrale, cinq cartes ouvertes ------------------------------------------------------------------
fn lausanne(d: &Path) -> R<Lieu> {
    let mut g = Gros::default(); for f in ["lausanne", "lausanne-rues", "lausanne-place"] { g.charger(&d.join(format!("socle/{f}.s4")))?; } let r = Repere::new(6.63395, 46.52295, 0.0, TERRE);
    let mut quand = vec![]; for b in g.bords(17) { if b > an(2000, 1, 1) && quand.last().is_none_or(|x: &f64| b - x > 86400.0 * 45.0) { quand.push(b + 86400.0); } } let avant = quand.first().map_or(an(2025, 1, 1), |b| b - 86400.0 * 40.0); quand.insert(0, avant); let mois = ["janvier", "février", "mars", "avril", "mai", "juin", "juillet", "août", "septembre", "octobre", "novembre", "décembre"];
    let noms: Vec<String> = quand.iter().enumerate().map(|(i, t)| { let (a, m) = date(*t); if i == 0 { format!("avant {} {a}", mois[m as usize - 1]) } else { format!("{} {a}", mois[m as usize - 1]) } }).collect(); let c = 1.0; let n = 400; let demi = 200.0; let y0 = 500.0; let (mut faces, mut murs) = (vec![], vec![]);
    let s = sol(&g, &r, &Anneau { c, n, trou: 0.0, niveaux: &[15, 16, 17, 18], rond: (2, 12) }, y0, &quand, None); s.faces(c as f32, [-demi as f32; 2], -900, &mut faces); s.murs(c as f32, [-demi as f32; 2], -100.0, &mut murs);
    faces.extend(lointain(&g, &r, &[Anneau { c: 4.0, n: 400, trou: 200.0, niveaux: &[14, 15, 16], rond: (10, 16) }, Anneau { c: 16.0, n: 400, trou: 800.0, niveaux: &[11, 12, 13, 14], rond: (30, 24) }, Anneau { c: 128.0, n: 250, trou: 3200.0, niveaux: &[9, 10, 11], rond: (100, 32) }], y0, &quand, -3000));
    let place = degagee(&s, c, [-70.0, -110.0], &|_, _| true); let sols = Sols::new(&s, c, quand.len(), None, 4, [place[0], place[2]], -1e9); let auj = quand.len() - 1; let marques = noms.iter().enumerate().take(9).map(|(i, _)| (i, "")).collect();
    Ok(monter("lausanne", "Lausanne, la Riponne", Pret { faces, murs, sols, porte: place, yaw: 135.0 }, Decor { ciel: json!({"haut": [0.26, 0.38, 0.56], "horizon": [0.72, 0.77, 0.8], "bas": [0.4, 0.39, 0.36]}), soleil: [0.5, -0.75, -0.42], force: 3.2, teinte: [1.0, 0.91, 0.76], brume: json!({"couleur": [0.7, 0.76, 0.8], "debut": 1500.0, "fin": 22000.0}) },
        noms, marques, vec![vise("lausanne", "Lausanne, la Riponne", auj)], auj, Reglages { marche_haute: 0.95, ..Default::default() }, None))
}
/// `etat` : où garder ce qui arrive en route (les photos de la Terre).
pub fn tous(d: &Path, etat: &Path) -> R<Vec<Lieu>> { std::thread::scope(|s| { let l = [s.spawn(|| paris(d)), s.spawn(|| mars(d)), s.spawn(|| lausanne(d)), s.spawn(|| crate::station::station(d, etat))]; l.into_iter().map(|t| t.join().map_err(|_| "un lieu n'a pas pu être cuit".to_string())?).collect() }) }
