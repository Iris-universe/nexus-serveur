package nexus.client;

import org.joml.*;
import org.joml.Math;

/**
 * La tête de qui flotte : ni haut ni bas, elle tourne sans butée. Tourner se fait autour de sa propre tête ; laissée tranquille, elle se remet doucement debout, pour que personne n'ait mal au cœur.
 * Minecraft ne connaît qu'un lacet et un tangage : on lui donne ceux-là, et le roulis à part, à la caméra (ViewportEvent.ComputeCameraAngles).
 */
final class Flotteur {
    /** Vers où l'on regarde, et le haut de la tête. */ final Vector3d av = new Vector3d(0, 0, 1), ht = new Vector3d(0, 1, 0); float lacet, tangage, roulis; private double calme;
    Flotteur(float lacet, float tangage) { viser(lacet, tangage); }
    /** Droit, comme Minecraft. */ void viser(float l, float t) { double a = java.lang.Math.toRadians(l), b = java.lang.Math.toRadians(t); av.set(devant(a, b)); ht.set(haut(a, b)); lacet = l; tangage = t; roulis = 0; }
    private static Vector3d devant(double a, double b) { double c = java.lang.Math.cos(b); return new Vector3d(-java.lang.Math.sin(a) * c, -java.lang.Math.sin(b), java.lang.Math.cos(a) * c); }
    private static Vector3d haut(double a, double b) { double s = java.lang.Math.sin(b); return new Vector3d(-java.lang.Math.sin(a) * s, java.lang.Math.cos(b), java.lang.Math.cos(a) * s); }
    Vector3d droite() { return new Vector3d(av).cross(ht); }
    /** En degrés, comme la souris : x vers la droite, y vers le bas. */
    void tourner(double x, double y) { if (x == 0 && y == 0) return; calme = 0; double a = java.lang.Math.toRadians(x), b = java.lang.Math.toRadians(y); Vector3d d = droite(), f = new Vector3d(av).mul(java.lang.Math.cos(a)).fma(java.lang.Math.sin(a), d); av.set(new Vector3d(f).mul(java.lang.Math.cos(b)).fma(-java.lang.Math.sin(b), ht)); ht.mul(java.lang.Math.cos(b)).fma(java.lang.Math.sin(b), f); net(); dire(); }
    private void net() { av.normalize(); ht.fma(-ht.dot(av), av).normalize(); }
    /** Les trois angles que Minecraft comprend ; le lacet reste au plus près de celui d'avant. */
    private void dire() {
        double l = java.lang.Math.hypot(av.x, av.z) > 1e-4 ? java.lang.Math.atan2(-av.x, av.z) : av.y < 0 ? java.lang.Math.atan2(-ht.x, ht.z) : java.lang.Math.atan2(ht.x, -ht.z), t = java.lang.Math.asin(Math.clamp(-1.0, 1.0, -av.y)); Vector3d h = haut(l, t), d = devant(l, t).cross(h);
        lacet += (float) java.lang.Math.IEEEremainder(java.lang.Math.toDegrees(l) - lacet, 360); tangage = (float) java.lang.Math.toDegrees(t); roulis = (float) java.lang.Math.toDegrees(java.lang.Math.atan2(ht.dot(d), ht.dot(h)));
    }
    /** Le temps passe : la tête se redresse, sauf quand on regarde droit en haut ou droit en bas, où « debout » ne veut rien dire. presse : près d'un passage, Minecraft ne saura pas pencher la tête. */
    void redresser(double dt, boolean presse) {
        calme += dt; double v = java.lang.Math.abs(av.y); if (v > .94 && !presse) return; Vector3d h = new Vector3d(0, 1, 0).fma(-av.y, av); if (h.lengthSquared() < 1e-8) return; h.normalize(); double a = java.lang.Math.atan2(new Vector3d(ht).cross(h).dot(av), ht.dot(h)); if (java.lang.Math.abs(a) < 1e-4) { if (a != 0) { ht.set(h); dire(); } return; }
        // jamais d'à-coup : lent d'abord, et jamais plus d'un quart de tour en deux secondes
        double k = presse ? 5 : .9 * java.lang.Math.min(1, calme / 1.2) * java.lang.Math.min(1, (.94 - v) * 5), pas = a * (1 - java.lang.Math.exp(-dt * k)), max = dt * (presse ? 3 : .8); pas = Math.clamp(-max, max, pas); ht.rotateAxis(pas, av.x, av.y, av.z); net(); dire();
    }
    /** Où l'on se pousse, d'après les touches ; de longueur 1 au plus. */
    Vector3d poussee(float devant, float gauche, float haut) { Vector3d d = new Vector3d(av).mul(devant).fma(-gauche, droite()).fma(haut, ht); double n = d.length(); return n > 1 ? d.div(n) : d; }
}
