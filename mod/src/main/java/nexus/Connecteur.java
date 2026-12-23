package nexus;

import com.google.gson.*;
import io.netty.buffer.ByteBuf;
import java.util.*;
import net.minecraft.core.Direction;

/**
 * Un connecteur de bion : le même partout, ni mâle ni femelle, quatre sens. Une pièce dit seulement où elle en a (`connecteurs`).
 * Le motif est celui de Mysonied : une couronne de 4 dents et 4 creux, et au milieu un disque à trois anneaux (+5V, DATA, GND).
 * Le petit (16) tient au milieu de toutes les faces ; le grand (64) est le même avec la couronne autour : les deux se branchent ensemble.
 * Cotes : connecteur-bion, connecteur.scad (couronne) et pcb/cotes_v4 (disque, clés). Jamais essayé en vrai.
 * @param x en mm depuis le coin de la pièce au repos ; vers : le côté qu'il regarde
 */
public record Connecteur(float x, float y, float z, Direction vers, int taille) {
    public static final int GRAND = 64, PETIT = 16, MAX = 32;
    private static final Direction[] COTES = Direction.values(); private static final Direction.Axis[] AXES = Direction.Axis.values();

    // --- le lire -----------------------------------------------------------------------------------------------------------------------
    /** `"connecteurs": ["sud", {"vers": "haut", "ou": [32, 64, 32], "taille": 64}]`. Un nom seul : au milieu de ce côté, le plus grand qui tient. */
    static List<Connecteur> lire(JsonObject o, List<Integer> t) {
        List<Connecteur> l = new ArrayList<>(); if (Univers.liste(o, "connecteurs").size() > MAX) throw new IllegalStateException("connecteurs : " + MAX + " au plus");
        for (JsonElement e : Univers.liste(o, "connecteurs")) {
            JsonObject c = e.isJsonObject() ? e.getAsJsonObject() : new JsonObject(); Direction d = cote(e.isJsonObject() ? Univers.texte(c, "vers", "") : e.getAsString()); if (d == null) throw new IllegalStateException("connecteurs : vers = nord, sud, est, ouest, haut ou bas");
            int a = d.getAxis().ordinal(); int[] m = {t.get(0), t.get(1), t.get(2)}; float[] p = {m[0] / 2f, m[1] / 2f, m[2] / 2f}; p[a] = d.getAxisDirection() == Direction.AxisDirection.POSITIVE ? m[a] : 0;
            if (c.has("ou")) for (int i = 0; i < 3; i++) { p[i] = c.getAsJsonArray("ou").get(i).getAsFloat(); if (!(p[i] >= 0 && p[i] <= m[i])) throw new IllegalStateException("connecteurs : hors de la pièce"); }
            int s = c.has("taille") ? c.get("taille").getAsInt() : Math.min(m[(a + 1) % 3], m[(a + 2) % 3]) >= GRAND ? GRAND : PETIT; if (s != GRAND && s != PETIT) throw new IllegalStateException("connecteurs : taille " + PETIT + " ou " + GRAND);
            l.add(new Connecteur(p[0], p[1], p[2], d, s));
        }
        return List.copyOf(l);
    }
    static Direction cote(String s) { return switch (s) { case "nord" -> Direction.NORTH; case "sud" -> Direction.SOUTH; case "est" -> Direction.EAST; case "ouest" -> Direction.WEST; case "haut" -> Direction.UP; case "bas" -> Direction.DOWN; default -> null; }; }
    public String cote() { return switch (vers) { case NORTH -> "nord"; case SOUTH -> "sud"; case EAST -> "est"; case WEST -> "ouest"; case UP -> "haut"; case DOWN -> "bas"; }; }
    JsonObject json() { JsonObject o = new JsonObject(); JsonArray a = new JsonArray(); a.add(x); a.add(y); a.add(z); o.addProperty("vers", cote()); o.add("ou", a); o.addProperty("taille", taille); return o; }
    static void ecrire(ByteBuf b, List<Connecteur> l) { b.writeByte(l.size()); for (Connecteur c : l) { b.writeFloat(c.x); b.writeFloat(c.y); b.writeFloat(c.z); b.writeByte(c.vers.get3DDataValue()); b.writeByte(c.taille); } }
    static List<Connecteur> lire(ByteBuf b) { int n = Math.min(b.readUnsignedByte(), MAX); List<Connecteur> l = new ArrayList<>(); for (int i = 0; i < n; i++) l.add(new Connecteur(b.readFloat(), b.readFloat(), b.readFloat(), Direction.from3DDataValue(b.readByte()), b.readByte())); return List.copyOf(l); }

    // --- sa forme ----------------------------------------------------------------------------------------------------------------------
    /** Couronne : rayons, hauteur des dents, fond des creux ; demi-angles d'une dent à son sommet, au plan de contact et à son pied. */
    public static final float R0 = 21, R1 = 30, DENT = 2, CREUX = 2.2f, JEU = .25f; public static final double SOMMET = 16.9, PLAN = 21.9, PIED = 26.9;
    /** Le disque : sa poche ; les clés du petit : hauteur, fond, bande plate le long des axes, bord. */
    static final float POCHE = 6.55f, FOND = 2.225f, CLE = 1, SERRURE = 1.2f, BANDE = 2, BORD = 7.5f;
    /** Sa hauteur en mm au-dessus du plan de contact, en ce point (vu de face, u à droite, v en haut). Une dent en face d'un creux, dans les quatre sens. */
    public static double relief(int taille, double u, double v) {
        double r = Math.hypot(u, v); if (r < POCHE) return -FOND;
        double x = Math.abs(u), y = Math.abs(v); boolean droit = u * v < 0; if (droit) { double k = x; x = y; y = k; }   // un quart de tour ramène tout dans le premier quart
        if (x < BORD && y < BORD) { if (taille == PETIT && r > POCHE + .15 && y >= BANDE + .1 && x >= y + .07 && x < BORD - .15) return CLE; if (x >= BANDE - .15 && y >= x - .07 && y > BANDE) return -SERRURE; }
        if (taille != GRAND || r < R0 || r > R1) return 0;
        double a = Math.abs((Math.toDegrees(Math.atan2(v, u)) + 360) % 90 - 22.5); a = Math.min(a, 90 - a);
        double h = a >= PIED ? -CREUX : Math.min(DENT, (PLAN - a) / (PLAN - SOMMET) * DENT); return h > 0 && r < R0 + JEU ? 0 : h;
    }
    /** Un aimant se colle là : une dent, un pôle ; un creux, l'autre. Son fond, ou NaN. */
    static double aimant(int taille, double u, double v, double marge) {
        for (int k = 0; k < 8; k++) { double a = Math.toRadians(22.5 + 45 * k); if (taille == GRAND && Math.hypot(u - 25.5 * Math.cos(a), v - 25.5 * Math.sin(a)) < 3.1 + marge) return (k % 2 == 0 ? DENT : -CREUX) - 3.2; }
        if (taille == PETIT) for (int k = 0; k < 8; k++) { double c = 6.6, s = 4.34; if (k > 3) { c = 4.34; s = 6.6; } double[] t = {Math.cos(k % 4 * Math.PI / 2), Math.sin(k % 4 * Math.PI / 2)}; double x = c * t[0] - s * t[1], y = c * t[1] + s * t[0]; if (Math.hypot(u - x, v - y) < 1.03 + marge) return (k > 3 ? -SERRURE : CLE) - 2; }
        return Double.NaN;
    }
    /** Ce qu'il lui faut d'épaisseur derrière le plan de contact, trous d'aimants compris. */ static double fond(int taille) { return taille == GRAND ? CREUX + 3.2 + .8 : SERRURE + 2 + .8; }
    /** Deux directions de la face, u × v = dehors : le même dessin partout, jamais en miroir. */
    public static int[] axes(Direction d) { int a = d.getAxis().ordinal(); return d.getAxisDirection() == Direction.AxisDirection.POSITIVE ? new int[]{(a + 1) % 3, (a + 2) % 3} : new int[]{(a + 2) % 3, (a + 1) % 3}; }

    // --- où il est, une fois la pièce posée -----------------------------------------------------------------------------------------------
    /** En mm dans le bloc : le point, et vers où il regarde. */
    record Place(Posee sur, int n, Connecteur c, double[] p, Direction vers) {
        /** Face à face et alignés, au mm près : une pièce posée sur la grille est centrée dans ses cases. saut : l'autre est dans le bloc d'à côté. */
        boolean clipse(Place o, int[] saut) { return vers == o.vers.getOpposite() && pres(o, saut); }
        boolean pres(Place o, int[] saut) { for (int i = 0; i < 3; i++) if (Math.abs(p[i] - o.p[i] - saut[i]) > PRES) return false; return true; }
    }
    private static final double PRES = 1.1;
    private static final int[] ICI = {0, 0, 0};
    static int[] saut(Direction d) { return d == null ? ICI : new int[]{d.getStepX() * 1024, d.getStepY() * 1024, d.getStepZ() * 1024}; }
    /** Sa place réelle sur la pièce : le dos d'une face est au fond de sa case, sauf si elle est posée au mm. */
    static double[] ici(Catalogue.Bion b, Connecteur c, boolean exacte) { int[] t = b.enMm(); return new double[]{c.x - t[0] / 2.0, c.y - t[1] / 2.0, b.plaque() && !exacte ? (c.vers == Direction.SOUTH ? 8 : c.z - 8) : c.z - t[2] / 2.0}; }
    static List<Place> places(Posee s) {
        var b = s.pose.bion(); if (b == null || b.connecteurs().isEmpty()) return List.of(); List<Place> l = new ArrayList<>(b.connecteurs().size()); var m = s.pose.boite().getCenter().scale(1024);
        for (int n = 0; n < b.connecteurs().size(); n++) { Connecteur c = b.connecteurs().get(n); double[] v = ici(b, c, s.pose.montee()); v = Rot.tourner(s.pose.rot(), v[0], v[1], v[2]); l.add(new Place(s, n, c, new double[]{m.x + v[0], m.y + v[1], m.z + v[2]}, Rot.tourner(s.pose.rot(), c.vers))); }
        return l;
    }
    /** Clipsés l'un sur l'autre. d : q est dans le bloc de ce côté ; null : dans le même. */
    static boolean clipses(Posee p, Posee q, Direction d) { var l = places(q); if (l.isEmpty()) return false; int[] s = saut(d); for (Place a : places(p)) for (Place b : l) if (a.clipse(b, s)) return true; return false; }

    // --- ce qui relie deux pièces -----------------------------------------------------------------------------------------------------------
    /**
     * Un signal passe-t-il de l'une à l'autre ? Entre deux bions : seulement par leurs connecteurs. Une ossature (cage, convoyeur, mât…) relie ce
     * qui la touche, des faces côte à côte font un mur, et une pièce vissée tient à la sienne. Ce qui était posé avant les connecteurs reste relié comme avant.
     */
    static boolean lies(Posee a, Posee b, Direction d) {
        Pose p = a.pose, q = b.pose; if (d == null ? !p.colle(q) : !p.touche(q, d, Pose.N)) return false; if (a.ancien && b.ancien) return true;
        var m = p.bion(); var n = q.bion(); if (m == null || n == null) return false; if (p.cage() || q.cage() || m.ossature() || n.ossature() || m.plaque() && n.plaque()) return true;
        return clipses(a, b, d) || d == null && (p.montee() || q.montee()) && (Montage.prevue(List.of(a), q) || Montage.prevue(List.of(b), p));
    }

    // --- le viser -------------------------------------------------------------------------------------------------------------------------------
    /** Où cette pièce se clipserait : la pose, dans le bloc qui la contient. null : pas de connecteur là, ou rien en face. */
    record Clip(net.minecraft.core.BlockPos pos, Pose pose) {}
    /** @param ou le point visé, en mm dans ce bloc @param n le côté visé @param dedans on vise le fond d'une cage : on se clipse contre elle, de l'intérieur */
    static Clip viser(net.minecraft.core.BlockPos bloc, Posee sur, double[] ou, Direction n, boolean dedans, Catalogue.Bion b, int rot, boolean fin) {
        if (b.connecteurs().isEmpty() || b.creux()) return null; Place m = null; double dm = 1e9; int a = n.getAxis().ordinal(), u = (a + 1) % 3, v = (a + 2) % 3;
        for (Place l : places(sur)) { if (l.vers != (dedans ? n.getOpposite() : n)) continue; double e = Math.max(Math.abs(ou[u] - l.p[u]), Math.abs(ou[v] - l.p[v])); if (e < dm && e <= (sur.pose.bion().mm() > 512 && !fin ? 512 : fin ? Math.max(5, l.c.taille / 4) : l.c.taille == GRAND ? 40 : 24)) { dm = e; m = l; } }
        if (m == null) return null; int r = tourne(b, rot, n.getOpposite()); if (r < 0) return null; Connecteur c = null; for (Connecteur x : b.connecteurs()) if (Rot.tourner(r, x.vers) == n.getOpposite() && (c == null || x.taille == m.c.taille && c.taille != x.taille)) c = x;
        // sur la grille si ça tombe juste ; sinon au mm, comme une pièce vissée
        for (boolean exacte : new boolean[]{false, true}) {
            int[] t = exacte ? b.enMm() : b.boiteMm(), z = new int[3], q = new int[3]; if (!exacte && !Arrays.equals(t, b.plaque() ? new int[]{b.enMm()[0], b.enMm()[1], 16} : b.enMm())) continue;
            double[] k = ici(b, c, exacte); k = Rot.tourner(r, k[0], k[1], k[2]); boolean rond = true;
            for (int i = 0; i < 3; i++) { int g = (int) Math.round(m.p[i] - k[i] - Rot.dim(r, t, AXES[i]) / 2.0); q[i] = Math.floorDiv(g, 1024); z[i] = g - 1024 * q[i]; rond &= z[i] % 16 == 0; }
            if (!exacte && !rond) continue; Pose p = exacte ? Pose.exacte(b.id(), z[0], z[1], z[2], r) : new Pose(b.id(), z[0] / 16, z[1] / 16, z[2] / 16, r); return p.valide() ? new Clip(bloc.offset(q[0], q[1], q[2]), p) : null;
        }
        return null;
    }
    /** L'orientation la plus proche de celle-ci qui met un connecteur de ce côté ; -1 : aucune. */
    private static int tourne(Catalogue.Bion b, int rot, Direction vers) {
        int m = -1; float dm = -1; for (int r = 0; r < 24; r++) { boolean ok = false; for (Connecteur c : b.connecteurs()) ok |= Rot.tourner(r, c.vers) == vers; if (!ok) continue; float d = Math.abs(Rot.q(r).dot(Rot.q(rot))); if (d > dm + 1e-4) { dm = d; m = r; } } return m;
    }
    /** Le serveur ne croit pas la position envoyée : au mm près, il faut un connecteur en face, ici ou dans le bloc voisin. */
    static boolean prevu(net.minecraft.world.level.Level l, net.minecraft.core.BlockPos pos, Pose p) {
        Posee s = new Posee(p); var m = places(s); if (m.isEmpty()) return false;
        for (int i = -1; i < 6; i++) { Direction d = i < 0 ? null : COTES[i]; var q = d == null ? pos : pos.relative(d); if (!l.isLoaded(q) || !(l.getBlockEntity(q) instanceof CadreBE b)) continue; int[] k = saut(d); for (Posee o : b.poses()) for (Place x : places(o)) for (Place y : m) if (y.clipse(x, k) || o.pose.cage() && x.vers == y.vers && y.pres(x, k)) return true; }
        return false;
    }
    /** Elle vient de se clipser à une autre. */
    static boolean accroche(net.minecraft.world.level.Level l, net.minecraft.core.BlockPos pos, Pose p) { return prevu(l, pos, p); }
    /** Une pièce clipsée au mm ne mord dans aucune autre (3 mm : la hauteur des dents), et ne traverse pas une cage. */
    static boolean mord(Pose p, Pose o) {
        if (!clip(p) && !clip(o)) return false; if (p.contient(o) || o.contient(p)) return false;
        for (Direction.Axis a : AXES) if (Math.min(p.mmMax(a), o.mmMax(a)) - Math.max(p.mm(a), o.mm(a)) <= 3) return false; return true;
    }
    private static boolean clip(Pose p) { var b = p.bion(); return p.montee() && b != null && !b.connecteurs().isEmpty() && b.montage().prises().isEmpty(); }

    // --- ce qu'on en voit -------------------------------------------------------------------------------------------------------------------------
    /** Une jonction : le rectangle où deux pièces se touchent, en mm dans le bloc, et son plan. */
    public record Joint(int axe, float plan, float u0, float v0, float u1, float v1) {}
    /** Une cage qui porte un bion de ce côté : elle montre la patte qui le tient. */
    public record Patte(Direction vers, float x, float y, float z, int taille) {}
    /** Pour une pose : ses connecteurs qu'on ne voit plus (un bit chacun), les jonctions qu'elle dessine, les pattes. */
    public record Vus(int caches, List<Joint> joints, List<Patte> pattes) { static final Vus RIEN = new Vus(0, List.of(), List.of()); }
    private static long cle(double x, double y, double z) { return ((long) Math.floor((x + 2) / 4) & 0xFFFFF) << 40 | ((long) Math.floor((y + 2) / 4) & 0xFFFFF) << 20 | (long) Math.floor((z + 2) / 4) & 0xFFFFF; }
    /** Tout ce bloc d'un coup, voisins compris ; chaque connecteur n'est rangé et cherché qu'une fois. */
    static List<Vus> voir(CadreBE be) {
        List<Posee> l = be.poses(); Map<Long, List<Place>> m = new HashMap<>(); boolean un = false;
        for (Posee p : l) if (!p.pose.cage()) for (Place c : places(p)) { m.computeIfAbsent(cle(c.p[0], c.p[1], c.p[2]), k -> new ArrayList<>(2)).add(c); un = true; }
        List<Vus> r = new ArrayList<>(l.size()); if (be.getLevel() != null) for (Direction d : COTES) if (be.getLevel().isLoaded(be.getBlockPos().relative(d)) && be.getLevel().getBlockEntity(be.getBlockPos().relative(d)) instanceof CadreBE v) {
            int a = d.getAxis().ordinal(), bord = d.getAxisDirection() == Direction.AxisDirection.POSITIVE ? 0 : 1024; int[] s = saut(d);
            for (Posee p : v.poses()) if ((bord == 0 ? p.pose.min(d.getAxis()) == 0 : p.pose.max(d.getAxis()) == Pose.N) && !p.pose.cage()) for (Place c : places(p)) if (Math.abs(c.p[a] - bord) < 1) { double[] q = {c.p[0] + s[0], c.p[1] + s[1], c.p[2] + s[2]}; m.computeIfAbsent(cle(q[0], q[1], q[2]), k -> new ArrayList<>(2)).add(new Place(c.sur, c.n, c.c, q, c.vers)); un = true; }
        }
        for (Posee p : l) {
            if (!un || p.pose.bion() == null || p.pose.bion().connecteurs().isEmpty()) { r.add(Vus.RIEN); continue; } int caches = 0; List<Joint> j = List.of(); List<Patte> g = List.of();
            for (Place c : places(p)) for (Place o : chercher(m, c.p)) if (o.sur != p) {
                if (p.pose.cage()) { if (!fermee(l, p.pose, c.vers)) { if (g.isEmpty()) g = new ArrayList<>(); g.add(new Patte(c.vers, (float) c.p[0], (float) c.p[1], (float) c.p[2], o.c.taille)); } break; }
                if (c.vers != o.vers.getOpposite()) continue; int a = c.vers.getAxis().ordinal(), u = (a + 1) % 3, w = (a + 2) % 3; double[] x = bords(p.pose, c.p, u, w), y = bords(o.sur.pose, o.p, u, w); double k = c.c.taille / 2.0 - 1;
                // sous un bion plus petit, la couronne dépasse : on la voit encore
                if (y[0] <= -k && y[1] <= -k && y[2] >= k && y[3] >= k) caches |= 1 << c.n; if (c.vers.getAxisDirection() == Direction.AxisDirection.NEGATIVE) break; if (j.isEmpty()) j = new ArrayList<>();
                j.add(new Joint(a, (float) c.p[a], (float) (c.p[u] + Math.max(x[0], y[0])), (float) (c.p[w] + Math.max(x[1], y[1])), (float) (c.p[u] + Math.min(x[2], y[2])), (float) (c.p[w] + Math.min(x[3], y[3])))); break;
            }
            r.add(caches == 0 && g.isEmpty() && j.isEmpty() ? Vus.RIEN : new Vus(caches, j, g));
        }
        return r;
    }
    /** Les bords de la pièce autour de son connecteur. */
    private static double[] bords(Pose p, double[] c, int u, int w) {
        double[] o = new double[4]; var b = p.boite(); double[] mi = {b.minX, b.minY, b.minZ}, ma = {b.maxX, b.maxY, b.maxZ}; int k = 0; for (int i : new int[]{u, w}) { double m = (c[i] % 1024 + 1024) % 1024; o[k] = mi[i] * 1024 - m; o[k + 2] = ma[i] * 1024 - m; k++; } return o;
    }
    private static boolean fermee(List<Posee> l, Pose cage, Direction d) { for (Posee o : l) if (o.pose.bion() != null && o.pose.bion().plaque() && cage.contient(o.pose) && o.pose.dir() == d) return true; return false; }
    private static List<Place> chercher(Map<Long, List<Place>> m, double[] p) {
        List<Place> l = List.of(); Set<Long> vus = new HashSet<>();
        for (int i = 0; i < 8; i++) { long k = cle(p[0] + ((i & 1) == 0 ? -PRES : PRES), p[1] + ((i & 2) == 0 ? -PRES : PRES), p[2] + ((i & 4) == 0 ? -PRES : PRES)); if (!vus.add(k)) continue; for (Place o : m.getOrDefault(k, List.of())) if (Math.abs(o.p[0] - p[0]) <= PRES && Math.abs(o.p[1] - p[1]) <= PRES && Math.abs(o.p[2] - p[2]) <= PRES) { if (l.isEmpty()) l = new ArrayList<>(2); l.add(o); } }
        return l;
    }
}
