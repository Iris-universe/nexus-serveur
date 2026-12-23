package nexus.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.*;
import net.neoforged.fml.ModList;
import org.lwjgl.glfw.GLFW;

/** Le téléphone en main : la vraie page de xerboxion.org, dans un navigateur du jeu (MCEF). Sans lui, un bouton ouvre celui de l'ordinateur. */
public final class Telephone extends Ecrans.Base {
    public static final String ACCUEIL = System.getProperty("nexus.telephone", "https://xerboxion.org/"); private static final int LARGEUR_PAGE = 412; // celle d'un vrai téléphone, en points
    /** Ce que le navigateur sait faire ; à part, pour que le jeu démarre sans MCEF. */
    interface Page { boolean pret(); String panne(); void taille(int l, int h, double zoom); void dessiner(GuiGraphics g, int x, int y, int l, int h); void aller(String u); void retour(); void recharger(); void souris(int x, int y); void bouton(int x, int y, int b, boolean bas); void molette(int x, int y, double d); void touche(int k, int s, int m, boolean bas); void lettre(char c, int m); void fermer(); }
    private static Page page;
    private static boolean possible() { return ModList.get().isLoaded("mcef"); }
    public static void ouvrir() { Minecraft.getInstance().setScreen(new Telephone()); }
    /** On quitte le monde : la page se ferme, son adresse reste. */
    static void quitter() { if (page != null) { page.fermer(); page = null; } }

    private int ex, ey, el, eh; private boolean dedans;
    private Telephone() { super("Téléphone", 0, 0); }
    @Override protected void init() {
        haut = height - 16; larg = Math.min(width - 16, (haut - 26) * 9 / 18 + 10); super.init(); ex = gx + 5; ey = gy + 9; el = larg - 10; eh = haut - 27;
        if (page == null && possible()) page = Chromium.creer(); if (page != null) { double e = minecraft.getWindow().getGuiScale(); int l = (int) (el * e); page.taille(l, (int) (eh * e), l / (double) LARGEUR_PAGE); }
    }
    @Override public void renderBackground(GuiGraphics g, int mx, int my, float p) {
        g.fill(gx + 2, gy, gx + larg - 2, gy + haut, 0xFF15171F); g.fill(gx, gy + 2, gx + larg, gy + haut - 2, 0xFF15171F); g.renderOutline(gx + 1, gy + 1, larg - 2, haut - 2, 0xFF3A3F52); g.fill(gx + larg / 2 - 12, gy + 4, gx + larg / 2 + 12, gy + 6, 0xFF2A2E3C); g.fill(ex, ey, ex + el, ey + eh, 0xFF05060A);
    }
    @Override void dessin(GuiGraphics g, int mx, int my) {
        String mot = !possible() ? "Pas de navigateur dans ce jeu" : page == null || !page.pret() ? "Le téléphone démarre…" : page.panne(); boolean la = mot == null;
        if (la) page.dessiner(g, ex, ey, el, eh); else { int y = ey + eh / 2 - 30; for (var l : font.split(net.minecraft.network.chat.Component.literal(mot), el - 12)) { g.drawString(font, l, ex + (el - font.width(l)) / 2, y, Ecrans.CLAIR, false); y += 11; }
            if (page != null && page.pret()) bouton(g, mx, my, ex + 10, y + 8, el - 20, 17, "Réessayer", true, true, page::recharger); else if (!possible()) bouton(g, mx, my, ex + 10, y + 8, el - 20, 17, "Ouvrir ailleurs", true, true, () -> ConfirmLinkScreen.confirmLinkNow(this, ACCUEIL)); }
        int b = (el - 8) / 3, y = gy + haut - 16; boolean p = page != null && page.pret(); bouton(g, mx, my, ex, y, b, 13, "◀", p, false, () -> page.retour()); bouton(g, mx, my, ex + b + 4, y, b, 13, "●", p, false, () -> page.aller(ACCUEIL)); bouton(g, mx, my, ex + 2 * b + 8, y, b, 13, "↻", p, false, () -> page.recharger());
    }
    private boolean sur(double x, double y) { return page != null && page.pret() && page.panne() == null && x >= ex && x < ex + el && y >= ey && y < ey + eh; }
    private int px(double x) { return (int) ((x - ex) * minecraft.getWindow().getGuiScale()); }
    private int py(double y) { return (int) ((y - ey) * minecraft.getWindow().getGuiScale()); }
    @Override public void mouseMoved(double x, double y) { if (sur(x, y) || dedans) page.souris(px(x), py(y)); }
    @Override public boolean mouseClicked(double x, double y, int b) { if (sur(x, y)) { dedans = true; page.bouton(px(x), py(y), b, true); return true; } return super.mouseClicked(x, y, b); }
    @Override public boolean mouseReleased(double x, double y, int b) { if (dedans && page != null) { dedans = false; page.bouton(px(x), py(y), b, false); return true; } return super.mouseReleased(x, y, b); }
    @Override public boolean mouseScrolled(double x, double y, double h, double v) { if (sur(x, y)) page.molette(px(x), py(y), v); return true; }
    @Override public boolean keyPressed(int k, int s, int m) { if (k == GLFW.GLFW_KEY_ESCAPE) { onClose(); return true; } if (page != null && page.pret()) page.touche(k, s, m, true); return true; }
    @Override public boolean keyReleased(int k, int s, int m) { if (page != null && page.pret()) page.touche(k, s, m, false); return true; }
    @Override public boolean charTyped(char c, int m) { if (page != null && page.pret()) page.lettre(c, m); return true; }
}
