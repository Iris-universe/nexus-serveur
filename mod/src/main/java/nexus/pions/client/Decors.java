package nexus.pions.client;

import java.io.*;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.*;
import net.minecraft.core.registries.*;
import net.minecraft.nbt.*;
import net.minecraft.resources.*;
import net.minecraft.world.level.biome.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import nexus.pions.*;

/**
 * Le décor vu par une porte est copié dans un monde caché du serveur d'ici, qui ne connaît pas les blocs de là-bas : il met à la place un bloc du jeu de la même couleur. Le joueur, lui, a reçu les vrais en approchant :
 * il les pose par-dessus, dans ses images seulement.
 */
final class Decors {
    private static final class Decor { String monde; BlockPos coin; CompoundTag[] noms; int[] ou, quoi; int l, h, i = -1, poses, repos; List<Holder<Biome>> biomes = List.of(); int[] cases; }
    private static final Map<Integer, Decor> DECORS = new HashMap<>(); private static int tour;
    static void brancher(IEventBus jeu) { jeu.addListener((ClientTickEvent.Post e) -> { if (Minecraft.getInstance().level == null) { DECORS.clear(); return; } tour++; if (!DECORS.isEmpty()) for (Decor d : DECORS.values()) if (tour >= d.repos) poser(d); }); }
    static void recevoir(Etranger.Decor d) {
        if (d.octets().length == 0) { DECORS.remove(d.place()); return; }
        try { CompoundTag t = NbtIo.read(new DataInputStream(new ByteArrayInputStream(Accueil.gonfler(d.octets(), 4 << 20))), NbtAccounter.create(16 << 20)); Decor x = new Decor(); x.monde = t.getString("monde"); x.coin = new BlockPos(t.getInt("x"), t.getInt("y"), t.getInt("z")); x.l = t.getInt("l"); x.h = t.getInt("h"); x.ou = t.getIntArray("ou"); x.quoi = t.getIntArray("quoi"); var p = t.getList("palette", Tag.TAG_COMPOUND); x.noms = new CompoundTag[p.size()]; for (int i = 0; i < x.noms.length; i++) x.noms[i] = p.getCompound(i);
            if (!x.monde.startsWith("nexus:miroir") || x.ou.length != x.quoi.length || x.l < 1 || x.l > 256 || x.h < 1 || x.h > 256 || d.place() < 0 || d.place() > 64) return; for (int i = 1; i < x.ou.length; i++) x.ou[i] += x.ou[i - 1]; for (int i = 0; i < x.ou.length; i++) if (x.ou[i] < 0 || x.ou[i] >= x.l * x.l * x.h || x.quoi[i] < 0 || x.quoi[i] >= x.noms.length) return; teindre(x, t.getIntArray("teintes"), t.getIntArray("biomes"), t.getIntArray("climats")); DECORS.put(d.place(), x);
        } catch (IOException | RuntimeException e) { Etranger.LOG.warn("Décor illisible : {}", e.toString()); }
    }
    private static void poser(Decor d) {
        ClientLevel l = Mondes.trouver(ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(d.monde))); if (l == null) return; if (tour >= d.repos) colorer(l, d); BlockState[] s = new BlockState[d.noms.length]; boolean un = false; for (int i = 0; i < s.length; i++) { s[i] = etat(d.noms[i]); un |= s[i] != null; } if (!un) { d.repos = tour + 20; return; }
        // par le dessus, quelques millisecondes par tour ; quand tout y est, un coup d'œil par seconde
        var p = new BlockPos.MutableBlockPos(); long dernier = Long.MIN_VALUE, fin = System.nanoTime() + 6_000_000; boolean la = false; if (d.i < 0) d.i = d.ou.length - 1;
        for (; d.i >= 0; d.i--) { if ((d.i & 127) == 0 && System.nanoTime() > fin) { d.i--; return; } BlockState b = s[d.quoi[d.i]]; if (b == null) continue; int o = d.ou[d.i]; p.set(d.coin.getX() + o % d.l, d.coin.getY() + o / (d.l * d.l), d.coin.getZ() + o / d.l % d.l); long c = net.minecraft.world.level.ChunkPos.asLong(p.getX() >> 4, p.getZ() >> 4); if (c != dernier) { dernier = c; la = l.getChunkSource().hasChunk(p.getX() >> 4, p.getZ() >> 4); } if (!la || l.getBlockState(p) == b) continue; l.setBlock(p, b, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE); d.poses++; }
        d.repos = tour + 20; if (d.poses > 0) Etranger.LOG.info("Décor de la porte : {} blocs de là-bas posés", d.poses); d.poses = 0;
    }
    // --- ses couleurs : des biomes à lui, posés dans ses images seulement
    private static void teindre(Decor d, int[] t, int[] c, int[] cl) {
        int n = (d.l + Decalque.CASE - 1) / Decalque.CASE, k = t.length / Decalque.TEINTES; if (k < 1 || k > Decalque.BIOMES || t.length % Decalque.TEINTES != 0 || c.length != n * n) return; for (int x : c) if (x < 0 || x >= k) return; List<Holder<Biome>> l = new ArrayList<>();
        for (int i = 0; i < k; i++) { int o = i * Decalque.TEINTES; var e = new BiomeSpecialEffects.Builder().waterColor(t[o + 2] & 0xFFFFFF).waterFogColor(t[o + 3] & 0xFFFFFF).skyColor(t[o + 4] & 0xFFFFFF).fogColor(t[o + 5] & 0xFFFFFF); float chaud = .8f, pluie = .4f; var melanges = BiomeSpecialEffects.GrassColorModifier.values();
            // sans couleur à lui, le biome prend celle de son climat, dans les images de ce jeu ; un univers d'avant la 0.82.1 ne dit pas son climat, et envoyait du noir : alors celle d'un pré
            boolean dit = cl.length == k * Decalque.CLIMATS; int q = dit ? cl[i * Decalque.CLIMATS + 2] : 3; if (dit) { chaud = Float.intBitsToFloat(cl[i * Decalque.CLIMATS]); pluie = Float.intBitsToFloat(cl[i * Decalque.CLIMATS + 1]); if (!Float.isFinite(chaud) || !Float.isFinite(pluie) || q < 0 || q >> 2 >= melanges.length) return; }
            if ((q & 1) == 0) e.grassColorModifier(melanges[q >> 2]); else if (dit || (t[o] & 0xFFFFFF) != 0) e.grassColorOverride(t[o] & 0xFFFFFF); if ((q & 2) != 0 && (dit || (t[o + 1] & 0xFFFFFF) != 0)) e.foliageColorOverride(t[o + 1] & 0xFFFFFF);
            l.add(Holder.direct(new Biome.BiomeBuilder().hasPrecipitation(false).temperature(chaud).downfall(pluie).specialEffects(e.build()).mobSpawnSettings(MobSpawnSettings.EMPTY).generationSettings(BiomeGenerationSettings.EMPTY).build())); }
        d.biomes = l; d.cases = c;
    }
    private static void colorer(ClientLevel l, Decor d) {
        if (d.biomes.isEmpty()) return; int n = (d.l + Decalque.CASE - 1) / Decalque.CASE; boolean change = false; var ids = l.registryAccess().registryOrThrow(Registries.BIOME).asHolderIdMap(); int x0 = d.coin.getX() - 16 >> 4, x1 = d.coin.getX() + d.l + 16 >> 4, z0 = d.coin.getZ() - 16 >> 4, z1 = d.coin.getZ() + d.l + 16 >> 4;
        for (int cx = x0; cx <= x1; cx++) for (int cz = z0; cz <= z1; cz++) {
            if (!l.getChunkSource().hasChunk(cx, cz)) continue; var c = l.getChunk(cx, cz); if (d.biomes.contains(c.getSection(0).getNoiseBiome(0, 0, 0))) continue; change = true;
            // le bord continue au-delà du décor : une couleur se mélange à ses voisines, et le ciel les regarde de loin
            var p = new net.minecraft.world.level.chunk.PalettedContainer<>(ids, d.biomes.getFirst(), net.minecraft.world.level.chunk.PalettedContainer.Strategy.SECTION_BIOMES);
            for (int q = 0; q < 64; q++) { int i = Math.clamp((cx * 16 + (q & 3) * 4 - d.coin.getX()) / Decalque.CASE, 0, n - 1), j = Math.clamp((cz * 16 + (q >> 2 & 3) * 4 - d.coin.getZ()) / Decalque.CASE, 0, n - 1); p.set(q & 3, q >> 4, q >> 2 & 3, d.biomes.get(d.cases[j * n + i])); }
            for (int y = 0; y < c.getSectionsCount(); y++) { c.getSection(y).biomes = p; l.setSectionDirtyWithNeighbors(cx, l.getSectionYFromSectionIndex(y), cz); }
        }
        if (change) l.clearTintCaches();
    }
    /** Le plus récent des univers approchés qui a ce nom. */
    private static BlockState etat(CompoundTag t) {
        ResourceLocation k = ResourceLocation.tryParse(t.getString("Name")); if (k == null) return null; Block b = null; for (Lot l : Arrivee.LOTS.values()) if (l.liste(BuiltInRegistries.BLOCK).get(k) instanceof Block x) b = x; if (b == null) return null; BlockState s = b.defaultBlockState(); CompoundTag q = t.getCompound("Properties"); for (String n : q.getAllKeys()) { var p = b.getStateDefinition().getProperty(n); if (p != null) s = mettre(s, p, q.getString(n)); } return s;
    }
    private static <T extends Comparable<T>> BlockState mettre(BlockState s, net.minecraft.world.level.block.state.properties.Property<T> p, String v) { return p.getValue(v).map(x -> s.setValue(p, x)).orElse(s); }
    /** Le monde caché n'existe côté joueur que par Immersive Portals. */
    private static final class Mondes {
        private static java.lang.reflect.Field f; private static boolean rate;
        static ClientLevel trouver(ResourceKey<net.minecraft.world.level.Level> k) { var l = Minecraft.getInstance().level; if (l != null && l.dimension() == k) return l; if (rate) return null; try { if (f == null) { f = Class.forName("qouteall.imm_ptl.core.ClientWorldLoader").getDeclaredField("CLIENT_WORLD_MAP"); f.setAccessible(true); } return (ClientLevel) ((Map<?, ?>) f.get(null)).get(k); } catch (ReflectiveOperationException e) { rate = true; return null; } }
    }
    private Decors() {}
}
