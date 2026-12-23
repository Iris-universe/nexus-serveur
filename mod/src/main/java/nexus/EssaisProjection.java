package nexus;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.gametest.framework.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.gametest.*;

/** Le projecteur : ce qu'il éclaire vraiment, ce qui l'arrête, et le terrain qu'il fait. */
@GameTestHolder("nexus")
@PrefixGameTestTemplate(false)
public class EssaisProjection {
    private static final int NORD = Rot.de(Direction.NORTH);
    private static final Pose CUBE = new Pose("cubion", 28, 28, 28, NORD);
    private static Pose face(Direction d) { return Grille.plaque(Catalogue.bion("essai:face-projecteur"), CUBE, d, 0); }
    private static CadreBE poser(GameTestHelper h, BlockPos p, Pose... l) { h.setBlock(p, Registre.CADRE.get()); CadreBE b = h.getBlockEntity(p); for (Pose q : l) h.assertTrue(b.ajouter(q), "ne se pose pas : " + q); return b; }
    private static Projection.Foyer foyer(GameTestHelper h, BlockPos p, Direction d) { Projection.Foyer f = Projection.de(h.absolutePos(p), face(d)); h.assertTrue(f != null, "pas un projecteur"); return f; }
    private static boolean pres(double a, double b) { return Math.abs(a - b) < .01; }

    @GameTest(template = "vide", batch = "projection") public static void la_lumiere_se_pose_sur_le_relief(GameTestHelper h) {
        BlockPos P = new BlockPos(2, 2, 4), o = h.absolutePos(BlockPos.ZERO); poser(h, P, CUBE, face(Direction.NORTH)); for (int x = 0; x < 5; x++) for (int y = 1; y < 5; y++) h.setBlock(new BlockPos(x, y, 0), Blocks.STONE); h.setBlock(new BlockPos(2, 2, 2), Blocks.STONE_SLAB);
        var f = foyer(h, P, Direction.NORTH); h.assertTrue(pres(f.d().z, -1) && pres(f.v().y, 1) && pres(f.u().x, 1), "axes : " + f); var l = h.getLevel(); h.assertTrue(pres(f.o().z, o.getZ() + 4.4375 - .002), "l'objectif : " + f.o().z);
        var t = new Projection.Terrain(l, f, Map.of()); h.assertFalse(t.vide, "rien d'éclairé");
        var haut = t.eclaire(500, 300); h.assertTrue(haut != null && haut.cote() == Direction.SOUTH && pres(haut.p().z, o.getZ() + 1), "le mur : " + haut);
        var bas = t.eclaire(500, 700); h.assertTrue(bas != null && pres(bas.p().z, o.getZ() + 3) && bas.cote() == Direction.SOUTH, "la dalle devant arrête la lumière : " + bas);
        var sol = Projection.rayon(l, f.o(), f.rayon(0, -1), 8); h.assertTrue(sol != null, "le bas de l'image"); 
        // le verre la laisse passer, la pierre non
        h.setBlock(new BlockPos(2, 2, 3), Blocks.GLASS); h.assertTrue(pres(new Projection.Terrain(l, f, Map.of()).eclaire(500, 300).p().z, o.getZ() + 1), "le verre l'arrête"); h.setBlock(new BlockPos(2, 2, 3), Blocks.STONE); h.assertTrue(pres(new Projection.Terrain(l, f, Map.of()).eclaire(500, 300).p().z, o.getZ() + 4), "la pierre la laisse passer");
        // un point du monde revient à sa place dans l'image
        double[] v = f.voir(haut.p()); h.assertTrue(pres(v[0], t.vue.s(500)) && pres(v[1], t.vue.t(300)), "aller et retour"); h.succeed();
    }
    @GameTest(template = "vide", batch = "projection") public static void un_trou_et_il_revient_au_bord(GameTestHelper h) {
        // un mur à gauche seulement ; à droite la lumière se perd (le plafond du banc est loin)
        BlockPos P = new BlockPos(2, 1, 2); poser(h, P, CUBE, face(Direction.UP)); for (int x = 0; x < 3; x++) for (int z = 0; z < 5; z++) h.setBlock(new BlockPos(x, 4, z), Blocks.STONE); var l = h.getLevel(); var f = foyer(h, P, Direction.UP); var t = new Projection.Terrain(l, f, Map.of()); h.assertFalse(t.vide, "vide");
        int la = 0, non = 0; for (int i = 0; i <= 10; i++) for (int j = 0; j <= 10; j++) { double[] r = t.rentrer(i * 100, j * 100); if (t.eclaire(i * 100, j * 100) != null) { la++; h.assertTrue(r == null, "bougé pour rien"); } else { non++; h.assertTrue(r != null && t.eclaire(r[0], r[1]) != null, "pas ramené : " + Arrays.toString(r)); } } h.assertTrue(la > 20 && non > 20, la + " " + non);
        // l'endroit le plus près de quelqu'un : du côté où il est
        AABB qui = new AABB(h.absoluteVec(new Vec3(.2, 2, 2.5)), h.absoluteVec(new Vec3(.8, 3.8, 3.1))); double[] c = t.pres(qui); var ou = t.eclaire(c[0], c[1]); h.assertTrue(ou != null, "nulle part"); double d = qui.distanceToSqr(ou.p()); for (int i = 0; i <= 20; i++) for (int j = 0; j <= 20; j++) { var q = t.eclaire(i * 50, j * 50); if (q != null) h.assertTrue(qui.distanceToSqr(q.p()) > d - .02, "un endroit plus près : " + q + " " + ou); }
        h.assertTrue(t.nettete(ou) > 0, "invisible"); h.assertTrue(new Projection.Terrain(l, foyer(h, P, Direction.EAST), Map.of()) != null, ""); h.succeed();
    }
    @GameTest(template = "vide", batch = "projection") public static void deux_qui_se_recouvrent_un_seul_terrain(GameTestHelper h) {
        BlockPos A = new BlockPos(1, 2, 4), B = new BlockPos(2, 2, 4), C = new BlockPos(4, 2, 4); for (int x = 0; x < 5; x++) for (int y = 1; y < 5; y++) h.setBlock(new BlockPos(x, y, 0), Blocks.STONE); var l = h.getLevel(); var a = foyer(h, A, Direction.NORTH); Map<Projection.Source, Projection.Foyer> m = new LinkedHashMap<>(); m.put(new Projection.Source(h.absolutePos(B), face(Direction.NORTH), 0), foyer(h, B, Direction.NORTH));
        var seul = new Projection.Terrain(l, a, Map.of()); var deux = new Projection.Terrain(l, a, m); h.assertTrue(deux.autres.size() == 1 && deux.vue.s1() > seul.vue.s1() + .3 && pres(deux.vue.s0(), seul.vue.s0()), "terrain : " + seul.vue + " " + deux.vue); h.assertTrue(deux.eclaire(980, 500) != null, "le bout du deuxième");
        // un mur entre les deux : chacun chez soi
        for (int z = 1; z < 5; z++) for (int y = 1; y < 5; y++) h.setBlock(new BlockPos(3, y, z), Blocks.STONE); m.clear(); m.put(new Projection.Source(h.absolutePos(C), face(Direction.NORTH), 0), foyer(h, C, Direction.NORTH)); h.assertTrue(new Projection.Terrain(l, a, m).autres.isEmpty(), "à travers le mur"); h.succeed();
    }
    @GameTest(template = "vide", batch = "projection", timeoutTicks = 100) public static void il_s_allume_s_eteint_et_consomme(GameTestHelper h) {
        BlockPos P = new BlockPos(2, 1, 2); Pose f = new Pose("essai:face-projecteur", 24, 0, 24, NORD); CadreBE b = poser(h, P, new Pose("cubion", 24, 0, 24, NORD), f); CompoundTag t = new CompoundTag(), r = new CompoundTag(); r.putInt("J", 400_000); t.put("r", r);
        h.startSequence().thenExecuteAfter(4, () -> { h.assertFalse(b.trouver(f).on, "allumé sans courant"); h.assertTrue(b.ajouter(new Pose("essai:batterie", 32, 0, 24, NORD), CustomData.of(t)), "batterie"); })
        .thenExecuteAfter(6, () -> { h.assertTrue(b.trouver(f).on, "éteint avec du courant"); var a = Nid.appareils(h.getLevel()).stream().filter(x -> x.p().distanceTo(Vec3.atCenterOf(h.absolutePos(P))) < 1).toList(); h.assertTrue(a.size() == 1 && a.get(0).radio() && a.get(0).projos().size() == 1 && a.get(0).vitrine() == null, "nid : " + a); var c = a.get(0).ecrire(); h.assertTrue(Nid.Appareil.lire(c).ecrire().equals(c), "ne se relit pas pareil"); Automate.regler(b, b.trouver(f), false); })
        .thenExecuteAfter(6, () -> { h.assertFalse(b.trouver(f).on, "le clic ne l'éteint pas"); Automate.regler(b, b.trouver(f), true); }).thenExecuteAfter(6, () -> { h.assertTrue(b.trouver(f).on, "le clic ne le rallume pas"); h.succeed(); });
    }
}
