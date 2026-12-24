package nexus;

import java.util.*;

/**
 * Les glyphes du xerboxion, au trait, dans leur vrai dessin (le carré de 100 de son lexique), et le xer qui les montre un à un sur une affiche ou sur le téléphone.
 * Quatre koins aux coins, un xer en hexagone, au milieu une chose du xerboxion et son nom. Rien n'est envoyé : tout se calcule de l'heure du monde.
 */
public final class Glyphe {
    /** Un mot du xerboxion : son glyphe et son nom. */
    private record Mot(String nom, String glyphe) {}
    /** L = une ligne brisée, C = un rond (x, y, rayon), P = un point plein (x, y, rayon), E = une ellipse (x, y, rayons, angle). */
    private static final Map<String, String> DESSINS = new HashMap<>();
    static {
        DESSINS.put("ion", "C 50 50 36;P 50 50 6"); DESSINS.put("koin", "L 50 14 88 82 12 82 50 14;P 50 60 5"); DESSINS.put("trion", "L 50 14 88 82 12 82 50 14;L 50 30 50 74;L 26 58 74 58");
        DESSINS.put("cubion", "L 18 32 68 32 68 82 18 82 18 32;L 18 32 34 16 84 16 84 66 68 82;L 68 32 84 16"); DESSINS.put("xerboxion", "L 18 32 68 32 68 82 18 82 18 32;L 18 32 34 16 84 16 84 66 68 82;L 68 32 84 16;L 30 44 50 70;L 50 44 30 70");
        DESSINS.put("wormion", "C 50 50 36;C 50 50 22;P 50 50 8"); DESSINS.put("portion", "L 16 16 84 16 84 84 16 84 16 16;L 32 32 68 32 68 68 32 68 32 32;P 50 50 6"); DESSINS.put("tsoin", "L 24 14 76 14 24 86 76 86 24 14;P 50 50 5");
        DESSINS.put("bion", "P 50 50 6;E 50 50 36 13 0;E 50 50 36 13 60;E 50 50 36 13 120"); DESSINS.put("spherion", "C 50 50 36;E 50 50 36 14 0;E 50 50 14 36 0"); DESSINS.put("kion", "L 50 10 90 50 50 90 10 50 50 10;L 50 10 50 90;L 10 50 90 50"); DESSINS.put("xeroction", "P 50 50 7;C 50 50 22;C 50 50 38");
        DESSINS.put("ploxion", "L 50 10 90 50 50 90 10 50 50 10;L 50 30 70 50 50 70 30 50 50 30"); DESSINS.put("xer", "L 50 12 83 31 83 69 50 88 17 69 17 31 50 12"); DESSINS.put("xerbot", "L 22 34 78 34 78 80 22 80 22 34;L 50 34 50 18;P 50 15 4;P 38 54 5;P 62 54 5;L 40 68 60 68");
        DESSINS.put("carte", "L 50 88 26 54 22 40 26 26 38 14 50 12 62 14 74 26 78 40 74 54 50 88;C 50 40 9"); DESSINS.put("compte", "C 50 36 16;L 18 86 24 68 38 58 62 58 76 68 82 86"); DESSINS.put("os", "L 12 18 88 18 88 82 12 82 12 18;L 26 40 38 50 26 60;L 46 62 66 62"); DESSINS.put("iphone", "L 28 10 72 10 72 90 28 90 28 10;L 44 80 56 80");
        DESSINS.put("reseau", "L 22 80 22 66;L 40 80 40 52;L 58 80 58 38;L 76 80 76 22"); DESSINS.put("ferme", "L 50 88 50 34;L 50 50 30 44 22 26 42 30 50 50;L 50 62 70 56 78 38 58 42 50 62"); DESSINS.put("fusee", "L 50 10 64 30 64 66 36 66 36 30 50 10;L 36 50 22 72 36 66;L 64 50 78 72 64 66;C 50 38 6;L 44 74 50 90 56 74");
        DESSINS.put("message", "L 16 22 84 22 84 66 46 66 28 82 28 66 16 66 16 22"); DESSINS.put("infos", "C 50 50 36;P 50 32 5;L 50 46 50 72");
    }
    /** D'abord ses mots, puis ses grands chantiers. */
    private static final List<Mot> MOTS = List.of(new Mot("ion", "ion"), new Mot("koin", "koin"), new Mot("kion", "kion"), new Mot("trion", "trion"), new Mot("bion", "bion"), new Mot("cubion", "cubion"), new Mot("ploxion", "ploxion"), new Mot("xer", "xer"), new Mot("tsoin", "tsoin"), new Mot("portion", "portion"), new Mot("wormion", "wormion"), new Mot("spherion", "spherion"), new Mot("xeroction", "xeroction"), new Mot("xerboxion", "xerboxion"),
        new Mot("space cubion", "fusee"), new Mot("nexus", "reseau"), new Mot("carte ultime", "carte"), new Mot("machine à tsoins", "tsoin"), new Mot("xerboxion-os", "os"), new Mot("la forge", "xeroction"), new Mot("app iphone", "iphone"), new Mot("les glyphes", "trion"), new Mot("les amis", "compte"), new Mot("xerfarm", "ferme"), new Mot("xerbot", "xerbot"));
    private static final Map<String, float[][]> TRAITS = new HashMap<>();
    /** Ses traits : chacun une suite de x, y ; un point plein commence par son rayon négatif. */
    private static float[][] traits(String nom) {
        return TRAITS.computeIfAbsent(nom, k -> { List<float[]> l = new ArrayList<>(); for (String t : DESSINS.get(k).split(";")) { String[] q = t.split(" "); float[] v = new float[q.length - 1]; for (int i = 0; i < v.length; i++) v[i] = Float.parseFloat(q[i + 1]); switch (q[0]) { case "L" -> l.add(v); case "P" -> l.add(new float[]{-v[2], v[0], v[1]}); case "C" -> l.add(ellipse(v[0], v[1], v[2], v[2], 0)); default -> l.add(ellipse(v[0], v[1], v[2], v[3], v[4])); } } return l.toArray(float[][]::new); });
    }
    private static float[] ellipse(float x, float y, float a, float b, float tour) { float[] r = new float[66]; double z = Math.toRadians(tour); for (int i = 0; i <= 32; i++) { double q = Math.PI * i / 16 - Math.PI / 2, u = a * Math.cos(q), v = b * Math.sin(q); r[2 * i] = (float) (x + u * Math.cos(z) - v * Math.sin(z)); r[2 * i + 1] = (float) (y + u * Math.sin(z) + v * Math.cos(z)); } return r; }
    /** @param part ce qui en est déjà tracé, de 0 à 1 : il se dessine sous nos yeux */
    static void tracer(int[] px, int l, int h, String nom, double cx, double cy, double cote, int c, double part, double gros) {
        double k = cote / 100, e = Math.max(.5, gros); float[][] t = traits(nom); double total = 0; for (float[] f : t) total += longueur(f); double reste = total * Math.min(1, part);
        for (float[] f : t) {
            if (reste <= 0) return; if (f[0] < 0) { disque(px, l, h, cx + (f[1] - 50) * k, cy + (f[2] - 50) * k, Math.max(.6, -f[0] * k), c); reste -= longueur(f); continue; }
            for (int i = 2; i < f.length && reste > 0; i += 2) { double x0 = f[i - 2], y0 = f[i - 1], d = Math.hypot(f[i] - x0, f[i + 1] - y0), p = Math.min(1, reste / Math.max(1e-6, d)); reste -= d; int n = Math.max(1, (int) Math.ceil(d * p * k / Math.max(.4, e * .3))); for (int j = 0; j <= n; j++) { double q = p * j / n; disque(px, l, h, cx + (x0 + (f[i] - x0) * q - 50) * k, cy + (y0 + (f[i + 1] - y0) * q - 50) * k, e, c); } }
        }
    }
    private static double longueur(float[] f) { if (f[0] < 0) return 4; double d = 0; for (int i = 2; i < f.length; i += 2) d += Math.hypot(f[i] - f[i - 2], f[i + 1] - f[i - 1]); return d; }
    private static void disque(int[] px, int l, int h, double x, double y, double r, int c) { if (r <= .75) { Scene.poser(px, l, h, (int) Math.floor(x), (int) Math.floor(y), c); return; } for (int j = (int) Math.floor(y - r); j <= y + r; j++) for (int i = (int) Math.floor(x - r); i <= x + r; i++) if ((i + .5 - x) * (i + .5 - x) + (j + .5 - y) * (j + .5 - y) <= r * r) Scene.poser(px, l, h, i, j, c); }

    private static final double PAS = 5;
    /** Quatre koins aux coins, leurs fils qui font le kion, le xer autour ; au milieu un mot du xerboxion se trace, s'écrit, puis laisse la place. */
    static void xer(int[] px, int l, int h, Scene.Vue v, int encre) {
        long n = (long) Math.floor(v.t() / PAS); double s = v.t() - n * PAS, fin = Math.clamp((PAS - s) / .5, 0, 1); boolean g = v.gris(); Mot m = MOTS.get((int) Math.floorMod(n, (long) MOTS.size())); int c = Math.min(l, h), couleur = g ? encre : Scene.mele(Scene.teinte(.52 + .0618 * 7 * n), 0xFFFFFF, .3), pale = g ? 0x8A8A84 : Scene.fois(encre, .4), fond = g ? 0xB8B8B0 : Scene.fois(encre, .16);
        double cx = l / 2., cy = h * .44, koin = c * .13, bord = c * .1; boolean petit = c < 40;
        if (!petit) {
            if (!g) for (int i = 0; i < l * h / 260; i++) { double a = v.t() * (.3 + Scene.sort(i, 5)) + 9 * Scene.sort(i, 6); Scene.poser(px, l, h, (int) (Scene.sort(i, 1) * l), (int) (Scene.sort(i, 2) * h), Scene.fois(encre, .12 + .3 * Math.pow(Math.max(0, Math.sin(a)), 4))); }
            double[][] coins = {{bord, bord}, {l - bord, bord}, {l - bord, h - bord}, {bord, h - bord}}; for (int i = 0; i < 4; i++) { double[] a = coins[i]; double dx = cx - a[0], dy = cy - a[1], d = Math.hypot(dx, dy), x0 = a[0] + dx / d * koin * .7, y0 = a[1] + dy / d * koin * .7, x1 = cx - dx / d * c * .3, y1 = cy - dy / d * c * .3; int p = (int) Math.hypot(x1 - x0, y1 - y0); double tete = (v.t() * .5 + i * .25) % 1; for (int j = 0; j <= p; j++) { double q = j / (double) Math.max(1, p), w = Math.exp(-Math.pow((q - tete) * 9, 2)); Scene.poser(px, l, h, (int) (x0 + (x1 - x0) * q), (int) (y0 + (y1 - y0) * q), g ? fond : Scene.mele(fond, couleur, w)); } tracer(px, l, h, "koin", a[0], a[1], koin * 1.25, pale, 1, c / 280.); }
            tracer(px, l, h, "xer", cx, cy, c * .74, pale, 1, c / 130.);
        }
        int trait = g ? encre : Scene.fois(couleur, fin); double cote = petit ? c * .8 : c * .4; tracer(px, l, h, m.glyphe, cx, petit ? h * .4 : cy, cote, trait, g ? 1 : s / 1.2, cote / 44);
        String mot = Scene.propre(m.nom); int e = Math.max(1, Math.min((int) (petit ? l : l - 2.6 * (bord + koin * .5)) / Scene.largeur(mot), Math.max(1, c / 44))), large = Scene.largeur(mot) * e; if (large <= l) { int y = petit ? h - 5 * e : (int) (h * .87) - 2 * e, lettres = g ? mot.length() : (int) Math.min(mot.length(), s * 14); Scene.mot(px, l, h, mot.substring(0, lettres), (l - large) / 2, y, e, g ? encre : Scene.mele(0, 0xFFFFFF, fin)); }
    }
    private Glyphe() {}
}
