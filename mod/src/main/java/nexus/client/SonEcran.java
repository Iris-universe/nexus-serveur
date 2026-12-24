package nexus.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.neoforged.neoforge.network.PacketDistributor;
import nexus.*;

/** La file d'un lecteur : clic sur un morceau, il joue. */
final class SonEcran extends Ecrans.Base {
    private final BlockPos ou; private final Pose pose; private int glisse = -1;
    SonEcran(BlockPos ou, Posee p) { super(p.pose.bion().nom(), 230, 74 + 13 * Math.max(3, Son.file(p.reglage).size())); this.ou = ou; pose = p.pose; }
    private void dire(int quoi, int n) { PacketDistributor.sendToServer(new Reseau.Sonner(ou, pose, quoi, n)); }
    @Override void dessin(GuiGraphics g, int mx, int my) {
        if (!(minecraft.level.getBlockEntity(ou) instanceof CadreBE b) || b.trouver(pose) == null) { onClose(); return; } Posee p = b.trouver(pose); var r = p.reglage; var f = Son.file(r); var a = minecraft.level.registryAccess(); var c = Son.cours(r, a, minecraft.level.getGameTime()); int ici = c != null ? c.rang() : r.getInt(Son.RANG), y = gy + 24;
        t(g, title.getString(), gx + 10, gy + 9, Ecrans.CLAIR); if (!Sons.branche(b, p)) { String m = "Colle-lui un haut-parleur"; t(g, m, gx + larg - 28 - font.width(m), gy + 9, 0xFFE65C5C); }
        if (f.isEmpty()) t(g, "Tends-lui un disque : il le copie", gx + 14, y + 14, Ecrans.GRIS);
        for (int i = 0; i < f.size(); i++) { int k = i; var m = Son.morceau(a, f.get(i)); boolean s = mx >= gx + 10 && mx < gx + larg - 26 && my >= y && my < y + 12; if (i == ici) g.fill(gx + 10, y, gx + 12, y + 11, Ecrans.VIF); t(g, font.plainSubstrByWidth(m == null ? f.get(i) : m.description().getString(), larg - 46), gx + 17, y + 2, i == ici || s ? Ecrans.CLAIR : Ecrans.GRIS); zones.add(new Zone(gx + 10, y, larg - 36, 12, () -> dire(2, k))); bouton(g, mx, my, gx + larg - 23, y, 12, 11, "x", true, false, () -> dire(3, k)); y += 13; }
        y = gy + haut - 42; bouton(g, mx, my, gx + 10, y, 24, 15, "<<", !f.isEmpty(), false, () -> dire(1, -1)); bouton(g, mx, my, gx + 38, y, 56, 15, c != null ? "Pause" : "Lire", !f.isEmpty(), c == null, () -> dire(0, 0)); bouton(g, mx, my, gx + 98, y, 24, 15, ">>", !f.isEmpty(), false, () -> dire(1, 1));
        int v = glisse >= 0 ? glisse : Son.volume(r), x = gx + 10, l = larg - 20; y = gy + haut - 17; g.fill(x, y + 2, x + l, y + 5, Ecrans.TRAIT); g.fill(x, y + 2, x + l * v / 100, y + 5, Ecrans.VIF); g.fill(x + l * v / 100 - 1, y, x + l * v / 100 + 2, y + 7, Ecrans.CLAIR); String s = "Volume " + v; t(g, s, gx + larg - 10 - font.width(s), y - 20, Ecrans.GRIS);
    }
    private int volume(double x) { return (int) Math.clamp(Math.round((x - gx - 10) * 100 / (larg - 20)), 0L, 100L); }
    @Override public boolean mouseClicked(double x, double y, int b) { if (y >= gy + haut - 20 && y < gy + haut - 6 && x >= gx + 6 && x < gx + larg - 6) { glisse = volume(x); return true; } return super.mouseClicked(x, y, b); }
    @Override public boolean mouseDragged(double x, double y, int b, double dx, double dy) { if (glisse < 0) return super.mouseDragged(x, y, b, dx, dy); glisse = volume(x); return true; }
    @Override public boolean mouseReleased(double x, double y, int b) { if (glisse < 0) return super.mouseReleased(x, y, b); dire(4, glisse); glisse = -1; return true; }
    @Override public boolean keyPressed(int k, int s, int m) { if (minecraft.options.keyInventory.matches(k, s)) { onClose(); return true; } return super.keyPressed(k, s, m); }
}
