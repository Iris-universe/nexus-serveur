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
    static int[] boite(Pose p) { return new int[]{p.x() * 2, p.y() * 2, p.z() * 2, p.max(Direction.Axis.X) * 2, p.max(Direction.Axis.Y) * 2, p.max(Direction.Axis.Z) * 2}; }
    /** Ce qu'on voit d'une pose : 12 barres de 8 mm pour une cage, sinon la boîte pleine. */
    static List<int[]> vues(Pose p) {
        int[] b = boite(p);
        if (!p.cage()) return List.of(b);
        List<int[]> l = new ArrayList<>(12); int n = b[3] - b[0];
        for (int i = 0; i < n; i += n - 1) for (int j = 0; j < n; j += n - 1) {
            l.add(new int[]{b[0], b[1] + i, b[2] + j, b[3], b[1] + i + 1, b[2] + j + 1});
            l.add(new int[]{b[0] + i, b[1], b[2] + j, b[0] + i + 1, b[4], b[2] + j + 1});
            l.add(new int[]{b[0] + i, b[1] + j, b[2], b[0] + i + 1, b[1] + j + 1, b[5]});
        }
        return l;
    }
}
