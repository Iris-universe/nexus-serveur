package nexus;

import net.minecraft.core.*;
import org.joml.*;

/** Les 24 façons de poser un cube sur une grille. Numéro = côté regardé (0-5) x 4 + quart de tour autour de ce côté. */
public final class Rot {
    private static final int[][] M = new int[24][];
    private static final Quaternionf[] Q = new Quaternionf[24];
    static {
        float d = (float) (java.lang.Math.PI / 2);
        for (Direction c : Direction.values()) for (int t = 0; t < 4; t++) {
            Quaternionf q = switch (c) {
                case NORTH -> new Quaternionf();
                case SOUTH -> new Quaternionf().rotationY(2 * d);
                case WEST -> new Quaternionf().rotationY(d);
                case EAST -> new Quaternionf().rotationY(-d);
                case UP -> new Quaternionf().rotationX(d);
                case DOWN -> new Quaternionf().rotationX(-d);
            };
            q.rotateZ(t * d);
            int i = c.get3DDataValue() * 4 + t; Q[i] = q; M[i] = new int[9];
            for (int k = 0; k < 3; k++) { Vector3f v = q.transform(new Vector3f(k == 0 ? 1 : 0, k == 1 ? 1 : 0, k == 2 ? 1 : 0)); for (int l = 0; l < 3; l++) M[i][l * 3 + k] = java.lang.Math.round(v.get(l)); }
        }
    }
    public static boolean bon(int r) { return r >= 0 && r < 24; }
    public static int de(Direction d) { return d.get3DDataValue() * 4; }
    public static Quaternionf q(int r) { return new Quaternionf(Q[r]); }
    public static Direction dir(int r) { return Direction.from3DDataValue(r / 4); }
    /** Dimension d'une boîte (l, h, p au repos) le long d'un axe une fois tournée. */
    static int dim(int r, int[] d, Direction.Axis a) { int o = a.ordinal() * 3; return java.lang.Math.abs(M[r][o]) * d[0] + java.lang.Math.abs(M[r][o + 1]) * d[1] + java.lang.Math.abs(M[r][o + 2]) * d[2]; }
    /** a après b. */
    public static int composer(int a, int b) {
        int[] r = new int[9];
        for (int i = 0; i < 3; i++) for (int j = 0; j < 3; j++) for (int k = 0; k < 3; k++) r[i * 3 + j] += M[a][i * 3 + k] * M[b][k * 3 + j];
        for (int i = 0; i < 24; i++) if (java.util.Arrays.equals(M[i], r)) return i;
        throw new IllegalStateException();
    }
    public static int inverse(int r) { for (int i = 0; i < 24; i++) if (composer(i, r) == de(Direction.NORTH)) return i; throw new IllegalStateException(); }
    /** L'orientation de la grille la plus proche d'une rotation libre. */
    public static int proche(Quaternionf q) {
        int m = 0; float s = -1;
        for (int i = 0; i < 24; i++) { float d = java.lang.Math.abs(Q[i].dot(q)); if (d > s) { s = d; m = i; } }
        return m;
    }
    /** Une pose rangée dans une boîte de `avant` mm (coin en 0), une fois cette boîte tournée (`apres` mm). */
    static Pose tourner(Pose p, int r, int[] avant, int[] apres) {
        int[] c = new int[3], m = new int[3]; int q = composer(r, p.rot()); var X = Direction.Axis.values();
        // le milieu de la pièce tourne autour du milieu de la boîte (en demi-mm, donc sans perte)
        int[] min = p.montee() ? new int[]{p.mm(X[0]), p.mm(X[1]), p.mm(X[2])} : new int[]{p.x() * 16, p.y() * 16, p.z() * 16}, d = new int[3];
        for (int i = 0; i < 3; i++) { d[i] = p.montee() ? p.mmMax(X[i]) - p.mm(X[i]) : p.dim(X[i]) * 16; c[i] = 2 * min[i] + d[i] - avant[i]; }
        for (int i = 0; i < 3; i++) { int u = 0, v = 0; for (int k = 0; k < 3; k++) { u += M[r][i * 3 + k] * c[k]; v += java.lang.Math.abs(M[r][i * 3 + k]) * d[k]; } m[i] = java.lang.Math.floorDiv(u + apres[i] - v, 2); }
        return p.montee() ? Pose.exacte(p.id(), m[0], m[1], m[2], q) : new Pose(p.id(), java.lang.Math.floorDiv(m[0], 16), java.lang.Math.floorDiv(m[1], 16), java.lang.Math.floorDiv(m[2], 16), q);
    }
    /** Un point ou une direction (mm) tourné. */
    public static double[] tourner(int r, double x, double y, double z) { double[] o = new double[3]; for (int i = 0; i < 3; i++) o[i] = M[r][i * 3] * x + M[r][i * 3 + 1] * y + M[r][i * 3 + 2] * z; return o; }
    public static Direction tourner(int r, Direction d) { double[] v = tourner(r, d.getStepX(), d.getStepY(), d.getStepZ()); return Direction.getNearest(v[0], v[1], v[2]); }
    private Rot() {}
}
