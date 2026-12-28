package nexus;

import java.util.*;

/**
 * Plusieurs personnes autour de Tic : de laquelle lui dit-on où elle est (`suit`) ? Une seule à la fois, et chacune son tour. Ce qu'il en fait vient de lui.
 * La même règle que dans tous les autres univers (scene/src/suivi.rs), avec le même essai. Comparée à onze autres : docs/ARCHITECTURE.md.
 */
final class Suivi {
    /** On la voit en deçà ; on la garde un peu plus loin, pour ne pas la perdre et la retrouver sans cesse (blocs). Le tour de chacune, si une autre attend (s). */ static final double VOIT = 24, GARDE = 28, TOUR = 45;
    private UUID lui; private double depuis; /** La fin de leur dernier tour. */ private final Map<UUID, Double> vus = new HashMap<>();
    void vider() { lui = null; vus.clear(); }
    /** t : l'heure, en secondes. `gens` : tous ceux de ce monde, et à quelle distance de lui. */
    UUID choisir(double t, Map<UUID, Double> gens) {
        vus.keySet().retainAll(gens.keySet());
        if (lui != null) {
            Double d = gens.get(lui); if (d != null && d < GARDE && (t - depuis < TOUR || gens.entrySet().stream().noneMatch(g -> !g.getKey().equals(lui) && g.getValue() < VOIT))) return lui;
            if (d != null) vus.put(lui, t);
        }
        // celle qui attend depuis le plus longtemps ; jamais vues : la plus proche
        lui = gens.entrySet().stream().filter(g -> g.getValue() < VOIT).min(Comparator.<Map.Entry<UUID, Double>>comparingDouble(g -> vus.getOrDefault(g.getKey(), Double.NEGATIVE_INFINITY)).thenComparingDouble(Map.Entry::getValue)).map(Map.Entry::getKey).orElse(null); depuis = t; return lui;
    }
}
