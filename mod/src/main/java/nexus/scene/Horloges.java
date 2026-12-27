package nexus.scene;

import java.util.*;

/** Une horloge avance d'elle-même : odo + v × (t − t0). L'univers ne la redit que quand son allure change ; tapis, foreuses, fumée et bruits la suivent. */
public final class Horloges {
    public record Horloge(double odo, double t0, double v) { public double a(double t) { return odo + v * (t - t0); } }
    private final Map<Integer, Horloge> l = new HashMap<>();
    public void mettre(int h, double odo, double t0, double v) { if (l.size() < 65536 && Double.isFinite(odo) && Double.isFinite(t0) && Double.isFinite(v) && Math.abs(v) < 1e4) l.put(h, new Horloge(odo, t0, v)); }
    /** 0 = celle qui ne s'arrête jamais. */
    public double a(int h, double t) { if (h == 0) return t; Horloge x = l.get(h); return x == null ? 0 : x.a(t); }
    public double vitesse(int h) { if (h == 0) return 1; Horloge x = l.get(h); return x == null ? 0 : x.v; }
    public double depuis(int h) { Horloge x = h == 0 ? null : l.get(h); return x == null ? -1e9 : x.t0; }
}
