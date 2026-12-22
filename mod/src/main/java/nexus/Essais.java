package nexus;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.gametest.framework.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.gametest.*;

/** Les vérifications lancées par `./gradlew runEssais` (serveur sans écran). */
@GameTestHolder("nexus")
@PrefixGameTestTemplate(false)
public class Essais {
    private static final BlockPos P = new BlockPos(2, 1, 2);
    private static CadreBE cadre(GameTestHelper h, BlockPos p, boolean coque, String... ids) {
        h.setBlock(p, Registre.CADRE.get());
        CadreBE b = h.getBlockEntity(p);
        if (coque) b.mettreCoque();
        for (String id : ids) {
            var c = Catalogue.BIONS.get(id); boolean ok = false;
            for (int i = 0; i < 512 && !ok; i++) ok = b.ajouter(new Pose(id, i & 7, i >> 6 & 7, i >> 3 & 7, c.face() ? Direction.UP : Direction.NORTH));
            h.assertTrue(ok, id + " n'entre pas");
        }
        return b;
    }
    private static ServerPlayer joueur(GameTestHelper h) { ServerPlayer j = h.makeMockServerPlayerInLevel(); j.setGameMode(GameType.SURVIVAL); j.getInventory().clearContent(); Vec3 v = h.absoluteVec(Vec3.atBottomCenterOf(P.north())); j.setPos(v.x, v.y, v.z); return j; }
    private static void partir(ServerPlayer j) { j.server.getPlayerList().remove(j); }

    @GameTest(template = "vide") public static void soixante_quatre_bions_de_32(GameTestHelper h) {
        CadreBE b = cadre(h, P, true);
        for (int i = 0; i < 64; i++) h.assertTrue(b.ajouter(new Pose("bion_interface", (i & 3) * 2, (i >> 2 & 3) * 2, (i >> 4) * 2, Direction.NORTH)), "bion " + i);
        h.assertFalse(b.ajouter(new Pose("bion_interface", 1, 1, 1, Direction.NORTH)), "un 65e est entré");
        h.assertTrue(b.tout().size() == 65, "butin");
        var r = h.getLevel().registryAccess(); CadreBE c = new CadreBE(h.absolutePos(P), b.getBlockState()); c.loadWithComponents(b.saveWithoutMetadata(r), r);
        h.assertTrue(c.poses().equals(b.poses()) && c.coque(), "sauvegarde"); h.succeed();
    }
    @GameTest(template = "vide") public static void ne_depasse_pas(GameTestHelper h) {
        CadreBE b = cadre(h, P, false, "bion_micro");
        h.assertFalse(b.libre(new Pose("bion_micro", 6, 0, 0, Direction.UP)), "dépasse"); h.assertFalse(b.libre(new Pose("bion_micro", 2, 2, 2, Direction.UP)), "chevauche"); h.succeed();
    }
    @GameTest(template = "vide") public static void poser_a_la_main_et_reprendre(GameTestHelper h) {
        h.setBlock(P, Blocks.STONE); ServerPlayer j = joueur(h); ItemStack s = CadreBE.objet("bion_interface"); s.setCount(3); j.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, s);
        BlockPos a = h.absolutePos(P); Vec3 v = Vec3.atLowerCornerOf(a).add(.3, 1, .3);
        var c = new net.minecraft.world.item.context.UseOnContext(j, net.minecraft.world.InteractionHand.MAIN_HAND, new BlockHitResult(v, Direction.UP, a, false));
        var vise = Grille.viser(h.getLevel(), new BlockHitResult(v, Direction.UP, a, false), "bion_interface", j.getDirection().getOpposite());
        s.useOn(c); CadreBE b = h.getBlockEntity(P.above());
        h.assertTrue(b.poses().size() == 1 && b.poses().get(0).equals(vise.pose()), "le bion n'est pas là où le fantôme le montrait"); h.assertTrue(s.getCount() == 2, "objet pas consommé");
        s.useOn(c); h.assertTrue(b.poses().size() == 1 && s.getCount() == 2, "posé sur un autre");
        ItemStack r = b.retirer(b.poses().get(0)); h.assertTrue(r.is(s.getItem()), "pas rendu"); h.assertBlockPresent(Blocks.AIR, P.above()); partir(j); h.succeed();
    }
    @GameTest(template = "vide", timeoutTicks = 100) public static void le_micro_allume_puis_s_eteint(GameTestHelper h) {
        CadreBE b = cadre(h, P, true, "bion_micro", "face_rgb"); CadreBE v = cadre(h, P.east(), true, "face_rgb");
        h.runAfterDelay(5, () -> { h.getLevel().gameEvent(null, GameEvent.BLOCK_PLACE, h.absolutePos(P.south(2))); });
        h.runAfterDelay(8, () -> { h.assertTrue(b.actif() && v.actif(), "sourd, ou le voisin n'a rien reçu"); h.assertBlockProperty(P, CadreBlock.LUMIERE, 15); });
        h.runAfterDelay(70, () -> { h.assertBlockProperty(P, CadreBlock.ACTIF, false); h.assertBlockProperty(P.east(), CadreBlock.LUMIERE, 0); h.succeed(); });
    }
    @GameTest(template = "vide", timeoutTicks = 100) public static void la_radio_porte(GameTestHelper h) {
        CadreBE a = cadre(h, new BlockPos(0, 1, 0), true, "bion_nfc", "bion_radio"), b = cadre(h, new BlockPos(4, 1, 4), true, "bion_radio");
        a.impulsion(40); h.assertTrue(b.actif(), "pas reçu"); h.runAfterDelay(60, () -> { h.assertFalse(a.actif() || b.actif(), "boucle radio"); h.succeed(); });
    }
    @GameTest(template = "vide") public static void l_interface_bascule_le_groupe(GameTestHelper h) {
        CadreBE a = cadre(h, P, true, "bion_interface"), b = cadre(h, P.above(), true); a.basculer(); h.assertTrue(b.actif(), "voisin"); a.basculer(); h.assertFalse(a.actif() || b.actif(), "resté allumé"); h.succeed();
    }
    @GameTest(template = "vide", timeoutTicks = 400, skyAccess = true) public static void le_vaisseau_livre(GameTestHelper h) {
        ServerPlayer j = joueur(h); Banque q = Banque.de(j.server); long avant = q.solde(j.getUUID()); BlockPos ou = h.absolutePos(P);
        h.assertTrue(Magasin.commander(j, Map.of("xiao_s3", 2, "micro", 1), ou.getX(), ou.getZ(), 10) == null, "refusée");
        h.assertTrue(q.solde(j.getUUID()) == avant - 135, "prix"); h.assertTrue(Magasin.commander(j, Map.of("xiao_s3", -5), 0, 0) != null, "négatif accepté"); h.assertTrue(Magasin.commander(j, Map.of("batterie", 64), 0, 0) != null, "à crédit");
        h.succeedWhen(() -> {
            BlockPos c = null; for (int y = 0; y < 5; y++) if (h.getBlockState(P.atY(y)).is(Registre.COLIS.get())) c = P.atY(y);
            h.assertTrue(c != null, "pas de colis"); ColisBE k = h.getBlockEntity(c); h.assertTrue(k.contenu.get("xiao_s3") == 2 && k.contenu.get("micro") == 1, "contenu"); h.assertTrue(q.commandes.stream().noneMatch(x -> x.a().equals(j.getUUID())), "commande pas rayée");
            h.getBlockState(c).useWithoutItem(h.getLevel(), j, new BlockHitResult(Vec3.atCenterOf(h.absolutePos(c)), Direction.UP, h.absolutePos(c), false));
            h.assertTrue(j.getInventory().countItem(CadreBE.objet("xiao_s3").getItem()) == 2, "pas reçu"); h.assertBlockPresent(Blocks.AIR, c); partir(j);
        });
    }
    @GameTest(template = "vide") public static void l_etal_vend(GameTestHelper h) {
        ServerPlayer j = joueur(h); Banque q = Banque.de(j.server); UUID vendeur = UUID.randomUUID();
        h.setBlock(P, Registre.ETAL.get()); EtalBE e = h.getBlockEntity(P); e.a = vendeur; e.article = CadreBE.objet("bion_micro"); e.stock = 3; e.prix = 100; long a = q.solde(j.getUUID()), b = q.solde(vendeur);
        h.assertTrue(EtalBlock.acheter(j, e, 2, 100) == null, "refusé"); h.assertTrue(q.solde(j.getUUID()) == a - 200 && q.solde(vendeur) == b + 200 && e.stock == 1, "compte faux");
        h.assertTrue(EtalBlock.acheter(j, e, 2, 100) != null, "stock négatif"); h.assertTrue(EtalBlock.acheter(j, e, 1, 1) != null, "prix du client cru"); h.assertTrue(j.getInventory().countItem(CadreBE.objet("bion_micro").getItem()) == 2, "objets"); partir(j); h.succeed();
    }
    @GameTest(template = "vide") public static void vendre_au_magasin(GameTestHelper h) {
        ServerPlayer j = joueur(h); Banque q = Banque.de(j.server); long a = q.solde(j.getUUID()); for (int i = 0; i < 2; i++) j.getInventory().add(new ItemStack(Items.DIAMOND, 64));
        Magasin.vendre(j, "diamond"); h.assertTrue(q.solde(j.getUUID()) == a + 1000 && j.getInventory().countItem(Items.DIAMOND) == 103, "plafond du jour : " + (q.solde(j.getUUID()) - a)); h.assertTrue(Magasin.vendre(j, "diamond") != null, "plafond dépassé"); h.assertTrue(Magasin.vendre(j, "dirt") != null, "terre rachetée"); partir(j); h.succeed();
    }
    @GameTest(template = "vide", timeoutTicks = 200) public static void le_cubion_roule(GameTestHelper h) {
        for (int x = 0; x < 5; x++) h.setBlock(new BlockPos(x, 2, 2), Registre.TUYAU.get());
        CubionTuyau c = new CubionTuyau(Registre.CUBION_TUYAU.get(), h.getLevel()); c.poserSur(h.absolutePos(new BlockPos(0, 2, 2))); h.getLevel().addFreshEntity(c);
        double x0 = c.getX(), z0 = c.getZ(); double[] vu = new double[1]; h.onEachTick(() -> vu[0] = Math.max(vu[0], Math.abs(c.getX() - x0) + Math.abs(c.getZ() - z0)));
        h.runAfterDelay(150, () -> { h.assertTrue(c.isAlive() && vu[0] > 3.5 && vu[0] < 4.1, "parcouru " + vu[0]); c.discard(); h.succeed(); });
    }
    @GameTest(template = "vide") public static void mille_bions_dorment(GameTestHelper h) {
        for (int i = 0; i < 25; i++) cadre(h, new BlockPos(i % 5, 1, i / 5), true, "bion_interface", "bion_interface", "bion_interface", "bion_gyro");
        long t = System.nanoTime(); CadreBE b = h.getBlockEntity(P); for (int i = 0; i < 100; i++) { b.basculer(); }
        double ms = (System.nanoTime() - t) / 1e8; System.out.println("[nexus] basculer un groupe de 25 cubions : " + ms + " ms"); h.assertTrue(ms < 10, ms + " ms"); h.succeed();
    }
}
