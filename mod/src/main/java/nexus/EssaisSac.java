package nexus;

import java.util.*;
import net.minecraft.gametest.framework.*;
import net.minecraft.nbt.*;
import net.minecraft.world.item.*;
import net.neoforged.neoforge.gametest.*;

/** Le sac qui suit le joueur : le compte, puis des milliers de vies au hasard entre plusieurs univers et plusieurs machines. */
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

    @GameTest(template = "vide") public static void un_sac_ne_se_falsifie_pas(GameTestHelper h) throws Exception {
        UUID u = UUID.randomUUID(); CompoundTag t = new CompoundTag(); t.putUUID("joueur", u); t.put("donnees", sac(o("diamond", 3, ""))); t.put("defs", new CompoundTag()); Sac.Compte c = new Sac.Compte(); c.dire(t, 5, "ici"); Origine.sceller(t); byte[] b = Sac.ecrire(t);
        Sac s = Sac.lire(b, u); h.assertTrue(s != null && s.parts.size() == 1 && s.par.equals(Origine.publique()), "le vrai est refusé"); h.assertTrue(Sac.lire(b, UUID.randomUUID()) == null, "le sac d'un autre"); byte[] f = b.clone(); f[b.length - 9] ^= 1; h.assertTrue(Sac.lire(f, u) == null, "un sac retouché"); h.assertTrue(Sac.lire(new byte[0], u) == null && Sac.lire(new byte[200], u) == null, "n'importe quoi"); h.succeed();
    }

    // --- le hasard : trois univers, deux machines ----------------------------------------------------------------------------
    private static final String[] CHOSES = {"diamond", "dirt", "apple"};
    private static final class Monde { final String cle; Sac.Compte c = new Sac.Compte(); CompoundTag d = sac(); int[] coffre = {30, 30, 30}; CompoundTag disque; int[] disqueCoffre; Monde(int i) { cle = Integer.toHexString(i + 1).repeat(64).substring(0, 64); sauver(1); }
        void sauver(long t) { disque = new CompoundTag(); disque.put("d", d.copy()); disque.put("n", c.ecrire(Math.max(t, c.t))); disqueCoffre = coffre.clone(); }
        /** La panne : tout revient ensemble à la dernière sauvegarde commune. */ void panne() { d = disque.getCompound("d").copy(); c = Sac.Compte.lire(disque.getCompound("n")); coffre = disqueCoffre.clone(); }
        CompoundTag dit(long t) { CompoundTag s = new CompoundTag(); s.put("donnees", d.copy()); c.t = Math.max(c.t + 1, t); c.moi = new Sac.Part(c.t, cle, c.part(d)); Map<String, Sac.Part> l = new TreeMap<>(c.autres); l.put(cle, c.moi); s.put("parts", Sac.parts(l)); return s; }
        void apprend(CompoundTag s, boolean entree) { Map<Long, Integer> cible = c.fondre(d, Sac.parts(s.getCompound("parts")), cle); if (cible == null) return; CompoundTag la = s.getCompound("donnees").copy(), base = entree ? la : d, autre = entree ? d : la; Sac.ajuster(base, cible, autre); c.devoir(base, cible); d = base; }
        void echanger(Random r) { int i = r.nextInt(3), n = 1 + r.nextInt(9); boolean prend = r.nextBoolean(); int la = prend ? coffre[i] : n(d, CHOSES[i]); n = Math.min(n, la); if (n == 0) return; coffre[i] += prend ? -n : n; Map<Long, Integer> x = avec(d, CHOSES[i], prend ? n : -n); Sac.ajuster(d, x, sac(o(CHOSES[i], n, "")));
            // une dette se reprend dès qu'il en a de nouveau
            Map<Long, Integer> la2 = Sac.compter(d), pris = new HashMap<>(); c.dette.forEach((k, m) -> { int q = Math.min(m, la2.getOrDefault(k, 0)); if (q > 0) pris.put(k, q); }); if (!pris.isEmpty()) { Sac.ajuster(d, Sac.plus(la2, pris, -1), new CompoundTag()); c.dette = Sac.plus(c.dette, pris, -1); } }
    }
    @GameTest(template = "vide", timeoutTicks = 1200) public static void ni_perdu_ni_double_au_hasard(GameTestHelper h) {
        for (int essai = 0; essai < 3000; essai++) {
            Random r = new Random(essai); Monde[] m = {new Monde(0), new Monde(1), new Monde(2)}; CompoundTag[] poche = {null, null}; long t = 10; StringBuilder vie = new StringBuilder();
            for (int etape = 0; etape < 14; etape++) {
                int w = r.nextInt(3), p = r.nextInt(2); Monde x = m[w]; vie.append(" u").append(w).append("m").append(p); if (poche[p] != null) x.apprend(poche[p], true);
                for (Monde y : m) if (y != x && r.nextInt(3) == 0) { vie.append("?").append(y.cle.charAt(0)); x.apprend(y.dit(t += 1), false); } // les autres ne répondent pas toujours
                boolean panne = r.nextInt(4) == 0; for (int k = r.nextInt(5); k >= 0; k--) { x.echanger(r); if (r.nextInt(3) == 0) x.sauver(t += 1); if (r.nextInt(3) > 0) poche[p] = x.dit(t += 1); } // la dernière seconde peut manquer à son jeu
                if (panne) { vie.append("!"); x.panne(); } else { x.sauver(t += 1); if (r.nextInt(4) > 0) poche[p] = x.dit(t += 1); } t += 5;
            }
            for (int tour = 0; tour < 2; tour++) for (Monde x : m) for (Monde y : m) if (x != y) x.apprend(y.dit(t += 1), false);
            for (int i = 0; i < 3; i++) for (Monde x : m) { long k = Sac.cle(o(CHOSES[i], 1, "")); int total = n(x.d, CHOSES[i]) - x.c.dette.getOrDefault(k, 0); for (Monde y : m) total += y.coffre[i]; h.assertTrue(total == 90, "vie " + essai + vie + " : " + total + " " + CHOSES[i] + " au lieu de 90, vu de " + x.cle.charAt(0)); }
        }
        h.succeed();
    }

    /** Un vrai joueur d'essai : ce que son jeu présente entre tout de suite, ce qu'il avait ici reste, et un vieux sac rejoué ne vaut rien. */
    @GameTest(template = "vide", batch = "sac") public static void un_joueur_retrouve_son_sac(GameTestHelper h) {
        var j = h.makeMockServerPlayerInLevel(); j.setGameMode(net.minecraft.world.level.GameType.SURVIVAL); j.getInventory().clearContent(); j.getInventory().add(new ItemStack(Items.APPLE, 4)); j.containerMenu.setCarried(new ItemStack(Items.EMERALD, 2));
        h.startSequence().thenExecuteAfter(25, () -> { var note = j.getPersistentData().getCompound(net.minecraft.world.entity.player.Player.PERSISTED_NBT_TAG); Seuil.avantSauver(j); h.assertTrue(note.getCompound("nexus_sac").contains("parts") && note.getList("nexus_main", Tag.TAG_COMPOUND).size() == 1, "sa sauvegarde ne dit pas tout : " + note); j.server.getPlayerList().remove(j); h.assertTrue(j.getInventory().countItem(Items.EMERALD) == 2, "ce qu'il tenait au curseur est tombé"); }).thenSucceed();
    }
}
