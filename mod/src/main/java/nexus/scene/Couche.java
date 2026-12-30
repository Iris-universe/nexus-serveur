package nexus.scene;

import static org.lwjgl.opengl.GL33C.*;

import java.nio.*;
import java.util.*;
import org.joml.*;
import org.joml.Math;
import org.lwjgl.BufferUtils;

/**
 * Une image à part, où une apparition se dessine entière avant d'être posée sur celle du jeu (docs/APPARITIONS.md) : créature de Doom, corps de Quake, bloc ou joueur de Minecraft, tout passe par ici, donc tout a la même profondeur, le même fondu, le même air.
 * ouvrir(), puis Peintre.apparaitre() ou copie(), puis poser(). Rien de Minecraft : il ne prête que la projection et l'image d'arrivée.
 */
public final class Couche implements AutoCloseable {
    private int fbo, image, fond, l, h, vide, pCopie, pTache, pPoser; private final Map<Integer, Map<String, Integer>> lieux = new HashMap<>(); private final FloatBuffer m16 = BufferUtils.createFloatBuffer(16); private int[] garde; private final Peintre etat = new Peintre(); private int vers;
    private int u(int p, String n) { return lieux.computeIfAbsent(p, k -> new HashMap<>()).computeIfAbsent(n, k -> glGetUniformLocation(p, k)); }
    private static int programme(String v, String f, String... a) {
        int p = glCreateProgram(); for (int i = 0; i < 2; i++) { int s = glCreateShader(i == 0 ? GL_VERTEX_SHADER : GL_FRAGMENT_SHADER); glShaderSource(s, i == 0 ? v : f); glCompileShader(s); if (glGetShaderi(s, GL_COMPILE_STATUS) == 0) throw new IllegalStateException("shader d'apparition : " + glGetShaderInfoLog(s)); glAttachShader(p, s); glDeleteShader(s); }
        for (int i = 0; i < a.length; i++) glBindAttribLocation(p, i, a[i]); glLinkProgram(p); if (glGetProgrami(p, GL_LINK_STATUS) == 0) throw new IllegalStateException("shader d'apparition : " + glGetProgramInfoLog(p)); glUseProgram(p); for (var e : Map.of("sImage", 0, "sOmbre", 1, "sDeux", 3).entrySet()) { int k = glGetUniformLocation(p, e.getKey()); if (k >= 0) glUniform1i(k, e.getValue()); } return p;
    }
    private void preparer(int large, int haut) {
        if (vide == 0) { vide = glGenVertexArrays(); pCopie = programme(Nuances.COPIE_V, Nuances.COPIE_F, "aP", "aN", "aU", "aC"); pTache = programme(Nuances.TACHE_V, Nuances.TACHE_F); pPoser = programme(PLEIN, Nuances.COUCHE_F); fbo = glGenFramebuffers(); image = glGenTextures(); fond = glGenTextures(); }
        if (l == large && h == haut) return; l = large; h = haut; glActiveTexture(GL_TEXTURE0); for (int i = 0; i < 2; i++) { glBindTexture(GL_TEXTURE_2D, i == 0 ? image : fond); if (i == 0) glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, l, h, 0, GL_RGBA, GL_UNSIGNED_BYTE, (ByteBuffer) null); else glTexImage2D(GL_TEXTURE_2D, 0, GL_DEPTH_COMPONENT32F, l, h, 0, GL_DEPTH_COMPONENT, GL_FLOAT, (ByteBuffer) null); for (int k : new int[]{GL_TEXTURE_MIN_FILTER, GL_TEXTURE_MAG_FILTER}) glTexParameteri(GL_TEXTURE_2D, k, i == 0 ? GL_LINEAR : GL_NEAREST); for (int k : new int[]{GL_TEXTURE_WRAP_S, GL_TEXTURE_WRAP_T}) glTexParameteri(GL_TEXTURE_2D, k, GL_CLAMP_TO_EDGE); }
        glBindFramebuffer(GL_FRAMEBUFFER, fbo); glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, image, 0); glFramebufferTexture2D(GL_FRAMEBUFFER, GL_DEPTH_ATTACHMENT, GL_TEXTURE_2D, fond, 0); if (glCheckFramebufferStatus(GL_FRAMEBUFFER) != GL_FRAMEBUFFER_COMPLETE) throw new IllegalStateException("couche refusée");
    }
    private static final String PLEIN = """
        #version 150 core
        out vec2 vU; void main() { vU = vec2(gl_VertexID & 1, gl_VertexID >> 1) * 2.0; gl_Position = vec4(vU * 2.0 - 1.0, 0.0, 1.0); }
        """;
    /** L'image où l'on dessinait est retenue : `poser` y revient. */
    public void ouvrir(int large, int haut) {
        garde = etat.garder(); vers = garde[14]; preparer(Math.max(1, large), Math.max(1, haut)); glBindFramebuffer(GL_FRAMEBUFFER, fbo); glViewport(0, 0, l, h); glColorMask(true, true, true, true); glDepthMask(true); glDisable(GL_STENCIL_TEST); glDisable(GL_CULL_FACE); glClearBufferfv(GL_COLOR, 0, new float[4]); glClearBufferfv(GL_DEPTH, 0, new float[]{1}); glEnable(GL_DEPTH_TEST); glDepthFunc(GL_LEQUAL); glDisable(GL_BLEND); for (int i = 0; i < 2; i++) glDisable(GL_CLIP_DISTANCE0 + i);
    }
    private void mat(int p, Matrix4f m) { m.get(m16); glUniformMatrix4fv(u(p, "uVP"), false, m16); }
    /** Une tache sous chacun : x, y, z depuis l'œil, rayon. À faire en premier. */
    public void taches(Matrix4f vp, List<float[]> t) { if (t.isEmpty()) return; glUseProgram(pTache); mat(pTache, vp); glBindVertexArray(vide); glEnable(GL_BLEND); glBlendFuncSeparate(GL_ZERO, GL_ONE, GL_ONE, GL_ONE_MINUS_SRC_ALPHA); for (float[] a : t) { glUniform4f(u(pTache, "uOu"), a[0], a[1], a[2], a[3]); glDrawArrays(GL_TRIANGLE_STRIP, 0, 4); } glDisable(GL_BLEND); }
    /** Un dessin copié. de : sa place depuis l'œil ; tour : son angle ; bulle : centre depuis l'œil et rayon, ou null. */
    public void copie(Matrix4f vp, Copie c, Vector3f de, float tour, float lumiere, float[] bulle) {
        if (c.sommets() == 0) return; glUseProgram(pCopie); mat(pCopie, vp); glUniform3f(u(pCopie, "uDe"), de.x, de.y, de.z); glUniform2f(u(pCopie, "uTour"), (float) java.lang.Math.cos(tour), (float) java.lang.Math.sin(tour)); glUniform1f(u(pCopie, "uIci"), java.lang.Math.max(.02f, lumiere)); glUniform4f(u(pCopie, "uBulle"), bulle == null ? 0 : bulle[0], bulle == null ? 0 : bulle[1], bulle == null ? 0 : bulle[2], bulle == null ? 0 : bulle[3]); glUniform1i(u(pCopie, "uVivant"), c.vivant ? 1 : 0); glActiveTexture(GL_TEXTURE0);
        glDisable(GL_CULL_FACE); glDisable(GL_BLEND); glDepthMask(true); glUniform1f(u(pCopie, "uSeuil"), .1f); c.dessiner(false); glEnable(GL_BLEND); glBlendFunc(GL_ONE, GL_ONE_MINUS_SRC_ALPHA); glUniform1f(u(pCopie, "uSeuil"), .02f); c.dessiner(true); glDisable(GL_BLEND);
    }
    private final float[] brume = new float[4]; private Matrix4f inverse = new Matrix4f(); private float couleurs = 1;
    /** L'air d'ici, pour la prochaine `poser` : la brume (couleur, un sur sa portée ; 0 : aucune), l'inverse de la vue et de la projection, et ce qu'il reste des couleurs. */
    public void air(float[] b, Matrix4f inv, float c) { System.arraycopy(b, 0, brume, 0, 4); inverse = inv; couleurs = c; }
    /** Sur l'image du jeu, devant ce qui est derrière et derrière ce qui est devant. force : 0 à 1 ; vague : combien l'air ondule (0 : rien ne bouge). */
    public void poser(float force, double heure, float vague) {
        glBindFramebuffer(GL_FRAMEBUFFER, vers); glViewport(etat.vp[0], etat.vp[1], etat.vp[2], etat.vp[3]); glUseProgram(pPoser); glUniform1f(u(pPoser, "uForce"), java.lang.Math.clamp(force, 0f, 1f)); glUniform1f(u(pPoser, "uHeure"), (float) (heure % 4096)); glUniform1f(u(pPoser, "uVague"), vague); glUniform2f(u(pPoser, "uPoint"), 1f / l, 1f / h); glUniform4f(u(pPoser, "uBrume"), brume[0], brume[1], brume[2], brume[3]); glUniform1f(u(pPoser, "uCouleurs"), couleurs); inverse.get(m16); glUniformMatrix4fv(u(pPoser, "uInverse"), false, m16); glActiveTexture(GL_TEXTURE1); glBindTexture(GL_TEXTURE_2D, fond); glActiveTexture(GL_TEXTURE0); glBindTexture(GL_TEXTURE_2D, image);
        glEnable(GL_DEPTH_TEST); glDepthFunc(GL_LEQUAL); glDepthMask(false); glColorMask(true, true, true, false); glEnable(GL_BLEND); glBlendFunc(GL_ONE, GL_ONE_MINUS_SRC_ALPHA); glBindVertexArray(vide); glDrawArrays(GL_TRIANGLES, 0, 3); refermer();
    }
    /** Rend au jeu la carte graphique comme elle était ; seul, si le dessin a raté en route. */
    public void refermer() { if (garde != null) { etat.rendre(garde); garde = null; } }
    @Override public void close() { if (vide == 0) return; glDeleteVertexArrays(vide); glDeleteProgram(pCopie); glDeleteProgram(pTache); glDeleteProgram(pPoser); glDeleteFramebuffers(fbo); glDeleteTextures(image); glDeleteTextures(fond); vide = l = h = 0; lieux.clear(); }
}
