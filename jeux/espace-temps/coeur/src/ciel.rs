//! Où est chaque astre, comment il tourne, et la taille de l'univers : des fonctions du temps, pas des tableaux.
//!
//! · planètes : ellipses de Kepler du JPL (E. M. Standish, « Approximate Positions of the Planets »), bonnes de 3000 av. J.-C. à 3000 ap. J.-C. ;
//! · Lune : les 16 plus grands termes de la série de Meeus / ELP-2000/82 ;
//! · rotation : pôles et méridiens de l'Union astronomique internationale ; pour la Terre, temps sidéral et précession ;
//! · univers : modèle plat de Planck 2018.
//!
//! Au-delà de ±5 000 ans, la forme des orbites reste juste à peu près, mais la PLACE d'une planète sur son orbite ne veut plus rien dire.

#[derive(Clone, Copy, Debug, PartialEq, Default)]
pub struct V3(pub f64, pub f64, pub f64);
impl std::ops::Add for V3 {
    type Output = V3;
    fn add(self, b: V3) -> V3 {
        V3(self.0 + b.0, self.1 + b.1, self.2 + b.2)
    }
}
impl std::ops::Sub for V3 {
    type Output = V3;
    fn sub(self, b: V3) -> V3 {
        V3(self.0 - b.0, self.1 - b.1, self.2 - b.2)
    }
}
impl std::ops::Mul<f64> for V3 {
    type Output = V3;
    fn mul(self, k: f64) -> V3 {
        V3(self.0 * k, self.1 * k, self.2 * k)
    }
}
impl V3 {
    pub fn scal(self, b: V3) -> f64 {
        self.0 * b.0 + self.1 * b.1 + self.2 * b.2
    }
    pub fn croix(self, b: V3) -> V3 {
        V3(self.1 * b.2 - self.2 * b.1, self.2 * b.0 - self.0 * b.2, self.0 * b.1 - self.1 * b.0)
    }
    pub fn long(self) -> f64 {
        self.scal(self).sqrt()
    }
    pub fn unite(self) -> V3 {
        self * (1.0 / self.long().max(1e-300))
    }
}
/// Trois lignes.
#[derive(Clone, Copy, Debug)]
pub struct M3(pub V3, pub V3, pub V3);
impl M3 {
    pub fn fois(&self, v: V3) -> V3 {
        V3(self.0.scal(v), self.1.scal(v), self.2.scal(v))
    }
    pub fn transposee(&self) -> M3 {
        M3(V3(self.0 .0, self.1 .0, self.2 .0), V3(self.0 .1, self.1 .1, self.2 .1), V3(self.0 .2, self.1 .2, self.2 .2))
    }
    pub fn apres(&self, b: &M3) -> M3 {
        let t = b.transposee();
        M3(V3(self.0.scal(t.0), self.0.scal(t.1), self.0.scal(t.2)), V3(self.1.scal(t.0), self.1.scal(t.1), self.1.scal(t.2)), V3(self.2.scal(t.0), self.2.scal(t.1), self.2.scal(t.2)))
    }
    pub fn rz(a: f64) -> M3 {
        let (s, c) = a.sin_cos();
        M3(V3(c, -s, 0.0), V3(s, c, 0.0), V3(0.0, 0.0, 1.0))
    }
    pub fn rx(a: f64) -> M3 {
        let (s, c) = a.sin_cos();
        M3(V3(1.0, 0.0, 0.0), V3(0.0, c, -s), V3(0.0, s, c))
    }
}

pub const UA: f64 = 149_597_870_700.0;
pub const PC: f64 = 3.0856775814913673e16;
pub const AL: f64 = 9.4607304725808e15;
pub const AN: f64 = 31_557_600.0;
/// 1er janvier 2000, 12 h : secondes depuis 1970
const J2000: f64 = 946_728_000.0;
const OBL: f64 = 23.43928 * RAD;
const RAD: f64 = std::f64::consts::PI / 180.0;
pub const TERRE: u8 = 3;
pub const LUNE: u8 = 4;
pub const MARS: u8 = 5;
/// la sphère d'où vient la plus vieille lumière
pub const FOND: u8 = 10;

pub struct Corps {
    pub nom: &'static str,
    /// rayon à l'équateur et au pôle, mètres
    pub a: f64,
    pub b: f64,
    /// demi grand axe de l'orbite (autour du Soleil, ou de la Terre pour la Lune), mètres
    pub orbite: f64,
    /// durée d'un tour, jours ; durée d'une rotation, jours
    pub an: f64,
    pub jour: f64,
    /// naissance, secondes depuis 1970
    pub ne: f64,
    pub couleur: [u8; 3],
}
const fn corps(nom: &'static str, a: f64, b: f64, orbite: f64, an: f64, jour: f64, ne: f64, couleur: [u8; 3]) -> Corps {
    Corps { nom, a: a * 1e3, b: b * 1e3, orbite: orbite * UA, an, jour, ne: ne * 1e9 * AN, couleur }
}
pub const CORPS: [Corps; 11] = [
    corps("Soleil", 695_700.0, 695_700.0, 0.0, 1e9, 25.38, -4.6, [255, 236, 170]),
    corps("Mercure", 2440.53, 2438.26, 0.387, 87.97, 58.646, -4.55, [150, 143, 137]),
    corps("Vénus", 6051.8, 6051.8, 0.723, 224.7, 243.02, -4.55, [226, 200, 142]),
    corps("Terre", 6378.137, 6356.752314245, 1.0, 365.256, 0.99727, -4.54, [70, 120, 180]),
    corps("Lune", 1737.4, 1737.4, 0.00257, 27.3217, 27.3217, -4.51, [160, 156, 150]),
    corps("Mars", 3396.19, 3376.2, 1.524, 686.98, 1.02596, -4.55, [190, 110, 70]),
    corps("Jupiter", 71492.0, 66854.0, 5.203, 4332.6, 0.41354, -4.56, [200, 170, 135]),
    corps("Saturne", 60268.0, 54364.0, 9.537, 10759.0, 0.44401, -4.55, [222, 200, 150]),
    corps("Uranus", 25559.0, 24973.0, 19.19, 30687.0, 0.71833, -4.5, [160, 212, 220]),
    corps("Neptune", 24764.0, 24341.0, 30.07, 60190.0, 0.67125, -4.5, [75, 110, 205]),
    corps("Le bord de l'univers visible", 4.4e23, 4.4e23, 0.0, 1e9, 1e9, -13.787, [200, 120, 60]),
];

/// Un point du sol, dans le repère de l'astre (ellipsoïde), en mètres. L'altitude est comptée depuis l'ellipsoïde.
pub fn surface(c: u8, lon: f64, lat: f64, alt: f64) -> V3 {
    let k = &CORPS[c as usize];
    let ((sl, cl), (sp, cp)) = ((lon * RAD).sin_cos(), (lat * RAD).sin_cos());
    let n = k.a * k.a / (k.a * k.a * cp * cp + k.b * k.b * sp * sp).sqrt();
    V3((n + alt) * cp * cl, (n + alt) * cp * sl, (n * k.b * k.b / (k.a * k.a) + alt) * sp)
}
/// Est, nord, haut en un point du sol.
pub fn est_nord_haut(lon: f64, lat: f64) -> M3 {
    let ((sl, cl), (sp, cp)) = ((lon * RAD).sin_cos(), (lat * RAD).sin_cos());
    M3(V3(-sl, cl, 0.0), V3(-sp * cl, -sp * sl, cp), V3(cp * cl, cp * sl, sp))
}

/// écliptique J2000 → équateur J2000 (ICRS)
pub fn ecl(v: V3) -> V3 {
    M3::rx(OBL).fois(v)
}
/// a, e, i, L, longitude du périhélie, longitude du nœud ; puis leurs dérives par siècle. Deux jeux : 1800-2050, et 3000 av. J.-C. - 3000 ap. J.-C.
type Ellipse = [f64; 12];
const COURT: [Ellipse; 8] = [
    [0.38709927, 0.20563593, 7.00497902, 252.25032350, 77.45779628, 48.33076593, 0.00000037, 0.00001906, -0.00594749, 149472.67411175, 0.16047689, -0.12534081],
    [0.72333566, 0.00677672, 3.39467605, 181.97909950, 131.60246718, 76.67984255, 0.00000390, -0.00004107, -0.00078890, 58517.81538729, 0.00268329, -0.27769418],
    [1.00000261, 0.01671123, -0.00001531, 100.46457166, 102.93768193, 0.0, 0.00000562, -0.00004392, -0.01294668, 35999.37244981, 0.32327364, 0.0],
    [1.52371034, 0.09339410, 1.84969142, -4.55343205, -23.94362959, 49.55953891, 0.00001847, 0.00007882, -0.00813131, 19140.30268499, 0.44441088, -0.29257343],
    [5.20288700, 0.04838624, 1.30439695, 34.39644051, 14.72847983, 100.47390909, -0.00011607, -0.00013253, -0.00183714, 3034.74612775, 0.21252668, 0.20469106],
    [9.53667594, 0.05386179, 2.48599187, 49.95424423, 92.59887831, 113.66242448, -0.00125060, -0.00050991, 0.00193609, 1222.49362201, -0.41897216, -0.28867794],
    [19.18916464, 0.04725744, 0.77263783, 313.23810451, 170.95427630, 74.01692503, -0.00196176, -0.00004397, -0.00242939, 428.48202785, 0.40805281, 0.04240589],
    [30.06992276, 0.00859048, 1.77004347, -55.12002969, 44.96476227, 131.78422574, 0.00026291, 0.00005105, 0.00035372, 218.45945325, -0.32241464, -0.00508664],
];
const LONG: [Ellipse; 8] = [
    [0.38709843, 0.20563661, 7.00559432, 252.25166724, 77.45771895, 48.33961819, 0.0, 0.00002123, -0.00590158, 149472.67486623, 0.15940013, -0.12214182],
    [0.72332102, 0.00676399, 3.39777545, 181.97970850, 131.76755713, 76.67261496, -0.00000026, -0.00005107, 0.00043494, 58517.81560260, 0.05679648, -0.27274174],
    [1.00000018, 0.01673163, -0.00054346, 100.46691572, 102.93005885, -5.11260389, -0.00000003, -0.00003661, -0.01337178, 35999.37306329, 0.31795260, -0.24123856],
    [1.52371243, 0.09336511, 1.85181869, -4.56813164, -23.91744784, 49.71320984, 0.00000097, 0.00009149, -0.00724757, 19140.29934243, 0.45223625, -0.26852431],
    [5.20248019, 0.04853590, 1.29861416, 34.33479152, 14.27495244, 100.29282654, -0.00002864, 0.00018026, -0.00322699, 3034.90371757, 0.18199196, 0.13024619],
    [9.54149883, 0.05550825, 2.49424102, 50.07571329, 92.86136063, 113.63998702, -0.00003065, -0.00032044, 0.00451969, 1222.11494724, 0.54179478, -0.25015002],
    [19.18797948, 0.04685740, 0.77298127, 314.20276625, 172.43404441, 73.96250215, -0.00020455, -0.00001550, -0.00180155, 428.49512595, 0.09266985, 0.05739699],
    [30.06952752, 0.00895439, 1.77005520, 304.22289287, 46.68158724, 131.78635853, 0.00006447, 0.00000818, 0.00022400, 218.46515314, 0.01009938, -0.00606302],
];
/// b, c, s, f : le va-et-vient de Jupiter à Neptune sur des siècles
const SECOUE: [[f64; 4]; 4] = [
    [-0.00012452, 0.06064060, -0.35635438, 38.35125000],
    [0.00025899, -0.13434469, 0.87320147, 38.35125000],
    [0.00058331, -0.97731848, 0.17689245, 7.67025000],
    [-0.00041348, 0.68346318, -0.10162547, 7.67025000],
];

/// siècles depuis 2000 (temps des éphémérides : 69 s d'avance sur l'heure universelle, supposé constant)
fn siecles(t: f64) -> f64 {
    (t + 69.0 - J2000) / (AN * 100.0)
}
fn kepler(i: usize, t: f64, phase: f64) -> V3 {
    let s = siecles(t);
    let court = (-2.0..=0.5).contains(&s);
    let e = if court { &COURT[i] } else { &LONG[i] };
    // hors de la durée de validité, seule la planète avance : l'ellipse, elle, ne bouge plus
    let c = s.clamp(-50.0, 10.0);
    let q = |k: usize| e[k] + e[k + 6] * c;
    let (a, ex, inc, per, noe) = (q(0) * UA, q(1), q(2) * RAD, q(4), q(5));
    let l = e[3] + (e[9] * siecles(phase)) % 360.0;
    let mut m = l - per;
    if i >= 4 && !court {
        let [b, cc, ss, f] = SECOUE[i - 4];
        m += b * c * c + cc * (f * c * RAD).cos() + ss * (f * c * RAD).sin();
    }
    let m = m.rem_euclid(360.0) * RAD;
    let mut u = m + ex * m.sin();
    for _ in 0..12 {
        u -= (u - ex * u.sin() - m) / (1.0 - ex * u.cos());
    }
    ellipse(a, ex, inc, per * RAD, noe * RAD, u)
}
fn ellipse(a: f64, ex: f64, inc: f64, per: f64, noe: f64, u: f64) -> V3 {
    let v = V3(a * (u.cos() - ex), a * (1.0 - ex * ex).sqrt() * u.sin(), 0.0);
    ecl(M3::rz(noe).fois(M3::rx(inc).fois(M3::rz(per - noe).fois(v))))
}
fn rang(c: u8) -> Option<usize> {
    match c {
        1..=3 => Some(c as usize - 1),
        5..=9 => Some(c as usize - 2),
        _ => None,
    }
}

/// D, M, M', F ; longitude (1e-6 degré), distance (m)
const LUNE_L: [[i32; 6]; 16] = [
    [0, 0, 1, 0, 6288774, -20905355], [2, 0, -1, 0, 1274027, -3699111], [2, 0, 0, 0, 658314, -2955968], [0, 0, 2, 0, 213618, -569925],
    [0, 1, 0, 0, -185116, 48888], [0, 0, 0, 2, -114332, -3149], [2, 0, -2, 0, 58793, 246158], [2, -1, -1, 0, 57066, -152138],
    [2, 0, 1, 0, 53322, -170733], [2, -1, 0, 0, 45758, -204586], [0, 1, -1, 0, -40923, -129620], [1, 0, 0, 0, -34720, 108743],
    [0, 1, 1, 0, -30383, 104755], [2, 0, 0, -2, 15327, 10321], [0, 0, 1, 2, -12528, 0], [0, 0, 1, -2, 10980, 79661],
];
const LUNE_B: [[i32; 5]; 10] = [
    [0, 0, 0, 1, 5128122], [0, 0, 1, 1, 280602], [0, 0, 1, -1, 277693], [2, 0, 0, -1, 173237], [2, 0, -1, 1, 55413],
    [2, 0, -1, -1, 46271], [2, 0, 0, 1, 32573], [0, 0, 2, 1, 17198], [2, 0, 1, -1, 9266], [0, 0, 2, -1, 8822],
];
/// La Lune vue du centre de la Terre, en mètres.
fn lune(t: f64) -> V3 {
    let s = siecles(t);
    let a = |b: f64, v: f64| ((b + v * s) % 360.0) * RAD;
    let (d, m, mm, f) = (a(297.8501921, 445267.1114034), a(357.5291092, 35999.0502909), a(134.9633964, 477198.8675055), a(93.2720950, 483202.0175233));
    let (mut l, mut r, mut b) = (0.0, 385_000_560.0, 0.0);
    for x in LUNE_L {
        let q = x[0] as f64 * d + x[1] as f64 * m + x[2] as f64 * mm + x[3] as f64 * f;
        l += x[4] as f64 * 1e-6 * q.sin();
        r += x[5] as f64 * q.cos();
    }
    for x in LUNE_B {
        b += x[4] as f64 * 1e-6 * (x[0] as f64 * d + x[1] as f64 * m + x[2] as f64 * mm + x[3] as f64 * f).sin();
    }
    // la série donne la longitude depuis l'équinoxe du jour : on retire la précession
    let l = a(218.3164477, 481267.88123421) + (l - 1.396971 * s.clamp(-50.0, 10.0)) * RAD;
    let b = b * RAD;
    ecl(V3(r * b.cos() * l.cos(), r * b.cos() * l.sin(), r * b.sin()))
}

/// La place du centre d'un astre depuis le Soleil, axes fixes (ICRS), en mètres. `phase` : l'instant qui sert à avancer sur l'orbite.
pub fn position_a(c: u8, t: f64, phase: f64) -> V3 {
    if c == TERRE || c == LUNE {
        // la table donne le centre de gravité Terre-Lune : la Terre en est à 1/82 de la distance de la Lune
        let g = kepler(2, t, phase);
        let l = lune(phase);
        let terre = g - l * (1.0 / 82.30057);
        return if c == TERRE { terre } else { terre + l };
    }
    rang(c).map_or(V3::default(), |i| kepler(i, t, phase))
}
pub fn position(c: u8, t: f64) -> V3 {
    position_a(c, t, t)
}
/// La Lune depuis la Terre.
pub fn lune_de_la_terre(phase: f64) -> V3 {
    lune(phase)
}
/// Son orbite à l'instant t : `n` points autour de son centre (le Soleil, ou la Terre pour la Lune).
pub fn orbite(c: u8, t: f64, n: usize) -> Vec<V3> {
    let Some(i) = rang(c) else {
        return if c == LUNE { (0..n).map(|k| lune(t + 27.3217 * 86400.0 * k as f64 / (n - 1) as f64)).collect() } else { Vec::new() };
    };
    let e = &LONG[i];
    let s = siecles(t).clamp(-50.0, 10.0);
    let q = |k: usize| e[k] + e[k + 6] * s;
    (0..n).map(|k| ellipse(q(0) * UA, q(1), q(2) * RAD, q(4) * RAD, q(5) * RAD, k as f64 / (n - 1) as f64 * 2.0 * std::f64::consts::PI)).collect()
}

/// Comment l'astre est tourné : du repère qui tourne avec lui vers les axes fixes.
pub fn rotation_a(c: u8, t: f64, phase: f64) -> M3 {
    let d = (phase - J2000) / 86400.0;
    let s = siecles(t).clamp(-100.0, 100.0);
    if c == TERRE {
        // temps sidéral, puis l'axe qui fait le tour de l'écliptique en 25 772 ans
        let g = (280.46061837 + (360.98564736629 * d) % 360.0) * RAD;
        let prec = -(siecles(t) * 1.396971 % 360.0) * RAD;
        let p = M3::rx(OBL).apres(&M3::rz(-prec)).apres(&M3::rx(-OBL));
        return p.transposee().apres(&M3::rz(g));
    }
    let e = |a: f64, v: f64| ((a + v * d) % 360.0) * RAD;
    let (a, dec, w) = match c {
        0 => (286.13, 63.87, 84.176 + 14.1844 * d % 360.0),
        1 => (281.0103, 61.4155, 329.5988 + 6.1385108 * d % 360.0),
        2 => (272.76, 67.16, 160.20 - 1.4813688 * d % 360.0),
        LUNE => {
            let (e1, e2, e3, e4, e5, e6) = (e(125.045, -0.0529921), e(250.089, -0.1059842), e(260.008, 13.0120009), e(176.625, 13.3407154), e(357.529, 0.9856003), e(311.589, 26.4057084));
            (
                269.9949 + 0.0031 * s - 3.8787 * e1.sin() - 0.1204 * e2.sin() + 0.0700 * e3.sin() - 0.0172 * e4.sin() + 0.0072 * e6.sin(),
                66.5392 + 0.0130 * s + 1.5419 * e1.cos() + 0.0239 * e2.cos() - 0.0278 * e3.cos() + 0.0068 * e4.cos() - 0.0029 * e6.cos(),
                38.3213 + 13.17635815 * d % 360.0 + 3.5610 * e1.sin() + 0.1208 * e2.sin() - 0.0642 * e3.sin() + 0.0158 * e4.sin() + 0.0252 * e5.sin() - 0.0066 * e6.sin(),
            )
        }
        MARS => (317.68143 - 0.1061 * s, 52.88650 - 0.0609 * s, 176.630 + 350.89198226 * d % 360.0),
        6 => (268.056595, 64.495303, 284.95 + 870.5360 * d % 360.0),
        7 => (40.589, 83.537, 38.90 + 810.7939024 * d % 360.0),
        8 => (257.311, -15.175, 203.81 - 501.1600928 * d % 360.0),
        9 => (299.36, 43.46, 249.978 + 541.1397757 * d % 360.0),
        _ => return M3::rz(0.0),
    };
    M3::rz((a + 90.0) * RAD).apres(&M3::rx((90.0 - dec) * RAD)).apres(&M3::rz(w * RAD))
}
pub fn rotation(c: u8, t: f64) -> M3 {
    rotation_a(c, t, t)
}

/// Le pôle nord de la Voie lactée et la direction de son centre, en axes fixes.
pub fn pole_galaxie() -> V3 {
    direction(192.85948, 27.12825)
}
pub fn vers_centre_galaxie() -> V3 {
    direction(266.40499, -28.93617)
}
pub fn direction(ra: f64, dec: f64) -> V3 {
    let ((sa, ca), (sd, cd)) = ((ra * RAD).sin_cos(), (dec * RAD).sin_cos());
    V3(cd * ca, cd * sa, sd)
}

/// Le début de l'univers : 13,787 milliards d'années (Planck 2018), en secondes depuis 1970.
pub const DEBUT: f64 = -13.787e9 * AN;
/// La taille de l'univers par rapport à aujourd'hui, selon son âge : univers plat, H0 = 67,66, matière 31,11 %, lumière 0,0091 %.
pub fn taille(t: f64) -> f64 {
    const OM: f64 = 0.3111;
    const OR: f64 = 9.1e-5;
    let h0 = 67.66e3 / (1e6 * PC);
    let age = (t - DEBUT).max(1.0);
    // l'âge pour une taille a : une somme sur ln a ; puis on cherche a par moitiés
    let age_de = |la: f64| {
        let (mut s, n) = (0.0, 160);
        let bas = -32.0;
        for i in 0..n {
            let a = (bas + (la - bas) * (i as f64 + 0.5) / n as f64).exp();
            s += 1.0 / (h0 * (OM / a.powi(3) + OR / a.powi(4) + 1.0 - OM - OR).sqrt());
        }
        s * (la - bas) / n as f64
    };
    let (mut b, mut h) = (-30.0, 0.05);
    for _ in 0..44 {
        let m = (b + h) / 2.0;
        if age_de(m) < age { b = m } else { h = m }
    }
    ((b + h) / 2.0).exp().min(1.0)
}

/// Le niveau de la mer depuis 800 000 ans, tous les 4 000 ans, en mètres (Spratt et Lisiecki 2016 ; ±12 m).
const MER: &[i16] = &[0, 0, -7, -49, -98, -116, -130, -112, -96, -97, -83, -72, -72, -68, -78, -77, -77, -68, -43, -26, -32, -27, -41, -39, -25, -17, -32, -42, -44, -24, 0, -5, -37, -105, -124, -120, -103, -92, -80, -88, -85, -71, -60, -62, -56, -62, -63, -54, -38, -22, -10, -21, -8, -3, -10, -49, -68, -65, -39, -15, -26, -56, -84, -90, -85, -76, -80, -88, -77, -54, -42, -39, -48, -53, -43, -40, -36, -31, -19, -7, -6, -4, -1, -37, -72, -91, -99, -95, -83, -92, -85, -63, -45, -45, -51, -23, -21, -18, -18, -3, 18, 19, 10, -13, -34, -61, -85, -123, -120, -113, -99, -99, -96, -96, -89, -81, -73, -52, -41, -29, -32, -24, -17, -10, -18, -22, -30, -47, -52, -47, -45, -50, -48, -53, -64, -58, -53, -59, -58, -52, -36, -30, -13, -6, -12, -32, -53, -45, -28, -23, -41, -33, -15, -18, -16, -78, -103, -111, -103, -111, -93, -82, -86, -85, -82, -75, -79, -66, -65, -53, -38, -21, -11, -13, -9, -21, -31, -57, -68, -83, -88, -66, -44, -41, -50, -56, -67, -73, -65, -59, -50, -39, -27, -12, -9, -13, -22, -54, -87, -95, ];
pub fn mer(t: f64) -> f64 {
    let x = -t / (AN * 4000.0);
    if x <= 0.0 || x >= (MER.len() - 1) as f64 {
        return 0.0;
    }
    let i = x as usize;
    MER[i] as f64 + (MER[i + 1] - MER[i]) as f64 * (x - i as f64)
}

#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn l_univers_a_la_bonne_taille() {
        assert!((taille(0.0) - 1.0).abs() < 0.004, "{}", taille(0.0));
        // la lumière libérée à 370 000 ans : 1 090 fois plus petit
        let r = 1.0 / taille(DEBUT + 372_000.0 * AN);
        println!("à 372 000 ans, l'univers était {r:.0} fois plus petit");
        assert!((r - 1090.0).abs() < 25.0);
    }
    #[test]
    fn la_lune_nous_montre_sa_face() {
        for j in 0..400 {
            let t = 1.7e9 + j as f64 * 86400.0;
            let v = rotation(LUNE, t).transposee().fois(lune_de_la_terre(t) * -1.0).unite();
            assert!(v.0 > 0.97, "{v:?}");
        }
    }
    #[test]
    fn mer_basse_pendant_la_glace() {
        assert_eq!(mer(0.0), 0.0);
        assert!(mer(-21_000.0 * AN) < -100.0);
    }
}
