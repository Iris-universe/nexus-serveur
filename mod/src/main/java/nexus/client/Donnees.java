package nexus.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.neoforged.neoforge.network.PacketDistributor;
import nexus.*;

/** Une radio : son canal et qui l'entend. Une mémoire : ses fichiers, et où les envoyer. */
public final class Donnees {
    public static void vu(Liaison.LiaisonVu v) { Minecraft mc = Minecraft.getInstance(); if (mc.screen instanceof Ecran e && e.v.pos().equals(v.pos()) && e.v.pose().equals(v.pose())) e.recevoir(v); else if (v.ouvre() && mc.screen == null) mc.setScreen(new Ecran(v)); }
    static final class Ecran extends Ecrans.Base {
        Liaison.LiaisonVu v; int age, choix = -1, haut0, dit; String mot = "";
        Ecran(Liaison.LiaisonVu v) { super(v.nom(), 268, hauteur(v)); this.v = v; mot = v.mot(); dit = 60; }
        private static int hauteur(Liaison.LiaisonVu v) { return v.stock() > 0 ? 206 : 40 + 13 * Math.max(4, v.lignes().size()); }
        void recevoir(Liaison.LiaisonVu n) { v = n; if (!n.mot().isEmpty()) { mot = n.mot(); dit = 60; } if (choix >= n.fichiers().size()) choix = -1; int h = hauteur(n); if (h != haut) { haut = h; init(); } }
        private void geste(int q, int a, int b) { PacketDistributor.sendToServer(new Liaison.LiaisonGeste(v.pos(), v.pose(), q, a, b)); }
        @Override public void tick() { if (dit > 0) dit--; if (++age % (v.part() >= 0 ? 5 : 20) == 0) geste(0, 0, 0); }
        @Override public boolean mouseScrolled(double x, double y, double dx, double dy) { haut0 -= (int) Math.signum(dy); return true; }
        private static String duree(Liaison.Vers d, int o) { double s = Math.max(.2, o * 8. / d.bits() + d.ms() / 1000.); return s < 1 ? "moins d'1 s" : s < 90 ? (int) Math.ceil(s) + " s" : (int) Math.ceil(s / 60) + " min"; }
        private static int teinte(int c) { return c == 1 ? Ecrans.CLAIR : c == 2 ? Ecrans.VERT : c == 3 ? Antennes.ROUGE : Ecrans.GRIS; }
        @Override void dessin(GuiGraphics g, int mx, int my) {
            serre(g, v.nom(), gx + 10, gy + 9, v.canal() > 0 ? larg - 100 : larg - 20, Ecrans.CLAIR);
            if (v.canal() > 0) { int x = gx + larg - 84, pas = hasShiftDown() ? 10 : 1; bouton(g, mx, my, x, gy + 5, 15, 15, "-", v.canal() > 1, false, () -> geste(1, v.canal() - pas, 0)); g.drawCenteredString(font, "canal " + v.canal(), x + 37, gy + 9, Ecrans.VIF); bouton(g, mx, my, x + 59, gy + 5, 15, 15, "+", v.canal() < 99, false, () -> geste(1, v.canal() + pas, 0)); }
            int y = gy + 27; if (v.stock() == 0) { for (var l : v.lignes()) { ligne(g, l, y); y += 13; } return; }
            // une mémoire : à gauche ce qu'elle garde, dessous où l'envoyer
            int pris = 0; for (var f : v.fichiers()) pris += f.octets(); droite(g, v.fichiers().size() + " / 16 · " + Liaison.poids(pris) + " sur " + Liaison.poids(v.stock()), gx + larg - 10, gy + 25, Ecrans.GRIS); t(g, "Fichiers", gx + 10, gy + 25, Ecrans.GRIS);
            int rangs = 5; haut0 = Math.clamp(haut0, 0, Math.max(0, v.fichiers().size() - rangs)); y = gy + 36; if (v.fichiers().isEmpty()) t(g, "Tends-lui un livre signé, une carte, un plan", gx + 14, y + 3, Ecrans.CLAIR);
            for (int i = haut0; i < Math.min(v.fichiers().size(), haut0 + rangs); i++, y += 14) {
                var f = v.fichiers().get(i); boolean moi = i == choix, sur = mx >= gx + 8 && mx < gx + larg - 8 && my >= y && my < y + 13; g.fill(gx + 8, y, gx + larg - 8, y + 13, moi || sur ? Ecrans.SURVOL : Ecrans.CARTE); if (moi) g.fill(gx + 8, y, gx + 10, y + 13, Ecrans.VIF);
                serre(g, f.nom(), gx + 14, y + 3, 150, Ecrans.CLAIR); droite(g, f.sorte() + " · " + Liaison.poids(f.octets()), gx + larg - 12, y + 3, Ecrans.GRIS); int k = i; zones.add(new Zone(gx + 8, y, larg - 16, 13, () -> choix = k));
            }
            y = gy + 108; boolean la = choix >= 0; bouton(g, mx, my, gx + 8, y, 122, 16, "Ressortir sur papier", la, false, () -> geste(3, choix, 0)); bouton(g, mx, my, gx + 138, y, 122, 16, "Effacer", la, false, () -> { geste(4, choix, 0); choix = -1; });
            y = gy + 131; for (var l : v.lignes()) if (l.couleur() == 3) { ligne(g, l, y); y += 13; }
            if (v.vers().isEmpty()) t(g, "Aucune autre mémoire à portée", gx + 10, y + 3, Ecrans.GRIS);
            for (int i = 0; i < v.vers().size() && y < gy + haut - 28; i++, y += 15) {
                var d = v.vers().get(i); g.fill(gx + 8, y, gx + larg - 8, y + 14, Ecrans.CARTE); if (d.barres() > 0) Antennes.barres(g, gx + 12, y + 12, d.barres(), Ecrans.VERT); serre(g, d.nom(), gx + 27, y + 3, 122, Ecrans.CLAIR); droite(g, la ? duree(d, v.fichiers().get(choix).octets()) : Liaison.debit(d.bits()), gx + larg - 62, y + 3, Ecrans.GRIS); int k = i; bouton(g, mx, my, gx + larg - 58, y, 50, 14, "Envoyer", la && v.part() < 0, la && v.part() < 0, () -> geste(2, choix, k));
            }
            if (v.part() >= 0) { g.fill(gx + 8, gy + haut - 9, gx + larg - 8, gy + haut - 6, Ecrans.CARTE); g.fill(gx + 8, gy + haut - 9, gx + 8 + (int) ((larg - 16) * v.part()), gy + haut - 6, Ecrans.VIF); } else if (dit > 0) t(g, mot, gx + 10, gy + haut - 12, Ecrans.VIF);
        }
        private void ligne(GuiGraphics g, Liaison.Ligne l, int y) { if (l.barres() > 0) Antennes.barres(g, gx + 10, y + 8, l.barres(), l.couleur() == 0 ? Ecrans.GRIS : Ecrans.VERT); int d = l.barres() > 0 ? 26 : 10, n = font.width(l.b()); serre(g, l.a(), gx + d, y, larg - d - n - 16, l.b().isEmpty() ? teinte(l.couleur()) : Ecrans.CLAIR); droite(g, l.b(), gx + larg - 10, y, teinte(l.couleur())); }
    }
    private Donnees() {}
}
