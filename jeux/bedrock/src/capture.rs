//! L'image de la fenêtre du jeu, prise par Windows (Windows.Graphics.Capture) : la fenêtre elle-même, pas l'écran. La nôtre, posée dessus, n'y est donc jamais.
//! Seulement pendant une visite, et l'image ne quitte pas la carte graphique.
use crate::maintenant;
use windows::{core::*, Graphics::{Capture::*, DirectX::{Direct3D11::IDirect3DDevice, DirectXPixelFormat}, SizeInt32}, Win32::{Foundation::*, Graphics::{Direct3D11::*, Dwm::*, Dxgi::*, Gdi::ClientToScreen}, System::{Performance::*, WinRT::{Direct3D11::*, Graphics::Capture::*, *}}, UI::WindowsAndMessaging::*}};

pub struct Capture { w: HWND, dev: IDirect3DDevice, bac: Direct3D11CaptureFramePool, prise: GraphicsCaptureSession, taille: SizeInt32 }
impl Capture {
    pub fn new(d: &ID3D11Device, w: HWND) -> Result<Capture> { unsafe {
        let _ = RoInitialize(RO_INIT_MULTITHREADED); let dev: IDirect3DDevice = CreateDirect3D11DeviceFromDXGIDevice(&d.cast::<IDXGIDevice>()?)?.cast()?;
        let objet: GraphicsCaptureItem = factory::<GraphicsCaptureItem, IGraphicsCaptureItemInterop>()?.CreateForWindow(w)?; let taille = objet.Size()?;
        let bac = Direct3D11CaptureFramePool::CreateFreeThreaded(&dev, DirectXPixelFormat::B8G8R8A8UIntNormalized, 2, taille)?; let prise = bac.CreateCaptureSession(&objet)?;
        // Sans le pointeur, et sans le liseré jaune là où Windows permet de l'ôter.
        let _ = prise.SetIsCursorCaptureEnabled(false); let _ = prise.SetIsBorderRequired(false); prise.StartCapture()?; Ok(Capture { w, dev, bac, prise, taille })
    } }
    pub fn de(&self, w: HWND) -> bool { self.w == w }
    /// La dernière image s'il y en a une nouvelle : la texture, le coin et la taille de ce que dessine le jeu (sans la barre de titre), et l'heure de l'image (ms).
    pub fn image(&mut self) -> Result<Option<(Direct3D11CaptureFrame, ID3D11Texture2D, D3D11_BOX, f64)>> { unsafe {
        let mut f = None; while let Ok(x) = self.bac.TryGetNextFrame() { f = Some(x); } let Some(f) = f else { return Ok(None) }; let t = f.ContentSize()?;
        if (t.Width, t.Height) != (self.taille.Width, self.taille.Height) { self.taille = t; drop(f); self.bac.Recreate(&self.dev, DirectXPixelFormat::B8G8R8A8UIntNormalized, 2, t)?; return Ok(None); }
        let x: ID3D11Texture2D = f.Surface()?.cast::<IDirect3DDxgiInterfaceAccess>()?.GetInterface()?; let mut d = D3D11_TEXTURE2D_DESC::default(); x.GetDesc(&mut d);
        let (mut c, mut b, mut p) = (RECT::default(), RECT::default(), POINT::default()); GetClientRect(self.w, &mut c)?; if !ClientToScreen(self.w, &mut p).as_bool() { return Ok(None); } DwmGetWindowAttribute(self.w, DWMWA_EXTENDED_FRAME_BOUNDS, &mut b as *mut _ as _, size_of::<RECT>() as u32)?;
        let (g, h) = ((p.x - b.left).max(0) as u32, (p.y - b.top).max(0) as u32); let (r, z) = ((g + c.right as u32).min(t.Width as u32).min(d.Width), (h + c.bottom as u32).min(t.Height as u32).min(d.Height)); if r < g + 16 || z < h + 16 { return Ok(None); }
        let (mut n, mut q) = (0i64, 0i64); QueryPerformanceCounter(&mut n)?; QueryPerformanceFrequency(&mut q)?; let age = n as f64 * 1000.0 / q as f64 - f.SystemRelativeTime()?.Duration as f64 / 10_000.0;
        Ok(Some((f, x, D3D11_BOX { left: g, top: h, front: 0, right: r, bottom: z, back: 1 }, maintenant() - age.clamp(0.0, 500.0))))
    } }
}
impl Drop for Capture { fn drop(&mut self) { let _ = self.prise.Close(); let _ = self.bac.Close(); } }
