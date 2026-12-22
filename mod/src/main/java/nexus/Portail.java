package nexus;

import com.google.gson.JsonObject;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.nbt.*;
import net.minecraft.server.level.*;
import net.minecraft.sounds.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Le portail normal : un anneau de 12 segments et son pupitre, branché au réseau (Courant). Sa réserve se remplit avec ce que le réseau a de trop,
 * un segment s'allume à chaque douzième. L'ouvrir vide la réserve ; le tenir ouvert consomme sans arrêt, plus cher vers une autre machine.
 * Plus de courant : il vacille, puis se ferme avec son double. C'est le pupitre qui décide, même quand personne n'est là : les deux portes ne font que le suivre.
 */
public final class Portail {
    /** Ce que coûte un portail ici : `portail` dans univers.json. Joules, puis watts. */
    record Regle(int reserve, int charge, int ici, int ailleurs) {
        static final Regle BASE = new Regle(100_000, 1000, 150, 400);
        static Regle lire(JsonObject u) {
            if (!u.has("portail")) return BASE; JsonObject o = u.getAsJsonObject("portail"); Regle r = new Regle(n(o, "reserve", BASE.reserve), n(o, "charge", BASE.charge), n(o, "ici", BASE.ici), n(o, "ailleurs", BASE.ailleurs));
            if (r.reserve < 1200 || r.charge < 1 || r.ici < 0 || r.ailleurs < 0 || Math.max(r.reserve, Math.max(r.charge, Math.max(r.ici, r.ailleurs))) > 100_000_000) throw new IllegalStateException("portail : reserve (1200 J au moins), charge, ici, ailleurs, en nombres raisonnables"); return r;
        }
        private static int n(JsonObject o, String k, int d) { return o.has(k) ? o.get(k).getAsInt() : d; }
    }
    static volatile Regle regle = Regle.BASE;
    /** Du pupitre à l'anneau ; rayon du passage ; vacille ; bail d'un double chez le voisin (ms). */
    static final int PORTEE = 8, VACILLE = 100, BAIL = 60_000; public static final float RAYON = 1.5f;

    /** Le numéro partagé par la porte et son double ; null = fermé. */ UUID paire;
    /** La dernière destination : la redstone y rouvre. */ Adresse vers;
    /** Le bas du passage, au milieu, et si l'anneau est dans le plan est-ouest ; null = pas d'anneau. */ BlockPos pied; boolean large;
    /** Heure du monde où il lâche, 0 = tout va bien. */ long lache;
    private int allumes = -1;
    boolean ouvert() { return paire != null; }
    double demande() { return !ouvert() ? 0 : vers.ici() ? regle.ici : regle.ailleurs; }
    static Vec3 bas(BlockPos p) { return new Vec3(p.getX() + .5, p.getY(), p.getZ() + .5); }

    // --- l'anneau ----------------------------------------------------------------------------------------------------------
    /** Les 12 places, en partant du bas et en tournant : (côté, hauteur) autour du milieu. */
    static final int[][] TOUR = {{0, -2}, {1, -2}, {2, -1}, {2, 0}, {2, 1}, {1, 2}, {0, 2}, {-1, 2}, {-2, 1}, {-2, 0}, {-2, -1}, {-1, -2}};
    static BlockPos place(BlockPos pied, boolean large, int i) { return pied.offset(large ? TOUR[i][0] : 0, TOUR[i][1] + 1, large ? 0 : TOUR[i][0]); }
    static boolean complet(Level l, BlockPos pied, boolean large) { for (int i = 0; i < 12; i++) if (!l.isLoaded(place(pied, large, i)) || !l.getBlockState(place(pied, large, i)).is(Registre.ANNEAU.get())) return false; return true; }
    /** Rien de dur dans le passage. */
    private static boolean degage(Level l, BlockPos pied, boolean large) { for (int a = -1; a <= 1; a++) for (int b = 0; b < 3; b++) { BlockPos p = pied.offset(large ? a : 0, b, large ? 0 : a); if (!l.getBlockState(p).getCollisionShape(l, p).isEmpty()) return false; } return true; }
    /** L'anneau entier le plus proche du pupitre, ou rien. */
    private boolean chercher(ServerLevel l, BlockPos p) {
        if (pied != null && (!l.isLoaded(pied) || complet(l, pied, large))) return true;
        pied = null; double pres = Double.MAX_VALUE;
        for (BlockPos q : BlockPos.betweenClosed(p.offset(-PORTEE, -4, -PORTEE), p.offset(PORTEE, 4, PORTEE))) if (l.isLoaded(q) && l.getBlockState(q).is(Registre.ANNEAU.get())) for (boolean x : new boolean[]{true, false}) {
            double d = q.distSqr(p); if (d < pres && complet(l, q.above(), x)) { pres = d; pied = q.above().immutable(); large = x; }
        }
        allumes = -1; return pied != null;
    }
    /** Un segment posé ou retiré : son dessin suit, et les pupitres proches regardent leur anneau. */
    static void segment(ServerLevel l, BlockPos p) {
        for (int i = 0; i < 12; i++) for (boolean x : new boolean[]{true, false}) { BlockPos pied = p.subtract(place(BlockPos.ZERO, x, i)); if (complet(l, pied, x)) for (int k = 0; k < 12; k++) { BlockPos q = place(pied, x, k); BlockState s = l.getBlockState(q), n = s.setValue(AnneauBlock.PLACE, k + 1).setValue(AnneauBlock.LARGE, x); if (s != n) l.setBlock(q, n, 2); } }
        Courant c = Courant.de(l); for (var n : List.copyOf(c.portails.values())) if (n.pos.closerThan(p, PORTEE + 8)) { n.portail.verifier(l, n); c.toucher(n); }
    }
    static void defaire(ServerLevel l, BlockPos p, BlockState s) {
        int i = s.getValue(AnneauBlock.PLACE); if (i > 0) { boolean x = s.getValue(AnneauBlock.LARGE); BlockPos pied = p.subtract(place(BlockPos.ZERO, x, i - 1)); for (int k = 0; k < 12; k++) { BlockPos q = place(pied, x, k); if (l.isLoaded(q) && l.getBlockState(q).is(Registre.ANNEAU.get())) l.setBlock(q, l.getBlockState(q).setValue(AnneauBlock.PLACE, 0).setValue(AnneauBlock.ALLUME, false), 2); } }
        segment(l, p);
    }
    private void verifier(ServerLevel l, Courant.Noeud n) { boolean la = chercher(l, n.pos); if (!la && ouvert()) fermer(l, n); }
    /** Les segments allumés : la jauge, c'est l'anneau. */
    void montrer(ServerLevel l, Courant.Noeud n) {
        if (pied == null && !chercher(l, n.pos)) return; boolean vacille = ouvert() && !n.circuit.courant;
        int k = vacille ? 0 : ouvert() ? 12 : (int) (n.energie / n.reserve() * 12 + 1e-6); if (k == allumes && !ouvert() || !l.isLoaded(pied) || !complet(l, pied, large)) return;
        allumes = k; for (int i = 0; i < 12; i++) { BlockPos q = place(pied, large, i); BlockState s = l.getBlockState(q); if (s.getValue(AnneauBlock.ALLUME) != i < k) l.setBlock(q, s.setValue(AnneauBlock.ALLUME, i < k), 2); }
    }

    // --- ouvrir, tenir, fermer -----------------------------------------------------------------------------------------------
    /** La phrase à montrer, ou null si ça peut s'ouvrir. */
    String refus(ServerLevel l, Courant.Noeud n, Adresse a) {
        if (!chercher(l, n.pos)) return "Il manque l'anneau : 12 segments en rond, à " + PORTEE + " blocs au plus";
        if (a != null) { String non = Porte.refus(l, Acces.SIMPLE, a); if (non != null) return non; }
        if (!degage(l, pied, large)) return "Quelque chose bouche l'anneau";
        if (n.circuit.saute) return "Le réseau a disjoncté"; if (!n.circuit.courant) return "Pas de courant";
        if (Courant.maintenant(n, l.getGameTime()) < n.reserve() - 2 * Courant.PEU) return "L'anneau se charge encore";
        if (a != null) { double w = a.ici() ? regle.ici : regle.ailleurs, reste = n.circuit.capacite - n.circuit.demande; if (w > reste) return "Il faut " + (int) w + " W pour le tenir ouvert, il en reste " + (int) Math.max(0, reste); }
        return null;
    }
    static String ouvrir(ServerLevel l, BlockPos p, Adresse a) {
        Courant c = Courant.de(l); c.aJour(l); var n = c.noeud(p); if (n == null || n.portail == null) return "Il n'y a plus de pupitre"; Portail q = n.portail; if (q.ouvert()) return "Déjà ouvert";
        String non = q.refus(l, n, a); if (non != null) return non;
        UUID u = UUID.randomUUID(); float yaw = q.large ? 0 : 90; Vec3 ou = bas(q.pied); q.paire = u; q.vers = a; q.lache = 0; Porte s = Porte.portail(l, ou, yaw, a, u, p, true, 0); if (s == null) { q.paire = null; return "Rien ne s'allume ici"; }
        n.energie = 0; n.flux = 0; c.toucher(n); Adresse retour = Adresse.ici(l, ou);
        if (!a.ici()) Voisins.doubler(a, retour, u, System.currentTimeMillis() + BAIL, yaw, p); else { ServerLevel w = l.getServer().getLevel(a.cle()); Porte.portail(w, Porte.arrivee(w, a), yaw, retour, u, p, false, 0); }
        l.playSound(null, p, SoundEvents.BEACON_ACTIVATE, SoundSource.BLOCKS, .7f, 1.3f); return null;
    }
    void fermer(ServerLevel l, Courant.Noeud n) {
        if (!ouvert()) return; UUID u = paire; paire = null; lache = 0; allumes = -1; Porte.fermerPaire(u, ""); if (!vers.ici()) Voisins.fermerPaire(vers.univers(), u, System.currentTimeMillis() + BAIL);
        Courant.de(l).toucher(n); l.playSound(null, n.pos, SoundEvents.BEACON_DEACTIVATE, SoundSource.BLOCKS, .7f, 1.2f);
    }
    static void fermer(ServerLevel l, BlockPos p) { var n = Courant.de(l).noeud(p); if (n != null && n.portail != null) n.portail.fermer(l, n); }
    /** La redstone : le signal monte, il ouvre vers la dernière destination ; il descend, il ferme. */
    static void signal(ServerLevel l, BlockPos p, boolean s) { var n = Courant.de(l).noeud(p); if (n == null || n.portail == null) return; if (!s) n.portail.fermer(l, n); else if (n.portail.vers != null) ouvrir(l, p, n.portail.vers); }
    /** Ce pupitre tient-il encore cette paire ? Vrai même là où rien n'est chargé. */
    static boolean tient(ServerLevel l, BlockPos p, UUID u) { if (l == null) return false; var n = Courant.de(l).noeud(p); return n != null && n.portail != null && u.equals(n.portail.paire); }
    static boolean faiblit(ServerLevel l, BlockPos p) { if (l == null) return false; var n = Courant.de(l).noeud(p); return n != null && n.portail != null && n.portail.ouvert() && !n.circuit.courant; }
    /** À chaque tick, seulement pour les portails ouverts. */
    static void tour(ServerLevel l, Courant c) {
        if (c.portails.isEmpty()) return; long t = l.getGameTime();
        for (var n : List.copyOf(c.portails.values())) {
            Portail q = n.portail; if (!q.ouvert()) continue;
            if (n.circuit.courant) { if (q.lache != 0) { q.lache = 0; c.toucher(n); } }
            else if (q.lache == 0) { q.lache = t + VACILLE; c.setDirty(); }
            else if (t >= q.lache && (t > q.lache + 60 || !dedans(l, q))) { q.fermer(l, n); continue; }   // jamais sur quelqu'un qui est dedans
            if (!q.vers.ici() && t % 200 == Math.floorMod(n.pos.asLong(), 200)) Voisins.doubler(q.vers, Adresse.ici(l, bas(q.pied)), q.paire, System.currentTimeMillis() + BAIL, q.large ? 0 : 90, n.pos);
        }
    }
    private static boolean dedans(ServerLevel l, Portail q) {
        if (plein(l, bas(q.pied))) return true; ServerLevel w = q.vers.ici() ? l.getServer().getLevel(q.vers.cle()) : null; BlockPos b = BlockPos.containing(q.vers.x(), 0, q.vers.z()); return w != null && w.hasChunkAt(b) && plein(w, Porte.arrivee(w, q.vers));
    }
    private static boolean plein(ServerLevel l, Vec3 v) { return !l.getEntitiesOfClass(net.minecraft.world.entity.player.Player.class, new AABB(v, v).inflate(1.3, 0, 1.3).expandTowards(0, 3, 0)).isEmpty(); }

    // --- le pupitre ----------------------------------------------------------------------------------------------------------
    static void montrer(ServerPlayer j, BlockPos p, String mot) {
        ServerLevel l = j.serverLevel(); Courant c = Courant.de(l); var n = c.noeud(p); if (n == null || n.portail == null) return; c.aJour(l); Portail q = n.portail; String non = q.ouvert() ? "" : q.refus(l, n, null);
        PacketDistributor.sendToPlayer(j, new Reseau.PortailVu(p, (int) Courant.maintenant(n, l.getGameTime()), (int) n.reserve(), (int) Math.round(-n.flux), (int) (n.circuit.capacite - n.circuit.demande), regle.ici, regle.ailleurs, q.ouvert(), q.ouvert() && !n.circuit.courant, q.vers == null ? "" : Voisins.nom(q.vers), mot.isEmpty() && non != null ? non : mot, TabletteItem.lieux(j, Acces.SIMPLE)));
    }
    static void geste(ServerPlayer j, Reseau.PortailGeste g) {
        if (!j.level().isLoaded(g.pos()) || !j.canInteractWithBlock(g.pos(), 2) || !j.mayBuild() || !(j.level().getBlockState(g.pos()).getBlock() instanceof ElecBlock b) || b.genre != Courant.Genre.PORTAIL) return; String mot = "";
        if (g.quoi() == 1) { mot = ouvrir(j.serverLevel(), g.pos(), g.vers()); if (mot == null) mot = ""; } else if (g.quoi() == 2) fermer(j.serverLevel(), g.pos());
        montrer(j, g.pos(), mot);
    }

    CompoundTag ecrire() { CompoundTag t = new CompoundTag(); if (paire != null) t.putUUID("paire", paire); if (vers != null) Adresse.CODEC.encodeStart(NbtOps.INSTANCE, vers).ifSuccess(x -> t.put("vers", x)); if (pied != null) t.putLong("pied", pied.asLong()); t.putBoolean("large", large); t.putLong("lache", lache); return t; }
    void lire(CompoundTag t) { vers = Adresse.CODEC.parse(NbtOps.INSTANCE, t.get("vers")).result().orElse(null); paire = vers != null && t.hasUUID("paire") ? t.getUUID("paire") : null; pied = t.contains("pied") ? BlockPos.of(t.getLong("pied")) : null; large = t.getBoolean("large"); lache = t.getLong("lache"); if (pied == null) paire = null; }
}
