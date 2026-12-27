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
    static void quitter() { SUIVIES.removeIf(Bascule::reste); }

    // --- peindre des boîtes ------------------------------------------------------------------------------------------------------------
    private static final float[] OMBRE = {.5f, 1, .8f, .8f, .62f, .62f};
    /** Une boîte en blocs, dans le repère de ps. */
    static void boite(VertexConsumer v, PoseStack.Pose m, float x0, float y0, float z0, float x1, float y1, float z1, int c, int lumiere) {
        if (x1 <= x0 || y1 <= y0 || z1 <= z0) return; var s = NexusClient.blanc(); float U = s.getU(.5f), V = s.getV(.5f); Matrix4f a = m.pose();
        // des milliers par image : les huit coins une fois chacun, rien à ramasser après
        for (int i = 0; i < 8; i++) a.transformPosition((i & 1) == 0 ? x0 : x1, (i & 2) == 0 ? y0 : y1, (i & 4) == 0 ? z0 : z1, COINS[i]);
        for (int f = 0; f < 6; f++) {
            float o = OMBRE[f]; int t = 0xFF000000 | (int) ((c >> 16 & 255) * o) << 16 | (int) ((c >> 8 & 255) * o) << 8 | (int) ((c & 255) * o); int[] q = FACES[f]; Vector3f n = m.transformNormal(f == 4 ? -1 : f == 5 ? 1 : 0, f == 0 ? -1 : f == 1 ? 1 : 0, f == 2 ? -1 : f == 3 ? 1 : 0, NORMALE);
            for (int i = 0; i < 4; i++) { Vector3f p = COINS[q[i]]; v.addVertex(p.x, p.y, p.z, t, U, V, OverlayTexture.NO_OVERLAY, lumiere, n.x, n.y, n.z); }
        }
    }
    /** Les coins d'une boîte (1 : x, 2 : y, 4 : z), et ceux de chaque face, dans l'ordre de Direction. Sur le fil du dessin seulement. */
    private static final Vector3f[] COINS = {new Vector3f(), new Vector3f(), new Vector3f(), new Vector3f(), new Vector3f(), new Vector3f(), new Vector3f(), new Vector3f()}; private static final Vector3f NORMALE = new Vector3f();
    private static final int[][] FACES = new int[6][4];
    static { for (Direction d : Direction.values()) { int a = d.getAxis().ordinal(), u = 1 << (a + 1) % 3, w = 1 << (a + 2) % 3; boolean plus = d.getAxisDirection() == Direction.AxisDirection.POSITIVE; for (int i = 0; i < 4; i++) { int k = plus ? i : 3 - i; FACES[d.ordinal()][i] = (plus ? 1 << a : 0) | (k == 1 || k == 2 ? u : 0) | (k >= 2 ? w : 0); } } }
    /** Une pièce, son milieu à l'origine. mobile : seulement ce qui bouge à part (vrai) ou seulement le reste (faux). */
    static void piece(VertexConsumer v, PoseStack.Pose m, String id, int teinte, boolean mobile, int l) {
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

    // --- la fraise : elle suit les pistes, perce, puis fait le tour ------------------------------------------------------------------------
    private static final int FIBRE = 0xC9B98A;
    /** Dessine ce qui est déjà taillé et la poussière ; rend le bout de la fraise dans le monde, ou null. */
    private static Vec3 tailler(VertexConsumer v, PoseStack ps, CompoundTag i, long t, float partiel, Vec3 cam, int l) {
        Posee q = Posee.de(i.getCompound("piece")); Circuit c = q == null || q.pose.bion() == null ? null : Circuit.de(q.pose.id()); if (c == null) return null; long d = i.getLong("t"); boolean marche = d >= 0; float s = Mth.clamp((i.getInt("fait") + (marche ? t - d + partiel : 0)) / java.lang.Math.max(1, i.getInt("duree")), 0, 1) * c.longueur();
        BlockPos pos = BlockPos.of(i.getLong("pos")); AABB r = q.pose.boite().move(pos); float[] ou = c.ou(s); ps.pushPose(); ps.translate(r.minX - cam.x, r.minY - cam.y, r.minZ - cam.z); var m = ps.last();
        // la plaque fait 1,6 mm : le cuivre est là, et la fraise l'enlève autour de chaque piste
        Soudage.cuivre(v, m, c.taille(), 0, 0, 0, s, l);
        if (s > c.debutTour()) for (var p : c.chemin()) if (p.coupe() && p.debut() >= c.debutTour() && p.debut() < s) { float f = java.lang.Math.min(1, (s - p.debut()) / (p.fin() - p.debut())), x1 = Mth.lerp(f, p.x0(), p.x1()), z1 = Mth.lerp(f, p.z0(), p.z1()); boite(v, m, (java.lang.Math.min(p.x0(), x1) - .5f) / 1024, 1.5f / 1024, (java.lang.Math.min(p.z0(), z1) - .5f) / 1024, (java.lang.Math.max(p.x0(), x1) + .5f) / 1024, 2.25f / 1024, (java.lang.Math.max(p.z0(), z1) + .5f) / 1024, 0x0B0C10, l); }
        if (marche && ou[2] == 1) for (int k = 0; k < 7; k++) { float a = (t % 1000 + partiel) * .35f + k * .143f; a -= Mth.floor(a); float g = k * 2.4f + (t / 3 + k) % 7, x = ou[0] + Mth.cos(g) * a * 5, z = ou[1] + Mth.sin(g) * a * 5, y = 2 + 5 * a * (1.2f - a), e = .35f; boite(v, m, (x - e) / 1024, (y - e) / 1024, (z - e) / 1024, (x + e) / 1024, (y + e) / 1024, (z + e) / 1024, k % 2 == 0 ? 0xF0B068 : FIBRE, l); }
        ps.popPose(); return new Vec3(r.minX + ou[0] / 1024, r.minY + (Circuit.EP + (ou[2] == 1 ? 0 : 3)) / 1024, r.minZ + ou[1] / 1024);
    }

    // --- montée sous un portique : le portique descend, sa poutre avance, la tête file dessus ------------------------------------------
    static void dessin(RenderLevelStageEvent e) {
        if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES || SUIVIES.isEmpty()) return; Minecraft mc = Minecraft.getInstance(); if (mc.level == null) return; Vec3 cam = e.getCamera().getPosition(); PoseStack ps = e.getPoseStack(); var buf = mc.renderBuffers().bufferSource(); boolean un = false;
        for (var it = SUIVIES.iterator(); it.hasNext(); ) {
            CadreBE b = it.next(); if (b.getLevel() != mc.level) continue; if (b.isRemoved() || !occupee(b)) { it.remove(); continue; } if (Vec3.atCenterOf(b.getBlockPos()).distanceToSqr(cam) > 64 * 64) continue;
            for (Posee t : b.poses()) {
                CompoundTag i = travail(t); if (i == null) continue; boolean fraise = i.getBoolean("fraise"); long now = mc.level.getGameTime(); float partiel = e.getPartialTick().getGameTimeDeltaPartialTick(false); Vue w = fraise ? null : vue(i, now, partiel); VertexConsumer v = buf.getBuffer(RenderType.cutout()); un = true; Vec3 c = t.pose.boite().getCenter().add(Vec3.atLowerCornerOf(b.getBlockPos())), repos = c.subtract(0, t.pose.bion().enMm()[1] / 2048.0, 0), bout = fraise ? tailler(v, ps, i, now, partiel, cam, LevelRenderer.getLightColor(mc.level, b.getBlockPos())) : w == null ? null : w.buse, d = bout == null ? Vec3.ZERO : bout.subtract(repos); int l = LevelRenderer.getLightColor(mc.level, b.getBlockPos());
                Posee q = i.contains("pose") ? Posee.de(i.getCompound("pose")) : null, lit = i.contains("lit") ? Posee.de(i.getCompound("lit")) : null; if (q != null && q.pose.bion() == null) q = null; Vector3f k = q == null ? new Vector3f() : Rot.q(q.pose.rot()).conjugate().transform(new Vector3f((float) d.x, (float) d.y, (float) d.z));
                // le plateau avance à la place de la tête : tout est décalé d'autant, la buse reste au milieu
                Vec3 pas = Vec3.ZERO; if (q != null && lit != null && lit.pose.bion() != null && mc.level.getBlockEntity(BlockPos.of(i.getLong("litou"))) instanceof CadreBE lb && lb.poses().stream().anyMatch(x -> x.pose.equals(lit.pose) && x.reglage.getBoolean("bouge"))) { Vector3f r = Rot.q(q.pose.rot()).transform(new Vector3f(0, 0, -k.z)); pas = new Vec3(r.x, r.y, r.z); k.z = 0; Vec3 g = lit.pose.boite().getCenter().add(Vec3.atLowerCornerOf(BlockPos.of(i.getLong("litou")))).add(pas); ps.pushPose(); ps.translate(g.x - cam.x, g.y - cam.y, g.z - cam.z); ps.mulPose(Rot.q(lit.pose.rot())); piece(v, ps.last(), lit.pose.id(), -1, false, l); ps.popPose(); }
                if (w != null) objet(v, ps, w, cam.subtract(pas), l); d = d.add(pas);
                ps.pushPose(); ps.translate(c.x + d.x - cam.x, c.y + d.y - cam.y, c.z + d.z - cam.z); ps.mulPose(Rot.q(t.pose.rot())); piece(v, ps.last(), t.pose.id(), -1, false, l); piece(v, ps.last(), t.pose.id(), -1, true, l); ps.popPose();
                if (q == null) continue; Vec3 g = q.pose.boite().getCenter().add(Vec3.atLowerCornerOf(BlockPos.of(i.getLong("portique"))));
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
    static void ouvrir(CubionTuyau c, Pose tete) { PacketDistributor.sendToServer(new Reseau.ImprimanteGeste(c.getId(), BlockPos.ZERO, tete, 3, "", 0, null, new byte[0])); }
    static final class Ecran extends Ecrans.Base {
        Reseau.ImprimanteVu v; private final List<Reseau.Imprimable> base; private List<Reseau.Imprimable> liste; private final boolean fraise; private int choix, bobine, haut0, age, sec;
        Ecran(Reseau.ImprimanteVu v) { super(v.vitesse() == 0 ? "Fraiseuse" : "Imprimante 3D", 316, 214); this.v = v; fraise = v.vitesse() == 0; base = v.liste(); if (fraise) Traceur.relire(); else Fichiers.relire(); refaire(); int plein = -1; for (int i = 1; i < v.bobines().size(); i += 2) if (v.bobines().get(i) > plein) { plein = v.bobines().get(i); bobine = i / 2; } }
        /** Tes fichiers d'abord, puis ce que ce monde propose. */
        private void refaire() { List<Reseau.Imprimable> l = new ArrayList<>(); if (!fraise) for (var f : Fichiers.LISTE) l.add(new Reseau.Imprimable("fichier:" + f.nom, f.nom, f.modele == null ? 0 : f.modele.grammes(), f.modele == null ? 0 : Imprimante.duree(v.vitesse(), f.modele.grammes()), f.modele == null ? 0 : java.util.Arrays.stream(f.modele.mm()).max().getAsInt())); else for (var c : Traceur.LISTE) l.add(new Reseau.Imprimable("circuit:" + c.nom, c.nom, c.points, 0, c.trace == null ? 0 : java.lang.Math.max(c.trace.mm[0], c.trace.mm[1]))); l.addAll(base); liste = l; choix = java.lang.Math.clamp(choix, 0, java.lang.Math.max(0, l.size() - 1)); }
        private static Fichiers.Un fichier(Reseau.Imprimable x) { if (x != null && x.cle().startsWith("fichier:")) for (var f : Fichiers.LISTE) if (f.nom.equals(x.cle().substring(8))) return f; return null; }
        @Override public void onFilesDrop(List<java.nio.file.Path> l) { if (fraise) { String n = Traceur.deposer(l); if (n != null) choisir(n); return; } String n = Fichiers.deposer(l); if (n == null) return; refaire(); for (int i = 0; i < liste.size(); i++) if (liste.get(i).cle().equals("fichier:" + n)) { choix = i; haut0 = i; } }
        void recevoir(Reseau.ImprimanteVu n) { v = n; sec = 0; }
        private void geste(int q) { PacketDistributor.sendToServer(new Reseau.ImprimanteGeste(v.entite(), v.pos(), v.tete(), q, q != 1 || liste.isEmpty() ? "" : liste.get(choix).cle(), bobine, q == 1 && !liste.isEmpty() && fichier(liste.get(choix)) instanceof Fichiers.Un f ? f.modele : null, q == 1 && !liste.isEmpty() && circuit(liste.get(choix)) instanceof Traceur.Un c && c.trace != null ? c.trace.emballer() : new byte[0])); }
        private static Traceur.Un circuit(Reseau.Imprimable x) { if (x != null && x.cle().startsWith("circuit:")) for (var c : Traceur.LISTE) if (c.nom.equals(x.cle().substring(8))) return c; return null; }
        /** Un dessin vient d'être fait ou retouché : on le retrouve choisi. */
        void choisir(String n) { refaire(); for (int i = 0; i < liste.size(); i++) if (liste.get(i).cle().equals("circuit:" + n)) { choix = i; haut0 = i; } }
        @Override public void tick() { sec++; if (++age % 20 == 0) geste(0); }
        @Override public boolean mouseScrolled(double x, double y, double dx, double dy) { haut0 -= (int) java.lang.Math.signum(dy); return true; }
        private static String duree(int t) { int s = java.lang.Math.max(0, t + 19) / 20; return s < 60 ? s + " s" : s / 60 + " min " + (s % 60 < 10 ? "0" : "") + s % 60; }
        private ItemStack objet(Reseau.Imprimable x, int teinte) { if (x.cle().startsWith("plan:")) { int i = Integer.parseInt(x.cle().substring(5)); return i < minecraft.player.getInventory().items.size() ? minecraft.player.getInventory().items.get(i) : ItemStack.EMPTY; } if (x.cle().startsWith("scan:")) return CadreBE.objet(x.cle().split(":", 4)[3]); ItemStack s = CadreBE.objet(x.cle()); CompoundTag t = new CompoundTag(), r = new CompoundTag(); r.putInt("teinte", teinte); t.put("r", r); s.set(Registre.DONNEES.get(), net.minecraft.world.item.component.CustomData.of(t)); return s; }
        @Override void dessin(GuiGraphics g, int mx, int my) {
            if (Fichiers.change) { Fichiers.change = false; refaire(); }
            boolean marche = v.duree() > 0; int teinte = v.bobines().size() > bobine * 2 ? v.bobines().get(bobine * 2) : 0xE8ECF8, reste = v.bobines().size() > bobine * 2 ? v.bobines().get(bobine * 2 + 1) : 0;
            t(g, fraise ? "Fraiseuse" : "Imprimante 3D", gx + 10, gy + 9, Ecrans.CLAIR); String etat = !v.manque().isEmpty() ? court(v.manque(), 200) : marche ? fraise ? "Elle taille" : "Elle imprime" : "Prête"; droite(g, etat, gx + larg - 10, gy + 9, v.manque().isEmpty() ? Ecrans.VERT : Antennes.ROUGE);
            int rangs = fraise ? 7 : 8, L = 176; haut0 = java.lang.Math.clamp(haut0, 0, java.lang.Math.max(0, liste.size() - rangs));
            for (int i = 0; i < rangs && i + haut0 < liste.size(); i++) {
                int k = i + haut0, y = gy + 26 + i * 21; var x = liste.get(k); boolean s = mx >= gx + 8 && mx < gx + 8 + L && my >= y && my < y + 20; g.fill(gx + 8, y, gx + 8 + L, y + 20, s || k == choix ? Ecrans.SURVOL : Ecrans.CARTE); if (k == choix) g.fill(gx + 8, y, gx + 10, y + 20, Ecrans.VIF);
                var un = fichier(x); var cir = circuit(x); if (cir != null) { if (cir.trace != null) Traceur.montrer(g, cir.trace, gx + 21, y + 10, 17); } else if (un != null) { if (un.modele != null) Fichiers.montrer(g, un.modele, teinte, gx + 21, y + 10, 14, 35); } else g.renderItem(objet(x, teinte), gx + 13, y + 2); serre(g, x.cle().startsWith("plan:") ? "Coque de « " + x.nom() + " »" : x.nom(), gx + 33, y + 2, L - 28, Ecrans.CLAIR); t(g, cir != null ? cir.mot.isEmpty() ? cir.points + " points · " + cir.trace.mm[0] + " × " + cir.trace.mm[1] + " mm" : court(cir.mot, L - 28) : un != null && un.modele == null ? court(un.mot, L - 28) : (fraise ? x.grammes() + " points · " : x.grammes() + " g · ") + duree(x.ticks()) + " · " + x.mm() + " mm", gx + 33, y + 11, un != null && un.rate() || cir != null && !cir.mot.isEmpty() ? Antennes.ROUGE : Ecrans.GRIS); zones.add(new Zone(gx + 8, y, L, 20, () -> choix = k));
            }
            if (liste.size() > rangs) { int h = rangs * 21 - 1, b = java.lang.Math.max(8, h * rangs / liste.size()), y = gy + 26 + (h - b) * haut0 / (liste.size() - rangs); g.fill(gx + 186, gy + 26, gx + 188, gy + 26 + h, Ecrans.CARTE); g.fill(gx + 186, y, gx + 188, y + b, Ecrans.VIF); }
            int x = gx + 196, l = 110; var la = liste.isEmpty() ? null : liste.get(choix); if (!fraise) t(g, "Filament", x, gy + 27, Ecrans.GRIS);
            for (int i = 0; !fraise && i * 2 < v.bobines().size() && i < 6; i++) { int k = i, a = x + i * 18; g.fill(a, gy + 38, a + 15, gy + 53, 0xFF000000 | v.bobines().get(i * 2)); g.renderOutline(a - 1, gy + 37, 17, 17, i == bobine ? Ecrans.VIF : Ecrans.TRAIT); zones.add(new Zone(a, gy + 38, 15, 15, () -> bobine = k)); }
            if (fraise) { if (la != null) { int y = gy + 27; for (var s : font.split(net.minecraft.network.chat.Component.literal(la.nom()), l)) { g.drawString(font, s, x, y, Ecrans.CLAIR, false); y += 10; } } } else if (v.bobines().isEmpty()) t(g, "aucune bobine", x, gy + 41, Antennes.ROUGE); else t(g, reste + " g", x, gy + 58, la != null && la.grammes() > reste ? Antennes.ROUGE : Ecrans.CLAIR);
            if (marche) {
                int f = java.lang.Math.min(v.duree(), v.fait() + (v.manque().isEmpty() ? sec : 0)); serre(g, v.quoi(), x, gy + 82, l, Ecrans.CLAIR); g.fill(x, gy + 95, x + l, gy + 101, Ecrans.CARTE); g.fill(x, gy + 95, x + (int) ((long) l * f / v.duree()), gy + 101, v.manque().isEmpty() ? Ecrans.VIF : Antennes.ROUGE); t(g, 100L * f / v.duree() + " %", x, gy + 106, Ecrans.GRIS); droite(g, "encore " + duree(v.duree() - f), x + l, gy + 106, Ecrans.GRIS);
                bouton(g, mx, my, x, gy + 170, l, 20, "Arrêter", true, false, () -> geste(2));
            } else {
                var un = fichier(la); var cir = circuit(la); if (cir != null) {
                    if (cir.trace != null) Traceur.montrer(g, cir.trace, x + 55, gy + 104, 76); bouton(g, mx, my, x, gy + 150, l, 16, cir.trace != null && cir.trace.importe != null ? "Fichier KiCad" : "Modifier", cir.trace != null && cir.trace.importe == null, false, () -> minecraft.setScreen(new Traceur.Ecran(this, cir)));
                } else if (un != null) {
                    if (un.modele != null) Fichiers.montrer(g, un.modele, teinte, x + 55, gy + 98, 46, (System.currentTimeMillis() % 9000) / 25f);
                    bouton(g, mx, my, x, gy + 150, 14, 16, "-", un.echelle > 0, false, () -> Fichiers.regler(un, un.echelle - 1, un.face)); String e = Fichiers.ECHELLES[un.echelle] + " %"; t(g, e, x + 34 - font.width(e) / 2, gy + 154, Ecrans.CLAIR); bouton(g, mx, my, x + 54, gy + 150, 14, 16, "+", un.echelle < Fichiers.ECHELLES.length - 1, false, () -> Fichiers.regler(un, un.echelle + 1, un.face)); bouton(g, mx, my, x + 72, gy + 150, 38, 16, "Tourne", true, false, () -> Fichiers.regler(un, un.echelle, (un.face + 1) % 6));
                } else if (la != null) { g.pose().pushPose(); g.pose().translate(fraise ? x + 11 : x + 27, gy + 68, 0); g.pose().scale(fraise ? 5.5f : 3.5f, fraise ? 5.5f : 3.5f, fraise ? 5.5f : 3.5f); g.renderItem(objet(la, teinte), 0, 0); g.pose().popPose(); }
                bouton(g, mx, my, x, gy + 170, l, 20, fraise ? "Tailler" : "Imprimer", la != null && v.manque().isEmpty() && (fraise || la.grammes() <= reste) && (un == null || un.modele != null && un.mot.isEmpty()) && (cir == null || cir.mot.isEmpty()), true, () -> geste(1));
            }
            if (fraise) { bouton(g, mx, my, gx + 8, gy + 193, 100, 16, "Dessiner un circuit", true, false, () -> minecraft.setScreen(new Traceur.Ecran(this, null))); boolean pied = mx >= gx + 114 && mx < gx + 300 && my >= gy + 193 && my < gy + 209; t(g, "Glisse un .kicad_pcb · dossier", gx + 116, gy + 197, pied ? Ecrans.CLAIR : Ecrans.GRIS); zones.add(new Zone(gx + 114, gy + 193, 186, 16, Traceur::ouvrir)); }
            if (!fraise) { boolean pied = mx >= gx + 8 && mx < gx + 184 && my >= gy + 197 && my < gy + 209; t(g, "Glisse ici un fichier .stl · dossier", gx + 10, gy + 199, pied ? Ecrans.CLAIR : Ecrans.GRIS); zones.add(new Zone(gx + 8, gy + 197, 176, 12, Fichiers::ouvrir)); }
            if (!v.mot().isEmpty()) { int y = gy + 128; for (var s : font.split(net.minecraft.network.chat.Component.literal(v.mot()), l)) { g.drawString(font, s, x, y, Antennes.ROUGE, false); y += 10; } }
        }
    }

    // --- les fichiers du joueur : le dossier nexus-modeles du jeu ------------------------------------------------------------------------------
    /** Tout reste sur sa machine : seule la forme allégée part au serveur, quand il lance l'impression. */
    static final class Fichiers {
        static final int[] ECHELLES = {10, 25, 50, 75, 100, 150, 200, 300, 500, 1000}; static final List<Un> LISTE = new ArrayList<>(); static volatile boolean change; private static String dernier = "";
        static final class Un { final java.nio.file.Path ou; final String nom; final long date; int echelle = 4, face; private float[] stl; volatile Modele modele; volatile String mot = "Lecture…"; int tour; Un(java.nio.file.Path p, String n, long d) { ou = p; nom = n; date = d; } boolean rate() { return modele == null && !mot.endsWith("…"); } }
        private static final java.util.concurrent.ExecutorService FIL = java.util.concurrent.Executors.newSingleThreadExecutor(r -> { Thread t = new Thread(r, "nexus-modeles"); t.setDaemon(true); t.setPriority(Thread.MIN_PRIORITY); return t; });
        private static java.nio.file.Path dossier() { return Minecraft.getInstance().gameDirectory.toPath().resolve("nexus-modeles"); }
        private static boolean stl(java.nio.file.Path p) { return p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".stl"); }
        private static String nom(java.nio.file.Path p) { String s = p.getFileName().toString(); s = Plan.propre(s.substring(0, s.length() - 4).replace('_', ' '), 32); return s.isEmpty() ? "Sans nom" : s; }
        /** 64 fichiers au plus, les plus récents d'abord ; ceux déjà lus le restent. */
        static void relire() {
            var d = dossier(); List<Un> l = new ArrayList<>(); if (java.nio.file.Files.isDirectory(d)) try (var s = java.nio.file.Files.list(d)) {
                for (var p : s.filter(Fichiers::stl).toList()) { long t = java.nio.file.Files.getLastModifiedTime(p).toMillis(); Un u = LISTE.stream().filter(x -> x.ou.equals(p) && x.date == t).findFirst().orElse(null); if (u == null) { String n = nom(p), b = n; for (int i = 2; pris(l, b); i++) b = Plan.propre(n, 28) + " " + i; u = new Un(p, b, t); } l.add(u); }
            } catch (java.io.IOException e) { com.mojang.logging.LogUtils.getLogger().warn("nexus-modeles illisible", e); }
            l.sort(Comparator.comparingLong((Un u) -> u.date).reversed()); LISTE.clear(); LISTE.addAll(l.subList(0, java.lang.Math.min(64, l.size()))); for (Un u : LISTE) if (u.modele == null && u.tour == 0) regler(u, u.echelle, u.face);
        }
        private static boolean pris(List<Un> l, String n) { for (Un u : l) if (u.nom.equals(n)) return true; return false; }
        static void regler(Un u, int echelle, int face) {
            u.echelle = echelle; u.face = face; int t = ++u.tour; u.mot = "Allégement…"; float[] garde = u.stl;
            FIL.execute(() -> { if (t != u.tour) return; Modele m = null; String mot = ""; try { float[] s = garde != null ? garde : Modele.stl(u.ou); if (s.length < 9 * 100_000) u.stl = s; m = Modele.de(u.nom, s, face, ECHELLES[echelle] / 100.0); mot = java.util.Objects.requireNonNullElse(m.refus(), ""); if (!mot.isEmpty()) m = null; } catch (java.io.IOException | RuntimeException | OutOfMemoryError e) { mot = e instanceof java.io.IOException && e.getMessage() != null ? e.getMessage() : "Fichier illisible"; } if (t == u.tour) { u.mot = mot; u.modele = m; change = true; } });
        }
        /** Copie ce qu'on a glissé sur l'écran dans le dossier. Rend le nom du dernier. */
        static String deposer(List<java.nio.file.Path> l) {
            String n = null; for (var p : l) if (stl(p) && java.nio.file.Files.isRegularFile(p)) try { java.nio.file.Files.createDirectories(dossier()); var o = dossier().resolve(p.getFileName().toString()); if (!o.toAbsolutePath().equals(p.toAbsolutePath())) java.nio.file.Files.copy(p, o, java.nio.file.StandardCopyOption.REPLACE_EXISTING); java.nio.file.Files.setLastModifiedTime(o, java.nio.file.attribute.FileTime.fromMillis(System.currentTimeMillis())); relire(); for (Un u : LISTE) if (u.ou.equals(o)) n = u.nom; } catch (java.io.IOException e) { com.mojang.logging.LogUtils.getLogger().warn("Copie ratée : {}", p, e); } return n;
        }
        static void ouvrir() { try { java.nio.file.Files.createDirectories(dossier()); net.minecraft.Util.getPlatform().openPath(dossier()); } catch (java.io.IOException e) { com.mojang.logging.LogUtils.getLogger().warn("nexus-modeles", e); } }
        /** La forme allégée, tournée, dans un carré de `cote` pixels autour de (x, y). */
        static void montrer(GuiGraphics g, Modele m, int teinte, int x, int y, int cote, float angle) {
            int[] t = m.mm(); float e = cote * 1024f / (float) java.lang.Math.sqrt(t[0] * t[0] + t[1] * t[1] + t[2] * t[2]); g.flush(); PoseStack p = g.pose(); p.pushPose(); p.translate(x, y, 150); p.scale(e, -e, e); p.mulPose(com.mojang.math.Axis.XP.rotationDegrees(28)); p.mulPose(com.mojang.math.Axis.YP.rotationDegrees(angle));
            VertexConsumer v = g.bufferSource().getBuffer(RenderType.cutout()); int c = CadreModele.melange(0xE8ECF8, teinte); for (int i = 0; i < m.nombre(); i++) { float[] b = m.boite(i); boite(v, p.last(), (b[0] - t[0] / 2f) / 1024, (b[1] - t[1] / 2f) / 1024, (b[2] - t[2] / 2f) / 1024, (b[3] - t[0] / 2f) / 1024, (b[4] - t[1] / 2f) / 1024, (b[5] - t[2] / 2f) / 1024, c, LightTexture.FULL_BRIGHT); } p.popPose(); g.flush();
        }
    }
    private Impression() {}
}
