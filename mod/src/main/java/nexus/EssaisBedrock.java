package nexus;

import com.google.gson.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.*;
import net.minecraft.gametest.framework.*;
import net.neoforged.neoforge.gametest.*;

/** Une porte vers un monde Bedrock : ce qu'un serveur accepte comme adresse, ce qu'un jeu garde d'un addon. Le passage lui-même : outils/banc-pc/essai-bedrock.py, dans le vrai jeu. */
@GameTestHolder("nexus")
@PrefixGameTestTemplate(false)
public class EssaisBedrock {
    @GameTest(template = "vide") public static void une_adresse_bedrock(GameTestHelper h) {
        for (String a : List.of("exemple.org:19132", "10.0.0.2:19132", "nethernet-lan://192.168.1.4:19132")) if (!Acces.bedrock(a)) h.fail("refusée : " + a);
        for (String a : List.of("exemple.org", "exemple.org:0", "exemple.org:70000", "file:///etc/passwd", "unix:/tmp/x:1", "a b:19132", "nexus|x:19132", "-x:19132", "https://exemple.org:443", "x".repeat(90) + ":19132")) if (Acces.bedrock(a)) h.fail("acceptée : " + a); h.succeed();
    }
    @GameTest(template = "vide") public static void un_monde_bedrock_est_un_univers(GameTestHelper h) {
        var s = h.getLevel().getServer(); var c = s.createCommandSourceStack().withSuppressedOutput(); s.getCommands().performPrefixedCommand(c, "nexus bedrock ajouter essai_bdk \"exemple.org:19132\" Essai"); var v = Voisins.voisin("essai_bdk");
        if (v == null || !v.scene || !v.entree.equals("bedrock:exemple.org:19132")) h.fail("pas dans les univers"); s.getCommands().performPrefixedCommand(c, "nexus bedrock ajouter essai_bdk2 \"file:x\" Essai"); if (Voisins.voisin("essai_bdk2") != null) h.fail("adresse refusée, mais posée");
        s.getCommands().performPrefixedCommand(c, "nexus bedrock retirer essai_bdk"); if (Voisins.voisin("essai_bdk") != null) h.fail("retiré, mais toujours là"); h.succeed();
    }
    private static byte[] png(int l, int c) { ByteArrayOutputStream b = new ByteArrayOutputStream(); try (DataOutputStream d = new DataOutputStream(b)) { d.writeLong(0x89504E470D0A1A0AL); d.writeInt(13); d.writeInt(0x49484452); d.writeInt(l); d.writeInt(c); d.writeInt(0); } catch (IOException e) { throw new UncheckedIOException(e); } return b.toByteArray(); }
    private static SortedMap<String, byte[]> lire(Map<String, byte[]> m) throws IOException { ByteArrayOutputStream b = new ByteArrayOutputStream(); try (ZipOutputStream z = new ZipOutputStream(b)) { for (var e : m.entrySet()) { z.putNextEntry(new ZipEntry(e.getKey())); z.write(e.getValue()); z.closeEntry(); } } SortedMap<String, byte[]> r = new TreeMap<>(); Habits.lire(new ByteArrayInputStream(b.toByteArray()), r); return r; }
    @GameTest(template = "vide") public static void un_addon_n_apporte_que_des_formes_et_des_images(GameTestHelper h) throws IOException {
        byte[] j = "{}".getBytes(StandardCharsets.UTF_8); Map<String, byte[]> m = new LinkedHashMap<>(); List<String> oui = List.of("assets/viabedrock/models/custom_blocks/a/b/world.json", "assets/viabedrock/textures/item/a.png", "assets/minecraft/blockstates/note_block.json");
        for (String n : oui) m.put(n, n.endsWith("png") ? png(16, 16) : j); m.put("assets/viabedrock/textures/item/geante.png", png(8192, 16)); m.put("assets/viabedrock/textures/item/fausse.png", j); m.put("assets/viabedrock/models/casse.json", "[".getBytes(StandardCharsets.UTF_8));
        for (String n : List.of("assets/viabedrock/models/../../../x.json", "../x.json", "assets/minecraft/shaders/core/x.json", "assets/minecraft/lang/fr_fr.json", "assets/minecraft/blockstates/stone.json", "assets/minecraft/textures/block/stone.png", "assets/viabedrock/font/x.json", "assets/viabedrock/sounds/x.ogg")) m.put(n, n.endsWith("png") ? png(16, 16) : j);
        var r = lire(m); if (!r.keySet().equals(new TreeSet<>(oui))) h.fail("gardé : " + r.keySet());
        Map<String, byte[]> trop = new LinkedHashMap<>(); for (int i = 0; i < 12_001; i++) trop.put("assets/viabedrock/models/" + i + ".json", j); try { lire(trop); h.fail("trop de fichiers, et accepté"); } catch (IOException e) { h.succeed(); }
    }
    private static JsonObject tourne(String r) throws IOException { String n = "assets/viabedrock/models/a.json"; return JsonParser.parseString(new String(lire(Map.of(n, ("{\"textures\":{},\"elements\":[{\"from\":[0,0,0],\"to\":[1,1,1],\"rotation\":" + r + "}]}").getBytes(StandardCharsets.UTF_8))).get(n), StandardCharsets.UTF_8)).getAsJsonObject(); }
    /** Cette version du jeu refuse tout le modèle si un seul cube est tourné autrement qu'elle ne l'attend. */
    @GameTest(template = "vide") public static void un_cube_penche_reste_penche(GameTestHelper h) throws IOException {
        var droit = tourne("{\"x\":0,\"y\":0,\"z\":0,\"origin\":[8,8,8]}").getAsJsonArray("elements").get(0).getAsJsonObject(); if (droit.has("rotation")) h.fail("un cube droit n'a pas de rotation");
        var simple = tourne("{\"x\":0,\"y\":-22.5,\"z\":0,\"origin\":[8,8,8]}").getAsJsonArray("elements").get(0).getAsJsonObject().getAsJsonObject("rotation"); if (!simple.get("axis").getAsString().equals("y") || simple.get("angle").getAsFloat() != -22.5f) h.fail("mal tourné : " + simple);
        var libre = tourne("{\"x\":0,\"y\":0,\"z\":90,\"origin\":[8,0,16]}"); if (!libre.has("loader") || libre.has("elements")) h.fail("pas en morceaux : " + libre); var t = libre.getAsJsonObject("children").getAsJsonObject("tour0").getAsJsonObject("transform"); var q = t.getAsJsonArray("rotation"); if (Math.abs(q.get(2).getAsFloat() - .70710677f) > 1e-5 || t.getAsJsonArray("origin").get(0).getAsFloat() != .5f || t.getAsJsonArray("origin").get(2).getAsFloat() != 1) h.fail("mauvais tour : " + t); h.succeed();
    }
}
