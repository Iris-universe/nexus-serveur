//! Voir Minecraft depuis l'univers : le proxy pose la caméra du jeu où se tiendrait le visiteur de l'autre côté, et l'image de la fenêtre va dans la porte.
//! L'image a toujours un peu de retard : on retient où était la caméra à chaque instant, pour poser chaque image d'après sa vraie place.
use crate::{etat::Passage, regard::ecart};
use std::collections::VecDeque;

/// Le champ de vision demandé au jeu : plus large que celui du visiteur, pour qu'un coup de souris ne sorte pas tout de suite de l'image.
pub const CHAMP: f64 = 90.0;
/// Au-delà, la caméra n'accompagne plus le visiteur : le monde du jeu n'est chargé qu'autour de son corps.
const LOIN: f64 = 24.0;

#[derive(Clone, Copy, Debug, PartialEq)]
pub struct Cam { pub oeil: [f64; 3], pub lacet: f64, pub tangage: f64, pub champ: f64 }

/// Où est la caméra du jeu, d'après ce que le proxy lui a dit : à chaque ordre elle glisse de sa place à la suivante.
#[derive(Default)]
pub struct Camera { l: VecDeque<(f64, f64, Cam, Cam)> }
impl Camera {
    pub fn oublier(&mut self) { self.l.clear(); }
    pub fn vue(&mut self, h: f64, glisse: f64, but: Cam) { let d = if glisse > 0.0 { self.a(h).unwrap_or(but) } else { but }; self.l.push_back((h, glisse, d, but)); if self.l.len() > 64 { self.l.pop_front(); } }
    pub fn a(&self, h: f64) -> Option<Cam> {
        let (t, g, d, b) = self.l.iter().rev().find(|x| x.0 <= h)?; let k = if *g > 0.0 { ((h - t) / g).clamp(0.0, 1.0) } else { 1.0 };
        Some(Cam { oeil: std::array::from_fn(|i| d.oeil[i] + (b.oeil[i] - d.oeil[i]) * k), lacet: d.lacet + ecart(b.lacet, d.lacet) * k, tangage: d.tangage + (b.tangage - d.tangage) * k, champ: b.champ })
    }
}

fn devant(lacet: f64, tangage: f64) -> [f64; 3] { let ((s, c), (t, u)) = (lacet.to_radians().sin_cos(), tangage.to_radians().sin_cos()); [-s * u, -t, c * u] }
/// D'où et vers où le jeu doit regarder, pour un œil placé là dans son monde. De loin, le milieu de la porte : tourner la tête n'y change rien, l'image tient. De près, ce que le visiteur en voit.
pub fn viser(porte: &Passage, oeil: [f64; 3], lacet: f64, tangage: f64, champ: f64) -> Cam {
    let milieu = porte.la([0.0, porte.h / 2.0, 0.0]); let v: [f64; 3] = std::array::from_fn(|i| milieu[i] - oeil[i]); let d = norme(v).max(0.01); let centre = v.map(|x| x / d);
    let oeil = if d > LOIN { std::array::from_fn(|i| milieu[i] - centre[i] * LOIN) } else { oeil };
    let w = ((3.0 - d) / 1.6).clamp(0.0, 1.0); let mut vers = centre;
    if w > 0.0 {
        let f = devant(lacet, tangage); let limite = (champ / 2.0 * 1.6).to_radians().cos(); let mut s = [0.0; 3];
        for i in 0..7 { for j in 0..9 { let p = porte.la([(i as f64 / 6.0 - 0.5) * porte.l, j as f64 / 8.0 * porte.h, 0.0]); let q: [f64; 3] = std::array::from_fn(|k| p[k] - oeil[k]); let n = norme(q).max(1e-6); let q = q.map(|x| x / n); if (0..3).map(|k| q[k] * f[k]).sum::<f64>() > limite { for k in 0..3 { s[k] += q[k]; } } } }
        let n = norme(s); if n > 0.5 { // le nez dans la porte, il en voit tout l'écran : son propre regard
            let pres = ((0.9 - d_plan(porte, oeil)) / 0.6).clamp(0.0, 1.0); let vu: [f64; 3] = std::array::from_fn(|k| s[k] / n * (1.0 - pres) + f[k] * pres); vers = std::array::from_fn(|k| centre[k] * (1.0 - w) + vu[k] * w); }
    }
    let n = norme(vers).max(1e-6); Cam { oeil, lacet: (-vers[0]).atan2(vers[2]).to_degrees(), tangage: -(vers[1] / n).clamp(-1.0, 1.0).asin().to_degrees(), champ: CHAMP }
}
fn d_plan(p: &Passage, o: [f64; 3]) -> f64 { p.ici(o)[2].abs() }
fn norme(v: [f64; 3]) -> f64 { v.iter().map(|x| x * x).sum::<f64>().sqrt() }

#[cfg(test)]
mod essais {
    use super::*;
    fn cam(x: f64, lacet: f64) -> Cam { Cam { oeil: [x, 0.0, 0.0], lacet, tangage: 0.0, champ: CHAMP } }
    #[test]
    fn elle_glisse_d_un_ordre_au_suivant() {
        let mut c = Camera::default(); assert!(c.a(0.0).is_none()); c.vue(100.0, 0.0, cam(0.0, 170.0)); c.vue(150.0, 50.0, cam(1.0, -170.0));
        assert!(c.a(99.0).is_none()); assert_eq!(c.a(149.0).unwrap().oeil[0], 0.0); let m = c.a(175.0).unwrap(); assert!((m.oeil[0] - 0.5).abs() < 1e-9 && (m.lacet - 180.0).abs() < 1e-9);
        c.vue(175.0, 50.0, cam(3.0, 180.0)); assert!((c.a(175.0).unwrap().oeil[0] - 0.5).abs() < 1e-9); assert_eq!(c.a(900.0).unwrap().oeil[0], 3.0);
    }
    /// Partout où le visiteur voit un bout de la porte, le jeu le regarde aussi, avec de la marge.
    #[test]
    fn la_porte_est_toujours_dans_l_image() {
        for tourne in [0.0, 90.0, 37.0] { let p = Passage { p: [3.0, 64.0, -7.0], lacet: tourne, l: 2.0, h: 3.0 }; let mut pire = 1.0f64;
            for z in [-15.0, -6.0, -2.5, -1.5, -0.8, -0.3, 0.3, 1.0, 2.0, 5.0, 12.0] { for x in [-3.0, -0.8, 0.0, 0.8, 3.0] { for dl in (-180..180).step_by(15) { for t in [-50.0, -20.0, 0.0, 20.0, 50.0] {
                let o = p.la([x, 1.62, z]); let l = tourne + dl as f64; let c = viser(&p, o, l, t, 70.0); let (mut vus, mut dans) = (0, 0);
                for i in 0..9 { for j in 0..13 { let q = p.la([(i as f64 / 8.0 - 0.5) * 2.0, j as f64 / 12.0 * 3.0, 0.0]); if ecran(o, l, t, 70.0, q).is_some_and(|u| u.0.abs() < 1.0 && u.1.abs() < 1.0) { vus += 1; if ecran(c.oeil, c.lacet, c.tangage, c.champ, q).is_some_and(|u| u.0.abs() < 1.0 && u.1.abs() < 1.0) { dans += 1; } } } }
                if vus > 7 { let k = dans as f64 / vus as f64; if k < pire { pire = k; println!("z {z} x {x} lacet {dl} tangage {t} : {k:.2} ({vus})"); } }
            } } } } assert!(pire > 0.9, "{pire}"); }
    }
    fn ecran(o: [f64; 3], lacet: f64, tangage: f64, champ: f64, p: [f64; 3]) -> Option<(f64, f64)> { let ((s, c), (t, u)) = (lacet.to_radians().sin_cos(), tangage.to_radians().sin_cos()); let d: [f64; 3] = std::array::from_fn(|i| p[i] - o[i]); let f = -s * u * d[0] - t * d[1] + c * u * d[2]; let r = -c * d[0] - s * d[2]; let h = -s * t * d[0] + u * d[1] + c * t * d[2]; let g = 1.0 / (champ / 2.0).to_radians().tan(); (f > 0.01).then(|| (r * g * 9.0 / 16.0 / f, h * g / f)) }
}
