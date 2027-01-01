import nexus.scene.Metrique;

/** Ce que calcule scene/Metrique, face à ce qu'on sait : la solution exacte d'Ellis, l'espace plat, la bouche infiniment mince, et un calcul tout autre (pas à pas). `outils/scene/banc.sh ver` */
public final class EssaisVer {
    static int rate; static void ok(String n, double a, double b, double e) { boolean o = Math.abs(a - b) <= e; if (!o) rate++; System.out.printf(java.util.Locale.ROOT, "%s %-58s %.9f attendu %.9f (écart %.1e)%n", o ? "ok  " : "RATÉ", n, a, b, Math.abs(a - b)); }
    /** Intégrale elliptique complète de première espèce, par la moyenne arithmético-géométrique. */ static double K(double k) { double a = 1, g = Math.sqrt((1 - k) * (1 + k)); while (Math.abs(a - g) > 1e-15) { double x = (a + g) / 2; g = Math.sqrt(a * g); a = x; } return Math.PI / 2 / a; }
    /** Le même rayon, pas à pas (Runge-Kutta 4) : dl/ds = p, dφ/ds = b/r², dp/ds = b² r'/r³. */
    static double pas(Metrique m, double l, double psi) { double r = m.rayon(l), b = r * Math.sin(psi), p = -Math.cos(psi), f = 0; double[] y = {l, p, f}; for (int i = 0; i < 4_000_000; i++) { double h = 2e-4 * Math.max(1, Math.abs(y[0])); double[] k1 = d(m, b, y), k2 = d(m, b, v(y, k1, h / 2)), k3 = d(m, b, v(y, k2, h / 2)), k4 = d(m, b, v(y, k3, h)); for (int j = 0; j < 3; j++) y[j] += h / 6 * (k1[j] + 2 * k2[j] + 2 * k3[j] + k4[j]); if (Math.abs(y[0]) > 3000 && y[0] * y[1] > 0) break; } return y[2] + Math.asin(b / m.rayon(y[0])); }
    static double[] d(Metrique m, double b, double[] y) { double r = m.rayon(y[0]); return new double[]{y[1], b * b * m.pente(y[0]) * Math.signum(y[0]) / (r * r * r), b / (r * r)}; } static double[] v(double[] y, double[] k, double h) { return new double[]{y[0] + k[0] * h, y[1] + k[1] * h, y[2] + k[2] * h}; }
    public static void main(String[] x) {
        Metrique e = Metrique.ellis(), g = Metrique.jeu(), film = Metrique.interstellar(.01, .1), mince = Metrique.interstellar(1e-9, 1e-7);
        for (double b : new double[]{1.00001, 1.01, 1.2, 2, 5, 50}) ok("Ellis, déviation à b = " + b + " : 2K(1/b) − π", e.deviation(b), 2 * K(1 / b) - Math.PI, 1e-7);
        for (double b : new double[]{.01, .5, .9, .999, .999999}) ok("Ellis, traversée à b = " + b + " : 2b K(b)", 2 * e.moitie(b), 2 * b * K(b), 1e-7);
        ok("Ellis, loin : π/4 · (ρ/b)²", e.deviation(300) * 300 * 300, Math.PI / 4, 1e-4);
        for (double q : new double[]{.1, .6, 1.2}) { double r = 1.7, l = mince.distance(r), b = Math.sin(q), psi = Math.asin(b / r); ok("bouche mince : 2β − ψ, une boule de Noël (β = " + q + ")", mince.total(l, psi), 2 * q - psi, 2e-4); }
        for (double b : new double[]{1.05, 2, 10}) ok("bouche mince : rien n'est dévié dehors (b = " + b + ")", mince.deviation(b), 0, 1e-4);
        ok("loin de la bouche, l'espace est plat : angle balayé = asin(b/r)", g.balaye(1e5, 5e4), Math.asin(5e4 / g.rayon(1e5)), 1e-4);
        for (Metrique m : new Metrique[]{e, film, g}) for (double[] c : new double[][]{{3, .1}, {3, .25}, {3, .5}, {.4, .9}, {.4, 1.4}, {1, 2.2}, {.02, .8}}) ok((m == e ? "Ellis" : m == film ? "James et al." : "jeu") + ", œil à l = " + c[0] + ", ψ = " + c[1] + " : pas à pas", m.total(c[0], c[1]), pas(m, c[0], c[1]), 2e-5);
        ok("James et al. : W est l'écart où la pente vaut 45° vue de côté (dr/dl = 1/√2)", film.pente(film.a + film.m * Math.PI / 2 * Math.tan(Math.PI / 2 / Math.sqrt(2))), 1 / Math.sqrt(2), 1e-9);
        for (double b : new double[]{g.bord() * 1.0001, 3, 30}) ok("la nôtre : hors de " + g.bord() + " rayons, rien n'est dévié (b = " + b + ")", g.deviation(b), 0, 1e-12);
        ok("la nôtre : r passe sans marche au bord", g.rayon(g.a + 1.5 - 1e-9), g.bord(), 1e-8); ok("la nôtre : la pente aussi", g.pente(g.a + 1.5 - 1e-9), 1, 1e-9); { double h = 1e-5, l = g.a + .3; ok("la nôtre : pente = dr/dl", (g.rayon(l + h) - g.rayon(l - h)) / (2 * h), g.pente(l), 1e-8); ok("la nôtre : courbure = d²r/dl²", (g.pente(l + h) - g.pente(l - h)) / (2 * h), g.courbure(l), 1e-8); }
        for (double r : new double[]{1.0000001, 1.01, 2, 40}) ok("r(l(r)) = r", g.rayon(g.distance(r)), r, 1e-10);
        // les tables, lues comme le fait la carte graphique
        long t = System.nanoTime(); float[] A = g.anneau(), O = g.oeil(); double ms = (System.nanoTime() - t) / 1e6; double pire = 0, pire99 = 0; String ou = ""; java.util.Random al = new java.util.Random(1); double[] ec = new double[20000]; for (int i = 0; i < ec.length; i++) { double l = g.a + Math.pow(al.nextDouble(), 2) * 12, psi = al.nextDouble() * Math.PI, v = lire(g, A, O, l, psi), w = g.total(l, psi), q = ec[i] = Math.abs(v - w); if (q > pire) { pire = q; ou = "l = " + l + " ψ = " + psi; } } java.util.Arrays.sort(ec); pire99 = ec[(int) (ec.length * .99)];
        System.out.printf(java.util.Locale.ROOT, "tables : %.0f ms ; 20 000 rayons : médiane %.1e rad, 99 %% sous %.1e, pire %.1e (%s)%n", ms, ec[ec.length / 2], pire99, pire, ou); if (pire99 > 2e-3) rate++;
        System.out.println(rate == 0 ? "tout est bon" : rate + " ratés"); System.exit(rate);
    }
    static double lire(Metrique m, float[] A, float[] O, double l, double psi) {
        int B = Metrique.B, X = Metrique.X, Y = Metrique.Y; double r = m.rayon(l), s = Math.sin(psi), b = r * s, y = psi > Math.PI / 2 ? Math.PI - psi : psi, d = l - m.a, v = d / (1 + d) * (Y - 1), w = (1 - Math.sqrt(1 - y * 2 / Math.PI)) * (X - 1); int i = Math.min(X - 2, (int) w), j = Math.min(Y - 2, (int) v); double f = w - i, h = v - j;
        double o = y + (O[j * X + i] * (1 - f) + O[j * X + i + 1] * f) * (1 - h) + (O[(j + 1) * X + i] * (1 - f) + O[(j + 1) * X + i + 1] * f) * h; if (psi > Math.PI / 2) return o; boolean dedans = b < 1; double u = Math.min(B - 1.0001, -Math.log(Math.max(1e-12, dedans ? 1 - b : 1 - 1 / b)) / Metrique.FIN * (B - 1)); int k = (int) u; double q = u - k; int z = dedans ? 0 : B; return 2 * (A[z + k] * (1 - q) + A[z + k + 1] * q + (dedans ? 0 : Math.PI / 2)) - o;
    }
}
