package nexus.client;

import com.mojang.blaze3d.vertex.*;
import com.mojang.math.Axis;
import net.minecraft.client.model.geom.*;
import net.minecraft.client.model.geom.builders.*;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.entity.*;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import nexus.*;

/** Le corps de Tic en Minecraft : une bête en blocs, et sur son ventre son vrai cadran, à l'heure (Tic). C'est à lui qu'on le reconnaît. L'allure d'un pas est ici ; quand il en fait un, c'est lui. */
final class PromeneurVu extends EntityRenderer<Promeneur> {
    static final ModelLayerLocation COUCHE = new ModelLayerLocation(Registre.id("promeneur"), "main"); private static final ResourceLocation IMAGE = Registre.id("textures/entity/promeneur.png");
    private final ModelPart corps, pd, pg, bd, bg;
    PromeneurVu(EntityRendererProvider.Context c) { super(c); shadowRadius = .24f; ModelPart r = c.bakeLayer(COUCHE); corps = r.getChild("corps"); pd = r.getChild("pd"); pg = r.getChild("pg"); bd = corps.getChild("bd"); bg = corps.getChild("bg"); }
    /** En points de Minecraft (1/16 de bloc), y vers le bas, le sol à 24. */
    static LayerDefinition forme() {
        MeshDefinition m = new MeshDefinition(); PartDefinition r = m.getRoot(), c = r.addOrReplaceChild("corps", CubeListBuilder.create().texOffs(0, 0).addBox(-4, -7, -3, 8, 7, 6), PartPose.offset(0, 21, 0));
        for (int s = -1; s <= 1; s += 2) { r.addOrReplaceChild(s < 0 ? "pd" : "pg", CubeListBuilder.create().texOffs(0, 13).addBox(-1, 0, -1.5f, 2, 3, 3), PartPose.offset(s * 2, 21, 0)); c.addOrReplaceChild(s < 0 ? "bd" : "bg", CubeListBuilder.create().texOffs(12, 13).addBox(s < 0 ? -1 : 0, 0, -1, 1, 4, 2), PartPose.offset(s * 4, -4.5f, 0)); c.addOrReplaceChild(s < 0 ? "od" : "og", CubeListBuilder.create().texOffs(28, 0).addBox(-1, -2, -1, 2, 2, 2), PartPose.offset(s * 2, -7, 0)); }
        return LayerDefinition.create(m, 64, 32);
    }
    @Override public ResourceLocation getTextureLocation(Promeneur c) { return IMAGE; }
    @Override public void render(Promeneur c, float yaw, float p, PoseStack ps, MultiBufferSource b, int l) {
        float t = c.tickCount + p, e = Mth.lerp(p, c.elanAvant, c.elan), w = Mth.lerp(p, c.pasAvant, c.pas), a = Mth.sin(w * 1.6f) * e; boolean air = !c.onGround() && Math.abs(c.getY() - c.yo) > .02; pd.xRot = air ? .5f : a; pg.xRot = air ? -.4f : -a; bd.xRot = -a * .8f; bg.xRot = a * .8f; bd.zRot = air ? .9f : .08f; bg.zRot = -bd.zRot; corps.zRot = a * .07f; corps.y = 21 + Mth.sin(t * .09f) * .12f - Math.abs(a) * .3f;
        ps.pushPose(); ps.mulPose(Axis.YP.rotationDegrees(180 - Mth.rotLerp(p, c.yRotO, c.getYRot()))); ps.scale(-1, -1, 1); ps.translate(0, -1.5f, 0); VertexConsumer v = b.getBuffer(RenderType.entityCutoutNoCull(IMAGE)); for (ModelPart q : new ModelPart[]{corps, pd, pg}) q.render(ps, v, l, OverlayTexture.NO_OVERLAY);
        corps.translateAndRotate(ps); ps.translate(0, -3.5f / 16, -3 / 16f - .002f); float k = 3 / 16f / 21; ps.scale(k, k, -k); double loin = entityRenderDispatcher.distanceToSqr(c); if (loin < 48 * 48) Tic.visage(ps, b, c.getId(), clarte(l), .12f + (float) Math.sqrt(loin) * .06f); ps.popPose(); super.render(c, yaw, p, ps, b, l);
    }
    private static float clarte(int l) { var m = net.minecraft.client.Minecraft.getInstance().level; float s = LightTexture.sky(l) * (m == null ? 1 : m.getSkyDarken(1)), n = Math.max(LightTexture.block(l), s) / 15; return .2f + .8f * n; }
}
