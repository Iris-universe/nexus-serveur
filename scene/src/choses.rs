//! Ce qui bouge librement : une chose a une place, un sens, une taille, une forme, et des os si elle en a. Un moteur de jeu dit où elles sont ; seuls les changements partent.
//! Message binaire 5. Celui qui reçoit glisse d'une place connue à la suivante. Une chose solide se dessine là où elle sera quand nos pas arriveront : on tient dessus.
use crate::{lecture::{mul, trs, Forme, M}, pas::Boite};
use std::collections::{HashMap, VecDeque};

/// Au plus, à la fois.
pub const CHOSES: usize = 4096; pub const OS: usize = 64;
/// Combien de temps après on les montre : il faut connaître la place suivante pour y glisser.
pub const RETARD: f64 = 0.12;
pub const SOLIDE: u8 = 1; pub const SAUTE: u8 = 2; const REPART: u8 = 4; const ECHELLE: u8 = 8; const BOITE: u8 = 16; const OSSEUX: u8 = 32; const VITESSE: u8 = 64;

/// La place d'un os par rapport à son parent.
#[derive(Clone, Copy, Debug, PartialEq)] #[repr(C)] pub struct PoseOs { pub p: [f32; 3], pub q: [f32; 4] }
/// `f` : son rang dans `decor.choses`. `drapeaux` : SOLIDE (on s'y cogne, on tient dessus), SAUTE (elle vient d'être déplacée d'un coup : pas de glissade). `bas`, `haut` : sa boîte autour de `p`, dans les axes du monde. `os` : où commencent les siens dans la liste, combien.
#[derive(Clone, Copy, Debug)] pub struct Chose { pub id: u16, pub f: u16, pub drapeaux: u8, pub p: [f32; 3], pub q: [f32; 4], pub e: [f32; 3], pub v: [f32; 3], pub bas: [f32; 3], pub haut: [f32; 3], pub os: (u32, u32) }
impl Chose { pub fn boite(&self) -> Boite { Boite { a: std::array::from_fn(|i| (self.p[i] + self.bas[i]) as f64), b: std::array::from_fn(|i| (self.p[i] + self.haut[i]) as f64), h: crate::pas::MOBILE, dir: self.v.map(|x| x as f64) } } }

fn court(q: [f32; 4]) -> [i16; 4] { let n = q.iter().map(|x| x * x).sum::<f32>().sqrt().max(1e-9); let s = if q[3] < 0.0 { -1.0 } else { 1.0 }; q.map(|x| (x * s / n * 32767.0).round() as i16) }
fn long(q: [i16; 4]) -> [f32; 4] { q.map(|x| x as f32 / 32767.0) }
fn loin(a: &[i16; 4], b: &[i16; 4]) -> bool { let d = (0..4).map(|i| (a[i] as i32 - b[i] as i32).abs()).max().unwrap(); d > 12 && (0..4).map(|i| (a[i] as i32 + b[i] as i32).abs()).max().unwrap() > 12 }

// --- dire ------------------------------------------------------------------------------------------------------------------
struct Dite { c: Chose, q: [i16; 4], os: Vec<([f32; 3], [i16; 4])>, tour: u64 }
/// Ce qu'un visiteur sait déjà.
#[derive(Default)] pub struct Dites { l: HashMap<u16, Dite>, tour: u64 }
impl Dites {
    /// Vingt fois par seconde : ce qui a changé pour lui, ou rien. Ce qui est loin de `oeil` se dit moins souvent.
    pub fn ecrire(&mut self, t: f64, l: &[Chose], os: &[PoseOs], oeil: [f64; 3]) -> Option<Vec<u8>> {
        self.tour += 1; let mut b = vec![5u8]; b.extend(t.to_le_bytes()); b.extend([0; 2]); let mut n = 0u16; let mm = |a: &[f32; 3], b: &[f32; 3], x: f32| (0..3).any(|i| (a[i] - b[i]).abs() > x);
        for c in l.iter().take(CHOSES) {
            let d2: f64 = (0..3).map(|i| (c.p[i] as f64 - oeil[i]).powi(2)).sum(); let tous = if d2 < 1600.0 { 1 } else if d2 < 14_400.0 { 2 } else { 4 }; let q = court(c.q); let mes = os.get(c.os.0 as usize..(c.os.0 + c.os.1.min(OS as u32)) as usize).unwrap_or(&[]);
            let avant = self.l.get(&c.id).filter(|a| a.c.f == c.f); if avant.is_some() && (self.tour + c.id as u64) % tous != 0 && c.drapeaux & SAUTE == 0 { continue; }
            let (mut tournes, mut places) = (vec![], vec![]); for (i, o) in mes.iter().enumerate() { let k = court(o.q); let a = avant.and_then(|a| a.os.get(i)); if a.is_none_or(|a| loin(&a.1, &k)) { tournes.push((i as u8, k)); } if a.is_none_or(|a| mm(&a.0, &o.p, 5e-4)) { places.push((i as u8, o.p)); } }
            let mut k = c.drapeaux & (SOLIDE | SAUTE); if avant.map_or(c.e != [1.0; 3], |a| mm(&a.c.e, &c.e, 1e-3)) { k |= ECHELLE; } if c.drapeaux & SOLIDE != 0 { if avant.is_none_or(|a| a.c.drapeaux & SOLIDE == 0 || mm(&a.c.bas, &c.bas, 0.01) || mm(&a.c.haut, &c.haut, 0.01)) { k |= BOITE; } if avant.map_or(c.v != [0.0; 3], |a| mm(&a.c.v, &c.v, 0.02)) { k |= VITESSE; } } if !tournes.is_empty() || !places.is_empty() { k |= OSSEUX; }
            if let Some(a) = avant { if k & !SOLIDE == 0 && (a.c.drapeaux ^ c.drapeaux) & SOLIDE == 0 && !mm(&a.c.p, &c.p, 1e-3) && !loin(&a.q, &q) { continue; } if self.tour - a.tour > tous { k |= REPART; } }
            b.extend(c.id.to_le_bytes()); b.extend(c.f.to_le_bytes()); b.push(k); for x in c.p { b.extend(x.to_le_bytes()); } for x in q { b.extend(x.to_le_bytes()); } if k & ECHELLE != 0 { for x in c.e { b.extend(x.to_le_bytes()); } } if k & BOITE != 0 { for x in c.bas.iter().chain(&c.haut) { b.extend(x.to_le_bytes()); } } if k & VITESSE != 0 { for x in c.v { b.extend(x.to_le_bytes()); } }
            if k & OSSEUX != 0 { b.push(tournes.len() as u8); for (i, k) in &tournes { b.push(*i); for x in k { b.extend(x.to_le_bytes()); } } b.push(places.len() as u8); for (i, p) in &places { b.push(*i); for x in p { b.extend(x.to_le_bytes()); } } }
            // ce qu'il sait est ce qu'on lui a dit, pas ce qui est : de petits écarts ne s'additionnent pas
            let mut o = self.l.remove(&c.id).filter(|a| a.c.f == c.f).map(|a| a.os).unwrap_or_default(); o.resize(mes.len(), ([0.0; 3], [0; 4])); for (i, k) in tournes { o[i as usize].1 = k; } for (i, p) in places { o[i as usize].0 = p; } self.l.insert(c.id, Dite { c: *c, q, os: o, tour: self.tour }); n += 1;
        }
        b[9..11].copy_from_slice(&n.to_le_bytes()); let ici: std::collections::HashSet<u16> = l.iter().take(CHOSES).map(|c| c.id).collect(); let partis: Vec<u16> = self.l.keys().filter(|i| !ici.contains(i)).copied().collect(); if n == 0 && partis.is_empty() { return None; }
        b.extend((partis.len() as u16).to_le_bytes()); for i in partis { self.l.remove(&i); b.extend(i.to_le_bytes()); } Some(b)
    }
}

// --- recevoir ----------------------------------------------------------------------------------------------------------------
#[derive(Clone)] struct Vue { h: f64, k: u8, p: [f32; 3], q: [f32; 4], e: [f32; 3], os: Vec<PoseOs> }
struct Etre { f: u16, l: VecDeque<Vue>, n: u32, fin: f64, solide: bool, bas: [f32; 3], haut: [f32; 3], v: [f32; 3], ecart: [f64; 3] }
impl Etre { /// Là où elle sera à l'heure `t`, si elle continue.
    fn a(&self, t: f64) -> [f64; 3] { let d = self.l.back().unwrap(); let k = (t - d.h).clamp(0.0, 0.3); std::array::from_fn(|i| d.p[i] as f64 + self.v[i] as f64 * k) } }
#[derive(Default)] pub struct Choses { l: HashMap<u16, Etre>, pub recus: usize, pub octets: usize }
pub type R<T> = Result<T, String>;
struct Lu<'a>(&'a [u8]);
impl Lu<'_> { fn n<const N: usize>(&mut self) -> R<[u8; N]> { if self.0.len() < N { return Err("message".into()); } let (a, b) = self.0.split_at(N); self.0 = b; Ok(a.try_into().unwrap()) } fn u8(&mut self) -> R<u8> { Ok(self.n::<1>()?[0]) } fn u16(&mut self) -> R<u16> { Ok(u16::from_le_bytes(self.n()?)) }
    fn f<const N: usize>(&mut self, max: f32) -> R<[f32; N]> { let mut r = [0.0; N]; for x in &mut r { *x = f32::from_le_bytes(self.n()?); if !x.is_finite() || x.abs() > max { return Err("nombre".into()); } } Ok(r) } fn q(&mut self) -> R<[f32; 4]> { let mut r = [0i16; 4]; for x in &mut r { *x = i16::from_le_bytes(self.n()?); } let r = long(r); let n = r.iter().map(|x| x * x).sum::<f32>().sqrt(); Ok(if n < 0.1 { [0.0, 0.0, 0.0, 1.0] } else { r.map(|x| x / n) }) } }
fn meler(a: [f32; 4], b: [f32; 4], k: f32) -> [f32; 4] { let s = if (0..4).map(|i| a[i] * b[i]).sum::<f32>() < 0.0 { -1.0 } else { 1.0 }; std::array::from_fn(|i| a[i] + (b[i] * s - a[i]) * k) }
fn entre(a: [f32; 3], b: [f32; 3], k: f32) -> [f32; 3] { std::array::from_fn(|i| a[i] + (b[i] - a[i]) * k) }
impl Choses {
    pub fn vider(&mut self) { self.l.clear(); } pub fn combien(&self) -> usize { self.l.len() }
    /// `b` : après le 5. `formes` : combien de choses la scène connaît. `t` : l'heure où l'on dessine ce qui est solide.
    pub fn lire(&mut self, b: &[u8], formes: usize, t: f64) -> R<()> { let r = self.lu(b, formes, t); if r.is_err() { self.l.retain(|_, e| !e.l.is_empty()); } r }
    fn lu(&mut self, b: &[u8], formes: usize, t: f64) -> R<()> {
        self.recus += 1; self.octets += b.len() + 1; let mut l = Lu(b); let h = f64::from_le_bytes(l.n()?); if !h.is_finite() { return Err("heure".into()); }
        for _ in 0..l.u16()? {
            let (id, f, k) = (l.u16()?, l.u16()?, l.u8()?); let (p, q) = (l.f::<3>(1e5)?, l.q()?); if f as usize >= formes || self.l.len() >= CHOSES && !self.l.contains_key(&id) { return Err("chose".into()); } if self.l.get(&id).is_none_or(|e| e.f != f || e.fin < 1e17) { self.l.insert(id, Etre { f, l: VecDeque::new(), n: 0, fin: 1e18, solide: false, bas: [0.0; 3], haut: [0.0; 3], v: [0.0; 3], ecart: [0.0; 3] }); } let e = self.l.get_mut(&id).unwrap(); let avant = (e.solide && !e.l.is_empty()).then(|| e.a(t));
            let mut v = e.l.back().cloned().unwrap_or(Vue { h, k: 0, p, q, e: [1.0; 3], os: vec![] }); v.h = h; v.k = k; v.p = p; v.q = q; e.solide = k & SOLIDE != 0; if k & ECHELLE != 0 { v.e = l.f::<3>(1e4)?; } if k & BOITE != 0 { e.bas = l.f::<3>(1e4)?; e.haut = l.f::<3>(1e4)?; } if k & VITESSE != 0 { e.v = l.f::<3>(200.0)?; }
            if k & OSSEUX != 0 { let vide = PoseOs { p: [0.0; 3], q: [0.0, 0.0, 0.0, 1.0] }; for _ in 0..l.u8()? { let i = l.u8()? as usize; if i >= OS { return Err("os".into()); } let q = l.q()?; if v.os.len() <= i { v.os.resize(i + 1, vide); } v.os[i].q = q; } for _ in 0..l.u8()? { let i = l.u8()? as usize; if i >= OS { return Err("os".into()); } let p = l.f::<3>(1e4)?; if v.os.len() <= i { v.os.resize(i + 1, vide); } v.os[i].p = p; } }
            if e.l.len() == 8 { e.l.pop_front(); } e.l.push_back(v); e.n += 1; if let Some(x) = avant { let y = e.a(t); let d: [f64; 3] = std::array::from_fn(|i| x[i] - y[i] + e.ecart[i]); e.ecart = if k & SAUTE != 0 || d.iter().any(|x| x.abs() > 2.0) { [0.0; 3] } else { d }; }
        }
        for _ in 0..l.u16()? { if let Some(e) = self.l.get_mut(&l.u16()?) { e.fin = h; } } Ok(())
    }
    /// À chaque image : les écarts se résorbent, ce qui est parti s'en va.
    pub fn tour(&mut self, t: f64, dt: f64) { let k = (-dt * 11.0).exp(); for e in self.l.values_mut() { for x in &mut e.ecart { *x *= k; } } self.l.retain(|_, e| e.fin > t - if e.solide { 0.0 } else { RETARD }); }
    /// Ce qui arrête ou porte un corps en `p`, à l'heure `t`.
    pub fn solides(&self, p: &[f64; 3], t: f64) -> Vec<Boite> { let mut l: Vec<_> = self.l.iter().filter(|(_, e)| e.solide && e.fin > 1e17).filter_map(|(i, e)| { let q = e.a(t); let (a, b): ([f64; 3], [f64; 3]) = (std::array::from_fn(|i| q[i] + e.bas[i] as f64), std::array::from_fn(|i| q[i] + e.haut[i] as f64)); (0..3).all(|i| a[i] - 4.0 < p[i] && b[i] + 4.0 > p[i]).then(|| (*i, Boite { a, b, h: crate::pas::MOBILE, dir: e.v.map(|x| x as f64) })) }).collect(); l.sort_by_key(|x| x.0); l.into_iter().map(|x| x.1).collect() }
    /// (forme, sa place, la place de chacun de ses os). `t` : l'heure de la scène ; `futur` : celle de nos pas.
    pub fn dessiner(&self, t: f64, futur: f64, mut f: impl FnMut(u16, M, &[PoseOs])) {
        let q = t - RETARD; let mut l: Vec<_> = self.l.iter().collect(); l.sort_by_key(|x| *x.0);
        for (_, e) in l { let i = e.l.iter().rposition(|x| x.h <= q); let (a, b) = match i { Some(i) => (&e.l[i], e.l.get(i + 1)), None => { let x = &e.l[0]; if x.h - q > 0.06 && e.n == 1 { continue; } (x, None) } };
            let k = b.map_or(0.0, |b| if b.k & SAUTE != 0 { 0.0 } else { let de = if b.k & REPART != 0 { a.h.max(b.h - 0.05) } else { a.h }; ((q - de) / (b.h - de).max(1e-6)).clamp(0.0, 1.0) }) as f32; let b = b.unwrap_or(a);
            let p = if e.solide { let x = e.a(futur); std::array::from_fn(|i| (x[i] + e.ecart[i]) as f32) } else { entre(a.p, b.p, k) }; let os: Vec<PoseOs> = a.os.iter().zip(b.os.iter()).map(|(a, b)| PoseOs { p: entre(a.p, b.p, k), q: meler(a.q, b.q, k) }).collect(); f(e.f, trs(p, meler(a.q, b.q, k), entre(a.e, b.e, k)), &os); }
    }
}
/// Les morceaux d'une forme dont on connaît la place de chaque os ; ceux dont on ne sait rien restent au repos.
pub fn poser(f: &Forme, l: &[PoseOs]) -> Vec<M> { let mut m: Vec<M> = Vec::with_capacity(f.os.len()); for (i, o) in f.os.iter().enumerate() { let k = l.get(i).map_or_else(|| trs(o.p, o.r, o.e), |x| trs(x.p, x.q, o.e)); m.push(if o.parent >= 0 { mul(&m[o.parent as usize], &k) } else { k }); } m.iter().zip(&f.os).map(|(m, o)| mul(m, &o.inverse)).collect() }

#[cfg(test)] mod essais { use super::*;
    fn chose(id: u16, x: f32) -> Chose { Chose { id, f: 0, drapeaux: 0, p: [x, 0.0, 0.0], q: [0.0, 0.0, 0.0, 1.0], e: [1.0; 3], v: [0.0; 3], bas: [0.0; 3], haut: [1.0; 3], os: (0, 2) } }
    /// Ce qui ne bouge pas ne coûte rien ; ce qui part disparaît ; ce qui bouge glisse.
    #[test] fn dire_et_recevoir() {
        let os = [PoseOs { p: [0.0, 1.0, 0.0], q: [0.0, 0.0, 0.0, 1.0] }, PoseOs { p: [0.0, 0.5, 0.0], q: [0.0, 0.7071, 0.0, 0.7071] }]; let (mut d, mut r) = (Dites::default(), Choses::default());
        let b = d.ecrire(1.0, &[chose(1, 0.0), chose(2, 9.0)], &os, [0.0; 3]).unwrap(); assert_eq!(b[0], 5); r.lire(&b[1..], 1, 1.0).unwrap(); assert_eq!(r.combien(), 2); assert!(d.ecrire(1.05, &[chose(1, 0.0), chose(2, 9.0)], &os, [0.0; 3]).is_none());
        for i in 1..5 { let b = d.ecrire(1.05 + i as f64 * 0.05, &[chose(1, i as f32)], &os, [0.0; 3]).unwrap(); assert!(b.len() < 60, "{}", b.len()); r.lire(&b[1..], 1, 1.0).unwrap(); }
        let mut vu = vec![]; r.dessiner(1.175 + RETARD, 1.3, |f, m, os| vu.push((f, m[3], os.len()))); assert_eq!(vu.len(), 2, "le deuxième est encore là, en retard"); assert!((vu[0].1 - 2.5).abs() < 0.01 && vu[0].2 == 2, "{vu:?}"); r.tour(2.0, 0.01); assert_eq!(r.combien(), 1);
    }
    /// N'importe quels octets : une erreur, jamais une panique.
    #[test] fn mechants() { let os = [PoseOs { p: [0.0; 3], q: [0.0, 0.0, 0.0, 1.0] }; 2]; let mut c = chose(1, 2.0); c.drapeaux = SOLIDE; c.v = [1.0, 0.0, 0.0]; c.e = [2.0; 3]; let bon = Dites::default().ecrire(1.0, &[c, chose(7, 3.0)], &os, [0.0; 3]).unwrap(); let mut x = 77u32; let mut h = move || { x ^= x << 13; x ^= x >> 17; x ^= x << 5; x as usize }; let mut r = Choses::default(); for i in 0..20_000 { let mut b = bon[1..].to_vec(); if i % 2 == 0 { b.truncate(h() % b.len()); } else { for _ in 0..1 + h() % 4 { let k = h() % b.len(); b[k] = h() as u8; } } let _ = r.lire(&b, 1, 1.0); r.dessiner(1.2, 1.3, |_, _, _| {}); r.solides(&[0.0; 3], 1.2); r.tour(1.2, 0.01); } }
    /** Le même trajet, avec les mêmes messages, en Java (outils/scene/banc.sh pas) : un ascenseur, une plateforme, un mur qui pousse, une chose qui a des os. NEUF=1 le réécrit. */
    #[test] fn trajet_commun() {
        use crate::pas::{pas_choses, Commande, Corps, Reglages, D}; use serde_json::json;
        let sol = [Boite { a: [-20.0, -1.0, -20.0], b: [20.0, 0.0, 20.0], h: 0, dir: [0.0; 3] }, Boite { a: [6.0, 0.0, -20.0], b: [7.0, 3.0, 20.0], h: 0, dir: [0.0; 3] }]; let r = Reglages::default(); let (mut d, mut re) = (Dites::default(), Choses::default()); let mut c = Corps { p: [0.0, 0.0, 0.0], sol: true, ..Default::default() };
        let mut x: u32 = 4321; let mut h = move || { x ^= x << 13; x ^= x >> 17; x ^= x << 5; x }; let (mut ms, mut ks, mut ps, mut vs) = (vec![], vec![], vec![], vec![]); let mut k = Commande::default(); let (mut haut, mut porte) = (0.0f64, 0);
        let s = |x: f32| crate::lecture::Sommet { p: [x, 0.0, x * x], n: [0.0, 1.0, 0.0], uv: [0.0; 2], c: [1.0; 4], cases: [0.0; 4] }; let un = crate::lecture::UN; let glb = crate::brut::Brut { sommets: vec![s(0.0), s(1.0), s(-1.0)], indices: vec![0, 1, 2], parts: vec![(0, 3, 0)], matieres: vec![Default::default()], os: vec![crate::brut::Os { parent: -1, p: [0.0, 1.0, 0.0], q: [0.0, 0.0, 0.0, 1.0], e: [1.0; 3], inverse: { let mut m = un; m[7] = -1.0; m } }, crate::brut::Os { parent: 0, p: [0.0, 0.5, 0.0], q: [0.0, 0.0, 0.0, 1.0], e: [1.0; 3], inverse: { let mut m = un; m[7] = -1.5; m } }], liens: vec![([0, 0, 0, 0], [1.0, 0.0, 0.0, 0.0]); 3] }.forme().unwrap().glb(0, true); let forme = Forme::lire(&glb).unwrap();
        for i in 0..3600u32 { let t = i as f64 * D; let w = t as f32;
            if i % 3 == 0 { let bloc = |id: u16, p: [f32; 3], v: [f32; 3], b: [f32; 3]| Chose { id, f: 0, drapeaux: SOLIDE, p, q: [0.0, 0.0, 0.0, 1.0], e: [1.0; 3], v, bas: b.map(|x| -x), haut: b, os: (0, 0) };
                let mut l = vec![bloc(1, [-3.0, 1.0 + (w * 0.8).sin(), 0.0], [0.0, 0.8 * (w * 0.8).cos(), 0.0], [1.5, 0.2, 1.5]), bloc(2, [3.0 * (w * 0.5).sin(), 0.1, 4.0], [1.5 * (w * 0.5).cos(), 0.0, 0.0], [2.0, 0.2, 1.5]), bloc(3, [3.0 + 2.0 * (w * 0.6).sin(), 1.5, -4.0], [1.2 * (w * 0.6).cos(), 0.0, 0.0], [0.5, 1.5, 3.0])];
                l.push(Chose { drapeaux: if i % 600 == 0 { SAUTE } else { 0 }, f: 1, id: 9, p: [w.sin() + (i / 600) as f32 * 3.0, 0.0, w.cos()], q: court([0.0, (w / 2.0).sin(), 0.0, (w / 2.0).cos()]).map(|x| x as f32), e: [1.0 + (i / 900) as f32; 3], os: (0, 2), ..bloc(0, [0.0; 3], [0.0; 3], [0.0; 3]) }); if (i / 300) % 2 == 0 { l.push(Chose { id: 10, drapeaux: 0, ..l[0] }); }
                let os = [PoseOs { p: [0.0, 1.0, 0.0], q: [(w * 2.0).sin(), 0.0, 0.0, (w * 2.0).cos()] }, PoseOs { p: [0.0, 0.5 + 0.1 * w.sin(), 0.0], q: [0.0, 0.0, w.sin(), w.cos()] }]; if let Some(b) = d.ecrire(t, &l, &os, c.p) { re.lire(&b[1..], 2, t).unwrap(); ms.push(json!([i, hex::encode(&b)])); } }
            if i % 50 == 0 { k = Commande { seq: i, avance: if i % 100 == 0 { 0 } else { (h() % 255) as i8 }, cote: if i % 100 == 0 { 0 } else { (h() % 255) as i8 }, boutons: (h() % 4) as u8, lacet: (h() % 6283) as f32 / 1000.0, ..Default::default() }; ks.push(json!([k.avance, k.cote, k.boutons, k.lacet])); }
            if i % 450 == 0 { c = Corps { p: [[-3.0, 2.5, 0.0], [0.0, 1.0, 4.0], [3.0, 0.0, -4.0]][(i / 450) as usize % 3], ..Default::default() }; }
            re.tour(t, D); let so = re.solides(&c.p, t); pas_choses(&mut c, &k, &r, &sol, &so, &|_| 0.0); haut = haut.max(c.p[1]); porte += (c.porte != [0.0; 3]) as u32; if i % 25 == 24 { ps.push(json!(c.p)); re.dessiner(t - 0.01, t, |f, m, os| vs.push(json!([f, m, if f == 1 { poser(&forme, os) } else { vec![] }]))); }
        }
        assert!(haut > 2.0 && porte > 200, "{haut} {porte}"); let f = concat!(env!("CARGO_MANIFEST_DIR"), "/essais/choses.json"); if std::env::var("NEUF").is_ok() { std::fs::write(f, json!({"boites": sol.iter().map(|b| json!([b.a, b.b])).collect::<Vec<_>>(), "messages": ms, "commandes": ks, "positions": ps, "vus": vs, "forme": hex::encode(&glb)}).to_string()).unwrap(); }
        let v: serde_json::Value = serde_json::from_str(&std::fs::read_to_string(f).unwrap()).unwrap(); for (a, b) in v["positions"].as_array().unwrap().iter().zip(&ps) { for i in 0..3 { assert!((a[i].as_f64().unwrap() - b[i].as_f64().unwrap()).abs() < 1e-4); } }
    }
}
