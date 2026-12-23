package nexus.client;

import com.mojang.blaze3d.vertex.*;
import com.mojang.math.Axis;
import java.util.*;
import net.minecraft.Util;
import net.minecraft.client.*;
import net.minecraft.client.gui.*;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.entity.*;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.*;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.model.*;
import net.neoforged.neoforge.client.model.data.ModelData;
import nexus.*;

/** Un portail dans son cadre : son rectangle de lumière, le temps qu'il lui reste, ses blocs et leurs connecteurs ; et l'écho qui ramène, vu de loin. */
public final class Passages {
    private static final int[] BLEU = {0x062B3A, 0x28B5C8, 0xD8FBFF}, OR = {0x33240A, 0xE0A63A, 0xFFF3D0};
    /** L'origine est au milieu du passage, face à soi. */
    static void rectangle(Porte e, float k, float t, PoseStack ps, MultiBufferSource b, Font f, double loin) {
        int[] c = e.secours() ? OR : BLEU; long reste = e.reste(); float a = e.largeur() / 2f * k, h = e.hauteur() / 2f * k, vif = reste < 0 ? 1 : Mth.clamp(.35f + .65f * reste / Portail.PALIT, .35f, 1);
        if (e.faible()) { float w = Mth.sin(t * 23) * Mth.sin(t * 7.3f); vif *= .75f + .45f * w; if (w < -.6f) vif = .06f; }   // le courant manque
        var m = ps.last(); int X = e.largeur() * 5, Y = e.hauteur() * 5;
        if (!e.voit()) { VertexConsumer v = b.getBuffer(RenderType.debugQuads()); for (int i = 0; i < X; i++) for (int j = 0; j < Y; j++) for (int[] q : new int[][]{{0, 0}, {1, 0}, {1, 1}, {0, 1}}) point(v, m, 2f * (i + q[0]) / X - 1, 2f * (j + q[1]) / Y - 1, a, h, t, c, vif); }
        // un filet de lumière le long du cadre, jusque dans les coins
        VertexConsumer v = b.getBuffer(RenderType.lightning()); float d = .16f + .03f * Mth.sin(t * 3); float[][] o = {{-a, -h}, {a, -h}, {a, h}, {-a, h}}, n = {{-a + d, -h + d}, {a - d, -h + d}, {a - d, h - d}, {-a + d, h - d}};
        for (int i = 0; i < 4; i++) { int j = (i + 1) % 4; for (int s = 0; s < 2; s++) { float[][] q = s == 0 ? new float[][]{o[i], o[j], n[j], n[i]} : new float[][]{n[i], n[j], o[j], o[i]}; for (int p = 0; p < 4; p++) { boolean bord = p < 2 == (s == 0); int z = bord ? c[2] : c[1]; v.addVertex(m, q[p][0], q[p][1], s == 0 ? .03f : -.03f).setColor(z >> 16 & 255, z >> 8 & 255, z & 255, bord ? (int) (225 * vif) : 0); } } }
        if (reste < 0 || k < .9f || loin > (reste < Portail.PALIT ? 24 : 7)) return; String s = Electricite.duree(reste / 20.0); int g = reste < Portail.VACILLE ? 0xFFFF6A5C : reste < Portail.PALIT ? 0xFFFFC46B : 0xFFD8FBFF;
        if (b instanceof MultiBufferSource.BufferSource z) z.endBatch();   // devant la lumière, du côté d'où on regarde
        Vec3 w = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition().subtract(e.position()); double y = Math.toRadians(e.getYRot()); int i = w.z * Math.cos(y) - w.x * Math.sin(y) < 0 ? 1 : 0;
        { ps.pushPose(); ps.mulPose(Axis.YP.rotationDegrees(180 * i)); ps.translate(0, h - .22f, .09f); ps.scale(.02f, -.02f, .02f); for (int q = 0; q < 2; q++) { f.drawInBatch(s, -f.width(s) / 2f, 0, g, false, ps.last().pose(), b, Font.DisplayMode.NORMAL, q == 0 ? 0xB0000000 : 0, LightTexture.FULL_BRIGHT); if (b instanceof MultiBufferSource.BufferSource z) z.endBatch(); ps.translate(0, 0, 1); }   // le fond, puis le texte devant
            ps.popPose(); }
    }
    /** Le même tourbillon qu'un ovale, étiré jusqu'aux coins : la distance au milieu se mesure au bord du rectangle. */
    private static void point(VertexConsumer v, PoseStack.Pose m, float x, float y, float a, float h, float t, int[] c, float vif) {
        float r = Math.max(Math.abs(x), Math.abs(y)), w = (float) Mth.atan2(y * h, x * a), o = .5f + .5f * Mth.sin(w * 3 + r * 9 - t * 2.4f), n = .5f + .5f * Mth.sin(w * 5 - r * 14 + t * 1.7f), f = Mth.clamp(o * n * 1.3f * (.35f + r) + r * r * r * .7f, 0, 1) * Math.min(1, r * 6);
        int z = f < .6f ? melange(c[0], c[1], f / .6f) : melange(c[1], c[2], (f - .6f) / .4f); v.addVertex(m, x * a, y * h, 0).setColor((int) ((z >> 16 & 255) * vif), (int) ((z >> 8 & 255) * vif), (int) ((z & 255) * vif), (int) (235 - 60 * (1 - r)));
    }
    private static int melange(int a, int b, float f) { int o = 0; for (int i = 0; i < 24; i += 8) o |= (int) Mth.lerp(f, a >> i & 255, b >> i & 255) << i; return o; }

    // --- l'écho ------------------------------------------------------------------------------------------------------------------
    /** Un cercle au sol et un rai de lumière qui monte : on le voit de loin. */
    static final class EchoVue extends EntityRenderer<Echo> {
        EchoVue(EntityRendererProvider.Context c) { super(c); shadowRadius = 0; }
        @Override public ResourceLocation getTextureLocation(Echo e) { return InventoryMenu.BLOCK_ATLAS; }
        @Override protected boolean shouldShowName(Echo e) { return entityRenderDispatcher.distanceToSqr(e) < 36; }
        @Override public void render(Echo e, float yaw, float p, PoseStack ps, MultiBufferSource b, int l) {
            float t = (e.tickCount + p) / 20, s = 1 + .08f * Mth.sin(t * 2); VertexConsumer v = b.getBuffer(RenderType.lightning()); var m = ps.last(); int S = 32; float[][] r = {{0, .30f}, {.62f, .45f}, {.78f, .95f}, {1.05f, 0}};
            for (int i = 0; i < S; i++) for (int q = 0; q < 3; q++) for (int f = 0; f < 2; f++) { int x = f == 0 ? i : i + 1, y = f == 0 ? i + 1 : i; sol(v, m, r[q], x, S, s); sol(v, m, r[q + 1], x, S, s); sol(v, m, r[q + 1], y, S, s); sol(v, m, r[q], y, S, s); }
            float H = 64, L = .11f; for (int i = 0; i < 4; i++) { float x = (float) Math.cos(i * Math.PI / 4 + t * .3f) * L, z = (float) Math.sin(i * Math.PI / 4 + t * .3f) * L; for (int f = -1; f <= 1; f += 2) { for (int q = 0; q < 2; q++) { float y0 = q == 0 ? .02f : 3.6f, y1 = q == 0 ? 3.6f : H, a0 = q == 0 ? .06f : .75f, a1 = q == 0 ? .75f : 0; coin(v, m, -x * f, y0, -z * f, a0); coin(v, m, x * f, y0, z * f, a0); coin(v, m, x * f, y1, z * f, a1); coin(v, m, -x * f, y1, -z * f, a1); } } }
            Vec3 d = entityRenderDispatcher.camera.getPosition().subtract(e.position()).multiply(1, 0, 1).normalize().scale(.4); ps.translate(d.x, 0, d.z);   // son nom, devant le rai
            super.render(e, yaw, p, ps, b, LightTexture.FULL_BRIGHT);
        }
        private static void sol(VertexConsumer v, PoseStack.Pose m, float[] r, int i, int S, float s) { float w = (i % S) * Mth.TWO_PI / S; coin(v, m, Mth.cos(w) * r[0] * s, .03f, Mth.sin(w) * r[0] * s, r[1]); }
        private static void coin(VertexConsumer v, PoseStack.Pose m, float x, float y, float z, float a) { v.addVertex(m, x, y, z).setColor(224, 166, 58, (int) (a * 255)); }
    }
    private static Vec3 ou; private static long recu;
    public static void echo(Reseau.EchoVu v) { ou = new Vec3(v.x(), v.y(), v.z()); recu = Util.getMillis(); }
    /** Une petite flèche vers lui, tant qu'on n'y est pas. */
    static void fleche(GuiGraphics g) {
        Minecraft mc = Minecraft.getInstance(); if (ou == null || mc.player == null || mc.options.hideGui || Util.getMillis() - recu > 5000) return; double x = ou.x - mc.player.getX(), z = ou.z - mc.player.getZ(), d = Math.sqrt(x * x + z * z); if (d < 5) return;
        float a = (float) (Math.toDegrees(Math.atan2(-x, z)) - mc.player.getYRot()); String s = "Retour · " + (d < 1000 ? (int) d + " m" : String.format(Locale.FRENCH, "%.1f km", d / 1000)); int cx = g.guiWidth() / 2, y = 26;
        g.pose().pushPose(); g.pose().translate(cx, y, 0); g.pose().mulPose(Axis.ZP.rotationDegrees(a)); g.pose().scale(1.6f, 1.6f, 1); g.drawString(mc.font, "▲", -mc.font.width("▲") / 2, -4, 0xFFE0A63A, true); g.pose().popPose(); g.drawString(mc.font, s, cx - mc.font.width(s) / 2, y + 12, 0xFFFFF3D0, true);
    }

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
