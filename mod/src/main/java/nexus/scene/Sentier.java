package nexus.scene;

import java.util.*;

/** Où aller à pied dans un étage de salles : une grille d'un demi-mètre, sans les murs ni les marches trop hautes ; une porte coûte plus cher, il faut l'ouvrir. Rien de Minecraft ici. */
public final class Sentier {
    private static final double C = .5; private final double x0, z0; private final int nx, nz; private final boolean[] ferme, dehors, porte;
    public Sentier(Plan p) {
        double a = 1e9, b = 1e9, c = -1e9, d = -1e9; int m = p.ax.length; for (int i = 0; i < m; i++) { a = Math.min(a, Math.min(p.ax[i], p.bx[i])); b = Math.min(b, Math.min(p.az[i], p.bz[i])); c = Math.max(c, Math.max(p.ax[i], p.bx[i])); d = Math.max(d, Math.max(p.az[i], p.bz[i])); }
        x0 = a; z0 = b; nx = (int) ((c - a) / C) + 1; nz = (int) ((d - b) / C) + 1; if ((long) nx * nz > 4_000_000) throw new IllegalArgumentException("trop grand pour y marcher"); ferme = new boolean[nx * nz]; dehors = new boolean[nx * nz]; porte = new boolean[nx * nz];
        for (int v = 0; v < nz; v++) for (int u = 0; u < nx; u++) { int s = p.salle(x0 + (u + .5) * C, z0 + (v + .5) * C + 1e-4), k = v * nx + u; dehors[k] = s < 0; porte[k] = s >= 0 && p.hPlafond[s] != 0; }
        for (int i = 0; i < m; i++) { int f = p.devant[i], g = p.derriere[i]; if (!(p.mur[i] || f < 0 || g < 0 || Math.abs(p.sol[f] - p.sol[g]) > .7 && p.hSol[f] == 0 && p.hSol[g] == 0)) continue; double dx = p.bx[i] - p.ax[i], dz = p.bz[i] - p.az[i]; int n = Math.max(1, (int) (Math.hypot(dx, dz) / .2)); for (int k = 0; k <= n; k++) for (int e = -1; e <= 1; e++) for (int h = -1; h <= 1; h++) { int u = u(p.ax[i] + dx * k / n + e * .4), v = v(p.az[i] + dz * k / n + h * .4); if (u >= 0 && u < nx && v >= 0 && v < nz) ferme[v * nx + u] = true; } }
    }
    private int u(double x) { return (int) Math.floor((x - x0) / C); } private int v(double z) { return (int) Math.floor((z - z0) / C); }
    /** Des points à suivre, du départ au but le plus vite atteint ; vide : aucun ne se rejoint à pied. */
    public List<double[]> vers(double x, double z, List<double[]> buts) {
        int a = v(z) * nx + u(x); if (u(x) < 0 || u(x) >= nx || v(z) < 0 || v(z) >= nz) return List.of(); Set<Integer> fin = new HashSet<>(); for (double[] b : buts) if (u(b[0]) >= 0 && u(b[0]) < nx && v(b[1]) >= 0 && v(b[1]) < nz) fin.add(v(b[1]) * nx + u(b[1 - 1])); if (fin.isEmpty()) return List.of();
        float[] dist = new float[nx * nz]; Arrays.fill(dist, Float.MAX_VALUE); int[] pere = new int[nx * nz]; PriorityQueue<long[]> q = new PriorityQueue<>(Comparator.comparingLong(e -> e[0])); dist[a] = 0; pere[a] = -1; q.add(new long[]{0, a});
        while (!q.isEmpty()) { long[] e = q.poll(); int n = (int) e[1]; if (e[0] > (long) (dist[n] * 1000) + 1) continue; if (fin.contains(n)) { LinkedList<double[]> r = new LinkedList<>(); for (int k = n; k >= 0; k = pere[k]) r.addFirst(new double[]{x0 + (k % nx + .5) * C, z0 + (k / nx + .5) * C}); return new ArrayList<>(r); }
            for (int i = -1; i <= 1; i++) for (int j = -1; j <= 1; j++) { if (i == 0 && j == 0) continue; int u = n % nx + i, v = n / nx + j, k = v * nx + u; if (u < 0 || u >= nx || v < 0 || v >= nz || dehors[k] || ferme[k] && !fin.contains(k)) continue; float d = dist[n] + (i != 0 && j != 0 ? 1.4142f : 1) + (porte[k] ? 6 : 0); if (d < dist[k]) { dist[k] = d; pere[k] = n; q.add(new long[]{(long) (d * 1000), k}); } } }
        return List.of();
    }
}
