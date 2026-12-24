package nexus.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.vertex.*;
import com.mojang.math.Axis;
import java.util.*;
import net.minecraft.client.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.*;
import net.minecraft.core.*;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import nexus.*;

/** Ce qui bouge sur un baby-foot : chaque moitié dessine ses quatre barres, ses boules de score, et la balle quand elle est chez elle. Et l'écran pour jouer : la souris coulisse, un clic tire. */
public final class Baby {
    private static final int TABLE = 14, ROUGE = 0xD84A4A, BLEU = 0x3C7AD0, ACIER = 0xB8C0D0, NOIR = 0x16181F, BLANC = 0xF4F4EE;
    private static final int[] NOMBRE = {1, 2, 3, 5}; private static final boolean[] SIEN = {true, true, false, true};
    /** Où en est une partie : l'image d'avant, celle d'après, quand elle est arrivée. */ private static final class Etat { float[] a, b; long t; int phase; }
    private static final Set<CadreBE> TOUS = Collections.newSetFromMap(new WeakHashMap<>()); private static final Map<BlockPos, Etat> ETATS = new HashMap<>();
    private static boolean est(Pose p) { return p.bion() != null && p.bion().accueil() == TABLE; }
    public static void suivre(CadreBE b) { boolean un = false; for (Posee p : b.poses()) un |= est(p.pose); if (un) TOUS.add(b); else TOUS.remove(b); }
    static void quitter() { TOUS.removeIf(b -> !Bascule.reste(b)); ETATS.clear(); }
    public static void vu(Reseau.BabyVu v) {
        Etat e = ETATS.computeIfAbsent(v.pos(), k -> new Etat()); float[] f = {v.u(), v.v(), v.rouge(), v.bleu(), v.angleR(), v.angleB()}; e.a = e.b == null || Math.abs(e.b[0] - f[0]) > 400 ? f : e.b; e.b = f; e.t = System.nanoTime(); e.phase = v.phase(); if (v.phase() == 0) ETATS.remove(v.pos());
        Minecraft mc = Minecraft.getInstance(); if (v.ouvre() >= 0 && mc.screen == null) { mc.setScreen(new Jeu(v.pos(), v.ouvre())); }
    }

    static void dessin(RenderLevelStageEvent e) {
        if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES || TOUS.isEmpty()) return; Minecraft mc = Minecraft.getInstance(); if (mc.level == null) return; Vec3 cam = e.getCamera().getPosition(); PoseStack ps = e.getPoseStack(); var buf = mc.renderBuffers().bufferSource(); boolean un = false;
        for (CadreBE b : List.copyOf(TOUS)) { if (b.isRemoved()) { TOUS.remove(b); continue; } var o = b.getBlockPos(); if (b.getLevel() != mc.level || Vec3.atCenterOf(o).distanceToSqr(cam) > 48 * 48 || !e.getFrustum().isVisible(new AABB(o).inflate(.4))) continue; un = true; int l = LevelRenderer.getLightColor(mc.level, o); ps.pushPose(); ps.translate(o.getX() - cam.x, o.getY() - cam.y, o.getZ() - cam.z); for (Posee p : b.poses()) if (est(p.pose)) moitie(ps, buf.getBuffer(RenderType.cutout()), b, p, l); ps.popPose(); }
        if (un) buf.endBatch(RenderType.cutout());
    }
    private static void moitie(PoseStack ps, VertexConsumer c, CadreBE b, Posee p, int l) {
        boolean rouge = p.pose.dir().getAxisDirection() == Direction.AxisDirection.NEGATIVE; Etat e = ETATS.get(rouge ? b.getBlockPos() : b.getBlockPos().relative(p.pose.dir().getOpposite())); float[] f = {600, 0, 0, 0, 0, 0};
        if (e != null) { float k = Math.clamp((System.nanoTime() - e.t) / 5e7f, 0, 1); for (int i = 0; i < 6; i++) f[i] = e.a[i] + (e.b[i] - e.a[i]) * k; }
        int[] mm = p.pose.bion().enMm(); int s = rouge ? 1 : -1; ps.pushPose(); ps.last().pose().mul(CadreModele.place(p.pose, false, Pose.N).scale(1 / 128f)); ps.translate(-mm[0] / 2., -mm[1] / 2., -mm[2] / 2.);
        for (int j = 0; j < 4; j++) {
            boolean r = rouge == SIEN[j]; int n = NOMBRE[j], main = (r ? 1 : -1) * s, teinte = r ? ROUGE : BLEU; float g = f[r ? 2 : 3] * s, a = f[r ? 4 : 5] * (SIEN[j] ? -1 : 1), pas = n == 2 ? 240 : n == 3 ? 190 : 120, glisse = g * (n == 1 ? 130 : n == 2 ? 190 : n == 3 ? 125 : 75), demi = mm[0] / 2f;
            ps.pushPose(); ps.translate(demi + glisse, 848, 179 + 150 * j); ps.mulPose(Axis.XP.rotationDegrees(a)); var m = ps.last(); float x0 = main > 0 ? -demi - 60 : -demi - 210, x1 = main > 0 ? demi + 210 : demi + 60; Impression.boite(c, m, x0, -6, -6, x1, 6, 6, ACIER, l); Impression.boite(c, m, main > 0 ? x1 - 110 : x0 - 4, -14, -14, main > 0 ? x1 + 4 : x0 + 110, 14, 14, NOIR, l);
            for (int k = 0; k < n; k++) { float x = (k - (n - 1) / 2f) * pas; Impression.boite(c, m, x - 13, -52, -9, x + 13, 22, 9, teinte, l); Impression.boite(c, m, x - 9, 22, -8, x + 9, 44, 8, 0xE8B890, l); Impression.boite(c, m, x - 11, -86, -12, x + 11, -52, 12, BLANC, l); } ps.popPose();
        }
        // les buts de son camp, en boules sur un fil au bout de la table
        int buts = p.reglage.getInt("buts"); var m = ps.last(); Impression.boite(c, m, 176, 902, 50, 576, 906, 54, ACIER, l); for (int i = 0; i < 10; i++) { float x = i < buts ? 190 + i * 22 : 562 - (9 - i) * 22; Impression.boite(c, m, x - 9, 894, 43, x + 9, 914, 61, rouge ? ROUGE : BLEU, l); }
        float z = (rouge ? f[0] : 1200 - f[0]) + 104, x = mm[0] / 2f + f[1] * s; if (z < 704 || z == 704 && rouge) { Impression.boite(c, m, x - 13, 754, z - 13, x + 13, 788, z + 13, BLANC, l); Impression.boite(c, m, x - 17, 758, z - 11, x + 17, 784, z + 11, BLANC, l); Impression.boite(c, m, x - 11, 758, z - 17, x + 11, 784, z + 17, BLANC, l); }
        ps.popPose();
    }

    /** En jouant, la table remplit l'écran : ni la main, ni le contour. */
    static boolean joue() { return Minecraft.getInstance().screen instanceof Jeu; }
    static void brancher(net.neoforged.bus.api.IEventBus bus) {
        bus.addListener((net.neoforged.neoforge.client.event.ViewportEvent.ComputeFov e) -> { if (Minecraft.getInstance().screen instanceof Jeu j && e.usedConfiguredFov()) { double d = j.loin(); j.zoom += (Math.clamp(Math.toDegrees(2 * Math.atan(.62 / d)), 20, 70) - j.zoom) * .12; e.setFOV(Math.min(e.getFOV(), j.zoom)); } });
        bus.addListener((net.neoforged.neoforge.client.event.RenderHandEvent e) -> { if (Minecraft.getInstance().screen instanceof Jeu) e.setCanceled(true); });
    }

    // --- jouer -----------------------------------------------------------------------------------------------------------------------------------
    /** Rien ne cache la table : le score en haut, une ligne en bas. */
    static final class Jeu extends Ecrans.Base {
        private final BlockPos pos; private final int camp; private float glisse, dite = 9; private boolean tir, vu; private int age; private double zoom = 70; private Vec3 milieu = Vec3.ZERO;
        Jeu(BlockPos p, int c) { super("Baby-foot", 0, 0); pos = p; camp = c; }
        private double loin() { return Math.max(.8, minecraft.player.getEyePosition().distanceTo(milieu)); }
        /** La tête se tourne vers le milieu de la table. */
        @Override protected void init() { super.init(); if (vu) return; vu = true; for (CadreBE b : TOUS) if (b.getBlockPos().equals(pos)) for (Posee p : b.poses()) if (est(p.pose)) { var j = minecraft.player; milieu = p.pose.boite().getCenter().add(Vec3.atLowerCornerOf(pos)).add(Vec3.atLowerCornerOf(p.pose.dir().getOpposite().getNormal()).scale(.34)).add(0, .3, 0); Vec3 d = milieu.subtract(j.getEyePosition()); j.setYRot((float) Math.toDegrees(Math.atan2(-d.x, d.z))); j.setXRot((float) -Math.toDegrees(Math.atan2(d.y, Math.hypot(d.x, d.z)))); } }
        @Override public void renderBackground(GuiGraphics g, int mx, int my, float p) {}
        @Override public void mouseMoved(double x, double y) { glisse = (float) Math.clamp((y / height - .5) * 2.6, -1, 1) * (camp == 0 ? 1 : -1); }
        @Override public boolean mouseClicked(double x, double y, int b) { tir = true; return true; }
        @Override public boolean keyPressed(int k, int s, int m) { if (minecraft.options.keyJump.matches(k, s)) { tir = true; return true; } if (minecraft.options.keyInventory.matches(k, s)) { onClose(); return true; } return super.keyPressed(k, s, m); }
        private static boolean tenue(KeyMapping k) { return k.getKey().getType() == InputConstants.Type.KEYSYM && InputConstants.isKeyDown(Minecraft.getInstance().getWindow().getWindow(), k.getKey().getValue()); }
        @Override public void tick() { age++; int c = (tenue(minecraft.options.keyDown) ? 1 : 0) - (tenue(minecraft.options.keyUp) ? 1 : 0); if (c != 0) glisse = Math.clamp(glisse + c * .16f * (camp == 0 ? 1 : -1), -1, 1); if (age > 10 && !ETATS.containsKey(pos)) { onClose(); return; } if (tir || Math.abs(glisse - dite) > .01f) { PacketDistributor.sendToServer(new Reseau.BabyGeste(pos, glisse, tir, false)); dite = glisse; tir = false; } }
        @Override public void removed() { PacketDistributor.sendToServer(new Reseau.BabyGeste(pos, 0, false, true)); super.removed(); }
        @Override void dessin(GuiGraphics g, int mx, int my) {
            int[] n = new int[2]; for (CadreBE b : TOUS) for (Posee p : b.poses()) if (est(p.pose)) { boolean r = p.pose.dir().getAxisDirection() == Direction.AxisDirection.NEGATIVE; if (b.getBlockPos().equals(r ? pos : pos.relative(p.pose.dir()))) n[r ? 0 : 1] = p.reglage.getInt("buts"); }
            Etat e = ETATS.get(pos); int cx = width / 2; g.fill(cx - 42, 8, cx + 42, 30, 0xC0101420); g.fill(cx - 42, 28, cx, 30, 0xFF000000 | ROUGE); g.fill(cx, 28, cx + 42, 30, 0xFF000000 | BLEU); g.drawCenteredString(font, n[0] + "   " + n[1], cx, 14, 0xFFFFFF); if (e != null && e.phase == 2) g.drawCenteredString(font, "Ralenti", cx, 36, 0xFFC930); if (e != null && e.phase == 3) g.drawCenteredString(font, n[0] > n[1] ? "Les rouges gagnent" : "Les bleus gagnent", cx, 36, 0xFFFFFF);
            if (age < 160) g.drawCenteredString(font, "Souris : coulisser · Clic : tirer", cx, height - 40, camp == 0 ? 0xFF9C9C : 0x9CC4FF);
        }
    }
    private Baby() {}
}
