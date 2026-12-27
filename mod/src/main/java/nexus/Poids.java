package nexus;

import java.util.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.player.Player;

/**
 * Ce qu'un monde demande au PC de qui y vient : léger, moyen ou lourd, dit avant d'entrer. Compté par le serveur ; s'il se trompe ou ment, rien de grave : le jeu du joueur tient ses propres bornes (client/aisance).
 * Seuils tirés des mesures sur un portable à puce intégrée (docs/PC-MODESTE.md).
 */
public final class Poids {
    public static final int INCONNU = 0, LEGER = 1, MOYEN = 2, LOURD = 3; private static final List<String> NOMS = List.of("", "léger", "moyen", "lourd");
    public static String nom(int p) { return p < 0 || p >= NOMS.size() ? "" : NOMS.get(p); }
    /** @param creatures @param machines au plus dans un même carré de 64 blocs @param points d'images envoyées aux joueurs @param vue en tronçons */
    public static int note(int creatures, int machines, long points, int vue, boolean shader) {
        int n = cran(creatures, 60, 200) + cran(machines, 200, 800) + cran(points, 24_000_000, 96_000_000) + cran(vue, 10, 16) + (shader ? 1 : 0); return n <= 1 ? LEGER : n <= 3 ? MOYEN : LOURD;
    }
    private static int cran(long v, long un, long deux) { return v > deux ? 2 : v > un ? 1 : 0; }

    private record Vu(long quand, int note) {} private static final Map<ServerLevel, Vu> VUS = new WeakHashMap<>();
    /** Sur le fil du serveur. Recompté une fois par minute au plus. */
    public static int de(ServerLevel l) {
        Vu v = VUS.get(l); long t = System.currentTimeMillis(); if (v != null && t - v.quand < 60_000) return v.note; MinecraftServer s = l.getServer(); Map<Long, int[]> c = new HashMap<>();
        for (Entity e : l.getAllEntities()) if (!(e instanceof Player) && e instanceof LivingEntity) c.computeIfAbsent(net.minecraft.world.level.ChunkPos.asLong(e.getBlockX() >> 6, e.getBlockZ() >> 6), k -> new int[2])[0]++;
        for (var h : l.getChunkSource().chunkMap.getChunks()) { var m = h.getTickingChunk(); if (m != null) c.computeIfAbsent(net.minecraft.world.level.ChunkPos.asLong(m.getPos().x >> 2, m.getPos().z >> 2), k -> new int[2])[1] += m.getBlockEntities().size(); }
        int a = 0, b = 0; for (int[] x : c.values()) { a = Math.max(a, x[0]); b = Math.max(b, x[1]); } int n = note(a, b, nexus.pions.Accueil.points(), s.getPlayerList().getViewDistance(), Rendus.aShader(l)); VUS.put(l, new Vu(t, n)); return n;
    }
    private Poids() {}
}
