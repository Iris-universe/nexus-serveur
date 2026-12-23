package nexus;

import java.util.*;
import net.minecraft.world.phys.*;

/** Les convoyeurs d'une ligne : par où passe un bion d'un poste à l'autre. Le même calcul sur le serveur (la durée) et chez le joueur (le dessin). */
public final class Tapis {
    /** Ticks par bloc sur un convoyeur ; quatre fois plus sans lui, porté à bout de bras. */ public static final int LENT = 40;
    private final List<AABB> l; private final Map<List<Vec3>, List<Vec3>> chemins = new HashMap<>();
    public Tapis(List<AABB> l) { this.l = l; }
    public boolean vide() { return l.isEmpty(); }
    private int pres(Vec3 p) { int m = -1; double d = 1; for (int i = 0; i < l.size(); i++) { double e = l.get(i).distanceToSqr(p); if (e < d) { d = e; m = i; } } return m; }
    private static Vec3 sur(AABB b, Vec3 p) { double m = .03; return new Vec3(Math.clamp(p.x, b.minX + m, b.maxX - m), b.maxY, Math.clamp(p.z, b.minZ + m, b.maxZ - m)); }
    /** L'endroit d'un convoyeur le plus proche de p ; null : aucun à moins d'un bloc. */
    Vec3 sur(Vec3 p) { int i = pres(p); return i < 0 ? null : sur(l.get(i), p); }
    /** Les points par où passer. Deux points seulement : rien ne les relie. */
    public List<Vec3> chemin(Vec3 a, Vec3 b) { return chemins.computeIfAbsent(List.of(a, b), k -> chercher(a, b)); }
    private List<Vec3> chercher(Vec3 a, Vec3 b) {
        int i = pres(a), j = pres(b); if (i < 0 || j < 0) return List.of(a, b); int[] de = new int[l.size()]; Arrays.fill(de, -1); de[j] = j; ArrayDeque<Integer> f = new ArrayDeque<>(List.of(j));
        while (!f.isEmpty() && de[i] < 0) { int k = f.poll(); for (int n = 0; n < de.length; n++) if (de[n] < 0 && l.get(n).inflate(2e-3).intersects(l.get(k))) { de[n] = k; f.add(n); } }
        if (de[i] < 0) return List.of(a, b); List<Vec3> r = new ArrayList<>(List.of(a, sur(l.get(i), a)));
        for (int k = i; k != j; k = de[k]) { AABB x = l.get(k).inflate(2e-3).intersect(l.get(de[k]).inflate(2e-3)); r.add(new Vec3(x.getCenter().x, Math.max(l.get(k).maxY, l.get(de[k]).maxY), x.getCenter().z)); }
        r.add(sur(l.get(j), b)); r.add(b); return List.copyOf(r);
    }
    public static double longueur(List<Vec3> c) { double d = 0; for (int i = 1; i < c.size(); i++) d += c.get(i).distanceTo(c.get(i - 1)); return d; }
    /** Où on en est après d blocs. */
    public static Vec3 a(List<Vec3> c, double d) { for (int i = 1; i < c.size(); i++) { double e = c.get(i).distanceTo(c.get(i - 1)); if (d <= e && e > 0) return c.get(i - 1).lerp(c.get(i), Math.max(0, d) / e); d -= e; } return c.get(c.size() - 1); }
    int duree(Vec3 a, Vec3 b) { var c = chemin(a, b); return 10 + (int) (longueur(c) * (c.size() == 2 ? 4 * LENT : LENT)); }
}
