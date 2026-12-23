package nexus;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.gametest.framework.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.gametest.*;

/** Les faces qui automatisent : ce qu'elles portent et ce qu'elles minent arrive, attend quand il le faut, et rien ne se perd ni ne se double. */
@GameTestHolder("nexus")
@PrefixGameTestTemplate(false)
public class EssaisMachines {
    private static final int NORD = Rot.de(Direction.NORTH);
    static Pose cubion(int x, int y, int z) { return new Pose("cubion", x, y, z, NORD); }
    /** Un tapis sur ce côté du cubion, qui va par là. */
    static Pose tapis(Pose c, Direction dessus, Direction sens) { for (int i = 0; i < 4; i++) { Pose p = Grille.plaque(Catalogue.bion("essai:face-tapis"), c, dessus, i); if (Voie.Bande.de(BlockPos.ZERO, p).sens() == sens) return p; } throw new GameTestAssertException("aucun sens " + sens); }
    /** Une autre face, son haut vers là. */
    private static Pose face(String id, Pose c, Direction dessus, Direction haut) { for (int i = 0; i < 4; i++) { Pose p = Grille.plaque(Catalogue.bion("essai:" + id), c, dessus, i); if (Rot.tourner(p.rot(), Direction.UP) == haut) return p; } throw new GameTestAssertException("aucun sens " + haut); }
    private static Pose foreuse(Pose c, Direction d, String id) { return Grille.plaque(Catalogue.bion("essai:" + id), c, d, 0); }
    private static CadreBE poser(GameTestHelper h, BlockPos p, Pose... l) { if (!(h.getBlockState(p).getBlock() instanceof CadreBlock)) h.setBlock(p, Registre.CADRE.get()); CadreBE b = h.getBlockEntity(p); for (Pose q : l) h.assertTrue(b.ajouter(q), "ne se pose pas : " + q); return b; }
    private static void accus(GameTestHelper h, CadreBE b, int x, int y, int z) { CompoundTag t = new CompoundTag(), r = new CompoundTag(); r.putInt("J", 400_000); t.put("r", r); h.assertTrue(b.ajouter(new Pose("essai:batterie", x, y, z, NORD), CustomData.of(t)), "batterie"); }
    /** Huit cubions en file vers le sud, un tapis sur chacun. */
    private static CadreBE file(GameTestHelper h, BlockPos p, int x, int y) { CadreBE b = poser(h, p); for (int i = 0; i < 8; i++) { Pose c = cubion(x, y, 8 * i); poser(h, p, c, tapis(c, Direction.UP, Direction.SOUTH)); } return b; }
    private static Vec3 en(GameTestHelper h, BlockPos p, double x, double y, double z) { return h.absoluteVec(Vec3.atLowerCornerOf(p).add(x / 64, y / 64, z / 64)); }
    private static boolean mettre(GameTestHelper h, Vec3 v, ItemStack s) { Convoi c = Convoi.de(h.getLevel()); return c.poser(h.getLevel(), c.pres(v, .1), v, s, false); }
    private static List<Voie> voies(GameTestHelper h) { AABB a = new AABB(h.absolutePos(BlockPos.ZERO)).expandTowards(4, 4, 4); return Convoi.de(h.getLevel()).voies().stream().filter(v -> a.contains(Vec3.atCenterOf(v.bandes.get(0).pos()))).toList(); }
    private static int sur(GameTestHelper h) { return voies(h).stream().flatMap(v -> v.objets().stream()).mapToInt(o -> o.objet().getCount()).sum(); }
    private static int dans(GameTestHelper h, BlockPos p) { var b = (BaseContainerBlockEntity) h.getBlockEntity(p); int n = 0; for (int i = 0; i < b.getContainerSize(); i++) n += b.getItem(i).getCount(); return n; }
    private static int terre(GameTestHelper h) { int n = 0; for (var e : h.getLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new AABB(h.absolutePos(BlockPos.ZERO)).expandTowards(4, 4, 4).inflate(1))) if (e.getItem().is(Items.COBBLESTONE)) n += e.getItem().getCount(); return n; }
    private static ItemStack pierre(int n) { return new ItemStack(Items.COBBLESTONE, n); }
    private static Courant.Noeud watts(GameTestHelper h, BlockPos p) { Courant c = Courant.de(h.getLevel()); return c.noeud(c.ici(h.absolutePos(p)).iterator().next()); }
    private static int etat(CadreBE b) { return Automate.dans(b).get(0).reglage.getInt("fore"); }

    @GameTest(template = "vide", batch = "machines1", timeoutTicks = 300) public static void un_tapis_porte_jusqu_au_coffre(GameTestHelper h) {
        BlockPos A = new BlockPos(2, 1, 0), B = A.south(), C = B.south(); CadreBE a = file(h, A, 24, 0); file(h, B, 24, 0); accus(h, a, 32, 0, 0); h.setBlock(C, Blocks.CHEST); Vec3 debut = en(h, A, 28, 8, 1); Pose inter = new Pose("essai:interrupteur", 32, 0, 6, NORD); long[] fige = {0};
        h.startSequence().thenExecuteAfter(4, () -> { var v = voies(h); h.assertTrue(v.size() == 1 && v.get(0).bandes.size() == 16 && v.get(0).longueur == 80, "voies : " + v.stream().map(x -> x.bandes.size() + "/" + x.longueur).toList()); h.assertTrue(v.get(0).depuis >= 0, "pas de courant"); h.assertTrue(mettre(h, debut, pierre(7)), "refuse"); h.assertFalse(mettre(h, debut, pierre(7)), "deux au même endroit"); })
        .thenExecuteAfter(6, () -> h.assertTrue(mettre(h, debut, pierre(5)), "la place ne se libère pas"))
        .thenExecuteAfter(30, () -> { h.assertTrue(dans(h, C) == 0 && sur(h) == 12, "trop tôt"); h.assertTrue(a.ajouter(inter), "interrupteur"); Machines.basculer(a, a.trouver(inter), true); })
        .thenExecuteAfter(4, () -> { Voie v = voies(h).get(0); h.assertTrue(v.depuis < 0, "coupé, il roule encore"); fige[0] = v.base; })
        .thenExecuteAfter(60, () -> { h.assertTrue(dans(h, C) == 0 && sur(h) == 12 && voies(h).get(0).heure(h.getLevel().getGameTime()) == fige[0], "il avance sans courant");
            var r = h.getLevel().registryAccess(); Convoi c = Convoi.de(h.getLevel()); CompoundTag t = c.save(new CompoundTag(), r); h.assertTrue(Convoi.lire(t, r).save(new CompoundTag(), r).equals(t), "ne se relit pas pareil"); Machines.basculer(a, a.trouver(inter), false); })
        .thenExecuteAfter(60, () -> { h.assertTrue(dans(h, C) == 12 && sur(h) == 0, "arrivés : " + dans(h, C) + ", restent " + sur(h)); h.succeed(); });
    }
    @GameTest(template = "vide", batch = "machines1", timeoutTicks = 300) public static void bout_plein_il_attend_et_casse_il_rend(GameTestHelper h) {
        BlockPos A = new BlockPos(2, 1, 1), C = A.south(); CadreBE a = file(h, A, 24, 0); accus(h, a, 32, 0, 0); h.setBlock(C, Blocks.CHEST); var k = (ChestBlockEntity) h.getBlockEntity(C); for (int i = 0; i < 27; i++) k.setItem(i, new ItemStack(Items.DIRT, 64)); int[] n = {0};
        var s = h.startSequence().thenIdle(4); for (int i = 0; i < 20; i++) s.thenExecuteAfter(4, () -> { if (mettre(h, en(h, A, 28, 8, 1), pierre(3))) n[0] += 3; });
        s.thenExecuteAfter(40, () -> { h.assertTrue(sur(h) == n[0] && n[0] >= 36 && n[0] <= 45, "un bloc de tapis tient 14 piles : " + n[0] / 3 + ", dessus " + sur(h)); Voie v = voies(h).get(0); double[] p = v.places(v.heure(h.getLevel().getGameTime())); for (int i = 1; i < p.length; i++) h.assertTrue(p[i - 1] - p[i] > 2.99, "l'un dans l'autre"); k.setItem(0, ItemStack.EMPTY); })
        .thenExecuteAfter(65, () -> { h.assertTrue(dans(h, C) == 26 * 64 + n[0], "le coffre reprend : " + dans(h, C)); int reste = sur(h); for (int i = 0; i < 6; i++) if (mettre(h, en(h, A, 28, 8, 1 + 8 * i), pierre(3))) reste += 3; n[0] = reste; h.assertTrue(reste > 3, "rien dessus"); a.retirerSeule(a.trouver(tapis(cubion(24, 0, 24), Direction.UP, Direction.SOUTH))); })
        .thenExecuteAfter(3, () -> { int d = dans(h, C) - 26 * 64; h.assertTrue(voies(h).size() == 2, "coupé en deux : " + voies(h).size()); h.getLevel().destroyBlock(h.absolutePos(A), true); n[0] += 0; h.runAfterDelay(4, () -> { int e = dans(h, C) - 26 * 64 - d; h.assertTrue(terre(h) + e >= n[0] - 6 && terre(h) + e <= n[0] && terre(h) > 0 && voies(h).isEmpty(), "cassé : " + terre(h) + " par terre sur " + n[0]); }); })
        .thenExecuteAfter(8, h::succeed);
    }
    @GameTest(template = "vide", batch = "machines1", timeoutTicks = 300) public static void il_tourne_monte_et_verse(GameTestHelper h) {
        // vers le sud, puis contre un mur il monte, passe dessus et repart à l'est ; un autre, à côté, s'y verse au milieu
        BlockPos A = new BlockPos(1, 1, 1), C = A.east(); CadreBE a = poser(h, A); for (int i = 0; i < 3; i++) { Pose c = cubion(24, 0, 8 * i); poser(h, A, c, tapis(c, Direction.UP, Direction.SOUTH)); }
        Pose pied = cubion(24, 0, 24); poser(h, A, pied); for (int i = 1; i < 4; i++) { Pose c = cubion(24, 8 * i, 24); poser(h, A, c, tapis(c, Direction.NORTH, Direction.UP)); } Pose coin = cubion(24, 24, 24); poser(h, A, tapis(coin, Direction.UP, Direction.EAST)); for (int i = 4; i < 8; i++) { Pose c = cubion(8 * i, 24, 24); poser(h, A, c, tapis(c, Direction.UP, Direction.EAST)); }
        Pose cote = cubion(48, 24, 16); poser(h, A, cote, tapis(cote, Direction.UP, Direction.SOUTH)); accus(h, a, 32, 0, 0); h.setBlock(C, Blocks.BARREL);
        h.startSequence().thenExecuteAfter(4, () -> { var v = voies(h).stream().sorted(Comparator.comparing(x -> -x.bandes.size())).toList(); h.assertTrue(v.size() == 2 && v.get(0).bandes.size() == 11 && v.get(1).suite == v.get(0), "voies : " + v.stream().map(x -> x.bandes.size() + (x.suite == null ? "" : ">")).toList()); Voie w = v.get(0); Vec3 q = w.point(0); for (int i = 1; i <= w.longueur; i++) { Vec3 z = w.point(i); h.assertTrue(z.distanceTo(q) < .06, "il saute de " + z.distanceTo(q) + " à " + i); q = z; }
            h.assertTrue(mettre(h, en(h, A, 28, 8, 1), pierre(9)) && mettre(h, en(h, A, 52, 32, 17), pierre(4)), "refusé"); })
        .thenExecuteAfter(100, () -> { h.assertTrue(dans(h, C) == 13, "arrivés : " + dans(h, C) + ", restent " + sur(h)); h.succeed(); });
    }
    @GameTest(template = "vide", batch = "machines1", timeoutTicks = 300) public static void entonnoir_dessus_entonnoir_dessous(GameTestHelper h) {
        BlockPos A = new BlockPos(2, 2, 1); CadreBE a = file(h, A, 24, 0); accus(h, a, 32, 0, 0); h.setBlock(A.above(), Blocks.HOPPER); h.setBlock(A.south(), Blocks.HOPPER); ((HopperBlockEntity) h.getBlockEntity(A.above())).setItem(0, pierre(6)); h.setBlock(A.south().below(), Blocks.BARREL);
        h.startSequence().thenExecuteAfter(170, () -> { h.assertTrue(dans(h, A.south().below()) + dans(h, A.south()) == 6 && dans(h, A.above()) == 0, "au bout : " + dans(h, A.south().below()) + " " + dans(h, A.south()) + ", dessus " + sur(h) + " en haut " + dans(h, A.above())); h.assertTrue(terre(h) == 0, "par terre"); h.succeed(); });
    }
    @GameTest(template = "vide", batch = "machines3", timeoutTicks = 400) public static void une_foreuse_un_tapis_un_coffre(GameTestHelper h) {
        // la petite mine : ce qu'elle casse part sur le tapis du même cubion, jusqu'au coffre
        BlockPos A = new BlockPos(2, 1, 1), M = A.north(), C = A.south(); h.setBlock(M, Blocks.STONE); h.setBlock(C, Blocks.CHEST); CadreBE a = file(h, A, 24, 0); Pose f = foreuse(cubion(24, 0, 0), Direction.NORTH, "face-foreuse"); poser(h, A, f); accus(h, a, 32, 0, 0); Courant.Noeud[] n = {null};
        h.startSequence().thenExecuteAfter(6, () -> { h.assertTrue(etat(a) == Automate.MINE, "elle ne mine pas : " + etat(a)); n[0] = watts(h, A); h.assertTrue(n[0].circuit.demande == 150 + 24, "watts : " + n[0].circuit.demande); h.assertBlockPresent(Blocks.STONE, M); })
        .thenExecuteAfter(24, () -> { h.assertBlockPresent(Blocks.AIR, M); h.assertTrue(terre(h) == 0 && sur(h) == 1, "tombé à côté : " + terre(h) + " " + sur(h)); })
        .thenExecuteAfter(44, () -> { h.assertTrue(dans(h, C) == 1 && etat(a) == Automate.VIDE, "au coffre : " + dans(h, C) + " " + etat(a)); h.setBlock(M, Blocks.OBSIDIAN); })
        .thenExecuteAfter(5, () -> { h.assertTrue(etat(a) == Automate.DUR, "l'obsidienne : " + etat(a)); h.setBlock(M, Blocks.CHEST); }).thenExecuteAfter(5, () -> { h.assertTrue(etat(a) == Automate.DUR, "un coffre : " + etat(a)); Foreuse.interdites = Set.of(Acces.nom(h.getLevel())); h.setBlock(M, Blocks.STONE); })
        .thenExecuteAfter(5, () -> { h.assertTrue(etat(a) == Automate.INTERDIT, "interdit : " + etat(a)); Foreuse.interdites = Set.of(); Automate.regler(a, Automate.dans(a).get(0), false); })
        .thenExecuteAfter(5, () -> { h.assertTrue(etat(a) == Automate.ARRET && watts(h, A).circuit.demande == 24, "arrêtée : " + etat(a)); Automate.commander(a.relies(Automate.dans(a).get(0)), null); Automate.commander(a.relies(Automate.dans(a).get(0)), null); })
        .thenExecuteAfter(40, () -> { h.assertBlockPresent(Blocks.AIR, M); h.succeed(); });
    }
    @GameTest(template = "vide", batch = "machines1", timeoutTicks = 500) public static void pleine_elle_s_arrete_et_garde_tout(GameTestHelper h) {
        BlockPos A = new BlockPos(2, 1, 2), M = A.north(); Pose c = cubion(24, 0, 0), f = foreuse(c, Direction.NORTH, "face-foreuse-diamant"); CadreBE a = poser(h, A, c, f); accus(h, a, 32, 0, 0); ItemStack[] g = {null};
        h.startSequence().thenExecuteAfter(3, () -> { Posee p = Automate.dans(a).get(0); p.reglage.put("soute", Ligne.objets(List.of(pierre(64), pierre(64), pierre(64)), h.getLevel().registryAccess())); h.setBlock(M, Blocks.STONE); })
        .thenExecuteAfter(25, () -> { h.assertBlockPresent(Blocks.AIR, M); h.setBlock(M, Blocks.STONE); })
        .thenExecuteAfter(45, () -> { h.assertBlockPresent(Blocks.STONE, M); Posee p = Automate.dans(a).get(0); h.assertTrue(etat(a) == Automate.PLEINE && Automate.soute(p).stream().mapToInt(ItemStack::getCount).sum() == 193, "pleine : " + etat(a) + Automate.soute(p)); g[0] = a.retirerSeule(p); h.assertTrue(terre(h) == 0, "elle les lâche"); h.assertTrue(a.ajouter(f, Paquet.de(g[0])), "reposée"); h.assertTrue(Automate.soute(Automate.dans(a).get(0)).stream().mapToInt(ItemStack::getCount).sum() == 193, "perdus en main"); h.setBlock(A.south(), Blocks.BARREL); })
        .thenExecuteAfter(45, () -> { h.assertTrue(h.getBlockState(M).isAir(), "elle ne repart pas : " + etat(a) + " tonneau " + dans(h, A.south()) + " soute " + Automate.soute(Automate.dans(a).get(0)) + " courant " + Machines.sous(h.getLevel(), h.absolutePos(A), f) + " " + Automate.dans(a).get(0).reglage + " " + watts(h, A).circuit.capacite); h.assertTrue(dans(h, A.south()) == 194, "au tonneau : " + dans(h, A.south())); h.succeed(); });
    }
    @GameTest(template = "vide", batch = "machines1") public static void un_cubion_a_six_faces(GameTestHelper h) {
        BlockPos P = new BlockPos(2, 1, 2); Pose c = cubion(24, 24, 24); CadreBE b = poser(h, P, c); for (Direction d : Direction.values()) h.assertTrue(b.ajouter(Grille.plaque(Catalogue.bion("face_rgb"), c, d, 0)), "face " + d); h.assertFalse(b.libre(Grille.plaque(Catalogue.bion("face_rgb"), c, Direction.UP, 1)), "deux au même côté"); h.assertTrue(b.relies(b.poses().get(0)).size() == 7, "pas reliées");
        h.assertFalse(b.libre(Grille.plaque(Catalogue.bion("face_rgb"), cubion(24, 20, 24), Direction.UP, 0)), "une face en traverse une autre"); h.succeed();
    }
    @GameTest(template = "vide", batch = "machines1", timeoutTicks = 300) public static void une_trieuse_choisit_et_le_dit(GameTestHelper h) {
        BlockPos A = new BlockPos(2, 1, 1), S = A.south(), O = A.west(), L = A.east(); CadreBE a = poser(h, A); for (int i = 0; i < 8; i++) { Pose c = cubion(24, 0, 8 * i); poser(h, A, c, i == 4 ? face("face-trieuse", c, Direction.UP, Direction.SOUTH) : tapis(c, Direction.UP, Direction.SOUTH)); } for (int i = 0; i < 3; i++) { Pose c = cubion(16 - 8 * i, 0, 32); poser(h, A, c, tapis(c, Direction.UP, Direction.WEST)); }
        accus(h, a, 32, 0, 0); h.setBlock(S, Blocks.CHEST); h.setBlock(O, Blocks.BARREL); h.setBlock(L, Blocks.REDSTONE_LAMP); Pose t = face("face-trieuse", cubion(24, 0, 32), Direction.UP, Direction.SOUTH); Vec3 debut = en(h, A, 28, 8, 1); boolean[] lampe = {false}; long[] fin = {0};
        h.startSequence().thenExecuteAfter(4, () -> { var v = voies(h); h.assertTrue(v.size() == 3 && v.stream().filter(x -> x.suite != null && x.ecart != null).count() == 1, "voies : " + v.size()); h.assertTrue(Convoi.montrer(h.getLevel(), a, a.trouver(t), pierre(1)) && voies(h).stream().anyMatch(x -> x.filtre.equals(List.of("minecraft:cobblestone"))), "modèle"); h.assertTrue(mettre(h, debut, new ItemStack(Items.RAW_IRON, 4)), "fer"); })
        .thenExecuteAfter(36, () -> { h.assertFalse(h.getBlockState(L).getValue(RedstoneLampBlock.LIT), "un signal pour le fer"); h.assertTrue(mettre(h, debut, pierre(5)), "pierre"); fin[0] = h.getTick() + 30; }).thenExecuteFor(35, () -> lampe[0] |= h.getBlockState(L).getValue(RedstoneLampBlock.LIT))
        .thenExecuteAfter(40, () -> { h.assertTrue(dans(h, S) == 4 && dans(h, O) == 5 && sur(h) == 0, "droit " + dans(h, S) + ", côté " + dans(h, O) + ", dessus " + sur(h)); h.assertTrue(lampe[0] && !h.getBlockState(L).getValue(RedstoneLampBlock.LIT), "le signal : " + lampe[0]);
            var r = h.getLevel().registryAccess(); CompoundTag x = Convoi.de(h.getLevel()).save(new CompoundTag(), r); h.assertTrue(Convoi.lire(x, r).save(new CompoundTag(), r).equals(x) && x.toString().contains("filtre"), "ne se relit pas pareil"); h.assertTrue(Convoi.montrer(h.getLevel(), a, a.trouver(t), pierre(1)) && Convoi.filtre(a.trouver(t)).isEmpty(), "elle n'oublie pas"); h.succeed(); });
    }
    @GameTest(template = "vide", batch = "machines1", timeoutTicks = 200) public static void un_programme_entend_l_objet_et_arrete_la_foreuse(GameTestHelper h) {
        Plan q = Plan.neuf(32); q.nom = "Compteur de tapis"; for (String s : List.of("xiao_c3", "led_rgb", "pogo")) h.assertTrue(q.ajouter(s), s); q.blocs.addAll(List.of(new Plan.Bloc(Programme.Sorte.OBJET, 0, 0, 0, List.of(1)), new Plan.Bloc(Programme.Sorte.LUMIERE, 0, 0, 0, List.of(2)), new Plan.Bloc(Programme.Sorte.MACHINE, 0, 0, 0, List.of()))); h.assertTrue(Plan.refus(q) == null, "" + Plan.refus(q));
        BlockPos A = new BlockPos(2, 1, 1); CadreBE a = poser(h, A); Pose f = foreuse(cubion(24, 0, 56), Direction.WEST, "face-foreuse"), n = new Pose(Plans.inscrire(q, false), 32, 3, 35, NORD); for (int i = 0; i < 8; i++) { Pose c = cubion(24, 0, 8 * i); poser(h, A, c, i == 4 ? face("face-trieuse", c, Direction.UP, Direction.SOUTH) : tapis(c, Direction.UP, Direction.SOUTH)); }
        poser(h, A, f, n); accus(h, a, 32, 0, 0); h.setBlock(A.south(), Blocks.CHEST);
        h.startSequence().thenExecuteAfter(10, () -> { h.assertTrue(!a.trouver(n).brille() && a.trouver(f).reglage.getInt("fore") != Automate.ARRET, "au départ : " + a.trouver(f).reglage); h.assertTrue(mettre(h, en(h, A, 28, 8, 1), pierre(1)), "pierre"); })
        .thenExecuteAfter(60, () -> { h.assertTrue(a.trouver(n).brille(), "il n'entend pas l'objet"); h.assertTrue(a.trouver(f).reglage.getInt("fore") == Automate.ARRET, "la foreuse tourne : " + a.trouver(f).reglage); h.assertTrue(dans(h, A.south()) == 1, "la pierre"); h.succeed(); });
    }
    @GameTest(template = "vide", batch = "machines1", timeoutTicks = 400) public static void deux_pinces_de_coffre_a_coffre(GameTestHelper h) {
        // un coffre, une pince, six tapis, une pince, un coffre : rien que la pierre
        BlockPos A = new BlockPos(2, 1, 2), N = A.north(), S = A.south(); CadreBE a = poser(h, A); for (int i = 0; i < 8; i++) { Pose c = cubion(24, 0, 8 * i); poser(h, A, c, i == 0 || i == 7 ? face("face-pince", c, Direction.UP, Direction.SOUTH) : tapis(c, Direction.UP, Direction.SOUTH)); } Pose p1 = face("face-pince", cubion(24, 0, 0), Direction.UP, Direction.SOUTH);
        h.setBlock(N, Blocks.CHEST); h.setBlock(S, Blocks.CHEST); var k = (ChestBlockEntity) h.getBlockEntity(N); k.setItem(3, new ItemStack(Items.DIRT, 9)); k.setItem(5, pierre(40)); Convoi.montrer(h.getLevel(), a, a.trouver(p1), pierre(1)); accus(h, a, 32, 0, 0); int[] tenu = {0};
        h.startSequence().thenExecuteAfter(12, () -> { Posee p = a.trouver(p1); tenu[0] = Automate.soute(p).stream().mapToInt(ItemStack::getCount).sum(); h.assertTrue(dans(h, N) + tenu[0] + sur(h) == 49 && dans(h, N) < 49, "au départ : " + dans(h, N) + " " + tenu[0] + " " + sur(h) + " " + p.reglage); })
        .thenExecuteAfter(200, () -> { h.assertTrue(dans(h, N) == 9 && dans(h, S) == 40 && sur(h) == 0, "coffres : " + dans(h, N) + " " + dans(h, S) + ", dessus " + sur(h) + " " + a.poses().stream().filter(x -> x.pose.id().endsWith("pince")).map(x -> x.reglage.toString()).toList()); var z = (ChestBlockEntity) h.getBlockEntity(S); for (int i = 0; i < 27; i++) z.setItem(i, new ItemStack(Items.DIRT, 64)); h.assertTrue(mettre(h, en(h, A, 28, 8, 12), pierre(7)), "un de plus"); })
        .thenExecuteAfter(60, () -> { h.assertTrue(sur(h) == 7 && terre(h) == 0, "coffre plein, elle prend quand même : " + sur(h)); h.succeed(); });
    }
    @GameTest(template = "vide", batch = "machines1", timeoutTicks = 300) public static void la_poseuse_pose_et_attend(GameTestHelper h) {
        BlockPos A = new BlockPos(2, 1, 2), M = A.north(), C = A.south(); Pose c = cubion(24, 0, 0), f = Grille.plaque(Catalogue.bion("essai:face-poseuse"), c, Direction.NORTH, 0); CadreBE a = poser(h, A, c, f); accus(h, a, 32, 0, 0); h.setBlock(C, Blocks.CHEST); var k = (ChestBlockEntity) h.getBlockEntity(C); k.setItem(0, new ItemStack(Items.STICK, 3)); k.setItem(1, pierre(20)); int[] n = {0};
        h.startSequence().thenExecuteAfter(15, () -> { h.assertBlockPresent(Blocks.COBBLESTONE, M); int s = Automate.soute(a.trouver(f)).stream().mapToInt(ItemStack::getCount).sum(); h.assertTrue(s + dans(h, C) == 19 + 3, "compte : " + s + " " + dans(h, C)); h.setBlock(M, Blocks.AIR); })
        .thenExecuteAfter(45, () -> { h.assertBlockPresent(Blocks.COBBLESTONE, M); Posee p = a.trouver(f); h.assertTrue(p.reglage.getInt("fore") == Automate.PLEINE, "place prise : " + p.reglage); int s = Automate.soute(p).stream().mapToInt(ItemStack::getCount).sum(); h.assertTrue(s + dans(h, C) == 18 + 3, "compte : " + s); Automate.regler(a, p, false); h.setBlock(M, Blocks.AIR); })
        .thenExecuteAfter(45, () -> { h.assertBlockPresent(Blocks.AIR, M); h.assertTrue(terre(h) == 0, "par terre"); h.succeed(); });
    }
    @GameTest(template = "vide", batch = "machines1", timeoutTicks = 700) public static void elle_creuse_sa_galerie_et_revient(GameTestHelper h) {
        BlockPos C = new BlockPos(0, 1, 2), T = C.east(); ServerLevel l = h.getLevel(); h.setBlock(C, Blocks.CHEST); h.setBlock(T, Registre.TUYAU.get()); h.setBlock(T.east(), Registre.TUYAU.get()); for (int i = 2; i < 4; i++) h.setBlock(T.east(i), Blocks.STONE); var k = (ChestBlockEntity) h.getBlockEntity(C); k.setItem(0, new ItemStack(Registre.TUYAU.get(), 2)); k.setItem(1, new ItemStack(Items.DIRT, 2));
        CubionTuyau e = new CubionTuyau(Registre.CUBION_TUYAU.get(), l); e.poserSur(h.absolutePos(T), Direction.EAST); e.garnir(1, 2); e.contenir(List.of(new Posee(new Pose("essai:face-foreuse-diamant", 0, 0, 0, NORD)))); l.addFreshEntity(e); boolean[] vu = {false, false};
        h.startSequence().thenExecuteAfter(2, () -> { e.poserSur(h.absolutePos(T), Direction.EAST); e.aller(1, 0); })
        .thenExecuteFor(450, () -> { vu[0] |= e.contenu().get(0).reglage.getInt("fore") == Automate.MINE; vu[1] |= e.contenu().get(0).reglage.contains("soute"); })
        .thenExecute(() -> { String m = " " + e.contenu().get(0).reglage + " " + e.position().subtract(h.absoluteVec(Vec3.ZERO)) + " marche " + e.marche() + " devant " + e.devant(); for (int i = 1; i < 4; i++) h.assertTrue(h.getBlockState(T.east(i)).getBlock() instanceof TuyauBlock, "pas de tuyau en " + i + m); h.assertTrue(vu[0] && vu[1], "elle ne montre rien" + m); h.assertTrue(dans(h, C) == 2 + 2 && terre(h) == 0 && !e.contenu().get(0).reglage.contains("soute"), "au coffre : " + dans(h, C) + m);
            CompoundTag t = new CompoundTag(); e.save(t); h.assertTrue(t.toString().contains("face-foreuse-diamant"), "pas sauvée"); e.discard(); for (int i = 0; i < 4; i++) h.setBlock(T.east(i), Blocks.AIR); h.succeed(); });
    }
    @GameTest(template = "vide", batch = "machines2", timeoutTicks = 500) public static void deux_cents_tapis_vingt_foreuses(GameTestHelper h) {
        ServerLevel l = h.getLevel(); BlockPos A = new BlockPos(1, 1, 1), F = new BlockPos(3, 1, 2), M = F.north(), G = new BlockPos(0, 1, 4); List<Vec3> debuts = new ArrayList<>(); h.setBlock(A.south(), Blocks.CHEST); CadreBE a = null;
        for (int k = 0; k < 25; k++) { a = file(h, A, 8 * (k % 8), 16 * (k / 8)); debuts.add(en(h, A, 8 * (k % 8) + 4, 16 * (k / 8) + 8, 1)); } for (int y = 0; y < 4; y++) accus(h, a, 0, 16 * y + 8, 20); CadreBE f = poser(h, F); for (int i = 0; i < 20; i++) { Pose c = cubion(8 * (i % 8), 8 * (i / 8), 0); poser(h, F, c, foreuse(c, Direction.NORTH, "face-foreuse")); }
        for (int i = 0; i < 10; i++) accus(h, f, 6 * i, 0, 8 + 0 * i); h.setBlock(F.south(), Blocks.CHEST); h.setBlock(M, Blocks.STONE); long[] t = new long[4]; int[] mis = {0}, casses = {0}, dessus = {0};
        for (int i = 0; i < 200; i++) { int I = i; h.runAfterDelay(20 + i, () -> { for (Vec3 v : debuts) if (mettre(h, v, pierre(1))) mis[0]++; if (h.getBlockState(M).isAir()) { h.setBlock(M, Blocks.STONE); casses[0]++; } long x = System.nanoTime(); Convoi.tour(l); long y = System.nanoTime(); Automate.tour(l); long z = System.nanoTime(); if (I >= 100) { t[0] += y - x; t[1] = Math.max(t[1], y - x); t[2] += z - y; t[3] = Math.max(t[3], z - y); } if (I == 199) dessus[0] = voies(h).stream().mapToInt(v -> v.objets().size()).sum(); if (I % 60 == 0) ((ChestBlockEntity) h.getBlockEntity(A.south())).clearContent(); }); }
        h.runAfterDelay(225, () -> { int n = dessus[0]; System.out.printf("[nexus] %d tapis, %d objets dessus, %d passés ; 20 foreuses, %d blocs : tapis %.3f ms par tick (pire %.2f), foreuses %.3f (pire %.2f)%n", voies(h).stream().mapToInt(v -> v.bandes.size()).sum(), n, mis[0], casses[0], t[0] / 100e6, t[1] / 1e6, t[2] / 100e6, t[3] / 1e6); h.assertTrue(n > 200 && casses[0] >= 4, "trop peu : " + n + " " + casses[0] + " " + etat(h.getBlockEntity(F))); h.assertTrue((t[0] + t[2]) / 100e6 < 3, "trop lourd"); h.succeed(); });
    }
}
