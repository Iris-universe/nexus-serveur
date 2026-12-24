package nexus;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.gametest.framework.*;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.gametest.*;
import nexus.Scene.Quoi;

/** Le xerboxion dans le jeu : ses glyphes, sa vraie page sur un mur, ses cubions en ensembles. */
@GameTestHolder("nexus")
@PrefixGameTestTemplate(false)
public class EssaisXer {
    private static final BlockPos P = new BlockPos(2, 1, 2); private static final int NORD = Rot.de(Direction.NORTH);
    @GameTest(template = "vide", batch = "xer1") public static void le_xer_se_peint_a_toutes_les_tailles(GameTestHelper h) {
        int[][] t = {{128, 128}, {64, 64}, {16, 16}, {8, 8}, {512, 341}, {128, 32}, {32, 128}}; for (int[] f : t) for (boolean gris : new boolean[]{false, true}) { Set<Integer> vues = new HashSet<>(); for (int n = 0; n < 25; n++) { int[] px = new int[f[0] * f[1]]; Scene.peindre(px, f[0], f[1], new Scene.Vue(Quoi.XER, 0x40D0E2, "", null, null, 0, null, 0, n * 5 + 3, List.of(), gris)); Set<Integer> c = new HashSet<>(); for (int x : px) c.add(x); h.assertTrue(c.size() > 1, "rien de peint en " + f[0] + " x " + f[1] + ", mot " + n); vues.add(Arrays.hashCode(px)); } h.assertTrue(vues.size() > (f[0] < 12 ? 8 : 20), "toujours la même image en " + f[0] + " : " + vues.size()); }
        long a = System.nanoTime(); int[] px = new int[512 * 512]; for (int i = 0; i < 20; i++) Scene.peindre(px, 512, 512, new Scene.Vue(Quoi.XER, 0x40D0E2, "", null, null, 0, null, 0, i * 5 + 3, List.of(), false)); System.out.println("[nexus] un xer de 512 points : " + (System.nanoTime() - a) / 20_000_000. + " ms"); h.succeed();
    }
    /** Le vrai internet arrive ou non : l'écran le sait, et l'oublie quand il ne montre plus la page. */
    @GameTest(template = "vide", batch = "xer2", timeoutTicks = 200) public static void la_page_attend_le_vrai_internet(GameTestHelper h) {
        h.setBlock(P, Registre.CADRE.get()); CadreBE b = h.getBlockEntity(P); Posee e = new Posee(new Pose("essai:face-ecran", 28, 0, 28, NORD)); h.assertTrue(b.ajouter(e.pose), "posé"); Posee x = b.trouver(e.pose); ServerPlayer j = EssaisEnsemble.joueur(h); var v = h.absoluteVec(net.minecraft.world.phys.Vec3.atBottomCenterOf(P.north())); j.setPos(v.x, v.y, v.z); var garde = Internet.regle;
        h.assertTrue(Affiche.recevoir(j, new Reseau.Afficher(h.absolutePos(P), x.pose, Quoi.PAGE.ordinal(), 0, "", new byte[0], true, false)), "réglage refusé");
        h.startSequence().thenExecuteAfter(45, () -> { h.assertFalse(x.reglage.getBoolean(Affiche.WEB), "du web sans antenne"); Internet.regle = new Internet.Regle(garde.fuseau(), true, garde.pageNom(), garde.page(), garde.sources()); }).thenExecuteAfter(45, () -> { Internet.regle = garde; h.assertTrue(x.reglage.getBoolean(Affiche.WEB), "le web arrive et l'écran ne le sait pas"); EssaisEnsemble.partir(j); }).thenSucceed();
    }
    /** D'un seul tenant, tout ce qui s'allume est allumé, puis tout revient. */
    private static void entier(GameTestHelper h, String id, int faces) {
        ServerPlayer j = EssaisEnsemble.joueur(h); BlockPos c = EssaisEnsemble.poser(h, j, id); CadreBE b = h.getBlockEntity(c); h.runAfterDelay(6, () -> { int n = b.poses().size(); for (Posee p : b.poses()) h.assertTrue(b.relies(p).size() == n, id + " : " + p.pose.id() + " n'est relié qu'à " + b.relies(p).size() + " pièces sur " + n); long l = b.poses().stream().filter(p -> Affiche.de(p.pose) != null && p.on).count(); h.assertTrue(l == faces, id + " : " + l + " écrans ou faces allumés sur " + faces); EssaisEnsemble.partir(j); h.succeed(); });
    }
    @GameTest(template = "grand", batch = "xer3", timeoutTicks = 60) public static void le_grand_ecran(GameTestHelper h) { entier(h, "grand-ecran", 28); }
    @GameTest(template = "grand", batch = "xer3", timeoutTicks = 60) public static void le_cubion_raspi(GameTestHelper h) { entier(h, "cubion-raspi", 1); }
    @GameTest(template = "grand", batch = "xer3", timeoutTicks = 60) public static void le_cubion_maximal(GameTestHelper h) { entier(h, "cubion-maximal", 1); }
    @GameTest(template = "grand", batch = "xer3", timeoutTicks = 60) public static void le_cubion_led(GameTestHelper h) { entier(h, "cubion-led", 4); }
    @GameTest(template = "grand", batch = "xer3", timeoutTicks = 60) public static void le_cubion_de_cubions(GameTestHelper h) { entier(h, "cubion-fractale", 20); }
    @GameTest(template = "grand", batch = "xer4", timeoutTicks = 60) public static void demonter_le_grand_ecran(GameTestHelper h) { EssaisEnsemble.demonter(h, "grand-ecran"); }
    @GameTest(template = "grand", batch = "xer4", timeoutTicks = 60) public static void demonter_le_maximal(GameTestHelper h) { EssaisEnsemble.demonter(h, "cubion-maximal"); }
    @GameTest(template = "grand", batch = "xer4", timeoutTicks = 60) public static void demonter_le_raspi(GameTestHelper h) { EssaisEnsemble.demonter(h, "cubion-raspi"); }
}
