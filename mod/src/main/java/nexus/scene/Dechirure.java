package nexus.scene;

import static org.lwjgl.opengl.GL33C.*;

import java.nio.FloatBuffer;
import java.util.*;
import java.util.Random;
import org.joml.*;
import org.joml.Math;
import org.lwjgl.BufferUtils;

/**
 * Une faille qui s'ouvre, vit et se referme : la fissure court et se ramifie, l'image du monde se casse et tombe en éclats, puis les bords vibrent et l'autre monde éclaire le sol.
 * Le passage lui-même (ce qu'on voit derrière) est dessiné par un autre ; ici, tout ce qu'il y a autour. OpenGL seulement : la même dans Minecraft et dans une scène. Pas de flash : la lumière n'ajoute jamais plus que ce qu'elle éclaire.
 */
public final class Dechirure {
    /** Secondes : la fissure court ; la faille s'écarte ; elle se referme ; la cicatrice s'efface. */ public static final double FISSURE = .5, ECARTE = .4, FERME = .42, CICATRICE = .6;
    public final Contour c; private final double ne; private double ouvre = 1e18, ferme = 1e18;
    public Dechirure(Contour c, double t) { this.c = c; ne = t; }
    /** Vue pour la première fois déjà ouverte : pas d'ouverture à jouer. */ public static Dechirure ouverte(Contour c, double t) { Dechirure d = new Dechirure(c, t - 60); d.ouvre = t - 60; d.brise = true; return d; }
    /** L'autre monde est prêt : elle s'écarte dès que la fissure a fini de courir. */ public void ouvrir(double t) { if (ouvre > 1e17) ouvre = Math.max(t, ne + FISSURE); }
    public void fermer(double t) { if (ferme > 1e17) ferme = t; }
    public boolean fermee() { return ferme < 1e17; } public boolean finie(double t) { return t > ferme + FERME + CICATRICE; }
    private float fente(double t) { float a = (float) Math.min(1, (t - ne) / FISSURE); return a * a * (3 - 2 * a); }
    /** De 0, la fissure seule, à 1, en grand ; un peu plus en s'ouvrant. */
    public float ouverte(double t) { if (!brise && t > ouvre + .1) { brise = true; ouvre = t; } /* personne ne la regarde : elle s'ouvre sans éclats */ if (!brise || t <= ouvre) return 0; double x = Math.min(1, (t - ouvre) / ECARTE) - 1, k = 1 + 2.3 * x * x * x + 1.3 * x * x; double f = Math.max(0, Math.min(1, (t - ferme) / FERME)); return (float) (Math.max(0, k) * (1 - f * f * (3 - 2 * f))); }
    /** Bouge-t-elle encore ? */ public boolean bouge(double t) { return t < ouvre + ECARTE + .05 || fermee(); }

    // --- la carte graphique ------------------------------------------------------------------------------------------------------
    private static final Peintre ETAT = new Peintre(); private static final int[] P = new int[3]; private static int vao, vbo, image, petite, petiteF, fond, fondL, fondH, fondBits, imageL, imageH; private static boolean pret, rate; private static FloatBuffer b = BufferUtils.createFloatBuffer(1 << 14); private static int n;
    private static final String TRAIT_V = """
        #version 150 core
        in vec3 aP; in vec4 aK; uniform mat4 uVP; uniform vec3 uX; uniform float uT; out vec4 vK;
        void main() { vK = aK; float w = sin(aK.y * 23.0 + uT * 31.0) * sin(aK.y * 7.0 - uT * 17.0); gl_Position = uVP * vec4(aP + uX * w * 0.007 + vec3(0.0, w * 0.004, 0.0), 1.0); }
        """, TRAIT_F = """
        #version 150 core
        in vec4 vK; uniform float uFente, uForce, uPart, uT; uniform sampler2D sImage; out vec4 c;
        vec3 autre() { vec3 a = textureLod(sImage, vec2(0.5), 3.0).rgb; return a / max(max(a.r, max(a.g, a.b)), 0.12); }
        void main() {
          if (vK.z > uFente) discard; float a = abs(vK.x), vif = 0.75 + 0.25 * sin(vK.y * 31.0 - uT * 23.0) * sin(vK.y * 11.0 + uT * 13.0), tete = uFente < 1.0 ? exp(-(uFente - vK.z) * 22.0) : 0.0;
          vec3 t = mix(vec3(0.5, 0.68, 1.0), mix(autre(), vec3(1.0), 0.15), uPart); float coeur = exp(-a * a * 260.0), halo = exp(-a * a * 9.0) * (1.0 - a);
          c = vec4((mix(t, vec3(1.0), 0.75) * coeur + t * halo * 0.33) * (vif + tete * 0.8) * vK.w * uForce, 1.0);
        }
        """, ECLAT_V = """
        #version 150 core
        in vec3 aP; in vec4 aK; in vec2 aB; uniform mat4 uVP; out vec4 vK; out vec2 vB; void main() { vK = aK; vB = aB; gl_Position = uVP * vec4(aP, 1.0); }
        """, ECLAT_F = """
        #version 150 core
        in vec4 vK; in vec2 vB; uniform sampler2D sImage; out vec4 c;
        void main() { float m = min(min(vB.x, vB.y), 1.0 - vB.x - vB.y), d = max(fwidth(m), 0.0005), bord = 1.0 - smoothstep(0.0, d * 1.6, m); vec3 i = texture(sImage, vK.xy).rgb; c = vec4(mix(i * (0.62 + 0.38 * vK.z), vec3(0.8, 0.92, 1.0), bord * 0.55 * (1.0 - vK.z * vK.z * 0.999)), vK.w); }
        """, LUEUR_V = """
        #version 150 core
        uniform mat4 uVP; uniform vec3 uO; uniform float uR; void main() { int i = gl_VertexID % 6, f = gl_VertexID / 6, a = f % 3; vec2 q = vec2(i == 1 || i == 2 || i == 4 ? 1.0 : -1.0, i == 2 || i == 4 || i == 5 ? 1.0 : -1.0); float s = f < 3 ? 1.0 : -1.0; vec3 p; p[a] = s; p[(a + 1) % 3] = q.x * s; p[(a + 2) % 3] = q.y; gl_Position = uVP * vec4(uO + p * uR, 1.0); }
        """, LUEUR_F = """
        #version 150 core
        uniform mat4 uInv; uniform vec3 uO, uX; uniform vec2 uTaille; uniform float uR, uForce, uPart, uL, uH; uniform sampler2D sImage, sFond; uniform vec2 uC[64]; uniform int uN; out vec4 c;
        /* ce qu'on voit PAR la faille est un autre monde : elle ne l'éclaire pas */
        bool dela(vec3 p) { vec3 o = uO - vec3(0.0, uH, 0.0), n = vec3(-uX.z, 0.0, uX.x); float a = dot(o, n), b = dot(p, n); if (abs(b) < 1e-5 || a / b <= 0.0 || a / b > 1.01) return false; vec3 q = p * (a / b) - o; vec2 v = vec2(dot(q, uX), q.y); bool d = false; for (int i = 0, j = uN - 1; i < uN; j = i++) if ((uC[i].y > v.y) != (uC[j].y > v.y) && v.x < (uC[j].x - uC[i].x) * (v.y - uC[i].y) / (uC[j].y - uC[i].y) + uC[i].x) d = !d; return d; }
        void main() {
          vec2 u = gl_FragCoord.xy / uTaille; float z = textureLod(sFond, u, 0.0).r; if (z >= 1.0) discard; vec4 q = uInv * vec4(vec3(u, z) * 2.0 - 1.0, 1.0); vec3 p = q.xyz / q.w, N = normalize(cross(dFdx(p), dFdy(p)));
          vec3 e = uO + uX * clamp(dot(p - uO, uX), -uL, uL); e.y = clamp(p.y, uO.y - 0.6, uO.y + 0.7) * 0.5 + uO.y * 0.5; vec3 d = e - p; float l = length(d); if (l > uR || dela(p)) discard; float k = pow(1.0 - l / uR, 2.0) / (0.35 + l * l * 0.55) * (0.25 + 0.75 * max(0.0, abs(dot(N, d / max(l, 0.01)))));
          vec3 a = textureLod(sImage, vec2(0.5), 3.0).rgb; a /= max(max(a.r, max(a.g, a.b)), 0.12); c = vec4(mix(vec3(0.5, 0.68, 1.0), a, uPart) * k * uForce, 1.0);
        }
        """;
    private static int nuance(String v, String f) { int p = glCreateProgram(); for (int i = 0; i < 2; i++) { int s = glCreateShader(i == 0 ? GL_VERTEX_SHADER : GL_FRAGMENT_SHADER); glShaderSource(s, i == 0 ? v : f); glCompileShader(s); if (glGetShaderi(s, GL_COMPILE_STATUS) == 0) throw new IllegalStateException("faille : " + glGetShaderInfoLog(s)); glAttachShader(p, s); glDeleteShader(s); } glBindAttribLocation(p, 0, "aP"); glBindAttribLocation(p, 1, "aK"); glBindAttribLocation(p, 2, "aB"); glLinkProgram(p); if (glGetProgrami(p, GL_LINK_STATUS) == 0) throw new IllegalStateException("faille : " + glGetProgramInfoLog(p)); glUseProgram(p); int k = glGetUniformLocation(p, "sImage"); if (k >= 0) glUniform1i(k, 0); k = glGetUniformLocation(p, "sFond"); if (k >= 0) glUniform1i(k, 1); return p; }
    private static int texture(int interne, int l, int h, int format, int type) { int t = glGenTextures(); glBindTexture(GL_TEXTURE_2D, t); glTexImage2D(GL_TEXTURE_2D, 0, interne, l, h, 0, format, type, 0L); for (int k : new int[]{GL_TEXTURE_WRAP_S, GL_TEXTURE_WRAP_T}) glTexParameteri(GL_TEXTURE_2D, k, GL_CLAMP_TO_EDGE); for (int k : new int[]{GL_TEXTURE_MIN_FILTER, GL_TEXTURE_MAG_FILTER}) glTexParameteri(GL_TEXTURE_2D, k, format == GL_DEPTH_COMPONENT ? GL_NEAREST : GL_LINEAR); return t; }
    private static void preparer() {
        P[0] = nuance(TRAIT_V, TRAIT_F); P[1] = nuance(ECLAT_V, ECLAT_F); P[2] = nuance(LUEUR_V, LUEUR_F); vao = glGenVertexArrays(); vbo = glGenBuffers(); glBindVertexArray(vao); glBindBuffer(GL_ARRAY_BUFFER, vbo); glBufferData(GL_ARRAY_BUFFER, 1024, GL_STREAM_DRAW); glEnableVertexAttribArray(0); glVertexAttribPointer(0, 3, GL_FLOAT, false, 36, 0); glEnableVertexAttribArray(1); glVertexAttribPointer(1, 4, GL_FLOAT, false, 36, 12); glEnableVertexAttribArray(2); glVertexAttribPointer(2, 2, GL_FLOAT, false, 36, 28);
        petite = texture(GL_RGB8, 16, 16, GL_RGB, GL_UNSIGNED_BYTE); glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR_MIPMAP_LINEAR); glGenerateMipmap(GL_TEXTURE_2D); petiteF = glGenFramebuffers(); pret = true;
    }
    private static int u(int p, String s) { return glGetUniformLocation(P[p], s); }
    private static final float[] M = new float[16]; private static void mat(int p, String s, Matrix4f m) { glUniformMatrix4fv(u(p, s), false, m.get(M)); }
    private static void point(float x, float y, float z, float a, float b1, float c1, float d, float e, float f) { if (b.remaining() < 9) { FloatBuffer q = BufferUtils.createFloatBuffer(b.capacity() * 2); b.flip(); q.put(b); b = q; } b.put(x).put(y).put(z).put(a).put(b1).put(c1).put(d).put(e).put(f); n++; }
    private static void envoyer(int genre) { b.flip(); glBufferData(GL_ARRAY_BUFFER, b, GL_STREAM_DRAW); if (n > 0) glDrawArrays(genre, 0, n); b.clear(); n = 0; }

    // --- ses éclats ------------------------------------------------------------------------------------------------------------------
    private record Eclat(float[] p, float[] uv, Vector3f milieu, Vector3f elan, Vector3f axe, float tourne, float depart, float vie) {}
    private List<Eclat> eclats = List.of(); private boolean brise; private int tour;
    /** L'image d'avant, prise à l'instant où elle casse ; chaque morceau garde le sien. */
    private void briser(Matrix4f vp, Vector3d oeil, Peintre.Porte q, int[] v) {
        brise = true; if (imageL != v[2] || imageH != v[3]) { if (image != 0) glDeleteTextures(image); image = texture(GL_RGB8, imageL = v[2], imageH = v[3], GL_RGB, GL_UNSIGNED_BYTE); } else glBindTexture(GL_TEXTURE_2D, image); glCopyTexSubImage2D(GL_TEXTURE_2D, 0, 0, 0, v[0], v[1], v[2], v[3]);
        Random r = new Random(c.graine); eclats = new ArrayList<>(); float s = (oeil.x - q.p().x) * q.normale().x + (oeil.z - q.p().z) * q.normale().z >= 0 ? 1 : -1; Vector3f o = new Vector3f((float) (q.p().x - oeil.x), (float) (q.p().y - oeil.y), (float) (q.p().z - oeil.z)); Vector4f h = new Vector4f();
        for (float[] e : c.eclats) { float[] uv = new float[6]; boolean bon = true; for (int i = 0; i < 3; i++) { h.set(o.x + q.droite().x * e[i * 2], o.y + e[i * 2 + 1], o.z + q.droite().z * e[i * 2], 1); vp.transform(h); bon &= h.w > .05f; uv[i * 2] = h.x / h.w * .5f + .5f; uv[i * 2 + 1] = h.y / h.w * .5f + .5f; } if (!bon) continue;
            float x = (e[0] + e[2] + e[4]) / 3, y = (e[1] + e[3] + e[5]) / 3, a = s * (.35f + 1.1f * r.nextFloat()), l = x * 1.1f + (r.nextFloat() - .5f) * .5f; Vector3f v3 = new Vector3f(q.droite().x * l + q.normale().x * a, .1f + .9f * r.nextFloat(), q.droite().z * l + q.normale().z * a);
            eclats.add(new Eclat(e, uv, new Vector3f(x, y, 0), v3, new Vector3f(r.nextFloat() - .5f, r.nextFloat() - .5f, r.nextFloat() - .5f).normalize(), 1.5f + 5 * r.nextFloat(), .02f + .22f * Math.abs(x) / c.moitie + .16f * r.nextFloat(), .8f + .6f * r.nextFloat())); }
    }
    private void tomber(Matrix4f vp, Vector3d oeil, Peintre.Porte q, float t) {
        Vector3f o = new Vector3f((float) (q.p().x - oeil.x), (float) (q.p().y - oeil.y), (float) (q.p().z - oeil.z)), d = q.droite(), w = q.normale(); o.fma(o.dot(w) > 0 ? -.015f : .015f, w); Vector3f p = new Vector3f(), g = new Vector3f(); Quaternionf tourne = new Quaternionf(); boolean reste = false;
        for (Eclat e : eclats) { float a = t - e.depart; if (a > e.vie) continue; reste = true; float k = Math.max(0, a), fin = Math.min(1, (e.vie - Math.max(a, 0)) / .35f), taille = .35f + .65f * fin; tourne.rotationAxis(e.tourne * k * Math.min(1, k * 4), e.axe); g.set(o).add(d.x * e.milieu.x + e.elan.x * k, e.milieu.y, d.z * e.milieu.x + e.elan.z * k); float bas = o.y + .03f; g.y = Math.max(g.y + e.elan.y * k - 4.2f * k * k, Math.min(bas, g.y));
            float clair; { p.set(w); tourne.transform(p); clair = Math.abs(p.dot(w)); } if (a <= 0) { taille = 1; clair = 1; }
            for (int i = 0; i < 3; i++) { float x = (e.p[i * 2] - e.milieu.x) * taille, y = (e.p[i * 2 + 1] - e.milieu.y) * taille; p.set(d.x * x, y, d.z * x); tourne.transform(p); point(g.x + p.x, g.y + p.y, g.z + p.z, e.uv[i * 2], e.uv[i * 2 + 1], clair, a <= 0 ? 1 : fin, i == 0 ? 1 : 0, i == 1 ? 1 : 0); } }
        if (!reste) eclats = List.of();
    }

    // --- ses bords ---------------------------------------------------------------------------------------------------------------------
    /** Un trait lumineux, coins compris : x, y, puis quand naît chaque point. */
    private static void trait(Vector3f o, Vector3f d, float[] p, float[] ne, boolean boucle, float large, float force) {
        int m = p.length / 2; float loin = 0; float[] nx = new float[m], ny = new float[m]; for (int i = 0; i < m; i++) { int a = i > 0 ? i - 1 : boucle ? m - 1 : i, z = i < m - 1 ? i + 1 : boucle ? 0 : i; float ux = p[i * 2] - p[a * 2], uy = p[i * 2 + 1] - p[a * 2 + 1], vx = p[z * 2] - p[i * 2], vy = p[z * 2 + 1] - p[i * 2 + 1], u = (float) java.lang.Math.hypot(ux, uy), v = (float) java.lang.Math.hypot(vx, vy); if (u < 1e-5f) { ux = vx; uy = vy; u = v; } if (v < 1e-5f) { vx = ux; vy = uy; v = u; } if (u < 1e-5f) continue; ux /= u; uy /= u; vx /= v; vy /= v; float sx = -(uy + vy), sy = ux + vx, s = (float) java.lang.Math.hypot(sx, sy); if (s < .2f) { sx = -uy; sy = ux; s = 1; } sx /= s; sy /= s; float k = 1 / Math.max(.55f, -sx * uy + sy * ux); nx[i] = sx * k; ny[i] = sy * k; }
        for (int i = 0; i < (boucle ? m : m - 1); i++) { int j = (i + 1) % m; float l = (float) java.lang.Math.hypot(p[j * 2] - p[i * 2], p[j * 2 + 1] - p[i * 2 + 1]), a = ne == null ? 0 : ne[i], z = ne == null ? 0 : ne[j], fi = force * (boucle || i > 0 || m < 3 ? 1 : .8f), fj = force * (boucle || j < m - 1 ? 1 : .15f);
            for (int[] q : COINS) { int x = q[0] == 0 ? i : j; float s = q[1], px = p[x * 2] + nx[x] * s * large, py = p[x * 2 + 1] + ny[x] * s * large; point(o.x + d.x * px, o.y + py, o.z + d.z * px, s, loin + (q[0] == 0 ? 0 : l), q[0] == 0 ? a : z, q[0] == 0 ? fi : fj, 0, 0); } loin += l; }
    }
    private static final int[][] COINS = {{0, -1}, {1, -1}, {1, 1}, {0, -1}, {1, 1}, {0, 1}};
    private float[] tampon;
    private void bords(Vector3f o, Peintre.Porte q, float k) {
        int m = c.epine.length / 2; if (k < .02f) { float[] ne = new float[m]; for (int i = 0; i < m; i++) ne[i] = Math.abs(c.epine[i * 2 + 1] - c.haut * .55f) / (c.haut * .6f) * .75f; trait(o, q.droite(), c.epine, ne, false, .12f, 1); } tampon = c.a(k, tampon); if (k >= .02f) trait(o, q.droite(), tampon, null, true, .12f, 1);
        for (Contour.Branche r : c.branches) { float[] p = r.xy().clone(), ne = new float[p.length / 2]; for (int i = 0; i < ne.length; i++) { p[i * 2] += tampon[r.bord() * 2]; p[i * 2 + 1] += tampon[r.bord() * 2 + 1]; ne[i] = r.ne() + (r.fin() - r.ne()) * i / (ne.length - 1); } trait(o, q.droite(), p, ne, false, .055f, .5f - .2f * k); }
    }

    /** `vue` et `projection` partent de l'œil, comme pour Peintre.Image ; à appeler une fois l'autre monde dessiné dans le passage. sol : éclairer autour (les profondeurs de l'image sont celles de `projection`). */
    public void dessiner(Matrix4f vue, Matrix4f projection, Vector3d oeil, Peintre.Porte q, double t, boolean sol) {
        if (rate || t < ne || finie(t)) return; int[] g = ETAT.garder(), v = ETAT.vp; try {
            glDisable(GL_STENCIL_TEST); glDisable(GL_CLIP_DISTANCE0); glDisable(GL_CULL_FACE); glColorMask(true, true, true, false); glDepthMask(false); glActiveTexture(GL_TEXTURE0); if (!pret) preparer(); glBindFramebuffer(GL_READ_FRAMEBUFFER, g[14]); glBindVertexArray(vao); glBindBuffer(GL_ARRAY_BUFFER, vbo);
            Matrix4f vp = new Matrix4f(projection).mul(vue); float k = ouverte(t), part = Math.min(1, k * 1.2f), force = fermee() ? (float) Math.max(0, 1 - Math.max(0, t - ferme - FERME) / CICATRICE) : 1, fente = fermee() && t > ferme + FERME ? force : fente(t); Vector3f o = new Vector3f((float) (q.p().x - oeil.x), (float) (q.p().y - oeil.y), (float) (q.p().z - oeil.z)); double cote = o.x * q.normale().x + o.z * q.normale().z;
            // pas encore cassée : l'image d'avant, sans les traits de cette fois
            if (!brise && t >= ouvre) { briser(vp, oeil, q, v); ouvre = t; }
            float[] boite = boite(vp, o, q, c.moitie, 0, c.haut), large = boite(vp, o, q, 5, -3, 5); double loin = o.length();
            // la couleur de l'autre côté, prise dans l'image, une fois sur trois
            if (boite != null && k > .3f && tour++ % 3 == 0) { int x0 = v[0] + (int) (boite[0] * v[2]), y0 = v[1] + (int) (boite[1] * v[3]), x1 = v[0] + (int) (boite[2] * v[2]), y1 = v[1] + (int) (boite[3] * v[3]), dx = (x1 - x0) / 4, dy = (y1 - y0) / 5; if (dx > 0 && dy > 0) { glBindFramebuffer(GL_DRAW_FRAMEBUFFER, petiteF); glFramebufferTexture2D(GL_DRAW_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, petite, 0); glBlitFramebuffer(x0 + dx, y0 + dy, x1 - dx, y1 - dy, 0, 0, 16, 16, GL_COLOR_BUFFER_BIT, GL_LINEAR); glBindFramebuffer(GL_DRAW_FRAMEBUFFER, g[14]); glBindTexture(GL_TEXTURE_2D, petite); glGenerateMipmap(GL_TEXTURE_2D); } }
            float vibre = 1 + .06f * (float) (java.lang.Math.sin(t * 21) * java.lang.Math.sin(t * 8.3)); glEnable(GL_BLEND);
            if (sol && large != null && loin < 28) { lueur(vp, o, q, large, v, (.12f * fente + .9f * k) * force * vibre, part); }
            glEnable(GL_DEPTH_TEST); glDepthFunc(GL_LEQUAL);
            if (!eclats.isEmpty()) { glEnable(GL_POLYGON_OFFSET_FILL); glPolygonOffset(-1, -8); glUseProgram(P[1]); mat(1, "uVP", vp); glBindTexture(GL_TEXTURE_2D, image); glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA); tomber(vp, oeil, q, (float) (t - ouvre)); envoyer(GL_TRIANGLES); glDisable(GL_POLYGON_OFFSET_FILL); }
            // un cheveu devant le passage, du côté d'où l'on regarde
            Vector3f pres = new Vector3f(q.normale()).mul(cote > 0 ? -.012f : .012f).add(o); glUseProgram(P[0]); mat(0, "uVP", vp); glUniform3f(u(0, "uX"), q.droite().x, 0, q.droite().z); glUniform1f(u(0, "uT"), (float) (t % 1000)); glUniform1f(u(0, "uFente"), fente); glUniform1f(u(0, "uForce"), force * vibre); glUniform1f(u(0, "uPart"), part); glBindTexture(GL_TEXTURE_2D, petite); glBlendFunc(GL_ONE, GL_ONE); bords(pres, q, k); envoyer(GL_TRIANGLES);
        } catch (RuntimeException e) { rate = true; System.err.println("[nexus-faille] " + e); } finally { b.clear(); n = 0; ETAT.rendre(g); }
    }
    private void lueur(Matrix4f vp, Vector3f o, Peintre.Porte q, float[] z, int[] v, float force, float part) {
        int bits = glGetFramebufferAttachmentParameteri(GL_READ_FRAMEBUFFER, GL_DEPTH_ATTACHMENT, GL_FRAMEBUFFER_ATTACHMENT_OBJECT_TYPE) == GL_NONE ? 0 : glGetFramebufferAttachmentParameteri(GL_READ_FRAMEBUFFER, GL_DEPTH_ATTACHMENT, GL_FRAMEBUFFER_ATTACHMENT_DEPTH_SIZE); if (bits == 0) return; int x = (int) (z[0] * v[2]), y = (int) (z[1] * v[3]), l = (int) (z[2] * v[2]) - x, h = (int) (z[3] * v[3]) - y; if (l < 2 || h < 2) return;
        glActiveTexture(GL_TEXTURE1); if (fondL != v[2] || fondH != v[3] || fondBits != bits) { if (fond != 0) glDeleteTextures(fond); fond = texture(bits == 32 ? GL_DEPTH_COMPONENT32F : GL_DEPTH_COMPONENT24, fondL = v[2], fondH = v[3], GL_DEPTH_COMPONENT, GL_FLOAT); fondBits = bits; } else glBindTexture(GL_TEXTURE_2D, fond); glCopyTexSubImage2D(GL_TEXTURE_2D, 0, x, y, v[0] + x, v[1] + y, l, h); glActiveTexture(GL_TEXTURE0); glBindTexture(GL_TEXTURE_2D, petite);
        glUseProgram(P[2]); mat(2, "uVP", vp); mat(2, "uInv", new Matrix4f(vp).invert()); glUniform3f(u(2, "uO"), o.x, o.y + c.haut * .5f, o.z); glUniform3f(u(2, "uX"), q.droite().x, 0, q.droite().z); glUniform2f(u(2, "uTaille"), v[2], v[3]); glUniform1f(u(2, "uR"), 4.6f); glUniform1f(u(2, "uL"), c.moitie * .8f); glUniform1f(u(2, "uH"), c.haut * .5f); glUniform1i(u(2, "uN"), q.contour().length / 2); glUniform2fv(u(2, "uC"), q.contour()); glUniform1f(u(2, "uForce"), force); glUniform1f(u(2, "uPart"), part);
        glDisable(GL_DEPTH_TEST); glEnable(GL_DEPTH_CLAMP); glEnable(GL_CULL_FACE); glCullFace(GL_FRONT); glBlendFunc(GL_DST_COLOR, GL_ONE); glDrawArrays(GL_TRIANGLES, 0, 36); /* un sol presque noir la reçoit aussi */ glUniform1f(u(2, "uForce"), force * .13f); glBlendFunc(GL_ONE, GL_ONE); glDrawArrays(GL_TRIANGLES, 0, 36); glDisable(GL_CULL_FACE); glDisable(GL_DEPTH_CLAMP);
    }
    /** Où elle tombe dans l'image, de 0 à 1 : gauche, bas, droite, haut ; null : nulle part. */
    private static float[] boite(Matrix4f vp, Vector3f o, Peintre.Porte q, float l, float bas, float haut) {
        float[] r = {1, 1, 0, 0}; Vector4f p = new Vector4f(); for (int i = 0; i < 8; i++) { float a = (i & 1) == 0 ? -l : l, y = (i & 2) == 0 ? bas : haut, n = l < 2 ? 0 : (i & 4) == 0 ? -l : l; p.set(o.x + q.droite().x * a + q.normale().x * n, o.y + y, o.z + q.droite().z * a + q.normale().z * n, 1); vp.transform(p); if (p.w < .05f) return l < 2 ? null : new float[]{0, 0, 1, 1}; float x = p.x / p.w * .5f + .5f, h = p.y / p.w * .5f + .5f; r[0] = Math.min(r[0], x); r[1] = Math.min(r[1], h); r[2] = Math.max(r[2], x); r[3] = Math.max(r[3], h); }
        for (int i = 0; i < 4; i++) r[i] = Math.max(0, Math.min(1, r[i])); return r[2] - r[0] < .002f || r[3] - r[1] < .002f ? null : r;
    }
}
