package nexus;

import com.google.gson.*;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.nbt.*;
import net.minecraft.server.MinecraftServer;

/**
 * Un disque passé dans un autre univers (par l'inventaire commun, ou avant la 0.73) : la pièce porte son nom et la clé de l'univers où dorment ses fichiers. Allumé ici, il va les chercher là-bas par le courrier signé, sous un nom neuf ; une fois reçus en entier et vérifiés, l'autre les efface.
 * Un univers ne donne que les disques partis de chez lui (`partis.json`) : connaître le nom d'un disque resté là ne sert à rien.
 */
final class Demenage {
    private static final org.slf4j.Logger JOURNAL = com.mojang.logging.LogUtils.getLogger(); private static final int MORCEAU = 180_000; private static final Set<String> EN_ROUTE = ConcurrentHashMap.newKeySet();
    private static Set<String> partis = ConcurrentHashMap.newKeySet(); private static volatile Path dossier;
    static void demarrer(Path d) { EN_ROUTE.clear(); Set<String> n = ConcurrentHashMap.newKeySet(); try { for (JsonElement e : JsonParser.parseString(Files.readString(d.resolve("partis.json"))).getAsJsonArray()) n.add(e.getAsString()); } catch (IOException | RuntimeException e) { /* aucun */ } partis = n; dossier = d; }
    private static synchronized void noter() { Path d = dossier; if (d == null) return; JsonArray a = new JsonArray(); partis.forEach(a::add); try { Files.createDirectories(d); Files.writeString(d.resolve("partis.p"), a.toString()); Files.move(d.resolve("partis.p"), d.resolve("partis.json"), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE); } catch (IOException e) { JOURNAL.warn("La liste des disques partis ne s'écrit pas : {}", e.toString()); } }

    // --- il part ---------------------------------------------------------------------------------------------------------------
    /** Ceci passe chez un autre (Commun) : les disques d'ici qu'il y a dedans, même au fond d'une boîte ou d'un portable, pourront y être demandés. */
    static void partir(Tag t) { Set<String> n = new HashSet<>(); chercher(t, n, 0); if (partis.addAll(n)) noter(); }
    private static void chercher(Tag t, Set<String> n, int prof) {
        if (prof > 64) return; if (t instanceof CompoundTag c) { if (c.contains("disque", Tag.TAG_STRING) && c.getString("chez").equals(Origine.publique()) && c.getString("disque").matches("[a-z0-9]{8,32}")) n.add(c.getString("disque")); for (String k : c.getAllKeys()) chercher(c.get(k), n, prof + 1); } else if (t instanceof ListTag l) for (Tag x : l) chercher(x, n, prof + 1);
    }
    /** Il est rentré, et sert ici : son ancien nom, connu ailleurs, ne vaut plus rien. Rend le nouveau. */
    static String rentrer(Path d, String k) {
        if (!partis.contains(k)) return k; String n = Ordi.neuf(); try { Files.move(d.resolve(Disque.nom(k)), d.resolve(Disque.nom(n)), StandardCopyOption.ATOMIC_MOVE); } catch (IOException e) { return k; } partis.remove(k); noter(); return n;
    }
    /** Un univers demande un morceau de disque {id, de}, une base {base, de}, ou dit qu'il a tout {id, fini}. */
    static Voisins.Reponse repondre(byte[] b) throws Exception {
        JsonObject o = JsonParser.parseString(new String(b, StandardCharsets.UTF_8)).getAsJsonObject(); Path d = dossier; if (d == null) return new Voisins.Reponse(409, "pas prêt"); String id = Univers.texte(o, "id", ""); if (!id.matches("[a-z0-9]{8,32}") || !partis.contains(id)) return new Voisins.Reponse(404, "pas ici");
        return Ordi.disque(() -> {
            Path p = d.resolve(Disque.nom(id)); if (Ordi.ouvert(id)) return new Voisins.Reponse(409, "il tourne"); if (!Files.isRegularFile(p)) return new Voisins.Reponse(404, "pas ici");
            if (o.has("fini")) { long n = Files.size(p); Files.delete(p); Disque.PRIS.addAndGet(-n); partis.remove(id); noter(); return new Voisins.Reponse(200, "ok"); }
            if (o.has("base")) { p = d.resolve("base-" + Disque.baseDe(p) + ".gz"); if (!Files.isRegularFile(p)) return new Voisins.Reponse(404, "pas de base"); }
            long de = o.get("de").getAsLong(); try (var c = Files.newByteChannel(p)) { if (de < 0 || de > c.size()) return new Voisins.Reponse(409, "hors du disque"); var t = java.nio.ByteBuffer.allocate((int) Math.min(MORCEAU, c.size() - de)); c.position(de); while (t.hasRemaining() && c.read(t) >= 0) ; return new Voisins.Reponse(200, c.size() + " " + Base64.getEncoder().encodeToString(Arrays.copyOf(t.array(), t.position()))); }
        });
    }

    // --- il arrive -------------------------------------------------------------------------------------------------------------
    static boolean loin(CompoundTag r) { String c = r.getString("chez"); return !r.getString("disque").isEmpty() && !c.isEmpty() && !c.equals(Origine.publique()); }
    /** Va chercher ses fichiers. `apres` reçoit, sur le fil du jeu, son nom d'ici, ou null s'ils ne sont pas venus : la pièce ne change pas, on réessaiera. */
    static void venir(MinecraftServer s, CompoundTag r, java.util.function.Consumer<String> apres) {
        String k = r.getString("disque"), chez = r.getString("chez"); Path d = dossier; if (d == null || !k.matches("[a-z0-9]{8,32}") || !EN_ROUTE.add(k)) return;
        Thread.ofVirtual().name("nexus-disque-" + k).start(() -> { String n = null; try { n = tirer(d, k, chez); } catch (Exception e) { JOURNAL.info("Les fichiers d'un disque ne sont pas venus : {}", e.toString()); } finally { EN_ROUTE.remove(k); } String nom = n; s.execute(() -> apres.accept(nom)); });
    }
    private static String tirer(Path d, String k, String chez) throws Exception {
        // déjà venu, juste avant une panne : le monde l'avait oublié
        Path venu = d.resolve(k + ".venu"); if (Files.exists(venu)) { String n = Files.readString(venu).strip(); if (Files.exists(d.resolve(Disque.nom(n)))) return n; }
        Voisins.Voisin v = Voisins.parSignature(chez); if (v == null) throw new IOException("univers inconnu ici"); Files.createDirectories(d); String n = Ordi.neuf(); Path t = d.resolve(k + ".arrive"), base = d.resolve(k + ".base");
        try {
            long pris = morceaux(v, k, false, t, Disque.PLUS_GRAND); String b = Disque.baseDe(t); if (!Disque.connue(b, d)) { morceaux(v, k, true, base, 64 << 20); Disque.adopter(base, b, d); }
            Path p = d.resolve(Disque.nom(n)); Files.move(t, p, StandardCopyOption.ATOMIC_MOVE); try { Disque.verifier(p, d); } catch (IOException | RuntimeException e) { Files.deleteIfExists(p); throw e; } Disque.PRIS.addAndGet(pris); Files.writeString(venu, n);
        } finally { Files.deleteIfExists(t); Files.deleteIfExists(base); }
        fini(v, k, 0); return n;
    }
    private static long morceaux(Voisins.Voisin v, String k, boolean base, Path t, long max) throws Exception {
        long de = 0, taille; try (var o = Files.newOutputStream(t)) { do {
            JsonObject q = new JsonObject(); q.addProperty("id", k); q.addProperty("de", de); if (base) q.addProperty("base", true); var r = Voisins.demander(v, "/disque", q.toString().getBytes(StandardCharsets.UTF_8)); if (r.code() != 200) throw new IOException(v.id + " : " + r.texte());
            int i = r.texte().indexOf(' '); taille = Long.parseLong(r.texte().substring(0, i)); if (taille <= 0 || taille > max || !base && Disque.PRIS.get() + taille > Disque.plafond) throw new IOException("trop gros pour ici"); byte[] b = Base64.getDecoder().decode(r.texte().substring(i + 1)); if (b.length == 0 || de + b.length > taille) throw new IOException("morceau faux"); o.write(b); de += b.length;
        } while (de < taille); } return taille;
    }
    /** On le redit s'il n'a pas entendu : tant qu'il ne l'a pas effacé, personne ne peut plus s'en servir là-bas, la pièce est ici. */
    private static void fini(Voisins.Voisin v, String k, int essai) { JsonObject q = new JsonObject(); q.addProperty("id", k); q.addProperty("fini", true); try { Voisins.demander(v, "/disque", q.toString().getBytes(StandardCharsets.UTF_8)); } catch (Exception e) { if (essai < 5) Voisins.plusTard(() -> Thread.ofVirtual().start(() -> fini(v, k, essai + 1)), 30); } }
    private Demenage() {}
}
