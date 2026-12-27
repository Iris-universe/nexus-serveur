package nexus.pions.client;

import java.io.*;
import java.util.*;
import java.util.zip.*;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.*;
import net.minecraft.server.packs.metadata.MetadataSectionSerializer;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.server.packs.resources.IoSupplier;
import nexus.pions.*;

/** Les ressources reçues, en mémoire : chaque fichier est contrôlé avant d'être montré au jeu, jamais écrit sous un nom choisi par le serveur. */
public class Paquet implements PackResources {
    static final int FICHIERS = 80_000, IMAGE = 4096, TEXTE = 4 << 20, SON = 16 << 20; static final long TOTAL = 768L << 20, PIXELS = 256L << 20;
    final NavigableMap<String, byte[]> f = new TreeMap<>(); final Set<String> espaces = new HashSet<>(); public final Map<String, Integer> refus = new TreeMap<>();
    Paquet(byte[] zip) throws IOException {
        long total = 0, pixels = 0; int n = 0;
        try (var z = new ZipInputStream(new ByteArrayInputStream(zip))) {
            for (ZipEntry e; (e = z.getNextEntry()) != null;) {
                if (++n > FICHIERS) throw new IOException("trop de fichiers"); var nom = e.getName(); if (!Accueil.permis(nom)) throw new IOException("chemin interdit : " + nom);
                int max = nom.endsWith(".ogg") ? SON : TEXTE; var b = z.readNBytes(max + 1); if (b.length > max) throw new IOException("fichier trop gros : " + nom); if ((total += b.length) > TOTAL) throw new IOException("trop gros une fois ouvert");
                var r = verifier(nom, b); if (r != null) { refus.merge(r, 1, Integer::sum); continue; }
                if (nom.endsWith(".png")) { var d = new DataInputStream(new ByteArrayInputStream(b, 16, 8)); if ((pixels += (long) d.readInt() * d.readInt()) > PIXELS) throw new IOException("trop de pixels"); }
                f.put(nom, b); espaces.add(nom.split("/")[1]);
            }
        }
        Etranger.LOG.info("Images et sons ouverts : {} fichiers, {} Mo, {} Mpixels, refusés {}", f.size(), total >> 20, pixels >> 20, refus);
    }
    /** Ce que ce PC accepte d'images (client/aisance) : les plus grandes sont réduites de moitié, autant de fois qu'il faut. Le serveur n'y peut rien, et l'univers reste entier. Sur n'importe quel fil. */
    long points; /* ce que ses images prennent encore */
    void alleger(int cote, long budget) {
        var l = new ArrayList<nexus.client.aisance.Reduction.Image>(); f.forEach((k, b) -> { if (k.endsWith(".png")) { var d = java.nio.ByteBuffer.wrap(b, 16, 8); l.add(new nexus.client.aisance.Reduction.Image(k, d.getInt(), d.getInt())); } });
        var plan = nexus.client.aisance.Reduction.plan(l, cote, budget); for (var i : l) points += (long) i.l() * i.h() >> 2 * plan.getOrDefault(i.nom(), 0); if (plan.isEmpty()) return; long t = System.nanoTime(); int[] n = {0};
        plan.entrySet().parallelStream().limit(100_000).forEach(e -> { try { byte[] m = f.get(e.getKey() + ".mcmeta"), mm = m == null ? null : animation(m, 1 << e.getValue()); if (m != null && mm == null) return; byte[] b = moitie(f.get(e.getKey()), 1 << e.getValue()); synchronized (n) { f.replace(e.getKey(), b); if (mm != null) f.replace(e.getKey() + ".mcmeta", mm); n[0]++; } } catch (IOException | RuntimeException x) { Etranger.LOG.warn("Image {} pas réduite : {}", e.getKey(), x.toString()); } });
        Etranger.LOG.info("Images réduites pour ce PC : {} sur {}, en {} ms", n[0], l.size(), (System.nanoTime() - t) / 1_000_000);
    }
    /** Les pas d'une animation, s'ils sont écrits, se réduisent avec elle ; null : ils ne se divisent pas, l'image reste entière. */
    private static byte[] animation(byte[] m, int k) {
        var o = com.google.gson.JsonParser.parseString(new String(m, java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject(); if (!o.has("animation")) return m; var a = o.getAsJsonObject("animation");
        for (String c : List.of("width", "height")) if (a.has(c)) { int v = a.get(c).getAsInt(); if (v % k != 0) return null; a.addProperty(c, v / k); } return o.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8);
    }
    /** La moyenne de chaque carré de k points, les points transparents ne comptant pas dans la couleur. */
    private static byte[] moitie(byte[] b, int k) throws IOException {
        try (var a = com.mojang.blaze3d.platform.NativeImage.read(b); var r = new com.mojang.blaze3d.platform.NativeImage(a.getWidth() / k, a.getHeight() / k, false)) {
            for (int y = 0; y < r.getHeight(); y++) for (int x = 0; x < r.getWidth(); x++) { long s0 = 0, s1 = 0, s2 = 0, s3 = 0; for (int j = 0; j < k; j++) for (int i = 0; i < k; i++) { int p = a.getPixelRGBA(x * k + i, y * k + j), w = p >>> 24; s0 += (long) (p & 255) * w; s1 += (long) (p >> 8 & 255) * w; s2 += (long) (p >> 16 & 255) * w; s3 += w; }
                r.setPixelRGBA(x, y, s3 == 0 ? 0 : (int) (s3 / (k * k)) << 24 | (int) (s2 / s3) << 16 | (int) (s1 / s3) << 8 | (int) (s0 / s3)); }
            return r.asByteArray();
        }
    }
    static String verifier(String n, byte[] b) throws IOException {
        if (n.endsWith(".png")) { if (b.length < 33 || b[0] != (byte) 0x89 || b[1] != 'P' || b[2] != 'N' || b[3] != 'G') return "image fausse"; var d = new DataInputStream(new ByteArrayInputStream(b, 16, 8)); int l = d.readInt(), h = d.readInt(); return l < 1 || h < 1 || l > IMAGE || h > IMAGE * 4 ? "image démesurée" : null; }
        if (n.endsWith(".ogg")) return b.length < 4 || b[0] != 'O' || b[1] != 'g' || b[2] != 'g' ? "son faux" : null;
        if (n.endsWith(".json") || n.endsWith(".mcmeta")) { int p = 0, m = 0; boolean s = false; for (int i = 0; i < b.length; i++) { byte c = b[i]; if (s) { if (c == '\\') i++; else if (c == '"') s = false; } else if (c == '"') s = true; else if (c == '{' || c == '[') m = Math.max(m, ++p); else if (c == '}' || c == ']') p--; } return m > 64 ? "texte trop imbriqué" : null; }
        return null;
    }
    public IoSupplier<InputStream> getRootResource(String... p) { return null; }
    public IoSupplier<InputStream> getResource(PackType t, ResourceLocation l) { if (t != PackType.CLIENT_RESOURCES) return null; var b = f.get("assets/" + l.getNamespace() + "/" + l.getPath()); return b == null ? null : () -> new ByteArrayInputStream(b); }
    public void listResources(PackType t, String ns, String chemin, ResourceOutput o) {
        if (t != PackType.CLIENT_RESOURCES) return; var pre = "assets/" + ns + "/"; var p = pre + chemin + "/";
        for (var e : f.tailMap(p).entrySet()) { if (!e.getKey().startsWith(p)) break; var l = ResourceLocation.tryBuild(ns, e.getKey().substring(pre.length())); var b = e.getValue(); if (l != null) o.accept(l, () -> new ByteArrayInputStream(b)); }
    }
    public Set<String> getNamespaces(PackType t) { return t == PackType.CLIENT_RESOURCES ? espaces : Set.of(); }
    public <T> T getMetadataSection(MetadataSectionSerializer<T> s) { return null; }
    public PackLocationInfo location() { return new PackLocationInfo("nexus_etranger", Component.literal("Univers"), PackSource.SERVER, Optional.empty()); }
    public void close() {}
    byte[] lire(ResourceLocation k, String dossier, String fin) { return f.get("assets/" + k.getNamespace() + "/" + dossier + "/" + k.getPath() + fin); }
    /** Tout ce qui est dans un dossier, tous espaces confondus : nom → octets. */
    Map<ResourceLocation, byte[]> dossier(String d, String fin) { var r = new LinkedHashMap<ResourceLocation, byte[]>(); f.forEach((k, v) -> { int i = k.indexOf('/', 7); if (i > 0 && k.startsWith(d + "/", i + 1) && k.endsWith(fin)) { var l = ResourceLocation.tryBuild(k.substring(7, i), k.substring(i + d.length() + 2, k.length() - fin.length())); if (l != null) r.put(l, v); } }); return r; }
    static net.minecraft.server.packs.resources.Resource ressource(Paquet p, byte[] b, byte[] meta) { return new net.minecraft.server.packs.resources.Resource(p, () -> new ByteArrayInputStream(b), () -> meta == null ? net.minecraft.server.packs.resources.ResourceMetadata.EMPTY : net.minecraft.server.packs.resources.ResourceMetadata.fromJsonStream(new ByteArrayInputStream(meta))); }
}
