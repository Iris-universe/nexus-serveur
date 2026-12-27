package uni.client;

import com.mojang.blaze3d.vertex.*;
import io.netty.buffer.Unpooled;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.entity.*;
import net.minecraft.client.renderer.texture.*;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.*;
import net.neoforged.neoforge.common.NeoForge;
import uni.*;

/** Créatures et machines animées : les maillages du jumeau, glissés d'une pose à l'autre. Sans jumeau, une boîte à la taille de la créature. */
public class Rendu extends EntityRenderer<Entity> {
    static class Corps { Maille m; short[] avant; long recu; float ecart = 100; }
    static final Map<Object, Corps> corps = new HashMap<>(); static final int CORPS_MAX = 2000, POINTS_EN_TOUT = 1_500_000, OUVERT_PAR_S = 24 << 20; static long fermeA; private static long seconde, ouvert;
    /** Un serveur qui noie le jeu de dessins : au-delà du budget de la seconde, on jette sans même décompresser. */
    static byte[] ouvrir(byte[] r, int max) throws java.io.IOException { long s = System.nanoTime() / 1_000_000_000L; if (s != seconde) { seconde = s; ouvert = 0; } if (ouvert > OUVERT_PAR_S) throw new java.io.IOException("trop de dessins par seconde"); var o = Client.gonfler(r, max); ouvert += o.length + 4096; return o; }
    static long octets, paquets; static long depuis; static final List<Long> allers = new ArrayList<>();
    Rendu(EntityRendererProvider.Context c) { super(c); }
    static void debut(IEventBus bus) {
        NeoForge.EVENT_BUS.addListener(RenderLevelStageEvent.class, e -> { if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES || corps.isEmpty()) return; var mc = Minecraft.getInstance(); var b = mc.renderBuffers().bufferSource(); var c = e.getCamera().getPosition(); var s = e.getPoseStack();
            for (var x : corps.entrySet()) if (x.getKey() instanceof BlockPos p) { s.pushPose(); s.translate(p.getX() - c.x, p.getY() - c.y, p.getZ() - c.z); peindre(x.getValue(), s, b, LevelRenderer.getLightColor(mc.level, p.above()), 0); s.popPose(); } b.endBatch(); });
        NeoForge.EVENT_BUS.addListener(ClientPlayerNetworkEvent.LoggingOut.class, e -> corps.clear());
        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class, e -> { var mc = Minecraft.getInstance(); if (mc.player == null || !Universel.pions || mc.player.tickCount % 200 != 0 || paquets == 0) return; allers.sort(null); Universel.LOG.info("MESURE vue reçue : {} o en {} paquets sur 10 s, {} corps ; clic → image {}", octets, paquets, corps.size(), allers.isEmpty() ? "-" : allers.size() + " fois, médiane " + allers.get(allers.size() / 2) + " ms, pire " + allers.getLast() + " ms"); octets = paquets = 0; allers.clear(); });
    }
    static void recevoir(Vue.Donnees d) {
        octets += d.octets().length; paquets++; var mc = Minecraft.getInstance(); if (mc.level == null) return;
        try { switch (d.quoi()) {
            case 1 -> { var b = new FriendlyByteBuf(Unpooled.wrappedBuffer(d.octets())); long m = b.readLong(); var r = new byte[b.readableBytes()]; b.readBytes(r); var t = Toile.lire(ouvrir(r, 8 << 20)); if (m != 0) allers.add((System.nanoTime() - m) / 1_000_000);
                if (t.cases && mc.screen instanceof Ecran e) { if (e.getMenu().containerId == t.menu) e.toile(t); } else if (!t.cases) { if (mc.screen instanceof Ecran.Libre e) e.t = t; else if (mc.screen == null && System.nanoTime() - fermeA > 3_000_000_000L) mc.setScreen(new Ecran.Libre(t)); } }
            case 2 -> { if (mc.screen instanceof Ecran.Libre) mc.setScreen(null); }
            case 3, 4 -> { var b = new FriendlyByteBuf(Unpooled.wrappedBuffer(ouvrir(d.octets(), 4 << 20))); Object k = d.quoi() == 4 ? b.readBlockPos() : (Object) d.cle(); var c = corps.get(k); if (c == null) { if (corps.size() >= CORPS_MAX) return; corps.put(k, c = new Corps()); }
                if (b.readBoolean()) { if (c.m == null) return; var a = Arrays.copyOf(c.m.pos, c.m.n * 3); c.m.lirePoints(b, a); c.avant = a; } else { var m = Maille.lire(b); long tout = m.n; for (var x : corps.values()) if (x.m != null && x != c) tout += x.m.n; if (tout > POINTS_EN_TOUT) throw new IllegalArgumentException("trop de points en tout"); c.m = m; c.avant = null; } long n = System.nanoTime(); c.ecart = Math.clamp((n - c.recu) / 1e6f, 50, 250); c.recu = n; }
            case 6 -> { var b = new FriendlyByteBuf(Unpooled.wrappedBuffer(d.octets())); corps.remove(d.cle() == 1 ? b.readBlockPos() : (Object) b.readVarInt()); }
            default -> {} } } catch (Exception t) { Universel.LOG.warn("dessin refusé : {}", t.toString()); }
    }
    static void peindre(Corps c, PoseStack s, MultiBufferSource b, int l, int rouge) {
        var m = c.m; if (m == null) return; float f = c.avant == null ? 1 : Math.min(1, (System.nanoTime() - c.recu) / 1e6f / c.ecart); var p = s.last();
        for (int i = 0; i < m.n / 4;) { int q = m.face[i], j = i; while (j < m.n / 4 && m.face[j] == q) j++; var im = m.images.get(q); var sp = im.atlas() == null ? null : Toile.sprite(im); boolean clair = false; for (int k = i * 4; k < j * 4 && !clair; k++) clair = m.couleur[k] >>> 24 < 250;
            var t = im.atlas() == null ? im.nom() : im.atlas(); var v = b.getBuffer(clair ? RenderType.entityTranslucent(t) : RenderType.entityCutoutNoCull(t));
            for (int k = i * 4; k < j * 4; k++) { float x = m.pos[k * 3], y = m.pos[k * 3 + 1], z = m.pos[k * 3 + 2]; if (f < 1) { x = c.avant[k * 3] + (x - c.avant[k * 3]) * f; y = c.avant[k * 3 + 1] + (y - c.avant[k * 3 + 1]) * f; z = c.avant[k * 3 + 2] + (z - c.avant[k * 3 + 2]) * f; }
                float u = m.uv[k * 2] / 16384f, w = m.uv[k * 2 + 1] / 16384f; if (sp != null) { u = sp.getU(u); w = sp.getV(w); } v.addVertex(p, x / 512, y / 512, z / 512).setColor(m.couleur[k]).setUv(u, w).setOverlay(OverlayTexture.pack(0, rouge > 0 ? 3 : 10)).setLight(l).setNormal(p, m.normale[k * 3] / 127f, m.normale[k * 3 + 1] / 127f, m.normale[k * 3 + 2] / 127f); }
            i = j; }
    }
    public ResourceLocation getTextureLocation(Entity e) { return TextureAtlas.LOCATION_BLOCKS; }
    public void render(Entity e, float y, float p, PoseStack s, MultiBufferSource b, int l) {
        var c = corps.get(e.getId()); if (c != null && c.m != null) { peindre(c, s, b, l, e instanceof net.minecraft.world.entity.LivingEntity v ? v.hurtTime : 0); super.render(e, y, p, s, b, l); return; }
        if (e instanceof net.minecraft.world.entity.projectile.ItemSupplier i) { Minecraft.getInstance().getItemRenderer().renderStatic(i.getItem(), net.minecraft.world.item.ItemDisplayContext.GROUND, l, OverlayTexture.NO_OVERLAY, s, b, e.level(), e.getId()); return; }
        LevelRenderer.renderLineBox(s, b.getBuffer(RenderType.lines()), e.getBoundingBox().move(-e.getX(), -e.getY(), -e.getZ()), 0.3f, 0.8f, 1, 1); super.render(e, y, p, s, b, l);
    }
}
