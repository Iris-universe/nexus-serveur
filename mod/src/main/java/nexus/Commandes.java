package nexus;

import com.google.gson.JsonObject;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.*;
import net.minecraft.server.level.*;
import net.minecraft.sounds.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Les contrôles : toute pièce qui a `commande`. Une main les touche, et ce qui est clipsé avec eux obéit : lampes dosées, machines, matrices, bions inventés, cubions sur tuyau.
 * Leur valeur circule comme celle d'un capteur (Valeurs) ; elles ne travaillent que quand on les touche.
 */
public final class Commandes {
    enum Genre {
        /** Une pression, un signal d'une seconde. */ BOUTON, /** Pareil, et elle tape sa lettre. */ TOUCHE, /** Il tape ce qu'on tape. */ CLAVIER, /** Le doigt donne un point : de gauche à droite, une valeur. */ TRACKPAD,
        /** Vingt crans par tour ; on appuie dessus pour couper. */ MOLETTE, /** Quatre sens et un bouton, tant qu'on tient. */ JOYSTICK, /** Une valeur là où on le pousse. */ CURSEUR, /** Un toucher allume, un autre éteint. */ TACTILE;
        /** Il donne une valeur de 0 à 100, qui reste. */ boolean dose() { return this == TRACKPAD || this == MOLETTE || this == CURSEUR; }
        /** La molette de la souris agit dessus. */ boolean roule() { return this == MOLETTE || this == CURSEUR || this == TOUCHE; }
    }
    static Genre lire(JsonObject o) { try { return Genre.valueOf(Univers.texte(o, "genre", "").toUpperCase(Locale.ROOT)); } catch (IllegalArgumentException e) { throw new IllegalStateException("commande : genre parmi " + Arrays.toString(Genre.values()).toLowerCase(Locale.ROOT)); } }
    private static final Map<String, Optional<Genre>> GENRES = new ConcurrentHashMap<>();
    static void oublier() { GENRES.clear(); }
    /** null : ce n'est pas un contrôle, ou d'un univers qui ne marche pas ici. */
    static Genre genre(String id) { if (id.indexOf(':') < 0) return null; return GENRES.computeIfAbsent(id, k -> { var d = Univers.ici(k) ? Univers.connue(k) : null; return d == null || !d.brut().has("commande") ? Optional.empty() : Optional.of(lire(d.brut().getAsJsonObject("commande"))); }).orElse(null); }

    // --- les touches ------------------------------------------------------------------------------------------------------------------
    /** Une lettre, un chiffre, l'espace, entrée, effacer, puis les flèches. */
    static final int ESPACE = 36, ENTREE = 37, EFFACER = 38, HAUT = 39, DROITE = 40, BAS = 41, GAUCHE = 42, TOUCHES = 43;
    private static final String SIGNES = "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789";
    static String nom(int k) { return k < 36 ? SIGNES.substring(k, k + 1) : List.of("espace", "entrée", "effacer", "haut", "droite", "bas", "gauche").get(k - 36); }
    /** Ce que le clavier garde écrit : `mot`. */ private static final int MOT = 8;

    // --- la main ------------------------------------------------------------------------------------------------------------------------
    /** Une fois lâché : le joystick revient au centre, le bouton remonte. */
    private record Tenu(BlockPos pos, Pose pose) {}
    private static final Map<ServerLevel, Map<Tenu, Long>> TENUS = new WeakHashMap<>();
    /** Clic droit tenu : le jeu le répète tous les 4 tours. */ private static final int LACHE = 6;
    static void vider() { TENUS.clear(); GENRES.clear(); }
    static void tour(ServerLevel l) {
        var m = TENUS.get(l); if (m == null || m.isEmpty()) return; long t = l.getGameTime(); List<Tenu> q = new ArrayList<>(); for (var e : m.entrySet()) if (e.getValue() <= t) q.add(e.getKey());
        for (Tenu k : q) { m.remove(k); if (l.isLoaded(k.pos) && l.getBlockEntity(k.pos) instanceof CadreBE b && b.trouver(k.pose) instanceof Posee x) lacher(b, x); }
    }
    private static boolean tenir(ServerLevel l, CadreBE b, Posee x) { return TENUS.computeIfAbsent(l, k -> new HashMap<>()).put(new Tenu(b.getBlockPos().immutable(), x.pose), l.getGameTime() + (genre(x.pose.id()) == Genre.CLAVIER ? 12 : LACHE)) != null; }
    private static void lacher(CadreBE b, Posee x) { Genre g = genre(x.pose.id()); if (g == Genre.JOYSTICK && x.reglage.getInt(Valeurs.VAL) > 0 || g == Genre.CLAVIER) piloter(b, x, 0, 0); if (g != Genre.CLAVIER) Valeurs.dire(b, x, etat(x, 0)); }
    /** Où ce point du bloc tombe sur sa façade, de 0 à 1 : de gauche à droite et de bas en haut, vu de devant. */
    static double[] ou(Pose p, Vec3 v) { Vec3 d = v.subtract(p.boite().getCenter()); AABB a = p.boite(); return new double[]{.5 - cote(p, Direction.EAST, d, a), .5 + cote(p, Direction.UP, d, a)}; }
    private static double cote(Pose p, Direction d, Vec3 v, AABB a) { Direction s = Rot.tourner(p.rot(), d); return v.dot(Vec3.atLowerCornerOf(s.getNormal())) / s.getAxis().choose(a.getXsize(), a.getYsize(), a.getZsize()); }
    static void clic(ServerPlayer j, CadreBE b, Posee x, Vec3 dans) {
        Genre g = genre(x.pose.id()); ServerLevel l = j.serverLevel(); if (!l.mayInteract(j, b.getBlockPos())) return; double[] o = ou(x.pose, dans); double u = Math.clamp(o[0], 0, 1), v = Math.clamp(o[1], 0, 1);
        switch (g) {
            case BOUTON -> { if (!tenir(l, b, x)) { son(b, true); Valeurs.dire(b, x, etat(x, 1)); b.impulsion(x, 20); } }
            case TOUCHE -> { if (!tenir(l, b, x)) { son(b, true); taper(b, x, lettre(x)); Valeurs.dire(b, x, etat(x, 1)); b.impulsion(x, 20); } }
            case CLAVIER -> PacketDistributor.sendToPlayer(j, new Reseau.ClavierVu(b.getBlockPos(), x.pose, x.reglage.getString("mot")));
            case TRACKPAD -> { x.reglage.putInt("y", (int) Math.round(100 * v)); doser(b, x, (int) Math.round(100 * u)); }
            case CURSEUR -> doser(b, x, (int) Math.round(100 * Math.clamp((u - .1) / .8, 0, 1)));
            case MOLETTE -> { if (deja(l, x)) return; son(b, true); if (x.reglage.getInt(Valeurs.VAL) > 0) { x.reglage.putInt("garde", x.reglage.getInt(Valeurs.VAL)); doser(b, x, 0); } else doser(b, x, x.reglage.contains("garde") ? x.reglage.getInt("garde") : 100); }
            case TACTILE -> { if (deja(l, x)) return; boolean oui = x.reglage.getInt(Valeurs.VAL) == 0; son(b, oui); Valeurs.dire(b, x, etat(x, oui ? 1 : 0)); Valeurs.tenir(b, x, oui); }
            case JOYSTICK -> {
                double a = u - .5, c = v - .5; int k = Math.abs(a) < .16 && Math.abs(c) < .16 ? 5 : Math.abs(c) >= Math.abs(a) ? c > 0 ? 1 : 3 : a > 0 ? 2 : 4; boolean tenait = tenir(l, b, x); if (tenait && x.reglage.getInt(Valeurs.VAL) == k) return;
                Valeurs.dire(b, x, etat(x, k)); if (k == 5) { son(b, true); b.impulsion(x, 20); return; } diriger(b, x, k);
            }
        }
    }
    /** Un clic tenu ne compte qu'une fois. */
    private static boolean deja(ServerLevel l, Posee x) { long t = l.getGameTime(); boolean d = t - x.presse < LACHE; x.presse = t; return d; }
    private static int lettre(Posee x) { return Math.clamp(x.reglage.getInt("lettre"), 0, 35); }
    /** La molette de la souris, au-dessus d'un contrôle. */
    static void rouler(ServerPlayer j, Reseau.Rouler r) {
        ServerLevel l = j.serverLevel(); if (!(touche(j, r.pos(), r.pose()) instanceof CadreBE b)) return; Posee x = b.trouver(r.pose()); Genre g = genre(x.pose.id()); if (g == null || !g.roule()) return; int s = Integer.signum(r.sens());
        if (g == Genre.TOUCHE) { x.reglage.putInt("lettre", Math.floorMod(lettre(x) + s, 36)); b.setChanged(); Valeurs.dire(b, x, etat(x, 0)); } else doser(b, x, Math.clamp(x.reglage.getInt(Valeurs.VAL) + 5 * s, 0, 100));
        l.playSound(null, r.pos(), SoundEvents.UI_BUTTON_CLICK.value(), SoundSource.BLOCKS, .08f, 1.8f);
    }
    static void touches(ServerPlayer j, Reseau.Taper r) { if (r.touche() < 0 || r.touche() >= TOUCHES || !(touche(j, r.pos(), r.pose()) instanceof CadreBE b)) return; Posee x = b.trouver(r.pose()); if (genre(x.pose.id()) != Genre.CLAVIER) return; son(b, false); taper(b, x, r.touche()); }
    private static CadreBE touche(ServerPlayer j, BlockPos p, Pose q) { ServerLevel l = j.serverLevel(); return l.isLoaded(p) && j.canInteractWithBlock(p, 2) && l.mayInteract(j, p) && !j.isSpectator() && l.getBlockEntity(p) instanceof CadreBE b && b.trouver(q) != null ? b : null; }
    private static void son(CadreBE b, boolean bas) { b.getLevel().playSound(null, b.getBlockPos(), SoundEvents.STONE_BUTTON_CLICK_ON, SoundSource.BLOCKS, .25f, bas ? 1.7f : 2f); }

    // --- ce que ça fait -----------------------------------------------------------------------------------------------------------------
    /** Une valeur qui reste : les lampes de sa machine la suivent, et à zéro tout s'éteint. */
    static void doser(CadreBE b, Posee x, int v) {
        int avant = x.reglage.getInt(Valeurs.VAL); boolean neuf = !x.reglage.contains(Valeurs.VAL); if (!neuf && avant == v && genre(x.pose.id()) != Genre.TRACKPAD) return; Valeurs.dire(b, x, etat(x, v)); Valeurs.forcer(b, x, v); if (neuf || avant > 0 != v > 0) Valeurs.tenir(b, x, v > 0);
    }
    /** Une touche tapée : les bions inventés l'entendent, une matrice l'écrit, les flèches pilotent, entrée donne un signal. */
    static void taper(CadreBE b, Posee x, int k) {
        for (var n : b.relies(x)) Programme.evenement(n.be(), n.p(), Programme.Sorte.TOUCHE, k); String m = x.reglage.getString("mot");
        if (k >= HAUT) { tenir((ServerLevel) b.getLevel(), b, x); diriger(b, x, k - HAUT + 1); return; } if (genre(x.pose.id()) != Genre.CLAVIER) return;
        if (k == ENTREE) { b.impulsion(x, 40); m = ""; } else if (k == EFFACER) m = m.isEmpty() ? m : m.substring(0, m.length() - 1); else { m += k == ESPACE ? " " : nom(k); if (m.length() > MOT) m = m.substring(m.length() - MOT); }
        x.reglage.putString("mot", m); b.setChanged(); Valeurs.dire(b, x, etat(x, m.length()));
    }
    /** 1 haut, 2 droite, 3 bas, 4 gauche : un cubion sur tuyau avance, recule ou tourne ; en haut les machines marchent, en bas elles s'arrêtent. */
    private static void diriger(CadreBE b, Posee x, int k) {
        if (genre(x.pose.id()) == Genre.JOYSTICK) for (var n : b.relies(x)) Programme.evenement(n.be(), n.p(), Programme.Sorte.TOUCHE, HAUT + k - 1);
        piloter(b, x, k == 1 ? 1 : k == 3 ? -1 : 0, k == 2 ? 1 : k == 4 ? -1 : 0); if (k == 1 || k == 3) Automate.commander(b.relies(x), k == 1);
    }
    static final int PRES = 4;
    /** Les cubions sur tuyau tout près ; avec un bion radio, tous ceux qui en ont un aussi, à 128 blocs. */
    static void piloter(CadreBE b, Posee x, int marche, int tourne) {
        boolean radio = CadreBE.contient(b.relies(x), "bion_radio"); Vec3 o = Capteurs.milieu(b.getBlockPos(), x); int n = radio ? Radio.PORTEE : PRES;
        for (CubionTuyau c : ((ServerLevel) b.getLevel()).getEntitiesOfClass(CubionTuyau.class, new AABB(o, o).inflate(n), c -> { double d = c.distanceToSqr(o); return d <= PRES * PRES || radio && c.radio() && d <= n * n; })) c.manette(marche, tourne);
    }

    // --- ce que ça montre ---------------------------------------------------------------------------------------------------------------
    /** Sa valeur, et ce qu'en montre une matrice : un nombre, un point, une flèche, ce qu'on écrit. */
    static Valeurs.Lecture etat(Posee x, int v) {
        int y = x.reglage.getInt("y"); String mot = x.reglage.getString("mot"); return switch (genre(x.pose.id())) {
            case MOLETTE, CURSEUR -> new Valeurs.Lecture(v, v, null); case TRACKPAD -> new Valeurs.Lecture(v, v, t -> point(t, v, y)); case CLAVIER -> new Valeurs.Lecture(v, 100.0 * v / MOT, t -> Valeurs.ecrit(t, mot)); case TOUCHE -> { String s = nom(lettre(x)); yield new Valeurs.Lecture(v, 100.0 * v, t -> Valeurs.ecrit(t, s)); }
            case JOYSTICK -> new Valeurs.Lecture(v, 20.0 * v, t -> fleche(t, v)); case BOUTON, TACTILE -> new Valeurs.Lecture(v, 100.0 * v, t -> plein(t, v > 0)); };
    }
    private static byte[] plein(int t, boolean oui) { byte[] d = new byte[t * t]; int m = t / 4; for (int y = m; y < t - m; y++) for (int x = m; x < t - m; x++) if (oui || y == m || y == t - m - 1 || x == m || x == t - m - 1) d[y * t + x] = (byte) (t == Dessin.COULEURS ? oui ? 0x0C : 0x15 : 0x30); return d; }
    private static byte[] point(int t, int u, int v) { byte[] d = new byte[t * t]; int x = Math.min(t - 1, u * t / 100), y = t - 1 - Math.min(t - 1, v * t / 100); for (int i = 0; i < t; i++) if (t == Dessin.COULEURS) d[y * t + i] = d[i * t + x] = 0x01; d[y * t + x] = (byte) (t == Dessin.COULEURS ? 0x3F : 0x30); return d; }
    private static byte[] fleche(int t, int k) {
        byte[] d = new byte[t * t]; byte c = (byte) (t == Dessin.COULEURS ? 0x38 : 0x30); int m = t / 2; if (k == 0 || k == 5) { int r = t / 8 * (k == 0 ? 1 : 2); for (int y = m - r; y < m + r; y++) for (int x = m - r; x < m + r; x++) d[y * t + x] = c; return d; }
        for (int y = 0; y < t; y++) for (int x = 0; x < t; x++) { int a = k == 1 ? y : k == 3 ? t - 1 - y : k == 4 ? x : t - 1 - x, b = k % 2 == 1 ? x : y, h = Math.min(a, m) - t / 8; if (h >= 0 && (a < m ? b >= m - 1 - h && b <= m + h : a < t - t / 8 && Math.abs(2 * b - t + 1) <= t / 4)) d[y * t + x] = c; } return d;
    }
    /** Sous le viseur. */
    static String texte(Posee x) { int v = x.reglage.getInt(Valeurs.VAL); return switch (genre(x.pose.id())) { case MOLETTE, CURSEUR, TRACKPAD -> v + " %"; case TOUCHE -> nom(lettre(x)); case CLAVIER -> x.reglage.getString("mot"); case TACTILE -> v > 0 ? "allumé" : "éteint"; default -> ""; }; }
    /** La machine a changé : ce qui vient de s'y clipser doit suivre aussi. */
    static void redire(CadreBE b, Posee x) { Genre g = genre(x.pose.id()); int v = x.reglage.getInt(Valeurs.VAL); boolean la = x.reglage.contains(Valeurs.VAL); x.reglage.remove(Valeurs.VAL); Valeurs.dire(b, x, etat(x, v)); if (g.dose() && la) { Valeurs.forcer(b, x, v); Valeurs.tenir(b, x, v > 0); } else if (g == Genre.TACTILE && la) Valeurs.tenir(b, x, v > 0); }
    private Commandes() {}
}
