package nexus;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.*;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.Filterable;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.*;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.*;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.*;

/** Les données sans contact : portées, murs, canaux, faces appairées, mémoires, clés. Chaque essai a son canal : le monde d'essai est commun. */
@GameTestHolder("nexus")
@PrefixGameTestTemplate(false)
public class EssaisLiaison {
    private static final int NORD = Rot.de(Direction.NORTH); private static final BlockPos A = new BlockPos(1, 1, 1), B = new BlockPos(3, 1, 1), C = new BlockPos(1, 1, 3);
    private static Pose p(String id, int x, int y, int z) { return new Pose("essai:" + id, x, y, z, NORD); }
    private static CustomData r(String snbt) { try { CompoundTag t = new CompoundTag(); t.put("r", TagParser.parseTag(snbt)); return CustomData.of(t); } catch (Exception e) { throw new IllegalStateException(e); } }
    private static CadreBE bloc(GameTestHelper h, BlockPos p) { if (!(h.getBlockState(p).getBlock() instanceof CadreBlock)) h.setBlock(p, Registre.CADRE.get()); return h.getBlockEntity(p); }
    private static Posee met(GameTestHelper h, BlockPos p, Pose q, String reglage) { CadreBE b = bloc(h, p); h.assertTrue(b.ajouter(q, r(reglage)), "ne se pose pas : " + q); return b.trouver(q); }
    /** Une radio et sa batterie. */
    private static Posee radio(GameTestHelper h, BlockPos p, String id, int canal) { met(h, p, p("batterie", 24, 0, 30), "{J:400000}"); return met(h, p, p(id, 30, 0, 30), "{canal:" + canal + "}"); }
    private static Liaison.Poste poste(GameTestHelper h, BlockPos p, Posee x) { return new Liaison.Poste(h.absolutePos(p), x.pose, Liaison.canal(x.reglage), x.reglage.getString("paire")); }
    private static ServerPlayer joueur(GameTestHelper h, Vec3 ou) { ServerPlayer j = h.makeMockServerPlayerInLevel(); j.setGameMode(GameType.SURVIVAL); j.getInventory().clearContent(); Vec3 v = h.absoluteVec(ou); j.setPos(v.x, v.y, v.z); return j; }
    private static ItemStack livre(String titre, int lettres) { ItemStack s = new ItemStack(Items.WRITTEN_BOOK); List<Filterable<Component>> l = new ArrayList<>(); for (int n = lettres; n > 0; n -= 500) l.add(Filterable.passThrough(Component.literal("a".repeat(Math.min(n, 500))))); s.set(DataComponents.WRITTEN_BOOK_CONTENT, new WrittenBookContent(Filterable.passThrough(titre), "essai", 0, l, true)); return s; }
    private static CadreBE be(GameTestHelper h, BlockPos p) { return h.getBlockEntity(p); }

    @GameTest(template = "vide", timeoutTicks = 100) public static void deux_bluetooth_se_repetent_un_signal(GameTestHelper h) {
        Posee a = radio(h, A, "bluetooth", 11), b = radio(h, B, "bluetooth", 11), autre = radio(h, C, "bluetooth", 12);
        h.startSequence().thenExecuteAfter(5, () -> be(h, A).impulsion(a, 20)).thenExecuteAfter(6, () -> { h.assertTrue(b.on, "le signal n'arrive pas"); h.assertFalse(autre.on, "un autre canal l'entend"); })
        .thenExecuteAfter(40, () -> { h.assertFalse(a.on || b.on, "le signal tourne en rond"); be(h, A).basculerVers(a, true); }).thenExecuteAfter(6, () -> { h.assertTrue(b.bascule && b.on, "un état tenu ne passe pas"); be(h, B).basculerVers(b, false); })
        .thenExecuteAfter(6, () -> { h.assertFalse(a.bascule || b.bascule, "il ne revient pas"); h.succeed(); });
    }
    @GameTest(template = "vide", timeoutTicks = 100) public static void sans_courant_pas_de_radio(GameTestHelper h) {
        Posee a = radio(h, A, "wifi", 13), b = met(h, B, p("wifi", 30, 0, 30), "{canal:13}");
        h.startSequence().thenExecuteAfter(5, () -> be(h, A).impulsion(a, 20)).thenExecuteAfter(6, () -> { h.assertTrue(a.on, "la sienne"); h.assertFalse(b.on, "sans courant, elle entend"); met(h, B, p("batterie", 24, 0, 30), "{J:400000}"); })
        .thenExecuteAfter(30, () -> be(h, A).impulsion(a, 20)).thenExecuteAfter(6, () -> { h.assertTrue(b.on, "avec une batterie, elle n'entend pas"); h.succeed(); });
    }
    /** Des postes loin au-dessus, là où il n'y a rien : la distance et les murs, sans charger de terrain. */
    @GameTest(template = "vide", timeoutTicks = 100) public static void la_portee_et_les_murs(GameTestHelper h) {
        String[] id = {"bluetooth", "wifi", "lora"}; Posee[] x = new Posee[3]; for (int i = 0; i < 3; i++) x[i] = radio(h, new BlockPos[]{A, B, C}[i], id[i], 14 + i); var tous = Liaison.Postes.de(h.getLevel()).tous;
        h.startSequence().thenExecuteAfter(5, () -> {
            h.assertTrue(bits(h, tous, A, x[0], 3) == 1_300_000, "Bluetooth tout près : " + bits(h, tous, A, x[0], 3)); long loin = bits(h, tous, A, x[0], 20); h.assertTrue(loin > 0 && loin < 1_300_000, "Bluetooth à 20 : " + loin); h.assertTrue(bits(h, tous, A, x[0], 31) == 0, "Bluetooth à 31");
            h.assertTrue(bits(h, tous, B, x[1], 50) > 0 && bits(h, tous, B, x[1], 61) == 0, "Wi-Fi : 60 m"); h.assertTrue(bits(h, tous, C, x[2], 150) > 0 && bits(h, tous, C, x[2], 150) < 6000, "LoRa à 150 : " + bits(h, tous, C, x[2], 150));
            for (int y = 2; y < 5; y++) for (BlockPos q : List.of(A, C)) h.setBlock(q.atY(y), Blocks.STONE); h.assertTrue(bits(h, tous, A, x[0], 22) == 0, "trois murs n'arrêtent pas le Bluetooth"); h.assertTrue(bits(h, tous, C, x[2], 151) > 0, "trois murs arrêtent LoRa"); h.succeed(); });
    }
    /** L'aurore lève l'air : deux fois plus loin, et rien de plus une fois partie. */
    @GameTest(template = "vide", timeoutTicks = 100, batch = "aurore") public static void l_aurore_porte_les_ondes(GameTestHelper h) {
        Posee x = radio(h, A, "wifi", 33); var tous = Liaison.Postes.de(h.getLevel()).tous;
        h.startSequence().thenExecuteAfter(5, () -> { h.assertTrue(bits(h, tous, A, x, 90) == 0, "Wi-Fi à 90 sans aurore"); Horizon.essai(h.getLevel(), true); try { h.assertTrue(bits(h, tous, A, x, 90) > 0, "l'aurore ne porte pas"); h.assertTrue(bits(h, tous, A, x, 121) == 0, "elle porte trop loin"); } finally { Horizon.essai(h.getLevel(), false); } h.assertTrue(bits(h, tous, A, x, 90) == 0, "elle reste"); h.succeed(); });
    }
    private static long bits(GameTestHelper h, Map<BlockPos, List<Liaison.Poste>> tous, BlockPos p, Posee x, int haut) {
        BlockPos q = h.absolutePos(p).above(haut); tous.put(q, List.of(new Liaison.Poste(q, x.pose, Liaison.canal(x.reglage), ""))); try { return Liaison.liens(h.getLevel(), poste(h, p, x)).stream().filter(l -> l.vers().pos().equals(q)).mapToLong(Liaison.Lien::bits).findFirst().orElse(0); } finally { tous.remove(q); }
    }
    /** Collées, elles se donnent leur clé ; séparées, ce qui touche l'une commande ce qui touche l'autre, dans les deux sens. */
    @GameTest(template = "vide", timeoutTicks = 200) public static void deux_faces_se_marient_au_contact(GameTestHelper h) {
        Pose f = p("face-sans-fil", 30, 0, 30), g = p("face-sans-fil", 30, 0, 31); met(h, A, f, "{}"); met(h, A, g, "{}"); String k = be(h, A).trouver(f).reglage.getString("paire"); h.assertTrue(!k.isEmpty() && k.equals(be(h, A).trouver(g).reglage.getString("paire")), "pas de clé commune");
        ItemStack s = be(h, A).retirerSeule(be(h, A).trouver(g)); h.assertTrue(k.equals(Paquet.de(s).copyTag().getCompound("r").getString("paire")), "démontée, elle oublie sa clé");
        met(h, A, p("batterie", 29, 0, 26), "{J:400000}"); CadreBE b = bloc(h, B); h.assertTrue(b.ajouter(p("face-sans-fil", 30, 0, 30), Paquet.de(s)), "remise"); met(h, B, p("batterie", 29, 0, 26), "{J:400000}"); Posee y = b.trouver(p("face-sans-fil", 30, 0, 30)), z = met(h, C, p("face-sans-fil", 30, 0, 30), "{}"); met(h, C, p("batterie", 29, 0, 26), "{J:400000}");
        Pose pile = p("batterie", 29, 0, 26);
        h.startSequence().thenExecuteAfter(5, () -> { h.assertTrue(be(h, A).relies(be(h, A).trouver(pile)).size() == 2, "la batterie ne touche pas la face"); be(h, A).impulsion(be(h, A).trouver(pile), 20); })
        .thenExecuteAfter(6, () -> { h.assertTrue(y.on && b.trouver(pile).on, "l'autre face ne suit pas"); h.assertFalse(z.on, "une face d'une autre paire suit"); }).thenExecuteAfter(40, () -> b.impulsion(b.trouver(pile), 20)).thenExecuteAfter(6, () -> { h.assertTrue(be(h, A).trouver(f).on, "pas dans l'autre sens"); h.succeed(); });
    }
    @GameTest(template = "vide", timeoutTicks = 100) public static void deux_faces_vendues_ensemble_se_trouvent(GameTestHelper h) {
        Posee a = met(h, A, p("face-sans-fil", 30, 0, 30), "{paire:\"*\"}"), b = met(h, B, p("face-sans-fil", 30, 0, 30), "{paire:\"*\"}"); h.runAfterDelay(3, () -> { String k = a.reglage.getString("paire"); h.assertTrue(k.length() > 1 && k.equals(b.reglage.getString("paire")), "« " + k + " » et « " + b.reglage.getString("paire") + " »"); h.succeed(); });
    }
    /** Copier un livre, l'envoyer par Wi-Fi, le retrouver entier ; le jeu des autres n'en reçoit pas le contenu ; il survit à la sauvegarde et au démontage. */
    @GameTest(template = "vide", timeoutTicks = 200) public static void un_livre_part_par_le_wifi(GameTestHelper h) {
        Pose m = p("memoire", 34, 0, 30); radio(h, A, "wifi", 21); radio(h, B, "wifi", 21); Posee a = met(h, A, m, "{}"), b = met(h, B, m, "{}"); ServerPlayer j = joueur(h, new Vec3(1.5, 1, 0.5)); ItemStack l = livre("Recettes", 1200); int[] n = {0};
        h.startSequence().thenExecuteAfter(5, () -> {
            h.assertTrue(Liaison.copier(j, be(h, A), a, l) && l.getCount() == 1 && Liaison.fichiers(a).size() == 1, "pas copié"); h.assertFalse(Liaison.copier(j, be(h, A), a, new ItemStack(Items.STICK)), "un bâton n'est pas un document"); Liaison.copier(j, be(h, A), a, l); h.assertTrue(Liaison.fichiers(a).size() == 1, "copié deux fois");
            h.assertFalse(be(h, A).getUpdateTag(h.getLevel().registryAccess()).toString().contains("aaaa"), "le contenu part chez tout le monde"); h.assertTrue(be(h, A).saveWithoutMetadata(h.getLevel().registryAccess()).toString().contains("aaaa"), "le contenu n'est pas gardé");
            var v = Liaison.voir(h.getLevel(), be(h, A), a, true, ""); h.assertTrue(v.vers().size() == 1 && v.vers().get(0).bits() == 20_000_000, "chemins : " + v.vers()); String non = Liaison.envoyer(j, be(h, A), a, 0, 0); h.assertTrue(non.isEmpty(), non); h.assertTrue(Liaison.fichiers(b).isEmpty(), "arrivé avant de partir"); })
        .thenExecuteAfter(20, () -> { h.assertTrue(Liaison.fichiers(b).size() == 1, "pas arrivé"); h.assertTrue(((CompoundTag) Liaison.fichiers(b).get(0)).get("c").equals(((CompoundTag) Liaison.fichiers(a).get(0)).get("c")), "arrivé abîmé"); ItemStack s = be(h, B).retirerSeule(b); h.assertTrue(Paquet.de(s).copyTag().toString().contains("aaaa"), "démontée, elle perd ses fichiers"); h.succeed(); });
    }
    /** 16 Ko de carte par LoRa : près d'une demi-minute, et rien si une des deux radios s'éteint en route. */
    @GameTest(template = "vide", timeoutTicks = 200) public static void lora_est_lent_et_un_chemin_coupe_arrete_tout(GameTestHelper h) {
        h.assertTrue(Liaison.duree(16384, 5470, 60) > 400 && Liaison.duree(16384, 20_000_000, 5) < 10, "durées : " + Liaison.duree(16384, 5470, 60) + " et " + Liaison.duree(16384, 20_000_000, 5));
        Pose m = p("memoire", 34, 0, 30); radio(h, A, "lora", 22); Posee rb = radio(h, B, "lora", 22), a = met(h, A, m, "{}"), b = met(h, B, m, "{}"); ServerPlayer j = joueur(h, new Vec3(1.5, 1, 0.5));
        h.startSequence().thenExecuteAfter(5, () -> { Liaison.copier(j, be(h, A), a, livre("Long", 2000)); String non = Liaison.envoyer(j, be(h, A), a, 0, 0); h.assertTrue(non.isEmpty(), non); }).thenExecuteAfter(20, () -> { float q = Liaison.voir(h.getLevel(), be(h, A), a, false, "").part(); h.assertTrue(q > 0 && q < 1 && Liaison.fichiers(b).isEmpty(), "déjà là : " + q); be(h, B).retirerSeule(rb); })
        .thenExecuteAfter(80, () -> { h.assertTrue(Liaison.fichiers(b).isEmpty(), "arrivé sans radio"); h.assertTrue(Liaison.voir(h.getLevel(), be(h, A), a, false, "").part() < 0, "l'envoi ne finit pas"); h.succeed(); });
    }
    /** La clé tient dans la prise et dans le dock, et ses fichiers se copient par contact. */
    @GameTest(template = "vide", timeoutTicks = 100) public static void une_cle_dans_le_dock(GameTestHelper h) {
        Posee d = met(h, A, p("dock-cles", 28, 0, 30), "{}"), m = met(h, A, p("memoire", 24, 0, 30), "{}"); CadreBE a = be(h, A); var cle = new Pose("essai:cle-usb", 0, 0, 0, NORD).bion(); List<Pose> ou = new ArrayList<>(); for (var l : Montage.places(a.poses(), cle)) ou.add(Montage.monter(cle, l, 0)); h.assertTrue(ou.size() == 4, "places : " + ou.size()); for (Pose q : ou) h.assertTrue(a.ajouter(q), "la clé n'entre pas : " + q);
        ServerPlayer j = joueur(h, new Vec3(1.5, 1, 0.5)); Posee c = a.trouver(ou.get(0)); System.out.println("[nexus] clés au dock : " + ou); h.assertTrue(Liaison.copier(j, a, c, livre("Clé", 100)), "pas copié sur la clé"); var v = Liaison.voir(h.getLevel(), a, c, true, ""); h.assertTrue(v.vers().size() == 4, "la clé voit " + v.vers().size() + " mémoires");
        for (int i = 0; i < 4; i++) { int k = i; h.runAfterDelay(1 + 10 * i, () -> { String non = Liaison.envoyer(j, a, c, 0, k); h.assertTrue(non.isEmpty(), non); }); }
        h.runAfterDelay(50, () -> { h.assertTrue(Liaison.fichiers(m).size() == 1 && ou.stream().allMatch(q -> Liaison.fichiers(a.trouver(q)).size() == 1), "un fichier manque"); h.succeed(); });
    }
    @GameTest(template = "vide", timeoutTicks = 100) public static void une_balise_uwb_dans_la_poche(GameTestHelper h) {
        Posee u = radio(h, A, "uwb", 23); ServerPlayer j = joueur(h, new Vec3(1.5, 1, 3.5)); ItemStack s = new ItemStack(Registre.PIECE.get()); s.set(Registre.ID_PIECE.get(), "essai:uwb"); s.set(Registre.DONNEES.get(), r("{canal:24}")); j.getInventory().add(s.copy());
        h.startSequence().thenExecuteAfter(15, () -> { h.assertFalse(u.on, "un autre canal ouvre"); j.getInventory().clearContent(); ItemStack t = s.copy(); t.set(Registre.DONNEES.get(), r("{canal:23}")); j.getInventory().add(t); }).thenExecuteAfter(14, () -> { h.assertTrue(u.on, "il ne me sent pas"); j.discard(); h.succeed(); });
    }
}
