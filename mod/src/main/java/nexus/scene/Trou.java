package nexus.scene;

import org.joml.*;

/**
 * Un trou de ver, côté géométrie (docs/TROU-DE-VER.md) : où est sa bouche, et ce qui arrive à qui y entre. Rien de Minecraft ici : le serveur, le jeu et les essais s'en servent.
 * Les deux sphères se touchent par l'intérieur : qui entre par un point ressort par son image, et s'éloigne du milieu comme il s'en approchait. Entré de face, on ressort droit devant ; entré de côté, on a tourné.
 */
public final class Trou {
    /** Le milieu de la bouche est à hauteur d'yeux : on y entre en marchant, sans que le regard monte ni descende. Son rayon, quand rien ne le dit. */ public static final double MILIEU = 1.62; public static final float RAYON = 1.1f; /** Pareil là où l'on flotte (Rust : MILIEU_FLOTTE). */ public static final double FLOTTE = 1.25;
    public static boolean est(String forme) { return forme != null && forme.startsWith("ver:"); }
    /** ver:GRAINE ou ver:GRAINE:RAYON. */ public static String neuf(long graine) { return "ver:" + graine; }
    public static String avec(String forme, float rayon) { String[] m = forme.split(":"); return "ver:" + m[1] + ":" + String.format(java.util.Locale.ROOT, "%.2f", rayon); }
    /** Écrit comme il faut ? */ public static boolean bon(String forme) { if (!est(forme) || forme.length() > 48) return false; try { String[] m = forme.split(":"); Long.parseLong(m[1]); return m.length == 2 || m.length == 3 && rayon(forme) > 0; } catch (RuntimeException e) { return false; } }
    public static float rayon(String forme) { String[] m = forme.split(":"); if (m.length < 3) return RAYON; float r = Float.parseFloat(m[2]); return r >= .5f && r <= 3 ? r : 0; }
    /** La déchirure de la même graine : pour qui ne peut pas dessiner un trou de ver. */ public static String faille(String forme) { return Contour.faille(Long.parseLong(forme.split(":")[1])); }
    /** Le cercle qu'elle a vu de face, pour ce qui a besoin d'un cadre plat (les sons, un repli). */
    public static String cercle(String forme) { float r = rayon(forme); StringBuilder s = new StringBuilder(); for (int i = 0; i < 24; i++) { double a = i * java.lang.Math.PI / 12; s.append(String.format(java.util.Locale.ROOT, i == 0 ? "%.3f,%.3f" : " %.3f,%.3f", r * java.lang.Math.cos(a), MILIEU + r * java.lang.Math.sin(a))); } return s.toString(); }

    /** Entrer : le point d'entrée, celui de sortie, et de combien tout tourne. */
    public record Passage(Vector3d entree, Vector3d sortie, Matrix3d tour) {
        /** Où est, de l'autre côté, ce qui continue tout droit ici. */ public Vector3d point(Vector3dc p) { return tour.transform(new Vector3d(p).sub(entree)).add(sortie); }
        public Vector3d sens(double x, double y, double z) { return tour.transform(new Vector3d(x, y, z)); }
        /** Le regard, compté comme Minecraft : {lacet, tangage} en degrés ; le lacet reste au plus près de celui d'avant. */
        public float[] regard(double lacet, double tangage) { double a = java.lang.Math.toRadians(lacet), b = java.lang.Math.toRadians(tangage), c = java.lang.Math.cos(b); Vector3d d = sens(-java.lang.Math.sin(a) * c, -java.lang.Math.sin(b), java.lang.Math.cos(a) * c); double h = java.lang.Math.hypot(d.x, d.z);
            if (h < 1e-4) { Vector3d t = sens(-java.lang.Math.sin(a), 0, java.lang.Math.cos(a)); d.x = t.x; d.z = t.z; } double l = java.lang.Math.toDegrees(java.lang.Math.atan2(-d.x, d.z)); return new float[]{(float) (lacet + java.lang.Math.IEEEremainder(l - lacet, 360)), (float) java.lang.Math.toDegrees(java.lang.Math.atan2(-d.y, java.lang.Math.max(h, 1e-9)))}; }
        /** La vue de quelqu'un resté ici, pour dessiner là-bas. */ public Matrix4f vue(Matrix4f m) { return new Matrix4f(m).mul(new Matrix4f(new Matrix3f((float) tour.m00, (float) tour.m01, (float) tour.m02, (float) tour.m10, (float) tour.m11, (float) tour.m12, (float) tour.m20, (float) tour.m21, (float) tour.m22)).transpose()); }
    }
    /** Du côté d'ici vers le côté là-bas, pour une direction : les deux sphères se touchent par l'intérieur, donc l'une est l'image de l'autre dans une glace. Debout des deux côtés : la glace est verticale. lacet, lacetLa : vers où regarde chaque bouche, en radians ; qui entre droit dans la première ressort droit de la seconde. */
    public static Matrix3f miroir(double lacet, double lacetLa) { /* entré à l'azimut φ compté depuis la normale de la première, on ressort à π − φ de celle de la seconde */ double s = lacet + lacetLa; float c = (float) java.lang.Math.cos(s), k = (float) java.lang.Math.sin(s); return new Matrix3f().m00(c).m20(k).m02(k).m22(-c).m11(1).m01(0).m10(0).m12(0).m21(0); }
    /** Le passage par le point que `n` montre, depuis le milieu de la bouche A. Les lacets : vers où regarde chaque bouche, en degrés comme Minecraft. */
    public static Passage passage(Vector3dc a, double lacetA, Vector3dc b, double lacetB, Vector3dc n0, double rayon) {
        Vector3d n = new Vector3d(n0); if (n.length() < 1e-6) n.set(-java.lang.Math.sin(java.lang.Math.toRadians(lacetA)), 0, java.lang.Math.cos(java.lang.Math.toRadians(lacetA))); n.normalize(); Matrix3d m = new Matrix3d(miroir(java.lang.Math.toRadians(lacetA), java.lang.Math.toRadians(lacetB))), r = new Matrix3d(1 - 2 * n.x * n.x, -2 * n.x * n.y, -2 * n.x * n.z, -2 * n.x * n.y, 1 - 2 * n.y * n.y, -2 * n.y * n.z, -2 * n.x * n.z, -2 * n.y * n.z, 1 - 2 * n.z * n.z);
        return new Passage(new Vector3d(a).fma(rayon, n), new Vector3d(b).fma(rayon, m.transform(new Vector3d(n))), m.mul(r));
    }
    /** Où ce pas entre dans la bouche, compté depuis son milieu ; null s'il n'y entre pas. Il faut venir du dehors. */
    public static Vector3d entre(Vector3dc c, double rayon, Vector3dc de, Vector3dc a) {
        Vector3d p = new Vector3d(de).sub(c), d = new Vector3d(a).sub(de); double k = p.lengthSquared() - rayon * rayon, l = d.lengthSquared(); if (k < 0 || l < 1e-12 || l > 64 * 64) return null; double b = p.dot(d), e = b * b - l * k; if (b >= 0 || e <= 0) return null; double t = (-b - java.lang.Math.sqrt(e)) / l; return t > 1 ? null : p.fma(t, d);
    }
    private Trou() {}
}
