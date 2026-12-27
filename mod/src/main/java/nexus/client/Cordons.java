package nexus.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import nexus.*;

/** Les câbles de données : chaque bout branché dessine sa moitié. Et l'anneau du testeur, vert ou rouge, plus ou moins plein. */
public final class Cordons {
    private static final Set<CadreBE> SUIVIS = Collections.newSetFromMap(new WeakHashMap<>()); 
    private static boolean concerne(CadreBE b) { for (Posee p : b.poses()) if (p.reglage.contains("bout") || p.reglage.contains("verdict")) return true; return false; }
    public static void suivre(CadreBE b) { if (concerne(b)) SUIVIS.add(b); }
    static void dessiner(RenderLevelStageEvent e, Minecraft mc) {
        if (SUIVIS.isEmpty()) return; SUIVIS.removeIf(b -> b.isRemoved() || b.getLevel() != mc.level || !concerne(b)); Vec3 cam = e.getCamera().getPosition(); var buf = mc.renderBuffers().bufferSource(); VertexConsumer v = null;
        for (CadreBE b : SUIVIS) {
            // un fil fait 6 mm, une LED 4 : au-delà, moins d'un quart de pixel
            BlockPos o = b.getBlockPos(); if (o.distToCenterSqr(cam) > nexus.client.aisance.Aisance.detail(32)) continue; boolean pres = o.distToCenterSqr(cam) < nexus.client.aisance.Aisance.detail(16); Vec3 coin = Vec3.atLowerCornerOf(o);
            for (Posee p : b.poses()) {
                int[] q = p.reglage.getIntArray("bout"); int k = p.reglage.getInt("verdict"); if (q.length != 6 && k == 0) continue; if (v == null) v = buf.getBuffer(Electricite.matiere());
                if (q.length == 6) Electricite.cable(e.getPoseStack(), v, mc.level, cam, coin.add(p.pose.boite().getCenter()), new Vec3(q[0] + q[3] / 1024., q[1] + q[4] / 1024., q[2] + q[5] / 1024.), .5, couleur(p.pose.id()), .0032f);
                if (k > 0 && pres) { int i = 0, n = p.reglage.getInt("led"); for (Vec3 c : Liaison.anneau(p.pose)) led(e, v, coin.add(c).subtract(cam), i++ < n ? k > 2 ? 0x58E88C : 0xFF4040 : 0x2A2E3C); }
            }
        }
        if (v != null) buf.endBatch(Electricite.matiere());
    }
    private static int couleur(String id) { return id.endsWith("rj45") ? 0x3C6AE0 : id.endsWith("i2c") ? 0xE2B450 : id.endsWith("tiroir") ? 0xDFE4F0 : 0x23262F; }
    /** Un petit cube qui brille. */
    private static void led(RenderLevelStageEvent e, VertexConsumer v, Vec3 c, int teinte) {
        var s = NexusClient.image("blanc"); float u = s.getU(.5f), w = s.getV(.5f), r = .0022f; var m = e.getPoseStack().last(); int k = 0xFF000000 | teinte;
        for (var d : net.minecraft.core.Direction.values()) { Vec3 n = Vec3.atLowerCornerOf(d.getNormal()), a = d.getAxis().isVertical() ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0), b = n.cross(a); int[][] q = {{-1, -1}, {1, -1}, {1, 1}, {-1, 1}}; for (int[] z : q) { Vec3 p = c.add(n.add(a.scale(z[0])).add(b.scale(z[1])).scale(r)); v.addVertex(m, (float) p.x, (float) p.y, (float) p.z).setColor(k).setUv(u, w).setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(m, (float) n.x, (float) n.y, (float) n.z); } }
    }
    private Cordons() {}
}
