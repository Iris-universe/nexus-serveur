package nexus;

import com.google.gson.*;
import java.util.*;
import java.util.regex.Pattern;

/**
 * Une scène animée qui montre comment on fait quelque chose. Format : docs/LECONS.md, le même fichier pour le site et pour le jeu.
 * Ce n'est qu'une donnée : ici on la lit et on la borne, venue du mod, d'un pack ou du serveur ; client/LeconScene la dessine.
 */
public final class Lecon {
    /** Un fichier trop gros, trop long ou trop loin est refusé en entier, avec une phrase. */
    public static final int POIDS_MAX = 32768, ETAPES_MAX = 16, GESTES_MAX = 256, LOIN_MAX = 64, POINTS_MAX = 16, FORMAT = 1;
    private static final Pattern NOM = Pattern.compile("[a-z0-9][a-z0-9_-]{0,63}"), SUJET = Pattern.compile("#?[a-z0-9_.-]{1,64}(:[a-z0-9_./-]{1,96})?"), COULEUR = Pattern.compile("#[0-9a-fA-F]{6}");
    /** Une touche dans un texte : {key.nexus.quart|R}. Le jeu montre celle du joueur, le site montre R. */
    public static final Pattern TOUCHE = Pattern.compile("\\{([a-zA-Z0-9_.]{1,64})\\|([^{}|]{1,16})}");
    public static final List<String> COTES = List.of("bas", "haut", "nord", "sud", "ouest", "est");
    private static final Set<String> GESTES = Set.of("pose", "retire", "bouge", "tourne", "allume", "eteint", "anime", "vue", "clic", "touche", "mot", "fleche", "entoure", "courant", "jette", "eclats", "passage", "ferme");

    public final String id, theme; public final int rang;
    public final Map<String, String> titre, resume; public final List<String> sujets, ensuite;
    /** x0 z0 x1 z1, en blocs. */ public final float[] sol;
    public final Camera vue; public final List<Etape> etapes; /** Dans l'ordre du fichier, qui est celui où ils s'appliquent. */ public final List<Geste> gestes; public final float fin;

    public record Camera(float[] vers, float loin, float tour, float haut) {}
    public record Etape(Map<String, String> texte, float debut, float dure) {}
    /** Un geste, à l'heure de la scène. Les champs que son genre n'a pas restent vides ; null ou NaN : pas dit. */
    public static final class Geste {
        public String fait, nom = "", depuis, monde = "plaine", bouton = "gauche", avec, sur, id, axe = "y", jeu, forme, machine, cle, montre; public float t, en, dure, loin = Float.NaN, taille = 1, unParUn, deg, tour = Float.NaN, haut = Float.NaN;
        public List<String> noms = List.of(); public float[] vers, de = new float[3], a, ou, pivot, bloc = new float[3], large; public float[][] par; public int[] c, mm, seulement; public int rot = 8, couleur = -1; public boolean petit, dechire, boule, plein; public Map<String, String> texte = Map.of();
    }

    /** nom : celui du fichier. Lève une phrase claire si ça ne tient pas debout. */
    public static Lecon lire(String nom, String brut) {
        try { if (brut.length() > POIDS_MAX) non("plus de " + POIDS_MAX / 1024 + " Ko"); return new Lecon(nom, JsonParser.parseString(brut).getAsJsonObject()); }
        catch (JsonParseException | IllegalStateException | ClassCastException | NumberFormatException | UnsupportedOperationException | IndexOutOfBoundsException | NullPointerException | StackOverflowError e) { throw new IllegalStateException("scène « " + nom + " » : " + e.getMessage()); }
    }
    private Lecon(String nom, JsonObject o) {
        if (n(o, "format", 0, 0, 1e6f) != FORMAT) non("ce mod lit le format " + FORMAT); if (!NOM.matcher(nom).matches() || !nom.equals(mot(o, "id", null, 64))) non("id doit être le nom du fichier");
        id = nom; rang = (int) n(o, "rang", 100, -10000, 10000); theme = mot(o, "theme", "", 32); titre = langues(o, "titre", 64); resume = o.has("resume") ? langues(o, "resume", 160) : Map.of(); sujets = sujets(o, "sujets", 64); ensuite = sujets(o, "ensuite", 8);
        JsonObject s = o.getAsJsonObject("sol"); float[] a = suite(s, "de", 2), b = suite(s, "a", 2); sol = new float[]{a[0], a[1], b[0], b[1]}; if (b[0] <= a[0] || b[1] <= a[1]) non("sol à l'envers");
        JsonObject v = o.getAsJsonObject("vue"); vue = new Camera(suite(v, "vers", 3), n(v, "loin", 4, .05f, LOIN_MAX), n(v, "tour", -30, -3600, 3600), n(v, "haut", 20, -80, 86));
        JsonArray l = o.getAsJsonArray("etapes"); if (l.isEmpty() || l.size() > ETAPES_MAX) non("de 1 à " + ETAPES_MAX + " étapes"); List<Etape> e = new ArrayList<>(); List<Geste> g = new ArrayList<>(); float t = 0; Set<String> connus = new HashSet<>();
        for (JsonElement x : l) {
            JsonObject p = x.getAsJsonObject(); float d = n(p, "dure", 4, .5f, 30); e.add(new Etape(langues(p, "texte", 220), t, d)); if (p.getAsJsonArray("gestes").size() + g.size() > GESTES_MAX) non(GESTES_MAX + " gestes au plus");
            for (JsonElement y : p.getAsJsonArray("gestes")) { JsonObject q = y.getAsJsonObject(); String f = mot(q, "fait", "", 16); if (GESTES.contains(f)) g.add(geste(f, q, t, connus)); } t += d;
        }
        etapes = List.copyOf(e); gestes = List.copyOf(g); fin = t;
        for (Geste x : gestes) { if (x.sur != null && !connus.contains(x.sur)) non("« " + x.sur + " » n'est jamais posé"); for (String k : x.noms) if (!connus.contains(k)) non("« " + k + " » n'est jamais posé"); }
    }
    private static Geste geste(String fait, JsonObject o, float debut, Set<String> connus) {
        Geste g = new Geste(); g.fait = fait; g.t = debut + n(o, "quand", 0, 0, 30); g.nom = mot(o, "nom", "", 32); g.loin = o.has("loin") ? n(o, "loin", 0, 0, LOIN_MAX) : Float.NaN; g.unParUn = n(o, "un_par_un", 0, 0, 10); g.couleur = couleur(o, "couleur"); g.bloc = o.has("bloc") ? suite(o, "bloc", 3) : g.bloc; g.rot = (int) n(o, "rot", 8, 0, 23);
        List<String> l = new ArrayList<>(); if (o.has("noms")) for (JsonElement x : borne(o.getAsJsonArray("noms"), 64)) l.add(x.getAsString()); else if (!g.nom.isEmpty()) l.add(g.nom); g.noms = List.copyOf(l); if (o.has("sur")) g.sur = mot(o, "sur", "", 32); if (o.has("ou")) g.ou = suite(o, "ou", 3); g.cle = mot(o, "cle", null, 64);
        switch (fait) {
            case "pose" -> {
                if (g.nom.isEmpty() || !connus.add(g.nom)) non("une pose a un nom, une seule fois : « " + g.nom + " »"); g.noms = List.of(); g.en = n(o, "en", .55f, 0, 30); g.depuis = cote(o, "depuis", "haut"); g.taille = n(o, "taille", 1, .02f, 16);
                g.machine = lieu(o, "machine"); g.jeu = mot(o, "jeu", null, 160); g.forme = lieu(o, "forme"); g.id = lieu(o, "id"); if (o.has("cable")) { JsonArray k = borne(o.getAsJsonArray("cable"), 2); g.par = new float[][]{suite("cable", k.get(0).getAsJsonArray(), 3), suite("cable", k.get(1).getAsJsonArray(), 3)}; } if ((g.par != null ? 1 : 0) + (g.machine != null ? 1 : 0) + (g.jeu != null ? 1 : 0) + (g.forme != null ? 1 : 0) + (g.id != null ? 1 : 0) != 1) non("« " + g.nom + " » : une machine, un jeu, une forme, un câble ou un id");
                if (o.has("c")) { g.c = entiers(o, "c", 0, Pose.N - 1); if (g.c.length != 3) non("c : trois cases"); } if (o.has("mm")) { g.mm = entiers(o, "mm", 0, 1023); if (g.mm.length != 3) non("mm : trois nombres"); } if (o.has("seulement")) g.seulement = entiers(o, "seulement", 0, Ensemble.PIECES_MAX * 2);
            }
            case "passage" -> { if (g.nom.isEmpty() || !connus.add(g.nom)) non("un passage a un nom, une seule fois"); g.noms = List.of(); g.large = suite(o, "taille", 2); if (g.ou == null || g.large[0] <= 0 || g.large[1] <= 0) non("passage : ou et taille"); g.monde = mot(o, "monde", "plaine", 16); g.dechire = vrai(o, "dechire"); g.boule = vrai(o, "boule"); g.en = n(o, "en", 1, 0, 30); }
            case "retire" -> { g.en = n(o, "en", .5f, 0, 30); g.depuis = cote(o, "vers", "haut"); }
            case "bouge" -> { g.en = n(o, "en", .5f, 0, 30); g.de = suite(o, "de", 3); }
            case "tourne" -> { g.en = n(o, "en", .5f, 0, 30); g.axe = mot(o, "axe", "y", 1); if (!"xyz".contains(g.axe) || g.axe.isEmpty()) non("axe : x, y ou z"); g.deg = n(o, "deg", 90, -3600, 3600); if (o.has("pivot")) g.pivot = suite(o, "pivot", 3); }
            case "allume" -> { g.couleur = couleur(o, "lueur"); g.montre = mot(o, "montre", null, 16); if (o.has("mot")) g.texte = langues(o, "mot", 24); } case "ferme" -> g.en = n(o, "en", .5f, 0, 30); case "anime" -> g.dure = n(o, "dure", 1, 0, 600);
            case "vue" -> { g.en = n(o, "en", 1, 0, 30); g.loin = o.has("loin") ? n(o, "loin", 1, .05f, LOIN_MAX) : Float.NaN; g.tour = o.has("tour") ? n(o, "tour", 0, -3600, 3600) : Float.NaN; g.haut = o.has("haut") ? n(o, "haut", 0, -80, 86) : Float.NaN; if (o.has("vers")) g.vers = suite(o, "vers", 3); }
            case "clic" -> { g.bouton = mot(o, "bouton", "gauche", 8); g.avec = lieu(o, "avec"); g.dure = n(o, "dure", 1.1f, .1f, 30); } case "touche" -> { g.texte = Map.of("fr", mot(o, "texte", "?", 24)); g.dure = n(o, "dure", 1.1f, .1f, 30); } case "mot" -> { g.texte = langues(o, "texte", 64); g.dure = n(o, "dure", 1.1f, .1f, 30); }
            case "fleche" -> { g.de = suite(o, "de", 3); g.a = suite(o, "a", 3); g.dure = n(o, "dure", 2, .1f, 30); } case "entoure" -> { if (g.sur == null) non("entoure : sur"); g.dure = n(o, "dure", 2, .1f, 30); }
            case "courant" -> { g.par = points(o); g.plein = vrai(o, "plein"); g.dure = n(o, "dure", 1, .1f, 30); } case "jette" -> { g.id = lieu(o, "id"); if (g.id == null) non("jette : id"); g.par = points(o); g.dure = n(o, "dure", 1, .1f, 30); g.petit = vrai(o, "petit"); }
            case "eclats" -> { if (g.ou == null) non("eclats : ou"); g.dure = n(o, "dure", 1, .1f, 30); } default -> {}
        }
        if (Set.of("clic", "touche", "mot").contains(fait) && g.sur == null && g.ou == null) non(fait + " : sur ou ou"); return g;
    }

    /** Dans la langue du joueur, sinon en français, sinon dans celle qu'il y a. */
    public static String dit(Map<String, String> m, String langue) { String s = m.get(langue); if (s == null && langue.length() > 2) s = m.get(langue.substring(0, 2)); if (s == null) s = m.get("fr"); return s != null ? s : m.isEmpty() ? "" : m.values().iterator().next(); }

    // --- lire sans faire confiance ---------------------------------------------------------------------------------------------------------------
    private static void non(String m) { throw new IllegalStateException(m); }
    private static JsonArray borne(JsonArray a, int n) { if (a.size() > n) non("liste de plus de " + n); return a; }
    private static boolean vrai(JsonObject o, String k) { return o.has(k) && o.get(k).getAsBoolean(); }
    private static float n(JsonObject o, String k, float d, float min, float max) { if (!o.has(k)) return d; return dans(k, o.get(k).getAsFloat(), min, max); }
    private static float dans(String k, float v, float min, float max) { if (!(v >= min && v <= max)) non(k + " : de " + min + " à " + max); return v; }
    private static float[] suite(JsonObject o, String k, int n) { return suite(k, o.getAsJsonArray(k), n); }
    private static float[] suite(String k, JsonArray a, int n) { if (a == null || a.size() != n) non(k + " : " + n + " nombres"); float[] f = new float[n]; for (int i = 0; i < n; i++) f[i] = dans(k, a.get(i).getAsFloat(), -LOIN_MAX, LOIN_MAX); return f; }
    private static int[] entiers(JsonObject o, String k, int min, int max) { JsonArray a = borne(o.getAsJsonArray(k), Ensemble.PIECES_MAX * 2); int[] f = new int[a.size()]; for (int i = 0; i < f.length; i++) f[i] = (int) dans(k, a.get(i).getAsFloat(), min, max); return f; }
    private static float[][] points(JsonObject o) { JsonArray a = borne(o.getAsJsonArray("par"), POINTS_MAX); if (a.size() < 2) non("par : deux points au moins"); float[][] p = new float[a.size()][]; for (int i = 0; i < p.length; i++) p[i] = suite("par", a.get(i).getAsJsonArray(), 3); return p; }
    private static String mot(JsonObject o, String k, String d, int max) { if (!o.has(k)) return d; String s = o.get(k).getAsString(); if (s.length() > max) non(k + " : " + max + " signes au plus"); return s.replaceAll("[\\p{Cntrl}§]", ""); }
    private static String lieu(JsonObject o, String k) { String s = mot(o, k, null, 160); if (s != null && !SUJET.matcher(s).matches()) non(k + " : « " + s + " »"); return s; }
    private static String cote(JsonObject o, String k, String d) { String s = mot(o, k, d, 8); if (!COTES.contains(s)) non(k + " : " + String.join(", ", COTES)); return s; }
    private static int couleur(JsonObject o, String k) { if (!o.has(k)) return -1; String s = o.get(k).getAsString(); if (!COULEUR.matcher(s).matches()) non(k + " : #rrggbb"); return Integer.parseInt(s.substring(1), 16); }
    private static List<String> sujets(JsonObject o, String k, int max) { if (!o.has(k)) return List.of(); List<String> l = new ArrayList<>(); for (JsonElement e : borne(o.getAsJsonArray(k), max)) { String s = e.getAsString(); if (!SUJET.matcher(s).matches()) non(k + " : « " + s + " »"); l.add(s); } return List.copyOf(l); }
    private static Map<String, String> langues(JsonObject o, String k, int max) {
        if (!o.has(k)) non("il manque " + k); JsonObject m = o.getAsJsonObject(k); if (m.isEmpty() || m.size() > 24) non(k + " : un texte par langue"); Map<String, String> r = new LinkedHashMap<>(); for (String c : m.keySet()) if (c.length() <= 8) r.put(c, mot(m, c, "", max)); return Collections.unmodifiableMap(r);
    }
}
