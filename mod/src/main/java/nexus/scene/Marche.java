package nexus.scene;

import java.util.*;

/**
 * Un chemin à pied dans un monde de murs dans tous les sens : on essaie vraiment les pas, un mètre à la fois dans huit directions, avec la physique du lieu ({@link Arbre#pas}).
 * Ce qui bouge (portes, ascenseurs) est compté comme ouvert : une porte de jeu s'écarte quand on arrive. Rien de Minecraft ici.
 */
final class Marche {
    private static final int ESSAIS = 7000; private static final Pas.Boite[] PERSONNE = {}; private static final Arbre.Montres OUVERT = new Arbre.Montres() { @Override public double de(int h) { return 0; } @Override public double allure(int h) { return 0; } };
    private record Noeud(double[] p, double g, double f, Noeud pere) {} private final Arbre arbre; private final Pas.Reglages r; private final Random hasard = new Random(); /** Où l'on est déjà allé voir, d'un appel à l'autre. */ private final Set<Long> vus = new HashSet<>();
    Marche(Arbre a, Pas.Reglages r) { arbre = new Arbre(a); this.r = r; }
    private static long cle(double[] p, double c) { return (long) Math.floor(p[0] / c) * 73_856_093L ^ (long) Math.floor(p[1] / 1.5) * 19_349_663L ^ (long) Math.floor(p[2] / c) * 83_492_791L; }
    private static double pres(double[] p, List<double[]> buts) { double d = 1e9; for (double[] b : buts) d = Math.min(d, Math.sqrt((b[0] - p[0]) * (b[0] - p[0]) + (b[2] - p[2]) * (b[2] - p[2]) + 2 * (b[1] - p[1]) * (b[1] - p[1]))); return d; }
    /** Vers le plus proche des buts (à moins de six mètres et bien en vue), sinon le plus près possible ; sans but, un coin pas encore vu. */
    List<double[]> vers(double[] de, List<double[]> buts) {
        PriorityQueue<Noeud> q = new PriorityQueue<>(Comparator.comparingDouble(Noeud::f)); Map<Long, Double> faits = new HashMap<>(); boolean flane = buts.isEmpty(); q.add(new Noeud(de.clone(), 0, 0, null)); Noeud mieux = null; double score = 1e18; int n = 0; vus.add(cle(de, 6));
        while (!q.isEmpty() && n++ < ESSAIS) {
            Noeud a = q.poll(); if (a.g > faits.getOrDefault(cle(a.p, .7), 1e9)) continue; double d = flane ? 0 : pres(a.p, buts), s = flane ? (vus.contains(cle(a.p, 6)) ? 1000 : 0) - Math.min(a.g, 40) + hasard.nextDouble() * 12 : d + a.g * .05; if (s < score) { score = s; mieux = a; }
            if (d < 6 && !flane && buts.stream().anyMatch(b -> Math.hypot(b[0] - a.p[0], b[2] - a.p[2]) < 6 && Math.abs(b[1] - a.p[1]) < 2 && arbre.voit(a.p[0], a.p[1], a.p[2], b[0], b[1] + .2, b[2]))) { mieux = a; break; } if (flane && a.g > 60) break;
            for (int i = 0; i < 8; i++) {
                double l = i * Math.PI / 4; Pas.Corps c = new Pas.Corps(); System.arraycopy(a.p, 0, c.p, 0, 3); c.v[0] = -Math.sin(l) * r.marche(); c.v[2] = Math.cos(l) * r.marche(); c.sol = true; int m = (int) Math.ceil(1 / (r.marche() * Pas.D)); for (int k = 0; k < m; k++) arbre.pas(c, commande(127, l), r, PERSONNE, OUVERT); for (int k = 0; k < 60 && !c.sol && arbre.niveau == 0; k++) arbre.pas(c, commande(0, l), r, PERSONNE, OUVERT);
                double fait = Math.hypot(c.p[0] - a.p[0], c.p[2] - a.p[2]); if (fait < .45 || !c.sol && arbre.niveau == 0) continue; int e = arbre.liquide(c.p[0], c.p[1] + .1, c.p[2], OUVERT); if (e == Arbre.LAVE || e == Arbre.VASE) continue;
                double g = a.g + 1 + (arbre.niveau > 0 ? 3 : 0) + (a.p[1] - c.p[1] > 3 ? 4 : 0); long k = cle(c.p, .7); Double o = faits.get(k); if (o != null && o <= g) continue; faits.put(k, g); q.add(new Noeud(c.p.clone(), g, g + (flane ? 0 : pres(c.p, buts) * 1.3), a));
            }
        }
        LinkedList<double[]> l = new LinkedList<>(); for (Noeud w = mieux; w != null; w = w.pere) l.addFirst(new double[]{w.p[0], w.p[2], w.p[1]}); if (mieux != null) vus.add(cle(mieux.p, 6)); return new ArrayList<>(l);
    }
    private static Pas.Commande commande(int avance, double lacet) { return new Pas.Commande(0, avance, 0, 0, (float) lacet, 0); }
}
