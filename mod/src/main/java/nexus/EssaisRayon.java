package nexus;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.gametest.framework.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.*;

/** Faisceaux, portes optiques, messages par lumière, plateau, Rubik. */
@GameTestHolder("nexus")
@PrefixGameTestTemplate(false)
public class EssaisRayon {
    private static Posee poser(GameTestHelper h, BlockPos ou, String id, int x, int y, int z, Direction d) { if (!(h.getBlockState(ou).getBlock() instanceof CadreBlock)) h.setBlock(ou, Registre.CADRE.get()); CadreBE c = h.getBlockEntity(ou); Pose p = new Pose(id, x, y, z, Rot.de(d)); h.assertTrue(c.ajouter(p), id + " ne se pose pas"); return c.trouver(p); }
    private static void allumer(GameTestHelper h, BlockPos ou, Posee p, boolean v) { ((CadreBE) h.getBlockEntity(ou)).basculerVers(p, v); }

    @GameTest(template = "vide", batch = "rayon1", timeoutTicks = 200) public static void un_faisceau_allume_un_oeil_un_mur_le_coupe(GameTestHelper h) {
        BlockPos A = new BlockPos(2, 1, 4), B = new BlockPos(2, 1, 0), M = new BlockPos(2, 1, 2); Posee f = poser(h, A, "essai:bion-faisceau", 30, 0, 30, Direction.NORTH), o = poser(h, B, "essai:bion-oeil", 30, 0, 30, Direction.SOUTH), l = poser(h, B, "bion_lumiere", 30, 2, 30, Direction.SOUTH), dos = poser(h, new BlockPos(1, 1, 0), "essai:bion-oeil", 30, 0, 30, Direction.NORTH);
        h.startSequence().thenExecuteAfter(12, () -> { h.assertFalse(o.on, "vu sans faisceau"); allumer(h, A, f, true); }).thenExecuteAfter(12, () -> { h.assertTrue(o.on && !dos.on, "l'œil ne voit pas : " + f.reglage); int mm = f.reglage.getInt(Rayon.TRAIT); h.assertTrue(Math.abs(mm - 4096 + 32) < 48, "longueur " + mm); h.setBlock(M, Blocks.GLASS); })
            .thenExecuteAfter(12, () -> { h.assertTrue(o.on, "le verre l'arrête"); h.setBlock(M, Blocks.STONE); }).thenExecuteAfter(12, () -> { h.assertFalse(o.on, "à travers la pierre"); h.setBlock(M, Blocks.AIR); }).thenExecuteAfter(12, () -> { h.assertTrue(o.on, "il ne revient pas"); allumer(h, A, f, false); }).thenExecuteAfter(12, () -> h.assertTrue(!o.on && !f.reglage.contains(Rayon.TRAIT), "éteint, il brille encore")).thenSucceed();
    }
    @GameTest(template = "vide", batch = "rayon1", timeoutTicks = 260) public static void une_porte_calcule_avec_de_la_lumiere(GameTestHelper h) {
        // vue de devant (du nord), la gauche est à l'est
        BlockPos C = new BlockPos(2, 1, 3), E = new BlockPos(4, 1, 3), W = new BlockPos(0, 1, 3), N = new BlockPos(2, 1, 1); Posee p = poser(h, C, "essai:porte-optique", 31, 0, 31, Direction.NORTH), g = poser(h, E, "essai:bion-faisceau", 31, 0, 31, Direction.WEST), d = poser(h, W, "essai:bion-faisceau", 31, 0, 31, Direction.EAST), o = poser(h, N, "essai:bion-oeil", 31, 0, 31, Direction.SOUTH);
        boolean[][] vrai = {{false, false, false, true}, {false, true, true, true}, {false, true, true, false}, {true, false, false, false}}; var s = h.startSequence(); boolean[][] cas = {{false, false}, {true, false}, {false, true}, {true, true}};
        for (int i = 0; i < 4; i++) for (int k = 0; k < 4; k++) { int a = i, c = k; s = s.thenExecute(() -> { p.reglage.putInt(Rayon.CALCUL, a); allumer(h, E, g, cas[c][0]); allumer(h, W, d, cas[c][1]); }).thenExecuteAfter(13, () -> h.assertTrue(o.on == vrai[a][c], Rayon.Calcul.TOUS[a] + " " + Arrays.toString(cas[c]) + " : " + o.on + " " + p.reglage)); }
        s.thenSucceed();
    }
    @GameTest(template = "vide", batch = "rayon2", timeoutTicks = 200) public static void une_porte_se_souvient(GameTestHelper h) {
        h.assertTrue(Rayon.Calcul.MEMOIRE.oui(true, false, false) && Rayon.Calcul.MEMOIRE.oui(false, false, true) && !Rayon.Calcul.MEMOIRE.oui(false, true, true) && !Rayon.Calcul.MEMOIRE.oui(false, false, false), "la mémoire"); h.succeed();
    }
    @GameTest(template = "vide", batch = "rayon2", timeoutTicks = 260) public static void un_mot_passe_par_la_lumiere(GameTestHelper h) {
        BlockPos A = new BlockPos(2, 1, 4), B = new BlockPos(2, 1, 0), M = new BlockPos(2, 1, 2); poser(h, A, "cubion", 28, 0, 32, Direction.NORTH); poser(h, B, "cubion", 28, 0, 22, Direction.NORTH); Posee m = poser(h, A, "essai:bion-message", 30, 0, 30, Direction.NORTH), k = poser(h, A, "essai:bion-clavier", 28, 4, 30, Direction.NORTH), o = poser(h, B, "essai:bion-oeil", 30, 0, 30, Direction.SOUTH), e = poser(h, B, "essai:petit-ecran", 30, 4, 30, Direction.SOUTH); CadreBE a = h.getBlockEntity(A), b = h.getBlockEntity(B);
        h.assertTrue(a.relies(m).stream().anyMatch(n -> n.p() == k) && b.relies(o).stream().anyMatch(n -> n.p() == e), "pas reliés"); for (char c : "NEXUS".toCharArray()) Commandes.taper(a, k, c - 'A');
        h.startSequence().thenExecute(() -> Commandes.taper(a, k, Commandes.ENTREE)).thenExecuteAfter(4, () -> h.assertTrue(m.reglage.getString(Rayon.ENVOI).equals("NEXUS"), "rien ne part : " + m.reglage)).thenExecuteAfter(28, () -> h.setBlock(M, Blocks.STONE)).thenExecuteAfter(12, () -> h.setBlock(M, Blocks.AIR))
            .thenExecuteAfter(60, () -> { String r = o.reglage.getString(Rayon.RECU); h.assertTrue(r.length() == 5 && r.startsWith("N") && r.endsWith("US") && r.contains("?"), "reçu « " + r + " »"); h.assertTrue(e.reglage.getString(Affiche.MOT).equals(r), "l'écran : " + e.reglage); h.assertFalse(m.reglage.contains(Rayon.ENVOI), "il envoie encore"); }).thenSucceed();
    }
    @GameTest(template = "vide", batch = "rayon2") public static void un_plateau_montre_sans_rien_prendre(GameTestHelper h) {
        BlockPos P = new BlockPos(2, 1, 2); Posee p = poser(h, P, "essai:face-lego", 28, 0, 28, Direction.NORTH); CadreBE b = h.getBlockEntity(P); h.assertTrue(p.on, "posé, il ne tourne pas"); ItemStack s = new ItemStack(Items.DIAMOND, 3); Rayon.montrer(b, p, s); h.assertTrue(s.getCount() == 3 && p.reglage.getString(Rayon.OBJET).equals("minecraft:diamond"), "" + p.reglage); Rayon.montrer(b, p, s); h.assertFalse(p.reglage.contains(Rayon.OBJET), "il ne s'enlève pas"); h.succeed();
    }
    @GameTest(template = "vide", batch = "rayon2", timeoutTicks = 200) public static void le_rubik_tourne_se_melange_et_se_resout(GameTestHelper h) {
        byte[] neuf = Rayon.cube(new net.minecraft.nbt.CompoundTag()), c = neuf; for (Direction d : Direction.values()) { byte[] u = Rayon.tourner(neuf, d, true); int bouge = 0; for (int i = 0; i < 24; i++) if (u[i] != neuf[i]) bouge++; h.assertTrue(bouge == 8, d + " : " + bouge); h.assertTrue(Arrays.equals(Rayon.tourner(u, d, false), neuf), "l'aller-retour"); byte[] q = neuf; for (int i = 0; i < 4; i++) q = Rayon.tourner(q, d, true); h.assertTrue(Arrays.equals(q, neuf), "quatre quarts"); }
        // (R U R' U') six fois : un vrai cube revient ; la face ouest est la droite de qui regarde le nord
        for (int i = 0; i < 6; i++) { c = Rayon.tourner(c, Direction.WEST, true); c = Rayon.tourner(c, Direction.UP, true); c = Rayon.tourner(c, Direction.WEST, false); c = Rayon.tourner(c, Direction.UP, false); h.assertTrue(i == 5 == Rayon.resolu(c), "le tour " + i); }
        // de face, la rangée du haut part à gauche quand le dessus tourne dans le sens des aiguilles
        byte[] u = Rayon.tourner(neuf, Direction.UP, true); for (int i = 0; i < 24; i++) { int[] p = Rayon.place(i); if (p[3] == Direction.NORTH.get3DDataValue() && p[1] == 1) h.assertTrue(u[i] == Direction.WEST.get3DDataValue(), "le nord reçoit " + u[i]); }
        BlockPos P = new BlockPos(2, 1, 2); Posee r = poser(h, P, "essai:rubik-bions", 27, 0, 27, Direction.NORTH); CadreBE b = h.getBlockEntity(P); h.assertTrue(r.on, "neuf, il est résolu"); b.impulsion(r, 5); h.assertTrue(!r.on && !Rayon.resolu(Rayon.cube(r.reglage)), "pas mélangé"); byte[] m = Rayon.cube(r.reglage); h.runAfterDelay(30, () -> { h.assertTrue(Arrays.equals(m, Rayon.cube(r.reglage)), "il se remélange seul"); h.succeed(); });
    }
}
