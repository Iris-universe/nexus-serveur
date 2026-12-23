package nexus.client;

import com.mojang.blaze3d.vertex.*;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.*;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.item.*;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import nexus.*;
import org.joml.*;

/** Les tapis et ce qu'ils portent, les foreuses qui tournent : le jeu les dessine d'après les seules entrées et sorties, sans une entité. */
public final class Convois {
    private static final Map<ClientLevel, Map<Integer, Voie>> VOIES = new WeakHashMap<>(); private static final Set<CadreBE> FOREUSES = Collections.newSetFromMap(new WeakHashMap<>());
    static void quitter() { VOIES.clear(); FOREUSES.removeIf(Bascule::reste); }
    public static void vue(Reseau.VoieVue m) { var l = Minecraft.getInstance().level; if (l == null) return; var v = VOIES.computeIfAbsent(l, k -> new HashMap<>()); Voie x = m.v().isEmpty() ? null : Voie.lire(m.v(), l.registryAccess(), null); if (x == null) v.remove(m.id()); else v.put(m.id(), x); }
    public static void gestes(Reseau.VoieGestes m) { var l = Minecraft.getInstance().level; Voie v = l == null ? null : VOIES.getOrDefault(l, Map.of()).get(m.id()); if (v != null) m.l().forEach(v::rejouer); }
    public static void suivre(CadreBE b) { for (Posee p : b.poses()) if (p.reglage.contains("fore")) { FOREUSES.add(b); return; } FOREUSES.remove(b); }

    /** Jusqu'où on voit les objets, en blocs. */ private static final double LOIN = 40;
    static void dessin(RenderLevelStageEvent e) {
        if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES) return; Minecraft mc = Minecraft.getInstance(); if (mc.level == null) return; var voies = VOIES.getOrDefault(mc.level, Map.of()); if (voies.isEmpty() && FOREUSES.isEmpty()) return;
        Vec3 cam = e.getCamera().getPosition(); PoseStack ps = e.getPoseStack(); var buf = mc.renderBuffers().bufferSource(); long t = mc.level.getGameTime(); float partiel = e.getPartialTick().getGameTimeDeltaPartialTick(false); var f = e.getFrustum(); boolean un = false; ps.pushPose(); ps.translate(-cam.x, -cam.y, -cam.z);
        for (Voie v : voies.values()) {
            double h = v.heure(t, partiel); Map<Voie.Bande, Integer> vues = new HashMap<>(); VertexConsumer c = buf.getBuffer(RenderType.cutout());
            for (Voie.Bande b : v.bandes) { AABB a = b.boite(); if (a.distanceToSqr(cam) > LOIN * LOIN || !f.isVisible(a.inflate(.15)) || !mc.level.isLoaded(b.pos())) continue; int l = lumiere(mc, a.getCenter(), b.dessus()); vues.put(b, l); un = true; if (a.distanceToSqr(cam) < 24 * 24) taquets(c, ps, b, h, l); }
            if (vues.isEmpty() || v.objets().isEmpty()) continue; double[] p = v.places(h); for (int i = 0; i < p.length; i++) { Voie.Bande b = v.sur(p[i]); Integer l = vues.get(b); if (l != null) objet(mc, ps, buf, v.objets().get(i).objet(), v.ou(i, p[i], h), b, l); }
        }
        for (var i = FOREUSES.iterator(); i.hasNext(); ) { CadreBE b = i.next(); if (b.isRemoved()) { i.remove(); continue; } if (b.getLevel() != mc.level || Vec3.atCenterOf(b.getBlockPos()).distanceToSqr(cam) > 48 * 48) continue; for (Posee p : b.poses()) if (p.reglage.contains("fore") && p.pose.bion() != null) { un = true; foreuse(mc, ps, buf.getBuffer(RenderType.cutout()), b, p, t, partiel); } }
        ps.popPose(); if (un) buf.endBatch(RenderType.cutout());
    }
    private static int lumiere(Minecraft mc, Vec3 m, Direction d) { return LevelRenderer.getLightColor(mc.level, BlockPos.containing(m.add(Vec3.atLowerCornerOf(d.getNormal()).scale(.03)))); }
    /** Les barres du tapis, une tous les 64 mm : elles avancent avec les objets, et s'arrêtent avec eux. */
    private static void taquets(VertexConsumer c, PoseStack ps, Voie.Bande b, double h, int l) {
        double n = b.longueur(), pas = .0625; Vec3 s = Vec3.atLowerCornerOf(b.sens().getNormal()), d = Vec3.atLowerCornerOf(b.dessus().getNormal()), g = s.cross(d); AABB q = b.boite(); double large = (java.lang.Math.abs(g.x) * q.getXsize() + java.lang.Math.abs(g.y) * q.getYsize() + java.lang.Math.abs(g.z) * q.getZsize()) / 2 - .017;
        for (double k = h / Tapis.LENT % pas; k < n; k += pas) { Vec3 o = b.a().add(s.scale(k)), x = o.add(g.scale(-large)), y = b.a().add(s.scale(java.lang.Math.min(k + .01, n))).add(g.scale(large)).add(d.scale(.0014)); boite(c, ps, x, y, 0x5C647E, l); }
    }
    private static void boite(VertexConsumer c, PoseStack ps, Vec3 x, Vec3 y, int teinte, int l) { AABB a = new AABB(x, y); ps.pushPose(); ps.translate(a.minX, a.minY, a.minZ); Impression.boite(c, ps.last(), 0, 0, 0, (float) a.getXsize(), (float) a.getYsize(), (float) a.getZsize(), teinte, l); ps.popPose(); }
    private static Vector3f v(Direction d) { return new Vector3f(d.getStepX(), d.getStepY(), d.getStepZ()); }
    /** Un bloc est debout sur le tapis, un objet plat y est couché, vers où il va. */
    private static void objet(Minecraft mc, PoseStack ps, MultiBufferSource buf, ItemStack s, Vec3 p, Voie.Bande b, int l) {
        boolean bloc = mc.getItemRenderer().getModel(s, mc.level, null, 0).isGui3d(); Vector3f d = v(b.dessus()), a = v(b.sens()); Quaternionf q = bloc ? new Quaternionf().setFromNormalized(new Matrix3f(new Vector3f(d).cross(a), d, a)) : new Quaternionf().setFromNormalized(new Matrix3f(new Vector3f(a).cross(d), a, d));
        float g = bloc ? .14f : .085f, e = bloc ? .035f : .004f; for (int i = 0; i < (s.getCount() > 1 ? 2 : 1); i++) { float k = e + i * (bloc ? .026f : .006f); ps.pushPose(); ps.translate(p.x + d.x * k, p.y + d.y * k, p.z + d.z * k); ps.mulPose(q); if (i > 0) ps.mulPose(bloc ? com.mojang.math.Axis.YP.rotationDegrees(25) : com.mojang.math.Axis.ZP.rotationDegrees(25)); ps.scale(g, g, g); mc.getItemRenderer().renderStatic(s, ItemDisplayContext.FIXED, l, OverlayTexture.NO_OVERLAY, ps, buf, mc.level, 0); ps.popPose(); }
    }
    private static final int[] VOYANT = {0x4A5470, 0x46BE78, 0x3C9AE0, 0xEBA03C, 0xE25C3E, 0xE25C3E};
    /** Au travail : la couronne tourne, avance dans le bloc et fait des miettes. Toujours : un trait de couleur dit où elle en est. */
    private static void foreuse(Minecraft mc, PoseStack ps, VertexConsumer c, CadreBE b, Posee p, long t, float partiel) {
        int e = java.lang.Math.clamp(p.reglage.getInt("fore"), 0, VOYANT.length - 1); Vec3 m = p.pose.boite().getCenter().add(Vec3.atLowerCornerOf(b.getBlockPos())); Direction d = p.pose.dir(); int l = LevelRenderer.getLightColor(mc.level, b.getBlockPos()); int[] mm = p.pose.bion().enMm(); boolean mine = e == Foreuse.MINE;
        ps.pushPose(); ps.translate(m.x, m.y, m.z); ps.mulPose(Rot.q(p.pose.rot())); float z = -mm[2] / 2048f; int teinte = e < 2 || t / 10 % 2 == 0 ? VOYANT[e] : 0x2A2E3C; Impression.boite(c, ps.last(), -.018f, .0035f - mm[1] / 2048f, z - .0002f, .018f, .0085f - mm[1] / 2048f, z + .001f, teinte, LightTexture.FULL_BRIGHT);
        if (mine) { Impression.piece(c, ps.last(), p.pose.id(), -1, false, l); ps.translate(0, 0, -.004 - .003 * java.lang.Math.sin((t + partiel) * .9)); ps.mulPose(com.mojang.math.Axis.ZP.rotationDegrees((t % 360 + partiel) * 19)); Impression.piece(c, ps.last(), p.pose.id(), -1, true, l); }
        ps.popPose();
        // la face du bloc qu'elle creuse, juste devant elle
        if (mine && !mc.isPaused() && mc.level.random.nextInt(6) == 0) { var s = mc.level.getBlockState(b.getBlockPos().relative(d)); if (!s.isAir()) { Vec3 n = Vec3.atLowerCornerOf(d.getNormal()), o = m.add(n.scale(mm[2] / 2048.0 + .02)); var r = mc.level.random; mc.level.addParticle(new BlockParticleOption(ParticleTypes.BLOCK, s), o.x + (r.nextDouble() - .5) * .1 * (1 - java.lang.Math.abs(n.x)), o.y + (r.nextDouble() - .5) * .1, o.z + (r.nextDouble() - .5) * .1 * (1 - java.lang.Math.abs(n.z)), -n.x * .05, .02, -n.z * .05); } }
    }
    private Convois() {}
}
