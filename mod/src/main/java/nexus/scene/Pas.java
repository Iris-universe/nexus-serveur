package nexus.scene;

/**
 * Un pas du voyageur, 1/60 s : exactement le calcul du serveur (scene/src/pas.rs), pour bouger tout de suite sans attendre sa réponse.
 * scene/essais/pas.json : le même long trajet dans les trois langages. Rien de Minecraft ici.
 */
public final class Pas {
    public static final double D = 1 / 60.0; private static final double E = 1e-7; public static final int SAUT = 1, COURSE = 2; /** Pour les jeux : l'action principale, se servir ; un choix de 1 à 12 dans les quatre bits du haut. */ public static final int AGIR = 4, SERVIR = 8;
    public record Reglages(double largeur, double hauteur, double oeil, double marche, double course, double saut, double gravite, double accelSol, double accelAir, double marcheHaute, double frottement, double cote, /** On vole : sauter monte, SERVIR descend, rien ne pèse. */ boolean vol, /** Rien ne pèse : on se pousse vers où l'on regarde, l'élan reste. */ boolean flotte) { public Reglages(double l, double h, double o, double m, double c, double s, double g, double a, double b, double k, double f, double e) { this(l, h, o, m, c, s, g, a, b, k, f, e, false, false); } public Reglages(double l, double h, double o, double m, double c, double s, double g, double a, double b, double k) { this(l, h, o, m, c, s, g, a, b, k, 0, 1); } }
    /** Une boîte où l'on ne passe pas ; h : l'horloge du tapis qui emporte vers d (0 : aucune). */
    public record Boite(double[] a, double[] b, int h, double[] d) {}
    /** tangage : où l'on vise, vers le haut ; pour nager et tirer. */ public record Commande(int seq, int avance, int cote, int boutons, float lacet, float tangage) { public Commande(int s, int a, int c, int b, float l) { this(s, a, c, b, l, 0); } }
    public interface Vitesses { double de(int h); }
    public static final class Corps {
        public final double[] p = new double[3], v = new double[3], porte = new double[3]; public boolean sol;
        public void copier(Corps c) { System.arraycopy(c.p, 0, p, 0, 3); System.arraycopy(c.v, 0, v, 0, 3); System.arraycopy(c.porte, 0, porte, 0, 3); sol = c.sol; }
    }
    /** La boîte qui vient d'arrêter, -1 : aucune. */ private static int qui;
    private static double glisse(double[] p, Reglages r, int axe, double d, Boite[] boites) {
        double l = r.largeur / 2, a0 = p[0] - l, a1 = p[1], a2 = p[2] - l, b0 = p[0] + l, b1 = p[1] + r.hauteur, b2 = p[2] + l; qui = -1;
        for (int i = 0; i < boites.length; i++) {
            double[] x = boites[i].a, y = boites[i].b;
            if (axe != 0 && (b0 <= x[0] + E || a0 >= y[0] - E) || axe != 1 && (b1 <= x[1] + E || a1 >= y[1] - E) || axe != 2 && (b2 <= x[2] + E || a2 >= y[2] - E)) continue;
            double a = axe == 0 ? a0 : axe == 1 ? a1 : a2, b = axe == 0 ? b0 : axe == 1 ? b1 : b2;
            if (d > 0 && b <= x[axe] + E) { double m = Math.max(x[axe] - b, 0); if (m < d) { d = m; qui = i; } }
            if (d < 0 && a >= y[axe] - E) { double m = Math.min(y[axe] - a, 0); if (m > d) { d = m; qui = i; } }
        }
        return d;
    }
    public static void pas(Corps c, Commande k, Reglages r, Boite[] boites, Vitesses vit) {
        if (r.flotte) { flotter(c, k, r, boites); return; } if (r.vol) { voler(c, k, r, boites); return; }
        double s = Math.sin(k.lacet), o = Math.cos(k.lacet), a = k.avance / 127.0, g = k.cote / 127.0, n = Math.sqrt(a * a + g * g); if (n > 1) { a /= n; g /= n; }
        double v = (k.boutons & COURSE) != 0 ? r.course : r.marche, dx = (-s * a + o * g) * v - c.v[0], dz = (o * a + s * g) * v - c.v[2], m = (c.sol ? r.accelSol : r.accelAir) * D, q = Math.sqrt(dx * dx + dz * dz);
        if (q > m) { dx *= m / q; dz *= m / q; } c.v[0] += dx; c.v[2] += dz; boolean auSol = c.sol;
        if (c.sol && (k.boutons & SAUT) != 0) { c.v[1] = r.saut; c.sol = false; for (int i = 0; i < 3; i++) { c.v[i] += c.porte[i]; c.porte[i] = 0; } }
        c.v[1] = Math.max(c.v[1] - r.gravite * D, -60); double dy = c.v[1] * D; c.p[1] += glisse(c.p, r, 1, dy, boites); int sous = qui; c.sol = false;
        if (sous >= 0) { c.v[1] = 0; if (dy < 0) { c.sol = true; Boite b = boites[sous]; double w = b.h != 0 ? vit.de(b.h) : 0; for (int i = 0; i < 3; i++) c.porte[i] = b.d[i] * w; } } else java.util.Arrays.fill(c.porte, 0);
        dx = (c.v[0] + c.porte[0]) * D; dz = (c.v[2] + c.porte[2]) * D; double[] p = c.p.clone(); double x = glisse(p, r, 0, dx, boites); p[0] += x; double z = glisse(p, r, 2, dz, boites); p[2] += z;
        if ((x != dx || z != dz) && (auSol || c.sol)) {
            double[] h = c.p.clone(); double haut = glisse(h, r, 1, r.marcheHaute, boites); h[1] += haut; double x2 = glisse(h, r, 0, dx, boites); h[0] += x2; double z2 = glisse(h, r, 2, dz, boites); h[2] += z2; h[1] += glisse(h, r, 1, -haut, boites);
            if (x2 * x2 + z2 * z2 > x * x + z * z + 1e-12) { p = h; x = x2; z = z2; }
        }
        if (x != dx) c.v[0] = 0; if (z != dz) c.v[2] = 0; System.arraycopy(p, 0, c.p, 0, 3);
    }
    private static void voler(Corps c, Commande k, Reglages r, Boite[] boites) {
        double s = Math.sin(k.lacet), o = Math.cos(k.lacet), a = k.avance / 127.0, g = k.cote / 127.0, n = Math.sqrt(a * a + g * g); if (n > 1) { a /= n; g /= n; } double v = (k.boutons & COURSE) != 0 ? r.course : r.marche, m = ((k.boutons & SAUT) != 0 ? 1 : 0) - ((k.boutons & SERVIR) != 0 ? 1 : 0);
        double[] d = {(-s * a + o * g) * v - c.v[0], m * v * 0.75 - c.v[1], (o * a + s * g) * v - c.v[2]}; double q = Math.sqrt(d[0] * d[0] + d[1] * d[1] + d[2] * d[2]), x = r.accelAir * D; if (q > x) for (int i = 0; i < 3; i++) d[i] *= x / q; c.sol = false;
        for (int i : new int[]{1, 0, 2}) { c.v[i] += d[i]; c.porte[i] = 0; double e = c.v[i] * D, f = glisse(c.p, r, i, e, boites); c.p[i] += f; if (f != e) c.v[i] = 0; }
    }
    /** Ce que l'élan perd en une seconde ; ce qu'une paroi en rend. */ private static final double USURE = .6, RENVOI = .25;
    private static void flotter(Corps c, Commande k, Reglages r, Boite[] boites) {
        double s = Math.sin(k.lacet), o = Math.cos(k.lacet), t = Math.sin(k.tangage), h = Math.cos(k.tangage), a = k.avance / 127.0, g = k.cote / 127.0, m = ((k.boutons & SAUT) != 0 ? 1 : 0) - ((k.boutons & SERVIR) != 0 ? 1 : 0);
        double[] d = {-s * h * a + o * g, t * a + m, o * h * a + s * g}; double n = Math.sqrt(d[0] * d[0] + d[1] * d[1] + d[2] * d[2]); if (n > 1) for (int i = 0; i < 3; i++) d[i] /= n;
        for (int i = 0; i < 3; i++) c.v[i] = (c.v[i] + d[i] * r.accelAir * D) * (1 - USURE * D); double q = Math.sqrt(c.v[0] * c.v[0] + c.v[1] * c.v[1] + c.v[2] * c.v[2]), v = (k.boutons & COURSE) != 0 ? r.course : r.marche;
        if (q > v) { double x = Math.max(v / q, 1 - 3 * D); for (int i = 0; i < 3; i++) c.v[i] *= x; } if (n == 0 && q < .015) java.util.Arrays.fill(c.v, 0); c.sol = false;
        for (int i : new int[]{1, 0, 2}) { c.porte[i] = 0; double e = c.v[i] * D, f = glisse(c.p, r, i, e, boites); c.p[i] += f; if (f != e) c.v[i] *= -RENVOI; }
    }
    private Pas() {}
}
