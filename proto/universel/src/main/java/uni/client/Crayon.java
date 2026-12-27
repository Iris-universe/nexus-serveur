package uni.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import io.netty.buffer.Unpooled;
import java.nio.*;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.texture.*;
import net.minecraft.network.*;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import uni.*;

/** Chez le jumeau : tout ce que le jeu voudrait dessiner est noté au lieu d'être peint. */
public class Crayon {
    public static boolean note; static RegistryFriendlyByteBuf b; public static Set<String> inconnues = new TreeSet<>(); static int ops;
    static final Map<Integer, ResourceLocation> parNumero = new HashMap<>(); static final Map<TextureAtlas, Map<Long, TextureAtlasSprite>> places = new IdentityHashMap<>();

    static ResourceLocation image(int id) {
        var r = parNumero.get(id); if (r != null) return r; parNumero.clear(); for (var e : Minecraft.getInstance().getTextureManager().byPath.entrySet()) if (e.getValue() != MissingTextureAtlasSprite.getTexture()) parNumero.put(e.getValue().getId(), e.getKey()); return parNumero.get(id);
    }
    static TextureAtlasSprite dans(TextureAtlas a, float u, float v) {
        var m = places.computeIfAbsent(a, x -> new HashMap<>()); long k = (long) Float.floatToIntBits(u) << 32 ^ Float.floatToIntBits(v); if (m.size() > 200_000) m.clear();
        return m.computeIfAbsent(k, x -> { for (var s : a.getTextures().values()) if (u >= s.getU0() && u <= s.getU1() && v >= s.getV0() && v <= s.getV1()) return s; return null; });
    }
    /** Range un paquet de points du jeu dans une maille. nom = null : couleur seule. */
    static void ranger(Maille m, MeshData d, ResourceLocation nom, Matrix4f mv, float[] teinte, float pas) {
        var st = d.drawState(); var f = st.format(); int vs = f.getVertexSize(), n = st.vertexCount(); ByteBuffer o = d.vertexBuffer().order(ByteOrder.nativeOrder());
        int op = f.getOffset(VertexFormatElement.POSITION), ou = f.contains(VertexFormatElement.UV0) ? f.getOffset(VertexFormatElement.UV0) : -1, oc = f.contains(VertexFormatElement.COLOR) ? f.getOffset(VertexFormatElement.COLOR) : -1, on = f.contains(VertexFormatElement.NORMAL) ? f.getOffset(VertexFormatElement.NORMAL) : -1;
        if (ou < 0) nom = null; var tex = nom == null ? null : Minecraft.getInstance().getTextureManager().getTexture(nom); var atlas = tex instanceof TextureAtlas a ? a : null;
        int[][] groupes; switch (st.mode()) {
            case QUADS -> { groupes = new int[n / 4][]; for (int i = 0; i < n / 4; i++) groupes[i] = new int[]{ i * 4, i * 4 + 1, i * 4 + 2, i * 4 + 3 }; }
            case TRIANGLES -> { groupes = new int[n / 3][]; for (int i = 0; i < n / 3; i++) groupes[i] = new int[]{ i * 3, i * 3 + 1, i * 3 + 2, i * 3 + 2 }; }
            case TRIANGLE_STRIP -> { groupes = new int[Math.max(0, n - 2)][]; for (int i = 0; i < n - 2; i++) groupes[i] = (i & 1) == 0 ? new int[]{ i, i + 1, i + 2, i + 2 } : new int[]{ i + 1, i, i + 2, i + 2 }; }
            case TRIANGLE_FAN -> { groupes = new int[Math.max(0, n - 2)][]; for (int i = 0; i < n - 2; i++) groupes[i] = new int[]{ 0, i + 1, i + 2, i + 2 }; }
            default -> { inconnues.add("mode " + st.mode()); return; }
        }
        var p = new float[12]; var t = new float[8]; var c = new int[4]; var no = new byte[12]; var v = new Vector3f(); var plein = nom == null ? new Maille.Image(ResourceLocation.withDefaultNamespace("vide"), null) : atlas == null ? new Maille.Image(nom, null) : null;
        for (var g : groupes) {
            float cu = 0, cv = 0;
            for (int i = 0; i < 4; i++) { int q = g[i] * vs; v.set(o.getFloat(q + op), o.getFloat(q + op + 4), o.getFloat(q + op + 8)); if (mv != null) mv.transformPosition(v); p[i * 3] = v.x; p[i * 3 + 1] = v.y; p[i * 3 + 2] = v.z;
                if (ou >= 0) { cu += t[i * 2] = o.getFloat(q + ou); cv += t[i * 2 + 1] = o.getFloat(q + ou + 4); } int a = 255, r = 255, ve = 255, bl = 255; if (oc >= 0) { r = o.get(q + oc) & 255; ve = o.get(q + oc + 1) & 255; bl = o.get(q + oc + 2) & 255; a = o.get(q + oc + 3) & 255; }
                if (teinte != null) { r *= teinte[0]; ve *= teinte[1]; bl *= teinte[2]; a *= teinte[3]; } c[i] = Math.min(255, a) << 24 | Math.min(255, r) << 16 | Math.min(255, ve) << 8 | Math.min(255, bl); if (on >= 0) for (int j = 0; j < 3; j++) no[i * 3 + j] = o.get(q + on + j); }
            var im = plein; if (atlas != null) { var s = dans(atlas, cu / 4, cv / 4); if (s == null) continue; im = new Maille.Image(s.contents().name(), nom); float du = s.getU1() - s.getU0(), dv = s.getV1() - s.getV0(); for (int i = 0; i < 4; i++) { t[i * 2] = (t[i * 2] - s.getU0()) / du; t[i * 2 + 1] = (t[i * 2 + 1] - s.getV0()) / dv; } }
            m.face(m.image(im), p, t, c, on >= 0 ? no : null, pas);
        }
    }

    // ————— une page d'écran —————
    static Maille encours; static boolean melange = true; static final Matrix4f RIEN = new Matrix4f();
    static void vider() { if (encours != null && encours.n > 0) { b.writeByte(melange ? 3 : 7); encours.ecrire(b, false); ops++; } encours = null; }
    static byte[] page(net.minecraft.core.RegistryAccess r, Runnable dessin) {
        b = new RegistryFriendlyByteBuf(Unpooled.buffer(), r, net.neoforged.neoforge.network.connection.ConnectionType.NEOFORGE); ops = 0; encours = null; note = true;
        try { dessin.run(); vider(); } finally { note = false; } b.writeByte(0); var x = new byte[b.readableBytes()]; b.readBytes(x); b.release(); return x;
    }
    /** Le point de passage de tout ce que le jeu envoie à la carte graphique. Vrai : c'est noté, ne peins pas. */
    public static boolean noter(MeshData d) {
        if (!note) return false; if (d.drawState().vertexCount() == 0) return true; var sh = RenderSystem.getShader(); var nom = d.drawState().format().contains(VertexFormatElement.UV0) ? image(RenderSystem.getShaderTexture(0)) : null;
        if (nom == null && d.drawState().format().contains(VertexFormatElement.UV0)) { inconnues.add("image " + RenderSystem.getShaderTexture(0) + " " + (sh == null ? "" : sh.getName())); return true; }
        if (sh != null && sh.getName().contains("glint")) return true;
        boolean me = org.lwjgl.opengl.GL11.glIsEnabled(org.lwjgl.opengl.GL11.GL_BLEND); if (me != melange) { vider(); melange = me; } if (encours == null) encours = new Maille(); ranger(encours, d, nom, RenderSystem.getModelViewMatrix(), RenderSystem.getShaderColor(), 32); return true;
    }
    static void matrice(Matrix4f m) { for (int c = 0; c < 4; c++) for (int l = 0; l < 3; l++) b.writeFloat(m.get(c, l)); }
    public static boolean texte(FormattedCharSequence s, float x, float y, int c, boolean ombre, Matrix4f m) {
        if (!note) return false; vider(); b.writeByte(1); b.writeFloat(x); b.writeFloat(y); b.writeInt(c); b.writeBoolean(ombre); matrice(new Matrix4f(RenderSystem.getModelViewMatrix()).mul(m)); var bouts = new ArrayList<Map.Entry<Style, StringBuilder>>();
        s.accept((i, st, cp) -> { if (bouts.isEmpty() || !bouts.getLast().getKey().equals(st)) bouts.add(Map.entry(st, new StringBuilder())); bouts.getLast().getValue().appendCodePoint(cp); return true; });
        b.writeVarInt(bouts.size()); for (var e : bouts) { var st = e.getKey(); b.writeInt(st.getColor() == null ? -1 : st.getColor().getValue()); b.writeByte((st.isBold() ? 1 : 0) | (st.isItalic() ? 2 : 0) | (st.isUnderlined() ? 4 : 0) | (st.isStrikethrough() ? 8 : 0)); b.writeResourceLocation(st.getFont()); b.writeUtf(e.getValue().toString()); } ops++; return true;
    }
    public static boolean objet(ItemStack i, int x, int y, Matrix4f m) { if (!note) return false; if (i.isEmpty()) return true; vider(); b.writeByte(2); b.writeVarInt(x); b.writeVarInt(y); matrice(m); ItemStack.STREAM_CODEC.encode(b, i.copyWithCount(1)); ops++; return true; }
    public static boolean cadre(boolean mis, int x, int y, int l, int h) { if (!note) return false; vider(); var w = Minecraft.getInstance().getWindow(); float e = (float) w.getGuiScale(); b.writeByte(mis ? 4 : 5); if (mis) { b.writeFloat(x / e); b.writeFloat((w.getHeight() - y - h) / e); b.writeFloat(l / e); b.writeFloat(h / e); } ops++; return true; }

    // ————— une créature ou une machine animée —————
    static class Releve implements MultiBufferSource {
        final Map<RenderType, BufferBuilder> l = new LinkedHashMap<>(); final List<ByteBufferBuilder> o = new ArrayList<>();
        public VertexConsumer getBuffer(RenderType t) { var x = l.get(t); if (x == null) { var bb = new ByteBufferBuilder(4096); o.add(bb); l.put(t, x = new BufferBuilder(bb, t.mode(), t.format())); } return x; }
        Maille finir() {
            var m = new Maille(); for (var e : l.entrySet()) { var d = e.getValue().build(); if (d == null) continue; try { if (!(e.getKey() instanceof RenderType.CompositeRenderType c) || e.getKey().toString().contains("glint")) continue; var t = c.state().textureState.cutoutTexture(); if (t.isEmpty() || !e.getKey().format().contains(VertexFormatElement.UV0)) continue; ranger(m, d, t.get(), null, null, 512); } finally { d.close(); } }
            o.forEach(ByteBufferBuilder::close); return m;
        }
    }
}
