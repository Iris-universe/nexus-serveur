package nexus.client;

import com.mojang.blaze3d.vertex.*;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import nexus.*;
import org.joml.*;

/** Une impression en cours, dessinée d'après ce que la tête sait (Imprimante) : la pièce monte couche par couche, la buse suit le bord qui avance. Et son écran. */
public final class Impression {
    private static final Set<CadreBE> SUIVIES = Collections.newSetFromMap(new WeakHashMap<>());
    public static void suivre(CadreBE b) { SUIVIES.add(b); }
    static void quitter() { SUIVIES.clear(); }

    // --- peindre des boîtes ------------------------------------------------------------------------------------------------------------
    private static final float[] OMBRE = {.5f, 1, .8f, .8f, .62f, .62f};
    /** Une boîte en blocs, dans le repère de ps. */
    private static void boite(VertexConsumer v, PoseStack.Pose m, float x0, float y0, float z0, float x1, float y1, float z1, int c, int lumiere) {
        if (x1 <= x0 || y1 <= y0 || z1 <= z0) return; float[] b = {x0, y0, z0, x1, y1, z1}; var s = NexusClient.image("blanc"); float U = s.getU(.5f), V = s.getV(.5f);
        for (Direction d : Direction.values()) {
            int a = d.getAxis().ordinal(), u = (a + 1) % 3, w = (a + 2) % 3; boolean plus = d.getAxisDirection() == Direction.AxisDirection.POSITIVE; float o = OMBRE[d.ordinal()];
            for (int i = 0; i < 4; i++) { int k = plus ? i : 3 - i; float[] p = new float[3]; p[a] = plus ? b[a + 3] : b[a]; p[u] = k == 1 || k == 2 ? b[u + 3] : b[u]; p[w] = k >= 2 ? b[w + 3] : b[w]; v.addVertex(m, p[0], p[1], p[2]).setColor((int) ((c >> 16 & 255) * o), (int) ((c >> 8 & 255) * o), (int) ((c & 255) * o), 255).setUv(U, V).setOverlay(OverlayTexture.NO_OVERLAY).setLight(lumiere).setNormal(m, d.getStepX(), d.getStepY(), d.getStepZ()); }
        }
    }
    /** Une pièce, son milieu à l'origine. mobile : seulement ce qui bouge à part (vrai) ou seulement le reste (faux). */
    private static void piece(VertexConsumer v, PoseStack.Pose m, String id, int teinte, boolean mobile, int l) {
        float[][] b = Boites.brutes(id); var bion = Catalogue.bion(id); if (b == null || bion == null) return; int[] t = bion.enMm();
        for (float[] x : b) if (x[7] == 3 == mobile) boite(v, m, (x[0] - t[0] / 2f) / 1024, (x[1] - t[1] / 2f) / 1024, (x[2] - t[2] / 2f) / 1024, (x[3] - t[0] / 2f) / 1024, (x[4] - t[1] / 2f) / 1024, (x[5] - t[2] / 2f) / 1024, x[7] == 2 && teinte >= 0 ? CadreModele.melange((int) x[6], teinte) : (int) x[6], l);
    }

    // --- où elle en est ------------------------------------------------------------------------------------------------------------------
    /** La pièce qui sort : où elle est, ses boîtes, l'avancée, et le bout de la buse dans le monde. */
    record Vue(Posee piece, BlockPos pos, int teinte, float[][] boites, float y0, float y1, float front, boolean aller, Vec3 buse) {}
    static CompoundTag travail(Posee p) { return p.reglage.contains("imp") ? p.reglage.getCompound("imp") : null; }
    static Vue vue(CompoundTag i, long t, float partiel) {
        Posee q = Posee.de(i.getCompound("piece")); if (q == null || q.pose.bion() == null) return null; float[][] b = Boites.brutes(q.pose.id()); if (b == null) return null; int[] mm = new int[3]; for (var a : Direction.Axis.values()) mm[a.ordinal()] = q.pose.mmMax(a) - q.pose.mm(a); if (q.pose.rot() != Rot.de(Direction.NORTH)) b = tournees(b, q.pose, mm); BlockPos pos = BlockPos.of(i.getLong("pos"));
        long d = i.getLong("t"); float p = Mth.clamp((i.getInt("fait") + (d < 0 ? 0 : t - d + partiel)) / java.lang.Math.max(1, i.getInt("duree")), 0, .9999f); int n = Mth.clamp(mm[1] / 2, 6, 64); float a = p * n; int k = (int) a; float f = a - k, y0 = mm[1] * k / (float) n, y1 = mm[1] * (k + 1) / (float) n;
        float x0 = 1e9f, x1 = -1e9f, z0 = 1e9f, z1 = -1e9f; for (float[] x : b) if (x[1] < y1 && x[4] > y0) { x0 = java.lang.Math.min(x0, x[0]); x1 = java.lang.Math.max(x1, x[3]); z0 = java.lang.Math.min(z0, x[2]); z1 = java.lang.Math.max(z1, x[5]); } if (x0 > x1) { x0 = z0 = 0; x1 = mm[0]; z1 = mm[2]; }
        boolean aller = k % 2 == 0; float front = aller ? Mth.lerp(f, x0, x1) : Mth.lerp(f, x1, x0), g = f * 7 % 2, z = Mth.lerp(g < 1 ? g : 2 - g, z0, z1); AABB r = q.pose.boite().move(pos); Vec3 coin = new Vec3(r.minX, r.minY, r.minZ);
        return new Vue(q, pos, i.getCompound("r").contains("teinte") ? i.getInt("teinte") : -1, b, y0, y1, front, aller, coin.add(front / 1024, y1 / 1024, z / 1024));
    }
    /** Ses boîtes une fois couchée sur le plateau. */
    private static float[][] tournees(float[][] l, Pose p, int[] mm) {
        int[] t = p.bion().enMm(); float[][] o = new float[l.length][];
        for (int i = 0; i < l.length; i++) { float[] b = l[i]; double[] u = Rot.tourner(p.rot(), b[0] - t[0] / 2.0, b[1] - t[1] / 2.0, b[2] - t[2] / 2.0), v = Rot.tourner(p.rot(), b[3] - t[0] / 2.0, b[4] - t[1] / 2.0, b[5] - t[2] / 2.0); o[i] = b.clone(); for (int a = 0; a < 3; a++) { o[i][a] = (float) (java.lang.Math.min(u[a], v[a]) + mm[a] / 2.0); o[i][a + 3] = (float) (java.lang.Math.max(u[a], v[a]) + mm[a] / 2.0); } } return o;
    }
    /** Ce qui est déjà sorti, dans le repère du monde décalé de `o`. */
    static void objet(VertexConsumer v, PoseStack ps, Vue w, Vec3 o, int l) {
        Pose p = w.piece.pose; AABB r = p.boite().move(w.pos); ps.pushPose(); ps.translate(r.minX - o.x, r.minY - o.y, r.minZ - o.z); var m = ps.last();
        for (float[] b : w.boites) {
            int c = b[7] == 2 && w.teinte >= 0 ? CadreModele.melange((int) b[6], w.teinte) : (int) b[6]; boite(v, m, b[0] / 1024, b[1] / 1024, b[2] / 1024, b[3] / 1024, java.lang.Math.min(b[4], w.y0) / 1024, b[5] / 1024, c, l);
            if (b[1] < w.y1 && b[4] > w.y0) boite(v, m, (w.aller ? b[0] : java.lang.Math.max(b[0], w.front)) / 1024, java.lang.Math.max(b[1], w.y0) / 1024, b[2] / 1024, (w.aller ? java.lang.Math.min(b[3], w.front) : b[3]) / 1024, java.lang.Math.min(b[4], w.y1) / 1024, b[5] / 1024, c, l);
        }
        ps.popPose();
    }

    // --- montée sous un portique : le portique descend, sa poutre avance, la tête file dessus ------------------------------------------
    static void dessin(RenderLevelStageEvent e) {
        if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES || SUIVIES.isEmpty()) return; Minecraft mc = Minecraft.getInstance(); if (mc.level == null) return; Vec3 cam = e.getCamera().getPosition(); PoseStack ps = e.getPoseStack(); var buf = mc.renderBuffers().bufferSource(); boolean un = false;
        for (var it = SUIVIES.iterator(); it.hasNext(); ) {
            CadreBE b = it.next(); if (b.isRemoved() || b.getLevel() != mc.level || !occupee(b)) { it.remove(); continue; } if (Vec3.atCenterOf(b.getBlockPos()).distanceToSqr(cam) > 64 * 64) continue;
            for (Posee t : b.poses()) {
                CompoundTag i = travail(t); if (i == null) continue; Vue w = vue(i, mc.level.getGameTime(), e.getPartialTick().getGameTimeDeltaPartialTick(false)); VertexConsumer v = buf.getBuffer(RenderType.cutout()); un = true; Vec3 c = t.pose.boite().getCenter().add(Vec3.atLowerCornerOf(b.getBlockPos())), repos = c.subtract(0, t.pose.bion().enMm()[1] / 2048.0, 0), d = w == null ? Vec3.ZERO : w.buse.subtract(repos); int l = LevelRenderer.getLightColor(mc.level, b.getBlockPos());
                if (w != null) objet(v, ps, w, cam, l);
                ps.pushPose(); ps.translate(c.x + d.x - cam.x, c.y + d.y - cam.y, c.z + d.z - cam.z); ps.mulPose(Rot.q(t.pose.rot())); piece(v, ps.last(), t.pose.id(), -1, false, l); piece(v, ps.last(), t.pose.id(), -1, true, l); ps.popPose();
                Posee q = i.contains("pose") ? Posee.de(i.getCompound("pose")) : null; if (q == null || q.pose.bion() == null) continue; Vec3 g = q.pose.boite().getCenter().add(Vec3.atLowerCornerOf(BlockPos.of(i.getLong("portique")))); Vector3f k = Rot.q(q.pose.rot()).conjugate().transform(new Vector3f((float) d.x, (float) d.y, (float) d.z));
                ps.pushPose(); ps.translate(g.x - cam.x, g.y - cam.y, g.z - cam.z); ps.mulPose(Rot.q(q.pose.rot())); ps.translate(0, k.y, 0); piece(v, ps.last(), q.pose.id(), -1, false, l); ps.translate(0, 0, k.z); piece(v, ps.last(), q.pose.id(), -1, true, l); ps.popPose();
            }
        }
        if (un) buf.endBatch(RenderType.cutout());
    }
    private static boolean occupee(CadreBE b) { for (Posee p : b.poses()) if (travail(p) != null) return true; return false; }

    // --- dans un cubion qui roule : il avance sur son tuyau, la buse pend au bout de ses câbles --------------------------------------------
    /** Celle qui imprime là-dedans, ou null. */
    static Posee dans(CubionTuyau c) { for (Posee p : c.contenu()) if (travail(p) != null) return p; return null; }
    /** De combien il doit se décaler le long du tuyau. */
    static Vec3 avance(CubionTuyau c, Posee t, Vue w, float angle) { if (w == null) return Vec3.ZERO; Vec3 d = w.buse.subtract(c.milieu(t.pose, angle)); return c.devant().getAxis() == Direction.Axis.X ? new Vec3(d.x, 0, 0) : new Vec3(0, 0, d.z); }
    static void pendre(CubionTuyau c, Posee t, Vue w, Vec3 pas, float angle, PoseStack ps, MultiBufferSource b, Vec3 o, int l) {
        VertexConsumer v = b.getBuffer(RenderType.cutout()); objet(v, ps, w, o, l); float h = t.pose.bion().enMm()[1] / 2048f; Vec3 haut = c.milieu(t.pose, angle).add(pas).subtract(0, h, 0).subtract(o), bout = w.buse.subtract(o);
        ps.pushPose(); ps.translate(bout.x, bout.y + h, bout.z); piece(v, ps.last(), t.pose.id(), -1, true, l); ps.popPose();
        VertexConsumer f = b.getBuffer(RenderType.lines()); var m = ps.last();
        for (int k = 0; k < 4; k++) { double sx = (k & 1) * 2 - 1, sz = (k & 2) - 1; Vec3 a = haut.add(sx * .022, .004, sz * .022), z = bout.add(sx * .008, .014, sz * .008); Vector3f n = z.subtract(a).normalize().toVector3f(); f.addVertex(m, a.toVector3f()).setColor(0xFFC9D2EA).setNormal(m, n.x, n.y, n.z); f.addVertex(m, z.toVector3f()).setColor(0xFFC9D2EA).setNormal(m, n.x, n.y, n.z); }
    }

    // --- son écran ----------------------------------------------------------------------------------------------------------------------------
    public static void vu(Reseau.ImprimanteVu v) { Minecraft mc = Minecraft.getInstance(); if (mc.screen instanceof Ecran e && e.v.pos().equals(v.pos()) && e.v.entite() == v.entite() && !v.ouvre()) e.recevoir(v); else if (v.ouvre()) mc.setScreen(new Ecran(v)); }
    static void ouvrir(CubionTuyau c, Pose tete) { PacketDistributor.sendToServer(new Reseau.ImprimanteGeste(c.getId(), BlockPos.ZERO, tete, 3, "", 0)); }
    static final class Ecran extends Ecrans.Base {
        Reseau.ImprimanteVu v; private final List<Reseau.Imprimable> liste; private int choix, bobine, haut0, age, sec;
        Ecran(Reseau.ImprimanteVu v) { super("Imprimante 3D", 316, 206); this.v = v; liste = v.liste(); int plein = -1; for (int i = 1; i < v.bobines().size(); i += 2) if (v.bobines().get(i) > plein) { plein = v.bobines().get(i); bobine = i / 2; } }
        void recevoir(Reseau.ImprimanteVu n) { v = n; sec = 0; }
        private void geste(int q) { PacketDistributor.sendToServer(new Reseau.ImprimanteGeste(v.entite(), v.pos(), v.tete(), q, liste.isEmpty() ? "" : liste.get(choix).cle(), bobine)); }
        @Override public void tick() { sec++; if (++age % 20 == 0) geste(0); }
        @Override public boolean mouseScrolled(double x, double y, double dx, double dy) { haut0 -= (int) java.lang.Math.signum(dy); return true; }
        private static String duree(int t) { int s = java.lang.Math.max(0, t + 19) / 20; return s < 60 ? s + " s" : s / 60 + " min " + (s % 60 < 10 ? "0" : "") + s % 60; }
        private ItemStack objet(Reseau.Imprimable x, int teinte) { if (x.cle().startsWith("plan:")) { int i = Integer.parseInt(x.cle().substring(5)); return i < minecraft.player.getInventory().items.size() ? minecraft.player.getInventory().items.get(i) : ItemStack.EMPTY; } ItemStack s = CadreBE.objet(x.cle()); CompoundTag t = new CompoundTag(), r = new CompoundTag(); r.putInt("teinte", teinte); t.put("r", r); s.set(Registre.DONNEES.get(), net.minecraft.world.item.component.CustomData.of(t)); return s; }
        @Override void dessin(GuiGraphics g, int mx, int my) {
            boolean marche = v.duree() > 0; int teinte = v.bobines().size() > bobine * 2 ? v.bobines().get(bobine * 2) : 0xE8ECF8, reste = v.bobines().size() > bobine * 2 ? v.bobines().get(bobine * 2 + 1) : 0;
            t(g, "Imprimante 3D", gx + 10, gy + 9, Ecrans.CLAIR); String etat = !v.manque().isEmpty() ? court(v.manque(), 200) : marche ? "Elle imprime" : "Prête"; droite(g, etat, gx + larg - 10, gy + 9, v.manque().isEmpty() ? Ecrans.VERT : Antennes.ROUGE);
            int rangs = 8, L = 176; haut0 = java.lang.Math.clamp(haut0, 0, java.lang.Math.max(0, liste.size() - rangs));
            for (int i = 0; i < rangs && i + haut0 < liste.size(); i++) {
                int k = i + haut0, y = gy + 26 + i * 21; var x = liste.get(k); boolean s = mx >= gx + 8 && mx < gx + 8 + L && my >= y && my < y + 20; g.fill(gx + 8, y, gx + 8 + L, y + 20, s || k == choix ? Ecrans.SURVOL : Ecrans.CARTE); if (k == choix) g.fill(gx + 8, y, gx + 10, y + 20, Ecrans.VIF);
                g.renderItem(objet(x, teinte), gx + 13, y + 2); t(g, court(x.cle().startsWith("plan:") ? "Coque de « " + x.nom() + " »" : x.nom(), L - 28), gx + 33, y + 2, Ecrans.CLAIR); t(g, x.grammes() + " g · " + duree(x.ticks()) + " · " + x.mm() + " mm", gx + 33, y + 11, Ecrans.GRIS); zones.add(new Zone(gx + 8, y, L, 20, () -> choix = k));
            }
            if (liste.size() > rangs) { int h = rangs * 21 - 1, b = java.lang.Math.max(8, h * rangs / liste.size()), y = gy + 26 + (h - b) * haut0 / (liste.size() - rangs); g.fill(gx + 186, gy + 26, gx + 188, gy + 26 + h, Ecrans.CARTE); g.fill(gx + 186, y, gx + 188, y + b, Ecrans.VIF); }
            int x = gx + 196, l = 110; var la = liste.isEmpty() ? null : liste.get(choix); t(g, "Filament", x, gy + 27, Ecrans.GRIS);
            for (int i = 0; i * 2 < v.bobines().size() && i < 6; i++) { int k = i, a = x + i * 18; g.fill(a, gy + 38, a + 15, gy + 53, 0xFF000000 | v.bobines().get(i * 2)); g.renderOutline(a - 1, gy + 37, 17, 17, i == bobine ? Ecrans.VIF : Ecrans.TRAIT); zones.add(new Zone(a, gy + 38, 15, 15, () -> bobine = k)); }
            if (v.bobines().isEmpty()) t(g, "aucune bobine", x, gy + 41, Antennes.ROUGE); else t(g, reste + " g", x, gy + 58, la != null && la.grammes() > reste ? Antennes.ROUGE : Ecrans.CLAIR);
            if (marche) {
                int f = java.lang.Math.min(v.duree(), v.fait() + (v.manque().isEmpty() ? sec : 0)); t(g, court(v.quoi(), l), x, gy + 82, Ecrans.CLAIR); g.fill(x, gy + 95, x + l, gy + 101, Ecrans.CARTE); g.fill(x, gy + 95, x + (int) ((long) l * f / v.duree()), gy + 101, v.manque().isEmpty() ? Ecrans.VIF : Antennes.ROUGE); t(g, 100L * f / v.duree() + " %", x, gy + 106, Ecrans.GRIS); droite(g, "encore " + duree(v.duree() - f), x + l, gy + 106, Ecrans.GRIS);
                bouton(g, mx, my, x, gy + 170, l, 20, "Arrêter", true, false, () -> geste(2));
            } else {
                if (la != null) { g.pose().pushPose(); g.pose().translate(x + 27, gy + 74, 0); g.pose().scale(3.5f, 3.5f, 3.5f); g.renderItem(objet(la, teinte), 0, 0); g.pose().popPose(); }
                bouton(g, mx, my, x, gy + 170, l, 20, "Imprimer", la != null && v.manque().isEmpty() && la.grammes() <= reste, true, () -> geste(1));
            }
            if (!v.mot().isEmpty()) { int y = gy + 136; for (var s : font.split(net.minecraft.network.chat.Component.literal(v.mot()), l)) { g.drawString(font, s, x, y, Antennes.ROUGE, false); y += 10; } }
        }
    }
    private Impression() {}
}
