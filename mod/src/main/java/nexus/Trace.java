package nexus;

import com.google.gson.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.*;
import net.minecraft.server.level.ServerPlayer;

/**
 * Un circuit dessiné par un joueur : des composants posés, des pistes tirées. Ses pastilles viennent des empreintes du mod, et le contrôle dit ce qui se touche ou ce qui manque.
 * Ou un circuit venu d'un fichier KiCad (importe) : pris tel quel, KiCad l'a déjà contrôlé. Le serveur relit tout, et le nom vient du contenu.
 */
public final class Trace {
    public static final int COTE_MIN = 10, COTE_MAX = 96, COMPOSANTS_MAX = 24, PISTES_MAX = 600, VIAS_MAX = 128, OCTETS_MAX = 24 << 10, TEXTE_MAX = 128 << 10; /** Le plus fin que la fraise sépare, en mm. */ public static final float ECART = .2f, BORD = .3f; public static final String VERT = "#1c5c46";
    /** Une patte d'un composant, en mm depuis son milieu. trou : 0 à plat. */
    public record Empreinte(float x, float z, float l, float p, float trou, boolean rond, String nom) {}
    /** Une patte posée, en mm sur la plaque. */
    public record Patte(int compo, String nom, float x, float z, float l, float p, float trou, boolean rond) {}
    public record Souci(String texte, boolean bloque) {}
    /** liens : ce qui reste à relier (x0, z0, x1, z1). Le reste : ce qu'il faut montrer en rouge. reseaux : à quel cuivre tient chaque patte, piste, via, dans cet ordre. */
    public record Bilan(List<Souci> soucis, List<float[]> liens, Set<Integer> pattes, Set<Integer> pistes, Set<Integer> vias, Set<Integer> composants, int[] reseaux) { public String refus() { for (Souci s : soucis) if (s.bloque) return s.texte; return null; } }

    public static final Map<String, List<Empreinte>> EMPREINTES; static final Map<String, List<String>> KICAD = new LinkedHashMap<>();
    static {
        Map<String, List<Empreinte>> m = new LinkedHashMap<>(); try (var r = new InputStreamReader(Objects.requireNonNull(Trace.class.getResourceAsStream("/empreintes.json")), StandardCharsets.UTF_8)) {
            for (var e : JsonParser.parseReader(r).getAsJsonObject().entrySet()) { JsonObject o = e.getValue().getAsJsonObject(); List<Empreinte> l = new ArrayList<>(); for (JsonElement x : o.getAsJsonArray("pattes")) { JsonArray a = x.getAsJsonArray(); l.add(new Empreinte(a.get(0).getAsFloat(), a.get(1).getAsFloat(), a.get(2).getAsFloat(), a.get(3).getAsFloat(), a.get(4).getAsFloat(), a.get(5).getAsInt() == 1, a.get(6).getAsString())); } m.put(e.getKey(), List.copyOf(l)); List<String> n = new ArrayList<>(); for (JsonElement x : o.getAsJsonArray("kicad")) n.add(x.getAsString()); KICAD.put(e.getKey(), n); }
        } catch (IOException e) { throw new UncheckedIOException(e); } EMPREINTES = Collections.unmodifiableMap(m);
    }

    public String nom = "Mon circuit", vernis = VERT; public final int[] mm = {48, 48}; public final List<Circuit.Compo> composants = new ArrayList<>(); public final List<Circuit.Piste> pistes = new ArrayList<>(); public final List<Circuit.Via> vias = new ArrayList<>(); /** Pris tel quel dans un fichier KiCad ; null : dessiné ici. */ public JsonObject importe;

    // --- en données -------------------------------------------------------------------------------------------------------------------------
    static Number n(float v) { v = Math.round(v * 100) / 100f; return v == (int) v ? (Number) (int) v : (Number) Double.valueOf(Math.round(v * 100) / 100.0); }
    static JsonArray liste(Object... l) { JsonArray a = new JsonArray(); for (Object o : l) if (o instanceof String s) a.add(s); else if (o instanceof Boolean b) a.add(b); else a.add(n(((Number) o).floatValue())); return a; }
    public JsonObject json() {
        JsonObject o = new JsonObject(); o.addProperty("trace", 1); o.addProperty("nom", Plan.propre(nom, 32)); if (importe != null) { o.add("pcb", importe); return o; } o.addProperty("vernis", vernis); o.add("mm", liste(mm[0], mm[1])); JsonArray c = new JsonArray(), p = new JsonArray(), v = new JsonArray();
        for (var x : composants) c.add(liste(x.id(), x.x(), x.z(), x.angle())); for (var x : pistes) p.add(liste(x.x0(), x.z0(), x.x1(), x.z1(), x.l(), x.face())); for (var x : vias) v.add(liste(x.x(), x.z(), x.d(), x.trou())); o.add("composants", c); o.add("pistes", p); o.add("vias", v); return o;
    }
    private static void exiger(boolean b, String m) { if (!b) throw new IllegalStateException(m); }
    private static float f(JsonArray a, int i) { float v = a.get(i).getAsFloat(); exiger(Float.isFinite(v) && Math.abs(v) <= 512, "circuit illisible"); return v; }
    public static Trace lire(JsonObject o) {
        try {
            exiger(o.get("trace").getAsInt() == 1, "ce mod lit les circuits version 1"); Trace t = new Trace(); t.nom = Plan.propre(o.get("nom").getAsString(), 32); if (t.nom.isBlank()) t.nom = "Sans nom"; if (o.has("pcb")) { t.importe = o.getAsJsonObject("pcb"); Circuit c = Circuit.lire(t.importe); t.mm[0] = c.mm[0]; t.mm[1] = c.mm[1]; return t; }
            t.vernis = Univers.texte(o, "vernis", VERT); exiger(t.vernis.matches("#[0-9a-fA-F]{6}"), "vernis"); JsonArray m = o.getAsJsonArray("mm"); for (int i = 0; i < 2; i++) { t.mm[i] = m.get(i).getAsInt(); exiger(t.mm[i] >= COTE_MIN && t.mm[i] <= COTE_MAX, "de " + COTE_MIN + " à " + COTE_MAX + " mm de côté"); }
            JsonArray c = Univers.liste(o, "composants"), p = Univers.liste(o, "pistes"), v = Univers.liste(o, "vias"); exiger(c.size() <= COMPOSANTS_MAX, COMPOSANTS_MAX + " composants au plus"); exiger(p.size() <= PISTES_MAX && v.size() <= VIAS_MAX, "Trop de pistes");
            for (JsonElement e : c) { JsonArray a = e.getAsJsonArray(); String id = a.get(0).getAsString(); int r = a.get(3).getAsInt(); exiger(EMPREINTES.containsKey(id) && Catalogue.PIECES.containsKey(id), "composant inconnu « " + id + " »"); exiger(r >= 0 && r < 360 && r % 90 == 0, "angle"); t.composants.add(new Circuit.Compo(id, f(a, 1), f(a, 2), r, false)); }
            for (JsonElement e : p) { JsonArray a = e.getAsJsonArray(); float l = f(a, 4); int k = a.get(5).getAsInt(); exiger(l >= .2f && l <= 3 && (k == 0 || k == 1), "piste"); t.pistes.add(new Circuit.Piste(f(a, 0), f(a, 1), f(a, 2), f(a, 3), l, k)); }
            for (JsonElement e : v) { JsonArray a = e.getAsJsonArray(); float d = f(a, 2), q = f(a, 3); exiger(q >= .2f && d <= 3 && d - q >= .2f, "via"); t.vias.add(new Circuit.Via(f(a, 0), f(a, 1), d, q)); } return t;
        } catch (NullPointerException | NumberFormatException | UnsupportedOperationException | ClassCastException | IndexOutOfBoundsException e) { throw new IllegalStateException("circuit illisible", e); }
    }
    public Trace copie() { return lire(JsonParser.parseString(json().toString()).getAsJsonObject()); }
    public byte[] emballer() { var s = new ByteArrayOutputStream(); var d = new Deflater(9); try (var z = new DeflaterOutputStream(s, d)) { z.write(json().toString().getBytes(StandardCharsets.UTF_8)); } catch (IOException e) { throw new UncheckedIOException(e); } finally { d.end(); } return s.toByteArray(); }
    /** null : illisible ou trop gros. */
    public static Trace deballer(byte[] b) { if (b.length == 0 || b.length > OCTETS_MAX) return null; try (var z = new InflaterInputStream(new ByteArrayInputStream(b))) { byte[] j = z.readNBytes(TEXTE_MAX + 1); return j.length > TEXTE_MAX ? null : lire(JsonParser.parseString(new String(j, StandardCharsets.UTF_8)).getAsJsonObject()); } catch (IOException | RuntimeException | StackOverflowError e) { return null; } }

    // --- la pièce qui en sort -----------------------------------------------------------------------------------------------------------------
    static boolean est(Univers.Def d) { return d.brut().has("trace"); }
    static String id(Trace t) { return Plans.espace() + ":circuit-" + Univers.empreinte(t.json().toString().getBytes(StandardCharsets.UTF_8)).substring(0, 16); }
    /** Ce dessin comme n'importe quel circuit : ses pastilles viennent des empreintes. */
    public JsonObject pcb() {
        if (importe != null) return importe; JsonObject o = new JsonObject(); o.add("mm", liste(mm[0], mm[1])); o.addProperty("vernis", vernis); JsonObject j = json(); o.add("pistes", j.get("pistes")); o.add("vias", j.get("vias")); JsonArray p = new JsonArray(), c = new JsonArray();
        for (Patte x : pattes()) p.add(liste(x.x, x.z, x.l, x.p, x.trou > 0 ? 2 : 0, x.trou, x.rond ? 1 : 0, x.compo)); for (var x : composants) c.add(liste(x.id(), x.x(), x.z(), x.angle(), 0)); o.add("pastilles", p); o.add("composants", c); return o;
    }
    /** Le reste d'une pièce, nue ou brasée. Ce qu'on nous dit d'autre est oublié. */
    static JsonObject piece(JsonObject brut) {
        JsonObject b = brut.getAsJsonObject("trace"); Trace t = lire(b); String non = t.refus(); exiger(non == null, "" + non); String auteur = Plan.propre(Univers.texte(b, "auteur", ""), 32); JsonObject o = new JsonObject(), j = t.json(); if (!auteur.isEmpty()) j.addProperty("auteur", auteur); Circuit c = Circuit.lire(t.pcb());
        o.addProperty("nom", t.nom); o.addProperty("etat", "idee"); o.add("etiquettes", new JsonArray()); o.addProperty("effet", c.mm[0] + " × " + c.mm[1] + " mm, " + c.composants.size() + " composants" + (auteur.isEmpty() ? "" : ". Par " + auteur)); o.add("pcb", t.pcb()); boolean fini = brut.has("brasee"); if (fini) o = Circuit.brasee(o); o = Circuit.piece(o); o.add("trace", j); return o;
    }
    /** Ce que ce circuit donne une fois fini, avec la même description. */
    static JsonObject brasee(JsonObject nue) { JsonObject o = new JsonObject(); o.add("trace", nue.get("trace")); o.addProperty("brasee", true); return o; }
    static String plein(ServerPlayer j, Trace t) {
        if (Plans.regle.fabriquer().equals("personne") || Plans.regle.fabriquer().equals("admins") && !j.hasPermissions(2)) return "Cet univers n'accepte pas tes circuits"; if (Univers.connue(id(t)) != null) return null;
        int tous = 0, moi = 0; String nom = Plan.propre(j.getScoreboardName(), 32); for (var d : Univers.connues().values()) if (est(d) && !d.brut().has("brasee")) { tous++; if (Univers.texte(d.brut().getAsJsonObject("trace"), "auteur", "").equals(nom)) moi++; }
        return moi >= Plans.regle.parJoueur() ? "Tu as taillé trop de circuits différents" : tous >= Plans.regle.max() ? "Ce monde connaît trop de circuits" : null;
    }

    // --- les pattes ----------------------------------------------------------------------------------------------------------------------------
    public List<Patte> pattes() { List<Patte> l = new ArrayList<>(); for (int i = 0; i < composants.size(); i++) l.addAll(pattes(composants.get(i), i)); return l; }
    public static List<Patte> pattes(Circuit.Compo c, int i) { List<Patte> l = new ArrayList<>(); boolean q = c.angle() % 180 != 0; for (Empreinte e : EMPREINTES.getOrDefault(c.id(), List.of())) { float[] p = Circuit.tourner(c.angle(), e.x, e.z); if (c.dos()) p[0] = -p[0]; l.add(new Patte(i, e.nom, c.x() + p[0], c.z() + p[1], q ? e.p : e.l, q ? e.l : e.p, e.trou, e.rond)); } return l; }
    /** Ce que prend un composant sur la plaque : x0, z0, x1, z1. */
    public static float[] corps(Circuit.Compo c) { int[] m = Catalogue.PIECES.get(c.id()).mm(); boolean q = c.angle() % 180 != 0; float a = (q ? m[2] : m[0]) / 2f, b = (q ? m[0] : m[2]) / 2f; return new float[]{c.x() - a, c.z() - b, c.x() + a, c.z() + b}; }

    // --- le contrôle ---------------------------------------------------------------------------------------------------------------------------
    /** Un bout de cuivre : un point, un trait ou un rectangle, épaissi de r. faces : 1 dessus, 2 dessous, 3 les deux. */
    private record Forme(float[][] p, float r, int faces) {
        float[] boite() { float[] b = {1e9f, 1e9f, -1e9f, -1e9f}; for (float[] q : p) { b[0] = Math.min(b[0], q[0] - r); b[1] = Math.min(b[1], q[1] - r); b[2] = Math.max(b[2], q[0] + r); b[3] = Math.max(b[3], q[1] + r); } return b; }
        /** Le vide entre les deux ; 0 ou moins : elles se touchent. */
        float ecart(Forme o) { float d = 1e9f; for (int i = 0; i < cotes(); i++) for (int k = 0; k < o.cotes(); k++) d = Math.min(d, traits(p[i], p[(i + 1) % p.length], o.p[k], o.p[(k + 1) % o.p.length])); if (p.length == 4 && dans(o.p[0]) || o.p.length == 4 && o.dans(p[0])) d = 0; return d - r - o.r; }
        private int cotes() { return p.length == 4 ? 4 : 1; }
        private boolean dans(float[] q) { return q[0] >= p[0][0] && q[0] <= p[2][0] && q[1] >= p[0][1] && q[1] <= p[2][1]; }
    }
    private static float point(float[] p, float[] a, float[] b) { float x = b[0] - a[0], z = b[1] - a[1], n = x * x + z * z, t = n < 1e-9f ? 0 : Math.clamp(((p[0] - a[0]) * x + (p[1] - a[1]) * z) / n, 0, 1); return (float) Math.hypot(p[0] - a[0] - t * x, p[1] - a[1] - t * z); }
    private static float cote(float[] a, float[] b, float[] c) { return (b[0] - a[0]) * (c[1] - a[1]) - (b[1] - a[1]) * (c[0] - a[0]); }
    private static float traits(float[] a, float[] b, float[] c, float[] d) { if (cote(a, b, c) * cote(a, b, d) < 0 && cote(c, d, a) * cote(c, d, b) < 0) return 0; return Math.min(Math.min(point(a, c, d), point(b, c, d)), Math.min(point(c, a, b), point(d, a, b))); }
    private static Forme rond(float x, float z, float r, int f) { return new Forme(new float[][]{{x, z}}, r, f); }
    static Forme forme(Patte p) { int f = p.trou > 0 ? 3 : 1; float a = p.l / 2, b = p.p / 2; return p.rond ? rond(p.x, p.z, a, f) : new Forme(new float[][]{{p.x - a, p.z - b}, {p.x + a, p.z - b}, {p.x + a, p.z + b}, {p.x - a, p.z + b}}, 0, f); }
    private static final int PASSIF = 0, V5 = 1, V3 = 2, GND = 3, SDA = 4, SCL = 5, SORTIE = 6, SIGNAL = 7;
    private static int classe(String n) { return switch (n) { case "1", "2", "3", "4", "5", "6", "+", "-", "A", "K", "C", "E" -> PASSIF; case "5V" -> V5; case "3V3" -> V3; case "GND" -> GND; case "SDA" -> SDA; case "SCL" -> SCL; case "OUT", "DOUT" -> SORTIE; default -> SIGNAL; }; }
    private static boolean courant(int c) { return c == V5 || c == V3; }
    private static boolean signal(int c) { return c >= SDA; }
    private boolean puce(int c) { return !Catalogue.PIECES.get(composants.get(c).id()).puce().isEmpty(); }
    private boolean prise(int c) { String k = composants.get(c).id(); return k.startsWith("barrette") || k.equals("connecteur") || k.equals("pogo") || k.equals("batterie"); }
    private String qui(Patte p) { return Catalogue.PIECES.get(composants.get(p.compo).id()).nom() + (classe(p.nom) == PASSIF ? "" : " " + p.nom); }
    /** null : on peut le tailler. */
    public String refus() { return importe != null ? null : bilan().refus(); }
    /** Ce qui se touche, ce qui est trop près, ce qui n'est relié à rien. Un contrôle simple : ni la longueur des pistes, ni leur chaleur. */
    public Bilan bilan() {
        List<Patte> l = pattes(); int A = l.size(), B = A + pistes.size(), N = B + vias.size(); Forme[] f = new Forme[N]; float[][] b = new float[N][]; int[] r = new int[N]; List<Souci> s = new ArrayList<>(); List<float[]> liens = new ArrayList<>(); Set<Integer> rp = new HashSet<>(), rt = new HashSet<>(), rv = new HashSet<>(), rc = new HashSet<>();
        for (int i = 0; i < A; i++) f[i] = forme(l.get(i)); for (int i = A; i < B; i++) { var p = pistes.get(i - A); f[i] = new Forme(new float[][]{{p.x0(), p.z0()}, {p.x1(), p.z1()}}, p.l() / 2, 1 << p.face()); } for (int i = B; i < N; i++) { var v = vias.get(i - B); f[i] = rond(v.x(), v.z(), v.d() / 2, 3); }
        java.util.function.IntConsumer rouge = i -> { if (i < A) rp.add(i); else if (i < B) rt.add(i - A); else rv.add(i - B); };
        // la plaque et les composants
        if (composants.size() < 2) s.add(new Souci(composants.isEmpty() ? "Pose tes composants" : "Rien à relier : il faut deux composants", true));
        boolean dehors = false; for (int i = 0; i < N; i++) { r[i] = i; b[i] = f[i].boite(); if (b[i][0] < BORD - .001f || b[i][1] < BORD - .001f || b[i][2] > mm[0] - BORD + .001f || b[i][3] > mm[1] - BORD + .001f) { rouge.accept(i); if (i < A) rc.add(l.get(i).compo); dehors = true; } } if (dehors) s.add(new Souci("Du cuivre dépasse du bord", true));
        for (int i = 0; i < composants.size(); i++) for (int k = 0; k < i; k++) { float[] p = corps(composants.get(i)), q = corps(composants.get(k)); if (p[0] < q[2] - .01f && q[0] < p[2] - .01f && p[1] < q[3] - .01f && q[1] < p[3] - .01f) { rc.add(i); rc.add(k); s.add(new Souci("Deux composants l'un sur l'autre", true)); } }
        // ce qui se touche est un seul fil
        List<int[]> pres = new ArrayList<>(); for (int i = 0; i < N; i++) for (int k = 0; k < i; k++) { if ((f[i].faces & f[k].faces) == 0 || b[i][0] > b[k][2] + ECART || b[k][0] > b[i][2] + ECART || b[i][1] > b[k][3] + ECART || b[k][1] > b[i][3] + ECART) continue; float d = f[i].ecart(f[k]); if (d <= .001f) r[racine(r, i)] = racine(r, k); else if (d < ECART - .005f && !(i < A && l.get(i).compo == l.get(k).compo)) pres.add(new int[]{i, k}); }
        for (int i = 0; i < N; i++) r[i] = racine(r, i); boolean serre = false; for (int[] p : pres) if (r[p[0]] != r[p[1]]) { rouge.accept(p[0]); rouge.accept(p[1]); serre = true; } if (serre) s.add(new Souci("Trop serré : laisse 0,2 mm entre deux pistes", true));
        // les courts-circuits
        Map<Integer, List<Integer>> fils = new LinkedHashMap<>(); for (int i = 0; i < A; i++) fils.computeIfAbsent(r[i], k -> new ArrayList<>()).add(i); Set<Integer> courts = new HashSet<>();
        for (var e : fils.entrySet()) cherche: for (int i : e.getValue()) for (int k : e.getValue()) { if (k >= i) break; Patte p = l.get(k), q = l.get(i); if (!court(p, q)) continue; courts.add(e.getKey()); s.add(new Souci("Court-circuit : " + qui(p) + " touche " + qui(q), true)); break cherche; }
        for (int i = 0; i < N; i++) if (courts.contains(r[i])) rouge.accept(i);
        // ce qui manque : la masse d'un seul tenant, chacun son courant, chaque signal quelque part
        for (int c : new int[]{GND, SDA, SCL}) { List<Integer> m = new ArrayList<>(); for (int i = 0; i < A; i++) if (classe(l.get(i).nom) == c) m.add(i); relier(m, l, r, liens, s, c == GND ? "La masse (GND)" : c == SDA ? "SDA" : "SCL"); }
        List<Integer> plus = new ArrayList<>(); boolean source = false; for (int i = 0; i < A; i++) if (courant(classe(l.get(i).nom))) { plus.add(i); source |= puce(l.get(i).compo) || prise(l.get(i).compo); }
        for (int i : plus) {
            Patte p = l.get(i); if (puce(p.compo)) continue; boolean ok = false, autre = false; int proche = -1; for (int k : plus) { Patte q = l.get(k); if (q.compo == p.compo || source && !puce(q.compo) && !prise(q.compo)) continue; autre = true; if (r[k] == r[i]) { ok = true; if (classe(q.nom) != classe(p.nom) && !courts.contains(r[i])) s.add(new Souci(qui(p) + " est branché sur " + q.nom, false)); break; } if (proche < 0 || note(p, q) < note(p, l.get(proche))) proche = k; }
            if (autre && !ok) { s.add(new Souci(qui(p) + " n'a pas de courant", true)); lien(liens, p, l.get(proche)); }
        }
        for (int i = 0; i < A; i++) {
            Patte p = l.get(i); int c = classe(p.nom); if (puce(p.compo) || c != PASSIF && c != SIGNAL && c != SORTIE) continue; boolean ok = false, autre = false; int proche = -1;
            for (int k = 0; k < A; k++) { Patte q = l.get(k); int d = classe(q.nom); if (q.compo == p.compo || c != PASSIF && !signal(d) || c == SORTIE && d == SORTIE) continue; autre = true; if (r[k] == r[i]) { ok = true; break; } boolean pris = puce(q.compo) && fils.get(r[k]).size() > 1; if (!pris && (proche < 0 || loin(p, q) < loin(p, l.get(proche)))) proche = k; }
            if (ok || !autre || p.nom.equals("DOUT")) continue; boolean grave = !prise(p.compo); s.add(new Souci(c == PASSIF ? qui(p) + " : une patte dans le vide" : qui(p) + " n'est relié à rien", grave)); if (grave && proche >= 0) lien(liens, p, l.get(proche));
        }
        return new Bilan(List.copyOf(s), liens, rp, rt, rv, rc, r);
    }
    /** Le cuivre d'un circuit gravé : à quel fil tient chaque pastille, puis chaque piste, puis chaque via. Un plan de masse n'est pas dessiné : il relie les pattes GND. */
    static int[] reseaux(Circuit c, List<float[]> aplats) {
        int P = c.pastilles.size(), T = P + c.pistes.size() + (int) c.vias.stream().filter(v -> v.d() > v.trou()).count(); int[] s = new int[T]; for (int i = 0; i < T; i++) s[i] = i; if (c.pistes.isEmpty() && c.vias.isEmpty() && aplats.isEmpty() && !c.plans[0] && !c.plans[1]) return s;
        List<Forme> f = new ArrayList<>(); for (var p : c.pastilles) { int k = p.face() == 2 ? 3 : 1 << p.face(); float a = p.l() / 2, b = p.p() / 2; f.add(p.rond() ? rond(p.x(), p.z(), a, k) : new Forme(new float[][]{{p.x() - a, p.z() - b}, {p.x() + a, p.z() - b}, {p.x() + a, p.z() + b}, {p.x() - a, p.z() + b}}, 0, k)); }
        for (var p : c.pistes) f.add(new Forme(new float[][]{{p.x0(), p.z0()}, {p.x1(), p.z1()}}, p.l() / 2, 1 << p.face())); for (var v : c.vias) if (v.d() > v.trou()) f.add(rond(v.x(), v.z(), v.d() / 2, 3)); for (float[] a : aplats) f.add(new Forme(new float[][]{{a[0], a[1]}, {a[2], a[1]}, {a[2], a[3]}, {a[0], a[3]}}, .01f, 1 << (int) a[4]));
        int N = f.size(); int[] r = new int[N]; float[][] b = new float[N][]; for (int i = 0; i < N; i++) { r[i] = i; b[i] = f.get(i).boite(); }
        for (int i = 0; i < N; i++) for (int k = 0; k < i; k++) if ((f.get(i).faces & f.get(k).faces) != 0 && b[i][0] <= b[k][2] && b[k][0] <= b[i][2] && b[i][1] <= b[k][3] && b[k][1] <= b[i][3] && racine(r, i) != racine(r, k) && f.get(i).ecart(f.get(k)) <= .001f) r[racine(r, i)] = racine(r, k);
        if (c.plans[0] || c.plans[1]) { int m = -1; for (int i = 0; i < c.composants.size(); i++) for (Patte p : pattes(c.composants.get(i), i)) if (p.nom.equals("GND")) for (int k = 0; k < P; k++) { var q = c.pastilles.get(k); if (q.compo() != i || Math.hypot(q.x() - p.x, q.z() - p.z) > .8) continue; if (m < 0) m = racine(r, k); else r[racine(r, k)] = m = racine(r, m); } }
        for (int i = 0; i < T; i++) s[i] = racine(r, i);
        // le numéro d'un fil est celui d'une de ses pastilles, s'il en a
        Map<Integer, Integer> nom = new HashMap<>(); for (int i = 0; i < T; i++) nom.putIfAbsent(s[i], i); for (int i = 0; i < T; i++) s[i] = nom.get(s[i]); return s;
    }
    static int racine(int[] r, int i) { while (r[i] != i) { r[i] = r[r[i]]; i = r[i]; } return i; }
    private static float loin(Patte a, Patte b) { return (float) Math.hypot(a.x - b.x, a.z - b.z); }
    /** Le plus proche, en préférant la même tension. */ private static float note(Patte a, Patte b) { return loin(a, b) + (a.nom.equals(b.nom) ? 0 : 1000); }
    private static void lien(List<float[]> l, Patte a, Patte b) { l.add(new float[]{a.x, a.z, b.x, b.z}); }
    private static boolean court(Patte a, Patte b) {
        int c = classe(a.nom), d = classe(b.nom); if (a.compo == b.compo) return !a.nom.equals(b.nom); if (c == PASSIF || d == PASSIF) return false;
        return (c == GND) != (d == GND) || courant(c) != courant(d) || c == SORTIE && d == SORTIE || c == SDA && d == SCL || c == SCL && d == SDA;
    }
    /** Toutes ces pattes d'un seul fil ; sinon les liens les plus courts qui manquent. */
    private static void relier(List<Integer> m, List<Patte> l, int[] r, List<float[]> liens, List<Souci> s, String nom) {
        Set<Integer> pris = new HashSet<>(), tous = new HashSet<>(); for (int i : m) tous.add(r[i]); if (tous.size() < 2) return; s.add(new Souci(nom + " : " + (tous.size() - 1) + (tous.size() > 2 ? " liaisons manquent" : " liaison manque"), true)); pris.add(r[m.get(0)]);
        while (pris.size() < tous.size()) { int a = -1, b = -1; float d = 1e9f; for (int i : m) if (pris.contains(r[i])) for (int k : m) if (!pris.contains(r[k]) && loin(l.get(i), l.get(k)) < d) { d = loin(l.get(i), l.get(k)); a = i; b = k; } lien(liens, l.get(a), l.get(b)); pris.add(r[b]); }
    }
}
