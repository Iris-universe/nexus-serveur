package nexus.scene;

import com.google.gson.*;
import java.util.*;

/**
 * Un étage de salles : des murs dans tous les sens, des sols et des plafonds de hauteurs différentes, qui bougent avec leur horloge.
 * Exactement le calcul du serveur (scene/src/pas.rs, `pas_plan`) ; scene/essais/plan.json le vérifie au milliardième. Rien de Minecraft ici.
 */
public final class Plan {
    public interface Hauteurs { double de(int h); }
    private static final double CASE = 4, MARGE = 1e-4, TOL = 1e-6; public static final int SALLES = 16_384, LIGNES = 65_536;
    final double[] sol, plafond, ax, az, bx, bz; final int[] hSol, hPlafond, devant, derriere; final boolean[] mur; private final double x, z; private final int nx, nz; private final int[][] cases;

    private static void exige(boolean b) { if (!b) throw new IllegalArgumentException("scène refusée : plan"); }
    private static double d(JsonElement e) { double v = e.getAsDouble(); exige(Double.isFinite(v) && Math.abs(v) < 1e5); return v; }
    public Plan(JsonObject o) {
        JsonArray s = o.getAsJsonArray("salles"), l = o.getAsJsonArray("lignes"); int n = s.size(), m = l.size(); exige(n > 0 && n <= SALLES && m > 0 && m <= LIGNES); sol = new double[n]; plafond = new double[n]; hSol = new int[n]; hPlafond = new int[n]; ax = new double[m]; az = new double[m]; bx = new double[m]; bz = new double[m]; devant = new int[m]; derriere = new int[m]; mur = new boolean[m];
        for (int i = 0; i < n; i++) { JsonArray a = s.get(i).getAsJsonArray(); sol[i] = d(a.get(0)); plafond[i] = d(a.get(1)); hSol[i] = a.get(2).getAsInt(); hPlafond[i] = a.get(3).getAsInt(); exige(hSol[i] >= 0 && hSol[i] < 65536 && hPlafond[i] >= 0 && hPlafond[i] < 65536); }
        double x0 = 1e9, z0 = 1e9, x1 = -1e9, z1 = -1e9; for (int i = 0; i < m; i++) { JsonArray a = l.get(i).getAsJsonArray(); ax[i] = d(a.get(0)); az[i] = d(a.get(1)); bx[i] = d(a.get(2)); bz[i] = d(a.get(3)); devant[i] = a.get(4).getAsInt(); derriere[i] = a.get(5).getAsInt(); mur[i] = a.get(6).getAsInt() != 0; exige(devant[i] >= -1 && devant[i] < n && derriere[i] >= -1 && derriere[i] < n); x0 = Math.min(x0, Math.min(ax[i], bx[i])); z0 = Math.min(z0, Math.min(az[i], bz[i])); x1 = Math.max(x1, Math.max(ax[i], bx[i])); z1 = Math.max(z1, Math.max(az[i], bz[i])); }
        x = x0; z = z0; nx = (int) Math.floor((x1 - x0) / CASE) + 1; nz = (int) Math.floor((z1 - z0) / CASE) + 1; exige((long) nx * nz <= 1 << 20); int[] c = new int[nx * nz]; cases = new int[nx * nz][]; long total = 0;
        for (int p = 0; p < 2; p++) { for (int i = 0; i < m; i++) { int u0 = cx(Math.min(ax[i], bx[i])), u1 = cx(Math.max(ax[i], bx[i])), v0 = cz(Math.min(az[i], bz[i])), v1 = cz(Math.max(az[i], bz[i])); if (p == 0) exige((total += (long) (u1 - u0 + 1) * (v1 - v0 + 1)) < 8_000_000); for (int v = v0; v <= v1; v++) for (int u = u0; u <= u1; u++) { int k = v * nx + u; if (p == 1) cases[k][c[k]] = i; c[k]++; } } if (p == 0) { for (int k = 0; k < c.length; k++) cases[k] = new int[c[k]]; Arrays.fill(c, 0); } }
        marque = new int[m];
    }
    private int cx(double v) { return Math.clamp((int) Math.floor((v - x) / CASE), 0, nx - 1); }
    private int cz(double v) { return Math.clamp((int) Math.floor((v - z) / CASE), 0, nz - 1); }
    private final int[] marque; private int tour; private int[] pres = new int[256]; private int nPres;
    /** Les lignes des cases que ce rectangle touche, dans l'ordre de leurs numéros. */
    private void autour(double x0, double z0, double x1, double z1) {
        tour++; nPres = 0; for (int v = cz(z0), v1 = cz(z1); v <= v1; v++) for (int u = cx(x0), u1 = cx(x1); u <= u1; u++) for (int i : cases[v * nx + u]) if (marque[i] != tour) { marque[i] = tour; if (nPres == pres.length) pres = Arrays.copyOf(pres, nPres * 2); pres[nPres++] = i; } Arrays.sort(pres, 0, nPres);
    }
    /** La salle où est ce point ; -1 : dehors. */
    public int salle(double px, double pz) {
        double mieux = -1e18; int r = -1, v = cz(pz); for (int u = cx(px); u >= 0; u--) { for (int i : cases[v * nx + u]) { if (az[i] > pz == bz[i] > pz) continue; double q = ax[i] + (bx[i] - ax[i]) * (pz - az[i]) / (bz[i] - az[i]); if (q <= px && q > mieux) { mieux = q; r = bz[i] < az[i] ? devant[i] : derriere[i]; } } if (mieux >= x + (double) u * CASE) break; } return r;
    }
    private double sol(int s, Hauteurs h) { return hSol[s] == 0 ? sol[s] : sol[s] + h.de(hSol[s]); }
    /** La hauteur du sol à cet endroit, en ce moment ; NaN : dehors. */ public double sol(double px, double pz, Hauteurs h) { int s = salle(px, pz); return s < 0 ? Double.NaN : sol(s, h); }
    private double plafond(int s, Hauteurs h) { return hPlafond[s] == 0 ? plafond[s] : plafond[s] + h.de(hPlafond[s]); }
    private double bas, haut;
    /** Ce qui porte ce corps (`bas`) et ce qu'il a au-dessus (`haut`). false : dehors. */
    private boolean entre(double px, double pz, double l, Hauteurs h) {
        int c = salle(px, pz); double s = c < 0 ? -1e18 : sol(c, h), p = c < 0 ? 1e18 : plafond(c, h); autour(px - l, pz - l, px + l, pz + l);
        suivant: for (int k = 0; k < nPres; k++) { int i = pres[k]; if (derriere[i] < 0 || mur[i] || devant[i] < 0) continue; facettes(i, l); for (int f = 0; f < 6; f++) if (fx[f] * px + fz[f] * pz - fc[f] >= -TOL) continue suivant; for (int q = 0; q < 2; q++) { int w = q == 0 ? devant[i] : derriere[i]; s = Math.max(s, sol(w, h)); p = Math.min(p, plafond(w, h)); } }
        bas = s; haut = p; return s >= -1e17;
    }
    private final double[] fx = new double[6], fz = new double[6], fc = new double[6];
    private void facette(int i, double a, double b, double c) { fx[i] = a; fz[i] = b; fc[i] = c; }
    private void facettes(int i, double l) {
        double dx = bx[i] - ax[i], dz = bz[i] - az[i], g = Math.max(Math.sqrt(dx * dx + dz * dz), 1e-12), u = -dz / g, w = dx / g, c = l * (Math.abs(u) + Math.abs(w)), d = u * ax[i] + w * az[i];
        facette(0, u, w, d + c); facette(1, -u, -w, c - d); facette(2, 1, 0, Math.max(ax[i], bx[i]) + l); facette(3, -1, 0, l - Math.min(ax[i], bx[i])); facette(4, 0, 1, Math.max(az[i], bz[i]) + l); facette(5, 0, -1, l - Math.min(az[i], bz[i]));
    }
    private double enx, enz;
    /** Quand on entre dans ce volume en allant de (rx, rz) ; -1 : jamais. La normale est dans enx, enz. */
    private double entree(int de, double px, double pz, double rx, double rz) {
        double t = -1, fin = 1e18, nx = 0, nz = 0, loin = -1e18, qx = 0, qz = 0;
        for (int f = de; f < 6; f++) { double d = fx[f] * px + fz[f] * pz - fc[f], v = fx[f] * rx + fz[f] * rz; if (d > loin) { loin = d; qx = fx[f]; qz = fz[f]; } if (d > -TOL) { if (v > -1e-12) return -1; double k = Math.max(d, 0) / -v; if (k > t) { t = k; nx = fx[f]; nz = fz[f]; } } else if (v > 0) fin = Math.min(fin, -d / v); }
        if (t < 0) { if (qx * rx + qz * rz < -1e-12) { enx = qx; enz = qz; return 0; } return -1; } if (t <= fin && t <= 1) { enx = nx; enz = nz; return t; } return -1;
    }

    public void pas(Pas.Corps c, Pas.Commande k, Pas.Reglages r, Pas.Boite[] solides, Hauteurs h) {
        double s = Math.sin(k.lacet()), o = Math.cos(k.lacet()), a = k.avance() / 127.0, g = k.cote() / 127.0 * r.cote(), v = (k.boutons() & Pas.COURSE) != 0 ? r.course() : r.marche(), l = r.largeur() / 2; double[] p = c.p, e = c.v;
        if (entre(p[0], p[2], l, h) && (bas > p[1] || c.sol && p[1] - bas <= 0.16)) { p[1] = bas; c.sol = true; }
        if (c.sol) { double f = r.frottement(); e[0] = e[0] * f + (-s * a + o * g) * v * (1 - f); e[2] = e[2] * f + (o * a + s * g) * v * (1 - f); e[1] = 0; if (a == 0 && g == 0 && e[0] * e[0] + e[2] * e[2] < 0.004) { e[0] = 0; e[2] = 0; } }
        int n = Math.clamp((int) Math.ceil(Math.sqrt(e[0] * e[0] + e[2] * e[2]) * Pas.D / 0.12), 1, 40);
        for (int q = 0; q < n; q++) {
            double mx = e[0] * Pas.D / n, mz = e[2] * Pas.D / n; if (mx == 0 && mz == 0) break;
            for (int w = 0; w < 4; w++) {
                double px = p[0], pz = p[2], u = l + MARGE, t = 1, tx = 0, tz = 0; boolean qui = false; autour(Math.min(px, px + mx) - u - 0.01, Math.min(pz, pz + mz) - u - 0.01, Math.max(px, px + mx) + u + 0.01, Math.max(pz, pz + mz) + u + 0.01);
                for (int j = 0; j < nPres; j++) { int i = pres[j]; if (derriere[i] >= 0 && devant[i] >= 0 && !mur[i]) { double b = Math.max(sol(devant[i], h), sol(derriere[i], h)), y = Math.min(plafond(devant[i], h), plafond(derriere[i], h)); if (y - b >= r.hauteur() - TOL && y - p[1] >= r.hauteur() - TOL && b - p[1] <= r.marcheHaute() + TOL) continue; } facettes(i, u); double z = entree(0, px, pz, mx, mz); if (z >= 0 && (z < t || !qui)) { t = z; qui = true; tx = enx; tz = enz; } }
                for (Pas.Boite b : solides) { if (p[1] >= b.b()[1] || p[1] + r.hauteur() <= b.a()[1]) continue; facette(2, 1, 0, b.b()[0] + u); facette(3, -1, 0, u - b.a()[0]); facette(4, 0, 1, b.b()[2] + u); facette(5, 0, -1, u - b.a()[2]); double z = entree(2, px, pz, mx, mz); if (z >= 0 && (z < t || !qui)) { t = z; qui = true; tx = enx; tz = enz; } }
                p[0] += mx * t; p[2] += mz * t; if (!qui) break; mx = mx * (1 - t); mz = mz * (1 - t); double z = mx * tx + mz * tz; if (z < 0) { mx -= tx * z; mz -= tz * z; } z = e[0] * tx + e[2] * tz; if (z < 0) { e[0] -= tx * z; e[2] -= tz * z; } if (Math.abs(mx) + Math.abs(mz) < 1e-9) break;
            }
            if (entre(p[0], p[2], l, h) && bas > p[1]) { p[1] = bas; c.sol = true; e[1] = 0; }
        }
        if (!entre(p[0], p[2], l, h)) return; if (p[1] > bas + 1e-9) { c.sol = false; e[1] = Math.max(e[1] - r.gravite() * Pas.D, -60); p[1] += e[1] * Pas.D; if (p[1] <= bas) { p[1] = bas; e[1] = 0; c.sol = true; } } else { c.sol = true; e[1] = 0; } if (p[1] + r.hauteur() > haut && haut - r.hauteur() >= bas) p[1] = haut - r.hauteur();
    }
}
