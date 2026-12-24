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
    /** Ce qui touche le sol : "roue" (motrice), "folle" ou "patte" ; et ce qu'il prend en roulant. */
    record Appui(String type, int watts) {
        static Appui lire(JsonObject o) { String t = Univers.texte(o, "type", ""); int w = o.has("watts") ? o.get("watts").getAsInt() : 0; if (!Set.of("roue", "folle", "patte").contains(t) || w < 0 || w > 1000) throw new IllegalStateException("appui : type = roue, folle ou patte ; watts de 0 à 1000"); return new Appui(t, w); }
        boolean moteur() { return !type.equals("folle"); }
    }
    static Appui appui(Posee p) { return Univers.role(p.pose.id()) instanceof Machines.Role r ? r.nature().appui() : null; }
    static boolean est(CadreBE b) { for (Posee p : b.poses()) if (appui(p) != null) return true; return false; }

    /** Tours par bloc : une roue, une patte. Au plus tant d'ordres en file ; une manette se tait au bout de. */
    static final int ROUE = 8, PATTE = 12, FILE = 16, TIENT = 30, /** Il attend sa foreuse, au plus. */ CREUSE = 400; private static final String CLE = "rb"; private static final Direction[] COTES = Direction.values();
    /** Un robot chargé. Ses ordres sont aussi écrits dans sa première roue (`rb`) : il les finit après un redémarrage. */
    static final class R {
        ServerLevel l; BlockPos pos; /** Ses ordres : (0, blocs) ou (1, quarts), à la suite. */ int[] file = {}; /** Tout droit, sans fin. */ boolean seul;
        /** La manette : avance ou recule, tourne, jusqu'à quand ; un petit coup fait quand même un pas. */ int marche, tourne; long main; boolean pas; long prochain, attend, recu, bloque; boolean finit; double du; String mot = ""; /** Où regardait qui l'a mis en marche. */ Direction vers;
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
    private static Posee tete(CadreBE b) { for (Posee p : b.poses()) if (appui(p) != null) return p; return null; }
    private static void ecrire(CadreBE b, R r) { CompoundTag t = tete(b).reglage.getCompound(CLE); if (r.file.length > 0) t.putIntArray("f", r.file); else t.remove("f"); if (r.seul) t.putBoolean("s", true); else t.remove("s"); garder(b, t); }
    private static void garder(CadreBE b, CompoundTag t) { var g = tete(b).reglage; if (t.isEmpty()) g.remove(CLE); else g.put(CLE, t); b.setChanged(); }
    static void tour(ServerLevel l) {
        var m = TOUS.get(l); if (m == null || m.isEmpty()) return; long t = l.getGameTime();
        for (R r : List.copyOf(m.values())) { if (r.prochain > t) continue; if (!l.isLoaded(r.pos) || !(l.getBlockEntity(r.pos) instanceof CadreBE b) || !est(b)) { m.remove(r.pos); continue; } r.prochain = t + 10; avancer(r, b, t); }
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
    private static void arreter(CadreBE b, R r) { r.file = new int[0]; r.seul = false; r.marche = r.tourne = 0; r.pas = false; r.main = 0; ecrire(b, r); }
    /** Ce que mesure un capteur qui regarde devant n'est pas un ordre de départ. */ static boolean sourd;
    /** Un signal dans ses pièces : il part tout droit, ou s'arrête. S'il a un programme qui le conduit, c'est lui qui décide. */
    static void signal(List<CadreBE.Noeud> l, Boolean marche) {
        R r = sourd ? null : proche(l); if (r == null) return; long t = r.l.getGameTime(); if (r.main > t - 10) return; for (var n : l) if (Programme.conduit(n.p().pose.id())) return; if (marche == null) { if (r.recu > t) return; r.recu = t + 5; }
        boolean va = marche == null ? !r.ordre() : marche; if (va == r.ordre()) return; CadreBE b = robot(r); if (va) { r.seul = true; r.prochain = Math.max(r.attend, t); ecrire(b, r); } else arreter(b, r);
    }
    /** Une manette le tient : elle passe avant tout le reste, et efface ce qu'il faisait. */
    static void manette(R r, int marche, int tourne, int tient) {
        long t = r.l.getGameTime(); if (marche != 0 || tourne != 0) { if (r.ordre() && r.l.getBlockEntity(r.pos) instanceof CadreBE b) arreter(b, r); if (marche != r.marche || tourne != r.tourne) r.pas = true; r.marche = marche; r.tourne = tourne; r.main = t + tient; r.prochain = Math.min(r.prochain, Math.max(r.attend, t)); } else { if (!r.pas) r.marche = r.tourne = 0; r.main = Math.min(r.main, t); }
    }
    /** Ceux qu'un joystick commande : tout près, ou par radio. */
    static void piloter(ServerLevel l, Vec3 o, boolean radio, int marche, int tourne) {
        for (R r : List.copyOf(TOUS.getOrDefault(l, Map.of()).values())) { double d = Vec3.atCenterOf(r.pos).distanceToSqr(o); if (d <= Commandes.PRES * Commandes.PRES || radio && d <= Radio.PORTEE * Radio.PORTEE && l.getBlockEntity(r.pos) instanceof CadreBE b && b.a("bion_radio")) manette(r, marche, tourne, 1200); }
    }

    // --- l'écran --------------------------------------------------------------------------------------------------------------------------------------
    private static boolean pilote(ServerPlayer j, R r, int loin) { return j.level() == r.l && j.mayBuild() && !j.isSpectator() && j.distanceToSqr(Vec3.atCenterOf(r.pos)) < loin * loin; }
    static final int VUE = 32;
    static void ouvrir(ServerPlayer j, CadreBE b, int loin) { R r = de(b); if (r == null || !pilote(j, r, loin) || !r.l.mayInteract(j, r.pos)) return; PILOTES.put(j.getUUID(), new Pilote(r, loin)); r.vers = j.getDirection(); PacketDistributor.sendToPlayer(j, vue(r, true)); }
    static void geste(ServerPlayer j, Reseau.RobotOrdre g) { Pilote q = PILOTES.get(j.getUUID()); if (q == null) return; R r = q.r; if (g.fin() || !pilote(j, r, q.loin)) { manette(r, 0, 0, 0); PILOTES.remove(j.getUUID()); return; } if (r.l.getBlockEntity(r.pos) instanceof CadreBE b && (g.marche() != 0 || g.tourne() != 0 || g.outils())) { r.vers = j.getDirection(); if (Serrure.garde(j, b, tete(b))) return; if (g.outils()) { boolean un = outils(b) == 1; sourd = true; try { Automate.commander(b.relies(tete(b)), un); } finally { sourd = false; } PacketDistributor.sendToPlayer(j, vue(r, false)); return; } } manette(r, Integer.signum(g.marche()), Integer.signum(g.tourne()), TIENT); }
    /** Ses outils (bras, foreuse…) : 0 il n'en a pas, 1 arrêtés, 2 en marche. */
    private static int outils(CadreBE b) { int n = 0; for (Posee p : b.poses()) if (Univers.role(p.pose.id()) instanceof Machines.Role q && q.commandee()) n = Math.max(n, Automate.arretee(p) ? 1 : 2); return n; }
    /** La manette en main : accroupi sur un robot, elle l'apprend ; d'un clic, elle le conduit, de plus loin s'il a un bion radio. */
    static void manette(ServerPlayer j, net.minecraft.world.item.ItemStack s) {
        CompoundTag t = Paquet.de(s).copyTag(); if (j.isShiftKeyDown()) { CadreBE b = Serrure.viser(j, 5) instanceof Serrure.Vise v && est(v.be()) && v.be().relies(v.p()).stream().anyMatch(n -> appui(n.p()) != null) ? v.be() : null; if (b == null || !b.getLevel().mayInteract(j, b.getBlockPos())) { Serrure.dire(j, "Vise un robot"); return; }
            CompoundTag k = tete(b).reglage.getCompound(CLE); if (!k.contains("id")) { k.putLong("id", j.getRandom().nextLong()); garder(b, k); } t.putLong("robot", k.getLong("id")); Serrure.garder(s, t); Serrure.dire(j, "Robot appris"); return; }
        if (!t.contains("robot")) { Serrure.dire(j, "Accroupis-toi et vise un robot"); return; } for (R r : TOUS.getOrDefault(j.serverLevel(), Map.of()).values()) if (r.l.getBlockEntity(r.pos) instanceof CadreBE b && est(b) && tete(b).reglage.getCompound(CLE).getLong("id") == t.getLong("robot")) { int n = b.a("bion_radio") ? Radio.PORTEE : VUE; if (pilote(j, r, n)) { ouvrir(j, b, n); return; } }
        Serrure.dire(j, "Trop loin : un bion radio sur lui porte à " + Radio.PORTEE + " blocs");
    }
    private static Reseau.RobotVu vue(R r, boolean ouvre) { double e = 0, p = 0; if (r.l.getBlockEntity(r.pos) instanceof CadreBE b) { String non = examiner(r, b, null).non; if (!non.isEmpty() || !r.ordre() && r.main < r.l.getGameTime()) r.mot = non; for (Posee x : b.poses()) if (reserve(x) > 0) { e += joules(r.l, b, x); p += reserve(x); } } return new Reseau.RobotVu(ouvre, r.mot, p == 0 ? -1 : (int) Math.ceil(100 * Math.max(0, e - r.du) / p), r.l.getBlockEntity(r.pos) instanceof CadreBE b ? outils(b) : 0); }

    // --- ce qu'il est -----------------------------------------------------------------------------------------------------------------------------------
    /** non : pourquoi il ne peut pas bouger, ou "". droit : il peut avancer, pas seulement tourner. */
    record Forme(String non, Direction avant, boolean pattes, int watts) { static Forme non(String s) { return new Forme(s, null, false, 0); } int duree() { return pattes ? PATTE : ROUE; } }
    static Forme examiner(R r, CadreBE b, Direction vers) {
        ServerLevel l = r.l; Set<Posee> tout = Collections.newSetFromMap(new IdentityHashMap<>()); for (var n : b.relies(tete(b))) { if (n.be() != b) return Forme.non("Il est accroché à ce qui l'entoure"); tout.add(n.p()); }
        for (Posee c : List.copyOf(tout)) tout.addAll(Montage.portees(b.poses(), c)); if (tout.size() < b.poses().size()) return Forme.non(b.poses().stream().filter(p -> !tout.contains(p)).findFirst().get().pose.bion().nom() + " ne tient pas à lui"); Courant k = Courant.de(l); boolean reserve = false; int bas = Pose.N;
        for (Posee p : b.poses()) {
            bas = Math.min(bas, p.pose.min(Direction.Axis.Y)); if (Etabli.prototype(p.pose.id()) || p.reglage.contains("imp") || p.reglage.contains("bra")) return Forme.non("Il fabrique quelque chose"); var n = k.noeud(Borne.de(b.getBlockPos(), p.pose)); if (n != null && !n.cables.isEmpty()) return Forme.non("Un câble le retient");
            if (!(Univers.role(p.pose.id()) instanceof Machines.Role q)) continue; if (q.interrupteur() && p.reglage.getBoolean("ouvert")) return Forme.non("Son interrupteur est ouvert"); if (q.sceau() || q.portail() || q.comptoir() || q.bout() != null || q.tapis() != null || q.relais() || q.etabli() != null) return Forme.non(p.pose.bion().nom() + " ne voyage pas"); reserve |= reserve(p) > 0;
        }
        List<Posee> roues = new ArrayList<>(), pattes = new ArrayList<>(); boolean folle = false; int w = 0; for (Posee p : b.poses()) { Appui a = appui(p); if (a == null || p.pose.min(Direction.Axis.Y) != bas) continue; if (!a.moteur()) { folle |= Rot.tourner(p.pose.rot(), Direction.UP) == Direction.UP; continue; } (a.type.equals("roue") ? roues : pattes).add(p); }
        boolean marche = roues.isEmpty() && !pattes.isEmpty(); List<Posee> m = marche ? pattes : roues; if (m.isEmpty()) return Forme.non("Aucune roue motrice ne touche le sol"); int[] n = new int[6]; for (Posee p : m) { n[p.pose.dir().ordinal()]++; w += appui(p).watts; }
        int x = n[Direction.EAST.ordinal()] + n[Direction.WEST.ordinal()], z = n[Direction.NORTH.ordinal()] + n[Direction.SOUTH.ordinal()]; if (x + z < m.size()) return Forme.non(marche ? "Une patte est couchée" : "Une roue est couchée"); if (!marche && x > 0 && z > 0) return Forme.non("Ses roues ne sont pas dans le même sens");
        Direction droite = x >= z ? Direction.EAST : Direction.SOUTH, gauche = droite.getOpposite(); if (marche ? m.size() < 4 || n[droite.ordinal()] < 2 || n[gauche.ordinal()] < 2 : n[droite.ordinal()] < 1 || n[gauche.ordinal()] < 1) return Forme.non(marche ? "Il lui faut deux pattes de chaque côté" : "Il lui faut une roue de chaque côté");
        Direction.Axis sens = droite.getClockWise().getAxis(); if (!marche && !folle && !b.a("bion_gyro") && roues.stream().mapToInt(p -> p.pose.min(sens)).distinct().count() < 2) return Forme.non("Il bascule : une roue folle, ou un bion gyro");
        if (!reserve) return Forme.non("Il lui faut une batterie"); if (energie(l, b) - r.du <= 0) return Forme.non("Sa batterie est vide");
        CompoundTag t = tete(b).reglage.getCompound(CLE); Direction a = t.contains("av") ? Direction.from2DDataValue(t.getByte("av")) : null; if (a == null || a.getAxis() != sens) { a = devant(b, sens); if (a == null) a = vers != null && vers.getAxis() == sens ? vers : r.vers != null && r.vers.getAxis() == sens ? r.vers : Direction.fromAxisAndDirection(sens, Direction.AxisDirection.NEGATIVE); }
        return new Forme("", a, marche, w);
    }
    /** Son devant : là où regardent son premier capteur, sa pince, sa foreuse, son écran. null : rien ne le dit. */
    private static Direction devant(CadreBE b, Direction.Axis sens) { for (Posee p : b.poses()) { var q = Univers.role(p.pose.id()); if (p.pose.dir().getAxis() == sens && (Valeurs.capteur(p.pose.id()) != null || q != null && q.seule())) return p.pose.dir(); } for (Posee p : b.poses()) if (p.pose.dir().getAxis() == sens && p.pose.bion().leds() > 0) return p.pose.dir(); return null; }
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
        boolean main = r.main > t || r.pas; if (!main) r.marche = r.tourne = 0; if (!main && !r.ordre()) { charger(r, b, t); return; }
        if (Bras.occupe(r.l, b)) { r.prochain = t + 2; return; } Forme f = examiner(r, b, null); r.mot = f.non; if (!f.non.isEmpty()) { r.pas = false; charger(r, b, t); return; } CompoundTag k = tete(b).reglage.getCompound(CLE); if (!k.contains("av") || k.getByte("av") != f.avant.get2DDataValue()) { k.putByte("av", (byte) f.avant.get2DDataValue()); garder(b, k); }
        int quoi = main ? r.tourne != 0 ? 1 : 0 : r.seul ? 0 : r.file[0], n = main ? r.tourne != 0 ? r.tourne : r.marche : r.seul ? 1 : r.file[1]; r.pas = false;
        if (quoi == 1) { if (tourner(r, b, f, Integer.signum(n), t)) { if (!main) fait(r); } else bloque(r, b, f, main, "Il n'a pas la place de tourner", t); return; }
        Direction d = n < 0 ? f.avant.getOpposite() : f.avant; Pas p = pas(r, b, d, f.pattes); if (p.non.isEmpty()) { if (sauter(r, b, p.l, p.pos, 0, d, p.monte, f, f.duree() + (p.monte == 0 ? 0 : 6), t)) { r.bloque = 0; if (!main) fait(r); } return; }
        if (p.attend) { r.mot = p.non; return; } bloque(r, b, f, main, p.non, t);
    }
    /** Un pas de fait : l'ordre en a un de moins. */
    private static void fait(R r) { if (r.seul) return; int n = r.file[1] - Integer.signum(r.file[1]); if (n == 0) r.file = Arrays.copyOfRange(r.file, 2, r.file.length); else r.file[1] = n; if (r.file.length == 0) r.finit = true; ecrire(robot(r), r); }
    private static void bloque(R r, CadreBE b, Forme f, boolean main, String non, long t) {
        r.mot = non; if (main) { r.prochain = t + 4; return; } if (r.bloque == 0) r.bloque = t;
        // sa foreuse ouvre le passage : il attend
        if (t - r.bloque < CREUSE) for (Posee p : b.poses()) if (p.pose.dir() == f.avant && Univers.role(p.pose.id()) instanceof Machines.Role q && q.foreuse() != null && p.reglage.getInt("fore") == Automate.MINE) { r.prochain = t + 4; return; }
        r.bloque = 0; if (r.seul && voit(b, f.avant)) { int s = pas(r, b, f.avant.getClockWise(), f.pattes).non.isEmpty() ? 1 : pas(r, b, f.avant.getCounterClockWise(), f.pattes).non.isEmpty() ? -1 : 1; if (tourner(r, b, f, s, t)) return; }
        r.file = new int[0]; r.seul = false; ecrire(b, r); evenement(b, Programme.Sorte.BLOQUE);
    }
    private static void evenement(CadreBE b, Programme.Sorte s) { for (Posee p : List.copyOf(b.poses())) Programme.evenement(b, p, s, 0); }
    private static boolean tourner(R r, CadreBE b, Forme f, int s, long t) { return sauter(r, b, r.l, r.pos, s, f.avant, 0, f, f.duree(), t); }

    /** Un bloc plus loin. attend : ce n'est pas un obstacle, il réessaiera. */
    record Pas(ServerLevel l, BlockPos pos, int monte, String non, boolean attend) { static Pas non(String s) { return new Pas(null, null, 0, s, false); } }
    private static Pas pas(R r, CadreBE b, Direction d, boolean pattes) {
        ServerLevel l = r.l; BlockPos q = r.pos.relative(d); if (!l.isLoaded(q)) return new Pas(null, null, 0, "Plus loin, le monde dort", true); Porte.Suite s = Porte.suite(l, r.pos, d); if (s != null) { l = s.monde(); q = s.pos(); }
        AABB a = null; for (Posee p : b.poses()) a = a == null ? p.pose.boite() : a.minmax(p.pose.boite()); double x = (1 - a.getXsize()) / 2, z = (1 - a.getZsize()) / 2; a = new AABB(x, 0, z, 1 - x, a.getYsize(), 1 - z);
        String non = place(l, q, a); if (non.isEmpty()) { if (sol(l, q)) return new Pas(l, q, 0, "", false); if (pattes && place(l, q.below(), a).isEmpty() && sol(l, q.below())) return new Pas(l, q.below(), -1, "", false); return Pas.non("Le vide"); }
        if (pattes && s == null && place(l, r.pos.above(), a).isEmpty() && sol(l, q) && place(l, q.above(), a).isEmpty()) return new Pas(l, q.above(), 1, "", false); return Pas.non(non);
    }
    private static String place(ServerLevel l, BlockPos q, AABB a) {
        BlockState s = l.getBlockState(q); if (!s.isAir() && (!s.canBeReplaced() || s.getBlock() instanceof LiquidBlock || !s.getFluidState().isEmpty())) return "Un obstacle"; if (Foreuse.ferme(l, q, Automate.main(l))) return "Interdit ici";
        return l.getEntities((Entity) null, a.move(q), e -> e instanceof LivingEntity && e.isAlive() && !e.isSpectator()).isEmpty() ? "" : "Quelqu'un";
    }
    /** De quoi rouler dessus : plein jusqu'en haut, ou presque. */
    private static boolean sol(ServerLevel l, BlockPos q) { var f = l.getBlockState(q.below()).getCollisionShape(l, q.below()); return !f.isEmpty() && f.max(Direction.Axis.Y) >= .9; }

    /** Tout son bloc passe là, d'un coup : ou rien ne change. quart : il tourne sur place. */
    private static boolean sauter(R r, CadreBE b, ServerLevel w, BlockPos q, int quart, Direction d, int monte, Forme f, int duree, long t) {
        // au milieu du bloc et au sol : d'un quart à l'autre et d'un bloc à l'autre, tout tombe juste
        int[] lo = {Pose.N, Pose.N, Pose.N}, hi = {0, 0, 0}, dep = new int[3]; var axes = Direction.Axis.values(); for (Posee p : b.poses()) for (int i = 0; i < 3; i++) { lo[i] = Math.min(lo[i], p.pose.min(axes[i])); hi[i] = Math.max(hi[i], p.pose.max(axes[i])); } for (int i = 0; i < 3; i++) dep[i] = i == 1 ? -lo[1] : Math.floorDiv(Pose.N - lo[i] - hi[i], 2);
        if (Math.abs(dep[0]) == 1) dep[0] = 0; if (Math.abs(dep[2]) == 1) dep[2] = 0;   // de largeur impaire : déjà au milieu, à une case près
        boolean pareil = quart == 0 && dep[0] == 0 && dep[1] == 0 && dep[2] == 0; int[] mm = {1024, 1024, 1024}; int rot = Rot.de(quart > 0 ? Direction.EAST : Direction.WEST); Map<Posee, Posee> neuves = new IdentityHashMap<>(); List<Posee> l = new ArrayList<>();
        for (Posee p : b.poses()) { if (pareil) { l.add(p); neuves.put(p, p); continue; } Pose n = p.pose.bouger(dep[0], dep[1], dep[2]); if (quart != 0) n = Rot.tourner(n, rot, mm, mm); if (!n.valide()) { r.mot = "Il est trop grand"; return false; } Posee o = new Posee(n, p.reglage); o.on = p.on; o.bascule = p.bascule; o.jusqua = p.jusqua; o.vue = p.vue; o.ancien = p.ancien; o.mixte = p.mixte; o.recu = p.recu; o.entendu = p.entendu; o.seconde = p.seconde; o.pas = p.pas; o.note = p.note; o.presse = p.presse; l.add(o); neuves.put(p, o); }
        boolean meme = w == r.l && q.equals(r.pos); BlockPos de = r.pos; ServerLevel v = r.l; if (!meme && (!w.setBlock(q, Registre.CADRE.get().defaultBlockState(), 3) || !(w.getBlockEntity(q) instanceof CadreBE))) return false; CadreBE c = meme ? b : (CadreBE) w.getBlockEntity(q);
        Direction av = quart == 0 ? f.avant : quart > 0 ? f.avant.getClockWise() : f.avant.getCounterClockWise();
        for (Posee p : b.poses()) Machines.sortir(b, p); payer(b, r); if (!pareil) for (var e : neuves.entrySet()) if (reserve(e.getKey()) > 0) { var g = e.getKey().reglage; if (g.contains("J")) e.getValue().reglage.putInt("J", g.getInt("J")); else e.getValue().reglage.remove("J"); } r.du += f.watts * duree / 20.;
        TOUS.get(v).remove(de); r.l = w; r.pos = q.immutable(); r.prochain = r.attend = t + duree; TOUS.computeIfAbsent(w, x -> new HashMap<>()).put(r.pos, r);
        boolean suit = b.va != null && t <= b.va.t0() + b.va.duree() + 1; CadreBE.Va va = new CadreBE.Va(t, duree, meme ? 0 : v == w ? de.getX() - q.getX() : -d.getStepX(), -monte, meme ? 0 : v == w ? de.getZ() - q.getZ() : -d.getStepZ(), quart, suit); c.va = va;
        if (meme) { if (!pareil) c.changer(l); } else { b.changer(List.of()); c.changer(l); if (Radio.concerne(c)) Radio.entrer(w, q); }
        CompoundTag k = tete(c).reglage.getCompound(CLE); k.putByte("av", (byte) av.get2DDataValue()); garder(c, k); Programme.deplacer(v, de, w, r.pos, neuves); Commandes.deplacer(b, c, neuves); Capteurs.vite(w, r.pos);
        w.playSound(null, q, f.pattes ? SoundEvents.COPPER_STEP : SoundEvents.COPPER_GRATE_STEP, SoundSource.BLOCKS, .12f, f.pattes ? 1.9f : 1.5f);
        // un terrain à l'autre : les deux sont écrits tout de suite, une panne ne peut ni le perdre ni le doubler
        if (!meme && (v != w || de.getX() >> 4 != q.getX() >> 4 || de.getZ() >> 4 != q.getZ() >> 4)) { ecrire(w, q); ecrire(v, de); } return true;
    }
    private static void ecrire(ServerLevel l, BlockPos p) { ChunkAccess c = l.getChunkAt(p); l.getChunkSource().chunkMap.save(c); }
    private Robot() {}
}
