//! Le cœur du nexus (pont/) vu de Godot. Aucune idée ici, seulement des traductions : les listes du cœur deviennent des tableaux de Godot, et l'inverse.
//! Ce qui sait ce qu'est un nœud, un squelette ou un joueur est en GDScript, à côté (addons/nexus), lisible et modifiable. docs/MOTEURS.md dit ce que toute couche de moteur doit fournir.
//! Deux différences de Godot, réglées ici : une face se voit du côté où ses points tournent comme une montre (l'inverse du glTF), et `lacet` va dans l'autre sens que rotation.y.
use godot::{classes::Image, prelude::*};
use nexus_pont::{self as nx, vivant as vi};
use std::{ffi::{CStr, CString}, os::raw::c_char, ptr};

struct Extension; #[gdextension(entry_symbol = nexus_godot)] unsafe impl ExtensionLibrary for Extension {}
fn c(s: &GString) -> CString { CString::new(s.to_string().replace('\0', "")).unwrap() }
fn g(p: *const c_char) -> GString { if p.is_null() { GString::new() } else { GString::from(unsafe { CStr::from_ptr(p) }.to_string_lossy().as_ref()) } }
fn l<'a, T>(p: *const T, n: u32) -> &'a [T] { if p.is_null() || n == 0 { &[] } else { unsafe { std::slice::from_raw_parts(p, n as usize) } } }
fn v3(p: [f32; 3]) -> Vector3 { Vector3::new(p[0], p[1], p[2]) }
fn a3(p: Vector3) -> [f32; 3] { [p.x, p.y, p.z] }
fn d3(p: Vector3) -> [f64; 3] { [p.x as f64, p.y as f64, p.z as f64] }
fn lignes(t: Transform3D) -> [f32; 12] { let (b, o) = (t.basis.rows, t.origin); [b[0].x, b[0].y, b[0].z, o.x, b[1].x, b[1].y, b[1].z, o.y, b[2].x, b[2].y, b[2].z, o.z] }
fn rgb(c: [f32; 3]) -> Color { Color::from_rgb(c[0], c[1], c[2]) }

/// Notre place dans le multivers : la clé, la liaison, les invitations, les univers ouverts. Un seul par jeu.
#[derive(GodotClass)] #[class(init, base = RefCounted)] struct NexusCoeur { m: Option<*mut nx::Monde> }
#[godot_api] impl NexusCoeur {
    /// `dossier` : à nous seuls. `options` : JSON {"salon", "seul"}.
    #[func] fn ouvrir(&mut self, dossier: GString, options: GString) -> bool { if self.m.is_none() { let m = nx::nx_monde_ouvrir(c(&dossier).as_ptr(), c(&options).as_ptr()); if !m.is_null() { self.m = Some(m); } } self.m.is_some() }
    /// JSON : {cle, pret, avis, univers: [{cle, nom, entree, portes}]}.
    #[func] fn univers(&self) -> GString { self.m.map_or(GString::new(), |m| g(nx::nx_monde_univers(m))) }
    #[func] fn inviter(&self, code: GString) { if let Some(m) = self.m { nx::nx_monde_inviter(m, c(&code).as_ptr()); } }
}
impl Drop for NexusCoeur { fn drop(&mut self) { if let Some(m) = self.m.take() { nx::nx_monde_fermer(m); } } }

/// Notre partie, ouverte aux autres pendant qu'elle tourne.
#[derive(GodotClass)] #[class(init, base = RefCounted)] struct NexusVivant { v: Option<*mut vi::Vivant>, _garde: Option<Gd<NexusCoeur>> }
#[godot_api] impl NexusVivant {
    #[func] fn creer(&mut self, coeur: Gd<NexusCoeur>, options: GString) -> bool { let Some(m) = coeur.bind().m else { return false }; let v = vi::nx_vivant_creer(m, c(&options).as_ptr()); if v.is_null() { return false; } self.v = Some(v); self._garde = Some(coeur); true }
    #[func] fn image(&self, i: Gd<Image>) -> i32 { let Some(v) = self.v else { return -1 }; let d = i.get_data(); let (l, h) = (i.get_width().max(0) as u32, i.get_height().max(0) as u32); let n = l as usize * h as usize * 4; if n == 0 || d.len() < n { return -1; } vi::nx_vivant_image(v, l, h, d.as_slice().as_ptr()) }
    /// `parts` : début, nombre, matière. `matieres` : quatorze nombres chacune (couleur 4, lueur 3, métal, rugueux, seuil, image, fondu, double, nu). `os` : parent, place 3, sens 4, taille 3, et l'inverse (12) : 23 nombres. `liens`, `poids` : quatre par point.
    #[func] fn forme(&self, p: PackedVector3Array, n: PackedVector3Array, uv: PackedVector2Array, couleurs: PackedColorArray, indices: PackedInt32Array, parts: PackedInt32Array, matieres: PackedFloat32Array, os: PackedFloat32Array, liens: PackedInt32Array, poids: PackedFloat32Array) -> i32 {
        let Some(v) = self.v else { return -1 }; let nb = p.len(); let (n, uv, couleurs) = (n.as_slice(), uv.as_slice(), couleurs.as_slice());
        let s: Vec<nexus_scene::lecture::Sommet> = p.as_slice().iter().enumerate().map(|(i, p)| nexus_scene::lecture::Sommet { p: a3(*p), n: n.get(i).map_or([0.0, 1.0, 0.0], |n| a3(*n)), uv: uv.get(i).map_or([0.0; 2], |u| [u.x, u.y]), c: couleurs.get(i).map_or([1.0; 4], |c| [c.r, c.g, c.b, c.a]), cases: [0.0; 4] }).collect();
        let ix: Vec<u32> = indices.as_slice().chunks_exact(3).flat_map(|t| [t[0] as u32, t[2] as u32, t[1] as u32]).collect(); let pa: Vec<vi::CPart> = parts.as_slice().chunks_exact(3).map(|x| vi::CPart { debut: x[0] as u32, n: x[1] as u32, matiere: x[2] as u32 }).collect();
        let m: Vec<vi::CMatiere> = matieres.as_slice().chunks_exact(14).map(|x| vi::CMatiere { couleur: [x[0], x[1], x[2], x[3]], lueur: [x[4], x[5], x[6]], metal: x[7], rugueux: x[8], seuil: x[9], image: x[10] as i32, fondu: (x[11] > 0.5) as u8, double_face: (x[12] > 0.5) as u8, nu: (x[13] > 0.5) as u8, rien: 0 }).collect();
        let o: Vec<vi::COs> = os.as_slice().chunks_exact(23).map(|x| vi::COs { parent: x[0] as i32, p: x[1..4].try_into().unwrap(), q: x[4..8].try_into().unwrap(), e: x[8..11].try_into().unwrap(), inverse: x[11..23].try_into().unwrap() }).collect(); let li: Vec<u16> = liens.as_slice().iter().map(|x| *x as u16).collect(); let os_bons = li.len() == nb * 4 && poids.len() == nb * 4;
        vi::nx_vivant_forme(v, &vi::CForme { sommets: s.as_ptr(), n: s.len() as u32, indices: ix.as_ptr(), ni: ix.len() as u32, parts: pa.as_ptr(), np: pa.len() as u32, matieres: m.as_ptr(), nm: m.len() as u32, os: o.as_ptr(), nos: if os_bons { o.len() as u32 } else { 0 }, liens: if os_bons { li.as_ptr() } else { ptr::null() }, poids: poids.as_slice().as_ptr() })
    }
    #[func] fn fixe(&self, forme: i32, t: Transform3D) -> bool { self.v.is_some_and(|v| forme >= 0 && vi::nx_vivant_fixe(v, forme as u32, lignes(t).as_ptr())) }
    /// Trois points par triangle, déjà à leur place.
    #[func] fn murs(&self, t: PackedVector3Array) { if let Some(v) = self.v { let l: Vec<f32> = t.as_slice().iter().flat_map(|p| a3(*p)).collect(); vi::nx_vivant_murs(v, l.as_ptr(), (l.len() / 9) as u32); } }
    #[func] fn lumiere(&self, p: Vector3, couleur: Color, force: f32, portee: f32, soleil: bool) { if let Some(v) = self.v { vi::nx_vivant_lumiere(v, &vi::CLumiere { p: a3(p), couleur: [couleur.r, couleur.g, couleur.b], force, portee, soleil: soleil as u32 }); } }
    /// `ondes` : 16 bits, une voix.
    #[func] fn son(&self, hz: i32, ondes: PackedByteArray) -> i32 { let Some(v) = self.v else { return -1 }; let l: Vec<i16> = ondes.as_slice().chunks_exact(2).map(|x| i16::from_le_bytes([x[0], x[1]])).collect(); vi::nx_vivant_son(v, hz.max(1) as u32, l.as_ptr(), l.len() as u32) }
    #[func] fn cible(&self, id: GString, p: Vector3, r: f32, mot: GString) { if let Some(v) = self.v { vi::nx_vivant_cible(v, c(&id).as_ptr(), a3(p).as_ptr(), r, c(&mot).as_ptr()); } }
    #[func] fn ouvrir(&self) -> bool { self.v.is_some_and(|v| vi::nx_vivant_ouvrir(v)) }
    /// Tout ce qui bouge, en une fois. `entiers` : numéro, drapeaux, forme, premier os, combien d'os. `nombres` : place 3, sens 4, taille 3, boîte 6. `os` : place 3, sens 4.
    #[func] fn choses(&self, entiers: PackedInt32Array, nombres: PackedFloat32Array, os: PackedFloat32Array) {
        let Some(v) = self.v else { return }; let l: Vec<vi::CChose> = entiers.as_slice().chunks_exact(5).zip(nombres.as_slice().chunks_exact(16)).map(|(i, x)| vi::CChose { id: i[0] as u16, drapeaux: i[1] as u16, forme: i[2] as u32, p: x[0..3].try_into().unwrap(), q: x[3..7].try_into().unwrap(), e: x[7..10].try_into().unwrap(), bas: x[10..13].try_into().unwrap(), haut: x[13..16].try_into().unwrap(), os: i[3] as u32, n_os: i[4] as u32 }).collect();
        let o: Vec<nexus_scene::choses::PoseOs> = os.as_slice().chunks_exact(7).map(|x| nexus_scene::choses::PoseOs { p: x[0..3].try_into().unwrap(), q: x[3..7].try_into().unwrap() }).collect(); vi::nx_vivant_choses(v, l.as_ptr(), l.len() as u32, o.as_ptr(), o.len() as u32);
    }
    #[func] fn bruit(&self, son: i32, p: Vector3, volume: f32, portee: f32, dans_la_tete: bool) { if let Some(v) = self.v { let p = a3(p); if son >= 0 { vi::nx_vivant_bruit(v, son as u32, if dans_la_tete { ptr::null() } else { p.as_ptr() }, volume, portee); } } }
    /// Douze nombres par visiteur : numéro, place 3, élan 3, rotation.y, allure, boutons, et deux de réserve.
    #[func] fn venus(&self) -> PackedFloat32Array { let Some(v) = self.v else { return PackedFloat32Array::new() }; let mut n = 0; let w = vi::nx_vivant_venus(v, &mut n); l(w, n).iter().flat_map(|w| [w.id as f32, w.p[0], w.p[1], w.p[2], w.v[0], w.v[1], w.v[2], std::f32::consts::PI - w.lacet, w.allure as f32, w.boutons as f32, 0.0, 0.0]).collect() }
    #[func] fn geste(&self) -> GString { self.v.map_or(GString::new(), |v| g(vi::nx_vivant_geste(v))) }
    /// `tourne` : rotation.y ; NAN : il garde la sienne.
    #[func] fn placer(&self, qui: i32, p: Vector3, tourne: f32) { if let Some(v) = self.v { vi::nx_vivant_placer(v, qui as u32, a3(p).as_ptr(), std::f32::consts::PI - tourne); } }
    #[func] fn dire(&self, qui: i32, json: GString) { if let Some(v) = self.v { vi::nx_vivant_dire(v, qui as u32, c(&json).as_ptr()); } }
    #[func] fn etat(&self) -> GString { self.v.map_or(GString::new(), |v| g(vi::nx_vivant_etat(v))) }
    #[func] fn fermer(&mut self) { if let Some(v) = self.v.take() { vi::nx_vivant_fermer(v); } }
}
impl Drop for NexusVivant { fn drop(&mut self) { self.fermer(); } }

/// Un autre univers, regardé puis parcouru.
#[derive(GodotClass)] #[class(init, base = RefCounted)] struct NexusVisite { v: Option<*mut nx::Visiteur>, _garde: Option<Gd<NexusCoeur>> }
/// Des points et leurs faces, en tableaux de Godot : {p, n, uv, c, cases, indices, parts : début, nombre, matière}.
fn maille(m: &nx::CMaille) -> VarDictionary {
    let (s, ix, pa) = (l(m.sommets, m.n), l(m.indices, m.ni), l(m.parts, m.np)); let mut d = VarDictionary::new(); d.set("p", &s.iter().map(|s| v3(s.p)).collect::<PackedVector3Array>()); d.set("n", &s.iter().map(|s| v3(s.n)).collect::<PackedVector3Array>()); d.set("uv", &s.iter().map(|s| Vector2::new(s.uv[0], s.uv[1])).collect::<PackedVector2Array>()); d.set("c", &s.iter().map(|s| Color::from_rgba(s.c[0], s.c[1], s.c[2], s.c[3])).collect::<PackedColorArray>());
    if s.iter().any(|s| s.cases != [0.0; 4]) { d.set("cases", &s.iter().flat_map(|s| s.cases).collect::<PackedFloat32Array>()); } d.set("indices", &ix.chunks_exact(3).flat_map(|t| [t[0] as i32, t[2] as i32, t[1] as i32]).collect::<PackedInt32Array>()); d.set("parts", &pa.iter().flat_map(|p| [p.debut as i32, p.n as i32, p.matiere as i32]).collect::<PackedInt32Array>()); d
}
fn matieres(m: &[nexus_scene::lecture::Matiere]) -> VarArray { m.iter().map(|m| vdict! { "couleur" => Color::from_rgba(m.couleur[0], m.couleur[1], m.couleur[2], m.couleur[3]), "lueur" => v3(m.lueur), "metal" => m.metal, "rugueux" => m.rugueux, "seuil" => m.seuil, "v_par_m" => m.v_par_m, "image" => m.image, "fondu" => m.fondu != 0, "double" => m.double != 0, "nu" => m.nu != 0, "ciel" => m.ciel != 0 }.to_variant()).collect() }
/// Une même forme, plusieurs places : {numéro : vingt nombres par place}, prêts pour MultiMesh.buffer (place 12, teinte 4, glissement 4). numéro = forme × 256 + morceau.
fn lots(l: &[nexus_scene::visite::Mobile]) -> VarDictionary { let mut m: std::collections::BTreeMap<i64, Vec<f32>> = Default::default(); for x in l { let b = m.entry(x.forme as i64 * 256 + x.morceau as i64).or_default(); b.extend(x.m); b.extend(x.teinte); b.push(1.0); b.extend(x.glisse); b.extend([0.0; 2]); } let mut d = VarDictionary::new(); for (k, b) in m { d.set(k, &PackedFloat32Array::from(b)); } d }
#[godot_api] impl NexusVisite {
    #[func] fn creer(&mut self, coeur: Gd<NexusCoeur>, entree: GString) -> bool { let Some(m) = coeur.bind().m else { return false }; let v = nx::nx_visite_ouvrir(m, c(&entree).as_ptr()); if v.is_null() { return false; } self.v = Some(v); self._garde = Some(coeur); true }
    #[func] fn fermer(&mut self) { if let Some(v) = self.v.take() { nx::nx_visite_fermer(v); } }
    /// À chaque image. 0 : il arrive ; 1 : il est là ; 2 : rompu.
    #[func] fn tour(&self) -> i32 { self.v.map_or(2, |v| nx::nx_visite_tour(v)) }
    #[func] fn souci(&self) -> GString { self.v.map_or(GString::new(), |v| g(nx::nx_visite_souci(v))) }
    #[func] fn nom(&self) -> GString { self.v.map_or(GString::new(), |v| g(nx::nx_visite_nom(v))) }
    #[func] fn avancement(&self) -> f32 { self.v.map_or(0.0, |v| nx::nx_visite_avancement(v)) }
    /// Change quand l'univers change de lieu : tout est à redessiner.
    #[func] fn lieu(&self) -> i32 { self.v.map_or(0, |v| nx::nx_visite_lieu(v) as i32) }
    #[func] fn infos(&self) -> VarDictionary { let mut d = VarDictionary::new(); let mut i = nx::Infos::default(); let Some(v) = self.v else { return d }; if !nx::nx_visite_infos(v, &mut i) { return d; } for (k, x) in [("haut", i.haut), ("horizon", i.horizon), ("bas", i.bas), ("brume", i.brume), ("penombre", i.penombre)] { d.set(k, rgb(x)); } for (k, x) in [("formes", i.formes), ("images", i.images), ("sons", i.sons), ("jeu", i.jeu)] { d.set(k, x as i64); } for (k, x) in [("ciel_tours", i.ciel_tours), ("ciel_milieu", i.ciel_milieu), ("ciel_hauteur", i.ciel_hauteur), ("brume_debut", i.brume_debut), ("brume_fin", i.brume_fin), ("hauteur", i.hauteur), ("marche", i.marche), ("course", i.course)] { d.set(k, x); } d.set("ciel_image", i.ciel_image); d.set("porte", Vector3::new(i.porte[0] as f32, i.porte[1] as f32, i.porte[2] as f32)); /* rotation.y de celui qui entre */ d.set("tourne", std::f64::consts::PI - i.yaw.to_radians()); d }
    /// Une forme et tous ses morceaux, au plus fin : {matieres, morceaux: […]}, ou vide si elle n'est pas encore là.
    #[func] fn forme(&self, i: i32) -> VarDictionary { let mut d = VarDictionary::new(); let Some(v) = self.v else { return d }; let mut f: nx::CForme = unsafe { std::mem::zeroed() }; if i < 0 || !nx::nx_forme(v, i as u32, &mut f) { return d; } d.set("matieres", &matieres(l(f.matieres, f.n_matieres))); let mut a = VarArray::new(); for k in 0..f.morceaux { let mut m: nx::CMaille = unsafe { std::mem::zeroed() }; nx::nx_maille(v, i as u32, k, 0, &mut m); a.push(&maille(&m).to_variant()); } d.set("morceaux", &a); d.set("cases", f.cases != 0); d }
    /// {image, net, bord, suite, periode}, ou vide.
    #[func] fn image(&self, i: i32) -> VarDictionary { let mut d = VarDictionary::new(); let Some(v) = self.v else { return d }; let mut m: nx::CImage = unsafe { std::mem::zeroed() }; if i < 0 || !nx::nx_image(v, i as u32, &mut m) { return d; } let o = PackedByteArray::from(l(m.rgba, m.l * m.h * 4)); if let Some(x) = Image::create_from_data(m.l as i32, m.h as i32, false, godot::classes::image::Format::RGBA8, &o) { d.set("image", &x); d.set("net", m.net != 0); d.set("bord", m.bord != 0); d.set("suite", m.n_suite as i64); } d }
    #[func] fn image_en_ce_moment(&self, i: i32) -> i32 { self.v.map_or(i, |v| if i < 0 { i } else { nx::nx_image_en_ce_moment(v, i as u32) as i32 }) }
    /// {hz, ondes}, ou vide.
    #[func] fn son(&self, i: i32) -> VarDictionary { let mut d = VarDictionary::new(); let Some(v) = self.v else { return d }; let mut m: nx::CSon = unsafe { std::mem::zeroed() }; if i < 0 || !nx::nx_son(v, i as u32, &mut m) { return d; } d.set("hz", m.hz as i64); d.set("ondes", &PackedByteArray::from(l(m.ondes, m.n).iter().flat_map(|x| x.to_le_bytes()).collect::<Vec<u8>>())); d }
    #[func] fn fixes(&self) -> VarDictionary { let Some(v) = self.v else { return VarDictionary::new() }; let mut n = 0; let p = nx::nx_fixes(v, &mut n); lots(l(p, n)) }
    #[func] fn mobiles(&self) -> VarDictionary { let Some(v) = self.v else { return VarDictionary::new() }; let mut n = 0; let p = nx::nx_mobiles(v, &mut n); lots(l(p, n)) }
    /// Les figures plates tournées vers nous : quatorze nombres chacune (image, drapeaux, place 3, lumière, cadre 4, uv 4).
    #[func] fn dresses(&self, oeil: Vector3) -> PackedFloat32Array { let Some(v) = self.v else { return PackedFloat32Array::new() }; let mut n = 0; let p = nx::nx_dresses(v, d3(oeil).as_ptr(), &mut n); l(p, n).iter().flat_map(|d| [d.image as f32, d.drapeaux as f32, d.ou[0], d.ou[1], d.ou[2], d.lum, d.cadre[0], d.cadre[1], d.cadre[2], d.cadre[3], d.uv[0], d.uv[1], d.uv[2], d.uv[3]]).collect() }
    /// Ce qui se pose sur l'écran : treize nombres (image, cadre 4, uv 4, couleur 4), en parts de sa hauteur, x = 0 au milieu.
    #[func] fn calques(&self) -> PackedFloat32Array { let Some(v) = self.v else { return PackedFloat32Array::new() }; let mut n = 0; let p = nx::nx_calques(v, &mut n); l(p, n).iter().flat_map(|q| std::iter::once(q.image as f32).chain(q.cadre).chain(q.uv).chain(q.couleur)).collect() }
    /// Sept nombres : son, dans la tête, place 3, volume, portée.
    #[func] fn bruits(&self) -> PackedFloat32Array { let Some(v) = self.v else { return PackedFloat32Array::new() }; let mut n = 0; let p = nx::nx_bruits(v, &mut n); l(p, n).iter().flat_map(|b| [b.son as f32, b.dans_la_tete as f32, b.p[0], b.p[1], b.p[2], b.volume, b.portee]).collect() }
    /// Dix nombres : place ou direction 3, couleur 3, force, portée, horloge, soleil.
    #[func] fn lumieres(&self) -> PackedFloat32Array { let Some(v) = self.v else { return PackedFloat32Array::new() }; let mut n = 0; let p = nx::nx_lumieres(v, &mut n); l(p, n).iter().flat_map(|x| [x.p[0], x.p[1], x.p[2], x.couleur[0], x.couleur[1], x.couleur[2], x.force, x.portee, x.h as f32, x.soleil as f32]).collect() }
    #[func] fn horloges(&self) -> PackedFloat32Array { let Some(v) = self.v else { return PackedFloat32Array::new() }; let mut n = 0; let p = nx::nx_horloges(v, &mut n); PackedFloat32Array::from(l(p, n)) }
    #[func] fn clair(&self) -> f32 { self.v.map_or(0.0, |v| nx::nx_clair(v)) }
    // un monde de blocs
    #[func] fn morceaux_matieres(&self) -> VarArray { let Some(v) = self.v else { return VarArray::new() }; let mut n = 0; let p = nx::nx_morceaux_matieres(v, &mut n); matieres(l(p, n)) }
    #[func] fn morceaux(&self) -> PackedInt32Array { let Some(v) = self.v else { return PackedInt32Array::new() }; let mut n = 0; let p = nx::nx_morceaux(v, &mut n); l(p, n).iter().map(|x| *x as i32).collect() }
    #[func] fn morceau(&self, id: i32) -> VarDictionary { let Some(v) = self.v else { return VarDictionary::new() }; let mut m: nx::CMaille = unsafe { std::mem::zeroed() }; let mut o = [0f64; 3]; if !nx::nx_morceau(v, id as u32, &mut m, o.as_mut_ptr()) { return VarDictionary::new(); } let mut d = maille(&m); d.set("origine", Vector3::new(o[0] as f32, o[1] as f32, o[2] as f32)); d }
    #[func] fn main(&self, regard: Vector3, quoi: i32) { if let Some(v) = self.v { nx::nx_main(v, d3(regard).as_ptr(), quoi as u8); } }
    // y marcher ; `tourne` est rotation.y
    #[func] fn entrer(&self, p: Vector3, elan: Vector3, tourne: f32) { if let Some(v) = self.v { nx::nx_entrer(v, d3(p).as_ptr(), d3(elan).as_ptr(), std::f32::consts::PI - tourne); } }
    #[func] fn sortir(&self) { if let Some(v) = self.v { nx::nx_sortir(v); } }
    /// avance, droite : −1 à 1. boutons : 1 saut, 2 course, 4 agir, 8 se servir.
    #[func] fn marcher(&self, avance: f32, droite: f32, boutons: i32, tourne: f32) { if let Some(v) = self.v { nx::nx_marcher(v, avance, -droite, boutons as u8, std::f32::consts::PI - tourne); } }
    #[func] fn impulsion(&self, boutons: i32) { if let Some(v) = self.v { nx::nx_impulsion(v, boutons as u8); } }
    /// Nos pieds, et la hauteur de l'œil.
    #[func] fn pieds(&self) -> Vector4 { let mut r = [0f64; 4]; if let Some(v) = self.v { nx::nx_pieds(v, r.as_mut_ptr()); } Vector4::new(r[0] as f32, r[1] as f32, r[2] as f32, r[3] as f32) }
    /// rotation.y où l'univers veut qu'on regarde, ou NAN.
    #[func] fn regard(&self) -> f32 { let mut l = 0f32; if self.v.is_some_and(|v| nx::nx_regard(v, &mut l)) { std::f32::consts::PI - l } else { f32::NAN } }
    #[func] fn cible(&self, oeil: Vector3, regard: Vector3, agir: bool) -> GString { self.v.map_or(GString::new(), |v| g(nx::nx_cible(v, d3(oeil).as_ptr(), d3(regard).as_ptr(), agir))) }
    #[func] fn menu(&self) -> GString { self.v.map_or(GString::new(), |v| g(nx::nx_menu(v))) }
    #[func] fn bouton(&self, menu: GString, bouton: GString) { if let Some(v) = self.v { nx::nx_bouton(v, c(&menu).as_ptr(), c(&bouton).as_ptr()); } }
    /// aller-retour (ms), pas corrigés, pire correction (m), choses qui bougent, messages, octets.
    #[func] fn mesures(&self) -> PackedFloat32Array { let mut r = [0f64; 3]; let Some(v) = self.v else { return PackedFloat32Array::new() }; nx::nx_mesures(v, r.as_mut_ptr()); let c = nx::choses(v).unwrap_or_default(); PackedFloat32Array::from(vec![r[0] as f32, r[1] as f32, r[2] as f32, c.0 as f32, c.1 as f32, c.2 as f32]) }
}
impl Drop for NexusVisite { fn drop(&mut self) { self.fermer(); } }
