package nexus;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.gametest.framework.*;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.*;

/** Ce qui part d'un autre monde arrive tel quel, et un jeu qui ne sait pas les dessiner n'en sait rien. */
@GameTestHolder("nexus")
@PrefixGameTestTemplate(false)
public class EssaisApparitions {
    private static RegistryFriendlyByteBuf tampon(GameTestHelper h) { return new RegistryFriendlyByteBuf(io.netty.buffer.Unpooled.buffer(), h.getLevel().registryAccess()); }

    @GameTest(template = "vide", batch = "apparitions") public static void un_etre_arrive_entier(GameTestHelper h) {
        var m = h.spawnWithNoFreeWill(EntityType.SHEEP, new BlockPos(2, 1, 2)); m.setColor(DyeColor.PINK); m.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.GOLDEN_HELMET)); List<SynchedEntityData.DataValue<?>> d = new ArrayList<>(); for (var q : m.getEntityData().itemsById) d.add(q.value());
        var e = new Apparitions.Etre(m.getId(), new Apparitions.Fiche(m.getType(), m.getUUID(), "Lou"), d, List.of(com.mojang.datafixers.util.Pair.of(EquipmentSlot.HEAD, m.getItemBySlot(EquipmentSlot.HEAD))), new float[] {1, .5f}, new Vec3(1.5, 0, -2.25), 30, 40, 5, true, false, true); var bref = new Apparitions.Etre(7, null, List.of(), List.of(), new float[0], Vec3.ZERO, 0, 0, 0, false, true, false);
        var b = tampon(h); Apparitions.Etres.C.encode(b, new Apparitions.Etres(3, List.of(e, bref))); var r = Apparitions.Etres.C.decode(b); h.assertTrue(b.readableBytes() == 0 && r.id() == 3 && r.l().size() == 2, "reste " + b.readableBytes()); var x = r.l().get(0); h.assertTrue(x.fiche().type() == EntityType.SHEEP && x.fiche().nom().equals("Lou") && x.p().equals(e.p()) && x.allure()[1] == .5f && x.sol() && !x.frappe() && x.mal() && x.tenue().get(0).getSecond().is(Items.GOLDEN_HELMET), "" + x);
        var autre = EntityType.SHEEP.create(h.getLevel()); autre.getEntityData().assignValues(x.donnees()); h.assertTrue(autre.getColor() == DyeColor.PINK, "il a perdu sa couleur"); h.assertTrue(r.l().get(1).fiche() == null && r.l().get(1).frappe() && !r.l().get(1).sol(), "le bref"); h.succeed();
    }
    @GameTest(template = "vide", batch = "apparitions") public static void un_morceau_arrive_entier(GameTestHelper h) {
        List<Apparitions.Pose> l = new ArrayList<>(); BlockState s = Blocks.OAK_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.WEST); for (int x = -Apparitions.R; x <= Apparitions.R; x++) for (int y = -1; y < Apparitions.HAUT; y++) l.add(new Apparitions.Pose(new BlockPos(x, y, -x), s));
        var b = tampon(h); Apparitions.Morceau.C.encode(b, new Apparitions.Morceau(9, .7f, 400, "minecraft:plains", l)); var r = Apparitions.Morceau.C.decode(b); h.assertTrue(b.readableBytes() == 0 && r.blocs().equals(l) && r.duree() == 400 && r.biome().equals("minecraft:plains"), "" + r.blocs().size()); h.succeed();
    }
    @GameTest(template = "vide", batch = "apparitions") public static void sans_les_apparitions_rien_ne_part(GameTestHelper h) {
        var j = h.makeMockServerPlayerInLevel(); h.assertFalse(Apparitions.peut(j), "ce jeu ne les connaît pas"); Apparitions.voir(j, 1, false); h.assertTrue(Apparitions.etat(j).isEmpty(), "il voit quand même"); j.server.getPlayerList().remove(j); h.succeed();
    }
}
