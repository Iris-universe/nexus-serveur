package nexus.scene;

import java.util.*;
import java.util.concurrent.CompletableFuture;
import org.joml.Vector3d;

/**
 * Quelqu'un à notre place dans un autre univers, le temps d'en apercevoir les habitants : sans personne dedans, une partie attend et rien n'y bouge.
 * Il entre par une porte où chacun a sa partie, marche jusqu'à la créature la plus proche, la réveille s'il le faut, puis fait nos pas à nous. Ce sont ses touches, et l'univers décide de tout le reste, comme pour n'importe quel voyageur.
 */
public final class Sosie {
    public enum Etat { ATTEND, CHERCHE, TROUVE, PERDU }
    /** Assez près pour être vu ; trop long, on renonce. */ private static final double PRES = 9, VU = 16, PATIENCE = 60;
    public final Visite v; private final String porte; public Etat etat = Etat.ATTEND; private double debut, calcul, coince, tir, bouge = -1; private Vector3d la = new Vector3d(); private List<double[]> chemin = List.of(); private CompletableFuture<Sentier> sentier; private CompletableFuture<List<double[]>> suite; private float lacet; private int hasard;
    /** Dans un monde de murs dans tous les sens : son chemin, où il en est, et vers qui. */ private Marche marche; private CompletableFuture<List<double[]>> route; private List<double[]> piste; private int rendu; private double detour = -1, ecart; private boolean flane;
    /** Ceux qui vivent là, et depuis quand ils bougent. */ private static final class Vie { double x, y, z, vu, mouvement = -1; } private final Map<Integer, Vie> vies = new HashMap<>();
    public Sosie(Visite v, String porte) { this.v = v; this.porte = porte; }

    /** Une créature vivante : numéro, place (ses pieds), et si elle bouge en ce moment. */ public record Vivant(int id, double x, double y, double z, boolean eveille) {}
    public List<Vivant> vivants(double t) {
        List<Vivant> r = new ArrayList<>(); for (Peintre.Dresse d : v.dresses(t)) if ((d.drapeaux() & 8) != 0) r.add(vie(d.id(), d.x(), d.y(), d.z(), t)); for (Vivants.Pose p : v.vivants.poses()) if (p.vit) r.add(vie(p.id, p.m.m30(), p.m.m31() + p.bas, p.m.m32(), t)); vies.values().removeIf(x -> t - x.vu > 3); return r;
    }
    private Vivant vie(int i, double x, double y, double z, double t) { Vie q = vies.get(i); if (q == null) { vies.put(i, q = new Vie()); q.x = x; q.y = y; q.z = z; } q.vu = t; if (Math.abs(x - q.x) + Math.abs(y - q.y) + Math.abs(z - q.z) > .15) { q.x = x; q.y = y; q.z = z; q.mouvement = t; } return new Vivant(i, x, y, z, q.mouvement > 0 && t - q.mouvement < 4); }

    /** À chaque image. but : où sont nos pieds, dans sa scène, une fois qu'il a trouvé ; null sinon. */
    public void tour(Vector3d but) {
        if (etat == Etat.PERDU || !v.prete()) return; double t = Visite.maintenant();
        if (etat == Etat.ATTEND) { Scene.Porte p = null; for (Scene.Porte x : v.scene.portes) if (x.id().equals(porte)) p = x; if (p == null) { etat = Etat.PERDU; return; } lacet = (float) Math.toRadians(p.yaw()); v.entrer(porte, p.p(), new double[3], lacet); debut = coince = t; etat = Etat.CHERCHE; if (v.scene.plan != null) { Plan l = v.scene.plan; sentier = CompletableFuture.supplyAsync(() -> new Sentier(l)); } else if (v.scene.arbre != null) marche = new Marche(v.scene.arbre, v.scene.voyageur); ecart = lacet; }
        Vector3d p = v.pieds(); if (p.distance(la) > .3) { la = p; bouge = t; } int b = 0; double avance = 0, vers = lacet; v.regard = null; v.regardT = null; v.issues.clear();
        if (etat == Etat.TROUVE) { if (but == null) { v.marcher(0, 0, 0, lacet); return; } double x = but.x - p.x, z = but.z - p.z, d = Math.hypot(x, z); if (d > .35) { vers = Math.atan2(-x, z); avance = Math.min(1, d / 1.5); if (d > 3) b |= Pas.COURSE; } v.marcher((float) avance, 0, b, lacet = (float) vers); return; }
        List<Vivant> l = vivants(v.heure()); Vivant pres = null; double dm = 1e9; for (Vivant x : l) { double d = Math.sqrt(p.distanceSquared(x.x, x.y, x.z)); if (x.eveille) d *= .5; if (d < dm) { dm = d; pres = x; } } double vrai = pres == null ? 1e9 : Math.sqrt(p.distanceSquared(pres.x, pres.y, pres.z));
        if (pres != null && pres.eveille && vrai < VU && Math.abs(pres.y - p.y) < 4) { etat = Etat.TROUVE; v.marcher(0, 0, 0, lacet); return; } if (t - debut > PATIENCE || v.immobile) { etat = Etat.PERDU; return; }
        if (sentier != null) {
            if (sentier.isCompletedExceptionally()) { etat = Etat.PERDU; return; } if (suite != null && suite.isDone()) { if (!suite.isCompletedExceptionally()) chemin = suite.join(); suite = null; }
            if (sentier.isDone() && suite == null && t - calcul > .7 && !l.isEmpty()) { calcul = t; Sentier s = sentier.join(); List<double[]> buts = l.stream().map(x -> new double[]{x.x, x.z}).toList(); double x = p.x, z = p.z; suite = CompletableFuture.supplyAsync(() -> s.vers(x, z, buts)); }
            if (vrai > PRES && chemin.size() > 2) { int m = 0; double q = 1e9; for (int i = 0; i < chemin.size(); i++) { double d = Math.hypot(chemin.get(i)[0] - p.x, chemin.get(i)[1] - p.z); if (d < q) { q = d; m = i; } } double[] c = chemin.get(Math.min(m + 2, chemin.size() - 1)); vers = Math.atan2(-(c[0] - p.x), c[1] - p.z); avance = 1; }
        } else if (piste != null || pres == null || vrai > 4) {
            if (route != null && route.isDone()) { piste = route.isCompletedExceptionally() || route.join().size() < 2 ? null : route.join(); rendu = 0; route = null; bouge = t; if (piste == null) calcul = t + 2; }
            if (marche != null && route == null && t > detour && t > calcul && (piste == null || flane && !l.isEmpty() || t - calcul > 5)) { flane = l.isEmpty(); calcul = t; double[] de = {p.x, p.y, p.z}; List<double[]> buts = l.stream().map(x -> new double[]{x.x, x.y, x.z}).toList(); route = CompletableFuture.supplyAsync(() -> marche.vers(de, buts)); }
            avance = 1; if (piste != null) { while (rendu < piste.size() && Math.hypot(piste.get(rendu)[0] - p.x, piste.get(rendu)[1] - p.z) < .8) rendu++; if (rendu >= piste.size() || t - bouge > 1.8) { piste = null; calcul = 0; } else vers = Math.atan2(-(piste.get(rendu)[0] - p.x), piste.get(rendu)[1] - p.z); }
            if (piste == null && route != null && t > detour) avance = 0; else if (piste == null) { double droit = pres == null ? ecart : Math.atan2(-(pres.x - p.x), pres.z - p.z); if (t < detour) vers = ecart; else vers = droit; if (t - bouge > .5 && t - coince > .8) { coince = t; ecart = vers + (Math.random() < .5 ? -1 : 1) * (.9 + Math.random() * 1.4); detour = t + .8 + Math.random() * 1.8; vers = ecart; } }
            if (avance > 0 && t - bouge > .3) b |= Pas.SAUT; if (avance > 0) b |= Pas.COURSE;
        }
        if (t >= detour && pres != null && vrai < 14 && !pres.eveille && vrai < PRES + 1) vers = Math.atan2(-(pres.x - p.x), pres.z - p.z); // il dort : un bruit le réveille
        if (vrai < VU && t - tir > 1.4) tir = t; if (t - tir < .1) b |= Pas.AGIR; if (sentier != null && avance > 0 && t - bouge > .4 && t % .5 < .25) b |= Pas.SERVIR; lacet = (float) vers; v.marcher((float) avance, 0, b, lacet);
    }
    public Vector3d pieds() { return v.pieds(); }
}
