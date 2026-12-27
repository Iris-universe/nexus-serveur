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
    public static void suivre(CadreBE b) { for (Posee p : b.poses()) if (p.reglage.contains("fore") || p.reglage.contains("tri")) { FOREUSES.add(b); return; } FOREUSES.remove(b); }

    /** Jusqu'où on voit les objets, en blocs. */ private static final double LOIN = 40;
    static void dessin(RenderLevelStageEvent e) {
        if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES) return; Minecraft mc = Minecraft.getInstance(); if (mc.level == null) return; var voies = VOIES.getOrDefault(mc.level, Map.of()); if (voies.isEmpty() && FOREUSES.isEmpty()) return;
        Vec3 cam = e.getCamera().getPosition(); PoseStack ps = e.getPoseStack(); var buf = mc.renderBuffers().bufferSource(); long t = mc.level.getGameTime(); float partiel = e.getPartialTick().getGameTimeDeltaPartialTick(false); var f = e.getFrustum(); boolean un = false; ps.pushPose(); ps.translate(-cam.x, -cam.y, -cam.z);
        for (Voie v : voies.values()) {
            double h = v.heure(t, partiel); Map<Voie.Bande, Integer> vues = new HashMap<>(); VertexConsumer c = buf.getBuffer(RenderType.cutout());
            for (Voie.Bande b : v.bandes) { AABB a = b.boite(); if (a.distanceToSqr(cam) > LOIN * LOIN || !f.isVisible(a.inflate(.15)) || !mc.level.isLoaded(b.pos())) continue; int l = lumiere(mc, a.getCenter(), b.dessus()); vues.put(b, l); un = true; if (a.distanceToSqr(cam) < nexus.client.aisance.Aisance.detail(24)) taquets(c, ps, b, h, l); }
            if (vues.isEmpty() || v.objets().isEmpty()) continue; double[] p = v.places(h); for (int i = 0; i < p.length; i++) { Voie.Bande b = v.sur(p[i]); Integer l = vues.get(b); if (l != null) objet(mc, ps, buf, v.objets().get(i).objet(), v.ou(i, p[i], h), b, l); }
        }
        for (var i = FOREUSES.iterator(); i.hasNext(); ) { CadreBE b = i.next(); if (b.isRemoved()) { i.remove(); continue; } if (b.va != null && !b.arrive || b.getLevel() != mc.level || Vec3.atCenterOf(b.getBlockPos()).distanceToSqr(cam) > 48 * 48) continue; boolean pres = Vec3.atCenterOf(b.getBlockPos()).distanceToSqr(cam) < nexus.client.aisance.Aisance.detail(16); for (Posee p : b.poses()) if (p.pose.bion() != null) { if (p.reglage.contains("fore")) { un = true; automate(mc, ps, buf, b, p, t, partiel); } if (pres && p.reglage.contains("tri")) { un = true; modeles(mc, ps, buf, b, p); } } }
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
    private static final int[] VOYANT = {0x4A5470, 0x46BE78, 0x3C9AE0, 0xEBA03C, 0xE25C3E, 0xE25C3E, 0xB06CFF};
    /** Au travail : la couronne tourne, avance dans le bloc et fait des miettes. Toujours : un trait de couleur dit où elle en est. */
    static void automate(Minecraft mc, PoseStack ps, MultiBufferSource buf, CadreBE b, Posee p, long t, float partiel) {
        int e = java.lang.Math.clamp(p.reglage.getInt("fore"), 0, VOYANT.length - 1); Vec3 m = p.pose.boite().getCenter().add(Vec3.atLowerCornerOf(b.getBlockPos())); Direction d = p.pose.dir(); int l = LevelRenderer.getLightColor(mc.level, b.getBlockPos()); int[] mm = p.pose.bion().enMm(); boolean mine = p.reglage.getBoolean("bouge"); VertexConsumer c = buf.getBuffer(RenderType.cutout());
        ps.pushPose(); ps.translate(m.x, m.y, m.z); ps.mulPose(Rot.q(p.pose.rot())); float z = -mm[2] / 2048f; int teinte = e < 2 || t / 10 % 2 == 0 ? VOYANT[e] : 0x2A2E3C; Impression.boite(c, ps.last(), -.018f, .0035f - mm[1] / 2048f, z - .0002f, .018f, .0085f - mm[1] / 2048f, z + .001f, teinte, LightTexture.FULL_BRIGHT);
        if (mine) { Impression.piece(c, ps.last(), p.pose.id(), -1, false, l); ps.translate(0, 0, -.004 - .003 * java.lang.Math.sin((t + partiel) * .9)); ps.mulPose(com.mojang.math.Axis.ZP.rotationDegrees((t % 360 + partiel) * 19)); Impression.piece(c, ps.last(), p.pose.id(), -1, true, l); }
        ps.popPose();
        if (p.pose.bion().accueil() == 9) robot(mc, ps, buf, p, m, t, partiel, l); else if (p.pose.bion().accueil() == 2) bras(mc, ps, buf, p, m, t, partiel, l);
        else if (!mine && p.reglage.contains("soute")) { var s = ItemStack.parseOptional(mc.level.registryAccess(), p.reglage.getList("soute", 10).getCompound(0)); if (!s.isEmpty() && p.pose.bion().accueil() == 3) petit(mc, ps, buf, s, m.add(Vec3.atLowerCornerOf(d.getNormal()).scale(.002)), d, Rot.tourner(p.pose.rot(), Direction.UP), .1f, l); }
        // la face du bloc qu'elle creuse, juste devant elle
        if (mine && !mc.isPaused() && mc.level.random.nextInt(6) == 0) { var s = mc.level.getBlockState(b.getBlockPos().relative(d)); if (!s.isAir()) { Vec3 n = Vec3.atLowerCornerOf(d.getNormal()), o = m.add(n.scale(mm[2] / 2048.0 + .02)); var r = mc.level.random; mc.level.addParticle(new BlockParticleOption(ParticleTypes.BLOCK, s), o.x + (r.nextDouble() - .5) * .1 * (1 - java.lang.Math.abs(n.x)), o.y + (r.nextDouble() - .5) * .1, o.z + (r.nextDouble() - .5) * .1 * (1 - java.lang.Math.abs(n.z)), -n.x * .05, .02, -n.z * .05); } }
    }
    private static void petit(Minecraft mc, PoseStack ps, MultiBufferSource buf, ItemStack s, Vec3 p, Direction d, Direction haut, float g, int l) { boolean bloc = mc.getItemRenderer().getModel(s, mc.level, null, 0).isGui3d(); Vector3f z = v(d), y = v(haut); ps.pushPose(); ps.translate(p.x, p.y, p.z); ps.mulPose(new Quaternionf().setFromNormalized(new Matrix3f(new Vector3f(y).cross(z), y, z))); ps.scale(bloc ? g * 1.6f : g, bloc ? g * 1.6f : g, bloc ? g * .3f : g); mc.getItemRenderer().renderStatic(s, ItemDisplayContext.FIXED, l, OverlayTexture.NO_OVERLAY, ps, buf, mc.level, 0); ps.popPose(); }
    /** Ce qu'on a montré à une trieuse ou à une pince : aux quatre coins de sa face. */
    private static void modeles(Minecraft mc, PoseStack ps, MultiBufferSource buf, CadreBE b, Posee p) {
        Vec3 m = p.pose.boite().getCenter().add(Vec3.atLowerCornerOf(b.getBlockPos())); Direction d = p.pose.dir(), h = Rot.tourner(p.pose.rot(), Direction.UP); Vec3 n = Vec3.atLowerCornerOf(d.getNormal()), y = Vec3.atLowerCornerOf(h.getNormal()), x = y.cross(n); int[] mm = p.pose.bion().enMm(); int l = lumiere(mc, m, d), i = 0;
        for (String k : Convoi.filtre(p)) { ItemStack s = Convoi.objet(k); double a = (i % 2 == 0 ? -1 : 1) * java.lang.Math.min(51, mm[0] / 2 - 8) / 1024.0, c = (i < 2 ? 1 : -1) * java.lang.Math.min(51, mm[1] / 2 - 8) / 1024.0; i++; if (!s.isEmpty()) petit(mc, ps, buf, s, m.add(n.scale(mm[2] / 2048.0 + .002)).add(x.scale(a)).add(y.scale(c)), d, h, .022f, l); }
    }
    /** Le bras d'une pince : une épaule sur sa face, un coude, deux doigts. Il va d'un bord à l'autre en passant par-dessus. */
    private static void bras(Minecraft mc, PoseStack ps, MultiBufferSource buf, Posee p, Vec3 m, long t, float partiel, int l) {
        Vec3 n = Vec3.atLowerCornerOf(p.pose.dir().getNormal()), s = Vec3.atLowerCornerOf(Pince.sens(p.pose).getNormal()), x = s.cross(n), e = m.add(n.scale(p.pose.bion().enMm()[2] / 2048.0 + .008)); var o = p.reglage.contains("soute") ? ItemStack.parseOptional(mc.level.registryAccess(), p.reglage.getList("soute", 10).getCompound(0)) : ItemStack.EMPTY;
        double f = p.reglage.contains("t0") ? java.lang.Math.clamp((t - p.reglage.getLong("t0") + partiel) / Pince.TOUR, 0, 1) : 1; f = f * f * (3 - 2 * f); double a = java.lang.Math.PI * (o.isEmpty() ? 1 - f : f); Vec3 main = e.add(s.scale(-java.lang.Math.cos(a) * Pince.PORTEE)).add(n.scale(.055 + .07 * java.lang.Math.sin(a)));
        Vec3 w = main.subtract(e); double k = w.length(), L = .11, h = java.lang.Math.sqrt(java.lang.Math.max(0, L * L - k * k / 4)); Vec3 u = w.scale(1 / k), plat = n.subtract(u.scale(u.dot(n))); if (plat.lengthSqr() < 1e-5) plat = s; Vec3 coude = e.add(w.scale(.5)).add(plat.normalize().scale(h)); VertexConsumer c = buf.getBuffer(RenderType.cutout());
        Lignes.cube(c, ps, e, .014f, 0x3A3F52, l); Lignes.barre(c, ps, e, coude, .008f, 0xDFE4F0, l); Lignes.cube(c, ps, coude, .011f, 0xE07A2C, l); Lignes.barre(c, ps, coude, main, .0065f, 0xDFE4F0, l); Lignes.cube(c, ps, main, .009f, 0x3A3F52, l); double g = o.isEmpty() ? .022 : .017; for (int i = -1; i < 2; i += 2) Lignes.barre(c, ps, main.add(x.scale(i * g)), main.add(x.scale(i * g)).subtract(n.scale(.03)), .003f, 0x8F98B4, l);
        if (!o.isEmpty()) petit(mc, ps, buf, o, main.subtract(n.scale(.028)), p.pose.dir(), Pince.sens(p.pose), .075f, l);
    }
    /** Un bras à trois axes : plié contre son socle, il se tend jusqu'au bloc devant lui, puis revient avec ce qu'il tient. */
    private static void robot(Minecraft mc, PoseStack ps, MultiBufferSource buf, Posee p, Vec3 m, long t, float partiel, int l) {
        Direction h = Rot.tourner(p.pose.rot(), Direction.UP); Vec3 n = Vec3.atLowerCornerOf(p.pose.dir().getNormal()), y = Vec3.atLowerCornerOf(h.getNormal()), x = y.cross(n), e = m.add(n.scale(p.pose.bion().enMm()[2] / 2048.0 + .006)); double f = p.reglage.contains("t0") ? java.lang.Math.clamp((t - p.reglage.getLong("t0") + partiel) / 20., 0, 1) : 1; double tend = f < .6 ? java.lang.Math.sin(f / .6 * java.lang.Math.PI / 2) : java.lang.Math.cos((f - .6) / .4 * java.lang.Math.PI / 2);
        Vec3 main = e.add(n.scale(.10 + .32 * tend)).add(y.scale(.07 - .12 * tend)), w = main.subtract(e); double k = w.length(), L = .23, z = java.lang.Math.sqrt(java.lang.Math.max(0, L * L - k * k / 4)); Vec3 u = w.scale(1 / k), plat = y.subtract(u.scale(u.dot(y))).normalize(), coude = e.add(w.scale(.5)).add(plat.scale(z)); var c = buf.getBuffer(RenderType.cutout());
        Lignes.cube(c, ps, e, .016f, 0x2F5FC0, l); for (int i = -1; i < 2; i += 2) Lignes.barre(c, ps, e.add(x.scale(i * .012)), coude.add(x.scale(i * .012)), .0045f, 0xDFE4F0, l); Lignes.cube(c, ps, coude, .014f, 0x2F5FC0, l); Lignes.barre(c, ps, coude, main, .0075f, 0xDFE4F0, l); Lignes.cube(c, ps, main, .012f, 0x3A3F52, l);
        var o = p.reglage.contains("soute") ? ItemStack.parseOptional(mc.level.registryAccess(), p.reglage.getList("soute", 10).getCompound(0)) : ItemStack.EMPTY; double g = o.isEmpty() ? .026 : .02; for (int i = -1; i < 2; i += 2) Lignes.barre(c, ps, main.add(x.scale(i * g)), main.add(x.scale(i * g)).add(n.scale(.045)), .0045f, 0xE07A2C, l);
        if (!o.isEmpty()) petit(mc, ps, buf, o, main.add(n.scale(.045)), p.pose.dir(), h, .1f, l);
    }
    private Convois() {}
}
