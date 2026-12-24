package nexus.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import nexus.Registre;
import org.lwjgl.glfw.GLFW;

/**
 * La vraie page de xerboxion.org sur un mur d'écrans, si une grande antenne relie l'endroit au vrai internet. Chaque jeu charge la sienne : ce qu'un joueur y ouvre, lui seul le voit.
 * Une seule page à la fois, sur le mur le plus proche qu'on regarde ; dix secondes sans la voir et elle se ferme.
 */
final class Vitre {
    private static Telephone.Page page; private static ResourceLocation id; private static long vue; private static int l, h; private static boolean ouvert;
    /** L'image du navigateur, vue par le jeu comme une texture à lui. */
    private static final class Image extends AbstractTexture { @Override public int getId() { return page == null ? 0 : page.texture(); } @Override public void load(ResourceManager r) {} @Override public void releaseId() {} @Override public void close() {} }
    /** La page pour un mur de tant de panneaux ; null : pas encore là, ou elle ne répond pas. */
    static ResourceLocation image(int colonnes, int rangs) {
        if (!Telephone.possible()) return null; vue = System.currentTimeMillis(); if (page == null) page = Chromium.creer("mur"); int un = Math.clamp(1280 / Math.max(colonnes, rangs), 160, 480), a = Math.min(1280, colonnes * un), b = Math.min(1280, rangs * un); if (a != l || b != h) page.taille(l = a, h = b, Math.max(1, a / 760.)); // un texte qui se lit de loin
        if (!page.pret() || page.panne() != null || page.texture() == 0) return null; if (id == null) Minecraft.getInstance().getTextureManager().register(id = Registre.id("affiche/page"), new Image()); return id;
    }
    static void tour() { if (page != null && !ouvert && System.currentTimeMillis() - vue > 10_000) quitter(); }
    static void quitter() { if (page != null) page.fermer(); page = null; l = h = 0; ouvert = false; }
    static boolean la() { return page != null && page.pret() && page.panne() == null; }

    /** La même page, en grand, pour s'en servir. */
    static final class Ecran extends Ecrans.Base {
        private boolean dedans; Ecran() { super("Xerboxion", 0, 0); }
        @Override protected void init() { ouvert = true; int H = height - 16, L = width - 16; double r = l == 0 ? 1.6 : l / (double) h; larg = (int) Math.min(L, H * r); haut = (int) (larg / r); super.init(); }
        @Override public void removed() { ouvert = false; vue = System.currentTimeMillis(); }
        @Override void dessin(GuiGraphics g, int mx, int my) { if (la()) page.dessiner(g, gx, gy, larg, haut); else onClose(); }
        private int px(double x) { return (int) ((x - gx) * l / larg); } private int py(double y) { return (int) ((y - gy) * h / haut); }
        private boolean sur(double x, double y) { return la() && x >= gx && y >= gy && x < gx + larg && y < gy + haut; }
        @Override public void mouseMoved(double x, double y) { if (la() && (sur(x, y) || dedans)) page.souris(px(x), py(y)); }
        @Override public boolean mouseClicked(double x, double y, int b) { if (!sur(x, y)) return false; dedans = true; page.bouton(px(x), py(y), b, true); return true; }
        @Override public boolean mouseReleased(double x, double y, int b) { if (dedans && la()) page.bouton(px(x), py(y), b, false); dedans = false; return true; }
        @Override public boolean mouseScrolled(double x, double y, double a, double v) { if (sur(x, y)) page.molette(px(x), py(y), v); return true; }
        @Override public boolean keyPressed(int k, int s, int m) { if (k == GLFW.GLFW_KEY_ESCAPE) { onClose(); return true; } if (la()) page.touche(k, s, m, true); return true; }
        @Override public boolean keyReleased(int k, int s, int m) { if (la()) page.touche(k, s, m, false); return true; }
        @Override public boolean charTyped(char c, int m) { if (la()) page.lettre(c, m); return true; }
    }
    private Vitre() {}
}
