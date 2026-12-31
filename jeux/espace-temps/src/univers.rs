//! L'espace-temps, univers du nexus : chacun y est quelque part ET à une date. Changer de date ne recharge rien, il n'y a que des horloges qui basculent.
use crate::{faces::Bits, lieux::{Lieu, Vol, H_CHEMIN, H_INSTANT}, marche::debout};
use nexus_scene::{pas::{self, Commande, Corps, Reglages}, serveur::{Envoi, Scene, Univers}};
use serde_json::{json, Value};
use std::collections::HashMap;

/// `t0` : quand son vol a commencé. `sur` : le dernier endroit d'où il savait revenir ; `perdu` : depuis quand il n'y est plus.
struct Ici { lieu: usize, porte: usize, instant: usize, t0: f64, dedans: Option<[f64; 3]>, sur: [f64; 3], perdu: f64, pousse: bool, dit: f64, rang: usize }
pub struct EspaceTemps { pub lieux: Vec<Lieu>, gens: HashMap<u16, Ici>, heure: f64 }
/// Combien de temps on peut rester dans un creux dont on ne sort pas, avant d'être reposé au bord.
const CREUX: f64 = 0.7;
fn bit(i: usize) -> Bits { 1 << i }

impl Vol {
    fn ou(&self, t: f64) -> f64 { let x = (t / self.pas).max(0.0); let i = (x as usize).min(self.loin.len() - 1); let j = (i + 1).min(self.loin.len() - 1); self.loin[i] + (self.loin[j] - self.loin[i]) * (x - i as f64).min(1.0) }
    fn tourne(&self, t: f64) -> usize { (t >= self.pales[0] && t < self.pales[1]) as usize }
}
impl EspaceTemps {
    pub fn new(lieux: Vec<Lieu>) -> Self { EspaceTemps { lieux, gens: HashMap::new(), heure: 0.0 } }
    fn vise(&self, porte: &str) -> (usize, usize) { self.lieux.iter().enumerate().find_map(|(l, x)| x.portes.iter().position(|v| v.id == porte).map(|p| (l, p))).unwrap_or((0, 0)) }
    /// Où en est son vol, en secondes.
    fn t(&self, g: &Ici, heure: f64) -> f64 { let d = self.lieux[g.lieu].vol.as_ref().map_or(1.0, |v| v.duree); (heure - g.t0).rem_euclid(d) }
    fn vol_dit(&self, g: &Ici, heure: f64) -> Value {
        let l = &self.lieux[g.lieu]; let v = l.vol.as_ref().unwrap(); let t = self.t(g, heure); let (a, b) = (v.ou(t), v.ou((t + 0.3).min(v.duree))); let i = t / 5.0;
        json!({"t": "e", "h": [[H_CHEMIN, a, heure, (b - a) / 0.3], [H_INSTANT, i, heure, 0.2]]})
    }
    /// Seulement ce qui change d'une date à l'autre.
    fn bascule(&self, l: usize, de: usize, a: usize, heure: f64) -> Value {
        let mut h = vec![json!([H_INSTANT, a, heure, 0])]; h.extend(self.lieux[l].horloges.iter().filter(|(q, _)| (*q & bit(de) != 0) != (*q & bit(a) != 0)).map(|(q, k)| json!([k, (q & bit(a) != 0) as u8, heure, 0]))); json!({"t": "e", "h": h})
    }
    fn aller(&mut self, qui: u16, i: usize, heure: f64, e: &mut Envoi) {
        let Some(g) = self.gens.get(&qui) else { return }; let l = &self.lieux[g.lieu]; if i >= l.noms.len() { return; }
        if l.vol.is_some() { let g = self.gens.get_mut(&qui).unwrap(); g.t0 = heure - i as f64 * 5.0; g.dit = -1.0; return; }
        if i == g.instant { return; } e.un.push((qui, self.bascule(g.lieu, g.instant, i, heure))); let g = self.gens.get_mut(&qui).unwrap(); g.instant = i; g.pousse = true;
    }
    fn menu(&self, g: &Ici) -> Value {
        let l = &self.lieux[g.lieu]; let mut v = vec![json!({"texte": l.noms[g.instant]})]; let s = &l.scene_temps; v.extend(s.iter().take(9).map(|(i, n)| json!({"bouton": i.to_string(), "nom": if n.is_empty() { l.noms[*i].clone() } else { n.clone() }}))); json!({"t": "menu", "id": "temps", "titre": "Changer de date", "lignes": v})
    }
}
impl Univers for EspaceTemps {
    fn scene(&self) -> Scene { unreachable!("scene_de est toujours demandée") }
    fn scene_de(&mut self, l: usize) -> Scene { self.lieux[l].scene.take().expect("une seule fois") }
    fn lieux(&self) -> usize { self.lieux.len() }
    fn nom_porte(&self, porte: &str) -> Option<String> { let (l, p) = self.vise(porte); Some(self.lieux[l].portes[p].nom.clone()) }
    fn vitesse(&self, _h: u16) -> f64 { 0.0 }
    fn etat(&self, _heure: f64) -> Vec<Value> { vec![] }
    fn arrive(&mut self, qui: u16, _visiteur: &str, porte: &str) { let (lieu, p) = self.vise(porte); let l = &self.lieux[lieu]; self.gens.insert(qui, Ici { lieu, porte: p, instant: l.portes[p].instant, t0: self.heure, dedans: None, sur: l.depart, perdu: 0.0, pousse: false, dit: -1.0, rang: 9 }); }
    fn parti(&mut self, qui: u16) { self.gens.remove(&qui); }
    fn lieu(&self, qui: u16) -> usize { self.gens.get(&qui).map_or(0, |g| g.lieu) }
    fn etat_de(&self, qui: u16, heure: f64) -> Vec<Value> {
        let Some(g) = self.gens.get(&qui) else { return vec![] }; let l = &self.lieux[g.lieu];
        match &l.vol { Some(v) => { let mut x = self.vol_dit(g, heure); x["zero"] = json!(true); x["n"] = json!([[1, v.tourne(self.t(g, heure)), H_CHEMIN, 0]]); vec![x] } None => { let mut x = self.bascule(g.lieu, l.defaut, g.instant, heure); x["zero"] = json!(true); vec![x] } }
    }
    fn entre(&mut self, qui: u16, c: &mut Corps, _lacet: f32, _heure: f64, _e: &mut Envoi) { if let Some(g) = self.gens.get_mut(&qui) { g.dedans = Some(c.p); g.sur = self.lieux[g.lieu].depart; g.perdu = 0.0; } }
    /// Ressorti par sa porte : elle remontre la date qu'elle vise. Parti par une faille : il retrouvera celle qu'il a laissée.
    fn sort(&mut self, qui: u16, heure: f64, e: &mut Envoi) {
        let Some(g) = self.gens.get_mut(&qui) else { return }; let l = &self.lieux[g.lieu]; let Some(p) = g.dedans.take() else { return }; let q = l.porte.0; let i = l.portes[g.porte].instant;
        if (p[0] - q[0]).hypot(p[2] - q[2]) < 2.5 { if l.vol.is_none() { self.aller(qui, i, heure, e); } }
    }
    fn tour(&mut self, heure: f64, e: &mut Envoi) {
        self.heure = heure; let mut l = vec![];
        for (qui, g) in &self.gens { let Some(v) = &self.lieux[g.lieu].vol else { continue }; let t = self.t(g, heure); let r = v.tourne(t); if heure - g.dit >= 0.25 || g.dit < 0.0 || r != g.rang { let mut x = self.vol_dit(g, heure); if r != g.rang { x["n"] = json!([[1, r, H_CHEMIN, 0]]); } e.un.push((*qui, x)); l.push((*qui, r, (t / 5.0) as usize)); } }
        for (q, r, i) in l { let g = self.gens.get_mut(&q).unwrap(); g.dit = heure; g.rang = r; g.instant = i.min(self.lieux[g.lieu].noms.len() - 1); }
    }
    fn geste(&mut self, qui: u16, c: &Corps, heure: f64, v: &Value, e: &mut Envoi) {
        if let Some(i) = v["temps"].as_u64() { return self.aller(qui, i as usize, heure, e); }
        if v["menu"] == "temps" { if let Some(i) = v["bouton"].as_str().and_then(|x| x.parse().ok()) { self.aller(qui, i, heure, e); } if let Some(g) = self.gens.get(&qui) { e.un.push((qui, self.menu(g))); } return; }
        if v["cible"] == "temps" { if let Some(g) = self.gens.get(&qui) { let b = self.lieux[g.lieu].borne; if (c.p[0] - b[0]).hypot(c.p[2] - b[2]) < 5.0 { e.un.push((qui, self.menu(g))); } } }
    }
    fn marche(&mut self, qui: u16, c: &mut Corps, k: &Commande, s: &Scene, _heure: f64) {
        let Some(g) = self.gens.get_mut(&qui) else { return }; let l = &self.lieux[g.lieu]; let q = bit(g.instant); pas::pas(c, k, &s.reglages, &l.murs.pres(c.p, q), &|_| 0.0); g.dedans = Some(c.p);
        if c.sol && l.sols.sur(c.p, s.reglages.largeur, q) { g.sur = c.p; g.perdu = 0.0; } else if c.sol { g.perdu += 1.0 / 60.0; }
    }
    fn essai(&mut self, qui: u16, c: &mut Corps, k: &Commande, s: &Scene, _heure: f64) { let Some(g) = self.gens.get(&qui) else { return }; let l = &self.lieux[g.lieu]; pas::pas(c, k, &s.reglages, &l.murs.pres(c.p, bit(g.instant)), &|_| 0.0); }
    /// Un mur apparu là où il était, ou un creux dont on ne sort pas : le plus proche endroit sûr de cette date.
    fn corrige(&mut self, qui: u16, c: &mut Corps) {
        let Some(g) = self.gens.get_mut(&qui) else { return }; let l = &self.lieux[g.lieu]; let q = bit(g.instant); let r = &l.reglages; let libre = |p: [f64; 3]| !l.murs.dedans(p, r, q);
        if g.pousse { g.pousse = false; g.perdu = 0.0; if !libre(c.p) { if let Some(p) = l.sols.proche(c.p, q, &libre) { *c = debout(p); } } g.sur = c.p; }
        else if g.perdu > CREUX || c.p[1] < -25.0 { g.perdu = 0.0; if let Some(p) = l.sols.proche(g.sur, q, &libre) { *c = debout(p); g.sur = p; } }
    }
    fn ensemble(&self, a: u16, b: u16) -> bool { let (Some(x), Some(y)) = (self.gens.get(&a), self.gens.get(&b)) else { return false }; if x.lieu != y.lieu { return false; } match &self.lieux[x.lieu].vol { None => x.instant == y.instant, Some(v) => { let d = (x.t0 - y.t0).rem_euclid(v.duree); d.min(v.duree - d) < 2.0 } } }
    fn tic_voit(&self, qui: u16) -> bool { self.gens.get(&qui).is_some_and(|g| g.lieu == 0 && g.instant == self.lieux[0].defaut) }
    fn tic_marche(&mut self, c: &mut Corps, k: &Commande, r: &Reglages, _s: &Scene, _heure: f64) { let l = &self.lieux[0]; pas::pas(c, k, r, &l.murs.pres(c.p, bit(l.defaut)), &|_| 0.0); }
}

#[cfg(test)] mod essais { use super::*; use crate::lieux;
    fn donnees() -> std::path::PathBuf { std::env::var("DONNEES").unwrap_or("/srv/espace-temps/data".into()).into() }
    /// Des promeneurs au hasard, à toutes les dates : jamais dans un mur, jamais tombés, jamais coincés plus d'un instant ; et la porte est libre partout.
    #[test] fn promenades() {
        let mut u = EspaceTemps::new(lieux::tous(&donnees()).unwrap()); let scenes: Vec<Scene> = (0..u.lieux.len()).map(|l| u.scene_de(l)).collect(); let mut a = 7u64; let mut hasard = move |n: usize| { a ^= a << 13; a ^= a >> 7; a ^= a << 17; (a >> 20) as usize % n };
        for l in 0..scenes.len() { let n = u.lieux[l].noms.len(); let id = u.lieux[l].portes[0].id; let (mut loin, mut reposes, mut dates, mut sols) = (0.0f64, 0, 0, HashMap::<(i32, i32), u32>::new());
            for t in 0..n { let x = &u.lieux[l]; assert!(!x.murs.dedans(x.depart, &x.reglages, bit(t)), "{} : la porte {:?} est dans un mur en {} : {:?}", x.nom, x.depart, x.noms[t], x.murs.pres(x.depart, bit(t)).iter().map(|b| b.b[1]).fold(f64::MIN, f64::max)); assert!(x.sols.sur([x.depart[0], x.depart[1] - 0.05, x.depart[2]], 0.6, bit(t)), "{} : la porte n'est pas au sol en {}", x.nom, x.noms[t]); }
            for g in 0..12u16 { u.arrive(g, "", id); let mut c = Corps { p: u.lieux[l].depart, ..Default::default() }; let mut e = Envoi::default(); u.entre(g, &mut c, 0.0, 0.0, &mut e); let mut k = Commande { avance: 127, lacet: hasard(628) as f32 / 100.0, ..Default::default() };
                for i in 0..60 * 120 { let h = i as f64 / 60.0; if i % 90 == 0 { k.lacet += (hasard(200) as f32 - 100.0) / 60.0; k.boutons = pas::COURSE | if hasard(3) == 0 { pas::SAUT } else { 0 }; } if i % 400 == 399 { u.geste(g, &c, h, &json!({"temps": hasard(n)}), &mut e); }
                    let avant = c.p; let pousse = u.gens[&g].pousse; u.corrige(g, &mut c); if pousse && c.p != avant { dates += 1; } else if (c.p[0] - avant[0]).abs() > 0.5 || (c.p[2] - avant[2]).abs() > 0.5 { reposes += 1; *sols.entry((avant[0] as i32 / 10 * 10, avant[2] as i32 / 10 * 10)).or_default() += 1; } u.marche(g, &mut c, &k, &scenes[l], h); let x = &u.lieux[l]; assert!(c.p[1] > -29.0, "{} : tombé en {:?}", x.nom, c.p); let q = bit(u.gens[&g].instant); let mut r = x.reglages.clone(); r.largeur -= 0.01; r.hauteur -= 0.02; assert!(!x.murs.dedans([c.p[0], c.p[1] + 0.005, c.p[2]], &r, q), "{} : dans un mur en {:?} ({})", x.nom, c.p, x.noms[u.gens[&g].instant]); loin = loin.max((c.p[0] - x.depart[0]).hypot(c.p[2] - x.depart[2])); }
                assert!(u.gens[&g].perdu <= CREUX + 0.1); u.parti(g); }
            let mut v: Vec<_> = sols.into_iter().collect(); v.sort_by_key(|x| std::cmp::Reverse(x.1)); let s = &u.lieux[l].sols; let q = bit(u.lieux[l].defaut); let sur: usize = s.l.iter().filter(|c| c.iter().any(|e| e.2 & q != 0)).count(); println!("{} : au plus loin {loin:.0} m, {reposes} fois reposé, {dates} fois dégagé d'un mur neuf ; {} m² où l'on marche ; {:?}", u.lieux[l].nom, (sur as f64 * s.c * s.c) as i64, &v[..v.len().min(8)]); println!("  porte {:?}", u.lieux[l].porte); assert!(loin > 25.0); }
    }
    /// Un mur apparaît là où il est : le voilà juste à côté, debout, et pas ailleurs dans la ville.
    #[test] fn mur_neuf() {
        let mut u = EspaceTemps::new(lieux::tous(&donnees()).unwrap()); let (a, b) = (0, u.lieux[0].defaut); let mut n = 0; let s = &u.lieux[0].sols; let mut ou = vec![]; for i in (0..s.l.len()).step_by(37) { let p = |y: f32| [((i % s.n) as f64 + 0.5) * s.c - s.demi, y as f64 + 0.01, ((i / s.n) as f64 + 0.5) * s.c - s.demi]; if let Some(e) = s.l[i].iter().find(|e| e.2 & bit(a) != 0) { let x = &u.lieux[0]; if !x.murs.dedans(p(e.0), &x.reglages, bit(a)) && x.murs.dedans(p(e.0), &x.reglages, bit(b)) { ou.push(p(e.0)); } } }
        for p in &ou { u.arrive(1, "", "1450"); let mut e = Envoi::default(); let mut c = debout(*p); u.entre(1, &mut c, 0.0, 0.0, &mut e); u.geste(1, &c, 1.0, &json!({"temps": b}), &mut e); u.corrige(1, &mut c); let x = &u.lieux[0]; assert!(!x.murs.dedans(c.p, &x.reglages, bit(b))); let d = (c.p[0] - p[0]).hypot(c.p[2] - p[2]); assert!(d < 40.0, "{p:?} -> {:?}", c.p); n += 1; } println!("{n} murs apparus sur quelqu'un, dégagé chaque fois"); assert!(n > 20);
    }
    /// Les dates : une bascule puis son contraire ne laisse rien, et chaque horloge dit vrai.
    #[test] fn dates() {
        let u = EspaceTemps::new(lieux::tous(&donnees()).unwrap()); for l in &u.lieux { assert!(l.noms.len() <= 128); for p in &l.portes { assert!(p.nom.chars().count() <= 40 && p.instant < l.noms.len()); } let s = l.scene.as_ref().unwrap(); println!("{}", l.bilan); for b in &s.temporaires { assert!(l.horloges.values().any(|h| *h == b.h)); } assert!(s.boites.len() + s.temporaires.len() <= 50_000); assert!(s.formes.len() <= 512, "{}", s.formes.len()); for (n, f) in &s.formes { assert!(f.brute.as_ref().is_none_or(|b| b.len() < 24 << 20), "{n}"); }
            println!("  {} Mo de formes, bascule la plus longue {} horloges", s.formes.values().filter_map(|f| f.brute.as_ref()).map(|b| b.len()).sum::<usize>() >> 20, (1..l.noms.len()).map(|a| l.horloges.keys().filter(|q| (*q & bit(a - 1) != 0) != (*q & bit(a) != 0)).count()).max().unwrap_or(0)); }
    }
}
#[cfg(test)] #[test] fn carte() { let u = lieux_essai(); for l in &u { let s = &l.sols; let q = bit(l.defaut); let mut o = format!("P6\n{} {}\n255\n", s.n, s.n).into_bytes(); let d = [((l.depart[0] + s.demi) / s.c) as usize, ((l.depart[2] + s.demi) / s.c) as usize]; for i in 0..s.n * s.n { let e = s.l[i].iter().filter(|e| e.1 & q != 0).max_by(|a, b| a.0.total_cmp(&b.0)); let (x, z) = (i % s.n, i / s.n); let v = e.map_or(0, |e| (e.0 * 6.0 + 60.0).clamp(20.0, 255.0) as u8); let k = if x.abs_diff(d[0]).max(z.abs_diff(d[1])) < 3 { [255, 0, 0] } else if s.l[i].iter().any(|e| e.2 & q != 0) { [v / 2, 255, v / 2] } else { [v; 3] }; o.extend(k); } std::fs::write(format!("/tmp/et-carte-{}.ppm", l.nom), o).unwrap(); } }
#[cfg(test)] fn lieux_essai() -> Vec<Lieu> { crate::lieux::tous(std::path::Path::new(&std::env::var("DONNEES").unwrap())).unwrap() }
#[cfg(test)] #[test] fn paliers() { for l in &lieux_essai() { let s = &l.sols; for t in [0, l.defaut] { let q = bit(t); let mut m = std::collections::BTreeMap::<i32, usize>::new(); for c in &s.l { if let Some(e) = c.iter().find(|e| e.1 & q != 0) { *m.entry((e.0 * 10.0).round() as i32).or_default() += 1; } } let mut v: Vec<_> = m.into_iter().filter(|x| x.1 > 400).collect(); v.truncate(30); println!("PAL {} {} : {v:?}", l.nom, l.noms[t]); } } }
