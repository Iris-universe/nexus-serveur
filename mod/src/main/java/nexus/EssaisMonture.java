package nexus;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.gametest.framework.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.*;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.gametest.*;

/** Les vérifications du montage à la main : ce qu'on met, ce qui tient, ce qui passe, et « tout poser ». */
@GameTestHolder("nexus")
@PrefixGameTestTemplate(false)
public class EssaisMonture {
    private static final BlockPos P = new BlockPos(2, 1, 2); private static final int NORD = Rot.de(Direction.NORTH);
    private static ServerPlayer joueur(GameTestHelper h) { ServerPlayer j = h.makeMockServerPlayerInLevel(); j.setGameMode(GameType.SURVIVAL); j.getInventory().clearContent(); Vec3 v = h.absoluteVec(Vec3.atBottomCenterOf(P.north())); j.setPos(v.x, v.y, v.z); return j; }
    private static Item o(String s) { return Registre.PIECES.get(s).get(); }
    private static CompoundTag etat(int n, int e) { CompoundTag r = new CompoundTag(); int[] m = new int[n]; Arrays.fill(m, e); r.putIntArray("mon", m); return r; }
    private static final int SANS_FILS = Monture.TOUT & ~Monture.FILS;

    /** Établi → montage à la main → le deuxième d'un seul geste. */
    @GameTest(template = "vide") public static void on_monte_un_connecteur_a_la_main(GameTestHelper h) {
        ServerPlayer j = joueur(h); Plan p = Plan.neuf(48); p.nom = "Coque à monter " + h.absolutePos(P).asLong(); p.couleurs[2] = (int) (h.getLevel().getGameTime() & 0xFFFFFF); h.assertTrue(p.ajouter("xiao_s3"), "puce"); j.getInventory().add(new ItemStack(o("coque"), 8)); j.getInventory().add(new ItemStack(o("xiao_s3"), 2));
        h.assertTrue(Etabli.fabriquer(j, p, 1) == null, "pas fabriqué"); int c = -1; for (int i = 0; i < 9; i++) if (j.getInventory().getItem(i).is(Registre.PIECE.get())) c = i; h.assertTrue(c >= 0, "pas de bion"); j.getInventory().selected = c; ItemStack s = j.getMainHandItem(); var b = Catalogue.bion(((BionItem) s.getItem()).id(s));
        h.assertTrue(Monture.compte(s)[0] == 0 && Monture.compte(s)[1] == 6, "neuf : " + Arrays.toString(Monture.compte(s))); String non = Monture.un(j, s, b, 0, 0, true); h.assertTrue(("" + non).contains("Il te faut"), "plaque gratuite : " + non); h.assertTrue("La plaque d'abord".equals(Monture.un(j, s, b, 0, 1, true)), "aimant sans plaque"); h.assertTrue(("" + Monture.tout(j, s, b)).contains("à la main"), "tout poser sans rien avoir monté");
        j.getInventory().add(new ItemStack(o("connecteur"), 6)); j.getInventory().add(new ItemStack(o("aimant_5"), 24)); j.getInventory().add(new ItemStack(o("vis_m2"), 24)); for (int bit = 0; bit < 9; bit++) { non = Monture.un(j, s, b, 0, bit, true); h.assertTrue(non == null, Monture.nom(bit) + " : " + non); }
        h.assertTrue(Etabli.compter(j, o("connecteur")) == 5 && Etabli.compter(j, o("aimant_5")) == 20 && Etabli.compter(j, o("vis_m2")) == 20, "pas le compte"); h.assertTrue("".equals(Monture.un(j, s, b, 0, 3, true)) && Etabli.compter(j, o("aimant_5")) == 20, "deux aimants dans un trou"); h.assertTrue(("" + Monture.un(j, s, b, 0, 9, true)).contains("fer"), "soudé sans fer");
        // enlever rend la pièce ; la plaque tient tant qu'il reste une vis
        h.assertTrue(Monture.un(j, s, b, 0, 5, false) == null && Etabli.compter(j, o("vis_m2")) == 21 && ("" + Monture.un(j, s, b, 0, 0, false)).contains("Enlève"), "démonter"); h.assertTrue(Monture.un(j, s, b, 0, 5, true) == null, "remettre");
        h.setBlock(P, Registre.CADRE.get()); CadreBE k = h.getBlockEntity(P); for (Pose q : List.of(new Pose("essai:tapis", 16, 0, 8, NORD), new Pose("essai:fer", 16, 0, 20, NORD), new Pose("face_batterie", 24, 0, 20, NORD))) h.assertTrue(k.ajouter(q), q.id());
        for (int bit = 9; bit < 12; bit++) { non = Monture.un(j, s, b, 0, bit, true); h.assertTrue(non == null, "souder : " + non); } h.assertTrue(Monture.compte(s)[0] == 1, "un de fini");
        non = Monture.tout(j, s, b); h.assertTrue(non == null && Monture.compte(s)[1] == 0 && !Monture.reglage(s).contains("mon"), "tout poser : " + non + " " + s.getComponents()); h.assertTrue(Etabli.compter(j, o("connecteur")) + Etabli.compter(j, o("aimant_5")) + Etabli.compter(j, o("vis_m2")) == 0, "il en reste, ou il en a pris trop");
        // le suivant, d'une autre couleur : d'un seul geste
        Plan q = p.copie(); q.couleurs[2] ^= 0x10101; h.assertTrue(Etabli.fabriquer(j, q, 1) == null, "le deuxième"); ItemStack d = ItemStack.EMPTY; for (ItemStack x : j.getInventory().items) if (Monture.compte(x)[1] == 6) d = x; h.assertTrue(!d.isEmpty() && Monture.connu(j, ((BionItem) d.getItem()).id(d)), "il ne se souvient pas"); j.server.getPlayerList().remove(j); h.succeed();
    }
    /** Pas soudé : pas de courant. Une plaque sans aimants : ne tient pas. Une vis en moins : tient, puis tombe à la première secousse. */
    @GameTest(template = "vide") public static void mal_monte_ca_tient_mal(GameTestHelper h) {
        Pose g = new Pose("essai:bion-64", 20, 20, 20, NORD), c = new Pose("essai:bion-64", 24, 20, 20, NORD); int n = g.bion().connecteurs().size(); Posee bon = new Posee(g);
        h.assertTrue(Connecteur.lies(bon, new Posee(c, etat(n, Monture.TOUT)), null), "monté, pas relié"); h.assertFalse(Connecteur.lies(bon, new Posee(c, etat(n, SANS_FILS)), null), "pas soudé, et le courant passe"); h.assertFalse(Connecteur.lies(bon, new Posee(c, etat(n, Monture.FILS | 1)), null), "sans vis ni aimants, et relié");
        var pres = new Pose("essai:bion-64", 25, 20, 20, NORD); BlockPos q = h.absolutePos(P); h.assertTrue(Connecteur.appeler(q, List.of(bon), pres, etat(n, SANS_FILS)) != null && Connecteur.appeler(q, List.of(bon), pres, etat(n, 1)) == null && Connecteur.appeler(q, List.of(bon), pres, etat(n, 0)) == null, "les aimants");
        h.setBlock(P, Registre.CADRE.get()); CadreBE b = h.getBlockEntity(P); int mou = Monture.TOUT & ~(1 << 6); for (var x : List.of(List.of(new Posee(g)), List.of(new Posee(c, etat(n, mou))), List.of(new Posee(new Pose("essai:bion-64", 16, 20, 20, NORD))), List.of(new Posee(new Pose("essai:bion-64", 50, 0, 50, NORD), etat(n, mou))))) h.assertTrue(b.ajouter(x), "poser");
        h.assertTrue((b.ecoute() & 32) != 0 && b.getListener().getListenerRadius() >= 3, "il ne sent pas les secousses"); h.getLevel().gameEvent(null, GameEvent.HIT_GROUND, Vec3.atCenterOf(q));
        h.runAfterDelay(4, () -> { h.assertTrue(b.poses().size() == 3 && b.trouver(c) == null, "la mal vissée devait tomber, elle seule : " + b.poses().stream().map(x -> x.pose).toList()); var l = h.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(q).inflate(2)); h.assertTrue(l.size() == 1 && Monture.reglage(l.get(0).getItem()).contains("mon"), "elle a perdu son montage : " + l); l.get(0).discard(); h.succeed(); });
    }
}
