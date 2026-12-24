package nexus;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.*;
import net.minecraft.sounds.*;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.*;
import net.minecraft.world.phys.*;

/**
 * Les pièces qui font un geste à elles : un faisceau, un œil qui le voit, une porte optique, un message en clignotant, un plateau qui tourne, un Rubik.
 * Le fichier d'une pièce le dit avec `"rayon": "faisceau"`. Les faisceaux sont regardés cinq fois par seconde, et seulement là où il y en a ; rien n'est envoyé tant que rien ne change.
 */
public final class Rayon {
    public enum Geste {
        AUCUN, /** Allumé, il tire un trait de lumière droit devant. */ FAISCEAU, /** Un faisceau le touche : sa machine s'allume. */ OEIL, /** Deux yeux sur ses côtés, un faisceau devant : elle calcule avec de la lumière. */ PORTE, /** Elle envoie un mot, bit par bit. */ MESSAGE, /** Son plateau tourne. */ PLATEAU, /** Il se joue. */ RUBIK, /** Un nid où on joue avec Tic (NidJeu). */ JEU, /** Un nid à quatre dimensions. */ QUATRE;
        static final Geste[] TOUS = values(); boolean tire() { return this == FAISCEAU || this == PORTE || this == MESSAGE; } boolean optique() { return tire() || this == OEIL; }
        public static Geste de(int i) { return TOUS[Math.clamp(i, 0, TOUS.length - 1)]; }
    }
    static int lire(com.google.gson.JsonObject o) { if (!o.has("rayon")) return 0; try { return Geste.valueOf(Univers.texte(o, "rayon", "").toUpperCase(Locale.ROOT)).ordinal(); } catch (IllegalArgumentException e) { throw new IllegalStateException("rayon : parmi " + Arrays.toString(Geste.TOUS).toLowerCase(Locale.ROOT)); } }
    public static Geste de(Pose p) { return p.bion() == null ? Geste.AUCUN : Geste.de(p.bion().rayon()); }
    /** Longueur du faisceau, en mm (absent : éteint) ; ce que calcule une porte ; ses deux entrées ; ce qui part, et quand ; ce qui est arrivé. */
    public static final String TRAIT = "ray", CALCUL = "calc", ENTREES = "ent", ENVOI = "env", DEPART = "envt", RECU = "recu", /** Ce que montre un plateau. */ OBJET = "objet"; private static final String VIF = "vif", COUP = "sgc", VU = "vu";
    public static final int PORTEE = 32, /** Tours par lettre : huit bits à dix par seconde. */ LETTRE = 16, MOT = 32;
    /** a : l'œil de gauche, b : celui de droite, vus de devant. */
    enum Calcul { ET("Les deux"), OU("Au moins un"), UN_SEUL("Un seul des deux"), AUCUN("Aucun"), MEMOIRE("Gauche allume, droite éteint"); final String nom; Calcul(String n) { nom = n; } static final Calcul[] TOUS = values();
        boolean oui(boolean a, boolean b, boolean avant) { return switch (this) { case ET -> a && b; case OU -> a || b; case UN_SEUL -> a != b; case AUCUN -> !a && !b; case MEMOIRE -> b ? false : a || avant; }; } }

    // --- cinq fois par seconde --------------------------------------------------------------------------------------------------------
    private static final Map<ServerLevel, Set<BlockPos>> ICI = new WeakHashMap<>();
    static void vider() { ICI.clear(); }
    static void entrer(ServerLevel l, CadreBE b) { boolean un = false; for (Posee p : b.poses()) un |= de(p.pose).optique(); var s = ICI.computeIfAbsent(l, k -> new LinkedHashSet<>()); if (un) s.add(b.getBlockPos().immutable()); else s.remove(b.getBlockPos()); }
    private record Ici(CadreBE b, Posee p) {}
    static void tour(ServerLevel l) {
        var s = ICI.get(l); if (s == null || s.isEmpty() || l.getGameTime() % 4 != 0) return; long t = l.getGameTime(); List<Ici> tous = new ArrayList<>(); Map<Posee, Integer> touches = new IdentityHashMap<>(); Map<Posee, String> mots = new IdentityHashMap<>();
        for (var i = s.iterator(); i.hasNext(); ) { BlockPos q = i.next(); if (!l.isLoaded(q)) continue; if (!(l.getBlockEntity(q) instanceof CadreBE b)) { i.remove(); continue; } for (Posee p : b.poses()) if (de(p.pose).optique()) tous.add(new Ici(b, p)); }
        for (Ici x : tous) { Geste g = de(x.p.pose); if (g.tire()) tirer(l, x, g, t, touches, mots); }
        for (Ici x : tous) switch (de(x.p.pose)) {
            case OEIL -> { boolean vu = touches.containsKey(x.p); if (vu != x.p.reglage.getBoolean(VU)) { x.p.reglage.putBoolean(VU, vu); x.b.basculerVers(x.p, vu); x.b.setChanged(); } if (mots.get(x.p) instanceof String m) recevoir(x, m); }
            case PORTE -> { int e = touches.getOrDefault(x.p, 0); CompoundTag r = x.p.reglage; boolean v = calcul(r).oui((e & 1) != 0, (e & 2) != 0, r.getBoolean(VIF)); if (e != r.getInt(ENTREES) || v != r.getBoolean(VIF)) { r.putInt(ENTREES, e); r.putBoolean(VIF, v); x.b.rafraichir(); } }
            default -> {}
        }
    }
    static Calcul calcul(CompoundTag r) { return Calcul.TOUS[Math.floorMod(r.getInt(CALCUL), Calcul.TOUS.length)]; }
    private static void tirer(ServerLevel l, Ici x, Geste g, long t, Map<Posee, Integer> touches, Map<Posee, String> mots) {
        CompoundTag r = x.p.reglage; boolean envoie = g == Geste.MESSAGE, oui = envoie ? r.contains(ENVOI) : x.p.on; if (!oui) { if (r.contains(TRAIT)) { r.remove(TRAIT); x.b.rafraichir(); } return; }
        var o = Capteurs.Oeil.de(x.b.getBlockPos(), x.p.pose, false); AABB zone = new AABB(o.ou(), o.ou().add(o.vers().scale(PORTEE))).inflate(.5); List<Entity> la = l.getEntities((Entity) null, zone, e -> e.isAlive() && !e.isSpectator() && e instanceof LivingEntity); var c = Capteurs.rayon(l, o.ou(), o.vers(), PORTEE, Capteurs.Onde.LASER, la);
        int mm = (int) (c.d() * 1024), avant = r.getInt(TRAIT); if (Math.abs(mm - avant) > 8) { r.putInt(TRAIT, mm); x.b.rafraichir(); }
        Posee vu = null; if (c.pos() != null && l.getBlockEntity(c.pos()) instanceof CadreBE b) { Vec3 q = o.ou().add(o.vers().scale(c.d())); vu = b.vise(q.subtract(Vec3.atLowerCornerOf(c.pos())), false); if (vu != null) { Geste k = de(vu.pose); Direction de = Direction.getNearest(-o.vers().x, -o.vers().y, -o.vers().z); int e = k == Geste.OEIL ? de == vu.pose.dir() ? 1 : 0 : k == Geste.PORTE ? de == Rot.tourner(vu.pose.rot(), Direction.EAST) ? 1 : de == Rot.tourner(vu.pose.rot(), Direction.WEST) ? 2 : 0 : 0; if (e == 0) vu = null; else if (!envoie) touches.merge(vu, e, (m, n) -> m | n); } }
        if (envoie) avancer(x, r, t, vu, mots);
    }

    // --- un message ---------------------------------------------------------------------------------------------------------------------
    /** Le mot à envoyer : ce qu'écrit un clavier de sa machine, sinon la valeur d'un capteur, sinon « SOS ». */
    static void envoyer(CadreBE b, Posee p, long t) {
        if (p.reglage.contains(ENVOI)) return; String m = ""; for (var n : b.relies(p)) if (Commandes.genre(n.p().pose.id()) == Commandes.Genre.CLAVIER) m = n.p().reglage.getString("mot"); if (m.isBlank() && Valeurs.pour(b, p) instanceof Integer v && !clavier(b, p)) m = "" + v; if (m.isBlank()) m = "SOS"; if (m.length() > MOT) m = m.substring(0, MOT);
        p.reglage.putString(ENVOI, m); p.reglage.putLong(DEPART, t); p.reglage.remove(RECU);
    }
    private static boolean clavier(CadreBE b, Posee p) { for (var n : b.relies(p)) if (Commandes.genre(n.p().pose.id()) == Commandes.Genre.CLAVIER) return true; return false; }
    /** Une lettre arrive entière si personne n'a coupé le faisceau pendant qu'elle passait ; sinon « ? ». */
    private static void avancer(Ici x, CompoundTag r, long t, Posee vu, Map<Posee, String> mots) {
        String m = r.getString(ENVOI); long d = t - r.getLong(DEPART); if (d < 0) { r.putLong(DEPART, t); return; } int i = (int) (d / LETTRE); boolean clair = vu != null && de(vu.pose) == Geste.OEIL;
        if (!clair) r.putBoolean("casse", true); if (d % LETTRE >= LETTRE - 4 && i < m.length()) { String l = r.getString(RECU) + (r.getBoolean("casse") ? "?" : m.substring(i, i + 1)); r.putString(RECU, l); r.remove("casse"); if (clair) mots.put(vu, l); }
        if (i >= m.length()) { r.remove(ENVOI); r.remove(DEPART); r.remove(RECU); r.remove("casse"); r.remove(TRAIT); x.b.rafraichir(); }
    }
    /** Il arrive lettre par lettre : tous les écrans de la machine l'écrivent. */
    private static void recevoir(Ici x, String m) {
        x.p.reglage.putString(RECU, m); Set<CadreBE> voir = new LinkedHashSet<>(); for (var n : x.b.relies(x.p)) { var f = Affiche.de(n.p().pose); if (f == null || !f.genre().image() || !f.genre().peut(Scene.Quoi.TEXTE)) continue; CompoundTag r = n.p().reglage; r.putByte(Affiche.SCENE, (byte) Scene.Quoi.TEXTE.ordinal()); r.putString(Affiche.MOT, m); voir.add(n.be()); }
        for (CadreBE c : voir) c.rafraichir(); var o = Capteurs.milieu(x.b.getBlockPos(), x.p); x.b.getLevel().playSound(null, o.x, o.y, o.z, SoundEvents.NOTE_BLOCK_BIT.value(), SoundSource.BLOCKS, .25f, 1.8f); x.b.setChanged();
    }

    // --- la main, un signal ----------------------------------------------------------------------------------------------------------------
    /** Ce qui ne s'allume pas comme le reste : une porte ne suit que la lumière, un message part au signal, un Rubik se mélange. true : c'est réglé ici. */
    static boolean signal(CadreBE b, Posee p, long t) {
        Geste g = de(p.pose); if (g != Geste.PORTE && g != Geste.MESSAGE && g != Geste.RUBIK) return false; boolean coup = p.jusqua > t || p.bascule; CompoundTag r = p.reglage;
        if (g != Geste.PORTE && coup != r.getBoolean(COUP)) { r.putBoolean(COUP, coup); if (coup && g == Geste.RUBIK) { r.putByteArray(CUBE, melange(b.getLevel().random)); r.remove(TOURNE); } else if (coup) envoyer(b, p, t); }
        p.on = g == Geste.PORTE ? r.getBoolean(VIF) : g == Geste.MESSAGE ? r.contains(ENVOI) : resolu(cube(r)); return true;
    }
    /** Un objet tendu au plateau : il en montre un pareil, l'objet reste en main. Le même encore : le plateau est vide. */
    static void montrer(CadreBE b, Posee p, net.minecraft.world.item.ItemStack s) { String k = Convoi.cle(s); if (k.equals(p.reglage.getString(OBJET))) p.reglage.remove(OBJET); else p.reglage.putString(OBJET, k); b.rafraichir(); }
    static boolean cliquable(Pose p) { Geste g = de(p); return g == Geste.PORTE || g == Geste.MESSAGE || g == Geste.RUBIK || g == Geste.FAISCEAU || g == Geste.PLATEAU || g == Geste.JEU || g == Geste.QUATRE; }
    static void clic(ServerPlayer j, CadreBE b, Posee p, Vec3 dans, Direction cote) {
        if (de(p.pose) == Geste.JEU) { NidJeu.clic(j, b, p, dans); return; } if (de(p.pose) == Geste.QUATRE) { Nid.dire(j, b.getBlockPos()); return; }
        ServerLevel l = j.serverLevel(); if (!j.mayBuild() || !l.mayInteract(j, b.getBlockPos())) return; long t = l.getGameTime(); CompoundTag r = p.reglage;
        switch (de(p.pose)) {
            case FAISCEAU -> b.basculer(p); case PLATEAU -> { p.bascule = !p.bascule; b.rafraichir(); } case MESSAGE -> { envoyer(b, p, t); b.rafraichir(); }
            case PORTE -> { r.putInt(CALCUL, Math.floorMod(r.getInt(CALCUL) + 1, Calcul.TOUS.length)); r.remove(VIF); b.rafraichir(); j.displayClientMessage(Component.literal(calcul(r).nom), true); }
            case RUBIK -> {
                Direction n = null; for (Direction d : Direction.values()) if (Rot.tourner(p.pose.rot(), d) == cote) n = d; if (n == null) return; Vec3 v = dans.subtract(p.pose.boite().getCenter()); Direction droite = droite(n), m = Rot.tourner(p.pose.rot(), droite); boolean horaire = v.dot(Vec3.atLowerCornerOf(m.getNormal())) >= 0;
                byte[] avant = cube(r), c = tourner(avant, n, horaire); r.putByteArray(CUBE, c); r.putIntArray(TOURNE, new int[]{n.get3DDataValue(), horaire ? 1 : 0, (int) (t >> 32), (int) t}); if (resolu(c) && !resolu(avant)) { r.putBoolean(COUP, true); b.impulsion(p, 40); l.playSound(null, b.getBlockPos(), SoundEvents.PLAYER_LEVELUP, SoundSource.BLOCKS, .6f, 1.4f); } b.rafraichir(); l.playSound(null, b.getBlockPos(), SoundEvents.LADDER_STEP, SoundSource.BLOCKS, .5f, 1.5f); return;
            }
            default -> { return; }
        }
        l.playSound(null, b.getBlockPos(), SoundEvents.STONE_BUTTON_CLICK_ON, SoundSource.BLOCKS, .4f, 1.6f);
    }

    // --- un Rubik de deux ----------------------------------------------------------------------------------------------------------------
    /** Les 24 couleurs, par face (dans l'ordre du jeu : bas, haut, nord, sud, ouest, est) puis par coin ; le dernier quart de tour (face, sens, heure sur deux entiers). */
    public static final String CUBE = "cube", TOURNE = "quart";
    public static final int[] COULEURS = {0xFFD500, 0xF4F4F4, 0x009B48, 0x0046AD, 0xFF5800, 0xB71234};
    /** Chaque vignette : son coin (x, y, z à -1 ou 1) et la face où elle est. */
    private static final int[][] PLACES = new int[24][]; private static final Map<Integer, Integer> RANG = new HashMap<>(); private static final int[][] QUARTS = new int[12][];
    private static int cle(int x, int y, int z, int f) { return (x + 1) * 100 + (y + 1) * 10 + z + 1 + f * 1000; }
    static {
        int k = 0; for (Direction d : Direction.values()) for (int a = -1; a <= 1; a += 2) for (int b = -1; b <= 1; b += 2) { int s = d.getAxisDirection().getStep(); int[] c = d.getAxis() == Direction.Axis.X ? new int[]{s, a, b} : d.getAxis() == Direction.Axis.Y ? new int[]{a, s, b} : new int[]{a, b, s}; PLACES[k] = new int[]{c[0], c[1], c[2], d.get3DDataValue()}; RANG.put(cle(c[0], c[1], c[2], d.get3DDataValue()), k++); }
        for (Direction d : Direction.values()) for (int h = 0; h < 2; h++) { int[] q = new int[24]; for (int i = 0; i < 24; i++) { int[] c = PLACES[i]; var n = d.getNormal(); if (c[0] * n.getX() + c[1] * n.getY() + c[2] * n.getZ() != 1) { q[i] = i; continue; } int[] p = quart(n, c[0], c[1], c[2], h == 1); var f = Direction.from3DDataValue(c[3]).getNormal(); int[] g = quart(n, f.getX(), f.getY(), f.getZ(), h == 1); q[RANG.get(cle(p[0], p[1], p[2], Direction.getNearest(g[0], g[1], g[2]).get3DDataValue()))] = i; } QUARTS[d.get3DDataValue() * 2 + h] = q; }
    }
    /** Un quart de tour autour de n, vu de dehors : v·n reste, le reste tourne. */
    private static int[] quart(Vec3i n, int x, int y, int z, boolean horaire) { int s = horaire ? -1 : 1, d = x * n.getX() + y * n.getY() + z * n.getZ(); int cx = n.getY() * z - n.getZ() * y, cy = n.getZ() * x - n.getX() * z, cz = n.getX() * y - n.getY() * x; return new int[]{d * n.getX() + s * cx, d * n.getY() + s * cy, d * n.getZ() + s * cz}; }
    public static int[] place(int i) { return PLACES[i]; }
    public static byte[] cube(CompoundTag r) { byte[] c = r.getByteArray(CUBE); if (c.length != 24) { c = new byte[24]; for (int i = 0; i < 24; i++) c[i] = (byte) (i / 4); } return c; }
    static byte[] tourner(byte[] c, Direction f, boolean horaire) { int[] q = QUARTS[f.get3DDataValue() * 2 + (horaire ? 1 : 0)]; byte[] r = new byte[24]; for (int i = 0; i < 24; i++) r[i] = c[q[i]]; return r; }
    static boolean resolu(byte[] c) { for (int i = 0; i < 24; i++) if (c[i] != c[i / 4 * 4]) return false; return true; }
    static byte[] melange(RandomSource h) { byte[] c = cube(new CompoundTag()); do for (int i = 0; i < 20; i++) c = tourner(c, Direction.from3DDataValue(h.nextInt(6)), h.nextBoolean()); while (resolu(c)); return c; }
    /** La droite de qui regarde cette face. */
    private static Direction droite(Direction n) { return n.getAxis() == Direction.Axis.Y ? Direction.WEST : n.getCounterClockWise(); }
    private Rayon() {}
}
