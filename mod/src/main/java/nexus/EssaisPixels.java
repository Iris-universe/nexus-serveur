package nexus;

import java.util.*;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.*;
import net.neoforged.neoforge.gametest.*;

/** Dessiner pixel par pixel : ajouter, retirer, peindre par-dessus les formes, et que ça s'imprime. */
@GameTestHolder("nexus")
@PrefixGameTestTemplate(false)
public class EssaisPixels {
    private static Plan plan(int mm, int base) { Plan p = Plan.neuf(mm); p.partir(base, 3); p.dessin.pixels = new Pixels(mm); return p; }
    private static Plan rien(int mm) { Plan p = Plan.neuf(mm); Arrays.fill(p.forme, (byte) 0); p.enDessin(); p.dessin.ajouts.clear(); p.dessin.pixels = new Pixels(mm); return p; }
    private static boolean dit(Plan p, String s) { return p.soucis().stream().anyMatch(x -> x.texte().contains(s)); }
    private static boolean plein(Volume v, double x, double y, double z) { return v.en(new double[]{x, y, z}) < 0; }
    private static void cube(Plan p, int x, int y, int z, int t, int v) { for (int i = 0; i < t; i++) for (int j = 0; j < t; j++) for (int k = 0; k < t; k++) p.dessin.pixels.poser(x + i, y + j, z + k, (byte) v); }
    private static void ferme(GameTestHelper h, Volume v, String n) { var q = v.peau(1, 6_000_000); h.assertTrue(q.n() > 10 && q.fermee(), n + " : pas fermé, " + q.n() + " triangles"); }

    /** Un pixel ajouté pèse 1 mm³, un pixel retiré les rend ; la pièce reste fermée, à cheval sur deux briques ou en escalier. */
    @GameTest(template = "vide") public static void un_pixel_c_est_un_mm(GameTestHelper h) {
        Plan p = rien(32); cube(p, 14, 0, 14, 4, 5); p.dessin.pixels.poser(18, 0, 14, (byte) 2); p.dessin.pixels.poser(14, 3, 14, (byte) 0); var q = p.volume().peau(1, 1_000_000); h.assertTrue(q.fermee() && Math.abs(q.contenu() - 64) < .05, "64 mm³ : " + q.contenu());
        for (int i = 0; i < 6; i++) p.dessin.pixels.poser(4 + i, i, 4, (byte) 1); ferme(h, p.volume(), "un escalier par les arêtes");
        p = plan(64, 3); p.dessin.ajouts.clear(); double a = p.volume().peau(1, 4_000_000).contenu(); cube(p, 30, 64 - 8, 60, 8, 0); for (int x = 20; x < 30; x++) for (int z = 20; z < 30; z++) p.dessin.pixels.poser(x, 63, z, Pixels.RETIRE); var b = p.volume().peau(1, 4_000_000); h.assertTrue(b.fermee() && Math.abs(a - b.contenu() - 100) < 4, "100 mm³ de moins : " + (a - b.contenu())); h.succeed();
    }
    /** On a beau remplir devant et dedans, les trous du connecteur sont là, ronds, au même endroit. */
    @GameTest(template = "vide") public static void un_trou_ne_se_bouche_pas(GameTestHelper h) {
        Plan p = plan(64, 0); p.dessin.ajouts.clear(); p.dessin.ajouts.add(new Croquis.Ajout(Croquis.CONNECTEUR, Direction.NORTH, 32, 32, Connecteur.PLAT)); p.dessin.ajouts.add(new Croquis.Ajout(Croquis.TROU, Direction.EAST, 32, 32, 7)); Volume avant = p.volume(); for (int x = 10; x < 54; x++) for (int y = 10; y < 54; y++) for (int z = 0; z < 6; z++) { p.dessin.pixels.poser(x, y, z, (byte) 4); p.dessin.pixels.poser(63 - z, x, y, (byte) 4); } Volume v = p.volume();
        for (int k = 4; k < 8; k++) { double[] t = Connecteur.trou(k); var c = p.connecteurs().get(0); int[] a = Connecteur.axes(c.vers()); double[] m = {c.x(), c.y(), c.z()}; m[a[0]] += t[0]; m[a[1]] += t[1]; m[2] = 4.4; h.assertTrue(v.en(m) > 0 && avant.en(m) > 0, "trou de vis " + k + " bouché"); m[a[0]] += 1.6; h.assertTrue(v.en(m) < 0, "rien autour de la vis " + k); }
        for (double r = 0; r < 6.28; r += .3) { h.assertFalse(plein(v, 62.5, 32 + 3.4 * Math.cos(r), 32 + 3.4 * Math.sin(r)), "le trou rond n'est plus rond"); h.assertTrue(plein(v, 62.5, 32 + 3.6 * Math.cos(r), 32 + 3.6 * Math.sin(r)), "le trou rond a grandi"); } ferme(h, v, "coque remplie"); h.assertTrue(p.ouvre(), "couvercle"); ferme(h, p.volume(Croquis.CORPS), "corps"); ferme(h, p.volume(Croquis.COUVERCLE), "couvercle"); h.succeed();
    }
    /** Par un coin, par une arête ou en l'air : ça ne s'imprime pas, et on le dit. */
    @GameTest(template = "vide") public static void un_pixel_qui_ne_tient_a_rien_se_voit(GameTestHelper h) {
        String non = "ne tiennent à rien"; Plan p = plan(48, 2); int y = 8; h.assertFalse(dit(p, non), "rien de posé"); cube(p, 20, y, 20, 2, 2); h.assertFalse(dit(p, non), "posé à plat"); p.dessin.pixels.poser(22, y + 2, 22, (byte) 2); h.assertTrue(dit(p, non), "par un coin"); p.dessin.pixels.poser(22, y + 1, 22, (byte) 2); p.dessin.pixels.poser(21, y + 1, 22, (byte) 2); h.assertFalse(dit(p, non), "relié"); p.dessin.pixels.poser(40, 40, 40, (byte) 2); h.assertTrue(dit(p, non), "en l'air");
        Plan s = rien(32); cube(s, 4, 0, 4, 8, 1); h.assertFalse(dit(s, non), "tout seul, il est la pièce"); cube(s, 20, 0, 20, 4, 1); h.assertTrue(dit(s, non), "deux morceaux"); h.succeed();
    }
    /** Sur une arête arrondie, un pixel entre à moitié dans la forme : il y tient, et la pièce reste fermée. */
    @GameTest(template = "vide") public static void sur_un_arrondi_il_tient(GameTestHelper h) {
        Plan p = plan(48, 0); p.recadrer(64); Volume v = p.volume(); int n = 0; for (int y = 40; y < 50; y++) for (int z = 6; z < 14; z++) { int c = 0; for (int i = 0; i < 8; i++) if (v.nu(30 + ((i & 1) == 0 ? .1 : .9), y + ((i & 2) == 0 ? .1 : .9), z + ((i & 4) == 0 ? .1 : .9))) c++; if (c == 0 || c == 8) continue; n++; Plan q = p.copie(); q.dessin.pixels = new Pixels(64); q.dessin.pixels.poser(30, y, z, (byte) 2); h.assertFalse(dit(q, "ne tiennent à rien"), "pixel " + y + " " + z + " sur l'arrondi"); if (n % 3 == 0) ferme(h, q.volume(), "pixel sur l'arrondi"); }
        h.assertTrue(n >= 3, n + " pixels à cheval sur l'arrondi"); h.succeed();
    }
    /** Il voyage serré ; trop long, faux, ou d'une couleur inconnue, il est refusé. Un croquis d'avant s'ouvre toujours. */
    @GameTest(template = "vide") public static void les_pixels_voyagent(GameTestHelper h) {
        Plan p = plan(128, 1); var r = new Random(4); for (int i = 0; i < 60; i++) cube(p, r.nextInt(112), 64 + r.nextInt(40), r.nextInt(112), 1 + r.nextInt(16), i % 7 == 0 ? Pixels.RETIRE : i % 5 == 0 ? Pixels.PEINT + 3 : 1 + i % 9); byte[] b = p.emballer(); Plan q = Plan.deballer(b); h.assertTrue(q != null && b.length < Plan.OCTETS_MAX, b.length + " octets"); h.assertTrue(q.empreinteContenu().equals(p.empreinteContenu()) && q.dessin.pixels.vuTout() == p.dessin.pixels.vuTout(), "pas le même au retour"); h.assertTrue(p.copie().empreinteContenu().equals(p.empreinteContenu()), "copie");
        Plan c = p.copie(); c.dessin.pixels.poser(1, 127, 1, (byte) 1); h.assertFalse(c.empreinteContenu().equals(p.empreinteContenu()), "une copie est à elle"); h.assertTrue(p.dessin.pixels.get(1, 127, 1) != 1, "l'original a changé");
        for (String faux : List.of("", "AAAA", "????", "x".repeat(Pixels.TEXTE_MAX + 1))) { var o = p.json(); o.getAsJsonObject("dessin").addProperty("pixels", faux); boolean non = false; try { Plan.lire(o); } catch (IllegalStateException e) { non = true; } h.assertTrue(non, "accepté : " + faux.substring(0, Math.min(8, faux.length()))); }
        Plan z = plan(32, 0); z.dessin.pixels.poser(1, 1, 1, (byte) 16); var o = z.json(); var l = new com.google.gson.JsonArray(); l.add("#ffffff"); o.add("couleurs", l); boolean non = false; try { Plan.lire(o); } catch (IllegalStateException e) { non = true; } h.assertTrue(non, "couleur inconnue");
        for (int x = 0; x < 128; x++) for (int y = 0; y < 128; y++) for (int k = 0; k < 128; k++) if ((x * 7 + y * 13 + k * 29 + r.nextInt(3)) % 3 == 0) p.dessin.pixels.poser(x, y, k, (byte) 2); h.assertTrue(p.dessin.pixels.texte().length() > Pixels.TEXTE_MAX && Plan.deballer(p.emballer()) == null, "un nuage de pixels passe"); h.succeed();
    }
    /** Repeindre ne change pas la pièce ; retirer, oui. Les anciens plans en cases se retouchent aussi. */
    @GameTest(template = "vide") public static void peindre_ne_change_pas_la_piece(GameTestHelper h) {
        Plan p = plan(48, 0); String f = p.forme(); for (int x = 10; x < 20; x++) p.dessin.pixels.poser(x, 47, 10, (byte) (Pixels.PEINT + 5)); h.assertTrue(f.equals(p.forme()), "la peinture change la coque"); p.dessin.pixels.poser(10, 47, 12, Pixels.RETIRE); h.assertFalse(f.equals(p.forme()), "un pixel de moins, même coque");
        Plan v = Plan.neuf(64); v.enDessin(); double a = v.plastique(); v.dessin.pixels = new Pixels(64); cube(v, 5, 64 - 4, 5, 8, Pixels.RETIRE); h.assertTrue(v.plastique() < a - .05, "on ne creuse pas une ancienne forme : " + a + " " + v.plastique()); h.succeed();
    }
    /** 128 mm de côté, creusé et bosselé partout : l'aperçu se refait par morceaux, l'export reste fermé. */
    @GameTest(template = "vide", timeoutTicks = 1200) public static void grand_et_detaille(GameTestHelper h) {
        Plan p = plan(128, 0); var r = new Random(9); for (int i = 0; i < 400; i++) { int x = r.nextInt(124), z = r.nextInt(124), t = 1 + r.nextInt(4); cube(p, x, i % 2 == 0 ? 128 - t : 0, z, t, Pixels.RETIRE); } long t0 = System.nanoTime(); p.moule(); long t1 = System.nanoTime(); var q = p.volume().peau(1, 6_000_000); long t2 = System.nanoTime(); h.assertTrue(q.fermee(), "pas fermé"); byte[] b = p.emballer(); h.assertTrue(b.length < Plan.OCTETS_MAX, b.length + " octets");
        Volume v = p.apercu(128); long t3 = System.nanoTime(); int n = 0; List<Volume.Tuile> l = new ArrayList<>(); for (int y = 0; y < 128; y += 32) for (int z = 0; z < 128; z += 32) for (int x = 0; x < 128; x += 32) l.add(v.new Tuile(new int[]{x, y, z}, new int[]{x + 32, y + 32, z + 32})); for (var u : l) n += u.peau(2).n(); long t4 = System.nanoTime(); p.dessin.pixels.poser(70, 127, 70, p.dessin.pixels.get(70, 127, 70) == 0 ? Pixels.RETIRE : 0); v = p.apercu(128); int change = 0; for (var u : l) if (!v.new Tuile(u.a, u.c).cle.equals(u.cle)) { change++; v.new Tuile(u.a, u.c).peau(2); } long t5 = System.nanoTime();
        System.out.printf("[nexus] 128 mm : calcul %d ms, STL %d ms (%d triangles), aperçu entier %d ms (%d), après un pixel %d ms (%d morceaux), %d octets%n", (t1 - t0) / 1000000, (t2 - t1) / 1000000, q.n(), (t4 - t3) / 1000000, n, (t5 - t4) / 1000000, change, b.length); h.assertTrue(change >= 1 && change <= 2, change + " morceaux refaits pour un pixel"); h.succeed();
    }
}
