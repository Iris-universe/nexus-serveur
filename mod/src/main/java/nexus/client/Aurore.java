package nexus.client;

import com.mojang.blaze3d.vertex.*;
import java.util.List;
import net.minecraft.util.*;
import net.minecraft.world.level.levelgen.synth.PerlinSimplexNoise;

/** L'aurore qui se lève quand une porte s'ouvre quelque part (nexus.Horizon) : trois rideaux à la couleur de l'autre univers, une minute et demie. Bâtie une fois, teintée au dessin. */
final class Aurore {
    private static VertexBuffer rideaux;
    /** Sa force, de 0 à 1 : trois secondes pour monter, quinze pour partir. */
    static float force() { if (Lointains.ouverte == 0) return 0; float t = (net.minecraft.Util.getMillis() - Lointains.ouverte) / 1000f; return Mth.clamp(Math.min(t / 3, (90 - t) / 15), 0, 1); }
    static VertexBuffer forme() { if (rideaux == null) rideaux = batir(); return rideaux; }
    private static VertexBuffer batir() {
        var bruit = new PerlinSimplexNoise(RandomSource.create(11), List.of(0, 1, 2)); BufferBuilder b = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR); final int S = 260; float[] hauts = {0, .12f, .45f, 1};
        for (int r = 0; r < 3; r++) for (int s = 0; s < S; s++) for (int k = 0; k < 3; k++) for (int q = 0; q < 4; q++) {
            float x = (s + (q == 1 || q == 2 ? 1 : 0)) / (float) S, y = hauts[k + (q >= 2 ? 1 : 0)], n = (float) bruit.getValue(x * 3 + r * 9, r * 5, false), fin = (float) bruit.getValue(x * 34 + r * 20, 3, false) * .5f + .5f, bord = Mth.sin(x * Mth.PI);
            float az = 180 + (r - 1) * 34 + (x - .5f) * 150 + 9 * n, bas = 15 + r * 9 + 9 * n, haut = 20 + 16 * fin; float a = (y == 0 ? 0 : y < .2f ? 1 : y < .5f ? .5f : 0) * bord * (.25f + .75f * fin) * .8f; int c = Voute.melange(0xFFFFFF, 0x8A6BFF, y * .8f);
            var p = Rendu.vers(az, bas + haut * y).scale(97); b.addVertex((float) p.x, (float) p.y, (float) p.z).setUv(x * 5 + r * .3f, 1).setColor((int) (Mth.clamp(a, 0, 1) * 255) << 24 | c); }
        return Rendu.envoyer(b);
    }
    private Aurore() {}
}
