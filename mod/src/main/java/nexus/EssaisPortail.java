package nexus;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.gametest.framework.*;
import net.minecraft.nbt.*;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.gametest.*;

/** Le portail et son cadre rectangulaire : le monter, le nourrir, le commander par ses connecteurs. */
@GameTestHolder("nexus")
@PrefixGameTestTemplate(false)
public class EssaisPortail {
    private static final BlockPos C = new BlockPos(5, 2, 6);
    /** c : la case vide du bas. */
    static Cadre cadre(GameTestHelper h, BlockPos c, boolean large, int w, int hh, boolean coins) { Cadre k = new Cadre(h.absolutePos(c), large, w, hh); for (BlockPos p : k.bord()) mettre(h, p, true); if (coins) for (BlockPos p : k.coins()) mettre(h, p, true); return k; }
    private static void mettre(GameTestHelper h, BlockPos p, boolean oui) { h.getLevel().setBlock(p, oui ? Registre.ANNEAU.get().defaultBlockState() : Blocks.AIR.defaultBlockState(), 3); }
    private static Courant.Noeud noeud(GameTestHelper h, Cadre k) { return Courant.de(h.getLevel()).pupitre(k.coin().below()); }
    /** Un générateur câblé droit sur le cadre, avec tant de joules. */
    private static BlockPos nourrir(GameTestHelper h, Cadre k, double j) { BlockPos g = k.la(-1, 0).offset(k.large() ? 0 : 3, 0, k.large() ? 3 : 0); var l = h.getLevel(); l.setBlock(g, Registre.ELEC.get(Courant.Genre.GENERATEUR).get().defaultBlockState(), 3); Courant c = Courant.de(l); c.poser(g, Courant.Genre.GENERATEUR); c.remplir(l, g, j); h.runAfterDelay(2, () -> { String non = c.relier(Borne.de(g), new Borne(k.la(-1, 0), 1)); h.assertTrue(non == null, "câble refusé : " + non); }); return g; }
    private static void remplir(GameTestHelper h, Cadre k) { Courant.de(h.getLevel()).remplir(h.getLevel(), noeud(h, k), 1e9); }
    private static List<Porte> portes(GameTestHelper h) { return h.getLevel().getEntitiesOfClass(Porte.class, new AABB(h.absolutePos(new BlockPos(7, 5, 7))).inflate(9), p -> p.grande() && !p.prepare()); }
    /** Les portes encore fermées, qui préparent l'autre côté. */
    private static List<Porte> pas(GameTestHelper h) { return h.getLevel().getEntitiesOfClass(Porte.class, new AABB(h.absolutePos(new BlockPos(7, 5, 7))).inflate(9), Porte::prepare); }
    private static double R(double part) { return Portail.regle.reserve() * part; }
    private static Adresse ici(GameTestHelper h, double x, double y, double z) { return Adresse.ici(h.getLevel(), h.absoluteVec(new Vec3(x, y, z))); }
    /** Ce bion se clipse au milieu de la face n de ce bloc du cadre, comme un joueur qui la vise n'importe où. */
    private static Posee clipser(GameTestHelper h, BlockPos p, Direction n, String id) {
        var l = h.getLevel(); CadreBE b = (CadreBE) l.getBlockEntity(p); double[] ou = {300, 700, 300}; ou[n.getAxis().ordinal()] = n.getAxisDirection() == Direction.AxisDirection.POSITIVE ? 1024 : 0;
        var c = Connecteur.viser(p, b.poses().get(0), ou, n, false, Catalogue.bion(id), new net.minecraft.nbt.CompoundTag(), Rot.de(Direction.NORTH), false); h.assertTrue(c != null, id + " ne trouve pas le connecteur"); if (!(l.getBlockEntity(c.pos()) instanceof CadreBE)) l.setBlock(c.pos(), Registre.CADRE.get().defaultBlockState(), 3); CadreBE v = (CadreBE) l.getBlockEntity(c.pos()); h.assertTrue(v.ajouter(c.pose()), id + " ne se clipse pas"); return v.trouver(c.pose());
    }
    private static CadreBE be(GameTestHelper h, Cadre k, int a, int b, Direction n) { return (CadreBE) h.getLevel().getBlockEntity(k.la(a, b).relative(n)); }

    /** Posé de travers, un anneau se reprend à la main, en survie ; un bloc de pièces, lui, ne se casse jamais d'un coup. */
    @GameTest(template = "grand") public static void un_anneau_mal_pose_se_reprend(GameTestHelper h) {
        ServerPlayer j = EssaisEnsemble.joueur(h); BlockPos a = h.absolutePos(C), b = a.above(3); h.getLevel().setBlock(a, Registre.ANNEAU.get().defaultBlockState(), 3); h.getLevel().setBlock(b, Registre.CADRE.get().defaultBlockState(), 3);
        for (BlockPos p : List.of(a, b)) h.assertTrue(net.neoforged.neoforge.common.CommonHooks.onLeftClickBlock(j, p, Direction.UP, net.minecraft.network.protocol.game.ServerboundPlayerActionPacket.Action.START_DESTROY_BLOCK).isCanceled() == (p == b), p == a ? "l'anneau ne se casse plus" : "le bloc de pièces se casse d'un coup");
        j.gameMode.destroyBlock(a); h.assertTrue(h.getLevel().getBlockState(a).isAir() && h.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(a).inflate(2), i -> i.getItem().is(Registre.ANNEAU.get().asItem())).size() == 1, "l'anneau est perdu"); h.succeed();
    }

    /** De la terre dans la main, contre un cadre pas fini : elle se pose. Le cadre fermé, le clic le montre. */
    @GameTest(template = "grand") public static void un_bloc_se_pose_sur_un_cadre_pas_fini(GameTestHelper h) {
        ServerPlayer j = EssaisEnsemble.joueur(h); var l = h.getLevel(); BlockPos a = h.absolutePos(C); mettre(h, a, true); ItemStack t = new ItemStack(Items.DIRT, 2); var m = net.minecraft.world.InteractionHand.MAIN_HAND; j.setItemInHand(m, t);
        j.gameMode.useItemOn(j, l, t, m, new BlockHitResult(Vec3.atCenterOf(a).add(0, .5, 0), Direction.UP, a, false)); h.assertTrue(l.getBlockState(a.above()).is(Blocks.DIRT), "la terre ne se pose pas sur l'anneau"); mettre(h, a, false); l.setBlock(a.above(), Blocks.AIR.defaultBlockState(), 3);
        Cadre k = cadre(h, C, true, 2, 3, false); BlockPos b = k.bord().iterator().next(); for (BlockPos p : k.bord()) if (p.getY() > b.getY()) b = p;
        h.assertTrue(l.getBlockState(b).useItemOn(t, l, j, m, new BlockHitResult(Vec3.atCenterOf(b).add(0, .5, 0), Direction.UP, b, false)) == net.minecraft.world.ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION, "le cadre fermé ne se montre plus"); h.succeed();
    }

    /** La liste : le Nether d'abord, là où l'on est après. Et un portail ne s'ouvre pas sur lui-même. */
    @GameTest(template = "grand") public static void le_monde_ou_l_on_est_vient_apres(GameTestHelper h) {
        var l = h.getLevel(); ServerPlayer j = EssaisEnsemble.joueur(h); var t = TabletteItem.lieux(j, Acces.SIMPLE).stream().filter(x -> x.univers().isEmpty() && x.ok()).map(Reseau.Lieu::dimension).toList(); h.assertTrue(t.getFirst().equals("minecraft:the_nether") && t.getLast().equals(Acces.nom(l)), "l'ordre : " + t);
        Cadre k = cadre(h, C, true, 2, 3, false); nourrir(h, k, 400_000); String d = Acces.nom(l); Vec3 v = k.pied();
        h.startSequence().thenExecuteAfter(3, () -> { String non = Portail.ouvrir(l, k.coin().below(), new Adresse("", d, v.x, Adresse.SURFACE, v.z, "")); h.assertTrue(non != null && non.startsWith("C'est ici"), "vers lui-même : " + non); non = Portail.ouvrir(l, k.coin().below(), new Adresse("", d, v.x + 40, v.y, v.z, "")); h.assertTrue(non == null, "plus loin, refusé : " + non); }).thenSucceed();
    }
    /** Au milieu d'un lac de lave, l'arrivée glisse jusqu'au bord ; sur un sol sec, elle ne bouge pas ; une hauteur choisie se respecte. */
    @GameTest(template = "grand") public static void on_n_arrive_pas_dans_la_lave(GameTestHelper h) {
        var l = h.getLevel(); l.getChunk(31250, 31250); BlockPos c = l.getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, new BlockPos(500005, 0, 500005)); /* en plein air : un essai a un toit */ String d = l.dimension().location().toString(); Adresse a = new Adresse("", d, c.getX() + .5, Adresse.SURFACE, c.getZ() + .5, ""); h.assertTrue(a.equals(Porte.sure(l, a)), "un sol sec, et elle bouge : " + Porte.sure(l, a));
        for (BlockPos p : BlockPos.betweenClosed(c.offset(-3, -1, -3), c.offset(3, -1, 3))) l.setBlock(p, Blocks.LAVA.defaultBlockState(), 2);
        Adresse b = Porte.sure(l, a); h.assertTrue(b != null && !b.equals(a) && Math.hypot(b.x() - a.x(), b.z() - a.z()) < 13 && Porte.tient(l, Porte.arrivee(l, b), 4) && !Porte.tient(l, Porte.arrivee(l, a), 2), "dans la lave : " + b);
        Adresse e = new Adresse("", d, a.x(), c.getY(), a.z(), ""); h.assertTrue(e == Porte.sure(l, e), "une hauteur choisie a changé"); for (BlockPos p : BlockPos.betweenClosed(c.offset(-3, -1, -3), c.offset(3, -1, 3))) l.setBlock(p, Blocks.STONE.defaultBlockState(), 2); h.succeed();
    }
    /** Le vrai Nether : de vingt endroits au hasard, on arrive toujours debout. */
    @GameTest(template = "grand", timeoutTicks = 2400) public static void au_nether_on_arrive_debout(GameTestHelper h) {
        var n = h.getLevel().getServer().getLevel(Level.NETHER); int bouge = 0, rien = 0; Random r = new Random(7);
        for (int i = 0; i < 20; i++) { Adresse a = new Adresse("", "minecraft:the_nether", r.nextInt(4000) + .5, Adresse.SURFACE, r.nextInt(4000) + .5, ""), b = Porte.sure(h.getLevel(), a); if (b == null) rien++; else { h.assertTrue(Porte.tient(n, Porte.arrivee(n, b), 2), "il tombe : " + b); if (!b.equals(a)) bouge++; } }
        com.mojang.logging.LogUtils.getLogger().info("Nether : {} arrivées sur 20 déplacées, {} refusées", bouge, rien); h.assertTrue(rien < 5, "trop de refus : " + rien); h.succeed();
    }

    @GameTest(template = "grand") public static void toutes_les_tailles_dans_les_deux_sens(GameTestHelper h) {
        BlockPos o = new BlockPos(3, 2, 3); var l = h.getLevel(); Courant c = Courant.de(l); int avant = c.portails.size();
        for (boolean large : new boolean[]{true, false}) for (int[] t : new int[][]{{1, 2, 0}, {3, 3, 0}, {5, 2, 1}, {2, 7, 1}, {8, 8, 0}, {8, 8, 1}}) {
            Cadre k = cadre(h, o, large, t[0], t[1], t[2] == 1); var n = noeud(h, k); String q = t[0] + " × " + t[1] + (large ? " est-ouest" : " nord-sud"); h.assertTrue(n != null && n.portail.cadre.equals(k), q + " : pas de portail"); h.assertTrue(Math.abs(n.reserve() - R(t[0] * t[1] / 9.0)) < 1, q + " : réserve " + n.reserve());
            h.assertTrue(c.portails.size() == avant + 1, q + " : " + c.portails.size() + " portails"); for (BlockPos p : k.blocs(l)) mettre(h, p, false); h.assertTrue(c.portails.size() == avant, q + " : il en reste");
        }
        cadre(h, o, true, 1, 1, true); h.assertTrue(c.pupitre(h.absolutePos(o.below())) == null, "1 × 1 accepté"); h.succeed();
    }
    @GameTest(template = "grand") public static void un_trou_un_bouchon_et_un_cadre_agrandi(GameTestHelper h) {
        var l = h.getLevel(); Cadre k = cadre(h, C, true, 3, 3, false); var n = noeud(h, k); nourrir(h, k, 400_000); remplir(h, k); Adresse a = ici(h, 6.5, 2, 9.5); BlockPos trou = k.la(3, 1);
        l.setBlock(k.la(1, 1), Blocks.STONE.defaultBlockState(), 3); String non = Portail.ouvrir(l, k.coin().below(), a); h.assertTrue(non != null && non.contains("bouche"), "bouché : " + non); l.removeBlock(k.la(1, 1), false);
        h.startSequence().thenExecuteAfter(3, () -> { String m = Portail.ouvrir(l, k.coin().below(), a); h.assertTrue(m == null, "refusé : " + m); }).thenExecuteAfter(12, () -> { h.assertTrue(portes(h).size() == 2, "il ne s'ouvre pas"); mettre(h, trou, false); h.assertTrue(!n.portail.ouvert(), "un trou, et il reste ouvert"); var x = Cadre.manque(l, k.coin().below()); h.assertTrue(x.places().equals(List.of(trou)), "il manque " + x); h.assertTrue(Portail.ouvrir(l, k.coin().below(), a) != null, "ouvert avec un trou"); })
        .thenExecuteAfter(3, () -> { h.assertTrue(portes(h).isEmpty(), "les portes restent"); remplir(h, k); mettre(h, trou, true); h.assertTrue(noeud(h, k).portail.entier && noeud(h, k).portail.vers.equals(a) && noeud(h, k).energie > R(.9), "réparé, il a tout oublié");
            // un étage de plus : la destination et la réserve suivent
            for (int i = 0; i < 3; i++) { mettre(h, k.la(i, 3), false); mettre(h, k.la(i, 4), true); } mettre(h, k.la(-1, 3), true); mettre(h, k.la(3, 3), true); var g = noeud(h, k); h.assertTrue(g != null && g.portail.entier && g.portail.cadre.h() == 4 && a.equals(g.portail.vers) && g.energie > R(.9), "agrandi : " + (g == null ? null : g.portail.cadre + " " + g.energie)); h.assertTrue(l.getEntitiesOfClass(Porte.class, new AABB(k.coin()).inflate(8)).isEmpty(), "ouvert sans rien"); h.succeed(); });
    }
    @GameTest(template = "grand", timeoutTicks = 1100) public static void il_se_charge_s_ouvre_vacille_et_se_rouvre_seul(GameTestHelper h) {
        var l = h.getLevel(); Cadre k = cadre(h, C, true, 3, 3, false); BlockPos p = k.coin().below(); Courant c = Courant.de(l); Adresse a = ici(h, 6.5, 2, 9.5); BlockPos g = nourrir(h, k, 400_000); String non = Portail.ouvrir(l, p, a); h.assertTrue(non == null && noeud(h, k).portail.charge0() && !noeud(h, k).portail.ouvert() && portes(h).isEmpty() && pas(h).isEmpty(), "sans courant, il retient où il ira et attend : " + non); int[] n = {0}; Borne b = new Borne(k.la(-1, 0), 1);
        h.startSequence().thenExecuteAfter(4, () -> c.remplir(l, noeud(h, k), R(.26) - Courant.maintenant(noeud(h, k), l.getGameTime()))).thenExecuteAfter(2, () -> {
            int m = 0; for (BlockPos q : k.bord()) if (l.getBlockState(q).getValue(CadreBlock.LUMIERE) > 0) m++; h.assertTrue(m == 3 && l.getBlockState(p).getValue(CadreBlock.LUMIERE) > 0, "26 % : 3 blocs allumés en partant du bas, pas " + m); remplir(h, k); String x = Portail.ouvrir(l, p, a); h.assertTrue(x == null, "refusé : " + x); })
        .thenExecuteAfter(12, () -> {
            var q = noeud(h, k); c.aJour(l); h.assertTrue(q.flux == -150 && q.energie == 0, "tenir coûte 150 W : " + q.flux + " " + q.energie); double joules = Courant.maintenant(c.noeud(g), l.getGameTime()); long r = q.portail.fin - l.getGameTime(); h.assertTrue(Math.abs(r - Portail.VACILLE - joules / 150 * 20) < 40, "il tient " + r / 20 + " s"); })
        .thenExecuteAfter(20, () -> { h.assertTrue(portes(h).size() == 2 && portes(h).stream().allMatch(x -> x.largeur() == 3 && x.hauteur() == 3 && x.reste() > 40_000 && !x.faible()), "les deux bouts ne disent pas le temps"); c.couper(Borne.de(g), b); })
        .thenExecuteAfter(100, () -> { h.assertTrue(portes(h).size() == 2 && portes(h).stream().allMatch(Porte::faible), "sans courant il vacille d'abord, des deux côtés"); c.relier(Borne.de(g), b); })
        .thenExecuteAfter(20, () -> { h.assertTrue(portes(h).size() == 2 && portes(h).stream().noneMatch(Porte::faible), "le courant revient : il tient"); c.couper(Borne.de(g), b); })
        .thenExecuteAfter(570, () -> h.assertTrue(portes(h).size() == 2, "fermé avant 30 s")).thenExecuteAfter(110, () -> { h.assertTrue(portes(h).isEmpty() && !noeud(h, k).portail.ouvert(), "sans courant, les deux côtés se ferment"); c.relier(Borne.de(g), b); c.remplir(l, g, 1e6); remplir(h, k); })
        .thenExecuteAfter(60, () -> { h.assertTrue(portes(h).size() == 2, "le courant revenu, il ne se rouvre pas"); Portail.fermer(l, p); remplir(h, k); }).thenExecuteAfter(60, () -> { h.assertTrue(portes(h).isEmpty(), "fermé à la main, il se rouvre"); h.succeed(); });
    }
    @GameTest(template = "grand", timeoutTicks = 200) public static void ce_qui_est_clipse_le_nourrit_et_le_commande(GameTestHelper h) {
        var l = h.getLevel(); Cadre k = cadre(h, C, false, 1, 2, true); BlockPos p = k.coin().below(); Adresse a = ici(h, 9.5, 2, 9.5); Direction E = Direction.EAST;
        Posee pile = clipser(h, k.la(1, 0), E, "face_batterie"), badge = clipser(h, k.la(-1, 1), E, "bion_nfc"), relais = clipser(h, k.la(-1, 0), E, "bion_interface"), mur = clipser(h, k.la(0, 2), E, "face_matrice"); CadreBE bb = be(h, k, -1, 1, E), bi = be(h, k, -1, 0, E), bm = be(h, k, 0, 2, E);
        h.startSequence().thenExecuteAfter(4, () -> { var n = noeud(h, k); h.assertTrue(n.circuit.courant && n.flux == 0, "sans destination, il prend du courant : " + n.flux); String non = Portail.ouvrir(l, p, a); h.assertTrue(non == null, "refusé : " + non); h.assertTrue(n.flux < 0, "une face batterie ne le charge pas : " + n.flux); remplir(h, k); })
        .thenExecuteAfter(12, () -> { h.assertTrue(noeud(h, k).flux == -33 && mur.on && mur.reglage.contains("auto"), "33 W, et la matrice montre où il mène : " + noeud(h, k).flux); byte[] d = mur.reglage.getByteArray("dessin").clone(); bb.impulsion(badge, 40); h.assertTrue(!noeud(h, k).portail.ouvert(), "le badge ne ferme pas"); remplir(h, k); h.getLevel(); mur.reglage.putByteArray("avant", d); })
        .thenExecuteAfter(50, () -> { h.assertTrue(!Arrays.equals(mur.reglage.getByteArray("dessin"), mur.reglage.getByteArray("avant")), "la matrice ne change pas"); remplir(h, k); bb.impulsion(badge, 40); }).thenExecuteAfter(12, () -> { h.assertTrue(noeud(h, k).portail.ouvert(), "le badge n'ouvre pas"); bb.impulsion(badge, 40); h.assertTrue(noeud(h, k).portail.ouvert(), "un signal qui dure le referme"); })
        .thenExecuteAfter(50, () -> { bi.basculerVers(relais, false); h.assertTrue(!noeud(h, k).portail.ouvert(), "l'interface à faux ne ferme pas"); remplir(h, k); bi.basculerVers(relais, true); }).thenExecuteAfter(12, () -> { h.assertTrue(noeud(h, k).portail.ouvert(), "l'interface à vrai n'ouvre pas"); h.assertTrue(noeud(h, k).portail.etat(l, noeud(h, k), 3) && Portail.de(bi, relais) == noeud(h, k), "ce qu'un programme en lit"); bm.retirer(mur); h.assertFalse(mur.reglage.contains("dessin"), "la matrice garde le dessin du portail");
            l.setBlock(k.la(0, 2).above(), Blocks.REDSTONE_BLOCK.defaultBlockState(), 3); })
        .thenExecuteAfter(4, () -> { l.removeBlock(k.la(0, 2).above(), false); h.assertTrue(!noeud(h, k).portail.ouvert(), "la redstone tombe : il se ferme"); h.succeed(); });
    }
    @GameTest(template = "grand", timeoutTicks = 1400) public static void on_choisit_il_se_charge_et_s_ouvre_seul(GameTestHelper h) {
        var l = h.getLevel(); Cadre k = cadre(h, C, true, 3, 3, false); BlockPos p = k.coin().below(); Courant c = Courant.de(l); Adresse a = ici(h, 6.5, 2, 9.5), b = ici(h, 6.5, 2, 11.5); BlockPos g = nourrir(h, k, 1e6); Borne q = new Borne(k.la(-1, 0), 1); double[] e = {0}; UUID[] u = {null};
        h.startSequence().thenExecuteAfter(20, () -> { var n = noeud(h, k); h.assertTrue(n.circuit.courant && n.flux == 0 && n.energie == 0 && pas(h).isEmpty(), "sans destination, il se charge : " + n.flux + " W, " + n.energie);
            // refusé dès le choix, sans rien prendre
            for (Adresse x : List.of(new Adresse("nulle-part", "minecraft:overworld", 0, 60, 0, ""), new Adresse("", "nexus:absente", 0, 60, 0, ""))) { String non = Portail.ouvrir(l, p, x); c.aJour(l); h.assertTrue(non != null && !n.portail.charge0() && n.flux == 0 && n.portail.vers == null, "accepté : " + x); }
            h.assertTrue(Portail.ouvrir(l, p, a) == null && n.flux == -500, "il ne se charge pas : " + n.flux); })
        .thenExecuteAfter(80, () -> { var n = noeud(h, k); e[0] = Courant.maintenant(n, l.getGameTime()); var d = pas(h); h.assertTrue(Math.abs(e[0] - 2000) < 100 && portes(h).isEmpty() && d.size() == 1 && d.get(0).charge() > .2f && !d.get(0).coupee() && d.get(0).charge() < .3f, "un quart : " + e[0] + " J, " + d); u[0] = d.get(0).getUUID();
            h.assertTrue(n.portail.etat(l, n, 6) && n.portail.etat(l, n, 8) && n.portail.etat(l, n, 0) && !n.portail.etat(l, n, 3) && !n.portail.etat(l, n, 7) && !n.portail.etat(l, n, 9), "ce qu'un programme en lit");
            // changer d'avis : l'énergie reste, seul ce qui se prépare recommence
            h.assertTrue(Portail.ouvrir(l, p, b) == null, "il refuse de changer"); h.assertTrue(Courant.maintenant(n, l.getGameTime()) >= e[0] - 1 && b.equals(n.portail.vers), "changer d'avis coûte"); })
        .thenExecuteAfter(4, () -> { var d = pas(h); h.assertTrue(d.size() == 1 && !d.get(0).getUUID().equals(u[0]) && d.get(0).vers().equals(b), "l'ancienne préparation reste : " + d); c.couper(Borne.de(g), q); })
        .thenExecuteAfter(40, () -> { var n = noeud(h, k); e[0] = Courant.maintenant(n, l.getGameTime()); h.assertTrue(pas(h).size() == 1 && pas(h).get(0).coupee() && e[0] > 2000, "coupé, il vacille et garde sa charge : " + e[0]); })
        .thenExecuteAfter(60, () -> { h.assertTrue(Courant.maintenant(noeud(h, k), l.getGameTime()) == e[0], "coupé, sa charge bouge"); c.relier(Borne.de(g), q); })
        .thenExecuteAfter(80, () -> { var n = noeud(h, k); double x = Courant.maintenant(n, l.getGameTime()); h.assertTrue(x > e[0] + 1800 && x < e[0] + 2200 && !pas(h).get(0).coupee(), "il ne reprend pas où il en était : " + e[0] + " → " + x);
            // annuler, puis repartir au bouton : la dernière destination choisie
            Portail.fermer(l, p); h.assertTrue(pas(h).isEmpty() && !n.portail.charge0(), "annulé, il continue"); c.aJour(l); h.assertTrue(n.flux == 0 && Courant.maintenant(n, l.getGameTime()) >= x - 1, "annuler coûte"); Portail.signal(l, p, true); c.aJour(l); h.assertTrue(n.portail.charge0() && n.flux == -500, "un signal ne repart pas"); Portail.signal(l, p, true); h.assertTrue(n.portail.charge0(), "rappuyer l'arrête"); })
        .thenExecuteAfter(440, () -> { var n = noeud(h, k); h.assertTrue(portes(h).size() == 2 && pas(h).isEmpty() && n.portail.ouvert() && n.portail.vers.equals(b), "chargé, il ne s'ouvre pas seul : " + Courant.maintenant(n, l.getGameTime()) + " " + n.flux); Portail.fermer(l, p); })
        .thenExecuteAfter(4, () -> { var n = noeud(h, k); c.aJour(l); h.assertTrue(n.energie == 0, "ce qui le tenait ouvert a rempli sa réserve : " + n.energie); h.succeed(); });
    }
    /** Avant la 0.84, un cadre se remplissait d'avance, et de douze fois plus. */
    @GameTest(template = "grand") public static void un_cadre_deja_charge_garde_sa_reserve(GameTestHelper h) {
        var l = h.getLevel(); Cadre k = cadre(h, C, true, 3, 3, false); nourrir(h, k, 400_000); var n = noeud(h, k); n.energie = 100_000; n.portail.vers = ici(h, 6.5, 2, 9.5); CompoundTag t = n.portail.ecrire(); t.remove("perdu"); n.portail.lire(t);
        h.startSequence().thenExecuteAfter(30, () -> { h.assertTrue(!n.portail.ouvert() && !n.portail.charge0() && pas(h).isEmpty() && n.energie == n.reserve(), "personne n'a rien demandé : " + n.energie); Portail.signal(l, k.coin().below(), true); })
        .thenExecuteAfter(12, () -> { h.assertTrue(portes(h).size() == 2 && n.energie == 0, "plein, il s'ouvre tout de suite au bouton"); Portail.fermer(l, k.coin().below()); /* ouvert, il relierait les antennes de l'essai d'à côté */ h.succeed(); });
    }
    /** Ce que la 0.30 avait écrit : le portail dans son pupitre, l'anneau de douze segments sans coins. */
    @GameTest(template = "grand") public static void un_ancien_portail_ouvert_le_reste(GameTestHelper h) {
        var l = h.getLevel(); var r = l.registryAccess(); BlockPos pied = new BlockPos(50, 70, 50), pup = pied.offset(4, 0, 2); UUID u = UUID.randomUUID(); Adresse a = new Adresse("", "minecraft:the_end", 1, 60, 1, "");
        for (int cas = 0; cas < 2; cas++) { CompoundTag o = new CompoundTag(), x = new CompoundTag(), t = new CompoundTag(); x.putString("g", "PORTAIL"); x.putLong("p", pup.asLong()); x.putDouble("e", 42_000); x.putDouble("f", -100); x.putLong("t", 5); t.put("vers", Adresse.CODEC.encodeStart(NbtOps.INSTANCE, a).getOrThrow()); t.putBoolean("large", true); if (cas == 0) { t.putUUID("paire", u); t.putLong("pied", pied.asLong()); } x.put("portail", t); ListTag n = new ListTag(); n.add(x); o.put("noeuds", n);
            Courant c = Courant.lire(o, r); c = Courant.lire(c.save(new CompoundTag(), r), r); c.accorder(); if (cas == 0) { var q = c.pupitre(pup); h.assertTrue(q != null && q == c.tient(u) && q.portail.entier && q.portail.cadre.equals(new Cadre(pied.west(), true, 3, 3)) && a.equals(q.portail.vers) && q.portail.voulu, "un portail ouvert se perd"); continue; }
            // fermé : son cadre n'est connu qu'une fois chargé, et lui prend sa réserve et sa destination
            h.assertTrue(c.portails.isEmpty(), "un portail sans cadre"); Cadre k = new Cadre(pied.west(), true, 3, 3); var q = c.poser(k.lieu(), Courant.Genre.PASSAGE); q.portail.cadre = k; q.portail.entier = true; c.accorder(); h.assertTrue(c.pupitre(pup) == q && q.energie == Math.min(42_000, q.reserve()) && a.equals(q.portail.vers), "il a perdu sa réserve : " + q.energie); }
        Cadre k = cadre(h, C, false, 3, 3, false); var p = h.absolutePos(new BlockPos(8, 2, 9)); h.assertTrue(Courant.de(l).pupitre(p) == null, "?"); l.setBlock(p, Registre.ELEC.get(Courant.Genre.PORTAIL).get().defaultBlockState(), 3); h.runAfterDelay(4, () -> { h.assertTrue(Courant.de(l).pupitre(p) == noeud(h, k), "le pupitre posé ne trouve pas son cadre"); h.succeed(); });
    }
    @GameTest(template = "vide", timeoutTicks = 140) public static void un_circuit_loin_de_tous_continue(GameTestHelper h) {
        var l = h.getLevel(); Courant c = Courant.de(l); BlockPos g = new BlockPos(200_000, 70, 200_000), b = g.east(3); h.assertFalse(l.isLoaded(g), "chargé"); c.poser(g, Courant.Genre.GENERATEUR); c.poser(b, Courant.Genre.LAMPE); c.remplir(l, g, 1_000); c.relier(g, b); h.assertFalse(l.isLoaded(g), "le calcul charge le terrain");
        h.runAfterDelay(100, () -> { double e = Courant.maintenant(c.noeud(g), l.getGameTime()); h.assertTrue(Math.abs(e - 950) < 6 && c.noeud(b).circuit.courant && !l.isLoaded(g), "loin de tous, il s'arrête : " + e); h.assertTrue(Math.abs(c.duree(l, c.noeud(b), 0) - 95) < 1 && Math.abs(c.duree(l, c.noeud(b), 90) - 9.5) < .2, "la durée : " + c.duree(l, c.noeud(b), 0)); c.enlever(g); c.enlever(b); h.succeed(); });
    }
    @GameTest(template = "grand", timeoutTicks = 200) public static void tout_passe_sur_toute_la_surface(GameTestHelper h) {
        var l = h.getLevel(); Cadre k = cadre(h, new BlockPos(3, 2, 2), true, 6, 4, false); nourrir(h, k, 2_000_000); remplir(h, k); Adresse a = ici(h, 6.5, 2, 10.5);
        h.startSequence().thenExecuteAfter(4, () -> { String non = Portail.ouvrir(l, k.coin().below(), a); h.assertTrue(non == null, "refusé : " + non); })
        .thenExecuteAfter(12, () -> { var d = portes(h).stream().filter(p -> p.position().z > k.coin().getZ() + 4).findFirst().orElseThrow(); h.assertTrue(d.largeur() == 6 && d.hauteur() == 4, "le double : " + d.largeur() + " × " + d.hauteur());
            for (int i = 0; i < 2; i++) { var e = i == 0 ? EntityType.MINECART.create(l) : EntityType.PIG.create(l); Vec3 v = k.pied().add(i == 0 ? -2.4 : 2.4, .1, .9); e.moveTo(v.x, v.y, v.z, 0, 0); e.setDeltaMovement(0, 0, -.35); e.setNoGravity(true); l.addFreshEntity(e); } ItemEntity o = new ItemEntity(l, k.pied().x - 2.8, k.pied().y + 3.6, k.pied().z + .6, new ItemStack(Items.EMERALD), 0, 0, -.3); o.setNoGravity(true); l.addFreshEntity(o); })
        .thenExecuteAfter(12, () -> { for (var t : List.of(EntityType.MINECART, EntityType.PIG, EntityType.ITEM)) h.assertTrue(l.getEntities(t, new AABB(k.coin()).inflate(12), e -> e.position().z > k.coin().getZ() + 4).size() == 1, "n'est pas passé : " + t); h.succeed(); });
    }
    /** « Rallumer le passage » : choisir où aller ne suffit pas, il faut qu'il s'ouvre. */
    @GameTest(template = "grand", timeoutTicks = 300) public static void choisir_n_est_pas_ouvrir(GameTestHelper h) {
        var l = h.getLevel(); Cadre k = cadre(h, C, true, 3, 3, false); BlockPos p = k.coin().below(); ServerPlayer j = EssaisEnsemble.joueur(h); j.setPos(Vec3.atCenterOf(p).add(0, 0, -1.5)); nourrir(h, k, 400_000); Contrats.Dossier d = Contrats.de(j.server).dossier(j.getUUID()); Adresse a = ici(h, 6.5, 2, 9.5); for (String x : Contrats.tous().keySet()) if (!x.equals("portail")) d.faits.add(x); d.choix = "portail";
        h.startSequence().thenExecuteAfter(4, () -> { String non = Portail.ouvrir(l, p, a); h.assertTrue(non == null, "refusé : " + non); noeud(h, k).portail.choisir(j); h.assertFalse(noeud(h, k).portail.ouvert() || d.faits.contains("portail"), "livré sans courant"); })
        .thenExecuteAfter(20, () -> { h.assertFalse(d.faits.contains("portail"), "livré pendant la charge"); remplir(h, k); }).thenWaitUntil(() -> h.assertTrue(noeud(h, k).portail.ouvert(), "il ne s'ouvre pas")).thenExecute(() -> { h.assertTrue(d.faits.contains("portail"), "ouvert, pas livré"); EssaisEnsemble.partir(j); }).thenSucceed();
    }
}
