package nexus;

import it.unimi.dsi.fastutil.doubles.*;
import java.util.*;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.shapes.*;

/** Une forme faite de beaucoup de petites boîtes, montée d'un seul coup (les joindre une à une coûterait cher). Unité : 8 mm, 128 par bloc. */
final class Forme extends VoxelShape {
    private final DoubleList x, y, z;
    private Forme(DiscreteVoxelShape d, int[][] c) { super(d); x = liste(c[0]); y = liste(c[1]); z = liste(c[2]); }
    private static DoubleList liste(int[] c) { double[] d = new double[c.length]; for (int i = 0; i < d.length; i++) d[i] = c[i] / 128.0; return DoubleArrayList.wrap(d); }
    @Override public DoubleList getCoords(Direction.Axis a) { return a.choose(0, 1, 2) == 0 ? x : a == Direction.Axis.Y ? y : z; }

    static VoxelShape de(List<int[]> boites) {
        if (boites.isEmpty()) return Shapes.empty();
        int[][] c = new int[3][];
        for (int a = 0; a < 3; a++) { BitSet s = new BitSet(); for (int[] b : boites) { s.set(b[a]); s.set(b[a + 3]); } c[a] = s.stream().toArray(); }
        var d = new BitSetDiscreteVoxelShape(c[0].length - 1, c[1].length - 1, c[2].length - 1);
        for (int[] b : boites) {
            int[] i = new int[6];
            for (int k = 0; k < 6; k++) i[k] = Arrays.binarySearch(c[k % 3], b[k]);
            for (int u = i[0]; u < i[3]; u++) for (int v = i[1]; v < i[4]; v++) for (int w = i[2]; w < i[5]; w++) d.fill(u, v, w);
        }
        return new Forme(d, c);
    }
    static int[] boite(Pose p) { int[] b = new int[6]; for (Direction.Axis a : Direction.Axis.values()) { b[a.ordinal()] = Math.floorDiv(p.montee() ? p.mm(a) : p.min(a) * 16, 8); b[a.ordinal() + 3] = Math.ceilDiv(p.montee() ? p.mmMax(a) : p.max(a) * 16, 8); } return b; }
    /** Ce qu'on voit d'une pose : 12 barres de 8 mm pour une cage, et ses côtés pleins, sinon la boîte pleine. */
    static List<int[]> vues(Pose p) {
        int[] b = boite(p);
        if (!p.cage()) return List.of(b);
        List<int[]> l = new ArrayList<>(12); for (int[] c : Montage.coque(p)) { int[] v = new int[6]; for (int i = 0; i < 3; i++) { v[i] = Math.floorDiv(c[i], 8); v[i + 3] = Math.ceilDiv(c[i + 3], 8); } l.add(v); } if (!l.isEmpty()) return l;
        for (int a = 0; a < 3; a++) for (int i = 0; i < 2; i++) for (int j = 0; j < 2; j++) {
            int u = (a + 1) % 3, v = (a + 2) % 3; int[] c = b.clone(); c[u] = i == 0 ? b[u] : b[u + 3] - 1; c[u + 3] = c[u] + 1; c[v] = j == 0 ? b[v] : b[v + 3] - 1; c[v + 3] = c[v] + 1; l.add(c);
        }
        if (p.bion() != null) for (Direction d : p.bion().montage().parois()) { Direction e = Rot.tourner(p.rot(), d); int k = e.getAxis().ordinal(); int[] c = b.clone(); if (e.getAxisDirection() == Direction.AxisDirection.POSITIVE) c[k] = b[k + 3] - 1; else c[k + 3] = b[k] + 1; l.add(c); }
        return l;
    }
}
