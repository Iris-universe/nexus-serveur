package nexus.scene;

import com.google.gson.*;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.joml.*;
import java.lang.Math;

/**
 * Une forme reçue d'un univers : un GLB (glTF 2.0), lu ici et nulle part ailleurs. Des données, jamais du code ; tout est borné et vérifié avant d'aller à la carte graphique.
 * Lu : mailles, couleurs, une image par matière, lueur, transparence, MSFT_lod, un squelette, des animations. Le reste est ignoré ; une extension exigée et inconnue fait refuser.
 */
public final class Forme {
    /** Octets par sommet : place 3f, normale 4 × i8, couleur 4 × u16 (en lumière), image 2f, os 4 × u8, poids 4 × u8. */
    public static final int PAS = 40, OCTETS = 24 << 20, SOMMETS = 1_500_000, NOEUDS = 512, OS = 64, IMAGE = 2048;
    private static final Set<String> CONNUES = Set.of("KHR_mesh_quantization", "KHR_materials_emissive_strength", "KHR_materials_unlit", "MSFT_lod");
    public record Matiere(float[] couleur, float metal, float rugueux, float[] lueur, int image, boolean fondu, float seuil, boolean double_, /** Sans éclairage : l'image telle quelle, sous la lumière de sa salle. */ boolean nu, /** Une fenêtre sur le ciel. */ boolean ciel, float vParM) {}
    public record Part(int debut, int n, int matiere) {}
    public record Niveau(ByteBuffer sommets, IntBuffer indices, Part[] parts) { public int triangles() { return indices.limit() / 3; } }
    public record Os(int parent, Vector3f p, Quaternionf r, Vector3f e, Matrix4f inverse) {}
    /** quoi : 0 place, 1 rotation, 2 échelle. */
    public record Piste(int os, int quoi, float[] t, float[] v, boolean marche) {}
    public record Animation(String nom, float duree, Piste[] pistes) {}
    public Niveau[] niveaux; public float[] seuils; public Matiere[] matieres; /** Une image dans le fichier, ou null : celle de la scène qui porte ce nom (`communes`). */ public ByteBuffer[] images; public String[] communes; public Os[] os = {}; public Animation[] animations = {}; public final Vector3f centre = new Vector3f(); public float rayon; /** Ses sommets suivent des horloges (`_CASES` : hauteur, accroche de l'image, lumière, visible), rangées à la place des os. */ public boolean cases;

    private final JsonObject o; private final ByteBuffer bin; private static final class Refus extends RuntimeException { Refus(String s) { super(s, null, false, false); } }
    private static void exige(boolean b, String s) { if (!b) throw new Refus(s); }
    /** Un cube de 1 m qui luit doucement : le bord d'une porte, dessiné par le client à la taille du vrai cadre. */
    public static Forme cube() {
        ByteBuffer s = ByteBuffer.allocateDirect(24 * PAS).order(ByteOrder.nativeOrder()); IntBuffer x = ByteBuffer.allocateDirect(36 * 4).order(ByteOrder.nativeOrder()).asIntBuffer();
        for (int f = 0; f < 6; f++) { int a = f / 2, u = (a + 1) % 3, w = (a + 2) % 3; for (int k = 0; k < 4; k++) { float[] p = new float[3]; p[a] = f % 2; p[u] = k == 1 || k == 2 ? 1 : 0; p[w] = k >= 2 ? 1 : 0; for (float q : p) s.putFloat(q); for (int i = 0; i < 3; i++) s.put((byte) (i == a ? f % 2 * 254 - 127 : 0)); s.put((byte) 0); for (int i = 0; i < 4; i++) s.putShort((short) -1); s.putFloat(p[u]).putFloat(p[w]).putInt(0).put((byte) -1).put((byte) 0).putShort((short) 0); } for (int i : f % 2 == 1 ? new int[]{0, 1, 2, 0, 2, 3} : new int[]{0, 2, 1, 0, 3, 2}) x.put(f * 4 + i); }
        Forme c = new Forme(); c.niveaux = new Niveau[]{new Niveau(s.flip(), x.flip(), new Part[]{new Part(0, 36, 0)})}; c.seuils = new float[1]; c.images = new ByteBuffer[0]; c.communes = new String[0]; c.matieres = new Matiere[]{new Matiere(new float[]{.16f, .18f, .2f, 1}, .6f, .45f, new float[]{.05f, .32f, .36f}, -1, false, 0, false, false, false, 0)}; c.centre.set(.5f); c.rayon = .87f; return c;
    }
    private Forme() { o = null; bin = null; }
    /** IllegalArgumentException si quoi que ce soit cloche. */
    public static Forme lire(byte[] b) { try { return new Forme(b); } catch (Refus | JsonParseException | IllegalStateException | ClassCastException | IndexOutOfBoundsException | NullPointerException | UnsupportedOperationException | StackOverflowError | NegativeArraySizeException | BufferUnderflowException | IllegalArgumentException e) { throw new IllegalArgumentException("forme refusée : " + e.getMessage()); } }
    private Forme(byte[] b) {
        exige(b.length >= 28 && b.length <= OCTETS, "taille"); ByteBuffer f = ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN); exige(f.getInt() == 0x46546C67 && f.getInt() == 2 && f.getInt() == b.length, "en-tête"); int n = f.getInt(); exige(f.getInt() == 0x4E4F534A && n > 0 && n <= Math.min(4 << 20, b.length - 28), "json");
        o = JsonParser.parseString(new String(b, 20, n, StandardCharsets.UTF_8)).getAsJsonObject(); f.position(20 + n); int m = f.getInt(); exige(f.getInt() == 0x004E4942 && m >= 0 && m <= f.remaining(), "données"); bin = f.slice(f.position(), m).order(ByteOrder.LITTLE_ENDIAN);
        for (JsonElement e : liste(o, "extensionsRequired", 16)) exige(CONNUES.contains(e.getAsString()), "extension " + e.getAsString()); matieres(); JsonArray no = liste(o, "nodes", NOEUDS); int niv = 1; for (JsonElement e : no) { JsonArray l = lods(e.getAsJsonObject()); if (l != null) niv = Math.max(niv, l.size() + 1); } exige(niv <= 6, "trop de niveaux");
        JsonArray racines = o.getAsJsonArray("scenes").get(entier(o, "scene", 0)).getAsJsonObject().getAsJsonArray("nodes"); exige(racines.size() <= NOEUDS, "racines"); if (o.has("skins")) os(no); niveaux = new Niveau[niv]; seuils = new float[niv]; int total = 0; float[] bo = {1e9f, 1e9f, 1e9f, -1e9f, -1e9f, -1e9f};
        for (int l = 0; l < niv; l++) { Amas a = new Amas(); int[] vus = {0}; for (JsonElement r : racines) descendre(no, r.getAsInt(), new Matrix4f(), l, 0, a, vus); niveaux[l] = a.finir(); total += a.n; exige(total <= SOMMETS, "trop de sommets"); if (l == 0) for (Morceau x : a.l) for (int i = 0; i < x.n; i++) for (int k = 0; k < 3; k++) { float v = x.p[i * 3 + k]; exige(Float.isFinite(v) && Math.abs(v) < 1e5f, "place"); bo[k] = Math.min(bo[k], v); bo[k + 3] = Math.max(bo[k + 3], v); } }
        exige(niveaux[0].indices.limit() > 0, "vide"); centre.set((bo[0] + bo[3]) / 2, (bo[1] + bo[4]) / 2, (bo[2] + bo[5]) / 2); rayon = new Vector3f(bo[3], bo[4], bo[5]).distance(centre); if (os.length > 0) rayon *= 1.5f; if (cases) rayon += 12;
        for (int l = 0; l < niv; l++) seuils[l] = new float[]{.16f, .035f, .012f, .004f, .001f, 0}[l]; for (JsonElement e : no) { JsonObject x = e.getAsJsonObject(); if (lods(x) != null && x.has("extras") && x.getAsJsonObject("extras").has("MSFT_screencoverage")) { JsonArray c = x.getAsJsonObject("extras").getAsJsonArray("MSFT_screencoverage"); for (int l = 0; l < Math.min(niv, c.size()); l++) seuils[l] = Math.clamp(c.get(l).getAsFloat(), 0f, 1f); break; } } seuils[niv - 1] = 0;
    }
    private static JsonArray liste(JsonObject o, String k, int max) { JsonArray a = o.has(k) ? o.getAsJsonArray(k) : new JsonArray(); exige(a.size() <= max, k); return a; }
    private static int entier(JsonObject o, String k, int d) { return o.has(k) ? o.get(k).getAsInt() : d; }
    private static float nombre(JsonObject o, String k, float d, float a, float b) { float v = o.has(k) ? o.get(k).getAsFloat() : d; exige(Float.isFinite(v), k); return Math.clamp(v, a, b); }
    static float[] nombres(JsonObject o, String k, float[] d, float a, float b) { if (!o.has(k)) return d; JsonArray l = o.getAsJsonArray(k); exige(l.size() == d.length, k); float[] r = new float[d.length]; for (int i = 0; i < r.length; i++) { r[i] = l.get(i).getAsFloat(); exige(Float.isFinite(r[i]), k); r[i] = Math.clamp(r[i], a, b); } return r; }
    private static JsonArray lods(JsonObject n) { return n.has("extensions") && n.getAsJsonObject("extensions").has("MSFT_lod") ? n.getAsJsonObject("extensions").getAsJsonObject("MSFT_lod").getAsJsonArray("ids") : null; }

    /** Une suite de nombres rangée dans le fichier, vérifiée d'un bout à l'autre avant la première lecture. */
    private final class Suite {
        final int n, k, type, pas, ou; final boolean norme;
        Suite(int i, int max) {
            JsonObject a = o.getAsJsonArray("accessors").get(i).getAsJsonObject(); exige(!a.has("sparse"), "sparse"); JsonObject v = o.getAsJsonArray("bufferViews").get(a.get("bufferView").getAsInt()).getAsJsonObject(); exige(entier(v, "buffer", 0) == 0, "un seul bloc de données"); n = a.get("count").getAsInt(); type = a.get("componentType").getAsInt(); norme = a.has("normalized") && a.get("normalized").getAsBoolean();
            k = switch (a.get("type").getAsString()) { case "SCALAR" -> 1; case "VEC2" -> 2; case "VEC3" -> 3; case "VEC4" -> 4; case "MAT4" -> 16; default -> throw new Refus("type"); }; int t = switch (type) { case 5120, 5121 -> 1; case 5122, 5123 -> 2; case 5125, 5126 -> 4; default -> throw new Refus("nombre"); };
            pas = entier(v, "byteStride", 0) == 0 ? t * k : v.get("byteStride").getAsInt(); long d = entier(v, "byteOffset", 0), l = v.get("byteLength").getAsInt(), q = entier(a, "byteOffset", 0); exige(n >= 0 && n <= max && pas >= t * k && pas <= 252 && d >= 0 && l >= 0 && q >= 0 && d + l <= bin.capacity() && (n == 0 || q + (long) (n - 1) * pas + t * k <= l), "suite hors du fichier"); ou = (int) (d + q);
        }
        float f(int i, int c) { int p = ou + i * pas; return switch (type) { case 5126 -> bin.getFloat(p + c * 4); case 5120 -> norme ? Math.max(bin.get(p + c) / 127f, -1) : bin.get(p + c); case 5121 -> norme ? (bin.get(p + c) & 255) / 255f : bin.get(p + c) & 255; case 5122 -> norme ? Math.max(bin.getShort(p + c * 2) / 32767f, -1) : bin.getShort(p + c * 2); case 5123 -> norme ? (bin.getShort(p + c * 2) & 65535) / 65535f : bin.getShort(p + c * 2) & 65535; default -> bin.getInt(p + c * 4) & 0xFFFFFFFFL; }; }
        int e(int i, int c) { int p = ou + i * pas; return switch (type) { case 5121 -> bin.get(p + c) & 255; case 5123 -> bin.getShort(p + c * 2) & 65535; case 5125 -> bin.getInt(p + c * 4); default -> throw new Refus("indices"); }; }
    }
    private static final class Morceau { int n, matiere; float[] p, nn, uv; int[] c, i; byte[] j, w; }
    private final class Amas {
        final List<Morceau> l = new ArrayList<>(); int n, ni;
        Niveau finir() {
            ByteBuffer s = ByteBuffer.allocateDirect(n * PAS).order(ByteOrder.nativeOrder()); IntBuffer x = ByteBuffer.allocateDirect(ni * 4).order(ByteOrder.nativeOrder()).asIntBuffer(); List<Part> r = new ArrayList<>(); l.sort(Comparator.comparingInt(m -> m.matiere)); int base = 0;
            for (Morceau m : l) {
                for (int i = 0; i < m.n; i++) { for (int k = 0; k < 3; k++) s.putFloat(m.p[i * 3 + k]); for (int k = 0; k < 3; k++) s.put((byte) Math.round(m.nn[i * 3 + k] * 127)); s.put((byte) 0); for (int k = 0; k < 4; k++) s.putShort((short) m.c[i * 4 + k]); s.putFloat(m.uv[i * 2]).putFloat(m.uv[i * 2 + 1]); s.put(m.j, i * 4, 4).put(m.w, i * 4, 4); }
                int d = x.position(); for (int v : m.i) x.put(base + v); if (!r.isEmpty() && r.getLast().matiere == m.matiere) { Part q = r.removeLast(); r.add(new Part(q.debut, q.n + m.i.length, m.matiere)); } else r.add(new Part(d, m.i.length, m.matiere)); base += m.n;
            } return new Niveau(s.flip(), x.flip(), r.toArray(Part[]::new));
        }
    }
    private void descendre(JsonArray no, int i, Matrix4f m, int niveau, int fond, Amas a, int[] vus) {
        exige(fond < 32 && ++vus[0] <= NOEUDS, "nœuds"); JsonObject n = no.get(i).getAsJsonObject(); JsonArray l = lods(n); if (l != null && niveau > 0) n = no.get(l.get(Math.min(niveau, l.size()) - 1).getAsInt()).getAsJsonObject(); Matrix4f t = new Matrix4f(m).mul(place(n));
        if (n.has("mesh")) for (JsonElement e : o.getAsJsonArray("meshes").get(n.get("mesh").getAsInt()).getAsJsonObject().getAsJsonArray("primitives")) maille(e.getAsJsonObject(), n.has("skin") ? new Matrix4f() : t, a);
        if (n.has("children")) for (JsonElement e : n.getAsJsonArray("children")) descendre(no, e.getAsInt(), t, niveau, fond + 1, a, vus);
    }
    private static Matrix4f place(JsonObject n) {
        if (n.has("matrix")) return new Matrix4f().set(nombres(n, "matrix", new float[16], -1e6f, 1e6f)); float[] p = nombres(n, "translation", new float[3], -1e5f, 1e5f), r = nombres(n, "rotation", new float[]{0, 0, 0, 1}, -1, 1), e = nombres(n, "scale", new float[]{1, 1, 1}, -1e4f, 1e4f); return new Matrix4f().translationRotateScale(p[0], p[1], p[2], r[0], r[1], r[2], r[3], e[0], e[1], e[2]);
    }
    private void maille(JsonObject p, Matrix4f t, Amas a) {
        exige(entier(p, "mode", 4) == 4, "triangles seulement"); JsonObject at = p.getAsJsonObject("attributes"); Suite q = new Suite(at.get("POSITION").getAsInt(), SOMMETS); exige(q.k == 3 && a.l.size() < 256, "place"); Morceau m = new Morceau(); m.n = q.n; m.matiere = entier(p, "material", matieres.length - 1); exige(m.matiere >= 0 && m.matiere < matieres.length, "matière"); a.n += m.n; exige(a.n <= SOMMETS, "trop de sommets");
        m.p = new float[m.n * 3]; m.nn = new float[m.n * 3]; m.uv = new float[m.n * 2]; m.c = new int[m.n * 4]; m.j = new byte[m.n * 4]; m.w = new byte[m.n * 4]; Suite nn = suite(at, "NORMAL", 3, m.n), uv = suite(at, "TEXCOORD_0", 2, m.n), c = at.has("COLOR_0") ? new Suite(at.get("COLOR_0").getAsInt(), SOMMETS) : null, j = os.length > 0 ? suite(at, "JOINTS_0", 4, m.n) : null, w = j != null ? suite(at, "WEIGHTS_0", 4, m.n) : null; exige(c == null || c.n == m.n && c.k >= 3 && c.k <= 4, "couleurs"); Suite ca = os.length > 0 ? null : suite(at, "_CASES", 4, m.n); exige(ca == null || ca.type == 5123, "cases"); if (ca != null) cases = true;
        Matrix3f tn = t.normal(new Matrix3f()); Vector3f v = new Vector3f();
        for (int i = 0; i < m.n; i++) {
            t.transformPosition(v.set(q.f(i, 0), q.f(i, 1), q.f(i, 2))); m.p[i * 3] = v.x; m.p[i * 3 + 1] = v.y; m.p[i * 3 + 2] = v.z; if (nn != null) { tn.transform(v.set(nn.f(i, 0), nn.f(i, 1), nn.f(i, 2))); float g = v.length(); if (g > 1e-6f && Float.isFinite(g)) v.div(g); else v.set(0, 1, 0); m.nn[i * 3] = v.x; m.nn[i * 3 + 1] = v.y; m.nn[i * 3 + 2] = v.z; }
            if (uv != null) for (int k = 0; k < 2; k++) { float x = uv.f(i, k); m.uv[i * 2 + k] = Float.isFinite(x) ? Math.clamp(x, -1e5f, 1e5f) : 0; } for (int k = 0; k < 4; k++) m.c[i * 4 + k] = c == null || k >= c.k ? 65535 : Math.round(Math.clamp(c.f(i, k), 0f, 1f) * 65535);
            if (w != null) for (int k = 0; k < 4; k++) { int x = j.e(i, k); exige(x >= 0 && x < os.length, "os"); m.j[i * 4 + k] = (byte) x; m.w[i * 4 + k] = (byte) Math.round(Math.clamp(w.f(i, k), 0f, 1f) * 255); } else if (ca != null) for (int k = 0; k < 4; k++) { int x = ca.e(i, k); byte[] q8 = k < 2 ? m.j : m.w; q8[i * 4 + (k & 1) * 2] = (byte) x; q8[i * 4 + (k & 1) * 2 + 1] = (byte) (x >> 8); } else m.w[i * 4] = (byte) 255;
        }
        if (p.has("indices")) { Suite x = new Suite(p.get("indices").getAsInt(), SOMMETS * 6); exige(x.k == 1 && x.n % 3 == 0, "indices"); m.i = new int[x.n]; for (int i = 0; i < x.n; i++) { m.i[i] = x.e(i, 0); exige(m.i[i] >= 0 && m.i[i] < m.n, "indice hors de la forme"); } } else { exige(m.n % 3 == 0, "indices"); m.i = new int[m.n]; for (int i = 0; i < m.n; i++) m.i[i] = i; }
        a.ni += m.i.length; exige(a.ni <= SOMMETS * 6, "trop de triangles"); if (nn == null) plates(m); a.l.add(m);
    }
    private Suite suite(JsonObject a, String k, int c, int n) { if (!a.has(k)) return null; Suite s = new Suite(a.get(k).getAsInt(), SOMMETS); exige(s.k == c && s.n == n, k); return s; }
    /** Sans normales dans le fichier : celles des triangles. */
    private static void plates(Morceau m) { Vector3f a = new Vector3f(), b = new Vector3f(), c = new Vector3f(); for (int i = 0; i < m.i.length; i += 3) { int x = m.i[i] * 3, y = m.i[i + 1] * 3, z = m.i[i + 2] * 3; a.set(m.p[x], m.p[x + 1], m.p[x + 2]); b.set(m.p[y], m.p[y + 1], m.p[y + 2]).sub(a); c.set(m.p[z], m.p[z + 1], m.p[z + 2]).sub(a); b.cross(c); if (b.length() < 1e-12f) b.set(0, 1, 0); b.normalize(); for (int q : new int[]{x, y, z}) { m.nn[q] = b.x; m.nn[q + 1] = b.y; m.nn[q + 2] = b.z; } } }
    /** PNG seulement : un seul lecteur d'images exposé, et sa taille se lit avant de l'ouvrir. */
    public static ByteBuffer png(byte[] q) { ByteBuffer b = ByteBuffer.allocateDirect(q.length).order(ByteOrder.BIG_ENDIAN).put(q).flip(); if (q.length < 32 || b.getLong(0) != 0x89504E470D0A1A0AL || b.getInt(12) != 0x49484452 || b.getInt(16) < 1 || b.getInt(20) < 1 || b.getInt(16) > IMAGE || b.getInt(20) > IMAGE) throw new IllegalArgumentException("image refusée : PNG, " + IMAGE + " points de côté au plus"); return b; }
    private void matieres() {
        List<ByteBuffer> im = new ArrayList<>(); List<String> co = new ArrayList<>(); long pixels = 0;
        for (JsonElement e : liste(o, "images", 32)) { JsonObject x = e.getAsJsonObject(); if (x.has("uri")) { String u = x.get("uri").getAsString(); exige(u.startsWith("scene:") && u.length() < 50, "image ailleurs"); im.add(null); co.add(u.substring(6)); continue; }
            JsonObject v = o.getAsJsonArray("bufferViews").get(x.get("bufferView").getAsInt()).getAsJsonObject(); int d = entier(v, "byteOffset", 0), l = v.get("byteLength").getAsInt(); exige(d >= 0 && l > 24 && (long) d + l <= bin.capacity(), "image"); byte[] q = new byte[l]; bin.get(d, q); ByteBuffer b = png(q); exige((pixels += (long) b.getInt(16) * b.getInt(20)) <= 16L << 20, "image trop grande"); im.add(b); co.add(null); }
        images = im.toArray(ByteBuffer[]::new); communes = co.toArray(String[]::new); JsonArray tex = liste(o, "textures", 64); List<Matiere> r = new ArrayList<>();
        for (JsonElement e : liste(o, "materials", 64)) { JsonObject m = e.getAsJsonObject(), p = m.has("pbrMetallicRoughness") ? m.getAsJsonObject("pbrMetallicRoughness") : new JsonObject(); int i = -1; if (p.has("baseColorTexture")) { i = tex.get(p.getAsJsonObject("baseColorTexture").get("index").getAsInt()).getAsJsonObject().get("source").getAsInt(); exige(i >= 0 && i < images.length, "image"); } float[] l = nombres(m, "emissiveFactor", new float[3], 0, 1); float f = m.has("extensions") && m.getAsJsonObject("extensions").has("KHR_materials_emissive_strength") ? nombre(m.getAsJsonObject("extensions").getAsJsonObject("KHR_materials_emissive_strength"), "emissiveStrength", 1, 0, 50) : 1; for (int k = 0; k < 3; k++) l[k] *= f; JsonObject ex = m.has("extras") ? m.getAsJsonObject("extras") : new JsonObject(); String a = m.has("alphaMode") ? m.get("alphaMode").getAsString() : "OPAQUE";
            r.add(new Matiere(nombres(p, "baseColorFactor", new float[]{1, 1, 1, 1}, 0, 1), nombre(p, "metallicFactor", 1, 0, 1), nombre(p, "roughnessFactor", 1, .04f, 1), l, i, a.equals("BLEND"), a.equals("MASK") ? nombre(m, "alphaCutoff", .5f, 0, 1) : 0, m.has("doubleSided") && m.get("doubleSided").getAsBoolean(), m.has("extensions") && m.getAsJsonObject("extensions").has("KHR_materials_unlit"), ex.has("ciel") && ex.get("ciel").getAsBoolean(), nombre(ex, "v_par_m", 0, -1e3f, 1e3f))); }
        r.add(new Matiere(new float[]{1, 1, 1, 1}, 0, .8f, new float[3], -1, false, 0, false, false, false, 0)); matieres = r.toArray(Matiere[]::new);
    }
    private void os(JsonArray no) {
        JsonObject s = liste(o, "skins", 1).get(0).getAsJsonObject(); JsonArray j = s.getAsJsonArray("joints"); exige(j.size() > 0 && j.size() <= OS, "os"); int n = j.size(); Map<Integer, Integer> rang = new HashMap<>(); for (int i = 0; i < n; i++) exige(rang.put(j.get(i).getAsInt(), i) == null, "os"); Suite inv = s.has("inverseBindMatrices") ? new Suite(s.get("inverseBindMatrices").getAsInt(), OS) : null; exige(inv == null || inv.k == 16 && inv.n == n && inv.type == 5126, "os"); int[] pa = new int[n]; Arrays.fill(pa, -1);
        for (int i = 0; i < n; i++) { JsonObject x = no.get(j.get(i).getAsInt()).getAsJsonObject(); if (x.has("children")) for (JsonElement e : x.getAsJsonArray("children")) { Integer k = rang.get(e.getAsInt()); if (k != null) { exige(pa[k] < 0, "os"); pa[k] = i; } } } os = new Os[n];
        for (int i = 0; i < n; i++) { exige(pa[i] < i, "un os vient après son parent"); JsonObject x = no.get(j.get(i).getAsInt()).getAsJsonObject(); float[] p = nombres(x, "translation", new float[3], -1e4f, 1e4f), r = nombres(x, "rotation", new float[]{0, 0, 0, 1}, -1, 1), e = nombres(x, "scale", new float[]{1, 1, 1}, -1e3f, 1e3f), m = new float[16]; if (inv != null) for (int k = 0; k < 16; k++) { m[k] = inv.f(i, k); exige(Float.isFinite(m[k]), "os"); } os[i] = new Os(pa[i], new Vector3f(p), new Quaternionf(r[0], r[1], r[2], r[3]), new Vector3f(e), inv == null ? new Matrix4f() : new Matrix4f().set(m)); }
        List<Animation> la = new ArrayList<>(); int cles = 0; for (JsonElement e : liste(o, "animations", 64)) { JsonObject a = e.getAsJsonObject(); JsonArray sa = a.getAsJsonArray("samplers"); List<Piste> lp = new ArrayList<>(); float d = 0; exige(a.getAsJsonArray("channels").size() <= OS * 3, "pistes");
            for (JsonElement c : a.getAsJsonArray("channels")) { JsonObject t = c.getAsJsonObject().getAsJsonObject("target"), q = sa.get(c.getAsJsonObject().get("sampler").getAsInt()).getAsJsonObject(); Integer k = t.has("node") ? rang.get(t.get("node").getAsInt()) : null; int quoi = List.of("translation", "rotation", "scale").indexOf(t.get("path").getAsString()); if (k == null || quoi < 0) continue; String in = q.has("interpolation") ? q.get("interpolation").getAsString() : "LINEAR"; exige(!in.equals("CUBICSPLINE"), "CUBICSPLINE"); Suite x = new Suite(q.get("input").getAsInt(), 20000), y = new Suite(q.get("output").getAsInt(), 20000); exige(x.k == 1 && y.k == (quoi == 1 ? 4 : 3) && x.n == y.n && x.n > 0 && (cles += x.n) < 200_000, "piste"); float[] tt = new float[x.n], v = new float[x.n * y.k]; for (int i = 0; i < x.n; i++) { tt[i] = x.f(i, 0); exige(tt[i] >= (i == 0 ? 0 : tt[i - 1]) && tt[i] < 3600, "piste"); for (int m = 0; m < y.k; m++) { v[i * y.k + m] = y.f(i, m); exige(Float.isFinite(v[i * y.k + m]), "piste"); } } d = Math.max(d, tt[x.n - 1]); lp.add(new Piste(k, quoi, tt, v, in.equals("STEP"))); }
            la.add(new Animation(a.has("name") ? a.get("name").getAsString() : "", Math.max(d, .01f), lp.toArray(Piste[]::new))); } animations = la.toArray(Animation[]::new);
    }

    public Animation animation(String nom) { for (Animation a : animations) if (a.nom.equals(nom)) return a; return null; }
    /** Les os à l'instant t, rangés 3 lignes de 4 par os dans f. */
    public void poser(Animation a, double t, float[] f) {
        int n = os.length; Vector3f[] p = new Vector3f[n], e = new Vector3f[n]; Quaternionf[] r = new Quaternionf[n]; for (int i = 0; i < n; i++) { p[i] = os[i].p; e[i] = os[i].e; r[i] = os[i].r; }
        if (a != null) { float s = (float) (((t % a.duree) + a.duree) % a.duree); for (Piste q : a.pistes) { int i = Arrays.binarySearch(q.t, s); if (i < 0) i = -i - 2; int x = Math.clamp(i, 0, q.t.length - 1), y = Math.min(x + 1, q.t.length - 1); float g = q.marche || y == x || i < 0 ? 0 : (s - q.t[x]) / Math.max(1e-6f, q.t[y] - q.t[x]); if (q.quoi == 1) r[q.os] = new Quaternionf(q.v[x * 4], q.v[x * 4 + 1], q.v[x * 4 + 2], q.v[x * 4 + 3]).slerp(new Quaternionf(q.v[y * 4], q.v[y * 4 + 1], q.v[y * 4 + 2], q.v[y * 4 + 3]), g); else { Vector3f v = new Vector3f(q.v[x * 3], q.v[x * 3 + 1], q.v[x * 3 + 2]).lerp(new Vector3f(q.v[y * 3], q.v[y * 3 + 1], q.v[y * 3 + 2]), g); if (q.quoi == 0) p[q.os] = v; else e[q.os] = v; } } }
        Matrix4f[] m = new Matrix4f[n]; Matrix4f k = new Matrix4f(); for (int i = 0; i < n; i++) { m[i] = new Matrix4f().translationRotateScale(p[i], r[i], e[i]); if (os[i].parent >= 0) m[i].mulLocal(m[os[i].parent]); m[i].mul(os[i].inverse, k); lignes(k, f, i * 12); }
    }
    static void lignes(Matrix4f m, float[] f, int i) { f[i] = m.m00(); f[i + 1] = m.m10(); f[i + 2] = m.m20(); f[i + 3] = m.m30(); f[i + 4] = m.m01(); f[i + 5] = m.m11(); f[i + 6] = m.m21(); f[i + 7] = m.m31(); f[i + 8] = m.m02(); f[i + 9] = m.m12(); f[i + 10] = m.m22(); f[i + 11] = m.m32(); }
}
