package nexus.client;

import java.util.*;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.phys.Vec3;
import nexus.Porte;
import nexus.scene.Contour;
import qouteall.imm_ptl.core.IPMcHelper;
import qouteall.imm_ptl.core.portal.Portal;
import qouteall.imm_ptl.core.portal.shape.SpecialFlatPortalShape;
import qouteall.q_misc_util.my_util.Mesh2D;

/** Pendant qu'une faille s'écarte, les portails d'Immersive Portals qui la montrent prennent son bord de l'instant. Appelée seulement quand il est là. */
final class Decoupe {
    private static final Map<Portal, Float> VUS = new WeakHashMap<>();
    private static List<Portal> de(Porte p) { Vec3 c = p.position().add(0, p.milieu(), 0); return IPMcHelper.getNearbyPortalList((ClientLevel) p.level(), c, 1, q -> q.portalTag != null && q.portalTag.startsWith("nexus") && q.getOriginPos().distanceToSqr(c) < .01); }
    /** L'autre bout : un monde qu'on tient, et le milieu du passage là-bas. null : pas encore. */
    record Bout(ClientLevel monde, Vec3 milieu) {} static Bout bout(Porte p) { for (Portal q : de(p)) for (ClientLevel w : qouteall.imm_ptl.core.ClientWorldLoader.getClientWorlds()) if (w.dimension() == q.getDestDim()) return new Bout(w, q.getDestPos()); return null; }
    /** Une image de préparation, pour que ce monde existe. */ static void demander(Porte p) { for (Portal q : de(p)) qouteall.imm_ptl.core.ClientWorldLoader.getWorld(q.getDestDim()); }
    static boolean fermee(Portal p) { Float k = VUS.get(p); return k != null && k < .04f; }
    /** Le monde d'en face est-il déjà chez nous ? */
    static boolean prete(Porte p) { for (Portal q : de(p)) for (ClientLevel w : qouteall.imm_ptl.core.ClientWorldLoader.getClientWorlds()) if (w.dimension() == q.getDestDim()) { int x = net.minecraft.util.Mth.floor(q.getDestPos().x) >> 4, z = net.minecraft.util.Mth.floor(q.getDestPos().z) >> 4; for (int a = -1; a <= 1; a++) for (int b = -1; b <= 1; b++) if (!w.getChunkSource().hasChunk(x + a, z + b)) return false; return true; } return false; }
    static void poser(Porte p, Contour c, float k) {
        for (Portal q : de(p)) { Float a = VUS.get(q); if (a != null && Math.abs(a - k) < .002f) continue; VUS.put(q, k); if (k < .04f) continue; float[] b = c.a(k, null); double y = Math.toRadians(p.getYRot()), s = Math.signum(q.getAxisW().x * Math.cos(y) + q.getAxisW().z * Math.sin(y)), w = c.large(), h = c.haute(p.milieu());
            Mesh2D m = new Mesh2D(); int[] n = new int[b.length / 2]; for (int i = 0; i < n.length; i++) n[i] = m.indexPoint(s * b[i * 2] / w, (b[i * 2 + 1] - p.milieu()) / h); int[] t = c.triangles; for (int i = 0; i < t.length; i += 3) { int u = n[t[i]], v = n[t[i + (s > 0 ? 1 : 2)]], z = n[t[i + (s > 0 ? 2 : 1)]]; if (u != v && v != z && u != z) m.addTriangle(u, v, z); } q.setPortalShape(new SpecialFlatPortalShape(m)); }
    }
    private Decoupe() {}
}
