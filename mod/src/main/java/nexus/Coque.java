package nexus;

import java.nio.*;
import java.util.*;
import net.minecraft.core.Direction;

/** La coque d'un plan en STL : ses cases, et devant chaque connecteur le vrai motif en relief, dents, creux, poche du disque et trous d'aimants. Une seule peau fermée. */
final class Coque {
    private static final int N = Plan.N; private final boolean[] plein = new boolean[N * N * N]; private final double v; private final int fin; private final List<float[]> t = new ArrayList<>(); private final Set<Long> cousues = new HashSet<>(); private final Map<Long, double[][]> reliefs = new HashMap<>();
    private Coque(int mm) { v = mm / (double) N; fin = Math.max(3, (int) Math.ceil(v / .5)); }
    private boolean la(int[] c) { return (c[0] | c[1] | c[2]) >= 0 && c[0] < N && c[1] < N && c[2] < N && plein[Plan.i(c[0], c[1], c[2])]; }
    private static long face(int[] c, Direction d) { return ((long) Plan.i(c[0], c[1], c[2])) << 3 | d.ordinal(); }
    /** Une arête de case : son premier bout et sa direction. */
    private static long arete(int[] p, int axe) { return ((p[0] * 32L + p[1]) * 32 + p[2]) * 4 + axe; }

    static byte[] stl(Plan p, List<Connecteur> l) {
        Coque o = new Coque(p.mm); for (int i = 0; i < o.plein.length; i++) o.plein[i] = p.forme[i] != 0;
        // de la matière derrière chaque motif, là où aucun composant n'est
        for (Connecteur c : l) o.remplir(p, c); for (Connecteur c : l) o.graver(p, c);
        for (int y = 0; y < N; y++) for (int z = 0; z < N; z++) for (int x = 0; x < N; x++) if (o.plein[Plan.i(x, y, z)]) for (Direction d : Direction.values()) { int[] c = {x, y, z}; if (!o.la(new int[]{x + d.getStepX(), y + d.getStepY(), z + d.getStepZ()})) o.cote(c, d); }
        var b = ByteBuffer.allocate(84 + 50 * o.t.size()).order(ByteOrder.LITTLE_ENDIAN); b.position(80); b.putInt(o.t.size());
        for (float[] f : o.t) { var n = new org.joml.Vector3f(f[3] - f[0], f[4] - f[1], f[5] - f[2]).cross(f[6] - f[0], f[7] - f[1], f[8] - f[2]).normalize(); b.putFloat(n.x).putFloat(n.y).putFloat(n.z); for (float x : f) b.putFloat(x); b.putShort((short) 0); } return b.array();
    }
    private void remplir(Plan p, Connecteur c) {
        int[] r = p.carre(c); int k = c.vers().getAxis().ordinal(), u = (k + 1) % 3, w = (k + 2) % 3, sens = c.vers().getAxisDirection() == Direction.AxisDirection.POSITIVE ? -1 : 1, n = (int) Math.ceil(Connecteur.fond(c.taille()) / v); int[] q = new int[3];
        for (q[u] = r[1]; q[u] < r[3]; q[u]++) for (q[w] = r[2]; q[w] < r[4]; q[w]++) for (int i = 0; i < n; i++) { q[k] = r[0] + sens * i; if (q[k] < 0 || q[k] >= N || p.prise(q[0], q[1], q[2])) break; plein[Plan.i(q[0], q[1], q[2])] = true; }
    }
    /** Les hauteurs de chaque petit carreau, en mm : une dent jamais trop large, un creux jamais trop étroit, et toujours 0,8 mm de fond. */
    private void graver(Plan p, Connecteur c) {
        int[] r = p.carre(c); int k = c.vers().getAxis().ordinal(), u = (k + 1) % 3, w = (k + 2) % 3, sens = c.vers().getAxisDirection() == Direction.AxisDirection.POSITIVE ? -1 : 1; int[] q = new int[3]; float[] m = {c.x(), c.y(), c.z()}; double pas = v / fin;
        for (q[u] = r[1]; q[u] < r[3]; q[u]++) for (q[w] = r[2]; q[w] < r[4]; q[w]++) {
            q[k] = r[0]; int ep = 0; int[] e = q.clone(); while (la(e)) { ep++; e[k] += sens; } double max = Math.max(0, ep * v - .8); double[][] h = new double[fin][fin];
            for (int i = 0; i < fin; i++) for (int j = 0; j < fin; j++) {
                double x = q[u] * v + i * pas - m[u], y = q[w] * v + j * pas - m[w], s = 9;
                for (int g = 0; g < 9; g++) { double a = x + pas * (g % 3) / 2, b = y + pas * (g / 3) / 2; s = Math.min(s, sens < 0 ? Connecteur.relief(c.taille(), a, b) : Connecteur.relief(c.taille(), b, a)); }
                double a = x + pas / 2, b = y + pas / 2, n = sens < 0 ? Connecteur.aimant(c.taille(), a, b, pas / 3) : Connecteur.aimant(c.taille(), b, a, pas / 3); if (!Double.isNaN(n)) s = Math.min(s, n); h[i][j] = Math.max(s, -max);
            }
            if (Arrays.stream(h).flatMapToDouble(Arrays::stream).allMatch(z -> z == 0)) continue;   // tout plat : une face simple suffit
            reliefs.put(face(q, c.vers()), h); int[] a = q.clone(); if (sens < 0) a[k]++; for (int g = 0; g < 2; g++) { int[] b = a.clone(); b[w] += g; cousues.add(arete(b, u)); b = a.clone(); b[u] += g; cousues.add(arete(b, w)); }
        }
    }
    private void cote(int[] c, Direction d) {
        int k = d.getAxis().ordinal(), u = (k + 1) % 3, w = (k + 2) % 3; boolean plus = d.getAxisDirection() == Direction.AxisDirection.POSITIVE; double[][] h = reliefs.get(face(c, d)); int[] o = c.clone(); if (plus) o[k]++;
        if (h == null) {
            // une face simple ; ses bords ont les mêmes points que le motif d'à côté
            List<double[]> l = new ArrayList<>(); int[][] coins = {{0, 0}, {1, 0}, {1, 1}, {0, 1}}; boolean fine = false;
            for (int e = 0; e < 4; e++) { int[] a = coins[e], b = coins[(e + 1) % 4]; int[] p = o.clone(); p[u] += Math.min(a[0], b[0]); p[w] += Math.min(a[1], b[1]); int n = cousues.contains(arete(p, a[0] != b[0] ? u : w)) ? fin : 1; fine |= n > 1; for (int i = 0; i < n; i++) { double f = i / (double) n; double[] x = {o[0], o[1], o[2]}; x[u] += a[0] + (b[0] - a[0]) * f; x[w] += a[1] + (b[1] - a[1]) * f; l.add(x); } }
            if (!fine) { tri(l.get(0), l.get(1), l.get(2), plus); tri(l.get(0), l.get(2), l.get(3), plus); return; }
            double[] m = {o[0], o[1], o[2]}; m[u] += .5; m[w] += .5; for (int i = 0; i < l.size(); i++) tri(m, l.get(i), l.get((i + 1) % l.size()), plus); return;
        }
        double s = plus ? 1 / v : -1 / v;
        for (int i = 0; i < fin; i++) for (int j = 0; j < fin; j++) {
            quad(o, k, u, w, i, j, h[i][j] * s, plus);
            // les marches vers le carreau suivant, dans les deux sens
            for (int g = 0; g < 2; g++) { double z = haut(c, d, u, w, i + 1 - g, j + g); if (z != h[i][j]) marche(c, d, o, k, u, w, i, j, g, h[i][j] * s, z * s, s, plus); }
            if (i == 0 && voisin(c, u, d) == null && h[i][j] != 0) marche(c, d, o, k, u, w, -1, j, 0, 0, h[i][j] * s, s, plus); if (j == 0 && voisin(c, w, d) == null && h[i][j] != 0) marche(c, d, o, k, u, w, i, -1, 1, 0, h[i][j] * s, s, plus);
        }
    }
    private static boolean dans(int[] q) { return (q[0] | q[1] | q[2]) >= 0 && q[0] < N && q[1] < N && q[2] < N; }
    private double[][] voisin(int[] c, int axe, Direction d) { int[] q = c.clone(); q[axe]--; return dans(q) ? reliefs.get(face(q, d)) : null; }
    private double[] pt(int[] o, int k, int u, int w, double a, double b, double h) { double[] p = {o[0], o[1], o[2]}; p[u] += a / fin; p[w] += b / fin; p[k] += h; return p; }
    private void quad(int[] o, int k, int u, int w, int i, int j, double h, boolean plus) { var a = pt(o, k, u, w, i, j, h); var c = pt(o, k, u, w, i + 1, j + 1, h); tri(a, pt(o, k, u, w, i + 1, j, h), c, plus); tri(a, c, pt(o, k, u, w, i, j + 1, h), plus); }
    /** La hauteur du carreau (i, j) compté depuis cette case ; hors du motif, le plan de contact. */
    private double haut(int[] c, Direction d, int u, int w, int i, int j) { int[] q = c.clone(); q[u] += Math.floorDiv(i, fin); q[w] += Math.floorDiv(j, fin); var h = dans(q) ? reliefs.get(face(q, d)) : null; return h == null ? 0 : h[Math.floorMod(i, fin)][Math.floorMod(j, fin)]; }
    /** Un montant de paroi, de h à z : avec les points des carreaux d'à côté qui s'y arrêtent, sinon la peau aurait des fentes. */
    private List<double[]> montant(int[] c, Direction d, int[] o, int k, int u, int w, int i, int j, double h, double z, double s) {
        TreeSet<Double> l = new TreeSet<>(List.of(h, z)); for (int g = 0; g < 4; g++) { double x = haut(c, d, u, w, i - g % 2, j - g / 2) * s; if (x > Math.min(h, z) && x < Math.max(h, z)) l.add(x); }
        List<double[]> r = new ArrayList<>(); for (double x : h < z ? l : l.descendingSet()) r.add(pt(o, k, u, w, i, j, x)); return r;
    }
    /** La paroi entre le carreau (i, j) de hauteur h et le suivant de hauteur z. */
    private void marche(int[] c, Direction d, int[] o, int k, int u, int w, int i, int j, int g, double h, double z, double s, boolean plus) {
        var a = montant(c, d, o, k, u, w, i + 1, j + g, h, z, s); var b = montant(c, d, o, k, u, w, i + 1 - g, j + 1, h, z, s); int x = 0, y = 0;
        while (x < a.size() - 1 || y < b.size() - 1) if (y < b.size() - 1 && (y <= x || x == a.size() - 1)) { tri(a.get(x), b.get(y + 1), b.get(y), plus); y++; } else { tri(a.get(x), a.get(x + 1), b.get(y), plus); x++; }
    }
    /** En mm, l'imprimante a Z en haut. */
    private void tri(double[] a, double[] b, double[] c, boolean plus) { if (!plus) { double[] x = b; b = c; c = x; } float[] f = new float[9]; int n = 0; for (double[] p : new double[][]{a, b, c}) { f[n++] = (float) (p[0] * v); f[n++] = (float) ((N - p[2]) * v); f[n++] = (float) (p[1] * v); } t.add(f); }
}
