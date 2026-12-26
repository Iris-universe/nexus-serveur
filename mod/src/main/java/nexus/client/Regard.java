package nexus.client;

import com.mojang.blaze3d.pipeline.*;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import java.io.IOException;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.util.Mth;
import net.neoforged.neoforge.client.event.*;
import nexus.Registre;
import org.joml.*;
import org.lwjgl.opengl.*;

/**
 * Le traitement de l'image d'un ressenti (Ressentis) : une passe sur le monde fini, avant la main, l'interface et le chat, qui restent donc nets. Le programme est celui du mod (shaders/core/regard) ; l'univers n'en règle que les quantités.
 * Il change les couleurs et les places, presque jamais la lumière. Sans ressenti il ne coûte rien ; trop lourd pour la carte, il passe en version simple, puis s'arrête.
 */
final class Regard {
    private static ShaderInstance shader; private static RenderTarget copie, passe; private static boolean neuf = true; private static long derniere;
    /** ms de carte graphique, en moyenne ; 0 : tout, 1 : sans les flous, 2 : rien. */ private static final double LENT = Double.parseDouble(System.getProperty("nexus.regard.ms", "5")); private static int niveau; private static final Shaders.Chrono CHRONO = new Shaders.Chrono();

    static void nuanceur(RegisterShadersEvent e) { try { e.registerShader(new ShaderInstance(e.getResourceProvider(), Registre.id("regard"), DefaultVertexFormat.POSITION), s -> shader = s); } catch (IOException x) { throw new java.io.UncheckedIOException(x); } }
    static void oublier() { neuf = true; if (RenderSystem.isOnRenderThread()) { if (copie != null) copie.destroyBuffers(); if (passe != null) passe.destroyBuffers(); copie = passe = null; } }
    private static RenderTarget taille(RenderTarget t, RenderTarget m, boolean fond) { if (t != null && t.width == m.width && t.height == m.height && t.isStencilEnabled() == (fond && m.isStencilEnabled())) return t; if (t != null) t.destroyBuffers(); t = new TextureTarget(m.width, m.height, fond, Minecraft.ON_OSX); if (fond && m.isStencilEnabled()) t.enableStencil(); t.setFilterMode(GL11.GL_LINEAR); neuf = true; return t; }
    private static void copier(RenderTarget de, RenderTarget vers, int quoi) { GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, de.frameBufferId); GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, vers.frameBufferId); GlStateManager._glBlitFrameBuffer(0, 0, de.width, de.height, 0, 0, de.width, de.height, quoi, GL11.GL_NEAREST); }

    /** Le monde du joueur est dessiné, portes comprises (Shaders.monde). */
    static void dessiner(RenderLevelStageEvent e) {
        Minecraft mc = Minecraft.getInstance(); if (!Ressentis.actif() || shader == null || niveau > 1 || mc.player == null || mc.getCameraEntity() != mc.player) return; float p = e.getPartialTick().getGameTimeDeltaPartialTick(false); float[] v = new float[Ressentis.I]; boolean rien = true; for (int i = 0; i < v.length; i++) { v[i] = Ressentis.a(i, p); rien &= java.lang.Math.abs(v[i] - (i == Ressentis.SATURATION ? 1 : 0)) < 1e-3; } if (rien) { neuf = true; return; }
        if (niveau == 1) v[Ressentis.FLOU] = v[Ressentis.HALO] = v[Ressentis.DOUBLE] = 0; Matrix4f vue = e.getModelViewMatrix(), proj = e.getProjectionMatrix(); RenderTarget m = mc.getMainRenderTarget(); boolean traine = v[Ressentis.TRAINEE] > .01f, fond = !Shaders.paquet();
        CHRONO.debut(); copie = taille(copie, m, true); if (traine) passe = taille(passe, m, false); copier(m, copie, GL11.GL_COLOR_BUFFER_BIT | (fond ? GL11.GL_DEPTH_BUFFER_BIT : 0)); m.bindWrite(false);
        long t = System.nanoTime(); float dt = Mth.clamp((t - derniere) / 1e9f, .001f, .25f); derniere = t; ShaderInstance s = shader; var c = e.getCamera().getPosition();
        s.setSampler("Vue", copie.getColorTextureId()); s.setSampler("Fond", copie.getDepthTextureId()); s.setSampler("Passe", traine ? passe.getColorTextureId() : copie.getColorTextureId());
        s.safeGetUniform("Inverse").set(new Matrix4f(proj).mul(vue).invert()); s.safeGetUniform("Oeil").set((float) Mth.positiveModulo(c.x, 1024), (float) Mth.positiveModulo(c.y, 1024), (float) Mth.positiveModulo(c.z, 1024)); s.safeGetUniform("Taille").set((float) m.width, (float) m.height); s.safeGetUniform("Temps").set((float) Ressentis.temps(p)); s.safeGetUniform("Profond").set(fond ? 1f : 0f);
        s.safeGetUniform("A").set(v[Ressentis.TEINTE], v[Ressentis.SATURATION], v[Ressentis.CHALEUR], v[Ressentis.ARC]); s.safeGetUniform("B").set(v[Ressentis.VAGUE], v[Ressentis.SOUFFLE], v[Ressentis.DOUBLE], v[Ressentis.FLOU]); s.safeGetUniform("C").set(v[Ressentis.HALO], v[Ressentis.CIEL], v[Ressentis.PLANTES], v[Ressentis.VOILE]);
        // la même traînée à 20 et à 144 images par seconde
        s.safeGetUniform("Traine").set(traine && !neuf ? (float) java.lang.Math.pow(.02 + .93 * v[Ressentis.TRAINEE], dt * 20) : 0f); s.safeGetUniform("Son").set(Ressentis.ouie[1], Ressentis.ouie[2], Ressentis.ouie[3]); s.safeGetUniform("Couleur").set(Ressentis.couleur[0], Ressentis.couleur[1], Ressentis.couleur[2]);
        Matrix4f avant = RenderSystem.getProjectionMatrix(); VertexSorting tri = RenderSystem.getVertexSorting(); RenderSystem.setProjectionMatrix(new Matrix4f(), VertexSorting.ORTHOGRAPHIC_Z); var pile = RenderSystem.getModelViewStack(); pile.pushMatrix(); pile.identity(); RenderSystem.applyModelViewMatrix();
        RenderSystem.disableDepthTest(); RenderSystem.depthMask(false); RenderSystem.disableBlend(); RenderSystem.disableCull(); RenderSystem.colorMask(true, true, true, false); RenderSystem.setShader(() -> s);
        BufferBuilder b = Tesselator.getInstance().begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION); b.addVertex(-1, -1, 0); b.addVertex(3, -1, 0); b.addVertex(-1, 3, 0); BufferUploader.drawWithShader(b.buildOrThrow());
        RenderSystem.colorMask(true, true, true, true); RenderSystem.enableCull(); RenderSystem.depthMask(true); RenderSystem.enableDepthTest(); pile.popMatrix(); RenderSystem.applyModelViewMatrix(); RenderSystem.setProjectionMatrix(avant, tri);
        if (traine) { copier(m, passe, GL11.GL_COLOR_BUFFER_BIT); m.bindWrite(false); neuf = false; } else neuf = true; double ms = CHRONO.fin(); if (ms > LENT) { niveau++; CHRONO.zero(); com.mojang.logging.LogUtils.getLogger().warn("Ressentis : {} ms par image, on passe au niveau {}", ms, niveau); }
    }
    private Regard() {}
}
