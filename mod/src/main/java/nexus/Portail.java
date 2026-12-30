package nexus;

import com.google.gson.JsonObject;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.*;
import net.minecraft.sounds.*;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Le portail normal : un cadre rectangulaire (Cadre), branché au réseau (Courant) par un câble ou par ce qu'on y clipse. On choisit d'abord où il mène ; sa réserve se remplit
 * alors pour ça, ses blocs s'allument de bas en haut, et pendant ce temps une porte encore fermée prépare l'autre côté (Porte.prepare, Preparation). Chargé et prêt, il s'ouvre seul.
 * Sans destination, il ne prend rien. L'ouvrir vide la réserve ; le tenir ouvert consomme sans arrêt, plus cher vers une autre machine.
 * On sait d'avance combien de temps il tient : sa lumière baisse deux minutes avant, il vacille une demi-minute, puis se ferme avec son double.
 */
public final class Portail {
    /** Ce que coûte un portail ici : `portail` dans univers.json, pour un passage de 3 × 3. Joules, puis watts. */
    record Regle(int reserve, int charge, int ici, int ailleurs) {
        static final Regle BASE = new Regle(8_000, 1000, 150, 400);
        static Regle lire(JsonObject u) {
            if (!u.has("portail")) return BASE; JsonObject o = u.getAsJsonObject("portail"); Regle r = new Regle(n(o, "reserve", BASE.reserve), n(o, "charge", BASE.charge), n(o, "ici", BASE.ici), n(o, "ailleurs", BASE.ailleurs));
            if (r.reserve < 1200 || r.charge < 1 || r.ici < 0 || r.ailleurs < 0 || Math.max(r.reserve, Math.max(r.charge, Math.max(r.ici, r.ailleurs))) > 100_000_000) throw new IllegalStateException("portail : reserve (1200 J au moins), charge, ici, ailleurs, en nombres raisonnables"); return r;
        }
        private static int n(JsonObject o, String k, int d) { return o.has(k) ? o.get(k).getAsInt() : d; }
    }
    static volatile Regle regle = Regle.BASE;
    /** Du cadre au pupitre ; vacille, puis pâlit avant de se fermer (ticks) ; bail d'un double chez le voisin (ms). */
    public static final int PORTEE = 8, VACILLE = 600, PALIT = 2400, BAIL = 60_000;
    static final int SEUL_AU_MOINS = 60;

    /** Le numéro partagé par la porte et son double ; null = fermé. */ UUID paire;
    /** La dernière destination choisie : un bouton, un badge, un programme ou la redstone y repart. */ Adresse vers;
    Cadre cadre; /** Il ne manque aucun bloc. */ boolean entier;
    /** Quelqu'un veut qu'il mène à `vers`, et ne l'a pas refermé : fermé, il se charge pour ça et s'ouvre seul. */ boolean voulu;
    /** Il s'est fermé faute de courant : il ne se rouvre que s'il peut tenir. */ private boolean perdu;
    // --- pendant qu'il se charge ; rien de tout ça n'est sauvé, ça se refait
    /** Le numéro de la porte qui prépare l'autre côté ; ce sera celui de la paire. */ UUID prepa;
    /** Pourquoi il n'avance pas : la destination ne répond plus, ou n'a plus le droit. Il ne prend alors plus rien. */ private String bloque = "";
    /** Depuis quand : la destination est choisie, il est plein, il n'a plus de courant (0 : non) ; quand revoir la destination. */ private long choisi, plein, sec, controle;
    private boolean signal;
    /** Heure du monde où il lâche faute de courant, 0 = tout va bien ; heure où il se fermera avec ce qu'il a, 0 = on n'en voit pas la fin. */ long lache, fin;
    private long revu; private int calculs = -1, allumes = -1, clair = -1; private String vu = "";
    boolean ouvert() { return paire != null; }
    private double part() { return cadre == null ? 1 : cadre.part(); }
    double reserve() { return regle.reserve * part(); }
    double charge() { return regle.charge * part(); }
    double watts(boolean ici) { return Math.round((ici ? regle.ici : regle.ailleurs) * part()); }
    double demande() { return !ouvert() ? 0 : watts(vers.ici()); }
    /** Il se charge, ou finit de se préparer. */ boolean charge0() { return entier && voulu && vers != null && !ouvert(); }
    /** Il a droit au courant du réseau : quelqu'un a choisi, et la destination est là. */ boolean prend() { return charge0() && bloque.isEmpty(); }
    private static boolean pleine(ServerLevel l, Courant.Noeud n) { return Courant.maintenant(n, l.getGameTime()) >= n.reserve() - 2 * Courant.PEU; }
    int crans() { return cadre == null ? 12 : 2 * (cadre.w() + cadre.h()); }
    void heriter(Portail p) { if (vers == null) vers = p.vers; }

    // --- le cadre ------------------------------------------------------------------------------------------------------------
    /** Un bloc de cadre posé ou retiré là. */
    static void change(ServerLevel l, BlockPos p) {
        Courant c = Courant.de(l); for (var n : List.copyOf(c.portails.values())) if (n.portail.cadre.touche(p)) n.portail.verifier(l, c, n);
        for (Cadre k : Cadre.autour(l, p)) entier(l, c, k);
    }
    private void verifier(ServerLevel l, Courant c, Courant.Noeud n) {
        if (!cadre.charge(l)) return; boolean e = cadre.entier(l); if (e == entier) { allumes = -1; if (e) montrer(l, n); else if (cadre.bord().stream().noneMatch(q -> Cadre.bloc(l, q))) c.enlever(n.lieu); return; }
        if (!e) { fermer(l, n, false); lacher(l); eteindre(l); if (cadre.bord().stream().noneMatch(q -> Cadre.bloc(l, q))) { c.enlever(n.lieu); return; } }
        c.remuer(n); entier = e; allumes = -1; c.remuer(n);
    }
    private static void entier(ServerLevel l, Courant c, Cadre k) {
        var n = c.portails.get(k.lieu()); if (n != null && n.portail.cadre.equals(k)) { if (!n.portail.entier) n.portail.verifier(l, c, n); return; }
        // un cadre agrandi, rétréci ou refait garde sa réserve et sa destination
        double e = 0; Portail vieux = null; for (var o : List.copyOf(c.portails.values())) if (!o.portail.entier && k.bord().stream().anyMatch(o.portail.cadre::borde)) { c.aJour(l); e += Courant.maintenant(o, l.getGameTime()); if (vieux == null || o.portail.vers != null) vieux = o.portail; o.portail.lacher(l); c.enlever(o.lieu); }
        n = c.poser(k.lieu(), Courant.Genre.PASSAGE); Portail p = n.portail; p.cadre = k; p.entier = true; if (vieux != null) { p.vers = vieux.vers; p.voulu = vieux.voulu; } n.energie = Math.min(e, p.reserve());
        for (BlockPos q : k.blocs(l)) l.getBlockEntity(q);   // ceux d'avant la 0.31 n'avaient pas de pièces : elles naissent là
        c.accorder = true; c.remuer(n); l.playSound(null, k.coin(), SoundEvents.BEACON_POWER_SELECT, SoundSource.BLOCKS, .5f, 1.6f);
    }
    /** Un pupitre qu'on pose ou qu'on charge : y a-t-il un cadre près de lui que personne ne connaît encore ? */
    static void reveiller(ServerLevel l, BlockPos p) {
        if (Courant.de(l).pupitre(p) != null) return;
        for (BlockPos q : BlockPos.betweenClosed(p.offset(-PORTEE, -PORTEE, -PORTEE), p.offset(PORTEE, PORTEE, PORTEE))) if (Cadre.bloc(l, q)) { change(l, q.immutable()); if (Courant.de(l).pupitre(p) != null) return; }
    }
    /** Un pupitre sauvé avant la 0.31 portait le portail de son anneau : douze blocs autour d'un passage de 3 × 3, donc déjà un cadre entier. */
    static void ancien(Courant c, Courant.Noeud pupitre, CompoundTag x) {
        CompoundTag t = x.getCompound("portail"); Portail p = new Portail(); p.lire(t); if (!t.contains("pied")) { pupitre.portail = p; return; }
        boolean large = t.getBoolean("large"); p.cadre = new Cadre(BlockPos.of(t.getLong("pied")).relative(large ? Direction.WEST : Direction.NORTH), large, 3, 3); p.entier = true; p.paire = p.vers != null && t.hasUUID("paire") ? t.getUUID("paire") : null; p.voulu = p.paire != null;
        if (c.noeud(p.cadre.lieu()) != null) return; Courant.Noeud n = new Courant.Noeud(p.cadre.lieu(), Courant.Genre.PASSAGE); n.portail = p; n.energie = x.getDouble("e"); c.ranger(n); c.seul(n); pupitre.passage = n.lieu; pupitre.energie = 0;
    }
    private void eteindre(ServerLevel l) { for (BlockPos q : cadre.blocs(l)) eclairer(l, q, 0); allumes = -1; vu = ""; }
    private static void eclairer(ServerLevel l, BlockPos q, int n) { BlockState s = l.getBlockState(q); if (s.is(Registre.ANNEAU.get()) && s.getValue(CadreBlock.LUMIERE) != n) l.setBlock(q, s.setValue(CadreBlock.LUMIERE, n), 2); }
    /** Les blocs allumés, de bas en haut : la jauge, c'est le cadre. Ouvert, sa clarté dit s'il tient. */
    void montrer(ServerLevel l, Courant.Noeud n) {
        if (!entier || !cadre.charge(l)) return; List<BlockPos> b = cadre.blocs(l); int k = ouvert() ? b.size() : (int) (n.energie / n.reserve() * b.size() + 1e-6), v = ouvert() ? clarte(l.getGameTime()) : 12;
        if (k == allumes && v == clair) return; boolean fini = !ouvert() && allumes >= 0 && allumes < k && k == b.size(); allumes = k; clair = v; for (int i = 0; i < b.size(); i++) eclairer(l, b.get(i), i < k ? v : 0);
        if (fini) l.playSound(null, cadre.coin(), SoundEvents.BEACON_POWER_SELECT, SoundSource.BLOCKS, .5f, 1.4f); afficher(l, n);
    }
    private int clarte(long t) { long r = fin - t; return fin == 0 || r >= PALIT ? 15 : r > VACILLE ? 5 + (int) (10 * (r - VACILLE) / (PALIT - VACILLE)) : t / 8 % 5 == 1 || t / 8 % 7 == 3 ? 1 : 6; }

    // --- choisir, se charger, ouvrir, tenir, fermer ----------------------------------------------------------------------------
    /** La phrase à montrer, ou null si cette destination peut se choisir : ce qui l'empêcherait se dit ici, avant de prendre du courant. Sans courant, il attendra. */
    String refus(ServerLevel l, Courant.Noeud n, Adresse a) {
        if (!entier || !cadre.charge(l) || !cadre.entier(l)) return "Le cadre n'est pas entier";
        if (a != null) { String non = Porte.refus(l, Acces.SIMPLE, a); if (non != null) return non; }
        if (a != null && a.ici() && a.y() <= Adresse.SURFACE + 1 && a.dimension().equals(Acces.nom(l)) && Math.hypot(a.x() - cadre.pied().x, a.z() - cadre.pied().z) < 16) return "C'est ici : choisis un autre monde, ou d'autres coordonnées";
        if (!cadre.degage(l)) return "Quelque chose bouche le passage";
        if (n.circuit.saute) return "Le réseau a disjoncté";
        if (a != null && n.circuit.courant) { double w = watts(a.ici()), reste = n.circuit.capacite - n.circuit.demande; if (w > reste) return "Il faut " + (int) w + " W pour le tenir ouvert, il en reste " + (int) Math.max(0, reste); }
        return null;
    }
    /** Choisir où il mène ; p : un bloc du cadre, ou son pupitre. null : il se charge pour ça, et s'ouvrira seul. Changer d'avis garde l'énergie déjà mise. */
    static String ouvrir(ServerLevel l, BlockPos p, Adresse a) { Courant c = Courant.de(l); var n = c.pupitre(p); return n == null ? "Il n'y a pas de cadre entier" : choisir(l, c, n, a); }
    private static String choisir(ServerLevel l, Courant c, Courant.Noeud n, Adresse a) {
        c.aJour(l); Portail q = n.portail; if (q.ouvert()) return "Déjà ouvert"; String non = q.refus(l, n, a); if (non != null) return non; a = Porte.sure(l, a); if (a == null) return Porte.RIEN; if (!a.equals(q.vers)) q.lacher(l); if (!a.equals(q.vers) || !q.voulu) { q.choisi = l.getGameTime(); q.plein = 0; }
        q.vers = a; q.voulu = true; q.perdu = false; q.bloque = ""; q.controle = 0; q.sec = 0; q.vu = ""; c.toucher(n); c.aJour(l); q.montrer(l, n); q.afficher(l, n); q.avancer(l, c, n); return null;
    }
    /** Annuler, ou changer d'avis : ce qui se préparait se libère. */
    private void lacher(ServerLevel l) { if (prepa == null) return; if (l.getEntity(prepa) instanceof Porte p) { Preparation.oublier(p); p.discard(); } prepa = null; }
    /** Fermé, et quelqu'un attend : où en est la charge, où en est l'autre côté. Prêt des deux, il s'ouvre. */
    private void avancer(ServerLevel l, Courant c, Courant.Noeud n) {
        if (!cadre.charge(l)) { prepa = null; return; } long t = l.getGameTime();
        if (t >= controle) { controle = t + 40; String b = Objects.requireNonNullElse(Porte.refus(l, Acces.SIMPLE, vers), ""); if (!b.equals(bloque)) { bloque = b; c.toucher(n); c.aJour(l); vu = ""; afficher(l, n); } } if (!bloque.isEmpty()) { lacher(l); return; }
        // sans courant il vacille, puis lâche ce qu'il tenait prêt ; sa réserve reste, il reprendra là
        boolean fini = pleine(l, n), vif = n.circuit.courant && (fini || n.flux < 0); if (vif) sec = 0; else if (sec == 0) sec = t;
        Porte p = prepa != null && l.getEntity(prepa) instanceof Porte x && !x.isRemoved() ? x : null; if (!vif && (p == null || t - sec > VACILLE)) { lacher(l); return; }
        if (p == null && !Porte.avant()) { prepa = UUID.randomUUID(); p = Porte.portail(l, cadre.pied(), cadre.yaw(), vers, prepa, cadre.coin(), true, 0, cadre.w(), cadre.h(), true); if (p == null) { prepa = null; return; } }
        if (p != null) p.preparer((float) (Courant.maintenant(n, t) / n.reserve()), !vif); if (!fini || !vif) { plein = 0; return; } if (plein == 0) plein = t;
        if (refus(l, n, vers) != null || perdu && c.duree(l, n, watts(vers.ici())) <= SEUL_AU_MOINS) return; if (p != null && !p.prete(l, Math.min(t - plein, t - choisi - 100))) return;
        dire(l, Programme.Sorte.PORTAIL_PRET); ouvrir(l, c, n, vers, p);
    }
    private static String ouvrir(ServerLevel l, Courant c, Courant.Noeud n, Adresse a, Porte deja) {
        Portail q = n.portail; UUID u = deja != null ? deja.paire() : UUID.randomUUID(); Cadre k = q.cadre; Vec3 ou = k.pied(); q.paire = u; q.prepa = null; q.perdu = false; q.lache = 0; q.revu = 0; n.energie = 0; n.flux = 0; c.toucher(n); c.aJour(l); q.prevoir(l, c, n);
        ServerLevel w = a.ici() ? l.getServer().getLevel(a.cle()) : null; Vec3 la = w == null ? null : Porte.arrivee(w, a); int[] d = w == null ? new int[]{k.w(), k.h()} : Porte.place(w, la, k.large(), k.w(), k.h());
        Porte s = deja != null ? deja : Porte.portail(l, ou, k.yaw(), a, u, k.coin(), true, 0, k.w(), k.h()); if (deja != null) deja.ouvrirEnfin(); if (s == null) { q.paire = null; c.toucher(n); return "Rien ne s'allume ici"; } s.autre(d[0], d[1]);
        Adresse retour = Adresse.ici(l, ou); if (w == null) q.redire(l, n); else { Porte x = Porte.portail(w, la, k.yaw(), retour, u, k.coin(), false, 0, d[0], d[1]); if (x != null) x.autre(k.w(), k.h()); }
        q.voulu = true; q.allumes = -1; l.playSound(null, k.coin(), SoundEvents.BEACON_ACTIVATE, SoundSource.BLOCKS, .7f, 1.3f); q.dire(l, Programme.Sorte.PORTAIL_OUVERT); q.fait(l); return null;
    }
    /** Qui a choisi où aller : le geste « ouvrir » est à lui, mais seulement quand le portail s'ouvre pour de bon, pas quand il commence à se charger. */
    private UUID qui;
    void choisir(ServerPlayer j) { qui = j.getUUID(); if (ouvert()) fait(j.serverLevel()); }
    private void fait(ServerLevel l) { ServerPlayer j = qui == null ? null : l.getServer().getPlayerList().getPlayer(qui); if (j != null) { qui = null; Progres.fait(j, "ouvrir"); } }
    /** main : quelqu'un l'a voulu, donc il ne se rouvrira pas seul. */
    void fermer(ServerLevel l, Courant.Noeud n, boolean main) {
        if (main && voulu) { voulu = false; if (!ouvert()) { lacher(l); vu = ""; Courant.de(l).toucher(n); afficher(l, n); l.playSound(null, cadre.coin(), SoundEvents.BEACON_DEACTIVATE, SoundSource.BLOCKS, .5f, 1.4f); } } if (!ouvert()) return; perdu = !main; choisi = l.getGameTime(); plein = sec = controle = 0; UUID u = paire; paire = null; n.flux = 0; /* ce qui le tenait ouvert ne remplit pas sa réserve */ lache = fin = 0; allumes = -1; Porte.fermerPaire(u, ""); if (!vers.ici()) Voisins.fermerPaire(vers.univers(), u, System.currentTimeMillis() + BAIL);
        Courant.de(l).toucher(n); l.playSound(null, cadre.coin(), SoundEvents.BEACON_DEACTIVATE, SoundSource.BLOCKS, .7f, 1.2f); dire(l, Programme.Sorte.PORTAIL_FERME);
    }
    /** En une ligne : ce qu'il fait, sa charge, sa destination. */
    static String dire(ServerLevel l, BlockPos p) { Courant c = Courant.de(l); c.aJour(l); var n = c.pupitre(p); if (n == null) return "Pas de cadre entier ici"; Portail q = n.portail; return (q.ouvert() ? "ouvert" : !q.charge0() ? "au repos" : !q.bloque.isEmpty() ? "arrêté (" + q.bloque + ")" : pleine(l, n) ? "prépare l'autre côté" : "se charge") + " · " + Math.round(100 * Courant.maintenant(n, l.getGameTime()) / n.reserve()) + " % · " + Math.round(-n.flux) + " W · vers " + (q.vers == null ? "rien" : Voisins.nom(q.vers)); }
    static void fermer(ServerLevel l, BlockPos p) { var n = Courant.de(l).pupitre(p); if (n != null) n.portail.fermer(l, n, true); }
    /** Vers une autre machine : son double là-bas suit ce bail, et sait quand il finira. */
    private void redire(ServerLevel l, Courant.Noeud n) { Voisins.doubler(vers, Adresse.ici(l, cadre.pied()), paire, System.currentTimeMillis() + BAIL, cadre.yaw(), new Voisins.Double(cadre.coin(), cadre.w(), cadre.h(), fin == 0 ? 0 : Math.max(1, fin - l.getGameTime()))); }
    static boolean tient(ServerLevel l, UUID u) { return l != null && Courant.de(l).tient(u) != null; }
    /** Quand ce portail se fermera, à l'heure du monde ; 0 : on n'en voit pas la fin. */
    static long fin(ServerLevel l, UUID u) { var n = l == null ? null : Courant.de(l).tient(u); return n == null ? 0 : n.portail.fin; }
    private void prevoir(ServerLevel l, Courant c, Courant.Noeud n) {
        long t = l.getGameTime(); if (t < revu && calculs == n.circuit.calculs) return; revu = t + 200; calculs = n.circuit.calculs; long avant = fin; double s = c.duree(l, n, 0); fin = s >= Courant.LONGTEMPS ? 0 : t + (long) (s * 20) + VACILLE;
        if (Math.abs(fin - avant) > 40 && !vers.ici()) redire(l, n);
    }
    /** À chaque tick, seulement pour les cadres de ce monde. */
    static void tour(ServerLevel l, Courant c) {
        if (c.portails.isEmpty()) return; long t = l.getGameTime();
        for (var n : List.copyOf(c.portails.values())) {
            Portail q = n.portail; if (n.energie > n.reserve()) { n.energie = n.reserve(); c.setDirty(); /* chargé du temps où il en fallait plus */ } if (!q.ouvert()) { if (q.charge0() && (q.prepa != null || t % 10 == Math.floorMod(n.pos.asLong(), 10))) q.avancer(l, c, n); continue; }
            if (n.circuit.courant) { if (q.lache != 0) { q.lache = 0; q.revu = 0; c.toucher(n); } q.prevoir(l, c, n); }
            else if (q.lache == 0) { q.lache = q.fin = t + VACILLE; c.setDirty(); if (!q.vers.ici()) q.redire(l, n); }
            else if (t >= q.lache && (t > q.lache + 60 || !dedans(l, q))) { q.fermer(l, n, false); continue; }   // jamais sur quelqu'un qui est dedans
            if (q.fin != 0 && q.fin - t < PALIT) q.montrer(l, n); if (!q.vers.ici() && t % 200 == Math.floorMod(n.pos.asLong(), 200)) q.redire(l, n);
        }
    }
    private static boolean dedans(ServerLevel l, Portail q) {
        if (plein(l, q.cadre.pied(), q.cadre)) return true; ServerLevel w = q.vers.ici() ? l.getServer().getLevel(q.vers.cle()) : null; BlockPos b = BlockPos.containing(q.vers.x(), 0, q.vers.z()); return w != null && w.hasChunkAt(b) && plein(w, Porte.arrivee(w, q.vers), q.cadre);
    }
    private static boolean plein(ServerLevel l, Vec3 v, Cadre k) { double a = k.w() / 2.0, x = k.large() ? a : .5, z = k.large() ? .5 : a; return !l.getEntitiesOfClass(Player.class, new AABB(v.x - x, v.y, v.z - z, v.x + x, v.y + k.h(), v.z + z)).isEmpty(); }

    // --- le commander : à la main, par la redstone, ou par ce qui est clipsé au cadre ------------------------------------------------
    static void redstone(ServerLevel l, BlockPos p) {
        for (var n : List.copyOf(Courant.de(l).portails.values())) if (n.portail.entier && n.portail.cadre.borde(p) && n.portail.cadre.charge(l)) {
            boolean s = false; for (BlockPos q : n.portail.cadre.blocs(l)) for (Direction d : Direction.values()) { BlockPos r = q.relative(d); s |= !(l.getBlockState(r).getBlock() instanceof CadreBlock) && l.getSignal(r, d) > 0; }
            if (s == n.portail.signal) continue; n.portail.signal = s; Courant.de(l).setDirty(); if (s) n.portail.presser(l, n, true); else n.portail.fermer(l, n, true);
        }
    }
    static void signal(ServerLevel l, BlockPos p, boolean s) { var n = Courant.de(l).pupitre(p); if (n != null) n.portail.presser(l, n, s); }
    /** v : ouvrir, fermer, ou null : l'autre. Ouvrir : il se charge pour la dernière destination choisie ; pendant ce temps, rappuyer ne change rien. Sans destination, ou si elle est refusée, il le dit d'un son. */
    void presser(ServerLevel l, Courant.Noeud n, Boolean v) {
        if (v == null ? ouvert() : !v) { fermer(l, n, true); return; } if (ouvert() || charge0() && bloque.isEmpty()) return;
        if (vers == null || choisir(l, Courant.de(l), n, vers) != null) l.playSound(null, cadre.coin(), SoundEvents.BEACON_DEACTIVATE, SoundSource.BLOCKS, .5f, .6f);
    }
    /** Un signal vient de parcourir ces pièces : bouton, badge, radio, micro, programme… S'il y a un cadre ou un pupitre parmi elles, il obéit. */
    static void commande(List<CadreBE.Noeud> g, Boolean v, int ticks) {
        Set<Courant.Noeud> faits = null; boolean dure = false; for (var x : g) { if (!x.p().pose.id().equals(Catalogue.CADRE)) { var r = Univers.role(x.p().pose.id()); if (r == null || !r.portail()) continue; }
            if (!(x.be().getLevel() instanceof ServerLevel l)) return; long t = l.getGameTime(); if (ticks > 0) { dure |= x.p().entendu > t; x.p().entendu = Math.max(x.p().entendu, t + ticks); } var n = Courant.de(l).pupitre(x.be().getBlockPos()); if (n == null) continue; if (faits == null) faits = new HashSet<>(); faits.add(n); }
        if (faits != null && !dure) for (var n : faits) n.portail.presser((ServerLevel) g.get(0).be().getLevel(), n, v);   // un signal qui commence, pas un qui dure
    }
    /** Le portail au bout des connecteurs de ce bion, ou null. */
    static Courant.Noeud de(CadreBE b, Posee p) { if (!(b.getLevel() instanceof ServerLevel l)) return null; for (var x : b.relies(p)) { var r = Univers.role(x.p().pose.id()); if (x.p().pose.id().equals(Catalogue.CADRE) || r != null && r.portail()) { var n = Courant.de(l).pupitre(x.be().getBlockPos()); if (n != null) return n; } } return null; }
    /** Ce qu'un programme peut en savoir : 0 fermé, 1 ouvert, 2 chargé, 3 ouvert vers ce monde-ci, 4 vers un autre monde, 5 vers une autre machine, 6 se charge, 7 chargé, il attend l'autre côté ; et là où il ira une fois ouvert : 8 ce monde-ci, 9 un autre monde, 10 une autre machine. */
    boolean etat(ServerLevel l, Courant.Noeud n, int q) { return switch (q) { case 0 -> !ouvert(); case 1 -> ouvert(); case 2 -> ouvert() || pleine(l, n); case 3 -> ouvert() && ou(l) == 0; case 4 -> ouvert() && ou(l) == 1; case 5 -> ouvert() && ou(l) == 2; case 6 -> charge0() && !pleine(l, n); case 7 -> charge0() && pleine(l, n); default -> charge0() && ou(l) == q - 8; }; }
    /** 0 ce monde-ci, 1 un autre monde, 2 une autre machine. */ private int ou(ServerLevel l) { return !vers.ici() ? 2 : vers.dimension().equals(Acces.nom(l)) ? 0 : 1; }
    /** Tout ce qui est clipsé à ce cadre, une fois. */
    private List<CadreBE.Noeud> clipses(ServerLevel l) {
        List<CadreBE.Noeud> r = new ArrayList<>(); if (!cadre.charge(l)) return r; Set<Posee> vus = Collections.newSetFromMap(new IdentityHashMap<>());
        for (BlockPos q : cadre.blocs(l)) if (l.getBlockEntity(q) instanceof CadreBE b && !vus.contains(b.poses().get(0))) for (var x : b.relies(b.poses().get(0))) if (vus.add(x.p()) && !x.p().pose.id().equals(Catalogue.CADRE)) r.add(x); return r;
    }
    void dire(ServerLevel l, Programme.Sorte s) { for (var x : clipses(l)) Programme.evenement(x.be(), x.p(), s, 0); }
    static void passe(ServerLevel l, UUID u) { var n = l == null ? null : Courant.de(l).tient(u); if (n != null) n.portail.dire(l, Programme.Sorte.PORTAIL_PASSE); }
    /** Ce qui est clipsé à ces blocs a changé : les matrices sont à relire. */
    static void monte(ServerLevel l, Collection<BlockPos> blocs) { var c = Courant.de(l); if (!c.portails.isEmpty()) for (var n : c.portails.values()) for (BlockPos p : blocs) if (n.portail.cadre.borde(p)) { n.portail.vu = ""; n.portail.afficher(l, n); break; } }

    // --- une matrice clipsée au cadre ------------------------------------------------------------------------------------------
    /** Ouvert, elle montre où il mène ; en charge, le même dessin se remplit de bas en haut ; sans destination, sa réserve. Un dessin fait à la main reste. */
    private void afficher(ServerLevel l, Courant.Noeud n) {
        if (!entier) return; int k = (int) (Courant.maintenant(n, l.getGameTime()) / n.reserve() * 8 + 1e-6); boolean va = ouvert() || charge0(); String c = va ? vers.univers() + vers.dimension() + (ouvert() ? "" : " " + k) : "" + k; if (c.equals(vu)) return; vu = c; Set<CadreBE> changes = new LinkedHashSet<>();
        for (var x : clipses(l)) { int t = x.p().pose.bion().leds(); CompoundTag r = x.p().reglage; if (t == 0 || r.contains("dessin") && !r.contains("auto")) continue; r.putByteArray("dessin", image(t, k)); if (!r.contains("auto")) { r.putBoolean("auto", true); x.p().bascule = true; } changes.add(x.be()); }
        for (CadreBE b : changes) b.rafraichir();
    }
    private static final String[] MONDE = {"...##...", "..####..", ".######.", "..####..", ".######.", "########", "...##...", "...##..."}, NETHER = {"...#....", "..##....", "..###.#.", ".####.#.", ".######.", "########", ".######.", "..####.."}, END = {"..####..", ".#....#.", "#..##..#", "#.####.#", "#.####.#", "#..##..#", ".#....#.", "..####.."}, LOIN = {"...##...", "..####..", ".######.", "########", "...##...", "...##...", "...##...", "...##..."};
    private byte[] image(int t, int k) {
        byte[] d = new byte[t * t]; int e = t / 8; String[] m = !ouvert() && !charge0() ? null : !vers.ici() ? LOIN : switch (vers.dimension()) { case "minecraft:the_nether" -> NETHER; case "minecraft:the_end" -> END; case "minecraft:overworld" -> MONDE; default -> LOIN; }; int c = m == null ? 0x0B : m == NETHER ? 0x34 : m == END ? 0x23 : m == MONDE ? 0x0C : 0x3C;
        for (int i = 0; i < d.length; i++) if (m == null ? i / t / e >= 8 - k : m[i / t / e].charAt(i % t / e) == '#') { boolean vif = m == null || ouvert() || i / t / e >= 8 - k; d[i] = (byte) (t == Dessin.COULEURS ? vif ? c : c >> 1 & 0x15 : vif || (i / t + i % t) % 2 == 0 ? 0x30 : 0); } return d;
    }
    /** Emporté par un déménagement : le cadre se remonte là-bas, avec sa réserve et sa destination. */
    static void demenager(ServerLevel l, BlockPos p, double energie, CompoundTag t) { change(l, p); var n = Courant.de(l).pupitre(p); if (n == null) return; Portail v = new Portail(); v.lire(t); n.portail.heriter(v); Courant.de(l).remplir(l, n, energie); }
    /** Reprise en main, une matrice oublie ce que le portail lui faisait montrer. */
    static void effacer(Posee p) { if (p.reglage.contains("auto")) { p.reglage.remove("auto"); p.reglage.remove("dessin"); } }

    // --- son écran : le même, qu'on touche le cadre ou le pupitre ------------------------------------------------------------------
    static void montrer(ServerPlayer j, BlockPos p, String mot) {
        ServerLevel l = j.serverLevel(); Courant c = Courant.de(l); var n = c.pupitre(p); if (n == null || !n.portail.entier) { if (Cadre.bloc(l, p)) change(l, p); else reveiller(l, p); n = c.pupitre(p); }
        if (n == null || !n.portail.entier) { manque(j, n == null ? p : n.portail.cadre.bord().stream().filter(q -> Cadre.bloc(l, q)).findFirst().orElse(p)); return; }
        c.aJour(l); Portail q = n.portail; String non = q.ouvert() ? "" : !q.bloque.isEmpty() ? q.bloque : q.refus(l, n, q.charge0() ? q.vers : null); int etat = q.ouvert() ? 3 : !q.charge0() ? 0 : pleine(l, n) ? 2 : 1; long t = l.getGameTime(); int ici = (int) q.watts(true), loin = (int) q.watts(false);
        PacketDistributor.sendToPlayer(j, new Reseau.PortailVu(p, (int) Courant.maintenant(n, t), (int) n.reserve(), (int) Math.round(-n.flux), (int) (n.circuit.capacite - n.circuit.demande), ici, loin, q.crans(), q.ouvert() ? q.fin == 0 ? -1 : (int) Math.max(0, (q.fin - t) / 20) : tenir(c.duree(l, n, ici)), tenir(c.duree(l, n, loin)),
            q.ouvert(), !n.circuit.courant && (q.ouvert() || q.charge0()), etat, q.vers == null ? new Adresse("?", "x", 0, 0, 0, "") : q.vers, q.vers == null ? "" : Voisins.nom(q.vers), mot.isEmpty() && non != null ? non : mot, TabletteItem.lieux(j, Acces.SIMPLE)));
    }
    private static int tenir(double s) { return s >= Courant.LONGTEMPS ? -1 : (int) s; }
    /** Pas de portail ici : une phrase, et une lueur à chaque place vide. */
    private static void manque(ServerPlayer j, BlockPos p) {
        if (!Cadre.bloc(j.level(), p)) { j.displayClientMessage(Component.literal("Il lui faut un cadre entier, à " + PORTEE + " blocs au plus"), true); return; } var m = Cadre.manque(j.level(), p); j.displayClientMessage(Component.literal(m.mot()), true);
        for (BlockPos q : m.places()) j.serverLevel().sendParticles(j, new DustParticleOptions(new org.joml.Vector3f(.16f, .71f, .78f), 2), true, q.getX() + .5, q.getY() + .5, q.getZ() + .5, 14, .22, .22, .22, 0);
    }
    static void geste(ServerPlayer j, Reseau.PortailGeste g) {
        if (!j.level().isLoaded(g.pos()) || !j.canInteractWithBlock(g.pos(), 2) || !j.mayBuild() || Courant.de(j.serverLevel()).pupitre(g.pos()) == null) return; String mot = "";
        if (g.quoi() == 1) { mot = ouvrir(j.serverLevel(), g.pos(), g.vers()); if (mot == null) { mot = ""; Courant.de(j.serverLevel()).pupitre(g.pos()).portail.choisir(j); } } else if (g.quoi() == 2) fermer(j.serverLevel(), g.pos());
        montrer(j, g.pos(), mot);
    }

    CompoundTag ecrire() { CompoundTag t = cadre == null ? new CompoundTag() : cadre.ecrire(); if (paire != null) t.putUUID("paire", paire); if (qui != null) t.putUUID("qui", qui); if (vers != null) Adresse.CODEC.encodeStart(NbtOps.INSTANCE, vers).ifSuccess(x -> t.put("vers", x)); t.putBoolean("entier", entier); t.putBoolean("voulu", voulu); t.putBoolean("perdu", perdu); t.putBoolean("signal", signal); t.putLong("lache", lache); t.putLong("fin", fin); return t; }
    void lire(CompoundTag t) { vers = Adresse.CODEC.parse(NbtOps.INSTANCE, t.get("vers")).result().orElse(null); cadre = Cadre.lire(t); entier = t.getBoolean("entier"); voulu = t.getBoolean("voulu"); signal = t.getBoolean("signal"); qui = t.hasUUID("qui") ? t.getUUID("qui") : null; lache = t.getLong("lache"); fin = t.getLong("fin"); perdu = !t.contains("perdu") || t.getBoolean("perdu"); paire = cadre != null && vers != null && t.hasUUID("paire") ? t.getUUID("paire") : null; }
}
