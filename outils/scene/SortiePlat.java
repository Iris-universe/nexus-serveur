import nexus.scene.*; import java.util.*; import org.joml.*;
/** Ressortir du monde à plat par la porte du bout : l'œil doit avoir repris sa place (k = 0) quand on franchit la porte, sinon le passage est manqué. Marche, course, saut, à 20, 30, 60 et 144 images/s. */
public class SortiePlat {
    public static void main(String[] a) {
        double marche = Double.parseDouble(a[0]), course = Double.parseDouble(a[1]), acS = Double.parseDouble(a[2]), acA = Double.parseDouble(a[3]), saut = Double.parseDouble(a[4]), g = Double.parseDouble(a[5]); int tous = 0, rates = 0; double lent = 0;
        for (int ips : new int[]{20, 30, 60, 144}) for (int mode = 0; mode < 5; mode++) { int r = 0, n = 0; double pire = 0, arret = 9;
            for (double x0 = 1; x0 < 6; x0 += .037) { n++;
                Plat.Reglage q = new Plat.Reglage(new Vector3d(), new Vector3f(1, 0, 0), new Vector3f(0, 0, -1), 11.25f, 12, 1.7f, 16, new float[]{-13.5f, -3, 75.5f, 30}, .8f, Map.of(), null);
                Plat p = new Plat(q, new Scene.Porte("cote", new double[]{-6, 0, 0}, -90), new Plat.Passe(false, false, 0, 0)); p.entrer(0, 0, 0); p.k = 1; Pas.Corps c = new Pas.Corps(); c.p[0] = x0; c.sol = true; c.v[0] = -course;
                Pas.Reglages re = new Pas.Reglages(.6, 1.8, 1.62, marche, course, saut, g, acS, acA, .6); Pas.Boite[] sol = {new Pas.Boite(new double[]{-99, -1, -9}, new double[]{99, 0, 9}, 0, new double[3])}; double dt = 1. / ips, reste = 0; boolean fait = false; double t = 0;
                for (int i = 0; i < ips * 8 && !fait; i++) { t += dt; boolean cours = mode == 1 || mode == 3 || mode == 4 && c.p[0] > .8, s = (mode == 2 || mode == 3) && c.p[0] < x0 - 3.2 && c.p[0] > x0 - 3.7;
                    Plat.Pas2 k = p.commander(Plat.GAUCHE, s, cours, new Vector3d(c.p[0], c.p[1], c.p[2]), c.sol, dt); reste += dt; while (reste >= Pas.D) { reste -= Pas.D; Pas.pas(c, new Pas.Commande(0, (int) (k.avance() * 127), 0, k.boutons(), k.lacet()), re, sol, h -> 0); }
                    p.suivre(new Vector3d(c.p[0], c.p[1], c.p[2]), c.v[0], c.v[2], dt, 1.78f, 1080); if (c.p[0] > -6.0 && c.p[0] < -3) arret = java.lang.Math.min(arret, java.lang.Math.abs(c.v[0])); if (c.p[0] <= -6) { fait = true; if (p.k > 0) { r++; pire = java.lang.Math.max(pire, p.k); } } }
                if (!fait) r++; }
            System.out.printf("%3d i/s %-28s manqués %3d / %d  (k au pire %.2f), au plus lent %.1f m/s%n", ips, new String[]{"marche", "course", "marche et saute", "course et saute", "course puis marche (film)"}[mode], r, n, pire, arret); tous += n; rates += r; }
        System.out.println(rates + " manqués sur " + tous); System.exit(rates > 0 ? 1 : 0);
    }
}
