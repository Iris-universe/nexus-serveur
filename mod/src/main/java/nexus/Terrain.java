package nexus;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import net.minecraft.Util;
import net.minecraft.core.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.*;
import net.minecraft.server.level.progress.ChunkProgressListener;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.storage.*;

/**
 * Le terrain d'origine d'une dimension : le même générateur et la même graine, dans un monde caché que personne ne voit et qui n'est jamais gardé.
 * Le jeu y fabrique les morceaux demandés sur ses fils de fond ; ici on ne lui donne que quelques millisecondes par tour.
 * Exact : roche, grottes, eau, biomes, structures. Presque exact : arbres, plantes et minerais au bord des morceaux de 16, car leur ordre de fabrication compte.
 */
final class Terrain {
    private static final org.slf4j.Logger JOURNAL = com.mojang.logging.LogUtils.getLogger();
    private static final ChunkProgressListener RIEN = new ChunkProgressListener() {
        @Override public void updateSpawnPos(ChunkPos c) {} @Override public void onStatusChange(ChunkPos c, ChunkStatus s) {} @Override public void start() {} @Override public void stop() {}
    };
    /** Ceux qu'on ne regarde plus : fermés quand leurs derniers morceaux sont finis. */
    private static final List<Terrain> A_FERMER = new ArrayList<>();
    private final Path dossier; private final LevelStorageSource.LevelStorageAccess acces; private final ServerLevel cache; private final Map<Long, CompletableFuture<ChunkAccess>> morceaux = new HashMap<>();

    Terrain(ServerLevel l) throws IOException {
        dossier = Files.createTempDirectory("nexus-origine"); acces = LevelStorageSource.createDefault(dossier).createAccess("origine");
        cache = new ServerLevel(l.getServer(), Util.backgroundExecutor(), acces, (ServerLevelData) l.getLevelData(), l.dimension(), new LevelStem(l.dimensionTypeRegistration(), l.getChunkSource().getGenerator()), RIEN, l.isDebug(), net.minecraft.world.level.biome.BiomeManager.obfuscateSeed(l.getSeed()), List.of(), false, l.getRandomSequences());
        cache.noSave = true;
    }
    /** Un rang de plus tout autour : les arbres et les minerais d'un morceau débordent sur ses voisins. */
    void demander(BlockPos c, int r) { for (int x = (c.getX() - r >> 4) - 1; x <= (c.getX() + r >> 4) + 1; x++) for (int z = (c.getZ() - r >> 4) - 1; z <= (c.getZ() + r >> 4) + 1; z++) { int a = x, b = z; morceaux.computeIfAbsent(ChunkPos.asLong(x, z), k -> CompletableFuture.supplyAsync(() -> cache.getChunkSource().getChunkFuture(a, b, ChunkStatus.FEATURES, true), Util.ioPool()).thenCompose(f -> f).thenApply(f -> f.orElseThrow(() -> new IllegalStateException("morceau " + a + " " + b)))); } }
    void tour(int ms) { long fin = System.nanoTime() + ms * 1_000_000L; while (System.nanoTime() < fin && cache.getChunkSource().pollTask()) { } }
    int pct() { int n = 0; for (var f : morceaux.values()) if (f.isDone()) n++; return morceaux.isEmpty() ? 0 : 100 * n / morceaux.size(); }
    boolean rate() { return morceaux.values().stream().anyMatch(CompletableFuture::isCompletedExceptionally); }
    private ChunkAccess morceau(BlockPos p) { return morceaux.get(ChunkPos.asLong(p.getX() >> 4, p.getZ() >> 4)).join(); }
    BlockState etat(BlockPos p) { return morceau(p).getBlockState(p); }
    /** Ce que contenait un bloc d'origine, sans son butin : un coffre de donjon revient vide, sinon on en tirerait des trésors sans fin. */
    CompoundTag contenu(BlockPos p) {
        var c = morceau(p); var e = c.getBlockEntity(p); CompoundTag t = e != null ? e.saveWithId(cache.registryAccess()) : c.getBlockEntityNbt(p); if (t == null || t.getString("id").equals("DUMMY")) return null;
        t = t.copy(); for (String k : List.of("LootTable", "LootTableSeed", "loot_table", "loot_table_seed", "Items", "item")) t.remove(k); return t;
    }
    void fermer() { A_FERMER.add(this); }
    static void tours() {
        for (var it = A_FERMER.iterator(); it.hasNext(); ) { Terrain t = it.next(); t.tour(4); if (t.pct() < 100 && !t.morceaux.isEmpty()) continue; it.remove(); t.detruire(); }
    }
    static void vider() { A_FERMER.forEach(Terrain::detruire); A_FERMER.clear(); }
    private void detruire() {
        try { cache.close(); acces.close(); } catch (IOException | RuntimeException e) { JOURNAL.warn("Monde caché mal fermé", e); }
        Util.ioPool().execute(() -> { try (var f = Files.walk(dossier)) { for (Path p : f.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(p); } catch (IOException e) { JOURNAL.warn("{} reste", dossier, e); } });
    }
}
