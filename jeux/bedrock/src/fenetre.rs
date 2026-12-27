//! Windows autour du dessin : la souris brute, les touches, la fenêtre du jeu, la nôtre par-dessus.
use crate::{etat::Touches, maintenant};
use std::sync::mpsc::{channel, Receiver, Sender};
use windows::{core::*, Win32::{Foundation::*, Graphics::{Direct3D::*, Direct3D11::*, DirectComposition::*, Dxgi::{Common::*, *}, Gdi::ClientToScreen}, System::LibraryLoader::GetModuleHandleW, UI::{HiDpi::*, Input::{KeyboardAndMouse::*, *}, WindowsAndMessaging::*}}};

pub fn echelle_reelle() { unsafe { let _ = SetProcessDpiAwarenessContext(DPI_AWARENESS_CONTEXT_PER_MONITOR_AWARE_V2); } }
pub fn carte() -> Result<ID3D11Device> { let mut d = None; unsafe { D3D11CreateDevice(None, D3D_DRIVER_TYPE_HARDWARE, HMODULE::default(), D3D11_CREATE_DEVICE_BGRA_SUPPORT, Some(&[D3D_FEATURE_LEVEL_11_0]), D3D11_SDK_VERSION, Some(&mut d), None, None)?; } Ok(d.unwrap()) }

thread_local! { static VERS: std::cell::RefCell<Option<Sender<(f64, f64, f64)>>> = const { std::cell::RefCell::new(None) }; }
extern "system" fn recoit(w: HWND, m: u32, a: WPARAM, l: LPARAM) -> LRESULT { unsafe {
    if m == WM_INPUT { let mut r = RAWINPUT::default(); let mut n = size_of::<RAWINPUT>() as u32; if GetRawInputData(HRAWINPUT(l.0 as _), RID_INPUT, Some(&mut r as *mut _ as _), &mut n, size_of::<RAWINPUTHEADER>() as u32) != u32::MAX && r.header.dwType == RIM_TYPEMOUSE.0 { let s = r.data.mouse; if s.usFlags.0 & MOUSE_MOVE_ABSOLUTE.0 == 0 && (s.lLastX != 0 || s.lLastY != 0) { VERS.with(|v| if let Some(v) = &*v.borrow() { let _ = v.send((maintenant(), s.lLastX as f64, s.lLastY as f64)); }); } } }
    DefWindowProcW(w, m, a, l) } }
/// Les mouvements de la souris, sans la prendre au jeu : il garde le premier plan et la reçoit aussi. (heure, x, y)
pub fn souris() -> Receiver<(f64, f64, f64)> { let (tx, rx) = channel(); std::thread::spawn(move || unsafe { VERS.with(|v| *v.borrow_mut() = Some(tx)); let i = GetModuleHandleW(None).unwrap(); let c = w!("NexusSouris"); RegisterClassW(&WNDCLASSW { lpfnWndProc: Some(recoit), hInstance: i.into(), lpszClassName: c, ..Default::default() });
    let Ok(f) = CreateWindowExW(WINDOW_EX_STYLE(0), c, None, WINDOW_STYLE(0), 0, 0, 0, 0, Some(HWND_MESSAGE), None, Some(i.into()), None) else { return }; let _ = RegisterRawInputDevices(&[RAWINPUTDEVICE { usUsagePage: 1, usUsage: 2, dwFlags: RIDEV_INPUTSINK, hwndTarget: f }], size_of::<RAWINPUTDEVICE>() as u32); let mut m = MSG::default(); while GetMessageW(&mut m, None, 0, 0).as_bool() { DispatchMessageW(&m); } }); rx }
/// Les touches par leur place sur le clavier (ZQSD ou WASD, c'est pareil), lues sans les prendre au jeu. F8 : rentrer.
pub fn touches() -> Touches { let bas = |sc: u32| unsafe { let v = MapVirtualKeyW(sc, MAPVK_VSC_TO_VK); GetAsyncKeyState(v as i32) as u16 & 0x8000 != 0 }; let vk = |v: VIRTUAL_KEY| unsafe { GetAsyncKeyState(v.0 as i32) as u16 & 0x8000 != 0 }; let d = |a: bool, b: bool| a as i32 as f32 - b as i32 as f32;
    Touches { avance: d(bas(0x11), bas(0x1F)), cote: d(bas(0x1E), bas(0x20)), saut: vk(VK_SPACE), course: vk(VK_CONTROL), agir: bas(0x12) || vk(VK_RBUTTON), rentrer: vk(VK_F8) } }

/// Un essai hors de l'écran (NEXUS_ESSAI=1) : personne devant, pas de premier plan.
pub fn essai() -> bool { static E: std::sync::OnceLock<bool> = std::sync::OnceLock::new(); *E.get_or_init(|| std::env::var_os("NEXUS_ESSAI").is_some()) }
/// La fenêtre dont le titre est exactement celui-là.
pub fn jeu(titre: &str) -> Option<HWND> { let t: Vec<u16> = titre.encode_utf16().chain([0]).collect(); unsafe { FindWindowW(None, PCWSTR(t.as_ptr())).ok() } }
/// Sa surface à l'écran : (x, y, largeur, hauteur).
pub fn surface(w: HWND) -> Option<(i32, i32, u32, u32)> { unsafe { let mut r = RECT::default(); let mut p = POINT::default(); if IsIconic(w).as_bool() { return None; } GetClientRect(w, &mut r).ok()?; ClientToScreen(w, &mut p).as_bool().then_some(())?; (r.right > 16 && r.bottom > 16).then_some((p.x, p.y, r.right as u32, r.bottom as u32)) } }
/// Le joueur joue : le jeu est devant et tient la souris. Un menu ouvert la montre.
pub fn joue(w: HWND) -> bool { if essai() { return true; } unsafe { let mut c = CURSORINFO { cbSize: size_of::<CURSORINFO>() as u32, ..Default::default() }; GetForegroundWindow() == w && GetCursorInfo(&mut c).is_ok() && c.flags.0 & CURSOR_SHOWING.0 == 0 } }

/// Une fenêtre transparente posée sur le jeu : ni clic, ni premier plan, ni barre des tâches.
pub struct Dessus { pub w: HWND, dev: ID3D11Device, chaine: IDXGISwapChain1, comp: IDCompositionDevice, _cible: IDCompositionTarget, _visuel: IDCompositionVisual, ou: (i32, i32, u32, u32), vue: bool }
impl Dessus {
    pub fn new(dev: &ID3D11Device) -> Result<Dessus> { unsafe {
        let i = GetModuleHandleW(None)?; let c = w!("NexusDessus"); extern "system" fn f(w: HWND, m: u32, a: WPARAM, l: LPARAM) -> LRESULT { if m == WM_NCHITTEST { return LRESULT(HTTRANSPARENT as isize); } unsafe { DefWindowProcW(w, m, a, l) } } RegisterClassW(&WNDCLASSW { lpfnWndProc: Some(f), hInstance: i.into(), lpszClassName: c, ..Default::default() });
        let w = CreateWindowExW(WS_EX_NOREDIRECTIONBITMAP | WS_EX_LAYERED | WS_EX_TRANSPARENT | WS_EX_TOPMOST | WS_EX_NOACTIVATE | WS_EX_TOOLWINDOW, c, w!("nexus"), WS_POPUP, 0, 0, 64, 64, None, None, Some(i.into()), None)?;
        SetLayeredWindowAttributes(w, COLORREF(0), 255, LWA_ALPHA)?;
        let dx: IDXGIDevice1 = dev.cast()?; dx.SetMaximumFrameLatency(1)?; let usine: IDXGIFactory2 = dx.GetAdapter()?.GetParent()?;
        let chaine = usine.CreateSwapChainForComposition(dev, &DXGI_SWAP_CHAIN_DESC1 { Width: 64, Height: 64, Format: DXGI_FORMAT_B8G8R8A8_UNORM, SampleDesc: DXGI_SAMPLE_DESC { Count: 1, Quality: 0 }, BufferUsage: DXGI_USAGE_RENDER_TARGET_OUTPUT, BufferCount: 2, Scaling: DXGI_SCALING_STRETCH, SwapEffect: DXGI_SWAP_EFFECT_FLIP_SEQUENTIAL, AlphaMode: DXGI_ALPHA_MODE_PREMULTIPLIED, ..Default::default() }, None)?;
        let comp: IDCompositionDevice = DCompositionCreateDevice(&dx)?; let cible = comp.CreateTargetForHwnd(w, true)?; let visuel = comp.CreateVisual()?; visuel.SetContent(&chaine)?; cible.SetRoot(&visuel)?; comp.Commit()?;
        Ok(Dessus { w, dev: dev.clone(), chaine, comp, _cible: cible, _visuel: visuel, ou: (0, 0, 64, 64), vue: false })
    } }
    pub fn placer(&mut self, ou: (i32, i32, u32, u32)) -> Result<()> { if self.ou == ou { return Ok(()); } unsafe { if (self.ou.2, self.ou.3) != (ou.2, ou.3) { self.chaine.ResizeBuffers(0, ou.2, ou.3, DXGI_FORMAT_UNKNOWN, DXGI_SWAP_CHAIN_FLAG(0))?; } SetWindowPos(self.w, Some(HWND_TOPMOST), ou.0, ou.1, ou.2 as i32, ou.3 as i32, SWP_NOACTIVATE)?; self.comp.Commit()?; } self.ou = ou; Ok(()) }
    pub fn montrer(&mut self, on: bool) { if self.vue != on { self.vue = on; unsafe { let _ = ShowWindow(self.w, if on { SW_SHOWNOACTIVATE } else { SW_HIDE }); } } }
    pub fn image(&self, d: &crate::dessin::Dessin) -> Result<()> { unsafe { let t: ID3D11Texture2D = self.chaine.GetBuffer(0)?; d.copier(&t); self.chaine.Present(1, DXGI_PRESENT(0)).ok() } }
    pub fn messages(&self) { unsafe { let mut m = MSG::default(); while PeekMessageW(&mut m, None, 0, 0, PM_REMOVE).as_bool() { DispatchMessageW(&m); } } }
    pub fn carte_perdue(&self) -> bool { unsafe { self.dev.GetDeviceRemovedReason().is_err() } }
}
