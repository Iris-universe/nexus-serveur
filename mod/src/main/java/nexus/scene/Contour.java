package nexus.scene;

import java.util.*;

/**
 * Le bord d'un passage, de n'importe quelle forme : des points en mètres, x vers la droite de la porte, y depuis son sol. Une donnée, écrite dans une phrase courte :
 * « faille:GRAINE » (une déchirure, différente à chaque graine et la même pour tous), ou « x,y x,y … » (un contour dessiné par un univers ; « GRAINE|x,y … » en distingue deux du même dessin).
 * Il s'ouvre et se ferme : chaque point part de sa racine, sur la fissure. Sans rien de Minecraft ni de la carte graphique.
 */
public final class Contour {
    public static final int MAX = 64, LONG = 1024; /** Le contour d'une faille : rangées de points de chaque côté de la fissure. */ private static final int RANGS = 15;
    /** Les points, dans le sens inverse des aiguilles ; d'où part chacun ; et les triangles qui le remplissent, valables à toutes les ouvertures. */ public final float[] xy, racine; public final int[] triangles;
    /** Demi-largeur et hauteur du passage. */ public final float moitie, haut; public final long graine;
    /** La fissure, de bas en haut : x, y. */ final float[] epine;
    /** Une fêlure qui part du bord : le point du contour où elle commence (-1 : ailleurs), ses points, et le moment où elle naît (0 à 1). */ record Branche(int bord, float[] xy, float ne, float fin) {} final List<Branche> branches = new ArrayList<>();
    /** Les morceaux d'image qui se décollent : trois points chacun. */ final List<float[]> eclats = new ArrayList<>();

    public static String faille(long graine) { return "faille:" + graine; }
    /** null : ce n'est pas un contour. */
    public static Contour lire(String s) {
        if (s == null || s.isEmpty() || s.length() > LONG) return null; synchronized (CONNUS) { if (CONNUS.containsKey(s)) return CONNUS.get(s); Contour c = null; try { c = Trou.est(s) ? new Contour(points(Trou.cercle(s))) : s.startsWith("faille:") ? new Contour(Long.parseLong(s.substring(7))) : new Contour(points(s.substring(s.indexOf('|') + 1))); } catch (IllegalArgumentException e) { /* pas un contour */ } CONNUS.put(s, c); return c; }
    }
    private static final Map<String, Contour> CONNUS = new LinkedHashMap<>(16, .75f, true) { @Override protected boolean removeEldestEntry(Map.Entry<String, Contour> e) { return size() > 64; } };
    private static float[] points(String s) {
        String[] m = s.trim().split("\\s+"); if (m.length < 3 || m.length > MAX) throw new IllegalArgumentException("points"); float[] r = new float[m.length * 2];
        for (int i = 0; i < m.length; i++) { int k = m[i].indexOf(','); if (k < 1) throw new IllegalArgumentException("point"); r[i * 2] = Float.parseFloat(m[i].substring(0, k)); r[i * 2 + 1] = Float.parseFloat(m[i].substring(k + 1)); if (!(Math.abs(r[i * 2]) <= 8 && r[i * 2 + 1] >= -1 && r[i * 2 + 1] <= 8)) throw new IllegalArgumentException("trop grand"); }
        for (int n = m.length, i = 0; i < n; i++) for (int j = i + 2; j < n; j++) if ((j + 1) % n != i && coupe(r, i, (i + 1) % n, j, (j + 1) % n)) throw new IllegalArgumentException("il se croise");
        double a = aire(r); if (Math.abs(a) < .5) throw new IllegalArgumentException("trop petit"); if (a < 0) for (int i = 0, j = m.length - 1; i < j; i++, j--) for (int q = 0; q < 2; q++) { float t = r[i * 2 + q]; r[i * 2 + q] = r[j * 2 + q]; r[j * 2 + q] = t; } return r;
    }
    private static double aire(float[] p) { double a = 0; for (int n = p.length / 2, i = 0, j = n - 1; i < n; j = i++) a += (double) p[j * 2] * p[i * 2 + 1] - (double) p[i * 2] * p[j * 2 + 1]; return a / 2; }
    private static double cote(float[] p, int a, int b, int c) { return (double) (p[b * 2] - p[a * 2]) * (p[c * 2 + 1] - p[a * 2 + 1]) - (double) (p[b * 2 + 1] - p[a * 2 + 1]) * (p[c * 2] - p[a * 2]); }
    private static boolean coupe(float[] p, int a, int b, int c, int d) { return cote(p, a, b, c) * cote(p, a, b, d) <= 0 && cote(p, c, d, a) * cote(p, c, d, b) <= 0; }

    /** Dessiné par un univers : il s'ouvre depuis son axe. */
    private Contour(float[] p) {
        xy = p; graine = Arrays.hashCode(p); int n = p.length / 2; float g = 1e9f, d = -1e9f, h = -1e9f, b = 1e9f; for (int i = 0; i < n; i++) { g = Math.min(g, p[i * 2]); d = Math.max(d, p[i * 2]); b = Math.min(b, p[i * 2 + 1]); h = Math.max(h, p[i * 2 + 1]); }
        moitie = (d - g) / 2; haut = h; float m = (g + d) / 2; racine = p.clone(); for (int i = 0; i < n; i++) racine[i * 2] = m; List<Integer> l = new ArrayList<>(), t = new ArrayList<>(); for (int i = 0; i < n; i++) l.add(i);
        for (int tours = 0; l.size() > 3 && tours < n * n; tours++) { int k = tours % l.size(), a = l.get((k + l.size() - 1) % l.size()), o = l.get(k), c = l.get((k + 1) % l.size()); if (cote(p, a, o, c) <= 0) continue; boolean vide = true; for (int q : l) if (q != a && q != o && q != c && cote(p, a, o, q) >= 0 && cote(p, o, c, q) >= 0 && cote(p, c, a, q) >= 0) { vide = false; break; } if (vide) { t.addAll(List.of(a, o, c)); l.remove(k); } }
        if (l.size() != 3) throw new IllegalArgumentException("contour"); t.addAll(l); triangles = t.stream().mapToInt(x -> x).toArray(); Random r = new Random(graine); epine = new float[20]; for (int i = 0; i < 10; i++) { epine[i * 2] = m + (i % 9 == 0 ? 0 : (i % 2 * 2 - 1) * .06f * r.nextFloat()); epine[i * 2 + 1] = b + (h - b) * i / 9; } feler(r); for (int i = 0; i < triangles.length; i += 3) briser(r, p[triangles[i] * 2], p[triangles[i] * 2 + 1], p[triangles[i + 1] * 2], p[triangles[i + 1] * 2 + 1], p[triangles[i + 2] * 2], p[triangles[i + 2] * 2 + 1], 2);
    }
    /** Une déchirure : une fissure en zigzag, et de chaque côté des dents irrégulières. Assez large au milieu et près du sol pour y passer. */
    private Contour(long g) {
        graine = g; Random r = new Random(g * 0x9E3779B97F4A7C15L ^ 0x5DEECE66DL); int n = RANGS; float h = 2.42f, pente = (r.nextFloat() - .5f) * .3f; epine = new float[n * 2]; float[] d = new float[n * 2], l = new float[n * 2];
        // des rangées inégales, et des dents qui n'alternent pas toujours : rien de régulier
        float[] us = new float[n]; for (int i = 1; i < n; i++) us[i] = us[i - 1] + .45f + 1.3f * r.nextFloat() * r.nextFloat() + .25f * r.nextFloat(); boolean[] dehors = {r.nextBoolean(), r.nextBoolean()}; float s = 1;
        for (int i = 0; i < n; i++) {
            float u = us[i] / us[n - 1], ecart = h * Math.min(i == 0 ? 1 : u - us[i - 1] / us[n - 1], i == n - 1 ? 1 : us[i + 1] / us[n - 1] - u), bout = Math.min(1, Math.min(u, 1 - u) * 5), e = i == 0 || i == n - 1 ? 0 : (float) Math.pow(Math.sin(Math.PI * Math.pow(u, .8)), .5); if (r.nextInt(4) > 0) s = -s;
            epine[i * 2] = pente * (u - .5f) + s * bout * (.02f + .09f * r.nextFloat()); epine[i * 2 + 1] = i == 0 ? -.04f : u * h;
            for (int c = 0; c < 2; c++) { float[] q = c == 0 ? d : l; if (r.nextInt(4) > 0) dehors[c] = !dehors[c]; float f = r.nextFloat(), w = e * (dehors[c] ? .56f + .26f * f * f + (r.nextInt(5) == 0 ? .16f * bout : 0) : .4f + .16f * f); q[i * 2] = epine[i * 2] * (e == 0 ? 1 : .5f) + (c == 0 ? w : -w); q[i * 2 + 1] = e == 0 ? epine[i * 2 + 1] : Math.clamp(epine[i * 2 + 1] + (r.nextFloat() - .5f) * ecart * .8f, -.04f, h); }
        }
        int m = 2 * n - 2; xy = new float[m * 2]; racine = new float[m * 2]; for (int i = 0; i < m; i++) { int q = i < n ? i : m - i; float[] c = i < n ? d : l; xy[i * 2] = c[q * 2]; xy[i * 2 + 1] = c[q * 2 + 1]; racine[i * 2] = epine[q * 2]; racine[i * 2 + 1] = epine[q * 2 + 1]; }
        List<Integer> t = new ArrayList<>(); for (int i = 0; i < n - 1; i++) { int a = i == 0 ? 0 : m - i, b = i, c = i + 1, e = i + 1 == n - 1 ? n - 1 : m - i - 1; if (a != b) t.addAll(List.of(a, b, c)); if (c != e) t.addAll(List.of(a, c, e)); } triangles = t.stream().mapToInt(x -> x).toArray(); moitie = .6f; haut = h; feler(r);
        for (int i = 0; i < n - 1; i++) for (float[] q : new float[][]{d, l}) { float mx = (epine[i * 2] + q[i * 2 + 2]) / 2, my = (epine[i * 2 + 1] + q[i * 2 + 3]) / 2; float[][] c = {{epine[i * 2], epine[i * 2 + 1]}, {q[i * 2], q[i * 2 + 1]}, {q[i * 2 + 2], q[i * 2 + 3]}, {epine[i * 2 + 2], epine[i * 2 + 3]}}; for (int k = 0; k < 4; k++) { float[] a = c[k], b = c[(k + 1) % 4]; eclat(mx, my, a[0], a[1], b[0], b[1]); } }
    }
    private void eclat(float... p) { if (Math.abs((p[2] - p[0]) * (p[5] - p[1]) - (p[3] - p[1]) * (p[4] - p[0])) > .004f) eclats.add(p); }
    private void briser(Random r, float ax, float ay, float bx, float by, float cx, float cy, int k) { float ab = (bx - ax) * (bx - ax) + (by - ay) * (by - ay), bc = (cx - bx) * (cx - bx) + (cy - by) * (cy - by), ca = (ax - cx) * (ax - cx) + (ay - cy) * (ay - cy); if (k == 0 || Math.max(ab, Math.max(bc, ca)) < .15f) { eclat(ax, ay, bx, by, cx, cy); return; } if (bc > ab && bc >= ca) { briser(r, bx, by, cx, cy, ax, ay, k); return; } if (ca > ab) { briser(r, cx, cy, ax, ay, bx, by, k); return; } float f = .35f + .3f * r.nextFloat(), mx = ax + (bx - ax) * f, my = ay + (by - ay) * f; briser(r, ax, ay, mx, my, cx, cy, k - 1); briser(r, mx, my, bx, by, cx, cy, k - 1); }
    /** Les fêlures : elles partent du bord, vers le dehors, et se divisent. */
    private void feler(Random r) {
        int n = xy.length / 2; float my = haut / 2; for (int k = 0, N = 9 + r.nextInt(4); k < N; k++) { int b = (int) ((k + r.nextFloat() * .7f) * n / N) % n; double a = Math.atan2(xy[b * 2 + 1] - my, xy[b * 2] == racine[b * 2] ? .01f : (xy[b * 2] - racine[b * 2]) * 2.2f) + (r.nextFloat() - .5f) * .9; float ne = .15f + .5f * Math.abs(racine[b * 2 + 1] - my) / my; branche(r, b, 0, 0, a, .16f + .3f * r.nextFloat(), ne, 2); }
    }
    private void branche(Random r, int bord, float x, float y, double a, float l, float ne, int reste) {
        int n = 3 + r.nextInt(2); float[] p = new float[n * 2]; p[0] = x; p[1] = y; for (int i = 1; i < n; i++) { double b = a + (i % 2 * 2 - 1) * (.25 + .5 * r.nextFloat()); x += (float) Math.cos(b) * l / (n - 1) * 1.6f; y += (float) Math.sin(b) * l / (n - 1) * 1.6f; p[i * 2] = x; p[i * 2 + 1] = y; } float fin = Math.min(1, ne + .3f); branches.add(new Branche(bord, p, ne, fin));
        if (reste > 0 && r.nextInt(3) > 0) { int i = 1 + r.nextInt(n - 1); branche(r, bord, p[i * 2], p[i * 2 + 1], a + (r.nextBoolean() ? .9 : -.9), l * .6f, ne + (fin - ne) * i / (n - 1), reste - 1); }
    }
    /** La plus petite moitié de rectangle, autour de ce milieu, qui le contient. */
    public float large() { float m = 0; for (int i = 0; i < xy.length; i += 2) m = Math.max(m, Math.abs(xy[i])); return m * 1.02f; } public float haute(double milieu) { float m = 0; for (int i = 1; i < xy.length; i += 2) m = Math.max(m, (float) Math.abs(xy[i] - milieu)); return m * 1.02f; }
    /** Le bord, ouvert à k (0 : la fissure seule, 1 : en grand). */
    public float[] a(float k, float[] r) { if (r == null || r.length != xy.length) r = new float[xy.length]; for (int i = 0; i < r.length; i++) r[i] = racine[i] + (xy[i] - racine[i]) * k; return r; }
    /** Ce point est-il dans le passage grand ouvert ? */
    public boolean contient(double x, double y) { boolean d = false; for (int n = xy.length / 2, i = 0, j = n - 1; i < n; j = i++) if (xy[i * 2 + 1] > y != xy[j * 2 + 1] > y && x < (xy[j * 2] - xy[i * 2]) * (y - xy[i * 2 + 1]) / (xy[j * 2 + 1] - xy[i * 2 + 1]) + xy[i * 2]) d = !d; return d; }
}
