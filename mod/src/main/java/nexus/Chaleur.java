package nexus;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/**
 * La température, lue quand on en a besoin et jamais propagée : celle du lieu, et celle du bloc qu'une pièce touche.
 * Un écart fait du courant (Seebeck, Stirling) ; le froid et le chaud gênent les accus, chacun à sa façon.
 */
final class Chaleur {
    static final int BON = 20, FROID = 0, CHAUD = 50;
    /** Le climat d'ici, en degrés, sans la nuit ni la pluie (Capteurs.degres les compte) : le biome et l'altitude. Où il neige, il gèle. */
    static int climat(ServerLevel l, BlockPos p) { if (l.dimensionType().ultraWarm()) return 55; var b = l.getBiome(p).value(); double c = 2 + 22 * b.getBaseTemperature() - Math.max(0, p.getY() - 80) * .03; return (int) Math.round(Math.clamp(b.coldEnoughToSnow(p) ? Math.min(c, -5) : c, -30, 55)); }
    /** Ce bloc, au toucher. */
    static int bloc(ServerLevel l, BlockPos p) {
        if (!l.isLoaded(p)) return BON; BlockState s = l.getBlockState(p); if (s.getFluidState().is(FluidTags.LAVA) || s.is(Blocks.LAVA_CAULDRON)) return 1100;
        if (s.is(BlockTags.FIRE)) return 800; if (s.is(BlockTags.CAMPFIRES)) return s.getValue(BlockStateProperties.LIT) ? 600 : climat(l, p); if (s.is(Blocks.MAGMA_BLOCK)) return 300; if (s.getBlock() instanceof AbstractFurnaceBlock) return s.getValue(BlockStateProperties.LIT) ? 200 : climat(l, p);
        if (s.is(Blocks.BLUE_ICE)) return -20; if (s.is(Blocks.PACKED_ICE)) return -10; if (s.is(BlockTags.ICE) || s.is(BlockTags.SNOW)) return Math.min(0, climat(l, p)); if (s.getFluidState().is(FluidTags.WATER)) return Math.min(12, climat(l, p));
        if (l.getBlockEntity(p) instanceof CadreBE b) for (Posee x : b.poses()) if (x.on && x.pose.bion().foyer()) return 400; return climat(l, p);
    }
    /** Le lieu, et ce qui le touche : la lave à côté le chauffe, la glace le rafraîchit. */
    static int lieu(ServerLevel l, BlockPos p) { int t = climat(l, p); boolean glace = false; for (Direction d : Direction.values()) { int v = bloc(l, p.relative(d)); if (v >= 200) return 60; glace |= v < 0 || l.getBlockState(p.relative(d)).is(BlockTags.ICE); } return glace ? Math.min(t, 5) : t; }

    /** Watts d'une pièce qui vit d'un écart de température, comme elle est tournée. souffle : un ventilateur évacue la chaleur, un quart de mieux. */
    static int watts(ServerLevel l, BlockPos p, Pose q, Nature n, boolean souffle) {
        Direction c = Rot.tourner(q.rot(), n.cote()); int e = Math.abs(bloc(l, p.relative(c)) - bloc(l, p.relative(c.getOpposite()))); if (e < 5) return 0; return (int) Math.round(n.chaud()[0] * Math.min(1, e / (double) n.chaud()[1]) * (souffle ? 1.25 : 1));
    }
    /** Ce que des accus donnent et reprennent ici : {sort, entre}. Le froid ralentit la chimie, la chaleur oblige le lithium-ion à se charger doucement ; un condensateur n'a pas de chimie. */
    static int[] accus(int[] reserve, String chimie, int t) {
        int s = reserve[1], e = reserve[2]; if (chimie.equals("condo") || t >= FROID && t < CHAUD) return new int[]{s, e};
        return t < FROID ? new int[]{Math.max(1, s / 2), Math.max(1, e / 4)} : chimie.equals("fer") ? new int[]{s, e} : new int[]{s, Math.max(1, e / 2)};
    }

    /** Un voisin a changé : la machine n'est relue que si ça change quelque chose pour elle. */
    static void revoir(ServerLevel l, CadreBE b) {
        int k = 0; for (Posee p : b.poses()) { var r = Univers.role(p.pose.id()); if (r == null) continue; if (r.nature().chaud() != null) k = k * 31 + watts(l, b.getBlockPos(), p.pose, r.nature(), false) + 1; if (r.reserve() != null) k = k * 31 + zone(lieu(l, b.getBlockPos())) + 7; }
        if (k == b.chaleur) return; b.chaleur = k; Machines.change(b);
    }
    static int zone(int t) { return t < FROID ? -1 : t >= CHAUD ? 1 : 0; }
    private Chaleur() {}
}
