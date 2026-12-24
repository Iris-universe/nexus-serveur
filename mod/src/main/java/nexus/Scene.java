package nexus;

import java.util.*;

/** Ce qu'une affiche montre à un instant : des points de couleur, calculés, jamais envoyés. Le même calcul pour un panneau, un mur entier, un écran ou un ruban ; il ne dépend que de ses réglages et de l'heure du monde, donc tous les joueurs voient la même chose. */
public final class Scene {
    public enum Quoi {
        COULEUR("Couleur"), ARC("Arc-en-ciel"), VAGUE("Vague"), FEU("Feu"), SCINTILLE("Scintille"), CIEL("Étoiles"), HEURE("Heure"), TEXTE("Texte"), MESURE("Mesure"), COURBE("Courbe"), DESSIN("Dessin"), SON("Musique"), XER("Xerboxion"), PAGE("Page web"), CORPS("Trois corps");
        public final String nom; Quoi(String n) { nom = n; }
        /** Elle bouge toute seule. */ public boolean vit() { return this == ARC || this == VAGUE || this == FEU || this == SCINTILLE || this == CIEL || this == SON || this == XER || this == PAGE || this == CORPS; }
        static final Quoi[] TOUS = values(); static Quoi de(int i) { return TOUS[Math.clamp(i, 0, TOUS.length - 1)]; }
    }
    /** Une étoile du ciel : un bion, à la couleur de ce qu'il est en vrai. */
    public record Etoile(String nom, int couleur) {}
    /** @param t secondes du monde @param jour l'heure du jeu, 0 à 23999 @param courbe ses dernières valeurs, de 0 à 100 @param gris elle n'a que du noir et du blanc */
    public record Vue(Quoi quoi, int couleur, String texte, byte[] dessin, Integer valeur, int pct, float[] courbe, int jour, double t, List<Etoile> ciel, boolean gris) {}

    // --- couleurs ---------------------------------------------------------------------------------------------------------------
    static int rvb(double r, double v, double b) { return (int) (255 * Math.clamp(r, 0, 1)) << 16 | (int) (255 * Math.clamp(v, 0, 1)) << 8 | (int) (255 * Math.clamp(b, 0, 1)); }
    static int teinte(double h) { h = (h - Math.floor(h)) * 6; return rvb(Math.abs(h - 3) - 1, 2 - Math.abs(h - 2), 2 - Math.abs(h - 4)); }
    public static int fois(int c, double k) { k = Math.clamp(k, 0, 1); return (int) ((c >> 16 & 255) * k) << 16 | (int) ((c >> 8 & 255) * k) << 8 | (int) ((c & 255) * k); }
    static int mele(int a, int b, double k) { k = Math.clamp(k, 0, 1); int r = 0; for (int s = 0; s < 24; s += 8) r |= (int) ((a >> s & 255) * (1 - k) + (b >> s & 255) * k) << s; return r; }
    /** Du vert au rouge, comme une jauge. */ static int jauge(int pct) { return pct < 50 ? mele(0x2EDC6A, 0xFFC930, pct / 50.) : mele(0xFFC930, 0xFF3B30, pct / 50. - 1); }
    static double lisse(double a, double b, double x) { x = Math.clamp((x - a) / (b - a), 0, 1); return x * x * (3 - 2 * x); }
    static double sort(int a, int b) { int h = a * 374761393 + b * 668265263; h = (h ^ h >>> 13) * 1274126177; return ((h ^ h >>> 16) & 0xFFFFFF) / (double) 0x1000000; }
    private static double bruit(double x, double y) { int a = (int) Math.floor(x), b = (int) Math.floor(y); double u = lisse(0, 1, x - a), v = lisse(0, 1, y - b); return (sort(a, b) * (1 - u) + sort(a + 1, b) * u) * (1 - v) + (sort(a, b + 1) * (1 - u) + sort(a + 1, b + 1) * u) * v; }
    private static int flamme(double k) { return k < .35 ? mele(0x120300, 0xB01800, k / .35) : k < .7 ? mele(0xB01800, 0xFF8A12, (k - .35) / .35) : mele(0xFF8A12, 0xFFF0A8, (k - .7) / .3); }

    // --- une seule lumière : une LED d'un ruban, une face unie ---------------------------------------------------------------------
    /** @param x sa place le long du ruban, en mètres du monde : deux rubans bout à bout se suivent sans se parler. @param n son numéro */
    public static int point(Vue v, double x, int n) {
        return switch (v.quoi) {
            case ARC -> teinte(x - v.t / 6); case VAGUE -> fois(v.couleur, .06 + .94 * Math.pow(.5 + .5 * Math.cos((x * 2 - v.t * .8) * Math.PI), 4)); case FEU -> flamme(.35 + .6 * bruit(x * 9, v.t * 5));
            case SCINTILLE, CIEL -> { double a = sort(n, (int) Math.floor(x * 97)), f = v.t * (.25 + a * .5) + a * 40; yield fois(sort(n, (int) Math.floor(f)) > .55 ? v.couleur : 0xFFFFFF, .05 + .95 * Math.pow(Math.sin(Math.PI * (f - Math.floor(f))), 6)); }
            case HEURE -> { double h = v.jour / 24000.; yield h < .5 ? mele(0xFFB15A, 0xFFF4E0, Math.sin(h * 2 * Math.PI)) : mele(0xFFB15A, 0x2B49C8, Math.sin((h - .5) * 2 * Math.PI)); }
            case MESURE, COURBE -> v.valeur == null ? 0 : jauge(v.pct); case SON -> fois(v.couleur, .05 + .95 * Math.pow(bande(v, .12) / 100, 1.5)); default -> v.couleur; };
    }
    /** La musique, à cette place du grave (0) à l'aigu (1), de 0 à 100. */
    static double bande(Vue v, double x) { if (v.courbe == null || v.courbe.length == 0) return 0; double q = Math.clamp(x, 0, 1) * (v.courbe.length - 1); int i = (int) q; return Math.clamp(v.courbe[i] + (v.courbe[Math.min(v.courbe.length - 1, i + 1)] - v.courbe[i]) * (q - i), 0, 100); }
    /** Une LED d'un ruban qui suit la musique : à chaque place sa note. */
    public static int note(Vue v, double part) { return fois(teinte(.62 - part * .75), .03 + .97 * Math.pow(bande(v, part) / 100, 1.6)); }
    /** Un ruban entier montre une mesure comme une barre : allumée jusque-là. */
    public static int barre(Vue v, double part) { return v.valeur != null && part * 100 <= v.pct ? jauge((int) (part * 100)) : 0x05060A; }

    // --- une image -------------------------------------------------------------------------------------------------------------------
    /** Remplit `px` (rouge, vert, bleu ; rang par rang depuis le haut). */
    public static void peindre(int[] px, int l, int h, Vue v) {
        int fond = v.gris ? 0xD8D8D0 : 0, encre = v.gris ? 0x16181C : v.couleur; Arrays.fill(px, 0, l * h, fond);
        switch (v.quoi) {
            case COULEUR -> Arrays.fill(px, 0, l * h, encre);
            case ARC, VAGUE -> { for (int y = 0; y < h; y++) for (int x = 0; x < l; x++) px[y * l + x] = v.quoi == Quoi.ARC ? teinte((x + y * .5) / 128. - v.t / 6) : fois(v.couleur, .08 + .92 * Math.pow(.5 + .5 * Math.sin(x * .11 + 1.6 * Math.sin(y * .06 + v.t * .7) - v.t * 2), 3)); }
            case FEU -> { for (int y = 0; y < h; y++) { double bas = 1 - (y + .5) / h; for (int x = 0; x < l; x++) { double n = bruit(x * .16, y * .1 + v.t * 3.2) * .65 + bruit(x * .37 + 9, y * .22 + v.t * 5) * .35, k = n * 1.5 - bas * 1.25 + .12; px[y * l + x] = k <= 0 ? 0 : flamme(k); } } }
            case SCINTILLE -> { int g = Math.max(3, Math.min(l, h) / 16); for (int y = 0; y < h; y += g) for (int x = 0; x < l; x += g) { double a = sort(x, y), f = v.t * (.3 + a * .5) + a * 40, k = Math.pow(Math.sin(Math.PI * (f - Math.floor(f))), 8); int i = (int) (sort(x + 7, (int) f + y) * g), j = (int) (sort(x, (int) f + y + 3) * g); if (x + i < l && y + j < h) px[(y + j) * l + x + i] = fois(sort(x, (int) f) > .5 ? v.couleur : 0xFFFFFF, k); } }
            case CIEL -> ciel(px, l, h, v, encre);
            case XER, PAGE -> Glyphe.xer(px, l, h, v, encre);
            case CORPS -> corps(px, l, h, v);
            case HEURE -> { int m = Math.floorMod(v.jour + 6000, 24000), z = ecrire(px, l, h, String.format("%02d:%02d", m / 1000, m % 1000 * 60 / 1000), encre, h >= 24 ? .42 : .5, 0); if (h >= 24) { double a = Math.PI * (v.jour % 12000) / 12000.; boolean jour = v.jour < 12000; int cx = (int) (l * (.5 - .4 * Math.cos(a))), r = Math.max(1, h / 24), cy = (int) (h * .93 - h * .17 * Math.sin(a)); for (int x = l / 12; x < l - l / 12; x += 2) poser(px, l, h, x, h - Math.max(1, h / 32), v.gris ? 0x808080 : fois(encre, .3)); rond(px, l, h, cx, cy, r + 1, v.gris ? encre : jour ? 0xFFD24A : 0xBFD0FF); if (!jour) rond(px, l, h, cx + r / 2 + 1, cy - r / 2, r, fond); } }
            case TEXTE -> texte(px, l, h, v, encre);
            case MESURE -> { if (v.valeur == null) { ecrire(px, l, h, "--", v.gris ? encre : fois(encre, .4), .5, 0); break; } ecrire(px, l, h, "" + v.valeur, encre, h >= 16 ? .42 : .4, 0); int b = Math.max(1, h / 10), n = Math.round((l - 4) * v.pct / 100f); for (int y = h - b - Math.max(1, h / 16); y < h - Math.max(1, h / 16); y++) for (int x = 0; x < l - 4; x++) px[y * l + x + 2] = x < n ? v.gris ? encre : jauge(x * 100 / (l - 4)) : v.gris ? 0xB0B0A8 : 0x14161E; }
            case COURBE -> { if (v.valeur == null || v.courbe == null) { ecrire(px, l, h, "--", v.gris ? encre : fois(encre, .4), .5, 0); break; } int haut = h / 4, bas = h - 2, n = v.courbe.length, avant = -1; for (int x = 0; x < l; x += 4) for (int k = 0; k <= 4; k++) poser(px, l, h, x, bas - (bas - haut) * k / 4, v.gris ? 0xA8A8A0 : 0x1C2130);
                for (int x = 0; x < l; x++) { double q = (x + .5) / l * (n - 1); int a = (int) q; double z = v.courbe[a] + (v.courbe[Math.min(n - 1, a + 1)] - v.courbe[a]) * (q - a); int y = bas - (int) Math.round((bas - haut) * Math.clamp(z, 0, 100) / 100); int de = avant < 0 ? y : Math.min(y, avant), a2 = avant < 0 ? y : Math.max(y, avant); for (int i = y; i <= bas; i++) if (!v.gris) poser(px, l, h, x, i, fois(encre, .16)); for (int i = de; i <= a2; i++) poser(px, l, h, x, i, encre); avant = y; }
                String s = "" + v.valeur; int e = Math.max(1, h / 32); mot(px, l, h, s, 2, Math.max(1, e), e, v.gris ? encre : 0xFFFFFF); }
            case SON -> { int n = 16, g = l >= 48 ? Math.max(1, l / 64) : 0; for (int i = 0; i < n; i++) { int a = i * l / n, z = (i + 1) * l / n - g, k = Math.max(1, (int) Math.round(bande(v, i / (n - 1.)) / 100 * h)); for (int y = h - k; y < h; y++) { if (h >= 48 && (h - 1 - y) % Math.max(2, h / 24) == 0) continue; int c = mele(encre, 0xFFFFFF, Math.pow((h - y) / (double) h, 2) * .8); for (int x = a; x < z; x++) px[y * l + x] = c; } } }
            case DESSIN -> { for (int y = 0; y < h; y++) for (int x = 0; x < l; x++) { int c = Math.min(l, h), a = (x - (l - c) / 2) * 16, b = (y - (h - c) / 2) * 16; if (a < 0 || b < 0 || a >= 16 * c || b >= 16 * c) continue; int k = v.dessin[b / c * 16 + a / c] & 63; if (k != 0) { int z = Dessin.couleur(k); px[y * l + x] = v.gris ? (z >> 16 & 255) * 3 + (z >> 8 & 255) * 6 + (z & 255) > 1500 ? 0x8A8A84 : encre : z; } } }
        }
    }
    /** Le ciel des bions : une étoile chacun, toujours à la même place. L'une après l'autre s'allume et dit son nom. */
    /** Trois masses égales qui se tournent autour sans jamais s'arrêter : des orbites qui reviennent exactement à leur départ (Šuvakov et Dmitrašinović, 2013 ; affinées par calcul). p1, p2, période ; la première dessine un huit. */
    private static final double[][] ORBITES = {{0.347116888119, 0.532724945388, 6.325913982927}, {0.282702090453, 0.327208971523, 10.963303088368}, {0.405915567128, 0.230163125985, 13.867123437212}, {0.083300071845, 0.127889255523, 10.464849526903}, {0.121453416450, 0.101202379947, 15.744094498275}};
    private static final int PAS = 600, SECONDES = 24; private static final float[][] CHEMINS = new float[ORBITES.length][]; private static final int[] ASTRES = {0xFF6B57, 0x4FD8E8, 0xFFD24A};
    /** Une période entière, calculée une fois : x, y des trois corps à chaque pas. */
    static float[] chemin(int o) {
        if (CHEMINS[o] != null) return CHEMINS[o]; double a = ORBITES[o][0], b = ORBITES[o][1], pas = ORBITES[o][2] / PAS; double[] y = {-1, 0, 1, 0, 0, 0, a, b, a, b, -2 * a, -2 * b}; float[] r = new float[PAS * 6 + 6];
        for (int i = 0; i <= PAS; i++) { for (int k = 0; k < 6; k++) r[i * 6 + k] = (float) y[k]; if (i < PAS) for (double t = 0; t < pas; ) { double m = 9; for (int j = 0; j < 3; j++) { int n = (j + 1) % 3; m = Math.min(m, Math.hypot(y[2 * j] - y[2 * n], y[2 * j + 1] - y[2 * n + 1])); } /* plus ils sont près, plus le pas est court */ double dt = Math.min(pas - t, .008 * m * Math.sqrt(m)); t = pas - t <= dt ? pas : t + dt; double[] k1 = pente(y, null, 0), k2 = pente(y, k1, dt / 2), k3 = pente(y, k2, dt / 2), k4 = pente(y, k3, dt); for (int k = 0; k < 12; k++) y[k] += dt / 6 * (k1[k] + 2 * k2[k] + 2 * k3[k] + k4[k]); } } return CHEMINS[o] = r;
    }
    private static double[] pente(double[] y, double[] k, double d) { double[] z = y.clone(), r = new double[12]; if (k != null) for (int i = 0; i < 12; i++) z[i] += d * k[i]; for (int i = 0; i < 6; i++) r[i] = z[i + 6]; for (int i = 0; i < 3; i++) for (int j = i + 1; j < 3; j++) { double x = z[2 * j] - z[2 * i], w = z[2 * j + 1] - z[2 * i + 1], n = x * x + w * w, q = n * Math.sqrt(n); r[6 + 2 * i] += x / q; r[7 + 2 * i] += w / q; r[6 + 2 * j] -= x / q; r[7 + 2 * j] -= w / q; } return r; }
    private static void corps(int[] px, int l, int h, Vue v) {
        int o = (int) Math.floorMod((long) (v.t / SECONDES), (long) ORBITES.length); float[] c = chemin(o); float gx = 0, gy = 0; for (int i = 0; i < c.length; i += 2) { gx = Math.max(gx, Math.abs(c[i])); gy = Math.max(gy, Math.abs(c[i + 1])); } double e = Math.min((l / 2. - 2) / gx, (h / 2. - 2) / gy), t = v.t / ORBITES[o][2], ou = (t - Math.floor(t)) * PAS; int r = Math.max(0, Math.min(l, h) / 28);
        for (int q = PAS / 3; q >= 0; q--) for (int k = 0; k < 3; k++) { int i = Math.floorMod((int) ou - q, PAS) * 6 + 2 * k, n = (int) Math.ceil(Math.max(Math.abs(c[i + 6] - c[i]), Math.abs(c[i + 7] - c[i + 1])) * e); for (int j = 0; j <= (q == 0 ? 0 : n); j++) { double f = n == 0 ? 0 : (double) j / n; poser(px, l, h, (int) Math.round(l / 2. + (c[i] + (c[i + 6] - c[i]) * f) * e), (int) Math.round(h / 2. - (c[i + 1] + (c[i + 7] - c[i + 1]) * f) * e), v.gris ? 0x808080 : fois(ASTRES[k], .75 * (1 - q * 3. / PAS) + .12)); } }
        for (int k = 0; k < 3; k++) { int i = (int) ou * 6 + 2 * k; double f = ou - (int) ou; rond(px, l, h, (int) Math.round(l / 2. + (c[i] + (c[i + 6] - c[i]) * f) * e), (int) Math.round(h / 2. - (c[i + 1] + (c[i + 7] - c[i + 1]) * f) * e), r, v.gris ? 0x16181C : ASTRES[k]); }
    }
    private static void ciel(int[] px, int l, int h, Vue v, int encre) {
        int n = Math.min(v.ciel.size(), Math.max(12, l * h / 40)), bas = Math.max(7, h / 6), pas = 5; if (n == 0) return; int elue = (int) Math.floorMod((long) (v.t / pas) * 7919L, (long) n); double f = v.t / pas - Math.floor(v.t / pas), eclat = Math.min(1, Math.min(f, 1 - f) * 6);
        for (int i = 0; i < n; i++) {
            Etoile e = v.ciel.get(i); int s = e.nom.hashCode(), x = 1 + (int) (sort(s, 1) * (l - 2)), y = 1 + (int) (sort(s, 2) * (h - bas - 2)); double k = .5 + .5 * Math.pow(.5 + .5 * Math.sin(v.t * (.5 + sort(s, 3)) + 20 * sort(s, 4)), 2); if (!v.gris) poser(px, l, h, x, y, fois(e.couleur, k)); else poser(px, l, h, x, y, encre);
            if (i == elue) { int r = Math.max(1, Math.min(l, h) / 32); for (int d = -r - 1; d <= r + 1; d++) { double w = eclat * (1 - Math.abs(d) / (r + 2.)); int c = v.gris ? encre : mele(e.couleur, 0xFFFFFF, .5); poser(px, l, h, x + d, y, fois(c, w)); poser(px, l, h, x, y + d, fois(c, w)); } }
        }
        Etoile e = v.ciel.get(elue); String m = propre(e.nom); int g = Math.max(1, h / 64), large = largeur(m) * g; int x = large <= l - 2 ? (l - large) / 2 : 1 - (int) (Math.max(0, f - .15) * (large - l + 2) * 1.4); if (large > l - 2) x = Math.max(x, l - 1 - large); mot(px, l, h, m, x, h - 6 * g, g, v.gris ? encre : fois(0xFFFFFF, eclat));
    }
    /** Un message : centré s'il tient, sinon il défile. */
    private static void texte(int[] px, int l, int h, Vue v, int c) {
        String s = propre(v.texte); if (s.isEmpty()) return; List<String> rangs = plier(s, l, h); if (rangs != null) { int e = echelle(rangs, l, h), y = (h - rangs.size() * 6 * e + e) / 2; for (String r : rangs) { mot(px, l, h, r, (l - largeur(r) * e) / 2, y, e, c); y += 6 * e; } return; }
        int e = Math.max(1, Math.min(h * 2 / 3 / 5, Math.max(1, l / 20))), large = largeur(s) * e, tour = large + l; int x = v.gris ? 1 : l - (int) (v.t * 12 * e % tour); mot(px, l, h, s, x, (h - 5 * e) / 2, e, c);
    }
    /** Coupé entre les mots, le plus gros possible ; null : trop long pour tenir. */
    private static List<String> plier(String s, int l, int h) {
        for (int e = Math.max(1, h / 7); e >= 1; e--) { List<String> r = new ArrayList<>(); String q = ""; boolean tient = true; for (String m : s.split(" +")) { if (largeur(m) * e > l) { tient = false; break; } String p = q.isEmpty() ? m : q + " " + m; if (largeur(p) * e <= l) q = p; else { r.add(q); q = m; } } if (!tient) continue; r.add(q); if (r.size() * 6 * e - e <= h) return r; } return null;
    }
    private static int echelle(List<String> r, int l, int h) { int m = 1; for (String s : r) m = Math.max(m, largeur(s)); return Math.max(1, Math.min(l / m, (h + 1) / (6 * r.size()))); }
    /** Un mot seul, le plus gros possible, son milieu à cette hauteur (0 en haut, 1 en bas). */
    private static int ecrire(int[] px, int l, int h, String s, int c, double milieu, int marge) { int e = Math.max(1, Math.min((l - 2 * marge) / largeur(s), (int) (h * .55 / 5))), y = (int) (h * milieu - 2.5 * e); mot(px, l, h, s, (l - largeur(s) * e) / 2, Math.max(0, y), e, c); return y + 5 * e; }
    static void poser(int[] px, int l, int h, int x, int y, int c) { if (x >= 0 && y >= 0 && x < l && y < h) px[y * l + x] = c; }
    private static void rond(int[] px, int l, int h, int cx, int cy, int r, int c) { for (int y = -r; y <= r; y++) for (int x = -r; x <= r; x++) if (x * x + y * y <= r * r + r / 2) poser(px, l, h, cx + x, cy + y, c); }

    // --- des lettres de 3 × 5 -----------------------------------------------------------------------------------------------------------
    private static final String SIGNES = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ-+.,:!?'%/=()";
    private static final int[] FORMES = {075557, 026227, 071747, 071317, 055711, 074717, 074757, 071222, 075757, 075717, 025755, 065656, 034443, 065556, 074647, 074644, 034553, 055755, 072227, 011152, 055655, 044447, 057755, 065555, 025552, 065644, 025563, 065655, 034216, 072222, 055557, 055552, 055775, 055255, 055222, 071247, 000700, 002720, 000002, 000024, 002020, 022202, 071202, 022000, 051245, 011244, 007070, 012221, 042224};
    /** En majuscules sans accent ; ce qu'on ne sait pas écrire devient un blanc. */
    public static String propre(String s) { String t = java.text.Normalizer.normalize(s.replace("œ", "oe").replace("æ", "ae").replace("×", "x").replace("’", "'"), java.text.Normalizer.Form.NFD).replaceAll("\\p{M}", "").toUpperCase(Locale.ROOT); StringBuilder b = new StringBuilder(); for (char c : t.toCharArray()) b.append(SIGNES.indexOf(c) >= 0 ? c : ' '); return b.toString().strip().replaceAll(" +", " "); }
    static int largeur(String s) { return Math.max(1, s.length() * 4 - 1); }
    static void mot(int[] px, int l, int h, String s, int x, int y, int e, int c) { for (int i = 0; i < s.length(); i++) { int x0 = x + 4 * e * i; if (x0 >= l || x0 + 3 * e <= 0) continue; int k = SIGNES.indexOf(s.charAt(i)); if (k < 0) continue; int m = FORMES[k]; for (int b = 0; b < 5; b++) for (int a = 0; a < 3; a++) if ((m >> 3 * (4 - b) + 2 - a & 1) != 0) for (int j = 0; j < e; j++) for (int g = 0; g < e; g++) poser(px, l, h, x0 + a * e + g, y + b * e + j, c); } }

    // --- le cubion touche son socle -------------------------------------------------------------------------------------------------------
    /** Durée du film, en tours : contact, montée, charge, éclair, onde. */
    static final int FILM = 72;
    /** Un point du cubion pendant le film. @param s secondes depuis le contact @param y sa hauteur dans la machine, de 0 à 1 @param r son écart au milieu de sa face, de 0 à 1 @param k un hasard qui lui est propre */
    public static int film(double s, double y, double r, int k, int coeur) {
        if (s < .4) return mele(0, 0xFFFFFF, lisse(.12, 0, y) * (1 - s / .4) * (.4 + .6 * sort(k, (int) (s * 20))));                                // une étincelle en bas
        if (s < 1.8) { double m = (s - .4) / 1.4 * 1.15, d = m - y; return d < 0 ? 0 : fois(mele(0x20E0FF, 0x2050FF, Math.min(1, d * 1.6)), .35 + .65 * Math.exp(-d * 9)); }   // l'énergie grimpe
        if (s < 2.5) { double q = (s - 1.8) / .7; return fois(mele(0x2050FF, 0xE8F6FF, q), .3 + .7 * Math.pow(.5 + .5 * Math.sin(r * 9 + q * q * 26), 2)); }          // elle tourbillonne vers le centre
        if (s < 2.75) return 0xFFFFFF;                                                                                                                       // l'éclair
        double o = (s - 2.75) / .85 * 1.3; return r > o ? fois(0xFFFFFF, .75 * Math.max(0, 1 - (s - 2.75) / .5)) : mele(0xFFFFFF, coeur, Math.min(1, (o - r) * 4));   // l'onde s'ouvre sur sa couleur
    }
    private Scene() {}
}
