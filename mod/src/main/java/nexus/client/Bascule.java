package nexus.client;

import com.mojang.blaze3d.pipeline.*;
import com.mojang.blaze3d.platform.GlStateManager;
import java.net.*;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.*;
import net.minecraft.client.multiplayer.resolver.*;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.*;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.*;
import net.minecraft.network.protocol.common.*;
import net.minecraft.network.protocol.game.*;
import net.minecraft.network.protocol.login.*;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagNetworkSerialization;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.*;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import nexus.*;

/**
 * Passer d'un serveur à l'autre sans écran. Près d'une porte, une deuxième connexion s'ouvre et s'arrête sur le seuil. Le sac reçu là-bas, on y entre pendant que le monde d'ici
 * continue d'être joué ; ce que l'autre envoie attend dans une file. Quand son terrain est là, on change de monde entre deux images, et la dernière image reste jusqu'à ce que le nouveau soit dessiné.
 */
public final class Bascule {
    private static final org.slf4j.Logger JOURNAL = com.mojang.logging.LogUtils.getLogger();
    /** Terrains reçus avant de basculer, ou le temps qu'on les attend (ms) ; la plus longue image arrêtée. */
    private static final int TERRAINS = 45, ATTENTE = 500, IMAGE_MAX = 1500;

    private static final class Prete {
        final String adresse; final boolean chezMoi; volatile Connection c; volatile IPayloadContext seuil; volatile boolean retient = true, franchir, parti, vuPartir, branchee; final ArrayDeque<Packet<?>> file = new ArrayDeque<>();
        volatile long debut = maintenant(), vu = debut, pret, demande, entre; volatile int terrains; Vec3 base;
        Prete(String a, boolean moi) { adresse = a; chezMoi = moi; }
    }
    private static volatile Prete p; private static boolean enCours, rentre; private static long repos; private static int recettes;
    private static MinecraftServer canalDe; private static SocketAddress canal;
    private static long maintenant() { return System.nanoTime() / 1_000_000; }

    static void brancher(IEventBus jeu) {
        jeu.addListener((ClientTickEvent.Post e) -> tour()); jeu.addListener((RenderFrameEvent.Post e) -> image());
        Runtime.getRuntime().addShutdownHook(new Thread(() -> { MinecraftServer s = Seuil.derriere; if (s != null) s.halt(true); }, "nexus-derriere"));
    }

    // --- se connecter d'avance -----------------------------------------------------------------------------------------------
    public static void approcher(String adresse, Connection de) {
        if (perime(de)) return; Prete q = p; if (q != null && q.adresse.equals(adresse)) { q.vu = maintenant(); return; } if (q != null && q.franchir || maintenant() < repos || enCours) return;
        if (q != null) lacher(q, "une autre porte"); ouvrir(adresse);
    }
    /** Un mot du monde qu'on vient de quitter, encore dans la file : le suivre ouvrirait une deuxième partie là où il est déjà. */
    private static boolean perime(Connection de) { var l = Minecraft.getInstance().getConnection(); return l == null || l.getConnection() != de; }
    private static Prete ouvrir(String adresse) {
        MinecraftServer s = Seuil.derriere; boolean moi = s != null && adresse.equals("lien:" + Multivers.publique()); Prete q = new Prete(adresse, moi); p = q; Minecraft mc = Minecraft.getInstance();
        Thread.ofVirtual().start(() -> { try {
            Connection c; String hote; int port = 0;
            if (moi) { if (canalDe != s) { canal = s.getConnection().startMemoryChannel(); canalDe = s; } hote = canal.toString(); q.c = c = Connection.connectToLocalServer(canal); }
            else {
                InetSocketAddress a = adresse.startsWith("lien:") ? new InetSocketAddress("127.0.0.1", Maison.port(adresse.substring(5))) : ServerNameResolver.DEFAULT.resolveAddress(ServerAddress.parseString(adresse)).map(ResolvedServerAddress::asInetSocketAddress).orElseThrow(() -> new java.io.IOException("adresse inconnue"));
                hote = a.getHostName(); port = a.getPort(); q.c = c = new Connection(PacketFlow.CLIENTBOUND); Connection.connect(a, mc.options.useNativeTransport(), c).syncUninterruptibly();
            }
            if (p != q) { c.disconnect(Component.literal("plus besoin")); return; }
            c.initiateServerboundPlayConnection(hote, port, new ClientHandshakePacketListenerImpl(c, mc, moi ? null : new ServerData("Nexus", adresse, ServerData.Type.OTHER), null, false, null, x -> { }, null) { @Override public void onDisconnect(DisconnectionDetails d) { coupe(c, d); } });
            c.send(new ServerboundHelloPacket(mc.getUser().getName(), mc.getUser().getProfileId()));
        } catch (Exception e) { mc.execute(() -> { if (p == q) rate(q, e.toString()); }); } }); return q;
    }
    /** L'autre serveur a fini de se présenter : il attend sur le seuil. Une connexion ordinaire continue tout droit. */
    public static void attente(IPayloadContext x) {
        Prete q = p; if (q == null || q.c != x.connection()) { x.reply(new Reseau.Franchir(Seuil.poche(moi()))); return; } q.seuil = x; q.pret = maintenant(); JOURNAL.info("Prêt à passer chez {} : {} ms de préparation", q.adresse, q.pret - q.debut); if (q.franchir) entrer(q);
    }
    private static UUID moi() { return Minecraft.getInstance().getUser().getProfileId(); }
    public static void sac(byte[] b) { Seuil.ranger(moi(), b); }
    /** Il a traversé : on y va, avec son sac. */
    public static void partir(Reseau.Partir m, Connection de) {
        if (perime(de)) return; sac(m.sac()); Prete q = p; if (q == null || !q.adresse.equals(m.adresse())) { if (q != null) lacher(q, "ailleurs"); q = ouvrir(m.adresse()); } q.base = new Vec3(m.x(), m.y(), m.z()); q.franchir = true; q.demande = maintenant(); if (q.seuil != null) entrer(q);
    }
    private static void entrer(Prete q) { if (q.parti) return; q.parti = true; q.seuil.reply(new Reseau.Franchir(Seuil.poche(moi()))); }

    /** Sur le fil du réseau : ce qui arrive avant la bascule attend, dans l'ordre. */
    public static boolean retenir(Connection c, Packet<?> x) {
        Prete q = p; if (q == null || q.c != c || !q.retient || !(c.getPacketListener() instanceof ClientPacketListener)) return false;
        if (x instanceof ClientboundDisconnectPacket) return false;
        if (x instanceof ClientboundKeepAlivePacket k) { c.send(new ServerboundKeepAlivePacket(k.getId())); return true; } if (x instanceof ClientboundPingPacket k) { c.send(new ServerboundPongPacket(k.getId())); return true; }
        // le serveur n'envoie la suite du terrain que si on lui dit qu'on a reçu le début
        if (x instanceof ClientboundChunkBatchStartPacket) return true; if (x instanceof ClientboundChunkBatchFinishedPacket) { c.send(new ServerboundChunkBatchReceivedPacket(64)); return true; }
        synchronized (q.file) { if (!q.retient) return false; q.file.add(x); } if (q.entre == 0) q.entre = maintenant(); if (terrain(x)) q.terrains++; return true;
    }

    /** Un terrain, seul, avec ses lumières (NeoForge) ou emballé pour une autre dimension (Immersive Portals). */
    private static boolean terrain(Packet<?> x) {
        if (x instanceof ClientboundLevelChunkWithLightPacket) return true; if (x instanceof ClientboundBundlePacket b) { for (var y : b.subPackets()) if (terrain(y)) return true; return false; }
        return x instanceof ClientboundCustomPayloadPacket c && c.payload().getClass().getName().endsWith("PacketRedirection$Payload") && String.valueOf(contenu(c.payload())).contains("LevelChunkWithLight");
    }
    private static java.lang.reflect.Method paquet;
    private static Object contenu(Object r) { try { if (paquet == null) paquet = r.getClass().getMethod("packet"); Object x = paquet.invoke(r); return x == null ? null : x.getClass().getSimpleName(); } catch (ReflectiveOperationException e) { return null; }
    }

    // --- ce qui rate -----------------------------------------------------------------------------------------------------------
    /** true : on s'en occupe, le jeu ne ferme rien. */
    public static boolean coupe(Connection c, DisconnectionDetails d) {
        Prete q = p; if (q != null && q.c == c) { Minecraft.getInstance().execute(() -> { if (p == q) rate(q, d.reason().getString()); }); return true; }
        // le serveur où il est s'éteint ou le renvoie, et son monde tourne toujours : il rentre
        Minecraft mc = Minecraft.getInstance(); if (Seuil.derriere == null || rentre || mc.player == null || mc.getConnection() == null || mc.getConnection().getConnection() != c) return false;
        JOURNAL.info("Coupé ({}) : retour dans son monde", d.reason().getString()); mc.gui.getChat().addMessage(d.reason()); if (q != null) lacher(q, "coupé"); rentre = true; Prete r = ouvrir("lien:" + Multivers.publique()); r.franchir = true; r.demande = maintenant(); return true;
    }
    private static void lacher(Prete q, String pourquoi) { if (p == q) p = null; if (q.c != null) q.c.disconnect(Component.literal(pourquoi)); }
    private static void rate(Prete q, String pourquoi) {
        JOURNAL.info("Passage chez {} raté : {}", q.adresse, pourquoi); lacher(q, pourquoi); repos = maintenant() + 3000; Minecraft mc = Minecraft.getInstance(); if (!q.franchir) return;
        if (rentre) { rentre = false; mc.disconnect(new net.minecraft.client.gui.screens.DisconnectedScreen(new net.minecraft.client.gui.screens.TitleScreen(), Component.translatable("disconnect.lost"), Component.literal(pourquoi))); return; }
        if (mc.getConnection() != null) PacketDistributor.sendToServer(new Reseau.Rate()); if (mc.player != null) mc.player.displayClientMessage(Component.literal("Le passage n'a pas tenu : " + pourquoi), true);
    }
    /** On quitte pour de bon. */
    public static void quitter(Minecraft mc) {
        if (enCours) return; rentre = false; Prete q = p; if (q != null) lacher(q, "quitte"); MinecraftServer s = Seuil.derriere; if (s == null) return; JOURNAL.info("Le monde resté derrière se ferme"); s.halt(false); mc.singleplayerServer = (IntegratedServer) s; Seuil.derriere = null;
    }

    private static void tour() {
        Prete q = p; if (q == null) return; Connection c = q.c; if (c != null && !enCours) { if (c.isConnected()) { q.branchee = true; c.tick(); } else if (q.branchee) c.handleDisconnection(); } if (p != q) return; long t = maintenant();
        if (!q.franchir && t - q.vu > 6000) lacher(q, "il s'est éloigné"); else if (q.franchir && t - q.demande > 15_000) rate(q, "là-bas ne répond pas");
    }

    // --- basculer ---------------------------------------------------------------------------------------------------------------
    public static boolean enCours() { return enCours; }
    /** « Nouvelles recettes », « messages non vérifiés » : pas à chaque porte. */
    public static boolean sansToast() { return enCours || maintenant() < sansToast; }
    private static RenderTarget tenue; private static Veilleur oeil; private static long depuis, derniere, pire, avant, sansToast; private static int images; private static String bilan = "";
    /** Une image vient d'être finie. */
    private static void image() {
        Minecraft mc = Minecraft.getInstance(); Prete q = p; if (q != null && oeil == null) oeil = new Veilleur("Image arrêtée", Thread.currentThread(), () -> p == null && depuis == 0, 8, 40, 250); if (oeil != null) oeil.bat(); long t = maintenant(), trou = t - derniere; derniere = t; if (q == null || q.franchir && q.entre == 0 && !q.vuPartir) { if (q != null) { avant = pire; q.vuPartir = true; } pire = 0; } else if (trou > pire) pire = trou;
        if (depuis > 0) {
            images++; boolean dessine = mc.level == null || images > 1 && mc.player != null && mc.levelRenderer.isSectionCompiled(mc.player.blockPosition()) && (t - depuis > 200 || mc.levelRenderer.hasRenderedAllSections());
            if (!dessine && t - depuis < IMAGE_MAX) { copier(tenue, mc.getMainRenderTarget()); return; }
            JOURNAL.info("{}, image arrêtée {} ms ({} images)", bilan, t - depuis, images); depuis = 0; return;
        }
        if (q != null && q.parti && q.entre > 0 && (q.terrains >= TERRAINS || t - q.entre > ATTENTE)) basculer(mc, q);
    }
    private static void copier(RenderTarget de, RenderTarget vers) {
        GlStateManager._glBindFramebuffer(36008, de.frameBufferId); GlStateManager._glBindFramebuffer(36009, vers.frameBufferId); GlStateManager._glBlitFrameBuffer(0, 0, de.width, de.height, 0, 0, vers.width, vers.height, 16384, 9728); Minecraft.getInstance().getMainRenderTarget().bindWrite(false);
    }
    private static void basculer(Minecraft mc, Prete q) {
        long t0 = maintenant(); RenderTarget ecran = mc.getMainRenderTarget(); if (tenue == null) tenue = new TextureTarget(ecran.width, ecran.height, false, Minecraft.ON_OSX); else if (tenue.width != ecran.width || tenue.height != ecran.height) tenue.resize(ecran.width, ecran.height, Minecraft.ON_OSX); copier(ecran, tenue);
        LocalPlayer j = mc.player; ClientPacketListener vieux = mc.getConnection(); Vec3 ici = j.position(), elan = j.getDeltaMovement(); float yaw = j.getYRot(), pitch = j.getXRot(); boolean court = j.isSprinting(), sol = j.onGround(); int n;
        enCours = true;
        try {
            if (mc.screen != null) mc.setScreen(null); net.neoforged.neoforge.client.ClientHooks.firePlayerLogout(mc.gameMode, null);
            if (mc.singleplayerServer != null) { Catalogue.sortir(); Seuil.derriere = mc.singleplayerServer; mc.singleplayerServer = null; mc.isLocalServer = false; }
            vieux.getConnection().disconnect(Component.literal("passé par une porte")); vieux.close();
            if (q.chezMoi) { mc.singleplayerServer = (IntegratedServer) Seuil.derriere; mc.isLocalServer = true; Seuil.derriere = null; }
            mc.gameRenderer.resetData(); mc.gui.getBossOverlay().reset(); mc.hitResult = null; mc.crosshairPickEntity = null; mc.cameraEntity = null; mc.player = null; mc.gameMode = null; n = q.file.size(); if (System.getProperty("nexus.essai.voyage") != null) { Map<String, Integer> h = new TreeMap<>(); synchronized (q.file) { q.file.forEach(x -> h.merge(x instanceof ClientboundCustomPayloadPacket y ? y.payload().type().id().toString() : x.getClass().getSimpleName(), 1, Integer::sum)); } JOURNAL.info("Reçu d'avance : {}", h); }
            ClientPacketListener neuf = (ClientPacketListener) q.c.getPacketListener();
            while (true) { Packet<?> x; synchronized (q.file) { x = q.file.poll(); if (x == null) { q.retient = false; break; } } long a = maintenant(); if (neuf.shouldHandleMessage(x)) traiter(x, neuf); long b = maintenant() - a; if (b > 8 && System.getProperty("nexus.essai.voyage") != null) JOURNAL.info("  {} ms : {}", b, x instanceof ClientboundCustomPayloadPacket y ? y.payload().type().id() : x.getClass().getSimpleName()); }
            LocalPlayer k = mc.player; if (k == null) throw new IllegalStateException("pas de joueur là-bas");
            Vec3 d = q.base == null ? Vec3.ZERO : ici.subtract(q.base), v = k.position(); if (d.lengthSqr() < 400 && mc.level.noCollision(k, k.getBoundingBox().move(d).deflate(.02))) v = v.add(d);
            if (q.base != null) { k.moveTo(v.x, v.y, v.z, yaw, pitch); k.setYHeadRot(yaw); k.setYBodyRot(yaw); k.yHeadRotO = yaw; k.yBodyRotO = yaw; k.setDeltaMovement(elan); k.setSprinting(court); k.setOnGround(sol); }
        } catch (Throwable e) {
            JOURNAL.error("Bascule vers {}", q.adresse, e); p = null; enCours = false; rentre = false; depuis = 0; mc.disconnect(new net.minecraft.client.gui.screens.DisconnectedScreen(new net.minecraft.client.gui.screens.TitleScreen(), Component.translatable("disconnect.lost"), Component.literal("Le passage a cassé : " + e))); return;
        }
        p = null; enCours = false; rentre = false; sansToast = maintenant() + 3000; mc.getMainRenderTarget().bindWrite(false); long t = maintenant(); depuis = t0; images = 0;
        bilan = "Passage chez " + q.adresse + " : préparé " + (q.pret > 0 && q.pret <= q.demande ? "d'avance" : (q.pret - q.demande) + " ms trop tard") + ", entré en " + (q.entre - q.demande) + " ms, terrain attendu " + (t0 - q.entre) + " ms (" + q.terrains + "), " + n + " messages lus en " + (t - t0) + " ms, plus long arrêt en préparant " + avant + " ms, en attendant " + pire + " ms";
    }
    @SuppressWarnings("unchecked") private static <T extends PacketListener> void traiter(Packet<T> x, PacketListener l) { x.handle((T) l); }
    /** À la place de Minecraft.setLevel : ni écran, ni silence. */
    public static boolean poser(Minecraft mc, ClientLevel l) {
        if (!enCours) return false; if (mc.level != null) net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(new net.neoforged.neoforge.event.level.LevelEvent.Unload(mc.level));
        for (SoundSource s : List.of(SoundSource.AMBIENT, SoundSource.WEATHER, SoundSource.NEUTRAL, SoundSource.HOSTILE)) mc.getSoundManager().stop(null, s); mc.level = l; mc.updateLevelInEngines(l); return true;
    }

    // --- ce qui n'a pas changé ne se refait pas -----------------------------------------------------------------------------------
    public static boolean memesRecettes(RecipeManager m) {
        int h = 1; for (var r : m.getOrderedRecipes()) { h = h * 31 + r.id().hashCode(); h = h * 31 + r.value().getClass().getName().hashCode(); } boolean pareil = h == recettes; recettes = h; return enCours && pareil;
    }
    public static boolean memesEtiquettes(Map<ResourceKey<? extends Registry<?>>, TagNetworkSerialization.NetworkPayload> m, RegistryAccess a) {
        for (var e : m.entrySet()) { Registry<?> l = BuiltInRegistries.REGISTRY.get(e.getKey().location()); if (l != null && !pareil(l, e.getValue())) return false; } return true;
    }
    private static <T> boolean pareil(Registry<T> l, TagNetworkSerialization.NetworkPayload x) {
        int[] n = {0}; boolean[] ok = {true}; l.getTags().forEach(t -> { n[0]++; var i = x.tags.get(t.getFirst().location()); if (i == null || i.size() != t.getSecond().size()) { ok[0] = false; return; } int k = 0; for (Holder<T> h : t.getSecond()) if (l.getId(h.value()) != i.getInt(k++)) { ok[0] = false; return; } }); return ok[0] && n[0] == x.tags.size();
    }
    private Bascule() {}
}
