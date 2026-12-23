package nexus;

import com.google.gson.*;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Les bions du mod (catalogue.json), et les pièces des univers (Univers), que le serveur envoie à l'entrée. */
public final class Catalogue {
    /** `puce` : "", "radio" (elle capte les antennes) ou "fil" ; `sens` : "", "son" ou "mouvement". */
    public record Piece(String id, String nom, int prix, String puce, String sens) {}
    /** Ce qui peut montrer Tic : anneau ou hologramme (une matrice se reconnaît à ses LED). */ static final Map<String, String> MONTRE = new HashMap<>();
    public record Bion(String id, String nom, String etat, int mm, int ep, String effet, Map<String, Integer> recette, List<Integer> taille, boolean bouton, Montage montage, int leds, boolean outil, /** Un câble s'y branche. */ boolean secteur) {
        Bion(String id, String nom, String etat, int mm, int ep, String effet, Map<String, Integer> recette, int leds) { this(id, nom, etat, mm, ep, effet, recette, List.of(), id.equals("bion_interface") || id.equals("bion_nfc") || id.equals("dock") || id.equals("bion_lumiere") || id.equals("nid"), Montage.du(id), leds, false, false); }
        public boolean creux() { return montage.creux(); }
        public int[] enMm() { return taille.size() == 3 ? new int[]{taille.get(0), taille.get(1), taille.get(2)} : new int[]{mm, mm, plaque() ? ep : mm}; }
        /** La boîte de cases qu'elle prend, en mm. */
        public int[] boiteMm() { int[] c = cases(); return new int[]{c[0] * 16, c[1] * 16, c[2] * 16}; }
        /** Elle vient d'un univers, pas du mod. */
        public boolean venue() { return id.indexOf(':') >= 0; }
        /** Une plaque : elle se clipse sur le côté d'un cubion. ep = son épaisseur. */
        public boolean plaque() { return ep > 0; }
        /** Largeur, hauteur, profondeur au repos (regardant le nord), en cases de 16 mm. */
        public int[] cases() { if (taille.size() == 3) return new int[]{enCases(taille.get(0)), enCases(taille.get(1)), enCases(taille.get(2))}; int n = max(); return new int[]{n, n, plaque() ? 1 : n}; }
        public int max() { return enCases(mm); }
        private static int enCases(int mm) { return Math.max(1, (mm + 15) / 16); }
        /** Se pose sur la grille (sinon c'est une machine qui bouge). */
        public boolean surGrille() { return !id.equals("cubion_tuyau") && !outil; }
        public int cout() { int s = 0; for (var e : recette.entrySet()) s += PIECES.get(e.getKey()).prix * e.getValue(); return s; }
        public int couleur() { return switch (etat) { case "marche" -> 0x46BE78; case "essai" -> 0xEBA03C; default -> 0x9A8CFF; }; }
        public String etatEnClair() { return switch (etat) { case "marche" -> "marche en vrai"; case "essai" -> "à l'essai en vrai"; default -> "seulement une idée"; }; }
    }
    public static final Map<String, Piece> PIECES = new LinkedHashMap<>();
    public static final Map<String, Bion> BIONS = new LinkedHashMap<>();
    /** Les pièces des univers, par nom complet (« univers:piece »). Remplacée d'un coup : le dessin la lit depuis d'autres fils. */
    static volatile Map<String, Bion> venues = Map.of();
    public static Map<String, Bion> venues() { return venues; }
    /** Reçu du serveur. En solo, le jeu et le serveur partagent déjà la même liste. */
    static void recevoir(List<Reseau.PieceVue> l) { Map<String, Bion> m = new LinkedHashMap<>(); for (var p : l) m.put(p.id(), new Bion(p.id(), p.nom(), p.etat(), Collections.max(p.taille()), 0, p.effet(), Map.of(), p.taille(), p.bouton(), p.montage(), 0, p.outil(), p.secteur())); venues = Collections.unmodifiableMap(m); }
    public static Bion bion(String id) { Bion b = BIONS.get(id); return b != null ? b : venues.get(id); }
    static {
        try (var r = new InputStreamReader(Objects.requireNonNull(Catalogue.class.getResourceAsStream("/catalogue.json")), StandardCharsets.UTF_8)) {
            JsonObject o = JsonParser.parseReader(r).getAsJsonObject();
            for (var e : o.getAsJsonObject("composants").entrySet()) {
                JsonObject p = e.getValue().getAsJsonObject();
                PIECES.put(e.getKey(), new Piece(e.getKey(), p.get("nom").getAsString(), p.get("prix").getAsInt(), p.has("puce") ? p.get("puce").getAsString() : "", p.has("sens") ? p.get("sens").getAsString() : ""));
            }
            for (var e : o.getAsJsonObject("bions").entrySet()) {
                JsonObject b = e.getValue().getAsJsonObject();
                Map<String, Integer> rec = new LinkedHashMap<>(); if (b.has("montre")) MONTRE.put(e.getKey(), b.get("montre").getAsString());
                for (var i : b.getAsJsonObject("recette").entrySet()) rec.put(i.getKey(), i.getValue().getAsInt());
                BIONS.put(e.getKey(), new Bion(e.getKey(), b.get("nom").getAsString(), b.get("etat").getAsString(), b.get("mm").getAsInt(),
                        b.has("ep") ? b.get("ep").getAsInt() : 0, b.get("effet").getAsString(), rec, b.has("leds") ? b.get("leds").getAsInt() : 0));
            }
        } catch (Exception e) { throw new IllegalStateException("catalogue.json illisible", e); }
    }
    private Catalogue() {}
}
