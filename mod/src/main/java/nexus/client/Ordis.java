package nexus.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.*;
import java.util.*;
import java.util.zip.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import nexus.*;
import org.joml.*;

/** Les images des ordinateurs : le serveur envoie les carreaux qui changent, ils sont peints ici, et l'écran posé les montre à tous. */
public final class Ordis {
    private static final double LOIN = 40; static final int CARREAU = 16;
    static final class Image {
        final int l, h; final DynamicTexture t; final ResourceLocation id; boolean sale = true; private static int n; Image(int l, int h) { this.l = l; this.h = h; t = new DynamicTexture(l, h, false); t.getPixels().fillRect(0, 0, l, h, 0xFF000000); t.setFilter(true, false); id = Registre.id("ordi/" + n++); Minecraft.getInstance().getTextureManager().register(id, t); }
        ResourceLocation prete() { if (sale) { sale = false; t.upload(); } return id; } void rendre() { Minecraft.getInstance().getTextureManager().release(id); }
    }
    private static final Map<String, Image> IMAGES = new LinkedHashMap<>(16, .75f, true) { @Override protected boolean removeEldestEntry(Map.Entry<String, Image> e) { if (size() <= 24) return false; e.getValue().rendre(); return true; } };
    static Image image(String cle) { return IMAGES.get(cle); }
    public static void recevoir(Ordi.Image v) {
        if (v.l() < CARREAU || v.h() < CARREAU || v.l() > 1024 || v.h() > 1024) return; String k = v.id() + "/" + v.ecran(); Image i = IMAGES.get(k); if (i == null || i.l != v.l() || i.h != v.h()) { if (i != null) i.rendre(); IMAGES.put(k, i = new Image(v.l(), v.h())); }
        NativeImage p = i.t.getPixels(); if (p == null) return; int cx = v.l() / CARREAU, cy = v.h() / CARREAU; byte[] b = new byte[2 + CARREAU * CARREAU * 2]; Inflater z = new Inflater();
        try { z.setInput(v.z()); while (true) { int o = 0; while (o < b.length) { int n = z.inflate(b, o, b.length - o); if (n <= 0) return; o += n; } int q = b[0] & 255 | (b[1] & 255) << 8; if (q >= cx * cy) return; int x0 = q % cx * CARREAU, y0 = q / cx * CARREAU; o = 2; for (int y = 0; y < CARREAU; y++) for (int x = 0; x < CARREAU; x++, o += 2) { int c = b[o] & 255 | (b[o + 1] & 255) << 8, r = c >> 11, g = c >> 5 & 63, e = c & 31; p.setPixelRGBA(x0 + x, y0 + y, 0xFF000000 | (e << 3 | e >> 2) << 16 | (g << 2 | g >> 4) << 8 | r << 3 | r >> 2); } i.sale = true; } }
        catch (DataFormatException e) { /* une image abîmée : la suivante la refera */ } finally { z.end(); }
    }
    private static final Set<CadreBE> CADRES = Collections.newSetFromMap(new WeakHashMap<>());
    public static void suivre(CadreBE b) { for (Posee p : b.poses()) if (p.reglage.contains("img")) { CADRES.add(b); return; } CADRES.remove(b); }
    static void quitter() { CADRES.clear(); IMAGES.values().forEach(Image::rendre); IMAGES.clear(); }
    static void dessin(RenderLevelStageEvent e) {
        if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES || CADRES.isEmpty()) return; Minecraft mc = Minecraft.getInstance(); if (mc.level == null) return; Vec3 cam = e.getCamera().getPosition(); var buf = mc.renderBuffers().bufferSource(); CADRES.removeIf(b -> b.isRemoved() || b.getLevel() != mc.level);
        for (CadreBE b : CADRES) { BlockPos o = b.getBlockPos(); if (o.distToCenterSqr(cam) > LOIN * LOIN || !e.getFrustum().isVisible(new AABB(o))) continue;
            for (Posee p : b.poses()) { int[] z = p.reglage.getIntArray("zone"); Image i = z.length == 5 ? IMAGES.get(p.reglage.getString("img")) : null; if (i == null || p.pose.bion() == null) continue; Matrix4f m = CadreModele.place(p.pose, false, Pose.N); var t = p.pose.bion().enMm(); float dz = z[4] - .25f - (float) java.lang.Math.sqrt(o.distToCenterSqr(cam)) * .07f;
                RenderType rt = RenderType.text(i.prete()); var v = buf.getBuffer(rt); float[][] c = {{z[2], z[3], 0, 0}, {z[2], z[1], 0, 1}, {z[0], z[1], 1, 1}, {z[0], z[3], 1, 0}};
                for (float[] q : c) { Vector3f w = m.transformPosition(new Vector3f((q[0] - t[0] / 2f) / 128, (q[1] - t[1] / 2f) / 128, (dz - t[2] / 2f) / 128)); v.addVertex(e.getPoseStack().last().pose(), (float) (w.x + o.getX() - cam.x), (float) (w.y + o.getY() - cam.y), (float) (w.z + o.getZ() - cam.z)).setColor(-1).setUv(q[2], q[3]).setLight(LightTexture.FULL_BRIGHT); } buf.endBatch(rt); } }
    }
    private Ordis() {}
}
