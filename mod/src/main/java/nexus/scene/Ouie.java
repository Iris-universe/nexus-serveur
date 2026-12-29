package nexus.scene;

import org.joml.Vector3d;

/**
 * Un son qui passe par une porte. Calcul pur : ni Minecraft, ni OpenAL.
 * On connaît l'image du son dans le monde de l'oreille (là où il serait si les deux mondes n'en faisaient qu'un). Il arrive par l'ouverture : on l'entend dans cette direction, aussi loin que le chemin plié est long.
 * L'oreille dans l'ouverture, le chemin n'est plus plié et rien n'est retenu : le son est exactement celui qu'on entend une fois passé. C'est ce qui rend le passage continu, dans les deux sens.
 */
public final class Ouie {
    /** Le cadre : son milieu, ses deux axes (unitaires) et ses demi-tailles, dans le monde de l'oreille. */
    public record Trou(Vector3d milieu, Vector3d droite, Vector3d haut, double l, double h) {
        Vector3d normale() { return droite.cross(haut, new Vector3d()).normalize(); }
        /** Le point du cadre le plus proche. */
        public Vector3d pres(Vector3d p) { Vector3d d = p.sub(milieu, new Vector3d()); double x = Math.clamp(d.dot(droite), -l, l), y = Math.clamp(d.dot(haut), -h, h); return new Vector3d(milieu).fma(x, droite).fma(y, haut); }
        public double distance(Vector3d p) { return pres(p).distance(p); }
    }
    /** Où le placer autour de l'oreille (`x y z`, à la bonne distance), ce qu'il garde de sa force, ce qu'il garde de ses aigus. `chemin` : sa vraie longueur. */
    public record Entendu(double x, double y, double z, double chemin, float force, float clair) {}

    /** Au-delà, une porte ne laisse plus rien entendre, en mètres. */
    public static final double LOIN = 16;
    /** Ce que laisse passer une porte à cette distance de l'oreille : tout quand on y est, un murmure à cinq mètres. */
    public static float force(double d) { return d >= LOIN ? 0 : (float) ((.28 + .72 * Math.exp(-d / 2.2)) * (1 - d / LOIN)); }
    public static float clair(double d) { return (float) (.05 + .95 * Math.exp(-d / 1.7)); }

    public static Entendu entendre(Vector3d oreille, Vector3d image, Trou t) {
        double d = t.distance(oreille); Vector3d n = t.normale(), vrai = image.sub(oreille, new Vector3d()); double a = oreille.sub(t.milieu, new Vector3d()).dot(n), b = image.sub(t.milieu, new Vector3d()).dot(n);
        // du même côté que l'oreille, il ressort par la porte après en avoir fait le tour : son reflet est derrière
        Vector3d s = new Vector3d(image); if (a * b > 0) s.fma(-2 * b, n); double c = a * b > 0 ? -b : b, k = a - c == 0 ? 0 : a / (a - c);
        Vector3d p = t.pres(oreille.lerp(s, Math.clamp(k, 0, 1), new Vector3d())); double chemin = p.distance(oreille) + p.distance(image); Vector3d v = p.sub(oreille, new Vector3d());
        // tout près, la direction devient celle du son lui-même
        double r = Math.clamp(1 - d / 1.2, 0, 1); r = r * r * (3 - 2 * r); if (v.lengthSquared() < 1e-9) v.set(vrai); if (v.lengthSquared() > 1e-12) v.normalize(); if (vrai.lengthSquared() > 1e-12) v.lerp(vrai.normalize(new Vector3d()), r); if (v.lengthSquared() < 1e-6) v.set(n); v.normalize(chemin);
        return new Entendu(v.x, v.y, v.z, chemin, force(d), clair(d));
    }
    private Ouie() {}
}
