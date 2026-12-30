package nexus.client;

import com.mojang.blaze3d.pipeline.*;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import java.io.IOException;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.*;
import net.minecraft.client.resources.sounds.*;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.*;
import net.minecraft.util.*;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.*;
import net.neoforged.neoforge.client.event.*;
import net.neoforged.neoforge.network.PacketDistributor;
import nexus.Frissons.*;
import nexus.Registre;
import org.joml.Matrix4f;
import org.lwjgl.opengl.*;

/**
 * La peur mise en scène par un univers (nexus.Frissons), dans le jeu du seul joueur concerné. Le serveur dit ce qu'il veut ; ici tout glisse, et c'est ici que sont les limites :
 * les paupières ne battent pas plus d'une fois par seconde, la brume vient et part doucement, aucun son ne passe le curseur « Ambiance » du joueur, et deux secondes sans nouvelles rendent tout comme avant.
 */
public final class Frissons {
    private static final Etat RIEN = new Etat(0, 0, 0x8a8f94, 0, 0, 0, 4, 0, "", 0, new float[0]); private static Etat veut = RIEN; private static int recu = -1000, tic; private static Reglage dit; private static ClientLevel monde;
    /** Un sur la distance où l'on ne voit plus rien. */ private static float k, kA, ferme, fermeA, lum = 1; private static final float[] couleur = {.54f, .56f, .58f}, reste = new float[SoundSource.values().length]; private static boolean taisait; static { Arrays.fill(reste, 1); }
    private static final RandomSource HASARD = RandomSource.create();

    // --- le réglage du joueur ------------------------------------------------------------------------------------------------------------------
    static Reglage reglage() { var r = Ressentis.reglage(); if (r == Ressentis.Reglage.AUCUN || r == Ressentis.Reglage.SON_SEUL) return Reglage.COUPE; Reglage f = Rendu.SPEC.isLoaded() ? Rendu.FRISSONS.get() : Reglage.COMPLET; return f == Reglage.COMPLET && r == Ressentis.Reglage.REDUITS ? Reglage.DOUX : f; }
    public static void recevoir(Etat e) { veut = e; recu = tic; }
    /** Lue par les formules des ressentis. */ static double force() { return veut.force(); }
    /** Ce qui reste d'une sorte de son du jeu (mixin/SilenceMixin). Jamais zéro : le jeu arrêterait la musique pour de bon. */ public static float reste(SoundSource s) { return s == SoundSource.MASTER ? 1 : Math.max(.0008f, reste[s.ordinal()]); }

    private static void tour() {
        Minecraft mc = Minecraft.getInstance(); LocalPlayer j = mc.player; ClientLevel l = mc.level; tic++; if (j == null || l == null) { if (monde != null) oublier(); dit = null; return; }
        if (l != monde) { oublier(); monde = l; } Reglage r = reglage(); if (r != dit && mc.getConnection() != null && mc.getConnection().hasChannel(Veut.T)) { dit = r; PacketDistributor.sendToServer(new Veut(r.ordinal())); }
        if (tic - recu > 45 || r == Reglage.COUPE) veut = RIEN; kA = k; fermeA = ferme; float but = veut.brume() <= 0 ? 0 : 1 / Mth.clamp(veut.brume(), 3, 400); k += Mth.clamp((but - k) * .10f, -.004f, .004f); if (Math.abs(but - k) < 1e-5) k = but;
        ferme = veut.ferme() > ferme ? Math.min(veut.ferme(), ferme + .16f) : Math.max(veut.ferme(), ferme - .035f); for (int i = 0; i < 3; i++) couleur[i] += ((veut.couleur() >> 16 - 8 * i & 255) / 255f - couleur[i]) * .05f; lum += (Apparitions.lumiere(l, j.getEyePosition()) - lum) * .06f;
        silence(mc); coeur(mc); suivre(mc, l, j); regarder(l, j); nappe(mc);
    }
    private static void oublier() { veut = RIEN; recu = -1000; k = kA = ferme = fermeA = 0; trace.clear(); derriere = null; monde = null; if (nappe != null) nappe.but = 0; }

    // --- le son --------------------------------------------------------------------------------------------------------------------------------
    private static void silence(Minecraft mc) {
        boolean change = false; for (int i = 1; i < reste.length; i++) { float v = i < veut.sons().length ? Mth.clamp(veut.sons()[i], 0, 1) : 1; if (reste[i] != v) { reste[i] = v < reste[i] ? Math.max(v, reste[i] - .02f) : Math.min(v, reste[i] + .02f); change = true; } }
        if (change && tic % 2 == 0 || !change && taisait) mc.getSoundManager().updateSourceVolume(SoundSource.AMBIENT, 1); taisait = change;
    }
    /** Le nôtre : pas d'une sorte que le silence éteint, mais sous le curseur du joueur. */ private static float curseur() { return Minecraft.getInstance().options.getSoundSourceVolume(SoundSource.AMBIENT); }
    private static void jouer(String son, Vec3 p, float volume, float hauteur, boolean dedans) { float v = Mth.clamp(volume, 0, 1) * curseur(); if (v <= .002f) return; Minecraft.getInstance().getSoundManager().play(new SimpleSoundInstance(ResourceLocation.parse(son), SoundSource.MASTER, v, Mth.clamp(hauteur, .5f, 2), HASARD, false, 0, dedans ? SoundInstance.Attenuation.NONE : SoundInstance.Attenuation.LINEAR, p.x, p.y, p.z, dedans)); }
    public static void bruit(Bruit b) {
        LocalPlayer j = Minecraft.getInstance().player; if (j == null || reglage() == Reglage.COUPE) return; if (b.ou() == 2) { jouer(b.son(), Vec3.ZERO, b.volume(), b.hauteur(), true); return; } if (b.ou() == 0) { jouer(b.son(), b.p(), b.volume(), b.hauteur(), false); return; }
        double a = Math.toRadians(j.getYRot()), c = Math.cos(a), s = Math.sin(a); jouer(b.son(), j.getEyePosition().add(b.p().z * s - b.p().x * c, b.p().y, -b.p().z * c - b.p().x * s), b.volume(), b.hauteur(), false);
    }
    private static double battement;
    private static void coeur(Minecraft mc) { float c = Mth.clamp(veut.coeur(), 0, 1); if (c <= .01f) { battement = 0; return; } battement += (58 + 72 * c) / 1200; if (battement >= 1) { battement -= 1; jouer("nexus:frisson.coeur", Vec3.ZERO, .22f + .55f * c, .94f + .12f * c, true); } }

    private static final class Nappe extends AbstractTickableSoundInstance {
        final String nom; float but; Nappe(String n) { super(SoundEvent.createVariableRangeEvent(ResourceLocation.parse(n)), SoundSource.MASTER, HASARD); nom = n; looping = true; relative = true; attenuation = Attenuation.NONE; volume = .001f; } @Override public boolean canStartSilent() { return true; }
        @Override public void tick() { float v = but * curseur(); volume += Mth.clamp(v - volume, -.012f, .012f); if (volume <= .0015f && but <= 0) stop(); }
    }
    private static Nappe nappe;
    private static void nappe(Minecraft mc) { if (nappe != null && nappe.isStopped()) nappe = null; float v = Mth.clamp(veut.nappeV(), 0, 1); if (nappe != null) nappe.but = nappe.nom.equals(veut.nappe()) ? v : 0; else if (v > 0 && !veut.nappe().isEmpty()) { nappe = new Nappe(veut.nappe()); nappe.but = v; mc.getSoundManager().play(nappe); } }

    // --- quelqu'un marche derrière ----------------------------------------------------------------------------------------------------------------
    /** Par où l'on est passé, tous les demi-blocs : il met ses pas dans les nôtres, sur ce sol-là. */ private static final ArrayDeque<Vec3> trace = new ArrayDeque<>(); private static Vec3 la, derriere; private static double fait; private static int arret, attend, enRetard = -1, muet; private static boolean suivait;
    private static void suivre(Minecraft mc, ClientLevel l, LocalPlayer j) {
        Vec3 p = j.position(); if (la == null || la.distanceToSqr(p) > 100) { trace.clear(); la = p; } double d = Math.hypot(p.x - la.x, p.z - la.z); la = p; if (trace.isEmpty() || trace.peekLast().distanceToSqr(p) > .25) { trace.addLast(p); if (trace.size() > 64) trace.pollFirst(); }
        if (veut.pas() <= .01f) { suivait = false; enRetard = -1; return; } if (muet > 0) muet--; double loin = Mth.clamp(veut.ecart(), 1.2f, 16); int n = Math.max(0, trace.size() - 1 - (int) Math.round(loin * 2)), i = 0; for (Vec3 q : trace) if (i++ == n) { derriere = q; break; }
        // on se retourne : plus rien, et il ne repart pas tout de suite
        Vec3 vers = derriere.subtract(j.getEyePosition()); if (vers.horizontalDistanceSqr() > .5 && j.getViewVector(1).dot(vers.normalize()) > .3) { muet = 50 + HASARD.nextInt(50); enRetard = -1; suivait = false; return; }
        if (d > .03 && j.onGround()) { arret = 0; fait += d; if (fait > 1.75) { fait = 0; if (muet <= 0) { enRetard = 5 + HASARD.nextInt(3); suivait = true; } } } else if (++arret == 9 && suivait) { suivait = false; enRetard = 3; } // le pas de trop
        if (enRetard >= 0 && enRetard-- == 0 && muet <= 0) { BlockPos b = BlockPos.containing(derriere.x, derriere.y - .2, derriere.z); BlockState s = l.getBlockState(b); if (s.isAir()) s = l.getBlockState(b.below()); if (!s.isAir()) { SoundType t = s.getSoundType(l, b, j); jouer(t.getStepSound().getLocation().toString(), derriere, veut.pas() * Math.min(1, t.getVolume()) * .8f, t.getPitch() * (.82f + .08f * HASARD.nextFloat()), false); } }
    }
    private static void regarder(ClientLevel l, LocalPlayer j) {
        if (veut.regards() <= .01f) return; for (Mob m : l.getEntitiesOfClass(Mob.class, j.getBoundingBox().inflate(28), x -> !(x instanceof Enemy))) { Vec3 v = j.getEyePosition().subtract(m.getEyePosition()); float a = (float) Math.toDegrees(Math.atan2(-v.x, v.z)), c = Mth.clamp(Mth.wrapDegrees(a - m.yBodyRot), -105, 105), h = (float) -Math.toDegrees(Math.atan2(v.y, v.horizontalDistance())); m.yHeadRot = m.yHeadRotO + Mth.clamp(Mth.wrapDegrees(m.yBodyRot + c - m.yHeadRotO), -9, 9) * veut.regards(); m.setXRot(m.xRotO + Mth.clamp(h - m.xRotO, -5, 5) * veut.regards()); }
    }

    // --- l'image ----------------------------------------------------------------------------------------------------------------------------------
    private static ShaderInstance shader; private static RenderTarget fond;
    static void nuanceur(RegisterShadersEvent e) { try { e.registerShader(new ShaderInstance(e.getResourceProvider(), Registre.id("frisson"), DefaultVertexFormat.POSITION), s -> shader = s); } catch (IOException x) { throw new java.io.UncheckedIOException(x); } }
    /** La brume à cet instant : rouge, vert, bleu, un sur sa distance. */
    static float[] brume(float p) { float c = .10f + .90f * lum; return new float[]{couleur[0] * c, couleur[1] * c, couleur[2] * c, Mth.lerp(p, kA, k)}; }
    /** Plus rien à voir à partir d'ici. */ static double portee() { return k <= 0 ? 1e9 : 1 / k; }
    /** Sur le monde fini, avant les ressentis et les apparitions : rien ne dépasse, ni le ciel ni les nuages. */
    static void dessiner(RenderLevelStageEvent e) {
        float p = e.getPartialTick().getGameTimeDeltaPartialTick(false); float[] b = brume(p); if (b[3] <= 1e-4) { if (fond != null) { fond.destroyBuffers(); fond = null; } return; } if (shader == null || Shaders.paquet()) return; Minecraft mc = Minecraft.getInstance(); RenderTarget m = mc.getMainRenderTarget();
        if (fond == null || fond.width != m.width || fond.height != m.height || fond.isStencilEnabled() != m.isStencilEnabled()) { if (fond != null) fond.destroyBuffers(); fond = new TextureTarget(m.width, m.height, true, Minecraft.ON_OSX); if (m.isStencilEnabled()) fond.enableStencil(); }
        GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, m.frameBufferId); GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, fond.frameBufferId); GlStateManager._glBlitFrameBuffer(0, 0, m.width, m.height, 0, 0, m.width, m.height, GL11.GL_DEPTH_BUFFER_BIT, GL11.GL_NEAREST); m.bindWrite(false);
        ShaderInstance s = shader; Vec3 c = e.getCamera().getPosition(); s.setSampler("Fond", fond.getDepthTextureId()); s.safeGetUniform("Inverse").set(new Matrix4f(e.getProjectionMatrix()).mul(e.getModelViewMatrix()).invert()); s.safeGetUniform("Oeil").set((float) Mth.positiveModulo(c.x, 1024), (float) Mth.positiveModulo(c.y, 1024), (float) Mth.positiveModulo(c.z, 1024)); s.safeGetUniform("Taille").set((float) m.width, (float) m.height); s.safeGetUniform("Temps").set((float) Ressentis.temps(p)); s.safeGetUniform("Brume").set(b[0], b[1], b[2], b[3]);
        Matrix4f avant = RenderSystem.getProjectionMatrix(); VertexSorting tri = RenderSystem.getVertexSorting(); RenderSystem.setProjectionMatrix(new Matrix4f(), VertexSorting.ORTHOGRAPHIC_Z); var pile = RenderSystem.getModelViewStack(); pile.pushMatrix(); pile.identity(); RenderSystem.applyModelViewMatrix();
        RenderSystem.disableDepthTest(); RenderSystem.depthMask(false); RenderSystem.enableBlend(); RenderSystem.defaultBlendFunc(); RenderSystem.disableCull(); RenderSystem.colorMask(true, true, true, false); RenderSystem.setShader(() -> s);
        BufferBuilder t = Tesselator.getInstance().begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION); t.addVertex(-1, -1, 0); t.addVertex(3, -1, 0); t.addVertex(-1, 3, 0); BufferUploader.drawWithShader(t.buildOrThrow());
        RenderSystem.colorMask(true, true, true, true); RenderSystem.enableCull(); RenderSystem.disableBlend(); RenderSystem.depthMask(true); RenderSystem.enableDepthTest(); pile.popMatrix(); RenderSystem.applyModelViewMatrix(); RenderSystem.setProjectionMatrix(avant, tri);
    }
    /** Deux paupières, au bord doux : on ferme les yeux, ce n'est pas l'écran qui s'éteint. */
    private static void paupieres(GuiGraphics g, float p) {
        float f = Mth.lerp(p, fermeA, ferme); if (f <= .003f) return; int w = g.guiWidth(), h = g.guiHeight(), n = 64, flou = (int) (h * .16f); if (f > .995f) { g.fill(0, 0, w, h, 0xFF000000); return; }
        for (int i = 0; i < n; i++) { float x = (i + .5f) / n * 2 - 1; int a = i * w / n, b = (i + 1) * w / n, o = (int) (h * .72f * (1 - f) * (1 - .5f * f * x * x) + flou * (1 - 2 * f)), haut = h / 2 - o, bas = h / 2 + o; g.fill(a, 0, b, haut - flou, 0xFF000000); g.fillGradient(a, haut - flou, b, haut, 0xFF000000, 0x00000000); g.fillGradient(a, bas, b, bas + flou, 0x00000000, 0xFF000000); g.fill(a, bas + flou, b, h, 0xFF000000); }
    }

    static void brancher(IEventBus bus, IEventBus jeu) {
        bus.addListener(Frissons::nuanceur); bus.addListener((RegisterGuiLayersEvent e) -> e.registerAboveAll(Registre.id("paupieres"), (g, t) -> paupieres(g, t.getGameTimeDeltaPartialTick(false))));
        jeu.addListener((ClientTickEvent.Post e) -> { if (!Minecraft.getInstance().isPaused()) tour(); }); jeu.addListener((ClientPlayerNetworkEvent.LoggingOut e) -> { oublier(); dit = null; Arrays.fill(reste, 1); });
        // un paquet de shaders dessine à sa façon : la brume ordinaire du jeu, alors
        jeu.addListener(EventPriority.LOWEST, true, (ViewportEvent.RenderFog e) -> { if (k <= 1e-4 || !Shaders.paquet()) return; e.setFarPlaneDistance((float) Math.min(e.getFarPlaneDistance(), portee())); e.setNearPlaneDistance(Math.min(e.getNearPlaneDistance(), e.getFarPlaneDistance() * .25f)); e.setCanceled(true); });
        jeu.addListener(EventPriority.LOWEST, (ViewportEvent.ComputeFogColor e) -> { if (k <= 1e-4 || !Shaders.paquet()) return; float[] b = brume(0); float q = Math.min(1, k * 40); e.setRed(Mth.lerp(q, e.getRed(), b[0])); e.setGreen(Mth.lerp(q, e.getGreen(), b[1])); e.setBlue(Mth.lerp(q, e.getBlue(), b[2])); });
    }
    private Frissons() {}
}
