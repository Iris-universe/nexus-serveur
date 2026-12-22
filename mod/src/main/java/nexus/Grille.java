package nexus;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** Où un bion se poserait : le MÊME calcul pour le fantôme (client) et pour la pose (serveur). */
public final class Grille {
    public record Cible(BlockPos pos, Pose pose, boolean ok) {}

    public static Cible viser(BlockGetter monde, BlockHitResult hit, String id, Direction regard) {
        var b = Catalogue.BIONS.get(id);
        Direction n = hit.getDirection();
        Vec3 h = hit.getLocation();
        BlockPos pos = hit.getBlockPos();
        CadreBE la = monde.getBlockEntity(pos) instanceof CadreBE c ? c : null;
        // face d'un cubion touché : elle se colle sur ce côté-là de la cage
        if (b.face() && la != null && la.coque()) {
            Pose p = plaque(id, n);
            if (la.libre(p)) return new Cible(pos, p, true);
        }
        // un quart de case devant la surface touchée : dans le même bloc si on vise un bion posé au milieu
        Vec3 d = h.add(Vec3.atLowerCornerOf(n.getNormal()).scale(1 / 32.0));
        BlockPos ou = BlockPos.containing(d);
        if (!ou.equals(pos)) { pos = ou; la = monde.getBlockEntity(pos) instanceof CadreBE c ? c : null; }
        Pose p;
        if (b.face()) p = plaque(id, n.getOpposite());
        else {
            int t = b.cases();
            int[] c = new int[3];
            for (Direction.Axis a : Direction.Axis.values()) {
                double v = (d.get(a) - pos.get(a)) * 8;
                int i = a.ordinal();
                if (a == n.getAxis()) c[i] = n.getAxisDirection() == Direction.AxisDirection.POSITIVE ? Mth.floor(v) : Mth.floor(v) - t + 1;
                else c[i] = Mth.floor(v - t / 2.0 + 0.5);
                c[i] = Mth.clamp(c[i], 0, 8 - t);
            }
            p = new Pose(id, c[0], c[1], c[2], regard);
        }
        boolean ok = la != null ? la.libre(p) : monde.getBlockState(pos).canBeReplaced() && monde.getFluidState(pos).isEmpty();
        return new Cible(pos, p, ok);
    }
    private static Pose plaque(String id, Direction cote) {
        int p = cote.getAxisDirection() == Direction.AxisDirection.POSITIVE ? 7 : 0;
        return new Pose(id, cote.getAxis() == Direction.Axis.X ? p : 0, cote.getAxis() == Direction.Axis.Y ? p : 0, cote.getAxis() == Direction.Axis.Z ? p : 0, cote);
    }
    private Grille() {}
}
