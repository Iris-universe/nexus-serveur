package nexus.client;

import java.util.*;

/** La durée de chaque image pendant un passage, à côté de celle du jeu normal juste avant : le journal dit si ça s'est vu. */
final class Fluidite {
    private static final int GROSSE = 50, GARDE = 900;
    private static final float[] normal = new float[GARDE]; private static int n, i;
    /** approche, traversée, arrivée */
    private static final List<List<Float>> PHASES = List.of(new ArrayList<>(), new ArrayList<>(), new ArrayList<>());
    private static long derniere; private static float courant = 16;
    /** Une image vient de finir. phase : -1 en jeu normal. */
    static float image(int phase) {
        long t = System.nanoTime(); float ms = derniere == 0 ? 0 : (t - derniere) / 1e6f; derniere = t; if (ms == 0 || ms > 60_000) return courant; courant += (Math.min(ms, 100) - courant) * .05f;
        if (phase < 0) { normal[i] = ms; i = (i + 1) % GARDE; n = Math.min(GARDE, n + 1); } else if (PHASES.get(phase).size() < 20_000) PHASES.get(phase).add(ms); return courant;
    }
    static void recommencer() { PHASES.forEach(List::clear); }
    /** Hors d'une partie : rien à comparer. */
    static void rien() { n = i = 0; derniere = 0; }
    private static String dire(List<Float> l) {
        if (l.isEmpty()) return "rien"; List<Float> t = new ArrayList<>(l); Collections.sort(t); long g = t.stream().filter(x -> x > GROSSE).count();
        return String.format(Locale.ROOT, "pire %.0f ms, %d sur %d au-dessus de %d ms, médiane %.0f", t.getLast(), g, t.size(), GROSSE, t.get(t.size() / 2));
    }
    static String bilan() { List<Float> l = new ArrayList<>(); for (int k = 0; k < n; k++) l.add(normal[k]); List<Float> tout = new ArrayList<>(); PHASES.forEach(tout::addAll); return "images du passage : " + dire(tout) + " | jeu normal juste avant : " + dire(l) + " | détail : approche " + dire(PHASES.get(0)) + " ; traversée " + dire(PHASES.get(1)) + " ; arrivée " + dire(PHASES.get(2)); }
    private Fluidite() {}
}
