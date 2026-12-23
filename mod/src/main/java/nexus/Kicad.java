package nexus;

import com.google.gson.*;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.regex.Pattern;

/** Les fichiers .kicad_pcb, dans les deux sens. Tout se passe chez le joueur : le serveur ne voit jamais le fichier, seulement le circuit qui en sort. */
public final class Kicad {
    public static final int FICHIER_MAX = 32 << 20; private static final int PROFONDEUR = 64, ELEMENTS = 4_000_000;
    /** Pour toucher un peu aux fichiers venus d'ailleurs : une liste dont le premier mot est le nom. */
    private static final class Liste extends ArrayList<Object> {
        String nom() { return isEmpty() || !(get(0) instanceof String s) ? "" : s; }
        List<Liste> tous(String n) { List<Liste> l = new ArrayList<>(); for (Object o : this) if (o instanceof Liste x && x.nom().equals(n)) l.add(x); return l; }
        Liste un(String n) { for (Object o : this) if (o instanceof Liste x && x.nom().equals(n)) return x; return null; }
        String mot(int i) { return i < size() && get(i) instanceof String s ? s : ""; }
        float f(int i) { return Float.parseFloat(mot(i)); }
        boolean a(String s) { return contains(s); }
        float[] point(String n) { Liste l = un(n); return l == null ? null : new float[]{l.f(1), l.f(2)}; }
        float nombre(String n, float d) { Liste l = un(n); if (l == null) return d; for (int i = 1; i < l.size(); i++) try { return l.f(i); } catch (NumberFormatException e) { /* (drill oval 1 2) */ } return d; }
    }
    private static Liste analyser(String s) throws IOException {
        Deque<Liste> pile = new ArrayDeque<>(); Liste racine = new Liste(); pile.push(racine); int n = s.length(), total = 0;
        for (int i = 0; i < n; i++) {
            char c = s.charAt(i); if (Character.isWhitespace(c)) continue; if (++total > ELEMENTS) throw new IOException("Fichier trop lourd");
            if (c == '(') { if (pile.size() > PROFONDEUR) throw new IOException("Ce fichier est abîmé"); Liste l = new Liste(); pile.peek().add(l); pile.push(l); }
            else if (c == ')') { pile.pop(); if (pile.isEmpty()) throw new IOException("Ce fichier est abîmé"); }
            else if (c == '"') { StringBuilder b = new StringBuilder(); for (i++; i < n && s.charAt(i) != '"'; i++) { if (s.charAt(i) == '\\' && i + 1 < n) i++; b.append(s.charAt(i)); } pile.peek().add(b.toString()); }
            else { int d = i; while (i + 1 < n && "() \t\r\n\"".indexOf(s.charAt(i + 1)) < 0) i++; pile.peek().add(s.substring(d, i + 1)); }
        }
        if (pile.size() != 1 || racine.isEmpty() || !(racine.get(0) instanceof Liste l) || !l.nom().equals("kicad_pcb")) throw new IOException("Ce n'est pas un circuit KiCad (.kicad_pcb)"); return l;
    }

    // --- lire ---------------------------------------------------------------------------------------------------------------------------------
    public static Trace lire(Path p, String nom) throws IOException { if (Files.size(p) > FICHIER_MAX) throw new IOException("Fichier trop lourd : 32 Mo au plus"); return lire(Files.readString(p, StandardCharsets.UTF_8), nom); }
    public static Trace lire(String texte, String nom) throws IOException {
        try { return new Lecture(analyser(texte)).trace(nom); } catch (IllegalStateException e) { throw new IOException(e.getMessage() != null && e.getMessage().startsWith("pcb : ") ? e.getMessage().substring(6) : "Ce circuit ne tient pas dans le jeu"); } catch (RuntimeException e) { throw new IOException("Ce fichier KiCad est illisible"); }
    }
    /** Comme dans KiCad : y vers le bas, et les angles à l'envers des aiguilles d'une montre. */
    private static float[] tourner(float a, float[] p) { double r = Math.toRadians(a), c = Math.cos(r), s = Math.sin(r); return new float[]{(float) (p[0] * c + p[1] * s), (float) (-p[0] * s + p[1] * c)}; }
    private static final class Lecture {
        final Liste k; float dx, dz; int L, P; List<float[]> tour = new ArrayList<>(); record Pad(float x, float z, float l, float p, int face, float trou, boolean rond, boolean nu) {}
        Lecture(Liste k) { this.k = k; }
        /** Un arc par trois points, en petits traits. */
        static List<float[]> arc(float[] a, float[] m, float[] b, int n) {
            double d = 2 * (a[0] * (m[1] - b[1]) + m[0] * (b[1] - a[1]) + b[0] * (a[1] - m[1])); if (Math.abs(d) < 1e-9) return List.of(a, b); double A = a[0] * a[0] + a[1] * a[1], M = m[0] * m[0] + m[1] * m[1], B = b[0] * b[0] + b[1] * b[1], x = (A * (m[1] - b[1]) + M * (b[1] - a[1]) + B * (a[1] - m[1])) / d, y = (A * (b[0] - m[0]) + M * (a[0] - b[0]) + B * (m[0] - a[0])) / d, r = Math.hypot(a[0] - x, a[1] - y);
            double s = Math.atan2(a[1] - y, a[0] - x), t = Math.atan2(m[1] - y, m[0] - x) - s, u = Math.atan2(b[1] - y, b[0] - x) - s, T = 2 * Math.PI; t = (t % T + T) % T; u = (u % T + T) % T; if (t > u) u -= T; List<float[]> l = new ArrayList<>(); for (int i = 0; i <= n; i++) l.add(i == 0 ? a : i == n ? b : new float[]{(float) (x + r * Math.cos(s + u * i / n)), (float) (y + r * Math.sin(s + u * i / n))}); return l;
        }
        static List<float[]> cercle(float[] c, float[] e) { double r = Math.hypot(e[0] - c[0], e[1] - c[1]); List<float[]> l = new ArrayList<>(); for (int i = 0; i <= 72; i++) l.add(new float[]{(float) (c[0] + r * Math.cos(i * Math.PI / 36)), (float) (c[1] + r * Math.sin(i * Math.PI / 36))}); return l; }
        static List<float[]> points(Liste l) { List<float[]> r = new ArrayList<>(); Liste p = l.un("pts"); if (p != null) for (Liste x : p.tous("xy")) r.add(new float[]{x.f(1), x.f(2)}); return r; }
        /** Le contour : les traits de la couche Edge.Cuts mis bout à bout ; on garde la plus grande boucle. */
        void contour() throws IOException {
            List<List<float[]>> t = new ArrayList<>(); dessins(k, "gr_", new float[]{0, 0}, 0, t); for (Liste f : modules()) { Liste a = f.un("at"); dessins(f, "fp_", new float[]{a.f(1), a.f(2)}, a.size() > 3 ? a.f(3) : 0, t); }
            if (t.isEmpty()) throw new IOException("Il manque le contour de la carte (couche Edge.Cuts)"); double grand = 0;
            while (!t.isEmpty()) {
                List<float[]> b = new ArrayList<>(t.remove(t.size() - 1)); for (boolean suite = true; suite; ) { suite = false; float[] fin = b.get(b.size() - 1); for (int i = 0; i < t.size(); i++) { var x = t.get(i); boolean d = pres(fin, x.get(0)), e = pres(fin, x.get(x.size() - 1)); if (!d && !e) continue; if (!d) { x = new ArrayList<>(x); Collections.reverse(x); } b.addAll(x.subList(1, x.size())); t.remove(i); suite = true; break; } }
                if (b.size() < 4 || !pres(b.get(0), b.get(b.size() - 1))) continue; b.remove(b.size() - 1); double a = Math.abs(aire(b)); if (a > grand) { grand = a; tour = b; }
            }
            if (tour.isEmpty()) throw new IOException("Le contour de la carte n'est pas fermé"); float x0 = 1e9f, z0 = 1e9f, x1 = -1e9f, z1 = -1e9f; for (float[] p : tour) { x0 = Math.min(x0, p[0]); z0 = Math.min(z0, p[1]); x1 = Math.max(x1, p[0]); z1 = Math.max(z1, p[1]); }
            L = Math.max(1, (int) Math.ceil(x1 - x0 - .15)); P = Math.max(1, (int) Math.ceil(z1 - z0 - .15)); if (Math.max(L, P) > Circuit.COTE_MAX) throw new IOException("Trop grand : " + L + " × " + P + " mm, " + Circuit.COTE_MAX + " au plus"); dx = (L - (x1 - x0)) / 2 - x0; dz = (P - (z1 - z0)) / 2 - z0;
            boolean rect = grand > .97 * (x1 - x0) * (z1 - z0); for (float[] p : tour) rect &= Math.min(p[0] - x0, x1 - p[0]) < .06 || Math.min(p[1] - z0, z1 - p[1]) < .06; if (rect) tour = List.of();
        }
        static void dessins(Liste k, String g, float[] o, float a, List<List<float[]>> t) {
            for (Object x : k) { if (!(x instanceof Liste l) || !l.nom().startsWith(g) || l.un("layer") == null || !l.un("layer").mot(1).equals("Edge.Cuts")) continue; List<float[]> p; float[] s = l.point("start"), e = l.point("end");
                switch (l.nom().substring(3)) { case "line" -> p = List.of(s, e); case "arc" -> { float[] m = l.point("mid"); if (m == null) throw new IllegalStateException("pcb : Enregistre-le d'abord avec KiCad 6 ou plus"); p = arc(s, m, e, 12); } case "rect" -> p = List.of(s, new float[]{e[0], s[1]}, e, new float[]{s[0], e[1]}, s); case "circle" -> p = cercle(l.point("center"), e); case "poly" -> { p = points(l); if (!p.isEmpty()) p.add(p.get(0)); } default -> { continue; } }
                List<float[]> q = new ArrayList<>(); for (float[] v : p) { float[] w = tourner(a, v); q.add(new float[]{w[0] + o[0], w[1] + o[1]}); } if (q.size() > 1) t.add(q); }
        }
        static boolean pres(float[] a, float[] b) { return Math.hypot(a[0] - b[0], a[1] - b[1]) < .05; }
        static double aire(List<float[]> l) { double a = 0; for (int i = 0; i < l.size(); i++) { float[] p = l.get(i), q = l.get((i + 1) % l.size()); a += p[0] * (double) q[1] - q[0] * (double) p[1]; } return a / 2; }
        List<Liste> modules() { List<Liste> l = k.tous("footprint"); l.addAll(k.tous("module")); l.removeIf(f -> f.un("at") == null); return l; }
        float X(float v) { return Math.clamp(v + dx, 0, L); }
        float Z(float v) { return Math.clamp(v + dz, 0, P); }

        Trace trace(String nom) throws IOException {
            contour(); JsonArray pistes = new JsonArray(), pastilles = new JsonArray(), vias = new JsonArray(), trous = new JsonArray(), composants = new JsonArray(), aplats = new JsonArray(); List<Circuit.Piste> P0 = new ArrayList<>(); List<Circuit.Via> V0 = new ArrayList<>(); List<Circuit.Compo> C0 = new ArrayList<>(); boolean dessin = tour.isEmpty(); boolean[] plans = new boolean[2];
            for (String s : List.of("segment", "arc")) for (Liste t : k.tous(s)) { int f = face(t.un("layer")); if (f < 0) throw new IOException("Deux couches de cuivre au plus"); var l = s.equals("arc") ? arc(t.point("start"), t.point("mid"), t.point("end"), 8) : List.of(t.point("start"), t.point("end")); for (int i = 1; i < l.size(); i++) P0.add(new Circuit.Piste(X(l.get(i - 1)[0]), Z(l.get(i - 1)[1]), X(l.get(i)[0]), Z(l.get(i)[1]), t.un("width").f(1), f)); }
            for (Liste v : k.tous("via")) { float[] a = v.point("at"); float d = v.nombre("size", .8f); V0.add(new Circuit.Via(X(a[0]), Z(a[1]), d, Math.min(v.nombre("drill", .4f), d - .05f))); }
            for (Liste m : modules()) {
                Liste a = m.un("at"); float r = a.size() > 3 ? a.f(3) : 0; boolean dos = m.un("layer") != null && m.un("layer").mot(1).equals("B.Cu"); List<Pad> pads = new ArrayList<>();
                for (Liste p : m.tous("pad")) {
                    Liste o = p.un("at"), t = p.un("size"), c = p.un("layers"); if (o == null || t == null) continue; float[] q = tourner(r, new float[]{o.f(1), o.f(2)}); float x = X(q[0] + a.f(1)), z = Z(q[1] + a.f(2)), g = o.size() > 3 ? o.f(3) : 0, l = t.f(1), h = t.f(2), trou = p.un("drill") == null ? 0 : p.nombre("drill", 0); if (Math.abs((g % 180 + 180) % 180 - 90) < 45) { float w = l; l = h; h = w; }
                    if (p.a("np_thru_hole")) { if (trou > 0) trous.add(Trace.liste(x, z, trou)); dessin = false; continue; } boolean tout = trou > 0; if (!tout && (c == null || !c.a("F.Cu") && !c.a("B.Cu") && !c.a("*.Cu") && !c.a("F&B.Cu"))) continue; pads.add(new Pad(x, z, Math.min(l, 30), Math.min(h, 30), tout ? 2 : c.a("B.Cu") ? 1 : 0, tout ? Math.min(trou, Math.min(l, h) - .1f) : 0, p.a("circle") || p.a("oval") && Math.abs(l - h) < .01, false));
                }
                Circuit.Compo c = composant(m.mot(1), pads, r, dos); int n = c == null ? -1 : C0.size(); if (c != null) C0.add(c); boolean[] pris = new boolean[pads.size()]; if (c != null) for (Trace.Patte e : Trace.pattes(c, 0)) { int i = proche(pads, e, dos, c); if (i >= 0) pris[i] = true; }
                for (int i = 0; i < pads.size(); i++) { Pad p = pads.get(i); pastilles.add(Trace.liste(p.x, p.z, p.l, p.p, p.face, p.trou, p.rond ? 1 : 0, pris[i] ? n : -1)); if (!pris[i]) dessin = false; } if (!m.mot(1).startsWith("nexus:") && !pads.isEmpty() || dos) dessin = false;
            }
            for (Liste z : k.tous("zone")) {
                if (z.un("keepout") != null) continue; dessin = false;
                for (Liste f : z.tous("filled_polygon")) { int c = face(f.un("layer") != null ? f.un("layer") : z.un("layer")); if (c < 0) throw new IOException("Deux couches de cuivre au plus"); var p = points(f); if (p.size() < 3) continue; if (Math.abs(aire(p)) > L * P / 2.) { plans[c] = true; continue; } remplir(p, c, aplats); }
            }
            Trace t = new Trace(); t.nom = nom; t.mm[0] = L; t.mm[1] = P;
            // un circuit sorti d'ici se redessine ; les autres se prennent tels quels
            if (dessin && Math.min(L, P) >= Trace.COTE_MIN && Math.max(L, P) <= Trace.COTE_MAX && C0.size() <= Trace.COMPOSANTS_MAX && P0.size() <= Trace.PISTES_MAX && V0.size() <= Trace.VIAS_MAX) { t.composants.addAll(C0); t.pistes.addAll(P0); t.vias.addAll(V0); return t.copie(); }
            for (var c : C0) composants.add(Trace.liste(c.id(), c.x(), c.z(), c.angle(), c.dos() ? 1 : 0)); for (var p : P0) pistes.add(Trace.liste(p.x0(), p.z0(), p.x1(), p.z1(), p.l(), p.face())); for (var v : V0) vias.add(Trace.liste(v.x(), v.z(), v.d(), v.trou()));
            if (pistes.isEmpty() && pastilles.isEmpty()) throw new IOException("Cette carte est vide"); JsonObject o = new JsonObject(); o.add("mm", Trace.liste(L, P)); o.addProperty("vernis", Trace.VERT); o.add("plans", Trace.liste(plans[0], plans[1])); o.add("pistes", pistes); o.add("pastilles", pastilles); o.add("vias", vias); o.add("trous", trous); o.add("composants", composants); if (!aplats.isEmpty()) o.add("aplats", aplats);
            if (!tour.isEmpty()) { JsonArray c = new JsonArray(); int pas = (int) Math.ceil(tour.size() / 90.); for (int i = 0; i < tour.size(); i += pas) c.add(Trace.liste(X(tour.get(i)[0]), Z(tour.get(i)[1]))); o.add("contour", c); }
            if (o.toString().length() > Univers.APPARENCE_MAX - 1024) throw new IOException("Trop détaillé pour le jeu : " + (o.toString().length() + 1023) / 1024 + " Ko, " + (Univers.APPARENCE_MAX / 1024 - 1) + " au plus"); t.importe = o; Circuit.lire(o); return t;
        }
        private static int face(Liste l) { return l == null ? -1 : l.mot(1).equals("F.Cu") ? 0 : l.mot(1).equals("B.Cu") ? 1 : -1; }
        /** Le composant du jeu qui va exactement sur ces pastilles, ou null : elles restent nues. */
        Circuit.Compo composant(String nom, List<Pad> pads, float r, boolean dos) {
            String id = null; if (nom.startsWith("nexus:")) id = nom.substring(6); else for (var e : Trace.KICAD.entrySet()) for (String m : e.getValue()) if (id == null && Pattern.compile(Pattern.quote(m).replace("*", "\\E.*\\Q"), Pattern.CASE_INSENSITIVE).matcher(nom).matches()) id = e.getKey();
            if (id == null || !Trace.EMPREINTES.containsKey(id) || pads.isEmpty()) return null; float q = (r % 360 + 360) % 360; int a = Math.round(q / 90) * 90 % 360; if (Math.abs(q - Math.round(q / 90) * 90) > 1) return null; int n = Trace.EMPREINTES.get(id).size();
            // on essaie de poser la première patte sur chaque pastille
            for (int tour = 0; tour < 4; tour++) { int angle = (a + 90 * tour) % 360; var e = Trace.pattes(new Circuit.Compo(id, 0, 0, angle, false), 0).get(0); for (Pad p : pads) { Circuit.Compo c = new Circuit.Compo(id, p.x - (dos ? -e.x() : e.x()), p.z - e.z(), angle, dos); boolean ok = true; Set<Integer> vus = new HashSet<>(); for (var x : Trace.pattes(c, 0)) { int i = proche(pads, x, dos, c); ok &= i >= 0 && vus.add(i); } if (ok && vus.size() == n) return c; } } return null;
        }
        private static int proche(List<Pad> l, Trace.Patte e, boolean dos, Circuit.Compo c) { float x = e.x(); int m = -1; double d = .8; for (int i = 0; i < l.size(); i++) { double k = Math.hypot(l.get(i).x - x, l.get(i).z - e.z()); if (k < d && l.get(i).trou > 0 == e.trou() > 0) { d = k; m = i; } } return m; }
        /** Une zone pleine, en bandes de 0,6 mm. */
        void remplir(List<float[]> p, int face, JsonArray l) {
            for (float z = .3f; z < P; z += .6f) { List<Float> x = new ArrayList<>(); for (int i = 0; i < p.size(); i++) { float[] a = p.get(i), b = p.get((i + 1) % p.size()); float y = z - dz; if (a[1] <= y != b[1] <= y) x.add(a[0] + (y - a[1]) / (b[1] - a[1]) * (b[0] - a[0])); } Collections.sort(x); for (int i = 0; i + 1 < x.size(); i += 2) { float u = X(x.get(i)), v = X(x.get(i + 1)); if (v - u >= .3f) l.add(Trace.liste(u, z - .3f, v, Math.min(z + .3f, P), face)); } }
        }
    }

    // --- écrire -------------------------------------------------------------------------------------------------------------------------------
    /** Le même circuit pour KiCad : contour, empreintes, pistes, vias, et le nom de chaque fil. */
    public static String ecrire(Trace t) {
        var l = t.pattes(); int[] r = t.bilan().reseaux(); Map<Integer, String> noms = new LinkedHashMap<>(); Set<String> vus = new HashSet<>(); Map<Integer, Integer> numero = new LinkedHashMap<>(); int A = l.size(), B = A + t.pistes.size();
        for (int i = 0; i < A; i++) if (!noms.containsKey(r[i])) { String n = null; for (int k = 0; k < A; k++) if (r[k] == r[i]) { String m = l.get(k).nom(); String f = switch (m) { case "GND" -> "GND"; case "5V" -> "+5V"; case "3V3" -> "+3V3"; case "1", "2" -> null; default -> m; }; if (f != null && (n == null || f.equals("GND") || f.startsWith("+"))) n = f; } if (n == null) n = "FIL"; String b = n; for (int k = 2; !vus.add(b); k++) b = n + "_" + k; noms.put(r[i], b); numero.put(r[i], noms.size()); }
        StringBuilder s = new StringBuilder("(kicad_pcb (version 20221018) (generator nexus)\n  (general (thickness 1.6))\n  (paper \"A4\")\n  (title_block (title " + mot(t.nom) + ") (comment 1 \"Dessiné dans le nexus\"))\n  (layers\n    (0 \"F.Cu\" signal)\n    (31 \"B.Cu\" signal)\n    (34 \"B.Paste\" user)\n    (35 \"F.Paste\" user)\n    (36 \"B.SilkS\" user \"B.Silkscreen\")\n    (37 \"F.SilkS\" user \"F.Silkscreen\")\n    (38 \"B.Mask\" user)\n    (39 \"F.Mask\" user)\n    (44 \"Edge.Cuts\" user)\n    (46 \"B.CrtYd\" user \"B.Courtyard\")\n    (47 \"F.CrtYd\" user \"F.Courtyard\")\n    (48 \"B.Fab\" user)\n    (49 \"F.Fab\" user)\n  )\n  (setup (pad_to_mask_clearance 0))\n  (net 0 \"\")\n");
        numero.forEach((k, n) -> s.append("  (net ").append(n).append(' ').append(mot(noms.get(k))).append(")\n")); Map<String, Integer> compte = new HashMap<>(); int patte = 0;
        for (var c : t.composants) {
            var piece = Catalogue.PIECES.get(c.id()); String lettre = !piece.puce().isEmpty() ? "U" : c.id().equals("condo") ? "C" : c.id().startsWith("ws") || c.id().startsWith("led") ? "D" : c.id().startsWith("barrette") || c.id().equals("pogo") || c.id().equals("connecteur") ? "J" : c.id().equals("resistance") ? "R" : c.id().equals("transistor") ? "Q" : "M", ref = lettre + compte.merge(lettre, 1, Integer::sum); int[] m = piece.mm(); String a = z(m[0] / 2f), b = z(m[2] / 2f), h = z(-m[2] / 2f - .9f);
            s.append("  (footprint ").append(mot("nexus:" + c.id())).append(" (layer \"F.Cu\") (at ").append(z(c.x() + 50)).append(' ').append(z(c.z() + 50)).append(' ').append(c.angle()).append(")\n    (attr ").append(Trace.EMPREINTES.get(c.id()).get(0).trou() > 0 ? "through_hole" : "smd").append(")\n    (fp_text reference ").append(mot(ref)).append(" (at 0 ").append(h).append(' ').append(c.angle()).append(") (layer \"F.Fab\") (effects (font (size 0.8 0.8) (thickness 0.12))))\n    (fp_text value ").append(mot(piece.nom())).append(" (at 0 0 ").append(c.angle()).append(") (layer \"F.Fab\") (effects (font (size 0.8 0.8) (thickness 0.12))))\n");
            s.append("    (fp_rect (start -").append(a).append(" -").append(b).append(") (end ").append(a).append(' ').append(b).append(") (stroke (width 0.1) (type solid)) (fill none) (layer \"F.Fab\"))\n"); int n = 1;
            for (var e : Trace.EMPREINTES.get(c.id())) { int f = r[patte++]; s.append("    (pad \"").append(n++).append("\" ").append(e.trou() > 0 ? "thru_hole " : "smd ").append(e.rond() ? "circle" : "rect").append(" (at ").append(z(e.x())).append(' ').append(z(e.z())).append(' ').append(c.angle()).append(") (size ").append(z(e.l())).append(' ').append(z(e.p())).append(')'); if (e.trou() > 0) s.append(" (drill ").append(z(e.trou())).append(") (layers \"*.Cu\" \"*.Mask\")"); else s.append(" (layers \"F.Cu\" \"F.Paste\" \"F.Mask\")"); s.append(" (net ").append(numero.get(f)).append(' ').append(mot(noms.get(f))).append(") (pinfunction ").append(mot(e.nom())).append("))\n"); }
            s.append("  )\n");
        }
        float[][] q = {{0, 0}, {t.mm[0], 0}, {t.mm[0], t.mm[1]}, {0, t.mm[1]}}; for (int i = 0; i < 4; i++) s.append("  (gr_line (start ").append(xy(q[i][0], q[i][1])).append(") (end ").append(xy(q[(i + 1) % 4][0], q[(i + 1) % 4][1])).append(") (stroke (width 0.1) (type solid)) (layer \"Edge.Cuts\"))\n");
        for (int i = 0; i < t.pistes.size(); i++) { var p = t.pistes.get(i); s.append("  (segment (start ").append(xy(p.x0(), p.z0())).append(") (end ").append(xy(p.x1(), p.z1())).append(") (width ").append(z(p.l())).append(") (layer \"").append(p.face() == 0 ? "F.Cu" : "B.Cu").append("\") (net ").append(numero.getOrDefault(r[A + i], 0)).append("))\n"); }
        for (int i = 0; i < t.vias.size(); i++) { var v = t.vias.get(i); s.append("  (via (at ").append(xy(v.x(), v.z())).append(") (size ").append(z(v.d())).append(") (drill ").append(z(v.trou())).append(") (layers \"F.Cu\" \"B.Cu\") (net ").append(numero.getOrDefault(r[B + i], 0)).append("))\n"); } return s.append(")\n").toString();
    }
    /** Un circuit de l'univers, tel quel : contour, trous, pistes, vias, et chaque patte de chaque composant. Les fils n'ont pas de nom. */
    public static String ecrire(Circuit c, String nom) {
        StringBuilder s = new StringBuilder("(kicad_pcb (version 20221018) (generator nexus)\n  (general (thickness 1.6))\n  (paper \"A4\")\n  (title_block (title " + mot(nom) + "))\n  (layers\n    (0 \"F.Cu\" signal)\n    (31 \"B.Cu\" signal)\n    (34 \"B.Paste\" user)\n    (35 \"F.Paste\" user)\n    (38 \"B.Mask\" user)\n    (39 \"F.Mask\" user)\n    (44 \"Edge.Cuts\" user)\n    (49 \"F.Fab\" user)\n  )\n  (setup (pad_to_mask_clearance 0))\n  (net 0 \"\")\n");
        for (int k = -1; k < c.composants.size(); k++) { var x = k < 0 ? null : c.composants.get(k); float ox = x == null ? 0 : x.x(), oz = x == null ? 0 : x.z(); int n = 1; StringBuilder q = new StringBuilder(); for (var p : c.pastilles) if (p.compo() == k) q.append("    (pad \"").append(n++).append("\" ").append(p.trou() > 0 ? "thru_hole " : "smd ").append(p.rond() ? "circle" : "rect").append(" (at ").append(z(p.x() - ox)).append(' ').append(z(p.z() - oz)).append(") (size ").append(z(p.l())).append(' ').append(z(p.p())).append(')').append(p.trou() > 0 ? " (drill " + z(p.trou()) + ") (layers \"*.Cu\" \"*.Mask\")" : p.face() == 0 ? " (layers \"F.Cu\" \"F.Paste\" \"F.Mask\")" : " (layers \"B.Cu\" \"B.Paste\" \"B.Mask\")").append(")\n");
            if (n > 1) s.append("  (footprint ").append(mot(x == null ? "nexus:pastilles" : "nexus:" + x.id())).append(" (layer \"").append(x != null && x.dos() ? "B.Cu" : "F.Cu").append("\") (at ").append(xy(ox, oz)).append(")\n    (fp_text reference ").append(mot("X" + (k + 2))).append(" (at 0 0) (layer \"F.Fab\") (effects (font (size 0.8 0.8) (thickness 0.12))))\n    (fp_text value ").append(mot(x == null ? "pastilles" : x.piece().nom())).append(" (at 0 1) (layer \"F.Fab\") (effects (font (size 0.8 0.8) (thickness 0.12))))\n").append(q).append("  )\n"); }
        for (int i = 0; i < c.contour.length; i++) { float[] a = c.contour[i], b = c.contour[(i + 1) % c.contour.length]; s.append("  (gr_line (start ").append(xy(a[0], a[1])).append(") (end ").append(xy(b[0], b[1])).append(") (stroke (width 0.1) (type solid)) (layer \"Edge.Cuts\"))\n"); }
        for (var p : c.pistes) s.append("  (segment (start ").append(xy(p.x0(), p.z0())).append(") (end ").append(xy(p.x1(), p.z1())).append(") (width ").append(z(p.l())).append(") (layer \"").append(p.face() == 0 ? "F.Cu" : "B.Cu").append("\") (net 0))\n");
        for (var v : c.vias) if (v.d() > v.trou()) s.append("  (via (at ").append(xy(v.x(), v.z())).append(") (size ").append(z(v.d())).append(") (drill ").append(z(v.trou())).append(") (layers \"F.Cu\" \"B.Cu\") (net 0))\n"); else s.append("  (gr_circle (center ").append(xy(v.x(), v.z())).append(") (end ").append(xy(v.x() + v.trou() / 2, v.z())).append(") (stroke (width 0.05) (type solid)) (fill none) (layer \"Edge.Cuts\"))\n"); return s.append(")\n").toString();
    }
    static String xy(float x, float z) { return z(x + 50) + " " + z(z + 50); }
    static String z(float v) { return Trace.n(v).toString(); }
    static String mot(String s) { return "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\""; }
    private Kicad() {}
}
