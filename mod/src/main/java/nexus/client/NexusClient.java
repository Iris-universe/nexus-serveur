package nexus.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.vertex.*;
import com.mojang.math.Axis;
import java.util.*;
import net.minecraft.client.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.blockentity.*;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.*;
import net.minecraft.client.renderer.texture.*;
import net.minecraft.core.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.*;
import net.minecraft.world.phys.*;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.*;
import net.neoforged.fml.common.*;
import net.neoforged.neoforge.client.event.*;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;
import nexus.*;

@Mod(value = "nexus", dist = Dist.CLIENT)
public class NexusClient {
    static final List<String> DECORS = List.of("vaisseau", "cubion_tuyau");
    static final KeyMapping ZOOM = new KeyMapping("key.nexus.zoom", InputConstants.KEY_C, "key.categories.nexus"), REGARDER = new KeyMapping("key.nexus.regarder", InputConstants.KEY_V, "key.categories.nexus"), QUART = new KeyMapping("key.nexus.quart", InputConstants.KEY_R, "key.categories.nexus");
    /** 1 = vue normale. */
    private static float zoom = 1; private static double finesse = 1;
    private static long image0; private static int attendre;
    /** Un clic, une pièce : il faut relâcher avant la suivante. */
    private static boolean tenu;

    public NexusClient(IEventBus bus, net.neoforged.fml.ModContainer mod) {
        nexus.pions.client.Arrivee.brancher(bus, NeoForge.EVENT_BUS); mod.registerConfig(net.neoforged.fml.config.ModConfig.Type.CLIENT, Rendu.SPEC); mod.registerExtensionPoint(net.neoforged.neoforge.client.gui.IConfigScreenFactory.class, net.neoforged.neoforge.client.gui.ConfigurationScreen::new); Rendu.brancher(NeoForge.EVENT_BUS); nexus.client.aisance.Aisance.brancher(NeoForge.EVENT_BUS, Rendu.SPEC); Fondu.brancher(NeoForge.EVENT_BUS); Shaders.brancher(NeoForge.EVENT_BUS); Ressentis.brancher(NeoForge.EVENT_BUS); bus.addListener((net.neoforged.neoforge.client.event.sound.SoundEngineLoadEvent e) -> Oreille.neuf()); bus.addListener(Regard::nuanceur); NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.GameShuttingDownEvent e) -> Shaders.quitter());
        bus.addListener((ModelEvent.RegisterAdditional e) -> {
            for (var b : Catalogue.BIONS.values()) if (b.surGrille()) { e.register(CadreModele.lieu(b.id())); if (!b.id().equals("cubion") && b.leds() == 0) e.register(CadreModele.lieu(b.id() + "_on")); }
            for (String d : DECORS) e.register(CadreModele.lieu(d));
        });
        bus.addListener((ModelEvent.ModifyBakingResult e) -> e.getModels().replaceAll((k, m) -> k.id().equals(Registre.id("anneau")) && !k.variant().equals("inventory") ? new Passages.CadreVu(m) : k.id().equals(Registre.id("cadre")) ? new CadreModele(m)
            : k.id().equals(Registre.id("tuyau")) && !k.variant().equals("inventory") ? new TuyauModele(m) : k.id().equals(Registre.id("cubion")) && k.variant().equals("inventory") ? new CadreModele.Contenu(m) : k.id().equals(Registre.id("ensemble")) && k.variant().equals("inventory") ? new EnsembleVue.EnMain(m) : k.id().equals(Registre.id("piece")) && k.variant().equals("inventory") ? new Boites.EnMain(m) : k.variant().equals("inventory") && Catalogue.BIONS.containsKey(k.id().getPath()) && Catalogue.BIONS.get(k.id().getPath()).leds() > 0 ? new Matrice.EnMain(new Clips.EnMain(m, Catalogue.BIONS.get(k.id().getPath())), Catalogue.BIONS.get(k.id().getPath())) : k.variant().equals("inventory") && Catalogue.BIONS.containsKey(k.id().getPath()) && !Catalogue.BIONS.get(k.id().getPath()).connecteurs().isEmpty() ? new Clips.EnMain(m, Catalogue.BIONS.get(k.id().getPath())) : m));
        bus.addListener((ModelEvent.BakingCompleted e) -> CadreModele.recharger(e.getModels()));
        bus.addListener((net.neoforged.neoforge.client.event.TextureAtlasStitchedEvent e) -> { if (e.getAtlas().location().equals(InventoryMenu.BLOCK_ATLAS)) { blanc = null; Robots.recharger(); } });
        bus.addListener(Projecteurs::nuanceur); bus.addListener(Voute::nuanceurs); bus.addListener(Panoramas::nuanceurs);
        bus.addListener((RegisterKeyMappingsEvent e) -> { e.register(ZOOM); e.register(REGARDER); e.register(QUART); e.register(Rendu.TOUCHE); e.register(Tenues.TOUCHE); e.register(Failles.TOUCHE); }); Tenues.brancher(bus, NeoForge.EVENT_BUS); bus.addListener((RegisterGuiLayersEvent e) -> e.registerBelow(VanillaGuiLayers.CROSSHAIR, Registre.id("visiere"), (g, t) -> Tenues.visiere(g)));
        bus.addListener((RegisterGuiLayersEvent e) -> e.registerAbove(VanillaGuiLayers.CROSSHAIR, Registre.id("visee"), (g, t) -> etiquette(g))); bus.addListener((RegisterGuiLayersEvent e) -> e.registerAbove(VanillaGuiLayers.HOTBAR, Registre.id("barres"), (g, t) -> Telephone.barres(g)));
        bus.addListener((EntityRenderersEvent.RegisterLayerDefinitions e) -> e.registerLayerDefinition(PromeneurVu.COUCHE, PromeneurVu::forme));
        bus.addListener((EntityRenderersEvent.RegisterRenderers e) -> {
            e.registerEntityRenderer(Registre.VAISSEAU.get(), VaisseauVu::new);
            e.registerEntityRenderer(Registre.CUBION_TUYAU.get(), CubionVu::new);
            e.registerEntityRenderer(Registre.PROMENEUR.get(), PromeneurVu::new);
            e.registerEntityRenderer(Registre.PORTE.get(), Voyages.PorteVue::new); e.registerEntityRenderer(Registre.CORPS.get(), Voyages.CorpsVu::new);
            e.registerBlockEntityRenderer(Registre.ELEC_BE.get(), c -> new Electricite.Cables());
            e.registerBlockEntityRenderer(Registre.PLATEAU_BE.get(), c -> new PlateauVu(c.getFont(), c.getEntityRenderer()));
            e.registerBlockEntityRenderer(Registre.ETAL_BE.get(), c -> new EtalVu(c.getItemRenderer()));
        });
        var jeu = NeoForge.EVENT_BUS;
        jeu.addListener((ClientPlayerNetworkEvent.LoggingOut e) -> { Boites.quitter(); Telephone.quitter(); Tic.quitter(); Impression.quitter(); Soudage.quitter(); Lignes.quitter(); Convois.quitter(); Robots.quitter(); Ailes.quitter(); Baby.quitter(); Projecteurs.quitter(); Affiches.quitter(); Ordis.quitter(); Sons.quitter(); Rayons.quitter(); Tenues.quitter(); Electricite.quitter(); });
        // Immersive Portals se vide à un changement de monde ordinaire et n'est prêt qu'à l'image suivante : la réponse à un clic de bloc arrivée entre les deux ferait sortir le joueur
        if (net.neoforged.fml.ModList.get().isLoaded("immersive_portals_core")) try {
            var pret = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("qouteall.imm_ptl.core.ClientWorldLoader"), "initializeIfNeeded", java.lang.invoke.MethodType.methodType(void.class));
            jeu.addListener((ClientPlayerNetworkEvent.Clone e) -> { try { pret.invokeExact(); } catch (Throwable x) { com.mojang.logging.LogUtils.getLogger().warn("Immersive Portals", x); } });
        } catch (ReflectiveOperationException e) { com.mojang.logging.LogUtils.getLogger().warn("Immersive Portals a changé", e); }
        jeu.addListener((net.neoforged.neoforge.event.entity.player.ItemTooltipEvent e) -> { Object[] l = Origine.ligne(e.getItemStack()); if (l != null) e.getToolTip().add(Math.min(1, e.getToolTip().size()), net.minecraft.network.chat.Component.literal((String) l[0]).withColor((int) l[1])); });
        jeu.addListener(Maison::pause); Bascule.brancher(jeu); Ailleurs.brancher(jeu); Failles.brancher(jeu); Ecoute.brancher(jeu, bus); Vues.brancher(jeu); Voile.brancher(jeu); Plans.brancher(jeu); jeu.addListener(Electricite::bout); jeu.addListener(NexusClient::fantome); jeu.addListener(NexusClient::relacher); jeu.addListener(NexusClient::molette); jeu.addListener(EnsembleVue::dessin); jeu.addListener(Ordis::dessin); jeu.addListener(EnsembleVue::molette); jeu.addListener(NexusClient::contour); jeu.addListener(NexusClient::decrocher); jeu.addListener(NexusClient::tour); jeu.addListener(Ailes::tour); jeu.addListener(Ailes::dessin); jeu.addListener(Baby::dessin); Baby.brancher(jeu); jeu.addListener(Telephone::tour); jeu.addListener(Ondes::tour); jeu.addListener(Ondes::dessin); jeu.addListener(Tic::dessin); jeu.addListener(Impression::dessin); jeu.addListener(Soudage::dessin); jeu.addListener(Lignes::dessin); jeu.addListener(Convois::dessin); jeu.addListener(Robots::dessin); jeu.addListener(Projecteurs::dessin); jeu.addListener(Affiches::dessin); jeu.addListener(Sons::tour); jeu.addListener(Rayons::dessin); jeu.addListener((ScreenEvent.Render.Post e) -> { if (e.getScreen() instanceof Telephone t) t.tic(e.getGuiGraphics()); });
        jeu.addListener((ViewportEvent.ComputeFov e) -> { if (e.usedConfiguredFov()) e.setFOV(e.getFOV() * approche()); });
        jeu.addListener((CalculatePlayerTurnEvent e) -> { if (zoom < .98f) e.setMouseSensitivity(e.getMouseSensitivity() * finesse); });
        jeu.addListener((ScreenEvent.Render.Post e) -> { if (e.getScreen() instanceof net.minecraft.client.gui.screens.TitleScreen t) e.getGuiGraphics().drawString(Minecraft.getInstance().font, "Nexus " + Nexus.version(), 2, 2, 0xFFFF9A3D); });
    }
    public static void dessiner(BlockPos ou, Posee p) { Minecraft.getInstance().setScreen(new Matrice.Ecran(ou, p)); }
    public static void ecouter(BlockPos ou, Posee p) { Minecraft.getInstance().setScreen(new SonEcran(ou, p)); }
    public static void afficher(BlockPos ou, Posee p) { Minecraft.getInstance().setScreen(new AfficheEcran(ou, p)); }
    public static void pieces(Reseau.Pieces p) { Boites.pieces(p); }
    public static void piece(Reseau.PieceNeuve p) { Boites.piece(p); }
    public static void preparer(Reseau.Preparer a) { Boites.preparer(a); }
    public static void apparence(Reseau.Apparence a) { Boites.recue(a); }
    private static TextureAtlasSprite blanc; /** Le point blanc de tout ce qu'on peint : demandé des milliers de fois par image. */ static TextureAtlasSprite blanc() { return blanc != null ? blanc : (blanc = image("blanc")); }
    static TextureAtlasSprite image(String n) { return Minecraft.getInstance().getModelManager().getAtlas(InventoryMenu.BLOCK_ATLAS).getSprite(Registre.id("block/" + n)); }

    // --- voir de près : la touche, ou accroupi avec un bion en main ----------------------------------------------
    private static float approche() {
        LocalPlayer j = Minecraft.getInstance().player; long t = net.minecraft.Util.getMillis(); float dt = Math.min(.1f, (t - image0) / 1000f); image0 = t;
        float but = j == null || Minecraft.getInstance().screen != null ? 1 : ZOOM.isDown() ? .18f : precis(j) ? .35f : 1;
        zoom += (but - zoom) * (1 - (float) Math.exp(-14 * dt)); finesse = Math.sqrt(zoom) * .9;
        return zoom;
    }
    private static boolean precis(LocalPlayer j) { return j.isShiftKeyDown() && CadreBlock.enMain(j); }

    // --- dans les mains ----------------------------------------------------------------------------------------------
    /** Le serveur va mettre un bion dans la main : dès qu'il y est, gros plan. */
    public static void prendre() { attendre = 20; }
    private static void tour(ClientTickEvent.Post e) {
        Minecraft mc = Minecraft.getInstance(); if (!mc.options.keyAttack.isDown()) tenu = false; if (!mc.options.keyUse.isDown()) pose = false; if (aPoser != null) { if (mc.player != null) PacketDistributor.sendToServer(aPoser); aPoser = null; }
        if (mc.player == null) return;
        ItemStack s = mc.player.getMainHandItem(); boolean bion = s.getItem() instanceof BionItem b && b.bion(s) != null;
        if (attendre > 0) { attendre--; if (bion && mc.screen == null) { attendre = 0; mc.setScreen(new GrosPlan(s)); } }
        while (QUART.consumeClick()) if (mc.screen == null) { boolean plus = !mc.player.isShiftKeyDown(); if (bion && plat(((BionItem) s.getItem()).bion(s))) retourner(s); else if (bion && CadreBlock.enMain(mc.player)) tourner(mc.player, plus); else if (!(s.getItem() instanceof EnsembleItem) && mc.hitResult instanceof BlockHitResult h && h.getType() == HitResult.Type.BLOCK) { Posee v = vise(h); if (v != null) PacketDistributor.sendToServer(new Reseau.Quart(h.getBlockPos(), v.pose, h.getDirection().get3DDataValue(), plus)); } }
        while (REGARDER.consumeClick()) if (bion && mc.screen == null) mc.setScreen(new GrosPlan(s));
    }
    /** Une pièce d'univers creuse et plate : un portable. Le client ne connaît pas son rôle. */
    private static boolean plat(nexus.Catalogue.Bion b) { int[] mm = b.boiteMm(); return b.venue() && b.creux() && mm[1] * 4 < Math.min(mm[0], mm[2]); }
    /** Sens dessus dessous : ses pièces sont dessous. */
    private static void retourner(ItemStack s) { int r = Rot.proche(Rot.q(Grille.orientation(s, Minecraft.getInstance().player)).rotateX((float) Math.PI)); s.set(Registre.ROT.get(), r); PacketDistributor.sendToServer(new Reseau.Tourner(r)); }
    /** Molette + accroupi, un bion en main : un quart de tour (une face tourne sur elle-même). */
    private static void molette(InputEvent.MouseScrollingEvent e) {
        LocalPlayer j = Minecraft.getInstance().player; if (j != null && Minecraft.getInstance().screen == null && !j.isShiftKeyDown() && Sonde.rouler(e.getScrollDeltaY() > 0)) { e.setCanceled(true); return; }
        if (j == null || !precis(j) || Minecraft.getInstance().screen != null) return;
        tourner(j, e.getScrollDeltaY() > 0); e.setCanceled(true);
    }
    /** Ce qu'on a en main, avant de le poser : un quart de tour autour du connecteur qu'on vise. */
    private static void tourner(LocalPlayer j, boolean plus) {
        ItemStack s = j.getMainHandItem(); int r;
        var vu = cible(); if (vu != null && vu.pose().montee() && !vu.clip()) { int k = s.getOrDefault(Registre.ROT.get(), 0); r = k & ~3 | (k + (plus ? 1 : 3)) & 3; }
        else if (vu != null && vu.clip() && !vu.pose().bion().plaque()) { var a = vu.sur(); r = Rot.proche(new org.joml.Quaternionf().rotationAxis((plus ? 1 : -1) * (float) Math.PI / 2, a.getStepX(), a.getStepY(), a.getStepZ()).mul(Rot.q(vu.pose().rot()))); }
        else if (((BionItem) s.getItem()).bion(s).plaque()) r = Math.floorMod(s.getOrDefault(Registre.ROT.get(), 0) + (plus ? 1 : 3), 4);
        else r = Rot.proche(new org.joml.Quaternionf().rotationY((plus ? 1 : -1) * (float) Math.PI / 2).mul(Rot.q(Grille.orientation(s, j))));
        s.set(Registre.ROT.get(), r); PacketDistributor.sendToServer(new Reseau.Tourner(r));
    }

    // --- viser, poser, décrocher -----------------------------------------------------------------------------------------
    private static Grille.Cible cible() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || !CadreBlock.enMain(mc.player) || !(mc.hitResult instanceof BlockHitResult h) || h.getType() != HitResult.Type.BLOCK) return null;
        if (mc.level.getBlockState(h.getBlockPos()).is(Registre.TUYAU.get()) && ((BionItem) mc.player.getMainHandItem().getItem()).id(mc.player.getMainHandItem()).equals("cubion")) return null;   // autour du tuyau, pas à côté
        return Grille.viser(mc.level, h, mc.player.getViewVector(1), mc.player, mc.player.getMainHandItem(), mc.player.isShiftKeyDown());
    }
    /** La dernière pièce posée, le clic encore appuyé se répète main vide : il ne la reprend pas, ni n'appuie dessus. */
    private static boolean pose;
    /** Envoyée en fin de tour, après le clic de Minecraft : avant lui, la main déjà vide au serveur, ce clic la reprenait. */
    private static Reseau.Poser aPoser;
    private static void relacher(InputEvent.InteractionKeyMappingTriggered e) { if (e.isUseItem() && pose && Minecraft.getInstance().player.getMainHandItem().isEmpty()) { e.setSwingHand(false); e.setCanceled(true); } }
    public static InteractionResult poser() {
        Grille.Cible t = cible();
        if (t == null || !t.ok()) return InteractionResult.FAIL;
        aPoser = new Reseau.Poser(t.pos(), t.pose()); pose = true; return InteractionResult.SUCCESS;
    }
    private static Posee vise(BlockHitResult h) {
        Minecraft mc = Minecraft.getInstance();
        return mc.level.getBlockEntity(h.getBlockPos()) instanceof CadreBE b ? b.vise(h.getLocation().subtract(Vec3.atLowerCornerOf(h.getBlockPos())), CadreBlock.enMain(mc.player)) : null;
    }
    /** Pour casser, on vise toujours à travers les barres, quoi qu'on ait en main. */
    private record Vue(BlockPos pos, Posee p) {}
    private static Vue aCasser() {
        Minecraft mc = Minecraft.getInstance(); Vec3 a = mc.player.getEyePosition(1), b = a.add(mc.player.getViewVector(1).scale(mc.player.blockInteractionRange()));
        var h = mc.level.clip(new net.minecraft.world.level.ClipContext(a, b, net.minecraft.world.level.ClipContext.Block.OUTLINE, net.minecraft.world.level.ClipContext.Fluid.NONE, net.minecraft.world.phys.shapes.CollisionContext.empty()));
        if (h.getType() != HitResult.Type.BLOCK || !(mc.level.getBlockEntity(h.getBlockPos()) instanceof CadreBE c)) return null;
        Posee p = c.vise(h.getLocation().subtract(Vec3.atLowerCornerOf(h.getBlockPos())), false); return p == null ? null : new Vue(h.getBlockPos(), p);
    }
    /** Avant que le jeu n'envoie quoi que ce soit : en créatif, il dirait au serveur de casser tout le bloc. */
    private static void decrocher(InputEvent.InteractionKeyMappingTriggered e) {
        Minecraft mc = Minecraft.getInstance(); if (!e.isAttack() || mc.player == null || mc.level == null) return;
        if (tenu) { e.setCanceled(true); e.setSwingHand(false); return; }
        if (!(mc.hitResult instanceof BlockHitResult h) || h.getType() != HitResult.Type.BLOCK || !(mc.level.getBlockState(h.getBlockPos()).getBlock() instanceof CadreBlock z) || z instanceof AnneauBlock) return;
        e.setCanceled(true); tenu = true; Vue v = aCasser(); if (v != null) PacketDistributor.sendToServer(new Reseau.Retirer(v.pos, v.p.pose));
    }
    /** Le contour de ce qu'on vise, pas de tout le bloc. */
    private static void contour(RenderHighlightEvent.Block e) {
        if (Baby.joue()) { e.setCanceled(true); return; }
        Minecraft mc = Minecraft.getInstance(); BlockHitResult h = e.getTarget();
        if (CadreBlock.enMain(mc.player)) {
            // une pièce en main : le fantôme montre où elle se pose, ce trait clair montre ce qu'un clic gauche enlèverait
            e.setCanceled(true); Vue v = aCasser(); if (v == null) return; Vec3 o = Vec3.atLowerCornerOf(v.pos).subtract(e.getCamera().getPosition());
            LevelRenderer.renderLineBox(e.getPoseStack(), e.getMultiBufferSource().getBuffer(RenderType.lines()), v.p.pose.boite().inflate(.0008).move(o), 1, 1, 1, .55f); return;
        }
        if (mc.player.getMainHandItem().getItem() instanceof CleItem && mc.level.getBlockState(h.getBlockPos()).getBlock() instanceof TuyauBlock) {
            // la clé montre la connexion qu'elle va toucher : orange = elle coupe, vert = elle remet
            e.setCanceled(true); BlockPos p = h.getBlockPos(); Direction d = TuyauBlock.cote(p, h.getLocation(), h.getDirection()); var k = TuyauBlock.lien(mc.level.getBlockState(p), d);
            if (k == TuyauBlock.Lien.NON) return;
            boolean coupe = k == TuyauBlock.Lien.RELIE; Vec3 v = e.getCamera().getPosition(); AABB b = TuyauBlock.bras(d).bounds().move(p); if (mc.level.getBlockState(p.relative(d)).getBlock() instanceof TuyauBlock) b = b.minmax(TuyauBlock.bras(d.getOpposite()).bounds().move(p.relative(d)));
            LevelRenderer.renderLineBox(e.getPoseStack(), e.getMultiBufferSource().getBuffer(RenderType.lines()), b.move(v.reverse()), coupe ? 1 : .3f, coupe ? .6f : 1, coupe ? .2f : .5f, 1); return;
        }
        if (!(mc.level.getBlockState(h.getBlockPos()).getBlock() instanceof CadreBlock z) || z instanceof AnneauBlock) return;
        e.setCanceled(true); Posee p = vise(h); if (p == null) return;
        Vec3 o = Vec3.atLowerCornerOf(h.getBlockPos()).subtract(e.getCamera().getPosition()); int c = p.pose.bion().couleur();
        LevelRenderer.renderLineBox(e.getPoseStack(), e.getMultiBufferSource().getBuffer(RenderType.lines()), p.pose.boite().inflate(.0008).move(o), (c >> 16 & 255) / 255f, (c >> 8 & 255) / 255f, (c & 255) / 255f, .9f);
        // accroupi sur une frame encore garnie : en rouge, ce qui empêche de l'ouvrir en deux
        if (mc.player.isShiftKeyDown() && Montage.moitie(p.pose.id()) != null && mc.level.getBlockEntity(h.getBlockPos()) instanceof CadreBE b) for (Posee x : b.poses()) if (p.pose.contient(x.pose)) LevelRenderer.renderLineBox(e.getPoseStack(), e.getMultiBufferSource().getBuffer(RenderType.lines()), x.pose.boite().inflate(.0004).move(o), 1, .25f, .25f, 1);
    }
    private static Pose nomme; private static long nommeA;
    /** Le nom de ce qu'on vise ; de près, ce qu'il fait. */
    private static BlockPos nommeEn; /** Le bloc de la pièce qu'on regarde ; null : aucune. */ static BlockPos vu() { return nommeEn; }
    private static void etiquette(GuiGraphics g) { nommeEn = null;
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen != null || mc.player == null || mc.level == null || mc.options.hideGui || CadreBlock.enMain(mc.player) || !(mc.hitResult instanceof BlockHitResult h)) return;
        Posee p = vise(h); if (p == null) { nomme = null; return; } var b = p.pose.bion(); boolean pres = zoom < .6f; long t = net.minecraft.Util.getMillis();
        // en passant, rien ; le regard posé dessus, son nom ; de près, ce qu'on en fait
        if (!p.pose.equals(nomme)) { nomme = p.pose; nommeA = t; } if (!pres && t - nommeA < 350) return;
        nommeEn = h.getBlockPos(); String m = Sonde.lire(h.getBlockPos(), p.pose); g.drawCenteredString(mc.font, !m.isEmpty() ? b.nom() + " · " + m : pres ? b.nom() + " · " + b.mm() + " mm" : b.nom(), g.guiWidth() / 2, g.guiHeight() / 2 + 12, 0xFF000000 | b.couleur());
        if (pres && !b.effet().isEmpty()) { int y = g.guiHeight() / 2 + 24; for (var l : mc.font.split(net.minecraft.network.chat.Component.literal(b.effet()), 220)) { g.drawCenteredString(mc.font, l, g.guiWidth() / 2, y, Ecrans.CLAIR); y += 10; } }
    }

    /** Le fantôme : la vraie forme transparente là où elle se poserait, contour vert si ça passe, rouge sinon. */
    private static void fantome(RenderLevelStageEvent e) {
        if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) return;
        Minecraft mc = Minecraft.getInstance(); Grille.Cible t = cible();
        if (t == null) return;
        PoseStack ps = e.getPoseStack(); Vec3 o = Vec3.atLowerCornerOf(t.pos()).subtract(e.getCamera().getPosition());
        ps.pushPose(); ps.translate(o.x, o.y, o.z);
        var buf = mc.renderBuffers().bufferSource();
        float r = t.ok() ? .35f : 1, g = t.ok() ? 1 : .3f, bl = t.ok() ? .6f : .3f; Pose p = t.pose();
        boolean seule = p.bion().plaque() && !p.montee() && !(mc.level.getBlockEntity(t.pos()) instanceof CadreBE c && c.poses().stream().anyMatch(x -> x.pose.contient(p)));
        VertexConsumer v = buf.getBuffer(RenderType.entityTranslucentCull(InventoryMenu.BLOCK_ATLAS));
        List<BakedQuad> forme = new ArrayList<>(CadreModele.quads(p, false, seule, Pose.N, CadreModele.teinte(Paquet.de(mc.player.getMainHandItem()).copyTag().getCompound("r"))));
        for (Posee x : Paquet.ouvrir(p, Paquet.de(mc.player.getMainHandItem()))) if (x.pose != p) forme.addAll(CadreModele.quads(x.pose, false, false, Pose.N, CadreModele.teinte(x.reglage)));
        for (BakedQuad q : forme) v.putBulkData(ps.last(), q, (1 + r) / 2, (1 + g) / 2, (1 + bl) / 2, .7f, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
        buf.endBatch(RenderType.entityTranslucentCull(InventoryMenu.BLOCK_ATLAS));
        VertexConsumer l = buf.getBuffer(RenderType.lines());
        LevelRenderer.renderLineBox(ps, l, p.boite().inflate(.0008), r, g, bl, 1);
        grille(ps, l, p, t.sur());
        buf.endBatch(RenderType.lines()); ps.popPose();
    }
    /** La grille de 16 mm, seulement autour de la pièce. */
    private static void grille(PoseStack ps, VertexConsumer v, Pose p, Direction n) {
        Direction.Axis[] a = Arrays.stream(Direction.Axis.values()).filter(x -> x != n.getAxis()).toArray(Direction.Axis[]::new);
        double plan = (n.getAxisDirection() == Direction.AxisDirection.POSITIVE ? p.min(n.getAxis()) + .03 : p.max(n.getAxis()) - .03) / Pose.N; int bord = 4; var m = ps.last();
        for (int s = 0; s < 2; s++) {
            Direction.Axis u = a[s], w = a[1 - s]; int u0 = Math.max(0, p.min(u) - bord), u1 = Math.min(Pose.N, p.max(u) + bord), w0 = Math.max(0, p.min(w) - bord), w1 = Math.min(Pose.N, p.max(w) + bord);
            for (int i = u0; i <= u1; i++) {
                Vec3 x = Vec3.ZERO.with(n.getAxis(), plan).with(u, i / 64.0).with(w, w0 / 64.0), y = x.with(w, w1 / 64.0); float f = i % 8 == 0 ? .5f : .16f; Vec3 d = y.subtract(x).normalize();
                v.addVertex(m, x.toVector3f()).setColor(1, 1, 1, f).setNormal(m, (float) d.x, (float) d.y, (float) d.z); v.addVertex(m, y.toVector3f()).setColor(1, 1, 1, f).setNormal(m, (float) d.x, (float) d.y, (float) d.z);
            }
        }
    }

    static void dessiner(String modele, PoseStack ps, MultiBufferSource buf, int lumiere) {
        VertexConsumer v = buf.getBuffer(RenderType.cutout()); org.joml.Vector3f d = new org.joml.Vector3f();
        for (BakedQuad q : CadreModele.bruts(modele)) {
            // l'ombre suit le côté vraiment tourné vers le haut
            ps.last().normal().transform(d.set(q.getDirection().getStepX(), q.getDirection().getStepY(), q.getDirection().getStepZ()));
            float o = q.isShade() ? .72f + (d.y > 0 ? .28f : .2f) * d.y : 1;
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
        CubionVu(EntityRendererProvider.Context c) { super(c); shadowRadius = 0; }
        @Override public ResourceLocation getTextureLocation(CubionTuyau v) { return InventoryMenu.BLOCK_ATLAS; }
        @Override public boolean shouldRender(CubionTuyau v, Frustum f, double x, double y, double z) { return Impression.dans(v) != null ? v.distanceToSqr(x, y, z) < 64 * 64 : super.shouldRender(v, f, x, y, z); }
        @Override public void render(CubionTuyau v, float yaw, float p, PoseStack ps, MultiBufferSource b, int l) {
            // il imprime : il se décale au-dessus de la couche, et sa buse pend dessous
            Posee tete = Impression.dans(v); var sort = tete == null ? null : Impression.vue(Impression.travail(tete), v.level().getGameTime(), p); Vec3 pas = sort == null ? Vec3.ZERO : Impression.avance(v, tete, sort, v.angle(p)); if (sort != null) Impression.pendre(v, tete, sort, pas, v.angle(p), ps, b, v.getPosition(p), l);
            ps.pushPose(); ps.translate(pas.x, .0625 + pas.y, pas.z); ps.scale(.125f, .125f, .125f); ps.mulPose(v.vue.slerp(Rot.q(Rot.de(v.devant())), .15f)); ps.mulPose(Axis.ZP.rotationDegrees(v.angle(p)));
            dessiner("cubion", ps, b, l);
            for (int f = 0; f < 2; f++) if (v.face(f) != 0) { ps.pushPose(); if (f == 1) ps.mulPose(Axis.YP.rotationDegrees(180)); ps.translate(0, 0, -56 / 128f); dessiner(v.face(f) == 1 ? "face_tuyau_a" : "face_tuyau_b", ps, b, l); ps.popPose(); }
            for (Posee x : v.contenu()) {
                var bb = x.pose; ps.pushPose(); ps.translate((bb.mm(Direction.Axis.X) + bb.mmMax(Direction.Axis.X)) / 256f - .5f, (bb.mm(Direction.Axis.Y) + bb.mmMax(Direction.Axis.Y)) / 256f - .5f, (bb.mm(Direction.Axis.Z) + bb.mmMax(Direction.Axis.Z)) / 256f - .5f); ps.mulPose(Rot.q(bb.rot()));
                // une foreuse passe devant le moteur, sur quatre tiges qui s'allongent jusqu'à la roche
                if (bb.bion().accueil() == 4 && bb.dir() == Direction.NORTH) { float avance = v.tiges(p) / 128f; ps.translate(0, 0, -avance); for (int k = 0; k < 4; k++) { float tx = (k % 2 == 0 ? -58 : 52) / 128f, ty = (k < 2 ? -58 : 52) / 128f; Impression.boite(b.getBuffer(RenderType.cutout()), ps.last(), tx, ty, 0, tx + 6 / 128f, ty + 6 / 128f, avance, 0x8F98B4, l); } }
                if (bb.bion().plaque()) ps.translate(0, 0, bb.bion().ep() / 256f - 1 / 16f);   // une face est mesurée depuis sa case, pas depuis son épaisseur
                String on = !bb.id().equals("cubion") && x.on && bb.bion().leds() == 0 ? "_on" : ""; if (x.on && bb.bion().leds() > 0) { VertexConsumer vl = b.getBuffer(RenderType.cutout()); for (BakedQuad y : Matrice.leds(bb.bion().leds(), x.reglage)) vl.putBulkData(ps.last(), y, 1, 1, 1, 1, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY); } var q = Boites.quads(bb.id(), x.on); if (q == null) dessiner(bb.id() + on, ps, b, l); else { boolean tourne = bb.bion().accueil() == 4 && x.reglage.getInt("fore") == Automate.MINE; VertexConsumer vc = b.getBuffer(RenderType.cutout()); for (BakedQuad y : CadreModele.teindre(q, CadreModele.teinte(x.reglage), false)) if (x != tete && !tourne || y.getTintIndex() != 3) vc.putBulkData(ps.last(), y, 1, 1, 1, 1, l, OverlayTexture.NO_OVERLAY, true); Affiches.roulant(x, ps, b, v, l); if (tourne) { ps.mulPose(Axis.ZP.rotationDegrees((v.level().getGameTime() % 360 + p) * 19)); for (BakedQuad y : q) if (y.getTintIndex() == 3) vc.putBulkData(ps.last(), y, 1, 1, 1, 1, l, OverlayTexture.NO_OVERLAY, true); } } ps.popPose();
            }
            ps.popPose();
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
