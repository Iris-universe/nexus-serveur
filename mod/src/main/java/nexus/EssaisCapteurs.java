package nexus;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.gametest.framework.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.*;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.*;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.*;
import nexus.Programme.Sorte;

/** Les capteurs : ce qu'ils lisent du monde, ce qu'ils allument, et ce qu'ils laissent en partant. */
@GameTestHolder("nexus")
@PrefixGameTestTemplate(false)
public class EssaisCapteurs {
    private static final int NORD = Rot.de(Direction.NORTH); private static final BlockPos P = new BlockPos(2, 1, 4);
    /** Le capteur est au bord nord de son bloc : ce qui est à un bloc de là est à 100 cm. */
    private static Posee poser(GameTestHelper h, BlockPos ou, String id, int x, int y, int z) { if (!(h.getBlockState(ou).getBlock() instanceof CadreBlock)) h.setBlock(ou, Registre.CADRE.get()); CadreBE c = h.getBlockEntity(ou); Pose p = new Pose(id, x, y, z, NORD); h.assertTrue(c.ajouter(p), id + " ne se pose pas"); return c.trouver(p); }
    private static Posee capteur(GameTestHelper h, BlockPos ou, String nom) { return poser(h, ou, "essai:bion-" + nom, 28, 0, 0); }
    private static int lire(GameTestHelper h, BlockPos ou, Posee x, int quoi) { var r = Valeurs.capteur(x.pose.id()); return Capteurs.lire(h.getLevel(), Capteurs.Oeil.de(h.absolutePos(ou), x.pose, r.genre() == Capteurs.Genre.LIDAR), r, quoi, false).v(); }
    private static void vaut(GameTestHelper h, int v, int attendu, int marge, String quoi) { h.assertTrue(Math.abs(v - attendu) <= marge, quoi + " : " + v + " au lieu de " + attendu); }
    private static Entity bete(GameTestHelper h, EntityType<? extends Mob> t, BlockPos p) { Mob m = h.spawnWithNoFreeWill(t, p); m.setNoGravity(true); m.setSilent(true); return m; }

    @GameTest(template = "vide", batch = "capteurs1") public static void le_laser_passe_le_verre_l_echo_non(GameTestHelper h) {
        Posee d = capteur(h, P, "distance"); BlockPos Q = P.west(2); Posee u = capteur(h, Q, "ultrasons"); vaut(h, lire(h, P, d, 0), 400, 0, "rien devant"); h.setBlock(P.north(3), Blocks.STONE); h.setBlock(Q.north(3), Blocks.STONE);
        vaut(h, lire(h, P, d, 0), 200, 1, "la pierre, au laser"); vaut(h, lire(h, Q, u, 0), 200, 4, "la pierre, à l'écho"); h.setBlock(P.north(2), Blocks.GLASS); h.setBlock(Q.north(2), Blocks.GLASS);
        vaut(h, lire(h, P, d, 0), 200, 1, "à travers le verre"); vaut(h, lire(h, Q, u, 0), 100, 3, "le verre renvoie l'écho"); h.setBlock(Q.north(2), Blocks.WHITE_WOOL); h.setBlock(Q.north(2).below(), Blocks.WHITE_WOOL); vaut(h, lire(h, Q, u, 0), 400, 0, "la laine avale l'écho"); h.succeed();
    }
    @GameTest(template = "vide", batch = "capteurs1", timeoutTicks = 200) public static void un_seuil_passe_allume_puis_eteint(GameTestHelper h) {
        Posee d = capteur(h, P, "distance"), l = poser(h, P, "bion_lumiere", 32, 1, 1); CadreBE b = h.getBlockEntity(P); h.assertTrue(b.relies(d).size() == 2, "pas clipsés : " + b.relies(d).size());
        h.startSequence().thenExecuteAfter(25, () -> { h.assertFalse(l.on, "allumée sans rien devant"); h.setBlock(P.north(1), Blocks.STONE); }).thenExecuteAfter(25, () -> { h.assertTrue(l.on && d.reglage.getInt("val") == 0, "éteinte, un mur devant : " + d.reglage); h.assertTrue(h.getBlockState(P).getSignal(h.getLevel(), h.absolutePos(P), Direction.UP) == 15, "pas de redstone"); h.setBlock(P.north(1), Blocks.AIR); })
            .thenExecuteAfter(25, () -> { h.assertFalse(l.on, "encore allumée"); h.assertTrue(h.getBlockState(P).getAnalogOutputSignal(h.getLevel(), h.absolutePos(P)) == 15, "le comparateur"); }).thenSucceed();
    }
    @GameTest(template = "vide", batch = "capteurs2", timeoutTicks = 200) public static void une_matrice_montre_le_nombre_et_l_oublie(GameTestHelper h) {
        CadreBE b; Posee c = poser(h, P, "cubion", 28, 0, 28); b = h.getBlockEntity(P); Pose f = Grille.plaque(Catalogue.bion("face_matrice"), c.pose, Direction.UP, 0); if (f == null) { h.fail("la matrice ne va pas dessus"); return; } h.assertTrue(b.ajouter(f), "la matrice"); Posee m = b.trouver(f), d = poser(h, P, "essai:bion-lumiere-ambiante", 24, 2, 30);
        boolean relie = b.relies(d).stream().anyMatch(n -> n.p() == m); h.assertTrue(relie, "la matrice n'est pas reliée au capteur");
        h.startSequence().thenExecuteAfter(25, () -> { h.assertTrue(m.on && m.reglage.getByteArray("dessin").length == 64, "rien sur la matrice : " + m.reglage); b.retirer(d); }).thenExecuteAfter(5, () -> { h.assertFalse(m.reglage.contains("dessin") || m.on, "elle montre encore : " + m.reglage); m.reglage.putByteArray("dessin", new byte[64]); poser(h, P, "essai:bion-lumiere-ambiante", 24, 2, 30); })
            .thenExecuteAfter(25, () -> h.assertTrue(Arrays.equals(m.reglage.getByteArray("dessin"), new byte[64]), "un dessin fait main est effacé")).thenSucceed();
    }
    @GameTest(template = "vide", batch = "capteurs2") public static void le_radar_passe_les_murs_la_camera_non(GameTestHelper h) {
        Posee r = capteur(h, P, "radar"); BlockPos Q = P.west(1); Posee c = capteur(h, Q, "camera"); vaut(h, lire(h, P, r, 0), 0, 0, "personne"); Entity e = bete(h, EntityType.PIG, P.north(3)); vaut(h, lire(h, P, r, 0), 1, 0, "un cochon"); vaut(h, lire(h, Q, c, 1), 1, 0, "vu par la caméra"); vaut(h, lire(h, Q, c, 2), 0, 0, "un cochon n'est pas un monstre");
        for (int x = 0; x < 5; x++) for (int y = 1; y < 4; y++) h.setBlock(new BlockPos(x, y, 2), Blocks.STONE); vaut(h, lire(h, P, r, 0), 1, 0, "derrière un mur, au radar"); vaut(h, lire(h, Q, c, 1), 0, 0, "derrière un mur, à la caméra");
        for (int x = 0; x < 5; x++) for (int y = 1; y < 4; y++) h.setBlock(new BlockPos(x, y, 2), Blocks.IRON_BLOCK); vaut(h, lire(h, P, r, 0), 0, 0, "derrière du fer"); e.discard(); h.succeed();
    }
    @GameTest(template = "vide", batch = "capteurs3") public static void la_sonde_lit_le_champ(GameTestHelper h) {
        BlockPos Q = P.above(2); Posee s = capteur(h, Q, "sonde"); vaut(h, lire(h, Q, s, 0), 100, 0, "sans champ, personne n'a soif"); vaut(h, lire(h, Q, s, 1), 0, 0, "sans champ, rien de mûr"); BlockPos a = new BlockPos(1, 1, 2), b = new BlockPos(3, 1, 2);
        h.setBlock(a, Blocks.FARMLAND); h.setBlock(b, Blocks.FARMLAND.defaultBlockState().setValue(net.minecraft.world.level.block.FarmBlock.MOISTURE, 7)); vaut(h, lire(h, Q, s, 0), 50, 0, "une sèche, une mouillée");
        h.setBlock(a.above(), Blocks.WHEAT); h.setBlock(b.above(), Blocks.WHEAT.defaultBlockState().setValue(net.minecraft.world.level.block.CropBlock.AGE, 7)); vaut(h, lire(h, Q, s, 1), 50, 0, "un blé mûr sur deux"); h.succeed();
    }
    @GameTest(template = "vide", batch = "capteurs3") public static void la_chaleur_le_fer_l_air_et_le_jour(GameTestHelper h) {
        Posee t = capteur(h, P, "thermique"); BlockPos Q = P.west(2); Posee m = capteur(h, Q, "magneto"); int air = lire(h, P, t, 0); h.assertTrue(air < 60, "chaud sans rien : " + air); vaut(h, lire(h, Q, m, 0), 0, 0, "du fer sans fer"); vaut(h, lire(h, Q, m, 1), 0, 0, "cap au nord");
        h.setBlock(P.north(3), Blocks.MAGMA_BLOCK); vaut(h, lire(h, P, t, 0), 200, 0, "le magma"); h.setBlock(Q.north(1), Blocks.IRON_BLOCK); h.assertTrue(lire(h, Q, m, 0) >= 80, "le fer tout contre : " + lire(h, Q, m, 0)); h.setBlock(Q.north(1), Blocks.GOLD_BLOCK); vaut(h, lire(h, Q, m, 0), 0, 0, "l'or n'est pas du fer");
        BlockPos R = P.above(2); Posee a = capteur(h, R, "air"), l = capteur(h, R.west(2), "lumiere-ambiante"); vaut(h, lire(h, R, a, 3), h.absolutePos(R).getY(), 0, "l'altitude"); vaut(h, lire(h, R, a, 2), 420, 0, "l'air du dehors"); int j = lire(h, R.west(2), l, 0); h.assertTrue(j >= 0 && j <= 15, "la lumière : " + j); h.succeed();
    }
    @GameTest(template = "vide", batch = "capteurs3") public static void le_lidar_voit_tout_autour(GameTestHelper h) {
        BlockPos C = new BlockPos(2, 1, 2); Posee l = poser(h, C, "essai:bion-lidar", 30, 0, 30); vaut(h, lire(h, C, l, 0), 1200, 0, "personne"); h.setBlock(C.east(2).above(0), Blocks.STONE); int v = lire(h, C, l, 1); vaut(h, v, 150, 4, "la pierre à l'est"); Entity e = bete(h, EntityType.COW, C.south(2)); h.assertTrue(lire(h, C, l, 0) < 200, "la vache : " + lire(h, C, l, 0)); e.discard(); h.succeed();
    }
    @GameTest(template = "vide", batch = "capteurs4", timeoutTicks = 200) public static void un_bion_programme_reagit_au_nombre(GameTestHelper h) {
        Plan p = Plan.neuf(32); p.nom = "Témoin de distance"; for (String s : List.of("xiao_c3", "pogo", "led_rgb")) h.assertTrue(p.ajouter(s), s); p.blocs.add(new Plan.Bloc(Sorte.SOUS, 150, 0, 0, List.of(1))); p.blocs.add(new Plan.Bloc(Sorte.LUMIERE, 0, 0, 0, List.of())); p.blocs.add(new Plan.Bloc(Sorte.MESURE, 150, 0, 0, List.of(3))); p.blocs.add(new Plan.Bloc(Sorte.ETEINDRE, 0, 0, 0, List.of()));
        h.assertTrue(Plan.refus(p) == null, "" + Plan.refus(p)); String k = Plans.inscrire(p, false); Posee d = capteur(h, P, "distance"); CadreBE b = h.getBlockEntity(P); Posee t = null; for (int[] o : new int[][]{{32, 1, 4}, {26, 1, 1}, {30, 4, 1}, {30, 1, 4}, {29, 1, 4}, {29, 4, 1}}) { Pose q = new Pose(k, o[0], o[1], o[2], NORD); if (t == null && b.libre(q)) { b.ajouter(q); Posee x = b.trouver(q); if (b.relies(d).stream().anyMatch(n -> n.p() == x)) t = x; else b.retirer(x); } }
        h.assertTrue(t != null, "aucune place reliée"); Posee x = t; h.startSequence().thenExecuteAfter(25, () -> { h.assertFalse(x.brille(), "déjà allumé"); h.setBlock(P.north(2), Blocks.STONE); }).thenExecuteAfter(25, () -> { h.assertTrue(x.brille(), "à 1 m, il devait s'allumer : " + d.reglage); h.setBlock(P.north(2), Blocks.AIR); }).thenExecuteAfter(25, () -> h.assertFalse(x.brille(), "encore allumé")).thenSucceed();
    }
    @GameTest(template = "vide", batch = "capteurs4", timeoutTicks = 200) public static void les_deux_ensembles_marchent_a_la_pose(GameTestHelper h) {
        BlockPos[] ou = {P, P.west(2)}; String[][] e = {{"cubion", "28,0,28", "face_rgb", "28,0,28", "essai:bion-radar", "30,8,30"}, {"cubion", "28,0,28", "face_matrice", "30,2,28", "essai:bion-camera", "30,8,30"}}; Posee[] f = new Posee[2];
        for (int i = 0; i < 2; i++) for (int k = 0; k < 6; k += 2) { int[] c = Arrays.stream(e[i][k + 1].split(",")).mapToInt(Integer::parseInt).toArray(); Posee x = poser(h, ou[i], e[i][k], c[0], c[1], c[2]); if (k == 2) f[i] = x; if (k == 4) { h.assertTrue(((CadreBE) h.getBlockEntity(ou[i])).relies(x).size() == 3, e[i][k] + " n'est pas clipsé"); } }
        Entity v = bete(h, EntityType.PIG, P.north(2)); h.startSequence().thenExecuteAfter(25, () -> { h.assertTrue(f[0].on, "la lampe ne sent pas"); h.assertTrue(f[1].on && f[1].reglage.getByteArray("dessin").length == 64, "l'écran est vide"); v.discard(); }).thenExecuteAfter(25, () -> { h.assertFalse(f[0].on, "la lampe reste allumée"); h.assertTrue(f[1].on, "l'écran s'est éteint"); }).thenSucceed();
    }
    @GameTest(template = "vide", batch = "capteurs5", timeoutTicks = 300) public static void mille_capteurs_ne_pesent_rien(GameTestHelper h) {
        int n = 0; String[] tous = {"distance", "ultrasons", "radar", "camera", "thermique", "magneto", "air", "lumiere-ambiante"}; for (int x = 0; x < 5; x++) for (int y = 1; y < 5; y++) for (int z = 0; z < 5; z++) for (int k = 0; k < 8; k++) { poser(h, new BlockPos(x, y, z), "essai:bion-" + tous[k], k % 2 * 40, k / 2 % 2 * 40, k / 4 * 40); n++; }
        int c = n; long[] t = new long[3]; h.startSequence().thenIdle(20).thenExecuteFor(60, () -> { long a = System.nanoTime(); Capteurs.tour(h.getLevel()); long d = System.nanoTime() - a; t[0] = Math.max(t[0], d); t[1] += d; t[2]++; }).thenExecute(() -> { System.out.printf("[nexus] %d capteurs : %.2f ms par tour, au pire %.1f%n", c, t[1] / 1e6 / t[2], t[0] / 1e6); h.assertTrue(t[1] / 1e6 / t[2] < 15, "trop lourd : " + t[1] / 1e6 / t[2]); }).thenSucceed();
    }
}
