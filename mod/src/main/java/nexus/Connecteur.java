package nexus;

import com.google.gson.*;
import io.netty.buffer.ByteBuf;
import java.util.*;
import net.minecraft.core.Direction;

/**
 * Un connecteur de bion : le même partout, ni mâle ni femelle, quatre sens. Une pièce dit seulement où elle en a (`connecteurs`).
 * C'est une vraie pièce : une plaque de 28 mm, vissée au ras de la face, avec trois cercles (+5V, DATA, GND), quatre aimants et quatre vis en acier.
 * Aimants et têtes de vis sont sur le même cercle, décalés de 45° : face à face, un aimant tombe toujours devant une vis, dans les quatre sens et
 * quel que soit son pôle. Autour, on peut ajouter la couronne de Mysonied (64) ; et les bions de 16, trop petits, ont le leur, à clés de coin (16).
 * Cotes : connecteur-bion, pcb/cotes_v7 (cercles) et connecteur.scad (couronne). Jamais essayé en vrai.
 * @param x en mm depuis le coin de la pièce au repos ; vers : le côté qu'il regarde
 */
public record Connecteur(float x, float y, float z, Direction vers, int taille) {
    public static final int GRAND = 64, PLAT = 28, PETIT = 16, MAX = 32;
    /** La plaque : épaisseur, cercle des vis et des aimants, aimant (rayon, épaisseur), tête et corps de vis M2 × 6, contacts du dedans au dehors. */
    public static final double EP = 3, CERCLE = 11, AIMANT = 2.5, AIMANT_EP = 2, TETE = 1.9, VIS = 1, VIS_L = 6; public static final double[][] CERCLES = {{0, 1.9}, {2.7, 3.7}, {4.5, 5.6}};
    /** Où sont les quatre aimants (0 à 3) et les quatre vis (4 à 7), vus de face. */
    public static double[] trou(int k) { double a = Math.toRadians((k < 4 ? 22.5 : 67.5) + 90 * (k & 3)); return new double[]{CERCLE * Math.cos(a), CERCLE * Math.sin(a)}; }
    /** Il a la plaque : tous ceux-là se branchent ensemble. */ public boolean plaque() { return taille != PETIT; }
    private static final Direction[] COTES = Direction.values(); private static final Direction.Axis[] AXES = Direction.Axis.values();

    // --- le lire -----------------------------------------------------------------------------------------------------------------------
    /** `"connecteurs": ["sud", {"vers": "haut", "ou": [32, 64, 32], "taille": 28}]`. Un nom seul : au milieu de ce côté. Là où la plaque tient, un petit devient une plaque, sauf s'il dit `"petit": true` (un adaptateur). */
    static List<Connecteur> lire(JsonObject o, List<Integer> t) {
        List<Connecteur> l = new ArrayList<>(); if (Univers.liste(o, "connecteurs").size() > MAX) throw new IllegalStateException("connecteurs : " + MAX + " au plus");
        for (JsonElement e : Univers.liste(o, "connecteurs")) {
            JsonObject c = e.isJsonObject() ? e.getAsJsonObject() : new JsonObject(); Direction d = cote(e.isJsonObject() ? Univers.texte(c, "vers", "") : e.getAsString()); if (d == null) throw new IllegalStateException("connecteurs : vers = nord, sud, est, ouest, haut ou bas");
            int a = d.getAxis().ordinal(); int[] m = {t.get(0), t.get(1), t.get(2)}; float[] p = {m[0] / 2f, m[1] / 2f, m[2] / 2f}; p[a] = d.getAxisDirection() == Direction.AxisDirection.POSITIVE ? m[a] : 0;
            if (c.has("ou")) for (int i = 0; i < 3; i++) { p[i] = c.getAsJsonArray("ou").get(i).getAsFloat(); if (!(p[i] >= 0 && p[i] <= m[i])) throw new IllegalStateException("connecteurs : hors de la pièce"); }
            int s = c.has("taille") ? c.get("taille").getAsInt() : PETIT, u = (a + 1) % 3, w = (a + 2) % 3; if (s != GRAND && s != PLAT && s != PETIT) throw new IllegalStateException("connecteurs : taille " + PETIT + ", " + PLAT + " ou " + GRAND);
            if (s == PETIT && !c.has("petit") && Math.min(Math.min(p[u], m[u] - p[u]), Math.min(p[w], m[w] - p[w])) >= PLAT / 2) s = PLAT;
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
    /** Sa hauteur en mm au-dessus du plan de contact, en ce point (vu de face, u à droite, v en haut). La plaque est plate ; une dent en face d'un creux, dans les quatre sens. */
    public static double relief(int taille, double u, double v) {
        double r = Math.hypot(u, v);
        if (taille == PETIT) {
            if (r < POCHE) return -FOND; double x = Math.abs(u), y = Math.abs(v); if (u * v < 0) { double k = x; x = y; y = k; }   // un quart de tour ramène tout dans le premier quart
            if (x < BORD && y < BORD) { if (r > POCHE + .15 && y >= BANDE + .1 && x >= y + .07 && x < BORD - .15) return CLE; if (x >= BANDE - .15 && y >= x - .07 && y > BANDE) return -SERRURE; } return 0;
        }
        if (taille != GRAND || r < R0 || r > R1) return 0;
        double a = Math.abs((Math.toDegrees(Math.atan2(v, u)) + 360) % 90 - 22.5); a = Math.min(a, 90 - a);
        double h = a >= PIED ? -CREUX : Math.min(DENT, (PLAN - a) / (PLAN - SOMMET) * DENT); return h > 0 && r < R0 + JEU ? 0 : h;
    }
    /** Ce que la pièce imprimée doit avoir pour le recevoir : le logement au ras, l'appui, quatre bossages et leurs avant-trous, le passage des fils ; et sa couronne. */
    void loger(Volume v, List<Volume.Forme> matiere, int teinte) {
        if (taille != PETIT) {
            double f = VIS_L + .5; bloc(matiere, PLAT / 2.0 + 1.5, 0, EP + 1.4, 0, teinte); bloc(v.trous, PLAT / 2.0 + .2, -1, EP + .1, 3.2, 0); tube(v.trous, 0, 0, 4.6, EP, 14, 0);
            for (int k = 4; k < 8; k++) { double[] p = trou(k); tube(matiere, p[0], p[1], 2.6, EP, f + .8, teinte); tube(v.trous, p[0], p[1], .8, EP, f, 0); }
        } else { bloc(matiere, 8, 0, fond(PETIT), 0, teinte); for (int k = 0; k < 8; k++) { double c = k > 3 ? 4.34 : 6.6, s = k > 3 ? 6.6 : 4.34, a = k % 4 * Math.PI / 2; tube(v.trous, c * Math.cos(a) - s * Math.sin(a), c * Math.sin(a) + s * Math.cos(a), 1.03, k > 3 ? SERRURE - .1 : -2, k > 3 ? SERRURE + 2 : 1, 0); } }
        if (taille == GRAND) { tube(matiere, 0, 0, R1 + 1, 0, fond(GRAND), teinte); for (int k = 0; k < 8; k++) { double a = Math.toRadians(22.5 + 45 * k); tube(v.trous, 25.5 * Math.cos(a), 25.5 * Math.sin(a), 3.1, k % 2 == 0 ? -3 : CREUX - .1, k % 2 == 0 ? 3.2 - DENT : CREUX + 3.2, 0); } }
        if (taille != PLAT) v.reliefs.add(new Volume.Relief(this));
    }
    /** Un carré ou un rond devant ou derrière lui, de la profondeur p0 à p1 (négatif : dehors). */
    private void bloc(List<Volume.Forme> l, double demi, double p0, double p1, double r, int t) { int k = vers.getAxis().ordinal(); double[] m = {x, y, z}, a = new double[3], b = new double[3]; for (int i = 0; i < 3; i++) { a[i] = m[i] - demi; b[i] = m[i] + demi; } int s = vers.getAxisDirection().getStep(); double g = m[k] - s * p0, h = m[k] - s * p1; a[k] = Math.min(g, h); b[k] = Math.max(g, h); l.add(r > 0 ? new Volume.Forme(Volume.PLAQUE, a, b, r, k, t) : new Volume.Forme(Volume.BOITE, a, b, 0, 0, t)); }
    private void tube(List<Volume.Forme> l, double u, double v, double r, double p0, double p1, int t) { int k = vers.getAxis().ordinal(), s = vers.getAxisDirection().getStep(); double[] m = {x, y, z}; int[] x = axes(vers); m[x[0]] += u; m[x[1]] += v; l.add(Volume.Forme.tube(k, m[(k + 1) % 3], m[(k + 2) % 3], r, m[k] - s * p0, m[k] - s * p1, t)); }
    /** La plaque elle-même, à imprimer : dessus en bas, sans support. Les aimants entrent par derrière et restent à 0,4 mm du dehors ; les têtes de vis affleurent. */
    public static Volume corps() {
        Volume v = new Volume(); Connecteur c = new Connecteur(PLAT / 2f, (float) EP, PLAT / 2f, Direction.UP, PLAT); c.bloc(v.pleins, PLAT / 2.0, 0, EP, 3, 1); double fond = 1.5 + .05 + .11 - .3;   // mousse, colle, circuit souple, moins ce qui dépasse au repos
        c.tube(v.trous, 0, 0, 6.6, -1, fond, 0); v.trous.add(Volume.Forme.boite(c.x + 5.5, -1, c.z - 1.55, c.x + 7.35, EP + 1, c.z + 1.55, 0, 0));   // la languette du circuit passe derrière
        for (int k = 0; k < 8; k++) { double[] p = trou(k); if (k < 4) c.tube(v.trous, p[0], p[1], AIMANT + .1, .4, EP + 1, 0); else { c.tube(v.trous, p[0], p[1], VIS + .1, -1, EP + 1, 0); int[] x = axes(Direction.UP); double[] m = {c.x, c.y, c.z}; m[x[0]] += p[0]; m[x[1]] += p[1]; v.fraises.add(new Volume.Fraise(1, m[2], m[0], EP - 1, VIS + .1, EP + .01, TETE + .1)); } }
        return v;
    }
    /** Ce qu'il faut pour en faire n, et comment : le même texte partout où on exporte. */
    static String liste(int n) {
        return "Pour " + n + (n > 1 ? " connecteurs" : " connecteur") + " de 28 mm :\n- " + n + " x connecteur.stl, imprimé la face plate sur le plateau, sans support\n- " + n + " x circuit souple bion v7 (3 cercles), " + n + " x mousse PU très souple Ø 12 x 1,5\n- " + 4 * n + " x aimant Ø 5 x 2, enfoncés par derrière, dans n'importe quel sens\n- " + 4 * n
            + " x vis M2 x 6 à tête fraisée, en ACIER (zingué ou noir) : essaie-les avec un aimant, l'inox A2 ne colle presque pas\n- " + n + " x résistance 220 ohms sur DATA\nFace à face, chaque aimant tombe devant une tête de vis : 8 couples, dans les quatre sens. Les têtes doivent affleurer, pas dépasser. La force est à essayer.\nCâblage, du centre vers le bord : +5V, DATA, GND. Tous les +5V ensemble, tous les GND ensemble, et chaque DATA vers la puce à travers sa résistance.\n";
    }
    /** Ce qu'il lui faut d'épaisseur derrière le plan de contact, trous d'aimants compris. */ static double fond(int taille) { return taille == PETIT ? SERRURE + 2 + .8 : VIS_L + 1.3; }
    /** Deux directions de la face, u × v = dehors : le même dessin partout, jamais en miroir. */
    public static int[] axes(Direction d) { int a = d.getAxis().ordinal(); return d.getAxisDirection() == Direction.AxisDirection.POSITIVE ? new int[]{(a + 1) % 3, (a + 2) % 3} : new int[]{(a + 2) % 3, (a + 1) % 3}; }

    // --- où il est, une fois la pièce posée -----------------------------------------------------------------------------------------------
    /** En mm dans le bloc : le point, et vers où il regarde. */
    record Place(Posee sur, int n, Connecteur c, double[] p, Direction vers) {
        /** Face à face et alignés, au mm près : une pièce posée sur la grille est centrée dans ses cases. saut : l'autre est dans le bloc d'à côté. */
        boolean clipse(Place o, int[] saut) { return vers == o.vers.getOpposite() && accouple(o) && pres(o, saut); }
        /** La seule règle : plaque contre plaque, petit contre petit ; et les dents d'une couronne ne doivent pas buter sur une face plate plus large qu'elles. Posés avant la plaque, tous s'accouplaient. */
        boolean accouple(Place o) { return sur.mixte && o.sur.mixte || Connecteur.accouple(sur.pose.bion(), c, o.sur.pose.bion(), o.c); }
        /** Ses trois fils sont soudés : le courant et les données passent. */ boolean soude() { return Monture.soude(Monture.etat(sur.reglage, n)); }
        boolean mou() { return Monture.mou(Monture.etat(sur.reglage, n)); }
        boolean pres(Place o, int[] saut) { for (int i = 0; i < 3; i++) if (Math.abs(p[i] - o.p[i] - saut[i]) > PRES) return false; return true; }
    }
    static boolean accouple(Catalogue.Bion a, Connecteur p, Catalogue.Bion b, Connecteur q) { return p.plaque() == q.plaque() && (p.taille == q.taille || !(p.taille == GRAND ? large(b, q) : large(a, p))); }
    private static boolean large(Catalogue.Bion b, Connecteur c) { int[] t = b.enMm(); float[] m = {c.x, c.y, c.z}; int k = c.vers.getAxis().ordinal(); for (int i = 0; i < 3; i++) if (i != k && Math.max(m[i], t[i] - m[i]) > R0) return true; return false; }
    private static final double PRES = 1.1;
    private static final int[] ICI = {0, 0, 0};
    static int[] saut(Direction d) { return d == null ? ICI : new int[]{d.getStepX() * 1024, d.getStepY() * 1024, d.getStepZ() * 1024}; }
    /** Sa place réelle sur la pièce : le dos d'une face est au fond de sa case, sauf si elle est posée au mm. */
    static double[] ici(Catalogue.Bion b, Connecteur c, boolean exacte) { int[] t = b.enMm(); return new double[]{c.x - t[0] / 2.0, c.y - t[1] / 2.0, b.plaque() && !exacte ? (c.vers == Direction.SOUTH ? 8 : c.z - 8) : c.z - t[2] / 2.0}; }
    static List<Place> places(Posee s) {
        var b = s.pose.bion(); if (b == null || b.connecteurs().isEmpty()) return List.of(); List<Place> l = new ArrayList<>(b.connecteurs().size()); var m = s.pose.boite().getCenter().scale(1024);
        for (int n = 0; n < b.connecteurs().size(); n++) { if (!Monture.tient(Monture.etat(s.reglage, n))) continue; Connecteur c = b.connecteurs().get(n); double[] v = ici(b, c, s.pose.montee()); v = Rot.tourner(s.pose.rot(), v[0], v[1], v[2]); l.add(new Place(s, n, c, new double[]{m.x + v[0], m.y + v[1], m.z + v[2]}, Rot.tourner(s.pose.rot(), c.vers))); }
        return l;
    }
    /** Clipsés l'un sur l'autre. d : q est dans le bloc de ce côté ; null : dans le même. */
    static boolean clipses(Posee p, Posee q, Direction d) { var l = places(q); if (l.isEmpty()) return false; int[] s = saut(d); for (Place a : places(p)) for (Place b : l) if (a.clipse(b, s) && a.soude() && b.soude()) return true; return false; }
    /** Elle ne tient aux autres que par des connecteurs mal montés. */
    static boolean pendue(CadreBE be, Posee s) {
        boolean un = false; for (Place c : places(s)) for (int i = -1; i < 6; i++) { Direction d = i < 0 ? null : COTES[i]; var v = d == null ? be : be.getLevel().isLoaded(be.getBlockPos().relative(d)) && be.getLevel().getBlockEntity(be.getBlockPos().relative(d)) instanceof CadreBE x ? x : null; if (v == null) continue;
            for (Posee o : v.poses()) if (o != s) { if (d == null && o.pose.cage() && o.pose.contient(s.pose)) return false; if (!o.pose.cage()) for (Place q : places(o)) if (c.clipse(q, saut(d))) { if (!c.mou() && !q.mou()) return false; un = true; } } } return un;
    }

    // --- ce qui relie deux pièces -----------------------------------------------------------------------------------------------------------
    /**
     * Un signal passe-t-il de l'une à l'autre ? Entre deux bions : seulement par leurs connecteurs. Une ossature (cage, convoyeur, mât…) relie ce
     * qui la touche, des faces côte à côte font un mur, et une pièce vissée tient à la sienne. Ce qui était posé avant les connecteurs reste relié comme avant.
     */
    static boolean lies(Posee a, Posee b, Direction d) {   // un panneau qui se déplie ne fait pas de mur : l'aile d'un engin à quai frôle celle de la station
        Pose p = a.pose, q = b.pose; if (d == null ? !p.colle(q) : !p.touche(q, d, Pose.N)) return false; if (a.ancien && b.ancien) return true; if (BabyFoot.est(p) && BabyFoot.est(q)) return false; /* chaque moitié signale à son bout */ if (Amarrage.lies(a, b, d) instanceof Boolean port) return port;
        var m = p.bion(); var n = q.bion(); if (m == null || n == null) return false; if (p.cage() || q.cage() || m.ossature() || n.ossature() || m.plaque() && n.plaque() && !deplie(m) && !deplie(n)) return true;
        return clipses(a, b, d) || d == null && (p.montee() || q.montee()) && (Montage.prevue(List.of(a), q) || Montage.prevue(List.of(b), p));
    }

    private static boolean deplie(Catalogue.Bion m) { return m.accueil() == 11 || m.accueil() == 13; }

    // --- le viser -------------------------------------------------------------------------------------------------------------------------------
    /** Où cette pièce se clipserait : la pose, dans le bloc qui la contient. null : pas de connecteur là, ou rien en face. */
    record Clip(net.minecraft.core.BlockPos pos, Pose pose) {}
    /** @param ou le point visé, en mm dans ce bloc @param n le côté visé @param dedans on vise le fond d'une cage : on se clipse contre elle, de l'intérieur */
    static Clip viser(net.minecraft.core.BlockPos bloc, Posee sur, double[] ou, Direction n, boolean dedans, Catalogue.Bion b, net.minecraft.nbt.CompoundTag r0, int rot, boolean fin) {
        if (b.connecteurs().isEmpty() || b.creux()) return null; Place m = null; double dm = 1e9; int a = n.getAxis().ordinal(), u = (a + 1) % 3, v = (a + 2) % 3;
        for (Place l : places(sur)) { if (l.vers != (dedans ? n.getOpposite() : n)) continue; double e = Math.max(Math.abs(ou[u] - l.p[u]), Math.abs(ou[v] - l.p[v])); if (e < dm && e <= (sur.pose.bion().mm() > 512 && !fin ? 512 : fin ? Math.max(5, l.c.taille / 4) : l.c.plaque() ? 40 : 24)) { dm = e; m = l; } }
        if (m == null) return null; int r = tourne(b, r0, rot, n.getOpposite()); if (r < 0) return null; Connecteur c = null; for (Connecteur x : b.connecteurs()) if (Monture.tient(Monture.etat(r0, b.connecteurs().indexOf(x))) && Rot.tourner(r, x.vers) == n.getOpposite() && accouple(b, x, m.sur.pose.bion(), m.c) && (c == null || x.taille == m.c.taille && c.taille != x.taille)) c = x; if (c == null) return null;
        return coller(bloc, b, c, r, m.p);
    }
    /** La pose, dans ce sens, qui met ce connecteur en ce point du bloc : sur la grille si ça tombe juste ; sinon au mm, comme une pièce vissée. */
    private static Clip coller(net.minecraft.core.BlockPos bloc, Catalogue.Bion b, Connecteur c, int r, double[] m) {
        for (boolean exacte : new boolean[]{false, true}) {
            int[] t = exacte ? b.enMm() : b.boiteMm(), z = new int[3], q = new int[3]; if (!exacte && !Arrays.equals(t, b.plaque() ? new int[]{b.enMm()[0], b.enMm()[1], 16} : b.enMm())) continue;
            double[] k = ici(b, c, exacte); k = Rot.tourner(r, k[0], k[1], k[2]); boolean rond = true;
            for (int i = 0; i < 3; i++) { int g = (int) Math.round(m[i] - k[i] - Rot.dim(r, t, AXES[i]) / 2.0); q[i] = Math.floorDiv(g, 1024); z[i] = g - 1024 * q[i]; rond &= z[i] % 16 == 0; }
            if (!exacte && !rond) continue; Pose p = exacte ? Pose.exacte(b.id(), z[0], z[1], z[2], r) : new Pose(b.id(), z[0] / 16, z[1] / 16, z[2] / 16, r); return p.valide() ? new Clip(bloc.offset(q[0], q[1], q[2]), p) : null;
        }
        return null;
    }
    private static final int APPEL = 20;
    /** Posée à côté d'une autre, à moins de 20 mm d'un connecteur qui lui fait face : les aimants l'appellent, elle se place seule. null : rien d'assez près, ou déjà en place. */
    static Clip appeler(net.minecraft.core.BlockPos bloc, List<Posee> poses, Pose p, net.minecraft.nbt.CompoundTag r0) {
        var b = p.bion(); if (b.connecteurs().isEmpty() || b.creux()) return null; List<Place> mes = places(new Posee(p, r0)); Place de = null, vers = null; double dm = 1e9;
        for (Posee o : poses) { if (o.pose.cage()) continue; boolean pres = true; for (Direction.Axis a : AXES) pres &= o.pose.mm(a) <= p.mmMax(a) + APPEL && p.mm(a) <= o.pose.mmMax(a) + APPEL; if (!pres) continue;
            for (Place l : places(o)) for (Place m : mes) { if (m.vers != l.vers.getOpposite() || !m.accouple(l)) continue; double e = 0, x = 0; for (int i = 0; i < 3; i++) { double d = Math.abs(l.p[i] - m.p[i]); x = Math.max(x, d); e += d; } if (x <= APPEL && e < dm) { dm = e; de = m; vers = l; } } }
        return de == null || dm < PRES ? null : coller(bloc, b, de.c, p.rot(), vers.p);
    }
    /** Cette pièce une fois tournée d'un quart de tour autour du connecteur qui la tient (de préférence celui du côté visé), sinon autour de son milieu. null : ça ne tombe pas juste. */
    static Pose quart(CadreBE be, Posee s, Direction vise, boolean plus) {
        double[] pivot = null; Direction axe = vise; for (Place c : places(s)) { boolean tient = false; for (int i = -1; i < 6 && !tient; i++) { Direction d = i < 0 ? null : COTES[i]; var v = d == null ? be : be.getLevel().isLoaded(be.getBlockPos().relative(d)) && be.getLevel().getBlockEntity(be.getBlockPos().relative(d)) instanceof CadreBE x ? x : null; if (v != null) for (Posee o : v.poses()) if (o != s && !o.pose.cage()) for (Place q : places(o)) tient |= c.clipse(q, saut(d)); } if (tient && (pivot == null || c.vers.getAxis() == vise.getAxis())) { pivot = c.p; axe = c.vers; } }
        Pose p = s.pose; int k = axe.getAxis().ordinal(), r = Rot.proche(new org.joml.Quaternionf().rotationAxis((plus ? 1 : -1) * (vise.getAxis() == axe.getAxis() ? vise : axe).getAxisDirection().getStep() * (float) Math.PI / 2, k == 0 ? 1 : 0, k == 1 ? 1 : 0, k == 2 ? 1 : 0).mul(Rot.q(p.rot())));
        int q = Rot.composer(r, Rot.inverse(p.rot())); double[] c = new double[3]; int[] m = new int[3]; for (int i = 0; i < 3; i++) c[i] = (p.mm(AXES[i]) + p.mmMax(AXES[i])) / 2.0; if (p.bion().plaque() && !p.montee()) c = new double[]{p.boite().getCenter().x * 1024, p.boite().getCenter().y * 1024, p.boite().getCenter().z * 1024};
        if (pivot != null) { double[] v = Rot.tourner(q, c[0] - pivot[0], c[1] - pivot[1], c[2] - pivot[2]); for (int i = 0; i < 3; i++) c[i] = pivot[i] + v[i]; }
        int[] t = p.montee() ? p.bion().enMm() : p.bion().boiteMm(); boolean rond = true; for (int i = 0; i < 3; i++) { double g = c[i] - Rot.dim(r, t, AXES[i]) / 2.0; m[i] = (int) Math.floor(g + 1e-6); rond &= m[i] % 16 == 0 && Math.abs(g - m[i]) < 1e-3; }
        Pose n = p.montee() ? Pose.exacte(p.id(), m[0], m[1], m[2], r) : rond ? new Pose(p.id(), m[0] / 16, m[1] / 16, m[2] / 16, r) : null; return n != null && n.valide() ? n : null;
    }
    /** L'orientation la plus proche de celle-ci qui met un connecteur de ce côté ; -1 : aucune. */
    private static int tourne(Catalogue.Bion b, net.minecraft.nbt.CompoundTag r0, int rot, Direction vers) {
        int m = -1; float dm = -1; for (int r = 0; r < 24; r++) { boolean ok = false; for (Connecteur c : b.connecteurs()) ok |= Monture.tient(Monture.etat(r0, b.connecteurs().indexOf(c))) && Rot.tourner(r, c.vers) == vers; if (!ok) continue; float d = Math.abs(Rot.q(r).dot(Rot.q(rot))); if (d > dm + 1e-4) { dm = d; m = r; } } return m;
    }
    /** Le serveur ne croit pas la position envoyée : au mm près, il faut un connecteur en face, ici ou dans le bloc voisin. */
    static boolean prevu(net.minecraft.world.level.Level l, net.minecraft.core.BlockPos pos, Pose p, net.minecraft.nbt.CompoundTag r0) {
        Posee s = new Posee(p, r0); var m = places(s); if (m.isEmpty()) return false;
        for (int i = -1; i < 6; i++) { Direction d = i < 0 ? null : COTES[i]; var q = d == null ? pos : pos.relative(d); if (!l.isLoaded(q) || !(l.getBlockEntity(q) instanceof CadreBE b)) continue; int[] k = saut(d); for (Posee o : b.poses()) for (Place x : places(o)) for (Place y : m) if (y.clipse(x, k) || o.pose.cage() && x.vers == y.vers && y.pres(x, k)) return true; }
        return false;
    }
    /** Elle vient de se clipser à une autre. */
    static boolean accroche(net.minecraft.world.level.Level l, net.minecraft.core.BlockPos pos, Pose p, net.minecraft.nbt.CompoundTag r0) { return prevu(l, pos, p, r0); }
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
                if (c.vers != o.vers.getOpposite() || !c.accouple(o)) continue; int a = c.vers.getAxis().ordinal(), u = (a + 1) % 3, w = (a + 2) % 3; double[] x = bords(p.pose, c.p, u, w), y = bords(o.sur.pose, o.p, u, w); double k = c.c.taille / 2.0 - 1;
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
