package nexus.client;

import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import nexus.Porte;
import nexus.client.aisance.Aisance;
import qouteall.imm_ptl.core.*;
import qouteall.imm_ptl.core.portal.Portal;
import qouteall.imm_ptl.core.render.context_management.PortalRendering;
import qouteall.imm_ptl.core.render.renderer.PortalRenderer;

/**
 * Quelles portes montrent leur monde en direct (docs/PORTES.md). Chacune coûte un monde dessiné de plus : le profil dit combien (Aisance.portes), et il en reste moins quand l'image ralentit.
 * Les plus proches d'abord, celles qu'on voit par une porte comptent leur chemin entier ; la plus proche de toutes reste toujours ouverte. Une faille passe avant : on vient de la demander. Les autres gardent leur tourbillon : c'est l'image allégée.
 */
public final class Vues {
    private static final int LOIN = 48, DEDANS = 28; private record Cle(Level l, long x, long y, long z) {}
    private static Set<Cle> direct = Set.of(); private static ClientLevel monde; private static int tour;
    private static Cle cle(Level l, Vec3 p) { return new Cle(l, Math.round(p.x * 4), Math.round(p.y * 4), Math.round(p.z * 4)); }
    private static Vec3 milieu(Porte p) { return p.position().add(0, p.milieu(), 0); }
    private static void choisir(ClientLevel ici) {
        monde = ici; Vec3 o = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition(); Map<Cle, Double> l = new HashMap<>();
        for (Porte p : Ailleurs.portes()) if (p.level() == ici && p.distanceToSqr(o) < 96 * 96) l.merge(cle(ici, milieu(p)), milieu(p).distanceTo(o) - (p.faille() && p.etat() != 2 ? 8 : 0), Math::min);
        if (Ouvertures.LA) Vrai.compter(ici, o, l); Set<Cle> avant = direct; direct = new HashSet<>(l.entrySet().stream().sorted(Comparator.comparingDouble(e -> e.getValue() - (avant.contains(e.getKey()) ? 2 : 0))).limit(Aisance.portes()).map(Map.Entry::getKey).toList());
    }
    private static boolean compte(Level l, Vec3 p) { ClientLevel ici = Minecraft.getInstance().player == null ? null : (ClientLevel) Minecraft.getInstance().player.level(); if (ici != null && ici != monde) choisir(ici); return direct.contains(cle(l, p)); }
    /** Cette porte à scène a-t-elle sa place parmi celles en direct ? */ static boolean scene(Porte p) { return compte(p.level(), milieu(p)); }
    static boolean compteDans(Porte p) { return compte(p.level(), milieu(p)); }
    /** Voit-on l'autre monde dans ce cadre, dans l'image qu'on dessine en ce moment ? Sinon, son tourbillon. */
    static boolean voit(Porte p) { if (!p.voit()) return false; if (p.montre) return true; return !Ouvertures.LA || compte(p.level(), milieu(p)) && Vrai.encore(); }

    private static final class Vrai {
        static void compter(ClientLevel ici, Vec3 o, Map<Cle, Double> l) {
            if (!ClientWorldLoader.getIsInitialized()) return;
            for (Portal p : IPMcHelper.getNearbyPortalList(ici, o, LOIN, Vrai::notre)) {
                double d = p.getOriginPos().distanceTo(o); l.merge(cle(ici, p.getOriginPos()), d, Math::min); Vec3 la = p.getDestPos(); ClientLevel w = ClientWorldLoader.getOptionalWorld(p.getDestDim()); if (w == null) continue;
                // vue par une porte : plus loin que toutes celles d'ici à la même distance
                for (Portal q : IPMcHelper.getNearbyPortalList(w, la, DEDANS, Vrai::notre)) if (q.getOriginPos().distanceToSqr(la) > .36) { l.merge(cle(w, q.getOriginPos()), d + q.getOriginPos().distanceTo(la) + 8, Math::min); if (PortalRendering.getMaxPortalLayer() > 1 && !PortalRendering.isRendering()) ClientWorldLoader.getWorld(q.getDestDim()); }
                for (Porte q : Ailleurs.portes()) if (q.level() == w && milieu(q).distanceToSqr(la) < DEDANS * DEDANS) l.merge(cle(w, milieu(q)), d + milieu(q).distanceTo(la) + 8, Math::min);
            }
        }
        static boolean notre(Portal p) { return "nexus".equals(p.portalTag) && p.isPortalValid(); }
        /** Reste-t-il un étage pour dessiner derrière cette porte ? */ static boolean encore() { return PortalRendering.getPortalLayer() < PortalRendering.getMaxPortalLayer(); }
        /** Déjà créé ? getOptionalWorld, lui, le créerait. */ private static boolean connu(net.minecraft.resources.ResourceKey<Level> d) { for (ClientLevel w : ClientWorldLoader.getClientWorlds()) if (w.dimension() == d) return true; return false; }
        static void brancher(IEventBus jeu) {
            /* Un monde encore inconnu ne se crée jamais pendant qu'on dessine une porte : il y naîtrait sans rien pour se dessiner, et le jeu planterait. compter() le prépare entre deux images. */
            jeu.addListener((PortalRenderer.PortalRenderingPredicateEvent e) -> { if (PortalRendering.isRendering() && !connu(e.portal.getDestDim()) || Decoupe.fermee(e.portal) || notre(e.portal) && (!compte(e.portal.level(), e.portal.getOriginPos()) || Voile.cache(e.portal.level(), e.portal.getOriginPos()))) e.setCanRender(false); });
        }
    }
    static void brancher(IEventBus jeu) {
        jeu.addListener((net.neoforged.neoforge.client.event.ClientTickEvent.Post e) -> { var j = Minecraft.getInstance().player; if (j == null) { direct = Set.of(); monde = null; } else if (tour++ % 4 == 0) choisir((ClientLevel) j.level()); });
        if (Ouvertures.LA) Vrai.brancher(jeu);
    }
    private Vues() {}
}
