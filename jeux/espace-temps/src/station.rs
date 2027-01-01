//! La Station spatiale : pièce par pièce depuis 1998, sur sa vraie orbite, et la Terre de ce jour-là dessous (docs/ESPACE-TEMPS.md). Un instant = ce qui est assemblé ; le temps, lui, coule.
use crate::{faces::{Bits, Mur}, lieux::{Lieu, Vise, H_INSTANT}, marche::{self, Murs, Sols}, monde::R, terre::{Cle, Terre}};
use nexus_scene::{forme::{Dessin, Forme, Matiere}, monde::voyageur, pas::{Boite, Corps, Reglages}, serveur::{Porte, Scene}, tic::Etre};
use serde_json::{json, Value};
use std::{collections::{BTreeMap, HashMap, VecDeque}, path::Path, sync::Arc, time::{SystemTime, UNIX_EPOCH}};

const H_PLANETE: u16 = 2; const H_JOUR: u16 = 10; const RAD: f64 = std::f64::consts::PI / 180.0; const RT: f64 = 6_378_137.0; const BORD: f64 = 90.0;
/// Les allures du temps, et jusqu'à laquelle la Terre de près arrive à suivre.
pub const ALLURES: [f64; 3] = [1.0, 10.0, 60.0];
const PAS: f64 = 0.25; const COIN: [f64; 3] = [-14.0, -20.0, -34.0]; const CASES: [usize; 3] = [112, 120, 232];

/// Où passe une porte : (dehors ?, le bas de son milieu, son lacet).
type Seuil = (bool, [f64; 3], f64);
pub struct Station { pub quand: Vec<f64>, orbite: Vec<[f64; 8]>, /** 0 : dedans, 1 : dehors */ murs: [Murs; 2], /** (dates, 0 toujours | 1 de dehors | 2 de dedans, horloge) */ histoires: Vec<(Bits, u8, u16)>, air: Vec<u32>, libres: Vec<Bits>, pub seuils: Vec<Seuil>, equipage: Vec<(String, f64, f64)>, pub terre: Arc<Terre>, pub cibles: Vec<[f64; 3]>, ici: HashMap<String, [f64; 3]> }
/// Un voyageur de la Station : son heure à lui, son allure, de quel côté de la coque il est.
#[derive(Clone)] pub struct Bord { pub base: f64, pub t0: f64, pub vit: f64, pub dehors: bool, pub entre: bool, pub dit: f64, pub la: Vec<(Cle, String)>, /** il change de côté au prochain pas */ pub passe: bool }
impl Bord { pub fn t(&self, heure: f64) -> f64 { self.base + (heure - self.t0) * self.vit } }
pub fn maintenant() -> f64 { SystemTime::now().duration_since(UNIX_EPOCH).map_or(0.0, |d| d.as_secs_f64()) }

/// Le temps sidéral de Greenwich, en degrés.
fn sideral(t: f64) -> f64 { let j = (t - 946_728_000.0) / 86400.0; (280.46061837 + 360.98564736629 * j).rem_euclid(360.0) }
/// Là où le Soleil est au zénith (longitude, latitude), au centième de degré (Astronomical Almanac, formule courte).
pub fn soleil(t: f64) -> (f64, f64) { let n = (t - 946_728_000.0) / 86400.0; let g = (357.528 + 0.9856003 * n) * RAD; let l = (280.460 + 0.9856474 * n + 1.915 * g.sin() + 0.020 * (2.0 * g).sin()) * RAD; let e = (23.439 - 4e-7 * n) * RAD; (autour((e.cos() * l.sin()).atan2(l.cos()) / RAD - sideral(t)), (e.sin() * l.sin()).asin() / RAD) }
fn autour(a: f64) -> f64 { (a + 180.0).rem_euclid(360.0) - 180.0 }
fn sc(a: [f64; 3], b: [f64; 3]) -> f64 { a[0] * b[0] + a[1] * b[1] + a[2] * b[2] }
/// Une boîte qui en laisse voir une autre : la courbe de l'image, comme à la page.
fn ton(x: f64) -> f64 { (x * (2.51 * x + 0.03) / (x * (2.43 * x + 0.59) + 0.14)).clamp(0.0, 1.0).powf(1.0 / 2.2) }

impl Station {
    /// Place et vitesse dans les axes qui ne tournent pas (km), par les éléments les plus proches de cette date ; avant la première, l'orbite de la première.
    fn place(&self, t: f64) -> Option<([f64; 3], [f64; 3])> {
        let k = self.orbite.partition_point(|e| e[0] <= t); let i = if k == 0 { 0 } else if k == self.orbite.len() || t - self.orbite[k - 1][0] < self.orbite[k][0] - t { k - 1 } else { k }; let e = &self.orbite[i]; let t = t.clamp(e[0] - 86400.0 * 20.0, e[0] + 86400.0 * 30.0);
        let o = sgp4::Orbit::from_kozai_elements(&sgp4::WGS72, e[1] * RAD, e[2] * RAD, e[3], e[4] * RAD, e[5] * RAD, e[6] * std::f64::consts::PI / 720.0).ok()?; let c = sgp4::Constants::new(sgp4::WGS72, sgp4::iau_epoch_to_sidereal_time, (e[0] - 946_728_000.0) / (365.25 * 86400.0), e[7], o).ok()?; let q = c.propagate(sgp4::MinutesSinceEpoch((t - e[0]) / 60.0)).ok()?; Some((q.position, q.velocity))
    }
    /// Les huit nombres de la planète (docs/SCENE.md), et la hauteur du Soleil sur le zénith de la Station (sinus).
    pub fn planete(&self, t: f64) -> ([f64; 8], f64) {
        let (p, v) = self.place(t).unwrap_or(([6790.0, 0.0, 0.0], [0.0, 4.7, 6.0])); let r = sc(p, p).sqrt(); let y = p.map(|x| x / r); let s = sideral(t); let lat = y[2].asin(); let lon = y[1].atan2(y[0]); let n = [-lat.sin() * lon.cos(), -lat.sin() * lon.sin(), lat.cos()]; let e = [-lon.sin(), lon.cos(), 0.0];
        let (sl, sa) = soleil(t); let (a, d) = ((sl + s) * RAD, sa * RAD); ([autour(lon / RAD - s), lat / RAD, r * 1000.0 - RT, sc(v, e).atan2(sc(v, n)) / RAD, sl, sa, s, 0.0], sc(y, [d.cos() * a.cos(), d.cos() * a.sin(), d.sin()]))
    }
    /// Ce que le client doit savoir pour la dessiner d'ici la prochaine fois : chaque nombre et son allure.
    pub fn ciel(&self, b: &Bord, heure: f64) -> Vec<Value> {
        let t = b.t(heure); let ((p, j), (q, k)) = (self.planete(t), self.planete(t + b.vit)); let mut h: Vec<Value> = (0..7).map(|i| { let d = if i == 1 || i == 2 || i == 5 { q[i] - p[i] } else { autour(q[i] - p[i]) }; json!([H_PLANETE + i as u16, p[i], heure, d]) }).collect();
        let f = |s: f64| (ton(0.36 * (s + 0.08).clamp(0.03, 1.0)) / ton(0.36)).clamp(0.0, 1.0); h.push(json!([H_JOUR, f(j), heure, f(k) - f(j)])); h
    }
    fn montre(&self, x: &(Bits, u8, u16), i: usize, dehors: bool) -> bool { x.0 >> i & 1 != 0 && (x.1 == 0 || (x.1 == 1) == dehors) }
    /// Ce qui change d'un état (instant, côté de la coque) à l'autre ; `de` : None, tout dire.
    pub fn bascule(&self, de: Option<(usize, bool)>, a: (usize, bool), heure: f64) -> Vec<Value> { let mut h = vec![json!([H_INSTANT, a.0, heure, 0])]; h.extend(self.histoires.iter().filter_map(|x| { let n = self.montre(x, a.0, a.1); de.is_none_or(|d| self.montre(x, d.0, d.1) != n).then(|| json!([x.2, n as u8, heure, 0])) })); h }
    pub fn murs(&self, dehors: bool) -> &Murs { &self.murs[dehors as usize] }
    /// Avant les premiers habitants, rien où entrer : on est dehors.
    pub fn fermee(i: usize) -> bool { i < 2 }
    fn case(p: [f64; 3]) -> Option<usize> { let k: [i64; 3] = std::array::from_fn(|a| ((p[a] - COIN[a]) / PAS).floor() as i64); (0..3).all(|a| k[a] >= 0 && k[a] < CASES[a] as i64).then(|| (k[1] as usize * CASES[2] + k[2] as usize) * CASES[0] + k[0] as usize) }
    fn centre(c: usize) -> [f64; 3] { [c % CASES[0], c / CASES[0] / CASES[2], c / CASES[0] % CASES[2]].iter().enumerate().map(|(a, k)| COIN[a] + (*k as f64 + 0.5) * PAS).collect::<Vec<_>>().try_into().unwrap() }
    fn air(&self, c: usize, i: usize) -> bool { let k = self.air[c]; k != 0 && self.libres[k as usize - 1] >> i & 1 != 0 }
    /// Est-il dans l'air de la Station, à cet instant ? `p` : ses pieds. Une case de marge : sa place ne tombe pas au milieu des cases.
    pub fn dedans(&self, p: [f64; 3], i: usize, oeil: f64) -> bool { let m = [p[0], p[1] + oeil, p[2]]; (0..27).any(|n| Self::case([m[0] + (n % 3 - 1) as f64 * PAS, m[1] + (n / 3 % 3 - 1) as f64 * PAS, m[2] + (n / 9 - 1) as f64 * PAS]).is_some_and(|c| self.air(c, i))) }
    #[cfg(test)] fn case_libre(&self, p: [f64; 3], i: usize) -> bool { Self::case([p[0], p[1] + 0.25, p[2]]).is_some_and(|c| self.air(c, i)) }
    /// La place libre la plus proche, de ce côté-là de la coque.
    pub fn proche(&self, p: [f64; 3], i: usize, dehors: bool, r: &Reglages) -> Option<[f64; 3]> {
        let m = [p[0], p[1] + r.oeil, p[2]]; let d = |q: [f64; 3]| (0..3).map(|a| (q[a] - m[a]).powi(2)).sum::<f64>();
        if !dehors { return (0..self.air.len()).filter(|c| self.air(*c, i)).map(Self::centre).min_by(|a, b| d(*a).total_cmp(&d(*b))).map(|q| [q[0], q[1] - r.oeil, q[2]]); }
        // dehors : de quoi s'éloigner d'au moins trente mètres sans rien toucher
        let g = &self.murs[1]; let q: Bits = 1 << i; let libre = |p: [f64; 3]| !g.dedans([p[0], p[1] - r.oeil, p[2]], r, q); let sortie = |p: [f64; 3]| (0..6).any(|k| (1..40).all(|n| { let mut x = p; x[k / 2] += (n as f64) * 0.75 * if k % 2 == 0 { 1.0 } else { -1.0 }; libre(x) }));
        for e in 0..60 { let e = e as f64 * 0.5; let n = (e * 8.0) as usize * 4 + 1; for k in 0..n { let y = 1.0 - 2.0 * (k as f64 + 0.5) / n as f64; let a = k as f64 * 2.399963; let s = (1.0 - y * y).sqrt(); let x: [f64; 3] = [m[0] + e * s * a.cos(), m[1] + e * y, m[2] + e * s * a.sin()]; if x.iter().all(|v| v.abs() < BORD - 2.0) && libre(x) && sortie(x) { return Some([x[0], x[1] - r.oeil, x[2]]); } } } None
    }
    /// Où il passe quand il change de côté : dehors, au-dessus de l'endroit ; dedans, la pièce la plus proche.
    pub fn de_l_autre_cote(&self, p: [f64; 3], i: usize, dehors: bool, r: &Reglages) -> Option<[f64; 3]> { self.proche(if dehors { [p[0], p[1] + 5.0, p[2]] } else { p }, i, dehors, r) }
    pub fn a_bord(&self, t: f64) -> Vec<&str> { self.equipage.iter().filter(|e| e.1 <= t && t < e.2).map(|e| e.0.as_str()).collect() }
    /// Les photos de la Terre qu'il lui faut : de loin partout où porte la vue, de près là où l'on passe.
    pub fn voulus(&self, b: &Bord, heure: f64) -> Vec<Cle> {
        let t = b.t(heure); let (p, _) = self.planete(t + 4.0 * b.vit); let jour = Terre::jour(t); let (lon, lat) = (p[0], p[1]); let mut v: Vec<(f64, Cle)> = vec![];
        for (taille, loin, n) in [(20i16, 21.0, 17usize), (5, 8.0, 14)] { if taille == 5 && (b.vit > 10.0 || !b.entre) { continue; } let mut l = vec![]; let m = taille as f64;
            for y in 0..180 / taille { for x in 0..360 / taille { let (o, h) = (x * taille - 180, 90 - y * taille); let dx = autour(o as f64 + m / 2.0 - lon); let la = lat.clamp(h as f64 - m, h as f64); let lo = (dx.abs() - m / 2.0).max(0.0) * RAD; let c = (lat * RAD).sin() * (la * RAD).sin() + (lat * RAD).cos() * (la * RAD).cos() * lo.cos(); let d = c.clamp(-1.0, 1.0).acos() / RAD; if d < loin { l.push((d, Cle { lon: o, lat: h, taille: taille as u8, jour })); } } }
            l.sort_by(|a, b| a.0.total_cmp(&b.0)); l.truncate(n); v.extend(l); }
        v.into_iter().map(|x| x.1).collect()
    }
}
/// L'orbite du jour : les éléments publiés toutes les quelques heures (CelesTrak), pour que « aujourd'hui » le reste.
pub fn rafraichir(l: &mut Vec<[f64; 8]>, d: &Path) {
    let f = d.join("station.json"); let vieux = std::fs::metadata(&f).and_then(|m| m.modified()).ok().and_then(|m| m.elapsed().ok()).is_none_or(|e| e.as_secs() > 12 * 3600);
    if vieux { if let Some(b) = crate::terre::prendre("https://celestrak.org/NORAD/elements/gp.php?CATNR=25544&FORMAT=json") { if serde_json::from_slice::<Value>(&b).is_ok_and(|v| elements(&v).is_some()) { let _ = std::fs::write(&f, b); } } }
    if let Some(e) = std::fs::read(&f).ok().and_then(|b| serde_json::from_slice::<Value>(&b).ok()).and_then(|v| elements(&v)) { if l.last().is_none_or(|x| e[0] > x[0] + 3600.0) { l.push(e); } }
}
fn elements(v: &Value) -> Option<[f64; 8]> {
    let o = v.get(0)?; let n = |k: &str| o[k].as_f64().filter(|x| x.is_finite()); let s = o["EPOCH"].as_str()?; let p = |a: usize, b: usize| s.get(a..b)?.parse::<f64>().ok(); let (a, m, j) = (p(0, 4)? as i64, p(5, 7)? as i64, p(8, 10)? as i64); let y = if m <= 2 { a - 1 } else { a }; let c = y.div_euclid(400); let z = y - c * 400; let k = (153 * (m + if m > 2 { -3 } else { 9 }) + 2) / 5 + j - 1; let jours = c * 146097 + z * 365 + z / 4 - z / 100 + k - 719468;
    let t = jours as f64 * 86400.0 + p(11, 13)? * 3600.0 + p(14, 16)? * 60.0 + s.get(17..)?.trim_end_matches('Z').parse::<f64>().ok()?; let m = n("MEAN_MOTION")?; if !(15.0..16.5).contains(&m) || o["NORAD_CAT_ID"].as_i64()? != 25544 || (t - maintenant()).abs() > 86400.0 * 60.0 { return None; } Some([t, n("INCLINATION")?, n("RA_OF_ASC_NODE")?, n("ECCENTRICITY")?, n("ARG_OF_PERICENTER")?, n("MEAN_ANOMALY")?, m, n("BSTAR")?])
}

/// Là où l'on tient, à chaque instant, en partant de la première pièce habitée : une case d'un quart de mètre, et toutes ses dates.
fn airs(murs: &[Mur], n: usize, r: &Reglages, ici: &HashMap<String, [f64; 3]>) -> (Vec<u32>, Vec<Bits>) {
    let total = CASES[0] * CASES[1] * CASES[2]; let (mut air, mut libres) = (vec![0u32; total], vec![]); let d = [r.largeur / 2.0, r.hauteur / 2.0, r.largeur / 2.0];
    let pres: Vec<([usize; 3], [usize; 3], Bits)> = murs.iter().filter_map(|m| { let mut a = [0; 3]; let mut b = [0; 3]; for k in 0..3 { let x = ((m.a[k] as f64 - d[k] - COIN[k]) / PAS - 0.5).floor() as i64 + 1; let y = ((m.b[k] as f64 + d[k] - COIN[k]) / PAS - 0.5).ceil() as i64; if y <= 0 || x >= CASES[k] as i64 { return None; } a[k] = x.max(0) as usize; b[k] = (y as usize).min(CASES[k]); } Some((a, b, m.quand)) }).collect();
    let mut avant: Vec<usize> = vec![]; for i in 0..n { if Station::fermee(i) { continue; } let q: Bits = 1 << i;
        if i > 2 && pres.iter().all(|p| (p.2 >> i & 1) == (p.2 >> (i - 1) & 1)) { for c in &avant { libres[air[*c] as usize - 1] |= q; } continue; }
        let mut plein = vec![false; total]; for (a, b, k) in &pres { if k & q == 0 { continue; } for y in a[1]..b[1] { for z in a[2]..b[2] { let o = (y * CASES[2] + z) * CASES[0]; plein[o + a[0]..o + b[0]].fill(true); } } }
        let depart = Station::case(ici["Unity"]).unwrap(); let depart = (0..2000).map(|k| depart + k % 5 + k / 5 % 5 * CASES[0]).find(|c| !plein[*c]).expect("Unity est pleine"); let mut f = VecDeque::from([depart]); plein[depart] = true; avant.clear();
        while let Some(c) = f.pop_front() { avant.push(c); if air[c] == 0 { libres.push(0); air[c] = libres.len() as u32; } libres[air[c] as usize - 1] |= q; let (x, z, y) = (c % CASES[0], c / CASES[0] % CASES[2], c / CASES[0] / CASES[2]); let mut va = |ok: bool, e: usize| if ok && !plein[e] { plein[e] = true; f.push_back(e); }; va(x > 0, c.wrapping_sub(1)); va(x + 1 < CASES[0], c + 1); va(z > 0, c.wrapping_sub(CASES[0])); va(z + 1 < CASES[2], c + CASES[0]); va(y > 0, c.wrapping_sub(CASES[0] * CASES[2])); va(y + 1 < CASES[1], c + CASES[0] * CASES[2]); } }
    (air, libres)
}

pub fn station(d: &Path, etat: &Path) -> R<Lieu> {
    let d = d.join("station"); let lis = |f: &str| std::fs::read(d.join(f)).map_err(|e| format!("station/{f} : {e}")); let j: Value = serde_json::from_slice(&lis("station.json")?).map_err(|e| e.to_string())?; let l = |v: &Value| v.as_array().cloned().unwrap_or_default(); let x = |v: &Value| v.as_f64().unwrap_or(0.0); let trois = |v: &Value| -> [f64; 3] { std::array::from_fn(|k| x(&v[k])) };
    let quand: Vec<f64> = l(&j["instants"]).iter().map(x).collect(); let n = quand.len(); if n < 3 || n > 128 { return Err("station : instants".into()); } let noms: Vec<String> = l(&j["noms"]).iter().map(|v| v.as_str().unwrap_or("").into()).collect(); let defaut = n - 1;
    let histoires: Vec<(Bits, u8, u16)> = l(&j["histoires"]).iter().map(|v| (Bits::from_str_radix(v[0].as_str().unwrap_or("0"), 16).unwrap_or(0), x(&v[1]) as u8, x(&v[2]) as u16)).collect(); let par: HashMap<u16, (Bits, u8)> = histoires.iter().map(|h| (h.2, (h.0, h.1))).collect();
    let reglages = Reglages { largeur: 0.5, hauteur: 0.5, oeil: 0.25, marche: 1.9, course: 3.4, accel_air: 2.6, gravite: 0.0, marche_haute: 0.0, vol: true, flotte: true, ..Default::default() };
    // les parois : celles des pièces quand on est dedans, la coque quand on est dehors ; et le bout du monde
    let (mut m, mut temporaires) = ([vec![], vec![]], vec![]); for v in l(&j["murs"]) { let (q, cote) = *par.get(&(x(&v[7]) as u16)).ok_or("station : mur sans histoire")?; let mur = Mur { a: std::array::from_fn(|k| x(&v[k]) as f32), b: std::array::from_fn(|k| x(&v[k + 3]) as f32), quand: q }; temporaires.push(marche::boite(&mur, x(&v[7]) as u16)); m[(cote == 1) as usize].push(mur); }
    let mut boites: Vec<Boite> = vec![]; for k in 0..3 { for s in [-1.0f32, 1.0] { let b = BORD as f32; let (mut a, mut z) = ([-b - 3.0; 3], [b + 3.0; 3]); if s < 0.0 { z[k] = -b } else { a[k] = b } let w = Mur { a, b: z, quand: !0 }; boites.push(marche::boite(&w, 0)); m[0].push(w); m[1].push(w); } }
    let ici: HashMap<String, [f64; 3]> = j["ici"].as_object().map(|o| o.iter().map(|(k, v)| (k.clone(), trois(v))).collect()).unwrap_or_default(); let (air, libres) = airs(&m[0], n, &reglages, &ici); let [dedans, dehors] = m;
    let mut orbite: Vec<[f64; 8]> = lis("orbite.bin")?.chunks_exact(64).map(|c| std::array::from_fn(|k| f64::from_le_bytes(c[k * 8..k * 8 + 8].try_into().unwrap()))).collect(); let _ = std::fs::create_dir_all(etat); rafraichir(&mut orbite, etat); let equipage = l(&j["equipage"]).iter().map(|v| (v[0].as_str().unwrap_or("").to_string(), x(&v[1]), x(&v[2]))).collect();
    let rang = |t: f64| quand.iter().position(|q| *q >= t).unwrap_or(defaut); let v = |id, nom: &str, instant| Vise { id, nom: nom.into(), instant };
    let portes = vec![v("station", "La Station spatiale", defaut), v("coupole", "La Coupole de la Station", defaut), v("station-dehors", "La Station, vue de dehors", defaut), v("station-2000", "La Station, premier équipage", rang(973_160_000.0)), v("station-1998", "Zarya, novembre 1998", 1)];
    let seuils: Vec<Seuil> = vec![(false, [0.0, -1.25, -0.9], 180.0), (false, [6.43, -3.25, -0.25], 180.0), (true, [26.0, 5.0, 46.0], 331.0), (false, [0.0, -0.6, -20.0], 180.0), (true, [8.5, -1.5, 0.0], 322.0)];
    let images: BTreeMap<String, Vec<u8>> = l(&j["images"]).iter().map(|v| format!("mur{}", x(v))).chain(["terre", "nuit", "etoiles"].map(String::from)).map(|k| Ok((k.clone(), lis(&format!("{k}.png"))?))).collect::<R<_>>()?;
    let mut formes = BTreeMap::from([("voyageur".to_string(), voyageur())]); let mut inst = vec![]; let mut octets = 0; for f in l(&j["formes"]) { let nom = f["f"].as_str().unwrap_or("").to_string(); let b = lis(&format!("{nom}.glb"))?; octets += b.len(); let mut g = Dessin::new(); let (a, z) = (trois(&f["a"]).map(|x| x as f32), trois(&f["b"]).map(|x| x as f32)); g.couleur = [150, 155, 162]; g.boite(a, z, 0.0); formes.insert(nom.clone(), Forme { matieres: vec![Matiere::new("coque", 0.0, 1.0)], niveaux: vec![g], brute: Some(b), ..Default::default() }); inst.push(json!({"f": nom, "p": [0, 0, 0]})); }
    let s = Station { quand, orbite, murs: [Murs::new(dedans), Murs::new(dehors)], histoires, air, libres, seuils, equipage, terre: Terre::new(etat.join("terre")), cibles: vec![[1.75, 0.6, -0.9], [6.43, -1.9, 1.0], [24.6, 5.6, 46.6], [0.9, 1.2, -19.0], [7.4, -0.9, 1.0]], ici };
    // chaque étape se regarde de jour : l'heure de cette date-là où la Station passe au soleil
    let quand: Vec<f64> = s.quand.iter().map(|q| { let l: Vec<f64> = (0..94).map(|m| s.planete(q + m as f64 * 60.0).1).collect(); let haut = l.iter().cloned().fold(f64::MIN, f64::max); q + 60.0 * (0..93).find(|m| l[*m] > haut * 0.8 && l[m + 1] > l[*m]).unwrap_or(0) as f64 }).collect(); let s = Station { quand, ..s };
    let b = Bord { base: maintenant(), t0: 0.0, vit: 1.0, dehors: false, entre: false, dit: -1.0, la: vec![], passe: false }; let mut base = s.bascule(None, (defaut, false), 0.0); base.extend(s.ciel(&b, 0.0)); let base: Vec<Value> = base.iter().map(|v| json!([v[0], v[1]])).collect();
    let marques = l(&j["marques"]); let decor = json!({"instances": inst, "horloges": base, "lumieres": [{"genre": "soleil", "dir": [-0.4, -0.7, 0.5], "couleur": [1.0, 0.97, 0.92], "force": 4.2}], "brouillard": {"couleur": [0.0, 0.0, 0.0], "debut": 5000.0, "fin": 9000.0},
        "ciel": {"haut": [0.004, 0.005, 0.01], "horizon": [0.02, 0.03, 0.05], "bas": [0.12, 0.2, 0.34], "planete": {"h": H_PLANETE, "rayon": RT, "aplati": 0.0033528, "jour": "terre", "nuit": "nuit", "etoiles": "etoiles"}},
        "cibles": s.cibles.iter().enumerate().map(|(i, p)| json!({"id": format!("temps{i}"), "p": p, "r": 0.35, "texte": "Changer le temps"})).collect::<Vec<_>>()});
    let bilan = format!("station : {n} dates, {} formes, {} Mo, {} parois, {} histoires, {} m³ où flotter, orbite jusqu'au {}", inst.len(), octets >> 20, temporaires.len(), s.histoires.len(), (s.libres.iter().filter(|b| *b >> defaut & 1 != 0).count() as f64 * PAS.powi(3)) as u32, crate::terre::date(s.orbite.last().unwrap()[0]));
    let (_, q, yaw) = s.seuils[0]; let depart = [0.0, -0.25, 0.5];
    let scene = Scene { nom: "La Station spatiale".into(), formes, images, decor, boites, temporaires, temps: json!({"h": H_INSTANT, "noms": noms, "marques": marques.iter().map(|m| json!({"i": m[0], "nom": m[1]})).collect::<Vec<_>>()}), reglages: reglages.clone(), depart, portes: portes.iter().zip(&s.seuils).map(|(v, s)| Porte { id: v.id, p: s.1, yaw: s.2 }).collect(), voyageur: "voyageur", commandes: json!([]), tic: Etre { accueille: false, ..Default::default() }, ..Default::default() };
    Ok(Lieu { nom: "station", noms, portes, porte: (q, yaw), depart, murs: Murs::default(), sols: Sols { jeu: 0.0, n: 0, c: 1.0, demi: 0.0, l: vec![] }, horloges: HashMap::new(), reglages, vol: None, defaut, scene: Some(scene), bilan, scene_temps: marques.iter().map(|m| (x(&m[0]) as usize, m[1].as_str().unwrap_or("").to_string())).collect(), borne: q, station: Some(s) })
}
pub fn corps(p: [f64; 3], v: [f64; 3]) -> Corps { Corps { p, v, ..Default::default() } }

#[cfg(test)] mod essais { use super::*;
    fn lieu() -> Lieu { station(&std::path::PathBuf::from(std::env::var("DONNEES").unwrap()), &std::env::temp_dir().join("essai-station")).unwrap() }
    /// Les pièces où l'on peut aller, date par date ; et jamais d'air qui fuit hors de la Station.
    #[test] fn pieces() { let l = lieu(); let s = l.station.as_ref().unwrap(); println!("{}", l.bilan); let va = |n: &str, i: usize| s.dedans([s.ici[n][0], s.ici[n][1] - 0.25, s.ici[n][2]], i, 0.25);
        for i in (2..l.noms.len()).step_by(4).chain([l.defaut]) { let mut v: Vec<&str> = s.ici.keys().map(|k| k.as_str()).filter(|n| va(n, i)).collect(); v.sort(); println!("{:22} {:4} m³ {v:?}", l.noms[i], (s.libres.iter().filter(|b| *b >> i & 1 != 0).count() as f64 * PAS.powi(3)) as u32); }
        for (n, q) in &s.ici { let q = [q[0], q[1] - 0.25, q[2]]; let p = s.proche(q, l.defaut, false, &l.reglages).unwrap(); let d = (0..3).map(|a| (p[a] - q[a]).powi(2)).sum::<f64>().sqrt(); println!("{n} : à {d:.2} m"); assert!(d < 1.2, "{n} ne s'atteint pas aujourd'hui"); }
        for z in -4..5 { let mut o = String::new(); for y in 0..18 { let c = [6.43, -3.2 + y as f64 * 0.125 - 0.25, z as f64 * 0.25]; o.push(if s.case_libre(c, l.defaut) { '.' } else { '#' }); } println!("coupole z {:5.2}, du hublot (y -3,2) vers le haut : {o}", z as f64 * 0.25); } assert!(!va("Coupole", 20) && !va("Kibo", 20) && va("Zvezda", 5));
        for (c, k) in s.air.iter().enumerate() { if *k != 0 { let p = Station::centre(c); assert!((0..3).all(|a| p[a] > COIN[a] + 1.0 && p[a] < COIN[a] + CASES[a] as f64 * PAS - 1.0), "l'air fuit en {p:?}, {}", l.noms[s.libres[*k as usize - 1].trailing_zeros() as usize]); } } }
    /// L'orbite, face à la trajectoire publiée à Houston (GPS de la Station) et au Soleil du calendrier.
    #[test] fn orbite() { let l = lieu(); let s = l.station.as_ref().unwrap(); let f = std::env::var("OEM").map(|f| std::fs::read_to_string(f).unwrap()).unwrap_or_default(); let mut pire = 0.0f64; let mut n = 0; for x in f.lines() { let v: Vec<f64> = x.split_whitespace().filter_map(|a| a.parse().ok()).collect(); if v.len() < 4 { continue; } let (p, _) = s.place(v[0]).unwrap(); pire = pire.max((0..3).map(|k| (p[k] - v[k + 1]).powi(2)).sum::<f64>().sqrt()); n += 1; } println!("{n} instants, pire écart {pire:.1} km"); assert!(pire < 60.0);
        let (o, a) = soleil(1_593_217_800.0 - 86400.0 * 6.0); assert!((a - 23.43).abs() < 0.02, "{o} {a}"); let (p, _) = s.planete(s.quand[1]); assert!(p[2] > 180e3 && p[2] < 420e3, "{p:?}"); let (q, _) = s.planete(maintenant()); assert!(q[2] > 390e3 && q[2] < 445e3, "{q:?}"); }
}
