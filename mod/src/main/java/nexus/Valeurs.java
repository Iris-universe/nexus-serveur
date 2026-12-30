package nexus;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.*;

/**
 * Un nombre qui circule dans une machine, par ses connecteurs : un capteur le mesure (Capteurs), une main le règle (Commandes).
 * Ce qu'il change : une matrice le montre, une lampe le suit, un comparateur le lit, un bion inventé y réagit (Programme), et passé un seuil il allume tout le reste.
 * Rien n'est à relier : ce qui est clipsé ensemble se parle. Plus de source dans la machine : tout redevient comme avant.
 */
public final class Valeurs {
    /** Ce qu'une source dit en ce moment : sa valeur dans son unité, la même de 0 à 100, et une image de 8 × 8 ou 16 × 16 pour les matrices (null : le nombre). */
    record Lecture(int v, int pct, java.util.function.IntFunction<byte[]> image) { Lecture(int v, double pct) { this(v, pct, null); } Lecture(int v, double pct, java.util.function.IntFunction<byte[]> image) { this(v, (int) Math.clamp(Math.round(pct), 0, 100), image); } }
    /** Dans `reglage` d'une source : sa valeur, en %, et si son seuil est passé. Dans celui d'une lampe : éteinte par un seuil, dosée à tant de %. */
    static final String VAL = "val", PCT = "pct", VRAI = "vr", NOIR = "noir", FORCE = "force";
    /** Ce que montre une matrice : 1 écrit par un portail, 2 par une valeur. */ private static final byte NOTRE = 2;

    // --- qui est une source ---------------------------------------------------------------------------------------------------------------------
    private static final Map<String, Optional<Capteurs.Regle>> REGLES = new ConcurrentHashMap<>();
    static void oublier() { REGLES.clear(); Affiche.vider(); }
    /** Ce que cette pièce mesure : `mesure` dans son fichier. null : rien, ou elle vient d'un univers qui ne marche pas ici. */
    static Capteurs.Regle capteur(String id) { if (id.indexOf(':') < 0) return null; return REGLES.computeIfAbsent(id, Valeurs::chercher).orElse(null); }
    private static Optional<Capteurs.Regle> chercher(String id) {
        if (!Univers.ici(id)) return Optional.empty(); var d = Univers.connue(id); if (d == null) return Optional.empty(); if (!d.brut().has("mesure")) return Optional.empty(); return Optional.of(Capteurs.Regle.lire(d.brut().getAsJsonObject("mesure")));
    }
    static boolean source(Posee p) { return capteur(p.pose.id()) != null || Commandes.genre(p.pose.id()) instanceof Commandes.Genre g && g.donne(); }
    private static boolean suit(Posee p) { return p.reglage.contains(NOIR) || p.reglage.contains(FORCE) || p.reglage.getByte("auto") == NOTRE || Affiche.suit(p); }

    // --- la dire ------------------------------------------------------------------------------------------------------------------------------------
    /** Une source a une nouvelle valeur : tout ce qui est relié l'apprend, seulement si elle a changé. */
    static void dire(CadreBE b, Posee p, Lecture n) {
        boolean neuve = !p.reglage.contains(VAL); int avant = p.reglage.getInt(VAL), pa = p.reglage.getInt(PCT); boolean image = n.image != null;
        if (!neuve && avant == n.v && pa == n.pct && !image) return; ServerLevel l = (ServerLevel) b.getLevel(); p.reglage.putInt(VAL, n.v); p.reglage.putInt(PCT, n.pct); if (neuve || avant != n.v || pa != n.pct) b.setChanged();
        List<CadreBE.Noeud> g = b.relies(p); Set<CadreBE> voir = new LinkedHashSet<>();
        for (var x : g) { var f = Affiche.de(x.p().pose); if (f != null ? proche(g, x) == p : x.p().pose.bion().leds() > 0 && proche(g, x) == p) { if (f == null) montrer(x, n, voir); else Affiche.valeur(x, f, n, Commandes.genre(p.pose.id()) == Commandes.Genre.CLAVIER, voir); } }
        if (neuve || avant != n.v) for (var x : g) Programme.mesure(x.be(), x.p(), neuve ? n.v : avant, n.v);
        if (avant != n.v || neuve && n.v != 0) Commandes.noter(b, p, n.v, g);
        for (CadreBE c : voir) c.rafraichir(); if (pa * 15 / 100 != n.pct * 15 / 100 || neuve) l.updateNeighbourForOutputSignal(b.getBlockPos(), b.getBlockState().getBlock());
    }
    /** Plusieurs sources dans la même machine : une matrice montre la plus proche d'elle. */
    private static Posee proche(List<CadreBE.Noeud> g, CadreBE.Noeud m) { var o = Capteurs.milieu(m.be().getBlockPos(), m.p()); Posee r = null; double d = 1e18; for (var x : g) if (source(x.p())) { double k = Capteurs.milieu(x.be().getBlockPos(), x.p()).distanceToSqr(o); if (k < d - 1e-9) { d = k; r = x.p(); } } return r; }
    private static void montrer(CadreBE.Noeud x, Lecture n, Set<CadreBE> voir) {
        CompoundTag r = x.p().reglage; if (r.contains("dessin") && r.getByte("auto") != NOTRE) return;   // un dessin fait à la main reste
        int t = x.p().pose.bion().leds(); byte[] d = n.image != null ? n.image.apply(t) : nombre(t, n.v, n.pct); if (Arrays.equals(d, r.getByteArray("dessin")) && x.p().bascule) return;
        r.putByteArray("dessin", d); r.putByte("auto", NOTRE); x.p().bascule = true; voir.add(x.be());
    }
    /** Combien de sources ont leur mot à dire dans sa machine, et s'il faut qu'elles disent oui toutes à la fois. */
    static int sources(CadreBE b, Posee p) { return (int) b.relies(p).stream().filter(x -> x.p() != p && source(x.p())).count() + 1; }
    static final String TOUS = "tous";
    static boolean tous(CadreBE b, Posee p) { return p.reglage.getBoolean(TOUS) || b.relies(p).stream().anyMatch(x -> source(x.p()) && x.p().reglage.getBoolean(TOUS)); }
    /** « Un seul suffit » ou « Tous à la fois » : c'est la machine entière qui change, et elle se relit tout de suite. */
    static void tous(CadreBE b, Posee p, boolean oui) {
        for (var x : b.relies(p)) if (source(x.p())) { if (oui) x.p().reglage.putBoolean(TOUS, true); else x.p().reglage.remove(TOUS); x.be().setChanged(); } if (oui) p.reglage.putBoolean(TOUS, true); else p.reglage.remove(TOUS); tenir(b, p, p.reglage.getBoolean(VRAI));
    }
    /** Son seuil vient d'être passé, dans un sens ou dans l'autre. Deux sources : il suffit qu'une dise oui, sauf réglées « tous à la fois ». */
    static void tenir(CadreBE b, Posee p, boolean oui) {
        p.reglage.putBoolean(VRAI, oui); List<CadreBE.Noeud> g = b.relies(p); boolean v = tous(b, p) ? oui && g.stream().allMatch(x -> x.p() == p || !source(x.p()) || x.p().reglage.getBoolean(VRAI)) : oui || g.stream().anyMatch(x -> x.p() != p && source(x.p()) && x.p().reglage.getBoolean(VRAI));
        Set<CadreBE> relire = new LinkedHashSet<>(); for (var x : g) { var r = Univers.role(x.p().pose.id()); if (r == null) continue; if (r.lampe() > 0 && x.p().reglage.getBoolean(NOIR) == v) { if (v) x.p().reglage.remove(NOIR); else x.p().reglage.putBoolean(NOIR, true); relire.add(x.be()); } if (r.interrupteur()) Machines.basculer(x.be(), x.p(), !v); }
        boolean change = g.stream().anyMatch(x -> x.p().bascule != v && x.p().reglage.getByte("auto") == 0 && !Affiche.compte(x.p())); if (change) { b.basculerVers(p, v); for (var x : g) if ((x.p().reglage.getByte("auto") == NOTRE || Affiche.compte(x.p()) && !x.p().reglage.getBoolean(Affiche.NUIT)) && !x.p().bascule) { x.p().bascule = true; relire.add(x.be()); } if (v) Radio.emettre((ServerLevel) b.getLevel(), g, 40); } for (CadreBE c : relire) { c.setChanged(); Machines.change(c); c.rafraichir(); } b.setChanged();
    }
    /** Les lampes de sa machine, à tant de % : lumière et watts. */
    static void forcer(CadreBE b, Posee p, int v) { Set<CadreBE> l = new LinkedHashSet<>(); for (var x : b.relies(p)) { var r = Univers.role(x.p().pose.id()); if ((r == null || r.lampe() == 0) && Affiche.de(x.p().pose) == null && Son.portee(x.p().pose) == 0 && Rayon.de(x.p().pose) != Rayon.Geste.PLATEAU || part(x.p()) == v && x.p().reglage.contains(FORCE)) continue; x.p().reglage.putInt(FORCE, v); l.add(x.be()); } for (CadreBE c : l) { c.setChanged(); Machines.change(c); c.rafraichir(); } }
    /** Ce qui reste de courant à une lampe suivie, de 0 à 100. */
    static int part(Posee p) { return p.reglage.getBoolean(NOIR) ? 0 : p.reglage.contains(FORCE) ? Math.clamp(p.reglage.getInt(FORCE), 0, 100) : 100; }
    /** Une lampe éclaire et prend selon sa part ; le reste ne change pas. */
    static int doser(Machines.Role r, Posee p, int plein) { return r.lampe() == 0 ? plein : Math.ceilDiv(plein * part(p), 100); }
    /** Pour un comparateur : la plus forte de ce bloc, de 0 à 15. */
    static int comparer(CadreBE b) { int m = 0; for (Posee p : b.poses()) if (source(p)) m = Math.max(m, Math.ceilDiv(p.reglage.getInt(PCT) * 15, 100)); return m; }
    /** La valeur de la source la plus proche dans sa machine ; null : il n'y en a pas. */
    static Integer pour(CadreBE b, Posee p) { var g = b.relies(p); if (source(p)) return p.reglage.getInt(VAL); Posee s = proche(g, new CadreBE.Noeud(b, p)); return s == null ? null : s.reglage.getInt(VAL); }

    // --- quand la machine change ---------------------------------------------------------------------------------------------------------------------
    private static final Map<ServerLevel, Set<BlockPos>> AREVOIR = new WeakHashMap<>();
    /** Une pièce posée ou retirée là : au tour suivant, ce qui suivait une source partie redevient libre, et les sources redisent leur valeur. */
    static void change(ServerLevel l, BlockPos p) { var s = AREVOIR.computeIfAbsent(l, k -> new LinkedHashSet<>()); s.add(p.immutable()); for (Direction d : Direction.values()) s.add(p.relative(d)); }
    static void vider() { AREVOIR.clear(); REGLES.clear(); }
    static void tour(ServerLevel l) {
        var s = AREVOIR.get(l); if (s == null || s.isEmpty()) return; List<BlockPos> q = List.copyOf(s); s.clear(); Set<Posee> vus = Collections.newSetFromMap(new IdentityHashMap<>());
        for (BlockPos p : q) if (l.isLoaded(p) && l.getBlockEntity(p) instanceof CadreBE b) for (Posee x : List.copyOf(b.poses())) if ((source(x) || suit(x)) && !vus.contains(x)) {
            var g = b.relies(x); boolean la = false; for (var n : g) { vus.add(n.p()); la |= source(n.p()); }
            if (la) { for (var n : g) if (Commandes.genre(n.p().pose.id()) instanceof Commandes.Genre c && c.donne()) Commandes.redire(n.be(), n.p()); else if (source(n.p())) { n.p().reglage.remove(VAL); n.p().reglage.remove(VRAI); } continue; }   // relue au prochain tour de Capteurs, et redite à tous
            Set<CadreBE> voir = new LinkedHashSet<>(); for (var n : g) if (suit(n.p())) { CompoundTag r = n.p().reglage; r.remove(NOIR); r.remove(FORCE); Affiche.oublier(r); if (r.getByte("auto") == NOTRE) { r.remove("auto"); r.remove("dessin"); } n.p().bascule = Affiche.de(n.p().pose) != null && !r.getBoolean(Affiche.NUIT); voir.add(n.be()); }
            for (CadreBE c : voir) { c.setChanged(); Machines.change(c); c.rafraichir(); }
        }
    }
    /** Reprise en main, une pièce oublie ce qu'une source lui faisait faire. */
    static void effacer(CompoundTag r) { for (String k : new String[]{VAL, PCT, VRAI, NOIR, FORCE}) r.remove(k); Affiche.oublier(r); r.remove(Affiche.WEB); }

    // --- sur une matrice --------------------------------------------------------------------------------------------------------------------------------
    /** Chiffres de 3 × 5, une ligne par rang. */
    private static final int[][] CHIFFRES = {{7, 5, 5, 5, 7}, {2, 6, 2, 2, 7}, {7, 1, 7, 4, 7}, {7, 1, 3, 1, 7}, {5, 5, 7, 1, 1}, {7, 4, 7, 1, 7}, {7, 4, 7, 5, 7}, {7, 1, 2, 2, 2}, {7, 5, 7, 5, 7}, {7, 5, 7, 1, 7}, {0, 0, 7, 0, 0}};
    /** Le nombre s'il tient (deux chiffres sur 8, quatre sur 16) et sa jauge dessous ; sinon la jauge seule. */
    static byte[] nombre(int t, int v, int pct) {
        byte[] d = new byte[t * t]; byte c = (byte) (t == Dessin.COULEURS ? pct >= 75 ? 0x34 : pct >= 40 ? 0x3C : 0x0C : 0x30), e = (byte) (t == Dessin.COULEURS ? 0x3F : 0x30); String s = "" + v; int l = s.length() * 4 - 1, haut = t == 8 ? 0 : 3; boolean tient = l <= t;
        if (tient) for (int i = 0; i < s.length(); i++) { int[] m = CHIFFRES[s.charAt(i) == '-' ? 10 : s.charAt(i) - '0']; for (int y = 0; y < 5; y++) for (int x = 0; x < 3; x++) if ((m[y] >> 2 - x & 1) != 0) d[(haut + y) * t + (t - l) / 2 + 4 * i + x] = e; }
        int n = Math.round(pct * t / 100f); for (int y = tient ? t == 8 ? 6 : 11 : 0; y < (t == 8 ? 8 : tient ? 14 : 16); y++) for (int x = 0; x < n; x++) d[y * t + x] = c; return d;
    }
    /** Lettres de 3 × 5, un chiffre octal par rang. */
    private static final int[] LETTRES = {025755, 065656, 034443, 065556, 074647, 074644, 034553, 055755, 072227, 011152, 055655, 044447, 057755, 065555, 025552, 065644, 025563, 065655, 034216, 072222, 055557, 055552, 055775, 055255, 055222, 071247};
    /** Des lettres : les deux dernières sur 8 × 8, les huit dernières en deux rangs sur 16 × 16. */
    static byte[] ecrit(int t, String s) {
        byte[] d = new byte[t * t]; int n = t / 4, rangs = t / 8; if (s.length() > n * rangs) s = s.substring(s.length() - n * rangs); byte c = (byte) (t == Dessin.COULEURS ? 0x0F : 0x30);
        for (int i = 0; i < s.length(); i++) { char k = s.charAt(i); if (k == ' ') continue; int x0 = i % n * 4 + (s.length() == 1 ? (t - 3) / 2 : 0), y0 = i / n * 8 + 1; for (int y = 0; y < 5; y++) { int m = k <= '9' ? CHIFFRES[k - '0'][y] : LETTRES[k - 'A'] >> 3 * (4 - y) & 7; for (int x = 0; x < 3; x++) if ((m >> 2 - x & 1) != 0) d[(y0 + y) * t + x0 + x] = c; } } return d;
    }
    private Valeurs() {}
}
