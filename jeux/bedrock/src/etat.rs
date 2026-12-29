//! La porte et la visite, sans une ligne de dessin ni de Windows.
//! Reçoit les messages du proxy (`porte`, `pose`, `entre`, `ferme`) et de la souris ; rend, pour chaque image, d'où regarder l'univers et à travers quoi.
//! Repère : celui de Minecraft et des scènes (Y vers le haut ; lacet 0 = +Z, en tournant vers −X), les deux sont les mêmes.
use crate::{camera::{viser, Cam, Camera}, regard::{ecart, Pose, Regard}};
use nexus_pont::*;
use serde_json::{json, Value};
use std::{ffi::{CStr, CString}, path::Path};

/// Un passage : le bas de l'ouverture au milieu, et par où l'on y entre (degrés).
#[derive(Clone, Copy, Debug, PartialEq)]
pub struct Passage { pub p: [f64; 3], pub lacet: f64, pub l: f64, pub h: f64 }

impl Passage {
    /// À droite en entrant, vers le haut, au-delà du plan.
    pub fn ici(&self, v: [f64; 3]) -> [f64; 3] { let d = [v[0] - self.p[0], v[1] - self.p[1], v[2] - self.p[2]]; self.vers_ici(d) }
    pub fn vers_ici(&self, d: [f64; 3]) -> [f64; 3] { let (s, c) = self.lacet.to_radians().sin_cos(); [-d[0] * c - d[2] * s, d[1], -d[0] * s + d[2] * c] }
    pub fn la(&self, q: [f64; 3]) -> [f64; 3] { let d = self.vers_la(q); [self.p[0] + d[0], self.p[1] + d[1], self.p[2] + d[2]] }
    pub fn vers_la(&self, q: [f64; 3]) -> [f64; 3] { let (s, c) = self.lacet.to_radians().sin_cos(); [-q[0] * c - q[2] * s, q[1], -q[0] * s + q[2] * c] }
    fn dedans(&self, q: [f64; 3]) -> bool { q[0].abs() < self.l / 2.0 && q[1] > -0.5 && q[1] < self.h }
}

/// Ce qu'il faut dessiner à cette image.
#[derive(Clone, Debug)]
pub struct Vue {
    /// L'œil dans la scène.
    pub oeil: [f64; 3], pub lacet: f64, pub tangage: f64,
    /// Champ de vision vertical, en degrés.
    pub champ: f64,
    /// Dehors : la porte et l'œil dans le monde de Minecraft, et les blocs qui la cachent. Absent pendant la visite : tout l'écran.
    pub trou: Option<Trou>,
    /// La porte du côté de la scène.
    pub arrivee: Passage,
    /// Le côté où se tient l'œil : 1 devant la porte (il regarde au-delà), −1 derrière. Elle se voit et se passe des deux.
    pub cote: f64,
    /// Pendant la visite : la porte dans le monde de Minecraft, et d'où l'image du jeu a été prise. Sans image : un voile.
    pub jeu: Option<(Passage, Option<Cam>)>,
    /// Le temps que le jeu reprenne sa vue après un retour : sa dernière image sur tout l'écran.
    pub plein: bool,
}
#[derive(Clone, Debug)]
pub struct Trou { pub porte: Passage, pub oeil: [f64; 3], pub lacet: f64, pub murs: Vec<[i32; 3]> }

#[derive(Clone, Copy, Default, Debug)]
pub struct Touches { pub avance: f32, pub cote: f32, pub saut: bool, pub course: bool, pub agir: bool, pub rentrer: bool }

pub struct Etat {
    pub regard: Regard,
    /// De combien l'image du jeu est en retard sur la nôtre (ms).
    pub retard: f64,
    monde: *mut Monde, pub visite: *mut Visiteur, adresse: String, essai: f64, pret: bool,
    porte: Option<Passage>, champ: f64, murs: Vec<[i32; 3]>,
    dedans: bool, lacet: f64, tangage: f64, souris: (f64, f64), avant: Option<[f64; 3]>, agissait: bool,
    /// La caméra du jeu, et d'où a été prise l'image qu'on tient.
    camera: Camera, image: Option<Cam>, demande: f64,
    /// De combien une image du jeu est en retard sur l'ordre donné à sa caméra (ms), en plus de son heure.
    pub retard_jeu: f64,
    /// Le programme sait prendre l'image du jeu.
    pub capture: bool,
    /// Ce que l'œil doit encore rattraper après le passage, et depuis quand ; le retour en cours.
    ecart: ([f64; 3], f64), allure: (f64, [f64; 3], [f64; 3]), sortie: Option<Sortie>, mesure: Mesure, entree: f64,
    forcees: Option<Touches>, dit: f64, pub reponses: Vec<Value>, pub souci: String, pub cible: String,
}

/// Le retard de l'image du jeu, mesuré : la porte dans le dos du visiteur, sa caméra regarde d'un coup le ciel, puis revient. Entre l'ordre et la première image changée, c'est lui.
#[derive(Default)]
struct Mesure { pas: u8, envoi: f64, ordre: f64, avant: Vec<u8>, vus: Vec<f64> }
const MESURES: usize = 6;
struct Sortie { fin: f64, oeil: [f64; 3], lacet: f64, tangage: f64 }
const RATTRAPE: f64 = 140.0;
/// Le jeu montrera sa vue à peu près dans ce temps-là (ms) : on lui demande celle où le visiteur sera.
const AVANCE: f64 = 90.0;

fn c(s: &str) -> CString { CString::new(s.replace('\0', "")).unwrap() }
fn lire(p: *const std::ffi::c_char) -> String { if p.is_null() { String::new() } else { unsafe { CStr::from_ptr(p) }.to_string_lossy().into_owned() } }
fn trois(v: &Value) -> Option<[f64; 3]> { let a = v.as_array().filter(|a| a.len() == 3)?; let r = [a[0].as_f64()?, a[1].as_f64()?, a[2].as_f64()?]; r.iter().all(|x| x.is_finite() && x.abs() < 1e8).then_some(r) }
fn nombre(v: &Value, d: f64) -> f64 { v.as_f64().filter(|x| x.is_finite()).unwrap_or(d) }

impl Etat {
    /// `seul` : sans la liaison du multivers, pour un univers sur cette machine.
    pub fn new(dossier: &Path, seul: bool) -> Etat {
        let monde = nx_monde_ouvrir(c(&dossier.to_string_lossy()).as_ptr(), c(&json!({"seul": seul}).to_string()).as_ptr());
        Etat { regard: Regard::default(), retard: 0.0, monde, visite: std::ptr::null_mut(), adresse: String::new(), essai: 0.0, pret: false, porte: None, champ: 70.0, murs: vec![], dedans: false, lacet: 0.0, tangage: 0.0, souris: (0.0, 0.0), avant: None, agissait: false, camera: Camera::default(), image: None, demande: 0.0, retard_jeu: 60.0, capture: false, ecart: ([0.0; 3], 0.0), allure: (0.0, [0.0; 3], [0.0; 3]), sortie: None, mesure: Mesure::default(), entree: 0.0, forcees: None, dit: 0.0, reponses: vec![], souci: String::new(), cible: String::new() }
    }
    pub fn dedans(&self) -> bool { self.dedans }
    pub fn pret(&self) -> bool { self.pret }
    /// Faut-il l'image du jeu ? Faux dehors, et au retour, où l'on garde la dernière.
    pub fn veut_image(&self) -> bool { self.capture && self.dedans }
    /// Pendant qu'on mesure le retard : quelques pixels de chaque image du jeu.
    pub fn veut_empreinte(&self) -> bool { self.dedans && self.mesure.vus.len() < MESURES }
    /// Une image du jeu, prise à l'heure `h`.
    pub fn image_du_jeu(&mut self, h: f64, empreinte: Vec<u8>) {
        let m = &mut self.mesure;
        if m.pas == 0 { m.avant = empreinte; } else if m.ordre > 0.0 && h > m.ordre && m.avant.len() == empreinte.len() && !empreinte.is_empty() && m.avant.iter().zip(&empreinte).map(|(a, b)| a.abs_diff(*b) as f64).sum::<f64>() / empreinte.len() as f64 > 14.0 {
            // L'ordre tombe n'importe quand entre deux images : la plus courte mesure est la bonne.
            m.vus.push(h - m.ordre); m.avant = empreinte; m.pas = 3 - m.pas; m.envoi = 0.0; m.ordre = 0.0; self.retard_jeu = m.vus.iter().copied().fold(f64::MAX, f64::min).clamp(0.0, 250.0); if m.pas == 1 { m.pas = 0; m.avant.clear(); }
        }
        if let Some(c) = self.camera.a(h - self.retard_jeu) { self.image = Some(c); } }
    pub fn vue_du_jeu(&self) -> Option<Cam> { self.image }

    pub fn message(&mut self, m: &Value) {
        match m["t"].as_str() {
            Some("souris") => { let (x, y) = (nombre(&m["x"], 0.0), nombre(&m["y"], 0.0)); self.souris(nombre(&m["h"], 0.0), x, y); }
            Some("porte") => {
                let Some(p) = trois(&m["p"]) else { return };
                self.porte = Some(Passage { p, lacet: nombre(&m["yaw"], 0.0), l: nombre(&m["l"], 2.0).clamp(0.5, 16.0), h: nombre(&m["h"], 3.0).clamp(0.5, 16.0) });
                self.champ = nombre(&m["champ"], 70.0).clamp(20.0, 120.0);
                let a = m["univers"].as_str().unwrap_or(""); if a != self.adresse && !self.dedans { self.quitter(); self.adresse = a.into(); self.essai = 0.0; }
            }
            // Le proxy a déjà rendu la main (nous nous sommes tus trop longtemps) : ne pas rester devant le jeu.
            Some("pose") if self.dedans && crate::maintenant() - self.entree > 300.0 => self.rentrer(),
            Some("pose") => if !self.dedans { if let Some(oeil) = trois(&m["oeil"]) {
                self.regard.pose(Pose { h: nombre(&m["h"], 0.0), oeil, lacet: nombre(&m["lacet"], 0.0), tangage: nombre(&m["tangage"], 0.0) });
                self.murs = m["murs"].as_array().map_or(vec![], |l| l.iter().take(64).filter_map(trois).map(|b| b.map(|x| x as i32)).collect());
                // Le jeu a rendu la vue au joueur : encore une image ou deux avant de la voir à l'écran.
                if let Some(s) = &mut self.sortie { s.fin = s.fin.min(crate::maintenant() + self.retard_jeu + 15.0); }
            } },
            Some("entre") => self.entrer(m),
            Some("vue") => if let Some(oeil) = trois(&m["oeil"]) { if self.mesure.pas > 0 && m["glisse"].as_f64() == Some(0.0) && self.mesure.ordre == 0.0 { self.mesure.ordre = nombre(&m["h"], 0.0); } self.camera.vue(nombre(&m["h"], 0.0), nombre(&m["glisse"], 0.0), Cam { oeil, lacet: nombre(&m["lacet"], 0.0), tangage: nombre(&m["tangage"], 0.0), champ: nombre(&m["champ"], 90.0).clamp(30.0, 110.0) }); },
            // Une manette, ou un essai : ce que le jeu dit des commandes, à la place du clavier.
            Some("touches") => self.forcees = m["avance"].is_number().then(|| Touches { avance: nombre(&m["avance"], 0.0) as f32, cote: nombre(&m["cote"], 0.0) as f32, saut: m["saut"] == true, course: m["course"] == true, agir: m["agir"] == true, rentrer: m["rentrer"] == true }),
            Some("ferme") => { self.porte = None; self.quitter(); self.adresse.clear(); }
            _ => {}
        }
    }
    pub fn souris(&mut self, h: f64, x: f64, y: f64) { self.regard.souris(h, x, y); if self.dedans { self.souris.0 += x; self.souris.1 += y; } }

    fn quitter(&mut self) { if !self.visite.is_null() { nx_visite_fermer(self.visite); self.visite = std::ptr::null_mut(); } self.pret = false; if self.dedans { self.dedans = false; self.reponses.push(json!({"t": "revenu"})); } }
    /// La porte du côté de la scène, aussi large que la nôtre.
    fn arrivee(&self) -> Option<Passage> { let mut i = Infos::default(); if self.visite.is_null() || !nx_visite_infos(self.visite, &mut i) { return None; } let q = self.porte?; Some(Passage { p: i.porte, lacet: i.yaw, l: q.l, h: q.h }) }

    fn entrer(&mut self, m: &Value) {
        let (Some(q), Some(a), Some(oeil), Some(elan)) = (self.porte, self.arrivee(), trois(&m["oeil"]), trois(&m["elan"])) else { self.reponses.push(json!({"t": "revenu"})); return };
        if !self.pret { self.reponses.push(json!({"t": "revenu"})); return; }
        // Le regard de cet instant, pas celui du tick : la souris a pu tourner depuis.
        let vu = self.regard.a(crate::maintenant(), self.retard).filter(|p| ecart(p.lacet, nombre(&m["lacet"], 0.0)).abs() < 60.0);
        self.lacet = vu.map_or(nombre(&m["lacet"], 0.0), |p| p.lacet) + a.lacet - q.lacet; self.tangage = vu.map_or(nombre(&m["tangage"], 0.0), |p| p.tangage);
        let vrai = q.ici(oeil); let mut i = vrai; i[1] = (i[1] - 1.62).max(0.0); let pieds = a.la(i);
        // L'image d'avant montrait encore un œil un peu plus loin : on la rejoint en glissant, sinon la scène saute.
        let e = vu.map_or([0.0; 3], |p| { let j = q.ici(p.oeil); a.vers_la([j[0] - vrai[0], j[1] - vrai[1], j[2] - vrai[2]]) }); self.ecart = (if e.iter().all(|x| x.abs() < 1.0) { e } else { [0.0; 3] }, crate::maintenant());
        self.camera.oublier(); self.image = None; self.demande = 0.0; self.sortie = None; self.entree = crate::maintenant(); self.mesure.pas = 0; self.mesure.avant.clear(); let v = a.vers_la(q.vers_ici(elan));
        nx_entrer(self.visite, pieds.as_ptr(), v.as_ptr(), self.lacet.to_radians() as f32);
        self.dedans = true; self.avant = None; self.souris = (0.0, 0.0);
    }
    /// Rentrer chez soi, tout de suite.
    pub fn rentrer(&mut self) { if self.dedans { self.dedans = false; nx_sortir(self.visite); self.reponses.push(json!({"t": "revenu"})); self.regard.oublier(); } }
    /// Repassé par la porte : au même endroit et en regardant pareil de l'autre côté.
    fn ressortir(&mut self, h: f64, oeil: [f64; 3], a: &Passage) {
        let Some(q) = self.porte else { return self.rentrer() }; self.dedans = false; nx_sortir(self.visite); self.regard.oublier(); let oeil = q.la(a.ici(oeil)); let lacet = (self.lacet - a.lacet + q.lacet + 540.0).rem_euclid(360.0) - 180.0;
        self.reponses.push(json!({"t": "revenu", "oeil": oeil, "lacet": lacet, "tangage": self.tangage})); if self.image.is_some() { self.sortie = Some(Sortie { fin: h + 400.0, oeil, lacet, tangage: self.tangage }); }
    }

    /// Une image à l'heure `h` (ms). Rien à dessiner : None.
    pub fn image(&mut self, h: f64, t: Touches) -> Option<Vue> {
        if h - self.dit > 500.0 { self.dit = h; self.reponses.push(json!({"t": "la", "pret": self.pret})); }
        if self.visite.is_null() && !self.adresse.is_empty() && h - self.essai > 5000.0 { self.essai = h; self.visite = nx_visite_ouvrir(self.monde, c(&self.adresse).as_ptr()); }
        if self.visite.is_null() { return None; }
        match nx_visite_tour(self.visite) {
            1 => { let mut i = Infos::default(); if nx_visite_infos(self.visite, &mut i) && i.jeu != 0 { self.souci = "Cet univers est un jeu dessiné autrement (images dressées, salles) : pas encore ici".into(); self.pret = false; return None; } self.pret = true; }
            2 => { self.souci = lire(nx_visite_souci(self.visite)); self.quitter(); self.essai = h; return None; }
            _ => { self.pret = false; return None; }
        }
        self.souci.clear();
        let arrivee = self.arrivee()?; let cote = |z: f64| if z <= 0.0 { 1.0 } else { -1.0 };
        if let (Some(s), Some(porte)) = (&self.sortie, self.porte) { if h < s.fin { return Some(Vue { oeil: s.oeil, lacet: s.lacet, tangage: s.tangage, champ: self.champ, trou: None, arrivee, cote: 1.0, jeu: Some((porte, self.image)), plein: true }); } self.sortie = None; self.image = None; }
        if !self.dedans {
            let porte = self.porte?; let r = self.regard.derniere()?; if h - r.h > 1000.0 { return None; } // le joueur est loin, ou le jeu en pause
            let p = self.regard.a(h, self.retard)?; let i = porte.ici(p.oeil); if i[2].abs() > 64.0 { return None; }
            return Some(Vue { oeil: arrivee.la(i), lacet: p.lacet + arrivee.lacet - porte.lacet, tangage: p.tangage, champ: self.champ, arrivee, cote: cote(i[2]), jeu: None, plein: false, trou: Some(Trou { porte, oeil: p.oeil, lacet: p.lacet, murs: self.murs.clone() }) });
        }
        let t = self.forcees.unwrap_or(t); let (x, y) = std::mem::take(&mut self.souris); let (gx, gy) = self.regard.gain.unwrap_or((0.05, 0.05));
        self.lacet = (self.lacet + x * gx).rem_euclid(360.0); self.tangage = (self.tangage + y * gy).clamp(-90.0, 90.0);
        let mut l = 0f32; if nx_regard(self.visite, &mut l) { self.lacet = l.to_degrees() as f64; }
        nx_marcher(self.visite, t.avance, t.cote, t.saut as u8 | (t.course as u8) << 1, self.lacet.to_radians() as f32);
        let mut p = [0f64; 4]; nx_pieds(self.visite, p.as_mut_ptr()); let oeil = [p[0], p[1] + p[3], p[2]];
        let (sl, cl) = self.lacet.to_radians().sin_cos(); let (st, ct) = self.tangage.to_radians().sin_cos(); let vers = [-sl * ct, -st, cl * ct];
        self.cible = lire(nx_cible(self.visite, oeil.as_ptr(), vers.as_ptr(), t.agir && !self.agissait)); self.agissait = t.agir;
        let i = arrivee.ici([p[0], p[1] + 0.9, p[2]]);
        if t.rentrer { self.rentrer(); return None; }
        if self.avant.is_some_and(|a| (a[2] < 0.0) != (i[2] < 0.0)) && arrivee.dedans(i) { self.ressortir(h, oeil, &arrivee); return self.image(h, t); }
        self.avant = Some(i);
        let k = (1.0 - (h - self.ecart.1) / RATTRAPE).clamp(0.0, 1.0); let voit: [f64; 3] = std::array::from_fn(|j| oeil[j] + self.ecart.0[j] * k); let (z, vrai) = (arrivee.ici(voit)[2], arrivee.ici(oeil)[2]);
        let porte = self.porte?; if self.capture && h - self.demande >= 33.0 {
            let (t0, p0, v0) = self.allure; let dt = h - t0; let v = if dt > 200.0 { [0.0; 3] } else { std::array::from_fn(|j| v0[j] * 0.4 + (oeil[j] - p0[j]) / dt * 0.6) }; self.allure = (h, oeil, v);
            let ici = arrivee.ici(oeil); let mut la = arrivee.ici(std::array::from_fn(|j| oeil[j] + v[j] * AVANCE)); if (la[2] < 0.0) != (ici[2] < 0.0) || (0..3).any(|j| (la[j] - ici[j]).abs() > 1.5) { la = ici; }
            self.demande = h; let mut c = viser(&porte, porte.la(la), self.lacet - arrivee.lacet + porte.lacet, self.tangage, self.champ); let dos = ecart(c.lacet, self.lacet - arrivee.lacet + porte.lacet).abs() > 100.0; let mut saut = false; let m = &mut self.mesure;
            if m.pas == 0 && dos && m.vus.len() < MESURES && !m.avant.is_empty() && self.image.is_some() && h - self.entree > 250.0 { m.pas = 1; m.envoi = 0.0; m.ordre = 0.0; }
            if m.pas > 0 && (!dos || m.envoi > 0.0 && h - m.envoi > 500.0) { m.pas = 0; saut = true; m.avant.clear(); self.entree = h; } // il se retourne, ou rien n'a changé (tout est noir) : tant pis
            if m.pas == 1 { c.tangage = if c.tangage > -40.0 { -85.0 } else { 85.0 }; }
            if m.pas > 0 { if m.envoi > 0.0 { c.champ = 0.0; } else { m.envoi = h; saut = true; } }
            if c.champ > 0.0 { self.reponses.push(json!({"t": "camera", "oeil": c.oeil, "lacet": ecart(c.lacet, 0.0), "tangage": c.tangage, "champ": c.champ, "saut": saut})); } }
        // L'œil encore en deçà du cadre qu'il vient de passer : la porte est déjà derrière lui.
        Some(Vue { oeil: voit, lacet: self.lacet, tangage: self.tangage, champ: self.champ, trou: None, arrivee, cote: cote(z), jeu: ((z < 0.0) == (vrai < 0.0)).then_some((porte, self.image)), plein: false })
    }
}
impl Drop for Etat { fn drop(&mut self) { if !self.visite.is_null() { nx_visite_fermer(self.visite); } nx_monde_fermer(self.monde); } }

#[cfg(test)]
mod essais {
    use super::*;
    #[test]
    fn aller_et_retour_dans_un_repere() {
        for lacet in [0.0, 90.0, -90.0, 180.0, 33.0] {
            let p = Passage { p: [3.0, 64.0, -7.0], lacet, l: 2.0, h: 3.0 }; let q = [0.4, 1.0, -2.5]; let r = p.ici(p.la(q));
            assert!((0..3).all(|i| (r[i] - q[i]).abs() < 1e-9)); let (s, c) = (lacet as f64).to_radians().sin_cos(); assert!((p.vers_ici([-s, 0.0, c])[2] - 1.0).abs() < 1e-9);
        }
    }
}
