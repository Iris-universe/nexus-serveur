package nexus.scene;

import com.google.gson.*;

/**
 * Un monde de murs dans tous les sens : pentes, étages, eau, portes et ascenseurs qui bougent. Des plans rangés en arbre ; chaque bout est vide, plein ou liquide.
 * Exactement le calcul du serveur (scene/src/arbre.rs) ; scene/essais/arbre.json le vérifie au milliardième. Rien de Minecraft ici.
 */
public final class Arbre {
    public static final int NOEUDS = 400_000, VOLUMES = 2_048, PROFONDEUR = 2_000, VIDE = -1, PLEIN = -2, EAU = -3, VASE = -4, LAVE = -5; private static final double MARGE = 1.0 / 1024;
    /** Une horloge : où elle en est (`de`), à quelle allure (`allure`). */ public interface Montres { double de(int h); double allure(int h); }
    private final double[] plans; private final int[] plan, devant, derriere; /** Par volume : l'arbre des corps, celui des liquides, la première de ses quatre horloges. */ private final int[] corps, point, horloge; private final double[][] boite; private final double origine, frottement, arret, accel, air, nage, monte, coule, sortie;

    private static void exige(boolean b) { if (!b) throw new IllegalArgumentException("scène refusée : arbre"); }
    private static double d(JsonElement e, double max) { double v = e.getAsDouble(); exige(Double.isFinite(v) && Math.abs(v) <= max); return v; }
    public Arbre(JsonObject o) {
        JsonArray p = o.getAsJsonArray("plans"), n = o.getAsJsonArray("noeuds"), v = o.getAsJsonArray("volumes"), g = o.getAsJsonArray("regles"); int np = p.size(), nn = n.size(), nv = v.size(); exige(np > 0 && np <= NOEUDS && nn > 0 && nn <= NOEUDS && nv > 0 && nv <= VOLUMES && g.size() == 8); plans = new double[np * 4]; for (int i = 0; i < np; i++) { JsonArray a = p.get(i).getAsJsonArray(); for (int k = 0; k < 4; k++) plans[i * 4 + k] = d(a.get(k), k < 3 ? 1.001 : 1e5); }
        plan = new int[nn]; devant = new int[nn]; derriere = new int[nn]; for (int i = 0; i < nn; i++) { JsonArray a = n.get(i).getAsJsonArray(); plan[i] = a.get(0).getAsInt() * 4; devant[i] = suite(a.get(1), i, nn); derriere[i] = suite(a.get(2), i, nn); exige(plan[i] >= 0 && plan[i] < np * 4); }
        // toujours plus loin dans la liste : jamais de boucle ; et pas trop profond
        int[] fond = new int[nn]; for (int i = nn - 1; i >= 0; i--) { fond[i] = 1 + Math.max(devant[i] < 0 ? 0 : fond[devant[i]], derriere[i] < 0 ? 0 : fond[derriere[i]]); exige(fond[i] <= PROFONDEUR); }
        corps = new int[nv]; point = new int[nv]; horloge = new int[nv]; boite = new double[nv][6]; for (int i = 0; i < nv; i++) { JsonArray a = v.get(i).getAsJsonArray(); corps[i] = suite(a.get(0), -1, nn); point[i] = suite(a.get(1), -1, nn); horloge[i] = a.get(2).getAsInt(); exige(horloge[i] >= 0 && horloge[i] < 65_532); for (int k = 0; k < 6; k++) boite[i][k] = d(a.get(3 + k), 1e5); }
        origine = d(o.get("origine"), 8); double[] r = new double[8]; for (int i = 0; i < 8; i++) { r[i] = d(g.get(i), 1000); exige(r[i] >= 0); } frottement = r[0]; arret = r[1]; accel = r[2]; air = r[3]; nage = r[4]; monte = r[5]; coule = r[6]; sortie = r[7];
    }
    /** Le même monde, pour chercher un chemin à côté sans gêner les pas du joueur : seuls ses brouillons sont à lui. */
    Arbre(Arbre a) { plans = a.plans; plan = a.plan; devant = a.devant; derriere = a.derriere; corps = a.corps; point = a.point; horloge = a.horloge; boite = a.boite; origine = a.origine; frottement = a.frottement; arret = a.arret; accel = a.accel; air = a.air; nage = a.nage; monte = a.monte; coule = a.coule; sortie = a.sortie; }
    private static int suite(JsonElement e, int i, int n) { int k = e.getAsInt(); exige(k < 0 && k >= -16 || k > i && k < n); return k; }

    // --- un trajet dans un arbre --------------------------------------------------------------------------------------------
    private double px, py, pz, dx, dy, dz, tt, nx, ny, nz; private boolean sorti, dedans;
    private boolean suivre(int i, double t0, double t1, double mx, double my, double mz) {
        if (i < 0) { if (i != PLEIN) { sorti = true; return false; } if (!sorti) { dedans = true; return false; } tt = t0; nx = mx; ny = my; nz = mz; return true; }
        int q = plan[i]; double fx = plans[q], fy = plans[q + 1], fz = plans[q + 2], a = fx * px + fy * py + fz * pz - plans[q + 3], v = fx * dx + fy * dy + fz * dz, d0 = a + v * t0, d1 = a + v * t1;
        if (d0 >= 0 && d1 >= 0) return suivre(devant[i], t0, t1, mx, my, mz); if (d0 < 0 && d1 < 0) return suivre(derriere[i], t0, t1, mx, my, mz);
        double m = Math.min(Math.max(-a / v, t0), t1); boolean av = d0 >= 0; if (suivre(av ? devant[i] : derriere[i], t0, m, mx, my, mz)) return true; return av ? suivre(derriere[i], m, t1, fx, fy, fz) : suivre(devant[i], m, t1, -fx, -fy, -fz);
    }

    // --- parmi tous les volumes ------------------------------------------------------------------------------------------------
    private Montres h; private Pas.Reglages r; private Pas.Boite[] solides; private double ox, oy, oz; /** Le dernier `aller` : jusqu'où (1 : au bout), sur quoi, qui (−1 : rien, −2 : une créature). */ private double ft, fnx, fny, fnz; private int qui; private boolean coince;
    private boolean ou(int i) { int k = horloge[i]; if (k == 0) { ox = oy = oz = 0; return true; } if (((int) h.de(k + 3) & 2) == 0) return false; ox = h.de(k); oy = h.de(k + 1); oz = h.de(k + 2); return true; }
    private double allure(int i, int axe) { return horloge[i] == 0 ? 0 : h.allure(horloge[i] + axe); }
    private void aller(double x, double y, double z, double ax, double ay, double az, int seul) {
        ft = 1; fnx = fny = fnz = 0; qui = -1; coince = false; dx = ax; dy = ay; dz = az;
        for (int i = 0; i < corps.length; i++) {
            if (seul >= 0 && seul != i || !ou(i)) continue; px = x - ox; py = y + origine - oy; pz = z - oz; double[] b = boite[i];
            if (horloge[i] != 0 && (Math.max(px, px + dx) < b[0] || Math.min(px, px + dx) > b[3] || Math.max(py, py + dy) < b[1] || Math.min(py, py + dy) > b[4] || Math.max(pz, pz + dz) < b[2] || Math.min(pz, pz + dz) > b[5])) continue;
            sorti = dedans = false; boolean hit = suivre(corps[i], 0, 1, 0, 0, 0); if (dedans) coince = true; if (hit && tt < ft) { ft = tt; fnx = nx; fny = ny; fnz = nz; qui = i; }
        }
        if (seul < 0) { double l = r.largeur() / 2; suivante: for (Pas.Boite b : solides) {
            double t0 = -1, t1 = 1; int axe = -1; double sens = 0; for (int k = 0; k < 3; k++) { double a = k == 1 ? b.a()[1] - r.hauteur() : b.a()[k] - l, c = k == 1 ? b.b()[1] : b.b()[k] + l, p = k == 0 ? x : k == 1 ? y : z, d = k == 0 ? dx : k == 1 ? dy : dz; if (d == 0) { if (p <= a || p >= c) continue suivante; continue; } double u = (a - p) / d, w = (c - p) / d; if (!(u < w)) { double e = u; u = w; w = e; } if (u > t0) { t0 = u; axe = k; sens = d > 0 ? -1 : 1; } if (w < t1) t1 = w; }
            if (t0 < -1e-9 || t0 >= t1 || t0 >= ft) continue; ft = Math.max(t0, 0); fnx = axe == 0 ? sens : 0; fny = axe == 1 ? sens : 0; fnz = axe == 2 ? sens : 0; qui = -2;
        } }
        if (qui != -1) { double v = dx * fnx + dy * fny + dz * fnz; ft = v < 0 ? Math.max(ft + MARGE / v, 0) : 0; }
    }
    private boolean coince(double x, double y, double z, int seul) { aller(x, y, z, 0, 0, 0, seul); return coince; }
    /** Ce qu'il y a en ce point : VIDE, EAU, VASE, LAVE. */
    private int la(double x, double y, double z) { int s = VIDE; for (int k = 0; k < point.length; k++) { int i = point[k]; if (i < 0 || !ou(k)) continue; double a = x + ox * -1, b = y + oy * -1, c = z + oz * -1; while (i >= 0) { int q = plan[i]; i = plans[q] * a + plans[q + 1] * b + plans[q + 2] * c >= plans[q + 3] ? devant[i] : derriere[i]; } if (i <= EAU && i >= LAVE) s = i; } return s; }
    /** Le liquide où est l'œil, ou VIDE. */
    public int liquide(double x, double y, double z, Montres m) { h = m; return la(x, y, z); }

    private boolean mur, sol; private final double[] cl = new double[12];
    /** Glisser le long de ce qu'on touche ; dit `mur` et `sol`. */
    private void glisser(double[] p, double[] v) {
        mur = sol = false; double reste = Pas.D, ax = v[0], ay = v[1], az = v[2]; int n = 0;
        for (int w = 0; w < 4; w++) {
            if (v[0] == 0 && v[1] == 0 && v[2] == 0) break; double ex = v[0] * reste, ey = v[1] * reste, ez = v[2] * reste; aller(p[0], p[1], p[2], ex, ey, ez, -1); p[0] += ex * ft; p[1] += ey * ft; p[2] += ez * ft; if (qui == -1) break;
            if (fny > 0.7) sol = true; else mur = true; reste -= reste * ft; cl[n * 3] = fnx; cl[n * 3 + 1] = fny; cl[n * 3 + 2] = fnz; n++; boolean bon = false;
            for (int a = 0; a < n && !bon; a++) { double u = cl[a * 3], f = cl[a * 3 + 1], g = cl[a * 3 + 2], k = -(v[0] * u + v[1] * f + v[2] * g), qx = v[0] + u * k, qy = v[1] + f * k, qz = v[2] + g * k; bon = true; for (int b = 0; b < n; b++) if (b != a && !(qx * cl[b * 3] + qy * cl[b * 3 + 1] + qz * cl[b * 3 + 2] >= -1e-9)) { bon = false; break; } if (bon) { v[0] = qx; v[1] = qy; v[2] = qz; } }
            if (!bon) { if (n != 2) { v[0] = v[1] = v[2] = 0; break; } double cx = cl[1] * cl[5] - cl[2] * cl[4], cy = cl[2] * cl[3] - cl[0] * cl[5], cz = cl[0] * cl[4] - cl[1] * cl[3], g = cx * cx + cy * cy + cz * cz; if (g < 1e-12) { v[0] = v[1] = v[2] = 0; break; } double k = (cx * v[0] + cy * v[1] + cz * v[2]) / g; v[0] = cx * k; v[1] = cy * k; v[2] = cz * k; }
            if (v[0] * ax + v[1] * ay + v[2] * az <= 0) { v[0] = v[1] = v[2] = 0; break; }
        }
    }
    private static final double[][] BIAIS = {{0, 1, 0}, {1, 0, 0}, {-1, 0, 0}, {0, 0, 1}, {0, 0, -1}, {0, -1, 0}};
    /** Jusqu'où il est dans un liquide au dernier pas : 0 à 3. */ public int niveau;

    /** Rien du monde entre deux places où l'on tient (pieds), là où étaient les portes au dernier pas. */
    public boolean voit(double x, double y, double z, double X, double Y, double Z) { if (h == null) return false; Pas.Boite[] s = solides; solides = new Pas.Boite[0]; aller(x, y + .1, z, X - x, Y - y, Z - z, -1); solides = s; return ft > .97; }
    public void pas(Pas.Corps c, Pas.Commande k, Pas.Reglages reglages, Pas.Boite[] creatures, Montres montres) {
        h = montres; r = reglages; solides = creatures; double[] p = c.p, v = c.v; double mh = r.marcheHaute();
        for (int i = 0; i < corps.length; i++) {
            if (horloge[i] == 0 || !ou(i)) continue; double ax = allure(i, 0), ay = allure(i, 1), az = allure(i, 2); if (ax == 0 && ay == 0 && az == 0) continue;
            if (c.sol) { aller(p[0], p[1] + mh, p[2], 0, -2.0 * mh, 0, i); if (qui == i && fny > 0.7) { double y = p[1] + mh - 2.0 * mh * ft; if (ay != 0 && !coince(p[0], y, p[2], 0)) p[1] = y; double ex = ax * Pas.D, ez = az * Pas.D; if (ex != 0 || ez != 0) { aller(p[0], p[1], p[2], ex, 0, ez, 0); p[0] += ex * ft; p[2] += ez * ft; } } }
            if (coince(p[0], p[1], p[2], i)) { double g = Math.sqrt(ax * ax + ay * ay + az * az); for (int j = 1; j <= 8; j++) { double e = j * 0.125 / g, x = p[0] + ax * e, y = p[1] + ay * e, z = p[2] + az * e; if (!coince(x, y, z, i)) { if (!coince(x, y, z, 0)) { p[0] = x; p[1] = y; p[2] = z; } break; } } }
        }
        if (coince(p[0], p[1], p[2], -1)) { biais: for (int j = 1; j <= 6; j++) { double e = j / 32.0; for (double[] d : BIAIS) { double x = p[0] + d[0] * e, y = p[1] + d[1] * e, z = p[2] + d[2] * e; if (!coince(x, y, z, -1)) { p[0] = x; p[1] = y; p[2] = z; break biais; } } } }
        niveau = 0; if (la(p[0], p[1] + 1.0 / 32, p[2]) != VIDE) { niveau = 1; if (la(p[0], p[1] + r.hauteur() / 2, p[2]) != VIDE) { niveau = 2; if (la(p[0], p[1] + r.oeil(), p[2]) != VIDE) niveau = 3; } }
        if (v[1] > 5.6) c.sol = false; else { aller(p[0], p[1], p[2], 0, -1.0 / 16, 0, -1); c.sol = qui != -1 && fny > 0.7; }
        double s = Math.sin(k.lacet()), o = Math.cos(k.lacet()), a = k.avance() / 127.0, b = k.cote() / 127.0, vite = (k.boutons() & Pas.COURSE) != 0 ? r.course() : r.marche(), ux, uy, uz; boolean eau = niveau >= 2, saut = (k.boutons() & Pas.SAUT) != 0;
        if (eau) { double st = Math.sin(k.tangage()), ct = Math.cos(k.tangage()); ux = (-s * a * ct + o * b) * vite; uy = a * st * vite; uz = (o * a * ct + s * b) * vite; if (a == 0 && b == 0 && !saut) uy = -coule; } else { ux = (-s * a + o * b) * vite; uy = 0; uz = (o * a + s * b) * vite; }
        double l = Math.sqrt(ux * ux + uy * uy + uz * uz); if (l > vite) { ux = ux * vite / l; uy = uy * vite / l; uz = uz * vite / l; l = vite; }
        if (eau) {
            double e = Math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]), n = e > 0 ? Math.max(e - Pas.D * e * frottement, 0) : 0; if (e > 0) { double q = n / e; v[0] *= q; v[1] *= q; v[2] *= q; }
            double w = l * nage, m = w - n; if (w > 0 && m > 0) { double q = Math.min(accel * w * Pas.D, m) / Math.sqrt(ux * ux + uy * uy + uz * uz); v[0] += ux * q; v[1] += uy * q; v[2] += uz * q; } if (saut) v[1] = Math.max(v[1], monte);
            if (niveau == 2 && (a > 0 || saut)) { double ex = -s * 0.3, ez = o * 0.3; aller(p[0], p[1], p[2], ex, 0, ez, -1); if (qui != -1) { aller(p[0], p[1], p[2], 0, 1.5, 0, -1); if (ft > 0.5) { aller(p[0], p[1] + 1.5 * ft, p[2], ex, 0, ez, -1); if (qui == -1) v[1] = sortie; } } } c.sol = false;
        } else {
            if (c.sol && saut) { v[1] = r.saut(); c.sol = false; } if (c.sol) { double e = Math.sqrt(v[0] * v[0] + v[2] * v[2]); if (e > 0) { double q = Math.max(e - Pas.D * Math.max(e, arret) * frottement, 0) / e; v[0] *= q; v[2] *= q; } }
            if (l > 0) { double ex = ux / l, ez = uz / l, m = (c.sol ? l : Math.min(l, air)) - (v[0] * ex + v[1] * 0.0 + v[2] * ez); if (m > 0) { double q = Math.min(accel * l * Pas.D, m); v[0] += ex * q; v[2] += ez * q; } } if (!c.sol) v[1] = Math.max(v[1] - r.gravite() * Pas.D, -60); else v[1] = 0;
        }
        double x0 = p[0], y0 = p[1], z0 = p[2], vx = v[0], vz = v[2]; boolean sol0 = c.sol; glisser(p, v); if (sol) c.sol = true;
        if (mur && (sol0 || niveau > 0)) {
            double[] q = {x0, y0, z0}, u = {vx, 0, vz}; aller(x0, y0, z0, 0, mh, 0, -1); double m = mh * ft; q[1] += m; glisser(q, u); aller(q[0], q[1], q[2], 0, -m, 0, -1); q[1] -= m * ft;
            if (qui != -1 && fny > 0.7 && (q[0] - x0) * (q[0] - x0) + (q[2] - z0) * (q[2] - z0) > (p[0] - x0) * (p[0] - x0) + (p[2] - z0) * (p[2] - z0) + 1e-12) { p[0] = q[0]; p[1] = q[1]; p[2] = q[2]; v[0] = u[0]; v[2] = u[2]; c.sol = true; }
        }
        c.porte[0] = c.porte[1] = c.porte[2] = 0; if (v[1] <= 5.6 && !eau) { aller(p[0], p[1], p[2], 0, -1.0 / 16, 0, -1); if (qui != -1 && fny > 0.7) { p[1] -= ft / 16; c.sol = true; if (v[1] < 0) v[1] = 0; if (qui > 0) for (int i = 0; i < 3; i++) c.porte[i] = allure(qui, i); } else c.sol = false; } else c.sol = false;
    }
}
