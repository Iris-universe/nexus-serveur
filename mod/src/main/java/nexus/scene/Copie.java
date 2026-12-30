package nexus.scene;

import static org.lwjgl.opengl.GL33C.*;

import java.nio.FloatBuffer;
import java.util.*;
import org.lwjgl.BufferUtils;

/**
 * Un dessin pris ailleurs que dans une scène (un bloc, une bête, un joueur, tels que leur jeu les dessine) : des faces à quatre coins rangées par image, que notre moteur redessine lui-même.
 * L'image reste la sienne, on ne garde que son numéro sur la carte. Rien de Minecraft ici : c'est lui qui remplit (client/Empreinte).
 */
public final class Copie implements AutoCloseable {
    /** Un sommet : place, sens, image, teinte. */ private static final int N = 12; public static final int MAX = 400_000;
    private static final class Lot { final int image; final boolean fondu; float[] f = new float[N * 256]; int n, debut; Lot(int i, boolean o) { image = i; fondu = o; } }
    private final Map<Long, Lot> lots = new LinkedHashMap<>(); private int vao, vbo, ibo, sommets, coins; private boolean neuf; /** Éclairé comme une créature, ou déjà ombré face par face. */ public final boolean vivant;
    public Copie(boolean vivant) { this.vivant = vivant; }
    public void vider() { for (Lot l : lots.values()) l.n = 0; sommets = 0; neuf = true; }
    public int sommets() { return sommets; }
    public void sommet(int image, boolean fondu, float x, float y, float z, float nx, float ny, float nz, float u, float v, float r, float g, float b, float a) {
        if (sommets >= MAX) return; Lot l = lots.computeIfAbsent((long) image << 1 | (fondu ? 1 : 0), k -> new Lot(image, fondu)); int o = l.n * N; if (o == l.f.length) l.f = Arrays.copyOf(l.f, o * 2); float[] f = l.f; f[o] = x; f[o + 1] = y; f[o + 2] = z; f[o + 3] = nx; f[o + 4] = ny; f[o + 5] = nz; f[o + 6] = u; f[o + 7] = v; f[o + 8] = r; f[o + 9] = g; f[o + 10] = b; f[o + 11] = a; l.n++; sommets++; neuf = true;
    }
    private void envoyer() {
        neuf = false; if (vao == 0) { vao = glGenVertexArrays(); vbo = glGenBuffers(); ibo = glGenBuffers(); glBindVertexArray(vao); glBindBuffer(GL_ARRAY_BUFFER, vbo); int[] t = {3, 3, 2, 4}; for (int i = 0, o = 0; i < 4; o += t[i++] * 4) { glEnableVertexAttribArray(i); glVertexAttribPointer(i, t[i], GL_FLOAT, false, N * 4, o); } }
        FloatBuffer b = BufferUtils.createFloatBuffer(Math.max(1, sommets) * N); int d = 0, max = 0; for (Lot l : lots.values()) { l.debut = d; b.put(l.f, 0, l.n * N); d += l.n; max = Math.max(max, l.n); } glBindVertexArray(vao); glBindBuffer(GL_ARRAY_BUFFER, vbo); glBufferData(GL_ARRAY_BUFFER, b.flip(), GL_STREAM_DRAW); glBindBuffer(GL_ELEMENT_ARRAY_BUFFER, ibo);
        if (max > coins) { coins = Math.max(max, 4096); var i = BufferUtils.createIntBuffer(coins / 4 * 6); for (int k = 0; k + 3 < coins; k += 4) i.put(k).put(k + 1).put(k + 2).put(k).put(k + 2).put(k + 3); glBufferData(GL_ELEMENT_ARRAY_BUFFER, i.flip(), GL_STATIC_DRAW); }
    }
    /** Le programme est pris, l'image va sur l'unité 0. */
    void dessiner(boolean fondu) { if (sommets == 0) return; if (neuf) envoyer(); glBindVertexArray(vao); for (Lot l : lots.values()) { if (l.n < 4 || l.fondu != fondu) continue; glBindTexture(GL_TEXTURE_2D, l.image); glDrawElementsBaseVertex(GL_TRIANGLES, l.n / 4 * 6, GL_UNSIGNED_INT, 0, l.debut); } }
    @Override public void close() { if (vao != 0) { glDeleteVertexArrays(vao); glDeleteBuffers(vbo); glDeleteBuffers(ibo); vao = 0; coins = 0; neuf = true; } }
}
