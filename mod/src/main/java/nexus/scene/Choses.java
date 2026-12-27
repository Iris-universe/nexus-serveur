package nexus.scene;

import java.nio.ByteBuffer;
import java.util.*;
import java.util.function.IntFunction;
import org.joml.*;
import org.joml.Math;

/**
 * Ce qui bouge librement dans un jeu en marche (message 5, docs/PROTOCOLE.md) : une chose a une place, un sens, une taille, une forme, et des os si elle en a.
 * Le même calcul que scene/src/choses.rs : on glisse d'une place connue à la suivante ; ce qui est solide se dessine là où ce sera quand nos pas arriveront, donc on tient dessus.
 */
public final class Choses {
    private static final int SOLIDE = 1, SAUTE = 2, REPART = 4, ECHELLE = 8, BOITE = 16, OSSEUX = 32, VITESSE = 64, MAX = 4096, OS = 64;
    /** Il faut connaître la place suivante pour y glisser. */ public static final double RETARD = .12;
    private static final class Vue { double h; int k; final Vector3f p = new Vector3f(), e = new Vector3f(1); final Quaternionf q = new Quaternionf(); float[] os = {}; Vue() {} Vue(Vue v) { e.set(v.e); os = v.os; } }
    private static final class Etre { int f, n; final ArrayDeque<Vue> l = new ArrayDeque<>(); double fin = 1e18; boolean solide; float[] bas = new float[3], haut = new float[3], v = new float[3]; final double[] ecart = new double[3]; Peintre.Mobile m;
        /** Là où elle sera à l'heure t, si elle continue. */ double[] a(double t) { Vue d = l.getLast(); double k = Math.clamp(0., .3, t - d.h); return new double[]{d.p.x + v[0] * k, d.p.y + v[1] * k, d.p.z + v[2] * k}; } }
    private final TreeMap<Integer, Etre> l = new TreeMap<>(); private double dernier; public long octets; public int recus;
    public void vider() { l.clear(); } public int combien() { return l.size(); }
    private static float[] f(ByteBuffer b, int n, float max) { float[] r = new float[n]; for (int i = 0; i < n; i++) { r[i] = b.getFloat(); if (!(Math.abs(r[i]) <= max)) throw new IllegalArgumentException("nombre"); } return r; }
    private static void q(ByteBuffer b, float[] r, int i) { float x = b.getShort() / 32767f, y = b.getShort() / 32767f, z = b.getShort() / 32767f, w = b.getShort() / 32767f, n = (float) java.lang.Math.sqrt(x * x + y * y + z * z + w * w); if (n < .1f) { x = y = z = 0; w = n = 1; } r[i] = x / n; r[i + 1] = y / n; r[i + 2] = z / n; r[i + 3] = w / n; }
    /** Sept nombres par os : sa place, son sens. */ private static float[] place(float[] os, int i) { int n = os.length / 7; if (i >= OS) throw new IllegalArgumentException("os"); if (i < n) return os; os = Arrays.copyOf(os, (i + 1) * 7); for (int k = n; k <= i; k++) os[k * 7 + 6] = 1; return os; }
    /** Après le 5. formes : combien de choses la scène connaît ; t : l'heure où se dessine ce qui est solide. */
    public void lire(ByteBuffer b, int formes, double t) {
        recus++; octets += b.remaining() + 1; double h = b.getDouble(); if (!Double.isFinite(h)) throw new IllegalArgumentException("heure"); float[] r = new float[4];
        for (int n = b.getShort() & 65535; n > 0; n--) {
            int id = b.getShort() & 65535, f = b.getShort() & 65535, k = b.get(); Vue avant = null; Etre e = l.get(id); if (f >= formes || e == null && l.size() >= MAX) throw new IllegalArgumentException("chose"); if (e == null || e.f != f || e.fin < 1e17) { e = new Etre(); e.f = f; } else avant = e.l.peekLast();
            float[] p = f(b, 3, 1e5f); q(b, r, 0); double[] x = avant != null && e.solide ? e.a(t) : null; Vue v = avant == null ? new Vue() : new Vue(avant); v.h = h; v.k = k; v.p.set(p); v.q.set(r[0], r[1], r[2], r[3]); if ((k & ECHELLE) != 0) v.e.set(f(b, 3, 1e4f)); if ((k & BOITE) != 0) { e.bas = f(b, 3, 1e4f); e.haut = f(b, 3, 1e4f); } if ((k & VITESSE) != 0) e.v = f(b, 3, 200); e.solide = (k & SOLIDE) != 0;
            if ((k & OSSEUX) != 0) { float[] o = v.os.clone(); for (int c = b.get() & 255; c > 0; c--) { int i = b.get() & 255; o = place(o, i); q(b, o, i * 7 + 3); } for (int c = b.get() & 255; c > 0; c--) { int i = b.get() & 255; float[] u = f(b, 3, 1e4f); o = place(o, i); System.arraycopy(u, 0, o, i * 7, 3); } v.os = o; }
            if (e.l.size() == 8) e.l.removeFirst(); e.l.add(v); e.n++; l.put(id, e); if (x != null) { double[] y = e.a(t); boolean loin = (k & SAUTE) != 0; for (int i = 0; i < 3; i++) { e.ecart[i] += x[i] - y[i]; loin |= Math.abs(e.ecart[i]) > 2; } if (loin) Arrays.fill(e.ecart, 0); }
        }
        for (int n = b.getShort() & 65535; n > 0; n--) { Etre e = l.get(b.getShort() & 65535); if (e != null) e.fin = h; }
    }
    /** À chaque image : les écarts se résorbent, ce qui est parti s'en va. */
    public void tour(double t, double dt) { double k = java.lang.Math.exp(-dt * 11); l.values().removeIf(e -> { for (int i = 0; i < 3; i++) e.ecart[i] *= k; return e.fin <= t - (e.solide ? 0 : RETARD); }); }
    public void tour(double t) { double m = Visite.maintenant(); tour(t, m - dernier); dernier = m; }
    /** Ce qui arrête ou porte un corps en p, à l'heure t. */
    public void solides(List<Pas.Boite> r, double[] p, double t) { for (Etre e : l.values()) { if (!e.solide || e.fin < 1e17) continue; double[] q = e.a(t), a = new double[3], b = new double[3]; boolean pres = true; for (int i = 0; i < 3; i++) { a[i] = q[i] + e.bas[i]; b[i] = q[i] + e.haut[i]; pres &= a[i] - 4 < p[i] && b[i] + 4 > p[i]; } if (pres) r.add(new Pas.Boite(a, b, Pas.MOBILE, new double[]{e.v[0], e.v[1], e.v[2]})); } }
    /** rangs : la forme de chaque sorte de chose ; formes : ce qu'elle est, ou null si elle n'est pas encore là. t : l'heure de la scène ; futur : celle de nos pas. */
    public void dessiner(double t, double futur, List<Integer> rangs, IntFunction<Forme> formes, List<Peintre.Mobile> r) {
        double q = t - RETARD; for (Etre e : l.values()) {
            Vue a = null, b = null; for (Vue x : e.l) if (x.h <= q) a = x; else { b = x; break; } if (a == null) { a = b; b = null; if (a.h - q > .06 && e.n == 1) continue; }
            float k = 0; if (b != null) { if ((b.k & SAUTE) == 0) { double de = (b.k & REPART) != 0 ? Math.max(a.h, b.h - .05) : a.h; k = (float) Math.clamp(0., 1., (q - de) / Math.max(b.h - de, 1e-6)); } } else b = a;
            int g = rangs.get(e.f); Forme f = formes.apply(g); if (f == null) continue; if (e.m == null) e.m = new Peintre.Mobile(); Peintre.Mobile m = e.m; m.forme = g; Vector3f p = new Vector3f(a.p).lerp(b.p, k), s = new Vector3f(a.e).lerp(b.e, k); if (e.solide) { double[] x = e.a(futur); p.set(x[0] + e.ecart[0], x[1] + e.ecart[1], x[2] + e.ecart[2]); }
            m.m.translationRotateScale(p, new Quaternionf(a.q).nlerp(b.q, k), s); m.echelle = Math.max(Math.abs(s.x), Math.max(Math.abs(s.y), Math.abs(s.z)));
            if (f.os.length > 0) { if (m.os == null || m.os.length != f.os.length * 12) m.os = new float[f.os.length * 12]; f.poser(a.os, b.os, k, m.os); } r.add(m);
        }
    }
}
