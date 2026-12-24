package nexus;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.gametest.framework.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.*;
import net.neoforged.neoforge.gametest.*;

/** Ce qui vole : dans l'orbite d'essai, une poussée le lance, une autre l'arrête, et rien ne se perd ni ne se double. */
@GameTestHolder("nexus")
@PrefixGameTestTemplate(false)
public class EssaisEspace {
    private static Pose p(String id, int x, int y, int z, int r) { return new Pose(id.equals("cubion") || id.startsWith("bion_") ? id : "essai:" + id, x, y, z, r); }
    private static Pose VISEUR() { return p("viseur-etoiles", 26, 28, 28, 16); } private static Pose ION() { return p("propulseur-ionique", 30, 30, 36, 12); } private static Pose PILE() { return p("pile-18650", 33, 29, 32, 8); } private static Pose ROUE() { return p("roue-reaction", 29, 30, 29, 8); }
    /** L'ensemble « Engin spatial », pièce pour pièce. */
    private static List<Pose> ENGIN() { return new ArrayList<>(List.of(p("cubion", 28, 28, 28, 8), p("face-amarrage", 28, 28, 27, 8), p("panneau-depliant", 28, 36, 28, 4), p("antenne-deployable", 28, 27, 28, 0), PILE(), ROUE(), ION(), p("propulseur", 26, 34, 28, 8), p("propulseur", 26, 34, 34, 12), p("propulseur", 26, 31, 31, 16), p("propulseur", 36, 31, 31, 20), p("propulseur", 36, 34, 31, 4), p("propulseur", 36, 28, 31, 0), VISEUR())); }
    private static List<Pose> BORNE() { return List.of(p("cubion", 28, 28, 1, 8), p("face-amarrage", 28, 28, 0, 8), p("cubion", 28, 28, 9, 8), p("panneau-depliant", 28, 36, 1, 4), p("pile-lifepo4", 30, 29, 3, 8)); }
    private static ServerLevel orbite(GameTestHelper h) { Espace.essai("minecraft:the_end"); ServerLevel l = h.getLevel().getServer().getLevel(net.minecraft.world.level.Level.END); h.assertTrue(l != null && Espace.est(l) && Espace.champ(l), "pas d'orbite"); return l; }
    /** Un coin de vide à soi, éveillé. */
    private static BlockPos coin(ServerLevel l, int n) { BlockPos o = new BlockPos(250 + 110 * n, 100, 500); for (int x = -1; x <= 1; x++) for (int z = -2; z <= 2; z++) l.setChunkForced((o.getX() >> 4) + x, (o.getZ() >> 4) + z, true); for (BlockPos q : BlockPos.betweenClosed(o.offset(-8, -8, -31), o.offset(8, 8, 31))) if (l.getBlockEntity(q) instanceof CadreBE) l.removeBlock(q, false); return o; }
    private static CadreBE poser(GameTestHelper h, ServerLevel l, BlockPos o, Collection<Pose> q, int joules) { l.setBlock(o, Registre.CADRE.get().defaultBlockState(), 3); CadreBE b = (CadreBE) l.getBlockEntity(o); for (Pose x : q) { CompoundTag t = new CompoundTag(), r = new CompoundTag(); if (x.id().contains("pile")) { r.putInt("J", joules); t.put("r", r); } if (x.id().endsWith("roue-reaction")) { r.putBoolean("arret", true); t.put("r", r); } h.assertTrue(b.ajouter(x, CustomData.of(t)), "ne se pose pas : " + x); } return b; }
    /** Le seul engin autour de là. */
    private static CadreBE trouver(GameTestHelper h, ServerLevel l, BlockPos o, int pieces) { CadreBE un = null; for (BlockPos q : BlockPos.betweenClosed(o.offset(-5, -5, -30), o.offset(5, 5, 30))) if (l.isLoaded(q) && l.getBlockEntity(q) instanceof CadreBE b && Robot.est(b)) { h.assertTrue(un == null, "il est en double"); un = b; } h.assertTrue(un != null && un.poses().size() == pieces, "pièces : " + (un == null ? "aucune" : un.poses().size())); return un; }
    private static int gaz(CadreBE b) { int n = 0; for (Posee x : b.poses()) if (x.pose.id().equals("essai:propulseur")) n += Robot.gaz(x); return n; }
    private static String non(CadreBE b) { return Robot.examiner(Robot.de(b), b, null).non(); }
    private static void ordre(CadreBE b, int... l) { for (int i = 0; i < l.length; i += 2) Robot.ordre(b, b.poses().get(0), l[i], l[i + 1]); }
    private static double joules(CadreBE b) { return Robot.energie((ServerLevel) b.getLevel(), b); }

    @GameTest(template = "vide", timeoutTicks = 200) public static void une_poussee_et_il_file(GameTestHelper h) {
        ServerLevel l = orbite(h); BlockPos o = coin(l, 0); List<Pose> q = ENGIN(); q.remove(VISEUR()); poser(h, l, o, q, 30000);
        h.startSequence().thenExecuteAfter(10, () -> { CadreBE b = trouver(h, l, o, 13); h.assertTrue(non(b).isEmpty(), non(b)); Robot.manette(Robot.de(b), 1, 0, 5); Robot.manette(Robot.de(b), 0, 0, 0); })
        .thenExecuteAfter(60, () -> { CadreBE b = trouver(h, l, o, 13); int n = o.getZ() - b.getBlockPos().getZ(); h.assertTrue(n >= 5 && gaz(b) == 359, "une bouffée, puis il file : " + n + " blocs, gaz " + gaz(b)); Robot.manette(Robot.de(b), -1, 0, 5); Robot.manette(Robot.de(b), 0, 0, 0); })
        .thenExecuteAfter(12, () -> { BlockPos w = trouver(h, l, o, 13).getBlockPos(); h.runAfterDelay(30, () -> { CadreBE b = trouver(h, l, o, 13); h.assertTrue(b.getBlockPos().equals(w), "la poussée contraire ne l'arrête pas"); h.assertTrue(gaz(b) == 358, "gaz : " + gaz(b)); l.removeBlock(b.getBlockPos(), false); h.succeed(); }); });
    }
    @GameTest(template = "vide", timeoutTicks = 300) public static void avec_les_etoiles_il_s_arrete_et_tourne(GameTestHelper h) {
        ServerLevel l = orbite(h); BlockPos o = coin(l, 1); CadreBE a = poser(h, l, o, ENGIN(), 30000);
        h.startSequence().thenExecuteAfter(10, () -> ordre(trouver(h, l, o, 14), 0, 3, 1, 1, 0, 2)).thenExecuteAfter(120, () -> { CadreBE b = trouver(h, l, o, 14); h.assertTrue(b.getBlockPos().equals(o.offset(2, 0, -3)), "trois au nord, deux à droite : " + b.getBlockPos().subtract(o)); h.assertTrue(Robot.de(b).elan == null && gaz(b) < 360, "il dérive"); Robot.manette(Robot.de(b), 0, 0, 1, 5); Robot.manette(Robot.de(b), 0, 0, 0); })
        .thenExecuteAfter(40, () -> { CadreBE b = trouver(h, l, o, 14); int y = b.getBlockPos().getY() - o.getY(); h.assertTrue(y >= 1 && y <= 2 && Robot.de(b).elan == null, "un petit coup vers le haut : " + y); b.retirerSeule(b.poses().stream().filter(x -> x.pose.id().endsWith("roue-reaction")).findFirst().get()); ordre(b, 1, 1); })
        .thenExecuteAfter(20, () -> { CadreBE b = trouver(h, l, o, 13); h.assertTrue(Robot.de(b).mot.isEmpty() || !Robot.de(b).ordre(), "il tourne sans roue"); h.assertTrue(b.ajouter(p("magnetocoupleur", 40, 40, 40, 8)) == false || non(b).contains("ne tient pas"), "une pièce qui flotte le suit"); h.succeed(); });
    }
    @GameTest(template = "vide", timeoutTicks = 200) public static void l_ion_pousse_sans_gaz_et_de_plus_en_plus_vite(GameTestHelper h) {
        ServerLevel l = orbite(h); BlockPos o = coin(l, 2); List<Pose> q = ENGIN(); q.removeIf(x -> x.id().equals("essai:propulseur") || x.id().contains("panneau")); CadreBE a = poser(h, l, o, q, 30000); double[] e = {0};
        h.startSequence().thenExecuteAfter(10, () -> { e[0] = joules(trouver(h, l, o, 7)); Robot.manette(Robot.de(trouver(h, l, o, 7)), 1, 0, 400); }).thenExecuteAfter(35, () -> { int n = o.getZ() - trouver(h, l, o, 7).getBlockPos().getZ(); h.assertTrue(n >= 1 && n <= 2, "au départ, lent : " + n); })
        .thenExecuteAfter(125, () -> { CadreBE b = trouver(h, l, o, 7); int n = o.getZ() - b.getBlockPos().getZ(); h.assertTrue(n >= 6, "il n'accélère pas : " + n); h.assertTrue(joules(b) < e[0], "sans courant : " + e[0] + " → " + joules(b)); l.removeBlock(b.getBlockPos(), false); h.succeed(); });
    }
    @GameTest(template = "vide", timeoutTicks = 400) public static void il_s_amarre_se_remplit_et_repart(GameTestHelper h) {
        ServerLevel l = orbite(h); BlockPos o = coin(l, 3), s = o.south(5); CadreBE a = poser(h, l, o, ENGIN(), 2000); poser(h, l, s, BORNE(), 9000); double[] e = {0, 0}; int[] g = {0};
        h.startSequence().thenExecuteAfter(10, () -> ordre(trouver(h, l, o, 14), 1, 2, 0, 9)).thenExecuteAfter(110, () -> { CadreBE b = trouver(h, l, o, 14), k = (CadreBE) l.getBlockEntity(s); h.assertTrue(b.getBlockPos().equals(s.north()), "devant la borne : " + b.getBlockPos().subtract(o)); h.assertTrue(Amarrage.tenu(b) && Amarrage.tenu(k), "pas amarré : " + Robot.de(b).mot); h.assertTrue(non(b).equals("Amarré"), non(b)); e[0] = joules(b) + joules(k); e[1] = joules(b); g[0] = gaz(b); })
        .thenExecuteAfter(80, () -> { CadreBE b = trouver(h, l, o, 14), k = (CadreBE) l.getBlockEntity(s); h.assertTrue(joules(b) > e[1] + 15, "il ne se charge pas : " + e[1] + " → " + joules(b)); h.assertTrue(joules(b) + joules(k) < e[0] + 130, "du courant de nulle part"); h.assertTrue(gaz(b) == 360, "gaz : " + g[0] + " → " + gaz(b)); ordre(b, 0, -2); })
        .thenExecuteAfter(60, () -> { CadreBE b = trouver(h, l, o, 14), k = (CadreBE) l.getBlockEntity(s); h.assertTrue(b.getBlockPos().equals(s.north(3)) && !Amarrage.tenu(b) && !Amarrage.tenu(k), "il ne repart pas : " + b.getBlockPos().subtract(o)); h.assertTrue(k.poses().size() == 5, "la borne a changé"); h.succeed(); });
    }
    @GameTest(template = "vide", timeoutTicks = 100) public static void au_sol_il_est_trop_lourd(GameTestHelper h) {
        BlockPos o = new BlockPos(2, 2, 2); CadreBE b = poser(h, h.getLevel(), h.absolutePos(o), ENGIN(), 20000); h.startSequence().thenExecuteAfter(5, () -> { h.assertTrue(non(b).startsWith("Trop lourd"), non(b)); ordre(b, 0, 2); }).thenExecuteAfter(30, () -> { h.assertTrue(h.getLevel().getBlockEntity(h.absolutePos(o)) == b && gaz(b) == 360, "il a décollé"); h.succeed(); });
    }
    @GameTest(template = "vide", timeoutTicks = 100) public static void rien_n_y_tombe(GameTestHelper h) {
        ServerLevel l = orbite(h); BlockPos o = coin(l, 4); var v = EntityType.COW.create(l); v.setNoAi(false); v.moveTo(o.getX() + .5, o.getY(), o.getZ() + .5); l.addFreshEntity(v); var i = new net.minecraft.world.entity.item.ItemEntity(l, o.getX() + 3.5, o.getY(), o.getZ() + .5, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.SAND)); i.setDeltaMovement(0, 0, 0); l.addFreshEntity(i);
        h.runAfterDelay(60, () -> { h.assertTrue(v.isAlive() && v.getY() > o.getY() - 1.5 && i.getY() > o.getY() - 1.5, "ils tombent : " + v.getY() + " " + i.getY()); v.discard(); i.discard(); h.succeed(); });
    }
    /** Une face solaire sur le dessus d'un cubion, au jour : elle remplit la pile. */
    @GameTest(template = "vide", timeoutTicks = 200) public static void une_face_au_soleil(GameTestHelper h) {
        h.getLevel().setDayTime(6000); BlockPos o = new BlockPos(2, 4, 2); CadreBE b = poser(h, h.getLevel(), h.absolutePos(o), List.of(p("cubion", 28, 28, 28, 8), PILE(), p("panneau-depliant", 28, 36, 28, 4)), 1000); double[] e = {0};
        h.startSequence().thenExecuteAfter(20, () -> e[0] = joules(b)).thenExecuteAfter(120, () -> { h.assertTrue(joules(b) > e[0] + 5, "à plat, dessus : " + e[0] + " → " + joules(b)); h.succeed(); });
    }
}
