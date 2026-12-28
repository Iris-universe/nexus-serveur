package nexus.client;

import com.google.gson.*;
import java.net.*;
import java.nio.file.*;
import java.util.*;
import net.minecraft.ChatFormatting;
import net.minecraft.client.*;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.gui.screens.*;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.multiplayer.*;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.*;
import net.minecraft.network.*;
import net.minecraft.network.chat.*;
import net.minecraft.network.protocol.*;
import net.minecraft.network.protocol.common.*;
import net.minecraft.network.protocol.game.*;
import net.minecraft.network.protocol.login.ServerboundHelloPacket;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.phys.*;
import net.neoforged.bus.api.*;
import net.neoforged.neoforge.client.event.*;
import nexus.*;
import org.joml.*;

/**
 * Un monde Bedrock derrière une porte (docs/BEDROCK.md). Deux parties vivent en même temps dans ce jeu : celle de Minecraft Java, dont le corps attend à la porte, et celle de Bedrock, que la passerelle (Traducteur) traduit.
 * On en joue une ; de l'autre on prend, à chaque image, la vue par le cadre. Passer, dans un sens ou dans l'autre, échange les deux (Monde) entre deux images. Chacune garde son sac : rien ne passe de l'une à l'autre.
 * Tant qu'il y en a deux, tout ce qui arrive attend dans une file par partie, lue par le fil du dessin quand cette partie-là est en place : aucun message ne peut toucher le mauvais monde.
 */
public final class Escale {
    private static final org.slf4j.Logger JOURNAL = com.mojang.logging.LogUtils.getLogger();
    public static final String ENTREE = "bedrock:", HABITS = "habits:"; private static final double LOIN = 64; private static final int FILE = 300;

    private static final class Lieu {
        final String entree, adresse; long vu = maintenant(), debut = vu, relance, dernier, passe; int dit = -1, tour, calme, touches = -1; String non, redit; boolean demande, lance, prete, dedans, refus; /** Ses blocs et créatures à lui (Parure) : il en a ; ceux qu'on a pris. */ volatile boolean habille; final SortedMap<String, byte[]> habits = new TreeMap<>(); volatile int attendus;
        /** Les deux parties ; `monde` n'est rempli que pour celle qu'on ne joue pas. */ Bascule.Prete ici, la; volatile Connection lien;
        /** La porte, et le même cadre là-bas. */ Porte porte; int numero; ClientLevel mondePorte, niveau; Vec3 pa = Vec3.ZERO, pb; double ya, yb; Ailleurs.Forme forme; float milieu; Map<UUID, LerpingBossEvent> barres = new LinkedHashMap<>();
        Lieu(String e) { entree = e; adresse = e.substring(ENTREE.length(), e.indexOf('|')); }
        Bascule.Prete celle() { return dedans ? la : ici; } Bascule.Prete autre() { return dedans ? ici : la; }
        Vec3 p(boolean labas) { return labas ? pb : pa; } double y(boolean labas) { return labas ? yb : ya; }
    }
    private static volatile Lieu e; private static boolean lit, peint; private static final Glace GLACE = new Glace(); private static boolean vue; private static Vec3 avant; private static Set<String> oui;
    private static long maintenant() { return Bascule.maintenant(); }
    private static Minecraft mc() { return Minecraft.getInstance(); }
    /** On lit ce que dit Bedrock : ni ses étiquettes ni ses recettes ne remplacent les nôtres, communes à tout le jeu. */ public static boolean lit() { return lit && Minecraft.getInstance().isSameThread(); }
    public static boolean dedans() { Lieu l = e; return l != null && l.dedans; }
    /** Cette connexion est celle de la passerelle. */ public static boolean est(Connection c) { Lieu l = e; return l != null && c != null && l.lien == c; }
    /** Ce que le jeu envoie maintenant part vers Bedrock : la dimension d'Immersive Portals n'a rien à y faire. */ public static boolean parle() { Lieu l = e; return l != null && l.lien != null && Minecraft.getInstance().isSameThread() && mc().player != null && mc().player.connection != null && mc().player.connection.getConnection() == l.lien; }
    public static void lire(Connection c, Runnable r) { if (!est(c)) { r.run(); return; } boolean a = lit; lit = true; try { r.run(); } finally { lit = a; } }

    // --- approcher -----------------------------------------------------------------------------------------------------------------
    static void viser(String s) {
        if (s.indexOf('|') < 0 || !Acces.bedrock(s.substring(ENTREE.length(), s.indexOf('|')))) return; Lieu l = e;
        if (l == null || !l.entree.equals(s)) { if (l != null && (l.dedans || maintenant() - l.vu < 3000)) return; fermer("une autre porte"); e = l = new Lieu(s); } l.vu = maintenant();
    }
    private static Path fichier() { return Path.of("nexus", "bedrock.json"); }
    private static Set<String> accords() { if (oui == null) { oui = new TreeSet<>(); try { if (Files.isRegularFile(fichier())) for (var x : JsonParser.parseString(Files.readString(fichier())).getAsJsonObject().getAsJsonArray("oui")) oui.add(x.getAsString()); } catch (java.io.IOException | RuntimeException x) { JOURNAL.warn("nexus/bedrock.json : {}", x.toString()); } } return oui; }
    private static void accorder(String a) { accords().add(a); JsonObject o = new JsonObject(); JsonArray l = new JsonArray(); accords().forEach(l::add); o.add("oui", l); try { Files.createDirectories(fichier().getParent()); Files.writeString(fichier(), o.toString()); } catch (java.io.IOException x) { JOURNAL.warn("nexus/bedrock.json : {}", x.toString()); } }
    /** On se présente à ce serveur avec son compte : il le décide une fois par adresse. Une porte ne le fait pas pour lui. */
    private static void preparer(Lieu l) {
        long t = maintenant(); if (l.non != null) { if (l.relance == 0) l.relance = t + 15_000; if (t < l.relance) return; l.non = null; l.relance = 0; l.debut = t; }
        if (!accords().contains(l.adresse)) { if (!l.demande) { l.demande = true; Traducteur.dire(Component.literal("Cette porte mène à un monde Bedrock : " + l.adresse + ". Il verra ton compte Bedrock. ").append(bouton("[Y aller]", "/bedrock oui"))); } return; }
        if (!Traducteur.la()) { if (!l.demande) { l.demande = true; Traducteur.dire(Component.literal("Il manque la passerelle Bedrock dans " + Traducteur.DOSSIER)); } return; }
        if (Traducteur.port() == 0) { Traducteur.lancer(); l.debut = t; return; } if (Traducteur.compte == null || l.lance) return; l.lance = true; l.debut = t; boolean chez = Ailleurs.chezNous(); int port = Traducteur.port(); Bascule.Prete q = l.la = new Bascule.Prete(l.adresse, false);
        Thread.ofVirtual().start(() -> { try {
            String h = l.adresse.replaceFirst("^[a-z-]+://", ""); InetAddress i = InetAddress.getByName(h.substring(0, h.lastIndexOf(':'))); if (!chez && Ailleurs.prive(i)) throw new java.io.IOException("adresse d'un réseau privé, refusée");
            Connection c = new Connection(PacketFlow.CLIENTBOUND); q.c = l.lien = c; Minecraft mc = mc(); Connection.connect(new InetSocketAddress("127.0.0.1", port), mc.options.useNativeTransport(), c).syncUninterruptibly(); /* la prise est ouverte un rien avant que le jeu la connaisse */ for (int k = 0; k < 600 && c.channel() == null; k++) Thread.sleep(5); if (c.channel() == null) throw new java.io.IOException("la passerelle ne répond pas"); nexus.pions.Table.dehors(c); if (e != l) { c.disconnect(Component.literal("plus besoin")); return; }
            c.initiateServerboundPlayConnection(Traducteur.hote(l.adresse), port, new ClientHandshakePacketListenerImpl(c, mc, new ServerData("Bedrock", l.adresse, ServerData.Type.OTHER), null, false, null, x -> { }, null) { @Override public void onDisconnect(DisconnectionDetails d) { Bascule.coupe(c, d); } });
            c.send(new ServerboundHelloPacket(mc.getUser().getName(), mc.getUser().getProfileId()));
        } catch (Exception x) { mc().execute(() -> { if (e == l) rate(l, x instanceof UnknownHostException ? "adresse inconnue" : String.valueOf(x.getMessage())); }); } });
    }
    private static MutableComponent bouton(String s, String c) { return Component.literal(s).withStyle(x -> x.withColor(ChatFormatting.GREEN).withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, c))); }
    /** La première ligne seulement, sans couleurs : le détail est au journal. */
    private static String clair(String s) { String x = s.replaceAll("§.", "").split("\n", 2)[0].strip(); return s.contains("HostDisconnected") || x.isEmpty() ? "il s'est arrêté" : s.contains("Connect failed") || s.contains("refused") ? "il ne répond pas" : x.startsWith("An unhandled error") ? "la passerelle n'a pas compris ce serveur" : x.length() > 160 ? x.substring(0, 160) + "…" : x; }
    private static void rate(Lieu l, String pourquoi) { JOURNAL.info("Monde Bedrock {} : {}", l.adresse, pourquoi); if (!pourquoi.equals(l.redit)) Traducteur.dire(Component.literal("Monde Bedrock : " + clair(l.redit = pourquoi))); defaire(l); l.non = pourquoi; }

    // --- ce qui arrive ----------------------------------------------------------------------------------------------------------------
    /** Sur le fil du réseau. */
    static boolean retenir(Connection c, Packet<?> x) {
        Lieu l = e; if (l == null) return false; Bascule.Prete q = l.la != null && l.la.c == c ? l.la : l.ici != null && l.ici.c == c ? l.ici : null; if (q == null || !q.retient || !(c.getPacketListener() instanceof ClientPacketListener) || x instanceof ClientboundDisconnectPacket) return false;
        if (q != l.celle()) { // le jeu ne lui répondra pas à temps : nous, oui
            if (x instanceof ClientboundKeepAlivePacket k) { c.send(new ServerboundKeepAlivePacket(k.getId())); return true; } if (x instanceof ClientboundPingPacket k) { c.send(new ServerboundPongPacket(k.getId())); return true; }
            if (x instanceof ClientboundChunkBatchStartPacket) return true; if (x instanceof ClientboundChunkBatchFinishedPacket) { c.send(new ServerboundChunkBatchReceivedPacket(32)); return true; }
        }
        synchronized (q.file) { if (!q.retient) return false; q.file.add(x); } if (q.entre == 0) q.entre = maintenant(); if (Bascule.terrain(x)) q.terrains++; return true;
    }
    /** La passerelle propose les blocs et les créatures de ce monde. Rien à charger dans le jeu à ce moment-là : on les garde, il s'en habillera en une fois avant d'ouvrir ce monde. Sur le fil du réseau. */
    public static void habits(Connection c, ClientboundResourcePackPushPacket p) {
        Lieu l = e; if (l == null || l.lien != c || !accords().contains(HABITS + l.adresse)) { if (l != null) l.habille = true; c.send(new ServerboundResourcePackPacket(p.id(), ServerboundResourcePackPacket.Action.DECLINED)); return; }
        l.habille = true; synchronized (l) { l.attendus++; } c.send(new ServerboundResourcePackPacket(p.id(), ServerboundResourcePackPacket.Action.ACCEPTED));
        Thread.ofVirtual().start(() -> { boolean bon = false; try { SortedMap<String, byte[]> m = new TreeMap<>(); Parure.prendre(p.url(), m); mc().execute(() -> { if (e == l && l.lien == c) l.habits.putAll(m); synchronized (l) { l.attendus--; } }); bon = true; } catch (java.io.IOException | RuntimeException x) { JOURNAL.info("Habits de {} : {}", l.adresse, x.toString()); synchronized (l) { l.attendus--; } } c.send(new ServerboundResourcePackPacket(p.id(), bon ? ServerboundResourcePackPacket.Action.SUCCESSFULLY_LOADED : ServerboundResourcePackPacket.Action.FAILED_DOWNLOAD)); });
    }
    private static Packet<?> suivant(Bascule.Prete q) { synchronized (q.file) { return q.file.poll(); } }
    private static ClientPacketListener oreille(Bascule.Prete q) { return q.c.getPacketListener() instanceof ClientPacketListener p ? p : null; }
    /** La partie qu'on joue : tout, tout de suite, comme d'habitude. */
    private static void jouer(Lieu l, Bascule.Prete q) {
        ClientPacketListener p = oreille(q); if (p == null) return; lire(q.c, () -> { for (Packet<?> x; (x = suivant(q)) != null; ) { if (q == l.la && x instanceof ClientboundTransferPacket) continue; LocalPlayer avantLui = mc().player; Vec3 etait = avantLui == null ? null : avantLui.position(); Bascule.lire(q, x, p); if (x instanceof ClientboundPlayerPositionPacket) { avant = null; if (maintenant() - l.passe < 1500) l.passe = maintenant(); if (mc().player != null) JOURNAL.info("Replacé en {} (écart {})", mc().player.position(), etait == null ? "?" : String.format(java.util.Locale.ROOT, "%.2f", etait.distanceTo(mc().player.position()))); } if (e != l || oreille(q) != p) return; } });
    }
    /** L'autre, à petites doses : son monde avance, rien n'en déborde. */
    private static void soigner(Lieu l, long fin) {
        Bascule.Prete q = l.autre(); if (q == null || q.entre == 0 || q.c == null) return; ClientPacketListener p = oreille(q); if (p == null) return; Minecraft mc = mc();
        if (q.monde == null) { if (q == l.la && (l.attendus > 0 || !Parure.porter(l.habits))) { l.debut = maintenant(); return; } if (Bascule.reserve == null) { Bascule.reserve = Bascule.dessin(mc); return; } q.monde = Monde.neuf(Bascule.reserve, null); Bascule.reserve = null; q.monde.dessin.resize(mc.getWindow().getWidth(), mc.getWindow().getHeight()); }
        float yaw = mc.player.getYRot(), pitch = mc.player.getXRot(); Bascule.dedans(mc, q, () -> lire(q.c, () -> {
            do { Packet<?> x = suivant(q); if (x == null) break; if (x instanceof ClientboundLoginPacket g) mc.options.setServerRenderDistance(g.chunkRadius()); if (Bascule.inutile(x)) continue;
                if (x instanceof ClientboundCustomPayloadPacket c && c.payload() instanceof Reseau.Seuils s) { if (!s.dedans()) l.refus = true; continue; }
                if (Bascule.attendra(x)) { if (!(x instanceof ClientboundTransferPacket) && (q.tard.size() < FILE || !(x instanceof ClientboundSystemChatPacket || x instanceof ClientboundPlayerChatPacket || x instanceof ClientboundDisguisedChatPacket))) q.tard.add(x); continue; }
                if (Bascule.terrain(x)) l.calme = 0; Bascule.lire(q, x, p); } while (System.nanoTime() < fin);
            LocalPlayer k = mc.player; if (k == null || mc.level == null) return; mc.level.pollLightUpdates(); mc.level.getChunkSource().getLightEngine().runLightUpdates();
            if (!l.prete && q == l.la && q.la != null) { Bascule.viser(mc, k, k.position(), yaw + 90 * (l.tour++ % 4), pitch); if (mc.levelRenderer.hasRenderedAllSections() && mc.level.isLightUpdateQueueEmpty()) l.calme++; else l.calme = 0; }
        }));
        // mort là-bas, reparti par la commande ou déplacé par son serveur : la porte va où est son corps, sinon on entrerait à un endroit où il n'est pas
        if (l.prete && q == l.la && q.monde.joueur != null && q.monde.joueur.isAlive() && (q.monde.level != l.niveau || q.monde.joueur.position().distanceToSqr(l.pb) > 6)) { l.prete = false; l.calme = 0; }
        if (!l.prete && q == l.la && pret(l, q)) situer(l, q);
    }
    private static boolean pret(Lieu l, Bascule.Prete q) {
        Monde m = q.monde; if (m == null || m.joueur == null || m.level == null || q.la == null) return false; synchronized (q.file) { if (q.file.size() > 20) return false; } long t = maintenant() - q.entre; int r = t > 6000 ? 1 : 3, x = m.joueur.chunkPosition().x, z = m.joueur.chunkPosition().z;
        for (int a = -r; a <= r; a++) for (int b = -r; b <= r; b++) if (m.level.getChunkSource().getChunk(x + a, z + b, ChunkStatus.FULL, false) == null) return false; return l.calme >= 8 || t > 12_000;
    }
    /** Où est le cadre là-bas : autour du joueur, tourné vers là où la vue est la plus dégagée. */
    private static void situer(Lieu l, Bascule.Prete q) {
        if (l.porte == null || mc().player == null) return; ClientLevel w = q.monde.level; LocalPlayer k = q.monde.joueur; Vec3 o = k.getEyePosition(); double mieux = -1; float ou = k.getYRot();
        for (int i = 0; i < 16; i++) { float y = k.getYRot() + (i % 2 == 0 ? 1 : -1) * (i + 1) / 2 * 22.5f; double d = 0; for (int h = -1; h <= 1; h++) { Vec3 u = Vec3.directionFromRotation(h * 6, y); d += java.lang.Math.min(24, w.clip(new ClipContext(o, o.add(u.scale(24)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, k)).getLocation().distanceTo(o)); } if (d > mieux + 2) { mieux = d; ou = y; } }
        // on y arrive en marchant devant soi, d'où qu'on vienne
        Vec3 n = new Vec3(-Mth.sin((float) l.ya), 0, Mth.cos((float) l.ya)); boolean devant = mc().player.position().subtract(l.pa).dot(n) > 0; l.pb = k.position(); l.yb = java.lang.Math.toRadians(ou + (devant ? 180 : 0)); l.niveau = w; l.prete = true; l.redit = null; if (l.habille && !accords().contains(HABITS + l.adresse)) Traducteur.dire(Component.literal("Ce monde a ses propres blocs et créatures. Ton jeu rechargera ses images une fois. ").append(bouton("[Les montrer]", "/bedrock habits")));
        JOURNAL.info("Monde Bedrock {} prêt en {} ms ({} terrains), le joueur en {}", l.adresse, maintenant() - l.debut, q.terrains, k.blockPosition().toShortString());
    }

    // --- à chaque tour, à chaque image ------------------------------------------------------------------------------------------------
    static void tour() {
        Lieu l = e; if (l == null) return; Minecraft mc = mc(); if (mc.level == null || mc.player == null || mc.getConnection() == null) return; long t = maintenant();
        if (!l.dedans) { if (t - l.vu > 15_000) { fermer("il s'est éloigné"); return; } if (l.ici != null && mc.getConnection().getConnection() != l.ici.c) { fermer("passé ailleurs"); return; }
            Porte p = null; for (var x : mc.level.entitiesForRendering()) if (x instanceof Porte q && q.scene().equals(l.entree) && (p == null || q.distanceToSqr(mc.player) < p.distanceToSqr(mc.player))) p = q; if (l.porte != null && l.porte != p) l.porte.montre = false; l.porte = p;
            if (p != null) { l.numero = p.getId(); l.mondePorte = mc.level; l.pa = p.position(); l.ya = java.lang.Math.toRadians(p.getYRot()); }
            if (!l.lance) { preparer(l); dire(l, 0); return; }
            if (!l.prete && l.non == null && t - l.debut > 45_000) { rate(l, "il ne répond pas"); return; }
        }
        // Bedrock rejoue nos pas à partir des touches ; le jeu ne les dit d'habitude qu'assis dans quelque chose
        if (l.dedans && !mc.player.isPassenger()) { var i = mc.player.input; int k = (i.jumping ? 1 : 0) | (i.shiftKeyDown ? 2 : 0) | ((int) java.lang.Math.signum(i.leftImpulse) + 1) * 4 | ((int) java.lang.Math.signum(i.forwardImpulse) + 1) * 16; if (k != l.touches) { l.touches = k; mc.player.connection.send(new ServerboundPlayerInputPacket(java.lang.Math.signum(i.leftImpulse), java.lang.Math.signum(i.forwardImpulse), i.jumping, i.shiftKeyDown)); } } else l.touches = -1;
        Bascule.Prete q = l.autre(); if (q == null || q.c == null) return; if (q.c.isConnected()) { q.branchee = true; q.c.tick(); } else if (q.branchee || q.c.channel() != null) { /* parfois reliée et déjà coupée entre deux tours */ q.c.handleDisconnection(); if (e != l) return; } if (e != l || q != l.autre() || q.monde == null || q.monde.joueur == null) return;
        dire(l, l.prete ? 100 : java.lang.Math.min(95, 20 + q.terrains));
        boolean pas = q == l.la && t - l.dernier > 1000 && q.la != null; if (pas) l.dernier = t;
        Bascule.dedans(mc, q, () -> { ClientLevel w = mc.level; w.tick(() -> true); mc.levelRenderer.tick(); for (var x : w.entitiesForRendering()) if (x != mc.player && !x.isPassenger() && !x.isRemoved()) w.guardEntityTick(w::tickNonPassenger, x); LocalPlayer k = mc.player; if (pas) k.connection.send(new ServerboundMovePlayerPacket.PosRot(k.getX(), k.getY(), k.getZ(), k.getYRot(), k.getXRot(), k.onGround())); });
    }
    /** Où l'on en est, pour la porte qui se charge (Preparation). Il le dit à son serveur, pas à Bedrock. */
    private static void dire(Lieu l, int a) { if (l.dedans || a == l.dit) return; l.dit = a; envoyer(mc().getConnection(), new Reseau.Avance(l.entree, a)); }
    private static void envoyer(ClientPacketListener p, net.minecraft.network.protocol.common.custom.CustomPacketPayload x) { if (p != null && p.hasChannel(x)) p.send(new ServerboundCustomPayloadPacket(x)); }

    private static void avant(RenderFrameEvent.Pre f) {
        Lieu l = e; Minecraft mc = mc(); vue = false; if (l == null || mc.level == null || mc.player == null || Bascule.forcee()) { avant = null; return; }
        if (l.ici == null && l.prete && !Bascule.enRoute()) { Bascule.Prete q = new Bascule.Prete("ici", false); q.c = mc.getConnection().getConnection(); q.branchee = true; q.entre = maintenant(); l.ici = q; }
        if (l.ici != null) { jouer(l, l.celle()); if (e != l || mc.level == null || mc.player == null) return; }
        if (l.dedans && (l.refus || l.ici.monde.joueur == null || !l.ici.monde.joueur.isAlive() || l.ici.monde.level != l.mondePorte)) { revenir("la porte n'est plus là"); return; }
        if (l.dedans && l.niveau != null && mc.level != l.niveau && mc.level.dimension() == l.niveau.dimension()) l.niveau = mc.level; // revenu du Nether de là-bas : même monde, autre objet
        Porte p = l.porte; if (p != null && !p.isRemoved()) { l.forme = Ailleurs.Forme.de(p); l.milieu = (float) p.milieu(); }
        boolean ouverte = p != null && !p.isRemoved() && (p.ouverte() || p.faille() && p.etat() == 2) && l.forme != null, la = l.prete && l.ici != null && ouverte; if (p != null) p.montre = la && !Shaders.paquet(); // un paquet de shaders ne sait pas dessiner deux mondes de suite : la porte reste voilée, on passe quand même
        LocalPlayer j = mc.player; if (!la || j.level() != (l.dedans ? l.niveau : l.mondePorte)) { avant = null; return; }
        Vec3 o = j.getEyePosition(f.getPartialTick().getGameTimeDeltaPartialTick(true)), a = avant; avant = o; /* un serveur peut le remettre un pas en arrière juste après : ce n'est pas repasser la porte */ if (a == null || maintenant() - l.passe < 500 || j.isPassenger() || j.isSpectator() || !j.isAlive() || Ailleurs.dedans() || Bascule.enRoute() || p.faille() && Failles.ouverture(p) < .5f) return;
        if (traverse(l, a, o)) passer(l, true, "la porte");
    }
    private static boolean traverse(Lieu l, Vec3 a, Vec3 b) {
        Vec3 p = l.p(l.dedans); double y = l.y(l.dedans), nx = -java.lang.Math.sin(y), nz = java.lang.Math.cos(y), d = (a.x - p.x) * nx + (a.z - p.z) * nz, f = (b.x - p.x) * nx + (b.z - p.z) * nz; if (d == 0 || d > 0 == f > 0 || a.distanceToSqr(b) > 25) return false;
        double k = d / (d - f), x = a.x + (b.x - a.x) * k - p.x, h = a.y + (b.y - a.y) * k - p.y, z = a.z + (b.z - a.z) * k - p.z; return java.lang.Math.abs(x * nz - z * nx) < l.forme.w() && h > 0 && h < l.forme.h();
    }
    private static void apres(RenderFrameEvent.Post f) {
        Lieu l = e; Minecraft mc = mc(); if (l == null || mc.level == null || mc.player == null || Bascule.forcee() || Bascule.enRoute() || l.la == null) return;
        try { soigner(l, System.nanoTime() + (l.prete ? 3_000_000L : 6_000_000L)); } catch (Throwable x) { JOURNAL.error("Monde Bedrock {}", l.adresse, x); if (e == l) { if (l.dedans) revenir("il a cassé"); rate(l, "il n'a pas pu être préparé"); } }
    }

    // --- passer ------------------------------------------------------------------------------------------------------------------------
    private static Vec3 tourner(Vec3 v, double a) { double c = java.lang.Math.cos(a), s = java.lang.Math.sin(a); return new Vec3(v.x * c - v.z * s, v.y, v.x * s + v.z * c); }
    private static Vec3 versLa(Lieu l, Vec3 v) { return tourner(v.subtract(l.p(l.dedans)), l.y(!l.dedans) - l.y(l.dedans)).add(l.p(!l.dedans)); }
    /** Entre deux images, les deux parties changent de rôle. suite : le même geste continue de l'autre côté ; sinon on retrouve son corps où il est. */
    private static void passer(Lieu l, boolean suite, String cause) {
        Minecraft mc = mc(); long t0 = System.nanoTime(); Bascule.Prete de = l.celle(), vers = l.autre(); LocalPlayer j = mc.player; Vec3 ici = j.position(), la = suite ? versLa(l, ici) : null, pas = suite ? tourner(ici.subtract(j.xo, j.yo, j.zo), l.y(!l.dedans) - l.y(l.dedans)) : Vec3.ZERO; double tourne = l.y(!l.dedans) - l.y(l.dedans);
        if (mc.screen instanceof AbstractContainerScreen) j.closeContainer(); if (mc.screen != null && !(mc.screen instanceof ChatScreen)) mc.setScreen(null); mc.gameMode.stopDestroyBlock(); if (j.isUsingItem()) mc.gameMode.releaseUsingItem(j); if (!l.dedans) { envoyer(j.connection, new Reseau.Seuils(l.numero, true)); j.setSprinting(false); }
        ClientLevel w = mc.level; Monde quitte = Monde.ici(); vers.monde.mettre(); vers.monde = null; de.monde = quitte; l.dedans = !l.dedans; l.refus = false; l.passe = maintenant(); avant = null; vue = false;
        var b = mc.gui.getBossOverlay().events; Map<UUID, LerpingBossEvent> x = new LinkedHashMap<>(b); b.clear(); b.putAll(l.barres); l.barres = x;
        mc.gameRenderer.lightTexture().updateLightTexture = true; mc.particleEngine.setLevel(mc.level); mc.hitResult = null; mc.crosshairPickEntity = null; LocalPlayer k = mc.player; ClientPacketListener p = k.connection;
        if (suite) { AABB boite = k.getDimensions(j.getPose()).makeBoundingBox(la).deflate(.02); if (!mc.level.noCollision(k, boite)) { Vec3 c = l.p(l.dedans); la = new Vec3(la.x, java.lang.Math.max(la.y, c.y), la.z); if (!mc.level.noCollision(k, k.getDimensions(j.getPose()).makeBoundingBox(la).deflate(.02))) la = c; }
            Bascule.continuer(j, k, la, pas); float g = (float) java.lang.Math.toDegrees(tourne); /* Bedrock ne compte pas les tours : un cap de 337° y ferait marcher de travers */ g += Mth.wrapDegrees(k.getYRot() + g) - (k.getYRot() + g); k.setYRot(k.getYRot() + g); k.yRotO += g; k.yHeadRot += g; k.yHeadRotO += g; k.yBodyRot += g; k.yBodyRotO += g; k.yBob += g; k.yBobO += g; k.setDeltaMovement(tourner(j.getDeltaMovement(), tourne)); k.fallDistance = 0; }
        Ecoute.echanger(w, mc.level, k.position().subtract(ici)); lire(vers.c, () -> { while (!vers.tard.isEmpty()) Bascule.lire(vers, vers.tard.removeFirst(), p); }); if (!l.dedans) { envoyer(p, new Reseau.Seuils(l.numero, false)); l.vu = maintenant(); }
        mc.getMainRenderTarget().bindWrite(true); JOURNAL.info("{} {} en {} ms ({})", l.dedans ? "Entré dans le monde Bedrock" : "Revenu du monde Bedrock", l.adresse, (System.nanoTime() - t0) / 1_000_000, cause);
    }
    private static void revenir(String cause) { Lieu l = e; if (l != null && l.dedans) passer(l, false, cause); }
    static void refuse() { Lieu l = e; if (l != null && l.dedans) l.refus = true; }

    // --- finir --------------------------------------------------------------------------------------------------------------------------
    private static void defaire(Lieu l) {
        if (l.porte != null) l.porte.montre = false; l.prete = l.lance = false; l.pb = null; l.niveau = null; l.calme = 0; l.dit = -1; l.habits.clear(); Bascule.Prete q = l.la, i = l.ici; l.la = null; l.lien = null; l.ici = null; l.barres.clear();
        // la partie qu'on joue reprend son chemin ordinaire, dans l'ordre
        if (i != null) { ClientPacketListener p = oreille(i); for (;;) { Packet<?> x; synchronized (i.file) { x = i.file.poll(); if (x == null) { i.retient = false; break; } } if (p != null && mc().level != null) Bascule.lire(i, x, p); } }
        if (q == null) return; if (q.c != null) { q.c.disconnect(Component.literal("reparti")); if (q.monde != null && q.c.getPacketListener() instanceof ClientPacketListener p) p.close(); } if (q.monde != null) { Bascule.ruines.addAll(q.monde.ruines(d -> { if (Bascule.reserve == null) Bascule.reserve = d; else d.close(); })); q.monde = null; }
    }
    private static void fermer(String pourquoi) { Lieu l = e; if (l == null) return; if (l.dedans) revenir(pourquoi); JOURNAL.info("Monde Bedrock {} quitté : {}", l.adresse, pourquoi); defaire(l); e = null; }
    /** true : on s'en occupe. */
    static boolean coupe(Connection c, DisconnectionDetails d) {
        Lieu l = e; if (l == null || c == null) return false; if (l.lien == c) { mc().execute(() -> { if (e != l || l.lien != c) return; if (l.dedans) revenir("coupé"); rate(l, d.reason().getString()); }); return true; }
        if (l.dedans && l.ici != null && l.ici.c == c) fermer("Minecraft s'est coupé"); return false;
    }
    /** On quitte la partie pour de bon : d'abord revenir dans la sienne, pour qu'elle se ferme comme d'habitude. */
    static void quitter() { fermer("quitte"); Traducteur.arreter(); }

    // --- ce qu'on voit par le cadre -----------------------------------------------------------------------------------------------------
    /** Juste avant le dessin du monde qu'on joue : l'autre, vu de la même place, gardé dans une image. */
    public static void peindre(DeltaTracker d, Camera cam, GameRenderer g, Matrix4f regard, Matrix4f projection) {
        Lieu l = e; if (l == null || peint || !l.prete || l.ici == null || l.porte == null || !l.porte.montre || l.forme == null || Ailleurs.imbrique() || Ailleurs.dedans()) return; Minecraft mc = mc(); if (mc.level != (l.dedans ? l.niveau : l.mondePorte)) return; Bascule.Prete q = l.autre(); if (q == null || q.monde == null || q.monde.joueur == null || q.monde.level != (l.dedans ? l.mondePorte : l.niveau)) return;
        Vec3 o = cam.getPosition(), c = l.p(l.dedans).subtract(o); if (c.lengthSqr() > LOIN * LOIN) return; float w = l.forme.w(), h = l.forme.h(); double y0 = l.y(l.dedans), y1 = l.y(!l.dedans); Vec3 n = new Vec3(-java.lang.Math.sin(y0), 0, java.lang.Math.cos(y0)); double loin = java.lang.Math.abs(c.dot(n));
        if (loin > 1 && !new FrustumIntersection(new Matrix4f(projection).mul(regard)).testAab((float) c.x - w, (float) c.y, (float) c.z - w, (float) c.x + w, (float) c.y + h, (float) c.z + w)) return;
        Vec3 oeil = versLa(l, o); float yaw = cam.getYRot() + (float) java.lang.Math.toDegrees(y1 - y0), pitch = cam.getXRot(); Matrix4f v = new Matrix4f(regard).rotateY((float) (y1 - y0)); Vec3 m = new Vec3(-java.lang.Math.sin(y1), 0, java.lang.Math.cos(y1)); Matrix4f p = loin < .06 ? projection : Ailleurs.coupee(projection, v, m, l.p(!l.dedans).subtract(oeil), loin);
        boolean cull = mc.smartCull; peint = true; try { Bascule.dedans(mc, q, () -> {
            Camera k = g.mainCamera; k.setup(mc.level, mc.player, false, false, 1); k.setPosition(oeil); k.setRotation(yaw, pitch, 0); mc.smartCull = false; g.lightTexture().updateLightTexture = true; g.lightTexture().updateLightTexture(1); g.resetProjectionMatrix(p); mc.levelRenderer.prepareCullFrustum(oeil, v, projection); mc.levelRenderer.renderLevel(d, false, k, g, g.lightTexture(), v, p); GLACE.prendre(mc.getMainRenderTarget());
        }); vue = true; } finally { peint = false; mc.smartCull = cull; g.resetProjectionMatrix(projection); g.lightTexture().updateLightTexture = true; g.lightTexture().updateLightTexture(d.getGameTimeDeltaPartialTick(true)); }
    }
    private static void dessin(RenderLevelStageEvent f) {
        Lieu l = e; boolean voile = Shaders.paquet() && l != null && l.dedans && l.prete && l.porte != null && l.forme != null && mc().level == l.niveau; if (!vue && !voile || peint || l == null || f.getStage() != (Shaders.paquet() ? RenderLevelStageEvent.Stage.AFTER_LEVEL : RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES) || Pochoir.couche() != 0 || Ailleurs.imbrique()) return;
        float bord = l.porte.faille() ? 0 : .05f; GLACE.poser(new Matrix4f(f.getProjectionMatrix()).mul(f.getModelViewMatrix()), l.p(l.dedans).subtract(f.getCamera().getPosition()), l.y(l.dedans), l.forme.c(), l.forme.tr(), l.milieu, l.dedans ? bord : 0, voile);
    }

    static void brancher(IEventBus jeu) {
        nexus.pions.Table.dehorsIci = () -> lit && Minecraft.getInstance().isSameThread() || parle();
        jeu.addListener(EventPriority.HIGHEST, Escale::avant); jeu.addListener(EventPriority.LOWEST, Escale::apres); jeu.addListener(Escale::dessin);
        jeu.addListener((ScreenEvent.Init.Post f) -> { if (dedans() && f.getScreen() instanceof PauseScreen s && s.showsPauseMenu()) f.addListener(Button.builder(Component.literal("Revenir à la porte"), b -> { mc().setScreen(null); revenir("à sa demande"); }).bounds(6, 6, 130, 20).build()); });
        jeu.addListener((RegisterClientCommandsEvent f) -> f.getDispatcher().register(net.minecraft.commands.Commands.literal("bedrock").executes(c -> { etat(); return 1; })
            .then(net.minecraft.commands.Commands.literal("oui").executes(c -> { Lieu l = e; if (l == null) return 0; accorder(l.adresse); l.demande = false; return 1; }))
            .then(net.minecraft.commands.Commands.literal("habits").executes(c -> { Lieu l = e; if (l == null || l.dedans) { Traducteur.dire(Component.literal("Devant la porte de ce monde, pas dedans")); return 0; } accorder(HABITS + l.adresse); defaire(l); l.debut = maintenant(); return 1; }))
            .then(net.minecraft.commands.Commands.literal("revenir").executes(c -> { if (!dedans()) return 0; mc().execute(() -> revenir("à sa demande")); return 1; }))
            .then(net.minecraft.commands.Commands.literal("connecter").executes(c -> { Traducteur.lancer(); if (!Traducteur.ordre("connecter")) Traducteur.dire(Component.literal(Traducteur.la() ? "La passerelle démarre : redemande dans quelques secondes" : "Il manque la passerelle Bedrock dans " + Traducteur.DOSSIER)); return 1; }))
            .then(net.minecraft.commands.Commands.literal("oublier").executes(c -> { oui = new TreeSet<>(); try { Files.deleteIfExists(fichier()); } catch (java.io.IOException x) { JOURNAL.warn("nexus/bedrock.json : {}", x.toString()); } if (!Traducteur.ordre("oublier")) { Traducteur.lancer(); Traducteur.dire(Component.literal("La passerelle démarre : redemande dans quelques secondes")); } return 1; }))));
    }
    private static String ou(Lieu l) { if (l == null) return "Aucune porte Bedrock par ici"; Bascule.Prete q = l.la; return "Monde " + l.adresse + " : " + (l.dedans ? "tu y es" : l.prete ? "prêt" : l.non != null ? l.non : !accords().contains(l.adresse) ? "il attend ton accord" : !l.lance ? "la passerelle démarre" : q == null || q.c == null || !q.c.isConnected() ? "il se relie" : q.entre == 0 ? "il se présente" : "il se charge, " + q.terrains + " terrains, " + l.calme) + (l.porte == null ? "" : ", porte à " + (int) l.porte.distanceTo(mc().player) + " blocs"); }
    private static void etat() { Traducteur.dire(Component.literal(ou(e))); JOURNAL.info("{} ; vu il y a {} ms, commencé il y a {} ms", ou(e), e == null ? -1 : maintenant() - e.vu, e == null ? -1 : maintenant() - e.debut); String c = Traducteur.compte; Traducteur.dire(Component.literal(!Traducteur.la() ? "Il manque la passerelle Bedrock dans " + Traducteur.DOSSIER : c == null ? "Passerelle Bedrock arrêtée" : c.isEmpty() ? "Aucun compte Bedrock relié " : "Compte Bedrock : " + c + " ").append(bouton(c == null || c.isEmpty() ? "[Relier]" : "[Oublier]", c == null || c.isEmpty() ? "/bedrock connecter" : "/bedrock oublier"))); }
    private Escale() {}
}
