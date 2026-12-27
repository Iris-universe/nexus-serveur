//! Le moteur du jeu, dans son propre programme (moteur/pont.c, GPL) : on lui dit ce que font les joueurs, il rend tout l'état. Rien de son code n'est ici.
use std::{io::{Read, Write}, process::{Child, ChildStdin, Command, Stdio}, sync::mpsc::{channel, Receiver}, time::Duration};

pub const F: f64 = 65536.0;
#[derive(Clone, Copy, Default, Debug)] pub struct Ordre { pub la: bool, pub tire: bool, pub sert: bool, pub arme: u8, pub avance: i8, pub cote: i8, pub recul: u8, pub angle: u32, pub p: [i32; 3] }
#[derive(Clone, Default, Debug)] pub struct Joueur { pub la: bool, pub id: u16, pub p: [i32; 3], pub angle: u32, pub elan: [i32; 2], pub coup: [i32; 2], pub oeil: i32, pub saute: bool, pub mort: bool, pub vie: i16, pub armure: i16, pub arme: u8, pub munition: u8, pub armes: u16, pub cles: u8, pub munitions: [[u16; 2]; 4], pub bilan: [u16; 3], pub mal: u8, pub bien: u8, pub eclair: u8, pub palette: u8, pub pouvoirs: u8, pub rage: u16, pub visage: u8, pub main: [Option<(u16, u16, i32, i32)>; 2], pub mot: String }
#[derive(Clone, Copy, Default, Debug)] pub struct Chose { pub id: u16, pub image: u16, pub vue: u8, pub drapeaux: u8, pub p: [i32; 3], pub angle: u32, pub secteur: u16, pub rayon: u16, pub hauteur: u16 }
#[derive(Clone, Copy, Debug)] pub struct Bruit { pub son: u8, pub ou: bool, pub qui: u16, pub p: [i32; 3] }
#[derive(Clone, Default, Debug)] pub struct Etat { pub ok: bool, pub mode: u8, pub episode: u8, pub carte: u8, pub difficulte: u8, pub niveau: u16, pub temps: i32, pub totaux: [u16; 3], pub joueurs: [Joueur; 4], pub secteurs: Vec<(i32, i32, i16, u16)>, pub cotes: Vec<(u16, u8, String)>, pub choses: Vec<Chose>, pub bruits: Vec<Bruit> }
#[derive(Clone, Default)] pub struct Noms { pub sprites: Vec<String>, pub sons: Vec<String>, pub sols: Vec<String> }
pub struct Moteur { enfant: Child, entree: ChildStdin, sortie: Receiver<Vec<u8>>, pub noms: Noms }

struct L<'a>(&'a [u8]);
impl L<'_> {
    fn n<const N: usize>(&mut self) -> [u8; N] { let (a, b) = self.0.split_at(N); self.0 = b; a.try_into().unwrap() }
    fn u8(&mut self) -> u8 { self.n::<1>()[0] } fn u16(&mut self) -> u16 { u16::from_le_bytes(self.n()) } fn i32(&mut self) -> i32 { i32::from_le_bytes(self.n()) } fn u32(&mut self) -> u32 { u32::from_le_bytes(self.n()) }
    fn nom<const N: usize>(&mut self) -> String { self.n::<N>().iter().take_while(|c| **c != 0).map(|c| c.to_ascii_uppercase() as char).collect() }
    fn p(&mut self) -> [i32; 3] { [self.i32(), self.i32(), self.i32()] }
}
impl Drop for Moteur { fn drop(&mut self) { let _ = self.enfant.kill(); let _ = self.enfant.wait(); } }
impl Moteur {
    pub fn lancer(pont: &str, wad: &str, dossier: &str) -> Result<Self, String> {
        std::fs::create_dir_all(dossier).map_err(|e| e.to_string())?;
        let mut c = Command::new(pont).args([wad, dossier]).stdin(Stdio::piped()).stdout(Stdio::piped()).stderr(Stdio::null()).spawn().map_err(|e| format!("{pont} : {e}"))?;
        let entree = c.stdin.take().unwrap(); let mut s = std::io::BufReader::new(c.stdout.take().unwrap()); let (tx, sortie) = channel();
        std::thread::spawn(move || loop { let mut l = [0; 4]; if s.read_exact(&mut l).is_err() { break; } let l = u32::from_le_bytes(l) as usize; if l > 4 << 20 { break; } let mut b = vec![0; l]; if s.read_exact(&mut b).is_err() || tx.send(b).is_err() { break; } });
        let mut m = Moteur { enfant: c, entree, sortie, noms: Noms::default() }; let b = m.attendre(5000)?; let mut l = L(&b);
        for _ in 0..l.u16() { m.noms.sprites.push(l.nom::<4>()); } for _ in 0..l.u16() { m.noms.sons.push(l.nom::<8>()); } for _ in 0..l.u16() { m.noms.sols.push(l.nom::<8>()); } Ok(m)
    }
    /// Un moteur qui se tait est un moteur perdu : sa partie reprendra de la dernière sauvegarde.
    fn attendre(&self, ms: u64) -> Result<Vec<u8>, String> { self.sortie.recv_timeout(Duration::from_millis(ms)).map_err(|_| "le moteur s'est arrêté".into()) }
    fn dire(&mut self, b: &[u8]) -> Result<Etat, String> { self.entree.write_all(b).and_then(|_| self.entree.flush()).map_err(|e| e.to_string())?; let r = self.attendre(3000)?; Ok(etat(&r)) }
    pub fn avancer(&mut self, o: &[Ordre; 4]) -> Result<Etat, String> { let mut b = vec![1u8]; for x in o { b.extend([x.la as u8, x.tire as u8 | (x.sert as u8) << 1, x.arme, x.avance as u8, x.cote as u8, x.recul]); b.extend(x.angle.to_le_bytes()); for p in x.p { b.extend(p.to_le_bytes()); } } self.dire(&b) }
    pub fn commencer(&mut self, difficulte: u8, episode: u8, carte: u8, ensemble: bool) -> Result<Etat, String> { self.dire(&[2, difficulte, episode, carte, ensemble as u8]) }
    pub fn garder(&mut self) -> Result<Etat, String> { self.dire(&[3]) }
    pub fn reprendre(&mut self) -> Result<Etat, String> { self.dire(&[4]) }
    pub fn joindre(&mut self, i: usize) -> Result<Etat, String> { self.dire(&[5, i as u8]) }
    pub fn quitter(&mut self, i: usize) -> Result<Etat, String> { self.dire(&[6, i as u8]) }
    pub fn suite(&mut self) -> Result<Etat, String> { self.dire(&[7]) }
    /// base : une place sûre (la porte) d'où l'on doit pouvoir venir sans traverser de mur.
    pub fn poser(&mut self, i: usize, x: i32, y: i32, a: u32, base: [i32; 2]) -> Result<Etat, String> { let mut b = vec![8, i as u8]; b.extend(x.to_le_bytes()); b.extend(y.to_le_bytes()); b.extend(a.to_le_bytes()); for k in base { b.extend(k.to_le_bytes()); } self.dire(&b) }
    /// Pour les essais : 1 tout avoir, 2 ne rien craindre, 4 finir le niveau.
    pub fn tricher(&mut self, i: usize, quoi: u8) -> Result<Etat, String> { self.dire(&[9, i as u8, quoi]) }
}
fn etat(b: &[u8]) -> Etat {
    let l = &mut L(b); let mut e = Etat { ok: l.u8() != 0, mode: l.u8(), episode: l.u8(), carte: l.u8(), difficulte: l.u8(), niveau: l.u16(), temps: l.i32(), totaux: [l.u16(), l.u16(), l.u16()], ..Default::default() }; l.u8();
    for j in e.joueurs.iter_mut() {
        j.la = l.u8() != 0; if !j.la { continue; } j.id = l.u16(); j.p = l.p(); j.angle = l.u32(); j.elan = [l.i32(), l.i32()]; j.coup = [l.i32(), l.i32()]; j.oeil = l.i32(); j.saute = l.u8() != 0; j.mort = l.u8() == 1; j.vie = l.u16() as i16; j.armure = l.u16() as i16; j.arme = l.u8(); j.munition = l.u8(); j.armes = l.u16(); j.cles = l.u8();
        for m in j.munitions.iter_mut() { *m = [l.u16(), l.u16()]; } j.bilan = [l.u16(), l.u16(), l.u16()]; j.mal = l.u8(); j.bien = l.u8(); j.eclair = l.u8(); j.palette = l.u8(); j.pouvoirs = l.u8(); j.rage = l.u16(); j.visage = l.u8(); for m in j.main.iter_mut() { let i = l.u16(); if i != 0xFFFF { *m = Some((i, l.u16(), l.i32(), l.i32())); } } let n = l.u8() as usize; let (a, r) = l.0.split_at(n); l.0 = r; j.mot = String::from_utf8_lossy(a).into();
    }
    for _ in 0..l.u16() { e.secteurs.push((l.i32(), l.i32(), l.u16() as i16, l.u16())); } for _ in 0..l.u16() { e.cotes.push((l.u16(), l.u8(), l.nom::<8>())); }
    for _ in 0..l.u16() { e.choses.push(Chose { id: l.u16(), image: l.u16(), vue: l.u8(), drapeaux: l.u8(), p: l.p(), angle: l.u32(), secteur: l.u16(), rayon: l.u16(), hauteur: l.u16() }); } for _ in 0..l.u8() { e.bruits.push(Bruit { son: l.u8(), ou: l.u8() != 0, qui: l.u16(), p: l.p() }); } e
}
