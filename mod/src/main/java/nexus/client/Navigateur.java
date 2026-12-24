package nexus.client;

import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.*;
import net.minecraft.network.chat.Component;
import nexus.Prise;
import org.lwjgl.glfw.GLFW;

/** Le navigateur d'un ordinateur : une page chargée par le jeu du joueur (MCEF, comme au téléphone), jamais par le Linux ni par le serveur. Un ordinateur ne fait que proposer une adresse ; on dit oui une fois par site. */
public final class Navigateur extends Screen {
    private static final Set<String> SITES = new HashSet<>(); private final Screen avant; private final Telephone.Page page; private int x0, y0, l, h; private boolean dedans;
    private Navigateur(Screen avant, String u) { super(Component.empty()); this.avant = avant; page = Chromium.creer(); page.aller(u); }
    public static void proposer(Prise.Page p) {
        Minecraft mc = Minecraft.getInstance(); String u = p.adresse(); if (!(mc.screen instanceof OrdiEcran e) || !Prise.Page.sure(u)) return; String site = java.net.URI.create(u).getHost().toLowerCase(Locale.ROOT); if (SITES.contains(site)) { e.garde = true; ouvrir(e, u); return; }
        e.garde = true; mc.setScreen(new ConfirmScreen(oui -> { if (oui) { SITES.add(site); ouvrir(e, u); } else mc.setScreen(e); }, Component.literal("Ouvrir " + site + " ?"), Component.literal(u), Component.literal("Ouvrir"), Component.literal("Non")));
    }
    private static void ouvrir(OrdiEcran e, String u) { Minecraft mc = Minecraft.getInstance(); if (Telephone.possible()) mc.setScreen(new Navigateur(e, u)); else { mc.setScreen(e); ConfirmLinkScreen.confirmLinkNow(e, u); } }
    @Override protected void init() { x0 = 12; y0 = 22; l = width - 24; h = height - 34; double e = minecraft.getWindow().getGuiScale(); page.taille((int) (l * e), (int) (h * e), Math.max(1, l * e / 1280)); }
    @Override public boolean isPauseScreen() { return false; }
    @Override public void onClose() { minecraft.setScreen(avant); }
    @Override public void removed() { Telephone.rendre(page); }
    @Override public void render(GuiGraphics g, int mx, int my, float p) {
        super.render(g, mx, my, p); g.fill(x0 - 2, 4, x0 + l + 2, y0 + h + 2, 0xFF14161D); boolean la = page.pret() && page.panne() == null; if (la) page.dessiner(g, x0, y0, l, h); else g.drawCenteredString(font, page.pret() ? page.panne() : "Le navigateur démarre…", width / 2, height / 2, 0xFFE6E8F2);
        g.drawString(font, "◀", x0 + 4, 9, 0xFFE6E8F2); g.drawString(font, "↻", x0 + 22, 9, 0xFFE6E8F2); g.drawString(font, "Échap : retour à l'ordinateur", x0 + 42, 9, 0xFF8F98B4);
    }
    private boolean sur(double x, double y) { return page.pret() && page.panne() == null && x >= x0 && y >= y0 && x < x0 + l && y < y0 + h; }
    private int px(double x) { return (int) ((x - x0) * minecraft.getWindow().getGuiScale()); } private int py(double y) { return (int) ((y - y0) * minecraft.getWindow().getGuiScale()); }
    @Override public void mouseMoved(double x, double y) { if (sur(x, y) || dedans && page.pret()) page.souris(px(x), py(y)); }
    @Override public boolean mouseClicked(double x, double y, int b) { if (sur(x, y)) { dedans = true; page.bouton(px(x), py(y), b, true); return true; } if (y < y0 && page.pret()) { if (x < x0 + 18) page.retour(); else if (x < x0 + 38) page.recharger(); } return true; }
    @Override public boolean mouseReleased(double x, double y, int b) { if (dedans) { dedans = false; page.bouton(px(x), py(y), b, false); } return true; }
    @Override public boolean mouseScrolled(double x, double y, double dx, double dy) { if (sur(x, y)) page.molette(px(x), py(y), dy); return true; }
    @Override public boolean keyPressed(int k, int s, int m) { if (k == GLFW.GLFW_KEY_ESCAPE) { onClose(); return true; } if (page.pret()) page.touche(k, s, m, true); return true; }
    @Override public boolean keyReleased(int k, int s, int m) { if (page.pret()) page.touche(k, s, m, false); return true; }
    @Override public boolean charTyped(char c, int m) { if (page.pret()) page.lettre(c, m); return true; }
}
