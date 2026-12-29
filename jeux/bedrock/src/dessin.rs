//! La scène en Direct3D 11, vue par le trou de la porte ou en plein écran. Le même code pour le programme à côté et pour le module dans le jeu.
//! L'image a un fond transparent : tout ce qui n'est pas la porte reste au jeu. Profondeur à l'envers (1 = près), sans fin.
use crate::{camera::Cam, etat::{Passage, Vue}};
use nexus_pont::*;
use nexus_scene::{lecture::Sommet, visite::Mobile};
use std::{collections::HashMap, ffi::c_void, mem::size_of};
use windows::{core::*, Win32::Graphics::{Direct3D::{Fxc::*, *}, Direct3D11::*, Dxgi::Common::*}};

pub const PRES: f32 = 0.03;
const LAMPES: usize = 8;

#[repr(C)] #[derive(Clone, Copy)] struct CbImage { vp: [[f32; 4]; 4], plan: [f32; 4], haut: [f32; 4], horizon: [f32; 4], bas: [f32; 4], brume: [f32; 4], soleil: [f32; 4], soleil_c: [f32; 4], brume_l: [f32; 4], lampe_p: [[f32; 4]; LAMPES], lampe_c: [[f32; 4]; LAMPES], inverse: [[f32; 4]; 4] }
#[repr(C)] #[derive(Clone, Copy)] struct CbMatiere { couleur: [f32; 4], lueur: [f32; 4], mat: [f32; 4] }
#[repr(C)] #[derive(Clone, Copy)] struct CbJeu { m: [[f32; 4]; 3], sol: [f32; 4] }
#[repr(C)] #[derive(Clone, Copy)] struct Inst { m: [f32; 12], teinte: [f32; 4], glisse: [f32; 4] }
#[repr(C)] #[derive(Clone, Copy)] pub struct Point { pub p: [f32; 3], pub c: [f32; 4] }

struct Part { debut: u32, n: u32, mat: usize }
struct Niveau { v: ID3D11Buffer, i: ID3D11Buffer, parts: Vec<Part> }
struct Mat { cb: CbMatiere, image: i32, double: bool, fondu: bool }
struct Forme { morceaux: Vec<Vec<Option<Niveau>>>, seuils: Vec<f32>, mats: Vec<Mat>, centre: [f32; 3], rayon: f32 }
struct Toile { l: u32, h: u32, couleur: ID3D11Texture2D, rtv: ID3D11RenderTargetView, dsv: ID3D11DepthStencilView, finie: ID3D11Texture2D, srv: ID3D11ShaderResourceView }

pub struct Dessin {
    pub dev: ID3D11Device, pub ctx: ID3D11DeviceContext,
    /// La dernière image du jeu, pour la porte du retour.
    jeu: Option<(ID3D11Texture2D, ID3D11ShaderResourceView, u32, u32)>, jeu_v: ID3D11VertexShader, jeu_f: ID3D11PixelShader, jeuplein_f: ID3D11PixelShader, cb_jeu: ID3D11Buffer,
    forme_v: ID3D11VertexShader, forme_f: ID3D11PixelShader, plein_v: ID3D11VertexShader, ciel_f: ID3D11PixelShader, bloc_v: ID3D11VertexShader, bloc_f: ID3D11PixelShader, poser_f: ID3D11PixelShader,
    entree: ID3D11InputLayout, entree_bloc: ID3D11InputLayout, cb_image: ID3D11Buffer, cb_mat: ID3D11Buffer, inst: ID3D11Buffer, n_inst: u32, blocs: ID3D11Buffer, n_blocs: u32, sampler: ID3D11SamplerState,
    // profondeur seule ; marquer le trou ; la scène dans le trou ; le fondu dans le trou ; rien
    d_murs: ID3D11DepthStencilState, d_trou: ID3D11DepthStencilState, d_scene: ID3D11DepthStencilState, d_fondu: ID3D11DepthStencilState, d_ciel: ID3D11DepthStencilState, d_rien: ID3D11DepthStencilState,
    b_plein: ID3D11BlendState, b_muet: ID3D11BlendState, b_fondu: ID3D11BlendState, b_poser: ID3D11BlendState, r_simple: ID3D11RasterizerState, r_double: ID3D11RasterizerState,
    toile: Option<Toile>, formes: Vec<Option<Forme>>, images: Vec<Option<ID3D11ShaderResourceView>>, fixes: Vec<Mobile>, venu_de: (usize, u32), pub dessins: u32,
}

fn compiler(nom: &str, cible: &str) -> Result<Vec<u8>> {
    let s = include_str!("scene.hlsl"); let (mut b, mut e) = (None, None); let (n, t) = (std::ffi::CString::new(nom).unwrap(), std::ffi::CString::new(cible).unwrap());
    let r = unsafe { D3DCompile(s.as_ptr() as *const c_void, s.len(), s!("scene.hlsl"), None, None, PCSTR(n.as_ptr() as _), PCSTR(t.as_ptr() as _), D3DCOMPILE_OPTIMIZATION_LEVEL3, 0, &mut b, Some(&mut e)) };
    let lire = |b: ID3DBlob| unsafe { std::slice::from_raw_parts(b.GetBufferPointer() as *const u8, b.GetBufferSize()).to_vec() };
    if let Err(x) = r { return Err(Error::new(x.code(), e.map_or(String::new(), |e| String::from_utf8_lossy(&lire(e)).into_owned()))); } Ok(lire(b.unwrap()))
}
fn octets<T>(l: &[T]) -> &[u8] { unsafe { std::slice::from_raw_parts(l.as_ptr() as *const u8, std::mem::size_of_val(l)) } }
fn tampon(dev: &ID3D11Device, genre: D3D11_BIND_FLAG, taille: usize, donnees: Option<&[u8]>) -> Result<ID3D11Buffer> {
    let d = D3D11_BUFFER_DESC { ByteWidth: taille.max(16).next_multiple_of(16) as u32, Usage: if donnees.is_some() { D3D11_USAGE_IMMUTABLE } else { D3D11_USAGE_DYNAMIC }, BindFlags: genre.0 as u32, CPUAccessFlags: if donnees.is_some() { 0 } else { D3D11_CPU_ACCESS_WRITE.0 as u32 }, ..Default::default() };
    let mut copie = donnees.map(|x| { let mut v = x.to_vec(); v.resize(d.ByteWidth as usize, 0); v }); let i = copie.as_mut().map(|v| D3D11_SUBRESOURCE_DATA { pSysMem: v.as_ptr() as _, ..Default::default() }); let mut b = None; unsafe { dev.CreateBuffer(&d, i.as_ref().map(|i| i as *const _), Some(&mut b))?; } Ok(b.unwrap())
}
/// Un repère d'œil : droite, haut, devant (lacet et tangage en degrés, à la façon de Minecraft).
pub fn axes(lacet: f64, tangage: f64) -> [[f32; 3]; 3] { let ((s, c), (t, u)) = (lacet.to_radians().sin_cos(), tangage.to_radians().sin_cos()); let (d, f) = ([-c, 0.0, -s], [-s * u, -t, c * u]); let h = [d[1] * f[2] - d[2] * f[1], d[2] * f[0] - d[0] * f[2], d[0] * f[1] - d[1] * f[0]]; [d, h, f].map(|v| v.map(|x| x as f32)) }
/// La projection, pour des points déjà comptés depuis l'œil ; et de quoi retrouver la direction d'un pixel.
pub fn projection(a: &[[f32; 3]; 3], champ: f64, aspect: f32) -> ([[f32; 4]; 4], [[f32; 4]; 4]) {
    let g = 1.0 / (champ.to_radians() / 2.0).tan() as f32; let k = |v: [f32; 3], f: f32| [v[0] * f, v[1] * f, v[2] * f, 0.0];
    ([k(a[0], g / aspect), k(a[1], g), [0.0, 0.0, 0.0, PRES], k(a[2], 1.0)], [k(a[0], aspect / g), k(a[1], 1.0 / g), k(a[2], 1.0), [0.0; 4]])
}
/// Les six faces d'une boîte (ou cinq : un trou se voit de l'intérieur, sans sa face avant), en points comptés depuis l'œil.
fn boite(r: &mut Vec<Point>, place: impl Fn([f64; 3]) -> [f32; 3], a: [f64; 3], b: [f64; 3], creux: bool, c: [f32; 4]) {
    let p = |i: usize| place([if i & 1 == 0 { a[0] } else { b[0] }, if i & 2 == 0 { a[1] } else { b[1] }, if i & 4 == 0 { a[2] } else { b[2] }]);
    for (k, f) in [[0, 1, 3, 2], [4, 6, 7, 5], [0, 4, 5, 1], [2, 3, 7, 6], [0, 2, 6, 4], [1, 5, 7, 3]].iter().enumerate() { if creux && k == 0 { continue; } for i in [0, 1, 2, 0, 2, 3] { r.push(Point { p: p(f[i]), c }); } }
}

impl Dessin {
    pub fn new(dev: &ID3D11Device) -> Result<Dessin> { unsafe {
        let ctx = dev.GetImmediateContext()?; let (fv, ff, pv, cf, bv, bf, po) = (compiler("forme_v", "vs_5_0")?, compiler("forme_f", "ps_5_0")?, compiler("plein_v", "vs_5_0")?, compiler("ciel_f", "ps_5_0")?, compiler("bloc_v", "vs_5_0")?, compiler("bloc_f", "ps_5_0")?, compiler("poser_f", "ps_5_0")?);
        let vs = |b: &[u8]| -> Result<ID3D11VertexShader> { let mut s = None; dev.CreateVertexShader(b, None, Some(&mut s))?; Ok(s.unwrap()) }; let ps = |b: &[u8]| -> Result<ID3D11PixelShader> { let mut s = None; dev.CreatePixelShader(b, None, Some(&mut s))?; Ok(s.unwrap()) };
        let e = |n: PCSTR, f: DXGI_FORMAT, slot: u32, o: u32| D3D11_INPUT_ELEMENT_DESC { SemanticName: n, SemanticIndex: 0, Format: f, InputSlot: slot, AlignedByteOffset: o, InputSlotClass: if slot == 1 { D3D11_INPUT_PER_INSTANCE_DATA } else { D3D11_INPUT_PER_VERTEX_DATA }, InstanceDataStepRate: slot }; let (f2, f3, f4) = (DXGI_FORMAT_R32G32_FLOAT, DXGI_FORMAT_R32G32B32_FLOAT, DXGI_FORMAT_R32G32B32A32_FLOAT);
        // « I0 » se lit « I » rang 0.
        let r = |n: PCSTR, k: u32, o: u32| D3D11_INPUT_ELEMENT_DESC { SemanticIndex: k, ..e(n, f4, 1, o) };
        let mut entree = None; dev.CreateInputLayout(&[e(s!("P"), f3, 0, 0), e(s!("N"), f3, 0, 12), e(s!("U"), f2, 0, 24), e(s!("C"), f4, 0, 32), r(s!("I"), 0, 0), r(s!("I"), 1, 16), r(s!("I"), 2, 32), r(s!("T"), 0, 48), r(s!("G"), 0, 64)], &fv, Some(&mut entree))?;
        let mut entree_bloc = None; dev.CreateInputLayout(&[e(s!("P"), f3, 0, 0), e(s!("C"), f4, 0, 12)], &bv, Some(&mut entree_bloc))?;
        let ds = |teste: bool, ecrit: bool, cmp: D3D11_COMPARISON_FUNC, pochoir: Option<(D3D11_COMPARISON_FUNC, D3D11_STENCIL_OP)>| -> Result<ID3D11DepthStencilState> { let (f, o) = pochoir.unwrap_or((D3D11_COMPARISON_ALWAYS, D3D11_STENCIL_OP_KEEP)); let q = D3D11_DEPTH_STENCILOP_DESC { StencilFailOp: D3D11_STENCIL_OP_KEEP, StencilDepthFailOp: D3D11_STENCIL_OP_KEEP, StencilPassOp: o, StencilFunc: f }; let d = D3D11_DEPTH_STENCIL_DESC { DepthEnable: teste.into(), DepthWriteMask: if ecrit { D3D11_DEPTH_WRITE_MASK_ALL } else { D3D11_DEPTH_WRITE_MASK_ZERO }, DepthFunc: cmp, StencilEnable: pochoir.is_some().into(), StencilReadMask: 255, StencilWriteMask: 255, FrontFace: q, BackFace: q }; let mut s = None; dev.CreateDepthStencilState(&d, Some(&mut s))?; Ok(s.unwrap()) };
        let dans = Some((D3D11_COMPARISON_EQUAL, D3D11_STENCIL_OP_KEEP));
        let mel = |on: bool, s: D3D11_BLEND, masque: u8| -> Result<ID3D11BlendState> { let mut d = D3D11_BLEND_DESC::default(); d.RenderTarget[0] = D3D11_RENDER_TARGET_BLEND_DESC { BlendEnable: on.into(), SrcBlend: s, DestBlend: D3D11_BLEND_INV_SRC_ALPHA, BlendOp: D3D11_BLEND_OP_ADD, SrcBlendAlpha: D3D11_BLEND_ONE, DestBlendAlpha: D3D11_BLEND_INV_SRC_ALPHA, BlendOpAlpha: D3D11_BLEND_OP_ADD, RenderTargetWriteMask: masque }; let mut b = None; dev.CreateBlendState(&d, Some(&mut b))?; Ok(b.unwrap()) };
        let ras = |c: D3D11_CULL_MODE| -> Result<ID3D11RasterizerState> { let d = D3D11_RASTERIZER_DESC { FillMode: D3D11_FILL_SOLID, CullMode: c, FrontCounterClockwise: true.into(), DepthClipEnable: true.into(), MultisampleEnable: true.into(), ..Default::default() }; let mut r = None; dev.CreateRasterizerState(&d, Some(&mut r))?; Ok(r.unwrap()) };
        let mut sampler = None; dev.CreateSamplerState(&D3D11_SAMPLER_DESC { Filter: D3D11_FILTER_ANISOTROPIC, AddressU: D3D11_TEXTURE_ADDRESS_WRAP, AddressV: D3D11_TEXTURE_ADDRESS_WRAP, AddressW: D3D11_TEXTURE_ADDRESS_WRAP, MaxAnisotropy: 8, MaxLOD: f32::MAX, ComparisonFunc: D3D11_COMPARISON_NEVER, ..Default::default() }, Some(&mut sampler))?;
        let (n_inst, n_blocs) = (4096, 32768); let vb = D3D11_BIND_VERTEX_BUFFER; let cb = D3D11_BIND_CONSTANT_BUFFER;
        Ok(Dessin { jeu: None, jeu_v: vs(&compiler("jeu_v", "vs_5_0")?)?, jeu_f: ps(&compiler("jeu_f", "ps_5_0")?)?, jeuplein_f: ps(&compiler("jeuplein_f", "ps_5_0")?)?, cb_jeu: tampon(dev, cb, size_of::<CbJeu>(), None)?, forme_v: vs(&fv)?, forme_f: ps(&ff)?, plein_v: vs(&pv)?, ciel_f: ps(&cf)?, bloc_v: vs(&bv)?, bloc_f: ps(&bf)?, poser_f: ps(&po)?, entree: entree.unwrap(), entree_bloc: entree_bloc.unwrap(), cb_image: tampon(dev, cb, size_of::<CbImage>(), None)?, cb_mat: tampon(dev, cb, size_of::<CbMatiere>(), None)?, inst: tampon(dev, vb, n_inst as usize * size_of::<Inst>(), None)?, n_inst, blocs: tampon(dev, vb, n_blocs as usize * size_of::<Point>(), None)?, n_blocs, sampler: sampler.unwrap(),
            d_murs: ds(true, true, D3D11_COMPARISON_GREATER, None)?, d_trou: ds(true, false, D3D11_COMPARISON_GREATER, Some((D3D11_COMPARISON_ALWAYS, D3D11_STENCIL_OP_REPLACE)))?, d_scene: ds(true, true, D3D11_COMPARISON_GREATER_EQUAL, dans)?, d_fondu: ds(true, false, D3D11_COMPARISON_GREATER_EQUAL, dans)?, d_ciel: ds(false, false, D3D11_COMPARISON_ALWAYS, dans)?, d_rien: ds(false, false, D3D11_COMPARISON_ALWAYS, None)?,
            b_plein: mel(false, D3D11_BLEND_ONE, 15)?, b_muet: mel(false, D3D11_BLEND_ONE, 0)?, b_fondu: mel(true, D3D11_BLEND_SRC_ALPHA, 15)?, b_poser: mel(true, D3D11_BLEND_ONE, 15)?, r_simple: ras(D3D11_CULL_BACK)?, r_double: ras(D3D11_CULL_NONE)?,
            dev: dev.clone(), ctx, toile: None, formes: vec![], images: vec![], fixes: vec![], venu_de: (0, 0), dessins: 0 })
    } }
    fn ecrire<T>(&self, b: &ID3D11Buffer, d: &[T]) -> Result<()> { unsafe { let mut m = D3D11_MAPPED_SUBRESOURCE::default(); self.ctx.Map(b, 0, D3D11_MAP_WRITE_DISCARD, 0, Some(&mut m))?; let o = octets(d); std::ptr::copy_nonoverlapping(o.as_ptr(), m.pData as *mut u8, o.len()); self.ctx.Unmap(b, 0); } Ok(()) }

    fn toile(&mut self, l: u32, h: u32) -> Result<()> { if self.toile.as_ref().is_some_and(|t| t.l == l && t.h == h) { return Ok(()); } self.toile = None; unsafe {
        let mut d = D3D11_TEXTURE2D_DESC { Width: l, Height: h, MipLevels: 1, ArraySize: 1, Format: DXGI_FORMAT_B8G8R8A8_UNORM, SampleDesc: DXGI_SAMPLE_DESC { Count: 4, Quality: 0 }, Usage: D3D11_USAGE_DEFAULT, BindFlags: D3D11_BIND_RENDER_TARGET.0 as u32, ..Default::default() }; let tex = |d: &D3D11_TEXTURE2D_DESC| -> Result<ID3D11Texture2D> { let mut t = None; self.dev.CreateTexture2D(d, None, Some(&mut t))?; Ok(t.unwrap()) };
        let couleur = tex(&d)?; let mut rtv = None; self.dev.CreateRenderTargetView(&couleur, None, Some(&mut rtv))?; d.Format = DXGI_FORMAT_D32_FLOAT_S8X24_UINT; d.BindFlags = D3D11_BIND_DEPTH_STENCIL.0 as u32; let mut dsv = None; self.dev.CreateDepthStencilView(&tex(&d)?, None, Some(&mut dsv))?;
        d.Format = DXGI_FORMAT_B8G8R8A8_UNORM; d.SampleDesc.Count = 1; d.BindFlags = (D3D11_BIND_SHADER_RESOURCE | D3D11_BIND_RENDER_TARGET).0 as u32; let finie = tex(&d)?; let mut srv = None; self.dev.CreateShaderResourceView(&finie, None, Some(&mut srv))?; self.toile = Some(Toile { l, h, couleur, rtv: rtv.unwrap(), dsv: dsv.unwrap(), finie, srv: srv.unwrap() }); } Ok(()) }

    /// Tout ce que l'univers a envoyé, une fois sur la carte.
    fn charger(&mut self, v: *mut Visiteur) -> Result<()> {
        let ici = (v as usize, nx_visite_lieu(v)); if self.venu_de == ici { return Ok(()); } self.formes.clear(); self.images.clear(); self.fixes.clear();
        let mut i = Infos::default(); if !nx_visite_infos(v, &mut i) { return Ok(()); }
        for k in 0..i.images { let mut m: CImage = unsafe { std::mem::zeroed() }; if !nx_image(v, k, &mut m) { self.images.push(None); continue; } unsafe {
            let d = D3D11_TEXTURE2D_DESC { Width: m.l, Height: m.h, MipLevels: 0, ArraySize: 1, Format: DXGI_FORMAT_R8G8B8A8_UNORM, SampleDesc: DXGI_SAMPLE_DESC { Count: 1, Quality: 0 }, Usage: D3D11_USAGE_DEFAULT, BindFlags: (D3D11_BIND_SHADER_RESOURCE | D3D11_BIND_RENDER_TARGET).0 as u32, MiscFlags: D3D11_RESOURCE_MISC_GENERATE_MIPS.0 as u32, ..Default::default() }; let mut t = None; self.dev.CreateTexture2D(&d, None, Some(&mut t))?; let t = t.unwrap(); self.ctx.UpdateSubresource(&t, 0, None, m.rgba as _, m.l * 4, 0); let mut s = None; self.dev.CreateShaderResourceView(&t, None, Some(&mut s))?; let s = s.unwrap(); self.ctx.GenerateMips(&s); self.images.push(Some(s)); } }
        for k in 0..i.formes { let mut f: CForme = unsafe { std::mem::zeroed() }; if !nx_forme(v, k, &mut f) { self.formes.push(None); continue; } let seuils = unsafe { std::slice::from_raw_parts(f.seuils, f.niveaux as usize) }.to_vec();
            let mats = if f.n_matieres == 0 { &[][..] } else { unsafe { std::slice::from_raw_parts(f.matieres, f.n_matieres as usize) } }.iter().map(|m| Mat { cb: CbMatiere { couleur: m.couleur, lueur: [m.lueur[0], m.lueur[1], m.lueur[2], (m.fondu != 0) as u8 as f32], mat: [m.metal, m.rugueux, m.seuil, (m.image >= 0) as u8 as f32] }, image: m.image, double: m.double != 0, fondu: m.fondu != 0 }).collect();
            let mut morceaux = vec![]; for a in 0..f.morceaux { let mut l = vec![]; for b in 0..f.niveaux { let mut m: CMaille = unsafe { std::mem::zeroed() }; l.push(if nx_maille(v, k, a, b, &mut m) && m.ni > 0 { unsafe { let (s, x, p) = (std::slice::from_raw_parts(m.sommets, m.n as usize), std::slice::from_raw_parts(m.indices, m.ni as usize), std::slice::from_raw_parts(m.parts, m.np as usize)); Some(Niveau { v: tampon(&self.dev, D3D11_BIND_VERTEX_BUFFER, size_of_val(s), Some(octets(s)))?, i: tampon(&self.dev, D3D11_BIND_INDEX_BUFFER, size_of_val(x), Some(octets(x)))?, parts: p.iter().map(|p| Part { debut: p.debut, n: p.n, mat: p.matiere as usize }).collect() }) } } else { None }); } morceaux.push(l); }
            self.formes.push(Some(Forme { morceaux, seuils, mats, centre: f.centre, rayon: f.rayon })); }
        let mut n = 0; let p = nx_fixes(v, &mut n); if n > 0 { self.fixes = unsafe { std::slice::from_raw_parts(p, n as usize) }.to_vec(); } self.venu_de = ici; Ok(())
    }

    fn cb(&self, a: &[[f32; 3]; 3], champ: f64, aspect: f32) -> CbImage { let (vp, inverse) = projection(a, champ, aspect); CbImage { vp, inverse, plan: [0.0, 0.0, 0.0, 1.0], haut: [0.0; 4], horizon: [0.0; 4], bas: [0.0; 4], brume: [0.0; 4], soleil: [0.0; 4], soleil_c: [0.0; 4], brume_l: [0.0; 4], lampe_p: [[0.0; 4]; LAMPES], lampe_c: [[0.0; 4]; LAMPES] } }
    fn blocs(&mut self, p: &[Point]) -> Result<()> { let p = &p[..p.len().min(self.n_blocs as usize)]; if p.is_empty() { return Ok(()); } self.ecrire(&self.blocs, p)?; unsafe { let c = &self.ctx; c.IASetInputLayout(&self.entree_bloc); c.IASetVertexBuffers(0, 1, Some(&Some(self.blocs.clone())), Some(&(size_of::<Point>() as u32)), Some(&0)); c.VSSetShader(&self.bloc_v, None); c.PSSetShader(&self.bloc_f, None); c.Draw(p.len() as u32, 0); } self.dessins += 1; Ok(()) }
    fn debut(&mut self, l: u32, h: u32) -> Result<()> { self.toile(l, h)?; self.dessins = 0; let t = self.toile.as_ref().unwrap(); unsafe { let c = &self.ctx; c.ClearState(); c.ClearRenderTargetView(&t.rtv, &[0.0; 4]); c.ClearDepthStencilView(&t.dsv, (D3D11_CLEAR_DEPTH | D3D11_CLEAR_STENCIL).0, 0.0, 0); c.OMSetRenderTargets(Some(&[Some(t.rtv.clone())]), &t.dsv); c.RSSetViewports(Some(&[D3D11_VIEWPORT { TopLeftX: 0.0, TopLeftY: 0.0, Width: l as f32, Height: h as f32, MinDepth: 0.0, MaxDepth: 1.0 }])); c.IASetPrimitiveTopology(D3D11_PRIMITIVE_TOPOLOGY_TRIANGLELIST); let cb = [Some(self.cb_image.clone()), Some(self.cb_mat.clone()), Some(self.cb_jeu.clone())]; c.VSSetConstantBuffers(0, Some(&cb)); c.PSSetConstantBuffers(0, Some(&cb)); c.PSSetSamplers(0, Some(&[Some(self.sampler.clone())])); } Ok(()) }

    /// Des boîtes de couleur, pour le faux jeu des essais : (coins, couleur).
    pub fn boites(&mut self, l: u32, h: u32, oeil: [f64; 3], lacet: f64, tangage: f64, champ: f64, fond: [f32; 4], b: &[([f64; 3], [f64; 3], [f32; 4])]) -> Result<()> {
        self.debut(l, h)?; unsafe { self.ctx.ClearRenderTargetView(&self.toile.as_ref().unwrap().rtv, &fond); } let cb = self.cb(&axes(lacet, tangage), champ, l as f32 / h as f32); self.ecrire(&self.cb_image, &[cb])?; let mut p = vec![]; for (a, z, c) in b { boite(&mut p, |q| std::array::from_fn(|i| (q[i] - oeil[i]) as f32), *a, *z, false, *c); } unsafe { self.ctx.RSSetState(&self.r_double); self.ctx.OMSetDepthStencilState(&self.d_murs, 0); self.ctx.OMSetBlendState(&self.b_plein, None, !0); } self.blocs(&p)?; self.fin(); Ok(())
    }
    fn fin(&self) { let t = self.toile.as_ref().unwrap(); unsafe { self.ctx.ResolveSubresource(&t.finie, 0, &t.couleur, 0, DXGI_FORMAT_B8G8R8A8_UNORM); } }

    /// La vue, dans notre toile. `None` : rien, tout transparent.
    pub fn vue(&mut self, v: *mut Visiteur, vue: Option<&Vue>, l: u32, h: u32) -> Result<()> {
        let Some(q) = vue else { self.debut(l, h)?; self.fin(); return Ok(()); }; self.charger(v)?; self.debut(l, h)?; let aspect = l as f32 / h as f32; let tout = 0.0f32;
        if q.plein { if let Some((_, Some(c))) = &q.jeu { let cb = self.cb(&axes(q.lacet, q.tangage), q.champ, aspect); self.ecrire(&self.cb_image, &[cb])?; if self.viser_jeu(c, q.oeil, |v| v, q.jeu.unwrap().0.p[1] - q.oeil[1])? { unsafe { let c = &self.ctx; c.OMSetBlendState(&self.b_plein, None, !0); c.OMSetDepthStencilState(&self.d_rien, 0); c.IASetInputLayout(None); c.VSSetShader(&self.plein_v, None); c.PSSetShader(&self.jeuplein_f, None); c.Draw(3, 0); } } } self.fin(); return Ok(()); }
        unsafe { self.ctx.RSSetState(&self.r_double); }
        if let Some(t) = &q.trou { // le trou, moins ce qui est devant
            let cb = self.cb(&axes(t.lacet, q.tangage), q.champ, aspect); self.ecrire(&self.cb_image, &[cb])?; let o = t.oeil; let place = |p: [f64; 3]| std::array::from_fn(|i| (p[i] - o[i]) as f32); let mut p = vec![]; for m in &t.murs { let a = m.map(|x| x as f64); boite(&mut p, place, a, a.map(|x| x + 1.0), false, [0.0; 4]); }
            unsafe { self.ctx.OMSetBlendState(&self.b_muet, None, !0); self.ctx.OMSetDepthStencilState(&self.d_murs, 0); } self.blocs(&p)?;
            // Une niche derrière le plan plutôt qu'une feuille : le nez dans la porte, on ne passe pas à travers. Vue de l'intérieur seulement ; du côté opposé à l'œil, quelle que soit la face.
            let d = &t.porte; p.clear(); boite(&mut p, |x| place(d.la(x)), [-d.l / 2.0, 0.0, 0.0], [d.l / 2.0, d.h, 0.4 * q.cote], true, [0.0; 4]); let dedans: Vec<Point> = p.chunks(3).filter(|f| { let s = |a: [f32; 3], b: [f32; 3]| [a[0] - b[0], a[1] - b[1], a[2] - b[2]]; let (a, b) = (s(f[1].p, f[0].p), s(f[2].p, f[0].p)); let n = [a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]]; let m = place(d.la([0.0, d.h / 2.0, 0.2 * q.cote])); let k = |u: [f32; 3]| n[0] * u[0] + n[1] * u[1] + n[2] * u[2]; k(s(m, f[0].p)) * k(s([0.0; 3], f[0].p)) > 0.0 }).flatten().copied().collect();
            unsafe { self.ctx.OMSetDepthStencilState(&self.d_trou, 1); } self.blocs(&dedans)?; unsafe { self.ctx.ClearDepthStencilView(&self.toile.as_ref().unwrap().dsv, D3D11_CLEAR_DEPTH.0, tout, 0); }
        } else { unsafe { self.ctx.ClearDepthStencilView(&self.toile.as_ref().unwrap().dsv, (D3D11_CLEAR_DEPTH | D3D11_CLEAR_STENCIL).0, tout, 1); } }
        self.scene(v, q, aspect)?; self.fin(); Ok(())
    }

    fn scene(&mut self, v: *mut Visiteur, q: &Vue, aspect: f32) -> Result<()> {
        let mut i = Infos::default(); if !nx_visite_infos(v, &mut i) { return Ok(()); } let a = axes(q.lacet, q.tangage); let o = q.oeil; let mut cb = self.cb(&a, q.champ, aspect); let k = |c: [f32; 3]| [c[0], c[1], c[2], 0.0];
        cb.haut = k(i.haut); cb.horizon = k(i.horizon); cb.bas = k(i.bas); cb.brume = k(i.brume); cb.soleil = [0.0, -1.0, 0.0, 0.0]; cb.brume_l = [i.brume_debut, i.brume_fin.max(i.brume_debut + 1.0), 0.0, 0.0];
        if q.trou.is_some() { let n = q.arrivee.vers_la([0.0, 0.0, q.cote]); let e = q.arrivee.ici(o)[2] * q.cote; cb.plan = [n[0] as f32, n[1] as f32, n[2] as f32, e as f32]; } // rien de ce qui est en deçà de la porte
        let mut n = 0; let p = nx_lumieres(v, &mut n); let mut l = if n > 0 { unsafe { std::slice::from_raw_parts(p, n as usize) }.to_vec() } else { vec![] }; if let Some(s) = l.iter().find(|x| x.soleil != 0) { cb.soleil = k(s.p); cb.soleil_c = k(s.couleur.map(|x| x * s.force)); }
        let loin = |p: [f32; 3]| (0..3).map(|j| (p[j] as f64 - o[j]).powi(2)).sum::<f64>().sqrt() as f32; l.retain(|x| x.soleil == 0 && x.force > 0.0); l.sort_by(|x, y| (loin(x.p) / x.portee).total_cmp(&(loin(y.p) / y.portee))); l.truncate(LAMPES); cb.brume_l[2] = l.len() as f32;
        for (j, x) in l.iter().enumerate() { cb.lampe_p[j] = [(x.p[0] as f64 - o[0]) as f32, (x.p[1] as f64 - o[1]) as f32, (x.p[2] as f64 - o[2]) as f32, x.portee]; cb.lampe_c[j] = k(x.couleur.map(|c| c * x.force)); } self.ecrire(&self.cb_image, &[cb])?;
        unsafe { let c = &self.ctx; c.OMSetBlendState(&self.b_plein, None, !0); c.OMSetDepthStencilState(&self.d_ciel, 1); c.IASetInputLayout(None); c.VSSetShader(&self.plein_v, None); c.PSSetShader(&self.ciel_f, None); c.Draw(3, 0); }
        // Ce qui se voit, rangé par maille et par finesse : un dessin par sorte d'objet.
        let mut m = 0; let p = nx_mobiles(v, &mut m); let mobiles = if m > 0 { unsafe { std::slice::from_raw_parts(p, m as usize) }.to_vec() } else { vec![] }; let g = 1.0 / (q.champ.to_radians() / 2.0).tan() as f32; let mut tas: HashMap<(u32, u32, usize), Vec<Inst>> = HashMap::new();
        for x in self.fixes.iter().chain(&mobiles) { let Some(Some(f)) = self.formes.get(x.forme as usize) else { continue }; let mut t = x.m; for j in 0..3 { t[j * 4 + 3] = (t[j * 4 + 3] as f64 - o[j]) as f32; } let w: [f32; 3] = std::array::from_fn(|j| t[j * 4] * f.centre[0] + t[j * 4 + 1] * f.centre[1] + t[j * 4 + 2] * f.centre[2] + t[j * 4 + 3]); let e = (0..3).map(|j| t[j] * t[j] + t[4 + j] * t[4 + j] + t[8 + j] * t[8 + j]).fold(0f32, f32::max).sqrt(); let r = f.rayon * e; let s = |u: [f32; 3]| u[0] * w[0] + u[1] * w[1] + u[2] * w[2]; let z = s(a[2]);
            if z < -r || s(a[0]).abs() * g / aspect > z.max(0.0) + r * (1.0 + g / aspect) || s(a[1]).abs() * g > z.max(0.0) + r * (1.0 + g) { continue; } let d = (w[0] * w[0] + w[1] * w[1] + w[2] * w[2]).sqrt().max(0.01); let c = r * g / d; let niv = f.seuils.iter().position(|s| c >= *s).unwrap_or(f.seuils.len() - 1).min(f.seuils.len() - 1); tas.entry((x.forme, x.morceau, niv)).or_default().push(Inst { m: t, teinte: [x.teinte[0], x.teinte[1], x.teinte[2], 1.0], glisse: [x.glisse[0], x.glisse[1], 0.0, 0.0] }); }
        let mut cles: Vec<_> = tas.keys().copied().collect(); cles.sort(); let mut l = vec![]; let mut lots = vec![]; for k in cles { let t = &tas[&k]; lots.push((k, l.len() as u32, t.len() as u32)); l.extend_from_slice(t); }
        if l.len() as u32 > self.n_inst { self.n_inst = (l.len() as u32).next_power_of_two(); self.inst = tampon(&self.dev, D3D11_BIND_VERTEX_BUFFER, self.n_inst as usize * size_of::<Inst>(), None)?; } if !l.is_empty() { self.ecrire(&self.inst, &l)?; }
        unsafe { let c = &self.ctx; c.IASetInputLayout(&self.entree); c.VSSetShader(&self.forme_v, None); c.PSSetShader(&self.forme_f, None); }
        for fondu in [false, true] { unsafe { self.ctx.OMSetBlendState(if fondu { &self.b_fondu } else { &self.b_plein }, None, !0); self.ctx.OMSetDepthStencilState(if fondu { &self.d_fondu } else { &self.d_scene }, 1); }
            for ((f, mo, niv), d, n) in &lots { let f = self.formes[*f as usize].as_ref().unwrap(); let Some(Some(x)) = f.morceaux.get(*mo as usize).and_then(|m| m.get(*niv)) else { continue }; let mut pose = false;
                for p in &x.parts { let Some(m) = f.mats.get(p.mat).filter(|m| m.fondu == fondu) else { continue }; self.ecrire(&self.cb_mat, &[m.cb])?; unsafe { let c = &self.ctx; if !pose { pose = true; c.IASetVertexBuffers(0, 2, Some([Some(x.v.clone()), Some(self.inst.clone())].as_ptr()), Some([size_of::<Sommet>() as u32, size_of::<Inst>() as u32].as_ptr()), Some([0u32, 0].as_ptr())); c.IASetIndexBuffer(&x.i, DXGI_FORMAT_R32_UINT, 0); } c.RSSetState(if m.double { &self.r_double } else { &self.r_simple }); c.PSSetShaderResources(0, Some(&[self.images.get(m.image.max(0) as usize).cloned().flatten().filter(|_| m.image >= 0)])); c.DrawIndexedInstanced(p.n, *n, p.debut, 0, *d); } self.dessins += 1; } } }
        if q.jeu.is_some() { self.retour(q, o)?; } Ok(())
    }
    /// Une image du jeu : son coin et sa taille dans `t`.
    pub fn image_du_jeu(&mut self, t: &ID3D11Texture2D, b: &D3D11_BOX) -> Result<()> { let (l, h) = (b.right - b.left, b.bottom - b.top); unsafe {
        if !self.jeu.as_ref().is_some_and(|j| j.2 == l && j.3 == h) { let d = D3D11_TEXTURE2D_DESC { Width: l, Height: h, MipLevels: 1, ArraySize: 1, Format: DXGI_FORMAT_B8G8R8A8_UNORM, SampleDesc: DXGI_SAMPLE_DESC { Count: 1, Quality: 0 }, Usage: D3D11_USAGE_DEFAULT, BindFlags: D3D11_BIND_SHADER_RESOURCE.0 as u32, ..Default::default() }; let mut x = None; self.dev.CreateTexture2D(&d, None, Some(&mut x))?; let x = x.unwrap(); let mut s = None; self.dev.CreateShaderResourceView(&x, None, Some(&mut s))?; self.jeu = Some((x, s.unwrap(), l, h)); }
        self.ctx.CopySubresourceRegion(&self.jeu.as_ref().unwrap().0, 0, 0, 0, 0, t, 0, Some(b)); } Ok(()) }
    /// Quelques pixels de l'image du jeu, 8 × 8 carrés de 4, pour voir quand elle change.
    pub fn empreinte(&self) -> Result<Vec<u8>> { let Some((t, _, l, h)) = &self.jeu else { return Ok(vec![]) }; unsafe { let d = D3D11_TEXTURE2D_DESC { Width: 32, Height: 32, MipLevels: 1, ArraySize: 1, Format: DXGI_FORMAT_B8G8R8A8_UNORM, SampleDesc: DXGI_SAMPLE_DESC { Count: 1, Quality: 0 }, ..Default::default() }; let mut p = None; self.dev.CreateTexture2D(&d, None, Some(&mut p))?; let p = p.unwrap();
        for i in 0..64u32 { let (x, y) = (i % 8, i / 8); let (g, z) = ((2 * x + 1) * l / 16 - 2, (2 * y + 1) * h / 16 - 2); self.ctx.CopySubresourceRegion(&p, 0, x * 4, y * 4, 0, t, 0, Some(&D3D11_BOX { left: g, top: z, front: 0, right: g + 4, bottom: z + 4, back: 1 })); } lire_texture(&self.dev, &self.ctx, &p) } }
    /// De quoi retrouver, pour une direction vue de l'œil, le pixel de l'image du jeu. `tourne` : de notre repère au sien ; `sol` : la hauteur du sol comptée depuis l'œil. Faux sans image.
    fn viser_jeu(&self, c: &Cam, oeil: [f64; 3], tourne: impl Fn([f64; 3]) -> [f64; 3], sol: f64) -> Result<bool> {
        let Some((_, s, l, h)) = &self.jeu else { return Ok(false) }; let a = axes(c.lacet, c.tangage); let g = 1.0 / (c.champ.to_radians() / 2.0).tan(); let e: [f64; 3] = std::array::from_fn(|i| oeil[i] - c.oeil[i]); let b = [tourne([1.0, 0.0, 0.0]), tourne([0.0, 1.0, 0.0]), tourne([0.0, 0.0, 1.0])];
        let ligne = |v: [f32; 3], k: f64| { let s = |u: [f64; 3]| ((0..3).map(|i| v[i] as f64 * u[i]).sum::<f64>() * k) as f32; [s(b[0]), s(b[1]), s(b[2]), s(e)] };
        self.ecrire(&self.cb_jeu, &[CbJeu { m: [ligne(a[0], g * *h as f64 / *l as f64), ligne(a[1], g), ligne(a[2], 1.0)], sol: [(sol as f32).min(-0.05), 24.0, 0.5 / *l as f32, 0.5 / *h as f32] }])?; unsafe { self.ctx.PSSetShaderResources(0, Some(&[Some(s.clone())])); } Ok(true)
    }
    /// Vue de l'intérieur, la porte montre Minecraft ; sans image du jeu, un voile clair. Des deux faces.
    fn retour(&mut self, q: &Vue, o: [f64; 3]) -> Result<()> { let d: Passage = q.arrivee; let mut p = vec![]; let place = |x: [f64; 3]| { let x = d.la(x); std::array::from_fn(|i| (x[i] - o[i]) as f32) }; 
        let (porte, cam) = q.jeu.unwrap(); let cam = cam.filter(|_| self.jeu.is_some());
        if let Some(c) = &cam { let oeil = porte.la(d.ici(o)); self.viser_jeu(c, oeil, |v| porte.vers_la(d.vers_ici(v)), porte.p[1] - oeil[1])?; for i in [0, 1, 2, 0, 2, 3] { let (x, y) = [(-0.5, 0.0), (0.5, 0.0), (0.5, 1.0), (-0.5, 1.0)][i]; p.push(Point { p: place([x * d.l, y * d.h, 0.0]), c: [0.0; 4] }); }
            self.ecrire(&self.blocs, &p)?; unsafe { let c = &self.ctx; c.OMSetBlendState(&self.b_plein, None, !0); c.OMSetDepthStencilState(&self.d_scene, 1); c.RSSetState(&self.r_double); c.IASetInputLayout(&self.entree_bloc); c.IASetVertexBuffers(0, 1, Some(&Some(self.blocs.clone())), Some(&(size_of::<Point>() as u32)), Some(&0)); c.VSSetShader(&self.jeu_v, None); c.PSSetShader(&self.jeu_f, None); c.Draw(6, 0); } p.clear(); }
        else { boite(&mut p, place, [-d.l / 2.0, 0.0, -0.02], [d.l / 2.0, d.h, 0.0], false, [0.15, 0.5, 0.47, 0.55]); } let b = [0.25, 0.88, 0.82, 1.0]; for (x, y) in [([-d.l / 2.0 - 0.1, 0.0, -0.1], [-d.l / 2.0, d.h + 0.1, 0.1]), ([d.l / 2.0, 0.0, -0.1], [d.l / 2.0 + 0.1, d.h + 0.1, 0.1]), ([-d.l / 2.0, d.h, -0.1], [d.l / 2.0, d.h + 0.1, 0.1])] { boite(&mut p, place, x, y, false, b); } unsafe { self.ctx.OMSetBlendState(&self.b_fondu, None, !0); self.ctx.OMSetDepthStencilState(&self.d_fondu, 1); self.ctx.RSSetState(&self.r_double); } self.blocs(&p) }

    /// Notre toile telle quelle dans une image à nous (même taille).
    pub fn copier(&self, vers: &ID3D11Texture2D) { let t = self.toile.as_ref().unwrap(); unsafe { self.ctx.CopyResource(vers, &t.finie); } }
    /// Notre toile par-dessus l'image du jeu.
    pub fn poser(&self, vers: &ID3D11RenderTargetView) { let t = self.toile.as_ref().unwrap(); unsafe { let c = &self.ctx; c.ClearState(); c.OMSetRenderTargets(Some(&[Some(vers.clone())]), None); c.RSSetViewports(Some(&[D3D11_VIEWPORT { TopLeftX: 0.0, TopLeftY: 0.0, Width: t.l as f32, Height: t.h as f32, MinDepth: 0.0, MaxDepth: 1.0 }])); c.IASetPrimitiveTopology(D3D11_PRIMITIVE_TOPOLOGY_TRIANGLELIST); c.OMSetBlendState(&self.b_poser, None, !0); c.OMSetDepthStencilState(&self.d_rien, 0); c.RSSetState(&self.r_double); c.VSSetShader(&self.plein_v, None); c.PSSetShader(&self.poser_f, None); c.PSSetShaderResources(0, Some(&[Some(t.srv.clone())])); c.Draw(3, 0); c.OMSetRenderTargets(None, None); c.PSSetShaderResources(0, Some(&[None])); } }
    /// Notre toile, lue pour un essai : (largeur, hauteur, BGRA).
    pub fn lire(&self) -> Result<(u32, u32, Vec<u8>)> { let t = self.toile.as_ref().unwrap(); lire_texture(&self.dev, &self.ctx, &t.finie).map(|p| (t.l, t.h, p)) }
}
pub fn lire_texture(dev: &ID3D11Device, ctx: &ID3D11DeviceContext, t: &ID3D11Texture2D) -> Result<Vec<u8>> { unsafe { let mut d = D3D11_TEXTURE2D_DESC::default(); t.GetDesc(&mut d); d.Usage = D3D11_USAGE_STAGING; d.BindFlags = 0; d.MiscFlags = 0; d.CPUAccessFlags = D3D11_CPU_ACCESS_READ.0 as u32; let mut s = None; dev.CreateTexture2D(&d, None, Some(&mut s))?; let s = s.unwrap(); ctx.CopyResource(&s, t); let mut m = D3D11_MAPPED_SUBRESOURCE::default(); ctx.Map(&s, 0, D3D11_MAP_READ, 0, Some(&mut m))?; let mut r = vec![0u8; (d.Width * d.Height * 4) as usize]; for y in 0..d.Height as usize { std::ptr::copy_nonoverlapping((m.pData as *const u8).add(y * m.RowPitch as usize), r.as_mut_ptr().add(y * d.Width as usize * 4), d.Width as usize * 4); } ctx.Unmap(&s, 0); Ok(r) } }
/// Une image en BMP, pour regarder un essai.
pub fn bmp(chemin: &std::path::Path, l: u32, h: u32, bgra: &[u8]) -> std::io::Result<()> { let mut f = vec![b'B', b'M']; let n = l * h * 4; for x in [54 + n, 0, 54, 40, l, (-(h as i32)) as u32, 1 | 32 << 16, 0, n, 0, 0, 0, 0] { f.extend_from_slice(&x.to_le_bytes()); } f.extend_from_slice(bgra); std::fs::write(chemin, f) }
