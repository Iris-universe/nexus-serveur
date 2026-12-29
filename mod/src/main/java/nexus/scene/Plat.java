package nexus.scene;

import com.google.gson.*;
import java.util.*;
import org.joml.*;
import org.joml.Math;

/**
 * Entrer dans un monde à plat (docs/PLAT.md) : d'où l'on regarde à chaque instant du passage, et ce que veulent dire les touches. Sans rien de Minecraft.
 * `k` va de 0 (l'œil du joueur, tel qu'il voyait par la porte) à 1 (la vue plate). Tout se calcule depuis l'œil et la projection du moment : à k = 0, l'image est la même au point près, et on peut faire demi-tour à tout instant.
 */
public final class Plat {
    /** grandit : la porte s'étend jusqu'à remplir l'écran, au lieu qu'on la franchisse ; image : on y voit la vue plate elle-même, posée `recul` mètres derrière, haute de `haut`. */ public record Passe(boolean grandit, boolean image, float recul, float haut) {}
    /** Un écran en direct : l'image de la scène qui le porte, sa taille en points, en mètres. */ public record Ecran(String image, int l, int h, float large, float haut) {}
    /** p : un point du plan où l'on joue ; axe : sa droite ; fond : ce qui s'éloigne ; loin 0 : même champ de vision que le joueur. */
    public record Reglage(Vector3d p, Vector3f axe, Vector3f fond, float haut, float loin, float epais, float points, float[] bornes, float duree, Map<String, Passe> portes, Ecran ecran) {
        static Reglage lire(JsonObject o) {
            float[] p = l(o, "p", 3, null), a = l(o, "axe", 3, null); float n = (float) java.lang.Math.hypot(a[0], a[2]); if (n < 1e-4f) throw new IllegalArgumentException("scène refusée : axe"); Vector3f x = new Vector3f(a[0] / n, 0, a[2] / n); Map<String, Passe> m = new HashMap<>(); JsonObject q = o.has("portes") ? o.getAsJsonObject("portes") : new JsonObject(); if (q.size() > 64) throw new IllegalArgumentException("scène refusée : portes");
            for (var e : q.entrySet()) { JsonObject v = e.getValue().getAsJsonObject(); String g = v.has("passe") ? v.get("passe").getAsString() : "aplatir"; m.put(e.getKey(), new Passe(!g.equals("aplatir"), g.equals("cadre"), n(v, "recul", .7f, .05f, 20), n(v, "haut", 6, .5f, 100))); }
            Ecran c = null; if (o.has("ecran")) { JsonObject v = o.getAsJsonObject("ecran"); c = new Ecran(v.get("image").getAsString(), (int) n(v, "l", 1280, 64, Forme.IMAGE), (int) n(v, "h", 720, 64, Forme.IMAGE), n(v, "large", 3.2f, .1f, 100), n(v, "haut", 1.8f, .1f, 100)); }
            return new Reglage(new Vector3d(p[0], p[1], p[2]), x, new Vector3f(x.z, 0, -x.x), n(o, "haut", 11, .5f, 200), n(o, "loin", 40, 0, 500), n(o, "epais", 1.5f, 0, 10), n(o, "points", 0, 0, 256), l(o, "bornes", 4, new float[]{-1e5f, -1e5f, 1e5f, 1e5f}), n(o, "duree", .8f, .1f, 3), m, c);
        }
        private static float n(JsonObject o, String k, float d, float a, float b) { float v = o.has(k) ? o.get(k).getAsFloat() : d; if (!Float.isFinite(v)) throw new IllegalArgumentException("scène refusée : " + k); return Math.clamp(a, b, v); }
        private static float[] l(JsonObject o, String k, int n, float[] d) { if (!o.has(k) && d != null) return d; JsonArray a = o.getAsJsonArray(k); if (a.size() != n) throw new IllegalArgumentException("scène refusée : " + k); float[] r = new float[n]; for (int i = 0; i < n; i++) { r[i] = a.get(i).getAsFloat(); if (!Float.isFinite(r[i]) || Math.abs(r[i]) > 1e5f) throw new IllegalArgumentException("scène refusée : " + k); } return r; }
        public Passe passe(String porte) { return portes.getOrDefault(porte, new Passe(false, false, .7f, 6)); }
        double u(Vector3d v) { return (v.x - p.x) * axe.x + (v.z - p.z) * axe.z; } double w(Vector3d v) { return (v.x - p.x) * fond.x + (v.z - p.z) * fond.z; }
    }
    /** Ce qu'il faut pour dessiner : l'épaisseur du jeu s'écrase de `aplat` sur son plan. */
    public record Vue(Matrix4f vue, Matrix4f projection, Vector3d oeil, Vector4f tranche, float epais, float aplat, /** Peinte sur un plan derrière la porte : la profondeur y tient dans une tranche étroite autour de `FOND`. */ boolean peinte) { public static final float FOND = .1f; Vue(Matrix4f v, Matrix4f p, Vector3d o, Vector4f t, float e, float a) { this(v, p, o, t, e, a, false); } }
    /** Les pas à envoyer. */ public record Pas2(float avance, float cote, int boutons, float lacet) {}
    public static final int HAUT = 1, BAS = 2, GAUCHE = 4, DROITE = 8;

    public final Reglage r; public final Scene.Porte porte; public final Passe passe; /** Par où l'on entre. */ private final Vector3f dir; /** Une porte au bout de la tranche : on y entre dans le sens de la marche. 0 : elle est de face. */ private final int bout;
    public float k; private int sens = 1; private boolean sortie; private int cap = 1, avant; private boolean elan; private int elanTouches, elanVers; /** Sa vitesse le long de la tranche, en m/s : on repart d'autant plus tôt qu'on court. */ private double vite; public float duree; /** Sans mouvement de caméra : d'une vue à l'autre d'un coup, sous un fondu (Ailleurs le dessine). */ public boolean calme;
    private double cx, cy; private boolean pose; /** La souris décale un peu la vue : les plans glissent les uns sur les autres. */ private double jx, jy;

    public Plat(Reglage r, Scene.Porte porte, Passe passe) { this.r = r; this.porte = porte; this.passe = passe; duree = r.duree; double y = java.lang.Math.toRadians(porte.yaw()); dir = new Vector3f((float) -java.lang.Math.sin(y), 0, (float) java.lang.Math.cos(y)); float d = dir.dot(r.axe); bout = d > .7f ? 1 : d < -.7f ? -1 : 0; if (bout != 0) cap = bout; }
    /** On passe la porte : la touche tenue continue de vouloir dire « par là » tant qu'on ne la lâche pas. regard : où l'on regardait, le long de la tranche (-1 à 1). */
    public void entrer(int touches, float lacet, float tangage) { corps = this.lacet = lacetEntree = lacet; this.tangage = tangage; float regard = regard(lacet); elan = touches != 0; elanTouches = avant = touches; elanVers = bout != 0 ? (touches & BAS) != 0 ? -bout : bout : regard > .35f ? 1 : regard < -.35f ? -1 : 0; if (elanVers != 0) cap = elanVers; sens = 1; sortie = false; }
    /** Où regarde l'œil du joueur : figé à l'entrée, il se tourne doucement vers la porte quand on repart. */ public float lacet, tangage; private float lacetEntree;
    public float regard(float lacet) { return (float) (-java.lang.Math.sin(lacet) * r.axe.x + java.lang.Math.cos(lacet) * r.axe.z); }
    /** De côté, on ressort en marchant : la touche tenue doit alors avancer dans Minecraft aussi. */ public boolean auBout() { return bout != 0; }
    /** Le lacet du corps : il pivote, il ne saute pas ; à plat, il se retourne comme une carte. */
    private float corps; public float corps() { return corps; }
    public boolean plate() { return k >= 1; } public boolean enSortie() { return sens < 0; } public int cap() { return cap; }
    /** Quitter (la touche d'un logiciel, ou le menu). */ public void quitter() { sortie = true; sens = -1; }
    /** Le lacet qu'a l'œil en repartant : vers la porte si elle est au bout ; sinon celui de l'entrée, on recule. */ public float lacetSortie() { float s = bout != 0 ? -1 : 1; return (float) java.lang.Math.atan2(-dir.x * s, dir.z * s); }
    public static float doux(float t) { t = Math.clamp(0f, 1f, t); return t * t * t * (t * (t * 6 - 15) + 10); }

    /** À chaque image. sol : ses pieds touchent. */
    public Pas2 commander(int touches, boolean saut, boolean course, Vector3d pieds, boolean sol, double dt) { float lacetOeil = lacet;
        if (elan && touches != elanTouches) elan = false; int neuves = touches & ~avant; avant = touches; double u = r.u(pieds), up = r.u(new Vector3d(porte.p()[0], porte.p()[1], porte.p()[2])); int i = 0; float g = (float) Math.clamp(-1.0, 1.0, -r.w(pieds) * 5);
        if (r.ecran != null) { sens = sortie ? -1 : 1; g = 0; }
        else {
            if (elan) i = elanVers; else { i = ((touches & DROITE) != 0 ? 1 : 0) - ((touches & GAUCHE) != 0 ? 1 : 0); if (bout != 0 && i == 0 && k < .6f) { int l = regard(lacetOeil) >= 0 ? 1 : -1; i = (touches & HAUT) != 0 ? l : (touches & BAS) != 0 ? -l : 0; } }
            if (bout != 0) { double d = (u - up) * bout; sens = i == -bout && d < (calme ? .7 : duree * Math.max(4.4, vite) + 1.2) ? -1 : 1; }
            else { if (!elan && !sortie && k > .5f && sol && (neuves & (HAUT | BAS)) != 0 && Math.abs(u - up) < 1.8) sortie = true; if (sortie && k > .35f && (neuves & (GAUCHE | DROITE)) != 0) sortie = false; sens = sortie ? -1 : 1; if (sortie) { /* il revient d'abord devant la porte */ double e = up - u; i = passe.grandit || Math.abs(e) < .15 ? 0 : e > 0 ? 1 : -1; g = passe.grandit ? g : k < .28f && Math.abs(e) < .45 ? (float) -java.lang.Math.signum(dir.dot(r.fond)) : g; } }
        }
        if (i != 0) cap = i; k = calme ? sens > 0 ? 1 : 0 : (float) Math.clamp(0.0, 1.0, k + sens * dt / duree);
        // tant que l'œil n'est pas revenu dans le corps, on ne repasse pas la porte
        if (bout != 0 && sens < 0 && k > 0 && (u - up) * bout < .2 + vite * vite / 60) i = 0;
        if (!passe.grandit) { float vers = sens < 0 ? lacetSortie() : lacetEntree, m = k >= 1 ? 1 : (float) (1 - java.lang.Math.exp(-dt * 9)); lacet += (float) java.lang.Math.IEEEremainder(vers - lacet, java.lang.Math.PI * 2) * m; if (sens < 0) tangage *= 1 - m; }
        float fx = r.axe.x * cap, fz = r.axe.z * cap, l = (float) java.lang.Math.atan2(-fx, fz); corps += (float) (java.lang.Math.IEEEremainder(l - corps, java.lang.Math.PI * 2) * (1 - java.lang.Math.exp(-dt * (k < 1 ? 9 : 22)))); float cote = (float) (java.lang.Math.cos(l) * r.fond.x + java.lang.Math.sin(l) * r.fond.z);
        return new Pas2(i != 0 ? 1 : 0, g * java.lang.Math.signum(cote), (saut && !sortie ? Pas.SAUT : 0) | (course ? Pas.COURSE : 0), l);
    }
    /** dx, dy : la souris, en degrés. */ public void souris(double dx, double dy) { jx = Math.clamp(-1.0, 1.0, jx + dx * .02); jy = Math.clamp(-1.0, 1.0, jy - dy * .02); }
    /** La caméra plate suit les pieds ; élan : sa vitesse le long de la tranche. */
    public void suivre(Vector3d pieds, double vx, double vz, double dt, float rapport, int hautEcran) {
        if (r.ecran != null) { cx = 0; cy = 0; pose = true; return; } float h = hauteur(hautEcran, rapport) / 2, l = h * rapport; double e = vx * r.axe.x + vz * r.axe.z; vite = Math.min(20, Math.abs(e)); double tx = r.u(pieds) + e * .28, ty = pieds.y - r.p.y + h * .42; float[] b = r.bornes; tx = b[0] + l < b[2] - l ? Math.clamp(b[0] + l, b[2] - l, tx) : (b[0] + b[2]) / 2; ty = b[1] + h < b[3] - h ? Math.clamp(b[1] + h, b[3] - h, ty) : (b[1] + b[3]) / 2;
        if (!pose || Math.abs(tx - cx) > l * 2) { cx = tx; cy = ty; pose = true; } else { cx += (tx - cx) * (1 - java.lang.Math.exp(-dt * 3.2)); cy += (ty - cy) * (1 - java.lang.Math.exp(-dt * 3.5)); } double f = java.lang.Math.exp(-dt * .7); jx *= f; jy *= f;
    }
    /** Ce qu'on voit de haut en bas une fois à plat : un point du dessin fait un nombre entier de points de l'écran. */
    float hauteur(int hautEcran, float rapport) { if (r.ecran != null) return Math.max(r.ecran.haut, r.ecran.large / rapport); if (r.points <= 0) return r.haut; return hautEcran / (r.points * Math.max(1, Math.round(hautEcran / (r.haut * r.points)))); }
    private Vector4f tranche(Vector3d o) { return new Vector4f(r.fond, (float) ((o.x - r.p.x) * r.fond.x + (o.z - r.p.z) * r.fond.z)); }
    private static final float APLAT = .94f;

    /** L'image de cet instant. rotation : de la scène vers l'œil ; projection : celle du joueur ; hautEcran : ses points de haut en bas. */
    public Vue vue(Matrix4f rotation, Matrix4f projection, Vector3d oeil, int hautEcran) {
        float k = this.k, tan0 = 1 / projection.m11(), rapport = projection.m11() / projection.m00(), h1 = hauteur(hautEcran, rapport); if (!pose) suivre(new Vector3d(porte.p()[0], porte.p()[1], porte.p()[2]), 0, 0, 0, rapport, hautEcran); float tan1 = r.loin > 0 ? h1 / 2 / r.loin : tan0, e = doux(k), loin = h1 / 2 / tan1; double pas = h1 / hautEcran, ux = cx + jx * 1.4, uy = cy + jy * .7; if (r.ecran == null && k >= 1) { ux = java.lang.Math.round(ux / pas) * pas; uy = java.lang.Math.round(uy / pas) * pas; }
        Vector3d c1 = new Vector3d(r.p).add(r.axe.x * ux, uy, r.axe.z * ux); Quaternionf q1 = new Quaternionf().lookAlong(r.fond, new Vector3f(0, 1, 0)); Vector3d plat = new Vector3d(c1).sub(r.fond.x * loin, 0, r.fond.z * loin);
        if (k <= 0 && !passe.image) return new Vue(rotation, projection, oeil, tranche(oeil), r.epais, 0);
        if (k >= 1) return new Vue(new Matrix4f().rotation(q1), serrer(projection, tan0 / tan1), plat, tranche(plat), r.epais, APLAT);
        if (passe.image) return image(rotation, projection, oeil, c1, plat, q1, h1, tan1, rapport, e);
        // on vise un point devant soi ; il glisse vers le milieu de la vue plate pendant qu'on s'en éloigne et que le champ se resserre
        Quaternionf q0 = new Quaternionf().setFromNormalized(rotation); Vector3f a = q0.conjugate(new Quaternionf()).transform(new Vector3f(0, 0, -1)); double s = a.dot(r.fond), d0 = s > .2 ? -tranche(oeil).w / s : 1.5; if (!(d0 > .4)) d0 = 1.5; d0 = java.lang.Math.min(d0, 4); float h0 = (float) (2 * d0 * tan0), h = (float) java.lang.Math.exp(Math.lerp(java.lang.Math.log(h0), java.lang.Math.log(h1), e)), tan = (float) java.lang.Math.exp(Math.lerp(java.lang.Math.log(tan0), java.lang.Math.log(tan1), e)); float v = Math.abs(h1 - h0) > .2f * h0 ? (h - h0) / (h1 - h0) : e;
        Vector3d f = new Vector3d(oeil).add(a.x * d0, a.y * d0, a.z * d0).lerp(c1, v); Quaternionf q = q0.slerp(q1, e, new Quaternionf()); Vector3f b = q.conjugate(new Quaternionf()).transform(new Vector3f(0, 0, -1)); double d = h / (2 * tan); Vector3d o = f.sub(b.x * d, b.y * d, b.z * d);
        return new Vue(new Matrix4f().rotation(q), serrer(projection, tan0 / tan), o, tranche(o), r.epais, APLAT * e);
    }
    private static Matrix4f serrer(Matrix4f p, float s) { return new Matrix4f().scaling(s, s, 1).mul(p); }
    /** La vue plate, peinte sur un plan derrière la porte ; ce plan vient se mettre juste devant l'œil. Pas une image d'écran : la même scène dessinée à travers ce plan, nette de près et sans bord. */
    private Vue image(Matrix4f rotation, Matrix4f projection, Vector3d oeil, Vector3d c1, Vector3d plat, Quaternionf q1, float h1, float tan1, float rapport, float e) {
        float hi = passe.haut, d1 = hi / 2 * projection.m11(); Vector3f droite = new Vector3f(-dir.z, 0, dir.x); Vector3d po = new Vector3d(porte.p()[0], porte.p()[1], porte.p()[2]); double nx = (r.u(po) - r.u(c1)) / (h1 / 2), ny = (po.y - c1.y) / (h1 / 2); Vector3d c = new Vector3d(po).add(dir.x * passe.recul - droite.x * nx * hi / 2, -ny * hi / 2, dir.z * passe.recul - droite.z * nx * hi / 2).sub(oeil);
        Quaternionf q0 = new Quaternionf().setFromNormalized(rotation); Vector3f ce = q0.transform(new Vector3f((float) c.x, (float) c.y, (float) c.z)); Quaternionf qp = q0.mul(new Quaternionf().lookAlong(dir, new Vector3f(0, 1, 0)).conjugate(), new Quaternionf()); ce.lerp(new Vector3f(0, 0, -d1), e); qp.slerp(new Quaternionf(), e);
        Vector4f x = projection.transform(new Vector4f(qp.transform(new Vector3f(hi / 2 * rapport, 0, 0)), 0)), y = projection.transform(new Vector4f(qp.transform(new Vector3f(0, hi / 2, 0)), 0)), w = projection.transform(new Vector4f(ce, 1)); float A = Vue.FOND, B = .03f; Matrix4f g = new Matrix4f(x.x, x.y, A * x.w, x.w, y.x, y.y, A * y.w, y.w, 0, 0, B, 0, w.x, w.y, A * w.w, w.w);
        return new Vue(new Matrix4f().rotation(q1), g.mul(new Matrix4f().setPerspective(2 * (float) java.lang.Math.atan(tan1), rapport, r.loin * .4f, 3000)), plat, tranche(plat), r.epais, APLAT, true);
    }
    /** Une porte grandit : l'œil resté dans Minecraft glisse encore un peu vers elle et s'arrête. d0 : d'où il est parti ; le même chemin dans les deux sens. */
    public float glisse(float d0) { float d1 = Math.min(d0, .45f); return d0 - d1 < .01f ? d0 : d1 + (d0 - d1) * (float) java.lang.Math.exp(-k * duree * 4.3 / (d0 - d1)); }
    /** Ce qu'il reste de la largeur de la porte quand la tranche s'écrase : au bout, elle s'écrase avec elle. */ public float large(float aplat) { return bout != 0 ? 1 - aplat : 1; }
    /** Le bord de la porte pendant qu'elle grandit. d : à combien de mètres on en est. */
    public float[] contour(float[] c, float d) { float e = doux(Math.min(1, k * 1.25f)), f = (float) java.lang.Math.exp(e * java.lang.Math.log(3 + 6 * d)), m = 0; for (int i = 1; i < c.length; i += 2) m = Math.max(m, c[i]); m /= 2; float[] r = new float[c.length]; for (int i = 0; i < c.length; i += 2) { r[i] = c[i] * f; r[i + 1] = m + (c[i + 1] - m) * f; } return r; }
}
