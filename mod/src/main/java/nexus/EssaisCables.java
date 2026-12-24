package nexus;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.gametest.framework.*;
import net.minecraft.nbt.*;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.neoforged.neoforge.gametest.*;

/** Les câbles de données et leur testeur, la bobine, le sens unique. */
@GameTestHolder("nexus")
@PrefixGameTestTemplate(false)
public class EssaisCables {
    private static final int NORD = Rot.de(Direction.NORTH), SUD = Rot.de(Direction.SOUTH); private static final BlockPos A = new BlockPos(1, 1, 1), B = new BlockPos(3, 1, 1), C = new BlockPos(1, 1, 3);
    private static Pose p(String id, int x, int y, int z, int rot) { return new Pose("essai:" + id, x, y, z, rot); }
    private static CustomData r(String snbt) { try { CompoundTag t = new CompoundTag(); t.put("r", TagParser.parseTag(snbt)); return CustomData.of(t); } catch (Exception e) { throw new IllegalStateException(e); } }
    private static CadreBE bloc(GameTestHelper h, BlockPos p) { if (!(h.getBlockState(p).getBlock() instanceof CadreBlock)) h.setBlock(p, Registre.CADRE.get()); return h.getBlockEntity(p); }
    private static Posee met(GameTestHelper h, BlockPos p, Pose q, String reglage) { CadreBE b = bloc(h, p); h.assertTrue(b.ajouter(q, r(reglage)), "ne se pose pas : " + q); return b.trouver(q); }
    /** Un bout de câble dans la i-ème prise de cette pièce. */
    private static Posee brancher(GameTestHelper h, BlockPos p, Posee prise, String cable, int i, String reglage) { var b = new Pose("essai:" + cable, 0, 0, 0, NORD).bion(); CadreBE c = bloc(h, p); var l = Montage.places(List.of(prise), b); h.assertTrue(l.size() > i, cable + " ne va pas dans " + prise.pose); return met(h, p, Montage.monter(b, l.get(i), 0), reglage); }
    private static CadreBE be(GameTestHelper h, BlockPos p) { return h.getBlockEntity(p); }
    private static String clef(String nom, int nature) { String de = nom + Long.toString(System.nanoTime(), 36) + "-"; for (int i = 0; ; i++) if (Liaison.nature(de + i) == nature) return de + i; }

    @GameTest(template = "vide", timeoutTicks = 100) public static void un_cable_relie_deux_prises(GameTestHelper h) {
        Posee pa = met(h, A, p("prise-rj45", 30, 0, 30, NORD), "{}"), pb = met(h, B, p("prise-rj45", 30, 0, 30, NORD), "{}"), pc = met(h, C, p("prise-rj45", 30, 0, 30, NORD), "{}"); Posee a = brancher(h, A, pa, "cable-rj45", 0, "{}"); h.assertFalse(a.reglage.contains("bout"), "un seul bout, déjà relié"); Posee b = brancher(h, B, pb, "cable-rj45", 0, "{}");
        h.assertTrue(a.reglage.getString("paire").length() > 2 && a.reglage.getString("paire").equals(b.reglage.getString("paire")), "les deux bouts ne se trouvent pas"); h.assertTrue(a.reglage.getIntArray("bout").length == 6 && b.reglage.getIntArray("bout").length == 6, "le câble ne se dessine pas");
        h.assertTrue(Montage.places(List.of(pa), new Pose("essai:cable-hdmi", 0, 0, 0, NORD).bion()).isEmpty(), "un HDMI entre dans une prise Ethernet"); ItemStack[] s = {null};
        h.startSequence().thenExecuteAfter(3, () -> be(h, A).impulsion(pa, 20)).thenExecuteAfter(5, () -> { h.assertTrue(pb.on, "rien au bout du câble"); h.assertFalse(pc.on, "une prise sans câble"); s[0] = be(h, B).retirerSeule(b); h.assertFalse(a.reglage.contains("bout"), "débranché, il se dessine encore"); })
        .thenExecuteAfter(30, () -> { be(h, A).impulsion(pa, 20); h.assertTrue(bloc(h, C).ajouter(b.pose, Paquet.de(s[0])), "rebranché ailleurs"); }).thenExecuteAfter(25, () -> { h.assertFalse(pb.on, "débranché, ça passe"); be(h, A).impulsion(pa, 20); }).thenExecuteAfter(5, () -> { h.assertTrue(pc.on, "rebranché ailleurs, rien ne passe"); h.succeed(); });
    }
    @GameTest(template = "vide", timeoutTicks = 60) public static void le_testeur_dit_vert_ou_rouge(GameTestHelper h) {
        Posee t = met(h, A, p("testeur-cables", 20, 0, 30, NORD), "{}"); met(h, A, p("batterie", 28, 0, 30, NORD), "{J:400000}");
        h.startSequence().thenExecuteAfter(3, () -> {
            int[] attendu = {1, 2, 3, 4}; for (int n = 0; n < 4; n++) { String k = "{paire:\"" + clef("testeur-", n) + "\"}"; Posee a = brancher(h, A, t, "cable-tiroir", 0, k); h.assertFalse(t.reglage.contains("verdict"), "jugé sur un bout"); Posee b = brancher(h, A, t, "cable-tiroir", 1, k); h.assertTrue(t.reglage.getInt("verdict") == attendu[n], "nature " + n + " : verdict " + t.reglage.getInt("verdict")); int led = t.reglage.getInt("led"); h.assertTrue(n == 0 ? led == 1 : led >= 3 && led <= 12, "LED : " + led); be(h, A).retirerSeule(a); be(h, A).retirerSeule(b); h.assertFalse(t.reglage.contains("verdict"), "il garde son verdict"); }
            brancher(h, A, t, "cable-rj45", 0, "{}"); brancher(h, A, t, "cable-rj45", 1, "{}"); h.assertTrue(t.reglage.getInt("verdict") == 4 && t.reglage.getInt("led") == 12, "un câble neuf : " + t.reglage); var v = Liaison.voir(h.getLevel(), be(h, A), t, true, ""); h.assertTrue(v.lignes().get(0).couleur() == 2, "" + v.lignes()); h.succeed(); });
    }
    @GameTest(template = "vide", timeoutTicks = 100) public static void le_testeur_attend_son_courant(GameTestHelper h) {
        Posee t = met(h, A, p("testeur-cables", 20, 0, 30, NORD), "{}"); brancher(h, A, t, "cable-usb-c", 0, "{}"); brancher(h, A, t, "cable-usb-c", 1, "{}"); Pose pile = p("batterie", 28, 0, 30, NORD);
        h.startSequence().thenExecuteAfter(24, () -> { h.assertFalse(t.reglage.contains("verdict"), "sans courant, il répond"); met(h, A, pile, "{J:400000}"); }).thenExecuteAfter(24, () -> { h.assertTrue(t.reglage.getInt("verdict") == 4, "le courant arrive, il ne dit rien"); be(h, A).retirerSeule(be(h, A).trouver(pile)); }).thenExecuteAfter(24, () -> { h.assertFalse(t.reglage.contains("verdict"), "sans courant, il reste allumé"); h.succeed(); });
    }
    @GameTest(template = "vide", timeoutTicks = 60) public static void un_cable_casse_ne_passe_rien(GameTestHelper h) {
        Posee pa = met(h, A, p("prise-usb-c", 30, 0, 30, NORD), "{}"), pb = met(h, B, p("prise-usb-c", 30, 0, 30, NORD), "{}"); String k = "{paire:\"" + clef("charge-", 1) + "\"}"; Posee a = brancher(h, A, pa, "cable-tiroir", 0, k), b = brancher(h, B, pb, "cable-tiroir", 0, k);
        h.startSequence().thenExecuteAfter(3, () -> { h.assertTrue(a.reglage.contains("bout"), "il se dessine quand même"); be(h, A).impulsion(pa, 20); }).thenExecuteAfter(5, () -> { h.assertFalse(pb.on, "un câble de charge passe des données"); h.succeed(); });
    }
    /** Deux bobines face à face se parlent ; décalées, non. */
    @GameTest(template = "vide", timeoutTicks = 60) public static void deux_bobines_face_a_face(GameTestHelper h) {
        // devant l'une de l'autre, 32 mm d'air entre elles
        met(h, A, p("batterie", 24, 0, 40, NORD), "{J:400000}"); Posee a = met(h, A, p("bobine-induction", 25, 0, 39, NORD), "{}"), b = met(h, A, p("bobine-induction", 25, 0, 36, SUD), "{}"); met(h, A, p("batterie", 24, 0, 32, NORD), "{J:400000}"); met(h, C, p("batterie", 24, 0, 30, NORD), "{J:400000}"); Posee c = met(h, C, p("bobine-induction", 25, 0, 29, NORD), "{}"), d = met(h, C, p("bobine-induction", 29, 0, 26, SUD), "{}"); met(h, C, p("batterie", 28, 0, 22, NORD), "{J:400000}");
        h.startSequence().thenExecuteAfter(4, () -> { h.assertFalse(be(h, A).relies(a).stream().anyMatch(n -> n.p() == b), "elles se touchent"); be(h, A).impulsion(a, 20); be(h, C).impulsion(c, 20); }).thenExecuteAfter(5, () -> { h.assertTrue(b.on, "la bobine d'en face n'entend pas " + be(h, A).relies(b).size()); h.assertFalse(d.on, "décalée, elle entend"); h.succeed(); });
    }
    @GameTest(template = "vide", timeoutTicks = 100) public static void a_sens_unique_rien_ne_revient(GameTestHelper h) {
        met(h, A, p("batterie", 24, 0, 26, NORD), "{J:400000}"); Posee e = met(h, A, p("sens-envoi", 25, 0, 30, NORD), "{}"), r = met(h, A, p("sens-arrivee", 25, 0, 31, NORD), "{}"); met(h, A, p("batterie", 24, 0, 32, NORD), "{J:400000}");
        h.startSequence().thenExecuteAfter(4, () -> { h.assertTrue(be(h, A).relies(e).size() == 2 && be(h, A).relies(r).size() == 2, "le courant passe entre les deux : " + be(h, A).relies(e).size()); be(h, A).impulsion(e, 10); }).thenExecuteAfter(4, () -> { h.assertTrue(r.on, "rien n'arrive"); })
        .thenExecuteAfter(30, () -> be(h, A).impulsion(r, 10)).thenExecuteAfter(5, () -> { h.assertFalse(e.on, "quelque chose revient"); h.succeed(); });
    }
}
