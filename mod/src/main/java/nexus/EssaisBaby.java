package nexus;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.gametest.framework.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.gametest.*;

/** Le baby-foot : la partie seule, puis la table dans le monde. */
@GameTestHolder("nexus")
@PrefixGameTestTemplate(false)
public class EssaisBaby {
    private static final BlockPos A = new BlockPos(3, 2, 2);
    private static CadreBE moitie(GameTestHelper h, BlockPos o, int z, int rot) { h.setBlock(o, Registre.CADRE.get()); CadreBE b = h.getBlockEntity(o); h.assertTrue(b.ajouter(new Pose("essai:baby-foot", 8, 0, z, rot), CustomData.EMPTY), "ne se pose pas"); return b; }

    @GameTest(template = "vide", timeoutTicks = 200) public static void deux_robots_jouent_de_vraies_parties(GameTestHelper h) {
        int finies = 0, buts = 0, refus = 0, rouges = 0, tours = 0, tirs = 0; long d = System.nanoTime();
        for (int g = 0; g < 12; g++) { var p = new BabyFoot.Partie(g); for (int i = 0; i < 60000; i++) { int r = p.tour(); tours++; if ((r & 1) != 0) tirs++; if ((r & 2) != 0) { buts++; if (p.marque == 0) rouges++; } if ((r & 4) != 0) refus++; h.assertTrue(Double.isFinite(p.u) && Double.isFinite(p.v) && Math.abs(p.v) <= BabyFoot.LARGE && p.u > -200 && p.u < BabyFoot.LONG + 200, "la balle est sortie : " + p.u + " " + p.v); if ((r & 8) != 0) { finies++; h.assertTrue(Math.max(p.buts[0], p.buts[1]) == BabyFoot.GAGNE, "finie à " + Arrays.toString(p.buts)); break; } } }
        double ns = (System.nanoTime() - d) / (double) tours; System.out.println("[nexus] baby-foot : " + finies + " parties, " + buts + " buts (rouges " + rouges + "), " + refus + " refusés, " + tirs + " tirs, " + tours / Math.max(1, buts) / 20. + " s par but, " + (int) ns + " ns par tour");
        h.assertTrue(finies == 12 && tours / buts > 80 && tours / buts < 900, "parties : " + finies + ", tours par but : " + tours / Math.max(1, buts)); h.assertTrue(rouges > buts * .3 && rouges < buts * .7, "un camp est avantagé : " + rouges + " sur " + buts); h.succeed();
    }
    @GameTest(template = "vide") public static void un_but_se_revoit_au_ralenti_et_le_milieu_ne_compte_pas(GameTestHelper h) {
        var p = new BabyFoot.Partie(1); p.robot[0] = p.robot[1] = false; p.u = 1100; p.v = 0; p.vu = 0; p.vv = 0; p.g[1] = p.veut[1] = 1; p.g[0] = p.veut[0] = 0; for (int i = 0; i < 15; i++) p.tour(); p.u = 1160; p.v = 0; p.vu = 60; p.dernier = 6; int r = 0, n = 0; while ((r & 2) == 0 && n++ < 20) r = p.tour(); h.assertTrue((r & 2) != 0 && p.buts[0] == 1 && p.buts[1] == 0 && p.phase == BabyFoot.RALENTI, "but : " + r + Arrays.toString(p.buts)); n = 0; double u = 0; while (p.phase == BabyFoot.RALENTI && n++ < 400) { u = p.vue()[0]; p.tour(); } h.assertTrue(n > 60 && n < 120 && u > 1150, "le ralenti dure " + n + " tours, et finit à " + u); h.assertTrue(p.u == BabyFoot.LONG / 2, "pas d'engagement");
        p.u = 1160; p.v = 0; p.vu = 60; p.vv = 0; p.dernier = 3; r = 0; n = 0; while ((r & 6) == 0 && n++ < 20) r = p.tour(); h.assertTrue((r & 4) != 0 && p.buts[0] == 1 && p.phase == BabyFoot.JEU, "un but des cinq compte : " + r); h.succeed();
    }
    @GameTest(template = "vide") public static void un_joueur_vise_et_tire(GameTestHelper h) {
        var p = new BabyFoot.Partie(2); p.robot[0] = p.robot[1] = false; p.u = BabyFoot.Partie.barre(5) + 5 - 150; p.v = 100; p.vu = p.vv = 0; p.lente = -1000; p.veut[0] = 0; for (int i = 0; i < 12; i++) p.tour(); h.assertTrue(p.vu == 0, "elle bouge seule"); p.veut[0] = 5; p.veut[0] = Math.clamp(p.veut[0], -1, 1); p.tour(); h.assertTrue(p.g[0] <= .21, "la barre saute d'un coup : " + p.g[0]);
        p.u = BabyFoot.Partie.barre(3) + 30; p.v = BabyFoot.Partie.pied(3, 2, 0); p.vu = p.vv = 0; p.veut[0] = 0; p.veut[1] = .8; for (int i = 0; i < 8; i++) p.tour(); p.tirer(0); int r = 0; for (int i = 0; i < 4 && r == 0; i++) r = p.tour(); h.assertTrue((r & 1) != 0 && p.vu > 80 && p.u > BabyFoot.Partie.barre(3) + 30, "tir raté : " + r + " " + p.vu); h.succeed();
    }
    @GameTest(template = "vide", timeoutTicks = 200) public static void une_table_a_deux_moities_se_joue_et_se_quitte(GameTestHelper h) {
        CadreBE a = moitie(h, A, 20, 8); ServerPlayer j = h.makeMockServerPlayerInLevel(); j.setGameMode(GameType.SURVIVAL); Posee p = a.poses().get(0); Vec3 v = h.absoluteVec(new Vec3(A.getX() + 1.6, 2, A.getZ() + 1)); j.setPos(v.x, v.y, v.z);
        BabyFoot.clic(j, a, p); h.assertTrue(!BabyFoot.joue(h.getLevel(), a.getBlockPos()), "on joue sur une moitié"); CadreBE b = moitie(h, A.south(), 0, 12); Posee q = b.poses().get(0); BabyFoot.clic(j, b, q); var t = BabyFoot.partie(h.getLevel(), a.getBlockPos()); h.assertTrue(t != null && !t.robot[0] && t.robot[1], "à droite des rouges : " + (t == null ? "rien" : Arrays.toString(t.robot)));
        t.buts[1] = 3; t.u = 20; t.v = 0; t.vu = -60; t.vv = 0; t.dernier = 6; t.g[0] = 1; t.veut[0] = 1;
        h.runAfterDelay(6, () -> { h.assertTrue(q.reglage.getInt(BabyFoot.BUTS) == 4 && p.reglage.getInt(BabyFoot.BUTS) == 0, "score : " + p.reglage + q.reglage); h.assertTrue(b.actif() && !a.actif(), "le signal part du mauvais bout : " + a.actif() + b.actif()); j.setPos(v.x + 20, v.y, v.z); });
        h.runAfterDelay(12, () -> { h.assertTrue(!BabyFoot.joue(h.getLevel(), a.getBlockPos()), "la partie continue sans lui"); j.server.getPlayerList().remove(j); h.succeed(); });
    }
    @GameTest(template = "vide") public static void les_trois_corps_reviennent_a_leur_depart(GameTestHelper h) { for (int o = 0; o < 5; o++) { float[] c = Scene.chemin(o); int n = c.length - 6; for (int k = 0; k < 6; k++) h.assertTrue(Math.abs(c[k] - c[n + k]) < 1e-3, "l'orbite " + o + " ne se referme pas"); } h.succeed(); }
}
