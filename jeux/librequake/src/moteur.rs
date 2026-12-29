//! Le moteur du jeu, dans son propre programme (moteur/pont.c, GPL) : on lui dit ce que font les joueurs, il rend tout l'état. Rien de son code n'est ici.
use std::{io::{Read, Write}, process::{Child, ChildStdin, Command, Stdio}, sync::mpsc::{channel, Receiver}, time::Duration};

type P = [f32; 3];
#[derive(Clone, Copy, Default, Debug)] pub struct Ordre { pub la: bool, pub tire: bool, pub saute: bool, pub choix: u8, pub recul: u8, pub sol: bool, pub vise: [f32; 2], pub p: P, pub v: P, pub bute: P }
#[derive(Clone, Default, Debug)] pub struct Joueur { pub la: bool, pub p: P, pub coup: P, pub v: P, pub remis: bool, pub oeil: f32, pub mort: u8, pub marche: bool, pub vie: i16, pub armure: i16, pub objets: u32, pub arme: u32, pub main: u16, pub image: u8, pub munition: u16, pub munitions: [u16; 4], pub recul: f32, pub mal: u8, pub sauve: u8, pub eau: u8, pub liquide: u8, pub tourne: bool, pub angles: P, pub points: i16, pub entracte: bool, pub ailleurs: f32 }
/// `quoi` : 1 un corps, 2 un bout de niveau, 4 un monstre, 8 qui file, 16 qui vit.
#[derive(Clone, Copy, Default, Debug)] pub struct Chose { pub id: u16, pub modele: u16, pub image: u8, pub peau: u8, pub effets: u8, pub quoi: u8, pub p: P, pub angles: P, pub a: P, pub b: P }
#[derive(Clone, Debug)] pub enum Fait { Bruit { qui: u16, canal: u8, son: u16, force: u8, att: f32, p: P }, Grains { p: P, v: P, couleur: u8, n: u8 }, Effet { genre: u8, qui: u16, a: P, b: P }, Dit { qui: u8, genre: u8, mot: String }, Lampe { k: u8, motif: String } }
#[derive(Clone, Default, Debug)] pub struct Etat { pub ok: bool, pub niveau: u16, pub carte: String, pub suite: String, pub temps: f32, pub difficulte: u8, /** secrets, monstres, trouvés, tués */ pub totaux: [u16; 4], pub joueurs: [Joueur; 4], pub choses: Vec<Chose>, pub faits: Vec<Fait>, pub noms: Option<Noms> }
#[derive(Clone, Debug)] pub struct Fixe { pub modele: String, pub image: u8, pub peau: u8, pub p: P, pub angles: P }
#[derive(Clone, Default, Debug)] pub struct Noms { pub modeles: Vec<String>, pub sons: Vec<String>, pub fixes: Vec<Fixe>, pub ambiances: Vec<(String, P, f32, f32)>, pub styles: Vec<String> }
pub struct Moteur { enfant: Child, entree: ChildStdin, sortie: Receiver<Vec<u8>> }

struct L<'a>(&'a [u8]);
impl L<'_> {
    fn n<const N: usize>(&mut self) -> [u8; N] { if self.0.len() < N { self.0 = &[]; return [0; N]; } let (a, b) = self.0.split_at(N); self.0 = b; a.try_into().unwrap() }
    fn u8(&mut self) -> u8 { self.n::<1>()[0] } fn u16(&mut self) -> u16 { u16::from_le_bytes(self.n()) } fn u32(&mut self) -> u32 { u32::from_le_bytes(self.n()) } fn f(&mut self) -> f32 { let x = f32::from_le_bytes(self.n()); if x.is_finite() { x } else { 0.0 } } fn p(&mut self) -> P { [self.f(), self.f(), self.f()] }
    fn s(&mut self) -> String { let n = (self.u16() as usize).min(self.0.len()); let (a, b) = self.0.split_at(n); self.0 = b; a.iter().map(|c| *c as char).collect() }
}
impl Drop for Moteur { fn drop(&mut self) { let _ = self.enfant.kill(); let _ = self.enfant.wait(); } }
impl Moteur {
    pub fn lancer(prets: &str, dossier: &str, joueurs: usize) -> Result<Self, String> {
        std::fs::create_dir_all(dossier).map_err(|e| e.to_string())?; let pont = format!("{prets}/pont{}", std::env::consts::EXE_SUFFIX);
        let mut c = Command::new(&pont).args([prets, dossier, &joueurs.to_string()]).stdin(Stdio::piped()).stdout(Stdio::piped()).stderr(Stdio::null()).spawn().map_err(|e| format!("{pont} : {e}"))?;
        let entree = c.stdin.take().unwrap(); let mut s = std::io::BufReader::new(c.stdout.take().unwrap()); let (tx, sortie) = channel();
        std::thread::spawn(move || loop { let mut l = [0; 4]; if s.read_exact(&mut l).is_err() { break; } let l = u32::from_le_bytes(l) as usize; if l > 4 << 20 { break; } let mut b = vec![0; l]; if s.read_exact(&mut b).is_err() || tx.send(b).is_err() { break; } });
        let m = Moteur { enfant: c, entree, sortie }; m.attendre(5000)?; Ok(m)
    }
    /// Un moteur qui se tait est un moteur perdu : sa partie reprendra de la dernière sauvegarde.
    fn attendre(&self, ms: u64) -> Result<Vec<u8>, String> { self.sortie.recv_timeout(Duration::from_millis(ms)).map_err(|_| "le moteur s'est arrêté".into()) }
    fn dire(&mut self, b: &[u8]) -> Result<Etat, String> { self.entree.write_all(b).and_then(|_| self.entree.flush()).map_err(|e| e.to_string())?; let r = self.attendre(4000)?; Ok(etat(&r)) }
    pub fn avancer(&mut self, dt: f32, o: &[Ordre; 4]) -> Result<Etat, String> { let mut b = vec![1u8]; b.extend(dt.to_le_bytes()); for x in o { b.extend([x.la as u8, x.tire as u8 | (x.saute as u8) << 1, x.choix, x.recul, x.sol as u8]); for v in x.vise.iter().chain(&x.p).chain(&x.v).chain(&x.bute) { b.extend(v.to_le_bytes()); } } self.dire(&b) }
    /// `mode` : 0 seul, 1 ensemble, 2 les uns contre les autres.
    pub fn commencer(&mut self, difficulte: u8, mode: u8, carte: &str) -> Result<Etat, String> { let mut b = vec![2, difficulte, mode, carte.len() as u8]; b.extend(carte.bytes()); self.dire(&b) }
    pub fn garder(&mut self) -> Result<Etat, String> { self.dire(&[3]) }
    pub fn reprendre(&mut self) -> Result<Etat, String> { self.dire(&[4]) }
    pub fn joindre(&mut self, i: usize) -> Result<Etat, String> { self.dire(&[5, i as u8]) }
    pub fn quitter(&mut self, i: usize) -> Result<Etat, String> { self.dire(&[6, i as u8]) }
    pub fn suivant(&mut self, carte: &str) -> Result<Etat, String> { let mut b = vec![7, carte.len() as u8]; b.extend(carte.bytes()); self.dire(&b) }
    pub fn poser(&mut self, i: usize, p: P, vise: [f32; 2]) -> Result<Etat, String> { let mut b = vec![8, i as u8]; for v in p.iter().chain(&vise) { b.extend(v.to_le_bytes()); } self.dire(&b) }
    /// Pour les essais : 1 tout avoir, 2 ne rien craindre.
    pub fn tricher(&mut self, i: usize, quoi: u8) -> Result<Etat, String> { self.dire(&[9, i as u8, quoi]) }
}
fn etat(b: &[u8]) -> Etat {
    let l = &mut L(b); let mut e = Etat { ok: l.u8() != 0, niveau: l.u16(), carte: l.s(), suite: l.s(), temps: l.f(), difficulte: l.u8(), ..Default::default() }; if e.carte.is_empty() { return e; } e.totaux = [l.u16(), l.u16(), l.u16(), l.u16()];
    for j in e.joueurs.iter_mut() { if l.u8() == 0 { continue; } *j = Joueur { la: true, p: l.p(), coup: l.p(), v: l.p(), remis: l.u8() != 0, oeil: l.f(), mort: l.u8(), marche: l.u8() == 3, vie: l.u16() as i16, armure: l.u16() as i16, objets: l.u32(), arme: l.u32(), main: l.u16(), image: l.u8(), munition: l.u16(), munitions: [l.u16(), l.u16(), l.u16(), l.u16()], recul: l.f(), mal: l.u8(), sauve: l.u8(), eau: l.u8(), liquide: l.u8(), tourne: l.u8() != 0, angles: l.p(), points: l.u16() as i16, entracte: l.u8() != 0, ailleurs: l.f() }; }
    for _ in 0..l.u16() { let mut c = Chose { id: l.u16(), modele: l.u16(), image: l.u8(), peau: l.u8(), effets: l.u8(), quoi: l.u8(), p: l.p(), angles: l.p(), ..Default::default() }; match c.quoi & 3 { 1 => { c.a = l.p(); c.b = l.p(); } 2 => c.a = l.p(), _ => {} } e.choses.push(c); }
    for _ in 0..l.u16() { e.faits.push(match l.u8() { 1 => Fait::Bruit { qui: l.u16(), canal: l.u8(), son: l.u16(), force: l.u8(), att: l.f(), p: l.p() }, 2 => Fait::Grains { p: l.p(), v: l.p(), couleur: l.u8(), n: l.u8() }, 3 => Fait::Effet { genre: l.u8(), qui: l.u16(), a: l.p(), b: l.p() }, 4 => Fait::Dit { qui: l.u8(), genre: l.u8(), mot: l.s() }, 5 => Fait::Lampe { k: l.u8(), motif: l.s() }, _ => break }); }
    if l.u8() != 0 { let mut n = Noms::default(); for _ in 0..l.u16() { n.modeles.push(l.s().to_lowercase()); } for _ in 0..l.u16() { n.sons.push(l.s().to_lowercase()); } for _ in 0..l.u16() { n.fixes.push(Fixe { modele: l.s().to_lowercase(), image: l.u8(), peau: l.u8(), p: l.p(), angles: l.p() }); } for _ in 0..l.u16() { n.ambiances.push((l.s().to_lowercase(), l.p(), l.f(), l.f())); } for _ in 0..64 { n.styles.push(l.s()); } e.noms = Some(n); } e
}
