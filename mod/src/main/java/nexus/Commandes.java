package nexus;

import com.google.gson.JsonObject;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.*;
import net.minecraft.nbt.*;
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
        /** Vingt crans par tour ; on appuie dessus pour couper. */ MOLETTE, /** Quatre sens et un bouton, tant qu'on tient. */ JOYSTICK, /** Une valeur là où on le pousse. */ CURSEUR, /** Un toucher allume, un autre éteint. */ TACTILE,
        /** Il compte les pressions et les signaux. */ COMPTEUR, /** Il apprend ce qu'on tape et le refait au signal. */ MACRO, /** Le regard y sert de main. */ REGARD, /** Il parle. */ BUZZER, /** Il reconnaît un doigt. */ EMPREINTE, /** Il sent où l'on tape sur sa machine : une case de 1 à 9. */ FRAPPE, /** Il enregistre ce que font les mains, et le rejoue. */ TSOIN;
        /** Il a une valeur, qui circule. */ boolean donne() { return this != MACRO && this != REGARD && this != BUZZER && this != EMPREINTE && this != TSOIN; }
        /** Il donne une valeur de 0 à 100, qui reste. */ boolean dose() { return this == TRACKPAD || this == MOLETTE || this == CURSEUR; }
        /** La molette de la souris agit dessus. */ boolean roule() { return this == MOLETTE || this == CURSEUR || this == TOUCHE || this == COMPTEUR || this == BUZZER; }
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
    static void vider() { TENUS.clear(); GENRES.clear(); JEUX.clear(); YEUX.clear(); BANDES.clear(); }
    static void tour(ServerLevel l) {
        if (!JEUX.isEmpty()) jouer(l); if (!BANDES.isEmpty()) rejouer(l); if (l.getGameTime() % 4 == 0) regarder(l); var m = TENUS.get(l); if (m == null || m.isEmpty()) return; long t = l.getGameTime(); List<Tenu> q = new ArrayList<>(); for (var e : m.entrySet()) if (e.getValue() <= t) q.add(e.getKey());
        for (Tenu k : q) { m.remove(k); if (l.isLoaded(k.pos) && l.getBlockEntity(k.pos) instanceof CadreBE b && b.trouver(k.pose) instanceof Posee x) lacher(b, x); }
    }
    private static boolean tenir(ServerLevel l, CadreBE b, Posee x) { return TENUS.computeIfAbsent(l, k -> new HashMap<>()).put(new Tenu(b.getBlockPos().immutable(), x.pose), l.getGameTime() + (genre(x.pose.id()) == Genre.CLAVIER ? 12 : LACHE)) != null; }
    private static void lacher(CadreBE b, Posee x) { Genre g = genre(x.pose.id()); if (g == Genre.JOYSTICK && x.reglage.getInt(Valeurs.VAL) > 0 || g == Genre.CLAVIER) { piloter(b, x, 0, 0); retenir(b, x, LACHEE); } if (g != Genre.CLAVIER) Valeurs.dire(b, x, etat(x, 0)); }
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
            case COMPTEUR -> { if (deja(l, x)) return; son(b, true); int n = x.reglage.getInt(Valeurs.VAL); compter(b, x, u > .8 ? 0 : v >= .5 ? n + 1 : n - 1); }
            case MACRO -> { if (deja(l, x)) return; son(b, true); JEUX.remove(x); if (x.reglage.getBoolean("apprend")) x.reglage.remove("apprend"); else { x.reglage.putBoolean("apprend", true); x.reglage.remove("suite"); x.recu = 0; } b.setChanged(); }
            case BUZZER -> { if (!deja(l, x)) parler(b, x); }
            case REGARD -> {}
            case FRAPPE -> frapper(j, b, x, dans, x.pose.dir());
            case TSOIN -> { if (deja(l, x)) return; son(b, true); bande(b, x); }
            case EMPREINTE -> { if (!deja(l, x)) doigt(j, b, x); }
            case JOYSTICK -> {
                double a = u - .5, c = v - .5; int k = Math.abs(a) < .16 && Math.abs(c) < .16 ? 5 : Math.abs(c) >= Math.abs(a) ? c > 0 ? 1 : 3 : a > 0 ? 2 : 4; boolean tenait = tenir(l, b, x); if (tenait && x.reglage.getInt(Valeurs.VAL) == k) return;
                Valeurs.dire(b, x, etat(x, k)); if (k == 5) { son(b, true); b.impulsion(x, 20); return; } diriger(b, x, k);
            }
        }
    }
    /** Main nue sur une pièce qui ne fait rien d'autre : le bion frappe de sa machine sent où. false : elle n'en a pas. */
    static boolean frapper(ServerPlayer j, CadreBE b, Posee touchee, Vec3 dans, Direction face) {
        CadreBE.Noeud f = null; for (var n : b.relies(touchee)) if (genre(n.p().pose.id()) == Genre.FRAPPE) { f = n; break; } if (f == null) return false; ServerLevel l = j.serverLevel(); if (!l.mayInteract(j, b.getBlockPos())) return true;
        int k = caseDe(touchee.pose.boite(), dans, face); if (tenir(l, f.be(), f.p()) && f.p().reglage.getInt(Valeurs.VAL) == k) return true;
        l.playSound(null, b.getBlockPos(), SoundEvents.WOOD_HIT, SoundSource.BLOCKS, .35f, 1.5f + .05f * k); f.p().reglage.putInt("y", k); /* elle reste à l'écran */ Valeurs.dire(f.be(), f.p(), etat(f.p(), k)); f.be().impulsion(f.p(), 20); return true;
    }
    /** Comme les touches d'un téléphone, vu de dehors : 1 en haut à gauche, 9 en bas à droite. Dessus et dessous : le nord en haut. */
    static int caseDe(AABB a, Vec3 v, Direction f) {
        double x = (v.x - a.minX) / a.getXsize(), y = (v.y - a.minY) / a.getYsize(), z = (v.z - a.minZ) / a.getZsize(), u = switch (f) { case NORTH -> 1 - x; case SOUTH, UP, DOWN -> x; case EAST -> 1 - z; case WEST -> z; }, h = f.getAxis() == Direction.Axis.Y ? 1 - z : y;
        return 1 + Math.clamp((int) (3 * u), 0, 2) + 3 * (2 - Math.clamp((int) (3 * h), 0, 2));
    }
    static final int DOIGTS = 32;
    /** Le premier doigt est le maître. Accroupi, il ouvre dix secondes : les doigts qui se posent alors s'apprennent, ou s'oublient s'il les connaît. */
    private static void doigt(ServerPlayer j, CadreBE b, Posee x) {
        ListTag l = x.reglage.getList("doigts", Tag.TAG_INT_ARRAY); long t = j.level().getGameTime(); IntArrayTag moi = NbtUtils.createUUID(j.getUUID()); int k = l.indexOf(moi); boolean ouvert = x.reglage.getLong("ecoute") > t; String s;
        if (l.isEmpty()) { l.add(moi); x.reglage.put("doigts", l); s = "Ton doigt est le maître"; } else if (k == 0 && j.isShiftKeyDown()) { x.reglage.putLong("ecoute", t + 200); s = "Au suivant : 10 s"; }
        else if (ouvert && k != 0) { if (k > 0) l.remove(k); else if (l.size() < DOIGTS) l.add(moi); x.reglage.put("doigts", l); x.reglage.remove("ecoute"); s = k > 0 ? "Oublié" : l.contains(moi) ? "Appris" : "Il est plein"; }
        else if (k < 0) { b.getLevel().playSound(null, b.getBlockPos(), net.minecraft.sounds.SoundEvents.CHEST_LOCKED, net.minecraft.sounds.SoundSource.BLOCKS, .5f, 1.4f); j.displayClientMessage(net.minecraft.network.chat.Component.literal("Doigt inconnu").withColor(0xE65C5C), true); return; } else { son(b, true); b.impulsion(x, 60); return; }
        son(b, true); b.setChanged(); j.displayClientMessage(net.minecraft.network.chat.Component.literal(s), true);
    }
    /** Un clic tenu ne compte qu'une fois. */
    private static boolean deja(ServerLevel l, Posee x) { long t = l.getGameTime(); boolean d = t - x.presse < LACHE; x.presse = t; return d; }
    private static int lettre(Posee x) { return Math.clamp(x.reglage.getInt("lettre"), 0, 35); }
    /** La molette de la souris, au-dessus d'un contrôle. */
    static void rouler(ServerPlayer j, Reseau.Rouler r) {
        ServerLevel l = j.serverLevel(); if (!(touche(j, r.pos(), r.pose()) instanceof CadreBE b)) return; Posee x = b.trouver(r.pose()); Genre g = genre(x.pose.id()); if (g == null || !g.roule()) return; int s = Integer.signum(r.sens());
        if (g == Genre.TOUCHE) { x.reglage.putInt("lettre", Math.floorMod(lettre(x) + s, 36)); b.setChanged(); Valeurs.dire(b, x, etat(x, 0)); } else if (g == Genre.COMPTEUR) compter(b, x, x.reglage.getInt(Valeurs.VAL) + s); else if (g == Genre.BUZZER) { x.reglage.putInt("dit", Math.floorMod(x.reglage.getInt("dit") + s, Paroles.CHOIX.size())); b.setChanged(); } else doser(b, x, Math.clamp(x.reglage.getInt(Valeurs.VAL) + 5 * s, 0, 100));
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
        if (k < HAUT) retenir(b, x, k); if (k >= HAUT) { tenir((ServerLevel) b.getLevel(), b, x); diriger(b, x, k - HAUT + 1); return; } if (genre(x.pose.id()) != Genre.CLAVIER) return;
        if (k == ENTREE) { b.impulsion(x, 40); m = ""; } else if (k == EFFACER) m = m.isEmpty() ? m : m.substring(0, m.length() - 1); else { m += k == ESPACE ? " " : nom(k); if (m.length() > MOT) m = m.substring(m.length() - MOT); }
        x.reglage.putString("mot", m); b.setChanged(); Valeurs.dire(b, x, etat(x, m.length()));
    }
    /** 1 haut, 2 droite, 3 bas, 4 gauche : un cubion sur tuyau avance, recule ou tourne ; en haut les machines marchent, en bas elles s'arrêtent. */
    private static void diriger(CadreBE b, Posee x, int k) {
        retenir(b, x, HAUT + k - 1); if (genre(x.pose.id()) != Genre.CLAVIER) for (var n : b.relies(x)) Programme.evenement(n.be(), n.p(), Programme.Sorte.TOUCHE, HAUT + k - 1);
        piloter(b, x, k == 1 ? 1 : k == 3 ? -1 : 0, k == 2 ? 1 : k == 4 ? -1 : 0); if ((k == 1 || k == 3) && !Robot.est(b)) Automate.commander(b.relies(x), k == 1);
    }
    // --- compter, apprendre, regarder, parler ---------------------------------------------------------------------------------------------
    private static void compter(CadreBE b, Posee x, int n) { Valeurs.dire(b, x, etat(x, Math.clamp(n, 0, 9999))); }
    private static void parler(CadreBE b, Posee x) { int k = Math.floorMod(x.reglage.getInt("dit"), Paroles.CHOIX.size()); if (k > 0) { Paroles.dire(b, x, List.of(Paroles.CHOIX.get(k))); return; } Integer v = Valeurs.pour(b, x); if (v != null) Paroles.dire(b, x, Paroles.nombre(v)); }
    /** Son cubion vient de s'allumer. */
    static void signal(CadreBE b, Posee x) { Genre g = genre(x.pose.id()); if (g == Genre.COMPTEUR) compter(b, x, x.reglage.getInt(Valeurs.VAL) + 1); else if (g == Genre.BUZZER) parler(b, x); else if (g == Genre.TSOIN && !x.reglage.getBoolean("apprend") && x.reglage.contains("suite")) BANDES.putIfAbsent(x, new Bande(b, x)); else if (g == Genre.MACRO && !x.reglage.getBoolean("apprend") && x.reglage.contains("suite")) JEUX.putIfAbsent(x, new Jeu(b, x)); }
    /** Une flèche ou un joystick vient d'être lâché. */ static final int LACHEE = 43; private static final int SUITE = 128, ATTENTE = 200;
    /** Un bion qui apprend, dans la machine où l'on tape : la touche, et combien de tours après la précédente (dix secondes au plus). */
    private static void retenir(CadreBE b, Posee de, int k) {
        long t = b.getLevel().getGameTime(); for (var n : b.relies(de)) if (n.p() != de && genre(n.p().pose.id()) == Genre.MACRO && n.p().reglage.getBoolean("apprend")) { int[] s = n.p().reglage.getIntArray("suite"); if (s.length >= SUITE || s.length == 0 && k == LACHEE) continue; s = Arrays.copyOf(s, s.length + 1); s[s.length - 1] = (int) (s.length == 1 ? 0 : Math.clamp(t - n.p().recu, 0, ATTENTE)) << 8 | k; n.p().recu = t; n.p().reglage.putIntArray("suite", s); n.be().setChanged(); }
    }
    /** Son bloc a changé de place (Robot) : ce qu'il rejoue continue. */
    static void deplacer(CadreBE a, CadreBE b, Map<Posee, Posee> neuves) { for (Posee x : List.copyOf(JEUX.keySet())) if (JEUX.get(x).b == a && neuves.get(x) instanceof Posee n) { Jeu q = JEUX.remove(x); q.b = b; JEUX.put(n, q); } for (Posee x : List.copyOf(BANDES.keySet())) if (BANDES.get(x).b == a && neuves.get(x) instanceof Posee n) { Bande q = BANDES.remove(x); q.b = b; BANDES.put(n, q); } }
    private static final class Jeu { CadreBE b; final int[] s; int i; long t; Jeu(CadreBE b, Posee x) { this.b = b; s = x.reglage.getIntArray("suite"); t = b.getLevel().getGameTime() + 1; } }
    private static final Map<Posee, Jeu> JEUX = new IdentityHashMap<>();
    /** Il refait la suite, au même rythme. S'il y a un clavier dans la machine, c'est lui qui l'écrit. */
    private static void jouer(ServerLevel l) {
        long t = l.getGameTime(); for (Posee x : List.copyOf(JEUX.keySet())) { Jeu q = JEUX.get(x); if (q == null || q.b.getLevel() != l || q.t > t) continue; if (q.b.isRemoved() || q.b.trouver(x.pose) != x) { JEUX.remove(x); continue; }
            int k = q.s[q.i] & 255; if (k == LACHEE) piloter(q.b, x, 0, 0); else { CadreBE.Noeud c = null; for (var n : q.b.relies(x)) if (genre(n.p().pose.id()) == Genre.CLAVIER) { c = n; break; } if (k >= HAUT) diriger(q.b, x, k - HAUT + 1); else if (c != null) taper(c.be(), c.p(), k); else for (var n : q.b.relies(x)) Programme.evenement(n.be(), n.p(), Programme.Sorte.TOUCHE, k); if (k == ENTREE && c == null) q.b.impulsion(x, 40); }
            if (++q.i >= q.s.length) { JEUX.remove(x); if (k >= HAUT && k != LACHEE) piloter(q.b, x, 0, 0); } else q.t = t + Math.max(1, q.s[q.i] >> 8); }
    }
    // --- la bande : ce que les mains ont fait sur sa machine, chaque contrôle et chaque valeur, rejoué au même rythme ---------------------------------
    /** Gestes au plus, contrôles différents, silence le plus long en tours. */ static final int GESTES = 512, SOURCES = 16, SILENCE = 1200;
    private static final class Bande { CadreBE b; final int[] s; final List<String> qui = new ArrayList<>(); int i; long t; Bande(CadreBE b, Posee x) { this.b = b; s = x.reglage.getIntArray("suite"); for (Tag k : x.reglage.getList("qui", Tag.TAG_STRING)) qui.add(k.getAsString()); t = b.getLevel().getGameTime() + 1; } }
    private static final Map<Posee, Bande> BANDES = new IdentityHashMap<>(); /** Une valeur redite, ou rejouée : pas une main. */ private static boolean redit;
    /** Clic : il enregistre ; il rejoue en boucle ; il s'arrête. */
    private static void bande(CadreBE b, Posee x) {
        CompoundTag r = x.reglage; boolean joue = r.getBoolean("joue") || BANDES.containsKey(x);
        if (r.getBoolean("apprend")) { r.remove("apprend"); if (r.getIntArray("suite").length > 0) { r.putInt("fin", (int) Math.clamp(b.getLevel().getGameTime() - x.recu, 1, SILENCE)); r.putBoolean("joue", true); BANDES.put(x, new Bande(b, x)); } }
        else if (joue) { r.remove("joue"); BANDES.remove(x); } else { for (String k : List.of("suite", "qui", "fin")) r.remove(k); r.putBoolean("apprend", true); } b.setChanged(); b.rafraichir();
    }
    /** Le nom d'un contrôle dans sa machine : ce qu'il est, et le combientième. Il reste bon quand la machine bouge ou tourne. */
    private static String nommer(List<CadreBE.Noeud> g, Posee de) { int k = 0; for (var n : g) { if (n.p() == de) break; if (n.p().pose.id().equals(de.pose.id())) k++; } return de.pose.id() + "#" + k; }
    private static CadreBE.Noeud trouver(List<CadreBE.Noeud> g, String nom) { int i = nom.lastIndexOf('#'), k = Integer.parseInt(nom.substring(i + 1)); String id = nom.substring(0, i); for (var n : g) if (n.p().pose.id().equals(id) && k-- == 0) return n; return null; }
    /** Un contrôle de cette machine a changé de valeur (Valeurs.dire) : la bande qui enregistre la note. */
    static void noter(CadreBE b, Posee de, int v, List<CadreBE.Noeud> g) {
        if (redit || genre(de.pose.id()) == null) return; long t = b.getLevel().getGameTime(); for (var n : g) if (genre(n.p().pose.id()) == Genre.TSOIN && n.p().reglage.getBoolean("apprend")) {
            CompoundTag r = n.p().reglage; int[] s = r.getIntArray("suite"); if (s.length >= GESTES) continue; ListTag q = r.getList("qui", Tag.TAG_STRING); StringTag nom = StringTag.valueOf(nommer(g, de)); int k = q.indexOf(nom); if (k < 0) { if (q.size() >= SOURCES) continue; k = q.size(); q.add(nom); r.put("qui", q); }
            s = Arrays.copyOf(s, s.length + 1); s[s.length - 1] = k << 26 | Math.clamp(v, 0, 9999) << 12 | (s.length == 1 ? 0 : (int) Math.clamp(t - n.p().recu, 0, SILENCE)); n.p().recu = t; r.putIntArray("suite", s); n.be().setChanged(); }
    }
    private static void rejouer(ServerLevel l) {
        long t = l.getGameTime(); for (Posee x : List.copyOf(BANDES.keySet())) { Bande q = BANDES.get(x); if (q == null || q.b.getLevel() != l || q.t > t) continue; if (q.b.isRemoved() || q.b.trouver(x.pose) != x || q.s.length == 0) { BANDES.remove(x); continue; }
            var g = q.b.relies(x); do { int e = q.s[q.i]; int k = e >> 26; CadreBE.Noeud n = k < q.qui.size() ? trouver(g, q.qui.get(k)) : null; if (n != null) { redit = true; try { refaire(n.be(), n.p(), e >> 12 & 16383); } finally { redit = false; } } } while (++q.i < q.s.length && (q.s[q.i] & 4095) == 0);
            if (q.i < q.s.length) q.t = t + (q.s[q.i] & 4095); else if (x.reglage.getBoolean("joue")) { q.i = 0; q.t = t + Math.max(4, x.reglage.getInt("fin")); } else BANDES.remove(x); }
    }
    /** Comme si la main y était. */
    private static void refaire(CadreBE b, Posee x, int v) {
        Genre g = genre(x.pose.id()); if (g == null || !g.donne()) return; if (g.dose()) { doser(b, x, v); return; }
        switch (g) { case TACTILE -> { Valeurs.dire(b, x, etat(x, v)); Valeurs.tenir(b, x, v > 0); } case COMPTEUR -> compter(b, x, v); case JOYSTICK -> { if (v == 0) { lacher(b, x); return; } Valeurs.dire(b, x, etat(x, v)); if (v < 5) diriger(b, x, v); else b.impulsion(x, 20); } case BOUTON, TOUCHE, FRAPPE -> { if (g == Genre.FRAPPE && v > 0) x.reglage.putInt("y", v); Valeurs.dire(b, x, etat(x, v)); if (v == 0) return; if (g == Genre.TOUCHE) taper(b, x, lettre(x)); b.impulsion(x, 20); } default -> {} }
    }
    private static final Map<ServerLevel, Set<BlockPos>> YEUX = new WeakHashMap<>(); static final int LOIN = 8;
    static void entrer(ServerLevel l, CadreBE b) { boolean un = false; for (Posee p : b.poses()) { Genre g = genre(p.pose.id()); un |= g == Genre.REGARD; if (g == Genre.TSOIN && p.reglage.getBoolean("joue")) BANDES.putIfAbsent(p, new Bande(b, p)); } var s = YEUX.computeIfAbsent(l, k -> new LinkedHashSet<>()); if (un) s.add(b.getBlockPos().immutable()); else s.remove(b.getBlockPos()); }
    /** Qui regarde une commande d'une machine à œil, à 8 blocs, et s'accroupit : c'est comme un clic, mains libres. Rien de visé à commander : tout le cubion bascule. */
    private static void regarder(ServerLevel l) {
        var s = YEUX.get(l); if (s == null || s.isEmpty()) return; for (ServerPlayer j : l.players()) {
            if (!j.isShiftKeyDown() || j.isSpectator() || !j.mayBuild()) continue; BlockPos la = null; for (BlockPos p : s) if (p.closerToCenterThan(j.position(), LOIN + 2)) { la = p; break; } if (la == null) continue; Vec3 a = j.getEyePosition(); BlockHitResult h = l.clip(new net.minecraft.world.level.ClipContext(a, a.add(j.getViewVector(1).scale(LOIN)), net.minecraft.world.level.ClipContext.Block.OUTLINE, net.minecraft.world.level.ClipContext.Fluid.NONE, j));
            if (h.getType() != HitResult.Type.BLOCK || !(l.getBlockEntity(h.getBlockPos()) instanceof CadreBE b) || !l.mayInteract(j, h.getBlockPos())) continue; Vec3 v = h.getLocation().subtract(Vec3.atLowerCornerOf(h.getBlockPos())); Posee x = b.vise(v, false); if (x == null || b.relies(x).stream().noneMatch(n -> genre(n.p().pose.id()) == Genre.REGARD)) continue;
            Genre g = genre(x.pose.id()); if (g == Genre.CLAVIER) continue; if (g != null && g != Genre.REGARD) clic(j, b, x, v); else if (!deja(l, x)) { son(b, true); b.basculer(x); }
        }
    }
    static final int PRES = 4;
    /** Les cubions sur tuyau tout près ; avec un bion radio, tous ceux qui en ont un aussi, à 128 blocs. */
    static void piloter(CadreBE b, Posee x, int marche, int tourne) {
        boolean radio = CadreBE.contient(b.relies(x), "bion_radio"); Vec3 o = Capteurs.milieu(b.getBlockPos(), x); int n = radio ? Radio.PORTEE : PRES; Robot.piloter((ServerLevel) b.getLevel(), o, radio, marche, tourne);
        for (CubionTuyau c : ((ServerLevel) b.getLevel()).getEntitiesOfClass(CubionTuyau.class, new AABB(o, o).inflate(n), c -> { double d = c.distanceToSqr(o); return d <= PRES * PRES || radio && c.radio() && d <= n * n; })) c.manette(marche, tourne);
    }

    // --- ce que ça montre ---------------------------------------------------------------------------------------------------------------
    /** Sa valeur, et ce qu'en montre une matrice : un nombre, un point, une flèche, ce qu'on écrit. */
    static Valeurs.Lecture etat(Posee x, int v) {
        int y = x.reglage.getInt("y"); String mot = x.reglage.getString("mot"); return switch (genre(x.pose.id())) {
            case MOLETTE, CURSEUR -> new Valeurs.Lecture(v, v, null); case TRACKPAD -> new Valeurs.Lecture(v, v, t -> point(t, v, y)); case CLAVIER -> new Valeurs.Lecture(v, 100.0 * v / MOT, t -> Valeurs.ecrit(t, mot)); case TOUCHE -> { String s = nom(lettre(x)); yield new Valeurs.Lecture(v, 100.0 * v, t -> Valeurs.ecrit(t, s)); }
            case JOYSTICK -> new Valeurs.Lecture(v, 20.0 * v, t -> fleche(t, v)); case COMPTEUR -> new Valeurs.Lecture(v, (double) v, null); case FRAPPE -> new Valeurs.Lecture(v, 100.0 * v / 9, t -> neuf(t, v > 0 ? v : y)); default -> new Valeurs.Lecture(v, 100.0 * v, t -> plein(t, v > 0)); };
    }
    private static byte[] plein(int t, boolean oui) { byte[] d = new byte[t * t]; int m = t / 4; for (int y = m; y < t - m; y++) for (int x = m; x < t - m; x++) if (oui || y == m || y == t - m - 1 || x == m || x == t - m - 1) d[y * t + x] = (byte) (t == Dessin.COULEURS ? oui ? 0x0C : 0x15 : 0x30); return d; }
    /** Trois rangs de trois, la case tapée allumée. */
    private static byte[] neuf(int t, int v) { byte[] d = new byte[t * t]; int c = t / 4, m = (t - 3 * c) / 2; for (int k = 0; k < 9; k++) for (int y = 0; y < c - (t > 8 ? 1 : 0); y++) for (int x = 0; x < c - (t > 8 ? 1 : 0); x++) if (k + 1 == v || x == 0 && y == 0) d[(m + k / 3 * c + y) * t + m + k % 3 * c + x] = (byte) (t == Dessin.COULEURS ? k + 1 == v ? 0x38 : 0x15 : k + 1 == v ? 0x30 : 0x10); return d; }
    private static byte[] point(int t, int u, int v) { byte[] d = new byte[t * t]; int x = Math.min(t - 1, u * t / 100), y = t - 1 - Math.min(t - 1, v * t / 100); for (int i = 0; i < t; i++) if (t == Dessin.COULEURS) d[y * t + i] = d[i * t + x] = 0x01; d[y * t + x] = (byte) (t == Dessin.COULEURS ? 0x3F : 0x30); return d; }
    private static byte[] fleche(int t, int k) {
        byte[] d = new byte[t * t]; byte c = (byte) (t == Dessin.COULEURS ? 0x38 : 0x30); int m = t / 2; if (k == 0 || k == 5) { int r = t / 8 * (k == 0 ? 1 : 2); for (int y = m - r; y < m + r; y++) for (int x = m - r; x < m + r; x++) d[y * t + x] = c; return d; }
        for (int y = 0; y < t; y++) for (int x = 0; x < t; x++) { int a = k == 1 ? y : k == 3 ? t - 1 - y : k == 4 ? x : t - 1 - x, b = k % 2 == 1 ? x : y, h = Math.min(a, m) - t / 8; if (h >= 0 && (a < m ? b >= m - 1 - h && b <= m + h : a < t - t / 8 && Math.abs(2 * b - t + 1) <= t / 4)) d[y * t + x] = c; } return d;
    }
    /** Sous le viseur. */
    static String texte(Posee x) { int v = x.reglage.getInt(Valeurs.VAL); return switch (genre(x.pose.id())) { case MOLETTE, CURSEUR, TRACKPAD -> v + " %"; case TOUCHE -> nom(lettre(x)); case CLAVIER -> x.reglage.getString("mot"); case COMPTEUR -> "" + v; case BUZZER -> Paroles.NOMS.get(Math.floorMod(x.reglage.getInt("dit"), Paroles.NOMS.size())); case MACRO -> { int n = 0; for (int k : x.reglage.getIntArray("suite")) if ((k & 255) != LACHEE) n++; yield x.reglage.getBoolean("apprend") ? "apprend · " + n : n == 0 ? "rien appris" : n + (n > 1 ? " touches" : " touche"); } case TACTILE -> v > 0 ? "allumé" : "éteint"; case FRAPPE -> v == 0 ? "" : "case " + v; case TSOIN -> { int n = x.reglage.getIntArray("suite").length; yield x.reglage.getBoolean("apprend") ? "enregistre · " + n : x.reglage.getBoolean("joue") ? "rejoue · " + n : n == 0 ? "rien d'enregistré" : "arrêté · " + n; } case EMPREINTE -> { int n = x.reglage.getList("doigts", Tag.TAG_INT_ARRAY).size(); yield n == 0 ? "pose ton doigt" : n + (n > 1 ? " doigts" : " doigt"); } default -> ""; }; }
    /** La machine a changé : ce qui vient de s'y clipser doit suivre aussi. */
    static void redire(CadreBE b, Posee x) { redit = true; try { redire2(b, x); } finally { redit = false; } }
    private static void redire2(CadreBE b, Posee x) { Genre g = genre(x.pose.id()); int v = x.reglage.getInt(Valeurs.VAL); boolean la = x.reglage.contains(Valeurs.VAL); x.reglage.remove(Valeurs.VAL); Valeurs.dire(b, x, etat(x, v)); if (g.dose() && la) { Valeurs.forcer(b, x, v); Valeurs.tenir(b, x, v > 0); } else if (g == Genre.TACTILE && la) Valeurs.tenir(b, x, v > 0); }
    private Commandes() {}
}
