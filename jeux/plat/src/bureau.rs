//! L'écran virtuel d'une application (Xvfb) : lire ses points là où il les garde, ne retenir que ce qui a changé, lui donner souris et clavier.
use nexus_scene::serveur::Entree;
use std::{collections::HashMap, io::Write, os::unix::net::UnixStream, path::Path};
use x11rb::{connection::Connection, protocol::{xproto::ConnectionExt as _, xtest::ConnectionExt as _}, rust_connection::{DefaultStream, RustConnection}};

type R<T> = Result<T, Box<dyn std::error::Error + Send + Sync>>;
const T: usize = 64;
/// Un grand changement part en plusieurs fois : tant de morceaux par numéro.
const BANDE: usize = 64;
pub struct Bureau { pub l: usize, pub h: usize, /** Lire l'écran, en ms. */ pub ms: f64, carte: memmap2::Mmap, debut: usize, ligne: usize, garde: Vec<u8>, tuiles: Vec<u64>, neufs: Vec<usize>, version: u64, x: RustConnection, racine: u32, touches: HashMap<u32, u8>, libres: Vec<u8>, tour: usize, par: u8 }
impl Bureau {
    pub fn ouvrir(d: &Path) -> R<Self> {
        let f = std::fs::File::open(d.join("Xvfb_screen0"))?; let carte = unsafe { memmap2::Mmap::map(&f)? }; if carte.len() < 100 { return Err("image vide".into()); } let n = |i: usize| u32::from_be_bytes(carte[i * 4..i * 4 + 4].try_into().unwrap()) as usize;
        let (l, h, ligne, debut) = (n(4), n(5), n(12), n(0) + n(19) * 12); if n(1) != 7 || n(11) != 32 || n(7) != 0 || !(64..=4096).contains(&l) || !(64..=4096).contains(&h) || ligne < l * 4 || carte.len() < debut + ligne * h { return Err("image d'écran inattendue (il faut 32 bits par point)".into()); }
        let (s, _) = DefaultStream::from_unix_stream(UnixStream::connect(d.join("x/X7"))?)?; let x = RustConnection::connect_to_stream(s, 0)?; let racine = x.setup().roots[0].root; x.xtest_get_version(2, 2)?.reply()?;
        let mut b = Self { l, h, ms: 0.0, carte, debut, ligne, garde: vec![0; l * h * 4], tuiles: vec![0; l.div_ceil(T) * h.div_ceil(T)], neufs: vec![], version: 0, x, racine, touches: HashMap::new(), libres: vec![], tour: 0, par: 1 }; b.clavier()?; for (i, v) in b.tuiles.iter_mut().enumerate() { *v = 1 + (i / BANDE) as u64; } b.version = 1 + (b.tuiles.len() / BANDE) as u64; let (d, n) = (b.debut, b.ligne); for y in 0..h { b.garde[y * l * 4..(y + 1) * l * 4].copy_from_slice(&b.carte[d + y * n..d + y * n + l * 4]); } Ok(b)
    }
    /// Quelles touches écrivent quoi. Celles qui n'écrivent rien serviront aux signes qui manquent : « é », « @ », les majuscules.
    fn clavier(&mut self) -> R<()> {
        let s = self.x.setup(); let (a, z) = (s.min_keycode, s.max_keycode); let r = self.x.get_keyboard_mapping(a, z - a + 1)?.reply()?; let p = r.keysyms_per_keycode as usize; self.par = r.keysyms_per_keycode;
        for (i, k) in r.keysyms.chunks(p).enumerate() { let c = a + i as u8; if k.iter().all(|x| *x == 0) { self.libres.push(c); } else { self.touches.entry(k[0]).or_insert(c); } }
        // d'avance : changer le clavier au moment où l'on tape se voit parfois
        for c in "ÉÈÀÇéèêëàâçôùûî".chars().chain('A'..='Z').chain("1234567890!\"#$%&'()*+,-./:;<=>?@[\\]^_`{|}~éèêëàâäçôöûüùîïÉÈÀÇ°§£«»".chars()).chain("€œ’…–".chars()) { let s = c as u32; if self.tour < self.libres.len() { self.touche(if s < 256 { s } else { 0x1000000 | s }); } } self.x.flush()?; Ok(())
    }
    fn touche(&mut self, s: u32) -> Option<u8> {
        if let Some(c) = self.touches.get(&s) { return Some(*c); } if self.libres.is_empty() { return None; } let c = self.libres[self.tour % self.libres.len()]; self.tour += 1; self.touches.retain(|_, v| *v != c); self.touches.insert(s, c); let l = vec![s; self.par as usize]; self.x.change_keyboard_mapping(1, c, self.par, &l).ok()?; Some(c)
    }
    pub fn jouer(&mut self, e: &Entree) {
        let f = |genre: u8, detail: u8, x: i16, y: i16| { let _ = self.x.xtest_fake_input(genre, detail, 0, self.racine, x, y, 0); };
        match *e { Entree::Souris(x, y) => f(6, 0, x.clamp(0, self.l as i16 - 1), y.clamp(0, self.h as i16 - 1)), Entree::Bouton(b, oui) if (1..=3).contains(&b) => f(if oui { 4 } else { 5 }, b, 0, 0), Entree::Molette(n) => for _ in 0..n.unsigned_abs().min(10) { let b = if n > 0 { 4 } else { 5 }; f(4, b, 0, 0); f(5, b, 0, 0); },
            Entree::Touche(s, oui) => { let neuf = !self.touches.contains_key(&s); if let Some(c) = self.touche(s) { let _ = self.x.xtest_fake_input(if oui { 2 } else { 3 }, c, if oui && neuf { 30 } else { 0 }, self.racine, 0, 0, 0); } } _ => {} }
    }
    pub fn envoyer(&mut self) { let _ = self.x.flush(); while let Ok(Some(_)) = self.x.poll_for_event() {} }
    /// Ce qui a changé depuis la dernière fois.
    pub fn regarder(&mut self) {
        let t = std::time::Instant::now(); let (l, w) = (self.l, self.l.div_ceil(T)); self.neufs.clear();
        for y in 0..self.h { let o = self.debut + y * self.ligne; let (a, b) = (&self.carte[o..o + l * 4], &mut self.garde[y * l * 4..(y + 1) * l * 4]); if *a == *b { continue; } for i in 0..w { let (p, q) = (i * T * 4, ((i + 1) * T * 4).min(l * 4)); if a[p..q] != b[p..q] { b[p..q].copy_from_slice(&a[p..q]); let n = y / T * w + i; if self.neufs.last() != Some(&n) && !self.neufs.contains(&n) { self.neufs.push(n); } } } }
        if !self.neufs.is_empty() { self.neufs.sort_unstable(); for (i, n) in self.neufs.iter().enumerate() { self.tuiles[*n] = self.version + 1 + (i / BANDE) as u64; } self.version += 1 + ((self.neufs.len() - 1) / BANDE) as u64; } self.ms = self.ms * 0.95 + t.elapsed().as_secs_f64() * 50.0;
    }
    /// Les morceaux plus neufs que `depuis`, les plus anciens d'abord, et jusqu'où cela mène. Rien si rien n'a bougé.
    pub fn changes(&self, depuis: u64, max: usize) -> Option<(Vec<u8>, u64)> {
        let w = self.l.div_ceil(T); let mut l: Vec<(u64, usize)> = self.tuiles.iter().enumerate().filter(|(_, v)| **v > depuis).map(|(i, v)| (*v, i)).collect(); if l.is_empty() { return None; } l.sort();
        // un numéro part toujours entier
        let mut n = l.len().min(max / (T * T * 3)); while n < l.len() && n > 0 && l[n].0 == l[n - 1].0 { n += 1; } let l = &l[..n]; let mut o = vec![]; for x in [self.l, self.h, l.len()] { o.extend((x as u16).to_le_bytes()); } let mut p = Vec::with_capacity(l.len() * T * T * 3);
        for (_, i) in l { let (x, y) = (i % w * T, i / w * T); let (a, b) = (T.min(self.l - x), T.min(self.h - y)); for v in [x, y, a, b] { o.extend((v as u16).to_le_bytes()); } for j in y..y + b { let g = (j * self.l + x) * 4; for k in self.garde[g..g + a * 4].chunks(4) { p.extend([k[2], k[1], k[0]]); } } }
        let mut z = flate2::write::ZlibEncoder::new(o, flate2::Compression::fast()); z.write_all(&p).ok()?; Some((z.finish().ok()?, l.last()?.0))
    }
}
