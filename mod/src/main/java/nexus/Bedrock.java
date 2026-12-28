package nexus;

import com.google.gson.*;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.function.Supplier;
import net.minecraft.commands.*;
import net.minecraft.network.chat.Component;

/**
 * Les mondes Bedrock où mènent nos portes (docs/BEDROCK.md). Ce serveur ne leur parle jamais : il dit seulement au jeu du joueur où ils sont. C'est ce jeu qui s'y relie, avec le compte de son joueur, par la
 * passerelle qui tourne à côté de lui (client/Traducteur). bedrock.json, à côté du monde : {"maison": {"adresse": "hote:19132", "nom": "La maison"}}.
 */
final class Bedrock {
    private static final org.slf4j.Logger JOURNAL = com.mojang.logging.LogUtils.getLogger();
    static final String MONDE = "scene:monde"; private static final int MAX = 32;
    private record Lieu(String adresse, String nom) {}
    private static final Map<String, Lieu> LIEUX = new TreeMap<>();
    private static Path fichier() { return Path.of(System.getProperty("nexus.bedrock", "bedrock.json")); }

    static void demarrer() {
        LIEUX.clear(); Path f = fichier(); if (!Files.isRegularFile(f)) return;
        try { for (var e : JsonParser.parseString(Files.readString(f)).getAsJsonObject().entrySet()) { JsonObject o = e.getValue().getAsJsonObject(); String non = poser(e.getKey(), o.get("adresse").getAsString(), o.get("nom").getAsString()); if (non != null) JOURNAL.warn("bedrock.json, {} : {}", e.getKey(), non); } }
        catch (IOException | RuntimeException e) { JOURNAL.warn("bedrock.json illisible : {}", e.toString()); }
    }
    /** null : c'est fait. */
    private static String poser(String id, String adresse, String nom) {
        if (!id.matches("[a-z0-9_-]{2,24}")) return "Un nom court : lettres minuscules, chiffres, tirets"; if (!Acces.bedrock(adresse)) return "Une adresse « hôte:port » (nethernet-lan://hôte:port pour un monde ouvert au réseau local)";
        Voisins.Voisin la = Voisins.voisin(id); if (id.equals(Univers.id()) || la != null && !LIEUX.containsKey(id)) return "Un univers s'appelle déjà comme ça"; if (LIEUX.size() >= MAX && !LIEUX.containsKey(id)) return "Trop de mondes Bedrock";
        byte[] rien = new byte[32]; new java.security.SecureRandom().nextBytes(rien); var v = new Voisins.Voisin(id, "", rien, null); v.nom = Multivers.propre(nom, id); v.scene = true; v.entree = ENTREE + adresse; v.depuis = System.currentTimeMillis(); v.dims = List.of(new Voisins.Dim(MONDE, v.nom, Set.of(Acces.SIMPLE, Acces.TABLETTE), Poids.INCONNU));
        LIEUX.put(id, new Lieu(adresse, v.nom)); Voisins.placer(v); return null;
    }
    static final String ENTREE = "bedrock:";
    private static void garder() throws IOException { JsonObject o = new JsonObject(); LIEUX.forEach((k, l) -> { JsonObject x = new JsonObject(); x.addProperty("adresse", l.adresse); x.addProperty("nom", l.nom); o.add(k, x); }); Path f = fichier(), t = f.resolveSibling(f.getFileName() + ".neuf"); Files.writeString(t, new GsonBuilder().setPrettyPrinting().create().toJson(o), StandardCharsets.UTF_8); Files.move(t, f, StandardCopyOption.REPLACE_EXISTING); }

    /** /nexus bedrock ajouter ID ADRESSE NOM · retirer ID · liste */
    static LiteralArgumentBuilder<CommandSourceStack> commande() {
        return Commands.literal("bedrock").requires(s -> s.hasPermission(3))
            .then(Commands.literal("ajouter").then(Commands.argument("id", StringArgumentType.word()).then(Commands.argument("adresse", StringArgumentType.string()).then(Commands.argument("nom", StringArgumentType.greedyString()).executes(c -> { String id = StringArgumentType.getString(c, "id"); return dire(c.getSource(), changer(() -> poser(id, StringArgumentType.getString(c, "adresse"), StringArgumentType.getString(c, "nom"))), "Il est dans la tablette : /nexus porte simple " + id + " " + MONDE + " 0 0 0"); })))))
            .then(Commands.literal("retirer").then(Commands.argument("id", StringArgumentType.word()).suggests((c, b) -> SharedSuggestionProvider.suggest(LIEUX.keySet(), b)).executes(c -> { String id = StringArgumentType.getString(c, "id"); return dire(c.getSource(), changer(() -> { if (LIEUX.remove(id) == null) return "Pas de monde Bedrock de ce nom"; Voisins.retirer(id); return null; }), "Retiré"); })))
            .then(Commands.literal("liste").executes(c -> { StringBuilder b = new StringBuilder(LIEUX.isEmpty() ? "Aucun monde Bedrock" : "Mondes Bedrock :"); LIEUX.forEach((k, l) -> b.append("\n").append(k).append(" · ").append(l.nom).append(" · ").append(l.adresse)); c.getSource().sendSuccess(() -> Component.literal(b.toString()), false); return LIEUX.size(); }));
    }
    private static String changer(Supplier<String> r) { String non = r.get(); if (non == null) try { garder(); } catch (IOException e) { return "bedrock.json ne s'écrit pas : " + e.getMessage(); } return non; }
    private static int dire(CommandSourceStack s, String non, String oui) { if (non != null) s.sendFailure(Component.literal(non)); else s.sendSuccess(() -> Component.literal(oui), true); return non == null ? 1 : 0; }
    private Bedrock() {}
}
