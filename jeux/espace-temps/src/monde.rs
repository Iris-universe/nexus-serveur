//! Lire les vrais fichiers du ploxion : un lieu fin (.b4) et le grossier autour (.s4), à n'importe quelle date.
use espace_temps_coeur::{b4::{self, champ, Bout}, socle::{self, Rect, Tuile}, trajet::Trajets};
use std::{collections::HashMap, path::Path};

pub type R<T = ()> = Result<T, String>;
pub fn lire(f: &Path) -> R<Vec<u8>> { std::fs::read(f).map_err(|e| format!("{} : {e}", f.display())) }
pub fn an(a: i64, m: i64, j: i64) -> f64 { let (y, m2) = if m <= 2 { (a - 1, m + 9) } else { (a, m - 3) }; let e = y.div_euclid(400); let yo = y - e * 400; let jo = (153 * m2 + 2) / 5 + j - 1; ((e * 146097 + yo * 365 + yo / 4 - yo / 100 + jo - 719468) * 86400) as f64 }
/// (année, mois) d'un instant.
pub fn date(t: f64) -> (i64, i64) { let z = (t / 86400.0).floor() as i64 + 719468; let e = z.div_euclid(146097); let d = z - e * 146097; let yo = (d - d / 1460 + d / 36524 - d / 146096) / 365; let jo = d - (365 * yo + yo / 4 - yo / 100); let mp = (5 * jo + 2) / 153; let m = if mp < 10 { mp + 3 } else { mp - 9 }; (yo + e * 400 + (m <= 2) as i64, m) }

/// Un lieu fin. x vers sa droite, y vers le haut, z vers nous ; `cap` : de combien il est tourné.
pub struct Fin { pub bout: Bout, pub trajets: Trajets, pub d: [usize; 4], pub c: f64, pub pas: f64, pub debut: f64, pub lon: f64, pub lat: f64, pub cap: f64, pub couleurs: Vec<[u8; 3]> }
impl Fin {
    pub fn lire(f: &Path) -> R<Fin> {
        let bout = b4::lire(&lire(f)?, None).map_err(|e| format!("{} : {e}", f.display()))?; let n = |c| bout.fiche.nombres(c); let (a, e, d) = (n(champ::ANCRE), n(champ::ECHELLE), n(champ::DEBUT)); if a.len() < 4 || e.len() < 2 || d.is_empty() { return Err(format!("{} : sans ancre", f.display())); }
        let trajets = bout.fiche.lire(champ::TRAJETS).and_then(|o| Trajets::lire(o).ok()).unwrap_or_default(); let couleurs = std::iter::once([0; 3]).chain(bout.fiche.couleurs()).collect();
        Ok(Fin { d: bout.arbre.d().map(|x| x as usize), c: e[0], pas: e[1], debut: d[0], lon: a[0], lat: a[1], cap: a[3], couleurs, trajets, bout })
    }
    /// Les boîtes pleines : (de, à, matière), dans les quatre sens.
    pub fn pleins(&self) -> impl Iterator<Item = ([usize; 4], [usize; 4], u8)> + '_ { self.bout.arbre.feuilles().filter(|n| n.m & 63 != 0 && n.m != 128).map(|n| (n.p.map(|x| x as usize), n.q.map(|x| x as usize), n.m & 63)) }
}

/// Le monde grossier : des colonnes, de plus en plus fines par endroits.
#[derive(Default)] pub struct Gros { tuiles: Vec<(Tuile, Vec<Rect>, Vec<[u8; 3]>)>, ou: HashMap<(u8, u32, u32), Vec<usize>> }
impl Gros {
    pub fn charger(&mut self, f: &Path) -> R { let (p, l) = socle::lire_branche(&lire(f)?).map_err(|e| format!("{} : {e}", f.display()))?; for t in l { let r = socle::lire_tuile(&t.octets, t.bords.len() - 1).map_err(|e| e.to_string())?; self.ou.entry((t.niv, t.x, t.y)).or_default().push(self.tuiles.len()); self.tuiles.push((t, r, p.clone())); } Ok(()) }
    fn tranche(t: &Tuile, quand: f64) -> Option<u16> { let n = t.bords.len() - 1; (quand >= t.bords[0] && quand < t.bords[n]).then(|| t.bords.partition_point(|&b| b <= quand) as u16 - 1) }
    /// Quelque chose peut-il changer entre ces deux dates ?
    pub fn change(&self, a: f64, b: f64) -> bool { self.tuiles.iter().any(|t| t.0.bords.iter().any(|x| *x > a && *x <= b)) }
    /// Toutes les dates où il change, après celle-ci.
    pub fn bords(&self, niv: u8) -> Vec<f64> { let mut v: Vec<f64> = self.tuiles.iter().filter(|t| t.0.niv >= niv).flat_map(|t| t.0.bords[..t.0.bords.len() - 1].iter().copied()).collect(); v.sort_by(f64::total_cmp); v.dedup(); v }
    /// Toutes les colonnes de ce niveau à cette date : (ouest, sud, est, nord, hauteur, couleur), en degrés et en mètres.
    pub fn colonnes(&self, niv: u8, quand: f64) -> Vec<([f64; 4], f64, [u8; 3])> {
        let mut v = vec![]; for l in self.ou.iter().filter(|x| x.0 .0 == niv).map(|x| x.1) { let Some((i, s)) = l.iter().rev().find_map(|&i| Some((i, Self::tranche(&self.tuiles[i].0, quand)?))) else { continue }; let (t, r, p) = &self.tuiles[i]; let (w, sd, c) = t.boite(); let k = c / 64.0;
            for q in r.iter().filter(|q| q.t[0] <= s && s < q.t[1]) { v.push(([w + q.x[0] as f64 * k, sd + q.z[0] as f64 * k, w + q.x[1] as f64 * k, sd + q.z[1] as f64 * k], t.metres(q.h as f32) as f64, p.get(q.m as usize).copied().unwrap_or([128; 3]))); } } v
    }
}

/// Le repère d'un lieu : des mètres à droite, en haut, vers nous, autour de son ancre.
#[derive(Clone, Copy)] pub struct Repere { pub lon: f64, pub lat: f64, sa: f64, ca: f64, mx: f64, my: f64 }
impl Repere {
    pub fn new(lon: f64, lat: f64, cap: f64, rayon: f64) -> Self { let (sa, ca) = (-cap).to_radians().sin_cos(); let m = rayon.to_radians(); Repere { lon, lat, sa, ca, mx: m * lat.to_radians().cos(), my: m } }
    /// D'un point (longitude, latitude) à (x, z).
    pub fn ici(&self, lon: f64, lat: f64) -> [f64; 2] { let (e, n) = ((lon - self.lon) * self.mx, (lat - self.lat) * self.my); [self.ca * e + self.sa * n, self.sa * e - self.ca * n] }
}
pub const TERRE: f64 = 6_372_800.0; pub const MARS: f64 = 3_396_190.0;
#[cfg(test)] #[test] fn teintes() { let d = std::path::PathBuf::from(std::env::var("DONNEES").unwrap()); for f in ["paris-rues", "lausanne-rues", "jezero-sol"] { let mut g = Gros::default(); g.charger(&d.join(format!("socle/{f}.s4"))).unwrap(); let mut m: HashMap<[u8; 3], usize> = HashMap::new(); for t in &g.tuiles { for r in &t.1 { *m.entry(t.2.get(r.m as usize).copied().unwrap_or_default()).or_default() += 1; } } let mut v: Vec<_> = m.into_iter().collect(); v.sort_by_key(|x| std::cmp::Reverse(x.1)); println!("TT {f} {:?}", &v[..8]); } }
