//! neurones.rs — le moteur de réseau GÉNÉRIQUE de Tic (17/12, MEMOIRE.md), pareil au bit près que neurones.py / tic.js / tic.lua.
//! (pense ARCHI R x) → ((sortie y) …) · (vit ARCHI R x cibles) → le R d'après. L'architecture est un texte de SON programme
//! (entrées nommées, couches, mémoire récurrente, activation, règle), ses poids/plongements/mémoire un texte de son état :
//! rien du réseau n'est écrit dans le nid. Tout en entiers portés par des f64 (comme Python) : exacts sous 2^53.

use super::tic::{analyser, liste, txt, Rate, V};
use std::collections::{BTreeMap, HashMap};

const S: [f64; 25] = [0., 7., 13., 20., 26., 32., 38., 44., 50., 56., 61., 66., 71., 75., 79., 83., 87., 90., 92., 95., 97., 98., 99., 100., 100.];

fn sin96(k: f64) -> f64 {
    let k = k.rem_euclid(96.0) as usize;
    if k <= 24 { S[k] } else if k <= 48 { S[48 - k] } else if k <= 72 { -S[k - 48] } else { -S[96 - k] }
}
fn arr(n: f64, d: f64) -> f64 { ((2.0 * n + d) / (2.0 * d)).floor() }
fn bo(v: f64, b: f64) -> f64 { v.max(-b).min(b) }
fn nm(v: &V) -> f64 { if let V::N(x) = v { *x } else { 0.0 } }
fn nmo(v: Option<&V>) -> f64 { v.map(nm).unwrap_or(0.0) }
fn tr(v: f64) -> i64 { v.trunc() as i64 }
fn st(v: &V) -> String {
    match v { V::T(s) | V::S(s) => s.to_string(), V::N(x) => super::tic::texte(&V::N(*x)).unwrap_or_default(), _ => String::new() }
}
fn est_texte(v: &V) -> bool { matches!(v, V::T(_) | V::S(_)) }
fn items(v: &V) -> &[V] { if let V::L(l) = v { l } else { &[] } }
fn est_liste(v: &V) -> bool { matches!(v, V::L(_)) }

fn hache(s: &str, a: i64) -> f64 {
    let mut h: i64 = 7;
    for c in s.chars() { h = (h * 131 + (c as i64 & 255)) % 67108859; }
    for _ in 0..3 { h = (h * h + 12345) % 67108859; }
    if a > 0 { (h % (2 * a + 1) - a) as f64 } else { 0.0 }
}
fn cle_lieu(v: &str) -> String {
    let s: String = v.chars().filter(|c| c.is_ascii_alphanumeric() || "_-.".contains(*c)).take(24).collect();
    format!("@{}", if s.is_empty() { "_" } else { &s })
}

struct Ent { nom: String, genre: char, a: i64, b: i64, tb: String }
struct Couche { nom: String, neur: Vec<String>, act: String, mem: bool, de: Vec<String> }
struct Archi { entrees: Vec<Ent>, couches: Vec<Couche>, taux: f64, borne: f64, init: i64, plafond: usize }

/// GRANDIT.md : aucun plafond de taille ; un réseau de plus de `budget` poids n'a aucune couche (il ne tourne pas).
fn archi(t: &V, budget: Option<i64>) -> Result<Archi, Rate> {
    let mut a = Archi { entrees: vec![], couches: vec![], taux: 800.0, borne: 3000.0, init: 300, plafond: 0 };
    let mut nb_neur: Vec<Option<i64>> = vec![];
    let fs = match t { V::T(s) => analyser(s)?, _ => vec![] };
    let mut des: Vec<Option<Vec<String>>> = vec![];
    for f in &fs {
        let f = items(f);
        if f.is_empty() { continue; }
        let t = st(&f[0]);
        if t == "entrees" {
            for e in &f[1..] {
                if !est_liste(e) { a.entrees.push(Ent { nom: st(e), genre: 's', a: 0, b: 0, tb: String::new() }); continue; }
                let e = items(e);
                if e.len() >= 2 && st(&e[1]) == "cycle" {
                    let p = tr(if e.len() > 2 { nm(&e[2]) } else { 1.0 }).max(1);
                    let h = tr(if e.len() > 3 { nm(&e[3]) } else { 1.0 }).max(1);
                    a.entrees.push(Ent { nom: st(&e[0]), genre: 'c', a: p, b: h, tb: String::new() });
                } else if e.len() >= 2 && st(&e[1]) == "plonge" {
                    let (mut tb, mut mx) = (None, None);
                    for x in &e[3.min(e.len())..] {
                        match x { V::N(n) => { if mx.is_none() { mx = Some(tr(*n)) } } V::L(_) => {} _ => { if tb.is_none() { tb = Some(st(x)) } } }
                    }
                    let d = tr(if e.len() > 2 { nm(&e[2]) } else { 4.0 }).max(1);
                    a.entrees.push(Ent { nom: st(&e[0]), genre: 'p', a: d, b: mx.unwrap_or(0).max(0), tb: tb.unwrap_or_else(|| st(&e[0])) });
                } else if !e.is_empty() {
                    a.entrees.push(Ent { nom: st(&e[0]), genre: 's', a: 0, b: 0, tb: String::new() });
                }
            }
        } else if t == "couche" && f.len() >= 3 {
            let nom = st(&f[1]);
            let (neur, n): (Vec<String>, Option<i64>) = match &f[2] {
                V::L(l) => (l.iter().map(st).collect(), None),
                x => (vec![], Some(tr(nm(x)).max(1))),
            };
            nb_neur.push(n);
            let (mut act, mut mem, mut de) = ("lin".to_string(), false, None);
            for o in &f[3..] {
                if let V::L(o) = o {
                    if !o.is_empty() && st(&o[0]) == "de" { de = Some(o[1..].iter().map(st).collect()); }
                } else {
                    let s = st(o);
                    if s == "memoire" { mem = true } else if s == "lin" || s == "relu" || s == "dur" { act = s }
                }
            }
            a.couches.push(Couche { nom, neur, act, mem, de: vec![] });
            des.push(de);
        } else if t == "regle" {
            for o in &f[1..] {
                let o = items(o);
                if o.len() > 1 {
                    let v = tr(nm(&o[1])).max(0);
                    match st(&o[0]).as_str() { "taux" => a.taux = v as f64, "borne" => a.borne = v as f64, "init" => a.init = v, _ => {} }
                }
            }
        } else if t == "plafond" && f.len() > 1 {
            a.plafond = tr(nm(&f[1])).max(200) as usize;
        }
    }
    let mut prec = "entrees".to_string();
    let mut taille: HashMap<String, i64> = HashMap::new();
    taille.insert("entrees".into(), a.entrees.iter().map(|e| match e.genre { 's' => 1, 'c' => e.b.saturating_mul(2), _ => e.a }).fold(0i64, |s, x| s.saturating_add(x)));
    let mut tot: i64 = 0;
    for ic in 0..a.couches.len() {
        let de = match &des[ic] { Some(d) if !d.is_empty() => d.clone(), _ => vec![prec.clone()] };
        let r: Vec<String> = de.into_iter().filter(|d| d == "entrees" || a.couches[..ic].iter().any(|k| &k.nom == d)).collect();
        let n = nb_neur[ic].unwrap_or(a.couches[ic].neur.len() as i64);
        let s = r.iter().fold(1i64, |s, d| s.saturating_add(*taille.get(d).unwrap_or(&0)));
        tot = tot.saturating_add(n.saturating_mul(s.saturating_add(if a.couches[ic].mem { n } else { 0 })));
        taille.insert(a.couches[ic].nom.clone(), n);
        a.couches[ic].de = r;
        prec = a.couches[ic].nom.clone();
    }
    if let Some(b) = budget { if tot > b { a.couches.clear(); } }
    for (ic, c) in a.couches.iter_mut().enumerate() {
        if let Some(n) = nb_neur[ic] { c.neur = (0..n).map(|k| format!("{}{}", c.nom, k + 1)).collect(); }
    }
    Ok(a)
}

struct R { w: HashMap<String, HashMap<String, HashMap<String, f64>>>, p: BTreeMap<String, Vec<(String, Vec<f64>)>>, m: HashMap<String, Vec<f64>>, n: f64 }

fn lire_r(t: &V) -> R {
    let mut r = R { w: HashMap::new(), p: BTreeMap::new(), m: HashMap::new(), n: 0.0 };
    let fs = match t { V::T(s) => analyser(s).unwrap_or_default(), _ => vec![] };
    for f in &fs {
        let f = items(f);
        if f.len() < 2 { continue; }
        let (t, nom) = (st(&f[0]), st(&f[1]));
        if t == "w" && f.len() > 2 && est_liste(&f[2]) {
            let tete: Vec<String> = items(&f[2]).iter().map(st).collect();
            let mut lignes = HashMap::new();
            for l in &f[3..] {
                let l = items(l);
                if l.is_empty() { continue; }
                let o: HashMap<String, f64> = tete.iter().zip(l[1..].iter()).map(|(i, v)| (i.clone(), nm(v))).collect();
                lignes.insert(st(&l[0]), o);
            }
            r.w.insert(nom, lignes);
        } else if t == "p" {
            let rows = f[2..].iter().filter(|l| matches!(l, V::L(x) if x.len() > 1)).map(|l| { let l = items(l); (st(&l[0]), l[1..].iter().map(nm).collect()) }).collect();
            r.p.insert(nom, rows);
        } else if t == "m" {
            r.m.insert(nom, f[2..].iter().map(nm).collect());
        } else if t == "n" {
            r.n = nm(&f[1]);
        }
    }
    r
}

fn nb(v: f64) -> String { format!("{}", v as i64) }

struct Poids { tete: Vec<String>, w: HashMap<String, Vec<f64>> }

fn ecrire_r(a: &Archi, r: &R, w: &HashMap<String, Poids>) -> String {
    let mut out = vec![];
    for c in &a.couches {
        let p = &w[&c.nom];
        let mut s = format!("(w {} ({})", c.nom, p.tete.join(" "));
        for n in &c.neur {
            s.push_str(&format!(" ({}", n));
            for v in &p.w[n] { s.push(' '); s.push_str(&nb(*v)); }
            s.push(')');
        }
        s.push(')');
        out.push(s);
    }
    for (tb, rows) in &r.p {
        let mut s = format!("(p {}", tb);
        for (k, v) in rows {
            s.push_str(&format!(" ({}", k));
            for x in v { s.push(' '); s.push_str(&nb(*x)); }
            s.push(')');
        }
        s.push(')');
        out.push(s);
    }
    for c in &a.couches {
        if c.mem {
            let mut s = format!("(m {}", c.nom);
            for v in r.m.get(&c.nom).map(|v| v.as_slice()).unwrap_or(&[]) { s.push(' '); s.push_str(&nb(*v)); }
            s.push(')');
            out.push(s);
        }
    }
    out.push(format!("(n {})", nb(r.n)));
    out.join(" ")
}

fn valeur<'a>(x: &'a V, nom: &str) -> Option<&'a V> {
    for e in items(x) {
        let e = items(e);
        if e.len() > 1 && est_texte(&e[0]) && st(&e[0]) == nom { return Some(&e[1]); }
    }
    None
}

fn ligne<'a>(r: &'a R, tb: &str, cle: &str) -> Option<&'a (String, Vec<f64>)> { r.p.get(tb).and_then(|t| t.iter().find(|l| l.0 == cle)) }

/// → [(nom, valeur, (table, clé) ou rien)]
fn entrees(a: &Archi, r: &R, x: &V) -> Vec<(String, f64, Option<(String, String)>)> {
    let mut o = vec![];
    for e in &a.entrees {
        let v = valeur(x, &e.nom);
        match e.genre {
            's' => o.push((e.nom.clone(), bo(nmo(v).floor(), 1000.0), None)),
            'c' => {
                let p = nmo(v).floor();
                for h in 1..=e.b {
                    let k = (p * 96.0 * h as f64 / e.a as f64).floor();
                    o.push((format!("{}.c{}", e.nom, h), sin96(k + 24.0), None));
                    o.push((format!("{}.s{}", e.nom, h), sin96(k), None));
                }
            }
            _ => {
                let cle = match v { Some(t) if est_texte(t) => Some(cle_lieu(&st(t))), _ => None };
                let l = cle.as_ref().and_then(|c| ligne(r, &e.tb, c));
                for k in 0..e.a {
                    let val = match &cle {
                        None => 0.0,
                        Some(c) => match l { Some(l) if l.1.len() > 1 + k as usize => l.1[1 + k as usize], _ => hache(&format!("{}/{}/{}", e.tb, c, k), 50) },
                    };
                    o.push((format!("{}.{}", e.nom, k), val, cle.as_ref().map(|c| (e.tb.clone(), c.clone()))));
                }
            }
        }
    }
    o
}

fn poids(a: &Archi, r: &R) -> HashMap<String, Poids> {
    let mut w = HashMap::new();
    let vide = R { w: HashMap::new(), p: BTreeMap::new(), m: HashMap::new(), n: 0.0 };
    let noms_e: Vec<String> = entrees(a, &vide, &V::Rien).into_iter().map(|e| e.0).collect();
    for c in &a.couches {
        let mut tete = vec!["b".to_string()];
        for d in &c.de {
            if d == "entrees" { tete.extend(noms_e.iter().cloned()) } else if let Some(k) = a.couches.iter().find(|k| &k.nom == d) { tete.extend(k.neur.iter().cloned()) }
        }
        if c.mem { tete.extend(c.neur.iter().map(|n| format!("m:{}", n))); }
        let mut vu = std::collections::HashSet::new();
        tete.retain(|t| vu.insert(t.clone()));
        let stk = r.w.get(&c.nom);
        let mut ws = HashMap::new();
        for n in &c.neur {
            let deja = stk.and_then(|s| s.get(n));   // entrée nouvelle d'un neurone qui existait : 0 (GRANDIT.md)
            let row = tete.iter().map(|i| match deja {
                Some(s) => *s.get(i).unwrap_or(&0.0),
                None => hache(&format!("{}/{}/{}", c.nom, n, i), a.init),
            }).collect();
            ws.insert(n.clone(), row);
        }
        w.insert(c.nom.clone(), Poids { tete, w: ws });
    }
    w
}

fn act(a: &str, v: f64) -> f64 {
    match a { "relu" => v.max(0.0).min(100.0), "dur" => v.max(-100.0).min(100.0), _ => bo(v, 10000.0) }
}

type Avant = (Vec<(String, f64, Option<(String, String)>)>, HashMap<String, f64>, HashMap<String, Vec<f64>>);

fn avant(a: &Archi, r: &R, w: &HashMap<String, Poids>, x: &V) -> Avant {
    let ent = entrees(a, r, x);
    let mut vals: HashMap<String, f64> = HashMap::new();
    vals.insert("b".into(), 100.0);
    for e in &ent { vals.insert(e.0.clone(), e.1); }
    let mut xs = HashMap::new();
    for c in &a.couches {
        let m = r.m.get(&c.nom);
        for (k, n) in c.neur.iter().enumerate() { vals.insert(format!("m:{}", n), m.and_then(|m| m.get(k)).copied().unwrap_or(0.0)); }
        let p = &w[&c.nom];
        let xi: Vec<f64> = p.tete.iter().map(|i| *vals.get(i).unwrap_or(&0.0)).collect();
        for n in &c.neur {
            let z: f64 = p.w[n].iter().zip(&xi).map(|(w, v)| w * v).sum();
            vals.insert(n.clone(), act(&c.act, ((z + 500.0) / 1000.0).floor()));
        }
        xs.insert(c.nom.clone(), xi);
    }
    (ent, vals, xs)
}

pub fn pense(a: &[V]) -> Result<V, Rate> {
    if a.len() != 3 { return Err(Rate("mauvais nombre d'arguments")); }
    let ar = archi(&a[0], Some(50000 + 4 * match a.get(1) { Some(V::T(s)) => s.len() as i64, _ => 0 }))?;
    if ar.couches.is_empty() { return Ok(liste(vec![])); }
    let r = lire_r(&a[1]);
    let w = poids(&ar, &r);
    let (_, vals, _) = avant(&ar, &r, &w, &a[2]);
    Ok(liste(ar.couches.last().unwrap().neur.iter().map(|n| liste(vec![txt(n), V::N(vals[n])])).collect()))
}

fn plus_vieux(t: &[(String, Vec<f64>)]) -> usize {
    let mut m = 0;
    for i in 1..t.len() { if t[i].1[0] < t[m].1[0] { m = i; } }
    m
}

pub fn vit(a: &[V]) -> Result<V, Rate> {
    if a.len() < 3 || a.len() > 4 { return Err(Rate("mauvais nombre d'arguments")); }
    let ar = archi(&a[0], Some(50000 + 4 * match a.get(1) { Some(V::T(s)) => s.len() as i64, _ => 0 }))?;
    if ar.couches.is_empty() { return Ok(a[1].clone()); }
    let cibles = a.get(3).cloned().unwrap_or(V::Rien);
    let mut r = lire_r(&a[1]);
    let mut w = poids(&ar, &r);
    let (ent, vals, xs) = avant(&ar, &r, &w, &a[2]);
    let mut d: HashMap<String, f64> = HashMap::new();
    let mut din: HashMap<String, f64> = HashMap::new();
    for n in &ar.couches.last().unwrap().neur {
        let v = match valeur(&cibles, n) { Some(V::N(c)) => bo(c.floor() - vals[n], 10000.0), _ => 0.0 };
        d.insert(n.clone(), v);
    }
    let gate = |a: &str, v: f64| a == "lin" || (a == "relu" && v > 0.0 && v < 100.0) || (a == "dur" && v > -100.0 && v < 100.0);
    let nc = ar.couches.len();
    for j in (0..nc).rev() {
        let c = &ar.couches[j];
        for n in &c.neur {
            if j + 1 < nc { d.insert(n.clone(), bo(((din.get(n).copied().unwrap_or(0.0) + 500.0) / 1000.0).floor(), 10000.0)); }
            if !gate(&c.act, vals[n]) { d.insert(n.clone(), 0.0); }
        }
        let p = &w[&c.nom];
        for (k, i) in p.tete.iter().enumerate() {
            if i == "b" || i.starts_with("m:") { continue; }
            let s: f64 = c.neur.iter().map(|n| d[n] * p.w[n][k]).sum();
            *din.entry(i.clone()).or_insert(0.0) += s;
        }
    }
    for c in &ar.couches {
        let xi = &xs[&c.nom];
        let p = w.get_mut(&c.nom).unwrap();
        for n in &c.neur {
            let dn = d[n];
            if dn != 0.0 {
                let row = p.w.get_mut(n).unwrap();
                for k in 0..row.len() { row[k] = bo(row[k] + arr(dn * xi[k] * ar.taux, 1000000.0), ar.borne); }
            }
        }
    }
    r.n += 1.0;
    for c in &ar.couches { if c.mem { r.m.insert(c.nom.clone(), c.neur.iter().map(|n| vals[n]).collect()); } }
    for e in &ar.entrees {
        if e.genre != 'p' { continue; }
        let cle = ent.iter().find(|p| p.2.is_some() && p.0 == format!("{}.0", e.nom)).map(|p| p.2.clone().unwrap().1);
        let Some(cle) = cle else { continue };
        let n = r.n;
        let rows = r.p.entry(e.tb.clone()).or_default();
        let idx = match rows.iter().position(|l| l.0 == cle) {
            Some(i) => i,
            None => {
                let mut v = vec![0.0];
                for k in 0..e.a { v.push(hache(&format!("{}/{}/{}", e.tb, cle, k), 50)); }
                rows.push((cle.clone(), v));
                rows.len() - 1
            }
        };
        let l = &mut rows[idx].1;
        while (l.len() as i64) < 1 + e.a { let k = l.len() - 1; l.push(hache(&format!("{}/{}/{}", e.tb, cle, k), 50)); }
        l.truncate(1 + e.a as usize);
        for k in 0..e.a as usize {
            let g = ((din.get(&format!("{}.{}", e.nom, k)).copied().unwrap_or(0.0) + 500.0) / 1000.0).floor();
            l[1 + k] = bo(l[1 + k] + arr(g * ar.taux, 100000.0), 100.0);
        }
        l[0] = n;
    }
    let tbs: Vec<String> = r.p.keys().cloned().collect();
    for tb in tbs {
        let mx = ar.entrees.iter().filter(|e| e.genre == 'p' && e.tb == tb).map(|e| e.b).max().unwrap_or(0) as usize;
        let rows = r.p.get_mut(&tb).unwrap();
        while mx > 0 && rows.len() > mx { let i = plus_vieux(rows); rows.remove(i); }
        if rows.is_empty() { r.p.remove(&tb); }
    }
    let mut out = ecrire_r(&ar, &r, &w);
    while ar.plafond > 0 && out.len() > ar.plafond && !r.p.is_empty() {
        let mut best: Option<String> = None;
        for (t, rows) in &r.p {
            let v = rows[plus_vieux(rows)].1[0];
            if best.as_ref().map_or(true, |b| { let br = &r.p[b]; v < br[plus_vieux(br)].1[0] }) { best = Some(t.clone()); }
        }
        let b = best.unwrap();
        let rows = r.p.get_mut(&b).unwrap();
        let i = plus_vieux(rows);
        rows.remove(i);
        if rows.is_empty() { r.p.remove(&b); }
        out = ecrire_r(&ar, &r, &w);
    }
    Ok(if ar.plafond == 0 || out.len() <= ar.plafond { txt(&out) } else { a[1].clone() })
}

pub fn meilleur(a: &[V]) -> Result<V, Rate> {
    if a.len() != 1 { return Err(Rate("mauvais nombre d'arguments")); }
    let mut m: Option<&V> = None;
    for e in items(&a[0]).iter().take(super::tic::LISTE()) {
        if let V::L(p) = e {
            if p.len() > 1 && m.map_or(true, |m| nm(&p[1]) > nm(&items(m)[1])) { m = Some(e); }
        }
    }
    Ok(m.cloned().unwrap_or(V::Rien))
}
