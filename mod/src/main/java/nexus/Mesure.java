package nexus;

import java.util.*;

/**
 * Ce que fait vraiment un circuit libre : son cuivre, ses soudures et ses fils donnent des nœuds ; des sources, des résistances et des diodes donnent des volts.
 * Un calcul en courant continu, volontairement simple : ni longueur ni largeur des pistes, ni fréquence, ni condensateur, ni chaleur. Rien d'autre ne dit si un composant marche.
 */
public final class Mesure {
    /** ok : il fait son travail. mot : ce qui lui manque, ou ce qu'il fait. pilote : une puce le commande (ou le lit). chaud : il fume. */
    public record Etat(boolean ok, String mot, boolean pilote, boolean chaud) {}
    private static final double GMIN = 1e-9, DIODE = .7, LED = 1.9;
    /** Une branche entre deux nœuds. seuil < 0 : une résistance, sinon une diode. compo : à qui elle est. */
    private static final class Branche { final int a, b, compo; final double r, seuil; boolean passe; double i; Branche(int a, int b, double r, double seuil, int compo) { this.a = a; this.b = b; this.r = r; this.seuil = seuil; this.compo = compo; } }
    /** a = b + v, à travers r ; au-delà de max, elle se coupe. regle : le régulateur d'une puce, qui suit son 5V. */
    private static final class Source { final int a, b, compo, regle; double v; final double r, max; double i; Source(int a, int b, double v, double r, double max, int compo, int regle) { this.a = a; this.b = b; this.v = v; this.r = r; this.max = max; this.compo = compo; this.regle = regle; } }
    /** collecteur, base, émetteur. */
    private static final class Trans { final int c, b, e, compo; boolean passe; Trans(int c, int b, int e, int compo) { this.c = c; this.b = b; this.e = e; this.compo = compo; } }

    private final Ouvrage w; private final int[] debut; private final int[] r; private final int P, N; private final Set<Integer> appuyes;
    public final List<Etat> etats = new ArrayList<>(); /** D'où vient le courant : "" : de nulle part. */ public String source = ""; /** Pourquoi l'alimentation s'est coupée ; null : tout va bien. */ public String court; /** Ce qui fume : les nœuds en cause. */ public final Set<Integer> rouges = new HashSet<>(); /** Ce qu'il faut savoir et qui n'empêche rien. */ public final List<String> notes = new ArrayList<>();
    /** Sans puce : "bouton" (il s'allume quand on appuie), "toujours", ou "" ; avec une puce qui marche, son programme décide. */ public String direct = ""; public boolean puce; /** Ce qui brille ou sonne là, maintenant, sans que la puce s'en mêle. */ public Set<Integer> actifs = Set.of(); private double[] v; private double courant;

    public Mesure(Ouvrage w, Set<Integer> appuyes) {
        this.w = w; this.appuyes = appuyes; P = w.pastilles(); int n = w.composants.size(); debut = new int[n + 1]; int k = P; for (int i = 0; i < n; i++) { debut[i] = k; k += Trace.EMPREINTES.get(w.composants.get(i).id()).size(); } debut[n] = k; N = k + 1; r = new int[N]; for (int i = 0; i < N; i++) r[i] = i;
        if (P > 0) { int[] c = w.socle().reseaux(); for (int i = 0; i < P; i++) unir(i, c[i]); } boolean plan = w.carte != null && w.carte.genre() == Ouvrage.CUIVRE;
        for (int i = 0; i < n; i++) for (int j = 0; j < debut[i + 1] - debut[i]; j++) { int l = w.lieu(i, j); if (!w.soudes.contains(l)) continue; if (l < P) unir(debut[i] + j, l); else if (plan && w.composants.get(i).sur() && !w.composants.get(i).dos()) unir(debut[i] + j, N - 1); }
        for (var f : w.fils) if (w.soudes.contains(f.a()) && w.soudes.contains(f.b())) unir(brut(f.a()), brut(f.b())); for (int[] p : w.ponts) unir(p[0], p[1]);
        for (int i = 0; i < N; i++) r[i] = Trace.racine(r, i); juger();
    }
    private void unir(int a, int b) { r[Trace.racine(r, a)] = Trace.racine(r, b); }
    private int brut(int lieu) { return lieu < Ouvrage.PATTE ? lieu : lieu >= Ouvrage.NU ? N - 1 : debut[(lieu - Ouvrage.PATTE) / 64] + (lieu - Ouvrage.PATTE) % 64; }
    /** Le nœud de ce lieu : même numéro = même cuivre. */ public int noeud(int lieu) { return r[brut(lieu)]; }
    /** Le nœud de cette patte, soudée ou pas. */ public int noeud(int compo, int patte) { return patte(compo, patte); }
    private int patte(int compo, int k) { return r[debut[compo] + k]; }
    private List<Trace.Empreinte> pattes(int i) { return Trace.EMPREINTES.get(w.composants.get(i).id()); }
    /** Le nœud de cette patte, par son nom ; -1 : il n'en a pas. */
    private int patte(int compo, String nom) { var l = pattes(compo); for (int k = 0; k < l.size(); k++) if (l.get(k).nom().equals(nom)) return patte(compo, k); return -1; }
    private String nom(int i) { return Catalogue.PIECES.get(w.composants.get(i).id()).nom(); }
    private String id(int i) { return w.composants.get(i).id(); }
    private boolean estPuce(int i) { return !Catalogue.PIECES.get(id(i)).puce().isEmpty(); }
    private static boolean prise(String k) { return k.equals("connecteur") || k.equals("pogo") || k.equals("barrette_m") || k.equals("barrette_f"); }
    private static boolean passif(String k) { return Ouvrage.PASSIFS.contains(k); }

    // --- le montage électrique ------------------------------------------------------------------------------------------------------------------------
    private List<Branche> branches; private List<Source> sources; private List<Trans> trans;
    private void br(int a, int b, double ohms, int compo) { if (a != b) branches.add(new Branche(a, b, ohms, -1, compo)); }
    private void diode(int a, int b, double seuil, double ohms, int compo) { if (a != b) branches.add(new Branche(a, b, ohms, seuil, compo)); }
    /** alim : les sources branchées ; sinon le circuit seul, pour l'ohmmètre. */
    private void monter(boolean alim, Set<Integer> appui) {
        branches = new ArrayList<>(); sources = new ArrayList<>(); trans = new ArrayList<>(); int n = w.composants.size(); boolean pile = false; for (int i = 0; i < n; i++) pile |= id(i).equals("batterie"); boolean usb = false; if (!pile) for (int i = 0; i < n; i++) usb |= estPuce(i); boolean fait = false;
        for (int i = 0; i < n; i++) { String k = id(i); int v5 = patte(i, "5V"), v3 = patte(i, "3V3"), g = patte(i, "GND");
            switch (k) {
                case "resistance" -> br(patte(i, 0), patte(i, 1), Math.max(.5, w.composants.get(i).v()), i); case "potentiometre" -> { double p = w.composants.get(i).v() / 100.0; br(patte(i, 0), patte(i, 1), Math.max(20, 10_000 * p), i); br(patte(i, 1), patte(i, 2), Math.max(20, 10_000 * (1 - p)), i); }
                case "led_5" -> diode(patte(i, 0), patte(i, 1), LED, 8, i); case "led_rgb" -> { diode(patte(i, "R"), g, LED, 8, i); diode(patte(i, "G"), g, 2.6, 10, i); diode(patte(i, "B"), g, 2.7, 10, i); } case "diode" -> diode(patte(i, 0), patte(i, 1), DIODE, .2, i);
                case "transistor" -> { diode(patte(i, 1), patte(i, 2), DIODE, 10, i); trans.add(new Trans(patte(i, 0), patte(i, 1), patte(i, 2), i)); } case "bouton" -> { if (appui.contains(i)) br(patte(i, 0), patte(i, 1), .1, i); } case "buzzer" -> br(patte(i, 0), patte(i, 1), 120, i);
                case "batterie" -> { if (alim) { sources.add(new Source(v5, g, 3.7, .15, 1.5, i, -1)); source = "la batterie"; } } case "condo", "barrette" -> {}
                default -> {
                    if (prise(k)) { if (alim && !pile && !usb && !fait && v5 >= 0 && v5 != g) { sources.add(new Source(v5, g, 5, .1, 1.5, i, -1)); source = "le connecteur"; fait = true; } else if (alim && !pile && !usb && v5 == g && !fait) { sources.add(new Source(v5, g, 5, .1, 1.5, i, -1)); source = "le connecteur"; fait = true; } break; }
                    if (estPuce(i)) { if (alim && usb && !fait) { sources.add(new Source(v5, g, 5, .15, .9, i, -1)); source = "l'USB de la puce"; fait = true; } if (alim) sources.add(new Source(v3, g, 0, .4, .7, i, v5)); br(v5, g, 60, i); if (v3 >= 0) { diode(g, v3, DIODE, 1, i); } if (v5 >= 0) diode(g, v5, DIODE, 1, i); for (int q = 0; q < pattes(i).size(); q++) if (broche(pattes(i).get(q).nom())) diode(g, patte(i, q), DIODE, 30, i); break; }
                    int plus = v5 >= 0 ? v5 : v3; if (plus >= 0 && g >= 0) { br(plus, g, 330, i); diode(g, plus, DIODE, 1, i); } } } }
    }
    /** Une broche de puce qu'un programme peut lire ou commander. */ private static boolean broche(String n) { return !n.equals("5V") && !n.equals("3V3") && !n.equals("GND"); }
    /** Résout le montage : les volts de chaque nœud, le courant de chaque branche. plus : une source de plus, à une seule patte près de b. */
    private double[] resoudre() {
        // seulement les nœuds où quelque chose est branché
        int[] num = new int[N]; Arrays.fill(num, -1); List<Integer> l = new ArrayList<>(); java.util.function.IntConsumer voir = k -> { if (k >= 0 && num[k] < 0) { num[k] = l.size(); l.add(k); } }; for (var b : branches) { voir.accept(b.a); voir.accept(b.b); } for (var s : sources) { voir.accept(s.a); voir.accept(s.b); if (s.regle >= 0) voir.accept(s.regle); } for (var t : trans) { voir.accept(t.c); voir.accept(t.b); voir.accept(t.e); }
        double[] o = new double[N]; int n = l.size(); if (n == 0) return o; int masse = sources.isEmpty() ? 0 : num[sources.get(0).b]; for (var b : branches) b.passe = false; for (var t : trans) t.passe = false; double[] x = new double[n];
        for (int tour = 0; tour < 40; tour++) {
            double[][] m = new double[n][n + 1]; for (int i = 0; i < n; i++) m[i][i] = GMIN; m[masse][masse] += 1e3;
            for (var b : branches) if (b.seuil < 0 || b.passe) { double g = 1 / b.r, i = b.seuil < 0 ? 0 : b.seuil * g; poser(m, num[b.a], num[b.b], g, i); } for (var t : trans) if (t.passe && t.c != t.e) poser(m, num[t.c], num[t.e], .5, 0);
            for (var s : sources) if (s.a != s.b && s.v > 0) poser(m, num[s.a], num[s.b], 1 / s.r, s.v / s.r); gauss(m, x); boolean change = false;
            for (var b : branches) { double d = x[num[b.a]] - x[num[b.b]]; if (b.seuil < 0) b.i = d / b.r; else { boolean p = d > b.seuil; b.i = p ? (d - b.seuil) / b.r : 0; if (p != b.passe) { b.passe = p; change = true; } } }
            for (var t : trans) { double ib = 0; for (var b : branches) if (b.compo == t.compo) ib = b.i; boolean p = ib > 5e-5; if (p != t.passe) { t.passe = p; change = true; } }
            for (var s : sources) { double d = x[num[s.a]] - x[num[s.b]]; if (s.regle >= 0) { double e = x[num[s.regle]] - x[num[s.b]], c = e < 2.5 ? 0 : Math.min(3.3, e - .1); if (Math.abs(c - s.v) > .02) { s.v = c; change = true; } } s.i = s.a == s.b ? s.v / s.r : s.v <= 0 ? 0 : (s.v - d) / s.r; } if (!change) break;
        }
        for (int i = 0; i < n; i++) o[l.get(i)] = x[i]; return o;
    }
    /** Une conductance entre a et b, et un courant qui pousse vers a. */ private static void poser(double[][] m, int a, int b, double g, double i) { int n = m.length; if (a == b) return; m[a][a] += g; m[b][b] += g; m[a][b] -= g; m[b][a] -= g; m[a][n] += i; m[b][n] -= i; }
    private static void gauss(double[][] m, double[] x) {
        int n = m.length; for (int c = 0; c < n; c++) { int p = c; for (int i = c + 1; i < n; i++) if (Math.abs(m[i][c]) > Math.abs(m[p][c])) p = i; double[] t = m[c]; m[c] = m[p]; m[p] = t; if (Math.abs(m[c][c]) < 1e-15) continue; for (int i = c + 1; i < n; i++) { double f = m[i][c] / m[c][c]; if (f != 0) for (int k = c; k <= n; k++) m[i][k] -= f * m[c][k]; } }
        for (int i = n - 1; i >= 0; i--) { double s = m[i][n]; for (int k = i + 1; k < n; k++) s -= m[i][k] * x[k]; x[i] = Math.abs(m[i][i]) < 1e-15 ? 0 : s / m[i][i]; }
    }

    // --- ce qui marche ----------------------------------------------------------------------------------------------------------------------------------
    /** Les lampes allumées et les buzzers qui sonnent, là, maintenant. */
    private Set<Integer> actifs() { Set<Integer> l = new HashSet<>(); for (var b : branches) { String k = id(b.compo); if ((k.equals("led_5") || k.equals("led_rgb")) && b.i > 3e-4 || k.equals("buzzer") && Math.abs(b.i) > 4e-3) l.add(b.compo); } return l; }
    private boolean trop() { for (var s : sources) if (s.i > s.max) return true; return false; }
    private void juger() {
        int n = w.composants.size(); if (n == 0) return; monter(true, appuyes); v = resoudre(); for (var s : sources) if (s.regle < 0) courant += s.i; String[] mots = new String[n]; boolean[] ok = new boolean[n], pilote = new boolean[n], chaud = new boolean[n];
        for (var s : sources) if (s.i > s.max) { court = coupable(s, chaud); break; }
        if (court == null) { // un court-circuit qui n'arrive qu'en appuyant se dit aussi
            for (var b : branches) { String k = id(b.compo); double max = k.equals("led_5") || k.equals("led_rgb") ? .06 : k.equals("diode") ? 1.2 : 9; if (b.i > max) { chaud[b.compo] = true; mots[b.compo] = "Trop de courant : ajoute une résistance"; } else if (k.equals("resistance") && b.i * b.i * b.r > .5) { chaud[b.compo] = true; mots[b.compo] = "Elle chauffe : prends plus d'ohms"; } } }
        // les pattes en l'air d'abord : c'est presque toujours ça
        for (int i = 0; i < n; i++) if (mots[i] == null) { StringJoiner j = new StringJoiner(", "); int libres = 0; for (int k = 0; k < pattes(i).size(); k++) if (!w.soudes.contains(w.lieu(i, k)) && !pattes(i).get(k).nom().equals("DOUT") && !(estPuce(i) && !Set.of("5V", "GND").contains(pattes(i).get(k).nom()))) { j.add(pattes(i).get(k).nom()); libres++; } if (libres > 0 && !(estPuce(i) && source.startsWith("l'USB")) && !id(i).startsWith("barrette")) mots[i] = (libres > 1 ? "Pas soudées : " : "Pas soudée : ") + j; }
        if (court != null) { for (int i = 0; i < n; i++) etats.add(new Etat(false, chaud[i] ? court : mots[i] != null ? mots[i] : "Plus de courant", false, chaud[i])); return; }
        if (sources.isEmpty() || source.isEmpty()) { for (int i = 0; i < n; i++) etats.add(new Etat(false, mots[i] != null ? mots[i] : "Rien ne l'alimente : il faut une batterie, une puce ou un connecteur", false, false)); return; }
        // les puces, puis tout ce qui a besoin de volts
        boolean[] vif = new boolean[n]; int[] puces = new int[n]; int np = 0;
        for (int i = 0; i < n; i++) { String k = id(i); if (passif(k) && !estPuce(i) || Set.of("led_5", "led_rgb", "bouton", "buzzer", "batterie").contains(k) || prise(k)) continue; int v5 = patte(i, "5V"), v3 = patte(i, "3V3"), g = patte(i, "GND"); double a = v5 < 0 ? 0 : v[v5] - v[g], b = v3 < 0 ? 0 : v[v3] - v[g], m = Math.max(a, b); vif[i] = m > 2.9;
            if (estPuce(i)) { vif[i] = b > 2.9; if (vif[i]) puces[np++] = i; else if (mots[i] == null) mots[i] = m < -.3 ? "Branchée à l'envers" : "Pas de courant"; } else if (!vif[i] && mots[i] == null) mots[i] = m < -.3 ? "+ et GND inversés" : "Pas de courant"; else if (vif[i] && v5 < 0 && b > 3.9) notes.add(nom(i) + " reçoit " + volts(b) + " sur sa patte 3V3"); }
        puce = np > 0; Map<Integer, List<int[]>> broches = new HashMap<>(); for (int q = 0; q < np; q++) for (int k = 0; k < pattes(puces[q]).size(); k++) if (broche(pattes(puces[q]).get(k).nom()) && relie(debut[puces[q]] + k)) broches.computeIfAbsent(patte(puces[q], k), x -> new ArrayList<>()).add(new int[]{puces[q], k});
        for (var e : broches.entrySet()) { double t = v[e.getKey()] - v[patte(e.getValue().get(0)[0], "GND")]; if (t > 3.9) notes.add(volts(t) + " sur " + pattes(e.getValue().get(0)[0]).get(e.getValue().get(0)[1]).nom() + " : une vraie puce n'aime que 3,3 V"); }
        // qui est au bout de chaque broche : une sortie ne parle pas en même temps qu'une autre
        Map<Integer, Integer> parlent = new HashMap<>(); for (int i = 0; i < n; i++) for (int k = 0; k < pattes(i).size(); k++) if (sortie(i, pattes(i).get(k).nom())) parlent.merge(patte(i, k), 1, Integer::sum);
        for (int q = 0; q < np; q++) { ok[puces[q]] = pilote[puces[q]] = mots[puces[q]] == null; if (ok[puces[q]]) mots[puces[q]] = "Allumée, " + volts(v[patte(puces[q], "3V3")] - v[patte(puces[q], "GND")]); }
        double[] base = v; Set<Integer> repos = actifs();
        for (int i = 0; i < n; i++) if (vif[i] && !estPuce(i) && mots[i] == null) mots[i] = signal(i, broches, parlent, puces, np); // null : tout arrive
        for (int i = 0; i < n; i++) if (vif[i] && !estPuce(i) && mots[i] == null) { ok[i] = pilote[i] = true; mots[i] = "Marche"; }
        // une LED adressable passe son signal à la suivante
        for (boolean encore = true; encore; ) { encore = false; for (int i = 0; i < n; i++) if (vif[i] && !ok[i] && patte(i, "DIN") >= 0) for (int k = 0; k < n; k++) if (ok[k] && patte(k, "DOUT") == patte(i, "DIN") && patte(i, "DIN") >= 0) { ok[i] = pilote[i] = encore = true; mots[i] = "Marche, à la suite"; break; } }
        // chaque broche de la puce essaie : que s'allume-t-il quand elle passe à 1, à 0 ?
        Set<Integer> vus = new HashSet<>(); int essais = 0; for (var e : broches.entrySet()) { if (!agit(e.getKey()) || essais++ >= 24) continue; int g = patte(e.getValue().get(0)[0], "GND"); if (e.getKey() == g) continue; Set<Integer> haut, bas; monter(true, appuyes); Source s = new Source(e.getKey(), g, 3.3, 40, .05, e.getValue().get(0)[0], -1); sources.add(s); resoudre(); haut = actifs(); double force = 0; for (var b : branches) if (haut.contains(b.compo)) force = Math.max(force, b.i); if (force > .02) for (int k : haut) if (id(k).startsWith("led_") && vus.add(k)) notes.add(nom(k) + " : une résistance de 220 Ω la protégerait"); monter(true, appuyes); br(e.getKey(), g, 40, e.getValue().get(0)[0]); resoudre(); bas = actifs(); for (int k = 0; k < n; k++) if (haut.contains(k) != bas.contains(k) && !chaud[k] && (id(k).startsWith("led_") || id(k).equals("buzzer"))) { ok[k] = pilote[k] = true; mots[k] = "Commandé" + (id(k).startsWith("led") ? "e" : "") + " par " + pattes(e.getValue().get(0)[0]).get(e.getValue().get(0)[1]).nom(); } }
        // chaque bouton : change-t-il ce que lit une broche, ou ce qui est allumé ?
        Set<Integer> appui = new HashSet<>(); essais = 0;
        for (int i = 0; i < n; i++) if (id(i).equals("bouton")) { if (essais++ >= 8) break; Set<Integer> un = new HashSet<>(appuyes); un.add(i); Set<Integer> zero = new HashSet<>(appuyes); zero.remove(i); String lit = null; for (boolean tirage : new boolean[]{true, false}) { if (np == 0 || lit != null) break; double[] a = lire(zero, broches, tirage), b = lire(un, broches, tirage); if (trop()) { mots[i] = "Appuyer fait un court-circuit"; chaud[i] = true; break; } for (var e : broches.entrySet()) { double g = patte(e.getValue().get(0)[0], "GND"); if (a[e.getKey()] - a[(int) g] > 2 != b[e.getKey()] - b[(int) g] > 2) lit = pattes(e.getValue().get(0)[0]).get(e.getValue().get(0)[1]).nom(); } }
            if (lit != null) { ok[i] = pilote[i] = true; mots[i] = "Lu par " + lit; continue; } if (chaud[i]) continue; monter(true, zero); resoudre(); Set<Integer> a = actifs(); monter(true, un); resoudre(); if (trop()) { mots[i] = "Appuyer fait un court-circuit"; chaud[i] = true; continue; } Set<Integer> b = actifs(); if (!a.equals(b)) { ok[i] = true; mots[i] = "Il coupe ou passe le courant"; for (int k : b) if (!a.contains(k)) appui.add(k); } else if (mots[i] == null) mots[i] = np > 0 ? "Aucune broche ne le voit" : "Appuyer ne change rien"; }
        for (int i = 0; i < n; i++) { String k = id(i); if (ok[i] || chaud[i]) continue; if (k.startsWith("led_") || k.equals("buzzer")) { boolean led = !k.equals("buzzer"); if (repos.contains(i)) { ok[i] = true; mots[i] = led ? "Toujours allumée" : "Il sonne toujours"; } else if (appui.contains(i)) { ok[i] = true; mots[i] = led ? "S'allume quand on appuie" : "Sonne quand on appuie"; } else if (mots[i] == null) mots[i] = led && envers(i, base) ? "À l'envers : retourne-la" : np > 0 ? "Aucune broche ne le commande" : "Pas de courant"; } }
        v = base; monter(true, appuyes); v = resoudre(); actifs = actifs(); boolean lampe = false, touche = false; for (int i = 0; i < n; i++) if (ok[i] && !pilote[i] && Set.of("lumiere", "note").contains(Catalogue.PIECES.get(id(i)).fait())) if (repos.contains(i)) lampe = true; else touche = true; if (np == 0) direct = touche ? "bouton" : lampe ? "toujours" : "";
        for (int i = 0; i < n; i++) if (!ok[i]) { String k = id(i);
            if (k.equals("batterie")) { if (mots[i] == null) { ok[i] = true; mots[i] = volts(v[patte(i, "5V")] - v[patte(i, "GND")]) + ", " + milli(sources, i); } }
            else if (prise(k)) { boolean data = broches.containsKey(patte(i, "DATA")), plus = nourrit(i, patte(i, "5V")), g = nourrit(i, patte(i, "GND")); if (mots[i] == null || k.startsWith("barrette")) { ok[i] = plus && g && (data || np == 0); pilote[i] = ok[i] && data; mots[i] = !plus && !g ? "Relié à rien" : !plus ? "Son 5V ne va nulle part" : !g ? "Son GND ne va nulle part" : data ? "Marche" : np == 0 ? "Il amène le courant" : "DATA ne va à aucune broche : il n'amène que le courant"; } }
            else if (passif(k) && mots[i] == null) { double c = 0; for (var b : branches) if (b.compo == i) c = Math.max(c, Math.abs(b.i)); boolean fil = k.equals("condo") || k.equals("barrette"); ok[i] = fil || c > 1e-6 || sert(i); mots[i] = fil ? k.equals("condo") ? "Il lisse le courant (pas simulé)" : "Des broches pour brancher un fil" : c > 1e-6 ? amperes(c) : ok[i] ? "Sert quand le courant passe" : "Rien ne la traverse"; } }
        for (int i = 0; i < n; i++) etats.add(new Etat(ok[i], mots[i] == null ? "" : mots[i], pilote[i], chaud[i]));
    }
    /** Les volts partout, chaque broche tirée vers le haut ou vers le bas comme le fait une puce qui lit. */
    private double[] lire(Set<Integer> appui, Map<Integer, List<int[]>> broches, boolean haut) { monter(true, appui); for (var e : broches.entrySet()) { int p = e.getValue().get(0)[0]; int vers = patte(p, haut ? "3V3" : "GND"); if (vers >= 0) br(e.getKey(), vers, 45_000, p); } return resoudre(); }
    /** Ce fil-là a-t-il quelqu'un d'autre au bout ? */ private boolean relie(int k) { int c = 0; for (int i = P; i < N - 1; i++) if (r[i] == r[k]) c++; return c > 1; }
    /** Ce composant est-il relié à un autre par là ? */ private boolean nourrit(int compo, int noeud) { for (int i = 0; i < w.composants.size(); i++) if (i != compo) for (int k = 0; k < pattes(i).size(); k++) if (patte(i, k) == noeud) return true; return false; }
    /** Ce nœud touche-t-il autre chose que des entrées ? */ private boolean agit(int noeud) { for (int i = 0; i < w.composants.size(); i++) if (Set.of("led_5", "led_rgb", "buzzer", "resistance", "transistor", "diode", "potentiometre").contains(id(i))) for (int k = 0; k < pattes(i).size(); k++) if (patte(i, k) == noeud) return true; return false; }
    private boolean sert(int i) { boolean tout = true; for (int k = 0; k < pattes(i).size(); k++) tout &= relie(debut[i] + k); return tout; }
    private boolean envers(int i, double[] b) { return patte(i, 0) != patte(i, 1) && b[patte(i, id(i).equals("led_rgb") ? 1 : 1)] - b[patte(i, 0)] > 1; }
    private boolean sortie(int i, String n) { return !estPuce(i) && !id(i).equals("buzzer") && (n.equals("OUT") || n.equals("DATA") && id(i).equals("radio_rx")); }
    /** Ce qui manque aux signaux de ce module ; null : chacun arrive sur sa broche. */
    private String signal(int i, Map<Integer, List<int[]>> broches, Map<Integer, Integer> parlent, int[] puces, int np) {
        if (np == 0) return "Il a du courant, mais il lui faut une puce"; Set<Integer> pris = new HashSet<>();
        for (int k = 0; k < pattes(i).size(); k++) { String s = pattes(i).get(k).nom(); if (s.equals("5V") || s.equals("3V3") || s.equals("GND") || s.equals("DOUT")) continue; int m = patte(i, k);
            if (s.equals("SDA") || s.equals("SCL")) { boolean bon = false, inverse = false; for (int q = 0; q < np; q++) { bon |= patte(puces[q], s) == m; inverse |= patte(puces[q], s.equals("SDA") ? "SCL" : "SDA") == m; } if (inverse) return "SDA et SCL inversés"; if (!bon) return s + " n'arrive pas sur " + s + " de la puce"; continue; }
            if (!broches.containsKey(m)) return s + " n'arrive à aucune broche"; if (!pris.add(m)) return "Deux signaux sur la même broche"; if (parlent.getOrDefault(m, 0) > (sortie(i, s) ? 1 : 0)) return "Deux sorties sur la même broche"; } return null;
    }
    /** Pourquoi ça chauffe, en peu de mots. */
    private String coupable(Source s, boolean[] chaud) {
        String d = s.regle >= 0 ? "3V3" : "le +"; if (s.a == s.b) { rouges.add(s.a); chaud[s.compo] = true; return "Court-circuit : " + d + " et GND se touchent"; } Branche pire = null; for (var b : branches) if (b.compo != s.compo && b.a != b.b && (pire == null || b.i * b.i * b.r > pire.i * pire.i * pire.r)) pire = b; Branche soi = null; for (var b : branches) if (b.compo == s.compo && b.seuil >= 0 && b.i > .3) soi = b;
        for (var t : trans) if (t.passe && Math.abs(v[t.c] - v[t.e]) / 2 > .5) { chaud[t.compo] = true; rouges.add(t.c); rouges.add(t.e); return "Court-circuit par " + nom(t.compo) + " : il lui faut une charge"; }
        if (pire == null || pire.i < .2) pire = soi == null ? pire : soi; if (pire == null) return "Court-circuit"; chaud[pire.compo] = true; rouges.add(pire.a); rouges.add(pire.b); return "Court-circuit : " + nom(pire.compo) + (pire.seuil == DIODE && !id(pire.compo).equals("diode") && !id(pire.compo).equals("transistor") ? " est à l'envers" : id(pire.compo).equals("bouton") ? " relie + et GND" : " laisse tout passer");
    }

    // --- le multimètre ------------------------------------------------------------------------------------------------------------------------------------
    public static String volts(double x) { return String.format(Locale.FRANCE, "%.1f V", Math.abs(x) < .05 ? 0 : x); }
    static String amperes(double x) { return x >= .001 ? String.format(Locale.FRANCE, x >= .01 ? "%.0f mA" : "%.1f mA", x * 1000) : String.format(Locale.FRANCE, "%.0f µA", x * 1e6); }
    private static String milli(List<Source> l, int compo) { double i = 0; for (var s : l) if (s.compo == compo) i = Math.max(i, s.i); return amperes(Math.max(0, i)); }
    /** Alimenté : les volts de ce lieu, pointe noire sur la masse ; NaN : rien n'y arrive. */
    public double tension(int lieu) { if (v == null || court != null || sources == null || sources.isEmpty()) return Double.NaN; int k = noeud(lieu); return !vivant().contains(k) ? Double.NaN : v[k] - v[sources.get(0).b]; }
    private Set<Integer> vivants;
    /** Les nœuds que le courant atteint, d'une façon ou d'une autre. */
    private Set<Integer> vivant() { if (vivants != null) return vivants; Set<Integer> s = new HashSet<>(); for (var x : sources) if (x.regle < 0 || x.v > 0) { s.add(x.a); s.add(x.b); } for (boolean plus = true; plus; ) { plus = false; for (var b : branches) if ((b.seuil < 0 || b.passe) && s.contains(b.a) != s.contains(b.b)) { s.add(b.a); s.add(b.b); plus = true; } for (var t : trans) if (t.passe && s.contains(t.c) != s.contains(t.e)) { s.add(t.c); s.add(t.e); plus = true; } } return vivants = s; }
    public String volts(int a, int b) { double x = tension(a), y = tension(b); return Double.isNaN(x) || Double.isNaN(y) ? "0,0 V (dans le vide)" : volts(x - y); }
    /** Éteint : les ohms entre deux lieux ; infini : ça ne passe pas. */
    public double ohms(int a, int b) {
        int x = noeud(a), y = noeud(b); if (x == y) return 0; var gb = branches; var gs = sources; var gt = trans; String so = source; monter(false, appuyes); branches.removeIf(k -> k.seuil >= 0 || !Set.of("resistance", "potentiometre", "bouton", "buzzer").contains(id(k.compo))); trans.clear(); Source s = new Source(x, y, 1, 1, 9, 0, -1); sources.add(s); resoudre(); double i = s.i, o = i < 2e-8 ? Double.POSITIVE_INFINITY : 1 / i - 1; branches = gb; sources = gs; trans = gt; source = so; return o;
    }
    public String passe(int a, int b) { double o = ohms(a, b); return Double.isInfinite(o) ? "Ne passe pas" : o < 2 ? "Passe" : o >= 1000 ? String.format(Locale.FRANCE, "%.1f kΩ", o / 1000) : Math.round(o) + " Ω"; }
    /** Le courant tiré, en mA. */ public int mA() { return court != null ? 0 : (int) Math.round(courant * 1000); }
    /** Le nœud du + et celui de la masse, pour les montrer ; null : rien n'alimente. */
    public int[] poles() { return sources == null || sources.isEmpty() ? null : new int[]{sources.get(0).a, sources.get(0).b}; }

    // --- pour le bion ---------------------------------------------------------------------------------------------------------------------------------------
    /** Ce qui sert dans un bion : avec une puce, ce qu'elle voit ; sinon ce qui marche tout seul. */
    public List<String> marche() { List<String> l = new ArrayList<>(); for (int i = 0; i < etats.size(); i++) if (etats.get(i).ok && (!puce || etats.get(i).pilote || id(i).equals("batterie"))) l.add(id(i)); return l; }
    /** Tout ce qui n'est pas un simple passif fait son travail. */
    public boolean tout() { if (etats.isEmpty() || court != null) return false; for (int i = 0; i < etats.size(); i++) if (!etats.get(i).ok && !passif(id(i))) return false; return true; }
    public String resume() {
        if (court != null) return court; int bon = 0, n = 0; String non = null; for (int i = 0; i < etats.size(); i++) { if (passif(id(i))) continue; n++; if (etats.get(i).ok) bon++; else if (non == null) non = nom(i) + " : " + etats.get(i).mot; } return n == 0 ? "Aucun composant qui fasse quelque chose" : bon == n ? n == 1 ? "Il marche" : "Tout marche : " + n + " composants" : bon + " sur " + n + " marchent. " + non;
    }
    /** Qui est sur quelle broche de la puce : « D0 : Bouton poussoir ». */
    public List<String> brochage() { List<String> l = new ArrayList<>(); for (int i = 0; i < w.composants.size(); i++) if (estPuce(i)) for (int k = 0; k < pattes(i).size(); k++) { Set<String> q = new LinkedHashSet<>(); for (int c = 0; c < w.composants.size(); c++) if (c != i) for (int m = 0; m < pattes(c).size(); m++) if (patte(c, m) == patte(i, k)) q.add(nom(c) + " " + pattes(c).get(m).nom()); if (!q.isEmpty()) l.add(nom(i) + " " + pattes(i).get(k).nom() + " : " + String.join(", ", q)); } return l; }
}
