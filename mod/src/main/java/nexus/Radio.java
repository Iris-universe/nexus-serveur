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
    static void emettre(ServerLevel l, CadreBE de, int ticks) {
        Set<BlockPos> tous = PAR_MONDE.get(l.dimension());
        if (tous == null || tous.isEmpty()) return;
        BlockPos ant = null;
        for (CadreBE c : de.groupe()) if (c.a("bion_radio")) { ant = c.getBlockPos(); break; }
        if (ant == null) return;
        Set<BlockPos> faits = new HashSet<>();
        for (CadreBE c : de.groupe()) faits.add(c.getBlockPos());
        for (BlockPos p : List.copyOf(tous))
            if (!faits.contains(p) && p.closerThan(ant, PORTEE) && l.isLoaded(p) && l.getBlockEntity(p) instanceof CadreBE r)
                for (CadreBE c : r.groupe()) if (faits.add(c.getBlockPos())) c.allumer(ticks);
    }
    private Radio() {}
}
