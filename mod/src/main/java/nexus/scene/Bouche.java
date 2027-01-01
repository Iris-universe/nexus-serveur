package nexus.scene;

import static org.lwjgl.opengl.GL33C.*;

import org.joml.*;
import org.joml.Math;

/**
 * La bouche d'un trou de ver : une sphère où l'on voit tout l'autre univers, et autour d'elle le décor courbé (docs/TROU-DE-VER.md). Chaque point de l'écran suit son rayon de lumière dans la métrique (scene/Metrique), dit de quel côté il sort, vers où, et prend la couleur de ce qu'il y rencontre.
 * Elle naît d'un point qui tremble, et grandit quand l'autre côté est prêt ; elle se referme en repassant par ce point. OpenGL seulement : la même dans Minecraft et dans une scène.
 */
public final class Bouche {
    /** Secondes : le point apparaît ; il grandit ; il se referme. Et sa taille de point, en part de sa taille ouverte. */ public static final double NAIT = .5, GRANDIT = .9, FERME = .6; private static final float POINT = .1f;
    static final Peintre ETAT = new Peintre(); private static int prog, lueur, vao, vide, tAnneau, tOeil, copie, fond, copieL, copieH, fondBits; private static boolean rate; private static final java.util.Map<Integer, java.util.Map<String, Integer>> LIEUX = new java.util.HashMap<>();
    public static final Metrique FORME = Metrique.jeu(); /** Jusqu'où va l'onde de l'ouverture, en rayons. Sans elle, hors de FORME.bord() rien ne change : l'espace y est plat. */ private static final float LOIN = 7;
    private static java.util.concurrent.Future<float[][]> tables; /** À demander dès qu'une bouche peut apparaître : une demi-seconde de calcul, loin du jeu. */ public static synchronized void preparer() { if (tables == null) { var f = new java.util.concurrent.FutureTask<>(() -> new float[][]{FORME.anneau(), FORME.oeil()}); tables = f; Thread t = new Thread(f, "nexus-trou-de-ver"); t.setDaemon(true); t.setPriority(Thread.MIN_PRIORITY); t.start(); } }

    /** Un PC modeste : des pas deux fois plus grands le long de chaque rayon. */ public static boolean vite;
    /** Peut-on dessiner ? */ public static boolean prete() { preparer(); return tables.isDone(); }
    private final double ne; private double ouvre = 1e18, ferme = 1e18; private float aFerme = 1;
    public Bouche(double t) { ne = t; preparer(); } public static Bouche ouverte(double t) { Bouche b = new Bouche(t - 60); b.ouvre = t - 60; return b; }
    public void ouvrir(double t) { if (ouvre > 1e17) ouvre = Math.max(t, ne + NAIT); } public void fermer(double t) { if (ferme > 1e17) { aFerme = taille(t); ferme = t; } }
    public boolean fermee() { return ferme < 1e17; } public boolean finie(double t) { return t > ferme + FERME; }
    /** De 0 (rien) à 1 (ouverte) ; le point vaut POINT. */
    public float taille(double t) {
        if (t < ne) return 0; double n = Math.min(1, (t - ne) / NAIT), p = POINT * n * n * (3 - 2 * n) * (1 + .1 * Math.sin(t * 9.7) + .07 * Math.sin(t * 23.1)); if (t > ouvre) { double x = Math.min(1, (t - ouvre) / GRANDIT), e = 1 - java.lang.Math.pow(1 - x, 3) * Math.cos(x * 5.2); /* elle dépasse un peu, puis se pose */ p += (e - p) * Math.min(1, x * 4); }
        if (fermee()) { double f = Math.min(1, (t - ferme) / FERME); p = aFerme * java.lang.Math.pow(1 - f, 1.6); } return (float) Math.max(0, p);
    }
    /** A-t-elle commencé à grandir ? */ public boolean grandit(double t) { return t > ouvre; } /** Assez grande pour passer. */ public boolean passable(double t) { return !fermee() && t > ouvre + GRANDIT * .5; }
    /** À quelle distance de la gorge est un œil à r rayons du milieu. De près, un pas dans le jeu est un pas dans l'espace courbé : l'image se resserre à notre allure, sans sauter au passage. De loin, la sphère a la taille qu'on lui voit. */ public static double oeil(double r) { double p = Math.max(0, r - 1), k = p / (p + .6); return p + (FORME.distance(r) - FORME.a - p) * k * k; }
    /** L'onde que fait l'espace en s'ouvrant ou en se refermant : où en est son front, en rayons, et sa force. */ private float[] onde(double t) { double a = t > ferme ? t - ferme - FERME * .4 : t - ouvre; return a < 0 || a > 1.1 ? new float[]{0, 0} : new float[]{(float) (a * 6.5), (float) (.05 * (1 - a / 1.1) * (1 - a / 1.1))}; }

    /** Ce qu'il faut pour la dessiner. vue et projection partent de l'œil ; centre : du milieu de la bouche à l'œil, compté depuis l'œil, en mètres ; rayon : ouverte en grand. ici et labas : ce qui l'entoure des deux côtés (null : pas encore). ecran : l'image déjà dessinée est bien celle de ce côté-ci. */
    public record Vue(Matrix4f vue, Matrix4f projection, Vector3f centre, float rayon, Autour ici, Autour labas, Matrix3f miroir, boolean ecran) {}
    /** Trou.miroir, pour ceux qui dessinent. */ public static Matrix3f miroir(double lacet, double lacetLa) { return Trou.miroir(lacet, lacetLa); }
    /** De combien tourne un corps qui passe, entré par le point `n` (du milieu de la bouche vers lui) : son regard et son élan tournent d'autant, et l'image ne saute pas. */
    public static double virage(Matrix3f miroir, double nx, double nz) { Vector3f m = miroir.transform(new Vector3f((float) nx, 0, (float) nz)); return java.lang.Math.atan2(m.z, m.x) - java.lang.Math.atan2(-nz, -nx); }

    static final String COMMUN = """
        #version 150 core
        uniform sampler2D sAnneau, sOeil; const float PI = 3.14159265359;
        float lire(sampler2D s, float x, int y, int n) { x = clamp(x, 0.0, float(n) - 1.0001); int i = int(x); return mix(texelFetch(s, ivec2(i, y), 0).r, texelFetch(s, ivec2(i + 1, y), 0).r, x - float(i)); }
        /* l'angle que balaie un rayon autour de la bouche, de l'œil à l'infini ; psi : son angle avec la direction de la bouche ; r, v : où est l'œil (en rayons, et dans la table) ; dedans : il sort de l'autre côté */
        float balaye(float psi, float r, float v, out bool dedans) {
          float b = r * sin(psi), y = psi > PI * 0.5 ? PI - psi : psi, w = (1.0 - sqrt(max(0.0, 1.0 - y * 2.0 / PI))) * (@X@ - 1.0), q = clamp(v * (@Y@ - 1.0), 0.0, @Y@ - 1.0001); int j = int(q);
          float o = y + mix(lire(sOeil, w, j, int(@X@)), lire(sOeil, w, j + 1, int(@X@)), q - float(j)); dedans = false; if (psi > PI * 0.5) return o;
          dedans = b < 1.0; float u = -log(max(1e-12, dedans ? 1.0 - b : 1.0 - 1.0 / b)) / @FIN@ * (@B@ - 1.0); return 2.0 * (lire(sAnneau, u, dedans ? 0 : 1, int(@B@)) + (dedans ? 0.0 : PI * 0.5)) - o;
        }
        """.replace("@X@", Metrique.X + ".0").replace("@Y@", Metrique.Y + ".0").replace("@B@", Metrique.B + ".0").replace("@FIN@", Metrique.FIN + "");
    private static final String PLEIN = """
        #version 150 core
        void main() { gl_Position = vec4(gl_VertexID == 1 ? 3.0 : -1.0, gl_VertexID == 2 ? 3.0 : -1.0, 0.0, 1.0); }
        """, LENTILLE = COMMUN + """
        uniform sampler2D sImage, sFond; uniform samplerCube sIci, sIciD, sLa, sLaD; uniform mat4 uInv, uVP; uniform mat3 uMiroir; uniform vec3 uC; uniform vec2 uTaille, uOnde; uniform float uR, uRr, uV, uLoin, uPret, uT, uCote; uniform int uIci, uLa, uEcran, uVite; out vec4 c;
        float loinDe(vec2 u) { float z = textureLod(sFond, u, 0.0).r; if (z >= 1.0) return 1e5; vec4 q = uInv * vec4(vec3(u, z) * 2.0 - 1.0, 1.0); return min(1e5, length(q.xyz / q.w)); }
        /* ce que rencontre, dans tout ce qui entoure la bouche, le rayon qui en part vers u en passant à b·w de son milieu */
        vec3 autour(samplerCube s, samplerCube sd, vec3 u, vec3 w, float b, float net) { float k = 0.1 * uR, av = k, d = 0.0; vec3 p = u; float pas = uVite == 1 ? 3.0 : 1.9; int n = uVite == 1 ? 5 : 9; for (int i = 0; i < n; i++) { p = u * k + w * b; d = textureLod(sd, p, 0.0).r; if (length(p) > d) break; av = k; k *= pas; }
          if (length(p) > d) { float lo = av, hi = k; for (int i = 0; i < 5; i++) { k = 0.5 * (lo + hi); p = u * k + w * b; if (length(p) > textureLod(sd, p, 0.0).r) hi = k; else lo = k; } p = u * lo + w * b; } for (int i = 0; i < 2; i++) { d = textureLod(sd, p, 0.0).r; vec3 q = u * sqrt(max(d * d - b * b, uR * uR * 0.01)) + w * b; if (abs(textureLod(sd, q, 0.0).r - length(q)) > 0.1 * d + 0.1) break; p = q; } return textureLod(s, p, net).rgb; }
        const float PAS[17] = float[17](-3.0, -1.5, -0.7, -0.25, 0.0, 0.25, 0.7, 1.3, 2.2, 3.6, 6.0, 10.0, 17.0, 30.0, 60.0, 200.0, 60000.0);
        /* le rayon courbé, à la distance s : tout droit, puis tout droit après le tournant ; loin : sa distance à l'œil */
        vec3 point(vec3 d, vec3 u, vec3 w, float s, float s0, float bm, float m0, out float loin) { float q = s - s0, m = clamp((0.5 * (1.0 + q / sqrt(q * q + bm * bm + 0.01 * uR * uR)) - m0) / (1.0 - m0), 0.0, 1.0); vec3 x = mix(d * s, uC + u * q + w * bm, m); loin = length(x); return x; }
        vec2 vers(vec3 x, out bool hors) { vec4 e = uVP * vec4(x, 1.0); vec2 v = e.xy / max(e.w, 1e-4) * 0.5 + 0.5; hors = e.w < 0.001 || v.x < 0.0 || v.y < 0.0 || v.x > 1.0 || v.y > 1.0; return v; }
        float grain(vec3 p) { return fract(sin(dot(floor(p), vec3(12.9898, 78.233, 37.719))) * 43758.5453); }
        void main() {
          vec2 pt = gl_FragCoord.xy / uTaille; vec4 h = uInv * vec4(pt * 2.0 - 1.0, 1.0, 1.0); vec3 d = normalize(h.xyz / h.w); float rc = length(uC); vec3 n = -uC / rc; float co = -dot(d, n); vec3 t = d + n * co; float si = length(t), psi = atan(si, co); t = si > 1e-6 ? t / si : normalize(cross(n, vec3(0.3, 1.0, 0.2)));
          float b = uRr * si, s0 = rc * co, portee = co > 0.0 ? b : uRr; if (portee > uLoin && uEcran == 1) discard; float zd = uEcran == 1 ? loinDe(pt) : 1e5;
          bool dedans; float f = balaye(psi, uRr, uV, dedans), bm = b * uR;
          /* ce qui est devant la bouche ne change pas */
          if (uEcran == 1 && co > 0.0 && zd < (dedans ? s0 - sqrt(max(0.0, uR * uR - bm * bm)) : s0 - 5.0 * uR)) discard;
          if (!dedans) { float plat = PI - psi, a = f - plat; a += uOnde.y * sin((b - uOnde.x) * 5.0) * exp(-pow((b - uOnde.x) * 1.1, 2.0)) * smoothstep(1.0, 1.6, b); if (abs(a) < 0.0004 && uEcran == 1) discard; f = plat + a; }
          vec3 u = cos(f) * n + sin(f) * t, w = sin(f) * n - cos(f) * t; float fin = length(fwidth(u)), net = clamp(log2(max(1e-6, fin) * uCote / 1.5708), 0.0, 5.0);
          if (dedans) { if (uLa == 1) c = vec4(autour(sLa, sLaD, uMiroir * u, uMiroir * w, bm, net), 1.0); else c = vec4(0.0, 0.0, 0.0, 1.0);
            if (uPret < 1.0) { /* l'autre côté n'est pas encore là : l'écume, des bulles qui naissent et meurent */ vec3 q = (uMiroir * u) * 7.0; float e = 0.0; for (int i = 0; i < 3; i++) { vec3 g = q * (1.0 + float(i) * 1.7) + uT * (0.7 + float(i) * 0.4); float k = grain(g); vec3 l = fract(g) - 0.5; e += smoothstep(0.5, 0.1, length(l)) * smoothstep(0.55, 1.0, fract(k + uT * 0.9)) * k; } c.rgb = mix(vec3(0.02, 0.025, 0.05) + vec3(0.42, 0.55, 0.85) * e * 0.55, c.rgb, uPret); }
            return; }
          if (uEcran == 1) { /* dans l'image déjà dessinée : le point où passe le rayon courbé, en suivant les distances */
            float m0 = 0.5 * (1.0 - s0 / sqrt(s0 * s0 + bm * bm + 0.01 * uR * uR)), k, x, av = 0.05; vec2 v = pt; bool bon = false, hors = false;
            /* on avance le long du rayon jusqu'à passer derrière quelque chose, puis on serre ; derrière un objet du premier plan, on continue */
            for (int i = 0; i < 17 && !bon && !hors; i += 1 + uVite) { float s = max(0.06, s0 + uR * PAS[i]); if (i < 16 && s <= av) continue; v = vers(point(d, u, w, s, s0, bm, m0, x), hors); k = hors ? 0.0 : loinDe(v); if (x < k && i < 16) { av = s; continue; }
              if (i == 16 && k > 9e4) { bon = true; break; } float lo = av, hi = s; bool h = hors; for (int l = 0; l < 6 - uVite; l++) { float q = 0.5 * (lo + hi); v = vers(point(d, u, w, q, s0, bm, m0, x), h); k = h ? 0.0 : loinDe(v); if (x < k) lo = q; else hi = q; }
              /* un sol vu de biais veut plus fin que des moitiés */ float q = lo; for (int l = 0; l < 4; l++) { v = vers(point(d, u, w, q, s0, bm, m0, x), h); if (h) break; k = loinDe(v); q = clamp(q + k - x, av, s); } bon = !h && abs(x - k) < 0.02 * uR + 0.02 * k; if (i == 16) break; av = s; }
            vec2 g = min(v, 1.0 - v) * vec2(uTaille.x / uTaille.y, 1.0); float bord = bon ? smoothstep(0.0, 0.04, min(g.x, g.y)) : 0.0; if (uIci == 0) { /* rien qu'un PC modeste : le bord de l'image, prolongé */ c = vec4(textureLod(sImage, bon ? v : clamp(v, 0.002, 0.998), 0.0).rgb, 1.0); return; }
            vec3 a = bord < 1.0 ? autour(sIci, sIciD, u, w, bm, net) : vec3(0.0); c = vec4(mix(a, textureLod(sImage, v, 0.0).rgb, bord), 1.0); return; }
          c = uIci == 1 ? vec4(autour(sIci, sIciD, u, w, bm, net), 1.0) : vec4(0.0, 0.0, 0.0, 1.0);
        }
        """, LUEUR = """
        #version 150 core
        /* l'autre monde éclaire celui-ci par l'ouverture : une boule de lumière de sa couleur, sans rien de plus que ce qui passe */
        uniform sampler2D sFond; uniform samplerCube sLa; uniform mat4 uInv; uniform vec3 uC; uniform vec2 uTaille; uniform float uR, uForce; out vec4 c;
        void main() { vec2 u = gl_FragCoord.xy / uTaille; float z = textureLod(sFond, u, 0.0).r; if (z >= 1.0) discard; vec4 q = uInv * vec4(vec3(u, z) * 2.0 - 1.0, 1.0); vec3 p = q.xyz / q.w, N = normalize(cross(dFdx(p), dFdy(p))), d = uC - p; float l = length(d); if (l > uR * 6.0) discard; vec3 k = vec3(0.0); for (int i = 0; i < 6; i++) { vec3 e = vec3(0.0); e[i / 2] = (i & 1) == 0 ? 1.0 : -1.0; k += textureLod(sLa, e, 12.0).rgb; } c = vec4(k / 6.0 * uForce * min(1.0, uR * uR / (l * l)) * abs(dot(N, d / l)) * pow(1.0 - l / (uR * 6.0), 2.0), 1.0); }
        """;
    static int nuance(String v, String f, String... sorties) { int p = glCreateProgram(); for (int i = 0; i < 2; i++) { int s = glCreateShader(i == 0 ? GL_VERTEX_SHADER : GL_FRAGMENT_SHADER); glShaderSource(s, i == 0 ? v : f); glCompileShader(s); if (glGetShaderi(s, GL_COMPILE_STATUS) == 0) throw new IllegalStateException("trou de ver : " + glGetShaderInfoLog(s)); glAttachShader(p, s); glDeleteShader(s); } for (int i = 0; i < sorties.length; i++) glBindFragDataLocation(p, i, sorties[i]); glLinkProgram(p); if (glGetProgrami(p, GL_LINK_STATUS) == 0) throw new IllegalStateException("trou de ver : " + glGetProgramInfoLog(p)); return p; }
    private static int u(int p, String n) { return LIEUX.computeIfAbsent(p, k -> new java.util.HashMap<>()).computeIfAbsent(n, k -> glGetUniformLocation(p, k)); }
    private static int table(float[] d, int l, int h) { int t = glGenTextures(); glBindTexture(GL_TEXTURE_2D, t); glPixelStorei(GL_UNPACK_ALIGNMENT, 4); glPixelStorei(GL_UNPACK_ROW_LENGTH, 0); glTexImage2D(GL_TEXTURE_2D, 0, GL_R32F, l, h, 0, GL_RED, GL_FLOAT, d); glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST); glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_NEAREST); return t; }
    private static void copier(int[] v, int fbo) {
        glBindFramebuffer(GL_READ_FRAMEBUFFER, fbo); int at = glGetFramebufferAttachmentParameteri(GL_READ_FRAMEBUFFER, GL_DEPTH_ATTACHMENT, GL_FRAMEBUFFER_ATTACHMENT_OBJECT_TYPE), bits = at == GL_NONE ? 0 : glGetFramebufferAttachmentParameteri(GL_READ_FRAMEBUFFER, GL_DEPTH_ATTACHMENT, GL_FRAMEBUFFER_ATTACHMENT_DEPTH_SIZE); if (bits == 0) throw new IllegalStateException("pas de profondeur");
        glActiveTexture(GL_TEXTURE0); if (copieL != v[2] || copieH != v[3] || fondBits != bits) { if (copie != 0) { glDeleteTextures(copie); glDeleteTextures(fond); } copie = glGenTextures(); fond = glGenTextures(); for (int k = 0; k < 2; k++) { glBindTexture(GL_TEXTURE_2D, k == 0 ? copie : fond); glTexImage2D(GL_TEXTURE_2D, 0, k == 0 ? GL_RGB8 : bits == 32 ? GL_DEPTH_COMPONENT32F : GL_DEPTH_COMPONENT24, v[2], v[3], 0, k == 0 ? GL_RGB : GL_DEPTH_COMPONENT, k == 0 ? GL_UNSIGNED_BYTE : GL_FLOAT, 0L); glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, k == 0 ? GL_LINEAR : GL_NEAREST); glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, k == 0 ? GL_LINEAR : GL_NEAREST); glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE); glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE); } copieL = v[2]; copieH = v[3]; fondBits = bits; }
        glBindTexture(GL_TEXTURE_2D, fond); glCopyTexSubImage2D(GL_TEXTURE_2D, 0, 0, 0, v[0], v[1], v[2], v[3]);
    }
    private static void image(int[] v) { glActiveTexture(GL_TEXTURE0); glBindTexture(GL_TEXTURE_2D, copie); glCopyTexSubImage2D(GL_TEXTURE_2D, 0, 0, 0, v[0], v[1], v[2], v[3]); }
    private static void cube(int i, int t) { glActiveTexture(GL_TEXTURE0 + i); glBindTexture(GL_TEXTURE_CUBE_MAP, t); glBindSampler(i, 0); }

    /** À appeler une fois l'image finie, avant la main et l'interface. pret : de 0 (l'écume) à 1 (l'autre monde). */
    /** Le rectangle {x, y, large, haut} de l'écran hors duquel un cône de demi-angle al autour de (x, y, z) n'est pas ; null : tout l'écran. */ public static int[] zone(double x, double y, double z, double al, double fx, double fy, int l, int h) { double d = java.lang.Math.sqrt(x * x + y * y + z * z); int[] a = bornes(x, z, d, al, fx, l), b = bornes(y, z, d, al, fy, h); return a == null || b == null ? null : new int[]{a[0], b[0], a[1] - a[0], b[1] - b[0]}; }
    /** Les points de l'écran entre lesquels tient un cône de demi-angle al, vu dans le plan de cet axe ; son milieu, à la distance d de l'œil, y est en (x, z) ; null s'il déborde derrière l'œil. */
    static int[] bornes(double x, double z, double d, double al, double f, int n) { /* vu de biais, il paraît plus large */ double a = java.lang.Math.atan2(x, z), w = java.lang.Math.sin(al) * d / java.lang.Math.max(1e-9, java.lang.Math.hypot(x, z)); if (w >= 1) return null; al = java.lang.Math.asin(w); if (java.lang.Math.abs(a) + al > 1.5) return null; int p = (int) java.lang.Math.floor((java.lang.Math.tan(a - al) * f * .5 + .5) * n) - 1, q = (int) java.lang.Math.ceil((java.lang.Math.tan(a + al) * f * .5 + .5) * n) + 1; p = java.lang.Math.max(0, java.lang.Math.min(n, p)); q = java.lang.Math.max(p, java.lang.Math.min(n, q)); return new int[]{p, q}; }
    public void dessiner(Vue q, double t, float pret) {
        int[] zone = null; float r = q.rayon * taille(t); if (rate || r < .004f || finie(t) || tables == null || !tables.isDone()) return; int[] g = ETAT.garder(), v = ETAT.vp; int[] samplers = new int[9]; try {
            if (prog == 0) { float[][] d = tables.get(); tAnneau = table(d[0], Metrique.B, 2); tOeil = table(d[1], Metrique.X, Metrique.Y); prog = nuance(PLEIN, LENTILLE); lueur = nuance(PLEIN, LUEUR); vao = glGenVertexArrays(); vide = glGenTextures(); glBindTexture(GL_TEXTURE_CUBE_MAP, vide); for (int i = 0; i < 6; i++) glTexImage2D(GL_TEXTURE_CUBE_MAP_POSITIVE_X + i, 0, GL_RGBA8, 1, 1, 0, GL_RGBA, GL_UNSIGNED_BYTE, new int[1]); glTexParameteri(GL_TEXTURE_CUBE_MAP, GL_TEXTURE_MIN_FILTER, GL_NEAREST); glUseProgram(prog); String[] n = {"sImage", "sFond", "", "sAnneau", "sOeil", "sIci", "sIciD", "sLa", "sLaD"}; for (int i = 0; i < n.length; i++) if (!n[i].isEmpty()) glUniform1i(u(prog, n[i]), i); glUseProgram(lueur); glUniform1i(u(lueur, "sFond"), 1); glUniform1i(u(lueur, "sLa"), 7); }
            float rc = Math.max(q.centre.length(), 1e-3f), rr = Math.max(1, rc / r); Vector3f c = new Vector3f(q.centre); if (rc < r) c.mul(r / rc); Matrix4f vp = new Matrix4f(q.projection).mul(q.vue), inv = new Matrix4f(vp).invert(); float[] o = onde(t); float loin = o[1] > 0 ? LOIN : (float) Math.min(LOIN, FORME.bord()); if (q.ecran && rr > loin) { /* hors de vue ? */ Vector4f e = vp.transform(new Vector4f(c, 1)); float z = e.w, m = loin * r * Math.max(q.projection.m00(), q.projection.m11()); if (z < -loin * r || Math.abs(e.x) > z + m * 1.5f || Math.abs(e.y) > z + m * 1.5f) return;
                /* rien ne change hors du cône qui la contient : n'y dessiner rien */ Vector3f k = q.vue.transformDirection(new Vector3f(c)); double al = java.lang.Math.asin(Math.min(1, loin / rr * 1.02)); zone = zone(k.x, k.y, -k.z, al, q.projection.m00(), q.projection.m11(), v[2], v[3]); }
            glDisable(GL_STENCIL_TEST); glDisable(GL_DEPTH_TEST); glDisable(GL_CULL_FACE); glDisable(GL_BLEND); glDepthMask(false); glColorMask(true, true, true, false); glBindVertexArray(vao); glEnable(GL_TEXTURE_CUBE_MAP_SEAMLESS); for (int i = 3; i < 9; i++) { glActiveTexture(GL_TEXTURE0 + i); samplers[i] = glGetInteger(GL_SAMPLER_BINDING); }
            copier(v, g[14]); boolean la = q.labas != null && q.labas.complet(), ici = q.ici != null && q.ici.complet(); float[] m = new float[16]; if (la && q.ecran && pret > 0) { glUseProgram(lueur); glActiveTexture(GL_TEXTURE1); glBindTexture(GL_TEXTURE_2D, fond); cube(7, q.labas.couleurs); glUniformMatrix4fv(u(lueur, "uInv"), false, inv.get(m)); glUniform3f(u(lueur, "uC"), q.centre.x, q.centre.y, q.centre.z); glUniform2f(u(lueur, "uTaille"), v[2], v[3]); glUniform1f(u(lueur, "uR"), r); glUniform1f(u(lueur, "uForce"), .9f * pret); glEnable(GL_BLEND); glBlendFunc(GL_DST_COLOR, GL_ONE); glDrawArrays(GL_TRIANGLES, 0, 3); glUniform1f(u(lueur, "uForce"), .1f * pret); glBlendFunc(GL_ONE, GL_ONE); glDrawArrays(GL_TRIANGLES, 0, 3); glDisable(GL_BLEND); }
            image(v); glActiveTexture(GL_TEXTURE1); glBindTexture(GL_TEXTURE_2D, fond); glActiveTexture(GL_TEXTURE3); glBindTexture(GL_TEXTURE_2D, tAnneau); glBindSampler(3, 0); glActiveTexture(GL_TEXTURE4); glBindTexture(GL_TEXTURE_2D, tOeil); glBindSampler(4, 0); cube(5, ici ? q.ici.couleurs : vide); cube(6, ici ? q.ici.distances : vide); cube(7, la ? q.labas.couleurs : vide); cube(8, la ? q.labas.distances : vide); glUseProgram(prog);
            glUniformMatrix4fv(u(prog, "uInv"), false, inv.get(m)); glUniformMatrix4fv(u(prog, "uVP"), false, vp.get(m)); glUniformMatrix3fv(u(prog, "uMiroir"), false, q.miroir.get(new float[9])); glUniform3f(u(prog, "uC"), c.x, c.y, c.z); glUniform2f(u(prog, "uTaille"), v[2], v[3]); glUniform2f(u(prog, "uOnde"), o[0], o[1]); glUniform1f(u(prog, "uR"), r); glUniform1f(u(prog, "uRr"), (float) FORME.rayon(FORME.a + oeil(rr))); double d = oeil(rr); glUniform1f(u(prog, "uV"), (float) (d / (1 + d))); glUniform1f(u(prog, "uLoin"), loin); glUniform1f(u(prog, "uPret"), la ? pret : 0); glUniform1f(u(prog, "uT"), (float) (t % 1000)); glUniform1f(u(prog, "uCote"), la ? q.labas.cote : ici ? q.ici.cote : 256); glUniform1i(u(prog, "uIci"), ici ? 1 : 0); glUniform1i(u(prog, "uLa"), la ? 1 : 0); glUniform1i(u(prog, "uEcran"), q.ecran ? 1 : 0); glUniform1i(u(prog, "uVite"), vite ? 1 : 0);
            int[] boite = new int[4]; glGetIntegerv(GL_SCISSOR_BOX, boite); if (zone != null) { glEnable(GL_SCISSOR_TEST); glScissor(v[0] + zone[0], v[1] + zone[1], zone[2], zone[3]); } glDrawArrays(GL_TRIANGLES, 0, 3); glScissor(boite[0], boite[1], boite[2], boite[3]);
        } catch (RuntimeException | java.util.concurrent.ExecutionException | InterruptedException e) { rate = true; System.err.println("[nexus-trou-de-ver] " + e); } finally { for (int i = 5; i < 9; i++) cube(i, 0); for (int i = 3; i < 9; i++) if (samplers[i] != 0) glBindSampler(i, samplers[i]); ETAT.rendre(g); }
    }
}
