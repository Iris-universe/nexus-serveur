//! Des morceaux de la Terre, demandés en route : la photo de ce jour-là prise par les satellites de la NASA (GIBS, domaine public), et les lumières de la nuit (Black Marble). Gardés sur le disque, dans une limite.
use sha2::{Digest, Sha256};
use std::{collections::{HashMap, HashSet, VecDeque}, path::PathBuf, process::Command, sync::{Arc, Condvar, Mutex}, time::{Duration, Instant}};

/// Un morceau : son coin nord-ouest, son côté en degrés, et le jour (jours depuis 1970 ; 0 : la Terre sans nuages, avant le premier de ces satellites).
#[derive(Clone, Copy, PartialEq, Eq, Hash, Debug)] pub struct Cle { pub lon: i16, pub lat: i16, pub taille: u8, pub jour: i32 }
#[derive(Default)] struct Etat { file: VecDeque<Cle>, pris: HashSet<Cle>, pret: HashMap<Cle, String>, octets: HashMap<String, Arc<Vec<u8>>>, ordre: VecDeque<Cle>, rate: HashMap<Cle, Instant> }
pub struct Terre { ou: PathBuf, e: Mutex<Etat>, il_y_en_a: Condvar }
const COTE: u32 = 1024; const GARDES: usize = 260; const DISQUE: u64 = 400 << 20; const TERRA: i32 = 11011; const SNPP: i32 = 16770; const NOAA20: i32 = 18444;

/// Une adresse, par le curl du système : 25 secondes, 4 Mo au plus.
pub fn prendre(url: &str) -> Option<Vec<u8>> { let o = Command::new("curl").args(["-sSfL", "--max-time", "25", "--max-filesize", "4000000", "--proto", "=https", "-A", "nexus-espace-temps", url]).output().ok()?; (o.status.success() && !o.stdout.is_empty()).then_some(o.stdout) }
pub fn date(t: f64) -> String { let z = (t / 86400.0).floor() as i64 + 719468; let e = z.div_euclid(146097); let d = z - e * 146097; let y = (d - d / 1460 + d / 36524 - d / 146096) / 365; let n = d - (365 * y + y / 4 - y / 100); let m = (5 * n + 2) / 153; let (j, m) = (n - (153 * m + 2) / 5 + 1, if m < 10 { m + 3 } else { m - 9 }); format!("{:04}-{m:02}-{j:02}", y + e * 400 + (m <= 2) as i64) }

impl Terre {
    pub fn new(ou: PathBuf) -> Arc<Terre> { let _ = std::fs::create_dir_all(&ou); let t = Arc::new(Terre { ou, e: Mutex::default(), il_y_en_a: Condvar::new() }); t.ranger(); for _ in 0..8 { let t = t.clone(); std::thread::spawn(move || t.travailler()); } t }
    /// Le jour de la photo qu'on voit à cet instant : la veille tant que le satellite n'a pas fini son tour.
    pub fn jour(t: f64) -> i32 { let j = (t.min(crate::station::maintenant() - 30.0 * 3600.0) / 86400.0).floor() as i32; if j < TERRA { 0 } else { j } }
    /// Ce qu'on a déjà, parmi ce qu'on veut ; le reste part en file, le plus utile d'abord. Ce que plus personne ne veut ne se demande pas.
    pub fn vouloir(&self, l: &[Cle]) -> Vec<(Cle, String)> {
        let mut e = self.e.lock().unwrap(); let e = &mut *e; if e.file.len() > 200 { for k in std::mem::take(&mut e.file) { e.pris.remove(&k); } } let mut r = vec![];
        for k in l { if let Some(s) = e.pret.get(k) { r.push((*k, s.clone())); } else if !e.pris.contains(k) && e.rate.get(k).is_none_or(|t| t.elapsed() > Duration::from_secs(60)) { e.pris.insert(*k); e.file.push_back(*k); self.il_y_en_a.notify_one(); } } r
    }
    pub fn fichier(&self, s: &str) -> Option<Arc<Vec<u8>>> { self.e.lock().unwrap().octets.get(s).cloned() }
    fn travailler(&self) { loop { let k = { let mut e = self.e.lock().unwrap(); loop { if let Some(k) = e.file.pop_front() { break k; } e = self.il_y_en_a.wait(e).unwrap(); } }; let b = self.faire(&k); let mut e = self.e.lock().unwrap(); let e = &mut *e; e.pris.remove(&k); match b { None => { e.rate.insert(k, Instant::now()); } Some(b) => { let s = hex::encode(Sha256::digest(&b)); e.rate.remove(&k); e.octets.insert(s.clone(), Arc::new(b)); e.pret.insert(k, s); e.ordre.push_back(k); while e.ordre.len() > GARDES { if let Some(s) = e.ordre.pop_front().and_then(|k| e.pret.remove(&k)) { if !e.pret.values().any(|x| *x == s) { e.octets.remove(&s); } } } } } } }
    fn faire(&self, k: &Cle) -> Option<Vec<u8>> {
        let f = self.ou.join(format!("{}_{}_{}_{}d.jpg", k.lon, k.lat, k.taille, k.jour)); if let Ok(b) = std::fs::read(&f) { if b.len() > 1000 { return Some(b); } }
        let g = |couche: &str, jour: &str| (0..3).find_map(|n| { if n > 0 { std::thread::sleep(Duration::from_millis(700 * n)); } let b = prendre(&format!("https://gibs.earthdata.nasa.gov/wms/epsg4326/best/wms.cgi?SERVICE=WMS&REQUEST=GetMap&VERSION=1.1.1&SRS=EPSG:4326&STYLES=&WIDTH={COTE}&HEIGHT={COTE}&FORMAT=image/jpeg&LAYERS={couche}{jour}&BBOX={},{},{},{}", k.lon, k.lat - k.taille as i16, k.lon + k.taille as i16, k.lat))?; image::load_from_memory_with_format(&b, image::ImageFormat::Jpeg).ok().map(|i| i.to_rgb8()).filter(|i| i.dimensions() == (COTE, COTE)) });
        let n = self.ou.join(format!("nuit_{}_{}_{}.jpg", k.lon, k.lat, k.taille)); let nuit = match std::fs::read(&n).ok().and_then(|b| image::load_from_memory_with_format(&b, image::ImageFormat::Jpeg).ok()) { Some(i) => i.to_rgb8(), None => { let i = g("VIIRS_Black_Marble", "&TIME=2016-01-01")?; if let Some(b) = jpeg(&i, 88) { let _ = std::fs::write(&n, b); } i } };
        let photo = |j: i32| g(if j >= NOAA20 { "VIIRS_NOAA20_CorrectedReflectance_TrueColor" } else if j >= SNPP { "VIIRS_SNPP_CorrectedReflectance_TrueColor" } else { "MODIS_Terra_CorrectedReflectance_TrueColor" }, &format!("&TIME={}", date(j as f64 * 86400.0)));
        let noir = |p: &image::Rgb<u8>| p.0.iter().all(|c| *c < 9); let mut jour = if k.jour == 0 { g("BlueMarble_NextGeneration", "")? } else { photo(k.jour)? };
        // entre deux passages, ou en panne, le satellite laisse une bande vide : le passage du lendemain, sinon de la veille
        if k.jour != 0 { for d in [1, -1, 2] { if jour.pixels().filter(|p| noir(p)).count() < 2500 { break; } if k.jour + d < TERRA { continue; } if let Some(a) = photo(k.jour + d) { // le bord de la bande est mâché par la compression : on reprend aussi les points d'à côté
            let bords = fondre(&jour.pixels().map(noir).collect::<Vec<_>>(), 1024.0 * 0.4 / k.taille as f32);
            for ((p, q), m) in jour.pixels_mut().zip(a.pixels()).zip(bords) { if noir(q) { continue; } for c in 0..3 { p.0[c] = (p.0[c] as f32 * (1.0 - m) + q.0[c] as f32 * m).round() as u8; } } } } }
        let mut i = image::RgbImage::new(COTE, COTE * 2); image::imageops::replace(&mut i, &jour, 0, 0); for (x, y, p) in nuit.enumerate_pixels() { let v = ((*p.0.iter().max().unwrap() as f32 - 18.0).max(0.0) * 1.08) as u8; i.put_pixel(x, y + COTE, image::Rgb([v; 3])); } let b = jpeg(&i, 84)?; let _ = std::fs::write(&f, &b); if k.lon % 40 == 0 { self.ranger(); } Some(b)
    }
    /// Le disque ne grossit pas : les plus vieux s'en vont.
    fn ranger(&self) { let Ok(d) = std::fs::read_dir(&self.ou) else { return }; let mut l: Vec<_> = d.flatten().filter_map(|f| { let m = f.metadata().ok()?; Some((m.modified().ok()?, m.len(), f.path())) }).collect(); let mut n: u64 = l.iter().map(|x| x.1).sum(); l.sort(); for (_, o, f) in l { if n < DISQUE { break; } if std::fs::remove_file(f).is_ok() { n -= o; } } }
}
fn jpeg(i: &image::RgbImage, q: u8) -> Option<Vec<u8>> { let mut b = vec![]; image::codecs::jpeg::JpegEncoder::new_with_quality(&mut b, q).encode_image(i).ok()?; Some(b) }
#[cfg(test)] #[test] fn dates() { assert_eq!(date(0.0), "1970-01-01"); assert_eq!(date(951_350_400.0), "2000-02-24"); assert_eq!(date(1_276_041_600.0), "2010-06-09"); assert_eq!((date(TERRA as f64 * 86400.0), date(SNPP as f64 * 86400.0), date(NOAA20 as f64 * 86400.0)), ("2000-02-24".into(), "2015-12-01".into(), "2020-07-01".into())); }
/// Ce qu'on prend de l'autre jour, de 0 à 1 : tout dans la bande vide, puis de moins en moins sur `large` points autour. Une tache sombre isolée n'est pas une bande.
fn fondre(vide: &[bool], large: f32) -> Vec<f32> {
    let n = COTE as usize; let r = large as usize;
    // la somme sur une fenêtre, dans un sens puis dans l'autre ; au bord, la fenêtre est plus courte
    let flou = |v: &[f32], r: usize| { let mut v = v.to_vec(); for (pas, rang) in [(1, n), (n, 1)] { let mut o = vec![0.0; n * n]; for l in 0..n { let a = |i: usize| l * rang + i * pas; let mut s: f64 = (0..r.min(n)).map(|i| v[a(i)] as f64).sum(); for i in 0..n { if i + r < n { s += v[a(i + r)] as f64; } if i > r { s -= v[a(i - r - 1)] as f64; } o[a(i)] = (s / ((i + r).min(n - 1) + 1 - i.saturating_sub(r)) as f64) as f32; } } v = o; } v };
    let brut: Vec<f32> = vide.iter().map(|v| *v as u8 as f32).collect(); let pres = flou(&brut, 5); let vraie: Vec<f32> = flou(&brut, 4).iter().map(|x| (*x > 0.6) as u8 as f32).collect();
    // élargie de la moitié du flou, elle reste entière là où il n'y a rien
    let large = flou(&vraie, r); let pleine: Vec<f32> = large.iter().map(|x| (*x > 0.02) as u8 as f32).collect(); let doux = flou(&pleine, r);
    (0..n * n).map(|i| if vide[i] || pres[i] > 0.25 { 1.0 } else { let x = ((doux[i] - 0.15) / 0.7).clamp(0.0, 1.0); x * x * (3.0 - 2.0 * x) }).collect()
}
#[cfg(test)] mod fondu {
    use super::*;
    #[test] fn sans_couture() { let n = COTE as usize; let v: Vec<bool> = (0..n * n).map(|i| (400..520).contains(&(i % n)) || i == 700 * n + 900).collect(); let f = fondre(&v, 40.0); let l = &f[300 * n..301 * n];
        assert!((400..520).all(|x| l[x] == 1.0)); assert!(l[0] == 0.0 && l[700] == 0.0 && l[900] == 0.0); assert!(l[..300].iter().all(|x| *x == 0.0), "trop large"); assert!(l.windows(2).map(|w| (w[0] - w[1]).abs()).fold(0.0, f32::max) < 0.25, "{:?}", &l[340..400]); assert!(l[385] > 0.5 && l[330] < l[370]); }
}
