package nexus;

import net.minecraft.core.*;
import net.minecraft.gametest.framework.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.*;

/** L'imprimante en cubion et l'acier : le plateau part avec la poutre et revient, une arête en moins coupe ce qu'elle reliait. */
@GameTestHolder("nexus")
@PrefixGameTestTemplate(false)
public class EssaisAcier {
    private static final BlockPos P = new BlockPos(2, 1, 2);
    private static CadreBE poser(GameTestHelper h, String id) { Ensemble e = Ensembles.tous().get("essai:" + id).ensemble(); h.assertTrue(e.poser(h.getLevel(), h.absolutePos(P), x -> {}), id + " : pas la place"); return h.getBlockEntity(P); }
    private static Posee la(CadreBE c, String id) { return c.poses().stream().filter(p -> p.pose.id().equals("essai:" + id)).findFirst().orElseThrow(() -> new GameTestAssertException("pas de " + id)); }
    @GameTest(template = "vide", batch = "acier1", timeoutTicks = 160) public static void le_plateau_avance_avec_la_poutre(GameTestHelper h) {
        CadreBE c = poser(h, "imprimante-cubion"); var l = h.getLevel(); ServerPlayer j = h.makeMockServerPlayerInLevel(); j.setGameMode(GameType.SURVIVAL); Vec3 v = h.absoluteVec(Vec3.atBottomCenterOf(P.north())); j.setPos(v.x, v.y, v.z);
        Posee t = la(c, "tete"), lit = la(c, "plateau-224"), poutre = la(c, "poutre-448"); var u = new Imprimante.Bloc(l, h.absolutePos(P), t.pose); int[] m = u.portee(); h.assertTrue(m != null && m[0] == 220 && m[1] == 220, "la poutre ne la porte pas");
        BlockPos g = h.absolutePos(new BlockPos(0, 1, 0)); h.setBlock(new BlockPos(0, 1, 0), Registre.ELEC.get(Courant.Genre.GENERATEUR).get()); Courant k = Courant.de(l); k.poser(g, Courant.Genre.GENERATEUR); k.remplir(l, g, 400_000);
        h.startSequence().thenExecuteAfter(3, () -> { String non = k.relier(g, h.absolutePos(P)); h.assertTrue(non == null, "câble : " + non); })
        .thenExecuteAfter(4, () -> { String non = Imprimante.lancer(j, u, "essai:plaque-128", 0); h.assertTrue(non == null, "refus : " + non); CompoundTag i = t.reglage.getCompound("imp"); h.assertTrue(lit.reglage.getBoolean("bouge") && poutre.reglage.getBoolean("bouge") && Posee.de(i.getCompound("lit")).pose.equals(lit.pose), "le plateau ne part pas"); i.putInt("fait", i.getInt("duree") - 10); })
        .thenExecuteAfter(30, () -> { Posee s = la(c, "plaque-128"); h.assertTrue(s.pose.mm(Direction.Axis.Y) == lit.pose.mmMax(Direction.Axis.Y), "pas sur le plateau"); h.assertFalse(lit.reglage.contains("bouge") || poutre.reglage.contains("bouge") || t.reglage.contains("imp"), "il ne revient pas"); j.server.getPlayerList().remove(j); h.succeed(); });
    }
    @GameTest(template = "vide", timeoutTicks = 60) public static void une_arete_en_moins_coupe_la_cage(GameTestHelper h) {
        CadreBE c = poser(h, "cubion-acier"); Posee bouton = la(c, "bion-bouton"), lampe = la(c, "lampe"); h.startSequence().thenExecuteAfter(4, () -> {
            h.assertTrue(c.relies(bouton).size() == c.poses().size() && c.poses().size() == 23, "la cage ne tient pas : " + c.relies(bouton).size() + " sur " + c.poses().size()); h.assertTrue(lampe.brille(), "la lampe ne reçoit rien");
            Posee a = c.poses().stream().filter(p -> p.pose.id().endsWith("arete-goupilles") && p.pose.min(Direction.Axis.Y) == 7 && p.pose.min(Direction.Axis.Z) == 28 && p.pose.dim(Direction.Axis.X) == 6).findFirst().orElseThrow(); var s = c.retirerSeule(a); h.assertTrue(s.getCount() == 1, "l'arête"); h.assertFalse(c.relies(lampe).stream().anyMatch(n -> n.p() == la(c, "batterie")), "sans l'arête, elle est encore reliée");
        }).thenExecuteAfter(6, () -> { h.assertFalse(lampe.brille(), "elle brille sans courant"); h.succeed(); });
    }
}
