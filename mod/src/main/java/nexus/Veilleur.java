package nexus;

import java.util.*;
import java.util.function.BooleanSupplier;
import net.minecraft.server.MinecraftServer;

/** Quand le serveur (ou l'image, pendant qu'on passe une porte) se fige, le journal dit où il était arrêté : on ne regarde sa pile que pendant qu'il est bloqué. */
public final class Veilleur {
    private static final org.slf4j.Logger JOURNAL = com.mojang.logging.LogUtils.getLogger();
    private static Veilleur serveur;
    static void demarrer(MinecraftServer s) { serveur = new Veilleur("Serveur figé", s.getRunningThread(), s::isPaused, 100, 400, 1000); }
    static void tour() { Veilleur v = serveur; if (v != null) v.bat(); }
    static void arreter() { Veilleur v = serveur; serveur = null; if (v != null) v.fini(); }

    private volatile long tour; private volatile boolean fini;
    /** Regarder toutes les `pas` ms, prendre la pile après `bloque` ms sans signe de vie, le dire si ça a duré `dire` ms. */
    public Veilleur(String nom, Thread f, BooleanSupplier pause, int pas, int bloque, int dire) { Thread t = new Thread(() -> veiller(nom, f, pause, pas, bloque, dire), "nexus-veilleur"); t.setDaemon(true); t.start(); }
    public void bat() { tour = System.nanoTime(); }
    public void fini() { fini = true; }
    private void veiller(String nom, Thread f, BooleanSupplier pause, int pas, int bloque, int dire) {
        Map<String, Integer> vus = new HashMap<>(); long arret = 0, vu = 0;
        while (!fini) try {
            Thread.sleep(pas); long t = tour; if (t == 0 || pause.getAsBoolean()) { vu = 0; arret = 0; vus.clear(); continue; }
            if (t != vu) { if (arret > 0) { long d = (t - vu) / 1_000_000; if (d > dire) { StringBuilder b = new StringBuilder(nom + " " + d + " ms. Où :"); vus.entrySet().stream().sorted((x, y) -> y.getValue() - x.getValue()).limit(3).forEach(e -> b.append("\n  ").append(e.getValue()).append(" fois : ").append(e.getKey())); JOURNAL.warn(b.toString()); } } arret = 0; vus.clear(); vu = t; continue; }
            long depuis = (System.nanoTime() - t) / 1_000_000; if (depuis > bloque) { arret = depuis; if (vus.size() < 200) vus.merge(pile(f), 1, Integer::sum); }
        } catch (InterruptedException e) { return; }
    }
    /** Le haut de la pile, puis ce qui vient du mod ou d'un autre mod plus bas. */
    private static String pile(Thread f) {
        StackTraceElement[] p = f.getStackTrace(); StringBuilder b = new StringBuilder(); int n = 0;
        for (int i = 0; i < p.length && n < 26; i++) { String c = p[i].getClassName(); if (c.contains("launch") || c.startsWith("net.neoforged.bus") || c.startsWith("jdk.")) continue; if (i < 10 || !c.startsWith("net.minecraft") && !c.startsWith("java")) { b.append(n++ == 0 ? "" : " < ").append(c.substring(c.lastIndexOf('.') + 1)).append('.').append(p[i].getMethodName()).append(':').append(p[i].getLineNumber()); } } return b.toString();
    }
}
