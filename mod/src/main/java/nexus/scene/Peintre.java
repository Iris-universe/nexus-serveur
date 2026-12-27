package nexus.scene;

import static org.lwjgl.opengl.GL33C.*;

import java.nio.*;
import java.util.*;
import org.joml.*;
import org.joml.Math;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL;
import org.lwjgl.stb.STBImage;

/**
 * Dessine une scène dans l'image en cours, sans rien savoir de Minecraft : OpenGL seulement. La même scène pour tous, plus fine sur un PC plus puissant (Qualite).
 * Tout ce que la carte graphique avait avant est remis après.
 */
public final class Peintre implements AutoCloseable {
    /** ombre : côté de la carte des ombres (0 : aucune) ; doux : flou de ses bords ; finesse : un détail plus fin de loin ; vue : jusqu'où, en part de la brume. */
    public enum Qualite { LEGERE(0, 0, 0, .45f, .6f, 4, .4f), MOYENNE(1024, 28, 1, .8f, 1, 8, .7f), HAUTE(2048, 42, 1, 1.4f, 1, 14, 1), ULTRA(4096, 70, 2, 2.6f, 1, 24, 1);
        final int ombre, loin, doux, points; final float finesse, vue, grains; Qualite(int o, int l, int d, float f, float v, int p, float g) { ombre = o; loin = l; doux = d; finesse = f; vue = v; points = p; grains = g; } }
    public Qualite qualite = Qualite.MOYENNE; /** Sinon la qualité suit le temps que prend chaque image. */ public boolean fixe;

    private static final class Niveau { int vao, vbo, ibo; Forme.Part[] parts; int triangles; }
    private static final class Vue { Niveau[] n; Forme f; int[] images; }
    private final List<Vue> formes = new ArrayList<>(); private final Deque<Runnable> aCharger = new ArrayDeque<>(); private final int[] progs = new int[7]; private final Map<Integer, Map<String, Integer>> lieux = new HashMap<>(); private int instances, vaoVide, grainsV, grainsB, trouV, trouB, ombreT, ombreF, ombreC, requetes[], tourR; private long octets; private boolean pret; private Scene scene;
    private final FloatBuffer m16 = BufferUtils.createFloatBuffer(16); private FloatBuffer tampon = BufferUtils.createFloatBuffer(16 * 4096); private final FloatBuffer osB = BufferUtils.createFloatBuffer(768);
    /** Ce qui s'est passé à la dernière image. */ public int triangles, dessins, instancesVues; public float msCarte, msFil; public String carte = "";
    /** Une image dressée face à l'œil : sa figure, sa place, où elle regarde, sa lumière. */ public record Dresse(int figure, double x, double y, double z, float lacet, float lumiere, int drapeaux) {}
    /** Ce qu'on a mis sur la carte pour une image : sa texture, son poids, celles qui la suivent. */ private static final class Texture { int t; long poids; String sha; Scene.Lecture lecture; int[] suite; } private final Map<Integer, Texture> parTexture = new HashMap<>(); private final Map<String, Texture> parSha = new HashMap<>(); private int casesB, casesT, dressesV, dressesB; private float[] cases = new float[1024];
    public static final long MEMOIRE = 768L << 20;

    public record Porte(Vector3d p, Vector3f droite, Vector3f normale, float[] contour) {}
    /** Une chose qui bouge : forme, place, et ses os si elle en a. */
    public static final class Mobile { public int forme; public final Matrix4f m = new Matrix4f(); public float echelle = 1; public final float[] teinte = {1, 1, 1}; public float glisse; public float[] os; public boolean cache; }

    // --- charger -----------------------------------------------------------------------------------------------------------
    /** Une forme déjà lue et vérifiée. Ses morceaux partent vers la carte petit à petit (`avancer`). */
    public void forme(int rang, Forme f) {
        while (formes.size() <= rang) formes.add(null); Vue v = new Vue(); v.f = f; v.n = new Niveau[f.niveaux.length]; v.images = new int[f.images.length]; for (int i = 0; i < f.niveaux.length; i++) { int k = i; aCharger.add(() -> v.n[k] = niveau(f.niveaux[k])); } for (int i = 0; i < f.images.length; i++) { int k = i; aCharger.add(() -> v.images[k] = f.images[k] != null ? image(f.images[k]) : -1 - commune(f.communes[k])); } aCharger.add(() -> formes.set(rang, v));
    }
    /** Une image que plusieurs formes se partagent : une seule fois sur la carte. À donner avant les formes. */
    public void image(String nom, String sha, ByteBuffer png, Scene.Lecture l) { aCharger.addFirst(() -> { long a = octets; Texture q = new Texture(); q.t = image(png, l); q.poids = octets - a; q.sha = sha; q.lecture = l; parSha.put(sha, q); parTexture.put(q.t, q); communes.put(nom, q.t); }); }
    /** Déjà sur la carte, d'un autre lieu du même univers ? */
    public boolean connue(String nom, String sha) { Texture q = parSha.get(sha); if (q == null) return false; communes.put(nom, q.t); return true; }
    /** Un autre lieu : les formes s'en vont, les images attendent de savoir si elles resservent. */
    public void recommencer() { aCharger.clear(); if (pret) for (Vue v : formes) if (v != null) effacer(v); formes.clear(); communes.clear(); scene = null; statique = null; octets = 0; for (Texture q : parSha.values()) octets += q.poids; }
    private void effacer(Vue v) { for (Niveau n : v.n) if (n != null) { glDeleteVertexArrays(n.vao); glDeleteBuffers(n.vbo); glDeleteBuffers(n.ibo); } for (int i : v.images) if (i > 0) glDeleteTextures(i); }
    private final Map<String, Integer> communes = new HashMap<>();
    private int commune(String n) { Integer t = communes.get(n); if (t == null) throw new IllegalArgumentException("image inconnue"); return t; }
    /** true : tout est sur la carte. Au plus `ms` par image. */
    public boolean avancer(float ms) { if (!pret) preparer(); if (aCharger.isEmpty()) return true; long t = System.nanoTime(); int[] g = garder(); try { do aCharger.poll().run(); while (!aCharger.isEmpty() && System.nanoTime() - t < ms * 1e6f); } finally { rendre(g); } return aCharger.isEmpty(); }
    public void scene(Scene s) {
        scene = s; statique = null; Set<Integer> la = new HashSet<>(communes.values()); parSha.values().removeIf(q -> { if (la.contains(q.t)) return false; glDeleteTextures(q.t); parTexture.remove(q.t); tailles.remove(q.t); octets -= q.poids; return true; });
        for (Texture q : parTexture.values()) { q.suite = null; if (q.lecture.suite().length > 1) { q.suite = new int[q.lecture.suite().length]; for (int i = 0; i < q.suite.length; i++) q.suite[i] = commune(q.lecture.suite()[i]); } }
    }
    private int suivie(int t, double heure) { Texture q = parTexture.get(t); return q == null || q.suite == null ? t : q.suite[(int) (((long) java.lang.Math.floor(heure / q.lecture.periode()) % q.suite.length + q.suite.length) % q.suite.length)]; }
    public long octets() { return octets; }
    private void compte(long n) { octets += n; if (octets > MEMOIRE) throw new IllegalArgumentException("scène trop lourde pour la carte graphique"); }
    private Niveau niveau(Forme.Niveau f) {
        Niveau n = new Niveau(); compte(f.sommets().limit() + f.indices().limit() * 4L); n.vao = glGenVertexArrays(); glBindVertexArray(n.vao); n.vbo = glGenBuffers(); glBindBuffer(GL_ARRAY_BUFFER, n.vbo); glBufferData(GL_ARRAY_BUFFER, f.sommets(), GL_STATIC_DRAW); int p = Forme.PAS;
        for (int i = 0; i < 6; i++) glEnableVertexAttribArray(i); glVertexAttribPointer(0, 3, GL_FLOAT, false, p, 0); glVertexAttribPointer(1, 4, GL_BYTE, true, p, 12); glVertexAttribPointer(2, 4, GL_UNSIGNED_SHORT, true, p, 16); glVertexAttribPointer(3, 2, GL_FLOAT, false, p, 24); glVertexAttribPointer(4, 4, GL_UNSIGNED_BYTE, false, p, 32); glVertexAttribPointer(5, 4, GL_UNSIGNED_BYTE, true, p, 36);
        glBindBuffer(GL_ARRAY_BUFFER, instances); for (int i = 0; i < 4; i++) { glEnableVertexAttribArray(6 + i); glVertexAttribPointer(6 + i, 4, GL_FLOAT, false, 64, i * 16L); glVertexAttribDivisor(6 + i, 1); }
        n.ibo = glGenBuffers(); glBindBuffer(GL_ELEMENT_ARRAY_BUFFER, n.ibo); glBufferData(GL_ELEMENT_ARRAY_BUFFER, f.indices(), GL_STATIC_DRAW); n.parts = f.parts(); n.triangles = f.triangles(); glBindVertexArray(0); return n;
    }
    private int image(ByteBuffer png) { return image(png, null); }
    private int image(ByteBuffer png, Scene.Lecture l) {
        int[] w = {0}, h = {0}, c = {0}; ByteBuffer b = STBImage.stbi_load_from_memory(png, w, h, c, 4); if (b == null || w[0] > Forme.IMAGE || h[0] > Forme.IMAGE) throw new IllegalArgumentException("image illisible"); compte(w[0] * h[0] * 5L); int t = glGenTextures(); glBindTexture(GL_TEXTURE_2D, t);
        glPixelStorei(GL_UNPACK_ROW_LENGTH, 0); glPixelStorei(GL_UNPACK_SKIP_PIXELS, 0); glPixelStorei(GL_UNPACK_SKIP_ROWS, 0); glPixelStorei(GL_UNPACK_ALIGNMENT, 4); glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, w[0], h[0], 0, GL_RGBA, GL_UNSIGNED_BYTE, b); STBImage.stbi_image_free(b); glGenerateMipmap(GL_TEXTURE_2D); glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR_MIPMAP_LINEAR); glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, l != null && l.net() ? GL_NEAREST : GL_LINEAR); if (l != null && l.net()) glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST_MIPMAP_LINEAR); if (l != null && (l.page() || l.bord())) { glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE); if (l.page()) { glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE); glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAX_LEVEL, 1); return t; } }
        if ((l == null || !l.net()) && GL.getCapabilities().GL_EXT_texture_filter_anisotropic) glTexParameterf(GL_TEXTURE_2D, 0x84FE, Math.min(8, glGetFloat(0x84FF))); return t;
    }
    private static final int FORME = 0, OMBRE = 1, CIEL = 2, TROU = 3, GRAIN = 4, DRESSE = 5, CALQUE = 6;
    private void preparer() {
        int[] g = garder(); try {
            carte = glGetString(GL_RENDERER) + " · OpenGL " + glGetString(GL_VERSION); String[] a = {"aP", "aN", "aC", "aU", "aJ", "aW", "i0", "i1", "i2", "i3"}; progs[FORME] = programme(Nuances.FORME_V, Nuances.FORME_F, a); progs[OMBRE] = programme(Nuances.FORME_V, Nuances.OMBRE_F, a); progs[CIEL] = programme(Nuances.PLEIN_V, Nuances.CIEL_F); progs[TROU] = programme(Nuances.TROU_V, Nuances.TROU_F, "aP"); progs[GRAIN] = programme(Nuances.GRAIN_V, Nuances.GRAIN_F, "aPT", "aK"); progs[DRESSE] = programme(Nuances.DRESSE_V, Nuances.DRESSE_F, "aD", "aR", "aQ", "aF"); progs[CALQUE] = programme(Nuances.CALQUE_V, Nuances.CALQUE_F);
            casesB = glGenBuffers(); casesT = glGenTextures(); glBindBuffer(GL_TEXTURE_BUFFER, casesB); glBufferData(GL_TEXTURE_BUFFER, 4096, GL_STREAM_DRAW); glActiveTexture(GL_TEXTURE2); glBindTexture(GL_TEXTURE_BUFFER, casesT); glTexBuffer(GL_TEXTURE_BUFFER, GL_R32F, casesB); glActiveTexture(GL_TEXTURE0); glBindBuffer(GL_TEXTURE_BUFFER, 0);
            dressesV = glGenVertexArrays(); dressesB = glGenBuffers(); glBindVertexArray(dressesV); glBindBuffer(GL_ARRAY_BUFFER, dressesB); for (int i = 0; i < 4; i++) { glEnableVertexAttribArray(i); glVertexAttribPointer(i, i == 3 ? 1 : 4, GL_FLOAT, false, 52, i * 16L); glVertexAttribDivisor(i, 1); }
            instances = glGenBuffers(); vaoVide = glGenVertexArrays(); trouV = glGenVertexArrays(); trouB = glGenBuffers(); glBindVertexArray(trouV); glBindBuffer(GL_ARRAY_BUFFER, trouB); glEnableVertexAttribArray(0); glVertexAttribPointer(0, 3, GL_FLOAT, false, 12, 0); grainsV = glGenVertexArrays(); grainsB = glGenBuffers(); glBindVertexArray(grainsV); glBindBuffer(GL_ARRAY_BUFFER, grainsB); for (int i = 0; i < 2; i++) { glEnableVertexAttribArray(i); glVertexAttribPointer(i, 4, GL_FLOAT, false, 32, i * 16L); glVertexAttribDivisor(i, 1); }
            requetes = new int[8]; glGenQueries(requetes); pret = true;
        } finally { rendre(g); }
    }
    private int programme(String v, String f, String... attributs) {
        int p = glCreateProgram(); for (int i = 0; i < 2; i++) { int s = glCreateShader(i == 0 ? GL_VERTEX_SHADER : GL_FRAGMENT_SHADER); glShaderSource(s, i == 0 ? v : f); glCompileShader(s); if (glGetShaderi(s, GL_COMPILE_STATUS) == 0) throw new IllegalStateException("shader de scène : " + glGetShaderInfoLog(s)); glAttachShader(p, s); glDeleteShader(s); }
        for (int i = 0; i < attributs.length; i++) glBindAttribLocation(p, i, attributs[i]); glLinkProgram(p); if (glGetProgrami(p, GL_LINK_STATUS) == 0) throw new IllegalStateException("shader de scène : " + glGetProgramInfoLog(p)); lieux.put(p, new HashMap<>()); glUseProgram(p); int k = glGetUniformLocation(p, "sOmbre"); if (k >= 0) glUniform1i(k, 1); k = glGetUniformLocation(p, "sImage"); if (k >= 0) glUniform1i(k, 0); k = glGetUniformLocation(p, "sCases"); if (k >= 0) glUniform1i(k, 2); return p;
    }

    // --- l'état de la carte -------------------------------------------------------------------------------------------------
    private static final int[] INTERRUPTEURS = {GL_BLEND, GL_DEPTH_TEST, GL_CULL_FACE, GL_STENCIL_TEST, GL_SCISSOR_TEST, GL_DEPTH_CLAMP, GL_CLIP_DISTANCE0, GL_POLYGON_OFFSET_FILL, GL_COLOR_LOGIC_OP};
    private final int[] vp = new int[4]; private final ByteBuffer masque = BufferUtils.createByteBuffer(4);
    private int[] garder() {
        int[] g = new int[42]; g[3] = glGetInteger(GL_ACTIVE_TEXTURE); glActiveTexture(GL_TEXTURE2); g[40] = glGetInteger(GL_TEXTURE_BINDING_BUFFER); g[0] = glGetInteger(GL_CURRENT_PROGRAM); g[1] = glGetInteger(GL_VERTEX_ARRAY_BINDING); g[2] = glGetInteger(GL_ARRAY_BUFFER_BINDING); for (int i = 0; i < 2; i++) { glActiveTexture(GL_TEXTURE0 + i); g[4 + i] = glGetInteger(GL_TEXTURE_BINDING_2D); g[6 + i] = glGetInteger(GL_SAMPLER_BINDING); glBindSampler(i, 0); }
        g[8] = glGetInteger(GL_DEPTH_FUNC); g[9] = glGetInteger(GL_DEPTH_WRITEMASK); g[10] = glGetInteger(GL_BLEND_SRC_RGB); g[11] = glGetInteger(GL_BLEND_DST_RGB); g[12] = glGetInteger(GL_BLEND_SRC_ALPHA); g[13] = glGetInteger(GL_BLEND_DST_ALPHA); g[14] = glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING); g[15] = glGetInteger(GL_READ_FRAMEBUFFER_BINDING); g[16] = glGetInteger(GL_CULL_FACE_MODE); g[17] = glGetInteger(GL_STENCIL_FUNC); g[18] = glGetInteger(GL_STENCIL_REF); g[19] = glGetInteger(GL_STENCIL_VALUE_MASK); g[20] = glGetInteger(GL_STENCIL_WRITEMASK); g[21] = glGetInteger(GL_STENCIL_FAIL); g[22] = glGetInteger(GL_STENCIL_PASS_DEPTH_FAIL); g[23] = glGetInteger(GL_STENCIL_PASS_DEPTH_PASS);
        for (int i = 0; i < INTERRUPTEURS.length; i++) g[24 + i] = glIsEnabled(INTERRUPTEURS[i]) ? 1 : 0; glGetBooleanv(GL_COLOR_WRITEMASK, masque); g[33] = masque.get(0) | masque.get(1) << 1 | masque.get(2) << 2 | masque.get(3) << 3; g[34] = glGetInteger(GL_BLEND_EQUATION_RGB); g[35] = glGetInteger(GL_FRONT_FACE); g[36] = glGetInteger(GL_PIXEL_UNPACK_BUFFER_BINDING); g[37] = glGetInteger(GL_UNPACK_ALIGNMENT); if (g[36] != 0) glBindBuffer(GL_PIXEL_UNPACK_BUFFER, 0); glGetIntegerv(GL_VIEWPORT, vp); glFrontFace(GL_CCW); glBlendEquation(GL_FUNC_ADD); glDisable(GL_COLOR_LOGIC_OP); glDisable(GL_SCISSOR_TEST); return g;
    }
    private void rendre(int[] g) {
        for (int i = 0; i < 2; i++) { glActiveTexture(GL_TEXTURE0 + i); glBindTexture(GL_TEXTURE_2D, g[4 + i]); glBindSampler(i, g[6 + i]); } glActiveTexture(GL_TEXTURE2); glBindTexture(GL_TEXTURE_BUFFER, g[40]); glActiveTexture(g[3]); glUseProgram(g[0]); glBindVertexArray(g[1]); glBindBuffer(GL_ARRAY_BUFFER, g[2]); glDepthFunc(g[8]); glDepthMask(g[9] != 0); glBlendFuncSeparate(g[10], g[11], g[12], g[13]); glBindFramebuffer(GL_DRAW_FRAMEBUFFER, g[14]); glBindFramebuffer(GL_READ_FRAMEBUFFER, g[15]); glCullFace(g[16]); glStencilFunc(g[17], g[18], g[19]); glStencilMask(g[20]); glStencilOp(g[21], g[22], g[23]);
        for (int i = 0; i < INTERRUPTEURS.length; i++) if (g[24 + i] != 0) glEnable(INTERRUPTEURS[i]); else glDisable(INTERRUPTEURS[i]); glColorMask((g[33] & 1) != 0, (g[33] & 2) != 0, (g[33] & 4) != 0, (g[33] & 8) != 0); glBlendEquation(g[34]); glFrontFace(g[35]); if (g[36] != 0) glBindBuffer(GL_PIXEL_UNPACK_BUFFER, g[36]); glPixelStorei(GL_UNPACK_ALIGNMENT, g[37]); glViewport(vp[0], vp[1], vp[2], vp[3]);
    }
    private int prog; private void prendre(int p) { prog = progs[p]; glUseProgram(prog); }
    private int u(String n) { return lieux.get(prog).computeIfAbsent(n, k -> glGetUniformLocation(prog, k)); }
    private void mat(String n, Matrix4f m) { m.get(m16); glUniformMatrix4fv(u(n), false, m16); }
    private void v3(String n, float[] v) { glUniform3f(u(n), v[0], v[1], v[2]); }

    // --- choisir ce qu'on voit ------------------------------------------------------------------------------------------------
    /** Les décors immobiles, rangés par carrés de 24 m : un carré hors de vue coûte un seul calcul. */
    private static final class Carre { float x0 = 1e9f, y0 = 1e9f, z0 = 1e9f, x1 = -1e9f, y1 = -1e9f, z1 = -1e9f; final List<Integer> l = new ArrayList<>(); int[] i; }
    private Carre[] statique; private float[] sm, sc; private int[] sf;
    private void ranger() {
        Map<Long, Carre> c = new HashMap<>(); int n = scene.instances.length; sm = new float[n * 16]; sc = new float[n * 4]; sf = new int[n]; Vector3f v = new Vector3f();
        for (int i = 0; i < n; i++) { Scene.Instance x = scene.instances[i]; sf[i] = x.forme(); Forme.lignes(x.m(), sm, i * 16); System.arraycopy(x.teinte(), 0, sm, i * 16 + 12, 3); if (x.mouv() != null) continue; Vue f = formes.get(x.forme()); x.m().transformPosition(v.set(f.f.centre)); float r = f.f.rayon * x.echelle(); sc[i * 4] = v.x; sc[i * 4 + 1] = v.y; sc[i * 4 + 2] = v.z; sc[i * 4 + 3] = r;
            Carre k = c.computeIfAbsent(r > 40 ? Long.MIN_VALUE + i : (long) Math.floor(v.x / 24) << 32 ^ (long) Math.floor(v.z / 24) & 0xFFFFFFFFL, q -> new Carre()); k.x0 = Math.min(k.x0, v.x - r); k.y0 = Math.min(k.y0, v.y - r); k.z0 = Math.min(k.z0, v.z - r); k.x1 = Math.max(k.x1, v.x + r); k.y1 = Math.max(k.y1, v.y + r); k.z1 = Math.max(k.z1, v.z + r); k.l.add(i); }
        statique = c.values().toArray(Carre[]::new); for (Carre k : statique) k.i = k.l.stream().mapToInt(i -> i).toArray();
    }
    /** Par forme et par niveau : les instances à dessiner, 16 nombres chacune. */
    private static final class Pile { float[] f = new float[16 * 16]; int n; void ajouter(float[] m, int o, float w) { if (n * 16 == f.length) f = Arrays.copyOf(f, n * 32); System.arraycopy(m, o, f, n * 16, 16); f[n * 16 + 15] = w; n++; } }
    private Pile[][] piles = {}, pilesO = {}; private final List<Object[]> articules = new ArrayList<>(); private final FrustumIntersection cone = new FrustumIntersection(); private final float[] tmp = new float[16];
    private Pile[][] vider(Pile[][] p) { if (p.length != formes.size()) { p = new Pile[formes.size()][]; for (int i = 0; i < p.length; i++) { int n = formes.get(i) == null ? 0 : formes.get(i).n.length; p[i] = new Pile[n]; for (int k = 0; k < n; k++) p[i][k] = new Pile(); } } else for (Pile[] a : p) for (Pile b : a) b.n = 0; return p; }
    private int niveau(Vue v, float r, float d, float zoom, float finesse) { float t = r * zoom / Math.max(d, .01f) * finesse; for (int i = 0; i < v.n.length - 1; i++) if (t >= v.f.seuils[i]) return i; return v.n.length - 1; }
    /** Garde ce qui est dans le cône ; `loin` : au-delà, rien (les reliefs restent). */
    private void trier(Pile[][] p, Matrix4f vp, Vector3d o, float zoom, float finesse, float loin, float petit, List<Mobile> mobiles, boolean ombres) {
        cone.set(vp); float ox = (float) o.x, oy = (float) o.y, oz = (float) o.z;
        for (Carre c : statique) { if (!cone.testAab(c.x0 - ox, c.y0 - oy, c.z0 - oz, c.x1 - ox, c.y1 - oy, c.z1 - oz)) continue; for (int i : c.i) { float x = sc[i * 4] - ox, y = sc[i * 4 + 1] - oy, z = sc[i * 4 + 2] - oz, r = sc[i * 4 + 3], d = Math.sqrt(x * x + y * y + z * z); if (d - r > loin || r * zoom < petit * d || !cone.testSphere(x, y, z, r)) continue; Vue v = formes.get(sf[i]); p[sf[i]][niveau(v, r, Math.max(d - r, .1f), zoom, finesse)].ajouter(sm, i * 16, 0); } }
        Vector3f w = new Vector3f(); for (Mobile m : mobiles) { if (m.cache || m.forme < 0) continue; Vue v = formes.get(m.forme); if (v == null) continue; m.m.transformPosition(w.set(v.f.centre)); float x = w.x - ox, y = w.y - oy, z = w.z - oz, r = v.f.rayon * m.echelle, d = Math.sqrt(x * x + y * y + z * z); if (d - r > loin || r * zoom < petit * d || !cone.testSphere(x, y, z, r)) continue; int n = niveau(v, r, Math.max(d - r, .1f), zoom, finesse); Forme.lignes(m.m, tmp, 0); System.arraycopy(m.teinte, 0, tmp, 12, 3); if (m.os != null) { tmp[15] = 0; articules.add(new Object[]{m, n, tmp.clone(), ombres}); } else p[m.forme][n].ajouter(tmp, 0, m.glisse); }
    }

    // --- dessiner ----------------------------------------------------------------------------------------------------------------
    /** Une image : `vue` et `projection` partent de l'œil ; `oeil` et tout le reste en mètres de la scène. */
    public record Image(Matrix4f vue, Matrix4f projection, Vector3d oeil, double t, Horloges horloges, List<Mobile> mobiles, double sols, List<Dresse> dresses, float clair) { public Image(Matrix4f vue, Matrix4f projection, Vector3d oeil, double t, Horloges horloges, List<Mobile> mobiles) { this(vue, projection, oeil, t, horloges, mobiles, t, List.of(), 0); } }
    /** La scène dans le cadre d'une porte, par-dessus ce qui est déjà dessiné et derrière ce qui est devant. couche : celle du pochoir d'un autre portail, 0 sinon. hote : la projection de l'image où l'on dessine ; seules ses profondeurs diffèrent. */
    public void dansLaPorte(Image im, Porte porte, int couche, Matrix4f hote) {
        if (!pret || scene == null) return; long t = System.nanoTime(); int[] g = garder(); mesurer(); try {
            Matrix4f vp = new Matrix4f(im.projection).mul(im.vue), vh = new Matrix4f(hote).mul(im.vue); if (statique == null) ranger(); triangles = dessins = instancesVues = 0; Vector4f plan = plan(im, porte); cases(im); preparerOmbres(im, g[14]);
            // le septième bit du pochoir est à nous : les autres portails gardent les leurs
            glEnable(GL_STENCIL_TEST); glStencilMask(128); glStencilFunc(GL_EQUAL, 128 | couche, 127); glStencilOp(GL_KEEP, GL_KEEP, GL_REPLACE); glEnable(GL_DEPTH_TEST); glDepthFunc(GL_LEQUAL); glDepthMask(false); glColorMask(false, false, false, false); trou(vh, im.oeil, porte);
            glStencilFunc(GL_EQUAL, 128 | couche, 255); glStencilOp(GL_KEEP, GL_KEEP, GL_KEEP); glDepthMask(true); glDepthFunc(GL_ALWAYS); fond(im, false); glColorMask(true, true, true, true);
            tout(im, vp, plan);
            glColorMask(false, false, false, false); glDepthMask(true); glDepthFunc(GL_ALWAYS); trou(vh, im.oeil, porte); glStencilMask(128); glStencilOp(GL_ZERO, GL_ZERO, GL_ZERO); glDepthMask(false); glStencilFunc(GL_EQUAL, 128, 128); trou(vh, im.oeil, porte);
        } finally { rendre(g); mesurerFin(); msFil = (System.nanoTime() - t) / 1e6f; }
    }
    /** La scène partout ; par la porte, s'il y en a une, l'image déjà là reste visible. */
    public void partout(Image im, Porte porte) {
        if (!pret || scene == null) return; long t = System.nanoTime(); int[] g = garder(); mesurer(); try {
            Matrix4f vp = new Matrix4f(im.projection).mul(im.vue); if (statique == null) ranger(); triangles = dessins = instancesVues = 0; cases(im); preparerOmbres(im, g[14]); glDisable(GL_STENCIL_TEST); glDepthMask(true); glColorMask(true, true, true, true); glClearDepth(1); glClear(GL_DEPTH_BUFFER_BIT); glEnable(GL_DEPTH_TEST);
            if (porte != null) { glColorMask(false, false, false, false); glDepthFunc(GL_ALWAYS); trou(vp, im.oeil, porte); glColorMask(true, true, true, true); } tout(im, vp, new Vector4f(0, 0, 0, 1));
        } finally { rendre(g); mesurerFin(); msFil = (System.nanoTime() - t) / 1e6f; }
    }
    /** Ce qui est entre l'œil et la porte ne se voit pas dedans : on coupe au plan du cadre. */
    private static Vector4f plan(Image im, Porte p) { double d = (p.p.x - im.oeil.x) * p.normale.x + (p.p.y - im.oeil.y) * p.normale.y + (p.p.z - im.oeil.z) * p.normale.z; float s = d >= 0 ? 1 : -1; return new Vector4f(p.normale.x * s, p.normale.y * s, p.normale.z * s, (float) (-d * s) + .001f); }
    private void trou(Matrix4f vp, Vector3d o, Porte p) {
        int n = p.contour.length / 2; FloatBuffer b = tampon.clear().limit(n * 3); for (int i = 0; i < n; i++) { float a = p.contour[i * 2], h = p.contour[i * 2 + 1]; b.put((float) (p.p.x - o.x) + p.droite.x * a).put((float) (p.p.y - o.y) + h).put((float) (p.p.z - o.z) + p.droite.z * a); } glEnable(GL_DEPTH_CLAMP); glDisable(GL_CULL_FACE); glDisable(GL_CLIP_DISTANCE0); prendre(TROU); mat("uVP", vp); glBindVertexArray(trouV); glBindBuffer(GL_ARRAY_BUFFER, trouB); glBufferData(GL_ARRAY_BUFFER, b.flip(), GL_STREAM_DRAW); glDrawArrays(GL_TRIANGLE_FAN, 0, n); glDisable(GL_DEPTH_CLAMP);
    }
    private void ciel(Image im) {
        v3("uHaut", scene.haut); v3("uHorizon", scene.horizon); v3("uBas", scene.bas); v3("uBrume", scene.brume); Scene.Lumiere s = soleil(); v3("uSoleil", s.p()); glUniform3f(u("uSoleilC"), s.couleur()[0] * s.force(), s.couleur()[1] * s.force(), s.couleur()[2] * s.force()); glUniform2f(u("uBrumeL"), scene.brumeDebut * qualite.vue, scene.brumeFin * qualite.vue);
        glUniform1i(u("uAstres"), scene.astres.length); for (int i = 0; i < scene.astres.length; i++) { Scene.Astre a = scene.astres[i]; glUniform4f(u("uAstre[" + i + "]"), a.dir()[0], a.dir()[1], a.dir()[2], (float) java.lang.Math.tan(java.lang.Math.toRadians(a.rayon()))); glUniform4f(u("uAstreC[" + i + "]"), a.couleur()[0], a.couleur()[1], a.couleur()[2], a.ombre() ? 1 : 0); }
    }
    /** Les hauteurs et les lumières de cette image, toutes à la fois. */
    private void cases(Image im) { heure = im.t; clair = im.clair; if (scene.plan == null && scene.horloges.length == 0) return; int n; while ((n = im.horloges.toutes(im.sols, cases)) == cases.length && n < 65536) cases = new float[Math.min(65536, n * 4)]; if (tampon.capacity() < n) tampon = BufferUtils.createFloatBuffer(n * 2); tampon.clear().put(cases, 0, Math.max(n, 1)).flip(); glBindBuffer(GL_TEXTURE_BUFFER, casesB); glBufferData(GL_TEXTURE_BUFFER, tampon, GL_STREAM_DRAW); glBindBuffer(GL_TEXTURE_BUFFER, 0); glActiveTexture(GL_TEXTURE2); glBindTexture(GL_TEXTURE_BUFFER, casesT); }
    private double heure; private float clair;
    private void salle() { v3("uPenombre", scene.penombre); glUniform1f(u("uClair"), clair); boolean p = !scene.panorama.isEmpty(); glUniform1i(u("uPeint"), p ? 1 : 0); if (p) { glUniform4f(u("uPano"), scene.panoramaTours, scene.panoramaMilieu, scene.panoramaHaut, 0); v3("uPanoH", scene.haut); v3("uPanoB", scene.bas); } }
    private void lier(int t) { glActiveTexture(GL_TEXTURE0); glBindTexture(GL_TEXTURE_2D, t); }
    private float[] dr = new float[13 * 256];
    /** Créatures, objets, projectiles : une seule passe par page d'images. */
    private void dresses(Image im, Matrix4f vp, Vector4f plan, float loin) {
        Scene.Figures f = scene.figures; if (im.dresses.isEmpty() || f.vues == null) return; prendre(DRESSE); mat("uVP", vp); glUniform4f(u("uPlan"), plan.x, plan.y, plan.z, plan.w); salle(); float ux = im.vue.m00(), uz = im.vue.m20(), g = Math.max(1e-6f, Math.sqrt(ux * ux + uz * uz)); glUniform3f(u("uX"), ux / g, 0, uz / g); glDisable(GL_CULL_FACE); glEnable(GL_CLIP_DISTANCE0); glBindVertexArray(dressesV); glBindBuffer(GL_ARRAY_BUFFER, dressesB); boolean[] page = new boolean[f.pages.length]; 
        for (int p = -1; p < f.pages.length; p++) { if (p >= 0 && !page[p]) continue; int n = 0; for (Dresse d : im.dresses) { if (d.figure < 0 || d.figure >= f.vues.length) continue; float x = (float) (d.x - im.oeil.x), y = (float) (d.y - im.oeil.y), z = (float) (d.z - im.oeil.z); int[] v = f.vues[d.figure]; int k = 0; if (v.length > 1) { double a = java.lang.Math.atan2(x, -z); k = java.lang.Math.floorMod((int) java.lang.Math.round((d.lacet - a) / (java.lang.Math.PI * 2 / v.length)), v.length); } int c = v[k]; boolean m = c < 0; if (m) c = -c - 1; Scene.Coupe q = f.coupes[c]; if (p < 0) { page[q.page()] = true; continue; } if (q.page() != p || !cone.testSphere(x, y + q.h() * f.my / 2, z, Math.max(q.l() * f.mx, q.h() * f.my)) || x * x + z * z > loin * loin) continue;
                if (n * 13 + 13 > dr.length) dr = Arrays.copyOf(dr, dr.length * 2); int o = n * 13; Texture t = parTexture.get(commune(f.pages[p])); float w = largeur(t), h = hauteur(t); dr[o] = x; dr[o + 1] = y; dr[o + 2] = z; dr[o + 3] = d.lumiere; dr[o + 4] = (m ? q.x() + q.l() : q.x()) / w; dr[o + 5] = q.y() / h; dr[o + 6] = (m ? q.x() : q.x() + q.l()) / w; dr[o + 7] = (q.y() + q.h()) / h; dr[o + 8] = -q.ox() * f.mx; dr[o + 9] = (q.oy() - q.h()) * f.my; dr[o + 10] = (q.l() - q.ox()) * f.mx; dr[o + 11] = q.oy() * f.my; dr[o + 12] = (d.drapeaux & 2) != 0 ? 1 : 0; n++; }
            if (p < 0 || n == 0) continue; if (tampon.capacity() < n * 13) tampon = BufferUtils.createFloatBuffer(n * 26); tampon.clear().put(dr, 0, n * 13).flip(); glBufferData(GL_ARRAY_BUFFER, tampon, GL_STREAM_DRAW); lier(commune(f.pages[p])); glDrawArraysInstanced(GL_TRIANGLE_STRIP, 0, 4, n); dessins++; triangles += n * 2; }
    }
    private final Map<Integer, int[]> tailles = new HashMap<>(); private int[] taille(Texture t) { return tailles.computeIfAbsent(t.t, k -> { lier(k); return new int[]{glGetTexLevelParameteri(GL_TEXTURE_2D, 0, GL_TEXTURE_WIDTH), glGetTexLevelParameteri(GL_TEXTURE_2D, 0, GL_TEXTURE_HEIGHT)}; }); } private float largeur(Texture t) { return taille(t)[0]; } private float hauteur(Texture t) { return taille(t)[1]; }
    /** Ce qu'on tient, les jauges, le voile, par-dessus tout ; l, h : l'écran. x, y : le balancement, en points de la toile. */
    public void calques(Scene.Figures f, List<Visite.Calque> l, int large, int haut, float bx, float by, float[] voile, float clair, boolean prete) {
        if (!pret || f.vues == null) return; int[] g = garder(); try {
            for (int i : new int[]{GL_DEPTH_TEST, GL_CULL_FACE, GL_STENCIL_TEST, GL_CLIP_DISTANCE0}) glDisable(i); glEnable(GL_BLEND); glBlendFuncSeparate(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA, GL_ONE, GL_ONE_MINUS_SRC_ALPHA); glColorMask(true, true, true, true); prendre(CALQUE); glBindVertexArray(vaoVide); float sy = haut / f.toileH, sx = sy / f.point, x0 = large / 2f - f.toileL * sx / 2; if (!prete) uni(0, 0, 0, 1);
            boolean voila = voile[3] <= 0; for (Visite.Calque c : l) { if (!c.balance() && !voila) { uni(voile[0], voile[1], voile[2], voile[3]); voila = true; } if (c.plein()) uni(0, 0, 0, 1); glUniform1i(u("uImage"), 1); for (float[] q : c.l()) { int i = (int) q[0]; if (i < 0 || i >= f.vues.length) continue; int k = f.vues[i][0]; Scene.Coupe o = f.coupes[k < 0 ? -k - 1 : k]; Integer t = communes.get(f.pages[o.page()]); if (t == null) continue; Texture tx = parTexture.get(t); float w = largeur(tx), h = hauteur(tx); lier(t); float x = x0 + (q[1] - o.ox() + (c.balance() ? bx : 0)) * sx, y = (q[2] - o.oy() + (c.balance() ? by : 0)) * sy, e = Math.min(1, q[3] + (q[3] < 1 ? clair : 0));
                glUniform4f(u("uOu"), x / large * 2 - 1, 1 - y / haut * 2, (x + o.l() * sx) / large * 2 - 1, 1 - (y + o.h() * sy) / haut * 2); glUniform4f(u("uDe"), o.x() / w, o.y() / h, (o.x() + o.l()) / w, (o.y() + o.h()) / h); glUniform4f(u("uTeinte"), e, e, e, q[4]); glDrawArrays(GL_TRIANGLE_STRIP, 0, 4); } }
            if (!voila) uni(voile[0], voile[1], voile[2], voile[3]);
        } finally { rendre(g); }
    }
    private void uni(float r, float v, float b, float a) { glUniform1i(u("uImage"), 0); glUniform4f(u("uOu"), -1, -1, 1, 1); glUniform4f(u("uDe"), 0, 0, 1, 1); glUniform4f(u("uTeinte"), r, v, b, a); glDrawArrays(GL_TRIANGLE_STRIP, 0, 4); }
    private static final Scene.Lumiere NUIT = new Scene.Lumiere(true, new float[]{0, -1, 0}, new float[3], 0, 0, 0);
    private Scene.Lumiere soleil() { for (Scene.Lumiere l : scene.lumieres) if (l.soleil()) return l; return NUIT; }
    /** Le ciel, tout au fond. */
    private void fond(Image im, boolean teste) { glDisable(GL_CULL_FACE); glDisable(GL_CLIP_DISTANCE0); glDisable(GL_BLEND); prendre(CIEL); mat("uInverse", new Matrix4f(im.projection).mul(im.vue).invert()); ciel(im); salle(); if (!scene.panorama.isEmpty()) lier(commune(scene.panorama)); if (teste) { glDepthFunc(GL_LEQUAL); glDepthMask(false); } glBindVertexArray(vaoVide); glDrawArrays(GL_TRIANGLES, 0, 3); }

    private final Matrix4f soleilM = new Matrix4f(); private boolean ombres;
    private void preparerOmbres(Image im, int fbo) {
        ombres = qualite.ombre > 0 && soleil().force() > 0; articules.clear(); if (!ombres) return; int n = qualite.ombre; if (ombreC != n) { if (ombreT == 0) { ombreT = glGenTextures(); ombreF = glGenFramebuffers(); } glActiveTexture(GL_TEXTURE1); glBindTexture(GL_TEXTURE_2D, ombreT); glTexImage2D(GL_TEXTURE_2D, 0, GL_DEPTH_COMPONENT24, n, n, 0, GL_DEPTH_COMPONENT, GL_FLOAT, (ByteBuffer) null); for (int k : new int[]{GL_TEXTURE_MIN_FILTER, GL_TEXTURE_MAG_FILTER}) glTexParameteri(GL_TEXTURE_2D, k, GL_LINEAR); for (int k : new int[]{GL_TEXTURE_WRAP_S, GL_TEXTURE_WRAP_T}) glTexParameteri(GL_TEXTURE_2D, k, GL_CLAMP_TO_EDGE); glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_COMPARE_MODE, GL_COMPARE_REF_TO_TEXTURE); glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_COMPARE_FUNC, GL_LEQUAL); glBindFramebuffer(GL_FRAMEBUFFER, ombreF); glFramebufferTexture2D(GL_FRAMEBUFFER, GL_DEPTH_ATTACHMENT, GL_TEXTURE_2D, ombreT, 0); glDrawBuffer(GL_NONE); glReadBuffer(GL_NONE); ombreC = n; }
        float[] d = soleil().p(); Vector3f s = new Vector3f(d[0], d[1], d[2]), haut = Math.abs(s.y) > .95f ? new Vector3f(1, 0, 0) : new Vector3f(0, 1, 0), x = new Vector3f(s).cross(haut).normalize(), y = new Vector3f(x).cross(s); float r = qualite.loin, pas = 2 * r / n;
        // elles couvrent surtout ce qu'on a devant, et avancent d'un point entier : leurs bords ne tremblent pas
        Vector3f devant = new Vector3f(0, 0, -1); new Matrix4f(im.vue).invert().transformDirection(devant); Vector3d c = new Vector3d(im.oeil).add(devant.x * r * .55, devant.y * r * .3, devant.z * r * .55); double cx = c.x * x.x + c.y * x.y + c.z * x.z, cy = c.x * y.x + c.y * y.y + c.z * y.z; double ex = java.lang.Math.floor(cx / pas) * pas - cx, ey = java.lang.Math.floor(cy / pas) * pas - cy; c.add(x.x * ex + y.x * ey, x.y * ex + y.y * ey, x.z * ex + y.z * ey); Vector3f q = new Vector3f((float) (c.x - im.oeil.x), (float) (c.y - im.oeil.y), (float) (c.z - im.oeil.z));
        soleilM.setOrtho(-r, r, -r, r, -90, 90).lookAt(q.x - s.x, q.y - s.y, q.z - s.z, q.x, q.y, q.z, y.x, y.y, y.z); pilesO = vider(pilesO); trier(pilesO, soleilM, im.oeil, 1.4f, qualite.finesse * .35f, r * 2.2f, .012f, im.mobiles, true);
        glBindFramebuffer(GL_FRAMEBUFFER, ombreF); glViewport(0, 0, n, n); glDisable(GL_STENCIL_TEST); glDisable(GL_BLEND); glEnable(GL_DEPTH_TEST); glDepthFunc(GL_LEQUAL); glDepthMask(true); glClearDepth(1); glClear(GL_DEPTH_BUFFER_BIT); glDisable(GL_CLIP_DISTANCE0); glEnable(GL_POLYGON_OFFSET_FILL); glPolygonOffset(1.5f, 3); glEnable(GL_DEPTH_CLAMP); prendre(OMBRE); mat("uVP", soleilM); oeil(im.oeil); glUniform4f(u("uPlan"), 0, 0, 0, 1); piles(pilesO, true, false); articules(true); glDisable(GL_POLYGON_OFFSET_FILL); glDisable(GL_DEPTH_CLAMP); glBindFramebuffer(GL_DRAW_FRAMEBUFFER, fbo); glViewport(vp[0], vp[1], vp[2], vp[3]); articules.clear();
    }
    private void oeil(Vector3d o) { glUniform3f(u("uOeil"), (float) o.x, (float) o.y, (float) o.z); }
    private void tout(Image im, Matrix4f vp, Vector4f plan) {
        float zoom = Math.abs(im.projection.m11()), loin = scene.brumeFin * qualite.vue; piles = vider(piles); trier(piles, vp, im.oeil, zoom, qualite.finesse, loin, .0016f / qualite.finesse, im.mobiles, false); glDepthMask(true); glDepthFunc(GL_LEQUAL); glEnable(GL_DEPTH_TEST); glDisable(GL_BLEND); prendre(FORME); mat("uVP", vp); oeil(im.oeil); glUniform4f(u("uPlan"), plan.x, plan.y, plan.z, plan.w); glEnable(GL_CLIP_DISTANCE0); ciel(im); salle();
        glUniform1i(u("uOmbre"), ombres ? qualite.doux : 0); if (ombres) { mat("uSoleilM", soleilM); glUniform1f(u("uTexel"), 1f / qualite.ombre); glUniform1f(u("uOmbreLoin"), qualite.loin * 1.5f); glActiveTexture(GL_TEXTURE1); glBindTexture(GL_TEXTURE_2D, ombreT); } points(im);
        piles(piles, false, false); articules(false); dresses(im, vp, plan, loin); fond(im, true); prendre(FORME); glEnable(GL_BLEND); glBlendFuncSeparate(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA, GL_ONE, GL_ONE_MINUS_SRC_ALPHA); glDepthMask(false); glEnable(GL_CLIP_DISTANCE0); piles(piles, false, true); grains(im, vp, plan); for (Pile[] a : piles) for (Pile b : a) instancesVues += b.n; instancesVues += articules.size();
    }
    /** Les lampes qui comptent le plus d'où l'on est. */
    private void points(Image im) {
        List<Object[]> l = new ArrayList<>(); for (Scene.Lumiere x : scene.lumieres) { if (x.soleil() || im.horloges.vitesse(x.h()) == 0) continue; double a = x.p()[0] - im.oeil.x, b = x.p()[1] - im.oeil.y, c = x.p()[2] - im.oeil.z, d = java.lang.Math.sqrt(a * a + b * b + c * c); if (d < 90 + x.portee()) l.add(new Object[]{d - x.portee(), x}); } l.sort(Comparator.comparingDouble(o -> (double) o[0])); int n = Math.min(qualite.points, l.size());
        glUniform1i(u("uPoints"), n); for (int i = 0; i < n; i++) { Scene.Lumiere x = (Scene.Lumiere) l.get(i)[1]; glUniform4f(u("uPointP[" + i + "]"), (float) (x.p()[0] - im.oeil.x), (float) (x.p()[1] - im.oeil.y), (float) (x.p()[2] - im.oeil.z), x.portee()); glUniform3f(u("uPointC[" + i + "]"), x.couleur()[0] * x.force(), x.couleur()[1] * x.force(), x.couleur()[2] * x.force()); }
    }
    private void envoyer(float[] f, int n) { if (tampon.capacity() < n) tampon = BufferUtils.createFloatBuffer(n * 2); tampon.clear().put(f, 0, n).flip(); glBindBuffer(GL_ARRAY_BUFFER, instances); glBufferData(GL_ARRAY_BUFFER, tampon, GL_STREAM_DRAW); }
    private void piles(Pile[][] p, boolean ombre, boolean fondu) { glUniform1i(u("uSquelette"), 0); for (int i = 0; i < p.length; i++) for (int k = 0; k < p[i].length; k++) if (p[i][k].n > 0) { Vue v = formes.get(i); boolean utile = false; for (Forme.Part a : v.n[k].parts) utile |= v.f.matieres[a.matiere()].fondu() == fondu; if (!utile) continue; envoyer(p[i][k].f, p[i][k].n * 16); parts(v, v.n[k], p[i][k].n, ombre, fondu); } }
    private void articules(boolean ombre) { if (articules.isEmpty()) return; glUniform1i(u("uSquelette"), 1); for (Object[] a : articules) { if ((boolean) a[3] != ombre) continue; Mobile m = (Mobile) a[0]; Vue v = formes.get(m.forme); osB.clear().put(m.os, 0, Math.min(768, v.f.os.length * 12)).flip(); glUniform4fv(u("uOs[0]"), osB); envoyer((float[]) a[2], 16); parts(v, v.n[(int) a[1]], 1, ombre, false); } glUniform1i(u("uSquelette"), 0); }
    private void parts(Vue v, Niveau n, int combien, boolean ombre, boolean fondu) {
        glBindVertexArray(n.vao); glUniform1i(u("uCases"), v.f.cases ? 1 : 0); for (Forme.Part a : n.parts) { Forme.Matiere m = v.f.matieres[a.matiere()]; if (m.fondu() != fondu) continue; if (m.double_() || fondu) glDisable(GL_CULL_FACE); else { glEnable(GL_CULL_FACE); glCullFace(GL_BACK); } if (v.f.cases) glUniform1f(u("uVparM"), m.vParM());
            if (!ombre) { glUniform1i(u("uNu"), m.nu() ? 1 : 0); glUniform1i(u("uFenetre"), m.ciel() ? 1 : 0); glUniform1i(u("uDouble"), m.double_() ? 1 : 0); if (m.ciel() && !scene.panorama.isEmpty()) lier(commune(scene.panorama)); float[] c = m.couleur(); glUniform4f(u("uCouleur"), c[0], c[1], c[2], c[3]); glUniform2f(u("uMat"), m.metal(), m.rugueux()); v3("uLueur", m.lueur()); glUniform1f(u("uSeuil"), m.seuil()); glUniform2f(u("uGlisse"), 1, 0); glUniform1i(u("uImage"), m.image() >= 0 ? 1 : 0); if (m.image() >= 0) { glActiveTexture(GL_TEXTURE0); { int i = v.images[m.image()]; glBindTexture(GL_TEXTURE_2D, i < 0 ? suivie(-1 - i, heure) : i); } } }
            glDrawElementsInstanced(GL_TRIANGLES, a.n(), GL_UNSIGNED_INT, a.debut() * 4L, combien); dessins++; triangles += a.n() / 3 * combien; }
    }

    // --- fumée, étincelles ------------------------------------------------------------------------------------------------------
    private float[] gr = new float[8 * 1024];
    /** Chaque grain se calcule à partir de l'heure : rien à envoyer, rien à retenir, et tout le monde voit le même. */
    private void grains(Image im, Matrix4f vp, Vector4f plan) {
        if (scene.panaches.length == 0) return; List<Object[]> l = new ArrayList<>(); for (Scene.Panache p : scene.panaches) { double x = p.p()[0] - im.oeil.x, y = p.p()[1] - im.oeil.y, z = p.p()[2] - im.oeil.z; l.add(new Object[]{x * x + y * y + z * z, p}); } l.sort(Comparator.comparingDouble(o -> -(double) o[0])); prendre(GRAIN); mat("uVP", vp); ciel(im); glUniform4f(u("uPlan"), plan.x, plan.y, plan.z, plan.w); glUniform3f(u("uX"), im.vue.m00(), im.vue.m10(), im.vue.m20()); glUniform3f(u("uY"), im.vue.m01(), im.vue.m11(), im.vue.m21()); glDisable(GL_CULL_FACE); glBindVertexArray(grainsV);
        for (Object[] o : l) { Scene.Panache p = (Scene.Panache) o[1]; double loin = java.lang.Math.sqrt((double) o[0]); if (loin > 60 * (1 + p.taille()[1] * 3)) continue; double de = p.debit() * qualite.grains, v = im.horloges.vitesse(p.h()), t0 = im.horloges.depuis(p.h()); long a = (long) java.lang.Math.ceil((im.t - p.vie()) * de), z = (long) java.lang.Math.floor(im.t * de); int n = 0;
            for (long i = a; i <= z && n < 1024; i++) { double ne = i / de; if (v == 0 ? ne > t0 : ne < t0) continue; float g = (float) (im.t - ne), k = g / p.vie(); long h = i * 0x9E3779B97F4A7C15L; h ^= h >>> 29; h *= 0xBF58476D1CE4E5B9L; h ^= h >>> 32; float q = p.hasard(), hx = ((h & 1023) / 511.5f - 1) * q, hy = ((h >> 10 & 1023) / 511.5f - 1) * q * .5f, hz = ((h >> 20 & 1023) / 511.5f - 1) * q; if (g < 0 || k > 1) continue;
                gr[n * 8] = (float) (p.p()[0] - im.oeil.x) + (p.v()[0] + hx) * g; gr[n * 8 + 1] = (float) (p.p()[1] - im.oeil.y) + (p.v()[1] + hy) * g - p.gravite() * g * g / 2; gr[n * 8 + 2] = (float) (p.p()[2] - im.oeil.z) + (p.v()[2] + hz) * g; gr[n * 8 + 3] = p.taille()[0] + (p.taille()[1] - p.taille()[0]) * k; for (int c = 0; c < 4; c++) gr[n * 8 + 4 + c] = p.c0()[c] + (p.c1()[c] - p.c0()[c]) * k; gr[n * 8 + 7] *= Math.min(1, k * 8); n++; }
            if (n == 0) continue; if (tampon.capacity() < n * 8) tampon = BufferUtils.createFloatBuffer(n * 16); tampon.clear().put(gr, 0, n * 8).flip(); glBindBuffer(GL_ARRAY_BUFFER, grainsB); glBufferData(GL_ARRAY_BUFFER, tampon, GL_STREAM_DRAW); glUniform1i(u("uFeu"), p.lueur() ? 1 : 0); glBlendFuncSeparate(GL_SRC_ALPHA, p.lueur() ? GL_ONE : GL_ONE_MINUS_SRC_ALPHA, GL_ONE, GL_ONE_MINUS_SRC_ALPHA); glDrawArraysInstanced(GL_TRIANGLE_STRIP, 0, 4, n); dessins++; triangles += n * 2; }
    }

    // --- s'adapter au PC ------------------------------------------------------------------------------------------------------------
    private final boolean[] enVol = new boolean[4]; private float lisse = -1; private long change;
    private void mesurer() { int i = tourR & 3; if (enVol[i]) { if (glGetQueryObjecti(requetes[i * 2 + 1], GL_QUERY_RESULT_AVAILABLE) == 0) { mesure = false; return; } float ms = (glGetQueryObjecti64(requetes[i * 2 + 1], GL_QUERY_RESULT) - glGetQueryObjecti64(requetes[i * 2], GL_QUERY_RESULT)) / 1e6f; enVol[i] = false; if (ms >= 0 && ms < 2000) { msCarte = ms; adapter(ms); } } glQueryCounter(requetes[i * 2], GL_TIMESTAMP); mesure = true; }
    private boolean mesure; private void mesurerFin() { if (mesure) { int i = tourR & 3; glQueryCounter(requetes[i * 2 + 1], GL_TIMESTAMP); enVol[i] = true; tourR++; } }
    /** Plus de 9 ms pour la scène : un cran de moins, vite. Moins de 2,5 ms pendant 6 s : un cran de plus. */
    private void adapter(float ms) { lisse = lisse < 0 ? ms : lisse + (ms - lisse) * .08f; long t = System.nanoTime(); if (change == 0) change = t; if (fixe) return; int q = qualite.ordinal(); if (lisse > 9 && t - change > 1_500_000_000L && q > 0) { qualite = Qualite.values()[q - 1]; change = t; lisse = -1; } else if (lisse < 2.5f && t - change > 6_000_000_000L && q < 3) { qualite = Qualite.values()[q + 1]; change = t; lisse = -1; } }

    @Override public void close() {
        if (!pret) return; aCharger.clear(); for (Vue v : formes) if (v != null) effacer(v); for (Texture q : parSha.values()) glDeleteTextures(q.t); parSha.clear(); parTexture.clear(); tailles.clear(); communes.clear(); glDeleteTextures(casesT); formes.clear(); for (int p : progs) glDeleteProgram(p); for (int b : new int[]{instances, trouB, grainsB, casesB, dressesB}) glDeleteBuffers(b); for (int v : new int[]{vaoVide, trouV, grainsV, dressesV}) glDeleteVertexArrays(v); if (ombreT != 0) { glDeleteTextures(ombreT); glDeleteFramebuffers(ombreF); } glDeleteQueries(requetes); octets = 0; pret = false; scene = null;
    }
}
