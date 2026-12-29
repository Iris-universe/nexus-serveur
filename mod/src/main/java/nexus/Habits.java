package nexus;

import com.google.gson.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.*;

/** Ce qu'on garde des blocs et des créatures d'un addon Bedrock (client/Parure) : des formes et des images, dans leur espace de noms à eux, comptées et pesées. Tout le reste du paquet est ignoré. */
public final class Habits {
    public static final String ESPACE = "viabedrock"; private static final int OCTETS = 96 << 20, FICHIERS = 12_000, UN = 8 << 20, COTE = 2048;

    private static boolean garde(String n) { return n.matches("assets/" + ESPACE + "/(models/[a-z0-9_./-]+\\.json|textures/[a-z0-9_./-]+\\.png(\\.mcmeta)?)") && !n.contains("..") || n.equals("assets/minecraft/blockstates/note_block.json"); }
    /** Une image PNG raisonnable : sa taille se lit dans ses 24 premiers octets. */
    private static boolean image(byte[] b) { return b.length > 24 && b[0] == (byte) 0x89 && b[1] == 'P' && cote(b, 16) && cote(b, 20); }
    private static boolean cote(byte[] b, int i) { int n = (b[i] & 255) << 24 | (b[i + 1] & 255) << 16 | (b[i + 2] & 255) << 8 | b[i + 3] & 255; return n > 0 && n <= COTE; }

    public static void lire(InputStream i, SortedMap<String, byte[]> la) throws IOException {
        long total = 0; for (byte[] b : la.values()) total += b.length; int vus = 0;
        try (ZipInputStream z = new ZipInputStream(i)) { for (ZipEntry e; (e = z.getNextEntry()) != null; ) {
            if (++vus > FICHIERS * 2) throw new IOException("trop de fichiers"); byte[] b = z.readNBytes(UN + 1); total += b.length; if (total > OCTETS) throw new IOException("trop lourd"); String n = e.getName(); if (b.length > UN || !garde(n) || n.endsWith(".png") && !image(b) || n.endsWith("json") && !json(b)) continue;
            if (n.endsWith("note_block.json")) b = connus(b); if (n.contains("/models/")) try { b = tourner(b); } catch (RuntimeException x) { continue; } la.put(n, b); if (la.size() > FICHIERS) throw new IOException("trop de fichiers");
        } }
    }
    /** Les instruments que cette version n'a pas : le jeu s'en plaindrait un par un. */
    private static byte[] connus(byte[] b) {
        JsonObject o = JsonParser.parseString(new String(b, StandardCharsets.UTF_8)).getAsJsonObject(); if (!(o.get("variants") instanceof JsonObject v)) return b; Set<String> la = new HashSet<>(); for (var i : net.minecraft.world.level.block.state.properties.NoteBlockInstrument.values()) la.add(i.getSerializedName());
        v.keySet().removeIf(k -> { for (String x : k.split(",")) if (x.startsWith("instrument=") && !la.contains(x.substring(11))) return true; return false; }); return o.toString().getBytes(StandardCharsets.UTF_8);
    }
    private static boolean json(byte[] b) { try { return JsonParser.parseString(new String(b, StandardCharsets.UTF_8)).isJsonObject(); } catch (RuntimeException | StackOverflowError e) { return false; } }

    /** Cette version du jeu ne tourne un cube que d'un quart de quart de tour, autour d'un seul axe : les autres vont chacun dans un morceau de modèle, tourné en entier. */
    private static byte[] tourner(byte[] b) {
        JsonObject o = JsonParser.parseString(new String(b, StandardCharsets.UTF_8)).getAsJsonObject(); if (!(o.get("elements") instanceof JsonArray es)) return b; JsonArray droits = new JsonArray(); Map<String, JsonArray> tournes = new LinkedHashMap<>(); Map<String, JsonObject> tours = new HashMap<>();
        for (JsonElement x : es) {
            if (!(x instanceof JsonObject e)) continue; if (!(e.get("rotation") instanceof JsonObject r) || r.has("axis")) { droits.add(e); continue; } e.remove("rotation"); float rx = nombre(r, "x"), ry = nombre(r, "y"), rz = nombre(r, "z"); int n = (rx != 0 ? 1 : 0) + (ry != 0 ? 1 : 0) + (rz != 0 ? 1 : 0); float seul = rx + ry + rz;
            if (n == 0) { droits.add(e); continue; } if (n == 1 && Math.abs(seul) <= 45 && seul % 22.5f == 0) { JsonObject q = new JsonObject(); q.add("origin", r.get("origin")); q.addProperty("axis", rx != 0 ? "x" : ry != 0 ? "y" : "z"); q.addProperty("angle", seul); e.add("rotation", q); droits.add(e); continue; }
            String k = r.toString(); if (!tours.containsKey(k) && tours.size() >= 256) { droits.add(e); continue; } tournes.computeIfAbsent(k, i -> new JsonArray()).add(e); tours.putIfAbsent(k, tour(rx, ry, rz, r.get("origin")));
        }
        o.add("elements", droits); if (!tournes.isEmpty()) { JsonObject m = new JsonObject(), parts = new JsonObject(); if (!droits.isEmpty()) parts.add("droit", morceau(o, droits, null)); int i = 0; for (var x : tournes.entrySet()) parts.add("tour" + i++, morceau(o, x.getValue(), tours.get(x.getKey()))); m.addProperty("loader", "neoforge:composite"); for (String k : List.of("textures", "display")) if (o.has(k)) m.add(k, o.get(k)); m.add("children", parts); o = m; }
        return o.toString().getBytes(StandardCharsets.UTF_8);
    }
    private static float nombre(JsonObject r, String k) { return r.has(k) ? r.get(k).getAsFloat() : 0; }
    private static JsonObject morceau(JsonObject o, JsonArray e, JsonObject tour) { JsonObject m = new JsonObject(); if (o.has("textures")) m.add("textures", o.get("textures")); m.add("elements", e); if (tour != null) m.add("transform", tour); return m; }
    private static JsonObject tour(float x, float y, float z, JsonElement origine) {
        var q = new org.joml.Quaternionf().rotationZYX((float) Math.toRadians(z), (float) Math.toRadians(y), (float) Math.toRadians(x)); JsonObject t = new JsonObject(); JsonArray r = new JsonArray(), c = new JsonArray(); for (float v : new float[]{q.x, q.y, q.z, q.w}) r.add(v); for (JsonElement v : origine.getAsJsonArray()) c.add(v.getAsFloat() / 16); t.add("rotation", r); t.add("origin", c); return t;
    }

    private Habits() {}
}
