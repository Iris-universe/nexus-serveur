package nexus;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;

/** Les bions radio chargés de chaque dimension : un registre, pas une recherche dans le monde. */
final class Radio {
    static final int PORTEE = 128;
    private static final Map<ResourceKey<Level>, Set<BlockPos>> PAR_MONDE = new HashMap<>();
    static void entrer(ServerLevel l, BlockPos p) { PAR_MONDE.computeIfAbsent(l.dimension(), k -> new HashSet<>()).add(p.immutable()); }
    static void sortir(ServerLevel l, BlockPos p) { var s = PAR_MONDE.get(l.dimension()); if (s != null) s.remove(p); }
    static void vider() { PAR_MONDE.clear(); }
    /** Un groupe qui contient une radio émet ; ceux qui reçoivent s'allument mais ne réémettent pas (pas de boucle). */
    static void emettre(ServerLevel l, List<CadreBE.Noeud> de, int ticks) {
        Set<BlockPos> tous = PAR_MONDE.get(l.dimension());
        if (tous == null || tous.isEmpty()) return;
        BlockPos ant = null; Set<Posee> faits = new HashSet<>();
        for (var n : de) { faits.add(n.p()); if (n.p().pose.id().equals("bion_radio")) ant = n.be().getBlockPos(); }
        if (ant == null) return;
        // un cubion sur tuyau qui a une radio dedans : le signal le fait partir ou s'arrêter
        for (CubionTuyau c : l.getEntitiesOfClass(CubionTuyau.class, new net.minecraft.world.phys.AABB(ant).inflate(PORTEE), CubionTuyau::radio)) c.basculer();
        for (BlockPos p : List.copyOf(tous)) {
            if (!p.closerThan(ant, PORTEE) || !l.isLoaded(p) || !(l.getBlockEntity(p) instanceof CadreBE r)) continue;
            for (Posee q : List.copyOf(r.poses())) if (q.pose.id().equals("bion_radio") && !faits.contains(q)) { var g = r.relies(q); for (var n : g) faits.add(n.p()); CadreBE.allumer(g, ticks); }
        }
    }
    private Radio() {}
}
