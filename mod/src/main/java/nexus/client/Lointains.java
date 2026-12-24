package nexus.client;

import com.mojang.blaze3d.vertex.*;
import java.util.*;
import net.minecraft.world.phys.Vec3;
import nexus.*;

/** Les autres univers dans le ciel (nexus.Horizon) : un petit monde cerclé chacun, toujours à la même place, qui s'éclaire et grandit quand une porte y mène. */
final class Lointains {
    static final class Monde { private final VertexBuffer v; private boolean ouvert; private float force = .55f; Monde(VertexBuffer v) { this.v = v; } VertexBuffer forme() { return v; } float force() { force += ((ouvert ? 1f : .55f) - force) * .02f; return force; } }
    private static final Map<String, Monde> VUS = new LinkedHashMap<>(); private static List<Reseau.Monde> recus = List.of(); private static boolean neuf; /** Quand une porte s'est ouverte, en ms (client/Aurore). */ static long ouverte; static int teinte;
    static void recevoir(Reseau.MondesVus m) { if (!recus.equals(m.liste())) { for (var x : m.liste()) if (x.ouvert() && recus.stream().anyMatch(y -> y.id().equals(x.id()) && !y.ouvert())) { ouverte = net.minecraft.Util.getMillis(); teinte = x.couleur(); } recus = m.liste(); neuf = true; } }
    static Collection<Monde> liste() {
        if (neuf) { neuf = false; VUS.keySet().removeIf(k -> { if (recus.stream().anyMatch(x -> x.id().equals(k))) return false; VUS.get(k).v.close(); return true; }); for (var x : recus) VUS.computeIfAbsent(x.id(), k -> new Monde(batir(x))).ouvert = x.ouvert(); }
        return VUS.values();
    }
    private static VertexBuffer batir(Reseau.Monde x) {
        var h = new Random(x.id().hashCode() * 7919L); Vec3 d = Rendu.vers(h.nextInt(360), 16 + h.nextInt(34)); float r = 1.5f + h.nextFloat() * 1.6f; int c = x.couleur(), clair = Voute.melange(c, 0xFFFFFF, .45f);
        BufferBuilder b = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR); float p = h.nextFloat(); Voute.disque(b, d, 0, r * 3.6f, c, .22f, 0, 32, 2, p, 1); Voute.disque(b, d, 0, r * .9f, c, .5f, .8f, 32, 2, 0, 0); Voute.disque(b, d, r * .9f, r, clair, .8f, 0, 32, 2, 0, 0); Voute.disque(b, d, r * 1.45f, r * 1.52f, clair, 0, .9f, 40, 2, 0, 0); Voute.disque(b, d, r * 1.52f, r * 1.62f, clair, .9f, 0, 40, 2, 0, 0); return Rendu.envoyer(b);
    }
    static void quitter() { recus = List.of(); neuf = true; }
    private Lointains() {}
}
