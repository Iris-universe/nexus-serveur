package nexus;

import com.google.gson.*;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Les bions du mod (catalogue.json), et les pièces des univers (Univers), que le serveur envoie à l'entrée. */
public final class Catalogue {
    /** `puce` : "", "radio" (elle capte les antennes) ou "fil" ; `sens` : "", "son" ou "mouvement". */
    public record Piece(String id, String nom, int prix, String puce, String sens, /** Largeur, épaisseur, profondeur réelles ; null : ne se pose pas dans un plan. */ int[] mm, int grammes, int mA, int mAh, /** Ce qu'il sait faire dans un plan (Programme.Sorte). */ String fait, /** Il doit toucher l'air libre. */ boolean dehors, int eclat, /** Ses boîtes, en mm : x0 y0 z0 x1 y1 z1, couleur, 1 si elle s'allume. */ List<float[]> vue) {
        static Piece lire(String id, JsonObject p) {
            int[] mm = p.has("mm") ? new int[]{p.getAsJsonArray("mm").get(0).getAsInt(), p.getAsJsonArray("mm").get(1).getAsInt(), p.getAsJsonArray("mm").get(2).getAsInt()} : null; List<float[]> v = new ArrayList<>();
            for (JsonElement e : Univers.liste(p, "vue")) { var a = e.getAsJsonArray(); float[] b = new float[8]; for (int i = 0; i < 6; i++) b[i] = a.get(i).getAsFloat(); b[6] = Integer.parseInt(a.get(6).getAsString().substring(1), 16); b[7] = a.size() > 7 ? a.get(7).getAsFloat() : 0; v.add(b); }
            return new Piece(id, p.get("nom").getAsString(), p.get("prix").getAsInt(), Univers.texte(p, "puce", ""), Univers.texte(p, "sens", ""), mm, n(p, "g"), n(p, "mA"), n(p, "mAh"), Univers.texte(p, "fait", ""), p.has("dehors"), n(p, "eclat"), List.copyOf(v));
        }
        private static int n(JsonObject p, String k) { return p.has(k) ? p.get(k).getAsInt() : 0; }
    }
    /** Ce qui peut montrer Tic : anneau ou hologramme (une matrice se reconnaît à ses LED). */ static final Map<String, String> MONTRE = new HashMap<>();
    public record Bion(String id, String nom, String etat, int mm, int ep, String effet, Map<String, Integer> recette, List<Integer> taille, boolean bouton, Montage montage, int leds, boolean outil, /** Un câble s'y branche. */ boolean secteur, /** Par où elle se clipse aux autres. */ List<Connecteur> connecteurs, /** Ni bion ni cage, mais elle relie ce qui la touche : convoyeur, mât, plateau… */ boolean ossature, /** Elle brûle ce qu'on y met. */ boolean foyer, /** Ce que fait l'objet qu'on tend à cette pièce : 0 rien, 1 il se pose dessus, 2 elle le retient comme modèle, 3 elle le prend ; 4 : une foreuse, elle se clipse aussi devant un cubion sur tuyau ; 5 : un comptoir, elle le garde en réserve ; 6 : une mémoire, elle copie un document ; 7 à 9 : roue, patte, bras ; 10 à 12 : un vêtement (Tenue). */ int accueil, /** Elle projette une image. null : non. */ Projection.Lampe lampe, /** Elle affiche quelque chose. null : non. */ Affiche.Dalle affiche, /** Musique : -1 un lecteur, sinon la portée d'un haut-parleur ; 0 : non. */ int son, /** Un geste à elle (Rayon.Geste). */ int rayon) {
        Bion(String id, String nom, String etat, int mm, int ep, String effet, Map<String, Integer> recette, int leds, List<Connecteur> connecteurs) { this(id, nom, etat, mm, ep, effet, recette, List.of(), id.equals("bion_interface") || id.equals("bion_nfc") || id.equals("dock") || id.equals("bion_lumiere") || id.equals("nid"), Montage.du(id), leds, false, false, connecteurs, false, false, 0, null, null, 0, 0); }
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
    /** Son monde solo tourne derrière lui, dans le même programme : ce que son jeu voit là où il est reste à part. */
    private static volatile Map<String, Bion> ailleurs = Map.of(); private static volatile Map<String, Integer> ventesAilleurs = Map.of();
    /** Les pièces du monde qu'on prépare de l'autre côté d'une porte : ses terrains se dessinent avant qu'on y soit. */
    private static volatile Map<String, Bion> arrivee = Map.of();
    private static boolean loin() { return Seuil.derriere != null && !net.neoforged.fml.util.thread.EffectiveSide.get().isServer(); }
    /** Il quitte son monde : il en garde la liste jusqu'à recevoir l'autre. */
    public static void sortir() { Ensembles.sortir(); ailleurs = venues; ventesAilleurs = ventes; }
    public static Map<String, Bion> venues() { return loin() ? ailleurs : venues; }
    private static Map<String, Integer> ventes() { return loin() ? ventesAilleurs : ventes; }
    /** Les pièces d'univers que le magasin vend, et leur prix. */
    private static volatile Map<String, Integer> ventes = Map.of();
    static void prix(Map<String, Integer> m) { ventes = Collections.unmodifiableMap(new LinkedHashMap<>(m)); }
    /** 0 : pas à vendre. */
    public static int prix(String id) { if (Ensembles.est(id)) return Ensembles.prix(id); Piece p = PIECES.get(id); if (p != null) return p.prix(); Bion b = BIONS.get(id); return b != null ? monte(b) : ventes().getOrDefault(id, 0); }
    /** Une pièce du mod se vend toute montée, au prix de ses composants : la fabriquer coûte pareil, ou rien si on creuse. */
    private static int monte(Bion b) { return b.recette().isEmpty() ? 0 : b.cout(); }
    /** Tout ce que le magasin vend, composants d'abord. */
    public static List<String> articles() { List<String> l = new ArrayList<>(PIECES.keySet()); for (Bion b : BIONS.values()) if (monte(b) > 0) l.add(b.id()); for (String k : ventes().keySet()) if (venues().containsKey(k)) l.add(k); return l; }
    public static String nom(String id) { if (Ensembles.est(id)) return Ensembles.nom(id); Piece p = PIECES.get(id); Bion b = p == null ? bion(id) : null; return p != null ? p.nom() : b != null ? b.nom() : id; }
    /** Reçu du serveur. En solo, le jeu et le serveur partagent déjà la même liste. */
    static void recevoir(List<Reseau.PieceVue> l) { if (Seuil.prepare) { Map<String, Bion> a = new HashMap<>(); for (var p : l) a.put(p.id(), de(p)); arrivee = Map.copyOf(a); return; } arrivee = Map.of(); Map<String, Bion> m = new LinkedHashMap<>(); Map<String, Integer> v = new TreeMap<>(); for (var p : l) { m.put(p.id(), de(p)); if (p.prix() > 0) v.put(p.id(), p.prix()); } if (loin()) { ailleurs = Collections.unmodifiableMap(m); ventesAilleurs = Collections.unmodifiableMap(v); return; } venues = Collections.unmodifiableMap(m); prix(v); }
    /** Une pièce de plus, sans rien changer aux autres : un bion qui vient d'être inventé. */
    private static Bion de(Reseau.PieceVue p) { Famille.noter(p.id(), p.famille()); return new Bion(p.id(), p.nom(), p.etat(), Collections.max(p.taille()), p.ep(), p.effet(), Map.of(), p.taille(), p.bouton(), p.montage(), 0, p.outil(), p.secteur(), p.connecteurs(), p.ossature(), p.foyer(), p.accueil(), p.lampe(), p.affiche(), p.son(), p.rayon()); }
    static void ajouter(Reseau.PieceVue p) { if (Seuil.prepare) { Map<String, Bion> a = new HashMap<>(arrivee); a.put(p.id(), de(p)); arrivee = Map.copyOf(a); return; } Map<String, Bion> m = new LinkedHashMap<>(venues()); m.put(p.id(), de(p)); if (loin()) ailleurs = Collections.unmodifiableMap(m); else venues = Collections.unmodifiableMap(m); }
    /** Le bloc de cadre d'un portail (AnneauBlock), vu comme une pièce : un mètre plein, un connecteur au milieu de chaque face, et un câble s'y branche. Ni vendu, ni posé à la main. */
    static final String CADRE = "cadre_portail";
    private static final Bion LE_CADRE = new Bion(CADRE, "Cadre de portail", "idee", 1024, 0, "", Map.of(), List.of(1024, 1024, 1024), false, Montage.du(CADRE), 0, false, true, Connecteur.lire(JsonParser.parseString("{\"connecteurs\":[\"nord\",\"sud\",\"est\",\"ouest\",\"haut\",\"bas\"]}").getAsJsonObject(), List.of(1024, 1024, 1024)), false, false, 0, null, null, 0, 0);
    public static Bion bion(String id) { Bion b = BIONS.get(id); return b != null ? b : id.equals(CADRE) ? LE_CADRE : (b = venues().get(id)) != null ? b : arrivee.get(id); }
    static {
        try (var r = new InputStreamReader(Objects.requireNonNull(Catalogue.class.getResourceAsStream("/catalogue.json")), StandardCharsets.UTF_8)) {
            JsonObject o = JsonParser.parseReader(r).getAsJsonObject();
            for (var e : o.getAsJsonObject("composants").entrySet()) {
                Liaison.composant(e.getKey(), e.getValue().getAsJsonObject()); PIECES.put(e.getKey(), Piece.lire(e.getKey(), e.getValue().getAsJsonObject()));
            }
            for (var e : o.getAsJsonObject("bions").entrySet()) {
                JsonObject b = e.getValue().getAsJsonObject();
                Map<String, Integer> rec = new LinkedHashMap<>(); if (b.has("montre")) MONTRE.put(e.getKey(), b.get("montre").getAsString());
                for (var i : b.getAsJsonObject("recette").entrySet()) rec.put(i.getKey(), i.getValue().getAsInt());
                int mm = b.get("mm").getAsInt(), ep = b.has("ep") ? b.get("ep").getAsInt() : mm;
                BIONS.put(e.getKey(), new Bion(e.getKey(), b.get("nom").getAsString(), b.get("etat").getAsString(), b.get("mm").getAsInt(),
                        b.has("ep") ? b.get("ep").getAsInt() : 0, b.get("effet").getAsString(), rec, b.has("leds") ? b.get("leds").getAsInt() : 0, Connecteur.lire(b, List.of(mm, mm, ep))));
            }
        } catch (Exception e) { throw new IllegalStateException("catalogue.json illisible", e); }
    }
    private Catalogue() {}
}
