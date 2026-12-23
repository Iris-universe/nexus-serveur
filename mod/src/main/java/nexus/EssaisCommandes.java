package nexus;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.gametest.framework.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.gametest.*;
import nexus.Programme.Sorte;

/** Les contrôles : la main dessus, et ce qui est clipsé avec obéit. */
@GameTestHolder("nexus")
@PrefixGameTestTemplate(false)
public class EssaisCommandes {
    private static final int NORD = Rot.de(Direction.NORTH); private static final BlockPos P = new BlockPos(2, 1, 2);
    private static Posee poser(GameTestHelper h, BlockPos ou, String id, int x, int y, int z, int... joules) { if (!(h.getBlockState(ou).getBlock() instanceof CadreBlock)) h.setBlock(ou, Registre.CADRE.get()); CadreBE c = h.getBlockEntity(ou); Pose p = new Pose(id, x, y, z, NORD); CompoundTag t = new CompoundTag(), r = new CompoundTag(); if (joules.length > 0) { r.putInt("J", joules[0]); t.put("r", r); } h.assertTrue(c.ajouter(p, CustomData.of(t)), id + " ne se pose pas"); return c.trouver(p); }
    private static ServerPlayer joueur(GameTestHelper h) { ServerPlayer j = h.makeMockServerPlayerInLevel(); j.setGameMode(GameType.CREATIVE); Vec3 v = h.absoluteVec(Vec3.atBottomCenterOf(P.north())); j.setPos(v.x, v.y, v.z); return j; }
    private static void partir(ServerPlayer j) { j.server.getPlayerList().remove(j); }
    /** Un contrôle sur la façade d'un cubion. u, v : où l'on touche, de gauche à droite et de bas en haut. */
    private static Posee devant(GameTestHelper h, String nom, int x, int y) { poser(h, P, "cubion", 28, 0, 28); Posee c = poser(h, P, "essai:bion-" + nom, x, y, 26); CadreBE b = h.getBlockEntity(P); h.assertTrue(b.relies(c).size() == 2, nom + " n'est pas clipsé au cubion"); return c; }
    private static void toucher(GameTestHelper h, ServerPlayer j, Posee x, double u, double v) { AABB a = x.pose.boite(); Commandes.clic(j, h.getBlockEntity(P), x, new Vec3(a.maxX - u * a.getXsize(), a.minY + v * a.getYsize(), a.minZ)); }

    @GameTest(template = "vide", batch = "commandes1", timeoutTicks = 200) public static void un_curseur_dose_une_vraie_lampe(GameTestHelper h) {
        Posee c = devant(h, "curseur", 29, 3), l = poser(h, P, "essai:lampe", 36, 2, 30); poser(h, P, "essai:batterie", 22, 2, 30, 400_000); CadreBE b = h.getBlockEntity(P); h.assertTrue(b.relies(c).stream().anyMatch(n -> n.p() == l), "la lampe n'est pas reliée"); ServerPlayer j = joueur(h); int[] plein = {0};
        h.startSequence().thenExecuteAfter(10, () -> { h.assertTrue(l.on, "la lampe devrait briller avec sa batterie"); plein[0] = h.getBlockState(P).getValue(CadreBlock.LUMIERE); toucher(h, j, c, .3, .5); }).thenExecuteAfter(10, () -> { int v = c.reglage.getInt("val"), k = h.getBlockState(P).getValue(CadreBlock.LUMIERE); h.assertTrue(Math.abs(v - 25) <= 1, "la valeur : " + v); h.assertTrue(l.on && k > 0 && k < plein[0], "lumière " + k + " sur " + plein[0]); toucher(h, j, c, 0, .5); })
            .thenExecuteAfter(10, () -> { h.assertFalse(l.on, "à zéro, elle brille"); toucher(h, j, c, 1, .5); }).thenExecuteAfter(10, () -> { h.assertTrue(l.on && h.getBlockState(P).getValue(CadreBlock.LUMIERE) == plein[0], "à fond, elle n'est pas revenue"); ((CadreBE) h.getBlockEntity(P)).retirer(c); }).thenExecuteAfter(5, () -> { h.assertFalse(l.reglage.contains("force") || l.reglage.contains("noir"), "elle garde l'ordre d'un curseur parti"); partir(j); }).thenSucceed();
    }
    @GameTest(template = "vide", batch = "commandes1", timeoutTicks = 200) public static void bouton_molette_et_tactile(GameTestHelper h) {
        Posee c = devant(h, "bouton", 31, 3); CadreBE b = h.getBlockEntity(P); Posee cage = b.poses().get(0); ServerPlayer j = joueur(h); toucher(h, j, c, .5, .5); h.assertTrue(cage.on, "le bouton n'allume rien"); Posee[] x = {null};
        h.startSequence().thenExecuteAfter(30, () -> { h.assertFalse(cage.on || c.reglage.getInt("val") != 0, "le bouton reste enfoncé"); b.retirer(c); x[0] = poser(h, P, "essai:bion-tactile", 31, 3, 26); toucher(h, j, x[0], .5, .5); h.assertTrue(cage.on, "tactile : rien"); toucher(h, j, x[0], .5, .5); h.assertTrue(cage.on, "un clic tenu compte deux fois"); }).thenExecuteAfter(30, () -> { h.assertTrue(cage.on, "il devait rester allumé"); toucher(h, j, x[0], .5, .5); h.assertFalse(cage.on, "il ne s'éteint pas"); b.retirer(x[0]); x[0] = poser(h, P, "essai:bion-molette", 31, 3, 26); for (int i = 0; i < 3; i++) Commandes.rouler(j, new Reseau.Rouler(h.absolutePos(P), x[0].pose, 1)); h.assertTrue(x[0].reglage.getInt("val") == 15 && cage.on, "trois crans : " + x[0].reglage); })
            .thenExecuteAfter(10, () -> { toucher(h, j, x[0], .5, .5); h.assertTrue(x[0].reglage.getInt("val") == 0 && !cage.on, "un clic coupe"); }).thenExecuteAfter(10, () -> { toucher(h, j, x[0], .5, .5); h.assertTrue(x[0].reglage.getInt("val") == 15, "un clic remet"); partir(j); }).thenSucceed();
    }
    @GameTest(template = "vide", batch = "commandes2", timeoutTicks = 200) public static void un_joystick_pilote_un_cubion_sur_tuyau(GameTestHelper h) {
        Posee c = devant(h, "joystick", 30, 2); for (int k = 0; k < 2; k++) for (int x = 0; x < 5; x++) h.getLevel().setBlock(h.absolutePos(new BlockPos(x, 1, 4)), TuyauBlock.etat(h.getLevel(), h.absolutePos(new BlockPos(x, 1, 4)), 0), 3); CubionTuyau r = new CubionTuyau(Registre.CUBION_TUYAU.get(), h.getLevel()); r.poserSur(h.absolutePos(new BlockPos(2, 1, 4)), Direction.EAST); r.garnir(1, 2); h.getLevel().addFreshEntity(r); ServerPlayer j = joueur(h);
        h.startSequence().thenExecuteAfter(2, () -> toucher(h, j, c, .5, .9)).thenExecuteAfter(3, () -> { h.assertTrue(r.marche() == 1, "il n'avance pas"); toucher(h, j, c, .5, .9); }).thenExecuteAfter(15, () -> { h.assertTrue(r.marche() == 0, "lâché, il roule encore"); toucher(h, j, c, .95, .5); h.assertTrue(r.tourne() == 1, "il ne tourne pas"); }).thenExecuteAfter(15, () -> { h.assertTrue(r.tourne() == 0, "lâché, il tourne encore"); r.discard(); partir(j); }).thenSucceed();
    }
    @GameTest(template = "vide", batch = "commandes2", timeoutTicks = 200) public static void le_clavier_ecrit_et_parle_aux_programmes(GameTestHelper h) {
        Posee c = devant(h, "clavier", 28, 2); CadreBE b = h.getBlockEntity(P); Pose f = Grille.plaque(Catalogue.bion("face_matrice"), b.poses().get(0).pose, Direction.UP, 0); h.assertTrue(b.ajouter(f), "la matrice"); Posee m = b.trouver(f); ServerPlayer j = joueur(h);
        Plan p = Plan.neuf(32); p.nom = "Écoute K"; for (String s : List.of("xiao_c3", "pogo", "led_rgb")) p.ajouter(s); p.blocs.add(new Plan.Bloc(Sorte.TOUCHE, 10, 0, 0, List.of(1))); p.blocs.add(new Plan.Bloc(Sorte.LUMIERE, 0, 0, 0, List.of())); h.assertTrue(Plan.refus(p) == null, "" + Plan.refus(p)); String k = Plans.inscrire(p, false); Posee[] t = {null};
        for (int x = 28; x < 35; x++) for (int y = 0; y < 7; y++) for (int z = 28; z < 35 && t[0] == null; z++) { Pose q = new Pose(k, x, y, z, NORD); if (b.ajouter(q)) { Posee w = b.trouver(q); if (b.relies(c).stream().anyMatch(n -> n.p() == w)) t[0] = w; else b.retirer(w); } } h.assertTrue(t[0] != null, "le témoin n'est pas relié");
        Commandes.touches(j, new Reseau.Taper(h.absolutePos(P), c.pose, 14)); byte[] o = m.reglage.getByteArray("dessin"); h.assertTrue(m.on && o.length == 64, "rien d'écrit");
        h.startSequence().thenExecuteAfter(5, () -> { h.assertFalse(t[0].brille(), "O n'est pas K"); Commandes.touches(j, new Reseau.Taper(h.absolutePos(P), c.pose, 10)); h.assertTrue(c.reglage.getString("mot").equals("OK") && !Arrays.equals(o, m.reglage.getByteArray("dessin")), "écrit : " + c.reglage); }).thenExecuteAfter(5, () -> { h.assertTrue(t[0].brille(), "K ne l'allume pas"); Commandes.touches(j, new Reseau.Taper(h.absolutePos(P), c.pose, Commandes.ENTREE)); h.assertTrue(b.poses().get(0).on && c.reglage.getString("mot").isEmpty(), "entrée"); Commandes.touches(j, new Reseau.Taper(h.absolutePos(P), c.pose, 99)); partir(j); }).thenSucceed();
    }
    @GameTest(template = "vide", batch = "commandes3", timeoutTicks = 100) public static void le_doigt_et_la_touche(GameTestHelper h) {
        Posee c = devant(h, "trackpad", 30, 2); ServerPlayer j = joueur(h); toucher(h, j, c, .8, .3); h.assertTrue(c.reglage.getInt("val") == 80 && c.reglage.getInt("y") == 30, "le doigt : " + c.reglage); CadreBE b = h.getBlockEntity(P); h.assertTrue(h.getBlockState(P).getAnalogOutputSignal(h.getLevel(), h.absolutePos(P)) == 12, "le comparateur"); b.retirer(c);
        Posee t = poser(h, P, "essai:bion-touche", 31, 3, 26); Commandes.rouler(j, new Reseau.Rouler(h.absolutePos(P), t.pose, -1)); h.assertTrue(Commandes.texte(t).equals("9"), "la lettre : " + Commandes.texte(t)); toucher(h, j, t, .5, .5); h.assertTrue(b.poses().get(0).on, "la touche n'allume rien"); partir(j); h.succeed();
    }
}
