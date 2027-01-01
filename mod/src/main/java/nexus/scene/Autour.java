package nexus.scene;

import static org.lwjgl.opengl.GL33C.*;

import org.joml.*;
import org.joml.Math;

/**
 * Tout ce qui entoure un point, dans toutes les directions : six images carrées, et à quelle distance est chaque chose. C'est ce qu'on voit dans une bouche de trou de ver, et ce que son bord ramène de derrière nous.
 * Une face à la fois : chaque image du jeu en refait une, celle qui se voit le plus d'abord. Les distances gardent le décor à sa place quand on bouge, même si sa face a quelques images de retard. Rien de Minecraft ici.
 */
public final class Autour implements AutoCloseable {
    public static final float CIEL = 1e5f; private static final int[][] DIR = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}}, HAUT = {{0, -1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}, {0, -1, 0}, {0, -1, 0}};
    int couleurs, distances, cote; private int fbo; private final boolean[] la = new boolean[6]; private final long[] quand = new long[6]; private long tour;
    /** Vers où regarde cette face, depuis le milieu de la bouche. */ public static Matrix4f vue(int f) { return new Matrix4f().setLookAlong(DIR[f][0], DIR[f][1], DIR[f][2], HAUT[f][0], HAUT[f][1], HAUT[f][2]); }
    /** Carrée, un quart de tour de large. */ public static Matrix4f projection(float pres, float loin) { return new Matrix4f().setPerspective((float) (java.lang.Math.PI / 2), 1, pres, loin); }
    public boolean complet() { for (boolean b : la) if (!b) return false; return true; }
    public void oublier() { java.util.Arrays.fill(la, false); }
    /** La face à refaire : jamais vue, sinon la plus vieille, en comptant double ce qui est vers `vers` (où part un rayon qui entre tout droit). */
    public int prochaine(Vector3f vers) { int m = 0; double best = -1; for (int i = 0; i < 6; i++) { double a = !la[i] ? 1e6 : (tour - quand[i]) * (1 + 2.2 * Math.max(0, DIR[i][0] * vers.x + DIR[i][1] * vers.y + DIR[i][2] * vers.z)); if (!la[i]) a += DIR[i][0] * vers.x + DIR[i][1] * vers.y + DIR[i][2] * vers.z; if (a > best) { best = a; m = i; } } return m; }
    private static int prog, vao;
    private static final String V = """
        #version 150 core
        out vec2 vU; void main() { vec2 q = vec2(gl_VertexID == 1 ? 3.0 : -1.0, gl_VertexID == 2 ? 3.0 : -1.0); vU = q * 0.5 + 0.5; gl_Position = vec4(q, 0.0, 1.0); }
        """, F = """
        #version 150 core
        in vec2 vU; uniform sampler2D sImage, sFond; uniform mat4 uInv; uniform vec2 uPas, uCoupe; out vec4 c; out vec4 d;
        void main() { vec3 s = vec3(0.0); for (int i = 0; i < 4; i++) s += textureLod(sImage, 0.5 + (vU - 0.5) * uCoupe + uPas * vec2(float(i & 1) - 0.5, float(i >> 1) - 0.5), 0.0).rgb; c = vec4(s * 0.25, 1.0); float z = textureLod(sFond, 0.5 + (vU - 0.5) * uCoupe, 0.0).r; vec4 q = uInv * vec4(vU * 2.0 - 1.0, z * 2.0 - 1.0, 1.0); d = vec4(z >= 1.0 ? 1e5 : min(1e5, length(q.xyz / q.w)), 0.0, 0.0, 1.0); }
        """;
    /** L'image qui vient d'être dessinée par `vue(f)` devient cette face ; plus large que haute, on en prend le carré du milieu. projection : celle de ce carré. cote : sa taille, en points. */
    public void prendre(int f, int image, int fond, int l, int h, Matrix4f projection, int cote) {
        int[] g = Bouche.ETAT.garder(); int[] v = Bouche.ETAT.vp; try { if (prog == 0) { prog = Bouche.nuance(V, F, "c", "d"); vao = glGenVertexArrays(); } if (this.cote != cote) tailler(cote); if (fbo == 0) fbo = glGenFramebuffers();
            glBindFramebuffer(GL_DRAW_FRAMEBUFFER, fbo); glFramebufferTexture2D(GL_DRAW_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_CUBE_MAP_POSITIVE_X + f, couleurs, 0); glFramebufferTexture2D(GL_DRAW_FRAMEBUFFER, GL_COLOR_ATTACHMENT1, GL_TEXTURE_CUBE_MAP_POSITIVE_X + f, distances, 0); glDrawBuffers(new int[]{GL_COLOR_ATTACHMENT0, GL_COLOR_ATTACHMENT1});
            glViewport(0, 0, cote, cote); glDisable(GL_DEPTH_TEST); glDisable(GL_BLEND); glDisable(GL_CULL_FACE); glDisable(GL_STENCIL_TEST); glColorMask(true, true, true, true); glUseProgram(prog); glActiveTexture(GL_TEXTURE0); glBindTexture(GL_TEXTURE_2D, image); glActiveTexture(GL_TEXTURE1); glBindTexture(GL_TEXTURE_2D, fond); glUniform1i(glGetUniformLocation(prog, "sFond"), 1); glUniform2f(glGetUniformLocation(prog, "uPas"), .5f / cote * h / l, .5f / cote); glUniform2f(glGetUniformLocation(prog, "uCoupe"), Math.min(1, h / (float) l), 1); glUniformMatrix4fv(glGetUniformLocation(prog, "uInv"), false, new Matrix4f(projection).invert().get(new float[16]));
            glBindVertexArray(vao); glDrawArrays(GL_TRIANGLES, 0, 3); glActiveTexture(GL_TEXTURE0); glBindTexture(GL_TEXTURE_CUBE_MAP, couleurs); glGenerateMipmap(GL_TEXTURE_CUBE_MAP); glBindTexture(GL_TEXTURE_CUBE_MAP, 0); la[f] = true; quand[f] = ++tour;
        } finally { Bouche.ETAT.rendre(g); glViewport(v[0], v[1], v[2], v[3]); }
    }
    // --- une toile carrée où dessiner une face, quand on n'a pas mieux sous la main ---
    private static int toile, toileC, toileP, toileN;
    /** `dessin` reçoit la vue et la projection de la face, et dessine tout ce qu'il y a autour du milieu de la bouche. */
    public void peindre(int f, int cote, java.util.function.BiConsumer<Matrix4f, Matrix4f> dessin) {
        int[] g = Bouche.ETAT.garder(), v = Bouche.ETAT.vp.clone(); Matrix4f p = projection(.05f, 20000); try {
            if (toile == 0) { toile = glGenFramebuffers(); toileC = glGenTextures(); toileP = glGenTextures(); } glActiveTexture(GL_TEXTURE0); if (toileN != cote) { toileN = cote; for (int k = 0; k < 2; k++) { glBindTexture(GL_TEXTURE_2D, k == 0 ? toileC : toileP); glTexImage2D(GL_TEXTURE_2D, 0, k == 0 ? GL_RGBA8 : GL_DEPTH24_STENCIL8, cote, cote, 0, k == 0 ? GL_RGBA : GL_DEPTH_STENCIL, k == 0 ? GL_UNSIGNED_BYTE : GL_UNSIGNED_INT_24_8, 0L); for (int q : new int[]{GL_TEXTURE_MIN_FILTER, GL_TEXTURE_MAG_FILTER}) glTexParameteri(GL_TEXTURE_2D, q, k == 0 ? GL_LINEAR : GL_NEAREST); for (int q : new int[]{GL_TEXTURE_WRAP_S, GL_TEXTURE_WRAP_T}) glTexParameteri(GL_TEXTURE_2D, q, GL_CLAMP_TO_EDGE); } glBindFramebuffer(GL_FRAMEBUFFER, toile); glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, toileC, 0); glFramebufferTexture2D(GL_FRAMEBUFFER, GL_DEPTH_STENCIL_ATTACHMENT, GL_TEXTURE_2D, toileP, 0); }
            glBindFramebuffer(GL_FRAMEBUFFER, toile); glViewport(0, 0, cote, cote); glDepthMask(true); glColorMask(true, true, true, true); glClearColor(0, 0, 0, 1); glClearDepth(1); glClear(GL_COLOR_BUFFER_BIT | GL_DEPTH_BUFFER_BIT | GL_STENCIL_BUFFER_BIT); dessin.accept(vue(f), new Matrix4f(p));
        } finally { Bouche.ETAT.rendre(g); glViewport(v[0], v[1], v[2], v[3]); } prendre(f, toileC, toileP, cote, cote, p, cote);
    }
    /** Pour les essais : chaque direction a sa couleur, à l'infini. */
    public void mire(int n) { int[] g = Bouche.ETAT.garder(); tailler(n); java.nio.ByteBuffer b = org.lwjgl.BufferUtils.createByteBuffer(n * n * 4); float[] z = new float[n * n]; java.util.Arrays.fill(z, CIEL); Vector3f d = new Vector3f(); glPixelStorei(GL_UNPACK_ALIGNMENT, 4); for (int f = 0; f < 6; f++) { Matrix4f m = vue(f).invert(); b.clear(); for (int y = 0; y < n; y++) for (int x = 0; x < n; x++) { m.transformDirection(d.set((x + .5f) / n * 2 - 1, (y + .5f) / n * 2 - 1, -1)).normalize(); for (int k = 0; k < 3; k++) b.put((byte) Math.round((d.get(k) * .5f + .5f) * 255)); b.put((byte) -1); } glBindTexture(GL_TEXTURE_CUBE_MAP, couleurs); glTexSubImage2D(GL_TEXTURE_CUBE_MAP_POSITIVE_X + f, 0, 0, 0, n, n, GL_RGBA, GL_UNSIGNED_BYTE, b.flip()); glBindTexture(GL_TEXTURE_CUBE_MAP, distances); glTexSubImage2D(GL_TEXTURE_CUBE_MAP_POSITIVE_X + f, 0, 0, 0, n, n, GL_RED, GL_FLOAT, z); la[f] = true; } glBindTexture(GL_TEXTURE_CUBE_MAP, couleurs); glGenerateMipmap(GL_TEXTURE_CUBE_MAP); glBindTexture(GL_TEXTURE_CUBE_MAP, 0); Bouche.ETAT.rendre(g); }
    private void tailler(int n) {
        effacer(); cote = n; oublier(); couleurs = glGenTextures(); distances = glGenTextures(); for (int k = 0; k < 2; k++) { glBindTexture(GL_TEXTURE_CUBE_MAP, k == 0 ? couleurs : distances); for (int i = 0; i < 6; i++) glTexImage2D(GL_TEXTURE_CUBE_MAP_POSITIVE_X + i, 0, k == 0 ? GL_RGBA8 : GL_R32F, n, n, 0, k == 0 ? GL_RGBA : GL_RED, k == 0 ? GL_UNSIGNED_BYTE : GL_FLOAT, 0L);
            glTexParameteri(GL_TEXTURE_CUBE_MAP, GL_TEXTURE_MAG_FILTER, k == 0 ? GL_LINEAR : GL_NEAREST); glTexParameteri(GL_TEXTURE_CUBE_MAP, GL_TEXTURE_MIN_FILTER, k == 0 ? GL_LINEAR_MIPMAP_LINEAR : GL_NEAREST); for (int w : new int[]{GL_TEXTURE_WRAP_S, GL_TEXTURE_WRAP_T, GL_TEXTURE_WRAP_R}) glTexParameteri(GL_TEXTURE_CUBE_MAP, w, GL_CLAMP_TO_EDGE); if (k == 0) glGenerateMipmap(GL_TEXTURE_CUBE_MAP); } glBindTexture(GL_TEXTURE_CUBE_MAP, 0);
    }
    private void effacer() { if (couleurs != 0) { glDeleteTextures(couleurs); glDeleteTextures(distances); couleurs = distances = 0; cote = 0; } }
    @Override public void close() { effacer(); if (fbo != 0) { glDeleteFramebuffers(fbo); fbo = 0; } oublier(); }
}
