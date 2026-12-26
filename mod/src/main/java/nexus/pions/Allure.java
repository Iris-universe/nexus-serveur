package nexus.pions;

import com.google.gson.*;
import java.util.*;
import net.minecraft.resources.ResourceLocation;

/**
 * Une créature animée, en données : assets/ESPACE/creatures/NOM.json. Des os (boîtes, pivot, parent), une texture, et des formules qui les font bouger.
 * `entrees` : ce que l'univers dit d'elle en direct (Etats) · `tour` : ce qui se souvient, recalculé vingt fois par seconde · `image` : calculs du moment · `anime` : « os.axe » → formule (degrés, pixels, échelle ; `os*` = _g et _d en miroir).
 * `monture` : où l'on s'assied, et comment le joueur la mène, à pied comme en vol. Voir « Une créature animée » dans docs/ARCHITECTURE.md.
 */
public final class Allure {
    /** Ce que toute formule peut lire. */
    public static final List<String> CONNUS = List.of("pas", "elan", "age", "lacet", "hauteur", "petit", "sol", "eau", "blesse", "mort", "attaque", "vie", "vx", "vy", "vz", "vh", "cap", "virage", "id", "tic", "poids", "taille", "monte", "moi", "assis", "large", "haut", "invisible",
        "avant", "cote", "saut", "accroupi", "regard", "regard_v", "g", "mx", "my", "mz", "choc", "touche1", "touche2", "touche3", "x", "y", "z", "pente", "px", "py", "pz");
    public static final int OCTETS = 1 << 18, OS = 200, BOITES = 1000, ENTREES = 64;
    public record Boite(float[] o, float[] d, int u, int v, float gonfle, boolean miroir) {}
    public record Os(String nom, int parent, float[] pivot, float[] rot, List<Boite> boites) {}
    public record Calcul(int place, Formule f) {}
    /** axe : 0 à 2 rotation, 3 à 5 place, 6 à 8 échelle, 9 visible. */ public record Geste(int os, int axe, double signe, Formule f) {}
    public record Couche(ResourceLocation texture, boolean lueur, Formule si) {}
    public record Bruit(ResourceLocation son, Formule si, Formule volume, Formule ton) {}
    public record Poussiere(String quoi, Formule nombre, Formule[] ou) {}
    public record Selle(List<Formule[]> places, Formule pilote, Formule retient, List<Calcul> tour, Formule marche, Formule vitesse, Formule[] pas, Formule[] va, Formule lacet, Formule tangage) {}

    public final int tl, th; public final ResourceLocation texture; public final Formule peau; public final List<ResourceLocation> peaux = new ArrayList<>(); public final float ombre; public final List<Os> os = new ArrayList<>(); public final Map<String, Integer> places = new LinkedHashMap<>(); public final double[] depart;
    public final List<Calcul> tour, image; public final List<Geste> gestes = new ArrayList<>(); public final List<Couche> couches = new ArrayList<>(); public final List<Bruit> bruits = new ArrayList<>(); public final List<Poussiere> poussieres = new ArrayList<>();
    public final Formule echelle, roulis, tangage, garrot, camera; public final Selle selle; private int noeuds;
    /** Combien de valeurs l’univers en dit. */ public final int entrees;
    /** Les places qui se souviennent d'un tour à l'autre : le dessin glisse entre les deux. */ public final int[] souvenirs;

    public Allure(byte[] b) {
        if (b.length > OCTETS) throw new IllegalArgumentException("créature trop lourde"); JsonObject o = JsonParser.parseString(new String(b, java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
        JsonArray t = o.has("taille") ? o.getAsJsonArray("taille") : null; tl = t == null ? 64 : borne(t.get(0).getAsInt(), 4096); th = t == null ? 64 : borne(t.get(1).getAsInt(), 4096); ombre = o.has("ombre") ? Math.clamp(o.get("ombre").getAsFloat(), 0, 8) : .4f;
        if (o.has("textures")) for (JsonElement e : o.getAsJsonArray("textures")) { if (peaux.size() >= 64) throw new IllegalArgumentException("64 textures au plus"); peaux.add(ResourceLocation.parse(e.getAsString())); } texture = o.has("texture") ? ResourceLocation.parse(o.get("texture").getAsString()) : peaux.getFirst(); if (peaux.isEmpty()) peaux.add(texture);
        for (String s : CONNUS) places.put(s, places.size()); List<double[]> d = new ArrayList<>(); if (o.has("entrees")) { if (o.getAsJsonObject("entrees").size() > ENTREES) throw new IllegalArgumentException("trop d'entrées"); for (var e : o.getAsJsonObject("entrees").entrySet()) d.add(new double[]{place(e.getKey()), e.getValue().getAsDouble()}); }
        entrees = places.size() - CONNUS.size(); JsonObject m = o.has("monture") ? o.getAsJsonObject("monture") : null; List<Integer> sv = new ArrayList<>();
        // les noms d'abord : un calcul peut lire celui d'après, à sa valeur du tour d'avant
        for (JsonArray l : new JsonArray[]{liste(o, "tour"), m == null ? new JsonArray() : liste(m, "tour")}) for (JsonElement e : l) { int k = place(e.getAsJsonArray().get(0).getAsString()); sv.add(k); if (e.getAsJsonArray().size() > 2) d.add(new double[]{k, e.getAsJsonArray().get(2).getAsDouble()}); }
        for (JsonElement e : liste(o, "image")) place(e.getAsJsonArray().get(0).getAsString()); souvenirs = sv.stream().distinct().mapToInt(Integer::intValue).toArray();
        tour = calculs(liste(o, "tour")); image = calculs(liste(o, "image")); Map<String, Integer> n = new HashMap<>(); int nb = 0;
        for (JsonElement e : o.getAsJsonArray("os")) { JsonObject x = e.getAsJsonObject(); String k = x.get("nom").getAsString(); Integer p = x.has("parent") ? n.get(x.get("parent").getAsString()) : (Integer) (-1); if (p == null || n.containsKey(k) || os.size() >= OS) throw new IllegalArgumentException("os « " + k + " » : son parent vient avant lui, un seul par nom, " + OS + " au plus"); List<Boite> l = new ArrayList<>();
            for (JsonElement y : liste(x, "cubes")) { if (++nb > BOITES) throw new IllegalArgumentException("trop de boîtes"); JsonObject q = y.getAsJsonObject(); JsonArray uv = q.getAsJsonArray("uv"); l.add(new Boite(trois(q, "o"), trois(q, "d"), uv.get(0).getAsInt(), uv.get(1).getAsInt(), q.has("gonfle") ? q.get("gonfle").getAsFloat() : 0, q.has("miroir") && q.get("miroir").getAsBoolean())); }
            n.put(k, os.size()); os.add(new Os(k, p, trois(x, "pivot"), trois(x, "rot"), l)); }
        if (o.has("anime")) for (var e : o.getAsJsonObject("anime").entrySet()) { int i = e.getKey().lastIndexOf('.'); String k = e.getKey().substring(0, Math.max(0, i)); int axe = List.of("rx", "ry", "rz", "x", "y", "z", "sx", "sy", "sz", "vu").indexOf(e.getKey().substring(i + 1)); if (axe < 0) throw new IllegalArgumentException("« " + e.getKey() + " » : os.rx, ry, rz, x, y, z, sx, sy, sz ou vu"); Formule f = formule(e.getValue());
            if (k.endsWith("*")) { k = k.substring(0, k.length() - 1); geste(n, k + "_g", axe, 1, f); geste(n, k + "_d", axe, axe == 1 || axe == 2 || axe == 3 ? -1 : 1, f); } else geste(n, k, axe, 1, f); }
        for (JsonElement e : liste(o, "couches")) { JsonObject x = e.getAsJsonObject(); if (couches.size() >= 8) throw new IllegalArgumentException("8 couches au plus"); couches.add(new Couche(ResourceLocation.parse(x.get("texture").getAsString()), x.has("lueur") && x.get("lueur").getAsBoolean(), f(x, "si", "1"))); }
        for (JsonElement e : liste(o, "sons")) { JsonObject x = e.getAsJsonObject(); if (bruits.size() >= 16) throw new IllegalArgumentException("16 sons au plus"); bruits.add(new Bruit(ResourceLocation.parse(x.get("son").getAsString()), f(x, "si", "0"), f(x, "volume", "1"), f(x, "ton", "1"))); }
        for (JsonElement e : liste(o, "particules")) { JsonObject x = e.getAsJsonObject(); if (poussieres.size() >= 8) throw new IllegalArgumentException("8 particules au plus"); Formule[] w = new Formule[6]; int i = 0; for (String s : List.of("x", "y", "z", "vx", "vy", "vz")) w[i++] = f(x, s, "0"); poussieres.add(new Poussiere(x.get("quoi").getAsString(), f(x, "nombre", "1"), w)); }
        peau = f(o, "peau", "0"); echelle = f(o, "echelle", "1"); roulis = f(o, "roulis", "0"); tangage = f(o, "tangage", "0"); garrot = f(o, "garrot", "0.75"); camera = f(o, "camera", "1");
        if (m == null) selle = null; else { List<Formule[]> l = new ArrayList<>(); for (JsonElement e : liste(m, "places")) { Formule[] w = new Formule[3]; for (int i = 0; i < 3; i++) w[i] = formule(e.getAsJsonArray().get(i)); l.add(w); } if (l.size() > 16) throw new IllegalArgumentException("16 places au plus");
            selle = new Selle(l, f(m, "pilote", "0"), f(m, "retient", "0"), calculs(liste(m, "tour")), f(m, "marche", "1"), f(m, "vitesse", "0.2"), new Formule[]{f(m, "marche_cote", "cote * 0.5"), f(m, "marche_avant", "avant")}, new Formule[]{f(m, "dx", "mx"), f(m, "dy", "my"), f(m, "dz", "mz")}, f(m, "lacet", "regard"), f(m, "tangage", "0")); }
        depart = new double[places.size()]; for (double[] v : d) depart[(int) v[0]] = v[1];
    }
    private int place(String k) { if (!k.matches("[a-z][a-z0-9_]{0,31}") || CONNUS.contains(k) || k.equals("pi")) throw new IllegalArgumentException("nom refusé « " + k + " »"); if (places.size() > 400) throw new IllegalArgumentException("trop de noms"); return places.computeIfAbsent(k, x -> places.size()); }
    private void geste(Map<String, Integer> n, String k, int axe, double s, Formule f) { Integer i = n.get(k); if (i == null) throw new IllegalArgumentException("os inconnu « " + k + " »"); gestes.add(new Geste(i, axe, s, f)); }
    private Formule formule(JsonElement e) { if (++noeuds > 1500) throw new IllegalArgumentException("trop de formules"); return Formule.lire(e.getAsString(), k -> places.getOrDefault(k, -1)); }
    private Formule f(JsonObject o, String k, String d) { return formule(o.has(k) ? o.get(k) : new JsonPrimitive(d)); }
    private List<Calcul> calculs(JsonArray a) { List<Calcul> l = new ArrayList<>(); for (JsonElement e : a) l.add(new Calcul(places.get(e.getAsJsonArray().get(0).getAsString()), formule(e.getAsJsonArray().get(1)))); return List.copyOf(l); }
    static JsonArray liste(JsonObject o, String k) { return o.has(k) ? o.getAsJsonArray(k) : new JsonArray(); }
    private static int borne(int n, int max) { if (n < 1 || n > max) throw new IllegalArgumentException("taille refusée"); return n; }
    private static float[] trois(JsonObject o, String k) { float[] r = new float[3]; if (o.has(k)) for (int i = 0; i < 3; i++) { r[i] = o.getAsJsonArray(k).get(i).getAsFloat(); if (!(Math.abs(r[i]) <= 4096)) throw new IllegalArgumentException("nombre démesuré"); } return r; }
    public int ou(String k) { return places.getOrDefault(k, -1); }
}
