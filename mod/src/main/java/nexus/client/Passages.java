package nexus.client;

import com.mojang.blaze3d.vertex.*;
import com.mojang.math.Axis;
import java.util.*;
import net.minecraft.client.*;
import net.minecraft.client.gui.*;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.entity.*;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.Direction;
import net.minecraft.util.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.model.*;
import net.neoforged.neoforge.client.model.data.ModelData;
import nexus.*;

/** Un portail dans son cadre : son rectangle de lumière, le temps qu'il lui reste, ses blocs et leurs connecteurs. */
public final class Passages {
    private static final int[] BLEU = {0x062B3A, 0x28B5C8, 0xD8FBFF};
    /** L'origine est au milieu du passage, face à soi. */
    static void rectangle(Porte e, float k, float t, PoseStack ps, MultiBufferSource b, Font f, double loin) {
        int[] c = BLEU; long reste = e.reste(); float a = e.largeur() / 2f * k, h = e.hauteur() / 2f * k, vif = reste < 0 ? 1 : Mth.clamp(.35f + .65f * reste / Portail.PALIT, .35f, 1);
        if (e.prepare()) vif = vif(e, t); else if (e.faible()) { float w = Mth.sin(t * 23) * Mth.sin(t * 7.3f); vif *= .75f + .45f * w; if (w < -.6f) vif = .06f; }   // le courant manque
        var m = ps.last(); int X = e.largeur() * 5, Y = e.hauteur() * 5;
        if (!e.prepare() && !Vues.voit(e)) { VertexConsumer v = b.getBuffer(RenderType.debugQuads()); for (int i = 0; i < X; i++) for (int j = 0; j < Y; j++) for (int[] q : new int[][]{{0, 0}, {1, 0}, {1, 1}, {0, 1}}) point(v, m, 2f * (i + q[0]) / X - 1, 2f * (j + q[1]) / Y - 1, a, h, t, c, vif); }
        // un filet de lumière le long du cadre, jusque dans les coins
        VertexConsumer v = b.getBuffer(RenderType.lightning()); float d = .16f + .03f * Mth.sin(t * 3); float[][] o = {{-a, -h}, {a, -h}, {a, h}, {-a, h}}, n = {{-a + d, -h + d}, {a - d, -h + d}, {a - d, h - d}, {-a + d, h - d}};
        for (int i = 0; i < 4; i++) { int j = (i + 1) % 4; for (int s = 0; s < 2; s++) { float[][] q = s == 0 ? new float[][]{o[i], o[j], n[j], n[i]} : new float[][]{n[i], n[j], o[j], o[i]}; for (int p = 0; p < 4; p++) { boolean bord = p < 2 == (s == 0); int z = bord ? c[2] : c[1]; v.addVertex(m, q[p][0], q[p][1], s == 0 ? .03f : -.03f).setColor(z >> 16 & 255, z >> 8 & 255, z & 255, bord ? (int) (225 * vif) : 0); } } }
        if (reste < 0 || k < .9f || loin > (reste < Portail.PALIT ? 24 : 7)) return; String s = Electricite.duree(reste / 20.0); int g = reste < Portail.VACILLE ? 0xFFFF6A5C : reste < Portail.PALIT ? 0xFFFFC46B : 0xFFD8FBFF;
        if (b instanceof MultiBufferSource.BufferSource z) z.endBatch();   // devant la lumière, du côté d'où on regarde
        Vec3 w = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition().subtract(e.position()); double y = Math.toRadians(e.getYRot()); int i = w.z * Math.cos(y) - w.x * Math.sin(y) < 0 ? 1 : 0;
        { ps.pushPose(); ps.mulPose(Axis.YP.rotationDegrees(180 * i)); ps.translate(0, h - .22f, .09f); ps.scale(.02f, -.02f, .02f); for (int q = 0; q < 2; q++) { f.drawInBatch(s, -f.width(s) / 2f, 0, g, false, ps.last().pose(), b, Font.DisplayMode.NORMAL, q == 0 ? 0xB0000000 : 0, LightTexture.FULL_BRIGHT); if (b instanceof MultiBufferSource.BufferSource z) z.endBatch(); ps.translate(0, 0, 1); }   // le fond, puis le texte devant
            ps.popPose(); }
    }
    /** Son cadre se charge : il s'éclaire avec lui ; sans courant, il vacille. */
    private static float vif(Porte e, float t) { float v = .3f + .7f * e.charge(); if (!e.coupee()) return v; float w = Mth.sin(t * 23) * Mth.sin(t * 7.3f); return w < -.5f ? .05f : v * (.4f + .3f * w); }
    /** Le même, plein : il cache ce qui se prépare derrière (Voile), puis se dissipe. */
    static void voile(Porte e, float k, float t, PoseStack.Pose m, VertexConsumer v, float alpha) {
        float a = e.largeur() / 2f * k, h = e.hauteur() / 2f * k, vif = e.prepare() ? vif(e, t) : 1; int X = e.largeur() * 5, Y = e.hauteur() * 5;
        for (int i = 0; i < X; i++) for (int j = 0; j < Y; j++) for (int[] q : new int[][]{{0, 0}, {1, 0}, {1, 1}, {0, 1}}) point(v, m, 2f * (i + q[0]) / X - 1, 2f * (j + q[1]) / Y - 1, a, h, t, BLEU, vif, (int) (255 * alpha));
    }
    /** Le même tourbillon qu'un ovale, étiré jusqu'aux coins : la distance au milieu se mesure au bord du rectangle. */
    private static void point(VertexConsumer v, PoseStack.Pose m, float x, float y, float a, float h, float t, int[] c, float vif) { point(v, m, x, y, a, h, t, c, vif, -1); }
    /** plein : son opacité ; -1 : plus claire au milieu. */
    private static void point(VertexConsumer v, PoseStack.Pose m, float x, float y, float a, float h, float t, int[] c, float vif, int plein) {
        float r = Math.max(Math.abs(x), Math.abs(y)), w = (float) Mth.atan2(y * h, x * a), o = .5f + .5f * Mth.sin(w * 3 + r * 9 - t * 2.4f), n = .5f + .5f * Mth.sin(w * 5 - r * 14 + t * 1.7f), f = Mth.clamp(o * n * 1.3f * (.35f + r) + r * r * r * .7f, 0, 1) * Math.min(1, r * 6);
        int z = f < .6f ? melange(c[0], c[1], f / .6f) : melange(c[1], c[2], (f - .6f) / .4f); v.addVertex(m, x * a, y * h, 0).setColor((int) ((z >> 16 & 255) * vif), (int) ((z >> 8 & 255) * vif), (int) ((z & 255) * vif), plein >= 0 ? plein : (int) (235 - 60 * (1 - r)));
    }
    private static int melange(int a, int b, float f) { int o = 0; for (int i = 0; i < 24; i += 8) o |= (int) Mth.lerp(f, a >> i & 255, b >> i & 255) << i; return o; }

    // --- le bloc de cadre ------------------------------------------------------------------------------------------------------------
    /** Son cube, comme n'importe quel bloc, et en plus le vrai relief de ses connecteurs là où rien ne les couvre. */
    static final class CadreVu extends BakedModelWrapper<BakedModel> implements IDynamicBakedModel {
        private static final Map<Integer, List<BakedQuad>> CLIPS = new java.util.concurrent.ConcurrentHashMap<>();
        CadreVu(BakedModel m) { super(m); CLIPS.clear(); }
        @Override public List<BakedQuad> getQuads(BlockState s, Direction c, RandomSource r, ModelData d, RenderType t) {
            if (c != null) return originalModel.getQuads(s, c, r, d, t); List<CadreBE.Vu> vus = d.get(CadreBE.VUS); boolean on = s != null && s.getValue(CadreBlock.LUMIERE) > 0; int caches = vus == null || vus.isEmpty() ? 0 : vus.get(0).clips().caches();
            List<BakedQuad> l = new ArrayList<>(originalModel.getQuads(s, null, r, d, t)); l.addAll(CLIPS.computeIfAbsent(caches * 2 + (on ? 1 : 0), k -> clips(k >> 1, on)));
            // la jonction avec ce qui s'y clipse ; entre deux blocs du cadre, rien
            if (vus != null && !vus.isEmpty()) Clips.joints(l, vus.get(0).clips().joints().stream().filter(j -> j.u1() - j.u0() < 1000).toList(), on); return l;
        }
        private static List<BakedQuad> clips(int caches, boolean on) {
            List<BakedQuad> l = new ArrayList<>(); Clips.ajouter(l, Catalogue.bion("cadre_portail"), on, false); var tr = QuadTransformers.applying(new com.mojang.math.Transformation(new org.joml.Matrix4f().translate(.5f, .5f, .5f).scale(.125f)));
            return l.stream().filter(q -> (caches >> q.getTintIndex() - Clips.MARQUE & 1) == 0).map(tr::process).map(q -> new BakedQuad(q.getVertices(), -1, q.getDirection(), q.getSprite(), q.isShade(), false)).toList();
        }
    }
    private Passages() {}
}
