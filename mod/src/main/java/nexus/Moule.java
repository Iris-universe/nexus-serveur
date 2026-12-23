package nexus;

import java.util.*;
import net.minecraft.core.Direction;

/**
 * Un plan dessiné en 3D, coupé en cases dont les bords tombent sur ses vraies faces : ce qu'on vérifie, ce qu'il pèse et les boîtes qu'on voit dans
 * le monde en sortent. Se calcule hors du fil du serveur (Plan.preparer) ; au plus LIGNES lignes par axe, quoi qu'on envoie.
 */
final class Moule {
    private static final int LIGNES = 66;
    /** Les bords des cases, par axe ; la première et la dernière case sont dehors. */ final double[][] l = new double[3][]; final int nx, ny, nz;
    /** 0 vide, sinon la couleur (1 à 16). */ final byte[] plein; /** Du vide que l'air du dehors atteint. */ final boolean[] air; private final int[] somme;
    /** En mm³. */ final double matiere; /** Vues de dehors : x0 y0 z0 x1 y1 z1 en mm, numéro de couleur. */ final List<float[]> boites;

    Moule(Plan p) {
        Volume v = Croquis.volume(p, Croquis.FERME, false); double pas = Math.max(1, p.mm / 40.0); for (int k = 0; k < 3; k++) l[k] = lignes(p, v, k, pas); nx = l[0].length - 1; ny = l[1].length - 1; nz = l[2].length - 1;
        int[] te = new int[nx * ny * nz]; float[] f = v.calculer(milieux(l[0]), milieux(l[1]), milieux(l[2]), te); plein = new byte[te.length]; double m = 0; for (int i = 0; i < te.length; i++) if (f[i] < 0) { plein[i] = (byte) Math.clamp(te[i], 1, p.couleurs.length); m += taille(i % nx, 0) * taille(i / nx % ny, 1) * taille(i / nx / ny, 2); } matiere = m;
        somme = new int[(nx + 1) * (ny + 1) * (nz + 1)]; int sx = nx + 1, sy = sx * (ny + 1); for (int z = 0; z < nz; z++) for (int y = 0; y < ny; y++) for (int x = 0, s = 0; x < nx; x++) { if (plein[i(x, y, z)] != 0) s++; int q = (z + 1) * sy + (y + 1) * sx + x + 1; somme[q] = s + somme[q - sx] + somme[q - sy] - somme[q - sx - sy]; }
        air = air(p); List<float[]> b = List.of(); for (int g = 1; g < 6; g++) { b = boites(g, p); if (b.size() <= Plan.MORCEAUX_MAX) break; } boites = b;
    }
    /** Ce que prend la matière : premier et dernier coin, en mm. */
    void bornes(int[] a, int[] b) { for (int z = 0; z < nz; z++) for (int y = 0; y < ny; y++) for (int x = 0; x < nx; x++) if (plein[i(x, y, z)] != 0) { int[] c = {x, y, z}; for (int k = 0; k < 3; k++) { a[k] = Math.min(a[k], (int) Math.floor(l[k][c[k]] + .01)); b[k] = Math.max(b[k], (int) Math.ceil(l[k][c[k] + 1] - .01)); } } }
    int i(int x, int y, int z) { return (z * ny + y) * nx + x; }
    double taille(int n, int a) { return l[a][n + 1] - l[a][n]; }
    private static double[] milieux(double[] l) { double[] m = new double[l.length - 1]; for (int i = 0; i < m.length; i++) m[i] = (l[i] + l[i + 1]) / 2; return m; }
    /** Une ligne sur chaque face, et d'autres dans les ronds ; de plus en plus espacées s'il y en a trop. */
    private static double[] lignes(Plan p, Volume v, int k, double pas) {
        for (int tour = 0; ; tour++) {
            TreeSet<Double> s = new TreeSet<>(List.of(0.0, (double) p.mm)); double serre = tour < 4 ? .3 : .3 * tour;
            for (var g : List.of(v.pleins, v.cases, v.trous, v.renforts)) for (Volume.Forme f : g) { ligne(s, f.a()[k], p.mm, serre); ligne(s, f.b()[k], p.mm, serre); if (g == v.pleins && v.paroi > 0) { ligne(s, f.a()[k] + v.paroi, p.mm, serre); ligne(s, f.b()[k] - v.paroi, p.mm, serre); } }
            for (Volume.Forme f : v.pleins) rond(s, f, k, pas, p.mm, serre); for (Volume.Forme f : v.trous) rond(s, f, k, pas, p.mm, serre); if (tour < 2) for (var c : p.composants) { ligne(s, c.min(k), p.mm, .6); ligne(s, c.max(k), p.mm, .6); }
            if (v.pixels != null) { boolean[] q = v.pixels.plans(k); for (int i = 0; i < q.length; i++) if (q[i]) ligne(s, i, p.mm, serre); } if (s.size() <= LIGNES || tour > 30) { while (s.size() > LIGNES) s.remove(s.lower(s.last())); double[] r = new double[s.size() + 2]; int n = 0; r[n++] = -2; for (double x : s) r[n++] = x; r[n] = p.mm + 2; return r; } pas *= 1.35;
        }
    }
    private static void rond(TreeSet<Double> s, Volume.Forme f, int k, double pas, int mm, double serre) { if (!f.courbe(k)) return; double r = f.rond(k), a = f.a()[k], b = f.b()[k]; int n = Math.max(2, (int) Math.ceil(r / pas)); for (int i = 1; i <= n; i++) { double v = r * (1 - Math.cos(Math.PI / 2 * i / n)); ligne(s, a + v, mm, Math.max(serre, pas * .45)); ligne(s, b - v, mm, Math.max(serre, pas * .45)); } }
    private static void ligne(TreeSet<Double> s, double v, int mm, double serre) { if (v <= 0 || v >= mm) return; Double a = s.floor(v), b = s.ceiling(v); if (a != null && v - a < serre || b != null && b - v < serre) return; s.add(v); }

    /** La première et la dernière case, sur cet axe, que touche a…b (en mm). */
    private int[] cases(int k, double a, double b) { double[] c = l[k]; int i = 0, j = c.length - 2; while (i < j && c[i + 1] <= a) i++; while (j > i && c[j] >= b) j--; return new int[]{i, j}; }
    /** Combien de cases pleines là-dedans ; rogné : à ce jeu près, en mm. */
    int combien(double[] a, double[] b, double jeu) { int[] x = cases(0, a[0] + jeu, b[0] - jeu), y = cases(1, a[1] + jeu, b[1] - jeu), z = cases(2, a[2] + jeu, b[2] - jeu); return s(x[1] + 1, y[1] + 1, z[1] + 1) - s(x[0], y[1] + 1, z[1] + 1) - s(x[1] + 1, y[0], z[1] + 1) - s(x[1] + 1, y[1] + 1, z[0]) + s(x[0], y[0], z[1] + 1) + s(x[0], y[1] + 1, z[0]) + s(x[1] + 1, y[0], z[0]) - s(x[0], y[0], z[0]); }
    private int s(int x, int y, int z) { return somme[(z * (ny + 1) + y) * (nx + 1) + x]; }
    static double[][] boite(Plan.Compo c) { return new double[][]{{c.x(), c.y(), c.z()}, {c.max(0), c.max(1), c.max(2)}}; }
    boolean mord(Plan.Compo c) { double[][] b = boite(c); return combien(b[0], b[1], .25) > 0; }

    private boolean[] air(Plan p) {
        boolean[] v = new boolean[plein.length], bouche = new boolean[plein.length]; List<double[][]> opaques = new ArrayList<>(); for (var c : p.composants) opaques.add(boite(c)); if (p.dessin != null && p.dessin.carte != null) for (float[] b : p.dessin.carte.placees()) opaques.add(new double[][]{{b[0], b[1], b[2]}, {b[3], b[4], b[5]}});
        for (double[][] c : opaques) { int[] x = cases(0, c[0][0] + .2, c[1][0] - .2), y = cases(1, c[0][1] + .2, c[1][1] - .2), z = cases(2, c[0][2] + .2, c[1][2] - .2); for (int k = z[0]; k <= z[1]; k++) for (int j = y[0]; j <= y[1]; j++) for (int i = x[0]; i <= x[1]; i++) { double cx = (l[0][i] + l[0][i + 1]) / 2, cy = (l[1][j] + l[1][j + 1]) / 2, cz = (l[2][k] + l[2][k + 1]) / 2; if (cx > c[0][0] && cx < c[1][0] && cy > c[0][1] && cy < c[1][1] && cz > c[0][2] && cz < c[1][2]) bouche[i(i, j, k)] = true; } }
        int[] file = new int[v.length]; int a = 0, b = 0; file[b++] = 0; v[0] = true;
        while (a < b) { int k = file[a++], x = k % nx, y = k / nx % ny, z = k / nx / ny; for (Direction d : Direction.values()) { int X = x + d.getStepX(), Y = y + d.getStepY(), Z = z + d.getStepZ(); if ((X | Y | Z) < 0 || X >= nx || Y >= ny || Z >= nz) continue; int q = i(X, Y, Z); if (!v[q] && plein[q] == 0 && !bouche[q]) { v[q] = true; file[b++] = q; } } }
        return v;
    }
    /** L'air touche cette boîte. */
    boolean libre(double[] a, double[] b) {
        int[] x = cases(0, a[0] + .1, b[0] - .1), y = cases(1, a[1] + .1, b[1] - .1), z = cases(2, a[2] + .1, b[2] - .1); for (int k = z[0]; k <= z[1]; k++) for (int j = y[0]; j <= y[1]; j++) for (int i = x[0]; i <= x[1]; i++) { if (air[i(i, j, k)]) return true; if (k > 0 && k < nz - 1 && j > 0 && j < ny - 1 && i > 0 && i < nx - 1 && (air[i(i - 1, j, k)] || air[i(i + 1, j, k)] || air[i(i, j - 1, k)] || air[i(i, j + 1, k)] || air[i(i, j, k - 1)] || air[i(i, j, k + 1)])) return true; } return false;
    }
    /** Ce qu'on voit de dehors, en peu de boîtes ; ce qui est caché se fond dans le reste. gros : cases regroupées par autant, pour en avoir moins. */
    private List<float[]> boites(int gros, Plan p) {
        double[][] c = new double[3][]; int[][] de = new int[3][]; for (int k = 0; k < 3; k++) { int n = l[k].length - 1; List<Double> b = new ArrayList<>(List.of(l[k][0], l[k][1])); de[k] = new int[n]; int m = 0; double reste = 0; for (int i = 1; i < n - 1; i++) { if (i > 1 && reste + taille(i, k) > gros * p.mm / 64.0 * 1.01 || gros == 1) { if (i > 1) b.add(l[k][i]); reste = 0; } reste += taille(i, k); de[k][i] = b.size() - 1; } b.add(l[k][n - 1]); b.add(l[k][n]); de[k][n - 1] = b.size() - 2; c[k] = b.stream().mapToDouble(Double::doubleValue).toArray(); }
        int X = c[0].length - 1, Y = c[1].length - 1, Z = c[2].length - 1; double[] poids = new double[X * Y * Z], vide = new double[X * Y * Z]; byte[] f = new byte[X * Y * Z]; double[] dm = new double[X * Y * Z];
        for (int z = 0; z < nz; z++) for (int y = 0; y < ny; y++) for (int x = 0; x < nx; x++) { int i = i(x, y, z), q = (de[2][z] * Y + de[1][y]) * X + de[0][x]; double v = taille(x, 0) * taille(y, 1) * taille(z, 2); if (plein[i] != 0) { poids[q] += v; if (v > dm[q]) { dm[q] = v; f[q] = plein[i]; } } else if (air[i]) vide[q] += v; }
        for (int q = 0; q < f.length; q++) if (vide[q] > poids[q]) f[q] = 0; else if (poids[q] == 0 && vide[q] == 0) f[q] = -1;
        byte[] vu = f.clone(); for (int z = 1; z < Z - 1; z++) for (int y = 1; y < Y - 1; y++) for (int x = 1; x < X - 1; x++) { int q = (z * Y + y) * X + x; if (f[q] > 0 && f[q - 1] != 0 && f[q + 1] != 0 && f[q - X] != 0 && f[q + X] != 0 && f[q - X * Y] != 0 && f[q + X * Y] != 0) vu[q] = -1; }
        // ce qu'on voit à travers la paroi reste vide : un composant à fleur, une carte
        for (var k : p.composants) if (libre(boite(k)[0], boite(k)[1])) for (int z = 1; z < Z - 1; z++) for (int y = 1; y < Y - 1; y++) for (int x = 1; x < X - 1; x++) { int q = (z * Y + y) * X + x; if (vu[q] == -1 && poids[q] == 0 && c[0][x + 1] > k.min(0) && c[0][x] < k.max(0) && c[1][y + 1] > k.min(1) && c[1][y] < k.max(1) && c[2][z + 1] > k.min(2) && c[2][z] < k.max(2)) vu[q] = 0; }
        List<float[]> r = new ArrayList<>(); boolean[] pris = new boolean[f.length]; int[] n = {X, Y, Z}; for (int z = 1; z < Z - 1; z++) for (int y = 1; y < Y - 1; y++) for (int x = 1; x < X - 1; x++) { int q = (z * Y + y) * X + x; if (vu[q] <= 0 || pris[q]) continue; int[] b = {x, y, z, x + 1, y + 1, z + 1};
            for (int a = 0; a < 3; a++) while (b[a + 3] < n[a] - 1 && tranche(vu, pris, b, a, vu[q], X, Y)) b[a + 3]++; for (int k = b[2]; k < b[5]; k++) for (int j = b[1]; j < b[4]; j++) for (int i = b[0]; i < b[3]; i++) pris[(k * Y + j) * X + i] = true;
            r.add(new float[]{(float) c[0][b[0]], (float) c[1][b[1]], (float) c[2][b[2]], (float) c[0][b[3]], (float) c[1][b[4]], (float) c[2][b[5]], vu[q], 0}); if (r.size() > Plan.MORCEAUX_MAX) return r; }
        return r;
    }
    private static boolean tranche(byte[] f, boolean[] pris, int[] b, int a, int c, int X, int Y) { int[] d = b.clone(); d[a] = b[a + 3]; d[a + 3] = d[a] + 1; for (int z = d[2]; z < d[5]; z++) for (int y = d[1]; y < d[4]; y++) for (int x = d[0]; x < d[3]; x++) { int k = (z * Y + y) * X + x; if (f[k] != c && f[k] != -1 || pris[k] && f[k] != -1) return false; } return true; }

    // --- pour l'imprimante ----------------------------------------------------------------------------------------------------------------------
    /** L'endroit où la matière est plus fine que e mm, l'air des deux côtés, sur plus de 12 mm² ; null : nulle part. */
    double[] fin(double e) {
        int[] n = {nx, ny, nz}; for (int a = 0; a < 3; a++) { int u = (a + 1) % 3, w = (a + 2) % 3; double s = 0; double[] ou = null; int[] c = new int[3];
            for (c[u] = 1; c[u] < n[u] - 1; c[u]++) for (c[w] = 1; c[w] < n[w] - 1; c[w]++) { double ep = 0; for (c[a] = 1; c[a] < n[a]; c[a]++) { if (c[a] < n[a] - 1 && plein[i(c[0], c[1], c[2])] != 0) { ep += taille(c[a], a); continue; } if (ep > 0 && ep < e - 1e-6) { s += taille(c[u], u) * taille(c[w], w); ou = new double[3]; for (int k = 0; k < 3; k++) ou[k] = (l[k][c[k]] + l[k][c[k] + 1]) / 2; ou[a] = l[a][c[a]] - ep / 2; } ep = 0; } }
            if (s > 12) return ou; } return null;
    }
    /** Un plafond qui s'imprimerait dans le vide : à plus de `pont` mm de ce qui le porte. bas : le côté posé sur le plateau ; limite : là où commence le couvercle. */
    double[] surplomb(Direction bas, double pont, double limite) {
        int a = bas.getAxis().ordinal(), u = (a + 1) % 3, w = (a + 2) % 3, s = -bas.getAxisDirection().getStep(); int[] n = {nx, ny, nz}, c = new int[3]; boolean premier = true;
        for (int h = s > 0 ? 1 : n[a] - 2; h > 0 && h < n[a] - 1; h += s) { if (!Double.isNaN(limite) && s * ((l[a][h] + l[a][h + 1]) / 2 - limite) > 0) break; boolean un = false; double[] d = new double[n[u] * n[w]]; Arrays.fill(d, 1e9); PriorityQueue<double[]> f = new PriorityQueue<>(Comparator.comparingDouble(x -> x[0]));
            for (int i = 1; i < n[u] - 1; i++) for (int j = 1; j < n[w] - 1; j++) { c[a] = h; c[u] = i; c[w] = j; if (plein[i(c[0], c[1], c[2])] == 0) continue; un = true; c[a] = h - s; if (premier || plein[i(c[0], c[1], c[2])] != 0) { d[i * n[w] + j] = 0; f.add(new double[]{0, i, j}); } }
            if (premier) { premier = !un; continue; }
            while (!f.isEmpty()) { double[] q = f.poll(); int i = (int) q[1], j = (int) q[2]; if (q[0] > d[i * n[w] + j]) continue; for (int k = 0; k < 4; k++) { int I = i + (k == 0 ? 1 : k == 1 ? -1 : 0), J = j + (k == 2 ? 1 : k == 3 ? -1 : 0); if (I < 1 || J < 1 || I >= n[u] - 1 || J >= n[w] - 1) continue; c[a] = h; c[u] = I; c[w] = J; if (plein[i(c[0], c[1], c[2])] == 0) continue; double e = q[0] + (q[0] == 0 ? 0 : (k < 2 ? taille(i, u) : taille(j, w)) / 2) + (k < 2 ? taille(I, u) : taille(J, w)) / 2; if (e < d[I * n[w] + J] - 1e-9) { d[I * n[w] + J] = e; f.add(new double[]{e, I, J}); } } }
            for (int i = 1; i < n[u] - 1; i++) for (int j = 1; j < n[w] - 1; j++) { c[a] = h; c[u] = i; c[w] = j; if (d[i * n[w] + j] > pont && plein[i(c[0], c[1], c[2])] != 0) { double[] o = new double[3]; for (int k = 0; k < 3; k++) o[k] = (l[k][c[k]] + l[k][c[k] + 1]) / 2; return o; } } }
        return null;
    }
}
