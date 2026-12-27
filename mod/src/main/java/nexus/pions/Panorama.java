package nexus.pions;

import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Function;
import java.util.zip.*;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.*;
import net.minecraft.network.codec.*;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.level.biome.Biome;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Le paysage au-delà des chunks chargés : des hauteurs et des couleurs en grosses mailles, calculées sans fabriquer un seul chunk. Le jeu du joueur demande les carrés qui lui manquent, une fois, et les dessine
 * (client/Panoramas). `panoramas` dans regles.json dit quelles dimensions en ont un ; un mod du serveur peut donner son propre calcul ({@link #source}), sinon on interroge le générateur de la dimension.
 */
public final class Panorama {
    /** Mailles par côté d'un carré ; une rangée de plus tout autour, pour que deux carrés voisins se raccordent. */
    public static final int COTE = 64, BORD = COTE + 2, NIVEAUX = 5, OCTETS = 1 << 16, PORTEE = 2048;
    /** Côté d'une maille, en blocs : 2, 4, 8, 16, 32. */ public static int pas(int niveau) { return 2 << niveau; }
    /** Côté d'un carré, en blocs. */ public static int cote(int niveau) { return COTE * pas(niveau); }

    /** Un carré : le dessus de chaque maille (la première hauteur vide) et sa couleur, 0xGGRRVVBB ; GG : combien elle varie d'un bloc à l'autre, 0 pour l'eau. */
    public static final class Carre {
        public final int niveau, x, z; public final short[] hauteurs = new short[BORD * BORD]; public final int[] couleurs = new int[BORD * BORD];
        public Carre(int n, int x, int z) { niveau = n; this.x = x; this.z = z; }
        /** Le bloc au milieu de la maille i (0 à BORD - 1 ; 0 et BORD - 1 sont chez les voisins). */ public int blocX(int i) { return x * cote(niveau) + (i - 1) * pas(niveau) + pas(niveau) / 2; } public int blocZ(int j) { return z * cote(niveau) + (j - 1) * pas(niveau) + pas(niveau) / 2; }
        public void poser(int i, int j, int hauteur, int couleur) { hauteurs[j * BORD + i] = (short) Math.clamp(hauteur, -4000, 4000); couleurs[j * BORD + i] = couleur; }
    }
    /** Remplit un carré. Appelée hors du fil du jeu : ne rien y lire du monde vivant. */
    public interface Source { void remplir(Carre c); }
    private static final Map<String, Function<ServerLevel, Source>> SOURCES = new ConcurrentHashMap<>();
    /** Un mod du serveur connaît son relief mieux que nous : à dire avant que le monde démarre. */
    public static void source(ResourceKey<net.minecraft.world.level.Level> d, Function<ServerLevel, Source> f) { SOURCES.put(d.location().toString(), f); }

    // --- écrire et relire ---------------------------------------------------------------------------------------------------
    static byte[] ecrire(Carre c) {
        int n = BORD * BORD; Map<Integer, Integer> palette = new LinkedHashMap<>(); byte[] ou = new byte[n], haut = new byte[2 * n];
        for (int i = 0; i < n; i++) { int k = c.couleurs[i]; Integer p = palette.get(k); if (p == null) { if (palette.size() < 256) palette.put(k, p = palette.size()); else p = proche(palette, k); } ou[i] = (byte) (int) p; int d = c.hauteurs[i] - (i % BORD == 0 ? i == 0 ? 0 : c.hauteurs[i - BORD] : c.hauteurs[i - 1]), z = d << 1 ^ d >> 31; haut[i] = (byte) z; haut[n + i] = (byte) (z >> 8); }
        var s = new ByteArrayOutputStream(); try (var o = new DataOutputStream(new DeflaterOutputStream(s))) { o.writeByte(palette.size() - 1); for (int k : palette.keySet()) o.writeInt(k); o.write(ou); o.write(haut); } catch (IOException e) { throw new UncheckedIOException(e); } return s.toByteArray();
    }
    private static int proche(Map<Integer, Integer> p, int k) { int m = Integer.MAX_VALUE, r = 0; for (var e : p.entrySet()) { int d = 0; for (int i = 0; i < 32; i += 8) d += Math.abs((e.getKey() >> i & 255) - (k >> i & 255)); if (d < m) { m = d; r = e.getValue(); } } return r; }
    /** Venu d'un serveur inconnu : null si ce n'est pas un carré. */
    public static Carre lire(int niveau, int x, int z, byte[] b) {
        if (niveau < 0 || niveau >= NIVEAUX || b.length > OCTETS) return null; int n = BORD * BORD; Carre c = new Carre(niveau, x, z);
        try (var o = new DataInputStream(new InflaterInputStream(new ByteArrayInputStream(b)))) {
            int[] p = new int[o.readUnsignedByte() + 1]; for (int i = 0; i < p.length; i++) p[i] = o.readInt(); byte[] ou = new byte[n], haut = new byte[2 * n]; o.readFully(ou); o.readFully(haut);
            for (int i = 0; i < n; i++) { int k = ou[i] & 255, v = haut[i] & 255 | (haut[n + i] & 255) << 8; if (k >= p.length) return null; int h = (i % BORD == 0 ? i == 0 ? 0 : c.hauteurs[i - BORD] : c.hauteurs[i - 1]) + (v >>> 1 ^ -(v & 1)); if (h < -4000 || h > 4000) return null; c.hauteurs[i] = (short) h; c.couleurs[i] = p[k]; } return c;
        } catch (IOException e) { return null; }
    }

    // --- les messages ---------------------------------------------------------------------------------------------------------
    private static final StreamCodec<ByteBuf, String> NOM = ByteBufCodecs.stringUtf8(128);
    public record Demande(String dimension, int niveau, int x, int z) implements CustomPacketPayload {
        public static final Type<Demande> T = new Type<>(ResourceLocation.fromNamespaceAndPath("nexus", "panorama_demande"));
        public static final StreamCodec<ByteBuf, Demande> C = StreamCodec.composite(NOM, Demande::dimension, ByteBufCodecs.VAR_INT, Demande::niveau, ByteBufCodecs.VAR_INT, Demande::x, ByteBufCodecs.VAR_INT, Demande::z, Demande::new);
        @Override public Type<Demande> type() { return T; }
    }
    public record Vu(Demande quoi, byte[] corps) implements CustomPacketPayload {
        public static final Type<Vu> T = new Type<>(ResourceLocation.fromNamespaceAndPath("nexus", "panorama"));
        public static final StreamCodec<ByteBuf, Vu> C = StreamCodec.composite(Demande.C, Vu::quoi, ByteBufCodecs.byteArray(OCTETS), Vu::corps, Vu::new);
        @Override public Type<Vu> type() { return T; }
    }

    // --- le serveur -----------------------------------------------------------------------------------------------------------
    /** Demandes qu'un joueur peut faire par seconde ; au-delà, il redemandera. */ private static final int DEBIT = 40, GARDES = 3000;
    private static final Map<Demande, byte[]> FAITS = Collections.synchronizedMap(new LinkedHashMap<>(64, .75f, true) { @Override protected boolean removeEldestEntry(Map.Entry<Demande, byte[]> e) { return size() > GARDES; } });
    private static final Map<Demande, Set<UUID>> ATTENDUS = new HashMap<>(); private static final Map<UUID, int[]> COMPTES = new HashMap<>(); private static final Map<String, Source> OUVERTES = new HashMap<>(); private static ThreadPoolExecutor fil; private static long calcul; private static int nombre;
    /** Un joueur demande un carré : tout de suite s'il est déjà fait, sinon quand le fil de fond l'aura calculé. */
    public static void demande(ServerPlayer j, Demande d) {
        MinecraftServer s = j.server; if (d.niveau < 0 || d.niveau >= NIVEAUX || !Regles.SERVEUR.panoramas.containsKey(d.dimension) || Math.abs((long) d.x * cote(d.niveau)) > 30_000_000L || Math.abs((long) d.z * cote(d.niveau)) > 30_000_000L) return;
        int t = s.getTickCount(); int[] n = COMPTES.computeIfAbsent(j.getUUID(), k -> new int[]{t, 0}); if (t - n[0] >= 20 || t < n[0]) { n[0] = t; n[1] = 0; } if (++n[1] > DEBIT) return;
        byte[] b = FAITS.get(d); if (b != null) { PacketDistributor.sendToPlayer(j, new Vu(d, b)); return; }
        Set<UUID> l = ATTENDUS.get(d); if (l != null) { l.add(j.getUUID()); return; } ServerLevel m = s.getLevel(ResourceKey.create(net.minecraft.core.registries.Registries.DIMENSION, ResourceLocation.parse(d.dimension))); if (m == null) return;
        Source o = OUVERTES.computeIfAbsent(d.dimension, k -> SOURCES.getOrDefault(k, Panorama::generateur).apply(m)); if (fil == null) { fil = new ThreadPoolExecutor(1, 1, 0, TimeUnit.SECONDS, new ArrayBlockingQueue<>(1024), r -> { Thread f = new Thread(r, "nexus-panorama"); f.setDaemon(true); f.setPriority(Thread.MIN_PRIORITY); return f; }, new ThreadPoolExecutor.AbortPolicy()); }
        ATTENDUS.put(d, new HashSet<>(Set.of(j.getUUID())));
        try { fil.execute(() -> { byte[] r = null; try { long a = System.nanoTime(); Carre c = new Carre(d.niveau, d.x, d.z); o.remplir(c); r = ecrire(c); calcul += System.nanoTime() - a; nombre++; FAITS.put(d, r); } catch (Throwable e) { Etranger.LOG.error("Panorama {} : {}", d, e.toString(), e); } byte[] f = r; s.execute(() -> { Set<UUID> q = ATTENDUS.remove(d); if (f != null && q != null) for (UUID u : q) { ServerPlayer p = s.getPlayerList().getPlayer(u); if (p != null) PacketDistributor.sendToPlayer(p, new Vu(d, f)); } }); }); } catch (RejectedExecutionException e) { ATTENDUS.remove(d); }
    }
    /** Pour /nexus panorama : ce que ça a coûté. */
    public static String etat() { long o = 0; synchronized (FAITS) { for (byte[] b : FAITS.values()) o += b.length; } return "Panorama : " + Regles.SERVEUR.panoramas + " · " + nombre + " carrés calculés, " + (nombre == 0 ? 0 : calcul / nombre / 1000) / 1000f + " ms chacun · " + FAITS.size() + " gardés, " + o / 1024 + " Ko"; }
    static void vider() { if (fil != null) fil.shutdownNow(); fil = null; FAITS.clear(); ATTENDUS.clear(); COMPTES.clear(); OUVERTES.clear(); calcul = nombre = 0; }

    // --- sans rien écrire : le générateur de la dimension ---------------------------------------------------------------------
    private static final int GRAIN = 0x60 << 24;
    /** Une colonne par maille, demandée au générateur (celle qui sert à poser les structures) : aucun chunk ne se crée. La couleur vient du biome. */
    private static Source generateur(ServerLevel m) {
        var g = m.getChunkSource().getGenerator(); var hasard = m.getChunkSource().randomState(); int bas = m.getMinBuildHeight(), haut = m.getMaxBuildHeight(); var hauteurs = net.minecraft.world.level.LevelHeightAccessor.create(bas, haut - bas);
        return c -> {
            for (int j = 0; j < BORD; j++) for (int i = 0; i < BORD; i++) {
                int x = c.blocX(i), z = c.blocZ(j), y = haut - 1; var colonne = g.getBaseColumn(x, z, hauteurs, hasard); while (y > bas && colonne.getBlock(y).isAir()) y--; boolean eau = !colonne.getBlock(y).getFluidState().isEmpty();
                Holder<Biome> b = g.getBiomeSource().getNoiseBiome(QuartPos.fromBlock(x), QuartPos.fromBlock(y), QuartPos.fromBlock(z), hasard.sampler()); Biome v = b.value(); boolean froid = v.coldEnoughToSnow(new BlockPos(x, y, z)); int h = y + 1, k;
                if (eau) k = froid ? 0xA5C2F5 | GRAIN / 4 : fois(v.getWaterColor(), .72f);
                else if (b.is(BiomeTags.IS_BADLANDS)) k = 0xB4683A | GRAIN; else if (b.is(BiomeTags.IS_BEACH) || b.is(net.neoforged.neoforge.common.Tags.Biomes.IS_DESERT)) k = 0xDBCFA0 | GRAIN / 2; else if (b.is(BiomeTags.IS_NETHER)) k = 0x6B2B2A | GRAIN; else if (b.is(BiomeTags.IS_END)) k = 0xDBDE9E | GRAIN;
                else {
                    int herbe = v.getSpecialEffects().getGrassColorOverride().orElseGet(() -> climat(v)); boolean dense = b.is(BiomeTags.IS_JUNGLE) || b.is(BiomeTags.IS_TAIGA) || b.is(BiomeTags.IS_FOREST);
                    if (dense && hasard(x, z) < .62f) { h += 5 + (int) (hasard(z, x) * 4); k = froid ? 0xDDE6E8 | GRAIN : fois(v.getSpecialEffects().getFoliageColorOverride().orElse(herbe), .5f) | GRAIN; } else k = froid ? 0xF3FAFA | GRAIN / 4 : fois(herbe, .6f) | GRAIN;
                } c.poser(i, j, h, k);
            }
        };
    }
    /** La table des couleurs d'herbe n'existe que dans le jeu d'un joueur : ses trois coins suffisent. */
    private static int climat(Biome b) { float t = Math.clamp(b.getModifiedClimateSettings().temperature(), 0, 1), p = Math.clamp(b.getModifiedClimateSettings().downfall(), 0, 1) * t; return melange(melange(0x80B497, 0xBFB755, t), 0x47CD33, p); }
    /** De 0 à 1, toujours le même au même endroit. */ public static float hasard(int x, int z) { int h = x * 374761393 + z * 668265263; h = (h ^ h >>> 13) * 1274126177; return ((h ^ h >>> 16) & 0xFFFF) / 65536f; }
    public static int fois(int c, float f) { int o = 0; for (int i = 0; i < 24; i += 8) o |= Math.clamp((int) ((c >> i & 255) * f), 0, 255) << i; return o; }
    public static int melange(int a, int b, float f) { int o = 0; for (int i = 0; i < 24; i += 8) o |= (int) ((a >> i & 255) + ((b >> i & 255) - (a >> i & 255)) * f) << i; return o; }
    /** Pour les essais. */ public static byte[] essaiEcrire(Carre c) { return ecrire(c); } public static Carre essaiCalculer(ServerLevel l, int n, int x, int z) { Carre c = new Carre(n, x, z); generateur(l).remplir(c); return c; }
    private Panorama() {}
}
