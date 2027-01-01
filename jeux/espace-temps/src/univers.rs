//! L'espace-temps, univers du nexus : chacun y est quelque part ET à une date. Changer de date ne recharge rien, il n'y a que des horloges qui basculent.
use crate::{faces::Bits, lieux::{Lieu, Vol, H_CHEMIN, H_INSTANT}, marche::debout, station::{self, Bord, Station, ALLURES}, terre::date};
use nexus_scene::{pas::{self, Commande, Corps, Reglages}, serveur::{Envoi, Reserve, Scene, Univers}};
use serde_json::{json, Value};
use std::collections::HashMap;

/// `t0` : quand son vol a commencé. `sur` : le dernier endroit d'où il savait revenir ; `perdu` : depuis quand il n'y est plus.
struct Ici { lieu: usize, porte: usize, instant: usize, t0: f64, sur: [f64; 3], perdu: f64, pousse: bool, dit: f64, rang: usize, bord: Option<Bord> }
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
/// La Station : chacun y a son heure, son allure, et son côté de la coque.
impl EspaceTemps {
    fn bord(&self, qui: u16) -> Option<(&Ici, &Lieu, &Station, &Bord)> { let g = self.gens.get(&qui)?; let l = &self.lieux[g.lieu]; Some((g, l, l.station.as_ref()?, g.bord.as_ref()?)) }
    /// L'instant d'une étape : aujourd'hui, c'est maintenant.
    fn heure_de(l: &Lieu, s: &Station, i: usize) -> f64 { if i + 1 == l.noms.len() { station::maintenant() } else { s.quand[i] } }
    /// À une autre étape, ou de l'autre côté de la coque ; `t` : l'heure là-bas.
    fn vers(&mut self, qui: u16, i: usize, dehors: bool, t: f64, heure: f64, e: &mut Envoi) {
        let Some((g, _, s, b)) = self.bord(qui) else { return }; let la = (i, dehors || Station::fermee(i)); let mut n = b.clone(); n.passe |= n.dehors != la.1; n.dehors = la.1; n.base = t; n.t0 = heure; n.dit = heure; let mut h = s.bascule(Some((g.instant, b.dehors)), la, heure); h.extend(s.ciel(&n, heure)); e.un.push((qui, json!({"t": "e", "h": h})));
        let g = self.gens.get_mut(&qui).unwrap(); g.pousse |= g.instant != i || n.passe; g.instant = i; g.bord = Some(n);
    }
    fn menu_bord(&self, qui: u16) -> Option<Value> {
        let (g, l, s, b) = self.bord(qui)?; let t = b.t(self.heure); let j = t.rem_euclid(86400.0) as u32; let d = date(t); let mut v = vec![json!({"texte": format!("{}/{}/{}, {:02} h {:02} (temps universel)", &d[8..10], &d[5..7], &d[..4], j / 3600, j / 60 % 60)})];
        let a = s.a_bord(t); let noms: Vec<&str> = a.iter().map(|n| n.rsplit(' ').next().unwrap_or(n)).collect(); if !noms.is_empty() { for (k, x) in noms.chunks(4).enumerate() { v.push(json!({"texte": format!("{}{}", if k == 0 { "À bord : " } else { "" }, x.join(", "))})); } }
        v.push(json!({"bouton": "allure", "nom": format!("Le temps va à ×{}", b.vit)})); if !Station::fermee(g.instant) { v.push(json!({"bouton": "cote", "nom": if b.dehors { "Rentrer" } else { "Sortir" }})); } v.extend(l.scene_temps.iter().filter(|(_, n)| n != "avant elle" && n != "Dragon").map(|(i, n)| json!({"bouton": i.to_string(), "nom": n}))); Some(json!({"t": "menu", "id": "temps", "titre": "Changer le temps", "lignes": v}))
    }
    fn tour_bord(&mut self, heure: f64, e: &mut Envoi) {
        let qui: Vec<u16> = self.gens.iter().filter(|(_, g)| g.bord.is_some()).map(|(q, _)| *q).collect();
        for q in qui { let Some((g, _, s, b)) = self.bord(q) else { continue }; if heure - b.dit < if b.vit > 1.0 { 0.25 } else { 1.0 } { continue; } let t = b.t(heure); let (i, n) = (g.instant, s.quand.len());
            // le temps passe une étape : la Station change sous ses yeux ; et après aujourd'hui, rien n'est écrit
            if t > station::maintenant() + 60.0 && b.vit > 1.0 { let mut x = b.clone(); x.vit = 1.0; x.base = station::maintenant(); x.t0 = heure; self.gens.get_mut(&q).unwrap().bord = Some(x); self.vers(q, n - 1, self.gens[&q].bord.as_ref().unwrap().dehors, station::maintenant(), heure, e); continue; }
            if i + 1 < n && t >= s.quand[i + 1] { let d = b.dehors; self.vers(q, i + 1, d, t, heure, e); continue; }
            let voulus = s.voulus(b, heure); let mut la = s.terre.vouloir(&voulus); // ce qui reste en vue et n'est plus voulu garde sa place tant qu'il y en a
            for m in &b.la { if la.len() < 32 && !la.iter().any(|x| x.0 == m.0) && m.0.jour == voulus.first().map_or(0, |k| k.jour) && (la.len() < voulus.len()) { la.push(m.clone()); } } la.sort_by_key(|x| (x.0.taille, x.0.lon, x.0.lat));
            let h = s.ciel(b, heure); e.un.push((q, json!({"t": "e", "h": h}))); if la != b.la { e.un.push((q, json!({"t": "planete", "l": la.iter().map(|(k, s)| json!([k.lon, k.lat, k.taille, s])).collect::<Vec<_>>()}))); } let b = self.gens.get_mut(&q).unwrap().bord.as_mut().unwrap(); b.dit = heure; b.la = la; }
    }
    fn geste_bord(&mut self, qui: u16, heure: f64, v: &Value, e: &mut Envoi) {
        let Some((g, l, s, b)) = self.bord(qui) else { return }; let (i, dehors, t, vit) = (g.instant, b.dehors, b.t(heure), b.vit); let n = l.noms.len();
        let etape = v["temps"].as_u64().or_else(|| (v["menu"] == "temps").then(|| v["bouton"].as_str()?.parse().ok()).flatten()).map(|x| x as usize); if let Some(x) = etape { if x < n { let t = Self::heure_de(l, s, x); self.vers(qui, x, dehors, t, heure, e); } else { return; } }
        match v["bouton"].as_str() { Some("allure") if v["menu"] == "temps" => { let k = (ALLURES.iter().position(|a| *a == vit).unwrap_or(0) + 1) % ALLURES.len(); let b = self.gens.get_mut(&qui).unwrap().bord.as_mut().unwrap(); b.base = t; b.t0 = heure; b.vit = ALLURES[k]; b.dit = -1.0; } Some("cote") if v["menu"] == "temps" => self.vers(qui, i, !dehors, t, heure, e), _ => {} }
        if v["menu"] == "temps" || v["cible"].as_str().is_some_and(|c| c.starts_with("temps")) { if let Some(m) = self.menu_bord(qui) { e.un.push((qui, m)); } }
    }
}
impl Univers for EspaceTemps {
    fn scene(&self) -> Scene { unreachable!("scene_de est toujours demandée") }
    fn scene_de(&mut self, l: usize) -> Scene { self.lieux[l].scene.take().expect("une seule fois") }
    fn lieux(&self) -> usize { self.lieux.len() }
    fn reserve(&self) -> Option<Reserve> { let t = self.lieux.iter().find_map(|l| l.station.as_ref())?.terre.clone(); Some(std::sync::Arc::new(move |s| Some(("image/jpeg", t.fichier(s)?)))) }
    fn nom_porte(&self, porte: &str) -> Option<String> { let (l, p) = self.vise(porte); Some(self.lieux[l].portes[p].nom.clone()) }
    fn vitesse(&self, _h: u16) -> f64 { 0.0 }
    fn etat(&self, _heure: f64) -> Vec<Value> { vec![] }
    fn arrive(&mut self, qui: u16, _visiteur: &str, porte: &str) { let (lieu, p) = self.vise(porte); let l = &self.lieux[lieu]; let bord = l.station.as_ref().map(|s| Bord { base: Self::heure_de(l, s, l.portes[p].instant), t0: self.heure, vit: 1.0, dehors: s.seuils[p].0, entre: false, dit: -1.0, la: vec![], passe: false }); self.gens.insert(qui, Ici { bord, lieu, porte: p, instant: l.portes[p].instant, t0: self.heure, sur: l.depart, perdu: 0.0, pousse: false, dit: -1.0, rang: 9 }); }
    fn parti(&mut self, qui: u16) { self.gens.remove(&qui); }
    fn lieu(&self, qui: u16) -> usize { self.gens.get(&qui).map_or(0, |g| g.lieu) }
    fn etat_de(&self, qui: u16, heure: f64) -> Vec<Value> {
        if let Some((g, _, s, b)) = self.bord(qui) { let mut h = s.bascule(None, (g.instant, b.dehors), heure); h.extend(s.ciel(b, heure)); return vec![json!({"t": "e", "h": h, "zero": true})]; }
        let Some(g) = self.gens.get(&qui) else { return vec![] }; let l = &self.lieux[g.lieu];
        match &l.vol { Some(v) => { let mut x = self.vol_dit(g, heure); x["zero"] = json!(true); x["n"] = json!([[1, v.tourne(self.t(g, heure)), H_CHEMIN, 0]]); vec![x] } None => { let mut x = self.bascule(g.lieu, l.defaut, g.instant, heure); x["zero"] = json!(true); vec![x] } }
    }
    fn entre(&mut self, qui: u16, _c: &mut Corps, _lacet: f32, _heure: f64, _e: &mut Envoi) { if let Some(g) = self.gens.get_mut(&qui) { if let Some(b) = &mut g.bord { b.entre = true; b.dit = -1.0; g.pousse = true; g.sur = _c.p; g.perdu = 0.0; return; } g.sur = self.lieux[g.lieu].depart; g.perdu = 0.0; } }
    /// Parti pour de bon : sa porte remontre la date qu'elle vise. Tant que sa faille est ouverte, celle qu'il a laissée l'attend.
    fn loin(&mut self, qui: u16, heure: f64, e: &mut Envoi) { if let Some((g, l, s, b)) = self.bord(qui) { let (i, d) = (l.portes[g.porte].instant, s.seuils[g.porte].0); let t = Self::heure_de(l, s, i); let _ = b; self.vers(qui, i, d, t, heure, e); let b = self.gens.get_mut(&qui).unwrap().bord.as_mut().unwrap(); b.entre = false; b.vit = 1.0; b.passe = false; return; }
        let Some(g) = self.gens.get(&qui) else { return }; let l = &self.lieux[g.lieu]; if l.vol.is_none() { let i = l.portes[g.porte].instant; self.aller(qui, i, heure, e); } }
    fn tour(&mut self, heure: f64, e: &mut Envoi) {
        self.heure = heure; self.tour_bord(heure, e); let mut l = vec![];
        for (qui, g) in &self.gens { let Some(v) = &self.lieux[g.lieu].vol else { continue }; let t = self.t(g, heure); let r = v.tourne(t); if heure - g.dit >= 0.25 || g.dit < 0.0 || r != g.rang { let mut x = self.vol_dit(g, heure); if r != g.rang { x["n"] = json!([[1, r, H_CHEMIN, 0]]); } e.un.push((*qui, x)); l.push((*qui, r, (t / 5.0) as usize)); } }
        for (q, r, i) in l { let g = self.gens.get_mut(&q).unwrap(); g.dit = heure; g.rang = r; g.instant = i.min(self.lieux[g.lieu].noms.len() - 1); }
    }
    fn geste(&mut self, qui: u16, c: &Corps, heure: f64, v: &Value, e: &mut Envoi) {
        if self.bord(qui).is_some() { return self.geste_bord(qui, heure, v, e); }
        if let Some(i) = v["temps"].as_u64() { return self.aller(qui, i as usize, heure, e); }
        if v["menu"] == "temps" { if let Some(i) = v["bouton"].as_str().and_then(|x| x.parse().ok()) { self.aller(qui, i, heure, e); } if let Some(g) = self.gens.get(&qui) { e.un.push((qui, self.menu(g))); } return; }
        if v["cible"] == "temps" { if let Some(g) = self.gens.get(&qui) { let b = self.lieux[g.lieu].borne; if (c.p[0] - b[0]).hypot(c.p[2] - b[2]) < 5.0 { e.un.push((qui, self.menu(g))); } } }
    }
    fn marche(&mut self, qui: u16, c: &mut Corps, k: &Commande, s: &Scene, _heure: f64) {
        let Some(g) = self.gens.get_mut(&qui) else { return }; let l = &self.lieux[g.lieu]; let q = bit(g.instant);
        if let (Some(t), Some(b)) = (&l.station, &g.bord) { pas::pas(c, k, &s.reglages, &t.murs(b.dehors).pres(c.p, q), &|_| 0.0); if b.dehors || t.dedans(c.p, g.instant, s.reglages.oeil) { g.sur = c.p; g.perdu = 0.0; } else { g.perdu += 1.0 / 60.0; } return; }
        pas::pas(c, k, &s.reglages, &l.murs.pres(c.p, q), &|_| 0.0);
        if c.sol && l.sols.sur(c.p, s.reglages.largeur, q) { g.sur = c.p; g.perdu = 0.0; } else if c.sol { g.perdu += 1.0 / 60.0; }
    }
    fn essai(&mut self, qui: u16, c: &mut Corps, k: &Commande, s: &Scene, _heure: f64) { let Some(g) = self.gens.get(&qui) else { return }; let l = &self.lieux[g.lieu]; let m = match (&l.station, &g.bord) { (Some(t), Some(b)) => t.murs(b.dehors), _ => &l.murs }; pas::pas(c, k, &s.reglages, &m.pres(c.p, bit(g.instant)), &|_| 0.0); }
    /// Un mur apparu là où il était, ou un creux dont on ne sort pas : le plus proche endroit sûr de cette date.
    fn corrige(&mut self, qui: u16, c: &mut Corps) {
        let Some(g) = self.gens.get_mut(&qui) else { return }; let l = &self.lieux[g.lieu]; let q = bit(g.instant); let r = &l.reglages;
        if let (Some(s), Some(b)) = (&l.station, &mut g.bord) { let i = g.instant; let p = if std::mem::take(&mut b.passe) { s.de_l_autre_cote(c.p, i, b.dehors, r) } else if g.pousse && (s.murs(b.dehors).dedans(c.p, r, q) || !b.dehors && !s.dedans(c.p, i, r.oeil)) { s.proche(c.p, i, b.dehors, r) } else if g.perdu > CREUX { s.proche(g.sur, i, b.dehors, r) } else { None }; g.pousse = false; if let Some(p) = p { *c = debout(p); g.sur = p; g.perdu = 0.0; } return; }
        let libre = |p: [f64; 3]| !l.murs.dedans(p, r, q);
        if g.pousse { g.pousse = false; g.perdu = 0.0; if !libre(c.p) { if let Some(p) = l.sols.proche(c.p, q, &libre) { *c = debout(p); } } g.sur = c.p; }
        else if g.perdu > CREUX || c.p[1] < -25.0 { g.perdu = 0.0; if let Some(p) = l.sols.proche(g.sur, q, &libre) { *c = debout(p); g.sur = p; } }
    }
    fn ensemble(&self, a: u16, b: u16) -> bool { let (Some(x), Some(y)) = (self.gens.get(&a), self.gens.get(&b)) else { return false }; if x.lieu != y.lieu { return false; } if x.bord.is_some() { return x.instant == y.instant; } match &self.lieux[x.lieu].vol { None => x.instant == y.instant, Some(v) => { let d = (x.t0 - y.t0).rem_euclid(v.duree); d.min(v.duree - d) < 2.0 } } }
    fn tic_voit(&self, qui: u16) -> bool { self.gens.get(&qui).is_some_and(|g| g.lieu == 0 && g.instant == self.lieux[0].defaut) }
    fn tic_marche(&mut self, c: &mut Corps, k: &Commande, r: &Reglages, _s: &Scene, _heure: f64) { let l = &self.lieux[0]; pas::pas(c, k, r, &l.murs.pres(c.p, bit(l.defaut)), &|_| 0.0); }
}

#[cfg(test)] mod essais { use super::*; use crate::lieux;
    fn donnees() -> std::path::PathBuf { std::env::var("DONNEES").unwrap_or("/srv/espace-temps/data".into()).into() }
    fn sol_ferme() -> Vec<Lieu> { lieux::tous(&donnees(), &std::env::temp_dir().join("essai-station")).unwrap().into_iter().filter(|l| l.station.is_none()).collect() }
    /// Des gens qui flottent au hasard, à toutes les étapes, des deux côtés de la coque : jamais dans une paroi, jamais hors de l'air, et presque jamais reposés.
    #[test] fn flottants() {
        let mut u = EspaceTemps::new(vec![station::station(&donnees(), &std::env::temp_dir().join("essai-station")).unwrap()]); let sc = u.scene_de(0); let mut a = 7u64; let mut hasard = move |n: usize| { a ^= a << 13; a ^= a >> 7; a ^= a << 17; (a >> 20) as usize % n }; let (mut reposes, mut pas, mut vus) = (0, 0, std::collections::HashSet::new()); let n = u.lieux[0].noms.len();
        for p in 0..u.lieux[0].portes.len() { let x = &u.lieux[0]; let s = x.station.as_ref().unwrap(); let (d, q, _) = s.seuils[p]; let m = [q[0], q[1] + 1.25 - 0.25, q[2]]; let i = x.portes[p].instant; println!("{} : {} ; milieu libre {}", x.portes[p].id, x.noms[i], if d { !s.murs(true).dedans(m, &x.reglages, bit(i)) } else { s.dedans(m, i, 0.25) }); }
        for g in 0..40u16 { let id = u.lieux[0].portes[g as usize % 5].id; u.arrive(g, "", id); let q = u.lieux[0].station.as_ref().unwrap().seuils[g as usize % 5].1; let mut c = Corps { p: [q[0], q[1] + 1.0, q[2]], ..Default::default() }; let mut e = Envoi::default(); u.entre(g, &mut c, 0.0, 0.0, &mut e); let mut k = Commande { avance: 127, ..Default::default() };
            for i in 0..60 * 90 { let h = i as f64 / 60.0; if i % 70 == 0 { k.lacet = hasard(628) as f32 / 100.0; k.boutons = [0, 0, pas::SAUT, pas::SERVIR][hasard(4)] | if hasard(2) == 0 { pas::COURSE } else { 0 }; } if i % 900 == 899 { u.geste(g, &c, h, &json!({"temps": hasard(n)}), &mut e); } if i % 1500 == 1499 { u.geste(g, &c, h, &json!({"menu": "temps", "bouton": "cote"}), &mut e); }
                let (avant, pousse) = (c.p, u.gens[&g].pousse); u.corrige(g, &mut c); let loin = (0..3).map(|a| (c.p[a] - avant[a]).powi(2)).sum::<f64>().sqrt(); if !pousse && loin > 0.01 { reposes += 1; println!("reposé à {avant:?} -> {:?}, {}", c.p, u.lieux[0].noms[u.gens[&g].instant]); } u.marche(g, &mut c, &k, &sc, h); pas += 1; let x = &u.gens[&g]; let b = x.bord.as_ref().unwrap(); let s = u.lieux[0].station.as_ref().unwrap();
                assert!(!s.murs(b.dehors).dedans(c.p, &sc.reglages, bit(x.instant)), "dans une paroi : {:?}, {}, dehors {}", c.p, u.lieux[0].noms[x.instant], b.dehors); if !b.dehors { vus.insert(((c.p[0] / 2.0) as i32, (c.p[1] / 2.0) as i32, (c.p[2] / 2.0) as i32)); } } u.parti(g); }
        println!("{pas} pas, {reposes} fois reposé, {} coins de 2 m visités", vus.len()); assert!(reposes < 20);
    }
    /// Des promeneurs au hasard, à toutes les dates : jamais dans un mur, jamais tombés, jamais coincés plus d'un instant ; et la porte est libre partout.
    #[test] fn promenades() {
        let mut u = EspaceTemps::new(sol_ferme()); let scenes: Vec<Scene> = (0..u.lieux.len()).map(|l| u.scene_de(l)).collect(); let mut a = 7u64; let mut hasard = move |n: usize| { a ^= a << 13; a ^= a >> 7; a ^= a << 17; (a >> 20) as usize % n };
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
        let mut u = EspaceTemps::new(sol_ferme()); let (a, b) = (0, u.lieux[0].defaut); let mut n = 0; let s = &u.lieux[0].sols; let mut ou = vec![]; for i in (0..s.l.len()).step_by(37) { let p = |y: f32| [((i % s.n) as f64 + 0.5) * s.c - s.demi, y as f64 + 0.01, ((i / s.n) as f64 + 0.5) * s.c - s.demi]; if let Some(e) = s.l[i].iter().find(|e| e.2 & bit(a) != 0) { let x = &u.lieux[0]; if !x.murs.dedans(p(e.0), &x.reglages, bit(a)) && x.murs.dedans(p(e.0), &x.reglages, bit(b)) { ou.push(p(e.0)); } } }
        for p in &ou { u.arrive(1, "", "1450"); let mut e = Envoi::default(); let mut c = debout(*p); u.entre(1, &mut c, 0.0, 0.0, &mut e); u.geste(1, &c, 1.0, &json!({"temps": b}), &mut e); u.corrige(1, &mut c); let x = &u.lieux[0]; assert!(!x.murs.dedans(c.p, &x.reglages, bit(b))); let d = (c.p[0] - p[0]).hypot(c.p[2] - p[2]); assert!(d < 40.0, "{p:?} -> {:?}", c.p); n += 1; } println!("{n} murs apparus sur quelqu'un, dégagé chaque fois"); assert!(n > 20);
    }
    /// Les dates : une bascule puis son contraire ne laisse rien, et chaque horloge dit vrai.
    #[test] fn dates() {
        let u = EspaceTemps::new(sol_ferme()); for l in &u.lieux { assert!(l.noms.len() <= 128); for p in &l.portes { assert!(p.nom.chars().count() <= 40 && p.instant < l.noms.len()); } let s = l.scene.as_ref().unwrap(); println!("{}", l.bilan); for b in &s.temporaires { assert!(l.horloges.values().any(|h| *h == b.h)); } assert!(s.boites.len() + s.temporaires.len() <= 50_000); assert!(s.formes.len() <= 512, "{}", s.formes.len()); for (n, f) in &s.formes { assert!(f.brute.as_ref().is_none_or(|b| b.len() < 24 << 20), "{n}"); }
            println!("  {} Mo de formes, bascule la plus longue {} horloges", s.formes.values().filter_map(|f| f.brute.as_ref()).map(|b| b.len()).sum::<usize>() >> 20, (1..l.noms.len()).map(|a| l.horloges.keys().filter(|q| (*q & bit(a - 1) != 0) != (*q & bit(a) != 0)).count()).max().unwrap_or(0)); }
    }
}
#[cfg(test)] #[test] fn carte() { let u = lieux_essai(); for l in &u { let s = &l.sols; let q = bit(l.defaut); let mut o = format!("P6\n{} {}\n255\n", s.n, s.n).into_bytes(); let d = [((l.depart[0] + s.demi) / s.c) as usize, ((l.depart[2] + s.demi) / s.c) as usize]; for i in 0..s.n * s.n { let e = s.l[i].iter().filter(|e| e.1 & q != 0).max_by(|a, b| a.0.total_cmp(&b.0)); let (x, z) = (i % s.n, i / s.n); let v = e.map_or(0, |e| (e.0 * 6.0 + 60.0).clamp(20.0, 255.0) as u8); let k = if x.abs_diff(d[0]).max(z.abs_diff(d[1])) < 3 { [255, 0, 0] } else if s.l[i].iter().any(|e| e.2 & q != 0) { [v / 2, 255, v / 2] } else { [v; 3] }; o.extend(k); } std::fs::write(format!("/tmp/et-carte-{}.ppm", l.nom), o).unwrap(); } }
#[cfg(test)] fn lieux_essai() -> Vec<Lieu> { crate::lieux::tous(std::path::Path::new(&std::env::var("DONNEES").unwrap()), &std::env::temp_dir()).unwrap().into_iter().filter(|l| l.station.is_none()).collect() }
#[cfg(test)] #[test] fn paliers() { for l in &lieux_essai() { let s = &l.sols; for t in [0, l.defaut] { let q = bit(t); let mut m = std::collections::BTreeMap::<i32, usize>::new(); for c in &s.l { if let Some(e) = c.iter().find(|e| e.1 & q != 0) { *m.entry((e.0 * 10.0).round() as i32).or_default() += 1; } } let mut v: Vec<_> = m.into_iter().filter(|x| x.1 > 400).collect(); v.truncate(30); println!("PAL {} {} : {v:?}", l.nom, l.noms[t]); } } }
