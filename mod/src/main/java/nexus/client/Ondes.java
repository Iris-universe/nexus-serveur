package nexus.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import java.util.*;
import java.util.regex.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.*;
import net.minecraft.core.*;
import net.minecraft.core.particles.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.client.event.*;
import net.neoforged.neoforge.network.PacketDistributor;
import nexus.*;

/** Ce qu'on voit d'un envoi : une chose qui se défait en cendres, et la bulle d'une remise à l'origine. Rien ici ne change le monde. */
public final class Ondes {
    private static final ResourceLocation TROUS = ResourceLocation.withDefaultNamespace("textures/entity/enderdragon/dragon_exploding.png");
    private static final Pattern IMAGE = Pattern.compile("Optional\\[([a-z0-9_.-]+:[a-z0-9_./-]+)]"); private static final int DUREE = 26;
    private static final ParticleOptions CENDRE = new DustColorTransitionOptions(new org.joml.Vector3f(.56f, .42f, 1), new org.joml.Vector3f(.08f, .06f, .14f), .9f);

    // --- se défaire ------------------------------------------------------------------------------------------------------
    private static final class Defait { Entity e; BlockState b; AABB z; int age; ClientLevel l; }
    private static final List<Defait> DEFAITS = new ArrayList<>();
    public static void dissoudre(Reseau.Dissoudre p) {
        Minecraft mc = Minecraft.getInstance(); if (mc.level == null || DEFAITS.size() > 64) return; Defait d = new Defait(); d.l = mc.level;
        if (p.entite() >= 0) { d.e = mc.level.getEntity(p.entite()); if (d.e == null) return; d.z = d.e.getBoundingBox(); } else { d.b = Block.stateById(p.bloc()); var f = d.b.getShape(mc.level, p.pos()); d.z = (f.isEmpty() ? new AABB(0, 0, 0, 1, 1, 1) : f.bounds()).move(p.pos()); }
        DEFAITS.add(d); mc.level.playLocalSound(d.z.getCenter().x, d.z.getCenter().y, d.z.getCenter().z, net.minecraft.sounds.SoundEvents.SOUL_ESCAPE.value(), net.minecraft.sounds.SoundSource.PLAYERS, 2, .6f, false);
    }
    static void tour(ClientTickEvent.Post e) {
        Minecraft mc = Minecraft.getInstance(); if (mc.level == null) { DEFAITS.clear(); jeter(); return; } if (mc.isPaused()) return;
        for (var it = DEFAITS.iterator(); it.hasNext(); ) {
            Defait d = it.next(); if (d.l != mc.level || ++d.age > DUREE) { it.remove(); continue; } RandomSource r = mc.level.random; double y = Mth.lerp(d.age / (double) DUREE, d.z.minY, d.z.maxY); int n = (int) Mth.clamp(d.z.getXsize() * d.z.getZsize() * 14, 3, 24);
            for (int i = 0; i < n; i++) { double x = Mth.lerp(r.nextDouble(), d.z.minX, d.z.maxX), z = Mth.lerp(r.nextDouble(), d.z.minZ, d.z.maxZ), h = y + r.nextDouble() * .25, vx = .02 + r.nextDouble() * .05, vy = .02 + r.nextDouble() * .06; mc.level.addParticle(d.b != null && i % 2 == 0 ? new BlockParticleOption(ParticleTypes.BLOCK, d.b) : i % 3 == 0 ? ParticleTypes.ASH : CENDRE, x, h, z, vx, vy, (r.nextDouble() - .5) * .04); }
        }
        if (bulle == null) return; vie++; if (bulle.etat() == 4) { float f = front(0); if (f > bulle.rayon() + 6) return; RandomSource r = mc.level.random; for (int i = 0; i < Math.min(60, 8 + f * 3); i++) { Vec3 v = hasard(r).scale(f).add(Vec3.atCenterOf(bulle.centre())); if (mc.player.distanceToSqr(v) < 4096 && !mc.level.getBlockState(BlockPos.containing(v)).isAir() == (i % 3 == 0)) mc.level.addParticle(i % 2 == 0 ? CENDRE : ParticleTypes.REVERSE_PORTAL, v.x, v.y, v.z, 0, .04, 0); } }
        else if (bulle.etat() == 0 && vie > 12) jeter();
    }
    private static Vec3 hasard(RandomSource r) { return new Vec3(r.nextGaussian(), r.nextGaussian(), r.nextGaussian()).normalize(); }
    /** Deux passes, comme le dragon de l'End quand il meurt : d'abord les trous, puis la vraie image là où il en reste. */
    private static void entite(Defait d, PoseStack ps, Vec3 cam, float p) {
        Minecraft mc = Minecraft.getInstance(); Entity e = d.e; float t = (d.age + p) / DUREE; if (t >= 1) return; var buf = mc.renderBuffers().bufferSource(); @SuppressWarnings("unchecked") var r = (net.minecraft.client.renderer.entity.EntityRenderer<Entity>) mc.getEntityRenderDispatcher().getRenderer(e); int l = mc.getEntityRenderDispatcher().getPackedLightCoords(e, p); boolean objet = e instanceof ItemEntity;
        ps.pushPose(); ps.translate(e.getX() - cam.x, e.getY() - cam.y, e.getZ() - cam.z); if (objet) { float k = 1 - t; ps.translate(0, t * .3, 0); ps.scale(k, k, k); r.render(e, e.getYRot(), p, ps, buf, l); buf.endBatch(); ps.popPose(); return; }
        int trous = (int) (t * 255);
        r.render(e, e.getYRot(), 1, ps, x -> image(x) == null ? new Rien() : new Alpha(buf.getBuffer(RenderType.dragonExplosionAlpha(TROUS)), trous), l); buf.endBatch();
        r.render(e, e.getYRot(), 1, ps, x -> { var i = image(x); return i == null ? new Rien() : buf.getBuffer(RenderType.entityDecal(i)); }, l); buf.endBatch(); ps.popPose();
    }
    private static ResourceLocation image(RenderType x) { if (x.format() != DefaultVertexFormat.NEW_ENTITY) return null; Matcher m = IMAGE.matcher(x.toString()); if (!m.find()) return null; ResourceLocation i = ResourceLocation.tryParse(m.group(1)); return i == null || i.getPath().contains("font") || i.getPath().contains("glint") ? null : i; }
    private record Alpha(VertexConsumer v, int a) implements VertexConsumer {
        @Override public VertexConsumer addVertex(float x, float y, float z) { v.addVertex(x, y, z); return this; } @Override public VertexConsumer setColor(int r, int g, int b, int q) { v.setColor(255, 255, 255, a); return this; } @Override public VertexConsumer setUv(float x, float y) { v.setUv(x, y); return this; }
        @Override public VertexConsumer setUv1(int x, int y) { v.setUv1(x, y); return this; } @Override public VertexConsumer setUv2(int x, int y) { v.setUv2(x, y); return this; } @Override public VertexConsumer setNormal(float x, float y, float z) { v.setNormal(x, y, z); return this; }
    }
    private record Rien() implements VertexConsumer {
        @Override public VertexConsumer addVertex(float x, float y, float z) { return this; } @Override public VertexConsumer setColor(int r, int g, int b, int a) { return this; } @Override public VertexConsumer setUv(float x, float y) { return this; }
        @Override public VertexConsumer setUv1(int x, int y) { return this; } @Override public VertexConsumer setUv2(int x, int y) { return this; } @Override public VertexConsumer setNormal(float x, float y, float z) { return this; }
    }

    // --- la bulle --------------------------------------------------------------------------------------------------------
    private static Reseau.Bulle bulle; private static ClientLevel ou; private static int vie; private static VertexBuffer blocs;
    private static float rayonVu;
    public static void bulle(Reseau.Bulle b) { Minecraft mc = Minecraft.getInstance(); boolean neuve = bulle == null || !bulle.centre().equals(b.centre()) || ou != mc.level; if (neuve) rayonVu = 0; if (b.etat() == 0 && bulle != null && bulle.etat() == 4) { jeter(); return; } bulle = b; ou = mc.level; vie = 0; if (b.etat() != 0) construire(b); }
    static void jeter() { bulle = null; if (blocs != null) { blocs.close(); blocs = null; } }
    private static float front(float p) { return (vie + p) * .5f; }
    /** Ce qui part en violet, ce qui revient en vert d'eau : une seule forme, gardée dans la carte graphique. */
    private static void construire(Reseau.Bulle b) {
        if (blocs != null) { blocs.close(); blocs = null; } if (b.blocs().length == 0) return; Set<Integer> s = new HashSet<>(); for (int i : b.blocs()) s.add(i);
        BufferBuilder v = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR); int[] pas = {-(1 << 7), 1 << 7, -(1 << 14), 1 << 14, -1, 1};
        for (int i : b.blocs()) { boolean part = i >> 21 != 0; float x = (i & 127) - 64, y = (i >> 7 & 127) - 64, z = (i >> 14 & 127) - 64, g = part ? .006f : -.02f; for (Direction d : Direction.values()) { if (s.contains(i + pas[d.ordinal()])) continue; float k = d == Direction.UP ? 1 : d == Direction.DOWN ? .6f : .8f; int c = part ? FastColor.ARGB32.color(120, (int) (160 * k), (int) (90 * k), (int) (255 * k)) : FastColor.ARGB32.color(38, (int) (90 * k), (int) (235 * k), (int) (205 * k)); face(v, d, x - g, y - g, z - g, x + 1 + g, y + 1 + g, z + 1 + g, c); } }
        MeshData m = v.build(); if (m == null) return; blocs = new VertexBuffer(VertexBuffer.Usage.STATIC); blocs.bind(); blocs.upload(m); VertexBuffer.unbind();
    }
    private static void face(VertexConsumer v, Direction d, float a, float b, float c, float x, float y, float z, int k) {
        float[][] f = switch (d) { case DOWN -> new float[][]{{a, b, c}, {x, b, c}, {x, b, z}, {a, b, z}}; case UP -> new float[][]{{a, y, c}, {a, y, z}, {x, y, z}, {x, y, c}}; case NORTH -> new float[][]{{a, b, c}, {a, y, c}, {x, y, c}, {x, b, c}}; case SOUTH -> new float[][]{{a, b, z}, {x, b, z}, {x, y, z}, {a, y, z}}; case WEST -> new float[][]{{a, b, c}, {a, b, z}, {a, y, z}, {a, y, c}}; default -> new float[][]{{x, b, c}, {x, y, c}, {x, y, z}, {x, b, z}}; };
        for (float[] p : f) v.addVertex(p[0], p[1], p[2]).setColor(k);
    }
    private static final class Genre extends RenderStateShard {
        private Genre() { super("", () -> {}, () -> {}); }
        static final RenderType VERRE = RenderType.create("nexus_bulle", DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.QUADS, 65536, false, true, RenderType.CompositeState.builder().setShaderState(POSITION_COLOR_SHADER).setTransparencyState(TRANSLUCENT_TRANSPARENCY).setCullState(NO_CULL).setWriteMaskState(COLOR_WRITE).createCompositeState(false));
    }
    static void dessin(RenderLevelStageEvent e) {
        Minecraft mc = Minecraft.getInstance(); Vec3 cam = e.getCamera().getPosition(); float p = e.getPartialTick().getGameTimeDeltaPartialTick(false);
        if (e.getStage() == RenderLevelStageEvent.Stage.AFTER_ENTITIES) { for (Defait d : DEFAITS) if (d.e != null && d.l == mc.level) entite(d, e.getPoseStack(), cam, p); return; }
        if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS || bulle == null || ou != mc.level) return;
        Vec3 c = Vec3.atCenterOf(bulle.centre()); float t = (mc.level.getGameTime() % 24000 + p) / 20f; int etat = bulle.etat(); rayonVu += (bulle.rayon() + .5f - rayonVu) * .12f; float f = front(p), fin = etat == 0 ? Math.max(0, 1 - vie / 12f) : 1;
        if (blocs != null && etat >= 2) {
            float a = etat == 4 ? Math.max(0, 1 - f / 8) : etat == 3 ? .65f + .35f * Mth.sin(t * 9) : .75f + .25f * Mth.sin(t * 2.5f);
            if (a > .02f) { Genre.VERRE.setupRenderState(); RenderSystem.setShaderColor(1, 1, 1, a); var m = new org.joml.Matrix4f(RenderSystem.getModelViewMatrix()).mul(e.getPoseStack().last().pose()).translate((float) (bulle.centre().getX() - cam.x), (float) (bulle.centre().getY() - cam.y), (float) (bulle.centre().getZ() - cam.z)); blocs.bind(); blocs.drawWithShader(m, RenderSystem.getProjectionMatrix(), RenderSystem.getShader()); VertexBuffer.unbind(); RenderSystem.setShaderColor(1, 1, 1, 1); Genre.VERRE.clearRenderState(); }
        }
        var buf = mc.renderBuffers().bufferSource(); VertexConsumer v = buf.getBuffer(Genre.VERRE); PoseStack ps = e.getPoseStack(); ps.pushPose(); ps.translate(c.x - cam.x, c.y - cam.y, c.z - cam.z); Vec3 oeil = cam.subtract(c);
        int[] coul = etat == 3 ? new int[]{255, 154, 61} : new int[]{143, 107, 255}; if (etat != 4) boule(v, ps.last(), rayonVu, oeil, t, coul, fin * (etat == 1 ? .6f : 1), etat == 1);
        else if (f < bulle.rayon() + 1) { boule(v, ps.last(), f, oeil, t * 3, new int[]{216, 251, 255}, 1.5f * (1 - .5f * f / (bulle.rayon() + 1)), false); boule(v, ps.last(), bulle.rayon() + .5f, oeil, t, coul, .6f * (1 - f / (bulle.rayon() + 1)), false); }
        ps.popPose(); buf.endBatch(Genre.VERRE);
    }
    /** Presque rien de face, un bord net, des méridiens fins et une vague de lumière qui monte. */
    private static void boule(VertexConsumer v, PoseStack.Pose m, float r, Vec3 oeil, float t, int[] c, float fort, boolean cherche) {
        if (r < .1f) return; int H = 36, L = 72; float[][] a = new float[H + 1][L + 1];
        for (int i = 0; i <= H; i++) for (int j = 0; j <= L; j++) { float h = Mth.PI * i / H, w = Mth.TWO_PI * j / L; Vec3 n = new Vec3(Mth.sin(h) * Mth.cos(w), Mth.cos(h), Mth.sin(h) * Mth.sin(w)); double q = Math.abs(n.dot(oeil.subtract(n.scale(r)).normalize())); float bord = (float) Math.pow(1 - q, 3) * .5f, vague = (float) Math.pow(.5 + .5 * Math.sin(n.y * 9 - t * (cherche ? 6 : 2)), 8) * .16f, trait = (j % 6 == 0 || i % 6 == 0) ? .10f : 0; a[i][j] = Mth.clamp((.035f + bord + vague + trait) * fort, 0, .85f); }
        for (int i = 0; i < H; i++) for (int j = 0; j < L; j++) { sommet(v, m, r, i, j, H, L, c, a[i][j]); sommet(v, m, r, i + 1, j, H, L, c, a[i + 1][j]); sommet(v, m, r, i + 1, j + 1, H, L, c, a[i + 1][j + 1]); sommet(v, m, r, i, j + 1, H, L, c, a[i][j + 1]); }
    }
    private static void sommet(VertexConsumer v, PoseStack.Pose m, float r, int i, int j, int H, int L, int[] c, float a) { float h = Mth.PI * i / H, w = Mth.TWO_PI * j / L; v.addVertex(m, r * Mth.sin(h) * Mth.cos(w), r * Mth.cos(h), r * Mth.sin(h) * Mth.sin(w)).setColor(c[0], c[1], c[2], (int) (a * 255)); }

    // --- le réglage ------------------------------------------------------------------------------------------------------
    private static BlockPos ferme;
    public static void ecran(Reseau.RemiseVu v) { Minecraft mc = Minecraft.getInstance(); if (mc.screen instanceof Reglage r) { r.recevoir(v); return; } if (mc.screen == null && v.etat() != 0 && v.etat() != 4 && !v.pos().equals(ferme)) mc.setScreen(new Reglage(v)); else if (v.etat() == 0) ferme = null; }
    /** Clic droit sur l'appareil : on veut revoir l'écran, même après l'avoir fermé. */
    public static void rouvrir() { ferme = null; }
    /** En bas de l'écran, sans rien assombrir : on regarde la bulle. */
    static final class Reglage extends Ecrans.Base {
        private Reseau.RemiseVu v; private long recu = System.currentTimeMillis();
        Reglage(Reseau.RemiseVu v) { super("Remise à l'origine", 304, 92); this.v = v; }
        void recevoir(Reseau.RemiseVu n) { v = n; recu = System.currentTimeMillis(); if (n.etat() == 4 || n.etat() == 0) onClose(); }
        @Override protected void init() { super.init(); gy = height - haut - 26; }
        @Override public void renderBackground(GuiGraphics g, int mx, int my, float p) { g.fill(gx, gy, gx + larg, gy + haut, Ecrans.NUIT); g.renderOutline(gx, gy, larg, haut, Ecrans.TRAIT); g.fill(gx, gy, gx + larg, gy + 1, Ecrans.VIF); }
        /** Fermer l'écran ne lance ni n'arrête rien : on tourne autour de la bulle, et un clic sur l'appareil le rouvre. */
        @Override public void onClose() { ferme = v.etat() == 0 ? null : v.pos(); super.onClose(); }
        private void geste(int q, int r) { PacketDistributor.sendToServer(new Reseau.RemiseGeste(v.pos(), q, r)); }
        @Override public boolean mouseScrolled(double x, double y, double a, double b) { if (v.etat() <= 2) geste(1, v.rayon() + (int) Math.signum(b)); return true; }
        @Override void dessin(GuiGraphics g, int mx, int my) {
            boolean regle = v.etat() == 1 || v.etat() == 2; int k = hasShiftDown() ? 8 : 1; t(g, "Remise à l'origine", gx + 10, gy + 9, Ecrans.CLAIR); droite(g, "vers " + court(v.ou(), 110), gx + larg - 10, gy + 9, Ecrans.GRIS);
            t(g, "Rayon", gx + 10, gy + 31, Ecrans.GRIS); bouton(g, mx, my, gx + 46, gy + 26, 18, 18, "-", regle && v.rayon() > 2, false, () -> geste(1, v.rayon() - k)); String r = v.rayon() + " m"; t(g, r, gx + 82 - font.width(r) / 2, gy + 31, Ecrans.CLAIR); bouton(g, mx, my, gx + 100, gy + 26, 18, 18, "+", regle && v.rayon() < v.max(), false, () -> geste(1, v.rayon() + k));
            if (v.etat() == 1) { g.fill(gx + 10, gy + 56, gx + 128, gy + 59, Ecrans.CARTE); g.fill(gx + 10, gy + 56, gx + 10 + 118 * v.pct() / 100, gy + 59, 0xFF8F6BFF); t(g, v.pct() < 100 ? "Le terrain d'origine… " + v.pct() + " %" : "On compare…", gx + 10, gy + 65, Ecrans.GRIS); }
            else { g.fill(gx + 10, gy + 53, gx + 16, gy + 59, 0xFFA05AFF); t(g, v.partent() + " partent" + (v.coffres() > 0 ? ", dont " + v.coffres() + (v.coffres() > 1 ? " coffres" : " coffre") : ""), gx + 20, gy + 52, Ecrans.CLAIR); g.fill(gx + 10, gy + 67, gx + 16, gy + 73, 0xFF5AEBCD); t(g, v.reviennent() + " reviennent", gx + 20, gy + 66, Ecrans.CLAIR); }
            int s = (int) Math.max(0, Math.ceil(v.reste() / 20.0 - (System.currentTimeMillis() - recu) / 1000.0));
            if (v.etat() == 3) { String z = "" + s; g.pose().pushPose(); g.pose().translate(gx + 242, gy + 26, 0); g.pose().scale(3, 3, 1); g.drawString(font, z, -font.width(z) / 2, 0, Ecrans.VIF, false); g.pose().popPose(); }
            bouton(g, mx, my, gx + 194, gy + 58, 46, 22, "Annuler", v.etat() != 4, false, () -> { geste(3, 0); onClose(); }); bouton(g, mx, my, gx + 244, gy + 58, 50, 22, "Lancer", v.etat() == 2, true, () -> geste(2, 0));
        }
    }
    private Ondes() {}
}
