package nexus;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.*;
import net.minecraft.world.phys.*;

/** Les bions radio et infrarouge chargés de chaque dimension : un registre, pas une recherche dans le monde. */
final class Radio {
    static final int PORTEE = 128;
    private static final Map<ResourceKey<Level>, Set<BlockPos>> PAR_MONDE = new HashMap<>();
    static boolean concerne(CadreBE b) { return b.a("bion_radio") || b.a("bion_ir") || (b.ecoute() & 16) != 0; }
    static void entrer(ServerLevel l, BlockPos p) { PAR_MONDE.computeIfAbsent(l.dimension(), k -> new HashSet<>()).add(p.immutable()); }
    static void sortir(ServerLevel l, BlockPos p) { var s = PAR_MONDE.get(l.dimension()); if (s != null) s.remove(p); }
    static void vider() { PAR_MONDE.clear(); }
    /** Un groupe qui contient une radio émet ; ceux qui reçoivent s'allument mais ne réémettent pas (pas de boucle). */
    static void emettre(ServerLevel l, List<CadreBE.Noeud> de, int ticks) {
        Set<BlockPos> tous = PAR_MONDE.get(l.dimension());
        if (tous == null || tous.isEmpty()) return;
        BlockPos ant = null; List<CadreBE.Noeud> yeux = new ArrayList<>(); Set<Posee> faits = new HashSet<>();
        for (var n : de) { faits.add(n.p()); if (n.p().pose.id().equals("bion_radio")) ant = n.be().getBlockPos(); if (n.p().pose.id().equals("bion_ir")) yeux.add(n); }
        if (!yeux.isEmpty()) eclairer(l, yeux, List.copyOf(tous), faits, ticks);
        if (ant == null) return;
        // un cubion sur tuyau qui a une radio dedans : le signal le fait partir ou s'arrêter
        for (CubionTuyau c : l.getEntitiesOfClass(CubionTuyau.class, new net.minecraft.world.phys.AABB(ant).inflate(PORTEE), CubionTuyau::radio)) c.basculer();
        for (BlockPos p : List.copyOf(tous)) {
            if (!p.closerThan(ant, PORTEE) || !l.isLoaded(p) || !(l.getBlockEntity(p) instanceof CadreBE r)) continue;
            for (Posee q : List.copyOf(r.poses())) if (q.pose.id().equals("bion_radio") && !faits.contains(q)) { var g = r.relies(q); for (var n : g) faits.add(n.p()); CadreBE.allumer(g, ticks); }
        }
        recevoir(l, ant, null, 1);   // les bions radio du catalogue sont sur le canal 1
        // couverte par une antenne, elle parle aussi à toutes les radios de ce réseau, aussi loin qu'il aille
        int reseau = Toile.chemin(l, Vec3.atCenterOf(ant)).reseau(); if (reseau < 0) return;
        partout((w, r) -> { if (Toile.chemin(w, Vec3.atCenterOf(r.getBlockPos())).reseau() == reseau) for (Posee q : List.copyOf(r.poses())) if (q.pose.id().equals("bion_radio") && !faits.contains(q)) { var g = r.relies(q); for (var n : g) faits.add(n.p()); CadreBE.allumer(g, ticks); } }, l.getServer());
    }
    /** Un bion inventé émet sur ce canal : ceux qui l'écoutent à 128 blocs se réveillent. Le canal 1 est aussi celui des bions radio. */
    static void canal(ServerLevel l, BlockPos ou, Posee de, int canal) {
        recevoir(l, ou, de, canal); Set<BlockPos> tous = PAR_MONDE.get(l.dimension()); if (canal != 1 || tous == null) return; Set<Posee> faits = new HashSet<>();
        for (BlockPos p : List.copyOf(tous)) if (p.closerThan(ou, PORTEE) && l.isLoaded(p) && l.getBlockEntity(p) instanceof CadreBE r) for (Posee q : List.copyOf(r.poses())) if (q.pose.id().equals("bion_radio") && !faits.contains(q)) { var g = r.relies(q); for (var n : g) faits.add(n.p()); CadreBE.allumer(g, 40); }
    }
    private static void recevoir(ServerLevel l, BlockPos ou, Posee sauf, int canal) {
        Set<BlockPos> tous = PAR_MONDE.get(l.dimension()); if (tous == null) return;
        for (BlockPos p : tous) if (p.closerThan(ou, PORTEE) && l.isLoaded(p) && l.getBlockEntity(p) instanceof CadreBE r && (r.ecoute() & 16) != 0) for (Posee q : r.poses()) if (q != sauf) Programme.evenement(r, q, Programme.Sorte.RECOIT, canal);
    }
    static void partout(java.util.function.BiConsumer<ServerLevel, CadreBE> f, net.minecraft.server.MinecraftServer s) { for (var e : PAR_MONDE.entrySet()) { ServerLevel l = s.getLevel(e.getKey()); if (l != null) for (BlockPos p : List.copyOf(e.getValue())) if (l.isLoaded(p) && l.getBlockEntity(p) instanceof CadreBE b && b.a("bion_radio")) f.accept(l, b); } }
    static final int VUE = 16;
    private static Vec3 ou(CadreBE b, Posee p) { return p.pose.boite().getCenter().add(Vec3.atLowerCornerOf(b.getBlockPos())); }
    /** L'infrarouge part droit devant (35° de chaque côté) et s'arrête au premier mur. Il passe à travers le verre. */
    private static void eclairer(ServerLevel l, List<CadreBE.Noeud> yeux, List<BlockPos> tous, Set<Posee> faits, int ticks) {
        for (var o : yeux) {
            Vec3 a = ou(o.be(), o.p()), vers = Vec3.atLowerCornerOf(o.p().pose.dir().getNormal());
            for (BlockPos p : tous) {
                if (!p.closerThan(o.be().getBlockPos(), VUE + 1) || !l.isLoaded(p) || !(l.getBlockEntity(p) instanceof CadreBE r)) continue;
                for (Posee q : List.copyOf(r.poses())) if (q.pose.id().equals("bion_ir") && !faits.contains(q)) {
                    Vec3 b = ou(r, q), d = b.subtract(a); double n = d.length(); if (n > VUE || n < 1e-3 || d.dot(vers) < .819 * n) continue;
                    if (l.isBlockInLine(new ClipBlockStateContext(a, b, s -> s.canOcclude() && !(s.getBlock() instanceof CadreBlock))).getType() != HitResult.Type.MISS) continue;
                    var g = r.relies(q); for (var m : g) faits.add(m.p()); CadreBE.allumer(g, ticks);
                }
            }
        }
    }
    private Radio() {}
}
