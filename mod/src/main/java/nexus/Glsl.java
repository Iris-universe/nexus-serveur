package nexus;

import java.util.*;
import java.util.regex.*;

/**
 * Le shader d'un univers inconnu : un petit morceau de GLSL, relu mot par mot avant d'arriver à la carte graphique. Une seule entrée :
 *   vec3 rendu(vec3 couleur, vec3 ou, vec3 regard, float loin, float temps)
 * Il change une couleur, et rien d'autre : pas de texture, pas de tableau, pas de pointeur, pas de directive, pas de mot inconnu. Une boucle a un nombre de tours écrit en dur, une fonction
 * n'appelle que celles écrites avant elle : il finit toujours, et son coût se compte d'avance. Ce qu'on ne peut pas promettre : le pilote de la carte, qui compile le reste.
 */
public final class Glsl {
    public static final int OCTETS_MAX = 4096, RELU_MAX = 6144, MOTS_MAX = 2000, TOURS_MAX = 32, COUT_MAX = 800, FONCTIONS_MAX = 24;
    private static final Pattern MOT = Pattern.compile("\\s+|//[^\\n]*|/\\*.*?\\*/|([A-Za-z_][A-Za-z0-9_]*)|((?:[0-9]+\\.[0-9]*|\\.[0-9]+|[0-9]+)(?:[eE][+-]?[0-9]+)?)|(\\+\\+|--|<=|>=|==|!=|&&|\\|\\||[-+*/]=|[-+*/<>=!?:;,.(){}])", Pattern.DOTALL);
    private static final Set<String> TYPES = Set.of("float", "int", "bool", "vec2", "vec3", "vec4", "mat2"), CLES = Set.of("if", "else", "return", "for", "break", "continue", "const", "true", "false");
    private static final Set<String> AFFECTE = Set.of("=", "+=", "-=", "*=", "/=", "++", "--");
    /** Ce qu'on peut appeler, et ce que ça pèse. */
    private static final Map<String, Integer> CONNUES = new HashMap<>(); static {
        for (String s : "abs sign floor ceil fract min max clamp mix step dot any all not lessThan greaterThan equal".split(" ")) CONNUES.put(s, 1);
        for (String s : "mod smoothstep length distance normalize cross reflect sqrt inversesqrt".split(" ")) CONNUES.put(s, 2); for (String s : "sin cos tan asin acos atan pow exp log exp2 log2".split(" ")) CONNUES.put(s, 4);
    }
    /** Le texte prêt à compiler (les mots relus, rien de plus) et son coût en opérations par point ; ou `non`, la phrase qui dit pourquoi. */
    public record Lu(String texte, int cout, String non) {}
    private static final class Refus extends RuntimeException { Refus(String m) { super(m, null, false, false); } }

    private final List<String> mots = new ArrayList<>(); private final List<Integer> lignes = new ArrayList<>(); private int i; private final Map<String, Integer> fonctions = new LinkedHashMap<>(); private final Set<String> noms = new HashSet<>();
    public static Lu lire(String s) {
        Glsl g = new Glsl(); try { g.couper(s); int c = g.tout(); StringBuilder b = new StringBuilder(); int l = 1; for (int k = 0; k < g.mots.size(); k++) { for (; l < g.lignes.get(k); l++) b.append('\n'); String m = g.mots.get(k); if (!b.isEmpty() && colle(b.charAt(b.length() - 1)) == colle(m.charAt(0)) && colle(m.charAt(0)) > 0) b.append(' '); b.append(m); } return new Lu(b.append('\n').toString(), c, null); }
        catch (Refus r) { return new Lu("", 0, r.getMessage()); }
    }
    /** 1 : un bout de nom ou de nombre, 2 : un signe de calcul ; deux pareils côte à côte n'en feraient plus qu'un. 0 : le reste. */
    private static int colle(char c) { return Character.isLetterOrDigit(c) || c == '_' || c == '.' ? 1 : "+-*/<>=!&|".indexOf(c) >= 0 ? 2 : 0; }
    private static Refus non(String m) { return new Refus(m); }
    private Refus la(String m) { return non(m + " (ligne " + lignes.get(Math.min(i, lignes.size() - 1)) + ")"); }

    private void couper(String s) {
        if (s.length() > RELU_MAX) throw non("shader trop long : " + OCTETS_MAX + " octets au plus");
        Matcher m = MOT.matcher(s); int p = 0, l = 1;
        while (p < s.length()) {
            if (!m.find(p) || m.start() != p) throw non("signe refusé « " + s.charAt(p) + " » (ligne " + l + ")"); String t = m.group();
            if (m.group(1) != null || m.group(2) != null || m.group(3) != null) { mots.add(t); lignes.add(l); if (mots.size() > MOTS_MAX) throw non("shader trop long : " + MOTS_MAX + " mots au plus"); }
            l += (int) t.chars().filter(c -> c == '\n').count(); p = m.end();
        }
        if (mots.isEmpty()) throw non("shader vide");
    }
    private String mot() { return i < mots.size() ? mots.get(i) : ""; }
    private String mot(int k) { return i + k >= 0 && i + k < mots.size() ? mots.get(i + k) : ""; }
    private void exiger(String t) { if (!mot().equals(t)) throw la("« " + t + " » attendu, pas « " + mot() + " »"); i++; }
    private static boolean nom(String s) { return !s.isEmpty() && (Character.isLetter(s.charAt(0)) || s.charAt(0) == '_'); }
    private String neuf() {
        String n = mot(); if (!nom(n) || TYPES.contains(n) || CLES.contains(n) || CONNUES.containsKey(n) || n.equals("main") || n.startsWith("gl_") || n.toLowerCase(Locale.ROOT).startsWith("nexus") || n.contains("__") || n.length() > 32) throw la("nom refusé « " + n + " »");
        i++; return n;
    }

    private int tout() {
        while (i < mots.size()) {
            if (mot().equals("const")) { i++; if (!TYPES.contains(mot())) throw la("type attendu"); i++; String n = neuf(); if (!mot().equals("=")) throw la("« = » attendu"); int c = 0; while (!mot().equals(";")) { if (mot().isEmpty()) throw la("« ; » attendu"); if (mot().equals("{")) throw la("« { » ici"); c += un(null); } if (c > 200) throw la("constante trop longue"); i++; noms.add(n); continue; }
            if (!TYPES.contains(mot())) throw la("seulement des fonctions et des « const » ici, pas « " + mot() + " »"); String type = mot(); i++; String n = neuf(); if (fonctions.containsKey(n)) throw la("deux fois « " + n + " »"); if (fonctions.size() >= FONCTIONS_MAX) throw la("trop de fonctions");
            int d = i; exiger("("); List<String> params = new ArrayList<>(); while (!mot().equals(")")) { if (!params.isEmpty()) exiger(","); if (!TYPES.contains(mot())) throw la("type attendu, pas « " + mot() + " »"); params.add(mot()); i++; noms.add(neuf()); } i++;
            if (n.equals("rendu") && !(type.equals("vec3") && params.equals(List.of("vec3", "vec3", "vec3", "float", "float")))) throw la("il faut « vec3 rendu(vec3 couleur, vec3 ou, vec3 regard, float loin, float temps) »");
            exiger("{"); long c = bloc(new HashSet<>(), 0) + 1; if (c > COUT_MAX) throw non("« " + n + " » coûte trop : " + c + " opérations par point, " + COUT_MAX + " au plus"); fonctions.put(n, (int) c);
        }
        if (!fonctions.containsKey("rendu")) throw non("il manque « vec3 rendu(vec3 couleur, vec3 ou, vec3 regard, float loin, float temps) »"); return fonctions.get("rendu");
    }
    /** Jusqu'à l'accolade qui ferme. tours : les compteurs des boucles où l'on est. */
    private long bloc(Set<String> tours, int fond) {
        if (fond > 12) throw la("trop de blocs l'un dans l'autre"); long c = 0;
        while (!mot().equals("}")) { if (mot().isEmpty()) throw la("« } » attendu"); if (mot().equals("{")) { i++; c += bloc(tours, fond + 1); } else if (mot().equals("for")) c += boucle(tours, fond); else c += un(tours); if (c > 1_000_000) throw la("trop de calculs"); }
        i++; return c;
    }
    private long boucle(Set<String> tours, int fond) {
        i++; exiger("("); exiger("int"); String k = neuf(); exiger("="); int a = entier(); exiger(";"); exiger(k); boolean egal = mot().equals("<="); if (!egal && !mot().equals("<")) throw la("boucle : seulement « for (int i = 0; i < N; i++) »"); i++; int b = entier(); exiger(";");
        if (mot().equals("++")) { i++; exiger(k); } else { exiger(k); exiger("++"); } exiger(")"); exiger("{"); int n = Math.max(0, b - a + (egal ? 1 : 0)); if (n > TOURS_MAX) throw la("boucle : " + TOURS_MAX + " tours au plus");
        if (tours.contains(k)) throw la("compteur « " + k + " » déjà pris"); noms.add(k); Set<String> t = new HashSet<>(tours); t.add(k); long c = bloc(t, fond + 1); return n * (c + 2);
    }
    private int entier() { if (!mot().matches("[0-9]{1,3}")) throw la("boucle : un nombre entier écrit en dur, pas « " + mot() + " »"); return Integer.parseInt(mots.get(i++)); }
    /** Un mot : connu, ou refusé. Avance, et rend ce qu'il coûte. tours null : une constante. */
    private long un(Set<String> tours) {
        String m = mot(), avant = mot(-1), apres = mot(1);
        if (!nom(m)) { if (m.equals("}")) throw la("« } » de trop"); i++; return "+-*/<>?".contains(m) || m.length() == 2 && !Character.isDigit(m.charAt(0)) && m.charAt(0) != '.' && !m.equals("()") ? 1 : 0; }
        if (avant.equals(".")) { if (!m.matches("[xyzw]{1,4}|[rgba]{1,4}")) throw la("refusé après un point : « " + m + " »"); i++; return 0; }
        if (TYPES.contains(m)) { i++; if (nom(apres)) { if (tours != null && tours.contains(apres)) throw la("« " + apres + " » compte les tours"); noms.add(neuf()); } return 0; }
        if (CLES.contains(m)) { if (tours == null && !m.equals("true") && !m.equals("false")) throw la("« " + m + " » ici"); i++; return 0; }
        if (CONNUES.containsKey(m)) { if (!apres.equals("(")) throw la("nom refusé « " + m + " »"); i++; return CONNUES.get(m); }
        if (apres.equals("(")) { Integer c = fonctions.get(m); if (c == null) throw la("fonction inconnue ici « " + m + " » (écris-la avant)"); i++; return c + 1; }
        if (!noms.contains(m)) throw la("mot inconnu « " + m + " »"); if (tours != null && tours.contains(m) && (AFFECTE.contains(apres) || avant.equals("++") || avant.equals("--"))) throw la("« " + m + " » compte les tours : il ne se change pas"); i++; return 0;
    }
    private Glsl() {}
}
