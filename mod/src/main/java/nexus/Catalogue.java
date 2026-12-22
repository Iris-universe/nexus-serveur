package nexus;

import com.google.gson.*;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** La liste des pièces et des bions (catalogue.json) : ajouter un bion = ajouter une ligne là-bas. */
public final class Catalogue {
    public record Piece(String id, String nom, int prix) {}
    public record Bion(String id, String nom, String etat, int mm, boolean face, String effet, Map<String, Integer> recette) {
        /** Taille en cases de 16 mm (un bloc = 8 cases = 128 mm). */
        public int cases() { return Math.max(1, Math.min(8, (mm + 15) / 16)); }
        /** Se pose sur la grille d'un cubion (sinon c'est un bloc ou une machine). */
        public boolean surGrille() { return face || mm < 128; }
        public int cout() { int s = 0; for (var e : recette.entrySet()) s += PIECES.get(e.getKey()).prix * e.getValue(); return s; }
        public int couleur() { return switch (etat) { case "marche" -> 0x46BE78; case "essai" -> 0xEBA03C; default -> 0x9A8CFF; }; }
        public String etatEnClair() { return switch (etat) { case "marche" -> "marche en vrai"; case "essai" -> "à l'essai en vrai"; default -> "seulement une idée"; }; }
    }
    public static final Map<String, Piece> PIECES = new LinkedHashMap<>();
    public static final Map<String, Bion> BIONS = new LinkedHashMap<>();
    static {
        try (var r = new InputStreamReader(Objects.requireNonNull(Catalogue.class.getResourceAsStream("/catalogue.json")), StandardCharsets.UTF_8)) {
            JsonObject o = JsonParser.parseReader(r).getAsJsonObject();
            for (var e : o.getAsJsonObject("composants").entrySet()) {
                JsonObject p = e.getValue().getAsJsonObject();
                PIECES.put(e.getKey(), new Piece(e.getKey(), p.get("nom").getAsString(), p.get("prix").getAsInt()));
            }
            for (var e : o.getAsJsonObject("bions").entrySet()) {
                JsonObject b = e.getValue().getAsJsonObject();
                Map<String, Integer> rec = new LinkedHashMap<>();
                for (var i : b.getAsJsonObject("recette").entrySet()) rec.put(i.getKey(), i.getValue().getAsInt());
                BIONS.put(e.getKey(), new Bion(e.getKey(), b.get("nom").getAsString(), b.get("etat").getAsString(), b.get("mm").getAsInt(),
                        b.has("face") && b.get("face").getAsBoolean(), b.get("effet").getAsString(), rec));
            }
        } catch (Exception e) { throw new IllegalStateException("catalogue.json illisible", e); }
    }
    private Catalogue() {}
}
