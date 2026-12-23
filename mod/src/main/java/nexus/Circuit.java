package nexus;

import com.google.gson.*;
import java.util.*;

/**
 * Un circuit imprimé, tiré d'un vrai fichier : la plaque, ses pistes, ses pastilles, ses trous, et la place de chaque composant. Des données, écrites par l'univers.
 * En mm depuis le coin, vu du dessus : x vers l'est, z vers le sud. face : 0 dessus, 1 dessous, 2 les deux (une pastille percée).
 */
public final class Circuit {
    public static final float EP = 1.6f, /** Entre deux trous d'une plaque. */ PAS = 2.54f; public static final int COTE_MAX = 256, PISTES_MAX = 1500, PASTILLES_MAX = 512, COMPOSANTS_MAX = 128;
    static final String BRASEE = "-brasee";
    public record Piste(float x0, float z0, float x1, float z1, float l, int face) { float longueur() { return (float) Math.hypot(x1 - x0, z1 - z0); } }
    /** compo : le composant dont c'est une patte, ou -1 : elle reste nue, pour un fil. */
    public record Pastille(float x, float z, float l, float p, int face, float trou, boolean rond, int compo) {}
    /** d = trou : un simple trou, sans cuivre. */
    public record Via(float x, float z, float d, float trou) {}
    public record Compo(String id, float x, float z, int angle, boolean dos) { Catalogue.Piece piece() { return Catalogue.PIECES.get(id); } }
    /** Un bout plat à dessiner : 4 coins (x, z), sa hauteur au-dessus de la face, sa couleur. sorte : voir plus bas. fait : à quel moment la fraise y passe, en mm de chemin. */
    public record Plaque(float[] c, int face, float h, int couleur, int sorte, float fait) {}
    public static final int CREUX = 0, CUIVRE = 1, PASTILLE = 2, TROU = 3;
    /** Un bout du chemin de la fraise. coupe : elle est dans la matière ; percer : elle reste sur place. */
    public record Pas(float x0, float z0, float x1, float z1, float debut, float fin, boolean coupe) {}

    public final int[] mm = new int[2]; public final int vernis; public final boolean[] plans = new boolean[2]; final float[][] contour;
    public final List<Piste> pistes = new ArrayList<>(); public final List<Pastille> pastilles = new ArrayList<>(); public final List<Via> vias = new ArrayList<>(); public final List<Compo> composants = new ArrayList<>(); private final List<float[]> aplats = new ArrayList<>();
    /** Le cuivre où l'étain a pris, quand ce n'est pas la patte d'un composant ; des fils et des gouttes en plus, en boîtes ; pas de plaque du tout. */ private final Set<Integer> etain = new HashSet<>(); private final List<float[]> plus = new ArrayList<>(); private final boolean sans;
    /** Câblé à la main sur le tapis : d'où il vient ; null : un circuit gravé. */ public final Ouvrage libre;
    private final JsonObject json; /** Voir Electronique.carte. */ volatile Electronique ouvrage;

    // --- lire ---------------------------------------------------------------------------------------------------------------------------------
    private static void exiger(boolean b, String m) { if (!b) throw new IllegalStateException("pcb : " + m); }
    private Circuit(JsonObject o) {
        libre = o.has("libre") ? Ouvrage.lire(o.getAsJsonObject("libre")) : null; if (libre != null) o = libre.pcb(); json = o; sans = o.has("sans"); boolean loin = o.has("loin"); JsonArray t = o.getAsJsonArray("mm"); for (int i = 0; i < 2; i++) { mm[i] = t.get(i).getAsInt(); exiger(mm[i] >= 5 && mm[i] <= COTE_MAX, "de 5 à " + COTE_MAX + " mm de côté"); }
        String c = Univers.texte(o, "vernis", "#1c5c46"); exiger(c.matches("#[0-9a-fA-F]{6}"), "vernis"); vernis = Integer.parseInt(c.substring(1), 16); JsonArray p = Univers.liste(o, "plans"); for (int i = 0; i < Math.min(2, p.size()); i++) plans[i] = p.get(i).getAsBoolean();
        for (float[] v : nombres(o, "pistes", 6, PISTES_MAX)) { point(v, 0); point(v, 2); exiger(v[4] > 0 && v[4] <= 20 && (v[5] == 0 || v[5] == 1), "piste"); pistes.add(new Piste(v[0], v[1], v[2], v[3], v[4], (int) v[5])); }
        for (float[] v : nombres(o, "aplats", 5, PISTES_MAX)) { point(v, 0); point(v, 2); exiger(v[0] < v[2] && v[1] < v[3] && (v[4] == 0 || v[4] == 1), "aplat"); aplats.add(v); }
        for (float[] v : nombres(o, "vias", 4, 512)) { point(v, 0); exiger(v[2] > 0 && v[2] <= 10 && v[3] > 0 && v[3] <= v[2], "via"); vias.add(new Via(v[0], v[1], v[2], v[3])); }
        for (float[] v : nombres(o, "trous", 3, 128)) { point(v, 0); exiger(v[2] > 0 && v[2] <= 50, "trou"); vias.add(new Via(v[0], v[1], v[2], v[2])); }
        JsonArray l = Univers.liste(o, "composants"); exiger(l.size() <= COMPOSANTS_MAX, COMPOSANTS_MAX + " composants au plus");
        for (JsonElement e : l) { JsonArray a = e.getAsJsonArray(); String id = a.get(0).getAsString(); var q = Catalogue.PIECES.get(id); exiger(q != null && q.mm() != null, "composant inconnu « " + id + " »"); float[] v = {a.get(1).getAsFloat(), a.get(2).getAsFloat()}; if (!loin) point(v, 0); int r = a.get(3).getAsInt(); exiger(r >= 0 && r < 360 && r % 90 == 0, "angle : 0, 90, 180 ou 270"); composants.add(new Compo(id, v[0], v[1], r, a.get(4).getAsInt() == 1)); }
        for (float[] v : nombres(o, "pastilles", 8, PASTILLES_MAX)) { point(v, 0); exiger(v[2] > 0 && v[2] <= 30 && v[3] > 0 && v[3] <= 30 && v[4] >= 0 && v[4] <= 2 && v[5] >= 0 && v[5] <= Math.min(v[2], v[3]) && v[4] == 2 == v[5] > 0, "pastille"); exiger(v[7] >= -1 && v[7] < composants.size(), "pastille d'un composant absent"); pastilles.add(new Pastille(v[0], v[1], v[2], v[3], (int) v[4], v[5], v[6] == 1, (int) v[7])); }
        // une plaque à trous : colonnes, rangées, et où est le premier trou
        for (float[] v : nombres(o, "grille", 4, 1)) for (int z = 0; z < v[1]; z++) for (int x = 0; x < v[0]; x++) { float[] q = {v[2] + x * PAS, v[3] + z * PAS}; point(q, 0); pastilles.add(new Pastille(q[0], q[1], 1.9f, 1.9f, 2, 1, true, -1)); }
        for (float[] v : nombres(o, "tenues", 2, 2048)) { int n = (int) v[0]; exiger(n >= 0 && n < pastilles.size() && v[1] >= 0 && v[1] < composants.size(), "patte sur rien"); Pastille q = pastilles.get(n); pastilles.set(n, new Pastille(q.x, q.z, q.l, q.p, q.face, q.trou, q.rond, (int) v[1])); }
        for (JsonElement e : Univers.liste(o, "etain")) etain.add(e.getAsInt()); for (float[] v : nombres(o, "plus", 7, 1024)) plus.add(Arrays.copyOf(v, 8));
        List<float[]> b = nombres(o, "contour", 2, 128); for (float[] v : b) point(v, 0); exiger(b.isEmpty() || b.size() >= 3, "contour"); contour = b.isEmpty() ? new float[][]{{0, 0}, {mm[0], 0}, {mm[0], mm[1]}, {0, mm[1]}} : b.toArray(float[][]::new);
    }
    private void point(float[] v, int i) { exiger(v[i] >= 0 && v[i] <= mm[0] && v[i + 1] >= 0 && v[i + 1] <= mm[1], "quelque chose dépasse de la plaque"); }
    private static List<float[]> nombres(JsonObject o, String k, int n, int max) {
        JsonArray l = Univers.liste(o, k); exiger(l.size() <= max, k + " : " + max + " au plus"); List<float[]> r = new ArrayList<>(l.size());
        for (JsonElement e : l) { JsonArray a = e.getAsJsonArray(); exiger(a.size() == n, k + " : " + n + " nombres"); float[] v = new float[n]; for (int i = 0; i < n; i++) { v[i] = a.get(i).getAsFloat(); exiger(Float.isFinite(v[i]), k + " : un nombre"); } r.add(v); } return r;
    }
    public static Circuit lire(JsonObject o) { try { return new Circuit(o); } catch (NullPointerException | NumberFormatException | UnsupportedOperationException | ClassCastException | IndexOutOfBoundsException e) { throw new IllegalStateException("circuit illisible", e); } }
    JsonObject json() { return json; }

    // --- les connaître ------------------------------------------------------------------------------------------------------------------------
    private static final Map<String, Circuit> ICI = new java.util.concurrent.ConcurrentHashMap<>();
    /** Chez un joueur : ceux que le serveur lui a décrits. */ public static volatile java.util.function.Function<String, Circuit> recus = k -> null;
    static void connaitre(String k, Circuit c) { ICI.put(k, c); }
    static void oublier() { ICI.clear(); }
    /** Le circuit de cette pièce, nue ou brasée ; null : ce n'en est pas une. */
    public static Circuit de(String k) { Circuit c = ICI.get(k); return c != null ? c : recus.apply(k); }
    public static boolean brasee(String k) { return k.endsWith(BRASEE) || k.contains(Ouvrage.LIBRE); }
    /** Une fois brasée, elle porte ce nom. */ static String finie(String k) { return k.contains(Ouvrage.LIBRE) ? k : k + BRASEE; }
    static String nue(String k) { return k.endsWith(BRASEE) ? k.substring(0, k.length() - BRASEE.length()) : k; }
    static boolean est(Univers.Def d) { return d.brut().has("pcb"); }

    // --- la pièce -----------------------------------------------------------------------------------------------------------------------------
    /** Le reste d'une pièce se déduit de son circuit : sa taille, sa plaque, et son nom une fois brasée. */
    static JsonObject piece(JsonObject brut) {
        JsonObject o = brut.deepCopy(); Circuit c = lire(o.getAsJsonObject("pcb")); boolean b = o.has("brasee"); int[] m = b ? c.montee().mm : new int[]{c.mm[0], 2, c.mm[1]}; JsonArray t = new JsonArray(), l = new JsonArray(); for (int v : m) t.add(v); o.add("mm", t); o.addProperty("puce", "non");
        List<float[]> vu = b ? c.montee().planche : c.planche(0, 0, 0); if (vu.isEmpty()) vu = List.of(c.montee().composants.get(0));
        for (float[] q : vu) { JsonArray a = new JsonArray(); for (int i = 0; i < 6; i++) a.add(Math.round(Math.clamp(q[i], 0, m[i % 3]) * 100) / 100f); a.add(String.format("#%06x", (int) q[6])); l.add(a); } o.add("boites", l); return o;
    }
    static JsonObject brasee(JsonObject nue) {
        JsonObject o = new JsonObject(); o.addProperty("nom", Univers.texte(nue, "nom", "Circuit") + ", brasé"); o.addProperty("etat", Univers.texte(nue, "etat", "idee")); o.addProperty("effet", Univers.texte(nue, "donne", "Brasé. Avec sa coque, il devient un bion.")); JsonArray e = new JsonArray(); e.add("electronique"); o.add("etiquettes", e); o.addProperty("brasee", true); o.add("pcb", nue.get("pcb")); return o;
    }
    /** La plaque en boîtes, à cet endroit : une seule si elle est rectangle, des tranches de 1 mm sinon. */
    private List<float[]> planche(float x, float y, float z) {
        List<float[]> l = new ArrayList<>(); if (sans) return l; int c = plans[0] || plans[1] ? melange(vernis, 0xFFFFFF, .06f) : vernis; if (contour.length == 4 && json.get("contour") == null) { l.add(new float[]{x, y, z, x + mm[0], y + EP, z + mm[1], c, 0}); return l; }
        float pas = Math.max(1, mm[1] / 120f); for (float k = 0; k < mm[1]; k += pas) { float[] s = bornes(Math.min(k + pas / 2, mm[1] - .01f)); if (s != null && s[1] - s[0] > .1f) l.add(new float[]{x + s[0], y, z + k, x + s[1], y + EP, z + Math.min(mm[1], k + pas), c, 0}); } return l;
    }
    /** De quel x à quel x va la plaque, à cette hauteur. */
    private float[] bornes(float z) { float a = 1e9f, b = -1e9f; for (int i = 0; i < contour.length; i++) { float[] p = contour[i], q = contour[(i + 1) % contour.length]; if (p[1] <= z == q[1] <= z) continue; float x = p[0] + (z - p[1]) / (q[1] - p[1]) * (q[0] - p[0]); a = Math.min(a, x); b = Math.max(b, x); } return a > b ? null : new float[]{a, b}; }

    /** Une fois les composants dessus : la taille du tout, où est la plaque dedans, et chaque boîte. */
    public static final class Montee { public final int[] mm = new int[3]; /** Le coin de la plaque, et son dessous. */ public float x, y, z; public final List<float[]> composants = new ArrayList<>(); List<float[]> planche; public List<float[]> planche() { return planche; } }
    private Montee montee;
    public Montee montee() {
        if (montee != null) return montee; Montee m = new Montee(); float bas = 0, haut = EP, x0 = 0, z0 = 0, x1 = mm[0], z1 = mm[1]; for (Pastille p : pastilles) if (p.trou > 0 && p.compo >= 0) { if (composants.get(p.compo).dos) haut = Math.max(haut, EP + 1); else bas = Math.max(bas, 1); }
        List<float[]> l = new ArrayList<>(), tout = new ArrayList<>(plus); for (Compo c : composants) tout.addAll(boites(c)); if (sans) { x0 = z0 = 1e9f; x1 = z1 = -1e9f; haut = 1; } for (float[] b : tout) { l.add(b); bas = Math.max(bas, -b[1]); haut = Math.max(haut, b[4]); x0 = Math.min(x0, b[0]); z0 = Math.min(z0, b[2]); x1 = Math.max(x1, b[3]); z1 = Math.max(z1, b[5]); }
        m.mm[0] = (int) Math.ceil(x1 - x0 - .01); m.mm[1] = (int) Math.ceil(bas + haut - .01); m.mm[2] = (int) Math.ceil(z1 - z0 - .01); m.x = (m.mm[0] - x1 - x0) / 2; m.y = bas; m.z = (m.mm[2] - z1 - z0) / 2;
        for (float[] b : l) { float[] d = b.clone(); for (int i = 0; i < 6; i++) d[i] += i % 3 == 0 ? m.x : i % 3 == 1 ? m.y : m.z; m.composants.add(d); } m.planche = planche(m.x, m.y, m.z); return montee = m;
    }
    /** Les boîtes d'un composant, la face de la plaque à y = 0 (dessous) et EP (dessus). */
    static List<float[]> boites(Compo c) {
        int[] m = c.piece().mm(); List<float[]> l = new ArrayList<>(), v = c.piece().vue().isEmpty() ? List.of(new float[]{0, 0, 0, m[0], m[1], m[2], 0x8F98B4, 0}) : c.piece().vue();
        for (float[] b : v) { float[] p = tourner(c.angle, b[0] - m[0] / 2f, b[2] - m[2] / 2f), q = tourner(c.angle, b[3] - m[0] / 2f, b[5] - m[2] / 2f); if (c.dos) { p[0] = -p[0]; q[0] = -q[0]; } l.add(new float[]{c.x + Math.min(p[0], q[0]), c.dos ? -b[4] : EP + b[1], c.z + Math.min(p[1], q[1]), c.x + Math.max(p[0], q[0]), c.dos ? -b[1] : EP + b[4], c.z + Math.max(p[1], q[1]), b[6], b[7]}); } return l;
    }
    /** Comme KiCad : vu du dessus, à l'envers des aiguilles d'une montre. */
    static float[] tourner(int a, float x, float z) { return switch (a) { case 90 -> new float[]{z, -x}; case 180 -> new float[]{-x, -z}; case 270 -> new float[]{-z, x}; default -> new float[]{x, z}; }; }

    private int[] reseaux;
    /** À quel cuivre tient chaque pastille : même numéro = même fil. */
    public synchronized int[] reseaux() { if (reseaux == null) reseaux = Trace.reseaux(this, aplats); return reseaux; }

    // --- la fraise ------------------------------------------------------------------------------------------------------------------------------
    private List<Pas> chemin; private float[] passage;
    /** Les pistes du dessus au plus près l'une de l'autre, puis les trous, puis le tour. Entre deux, la fraise lève et file quatre fois plus vite. */
    public synchronized List<Pas> chemin() {
        if (chemin != null) return chemin; List<Pas> l = new ArrayList<>(); passage = new float[pistes.size()]; Arrays.fill(passage, -1); float[] s = {0, 0, 0}; List<Integer> reste = new ArrayList<>(); for (int i = 0; i < pistes.size(); i++) if (pistes.get(i).face == 0) reste.add(i);
        while (!reste.isEmpty()) { int m = 0; boolean envers = false; double dm = 1e9; for (int i = 0; i < reste.size(); i++) { Piste p = pistes.get(reste.get(i)); double a = Math.hypot(p.x0 - s[0], p.z0 - s[1]), b = Math.hypot(p.x1 - s[0], p.z1 - s[1]); if (Math.min(a, b) < dm) { dm = Math.min(a, b); m = i; envers = b < a; } } int k = reste.remove(m); Piste p = pistes.get(k); passage[k] = aller(l, s, envers ? p.x1 : p.x0, envers ? p.z1 : p.z0, envers ? p.x0 : p.x1, envers ? p.z0 : p.z1); }
        List<float[]> t = new ArrayList<>(); for (Pastille p : pastilles) if (p.trou > 0) t.add(new float[]{p.x, p.z}); for (Via v : vias) t.add(new float[]{v.x, v.z}); finPistes = s[2];
        while (!t.isEmpty()) { int m = 0; for (int i = 1; i < t.size(); i++) if (Math.hypot(t.get(i)[0] - s[0], t.get(i)[1] - s[1]) < Math.hypot(t.get(m)[0] - s[0], t.get(m)[1] - s[1])) m = i; float[] p = t.remove(m); aller(l, s, p[0], p[1], p[0], p[1]); }
        finTrous = s[2]; for (int i = 0; i < contour.length; i++) { float[] a = contour[i], b = contour[(i + 1) % contour.length]; aller(l, s, a[0], a[1], b[0], b[1]); } return chemin = List.copyOf(l);
    }
    private float finPistes, finTrous;
    private static float aller(List<Pas> l, float[] s, float x0, float z0, float x1, float z1) { float d = (float) Math.hypot(x0 - s[0], z0 - s[1]); if (d > .05f) { l.add(new Pas(s[0], s[1], x0, z0, s[2], s[2] + d / 4, false)); s[2] += d / 4; } float o = s[2], n = Math.max(1.5f, (float) Math.hypot(x1 - x0, z1 - z0)); l.add(new Pas(x0, z0, x1, z1, o, o + n, true)); s[0] = x1; s[1] = z1; s[2] += n; return o; }
    public float longueur() { var l = chemin(); return l.get(l.size() - 1).fin; }
    /** Où est la fraise après tant de mm : x, z, et 1 si elle coupe. */
    public float[] ou(float s) { var l = chemin(); int a = 0, b = l.size() - 1; while (a < b) { int m = (a + b) / 2; if (l.get(m).fin < s) a = m + 1; else b = m; } Pas p = l.get(a); float f = Math.clamp((s - p.debut) / Math.max(1e-3f, p.fin - p.debut), 0, 1); return new float[]{p.x0 + (p.x1 - p.x0) * f, p.z0 + (p.z1 - p.z0) * f, p.coupe ? 1 : 0, p.x0, p.z0}; }
    /** Le bord de la plaque commence à être coupé là. */ public float debutTour() { chemin(); return finTrous; }

    // --- le dessin ------------------------------------------------------------------------------------------------------------------------------
    private final Map<Integer, List<Plaque>> dessins = new java.util.concurrent.ConcurrentHashMap<>();
    /** Ce qu'on voit sur les deux faces. brasee : l'étain sur les pastilles. fin : aussi les creux autour des pistes et les trous de chaque via. */
    public List<Plaque> dessin(boolean brasee, boolean fin) { return dessins.computeIfAbsent((brasee ? 1 : 0) + (fin ? 2 : 0), k -> { List<Plaque> l = new ArrayList<>(); for (int f = 0; f < 2; f++) dessiner(l, f, brasee, fin); return List.copyOf(l); }); }
    private static final int OR = 0xE2B450, ETAIN = 0xDFE6F2, FOND = 0x0B0C10;
    private void dessiner(List<Plaque> l, int f, boolean brasee, boolean fin) {
        chemin(); int base = plans[0] || plans[1] ? melange(vernis, 0xFFFFFF, .06f) : vernis, clair = melange(vernis, 0xFFE9B0, .24f), creux = melange(vernis, 0, .5f);
        if (plans[f] && fin) for (int i = 0; i < pistes.size(); i++) { Piste p = pistes.get(i); if (p.face == f) l.add(new Plaque(bande(p, p.l + .5f, f), f, .05f, creux, CREUX, passage[i])); }
        for (float[] a : aplats) if (a[4] == f) l.add(new Plaque(sens(new float[]{a[0], a[1], a[0], a[3], a[2], a[3], a[2], a[1]}, f), f, .1f, clair, CUIVRE, finPistes));
        for (int i = 0; i < pistes.size(); i++) { Piste p = pistes.get(i); if (p.face == f) l.add(new Plaque(bande(p, p.l, f), f, .15f, clair, CUIVRE, passage[i] < 0 ? finPistes : passage[i])); }
        boolean peu = pastilles.size() > 150;
        for (int n = 0; n < pastilles.size(); n++) { Pastille p = pastilles.get(n);
            if (p.face != 2 && p.face != f) continue; boolean pris = libre == null ? brasee && p.compo >= 0 : etain.contains(n); int c = pris ? ETAIN : OR; if (peu) { l.add(new Plaque(rect(p.x, p.z, p.l * .45f, p.p * .45f, f), f, .25f, c, PASTILLE, finPistes)); if (p.trou > 0 && !pris) l.add(new Plaque(rect(p.x, p.z, p.trou * .45f, p.trou * .45f, f), f, .35f, FOND, TROU, finPistes)); continue; } if (p.rond) disque(l, p.x, p.z, p.l / 2, f, .25f, c, PASTILLE, finPistes); else l.add(new Plaque(rect(p.x, p.z, p.l / 2, p.p / 2, f), f, .25f, c, PASTILLE, finPistes)); if (p.trou > 0 && !pris) disque(l, p.x, p.z, p.trou / 2, f, .35f, FOND, TROU, trou(p.x, p.z));
        }
        for (Via v : vias) {
            boolean nu = v.d == v.trou; if (!nu) { if (fin) disque(l, v.x, v.z, v.d / 2, f, .25f, clair, PASTILLE, finPistes); else l.add(new Plaque(rect(v.x, v.z, v.d * .44f, v.d * .44f, f), f, .25f, clair, PASTILLE, finPistes)); }
            if (nu || fin) disque(l, v.x, v.z, v.trou / 2, f, .35f, FOND, TROU, trou(v.x, v.z));
        }
    }
    private List<Plaque> taille;
    /** Ce que la fraise laisse derrière elle sur le dessus, quand elle passe : le creux autour, puis le cuivre qui reste. */
    public synchronized List<Plaque> taille() {
        if (taille != null) return taille; chemin(); List<Plaque> l = new ArrayList<>(); int nu = 0xD68E4E, clair = 0xF0B068, fibre = 0xB9A878;
        for (int i = 0; i < pistes.size(); i++) { Piste p = pistes.get(i); if (p.face == 0) l.add(new Plaque(bande(p, p.l + .7f, 0), 0, .45f, fibre, CREUX, passage[i])); }
        for (Pastille p : pastilles) if (p.face != 1) l.add(new Plaque(rect(p.x, p.z, p.l / 2 + .3f, p.p / 2 + .3f, 0), 0, .45f, fibre, CREUX, finPistes * p.z / mm[1]));
        for (int i = 0; i < pistes.size(); i++) { Piste p = pistes.get(i); if (p.face == 0) l.add(new Plaque(bande(p, p.l, 0), 0, .55f, nu, CUIVRE, passage[i])); }
        for (Pastille p : pastilles) if (p.face != 1) { if (p.rond) disque(l, p.x, p.z, p.l / 2, 0, .6f, clair, PASTILLE, finPistes * p.z / mm[1]); else l.add(new Plaque(rect(p.x, p.z, p.l / 2, p.p / 2, 0), 0, .6f, clair, PASTILLE, finPistes * p.z / mm[1])); }
        for (Pastille p : pastilles) if (p.trou > 0) disque(l, p.x, p.z, p.trou / 2, 0, .7f, FOND, TROU, trou(p.x, p.z)); for (Via v : vias) disque(l, v.x, v.z, v.trou / 2, 0, .7f, FOND, TROU, trou(v.x, v.z)); return taille = List.copyOf(l);
    }
    private float trou(float x, float z) { for (Pas p : chemin) if (p.debut >= finPistes && p.coupe && p.x0 == x && p.z0 == z && p.x1 == x && p.z1 == z) return p.debut; return finTrous; }
    /** Vu de sa face, toujours dans le même sens : le jeu ne dessine qu'un côté. */
    private static float[] sens(float[] c, int f) { float a = 0; for (int i = 0; i < 4; i++) a += c[2 * i] * c[(2 * i + 3) % 8] - c[(2 * i + 2) % 8] * c[2 * i + 1]; if (a < 0 == (f == 0)) return c; return new float[]{c[6], c[7], c[4], c[5], c[2], c[3], c[0], c[1]}; }
    private static float[] rect(float x, float z, float a, float b, int f) { return sens(new float[]{x - a, z - b, x - a, z + b, x + a, z + b, x + a, z - b}, f); }
    private float[] bande(Piste p, float l, int f) {
        float d = p.longueur(), ux = d < 1e-3 ? 1 : (p.x1 - p.x0) / d, uz = d < 1e-3 ? 0 : (p.z1 - p.z0) / d, e = l / 2 * .8f, vx = -uz * l / 2, vz = ux * l / 2; float[] c = {p.x0 - ux * e + vx, p.z0 - uz * e + vz, p.x0 - ux * e - vx, p.z0 - uz * e - vz, p.x1 + ux * e - vx, p.z1 + uz * e - vz, p.x1 + ux * e + vx, p.z1 + uz * e + vz}; for (int i = 0; i < 8; i++) c[i] = Math.clamp(c[i], 0, mm[i % 2]); return sens(c, f);
    }
    /** Un octogone, en trois bandes. */
    private static void disque(List<Plaque> l, float x, float z, float r, int f, float h, int c, int sorte, float fait) {
        float a = r * .414f; l.add(new Plaque(rect(x, z, r, a, f), f, h, c, sorte, fait)); for (int s = -1; s <= 1; s += 2) l.add(new Plaque(sens(new float[]{x - r, z + s * a, x - a, z + s * r, x + a, z + s * r, x + r, z + s * a}, f), f, h, c, sorte, fait));
    }
    static int melange(int a, int b, float f) { int r = 0; for (int s = 0; s < 24; s += 8) r |= Math.round((a >> s & 255) * (1 - f) + (b >> s & 255) * f) << s; return r; }
}
