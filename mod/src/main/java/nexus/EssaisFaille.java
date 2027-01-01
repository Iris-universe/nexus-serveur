package nexus;

import com.google.gson.*;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.*;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.gametest.*;
import nexus.scene.*;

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
    /** Un trou de ver (docs/TROU-DE-VER.md) : entrer de face ne tourne pas ; revenir par le même point ramène au même endroit, tourné pareil ; on s'éloigne en sortant. */
    @GameTest(template = "grand") public static void passage_de_ver(GameTestHelper h) {
        var r = new java.util.Random(7); for (int i = 0; i < 400; i++) {
            org.joml.Vector3d a = new org.joml.Vector3d(r.nextDouble() * 9, 60, 3), b = new org.joml.Vector3d(-4, 90, r.nextDouble() * 9); double la = r.nextDouble() * 360 - 180, lb = r.nextDouble() * 360 - 180, t = r.nextDouble() * 7, y = i < 200 ? 0 : r.nextDouble() * 1.6 - .8; org.joml.Vector3d n = new org.joml.Vector3d(Math.sin(t), y, Math.cos(t)).normalize();
            var p = Trou.passage(a, la, b, lb, n, 1.2); h.assertTrue(Math.abs(p.tour().determinant() - 1) < 1e-5, "pas une rotation"); var dedans = p.sens(-n.x, -n.y, -n.z); var s = new org.joml.Vector3d(p.sortie()).sub(b).normalize(); h.assertTrue(dedans.dot(s) > .9999, "entré droit, il ne ressort pas droit"); h.assertTrue(Math.abs(s.y - n.y) < 1e-5, "la hauteur change");
            var q = Trou.passage(b, lb, a, la, s, 1.2); var x = new org.joml.Vector3d(a).fma(1.2, n).add(.1, .05, -.2); h.assertTrue(q.point(p.point(x)).distance(x) < 1e-4, "l'aller-retour ne ramène pas"); float[] v = p.regard(33, 10), w = q.regard(v[0], v[1]); h.assertTrue(y != 0 || Math.abs(net.minecraft.util.Mth.wrapDegrees(w[0] - 33)) < .01 && Math.abs(w[1] - 10) < .01, "le regard ne revient pas : " + w[0] + " " + w[1]);
        }
        org.joml.Vector3d o = new org.joml.Vector3d(), face = new org.joml.Vector3d(0, 0, 1); float[] v = Trou.passage(o, 0, o, 0, face, 1).regard(180, 5); h.assertTrue(Math.abs(net.minecraft.util.Mth.wrapDegrees(v[0] - 180)) < .01 && Math.abs(v[1] - 5) < .01, "de face, ça tourne");
        h.assertTrue(Trou.entre(o, 1, new org.joml.Vector3d(0, 0, 3), new org.joml.Vector3d(0, 0, .5)) != null, "il n'entre pas"); h.assertTrue(Trou.entre(o, 1, new org.joml.Vector3d(0, 0, 3), new org.joml.Vector3d(0, 0, -3)) != null, "trop vite, il passe au travers"); h.assertTrue(Trou.entre(o, 1, new org.joml.Vector3d(0, 0, .5), new org.joml.Vector3d(0, 0, 3)) == null, "sortir compte comme entrer"); h.assertTrue(Trou.entre(o, 1, new org.joml.Vector3d(-3, 0, 1.1), new org.joml.Vector3d(3, 0, 1.1)) == null, "passer à côté compte");
        h.assertTrue(Trou.bon("ver:12:1.20") && Trou.bon(Trou.neuf(5)) && !Trou.bon("ver:x") && !Trou.bon("ver:1:99") && !Trou.bon("ver:1:NaN") && !Trou.bon("ver:1:1:1") && !Trou.bon("faille:1"), "formes"); h.assertTrue(Contour.lire("ver:12:1.20") != null, "pas de cercle"); h.succeed();
    }
    @GameTest(template = "grand") public static void ouverture_de_faille(GameTestHelper h) {
        Failles.Regle avant = Failles.regle; Adresse ici = new Adresse("", "minecraft:the_nether", 0, 0, 0, ""), loin = new Adresse("personne", "minecraft:overworld", 0, 0, 0, ""); try {
            Failles.regle = regle("{}"); h.assertTrue(Failles.forme(ici, "ver:7", .95f).equals("ver:7:0.95"), "un trou de ver"); h.assertTrue(Failles.forme(ici, "faille:7", 1).equals("faille:7"), "un jeu qui ne sait pas garde la déchirure"); h.assertTrue(Failles.forme(loin, "ver:7", 1).equals("faille:7"), "un voisin qui ne sait pas");
            Failles.regle = regle("{\"failles\": {\"ouverture\": \"déchirure\"}}"); h.assertTrue(Failles.forme(ici, "ver:7", 1).equals("faille:7"), "l'univers préfère la déchirure"); boolean non = false; try { regle("{\"failles\": {\"ouverture\": \"porte\"}}"); } catch (IllegalStateException e) { non = true; } h.assertTrue(non, "une ouverture inconnue passe");
        } finally { Failles.regle = avant; } h.succeed();
    }
}
