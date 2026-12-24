package nexus;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.gametest.framework.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.*;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.*;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.gametest.*;

/** Ses idées de bions : ce qui apprend, ce qui ferme, ce qui compte, ce qui parle. */
@GameTestHolder("nexus")
@PrefixGameTestTemplate(false)
public class EssaisIdees {
    private static final int NORD = Rot.de(Direction.NORTH); private static final BlockPos P = new BlockPos(2, 1, 2);
    private static Posee poser(GameTestHelper h, BlockPos ou, String id, int x, int y, int z) { if (!(h.getBlockState(ou).getBlock() instanceof CadreBlock)) h.setBlock(ou, Registre.CADRE.get()); CadreBE c = h.getBlockEntity(ou); Pose p = new Pose(id, x, y, z, NORD); h.assertTrue(c.ajouter(p), id + " ne se pose pas"); return c.trouver(p); }
    private static ServerPlayer joueur(GameTestHelper h) { ServerPlayer j = h.makeMockServerPlayerInLevel(); j.setGameMode(GameType.SURVIVAL); j.getInventory().clearContent(); return j; }
    /** Les yeux à deux pas devant cette pièce, et dessus. */
    private static void regarder(GameTestHelper h, ServerPlayer j, Posee x, double loin) { Vec3 v = Capteurs.milieu(h.absolutePos(P), x); j.setPos(v.x, v.y - j.getEyeHeight(), v.z - loin); j.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, v); }
    private static void partir(ServerPlayer j) { j.server.getPlayerList().remove(j); }
    private static ItemStack carte(ServerPlayer j, String id) { ItemStack s = CadreBE.objet("essai:" + id); j.setItemInHand(InteractionHand.MAIN_HAND, s); return s; }
    private static void toucher(GameTestHelper h, ServerPlayer j, Posee x, double u, double v) { AABB a = x.pose.boite(); Commandes.clic(j, h.getBlockEntity(P), x, new Vec3(a.maxX - u * a.getXsize(), a.minY + v * a.getYsize(), a.minZ)); }
    private static void pause(ServerPlayer j) { j.getCooldowns().removeCooldown(Registre.PIECE.get()); }

    @GameTest(template = "vide", batch = "idees1", timeoutTicks = 200) public static void un_lecteur_n_obeit_qu_a_ses_cartes(GameTestHelper h) {
        Posee n = poser(h, P, "bion_nfc", 30, 0, 30); ServerPlayer j = joueur(h); regarder(h, j, n, 1.5); ItemStack a = carte(j, "carte-nfc"); Serrure.utiliser(j, a); h.assertTrue(n.on, "libre, il devait s'allumer");
        h.startSequence().thenExecuteAfter(70, () -> { pause(j); j.setShiftKeyDown(true); regarder(h, j, n, 1.5); Serrure.utiliser(j, a); h.assertFalse(Serrure.libre(n), "pas apprise"); n.presse = 0; ItemStack b = carte(j, "carte-nfc"); pause(j); Serrure.utiliser(j, b); h.assertTrue(n.reglage.getLongArray("cartes").length == 1, "une inconnue s'apprend toute seule"); j.setShiftKeyDown(false); regarder(h, j, n, 1.5); pause(j); Serrure.utiliser(j, b); h.assertFalse(n.on, "une inconnue l'allume");
            pause(j); Serrure.utiliser(j, a); h.assertTrue(n.on, "la sienne ne l'allume pas"); j.setShiftKeyDown(true); regarder(h, j, n, 1.5); pause(j); Serrure.utiliser(j, b); h.assertTrue(n.reglage.getLongArray("cartes").length == 2, "après la maîtresse, elle devait s'apprendre");
            ItemStack pile = CadreBE.objet("essai:carte-nfc").copyWithCount(5); j.setItemInHand(InteractionHand.MAIN_HAND, pile); long x = Serrure.numero(j, pile); h.assertTrue(pile.getCount() == 1 && x == Serrure.numero(j, pile), "une pile partage un numéro"); partir(j); }).thenSucceed();
    }
    @GameTest(template = "vide", batch = "idees1", timeoutTicks = 100) public static void le_cadenas_ferme_puis_s_ouvre(GameTestHelper h) {
        BlockPos C = P.north(); h.setBlock(C, Blocks.CHEST); poser(h, P, "cubion", 28, 0, 2); Posee s = poser(h, P, "essai:cadenas", 30, 3, 0); CadreBE b = h.getBlockEntity(P); h.assertTrue(b.relies(s).size() == 2, "pas clipsé"); BlockPos c = h.absolutePos(C); h.assertTrue(Serrure.ferme(h.getLevel(), c) == s, "le coffre s'ouvre"); ServerPlayer j = joueur(h), k = joueur(h); Serrure.signer(b, j);
        h.assertTrue(Serrure.tient(k, b, s) && Serrure.tient(k, b, b.poses().get(0)) && !Serrure.tient(j, b, s), "qui peut le décrocher"); h.assertTrue(Serrure.garde(k, b, b.poses().get(0)) && !Serrure.garde(j, b, b.poses().get(0)), "un autre pourrait y clipser son bouton"); var e = new net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.RightClickBlock(k, InteractionHand.MAIN_HAND, c, new BlockHitResult(Vec3.atCenterOf(c), Direction.UP, c, false)); net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(e); h.assertTrue(e.isCanceled(), "le clic passe"); b.impulsion(s, 20); h.assertTrue(Serrure.ferme(h.getLevel(), c) == null, "allumé, il reste fermé");
        h.assertTrue(Serrure.laisse(h.getLevel(), c, "essai:carte-nfc") && !Serrure.laisse(h.getLevel(), h.absolutePos(P), "essai:carte-nfc") && !Serrure.laisse(h.getLevel(), c, "essai:lampe"), "la carte en main empêche d'ouvrir");
        h.startSequence().thenExecuteAfter(30, () -> { h.assertTrue(Serrure.ferme(h.getLevel(), c) == s, "il ne se referme pas"); partir(j); partir(k); }).thenSucceed();
    }
    @GameTest(template = "vide", batch = "idees2", timeoutTicks = 200) public static void le_compteur_et_le_buzzer(GameTestHelper h) {
        poser(h, P, "cubion", 28, 0, 28); Posee c = poser(h, P, "essai:bion-compteur", 30, 3, 26); CadreBE b = h.getBlockEntity(P); ServerPlayer j = joueur(h); toucher(h, j, c, .3, .9); h.assertTrue(c.reglage.getInt("val") == 1, "un de plus"); b.impulsion(b.poses().get(0), 10); h.assertTrue(c.reglage.getInt("val") == 2, "un signal compte : " + c.reglage);
        h.assertTrue(Paroles.nombre(2345).equals(List.of("2", "mille", "3", "cent", "45")) && Paroles.nombre(0).equals(List.of("0")) && Paroles.nombre(-7).equals(List.of("moins", "7")) && Paroles.nombre(100).equals(List.of("cent")) && Paroles.nombre(1080).equals(List.of("mille", "80")), "les nombres"); h.assertTrue(Paroles.dire(b, c, List.of("12")) && !Paroles.dire(b, c, List.of("13")), "il se coupe la parole");
        h.startSequence().thenExecuteAfter(20, () -> { toucher(h, j, c, .3, .1); h.assertTrue(c.reglage.getInt("val") == 1, "un de moins"); }).thenExecuteAfter(20, () -> { toucher(h, j, c, .9, .5); h.assertTrue(c.reglage.getInt("val") == 0, "zéro"); }).thenExecuteAfter(30, () -> { h.assertTrue(Paroles.dire(b, c, List.of("13")), "il ne finit jamais"); partir(j); }).thenSucceed();
    }
    @GameTest(template = "vide", batch = "idees2", timeoutTicks = 200) public static void il_reconnait_un_doigt(GameTestHelper h) {
        Posee e = poser(h, P, "essai:bion-empreinte", 30, 3, 26); ServerPlayer a = joueur(h), c = joueur(h); c.setUUID(java.util.UUID.nameUUIDFromBytes("autre".getBytes())); toucher(h, a, e, .5, .5); h.assertFalse(e.on, "apprendre n'ouvre pas"); toucher(h, c, e, .5, .5);
        h.startSequence().thenExecuteAfter(10, () -> { toucher(h, c, e, .5, .5); h.assertFalse(e.on, "un inconnu l'allume"); }).thenExecuteAfter(10, () -> { toucher(h, a, e, .5, .5); h.assertTrue(e.on, "le maître ne l'allume pas"); a.setShiftKeyDown(true); }).thenExecuteAfter(10, () -> toucher(h, a, e, .5, .5)).thenExecuteAfter(10, () -> toucher(h, c, e, .5, .5))
            .thenExecuteAfter(70, () -> { h.assertFalse(e.on, "il reste allumé"); toucher(h, c, e, .5, .5); h.assertTrue(e.on, "l'ajouté ne l'allume pas : " + e.reglage); partir(a); partir(c); }).thenSucceed();
    }
    @GameTest(template = "vide", batch = "idees2", timeoutTicks = 200) public static void il_apprend_puis_refait(GameTestHelper h) {
        poser(h, P, "cubion", 28, 0, 28); Posee c = poser(h, P, "essai:bion-clavier", 28, 2, 26); CadreBE b = h.getBlockEntity(P); Pose dos = null; for (int r = 0; r < 24 && dos == null; r++) { Pose q = new Pose("essai:bion-clavier-pilotable", 31, 3, 36, r); if (q.dir() == Direction.SOUTH && b.libre(q)) dos = q; } h.assertTrue(dos != null && b.ajouter(dos), "derrière"); Posee m = b.trouver(dos); h.assertTrue(b.relies(m).stream().anyMatch(n -> n.p() == c), "pas relié"); ServerPlayer j = joueur(h); Vec3 v = h.absoluteVec(Vec3.atBottomCenterOf(P.north())); j.setPos(v.x, v.y, v.z); toucher(h, j, m, .5, .5); java.util.function.IntConsumer t = k -> Commandes.touches(j, new Reseau.Taper(h.absolutePos(P), c.pose, k)); t.accept(0);
        h.startSequence().thenExecuteAfter(10, () -> { t.accept(1); toucher(h, j, m, .5, .5); int[] s = m.reglage.getIntArray("suite"); h.assertTrue(s.length == 2 && (s[1] >> 8) >= 8, "appris : " + Arrays.toString(s)); c.reglage.remove("mot"); b.impulsion(c, 10); }).thenExecuteAfter(6, () -> h.assertTrue(c.reglage.getString("mot").equals("A"), "la première : " + c.reglage)).thenExecuteAfter(12, () -> { h.assertTrue(c.reglage.getString("mot").equals("AB"), "la suite : " + c.reglage); partir(j); }).thenSucceed();
    }
    @GameTest(template = "vide", batch = "idees3", timeoutTicks = 200) public static void la_telecommande_et_le_regard(GameTestHelper h) {
        Posee o = poser(h, P, "bion_ir", 30, 0, 30); ServerPlayer j = joueur(h); ItemStack s = carte(j, "telecommande"); j.setShiftKeyDown(true); regarder(h, j, o, 1.5); Serrure.utiliser(j, s); j.setShiftKeyDown(false); regarder(h, j, o, 1.8); pause(j); Serrure.utiliser(j, s); h.assertTrue(o.on, "elle ne l'allume pas : " + Paquet.de(s)); pause(j); Serrure.utiliser(j, s); h.assertFalse(o.on, "elle ne l'éteint pas"); for (int x = 0; x < 5; x++) for (int y = 1; y < 4; y++) h.setBlock(new BlockPos(x, y, 1), Blocks.STONE); regarder(h, j, o, 1.8); pause(j); Serrure.utiliser(j, s); h.assertFalse(o.on, "à travers la pierre");
        for (int x = 0; x < 5; x++) for (int y = 1; y < 4; y++) h.setBlock(new BlockPos(x, y, 1), Blocks.AIR); ((CadreBE) h.getBlockEntity(P)).retirer(o); poser(h, P, "cubion", 28, 0, 28); Posee t = poser(h, P, "essai:bion-tactile", 31, 3, 26); poser(h, P, "essai:bion-regard", 36, 3, 31); CadreBE b = h.getBlockEntity(P);
        Pose oeil = b.poses().get(2).pose; boolean la = b.relies(t).size() == 3; if (!la) { b.retirer(b.trouver(oeil)); for (int r = 0; r < 24 && !la; r++) for (int z = 30; z < 33 && !la; z++) { Pose q = new Pose("essai:bion-regard", 36, 3, z, r); if (q.dir() == Direction.EAST && b.ajouter(q)) { la = b.relies(t).size() == 3; if (!la) b.retirer(b.trouver(q)); } } } h.assertTrue(la, "l'œil n'est pas relié");
        j.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY); regarder(h, j, t, 1.9); h.startSequence().thenExecuteAfter(10, () -> { h.assertFalse(t.on, "debout, rien"); j.setShiftKeyDown(true); regarder(h, j, t, 1.9); }).thenExecuteAfter(10, () -> { h.assertTrue(t.on, "accroupi, il devait cliquer"); j.setShiftKeyDown(false); partir(j); }).thenSucceed();
    }
}
