package nexus.client;

import com.cinemamod.mcef.*;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import org.cef.browser.*;
import org.cef.handler.*;

/** La page du téléphone dans MCEF. Cette classe n'est chargée que si MCEF est là. */
final class Chromium implements Telephone.Page {
    private static boolean branche; private static volatile String adresse = Telephone.ACCUEIL, panne; private static MCEFBrowser b;
    private int l = 1, h = 1; private double zoom = 1;

    static Telephone.Page creer() { return new Chromium(); }
    @Override public boolean pret() {
        if (b != null) return true; if (!MCEF.isInitialized()) return false; brancher(); panne = null; b = MCEF.createBrowser(adresse, false); regler(); return true;
    }
    private static boolean web(String u) { return u != null && (u.startsWith("https://") || u.equals("about:blank")); }
    private static void brancher() {
        if (branche) return; branche = true;
        MCEF.getClient().addLoadHandler(new CefLoadHandlerAdapter() {
            @Override public void onLoadError(CefBrowser c, CefFrame f, ErrorCode e, String t, String u) { if (c == b && f.isMain() && e != ErrorCode.ERR_ABORTED) { if (web(u)) adresse = u; panne = "La page ne répond pas"; } }
            @Override public void onLoadStart(CefBrowser c, CefFrame f, org.cef.network.CefRequest.TransitionType t) { if (c == b && f.isMain() && web(f.getURL())) adresse = f.getURL(); }
            @Override public void onLoadEnd(CefBrowser c, CefFrame f, int code) { if (c == b && f.isMain()) Minecraft.getInstance().execute(() -> { if (c == b) c.setZoomLevel(niveau); }); if (c == b && f.isMain()) f.executeJavaScript(FIN, "", 0); }
        });
        // un lien qui ouvre une fenêtre s'ouvre dans le téléphone
        MCEF.getClient().getHandle().addLifeSpanHandler(new CefLifeSpanHandlerAdapter() { @Override public boolean onBeforePopup(CefBrowser c, CefFrame f, String u, String n) { if (web(u)) c.loadURL(u); return true; } });
    }
    /** Un téléphone n'a pas de barres de défilement. */
    private static final String FIN = "{const s=document.createElement('style');s.textContent='::-webkit-scrollbar{width:0;height:0}';document.head.append(s)}";
    private static volatile double niveau;
    private void regler() { niveau = Math.log(zoom) / Math.log(1.2); if (b != null) { b.resize(l, h); b.setZoomLevel(niveau); } }
    @Override public String panne() { return panne; }
    @Override public void taille(int l, int h, double z) { this.l = Math.max(1, l); this.h = Math.max(1, h); zoom = z; regler(); }
    @Override public void aller(String u) { panne = null; if (b != null) b.loadURL(u); else adresse = u; }
    @Override public void retour() { panne = null; if (b.canGoBack()) b.goBack(); }
    @Override public void recharger() { if (panne != null) aller(adresse); else b.reload(); }
    @Override public void souris(int x, int y) { b.sendMouseMove(x, y); }
    @Override public void bouton(int x, int y, int n, boolean bas) { if (bas) { b.sendMousePress(x, y, n); b.setFocus(true); } else b.sendMouseRelease(x, y, n); }
    @Override public void molette(int x, int y, double d) { b.sendMouseWheel(x, y, d, 0); }
    @Override public void touche(int k, int s, int m, boolean bas) { b.setFocus(true);
        // coller : le presse-papiers du jeu, le même sur tous les systèmes
        if (net.minecraft.client.gui.screens.Screen.isPaste(k)) { if (bas) { String t = Minecraft.getInstance().keyboardHandler.getClipboard(); for (int i = 0; i < Math.min(t.length(), 10_000); i++) b.sendKeyTyped(t.charAt(i) == '\n' ? '\r' : t.charAt(i), 0); } return; }
        if (bas) { b.sendKeyPress(k, s, m); if (k == org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER || k == org.lwjgl.glfw.GLFW.GLFW_KEY_KP_ENTER) b.sendKeyTyped('\r', m); /* le jeu n'envoie pas de lettre pour Entrée */ } else b.sendKeyRelease(k, s, m); }
    @Override public void lettre(char c, int m) { if (c != 0) { b.setFocus(true); b.sendKeyTyped(c, m); } }
    @Override public void fermer() { if (b != null) { b.close(); b = null; } }
    @Override public void dessiner(GuiGraphics g, int x, int y, int l, int h) {
        int t = b.getRenderer().getTextureID(); if (t == 0) return; g.flush(); RenderSystem.disableDepthTest(); RenderSystem.setShader(GameRenderer::getPositionTexColorShader); RenderSystem.setShaderTexture(0, t); RenderSystem.setShaderColor(1, 1, 1, 1);
        var m = g.pose().last().pose(); BufferBuilder q = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
        q.addVertex(m, x, y + h, 0).setUv(0, 1).setColor(-1); q.addVertex(m, x + l, y + h, 0).setUv(1, 1).setColor(-1); q.addVertex(m, x + l, y, 0).setUv(1, 0).setColor(-1); q.addVertex(m, x, y, 0).setUv(0, 0).setColor(-1); BufferUploader.drawWithShader(q.buildOrThrow()); RenderSystem.setShaderTexture(0, 0); RenderSystem.enableDepthTest();
    }
}
