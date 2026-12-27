//! Où est l'œil du joueur à l'instant d'une image, alors que le jeu ne le dit que 20 fois par seconde.
//! La place : le jeu glisse d'un tick au suivant, on fait pareil. Le regard : il suit la souris à chaque image ; on lit donc la souris aussi, et on apprend tout seul de combien elle le tourne (sensibilité).
use std::collections::VecDeque;

pub const TICK: f64 = 50.0;
const TICKS: usize = 60;
/// Retards essayés entre un mouvement de souris et le tick qui en tient compte (ms).
const RETARDS: [f64; 11] = [0., 5., 10., 15., 20., 25., 30., 35., 40., 50., 60.];

#[derive(Clone, Copy, Debug, Default)]
pub struct Pose { pub h: f64, pub oeil: [f64; 3], pub lacet: f64, pub tangage: f64 }

#[derive(Default)]
pub struct Regard {
    poses: VecDeque<Pose>,
    /// (heure, somme en x, somme en y)
    souris: VecDeque<(f64, f64, f64)>,
    /// Degrés par point de souris.
    pub gain: Option<(f64, f64)>,
    pub retard: f64,
    /// Depuis combien de ticks ce qu'on mesure contredit ce qu'on a appris.
    doute: u32,
    /// Combien de mesures d'accord entre elles : avant quelques-unes, la première venue peut encore être remplacée.
    sur: u32,
}

pub fn ecart(a: f64, b: f64) -> f64 { (a - b + 540.0).rem_euclid(360.0) - 180.0 }

impl Regard {
    pub fn souris(&mut self, h: f64, dx: f64, dy: f64) {
        let (_, x, y) = self.souris.back().copied().unwrap_or_default();
        self.souris.push_back((h, x + dx, y + dy));
        while self.souris.front().is_some_and(|s| s.0 < h - 5000.0) { self.souris.pop_front(); }
    }
    fn somme(&self, h: f64) -> (f64, f64) {
        let i = self.souris.partition_point(|s| s.0 <= h);
        if i == 0 { self.souris.front().map_or((0.0, 0.0), |s| (s.1, s.2)) } else { (self.souris[i - 1].1, self.souris[i - 1].2) }
    }
    pub fn pose(&mut self, p: Pose) {
        // Un trou ou un saut (téléportation, autre monde) : l'ancien mouvement ne dit plus rien.
        if self.poses.back().is_some_and(|q| p.h - q.h > 1000.0 || (0..3).any(|i| (p.oeil[i] - q.oeil[i]).abs() > 4.0)) { self.poses.clear(); }
        // Tourné d'un coup sans que la souris l'explique : le retour par la porte, une téléportation. L'apprendre comme un geste donnait une sensibilité folle pendant 3 s (vu le 27/12).
        if self.poses.back().is_some_and(|q| { let s = self.gain.map_or(0.0, |g| (self.somme(p.h).0 - self.somme(q.h).0) * g.0); ecart(p.lacet, q.lacet + s).abs() > if self.sur > 20 { 25.0 } else { 90.0 } }) { self.poses.clear(); }
        self.poses.push_back(p);
        if self.poses.len() > TICKS { self.poses.pop_front(); }
        self.apprendre();
    }
    /// Un autre endroit : ne garder que la sensibilité.
    pub fn oublier(&mut self) { self.poses.clear(); }
    pub fn derniere(&self) -> Option<Pose> { self.poses.back().copied() }
    /// Le gain et le retard qui expliquent le mieux les derniers ticks ; rien si la souris n'explique pas le regard (manette, écran tactile).
    fn apprendre(&mut self) {
        let mut mieux: Option<(f64, f64, f64, f64)> = None;
        for r in RETARDS {
            let (mut xx, mut xl, mut ll, mut yy, mut yt, mut tt) = (0.0, 0.0, 0.0, 0.0, 0.0, 0.0);
            for i in 1..self.poses.len() {
                let (a, b) = (self.poses[i - 1], self.poses[i]);
                let (s, t) = (self.somme(a.h - r), self.somme(b.h - r));
                let (x, y, l, g) = (t.0 - s.0, t.1 - s.1, ecart(b.lacet, a.lacet), b.tangage - a.tangage);
                xx += x * x; xl += x * l; ll += l * l;
                if b.tangage.abs() < 89.0 && a.tangage.abs() < 89.0 { yy += y * y; yt += y * g; tt += g * g; }
            }
            if xx < 400.0 || ll < 4.0 { continue; }
            let gx = xl / xx;
            let reste = ll - gx * xl;
            if reste > 0.1 * ll { continue; }
            // En hauteur, la même sensibilité tant qu'on n'a pas assez bougé pour le savoir.
            let gy = if yy > 400.0 && tt > 4.0 { yt / yy } else { gx };
            if mieux.is_none_or(|m| reste < m.0) { mieux = Some((reste, gx, gy, r)); }
        }
        let Some((_, x, y, r)) = mieux else { return }; if !(0.001..2.0).contains(&x) { return; }
        let proche = |a: f64, b: f64| (0.87..1.15).contains(&(a / b)); let y = if proche(y.abs(), x) || proche(y.abs() * 2.0, x) { y } else { self.gain.map_or(x, |g| g.1) };
        // Une mesure sur peu de gestes peut se tromper : elle ne remplace ce qu'on sait que si elle dure plus longtemps que les ticks qu'on garde.
        if self.gain.is_some_and(|g| proche(x, g.0)) { self.sur += 1; } else if self.sur > 20 { self.doute += 1; if self.doute < 80 { return; } self.sur = 0; } else { self.sur = 0; } self.doute = 0; self.gain = Some((x, y)); self.retard = r;
    }
    /// L'œil tel que le jeu le montre à l'heure `h`. `retard` : de combien l'image du jeu est en retard sur la nôtre (ms).
    pub fn a(&self, h: f64, retard: f64) -> Option<Pose> {
        let b = *self.poses.back()?;
        let h = h - retard;
        let Some(a) = self.poses.len().checked_sub(2).map(|i| self.poses[i]) else { return Some(b) };
        let k = ((h - b.h) / TICK).clamp(0.0, 1.0);
        let oeil = std::array::from_fn(|i| a.oeil[i] + (b.oeil[i] - a.oeil[i]) * k);
        let (lacet, tangage) = match self.gain {
            Some((x, y)) => { let (s, t) = (self.somme(b.h - self.retard), self.somme(h)); (b.lacet + (t.0 - s.0) * x, b.tangage + (t.1 - s.1) * y) }
            None => { let k = ((h - b.h) / TICK).clamp(0.0, 1.5); (b.lacet + ecart(b.lacet, a.lacet) * k, b.tangage + (b.tangage - a.tangage) * k) }
        };
        Some(Pose { h, oeil, lacet, tangage: tangage.clamp(-90.0, 90.0) })
    }
}

#[cfg(test)]
mod essais {
    use super::*;
    /// Un faux joueur : souris à 500 Hz, regard qui la suit, un tick toutes les 50 ms arrivé 3 ms plus tard. L'erreur est celle du regard à chaque image (144 par seconde), en degrés.
    fn joue(souris: bool) -> (f64, f64) {
        let (mut r, mut lacet, mut tangage, mut vrai) = (Regard::default(), 170.0, 0.0, vec![]);
        let (mut erreurs, mut tick, mut image) = (vec![], 0.0, 0.0);
        for i in 0..5000 {
            let h = i as f64 * 2.0; let s = h / 1000.0;
            let dx = (14.0 * (s * 5.0).sin() + 5.0 * (s * 17.0).sin()).round(); let dy = (4.0 * (s * 3.0).cos()).round();
            lacet += dx * 0.05; tangage += dy * 0.05;
            if souris { r.souris(h, dx, dy); }
            vrai.push((h, lacet, tangage));
            if h >= tick + 3.0 { let v = vrai.iter().rev().find(|v| v.0 <= tick).unwrap(); r.pose(Pose { h: tick, oeil: [0.0; 3], lacet: (v.1 + 180.0f64).rem_euclid(360.0) - 180.0, tangage: v.2 }); tick += TICK; }
            if h >= image { image += 1000.0 / 144.0; if h > 3000.0 { let p = r.a(h, 0.0).unwrap(); erreurs.push(ecart(p.lacet, lacet).abs()); } }
        }
        erreurs.sort_by(f64::total_cmp);
        (erreurs[erreurs.len() / 2], erreurs[erreurs.len() * 99 / 100])
    }
    #[test]
    fn la_souris_dit_le_regard() {
        let (avec, sans) = (joue(true), joue(false));
        println!("erreur du regard, médiane et pire centième : avec la souris {avec:.3?}°, sans {sans:.3?}°");
        assert!(avec.1 < 0.2 && sans.1 > avec.1 * 5.0);
    }
    /// Le retour par la porte tourne le joueur d'un coup : la sensibilité apprise n'en bouge pas.
    #[test]
    fn un_demi_tour_impose_ne_s_apprend_pas() {
        let (mut r, mut l) = (Regard::default(), 0.0); let tick = |r: &mut Regard, i: usize, l: &mut f64, dx: f64| { let h = i as f64 * TICK; r.souris(h - 20.0, dx, 0.0); *l += dx * 0.13; r.pose(Pose { h, lacet: *l, ..Default::default() }); };
        for i in 0..60 { tick(&mut r, i, &mut l, if i % 8 < 4 { 30.0 } else { -25.0 }); } let g = r.gain.unwrap().0; assert!((g - 0.13).abs() < 0.005, "{g}");
        l += 170.0; for i in 60..90 { tick(&mut r, i, &mut l, 3.0); let g = r.gain.unwrap().0; assert!((g - 0.13).abs() < 0.02, "{i} {g}"); }
    }
    #[test]
    fn la_place_glisse_d_un_tick_a_l_autre() {
        let mut r = Regard::default();
        r.pose(Pose { h: 0.0, oeil: [0.0, 0.0, 0.0], ..Default::default() }); r.pose(Pose { h: 50.0, oeil: [1.0, 0.0, 0.0], ..Default::default() });
        assert_eq!(r.a(75.0, 0.0).unwrap().oeil[0], 0.5); assert_eq!(r.a(500.0, 0.0).unwrap().oeil[0], 1.0);
    }
}
