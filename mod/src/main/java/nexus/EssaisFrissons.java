package nexus;

import io.netty.buffer.*;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.*;

/** Ce qu'un univers met en scène arrive tel quel, ne change rien au monde, et ne part pas vers un jeu qui n'a rien accepté. */
@GameTestHolder("nexus")
@PrefixGameTestTemplate(false)
public class EssaisFrissons {
    @GameTest(template = "vide", batch = "frissons") public static void un_frisson_arrive_entier(GameTestHelper h) {
        float[] s = Frissons.sons(); s[3] = .25f; var e = new Frissons.Etat(.5f, 24, 0x80888c, .3f, .4f, .55f, 6, 1, "nexus:frisson.coeur", .2f, s); ByteBuf b = Unpooled.buffer(); Frissons.Etat.C.encode(b, e); var r = Frissons.Etat.C.decode(b);
        h.assertTrue(b.readableBytes() == 0 && r.force() == .5f && r.brume() == 24 && r.couleur() == 0x80888c && r.ferme() == .3f && r.coeur() == .4f && r.pas() == .55f && r.ecart() == 6 && r.regards() == 1 && r.nappe().equals(e.nappe()) && r.nappeV() == .2f && Arrays.equals(r.sons(), s), "" + r);
        var q = new Frissons.Bruit("minecraft:block.stone.step", (byte) 1, new Vec3(1, .5, 6), .4f, .9f); Frissons.Bruit.C.encode(b, q); h.assertTrue(q.equals(Frissons.Bruit.C.decode(b)) && b.readableBytes() == 0, "le bruit"); h.succeed();
    }
    @GameTest(template = "vide", batch = "frissons") public static void une_place_arrive_entiere(GameTestHelper h) {
        var l = List.of(new Apparitions.Place((byte) 1, new Vec3(4.5, 64, -2.25), .1f, 0), new Apparitions.Place((byte) 3, new Vec3(1, 2, 3), .35f, 7.5f), Apparitions.Place.rien(Vec3.ZERO)); ByteBuf b = Unpooled.buffer(); Apparitions.Places.C.encode(b, new Apparitions.Places(8, .5f, 1, l)); var r = Apparitions.Places.C.decode(b);
        h.assertTrue(b.readableBytes() == 0 && r.id() == 8 && r.son() == .5f && r.visible() == 1 && r.l().equals(l), "" + r); h.succeed();
    }
    /** On ne se cogne jamais à ce qu'on ne voit pas, ni ne passe à travers ce qu'on voit. */
    @GameTest(template = "vide", batch = "frissons") public static void un_bloc_se_masque_a_boite_egale(GameTestHelper h) {
        BlockPos p = h.absolutePos(new BlockPos(2, 1, 2)); var l = h.getLevel(); h.setBlock(new BlockPos(2, 1, 2), Blocks.TORCH); h.assertTrue(Frissons.pareil(l, p, Blocks.AIR.defaultBlockState()), "une torche peut s'éteindre"); h.assertFalse(Frissons.pareil(l, p, Blocks.STONE.defaultBlockState()), "pas un mur");
        h.setBlock(new BlockPos(2, 1, 2), Blocks.GLASS); h.assertTrue(Frissons.pareil(l, p, Blocks.TINTED_GLASS.defaultBlockState()), "du verre noir"); h.assertFalse(Frissons.pareil(l, p, Blocks.AIR.defaultBlockState()), "pas un trou"); h.succeed();
    }
    @GameTest(template = "vide", batch = "frissons") public static void sans_son_accord_rien_ne_part(GameTestHelper h) {
        var j = h.makeMockServerPlayerInLevel(); BlockPos p = h.absolutePos(new BlockPos(2, 1, 2)); h.setBlock(new BlockPos(2, 1, 2), Blocks.TORCH); h.assertTrue(!Frissons.peut(j) && Frissons.reglage(j) == Frissons.Reglage.COUPE, "ce jeu ne les connaît pas");
        h.assertFalse(Frissons.masquer(j, p, Blocks.AIR.defaultBlockState()) || Frissons.masque(j, p), "un bloc masqué quand même"); Frissons.demasquer(j); Apparitions.hanter(j); h.assertTrue(Apparitions.prets(j) == 0 && Apparitions.vus(j) == 0, "quelqu'un vient"); h.assertBlockPresent(Blocks.TORCH, new BlockPos(2, 1, 2)); j.server.getPlayerList().remove(j); h.succeed();
    }
}
