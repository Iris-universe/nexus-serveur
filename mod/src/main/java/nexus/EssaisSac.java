package nexus;

import java.util.*;
import net.minecraft.gametest.framework.*;
import net.minecraft.nbt.*;
import net.minecraft.world.item.*;
import net.neoforged.neoforge.gametest.*;

/** Chaque univers garde son inventaire : ce qui ne passe pas, et l'ancien sac commun repris une fois. */
@GameTestHolder("nexus")
@PrefixGameTestTemplate(false)
public class EssaisSac {
    private static CompoundTag o(String id, int n, String composants) { CompoundTag c = new CompoundTag(); c.putString("id", "minecraft:" + id); c.putInt("count", n); if (!composants.isEmpty()) try { c.put("components", TagParser.parseTag(composants)); } catch (com.mojang.brigadier.exceptions.CommandSyntaxException e) { throw new IllegalStateException(e); } return c; }
    private static CompoundTag sac(CompoundTag... l) { CompoundTag d = new CompoundTag(); ListTag i = new ListTag(); for (int k = 0; k < l.length; k++) { l[k].putByte("Slot", (byte) k); i.add(l[k]); } d.put("Inventory", i); d.put("EnderItems", new ListTag()); return d; }
    private static int n(CompoundTag d, String id) { return Sac.compter(d).getOrDefault(Sac.cle(o(id, 1, "")), 0); }
    private static Map<Long, Integer> avec(CompoundTag d, String id, int n) { return Sac.plus(Sac.compter(d), Map.of(Sac.cle(o(id, 1, "")), n), 1); }

    @GameTest(template = "vide") public static void le_sac_s_ajuste_au_plus_juste(GameTestHelper h) {
        String BOITE = "{\"minecraft:container\":[{slot:0,item:{id:\"minecraft:diamond\",count:5}},{slot:3,item:{id:\"minecraft:apple\",count:2}}]}";
        CompoundTag d = sac(o("dirt", 40, ""), o("shulker_box", 1, BOITE)); h.assertTrue(n(d, "diamond") == 5 && n(d, "shulker_box") == 1, "une boîte compte ce qu'elle contient");
        Sac.ajuster(d, avec(d, "diamond", -3), new CompoundTag()); h.assertTrue(n(d, "diamond") == 2 && n(d, "apple") == 2 && n(d, "dirt") == 40, "repris dans la boîte : " + d);
        Sac.ajuster(d, avec(d, "shulker_box", -1), new CompoundTag()); h.assertTrue(n(d, "shulker_box") == 0 && n(d, "diamond") == 2 && n(d, "apple") == 2, "la boîte reprise laisse son contenu : " + d);
        CompoundTag vide = sac(), plein = sac(o("shulker_box", 1, BOITE)); Map<Long, Integer> c = new HashMap<>(Sac.compter(plein)); c.merge(Sac.cle(o("diamond", 1, "")), -4, Integer::sum); Sac.ajuster(vide, c, plein); h.assertTrue(Sac.compter(vide).equals(c), "une boîte rendue avec ce qui lui reste : " + vide);
        // deux épées : celle qui revient est celle qu'on n'a pas, usure et sorts compris
        CompoundTag une = sac(o("iron_sword", 1, "{\"minecraft:damage\":7}")), deux = sac(o("iron_sword", 1, "{\"minecraft:damage\":7}"), o("iron_sword", 1, "{\"minecraft:damage\":90,\"minecraft:custom_name\":'\"Lame\"'}")); Sac.ajuster(une, avec(une, "iron_sword", 1), deux); h.assertTrue(une.toString().contains("Lame") && n(une, "iron_sword") == 2, "pas la bonne épée : " + une);
        Sac.ajuster(une, avec(une, "iron_sword", -1), sac(o("iron_sword", 1, "{\"minecraft:damage\":7}"))); h.assertTrue(!une.toString().contains("Lame") && n(une, "iron_sword") == 1, "la mauvaise épée est partie : " + une);
        for (int l : new int[]{0, 1, 16, 17, 31, 32, 100}) for (float p : new float[]{0, .5f}) { int x = Sac.points(l, p); CompoundTag e = sac(); Sac.points(e, x); h.assertTrue(e.getInt("XpLevel") == l && Sac.points(l, e.getFloat("XpP")) == x, "expérience : niveau " + l + " → " + e); }
        h.succeed();
    }

    @GameTest(template = "vide") public static void un_billet_ne_se_falsifie_pas(GameTestHelper h) throws Exception {
        UUID u = UUID.randomUUID(); CompoundTag t = new CompoundTag(); t.putUUID("joueur", u); t.putLong("heure", System.currentTimeMillis()); byte[] b = Passager.signer(t); h.assertTrue(Passager.lire(b, u) != null && Passager.lire(b, u).getString("par").equals(Origine.publique()), "le vrai est refusé");
        byte[] f = b.clone(); f[b.length - 9] ^= 1; h.assertTrue(Passager.lire(f, u) == null && Passager.lire(b, UUID.randomUUID()) == null && Passager.lire(new byte[0], u) == null && Passager.lire(new byte[200], u) == null, "retouché, à un autre, ou n'importe quoi"); t.putLong("heure", System.currentTimeMillis() - 130_000); h.assertTrue(Passager.lire(Passager.signer(t), u) == null, "un vieux billet"); h.succeed();
    }

    /** La part d'ici se lit ici, celles des autres dans la version la plus récente. */
    @GameTest(template = "vide") public static void l_ancien_compte_se_refait_une_derniere_fois(GameTestHelper h) {
        String A = "a".repeat(64), B = "b".repeat(64); long k = Sac.cle(o("diamond", 1, "")); CompoundTag note = new CompoundTag(); note.put("parts", Sac.parts(Map.of(B, new Sac.Part(5, "b", Map.of(k, 4))))); CompoundTag d = sac(o("diamond", 10, ""));
        h.assertTrue(Sac.somme(d, note, Map.of(), A).equals(Map.of(k, 10)), "sans le jeu : ce qu'il a ici"); h.assertTrue(Sac.somme(d, note, Map.of(B, new Sac.Part(9, "b", Map.of(k, 1)), A, new Sac.Part(9, "a", Map.of(k, 99))), A).equals(Map.of(k, 7)), "3 laissés chez b depuis"); h.assertTrue(Sac.somme(d, note, Map.of(B, new Sac.Part(3, "b", Map.of(k, 64))), A).equals(Map.of(k, 10)), "une vieille version ne compte pas");
        note.put("dette", Sac.nombres(Map.of(k, 2))); h.assertTrue(Sac.somme(d, note, Map.of(), A).equals(Map.of(k, 8)), "une dette se reprend"); h.succeed();
    }

    /** Ce qui passe une porte vers un autre univers. */
    @GameTest(template = "vide") public static void seule_une_bete_sans_rien_passe(GameTestHelper h) {
        var l = h.getLevel(); java.util.function.BiFunction<String, String, Boolean> libre = (id, nbt) -> { try { CompoundTag t = TagParser.parseTag(nbt); t.putString("id", "minecraft:" + id); return Voyage.libre(net.minecraft.world.entity.EntityType.loadEntityRecursive(t, l, x -> { x.setPos(h.absoluteVec(new net.minecraft.world.phys.Vec3(1, 1, 1))); return x; })); } catch (com.mojang.brigadier.exceptions.CommandSyntaxException e) { throw new IllegalStateException(e); } };
        for (String[] x : new String[][]{{"sheep", "{Color:6b}"}, {"zombie", "{}"}, {"horse", "{Tame:1b}"}, {"villager", "{}"}}) h.assertTrue(libre.apply(x[0], x[1]), x[0] + " nu ne passe pas");
        String E = "{id:\"minecraft:diamond\",count:1}"; for (String[] x : new String[][]{{"item", "{Item:" + E + "}"}, {"zombie", "{HandItems:[" + E + ",{}]}"}, {"horse", "{Tame:1b,SaddleItem:{id:\"minecraft:saddle\",count:1}}"}, {"pig", "{Saddle:1b}"}, {"donkey", "{Tame:1b,ChestedHorse:1b,Items:[{Slot:0b,id:\"minecraft:diamond\",count:3}]}"}, {"villager", "{Inventory:[" + E + "]}"}, {"allay", "{HandItems:[" + E + ",{}]}"},
            {"enderman", "{carriedBlockState:{Name:\"minecraft:diamond_block\"}}"}, {"chicken", "{Passengers:[{id:\"minecraft:zombie\"}]}"}, {"chest_minecart", "{}"}, {"boat", "{}"}, {"experience_orb", "{Value:50s}"}, {"item_frame", "{Facing:2b}"}, {"armor_stand", "{}"}, {"falling_block", "{}"}}) h.assertFalse(libre.apply(x[0], x[1]), x[0] + " " + x[1] + " passe");
        h.succeed();
    }

    /** Ce qu'il tient à la souris en passant une porte reste à lui. */
    @GameTest(template = "vide") public static void rien_ne_reste_au_bout_de_la_souris(GameTestHelper h) {
        var j = h.makeMockServerPlayerInLevel(); j.getInventory().add(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIAMOND, 2)); j.inventoryMenu.setCarried(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIAMOND, 4)); j.inventoryMenu.getSlot(2).set(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIAMOND, 1));
        Passager.ranger(j); h.assertTrue(j.getInventory().countItem(net.minecraft.world.item.Items.DIAMOND) == 7 && j.inventoryMenu.getCarried().isEmpty() && j.inventoryMenu.getSlot(2).getItem().isEmpty(), "sept diamants, tous rangés"); h.getLevel().getServer().getPlayerList().remove(j); h.succeed();
    }
}
