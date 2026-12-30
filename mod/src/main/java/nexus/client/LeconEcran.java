package nexus.client;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.*;
import java.util.regex.Matcher;
import net.minecraft.Util;
import net.minecraft.client.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.*;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.*;
import net.minecraft.world.item.ItemStack;
import nexus.*;
import nexus.Lecon.Geste;
import org.joml.Vector3f;

/** Une scène en grand : elle joue, on la met en pause, on recule, on saute d'une étape à l'autre, on tourne autour. En pause, chaque pièce dit son nom. À la fin, les suivantes. */
final class LeconEcran extends Screen {
    private static final LeconScene.Toile TOILE = new LeconScene.Toile(); /** Le bas de l'écran, pour la phrase et les boutons. */ private static final int BAS = 74, LIGNE = 230;
    private final Screen avant; private final LeconsVues.Carte carte; private final Lecon l; private final ItemStack image; private final int dx, dy; private final List<LeconsVues.Carte> suite;
    private LeconScene scene; private float q, ouvre, fin, phrase; private boolean joue = true, part, revient, tourne, glisse; private long image0; private int etape = -1; private LeconScene.Piece montree;

    private LeconEcran(Screen avant, LeconsVues.Carte c, int dx, int dy) { super(Component.literal(c.titre())); this.avant = avant; carte = c; l = c.l(); image = LeconsVues.image(c); this.dx = dx; this.dy = dy; suite = LeconsVues.ensuite(c, 3); }
    /** x, y : d'où part l'image de la pièce, là où le joueur la regardait ; négatif : de nulle part. */
    static void ouvrir(LeconsVues.Carte c, Screen avant, int x, int y) {
        Minecraft mc = Minecraft.getInstance(); if (!LeconScene.prete()) return; if (avant instanceof LeconEcran e) { x = y = -1; avant = e.avant; }
        mc.setScreen(new LeconEcran(avant, c, x, y)); mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.AMETHYST_BLOCK_CHIME, 1.3f, .5f));
    }
    @Override public boolean isPauseScreen() { return true; }
    @Override public void onClose() { part = true; }
    @Override public void removed() { if (scene != null) { scene.close(); scene = null; } TOILE.close(); }
    private void quitter() { minecraft.setScreen(avant); }

    // --- l'heure ------------------------------------------------------------------------------------------------------------------------------------
    private void lire(boolean oui) { if (oui && q >= l.fin - .01f) aller(0); joue = oui; }
    private void aller(float t) { q = Mth.clamp(t, 0, l.fin); revient = true; }
    private void pas(int n) { int i = scene == null ? 0 : scene.etape(q); if (n < 0) aller(q - l.etapes.get(i).debut() > .8f || i == 0 ? l.etapes.get(i).debut() : l.etapes.get(i - 1).debut()); else if (i + 1 < l.etapes.size()) aller(l.etapes.get(i + 1).debut()); else aller(l.fin); }
    private void avancer(float dt) {
        ouvre = Mth.clamp(ouvre + (part ? -dt * 5.5f : dt * 1.5f), 0, 1); if (joue && !part && ouvre > .55f) { q += dt; if (q >= l.fin) { q = l.fin; joue = false; LeconsVues.noter(carte); } } boolean bout = q >= l.fin - .01f; fin = Mth.clamp(fin + (bout ? dt * 3 : -dt * 6), 0, 1); phrase = Math.min(1, phrase + dt * 4);
        if (revient && !tourne) { float k = (float) Math.exp(-9 * dt); scene.dTour = Mth.wrapDegrees(scene.dTour) * k; scene.dHaut *= k; scene.dLoin = 1 + (scene.dLoin - 1) * k; if (Math.abs(scene.dTour) + Math.abs(scene.dHaut) < .2f && Math.abs(scene.dLoin - 1) < .01f) { scene.dTour = scene.dHaut = 0; scene.dLoin = 1; revient = false; } }
    }

    // --- dessiner -------------------------------------------------------------------------------------------------------------------------------------
    private int large() { return Math.min(380, width - 40); }
    @Override public void renderBackground(GuiGraphics g, int mx, int my, float p) { float o = LeconScene.sort(ouvre); if (minecraft.level != null) renderBlurredBackground(p); g.fillGradient(0, 0, width, height, fondu(0x0B1220, .72f * o), fondu(0x070A12, .93f * o)); }
    private static int fondu(int c, float a) { return (int) (255 * Mth.clamp(a, 0, 1)) << 24 | c & 0xFFFFFF; }
    @Override public void render(GuiGraphics g, int mx, int my, float p) {
        long n = Util.getMillis(); float dt = image0 == 0 ? 0 : Math.min(.1f, (n - image0) / 1000f); image0 = n;
        if (scene == null || scene.aRefaire()) { var s = scene; scene = new LeconScene(l); if (s != null) { scene.dTour = s.dTour; scene.dHaut = s.dHaut; scene.dLoin = s.dLoin; s.close(); } }
        avancer(dt); if (part && ouvre <= 0) { minecraft.tell(this::quitter); return; } renderBackground(g, mx, my, p); g.flush(); float o = LeconScene.sort(ouvre), bas = BAS / (float) height;
        scene.mettre(q); var w = minecraft.getWindow(); scene.cadrer(w.getWidth() / (float) w.getHeight(), bas, part ? 1 : ouvre); boolean dessus = !tourne && !glisse && !joue && ouvre >= 1 && my > 26 && my < height - BAS && suivante(mx, my) < 0; montree = dessus ? scene.viser(mx / (float) width, my / (float) height) : null;
        TOILE.ouvrir(w.getWidth(), w.getHeight()); try { scene.dessiner(part ? 1 : ouvre, montree); } finally { TOILE.fermer(); } TOILE.montrer(g.pose().last().pose(), width, height, Math.min(1, ouvre * 2.2f));
        g.pose().pushPose(); g.pose().translate(0, 0, 400); signes(g); habits(g, mx, my, o); g.pose().popPose();
    }
    /** La souris, les touches et les petits mots, posés à plat sur ce qu'ils montrent. */
    private void signes(GuiGraphics g) {
        for (Geste s : l.gestes) {
            if (s.fait.equals("clic") || s.fait.equals("touche") || s.fait.equals("mot")) { Vector3f v = scene.signe(s); if (v == null || v.z * ouvre < .06f) continue; int x = Math.round(v.x * width), y = Math.round(v.y * height); float a = v.z * ouvre;
                if (s.fait.equals("clic")) { souris(g, x + 4, y - 16, s.bouton.equals("droit"), LeconScene.appuie(s, q), a); if (s.avec != null) g.renderItem(LeconsVues.objet(s.avec), x + 17, y - 18); }
                else { String t = s.fait.equals("mot") ? Lecon.dit(s.texte, LeconsVues.langue()) : s.cle != null ? touche(s.cle, Lecon.dit(s.texte, "fr")) : Lecon.dit(s.texte, "fr"); int l = font.width(t); if (s.fait.equals("mot")) { bulle(g, x - l / 2 - 5, y - 20, l + 10, 14, fondu(0x0B0E1A, .86f * a), fondu(0xF0803C, a)); g.drawString(font, t, x - l / 2, y - 17, fondu(0xE8ECF8, a), false); } else cape(g, x - l / 2 - 5, y - 22, t, LeconScene.appuie(s, q), a); } }
        }
    }
    static void bulle(GuiGraphics g, int x, int y, int l, int h, int fond, int bord) { g.fill(x + 1, y, x + l - 1, y + h, fond); g.fill(x, y + 1, x + 1, y + h - 1, fond); g.fill(x + l - 1, y + 1, x + l, y + h - 1, fond); g.fill(x + 1, y + h - 1, x + l - 1, y + h, bord); }
    /** Une touche de clavier, qui s'enfonce. */
    static int cape(GuiGraphics g, int x, int y, String t, boolean bas, float a) { int l = Math.max(15, Minecraft.getInstance().font.width(t) + 9), d = bas ? 2 : 0; g.fill(x + 1, y + 2, x + l - 1, y + 16, fondu(0x8791AD, a)); g.fill(x, y + 3, x + l, y + 15, fondu(0x8791AD, a)); g.fill(x + 1, y + d, x + l - 1, y + 13 + d, fondu(0xF4F6FC, a)); g.fill(x, y + 1 + d, x + l, y + 12 + d, fondu(0xF4F6FC, a)); g.drawString(Minecraft.getInstance().font, t, x + (l - Minecraft.getInstance().font.width(t) + 1) / 2, y + 3 + d, fondu(0x1A1F30, a), false); return l; }
    private static void souris(GuiGraphics g, int x, int y, boolean droit, boolean bas, float a) {
        int c = fondu(0xF4F6FC, a), t = fondu(0x1A1F30, a), v = fondu(bas ? 0xFF7A1A : 0xFFB56E, a); int[] m = {3, 1, 1, 0, 0, 0, 0, 0, 0, 0, 0, 0, 1, 1, 3}; for (int i = 0; i < m.length; i++) { g.fill(x + m[i] - 1, y + i, x + 12 - m[i], y + i + 1, t); if (i > 0 && i < m.length - 1) g.fill(x + m[i], y + i, x + 11 - m[i], y + i + 1, c); }
        for (int i = 1; i < 6; i++) if (droit) g.fill(x + 6, y + i, x + 11 - m[i], y + i + 1, v); else g.fill(x + m[i], y + i, x + 5, y + i + 1, v); g.fill(x + 5, y + 1, x + 6, y + 6, t); g.fill(x, y + 6, x + 11, y + 7, t);
    }
    /** Sa touche à lui, s'il l'a changée. */
    static String touche(String cle, String sinon) { return KeyMapping.ALL.containsKey(cle) ? KeyMapping.createNameSupplier(cle).get().getString().toUpperCase(Locale.ROOT) : sinon; }
    private static Component texte(String s) { MutableComponent r = Component.empty(); Matcher m = Lecon.TOUCHE.matcher(s); int i = 0; while (m.find()) { r.append(s.substring(i, m.start())).append(Component.literal(touche(m.group(1), m.group(2))).withColor(0xFF9A3D)); i = m.end(); } return r.append(s.substring(i)); }

    private void habits(GuiGraphics g, int mx, int my, float o) {
        int c = width / 2, L = large(), x0 = c - L / 2, y = height - BAS, i = scene.etape(q); if (i != etape) { if (etape >= 0) phrase = 0; etape = i; }
        // le titre, et l'image de la pièce qui vient de là où on la regardait
        float k = LeconScene.doux(ouvre * 1.6f), m = part ? 1 : k; int tx = 34, ty = 13; if (o > .1f) { g.drawString(font, title, tx, ty, fondu(0xE8ECF8, o), false); String pas = (i + 1) + " / " + l.etapes.size(); g.drawString(font, pas, tx + font.width(title) + 8, ty, fondu(0x8791AD, o), false); }
        PoseStack ps = g.pose(); ps.pushPose(); float fx = dx < 0 ? 20 : Mth.lerp(m, dx, 20), fy = dx < 0 ? 17 : Mth.lerp(m, dy, 17) - (float) Math.sin(m * Math.PI) * 26, e = 1.15f + (dx < 0 ? 0 : (float) Math.sin(m * Math.PI) * 1.6f); ps.translate(fx, fy, 0); ps.scale(e, e, e); g.renderItem(image, -8, -8); ps.popPose();
        if (o < .3f) return; float a = Mth.clamp((o - .3f) / .5f, 0, 1);
        // en haut à droite
        String s = "Toutes les scènes"; int sl = font.width(s) + 14; bouton(g, mx, my, width - sl - 32, 8, sl, 17, s, a); bouton(g, mx, my, width - 27, 8, 17, 17, "×", a);
        // la phrase
        g.fillGradient(0, y - 12, width, height, fondu(0x070A12, 0), fondu(0x070A12, .9f * a));
        var lignes = font.split(texte(Lecon.dit(l.etapes.get(i).texte(), LeconsVues.langue())), L - 8); int h = lignes.size() * 11, py = y + 8 + Math.max(0, (24 - h) / 2) + Math.round((1 - LeconScene.doux(phrase)) * 5); for (FormattedCharSequence f : lignes) { g.drawString(font, f, c - font.width(f) / 2, py, fondu(0xFFFFFF, a * (.15f + .85f * phrase)), true); py += 11; }
        // la frise : une case par étape, on y clique où l'on veut
        int by = height - 32, fx0 = c - LIGNE / 2 + 66, fl = LIGNE - 66 + (L - LIGNE) / 2; boolean surFrise = glisse || mx >= fx0 && mx < fx0 + fl && my >= by && my < by + 17; for (int j = 0; j < l.etapes.size(); j++) { var et = l.etapes.get(j); int a0 = fx0 + Math.round(et.debut() / l.fin * fl) + (j == 0 ? 0 : 1), a1 = fx0 + Math.round((et.debut() + et.dure()) / l.fin * fl) - 1, plein = a0 + Math.round((a1 - a0) * Mth.clamp((q - et.debut()) / et.dure(), 0, 1)), e0 = surFrise ? 6 : 7, e1 = surFrise ? 11 : 10; g.fill(a0, by + e0, a1, by + e1, fondu(0x2F4260, a)); g.fill(a0, by + e0, plein, by + e1, fondu(0xFF9A3D, a)); }
        if (surFrise) { int cx = fx0 + Math.round(q / l.fin * fl); g.fill(cx - 2, by + 4, cx + 2, by + 13, fondu(0xFFFFFF, a)); }
        int bx = c - LIGNE / 2 - 2; symbole(g, mx, my, bx, by, 0, a); symbole(g, mx, my, bx + 21, by, joue ? 1 : q >= l.fin - .01f ? 4 : 2, a); symbole(g, mx, my, bx + 42, by, 3, a);
        if (!joue && fin < .5f || ouvre < 1) { String t = montree == null ? "Glisser : tourner   ·   Molette : approcher   ·   Espace : lire" : ""; g.drawCenteredString(font, Component.literal(t).withColor(0x5F6A88), c, height - 12, fondu(0x5F6A88, a)); }
        // à voir ensuite
        if (fin > 0 && !suite.isEmpty() && !part) { int sx = width - Math.round(152 * LeconScene.sort(fin)), sy = coin(); g.drawString(font, "À voir ensuite", sx + 2, sy - 13, fondu(0x8791AD, fin), false); for (int j = 0; j < suite.size(); j++) carte(g, suite.get(j), sx, sy + j * 30, 142, suivante(mx, my) == j, fin); }
        // le nom de ce qu'on montre, et sa scène à lui
        if (montree != null) { ItemStack it = LeconsVues.objet(montree.sujet); String nom = it.isEmpty() ? montree.sujet : it.getHoverName().getString(); var de = LeconsVues.de(montree.sujet); boolean autre = de.stream().anyMatch(x -> x != carte); int l = Math.max(font.width(nom), autre ? 62 : 0) + 12, x = Math.min(mx + 10, width - l - 4), yy = Math.max(30, my - 26); bulle(g, x, yy, l, autre ? 32 : 15, 0xF00B0E1A, Ecrans.VIF); g.drawString(font, nom, x + 6, yy + 4, Ecrans.CLAIR, false); if (autre) LeconTouche.jauge(g, x + 6, yy + 15, LeconTouche.tenir(montree.sujet, carte)); }
    }
    private int coin() { return Math.max(44, (height - BAS) / 2 - suite.size() * 15); }
    private int suivante(int mx, int my) { if (fin < 1 || part || mx < width - 152 || mx > width - 10) return -1; int j = Math.floorDiv(my - coin(), 30); return j >= 0 && j < suite.size() && my - coin() - j * 30 < 26 ? j : -1; }
    /** Une scène dans une liste : son image, son nom, un point vert si on l'a déjà vue. */
    static void carte(GuiGraphics g, LeconsVues.Carte c, int x, int y, int l, boolean sur, float a) {
        var f = Minecraft.getInstance().font; bulle(g, x, y, l, 26, fondu(sur ? 0x26304E : 0x141A2C, .95f * a), fondu(sur ? 0xFF9A3D : 0x2A3350, a)); if (a > .5f) g.renderItem(LeconsVues.image(c), x + 5, y + 5); var t = f.split(Component.literal(c.titre()), l - 34); int h = Math.min(2, t.size()); for (int i = 0; i < h; i++) g.drawString(f, t.get(i), x + 26, y + (h == 1 ? 9 : 4 + i * 10), fondu(sur ? 0xFFFFFF : 0xE8ECF8, a), false);
        if (LeconsVues.vue(c)) g.fill(x + l - 6, y + 4, x + l - 3, y + 7, fondu(0x46BE78, a));
    }
    private void bouton(GuiGraphics g, int mx, int my, int x, int y, int l, int h, String t, float a) { boolean s = mx >= x && mx < x + l && my >= y && my < y + h; bulle(g, x, y, l, h, fondu(s ? 0x26304E : 0x141A2C, .9f * a), fondu(s ? 0xFF9A3D : 0x2A3350, a)); g.drawString(font, t, x + (l - font.width(t) + 1) / 2, y + 5, fondu(s ? 0xFFFFFF : 0xC4CBE0, a), false); }
    /** 0 avant, 1 pause, 2 lire, 3 après, 4 revoir. */
    private void symbole(GuiGraphics g, int mx, int my, int x, int y, int s, float a) {
        boolean sur = mx >= x && mx < x + 18 && my >= y && my < y + 17, fort = s == 1 || s == 2 || s == 4; bulle(g, x, y, 18, 17, fondu(fort ? sur ? 0xFFB56E : 0xFF9A3D : sur ? 0x26304E : 0x141A2C, a * (fort ? 1 : .9f)), fondu(fort ? 0xC86A1E : sur ? 0xFF9A3D : 0x2A3350, a)); int c = fondu(fort ? 0x1A1020 : sur ? 0xFFFFFF : 0xC4CBE0, a), m = x + 9, n = y + 8;
        switch (s) { case 1 -> { g.fill(m - 4, n - 4, m - 1, n + 4, c); g.fill(m + 1, n - 4, m + 4, n + 4, c); } case 2 -> { for (int i = 0; i < 7; i++) g.fill(m - 3 + i, n - 4 + (i + 1) / 2, m - 2 + i, n + 4 - (i + 1) / 2, c); }
            case 0 -> { g.fill(m - 5, n - 4, m - 3, n + 4, c); for (int i = 0; i < 6; i++) g.fill(m + 3 - i, n - 4 + (i + 1) / 2 + i / 4, m + 4 - i, n + 4 - (i + 1) / 2 - i / 4, c); } case 3 -> { g.fill(m + 3, n - 4, m + 5, n + 4, c); for (int i = 0; i < 6; i++) g.fill(m - 4 + i, n - 4 + (i + 1) / 2 + i / 4, m - 3 + i, n + 4 - (i + 1) / 2 - i / 4, c); }
            default -> { g.fill(m - 3, n - 4, m + 2, n - 3, c); g.fill(m - 4, n - 3, m - 3, n + 3, c); g.fill(m - 3, n + 3, m + 3, n + 4, c); g.fill(m + 3, n - 1, m + 4, n + 3, c); for (int i = 0; i < 3; i++) g.fill(m + 1 + i, n - 6 + i, m + 2 + i, n - 1 - i, c); } }
    }

    // --- la souris et le clavier -------------------------------------------------------------------------------------------------------------------------
    private boolean dans(double x, double y, int a, int b, int l, int h) { return x >= a && x < a + l && y >= b && y < b + h; }
    private void clic() { minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.2f)); }
    private void glisser(double x) { int c = width / 2, L = large(), fx0 = c - LIGNE / 2 + 66, fl = LIGNE - 66 + (L - LIGNE) / 2; aller((float) Mth.clamp((x - fx0) / fl, 0, .9999) * l.fin); }
    @Override public boolean mouseClicked(double x, double y, int b) {
        if (scene == null || part || ouvre < .4f) return true; if (b == 1) { onClose(); return true; } if (b != 0) return super.mouseClicked(x, y, b); int c = width / 2, L = large(), by = height - 32, bx = c - LIGNE / 2 - 2, sl = font.width("Toutes les scènes") + 14, j = suivante((int) x, (int) y);
        if (dans(x, y, width - 27, 8, 17, 17)) { clic(); onClose(); return true; } if (dans(x, y, width - sl - 32, 8, sl, 17)) { clic(); minecraft.setScreen(new LeconsSommaire(avant instanceof LeconsSommaire s ? s.avant : avant)); return true; } if (j >= 0) { clic(); ouvrir(suite.get(j), this, -1, -1); return true; }
        if (dans(x, y, bx, by, 18, 17)) { clic(); pas(-1); return true; } if (dans(x, y, bx + 21, by, 18, 17)) { clic(); lire(!joue); return true; } if (dans(x, y, bx + 42, by, 18, 17)) { clic(); pas(1); return true; } if (dans(x, y, bx + 64, by, LIGNE - 60 + (L - LIGNE) / 2, 17)) { glisse = true; glisser(x); return true; } if (y < height - BAS) { tourne = true; revient = false; } return true;
    }
    @Override public boolean mouseReleased(double x, double y, int b) { tourne = glisse = false; return true; }
    @Override public boolean mouseDragged(double x, double y, int b, double dx, double dy) { if (glisse) glisser(x); else if (tourne && scene != null) { scene.dTour += (float) dx * .8f; scene.dHaut = Mth.clamp(scene.dHaut + (float) dy * .7f, -70, 70); } return true; }
    @Override public boolean mouseScrolled(double x, double y, double h, double v) { if (scene != null) { revient = false; scene.dLoin = Mth.clamp(scene.dLoin * (v > 0 ? .88f : 1.14f), .35f, 2.5f); } return true; }
    @Override public boolean keyPressed(int k, int s, int m) {
        if (part || scene == null) return true; switch (k) { case 32 -> lire(!joue); case 263 -> pas(-1); case 262 -> pas(1); case 268 -> aller(0); case 269 -> aller(l.fin); default -> { if (minecraft.options.keyInventory.matches(k, s)) { onClose(); return true; } return super.keyPressed(k, s, m); } } return true;
    }
    /** Pour les essais : où elle en est. */ String etat() { return carte.cle() + " " + (joue ? "joue" : "pause") + " " + Math.round(q * 10) / 10f + "/" + l.fin + " étape " + (scene == null ? 0 : scene.etape(q) + 1); }
}
