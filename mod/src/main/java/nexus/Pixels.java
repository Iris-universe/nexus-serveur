package nexus;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.atomic.AtomicLong;
import java.util.zip.*;

/**
 * Ce qu'on a ajouté, retiré ou peint pixel par pixel, 1 mm chacun, par-dessus les formes d'un dessin. Rangé en briques de 16³ partagées entre les copies :
 * annuler ne coûte rien, et on sait quelles briques ont changé. Par case : 0 rien, 1 à 16 ajouté (sa couleur), RETIRE, PEINT + couleur.
 */
public final class Pixels {
    public static final int B = 16; public static final byte RETIRE = -1, PEINT = 32; /** Ce qui voyage, une fois serré. */ static final int TEXTE_MAX = 38_000;
    public final int mm, n; private final byte[][] b; private final boolean[] aMoi; private final long[] version; private String texte; private boolean[][] plans; private static final AtomicLong COMPTE = new AtomicLong();
    public Pixels(int mm) { this.mm = mm; n = (mm + B - 1) / B; b = new byte[n * n * n][]; aMoi = new boolean[b.length]; version = new long[b.length]; }

    private int i(int x, int y, int z) { return ((y >> 4) * n + (z >> 4)) * n + (x >> 4); }
    private static int c(int x, int y, int z) { return (y & 15) << 8 | (z & 15) << 4 | x & 15; }
    boolean dans(int x, int y, int z) { return (x | y | z) >= 0 && x < mm && y < mm && z < mm; }
    public byte get(int x, int y, int z) { if (!dans(x, y, z)) return 0; byte[] q = b[i(x, y, z)]; return q == null ? 0 : q[c(x, y, z)]; }
    /** En mm. */ byte en(double x, double y, double z) { return get((int) Math.floor(x), (int) Math.floor(y), (int) Math.floor(z)); }
    public void poser(int x, int y, int z, byte v) {
        if (!dans(x, y, z)) return; int i = i(x, y, z), c = c(x, y, z); byte[] q = b[i]; if ((q == null ? 0 : q[c]) == v) return; if (q == null) { q = b[i] = new byte[B * B * B]; aMoi[i] = true; } else if (!aMoi[i]) { q = b[i] = q.clone(); aMoi[i] = true; }
        q[c] = v; version[i] = COMPTE.incrementAndGet(); texte = null; plans = null;
    }
    public Pixels copie() { Pixels p = new Pixels(mm); System.arraycopy(b, 0, p.b, 0, b.length); System.arraycopy(version, 0, p.version, 0, b.length); Arrays.fill(aMoi, false); p.texte = texte; p.plans = plans; return p; }
    public boolean vide() { for (byte[] q : b) if (q != null) for (byte v : q) if (v != 0) return false; return true; }
    /** Change dès qu'un pixel change dans ce morceau, ou dans la couche qui le suit (l'aperçu y cherche ses bords). */
    long version(int[] a, int[] c) {
        long h = 17; for (int y = a[1] >> 4; y < c[1] + 15 >> 4; y++) for (int z = a[2] >> 4; z < c[2] + 15 >> 4; z++) for (int x = a[0] >> 4; x < c[0] + 15 >> 4; x++) h = h * 1_000_003 + version[(y * n + z) * n + x];
        for (int i = a[0]; i <= c[0]; i++) for (int j = a[1]; j <= c[1]; j++) h = h * 31 + get(i, j, c[2]); for (int i = a[0]; i <= c[0]; i++) for (int j = a[2]; j <= c[2]; j++) h = h * 31 + get(i, c[1], j); for (int i = a[1]; i <= c[1]; i++) for (int j = a[2]; j <= c[2]; j++) h = h * 31 + get(c[0], i, j); return h;
    }

    interface Case { void voir(int x, int y, int z, byte v); }
    void chaque(Case f) { for (int i = 0; i < b.length; i++) { byte[] q = b[i]; if (q == null) continue; int X = i % n * B, Z = i / n % n * B, Y = i / n / n * B; for (int c = 0; c < q.length; c++) if (q[c] != 0) f.voir(X + (c & 15), Y + (c >> 8), Z + (c >> 4 & 15), q[c]); } }
    /** Décalé dans un cube d'une autre taille ; null : quelque chose n'y tient pas. */
    Pixels ailleurs(int t, int dx, int dy, int dz) { Pixels p = new Pixels(t); boolean[] sort = {false}; chaque((x, y, z, v) -> { if (p.dans(x + dx, y + dy, z + dz)) p.poser(x + dx, y + dy, z + dz, v); else if (v > 0 && v < PEINT) sort[0] = true; }); return sort[0] ? null : p; }
    /** Une seule couleur, sans peinture : la même forme donne les mêmes octets. */
    Pixels nus() { Pixels p = copie(); chaque((x, y, z, v) -> { if (v > 1) p.poser(x, y, z, v >= PEINT ? 0 : (byte) 1); }); return p; }
    /** L'autre moitié devient pareille. */
    public void refleter() { Pixels p = copie(); p.chaque((x, y, z, v) -> { if (get(mm - 1 - x, y, z) == 0) poser(mm - 1 - x, y, z, v); }); }
    /** Ce qui est ajouté, le plus loin de chaque côté ; null : rien. */
    int[][] bornes() { int[][] r = {{mm, mm, mm}, {0, 0, 0}}; chaque((x, y, z, v) -> { if (v > 0 && v < PEINT) { int[] c = {x, y, z}; for (int k = 0; k < 3; k++) { r[0][k] = Math.min(r[0][k], c[k]); r[1][k] = Math.max(r[1][k], c[k] + 1); } } }); return r[1][0] == 0 ? null : r; }
    /** Sur cet axe, les plans (en mm) où un pixel diffère de son voisin. */
    boolean[] plans(int k) { boolean[][] p = plans; if (p == null) { p = new boolean[3][]; int[] a = {0, 0, 0}, c = {mm, mm, mm}; for (int i = 0; i < 3; i++) p[i] = plans(i, a, c); plans = p; } return p[k]; }
    /** Les mêmes, vus seulement dans cette zone. */
    boolean[] plans(int k, int[] a, int[] c) {
        boolean[] r = new boolean[mm + 1]; int s = k == 0 ? 1 : k == 1 ? 256 : 16; int[] p = new int[3];
        for (p[1] = Math.max(0, a[1]) & ~15; p[1] < Math.min(mm, c[1] + 1); p[1] += B) for (p[2] = Math.max(0, a[2]) & ~15; p[2] < Math.min(mm, c[2] + 1); p[2] += B) for (p[0] = Math.max(0, a[0]) & ~15; p[0] < Math.min(mm, c[0] + 1); p[0] += B) {
            byte[] q = b[i(p[0], p[1], p[2])], v = null; int bord = p[k] + B; boolean fin = bord >= mm; if (!fin) { int[] o = p.clone(); o[k] = bord; v = b[i(o[0], o[1], o[2])]; } if (q == null && v == null) { continue; }
            int[] lo = new int[3], hi = new int[3]; for (int i = 0; i < 3; i++) { lo[i] = Math.max(0, a[i] - p[i]); hi[i] = Math.min(B, c[i] + 1 - p[i]); }
            for (int y = lo[1]; y < hi[1]; y++) for (int z = lo[2]; z < hi[2]; z++) for (int x = lo[0]; x < hi[0]; x++) { int m = y << 8 | z << 4 | x, d = k == 0 ? x : k == 1 ? y : z, P = p[k] + d; if (r[P + 1] && (P > 0 || r[0])) continue; int ici = q == null ? 0 : q[m], la = d < 15 ? q == null ? 0 : q[m + s] : v == null ? 0 : v[m - 15 * s]; if (ici != la) r[P + 1] = true; if (P == 0 && ici != 0) r[0] = true; }
        } return r;
    }

    /** Des pixels ajoutés qui ne touchent rien par une face : un milieu ; null : tout tient. seuls : il n'y a pas de forme dessous, un seul bloc suffit. matiere : la forme sans eux est pleine en ce point. */
    double[] flottant(boolean seuls, java.util.function.Predicate<double[]> matiere) {
        BitSet vu = new BitSet(mm * mm * mm); int[] file = new int[1024]; double[] p = new double[3];
        for (int i = 0; i < b.length; i++) { byte[] q = b[i]; if (q == null) continue; int X = i % n * B, Z = i / n % n * B, Y = i / n / n * B;
            for (int c = 0; c < q.length; c++) { if (q[c] <= 0 || q[c] >= PEINT) continue; int k0 = ((Y + (c >> 8)) * mm + Z + (c >> 4 & 15)) * mm + X + (c & 15); if (vu.get(k0)) continue; int a = 0, f = 0; file[f++] = k0; vu.set(k0); boolean tient = false;
                while (a < f) { int k = file[a++], x = k % mm, z = k / mm % mm, y = k / mm / mm; for (int o = 0; o < 9 && !tient; o++) { p[0] = x + (o == 8 ? .5 : (o & 1) == 0 ? .1 : .9); p[1] = y + (o == 8 ? .5 : (o & 2) == 0 ? .1 : .9); p[2] = z + (o == 8 ? .5 : (o & 4) == 0 ? .1 : .9); tient = matiere.test(p); }   // à moitié dans un arrondi, il y tient
                    for (var d : net.minecraft.core.Direction.values()) { int u = x + d.getStepX(), v = y + d.getStepY(), w = z + d.getStepZ(); if (!dans(u, v, w)) continue; byte e = get(u, v, w); if (e > 0 && e < PEINT) { int g = (v * mm + w) * mm + u; if (!vu.get(g)) { vu.set(g); if (f == file.length) file = Arrays.copyOf(file, f * 2); file[f++] = g; } } else if (!tient && e != RETIRE) { p[0] = x + .5 + d.getStepX() * .56; p[1] = y + .5 + d.getStepY() * .56; p[2] = z + .5 + d.getStepZ() * .56; tient = matiere.test(p); } } }
                if (!tient && (!seuls || f < vuTout())) return new double[]{k0 % mm + .5, k0 / mm / mm + .5, k0 / mm % mm + .5}; }
        } return null;
    }
    /** Combien sont ajoutés : s'ils sont seuls et d'un bloc, ils sont la pièce. */
    int vuTout() { int[] t = {0}; chaque((x, y, z, v) -> { if (v > 0 && v < PEINT) t[0]++; }); return t[0]; }

    // --- voyager : des plages « valeur, combien de fois », serrées, en base 64 ---------------------------------------------------------------------
    String texte() {
        if (texte != null) return texte; var s = new ByteArrayOutputStream(); int v = 0, k = 0; for (byte[] q : b) { if (q == null) { if (v != 0) { plage(s, v, k); v = 0; k = 0; } k += B * B * B; continue; } for (byte x : q) { if (x != v) { plage(s, v, k); v = x; k = 0; } k++; } } if (v != 0) plage(s, v, k);
        var d = new Deflater(9); var o = new ByteArrayOutputStream(); try (var z = new DeflaterOutputStream(o, d)) { z.write(s.toByteArray()); } catch (IOException e) { throw new UncheckedIOException(e); } finally { d.end(); } return texte = Base64.getEncoder().withoutPadding().encodeToString(o.toByteArray());
    }
    private static void plage(ByteArrayOutputStream s, int v, int k) { if (k == 0) return; s.write(v); while (k > 127) { s.write(k & 127 | 128); k >>>= 7; } s.write(k); }
    static Pixels lire(String t, int mm, int couleurs) {
        Croquis.exiger(t.length() <= TEXTE_MAX, "trop de détails"); Pixels p = new Pixels(mm); byte[] j; int max = p.b.length * B * B * B;
        try (var z = new InflaterInputStream(new ByteArrayInputStream(Base64.getDecoder().decode(t)))) { j = z.readNBytes(1 << 21); Croquis.exiger(j.length < 1 << 21, "pixels"); } catch (IOException | IllegalArgumentException e) { throw new IllegalStateException("plan : pixels illisibles", e); }
        int a = 0, c = 0; while (a < j.length) { byte v = j[a++]; long k = 0; int s = 0; while (true) { Croquis.exiger(a < j.length && s < 28, "pixels"); byte q = j[a++]; k |= (long) (q & 127) << s; s += 7; if (q >= 0) break; }
            Croquis.exiger(k > 0 && c + k <= max && (v == 0 || v == RETIRE || v >= 1 && v <= couleurs || v > PEINT && v <= PEINT + couleurs), "pixels"); if (v == 0) { c += (int) k; continue; }
            for (int f = c + (int) k; c < f; ) { int i = c >> 12, d = c & 4095, e = Math.min(4096, d + f - c); if (p.b[i] == null) { p.b[i] = new byte[4096]; p.aMoi[i] = true; p.version[i] = COMPTE.incrementAndGet(); } Arrays.fill(p.b[i], d, e, v); c += e - d; } }
        return p;
    }
}
