package nexus.client;

import com.mojang.blaze3d.vertex.*;
import com.mojang.math.Axis;
import java.util.List;
import net.minecraft.client.*;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.blockentity.*;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.*;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.*;
import net.minecraft.world.phys.*;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.*;
import net.neoforged.fml.common.*;
import net.neoforged.neoforge.client.event.*;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;
import nexus.*;

@Mod(value = "nexus", dist = Dist.CLIENT)
public class NexusClient {
    static final List<String> DECORS = List.of("vaisseau", "cubion", "cubion_tuyau");
    public NexusClient(IEventBus bus) {
        bus.addListener((ModelEvent.RegisterAdditional e) -> {
            for (var b : Catalogue.BIONS.values()) if (b.surGrille()) { e.register(CadreModele.lieu(b.id())); e.register(CadreModele.lieu(b.id() + "_on")); }
            for (String d : DECORS) e.register(CadreModele.lieu(d));
        });
        bus.addListener((ModelEvent.ModifyBakingResult e) -> e.getModels().replaceAll((k, m) -> k.id().equals(Registre.id("cadre")) && !k.variant().equals("inventory") ? new CadreModele(m) : m));
        bus.addListener((ModelEvent.BakingCompleted e) -> CadreModele.recharger(e.getModels()));
        bus.addListener((EntityRenderersEvent.RegisterRenderers e) -> {
            e.registerEntityRenderer(Registre.VAISSEAU.get(), VaisseauVu::new);
            e.registerEntityRenderer(Registre.CUBION_TUYAU.get(), CubionVu::new);
            e.registerBlockEntityRenderer(Registre.ETAL_BE.get(), c -> new EtalVu(c.getItemRenderer()));
        });
        NeoForge.EVENT_BUS.addListener(NexusClient::fantome);
        NeoForge.EVENT_BUS.addListener(NexusClient::molette);
    }

    /** Molette + accroupi, un bion en main : on choisit le côté qu'il regarde. */
    private static void molette(InputEvent.MouseScrollingEvent e) {
        LocalPlayer j = Minecraft.getInstance().player;
        if (j == null || !j.isShiftKeyDown() || !(j.getMainHandItem().getItem() instanceof BionItem b) || !b.bion().surGrille() || b.bion().face()) return;
        int c = Math.floorMod(BionItem.regard(j.getMainHandItem(), j).get3DDataValue() + (e.getScrollDeltaY() > 0 ? 1 : -1), 6);
        j.getMainHandItem().set(Registre.COTE.get(), c);
        PacketDistributor.sendToServer(new Reseau.Tourner(c));
        e.setCanceled(true);
    }

    /** Le fantôme : le bion transparent là où il se poserait, cadre vert si ça passe, rouge sinon. */
    private static void fantome(RenderLevelStageEvent e) {
        if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || !(mc.hitResult instanceof BlockHitResult h) || h.getType() != HitResult.Type.BLOCK) return;
        ItemStack s = mc.player.getMainHandItem();
        if (!(s.getItem() instanceof BionItem b) || !b.bion().surGrille()) return;
        Grille.Cible t = Grille.viser(mc.level, h, b.id, BionItem.regard(s, mc.player));
        PoseStack ps = e.getPoseStack();
        Vec3 o = Vec3.atLowerCornerOf(t.pos()).subtract(e.getCamera().getPosition());
        ps.pushPose(); ps.translate(o.x, o.y, o.z);
        var buf = mc.renderBuffers().bufferSource();
        float r = t.ok() ? 0.35f : 1, g = t.ok() ? 1 : 0.3f, bl = t.ok() ? 0.6f : 0.3f;
        VertexConsumer v = buf.getBuffer(RenderType.entityTranslucentCull(InventoryMenu.BLOCK_ATLAS));
        for (BakedQuad q : CadreModele.quads(t.pose(), false)) v.putBulkData(ps.last(), q, (1 + r) / 2, (1 + g) / 2, (1 + bl) / 2, 0.6f, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
        buf.endBatch(RenderType.entityTranslucentCull(InventoryMenu.BLOCK_ATLAS));
        VertexConsumer tr = buf.getBuffer(RenderType.lines());
        LevelRenderer.renderLineBox(ps, tr, t.pose().boite().inflate(0.002), r, g, bl, 1);
        // la grille de 16 mm, sur le côté visé seulement
        grille(ps, tr, t.pose(), h.getDirection());
        buf.endBatch(RenderType.lines());
        ps.popPose();
    }
    private static void grille(PoseStack ps, VertexConsumer v, Pose p, Direction n) {
        AABB b = p.boite();
        boolean plus = n.getAxisDirection() == Direction.AxisDirection.POSITIVE;
        double plan = plus ? b.min(n.getAxis()) + 0.003 : b.max(n.getAxis()) - 0.003;
        for (int i = 0; i <= 8; i++) for (int sens = 0; sens < 2; sens++) {
            double k = i / 8.0;
            double[] a = sens == 0 ? new double[]{k, 0} : new double[]{0, k}, z = sens == 0 ? new double[]{k, 1} : new double[]{1, k};
            Vec3 x = surPlan(n.getAxis(), plan, a), y = surPlan(n.getAxis(), plan, z), d = y.subtract(x).normalize();
            var m = ps.last();
            v.addVertex(m, (float) x.x, (float) x.y, (float) x.z).setColor(1, 1, 1, i % 8 == 0 ? 0.35f : 0.12f).setNormal(m, (float) d.x, (float) d.y, (float) d.z);
            v.addVertex(m, (float) y.x, (float) y.y, (float) y.z).setColor(1, 1, 1, i % 8 == 0 ? 0.35f : 0.12f).setNormal(m, (float) d.x, (float) d.y, (float) d.z);
        }
    }
    private static Vec3 surPlan(Direction.Axis a, double p, double[] uv) { return switch (a) { case X -> new Vec3(p, uv[0], uv[1]); case Y -> new Vec3(uv[0], p, uv[1]); case Z -> new Vec3(uv[0], uv[1], p); }; }

    static void dessiner(String modele, PoseStack ps, MultiBufferSource buf, int lumiere) {
        VertexConsumer v = buf.getBuffer(RenderType.cutout());
        for (BakedQuad q : CadreModele.bruts(modele)) {
            float o = q.isShade() ? switch (q.getDirection()) { case DOWN -> 0.5f; case UP -> 1f; case NORTH, SOUTH -> 0.8f; default -> 0.65f; } : 1;
            v.putBulkData(ps.last(), q, o, o, o, 1, q.isShade() ? lumiere : LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
        }
    }
    static class VaisseauVu extends EntityRenderer<Vaisseau> {
        VaisseauVu(EntityRendererProvider.Context c) { super(c); shadowRadius = 1.5f; }
        @Override public ResourceLocation getTextureLocation(Vaisseau v) { return InventoryMenu.BLOCK_ATLAS; }
        @Override public boolean shouldRender(Vaisseau v, Frustum f, double x, double y, double z) { return v.shouldRender(x, y, z); }
        @Override public void render(Vaisseau v, float yaw, float p, PoseStack ps, MultiBufferSource b, int l) {
            ps.pushPose();
            ps.translate(0, v.hauteurVue(p) - Mth.lerp(p, v.yOld, v.getY()), 0);
            ps.mulPose(Axis.YP.rotationDegrees(v.age(p) * 1.5f));
            ps.scale(3, 3, 3); ps.translate(-.5, -.25, -.5);
            dessiner("vaisseau", ps, b, l);
            ps.popPose();
        }
    }
    static class CubionVu extends EntityRenderer<CubionTuyau> {
        CubionVu(EntityRendererProvider.Context c) { super(c); shadowRadius = 0.5f; }
        @Override public ResourceLocation getTextureLocation(CubionTuyau v) { return InventoryMenu.BLOCK_ATLAS; }
        @Override public void render(CubionTuyau v, float yaw, float p, PoseStack ps, MultiBufferSource b, int l) {
            ps.pushPose(); ps.translate(-.5, -.01, -.5); dessiner("cubion_tuyau", ps, b, l); ps.popPose();
        }
    }
    /** L'article de l'étal tourne en vitrine, vu à moins de 24 blocs. */
    record EtalVu(net.minecraft.client.renderer.entity.ItemRenderer objets) implements BlockEntityRenderer<EtalBE> {
        @Override public void render(EtalBE e, float p, PoseStack ps, MultiBufferSource b, int l, int o) {
            if (e.article().isEmpty() || e.getLevel() == null) return;
            ps.pushPose(); ps.translate(.5, 1.0 + Math.sin((e.getLevel().getGameTime() % 126 + p) / 20) * .04, .5);
            ps.mulPose(Axis.YP.rotationDegrees((e.getLevel().getGameTime() % 360 + p) * 2)); ps.scale(.9f, .9f, .9f);
            objets.renderStatic(e.article(), ItemDisplayContext.FIXED, LevelRenderer.getLightColor(e.getLevel(), e.getBlockPos().above()), OverlayTexture.NO_OVERLAY, ps, b, e.getLevel(), 0);
            ps.popPose();
        }
        @Override public int getViewDistance() { return 24; }
    }
}
