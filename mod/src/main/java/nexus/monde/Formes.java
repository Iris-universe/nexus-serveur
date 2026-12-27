package nexus.monde;

import com.google.gson.*;
import java.io.*;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.*;

/** Fabrique ce qui se dessine chez un visiteur : des corps en boîtes (glTF) et des grains de matière (PNG). Tout est à nous, rien ne vient d'un jeu ni d'un mod. Pas une ligne de Minecraft ici. */
public final class Formes {
    /** Une boîte : place (m) et couleur 0xRRGGBB. */ public record Boite(double x0, double y0, double z0, double x1, double y1, double z1, int c) {}
    private static float lin(int c) { float v = (c & 255) / 255f; return v <= .04045f ? v / 12.92f : (float) Math.pow((v + .055) / 1.055, 2.4); }
    /** Un corps rigide. Il regarde vers +Z, ses pieds en 0. */
    public static byte[] glb(List<Boite> l) {
        int n = l.size() * 36; ByteBuffer b = ByteBuffer.allocate(n * 28).order(ByteOrder.LITTLE_ENDIAN); float[] lo = {1e9f, 1e9f, 1e9f}, hi = {-1e9f, -1e9f, -1e9f};
        for (Boite q : l) { double[] a = {q.x0, q.y0, q.z0}, z = {q.x1, q.y1, q.z1}; for (int i = 0; i < 3; i++) { lo[i] = Math.min(lo[i], (float) a[i]); hi[i] = Math.max(hi[i], (float) z[i]); }
            for (int f = 0; f < 6; f++) { int ax = f / 2, u = (ax + 1) % 3, v = (ax + 2) % 3; boolean plus = (f & 1) == 1; int[] o = plus ? new int[]{0, 1, 2, 0, 2, 3} : new int[]{0, 2, 1, 0, 3, 2};
                for (int k : o) { double[] p = new double[3]; p[ax] = plus ? z[ax] : a[ax]; p[u] = k == 1 || k == 2 ? z[u] : a[u]; p[v] = k >= 2 ? z[v] : a[v]; for (double x : p) b.putFloat((float) x); for (int i = 0; i < 3; i++) b.putFloat(i == ax ? plus ? 1 : -1 : 0); for (int i = 16; i >= 0; i -= 8) b.put((byte) Math.round(lin(q.c >> i) * 255)); b.put((byte) 255); } } }
        JsonObject o = JsonParser.parseString("{\"asset\":{\"version\":\"2.0\"},\"scene\":0,\"scenes\":[{\"nodes\":[0]}],\"nodes\":[{\"mesh\":0}],\"meshes\":[{\"primitives\":[{\"attributes\":{\"POSITION\":0,\"NORMAL\":1,\"COLOR_0\":2},\"material\":0}]}],\"materials\":[{\"pbrMetallicRoughness\":{\"metallicFactor\":0,\"roughnessFactor\":0.8}}]}").getAsJsonObject();
        o.add("buffers", JsonParser.parseString("[{\"byteLength\":" + n * 28 + "}]")); o.add("bufferViews", JsonParser.parseString("[{\"buffer\":0,\"byteLength\":" + n * 28 + ",\"byteStride\":28}]"));
        o.add("accessors", JsonParser.parseString("[{\"bufferView\":0,\"componentType\":5126,\"count\":" + n + ",\"type\":\"VEC3\",\"min\":" + Arrays.toString(lo) + ",\"max\":" + Arrays.toString(hi) + "},{\"bufferView\":0,\"byteOffset\":12,\"componentType\":5126,\"count\":" + n + ",\"type\":\"VEC3\"},{\"bufferView\":0,\"byteOffset\":24,\"componentType\":5121,\"normalized\":true,\"count\":" + n + ",\"type\":\"VEC4\"}]"));
        StringBuilder s = new StringBuilder(o.toString()); while (s.length() % 4 != 0) s.append(' '); byte[] j = s.toString().getBytes(StandardCharsets.UTF_8);
        return ByteBuffer.allocate(28 + j.length + n * 28).order(ByteOrder.LITTLE_ENDIAN).putInt(0x46546C67).putInt(2).putInt(28 + j.length + n * 28).putInt(j.length).putInt(0x4E4F534A).put(j).putInt(n * 28).putInt(0x004E4942).put(b.array()).array();
    }
    /** Quelqu'un debout, de cette taille. */
    public static List<Boite> debout(double l, double h, int haut, int bas, int peau) {
        double u = h / 32, w = Math.min(l, h * .3) / 8 * .85; return List.of(new Boite(-w * 3.8, 0, -u * 1.9, -w * .1, 12 * u, u * 1.9, bas), new Boite(w * .1, 0, -u * 1.9, w * 3.8, 12 * u, u * 1.9, bas), new Boite(-w * 4, 12 * u, -u * 2, w * 4, 24 * u, u * 2, haut), new Boite(-w * 7, 12.5 * u, -u * 1.8, -w * 4.1, 24 * u, u * 1.8, haut), new Boite(w * 4.1, 12.5 * u, -u * 1.8, w * 7, 24 * u, u * 1.8, haut), new Boite(-u * 4, 24 * u, -u * 4, u * 4, 32 * u, u * 4, peau), new Boite(-u * 2.6, 27 * u, u * 4, -u, 28.4 * u, u * 4.15, 0x20242C), new Boite(u, 27 * u, u * 4, u * 2.6, 28.4 * u, u * 4.15, 0x20242C));
    }
    /** Une bête à quatre pattes. */
    public static List<Boite> quatre(double l, double h, int c, int d) {
        double w = l * .36, z = l * .62, p = h * .42, t = Math.min(l, h) * .24; List<Boite> r = new ArrayList<>(); for (int i = -1; i <= 1; i += 2) for (int k = -1; k <= 1; k += 2) r.add(new Boite(i * w * .7 - l * .09, 0, k * z * .72 - l * .09, i * w * .7 + l * .09, p, k * z * .72 + l * .09, d));
        r.add(new Boite(-w, p, -z, w, h * .86, z, c)); r.add(new Boite(-t, h * .62, z * .85, t, h * .62 + t * 1.9, z * .85 + t * 2, c)); r.add(new Boite(-t * .55, h * .64, z * .85 + t * 2, t * .55, h * .64 + t * .8, z * .85 + t * 2.4, d)); for (int i = -1; i <= 1; i += 2) r.add(new Boite(i * t * .55 - t * .16, h * .62 + t * 1.15, z * .85 + t * 2, i * t * .55 + t * .16, h * .62 + t * 1.5, z * .85 + t * 2.05, 0x15181D)); return r;
    }

    // --- les grains : 16 × 16 points agrandis quatre fois, presque blancs ; la couleur vient de chaque face ---------------------------------
    public static final String[] GRAINS = {"pierre", "terre", "herbe", "planches", "tronc", "feuilles", "sable", "laine", "metal", "verre", "eau", "plante", "taille"};
    private static double hasard(int x, int y, int g) { int h = (x & 15) * 374761393 + (y & 15) * 668265263 + g * 1274126177; h = (h ^ (h >>> 13)) * 1274126177; return ((h ^ (h >>> 16)) & 0xFFFF) / 65535.0; }
    public static byte[] grain(String nom) {
        int[] p = new int[256]; int g = nom.hashCode(); for (int y = 0; y < 16; y++) for (int x = 0; x < 16; x++) {
            double r = hasard(x, y, g), doux = (r + hasard(x + 1, y, g) + hasard(x, y + 1, g) + hasard(x + 1, y + 1, g)) / 4, v = 1, a = 1;
            switch (nom) {
                case "pierre" -> v = .8 + .2 * doux + (r > .93 ? -.12 : 0); case "terre" -> v = .74 + .26 * r; case "herbe" -> v = .8 + .2 * r; case "sable", "laine" -> v = .91 + .09 * r;
                case "planches" -> v = (y % 4 == 3 ? .74 : .9 + .1 * hasard(x / 3, y, g)) * (x == (y / 4 * 5 + 3) % 16 && y % 4 != 3 ? .85 : 1); case "tronc" -> v = .72 + .28 * hasard(x, y / 5, g);
                case "feuilles" -> { v = .68 + .32 * r; a = hasard(x, y, g + 7) > .24 ? 1 : 0; } case "metal" -> v = x == 0 || y == 0 ? .82 : x == 15 || y == 15 ? .9 : .97 + .03 * r;
                case "verre" -> a = x == 0 || y == 0 || x == 15 || y == 15 ? 1 : (x + y) % 11 == 0 ? .5 : .28; case "eau" -> v = .88 + .12 * doux; case "taille" -> v = y % 8 == 7 || (x + (y / 8) * 8) % 16 == 15 ? .72 : .9 + .1 * doux;
                case "plante" -> { double tige = 3 + 11 * hasard(x, 0, g); a = x > 0 && x < 15 && 15 - y < tige && hasard(x, 3, g) > .3 ? 1 : 0; v = .7 + .3 * (15 - y) / 15; }
                default -> {}
            }
            int c = (int) Math.round(Math.clamp(v, 0, 1) * 255); p[y * 16 + x] = (int) (a * 255) << 24 | c * 0x010101; }
        return png(p, 16, 4);
    }
    static byte[] png(int[] p, int n, int k) {
        try { var o = new ByteArrayOutputStream(); var d = new DataOutputStream(o); d.writeLong(0x89504E470D0A1A0AL); int c = n * k; bout(d, "IHDR", ByteBuffer.allocate(13).putInt(c).putInt(c).put(new byte[]{8, 6, 0, 0, 0}).array());
            var z = new ByteArrayOutputStream(); try (var f = new DataOutputStream(new DeflaterOutputStream(z))) { for (int y = 0; y < c; y++) { f.write(0); for (int x = 0; x < c; x++) { int q = p[y / k * n + x / k]; f.writeInt(q << 8 | q >>> 24); } } } bout(d, "IDAT", z.toByteArray()); bout(d, "IEND", new byte[0]); return o.toByteArray();
        } catch (IOException e) { throw new UncheckedIOException(e); }
    }
    private static void bout(DataOutputStream d, String t, byte[] b) throws IOException { byte[] n = t.getBytes(StandardCharsets.US_ASCII); var c = new CRC32(); c.update(n); c.update(b); d.writeInt(b.length); d.write(n); d.write(b); d.writeInt((int) c.getValue()); }
    private Formes() {}
}
