//! La même porte, dans l'image du jeu. Chargée par un lanceur de mods (LeviLauncher : `preload-native`), jamais injectée de force.
//! Elle ne connaît rien de Minecraft : elle se place juste avant l'envoi de l'image à l'écran (DXGI Present), un endroit de Windows qui ne change pas d'une version du jeu à l'autre.
//! La place du joueur et la souris viennent de `nexus-bedrock --module`. Direct3D 11, ou 12 par D3D11On12.
#![cfg(windows)]
use nexus_bedrock::{dessin::Dessin, etat::*, fenetre::*, maintenant};
use serde_json::Value;
use std::{cell::Cell, collections::HashMap, ffi::c_void, net::UdpSocket, panic::{catch_unwind, AssertUnwindSafe}, sync::{atomic::{AtomicUsize, Ordering::SeqCst}, Mutex}};
use windows::{core::*, Win32::{Foundation::*, Graphics::{Direct3D::*, Direct3D11::*, Direct3D11on12::*, Direct3D12::*, Dxgi::{Common::*, *}}, System::{LibraryLoader::*, Memory::*, SystemServices::DLL_PROCESS_ATTACH}, UI::WindowsAndMessaging::*}};

type FPresent = unsafe extern "system" fn(*mut c_void, u32, u32) -> HRESULT;
type FPresent1 = unsafe extern "system" fn(*mut c_void, u32, u32, *const c_void) -> HRESULT;
type FTaille = unsafe extern "system" fn(*mut c_void, u32, u32, u32, i32, u32) -> HRESULT;
type FExecute = unsafe extern "system" fn(*mut c_void, u32, *const *mut c_void);
static PRESENT: AtomicUsize = AtomicUsize::new(0); static PRESENT1: AtomicUsize = AtomicUsize::new(0); static TAILLE: AtomicUsize = AtomicUsize::new(0); static EXECUTE: AtomicUsize = AtomicUsize::new(0);
static MOI: Mutex<Option<Moi>> = Mutex::new(None);
/// La dernière file directe qui a travaillé : celle de l'image.
static FILE12: Mutex<Option<Envoi<ID3D12CommandQueue>>> = Mutex::new(None);
struct Envoi<T>(T); unsafe impl<T> Send for Envoi<T> {}
thread_local! { static DEJA: Cell<bool> = const { Cell::new(false) }; }

enum Carte { Onze { etat: ID3DDeviceContextState }, Douze { on12: ID3D11On12Device, tampons: HashMap<u32, (ID3D11Resource, ID3D11RenderTargetView)> } }
struct Moi { etat: Etat, port: UdpSocket, dessin: Option<(usize, Dessin, Carte)>, panne: u32, images: u64 }
unsafe impl Send for Moi {}

unsafe fn remplacer(objet: *mut c_void, rang: usize, par: usize, garde: &AtomicUsize) { unsafe { let t = *(objet as *const *mut usize); let c = t.add(rang); if *c == par { return; } let mut p = PAGE_PROTECTION_FLAGS(0); if VirtualProtect(c as _, 8, PAGE_READWRITE, &mut p).is_err() { return; } garde.store(*c, SeqCst); *c = par; let _ = VirtualProtect(c as _, 8, p, &mut p); } }

unsafe extern "system" fn present(s: *mut c_void, n: u32, f: u32) -> HRESULT { unsafe { avant(s, f); std::mem::transmute::<usize, FPresent>(PRESENT.load(SeqCst))(s, n, f) } }
unsafe extern "system" fn present1(s: *mut c_void, n: u32, f: u32, p: *const c_void) -> HRESULT { unsafe { avant(s, f); std::mem::transmute::<usize, FPresent1>(PRESENT1.load(SeqCst))(s, n, f, p) } }
/// L'image change de taille : lâcher tout ce qui tient encore l'ancienne, sinon le jeu ne peut pas.
unsafe extern "system" fn taille(s: *mut c_void, n: u32, l: u32, h: u32, f: i32, d: u32) -> HRESULT { unsafe { if let Ok(mut m) = MOI.lock() { if let Some((_, q, Carte::Douze { tampons, .. })) = m.as_mut().and_then(|m| m.dessin.as_mut()) { tampons.clear(); q.ctx.ClearState(); q.ctx.Flush(); } } std::mem::transmute::<usize, FTaille>(TAILLE.load(SeqCst))(s, n, l, h, f, d) } }
unsafe extern "system" fn execute(q: *mut c_void, n: u32, l: *const *mut c_void) { unsafe {
    if !DEJA.with(|d| d.get()) { if let Some(x) = ID3D12CommandQueue::from_raw_borrowed(&q) { if x.GetDesc().Type == D3D12_COMMAND_LIST_TYPE_DIRECT { if let Ok(mut g) = FILE12.try_lock() { if g.as_ref().is_none_or(|g| g.0.as_raw() != q) { *g = Some(Envoi(x.clone())); } } } } }
    std::mem::transmute::<usize, FExecute>(EXECUTE.load(SeqCst))(q, n, l) } }

fn avant(s: *mut c_void, drapeaux: u32) {
    if drapeaux & DXGI_PRESENT_TEST.0 != 0 || DEJA.with(|d| d.replace(true)) { return; }
    let r = catch_unwind(AssertUnwindSafe(|| { let Ok(mut g) = MOI.lock() else { return }; let Some(m) = g.as_mut() else { return }; if m.panne > 3 { return; } let Some(s) = (unsafe { IDXGISwapChain::from_raw_borrowed(&s) }) else { return };
        if let Err(e) = m.image(s) { m.panne += 1; m.dessin = None; journal(&format!("image : {e}")); } }));
    if r.is_err() { journal("panique : le module s'arrête, le jeu continue"); } // le verrou empoisonné nous tait pour de bon
    DEJA.with(|d| d.set(false));
}
fn dossier() -> std::path::PathBuf { std::env::var_os("LOCALAPPDATA").map_or("nexus-bedrock".into(), |d| std::path::PathBuf::from(d).join("nexus-bedrock")) }
fn journal(t: &str) { use std::io::Write; if let Ok(mut f) = std::fs::OpenOptions::new().create(true).append(true).open(dossier().join("module.log")) { let _ = writeln!(f, "{:.0} {t}", maintenant()); } }

impl Moi {
    fn image(&mut self, s: &IDXGISwapChain) -> Result<()> { unsafe {
        let mut b = [0u8; 65536]; while let Ok((n, _)) = self.port.recv_from(&mut b) { if let Ok(m) = serde_json::from_slice::<Value>(&b[..n]) { self.etat.message(&m); } }
        let d = s.GetDesc()?; let joue = joue(d.OutputWindow); let vue = self.etat.image(maintenant(), if joue { touches() } else { Touches::default() });
        for r in self.etat.reponses.drain(..) { let _ = self.port.send_to(r.to_string().as_bytes(), "127.0.0.1:26790"); }
        let Some(vue) = vue.filter(|_| joue) else { return Ok(()) };
        let cle = s.as_raw() as usize; if self.dessin.as_ref().is_none_or(|x| x.0 != cle) { self.dessin = None; self.dessin = ouvrir(s)?.map(|(d, c)| (cle, d, c)); }
        let Some((_, q, carte)) = &mut self.dessin else { return Ok(()) }; let (l, h) = (d.BufferDesc.Width, d.BufferDesc.Height);
        match carte {
            Carte::Onze { etat } => { let c: ID3D11DeviceContext1 = q.ctx.cast()?; let mut jeu = None; c.SwapDeviceContextState(&*etat, Some(&mut jeu)); let r: Result<()> = (|| { q.vue(self.etat.visite, Some(&vue), l, h)?; let t: ID3D11Texture2D = s.GetBuffer(0)?; let mut v = None; q.dev.CreateRenderTargetView(&t, None, Some(&mut v))?; q.poser(&v.unwrap()); q.ctx.ClearState(); Ok(()) })(); if let Some(j) = &jeu { c.SwapDeviceContextState(j, None); } r?; }
            Carte::Douze { on12, tampons } => {
                q.vue(self.etat.visite, Some(&vue), l, h)?; let i = s.cast::<IDXGISwapChain3>()?.GetCurrentBackBufferIndex();
                if !tampons.contains_key(&i) { let t: ID3D12Resource = s.GetBuffer(i)?; let f = D3D11_RESOURCE_FLAGS { BindFlags: D3D11_BIND_RENDER_TARGET.0 as u32, ..Default::default() }; let mut r: Option<ID3D11Resource> = None; on12.CreateWrappedResource(&t, &f, D3D12_RESOURCE_STATE_PRESENT, D3D12_RESOURCE_STATE_PRESENT, &mut r)?; let r = r.unwrap(); let mut v = None; q.dev.CreateRenderTargetView(&r, None, Some(&mut v))?; tampons.insert(i, (r, v.unwrap())); }
                let (r, v) = &tampons[&i]; let r = [Some(r.clone())]; on12.AcquireWrappedResources(&r); q.poser(v); on12.ReleaseWrappedResources(&r); q.ctx.Flush();
            }
        }
        self.images += 1; if self.images == 1 { journal(&format!("première image, {l} × {h}, {:?}", d.BufferDesc.Format)); } Ok(())
    } }
}
/// Le même dessin sur la carte du jeu. Rien tant que sa file Direct3D 12 n'a pas été vue.
fn ouvrir(s: &IDXGISwapChain) -> Result<Option<(Dessin, Carte)>> { unsafe {
    if let Ok(d) = s.GetDevice::<ID3D11Device1>() { let mut e = None; d.CreateDeviceContextState(0, &[d.GetFeatureLevel()], D3D11_SDK_VERSION, &ID3D11Device::IID, None, Some(&mut e))?; journal("Direct3D 11"); let d: ID3D11Device = d.cast()?; return Ok(Some((Dessin::new(&d)?, Carte::Onze { etat: e.unwrap() }))); }
    let d: ID3D12Device = s.GetDevice()?; let Some(f) = FILE12.lock().unwrap().as_ref().map(|f| f.0.clone()) else { return Ok(None) };
    let mut onze = None; D3D11On12CreateDevice(&d, D3D11_CREATE_DEVICE_BGRA_SUPPORT.0, Some(&[D3D_FEATURE_LEVEL_11_0]), Some(&[Some(f.cast::<IUnknown>()?)]), 0, Some(&mut onze), None, None)?; let onze = onze.unwrap(); journal("Direct3D 12, par D3D11On12"); Ok(Some((Dessin::new(&onze)?, Carte::Douze { on12: onze.cast()?, tampons: HashMap::new() })))
} }

/// Une chaîne d'images et une file à nous, juste pour lire où sont leurs fonctions ; elles sont les mêmes pour tout le programme.
fn accrocher() -> Result<()> { unsafe {
    let dev = carte()?; let i = GetModuleHandleW(None)?; let c = w!("NexusRien"); unsafe extern "system" fn f(w: HWND, m: u32, a: WPARAM, l: LPARAM) -> LRESULT { unsafe { DefWindowProcW(w, m, a, l) } } RegisterClassW(&WNDCLASSW { lpfnWndProc: Some(f), hInstance: i.into(), lpszClassName: c, ..Default::default() });
    let w = CreateWindowExW(WINDOW_EX_STYLE(0), c, None, WS_POPUP, 0, 0, 16, 16, None, None, Some(i.into()), None)?; let usine: IDXGIFactory2 = dev.cast::<IDXGIDevice>()?.GetAdapter()?.GetParent()?;
    let desc = DXGI_SWAP_CHAIN_DESC1 { Width: 16, Height: 16, Format: DXGI_FORMAT_R8G8B8A8_UNORM, SampleDesc: DXGI_SAMPLE_DESC { Count: 1, Quality: 0 }, BufferUsage: DXGI_USAGE_RENDER_TARGET_OUTPUT, BufferCount: 2, SwapEffect: DXGI_SWAP_EFFECT_FLIP_SEQUENTIAL, ..Default::default() };
    let s = match usine.CreateSwapChainForHwnd(&dev, w, &desc, None, None) { Ok(s) => s, Err(_) => usine.CreateSwapChainForComposition(&dev, &desc, None)? }; // hors de l'écran, pas de fenêtre qui vaille
    let mut d12: Option<ID3D12Device> = None; if D3D12CreateDevice(None, D3D_FEATURE_LEVEL_11_0, &mut d12).is_ok() { let q: ID3D12CommandQueue = d12.unwrap().CreateCommandQueue(&D3D12_COMMAND_QUEUE_DESC { Type: D3D12_COMMAND_LIST_TYPE_DIRECT, ..Default::default() })?; remplacer(q.as_raw(), 10, execute as *const () as usize, &EXECUTE); }
    let p = s.as_raw(); remplacer(p, 13, taille as *const () as usize, &TAILLE); remplacer(p, 22, present1 as *const () as usize, &PRESENT1); remplacer(p, 8, present as *const () as usize, &PRESENT); drop(s); let _ = DestroyWindow(w); Ok(())
} }

#[no_mangle] extern "system" fn DllMain(_: HINSTANCE, quoi: u32, _: *mut c_void) -> BOOL {
    if quoi == DLL_PROCESS_ATTACH { std::thread::spawn(|| { let _ = std::fs::create_dir_all(dossier()); let port = match UdpSocket::bind("127.0.0.1:26791") { Ok(p) => p, Err(e) => return journal(&format!("port : {e}")) }; let _ = port.set_nonblocking(true);
        *MOI.lock().unwrap() = Some(Moi { etat: Etat::new(&dossier(), true), port, dessin: None, panne: 0, images: 0 }); match accrocher() { Ok(()) => journal("prêt"), Err(e) => journal(&format!("accroche : {e}")) } }); } true.into()
}
