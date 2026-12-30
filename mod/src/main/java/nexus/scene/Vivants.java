package nexus.scene;

import com.google.gson.*;
import java.nio.ByteBuffer;
import java.util.*;
import org.joml.*;
import org.joml.Math;

/**
 * Ce qui vit dans une scène en volume : les corps à poses, ce qu'on tient, les gerbes d'éclats, les éclairs, les traits de foudre.
 * L'univers dit où ils sont ; entre deux nouvelles, on glisse d'une place et d'une pose à la suivante, un dixième de seconde en retard. Tout est borné.
 */
public final class Vivants {
    public static final int CORPS = 4096, GRAINS = 6000, ECLAIRS = 64, TRAITS = 64;
    /** Un modèle à dessiner : le mélange de deux poses. `fondu` : 1 plein, moins : transparent. */
    public static final class Pose { public int forme, a, b, peau; public float k, fondu = 1; public final Matrix4f m = new Matrix4f(); public final float[] lum = {1, 1, 1}; /** Qui c'est (-1 : un meuble), s'il vit, et où sont ses pieds sous sa place. */ public int id = -1; public boolean vit; public float bas; }
    /** Une lumière brève. */ public static final class Eclair { public double x, y, z; public float r, g, b, portee; }
    /** Un éclat : né en (x, y, z) à t0, il suit son élan et sa chute. */ public static final class Grain { public double x, y, z, t0; public float vx, vy, vz, chute, vie, ta, tb; public final float[] c0 = new float[4], c1 = new float[4]; public boolean lueur; }

    private static final class Etat { double h; float x, y, z, lacet, tangage, roulis; int pose, peau; final float[] lum = new float[3]; }
    private static final class Etre { final Etat[] l = new Etat[8]; int n, f, drapeaux; double fin = 1e18; float demi, bas, haut; double sx, sy, sz, reste; boolean suivi; Etat der() { return l[n - 1 & 7]; } }
    private final Map<Integer, Etre> etres = new HashMap<>(); private final List<Pose> poses = new ArrayList<>(), libres = new ArrayList<>(); private final List<Eclair> eclairs = new ArrayList<>(); private final List<double[]> breves = new ArrayList<>(), traits = new ArrayList<>(); private final ArrayDeque<Grain> grains = new ArrayDeque<>(); private final SplittableRandom hasard = new SplittableRandom(); private double avant;
    /** Ce qu'on tient, ou null. */ public Pose tenu; private double tenuDepuis; private int tenuAvant;
    public int combien() { return etres.size(); }
    public void oublier() { etres.clear(); poses.clear(); eclairs.clear(); breves.clear(); traits.clear(); grains.clear(); tenu = null; }

    // --- recevoir ------------------------------------------------------------------------------------------------------------
    /** 29 octets par corps : numéro, modèle, pose, peau, drapeaux, place, angles, lumière, boîte ; puis ceux qui sont partis. */
    void lire(ByteBuffer b, Scene s) {
        double h = b.getDouble(); if (!Double.isFinite(h)) throw new IllegalArgumentException("heure"); int n = b.getShort() & 65535;
        for (int i = 0; i < n; i++) {
            int id = b.getShort() & 65535, f = b.getShort() & 65535; Etat e = new Etat(); e.h = h; e.pose = b.get() & 255; e.peau = b.get() & 255; int d = b.get() & 255; e.x = b.getFloat(); e.y = b.getFloat(); e.z = b.getFloat(); float q = (float) (java.lang.Math.PI / 128); e.lacet = (b.get() & 255) * q; e.tangage = (b.get() & 255) * q; e.roulis = (b.get() & 255) * q; for (int k = 0; k < 3; k++) e.lum[k] = (b.get() & 255) / 255f; float demi = (b.get() & 255) / 32f, bas = b.get() / 32f, haut = (b.get() & 255) / 32f;
            if (!Float.isFinite(e.x + e.y + e.z) || Math.abs(e.x) > 1e5 || Math.abs(e.y) > 1e5 || Math.abs(e.z) > 1e5 || f >= s.corps.length || etres.size() >= CORPS && !etres.containsKey(id)) continue; Etre v = etres.get(id); if (v == null || v.fin < 1e17 || v.f != f) etres.put(id, v = new Etre()); v.f = f; v.l[v.n++ & 7] = e; v.drapeaux = d; v.demi = demi; v.bas = bas; v.haut = haut;
        }
        n = b.getShort() & 65535; for (int i = 0; i < n; i++) { Etre e = etres.get(b.getShort() & 65535); if (e != null) e.fin = h; }
    }
    private static float n(JsonArray a, int i, float max) { float x = a.get(i).getAsFloat(); if (!Float.isFinite(x)) throw new IllegalArgumentException("nombre"); return Math.clamp(-max, max, x); }
    private static double t(JsonArray a, int i) { double x = a.get(i).getAsDouble(); if (!Double.isFinite(x)) throw new IllegalArgumentException("heure"); return x; }
    /** g : gerbes [place, élan, hasard, chute, combien, vie, taille au début, à la fin, couleur, lueur, heure] ; l : éclairs [place, couleur, portée, durée, heure] ; b : traits [de, à, couleur, épaisseur, durée, heure]. */
    void evenement(JsonObject o, double ici) {
        if (o.has("g")) for (JsonElement e : o.getAsJsonArray("g")) { JsonArray a = e.getAsJsonArray(); int k = (int) n(a, 8, 400); float h = n(a, 6, 40), vie = Math.clamp(.05f, 6f, n(a, 9, 6)); double t0 = Math.max(t(a, 16), ici - .1); for (int i = 0; i < k; i++) { Grain g = nouveau(); g.x = n(a, 0, 1e5f); g.y = n(a, 1, 1e5f); g.z = n(a, 2, 1e5f); g.t0 = t0; boule(g, h); g.vx += n(a, 3, 60); g.vy += n(a, 4, 60); g.vz += n(a, 5, 60); g.chute = n(a, 7, 60); g.vie = vie * (.5f + .5f * (float) hasard.nextDouble()); g.ta = Math.abs(n(a, 10, 4)); g.tb = Math.abs(n(a, 11, 4)); float c = .7f + .3f * (float) hasard.nextDouble(); for (int j = 0; j < 3; j++) { g.c0[j] = n(a, 12 + j, 4) * c; g.c1[j] = g.c0[j] * .6f; } g.c0[3] = .95f; g.c1[3] = 0; g.lueur = a.get(15).getAsInt() != 0; } }
        if (o.has("l")) for (JsonElement e : o.getAsJsonArray("l")) { JsonArray a = e.getAsJsonArray(); if (breves.size() >= ECLAIRS) breves.removeFirst(); breves.add(new double[]{n(a, 0, 1e5f), n(a, 1, 1e5f), n(a, 2, 1e5f), n(a, 3, 8), n(a, 4, 8), n(a, 5, 8), Math.abs(n(a, 6, 40)), Math.clamp(.02f, 5f, n(a, 7, 5)), Math.max(t(a, 8), ici - .1)}); }
        if (o.has("b")) for (JsonElement e : o.getAsJsonArray("b")) { JsonArray a = e.getAsJsonArray(); if (traits.size() >= TRAITS) traits.removeFirst(); double[] r = new double[12]; for (int i = 0; i < 11; i++) r[i] = n(a, i, 1e5f); r[11] = Math.max(t(a, 11), ici - .1); r[10] = Math.min(Math.abs(r[10]), 3); traits.add(r); }
    }
    private Grain nouveau() { Grain g = grains.size() >= GRAINS ? grains.pollFirst() : new Grain(); grains.addLast(g); return g; }
    private void boule(Grain g, float h) { double x, y, z; do { x = hasard.nextDouble() * 2 - 1; y = hasard.nextDouble() * 2 - 1; z = hasard.nextDouble() * 2 - 1; } while (x * x + y * y + z * z > 1); g.vx = (float) x * h; g.vy = (float) y * h; g.vz = (float) z * h; }
    void tenir(JsonObject o, Scene s, double ici) {
        if (o.get("c").isJsonNull()) { tenu = null; return; } JsonObject c = o.getAsJsonObject("c"); int f = c.get("f").getAsInt(), p = c.get("pose").getAsInt(); if (f < 0 || f >= s.corps.length || p < 0 || p > 255) { tenu = null; return; } Pose q = tenu != null && tenu.forme == s.corps[f].forme() ? tenu : new Pose(); boolean neuf = q != tenu; q.forme = s.corps[f].forme();
        if (neuf) { q.a = q.b = p; tenuDepuis = 0; } else if (p != q.b) { q.a = q.b; q.b = p; tenuDepuis = ici; } JsonArray l = c.getAsJsonArray("lum"); for (int i = 0; i < 3; i++) q.lum[i] = Math.clamp(0f, 1f, l.get(i).getAsFloat() / 255); q.fondu = c.has("fondu") ? Math.clamp(.05f, 1f, c.get("fondu").getAsFloat()) : 1; tenu = q;
    }
    /** Ce qui barre la route, là où on le sait. */
    void solides(List<Pas.Boite> r, double[] p) { for (Etre e : etres.values()) { if ((e.drapeaux & 1) == 0 || e.fin < 1e17) continue; Etat q = e.der(); if (Math.abs(q.x - p[0]) > 5 || Math.abs(q.z - p[2]) > 5) continue; r.add(new Pas.Boite(new double[]{q.x - e.demi, q.y + e.bas, q.z - e.demi}, new double[]{q.x + e.demi, q.y + e.haut, q.z + e.demi}, 0, new double[3])); } }

    // --- à chaque image -----------------------------------------------------------------------------------------------------------
    private static float tour(float a, float b, float k) { return a + (float) java.lang.Math.IEEEremainder(b - a, java.lang.Math.PI * 2) * k; }
    private Pose prendre(int i) { if (libres.size() == i) libres.add(new Pose()); Pose p = libres.get(i); p.fondu = 1; p.id = -1; p.vit = false; p.bas = 0; return p; }
    /** Où en est chacun à l'heure t. */
    public void avancer(Scene s, double t) {
        poses.clear(); eclairs.clear(); double q = t - Visite.RETARD, dt = Math.max(0, Math.min(.1, t - avant)); avant = t; etres.values().removeIf(e -> e.fin <= q); int n = 0;
        for (Scene.Fixe x : s.fixes) { Pose p = prendre(n++); p.forme = s.corps[x.corps()].forme(); p.peau = x.peau(); double u = t / x.periode(); int k = (int) java.lang.Math.floor(u); p.a = x.pose() + java.lang.Math.floorMod(k, x.n()); p.b = x.pose() + java.lang.Math.floorMod(k + 1, x.n()); p.k = x.n() > 1 ? (float) (u - k) : 0; System.arraycopy(x.lum(), 0, p.lum, 0, 3); p.m.set(x.m()); if (s.corps[x.corps()].tourne()) p.m.rotateY((float) (t * 1.75 % 6.2831853)); poses.add(p); }
        for (var ee : etres.entrySet()) { Etre e = ee.getValue();
            Etat a = null, b = null; for (Etat x : e.l) if (x != null) { if (x.h <= q && (a == null || x.h > a.h)) a = x; if (x.h > q && (b == null || x.h < b.h)) b = x; } if (a == null) { if (e.n > 1 || b.h - q > Visite.RETARD * .5) continue; a = b; b = null; }
            float k = 0; if (b != null) { double de = Math.max(a.h, b.h - Visite.RETARD); float dx = b.x - a.x, dy = b.y - a.y, dz = b.z - a.z; if (dx * dx + dy * dy + dz * dz < 25) k = (float) Math.max(0, Math.min(1, (q - de) / Math.max(1e-6, b.h - de))); } else b = a;
            Scene.Vivant v = s.corps[e.f]; Pose p = prendre(n++); p.forme = v.forme(); p.a = a.pose; p.b = b.pose; p.k = k; p.peau = b.peau; p.id = ee.getKey(); p.vit = (e.drapeaux & 8) != 0; p.bas = e.bas; for (int i = 0; i < 3; i++) p.lum[i] = a.lum[i] + (b.lum[i] - a.lum[i]) * k; double x = a.x + (b.x - a.x) * k, y = a.y + (b.y - a.y) * k, z = a.z + (b.z - a.z) * k;
            p.m.translation((float) x, (float) y, (float) z).rotateY(v.tourne() ? (float) (t * 1.75 % 6.2831853) : tour(a.lacet, b.lacet, k)).rotateZ(tour(a.tangage, b.tangage, k)).rotateX(tour(a.roulis, b.roulis, k)); poses.add(p);
            if ((e.drapeaux & 32) != 0) eclair(x, y + .5, z, .5f, .55f, .8f, 7); if (v.lumiere() != null) { float[] c = v.lumiere(); eclair(x, y, z, c[0], c[1], c[2], c[3]); }
            if (v.trainee() != null) { Scene.Panache o = v.trainee(); double ex = x - e.sx, ey = y - e.sy, ez = z - e.sz, l = java.lang.Math.sqrt(ex * ex + ey * ey + ez * ez); if (e.suivi && l > 1e-4 && l < 8) { e.reste += l * o.debit(); int m = (int) Math.min(e.reste, 24); e.reste -= m; for (int i = 0; i < m; i++) { double w = (i + hasard.nextDouble()) / m; Grain g = nouveau(); g.x = e.sx + ex * w; g.y = e.sy + ey * w; g.z = e.sz + ez * w; g.t0 = t - dt * (1 - w); boule(g, o.hasard()); g.chute = o.gravite(); g.vie = o.vie() * (.6f + .4f * (float) hasard.nextDouble()); g.ta = o.taille()[0]; g.tb = o.taille()[1]; System.arraycopy(o.c0(), 0, g.c0, 0, 4); System.arraycopy(o.c1(), 0, g.c1, 0, 4); g.lueur = o.lueur(); } } e.suivi = true; e.sx = x; e.sy = y; e.sz = z; }
        }
        breves.removeIf(e -> t > e[8] + e[7]); for (double[] e : breves) { if (t < e[8]) continue; float k = (float) (1 - (t - e[8]) / e[7]); eclair(e[0], e[1], e[2], (float) e[3] * k, (float) e[4] * k, (float) e[5] * k, (float) e[6]); }
        grains.removeIf(g -> t > g.t0 + g.vie); traits.removeIf(e -> t > e[11] + e[10]); if (tenu != null) tenu.k = tenuDepuis == 0 ? 1 : (float) Math.max(0, Math.min(1, (t - tenuDepuis) * 10));
    }
    private void eclair(double x, double y, double z, float r, float g, float b, float portee) { if (eclairs.size() >= ECLAIRS) return; Eclair e = new Eclair(); e.x = x; e.y = y; e.z = z; e.r = r; e.g = g; e.b = b; e.portee = Math.max(.1f, portee); eclairs.add(e); }
    public List<Pose> poses() { return poses; } public List<Eclair> eclairs() { return eclairs; } public Collection<Grain> grains() { return grains; } public List<double[]> traits() { return traits; }
    /** Un corps vivant et où il se dessine : pour viser, dans les essais. */ public record Vu(int id, double x, double y, double z, double haut) {}
    public List<Vu> vus(double t) { List<Vu> r = new ArrayList<>(); double q = t - Visite.RETARD; etres.forEach((i, e) -> { if ((e.drapeaux & 8) == 0 || e.fin < 1e17) return; Etat a = null; for (Etat x : e.l) if (x != null && x.h <= q && (a == null || x.h > a.h)) a = x; if (a != null) r.add(new Vu(i, a.x, a.y, a.z, (e.bas + e.haut) / 2)); }); return r; }
}
