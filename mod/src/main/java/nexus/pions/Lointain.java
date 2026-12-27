package nexus.pions;

import io.netty.buffer.ByteBuf;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.codec.*;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.level.ChunkDataEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Le VRAI terrain au-delà des chunks chargés, pour les dimensions qui ont un panorama ({@link Panorama}, `panoramas` dans regles.json) : des carrés de vrais blocs ({@link Volume}) lus dans les chunks déjà fabriqués, simplifiés
 * de plus en plus loin, gardés sur le disque (nexus/lointain/MONDE) et refaits quand un bloc change. Ici non plus aucun chunk n'est créé : là où il n'y en a pas encore, le panorama en mailles reste.
 * `nexus/lointain/modele/DIMENSION/0.x.z` : des carrés tirés du même monde fabriqué ailleurs ; ils servent tant que le vrai chunk n'existe pas ici.
 */
public final class Lointain {
    // --- les messages ---------------------------------------------------------------------------------------------------------
    private static final StreamCodec<ByteBuf, String> NOM = ByteBufCodecs.stringUtf8(128); private static final int ETATS = 8192, OCTETS = 1 << 19;
    public record Demande(String dimension, int niveau, int x, int z) implements CustomPacketPayload {
        public static final Type<Demande> T = new Type<>(ResourceLocation.fromNamespaceAndPath("nexus", "lointain_demande"));
        public static final StreamCodec<ByteBuf, Demande> C = StreamCodec.composite(NOM, Demande::dimension, ByteBufCodecs.VAR_INT, Demande::niveau, ByteBufCodecs.VAR_INT, Demande::x, ByteBufCodecs.VAR_INT, Demande::z, Demande::new);
        @Override public Type<Demande> type() { return T; }
    }
    /** Les états de blocs voyagent par numéro, écrits et lus pendant le message : ce sont donc ceux de l'autre bout (pions/Table). Corps vide : rien là-bas pour l'instant. */
    private static final StreamCodec<ByteBuf, BlockState> ETAT = ByteBufCodecs.VAR_INT.map(i -> { BlockState s = Block.BLOCK_STATE_REGISTRY.byId(i); return s == null ? net.minecraft.world.level.block.Blocks.STONE.defaultBlockState() : s; }, s -> Math.max(0, Block.BLOCK_STATE_REGISTRY.getId(s)));
    public record Vu(Demande quoi, List<BlockState> etats, byte[] corps) implements CustomPacketPayload {
        public static final Type<Vu> T = new Type<>(ResourceLocation.fromNamespaceAndPath("nexus", "lointain"));
        public static final StreamCodec<ByteBuf, Vu> C = StreamCodec.composite(Demande.C, Vu::quoi, ETAT.apply(ByteBufCodecs.list(ETATS)), Vu::etats, ByteBufCodecs.byteArray(OCTETS), Vu::corps, Vu::new);
        @Override public Type<Vu> type() { return T; }
    }
    /** Des carrés de niveau 0 où quelqu'un a construit : à redemander, avec ceux qui les contiennent. */
    public record Change(String dimension, List<Long> ou) implements CustomPacketPayload {
        public static final Type<Change> T = new Type<>(ResourceLocation.fromNamespaceAndPath("nexus", "lointain_change"));
        public static final StreamCodec<ByteBuf, Change> C = StreamCodec.composite(NOM, Change::dimension, ByteBufCodecs.VAR_LONG.apply(ByteBufCodecs.list(4096)), Change::ou, Change::new);
        @Override public Type<Change> type() { return T; }
    }

    // --- le serveur : un seul fil fait tout, le fil du jeu ne fait que demander et envoyer -----------------------------------------------
    private static final int DEBIT = 120, REESSAI = 600_000; /** Un changement attend un peu : on construit rarement un seul bloc. */ private static final int CALME = 8_000, /** Le même carré n'est pas refait plus souvent : l'herbe pousse et l'eau coule toutes seules. */ REPOS = 30_000;
    private static final class Garde<V> extends LinkedHashMap<Demande, V> { final int max; Garde(int m) { super(64, .75f, true); max = m; } @Override protected boolean removeEldestEntry(Map.Entry<Demande, V> e) { return size() > max; } }
    private static final Map<Demande, Vu> PRETS = Collections.synchronizedMap(new Garde<>(600)); private static final Map<Demande, Long> ABSENTS = new ConcurrentHashMap<>();
    // à lui seul
    private static final Map<Demande, Volume> VOLUMES = new Garde<>(400); private static final Map<Demande, long[]> EMPREINTES = new Garde<>(4000); private static final Map<Demande, Long> CHANGES = new ConcurrentHashMap<>(), REFAITS = new HashMap<>();
    private static final Map<Demande, Set<UUID>> ATTENDUS = new HashMap<>(); private static final Map<UUID, int[]> COMPTES = new HashMap<>();
    private static ThreadPoolExecutor fil; private static volatile long calcul, octets, disque; private static volatile int nombre, envois; private static volatile String cuisson = "";
    /** Un joueur qui attend passe avant ce qu'on prépare d'avance. */
    private record Tache(int rang, long numero, Runnable quoi) implements Runnable, Comparable<Tache> { public void run() { quoi.run(); } public int compareTo(Tache t) { return rang != t.rang ? Integer.compare(rang, t.rang) : Long.compare(numero, t.numero); } }
    private static final java.util.concurrent.atomic.AtomicLong NUMERO = new java.util.concurrent.atomic.AtomicLong(); private static void faire(int rang, Runnable r) { fil().execute(new Tache(rang, NUMERO.getAndIncrement(), r)); }
    private static synchronized Executor fil() { if (fil == null) fil = new ThreadPoolExecutor(1, 1, 0, TimeUnit.SECONDS, new PriorityBlockingQueue<>(), r -> { Thread f = new Thread(r, "nexus-lointain"); f.setDaemon(true); f.setPriority(Thread.MIN_PRIORITY); return f; }, new ThreadPoolExecutor.DiscardPolicy()); return fil; }
    private static ServerLevel monde(MinecraftServer s, String d) { ServerLevel l = Regles.SERVEUR.panoramas.containsKey(d) ? s.getLevel(ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(d))) : null; return l != null && l.dimensionType().hasSkyLight() && l.getHeight() <= Volume.HAUT_MAX ? l : null; }

    public static void brancher(IEventBus jeu) { jeu.addListener(Lointain::sauve); jeu.addListener((ServerTickEvent.Post e) -> { if (e.getServer().getTickCount() % 20 == 7) changements(e.getServer()); }); }
    public static void demande(ServerPlayer j, Demande d) {
        MinecraftServer s = j.server; if (d.niveau < 0 || d.niveau >= Volume.NIVEAUX || Math.abs((long) d.x * Volume.cote(d.niveau)) > 30_000_000L || Math.abs((long) d.z * Volume.cote(d.niveau)) > 30_000_000L) return; ServerLevel l = monde(s, d.dimension); if (l == null) return;
        int t = s.getTickCount(); int[] n = COMPTES.computeIfAbsent(j.getUUID(), k -> new int[]{t, 0}); if (t - n[0] >= 20 || t < n[0]) { n[0] = t; n[1] = 0; } if (++n[1] > DEBIT) return;
        Vu v = PRETS.get(d); if (v != null) { envoyer(j, v); return; } if (absent(d)) { envoyer(j, new Vu(d, List.of(), new byte[0])); return; } Set<UUID> q = ATTENDUS.get(d); if (q != null) { q.add(j.getUUID()); return; } if (ATTENDUS.size() > 2048) return; ATTENDUS.put(d, new HashSet<>(Set.of(j.getUUID())));
        faire(1, () -> { Vu r; try { r = faire(l, d); } catch (Throwable e) { Etranger.LOG.error("Lointain {} : {}", d, e.toString(), e); r = new Vu(d, List.of(), new byte[0]); } Vu f = r; s.execute(() -> { Set<UUID> a = ATTENDUS.remove(d); if (a != null) for (UUID u : a) { ServerPlayer p = s.getPlayerList().getPlayer(u); if (p != null) envoyer(p, f); } }); });
    }
    private static void envoyer(ServerPlayer j, Vu v) { envois++; octets += v.corps.length; PacketDistributor.sendToPlayer(j, v); }
    private static boolean absent(Demande d) { Long t = ABSENTS.get(d); if (t == null) return false; if (System.currentTimeMillis() - t < REESSAI) return true; ABSENTS.remove(d); return false; }
    private static Vu faire(ServerLevel l, Demande d) {
        Volume v = prendre(l, d); if (v == null) return new Vu(d, List.of(), new byte[0]); Volume[] q = new Volume[9]; for (int i = 0; i < 9; i++) q[i] = i == 4 ? v : prendre(l, new Demande(d.dimension, d.niveau, d.x + i % 3 - 1, d.z + i / 3 - 1));
        long a = System.nanoTime(); var e = Volume.envoyer(q); calcul += System.nanoTime() - a; Vu r = e.etats().size() > ETATS || e.corps().length > OCTETS ? new Vu(d, List.of(), new byte[0]) : new Vu(d, e.etats(), e.corps()); PRETS.put(d, r); return r;
    }

    // --- prendre un carré : en mémoire, sur le disque, sinon le faire -------------------------------------------------------------------
    private static Path dossier(ServerLevel l) { return net.neoforged.fml.loading.FMLPaths.GAMEDIR.get().resolve("nexus/lointain").resolve(l.getServer().getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT).toAbsolutePath().normalize().getFileName().toString()).resolve(nom(l)); }
    private static String nom(ServerLevel l) { return l.dimension().location().toString().replace(':', '.').replace('/', '.'); }
    private static String nom(Demande d) { return d.niveau + "." + d.x + "." + d.z; }
    /** Un fichier vide : rien n'existe là, inutile de revérifier. */ private static boolean vide(Path p) { try { return Files.size(p) == 0; } catch (IOException e) { return false; } }
    private static Volume relire(Path p) { try { return Files.exists(p) && !vide(p) ? Volume.relire(Files.readAllBytes(p)) : null; } catch (IOException | RuntimeException e) { Etranger.LOG.warn("Lointain : {} illisible, refait", p); return null; } }
    private static Volume prendre(ServerLevel l, Demande d) {
        Volume v = VOLUMES.get(d); if (v != null) return v; if (absent(d)) return null; Path p = dossier(l).resolve(nom(d)); int bas = l.getMinBuildHeight(), haut = l.getHeight(); if (!possible(l, d)) return null;
        if (vide(p)) { ABSENTS.put(d, System.currentTimeMillis()); return null; } v = relire(p); if (v != null && (v.bas != bas || v.haut != haut)) v = null;
        if (v == null) {
            long a;
            if (d.niveau == 0) { CompoundTag[] c = new CompoundTag[16]; for (int k = 0; k < 16; k++) c[k] = chunk(l, d.x * 4 + (k & 3), d.z * 4 + (k >> 2)); Volume m = relire(net.neoforged.fml.loading.FMLPaths.GAMEDIR.get().resolve("nexus/lointain/modele").resolve(nom(l)).resolve(nom(d))); if (m != null && (m.bas != bas || m.haut != haut)) m = null; a = System.nanoTime(); v = Volume.lire(d.x, d.z, bas, haut, c, m); }
            else { Volume[] q = new Volume[4]; for (int k = 0; k < 4; k++) q[k] = prendre(l, new Demande(d.dimension, d.niveau - 1, d.x * 2 + (k & 1), d.z * 2 + (k >> 1))); a = System.nanoTime(); v = Volume.reunir(d.niveau, d.x, d.z, q); }
            calcul += System.nanoTime() - a; nombre++; if (v == null) { if (ABSENTS.size() > 20_000) ABSENTS.clear(); ABSENTS.put(d, System.currentTimeMillis()); try { Files.createDirectories(p.getParent()); Files.write(p, new byte[0]); } catch (IOException e) { /* il sera revérifié */ } return null; }
            try { Files.createDirectories(p.getParent()); Path t = p.resolveSibling(p.getFileName() + ".tmp"); Files.write(t, v.ecrire()); Files.move(t, p, StandardCopyOption.REPLACE_EXISTING); } catch (IOException e) { Etranger.LOG.warn("Lointain : {} pas gardé ({})", p, e.toString()); }
        }
        if (d.niveau == 0) EMPREINTES.put(d, v.empreintes); VOLUMES.put(d, v); return v;
    }
    /** Y a-t-il là au moins un fichier de région, ou un carré du modèle ? Sinon, inutile de demander mille chunks un par un. */
    private static boolean possible(ServerLevel l, Demande d) {
        int r = Math.max(0, d.niveau - 3), c = d.niveau >= 3 ? 1 << r : 1; for (int j = 0; j < c; j++) for (int i = 0; i < c; i++) { int x = d.niveau >= 3 ? (d.x << r) + i : d.x >> 3 - d.niveau, z = d.niveau >= 3 ? (d.z << r) + j : d.z >> 3 - d.niveau; if (region(l, new Demande(d.dimension, -1, x, z))) return true; } return false;
    }
    /** Par région (512 blocs) : jusqu'à quand on s'en souvient. */ private static final Map<Demande, Long> REGIONS = new HashMap<>(); private static final Map<String, Set<Long>> MODELES = new HashMap<>();
    private static boolean region(ServerLevel l, Demande k) {
        long t = System.currentTimeMillis(); Long v = REGIONS.get(k); if (v != null && Math.abs(v) > t) return v > 0;
        boolean la = Files.exists(net.minecraft.world.level.dimension.DimensionType.getStorageFolder(l.dimension(), l.getServer().getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT)).resolve("region/r." + k.x + "." + k.z + ".mca")) || MODELES.computeIfAbsent(k.dimension, n -> { Set<Long> m = new HashSet<>(); try (var f = Files.list(net.neoforged.fml.loading.FMLPaths.GAMEDIR.get().resolve("nexus/lointain/modele").resolve(nom(l)))) { f.forEach(p -> { String[] q = p.getFileName().toString().split("\\."); if (q.length == 3 && q[0].equals("0")) try { m.add(ChunkPos.asLong(Integer.parseInt(q[1]) >> 3, Integer.parseInt(q[2]) >> 3)); } catch (NumberFormatException e) { /* autre chose */ } }); } catch (IOException e) { /* pas de modèle */ } return m; }).contains(ChunkPos.asLong(k.x, k.z));
        if (REGIONS.size() > 10_000) REGIONS.clear(); REGIONS.put(k, la ? t + 3_600_000 : -(t + 20_000)); return la;
    }
    /** Le chunk tel qu'il est écrit, sans jamais le fabriquer ; ce qui attend d'être écrit compte aussi. */
    private static CompoundTag chunk(ServerLevel l, int x, int z) { long a = System.nanoTime(); try { return l.getChunkSource().chunkMap.read(new ChunkPos(x, z)).get(20, TimeUnit.SECONDS).orElse(null); } catch (InterruptedException | ExecutionException | TimeoutException e) { return null; } finally { disque += System.nanoTime() - a; } }

    // --- quand quelqu'un construit --------------------------------------------------------------------------------------------------------
    /** Un chunk part vers le disque (dix secondes au plus après un changement) : ses blocs sont-ils ceux qu'on montre au loin ? */
    private static void sauve(ChunkDataEvent.Save e) {
        if (Regles.SERVEUR.panoramas.isEmpty() || !(e.getLevel() instanceof ServerLevel l)) return; String d = l.dimension().location().toString(); if (monde(l.getServer(), d) == null) return; CompoundTag t = e.getData(); if (!Volume.fini(t)) return; ChunkPos c = e.getChunk().getPos();
        faire(0, () -> {
            Demande k = new Demande(d, 0, c.x >> 2, c.z >> 2); long[] m = EMPREINTES.get(k); if (m == null) { Volume v = absent(k) ? null : relire(dossier(l).resolve(nom(k))); if (v == null) { if (ABSENTS.remove(k) != null || vide(dossier(l).resolve(nom(k))) || grand(l, k)) CHANGES.putIfAbsent(k, System.currentTimeMillis()); return; } EMPREINTES.put(k, m = v.empreintes); }
            long h = Volume.empreinte(t); int i = (c.z & 3) << 2 | c.x & 3; if (m[i] == h) return; m[i] = h; long a = System.currentTimeMillis(); CHANGES.put(k, a);
        });
    }
    /** Un carré plus gros a déjà été fait sans lui. */ private static boolean grand(ServerLevel l, Demande k) { for (int n = 1; n < Volume.NIVEAUX; n++) if (Files.exists(dossier(l).resolve(n + "." + (k.x >> n) + "." + (k.z >> n)))) return true; return false; }
    private static void oublier(Path p) { try { Files.deleteIfExists(p); } catch (IOException e) { /* il sera refait par-dessus */ } }
    private static void changements(MinecraftServer s) {
        if (CHANGES.isEmpty()) return; long t = System.currentTimeMillis(); Map<String, List<Long>> m = new HashMap<>(); for (var i = CHANGES.entrySet().iterator(); i.hasNext(); ) { var e = i.next(); if (t - e.getValue() < CALME || t - REFAITS.getOrDefault(e.getKey(), 0L) < REPOS) continue; var l = m.computeIfAbsent(e.getKey().dimension, k -> new ArrayList<>()); if (l.size() >= 400) continue; l.add(ChunkPos.asLong(e.getKey().x, e.getKey().z)); REFAITS.put(e.getKey(), t); i.remove(); }
        if (REFAITS.size() > 5000) REFAITS.values().removeIf(v -> t - v > REPOS); m.forEach((d, l) -> { ServerLevel w = monde(s, d); if (w != null) faire(0, () -> {
            // Sous terre, il se passe toujours quelque chose : on refait le carré, et on ne prévient que si ce qu'on voit de loin a changé.
            Set<Long> vus = new LinkedHashSet<>();
            for (long p : l) {
                int x = ChunkPos.getX(p), z = ChunkPos.getZ(p); Demande k = new Demande(d, 0, x, z); Volume avant = VOLUMES.remove(k); Path f = dossier(w).resolve(nom(k)); if (avant == null) avant = relire(f);
                EMPREINTES.remove(k); ABSENTS.remove(k); oublier(f); Volume apres = prendre(w, k); if (avant != null && apres != null && avant.pareil(apres)) continue;
                for (int n = 1; n < Volume.NIVEAUX; n++) { Demande g = new Demande(d, n, x >> n, z >> n); VOLUMES.remove(g); ABSENTS.remove(g); oublier(dossier(w).resolve(nom(g))); }
                for (int q = 0; q < 9; q++) vus.add(ChunkPos.asLong(x + q % 3 - 1, z + q / 3 - 1)); // le bord des voisins le montre aussi
            }
            if (vus.isEmpty()) return; for (long p : vus) for (int n = 0; n < Volume.NIVEAUX; n++) PRETS.remove(new Demande(d, n, ChunkPos.getX(p) >> n, ChunkPos.getZ(p) >> n));
            Change c = new Change(d, new ArrayList<>(vus)); s.execute(() -> { for (ServerPlayer j : s.getPlayerList().getPlayers()) if (j.connection.hasChannel(Change.T)) PacketDistributor.sendToPlayer(j, c); }); }); });
    }

    // --- d'avance ---------------------------------------------------------------------------------------------------------------------------
    /** Tout faire autour d'un point, dans toutes les dimensions qui ont un panorama ; {@link #etat} dit où ça en est. */
    public static void cuire(MinecraftServer s, int cx, int cz, int rayon) {
        for (String d : Regles.SERVEUR.panoramas.keySet()) { ServerLevel l = monde(s, d); if (l == null) continue; for (int n = 0; n < Volume.NIVEAUX; n++) { int c = Volume.cote(n), n0 = n; for (int z = Math.floorDiv(cz - rayon, c); z <= Math.floorDiv(cz + rayon, c); z++) { int z0 = z; faire(2, () -> { for (int x = Math.floorDiv(cx - rayon, c); x <= Math.floorDiv(cx + rayon, c); x++) { cuisson = d + " " + n0 + "." + x + "." + z0; try { prendre(l, new Demande(d, n0, x, z0)); } catch (RuntimeException e) { Etranger.LOG.error("Lointain {}", cuisson, e); } } cuisson = ""; }); } } }
    }
    public static String etat() { return "Vrai terrain : " + nombre + " carrés faits en " + calcul / 1_000_000 + " ms (et " + disque / 1_000_000 + " à lire les chunks) · " + envois + " envoyés, " + octets / 1024 + " Ko · " + (fil == null ? 0 : fil.getQueue().size()) + " en attente " + cuisson; }
    static void vider() { synchronized (Lointain.class) { if (fil != null) { fil.shutdownNow(); try { fil.awaitTermination(5, TimeUnit.SECONDS); } catch (InterruptedException e) { Thread.currentThread().interrupt(); } } fil = null; } PRETS.clear(); ABSENTS.clear(); VOLUMES.clear(); EMPREINTES.clear(); REGIONS.clear(); MODELES.clear(); CHANGES.clear(); REFAITS.clear(); ATTENDUS.clear(); COMPTES.clear(); calcul = octets = disque = 0; nombre = envois = 0; }
    private Lointain() {}
}
