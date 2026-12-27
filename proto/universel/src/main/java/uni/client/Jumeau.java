package uni.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import io.netty.buffer.Unpooled;
import java.util.*;
import java.util.concurrent.atomic.AtomicLong;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.*;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.*;
import net.minecraft.network.protocol.game.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.*;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import uni.*;

/** Le jumeau : un jeu avec les mods, sans écran, chez l'hôte. Il suit le joueur, ouvre ses écrans, et n'envoie que des dessins. (-Duni.jumeau=PORT) */
public class Jumeau {
    static final Integer PORT = Integer.getInteger("uni.jumeau"); static volatile ServerPlayer qui; static volatile boolean geste; static boolean ouvert; static float mx, my; static int larg = 640, haut = 360; static int hash; static boolean dit; static long marque;
    static final AtomicLong oEcran = new AtomicLong(), oMonde = new AtomicLong(), nEcran = new AtomicLong(), nMonde = new AtomicLong(), tEcran = new AtomicLong(), tMonde = new AtomicLong(), pages = new AtomicLong();
    public static boolean actif() { return PORT != null; }

    static void debut() {
        if (!actif()) return; Vue.jumeau = (p, g) -> Minecraft.getInstance().execute(() -> recevoir(p, g)); var bus = NeoForge.EVENT_BUS;
        bus.addListener(ServerTickEvent.Post.class, e -> suivre(e.getServer())); bus.addListener(ClientTickEvent.Post.class, e -> tour());
        bus.addListener(net.neoforged.bus.api.EventPriority.LOWEST, true, PlayerInteractEvent.RightClickBlock.class, e -> { if (!(e.getEntity() instanceof ServerPlayer p) || !etranger(BuiltInRegistries.BLOCK.getKey(e.getLevel().getBlockState(e.getPos()).getBlock())) || !demander(p, e.getPos())) return; mime(e.getHand(), e.getHitVec()); });
        bus.addListener(net.neoforged.bus.api.EventPriority.LOWEST, true, PlayerInteractEvent.RightClickItem.class, e -> { if (e.getEntity() instanceof ServerPlayer p && etranger(BuiltInRegistries.ITEM.getKey(e.getItemStack().getItem())) && demander(p, null)) mime(e.getHand(), null); });
        Envois.miroir = (l, p) -> { var q = qui; var mc = Minecraft.getInstance(); if (q == null || l != q.connection || mc.getConnection() == null) return; faire(() -> { if (mc.getConnection() != null) try { geste = true; ((Packet<ClientGamePacketListener>) p).handle(mc.getConnection()); } catch (net.minecraft.server.RunningOnDifferentThreadException x) {} catch (Throwable t) { Universel.LOG.warn("jumeau, {} : {}", p.getClass().getSimpleName(), t.toString()); } finally { geste = false; } }); };
    }
    // --- endormi tant que rien n'a besoin de lui ----------------------------------------------------------------------------------------------
    /** Endormi : le jeu caché ne vit plus qu'un tour par seconde et se réveille au premier clic, ou quand une chose animée d'un mod est près d'un joueur. */ static volatile boolean dort; private static volatile int veille = 200; private static volatile long besoin; private static final int IMAGES_DORT = 4, IMAGES = 20;
    private static void reveiller(int tours) { veille = Math.max(veille, tours); if (!dort) return; dort = false; org.lwjgl.glfw.GLFW.glfwPostEmptyEvent(); }
    /** Vrai : ce tour du jeu caché ne sert à rien (TourMixin). */ private static int sautes; public static boolean sauter() { return actif() && dort && ouvert && ++sautes % IMAGES_DORT != 0; }
    /** À un joueur à la fois l'écran ; les animations, elles, vont à tous ceux qui sont près. Faux : un autre l'utilise, celui-ci garde les cases nues. */
    private static boolean demander(ServerPlayer p, BlockPos ou) {
        var mc = Minecraft.getInstance(); if (mc.player != null && p.getUUID().equals(mc.player.getUUID())) return false; if (p != qui && qui != null && !qui.hasDisconnected() && (occupe || besoin > System.currentTimeMillis())) return false;
        if (p != qui) { qui = p; Envois.pour = p.connection; } vers = ou; tient = System.currentTimeMillis() + 3000; besoin = System.currentTimeMillis() + 3000; reveiller(100); return true;
    }
    private static volatile boolean occupe; private static volatile BlockPos vers; private static volatile long tient; private static final ArrayDeque<Runnable> RETENUS = new ArrayDeque<>();
    /** Ce qui doit se passer dans le monde du jumeau attend qu'il soit arrivé près du joueur et voie son bloc (3 s au plus), et reste dans l'ordre. */
    private static void faire(Runnable r) { Minecraft.getInstance().execute(() -> { RETENUS.add(r); vider(); }); }
    private static void vider() { if (RETENUS.isEmpty() || !la() && System.currentTimeMillis() < tient) return; for (Runnable r; (r = RETENUS.poll()) != null; ) r.run(); }
    private static boolean la() { var mc = Minecraft.getInstance(); var q = qui; if (mc.player == null || mc.level == null || q == null) return true; if (mc.level.dimension() != q.level().dimension() || mc.player.distanceToSqr(q) > 9) return false; var v = vers; return v == null || mc.level.getChunkSource().hasChunk(v.getX() >> 4, v.getZ() >> 4) && (!mc.level.getBlockState(v).hasBlockEntity() || mc.level.getBlockEntity(v) != null); }
    /** Les blocs animés dont aucun dessin n'est propre au mod : ils ne réveillent pas. */ private static final Set<Object> PLATS = java.util.concurrent.ConcurrentHashMap.newKeySet();
    private static boolean anime(net.minecraft.server.MinecraftServer s) {
        for (var p : s.getPlayerList().getPlayers()) { if (p.isSpectator() || Minecraft.getInstance().player != null && p.getUUID().equals(Minecraft.getInstance().player.getUUID())) continue;
            if (!p.level().getEntities(p, p.getBoundingBox().inflate(32), e -> etranger(BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()))).isEmpty()) return true;
            var c = p.chunkPosition(); for (int i = -1; i <= 1; i++) for (int j = -1; j <= 1; j++) { var k = p.serverLevel().getChunkSource().getChunkNow(c.x + i, c.z + j); if (k != null) for (var b : k.getBlockEntities().values()) if (!PLATS.contains(b.getType()) && etranger(BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(b.getType()))) return true; } }
        return false;
    }

    static boolean etranger(net.minecraft.resources.ResourceLocation k) { return !Universel.connu(k); }
    /** Le même clic, dans le monde du jumeau seulement : c'est ainsi que s'ouvrent les livres et les écrans sans coffre. */
    static void mime(InteractionHand main, BlockHitResult h) {
        var pile = qui.getItemInHand(main).copy(); boolean acc = qui.isShiftKeyDown(); var mc = Minecraft.getInstance();
        faire(() -> { var p = mc.player; if (p == null || mc.level == null) return; geste = true; try { p.setItemInHand(main, pile.copy()); p.setShiftKeyDown(acc); if (h != null) { var s = mc.level.getBlockState(h.getBlockPos()); var r = s.useItemOn(pile, mc.level, p, main, h); if (r == net.minecraft.world.ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION && main == InteractionHand.MAIN_HAND) s.useWithoutItem(mc.level, p, h); } else pile.use(mc.level, p, main); } catch (Throwable t) { Universel.LOG.warn("jumeau, geste : {}", t.toString()); } finally { geste = false; } });
    }

    static void suivre(net.minecraft.server.MinecraftServer s) {
        var mc = Minecraft.getInstance(); if (mc.player == null) return; var moi = s.getPlayerList().getPlayer(mc.player.getUUID()); if (moi == null) return;
        if (!ouvert) { ouvert = true; s.setUsesAuthentication(false); ((net.minecraft.client.server.IntegratedServer) s).publishServer(GameType.CREATIVE, true, PORT); moi.setGameMode(GameType.SPECTATOR); Universel.LOG.info("MESURE jumeau prêt, port {}", PORT); mc.noRender = true; mc.execute(() -> mc.options.pauseOnLostFocus = false); }
        ordres(s, mc.gameDirectory.toPath().resolve("ordres.txt"));
        if (qui == null || qui.hasDisconnected()) qui = s.getPlayerList().getPlayers().stream().filter(p -> p != moi).findFirst().orElse(null); else if (qui.isRemoved()) qui = s.getPlayerList().getPlayer(qui.getUUID());
        Envois.pour = qui == null ? null : qui.connection; if (veille > 0) veille--; if (s.getTickCount() % 10 == 0) { if (occupe || anime(s)) reveiller(60); if (veille == 0 && !dort && s.getTickCount() > 600) { dort = true; Universel.LOG.info("MESURE jumeau : endormi"); } } if (qui == null) return;
        if (moi.level() != qui.level() || moi.distanceToSqr(qui) > 0.01) moi.teleportTo(qui.serverLevel(), qui.getX(), qui.getY(), qui.getZ(), qui.getYRot(), qui.getXRot());
    }
    /** Le banc n'a pas de console ici : un fichier d'ordres, relu à chaque tour, sur la machine de l'hôte seulement. */
    static void ordres(net.minecraft.server.MinecraftServer s, java.nio.file.Path f) {
        if (!java.nio.file.Files.exists(f)) return; try { var l = java.nio.file.Files.readAllLines(f); java.nio.file.Files.delete(f); for (var x : l) if (!x.isBlank()) { Universel.LOG.info("ORDRE {}", x); s.getCommands().performPrefixedCommand(s.createCommandSourceStack(), x); } } catch (java.io.IOException e) { Universel.LOG.warn("ordres : {}", e.toString()); }
    }
    /** Ce que le jumeau voudrait dire au serveur pendant un geste, c'est le joueur qui le dit. Vrai : ne pas l'envoyer soi-même. */
    public static boolean sortie(Packet<?> p) {
        if (!actif() || !ouvert || qui == null) return false; var q = qui; boolean ecran = Minecraft.getInstance().screen != null; if (!geste && !ecran) return false;
        if (p instanceof ServerboundCustomPayloadPacket c) { var id = c.payload().type().id(); if (!etranger(id)) return false; q.server.execute(() -> livrer(q, c)); return true; }
        if (p instanceof ServerboundContainerClickPacket || p instanceof ServerboundContainerButtonClickPacket || p instanceof ServerboundRenameItemPacket || p instanceof ServerboundPlaceRecipePacket) { q.server.execute(() -> ((Packet<ServerGamePacketListener>) p).handle(q.connection)); return true; }
        if (p instanceof ServerboundContainerClosePacket) { if (geste) q.server.execute(q::closeContainer); return true; }
        return geste && (p instanceof ServerboundUseItemOnPacket || p instanceof ServerboundUseItemPacket || p instanceof ServerboundInteractPacket || p instanceof ServerboundSwingPacket);
    }
    @SuppressWarnings({"unchecked", "rawtypes"}) static void livrer(ServerPlayer q, ServerboundCustomPayloadPacket c) {
        try { var f = net.neoforged.neoforge.network.registration.NetworkRegistry.class.getDeclaredField("PAYLOAD_REGISTRATIONS"); f.setAccessible(true); var r = ((Map<net.minecraft.network.ConnectionProtocol, Map<net.minecraft.resources.ResourceLocation, net.neoforged.neoforge.network.registration.PayloadRegistration<?>>>) f.get(null)).get(net.minecraft.network.ConnectionProtocol.PLAY).get(c.payload().type().id());
            if (r != null) ((net.neoforged.neoforge.network.registration.PayloadRegistration) r).handler().handle(c.payload(), new net.neoforged.neoforge.network.handling.ServerPayloadContext(q.connection, c.payload().type().id())); } catch (Throwable t) { Universel.LOG.warn("jumeau, paquet {} : {}", c.payload().type().id(), t.toString()); }
    }

    /** Gestes : 0 taille, 1 souris, 2 clic, 3 lâcher, 4 molette, 5 touche, 6 lettre, 7 fermé, 8 glisser. */
    static void recevoir(ServerPlayer p, Vue.Geste g) {
        if (p != qui) return; reveiller(100); besoin = System.currentTimeMillis() + 1000; remue = 40; var mc = Minecraft.getInstance(); var s = mc.screen; geste = true;
        try { if (g.quoi() == 0) { larg = Math.clamp(g.a(), 100, 4000); haut = Math.clamp(g.b(), 100, 4000); hash = 0; if (s != null) s.resize(mc, larg, haut); return; }
            mx = g.x(); my = g.y(); if (g.t() != 0) marque = g.t(); if (s == null) return;
            switch (g.quoi()) { case 1 -> s.mouseMoved(mx, my); case 2 -> s.mouseClicked(mx, my, g.a()); case 3 -> s.mouseReleased(mx, my, g.a()); case 4 -> s.mouseScrolled(mx, my, 0, g.a() / 100.0); case 5 -> s.keyPressed(g.a(), g.b(), g.c()); case 6 -> s.charTyped((char) g.a(), g.b()); case 7 -> { mc.player.containerMenu = mc.player.inventoryMenu; mc.setScreen(null); } case 8 -> s.mouseDragged(mx, my, g.a(), g.b(), g.c()); }
        } catch (Throwable t) { Universel.LOG.warn("jumeau, geste {} : {}", g.quoi(), t.toString()); } finally { geste = false; }
        if (mc.screen != null && g.quoi() != 1) ecran(); // la réponse part tout de suite, sans attendre le prochain tour
    }

    static int tours;
    /** Un écran où rien ne bouge n'est redessiné que cinq fois par seconde. */ static int remue = 40;
    static void tour() { var mc = Minecraft.getInstance(); mc.getWindow().setFramerateLimit(dort ? IMAGES_DORT : IMAGES); vider(); occupe = utile(mc.screen); if (dort) return; if (remue > 0) remue--; if (qui == null || mc.level == null || mc.player == null) return; if (++tours == 40) Universel.LOG.info("jumeau : je suis {}", qui.getGameProfile().getName());
        try { if (remue > 0 || tours % 4 == 0) ecran(); if (tours % 2 == 0) monde(); } catch (Throwable t) { Universel.LOG.error("jumeau", t); }
        if (tours % 200 == 0) { Universel.LOG.info("MESURE 10 s : écran {} o en {} pages ({} dessinées, {} µs l'une), monde {} o en {} envois ({} µs le tour), non traduits {}", oEcran.getAndSet(0), nEcran.getAndSet(0), pages.get(), pages.get() == 0 ? 0 : tEcran.get() / 1000 / pages.get(), oMonde.getAndSet(0), nMonde.getAndSet(0), tMonde.getAndSet(0) / 100000, Crayon.inconnues); pages.set(0); tEcran.set(0); } }

    static boolean utile(Screen s) { return s != null && !(s instanceof net.minecraft.client.gui.screens.PauseScreen) && !(s instanceof net.minecraft.client.gui.screens.ReceivingLevelScreen) && !(s instanceof net.minecraft.client.gui.screens.LevelLoadingScreen) && !s.getClass().getName().startsWith("net.minecraft."); }
    static void ecran() {
        var mc = Minecraft.getInstance(); var s = mc.screen; if (!utile(s)) { if (dit) { dit = false; hash = 0; envoyer(2, 0, new byte[0]); } return; } if (s.width != larg || s.height != haut) { s.resize(mc, larg, haut); }
        long t0 = System.nanoTime(); var cs = s instanceof AbstractContainerScreen<?> c ? c : null; var pose = RenderSystem.getModelViewStack(); pose.pushMatrix(); pose.identity(); RenderSystem.applyModelViewMatrix(); RenderSystem.setShaderColor(1, 1, 1, 1); byte[] x;
        try { x = Crayon.page(mc.level.registryAccess(), () -> { var g = new GuiGraphics(mc, mc.renderBuffers().bufferSource()); s.renderWithTooltip(g, (int) mx, (int) my, 1); g.flush(); }); } finally { pose.popMatrix(); RenderSystem.applyModelViewMatrix(); }
        var b = new FriendlyByteBuf(Unpooled.buffer()); b.writeBoolean(cs != null); if (cs != null) { b.writeVarInt(cs.getMenu().containerId); b.writeShort(cs.leftPos); b.writeShort(cs.topPos); var l = cs.getMenu().slots; b.writeVarInt(l.size()); for (var c : l) { b.writeShort(c.x); b.writeShort(c.y); b.writeBoolean(c.isActive()); } } b.writeBytes(x);
        var r = new byte[b.readableBytes()]; b.readBytes(r); b.release(); int h = Arrays.hashCode(r); tEcran.addAndGet(System.nanoTime() - t0); pages.incrementAndGet(); if (h == hash && marque == 0) return; if (h != hash) remue = 20; hash = h; dit = true;
        var o = Entree.comprimerVite(r); var q = new FriendlyByteBuf(Unpooled.buffer()); q.writeLong(marque); marque = 0; q.writeBytes(o); var z = new byte[q.readableBytes()]; q.readBytes(z); q.release(); oEcran.addAndGet(z.length); nEcran.incrementAndGet(); envoyer(1, 0, z);
    }
    static void envoyer(int quoi, int cle, byte[] o) { var q = qui; if (q != null && o.length < Vue.MAX) q.connection.send(new Vue.Donnees((byte) quoi, cle, o)); }

    /** Ceux qui voient ce que le jumeau voit : les animations sont relevées une fois et partent à tous. */ private static List<ServerPlayer> pres = List.of();
    private static void aTous(int quoi, int cle, byte[] o) { if (o.length < Vue.MAX) for (var p : pres) p.connection.send(new Vue.Donnees((byte) quoi, cle, o)); }
    private static void voisins() { var q = qui; List<ServerPlayer> l = new ArrayList<>(); if (q != null) for (var p : List.copyOf(q.server.getPlayerList().getPlayers())) if (!p.isSpectator() && p.level() == q.level() && p.distanceToSqr(q) < 48 * 48 && Universel.universels.contains(p.connection.getConnection())) l.add(p); if (!pres.containsAll(l)) vus.clear(); pres = l; }
    /** Ce qui n'a pas bougé depuis un moment se regarde quatre fois moins souvent ; à plus de 16 blocs, deux fois moins. */
    private static boolean passe(Object k, double loin2) { var a = vus.get(k); int r = a == null ? 1 : (a.calme[0] > 20 ? 4 : 1) * (loin2 > 256 ? 2 : 1); return r > 1 && (tours / 2 + k.hashCode() & 0xFFFF) % r != 0; }
    record Etat(int patron, int places, short[] pos, int n, int[] calme) {}
    static final Map<Object, Etat> vus = new HashMap<>();
    static void monde() {
        var mc = Minecraft.getInstance(); long t0 = System.nanoTime(); var cam = mc.gameRenderer.getMainCamera(); cam.setup(mc.level, mc.player, false, false, 1); var d = mc.getEntityRenderDispatcher(); d.prepare(mc.level, cam, null); mc.getBlockEntityRenderDispatcher().prepare(mc.level, cam, null); voisins(); var ici = new HashSet<Object>(); int n = 0; Crayon.note = false;
        for (Entity e : mc.level.entitiesForRendering()) { if (n > 60 || !etranger(BuiltInRegistries.ENTITY_TYPE.getKey(e.getType())) || e.distanceToSqr(mc.player) > 32 * 32) continue; n++; ici.add(e.getId()); if (passe(e.getId(), e.distanceToSqr(mc.player))) continue;
            var r = new Crayon.Releve(); try { @SuppressWarnings("unchecked") var rr = (net.minecraft.client.renderer.entity.EntityRenderer<Entity>) d.getRenderer(e); rr.render(e, e.getYRot(), 1, new PoseStack(), r, LightTexture.FULL_BRIGHT); } catch (Throwable t) { Crayon.inconnues.add(e.getType() + " " + t); } dire(3, e.getId(), null, r.finir()); }
        var c = mc.player.chunkPosition(); for (int i = -1; i <= 1; i++) for (int j = -1; j <= 1; j++) for (var be : List.copyOf(mc.level.getChunk(c.x + i, c.z + j).getBlockEntities().values())) { if (n > 300 || !etranger(BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(be.getType()))) continue; var rr = mc.getBlockEntityRenderDispatcher().getRenderer(be); if (rr == null) { PLATS.add(be.getType()); continue; } n++; ici.add(be.getBlockPos()); if (passe(be.getBlockPos(), be.getBlockPos().distToCenterSqr(mc.player.position()))) continue;
            var r = new Crayon.Releve(); try { rr.render(be, 1, new PoseStack(), r, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY); } catch (Throwable t) { Crayon.inconnues.add(BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(be.getType()) + " " + t); } dire(4, 0, be.getBlockPos(), r.finir()); }
        vus.keySet().removeIf(k -> { if (ici.contains(k)) return false; var b = new FriendlyByteBuf(Unpooled.buffer()); if (k instanceof BlockPos p) { b.writeBlockPos(p); aTous(6, 1, octets(b)); } else aTous(6, 0, octets(b.writeVarInt((int) k))); return true; }); tMonde.addAndGet(System.nanoTime() - t0);
    }
    static byte[] octets(FriendlyByteBuf b) { var r = new byte[b.readableBytes()]; b.readBytes(r); b.release(); return r; }
    static void dire(int quoi, int id, BlockPos p, Maille m) {
        Object k = p == null ? (Object) id : p; var a = vus.get(k); int h = m.patron(), l = m.places(); if (a != null && a.patron == h && a.places == l) { a.calme[0]++; return; } if (a == null && m.n == 0) return; var b = new FriendlyByteBuf(Unpooled.buffer()); if (p != null) b.writeBlockPos(p); boolean meme = a != null && a.patron == h && a.n == m.n; b.writeBoolean(meme); if (meme) m.points(b, a.pos); else m.ecrire(b, true);
        vus.put(k, new Etat(h, l, Arrays.copyOf(m.pos, m.n * 3), m.n, new int[1])); var o = Entree.comprimerVite(octets(b)); oMonde.addAndGet(o.length); nMonde.incrementAndGet(); aTous(quoi, id, o);
    }
}
