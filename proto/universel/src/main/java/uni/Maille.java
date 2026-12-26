package uni;

import com.mojang.blaze3d.vertex.*;
import java.util.*;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;

/** Des points, des images nommées, des couleurs : ce qu'un dessin devient pour voyager. Une image d'atlas voyage par son nom, sa place dans l'atlas n'étant pas la même chez le joueur. */
public class Maille {
    public static final int POINTS = 60_000;
    public record Image(ResourceLocation nom, ResourceLocation atlas) {}
    public final List<Image> images = new ArrayList<>(); public int[] face = {}; public short[] pos = {}, uv = {}; public int[] couleur = {}; public byte[] normale = {}; public int n;
    void assez(int k) { if (pos.length < (n + k) * 3) { int t = Math.max(64, (n + k) * 2); pos = Arrays.copyOf(pos, t * 3); uv = Arrays.copyOf(uv, t * 2); couleur = Arrays.copyOf(couleur, t); normale = Arrays.copyOf(normale, t * 3); face = Arrays.copyOf(face, t / 4 + 1); } }
    public int image(Image i) { int k = images.indexOf(i); if (k < 0) { k = images.size(); images.add(i); } return k; }
    /** Quatre points : une face. */
    public void face(int im, float[] p, float[] t, int[] c, byte[] m, float pas) {
        if (n + 4 > POINTS) return; assez(4); face[n / 4] = im;
        for (int i = 0; i < 4; i++) { for (int j = 0; j < 3; j++) { pos[n * 3 + j] = (short) Math.max(-32768, Math.min(32767, Math.round(p[i * 3 + j] * pas))); normale[n * 3 + j] = m == null ? 0 : m[i * 3 + j]; } uv[n * 2] = (short) Math.max(-32768, Math.min(32767, Math.round(t[i * 2] * 16384))); uv[n * 2 + 1] = (short) Math.max(-32768, Math.min(32767, Math.round(t[i * 2 + 1] * 16384))); couleur[n] = c[i]; n++; }
    }
    /** Ce qui ne bouge pas quand la créature s'anime : si ce résumé est le même, seuls les points voyagent. */
    public int patron() { int h = images.hashCode() * 31 + n; for (int i = 0; i < n * 2; i++) h = h * 31 + uv[i]; for (int i = 0; i < n; i++) h = h * 31 + couleur[i]; for (int i = 0; i < n / 4; i++) h = h * 31 + face[i]; return h; }
    public int places() { int h = 1; for (int i = 0; i < n * 3; i++) h = h * 31 + pos[i]; return h; }
    public void ecrire(FriendlyByteBuf b, boolean normales) {
        b.writeVarInt(images.size()); for (var i : images) { b.writeResourceLocation(i.nom); b.writeBoolean(i.atlas != null); if (i.atlas != null) b.writeResourceLocation(i.atlas); }
        b.writeVarInt(n); for (int i = 0; i < n / 4; i++) b.writeVarInt(face[i]); for (int i = 0; i < n * 2; i++) b.writeShort(uv[i]); for (int i = 0; i < n; i++) b.writeInt(couleur[i]); b.writeBoolean(normales); if (normales) b.writeBytes(normale, 0, n * 3); points(b, null);
    }
    public void points(FriendlyByteBuf b, short[] avant) { for (int a = 0; a < 3; a++) for (int i = 0; i < n; i++) b.writeShort(pos[i * 3 + a] - (avant == null ? 0 : avant[i * 3 + a])); }
    public static Maille lire(FriendlyByteBuf b) {
        var m = new Maille(); int k = b.readVarInt(); if (k < 0 || k > 500) throw new IllegalArgumentException("trop d'images");
        for (int i = 0; i < k; i++) m.images.add(new Image(b.readResourceLocation(), b.readBoolean() ? b.readResourceLocation() : null));
        int n = b.readVarInt(); if (n < 0 || n > POINTS || n % 4 != 0) throw new IllegalArgumentException("trop de points"); m.assez(n); m.n = n;
        for (int i = 0; i < n / 4; i++) { m.face[i] = b.readVarInt(); if (m.face[i] < 0 || m.face[i] >= k) throw new IllegalArgumentException("image fausse"); }
        for (int i = 0; i < n * 2; i++) m.uv[i] = b.readShort(); for (int i = 0; i < n; i++) m.couleur[i] = b.readInt(); if (b.readBoolean()) b.readBytes(m.normale, 0, n * 3); m.lirePoints(b, null); return m;
    }
    public void lirePoints(FriendlyByteBuf b, short[] avant) { for (int a = 0; a < 3; a++) for (int i = 0; i < n; i++) pos[i * 3 + a] = (short) (b.readShort() + (avant == null ? 0 : avant[i * 3 + a])); }
}
