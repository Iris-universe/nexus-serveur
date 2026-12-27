package nexus;

import com.google.gson.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Le rendu d'une dimension, en données : son ciel, son brouillard, sa lumière, et un shader (Glsl). `rendus` dans univers.json, un par dimension :
 *   "neant:neant": {"ciel": {"haut": "#0b0716", "horizon": "#3d2170", "bas": "#05030a", "etoiles": 600, "etoile": "#cdb8ff", "nuages": false, "astres": [{"couleur": "#b79cff", "taille": 9, "azimut": 40, "hauteur": 25, "anneau": true}]},
 *                   "brouillard": {"couleur": "#2a1650", "debut": 20, "fin": 90}, "lumiere": {"teinte": "#d9ccff", "minimum": 0.2}, "shader": "neant"}
 * Le serveur envoie, le jeu dessine. Un décor copié d'une autre machine (Miroir) se dessine avec le rendu de là-bas.
 */
public final class Rendus {
    public static final int CORPS_MAX = 16384, DIMENSIONS_MAX = 64;
    private static final org.slf4j.Logger JOURNAL = com.mojang.logging.LogUtils.getLogger();
    private static volatile Map<String, byte[]> ici = Map.of(); private static final Map<String, byte[]> MIROIRS = new HashMap<>(); private static boolean exige; private static final String BASE = "minecraft:overworld";

    /** Le nom sous lequel le jeu cherche un rendu : la dimension, et la place quand c'est un décor copié. */
    public static String cle(Level l, double x) { String d = l.dimension().location().toString(); return Miroir.cache(d) ? d + "|" + Math.round(x / 512) : d; }

    // --- lire -----------------------------------------------------------------------------------------------------------
    /** Tout est relu et réécrit : rien d'inconnu ne passe, chaque nombre a ses bornes. Une erreur dit laquelle. shaders : le texte d'un fichier, ou null si tout est déjà dedans. */
    static JsonObject ciel(JsonObject c) {
        JsonObject n = new JsonObject(); if (c.has("nom")) { String t = c.get("nom").getAsString(); n.addProperty("nom", t.substring(0, Math.min(32, t.length()))); } for (String k : List.of("haut", "horizon", "bas", "etoile")) if (c.has(k)) n.addProperty(k, couleur(c, k)); exiger(c.has("haut"), "ciel : il faut « haut »");
        n.addProperty("etoiles", (int) nombre(c, "etoiles", 0, 0, 2000)); n.addProperty("nuages", c.has("nuages") && c.get("nuages").getAsBoolean()); JsonArray a = new JsonArray(); exiger(Univers.liste(c, "astres").size() <= 4, "ciel : 4 astres au plus");
        for (JsonElement e : Univers.liste(c, "astres")) { JsonObject x = e.getAsJsonObject(), y = new JsonObject(); y.addProperty("couleur", couleur(x, "couleur")); y.addProperty("taille", nombre(x, "taille", 6, .5, 60)); y.addProperty("azimut", nombre(x, "azimut", 0, -360, 360)); y.addProperty("hauteur", nombre(x, "hauteur", 40, -90, 90)); y.addProperty("anneau", x.has("anneau") && x.get("anneau").getAsBoolean()); a.add(y); }
        n.add("astres", a); Ciel.suite(c, n); return n;
    }
    static JsonObject un(JsonObject o, java.util.function.UnaryOperator<String> shaders) {
        JsonObject r = new JsonObject();
        if (o.has("ciel")) { r.add("ciel", ciel(o.getAsJsonObject("ciel"))); if (o.has("variantes")) r.add("variantes", Ciel.variantes(o.getAsJsonObject("variantes"))); }
        if (o.has("brouillard")) { JsonObject c = o.getAsJsonObject("brouillard"), n = new JsonObject(); n.addProperty("couleur", couleur(c, "couleur")); double d = nombre(c, "debut", -1, -64, 4096), f = nombre(c, "fin", -1, 2, 4096); if (c.has("fin")) { exiger(d < f, "brouillard : debut avant fin"); n.addProperty("debut", c.has("debut") ? d : 0); n.addProperty("fin", f); } if (c.has("part")) n.addProperty("part", nombre(c, "part", .6, 0, .99)); r.add("brouillard", n); }
        if (o.has("lumiere")) { JsonObject c = o.getAsJsonObject("lumiere"), n = new JsonObject(); n.addProperty("teinte", c.has("teinte") ? couleur(c, "teinte") : "#ffffff"); n.addProperty("minimum", nombre(c, "minimum", 0, 0, 1)); if (c.has("nuit")) n.addProperty("nuit", couleur(c, "nuit")); r.add("lumiere", n); }
        String g = o.has("shader") && shaders != null ? shaders.apply(o.get("shader").getAsString()) : o.has("glsl") ? o.get("glsl").getAsString() : null;
        if (g != null) { Glsl.Lu l = Glsl.lire(g); exiger(l.non() == null, "shader : " + l.non()); r.addProperty("glsl", l.texte()); }
        if (o.has("exige") && o.get("exige").getAsBoolean()) r.addProperty("exige", true);
        if (o.has("ecart")) { JsonArray a = new JsonArray(); for (int i = 0; i < 3; i++) a.add(Math.clamp(o.getAsJsonArray("ecart").get(i).getAsInt(), -60_000_000, 60_000_000)); r.add("ecart", a); }
        exiger(octets(r).length <= CORPS_MAX, "rendu trop lourd"); return r;
    }
    /** Venu d'ailleurs : null si ce n'est pas un rendu ; un shader refusé tombe seul, le reste s'affiche. */
    public static JsonObject relire(byte[] b) {
        if (b.length == 0 || b.length > CORPS_MAX) return null;
        try { JsonObject o = JsonParser.parseString(new String(b, StandardCharsets.UTF_8)).getAsJsonObject(); o.remove("shader"); if (o.has("glsl")) { Glsl.Lu l = Glsl.lire(o.get("glsl").getAsString()); if (l.non() != null) { JOURNAL.warn("Shader refusé : {}", l.non()); o.remove("glsl"); } } return un(o, null); }
        catch (RuntimeException e) { JOURNAL.warn("Rendu illisible : {}", e.toString()); return null; }
    }
    static String couleur(JsonObject o, String k) { exiger(o.has(k) && o.get(k).getAsString().matches("#[0-9a-fA-F]{6}"), k + " : une couleur « #rrvvbb »"); return o.get(k).getAsString(); }
    static double nombre(JsonObject o, String k, double d, double min, double max) { if (!o.has(k)) return d; double v = o.get(k).getAsDouble(); exiger(v >= min && v <= max, k + " : de " + min + " à " + max); return v; }
    static void exiger(boolean b, String m) { if (!b) throw new IllegalStateException(m); }
    private static byte[] octets(JsonObject o) { return o.toString().getBytes(StandardCharsets.UTF_8); }

    /** Le texte de shaders/NOM.glsl, dans le dossier de l'univers qui le demande. */
    static String fichier(java.nio.file.Path univers, String nom) {
        exiger(Univers.NOM.matcher(nom).matches(), "shader : nom refusé « " + nom + " »"); java.nio.file.Path p = univers.resolve("shaders/" + nom + ".glsl");
        try { exiger(java.nio.file.Files.size(p) <= Glsl.OCTETS_MAX, nom + ".glsl : " + Glsl.OCTETS_MAX + " octets au plus"); return java.nio.file.Files.readString(p); } catch (java.io.IOException e) { throw new IllegalStateException("shaders/" + nom + ".glsl manque ou est illisible"); }
    }
    /** Ce qu'un univers.json dit de ses dimensions. */
    static Map<String, JsonObject> lire(JsonObject u, java.nio.file.Path d) {
        Map<String, JsonObject> m = new LinkedHashMap<>(); if (!u.has("rendus")) return m; boolean exige = false; for (JsonElement e : Univers.liste(u, "requis")) exige |= e.getAsString().equals("shader@1");
        for (var e : u.getAsJsonObject("rendus").entrySet()) try { exiger(net.minecraft.resources.ResourceLocation.tryParse(e.getKey()) != null, "dimension refusée"); JsonObject o = un(e.getValue().getAsJsonObject(), n -> fichier(d, n)); if (exige && o.has("glsl")) o.addProperty("exige", true); m.put(e.getKey(), o); } catch (RuntimeException x) { throw new IllegalStateException("rendu de « " + e.getKey() + " » : " + x.getMessage(), x); }
        exiger(m.size() <= DIMENSIONS_MAX, "rendus : " + DIMENSIONS_MAX + " au plus"); return m;
    }

    // --- envoyer ---------------------------------------------------------------------------------------------------------
    /** Le nouvel état de l'univers. exige : un jeu qui ne sait pas l'afficher n'entre pas. */
    static void poser(Map<String, JsonObject> m, boolean oblige) {
        Map<String, byte[]> avant = ici, n = new LinkedHashMap<>(); if (!m.containsKey(BASE)) n.put(BASE, octets(un(Ciel.defaut(), null))); m.forEach((k, o) -> n.put(k, octets(o))); ici = Collections.unmodifiableMap(n); exige = oblige;
        n.forEach((k, b) -> { if (!Arrays.equals(b, avant.get(k))) dire(k, b); }); for (String k : avant.keySet()) if (!n.containsKey(k)) dire(k, new byte[0]);
    }
    private static void dire(String k, byte[] b) { MinecraftServer s = Univers.serveur(); if (s != null && s.getPlayerList() != null) for (ServerPlayer j : s.getPlayerList().getPlayers()) dire(j, k, b); }
    private static void dire(ServerPlayer j, String k, byte[] b) { if (j.connection.hasChannel(Reseau.RenduVu.T)) PacketDistributor.sendToPlayer(j, new Reseau.RenduVu(k, b)); }
    /** Il vient d'entrer : tout de suite, avant de voir quoi que ce soit. */
    static void accueillir(ServerPlayer j) {
        if (exige && !j.connection.hasChannel(Reseau.RenduVu.T)) { j.connection.disconnect(net.minecraft.network.chat.Component.literal("Cet univers a son propre rendu : il faut Nexus " + Nexus.version())); return; }
        ici.forEach((k, b) -> dire(j, k, b)); MIROIRS.forEach((k, b) -> dire(j, k, b));
    }
    /** Cette dimension demande-t-elle un shader ? (la note de poids) */
    static boolean aShader(net.minecraft.server.level.ServerLevel l) { JsonObject o = relire(de(l.dimension().location().toString())); return o != null && o.has("glsl"); }
    static byte[] de(String dimension) { return ici.getOrDefault(dimension, new byte[0]); }
    /** Le décor d'une porte vers une autre machine : le rendu de là-bas part aussitôt chez les joueurs, qui le préparent avant que la vue s'ouvre. */
    static void miroir(String cle, byte[] b, int x, int y, int z) {
        JsonObject o = relire(b); byte[] n = new byte[0]; if (o != null) { o.remove("exige"); JsonArray a = new JsonArray(); a.add(x); a.add(y); a.add(z); o.add("ecart", a); n = octets(o); if (n.length > CORPS_MAX) n = new byte[0]; }
        if (Arrays.equals(n, MIROIRS.getOrDefault(cle, new byte[0]))) return; if (n.length == 0) MIROIRS.remove(cle); else MIROIRS.put(cle, n); dire(cle, n);
    }
    static void vider() { ici = Map.of(); MIROIRS.clear(); exige = false; }
    private Rendus() {}
}
