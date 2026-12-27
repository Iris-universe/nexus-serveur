package nexus.pions;

import java.util.*;
import java.util.function.ToIntFunction;
import net.minecraft.util.Mth;

/**
 * Un calcul écrit en toutes lettres dans un fichier d'univers : « sin(pas * 0.75) * 44 * elan ». Des nombres, des noms connus, des opérations, une trentaine de fonctions ; ni boucle, ni mémoire,
 * ni accès à quoi que ce soit d'autre. C'est ce qui anime une créature et pilote une monture sans qu'aucun code ne voyage.
 */
public final class Formule {
    public static final int LONG = 4000, NOEUDS = 600; private static final int PROFOND = 40;
    @FunctionalInterface private interface N { double v(double[] x); }
    private final N n; private Formule(N n) { this.n = n; }
    /** Jamais infini ni « pas un nombre » : un calcul raté vaut 0. */
    public double v(double[] x) { double r = n.v(x); return Double.isFinite(r) ? r : 0; }
    public static final Formule ZERO = new Formule(x -> 0), UN = new Formule(x -> 1);

    /** noms : la place de chaque nom dans le tableau, ou -1 s'il n'existe pas. */
    public static Formule lire(String s, ToIntFunction<String> noms) { if (s.length() > LONG) throw new IllegalArgumentException("formule trop longue"); var l = new Lecteur(s, noms); N r = l.choix(); l.blanc(); if (l.i < s.length()) throw l.non("« " + s.charAt(l.i) + " » de trop"); return new Formule(r); }

    private static final class Lecteur {
        final String s; final ToIntFunction<String> noms; int i, compte, fond; Lecteur(String s, ToIntFunction<String> n) { this.s = s; noms = n; }
        IllegalArgumentException non(String m) { return new IllegalArgumentException("formule « " + (s.length() > 80 ? s.substring(0, 80) + "…" : s) + " » : " + m); }
        void blanc() { while (i < s.length() && s.charAt(i) <= ' ') i++; }
        boolean si(String t) { blanc(); if (!s.startsWith(t, i)) return false; if (t.length() == 1 && i + 1 < s.length() && s.charAt(i + 1) == '=' && "<>".contains(t)) return false; i += t.length(); return true; }
        N un(N n) { if (++compte > NOEUDS) throw non("trop de calculs"); return n; }
        N choix() {
            if (++fond > PROFOND) throw non("trop de parenthèses"); try { N c = ou(); if (!si("?")) return c; N a = choix(); if (!si(":")) throw non("il manque « : »"); N b = choix(); return un(x -> c.v(x) != 0 ? a.v(x) : b.v(x)); } finally { fond--; }
        }
        N ou() { N a = et(); while (si("||")) { N g = a, d = et(); a = un(x -> g.v(x) != 0 || d.v(x) != 0 ? 1 : 0); } return a; }
        N et() { N a = compare(); while (si("&&")) { N g = a, d = compare(); a = un(x -> g.v(x) != 0 && d.v(x) != 0 ? 1 : 0); } return a; }
        N compare() {
            N a = somme(); for (String o : List.of("<=", ">=", "==", "!=", "<", ">")) if (si(o)) { N b = somme(); return un(switch (o) { case "<=" -> x -> a.v(x) <= b.v(x) ? 1 : 0; case ">=" -> x -> a.v(x) >= b.v(x) ? 1 : 0; case "==" -> x -> Math.abs(a.v(x) - b.v(x)) < 1e-9 ? 1 : 0; case "!=" -> x -> Math.abs(a.v(x) - b.v(x)) >= 1e-9 ? 1 : 0; case "<" -> x -> a.v(x) < b.v(x) ? 1 : 0; default -> x -> a.v(x) > b.v(x) ? 1 : 0; }); } return a;
        }
        N somme() { N a = produit(); while (true) { if (si("+")) { N g = a, d = produit(); a = un(x -> g.v(x) + d.v(x)); } else if (si("-")) { N g = a, d = produit(); a = un(x -> g.v(x) - d.v(x)); } else return a; } }
        N produit() { N a = signe(); while (true) { if (si("*")) { N g = a, d = signe(); a = un(x -> g.v(x) * d.v(x)); } else if (si("/")) { N g = a, d = signe(); a = un(x -> { double q = d.v(x); return q == 0 ? 0 : g.v(x) / q; }); } else if (si("%")) { N g = a, d = signe(); a = un(x -> { double q = d.v(x); return q == 0 ? 0 : g.v(x) - q * Math.floor(g.v(x) / q); }); } else return a; } }
        N signe() { if (++fond > PROFOND) throw non("trop de signes"); try { if (si("-")) { N a = signe(); return un(x -> -a.v(x)); } blanc(); if (i + 1 < s.length() && s.charAt(i) == '!' && s.charAt(i + 1) != '=') { i++; N a = signe(); return un(x -> a.v(x) == 0 ? 1 : 0); } return atome(); } finally { fond--; } }
        N atome() {
            if (si("(")) { N a = choix(); if (!si(")")) throw non("il manque « ) »"); return a; } if (i >= s.length()) throw non("il manque la fin"); char c = s.charAt(i); int d = i;
            if (c == '.' || c >= '0' && c <= '9') { while (i < s.length() && (s.charAt(i) == '.' || Character.isDigit(s.charAt(i)))) i++; double v; try { v = Double.parseDouble(s.substring(d, i)); } catch (NumberFormatException e) { throw non("nombre illisible"); } return un(x -> v); }
            while (i < s.length() && (s.charAt(i) == '_' || Character.isLetterOrDigit(s.charAt(i)))) i++; if (d == i) throw non("« " + c + " » inattendu"); String n = s.substring(d, i);
            if (!si("(")) { if (n.equals("pi")) return un(x -> Math.PI); int k = noms.applyAsInt(n); if (k < 0) throw non("« " + n + " » n'existe pas"); return un(x -> x[k]); }
            List<N> l = new ArrayList<>(); if (!si(")")) { do l.add(choix()); while (si(",")); if (!si(")")) throw non("il manque « ) »"); } return un(appel(n, l.toArray(new N[0])));
        }
        N appel(String n, N[] a) {
            int veut = switch (n) { case "hasard" -> 0; case "sin", "cos", "sind", "cosd", "abs", "rac", "bas", "angle", "signe", "exp" -> 1; case "min", "max", "atan2", "hypot", "puis" -> 2; case "borne", "vers", "doux" -> 3; default -> throw non("fonction inconnue « " + n + " »"); };
            if (a.length != veut) throw non(n + " veut " + veut + " nombre(s)"); N p = veut > 0 ? a[0] : null, q = veut > 1 ? a[1] : null, r = veut > 2 ? a[2] : null;
            return switch (n) {
                case "hasard" -> x -> java.util.concurrent.ThreadLocalRandom.current().nextDouble(); case "sin" -> x -> Math.sin(p.v(x)); case "cos" -> x -> Math.cos(p.v(x)); case "sind" -> x -> Math.sin(Math.toRadians(p.v(x))); case "cosd" -> x -> Math.cos(Math.toRadians(p.v(x)));
                case "abs" -> x -> Math.abs(p.v(x)); case "rac" -> x -> Math.sqrt(Math.max(0, p.v(x))); case "bas" -> x -> Math.floor(p.v(x)); case "angle" -> x -> Mth.wrapDegrees(p.v(x)); case "signe" -> x -> Math.signum(p.v(x)); case "exp" -> x -> Math.exp(Math.min(50, p.v(x)));
                case "min" -> x -> Math.min(p.v(x), q.v(x)); case "max" -> x -> Math.max(p.v(x), q.v(x)); case "atan2" -> x -> Math.toDegrees(Math.atan2(p.v(x), q.v(x))); case "hypot" -> x -> Math.hypot(p.v(x), q.v(x)); case "puis" -> x -> Math.pow(p.v(x), q.v(x));
                case "borne" -> x -> { double v = p.v(x), b = q.v(x), h = r.v(x); return v < b ? b : v > h ? h : v; }; case "vers" -> x -> { double t = r.v(x); return p.v(x) * (1 - t) + q.v(x) * t; };
                default -> x -> { double u = p.v(x), v = q.v(x), t = u == v ? 0 : Math.max(0, Math.min(1, (r.v(x) - u) / (v - u))); return t * t * (3 - 2 * t); };
            };
        }
    }
}
