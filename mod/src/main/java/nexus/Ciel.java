package nexus;

import com.google.gson.*;
import java.util.*;

/**
 * Un ciel qui vit avec les heures (client/Voute), en données ; la suite de `ciel` dans Rendus. Tout est facultatif sauf `heures`, qui l'allume :
 *   "heures": {"jour": {"haut": "#…", "horizon": "#…", "bas": "#…", "nuage": "#…", "lueur": "#…", "force": 0.2}, "soir": …, "nuit": …, "aube": …}
 *   "soleil", "lune": {"couleur", "taille"} · "liens": des étoiles reliées par des traits · "voile": deux couleurs, une bande de brume la nuit
 *   "trame": {"couleur", "maille": 1 à 4, "jour", "nuit"} : un filet tendu sur tout le ciel · "arches": des anneaux au loin
 *   "formes": {nom: des boîtes [x0, y0, z0, x1, y1, z1, "#rrvvbb", 1 si elle s'allume]} · "tuyaux" et "silhouettes" : posés dans le ciel, en trois dimensions, loin de tout
 *   "vide": true : pas d'air. Les étoiles se voient toujours, rien ne se perd dans la brume, et le soleil éclaire seul ce qui flotte au loin
 *   "univers": true : les autres univers se voient au loin · "ambiance": lueurs qui flottent et sons rares
 * `variantes` (à côté de `ciel`) : d'autres ciels pour la même dimension ; chacun choisit le sien, « /ciel ».
 * Le mod apporte celui du monde de base (`ciel.json`) ; un univers qui en dit un autre le remplace.
 */
final class Ciel {
    static final List<String> HEURES = List.of("jour", "soir", "nuit", "aube");
    private static final int VARIANTES = 5, FORMES = 4, BOITES = 48, SILHOUETTES = 16, TUYAUX = 4, ARCHES = 4;
    private static JsonObject defaut;
    /** Le ciel que le mod donne au monde de base. */
    static synchronized JsonObject defaut() { if (defaut == null) try (var i = Ciel.class.getResourceAsStream("/ciel.json")) { defaut = JsonParser.parseString(new String(i.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject(); } catch (java.io.IOException e) { throw new java.io.UncheckedIOException(e); } return defaut; }

    /** Relit la suite d'un ciel : `c` est ce qu'on nous dit, `n` ce qu'on garde. */
    static void suite(JsonObject c, JsonObject n) {
        if (!c.has("heures")) return; JsonObject h = new JsonObject(), dit = c.getAsJsonObject("heures"); Rendus.exiger(dit.has("jour") && dit.has("nuit"), "heures : il faut « jour » et « nuit »");
        for (String k : HEURES) if (dit.has(k)) { JsonObject x = dit.getAsJsonObject(k), y = new JsonObject(); for (String q : List.of("haut", "horizon", "bas")) y.addProperty(q, Rendus.couleur(x, q)); for (String q : List.of("nuage", "lueur")) if (x.has(q)) y.addProperty(q, Rendus.couleur(x, q)); y.addProperty("force", Rendus.nombre(x, "force", 0, 0, 1)); h.add(k, y); } n.add("heures", h);
        for (String k : List.of("soleil", "lune")) if (c.has(k)) { JsonObject x = c.getAsJsonObject(k), y = new JsonObject(); y.addProperty("couleur", Rendus.couleur(x, "couleur")); y.addProperty("taille", Rendus.nombre(x, "taille", 8, 1, 40)); n.add(k, y); }
        if (c.has("vide") && c.get("vide").getAsBoolean()) n.addProperty("vide", true);
        n.addProperty("liens", (int) Rendus.nombre(c, "liens", 0, 0, 400)); if (c.has("lien")) n.addProperty("lien", Rendus.couleur(c, "lien"));
        if (c.has("voile")) { JsonArray v = c.getAsJsonArray("voile"), w = new JsonArray(); Rendus.exiger(v.size() == 2, "voile : deux couleurs"); for (JsonElement e : v) { JsonObject x = new JsonObject(); x.add("c", e); w.add(Rendus.couleur(x, "c")); } n.add("voile", w); }
        if (c.has("trame")) { JsonObject x = c.getAsJsonObject("trame"), y = new JsonObject(); y.addProperty("couleur", Rendus.couleur(x, "couleur")); y.addProperty("maille", (int) Rendus.nombre(x, "maille", 3, 1, 4)); part(x, y); n.add("trame", y); }
        JsonArray l = new JsonArray(); for (JsonObject x : liste(c, "arches", ARCHES)) { JsonObject y = new JsonObject(); y.addProperty("couleur", Rendus.couleur(x, "couleur")); y.addProperty("azimut", Rendus.nombre(x, "azimut", 0, -360, 360)); y.addProperty("hauteur", Rendus.nombre(x, "hauteur", 30, -90, 90)); y.addProperty("rayon", Rendus.nombre(x, "rayon", 90, 2, 90)); y.addProperty("large", Rendus.nombre(x, "large", 2, .1, 30)); part(x, y); l.add(y); } n.add("arches", l);
        JsonObject f = new JsonObject(); if (c.has("formes")) { Rendus.exiger(c.getAsJsonObject("formes").size() <= FORMES, "formes : " + FORMES + " au plus"); for (var e : c.getAsJsonObject("formes").entrySet()) { Rendus.exiger(Univers.NOM.matcher(e.getKey()).matches(), "forme : nom refusé"); JsonArray b = e.getValue().getAsJsonArray(), g = new JsonArray(); Rendus.exiger(!b.isEmpty() && b.size() <= BOITES, "forme : de 1 à " + BOITES + " boîtes"); for (JsonElement q : b) g.add(boite(q.getAsJsonArray())); f.add(e.getKey(), g); } } n.add("formes", f);
        l = new JsonArray(); for (JsonObject x : liste(c, "tuyaux", TUYAUX)) { JsonObject y = new JsonObject(); y.add("de", point(x, "de")); y.add("a", point(x, "a")); y.addProperty("rayon", Rendus.nombre(x, "rayon", 6, .5, 60)); y.addProperty("couleur", Rendus.couleur(x, "couleur")); if (x.has("lampe")) y.addProperty("lampe", Rendus.couleur(x, "lampe")); l.add(y); } n.add("tuyaux", l); int tuyaux = l.size();
        l = new JsonArray(); for (JsonObject x : liste(c, "silhouettes", SILHOUETTES)) {
            JsonObject y = new JsonObject(); String k = x.has("forme") ? x.get("forme").getAsString() : ""; Rendus.exiger(f.has(k), "silhouette : forme inconnue « " + k + " »"); y.addProperty("forme", k); y.addProperty("taille", Rendus.nombre(x, "taille", 60, 1, 600));
            if (x.has("tuyau")) { int t = (int) Rendus.nombre(x, "tuyau", 0, 0, 9); Rendus.exiger(t < tuyaux, "silhouette : tuyau inconnu"); y.addProperty("tuyau", t); y.addProperty("place", Rendus.nombre(x, "place", 0, 0, 1)); y.addProperty("vitesse", Rendus.nombre(x, "vitesse", 4, -60, 60)); } else y.add("ou", point(x, "ou"));
            y.addProperty("tour", Rendus.nombre(x, "tour", 0, -20, 20)); y.addProperty("penche", Rendus.nombre(x, "penche", 0, -90, 90)); y.addProperty("cap", Rendus.nombre(x, "cap", 0, -360, 360)); l.add(y);
        } n.add("silhouettes", l);
        if (c.has("univers") && c.get("univers").getAsBoolean()) n.addProperty("univers", true);
        if (c.has("ambiance")) {
            JsonObject x = c.getAsJsonObject("ambiance"), y = new JsonObject(); if (x.has("lueurs")) { JsonArray g = new JsonArray(); for (JsonElement e : x.getAsJsonArray("lueurs")) { JsonObject o = new JsonObject(); o.add("c", e); if (g.size() < 4) g.add(Rendus.couleur(o, "c")); } y.add("lueurs", g); }
            y.addProperty("nombre", Rendus.nombre(x, "nombre", 1, 0, 4)); JsonArray s = new JsonArray(); for (JsonObject o : liste(x, "sons", 4)) { JsonObject z = new JsonObject(); String i = o.get("id").getAsString(), q = o.has("quand") ? o.get("quand").getAsString() : "tout"; Rendus.exiger(net.minecraft.resources.ResourceLocation.tryParse(i) != null, "son refusé"); Rendus.exiger(q.equals("tout") || q.equals("jour") || q.equals("nuit"), "son : quand = jour, nuit ou tout"); z.addProperty("id", i); z.addProperty("quand", q); z.addProperty("force", Rendus.nombre(o, "force", .2, 0, 1)); z.addProperty("grave", Rendus.nombre(o, "grave", 1, .5, 2)); z.addProperty("toutes", Rendus.nombre(o, "toutes", 60, 10, 3600)); s.add(z); } y.add("sons", s); n.add("ambiance", y);
        }
    }
    private static void part(JsonObject x, JsonObject y) { y.addProperty("jour", Rendus.nombre(x, "jour", .2, 0, 1)); y.addProperty("nuit", Rendus.nombre(x, "nuit", .6, 0, 1)); }
    private static List<JsonObject> liste(JsonObject o, String k, int max) { List<JsonObject> l = new ArrayList<>(); for (JsonElement e : Univers.liste(o, k)) l.add(e.getAsJsonObject()); Rendus.exiger(l.size() <= max, k + " : " + max + " au plus"); return l; }
    /** En blocs, l'œil au milieu, comme si le ciel était un décor de deux kilomètres. */
    private static JsonArray point(JsonObject o, String k) { Rendus.exiger(o.has(k) && o.getAsJsonArray(k).size() == 3, k + " : [x, y, z]"); JsonArray a = new JsonArray(); for (JsonElement e : o.getAsJsonArray(k)) { double v = e.getAsDouble(); Rendus.exiger(v >= -2000 && v <= 2000, k + " : 2000 au plus"); a.add(v); } return a; }
    private static JsonArray boite(JsonArray a) { JsonArray r = new JsonArray(); Rendus.exiger(a.size() == 7 || a.size() == 8, "une boîte = [x0, y0, z0, x1, y1, z1, \"#rrvvbb\"] et à la fin 1 si elle s'allume"); for (int i = 0; i < 6; i++) { double v = a.get(i).getAsDouble(); Rendus.exiger(v >= -1024 && v <= 1024, "boîte trop grande"); r.add(v); } for (int i = 0; i < 3; i++) Rendus.exiger(a.get(i).getAsDouble() < a.get(i + 3).getAsDouble(), "boîte plate ou à l'envers"); JsonObject o = new JsonObject(); o.add("c", a.get(6)); r.add(Rendus.couleur(o, "c")); r.add(a.size() == 8 && a.get(7).getAsInt() == 1 ? 1 : 0); return r; }
    /** Les autres ciels proposés pour la même dimension. */
    static JsonObject variantes(JsonObject o) {
        JsonObject r = new JsonObject(); Rendus.exiger(o.size() <= VARIANTES, "variantes : " + VARIANTES + " au plus"); for (var e : o.entrySet()) { Rendus.exiger(Univers.NOM.matcher(e.getKey()).matches() && !e.getKey().equals("normal"), "variante : nom refusé"); r.add(e.getKey(), Rendus.ciel(e.getValue().getAsJsonObject())); } return r;
    }
    private Ciel() {}
}
