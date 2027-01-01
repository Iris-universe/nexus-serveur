package nexus.client;

import java.util.*;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import nexus.scene.Ouie;
import org.joml.Vector3d;
import qouteall.imm_ptl.core.*;
import qouteall.imm_ptl.core.portal.Portal;

/** Les portails d'Immersive Portals par où l'on voit, donc par où l'on entend. Appelée seulement quand il est là. */
final class Ouvertures {
    static final boolean LA = net.neoforged.fml.ModList.get().isLoaded("immersive_portals_core");
    /** Les mondes que ce jeu tient en ce moment, le sien compris. */
    static Collection<ClientLevel> mondes(ClientLevel ici) { return LA ? Vrai.mondes(ici) : List.of(ici); }
    static List<Ecoute.Passage> autour(ClientLevel l, Vec3 oreille) { return LA ? Vrai.autour(l, oreille) : List.of(); }

    private static final class Vrai {
        static Collection<ClientLevel> mondes(ClientLevel ici) { return ClientWorldLoader.getIsInitialized() ? List.copyOf(ClientWorldLoader.getClientWorlds()) : List.of(ici); }
        static List<Ecoute.Passage> autour(ClientLevel l, Vec3 o) {
            /* il pose lui-même un son de l'autre côté, une fois, sans l'étouffer ni le suivre : un seul des deux */ IPGlobal.enableCrossPortalSound = false;
            if (!ClientWorldLoader.getIsInitialized()) return List.of(); List<Ecoute.Passage> r = new ArrayList<>(); Set<String> vus = new HashSet<>();
            // deux faces par porte, un seul passage
            for (Portal p : IPMcHelper.getNearbyPortalList(l, o, Ouie.LOIN + 8, p -> p.isPortalValid() && (p.isVisible() || "nexus-ver".equals(p.portalTag)) && !Voile.muette(l, p.getOriginPos()) && p.getDistanceToNearestPointInPortal(o) < Ouie.LOIN)) {
                Level la = ClientWorldLoader.getOptionalWorld(p.getDestDim()); Vec3 c = p.getOriginPos(), d = p.getDestPos(); if (la == null || !vus.add(p.getDestDim().location() + " " + Math.round(c.x * 8) + " " + Math.round(c.y * 8) + " " + Math.round(c.z * 8) + " " + Math.round(d.x * 8) + " " + Math.round(d.z * 8))) continue;
                r.add(new Ecoute.Passage(la, new Ouie.Trou(v(c), v(p.getAxisW()), v(p.getAxisH()), p.getWidth() / 2, p.getHeight() / 2), p::inverseTransformPoint, p::transformPoint));
            }
            return r;
        }
        private static Vector3d v(Vec3 a) { return new Vector3d(a.x, a.y, a.z); }
    }
    private Ouvertures() {}
}
