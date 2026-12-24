package nexus.client;

import java.util.*;
import net.minecraft.client.gui.*;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;
import nexus.*;
import nexus.Affiche.*;
import nexus.Scene.Quoi;

/** Régler une affiche : quoi montrer, sa couleur, son mot, son dessin. Chaque geste part tout de suite : on voit le résultat derrière l'écran. */
final class AfficheEcran extends Ecrans.Base {
    private static final int C = 9; private static boolean tous = true;
    private final BlockPos ou; private final Pose pose; private final Dalle f; private final List<Quoi> scenes = new ArrayList<>(); private Quoi quoi; private int couleur, encre = 060; private byte[] d; private boolean on, trait, peint; private EditBox mot; private String texte; private final Deque<byte[]> avant = new ArrayDeque<>();
    AfficheEcran(BlockPos ou, Posee p) {
        super(p.pose.bion().nom(), 300, 0); this.ou = ou; pose = p.pose; f = Affiche.de(p.pose); for (Quoi q : Quoi.values()) if (f.genre().peut(q)) scenes.add(q); quoi = Affiche.scene(f, p.reglage); couleur = Affiche.couleur(f, p.reglage); texte = p.reglage.getString(Affiche.MOT); d = Affiche.dessin(p.reglage).clone(); on = p.on; haut = Math.max(f.genre().image() ? Math.max(196, 32 + pas() * scenes.size()) : 144, 32 + pas() * scenes.size());
    }
    private int pas() { return scenes.size() > 12 ? 12 : 14; }
    private void envoyer() { PacketDistributor.sendToServer(new Reseau.Afficher(ou, pose, quoi.ordinal(), couleur, texte, peint ? d.clone() : new byte[0], on, tous)); peint = false; }
    @Override protected void init() {
        super.init(); mot = new EditBox(font, gx + 104, gy + 24, 184, 14, Component.empty()); mot.setMaxLength(Affiche.MOT_MAX); mot.setValue(texte); mot.setHint(Component.literal("Écris ici").withColor(0xFF4A5470)); mot.setResponder(s -> { if (!s.equals(texte)) { texte = s; on = true; envoyer(); } }); addRenderableWidget(mot);
    }
    private static int rvb(double h, double s, double v) { return java.awt.Color.HSBtoRGB((float) h, (float) s, (float) v) & 0xFFFFFF; }
    @Override void dessin(GuiGraphics g, int mx, int my) {
        t(g, title.getString(), gx + 10, gy + 9, Ecrans.CLAIR); mot.visible = quoi == Quoi.TEXTE; int y = gy + 24;
        if (scenes.size() > 1) for (Quoi q : scenes) { bouton(g, mx, my, gx + 10, y, 86, pas() - 1, q.nom, true, q == quoi, () -> { quoi = q; on = true; envoyer(); }); y += pas(); }
        int x = gx + 104; y = gy + (quoi == Quoi.TEXTE ? 44 : 24);
        if (quoi == Quoi.DESSIN) toile(g, mx, my); else if (f.genre() != Genre.ENCRE && quoi != Quoi.ARC && quoi != Quoi.FEU && !(quoi == Quoi.MESURE && !f.genre().image()) && quoi != Quoi.CIEL && quoi != Quoi.PAGE && quoi != Quoi.CORPS) palette(g, mx, my, x, y);
        if (quoi == Quoi.PAGE) { boolean la = Vitre.la(); bouton(g, mx, my, x, y, 184, 18, "Ouvrir la page", la, true, () -> minecraft.setScreen(new Vitre.Ecran())); if (!la) t(g, "Il faut une grande antenne", x, y + 24, Ecrans.GRIS); }
        int b = gy + haut - 24; boolean s = mx >= x && mx < x + 104 && my >= b && my < b + 14; g.renderOutline(x, b + 3, 9, 9, s ? Ecrans.CLAIR : Ecrans.TRAIT); if (tous) g.fill(x + 2, b + 5, x + 7, b + 10, Ecrans.VIF); t(g, "Toute la machine", x + 14, b + 4, s ? Ecrans.CLAIR : Ecrans.GRIS); zones.add(new Zone(x, b, 104, 14, () -> tous = !tous));
        bouton(g, mx, my, gx + larg - 82, b, 70, 15, on ? "Éteindre" : "Allumer", true, !on, () -> { on = !on; envoyer(); });
    }
    /** Les teintes en travers, du blanc au sombre de haut en bas ; les gris à droite. */
    private void palette(GuiGraphics g, int mx, int my, int x, int y) {
        for (int j = 0; j < 5; j++) for (int i = 0; i < 17; i++) { int c = i == 16 ? rvb(0, 0, 1 - j * .22) : j < 2 ? rvb(i / 16., .3 + .35 * j, 1) : rvb(i / 16., 1, 1 - (j - 2) * .3), a = x + i * 11, b = y + j * 13; g.fill(a, b, a + 10, b + 12, 0xFF000000 | c); if (c == couleur || mx >= a && mx < a + 11 && my >= b && my < b + 13) g.renderOutline(a - 1, b - 1, 12, 14, 0xFFFFFFFF); zones.add(new Zone(a, b, 11, 13, () -> { couleur = c; on = true; envoyer(); })); }
    }
    private int led(double x, double y) { int a = (int) Math.floor((x - gx - 104) / C), b = (int) Math.floor((y - gy - 24) / C); return quoi != Quoi.DESSIN || a < 0 || b < 0 || a > 15 || b > 15 ? -1 : b * 16 + a; }
    private void toile(GuiGraphics g, int mx, int my) {
        int x0 = gx + 104, y0 = gy + 24, vu = led(mx, my); g.fill(x0 - 1, y0 - 1, x0 + 16 * C + 1, y0 + 16 * C + 1, 0xFF05070E); for (int i = 0; i < 256; i++) { int x = x0 + i % 16 * C, y = y0 + i / 16 * C; g.fill(x, y, x + C - 1, y + C - 1, d[i] == 0 ? 0xFF171D30 : 0xFF000000 | Dessin.couleur(d[i])); if (i == vu) g.renderOutline(x - 1, y - 1, C + 1, C + 1, Ecrans.CLAIR); }
        int x = x0 + 16 * C + 6; for (int v = 0; v < 64; v++) { int k = v, a = x + (v >> 4 & 1) * 17 + (v & 3) * 4, b = y0 + (v >> 5) * 42 + (v >> 2 & 3) * 10; g.fill(a, b, a + 4, b + 10, 0xFF000000 | Dessin.couleur(v)); if (v == encre) g.renderOutline(a - 1, b - 1, 6, 12, 0xFFFFFFFF); zones.add(new Zone(a, b, 4, 10, () -> encre = k)); }
        int y = y0 + 88; bouton(g, mx, my, x, y, 34, 13, "Vider", true, false, () -> changer(new byte[256])); y += 15; bouton(g, mx, my, x, y, 34, 13, "Retour", !avant.isEmpty(), false, () -> { if (!avant.isEmpty()) { d = avant.pop(); poser(); } }); y += 15; bouton(g, mx, my, x, y, 34, 13, "Modèle", true, false, () -> { var l = List.copyOf(Affiche.MODELES.keySet()); int k = 0; for (int i = 0; i < l.size(); i++) if (Arrays.equals(d, Affiche.modele(l.get(i)))) k = i + 1; changer(Affiche.modele(l.get(k % l.size()))); });
    }
    private void changer(byte[] n) { garder(); d = n; poser(); }
    private void garder() { avant.push(d.clone()); if (avant.size() > 50) avant.removeLast(); }
    private void poser() { peint = true; on = true; envoyer(); }
    @Override public boolean mouseClicked(double x, double y, int b) { int i = led(x, y); if (i < 0 || b > 1) return super.mouseClicked(x, y, b); garder(); trait = true; d[i] = (byte) (b == 1 ? 0 : encre); return true; }
    @Override public boolean mouseDragged(double x, double y, int b, double dx, double dy) { if (!trait) return super.mouseDragged(x, y, b, dx, dy); int n = 1 + (int) (Math.hypot(dx, dy) / C * 2); for (int k = 0; k <= n; k++) { int i = led(x - dx * k / n, y - dy * k / n); if (i >= 0) d[i] = (byte) (b == 1 ? 0 : encre); } return true; }
    @Override public boolean mouseReleased(double x, double y, int b) { if (trait) { trait = false; poser(); return true; } return super.mouseReleased(x, y, b); }
    @Override public boolean keyPressed(int k, int s, int m) { if (!mot.isFocused() && minecraft.options.keyInventory.matches(k, s)) { onClose(); return true; } return super.keyPressed(k, s, m); }
}
