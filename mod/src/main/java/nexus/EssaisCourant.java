package nexus;

import static nexus.EssaisCourant.T.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.gametest.framework.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.gametest.*;

/** Le courant en bions : produire, garder, éclairer, couper, commander un portail, et ce que deviennent les anciens. */
@GameTestHolder("nexus")
@PrefixGameTestTemplate(false)
public class EssaisCourant {
    private static final int NORD = Rot.de(Direction.NORTH); private static final BlockPos A = new BlockPos(1, 1, 1), B = new BlockPos(3, 1, 1);
    /** Leurs cotes viennent de l'univers : prises au premier essai, une fois qu'il est chargé. */
    static final class T { static final Pose FOYER = p("foyer", 24, 0, 24), MOTEUR = p("moteur-stirling", 26, 16, 26), PRISE = p("secteur", 20, 0, 30), ACCUS = p("batterie", 24, 0, 30), LAMPE = p("lampe", 30, 0, 30), INTER = p("interrupteur", 20, 0, 30); }
    private static Pose p(String id, int x, int y, int z) { return new Pose("essai:" + id, x, y, z, NORD); }
    private static CadreBE poser(GameTestHelper h, BlockPos p, Pose... l) { if (!(h.getBlockState(p).getBlock() instanceof CadreBlock)) h.setBlock(p, Registre.CADRE.get()); CadreBE b = h.getBlockEntity(p); for (Pose q : l) h.assertTrue(b.ajouter(q), "ne se pose pas : " + q); return b; }
    private static Courant.Noeud noeud(GameTestHelper h, BlockPos p, Pose q) { return Courant.de(h.getLevel()).noeud(Borne.de(h.absolutePos(p), q)); }
    private static double joules(GameTestHelper h, BlockPos p, Pose q) { var n = noeud(h, p, q); h.assertTrue(n != null, "pas de nœud : " + q); return Courant.maintenant(n, h.getLevel().getGameTime()); }
    private static boolean on(CadreBE b, Pose p) { return b.trouver(p).on; }
    private static CompoundTag charge(int j) { CompoundTag t = new CompoundTag(), r = new CompoundTag(); r.putInt("J", j); t.put("r", r); return t; }
    private static void garnir(GameTestHelper h, CadreBE b, Pose p, int j) { h.assertTrue(b.ajouter(p, net.minecraft.world.item.component.CustomData.of(charge(j))), "ne se pose pas : " + p); }
    private static int garde(ItemStack s) { return Machines.joules(Paquet.de(s).copyTag().getCompound("r")); }
    private static void relier(GameTestHelper h, Borne a, Borne b) { String non = Courant.de(h.getLevel()).relier(a, b); h.assertTrue(non == null, "câble refusé : " + non); }
    private static Borne borne(GameTestHelper h, BlockPos p, Pose q) { return Borne.de(h.absolutePos(p), q); }

    @GameTest(template = "vide", timeoutTicks = 200) public static void un_foyer_et_un_moteur_font_un_generateur(GameTestHelper h) {
        CadreBE g = poser(h, A, FOYER, MOTEUR, PRISE), b = poser(h, B, PRISE, p("lampe", 24, 0, 30)); Pose lampe = p("lampe", 24, 0, 30); int[] n = {0}; ItemStack[] repris = {null};
        h.startSequence().thenExecuteAfter(3, () -> { relier(h, borne(h, A, PRISE), borne(h, B, PRISE)); h.assertTrue(Machines.nourrir(g, g.trouver(FOYER), 1600, 3) == 3, "le charbon n'entre pas"); })
        .thenExecuteAfter(3, () -> { h.assertTrue(on(b, lampe) && h.getBlockState(B).getValue(CadreBlock.LUMIERE) == 15 && on(g, FOYER) && on(g, MOTEUR), "rien ne s'allume " + on(b, lampe) + on(g, FOYER) + on(g, MOTEUR) + g.relies(g.trouver(FOYER)).size() + " " + Courant.de(h.getLevel()).vue(h.getLevel(), noeud(h, A, FOYER))); h.assertFalse(h.getBlockState(B).getValue(CadreBlock.ACTIF), "une lampe donne un signal"); var v = Courant.de(h.getLevel()).vue(h.getLevel(), noeud(h, A, FOYER)); h.assertTrue(v.produit() == 10 && v.demande() == 10 && v.capacite() == 500 && v.machines() == 1, "chiffres : " + v); n[0] = noeud(h, A, FOYER).circuit.calculs;
            h.assertTrue(g.cables.size() == 1 && b.cables.size() == 1 && b.cables.get(0).de() == borne(h, B, PRISE).n() && b.cables.get(0).vers().n() == borne(h, A, PRISE).n(), "le câble ne se dessine pas des deux côtés"); })
        .thenExecuteAfter(40, () -> { h.assertTrue(noeud(h, A, FOYER).circuit.calculs == n[0], "recalculé sans raison"); double e = joules(h, A, FOYER); h.assertTrue(e < 120_000 - 10 * 1.9 && e > 120_000 - 10 * 3, "brûlé : " + (120_000 - e)); repris[0] = g.retirerSeule(g.trouver(FOYER)); h.assertTrue(Math.abs(garde(repris[0]) - e) <= 1, "repris avec " + garde(repris[0]) + " au lieu de " + e); })
        .thenExecuteAfter(3, () -> { h.assertFalse(on(b, lampe) || on(g, MOTEUR), "sans foyer, ça marche encore"); h.assertTrue(g.ajouter(FOYER, Paquet.de(repris[0])), "remis"); })
        .thenExecuteAfter(3, () -> { h.assertTrue(on(b, lampe) && Math.abs(joules(h, A, FOYER) - garde(repris[0])) < 5 && !g.trouver(FOYER).reglage.contains("J"), "remis, il a perdu son combustible"); g.retirerSeule(g.trouver(PRISE)); })
        .thenExecuteAfter(3, () -> { h.assertFalse(on(b, lampe), "sans prise, le courant passe"); h.assertItemEntityCountIs(Registre.CABLE.get(), A, 3, 1); h.assertTrue(noeud(h, B, PRISE).cables.isEmpty() && b.cables.isEmpty(), "un bout de câble reste"); h.succeed(); });
    }
    @GameTest(template = "vide", timeoutTicks = 200) public static void une_batterie_clipsee_suffit_et_l_interrupteur_coupe(GameTestHelper h) {
        CadreBE b = poser(h, A, LAMPE, INTER); garnir(h, b, ACCUS, 5_000); BlockPos r = A.south();
        h.startSequence().thenExecuteAfter(3, () -> { h.assertTrue(on(b, LAMPE) && on(b, INTER) && on(b, ACCUS), "sans câble, la lampe reste éteinte " + on(b, LAMPE) + on(b, INTER) + on(b, ACCUS) + b.relies(b.trouver(ACCUS)).size() + noeud(h, A, ACCUS).isole); Machines.basculer(b, b.trouver(INTER), true); })
        .thenExecuteAfter(3, () -> { h.assertFalse(on(b, LAMPE) || on(b, INTER), "ouvert, et la lampe brille"); double e = joules(h, A, ACCUS); h.assertTrue(e < 5_000 && e > 4_990 && noeud(h, A, ACCUS).flux == 0, "elle se vide encore : " + e); h.assertTrue(Courant.de(h.getLevel()).vue(h.getLevel(), noeud(h, A, ACCUS)).etat() == 3, "l'écran ne le dit pas"); h.setBlock(r, Blocks.REDSTONE_BLOCK); })
        .thenExecuteAfter(3, () -> { h.assertTrue(on(b, LAMPE), "la redstone ne le ferme pas"); h.setBlock(r, Blocks.AIR); })
        .thenExecuteAfter(3, () -> { h.assertFalse(on(b, LAMPE), "le signal tombe : il s'ouvre"); Machines.basculer(b, b.trouver(INTER), false); })
        .thenExecuteAfter(3, () -> { h.assertTrue(on(b, LAMPE), "la main décide aussi"); double e = joules(h, A, ACCUS); h.getLevel().destroyBlock(h.absolutePos(A), true); int j = 0; for (ItemEntity i : h.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(h.absolutePos(A)).inflate(2))) j += garde(i.getItem()); h.assertTrue(Math.abs(j - e) <= 1, "cassé : " + j + " J rendus sur " + e); h.assertTrue(Courant.de(h.getLevel()).ici(h.absolutePos(A)).isEmpty(), "des nœuds restent"); h.succeed(); });
    }
    @GameTest(template = "vide", timeoutTicks = 100) public static void deux_machines_du_meme_bloc_ne_se_melangent_pas(GameTestHelper h) {
        Pose accus = p("batterie", 0, 0, 0), l1 = p("lampe", 6, 0, 0), l2 = p("lampe", 40, 0, 40), prise = p("secteur", 44, 0, 40); CadreBE b = poser(h, A, l1, l2, prise); garnir(h, b, accus, 9_000);
        h.startSequence().thenExecuteAfter(3, () -> { h.assertTrue(on(b, l1) && !on(b, l2), "l'une allume l'autre sans la toucher"); Pose p2 = p("secteur", 10, 0, 0); h.assertTrue(b.ajouter(p2), "prise"); })
        .thenExecuteAfter(3, () -> { relier(h, borne(h, A, p("secteur", 10, 0, 0)), borne(h, A, prise)); h.assertTrue(b.borneVers(new Vec3(.72, .05, .66)) == borne(h, A, prise).n() && b.borneVers(new Vec3(.2, .05, .05)) == borne(h, A, p("secteur", 10, 0, 0)).n(), "le câble va au mauvais bion"); })
        .thenExecuteAfter(3, () -> { h.assertTrue(on(b, l1) && on(b, l2), "câblées dans le même bloc, une reste éteinte"); h.assertTrue(noeud(h, A, accus).circuit.demande == 20, "watts : " + noeud(h, A, accus).circuit.demande); h.succeed(); });
    }
    @GameTest(template = "vide", timeoutTicks = 100) public static void la_batterie_se_recharge_et_un_relais_commande(GameTestHelper h) {
        Pose relais = p("relais", 30, 0, 30); CadreBE g = poser(h, A, FOYER, MOTEUR, PRISE), b = poser(h, B, PRISE, ACCUS, relais);
        h.startSequence().thenExecuteAfter(3, () -> { relier(h, borne(h, A, PRISE), borne(h, B, PRISE)); Machines.nourrir(g, g.trouver(FOYER), 1600, 5); })
        .thenExecuteAfter(23, () -> { double e = joules(h, B, ACCUS); h.assertTrue(e > 113 * .9 && e < 113 * 1.3, "en une seconde, 113 J, pas " + e); h.assertTrue(noeud(h, A, FOYER).flux == 114, "le foyer donne " + noeud(h, A, FOYER).flux); h.assertTrue(on(b, relais) && h.getBlockState(B).getValue(CadreBlock.ACTIF) && h.getLevel().getSignal(h.absolutePos(B), Direction.UP) == 15, "le relais ne donne pas de signal");
            Courant c = Courant.de(h.getLevel()), d = Courant.lire(c.save(new CompoundTag(), h.getLevel().registryAccess()), h.getLevel().registryAccess()); d.aJour(h.getLevel()); var n = d.noeud(borne(h, B, ACCUS)); h.assertTrue(n != null && n.garde == 408_000 && n.produit == 324 && n.circuit.noeuds.size() == noeud(h, B, ACCUS).circuit.noeuds.size() && Math.abs(Courant.maintenant(n, h.getLevel().getGameTime()) - e) < 1 && d.noeud(borne(h, A, PRISE)).cables.contains(borne(h, B, PRISE)), "pas sauvegardé");
            Machines m = Machines.de(h.getLevel()); String t = m.save(new CompoundTag(), h.getLevel().registryAccess()).toString(); h.assertTrue(t.contains("voyants") && t.contains("bornesn"), "machines"); h.succeed(); });
    }
    @GameTest(template = "vide", batch = "soleil", timeoutTicks = 200, skyAccess = true) public static void un_panneau_veut_le_ciel_et_pas_d_ombre(GameTestHelper h) {
        var l = h.getLevel(); long avant = l.getDayTime(); l.setDayTime(6000); Pose panneau = p("panneau-solaire", 16, 0, 16), dessus = p("lampe", 30, 20, 30), lampe = p("lampe", 48, 0, 30); CadreBE b = poser(h, A, panneau, lampe);
        h.startSequence().thenExecuteAfter(5, () -> { h.assertTrue(on(b, lampe) && on(b, panneau) && noeud(h, A, panneau).circuit.capacite == 50, "au soleil, rien"); h.assertTrue(b.ajouter(dessus), "la lampe au-dessus"); Machines.change(b); })
        .thenExecuteAfter(3, () -> { h.assertFalse(on(b, lampe), "une pièce lui fait de l'ombre et il donne encore " + Machines.soleil(h.getLevel(), borne(h, A, panneau))); b.retirerSeule(b.trouver(dessus)); Machines.change(b); })
        .thenExecuteAfter(3, () -> { h.assertTrue(on(b, lampe), "l'ombre partie, rien"); poser(h, A.above(2), new Pose("essai:panneau-solaire", 30, 0, 30, NORD)); Machines.change(b); })
        .thenExecuteAfter(3, () -> { h.assertFalse(on(b, lampe), "deux étages de panneaux"); h.setBlock(A.above(2), Blocks.AIR); Machines.change(b); })
        .thenExecuteAfter(3, () -> { h.assertTrue(on(b, lampe), "de nouveau au soleil, rien"); l.setDayTime(18000); })
        .thenExecuteAfter(5, () -> { h.assertFalse(on(b, lampe), "la nuit, il donne"); l.setDayTime(avant); h.succeed(); });
    }
    @GameTest(template = "vide", timeoutTicks = 100) public static void un_bloc_d_avant_garde_ses_cables(GameTestHelper h) {
        var l = h.getLevel(); Courant c = Courant.de(l); BlockPos G = new BlockPos(3, 1, 3), g = h.absolutePos(G), a = h.absolutePos(A); h.setBlock(G, Registre.ELEC.get(Courant.Genre.GENERATEUR).get()); c.poser(g, Courant.Genre.GENERATEUR); c.remplir(l, g, 40_000);
        Pose p1 = p("secteur", 0, 0, 0), l1 = p("lampe", 4, 0, 0), p2 = p("secteur", 40, 0, 40), l2 = p("lampe", 44, 0, 40); CadreBE b = poser(h, A, p1, l1, p2, l2);
        h.startSequence().thenExecuteAfter(3, () -> { c.enlever(a); c.poser(a, Courant.Genre.CADRE).watts = 20; relier(h, Borne.de(g), Borne.de(a)); h.assertTrue(c.ici(a).size() == 1, "le banc"); Courant d = Courant.lire(c.save(new CompoundTag(), l.registryAccess()), l.registryAccess()); h.assertTrue(d.noeud(Borne.de(a)).relieA(g) && d.noeud(g).cables.contains(Borne.de(a)), "un ancien réseau ne se relit pas"); Machines.charge(b); })
        .thenExecuteAfter(4, () -> { h.assertTrue(c.noeud(Borne.de(a)) == null && c.noeud(g).cables.size() == 1, "l'ancienne borne reste"); h.assertTrue(on(b, l1) && on(b, l2), "une des deux machines a perdu le courant"); h.assertTrue(c.noeud(g).circuit.demande == 20 && Math.abs(Courant.maintenant(c.noeud(g), l.getGameTime()) - 40_000) < 60, "watts ou réserve : " + c.noeud(g).circuit.demande); h.assertTrue(l.getEntitiesOfClass(ItemEntity.class, new AABB(a).inflate(2)).isEmpty(), "un câble est tombé"); h.succeed(); });
    }
    @GameTest(template = "vide", timeoutTicks = 800) public static void un_pupitre_monte_commande_le_portail(GameTestHelper h) {
        EssaisPortail.cadre(h, new BlockPos(1, 2, 2), true, 3, 3, false); var l = h.getLevel(); Courant c = Courant.de(l); BlockPos C = new BlockPos(4, 1, 0), p = h.absolutePos(C);
        Pose pupitre = p("pupitre", 20, 0, 26), accus = p("batterie", 14, 0, 30), inter = p("interrupteur", 40, 0, 30); CadreBE b = poser(h, C, pupitre, inter); garnir(h, b, accus, 400_000); Adresse a = Adresse.ici(l, h.absoluteVec(new Vec3(2.5, 1, 4.5))); java.util.function.IntSupplier portes = () -> l.getEntitiesOfClass(Porte.class, new AABB(h.absolutePos(new BlockPos(2, 2, 2))).inflate(4), Porte::grande).size();
        h.startSequence().thenExecuteAfter(4, () -> { String non = Portail.ouvrir(l, p, a); h.assertTrue(non != null && non.contains("charge"), "ouvert à vide : " + non); c.remplir(l, c.pupitre(p), 1e9); non = Portail.ouvrir(l, p, a); h.assertTrue(non == null, "refusé : " + non); })
        .thenExecuteAfter(20, () -> { h.assertTrue(portes.getAsInt() == 2 && c.pupitre(p).flux == -150, "sur batterie, il ne tient pas"); Machines.basculer(b, b.trouver(inter), true); })
        .thenExecuteAfter(640, () -> { h.assertTrue(portes.getAsInt() == 0 && !c.pupitre(p).portail.ouvert(), "coupé, il reste ouvert"); double e = Courant.maintenant(c.pupitre(p), l.getGameTime()); h.assertTrue(e == 10_000, "sa réserve de secours : " + e); b.retirerSeule(b.trouver(pupitre)); h.assertTrue(c.pupitre(h.absolutePos(new BlockPos(0, 2, 2))) != null, "le pupitre parti, le cadre reste"); h.succeed(); });
    }
    @GameTest(template = "vide", timeoutTicks = 100) public static void deplacee_elle_garde_tout(GameTestHelper h) {
        var l = h.getLevel(); BlockPos d = new BlockPos(0, 0, 3), v = A.offset(d); CadreBE b = poser(h, A, PRISE, LAMPE); garnir(h, b, ACCUS, 8_000); Pose prise = p("secteur", 40, 0, 40), lampe = p("lampe", 44, 0, 40); poser(h, A, prise, lampe);
        h.startSequence().thenExecuteAfter(3, () -> { relier(h, borne(h, A, PRISE), borne(h, A, prise)); })
        .thenExecuteAfter(3, () -> { BlockPos a = h.absolutePos(A); h.assertTrue(Deplacement.partir("essai", "essai", l, l, d, a, List.of(new Deplacement.Trait(a, 1, Blocks.AIR.defaultBlockState(), null)), List.of(), true, false) instanceof Deplacement x && x.tout() != null, "pas parti"); })
        .thenExecuteAfter(4, () -> { CadreBE c = h.getBlockEntity(v); h.assertTrue(on(c, LAMPE) && on(c, lampe), "déplacée, elle s'éteint"); double e = joules(h, v, ACCUS); h.assertTrue(e > 7_980 && e < 8_000, "énergie : " + e); h.assertTrue(Courant.de(l).ici(h.absolutePos(A)).isEmpty() && noeud(h, v, PRISE).cables.size() == 1, "des restes, ou un câble perdu"); h.succeed(); });
    }
    @GameTest(template = "vide") public static void un_role_a_la_fois(GameTestHelper h) {
        for (String non : List.of("{\"secteur\":true,\"portail\":true}", "{\"combustible\":10,\"reserve\":{\"joules\":1,\"sort\":1,\"entre\":1}}", "{\"soleil\":true}", "{\"lampe\":16}", "{\"reserve\":{\"joules\":10}}")) { boolean refus = false; try { Machines.Role.lire(com.google.gson.JsonParser.parseString(non).getAsJsonObject()); } catch (IllegalStateException e) { refus = true; } h.assertTrue(refus, "accepté : " + non); }
        h.assertTrue(Univers.aSesBions() && h.getLevel().getServer().getRecipeManager().byKey(Registre.id("generateur")).isEmpty() && h.getLevel().getServer().getRecipeManager().byKey(Registre.id("poteau")).isPresent(), "les anciens blocs ont encore leur recette"); h.succeed();
    }
}
