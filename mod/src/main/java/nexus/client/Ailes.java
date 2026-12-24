package nexus.client;

import com.mojang.blaze3d.vertex.*;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.*;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.client.event.*;
import nexus.*;

/**
 * Ce qui part replié et s'ouvre une fois sous tension : les ailes d'un panneau, les rubans d'une antenne. Les boîtes marquées 3 sont la partie pliée ; le décor ne les montre pas.
 * Et la façon de se déplacer sans pesanteur : sauter pour monter, s'accroupir pour descendre, un plancher tout près retient les pieds.
 */
public final class Ailes {
    /** 11 : un panneau, une aile de chaque côté ; 13 : une antenne, quatre rubans. */ static boolean est(Pose p) { return p.bion() != null && (p.bion().accueil() == 11 || p.bion().accueil() == 13); }
    private static final Map<CadreBE, Map<Pose, Float>> TOUS = new WeakHashMap<>(); /** Part ouverte à chaque tour. */ private static final float PAS = .035f;
    public static void suivre(CadreBE b) { boolean un = false; for (Posee p : b.poses()) un |= est(p.pose); if (un) TOUS.computeIfAbsent(b, k -> new HashMap<>()); else TOUS.remove(b); }
    static void quitter() { TOUS.keySet().removeIf(Bascule::reste); }

    static void dessin(RenderLevelStageEvent e) {
        if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES || TOUS.isEmpty()) return; Minecraft mc = Minecraft.getInstance(); if (mc.level == null) return; Vec3 cam = e.getCamera().getPosition(); PoseStack ps = e.getPoseStack(); var buf = mc.renderBuffers().bufferSource(); boolean un = false;
        for (CadreBE b : List.copyOf(TOUS.keySet())) {
            if (b.isRemoved()) { TOUS.remove(b); continue; } if (b.getLevel() != mc.level || b.roule()) continue; var o = b.getBlockPos(); if (Vec3.atCenterOf(o).distanceToSqr(cam) > 64 * 64 || !e.getFrustum().isVisible(new AABB(o).inflate(.6))) continue; un = true;
            int l = LevelRenderer.getLightColor(mc.level, o); ps.pushPose(); ps.translate(o.getX() - cam.x, o.getY() - cam.y, o.getZ() - cam.z); var vus = b.vus(); for (Posee p : b.poses()) if (est(p.pose)) piece(ps, buf.getBuffer(RenderType.cutout()), b, p, CadreModele.seule(p.pose, vus), l); ps.popPose();
        }
        if (un) buf.endBatch(RenderType.cutout());
    }
    /** Dans le repère du bloc. Un engin qui arrive ailes ouvertes les garde ouvertes. */
    static void piece(PoseStack ps, VertexConsumer c, CadreBE b, Posee p, boolean seule, int l) {
        Map<Pose, Float> m = TOUS.computeIfAbsent(b, k -> new HashMap<>()); float[][] boites = Boites.brutes(p.pose.id()); if (boites == null) return; float k = m.computeIfAbsent(p.pose, q -> p.on && b.va != null ? 1f : 0f), v = k * k * (3 - 2 * k); int[] mm = p.pose.bion().enMm();
        ps.pushPose(); ps.last().pose().mul(CadreModele.place(p.pose, seule, Pose.N).scale(1 / 128f)); ps.translate(-mm[0] / 2., -mm[1] / 2., -8);   // en mm depuis son coin, le nord devant
        if (p.pose.bion().accueil() == 11) for (int s = 0; s < 2; s++) {
            // repliée, elle est couchée sur le panneau ; ouverte, elle le prolonge
            ps.pushPose(); ps.translate(s == 0 ? 0 : mm[0], 0, s == 0 ? 0 : -.6); ps.mulPose(com.mojang.math.Axis.YP.rotationDegrees((s == 0 ? -1 : 1) * 180 * (1 - v))); ps.translate(s == 0 ? -mm[0] : 0, 0, 0); boites(c, ps, boites, l); ps.popPose();
        } else for (int s = 0; s < 4; s++) {
            // quatre rubans enroulés : ils sortent du milieu, puis se couchent en croix
            ps.pushPose(); ps.translate(mm[0] / 2., mm[1] / 2., 2); ps.mulPose(com.mojang.math.Axis.ZP.rotationDegrees(45 + 90 * s)); ps.mulPose(com.mojang.math.Axis.YP.rotationDegrees(90 - 65 * v)); ps.scale(.12f + .88f * v, 1, 1); boites(c, ps, boites, l); ps.popPose();
        }
        ps.popPose();
    }
    /** Les boîtes marquées 3 : pour un panneau, une aile entière ; pour une antenne, un ruban couché le long de x à partir de l'origine. */
    private static void boites(VertexConsumer c, PoseStack ps, float[][] l, int lum) { for (float[] x : l) if (x[7] == 3) Impression.boite(c, ps.last(), x[0], x[1], x[2], x[3], x[4], x[5], (int) x[6], lum); }

    /** Une fois par tour : ce qui s'ouvre avance, et les pieds sans pesanteur. */
    static void tour(ClientTickEvent.Post e) {
        Minecraft mc = Minecraft.getInstance(); if (mc.level == null || mc.isPaused()) return; for (var x : TOUS.entrySet()) { var m = x.getValue(); m.keySet().removeIf(q -> x.getKey().trouver(q) == null); for (var y : m.entrySet()) { Posee p = x.getKey().trouver(y.getKey()); y.setValue(Math.clamp(y.getValue() + (p.on ? PAS : -PAS), 0f, 1f)); } }
        LocalPlayer j = mc.player; if (j == null || j.isSpectator() || j.getAbilities().flying || j.isPassenger() || j.isInWater() || j.getAttributeValue(Attributes.GRAVITY) > 1e-6) return;
        boolean haut = mc.screen == null && j.input.jumping, bas = mc.screen == null && j.input.shiftKeyDown; Vec3 v = j.getDeltaMovement(); double y = v.y;
        if (haut && !bas) y = Math.min(.32, y + .035); else if (bas && !haut && !j.onGround()) y = Math.max(-.32, y - .035); else if (!haut) { y *= .86; if (!j.onGround() && !mc.level.noBlockCollision(j, j.getBoundingBox().expandTowards(0, -1.2, 0))) y -= .025; }
        j.setDeltaMovement(v.x, y, v.z);
    }
    private Ailes() {}
}
