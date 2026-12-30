package nexus.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import java.util.*;
import net.minecraft.client.renderer.*;
import nexus.scene.Copie;

/**
 * Prend au vol ce que Minecraft allait dessiner (un bloc, une bête, un joueur, son armure) : chaque face, avec sa vraie image, passe dans une Copie que notre moteur de scène dessine lui-même.
 * Rien n'est refait à la main : modèles, animations, textures et mods sont ceux du jeu. Ce qui n'est pas une face à image (noms, contours, reflets des enchantements) est laissé de côté.
 */
final class Empreinte implements MultiBufferSource {
    private static final Map<RenderType, int[]> IMAGES = new WeakHashMap<>(); private static final VertexConsumer RIEN = new Rien(); private final Copie vers; private final Map<Long, Prise> prises = new HashMap<>(); Empreinte(Copie c) { vers = c; }
    /** L'image de ce type de dessin, demandée au jeu une fois par seconde (elle peut changer de numéro au rechargement). {numéro, fondu, seconde} */
    private static int[] image(RenderType t) {
        int s = (int) (net.minecraft.Util.getMillis() / 1000); int[] r = IMAGES.get(t); if (r != null && r[2] == s) return r; VertexFormat f = t.format(); boolean bon = t.mode() == VertexFormat.Mode.QUADS && f.contains(VertexFormatElement.UV0) && f.contains(VertexFormatElement.COLOR) && f.contains(VertexFormatElement.NORMAL); r = new int[]{0, 0, s};
        if (bon) { t.setupRenderState(); r[0] = RenderSystem.getShaderTexture(0); t.clearRenderState(); r[1] = t.sortOnUpload() ? 1 : 0; } IMAGES.put(t, r); return r;
    }
    /** Une seule prise par image : deux dessins qui se croisent y rangent leurs faces l'un après l'autre. */
    @Override public VertexConsumer getBuffer(RenderType t) { int[] i = image(t); return i[0] == 0 ? RIEN : prises.computeIfAbsent((long) i[0] << 1 | i[1], k -> new Prise(vers, i[0], i[1] != 0)); }
    /** Le dernier sommet part avec le suivant : à la fin, il reste à le pousser. */ void finir() { prises.values().forEach(Prise::pousser); }

    private static final class Prise implements VertexConsumer {
        private final Copie c; private final int image; private final boolean fondu; private boolean la; private float x, y, z, nx, ny = 1, nz, u, v, r = 1, g = 1, b = 1, a = 1; Prise(Copie c, int i, boolean f) { this.c = c; image = i; fondu = f; }
        void pousser() { if (la) c.sommet(image, fondu, x, y, z, nx, ny, nz, u, v, r, g, b, a); la = false; }
        @Override public VertexConsumer addVertex(float x, float y, float z) { pousser(); la = true; this.x = x; this.y = y; this.z = z; r = g = b = a = 1; return this; }
        @Override public VertexConsumer setColor(int r, int g, int b, int a) { this.r = r / 255f; this.g = g / 255f; this.b = b / 255f; this.a = a / 255f; return this; }
        @Override public VertexConsumer setUv(float u, float v) { this.u = u; this.v = v; return this; } @Override public VertexConsumer setUv1(int u, int v) { return this; } @Override public VertexConsumer setUv2(int u, int v) { return this; }
        @Override public VertexConsumer setNormal(float x, float y, float z) { nx = x; ny = y; nz = z; return this; }
    }
    private static final class Rien implements VertexConsumer { @Override public VertexConsumer addVertex(float x, float y, float z) { return this; } @Override public VertexConsumer setColor(int r, int g, int b, int a) { return this; } @Override public VertexConsumer setUv(float u, float v) { return this; } @Override public VertexConsumer setUv1(int u, int v) { return this; } @Override public VertexConsumer setUv2(int u, int v) { return this; } @Override public VertexConsumer setNormal(float x, float y, float z) { return this; } }
}
