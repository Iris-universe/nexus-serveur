package nexus;

import com.google.gson.*;
import com.mojang.brigadier.arguments.*;
import com.mojang.brigadier.builder.*;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import net.minecraft.commands.*;
import net.minecraft.commands.arguments.*;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;

/**
 * Ce que l'hôte échange avec les autres univers : `nexus_echanges.json`, dans le monde. Sans lui, rien ne passe.
 * {"tous": {…}, "voisins": {"usine": {"donner": ["nexus:objets"], "accepter": ["nexus:score"], "synchroniser": false, "objets": ["#c:ores"], "scores": ["mineur"],
 *   "cadeaux": {"usine:plaque": {"objet": "minecraft:iron_ingot", "par_jour": 16}}, "fonction": "monunivers:arrivee"}}}
 * Un voisin reprend `tous`, sauf ce qu'il règle lui-même.
 */
final class Echanges {
    private static final org.slf4j.Logger JOURNAL = com.mojang.logging.LogUtils.getLogger();
    /** Ce qu'un cadeau de là-bas devient ici, et combien un joueur peut en recevoir par jour. */ record Cadeau(String objet, int parJour) {}
    record Reglage(Set<String> donner, Set<String> accepter, boolean synchroniser, List<String> objets, List<String> scores, Map<String, Cadeau> cadeaux, String fonction) { boolean ecoute() { return !accepter.isEmpty() || !cadeaux.isEmpty(); } }
    private static final Reglage RIEN = new Reglage(Set.of(), Set.of(), false, List.of(), List.of(), Map.of(), "");
    private static volatile JsonObject tout = new JsonObject(); private static volatile Map<String, Reglage> lus = new java.util.concurrent.ConcurrentHashMap<>(); private static Path fichier; private static long vu; private static MinecraftServer serveur;

    static void demarrer(MinecraftServer s) { serveur = s; fichier = s.getWorldPath(LevelResource.ROOT).resolve("nexus_echanges.json"); vu = 0; prendre(new JsonObject()); relire(); }
    private static void prendre(JsonObject o) { tout = o; lus = new java.util.concurrent.ConcurrentHashMap<>(); }
    /** L'hôte a changé le fichier à la main ? Faux, il ne change rien et on le dit. */
    private static void relire() {
        try { long t = Files.exists(fichier) ? Files.getLastModifiedTime(fichier).toMillis() : 0; if (t == vu) return; vu = t; JsonObject o = t == 0 ? new JsonObject() : JsonParser.parseString(Files.readString(fichier)).getAsJsonObject(); lire(objet(o, "tous"), RIEN); for (String k : objet(o, "voisins").keySet()) lire(objet(objet(o, "voisins"), k), RIEN); prendre(o); JOURNAL.info("Échanges avec les autres univers : {}", o); Commun.regler(); }
        catch (IOException | RuntimeException e) { JOURNAL.error("nexus_echanges.json : {} ; les réglages d'avant restent", e.getMessage()); }
    }
    static void tour() { if (serveur != null && serveur.getTickCount() % 100 == 0) relire(); }
    private static JsonObject objet(JsonObject o, String k) { return o.has(k) ? o.getAsJsonObject(k) : new JsonObject(); }
    private static List<String> liste(JsonObject o, String k, Collection<String> d) { if (!o.has(k)) return List.copyOf(d); List<String> l = new ArrayList<>(); o.getAsJsonArray(k).forEach(x -> l.add(x.getAsString())); return l; }
    static Reglage lire(JsonObject o, Reglage d) {
        Map<String, Cadeau> c = d.cadeaux; if (o.has("cadeaux")) { c = new TreeMap<>(); for (var e : o.getAsJsonObject("cadeaux").entrySet()) { boolean n = e.getValue().isJsonPrimitive(); JsonObject x = n ? null : e.getValue().getAsJsonObject(); c.put(e.getKey(), new Cadeau(n ? e.getKey() : Univers.texte(x, "objet", e.getKey()), Math.clamp(n ? e.getValue().getAsInt() : x.get("par_jour").getAsInt(), 0, 6400))); } }
        Set<String> g = new TreeSet<>(liste(o, "donner", d.donner)), a = new TreeSet<>(liste(o, "accepter", d.accepter)); for (String s : g) if (!Bagage.sujet(s)) throw new IllegalArgumentException("sujet « " + s + " » : univers:nom"); for (String s : a) if (!Bagage.sujet(s)) throw new IllegalArgumentException("sujet « " + s + " » : univers:nom");
        return new Reglage(g, a, o.has("synchroniser") ? o.get("synchroniser").getAsBoolean() : d.synchroniser, liste(o, "objets", d.objets), liste(o, "scores", d.scores), c, Univers.texte(o, "fonction", d.fonction));
    }
    static Reglage de(String voisin) { return lus.computeIfAbsent(voisin, k -> lire(objet(objet(tout, "voisins"), k), lire(objet(tout, "tous"), RIEN))); }
    static boolean unCommun() { if (de("").synchroniser) return true; for (String k : objet(tout, "voisins").keySet()) if (de(k).synchroniser) return true; return false; }

    // --- la commande --------------------------------------------------------------------------------------------------------------
    private static String changer(String qui, java.util.function.BiConsumer<JsonObject, Reglage> f) {
        if (!qui.equals("tous") && Voisins.voisin(qui) == null && !objet(tout, "voisins").has(qui)) return "Univers inconnu. Les voisins : " + String.join(", ", noms());
        JsonObject o = tout.deepCopy(), v = objet(o, "voisins"), x = qui.equals("tous") ? objet(o, "tous") : objet(v, qui); f.accept(x, qui.equals("tous") ? lire(x, RIEN) : de(qui)); if (qui.equals("tous")) o.add("tous", x); else { v.add(qui, x); o.add("voisins", v); }
        try { Voyage.ecrire(fichier, new GsonBuilder().setPrettyPrinting().create().toJson(o).getBytes(StandardCharsets.UTF_8)); vu = Files.getLastModifiedTime(fichier).toMillis(); } catch (IOException e) { return "Pas écrit : " + e.getMessage(); } prendre(o); Commun.regler(); return null;
    }
    private static JsonArray tableau(Collection<String> l) { JsonArray a = new JsonArray(); l.forEach(a::add); return a; }
    private static List<String> noms() { List<String> l = new ArrayList<>(List.of("tous")); Voisins.tous().forEach(v -> l.add(v.id)); return l; }
    static String dire() {
        StringBuilder b = new StringBuilder("Par défaut : ").append(dire(de(""))); for (Voisins.Voisin v : Voisins.tous()) { Reglage r = de(v.id); b.append("\n« ").append(v.nom).append(" » (").append(v.id).append(") : ").append(dire(r)); if (r.synchroniser) b.append(v.scene ? ", mais ce n'est pas un Minecraft" : Commun.actif(v) ? " (les deux d'accord : en marche)" : v.commun ? "" : ", mais lui ne l'a pas activé"); else if (v.commun) b.append(" ; lui propose l'inventaire commun"); } return b.toString();
    }
    private static String dire(Reglage r) { List<String> l = new ArrayList<>(); if (!r.donner.isEmpty()) l.add("donne à lire " + String.join(", ", r.donner)); if (!r.accepter.isEmpty()) l.add("lit " + String.join(", ", r.accepter)); if (!r.cadeaux.isEmpty()) l.add("accepte en cadeau " + String.join(", ", r.cadeaux.keySet())); if (r.synchroniser) l.add("inventaire commun"); return l.isEmpty() ? "rien ne passe" : String.join(" ; ", l); }
    private static int fini(CommandSourceStack s, String non) { if (non != null) s.sendFailure(Component.literal(non)); else s.sendSuccess(() -> Component.literal(dire()), true); return non == null ? 1 : 0; }
    private static RequiredArgumentBuilder<CommandSourceStack, String> qui() { return Commands.argument("univers", StringArgumentType.word()).suggests((c, b) -> SharedSuggestionProvider.suggest(noms(), b)); }
    private static LiteralArgumentBuilder<CommandSourceStack> sujets(String mot) {
        return Commands.literal(mot).then(qui().then(Commands.argument("sujet", ResourceLocationArgument.id()).suggests((c, b) -> SharedSuggestionProvider.suggest(List.of(Bagage.OBJETS, Bagage.APPARENCE, Bagage.SCORE), b)).then(Commands.argument("oui", BoolArgumentType.bool()).executes(c -> {
            String s = ResourceLocationArgument.getId(c, "sujet").toString(); boolean oui = BoolArgumentType.getBool(c, "oui"); return fini(c.getSource(), changer(StringArgumentType.getString(c, "univers"), (o, r) -> { Set<String> l = new TreeSet<>(mot.equals("donner") ? r.donner : r.accepter); if (oui) l.add(s); else l.remove(s); o.add(mot, tableau(l)); })); }))));
    }
    /** /nexus echanges : voir · donner|accepter UNIVERS SUJET true|false · synchroniser UNIVERS true|false · cadeau UNIVERS CHOSE OBJET PAR_JOUR · inventaire JOUEUR [reprendre] · dire JOUEUR SUJET JSON */
    static LiteralArgumentBuilder<CommandSourceStack> commande() {
        return Commands.literal("echanges").requires(s -> s.hasPermission(2)).executes(c -> fini(c.getSource(), null)).then(sujets("donner").requires(s -> s.hasPermission(3))).then(sujets("accepter").requires(s -> s.hasPermission(3)))
            .then(Commands.literal("synchroniser").requires(s -> s.hasPermission(3)).then(qui().then(Commands.argument("oui", BoolArgumentType.bool()).executes(c -> fini(c.getSource(), changer(StringArgumentType.getString(c, "univers"), (o, r) -> o.addProperty("synchroniser", BoolArgumentType.getBool(c, "oui"))))))))
            .then(Commands.literal("cadeau").requires(s -> s.hasPermission(3)).then(qui().then(Commands.argument("chose", ResourceLocationArgument.id()).then(Commands.argument("objet", ResourceLocationArgument.id()).suggests((c, b) -> SharedSuggestionProvider.suggestResource(net.minecraft.core.registries.BuiltInRegistries.ITEM.keySet(), b)).then(Commands.argument("par_jour", IntegerArgumentType.integer(0, 6400)).executes(c -> {
                String k = ResourceLocationArgument.getId(c, "chose").toString(); ResourceLocation i = ResourceLocationArgument.getId(c, "objet"); int n = IntegerArgumentType.getInteger(c, "par_jour"); if (!net.minecraft.core.registries.BuiltInRegistries.ITEM.containsKey(i)) return fini(c.getSource(), "Objet inconnu : " + i);
                return fini(c.getSource(), changer(StringArgumentType.getString(c, "univers"), (o, r) -> { JsonObject l = new JsonObject(); r.cadeaux.forEach((x, y) -> { JsonObject q = new JsonObject(); q.addProperty("objet", y.objet); q.addProperty("par_jour", y.parJour); l.add(x, q); }); l.remove(k); if (n > 0) { JsonObject q = new JsonObject(); q.addProperty("objet", i.toString()); q.addProperty("par_jour", n); l.add(k, q); } o.add("cadeaux", l); })); }))))))
            .then(Commands.literal("inventaire").then(Commands.argument("joueur", GameProfileArgument.gameProfile()).executes(c -> { for (var p : GameProfileArgument.getGameProfiles(c, "joueur")) { String t = Commun.ou(p.getId()); c.getSource().sendSuccess(() -> Component.literal(p.getName() + " : " + (t.isEmpty() ? "son inventaire est ici, ou n'est jamais passé par ici" : t)), false); } return 1; })
                .then(Commands.literal("reprendre").requires(s -> s.hasPermission(3)).executes(c -> { for (var p : GameProfileArgument.getGameProfiles(c, "joueur")) try { String t = Commun.forcer(p.getId()); c.getSource().sendSuccess(() -> Component.literal(p.getName() + " : " + t), true); } catch (IOException e) { c.getSource().sendFailure(Component.literal("Pas écrit : " + e.getMessage())); } return 1; }))))
            .then(Commands.literal("dire").then(Commands.argument("joueur", EntityArgument.player()).then(Commands.argument("sujet", ResourceLocationArgument.id()).then(Commands.argument("json", StringArgumentType.greedyString()).executes(c -> { String non = Bagage.mettre(EntityArgument.getPlayer(c, "joueur"), ResourceLocationArgument.getId(c, "sujet").toString(), StringArgumentType.getString(c, "json")); if (non != null) c.getSource().sendFailure(Component.literal(non)); return non == null ? 1 : 0; })))));
    }
    private Echanges() {}
}
