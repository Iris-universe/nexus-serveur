package nexus;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.gametest.framework.*;
import net.minecraft.nbt.*;
import net.minecraft.world.item.component.CustomData;
import net.neoforged.neoforge.gametest.*;
import nexus.Cerveau.*;
import nexus.Programme.Sorte;

/** Ce que l'agent comprend, avec combien de cerveaux ; et les broches, une par une. */
@GameTestHolder("nexus")
@PrefixGameTestTemplate(false)
public class EssaisCerveau {
    private static final int NORD = Rot.de(Direction.NORTH); private static final BlockPos A = new BlockPos(1, 1, 1), B = new BlockPos(3, 1, 1);
    private static Pose p(String id, int x, int y, int z) { return new Pose(id.indexOf(':') < 0 && !id.startsWith("bion_") ? "essai:" + id : id, x, y, z, NORD); }
    private static CustomData r(String snbt) { try { CompoundTag t = new CompoundTag(); t.put("r", TagParser.parseTag(snbt)); return CustomData.of(t); } catch (Exception e) { throw new IllegalStateException(e); } }
    private static Posee met(GameTestHelper h, BlockPos p, Pose q, String reglage) { if (!(h.getBlockState(p).getBlock() instanceof CadreBlock)) h.setBlock(p, Registre.CADRE.get()); CadreBE b = h.getBlockEntity(p); h.assertTrue(b.ajouter(q, r(reglage)), "ne se pose pas : " + q); return b.trouver(q); }
    private static CadreBE be(GameTestHelper h, BlockPos p) { return h.getBlockEntity(p); }
    /** Une batterie, un agent, et sa lumière. */
    private static Posee agent(GameTestHelper h, BlockPos p) { met(h, p, p("batterie", 24, 0, 24), "{J:400000}"); met(h, p, p("bion_lumiere", 21, 1, 21), "{}"); return met(h, p, p("bion-agent", 23, 0, 20), "{}"); }

    @GameTest(template = "vide") public static void ce_qu_il_comprend(GameTestHelper h) {
        record Cas(String s, Quand q, int pas, int niveau) {}
        for (Cas c : List.of(new Cas("Allume !", Quand.TOUJOURS, 1, 1), new Cas("éteins la lumière", Quand.TOUJOURS, 1, 1), new Cas("Quand il fait nuit, allume", Quand.NUIT, 1, 2), new Cas("si quelqu'un arrive sonne", Quand.ARRIVE, 1, 2), new Cas("Allume pendant 10 s", Quand.TOUJOURS, 1, 3), new Cas("Dans 2 min, éteins", Quand.TOUJOURS, 1, 3), new Cas("Quand il pleut, sonne puis allume pendant 5 secondes", Quand.PLUIE, 2, 3), new Cas("sonne et allume", Quand.TOUJOURS, 2, 3))) {
            Ordre o = Cerveau.comprendre(c.s); h.assertTrue(o != null, "pas compris : " + c.s); h.assertTrue(o.quand() == c.q && o.pas().size() == c.pas && o.niveau() == c.niveau, c.s + " → " + o); }
        Ordre o = Cerveau.comprendre("Allume pendant 10 s puis sonne"); h.assertTrue(o.pas().get(0).pendant() == 100 && o.pas().get(1).dans() == 100, "la suite n'attend pas : " + o); h.assertTrue(Cerveau.comprendre("dis aux autres : éteins").autres().equals("eteins"), "aux autres"); h.assertTrue(Cerveau.comprendre("dis aux autres d'éteindre").autres().equals("eteindre"), "aux autres d'éteindre");
        for (String s : List.of("", "bonjour", "quand les poules auront des dents, allume", "allume dans 99999 min", "dis aux autres : dis aux autres : allume")) h.assertTrue(Cerveau.comprendre(s) == null, "compris : " + s); h.succeed();
    }
    @GameTest(template = "vide", timeoutTicks = 100) public static void plus_de_cerveaux_plus_malin(GameTestHelper h) {
        Posee a = agent(h, A); Posee[] lum = {be(h, A).poses().stream().filter(x -> x.pose.id().equals("bion_lumiere")).findFirst().orElseThrow()};
        h.startSequence().thenExecuteAfter(4, () -> { h.assertTrue(be(h, A).relies(a).contains(be(h, A).relies(lum[0]).get(0)), "la lumière ne touche pas"); var e = Cerveau.esprit(be(h, A), a); h.assertTrue(e.bions() == 1 && e.ram() == 512 && e.mots() == 4, "" + e); h.assertTrue(Cerveau.ecouter(be(h, A), a, "allume", false).equals("D'accord."), "un ordre simple"); h.assertTrue(Cerveau.ecouter(be(h, A), a, "allume pendant 1 s", false).contains("1536 Mo"), "seul, il compte le temps : " + Cerveau.ecouter(be(h, A), a, "allume pendant 1 s", false)); })
        .thenExecuteAfter(4, () -> { h.assertTrue(lum[0].on, "il n'allume rien"); Cerveau.ecouter(be(h, A), a, "éteins", false); met(h, A, p("cerveau-pi", 31, 0, 20), "{}"); met(h, A, p("cerveau-pi", 39, 0, 20), "{}"); met(h, A, p("cerveau-pi", 47, 0, 20), "{}"); met(h, A, p("npu", 55, 0, 20), "{}"); })
        .thenExecuteAfter(6, () -> { h.assertFalse(lum[0].on, "il n'éteint rien"); var e = Cerveau.esprit(be(h, A), a); h.assertTrue(e.bions() == 4 && e.ram() == 2048 && e.mots() == 10, "à quatre : " + e); h.assertTrue(Cerveau.ecouter(be(h, A), a, "allume pendant 1 s", false).equals("D'accord."), "à quatre, il ne compte pas"); })
        .thenExecuteAfter(6, () -> h.assertTrue(lum[0].on, "pas allumé")).thenExecuteAfter(24, () -> { h.assertFalse(lum[0].on, "toujours allumé après 1 s"); h.succeed(); });
    }
    @GameTest(template = "vide", timeoutTicks = 100) public static void deux_agents_se_parlent(GameTestHelper h) {
        Posee a = agent(h, A), b = agent(h, B); met(h, A, p("cerveau-pi", 31, 0, 20), "{}"); met(h, A, p("bluetooth", 39, 0, 20), "{canal:31}"); met(h, B, p("bluetooth", 31, 0, 20), "{canal:31}");
        h.startSequence().thenExecuteAfter(4, () -> { String s = Cerveau.ecouter(be(h, A), a, "dis aux autres : allume", false); h.assertTrue(s.equals("C'est transmis à l'autre."), s); h.assertTrue(b.reglage.getList("dit", Tag.TAG_STRING).size() == 2, "l'autre n'a rien noté"); }).thenExecuteAfter(4, () -> { h.assertTrue(b.on, "l'autre n'a rien fait"); h.succeed(); });
    }
    @GameTest(template = "vide", timeoutTicks = 100) public static void une_regle_attend_son_heure(GameTestHelper h) {
        Posee a = agent(h, A); met(h, A, p("cerveau-pi", 31, 0, 20), "{}"); long t = h.getLevel().getDayTime();
        h.startSequence().thenExecuteAfter(4, () -> { h.assertTrue(Cerveau.ecouter(be(h, A), a, "quand il fait " + (t % 24000 >= 13000 && t % 24000 < 23000 ? "nuit" : "jour") + ", allume", false).equals("C'est retenu."), "retenu"); h.assertFalse(be(h, A).getUpdateTag(h.getLevel().registryAccess()).toString().contains("\"dit\""), "sa conversation part chez tout le monde"); }).thenExecuteAfter(26, () -> { h.assertTrue(a.on, "la règle ne fait rien"); Cerveau.ecouter(be(h, A), a, "oublie tout", false); h.assertTrue(Cerveau.regles(a).isEmpty(), "il n'oublie pas"); h.succeed(); });
    }
    @GameTest(template = "vide", timeoutTicks = 100) public static void chaque_broche_a_son_numero(GameTestHelper h) {
        Plan q = Plan.neuf(64); q.nom = "Pilote"; for (String s : List.of("rp2040_zero", "pogo")) h.assertTrue(q.ajouter(s), s); q.blocs.add(new Plan.Bloc(Sorte.BROCHE_APPUI, 1, 0, 0, List.of(1, 2))); q.blocs.add(new Plan.Bloc(Sorte.BROCHE, 3, 0, 0, List.of())); q.blocs.add(new Plan.Bloc(Sorte.BROCHE_INVERSE, 16, 0, 0, List.of())); String k = Plans.inscrire(q, false); h.assertTrue(k != null && Programme.de(k) != null, "plan refusé : " + Plan.refus(q));
        Posee t = met(h, A, p("plaque-essai", 24, 0, 24), "{}"), pilote = met(h, A, new Pose(k, 28, 0, 24, NORD), "{}"); CadreBE b = be(h, A); Posee[] m = new Posee[4]; int[] ou = {1, 3, 4, 16}; for (int i = 0; i < 4; i++) { var c = new Pose(i == 0 ? "essai:bouton-broche" : "essai:led-broche", 0, 0, 0, NORD).bion(); Pose x = Montage.monter(c, Montage.places(List.of(t), c).get(ou[i] - 1), 0); m[i] = met(h, A, x, "{}"); h.assertTrue(Broches.numero(b, m[i]) == ou[i], "broche " + ou[i] + " lue " + Broches.numero(b, m[i])); }
        h.startSequence().thenExecuteAfter(3, () -> { h.assertTrue(b.relies(m[0]).stream().anyMatch(n -> n.p() == pilote), "le pilote ne touche pas la plaque"); b.impulsion(t, 10); h.assertFalse(m[1].on, "un signal allume une LED de broche"); h.assertTrue(Broches.presser(b, m[0]), "personne n'attend ce bouton"); })
        .thenExecuteAfter(4, () -> { h.assertTrue(m[1].on && !m[2].on && m[3].on, "LED 3, 4, 16 : " + m[1].on + m[2].on + m[3].on); Broches.presser(b, m[0]); }).thenExecuteAfter(4, () -> { h.assertTrue(m[1].on && !m[3].on, "la 16 ne s'inverse pas"); h.succeed(); });
    }
    @GameTest(template = "vide") public static void la_face_a_64_places(GameTestHelper h) {
        Pose f = Grille.plaque(Catalogue.bion("essai:face-broches"), new Pose("cubion", 28, 0, 28, NORD), Direction.NORTH, 0); met(h, A, new Pose("cubion", 28, 0, 28, NORD), "{}"); Posee x = met(h, A, f, "{}"); var c = new Pose("essai:led-broche", 0, 0, 0, NORD).bion(); var l = Montage.places(List.of(x), c); h.assertTrue(l.size() == 64, "places : " + l.size()); CadreBE b = be(h, A); for (int i = 0; i < 64; i++) { Posee y = met(h, A, Montage.monter(c, l.get(i), 0), "{}"); if (i % 21 == 0) h.assertTrue(Broches.numero(b, y) == i + 1, "broche " + (i + 1)); } h.succeed();
    }
}
