package nexus;

import com.google.gson.JsonObject;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.*;
import net.minecraft.sounds.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Une machine qui roule ou qui marche : des roues ou des pattes (`"machine": {"appui": {…}}`) clipsées à n'importe quoi, dans un seul bloc.
 * Ce n'est pas une entité : le bloc saute au suivant en un seul tour, avec tout ce qu'il contient, et le jeu du joueur dessine le trajet (client/Robots).
 * Ses pièces sont donc toujours dans un bloc et un seul : rien à perdre, rien à copier. Capteurs, programmes, radio et foreuses marchent sans le savoir.
 * Il n'a aucun comportement à lui : un ordre du programme, d'une manette, ou « tout droit » au signal ; s'il porte un capteur de distance qui regarde devant, il contourne.
 */
final class Robot {
    /** Ce qui le porte ou le pousse : "roue" (motrice), "folle", "patte" ou "chenille" au sol ; "coussin" au sol et sur l'eau ; "helice" dans l'air ; "gaz" ou "ion" dans le vide, "coupleur" pour y tourner. Et ce qu'il prend. */
    record Appui(String type, int watts) {
        static Appui lire(JsonObject o) { String t = Univers.texte(o, "type", ""); int w = o.has("watts") ? o.get("watts").getAsInt() : 0; if (!Set.of("roue", "folle", "patte", "chenille", "coussin", "helice", "gaz", "ion", "coupleur").contains(t) || w < 0 || w > 1000) throw new IllegalStateException("appui : type = roue, folle, patte, chenille, coussin, helice, gaz, ion ou coupleur ; watts de 0 à 1000"); return new Appui(t, w); }
        boolean moteur() { return !type.equals("folle"); } /** Un propulseur : il pousse à l'opposé de sa tuyère. */ boolean vole() { return type.equals("gaz") || type.equals("ion"); }
    }
    static Appui appui(Posee p) { return Univers.role(p.pose.id()) instanceof Machines.Role r ? r.nature().appui() : null; }
    private static boolean mene(Posee p) { Appui a = appui(p); return a != null && !a.type.equals("coupleur"); }
    static boolean est(CadreBE b) { for (Posee p : b.poses()) if (mene(p)) return true; return false; }

    /** Tours par bloc : une roue, une patte. Au plus tant d'ordres en file ; une manette se tait au bout de. */
    static final int ROUE = 8, PATTE = 12, FILE = 16, TIENT = 30, /** Il attend sa foreuse, au plus. */ CREUSE = 400; private static final String CLE = "rb"; private static final Direction[] COTES = Direction.values();
    /** Un robot chargé. Ses ordres sont aussi écrits dans sa première roue (`rb`) : il les finit après un redémarrage. */
    static final class R {
        ServerLevel l; BlockPos pos; /** Ses ordres : (0, blocs) ou (1, quarts), à la suite. */ int[] file = {}; /** Tout droit, sans fin. */ boolean seul;
        /** La manette : avance ou recule, tourne, jusqu'à quand ; un petit coup fait quand même un pas. */ int marche, tourne; long main; boolean pas; long prochain, attend, recu, bloque; boolean finit; double du; String mot = ""; /** Où regardait qui l'a mis en marche. */ Direction vers;
        /** Dans le vide : vers où il file, et en combien de tours par bloc. Rien ne le freine tout seul. */ Direction elan; int vite, monte;
        R(ServerLevel l, BlockPos p) { this.l = l; pos = p.immutable(); }
        boolean ordre() { return file.length > 0 || seul; }
    }
    private static final Map<ServerLevel, Map<BlockPos, R>> TOUS = new WeakHashMap<>(); /** Qui conduit quel robot, et d'aussi loin que. */ private record Pilote(R r, int loin) {} private static final Map<UUID, Pilote> PILOTES = new HashMap<>();
    static void vider() { TOUS.clear(); PILOTES.clear(); }
    static R de(CadreBE b) { return b.getLevel() instanceof ServerLevel l ? TOUS.getOrDefault(l, Map.of()).get(b.getBlockPos()) : null; }

    // --- le suivre ------------------------------------------------------------------------------------------------------------------------------
    /** Ce bloc a changé, ou revient en mémoire. */
    static void entrer(ServerLevel l, CadreBE b) {
        var m = TOUS.get(l); if (!est(b) || Miroir.cache(Acces.nom(l))) { if (m != null) m.remove(b.getBlockPos()); return; } if (m == null) TOUS.put(l, m = new HashMap<>()); if (m.containsKey(b.getBlockPos())) return;
        R r = new R(l, b.getBlockPos()); CompoundTag t = tete(b).reglage.getCompound(CLE); int[] f = t.getIntArray("f"); if (f.length % 2 == 0 && f.length <= 2 * FILE) r.file = f; r.seul = t.getBoolean("s"); r.prochain = l.getGameTime() + 5; m.put(r.pos, r);
    }
    private static Posee tete(CadreBE b) { for (Posee p : b.poses()) if (mene(p)) return p; return null; }
    private static void ecrire(CadreBE b, R r) { CompoundTag t = tete(b).reglage.getCompound(CLE); if (r.file.length > 0) t.putIntArray("f", r.file); else t.remove("f"); if (r.seul) t.putBoolean("s", true); else t.remove("s"); garder(b, t); }
    private static void garder(CadreBE b, CompoundTag t) { var g = tete(b).reglage; if (t.isEmpty()) g.remove(CLE); else g.put(CLE, t); b.setChanged(); }
    static void tour(ServerLevel l) {
        var m = TOUS.get(l); if (m == null || m.isEmpty()) return; long t = l.getGameTime();
        for (R r : List.copyOf(m.values())) { if (r.prochain > t) continue; /* un terrain qui s'endort un instant ne recharge pas toujours ses blocs : il reste suivi */ if (!l.isLoaded(r.pos)) { r.prochain = t + 20; continue; } if (!(l.getBlockEntity(r.pos) instanceof CadreBE b) || !est(b)) { m.remove(r.pos); continue; } r.prochain = t + 10; avancer(r, b, t); }
        if (t % 10 == 0) for (var i = PILOTES.entrySet().iterator(); i.hasNext(); ) { var e = i.next(); R r = e.getValue().r; if (r.l != l) continue; if (!(l.getServer().getPlayerList().getPlayer(e.getKey()) instanceof ServerPlayer j) || !pilote(j, r, e.getValue().loin)) i.remove(); else PacketDistributor.sendToPlayer(j, vue(r, false)); }
    }

    // --- les ordres ------------------------------------------------------------------------------------------------------------------------------
    /** Un bloc de programme : à la suite des autres. 0 bloc : il s'arrête là. */
    static void ordre(CadreBE b, Posee de, int quoi, int n) {
        R r = proche(b.relies(de)); if (r == null) return; if (quoi == 0 && n == 0) { arreter(b, r); return; } if (r.file.length >= 2 * FILE) return; if (quoi == 1 && n == 0) n = r.l.random.nextBoolean() ? 1 : -1;
        boolean dort = !r.ordre() && !r.finit; r.seul = false; r.file = Arrays.copyOf(r.file, r.file.length + 2); r.file[r.file.length - 2] = quoi; r.file[r.file.length - 1] = n; ecrire(robot(r), r); if (dort) r.prochain = Math.max(r.attend, r.l.getGameTime());
    }
    private static CadreBE robot(R r) { return (CadreBE) r.l.getBlockEntity(r.pos); }
    private static R proche(List<CadreBE.Noeud> l) { for (var n : l) if (appui(n.p()) != null) return de(n.be()); return null; }
    private static void arreter(CadreBE b, R r) { r.file = new int[0]; r.seul = false; r.marche = r.tourne = r.monte = 0; r.pas = false; r.main = 0; ecrire(b, r); }
    /** Ce que mesure un capteur qui regarde devant n'est pas un ordre de départ. */ static boolean sourd;
    /** Un signal dans ses pièces : il part tout droit, ou s'arrête. S'il a un programme qui le conduit, c'est lui qui décide. */
    static void signal(List<CadreBE.Noeud> l, Boolean marche) {
        R r = sourd ? null : proche(l); if (r == null) return; long t = r.l.getGameTime(); if (r.main > t - 10) return; for (var n : l) if (Programme.conduit(n.p().pose.id())) return; if (marche == null) { if (r.recu > t) return; r.recu = t + 5; }
        boolean va = marche == null ? !r.ordre() : marche; if (va == r.ordre()) return; CadreBE b = robot(r); if (va) { r.seul = true; r.prochain = Math.max(r.attend, t); ecrire(b, r); } else arreter(b, r);
    }
    /** Une manette le tient : elle passe avant tout le reste, et efface ce qu'il faisait. */
    static void manette(R r, int marche, int tourne, int tient) { manette(r, marche, tourne, 0, tient); }
    static void manette(R r, int marche, int tourne, int monte, int tient) {
        long t = r.l.getGameTime(); if (marche != 0 || tourne != 0 || monte != 0) { if (r.ordre() && r.l.getBlockEntity(r.pos) instanceof CadreBE b) arreter(b, r); if (marche != r.marche || tourne != r.tourne || monte != r.monte) r.pas = true; r.monte = monte; r.marche = marche; r.tourne = tourne; r.main = t + tient; r.prochain = Math.min(r.prochain, Math.max(r.attend, t)); } else { if (!r.pas) r.marche = r.tourne = r.monte = 0; r.main = Math.min(r.main, t); }
    }
    /** Ceux qu'un joystick commande : tout près, ou par radio. */
    static void piloter(ServerLevel l, Vec3 o, boolean radio, int marche, int tourne) {
        for (R r : List.copyOf(TOUS.getOrDefault(l, Map.of()).values())) { double d = Vec3.atCenterOf(r.pos).distanceToSqr(o); if (d <= Commandes.PRES * Commandes.PRES || radio && d <= Radio.PORTEE * Radio.PORTEE && l.getBlockEntity(r.pos) instanceof CadreBE b && b.a("bion_radio")) manette(r, marche, tourne, 1200); }
    }

    // --- l'écran --------------------------------------------------------------------------------------------------------------------------------------
    private static boolean pilote(ServerPlayer j, R r, int loin) { return j.level() == r.l && j.mayBuild() && !j.isSpectator() && j.distanceToSqr(Vec3.atCenterOf(r.pos)) < loin * loin; }
    static final int VUE = 32;
    static void ouvrir(ServerPlayer j, CadreBE b, int loin) { R r = de(b); if (r == null || !pilote(j, r, loin) || !r.l.mayInteract(j, r.pos)) return; PILOTES.put(j.getUUID(), new Pilote(r, loin)); r.vers = j.getDirection(); PacketDistributor.sendToPlayer(j, vue(r, true)); }
    static void geste(ServerPlayer j, Reseau.RobotOrdre g) { Pilote q = PILOTES.get(j.getUUID()); if (q == null) return; R r = q.r; if (g.fin() || !pilote(j, r, q.loin)) { manette(r, 0, 0, 0); PILOTES.remove(j.getUUID()); return; } if (r.l.getBlockEntity(r.pos) instanceof CadreBE b && (g.marche() != 0 || g.tourne() != 0 || g.monte() != 0 || g.outils())) { r.vers = j.getDirection(); if (Serrure.garde(j, b, tete(b))) return; if (g.outils()) { boolean un = outils(b) == 1; sourd = true; try { Automate.commander(b.relies(tete(b)), un); } finally { sourd = false; } PacketDistributor.sendToPlayer(j, vue(r, false)); return; } } manette(r, Integer.signum(g.marche()), Integer.signum(g.tourne()), Integer.signum(g.monte()), TIENT); }
    /** Ses outils (bras, foreuse…) : 0 il n'en a pas, 1 arrêtés, 2 en marche. */
    private static int outils(CadreBE b) { int n = 0; for (Posee p : b.poses()) if (Univers.role(p.pose.id()) instanceof Machines.Role q && q.commandee() && !q.nature().geste().equals("roue")) n = Math.max(n, Automate.arretee(p) ? 1 : 2); return n; }
    /** La manette en main : accroupi sur un robot, elle l'apprend ; d'un clic, elle le conduit, de plus loin s'il a un bion radio. */
    static void manette(ServerPlayer j, net.minecraft.world.item.ItemStack s) {
        CompoundTag t = Paquet.de(s).copyTag(); if (j.isShiftKeyDown()) { CadreBE b = Serrure.viser(j, 5) instanceof Serrure.Vise v && est(v.be()) && v.be().relies(v.p()).stream().anyMatch(n -> appui(n.p()) != null) ? v.be() : null; if (b == null || !b.getLevel().mayInteract(j, b.getBlockPos())) { Serrure.dire(j, "Vise un robot"); return; }
            CompoundTag k = tete(b).reglage.getCompound(CLE); if (!k.contains("id")) { k.putLong("id", j.getRandom().nextLong()); garder(b, k); } t.putLong("robot", k.getLong("id")); Serrure.garder(s, t); Serrure.dire(j, "Robot appris"); return; }
        if (!t.contains("robot")) { Serrure.dire(j, "Accroupis-toi et vise un robot"); return; } for (R r : TOUS.getOrDefault(j.serverLevel(), Map.of()).values()) if (r.l.getBlockEntity(r.pos) instanceof CadreBE b && est(b) && tete(b).reglage.getCompound(CLE).getLong("id") == t.getLong("robot")) { int n = portee(b); if (pilote(j, r, n)) { ouvrir(j, b, n); return; } }
        Serrure.dire(j, "Trop loin : un bion radio sur lui porte à " + Radio.PORTEE + " blocs");
    }
    /** Une antenne déployée porte deux fois plus loin qu'un bion radio ; repliée, elle ne sert à rien. */ static final int ANTENNE = 256;
    private static int portee(CadreBE b) { for (Posee p : b.poses()) if (p.on && Univers.role(p.pose.id()) instanceof Machines.Role q && q.nature().deplie().equals("tiges")) return ANTENNE; return b.a("bion_radio") ? Radio.PORTEE : VUE; }
    private static Reseau.RobotVu vue(R r, boolean ouvre) { double e = 0, p = 0; if (r.l.getBlockEntity(r.pos) instanceof CadreBE b) { String non = examiner(r, b, null).non; if (!non.isEmpty() || !r.ordre() && r.elan == null && r.main < r.l.getGameTime()) r.mot = non; for (Posee x : b.poses()) if (reserve(x) > 0) { e += joules(r.l, b, x); p += reserve(x); } } return new Reseau.RobotVu(ouvre, r.mot, p == 0 ? -1 : (int) Math.ceil(100 * Math.max(0, e - r.du) / p), r.l.getBlockEntity(r.pos) instanceof CadreBE b ? outils(b) : 0, !(r.l.getBlockEntity(r.pos) instanceof CadreBE c) ? -1 : Espace.est(r.l) ? plein(c) : helices(c) >= HELICES ? DRONE : -1); }

    // --- ce qu'il est -----------------------------------------------------------------------------------------------------------------------------------
    /** non : pourquoi il ne peut pas bouger, ou "". droit : il peut avancer, pas seulement tourner. */
    record Forme(String non, Direction avant, boolean pattes, int watts, /** Il flotte : ni sol ni roues. */ boolean vole, /** Sur un coussin d'air : l'eau le porte aussi. */ boolean eau) { Forme(String non, Direction avant, boolean pattes, int watts, boolean vole) { this(non, avant, pattes, watts, vole, false); } static Forme non(String s) { return new Forme(s, null, false, 0, false); } int duree() { return pattes ? PATTE : ROUE; } }
    static Forme examiner(R r, CadreBE b, Direction vers) {
        ServerLevel l = r.l; if (Amarrage.tenu(b)) return Forme.non("Amarré"); Set<Posee> tout = Collections.newSetFromMap(new IdentityHashMap<>()); for (var n : b.relies(tete(b))) { if (n.be() != b) return Forme.non("Il est accroché à ce qui l'entoure"); tout.add(n.p()); }
        for (Posee c : List.copyOf(tout)) tout.addAll(Montage.portees(b.poses(), c)); if (tout.size() < b.poses().size()) return Forme.non(b.poses().stream().filter(p -> !tout.contains(p)).findFirst().get().pose.bion().nom() + " ne tient pas à lui"); Courant k = Courant.de(l); boolean reserve = false; int bas = Pose.N;
        for (Posee p : b.poses()) {
            bas = Math.min(bas, p.pose.min(Direction.Axis.Y)); if (Etabli.prototype(p.pose.id()) || p.reglage.contains("imp") || p.reglage.contains("bra")) return Forme.non("Il fabrique quelque chose"); var n = k.noeud(Borne.de(b.getBlockPos(), p.pose)); if (n != null && !n.cables.isEmpty()) return Forme.non("Un câble le retient");
            if (!(Univers.role(p.pose.id()) instanceof Machines.Role q)) continue; if (q.interrupteur() && p.reglage.getBoolean("ouvert")) return Forme.non("Son interrupteur est ouvert"); if (q.sceau() || q.portail() || q.comptoir() || q.bout() != null || q.tapis() != null || q.relais() || q.etabli() != null) return Forme.non(p.pose.bion().nom() + " ne voyage pas"); reserve |= reserve(p) > 0;
        }
        boolean tuyere = b.poses().stream().anyMatch(p -> appui(p) instanceof Appui a && a.vole()); if (tuyere && Espace.est(l)) return !reserve ? Forme.non("Il lui faut une batterie") : energie(l, b) - r.du <= 0 ? Forme.non("Sa batterie est vide") : new Forme("", nez(r, b, vers), false, 0, true);
        int air = helices(b); if (air > 0 && (air >= HELICES || !porte(b, bas))) return Espace.est(l) ? Forme.non("Pas d'air ici pour ses hélices") : air < HELICES ? Forme.non("Il lui faut quatre hélices") : !b.a("bion_gyro") ? Forme.non("Sans bion gyro, il se retourne") : !reserve ? Forme.non("Il lui faut une batterie") : energie(l, b) - r.du <= 0 ? Forme.non("Sa batterie est vide") : new Forme("", libre(r, b, vers), false, watts(b, "helice"), true);
        if (b.poses().stream().anyMatch(p -> coussin(p) && p.pose.min(Direction.Axis.Y) == bas(b))) return !reserve ? Forme.non("Il lui faut une batterie") : energie(l, b) - r.du <= 0 ? Forme.non("Sa batterie est vide") : new Forme("", libre(r, b, vers), false, watts(b, "coussin"), false, true);
        List<Posee> roues = new ArrayList<>(), pattes = new ArrayList<>(); boolean folle = false; int w = 0; for (Posee p : b.poses()) { Appui a = appui(p); if (a == null || a.vole() || a.type.equals("coupleur") || p.pose.min(Direction.Axis.Y) != bas) continue; if (!a.moteur()) { folle |= Rot.tourner(p.pose.rot(), Direction.UP) == Direction.UP; continue; } (a.type.equals("patte") ? pattes : roues).add(p); }
        boolean marche = roues.isEmpty() && !pattes.isEmpty(), chenilles = !roues.isEmpty() && roues.stream().allMatch(p -> appui(p).type.equals("chenille")); List<Posee> m = marche ? pattes : roues; if (m.isEmpty()) return Forme.non(tuyere ? "Trop lourd ici : ses propulseurs ne poussent que dans l'espace" : "Aucune roue motrice ne touche le sol"); int[] n = new int[6]; for (Posee p : m) { n[p.pose.dir().ordinal()]++; w += appui(p).watts; }
        int x = n[Direction.EAST.ordinal()] + n[Direction.WEST.ordinal()], z = n[Direction.NORTH.ordinal()] + n[Direction.SOUTH.ordinal()]; if (x + z < m.size()) return Forme.non(marche ? "Une patte est couchée" : "Une roue est couchée"); if (!marche && x > 0 && z > 0) return Forme.non("Ses roues ne sont pas dans le même sens");
        Direction droite = x >= z ? Direction.EAST : Direction.SOUTH, gauche = droite.getOpposite(); if (marche ? m.size() < 4 || n[droite.ordinal()] < 2 || n[gauche.ordinal()] < 2 : n[droite.ordinal()] < 1 || n[gauche.ordinal()] < 1) return Forme.non(marche ? "Il lui faut deux pattes de chaque côté" : "Il lui faut une roue de chaque côté");
        Direction.Axis sens = droite.getClockWise().getAxis(); if (!marche && !chenilles && !folle && !b.a("bion_gyro") && roues.stream().mapToInt(p -> p.pose.min(sens)).distinct().count() < 2) return Forme.non("Il bascule : une roue folle, ou un bion gyro");
        if (!reserve) return Forme.non("Il lui faut une batterie"); if (energie(l, b) - r.du <= 0) return Forme.non("Sa batterie est vide");
        CompoundTag t = tete(b).reglage.getCompound(CLE); Direction a = t.contains("av") ? Direction.from2DDataValue(t.getByte("av")) : null; if (a == null || a.getAxis() != sens) { a = devant(b, sens); if (a == null) a = vers != null && vers.getAxis() == sens ? vers : r.vers != null && r.vers.getAxis() == sens ? r.vers : Direction.fromAxisAndDirection(sens, Direction.AxisDirection.NEGATIVE); }
        return new Forme("", a, marche || chenilles, w, false);
    }
    private static int bas(CadreBE b) { int n = Pose.N; for (Posee p : b.poses()) n = Math.min(n, p.pose.min(Direction.Axis.Y)); return n; }
    private static boolean droite(Posee p) { return Rot.tourner(p.pose.rot(), Direction.UP) == Direction.UP; }
    private static boolean coussin(Posee p) { return appui(p) instanceof Appui a && a.type.equals("coussin") && droite(p); }
    /** Celles qui soufflent vers le bas. */ private static int helices(CadreBE b) { int n = 0; for (Posee p : b.poses()) if (appui(p) instanceof Appui a && a.type.equals("helice") && droite(p)) n++; return n; }
    /** Autre chose que des hélices le porte au sol. */ private static boolean porte(CadreBE b, int bas) { return b.poses().stream().anyMatch(p -> p.pose.min(Direction.Axis.Y) == bas && appui(p) instanceof Appui a && Set.of("roue", "patte", "chenille", "coussin").contains(a.type)); }
    private static int watts(CadreBE b, String type) { int w = 0; for (Posee p : b.poses()) if (appui(p) instanceof Appui a && a.type.equals(type)) w += a.watts; return w; }
    /** Rien ne dit son sens de marche : là où il regarde, sinon là où regardait qui l'a mis en marche. */
    private static Direction libre(R r, CadreBE b, Direction vers) { CompoundTag t = tete(b).reglage.getCompound(CLE); if (t.contains("av")) return Direction.from2DDataValue(t.getByte("av")); for (var a : List.of(Direction.Axis.Z, Direction.Axis.X)) if (devant(b, a) instanceof Direction d) return d; return vers != null && vers.getAxis().isHorizontal() ? vers : r.vers != null && r.vers.getAxis().isHorizontal() ? r.vers : Direction.NORTH; }
    /** Dans le vide, son devant : son port d'amarrage, sinon l'opposé de sa plus grosse tuyère. */
    private static Direction nez(R r, CadreBE b, Direction vers) {
        CompoundTag t = tete(b).reglage.getCompound(CLE); if (t.contains("av")) return Direction.from2DDataValue(t.getByte("av")); for (Posee p : b.poses()) if (Amarrage.port(p.pose) && p.pose.dir().getAxis().isHorizontal()) return p.pose.dir();
        Direction d = null; for (Posee p : b.poses()) if (appui(p) instanceof Appui a && a.vole() && p.pose.dir().getAxis().isHorizontal() && (d == null || a.type.equals("ion"))) d = p.pose.dir().getOpposite(); return d != null ? d : vers != null && vers.getAxis().isHorizontal() ? vers : Direction.NORTH;
    }
    /** Son devant : là où regardent son premier capteur, sa pince, sa foreuse, son écran. null : rien ne le dit. */
    private static Direction devant(CadreBE b, Direction.Axis sens) { for (Posee p : b.poses()) { var q = Univers.role(p.pose.id()); if (p.pose.dir().getAxis() == sens && (Valeurs.capteur(p.pose.id()) instanceof Capteurs.Regle g && g.genre() != Capteurs.Genre.ETOILES || q != null && q.seule())) return p.pose.dir(); } for (Posee p : b.poses()) if (p.pose.dir().getAxis() == sens && p.pose.bion().leds() > 0) return p.pose.dir(); return null; }
    /** Un capteur de distance qui regarde par là : il voit ce qui l'arrête, et le vide. */
    private static boolean voit(CadreBE b, Direction d) { for (Posee p : b.poses()) if (Valeurs.capteur(p.pose.id()) instanceof Capteurs.Regle g && (loin(g) && (p.pose.dir() == d || g.genre() == Capteurs.Genre.LIDAR))) return true; return false; }
    static boolean loin(Capteurs.Regle g) { return g.genre() == Capteurs.Genre.DISTANCE || g.genre() == Capteurs.Genre.ULTRASONS || g.genre() == Capteurs.Genre.LIDAR; }

    // --- son courant ----------------------------------------------------------------------------------------------------------------------------------------
    private static int reserve(Posee p) { return Univers.role(p.pose.id()) instanceof Machines.Role r && r.reserve() != null ? r.reserve()[0] : 0; }
    private static int garde(Posee p) { return p.pose.id().equals("face_batterie") && !p.reglage.contains("J") ? reserve(p) : Math.min(reserve(p), Machines.joules(p.reglage)); }
    private static double joules(ServerLevel l, CadreBE b, Posee p) { Courant c = Courant.de(l); var n = c.noeud(Borne.de(b.getBlockPos(), p.pose)); if (n == null) return garde(p); c.aJour(l); return Courant.maintenant(n, l.getGameTime()); }
    static double energie(ServerLevel l, CadreBE b) { double e = 0; for (Posee p : b.poses()) if (reserve(p) > 0) e += joules(l, b, p); return e; }
    /** Ce qu'il a pris depuis la dernière fois ; ses batteries sont sorties du réseau, leur énergie est sur elles. */
    private static void payer(CadreBE b, R r) { int d = (int) r.du; if (d < 1) return; r.du -= d; for (Posee p : b.poses()) { if (reserve(p) == 0 || d < 1) continue; int j = garde(p), k = Math.min(j, d); d -= k; if (j - k > 0 || p.pose.id().equals("face_batterie")) p.reglage.putInt("J", j - k); else p.reglage.remove("J"); } }
    /** À l'arrêt contre une machine sous tension, ou posé dessus : ses batteries se remplissent, sans câble. */
    private static void charger(R r, CadreBE b, long t) {
        ServerLevel l = r.l; Courant c = Courant.de(l); double veut = 0; List<Courant.Noeud> mes = new ArrayList<>(); for (Posee p : b.poses()) if (reserve(p) > 0 && c.noeud(Borne.de(b.getBlockPos(), p.pose)) instanceof Courant.Noeud n) { mes.add(n); } if (mes.isEmpty()) return; c.aJour(l); for (var n : mes) veut += Math.min(n.reprend / 2., n.reserve() - Courant.maintenant(n, t)); if (veut < 1) return; double pris = 0;
        for (Direction d : COTES) { BlockPos q = r.pos.relative(d); if (d == Direction.UP || !l.isLoaded(q) || l.getBlockEntity(q) instanceof CadreBE o && est(o)) continue;
            for (Courant.Circuit k : Machines.circuits(l, q)) { double w = Math.min((k.capacite - k.demande) / 2, veut - pris); for (var n : List.copyOf(k.noeuds)) { if (w < 1e-6) break; if (n.isole || n.coupe || n.tient() || mes.contains(n) || n.genre != Courant.Genre.BATTERIE && n.genre != Courant.Genre.GENERATEUR) continue; double x = Math.min(Math.min(w, n.produit / 2.), Courant.maintenant(n, t)); if (x <= 0) continue; c.remplir(l, n, -x); w -= x; pris += x; } } }
        for (var n : mes) { double x = Math.min(pris, Math.min(n.reprend / 2., n.reserve() - Courant.maintenant(n, t))); if (x <= 0) continue; c.remplir(l, n, x); pris -= x; }
    }

    // --- bouger -----------------------------------------------------------------------------------------------------------------------------------------------
    private static void avancer(R r, CadreBE b, long t) {
        if (r.finit) { r.finit = false; if (!r.ordre()) { evenement(b, Programme.Sorte.ARRIVE); r.prochain = t + 1; return; } }
        boolean main = r.main > t || r.pas; if (!main) r.marche = r.tourne = r.monte = 0; if (!main && !r.ordre() && r.elan == null) { if (!enVol(r, b) || !descendre(r, b, t)) repos(r, b, t); return; }
        if ((main || r.ordre()) && Amarrage.lacher(b)) { r.prochain = t + 2; return; }
        if (Bras.occupe(r.l, b)) { r.prochain = t + 2; return; } Forme f = examiner(r, b, null); r.mot = f.non; if (!f.non.isEmpty()) { r.pas = false; r.elan = null; if (!enVol(r, b) || !descendre(r, b, t)) charger(r, b, t); return; } CompoundTag k = tete(b).reglage.getCompound(CLE); if (!k.contains("av") || k.getByte("av") != f.avant.get2DDataValue()) { k.putByte("av", (byte) f.avant.get2DDataValue()); garder(b, k); }
        if (f.vole) { if (Espace.est(r.l)) voler(r, b, f, main, t); else planer(r, b, f, main, t); return; } r.elan = null; int quoi = main ? r.tourne != 0 ? 1 : 0 : r.seul ? 0 : r.file[0], n = main ? r.tourne != 0 ? r.tourne : r.marche : r.seul ? 1 : r.file[1]; r.pas = false;
        if (quoi == 1) { if (tourner(r, b, f, Integer.signum(n), t)) { if (!main) fait(r); } else bloque(r, b, f, main, "Il n'a pas la place de tourner", t); return; }
        Direction d = n < 0 ? f.avant.getOpposite() : f.avant; Pas p = pas(r, b, d, f); if (p.non.isEmpty()) { if (sauter(r, b, p.l, p.pos, 0, d, p.monte, f, f.duree() + (p.monte == 0 ? 0 : 6), t)) { r.bloque = 0; if (!main) fait(r); } return; }
        if (p.attend) { r.mot = p.non; return; } bloque(r, b, f, main, p.non, t);
    }
    /** Un pas de fait : l'ordre en a un de moins. */
    private static void fait(R r) { if (r.seul) return; int n = r.file[1] - Integer.signum(r.file[1]); if (n == 0) r.file = Arrays.copyOfRange(r.file, 2, r.file.length); else r.file[1] = n; if (r.file.length == 0) r.finit = true; ecrire(robot(r), r); }
    private static void bloque(R r, CadreBE b, Forme f, boolean main, String non, long t) {
        r.mot = non; if (main) { r.prochain = t + 4; return; } if (r.bloque == 0) r.bloque = t;
        // sa foreuse ouvre le passage : il attend
        if (t - r.bloque < CREUSE) for (Posee p : b.poses()) if (p.pose.dir() == f.avant && Univers.role(p.pose.id()) instanceof Machines.Role q && q.foreuse() != null && p.reglage.getInt("fore") == Automate.MINE) { r.prochain = t + 4; return; }
        r.bloque = 0; if (r.seul && voit(b, f.avant)) { int s = pas(r, b, f.avant.getClockWise(), f).non.isEmpty() ? 1 : pas(r, b, f.avant.getCounterClockWise(), f).non.isEmpty() ? -1 : 1; if (tourner(r, b, f, s, t)) return; }
        r.file = new int[0]; r.seul = false; ecrire(b, r); evenement(b, Programme.Sorte.BLOQUE);
    }
    private static void evenement(CadreBE b, Programme.Sorte s) { for (Posee p : List.copyOf(b.poses())) Programme.evenement(b, p, s, 0); }
    private static boolean tourner(R r, CadreBE b, Forme f, int s, long t) { return sauter(r, b, r.l, r.pos, s, f.avant, 0, f, f.duree(), t); }
    /** À l'arrêt : il se remplit, et se cale contre le port d'en face s'il y en a un. */
    private static void repos(R r, CadreBE b, long t) {
        boolean tenu = Amarrage.tenu(b); charger(r, b, t); if (!Espace.est(r.l) || tenu && Machines.circuits(r.l, r.pos).stream().anyMatch(c -> c.courant)) remplir(b, 3);
        if (!tenu && b.poses().stream().anyMatch(p -> Amarrage.port(p.pose))) { Forme f = examiner(r, b, null); if (f.non.isEmpty()) Amarrage.chercher(r, b, f, t); }
    }
    /** Tout se décale de tant de cases dans son bloc, en douceur. */
    static boolean caler(R r, CadreBE b, int[] k, long t) { CompoundTag c = tete(b).reglage.getCompound(CLE); Direction a = c.contains("av") ? Direction.from2DDataValue(c.getByte("av")) : nez(r, b, null); return sauter(r, b, r.l, r.pos, 0, a, 0, new Forme("", a, false, 0, true), 12, t, k); }

    // --- dans l'air -------------------------------------------------------------------------------------------------------------------------------------------
    /** Quatre au moins, comme un vrai drone ; un bloc en tant de tours. */ static final int HELICES = 4, VOL = 7, /** Pour l'écran : il vole, sans gaz. */ DRONE = 101;
    /** Rien sous lui : ni sol, ni eau, ni quelqu'un. */
    private static boolean enVol(R r, CadreBE b) { return helices(b) > 0 && !Espace.est(r.l) && vide(r, b, Direction.DOWN, true).non.isEmpty(); }
    /** Plus personne ne le conduit, ou plus de batterie : il se pose. Un écran ouvert sur lui le garde en l'air. false : quelque chose le retient. */
    private static boolean descendre(R r, CadreBE b, long t) {
        Forme f = examiner(r, b, null); if (f.non.isEmpty() && PILOTES.values().stream().anyMatch(q -> q.r == r)) { rester(r, b, f, t); return true; } for (var n : b.relies(tete(b))) if (n.be() != b) return false;
        for (Posee p : b.poses()) { var n = Courant.de(r.l).noeud(Borne.de(b.getBlockPos(), p.pose)); if (n != null && !n.cables.isEmpty()) return false; }
        boolean mort = !f.non.isEmpty(); Pas p = vide(r, b, Direction.DOWN, true); return p.non.isEmpty() && sauter(r, b, p.l, p.pos, 0, Direction.DOWN, -1, mort ? new Forme("", libre(r, b, null), false, 0, true) : f, mort ? 4 : VOL, t);
    }
    /** Sur place, il dépense autant qu'en avançant. */
    private static void rester(R r, CadreBE b, Forme f, long t) {
        r.prochain = t + 5; r.du += f.watts * 5 / 20.; if (r.du < 100) return; Courant c = Courant.de(r.l); c.aJour(r.l);
        for (Posee p : b.poses()) if (reserve(p) > 0 && c.noeud(Borne.de(b.getBlockPos(), p.pose)) instanceof Courant.Noeud n) { double x = Math.min(r.du, Courant.maintenant(n, t)); if (x > 0) { c.remplir(r.l, n, -x); r.du -= x; } }
    }
    /** Quatre hélices : il va où il veut, sans élan. Seul, il décolle d'abord, et passe par-dessus ce qui le gêne. */
    private static void planer(R r, CadreBE b, Forme f, boolean main, long t) {
        Direction d = null; int q = 0; if (main) { if (r.tourne != 0) q = r.tourne; else if (r.monte != 0) d = r.monte > 0 ? Direction.UP : Direction.DOWN; else if (r.marche != 0) d = r.marche > 0 ? f.avant : f.avant.getOpposite(); } else if (r.seul) d = f.avant; else if (r.file[0] == 1) q = Integer.signum(r.file[1]); else d = r.file[1] < 0 ? f.avant.getOpposite() : f.avant;
        r.pas = false; r.mot = ""; if (q != 0) { if (tourner(r, b, f, q, t) && !main) fait(r); return; } if (d == null) { rester(r, b, f, t); return; }
        Pas p = vide(r, b, d, true); if (p.attend) { r.mot = p.non; rester(r, b, f, t); return; }
        if (!main && (!p.non.isEmpty() || sol(r.l, r.pos))) { Pas h = vide(r, b, Direction.UP, true); if (h.non.isEmpty() && sauter(r, b, h.l, h.pos, 0, Direction.UP, 1, f, VOL, t)) return; }
        if (!p.non.isEmpty()) { refuser(r, b, main, p.non, t); return; } if (sauter(r, b, p.l, p.pos, 0, d, d.getStepY(), f, VOL, t) && !main) fait(r);
    }

    // --- dans le vide --------------------------------------------------------------------------------------------------------------------------------------------
    /** Bouffées d'un propulseur plein ; tours par bloc lancé au gaz, à l'ion, et au plus vite ; tours d'un quart de tour, à la roue ou au magnétocoupleur. */
    static final int GAZ = 60, LANCE = 8, LENT = 30, VITE = 4, ROUET = 10, COUPLE = 40; private static final String PRIS = "gz";
    static int gaz(Posee p) { return Math.max(0, GAZ - p.reglage.getInt(PRIS)); }
    private static void remplir(CadreBE b, int n) { boolean un = false; for (Posee p : b.poses()) if (p.reglage.contains(PRIS)) { int k = p.reglage.getInt(PRIS) - n; if (k > 0) p.reglage.putInt(PRIS, k); else p.reglage.remove(PRIS); un = true; } if (un) b.setChanged(); }
    /** Ce qui lui reste de gaz, sur 100 ; 100 aussi s'il n'en a pas besoin ; -1 : il ne vole pas. */
    private static int plein(CadreBE b) { int n = 0, k = 0; boolean vole = false; for (Posee p : b.poses()) if (appui(p) instanceof Appui a && a.vole()) { vole = true; if (a.type.equals("gaz")) { n += GAZ; k += gaz(p); } } return !vole ? -1 : n == 0 ? 100 : (100 * k + n - 1) / n; }
    private static Posee tuyere(CadreBE b, Direction pousse, boolean ion) { for (Posee p : b.poses()) if (appui(p) instanceof Appui a && a.vole() && a.type.equals("ion") == ion && p.pose.dir() == pousse.getOpposite() && (ion || gaz(p) > 0)) return p; return null; }
    /** Ce qui le pousse par là : le gaz d'abord, il est vif ; sinon l'ion. */
    private static Posee pousse(CadreBE b, Direction d) { Posee g = tuyere(b, d, false); return g != null ? g : tuyere(b, d, true); }
    private static final net.minecraft.core.particles.ParticleOptions SOUFFLE = grain(1, 1, 1), IONS = grain(.4f, .8f, 1); /** Des grains à la taille d'une tuyère de 32 mm. */ private static net.minecraft.core.particles.ParticleOptions grain(float r, float g, float b) { return new net.minecraft.core.particles.DustParticleOptions(new org.joml.Vector3f(r, g, b), .16f); }
    /** Une bouffée : du gaz en moins, ou du courant ; et elle se voit. */
    private static void jet(R r, CadreBE b, Posee p, int duree) {
        Appui a = appui(p); boolean ion = a.type.equals("ion"); if (!ion) { p.reglage.putInt(PRIS, GAZ - gaz(p) + 1); b.setChanged(); } r.du += a.watts * duree / 20.; Vec3 v = Vec3.atLowerCornerOf(p.pose.dir().getNormal()), m = p.pose.boite().getCenter().add(Vec3.atLowerCornerOf(r.pos)).add(v.scale(.04));
        for (int i = 0; i < (ion ? 4 : 7); i++) { double e = .1, x = v.x + (r.l.random.nextDouble() - .5) * e, y = v.y + (r.l.random.nextDouble() - .5) * e, z = v.z + (r.l.random.nextDouble() - .5) * e; r.l.sendParticles(ion ? IONS : SOUFFLE, m.x, m.y, m.z, 0, x, y, z, ion ? 6 : 10); }
        r.l.playSound(null, r.pos, ion ? SoundEvents.BEACON_AMBIENT : SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, ion ? .25f : .16f, ion ? 2 : 1.8f);
    }
    /** Il sait où il est, donc s'arrêter : son viseur voit les étoiles. */
    private static boolean situe(R r, CadreBE b) { for (Posee p : b.poses()) if (Valeurs.capteur(p.pose.id()) instanceof Capteurs.Regle g && g.genre() == Capteurs.Genre.ETOILES && Capteurs.etoiles(r.l, r.pos, p)) return true; return false; }
    private static int pivote(R r, CadreBE b) { int n = 0; for (Posee p : b.poses()) if (Univers.role(p.pose.id()) instanceof Machines.Role q) { if (q.nature().geste().equals("roue")) return ROUET; if (q.nature().appui() instanceof Appui a && a.type.equals("coupleur") && Espace.champ(r.l)) n = COUPLE; } return n; }
    /**
     * Une poussée le lance, et il file tout droit sans rien dépenser : il en faut une autre, à l'opposé, pour l'arrêter. Avec un viseur d'étoiles il freine seul dès qu'on lâche.
     * Vers le haut comme de côté, il faut une tuyère qui souffle à l'opposé.
     */
    private static void voler(R r, CadreBE b, Forme f, boolean main, long t) {
        Direction d = null; int q = 0; if (main) { if (r.tourne != 0) q = r.tourne; else if (r.monte != 0) d = r.monte > 0 ? Direction.UP : Direction.DOWN; else if (r.marche != 0) d = r.marche > 0 ? f.avant : f.avant.getOpposite(); } else if (r.seul) d = f.avant; else if (r.file.length > 0) { if (r.file[0] == 1) q = Integer.signum(r.file[1]); else d = r.file[1] < 0 ? f.avant.getOpposite() : f.avant; }
        r.pas = false; r.mot = "";
        if (q != 0 && (r.elan == null || !situe(r, b) || pousse(b, r.elan.getOpposite()) == null)) { int n = pivote(r, b); if (n == 0) refuser(r, b, main, "Rien ne le tourne : une roue de réaction", t); else if (sauter(r, b, r.l, r.pos, q, f.avant, 0, f, n, t)) { r.du += n / 20. * (n == ROUET ? 15 : 1); if (!main) fait(r); } else refuser(r, b, main, "Il n'a pas la place de tourner", t); return; }
        boolean veut = d != null;
        if (!veut) { d = r.elan; if (d == null) return; Posee s = situe(r, b) ? pousse(b, d.getOpposite()) : null; if (s != null) { jet(r, b, s, 4); r.elan = null; r.prochain = r.attend = t + 2; return; } r.mot = situe(r, b) ? "Rien pour freiner : il dérive" : "Sans viseur d'étoiles, il dérive"; }
        else if (d != r.elan) {
            Posee s = pousse(b, d), x = r.elan == null || d == r.elan.getOpposite() ? null : pousse(b, r.elan.getOpposite()); String non = s == null ? plein(b) == 0 ? "Plus de gaz : amarre-le à une station" : "Aucune tuyère ne le pousse par là" : r.elan != null && d != r.elan.getOpposite() && x == null ? "Rien pour freiner : il dérive" : "";
            if (!non.isEmpty()) { if (r.elan == null) { refuser(r, b, main, non, t); return; } r.mot = non; d = r.elan; veut = false; }
            else { boolean frein = r.elan == d.getOpposite(); if (r.elan == null) { Pas y = vide(r, b, d); if (!y.non.isEmpty()) { if (y.attend) r.mot = y.non; else refuser(r, b, main, y.non, t); return; } } if (x != null) jet(r, b, x, 4); r.vite = appui(s).type.equals("ion") ? LENT : LANCE; jet(r, b, s, frein ? 4 : r.vite); if (frein) { r.elan = null; r.prochain = r.attend = t + 4; return; } r.elan = d; }
        } else if (tuyere(b, d, true) instanceof Posee s && r.vite > VITE) { r.vite = Math.max(VITE, r.vite - 2); jet(r, b, s, r.vite); }
        Pas p = vide(r, b, d); if (p.attend) { r.mot = p.non; return; } if (!p.non.isEmpty()) { r.elan = null; if (veut) refuser(r, b, main, p.non, t); else r.mot = p.non; return; }
        if (sauter(r, b, p.l, p.pos, 0, d, d.getStepY(), f, r.vite, t)) { r.bloque = 0; if (veut && !main) fait(r); if (!Espace.est(p.l)) r.elan = null; } else r.elan = null;
    }
    private static void refuser(R r, CadreBE b, boolean main, String non, long t) { r.mot = non; if (r.elan != null && main) { r.prochain = t + 1; r.marche = r.tourne = r.monte = 0; r.main = 0; return; } if (main) { r.prochain = t + 4; return; } r.file = new int[0]; r.seul = false; ecrire(b, r); evenement(b, Programme.Sorte.BLOQUE); }
    private static Pas vide(R r, CadreBE b, Direction d) { return vide(r, b, d, false); }
    private static Pas vide(R r, CadreBE b, Direction d, boolean ailes) {
        ServerLevel l = r.l; BlockPos q = r.pos.relative(d); if (!l.isLoaded(q)) return new Pas(null, null, 0, "Plus loin, le monde dort", true); if (l.isOutsideBuildHeight(q)) return Pas.non("Plus loin, il retomberait"); Porte.Suite s = Porte.suite(l, r.pos, d); if (s != null) { l = s.monde(); q = s.pos(); }
        String non = place(l, q, boite(b)); if (non.isEmpty() && !ailes && !Espace.est(l) && !sol(l, q)) non = "De l'autre côté, il tomberait"; return non.isEmpty() ? new Pas(l, q, 0, "", false) : Pas.non(non);
    }
    private static AABB boite(CadreBE b) { AABB a = null; for (Posee p : b.poses()) a = a == null ? p.pose.boite() : a.minmax(p.pose.boite()); double x = (1 - a.getXsize()) / 2, z = (1 - a.getZsize()) / 2; return new AABB(x, 0, z, 1 - x, 1, 1 - z); }

    /** Un bloc plus loin. attend : ce n'est pas un obstacle, il réessaiera. */
    record Pas(ServerLevel l, BlockPos pos, int monte, String non, boolean attend) { static Pas non(String s) { return new Pas(null, null, 0, s, false); } }
    private static Pas pas(R r, CadreBE b, Direction d, Forme f) { boolean pattes = f.pattes;
        ServerLevel l = r.l; BlockPos q = r.pos.relative(d); if (!l.isLoaded(q)) return new Pas(null, null, 0, "Plus loin, le monde dort", true); Porte.Suite s = Porte.suite(l, r.pos, d); if (s != null) { l = s.monde(); q = s.pos(); }
        AABB a = null; for (Posee p : b.poses()) a = a == null ? p.pose.boite() : a.minmax(p.pose.boite()); double x = (1 - a.getXsize()) / 2, z = (1 - a.getZsize()) / 2; a = new AABB(x, 0, z, 1 - x, a.getYsize(), 1 - z);
        String non = place(l, q, a); if (non.isEmpty()) { if (sol(l, q) || pattes && mou(l, q) || f.eau && eau(l, q)) return new Pas(l, q, 0, "", false); if (pattes && place(l, q.below(), a).isEmpty() && (sol(l, q.below()) || mou(l, q.below()))) return new Pas(l, q.below(), -1, "", false); return Pas.non("Le vide"); }
        if (pattes && s == null && place(l, r.pos.above(), a).isEmpty() && sol(l, q) && place(l, q.above(), a).isEmpty()) return new Pas(l, q.above(), 1, "", false); return Pas.non(non);
    }
    private static String place(ServerLevel l, BlockPos q, AABB a) {
        BlockState s = l.getBlockState(q); if (!s.isAir() && (!s.canBeReplaced() || s.getBlock() instanceof LiquidBlock || !s.getFluidState().isEmpty())) return "Un obstacle"; if (Foreuse.ferme(l, q, Automate.main(l))) return "Interdit ici";
        return l.getEntities((Entity) null, a.move(q), e -> e instanceof LivingEntity && e.isAlive() && !e.isSpectator()).isEmpty() ? "" : "Quelqu'un";
    }
    /** De quoi rouler dessus : plein jusqu'en haut, ou presque. */
    private static boolean sol(ServerLevel l, BlockPos q) { var f = l.getBlockState(q.below()).getCollisionShape(l, q.below()); return !f.isEmpty() && f.max(Direction.Axis.Y) >= .9; }

    /** La boue, le sable des âmes : une roue s'y enfonce, une chenille ou une patte non. */
    private static boolean mou(ServerLevel l, BlockPos q) { var f = l.getBlockState(q.below()).getCollisionShape(l, q.below()); return !f.isEmpty() && f.max(Direction.Axis.Y) >= .8; }
    private static boolean eau(ServerLevel l, BlockPos q) { var f = l.getFluidState(q.below()); return f.is(net.minecraft.tags.FluidTags.WATER) && f.isSource(); }

    /** Tout son bloc passe là, d'un coup : ou rien ne change. quart : il tourne sur place. */
    private static boolean sauter(R r, CadreBE b, ServerLevel w, BlockPos q, int quart, Direction d, int monte, Forme f, int duree, long t) { return sauter(r, b, w, q, quart, d, monte, f, duree, t, null); }
    /** cale : de combien le décaler, au lieu de le remettre au milieu. */
    private static boolean sauter(R r, CadreBE b, ServerLevel w, BlockPos q, int quart, Direction d, int monte, Forme f, int duree, long t, int[] cale) {
        // au milieu du bloc et au sol : d'un quart à l'autre et d'un bloc à l'autre, tout tombe juste
        int[] lo = {Pose.N, Pose.N, Pose.N}, hi = {0, 0, 0}, dep = new int[3]; var axes = Direction.Axis.values(); for (Posee p : b.poses()) for (int i = 0; i < 3; i++) { lo[i] = Math.min(lo[i], p.pose.min(axes[i])); hi[i] = Math.max(hi[i], p.pose.max(axes[i])); } for (int i = 0; i < 3; i++) dep[i] = i == 1 && !(f.vole && Espace.est(w)) ? -lo[1] : Math.floorDiv(Pose.N - lo[i] - hi[i], 2);
        if (Math.abs(dep[0]) == 1) dep[0] = 0; if (Math.abs(dep[2]) == 1) dep[2] = 0; if (f.vole && Math.abs(dep[1]) == 1) dep[1] = 0; if (cale != null) dep = cale;   // de largeur impaire : déjà au milieu, à une case près
        boolean pareil = quart == 0 && dep[0] == 0 && dep[1] == 0 && dep[2] == 0; int[] mm = {1024, 1024, 1024}; int rot = Rot.de(quart > 0 ? Direction.EAST : Direction.WEST); Map<Posee, Posee> neuves = new IdentityHashMap<>(); List<Posee> l = new ArrayList<>();
        for (Posee p : b.poses()) { if (pareil) { l.add(p); neuves.put(p, p); continue; } Pose n = p.pose.bouger(dep[0], dep[1], dep[2]); if (quart != 0) n = Rot.tourner(n, rot, mm, mm); if (!n.valide()) { r.mot = "Il est trop grand"; return false; } Posee o = new Posee(n, p.reglage); o.on = p.on; o.bascule = p.bascule; o.jusqua = p.jusqua; o.vue = p.vue; o.ancien = p.ancien; o.mixte = p.mixte; o.recu = p.recu; o.entendu = p.entendu; o.seconde = p.seconde; o.pas = p.pas; o.note = p.note; o.presse = p.presse; l.add(o); neuves.put(p, o); }
        boolean meme = w == r.l && q.equals(r.pos); BlockPos de = r.pos; ServerLevel v = r.l; if (!meme && (!w.setBlock(q, Registre.CADRE.get().defaultBlockState(), 3) || !(w.getBlockEntity(q) instanceof CadreBE))) return false; CadreBE c = meme ? b : (CadreBE) w.getBlockEntity(q);
        Direction av = quart == 0 ? f.avant : quart > 0 ? f.avant.getClockWise() : f.avant.getCounterClockWise();
        for (Posee p : b.poses()) Machines.sortir(b, p); payer(b, r); if (!pareil) for (var e : neuves.entrySet()) if (reserve(e.getKey()) > 0) { var g = e.getKey().reglage; if (g.contains("J")) e.getValue().reglage.putInt("J", g.getInt("J")); else e.getValue().reglage.remove("J"); } r.du += f.watts * duree / 20.;
        TOUS.get(v).remove(de); r.l = w; r.pos = q.immutable(); r.prochain = r.attend = t + duree; TOUS.computeIfAbsent(w, x -> new HashMap<>()).put(r.pos, r);
        boolean suit = b.va != null && t <= b.va.t0() + b.va.duree() + 1; CadreBE.Va va = new CadreBE.Va(t, duree, meme ? 0 : v == w ? de.getX() - q.getX() : -d.getStepX(), -monte, meme ? 0 : v == w ? de.getZ() - q.getZ() : -d.getStepZ(), quart, suit, f.vole, f.vole ? -dep[0] : 0, f.vole ? -dep[1] : 0, f.vole ? -dep[2] : 0); c.va = va;
        if (meme) { if (!pareil) c.changer(l); } else { b.changer(List.of()); c.changer(l); if (Radio.concerne(c)) Radio.entrer(w, q); }
        CompoundTag k = tete(c).reglage.getCompound(CLE); k.putByte("av", (byte) av.get2DDataValue()); garder(c, k); Programme.deplacer(v, de, w, r.pos, neuves); Commandes.deplacer(b, c, neuves); Capteurs.vite(w, r.pos);
        if (f.vole && !Espace.est(w)) w.playSound(null, q, SoundEvents.PHANTOM_FLAP, SoundSource.BLOCKS, .1f, 2f); else if (f.eau) w.playSound(null, q, SoundEvents.BREEZE_SLIDE, SoundSource.BLOCKS, .1f, 1.6f); else if (!f.vole) w.playSound(null, q, f.pattes ? SoundEvents.COPPER_STEP : SoundEvents.COPPER_GRATE_STEP, SoundSource.BLOCKS, .12f, f.pattes ? 1.9f : 1.5f);
        // un terrain à l'autre : les deux sont écrits tout de suite, une panne ne peut ni le perdre ni le doubler
        if (!meme && (v != w || de.getX() >> 4 != q.getX() >> 4 || de.getZ() >> 4 != q.getZ() >> 4)) { ecrire(w, q); ecrire(v, de); } return true;
    }
    private static void ecrire(ServerLevel l, BlockPos p) { ChunkAccess c = l.getChunkAt(p); l.getChunkSource().chunkMap.save(c); }
    private Robot() {}
}
