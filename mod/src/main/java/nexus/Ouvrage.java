package nexus;

import com.google.gson.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.*;

/**
 * Un circuit câblé à la main sur le tapis : une carte (ou aucune), des composants où l'on veut, des fils, des points d'étain. Rien n'y est interdit, sauf l'impossible :
 * deux choses au même endroit, une patte sans trou. Ce qu'il fait vient de ce cuivre-là (Mesure), jamais d'une recette.
 * Tout est en mm. Un composant « sur » la carte est dans le repère de la carte (elle l'emmène quand on la tourne ou la retourne) ; les autres, dans celui du tapis.
 */
public final class Ouvrage {
    public static final String LIBRE = ":libre-"; public static final int COMPOSANTS_MAX = 48, FILS_MAX = 160, SOUDES_MAX = 900, PONTS_MAX = 200, OCTETS_MAX = 24 << 10, TEXTE_MAX = 40 << 10, COTE_MAX = 256;
    public static final int TROUS = 0, CUIVRE = 1, PCB = 2;
    /** Un lieu à souder : une pastille de la carte (son numéro) ; la patte d'un composant qui n'est sur aucune pastille ; un point de la plaque de cuivre. */
    public static final int PATTE = 10_000, NU = 100_000;
    /** Les plaques à trous qu'on achète : colonnes, rangées. */ public static final Map<String, int[]> PLAQUES = Map.of("plaque_30x70", new int[]{10, 24}, "plaque_50x70", new int[]{18, 24}, "plaque_70x90", new int[]{26, 31});
    /** Ce qui relie sans rien faire : ça ne compte pas dans une recette. */ static final Set<String> PASSIFS = Set.of("resistance", "condo", "diode", "transistor", "barrette", "potentiometre");
    public static final int[] RESISTANCES = {100, 220, 330, 1000, 2200, 4700, 10_000, 47_000, 100_000}, FILS = {0xE25C3E, 0x2A2E3C, 0xF0C850, 0x46BE78, 0x3C6AE0, 0xE8ECF8, 0xE664F0, 0xE07A2C};

    /** objet : ce qu'on rend quand on démonte. l, p : colonnes et rangées (plaque à trous) ou mm. x, z : son milieu sur le tapis. rot : quarts de tour. */
    public record Carte(int genre, String objet, int l, int p, JsonObject pcb, float x, float z, int rot, boolean dos) {}
    /** v : la valeur d'une résistance en ohms, ou la position d'un potentiomètre, de 0 à 100. */
    public record Compo(String id, float x, float z, int angle, boolean dos, boolean sur, int v) { Circuit.Compo nu() { return new Circuit.Compo(id, x, z, angle, dos); } }
    public record Fil(int a, int b, int couleur, int face) {}

    public String nom = "Mon circuit"; public Carte carte; public final List<Compo> composants = new ArrayList<>(); public final List<Fil> fils = new ArrayList<>(); public final TreeSet<Integer> soudes = new TreeSet<>(); /** Deux pastilles voisines, la plus petite d'abord. */ public final List<int[]> ponts = new ArrayList<>();
    private Circuit socle; private int[][] places; /** Le tapis où il est, en mm. */ public int[] tapis = {COTE_MAX, COTE_MAX};

    // --- lire et écrire ---------------------------------------------------------------------------------------------------------------------
    private static void exiger(boolean b, String m) { if (!b) throw new IllegalStateException(m); }
    public JsonObject json() {
        JsonObject o = new JsonObject(); o.addProperty("ouvrage", 1); o.addProperty("nom", Plan.propre(nom, 32));
        if (carte != null) { JsonObject c = new JsonObject(); c.addProperty("genre", carte.genre); c.addProperty("objet", carte.objet); c.add("taille", Trace.liste(carte.l, carte.p)); c.add("ou", Trace.liste(carte.x, carte.z, carte.rot, carte.dos ? 1 : 0)); if (carte.pcb != null) c.add("pcb", carte.pcb); o.add("carte", c); }
        JsonArray c = new JsonArray(), f = new JsonArray(), s = new JsonArray(), p = new JsonArray(); for (Compo x : composants) c.add(Trace.liste(x.id, x.x, x.z, x.angle, x.dos ? 1 : 0, x.sur ? 1 : 0, x.v)); for (Fil x : fils) { JsonArray a = new JsonArray(); a.add(x.a); a.add(x.b); a.add(x.couleur); a.add(x.face); f.add(a); }
        soudes.forEach(s::add); for (int[] x : ponts) { p.add(x[0]); p.add(x[1]); } o.add("composants", c); o.add("fils", f); o.add("soudes", s); o.add("ponts", p); return o;
    }
    private static float f(JsonArray a, int i) { float v = a.get(i).getAsFloat(); exiger(Float.isFinite(v) && Math.abs(v) <= 512, "circuit illisible"); return v; }
    /** Rien n'est cru : tout est relu, et tout doit tenir. */
    public static Ouvrage lire(JsonObject o) {
        try {
            exiger(o.get("ouvrage").getAsInt() == 1, "ce mod lit les circuits libres version 1"); Ouvrage w = new Ouvrage(); w.nom = Plan.propre(Univers.texte(o, "nom", ""), 32); if (w.nom.isBlank()) w.nom = "Mon circuit";
            if (o.has("carte")) { JsonObject c = o.getAsJsonObject("carte"); JsonArray t = c.getAsJsonArray("taille"), u = c.getAsJsonArray("ou"); int g = c.get("genre").getAsInt(), l = t.get(0).getAsInt(), p = t.get(1).getAsInt(), r = u.get(2).getAsInt(); String k = c.get("objet").getAsString(); exiger(g >= TROUS && g <= PCB && r >= 0 && r < 4 && k.length() <= 128, "carte");
                if (g == TROUS) { int[] m = PLAQUES.get(k); exiger(m != null && l >= 2 && p >= 2 && l <= m[0] && p <= m[1], "plaque"); } else exiger(l >= 5 && p >= 5 && l <= COTE_MAX && p <= COTE_MAX, "carte"); w.carte = new Carte(g, k, l, p, g == PCB ? c.getAsJsonObject("pcb") : null, f(u, 0), f(u, 1), r, u.get(3).getAsInt() == 1); w.socle(); }
            JsonArray c = Univers.liste(o, "composants"), f = Univers.liste(o, "fils"), s = Univers.liste(o, "soudes"), p = Univers.liste(o, "ponts"); exiger(c.size() <= COMPOSANTS_MAX, COMPOSANTS_MAX + " composants au plus"); exiger(f.size() <= FILS_MAX, FILS_MAX + " fils au plus"); exiger(s.size() <= SOUDES_MAX && p.size() <= 2 * PONTS_MAX && p.size() % 2 == 0, "trop de soudures");
            for (JsonElement e : c) { JsonArray a = e.getAsJsonArray(); String id = a.get(0).getAsString(); int r = a.get(3).getAsInt(); exiger(Trace.EMPREINTES.containsKey(id) && Catalogue.PIECES.containsKey(id), "composant inconnu « " + id + " »"); exiger(r >= 0 && r < 360 && r % 90 == 0, "angle"); Compo x = new Compo(id, f(a, 1), f(a, 2), r, a.get(4).getAsInt() == 1, a.get(5).getAsInt() == 1, valeur(id, a.get(6).getAsInt())); String non = w.refus(x, -1); exiger(non == null, "" + non); w.composants.add(x); w.places = null; }
            for (JsonElement e : f) { JsonArray a = e.getAsJsonArray(); Fil x = new Fil(a.get(0).getAsInt(), a.get(1).getAsInt(), a.get(2).getAsInt() & 0xFFFFFF, a.get(3).getAsInt() & 1); exiger(w.existe(x.a) && w.existe(x.b) && x.a != x.b, "un fil va vers rien"); w.fils.add(x); }
            for (JsonElement e : s) { exiger(w.existe(e.getAsInt()), "une soudure sur rien"); w.soudes.add(e.getAsInt()); } for (int i = 0; i < p.size(); i += 2) { int a = p.get(i).getAsInt(), b = p.get(i + 1).getAsInt(); exiger(w.voisins(a, b), "un pont trop long"); w.ponts.add(new int[]{Math.min(a, b), Math.max(a, b)}); } return w;
        } catch (NullPointerException | NumberFormatException | UnsupportedOperationException | ClassCastException | IndexOutOfBoundsException e) { throw new IllegalStateException("circuit illisible", e); }
    }
    static int valeur(String id, int v) { return id.equals("resistance") ? Math.clamp(v, 1, 10_000_000) : id.equals("potentiometre") ? Math.clamp(v, 0, 100) : 0; }
    private static final Map<String, Ouvrage> LUS = Collections.synchronizedMap(new LinkedHashMap<>(16, .75f, true) { @Override protected boolean removeEldestEntry(Map.Entry<String, Ouvrage> e) { return size() > 32; } });
    /** Le même objet pour le même texte : ne pas le modifier (voir copie). null : illisible. */
    public static Ouvrage deTexte(String s) { Ouvrage w = LUS.get(s); if (w == null) try { w = lire(JsonParser.parseString(s).getAsJsonObject()); LUS.put(s, w); } catch (RuntimeException e) { return null; } return w; }
    public Ouvrage copie() { Ouvrage w = new Ouvrage(); w.nom = nom; w.carte = carte; w.composants.addAll(composants); w.fils.addAll(fils); w.soudes.addAll(soudes); for (int[] p : ponts) w.ponts.add(p.clone()); w.socle = socle; w.tapis = tapis; return w; }
    public byte[] emballer() { var s = new ByteArrayOutputStream(); var d = new Deflater(9); try (var z = new DeflaterOutputStream(s, d)) { z.write(json().toString().getBytes(StandardCharsets.UTF_8)); } catch (IOException e) { throw new UncheckedIOException(e); } finally { d.end(); } return s.toByteArray(); }
    /** null : illisible ou trop gros. */
    public static Ouvrage deballer(byte[] b) { if (b.length == 0 || b.length > OCTETS_MAX) return null; try (var z = new InflaterInputStream(new ByteArrayInputStream(b))) { byte[] j = z.readNBytes(TEXTE_MAX + 1); return j.length > TEXTE_MAX ? null : lire(JsonParser.parseString(new String(j, StandardCharsets.UTF_8)).getAsJsonObject()); } catch (IOException | RuntimeException | StackOverflowError e) { return null; } }
    public boolean vide() { return carte == null && composants.isEmpty() && fils.isEmpty(); }

    // --- la carte et ses pastilles -------------------------------------------------------------------------------------------------------------
    /** La carte seule, comme n'importe quel circuit ; null : pas de carte. */
    public Circuit socle() {
        if (carte == null) return null; if (socle != null) return socle; if (carte.pcb != null) return socle = Circuit.lire(carte.pcb); JsonObject o = new JsonObject();
        if (carte.genre == CUIVRE) { o.add("mm", Trace.liste(carte.l, carte.p)); o.addProperty("vernis", "#d68e4e"); } else grille(o); return socle = Circuit.lire(o);
    }
    /** Entière, elle a ses vraies cotes et ses quatre trous de vis ; coupée, 2 mm de bord autour des trous. */
    private void grille(JsonObject o) { int[] m = PLAQUES.get(carte.objet); String[] t = carte.objet.substring(7).split("x"); boolean a = carte.l == m[0], b = carte.p == m[1]; int L = a ? Integer.parseInt(t[0]) : Math.round((carte.l - 1) * Circuit.PAS + 5), P = b ? Integer.parseInt(t[1]) : Math.round((carte.p - 1) * Circuit.PAS + 5); o.add("mm", Trace.liste(L, P)); o.addProperty("vernis", "#1f6b4a"); JsonArray g = new JsonArray(); g.add(Trace.liste((float) carte.l, (float) carte.p, (L - (carte.l - 1) * Circuit.PAS) / 2, (P - (carte.p - 1) * Circuit.PAS) / 2)); o.add("grille", g); if (a && b) { JsonArray v = new JsonArray(); for (int i = 0; i < 4; i++) v.add(Trace.liste(i % 2 == 0 ? 2.2f : L - 2.2f, i < 2 ? 2.2f : P - 2.2f, 2.2f)); o.add("trous", v); } }
    public int pastilles() { return carte == null ? 0 : socle().pastilles.size(); }
    void changerCarte(Carte c) { boolean autre = c == null || carte == null || c.genre != carte.genre || c.l != carte.l || c.p != carte.p || c.pcb != carte.pcb; carte = c; if (autre) socle = null; places = null; }

    // --- où tombent les pattes -----------------------------------------------------------------------------------------------------------------
    private static final float SOUPLE = 2.3f;
    /** Pour chaque patte de ce composant posé sur la carte, sa pastille ; null : une patte ne tombe sur rien. sauf : lui-même, s'il est déjà posé. */
    private int[] trouver(Circuit.Compo c, int sauf) {
        var P = socle().pastilles; var l = Trace.pattes(c, 0); int[] r = new int[l.size()]; Arrays.fill(r, -1); Set<Integer> pris = new HashSet<>(); for (int i = 0; i < composants.size(); i++) if (i != sauf && composants.get(i).sur) for (int n : places()[i]) pris.add(n);
        // la patte la mieux placée d'abord : une patte souple ne vole pas le trou d'une autre
        for (int fait = 0; fait < r.length; fait++) { double m = SOUPLE; int a = -1, b = -1; for (int i = 0; i < r.length; i++) if (r[i] < 0) { var p = l.get(i); for (int n = 0; n < P.size(); n++) { var q = P.get(n); double d = Math.max(Math.abs(q.x() - p.x()), Math.abs(q.z() - p.z())); if (d >= m || pris.contains(n) || (p.trou() > 0 ? q.trou() == 0 : q.face() != 2 && q.face() != (c.dos() ? 1 : 0))) continue; d = Math.hypot(q.x() - p.x(), q.z() - p.z()); if (d < m) { m = d; a = i; b = n; } } } if (a < 0) return null; r[a] = b; pris.add(b); } return r;
    }
    /** La pastille de chaque patte de chaque composant ; -1 : elle est en l'air, ou posée sur le cuivre. */
    public int[][] places() {
        if (places != null) return places; int[][] t = new int[composants.size()][]; for (int i = 0; i < t.length; i++) { t[i] = new int[Trace.EMPREINTES.get(composants.get(i).id).size()]; Arrays.fill(t[i], -1); } places = t;
        if (carte != null && carte.genre != CUIVRE) for (int i = 0; i < t.length; i++) if (composants.get(i).sur) { int[] r = trouver(composants.get(i).nu(), i); if (r != null) t[i] = r; } return t;
    }
    /** Là où se soude cette patte. */
    public int lieu(int compo, int patte) { int n = places()[compo][patte]; return n >= 0 ? n : PATTE + compo * 64 + patte; }
    /** Aimante ce composant près de là : dans les trous les plus proches si la carte est dessous, sinon à plat sur le tapis. null : ça ne va pas. */
    public Compo caler(String id, float mx, float mz, int angle, boolean dos, int v, int sauf) {
        float[] l = carte == null ? null : versCarte(mx, mz); Circuit s = socle(); if (l != null && l[0] > -2 && l[1] > -2 && l[0] < s.mm[0] + 2 && l[1] < s.mm[1] + 2) {
            boolean d = dos != carte.dos; int a = Math.floorMod(angle + (carte.dos ? carte.rot : -carte.rot) * 90, 360); if (carte.genre == CUIVRE) { if (carte.dos) return null; Compo c = new Compo(id, n(Math.round(l[0] / 1.27f) * 1.27f), n(Math.round(l[1] / 1.27f) * 1.27f), a, dos, true, v); return refus(c, sauf) == null ? c : null; }
            Circuit.Compo base = new Circuit.Compo(id, l[0], l[1], a, d); Compo mieux = null; double m = 1e9; Set<Long> vus = new HashSet<>(); var P = s.pastilles; var E = Trace.pattes(base, 0);
            // on essaie de mettre chaque patte sur chaque pastille proche, et on garde ce qui tombe le plus juste
            for (int k = 0; k < Math.min(4, E.size()); k++) for (var q : P) { float dx = q.x() - E.get(k).x(), dz = q.z() - E.get(k).z(); if (Math.abs(dx) > 2.6f || Math.abs(dz) > 2.6f || !vus.add((long) Math.round(dx * 20) << 32 ^ Math.round(dz * 20) & 0xFFFFFFFFL)) continue;
                Compo c = new Compo(id, n(l[0] + dx), n(l[1] + dz), a, d, true, v); if (cogne(c, sauf)) continue; int[] r = trouver(c.nu(), sauf); if (r == null) continue; double e = Math.hypot(dx, dz) * .4; var pa = Trace.pattes(c.nu(), 0); for (int i = 0; i < r.length; i++) e += Math.hypot(P.get(r[i]).x() - pa.get(i).x(), P.get(r[i]).z() - pa.get(i).z()); if (e < m) { m = e; mieux = c; } }
            return mieux;
        }
        Compo c = new Compo(id, n(Math.round(mx / 1.27f) * 1.27f), n(Math.round(mz / 1.27f) * 1.27f), angle, false, false, v); return refus(c, sauf) == null ? c : null;
    }
    private boolean dehors(float[] b) { return b[0] < 0 || b[1] < 0 || b[2] > tapis[0] || b[3] > tapis[1]; }
    static float n(float v) { return Math.round(v * 100) / 100f; }
    /** Pourquoi ce composant ne peut pas être là ; null : il peut. */
    String refus(Compo c, int sauf) {
        if (c.sur && carte == null) return "Il n'y a pas de carte"; float[] b = Trace.corps(c.nu()); if (cogne(c, sauf)) return "Il y a déjà un composant là";
        if (!c.sur) { if (c.dos) return "Sur le tapis, à l'endroit"; if (dehors(b)) return "Hors du tapis"; if (carte != null) { float[] k = bords(); if (b[0] < k[2] - .1f && k[0] < b[2] - .1f && b[1] < k[3] - .1f && k[1] < b[3] - .1f) return "Il touche la carte"; } return null; }
        if (carte.genre == CUIVRE) { Circuit s = socle(); return b[0] < 0 || b[1] < 0 || b[2] > s.mm[0] || b[3] > s.mm[1] ? "Il dépasse de la plaque" : null; } return trouver(c.nu(), sauf) == null ? "Ses pattes ne tombent pas sur des trous" : null;
    }
    private boolean cogne(Compo c, int sauf) { float[] a = Trace.corps(c.nu()); for (int i = 0; i < composants.size(); i++) { Compo o = composants.get(i); if (i == sauf || o.sur != c.sur || o.dos != c.dos) continue; float[] b = Trace.corps(o.nu()); if (a[0] < b[2] - .3f && b[0] < a[2] - .3f && a[1] < b[3] - .3f && b[1] < a[3] - .3f) return true; } return false; }

    // --- du repère de la carte à celui du tapis ----------------------------------------------------------------------------------------------------
    /** Le rectangle que prend la carte sur le tapis. */
    public float[] bords() { Circuit s = socle(); boolean q = carte.rot % 2 != 0; float a = s.mm[q ? 1 : 0] / 2f, b = s.mm[q ? 0 : 1] / 2f; return new float[]{carte.x - a, carte.z - b, carte.x + a, carte.z + b}; }
    /** Combien la carte est soulevée par ce qui dépasse dessous. */
    public float pose() { float h = 0; if (carte == null) return 0; for (int i = 0; i < composants.size(); i++) { Compo c = composants.get(i); if (!c.sur) continue; if (carte.genre == CUIVRE) { if (carte.dos) h = Math.max(h, haut(c)); } else if (c.dos != carte.dos) { for (float[] b : Circuit.boites(c.nu())) h = Math.max(h, c.dos ? -b[1] : b[4] - Circuit.EP); } else if (Trace.EMPREINTES.get(c.id).get(0).trou() > 0) h = Math.max(h, 1.2f); } return h; }
    /** (x, z) sur la carte, y au-dessus de son dessous → sur le tapis. */
    public float[] versTapis(float x, float y, float z) { return versTapis(x, y, z, pose()); }
    private float[] versTapis(float x, float y, float z, float h) { Circuit s = socle(); float[] p = tourner(carte.rot, x - s.mm[0] / 2f, z - s.mm[1] / 2f); return new float[]{carte.x + p[0], h + (carte.dos ? Circuit.EP - y : y), carte.z + (carte.dos ? -p[1] : p[1])}; }
    public float[] versCarte(float x, float z) { Circuit s = socle(); float[] p = tourner(4 - carte.rot, x - carte.x, carte.dos ? carte.z - z : z - carte.z); return new float[]{p[0] + s.mm[0] / 2f, p[1] + s.mm[1] / 2f}; }
    /** Des quarts de tour vus du dessus, comme Circuit.tourner. */
    static float[] tourner(int r, float x, float z) { return Circuit.tourner(Math.floorMod(r, 4) * 90, x, z); }
    /** Une boîte de la carte, à sa place sur le tapis. */
    private float[] boite(float[] b, float h) { float[] p = versTapis(b[0], b[1], b[2], h), q = versTapis(b[3], b[4], b[5], h), o = b.clone(); for (int i = 0; i < 3; i++) { o[i] = Math.min(p[i], q[i]); o[i + 3] = Math.max(p[i], q[i]); } return o; }
    /** Où est ce lieu sur le tapis ; dessus : vu d'en haut (les pastilles) ou à la hauteur où un fil y arrive. */
    public float[] point(int lieu) {
        if (lieu >= NU) return versTapis((lieu - NU) / 1000 * 1.27f, Circuit.EP, (lieu - NU) % 1000 * 1.27f); if (lieu < PATTE) { var p = socle().pastilles.get(lieu); return versTapis(p.x(), carte.dos ? 0 : Circuit.EP, p.z()); }
        int i = (lieu - PATTE) / 64; Compo c = composants.get(i); var p = Trace.pattes(c.nu(), i).get((lieu - PATTE) % 64); return c.sur ? versTapis(p.x(), c.dos ? Circuit.EP + haut(c) : Circuit.EP + .6f, p.z()) : enLair(c)[(lieu - PATTE) % 64].clone();
    }
    private static final Map<Compo, float[][]> AIR = new java.util.concurrent.ConcurrentHashMap<>();
    /** Sans carte, là où un fil prend chaque patte : dessus si le module est mince, sinon au bord du corps le plus proche. */
    private static float[][] enLair(Compo c) {
        if (AIR.size() > 2000) AIR.clear(); return AIR.computeIfAbsent(c, k -> { var l = Trace.pattes(k.nu(), 0); float[][] o = new float[l.size()][]; for (int i = 0; i < o.length; i++) { float x = l.get(i).x(), z = l.get(i).z(), y = 0; float[] m = null; for (float[] b : Circuit.boites(k.nu())) if (x > b[0] && x < b[3] && z > b[2] && z < b[5]) { y = Math.max(y, b[4] - Circuit.EP); if (m == null) m = b.clone(); else { m[0] = Math.min(m[0], b[0]); m[2] = Math.min(m[2], b[2]); m[3] = Math.max(m[3], b[3]); m[5] = Math.max(m[5], b[5]); } }
            if (m == null) y = 1; else if (y > 3.5f) { float g = x - m[0], r = m[3] - x, h = m[5] - z, f = z - m[2], n = Math.min(Math.min(g, r), Math.min(h, f)); y = 1; if (n == h) z = m[5] + .8f; else if (n == r) x = m[3] + .8f; else if (n == g) x = m[0] - .8f; else z = m[2] - .8f; } o[i] = new float[]{x, y, z}; } return o; });
    }
    private static float haut(Compo c) { return Catalogue.PIECES.get(c.id).mm()[1]; }
    public boolean existe(int lieu) {
        if (lieu < 0) return false; if (lieu < PATTE) return lieu < pastilles(); if (lieu >= NU) { if (carte == null || carte.genre != CUIVRE) return false; float x = (lieu - NU) / 1000 * 1.27f, z = (lieu - NU) % 1000 * 1.27f; return x <= socle().mm[0] && z <= socle().mm[1]; }
        int i = (lieu - PATTE) / 64, k = (lieu - PATTE) % 64; return i < composants.size() && k < places()[i].length && places()[i][k] < 0;
    }
    /** Deux pastilles assez proches pour qu'une goutte d'étain les relie. */
    public boolean voisins(int a, int b) { if (a == b || Math.min(a, b) < 0 || Math.max(a, b) >= pastilles()) return false; var p = socle().pastilles.get(a); var q = socle().pastilles.get(b); return Math.max(Math.abs(p.x() - q.x()) - (p.l() + q.l()) / 2, Math.abs(p.z() - q.z()) - (p.p() + q.p()) / 2) <= 1.2f && Math.min(Math.abs(p.x() - q.x()), Math.abs(p.z() - q.z())) < 1; }
    boolean ponte(int a, int b) { for (int[] p : ponts) if (p[0] == Math.min(a, b) && p[1] == Math.max(a, b)) return true; return false; }
    /** De quel côté on soude là : une patte qui traverse, de l'autre côté de son composant ; à plat, du même. 1 dessus, 2 dessous, 3 les deux. */
    public int cotes(int lieu) {
        if (lieu >= PATTE) return 3; int f = socle().pastilles.get(lieu).face(), r = f == 2 ? 3 : 1 << f; for (int i = 0; i < composants.size(); i++) for (int k = 0; k < places()[i].length; k++) if (places()[i][k] == lieu) { Compo c = composants.get(i); boolean dessous = c.dos != Trace.EMPREINTES.get(c.id).get(k).trou() > 0; return dessous ? 2 : 1; } return r;
    }
    /** Le voit-on, la carte posée comme elle est ? */
    public boolean atteint(int lieu) { return lieu >= PATTE || (cotes(lieu) & (carte.dos ? 2 : 1)) != 0; }
    /** Il y a quelque chose à tenir là : une patte ou un bout de fil. */
    public boolean porte(int lieu) { if (lieu >= PATTE && lieu < NU) return true; for (Fil f : fils) if (f.a == lieu || f.b == lieu) return true; for (int[] l : places()) for (int n : l) if (n == lieu) return true; return false; }
    boolean tenu(int compo) { for (int k = 0; k < places()[compo].length; k++) if (soudes.contains(lieu(compo, k))) return true; return false; }
    boolean tenu(Fil f) { return soudes.contains(f.a) || soudes.contains(f.b); }

    // --- les gestes. Chacun rend pourquoi non, ou null -----------------------------------------------------------------------------------------------
    /** Une patte qui était en l'air est peut-être tombée dans un trou, ou l'inverse : les fils la suivent. */
    private void suivre(int compo, int[] avant) { int[] ici = new int[avant.length]; for (int k = 0; k < ici.length; k++) ici[k] = lieu(compo, k); fils.replaceAll(f -> new Fil(suivi(f.a, avant, ici), suivi(f.b, avant, ici), f.couleur, f.face)); fils.removeIf(f -> f.a == f.b); }
    private static int suivi(int l, int[] a, int[] b) { if (l >= PATTE) for (int k = 0; k < a.length; k++) if (a[k] == l) return b[k]; return l; }
    private int[] lieux(int compo) { int[] l = new int[places()[compo].length]; for (int k = 0; k < l.length; k++) l[k] = lieu(compo, k); return l; }
    String ajouter(Compo c) { if (composants.size() >= COMPOSANTS_MAX) return COMPOSANTS_MAX + " composants au plus"; String non = refus(c, -1); if (non != null) return non; composants.add(c); places = null; return null; }
    String deplacer(int i, Compo c) { if (tenu(i)) return "Il est soudé : dessoude-le d'abord"; String non = refus(c, i); if (non != null) return non; int[] a = lieux(i); composants.set(i, c); places = null; suivre(i, a); return null; }
    /** Il quitte le tapis ; ses fils en l'air tombent avec lui. Rend combien de fils reviennent, ou -1 : il est soudé. */
    int retirer(int i) {
        if (tenu(i)) return -1; int bas = PATTE + i * 64, n = fils.size(); fils.removeIf(f -> f.a >= bas && f.a < bas + 64 || f.b >= bas && f.b < bas + 64); n -= fils.size(); java.util.function.IntUnaryOperator d = l -> l >= bas + 64 && l < NU ? l - 64 : l; fils.replaceAll(f -> new Fil(d.applyAsInt(f.a), d.applyAsInt(f.b), f.couleur, f.face));
        List<Integer> s = new ArrayList<>(soudes); soudes.clear(); for (int l : s) soudes.add(d.applyAsInt(l)); composants.remove(i); places = null; menage(); return n;
    }
    String relier(int a, int b, int couleur) { if (fils.size() >= FILS_MAX) return FILS_MAX + " fils au plus"; if (a == b || !existe(a) || !existe(b)) return ""; for (Fil f : fils) if (Math.min(f.a, f.b) == Math.min(a, b) && Math.max(f.a, f.b) == Math.max(a, b)) return "Il y a déjà un fil"; fils.add(new Fil(a, b, couleur, carte != null && carte.dos ? 1 : 0)); return null; }
    String souder(int l) { if (!existe(l)) return ""; if (soudes.contains(l)) return ""; if (!atteint(l)) return "Retourne la carte : ça se soude de l'autre côté"; if (soudes.size() >= SOUDES_MAX) return "Trop de soudures"; soudes.add(l); return null; }
    String pont(int a, int b) { if (!voisins(a, b)) return "Trop loin pour une goutte d'étain : mets un fil"; if (ponte(a, b)) return ""; if (ponts.size() >= PONTS_MAX) return "Trop de ponts"; int f = carte.dos ? 1 : 0; for (int l : new int[]{a, b}) if (socle().pastilles.get(l).face() != 2 && socle().pastilles.get(l).face() != f) return "Retourne la carte"; soudes.add(a); soudes.add(b); ponts.add(new int[]{Math.min(a, b), Math.max(a, b)}); return null; }
    String dessouder(int l) { if (!soudes.remove(l)) return ""; ponts.removeIf(p -> p[0] == l || p[1] == l); return null; }
    /** Une goutte sur la plaque de cuivre là où il n'y a plus de fil. */ private void menage() { soudes.removeIf(l -> !existe(l) || l >= NU && !porte(l)); }
    int couperFil(int n) { Fil f = fils.get(n); if (tenu(f)) return -1; fils.remove(n); menage(); return 1; }
    /** La carte s'en va si rien n'y tient ; un texte : pourquoi non. */
    String enleverCarte() { for (Compo c : composants) if (c.sur) return "Enlève d'abord ce qu'il y a dessus"; for (Fil f : fils) if (surCarte(f.a) || surCarte(f.b)) return "Enlève d'abord ses fils"; soudes.removeIf(this::surCarte); ponts.clear(); changerCarte(null); return null; }
    private boolean surCarte(int l) { return l < PATTE || l >= NU; }
    /** La poser ailleurs, d'un quart de tour ou sur l'autre face : tout ce qui est dessus la suit. */
    String bougerCarte(float x, float z, int rot, boolean dos) {
        Carte c = carte; boolean q = Math.floorMod(rot, 2) != 0; float lx = socle().mm[q ? 1 : 0] / 2f, lz = socle().mm[q ? 0 : 1] / 2f; if (2 * lx <= tapis[0] && 2 * lz <= tapis[1]) { x = Math.clamp(x, lx, tapis[0] - lx); z = Math.clamp(z, lz, tapis[1] - lz); } Carte n = new Carte(c.genre, c.objet, c.l, c.p, c.pcb, n(x), n(z), Math.floorMod(rot, 4), dos); carte = n; float[] b = bords(); String non = dehors(b) ? "Hors du tapis" : null; for (int i = 0; i < composants.size() && non == null; i++) if (!composants.get(i).sur) non = refus(composants.get(i), i); if (non != null) carte = c; else places = null; return non;
    }
    /** Coupe la plaque à trous après cette colonne (ou cette rangée) : on garde le côté le plus grand. Rend la chute, colonnes et rangées ; un texte : pourquoi non. */
    Object couper(boolean colonne, int apres) {
        if (carte == null || carte.genre != TROUS) return "Seule une plaque à trous se coupe"; int L = carte.l, P = carte.p, n = colonne ? L : P; if (apres < 1 || apres >= n) return "Coupe entre deux trous"; boolean debut = apres * 2 >= n; int garde = debut ? apres : n - apres; if (garde < 2) return "Trop petit"; int de = debut ? 0 : apres;
        java.util.function.IntUnaryOperator t = l -> { if (l >= PATTE) return l; int c = l % L, r = l / L, k = (colonne ? c : r) - de; if (k < 0 || k >= garde) return -1; return colonne ? r * garde + k : k * L + c; };
        for (int[] l : places()) for (int k : l) if (k >= 0 && t.applyAsInt(k) < 0) return "Un composant est sur la chute"; for (Fil f : fils) if (t.applyAsInt(f.a) < 0 || t.applyAsInt(f.b) < 0) return "Un fil est sur la chute"; for (int l : soudes) if (t.applyAsInt(l) < 0) return "Il y a de l'étain sur la chute";
        Circuit s = socle(); var p0 = s.pastilles.get(colonne ? de : de * L); float ax = p0.x(), az = p0.z(); carte = new Carte(TROUS, carte.objet, colonne ? garde : L, colonne ? P : garde, null, carte.x, carte.z, carte.rot, carte.dos); socle = null; var p1 = socle().pastilles.get(0); float dx = p1.x() - ax, dz = p1.z() - az;
        composants.replaceAll(c -> c.sur ? new Compo(c.id, n(c.x + dx), n(c.z + dz), c.angle, c.dos, true, c.v) : c); fils.replaceAll(f -> new Fil(t.applyAsInt(f.a), t.applyAsInt(f.b), f.couleur, f.face)); List<Integer> q = new ArrayList<>(soudes); soudes.clear(); for (int l : q) soudes.add(t.applyAsInt(l)); for (int[] k : ponts) { k[0] = t.applyAsInt(k[0]); k[1] = t.applyAsInt(k[1]); } places = null;
        return colonne ? new int[]{n - garde, P} : new int[]{L, n - garde};
    }

    // --- ce qu'il y a dedans -------------------------------------------------------------------------------------------------------------------------
    /** Tout ce qu'il faut pour le refaire, carte et fils compris. La carte : son objet. */
    public Map<String, Integer> materiaux() { Map<String, Integer> m = new LinkedHashMap<>(); if (carte != null) m.put(carte.objet, 1); for (Compo c : composants) m.merge(c.id, 1, Integer::sum); if (!fils.isEmpty()) m.put("fil", fils.size()); return m; }
    public List<String> ids() { return composants.stream().map(Compo::id).sorted().toList(); }
    /** Les gouttes d'étain : une par point, une par pont. */ public int gouttes() { return soudes.size() + ponts.size(); }
    /** Le même, rien n'est encore soudé. */ public Ouvrage nu() { Ouvrage w = copie(); w.soudes.clear(); w.ponts.clear(); return w; }
    /** Ce qui ne tient à rien reste sur le tapis. Rend ce qui a été ôté. */
    Map<String, Integer> trier() { Map<String, Integer> m = new LinkedHashMap<>(); for (int i = fils.size() - 1; i >= 0; i--) if (!tenu(fils.get(i))) { fils.remove(i); m.merge("fil", 1, Integer::sum); } for (int i = composants.size() - 1; i >= 0; i--) if (!tenu(i)) { String k = composants.get(i).id; int n = retirer(i); m.merge(k, 1, Integer::sum); if (n > 0) m.merge("fil", n, Integer::sum); } menage(); return m; }

    /** Ce que ça prend sur le tapis : x0, z0, x1, z1 ; null : rien n'y est. */
    public float[] emprise() { float[] r = carte == null ? null : bords(); for (Compo c : composants) if (!c.sur) { float[] b = Trace.corps(c.nu()); r = r == null ? b : new float[]{Math.min(r[0], b[0]), Math.min(r[1], b[1]), Math.max(r[2], b[2]), Math.max(r[3], b[3])}; } return r; }
    /** Tout glisse ensemble, le milieu ici. */
    void centrer(float x, float z) { float[] e = emprise(); if (e == null) return; float dx = n(x - (e[0] + e[2]) / 2), dz = n(z - (e[1] + e[3]) / 2); if (carte != null) carte = new Carte(carte.genre, carte.objet, carte.l, carte.p, carte.pcb, n(carte.x + dx), n(carte.z + dz), carte.rot, carte.dos); composants.replaceAll(c -> c.sur ? c : new Compo(c.id, n(c.x + dx), n(c.z + dz), c.angle, c.dos, false, c.v)); places = null; }
    /** Au milieu de ce tapis-là ; faux : trop grand. */
    public boolean placer(int[] t) { return installer(t); }
    boolean installer(int[] t) { tapis = t; float[] e = emprise(); if (e == null) return true; if (e[2] - e[0] > t[0] || e[3] - e[1] > t[1]) return false; centrer(t[0] / 2f, t[1] / 2f); return true; }
    /** Le même circuit a toujours la même place : sur une carte seule, on la remet à l'endroit. */
    void ranger() { if (carte != null && composants.stream().allMatch(Compo::sur)) { carte = new Carte(carte.genre, carte.objet, carte.l, carte.p, carte.pcb, carte.x, carte.z, 0, false); places = null; } centrer(COTE_MAX / 2f, COTE_MAX / 2f); }
    /** Ce qu'une recette y voit : ses composants, sans les simples passifs, s'ils marchent tous. */
    public List<String> utiles() { return bilan().tout() ? composants.stream().map(Compo::id).filter(k -> !PASSIFS.contains(k)).sorted().toList() : List.of(); }

    // --- la pièce qui en sort --------------------------------------------------------------------------------------------------------------------------
    /** Un fil monte, file, tourne et redescend, en boîtes ; chacun à sa hauteur, pour les distinguer. */
    private static void fil(List<float[]> l, float[] a, float[] b, int n, int couleur, float sol) { float h = Math.max(Math.max(a[1], b[1]), sol) + 1.2f + n * 7 % 11 * .45f, e = .4f; bout(l, a[0] - e, a[1], a[2] - e, a[0] + e, h, a[2] + e, couleur); bout(l, Math.min(a[0], b[0]) - e, h, a[2] - e, Math.max(a[0], b[0]) + e, h + 2 * e, a[2] + e, couleur); bout(l, b[0] - e, h, Math.min(a[2], b[2]) - e, b[0] + e, h + 2 * e, Math.max(a[2], b[2]) + e, couleur); bout(l, b[0] - e, b[1], b[2] - e, b[0] + e, h, b[2] + e, couleur); }
    private static void bout(List<float[]> l, float x0, float y0, float z0, float x1, float y1, float z1, int c) { l.add(new float[]{x0, y0, z0, x1, y1, z1, c, 0}); }
    /** Les fils et les gouttes, dans le repère du tapis. */
    public List<float[]> attaches() {
        List<float[]> l = new ArrayList<>(); float sol = carte == null ? 0 : pose() + Circuit.EP; for (int n = 0; n < fils.size(); n++) { Fil f = fils.get(n); float[] a = point(f.a), b = point(f.b); boolean dessous = carte != null && f.face != (carte.dos ? 1 : 0) && f.a < PATTE && f.b < PATTE; if (dessous) { float y = pose(); bout(l, Math.min(a[0], b[0]) - .4f, y - .9f, a[2] - .4f, Math.max(a[0], b[0]) + .4f, y - .1f, a[2] + .4f, f.couleur); bout(l, b[0] - .4f, y - .9f, Math.min(a[2], b[2]) - .4f, b[0] + .4f, y - .1f, Math.max(a[2], b[2]) + .4f, f.couleur); } else fil(l, a, b, n, f.couleur, sol); }
        for (int s : soudes) { float[] p = point(s); float r = s < PATTE ? Math.min(socle().pastilles.get(s).l(), socle().pastilles.get(s).p()) * .42f : 1; bout(l, p[0] - r, p[1] - (s < PATTE ? .1f : .4f), p[2] - r, p[0] + r, p[1] + .7f, p[2] + r, 0xDFE6F2); }
        for (int[] k : ponts) { float[] a = point(k[0]), b = point(k[1]); bout(l, Math.min(a[0], b[0]) - .6f, a[1] - .1f, Math.min(a[2], b[2]) - .6f, Math.max(a[0], b[0]) + .6f, a[1] + .8f, Math.max(a[2], b[2]) + .6f, 0xDFE6F2); } return l;
    }
    /** Tout en boîtes, dans le repère du tapis. 8e valeur : 1 = une lumière ; 9e : le numéro du composant, -1 la carte. */
    public List<float[]> boites() {
        List<float[]> l = new ArrayList<>(); float h = pose(); if (carte != null) for (float[] b : socle().montee().planche()) l.add(numero(boite(b, h), -1));
        for (int i = 0; i < composants.size(); i++) { Compo c = composants.get(i); for (float[] b : Circuit.boites(c.nu())) if (c.sur) { float[] q = b; if (carte.genre == CUIVRE && c.dos) { q = b.clone(); q[1] = Circuit.EP + haut(c) + b[1]; q[4] = Circuit.EP + haut(c) + b[4]; } l.add(numero(boite(q, h), i)); } else { float[] q = b.clone(); q[1] -= Circuit.EP; q[4] -= Circuit.EP; l.add(numero(q, i)); } } return l;
    }
    private static float[] numero(float[] b, int i) { float[] o = Arrays.copyOf(b, 9); o[8] = i; return o; }
    /** La même chose que n'importe quel circuit brasé, pour le dessin, l'établi et la coque. La carte est remise à l'endroit, son coin en (0, 0). */
    JsonObject pcb() {
        Ouvrage w = copie(); float ox = 0, oz = 0; JsonObject o; if (carte != null) { Circuit s = socle(); o = carte.pcb != null ? carte.pcb.deepCopy() : new JsonObject(); if (carte.genre == TROUS) grille(o); else if (carte.genre == CUIVRE) { o.add("mm", Trace.liste(carte.l, carte.p)); o.addProperty("vernis", "#d68e4e"); } } else { o = new JsonObject(); o.addProperty("sans", true); }
        List<float[]> plus = new ArrayList<>(); JsonArray c = new JsonArray(), t = new JsonArray(), e = new JsonArray(); o.addProperty("loin", true);
        if (carte == null) { float x0 = 1e9f, z0 = 1e9f, x1 = -1e9f, z1 = -1e9f; for (Compo k : composants) { float[] b = Trace.corps(k.nu()); x0 = Math.min(x0, b[0]); z0 = Math.min(z0, b[1]); x1 = Math.max(x1, b[2]); z1 = Math.max(z1, b[3]); } exiger(x1 > x0, "circuit vide"); ox = x0; oz = z0; o.add("mm", Trace.liste(Math.max(5, (int) Math.ceil(x1 - x0)), Math.max(5, (int) Math.ceil(z1 - z0)))); }
        // les anciennes pattes du dessin gravé ne comptent plus : seulement celles qui sont là
        if (carte != null && carte.pcb != null) { JsonArray p = new JsonArray(); for (var x : socle().pastilles) p.add(Trace.liste(x.x(), x.z(), x.l(), x.p(), x.face(), x.trou(), x.rond() ? 1 : 0, -1)); o.add("pastilles", p); }
        float h = pose(); for (int i = 0; i < composants.size(); i++) { Compo k = composants.get(i); float x, z; int a; boolean dos;
            if (k.sur && !(carte.genre == CUIVRE && k.dos)) { x = k.x; z = k.z; a = k.angle; dos = k.dos; for (int n = 0; n < places()[i].length; n++) if (places()[i][n] >= 0) t.add(Trace.liste((float) places()[i][n], (float) i)); }
            else if (k.sur) { x = k.x; z = k.z; a = k.angle; dos = false; }
            else if (carte == null) { x = k.x - ox; z = k.z - oz; a = k.angle; dos = false; }
            else { float[] p = versCarte(k.x, k.z); x = p[0]; z = p[1]; a = Math.floorMod(k.angle + (carte.dos ? carte.rot : -carte.rot) * 90, 360); dos = carte.dos; } c.add(Trace.liste(k.id, x, z, a, dos ? 1 : 0)); }
        for (float[] b : attaches()) { float[] q = b.clone(); if (carte == null) { q[0] -= ox; q[3] -= ox; q[2] -= oz; q[5] -= oz; q[1] += Circuit.EP; q[4] += Circuit.EP; } else { float[] u = versCarte(b[0], b[2]), v = versCarte(b[3], b[5]); q[0] = Math.min(u[0], v[0]); q[2] = Math.min(u[1], v[1]); q[3] = Math.max(u[0], v[0]); q[5] = Math.max(u[1], v[1]); q[1] = carte.dos ? Circuit.EP + h - b[4] : b[1] - h; q[4] = carte.dos ? Circuit.EP + h - b[1] : b[4] - h; } plus.add(q); }
        JsonArray p = new JsonArray(); for (float[] q : plus) { JsonArray a = Trace.liste(q[0], q[1], q[2], q[3], q[4], q[5]); a.add((int) q[6]); p.add(a); } for (int l : soudes) if (l < PATTE) e.add(l); o.add("composants", c); o.add("tenues", t); o.add("etain", e); o.add("plus", p); return o;
    }
    /** Un modèle à suivre : ces composants sur le tapis, chaque patte reliée à celle de la puce qui porte le même nom ; un signal prend la broche suivante. null : on ne sait pas les relier. */
    public static Ouvrage modele(List<String> ids, String nom) {
        for (String k : ids) if (!Trace.EMPREINTES.containsKey(k)) return null; Ouvrage w = new Ouvrage(); w.nom = Plan.propre(nom, 32); List<Plan.Compo> r = Electronique.ranger(ids); for (var c : r) { int[] m = c.piece().mm(); if (w.ajouter(new Compo(c.id(), c.x() + m[0] / 2f, c.z() + m[2] / 2f, 0, false, false, c.id().equals("resistance") ? 220 : c.id().equals("potentiometre") ? 50 : 0)) != null) return null; } int p = -1; for (int i = 0; i < r.size() && p < 0; i++) if (!r.get(i).piece().puce().isEmpty()) p = i; if (p < 0) return null;
        var P = Trace.EMPREINTES.get(r.get(p).id()); Set<Integer> pris = new HashSet<>(); int f = 0; for (int i = 0; i < r.size(); i++) if (i != p) { var e = Trace.EMPREINTES.get(r.get(i).id()); for (int k = 0; k < e.size(); k++) { String n = e.get(k).nom(); if (n.equals("DOUT")) continue; int v = numero(P, n); if (v < 0 && n.equals("3V3")) v = numero(P, "5V"); boolean signal = v < 0 || !Set.of("5V", "3V3", "GND", "SDA", "SCL").contains(n); if (signal) { v = -1; for (int q = 0; q < P.size() && v < 0; q++) if (!Set.of("5V", "3V3", "GND", "SDA", "SCL").contains(P.get(q).nom()) && pris.add(q)) v = q; if (v < 0) return null; } w.relier(w.lieu(p, v), w.lieu(i, k), n.equals("GND") ? FILS[1] : n.equals("5V") || n.equals("3V3") ? FILS[0] : FILS[2 + f++ % 6]); } } return w;
    }
    private static int numero(List<Trace.Empreinte> l, String n) { for (int i = 0; i < l.size(); i++) if (l.get(i).nom().equals(n)) return i; return -1; }
    static boolean est(Univers.Def d) { return d.brut().has("libre"); }
    static String id(Ouvrage w) { return Plans.espace() + LIBRE + Univers.empreinte(w.json().toString().getBytes(StandardCharsets.UTF_8)).substring(0, 16); }
    /** La pièce, tout le reste s'en déduit. */
    static JsonObject piece(JsonObject brut) {
        JsonObject b = brut.getAsJsonObject("libre"); Ouvrage w = lire(b); exiger(!w.soudes.isEmpty() && !w.composants.isEmpty(), "rien n'y est soudé"); String auteur = Plan.propre(Univers.texte(b, "auteur", ""), 32); JsonObject j = w.json(), o = new JsonObject(), p = new JsonObject(); if (!auteur.isEmpty()) j.addProperty("auteur", auteur); p.add("libre", j); JsonArray e = new JsonArray(); e.add("electronique"); String x = new Mesure(w, Set.of()).resume();
        o.addProperty("nom", w.nom); o.addProperty("etat", "idee"); o.add("etiquettes", e); o.addProperty("effet", x + (auteur.isEmpty() ? "" : ". Par " + auteur)); o.addProperty("brasee", true); o.add("pcb", p); o = Circuit.piece(o); o.add("libre", j); return o;
    }
    /** Ce circuit, si c'est un circuit libre que ce monde ou ce jeu connaît. */
    public static Ouvrage de(String k) { Circuit c = k.contains(LIBRE) ? Circuit.de(k) : null; return c == null ? null : c.libre; }
    private Mesure bilan;
    /** Ce qu'il sait faire, une fois alimenté : calculé une fois ; à ne demander qu'à un circuit fini. */ public Mesure bilan() { return bilan == null ? bilan = new Mesure(this, Set.of()) : bilan; }
}
