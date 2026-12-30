package nexus;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.gametest.framework.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.gametest.*;

/** L'énergie, la chaleur, le 5 et le 12 V, et les gestes : ce que chaque bion fait vraiment, et ce qu'il refuse. */
@GameTestHolder("nexus")
@PrefixGameTestTemplate(false)
public class EssaisEnergie {
    private static final int NORD = Rot.de(Direction.NORTH); private static final BlockPos A = new BlockPos(2, 2, 2);
    private static Pose p(String id, int x, int y, int z) { return new Pose("essai:" + id, x, y, z, NORD); }
    private static CadreBE poser(GameTestHelper h, BlockPos p, Pose... l) { if (!(h.getBlockState(p).getBlock() instanceof CadreBlock)) h.setBlock(p, Registre.CADRE.get()); CadreBE b = h.getBlockEntity(p); for (Pose q : l) h.assertTrue(b.ajouter(q), "ne se pose pas : " + q); return b; }
    private static void charger(GameTestHelper h, CadreBE b, Pose p, int j) { CompoundTag t = new CompoundTag(), r = new CompoundTag(); r.putInt("J", j); t.put("r", r); h.assertTrue(b.ajouter(p, CustomData.of(t)), "ne se pose pas : " + p); }
    private static Courant.Noeud noeud(GameTestHelper h, Pose q) { return Courant.de(h.getLevel()).noeud(Borne.de(h.absolutePos(A), q)); }
    private static double joules(GameTestHelper h, Pose q) { return Courant.maintenant(noeud(h, q), h.getLevel().getGameTime()); }
    private static boolean on(CadreBE b, Pose p) { return b.trouver(p).on; }
    private static int fore(CadreBE b, Pose p) { return b.trouver(p).reglage.getInt("fore"); }
    private static void ordre(CadreBE b, Pose p, boolean marche) { Automate.regler(b, b.trouver(p), marche); }
    private static Pose face(String id, Direction d) { return Grille.plaque(Catalogue.bion("essai:" + id), EssaisMachines.cubion(24, 0, 24), d, 0); }
    private static ItemEntity jeter(GameTestHelper h, Vec3 v, Item i) { Vec3 w = h.absoluteVec(v); ItemEntity e = new ItemEntity(h.getLevel(), w.x, w.y, w.z, new ItemStack(i), 0, 0, 0); h.getLevel().addFreshEntity(e); return e; }

    @GameTest(template = "vide", timeoutTicks = 100) public static void la_lave_fait_tourner_le_stirling(GameTestHelper h) {
        Pose m = p("moteur-stirling", 26, 0, 26), lampe = p("lampe", 38, 0, 30); h.setBlock(A.below(), Blocks.LAVA_CAULDRON); CadreBE b = poser(h, A, m, lampe);
        h.startSequence().thenExecuteAfter(4, () -> { h.assertTrue(on(b, lampe) && on(b, m) && noeud(h, m).produit == 200, "sur la lave : " + noeud(h, m).produit); h.setBlock(A.below(), Blocks.MAGMA_BLOCK); })
        .thenExecuteAfter(4, () -> { int w = noeud(h, m).produit; h.assertTrue(w > 40 && w < 65 && on(b, lampe), "sur le magma : " + w); h.setBlock(A.below(), Blocks.STONE); })
        .thenExecuteAfter(4, () -> { h.assertTrue(noeud(h, m).produit == 0 && !on(b, lampe) && !on(b, m), "sans chaleur, il tourne"); h.succeed(); });
    }
    @GameTest(template = "vide", timeoutTicks = 100) public static void sur_son_foyer_le_stirling_ne_compte_qu_une_fois(GameTestHelper h) {
        Pose f = p("foyer", 24, 0, 24), m = p("moteur-stirling", 26, 16, 26); h.setBlock(A.below(), Blocks.LAVA_CAULDRON); CadreBE b = poser(h, A, f, m);
        h.startSequence().thenExecuteAfter(4, () -> { Machines.nourrir(b, b.trouver(f), 1600, 2); }).thenExecuteAfter(3, () -> { h.assertTrue(noeud(h, f).circuit.capacite == 500, "avec foyer et lave : " + noeud(h, f).circuit.capacite); h.succeed(); });
    }
    @GameTest(template = "vide", timeoutTicks = 100) public static void seebeck_un_ecart_et_un_ventilateur(GameTestHelper h) {
        Pose t = p("teg", 30, 0, 30), v = p("lampe", 34, 0, 29); h.setBlock(A.north(), Blocks.LAVA_CAULDRON); CadreBE b = poser(h, A, t, v);
        h.startSequence().thenExecuteAfter(4, () -> { h.assertTrue(noeud(h, t).produit == 10 && on(b, v), "devant la lave : " + noeud(h, t).produit); h.setBlock(A.south(), Blocks.LAVA_CAULDRON); })
        .thenExecuteAfter(4, () -> { h.assertTrue(noeud(h, t).produit == 0, "autant de chaleur des deux côtés, et il donne " + noeud(h, t).produit); h.setBlock(A.south(), Blocks.BLUE_ICE); })
        .thenExecuteAfter(4, () -> { h.assertTrue(noeud(h, t).produit == 10, "la glace derrière : " + noeud(h, t).produit); int w = Chaleur.watts(h.getLevel(), h.absolutePos(A), t, Univers.role("essai:teg").nature(), true); h.assertTrue(w == 13, "avec un ventilateur : " + w); h.succeed(); });
    }
    @GameTest(template = "vide", timeoutTicks = 200) public static void le_supercondensateur_prend_les_pics(GameTestHelper h) {
        // 40 W demandés, 36 W au plus dans la cellule : le condensateur donne les 4 qui manquent, puis tout saute
        Pose pile = p("pile-18650", 30, 0, 30), c = p("supercondo", 32, 0, 30); List<Pose> lampes = List.of(p("lampe", 34, 0, 29), p("lampe", 38, 0, 29), p("lampe", 42, 0, 29), p("lampe", 46, 0, 29)); CadreBE b = poser(h, A, lampes.get(0), lampes.get(1)); charger(h, b, pile, 40_000); poser(h, A, c);
        h.startSequence().thenExecuteAfter(4, () -> h.assertTrue(noeud(h, c).flux < 0 && Math.abs(noeud(h, pile).flux - 36) < .01, "il ne se remplit pas sur la cellule : " + noeud(h, c).flux + " / " + noeud(h, pile).flux))
        .thenExecuteAfter(20, () -> { double e = joules(h, c); h.assertTrue(e > 12 && e < 24, "rempli de " + e); poser(h, A, lampes.get(2), lampes.get(3)); })
        .thenExecuteAfter(4, () -> { h.assertTrue(on(b, lampes.get(3)) && Math.abs(noeud(h, c).flux - 4) < .01 && Math.abs(noeud(h, pile).flux - 36) < .01, "le pic : " + noeud(h, c).flux + " / " + noeud(h, pile).flux); })
        .thenExecuteAfter(110, () -> { h.assertTrue(noeud(h, c).circuit.saute && !on(b, lampes.get(0)), "vide, le pic passe encore : " + joules(h, c)); h.succeed(); });
    }
    @GameTest(template = "vide") public static void le_froid_et_le_chaud_genent_les_accus(GameTestHelper h) {
        h.assertFalse(net.minecraft.core.registries.BuiltInRegistries.BLOCK.containsKey(Registre.id("chaleur")), "un bloc fantôme pour les pièces à chaleur");
        int[] r = {1000, 40, 8}; h.assertTrue(Arrays.equals(Chaleur.accus(r, "li", 20), new int[]{40, 8}) && Arrays.equals(Chaleur.accus(r, "li", -10), new int[]{20, 2}) && Arrays.equals(Chaleur.accus(r, "li", 60), new int[]{40, 4}), "lithium"); h.assertTrue(Arrays.equals(Chaleur.accus(r, "fer", 60), new int[]{40, 8}) && Arrays.equals(Chaleur.accus(r, "fer", -10), new int[]{20, 2}) && Arrays.equals(Chaleur.accus(r, "condo", -10), new int[]{40, 8}), "les autres");
        for (String non : List.of("{\"volts\":9}", "{\"geste\":\"danse\"}", "{\"reserve\":{\"joules\":1,\"sort\":1,\"entre\":1,\"chimie\":\"or\"}}", "{\"secteur\":true,\"chaud\":{\"watts\":1}}")) { boolean refus = false; try { Machines.Role.lire(com.google.gson.JsonParser.parseString(non).getAsJsonObject()); } catch (IllegalStateException e) { refus = true; } h.assertTrue(refus, "accepté : " + non); } h.succeed();
    }
    @GameTest(template = "vide", timeoutTicks = 100) public static void a_cote_de_la_lave_un_bouclier_garde_les_accus(GameTestHelper h) {
        Pose pile = p("pile-18650", 26, 0, 32), c = EssaisMachines.cubion(24, 0, 24); h.setBlock(A.east(), Blocks.LAVA_CAULDRON); CadreBE b = poser(h, A, c); charger(h, b, pile, 20_000);
        h.startSequence().thenExecuteAfter(4, () -> { h.assertTrue(noeud(h, pile).reprend == 3, "au chaud, il reprend " + noeud(h, pile).reprend); Pose q = p("pile-18650", 26, 0, 26); b.retirerSeule(b.trouver(pile)); charger(h, b, q, 20_000); poser(h, A, face("face-bouclier", Direction.EAST)); })
        .thenExecuteAfter(4, () -> { int r = noeud(h, p("pile-18650", 26, 0, 26)).reprend; h.assertTrue(r == 6, "derrière son bouclier, il reprend " + r); h.assertTrue(Registre.CADRE.get().getExplosionResistance(h.getBlockState(A), h.getLevel(), h.absolutePos(A), null) >= 1200, "le souffle passe"); h.succeed(); });
    }
    @GameTest(template = "vide", timeoutTicks = 500) public static void sans_douze_volts_rien_ne_grille(GameTestHelper h) {
        Pose c = EssaisMachines.cubion(24, 0, 24), f = face("face-peltier", Direction.NORTH), accus = p("batterie", 32, 0, 26), petit = p("bion-12v", 32, 4, 26), grand = p("usb-pd", 38, 0, 26); BlockPos eau = A.north(); for (BlockPos q : List.of(eau.north(), eau.east(), eau.west(), eau.below())) h.setBlock(q, Blocks.STONE); h.setBlock(eau, Blocks.WATER); CadreBE b = poser(h, A, c, f); charger(h, b, accus, 400_000);
        h.startSequence().thenExecuteAfter(6, () -> { h.assertTrue(noeud(h, accus).circuit.demande == 0 && fore(b, f) == Automate.TENSION && !on(b, f), "sans 12 V : " + noeud(h, accus).circuit.demande + " W, " + b.trouver(f).reglage); h.assertTrue(Nature.manque(b, b.trouver(f)).startsWith("Il demande"), "" + Nature.manque(b, b.trouver(f))); poser(h, A, petit); })
        .thenExecuteAfter(6, () -> { h.assertTrue(fore(b, f) == Automate.TENSION && noeud(h, accus).circuit.demande == 1 && Nature.manque(b, b.trouver(f)).startsWith("Pas assez"), "18 W pour 30 : " + noeud(h, accus).circuit.demande + " " + Nature.manque(b, b.trouver(f))); poser(h, A, grand); })
        .thenExecuteAfter(6, () -> { h.assertTrue(fore(b, f) == Automate.MINE && on(b, f) && noeud(h, accus).circuit.demande == 31 && Nature.manque(b, b.trouver(f)) == null, "avec l'USB-C PD : " + noeud(h, accus).circuit.demande + " " + b.trouver(f).reglage); h.assertBlockPresent(Blocks.WATER, eau); })
        .thenExecuteAfter(240, () -> { h.assertBlockPresent(Blocks.ICE, eau); Machines m = Machines.lire(Machines.de(h.getLevel()).save(new CompoundTag(), h.getLevel().registryAccess()), h.getLevel().registryAccess()); h.assertTrue(m.machines.stream().anyMatch(x -> x.douze && x.blocs.contains(h.absolutePos(A))), "le 12 V n'est pas sauvé"); h.succeed(); });
    }
    @GameTest(template = "vide", timeoutTicks = 200) public static void le_chauffant_fond_et_cuit(GameTestHelper h) {
        Pose e = p("chauffant", 30, 0, 26), pd = p("usb-pd", 34, 0, 26), accus = p("batterie", 38, 0, 26); BlockPos n = A.north(); h.setBlock(n.below(), Blocks.STONE); h.setBlock(n, Blocks.SNOW); CadreBE b = poser(h, A, e, pd); charger(h, b, accus, 400_000);
        h.startSequence().thenExecuteAfter(150, () -> { h.assertBlockPresent(Blocks.AIR, n); h.succeed(); });
    }
    @GameTest(template = "vide", timeoutTicks = 200) public static void un_servo_ouvre_et_ferme(GameTestHelper h) {
        Pose s = p("servo", 30, 0, 26), accus = p("batterie", 34, 0, 26); BlockPos d = A.north(); h.setBlock(d, Blocks.OAK_TRAPDOOR); CadreBE b = poser(h, A, s); charger(h, b, accus, 400_000); java.util.function.BooleanSupplier ouvert = () -> h.getBlockState(d).getValue(BlockStateProperties.OPEN);
        h.startSequence().thenExecuteAfter(15, () -> { h.assertTrue(!ouvert.getAsBoolean() && Automate.arretee(b.trouver(s)), "posé, il bouge déjà"); ordre(b, s, true); })
        .thenExecuteAfter(12, () -> { h.assertTrue(ouvert.getAsBoolean(), "il n'ouvre pas : " + b.trouver(s).reglage); ordre(b, s, false); })
        .thenExecuteAfter(12, () -> { h.assertFalse(ouvert.getAsBoolean(), "il ne ferme pas"); h.setBlock(d, Blocks.IRON_TRAPDOOR); ordre(b, s, true); })
        .thenExecuteAfter(12, () -> { h.assertTrue(!ouvert.getAsBoolean() && fore(b, s) == Automate.DUR, "il ouvre du fer"); h.succeed(); });
    }
    @GameTest(template = "vide", timeoutTicks = 200) public static void un_moteur_tourne_d_un_quart(GameTestHelper h) {
        Pose m = p("moteur", 30, 0, 26), douze = p("bion-12v", 34, 0, 26), accus = p("batterie", 38, 0, 26); BlockPos d = A.north(); h.setBlock(d, Blocks.OAK_LOG); CadreBE b = poser(h, A, m, douze); charger(h, b, accus, 400_000);
        h.startSequence().thenExecuteAfter(10, () -> ordre(b, m, true)).thenExecuteAfter(20, () -> { h.assertTrue(h.getBlockState(d).getValue(BlockStateProperties.AXIS) == Direction.Axis.X && Automate.arretee(b.trouver(m)), "la bûche : " + h.getBlockState(d) + b.trouver(m).reglage); h.setBlock(d, Blocks.PISTON.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.UP)); ordre(b, m, true); })
        .thenExecuteAfter(20, () -> { Direction v = h.getBlockState(d).getValue(BlockStateProperties.FACING); h.assertTrue(v.getAxis() == Direction.Axis.X, "le piston : " + v); h.setBlock(d, Blocks.OAK_DOOR); ordre(b, m, true); })
        .thenExecuteAfter(20, () -> { h.assertTrue(fore(b, m) == Automate.DUR, "une porte ne tourne pas"); h.succeed(); });
    }
    @GameTest(template = "vide", timeoutTicks = 200) public static void la_roue_fait_pivoter_le_cubion(GameTestHelper h) {
        Pose c = EssaisMachines.cubion(24, 0, 24), r = p("roue-reaction", 26, 0, 26), pile = p("pile-18650", 24, 0, 26), f = face("face-ventilo", Direction.NORTH); CadreBE b = poser(h, A, c, r, f); charger(h, b, pile, 30_000); double[] e = {0};
        h.startSequence().thenExecuteAfter(10, () -> { Posee v = b.trouver(f); h.assertTrue(v.pose.dir() == Direction.NORTH, "au départ"); Automate.regler(b, v, false); ordre(b, r, true); })
        .thenExecuteAfter(20, () -> { Posee v = b.poses().stream().filter(x -> x.pose.id().equals("essai:face-ventilo")).findFirst().get(), q = b.poses().stream().filter(x -> x.pose.id().equals("essai:pile-18650")).findFirst().get(); h.assertTrue(v.pose.dir() == Direction.EAST && b.poses().size() == 4, "tourné vers " + v.pose.dir()); e[0] = joules(h, q.pose); h.assertTrue(e[0] > 29_900 && e[0] <= 30_000, "énergie : " + e[0]); poser(h, A, p("structure", 32, 0, 26)); Posee w = b.poses().stream().filter(x -> x.pose.id().equals("essai:roue-reaction")).findFirst().get(); Automate.regler(b, w, true); })
        .thenExecuteAfter(20, () -> { Posee v = b.poses().stream().filter(x -> x.pose.id().equals("essai:face-ventilo")).findFirst().get(); h.assertTrue(v.pose.dir() == Direction.EAST, "tenu par une autre pièce, il tourne quand même"); h.succeed(); });
    }
    @GameTest(template = "vide", timeoutTicks = 100) public static void une_prise_obeit_a_distance(GameTestHelper h) {
        Pose s = p("prise", 30, 0, 30), lampe = p("lampe", 34, 0, 30), accus = p("batterie", 38, 0, 30); CadreBE b = poser(h, A, s, lampe); charger(h, b, accus, 400_000);
        h.startSequence().thenExecuteAfter(4, () -> { h.assertTrue(on(b, lampe), "au départ"); b.impulsion(b.trouver(lampe), 20); }).thenExecuteAfter(6, () -> { h.assertFalse(on(b, lampe), "le signal ne coupe pas"); b.impulsion(b.trouver(lampe), 20); }).thenExecuteAfter(6, () -> { h.assertTrue(on(b, lampe), "le signal ne remet pas"); h.succeed(); });
    }
    @GameTest(template = "vide", timeoutTicks = 200) public static void l_aimant_ne_prend_que_le_fer(GameTestHelper h) {
        CadreBE b = poser(h, A, EssaisMachines.cubion(24, 0, 24), face("face-aimant", Direction.NORTH)); h.setBlock(A.south(), Blocks.CHEST); for (int z = 0; z < 2; z++) h.setBlock(new BlockPos(2, 1, z), Blocks.STONE); ItemEntity f = jeter(h, new Vec3(2.5, 2.1, .6), Items.IRON_INGOT), o = jeter(h, new Vec3(2.5, 2.1, .7), Items.GOLD_INGOT);
        h.startSequence().thenExecuteAfter(80, () -> { var c = (BaseContainerBlockEntity) h.getBlockEntity(A.south()); int n = 0; for (int i = 0; i < c.getContainerSize(); i++) if (c.getItem(i).is(Items.IRON_INGOT)) n += c.getItem(i).getCount(); h.assertTrue(f.isRemoved() && n == 1, "le fer : " + n + " " + f.position().subtract(h.absoluteVec(Vec3.ZERO))); h.assertTrue(o.isAlive(), "il prend l'or"); h.succeed(); });
    }
    /** Posé sur un bloc, comme sur le plateau d'essai : ce qui est tombé au pied, un bloc plus bas, monte aussi. */
    @GameTest(template = "vide", timeoutTicks = 200) public static void l_aimant_ramasse_au_pied(GameTestHelper h) {
        poser(h, A, EssaisMachines.cubion(24, 0, 24), face("face-aimant", Direction.NORTH)); h.setBlock(A.below(), Blocks.STONE); h.setBlock(A.south(), Blocks.CHEST); List<ItemEntity> l = new ArrayList<>(); for (double[] v : new double[][]{{2.5, 1.85}, {2.5, 1.4}, {2.1, 1.5}, {2.9, 1.2}, {2.5, .6}}) l.add(jeter(h, new Vec3(v[0], 1.1, v[1]), Items.IRON_INGOT)); ItemEntity o = jeter(h, new Vec3(2.5, 1.1, 1.5), Items.GOLD_INGOT);
        h.startSequence().thenExecuteAfter(160, () -> { var c = (BaseContainerBlockEntity) h.getBlockEntity(A.south()); int n = 0; for (int i = 0; i < c.getContainerSize(); i++) if (c.getItem(i).is(Items.IRON_INGOT)) n += c.getItem(i).getCount(); StringBuilder r = new StringBuilder(); for (ItemEntity e : l) if (!e.isRemoved()) r.append(e.position().subtract(h.absoluteVec(Vec3.ZERO))); h.assertTrue(n == 5, n + " au coffre, reste " + r); h.assertTrue(o.isAlive(), "il prend l'or"); h.succeed(); });
    }
    @GameTest(template = "vide", timeoutTicks = 200) public static void le_ventilateur_pousse(GameTestHelper h) {
        Pose accus = p("batterie", 32, 0, 26); CadreBE b = poser(h, new BlockPos(2, 1, 3), EssaisMachines.cubion(24, 0, 24), face("face-ventilo", Direction.NORTH)); charger(h, b, accus, 400_000); ItemEntity i = jeter(h, new Vec3(2.5, 1.1, 2.6), Items.FEATHER); double z = i.getZ();
        h.startSequence().thenExecuteAfter(40, () -> { h.assertTrue(z - i.getZ() > 1, "avancé de " + (z - i.getZ())); h.succeed(); });
    }
    @GameTest(template = "vide", timeoutTicks = 200) public static void vibrer_et_sentir(GameTestHelper h) {
        BlockPos V = new BlockPos(1, 2, 2), n = V.north(); h.setBlock(n.below(), Blocks.GRASS_BLOCK); h.setBlock(n, Blocks.SWEET_BERRY_BUSH.defaultBlockState().setValue(SweetBerryBushBlock.AGE, 3)); CadreBE v = poser(h, V, p("vibreur", 32, 1, 28)); charger(h, v, p("batterie", 34, 0, 27), 400_000);
        Pose air = p("haptique", 30, 0, 26), pd = p("usb-pd", 34, 0, 26), l = new Pose("bion_lumiere", 28, 1, 27, NORD); BlockPos B = new BlockPos(3, 1, 3); CadreBE b = poser(h, B, air, pd, l); charger(h, b, p("batterie", 38, 0, 26), 400_000); boolean[] vu = {false};
        h.startSequence().thenExecuteAfter(12, () -> { h.assertTrue(h.getBlockState(n).getValue(SweetBerryBushBlock.AGE) == 1, "les baies tiennent : " + v.poses().get(0).reglage); h.assertFalse(on(b, l), "personne, et il s'allume"); h.spawnWithNoFreeWill(EntityType.PIG, B.north()); })
        .thenExecuteFor(12, () -> vu[0] |= on(b, l)).thenExecute(() -> { h.assertTrue(vu[0], "il ne sent rien : " + b.trouver(air).reglage); h.assertFalse(Automate.arretee(b.trouver(air)), "il s'arrête lui-même"); h.succeed(); });
    }
}
