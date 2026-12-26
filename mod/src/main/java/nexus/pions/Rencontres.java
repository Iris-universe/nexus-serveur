package nexus.pions;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import qouteall.imm_ptl.core.portal.Portal;
import qouteall.imm_ptl.core.portal.global_portals.*;

/** Le plan de rencontre : un portail sans bord en haut de chaque monde, qui montre l'autre à l'envers et laisse tout passer. Seule classe qui nomme Immersive Portals, appelée seulement quand il est là. */
final class Rencontres {
    static void poser(MinecraftServer s) { for (var r : Regles.SERVEUR.rencontres) { ServerLevel a = monde(s, r.a()), b = monde(s, r.b()); if (a == null || b == null) { Etranger.LOG.error("Rencontre impossible : {} ou {} n'existe pas", r.a(), r.b()); continue; } relier(a, b, r); relier(b, a, r); } }
    private static ServerLevel monde(MinecraftServer s, String d) { return s.getLevel(ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(d))); }
    private static void relier(ServerLevel de, ServerLevel vers, Regles.Rencontre r) {
        for (Portal p : GlobalPortalStorage.getGlobalPortals(de)) if (p instanceof VerticalConnectingPortal && p.getDestDim() == vers.dimension() && p.getOriginPos().y == r.plan() && p.getDestPos().y == r.plan()) return;
        GlobalPortalStorage g = GlobalPortalStorage.get(de); g.removePortals(p -> p instanceof VerticalConnectingPortal);
        VerticalConnectingPortal p = VerticalConnectingPortal.createConnectingPortal(de, VerticalConnectingPortal.ConnectorType.ceil, vers, 1, true, 0, r.bas(), r.plan(), r.bas(), r.plan()); p.setFuseView(true); g.addPortal(p);
    }
    private Rencontres() {}
}
