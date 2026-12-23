//! tic.rs — lire Tic et faire tourner son programme : le même langage que tic.py / tic.js / tic.lua, à l'identique
//! (mêmes décisions pour un même tirage : le banc `banc_rust.py` compare tour par tour avec tic.py).
//!
//! Le fichier : « TIC 3 », des lignes `clé valeur` (son état), `%%`, son programme ; puis, en option, des sections
//! `%% nom` gardées telles quelles. Une valeur d'état qui commence par « ( » est une liste.
//! Le langage : (listes) nombres "textes" symboles, `;` commentaire. Formes : si fais et ou soit mets niveau fait pour.
//! Pas de boucle ni de fonction : un tour finit toujours. Bornes : un fichier piégé ne bloque rien.
//! Ce que tic.py fait en levant une exception (mauvais nombre d'arguments, plancher d'un infini…) arrête le tour ici
//! aussi (`Err(Rate)`) : l'état déjà modifié le reste, comme en Python.

use std::collections::HashMap;
use std::sync::Arc as Rc;

pub const PROFONDEUR: usize = 64;
// Bornes (GRANDIT.md) : elles suivent ce que le nid accepte (`limites(prend)`), jamais un plafond fixe ; défauts 20000/1000/256.
use std::sync::atomic::{AtomicUsize, Ordering::Relaxed};
static B_ETAPES: AtomicUsize = AtomicUsize::new(20000);
static B_TEXTE: AtomicUsize = AtomicUsize::new(1000);
static B_LISTE: AtomicUsize = AtomicUsize::new(256);
#[allow(non_snake_case)] pub fn ETAPES() -> usize { B_ETAPES.load(Relaxed) }
#[allow(non_snake_case)] pub fn TEXTE() -> usize { B_TEXTE.load(Relaxed) }
#[allow(non_snake_case)] pub fn LISTE() -> usize { B_LISTE.load(Relaxed) }
pub fn limites(prend: usize) {
    let p = prend.max(1000);
    B_TEXTE.store(p, Relaxed); B_LISTE.store((p / 4).max(256), Relaxed); B_ETAPES.store(p.max(20000), Relaxed);
}

#[derive(Clone, Debug)]
pub enum V {
    Rien,
    B(bool),
    N(f64),
    /// un texte (une valeur) ; `S` = un symbole (seulement dans le programme lu)
    T(Rc<str>),
    S(Rc<str>),
    L(Rc<Vec<V>>),
}

/// Un tour raté (ce qui lève une exception dans tic.py).
#[derive(Debug)]
pub struct Rate(pub &'static str);

pub fn txt(s: &str) -> V {
    V::T(Rc::from(s))
}
pub fn liste(v: Vec<V>) -> V {
    V::L(Rc::new(v))
}

impl V {
    pub fn chaine(&self) -> Option<&str> {
        match self {
            V::T(s) | V::S(s) => Some(s),
            _ => None,
        }
    }
}

// ── nombres et textes à la façon de Python ───────────────────────────────────────────────────────────────────────

/// divmod de Python pour les flottants (float_divmod) : (quotient plancher, reste du signe du diviseur).
pub fn py_divmod(vx: f64, wx: f64) -> (f64, f64) {
    let mut m = vx % wx;
    let mut div = (vx - m) / wx;
    if m != 0.0 {
        if (wx < 0.0) != (m < 0.0) {
            m += wx;
            div -= 1.0;
        }
    } else {
        m = 0f64.copysign(wx);
    }
    let fd = if div != 0.0 {
        let mut f = div.floor();
        if div - f > 0.5 {
            f += 1.0;
        }
        f
    } else {
        0f64.copysign(vx / wx)
    };
    (fd, m)
}
pub fn py_mod(a: f64, b: f64) -> f64 {
    py_divmod(a, b).1
}

/// sum() de Python ≥ 3.12 sur des flottants (somme compensée de Neumaier).
pub fn py_sum(xs: impl IntoIterator<Item = f64>) -> f64 {
    let mut it = xs.into_iter();
    let Some(premier) = it.next() else { return 0.0 };
    let (mut f, mut c) = (premier, 0.0f64);
    for x in it {
        let t = f + x;
        if f.abs() >= x.abs() {
            c += (f - t) + x;
        } else {
            c += (x - t) + f;
        }
        f = t;
    }
    if c != 0.0 && c.is_finite() {
        f += c;
    }
    f
}

/// repr() d'un flottant Python : chiffres les plus courts ; « 1.0 », « 0.0001 », « 1e-05 », « 1e+16 ».
pub fn py_repr(v: f64) -> String {
    if v.is_nan() {
        return "nan".into();
    }
    if v.is_infinite() {
        return if v > 0.0 { "inf".into() } else { "-inf".into() };
    }
    if v == 0.0 {
        return if v.is_sign_negative() { "-0.0".into() } else { "0.0".into() };
    }
    let e = format!("{:e}", v.abs()); // « 1.2345e-5 »
    let (m, x) = e.split_once('e').unwrap_or((&e, "0"));
    let chiffres: String = m.chars().filter(|c| *c != '.').collect();
    let exp: i32 = x.parse().unwrap_or(0);
    let decpt = exp + 1;
    let signe = if v < 0.0 { "-" } else { "" };
    let n = chiffres.len() as i32;
    if -4 < decpt && decpt <= 16 {
        if decpt <= 0 {
            format!("{signe}0.{}{chiffres}", "0".repeat((-decpt) as usize))
        } else if decpt >= n {
            format!("{signe}{chiffres}{}.0", "0".repeat((decpt - n) as usize))
        } else {
            format!("{signe}{}.{}", &chiffres[..decpt as usize], &chiffres[decpt as usize..])
        }
    } else {
        let mant = if n > 1 { format!("{}.{}", &chiffres[..1], &chiffres[1..]) } else { chiffres.clone() };
        let ex = decpt - 1;
        format!("{signe}{mant}e{}{:02}", if ex < 0 { '-' } else { '+' }, ex.abs())
    }
}

fn round6(v: f64) -> f64 {
    format!("{v:.6}").parse().unwrap_or(v)
}

fn coupe(s: &str, n: usize) -> String {
    match s.char_indices().nth(n) {
        Some((i, _)) => s[..i].to_string(),
        None => s.to_string(),
    }
}

pub fn num(v: &V) -> f64 {
    if let V::N(x) = v { *x } else { 0.0 }
}
pub fn vrai(v: &V) -> bool {
    !matches!(v, V::Rien | V::B(false))
}

pub fn texte(v: &V) -> Result<String, Rate> {
    Ok(match v {
        V::L(l) => {
            let mut p = Vec::new();
            for x in l.iter().take(LISTE()) {
                p.push(texte(x)?);
            }
            coupe(&format!("({})", p.join(" ")), TEXTE())
        }
        V::Rien => "rien".into(),
        V::B(true) => "vrai".into(),
        V::B(false) => "faux".into(),
        V::N(x) => {
            if !x.is_finite() {
                return Err(Rate("int() d'un infini"));
            }
            if *x == x.trunc() && x.abs() < 1e15 {
                format!("{}", *x as i64)
            } else {
                format!("{x:.2}").trim_end_matches('0').trim_end_matches('.').to_string()
            }
        }
        V::T(s) | V::S(s) => coupe(s, TEXTE()),
    })
}

pub fn egal(a: &V, b: &V) -> bool {
    match (a, b) {
        (V::L(x), V::L(y)) => Rc::ptr_eq(x, y),
        (V::L(_), _) | (_, V::L(_)) => false,
        (V::T(x) | V::S(x), V::T(y) | V::S(y)) => x == y,
        (V::N(x), V::N(y)) => x == y,
        (V::B(x), V::B(y)) => x == y,
        (V::Rien, V::Rien) => true,
        _ => false,
    }
}

fn ajoute(x: &V, l: &V) -> Result<V, Rate> {
    let l = if let V::L(_) = l { l.clone() } else { liste(vec![]) };
    let V::L(v) = &l else { unreachable!() };
    if v.iter().any(|y| egal(x, y)) || v.len() >= LISTE() {
        return Ok(l);
    }
    let mut n = (**v).clone();
    n.push(x.clone());
    let n = liste(n);
    if texte(&n)?.chars().count() >= TEXTE() {
        return Ok(l);
    }
    Ok(n)
}

fn tirer(l: &V, n: &V) -> Result<V, Rate> {
    let ps: Vec<(V, f64)> = match l {
        V::L(v) => v
            .iter()
            .filter_map(|p| match p {
                V::L(p) if p.len() > 1 => {
                    let w = num(&p[1]);
                    Some((p[0].clone(), if w > 0.0 { w } else { 0.0 }))
                }
                _ => None,
            })
            .collect(),
        _ => vec![],
    };
    let tot = py_sum(ps.iter().map(|p| p.1));
    let (mut acc, mut der) = (0.0, V::Rien);
    for (x, w) in ps {
        if w > 0.0 {
            acc += w;
            der = x.clone();
            let f = num(n);
            if !f.is_finite() {
                return Err(Rate("floor d'un infini"));
            }
            let k = py_mod(f.floor(), 1000.0);
            if acc > tot * k / 1000.0 {
                return Ok(x);
            }
        }
    }
    Ok(der)
}

fn arite(a: &[V], min: usize, max: usize) -> Result<(), Rate> {
    if a.len() < min || a.len() > max { Err(Rate("mauvais nombre d'arguments")) } else { Ok(()) }
}


// ── les mots du réseau (17/12, BOUGE.md) : listes NOMMÉES ((nom valeur) …), entiers (centièmes) ; pareils que tic.py ──

fn fl(x: f64) -> Result<f64, Rate> {
    if !x.is_finite() {
        return Err(Rate("floor d'un infini"));
    }
    Ok(x.floor())
}

fn paires(l: &V) -> Vec<Vec<V>> {
    match l {
        V::L(v) => v.iter().take(LISTE()).filter_map(|e| match e { V::L(e) if e.len() > 1 => Some((**e).clone()), _ => None }).collect(),
        _ => vec![],
    }
}

fn a_(l: &V, nom: &V) -> bool {
    matches!(l, V::L(v) if v.iter().take(LISTE()).any(|e| matches!(e, V::L(e) if !e.is_empty() && egal(&e[0], nom))))
}

fn cle(l: &V, nom: &V) -> V {
    if let V::L(v) = l {
        for e in v.iter().take(LISTE()) {
            if let V::L(e) = e {
                if !e.is_empty() && egal(&e[0], nom) {
                    return e.get(1).cloned().unwrap_or(V::Rien);
                }
            }
        }
    }
    V::Rien
}

fn noms(l: &V) -> Vec<V> {
    match l {
        V::L(v) => v.iter().take(LISTE()).filter_map(|e| match e { V::L(e) => e.first().cloned(), x => Some(x.clone()) }).collect(),
        _ => vec![],
    }
}

fn couche(a: &[V]) -> Result<V, Rate> {
    arite(a, 2, 4)?;
    let (w, xs) = (&a[0], paires(&a[1]));
    let relu = matches!(a.get(3), Some(V::T(s) | V::S(s)) if &**s == "relu");
    let ns = match a.get(2) { Some(l @ V::L(_)) => noms(l), _ => noms(w) };
    let mut r = Vec::new();
    for s in ns {
        let ligne = cle(w, &s);
        let mut tot = 0.0;
        for e in &xs {
            tot += num(&cle(&ligne, &e[0])) * num(&e[1]);
        }
        let y = fl((tot + 50.0) / 100.0)?;
        r.push(liste(vec![s, V::N(if relu { y.max(0.0).min(100.0) } else { y })]));
    }
    Ok(liste(r))
}

fn apprend(a: &[V]) -> Result<V, Rate> {
    arite(a, 5, 5)?;
    let w = match &a[0] { V::L(_) => a[0].clone(), _ => liste(vec![]) };
    let (pas, b, xs, es) = (num(&a[3]), num(&a[4]), paires(&a[1]), paires(&a[2]));
    if pas <= 0.0 {
        return Ok(w);
    }
    let V::L(wl) = &w else { unreachable!() };
    let d = |err: f64, v: f64| fl((2.0 * err * v + pas) / (2.0 * pas));
    let bo = |p: f64| b.min((-b).max(p));
    let xl = liste(xs.iter().map(|e| liste(e.clone())).collect());
    let faire = |naitre: bool| -> Result<V, Rate> {
        let mut r = Vec::new();
        for ligne in wl.iter().take(LISTE()) {
            let err = match ligne { V::L(l) if !l.is_empty() => num(&cle(&liste(es.iter().map(|e| liste(e.clone())).collect()), &l[0])), _ => 0.0 };
            if err == 0.0 {
                r.push(ligne.clone());
                continue;
            }
            let V::L(l) = ligne else { unreachable!() };
            let ps = match l.get(1) { Some(p @ V::L(_)) => p.clone(), _ => liste(vec![]) };
            let V::L(pl) = &ps else { unreachable!() };
            let mut n = Vec::new();
            for p in pl.iter() {
                match p {
                    V::L(p) if p.len() > 1 && a_(&xl, &p[0]) => n.push(liste(vec![p[0].clone(), V::N(bo(num(&p[1]) + d(err, num(&cle(&xl, &p[0])))?))])),
                    _ => n.push(p.clone()),
                }
            }
            if naitre {
                for e in &xs {
                    let dd = d(err, num(&e[1]))?;
                    if !a_(&ps, &e[0]) && dd != 0.0 {
                        n.push(liste(vec![e[0].clone(), V::N(bo(dd))]));
                    }
                }
            }
            n.truncate(LISTE());
            r.push(liste(vec![l[0].clone(), liste(n)]));
        }
        if naitre {
            for se in &es {
                let err = num(&se[1]);
                let mut n = Vec::new();
                for e in &xs {
                    let dd = d(err, num(&e[1]))?;
                    if dd != 0.0 {
                        n.push(liste(vec![e[0].clone(), V::N(bo(dd))]));
                    }
                }
                n.truncate(LISTE());
                if err != 0.0 && !n.is_empty() && !a_(&w, &se[0]) {
                    r.push(liste(vec![se[0].clone(), liste(n)]));
                }
            }
        }
        r.truncate(LISTE());
        Ok(liste(r))
    };
    let r = faire(true)?;
    if texte(&r)?.chars().count() < TEXTE() { Ok(r) } else { faire(false) }
}

fn retro(a: &[V]) -> Result<V, Rate> {
    arite(a, 3, 3)?;
    let es = paires(&a[1]);
    let mut r = Vec::new();
    for jv in paires(&a[2]) {
        let v = num(&jv[1]);
        let mut tot = 0.0;
        let on = v > 0.0 && v < 100.0;
        if on {
            for e in &es {
                tot += num(&e[1]) * num(&cle(&cle(&a[0], &e[0]), &jv[0]));
            }
        }
        r.push(liste(vec![jv[0].clone(), V::N(if on { fl((tot + 50.0) / 100.0)? } else { 0.0 })]));
    }
    Ok(liste(r))
}

fn bruit(a: &[V]) -> Result<V, Rate> {
    arite(a, 3, 3)?;
    let n = py_mod(fl(num(&a[1]))?, 1000.0) as i64;
    let am = fl(num(&a[2]))?.max(0.0) as i64;
    let mut r = Vec::new();
    for (k, s) in noms(&a[0]).into_iter().enumerate() {
        let mut h = n * 256 + (k as i64) % 256 + 1;
        for _ in 0..3 {
            h = (h * h + 12345) % 67108859;
        }
        let u = h * 1000 / 67108859;
        r.push(liste(vec![s, V::N((u * (2 * am + 1) / 1000 - am) as f64)]));
    }
    Ok(liste(r))
}

/// Les fonctions du langage (F de tic.py) ; None = pas une fonction (alors ses arguments ne sont pas évalués).
fn est_fonction(t: &str) -> bool {
    matches!(
        t,
        "+" | "-" | "*" | "/" | "mod" | "min" | "max" | "plancher" | "<" | ">" | "<=" | ">=" | "=" | "!=" | "non" | "liste"
            | "premier" | "reste" | "longueur" | "dans" | "choisir" | "texte" | "tirer" | "ajoute"
            | "cle" | "colle" | "couche" | "apprend" | "retro" | "bruit" | "meilleur" | "pense" | "vit"
    )
}

fn appeler(t: &str, a: Vec<V>) -> Result<V, Rate> {
    use V::*;
    let deux = |a: &[V]| arite(a, 2, 2);
    Ok(match t {
        "+" => N(py_sum(a.iter().map(num))),
        "-" => {
            arite(&a, 1, 2)?;
            if a.len() == 1 || matches!(a[1], Rien) { N(-num(&a[0])) } else { N(num(&a[0]) - num(&a[1])) }
        }
        "*" => {
            deux(&a)?;
            N(num(&a[0]) * num(&a[1]))
        }
        "/" => {
            deux(&a)?;
            let b = num(&a[1]);
            N(if b != 0.0 { num(&a[0]) / b } else { 0.0 })
        }
        "mod" => {
            deux(&a)?;
            let (x, b) = (num(&a[0]), num(&a[1]));
            if b != 0.0 {
                let q = x / b;
                if !q.is_finite() {
                    return Err(Rate("floor d'un infini"));
                }
                N(x - q.floor() * b)
            } else {
                N(0.0)
            }
        }
        "min" | "max" => {
            arite(&a, 1, usize::MAX)?;
            let mut m = num(&a[0]);
            for x in &a[1..] {
                let x = num(x);
                if (t == "min" && x < m) || (t == "max" && x > m) {
                    m = x;
                }
            }
            N(m)
        }
        "plancher" => {
            arite(&a, 1, 1)?;
            let x = num(&a[0]);
            if !x.is_finite() {
                return Err(Rate("floor d'un infini"));
            }
            N(x.floor())
        }
        "<" | ">" | "<=" | ">=" => {
            deux(&a)?;
            let (x, y) = (num(&a[0]), num(&a[1]));
            B(match t {
                "<" => x < y,
                ">" => x > y,
                "<=" => x <= y,
                _ => x >= y,
            })
        }
        "=" => {
            deux(&a)?;
            B(egal(&a[0], &a[1]))
        }
        "!=" => {
            deux(&a)?;
            B(!egal(&a[0], &a[1]))
        }
        "non" => {
            arite(&a, 1, 1)?;
            B(!vrai(&a[0]))
        }
        "liste" => liste(a.into_iter().take(LISTE()).collect()),
        "premier" => {
            arite(&a, 1, 1)?;
            match &a[0] {
                L(l) if !l.is_empty() => l[0].clone(),
                _ => Rien,
            }
        }
        "reste" => {
            arite(&a, 1, 1)?;
            match &a[0] {
                L(l) => liste(l.iter().skip(1).cloned().collect()),
                _ => liste(vec![]),
            }
        }
        "longueur" => {
            arite(&a, 1, 1)?;
            match &a[0] {
                L(l) => N(l.len() as f64),
                T(s) | S(s) => N(s.chars().count() as f64),
                _ => N(0.0),
            }
        }
        "dans" => {
            deux(&a)?;
            B(matches!(&a[1], L(l) if l.iter().any(|y| egal(&a[0], y))))
        }
        "choisir" => {
            deux(&a)?;
            match &a[0] {
                L(l) if !l.is_empty() => {
                    let n = num(&a[1]);
                    if !n.is_finite() {
                        return Err(Rate("int() d'un infini"));
                    }
                    let i = py_mod(n.trunc(), l.len() as f64) as usize;
                    l[i.min(l.len() - 1)].clone()
                }
                _ => Rien,
            }
        }
        "texte" => {
            let mut s = String::new();
            for x in &a {
                s.push_str(&texte(x)?);
            }
            txt(&coupe(&s, TEXTE()))
        }
        "tirer" => {
            deux(&a)?;
            tirer(&a[0], &a[1])?
        }
        "ajoute" => {
            deux(&a)?;
            ajoute(&a[0], &a[1])?
        }
        "cle" => {
            deux(&a)?;
            cle(&a[0], &a[1])
        }
        "colle" => liste(a.iter().filter_map(|l| if let L(l) = l { Some(l.iter().cloned()) } else { None }).flatten().take(LISTE()).collect()),
        "couche" => couche(&a)?,
        "apprend" => apprend(&a)?,
        "retro" => retro(&a)?,
        "bruit" => bruit(&a)?,
        "meilleur" => super::neurones::meilleur(&a)?,   // le moteur de réseau générique (MEMOIRE.md)
        "pense" => super::neurones::pense(&a)?,
        "vit" => super::neurones::vit(&a)?,
        _ => Rien,
    })
}

// ── lire le programme ─────────────────────────────────────────────────────────────────────────────────────────────

fn blanc(c: char) -> bool {
    c.is_whitespace() || ('\x1c'..='\x1f').contains(&c)
}

/// Le texte d'un programme → la liste de ses expressions (comme analyser de tic.py, y compris ses cas tordus :
/// une parenthèse fermante de trop est ignorée, une liste pas fermée rend la plus profonde).
pub fn analyser(src: &str) -> Result<Vec<V>, Rate> {
    let mut pile: Vec<Vec<V>> = Vec::new();
    let mut cur: Vec<V> = Vec::new();
    let b = src;
    let mut i = 0;
    loop {
        // \s* puis un mot
        let reste = &b[i..];
        let saut = reste.char_indices().find(|(_, c)| !blanc(*c)).map(|(k, _)| k).unwrap_or(reste.len());
        let j = i + saut;
        let r = &b[j..];
        let Some(c) = r.chars().next() else { break };
        let fin;
        match c {
            ';' => {
                fin = j + r.find('\n').unwrap_or(r.len());
            }
            '(' => {
                if pile.len() >= PROFONDEUR {
                    return Err(Rate("programme trop imbriqué"));
                }
                pile.push(std::mem::take(&mut cur));
                fin = j + 1;
            }
            ')' => {
                if let Some(p) = pile.pop() {
                    let fini = std::mem::replace(&mut cur, p);
                    cur.push(liste(fini));
                }
                fin = j + 1;
            }
            '"' => {
                // "((?:[^"\\]|\\.)*)" : un \ prend le caractère suivant (même un retour à la ligne)
                let mut k = j + 1;
                let mut ok = false;
                let mut it = b[k..].char_indices();
                while let Some((o, ch)) = it.next() {
                    if ch == '"' {
                        k = j + 1 + o;
                        ok = true;
                        break;
                    }
                    if ch == '\\' && !matches!(it.next(), Some((_, c)) if c != '\n') {
                        break; // « \. » : le point de la regex ne prend pas le retour à la ligne
                    }
                }
                if !ok {
                    break; // pas de guillemet fermant : l'analyse s'arrête là (comme la regex qui ne trouve plus rien)
                }
                let brut = &b[j + 1..k];
                cur.push(txt(&brut.replace("\\\"", "\"").replace("\\n", "\n")));
                fin = k + 1;
            }
            _ => {
                let n = r.find(|ch: char| blanc(ch) || ch == '(' || ch == ')' || ch == '"' || ch == ';').unwrap_or(r.len());
                if n == 0 {
                    break;
                }
                let a = &r[..n];
                cur.push(if est_nombre(a) { V::N(a.parse().unwrap_or(0.0)) } else { V::S(Rc::from(a)) });
                fin = j + n;
            }
        }
        if fin <= i {
            break;
        }
        i = fin;
    }
    Ok(cur)
}

/// -?\d+(\.\d+)?
fn est_nombre(a: &str) -> bool {
    let a = a.strip_prefix('-').unwrap_or(a);
    let (e, f) = match a.split_once('.') {
        Some((e, f)) => (e, Some(f)),
        None => (a, None),
    };
    !e.is_empty() && e.bytes().all(|c| c.is_ascii_digit()) && f.is_none_or(|f| !f.is_empty() && f.bytes().all(|c| c.is_ascii_digit()))
}

/// -?\d+(\.\d+)?(e-?\d+)?
fn est_nombre_etat(v: &str) -> bool {
    match v.split_once('e') {
        Some((m, x)) => {
            let x = x.strip_prefix('-').unwrap_or(x);
            est_nombre(m) && !x.is_empty() && x.bytes().all(|c| c.is_ascii_digit())
        }
        None => est_nombre(v),
    }
}

fn sans_symboles(v: V) -> V {
    match v {
        V::S(s) => V::T(s),
        V::L(l) => liste(l.iter().cloned().map(sans_symboles).collect()),
        x => x,
    }
}

/// « (pi vps) » → ["pi", "vps"] ; sinon le texte reste tel quel.
fn liste_lue(v: &str) -> V {
    match analyser(v) {
        Ok(r) if r.len() == 1 && matches!(r[0], V::L(_)) => sans_symboles(r[0].clone()),
        _ => txt(v),
    }
}

// ── l'état (un dictionnaire ordonné, comme en Python) ────────────────────────────────────────────────────────────

#[derive(Clone, Debug, Default)]
pub struct Etat(pub Vec<(String, V)>);

impl Etat {
    pub fn get(&self, k: &str) -> Option<&V> {
        self.0.iter().find(|(x, _)| x == k).map(|(_, v)| v)
    }
    pub fn n(&self, k: &str) -> f64 {
        self.get(k).map(num).unwrap_or(0.0)
    }
    pub fn mettre(&mut self, k: &str, v: V) {
        match self.0.iter_mut().find(|(x, _)| x == k) {
            Some(p) => p.1 = v,
            None => self.0.push((k.to_string(), v)),
        }
    }
}

pub struct Fichier {
    pub etat: Etat,
    pub prog: String,
    pub sections: Vec<String>,
}

fn strip_py(s: &str) -> &str {
    s.trim_matches(blanc)
}

/// texte → (état, programme, sections) ; Err si ce n'est pas un fichier Tic.
pub fn lire(txt_: &str) -> Result<Fichier, Rate> {
    let (tete, prog) = match txt_.find("\n%%\n") {
        Some(i) => (&txt_[..i], &txt_[i + 4..]),
        None => (txt_, ""),
    };
    if !tete.starts_with("TIC ") {
        return Err(Rate("pas un fichier Tic"));
    }
    let mut etat = Etat::default();
    for l in tete.split('\n').skip(1) {
        let (k, v) = l.split_once(' ').unwrap_or((l, ""));
        if strip_py(l).is_empty() || l.starts_with(';') {
            continue;
        }
        let v = strip_py(v);
        let n = v.chars().count();
        let val = if n > 1 && v.starts_with('"') && v.ends_with('"') {
            txt(&v[1..v.len() - 1].replace("\\\"", "\"").replace("\\n", "\n"))
        } else if v == "vrai" {
            V::B(true)
        } else if v == "faux" {
            V::B(false)
        } else if v == "rien" {
            V::Rien
        } else if est_nombre_etat(v) {
            V::N(v.parse().unwrap_or(0.0))
        } else if v.starts_with('(') {
            liste_lue(v)
        } else {
            txt(v)
        };
        etat.mettre(k, val);
    }
    // prog, *sec = re.split(r"\n(?=%% \S+\n)", prog)
    let mut morceaux = Vec::new();
    let mut debut = 0;
    let mut k = 0;
    while let Some(o) = prog[k..].find('\n') {
        let p = k + o;
        let apres = &prog[p + 1..];
        if let Some(r) = apres.strip_prefix("%% ") {
            let nom: usize = r.find(|c: char| blanc(c)).unwrap_or(r.len());
            if nom > 0 && r[nom..].starts_with('\n') {
                morceaux.push(prog[debut..p].to_string());
                debut = p + 1;
            }
        }
        k = p + 1;
    }
    morceaux.push(prog[debut..].to_string());
    let prog = morceaux.remove(0);
    Ok(Fichier { etat, prog, sections: morceaux })
}

fn guillemets(s: &str) -> String {
    format!("\"{}\"", s.replace('"', "\\\"").replace('\n', "\\n"))
}

pub fn ecrire(etat: &Etat, prog: &str, sections: &[String]) -> String {
    let mut l = vec!["TIC 3".to_string()];
    for (k, v) in &etat.0 {
        let s = match v {
            V::T(s) | V::S(s) => guillemets(s),
            V::N(x) if x.is_finite() && *x != x.trunc() => py_repr(round6(*x)),
            V::L(_) => match texte(v) {
                Ok(t) if t.chars().count() < TEXTE() => t,
                _ => continue,
            },
            _ => texte(v).unwrap_or_else(|_| "0".into()),
        };
        l.push(format!("{k} {s}"));
    }
    let mut p = vec![prog.trim_end_matches('\n').to_string()];
    p.extend(sections.iter().cloned());
    format!("{}\n%%\n{}\n", l.join("\n"), p.join("\n"))
}

/// SON heure (h, m) : sa naissance + son temps propre (+ fuseau). Jamais l'horloge de l'appareil.
pub fn heure(e: &Etat) -> (i64, i64) {
    let s = py_mod(e.n("ne") + e.n("propre") + e.n("fuseau"), 86400.0);
    let h = py_divmod(s, 3600.0).0;
    let m = py_divmod(py_mod(s, 3600.0), 60.0).0;
    (h as i64, m as i64)
}

pub fn empreinte(t: &str) -> String {
    use sha2::Digest;
    let h = sha2::Sha256::digest(t.as_bytes());
    h.iter().take(4).map(|b| format!("{b:02x}")).collect()
}

// ── un tour de son programme ──────────────────────────────────────────────────────────────────────────────────────

/// Les copies d'un tour à l'autre : tic.py `conv` refait chaque liste (une liste de l'état n'est jamais la même qu'au
/// tour d'avant).
fn conv(v: &V) -> V {
    match v {
        V::L(l) => liste(l.iter().map(conv).collect()),
        x => x.clone(),
    }
}

struct Tour<'a> {
    loc: HashMap<String, V>,
    etat: &'a mut Etat,
    ent: &'a HashMap<String, V>,
    caps: &'a [String],
    actions: Vec<Vec<V>>,
    pas: usize,
}

fn py_str_cle(v: &V) -> String {
    match v {
        V::T(s) | V::S(s) => s.to_string(),
        V::N(x) => py_repr(*x),
        V::L(l) => format!(
            "[{}]",
            l.iter()
                .map(|x| match x {
                    V::T(s) | V::S(s) => format!("'{s}'"),
                    y => py_str_cle(y),
                })
                .collect::<Vec<_>>()
                .join(", ")
        ),
        V::Rien => "None".into(),
        V::B(b) => if *b { "True" } else { "False" }.into(),
    }
}

impl Tour<'_> {
    fn ev(&mut self, x: &V) -> Result<V, Rate> {
        let l = match x {
            V::S(s) => {
                return Ok(match &**s {
                    "vrai" => V::B(true),
                    "faux" => V::B(false),
                    "rien" => V::Rien,
                    k => self.loc.get(k).or_else(|| self.etat.get(k)).or_else(|| self.ent.get(k)).cloned().unwrap_or(V::Rien),
                });
            }
            V::L(l) if l.is_empty() => return Ok(V::Rien),
            V::L(l) => l.clone(),
            x => return Ok(x.clone()),
        };
        self.pas += 1;
        if self.pas > ETAPES() {
            return Ok(V::Rien);
        }
        let r = &l[1..];
        let t = match &l[0] {
            V::T(s) | V::S(s) => s.clone(),
            V::L(_) => return Err(Rate("tête de liste non hachable")),
            _ => return Ok(V::Rien),
        };
        match &*t {
            "si" => {
                let c = self.ev(r.first().ok_or(Rate("si sans condition"))?)?;
                if vrai(&c) {
                    self.ev(r.get(1).ok_or(Rate("si sans alors"))?)
                } else if r.len() > 2 {
                    self.ev(&r[2])
                } else {
                    Ok(V::Rien)
                }
            }
            "fais" | "niveau" => {
                let depuis = if &*t == "niveau" {
                    let c = self.ev(r.first().ok_or(Rate("niveau sans nom"))?)?;
                    if !c.chaine().is_some_and(|c| self.caps.iter().any(|k| k == c)) {
                        return Ok(V::Rien);
                    }
                    1
                } else {
                    0
                };
                let mut v = V::Rien;
                for e in &r[depuis.min(r.len())..] {
                    v = self.ev(e)?;
                }
                Ok(v)
            }
            "et" | "ou" => {
                let et = &*t == "et";
                let mut v = if et { V::B(true) } else { V::Rien };
                for e in r {
                    v = self.ev(e)?;
                    if vrai(&v) == !et {
                        return Ok(v);
                    }
                }
                Ok(v)
            }
            "soit" => {
                if r.len() < 2 {
                    return Err(Rate("soit incomplet"));
                }
                let v = self.ev(&r[1])?;
                match &r[0] {
                    V::T(k) | V::S(k) => {
                        self.loc.insert(k.to_string(), v.clone());
                    }
                    V::L(_) => return Err(Rate("nom de liste non hachable")),
                    _ => {}
                }
                Ok(v)
            }
            "mets" => {
                if r.len() < 2 {
                    return Err(Rate("mets incomplet"));
                }
                let v = self.ev(&r[1])?;
                self.etat.mettre(&py_str_cle(&r[0]), v.clone());
                Ok(v)
            }
            "fait" => {
                let mut a = Vec::new();
                for e in r {
                    a.push(self.ev(e)?);
                }
                self.actions.push(a);
                Ok(V::Rien)
            }
            "pour" => {
                // (pour x liste corps) : corps pour chaque x, les « rien » ne sont pas gardés
                let nom = match r.first() { Some(V::S(k)) if r.len() >= 3 => k.to_string(), _ => return Ok(liste(vec![])) };
                let l = self.ev(&r[1])?;
                let mut res = Vec::new();
                if let V::L(l) = l {
                    for e in l.iter().take(LISTE()) {
                        self.loc.insert(nom.clone(), e.clone());
                        let v = self.ev(&r[2])?;
                        if !matches!(v, V::Rien) {
                            res.push(v);
                        }
                    }
                }
                Ok(liste(res))
            }
            f if est_fonction(f) => {
                let mut a = Vec::new();
                for e in r {
                    a.push(self.ev(e)?);
                }
                appeler(f, a)
            }
            _ => Ok(V::Rien),
        }
    }
}

/// Un tour de son programme : modifie `etat` sur place, rend les actions ((fait …)) pour le nid.
/// Err = le tour s'est arrêté en route (tic.py lèverait une exception) ; ce qui a été fait avant reste fait.
pub fn tour(etat: &mut Etat, arbre: &[V], ent: &HashMap<String, V>, caps: &[String]) -> Result<Vec<Vec<V>>, Rate> {
    for (_, v) in etat.0.iter_mut() {
        *v = conv(v);
    }
    let ent: HashMap<String, V> = ent.iter().map(|(k, v)| (k.clone(), conv(v))).collect();
    let mut t = Tour { loc: HashMap::new(), etat, ent: &ent, caps, actions: Vec::new(), pas: 0 };
    for e in arbre {
        t.ev(e)?;
    }
    Ok(t.actions)
}

// ── JSON ↔ valeurs ────────────────────────────────────────────────────────────────────────────────────────────────

pub fn depuis_json(j: &serde_json::Value) -> V {
    use serde_json::Value as J;
    match j {
        J::Null => V::Rien,
        J::Bool(b) => V::B(*b),
        J::Number(n) => V::N(n.as_f64().unwrap_or(0.0)),
        J::String(s) => txt(s),
        J::Array(a) => liste(a.iter().map(depuis_json).collect()),
        J::Object(_) => V::Rien,
    }
}

pub fn vers_json(v: &V) -> serde_json::Value {
    use serde_json::Value as J;
    match v {
        V::Rien => J::Null,
        V::B(b) => J::Bool(*b),
        V::N(x) => serde_json::Number::from_f64(*x).map(J::Number).unwrap_or(J::Null),
        V::T(s) | V::S(s) => J::String(s.to_string()),
        V::L(l) => J::Array(l.iter().map(vers_json).collect()),
    }
}

/// len(json.dumps(v)) de Python (ensure_ascii, séparateurs « , » et « : », flottants en repr) : la borne d'allure.
pub fn longueur_json_py(v: &V) -> usize {
    match v {
        V::Rien => 4,
        V::B(true) => 4,
        V::B(false) => 5,
        V::N(x) if x.is_nan() => 3,
        V::N(x) if x.is_infinite() => if *x > 0.0 { 8 } else { 9 },
        V::N(x) => py_repr(*x).len(),
        V::T(s) | V::S(s) => {
            2 + s
                .chars()
                .map(|c| match c {
                    '"' | '\\' | '\n' | '\r' | '\t' | '\x08' | '\x0c' => 2,
                    c if (c as u32) < 0x20 => 6,
                    c if (c as u32) < 0x80 => 1,
                    c if (c as u32) < 0x10000 => 6,
                    _ => 12,
                })
                .sum::<usize>()
        }
        V::L(l) => 2 + l.iter().map(longueur_json_py).sum::<usize>() + 2 * l.len().saturating_sub(1),
    }
}

#[cfg(test)]
mod essais {
    use super::*;
    #[test]
    fn repr() {
        for (v, s) in [(1.0, "1.0"), (0.0001, "0.0001"), (1e-5, "1e-05"), (1e16, "1e+16"), (1e15, "1000000000000000.0"), (-2.5, "-2.5"), (1.5e-7, "1.5e-07"), (123456.789, "123456.789")] {
            assert_eq!(py_repr(v), s);
        }
    }
}
