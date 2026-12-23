//! Tic COMPRESSÉ (TICZ, 18/12 ; référence : tic-simple/ticz.py) : « TICZ1\n » + deflate brut (niveau 9) de son texte « TIC 3… ».
//! On change l'habit du fichier, jamais Tic : ouvert, c'est son texte octet pour octet (empreinte = celle du TEXTE).
//! Disque : les octets. Message JSON : « TICZ1\n » + base64. On lit les deux habits et le vieux texte ; la taille comparée
//! au `prend` est la taille compressée ; la décompression est bornée à 4 × prend (bombe → refus).
use miniz_oxide::{deflate::compress_to_vec, inflate::decompress_to_vec_with_limit};

pub const TETE: &str = "TICZ1\n";
const B64: &[u8; 64] = b"ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/";

/// texte → octets TICZ (le disque)
pub fn z(txt: &str) -> Vec<u8> {
    let mut v = TETE.as_bytes().to_vec();
    v.extend(compress_to_vec(txt.as_bytes(), 9));
    v
}

/// texte → chaîne TICZ (un message JSON)
pub fn json_z(txt: &str) -> String {
    let b = &z(txt)[TETE.len()..];
    let mut s = String::with_capacity(TETE.len() + b.len() * 4 / 3 + 4);
    s.push_str(TETE);
    for c in b.chunks(3) {
        let n = (c[0] as u32) << 16 | (*c.get(1).unwrap_or(&0) as u32) << 8 | *c.get(2).unwrap_or(&0) as u32;
        for i in 0..4 {
            s.push(if i <= c.len() { B64[(n >> (18 - 6 * i) & 63) as usize] as char } else { '=' });
        }
    }
    s
}

fn de_b64(s: &str) -> Option<Vec<u8>> {
    let s = s.as_bytes();
    if s.len() % 4 != 0 {
        return None;
    }
    let mut o = Vec::with_capacity(s.len() / 4 * 3);
    for (k, c) in s.chunks(4).enumerate() {
        let (mut n, mut pad) = (0u32, 0);
        for (i, &x) in c.iter().enumerate() {
            let v = match x {
                b'=' if i >= 2 && (k + 1) * 4 == s.len() => { pad += 1; 0 }
                _ if pad > 0 => return None,
                _ => B64.iter().position(|&y| y == x)? as u32,
            };
            n = n << 6 | v;
        }
        o.extend_from_slice(&n.to_be_bytes()[1..4 - pad]);
    }
    Some(o)
}

fn brut(raw: &[u8], prend: usize) -> Result<String, &'static str> {
    if TETE.len() + raw.len() > prend {
        return Err("trop gros");
    }
    let t = decompress_to_vec_with_limit(raw, prend.saturating_mul(4)).map_err(|_| "TICZ abîmé, coupé ou trop gros une fois ouvert")?;
    String::from_utf8(t).map_err(|_| "TICZ abîmé")
}

/// un message (texte ou TICZ base64) → son texte ; Err si plus lourd que `prend`, abîmé, ou bombe
pub fn ouvrir_json(x: &str, prend: usize) -> Result<String, &'static str> {
    match x.strip_prefix(TETE) {
        None if x.len() > prend => Err("trop gros"),
        None => Ok(x.to_string()),
        Some(b) => brut(&de_b64(b).ok_or("TICZ abîmé")?, prend),
    }
}

/// son fichier sur disque (texte ou TICZ) → son texte
pub fn ouvrir_disque(b: &[u8]) -> Result<String, &'static str> {
    match b.strip_prefix(TETE.as_bytes()) {
        None => String::from_utf8(b.to_vec()).map_err(|_| "pas un texte"),
        Some(r) => brut(r, 1 << 30),
    }
}

#[cfg(test)]
mod essais {
    use super::*;
    #[test]
    fn aller_retour() {
        for t in ["", "TIC 3\ng 1\n%%\n(fait \"montrer\" \"é\")\n", &"TIC 3\nx 1\n".repeat(999)] {
            assert_eq!(ouvrir_json(&json_z(t), 1 << 20).unwrap(), t);
            assert_eq!(ouvrir_disque(&z(t)).unwrap(), t);
        }
        assert!(ouvrir_json(&json_z(&"a".repeat(300_000)), 65536).is_err()); // bombe
        assert!(ouvrir_json(&json_z(&"TIC 3\n".repeat(9999))[..86], 65536).is_err()); // coupé
        assert!(ouvrir_json("TICZ1\n%%%%", 65536).is_err());
    }
}
