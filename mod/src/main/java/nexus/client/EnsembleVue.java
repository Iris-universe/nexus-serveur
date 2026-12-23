package nexus.client;

import com.mojang.blaze3d.vertex.*;
import com.mojang.math.Transformation;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.block.model.*;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.*;
import net.minecraft.util.*;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.client.event.*;
import net.neoforged.neoforge.client.model.*;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.network.PacketDistributor;
import nexus.*;
import org.joml.Matrix4f;

/** Un ensemble à l'écran : dans la main, au magasin, et en fantôme là où il se poserait. */
public final class EnsembleVue {
    private static final Map<CustomData, BakedModel> VUS = new ConcurrentHashMap<>();
    static void vider() { VUS.clear(); fantome = null; }
    /** Le serveur a dit quels ensembles il propose. */
    public static void recus() { vider(); onglet(); if (net.neoforged.fml.ModList.get().isLoaded("jei")) Jei.recus(); }
    /** L'onglet créatif et sa recherche sont faits à l'entrée dans le monde, avant d'avoir reçu l'univers : on refait le nôtre. */
    private static void onglet() {
        Minecraft mc = Minecraft.getInstance(); var tout = net.minecraft.world.item.CreativeModeTabs.searchTab(); if (mc.level == null || mc.player == null || Registre.onglet().getDisplayItems().isEmpty()) return;
        boolean chef = mc.player.canUseGameMasterBlocks() && mc.options.operatorItemsTab().get(); refaire(Registre.onglet(), chef); if (tout.getDisplayItems().isEmpty()) return; var p = refaire(tout, chef);
        var l = List.copyOf(tout.getDisplayItems()); var c = mc.getConnection().searchTrees(); c.updateCreativeTooltips(p.holders(), l); c.updateCreativeTags(l);
    }
    /** Deux fois : ModernFix ne refait rien quand les réglages demandés sont ceux d'avant. */
    private static net.minecraft.world.item.CreativeModeTab.ItemDisplayParameters refaire(net.minecraft.world.item.CreativeModeTab t, boolean chef) {
        var l = Minecraft.getInstance().level; net.minecraft.world.item.CreativeModeTab.ItemDisplayParameters p = null; for (boolean c : new boolean[]{!chef, chef}) t.buildContents(p = new net.minecraft.world.item.CreativeModeTab.ItemDisplayParameters(l.enabledFeatures(), c, l.registryAccess())); return p;
    }

    /** Toutes ses pièces, un bloc = 1, depuis son coin. */
    static List<BakedQuad> quads(Ensemble e) {
        List<BakedQuad> l = new ArrayList<>(); Set<BlockPos> tuyaux = new HashSet<>(); for (var b : e.blocs()) if (b.genre().equals(Ensemble.TUYAU)) tuyaux.add(b.ou());
        for (var b : e.blocs()) {
            List<BakedQuad> q = new ArrayList<>();
            if (b.genre().equals(Ensemble.TUYAU)) { int m = 0; for (Direction d : Direction.values()) if (tuyaux.contains(b.ou().relative(d))) m |= 1 << d.get3DDataValue(); q.addAll(TuyauModele.faire(m | (b.coupes() & m) << 6)); }
            else if (b.genre().equals(Ensemble.ANNEAU)) { var s = Registre.ANNEAU.get().defaultBlockState(); BakedModel m = Minecraft.getInstance().getBlockRenderer().getBlockModel(s); RandomSource r = RandomSource.create(1); for (Direction d : Direction.values()) q.addAll(m.getQuads(s, d, r, ModelData.EMPTY, null)); q.addAll(m.getQuads(s, null, r, ModelData.EMPTY, null)); }
            else pieces(q, b.poses()); deplacer(l, q, b.ou());
        }
        for (var r : e.roulants()) { Pose f = new Pose(Ensemble.FRAME, 28, 28, 28, Rot.de(r.vers())); net.minecraft.nbt.CompoundTag t = new net.minecraft.nbt.CompoundTag(); net.minecraft.nbt.ListTag d = new net.minecraft.nbt.ListTag(); for (Posee p : r.poses()) d.add(p.ecrire()); t.put("dedans", d); List<BakedQuad> q = new ArrayList<>(); pieces(q, Paquet.ouvrir(f, CustomData.of(t))); deplacer(l, q, r.ou()); }
        return l;
    }
    private static void pieces(List<BakedQuad> q, List<Posee> l) { for (Posee p : l) q.addAll(CadreModele.quads(p.pose, false, p.pose.bion().plaque() && !p.pose.montee() && l.stream().noneMatch(x -> x.pose.contient(p.pose)), Pose.N, CadreModele.teinte(p.reglage))); }
    private static void deplacer(List<BakedQuad> l, List<BakedQuad> q, BlockPos o) { if (o.equals(BlockPos.ZERO)) { l.addAll(q); return; } var t = QuadTransformers.applying(new Transformation(new Matrix4f().translate(o.getX(), o.getY(), o.getZ()))); for (BakedQuad x : q) l.add(t.process(x)); }
    /** La boîte de ce qu'on voit, en blocs. */
    private static AABB boite(Ensemble e) {
        AABB a = null; for (var b : e.blocs()) { List<AABB> l = b.genre().isEmpty() ? b.poses().stream().map(p -> p.pose.boite()).toList() : List.of(b.genre().equals(Ensemble.TUYAU) ? new AABB(.4, .4, .4, .6, .6, .6) : new AABB(0, 0, 0, 1, 1, 1)); for (AABB x : l) { x = x.move(b.ou()); a = a == null ? x : a.minmax(x); } } for (var r : e.roulants()) { AABB x = new AABB(.42, .42, .42, .58, .58, .58).move(r.ou()); a = a == null ? x : a.minmax(x); } return a;
    }
    /** Ramené à la taille d'un objet, son milieu à 0,5. */
    private static BakedModel cuire(BakedModel base, Ensemble e) {
        AABB b = boite(e); Vec3 c = b.getCenter(); float k = (float) (.74 / Math.max(b.getYsize(), Math.max(b.getXsize(), b.getZsize()))); var t = QuadTransformers.applying(new Transformation(new Matrix4f().translate(.5f, .5f, .5f).scale(k).translate((float) -c.x, (float) -c.y, (float) -c.z)));
        var f = new Boites.Forme(base, quads(e).stream().map(t::process).toList(), false); double large = (b.getXsize() + b.getZsize()) * k * .7071, haut = b.getYsize() * k * .866 + large / 2; f.gui = (float) (.98 / Math.max(large, haut)); return f;
    }
    static final class EnMain extends BakedModelWrapper<BakedModel> {
        EnMain(BakedModel b) { super(b); }
        @Override public ItemOverrides getOverrides() { return new ItemOverrides() { @Override public BakedModel resolve(BakedModel m, ItemStack s, ClientLevel l, LivingEntity x, int g) {
            CustomData d = Paquet.de(s); BakedModel v = VUS.get(d); if (v != null) return v; Ensemble e = Ensemble.de(s); if (e == null) return m; if (VUS.size() > 128) VUS.clear(); v = cuire(originalModel, e); VUS.put(d, v); return v; } }; }
    }

    // --- le fantôme ----------------------------------------------------------------------------------------------------------------------------
    private record Pret(CustomData d, Direction devant, List<BakedQuad> quads) {} private static Pret fantome;
    private static Ensemble.Cible cible() {
        Minecraft mc = Minecraft.getInstance(); if (mc.player == null || mc.level == null || !mc.player.mayBuild() || !(mc.hitResult instanceof BlockHitResult h) || h.getType() != HitResult.Type.BLOCK) return null; ItemStack s = mc.player.getMainHandItem(); return s.is(Registre.ENSEMBLE.get()) ? Ensemble.viser(mc.level, mc.player, s, h) : null;
    }
    /** La vraie forme, verte si tout passe ; rouge sinon, avec les blocs qui gênent. Une flèche au sol montre le devant. */
    static void dessin(RenderLevelStageEvent e) {
        if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) return; Ensemble.Cible t = cible(); if (t == null) return; Minecraft mc = Minecraft.getInstance(); CustomData d = Paquet.de(mc.player.getMainHandItem());
        if (fantome == null || fantome.devant != t.devant() || !fantome.d.equals(d)) fantome = new Pret(d, t.devant(), quads(t.e())); float r = t.ok() ? .35f : 1, g = t.ok() ? 1 : .3f, b = t.ok() ? .6f : .3f;
        PoseStack ps = e.getPoseStack(); Vec3 o = Vec3.atLowerCornerOf(t.coin()).subtract(e.getCamera().getPosition()); ps.pushPose(); ps.translate(o.x, o.y, o.z); var buf = mc.renderBuffers().bufferSource(); var type = RenderType.entityTranslucentCull(InventoryMenu.BLOCK_ATLAS); VertexConsumer v = buf.getBuffer(type);
        for (BakedQuad q : fantome.quads) v.putBulkData(ps.last(), q, (1 + r) / 2, (1 + g) / 2, (1 + b) / 2, .7f, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY); buf.endBatch(type);
        VertexConsumer l = buf.getBuffer(RenderType.lines()); AABB a = boite(t.e()); LevelRenderer.renderLineBox(ps, l, a.inflate(.002), r, g, b, 1); for (BlockPos p : t.genes()) LevelRenderer.renderLineBox(ps, l, new AABB(p.subtract(t.coin())).inflate(.004), 1, .2f, .2f, 1);
        Vec3 n = Vec3.atLowerCornerOf(t.devant().getNormal()), c = new Vec3(a.getCenter().x, a.minY + .01, a.getCenter().z).add(n.x * (a.getXsize() / 2 + .05), 0, n.z * (a.getZsize() / 2 + .05)), w = new Vec3(-n.z, 0, n.x).scale(.09), q = c.add(n.scale(.16)); trait(ps, l, c.add(w), q, r, g, b); trait(ps, l, c.subtract(w), q, r, g, b); trait(ps, l, c.add(w), c.subtract(w), r, g, b);
        buf.endBatch(RenderType.lines()); ps.popPose();
    }
    private static void trait(PoseStack ps, VertexConsumer l, Vec3 a, Vec3 b, float r, float g, float bl) { Vec3 d = b.subtract(a).normalize(); for (Vec3 p : new Vec3[]{a, b}) l.addVertex(ps.last(), p.toVector3f()).setColor(r, g, bl, 1).setNormal(ps.last(), (float) d.x, (float) d.y, (float) d.z); }
    /** Accroupi + molette : un quart de tour. */
    static void molette(InputEvent.MouseScrollingEvent e) {
        LocalPlayer j = Minecraft.getInstance().player; if (j == null || Minecraft.getInstance().screen != null || !j.isShiftKeyDown() || !j.getMainHandItem().is(Registre.ENSEMBLE.get())) return; ItemStack s = j.getMainHandItem(); int r = Grille.tour(s) + (e.getScrollDeltaY() > 0 ? 1 : 3) & 3;
        if (r == 0) s.remove(Registre.ROT.get()); else s.set(Registre.ROT.get(), r); PacketDistributor.sendToServer(new Reseau.Tourner(r)); e.setCanceled(true);
    }
    private EnsembleVue() {}
}
