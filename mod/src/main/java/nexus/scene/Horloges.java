package nexus.scene;

import java.util.*;

/** Une horloge avance d'elle-même : odo + v × (t − t0). L'univers ne la redit que quand son allure change ; tapis, foreuses, fumée et bruits la suivent. */
public final class Horloges {
    public record Horloge(double odo, double t0, double v) { public double a(double t) { return odo + v * (t - t0); } }
    private final Map<Integer, Double> bases = new HashMap<>(); private int max; /** Combien de fois l'une d'elles a été réglée. */ public int fois;
    /** Ce qu'une horloge vaut tant que rien n'a été dit d'elle. */ public void base(int h, double x) { if (bases.size() < 65536 && h > 0 && Double.isFinite(x)) { bases.put(h, x); max = Math.max(max, h); } }
    public void vider() { fois++; l.clear(); } public void oublier() { l.clear(); bases.clear(); max = 0; }
    /** Toutes à la fois, rangées par numéro, pour la carte graphique. */ public int toutes(double t, float[] f) { int n = Math.min(max + 1, f.length); Arrays.fill(f, 0, n, 0); bases.forEach((h, x) -> { if (h < n) f[h] = x.floatValue(); }); l.forEach((h, x) -> { if (h < n) f[h] = (float) x.a(t); }); return n; }
    private final Map<Integer, Horloge> l = new HashMap<>();
    public void mettre(int h, double odo, double t0, double v) { if (l.size() < 65536 && Double.isFinite(odo) && Double.isFinite(t0) && Double.isFinite(v) && Math.abs(v) < 1e4) { fois++; l.put(h, new Horloge(odo, t0, v)); max = Math.max(max, h); } }
    /** 0 = celle qui ne s'arrête jamais. */
    public double a(int h, double t) { if (h == 0) return t; Horloge x = l.get(h); return x == null ? bases.getOrDefault(h, 0.0) : x.a(t); }
    public double vitesse(int h) { if (h == 0) return 1; Horloge x = l.get(h); return x == null ? 0 : x.v; }
    public double depuis(int h) { Horloge x = h == 0 ? null : l.get(h); return x == null ? -1e9 : x.t0; }
}
