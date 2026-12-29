package nexus;

import com.google.gson.*;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.*;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.gametest.*;
import nexus.scene.Contour;

/** Une faille : son contour, ce que l'univers interdit, et où elle s'ouvre (docs/FAILLES.md). */
@GameTestHolder("nexus")
@PrefixGameTestTemplate(false)
public class EssaisFaille {
    @GameTest(template = "grand") public static void contour_de_faille(GameTestHelper h) {
        for (long g = 0; g < 400; g++) {
            Contour c = Contour.lire(Contour.faille(g)), d = Contour.lire(Contour.faille(g)); h.assertTrue(c != null, "graine " + g + " : pas de contour"); h.assertTrue(java.util.Arrays.equals(c.a(1, null), d.a(1, null)), "graine " + g + " : deux formes différentes");
            h.assertTrue(c.haut > 1.9 && c.haut < 3.2 && c.moitie > .5 && c.moitie < 1.6, "graine " + g + " : " + c.moitie + " × " + c.haut); h.assertTrue(c.a(1, null).length / 2 <= Contour.MAX, "trop de points");
        }
        h.assertTrue(!java.util.Arrays.equals(Contour.lire(Contour.faille(1)).a(1, null), Contour.lire(Contour.faille(2)).a(1, null)), "toutes pareilles");
        h.assertTrue(Contour.lire("-1,0 1,0 1,2 -1,2") != null, "un carré"); h.assertTrue(Contour.lire("-1,0 1,2 1,0 -1,2") == null, "un nœud passe"); h.assertTrue(Contour.lire("-1,0 1,0") == null, "deux points passent"); h.assertTrue(Contour.lire("-1,0 NaN,0 1,2") == null, "NaN passe"); h.assertTrue(Contour.lire("x".repeat(5000)) == null, "trop long passe"); h.succeed();
    }
    private static Failles.Regle regle(String s) { return Failles.Regle.lire(JsonParser.parseString(s).getAsJsonObject()); }
    @GameTest(template = "grand") public static void faille_interdite(GameTestHelper h) {
        Failles.Regle avant = Failles.regle; String d = Acces.nom(h.getLevel()); try {
            h.assertTrue(regle("{}").oui(), "permise au départ"); Failles.regle = regle("{\"failles\": false}"); h.assertTrue(Failles.interdite(h.getLevel(), 0, 0), "tout l'univers");
            Failles.regle = regle("{\"failles\": {\"interdites\": [\"" + d + "\"]}}"); h.assertTrue(Failles.interdite(h.getLevel(), 9, 9), "toute la dimension"); Failles.regle = regle("{\"failles\": {\"interdites\": [\"ailleurs:la\"]}}"); h.assertTrue(!Failles.interdite(h.getLevel(), 9, 9), "une autre dimension");
            Failles.regle = regle("{\"failles\": {\"interdites\": [{\"dimension\": \"" + d + "\", \"x\": 100, \"z\": 0, \"rayon\": 20}]}}"); h.assertTrue(Failles.interdite(h.getLevel(), 90, 5) && !Failles.interdite(h.getLevel(), 70, 0), "la zone");
            boolean non = false; try { regle("{\"failles\": {\"contour\": \"-1,0 1,2 1,0 -1,2\"}}"); } catch (IllegalStateException e) { non = true; } h.assertTrue(non, "un contour qui se croise est accepté");
        } finally { Failles.regle = avant; } h.succeed();
    }
    @GameTest(template = "grand") public static void place_de_faille(GameTestHelper h) {
        var l = h.getLevel(); for (int x = 1; x < 13; x++) for (int z = 1; z < 13; z++) for (int y = 1; y < 6; y++) h.setBlock(new BlockPos(x, y, z), y == 1 ? Blocks.STONE : Blocks.AIR);
        var j = h.makeMockServerPlayerInLevel(); j.setGameMode(GameType.CREATIVE); Vec3 p = h.absoluteVec(new Vec3(6.5, 2, 3.5)); j.moveTo(p.x, p.y, p.z, 0, 0); j.setOnGround(true); try {
            Failles.Lieu q = Failles.place(l, j); h.assertTrue(q != null && Math.abs(q.ou().z - p.z - 2.6) < .05 && Math.abs(q.ou().x - p.x) < .05, "pas droit devant : " + q);
            for (int x = 5; x < 9; x++) for (int y = 2; y < 5; y++) h.setBlock(new BlockPos(x, y, 5), Blocks.STONE); q = Failles.place(l, j); h.assertTrue(q != null && Math.abs(q.ou().x - p.x) > .5, "elle ne cherche pas à côté du mur : " + q);
            for (int x = 5; x < 8; x++) for (int z = 2; z < 5; z++) for (int y = 2; y < 5; y++) if (x != 6 || z != 3) h.setBlock(new BlockPos(x, y, z), Blocks.STONE); h.assertTrue(Failles.place(l, j) == null, "dans un trou d'un bloc, elle s'ouvre");
        } finally { l.getServer().getPlayerList().remove(j); } h.succeed();
    }
}
