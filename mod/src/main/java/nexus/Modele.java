package nexus;

import com.google.gson.*;
import java.io.*;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/**
 * Un objet venu d'un fichier STL, allégé : sa vraie taille en mm, une grille, et 256 boîtes au plus posées sur cette grille.
 * L'allégement se fait chez le joueur ; le serveur ne reçoit que ces boîtes (1,5 Ko au plus) et revérifie tout. Aucun fichier ne voyage.
 */
public record Modele(String nom, int[] mm, int[] n, byte[] boites) {
    public static final int MM_MAX = 280, GRILLE_MAX = 96, BOITES_MAX = 256, OCTETS_MAX = BOITES_MAX * 6, FICHIER_MAX = 64 << 20, FACES_MAX = 600_000;
    /** Comme en vrai : une coque et un remplissage léger, pas du plastique plein. */ static final double PLEIN = .35;
    static final String BASE = "#e8ecf8";

    /** null : tout est bon. */
    public String refus() {
        if (nom.isBlank() || nom.length() > 32) return "Donne un nom à ce fichier"; if (mm.length != 3 || n.length != 3) return "Modèle illisible";
        for (int a = 0; a < 3; a++) { if (mm[a] < 1 || mm[a] > MM_MAX) return "Trop grand : " + MM_MAX + " mm au plus"; if (n[a] < 1 || n[a] > GRILLE_MAX) return "Modèle illisible"; }
        if (boites.length == 0 || boites.length % 6 != 0 || boites.length > OCTETS_MAX) return "Modèle illisible"; BitSet vu = new BitSet(n[0] * n[1] * n[2]);
        for (int i = 0; i < boites.length; i += 6) {
            for (int a = 0; a < 3; a++) if (boites[i + a] < 0 || boites[i + a] >= boites[i + a + 3] || boites[i + a + 3] > n[a]) return "Modèle illisible";
            for (int y = boites[i + 1]; y < boites[i + 4]; y++) for (int z = boites[i + 2]; z < boites[i + 5]; z++) { int o = (y * n[2] + z) * n[0], p = o + boites[i], q = o + boites[i + 3], s = vu.nextSetBit(p); if (s >= 0 && s < q) return "Modèle illisible"; vu.set(p, q); }
        }
        return null;
    }
    public int grammes() { long c = 0; for (int i = 0; i < boites.length; i += 6) c += (long) (boites[i + 3] - boites[i]) * (boites[i + 4] - boites[i + 1]) * (boites[i + 5] - boites[i + 2]); return Math.max(1, (int) Math.ceil(c * (mm[0] / (double) n[0]) * (mm[1] / (double) n[1]) * (mm[2] / (double) n[2]) * 1.24 / 1000 * PLEIN)); }
    /** Une boîte en mm : x0 y0 z0 x1 y1 z1. */
    public float[] boite(int i) { float[] f = new float[6]; for (int k = 0; k < 6; k++) f[k] = Math.min(mm[k % 3], Math.round(boites[i * 6 + k] * 100f * mm[k % 3] / n[k % 3]) / 100f); return f; }
    public int nombre() { return boites.length / 6; }
    /** 128 × 128 × 16, comme ce que rend le laser : elle se clipse sur le côté d'un cubion. */ boolean face() { return mm[0] == 128 && mm[1] == 128 && mm[2] == 16; }
    String empreinte() { ByteArrayOutputStream o = new ByteArrayOutputStream(); o.writeBytes((nom + "\n" + Arrays.toString(mm) + Arrays.toString(n)).getBytes(StandardCharsets.UTF_8)); o.writeBytes(boites); return Univers.empreinte(o.toByteArray()).substring(0, 16); }

    // --- une pièce de ce monde ---------------------------------------------------------------------------------------------------------
    static boolean est(Univers.Def d) { return d.brut().has("modele"); }
    static String id(Modele m) { return Plans.espace() + ":modele-" + m.empreinte(); }
    JsonObject json(String auteur) { JsonObject o = new JsonObject(); o.addProperty("modele", 1); o.addProperty("nom", nom); if (!auteur.isEmpty()) o.addProperty("auteur", auteur); JsonArray a = new JsonArray(), b = new JsonArray(); for (int x : mm) a.add(x); for (int x : n) b.add(x); o.add("mm", a); o.add("grille", b); o.addProperty("boites", Base64.getEncoder().encodeToString(boites)); return o; }
    static Modele lire(JsonObject o) {
        if (o.get("modele").getAsInt() != 1) throw new IllegalStateException("ce mod lit les modèles version 1"); String b = o.get("boites").getAsString(); if (b.length() > OCTETS_MAX * 2) throw new IllegalStateException("modèle trop lourd"); byte[] z; try { z = Base64.getDecoder().decode(b); } catch (IllegalArgumentException e) { throw new IllegalStateException("modèle illisible"); }
        Modele m = new Modele(Plan.propre(o.get("nom").getAsString(), 32), trois(o, "mm"), trois(o, "grille"), z); String non = m.refus(); if (non != null) throw new IllegalStateException(non); return m;
    }
    private static int[] trois(JsonObject o, String k) { JsonArray a = o.getAsJsonArray(k); if (a.size() != 3) throw new IllegalStateException(k); return new int[]{a.get(0).getAsInt(), a.get(1).getAsInt(), a.get(2).getAsInt()}; }
    /** Tout se déduit du modèle : un décor en plastique, sans rien dedans. */
    static JsonObject piece(JsonObject brut) {
        Modele m = lire(brut); String auteur = Plan.propre(Univers.texte(brut, "auteur", ""), 32); JsonObject o = new JsonObject(); o.addProperty("nom", m.nom); o.addProperty("etat", "idee"); JsonArray t = new JsonArray(), e = new JsonArray(), l = new JsonArray(); for (int x : m.mm) t.add(x); o.add("mm", t); e.add("modele"); o.add("etiquettes", e);
        o.addProperty("effet", m.mm[0] + " × " + m.mm[2] + " × " + m.mm[1] + " mm, " + m.grammes() + " g" + (auteur.isEmpty() ? "" : ". Par " + auteur));
        for (int i = 0; i < m.nombre(); i++) { JsonArray b = new JsonArray(); for (float f : m.boite(i)) b.add(f); b.add(BASE); b.add(2); l.add(b); } o.add("boites", l); if (m.face()) { o.addProperty("face", true); JsonObject c = new JsonObject(); c.addProperty("vers", "sud"); JsonArray ou = new JsonArray(); ou.add(64); ou.add(64); ou.add(16); c.add("ou", ou); c.addProperty("taille", 64); JsonArray cs = new JsonArray(); cs.add(c); o.add("connecteurs", cs); } o.add("modele", m.json(auteur)); return o;
    }
    static String plein(net.minecraft.server.level.ServerPlayer j, Modele m) {
        if (Plans.regle.fabriquer().equals("personne") || Plans.regle.fabriquer().equals("admins") && !j.hasPermissions(2)) return "Cet univers n'accepte pas tes fichiers"; if (Univers.connue(id(m)) != null) return null;
        int tous = 0, moi = 0; String nom = Plan.propre(j.getScoreboardName(), 32); for (var d : Univers.connues().values()) if (est(d)) { tous++; if (Univers.texte(d.brut().getAsJsonObject("modele"), "auteur", "").equals(nom)) moi++; }
        return moi >= Plans.regle.parJoueur() ? "Tu as imprimé trop de fichiers différents" : tous >= Plans.regle.max() ? "Ce monde connaît trop de fichiers" : null;
    }

    // --- lire un STL ----------------------------------------------------------------------------------------------------------------------
    /** Les triangles d'un STL, binaire ou texte, tels quels : 9 nombres chacun. */
    public static float[] stl(Path p) throws IOException {
        if (Files.size(p) > FICHIER_MAX) throw new IOException("Fichier trop lourd : 64 Mo au plus"); byte[] b = Files.readAllBytes(p); float[] t;
        ByteBuffer z = ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN); long k = b.length < 84 ? -1 : z.getInt(80) & 0xFFFFFFFFL;
        if (k >= 0 && 84 + k * 50 == b.length || k > 0 && 84 + k * 50 < b.length && !new String(b, 0, 5, StandardCharsets.US_ASCII).equalsIgnoreCase("solid")) {
            compter(k); t = new float[(int) k * 9]; for (int i = 0; i < k; i++) for (int c = 0; c < 9; c++) t[i * 9 + c] = z.getFloat(84 + i * 50 + 12 + c * 4);
        } else {
            float[] l = new float[9 * 1024]; int m = 0; StringTokenizer s = new StringTokenizer(new String(b, StandardCharsets.ISO_8859_1));
            try { while (s.hasMoreTokens()) if (s.nextToken().equalsIgnoreCase("vertex")) { if (m + 3 > l.length) { compter(m / 9); l = Arrays.copyOf(l, l.length * 2); } for (int c = 0; c < 3; c++) l[m++] = Float.parseFloat(s.nextToken()); } } catch (NumberFormatException | NoSuchElementException e) { throw new IOException("Ce n'est pas un STL lisible"); }
            if (m % 9 != 0) throw new IOException("Ce n'est pas un STL lisible"); compter(m / 9); t = Arrays.copyOf(l, m);
        }
        if (t.length == 0) throw new IOException("Ce n'est pas un STL lisible"); for (float f : t) if (!Float.isFinite(f) || Math.abs(f) > 1e6) throw new IOException("Ce STL est abîmé"); return t;
    }
    private static void compter(long k) throws IOException { if (k > FACES_MAX) throw new IOException("Trop de triangles : " + FACES_MAX + " au plus"); }

    /** Tourné (un STL a Z vers le haut), à l'échelle, puis en boîtes : la grille devient plus grossière jusqu'à ce que ça tienne. face : laquelle de ses 6 faces est en bas. */
    public static Modele de(String nom, float[] stl, int face, double echelle) throws IOException {
        float[] t = new float[stl.length]; float[] lo = {1e9f, 1e9f, 1e9f}, hi = {-1e9f, -1e9f, -1e9f};
        for (int i = 0; i < t.length; i += 3) {
            float a = stl[i], b = stl[i + 1], c = stl[i + 2], x, y, z; switch (face) { case 1 -> { x = a; y = b; z = c; } case 2 -> { x = a; y = -c; z = b; } case 3 -> { x = a; y = -b; z = -c; } case 4 -> { x = c; y = a; z = b; } case 5 -> { x = c; y = -a; z = -b; } default -> { x = a; y = c; z = -b; } }
            t[i] = (float) (x * echelle); t[i + 1] = (float) (y * echelle); t[i + 2] = (float) (z * echelle); for (int k = 0; k < 3; k++) { lo[k] = Math.min(lo[k], t[i + k]); hi[k] = Math.max(hi[k], t[i + k]); }
        }
        int[] mm = new int[3]; double[] e = new double[3]; for (int k = 0; k < 3; k++) { e[k] = hi[k] - lo[k]; if (e[k] > MM_MAX + .5) throw new IOException("Trop grand : " + Math.round(Math.max(hi[0] - lo[0], Math.max(hi[1] - lo[1], hi[2] - lo[2]))) + " mm, " + MM_MAX + " au plus"); mm[k] = Math.clamp((int) Math.ceil(e[k] - 1e-2), 1, MM_MAX); }
        for (int i = 0; i < t.length; i++) t[i] -= lo[i % 3]; double grand = Math.max(e[0], Math.max(e[1], e[2])); if (grand < .5) throw new IOException("Trop petit : agrandis-le"); double vrai = 0; for (int i = 0; i < t.length; i += 9) vrai += det(t, i); vrai = Math.abs(vrai) / 6;
        for (int g : new int[]{96, 80, 64, 48, 40, 32, 24, 20, 16, 12, 8, 6, 4, 2, 1}) {
            double pas = Math.max(grand / g, .4); int[] n = new int[3]; double[] c = new double[3]; for (int k = 0; k < 3; k++) { n[k] = Math.clamp((int) Math.round(e[k] / pas), 1, GRILLE_MAX); c[k] = Math.max(e[k], 1e-6) / n[k]; }
            BitSet s = cases(t, n, c, vrai); byte[] b = regrouper(s, n); if (b != null && b.length > 0) return new Modele(nom, mm, n, b);
        }
        throw new IOException("Ce modèle est vide");
    }
    private static double det(float[] t, int i) { return t[i] * (t[i + 4] * t[i + 8] - t[i + 5] * t[i + 7]) - t[i + 1] * (t[i + 3] * t[i + 8] - t[i + 5] * t[i + 6]) + t[i + 2] * (t[i + 3] * t[i + 7] - t[i + 4] * t[i + 6]); }
    /** Le dedans : on compte les faces traversées en montant dans chaque colonne. S'il manque trop de matière (parois fines, maillage ouvert), la peau est ajoutée. */
    private static BitSet cases(float[] t, int[] n, double[] c, double vrai) {
        int H = n[1] + 1; int[] coupe = new int[n[0] * n[2] * H];
        for (int i = 0; i < t.length; i += 9) {
            double px = t[i], py = t[i + 1], pz = t[i + 2], qx = t[i + 3] - px, qz = t[i + 5] - pz, rx = t[i + 6] - px, rz = t[i + 8] - pz, d = qx * rz - rx * qz; if (Math.abs(d) < 1e-9) continue;
            int x0 = borne((Math.min(px, Math.min(t[i + 3], t[i + 6]))) / c[0] - .5, n[0]), x1 = borne(Math.max(px, Math.max(t[i + 3], t[i + 6])) / c[0] + .5, n[0]), z0 = borne(Math.min(pz, Math.min(t[i + 5], t[i + 8])) / c[2] - .5, n[2]), z1 = borne(Math.max(pz, Math.max(t[i + 5], t[i + 8])) / c[2] + .5, n[2]);
            for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) {
                // un léger décalage : un rayon ne tombe jamais pile sur une arête
                double X = (x + .5013) * c[0] - px, Z = (z + .5017) * c[2] - pz, u = (X * rz - rx * Z) / d, v = (qx * Z - X * qz) / d; if (u < 0 || v < 0 || u + v > 1) continue;
                double y = py + u * (t[i + 4] - py) + v * (t[i + 7] - py); coupe[(x * n[2] + z) * H + Math.clamp((int) Math.ceil(y / c[1] - .5), 0, n[1])]++;
            }
        }
        BitSet s = new BitSet(n[0] * n[1] * n[2]); boolean ouvert = false; int plein = 0;
        for (int x = 0; x < n[0]; x++) for (int z = 0; z < n[2]; z++) { int o = (x * n[2] + z) * H, k = 0; for (int y = 0; y < H; y++) k += coupe[o + y]; if (k % 2 != 0) { ouvert = true; continue; } k = 0; for (int y = 0; y < n[1]; y++) { k += coupe[o + y]; if (k % 2 != 0) { s.set((y * n[2] + z) * n[0] + x); plein++; } } }
        if (!ouvert && plein * c[0] * c[1] * c[2] > vrai * .75) return s;
        double pas = Math.min(c[0], Math.min(c[1], c[2])) / 2;
        for (int i = 0; i < t.length; i += 9) {
            double[] q = new double[3], r = new double[3]; for (int a = 0; a < 3; a++) { q[a] = t[i + 3 + a] - t[i + a]; r[a] = t[i + 6 + a] - t[i + a]; } double nx = q[1] * r[2] - q[2] * r[1], ny = q[2] * r[0] - q[0] * r[2], nz = q[0] * r[1] - q[1] * r[0], l = Math.sqrt(nx * nx + ny * ny + nz * nz); if (l < 1e-12) continue; double[] m = {nx / l * c[0] * .3, ny / l * c[1] * .3, nz / l * c[2] * .3};
            int k = Math.clamp((long) Math.ceil(Math.max(Math.max(lg(q), lg(r)), lg(new double[]{q[0] - r[0], q[1] - r[1], q[2] - r[2]})) / pas), 1, 400);
            for (int a = 0; a <= k; a++) for (int b = 0; a + b <= k; b++) { int[] o = new int[3]; for (int w = 0; w < 3; w++) o[w] = borne((t[i + w] + q[w] * a / k + r[w] * b / k - m[w]) / c[w], n[w]); s.set((o[1] * n[2] + o[2]) * n[0] + o[0]); }
        }
        return s;
    }
    private static double lg(double[] v) { return Math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]); }
    private static int borne(double v, int n) { return Math.clamp((int) Math.floor(v), 0, n - 1); }
    /** Des boîtes les plus grandes possible, sans chevauchement ; null : il en faut trop. */
    static byte[] regrouper(BitSet s, int[] n) {
        s = (BitSet) s.clone(); ByteArrayOutputStream o = new ByteArrayOutputStream(); int f = 0;
        for (int i = s.nextSetBit(0); i >= 0; i = s.nextSetBit(i)) {
            if (++f > BOITES_MAX) return null; int[] a = {i % n[0], i / n[0] / n[2], i / n[0] % n[2]}, b = {a[0] + 1, a[1] + 1, a[2] + 1};
            for (boolean bouge = true; bouge; ) { bouge = false; for (int k : new int[]{0, 2, 1}) if (b[k] < n[k]) { int[] p = a.clone(), q = b.clone(); p[k] = b[k]; q[k] = b[k] + 1; if (tout(s, n, p, q)) { b[k]++; bouge = true; } } }
            for (int y = a[1]; y < b[1]; y++) for (int z = a[2]; z < b[2]; z++) s.clear((y * n[2] + z) * n[0] + a[0], (y * n[2] + z) * n[0] + b[0]); for (int x : a) o.write(x); for (int x : b) o.write(x);
        }
        return o.toByteArray();
    }
    private static boolean tout(BitSet s, int[] n, int[] p, int[] q) { for (int y = p[1]; y < q[1]; y++) for (int z = p[2]; z < q[2]; z++) { int o = (y * n[2] + z) * n[0]; if (s.nextClearBit(o + p[0]) < o + q[0]) return false; } return true; }
}
