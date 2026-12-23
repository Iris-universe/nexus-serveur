package nexus.client;

import java.lang.management.*;
import java.nio.file.*;
import java.util.*;

/** La durée de chaque image pendant un passage, à côté de celle du jeu normal juste avant : le journal dit si ça s'est vu, et pour chaque arrêt, où est passé le temps. */
final class Fluidite {
    private static final int GROSSE = 50, GARDE = 900;
    private static final float[] normal = new float[GARDE]; private static int n, i;
    /** approche, traversée, arrivée */
    private static final List<List<Float>> PHASES = List.of(new ArrayList<>(), new ArrayList<>(), new ArrayList<>());
    private static long derniere; private static float courant = 16;
    /** Une image vient de finir. phase : -1 en jeu normal. */
    static float image(int phase) {
        long t = System.nanoTime(); float ms = derniere == 0 ? 0 : (t - derniere) / 1e6f; derniere = t; long[] r = releve(); if (phase >= 0 && avant != null) { long c = r[0] - avant[0]; if (c > coutPire) { coutPire = c; coutPhase = phase; } if (c > 50) couteuses++; } if (ms > ARRET && ms < 60_000 && avant != null && ARRETS.size() < 12) ARRETS.add((phase < 0 ? "jeu normal" : NOMS.get(phase)) + " " + cause(ms, avant, r)); avant = r; if (ms == 0 || ms > 60_000) return courant; courant += (Math.min(ms, 100) - courant) * .05f;
        if (phase < 0) { normal[i] = ms; i = (i + 1) % GARDE; n = Math.min(GARDE, n + 1); } else if (PHASES.get(phase).size() < 20_000) PHASES.get(phase).add(ms); return courant;
    }
    static void recommencer() { PHASES.forEach(List::clear); ARRETS.clear(); coutPire = coutPhase = couteuses = 0; }
    /** Hors d'une partie : rien à comparer. */
    static void rien() { n = i = 0; derniere = 0; avant = null; ARRETS.clear(); }

    // --- un arrêt : la faute à qui ? -------------------------------------------------------------------------------------
    private static final int ARRET = 150; private static final List<String> NOMS = List.of("approche", "traversée", "arrivée"), ARRETS = new ArrayList<>(); private static long[] avant; /** Le travail du jeu lui-même, sans ce que la machine fait attendre. */ private static long coutPire; private static int coutPhase, couteuses;
    private static final ThreadMXBean FILS = ManagementFactory.getThreadMXBean(); private static final List<GarbageCollectorMXBean> TRI = ManagementFactory.getGarbageCollectorMXBeans(); private static final boolean LINUX = Files.isReadable(Path.of("/proc/thread-self/schedstat"));
    /** ms de processeur de ce fil, ms de ramasse-miettes ; et là où le système le dit (Linux) : ms à attendre un processeur, ms volées à la machine par son hébergeur (tous processeurs), nombre de processeurs. */
    private static long[] releve() {
        long tri = 0; for (var g : TRI) tri += Math.max(0, g.getCollectionTime()); long[] r = {FILS.isCurrentThreadCpuTimeSupported() ? FILS.getCurrentThreadCpuTime() / 1_000_000 : -1, tri, -1, -1}; if (!LINUX) return r;
        try { r[2] = Long.parseLong(Files.readString(Path.of("/proc/thread-self/schedstat")).split(" ")[1]) / 1_000_000; String s = Files.readString(Path.of("/proc/stat")); r[3] = Long.parseLong(s.substring(0, s.indexOf('\n')).trim().split(" +")[8]) * 10; } catch (java.io.IOException | RuntimeException e) { /* tant pis */ } return r;
    }
    private static String cause(float ms, long[] a, long[] b) {
        String s = String.format(Locale.ROOT, "%.0f ms (processeur %d, ramasse-miettes %d", ms, b[0] - a[0], b[1] - a[1]); return b[2] < 0 ? s + ")" : s + ", en attente d'un processeur " + (b[2] - a[2]) + ", volé " + (b[3] - a[3]) / Runtime.getRuntime().availableProcessors() + ")";
    }
    /** Les arrêts depuis le dernier bilan. */
    static String arrets() { return ARRETS.isEmpty() ? "aucun arrêt de plus de " + ARRET + " ms" : "arrêts : " + String.join(" ; ", ARRETS); }
    private static String dire(List<Float> l) {
        if (l.isEmpty()) return "rien"; List<Float> t = new ArrayList<>(l); Collections.sort(t); long g = t.stream().filter(x -> x > GROSSE).count();
        return String.format(Locale.ROOT, "pire %.0f ms, %d sur %d au-dessus de %d ms, médiane %.0f", t.getLast(), g, t.size(), GROSSE, t.get(t.size() / 2));
    }
    static String bilan() { List<Float> l = new ArrayList<>(); for (int k = 0; k < n; k++) l.add(normal[k]); List<Float> tout = new ArrayList<>(); PHASES.forEach(tout::addAll); return "images du passage : " + dire(tout) + " | jeu normal juste avant : " + dire(l) + " | détail : approche " + dire(PHASES.get(0)) + " ; traversée " + dire(PHASES.get(1)) + " ; arrivée " + dire(PHASES.get(2)) + " | processeur : pire image " + coutPire + " ms (" + NOMS.get(coutPhase) + "), " + couteuses + " au-dessus de 50 ms | " + arrets(); }
    private Fluidite() {}
}
