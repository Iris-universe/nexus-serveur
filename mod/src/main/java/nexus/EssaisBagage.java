package nexus;

import com.google.gson.*;
import java.util.*;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.*;
import net.neoforged.neoforge.gametest.*;

/** Le bagage : ce qui y entre, ce qui n'y entre jamais, et qu'il ne serve qu'une fois, à un seul. */
@GameTestHolder("nexus")
@PrefixGameTestTemplate(false)
public class EssaisBagage {
    private static Echanges.Reglage reglage(String s) { return Echanges.lire(JsonParser.parseString(s).getAsJsonObject(), Echanges.de("personne")); }
    private static ServerPlayer joueur(GameTestHelper h) { ServerPlayer j = h.makeMockServerPlayerInLevel(); j.getInventory().clearContent(); return j; }
    private static JsonObject chose(JsonObject s, String id) { for (JsonElement e : s.getAsJsonArray(Bagage.OBJETS)) if (e.getAsJsonObject().get("id").getAsString().equals(id)) return e.getAsJsonObject(); return null; }

    @GameTest(template = "vide") public static void un_objet_se_lit_sans_connaitre_minecraft(GameTestHelper h) {
        ServerPlayer j = joueur(h); var I = j.getInventory(); I.add(new ItemStack(Items.IRON_ORE, 40)); I.add(new ItemStack(Items.IRON_ORE, 40)); I.add(new ItemStack(Items.DIAMOND, 3)); I.add(new ItemStack(Items.BREAD, 2)); j.setExperienceLevels(7); var tout = reglage("{\"donner\":[\"nexus:objets\",\"nexus:apparence\",\"nexus:score\"]}"); JsonObject s = Bagage.sujets(j, tout), fer = chose(s, "minecraft:iron_ore");
        h.assertTrue(fer != null && fer.get("nombre").getAsInt() == 80 && fer.get("mots").toString().contains("\"minerai\"") && fer.get("mots").toString().contains("\"fer\"") && !fer.get("nom").getAsString().isEmpty() && fer.get("couleur").getAsString().matches("#[0-9a-f]{6}"), "" + fer); h.assertTrue(chose(s, "minecraft:diamond").get("mots").toString().contains("diamant") && chose(s, "minecraft:bread").get("mots").toString().contains("nourriture"), "" + s); h.assertTrue(s.getAsJsonArray(Bagage.SCORE).get(0).getAsJsonObject().get("valeur").getAsInt() == 7, "" + s);
        h.assertTrue(I.countItem(Items.IRON_ORE) == 80, "l'original n'a pas bougé"); h.assertTrue(Bagage.sujets(j, reglage("{}")).isEmpty(), "sans réglage, rien"); s = Bagage.sujets(j, reglage("{\"donner\":[\"nexus:objets\"],\"objets\":[\"#c:ores\",\"minecraft:bread\"]}")); h.assertTrue(s.size() == 1 && s.getAsJsonArray(Bagage.OBJETS).size() == 2 && chose(s, "minecraft:diamond") == null, "seulement ce que l'hôte a choisi : " + s); h.getLevel().getServer().getPlayerList().remove(j); h.succeed();
    }

    /** Ni compte, ni nom, ni place, ni ce que le joueur écrit. */
    @GameTest(template = "vide") public static void rien_de_prive(GameTestHelper h) {
        ServerPlayer j = joueur(h); j.setPos(12345.678, 77, -54321.25); ItemStack e = new ItemStack(Items.DIAMOND_SWORD); e.set(DataComponents.CUSTOM_NAME, Component.literal("SecretDeLea")); j.getInventory().add(e); ItemStack t = new ItemStack(Items.PLAYER_HEAD); t.set(DataComponents.PROFILE, new net.minecraft.world.item.component.ResolvableProfile(j.getGameProfile())); j.getInventory().add(t); ItemStack w = new ItemStack(Items.WRITABLE_BOOK); w.set(DataComponents.WRITABLE_BOOK_CONTENT, new net.minecraft.world.item.component.WritableBookContent(List.of(net.minecraft.server.network.Filterable.passThrough("MonAdresse")))); j.getInventory().add(w); ItemStack b = new ItemStack(Items.COMPASS); b.set(DataComponents.LODESTONE_TRACKER, new net.minecraft.world.item.component.LodestoneTracker(Optional.of(net.minecraft.core.GlobalPos.of(h.getLevel().dimension(), new net.minecraft.core.BlockPos(98765, 1, 2))), false)); j.getInventory().add(b);
        String s = Bagage.sujets(j, reglage("{\"donner\":[\"nexus:objets\",\"nexus:apparence\",\"nexus:score\"]}")).toString(); for (String x : List.of(j.getUUID().toString(), j.getUUID().toString().replace("-", ""), j.getScoreboardName(), "SecretDeLea", "MonAdresse", "12345", "54321", "98765", "127.0.0.1")) h.assertFalse(s.toLowerCase().contains(x.toLowerCase()), x + " est dans le bagage : " + s); h.assertTrue(s.contains("player_head") && s.contains("compass"), "les objets, eux, y sont"); h.getLevel().getServer().getPlayerList().remove(j); h.succeed();
    }

    @GameTest(template = "vide") public static void il_ne_sert_qu_a_ce_passage(GameTestHelper h) {
        String moi = Origine.publique(), p = Bagage.nombre(); long t = System.currentTimeMillis(); JsonObject s = JsonParser.parseString("{\"mon_univers:truc\":{\"a\":[1,2,3]}}").getAsJsonObject(); byte[] b = Bagage.ecrire(moi, p, "abc", s, t); Bagage.Lu l = Bagage.lire(b, p); h.assertTrue(l != null && l.cle().equals(moi) && l.sujets().equals(s) && l.retour().equals("abc"), "le vrai se lit, et on voit qui l'a signé");
        h.assertTrue(Bagage.lire(b, Bagage.nombre()) == null, "un autre passage"); h.assertTrue(Bagage.lire(Bagage.ecrire("f".repeat(64), p, "", s, t), p) == null, "pour un autre univers"); h.assertTrue(Bagage.lire(Bagage.ecrire(moi, p, "", s, t - 130_000), p) == null, "trop vieux"); byte[] f = b.clone(); f[f.length - 20] ^= 1; h.assertTrue(Bagage.lire(f, p) == null && Bagage.lire(new byte[0], p) == null && Bagage.lire(new byte[300], p) == null, "retouché, ou n'importe quoi"); h.assertTrue(Bagage.neuf(p) && !Bagage.neuf(p), "une seule fois");
        h.assertTrue(Bagage.lire(Bagage.ecrire(moi, p, "", JsonParser.parseString("{\"Pas Bon\":1}").getAsJsonObject(), t), p) == null, "un sujet mal nommé"); JsonElement x = new JsonPrimitive(1); for (int i = 0; i < 9; i++) { JsonArray a = new JsonArray(); a.add(x); x = a; } h.assertFalse(Bagage.borne(x, 0, new int[1]), "trop d'étages"); h.assertFalse(Bagage.borne(new JsonPrimitive("a".repeat(201)), 0, new int[1]), "un texte trop long"); h.succeed();
    }

    @GameTest(template = "vide") public static void un_univers_dit_ses_propres_sujets(GameTestHelper h) {
        ServerPlayer j = joueur(h); h.assertTrue(Bagage.mettre(j, "atelier:rang", "{\"nom\":\"apprenti\"}") == null && Bagage.mettre(j, "nexus:score", "1") != null && Bagage.mettre(j, "atelier:rang2", "{") != null && Bagage.mettre(j, "atelier:gros", "\"" + "a".repeat(5000) + "\"") != null, "ce qui se dit ou non"); h.assertTrue(Bagage.sujets(j, reglage("{\"donner\":[\"atelier:rang\"]}")).toString().equals("{\"atelier:rang\":{\"nom\":\"apprenti\"}}") && Bagage.sujets(j, reglage("{\"donner\":[\"nexus:score\"]}")).size() == 1, "donné seulement si l'hôte l'a mis dans « donner »"); Bagage.mettre(j, "atelier:rang", "null"); h.assertTrue(Bagage.sujets(j, reglage("{\"donner\":[\"atelier:rang\"]}")).isEmpty(), "effacé");
        // trop lourd : il s'allège, il ne casse pas
        for (int i = 0; i < 12; i++) Bagage.mettre(j, "atelier:t" + i, "[" + "\"%s\",".formatted("b".repeat(180)).repeat(20) + "1]"); StringBuilder q = new StringBuilder("{\"donner\":["); for (int i = 0; i < 12; i++) q.append("\"atelier:t").append(i).append("\","); JsonObject s = Bagage.sujets(j, reglage(q + "\"nexus:objets\"]}")); h.assertTrue(!s.isEmpty() && Bagage.ecrire(Origine.publique(), "p", "", s, 0).length <= Bagage.MAX + 64, "taille " + s.toString().length()); h.getLevel().getServer().getPlayerList().remove(j); h.succeed();
    }
}
