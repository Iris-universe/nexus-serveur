package nexus.client;

import com.cinemamod.mcef.*;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import org.cef.browser.*;
import org.cef.handler.*;

/** Une page web dans MCEF : celle du téléphone, celle du mur. Cette classe n'est chargée que si MCEF est là. */
final class Chromium implements Telephone.Page {
    private static boolean branche; /** La dernière page de chacun, gardée quand il se ferme. */ private static final Map<String, String> ADRESSES = new java.util.concurrent.ConcurrentHashMap<>(); private static final List<Chromium> OUVERTES = new java.util.concurrent.CopyOnWriteArrayList<>();
    private final String qui; private volatile String adresse, panne; private volatile MCEFBrowser b; private int l = 1, h = 1; private double zoom = 1;
    private Chromium(String q) { qui = q; adresse = ADRESSES.getOrDefault(q, Telephone.ACCUEIL); }
    private static Chromium de(CefBrowser c) { for (Chromium x : OUVERTES) if (x.b == c) return x; return null; }
    private void note(String u) { adresse = u; ADRESSES.put(qui, u); }

    /** @param qui le téléphone, ou le mur : chacun sa page */ static Telephone.Page creer(String qui) { return new Chromium(qui); }
    @Override public boolean pret() {
        if (b != null) return true; if (!nexus.client.aisance.Paresse.pret()) return false; brancher(); panne = null; b = MCEF.createBrowser(adresse, false); OUVERTES.add(this); regler(); return true;
    }
    private static boolean web(String u) { return u != null && (u.startsWith("https://") || u.equals("about:blank")); }
    private static void brancher() {
        if (branche) return; branche = true;
        MCEF.getClient().addLoadHandler(new CefLoadHandlerAdapter() {
            @Override public void onLoadError(CefBrowser c, CefFrame f, ErrorCode e, String t, String u) { Chromium x = de(c); if (x != null && f.isMain() && e != ErrorCode.ERR_ABORTED) { if (web(u)) x.note(u); x.panne = "La page ne répond pas"; } }
            @Override public void onLoadStart(CefBrowser c, CefFrame f, org.cef.network.CefRequest.TransitionType t) { Chromium x = de(c); if (x != null && f.isMain() && web(f.getURL())) x.note(f.getURL()); }
            @Override public void onLoadEnd(CefBrowser c, CefFrame f, int code) { Chromium x = de(c); if (x == null || !f.isMain()) return; Minecraft.getInstance().execute(() -> { if (c == x.b) c.setZoomLevel(x.niveau); }); f.executeJavaScript(FIN, "", 0); }
        });
        // un lien qui ouvre une fenêtre s'ouvre dans le téléphone
        MCEF.getClient().getHandle().addLifeSpanHandler(new CefLifeSpanHandlerAdapter() { @Override public boolean onBeforePopup(CefBrowser c, CefFrame f, String u, String n) { if (web(u)) c.loadURL(u); return true; } });
    }
    /** Un téléphone n'a pas de barres de défilement. */
    private static final String FIN = "{const s=document.createElement('style');s.textContent='::-webkit-scrollbar{width:0;height:0}';document.head.append(s)}";
    private volatile double niveau;
    private void regler() { niveau = Math.log(zoom) / Math.log(1.2); if (b != null) { b.resize(l, h); b.setZoomLevel(niveau); } }
    @Override public String panne() { return b == null && nexus.client.aisance.Paresse.panne() != null ? nexus.client.aisance.Paresse.panne() : panne; }
    @Override public String attente() { return nexus.client.aisance.Paresse.attente(); }
    @Override public void taille(int l, int h, double z) { this.l = Math.max(1, l); this.h = Math.max(1, h); zoom = z; regler(); }
    @Override public void aller(String u) { panne = null; if (b != null) b.loadURL(u); else note(u); }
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
    @Override public void fermer() { if (b != null) { OUVERTES.remove(this); b.close(); b = null; } }
    @Override public int texture() { return b == null ? 0 : b.getRenderer().getTextureID(); }
    @Override public void dessiner(GuiGraphics g, int x, int y, int l, int h) {
        int t = b.getRenderer().getTextureID(); if (t == 0) return; g.flush(); RenderSystem.disableDepthTest(); RenderSystem.setShader(GameRenderer::getPositionTexColorShader); RenderSystem.setShaderTexture(0, t); RenderSystem.setShaderColor(1, 1, 1, 1);
        var m = g.pose().last().pose(); BufferBuilder q = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
        q.addVertex(m, x, y + h, 0).setUv(0, 1).setColor(-1); q.addVertex(m, x + l, y + h, 0).setUv(1, 1).setColor(-1); q.addVertex(m, x + l, y, 0).setUv(1, 0).setColor(-1); q.addVertex(m, x, y, 0).setUv(0, 0).setColor(-1); BufferUploader.drawWithShader(q.buildOrThrow()); RenderSystem.setShaderTexture(0, 0); RenderSystem.enableDepthTest();
    }
}
