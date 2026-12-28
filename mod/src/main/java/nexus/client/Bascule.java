package nexus.client;

import java.net.*;
import java.util.*;
import net.minecraft.client.*;
import net.minecraft.client.multiplayer.*;
import net.minecraft.client.multiplayer.resolver.*;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LevelRenderer;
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
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.*;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import nexus.*;

/**
 * Passer d'un serveur à l'autre sans écran et sans image arrêtée. Près d'une porte, une deuxième connexion s'ouvre et s'arrête sur le seuil. Le sac reçu là-bas, on y entre pendant que le
 * monde d'ici continue d'être joué et dessiné : à chaque image, quelques millisecondes servent à construire l'autre à côté (Monde), terrains prêts à dessiner compris. Quand il est prêt, et pas
 * avant, on échange les deux entre deux images. L'ancien se défait ensuite, un morceau par image.
 */
public final class Bascule {
    private static final org.slf4j.Logger JOURNAL = com.mojang.logging.LogUtils.getLogger();
    /** Ce qu'on prend à chaque image pour construire l'autre monde : un quart de sa durée, entre ces deux bornes (ms). */
    private static final double MOINS = 2, PLUS = 8;

    static final class Prete {
        final String adresse; final boolean chezMoi; volatile Connection c; volatile IPayloadContext seuil; volatile boolean retient = true, franchir, parti, branchee; final ArrayDeque<Packet<?>> file = new ArrayDeque<>();
        volatile long debut = maintenant(), vu = debut, pret, demande, entre; volatile int terrains; Vec3 base;
        /** Ce qu'on construit ; où le serveur l'a mis, où il en est. */ Monde monde; Vec3 la, ou; int calme, tour, envois; boolean presse, bref, part; byte[] billet = {}; volatile Connection vieille; volatile int moi; final List<Packet<?>> tard = new ArrayList<>(); long lu, echange; double pire; String morceau = "";
        Prete(String a, boolean moi) { adresse = a; chezMoi = moi; }
    }
    private static volatile Prete p, suite; private static boolean enCours, rentre; static LevelRenderer reserve; private static int larg, haut; static final ArrayDeque<Runnable> ruines = new ArrayDeque<>(); private static long repos; private static int recettes;
    private static MinecraftServer canalDe; private static SocketAddress canal;
    static long maintenant() { return System.nanoTime() / 1_000_000; }

    static void brancher(IEventBus jeu) {
        jeu.addListener((ClientTickEvent.Pre e) -> touches(Minecraft.getInstance())); jeu.addListener((InputEvent.InteractionKeyMappingTriggered e) -> { if (enRoute()) e.setCanceled(true); });
        jeu.addListener((ClientTickEvent.Post e) -> { tour(); Escale.tour(); }); jeu.addListener((RenderFrameEvent.Post e) -> { long a = System.nanoTime(); image(); travail = Math.max(travail, System.nanoTime() - a); });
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
        MinecraftServer s = Seuil.derriere; boolean moi = s != null && adresse.equals("lien:" + Multivers.publique()); Prete q = new Prete(adresse, moi); p = q; if (bilan == null) Fluidite.recommencer(); Minecraft mc = Minecraft.getInstance();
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
        Prete q = p; if (q == null || q.c != x.connection()) { x.reply(new Reseau.Franchir(new byte[0], Seuil.poche(moi()))); return; } q.seuil = x; q.pret = maintenant(); listes(x); JOURNAL.info("Prêt à passer chez {} : {} ms de préparation", q.adresse, q.pret - q.debut); if (q.franchir) entrer(q);
    }
    /** Les listes de là-bas (biomes, sorts, dimensions…) : des centaines de fichiers à relire, que le jeu lisait d'un coup sur le fil du dessin une fois la porte passée. Ici, à côté, dès l'approche. */
    private static final Map<RegistryDataCollector, java.util.concurrent.CompletableFuture<RegistryAccess>> LISTES = Collections.synchronizedMap(new WeakHashMap<>());
    private static void listes(IPayloadContext x) {
        if (Boolean.getBoolean("nexus.essai.sanslistes") || !(x.listener() instanceof ClientConfigurationPacketListenerImpl l) || l.registryDataCollector.contentsCollector == null) return; var c = l.registryDataCollector; var f = new java.util.concurrent.CompletableFuture<RegistryAccess>(); LISTES.put(c, f);
        Thread t = new Thread(() -> { long a = System.nanoTime(); try { f.complete(l.runWithResources(r -> c.contentsCollector.loadRegistries(r, ClientRegistryLayer.createRegistryAccess().getAccessForLoading(ClientRegistryLayer.REMOTE)))); if (ESSAI) JOURNAL.info("  listes lues à côté en {} ms", (System.nanoTime() - a) / 1_000_000); } catch (Throwable e) { f.completeExceptionally(e); } }, "nexus-listes"); t.setDaemon(true); t.setPriority(Thread.MIN_PRIORITY + 1); t.start();
    }
    /** mixin/ListesMixin. null : pas lues d'avance, ou mal ; le jeu les lit lui-même. */
    public static RegistryAccess listes(RegistryDataCollector c) { var f = LISTES.remove(c); if (f == null) return null; try { return f.get(10, java.util.concurrent.TimeUnit.SECONDS); } catch (Exception e) { JOURNAL.warn("Listes à relire : {}", e.toString()); return null; } }
    private static UUID moi() { return Minecraft.getInstance().getUser().getProfileId(); }
    public static void pris(String cle) { Seuil.pris(moi(), cle); }
    /** Il a traversé : on y va, avec son billet. */
    public static void partir(Reseau.Partir m, Connection de) {
        if (perime(de)) return; Prete q = p; if (q == null || !q.adresse.equals(m.adresse())) { if (q != null) lacher(q, "ailleurs"); q = ouvrir(m.adresse()); } q.base = new Vec3(m.x(), m.y(), m.z()); q.billet = m.billet(); q.franchir = true; q.demande = maintenant(); partant(q); if (q.seuil != null) entrer(q);
    }
    private static void entrer(Prete q) { if (q.parti) return; q.parti = true; q.seuil.reply(new Reseau.Franchir(q.billet, Seuil.poche(moi()))); }

    // --- ses mains, pendant qu'il part --------------------------------------------------------------------------------------------
    /** Il n'est déjà plus vraiment ici : jusqu'à l'échange il ne jette, ne pose et n'ouvre rien (Passager, côté serveur). */
    private static void partant(Prete q) { Minecraft mc = Minecraft.getInstance(); q.part = true; if (mc.screen instanceof net.minecraft.client.gui.screens.inventory.AbstractContainerScreen) mc.player.closeContainer(); }
    /** La connexion d'avance attend sur le seuil de l'autre serveur, ses listes lues (Voile). */
    static boolean prete() { Prete q = p; return q != null && q.pret > 0 && (LISTES.isEmpty() || LISTES.values().stream().allMatch(java.util.concurrent.CompletableFuture::isDone)); }
    /** Entre le départ et l'échange. */
    static boolean enRoute() { Prete q = p; return q != null && q.part; }
    private static int vues, vides; // pour les essais
    private static void touches(Minecraft mc) { if (!enRoute()) return; while (mc.options.keyDrop.consumeClick()) { } while (mc.options.keyInventory.consumeClick()) { } while (mc.options.keySwapOffhand.consumeClick()) { } }

    /** Sur le fil du réseau : ce qui arrive avant la bascule attend, dans l'ordre. */
    public static boolean retenir(Connection c, Packet<?> x) {
        if (Escale.retenir(c, x)) return true;
        Prete q = p; if (q == null || q.c != c) q = suite; if (q == null || q.c != c || !q.retient || !(c.getPacketListener() instanceof ClientPacketListener)) return false;
        if (x instanceof ClientboundDisconnectPacket) return false;
        if (x instanceof ClientboundKeepAlivePacket k) { c.send(new ServerboundKeepAlivePacket(k.getId())); return true; } if (x instanceof ClientboundPingPacket k) { c.send(new ServerboundPongPacket(k.getId())); return true; }
        // le serveur n'envoie la suite du terrain que si on lui dit qu'on a reçu le début
        if (x instanceof ClientboundChunkBatchStartPacket) return true; if (x instanceof ClientboundChunkBatchFinishedPacket) { c.send(new ServerboundChunkBatchReceivedPacket(q == suite ? 12 : 64)); return true; }
        synchronized (q.file) { if (!q.retient) return false; q.file.add(x); } if (q.entre == 0) q.entre = maintenant(); if (terrain(x)) q.terrains++; return true;
    }

    /** Un terrain, seul, avec ses lumières (NeoForge) ou emballé pour une autre dimension (Immersive Portals). */
    static boolean terrain(Packet<?> x) {
        if (x instanceof ClientboundLevelChunkWithLightPacket) return true; if (x instanceof ClientboundBundlePacket b) { for (var y : b.subPackets()) if (terrain(y)) return true; return false; }
        return x instanceof ClientboundCustomPayloadPacket c && c.payload().getClass().getName().endsWith("PacketRedirection$Payload") && String.valueOf(contenu(c.payload())).contains("LevelChunkWithLight");
    }
    private static java.lang.reflect.Method paquet;
    private static Object contenu(Object r) { try { if (paquet == null) paquet = r.getClass().getMethod("packet"); Object x = paquet.invoke(r); return x == null ? null : x.getClass().getSimpleName(); } catch (ReflectiveOperationException e) { return null; }
    }

    // --- ce qui rate -----------------------------------------------------------------------------------------------------------
    /** true : on s'en occupe, le jeu ne ferme rien. */
    public static boolean coupe(Connection c, DisconnectionDetails d) {
        if (Escale.coupe(c, d)) return true;
        Prete q = p; if (q != null && q.c == c) { Minecraft.getInstance().execute(() -> { if (p == q) rate(q, d.reason().getString()); }); return true; }
        // le monde qu'il quitte tombe pendant qu'on prépare l'autre, où il est déjà : on finit d'y aller
        Minecraft mc = Minecraft.getInstance(); if (q != null && q.parti && mc.getConnection() != null && mc.getConnection().getConnection() == c) { JOURNAL.info("Le monde quitté s'est coupé pendant le passage : on continue"); q.presse = true; Seuil.tombe = mc.singleplayerServer; return true; }
        // le serveur où il est s'éteint ou le renvoie, et son monde tourne toujours : il rentre
        if (Seuil.derriere == null || !Seuil.derriere.isRunning() || rentre || mc.player == null || mc.getConnection() == null || mc.getConnection().getConnection() != c) return false;
        JOURNAL.info("Coupé ({}) : retour dans son monde", d.reason().getString()); mc.gui.getChat().addMessage(d.reason()); if (q != null) lacher(q, "coupé"); rentre = true; Prete r = ouvrir("lien:" + Multivers.publique()); r.franchir = true; r.demande = maintenant(); partant(r); return true;
    }
    private static void lacher(Prete q, String pourquoi) { if (p == q) p = null; if (q.c != null) { q.c.disconnect(Component.literal(pourquoi)); if (q.monde != null && q.c.getPacketListener() instanceof ClientPacketListener l) l.close(); } if (q.monde != null) { ruines.addAll(q.monde.ruines(d -> reserve = d)); q.monde = null; } }
    private static void rate(Prete q, String pourquoi) {
        JOURNAL.info("Passage chez {} raté : {}", q.adresse, pourquoi); lacher(q, pourquoi); repos = maintenant() + 3000; Minecraft mc = Minecraft.getInstance(); if (!q.franchir) return;
        if (q.presse && !rentre && Seuil.derriere != null && Seuil.derriere.isRunning()) { rentre = true; Prete r = ouvrir("lien:" + Multivers.publique()); r.franchir = true; r.demande = maintenant(); partant(r); return; }
        if (rentre || q.presse) { rentre = false; mc.disconnect(new net.minecraft.client.gui.screens.DisconnectedScreen(new net.minecraft.client.gui.screens.TitleScreen(), Component.translatable("disconnect.lost"), Component.literal(pourquoi))); return; }
        if (mc.getConnection() != null) PacketDistributor.sendToServer(new Reseau.Rate()); if (mc.player != null) mc.player.displayClientMessage(Component.literal("Le passage n'a pas tenu : " + pourquoi), true);
    }
    /** On quitte pour de bon. */
    public static void quitter(Minecraft mc) {
        if (enCours) return; Escale.quitter(); rentre = false; Prete q = p; if (q != null) lacher(q, "quitte"); suite = null; MinecraftServer s = Seuil.derriere; if (s == null) return; JOURNAL.info("Le monde resté derrière se ferme"); s.halt(false); mc.singleplayerServer = (IntegratedServer) s; Seuil.derriere = null;
    }

    private static void tour() {
        Prete q = p; if (q == null) return; Connection c = q.c; if (c != null && !enCours) { if (c.isConnected()) { q.branchee = true; c.tick(); } else if (q.branchee) c.handleDisconnection(); } if (p != q) return; long t = maintenant();
        if (!q.franchir && t - q.vu > 6000) lacher(q, "il s'est éloigné"); else if (q.franchir && (q.entre == 0 && t - q.demande > 15_000 || q.entre > 0 && t - q.entre > (enRetard(q) ? 90_000 : 30_000))) rate(q, "là-bas ne répond pas"); if (p == q && q.monde != null && q.monde.joueur != null) vivre(q);
    }

    /** Tout est reçu ou presque, c'est ce jeu qui n'a pas fini de lire : il avance, on ne lui coupe pas le passage. */
    private static boolean enRetard(Prete q) { synchronized (q.file) { return q.file.size() > 20; } }

    // --- construire l'autre monde à côté ----------------------------------------------------------------------------------------
    /** On lit les messages d'un autre monde que celui qu'on joue, ou on échange les deux. */
    public static boolean enCours() { return enCours; }
    /** On construit : rien de ce qu'on lit ne doit se voir encore. */
    public static boolean prepare() { return Seuil.prepare; }
    /** « Nouvelles recettes », « messages non vérifiés » : pas à chaque porte. */
    public static boolean sansToast() { return enCours || maintenant() < sansToast; }
    /** En quittant un monde : ce bloc en était (ceux de l'autre, déjà chargés, restent). */
    static boolean reste(net.minecraft.world.level.block.entity.BlockEntity b) { Prete q = p; return !enCours || q == null || q.monde == null || b.getLevel() != q.monde.level; }
    private static Veilleur oeil; private static long sansToast, fini, travail; private static String bilan;
    private static final boolean ESSAI = System.getProperty("nexus.essai.voyage") != null; /** Pour les essais : une fois l'échange fait, la file attend encore ce temps (ms), comme sur un PC lent. */ private static final long TENIR = Long.getLong("nexus.essai.file", 0);

    /**
     * En changeant de dimension, le jeu dessine de force une image au milieu de la lecture du message : le joueur est encore dans l'ancienne, le nouveau monde n'est pas encore posé. Lire la suite de la file (la place
     * d'arrivée) ou échanger à ce moment-là laissait le joueur dans un monde et le jeu dans un autre : plantage. Cette image-là ne fait donc rien, la suivante reprend.
     */
    private static int forcees; static boolean forcee() { return forcees > 0; } public static void forcer(boolean debut) { forcees = Math.max(0, forcees + (debut ? 1 : -1)); }
    /** Une image vient d'être finie : le reste de son temps sert à l'autre monde. */
    private static void image() {
        if (forcees > 0) return;
        Minecraft mc = Minecraft.getInstance(); Prete q = p; long t = maintenant(); if (mc.level == null || mc.player == null) { Fluidite.rien(); Fondu.oublier(); suite = null; bilan = null; if (q == null && !ruines.isEmpty()) ruines.poll().run(); return; }
        boolean calme = q == null && suite == null && ruines.isEmpty() && bilan == null; float image = Fluidite.image(calme ? -1 : q == null || bilan != null && q.demande == 0 ? 2 : q.demande == 0 ? 0 : 1);
        if (ESSAI) { if (enRoute()) { vues++; if (mc.player.getMainHandItem().isEmpty()) vides++; } else vues = vides = 0; }
        // le deuxième dessin se fabrique en entrant dans un monde, quand tout se charge : à la porte, il est déjà là
        if (calme) { oeil = eteindre(oeil); if (reserve == null) { reserve = dessin(mc); Tampons.davance(); } travail = 0; return; }
        if (bilan != null && t - fini > 2000 && ruines.isEmpty() || bilan != null && q != null && q.demande > 0) { JOURNAL.info("{}, au plus {} ms de travail dans une image | {}", bilan, travail / 1_000_000, Fluidite.bilan()); bilan = null; Fluidite.recommencer(); travail = 0; }
        if (oeil == null) oeil = new Veilleur("Image arrêtée", Thread.currentThread(), () -> false, 8, 40, 100); oeil.bat(); long fin = System.nanoTime() + (long) (Math.clamp(image * .25, MOINS, PLUS) * (q != null && q.presse ? 3 : 1) * 1e6);
        if (suite != null) { if (t - fini >= TENIR) vider(suite, fin); return; }
        if (q != null && q.entre > 0) { try { construire(mc, q, fin); } catch (Throwable e) { JOURNAL.error("Préparer {}", q.adresse, e); Seuil.prepare = false; enCours = false; if (p == q) rate(q, "il n'a pas pu être préparé"); return; } if (p == q && pret(mc, q)) echanger(mc, q); return; }
        if (!ruines.isEmpty()) { chrono("ranger", ruines.poll()); return; }
        if (q != null && q.seuil != null && reserve == null) { chrono("dessin", () -> reserve = dessin(mc)); return; }
    }
    private static Veilleur eteindre(Veilleur v) { if (v != null) v.fini(); return null; }
    private static void chrono(String quoi, Runnable r) { long a = System.nanoTime(); r.run(); double ms = (System.nanoTime() - a) / 1e6; if (ms > 8 && ESSAI) JOURNAL.info("  {} ms : {}", Math.round(ms), quoi); Prete q = p != null ? p : suite; if (q != null && ms > q.pire) { q.pire = ms; q.morceau = quoi; } }
    /** Le jeu n'a qu'un dessin de terrains ; il en faut deux, qui servent à tour de rôle. */
    static LevelRenderer dessin(Minecraft mc) {
        LevelRenderer d = new LevelRenderer(mc, mc.getEntityRenderDispatcher(), mc.getBlockEntityRenderDispatcher(), mc.renderBuffers()); d.onResourceManagerReload(mc.getResourceManager());
        if (mc.getResourceManager() instanceof net.minecraft.server.packs.resources.ReloadableResourceManager m) m.registerReloadListener(d); larg = mc.getWindow().getWidth(); haut = mc.getWindow().getHeight(); return d;
    }
    private static String nom(Packet<?> x) { return x instanceof ClientboundCustomPayloadPacket y ? y.payload().type().id().toString() : x.getClass().getSimpleName(); }
    private static void construire(Minecraft mc, Prete q, long fin) {
        if (q.monde == null) {
            if (!ruines.isEmpty()) { chrono("ranger", ruines.poll()); return; } if (reserve == null) { chrono("dessin", () -> reserve = dessin(mc)); return; }
            if (larg != mc.getWindow().getWidth() || haut != mc.getWindow().getHeight()) { larg = mc.getWindow().getWidth(); haut = mc.getWindow().getHeight(); reserve.resize(larg, haut); }
            q.monde = Monde.neuf(reserve, q.chezMoi ? (IntegratedServer) Seuil.derriere : null); reserve = null;
        }
        LocalPlayer j = mc.player; float yaw = j.getYRot(), pitch = j.getXRot(); ClientPacketListener neuf = (ClientPacketListener) q.c.getPacketListener();
        dedans(mc, q, () -> {
            int n = 0; do { Packet<?> x; synchronized (q.file) { x = q.file.poll(); } if (x == null) break; n++; if (x instanceof ClientboundLoginPacket e) mc.options.setServerRenderDistance(e.chunkRadius()); if (inutile(x)) continue; if (attendra(x)) q.tard.add(x); if (partir(x)) q.bref = true; if (attendra(x) && !doublement(x)) continue; if (terrain(x)) q.calme = 0; lire(q, x, neuf); } while (System.nanoTime() < fin); q.lu += n;
            LocalPlayer k = mc.player; if (k == null || mc.level == null || q.la == null) return; Vec3 v = q.ou == null ? q.la : q.ou;
            chrono("lumières", () -> { mc.level.pollLightUpdates(); mc.level.getChunkSource().getLightEngine().runLightUpdates(); }); if (System.nanoTime() > fin && ++q.envois % 3 != 0) return;
            chrono("terrains", () -> viser(mc, k, v, yaw + 90 * (q.tour++ % 4), pitch));
            if (mc.levelRenderer.hasRenderedAllSections() && mc.level.isLightUpdateQueueEmpty()) q.calme++; else q.calme = 0;
        });
    }
    static void dedans(Minecraft mc, Prete q, Runnable r) { Seuil.chezLui = mc.singleplayerServer != null; enCours = true; Seuil.prepare = true; try { q.monde.avec(r); } finally { Seuil.prepare = false; enCours = false; mc.gameRenderer.lightTexture().updateLightTexture = true; mc.getMainRenderTarget().bindWrite(true); } }
    static void lire(Prete q, Packet<?> x, ClientPacketListener l) {
        if (!l.shouldHandleMessage(x)) return; chrono(nom(x), () -> { try { traiter(x, l); } catch (net.minecraft.server.RunningOnDifferentThreadException e) { throw e; } catch (RuntimeException e) { if (x instanceof ClientboundLoginPacket) throw e; erreur(x, l, e); } }); LocalPlayer k = Minecraft.getInstance().player;
        // sa place là-bas ; s'il est corrigé en route, on repart de là
        if (x instanceof ClientboundPlayerPositionPacket && k != null && Seuil.prepare) { if (q.la != null) q.base = null; q.la = k.position(); q.ou = null; }
    }
    /** Un message illisible : comme le jeu d'habitude, il l'écrit au journal et continue. */
    @SuppressWarnings({"unchecked", "rawtypes"}) private static void erreur(Packet x, ClientPacketListener l, RuntimeException e) { l.onPacketError(x, e); }
    /** Le monde à préparer se regarde des quatre côtés : ses terrains se construisent sur d'autres fils, et partent à la carte graphique par petits paquets. */
    static void viser(Minecraft mc, LocalPlayer k, Vec3 v, float yaw, float pitch) {
        float y = k.getYRot(), x = k.getXRot(); k.moveTo(v.x, v.y, v.z, yaw, Math.clamp(pitch, -30, 30)); var c = mc.gameRenderer.mainCamera; if (!c.isInitialized()) for (int i = 0; i < 12; i++) { c.setup(mc.level, k, false, false, 1); c.tick(); } c.setup(mc.level, k, false, false, 1);
        var vue = new org.joml.Matrix4f().rotation(c.rotation().conjugate(new org.joml.Quaternionf())); mc.levelRenderer.prepareCullFrustum(c.getPosition(), vue, mc.gameRenderer.getProjectionMatrix(100)); var d = (nexus.mixin.DessinMixin) mc.levelRenderer; d.nexus$viser(c, mc.levelRenderer.getFrustum(), false, false); d.nexus$batir(c); k.setYRot(y); k.setXRot(x); k.yRotO = y; k.xRotO = x;
    }
    /** Un tour de jeu là-bas : ses mobs bougent, et le serveur nous y voit marcher du même pas qu'ici. */
    private static void vivre(Prete q) {
        Minecraft mc = Minecraft.getInstance(); LocalPlayer j = mc.player; if (j == null || q.la == null) return; Vec3 ici = j.position(); float yaw = j.getYRot(), pitch = j.getXRot(); boolean sol = j.onGround();
        try { dedans(mc, q, () -> {
            LocalPlayer k = mc.player; ClientLevel l = mc.level; if (k == null || l == null) return; for (var e : l.entitiesForRendering()) if (e != k && !e.isPassenger() && !e.isRemoved()) l.guardEntityTick(l::tickNonPassenger, e);
            if (q.base == null) { q.base = ici; return; } Vec3 v = q.la.add(ici.subtract(q.base)); if (v.equals(q.ou) || v.distanceToSqr(q.la) > 2500 || l.getChunkSource().getChunk(net.minecraft.util.Mth.floor(v.x) >> 4, net.minecraft.util.Mth.floor(v.z) >> 4, net.minecraft.world.level.chunk.status.ChunkStatus.FULL, false) == null) return;
            if (!l.noCollision(k, k.getDimensions(k.getPose()).makeBoundingBox(v).deflate(.02))) return; q.ou = v; k.moveTo(v.x, v.y, v.z, yaw, pitch); k.connection.send(new ServerboundMovePlayerPacket.PosRot(v.x, v.y, v.z, yaw, pitch, sol));
        }); } catch (Throwable e) { JOURNAL.error("Préparer {}", q.adresse, e); if (p == q) rate(q, "il n'a pas pu être préparé"); }
    }
    /** Bruits et étincelles d'un monde où il n'est pas encore : passés. */
    static boolean inutile(Packet<?> x) { return x instanceof ClientboundSoundPacket || x instanceof ClientboundSoundEntityPacket || x instanceof ClientboundStopSoundPacket || x instanceof ClientboundLevelParticlesPacket || x instanceof ClientboundLevelEventPacket; }
    /** Ce qui se voit ou touche à ce que le jeu n'a qu'une fois attend l'échange, dans l'ordre. */
    static boolean attendra(Packet<?> x) {
        return x instanceof ClientboundSystemChatPacket || x instanceof ClientboundPlayerChatPacket || x instanceof ClientboundDisguisedChatPacket || x instanceof ClientboundDeleteChatPacket || x instanceof ClientboundBossEventPacket || x instanceof ClientboundSetTitleTextPacket || x instanceof ClientboundSetSubtitleTextPacket || x instanceof ClientboundSetTitlesAnimationPacket
            || x instanceof ClientboundSetActionBarTextPacket || x instanceof ClientboundClearTitlesPacket || x instanceof ClientboundTabListPacket || x instanceof ClientboundOpenScreenPacket || x instanceof ClientboundContainerClosePacket || x instanceof ClientboundOpenBookPacket || x instanceof ClientboundOpenSignEditorPacket || x instanceof ClientboundHorseScreenOpenPacket || x instanceof ClientboundMapItemDataPacket
            || partir(x) || x instanceof ClientboundPlayerCombatKillPacket || x instanceof ClientboundGameEventPacket g && g.getEvent() == ClientboundGameEventPacket.WIN_GAME || x instanceof ClientboundCustomPayloadPacket c && c.payload().type().id().getNamespace().equals("nexus") && !(c.payload() instanceof Reseau.Apparence) && !(c.payload() instanceof Reseau.Pris);
    }
    /** Ce serveur l'envoie déjà ailleurs, ou veut tout reconfigurer : d'abord y être. */
    private static boolean partir(Packet<?> x) { return x instanceof ClientboundTransferPacket || x instanceof ClientboundStartConfigurationPacket || x instanceof ClientboundCustomPayloadPacket c && c.payload() instanceof Reseau.Partir; }
    /** Les pièces de l'univers d'arrivée : il les faut pour dessiner ses terrains, et encore une fois quand on y est. */
    private static boolean doublement(Packet<?> x) { return x instanceof ClientboundCustomPayloadPacket c && (c.payload() instanceof Reseau.Pieces || c.payload() instanceof Reseau.PieceNeuve); }

    /** Tout ce qu'on verra en arrivant est là et prêt à dessiner. Plus il attend, moins on en demande ; en attendant il joue toujours dans l'ancien. */
    private static boolean pret(Minecraft mc, Prete q) {
        Monde m = q.monde; if (m == null || m.joueur == null || m.level == null || q.la == null) return false; synchronized (q.file) { if (q.file.size() > 20) return false; } long t = maintenant() - q.entre;
        int r = q.presse || q.bref || t > 8000 ? 1 : t > 4000 ? 2 : t > 2500 ? 3 : Math.min(t > 1500 ? 5 : 10, Math.max(1, mc.options.getEffectiveRenderDistance() - 1)), x = m.joueur.chunkPosition().x, z = m.joueur.chunkPosition().z;
        for (int a = -r; a <= r; a++) for (int b = -r; b <= r; b++) if (a * a + b * b <= r * r && m.level.getChunkSource().getChunk(x + a, z + b, net.minecraft.world.level.chunk.status.ChunkStatus.FULL, false) == null) return false;
        return (q.calme >= 8 || t > 12_000) && (Boites.completes() || t > 4000);
    }

    // --- échanger ---------------------------------------------------------------------------------------------------------------
    /** Entre deux images. Tout est déjà construit : il ne reste qu'à changer de mains. */
    private static void echanger(Minecraft mc, Prete q) {
        long t0 = System.nanoTime(); LocalPlayer j = mc.player; ClientPacketListener vieux = mc.getConnection(); Vec3 ici = j.position(), pas = ici.subtract(j.xo, j.yo, j.zo); Camera camera = mc.gameRenderer.mainCamera; Monde quitte = Monde.ici(); int n;
        ItemStack main = j.getMainHandItem(); Fondu.partir(); enCours = true;
        try {
            if (mc.screen != null && !(mc.screen instanceof net.minecraft.client.gui.screens.ChatScreen) && !(mc.screen instanceof net.minecraft.client.gui.screens.PauseScreen)) mc.setScreen(null); net.neoforged.neoforge.client.ClientHooks.firePlayerLogout(mc.gameMode, null); Monde.oublier();
            if (mc.singleplayerServer != null) { Catalogue.sortir(); Seuil.derriere = Seuil.tombe == mc.singleplayerServer ? null : mc.singleplayerServer; }
            vieux.getConnection().disconnect(Component.literal("passé par une porte")); vieux.close(); if (q.chezMoi) Seuil.derriere = null;
            q.monde.mettre(); LocalPlayer k = mc.player; mc.gameRenderer.mainCamera = camera; mc.gameRenderer.resetData(); mc.gameRenderer.lightTexture().updateLightTexture = true; mc.gui.getBossOverlay().reset(); mc.particleEngine.setLevel(mc.level); mc.hitResult = null; mc.crosshairPickEntity = null;
            Vec3 v = q.ou != null ? q.ou : q.la; if (q.ou != null) { Vec3 w = q.la.add(ici.subtract(q.base)); if (w.distanceToSqr(v) < 4 && mc.level.noCollision(k, k.getDimensions(j.getPose()).makeBoundingBox(w).deflate(.02))) v = w; }
            Ecoute.echanger((ClientLevel) j.level(), mc.level, v.subtract(ici)); continuer(j, k, v, pas); ClientPacketListener neuf = k.connection; net.neoforged.neoforge.client.ClientHooks.firePlayerLogin(mc.gameMode, k, neuf.getConnection());
            n = q.tard.size(); while (!q.tard.isEmpty() && !partir(q.tard.getFirst())) lire(q, q.tard.removeFirst(), neuf);
            // ce serveur l'envoie déjà ailleurs : ça se lit une fois l'échange fini, sinon c'est la connexion où il arrive qu'on lâcherait
            synchronized (q.file) { while (!q.tard.isEmpty()) q.file.addFirst(q.tard.removeLast()); }
        } catch (Throwable e) {
            JOURNAL.error("Bascule vers {}", q.adresse, e); p = null; enCours = false; rentre = false; mc.disconnect(new net.minecraft.client.gui.screens.DisconnectedScreen(new net.minecraft.client.gui.screens.TitleScreen(), Component.translatable("disconnect.lost"), Component.literal("Le passage a cassé : " + e))); return;
        }
        q.monde = null; p = null; suite = q; enCours = false; rentre = false; ruines.addAll(quitte.ruines(d -> reserve = d)); mc.getMainRenderTarget().bindWrite(true); long t = maintenant(); sansToast = t + 3000; fini = t;
        bilan = "Passage chez " + q.adresse + " : préparé " + (q.pret > 0 && q.pret <= q.demande ? "d'avance" : (q.pret - q.demande) + " ms trop tard") + ", entré en " + (q.entre - q.demande) + " ms, construit à côté en " + (t - q.entre) + " ms (" + q.terrains + " terrains, " + q.lu + " messages), échange " + (System.nanoTime() - t0) / 1_000_000 + " ms (" + n + " messages), plus long morceau " + Math.round(q.pire) + " ms (" + q.morceau + ")";
        JOURNAL.info("Échangé avec {} en {} ms", q.adresse, (System.nanoTime() - t0) / 1_000_000); if (ESSAI) JOURNAL.info("En main : {} avant, {} après, vide pendant {} images sur {}", main, mc.player.getMainHandItem(), vides, vues);
    }
    /** Le même geste continue : place, élan, regard, balancement de la marche, bras. */
    static void continuer(LocalPlayer j, LocalPlayer k, Vec3 v, Vec3 pas) {
        k.moveTo(v.x, v.y, v.z, j.getYRot(), j.getXRot()); k.xo = k.xOld = v.x - pas.x; k.yo = k.yOld = v.y - pas.y; k.zo = k.zOld = v.z - pas.z; k.yRotO = j.yRotO; k.xRotO = j.xRotO; k.yHeadRot = j.yHeadRot; k.yHeadRotO = j.yHeadRotO; k.yBodyRot = j.yBodyRot; k.yBodyRotO = j.yBodyRotO;
        k.setDeltaMovement(j.getDeltaMovement()); k.setSprinting(j.isSprinting()); k.setOnGround(j.onGround()); k.setPose(j.getPose()); k.bob = j.bob; k.oBob = j.oBob; k.walkDist = j.walkDist; k.walkDistO = j.walkDistO; k.xBob = j.xBob; k.xBobO = j.xBobO; k.yBob = j.yBob; k.yBobO = j.yBobO;
        k.swinging = j.swinging; k.swingTime = j.swingTime; k.attackAnim = j.attackAnim; k.oAttackAnim = j.oAttackAnim; k.swingingArm = j.swingingArm;
        // le même objet en main, tenu pareil : il ne redescend pas pour remonter
        k.attackStrengthTicker = j.attackStrengthTicker; k.lastItemInMainHand = k.getMainHandItem().copy(); var m = Minecraft.getInstance().gameRenderer.itemInHandRenderer;
        if (ItemStack.isSameItem(m.mainHandItem, k.getMainHandItem())) m.mainHandItem = k.getMainHandItem(); if (ItemStack.isSameItem(m.offHandItem, k.getOffhandItem())) m.offHandItem = k.getOffhandItem();
    }
    /** Il y est. La suite des messages passe encore par la file, à petites doses, jusqu'à ce qu'elle soit vide. */
    private static void vider(Prete q, long fin) {
        Minecraft mc = Minecraft.getInstance(); if (mc.getConnection() == null || mc.getConnection().getConnection() != q.c) { suite = null; return; } ClientPacketListener l = mc.getConnection();
        do { Packet<?> x; synchronized (q.file) { x = q.file.poll(); if (x == null) { q.retient = false; suite = null; return; } } try { lire(q, x, l); } catch (net.minecraft.server.RunningOnDifferentThreadException e) { /* remis à plus tard par le jeu */ } } while (System.nanoTime() < fin);
    }
    @SuppressWarnings("unchecked") private static <T extends PacketListener> void traiter(Packet<T> x, PacketListener l) { x.handle((T) l); }
    /** La dimension notée dans un déplacement, lu par n'importe quel fil (mixin/Greffe). */
    public static ResourceKey<net.minecraft.world.level.Level> dimension(LocalPlayer j) { return j == null ? net.minecraft.world.level.Level.OVERWORLD : j.level().dimension(); }
    /** À la place de Minecraft.setLevel, pour le monde qu'on construit : ni écran, ni silence. */
    public static boolean poser(Minecraft mc, ClientLevel l) { if (!enCours) return false; mc.level = l; mc.levelRenderer.setLevel(l); mc.particleEngine.level = l; mc.getBlockEntityRenderDispatcher().level = l; return true; }

    // --- ce qui n'a pas changé ne se refait pas -----------------------------------------------------------------------------------
    public static boolean memesRecettes(RecipeManager m) {
        if (Escale.lit()) return true;
        int h = 1; for (var r : m.getOrderedRecipes()) { h = h * 31 + r.id().hashCode(); h = h * 31 + r.value().getClass().getName().hashCode(); } boolean pareil = h == recettes; recettes = h; return enCours && pareil;
    }
    public static boolean memesEtiquettes(Map<ResourceKey<? extends Registry<?>>, TagNetworkSerialization.NetworkPayload> m, RegistryAccess a) {
        if (Escale.lit()) return true;
        for (var e : m.entrySet()) { Registry<?> l = BuiltInRegistries.REGISTRY.get(e.getKey().location()); if (l != null && !pareil(l, e.getValue())) return false; } return true;
    }
    /** Les pions ne comptent pas : ils ont leurs étiquettes à part (pions/client/Etiquettes). */
    private static <T> boolean pareil(Registry<T> l, TagNetworkSerialization.NetworkPayload x) {
        Map<net.minecraft.resources.ResourceLocation, int[]> ici = new HashMap<>(); l.getTags().forEach(t -> ici.put(t.getFirst().location(), t.getSecond().stream().filter(h -> !nexus.pions.Greffon.pion(h.value())).mapToInt(h -> l.getId(h.value())).toArray()));
        for (var e : x.tags.entrySet()) { int[] v = e.getValue().toIntArray(); if (nexus.pions.Greffon.presents()) v = Arrays.stream(v).filter(i -> !nexus.pions.Greffon.pion(l.byId(i))).toArray(); int[] m = ici.remove(e.getKey()); if (m == null ? v.length > 0 : !Arrays.equals(m, v)) return false; }
        for (int[] v : ici.values()) if (v.length > 0) return false; return true;
    }
    private Bascule() {}
}
