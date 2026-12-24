package nexus.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.vertex.*;
import com.mojang.math.Axis;
import java.util.*;
import net.minecraft.client.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.*;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.entity.*;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.EntityTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.*;
import nexus.Pose;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.*;
import net.minecraft.world.phys.*;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.*;
import net.neoforged.neoforge.network.PacketDistributor;
import nexus.*;
import nexus.Tenue.Genre;

/** La tenue vue par le jeu du joueur : sur les corps, sur la visière, et son écran. Tout ce qu'elle décide vient du serveur (Tenue). */
public final class Tenues {
    static final KeyMapping TOUCHE = new KeyMapping("key.nexus.tenue", InputConstants.KEY_B, "key.categories.nexus");
    private static Tenue.Etat moi = Tenue.Etat.RIEN; private static final Map<Integer, Tenue.Vu> VUS = new HashMap<>(); private static final Map<Integer, BlockPos> LAMPES = new HashMap<>();
    public static void etat(Tenue.Etat e) { moi = e; }
    public static void vu(Tenue.Vu v) { VUS.put(v.qui(), v); }
    public static void liste(Tenue.Liste l) { if (Minecraft.getInstance().screen instanceof Ecran e) e.l = l.l(); }
    static void quitter() { moi = Tenue.Etat.RIEN; VUS.clear(); LAMPES.clear(); CUITES.clear(); CHAUDS.clear(); }
    static void brancher(IEventBus bus, IEventBus jeu) {
        bus.addListener((EntityRenderersEvent.AddLayers e) -> { for (var s : e.getSkins()) if (e.getSkin(s) instanceof PlayerRenderer r) r.addLayer(new Calque<>(r)); if (e.getRenderer(EntityType.ARMOR_STAND) instanceof ArmorStandRenderer r) r.addLayer(new Calque<>(r)); });
        jeu.addListener((RenderPlayerEvent.Pre e) -> { PlayerModel<AbstractClientPlayer> m = e.getRenderer().getModel(); var j = e.getEntity(); if (Tenue.place(j.getItemBySlot(EquipmentSlot.HEAD)) == 0) m.hat.visible = false; if (Tenue.place(j.getItemBySlot(EquipmentSlot.CHEST)) == 1) m.jacket.visible = m.leftSleeve.visible = m.rightSleeve.visible = false; if (Tenue.place(j.getItemBySlot(EquipmentSlot.LEGS)) == 2) m.leftPants.visible = m.rightPants.visible = false; });
        jeu.addListener(Tenues::tour);
    }

    // --- sur le corps ----------------------------------------------------------------------------------------------------------------------------------
    private static final int TETE = 0, CORPS = 1, BRAS_D = 2, BRAS_G = 3, JAMBE_D = 4, JAMBE_G = 5;
    /** Ce qu'on dessine d'un vêtement, rangé par membre. Refait seulement quand il change. */
    private record Cuite(CustomData d, String id, long vifs, List<List<BakedQuad>> parts) {}
    private static final Map<Long, Cuite> CUITES = new HashMap<>();
    /** Le membre qui porte ce point du vêtement, en mm. La ceinture tient au corps. */
    private static int membre(int place, double x, double y) { return place == 0 ? TETE : place == 1 ? x < 268 ? BRAS_G : x > 756 ? BRAS_D : CORPS : y > 512 ? CORPS : x < 336 ? JAMBE_G : JAMBE_D; }
    private static Cuite cuire(int qui, int place, ItemStack s) {
        CustomData d = Paquet.de(s); String id = ((BionItem) s.getItem()).id(s); long v = VUS.get(qui) instanceof Tenue.Vu x ? x.vifs()[place] : 0, cle = (long) qui << 2 | place; Cuite c = CUITES.get(cle); if (c != null && c.d == d && c.vifs == v && c.id.equals(id)) return c;
        List<List<BakedQuad>> l = new ArrayList<>(); for (int i = 0; i < 6; i++) l.add(new ArrayList<>()); Pose soi = new Pose(id, 0, 0, 0, Rot.de(net.minecraft.core.Direction.NORTH)); List<BakedQuad> brut = CadreModele.quads(soi, false, false, Pose.N, CadreModele.teinte(d.copyTag().getCompound("r")));
        for (BakedQuad q : brut) { double x = 0, y = 0; for (int i = 0; i < 4; i++) { x += Float.intBitsToFloat(q.getVertices()[i * 8]) * 256; y += Float.intBitsToFloat(q.getVertices()[i * 8 + 1]) * 256; } l.get(membre(place, x, y)).add(q); }
        var t = d.copyTag().getList("dedans", 10); for (int k = 0; k < t.size(); k++) { Posee p = Posee.de(t.getCompound(k)); if (p == null || p.pose.bion() == null) continue; Vec3 m = p.pose.boite().getCenter(); boolean on = k < 64 && (v >> k & 1) != 0; l.get(membre(place, m.x * 1024, m.y * 1024)).addAll(CadreModele.quads(p.pose, on, false, Pose.N, CadreModele.teinte(p.reglage))); }
        c = new Cuite(d, id, v, l); if (CUITES.size() > 256) CUITES.clear(); if (!brut.isEmpty()) CUITES.put(cle, c); return c;
    }
    /** Un bloc de 1024 mm fait 16 pixels de haut au sol ; le corps d'un joueur, 960 mm pour 16 pixels de son modèle. */
    private static final float E = 1024 / 960f;
    static final class Calque<T extends LivingEntity, M extends HumanoidModel<T>> extends RenderLayer<T, M> {
        Calque(RenderLayerParent<T, M> r) { super(r); }
        @Override public void render(PoseStack ps, MultiBufferSource b, int lum, T e, float a, float c, float partiel, float d, float f, float g) {
            if (e.isInvisible()) return; M m = getParentModel();
            for (int i = 0; i < 3; i++) {
                ItemStack s = e.getItemBySlot(Tenue.place(i)); if (Tenue.place(s) != i) continue; Cuite q = cuire(e.getId(), i, s); VertexConsumer v = b.getBuffer(RenderType.entityCutoutNoCull(InventoryMenu.BLOCK_ATLAS)); int[] t = Catalogue.bion(q.id).boiteMm();
                // le point du vêtement (mm) qui tombe à l'origine du modèle : le cou, au milieu
                double oy = i == 0 ? 0 : i == 1 ? 720 : 1360;
                for (int k = 0; k < 6; k++) {
                    if (q.parts.get(k).isEmpty()) continue; ModelPart p = k == TETE ? m.head : k == CORPS ? m.body : k == BRAS_D ? m.rightArm : k == BRAS_G ? m.leftArm : k == JAMBE_D ? m.rightLeg : m.leftLeg; float x = k == BRAS_D ? -5 : k == BRAS_G ? 5 : k == JAMBE_D ? -1.9f : k == JAMBE_G ? 1.9f : 0, y = k == BRAS_D || k == BRAS_G ? 2 : k >= JAMBE_D ? 12 : 0;
                    ps.pushPose(); p.translateAndRotate(ps); ps.translate(-x / 16, -y / 16, 0); ps.mulPose(Axis.ZP.rotationDegrees(180)); ps.scale(E, E, E); ps.translate(-t[0] / 2048.0, -oy / 1024, -t[2] / 2048.0);
                    for (BakedQuad o : q.parts.get(k)) v.putBulkData(ps.last(), o, 1, 1, 1, 1, lum, OverlayTexture.NO_OVERLAY, true); ps.popPose();
                }
            }
        }
    }

    // --- le temps : la lampe éclaire vraiment, la touche ouvre l'écran ------------------------------------------------------------------------------------------
    private static ClientLevel la; private static int age; private static boolean enAir, saut;
    private static void tour(ClientTickEvent.Post e) {
        Minecraft mc = Minecraft.getInstance(); if (mc.level != la) { la = mc.level; LAMPES.clear(); CHAUDS.clear(); VUS.keySet().removeIf(k -> la == null || la.getEntity(k) == null); } if (la == null || mc.player == null) return; age++;
        while (TOUCHE.consumeClick()) if (mc.screen == null) mc.setScreen(new Ecran());
        for (var v : VUS.values()) { Entity x = la.getEntity(v.qui()); BlockPos avant = LAMPES.get(v.qui()), ici = x == null || v.lumiere() == 0 ? null : lampe(x, avant); if (Objects.equals(avant, ici)) continue; if (ici != null) { la.setBlock(ici, Blocks.LIGHT.defaultBlockState().setValue(LightBlock.LEVEL, v.lumiere()), 20); LAMPES.put(v.qui(), ici); } else LAMPES.remove(v.qui()); if (avant != null && !LAMPES.containsValue(avant)) eteindre(avant); }
        if (age % 5 == 0) regarder(mc);
        // un deuxième appui sur saut, en l'air : ses propulseurs
        boolean s = mc.options.keyJump.isDown(); if (s && !saut && mc.screen == null && enAir && !mc.player.onGround() && moi.a(Genre.ELAN) && !mc.player.getAbilities().flying) PacketDistributor.sendToServer(new Tenue.Geste(2, 0, 0)); saut = s; enAir = !mc.player.onGround();   // au tour où il quitte le sol, ce n'est encore que son premier saut
    }
    /** Le bloc d'air où il porte sa lumière : à ses yeux, sinon à ses pieds. Seul ce jeu le voit. */
    private static BlockPos lampe(Entity x, BlockPos avant) { for (BlockPos p : List.of(BlockPos.containing(x.getEyePosition()), x.blockPosition())) if (la.isLoaded(p) && (la.getBlockState(p).isAir() || LAMPES.containsValue(p) && la.getBlockState(p).is(Blocks.LIGHT))) return p; return null; }
    private static void eteindre(BlockPos p) { if (la.isLoaded(p) && la.getBlockState(p).is(Blocks.LIGHT)) la.setBlock(p, Blocks.AIR.defaultBlockState(), 20); }

    // --- la visière --------------------------------------------------------------------------------------------------------------------------------------------
    private static final Set<Integer> CHAUDS = new HashSet<>();
    /** La caméra thermique voit la chaleur d'un corps, pas à travers un mur ; un mort-vivant est froid. */
    private static void regarder(Minecraft mc) { CHAUDS.clear(); if (!moi.a(Genre.VISIERE) || !moi.a(Genre.THERMIQUE)) return; for (LivingEntity x : la.getEntitiesOfClass(LivingEntity.class, mc.player.getBoundingBox().inflate(moi.thermique()), x -> x != mc.player && !x.isInvisible() && !x.getType().is(EntityTypeTags.UNDEAD) && !(x instanceof net.minecraft.world.entity.decoration.ArmorStand))) if (mc.player.hasLineOfSight(x)) CHAUDS.add(x.getId()); }
    /** Pour mixin/ChaleurMixin. */ public static boolean chaud(Entity e) { return !CHAUDS.isEmpty() && CHAUDS.contains(e.getId()); }
    private static final int FROID = 0xFF6FC3F0, ROUGE = 0xFFE65C5C;
    static void visiere(GuiGraphics g) {
        Minecraft mc = Minecraft.getInstance(); LocalPlayer j = mc.player; if (j == null || mc.options.hideGui || mc.getDebugOverlay().showDebugScreen()) return; if (moi.a(Genre.MONTRE)) montre(g, mc); if (!moi.a(Genre.VISIERE)) return; var f = mc.font; int y = 6, pct = moi.plein() == 0 ? 0 : (int) (100L * moi.joules() / moi.plein());
        g.fill(6, y, 32, y + 8, 0x90000000); g.fill(7, y + 1, 7 + 24 * pct / 100, y + 7, pct < 15 ? ROUGE : Ecrans.VERT); g.drawString(f, pct + " %", 36, y, pct < 15 ? ROUGE : Ecrans.CLAIR); y += 11;
        int t = moi.degres(), c = moi.confort() < 0 ? Ecrans.CLAIR : moi.confort() >= 80 ? Ecrans.VERT : t < 20 ? FROID : ROUGE; g.drawString(f, t + " °C", 6, y, c); y += 11;
        if (moi.a(Genre.LUMIERE)) { BlockPos p = j.blockPosition(); int l = LAMPES.containsKey(j.getId()) ? -1 : la.getBrightness(LightLayer.BLOCK, p), s = la.getMaxLocalRawBrightness(p); g.drawString(f, "Lumière " + s, 6, y, l == 0 && s < 8 ? ROUGE : Ecrans.CLAIR); y += 11; }
        if (moi.a(Genre.AIR)) { g.drawString(f, "Altitude " + Mth.floor(j.getY()) + " m", 6, y, Ecrans.CLAIR); y += 11; }
        if (moi.a(Genre.GPS)) g.drawString(f, la.dimensionType().hasSkyLight() && la.canSeeSky(j.blockPosition().above()) ? Mth.floor(j.getX()) + "  " + Mth.floor(j.getZ()) : "GPS : pas de ciel", 6, y, Ecrans.CLAIR);
        int m = g.guiWidth() / 2; if (moi.a(Genre.CAP)) { float cap = Mth.positiveModulo(j.getViewYRot(1) + 180, 360); g.fill(m - 62, 4, m + 62, 16, 0x60000000); for (int a = 0; a < 360; a += 15) { float d = Mth.wrapDegrees(a - cap); if (Math.abs(d) > 60) continue; int x = m + Math.round(d); if (a % 90 == 0) { String s = List.of("N", "E", "S", "O").get(a / 90); g.drawString(f, s, x - f.width(s) / 2, 6, a == 0 ? ROUGE : Ecrans.CLAIR); } else g.fill(x, 9, x + 1, 12, 0xA0FFFFFF); } g.fill(m, 16, m + 1, 19, Ecrans.VIF); }
        if (moi.a(Genre.DISTANCE)) { var h = j.pick(4, 1, false); if (h.getType() != HitResult.Type.MISS) g.drawString(f, Math.round(h.getLocation().distanceTo(j.getEyePosition()) * 100) + " cm", m + 8, g.guiHeight() / 2 + 6, Ecrans.CLAIR); }
        if (moi.a(Genre.RADAR)) radar(g, j, g.guiWidth() - 34, 34);
    }
    /** Au poignet : l'heure du monde et sa charge, au-dessus de la barre, du côté libre. */
    private static void montre(GuiGraphics g, Minecraft mc) { long h = (la.getDayTime() + 6000) % 24000; String s = String.format("%02d:%02d", h / 1000, h % 1000 * 60 / 1000); int x = g.guiWidth() / 2 - 91 - 40 - (mc.player.getOffhandItem().isEmpty() ? 0 : 29), y = g.guiHeight() - 21, p = moi.plein() == 0 ? 0 : (int) (100L * moi.joules() / moi.plein()); g.fill(x, y, x + 34, y + 19, 0xE012151F); g.renderOutline(x, y, 34, 19, 0xFF4A5268); g.drawString(mc.font, s, x + 17 - mc.font.width(s) / 2, y + 4, Ecrans.CLAIR); g.fill(x + 4, y + 14, x + 30, y + 16, Ecrans.TRAIT); g.fill(x + 4, y + 14, x + 4 + 26 * p / 100, y + 16, p < 15 ? ROUGE : Ecrans.VERT); }
    /** Ce qui bouge autour, même derrière un mur mince : lui au milieu, son regard vers le haut. */
    private static void radar(GuiGraphics g, LocalPlayer j, int x, int y) {
        int r = 26; g.fill(x - r, y - r, x + r, y + r, 0x70000000); g.renderOutline(x - r, y - r, 2 * r, 2 * r, 0x80E8ECF8); g.fill(x - 1, y - 1, x + 1, y + 1, Ecrans.VIF); double p = Math.max(1, moi.radar()), a = Math.toRadians(j.getViewYRot(1));
        for (LivingEntity e : la.getEntitiesOfClass(LivingEntity.class, j.getBoundingBox().inflate(p), e -> e != j && (e.position().distanceToSqr(e.xo, e.yo, e.zo) > 1e-5 || e.yBodyRot != e.yBodyRotO))) { double dx = e.getX() - j.getX(), dz = e.getZ() - j.getZ(); if (dx * dx + dz * dz > p * p) continue; int u = x - (int) Math.round((dx * Math.cos(a) + dz * Math.sin(a)) / p * (r - 3)), w = y - (int) Math.round((dz * Math.cos(a) - dx * Math.sin(a)) / p * (r - 3)); g.fill(u - 1, w - 1, u + 2, w + 2, e instanceof net.minecraft.world.entity.monster.Enemy ? ROUGE : Ecrans.CLAIR); }
    }

    // --- son écran -----------------------------------------------------------------------------------------------------------------------------------------------
    /** Tout ce qu'il porte, un bion par ligne : vert il marche, rouge il lui manque quelque chose. Un clic l'arrête ou le relance. */
    static final class Ecran extends Ecrans.Base {
        List<Tenue.Ligne> l = List.of(); private int haut0, t; private final Map<String, ItemStack> objets = new HashMap<>(); private static final int LIGNES = 11;
        Ecran() { super("Tenue", 262, 46 + 15 * LIGNES); demander(0, 0, 0); }
        private void demander(int quoi, int p, int n) { PacketDistributor.sendToServer(new Tenue.Geste(quoi, p, n)); }
        @Override public void tick() { if (++t % 10 == 0) demander(0, 0, 0); }
        @Override void dessin(GuiGraphics g, int mx, int my) {
            t(g, "Tenue", gx + 10, gy + 9, Ecrans.CLAIR); if (moi.porte()) droite(g, (moi.soleil() > 0 ? "+" + watts(moi.soleil()) + " W  " : "") + "−" + watts(moi.pris()) + " W   " + (moi.plein() == 0 ? "sans batterie" : energie(moi.joules()) + " sur " + energie(moi.plein())), gx + larg - 10, gy + 9, Ecrans.GRIS);
            if (l.isEmpty()) { String[] m = moi.porte() ? new String[]{"Rien dessus.", "Pose le vêtement, clipse tes bions dessus,", "reprends-le à main vide et enfile-le."} : new String[]{"Tu ne portes pas de vêtement à bions."}; for (int i = 0; i < m.length; i++) t(g, m[i], gx + 14, gy + 32 + 12 * i, Ecrans.GRIS); return; }
            haut0 = Mth.clamp(haut0, 0, Math.max(0, l.size() - LIGNES)); int y = gy + 25;
            for (int i = haut0; i < Math.min(l.size(), haut0 + LIGNES); i++, y += 15) {
                var x = l.get(i); boolean s = mx >= gx + 6 && mx < gx + larg - 6 && my >= y && my < y + 15; if (s) g.fill(gx + 6, y, gx + larg - 6, y + 15, Ecrans.SURVOL); g.fill(gx + 8, y + 5, gx + 12, y + 9, x.vif() ? Ecrans.VERT : x.veut() && !x.non().equals("En veille") ? ROUGE : 0xFF4A5470);
                var p = g.pose(); p.pushPose(); p.translate(gx + 16, y + 1, 0); p.scale(.8f, .8f, 1); g.renderItem(objets.computeIfAbsent(x.id(), Tenues::objet), 0, 0); p.popPose();
                String d = x.pct() >= 0 ? x.pct() + " %" : x.non(); serre(g, Catalogue.nom(x.id()), gx + 34, y + 4, larg - 50 - font.width(d), x.veut() ? Ecrans.CLAIR : Ecrans.GRIS); droite(g, d, gx + larg - 10, y + 4, x.pct() >= 0 && x.pct() < 15 ? ROUGE : Ecrans.GRIS); zones.add(new Zone(gx + 6, y, larg - 12, 15, () -> demander(1, x.place(), x.n())));
            }
            if (l.size() > LIGNES) droite(g, (haut0 + 1) + " à " + Math.min(l.size(), haut0 + LIGNES) + " sur " + l.size(), gx + larg - 10, gy + haut - 14, Ecrans.GRIS); t(g, "Un clic arrête ou relance", gx + 10, gy + haut - 14, Ecrans.GRIS);
        }
        @Override public boolean mouseScrolled(double x, double y, double dx, double dy) { haut0 -= (int) Math.signum(dy) * 2; return true; }
        @Override public boolean keyPressed(int k, int s, int m) { if (minecraft.options.keyInventory.matches(k, s) || TOUCHE.matches(k, s)) { onClose(); return true; } return super.keyPressed(k, s, m); }
    }
    private static ItemStack objet(String id) { return CadreBE.objet(id); }
    private static String watts(float w) { return w == Math.rint(w) ? "" + (int) w : String.format(Locale.FRENCH, "%.1f", w); }
    private static String energie(int j) { return Machines.energie(j); }
    private Tenues() {}
}
