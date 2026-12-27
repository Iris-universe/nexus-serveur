//! Le bagage (docs/BAGAGE.md) : ce que l'univers quitté dit d'un voyageur, signé, et ce qu'on lui rend à la sortie. Des données : chacun en fait ce qu'il veut.
//! On sait QUI le dit (sa clé), jamais si c'est vrai.
use base64::{engine::general_purpose::STANDARD as B64, Engine};
use ed25519_dalek::{Signature, Signer, SigningKey, Verifier, VerifyingKey};
use serde_json::{json, Map, Value};
use std::io::Read;

pub const MAX: usize = 24_000;
const ENTETE: &[u8] = b"nexus/bagage/1\n";

/// Un bagage valable. `voisin` : le nom sous lequel on connaît l'univers qui l'a signé.
#[derive(Clone, Debug)] pub struct Bagage { pub cle: String, pub nom: String, pub voisin: String, pub retour: String, pub sujets: Map<String, Value> }
/// Une chose, dite sans rien supposer du jeu d'où elle vient.
#[derive(Clone, Debug, PartialEq)] pub struct Objet { pub id: String, pub nom: String, pub nombre: u32, pub mots: Vec<String>, pub couleur: Option<u32> }
impl Bagage {
    /// Les objets d'un sujet (`nexus:objets`, `nexus:cadeau`…) ; ce qui est mal écrit est sauté.
    pub fn objets(&self, sujet: &str) -> Vec<Objet> {
        self.sujets.get(sujet).and_then(Value::as_array).into_iter().flatten().filter_map(|o| Some(Objet { id: o["id"].as_str()?.into(), nom: propre(o["nom"].as_str().unwrap_or("?"), 40), nombre: o["nombre"].as_u64().unwrap_or(1).min(1_000_000) as u32, mots: o["mots"].as_array().into_iter().flatten().filter_map(|m| m.as_str().map(Into::into)).collect(), couleur: o["couleur"].as_str().and_then(|c| u32::from_str_radix(c.strip_prefix('#')?, 16).ok()).filter(|c| *c <= 0xFFFFFF) })).collect()
    }
}
/// Un texte venu d'ailleurs, montrable.
pub fn propre(s: &str, n: usize) -> String { s.chars().filter(|c| !c.is_control() && !matches!(*c, '§' | '\u{200b}'..='\u{200f}' | '\u{2028}'..='\u{202e}' | '\u{2060}'..='\u{206f}' | '\u{feff}')).take(n).collect() }
fn hasard<const N: usize>() -> [u8; N] { let mut b = [0; N]; std::fs::File::open("/dev/urandom").and_then(|mut f| f.read_exact(&mut b)).expect("/dev/urandom"); b }
pub fn nombre() -> String { hex::encode(hasard::<16>()) }
pub fn sujet(s: &str) -> bool { let bon = |x: &str, plus: &str| !x.is_empty() && x.chars().all(|c| c.is_ascii_lowercase() || c.is_ascii_digit() || plus.contains(c)); s.len() <= 64 && s.split_once(':').is_some_and(|(a, b)| bon(a, "_.-") && bon(b, "_./-")) }
/// Des données seules : six étages, quatre mille valeurs, des textes courts (une image : 8 Ko).
pub fn borne(v: &Value, etage: usize, n: &mut usize) -> bool {
    *n += 1; if etage > 6 || *n > 4000 { return false; }
    match v { Value::Array(a) => a.iter().all(|x| borne(x, etage + 1, n)), Value::Object(o) => o.iter().all(|(k, x)| k.len() <= 64 && borne(x, etage + 1, n)), Value::String(s) => s.len() <= if s.starts_with("data:image/png;base64,") { 8192 } else { 200 }, _ => true }
}

/// La clé de cet univers : le même fichier que nexus-lien (32 octets en hexadécimal). Sans fichier, une clé neuve à chaque démarrage : les voisins la relisent dans `/etat`.
pub struct Cle(SigningKey);
impl Cle {
    pub fn ouvrir(fichier: Option<&str>) -> std::io::Result<Self> {
        let Some(f) = fichier else { return Ok(Cle(SigningKey::from_bytes(&hasard()))) };
        if !std::path::Path::new(f).exists() { use std::{io::Write, os::unix::fs::OpenOptionsExt}; std::fs::OpenOptions::new().write(true).create_new(true).mode(0o600).open(f)?.write_all(format!("{}\n", hex::encode(hasard::<32>())).as_bytes())?; }
        let b: [u8; 32] = hex::decode(std::fs::read_to_string(f)?.trim()).ok().and_then(|b| b.try_into().ok()).ok_or_else(|| std::io::Error::other("clé illisible"))?; Ok(Cle(SigningKey::from_bytes(&b)))
    }
    pub fn publique(&self) -> String { hex::encode(self.0.verifying_key().to_bytes()) }
    /// Pour l'univers `vers`, et pour ce seul passage (`pour` : le nombre qu'il a tiré). En base64, comme il voyage. None : trop lourd ou mal nommé.
    pub fn ecrire(&self, nom: &str, vers: &str, pour: &str, retour: &str, sujets: &Value, heure: i64) -> Option<String> {
        let s = sujets.as_object()?; if s.len() > 16 || !s.keys().all(|k| sujet(k)) || !borne(sujets, 0, &mut 0) { return None; }
        let mut o = json!({"bagage": 1, "de": {"cle": self.publique(), "nom": nom}, "vers": vers, "pour": pour, "heure": heure, "sujets": sujets}); if !retour.is_empty() { o["retour"] = json!(retour); } let b = o.to_string().into_bytes(); if b.len() > MAX { return None; }
        let mut r = self.0.sign(&[ENTETE, &b].concat()).to_bytes().to_vec(); r.extend(b); Some(B64.encode(r))
    }
    /// None : illisible, pas pour nous, pas pour ce passage, trop vieux, mal signé, ou d'un univers que `connu` ne connaît pas.
    pub fn lire(&self, texte: &str, pour: &str, ici: i64, connu: impl Fn(&str) -> Option<String>) -> Option<Bagage> {
        if texte.len() > (MAX + 64) * 4 / 3 + 4 { return None; } let b = B64.decode(texte).ok()?; if b.len() <= 64 || b.len() > MAX + 64 { return None; } let (s, c) = b.split_at(64); let mut o: Value = serde_json::from_slice(c).ok()?; let cle = o["de"]["cle"].as_str()?.to_string();
        if o["bagage"] != 1 || o["vers"].as_str()? != self.publique() || o["pour"].as_str()? != pour || ici.checked_sub(o["heure"].as_i64()?)?.checked_abs()? > 120_000 { return None; }
        let k: [u8; 32] = hex::decode(&cle).ok()?.try_into().ok()?; VerifyingKey::from_bytes(&k).ok()?.verify(&[ENTETE, c].concat(), &Signature::from_slice(s).ok()?).ok()?; let voisin = connu(&cle)?;
        let (nom, retour) = (propre(o["de"]["nom"].as_str()?, 32), o["retour"].as_str().unwrap_or("").to_string()); let v = o["sujets"].take(); if !borne(&v, 0, &mut 0) { return None; } let Value::Object(sujets) = v else { return None }; if sujets.len() > 16 || !sujets.keys().all(|k| sujet(k)) { return None; } Some(Bagage { cle, nom, voisin, retour, sujets })
    }
}
/// Une petite image pour un objet (PNG).
pub fn image(png: &[u8]) -> String { format!("data:image/png;base64,{}", B64.encode(png)) }

#[cfg(test)] mod essais {
    use super::*;
    #[test] fn un_bagage_ne_sert_qu_a_un_passage() {
        let (a, b, c) = (Cle::ouvrir(None).unwrap(), Cle::ouvrir(None).unwrap(), Cle::ouvrir(None).unwrap()); let s = json!({"nexus:objets": [{"id": "minecraft:iron_ore", "nom": "Iron Ore", "nombre": 5, "mots": ["fer", "minerai"], "couleur": "#a0b0c0"}, {"nom": "sans id"}]}); let t = a.ecrire("A", &b.publique(), "n1", "r1", &s, 1000).unwrap(); let ami = |k: &str| (k == a.publique()).then(|| "a".to_string());
        let l = b.lire(&t, "n1", 60_000, ami).unwrap(); assert_eq!((l.nom.as_str(), l.voisin.as_str(), l.retour.as_str()), ("A", "a", "r1")); assert_eq!(l.objets("nexus:objets"), vec![Objet { id: "minecraft:iron_ore".into(), nom: "Iron Ore".into(), nombre: 5, mots: vec!["fer".into(), "minerai".into()], couleur: Some(0xa0b0c0) }]);
        assert!(b.lire(&t, "n2", 1000, ami).is_none(), "un autre passage"); assert!(c.lire(&t, "n1", 1000, ami).is_none(), "un autre univers"); assert!(b.lire(&t, "n1", 130_000, ami).is_none(), "trop vieux"); assert!(b.lire(&t, "n1", 1000, |_| None).is_none(), "un inconnu");
        let mut x = B64.decode(&t).unwrap(); let i = x.len() - 40; x[i] ^= 1; assert!(b.lire(&B64.encode(x), "n1", 1000, ami).is_none(), "retouché"); for f in ["", "AAAA", "%%%", &"A".repeat(40_000)] { assert!(b.lire(f, "n1", 1000, ami).is_none()); }
        let v = b.ecrire("B", &a.publique(), "r1", "", &json!({}), i64::MIN).unwrap(); assert!(a.lire(&v, "r1", i64::MAX, |_| Some("b".into())).is_none(), "une heure folle");
    }
    #[test] fn des_donnees_bornees() {
        let a = Cle::ouvrir(None).unwrap(); let e = |s: Value| a.ecrire("A", "v", "p", "", &s, 0).is_some(); assert!(e(json!({"mon_univers:truc/2": {"a": [1, 2]}}))); assert!(!e(json!({"Truc": 1})) && !e(json!({"a:b": "x".repeat(201)})) && !e(json!({"a:b": [[[[[[[1]]]]]]]})) && !e(json!({"a:b": vec![0; 5000]})) && !e(json!([1])));
        assert_eq!(propre("a\u{202e}b§c\nd", 3), "abc");
    }
}
