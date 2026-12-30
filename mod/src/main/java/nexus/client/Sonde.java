package nexus.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.neoforged.neoforge.network.PacketDistributor;
import nexus.*;

/** Ce qu'un capteur mesure, et à partir de quand il allume sa machine. */
public final class Sonde {
    // --- sous le viseur ---------------------------------------------------------------------------------------------------------------
    private static BlockPos ou; private static Pose qui; private static String dit = ""; private static boolean roule; private static long demande;
    public static void lu(Reseau.Lu v) { if (v.pos().equals(ou) && v.pose().equals(qui)) { dit = v.texte(); roule = v.roule(); } }
    /** La molette de la souris, sur un contrôle qui tourne ou qui glisse. */
    static boolean rouler(boolean plus) { if (!roule || !(NexusClient.vu() instanceof BlockPos p) || !p.equals(ou)) return false; PacketDistributor.sendToServer(new Reseau.Rouler(ou, qui, plus ? 1 : -1)); demande = 0; return true; }
    /** La mesure de la pièce visée, relue deux fois par seconde tant qu'on la regarde ; vide : elle ne mesure rien. */
    static String lire(BlockPos p, Pose x) {
        if (!x.bion().venue() || !x.bion().bouton()) return ""; long t = net.minecraft.Util.getMillis(); if (!p.equals(ou) || !x.equals(qui)) { ou = p; qui = x; dit = ""; roule = false; demande = 0; }
        if (t - demande >= 500) { demande = t; PacketDistributor.sendToServer(new Reseau.Lire(p, x)); } return dit;
    }

    public static void vu(Reseau.CapteurVu v) { Minecraft mc = Minecraft.getInstance(); if (mc.screen instanceof Ecran e && e.v.pos().equals(v.pos()) && e.v.pose().equals(v.pose())) e.recevoir(v); else if (v.ouvre() && mc.screen == null) mc.setScreen(new Ecran(v)); }
    /** La jauge montre la mesure ; on y tire le seuil. */
    static final class Ecran extends Ecrans.Base {
        Reseau.CapteurVu v; int age; private boolean tire; private int seuil;
        Ecran(Reseau.CapteurVu v) { super(v.pose().bion().nom(), 236, 0); this.v = v; tailler(); seuil = v.seuil(); }
        /** Deux capteurs ou plus dans la machine : une ligne de plus, pour dire s'il les faut tous. */
        private void tailler() { haut = 92 + 15 * ((v.quois().size() + 1) / 2) + (v.combien() > 1 ? 20 : 0); }
        private int bas() { return gy + haut - (v.combien() > 1 ? 20 : 0); }
        void recevoir(Reseau.CapteurVu n) { v = n; tailler(); if (!tire) seuil = n.seuil(); }
        private void regler(int quoi, int s, boolean dessus) { PacketDistributor.sendToServer(new Reseau.CapteurGeste(v.pos(), v.pose(), quoi, s, dessus)); }
        @Override public void tick() { if (++age % 10 == 0 && !tire) PacketDistributor.sendToServer(new Reseau.CapteurGeste(v.pos(), v.pose(), -1, 0, false)); }
        private int jx() { return gx + 12; } private int jl() { return larg - 24; } private int jy() { return bas() - 58; }
        private void viser(double x) { seuil = Mth.clamp((int) Math.round(v.min() + (x - jx()) * (v.max() - v.min()) / jl()), v.min(), v.max()); }
        @Override public boolean mouseClicked(double x, double y, int b) { if (x >= jx() - 3 && x <= jx() + jl() + 3 && y >= jy() - 5 && y <= jy() + 15) { tire = true; viser(x); return true; } return super.mouseClicked(x, y, b); }
        @Override public boolean mouseDragged(double x, double y, int b, double dx, double dy) { if (!tire) return super.mouseDragged(x, y, b, dx, dy); viser(x); return true; }
        @Override public boolean mouseReleased(double x, double y, int b) { if (tire) { tire = false; regler(v.quoi(), seuil, v.dessus()); } return super.mouseReleased(x, y, b); }
        @Override public boolean mouseScrolled(double x, double y, double dx, double dy) { seuil = Mth.clamp(seuil + (int) Math.signum(dy) * (hasShiftDown() ? 10 : 1), v.min(), v.max()); regler(v.quoi(), seuil, v.dessus()); return true; }
        private int x(int n) { return jx() + Math.round(jl() * Mth.clamp((n - v.min()) / (float) (v.max() - v.min()), 0, 1)); }
        @Override void dessin(GuiGraphics g, int mx, int my) {
            t(g, title.getString(), gx + 12, gy + 9, Ecrans.CLAIR); droite(g, v.texte(), gx + larg - 12, gy + 9, Ecrans.VIF); int l = (larg - 28) / 2;
            for (int i = 0; i < v.quois().size(); i++) { int n = i, bx = gx + 12 + i % 2 * (l + 4), by = gy + 24 + i / 2 * 15; boolean moi = i == v.quoi(), sur = mx >= bx && mx < bx + l && my >= by && my < by + 13; g.fill(bx, by, bx + l, by + 13, moi || sur ? Ecrans.SURVOL : Ecrans.CARTE); if (moi) g.fill(bx, by, bx + 2, by + 13, Ecrans.VIF); serre(g, v.quois().get(i), bx + 6, by + 3, l - 8, moi ? Ecrans.CLAIR : Ecrans.GRIS); if (!moi) zones.add(new Zone(bx, by, l, 13, () -> regler(n, 0, true))); }
            int y = jy(), s = x(seuil); g.fill(jx(), y, jx() + jl(), y + 10, Ecrans.CARTE); g.fill(v.dessus() ? s : jx(), y + 8, v.dessus() ? jx() + jl() : s, y + 10, Ecrans.VERT); g.fill(jx(), y, x(v.v()), y + 7, v.vrai() ? Ecrans.VERT : Ecrans.VIF); g.fill(s - 1, y - 3, s + 1, y + 13, Ecrans.CLAIR);
            y = bas() - 36; bouton(g, mx, my, gx + 12, y, 92, 16, v.dessus() ? "Au-dessus de" : "En dessous de", true, false, () -> regler(v.quoi(), seuil, !v.dessus())); int p = hasShiftDown() ? 10 : 1;
            bouton(g, mx, my, gx + 110, y, 16, 16, "-", true, false, () -> regler(v.quoi(), Math.max(v.min(), seuil - p), v.dessus())); g.drawCenteredString(font, "" + seuil, gx + 146, y + 4, Ecrans.CLAIR); bouton(g, mx, my, gx + 166, y, 16, 16, "+", true, false, () -> regler(v.quoi(), Math.min(v.max(), seuil + p), v.dessus()));
            t(g, v.vrai() ? "● Allumé" : "● Éteint", gx + 12, bas() - 13, v.vrai() ? Ecrans.VERT : Ecrans.GRIS);
            if (v.combien() > 1) for (int i = 0; i < 2; i++) { boolean tous = i == 1, moi = v.tous() == tous; int bx = gx + 12 + i * (l + 4), by = bas(); boolean sur = mx >= bx && mx < bx + l && my >= by && my < by + 13; g.fill(bx, by, bx + l, by + 13, moi || sur ? Ecrans.SURVOL : Ecrans.CARTE); if (moi) g.fill(bx, by, bx + 2, by + 13, Ecrans.VIF); serre(g, tous ? "Les " + v.combien() + " à la fois" : "Un seul suffit", bx + 6, by + 3, l - 8, moi ? Ecrans.CLAIR : Ecrans.GRIS); if (!moi) zones.add(new Zone(bx, by, l, 13, () -> PacketDistributor.sendToServer(new Reseau.CapteurGeste(v.pos(), v.pose(), -2, 0, tous)))); }
        }
    }
    private Sonde() {}
}
