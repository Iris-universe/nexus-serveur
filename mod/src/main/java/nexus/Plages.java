package nexus;

import java.util.*;

/** Des numéros écrits en plages : a, b, c, d… veut dire de a à b et de c à d, bornes comprises, dans l'ordre, jamais collées ni croisées. Ne se modifie pas. */
final class Plages {
    static final long[] VIDE = {};
    static long[] de(long a, long b) { return b < a ? VIDE : new long[]{a, b}; }
    static long n(long[] p) { long n = 0; for (int i = 0; i < p.length; i += 2) n += p[i + 1] - p[i] + 1; return n; }
    /** Bien écrites ? Rien de ce qui vient d'ailleurs ne s'utilise sans ça. */
    static boolean bonnes(long[] p) { if (p.length == 0 || p.length % 2 != 0 || p.length > 8192) return false; for (int i = 0; i < p.length; i++) if (p[i] <= 0 || p[i] >= 1L << 60 || i > 0 && (i % 2 == 0 ? p[i] <= p[i - 1] + 1 : p[i] < p[i - 1])) return false; return true; }
    static long[] plus(long[] a, long[] b) {
        if (a.length == 0) return b; if (b.length == 0) return a; long[] r = new long[a.length + b.length]; int n = 0;
        for (int i = 0, j = 0; i < a.length || j < b.length; ) { long[] q = j >= b.length || i < a.length && a[i] <= b[j] ? a : b; int k = q == a ? i : j; if (q == a) i += 2; else j += 2; if (n > 0 && q[k] <= r[n - 1] + 1) r[n - 1] = Math.max(r[n - 1], q[k + 1]); else { r[n++] = q[k]; r[n++] = q[k + 1]; } }
        return n == r.length ? r : Arrays.copyOf(r, n);
    }
    static long[] moins(long[] a, long[] b) {
        if (a.length == 0 || b.length == 0) return a; long[] r = new long[a.length + b.length]; int n = 0, j = 0;
        for (int i = 0; i < a.length; i += 2) { long d = a[i]; while (j < b.length && b[j + 1] < d) j += 2; int k = j; for (; k < b.length && b[k] <= a[i + 1]; k += 2) { if (b[k] > d) { r[n++] = d; r[n++] = b[k] - 1; } d = b[k + 1] + 1; } if (d <= a[i + 1]) { r[n++] = d; r[n++] = a[i + 1]; } }
        return Arrays.copyOf(r, n);
    }
    static long[] commun(long[] a, long[] b) { return moins(a, moins(a, b)); }
    static long[] premiers(long[] a, long n) { if (n <= 0) return VIDE; for (int i = 0; i < a.length; i += 2) { long k = a[i + 1] - a[i] + 1; if (k >= n) { if (k == n && i + 2 == a.length) return a; long[] r = Arrays.copyOf(a, i + 2); r[i + 1] = a[i] + n - 1; return r; } n -= k; } return a; }
    static long[] derniers(long[] a, long n) { return moins(a, premiers(a, n(a) - n)); }
    static String texte(long[] p) { StringBuilder s = new StringBuilder(); for (int i = 0; i < p.length; i += 2) s.append(i > 0 ? "," : "").append(p[i]).append('-').append(p[i + 1]); return s.toString(); }

    /** À chaque numéro, une valeur ; les voisins qui ont la même se rangent ensemble. */
    static final class Carte<V> {
        record Bout<V>(long a, long b, V v) { long[] plage() { return de(a, b); } }
        final TreeMap<Long, Bout<V>> m = new TreeMap<>();
        void oter(long[] p) {
            for (int i = 0; i < p.length; i += 2) { long a = p[i], b = p[i + 1]; var x = m.floorEntry(a); if (x == null || x.getValue().b < a) x = m.higherEntry(a); while (x != null && x.getKey() <= b) { Bout<V> t = x.getValue(); m.remove(t.a); if (t.a < a) m.put(t.a, new Bout<>(t.a, a - 1, t.v)); if (t.b > b) m.put(b + 1, new Bout<>(b + 1, t.b, t.v)); x = m.higherEntry(t.a < a ? a : t.a); if (t.b > b) break; } }
        }
        void mettre(long[] p, V v) {
            oter(p); for (int i = 0; i < p.length; i += 2) { long a = p[i], b = p[i + 1]; var g = m.lowerEntry(a); if (g != null && g.getValue().b == a - 1 && g.getValue().v.equals(v)) { a = g.getKey(); m.remove(a); } var d = m.get(b + 1); if (d != null && d.v.equals(v)) { m.remove(b + 1); b = d.b; } m.put(a, new Bout<>(a, b, v)); }
        }
        /** Ces numéros, découpés selon leur valeur ; v null : inconnus. */
        List<Bout<V>> dans(long[] p) {
            List<Bout<V>> l = new ArrayList<>(); for (int i = 0; i < p.length; i += 2) { long a = p[i], b = p[i + 1]; var x = m.floorEntry(a); if (x == null || x.getValue().b < a) x = m.higherEntry(a); while (a <= b) { if (x == null || x.getKey() > b) { l.add(new Bout<>(a, b, null)); break; } Bout<V> t = x.getValue(); if (t.a > a) l.add(new Bout<>(a, t.a - 1, null)); l.add(new Bout<>(Math.max(a, t.a), Math.min(b, t.b), t.v)); a = t.b + 1; x = m.higherEntry(t.a); } } return l;
        }
        List<Bout<V>> tout() { return List.copyOf(m.values()); }
    }
    private Plages() {}
}
