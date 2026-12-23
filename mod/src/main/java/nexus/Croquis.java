package nexus;

import com.google.gson.*;
import java.util.*;
import net.minecraft.core.Direction;

/**
 * Un bion dessiné en 3D : des formes simples qu'on tire, qu'on creuse, vidées en coque avec leur couvercle ; et des pièces posées sur une face, qui font
 * elles-mêmes leurs trous. Tout est en mm dans le cube du plan. Une seule source : ce qu'on voit, ce qu'on vérifie et les STL sortent de `volume`.
 */
public final class Croquis {
    public static final int SOLIDES_MAX = 48, AJOUTS_MAX = 32, FIGES_MAX = 700, TROUS_MAX = 16, BOITES_MAX = 48; public static final String CONNECTEUR = "connecteur", USB = "usb", TROU = "trou", PIEDS = "pieds";
    /** Une forme : genre de Volume, ses deux coins, son arrondi, son axe (tube), sa couleur, et si elle creuse. */
    public record Solide(int genre, int[] a, int[] b, int r, int axe, int teinte, boolean creux) {
        Volume.Forme forme() { return new Volume.Forme(genre, new double[]{a[0], a[1], a[2]}, new double[]{b[0], b[1], b[2]}, Math.min(r, Math.min(b[0] - a[0], Math.min(b[1] - a[1], b[2] - a[2])) / 2.0), axe, teinte); }
        public Solide en(int[] a, int[] b) { return new Solide(genre, a, b, r, axe, teinte, creux); }
        /** À quelle distance de sa peau. */ public double distance(double x, double y, double z) { return forme().en(x, y, z); }
        public Solide peint(int t) { return new Solide(genre, a, b, r, axe, t, creux); }
        public Solide rond(int r) { return new Solide(genre, a, b, r, axe, teinte, creux); }
    }
    /** Une pièce sur une face : u, v en mm sur les deux autres axes (axe+1, axe+2). Sa profondeur se cherche : tirer la face l'emmène. */
    public record Ajout(String genre, Direction face, int u, int v, int taille) {
        /** Le rayon qu'elle prend sur la face. */
        public double rayon() { return genre.equals(CONNECTEUR) ? taille / 2.0 : genre.equals(USB) ? 6.5 : genre.equals(TROU) ? taille / 2.0 : 4; }
    }
    /** Un vrai circuit et ce qu'il porte : ses boîtes, ses trous de vis (x, z, diamètre) et le dessous de sa plaque (y), lus une fois pour toutes. */
    public record Carte(String nom, /** La pièce d'où il vient. */ String cle, int[] mm, float y, List<float[]> trous, List<float[]> boites, List<String> ids, /** Sans puce, ce qu'il fait tout seul (Mesure.direct). */ String direct, int[] ou, int rot) {
        public static Carte de(String nom, String cle, Circuit c) {
            var m = c.montee(); List<float[]> b = new ArrayList<>(), t = new ArrayList<>(); List<String> l = new ArrayList<>(); if (c.libre != null) l.addAll(c.libre.bilan().marche()); else for (var x : c.composants) l.add(x.id());
            // la plaque en 8 tranches au plus, puis les plus grosses boîtes de ce qu'elle porte
            var p = m.planche(); int pas = Math.max(1, (p.size() + 7) / 8); for (int i = 0; i < p.size(); i += pas) { float[] q = p.get(i).clone(); for (int k = i; k < Math.min(p.size(), i + pas); k++) for (int a = 0; a < 3; a++) { q[a] = Math.min(q[a], p.get(k)[a]); q[a + 3] = Math.max(q[a + 3], p.get(k)[a + 3]); } b.add(q); }
            m.composants.stream().sorted(Comparator.comparingDouble(q -> -(q[3] - q[0]) * (q[4] - q[1]) * (q[5] - q[2]))).limit(BOITES_MAX - b.size()).forEach(b::add);
            for (var v : c.vias) if (v.d() == v.trou() && v.trou() >= 1.8 && v.trou() <= 5 && t.size() < TROUS_MAX) t.add(new float[]{arr(v.x() + m.x), arr(v.z() + m.z), arr(v.trou())});
            List<float[]> r = new ArrayList<>(); for (float[] q : b) { float[] o = new float[8]; for (int i = 0; i < 6; i++) o[i] = arr(q[i]); o[6] = q[6]; r.add(o); } return new Carte(Plan.propre(nom, 48), cle, m.mm.clone(), arr(m.y), List.copyOf(t), List.copyOf(r), l.size() > 64 ? l.subList(0, 64) : List.copyOf(l), c.libre == null ? "" : c.libre.bilan().direct, new int[3], Rot.de(Direction.NORTH));
        }
        private static float arr(float v) { return Math.round(v * 100) / 100f; }
        public Carte en(int[] ou, int rot) { return new Carte(nom, cle, mm, y, trous, boites, ids, direct, ou, rot); }
        public int dim(int a) { return Rot.dim(rot, mm, Direction.Axis.values()[a]); }
        double[] point(double x, double y, double z) { double[] p = Rot.tourner(rot, x - mm[0] / 2.0, y - mm[1] / 2.0, z - mm[2] / 2.0); for (int a = 0; a < 3; a++) p[a] += ou[a] + dim(a) / 2.0; return p; }
        public Direction dessus() { return Rot.tourner(rot, Direction.UP); }
        /** Ses boîtes à leur place. */
        public List<float[]> placees() { List<float[]> l = new ArrayList<>(); for (float[] b : boites) { double[] p = point(b[0], b[1], b[2]), q = point(b[3], b[4], b[5]); float[] o = new float[8]; o[6] = b[6]; for (int a = 0; a < 3; a++) { o[a] = (float) Math.min(p[a], q[a]); o[a + 3] = (float) Math.max(p[a], q[a]); } l.add(o); } return l; }
        JsonObject json() { JsonObject o = new JsonObject(); o.addProperty("nom", nom); o.addProperty("cle", cle); o.add("mm", nombres(mm)); o.addProperty("y", y); JsonArray t = new JsonArray(), b = new JsonArray(), i = new JsonArray(); for (float[] v : trous) t.add(nombres(v)); for (float[] v : boites) b.add(nombres(Arrays.copyOf(v, 7))); ids.forEach(i::add); o.add("trous", t); o.add("boites", b); o.add("ids", i); o.add("ou", nombres(ou)); o.addProperty("rot", rot); if (!direct.isEmpty()) o.addProperty("direct", direct); return o; }
        static Carte lire(JsonObject o) {
            int[] m = entiers(o.getAsJsonArray("mm"), 3, 1, 256), ou = entiers(o.getAsJsonArray("ou"), 3, -256, 256); int r = o.get("rot").getAsInt(); exiger(Rot.bon(r), "orientation"); List<float[]> t = new ArrayList<>(), b = new ArrayList<>(); List<String> l = new ArrayList<>(); exiger(Univers.liste(o, "trous").size() <= TROUS_MAX && Univers.liste(o, "boites").size() <= BOITES_MAX && Univers.liste(o, "ids").size() <= 64, "circuit trop gros");
            for (JsonElement e : Univers.liste(o, "trous")) t.add(reels(e.getAsJsonArray(), 3, 0, 256)); for (JsonElement e : Univers.liste(o, "boites")) { float[] v = Arrays.copyOf(reels(e.getAsJsonArray(), 7, -1, 0xFFFFFF), 8); for (int i = 0; i < 6; i++) exiger(v[i] <= 257 && (i > 2 || v[i] <= v[i + 3]), "circuit"); b.add(v); }
            for (JsonElement e : Univers.liste(o, "ids")) { var q = Catalogue.PIECES.get(e.getAsString()); exiger(q != null && q.mm() != null, "composant inconnu"); l.add(q.id()); } return new Carte(Plan.propre(Univers.texte(o, "nom", "Circuit"), 48), Plan.propre(Univers.texte(o, "cle", ""), 128), m, reels(liste(o.get("y").getAsFloat()), 1, 0, 256)[0], List.copyOf(t), List.copyOf(b), List.copyOf(l), Set.of("bouton", "toujours").contains(Univers.texte(o, "direct", "")) ? Univers.texte(o, "direct", "") : "", ou, r);
        }
    }
    /** Le trou ou le renfort qu'un composant demande à la coque. cote : la face contre laquelle il s'appuie, ou null. */
    record Fige(boolean trou, Volume.Forme f, Direction cote) {}

    public final List<Solide> solides = new ArrayList<>(); public final List<Ajout> ajouts = new ArrayList<>(); /** Épaisseur de paroi ; 0 : plein. */ public int paroi = 3; /** Le côté qui s'ouvre ; null : aucun. */ public Direction couvercle; /** Tout se répète de l'autre côté. */ public boolean miroir; /** La puce a son logement. */ public boolean caler = true; public Carte carte; /** Ce qu'on a ajouté ou retiré au mm près, par-dessus tout ça ; null : rien. */ public Pixels pixels;
    /** Il est dessiné par-dessus une ancienne forme en cases, qui a déjà ses parois : pas de couvercle. */ boolean vieux;
    /** Dans une coque imprimée : les trous de ce qui viendra dedans. */ List<Fige> figes = List.of();

    // --- lire et écrire -------------------------------------------------------------------------------------------------------------------------
    static void exiger(boolean b, String m) { if (!b) throw new IllegalStateException("plan : " + m); }
    private static JsonArray liste(float... v) { return nombres(v); }
    static JsonArray nombres(int[] v) { JsonArray a = new JsonArray(); for (int i : v) a.add(i); return a; }
    static JsonArray nombres(float[] v) { JsonArray a = new JsonArray(); for (float f : v) if (f == Math.rint(f)) a.add((int) f); else a.add(f); return a; }
    static int[] entiers(JsonArray a, int n, int min, int max) { exiger(a.size() == n, n + " nombres"); int[] v = new int[n]; for (int i = 0; i < n; i++) { v[i] = a.get(i).getAsInt(); exiger(v[i] >= min && v[i] <= max, "nombre hors limites"); } return v; }
    static float[] reels(JsonArray a, int n, float min, float max) { exiger(a.size() == n, n + " nombres"); float[] v = new float[n]; for (int i = 0; i < n; i++) { v[i] = a.get(i).getAsFloat(); exiger(v[i] >= min && v[i] <= max, "nombre hors limites"); } return v; }
    JsonObject json(boolean nu) { return json(nu, false); }
    JsonObject json(boolean nu, boolean sansPixels) {
        JsonObject o = new JsonObject(); o.addProperty("paroi", paroi); if (couvercle != null) o.addProperty("couvercle", couvercle.get3DDataValue()); if (miroir) o.addProperty("miroir", true); if (!caler) o.addProperty("caler", false); JsonArray s = new JsonArray(), a = new JsonArray(), f = new JsonArray();
        for (Solide x : solides) s.add(nombres(new int[]{x.genre, x.a[0], x.a[1], x.a[2], x.b[0], x.b[1], x.b[2], x.r, x.axe, x.teinte, x.creux ? 1 : 0})); o.add("solides", s); for (Ajout x : ajouts) { JsonArray v = nombres(new int[]{x.face.get3DDataValue(), x.u, x.v, x.taille}), q = new JsonArray(); q.add(x.genre); q.addAll(v); a.add(q); } o.add("ajouts", a); if (pixels != null && !sansPixels && !pixels.vide()) o.addProperty("pixels", pixels.texte()); if (nu) return o;
        if (carte != null) o.add("carte", carte.json()); for (Fige x : figes) f.add(x.f == null ? new JsonArray() : json(x)); if (!f.isEmpty()) o.add("figes", f); return o;
    }
    private static JsonArray json(Fige x) { var f = x.f; return nombres(new float[]{x.trou ? 1 : 0, x.cote == null ? -1 : x.cote.get3DDataValue(), f.genre(), (float) f.a()[0], (float) f.a()[1], (float) f.a()[2], (float) f.b()[0], (float) f.b()[1], (float) f.b()[2], (float) f.r(), f.axe()}); }
    static Croquis lire(JsonObject o, int mm, int couleurs) {
        Croquis d = new Croquis(); d.paroi = o.get("paroi").getAsInt(); exiger(d.paroi >= 0 && d.paroi <= 16, "paroi de 0 à 16"); if (o.has("couvercle")) d.couvercle = cote(o.get("couvercle").getAsInt()); d.miroir = o.has("miroir") && o.get("miroir").getAsBoolean(); d.caler = !o.has("caler") || o.get("caler").getAsBoolean();
        exiger(Univers.liste(o, "solides").size() <= SOLIDES_MAX, SOLIDES_MAX + " formes au plus"); exiger(Univers.liste(o, "ajouts").size() <= AJOUTS_MAX, AJOUTS_MAX + " pièces sur les faces au plus"); exiger(Univers.liste(o, "figes").size() <= FIGES_MAX, "trop de trous");
        for (JsonElement e : Univers.liste(o, "solides")) { int[] v = entiers(e.getAsJsonArray(), 11, 0, 256); for (int i = 1; i < 4; i++) exiger(v[i] < v[i + 3] && v[i + 3] <= mm, "forme hors du cube"); exiger(v[0] <= 3 && v[7] <= 64 && v[8] <= 2 && v[9] >= 1 && v[9] <= couleurs && v[10] <= 1, "forme"); d.solides.add(new Solide(v[0], new int[]{v[1], v[2], v[3]}, new int[]{v[4], v[5], v[6]}, v[7], v[8], v[9], v[10] == 1)); }
        for (JsonElement e : Univers.liste(o, "ajouts")) { JsonArray a = e.getAsJsonArray(); String g = a.get(0).getAsString(); JsonArray r = new JsonArray(); for (int i = 1; i < a.size(); i++) r.add(a.get(i)); int[] v = entiers(r, 4, 0, 128); exiger(switch (g) { case CONNECTEUR -> v[3] == Connecteur.GRAND || v[3] == Connecteur.PLAT || v[3] == Connecteur.PETIT; case USB -> v[3] <= 1; case TROU -> v[3] >= 1 && v[3] <= 100; case PIEDS -> v[3] == 0; default -> false; }, "pièce de face"); d.ajouts.add(new Ajout(g, cote(v[0]), v[1], v[2], v[3])); }
        if (o.has("pixels")) d.pixels = Pixels.lire(o.get("pixels").getAsString(), mm, couleurs); if (o.has("carte")) d.carte = Carte.lire(o.getAsJsonObject("carte")); if (o.has("figes")) { d.figes = new ArrayList<>(); for (JsonElement e : o.getAsJsonArray("figes")) { float[] v = reels(e.getAsJsonArray(), 11, -300, 600); exiger(v[2] >= 0 && v[2] <= 3 && v[10] >= 0 && v[10] <= 2 && v[9] >= 0 && v[3] <= v[6] && v[4] <= v[7] && v[5] <= v[8], "trou"); d.figes.add(new Fige(v[0] == 1, new Volume.Forme((int) v[2], new double[]{v[3], v[4], v[5]}, new double[]{v[6], v[7], v[8]}, v[9], (int) v[10], 1), v[1] < 0 ? null : cote((int) v[1]))); } } return d;
    }
    private static Direction cote(int i) { exiger(i >= 0 && i < 6, "côté"); return Direction.from3DDataValue(i); }

    // --- les formes de départ -----------------------------------------------------------------------------------------------------------------------
    public static final String[] BASES = {"Cube", "Boîte", "Plaque", "Cylindre", "Boule"};
    public static Croquis neuf(int mm, int base, int teinte) {
        Croquis d = new Croquis(); d.paroi = mm <= 32 ? 2 : 3; int[] a = {0, 0, 0}, b = {mm, base == 1 ? mm / 2 : base == 2 ? Math.max(8, mm / 6) : mm, mm}; d.solides.add(new Solide(base == 3 ? Volume.TUBE : base == 4 ? Volume.BOULE : Volume.BOITE, a, b, base == 4 || mm <= 16 ? 0 : 2, 1, teinte, false)); d.couvercle = Direction.UP; if (base != 4 && mm >= Connecteur.PLAT) d.ajouts.add(new Ajout(CONNECTEUR, Direction.DOWN, mm / 2, mm / 2, Connecteur.PLAT)); return d;
    }
    /** Avec leurs jumelles de l'autre côté. */
    public List<Solide> tous(int mm) { if (!miroir) return solides; List<Solide> l = new ArrayList<>(); for (Solide s : solides) { l.add(s); if (s.a[0] + s.b[0] != mm) l.add(s.en(new int[]{mm - s.b[0], s.a[1], s.a[2]}, new int[]{mm - s.a[0], s.b[1], s.b[2]})); } return l; }
    public List<Ajout> surFaces(int mm) { if (!miroir) return ajouts; List<Ajout> l = new ArrayList<>(); for (Ajout s : ajouts) { l.add(s); int k = s.face.getAxis().ordinal(); if (s.genre.equals(PIEDS)) continue; if (k == 0) l.add(new Ajout(s.genre, s.face.getOpposite(), s.u, s.v, s.taille)); else if (k == 1 && s.v * 2 != mm) l.add(new Ajout(s.genre, s.face, s.u, mm - s.v, s.taille)); else if (k == 2 && s.u * 2 != mm) l.add(new Ajout(s.genre, s.face, mm - s.u, s.v, s.taille)); } return l; }

    // --- où est la peau ------------------------------------------------------------------------------------------------------------------------------
    /** Les formes seules, sans parois ni trous des pièces : sert à viser, et à trouver une face. */
    public static final class Masse {
        final List<Volume.Forme> pleins = new ArrayList<>(), creux = new ArrayList<>(); final int mm; final Pixels pixels;
        public Masse(Plan p) { mm = p.mm; pixels = p.dessin.pixels; for (Solide s : p.dessin.tous(mm)) (s.creux ? creux : pleins).add(s.forme()); pleins.addAll(p.anciennes()); }
        public double en(double x, double y, double z) { double m = 1000, c = 1000; for (var f : pleins) m = Math.min(m, f.en(x, y, z)); for (var f : creux) c = Math.min(c, f.en(x, y, z)); m = Math.max(m, -c); if (pixels == null) return m; byte v = pixels.en(x, y, z); return v == Pixels.RETIRE ? Math.max(m, .5) : v > 0 && v < Pixels.PEINT ? Math.min(m, -.5) : m; }
        /** Le premier point de matière en avançant ; null : rien. */
        public double[] rayon(double[] o, double[] d, double max) { if (pixels != null) return cases(o, d, max); double t = 0; double[] p = new double[3]; for (int n = 0; n < 900 && t < max; n++) { for (int i = 0; i < 3; i++) p[i] = o[i] + d[i] * t; double e = en(p[0], p[1], p[2]); if (e < .004) return p; t += Math.max(.02, e * .9); } return null; }
        /** Case par case : un pixel ajouté arrête, un pixel retiré laisse passer ; ailleurs, les formes. */
        private double[] cases(double[] o, double[] d, double max) {
            double t = 0; for (int i = 0; i < 3; i++) if (Math.abs(d[i]) > 1e-9) { double x = -o[i] / d[i], y = (mm - o[i]) / d[i]; if (o[i] < 0 || o[i] > mm) t = Math.max(t, Math.min(x, y)); } t = Math.max(0, t - .01); double[] p = new double[3];
            while (t < max) { double m = t + 1e-7, s = 1e9; int[] c = new int[3]; for (int i = 0; i < 3; i++) { double q = o[i] + d[i] * m; c[i] = (int) Math.floor(q); if (Math.abs(d[i]) > 1e-9) s = Math.min(s, ((d[i] > 0 ? c[i] + 1 : c[i]) - q) / d[i]); } double fin = m + Math.max(s, 0) + 1e-7; byte v = pixels.get(c[0], c[1], c[2]);
                if (v > 0 && v < Pixels.PEINT) { for (int i = 0; i < 3; i++) p[i] = o[i] + d[i] * t; return p; }
                if (v != Pixels.RETIRE) for (double h = t; h < fin; ) { for (int i = 0; i < 3; i++) p[i] = o[i] + d[i] * h; double e = 1000, f = 1000; for (var x : pleins) e = Math.min(e, x.en(p[0], p[1], p[2])); for (var x : creux) f = Math.min(f, x.en(p[0], p[1], p[2])); e = Math.max(e, -f); if (e < .004) return p; h += Math.max(.02, e * .9); } t = fin; }
            return null;
        }
        /** Où est la face de ce côté, en ce point ; NaN : pas de matière là. */
        public double surface(Direction f, double u, double v) { int k = f.getAxis().ordinal(), s = f.getAxisDirection().getStep(); double[] o = new double[3], d = new double[3]; o[k] = s > 0 ? mm + 2 : -2; o[(k + 1) % 3] = u; o[(k + 2) % 3] = v; d[k] = -s; double[] p = rayon(o, d, mm + 4); return p == null ? Double.NaN : Math.round(p[k] * 20) / 20.0; }
        /** La face est plate et entière autour, à ce rayon. */
        boolean plate(Ajout a, double r, boolean rond) { double s = surface(a.face, a.u, a.v); if (Double.isNaN(s)) return false; for (int i = 0; i < 8; i++) { double c = Math.cos(i * Math.PI / 4), d = Math.sin(i * Math.PI / 4), k = rond ? r : r / Math.max(Math.abs(c), Math.abs(d)); double q = surface(a.face, a.u + (k - .3) * c, a.v + (k - .3) * d); if (!(Math.abs(q - s) < .07)) return false; } return true; }
        /** Il a toute la face plate qu'il lui faut. */
        boolean tient(Ajout a) { boolean g = a.genre.equals(CONNECTEUR) && a.taille == Connecteur.GRAND; return plate(a, g ? 30 : a.rayon(), g || a.genre.equals(TROU)); }
        /** Lâché trop près d'un bord, il glisse vers le milieu de sa face jusqu'à tenir ; sinon il reste là, en rouge. */
        public Ajout glisser(Ajout a) {
            if (a.genre.equals(PIEDS) || tient(a)) return a; int du = Integer.signum(mm / 2 - a.u), dv = Integer.signum(mm / 2 - a.v);
            for (int i = 1; i <= 24; i++) for (int k = 1; k < 4; k++) { Ajout b = new Ajout(a.genre, a.face, a.u + ((k & 1) != 0 ? du * i : 0), a.v + ((k & 2) != 0 ? dv * i : 0), a.taille); if (tient(b)) return b; }
            for (int i = 1; i <= 24; i++) for (int j = 1; j <= 24; j++) { Ajout b = new Ajout(a.genre, a.face, a.u + du * i, a.v + dv * j, a.taille); if (i != j && tient(b)) return b; } return a;
        }
        /** Le plus loin que va la matière de ce côté. */
        double bord(Direction f) { int k = f.getAxis().ordinal(); double m = f.getAxisDirection().getStep() > 0 ? 0 : mm; for (var x : pleins) m = f.getAxisDirection().getStep() > 0 ? Math.max(m, x.b()[k]) : Math.min(m, x.a()[k]); int[][] e = pixels == null ? null : pixels.bornes(); if (e != null) m = f.getAxisDirection().getStep() > 0 ? Math.max(m, e[1][k]) : Math.min(m, e[0][k]); return m; }
    }
    static List<Connecteur> connecteurs(Plan p, Masse m) { List<Connecteur> l = new ArrayList<>(); for (Ajout a : p.dessin.surFaces(p.mm)) if (a.genre.equals(CONNECTEUR)) { double[] q = place(m, a); if (q != null && l.size() < Connecteur.MAX) l.add(new Connecteur((float) q[0], (float) q[1], (float) q[2], a.face, a.taille)); } return l; }
    static double[] place(Masse m, Ajout a) { double s = m.surface(a.face, a.u, a.v); if (Double.isNaN(s)) return null; int k = a.face.getAxis().ordinal(); double[] q = new double[3]; q[k] = s; q[(k + 1) % 3] = a.u; q[(k + 2) % 3] = a.v; return q; }
    /** La place de chaque pièce de face (x0 y0 z0 x1 y1 z1) : le pinceau n'y va pas, ni devant ni derrière. */
    public static List<double[]> gardes(Plan p, Masse m) { List<double[]> l = new ArrayList<>(); if (p.dessin != null) for (Ajout a : p.dessin.surFaces(p.mm)) { double[] q = a.genre.equals(PIEDS) ? null : place(m, a); if (q == null) continue; int k = a.face.getAxis().ordinal(), s = a.face.getAxisDirection().getStep(); double r = a.genre.equals(CONNECTEUR) && a.taille == Connecteur.GRAND ? 31 : a.rayon(), dedans = a.genre.equals(CONNECTEUR) ? PASSAGE : p.dessin.paroi + 1; double[] b = new double[6]; for (int i = 0; i < 3; i++) { b[i] = q[i] - (i == k ? s > 0 ? dedans : 10 : r); b[i + 3] = q[i] + (i == k ? s > 0 ? 10 : dedans : r); } l.add(b); } return l; }
    /** Où se collent les quatre pieds de cette face. */
    static List<double[]> pieds(Masse m, Direction f) {
        List<double[]> l = new ArrayList<>(); int k = f.getAxis().ordinal(); double b = m.bord(f), u0 = 1e9, u1 = -1e9, v0 = 1e9, v1 = -1e9; int s = f.getAxisDirection().getStep(), i = (k + 1) % 3, j = (k + 2) % 3; for (var x : m.pleins) if (Math.abs((s > 0 ? x.b()[k] : x.a()[k]) - b) < .1) { u0 = Math.min(u0, x.a()[i]); u1 = Math.max(u1, x.b()[i]); v0 = Math.min(v0, x.a()[j]); v1 = Math.max(v1, x.b()[j]); }
        if (u1 < u0 && m.pixels != null) { int[][] e = m.pixels.bornes(); if (e != null) { u0 = e[0][i]; u1 = e[1][i]; v0 = e[0][j]; v1 = e[1][j]; } }
        for (int e = 0; e < 4; e++) for (double r = 6.5; r < 24; r += 1) { double u = (e & 1) == 0 ? u0 + r : u1 - r, v = (e & 2) == 0 ? v0 + r : v1 - r; if (u1 - u0 < 2 * r + 2 || v1 - v0 < 2 * r + 2) break; Ajout a = new Ajout(PIEDS, f, (int) Math.round(u), (int) Math.round(v), 0); if (!m.plate(a, 4.5, true)) continue; l.add(place(m, a)); break; } return l;
    }

    // --- les trous que font les pièces -----------------------------------------------------------------------------------------------------------------------
    /** Le connecteur USB d'une carte, dans ses boîtes ; il regarde toujours son nord. null : elle n'en a pas. */
    static float[] usb(Catalogue.Piece p) { if (p.puce().isEmpty()) return null; for (float[] b : p.vue()) if ((int) b[6] == 0x969CAC && b[2] == 0) return b; return null; }
    /** On doit le voir ou l'entendre : la coque s'ouvre devant lui. */
    static boolean montre(Catalogue.Piece p) { return p.dehors() && !p.fait().equals("contact") || Set.of("lumiere", "son", "note").contains(p.fait()) || p.id().equals("ecran") || p.id().equals("ir"); }
    private static double cent(double v) { return Math.round(v * 100) / 100.0; }
    private static Volume.Forme boite(double[] a, double[] b, double jeu) { double[] c = new double[3], d = new double[3]; for (int i = 0; i < 3; i++) { c[i] = cent(Math.min(a[i], b[i]) - jeu); d[i] = cent(Math.max(a[i], b[i]) + jeu); } return new Volume.Forme(Volume.BOITE, c, d, 0, 0, 1); }
    private static double[] tire(double[] p, int k, double v) { double[] q = p.clone(); q[k] = v; return q; }
    /** Ce que ses composants et son circuit demandent à la coque : leur vrai contour, une ouverture devant ceux qu'on voit, un logement, des plots de vis. */
    static List<Fige> figer(Plan p, Masse m) {
        List<Fige> l = new ArrayList<>(p.dessin.figes);
        for (Plan.Compo c : p.composants) {
            var q = c.piece(); if (q.fait().equals("contact")) continue; Direction h = c.dessus(); int k = h.getAxis().ordinal(), s = h.getAxisDirection().getStep(); float[] usb = usb(q); double haut = s > 0 ? c.max(k) : c.min(k); int i = (k + 1) % 3, j = (k + 2) % 3; double[] mi = {(c.min(0) + c.max(0)) / 2.0, (c.min(1) + c.max(1)) / 2.0, (c.min(2) + c.max(2)) / 2.0};
            if (usb != null) {
                l.add(new Fige(true, boite(new double[]{c.min(0), c.min(1), c.min(2)}, new double[]{c.max(0), c.max(1), c.max(2)}, .25), null));
                if (p.dessin.caler && p.dessin.paroi > 0) { double bas = s > 0 ? c.min(k) : c.max(k), mur = m.surface(h.getOpposite(), mi[i], mi[j]); if (!Double.isNaN(mur) && Math.abs(bas - mur) <= 20) { double[] a = {c.min(0) - 1.8, c.min(1) - 1.8, c.min(2) - 1.8}, b = {c.max(0) + 1.8, c.max(1) + 1.8, c.max(2) + 1.8}; a[k] = s > 0 ? mur : bas - 2.5; b[k] = s > 0 ? bas + 2.5 : mur; l.add(new Fige(false, boite(a, b, 0), h.getOpposite())); } }
                // la prise sort par le nord de la carte : le trou de la prise, et la place du câble autour
                Direction n = Rot.tourner(c.rot(), Direction.NORTH); int t = n.getAxis().ordinal(), z = n.getAxisDirection().getStep(); float[] b = c.boites().get(q.vue().indexOf(usb)); double[] a0 = {b[0], b[1], b[2]}, b0 = {b[3], b[4], b[5]}; int u = (t + 1) % 3, w = (t + 2) % 3; double bout = z > 0 ? b0[t] : a0[t], mur = m.surface(n, (a0[u] + b0[u]) / 2, (a0[w] + b0[w]) / 2);
                if (!Double.isNaN(mur) && z * (mur - bout) >= -.5 && z * (mur - bout) <= 16) { l.add(new Fige(true, boite(tire(a0, t, bout - z), tire(b0, t, mur + z), .3), null)); if (z * (mur - bout) > 1.5) { double[] a1 = a0.clone(), b1 = b0.clone(); int large = b0[u] - a0[u] > b0[w] - a0[w] ? u : w; for (int e : new int[]{u, w}) { double x = (a0[e] + b0[e]) / 2, r = e == large ? 6.3 : 3.6; a1[e] = x - r; b1[e] = x + r; } l.add(new Fige(true, boite(tire(a1, t, bout + z * 1.2), tire(b1, t, mur + z), 0), null)); } } continue;
            }
            boolean vu = montre(q); double mur = vu ? m.surface(h, mi[i], mi[j]) : 0; vu &= !Double.isNaN(mur) && s * (mur - haut) >= -.5 && s * (mur - haut) <= 12;
            for (float[] b : c.boites()) { double[] a0 = {b[0], b[1], b[2]}, b0 = {b[3], b[4], b[5]}; if (vu && s * ((s > 0 ? b0[k] : a0[k]) - haut) > -2.6 && (s > 0 ? b0[k] - c.min(k) : c.max(k) - a0[k]) > 1.7) (s > 0 ? b0 : a0)[k] = mur + s; l.add(new Fige(true, boite(a0, b0, .2), null)); }
        }
        if (p.dessin.carte != null) {
            Carte c = p.dessin.carte; Direction h = c.dessus(); int k = h.getAxis().ordinal(), s = h.getAxisDirection().getStep(), i = (k + 1) % 3, j = (k + 2) % 3;
            for (float[] t : c.trous) { double[] o = c.point(t[0], c.y, t[1]); double mur = m.surface(h.getOpposite(), o[i], o[j]); if (Double.isNaN(mur) || s * (o[k] - mur) < .5) continue; double r = Math.max(2.6, t[2] / 2 + 1.4), fond = Math.max(mur * s + 1, o[k] * s - 6) * s; l.add(new Fige(false, tube(k, o[i], o[j], r, mur, o[k]), h.getOpposite())); l.add(new Fige(true, tube(k, o[i], o[j], avantTrou(t[2]), fond, o[k] + s), null)); }
        }
        return l;
    }
    private static Volume.Forme tube(int k, double u, double v, double r, double a, double b) { var f = Volume.Forme.tube(k, u, v, r, a, b, 1); for (int i = 0; i < 3; i++) { f.a()[i] = cent(f.a()[i]); f.b()[i] = cent(f.b()[i]); } return f; }
    /** La vis qui passe dans ce trou de circuit : M2, M2,5 ou M3 ; et le trou où elle mord. */
    static String vis(double trou) { return trou < 2.6 ? "M2" : trou < 3.1 ? "M2,5" : "M3"; }
    private static double avantTrou(double trou) { return trou < 2.6 ? .8 : trou < 3.1 ? 1.05 : 1.25; }

    // --- la pièce à imprimer ---------------------------------------------------------------------------------------------------------------------------------
    public static final int FERME = 0, CORPS = 1, COUVERCLE = 2; static final double LEVRE = 3, JEU = .2; /** Les fils passent derrière la plaque, sans aller percer la paroi d'en face. */ private static final double PASSAGE = 8.5;
    boolean ouvre() { return !vieux && couvercle != null && paroi > 0 && solides.stream().anyMatch(s -> !s.creux); }
    /** Où passe la coupe du couvercle : sous son plafond, ou au milieu d'une boule. */
    double coupe(Plan p) { int k = couvercle.getAxis().ordinal(), s = couvercle.getAxisDirection().getStep(); double b = s > 0 ? 0 : p.mm; Volume.Forme f = null; for (Solide x : tous(p.mm)) if (!x.creux) { var g = x.forme(); double v = s > 0 ? g.b()[k] : g.a()[k]; if (f == null || s * (v - b) > 0) { b = v; f = g; } } return b - s * Math.max(paroi, f != null && f.courbe(k) ? f.rond(k) : 0); }
    /** @param part FERME, CORPS ou COUVERCLE @param fin avec le logement exact de chaque connecteur ; sinon la forme seule, plus légère */
    static Volume volume(Plan p, int part, boolean fin) {
        Croquis d = p.dessin; Volume v = new Volume(); Masse m = new Masse(p); v.paroi = d.paroi; for (Solide s : d.tous(p.mm)) (s.creux ? v.trous : v.pleins).add(s.forme()); v.cases.addAll(p.anciennes()); v.pixels = d.pixels != null && d.pixels.vide() ? null : d.pixels; v.taille = p.mm; if (!d.ouvre()) part = FERME; Direction k = part == FERME ? null : d.couvercle; int t = p.dessin.solides.isEmpty() ? 1 : p.dessin.solides.get(0).teinte;
        for (Fige f : figer(p, m)) if (f.trou) v.trous.add(f.f); else ranger(v, part, k, f.cote, List.of(f.f));
        for (Connecteur c : connecteurs(p, m)) { Volume x = new Volume(); c.loger(x, x.pleins, t); ranger(v, part, k, c.vers(), fin ? x.pleins : x.pleins.subList(0, 1)); if (!fin) continue; if (c.plaque()) { var g = x.trous.get(1); int a = c.vers().getAxis().ordinal(); double q = new double[]{c.x(), c.y(), c.z()}[a]; if (c.vers().getAxisDirection().getStep() > 0) g.a()[a] = q - PASSAGE; else g.b()[a] = q + PASSAGE; } v.trous.addAll(x.trous); if (part == FERME || part == COUVERCLE == (c.vers() == k)) v.reliefs.addAll(x.reliefs); }
        for (Ajout a : d.surFaces(p.mm)) { if (a.genre.equals(PIEDS)) { for (double[] q : pieds(m, a.face)) percer(v, a.face, q, 4.1, 4.1, -1, 1, true); continue; } double[] q = place(m, a); if (q == null) continue; int e = d.paroi > 0 ? d.paroi : p.mm;
            if (a.genre.equals(TROU)) percer(v, a.face, q, a.taille / 2.0, a.taille / 2.0, -1, e + (d.paroi > 0 ? 6 : 1), true);
            if (a.genre.equals(USB)) { boolean u = a.taille == 0 == (a.face.getAxis().ordinal() != 2); percer(v, a.face, q, u ? 1.8 : 4.7, u ? 4.7 : 1.8, -1, Math.min(e, 40) + 1, false); if (d.paroi > 1) percer(v, a.face, q, u ? 3.6 : 6.3, u ? 6.3 : 3.6, -1, e - 1.2, false); } }
        if (d.vieux) { v.cases.addAll(v.renforts); v.renforts.clear(); } if (part == FERME) return v; int a = k.getAxis().ordinal(), s = k.getAxisDirection().getStep(); double plan = d.coupe(p); double[] lo = {-9, -9, -9}, hi = {p.mm + 9, p.mm + 9, p.mm + 9}; if (part == CORPS == s > 0) hi[a] = plan; else lo[a] = plan; var g = new Volume.Forme(Volume.BOITE, lo, hi, 0, 0, t);
        if (part == CORPS) { v.garde = g; return v; } v.coupe = g; double[] l0 = lo.clone(), l1 = hi.clone(); l0[a] = Math.min(plan - s * LEVRE, plan + s * .5); l1[a] = Math.max(plan - s * LEVRE, plan + s * .5); v.levre = new Volume.Forme(Volume.BOITE, l0, l1, 0, 0, t); v.jeu = JEU; return v;
    }
    private static void ranger(Volume v, int part, Direction k, Direction cote, List<Volume.Forme> l) { boolean la = part != FERME && cote == k; if (part == COUVERCLE && la) v.apres.addAll(l); else if (part == FERME || !la) v.renforts.addAll(l); }
    private static void percer(Volume v, Direction f, double[] q, double ru, double rv, double p0, double p1, boolean rond) { int k = f.getAxis().ordinal(), s = f.getAxisDirection().getStep(), i = (k + 1) % 3, j = (k + 2) % 3; double[] a = q.clone(), b = q.clone(); a[i] -= ru; b[i] += ru; a[j] -= rv; b[j] += rv; double g = q[k] - s * p0, h = q[k] - s * p1; a[k] = Math.min(g, h); b[k] = Math.max(g, h); v.trous.add(new Volume.Forme(rond ? Volume.TUBE : Volume.PLAQUE, a, b, rond ? 0 : Math.min(ru, rv) * .6, k, 1)); }

    // --- ce qui ne va pas --------------------------------------------------------------------------------------------------------------------------------------
    static void soucis(Plan p, Moule o, List<Plan.Souci> l) {
        Croquis d = p.dessin; Masse m = new Masse(p); if (o.matiere < 1) return; List<float[]> autres = new ArrayList<>(); List<String> noms = new ArrayList<>(); for (var c : p.composants) if (!c.piece().fait().equals("contact")) for (float[] b : c.boites()) { autres.add(b); noms.add(c.piece().nom()); } if (d.carte != null) for (float[] b : d.carte.placees()) { autres.add(b); noms.add("le circuit"); }
        var f = d.surFaces(p.mm); for (int i = 0; i < f.size(); i++) { Ajout a = f.get(i); String n = nom(a); if (a.genre.equals(PIEDS)) { if (pieds(m, a.face).size() < 4) l.add(new Plan.Souci(false, "Pas la place pour quatre pieds", -1, -1)); continue; } double[] q = place(m, a); if (q == null) { l.add(new Plan.Souci(true, n + " n'est plus sur la coque", -1, -1)); continue; }
            boolean c = a.genre.equals(CONNECTEUR); if (!m.tient(a)) l.add(new Plan.Souci(c, n + (c ? " déborde : il lui faut une face plate" : " déborde de sa face"), -1, -1, q));
            for (int j = 0; j < i; j++) { Ajout b = f.get(j); double[] r = b.face == a.face && !b.genre.equals(PIEDS) ? place(m, b) : null; if (r == null || Math.abs(r[a.face.getAxis().ordinal()] - q[a.face.getAxis().ordinal()]) > 1) continue; double e = a.rayon() + b.rayon(); if (Math.abs(a.u - b.u) < e && Math.abs(a.v - b.v) < e && (!a.genre.equals(TROU) || !b.genre.equals(TROU) || Math.hypot(a.u - b.u, a.v - b.v) < e)) l.add(new Plan.Souci(true, n + " et " + nom(b).toLowerCase(Locale.ROOT) + " se touchent", -1, -1, q)); } }
        if (d.pixels != null) { Volume v = volume(p, FERME, false); double[] q = d.pixels.flottant(v.pleins.isEmpty() && v.cases.isEmpty(), x -> v.nu(x[0], x[1], x[2])); if (q != null) l.add(new Plan.Souci(true, "Des pixels ne tiennent à rien : il faut qu'une face se touche", -1, -1, q)); if (d.pixels.texte().length() > Pixels.TEXTE_MAX) l.add(new Plan.Souci(true, "Trop de petits détails : gomme, ou prends un plus gros pinceau", -1, -1)); }
        // les vis des connecteurs et du circuit ne doivent rencontrer personne
        for (Connecteur c : connecteurs(p, m)) { Volume x = new Volume(); c.loger(x, x.pleins, 1); String n = null; for (int i = 0; i < x.trous.size() && n == null; i++) n = touche(x.trous.get(i), autres, noms); if (n != null) l.add(new Plan.Souci(true, "Le connecteur (" + cote(c.vers()) + ") et ses vis traversent " + n, -1, -1, new double[]{c.x(), c.y(), c.z()})); }
        // l'ouverture d'un composant (sa prise USB, son écran) ne sort pas sous une plaque
        var trous = p.composants.isEmpty() ? List.<Fige>of() : figer(p, m); for (Connecteur c : connecteurs(p, m)) { int k = c.vers().getAxis().ordinal(); double[] a = {c.x(), c.y(), c.z()}, b = a.clone(); for (int i = 0; i < 3; i++) { double r = i == k ? 1 : c.taille() / 2.0; a[i] -= r; b[i] += r; } for (Fige z : trous) if (z.trou() && touche(z.f(), List.of(new float[]{(float) a[0], (float) a[1], (float) a[2], (float) b[0], (float) b[1], (float) b[2]}), List.of("")) != null) { l.add(new Plan.Souci(true, "Le connecteur (" + cote(c.vers()) + ") bouche une ouverture : écarte-le", -1, -1, new double[]{c.x(), c.y(), c.z()})); break; } }
        if (d.carte != null) { Carte c = d.carte; boolean sort = false, mord = false; String n = null; for (float[] b : c.placees()) { for (int k = 0; k < 3; k++) sort |= b[k] < -.01 || b[k + 3] > p.mm + .01; mord |= o.combien(new double[]{b[0], b[1], b[2]}, new double[]{b[3], b[4], b[5]}, .3) > 0; for (var q : p.composants) if (n == null) n = touche(boite(new double[]{q.min(0), q.min(1), q.min(2)}, new double[]{q.max(0), q.max(1), q.max(2)}, 0), List.of(b), List.of(q.piece().nom())); }
            double[] ou = c.point(c.mm[0] / 2.0, c.y, c.mm[2] / 2.0); if (sort || mord) l.add(new Plan.Souci(true, "Le circuit n'entre pas : " + (sort ? "il dépasse" : "il touche la coque"), -1, -1, ou)); else if (n != null) l.add(new Plan.Souci(true, "Le circuit touche " + n, -1, -1, ou)); if (c.trous.isEmpty()) l.add(new Plan.Souci(false, "Ce circuit n'a pas de trou de vis : il faudra le coller", -1, -1, ou));
            // du plot au dernier filet : ce que la vis traverse vraiment
            Direction h = c.dessus(); int k = h.getAxis().ordinal(), s = h.getAxisDirection().getStep(); for (float[] t : c.trous) { double[] a = c.point(t[0], c.y, t[1]); double[] b = a.clone(); b[k] -= s * 6; List<float[]> r = new ArrayList<>(); List<String> z = new ArrayList<>(); for (var q : p.composants) for (float[] e : q.boites()) { r.add(e); z.add(q.piece().nom()); } String q = touche(boite(tire(a, k, a[k] - s), b, .8), r, z); if (q != null) { l.add(new Plan.Souci(true, "Une vis du circuit traverse " + q, -1, -1, a)); break; } if (Double.isNaN(m.surface(h.getOpposite(), a[(k + 1) % 3], a[(k + 2) % 3]))) { l.add(new Plan.Souci(false, "Un trou de vis du circuit n'a rien derrière lui", -1, -1, a)); break; } } }
        double[] fin = o.fin(1.2); if (fin != null) l.add(new Plan.Souci(false, "Paroi trop fine : moins de 1,2 mm", -1, -1, fin));
        boolean plein = !p.composants.isEmpty() || d.carte != null; if (d.paroi == 0 && !d.solides.isEmpty() && plein) l.add(new Plan.Souci(false, "Tout est plein : vide-le pour y mettre quelque chose", -1, -1)); else if (plein && !d.ouvre() && !d.solides.isEmpty()) l.add(new Plan.Souci(false, "Sans couvercle, on ne peut rien mettre dedans", -1, -1));
        // ce que porte le couvercle s'imprime avec lui
        Direction bas = d.ouvre() ? d.couvercle.getOpposite() : Direction.DOWN; double[] su = o.surplomb(bas, 24, d.ouvre() ? d.coupe(p) - (connecteurs(p, m).stream().anyMatch(c -> c.vers() == d.couvercle) ? d.couvercle.getAxisDirection().getStep() * 9 : 0) : Double.NaN); if (su != null) l.add(new Plan.Souci(false, d.ouvre() ? "Un dessous s'imprimerait dans le vide" : "Son plafond s'imprimerait dans le vide : ajoute un couvercle", -1, -1, su));
    }
    /** Lâché sur les vis d'un connecteur ou sur un autre composant : la place libre la plus proche. Aucune : là où on l'a lâché, et l'alerte le dit. */
    public static Plan.Compo ecarter(Plan p, Masse m, Plan.Compo z) {
        List<Volume.Forme> vis = new ArrayList<>(); for (Connecteur c : connecteurs(p, m)) { Volume x = new Volume(); c.loger(x, x.pleins, 1); vis.addAll(x.trous); }
        java.util.function.Predicate<Plan.Compo> gene = q -> { if (p.sort(q)) return true; for (var o : p.composants) if (o.croise(q)) return true; List<float[]> b = List.of(q.boites().toArray(float[][]::new)); List<String> n = Collections.nCopies(b.size(), "x"); for (var v : vis) if (touche(v, b, n) != null) return true; return false; };
        long avant = p.soucis().stream().filter(Plan.Souci::bloque).count(); if (!gene.test(z) && seul(p, z, avant)) return z;
        int pas = Math.max(1, p.mm / 24); List<int[]> l = new ArrayList<>(); for (int x = -12; x <= 12; x++) for (int y = -12; y <= 12; y++) for (int k = -12; k <= 12; k++) l.add(new int[]{x * pas, y * pas, k * pas}); l.sort(Comparator.comparingInt(d -> d[0] * d[0] + d[1] * d[1] + d[2] * d[2]));
        int essais = 0; int[] vu = null; for (int[] d : l) { var q = z.en(new int[]{z.x() + d[0], z.y() + d[1], z.z() + d[2]}); if (gene.test(q) || vu != null && Math.abs(vu[0] - d[0]) + Math.abs(vu[1] - d[1]) + Math.abs(vu[2] - d[2]) < 3 * pas) continue; vu = d; if (seul(p, q, avant)) return q; if (++essais == 10) break; }
        return z;
    }
    private static boolean seul(Plan p, Plan.Compo z, long avant) { Plan q = p.copie(); q.composants.add(z); return q.soucis().stream().filter(Plan.Souci::bloque).count() <= avant; }
    private static String touche(Volume.Forme f, List<float[]> l, List<String> noms) { for (int i = 0; i < l.size(); i++) { float[] b = l.get(i); boolean la = true; for (int k = 0; k < 3; k++) la &= b[k] < f.b()[k] - .05 && b[k + 3] > f.a()[k] + .05; if (la) return noms.get(i); } return null; }
    public static String cote(Direction d) { return switch (d) { case UP -> "dessus"; case DOWN -> "dessous"; case NORTH -> "devant"; case SOUTH -> "derrière"; case EAST -> "à gauche"; case WEST -> "à droite"; }; }
    public static String nom(Ajout a) { return switch (a.genre) { case CONNECTEUR -> a.taille == Connecteur.GRAND ? "Le connecteur à couronne" : a.taille == Connecteur.PETIT ? "Le petit connecteur" : "Le connecteur"; case USB -> "Le trou USB"; case TROU -> "Le trou de " + a.taille + " mm"; default -> "Les pieds"; }; }

    // --- poser une pièce sur une face -----------------------------------------------------------------------------------------------------------------------------
    /** Ce composant contre cette face : ce qu'on voit affleure dehors, une carte y présente sa prise USB, le reste se range derrière la paroi. null : pas de face là. */
    public static Plan.Compo contre(Plan p, Masse m, String id, Direction f, int u, int v) {
        var q = Catalogue.PIECES.get(id); double mur = m.surface(f, u, v); if (Double.isNaN(mur)) return null; int k = f.getAxis().ordinal(), s = f.getAxisDirection().getStep(), e = p.dessin.paroi; int r = -1; float[] usb = usb(q); if (usb != null) { Direction haut = k == 1 ? Direction.NORTH : Direction.UP; for (int i = 0; i < 24 && r < 0; i++) if (Rot.tourner(i, Direction.NORTH) == f && Rot.tourner(i, Direction.UP) == haut) r = i; } else for (int i = 0; i < 24 && r < 0; i++) { int x = (Rot.de(Direction.NORTH) + i) % 24; if (Rot.tourner(x, Direction.UP) == f) r = x; }
        var c = new Plan.Compo(id, 0, 0, 0, r); double bout = montre(q) || q.fait().equals("contact") ? mur : mur - s * e; int[] o = new int[3]; o[k] = (int) (s > 0 ? Math.floor(bout + 1e-6) - c.dim(k) : Math.ceil(bout - 1e-6)); int i = (k + 1) % 3, j = (k + 2) % 3; o[i] = u - c.dim(i) / 2; o[j] = v - c.dim(j) / 2;
        // une carte se pose au fond de la coque, sur son logement
        if (usb != null && k != 1) { double sol = m.surface(Direction.DOWN, o[0] + c.dim(0) / 2.0, o[2] + c.dim(2) / 2.0); if (!Double.isNaN(sol) && v(k, u, v) < sol + 16) o[1] = (int) Math.ceil(sol + e + 6); } entre(p, m, o, new int[]{c.dim(0), c.dim(1), c.dim(2)}, k); return c.en(o);
    }
    private static int v(int k, int u, int v) { return k == 0 ? u : k == 2 ? v : 999; }
    /** Le circuit, son dessous vers cette face, à 5 mm de la paroi : la place des vis et des pattes. */
    public static Carte contre(Plan p, Masse m, Carte c, Direction f, int u, int v) {
        double mur = m.surface(f, u, v); if (Double.isNaN(mur)) return null; int k = f.getAxis().ordinal(), s = f.getAxisDirection().getStep(), r = -1; for (int i = 0; i < 24 && r < 0; i++) { int x = (Rot.de(Direction.NORTH) + i) % 24; if (Rot.tourner(x, Direction.UP) == f.getOpposite()) r = x; }
        Carte d = c.en(new int[3], r); int[] o = new int[3]; int i = (k + 1) % 3, j = (k + 2) % 3; double bout = mur - s * (p.dessin.paroi + Math.max(0, 5 - c.y)); o[k] = (int) (s > 0 ? Math.floor(bout + 1e-6) - d.dim(k) : Math.ceil(bout - 1e-6)); o[i] = u - d.dim(i) / 2; o[j] = v - d.dim(j) / 2; entre(p, m, o, new int[]{d.dim(0), d.dim(1), d.dim(2)}, k); return d.en(o, r);
    }
    /** Lâché près d'un bord, il glisse entre les parois voisines : personne ne vise au mm. */
    private static void entre(Plan p, Masse m, int[] o, int[] dim, int k) {
        double[] c = new double[3]; for (int a = 0; a < 3; a++) { if (a != k) o[a] = Math.clamp(o[a], 0, Math.max(0, p.mm - dim[a])); c[a] = o[a] + dim[a] / 2.0; }
        for (int a = 0; a < 3; a++) { if (a == k) continue; Direction h = Direction.fromAxisAndDirection(Direction.Axis.values()[a], Direction.AxisDirection.POSITIVE); double hi = m.surface(h, c[(a + 1) % 3], c[(a + 2) % 3]), lo = m.surface(h.getOpposite(), c[(a + 1) % 3], c[(a + 2) % 3]); if (Double.isNaN(hi) || Double.isNaN(lo)) continue; int bas = (int) Math.ceil(lo + p.dessin.paroi), haut = (int) Math.floor(hi - p.dessin.paroi) - dim[a]; if (bas <= haut) o[a] = Math.clamp(o[a], bas, haut); }
    }
    /** Un cube plus grand ou plus petit autour du même dessin, posé sur son fond. false : il n'y tient pas. */
    static boolean recadrer(Plan p, int t) {
        Croquis d = p.dessin; int e = Math.floorDiv(t - p.mm, 2); int[] de = {e, 0, e}; for (Solide s : d.solides) for (int i = 0; i < 3; i++) if (s.a[i] + de[i] < 0 || s.b[i] + de[i] > t) return false; for (Ajout a : d.ajouts) { int k = a.face.getAxis().ordinal(), u = a.u + de[(k + 1) % 3], v = a.v + de[(k + 2) % 3]; if (u < 0 || v < 0 || u > t || v > t) return false; }
        if (d.pixels != null) { Pixels q = d.pixels.ailleurs(t, e, 0, e); if (q == null) return false; d.pixels = q; }
        d.solides.replaceAll(s -> s.en(new int[]{s.a[0] + e, s.a[1], s.a[2] + e}, new int[]{s.b[0] + e, s.b[1], s.b[2] + e})); d.ajouts.replaceAll(a -> { int k = a.face.getAxis().ordinal(); return new Ajout(a.genre, a.face, a.u + de[(k + 1) % 3], a.v + de[(k + 2) % 3], a.taille); }); p.composants.replaceAll(c -> c.en(new int[]{c.x() + e, c.y(), c.z() + e})); if (d.carte != null) d.carte = d.carte.en(new int[]{d.carte.ou[0] + e, d.carte.ou[1], d.carte.ou[2] + e}, d.carte.rot); p.mm = t; return true;
    }
}
