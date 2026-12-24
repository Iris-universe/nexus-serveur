package nexus;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.gametest.framework.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.*;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.gametest.*;

/** Copier une forme, en découper une : ce qui en sort ressemble à ce qu'on voit, et rien n'apparaît de nulle part. */
@GameTestHolder("nexus")
@PrefixGameTestTemplate(false)
public class EssaisScan {
    private static final BlockPos A = new BlockPos(2, 2, 3);
    private static Pose p(String id, int x, int y, int z, int r) { return new Pose(id.equals("cubion") ? id : "essai:" + id, x, y, z, r); }
    private static CadreBE poser(GameTestHelper h, BlockPos o, Pose... l) { h.setBlock(o, Registre.CADRE.get()); CadreBE b = h.getBlockEntity(o); for (Pose q : l) { CompoundTag t = new CompoundTag(), r = new CompoundTag(); if (q.id().contains("pile")) r.putInt("J", 12000); if (q.id().contains("scan") || q.id().contains("laser")) r.putBoolean("arret", true); t.put("r", r); h.assertTrue(b.ajouter(q, CustomData.of(t)), "ne se pose pas : " + q); } return b; }
    private static CadreBE scanner(GameTestHelper h) { return poser(h, A, p("cubion", 28, 0, 28, 8), p("pile-lifepo4", 30, 0, 30, 8), p("scanner-3d", 30, 2, 26, 8)); }
    private static Posee la(CadreBE b, String id) { for (Posee x : b.poses()) if (x.pose.id().endsWith(id)) return x; return null; }
    private static double plein(Modele m) { double v = 0; for (int i = 0; i < m.nombre(); i++) { float[] b = m.boite(i); v += (b[3] - b[0]) * (b[4] - b[1]) * (b[5] - b[2]); } return v / (m.mm()[0] * (double) m.mm()[1] * m.mm()[2]); }

    @GameTest(template = "vide", timeoutTicks = 200) public static void il_copie_une_marche_et_l_imprimante_la_propose(GameTestHelper h) {
        CadreBE b = scanner(h); h.setBlock(A.north(), Blocks.OAK_STAIRS); h.startSequence().thenExecuteAfter(4, () -> Automate.regler(b, la(b, "scanner-3d"), true)).thenExecuteAfter(30, () -> h.assertTrue(la(b, "scanner-3d").reglage.getInt("fore") == Automate.MINE && Scan.lire(la(b, "scanner-3d")) == null, "trop vite, ou pas parti : " + la(b, "scanner-3d").reglage))
        .thenExecuteAfter(50, () -> { Modele m = Scan.lire(la(b, "scanner-3d")); h.assertTrue(m != null && Arrays.equals(m.mm(), new int[]{128, 128, 128}) && Math.abs(plein(m) - .75) < .01 && m.nombre() <= 3, "une marche : " + (m == null ? "rien" : Arrays.toString(m.mm()) + plein(m) + " " + m.nombre())); h.assertTrue(Automate.arretee(la(b, "scanner-3d")), "il recommence");
            var l = Scan.pres(h.getLevel(), h.absolutePos(A.east())); h.assertTrue(l.size() == 1 && l.get(0).cle().endsWith("essai:scanner-3d") && Scan.pres(h.getLevel(), h.absolutePos(A).east(20)).isEmpty(), "proposé : " + l); h.succeed(); });
    }
    @GameTest(template = "vide", timeoutTicks = 100) public static void une_maison_sans_son_sol_et_une_piece_a_sa_taille(GameTestHelper h) {
        CadreBE b = scanner(h); for (int x = 0; x < 5; x++) for (int z = 0; z < 5; z++) h.setBlock(new BlockPos(x, 1, z), Blocks.DIRT); for (int x = 1; x < 4; x++) for (int y = 2; y < 5; y++) h.setBlock(new BlockPos(x, y, 1), Blocks.OAK_PLANKS); h.setBlock(new BlockPos(2, 2, 1), Blocks.OAK_FENCE); Posee s = la(b, "scanner-3d");
        var v = Scan.viser(h.getLevel(), b, s); Modele m = v == null ? null : v.modele(); h.assertTrue(m != null && Arrays.equals(m.mm(), new int[]{128, 128, 43}) && m.nom().contains("9 blocs"), "le mur : " + (m == null ? "rien" : m.nom() + Arrays.toString(m.mm())));
        poser(h, A.north(), p("cubion", 10, 0, 10, 8)); m = Scan.viser(h.getLevel(), b, s).modele(); h.assertTrue(m != null && Arrays.equals(m.mm(), new int[]{128, 128, 128}) && plein(m) < .5, "un cubion, à sa vraie taille : " + (m == null ? "rien" : Arrays.toString(m.mm()) + plein(m)));
        h.setBlock(A.north(), Blocks.AIR); for (int x = 1; x < 4; x++) for (int y = 2; y < 5; y++) h.setBlock(new BlockPos(x, y, 1), Blocks.AIR); h.assertTrue(Scan.viser(h.getLevel(), b, s) == null, "il voit le vide"); h.succeed();
    }
    @GameTest(template = "vide", timeoutTicks = 200) public static void une_grosse_construction_tient_en_256_boites(GameTestHelper h) {
        List<AABB> l = new ArrayList<>(); var r = new Random(3); for (int i = 0; i < 3000; i++) { int x = r.nextInt(16), y = r.nextInt(16), z = r.nextInt(16); l.add(new AABB(x, y, z, x + 1, y + .5 + r.nextInt(2) * .5, z + 1)); } AABB a = l.get(0); for (AABB q : l) a = a.minmax(q); Modele m = null; long d = Long.MAX_VALUE; StringBuilder tous = new StringBuilder(); for (int i = 0; i < 5; i++) { long t = System.nanoTime(); m = new Scan.Vise("Fouillis", l, a).modele(); long x = (System.nanoTime() - t) / 1_000_000; tous.append(x).append(' '); d = Math.min(d, x); } /* le plus court : son vrai coût, sans la machine qui rame à côté */ System.out.println("[nexus] scanner 3000 blocs : " + m.nombre() + " boîtes, " + tous + "ms"); h.assertTrue(m.refus() == null && d < 100, m.refus() + " " + d + " ms"); h.succeed();
    }
    @GameTest(template = "vide", timeoutTicks = 200) public static void le_laser_decoupe_ce_qui_tient(GameTestHelper h) {
        boolean[][] m = new boolean[16][16]; for (int y = 0; y < 16; y++) for (int x = 0; x < 16; x++) m[y][x] = x < 4 || x == 9 && y == 9; boolean[][] t = Scan.tenir(m); h.assertTrue(t[3][3] && !t[9][9], "le point isolé ne tombe pas"); h.assertTrue(Scan.plaque(new boolean[16][16]) == null, "une plaque vide");
        CadreBE b = poser(h, A, p("cubion", 28, 0, 28, 8), p("pile-lifepo4", 30, 0, 30, 8), p("laser-decoupe", 30, 2, 24, 8), p("face-dessin", 28, 8, 28, 4)); byte[] d = new byte[256]; for (int i = 0; i < 256; i++) d[i] = (byte) (i % 16 < 8 ? 63 : 0); la(b, "face-dessin").reglage.putByteArray(Affiche.DESSIN, d); h.setBlock(A.north(), Blocks.CHEST); coffre(h).setItem(0, new ItemStack(Items.OAK_PLANKS, 2)); coffre(h).setItem(1, new ItemStack(Items.IRON_INGOT, 2));
        h.startSequence().thenExecuteAfter(4, () -> Automate.regler(b, la(b, "laser-decoupe"), true)).thenExecuteAfter(80, () -> {
            var c = coffre(h); ItemStack s = c.getItem(2); h.assertTrue(c.countItem(Items.OAK_PLANKS) == 1 && c.countItem(Items.IRON_INGOT) == 2 && s.getCount() == 4, "coffre : " + c.getItem(0) + c.getItem(1) + s + la(b, "laser-decoupe").reglage); String id = s.get(Registre.ID_PIECE.get()); var k = Catalogue.bion(id); h.assertTrue(k != null && k.plaque() && Arrays.equals(k.enMm(), new int[]{128, 128, 16}), "" + id);
            h.assertTrue(b.ajouter(new Pose(id, 28, 0, 36, 12)), "elle ne se clipse pas sur le cubion"); h.assertTrue(Automate.arretee(la(b, "laser-decoupe")), "il recommence tout seul"); h.succeed(); });
    }
    private static net.minecraft.world.level.block.entity.ChestBlockEntity coffre(GameTestHelper h) { return h.getBlockEntity(A.north()); }
}
