package nexus;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.gametest.framework.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.*;
import net.neoforged.neoforge.gametest.*;

/** Ce qui roule et ce qui marche : jamais une pièce de plus ni de moins, et rien ne marche sans ce qu'il faut. */
@GameTestHolder("nexus")
@PrefixGameTestTemplate(false)
public class EssaisRobot {
    private static final BlockPos A = new BlockPos(2, 2, 2);
    private static Pose p(String id, int x, int y, int z, int r) { return new Pose(id.equals("cubion") || id.startsWith("bion_") ? id : "essai:" + id, x, y, z, r); }
    // des fonctions : une pose calcule ses bornes en naissant, et l'univers n'est pas encore lu quand cette classe l'est
    private static Pose GAUCHE() { return p("roue-motrice", 26, 0, 30, 16); } private static Pose DROITE() { return p("roue-motrice", 36, 0, 30, 20); } private static Pose FOLLE() { return p("roue-folle", 31, 0, 26, 8); } private static Pose CUBION() { return p("cubion", 28, 3, 28, 8); } private static Pose PILE() { return p("pile-18650", 31, 4, 31, 8); } private static Pose OEIL() { return p("bion-distance", 30, 11, 28, 8); } private static Pose CHASSIS() { return p("chassis-robot", 28, 2, 26, 8); }
    private static void plancher(GameTestHelper h, int x0, int x1, int y, int z0, int z1) { for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) h.setBlock(new BlockPos(x, y, z), Blocks.STONE); }
    private static CadreBE poser(GameTestHelper h, BlockPos o, Pose... l) { h.setBlock(o, Registre.CADRE.get()); CadreBE b = h.getBlockEntity(o); for (Pose q : l) { CompoundTag t = new CompoundTag(), r = new CompoundTag(); if (q.id().contains("pile")) { r.putInt("J", 1000); t.put("r", r); } h.assertTrue(b.ajouter(q, CustomData.of(t)), "ne se pose pas : " + q); } return b; }
    private static CadreBE roues(GameTestHelper h, BlockPos o) { plancher(h, 0, 4, 1, 0, 4); return poser(h, o, CHASSIS(), GAUCHE(), DROITE(), FOLLE(), CUBION(), PILE()); }
    private static CadreBE pattes(GameTestHelper h, BlockPos o) { List<Pose> l = new ArrayList<>(List.of(p("cubion", 28, 4, 28, 8), p("pile-18650", 31, 5, 31, 8))); for (int k = 0; k < 4; k++) { l.add(p("patte", 20, 0, 28 + 2 * k, 16)); l.add(p("patte", 36, 0, 28 + 2 * k, 20)); } return poser(h, o, l.toArray(new Pose[0])); }
    private static CadreBE la(GameTestHelper h, BlockPos p) { return h.getLevel().getBlockEntity(h.absolutePos(p)) instanceof CadreBE b ? b : null; }
    /** Où il est, et nulle part ailleurs ; avec tant de pièces. */
    private static void ici(GameTestHelper h, BlockPos p, int n, String mot) { int k = 0; BlockPos ou = null; for (BlockPos q : BlockPos.betweenClosed(0, 1, 0, 4, 4, 4)) if (la(h, q) instanceof CadreBE b) { k += b.poses().size(); ou = q.immutable(); } h.assertTrue(k == n && p.equals(ou), mot + " : " + k + " pièces en " + ou); }
    private static void ordre(CadreBE b, int... l) { for (int i = 0; i < l.length; i += 2) Robot.ordre(b, b.poses().get(0), l[i], l[i + 1]); }
    private static String non(CadreBE b) { return Robot.examiner(Robot.de(b), b, null).non(); }
    private static double joules(CadreBE b) { return Robot.energie((net.minecraft.server.level.ServerLevel) b.getLevel(), b); }

    @GameTest(template = "vide", timeoutTicks = 200) public static void il_roule_tourne_et_revient(GameTestHelper h) {
        CadreBE b = roues(h, A.south()); double[] e = {0}; List<Pose> avant = b.poses().stream().map(x -> x.pose).toList();
        h.startSequence().thenExecuteAfter(4, () -> { e[0] = joules(b); h.assertTrue(non(b).isEmpty(), non(b)); ordre(b, 0, 2); }).thenExecuteAfter(24, () -> { ici(h, A.north(), 6, "deux blocs au nord"); ordre(la(h, A.north()), 1, 1, 0, 1); })
        .thenExecuteAfter(26, () -> { ici(h, A.north().east(), 6, "à droite, puis tout droit"); CadreBE c = la(h, A.north().east()); h.assertTrue(joules(c) < e[0] - 3 && joules(c) > e[0] - 12, "courant : " + e[0] + " → " + joules(c)); ordre(c, 1, 2, 0, 1, 1, 1, 0, -2); })
        .thenExecuteAfter(70, () -> { ici(h, A.south(), 6, "revenu"); h.assertTrue(new HashSet<>(avant).equals(new HashSet<>(la(h, A.south()).poses().stream().map(x -> x.pose).toList())), "ses pièces ont bougé sur lui"); h.succeed(); });
    }
    @GameTest(template = "vide", timeoutTicks = 100) public static void sans_une_piece_il_ne_roule_plus(GameTestHelper h) {
        CadreBE b = roues(h, A.south()); h.startSequence().thenExecuteAfter(3, () -> {
            for (Pose q : List.of(GAUCHE(), FOLLE(), PILE())) { var s = b.trouver(q); CompoundTag t = s.reglage.copy(); b.retirerSeule(s); h.assertFalse(non(b).isEmpty(), "il roule sans " + q.id()); if (q.equals(PILE())) t.putInt("J", 1000); CompoundTag d = new CompoundTag(); d.put("r", t); h.assertTrue(b.ajouter(q, CustomData.of(d)), "remise"); }
            h.assertTrue(b.ajouter(p("structure", 2, 0, 2, 8)), "à côté"); h.assertFalse(non(b).isEmpty(), "il laisse une pièce derrière lui"); b.retirerSeule(b.trouver(p("structure", 2, 0, 2, 8))); }).thenExecuteAfter(2, () -> { h.assertTrue(non(b).isEmpty(), non(b)); b.trouver(PILE()).reglage.remove("J"); var n = Courant.de(h.getLevel()).noeud(Borne.de(b.getBlockPos(), PILE())); Courant.de(h.getLevel()).remplir(h.getLevel(), n, -5000); h.assertTrue(non(b).contains("vide"), "à plat : " + non(b)); h.succeed(); });
    }
    @GameTest(template = "vide", timeoutTicks = 200) public static void il_s_arrete_au_bord_et_devant_quelqu_un(GameTestHelper h) {
        CadreBE b = roues(h, A.south()); h.setBlock(new BlockPos(2, 1, 1), Blocks.AIR); var v = h.spawnWithNoFreeWill(EntityType.COW, new BlockPos(3, 2, 2));
        h.startSequence().thenExecuteAfter(3, () -> ordre(b, 0, 4)).thenExecuteAfter(40, () -> { ici(h, A, 6, "au bord du trou"); h.assertFalse(Robot.de(la(h, A)).ordre(), "il insiste"); ordre(la(h, A), 1, 1, 0, 1); }).thenExecuteAfter(30, () -> { ici(h, A, 6, "une vache devant"); v.discard(); ordre(la(h, A), 0, 1); }).thenExecuteAfter(12, () -> { ici(h, A.east(), 6, "la vache partie"); h.succeed(); });
    }
    @GameTest(template = "vide", timeoutTicks = 200) public static void au_signal_il_contourne_s_il_voit(GameTestHelper h) {
        CadreBE b = roues(h, A.south()); h.setBlock(A.north(2), Blocks.STONE); h.setBlock(new BlockPos(1, 2, 1), Blocks.STONE);
        h.startSequence().thenExecuteAfter(3, () -> b.impulsion(b.poses().get(0), 20)).thenExecuteAfter(40, () -> { ici(h, A.north(), 6, "aveugle, il bute"); CadreBE c = la(h, A.north()); h.assertFalse(Robot.de(c).ordre(), "il pousse le mur"); h.assertTrue(c.ajouter(OEIL()), "l'œil"); }).thenExecuteAfter(4, () -> { CadreBE c = la(h, A.north()); c.impulsion(c.poses().get(0), 20); })
        .thenExecuteAfter(28, () -> { h.assertTrue(la(h, A.north()) == null, "il voit et ne contourne pas"); CadreBE c = null; for (BlockPos q : BlockPos.betweenClosed(0, 2, 0, 4, 2, 4)) if (la(h, q) != null) c = la(h, q); h.assertTrue(c != null && c.poses().size() == 7, "perdu"); c.impulsion(c.poses().get(0), 20); h.assertFalse(Robot.de(c).ordre(), "le deuxième signal ne l'arrête pas"); h.succeed(); });
    }
    @GameTest(template = "vide", timeoutTicks = 200) public static void l_araignee_passe_les_marches(GameTestHelper h) {
        plancher(h, 0, 4, 1, 0, 4); h.setBlock(new BlockPos(2, 2, 2), Blocks.STONE); h.setBlock(new BlockPos(2, 2, 1), Blocks.STONE); h.setBlock(new BlockPos(2, 3, 1), Blocks.STONE); CadreBE b = pattes(h, A.south());
        h.startSequence().thenExecuteAfter(3, () -> { h.assertTrue(non(b).isEmpty(), non(b)); ordre(b, 0, 2); }).thenExecuteAfter(46, () -> { ici(h, new BlockPos(2, 4, 1), 10, "en haut"); ordre(la(h, new BlockPos(2, 4, 1)), 0, -2); }).thenExecuteAfter(46, () -> { ici(h, A.south(), 10, "redescendue"); CadreBE c = la(h, A.south()); for (Pose q : c.poses().stream().map(x -> x.pose).filter(x -> x.id().endsWith("patte") && x.x() < 28).skip(1).toList()) c.retirerSeule(c.trouver(q)); h.assertFalse(non(c).isEmpty(), "elle marche sur cinq pattes, une seule à gauche"); h.succeed(); });
    }
    @GameTest(template = "vide", timeoutTicks = 100) public static void ses_ordres_survivent_a_un_arret(GameTestHelper h) {
        CadreBE b = roues(h, A.south()); h.startSequence().thenExecuteAfter(3, () -> { ordre(b, 0, 3); }).thenExecuteAfter(2, () -> {
            CadreBE c = la(h, A); h.assertTrue(c != null, "pas parti"); for (Posee x : c.poses()) Machines.noter(c, x); CompoundTag t = c.saveWithFullMetadata(h.getLevel().registryAccess()); h.getLevel().removeBlock(c.getBlockPos(), false); h.setBlock(A, Registre.CADRE.get()); CadreBE d = h.getBlockEntity(A); d.loadWithComponents(t, h.getLevel().registryAccess()); d.change();
        }).thenExecuteAfter(34, () -> { ici(h, new BlockPos(2, 2, 0), 6, "il ne finit pas son trajet"); h.succeed(); });
    }
    @GameTest(template = "vide", timeoutTicks = 100) public static void une_manette_et_un_cable(GameTestHelper h) {
        CadreBE b = roues(h, A.south()); h.startSequence().thenExecuteAfter(3, () -> { Robot.manette(Robot.de(b), 1, 0, 30); Robot.manette(Robot.de(b), 0, 0, 0); }).thenExecuteAfter(20, () -> { ici(h, A, 6, "un petit coup, un bloc"); Robot.manette(Robot.de(la(h, A)), 0, -1, 30); }).thenExecuteAfter(3, () -> { Robot.manette(Robot.de(la(h, A)), 0, 0, 0); }).thenExecuteAfter(12, () -> { Robot.manette(Robot.de(la(h, A)), 1, 0, 30); }).thenExecuteAfter(1, () -> Robot.manette(Robot.de(la(h, A.west())), 0, 0, 0)).thenExecuteAfter(12, () -> { ici(h, A.west(), 6, "à gauche"); h.succeed(); });
    }
    @GameTest(template = "vide", timeoutTicks = 100) public static void il_se_recharge_sans_fil_contre_une_batterie(GameTestHelper h) {
        CadreBE b = roues(h, A.south()); poser(h, A.south().west(), p("structure", 0, 0, 0, 8)); CadreBE s = la(h, A.south().west()); CompoundTag t = new CompoundTag(), r = new CompoundTag(); r.putInt("J", 200_000); t.put("r", r); h.assertTrue(s.ajouter(p("batterie", 20, 0, 20, 8), CustomData.of(t)), "batterie"); double[] e = {0};
        h.startSequence().thenExecuteAfter(8, () -> e[0] = joules(b) + joules(s)).thenExecuteAfter(60, () -> { h.assertTrue(joules(b) > 1010, "elle ne se remplit pas : " + joules(b)); h.assertTrue(Math.abs(joules(b) + joules(s) - e[0]) < 2, "de l'énergie est apparue"); h.succeed(); });
    }
    private static Pose BRAS() { return p("bras-robot", 30, 5, 26, 8); }
    @GameTest(template = "vide", timeoutTicks = 200) public static void le_bras_prend_porte_et_pose(GameTestHelper h) {
        CadreBE b = roues(h, A.south()); h.assertTrue(b.ajouter(BRAS()), "le bras"); h.setBlock(A, Blocks.SAND); var item = net.minecraft.world.item.Items.SAND;
        h.startSequence().thenExecuteAfter(4, () -> { h.assertTrue(non(b).isEmpty(), non(b)); h.assertBlockPresent(Blocks.SAND, A); Automate.regler(b, b.trouver(BRAS()), true); ordre(b, 1, 1, 0, 1); })
        .thenExecuteAfter(44, () -> { h.assertBlockNotPresent(Blocks.SAND, A); BlockPos q = A.south().east(); ici(h, q, 7, "parti avec"); CadreBE c = la(h, q); Posee g = c.poses().stream().filter(Bras::est).findFirst().get(); h.assertTrue(g.pose.dir() == Direction.EAST && Automate.soute(g).size() == 1, "il ne tient rien"); Automate.regler(c, g, false); })
        .thenExecuteAfter(16, () -> { h.assertBlockPresent(Blocks.SAND, A.south().east(2)); CadreBE c = la(h, A.south().east()); Posee g = c.poses().stream().filter(Bras::est).findFirst().get(); h.assertTrue(Automate.soute(g).isEmpty(), "il l'a posé et le tient encore"); h.setBlock(A.south().east(2), Blocks.CHEST); h.<net.minecraft.world.level.block.entity.ChestBlockEntity>getBlockEntity(A.south().east(2)).setItem(0, new net.minecraft.world.item.ItemStack(item, 20)); Automate.regler(c, g, true); })
        .thenExecuteAfter(16, () -> { CadreBE c = la(h, A.south().east()); Posee g = c.poses().stream().filter(Bras::est).findFirst().get(); var k = h.<net.minecraft.world.level.block.entity.ChestBlockEntity>getBlockEntity(A.south().east(2)); h.assertTrue(k.countItem(item) == 4 && Automate.soute(g).get(0).getCount() == 16, "dans le coffre : " + k.countItem(item)); Automate.regler(c, g, false); })
        .thenExecuteAfter(16, () -> { h.assertTrue(h.<net.minecraft.world.level.block.entity.ChestBlockEntity>getBlockEntity(A.south().east(2)).countItem(item) == 20, "rendu"); h.setBlock(A.south().east(2), Blocks.IRON_BLOCK); CadreBE c = la(h, A.south().east()); Automate.regler(c, c.poses().stream().filter(Bras::est).findFirst().get(), true); })
        .thenExecuteAfter(16, () -> { h.assertBlockPresent(Blocks.IRON_BLOCK, A.south().east(2)); h.succeed(); });
    }
    /** Une porte ouverte devant lui : il continue de l'autre côté, avec toutes ses pièces et le reste de ses ordres. */
    @GameTest(template = "vide", timeoutTicks = 100) public static void il_passe_une_porte(GameTestHelper h) {
        CadreBE b = roues(h, A.south()); var l = h.getLevel(); double e = joules(b); h.startSequence().thenExecuteAfter(3, () -> {
            Porte p = Porte.portail(l, h.absoluteVec(net.minecraft.world.phys.Vec3.atBottomCenterOf(A)), 0, Adresse.ici(l, h.absoluteVec(net.minecraft.world.phys.Vec3.atBottomCenterOf(new BlockPos(0, 2, 2)))), UUID.randomUUID(), null, true, 0, 3, 3); h.assertTrue(p != null, "pas de porte");
            ordre(b, 0, 1, 1, 1); Robot.tour(l); p.discard(); ici(h, new BlockPos(0, 2, 1), 6, "de l'autre côté"); }).thenExecuteAfter(30, () -> { ici(h, new BlockPos(0, 2, 1), 6, "et il y reste"); CadreBE c = la(h, new BlockPos(0, 2, 1)); h.assertTrue(Math.abs(joules(c) - e) < 12, "courant : " + e + " → " + joules(c)); h.assertTrue(c.poses().stream().anyMatch(x -> x.pose.id().endsWith("folle") && x.pose.x() > 32), "il n'a pas tourné après la porte"); h.succeed(); });
    }
    /** Sa puce le conduit : un appui, deux blocs, un quart de tour ; arrivé, elle fait autre chose. */
    @GameTest(template = "vide", timeoutTicks = 200) public static void une_puce_le_conduit(GameTestHelper h) {
        CadreBE b = roues(h, A.south()); Plan p = Plan.neuf(32); p.nom = "Conduit"; for (String s : List.of("xiao_c3", "pogo", "led_rgb", "bouton")) h.assertTrue(p.ajouter(s), s);
        p.blocs.addAll(List.of(new Plan.Bloc(Programme.Sorte.BOUTON, 0, 0, 0, List.of(1, 2)), new Plan.Bloc(Programme.Sorte.AVANCER, 2, 0, 0, List.of()), new Plan.Bloc(Programme.Sorte.TOURNER, 1, 0, 0, List.of()), new Plan.Bloc(Programme.Sorte.ARRIVE, 0, 0, 0, List.of(4)), new Plan.Bloc(Programme.Sorte.LUMIERE, 0, 0, 0, List.of()))); h.assertTrue(Plan.refus(p) == null, "" + Plan.refus(p)); String k = Plans.inscrire(p, false); Pose[] t = {null};
        for (int y = 11; y > 2 && t[0] == null; y--) for (int x = 28; x < 36 && t[0] == null; x++) for (int z = 28; z < 36 && t[0] == null; z++) { Pose q = new Pose(k, x, y, z, 8); if (b.ajouter(q)) { Posee w = b.trouver(q); if (b.relies(b.trouver(GAUCHE())).stream().anyMatch(n -> n.p() == w)) t[0] = q; else b.retirer(w); } } h.assertTrue(t[0] != null, "la puce n'est pas reliée");
        h.startSequence().thenExecuteAfter(3, () -> { h.assertTrue(non(b).isEmpty(), non(b)); h.assertFalse(b.trouver(t[0]).brille(), "allumée avant"); Programme.evenement(b, b.trouver(t[0]), Programme.Sorte.BOUTON, 0); }).thenExecuteAfter(50, () -> { ici(h, A.north(), 7, "deux blocs"); CadreBE c = la(h, A.north()); h.assertTrue(c.poses().stream().anyMatch(x -> x.pose.id().endsWith("folle") && x.pose.x() > 32), "pas tourné"); h.assertTrue(c.poses().stream().filter(x -> x.pose.id().equals(k)).findFirst().get().brille(), "arrivé, elle ne le sait pas"); h.succeed(); });
    }
}
