package nexus;

import java.nio.*;
import java.util.*;

/**
 * Une pièce à imprimer, en mm : des formes pleines, vidées ou non, des renforts, des trous. Une seule description pour ce qu'on voit, ce que le
 * serveur vérifie et le STL. Chaque forme sait dire à quelle distance on est de sa peau (négatif : dedans) ; la peau est tirée sur une grille dont
 * les lignes tombent exactement sur les faces, donc les plats sont plats au centième et le maillage est toujours fermé.
 */
public final class Volume {
    public static final int BOITE = 0, TUBE = 1, BOULE = 2, PLAQUE = 3;
    /** a, b : ses deux coins. r : l'arrondi. axe : celui d'un tube, ou d'une plaque : une boîte dont seuls les coins, vus par cet axe, sont ronds. teinte : numéro à rendre avec la peau. */
    public record Forme(int genre, double[] a, double[] b, double r, int axe, int teinte) {
        public static Forme boite(double x0, double y0, double z0, double x1, double y1, double z1, double r, int t) { return new Forme(BOITE, new double[]{x0, y0, z0}, new double[]{x1, y1, z1}, r, 0, t); }
        /** Un tube de rayon r autour de l'axe, de h0 à h1 ; c : son milieu sur les deux autres axes, dans l'ordre (axe+1, axe+2). */
        static Forme tube(int axe, double u, double v, double r, double h0, double h1, int t) { double[] a = new double[3], b = new double[3]; int i = (axe + 1) % 3, j = (axe + 2) % 3; a[i] = u - r; b[i] = u + r; a[j] = v - r; b[j] = v + r; a[axe] = Math.min(h0, h1); b[axe] = Math.max(h0, h1); return new Forme(TUBE, a, b, 0, axe, t); }
        double en(double x, double y, double z) {
            double cx = (a[0] + b[0]) / 2, cy = (a[1] + b[1]) / 2, cz = (a[2] + b[2]) / 2, hx = (b[0] - a[0]) / 2, hy = (b[1] - a[1]) / 2, hz = (b[2] - a[2]) / 2; x = Math.abs(x - cx); y = Math.abs(y - cy); double sz = z - cz; z = Math.abs(sz);
            if (genre == BOITE) return creux(x - hx + r, y - hy + r, z - hz + r) - r;
            // une boule ou un tube étirés : une distance approchée, exacte quand ils sont ronds
            if (genre == BOULE) { double k = Math.sqrt(x * x / (hx * hx) + y * y / (hy * hy) + z * z / (hz * hz)); return (k - 1) * Math.min(hx, Math.min(hy, hz)); }
            double u = axe == 0 ? y : axe == 1 ? z : x, v = axe == 0 ? z : axe == 1 ? x : y, w = axe == 0 ? x : axe == 1 ? y : z, hu = axe == 0 ? hy : axe == 1 ? hz : hx, hv = axe == 0 ? hz : axe == 1 ? hx : hy, hw = axe == 0 ? hx : axe == 1 ? hy : hz;
            if (genre == PLAQUE) return Math.max(creux(u - hu + r, v - hv + r, -1e9) - r, w - hw);
            double q = hu == hv ? Math.hypot(u, v) - hu : (Math.sqrt(u * u / (hu * hu) + v * v / (hv * hv)) - 1) * Math.min(hu, hv); return creux(q + r, w - hw + r, -1e9) - r;
        }
        private static double creux(double x, double y, double z) { double m = Math.max(x, Math.max(y, z)); if (m <= 0) return m; x = Math.max(x, 0); y = Math.max(y, 0); z = Math.max(z, 0); return Math.sqrt(x * x + y * y + z * z); }
        boolean courbe(int k) { return genre == BOULE || genre == TUBE && (k != axe || r > 0) || genre == BOITE && r > 0 || genre == PLAQUE && k != axe; }
        /** Sur cet axe, la partie ronde ne tient que dans les bords arrondis. */
        double rond(int k) { return genre == BOITE || genre == PLAQUE || genre == TUBE && k == axe ? r : (b[k] - a[k]) / 2; }
    }
    /** Un trou évasé : tête de vis fraisée. Il se creuse comme les autres, mais son rayon change avec la profondeur. */
    record Fraise(int axe, double u, double v, double h0, double r0, double h1, double r1) {
        double en(double[] p) { double w = p[axe], k = (w - h0) / (h1 - h0), r = r0 + (r1 - r0) * Math.clamp(k, 0, 1), q = Math.hypot(p[(axe + 1) % 3] - u, p[(axe + 2) % 3] - v) - r; return Math.max(q * .7, Math.max(Math.min(h0, h1) - w, w - Math.max(h0, h1))); }
    }
    /** Le motif en relief de Mysonied, autour d'un point d'une face (Connecteur.relief). */
    record Relief(Connecteur c) {}

    /** Ce qui fait la forme ; ce qui renforce le dedans une fois vidée (jamais dehors) ; ce qu'on enlève à la fin. */
    public final List<Forme> pleins = new ArrayList<>(), renforts = new ArrayList<>(), trous = new ArrayList<>(); final List<Fraise> fraises = new ArrayList<>(); final List<Relief> reliefs = new ArrayList<>();
    /** Ce qui reste à la fin quoi qu'on ait creusé (un gabarit, une lèvre) ; et la seule partie gardée, ou null. */ public final List<Forme> restes = new ArrayList<>(); public Forme garde;
    /** Un couvercle : ce qui n'est pas de ce côté de la coupe s'en va ; puis ce qu'il porte ; et sa lèvre, une bande qui suit le dedans de la paroi, à ce jeu près. */ Forme coupe, levre; final List<Forme> apres = new ArrayList<>(); double jeu; static final double EP_LEVRE = 1.4;
    /** Épaisseur de paroi ; 0 : plein. */ public double paroi;
    /** Ne se vide pas : l'ancienne forme en cases, dessinée avec ses propres parois. */ public final List<Forme> cases = new ArrayList<>();

    /** Ce qui est ajouté, retiré ou peint au mm près, après avoir vidé et avant les trous des pièces : un trou ne se bouche pas, il reste rond. */ public Pixels pixels;
    /** Un pixel ajouté est tout près : la lèvre du couvercle s'arrête. */
    private boolean encombre(double x, double y, double z) { int a = (int) Math.floor(x), b = (int) Math.floor(y), c = (int) Math.floor(z); for (int i = -1; i < 2; i++) for (int j = -1; j < 2; j++) for (int k = -1; k < 2; k++) { byte v = pixels.get(a + i, b + j, c + k); if (v > 0 && v < Pixels.PEINT) return true; } return false; }
    /** Ce qu'une pièce demande derrière la paroi ne se gratte pas. o : distance à la peau des formes, r : aux renforts. */
    private boolean garde(double o, double r) { return r < 0 && o < .02 - paroi; }

    private static final double E = .01; private static final float LOIN = 1000;
    private static final double[][] AUTOUR = new double[26][]; static { int n = 0; for (int i = -1; i < 2; i++) for (int j = -1; j < 2; j++) for (int k = -1; k < 2; k++) if ((i | j | k) != 0) { double l = Math.sqrt(i * i + j * j + k * k); AUTOUR[n++] = new double[]{i / l, j / l, k / l}; } }

    private static double plein(List<Forme> l, double x, double y, double z) { double m = LOIN; for (Forme f : l) m = Math.min(m, f.en(x, y, z)); return m; }
    /** Dedans, à plus d'une paroi de la peau : négatif. Deux formes accolées n'y font pas de cloison. */
    private double vide(double o, double x, double y, double z) { if (o >= 0) return o + paroi; if (o < -paroi - 1.5) return o + paroi; double m = -LOIN; for (double[] d : AUTOUR) { m = Math.max(m, plein(pleins, x + d[0] * paroi, y + d[1] * paroi, z + d[2] * paroi)); if (m > paroi) break; } return m; }

    /** La lèvre du couvercle, là où aucun renfort du corps ne gêne. */
    private double levre(double x, double y, double z) { if (pixels != null && encombre(x, y, z)) return .5; if (x < levre.a[0] || y < levre.a[1] || z < levre.a[2] || x > levre.b[0] || y > levre.b[1] || z > levre.b[2]) return Math.max(.001, levre.en(x, y, z)); double o = plein(pleins, x, y, z); if (o >= -paroi * .3) return Math.max(.001, o + paroi); double c = vide(o, x, y, z), r = plein(renforts, x, y, z); return Math.max(levre.en(x, y, z), Math.max(jeu - r, Math.max(c + jeu, -(c + jeu + EP_LEVRE)))); }
    /** -1 : de la matière en ce point ; 1 : du vide. */
    double en(double[] p) { return dedans(p[0], p[1], p[2]) ? -1 : 1; }

    private static int bas(double[] c, double v) { int i = Arrays.binarySearch(c, v); if (i < 0) i = -i - 2; return Math.max(0, i); }
    private static int haut(double[] c, double v) { int i = Arrays.binarySearch(c, v); if (i < 0) i = -i - 1; return Math.min(c.length - 1, i); }
    /** Chaque forme n'est calculée qu'autour d'elle. */
    private static void graver(List<Forme> l, double[] X, double[] Y, double[] Z, float[] o, int[] qui) {
        for (Forme f : l) { int x0 = bas(X, f.a[0] - .5), x1 = haut(X, f.b[0] + .5), y0 = bas(Y, f.a[1] - .5), y1 = haut(Y, f.b[1] + .5), z0 = bas(Z, f.a[2] - .5), z1 = haut(Z, f.b[2] + .5);
            for (int z = z0; z <= z1; z++) for (int y = y0; y <= y1; y++) { int i = (z * Y.length + y) * X.length + x0; for (int x = x0; x <= x1; x++, i++) { float d = (float) f.en(X[x], Y[y], Z[z]); if (d < o[i]) { o[i] = d; if (qui != null) qui[i] = f.teinte; } } } }
    }
    private static float[] rempli(int n) { float[] f = new float[n]; Arrays.fill(f, LOIN); return f; }
    /** Toute une grille d'un coup, x d'abord, puis y, puis z. teintes : la couleur de la forme la plus proche, ou null. */
    public float[] calculer(double[] X, double[] Y, double[] Z, int[] teintes) {
        int n = X.length * Y.length * Z.length; float[] o = rempli(n), s; graver(pleins, X, Y, Z, o, teintes); int nx = X.length, ny = Y.length;
        if (paroi > 0 && !pleins.isEmpty()) { s = new float[n]; float[] r = rempli(n); int[] tr = teintes == null || renforts.isEmpty() ? null : new int[n]; graver(renforts, X, Y, Z, r, tr);
            for (int i = 0; i < n; i++) { double d = o[i]; if (d >= 0) { s[i] = o[i]; continue; } double c = vide(d, X[i % nx], Y[i / nx % ny], Z[i / nx / ny]), v = Math.max(d, -c), w = Math.max(d, r[i]); if (w < v) { v = w; if (tr != null) teintes[i] = tr[i]; } s[i] = (float) v; } }
        else s = o;
        if ((coupe != null || pixels != null) && s == o) s = o.clone(); graver(cases, X, Y, Z, s, teintes);
        if (pixels != null) { float[] r = rempli(n); if (paroi > 0) graver(renforts, X, Y, Z, r, null); for (int i = 0; i < n; i++) { byte v = pixels.en(X[i % nx], Y[i / nx % ny], Z[i / nx / ny]); if (v == 0) continue; if (v == Pixels.RETIRE) { if (!garde(o[i], r[i])) { s[i] = Math.max(s[i], .5f); o[i] = Math.max(o[i], .5f); } } else if (v >= Pixels.PEINT) { if (teintes != null) teintes[i] = v - Pixels.PEINT; } else { s[i] = Math.min(s[i], -.5f); o[i] = Math.min(o[i], -.5f); if (teintes != null) teintes[i] = v; } } }
        if (coupe != null) { float[] r = rempli(n); graver(apres, X, Y, Z, r, null); for (int i = 0; i < n; i++) { double x = X[i % nx], y = Y[i / nx % ny], z = Z[i / nx / ny]; s[i] = (float) Math.min(Math.max(s[i], coupe.en(x, y, z)), Math.max(o[i], r[i])); if (levre != null && paroi > 0) s[i] = (float) Math.min(s[i], levre(x, y, z)); } }
        if (!trous.isEmpty()) { float[] t = rempli(n); graver(trous, X, Y, Z, t, null); for (int i = 0; i < n; i++) if (-t[i] > s[i]) s[i] = -t[i]; }
        double[] p = new double[3];
        for (Fraise f : fraises) for (int i = 0; i < n; i++) { p[0] = X[i % nx]; p[1] = Y[i / nx % ny]; p[2] = Z[i / nx / ny]; double d = -f.en(p); if (d > s[i]) s[i] = (float) d; }
        if (!reliefs.isEmpty()) for (int i = 0; i < n; i++) { p[0] = X[i % nx]; p[1] = Y[i / nx % ny]; p[2] = Z[i / nx / ny]; s[i] = (float) sculpter(s[i], p); }
        graver(restes, X, Y, Z, s, teintes);
        if (garde != null) for (int i = 0; i < n; i++) s[i] = (float) Math.max(s[i], garde.en(X[i % nx], Y[i / nx % ny], Z[i / nx / ny]));
        return s;
    }

    private static double pres(List<Forme> l, double x, double y, double z) { double m = LOIN; for (Forme f : l) if (x > f.a[0] - .5 && x < f.b[0] + .5 && y > f.a[1] - .5 && y < f.b[1] + .5 && z > f.a[2] - .5 && z < f.b[2] + .5) m = Math.min(m, f.en(x, y, z)); return m; }
    /** Le même calcul en un seul point : dedans (vrai) ou dehors. */
    private boolean dedans(double x, double y, double z) { return dedans(x, y, z, pixels); }
    public boolean plein(double x, double y, double z) { return dedans(x, y, z); }
    /** De la matière même sans les pixels. */ public boolean nu(double x, double y, double z) { return dedans(x, y, z, null); }
    private boolean dedans(double x, double y, double z, Pixels pixels) {
        double s = pres(pleins, x, y, z), peau = s; if (paroi > 0 && s < 0) { double v = Math.max(s, -vide(s, x, y, z)); s = v < 0 ? v : Math.min(v, Math.max(s, pres(renforts, x, y, z))); }
        double dehors = peau; if (s >= 0) s = Math.min(s, pres(cases, x, y, z)); double[] p = null;
        if (pixels != null) { byte v = pixels.en(x, y, z); if (v == Pixels.RETIRE) { if (s < 0 && !(paroi > 0 && garde(peau, pres(renforts, x, y, z)))) { s = .5; dehors = Math.max(dehors, .5); } } else if (v > 0 && v < Pixels.PEINT) { s = Math.min(s, -.5); dehors = Math.min(dehors, -.5); } }
        if (coupe != null) { s = Math.min(Math.max(s, coupe.en(x, y, z)), Math.max(dehors, pres(apres, x, y, z))); if (s >= 0 && levre != null && paroi > 0) s = Math.min(s, levre(x, y, z)); }
        if (!reliefs.isEmpty()) { p = new double[]{x, y, z}; s = sculpter(s < 0 && pres(trous, x, y, z) <= 0 ? 1 : s, p); } else if (s < 0 && pres(trous, x, y, z) <= 0) s = 1;
        if (s < 0) for (Fraise f : fraises) { if (p == null) p = new double[]{x, y, z}; if (f.en(p) <= 0) { s = 1; break; } } if (s >= 0) s = Math.min(s, pres(restes, x, y, z)); return s < 0 && (garde == null || garde.en(x, y, z) < 0);
    }
    private double sculpter(double s, double[] p) {
        for (Relief g : reliefs) { var c = g.c; int[] a = Connecteur.axes(c.vers()); int k = c.vers().getAxis().ordinal(), sens = c.vers().getAxisDirection().getStep(); double[] m = {c.x(), c.y(), c.z()}; double u = p[a[0]] - m[a[0]], v = p[a[1]] - m[a[1]], h = sens * (p[k] - m[k]); if (h < -3 || h > 3 || u * u + v * v > 31 * 31) continue;
            double q = Connecteur.relief(c.taille(), u, v); if (q < 0) s = Math.max(s, h - q); else if (q > 0 && h >= 0) s = Math.min(s, h - q); } return s;
    }

    // --- la peau ---------------------------------------------------------------------------------------------------------------------------
    /** Les lignes de la grille sur un axe : de part et d'autre de chaque face, et serrées dans les ronds. */
    private double[] lignes(int k, double pas, TreeSet<Double> plans) { return lignes(k, pas, plans, pixels == null ? null : pixels.plans(k)); }
    private double[] lignes(int k, double pas, TreeSet<Double> plans, boolean[] pixel) { plans.clear();
        TreeSet<Double> l = new TreeSet<>(); if (pixel != null) { boolean[] q = pixel.clone(); if (levre != null) for (int i = 1; i < q.length - 1; i++) q[i] |= pixel[i - 1] || pixel[i + 1]; for (int i = 0; i < q.length; i++) if (q[i]) { l.add(i - E); l.add(i + E); plans.add((double) i); } }
        for (var g : List.of(pleins, renforts, cases, trous, restes, apres)) for (Forme f : g) { bords(l, plans, f, k, 0, pas); if (g == pleins && paroi > 0) { bords(l, plans, f, k, paroi, pas); if (levre != null) { bords(l, plans, f, k, paroi + jeu, pas); bords(l, plans, f, k, paroi + jeu + EP_LEVRE, pas); } } if (g == renforts && levre != null) bords(l, plans, f, k, -jeu, pas); } if (coupe != null) bords(l, plans, coupe, k, 0, pas); if (levre != null) bords(l, plans, levre, k, 0, pas); if (garde != null) bords(l, plans, garde, k, 0, pas);
        for (Fraise f : fraises) { if (f.axe == k) { for (double v : new double[]{f.h0, f.h1}) { l.add(v - E); l.add(v + E); plans.add(v); } } else { double c = (f.axe + 1) % 3 == k ? f.u : f.v, r = Math.max(f.r0, f.r1) + E; for (double v = -r; v <= r; v += Math.min(pas, r / 5)) l.add(c + v); l.add(c + r); } }
        for (Relief g : reliefs) { double c = new double[]{g.c.x(), g.c.y(), g.c.z()}[k]; if (g.c.vers().getAxis().ordinal() == k) for (double v : new double[]{-2.225, -2.2, -1.2, 0, 1, 2}) { l.add(c + v - E); l.add(c + v + E); plans.add(c + v); } else for (double v = -31; v <= 31; v += pas) l.add(c + v); }
        // les paires d'une face d'abord ; les lignes des ronds, seulement si elles ne sont pas déjà là à peu de chose près
        if (l.isEmpty()) return new double[0]; double[] t = l.stream().mapToDouble(Double::doubleValue).toArray(); double[] r = new double[t.length + 2]; int n = 0; double serre = Math.min(.12, pas / 3); r[n++] = t[0] - 1;
        for (int i = 0; i < t.length; i++) { double v = t[i]; if (v - r[n - 1] <= 1e-6) continue; if (!face(plans, v) && (v - r[n - 1] < serre || i + 1 < t.length && t[i + 1] - v < serre && face(plans, t[i + 1]))) continue; r[n++] = v; } r[n++] = t[t.length - 1] + 1; return Arrays.copyOf(r, n);
    }
    private static boolean face(TreeSet<Double> plans, double v) { Double a = plans.floor(v + E + 1e-7); return a != null && Math.abs(a - v) < E + 1e-6; }
    /** Un point à un centième d'une face est sur la face : les arêtes sont vives. */
    private static float caler(TreeSet<Double> plans, double v) { Double a = plans.floor(v + E * 1.01); return (float) (a != null && a >= v - E * 1.01 ? a : v); }
    private static void bords(TreeSet<Double> l, TreeSet<Double> plans, Forme f, int k, double e, double pas) {
        double a = f.a[k] + e, b = f.b[k] - e; if (b - a < .02) return; for (double v : new double[]{a, b}) { l.add(v - E); l.add(v + E); plans.add(v); } if (!f.courbe(k)) return;
        double r = Math.max(0, f.rond(k) - e); int n = Math.max(3, (int) Math.ceil(r / pas)); for (int i = 1; i <= n; i++) { double v = r * (1 - Math.cos(Math.PI / 2 * i / n)); l.add(a + v); l.add(b - v); }
    }
    /** Des triangles : 9 nombres chacun (mm), et une teinte. */
    public record Peau(float[] t, int[] teintes, int n) {
        /** En mm³. Juste seulement si la peau est fermée. */
        public double contenu() { double v = 0; for (int i = 0; i < n; i++) { int k = i * 9; v += t[k] * (t[k + 4] * (double) t[k + 8] - t[k + 5] * (double) t[k + 7]) - t[k + 1] * (t[k + 3] * (double) t[k + 8] - t[k + 5] * (double) t[k + 6]) + t[k + 2] * (t[k + 3] * (double) t[k + 7] - t[k + 4] * (double) t[k + 6]); } return v / 6; }
        /** Fermée : chaque arête est prise autant de fois dans un sens que dans l'autre. */
        public boolean fermee() {
            Map<Long, Integer> pts = new HashMap<>(); Map<Long, Integer> bords = new HashMap<>(); int[] c = new int[3];
            for (int i = 0; i < n; i++) { for (int k = 0; k < 3; k++) { long h = Float.floatToIntBits(t[i * 9 + k * 3] + 0f) * 0x9E3779B97F4A7C15L; h = (h ^ h >>> 31 ^ Float.floatToIntBits(t[i * 9 + k * 3 + 1] + 0f)) * 0xBF58476D1CE4E5B9L; h = (h ^ h >>> 29 ^ Float.floatToIntBits(t[i * 9 + k * 3 + 2] + 0f)) * 0x94D049BB133111EBL; c[k] = pts.computeIfAbsent(h, z -> pts.size()); }
                for (int k = 0; k < 3; k++) { int a = c[k], b = c[(k + 1) % 3]; if (a == b) continue; long e = a < b ? (long) a << 32 | b : (long) b << 32 | a; if (bords.merge(e, a < b ? 1 : -1, Integer::sum) == 0) bords.remove(e); } }
            return bords.isEmpty();
        }
        /** Le même objet en bien moins de triangles : un point au milieu d'un plat, ou le long d'une arête droite, ne sert à rien. Reste fermé. */
        Peau simplifier() { return simplifier(null); }
        /** bords : un bloc parmi d'autres (x0 y0 z0 x1 y1 z1), dont les points du bord ne bougent pas. */
        Peau simplifier(double[] bords) {
            Map<Point, Integer> ids = new HashMap<>(n); int[] c = new int[n * 3]; double[] p = new double[Math.max(16, n * 2) * 3]; for (int i = 0; i < n * 3; i++) { Point q = new Point(t[i * 3] + 0f, t[i * 3 + 1] + 0f, t[i * 3 + 2] + 0f); Integer k = ids.get(q); if (k == null) { k = ids.size(); ids.put(q, k); if (k * 3 + 3 > p.length) p = Arrays.copyOf(p, p.length * 2); p[k * 3] = q.x; p[k * 3 + 1] = q.y; p[k * 3 + 2] = q.z; } c[i] = k; }
            int m = ids.size(); ids = null; int[] tete = new int[m], suite = new int[n * 3]; Arrays.fill(tete, -1); boolean[] mort = new boolean[n]; double[] nor = new double[n * 3];
            for (int i = 0; i < n; i++) { normale(p, c[i * 3], c[i * 3 + 1], c[i * 3 + 2], nor, i * 3); for (int k = 0; k < 3; k++) { suite[i * 3 + k] = tete[c[i * 3 + k]]; tete[c[i * 3 + k]] = i * 3 + k; } }
            int[] tri = new int[512], voisins = new int[512]; double[] w = new double[3]; int[] vu = new int[m], marque = {0};
            for (int tour = 0; tour < 6; tour++) { int faits = 0;
                for (int v = 0; v < m; v++) { if (bords != null) { boolean au = false; for (int x = 0; x < 3; x++) au |= Math.abs(p[v * 3 + x] - bords[x]) < .012 || Math.abs(p[v * 3 + x] - bords[x + 3]) < .012; if (au) continue; }
                    int k = 0, prec = -1; for (int e = tete[v]; e >= 0; e = suite[e]) { if (mort[e / 3]) { if (prec < 0) tete[v] = suite[e]; else suite[prec] = suite[e]; continue; } prec = e; if (k < 512) tri[k] = e / 3; k++; } if (k < 3 || k > 200) continue;
                    // ses côtés : un seul, il est au milieu d'un plat ; deux, sur une arête
                    int A = -1, B = -1; boolean trop = false; for (int i = 0; i < k && !trop; i++) { int f = tri[i]; if (vide(nor, f)) continue; if (A < 0) A = f; else if (!pareil(nor, f, A)) { if (B < 0) B = f; else if (!pareil(nor, f, B)) trop = true; } } if (trop || A < 0) continue;
                    int nv = 0; for (int i = 0; i < k; i++) for (int j = 0; j < 3; j++) { int u = c[tri[i] * 3 + j]; if (u == v) continue; boolean la = false; for (int x = 0; x < nv; x++) la |= voisins[x] == u; if (!la) voisins[nv++] = u; }
                    int bon = -1; double mieux = 1e18;
                    for (int x = 0; x < nv; x++) { int u = voisins[x]; double d = Math.pow(p[u * 3] - p[v * 3], 2) + Math.pow(p[u * 3 + 1] - p[v * 3 + 1], 2) + Math.pow(p[u * 3 + 2] - p[v * 3 + 2], 2); if (d >= mieux) continue;
                        if (B >= 0) { boolean a = false, b = false; for (int i = 0; i < k; i++) { int f = tri[i]; if (c[f * 3] != u && c[f * 3 + 1] != u && c[f * 3 + 2] != u || vide(nor, f)) continue; if (pareil(nor, f, A)) a = true; else b = true; } if (!a || !b || !droite(p, v, u, voisins, nv, nor, A, B)) continue; }
                        boolean ok = true;
                        for (int i = 0; i < k && ok; i++) { int f = tri[i]; int a = c[f * 3], b = c[f * 3 + 1], g = c[f * 3 + 2]; if (a == u || b == u || g == u) continue; normale(p, a == v ? u : a, b == v ? u : b, g == v ? u : g, w, 0); if (w[0] == 0 && w[1] == 0 && w[2] == 0) ok = false; else if (vide(nor, f)) ok = false; else ok = w[0] * nor[f * 3] + w[1] * nor[f * 3 + 1] + w[2] * nor[f * 3 + 2] > .9998; }
                        if (ok && communs(u, v, tete, suite, c, mort, vu, ++marque[0], voisins, nv) == 2) { bon = u; mieux = d; } }
                    if (bon < 0) continue; faits++;
                    for (int e = tete[v], s; e >= 0; e = s) { s = suite[e]; int f = e / 3; if (mort[f]) continue; if (c[f * 3] == bon || c[f * 3 + 1] == bon || c[f * 3 + 2] == bon) { mort[f] = true; continue; } c[e] = bon; suite[e] = tete[bon]; tete[bon] = e; } tete[v] = -1;
                }
                if (faits < m / 200) break; }
            int r = 0; for (boolean b : mort) if (!b) r++; float[] o = new float[r * 9]; int[] q = new int[r]; r = 0; for (int i = 0; i < n; i++) if (!mort[i]) { for (int k = 0; k < 9; k++) o[r * 9 + k] = (float) p[c[i * 3 + k / 3] * 3 + k % 3]; q[r++] = teintes[i]; } return new Peau(o, q, r);
        }
        private record Point(float x, float y, float z) { @Override public int hashCode() { int h = Float.floatToIntBits(x) * 0x9E3779B1 ^ Float.floatToIntBits(y) * 0x85EBCA77 ^ Float.floatToIntBits(z) * 0xC2B2AE3D; return h ^ h >>> 15; } }
        private static boolean vide(double[] n, int f) { return n[f * 3] == 0 && n[f * 3 + 1] == 0 && n[f * 3 + 2] == 0; }
        private boolean pareil(double[] n, int a, int b) { return teintes[a] == teintes[b] && n[a * 3] * n[b * 3] + n[a * 3 + 1] * n[b * 3 + 1] + n[a * 3 + 2] * n[b * 3 + 2] > .9998; }
        private static void normale(double[] p, int a, int b, int c, double[] n, int o) { double ux = p[b * 3] - p[a * 3], uy = p[b * 3 + 1] - p[a * 3 + 1], uz = p[b * 3 + 2] - p[a * 3 + 2], vx = p[c * 3] - p[a * 3], vy = p[c * 3 + 1] - p[a * 3 + 1], vz = p[c * 3 + 2] - p[a * 3 + 2], x = uy * vz - uz * vy, y = uz * vx - ux * vz, z = ux * vy - uy * vx, l = Math.sqrt(x * x + y * y + z * z); if (l < 1e-7) x = y = z = 0; else { x /= l; y /= l; z /= l; } n[o] = x; n[o + 1] = y; n[o + 2] = z; }
        /** Combien de voisins de v le sont aussi de u ; au passage, on oublie les triangles morts de u. -1 : trop entouré. */
        private static int communs(int u, int v, int[] tete, int[] suite, int[] c, boolean[] mort, int[] vu, int marque, int[] voisins, int nv) {
            for (int i = 0; i < nv; i++) if (voisins[i] != u) vu[voisins[i]] = marque; int n = 0, k = 0, prec = -1;
            for (int e = tete[u]; e >= 0; e = suite[e]) { int f = e / 3; if (mort[f]) { if (prec < 0) tete[u] = suite[e]; else suite[prec] = suite[e]; continue; } prec = e; if (++k > 60) return -1; for (int j = 0; j < 3; j++) { int x = c[f * 3 + j]; if (vu[x] == marque) { vu[x] = 0; n++; } } } return n;
        }
        /** L'arête où est v continue tout droit de l'autre côté : v ne marque pas un coin. */
        private static boolean droite(double[] p, int v, int u, int[] l, int n, double[] nor, int A, int B) {
            double x = p[u * 3] - p[v * 3], y = p[u * 3 + 1] - p[v * 3 + 1], z = p[u * 3 + 2] - p[v * 3 + 2], d = Math.sqrt(x * x + y * y + z * z); for (int f : new int[]{A, B}) if (Math.abs(x * nor[f * 3] + y * nor[f * 3 + 1] + z * nor[f * 3 + 2]) > 1e-3 * d) return false;
            for (int i = 0; i < n; i++) { double a = p[l[i] * 3] - p[v * 3], b = p[l[i] * 3 + 1] - p[v * 3 + 1], c = p[l[i] * 3 + 2] - p[v * 3 + 2]; if (a * x + b * y + c * z < -.99999 * d * Math.sqrt(a * a + b * b + c * c)) return true; } return false;
        }
        /** Pour l'imprimante, Z en haut : le y du jeu. */
        public byte[] stl() {
            var b = ByteBuffer.allocate(84 + 50 * n).order(ByteOrder.LITTLE_ENDIAN); b.position(80); b.putInt(n); float[] q = new float[9];
            for (int i = 0; i < n; i++) { for (int k = 0; k < 3; k++) { q[k * 3] = t[i * 9 + k * 3]; q[k * 3 + 1] = -t[i * 9 + k * 3 + 2]; q[k * 3 + 2] = t[i * 9 + k * 3 + 1]; }
                float ux = q[3] - q[0], uy = q[4] - q[1], uz = q[5] - q[2], vx = q[6] - q[0], vy = q[7] - q[1], vz = q[8] - q[2], nx = uy * vz - uz * vy, ny = uz * vx - ux * vz, nz = ux * vy - uy * vx; float s = (float) Math.sqrt(nx * nx + ny * ny + nz * nz); if (s == 0) s = 1; b.putFloat(nx / s).putFloat(ny / s).putFloat(nz / s); for (float f : q) b.putFloat(f); b.putShort((short) 0); }
            return b.array();
        }
    }
    private static final int[][] TETRAS = {{0, 1, 3, 7}, {0, 3, 2, 7}, {0, 2, 6, 7}, {0, 6, 4, 7}, {0, 4, 5, 7}, {0, 5, 1, 7}};
    /** @param pas la finesse des ronds, en mm @param max le nombre de points de grille au plus : au-delà, on grossit (les pixels, eux, restent exacts) */
    public Peau peau(double pas, int max) {
        if (pleins.isEmpty() && cases.isEmpty() && (pixels == null || pixels.vide())) return new Peau(new float[0], new int[0], 0); if (pixels != null) max = Math.min(max * 4, 40_000_000);
        var plans = List.of(new TreeSet<Double>(), new TreeSet<Double>(), new TreeSet<Double>()); double[] X = lignes(0, pas, plans.get(0)), Y = lignes(1, pas, plans.get(1)), Z = lignes(2, pas, plans.get(2)); while ((long) X.length * Y.length * Z.length > max && pas < 8) { pas *= 1.4; X = lignes(0, pas, plans.get(0)); Y = lignes(1, pas, plans.get(1)); Z = lignes(2, pas, plans.get(2)); }
        if (pixels == null || (long) X.length * Y.length * Z.length < 400_000) return tirer(X, Y, Z, plans).simplifier();
        // une grande grille : par blocs, ensemble ; les bords communs se calculent pareil des deux côtés, donc la peau reste fermée
        int c = 56; List<int[]> l = new ArrayList<>(); for (int z = 0; z < Z.length - 1; z += c) for (int y = 0; y < Y.length - 1; y += c) for (int x = 0; x < X.length - 1; x += c) l.add(new int[]{x, y, z}); double[] fX = X, fY = Y, fZ = Z; fixe = true;
        List<Peau> r = l.parallelStream().map(b -> { double[] a = part(fX, b[0], c), d = part(fY, b[1], c), e = part(fZ, b[2], c); return tirer(a, d, e, plans).simplifier(new double[]{a[0], d[0], e[0], a[a.length - 1], d[d.length - 1], e[e.length - 1]}); }).toList(); fixe = false;
        int n = 0; for (Peau q : r) n += q.n; float[] t = new float[n * 9]; int[] g = new int[n]; n = 0; for (Peau q : r) { System.arraycopy(q.t, 0, t, n * 9, q.n * 9); System.arraycopy(q.teintes, 0, g, n, q.n); n += q.n; } return new Peau(t, g, n).simplifier();
    }
    private static double[] part(double[] l, int a, int c) { return Arrays.copyOfRange(l, a, Math.min(l.length, a + c + 1)); }
    /** Chaque arête donne le même point quel que soit le bloc. */ private volatile boolean fixe;
    private Peau tirer(double[] X, double[] Y, double[] Z, List<TreeSet<Double>> plans) {
        int nx = X.length, ny = Y.length, nz = Z.length; int[] te = new int[nx * ny * nz]; float[] f = calculer(X, Y, Z, te); var s = new Sortie(this, plans); int[] c = new int[8]; double[][] p = new double[8][3];
        for (int z = 0; z < nz - 1; z++) for (int y = 0; y < ny - 1; y++) { int i = (z * ny + y) * nx; for (int x = 0; x < nx - 1; x++, i++) {
            boolean a = f[i] < 0; if (a == f[i + 1] < 0 && a == f[i + nx] < 0 && a == f[i + nx + 1] < 0 && a == f[i + nx * ny] < 0 && a == f[i + nx * ny + 1] < 0 && a == f[i + nx * ny + nx] < 0 && a == f[i + nx * ny + nx + 1] < 0) continue;
            for (int k = 0; k < 8; k++) { c[k] = i + (k & 1) + (k >> 1 & 1) * nx + (k >> 2) * nx * ny; p[k][0] = X[x + (k & 1)]; p[k][1] = Y[y + (k >> 1 & 1)]; p[k][2] = Z[z + (k >> 2)]; }
            for (int[] t : TETRAS) tetra(s, f, te, c, p, t);
        } }
        return new Peau(s.t, s.c, s.n);
    }
    /** Un cube de l'aperçu (a à c, en mm) : seulement ce qui passe par là. Sa clé dit s'il a changé. */
    public final class Tuile {
        final Volume v = new Volume(); final int[] a, c; public final String cle;
        public Tuile(int[] a, int[] c) {
            this.a = a; this.c = c; v.paroi = paroi; v.garde = garde; StringBuilder s = new StringBuilder().append(paroi); double m = paroi + 1.1; choisir(pleins, v.pleins, m, s); choisir(renforts, v.renforts, .6, s); choisir(cases, v.cases, .6, s); choisir(trous, v.trous, .6, s); if (garde != null) s.append('g').append(garde.b[1]);
            if (pixels != null) { v.pixels = pixels; s.append('p').append(pixels.version(a, c)); } cle = s.toString();
        }
        private void choisir(List<Forme> de, List<Forme> vers, double m, StringBuilder s) { s.append('|'); for (Forme f : de) { boolean la = true; for (int k = 0; k < 3; k++) la &= f.a[k] <= c[k] + m && f.b[k] >= a[k] - m; if (la) { vers.add(f); s.append(f.genre).append(f.axe).append(',').append(f.teinte).append(',').append(f.r); for (int k = 0; k < 3; k++) s.append(',').append(f.a[k]).append(',').append(f.b[k]); s.append(';'); } } }
        public Peau peau(double pas) {
            var plans = List.of(new TreeSet<Double>(), new TreeSet<Double>(), new TreeSet<Double>()); double[][] l = new double[3][];
            for (int k = 0; k < 3; k++) { double[] t = v.lignes(k, pas, plans.get(k), pixels == null ? null : pixels.plans(k, a, c)); double lo = a[k] == 0 ? -1 : a[k], hi = c[k]; if (hi >= MM(k)) hi += 1; double[] r = new double[t.length + 2]; int n = 0; r[n++] = lo; for (double x : t) if (x > lo + 1e-6 && x < hi - 1e-6) r[n++] = x; r[n++] = hi; l[k] = Arrays.copyOf(r, n); }
            return v.tirer(l[0], l[1], l[2], plans).simplifier(new double[]{l[0][0], l[1][0], l[2][0], l[0][l[0].length - 1], l[1][l[1].length - 1], l[2][l[2].length - 1]});
        }
        private int MM(int k) { return pixels == null ? taille : pixels.mm; }
    }
    /** Le côté du cube, pour les tuiles. */ public int taille = 128;
    /** Le premier point de matière sur ce rayon, et le côté de la face touchée ; null : rien. Voit tout : le dedans, la coupe, les trous. */
    public record Touche(double[] p, net.minecraft.core.Direction d) {}
    public Touche rayon(double[] o, double[] d) {
        double t0 = 0, t1 = 1e9; for (int i = 0; i < 3; i++) { if (Math.abs(d[i]) < 1e-9) { if (o[i] < -1 || o[i] > taille + 1) return null; continue; } double x = (-1 - o[i]) / d[i], y = (taille + 1 - o[i]) / d[i]; t0 = Math.max(t0, Math.min(x, y)); t1 = Math.min(t1, Math.max(x, y)); }
        for (double t = t0; t < t1; t += .3) { if (!dedans(o[0] + d[0] * t, o[1] + d[1] * t, o[2] + d[2] * t)) continue; double g = t - .3, h = t; for (int i = 0; i < 9; i++) { double m = (g + h) / 2; if (dedans(o[0] + d[0] * m, o[1] + d[1] * m, o[2] + d[2] * m)) h = m; else g = m; }
            double[] p = {o[0] + d[0] * h, o[1] + d[1] * h, o[2] + d[2] * h}; int k = -1; for (double e = .02; e < .6 && k < 0; e *= 2.4) for (int i = 0; i < 3; i++) { if (Math.abs(d[i]) < 1e-6 || k >= 0 && Math.abs(d[i]) <= Math.abs(d[k])) continue; double[] q = p.clone(); q[i] -= Math.signum(d[i]) * e; if (!dedans(q[0], q[1], q[2])) k = i; }
            if (k < 0) k = 0; return new Touche(p, net.minecraft.core.Direction.fromAxisAndDirection(net.minecraft.core.Direction.Axis.values()[k], d[k] > 0 ? net.minecraft.core.Direction.AxisDirection.NEGATIVE : net.minecraft.core.Direction.AxisDirection.POSITIVE)); }
        return null;
    }
    private static final class Sortie { float[] t = new float[9 << 12]; int[] c = new int[1 << 12]; int n; final float[] q = new float[12]; final List<TreeSet<Double>> plans; final Volume v;
        /** Arête → son point, en adressage ouvert. */ long[] cles = new long[1 << 16]; int[] ou = new int[1 << 16]; float[] points = new float[3 << 14]; int faits;
        int trouver(long k) { k++; int m = cles.length - 1, i = (int) (k * 0x9E3779B97F4A7C15L >>> 40) & m; while (cles[i] != 0) { if (cles[i] == k) return ou[i]; i = i + 1 & m; } if (faits * 3 > cles.length) { long[] c = cles; int[] o = ou; cles = new long[c.length * 2]; ou = new int[c.length * 2]; m = cles.length - 1; for (int j = 0; j < c.length; j++) if (c[j] != 0) { int q = (int) (c[j] * 0x9E3779B97F4A7C15L >>> 40) & m; while (cles[q] != 0) q = q + 1 & m; cles[q] = c[j]; ou[q] = o[j]; } i = (int) (k * 0x9E3779B97F4A7C15L >>> 40) & m; while (cles[i] != 0) i = i + 1 & m; } cles[i] = k; ou[i] = faits * 3; if (faits * 3 + 3 > points.length) points = Arrays.copyOf(points, points.length * 2); return -1 - 3 * faits++; }
        Sortie(Volume v, List<TreeSet<Double>> p) { this.v = v; plans = p; } }
    /** Chaque arête de la grille sert à plusieurs triangles : son point n'est cherché qu'une fois. */
    private static void bout(Sortie s, int o, float[] f, int[] c, double[][] p, int a, int b) { if (c[a] > c[b]) { int k = a; a = b; b = k; } int place = s.trouver((long) c[a] << 3 | (Integer.bitCount(a ^ b) == 3 ? 7 : a ^ b)); if (place >= 0) { System.arraycopy(s.points, place, s.q, o, 3); return; } double[] A = p[a], B = p[b]; double t = s.v.fixe ? .5 : f[c[a]] / (double) (f[c[a]] - f[c[b]]);
        // près d'une autre face, la moyenne se trompe : on cherche le vrai passage
        if (Math.abs(A[0] - B[0]) + Math.abs(A[1] - B[1]) + Math.abs(A[2] - B[2]) > .05) { boolean la = f[c[a]] < 0; double g = 0, d = 1; for (int i = 0; i < 7; i++) { double x = i == 0 ? Math.clamp(t, .05, .95) : (g + d) / 2; if (s.v.dedans(A[0] + (B[0] - A[0]) * x, A[1] + (B[1] - A[1]) * x, A[2] + (B[2] - A[2]) * x) == la) g = x; else d = x; } t = (g + d) / 2; }
        for (int i = 0; i < 3; i++) s.q[o + i] = caler(s.plans.get(i), p[a][i] + (p[b][i] - p[a][i]) * t); System.arraycopy(s.q, o, s.points, -1 - place, 3); }
    private static void tetra(Sortie s, float[] f, int[] te, int[] c, double[][] p, int[] t) {
        int m = 0; for (int i = 0; i < 4; i++) if (f[c[t[i]]] < 0) m |= 1 << i; if (m == 0 || m == 15) return; boolean inv = Integer.bitCount(m) == 3; int k = inv ? ~m & 15 : m; int teinte = te[c[t[Integer.numberOfTrailingZeros(m)]]]; float[] q = s.q;
        if (Integer.bitCount(k) == 1) { int a = Integer.numberOfTrailingZeros(k), n = 0; int[] o = new int[3]; for (int i = 0; i < 4; i++) if (i != a) o[n++] = i; if ((a & 1) != 0) { int x = o[0]; o[0] = o[1]; o[1] = x; }
            for (int i = 0; i < 3; i++) bout(s, i * 3, f, c, p, t[a], t[o[i]]); tri(s, q, 0, 3, 6, inv, teinte); return; }
        int a = Integer.numberOfTrailingZeros(k), b = 31 - Integer.numberOfLeadingZeros(k), n = 0; int[] o = new int[2]; for (int i = 0; i < 4; i++) if (i != a && i != b) o[n++] = i; boolean pair = ((a == 0 && b == 1) || (a == 1 && b == 2) || (a == 0 && b == 3) || (a == 2 && b == 3));
        bout(s, 0, f, c, p, t[a], t[o[0]]); bout(s, 3, f, c, p, t[a], t[o[1]]); bout(s, 6, f, c, p, t[b], t[o[1]]); bout(s, 9, f, c, p, t[b], t[o[0]]); tri(s, q, 0, 3, 6, !pair, teinte); tri(s, q, 0, 6, 9, !pair, teinte);
    }
    private static boolean meme(float[] q, int a, int b) { return q[a] == q[b] && q[a + 1] == q[b + 1] && q[a + 2] == q[b + 2]; }
    private static void tri(Sortie s, float[] q, int a, int b, int c, boolean inv, int teinte) {
        if (meme(q, a, b) || meme(q, b, c) || meme(q, a, c)) return; if (s.n == s.c.length) { s.c = Arrays.copyOf(s.c, s.n * 2); s.t = Arrays.copyOf(s.t, s.n * 18); } int o = s.n * 9; if (inv) { int k = b; b = c; c = k; }
        System.arraycopy(q, a, s.t, o, 3); System.arraycopy(q, b, s.t, o + 3, 3); System.arraycopy(q, c, s.t, o + 6, 3); s.c[s.n++] = teinte;
    }
}
