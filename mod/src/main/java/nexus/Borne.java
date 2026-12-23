package nexus;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;

/** Un endroit du réseau électrique : un bloc entier (n = 0), ou un bion dans un bloc de pièces (n = sa case + 1). Deux machines montées dans le même mètre cube ne se mélangent donc pas. */
public record Borne(BlockPos pos, int n) {
    static Borne de(BlockPos p) { return new Borne(p.immutable(), 0); }
    static Borne de(BlockPos p, Pose q) { return new Borne(p.immutable(), 1 + (q.x() * 64 + q.y()) * 64 + q.z()); }
    static Borne de(CadreBE.Noeud n) { return de(n.be().getBlockPos(), n.p().pose); }
    /** Un bion, pas un bloc. */ boolean bion() { return n > 0; }
    static void ecrire(CompoundTag t, String k, Collection<Borne> l) { t.putLongArray(k, l.stream().mapToLong(b -> b.pos.asLong()).toArray()); if (l.stream().anyMatch(b -> b.n != 0)) t.putIntArray(k + "n", l.stream().mapToInt(Borne::n).toArray()); }
    static List<Borne> lire(CompoundTag t, String k) { long[] p = t.getLongArray(k); int[] n = t.getIntArray(k + "n"); List<Borne> l = new ArrayList<>(); for (int i = 0; i < p.length; i++) l.add(new Borne(BlockPos.of(p[i]), i < n.length ? n[i] : 0)); return l; }
}
