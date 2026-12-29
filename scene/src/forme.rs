//! Fabriquer des formes : quelques volumes simples, plusieurs niveaux de détail, écrits en GLB (glTF 2.0) avec des extensions connues :
//! MSFT_lod (niveaux de détail), KHR_mesh_quantization (positions sur 16 bits), KHR_materials_emissive_strength.
use serde_json::{json, Value};

pub type V3 = [f32; 3];
fn plus(a: V3, b: V3) -> V3 { [a[0] + b[0], a[1] + b[1], a[2] + b[2]] }
fn moins(a: V3, b: V3) -> V3 { [a[0] - b[0], a[1] - b[1], a[2] - b[2]] }
fn fois(a: V3, k: f32) -> V3 { [a[0] * k, a[1] * k, a[2] * k] }
fn croix(a: V3, b: V3) -> V3 { [a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]] }
/// Un quaternion de longueur un.
pub fn droit(q: [f32; 4]) -> [f32; 4] { let n = q.iter().map(|x| x * x).sum::<f32>().sqrt(); if n < 1e-6 { [0.0, 0.0, 0.0, 1.0] } else { q.map(|x| x / n) } }
pub fn unite(a: V3) -> V3 { let n = (a[0] * a[0] + a[1] * a[1] + a[2] * a[2]).sqrt(); if n < 1e-9 { [0.0, 1.0, 0.0] } else { fois(a, 1.0 / n) } }

/// `image` : le nom d'une image de la scène (`Scene.images`), partagée par toutes les formes et posée en mètres (1 unité d'UV = 1 m). `lueur` : la lumière qu'elle donne elle-même.
#[derive(Clone)]
pub struct Matiere { pub nom: &'static str, pub metal: f32, pub rugueux: f32, pub lueur: V3, pub force: f32, pub image: Option<&'static str>, pub alpha: f32, /** Troué là où l'image est plus transparente que ça ; 0 = plein. */ pub coupe: f32, /** Vu des deux côtés. */ pub double: bool, /** Sans lumière ni ombre. */ pub nue: bool }
impl Matiere { pub fn new(nom: &'static str, metal: f32, rugueux: f32) -> Self { Self { nom, metal, rugueux, lueur: [0.0; 3], force: 1.0, image: None, alpha: 1.0, coupe: 0.0, double: false, nue: false } } pub fn lueur(mut self, c: V3, f: f32) -> Self { self.lueur = c; self.force = f; self } pub fn image(mut self, p: &'static str) -> Self { self.image = Some(p); self } pub fn alpha(mut self, a: f32) -> Self { self.alpha = a; self } }

#[derive(Clone, Default)]
pub struct Maille { pub p: Vec<V3>, pub n: Vec<V3>, pub uv: Vec<[f32; 2]>, pub c: Vec<[u8; 4]>, pub os: Vec<u8>, pub i: Vec<u32> }

/// Une couche de triangles par matière : c'est ce qu'on remplit. `couleur`, `matiere` et `os` valent pour tout ce qui suit.
#[derive(Clone, Default)]
pub struct Dessin { pub mailles: Vec<Maille>, pub couleur: [u8; 3], pub matiere: usize, pub os: u8, pub decalage: V3, pub tour: f32 }
impl Dessin {
    pub fn new() -> Self { Self { couleur: [255; 3], ..Default::default() } }
    pub fn teinte(&mut self, c: u32) -> &mut Self { self.couleur = [(c >> 16) as u8, (c >> 8) as u8, c as u8]; self }
    pub fn en(&mut self, m: usize) -> &mut Self { self.matiere = m; self }
    pub fn a(&mut self, p: V3) -> &mut Self { self.decalage = p; self }
    fn m(&mut self) -> &mut Maille { while self.mailles.len() <= self.matiere { self.mailles.push(Maille::default()); } let k = self.matiere; &mut self.mailles[k] }
    pub fn point(&mut self, p: V3, n: V3, uv: [f32; 2]) -> u32 {
        let (s, o) = self.tour.sin_cos(); let t = |v: V3| [v[0] * o + v[2] * s, v[1], -v[0] * s + v[2] * o]; let (p, n) = (plus(t(p), self.decalage), t(n)); let (c, os) = (self.couleur, self.os);
        let m = self.m(); m.p.push(p); m.n.push(n); m.uv.push(uv); m.c.push([c[0], c[1], c[2], 255]); m.os.push(os); m.p.len() as u32 - 1
    }
    pub fn face(&mut self, q: [V3; 4], n: V3) {
        let axe = if n[1].abs() > 0.7 { 1 } else if n[0].abs() > n[2].abs() { 0 } else { 2 };
        let uv = |p: V3| match axe { 1 => [p[0], p[2]], 0 => [p[2], p[1]], _ => [p[0], p[1]] };
        let i: Vec<u32> = q.iter().map(|p| self.point(*p, n, uv(*p))).collect();
        let v = croix(moins(q[1], q[0]), moins(q[2], q[0])); let bon = v[0] * n[0] + v[1] * n[1] + v[2] * n[2] >= 0.0;
        let m = self.m(); if bon { m.i.extend([i[0], i[1], i[2], i[0], i[2], i[3]]) } else { m.i.extend([i[0], i[2], i[1], i[0], i[3], i[2]]) }
    }
    /// Un carreau dont on dit soi-même les coordonnées d'image : quatre coins dans l'ordre, vus du côté de `n`.
    pub fn carreau(&mut self, q: [V3; 4], n: V3, uv: [[f32; 2]; 4]) -> &mut Self {
        let i: Vec<u32> = (0..4).map(|k| self.point(q[k], n, uv[k])).collect(); let v = croix(moins(q[1], q[0]), moins(q[2], q[0])); let bon = v[0] * n[0] + v[1] * n[1] + v[2] * n[2] >= 0.0;
        let m = self.m(); if bon { m.i.extend([i[0], i[1], i[2], i[0], i[2], i[3]]) } else { m.i.extend([i[0], i[2], i[1], i[0], i[3], i[2]]) } self
    }
    /// Une boîte ; `b` : ses arêtes adoucies (0 = vives).
    pub fn boite(&mut self, a: V3, z: V3, b: f32) -> &mut Self {
        let (a, z) = ([a[0].min(z[0]), a[1].min(z[1]), a[2].min(z[2])], [a[0].max(z[0]), a[1].max(z[1]), a[2].max(z[2])]);
        let b = b.min((z[0] - a[0]).min(z[1] - a[1]).min(z[2] - a[2]) * 0.45);
        for x in 0..3 { let (u, w) = ((x + 1) % 3, (x + 2) % 3); for s in 0..2 {
            let mut n = [0.0; 3]; n[x] = if s == 0 { -1.0 } else { 1.0 }; let bord = if s == 0 { a[x] } else { z[x] };
            let q = [(0, 0), (1, 0), (1, 1), (0, 1)].map(|(i, j)| { let mut p = [0.0; 3]; p[x] = bord; p[u] = if i == 0 { a[u] + b } else { z[u] - b }; p[w] = if j == 0 { a[w] + b } else { z[w] - b }; p }); self.face(q, n);
            // l'arête entre cette face et la suivante
            if b > 0.0 { for t in 0..2 { let mut m = [0.0; 3]; m[x] = n[x]; m[u] = if t == 0 { -1.0 } else { 1.0 }; let bu = if t == 0 { a[u] } else { z[u] }; let dx = n[x] * b; let du = m[u] * b;
                let mut q = [[0.0; 3]; 4]; for (k, (e, f)) in [(0, 0), (1, 0), (1, 1), (0, 1)].iter().enumerate() { q[k][x] = if *e == 0 { bord } else { bord - dx }; q[k][u] = if *e == 0 { bu - du } else { bu }; q[k][w] = if *f == 0 { a[w] + b } else { z[w] - b }; } self.face(q, unite(m)); } }
        } }
        if b > 0.0 { for k in 0..8 { let s = [k & 1, k >> 1 & 1, k >> 2 & 1].map(|x| x as f32 * 2.0 - 1.0); let c: V3 = std::array::from_fn(|i| if s[i] < 0.0 { a[i] } else { z[i] }); let n = unite(s);
            let i: Vec<u32> = (0..3).map(|j| { let mut p = c; for l in 0..3 { if l != j { p[l] -= s[l] * b; } } self.point(p, n, [0.0, 0.0]) }).collect(); let m = self.m(); if s[0] * s[1] * s[2] > 0.0 { m.i.extend([i[0], i[1], i[2]]) } else { m.i.extend([i[0], i[2], i[1]]) } } }
        self
    }
    /// Un profil (rayon, hauteur) tourné autour d'un axe (0 x, 1 y, 2 z) passant par `o`. Un angle vif du profil reste vif.
    pub fn tourne(&mut self, o: V3, axe: usize, profil: &[(f32, f32)], n: usize) -> &mut Self {
        let v = |r: f32, h: f32, t: f32| { let (s, c) = t.sin_cos(); let mut p = [0.0; 3]; p[axe] = h; p[(axe + 1) % 3] = c * r; p[(axe + 2) % 3] = s * r; p };
        let normale = |k: usize| { let ((r0, h0), (r1, h1)) = (profil[k], profil[k + 1]); let (a, b) = (h1 - h0, r0 - r1); let l = (a * a + b * b).sqrt().max(1e-9); (a / l, b / l) };
        for k in 0..profil.len() - 1 { let ((r0, h0), (r1, h1)) = (profil[k], profil[k + 1]); if (r0 - r1).abs() + (h0 - h1).abs() < 1e-7 { continue; } let m = normale(k);
            let doux = |a: (f32, f32), b: Option<(f32, f32)>| match b { Some(b) if a.0 * b.0 + a.1 * b.1 > 0.6 => (a.0 + b.0, a.1 + b.1), _ => a };
            let (n0, n1) = (doux(m, if k > 0 { Some(normale(k - 1)) } else { None }), doux(m, if k + 2 < profil.len() { Some(normale(k + 1)) } else { None }));
            let mut l = vec![]; for i in 0..=n { let t = i as f32 / n as f32 * std::f32::consts::TAU; for ((r, h), q) in [((r0, h0), n0), ((r1, h1), n1)] { l.push(self.point(plus(v(r, h, t), o), unite(v(q.0, q.1, t)), [t * r.max(0.2), h])); } }
            let ma = self.m(); for i in 0..n { let j = i * 2; ma.i.extend([l[j], l[j + 2], l[j + 1], l[j + 1], l[j + 2], l[j + 3]]); } }
        self
    }
    pub fn cylindre(&mut self, o: V3, axe: usize, r: f32, h: f32, n: usize) -> &mut Self { let b = (r.min(h) * 0.12).min(0.05); self.tourne(o, axe, &[(0.0, 0.0), (r - b, 0.0), (r, b), (r, h - b), (r - b, h), (0.0, h)], n) }
    pub fn boule(&mut self, o: V3, r: f32, n: usize) -> &mut Self { let m = (n / 2).max(3); let p: Vec<_> = (0..=m).map(|i| { let t = (i as f32 / m as f32 - 0.5) * std::f32::consts::PI; (t.cos() * r, t.sin() * r) }).collect(); self.tourne(o, 1, &p, n) }
    /// Un tuyau rond qui suit des points, coudes adoucis.
    pub fn tuyau(&mut self, pts: &[V3], r: f32, n: usize, coude: usize) -> &mut Self {
        let mut l: Vec<V3> = vec![pts[0]];
        for k in 1..pts.len() - 1 { let (a, b, c) = (pts[k - 1], pts[k], pts[k + 1]); let (u, w) = (unite(moins(a, b)), unite(moins(c, b))); let d = r * 2.2; let (p, q) = (plus(b, fois(u, d)), plus(b, fois(w, d))); for i in 0..=coude { let t = i as f32 / coude as f32; l.push(plus(plus(fois(p, (1.0 - t) * (1.0 - t)), fois(b, 2.0 * t * (1.0 - t))), fois(q, t * t))); } }
        l.push(*pts.last().unwrap()); let mut cote = [0.0; 3]; let mut rangs = vec![]; let mut loin = 0.0;
        for i in 0..l.len() { let d = unite(moins(l[(i + 1).min(l.len() - 1)], l[i.saturating_sub(1)])); let base = if i == 0 { if d[1].abs() > 0.9 { [1.0, 0.0, 0.0] } else { [0.0, 1.0, 0.0] } } else { cote }; let u = unite(croix(croix(d, base), d)); cote = u; let w = croix(d, u); if i > 0 { let v = moins(l[i], l[i - 1]); loin += (v[0] * v[0] + v[1] * v[1] + v[2] * v[2]).sqrt(); }
            rangs.push((0..=n).map(|k| { let (s, c) = (k as f32 / n as f32 * std::f32::consts::TAU).sin_cos(); let m = plus(fois(u, c), fois(w, s)); self.point(plus(l[i], fois(m, r)), m, [k as f32 / n as f32 * r * 6.28, loin]) }).collect::<Vec<_>>()); }
        let m = self.m(); for a in rangs.windows(2) { for k in 0..n { m.i.extend([a[0][k], a[0][k + 1], a[1][k], a[1][k], a[0][k + 1], a[1][k + 1]]); } } self
    }
    /// Un relief : `f(x, z)` donne la hauteur et la couleur.
    pub fn relief(&mut self, taille: f32, n: usize, f: &dyn Fn(f32, f32) -> (f32, u32)) -> &mut Self {
        // les carreaux grandissent en s'éloignant
        let pos = |i: usize| { let t = i as f32 / n as f32 * 2.0 - 1.0; t.signum() * t.abs().powf(1.8) * taille }; let mut l = vec![];
        for j in 0..=n { for i in 0..=n { let (x, z) = (pos(i), pos(j)); let (h, c) = f(x, z); let e = 0.5; let nn = unite([(f(x - e, z).0 - f(x + e, z).0), 2.0 * e, (f(x, z - e).0 - f(x, z + e).0)]); self.teinte(c); l.push(self.point([x, h, z], nn, [x, z])); } }
        let m = self.m(); for j in 0..n { for i in 0..n { let a = j * (n + 1) + i; m.i.extend([l[a], l[a + n + 1], l[a + 1], l[a + 1], l[a + n + 1], l[a + n + 2]]); } } self
    }
}

/// Un os : son parent et sa place par rapport à lui. Une animation : pour chaque os qui bouge, des instants et des rotations (x, y, z en radians) ou des places.
#[derive(Clone)] pub struct Os { pub nom: &'static str, pub parent: Option<usize>, pub p: V3 }
#[derive(Clone)] pub struct Piste { pub os: usize, pub place: bool, pub t: Vec<f32>, pub v: Vec<V3> }
#[derive(Clone)] pub struct Animation { pub nom: &'static str, pub pistes: Vec<Piste> }
#[derive(Clone, Default)]
pub struct Forme { pub matieres: Vec<Matiere>, /** Du plus fin au plus simple. */ pub niveaux: Vec<Dessin>, pub os: Vec<Os>, pub animations: Vec<Animation>, /** Un GLB déjà écrit (voir `batiment`), le même pour tous ; `niveaux` n'a alors que sa boîte. */ pub brute: Option<Vec<u8>> }

/// glTF veut les couleurs des sommets en lumière, pas en sRGB : 16 bits, sinon les tons sombres se perdent.
fn lineaire(c: u8) -> f32 { let c = c as f32 / 255.0; if c <= 0.04045 { c / 12.92 } else { ((c + 0.055) / 1.055).powf(2.4) } }
fn quat(r: V3) -> [f32; 4] { let [(a, b), (c, d), (e, f)] = r.map(|x| (x / 2.0).sin_cos()); let m = |p: [f32; 4], q: [f32; 4]| [p[3] * q[0] + p[0] * q[3] + p[1] * q[2] - p[2] * q[1], p[3] * q[1] - p[0] * q[2] + p[1] * q[3] + p[2] * q[0], p[3] * q[2] + p[0] * q[1] - p[1] * q[0] + p[2] * q[3], p[3] * q[3] - p[0] * q[0] - p[1] * q[1] - p[2] * q[2]]; m(m([0.0, c, 0.0, d], [a, 0.0, 0.0, b]), [0.0, 0.0, e, f]) }

impl Forme {
    pub fn new(matieres: Vec<Matiere>, f: impl Fn(&mut Dessin, usize)) -> Self { Self { matieres, niveaux: (0..3).map(|n| { let mut d = Dessin::new(); f(&mut d, n); d }).collect(), ..Default::default() } }
    pub fn triangles(&self) -> Vec<usize> { self.niveaux.iter().map(|d| d.mailles.iter().map(|m| m.i.len() / 3).sum()).collect() }
    /// La boîte de la forme.
    pub fn boite(&self) -> [V3; 2] { let mut b = [[f32::MAX; 3], [f32::MIN; 3]]; for d in &self.niveaux { for p in d.mailles.iter().flat_map(|m| &m.p) { for i in 0..3 { b[0][i] = b[0][i].min(p[i]); b[1][i] = b[1][i].max(p[i]); } } } b }
    /// `depuis` : le premier niveau gardé (un appareil modeste ne reçoit que les simples). `images` : avec ou sans.
    pub fn glb(&self, depuis: usize, images: bool) -> Vec<u8> {
        if let Some(b) = &self.brute { return b.clone(); }
        let mut bin: Vec<u8> = vec![]; let (mut vues, mut acc) = (vec![], vec![]);
        fn vue(bin: &mut Vec<u8>, vues: &mut Vec<Value>, d: &[u8], pas: usize, cible: u32) -> usize { while bin.len() % 4 != 0 { bin.push(0); } let mut v = json!({"buffer": 0, "byteOffset": bin.len(), "byteLength": d.len()}); if pas > 0 { v["byteStride"] = json!(pas); } if cible > 0 { v["target"] = json!(cible); } bin.extend(d); vues.push(v); vues.len() - 1 }
        let depuis = depuis.min(self.niveaux.len() - 1); let garde = &self.niveaux[depuis..]; let sq = !self.os.is_empty();
        let [a, z] = self.boite(); let mi = fois(plus(a, z), 0.5); let k = (0..3).map(|i| (z[i] - a[i]) / 2.0).fold(1e-6, f32::max);
        let (mut mailles, mut noeuds) = (vec![], vec![]);
        let utiles: Vec<usize> = (0..self.matieres.len()).filter(|i| garde.iter().any(|d| d.mailles.get(*i).is_some_and(|m| !m.i.is_empty()))).collect();
        for d in garde {
            let mut prims = vec![];
            for (im, m) in d.mailles.iter().enumerate() { if m.i.is_empty() { continue; } let n = m.p.len(); let mut at = json!({});
                let mut b = vec![];
                if sq { for p in &m.p { for x in p { b.extend(x.to_le_bytes()); } } let v = vue(&mut bin, &mut vues, &b, 12, 34962); let (mut lo, mut hi) = ([f32::MAX; 3], [f32::MIN; 3]); for p in &m.p { for i in 0..3 { lo[i] = lo[i].min(p[i]); hi[i] = hi[i].max(p[i]); } } acc.push(json!({"bufferView": v, "componentType": 5126, "count": n, "type": "VEC3", "min": lo, "max": hi})); }
                else { let (mut lo, mut hi) = ([i16::MAX; 3], [i16::MIN; 3]); for p in &m.p { for i in 0..3 { let q = ((p[i] - mi[i]) / k * 32767.0).round().clamp(-32767.0, 32767.0) as i16; lo[i] = lo[i].min(q); hi[i] = hi[i].max(q); b.extend(q.to_le_bytes()); } b.extend([0, 0]); } let v = vue(&mut bin, &mut vues, &b, 8, 34962); acc.push(json!({"bufferView": v, "componentType": 5122, "normalized": true, "count": n, "type": "VEC3", "min": lo, "max": hi})); }
                at["POSITION"] = json!(acc.len() - 1);
                let b: Vec<u8> = m.n.iter().flat_map(|v| { let u = unite(*v); [(u[0] * 127.0).round() as i8 as u8, (u[1] * 127.0).round() as i8 as u8, (u[2] * 127.0).round() as i8 as u8, 0] }).collect(); let v = vue(&mut bin, &mut vues, &b, 4, 34962); acc.push(json!({"bufferView": v, "componentType": 5120, "normalized": true, "count": n, "type": "VEC3"})); at["NORMAL"] = json!(acc.len() - 1);
                let b: Vec<u8> = m.c.iter().flatten().flat_map(|x| ((lineaire(*x) * 65535.0).round() as u16).to_le_bytes()).collect(); let v = vue(&mut bin, &mut vues, &b, 8, 34962); acc.push(json!({"bufferView": v, "componentType": 5123, "normalized": true, "count": n, "type": "VEC4"})); at["COLOR_0"] = json!(acc.len() - 1);
                if images && self.matieres[im].image.is_some() { let b: Vec<u8> = m.uv.iter().flatten().flat_map(|x| x.to_le_bytes()).collect(); let v = vue(&mut bin, &mut vues, &b, 8, 34962); acc.push(json!({"bufferView": v, "componentType": 5126, "count": n, "type": "VEC2"})); at["TEXCOORD_0"] = json!(acc.len() - 1); }
                if sq { let b: Vec<u8> = m.os.iter().flat_map(|o| [*o, 0, 0, 0]).collect(); let v = vue(&mut bin, &mut vues, &b, 4, 34962); acc.push(json!({"bufferView": v, "componentType": 5121, "count": n, "type": "VEC4"})); at["JOINTS_0"] = json!(acc.len() - 1); let b: Vec<u8> = (0..n).flat_map(|_| [255u8, 0, 0, 0]).collect(); let v = vue(&mut bin, &mut vues, &b, 4, 34962); acc.push(json!({"bufferView": v, "componentType": 5121, "normalized": true, "count": n, "type": "VEC4"})); at["WEIGHTS_0"] = json!(acc.len() - 1); }
                let court = n < 65536; let b: Vec<u8> = if court { m.i.iter().flat_map(|x| (*x as u16).to_le_bytes()).collect() } else { m.i.iter().flat_map(|x| x.to_le_bytes()).collect() }; let v = vue(&mut bin, &mut vues, &b, 0, 34963); acc.push(json!({"bufferView": v, "componentType": if court { 5123 } else { 5125 }, "count": m.i.len(), "type": "SCALAR"}));
                prims.push(json!({"attributes": at, "indices": acc.len() - 1, "material": utiles.iter().position(|x| *x == im)}));
            }
            let mut nd = json!({"mesh": mailles.len()}); if sq { nd["skin"] = json!(0); } else { nd["translation"] = json!(mi); nd["scale"] = json!([k, k, k]); } noeuds.push(nd); mailles.push(json!({"primitives": prims}));
        }
        if garde.len() > 1 { noeuds[0]["extensions"] = json!({"MSFT_lod": {"ids": (1..garde.len()).collect::<Vec<_>>()}}); noeuds[0]["extras"] = json!({"MSFT_screencoverage": if garde.len() == 3 { json!([0.16, 0.035, 0.0]) } else { json!([0.05, 0.0]) }}); }
        let mut racines = vec![0]; let mut o = json!({"asset": {"version": "2.0", "generator": "nexus-scene"}, "scene": 0, "extensionsUsed": ["MSFT_lod", "KHR_mesh_quantization", "KHR_materials_emissive_strength", "KHR_materials_unlit"], "extensionsRequired": ["KHR_mesh_quantization"]});
        if sq {
            let base = noeuds.len(); let mut monde: Vec<V3> = vec![];
            for (i, os) in self.os.iter().enumerate() { monde.push(os.parent.map_or(os.p, |p| plus(monde[p], os.p))); let enfants: Vec<_> = self.os.iter().enumerate().filter(|(_, x)| x.parent == Some(i)).map(|(j, _)| base + j).collect(); let mut n = json!({"name": os.nom, "translation": os.p}); if !enfants.is_empty() { n["children"] = json!(enfants); } noeuds.push(n); if os.parent.is_none() { racines.push(base + i); } }
            let b: Vec<u8> = monde.iter().flat_map(|p| [1.0, 0.0, 0.0, 0.0, 0.0, 1.0, 0.0, 0.0, 0.0, 0.0, 1.0, 0.0, -p[0], -p[1], -p[2], 1.0f32]).flat_map(|x| x.to_le_bytes()).collect(); let v = vue(&mut bin, &mut vues, &b, 0, 0); acc.push(json!({"bufferView": v, "componentType": 5126, "count": self.os.len(), "type": "MAT4"}));
            o["skins"] = json!([{"joints": (0..self.os.len()).map(|i| base + i).collect::<Vec<_>>(), "inverseBindMatrices": acc.len() - 1}]);
            let mut an = vec![]; for x in &self.animations { let (mut ca, mut sa) = (vec![], vec![]); for p in &x.pistes {
                let b: Vec<u8> = p.t.iter().flat_map(|x| x.to_le_bytes()).collect(); let v = vue(&mut bin, &mut vues, &b, 0, 0); acc.push(json!({"bufferView": v, "componentType": 5126, "count": p.t.len(), "type": "SCALAR", "min": [p.t[0]], "max": [p.t.last()]})); let e = acc.len() - 1;
                let b: Vec<u8> = if p.place { p.v.iter().flat_map(|v| plus(*v, self.os[p.os].p)).flat_map(|x| x.to_le_bytes()).collect() } else { p.v.iter().flat_map(|v| quat(*v)).flat_map(|x| x.to_le_bytes()).collect() }; let v = vue(&mut bin, &mut vues, &b, 0, 0); acc.push(json!({"bufferView": v, "componentType": 5126, "count": p.v.len(), "type": if p.place { "VEC3" } else { "VEC4" }}));
                ca.push(json!({"sampler": sa.len(), "target": {"node": base + p.os, "path": if p.place { "translation" } else { "rotation" }}})); sa.push(json!({"input": e, "output": acc.len() - 1, "interpolation": "LINEAR"})); } an.push(json!({"name": x.nom, "channels": ca, "samplers": sa})); }
            if !an.is_empty() { o["animations"] = json!(an); }
        }
        let (mut mats, mut imgs, mut texs) = (vec![], vec![], vec![]);
        for m in utiles.iter().map(|i| &self.matieres[*i]) { let mut x = json!({"name": m.nom, "pbrMetallicRoughness": {"metallicFactor": m.metal, "roughnessFactor": m.rugueux, "baseColorFactor": [1.0, 1.0, 1.0, m.alpha]}}); if m.alpha < 1.0 { x["alphaMode"] = json!("BLEND"); } else if m.coupe > 0.0 && images { x["alphaMode"] = json!("MASK"); x["alphaCutoff"] = json!(m.coupe); } if m.double { x["doubleSided"] = json!(true); }
            if m.lueur != [0.0; 3] { x["emissiveFactor"] = json!(m.lueur); x["extensions"] = json!({"KHR_materials_emissive_strength": {"emissiveStrength": m.force}}); } if m.nue { x["extensions"]["KHR_materials_unlit"] = json!({}); }
            if let (true, Some(p)) = (images, m.image) { let u = json!({"uri": format!("scene:{p}")}); let k = imgs.iter().position(|x| *x == u).unwrap_or_else(|| { imgs.push(u); texs.push(json!({"source": imgs.len() - 1})); imgs.len() - 1 }); x["pbrMetallicRoughness"]["baseColorTexture"] = json!({"index": k}); } mats.push(x); }
        o["materials"] = json!(mats); if !imgs.is_empty() { o["images"] = json!(imgs); o["textures"] = json!(texs); }
        while bin.len() % 4 != 0 { bin.push(0); }
        o["scenes"] = json!([{"nodes": racines}]); o["nodes"] = json!(noeuds); o["meshes"] = json!(mailles); o["accessors"] = json!(acc); o["bufferViews"] = json!(vues); o["buffers"] = json!([{"byteLength": bin.len()}]);
        let mut j = o.to_string().into_bytes(); while j.len() % 4 != 0 { j.push(b' '); }
        let mut r = vec![]; r.extend(b"glTF"); r.extend(2u32.to_le_bytes()); r.extend((28 + j.len() as u32 + bin.len() as u32).to_le_bytes()); r.extend((j.len() as u32).to_le_bytes()); r.extend(b"JSON"); r.extend(&j); r.extend((bin.len() as u32).to_le_bytes()); r.extend(b"BIN\0"); r.extend(&bin); r
    }
}

/// Une image carrée, écrite en PNG.
pub fn image(n: u32, f: impl Fn(u32, u32) -> [u8; 3]) -> Vec<u8> { let mut o = vec![]; { let mut e = png::Encoder::new(&mut o, n, n); e.set_color(png::ColorType::Rgb); e.set_depth(png::BitDepth::Eight); e.set_compression(png::Compression::Best); let d: Vec<u8> = (0..n * n).flat_map(|i| f(i % n, i / n)).collect(); e.write_header().unwrap().write_image_data(&d).unwrap(); } o }
/// Un hasard doux qui se répète tous les `p` carreaux : -1 à 1.
pub fn bruit(x: f32, y: f32, p: i32) -> f32 {
    let h = |i: i32, j: i32| { let (i, j) = if p > 0 { (i.rem_euclid(p), j.rem_euclid(p)) } else { (i, j) }; let mut n = (i.wrapping_mul(374761393)).wrapping_add(j.wrapping_mul(668265263)) as u32; n = (n ^ n >> 13).wrapping_mul(1274126177); (n ^ n >> 16) as f32 / u32::MAX as f32 * 2.0 - 1.0 };
    let (i, j) = (x.floor(), y.floor()); let s = |t: f32| t * t * (3.0 - 2.0 * t); let (u, v) = (s(x - i), s(y - j)); let (i, j) = (i as i32, j as i32); let l = |a: f32, b: f32, t: f32| a + (b - a) * t; l(l(h(i, j), h(i + 1, j), u), l(h(i, j + 1), h(i + 1, j + 1), u), v)
}

#[cfg(test)]
mod essais {
    use super::*;
    /// Tous les triangles regardent dehors.
    #[test] fn a_l_endroit() {
        let mut d = Dessin::new(); d.boite([0.0; 3], [1.0, 2.0, 3.0], 0.1); d.en(1).cylindre([0.0; 3], 0, 1.0, 2.0, 12); d.en(2).cylindre([0.0; 3], 1, 1.0, 2.0, 12); d.en(3).boule([0.0; 3], 1.0, 12); d.en(4).tuyau(&[[0.0; 3], [0.0, 3.0, 0.0], [4.0, 3.0, 0.0]], 0.3, 8, 4); d.en(5).relief(10.0, 8, &|x, _| (x * 0.1, 0xffffff)); d.en(6).boite([0.0; 3], [1.0; 3], 0.0);
        for (k, m) in d.mailles.iter().enumerate() { let mut faux = 0; for t in m.i.chunks(3) { let [a, b, c] = [t[0], t[1], t[2]].map(|i| i as usize); let g = croix(moins(m.p[b], m.p[a]), moins(m.p[c], m.p[a])); let n = plus(plus(m.n[a], m.n[b]), m.n[c]); if g[0] * n[0] + g[1] * n[1] + g[2] * n[2] < -1e-6 { faux += 1; } } assert_eq!(faux, 0, "forme {k} : {faux} triangles à l'envers sur {}", m.i.len() / 3); }
    }
}
