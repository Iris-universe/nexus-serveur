package nexus;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.gametest.framework.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.*;

/** Les nids en plus : jouer, passer de proche en proche, quatre dimensions. Aucun Tic ici : outils/essai-nid.py en a un d'essai. */
@GameTestHolder("nexus")
@PrefixGameTestTemplate(false)
public class EssaisNids {
    private static final BlockPos P = new BlockPos(2, 1, 2); private static final int NORD = Rot.de(Direction.NORTH), SUD = Rot.de(Direction.SOUTH);
    @GameTest(template = "vide", batch = "nids1") public static void la_balle_va_ou_l_on_vise(GameTestHelper h) {
        for (int x : new int[]{0, 200, 500, 1000}) for (int y : new int[]{0, 300, 900}) { var k = NidJeu.vers(x, y, null, false, 100); float[] p = k.place(12); h.assertTrue(Math.abs(p[0] - x) < 5 && Math.abs(p[1] - y) < 5, "visé " + x + ", " + y + " : passe en " + p[0] + ", " + p[1]); h.assertTrue(k.touche() == 0 && k.vole(105) && !k.vole(99) && !k.vole(100 + 60), "elle vole"); for (int d = 0; d < 60; d++) { float q = k.place(d)[0]; h.assertTrue(q >= 0 && q <= 1000, "sortie du nid : " + q); } }
        var t = NidJeu.vers(300, 300, new int[]{300, 300}, false, 0); h.assertTrue(t.touche() > 0 && t.touche() <= 12, "il est là : elle l'atteint"); h.assertTrue(NidJeu.vers(0, 800, new int[]{1000, 100}, false, 0).touche() == 0, "à l'autre bout : manqué");
        NidJeu.jouer("essai", 40); h.assertTrue(NidJeu.joie("essai") >= 39 && NidJeu.joue("essai") && NidJeu.joie("ailleurs") == 0 && !NidJeu.joue("ailleurs"), "le nid le sent"); for (int i = 0; i < 9; i++) NidJeu.jouer("essai", 40); h.assertTrue(NidJeu.joie("essai") <= 100, "borné"); h.succeed();
    }
    /** Le clic tombe au bon endroit, de quelque côté que la face regarde. */
    @GameTest(template = "vide", batch = "nids1") public static void le_doigt_sur_le_nid_jeu(GameTestHelper h) {
        for (Direction d : Direction.values()) { Pose q = new Pose("essai:nid-jeu", 28, 28, 28, Rot.de(d)); Vec3 c = q.boite().getCenter(), v = Vec3.atLowerCornerOf(d.getNormal()); float[] m = NidJeu.point(q, c.add(v.scale(.007))); h.assertTrue(Math.abs(m[0]) < .1 && Math.abs(m[1]) < .1, d + " : milieu en " + m[0] + ", " + m[1]); if (d.getAxis() == Direction.Axis.Y) continue; Vec3 droite = Vec3.atLowerCornerOf(d.getCounterClockWise().getNormal()); m = NidJeu.point(q, c.add(droite.scale(.03)).add(0, .02, 0)); h.assertTrue(m[0] > 30 && m[1] < -20, d + " : à droite et en haut donne " + m[0] + ", " + m[1]); }
        h.setBlock(P, Registre.CADRE.get()); CadreBE b = h.getBlockEntity(P); Pose q = new Pose("essai:nid-jeu", 28, 0, 28, NORD); h.assertTrue(b.ajouter(q), "posé"); Posee p = b.trouver(q); ServerPlayer j = EssaisEnsemble.joueur(h);
        NidJeu.clic(j, b, p, q.boite().getCenter().add(0, 20 / 1024., 0)); var k = NidJeu.lire(p.reglage); h.assertTrue(k != null && !k.cookie() && Math.abs(k.place(12)[0] - 500) < 5, "la balle part vers le doigt"); CompoundTag avant = p.reglage.copy();
        NidJeu.clic(j, b, p, q.boite().getCenter().add(-36 / 1024., -46 / 1024., 0)); h.assertTrue(p.reglage.equals(avant), "pas de Tic : pas de cookie"); h.assertTrue(Nid.nom(h.getLevel(), h.absolutePos(P), q).isEmpty() || !Nid.nom(h.getLevel(), h.absolutePos(P), q).contains("null"), "son nom"); h.assertTrue(net.minecraft.world.item.ItemStack.isSameItemSameComponents(Paquet.fermer(p, List.of()), Paquet.fermer(new Posee(q), List.of())), "reprise, elle ne s'empile plus"); EssaisEnsemble.partir(j); h.succeed();
    }
    /** À plusieurs autour de Tic : chacune son tour. Le même essai que scene/src/suivi.rs. */
    @GameTest(template = "vide", batch = "nids1") public static void chacune_son_tour(GameTestHelper h) {
        Suivi s = new Suivi(); suit(h, s, 0, 0); suit(h, s, 0, 0, 1, 30); suit(h, s, 1, 2, 1, 9, 2, 5, 3, 7); suit(h, s, 20, 2, 1, 1, 2, 20, 3, 7); suit(h, s, 46, 3, 1, 9, 2, 1, 3, 7); suit(h, s, 91, 1, 1, 9, 2, 1, 3, 1); suit(h, s, 136, 2, 1, 1, 2, 9, 3, 1);
        suit(h, s, 140, 3, 1, 5, 3, 6); suit(h, s, 150, 3, 1, 5, 3, 27); suit(h, s, 151, 1, 1, 5, 3, 29); s.vider(); for (int t = 0; t < 500; t++) suit(h, s, t, 7, 7, 3); suit(h, s, 500, 8, 7, 3, 8, 20); suit(h, s, 501, 7, 7, 3); h.succeed();
    }
    /** À l'heure t, avec ces gens (numéro, distance, …), c'est le tour de `qui` (0 : personne). */
    private static void suit(GameTestHelper h, Suivi s, double t, int qui, int... gens) { Map<UUID, Double> m = new HashMap<>(); for (int i = 0; i < gens.length; i += 2) m.put(new UUID(0, gens[i]), (double) gens[i + 1]); UUID q = s.choisir(t, m); h.assertTrue(Objects.equals(q, qui == 0 ? null : new UUID(0, qui)), "à " + t + " s : " + q + ", pas " + qui); }
    private static void face(GameTestHelper h, BlockPos p, int rot) { h.setBlock(p, Registre.CADRE.get()); CadreBE b = h.getBlockEntity(p); h.assertTrue(b.ajouter(new Pose("bion_ir", 30, 4, 30, rot)), "un œil infrarouge"); }
    /** Deux infrarouges : il ne passe que s'ils se regardent, et rien entre eux. */
    @GameTest(template = "grand", batch = "nids2", timeoutTicks = 80) public static void l_infrarouge_ouvre_un_passage(GameTestHelper h) {
        BlockPos a = new BlockPos(3, 1, 1), b = new BlockPos(3, 1, 5), m = new BlockPos(3, 1, 3); face(h, a, SUD); face(h, b, NORD);
        h.startSequence().thenExecuteAfter(5, () -> { h.assertTrue(Nid.moyens(h.getLevel(), h.absolutePos(a)).contains("infrarouge"), "ils se regardent : " + Nid.appareils(h.getLevel()).size() + " appareils, " + Nid.essai()); h.setBlock(m, net.minecraft.world.level.block.Blocks.STONE); }).thenExecuteAfter(5, () -> { h.assertTrue(Nid.moyens(h.getLevel(), h.absolutePos(a)).isEmpty(), "un mur, et il passe"); h.setBlock(m, net.minecraft.world.level.block.Blocks.AIR); h.setBlock(b, net.minecraft.world.level.block.Blocks.AIR); }).thenExecuteAfter(3, () -> face(h, b, SUD)).thenExecuteAfter(5, () -> h.assertTrue(Nid.moyens(h.getLevel(), h.absolutePos(a)).isEmpty(), "il tourne le dos, et il passe")).thenSucceed();
    }
    private static void entier(GameTestHelper h, String id, int genre) {
        ServerPlayer j = EssaisEnsemble.joueur(h); BlockPos c = EssaisEnsemble.poser(h, j, id); CadreBE b = h.getBlockEntity(c); h.runAfterDelay(6, () -> { int n = b.poses().size(); for (Posee p : b.poses()) h.assertTrue(b.relies(p).size() == n, id + " : " + p.pose.id() + " n'est relié qu'à " + b.relies(p).size() + " pièces sur " + n); var a = Nid.monter(b.relies(b.poses().getFirst())); h.assertTrue(a != null && a.vitrine() != null && a.vitrine().genre() == genre, id + " : ce qui le montre, " + a); EssaisEnsemble.partir(j); h.succeed(); });
    }
    @GameTest(template = "grand", batch = "nids3", timeoutTicks = 60) public static void le_nid_ou_jouer(GameTestHelper h) { entier(h, "nid-a-jouer", Nid.JEU); }
    @GameTest(template = "grand", batch = "nids3", timeoutTicks = 60) public static void le_nid_a_quatre_dimensions(GameTestHelper h) { entier(h, "nid-quatre-dimensions", Nid.QUATRE); }
    @GameTest(template = "grand", batch = "nids3", timeoutTicks = 60) public static void le_cubion_porte(GameTestHelper h) { entier(h, "cubion-porte", 1); }
    @GameTest(template = "grand", batch = "nids4", timeoutTicks = 60) public static void demonter_le_cubion_porte(GameTestHelper h) { EssaisEnsemble.demonter(h, "cubion-porte"); }
    @GameTest(template = "grand", batch = "nids4", timeoutTicks = 60) public static void demonter_le_nid_ou_jouer(GameTestHelper h) { EssaisEnsemble.demonter(h, "nid-a-jouer"); }
    /** La rétroaction : la terre sèche met la pompe en marche, la terre mouillée l'arrête, et sans eau elle ne fait rien. */
    @GameTest(template = "grand", batch = "nids5", timeoutTicks = 400) public static void la_ferme_boit_seule(GameTestHelper h) {
        ServerPlayer j = EssaisEnsemble.joueur(h); BlockPos c = EssaisEnsemble.poser(h, j, "ferme-qui-boit"); CadreBE b = h.getBlockEntity(c); Posee p = b.poses().stream().filter(x -> x.pose.id().equals("essai:pompe")).findFirst().get(); BlockPos champ = c.relative(p.pose.dir(), 2), source = c.relative(p.pose.dir().getOpposite()); h.setBlock(champ.below(), net.minecraft.world.level.block.Blocks.FARMLAND);
        java.util.function.IntSupplier eau = () -> h.getBlockState(champ.below()).getValue(net.minecraft.world.level.block.FarmBlock.MOISTURE);
        h.startSequence().thenExecuteAfter(60, () -> { h.assertTrue(eau.getAsInt() == 0, "sans source, elle arrose"); h.setBlock(source, net.minecraft.world.level.block.Blocks.WATER); }).thenExecuteAfter(150, () -> { h.assertTrue(eau.getAsInt() >= 3, "elle n'arrose pas : " + eau.getAsInt() + " " + p.reglage + " " + b.poses().stream().map(x -> x.pose.id() + x.reglage).toList()); h.assertTrue(Automate.arretee(b.trouver(p.pose)), "assez d'eau, et elle tourne encore : " + eau.getAsInt()); h.setBlock(source, net.minecraft.world.level.block.Blocks.AIR); EssaisEnsemble.partir(j); }).thenSucceed();
    }
}
