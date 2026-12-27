package nexus.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.vertex.*;
import java.util.*;
import net.minecraft.client.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.*;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import nexus.*;
import org.joml.*;

/**
 * Le trajet d'un robot : son bloc a déjà sauté, ses pièces glissent de l'ancien au nouveau. Ses roues tournent de ce qu'elles roulent, ses pattes vont en alternance.
 * Le décor ne le montre jamais, même arrêté : il se refait trop lentement, on verrait le robot en double au départ.
 */
public final class Robots {
    /** Le trajet se montre deux tours en retard : le bloc suivant arrive avant que celui-ci soit fini, rien ne saccade. */ private static final int RETARD = 2, RESTE = 4;
    /** Il ne va nulle part. */ private static final CadreBE.Va LA = new CadreBE.Va(0, 1, 0, 0, 0, 0, false, false, 0, 0, 0);
    private static final class Vue { List<BakedQuad> corps, leds; List<CadreBE.Vu> appuis; VertexBuffer maille; CadreBE.Va va; int lumiere; boolean vol; } private static final Map<CadreBE, Vue> TOUS = new WeakHashMap<>();
    static void quitter() { TOUS.keySet().removeIf(Bascule::reste); menage(); }
    /** Les images ont changé de place sur la planche : toutes les formes sont à refaire. */ static void recharger() { TOUS.replaceAll((b, v) -> new Vue()); menage(); }
    public static void suivre(CadreBE b) { if (b.roule()) TOUS.put(b, new Vue()); else TOUS.remove(b); }
    /** Le milieu de la jante, en mm. */ private static final double RAYON = .032;

    static void dessin(RenderLevelStageEvent e) {
        if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES || TOUS.isEmpty()) return; Minecraft mc = Minecraft.getInstance(); if (mc.level == null) return; Vec3 cam = e.getCamera().getPosition(); PoseStack ps = e.getPoseStack(); var buf = mc.renderBuffers().bufferSource(); boolean un = false, paquet = Shaders.paquet();
        for (CadreBE b : List.copyOf(TOUS.keySet())) {
            if (b.isRemoved()) { TOUS.remove(b); continue; } if (b.getLevel() != mc.level) continue; var va = b.va == null ? LA : b.va; double t = mc.level.getGameTime() - va.t0() - RETARD + e.getPartialTick().getGameTimeDeltaPartialTick(false); if (t >= va.duree()) b.arrive = true;
            Vue v = TOUS.get(b); BlockPos o = b.getBlockPos(); if (Vec3.atCenterOf(o).distanceToSqr(cam) > 160 * 160 || !e.getFrustum().isVisible(new net.minecraft.world.phys.AABB(o).inflate(1))) continue;
            if (b.arrive && t >= va.duree() + RESTE && !paquet && arrete(mc, b, v, va)) { ARRETES.add(b); un |= vivants(ps, buf, b, v, va, cam); continue; }
            un = true; double p = java.lang.Math.clamp(t / va.duree(), 0, 1); robot(mc, ps, buf, b, v, va, p, java.lang.Math.clamp((t - va.duree()) / RESTE, 0, 1), cam);
        }
        if (un) buf.endBatch(RenderType.cutout()); if (!ARRETES.isEmpty()) montrer(ps, e.getProjectionMatrix(), cam); if (++images % 200 == 0) menage();
    }
    // --- arrêté : sa forme reste sur la carte graphique. La recalculer à chaque image prenait la moitié du temps devant une base ------------------
    private static final List<CadreBE> ARRETES = new ArrayList<>(); /** Les formes gardées sur la carte, et à qui elles sont. */ private static final Map<Vue, java.lang.ref.WeakReference<CadreBE>> MAILLES = new IdentityHashMap<>(); private static int images;
    /** Sa forme est prête : tout ce qui n'y bouge pas. Les panneaux, et les hélices en l'air, restent à part (vivants). */
    private static boolean arrete(Minecraft mc, CadreBE b, Vue v, CadreBE.Va va) {
        BlockPos o = b.getBlockPos(); boolean vol = mc.level.getBlockState(o.below()).canBeReplaced();
        int l = LevelRenderer.getLightColor(mc.level, BlockPos.containing(o.getX() + .5, o.getY() + .2, o.getZ() + .5)); if (v.maille != null && v.va == va && v.lumiere == l && v.vol == vol) return true;
        preparer(b, v); try (ByteBufferBuilder m = new ByteBufferBuilder(1 << 16)) {
            BufferBuilder c = new BufferBuilder(m, VertexFormat.Mode.QUADS, DefaultVertexFormat.BLOCK); PoseStack ps = new PoseStack(); corps(mc, ps, c, v, l); if (!vol) for (var x : v.appuis) appui(ps, c, x, va, 1, 1, l, false);
            MeshData d = c.build(); if (d == null) return false; if (v.maille == null) { v.maille = new VertexBuffer(VertexBuffer.Usage.STATIC); MAILLES.put(v, new java.lang.ref.WeakReference<>(b)); } v.maille.bind(); v.maille.upload(d); VertexBuffer.unbind(); v.va = va; v.lumiere = l; v.vol = vol; return true;
        }
    }
    private static boolean vivants(PoseStack ps, MultiBufferSource.BufferSource buf, CadreBE b, Vue v, CadreBE.Va va, Vec3 cam) {
        boolean un = v.vol && !v.appuis.isEmpty(); if (!un) for (Posee x : b.poses()) un |= Ailes.est(x.pose); if (!un) return false; BlockPos o = b.getBlockPos(); VertexConsumer c = buf.getBuffer(RenderType.cutout()); ps.pushPose(); ps.translate(o.getX() - cam.x, o.getY() - cam.y, o.getZ() - cam.z);
        if (v.vol) for (var x : v.appuis) appui(ps, c, x, va, 1, 1, v.lumiere, true); for (Posee x : b.poses()) if (Ailes.est(x.pose)) Ailes.piece(ps, c, b, x, CadreModele.seule(x.pose, b.vus()), v.lumiere); ps.popPose(); return true;
    }
    private static void montrer(PoseStack ps, Matrix4f projection, Vec3 cam) {
        RenderType r = RenderType.cutout(); r.setupRenderState(); var s = com.mojang.blaze3d.systems.RenderSystem.getShader(); Matrix4f vue = new Matrix4f(com.mojang.blaze3d.systems.RenderSystem.getModelViewMatrix()).mul(ps.last().pose()), m = new Matrix4f(); if (s.CHUNK_OFFSET != null) s.CHUNK_OFFSET.set(0f, 0f, 0f);
        for (CadreBE b : ARRETES) { BlockPos o = b.getBlockPos(); float x = (float) (o.getX() - cam.x), y = (float) (o.getY() - cam.y), z = (float) (o.getZ() - cam.z); Vue v = TOUS.get(b); if (v == null || v.maille == null) continue; v.maille.bind(); if (s.CHUNK_OFFSET != null) { s.CHUNK_OFFSET.set(x, y, z); v.maille.drawWithShader(vue, projection, s); } else v.maille.drawWithShader(vue.translate(x, y, z, m), projection, s); }
        VertexBuffer.unbind(); if (s.CHUNK_OFFSET != null) s.CHUNK_OFFSET.set(0f, 0f, 0f); r.clearRenderState(); ARRETES.clear();
    }
    /** Rend à la carte les formes de ceux qui ne sont plus là, ou qui ont changé. */
    private static void menage() { MAILLES.entrySet().removeIf(e -> { CadreBE b = e.getValue().get(); if (b != null && !b.isRemoved() && TOUS.get(b) == e.getKey()) return false; e.getKey().maille.close(); e.getKey().maille = null; return true; }); }
    /** Où il en est de son trajet : en montant, il se hausse d'abord ; en descendant, il avance d'abord. */
    private static Vec3 ou(CadreBE.Va va, double p) { if (va.vole()) return new Vec3(va.dx() + va.ox() / 64., va.dy() + va.oy() / 64., va.dz() + va.oz() / 64.).scale(1 - p); double h = va.dy() == 0 ? p : va.dy() < 0 ? java.lang.Math.max(0, p * 1.8 - .8) : java.lang.Math.min(1, p * 1.8), y = va.dy() == 0 ? p : va.dy() < 0 ? java.lang.Math.min(1, p * 1.6) : java.lang.Math.max(0, p * 1.8 - .8); return new Vec3(va.dx() * (1 - h), va.dy() * (1 - y), va.dz() * (1 - h)); }
    private static void preparer(CadreBE b, Vue v) { if (v.corps == null) { List<CadreBE.Vu> corps = new ArrayList<>(); v.appuis = new ArrayList<>(); for (var x : b.vus()) (mobile(x.pose()) ? v.appuis : corps).add(x); v.leds = new ArrayList<>(); v.corps = CadreModele.monde(corps, v.leds); } }
    private static void corps(Minecraft mc, PoseStack ps, VertexConsumer c, Vue v, int l) { for (BakedQuad q : v.corps) { float s = mc.level.getShade(q.getDirection(), q.isShade()); c.putBulkData(ps.last(), q, s, s, s, 1, l, OverlayTexture.NO_OVERLAY, true); } for (BakedQuad q : v.leds) c.putBulkData(ps.last(), q, 1, 1, 1, 1, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, true); }
    private static void robot(Minecraft mc, PoseStack ps, MultiBufferSource.BufferSource buf, CadreBE b, Vue v, CadreBE.Va va, double p, double fin, Vec3 cam) {
        preparer(b, v);
        BlockPos o = b.getBlockPos(); Vec3 d = ou(va, p); int l = LevelRenderer.getLightColor(mc.level, BlockPos.containing(o.getX() + .5 + d.x, o.getY() + .2 + java.lang.Math.max(0, d.y), o.getZ() + .5 + d.z));
        ps.pushPose(); ps.translate(o.getX() + d.x - cam.x, o.getY() + d.y - cam.y, o.getZ() + d.z - cam.z); if (va.quart() != 0) { ps.translate(.5, 0, .5); ps.mulPose(com.mojang.math.Axis.YP.rotationDegrees((float) (90 * va.quart() * (1 - p)))); ps.translate(-.5, 0, -.5); }
        VertexConsumer c = buf.getBuffer(RenderType.cutout()); corps(mc, ps, c, v, l);
        boolean vol = fin < 1 && va.vole() || mc.level.getBlockState(o.below()).canBeReplaced(); for (var x : v.appuis) appui(ps, c, x, va, p, fin, l, vol); for (Posee x : b.poses()) if (Ailes.est(x.pose)) Ailes.piece(ps, c, b, x, CadreModele.seule(x.pose, b.vus()), l);
        ps.translate(-o.getX(), -o.getY(), -o.getZ()); if (!b.arrive) for (Posee x : b.poses()) if (x.reglage.contains("fore")) Convois.automate(mc, ps, buf, b, x, mc.level.getGameTime(), 0); ps.popPose();
    }
    private static boolean mobile(Pose p) { return (p.bion().accueil() == 7 || p.bion().accueil() == 8 || p.bion().accueil() == 15) && Boites.brutes(p.id()) != null; }
    /** Une roue ou une patte, là où elle est sur lui : ce qu'elle parcourt vient du trajet, ou du quart de tour. */
    private static void appui(PoseStack ps, VertexConsumer c, CadreBE.Vu x, CadreBE.Va va, double p, double fin, int l, /** Il est en l'air. */ boolean vol) {
        Pose q = x.pose(); Vec3 m = q.boite().getCenter(), dehors = Vec3.atLowerCornerOf(q.dir().getNormal()), v; double n; int[] mm = q.bion().enMm();
        if (va.quart() != 0) { Vec3 r = new Vec3(m.x - .5, 0, m.z - .5); v = new Vec3(0, -va.quart(), 0).cross(r); n = r.length() * java.lang.Math.PI / 2; v = v.lengthSqr() < 1e-6 ? Vec3.ZERO : v.normalize(); } else { v = new Vec3(-va.dx(), 0, -va.dz()); n = v.length(); }
        ps.pushPose(); ps.translate(m.x, m.y, m.z); ps.mulPose(Rot.q(q.rot())); Impression.piece(c, ps.last(), q.id(), -1, false, l);
        if (q.bion().accueil() == 8) {
            // la hanche est au bout qui se clipse ; deux pattes voisines, ou face à face, ne sont jamais en l'air ensemble
            Direction.Axis a = q.dir().getClockWise().getAxis(); int rang = java.lang.Math.floorDiv(q.min(a), java.lang.Math.max(1, q.dim(a))) + (q.dir().getAxisDirection() == Direction.AxisDirection.POSITIVE ? 1 : 0); double k = va.quart() != 0 ? 1 : 2, th = 2 * java.lang.Math.PI * (k * p + (rang & 1) / 2.), force = (1 - fin) * (va.suit() ? 1 : java.lang.Math.min(1, p * 5));
            double sens = new Vec3(0, 1, 0).cross(dehors).dot(v); ps.translate(0, 0, mm[2] / 2048.); ps.mulPose(com.mojang.math.Axis.YP.rotationDegrees((float) (-sens * 20 * java.lang.Math.sin(th) * force))); ps.mulPose(com.mojang.math.Axis.XP.rotationDegrees((float) (16 * (1 - java.lang.Math.cos(th)) / 2 * force))); ps.translate(0, 0, -mm[2] / 2048.);
        } else if (q.bion().accueil() == 15) {
            // elle tourne tant qu'il est en l'air ; deux voisines vont en sens contraire
            Minecraft mc = Minecraft.getInstance(); if (vol) ps.mulPose(com.mojang.math.Axis.YP.rotationDegrees((mc.level.getGameTime() % 360 + mc.getTimer().getGameTimeDeltaPartialTick(false)) * 97 * (q.dir().getAxis() == Direction.Axis.X ? 1 : -1)));
        } else { double tours = java.lang.Math.round(n / (2 * java.lang.Math.PI * RAYON) * 4) / 4., sens = new Vec3(0, 1, 0).cross(v).dot(dehors.scale(-1)); ps.mulPose(com.mojang.math.Axis.ZP.rotationDegrees((float) (360 * tours * p * java.lang.Math.signum(java.lang.Math.round(sens * 10))))); }
        Impression.piece(c, ps.last(), q.id(), -1, true, l); ps.popPose();
    }

    // --- le piloter -------------------------------------------------------------------------------------------------------------------------------
    public static void vu(Reseau.RobotVu v) { Minecraft mc = Minecraft.getInstance(); if (mc.screen instanceof Manette m) m.v = v; else if (v.ouvre() && mc.screen == null) mc.setScreen(new Manette(v)); }
    /** Les touches pour marcher le conduisent ; en bas, sans assombrir : on le regarde rouler. */
    static final class Manette extends Ecrans.Base {
        private Reseau.RobotVu v; private int marche, tourne, monte, tours;
        Manette(Reseau.RobotVu v) { super("Robot", 176, 104); this.v = v; } private boolean vole() { return v.gaz() >= 0; }
        @Override protected void init() { super.init(); gy = height - haut - 26; }
        @Override public void renderBackground(GuiGraphics g, int mx, int my, float p) { g.fill(gx, gy, gx + larg, gy + haut, Ecrans.NUIT); g.renderOutline(gx, gy, larg, haut, Ecrans.TRAIT); g.fill(gx, gy, gx + larg, gy + 1, Ecrans.VIF); }
        private static boolean tenue(KeyMapping k) { return k.getKey().getType() == InputConstants.Type.KEYSYM && InputConstants.isKeyDown(Minecraft.getInstance().getWindow().getWindow(), k.getKey().getValue()); }
        private void dire(int m, int t, int h) { if (m == marche && t == tourne && h == monte && (m == 0 && t == 0 && h == 0 || ++tours % 10 != 0)) return; marche = m; tourne = t; monte = h; PacketDistributor.sendToServer(new Reseau.RobotOrdre(m, t, h, false, false)); }
        private int sm, st, sh; private void outils() { PacketDistributor.sendToServer(new Reseau.RobotOrdre(0, 0, 0, true, false)); }
        /** Espace : ses outils, bras ou foreuse. */ @Override public boolean keyPressed(int k, int s, int m) { if (!vole() && minecraft.options.keyJump.matches(k, s) && v.outils() > 0) { outils(); return true; } return super.keyPressed(k, s, m); }
        @Override public void tick() { var o = minecraft.options; int m = (tenue(o.keyUp) ? 1 : 0) - (tenue(o.keyDown) ? 1 : 0), t = (tenue(o.keyRight) ? 1 : 0) - (tenue(o.keyLeft) ? 1 : 0); int h = !vole() ? 0 : (tenue(o.keyJump) ? 1 : 0) - (tenue(o.keyShift) ? 1 : 0); dire(m != 0 ? m : sm, t != 0 ? t : st, h != 0 ? h : sh); }
        @Override public boolean mouseReleased(double x, double y, int b) { sm = st = sh = 0; return super.mouseReleased(x, y, b); }
        @Override public void removed() { PacketDistributor.sendToServer(new Reseau.RobotOrdre(0, 0, 0, false, true)); super.removed(); }
        private void touche(GuiGraphics g, int mx, int my, int x, int y, String t, int m, int r, int h) { bouton(g, mx, my, gx + x, gy + y, 50, 24, t, true, m != 0 && marche == m || r != 0 && tourne == r || h != 0 && monte == h, () -> { sm = m; st = r; sh = h; dire(m, r, h); }); }
        @Override void dessin(GuiGraphics g, int mx, int my) {
            t(g, v.gaz() > 100 ? "Drone" : vole() ? "Engin · gaz " + v.gaz() + " %" : "Robot", gx + 10, gy + 9, vole() && v.gaz() < 15 ? Ecrans.VIF : Ecrans.CLAIR); if (v.charge() >= 0) droite(g, v.charge() + " %", gx + larg - 10, gy + 9, v.charge() > 15 ? Ecrans.GRIS : Ecrans.VIF);
            touche(g, mx, my, 63, 24, "Avance", 1, 0, 0); touche(g, mx, my, 9, 51, "◀ Tourne", 0, -1, 0); touche(g, mx, my, 63, 51, "Recule", -1, 0, 0); touche(g, mx, my, 117, 51, "Tourne ▶", 0, 1, 0); if (vole()) { touche(g, mx, my, 9, 24, "▼ Bas", 0, 0, -1); touche(g, mx, my, 117, 24, "▲ Haut", 0, 0, 1); }
            if (v.outils() > 0 && !vole()) bouton(g, mx, my, gx + 117, gy + 24, 50, 24, "Outils", true, v.outils() == 2, this::outils);
            serre(g, v.mot().isEmpty() ? (vole() ? "Tes touches, saut et accroupi le conduisent" : "Tes touches pour marcher le conduisent") : v.mot(), gx + 10, gy + 86, 156, v.mot().isEmpty() ? Ecrans.GRIS : Ecrans.VIF);
        }
    }
    private Robots() {}
}
