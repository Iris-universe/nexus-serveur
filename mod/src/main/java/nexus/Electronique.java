package nexus;

import com.google.gson.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;

/**
 * Des composants reliés par des points de soudure : ce qu'on fait au fer, à plat sur le tapis, et la pièce qui en sort.
 * Les mêmes composants font toujours la même électronique : son nom est leur empreinte, le même dans tous les univers.
 */
public final class Electronique {
    public static final int COMPOSANTS_MAX = 24, POINTS_MAX = 128, MM_MAX = 240;
    private static final int[] FILS = {0xF0C850, 0x46BE78, 0x3C6AE0, 0xE664F0, 0xE8ECF8, 0x40D0E2};
    /** Une patte d'un composant : où, en mm sur le composant à plat, et ce qu'elle porte (5V, GND, SDA…). Écrit par l'univers. */
    public record Broche(float x, float y, float z, String nom) {}
    /** Un point à braser, en mm sur l'ensemble. vers : le point au bout de son fil, ou -1. */
    public record Point(float x, float y, float z, int couleur, int vers) {}

    /** Triés. */ public final List<String> ids; public final List<Plan.Compo> composants; public final int[] mm; public final List<Point> points;
    /** Sur un vrai circuit : son nom et son dessin ; ses pistes font le travail des fils. null : posée à plat, avec des fils. */ public final String carte; public final Circuit circuit; private final Circuit.Pastille[] pattes;
    private Electronique(List<String> i, List<Plan.Compo> c, int[] m, List<Point> p) { ids = i; composants = c; mm = m; points = p; carte = null; circuit = null; pattes = null; }

    // --- sur un circuit imprimé ----------------------------------------------------------------------------------------------------------
    private Electronique(String k, Circuit c) {
        carte = k; circuit = c; composants = List.of(); if (c.libre != null) { mm = c.montee().mm; ids = c.libre.ids(); points = Collections.nCopies(c.libre.gouttes(), new Point(0, 0, 0, 0xE2B450, -1)); pattes = new Circuit.Pastille[0]; return; } var m = c.montee(); mm = m.mm; ids = c.composants.stream().map(Circuit.Compo::id).sorted().toList(); List<Point> l = new ArrayList<>(); List<Circuit.Pastille> q = new ArrayList<>();
        for (var p : c.pastilles) if (p.compo() >= 0) { q.add(p); l.add(new Point(m.x + p.x(), verso(c, p) ? m.y : m.y + Circuit.EP, m.z + p.z(), 0xE2B450, -1)); } points = List.copyOf(l); pattes = q.toArray(Circuit.Pastille[]::new);
    }
    /** Une patte qui traverse se brase de l'autre côté du composant ; les autres, du même côté. */
    private static boolean verso(Circuit c, Circuit.Pastille p) { return c.composants.get(p.compo()).dos() != p.trou() > 0; }
    /** L'ouvrage sur ce circuit ; null : on ne le connaît pas, ou rien ne s'y brase. */
    public static Electronique carte(String k) { Circuit c = Circuit.de(k); if (c == null) return null; Electronique e = c.ouvrage; if (e == null || !e.carte.equals(k)) c.ouvrage = e = new Electronique(k, c); return e.points.isEmpty() ? null : e; }
    /** Ce point se touche avec la carte retournée. */ public boolean verso(int n) { return circuit != null && verso(circuit, pattes[n]); }
    /** Un petit composant collé à plat : toutes ses pattes prennent d'un seul geste. */ public boolean plat(int n) { return circuit != null && pattes[n].trou() == 0; }
    /** Ce que ce geste brase d'un coup. */
    int[] ensemble(int n) { return !plat(n) ? new int[]{n} : java.util.stream.IntStream.range(0, points.size()).filter(i -> pattes[i].compo() == pattes[n].compo() && plat(i)).toArray(); }
    /** Ces deux points tiennent le même petit composant. */ public boolean ensemble(int n, int i) { return plat(n) && plat(i) && pattes[i].compo() == pattes[n].compo(); }
    /** La moitié de la largeur et de la profondeur de ce point, en mm. */ public float[] demi(int n) { return circuit == null ? null : new float[]{pattes[n].l() / 2, pattes[n].p() / 2}; }
    /** Retournée ou pas : on finit d'abord le dessus. fait : ce qui est déjà brasé. */
    public boolean retournee(java.util.function.IntPredicate fait, boolean de) { if (circuit == null) return false; boolean dessous = false; for (int i = 0; i < points.size(); i++) if (fait.test(i) == de) { if (!verso(i)) return false; dessous = true; } return dessous; }
    private List<float[]> boites;
    /** Tout ce qui est posé, en mm : les composants, et la plaque s'il y en a une. */
    public List<float[]> boites() { if (boites != null) return boites; List<float[]> l = new ArrayList<>(); if (circuit != null) { l.addAll(circuit.montee().planche()); l.addAll(circuit.montee().composants); } else for (var c : composants) l.addAll(c.boites()); return boites = List.copyOf(l); }

    // --- la poser à plat, et trouver ses fils --------------------------------------------------------------------------------------------
    static Map<String, List<Broche>> broches(JsonObject o) {
        Map<String, List<Broche>> m = new LinkedHashMap<>();
        for (var e : o.entrySet()) {
            var p = Catalogue.PIECES.get(e.getKey()); if (p == null || p.mm() == null) throw new IllegalStateException("broches : composant inconnu « " + e.getKey() + " »"); List<Broche> l = new ArrayList<>(); JsonArray a = e.getValue().getAsJsonArray(); if (a.isEmpty() || a.size() > 32) throw new IllegalStateException("broches : de 1 à 32 par composant");
            for (JsonElement x : a) { JsonArray b = x.getAsJsonArray(); float[] v = new float[3]; for (int i = 0; i < 3; i++) { v[i] = b.get(i).getAsFloat(); if (!(v[i] >= 0 && v[i] <= p.mm()[i])) throw new IllegalStateException("broches : hors du composant « " + e.getKey() + " »"); } String n = b.get(3).getAsString(); if (!n.matches("[A-Za-z0-9+-]{1,8}")) throw new IllegalStateException("broches : nom « " + n + " »"); l.add(new Broche(v[0], v[1], v[2], n)); }
            m.put(e.getKey(), List.copyOf(l));
        }
        return Collections.unmodifiableMap(m);
    }
    /** Ce qui se brase là-dedans : les composants qui ont des broches, triés. Un aimant ou un plexi se met à la main. */
    static List<String> aBraser(Map<String, Integer> besoin, Map<String, List<Broche>> broches) { List<String> l = new ArrayList<>(); besoin.forEach((k, n) -> { if (broches.containsKey(k)) l.addAll(Collections.nCopies(n, k)); }); Collections.sort(l); return l; }
    /** null si elle se fait ; sinon pourquoi non. */
    static String refus(List<String> ids) { return ids.size() < 2 ? "Rien à relier" : ids.size() > COMPOSANTS_MAX ? COMPOSANTS_MAX + " composants au plus" : null; }
    /** Range les composants à plat et relie chaque patte à la puce (sans puce : au composant qui a le plus de pattes). */
    static Electronique de(List<String> liste, Map<String, List<Broche>> broches) {
        List<String> ids = liste.stream().sorted().toList(); String non = refus(ids); if (non != null) throw new IllegalStateException(non); List<Plan.Compo> c = ranger(ids); int[] mm = taille(c);
        int puce = -1; for (int i = 0; i < c.size(); i++) if (!c.get(i).piece().puce().isEmpty()) { puce = i; break; } if (puce < 0) for (int i = 0; i < c.size(); i++) if (puce < 0 || broches.getOrDefault(c.get(i).id(), List.of()).size() > broches.getOrDefault(c.get(puce).id(), List.of()).size()) puce = i;
        // une patte de la puce ne se brase que si un fil y arrive ; l'alimentation et le bus se partagent, un signal prend la suivante
        List<Broche> P = broches.getOrDefault(c.get(puce).id(), List.of()); if (P.isEmpty()) throw new IllegalStateException("broches : « " + c.get(puce).id() + " » n'en a pas"); int[] numero = new int[P.size()]; Arrays.fill(numero, -1); List<Point> l = new ArrayList<>(); int libre = 0, fil = 0;
        for (int i = 0; i < c.size(); i++) if (i != puce) for (Broche b : broches.getOrDefault(c.get(i).id(), List.of())) {
            int v = pareille(P, b.nom); if (v < 0 && b.nom.equals("3V3")) v = pareille(P, "5V"); if (v < 0 && b.nom.equals("5V")) v = pareille(P, "3V3");
            if (v < 0) { for (int k = 0; k < P.size() && v < 0; k++) { int q = (libre + k) % P.size(); if (signal(P.get(q).nom)) { v = q; libre = q + 1; } } if (v < 0) v = 0; }
            int couleur = switch (b.nom) { case "5V", "3V3" -> 0xE25C3E; case "GND" -> 0x4A5064; default -> FILS[fil++ % FILS.length]; };
            if (numero[v] < 0) { numero[v] = l.size(); l.add(point(c.get(puce), P.get(v), couleur, -1)); } l.add(point(c.get(i), b, couleur, numero[v]));
        }
        if (l.isEmpty() || l.size() > POINTS_MAX) throw new IllegalStateException(l.size() + " points, " + POINTS_MAX + " au plus"); return new Electronique(ids, c, mm, List.copyOf(l));
    }
    private static boolean signal(String n) { return !Set.of("5V", "3V3", "GND", "SDA", "SCL").contains(n); }
    private static int pareille(List<Broche> l, String n) { for (int i = 0; i < l.size(); i++) if (l.get(i).nom.equals(n)) return i; return -1; }
    private static Point point(Plan.Compo c, Broche b, int couleur, int vers) { return new Point(c.x() + b.x, b.y, c.z() + b.z, couleur, vers); }
    /** Des rangées, la puce d'abord, 10 mm entre deux pour les fils. Toujours pareil pour les mêmes composants. */
    private static List<Plan.Compo> ranger(List<String> ids) {
        List<String> l = new ArrayList<>(ids); l.sort(Comparator.comparing((String s) -> Catalogue.PIECES.get(s).puce().isEmpty()).thenComparing(s -> -Catalogue.PIECES.get(s).mm()[2]).thenComparing(s -> s)); double aire = 0; int large = 0; for (String s : l) { int[] m = Catalogue.PIECES.get(s).mm(); aire += (m[0] + 10) * (m[2] + 10); large = Math.max(large, m[0]); }
        int L = (int) Math.max(large, Math.sqrt(aire) * 1.35), x = 0, z = 0, h = 0; List<Plan.Compo> o = new ArrayList<>(); for (String s : l) { int[] m = Catalogue.PIECES.get(s).mm(); if (x > 0 && x + m[0] > L) { x = 0; z += h + 10; h = 0; } o.add(new Plan.Compo(s, x, 0, z, Rot.de(Direction.NORTH))); x += m[0] + 10; h = Math.max(h, m[2]); } return List.copyOf(o);
    }
    private static int[] taille(List<Plan.Compo> l) { int[] m = {1, 1, 1}; for (var c : l) for (int a = 0; a < 3; a++) m[a] = Math.max(m[a], c.max(a)); m[1] = Math.max(m[1], 10); if (m[0] > MM_MAX || m[2] > MM_MAX) throw new IllegalStateException("Trop grand pour le tapis"); return m; }

    // --- en données ------------------------------------------------------------------------------------------------------------------------
    static String id(List<String> ids) { return "nexus:elec-" + Univers.empreinte(String.join(",", ids).getBytes(StandardCharsets.UTF_8)).substring(0, 16); }
    public String id() { return id(ids); }
    public JsonObject json() {
        JsonObject o = new JsonObject(); if (carte != null) { o.addProperty("carte", carte); return o; } o.addProperty("electronique", 1); JsonArray c = new JsonArray(), l = new JsonArray(); ids.forEach(c::add); o.add("composants", c);
        for (Point p : points) { JsonArray a = new JsonArray(); a.add(p.x); a.add(p.y); a.add(p.z); a.add(p.couleur); a.add(p.vers); l.add(a); } o.add("points", l); return o;
    }
    /** Rien n'est cru : les places sont recalculées, les points bornés. */
    static Electronique lire(JsonObject o) {
        try {
            if (o.get("electronique").getAsInt() != 1) throw new IllegalStateException("ce mod lit l'électronique version 1"); List<String> ids = new ArrayList<>(); for (JsonElement e : Univers.liste(o, "composants")) { String s = e.getAsString(); var p = Catalogue.PIECES.get(s); if (p == null || p.mm() == null || ids.size() >= COMPOSANTS_MAX) throw new IllegalStateException("composant inconnu, ou trop"); ids.add(s); }
            Collections.sort(ids); String non = refus(ids); if (non != null) throw new IllegalStateException(non); var c = ranger(ids); int[] mm = taille(c); List<Point> l = new ArrayList<>(); JsonArray P = Univers.liste(o, "points"); if (P.isEmpty() || P.size() > POINTS_MAX) throw new IllegalStateException("points");
            for (JsonElement e : P) { JsonArray a = e.getAsJsonArray(); float[] v = new float[3]; for (int i = 0; i < 3; i++) { v[i] = a.get(i).getAsFloat(); if (!(v[i] >= 0 && v[i] <= mm[i])) throw new IllegalStateException("un point est dehors"); } int k = a.get(4).getAsInt(); if (k < -1 || k >= P.size()) throw new IllegalStateException("un fil va vers rien"); l.add(new Point(v[0], v[1], v[2], a.get(3).getAsInt() & 0xFFFFFF, k)); }
            return new Electronique(List.copyOf(ids), c, mm, List.copyOf(l));
        } catch (NullPointerException | NumberFormatException | UnsupportedOperationException | ClassCastException | IndexOutOfBoundsException e) { throw new IllegalStateException("électronique illisible", e); }
    }
    private static final Map<String, Electronique> LUES = Collections.synchronizedMap(new LinkedHashMap<>(16, .75f, true) { @Override protected boolean removeEldestEntry(Map.Entry<String, Electronique> e) { return size() > 64; } });
    /** null : illisible. */
    public static Electronique deTexte(String s) { Electronique e = LUES.get(s); if (e != null) return e; try { JsonObject o = JsonParser.parseString(s).getAsJsonObject(); if (o.has("carte")) return carte(o.get("carte").getAsString()); e = lire(o); LUES.put(s, e); return e; } catch (RuntimeException x) { return null; } }

    // --- la pièce qui sort du tapis ---------------------------------------------------------------------------------------------------------
    static boolean est(Univers.Def d) { return d.brut().has("electronique"); }
    /** Les brins d'un fil, en mm : il monte, file, tourne, redescend. Chacun à sa hauteur : ils ne se confondent pas. */
    public List<float[]> fil(int n) {
        Point a = points.get(n); if (a.vers < 0) return List.of(); Point b = points.get(a.vers); float h = Math.min(mm[1] - .8f, 5 + n * 7 % 11 * .4f), e = .45f; h = Math.max(h, Math.max(a.y, b.y) + .5f); List<float[]> l = new ArrayList<>(); l.add(new float[]{a.x - e, a.y, a.z - e, a.x + e, h, a.z + e}); l.add(new float[]{Math.min(a.x, b.x) - e, h, a.z - e, Math.max(a.x, b.x) + e, h + .8f, a.z + e});
        l.add(new float[]{b.x - e, h, Math.min(a.z, b.z) - e, b.x + e, h + .8f, Math.max(a.z, b.z) + e}); l.add(new float[]{b.x - e, b.y, b.z - e, b.x + e, h, b.z + e}); return l;
    }
    static JsonObject piece(JsonObject brut) {
        Electronique x = lire(brut); JsonObject o = new JsonObject(); JsonArray t = new JsonArray(), e = new JsonArray(), l = new JsonArray(); for (int m : x.mm) t.add(m); e.add("electronique"); o.addProperty("nom", x.nom()); o.addProperty("etat", "idee"); o.add("mm", t); o.add("etiquettes", e); o.addProperty("puce", "non"); o.addProperty("effet", x.points.size() + " points brasés. Avec sa coque, elle devient un bion.");
        List<float[]> b = new ArrayList<>(); int fils = 0; for (Point p : x.points) fils += p.vers < 0 ? 1 : 5; int par = 40; while (par > 1 && fils + nombre(x, par) > Univers.BOITES_MAX) par--;
        for (var c : x.composants) { var v = c.boites(); for (float[] q : v.subList(0, Math.min(par, v.size()))) b.add(q); } for (Point p : x.points) b.add(new float[]{p.x - 1.1f, p.y, p.z - 1.1f, p.x + 1.1f, p.y + .9f, p.z + 1.1f, 0xDFE6F2, 0});
        for (int i = 0; i < x.points.size(); i++) for (float[] f : x.fil(i)) { float[] g = Arrays.copyOf(f, 8); g[6] = x.points.get(i).couleur; b.add(g); }
        for (float[] q : b.subList(0, Math.min(b.size(), Univers.BOITES_MAX))) { JsonArray a = new JsonArray(); for (int i = 0; i < 6; i++) a.add(Math.round(Math.clamp(q[i], 0, x.mm[i % 3]) * 10) / 10f); a.add(String.format("#%06x", (int) q[6])); a.add((int) q[7]); if (a.get(0).getAsFloat() < a.get(3).getAsFloat() && a.get(1).getAsFloat() < a.get(4).getAsFloat() && a.get(2).getAsFloat() < a.get(5).getAsFloat()) l.add(a); }
        o.add("boites", l); o.add("electronique", x.json()); return o;
    }
    private static int nombre(Electronique x, int par) { int n = 0; for (var c : x.composants) n += Math.min(par, Math.max(1, c.piece().vue().size())); return n; }
    String nom() { return "Électronique : " + texte(ids); }
    /** « XIAO ESP32-S3, 2 Micro KY-037 » */
    public static String texte(List<String> ids) { Map<String, Integer> m = new LinkedHashMap<>(); for (String s : ids) m.merge(s, 1, Integer::sum); StringJoiner j = new StringJoiner(", "); m.forEach((k, n) -> { var p = Catalogue.PIECES.get(k); j.add((n > 1 ? n + " " : "") + (p == null ? k : p.nom())); }); return j.toString(); }
    /** Ce monde sait la dessiner. Rend son nom. */
    static String inscrire(Electronique x) {
        String k = x.id(); if (Univers.connue(k) != null) return k; JsonObject o = new JsonObject(); o.add("electronique", x.json()); var d = Univers.def(k, o); Univers.apprendre(k, d); Plans.ecrire(k, d); Plans.dire(k, d); return k;
    }
    ItemStack objet() { if (carte != null) return CadreBE.objet(Circuit.finie(carte)); ItemStack s = CadreBE.objet(inscrire(this)); var t = new net.minecraft.nbt.CompoundTag(); var r = new net.minecraft.nbt.CompoundTag(); r.putString("elec", String.join(",", ids)); t.put("r", r); s.set(Registre.DONNEES.get(), CustomData.of(t)); return s; }
    /** Les composants de cet objet s'il est une électronique, sinon rien. Son nom prouve son contenu. */
    public static List<String> dans(ItemStack s) { if (!s.is(Registre.PIECE.get())) return List.of(); String k = s.getOrDefault(Registre.ID_PIECE.get(), ""); if (Circuit.brasee(k) && Univers.ici(k) && Ouvrage.de(k) instanceof Ouvrage w) return w.utiles(); if (Circuit.brasee(k)) { Electronique c = !Univers.ici(k) ? null : carte(Circuit.nue(k)); return c == null ? List.of() : c.ids; } if (!k.startsWith("nexus:elec-")) return List.of(); String e = Paquet.de(s).copyTag().getCompound("r").getString("elec"); if (e.isEmpty()) return List.of(); List<String> l = List.of(e.split(",")); return Univers.base(k).equals(id(l)) && l.stream().allMatch(Catalogue.PIECES::containsKey) ? l : List.of(); }
}
