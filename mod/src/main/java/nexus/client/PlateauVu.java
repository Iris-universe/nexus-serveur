package nexus.client;

import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.*;
import nexus.*;

/** L'épreuve, à lire en l'air au-dessus du plateau : un signe par cas (gris à venir, blanc en cours, vert bon, rouge raté), ce qui se passe dessous ; et quand il y fait nuit, on la voit tomber. */
record PlateauVu(Font f, EntityRenderDispatcher camera) implements BlockEntityRenderer<PlateauBE> {
    private static final int[] TEINTES = {0xFF6B7490, 0xFFFFFFFF, 0xFF58E88C, 0xFFFF5C5C};
    @Override public void render(PlateauBE e, float p, PoseStack ps, MultiBufferSource b, int l, int o) {
        if (e.notes.length > 0 || !e.mot.isEmpty()) {
            var lignes = f.getSplitter().splitLines(Epreuve.clair(e.mot), 170, net.minecraft.network.chat.Style.EMPTY); /* il grandit vers le haut : trois lignes n'entrent pas dans le plateau */ ps.pushPose(); ps.translate(.5, haut(e) + .8 + .22 * Math.max(0, lignes.size() - 1), .5); ps.mulPose(camera.cameraOrientation()); ps.scale(.034f, -.034f, .034f); int n = e.notes.length, total = 0; for (int i = 0; i < n; i++) total += f.width(e.signes.get(i)) + 5; int x = -(total - 5) / 2; float serre = Math.min(1, 100f / Math.max(1, total)); ps.pushPose(); ps.translate(0, 9 * (1 - serre), 0); ps.scale(serre, serre, 1);
            for (int i = 0; i < n; i++) { String s = e.signes.get(i); ecrire(ps, b, s, x, 0, TEINTES[Math.clamp(e.notes[i], 0, 3)]); if (e.notes[i] == 1) { ps.pushPose(); ps.translate(0, 0, .6f); f.drawInBatch("_", x + f.width(s) / 2f - 3, 2, 0xFFFF9A3D, false, ps.last().pose(), b, Font.DisplayMode.SEE_THROUGH, 0, LightTexture.FULL_BRIGHT); ps.popPose(); }; x += f.width(s) + 5; } ps.popPose();
            ps.pushPose(); ps.scale(.6f, .6f, 1); int y = 22; for (var t : lignes) { String s = t.getString(); ecrire(ps, b, s, -f.width(s) / 2, y, e.bon ? 0xFFE8ECF8 : 0xFFFF8A7A); y += 11; } ps.popPose(); ps.popPose();
        }
        if (e.nuit) {
            var v = b.getBuffer(RenderType.debugQuads()); var m = ps.last().pose(); float a = -1.98f, c = 2.98f, y = 1.002f, h = 4.98f; int haut = 0x9A060A1E, bas = 0x50101A40;
            float[][] q = {{a, a, c, a}, {c, a, c, c}, {c, c, a, c}, {a, c, a, a}}; for (float[] k : q) { v.addVertex(m, k[0], y, k[1]).setColor(bas); v.addVertex(m, k[2], y, k[3]).setColor(bas); v.addVertex(m, k[2], h, k[3]).setColor(haut); v.addVertex(m, k[0], h, k[1]).setColor(haut); }
            v.addVertex(m, a, h, a).setColor(haut); v.addVertex(m, c, h, a).setColor(haut); v.addVertex(m, c, h, c).setColor(haut); v.addVertex(m, a, h, c).setColor(haut);
        }
    }
    /** Juste au-dessus de la machine : trop haut, on ne le voit pas de près. */
    private static double haut(PlateauBE e) { double h = 1; if (e.getLevel() != null) for (BlockPos q : BlockPos.betweenClosed(e.getBlockPos().offset(-1, 1, -1), e.getBlockPos().offset(1, 3, 1))) if (e.getLevel().getBlockEntity(q) instanceof CadreBE b) for (Posee p : b.poses()) h = Math.max(h, q.getY() - e.getBlockPos().getY() + p.pose.boite().maxY); return h; }
    /** Le fond d'abord, le texte un rien devant : mêlés, l'un cache l'autre. */
    private void ecrire(PoseStack ps, MultiBufferSource b, String s, float x, float y, int c) {
        fond(ps, b, s, x, y); ps.pushPose(); ps.translate(0, 0, .6f); f.drawInBatch(s, x, y, c, false, ps.last().pose(), b, Font.DisplayMode.SEE_THROUGH, 0, LightTexture.FULL_BRIGHT); ps.popPose();
    }
    private void fond(PoseStack ps, MultiBufferSource b, String s, float x, float y) {
        var v = b.getBuffer(RenderType.textBackgroundSeeThrough()); var m = ps.last().pose(); float g = x - 2, d = x + f.width(s) + 1, h = y - 2, k = y + 9; for (float[] q : new float[][]{{g, h}, {g, k}, {d, k}, {d, h}}) v.addVertex(m, q[0], q[1], 0).setColor(0x90080A14).setLight(LightTexture.FULL_BRIGHT);
    }
    @Override public boolean shouldRenderOffScreen(PlateauBE e) { return true; }
    @Override public AABB getRenderBoundingBox(PlateauBE e) { return new AABB(e.getBlockPos()).inflate(3, 5, 3); }
    @Override public int getViewDistance() { return 48; }
}
