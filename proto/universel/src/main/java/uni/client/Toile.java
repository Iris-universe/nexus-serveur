package uni.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import io.netty.buffer.Unpooled;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.texture.*;
import net.minecraft.network.*;
import net.minecraft.network.chat.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4f;
import uni.*;

/** Chez le joueur : une page reçue, relue une fois avec des bornes, puis repeinte à chaque image. */
public class Toile {
    static final int DESSINS = 20_000; interface Dessin { void peindre(GuiGraphics g); }
    final List<Dessin> l = new ArrayList<>(); public boolean cases; public int menu, gauche, haut; public short[] x = {}, y = {}; public boolean[] vif = {};

    static Toile lire(byte[] o) {
        var b = new RegistryFriendlyByteBuf(Unpooled.wrappedBuffer(o), Minecraft.getInstance().level.registryAccess(), net.neoforged.neoforge.network.connection.ConnectionType.NEOFORGE); var t = new Toile();
        if (t.cases = b.readBoolean()) { t.menu = b.readVarInt(); t.gauche = b.readShort(); t.haut = b.readShort(); int n = b.readVarInt(); if (n < 0 || n > 2000) throw new IllegalArgumentException("trop de cases"); t.x = new short[n]; t.y = new short[n]; t.vif = new boolean[n]; for (int i = 0; i < n; i++) { t.x[i] = b.readShort(); t.y[i] = b.readShort(); t.vif[i] = b.readBoolean(); } }
        int points = 0; for (int q; (q = b.readByte()) != 0;) { if (t.l.size() > DESSINS) throw new IllegalArgumentException("trop de dessins");
            switch (q) {
                case 1 -> { float px = b.readFloat(), py = b.readFloat(); int c = b.readInt(); boolean om = b.readBoolean(); var m = matrice(b); int n = b.readVarInt(); if (n < 0 || n > 1000) throw new IllegalArgumentException("texte"); MutableComponent s = Component.empty();
                    for (int i = 0; i < n; i++) { int co = b.readInt(), f = b.readByte(); var po = b.readResourceLocation(); var st = Style.EMPTY.withFont(po); if (co != -1) st = st.withColor(co & 0xFFFFFF); if ((f & 1) != 0) st = st.withBold(true); if ((f & 2) != 0) st = st.withItalic(true); if ((f & 4) != 0) st = st.withUnderlined(true); if ((f & 8) != 0) st = st.withStrikethrough(true); s.append(Component.literal(b.readUtf(4000)).withStyle(st)); }
                    var fs = s.getVisualOrderText(); t.l.add(g -> { g.pose().pushPose(); g.pose().mulPose(m); g.drawString(Minecraft.getInstance().font, fs, px, py, c, om); g.pose().popPose(); }); }
                case 2 -> { int px = b.readVarInt(), py = b.readVarInt(); var m = matrice(b); var i = ItemStack.STREAM_CODEC.decode(b); t.l.add(g -> { g.pose().pushPose(); g.pose().mulPose(m); g.renderItem(i, px, py); g.pose().popPose(); }); }
                case 3, 7 -> { boolean me = q == 3; var m = Maille.lire(b); if ((points += m.n) > 400_000) throw new IllegalArgumentException("trop de points"); t.l.add(g -> { g.flush(); peindre(m, g.pose().last().pose(), me); }); }
                case 4 -> { float a = b.readFloat(), c = b.readFloat(), d = b.readFloat(), h = b.readFloat(); t.l.add(g -> { g.flush(); double e = Minecraft.getInstance().getWindow().getGuiScale(); RenderSystem.enableScissor((int) (a * e), (int) (Minecraft.getInstance().getWindow().getHeight() - (c + h) * e), Math.max(0, (int) (d * e)), Math.max(0, (int) (h * e))); }); }
                case 5 -> t.l.add(g -> { g.flush(); RenderSystem.disableScissor(); });
                default -> throw new IllegalArgumentException("dessin inconnu"); } }
        return t;
    }
    static Matrix4f matrice(FriendlyByteBuf b) { var m = new Matrix4f(); for (int c = 0; c < 4; c++) for (int l = 0; l < 3; l++) { float f = b.readFloat(); if (!Float.isFinite(f)) f = 0; m.set(c, l, f); } return m; }
    static TextureAtlasSprite sprite(Maille.Image i) { return Minecraft.getInstance().getTextureManager().getTexture(i.atlas()) instanceof TextureAtlas a ? a.getSprite(i.nom()) : null; }
    static void peindre(Maille m, Matrix4f p, boolean melange) {
        if (melange) RenderSystem.enableBlend(); else RenderSystem.disableBlend(); RenderSystem.defaultBlendFunc(); RenderSystem.enableDepthTest(); RenderSystem.disableCull();
        for (int i = 0; i < m.n / 4;) { int f = m.face[i], j = i; while (j < m.n / 4 && m.face[j] == f) j++; var im = m.images.get(f); boolean nu = im.nom().getPath().equals("vide"); var s = im.atlas() == null ? null : sprite(im);
            RenderSystem.setShader(nu ? GameRenderer::getPositionColorShader : GameRenderer::getPositionTexColorShader); if (!nu) RenderSystem.setShaderTexture(0, im.atlas() == null ? im.nom() : im.atlas());
            var b = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, nu ? DefaultVertexFormat.POSITION_COLOR : DefaultVertexFormat.POSITION_TEX_COLOR);
            for (int k = i * 4; k < j * 4; k++) { b.addVertex(p, m.pos[k * 3] / 32f, m.pos[k * 3 + 1] / 32f, m.pos[k * 3 + 2] / 32f); if (!nu) { float u = m.uv[k * 2] / 16384f, v = m.uv[k * 2 + 1] / 16384f; if (s != null) { u = s.getU(u); v = s.getV(v); } b.setUv(u, v); } b.setColor(m.couleur[k]); }
            BufferUploader.drawWithShader(b.buildOrThrow()); i = j; }
        RenderSystem.enableCull(); RenderSystem.enableBlend();
    }
    void peindre(GuiGraphics g) { for (var d : l) d.peindre(g); g.flush(); RenderSystem.disableScissor(); }
    static void geste(int q, double x, double y, int a, int b, int c) { net.neoforged.neoforge.network.PacketDistributor.sendToServer(new Vue.Geste((byte) q, (float) x, (float) y, a, b, c, q == 1 || q == 0 ? 0 : System.nanoTime())); }
}
