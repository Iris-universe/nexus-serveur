package nexus.client;

import java.util.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;

/** Toutes les scènes, rangées par sujet, dans l'ordre où elles s'apprennent. */
final class LeconsSommaire extends Screen {
    private static final int L = 142, H = 26, ECART = 6; final Screen avant; private float haut, vers; private int total; private record Place(LeconsVues.Carte c, int x, int y) {} private final List<Place> places = new ArrayList<>(); private final Map<Integer, String> titres = new LinkedHashMap<>(); private List<LeconsVues.Carte> faites;
    LeconsSommaire(Screen avant) { super(Component.literal("Comment ça marche")); this.avant = avant; }
    @Override public boolean isPauseScreen() { return true; }
    @Override public void onClose() { minecraft.setScreen(avant); }
    @Override protected void init() { faites = null; }
    private void ranger() {
        var l = LeconsVues.toutes(); if (l == faites) return; faites = l; places.clear(); titres.clear(); int n = Math.max(1, Math.min(4, (width - 40) / (L + ECART))), x0 = (width - n * (L + ECART) + ECART) / 2, y = 0, i = 0; String t = null;
        for (var c : l) { String u = LeconsVues.theme(c.l().theme); if (!u.equals(t)) { if (t != null) y += H + 12; titres.put(y, u); y += 14; i = 0; t = u; } else if (i == n) { i = 0; y += H + ECART; } places.add(new Place(c, x0 + i++ * (L + ECART), y)); } total = y + H;
    }
    private int fenetre() { return height - 40 - 28; }
    @Override public void renderBackground(GuiGraphics g, int mx, int my, float p) { if (minecraft.level != null) renderBlurredBackground(p); g.fillGradient(0, 0, width, height, 0xC00B1220, 0xEE070A12); }
    @Override public void render(GuiGraphics g, int mx, int my, float p) {
        renderBackground(g, mx, my, p); ranger(); vers = Mth.clamp(vers, 0, Math.max(0, total - fenetre())); haut = Math.abs(vers - haut) < .5f ? vers : Mth.lerp(.35f, haut, vers); int x0 = places.isEmpty() ? 20 : places.get(0).x, d = 40 - Math.round(haut); LeconsVues.Carte sur = null;
        g.drawString(font, title, x0, 14, Ecrans.CLAIR, false); String v = places.stream().filter(q -> LeconsVues.vue(q.c)).count() + " vues sur " + places.size(); g.drawString(font, v, x0 + font.width(title) + 10, 14, Ecrans.GRIS, false); if (places.isEmpty()) g.drawCenteredString(font, "Aucune scène pour cet univers", width / 2, height / 2, Ecrans.GRIS);
        g.enableScissor(0, 34, width, height - 26); for (var t : titres.entrySet()) g.drawString(font, t.getValue(), x0, d + t.getKey() + 2, Ecrans.VIF, false); for (Place q : places) { int y = d + q.y; if (y < -H || y > height) continue; boolean s = my > 34 && my < height - 26 && mx >= q.x && mx < q.x + L && my >= y && my < y + H; if (s) sur = q.c; LeconEcran.carte(g, q.c, q.x, y, L, s, 1); } g.disableScissor();
        if (total > fenetre()) { int h = fenetre() * fenetre() / total, y = 40 + Math.round(haut / (total - fenetre()) * (fenetre() - h)); g.fill(width - 6, y, width - 4, y + h, 0xFF3A4566); } if (sur != null) g.drawCenteredString(font, sur.resume(), width / 2, height - 18, Ecrans.CLAIR);
    }
    @Override public boolean mouseScrolled(double x, double y, double h, double v) { vers -= (float) v * 32; return true; }
    @Override public boolean mouseClicked(double x, double y, int b) {
        if (b == 1) { onClose(); return true; } int d = 40 - Math.round(haut); if (y > 34 && y < height - 26) for (Place q : places) if (x >= q.x && x < q.x + L && y >= d + q.y && y < d + q.y + H) { minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.2f)); LeconEcran.ouvrir(q.c, this, q.x + 13, d + q.y + 13); return true; } return super.mouseClicked(x, y, b);
    }
    @Override public boolean keyPressed(int k, int s, int m) { if (minecraft.options.keyInventory.matches(k, s) || LeconTouche.TOUCHE.matches(k, s)) { onClose(); return true; } if (k == 264 || k == 265 || k == 266 || k == 267) { vers += (k % 2 == 0 ? k == 264 ? 32 : -fenetre() : k == 265 ? -32 : fenetre()); return true; } return super.keyPressed(k, s, m); }
}
