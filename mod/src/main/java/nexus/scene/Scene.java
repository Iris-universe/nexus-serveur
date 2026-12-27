package nexus.scene;

import com.google.gson.*;
import java.util.*;
import org.joml.*;
import org.joml.Math;

/** Ce qu'un univers dit de lui : des listes bornées, vérifiées à la lecture. Le format : docs/SCENE.md. */
public final class Scene {
    public static final int VERSION = 1, INSTANCES = 100_000, BOITES = 50_000, LUMIERES = 512, FORMES = 512, SONS = 256, FIGURES = 16_384;
    /** Ce qui bouge tout seul : `genre` tourne, va, anim, defile ; l'horloge h dit où il en est. */
    public record Mouvement(int h, int genre, float[] axe, float k, float ampl, float ky, String anim) {}
    public static final int TOURNE = 0, VA = 1, ANIM = 2, DEFILE = 3;
    public record Instance(int forme, Matrix4f m, float echelle, float[] teinte, Mouvement mouv) {}
    public record Chemin(int h, float[][] points, float[] loin) {}
    public record Lumiere(boolean soleil, float[] p, float[] couleur, float force, float portee, int h) {}
    public record Astre(float[] dir, float rayon, float[] couleur, boolean ombre) {}
    public record Panache(float[] p, int h, float debit, float vie, float[] v, float hasard, float gravite, float[] taille, float[] c0, float[] c1, boolean lueur) {}
    public record Source(int son, float[] p, int h, float volume, float portee) {}
    public record Cible(String id, float[] p, float r, String texte) {}
    public record Porte(String id, double[] p, double yaw) {}

    /** Comment se lit une image : `net` ses points restent carrés, `page` plusieurs images rangées ensemble, `bord` elle ne se répète pas en hauteur ; `suite` : celles qui la remplacent tour à tour. */
    public record Lecture(boolean net, boolean page, boolean bord, String[] suite, float periode) {}
    /** Un morceau de page, en points ; (ox, oy) : son point d'accroche. */ public record Coupe(int page, float x, float y, float l, float h, float ox, float oy) {}
    /** Les images que `figures` et `calques` désignent par leur rang : une vue, ou plusieurs tout autour (rang négatif : en miroir). mx, my : la taille d'un point. */
    public static final class Figures { public String[] pages; public Coupe[] coupes; public int[][] vues; public float mx, my, toileL = 320, toileH = 200, point = 1.2f; }
    public final String nom, version; public final int moi; public final List<String> formes = new ArrayList<>(), images = new ArrayList<>(), sons = new ArrayList<>(); /** empreinte de chaque fichier */ public final List<String> fForme = new ArrayList<>(), fImage = new ArrayList<>(), fSon = new ArrayList<>(); public final String fDecor, fBoites; /** Ce qui reste à recevoir, compressé. */ public long poids;
    public final Pas.Reglages voyageur; public final int formeVoyageur; public final double[] depart; public final List<Porte> portes = new ArrayList<>(); public final Map<String, String> commandes = new LinkedHashMap<>();
    public Instance[] instances = {}; public Chemin[] chemins = {}; public int[] convois = {}; public Lumiere[] lumieres = {}; public Astre[] astres = {}; public Panache[] panaches = {}; public Source[] sources = {}; public Cible[] cibles = {}; public Pas.Boite[] boites = {};
    public float[] haut = {.2f, .35f, .6f}, horizon = {.7f, .75f, .8f}, bas = {.3f, .3f, .3f}, brume = {.7f, .75f, .8f}; public float brumeDebut = 100, brumeFin = 1000;
    public Plan plan; public Figures figures = new Figures(); public final List<Lecture> lectures = new ArrayList<>(); public final String fFigures; /** L'univers est un jeu : les boutons lui arrivent tels quels. */ public final boolean jeu; /** Le pas du marcheur : hauteur de l'œil, sa période ; balancement de ce qu'il tient, sa période. */ public float balOeil, balPeriode = 1, balMain, balMainPeriode = 1; /** La lumière d'une salle selon la distance : 1 − k(1 − l) + a / (1 + b d) ; k nul : la lumière seule. */ public float[] penombre = {0, 0, 0}; public String panorama = ""; public float panoramaTours = 1, panoramaMilieu = .5f, panoramaHaut = 1; public double[][] horloges = {};

    private static void exige(boolean b, String s) { if (!b) throw new IllegalArgumentException("scène refusée : " + s); }
    private static float[] f(JsonObject o, String k, float[] d, float max) { return !o.has(k) ? d : l(o.getAsJsonArray(k), d.length, max); }
    private static float[] l(JsonArray a, int n, float max) { exige(a.size() == n, "liste"); float[] r = new float[n]; for (int i = 0; i < n; i++) { r[i] = a.get(i).getAsFloat(); exige(Float.isFinite(r[i]), "nombre"); r[i] = Math.clamp(-max, max, r[i]); } return r; }
    private static float n(JsonObject o, String k, float d, float a, float b) { float v = o.has(k) ? o.get(k).getAsFloat() : d; exige(Float.isFinite(v), k); return Math.clamp(a, b, v); }
    /** Un texte venu d'ailleurs : court, sans caractères cachés. */
    public static String texte(String s, int max) { s = s.replaceAll("[\\p{Cntrl}\\p{Cf}§]", "").strip(); return s.length() > max ? s.substring(0, max) : s; }
    private static JsonArray a(JsonObject o, String k, int max) { JsonArray r = o.has(k) ? o.getAsJsonArray(k) : new JsonArray(); exige(r.size() <= max, k + " : trop"); return r; }
    private static int h(JsonObject o) { int h = o.has("h") ? o.get("h").getAsInt() : 0; exige(h >= 0 && h < 65536, "horloge"); return h; }
    private String fichier(JsonObject o) { String s = o.get("sha").getAsString(); exige(s.matches("[0-9a-f]{64}"), "empreinte"); long p = o.get("gz").getAsLong(); exige(p >= 0 && p <= Forme.OCTETS, "poids"); poids += p; exige(poids <= 512L << 20, "poids"); return s; }

    public Scene(JsonObject b) {
        exige(b.get("scene").getAsInt() == VERSION, "autre version"); nom = texte(b.get("nom").getAsString(), 40); version = b.has("version") ? texte(b.get("version").getAsString(), 20) : ""; moi = b.get("moi").getAsInt(); JsonObject fo = b.getAsJsonObject("formes"), so = b.getAsJsonObject("sons"); exige(fo.size() <= FORMES && so.size() <= SONS, "trop de formes");
        for (var e : fo.entrySet()) { formes.add(e.getKey()); fForme.add(fichier(e.getValue().getAsJsonObject())); } JsonObject im = b.has("images") ? b.getAsJsonObject("images") : new JsonObject(); exige(im.size() <= 256, "trop d'images"); for (var e : im.entrySet()) { images.add(e.getKey()); JsonObject q = e.getValue().getAsJsonObject(); fImage.add(fichier(q)); JsonArray su = a(q, "suite", 64); String[] sn = new String[su.size()]; for (int i = 0; i < sn.length; i++) sn[i] = su.get(i).getAsString(); lectures.add(new Lecture(vrai(q, "net"), vrai(q, "page"), vrai(q, "bord"), sn, n(q, "periode", 1, .02f, 1e4f))); } for (var e : so.entrySet()) { sons.add(e.getKey()); fSon.add(fichier(e.getValue().getAsJsonObject())); } fDecor = fichier(b.getAsJsonObject("decor")); fBoites = fichier(b.getAsJsonObject("collisions")); fFigures = b.has("figures") ? fichier(b.getAsJsonObject("figures")) : null;
        JsonObject v = b.getAsJsonObject("voyageur"); voyageur = new Pas.Reglages(n(v, "largeur", .6f, .1f, 4), n(v, "hauteur", 1.8f, .2f, 8), n(v, "oeil", 1.62f, .1f, 8), d(v, "marche", 60), d(v, "course", 60), d(v, "saut", 60), d(v, "gravite", 200), d(v, "accel_sol", 1000), d(v, "accel_air", 1000), d(v, "marche_haute", 4), v.has("frottement") ? d(v, "frottement", 1) : 0, v.has("cote") ? d(v, "cote", 1) : 1); jeu = vrai(v, "jeu"); if (v.has("balance")) { JsonObject q = v.getAsJsonObject("balance"); balOeil = n(q, "oeil", 0, 0, .5f); balPeriode = n(q, "periode", 1, .1f, 100); float[] m = f(q, "main", new float[]{0, 1}, 1000); balMain = m[0]; balMainPeriode = Math.max(.1f, m[1]); } formeVoyageur = formes.indexOf(v.get("forme").getAsString());
        float[] p = l(b.getAsJsonArray("depart"), 3, 1e5f); depart = new double[]{p[0], p[1], p[2]}; for (JsonElement e : a(b, "portes", 64)) { JsonObject o = e.getAsJsonObject(); JsonArray q = o.getAsJsonArray("p"); double[] x = {q.get(0).getAsDouble(), q.get(1).getAsDouble(), q.get(2).getAsDouble()}; for (double y : x) exige(Double.isFinite(y) && Math.abs(y) < 1e5, "porte"); portes.add(new Porte(texte(o.get("id").getAsString(), 40), x, n(o, "yaw", 0, -360, 360))); }
        for (JsonElement e : a(b, "commandes", 16)) { JsonObject o = e.getAsJsonObject(); commandes.put(texte(o.get("id").getAsString(), 20), texte(o.get("nom").getAsString(), 30)); }
    }
    private static boolean vrai(JsonObject o, String k) { return o.has(k) && o.get(k).getAsBoolean(); }
    /** Des boîtes seules, ou {boites, plan}. */
    public void collisions(JsonElement e) { if (e.isJsonArray()) { boites(e.getAsJsonArray()); return; } JsonObject o = e.getAsJsonObject(); boites(a(o, "boites", BOITES)); if (o.has("plan")) plan = new Plan(o.getAsJsonObject("plan")); }
    public void figures(JsonObject o) {
        Figures f = new Figures(); JsonArray l = a(o, "pages", 64); f.pages = new String[l.size()]; for (int i = 0; i < f.pages.length; i++) { f.pages[i] = l.get(i).getAsString(); exige(images.contains(f.pages[i]) || images.isEmpty(), "page inconnue"); }
        l = a(o, "coupes", FIGURES); f.coupes = new Coupe[l.size()]; for (int i = 0; i < f.coupes.length; i++) { float[] q = l(l.get(i).getAsJsonArray(), 7, 4096); exige(q[0] >= 0 && q[0] < f.pages.length && q[1] >= 0 && q[2] >= 0 && q[3] > 0 && q[4] > 0, "coupe"); f.coupes[i] = new Coupe((int) q[0], q[1], q[2], q[3], q[4], q[5], q[6]); }
        l = a(o, "figures", FIGURES); f.vues = new int[l.size()][]; for (int i = 0; i < f.vues.length; i++) { JsonArray q = l.get(i).getAsJsonArray(); exige(q.size() > 0 && q.size() <= 32, "vues"); f.vues[i] = new int[q.size()]; for (int k = 0; k < q.size(); k++) { int c = q.get(k).getAsInt(); exige((c < 0 ? -c - 1 : c) < f.coupes.length && c > Integer.MIN_VALUE, "vue"); f.vues[i][k] = c; } }
        float[] m = f(o, "m", new float[]{.03f, .03f}, 10); f.mx = m[0]; f.my = m[1]; float[] t = f(o, "toile", new float[]{320, 200, 1.2f}, 1e4f); exige(t[0] >= 1 && t[1] >= 1 && t[2] > .1f, "toile"); f.toileL = t[0]; f.toileH = t[1]; f.point = t[2]; figures = f;
    }
    /** Le nombre exact envoyé par le serveur : un arrondi ici ferait dériver le déplacement. */
    private static double d(JsonObject o, String k, double max) { double x = o.get(k).getAsDouble(); exige(Double.isFinite(x) && x >= 0 && x <= max, k); return x; }
    private int forme(String s) { int i = formes.indexOf(s); exige(i >= 0, "forme inconnue : " + texte(s, 30)); return i; }
    public void boites(JsonArray a) {
        exige(a.size() <= BOITES, "boîtes"); Pas.Boite[] r = new Pas.Boite[a.size()]; for (int i = 0; i < r.length; i++) { JsonArray x = a.get(i).getAsJsonArray(); exige(x.size() == 6 || x.size() == 10, "boîte"); double[] q = new double[x.size()]; for (int k = 0; k < q.length; k++) { q[k] = x.get(k).getAsDouble(); exige(Double.isFinite(q[k]) && Math.abs(q[k]) < 1e6, "boîte"); } r[i] = new Pas.Boite(new double[]{q[0], q[1], q[2]}, new double[]{q[3], q[4], q[5]}, q.length > 6 ? (int) q[6] : 0, q.length > 6 ? new double[]{q[7], q[8], q[9]} : new double[3]); } boites = r;
    }
    public void decor(JsonObject o) {
        JsonArray l = a(o, "instances", INSTANCES); Instance[] r = new Instance[l.size()];
        for (int i = 0; i < r.length; i++) { JsonObject x = l.get(i).getAsJsonObject(); float[] p = f(x, "p", new float[3], 1e5f); Matrix4f m = new Matrix4f().translation(p[0], p[1], p[2]); if (x.has("r")) { float[] q = f(x, "r", new float[4], 1); m.rotate(new Quaternionf(q[0], q[1], q[2], q[3]).normalize()); } else if (x.has("yaw")) m.rotateY((float) Math.toRadians(-n(x, "yaw", 0, -1e4f, 1e4f))); float e = n(x, "e", 1, .001f, 1000); m.scale(e); r[i] = new Instance(forme(x.get("f").getAsString()), m, e, f(x, "teinte", new float[]{1, 1, 1}, 4), x.has("m") ? mouvement(x.getAsJsonObject("m")) : null); } instances = r;
        l = a(o, "chemins", 4096); chemins = new Chemin[l.size()]; for (int i = 0; i < chemins.length; i++) { JsonObject x = l.get(i).getAsJsonObject(); JsonArray p = a(x, "points", 1024); exige(p.size() >= 2, "chemin"); float[][] q = new float[p.size()][]; float[] d = new float[q.length]; for (int k = 0; k < q.length; k++) { q[k] = l(p.get(k).getAsJsonArray(), 3, 1e5f); if (k > 0) d[k] = d[k - 1] + (float) Math.sqrt(carre(q[k][0] - q[k - 1][0]) + carre(q[k][1] - q[k - 1][1]) + carre(q[k][2] - q[k - 1][2])); } chemins[i] = new Chemin(h(x), q, d); }
        l = a(o, "convois", 256); convois = new int[l.size()]; for (int i = 0; i < convois.length; i++) convois[i] = forme(l.get(i).getAsString());
        l = a(o, "lumieres", LUMIERES); lumieres = new Lumiere[l.size()]; for (int i = 0; i < lumieres.length; i++) { JsonObject x = l.get(i).getAsJsonObject(); boolean s = x.get("genre").getAsString().equals("soleil"); float[] p = f(x, s ? "dir" : "p", new float[]{0, -1, 0}, 1e5f); if (s) unite(p); lumieres[i] = new Lumiere(s, p, f(x, "couleur", new float[]{1, 1, 1}, 1), n(x, "force", 1, 0, 100), n(x, "portee", 10, .1f, 200), h(x)); }
        l = a(o, "particules", 1024); panaches = new Panache[l.size()]; for (int i = 0; i < panaches.length; i++) { JsonObject x = l.get(i).getAsJsonObject(); JsonArray c = x.getAsJsonArray("couleur"); panaches[i] = new Panache(f(x, "p", new float[3], 1e5f), h(x), n(x, "debit", 5, .1f, 200), n(x, "vie", 1, .05f, 30), f(x, "v", new float[3], 100), n(x, "hasard", 0, 0, 20), n(x, "gravite", 0, -50, 50), f(x, "taille", new float[]{.1f, .1f}, 50), l(c.get(0).getAsJsonArray(), 4, 10), l(c.get(1).getAsJsonArray(), 4, 10), x.has("lueur") && x.get("lueur").getAsBoolean()); }
        l = a(o, "sources", 512); sources = new Source[l.size()]; for (int i = 0; i < sources.length; i++) { JsonObject x = l.get(i).getAsJsonObject(); int s = sons.indexOf(x.get("son").getAsString()); exige(s >= 0, "son inconnu"); sources[i] = new Source(s, f(x, "p", new float[3], 1e5f), h(x), n(x, "volume", 1, 0, 1), n(x, "portee", 16, .5f, 200)); }
        l = a(o, "cibles", 4096); cibles = new Cible[l.size()]; for (int i = 0; i < cibles.length; i++) { JsonObject x = l.get(i).getAsJsonObject(); cibles[i] = new Cible(texte(x.get("id").getAsString(), 40), f(x, "p", new float[3], 1e5f), n(x, "r", .5f, .05f, 20), texte(x.get("texte").getAsString(), 60)); }
        if (o.has("ciel")) { JsonObject c = o.getAsJsonObject("ciel"); haut = f(c, "haut", haut, 4); horizon = f(c, "horizon", horizon, 4); bas = f(c, "bas", bas, 4); l = a(c, "astres", 4); astres = new Astre[l.size()]; for (int i = 0; i < astres.length; i++) { JsonObject x = l.get(i).getAsJsonObject(); float[] d = f(x, "dir", new float[]{0, 1, 0}, 100); unite(d); astres[i] = new Astre(d, n(x, "rayon", 1, .05f, 60), f(x, "couleur", new float[]{1, 1, 1}, 10), x.has("ombre") && x.get("ombre").getAsBoolean()); } if (c.has("image")) { panorama = c.get("image").getAsString(); exige(images.contains(panorama) || images.isEmpty(), "ciel"); if (images.isEmpty()) panorama = ""; panoramaTours = Math.round(n(c, "tours", 1, 1, 64)); panoramaMilieu = n(c, "milieu", .5f, 0, 1); panoramaHaut = n(c, "hauteur", 1, .05f, 3.2f); } }
        penombre = f(o, "penombre", penombre, 1000); l = a(o, "horloges", 65536); horloges = new double[l.size()][]; for (int i = 0; i < horloges.length; i++) { JsonArray x = l.get(i).getAsJsonArray(); horloges[i] = new double[]{x.get(0).getAsInt(), x.get(1).getAsDouble()}; exige(horloges[i][0] >= 0 && horloges[i][0] < 65536 && Double.isFinite(horloges[i][1]), "horloge"); }
        if (o.has("brouillard")) { JsonObject c = o.getAsJsonObject("brouillard"); brume = f(c, "couleur", brume, 4); brumeDebut = n(c, "debut", 100, 0, 1e5f); brumeFin = Math.max(brumeDebut + 1, n(c, "fin", 1000, 1, 1e5f)); }
    }
    private static Mouvement mouvement(JsonObject o) { int g = List.of("tourne", "va", "anim", "defile").indexOf(o.get("genre").getAsString()); exige(g >= 0, "mouvement"); float[] a = f(o, "axe", new float[]{0, 1, 0}, 10), k = g == DEFILE ? f(o, "k", new float[]{1, 0}, 100) : new float[]{n(o, "k", 1, -1000, 1000), 0}; if (g != DEFILE) unite(a); return new Mouvement(h(o), g, a, k[0], n(o, "ampl", 0, -1000, 1000), k[1], o.has("nom") ? texte(o.get("nom").getAsString(), 40) : ""); }
    private static float carre(float x) { return x * x; }
    private static void unite(float[] a) { float n = (float) Math.sqrt(a[0] * a[0] + a[1] * a[1] + a[2] * a[2]); exige(n > 1e-6f, "direction nulle"); for (int i = 0; i < 3; i++) a[i] /= n; }
}
