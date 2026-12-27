package nexus;

import net.minecraft.gametest.framework.*;
import net.neoforged.neoforge.gametest.*;
import nexus.pions.Panorama;

/** Le paysage au-delà des chunks : ce qui part revient pareil, ce qui est abîmé est refusé sans rien casser. L'image : essai dans le vrai jeu. */
@GameTestHolder("nexus")
@PrefixGameTestTemplate(false)
public class EssaisPanorama {
    private static Panorama.Carre exemple(int couleurs) { var c = new Panorama.Carre(2, -7, 12); for (int j = 0; j < Panorama.BORD; j++) for (int i = 0; i < Panorama.BORD; i++) c.poser(i, j, (int) (60 + 50 * Math.sin(i * .3) * Math.cos(j * .2)) + (i == 9 ? -300 : 0), 0x70000000 | (i * 31 + j * 7) % couleurs * 0x010203); return c; }
    @GameTest(template = "vide") public static void un_carre_revient_pareil(GameTestHelper h) {
        var c = exemple(200); byte[] b = Panorama.essaiEcrire(c); var d = Panorama.lire(2, -7, 12, b); if (d == null) { h.fail("illisible"); return; } if (!java.util.Arrays.equals(c.hauteurs, d.hauteurs) || !java.util.Arrays.equals(c.couleurs, d.couleurs)) h.fail("pas le même"); if (b.length > 13_000) h.fail(b.length + " octets");
        var e = Panorama.lire(2, -7, 12, Panorama.essaiEcrire(exemple(4000))); if (e == null || !java.util.Arrays.equals(exemple(4000).hauteurs, e.hauteurs)) h.fail("trop de couleurs : les plus proches, et les mêmes hauteurs"); h.succeed();
    }
    @GameTest(template = "vide") public static void un_carre_abime_est_refuse(GameTestHelper h) {
        byte[] b = Panorama.essaiEcrire(exemple(50)); if (Panorama.lire(9, 0, 0, b) != null) h.fail("niveau inconnu"); if (Panorama.lire(2, 0, 0, new byte[0]) != null || Panorama.lire(2, 0, 0, java.util.Arrays.copyOf(b, b.length / 2)) != null) h.fail("coupé");
        var r = new java.util.Random(5); for (int n = 0; n < 400; n++) { byte[] x = b.clone(); for (int k = 0; k < 3; k++) x[r.nextInt(x.length)] = (byte) r.nextInt(); Panorama.lire(2, 0, 0, x); } h.succeed();
    }
    @GameTest(template = "vide") public static void le_generateur_suffit(GameTestHelper h) {
        var c = Panorama.essaiCalculer(h.getLevel(), 2, 0, 0); for (int i = 0; i < c.hauteurs.length; i++) if (c.hauteurs[i] < h.getLevel().getMinBuildHeight() || c.hauteurs[i] > h.getLevel().getMaxBuildHeight()) h.fail("hauteur " + c.hauteurs[i]); h.succeed();
    }
}
