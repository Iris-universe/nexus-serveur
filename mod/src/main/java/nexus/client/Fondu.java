package nexus.client;

import com.mojang.blaze3d.pipeline.*;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.*;
import net.minecraft.client.renderer.*;
import net.minecraft.util.Mth;
import net.neoforged.bus.api.*;
import net.neoforged.neoforge.client.event.*;
import org.joml.*;

/**
 * Changer d'univers sans que le ciel ni la lumière sautent : à l'échange (Bascule), l'air de l'ancien monde reste, et s'efface en une seconde et demie.
 * Le ciel est photographié dans les six directions pendant que l'autre monde se construit, une par image : quel qu'il soit (du jeu, d'un univers, d'un autre mod), rien à en connaître.
 * Le brouillard, la table de lumière et le shader d'univers passent de l'un à l'autre par mélange. Seul le monde où est le joueur est touché, jamais ce qu'on voit par une porte.
 */
public final class Fondu {
    private static final long DUREE = 1500; private static final int COTE = 512;
    private static long debut; private static boolean la;
    /** Ce qu'on a dessiné à la dernière image, puis ce qu'on avait à l'échange. */
    private static final float[] air = new float[5], vieilAir = new float[5]; private static final int[] lum = new int[256], vieilleLum = new int[256]; private static boolean aAir, aLum;
    private static final TextureTarget[] faces = new TextureTarget[6]; private static int prises; private static boolean ciel, repete; private static Rendu.Vu ancien;

    /** 1 à l'échange, 0 quand c'est fini. */
    static float reste() { if (!la) return 0; float t = (System.nanoTime() / 1_000_000 - debut) / (float) DUREE; if (t >= 1) { la = false; ciel = false; ancien = null; return 0; } return 1 - t * t * (3 - 2 * t); }
    public static boolean actif() { return la; }
    /** Le rendu d'univers qu'on vient de quitter. */
    static Rendu.Vu ancien() { return ancien; }
    /** Juste avant l'échange, encore dans l'ancien monde. */
    static void partir() { ancien = Rendu.courant(); System.arraycopy(air, 0, vieilAir, 0, 5); System.arraycopy(lum, 0, vieilleLum, 0, 256); ciel = prises == 63 && !Shaders.paquet(); prises = 0; debut = System.nanoTime() / 1_000_000; la = aAir && aLum; }
    static void oublier() { prises = 0; la = ciel = false; ancien = null; aAir = aLum = false; }

    static void brancher(IEventBus jeu) {
        jeu.addListener(EventPriority.LOWEST, (ViewportEvent.ComputeFogColor e) -> { if (!ici()) return; float r = reste(); if (r > 0) { e.setRed(Mth.lerp(r, e.getRed(), vieilAir[0])); e.setGreen(Mth.lerp(r, e.getGreen(), vieilAir[1])); e.setBlue(Mth.lerp(r, e.getBlue(), vieilAir[2])); } air[0] = e.getRed(); air[1] = e.getGreen(); air[2] = e.getBlue(); });
        jeu.addListener(EventPriority.LOWEST, true, (ViewportEvent.RenderFog e) -> { if (e.getMode() != FogRenderer.FogMode.FOG_TERRAIN || !ici()) return; float r = reste(); if (r > 0) { e.setNearPlaneDistance(Mth.lerp(r, e.getNearPlaneDistance(), vieilAir[3])); e.setFarPlaneDistance(Mth.lerp(r, e.getFarPlaneDistance(), vieilAir[4])); e.setCanceled(true); } air[3] = e.getNearPlaneDistance(); air[4] = e.getFarPlaneDistance(); aAir = true; });
        jeu.addListener((RenderLevelStageEvent e) -> { if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_SKY || !ici()) return; if (Shaders.paquet()) return;
            // la première fois, la carte graphique prépare ses programmes : ça se fait en entrant dans un monde, quand tout se charge, pas à la première porte
            if (!repete) { if (prises != 63) photographier(e); else { peindre(e, .004f); prises = 0; repete = true; } return; }
            if (Bascule.enRoute() && prises != 63) photographier(e); float r = reste(); if (r > 0 && ciel) peindre(e, r); });
    }
    /** On dessine le monde où est le joueur, pas celui d'une porte. */
    private static boolean ici() { return Pochoir.la() == null && !Bascule.enCours(); }

    /** mixin/LumiereMixin : la table de lumière est calculée, elle va partir à la carte graphique. */
    public static void lumiere(NativeImage n) {
        if (!ici()) return; float r = reste();
        for (int i = 0; i < 256; i++) { int c = n.getPixelRGBA(i & 15, i >> 4); if (r > 0) { int a = vieilleLum[i], o = 0xFF000000; for (int b = 0; b < 24; b += 8) o |= Mth.clamp(java.lang.Math.round(Mth.lerp(r, c >> b & 255, a >> b & 255)), 0, 255) << b; n.setPixelRGBA(i & 15, i >> 4, c = o); } lum[i] = c; } aLum = true;
    }

    // --- le ciel ------------------------------------------------------------------------------------------------------------
    private static Matrix4f vers(int f) { return switch (f) { case 0, 1, 2, 3 -> new Matrix4f().rotationY(f * Mth.HALF_PI); case 4 -> new Matrix4f().rotationX(-Mth.HALF_PI); default -> new Matrix4f().rotationX(Mth.HALF_PI); }; }
    /** Une face de plus : le ciel de ce monde, redessiné vers elle. */
    private static void photographier(RenderLevelStageEvent e) {
        int f = Integer.numberOfTrailingZeros(~prises); Minecraft mc = Minecraft.getInstance(); Matrix4f avant = RenderSystem.getProjectionMatrix(), p = new Matrix4f().setPerspective(Mth.HALF_PI, 1, .05f, 2000); VertexSorting tri = RenderSystem.getVertexSorting(); float t = e.getPartialTick().getGameTimeDeltaPartialTick(false), loin = mc.gameRenderer.getRenderDistance(); Camera c = e.getCamera();
        TextureTarget x = faces[f]; if (x == null) { x = faces[f] = new TextureTarget(COTE, COTE, false, Minecraft.ON_OSX); x.setFilterMode(9729); }
        x.setClearColor(air[0], air[1], air[2], 1); x.clear(Minecraft.ON_OSX); x.bindWrite(true); RenderSystem.setProjectionMatrix(p, VertexSorting.DISTANCE_TO_ORIGIN); RenderSystem.setShader(GameRenderer::getPositionShader);
        try { e.getLevelRenderer().renderSky(vers(f), p, t, c, false, () -> FogRenderer.setupFog(c, FogRenderer.FogMode.FOG_SKY, loin, false, t)); }
        finally { RenderSystem.setProjectionMatrix(avant, tri); RenderSystem.setShaderColor(1, 1, 1, 1); mc.getMainRenderTarget().bindWrite(true); FogRenderer.levelFogColor(); RenderSystem.clearColor(air[0], air[1], air[2], 0); } prises |= 1 << f;
    }
    /** L'ancien ciel par-dessus le nouveau, de plus en plus transparent. Rien n'est encore dessiné devant. */
    private static void peindre(RenderLevelStageEvent e, float r) {
        var pile = RenderSystem.getModelViewStack(); pile.pushMatrix(); pile.identity(); RenderSystem.applyModelViewMatrix(); RenderSystem.depthMask(false); RenderSystem.disableDepthTest(); RenderSystem.disableCull(); RenderSystem.enableBlend(); RenderSystem.defaultBlendFunc(); RenderSystem.setShaderColor(1, 1, 1, r); RenderSystem.setShader(GameRenderer::getPositionTexShader);
        for (int f = 0; f < 6; f++) { Matrix4f m = new Matrix4f(e.getModelViewMatrix()).mul(vers(f).invert()); RenderSystem.setShaderTexture(0, faces[f].getColorTextureId()); BufferBuilder b = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX); for (int[] q : new int[][]{{0, 0}, {1, 0}, {1, 1}, {0, 1}}) b.addVertex(m, 100 * (2 * q[0] - 1), 100 * (2 * q[1] - 1), -100).setUv(q[0], q[1]); BufferUploader.drawWithShader(b.buildOrThrow()); }
        RenderSystem.setShaderColor(1, 1, 1, 1); RenderSystem.disableBlend(); RenderSystem.enableCull(); RenderSystem.enableDepthTest(); RenderSystem.depthMask(true); pile.popMatrix(); RenderSystem.applyModelViewMatrix();
    }
    private Fondu() {}
}
