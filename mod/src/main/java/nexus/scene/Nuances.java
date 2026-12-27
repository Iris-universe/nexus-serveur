package nexus.scene;

/**
 * Les seuls programmes que la carte graphique reçoit pour une scène : les nôtres. Un univers n'en envoie jamais (décision écrite dans docs/SCENE.md) ;
 * il choisit des nombres et des images, pas des calculs.
 */
final class Nuances {
    static final String CIEL = """
        uniform vec3 uHaut, uHorizon, uBas, uBrume, uSoleil, uSoleilC; uniform vec4 uAstre[4]; uniform vec4 uAstreC[4]; uniform int uAstres;
        vec3 ciel(vec3 d) { float h = d.y; vec3 c = h > 0.0 ? mix(uHorizon, uHaut, 1.0 - pow(1.0 - h, 3.0)) : mix(uHorizon, uBas, 1.0 - pow(1.0 - min(-h * 1.6, 1.0), 3.0)); float s = max(dot(d, -uSoleil), 0.0); return c + uSoleilC * (0.10 * pow(s, 6.0) + 0.16 * pow(s, 60.0)); }
        vec3 sortie(vec3 c) { c = max(c, vec3(0.0)); c = c * (2.51 * c + 0.03) / (c * (2.43 * c + 0.59) + 0.14); return pow(clamp(c, 0.0, 1.0), vec3(1.0 / 2.2)); }
        """;
    static final String FORME_V = """
        #version 150 core
        in vec3 aP; in vec4 aN; in vec4 aC; in vec2 aU; in vec4 aJ; in vec4 aW; in vec4 i0, i1, i2, i3;
        uniform mat4 uVP; uniform vec3 uOeil; uniform vec4 uPlan; uniform bool uSquelette; uniform vec4 uOs[192]; uniform vec2 uGlisse;
        out vec3 vP, vN; out vec4 vC; out vec2 vU;
        void main() {
            vec4 p = vec4(aP, 1.0); vec3 n = aN.xyz;
            if (uSquelette) { vec3 q = vec3(0.0), m = vec3(0.0); for (int k = 0; k < 4; k++) { float w = aW[k]; if (w <= 0.0) continue; int b = int(aJ[k] + 0.5) * 3; q += w * vec3(dot(uOs[b], p), dot(uOs[b + 1], p), dot(uOs[b + 2], p)); m += w * vec3(dot(uOs[b].xyz, n), dot(uOs[b + 1].xyz, n), dot(uOs[b + 2].xyz, n)); } p = vec4(q, 1.0); n = m; }
            vP = vec3(dot(i0, p), dot(i1, p), dot(i2, p)) - uOeil; vN = vec3(dot(i0.xyz, n), dot(i1.xyz, n), dot(i2.xyz, n)); vC = vec4(aC.rgb * i3.rgb, aC.a); vU = aU + uGlisse * i3.w; gl_ClipDistance[0] = dot(uPlan, vec4(vP, 1.0)); gl_Position = uVP * vec4(vP, 1.0);
        }
        """;
    static final String FORME_F = """
        #version 150 core
        in vec3 vP, vN; in vec4 vC; in vec2 vU; out vec4 sortieC;
        uniform vec4 uCouleur; uniform vec2 uMat; uniform vec3 uLueur; uniform bool uImage; uniform float uSeuil; uniform sampler2D sImage; uniform sampler2DShadow sOmbre; uniform int uOmbre; uniform mat4 uSoleilM; uniform float uTexel, uOmbreLoin;
        uniform int uPoints; uniform vec4 uPointP[24]; uniform vec3 uPointC[24]; uniform vec2 uBrumeL;
        """ + CIEL + """
        float ombre(vec3 n) {
            if (uOmbre == 0) return 1.0; vec4 q = uSoleilM * vec4(vP + n * 0.05, 1.0); vec3 s = q.xyz * 0.5 + 0.5; if (any(lessThan(s, vec3(0.0))) || any(greaterThan(s, vec3(1.0)))) return 1.0; float r = 0.0; s.z -= 0.0012;
            for (int x = -uOmbre; x <= uOmbre; x++) for (int y = -uOmbre; y <= uOmbre; y++) r += texture(sOmbre, vec3(s.xy + vec2(x, y) * uTexel, s.z)); float k = float(2 * uOmbre + 1); r /= k * k; return mix(r, 1.0, smoothstep(uOmbreLoin * 0.8, uOmbreLoin, length(vP)));
        }
        vec3 lumiere(vec3 base, vec3 n, vec3 v, vec3 l, vec3 c, float me, float ru, vec3 f0) {
            float nl = dot(n, l); if (nl <= 0.0) return vec3(0.0); vec3 h = normalize(l + v); float nh = max(dot(n, h), 0.0), nv = max(dot(n, v), 0.05), a = ru * ru, a2 = a * a, d = nh * nh * (a2 - 1.0) + 1.0; float k = (ru + 1.0) * (ru + 1.0) / 8.0;
            vec3 f = f0 + (1.0 - f0) * pow(1.0 - max(dot(h, v), 0.0), 5.0); vec3 s = f * (a2 / (3.1416 * d * d)) / (4.0 * (nl * (1.0 - k) + k) * (nv * (1.0 - k) + k)); return (base * (1.0 - me) * (1.0 - f) / 3.1416 + min(s, vec3(8.0))) * c * nl;
        }
        void main() {
            vec4 b = vC * uCouleur; if (uImage) { vec4 t = texture(sImage, vU); b *= vec4(pow(t.rgb, vec3(2.2)), t.a); } if (b.a < uSeuil) discard;
            vec3 n = normalize(vN), v = normalize(-vP); if (!gl_FrontFacing) n = -n; float me = uMat.x, ru = uMat.y; vec3 f0 = mix(vec3(0.04), b.rgb, me);
            vec3 c = lumiere(b.rgb, n, v, -uSoleil, uSoleilC * ombre(n), me, ru, f0);
            vec3 am = mix(mix(uBas, uHorizon, 0.55), uHaut * 1.35 + uHorizon * 0.18, n.y * 0.5 + 0.5); c += b.rgb * (1.0 - me) * am * 0.62; vec3 r = reflect(-v, n); vec3 re = mix(ciel(r), am, ru * ru); vec3 fr = f0 + (max(vec3(1.0 - ru), f0) - f0) * pow(1.0 - max(dot(n, v), 0.0), 5.0); c += re * fr * mix(1.0, 0.45, ru);
            for (int i = 0; i < uPoints; i++) { vec3 l = uPointP[i].xyz - vP; float d2 = dot(l, l), po = uPointP[i].w, q = d2 / (po * po); if (q >= 1.0) continue; float at = (1.0 - q) * (1.0 - q) / (d2 + 0.35); c += lumiere(b.rgb, n, v, l / sqrt(d2), uPointC[i] * at, me, ru, f0); }
            c += uLueur * vC.rgb; float loin = length(vP), g = smoothstep(uBrumeL.x, uBrumeL.y, loin); vec3 fond = mix(uBrume, ciel(vec3(-v.x, max(-v.y, 0.0), -v.z)), 0.65); c = mix(c, fond, g * g * 0.3 + g * 0.7);
            sortieC = vec4(sortie(c), b.a);
        }
        """;
    static final String OMBRE_F = """
        #version 150 core
        in vec3 vP, vN; in vec4 vC; in vec2 vU; void main() {}
        """;
    /** Un triangle qui couvre l'écran ; uFond : à quelle profondeur. */
    static final String PLEIN_V = """
        #version 150 core
        uniform mat4 uInverse; out vec3 vD; void main() { vec2 p = vec2(gl_VertexID == 1 ? 3.0 : -1.0, gl_VertexID == 2 ? 3.0 : -1.0); vec4 a = uInverse * vec4(p, 1.0, 1.0), b = uInverse * vec4(p, -1.0, 1.0); vD = a.xyz / a.w - b.xyz / b.w; gl_Position = vec4(p, 1.0, 1.0); }
        """;
    static final String CIEL_F = """
        #version 150 core
        in vec3 vD; out vec4 sortieC;
        """ + CIEL + """
        void main() {
            vec3 d = normalize(vD), c = ciel(d);
            for (int i = 0; i < uAstres; i++) { vec3 a = uAstre[i].xyz; float r = uAstre[i].w, k = dot(d, a); if (k <= 0.0) continue; vec3 e = d / k - a; float q = length(e) / r; if (q >= 1.02) continue; float bord = smoothstep(1.02, 0.98, q); vec3 n = normalize(e / r - a * sqrt(max(0.0, 1.0 - min(q, 1.0) * min(q, 1.0)))); float l = uAstreC[i].w > 0.5 ? smoothstep(-0.15, 0.6, dot(n, -uSoleil)) : 1.0; c = mix(c, c * 0.35 + uAstreC[i].rgb * (0.12 + 0.75 * l), bord * smoothstep(-0.02, 0.22, d.y)); }
            float s = dot(d, -uSoleil); c += uSoleilC * 3.0 * smoothstep(0.99965, 0.99985, s); if (d.y < 0.0) c = mix(c, uBrume, smoothstep(0.0, -0.08, d.y) * 0.6); sortieC = vec4(sortie(c), 1.0);
        }
        """;
    /** L'ouverture d'une porte : sa profondeur, rien d'autre. */
    static final String TROU_V = "#version 150 core\nin vec3 aP; uniform mat4 uVP; void main() { gl_Position = uVP * vec4(aP, 1.0); }\n", TROU_F = "#version 150 core\nvoid main() {}\n";
    static final String GRAIN_V = """
        #version 150 core
        in vec4 aPT; in vec4 aK; uniform mat4 uVP; uniform vec3 uX, uY; uniform vec4 uPlan; out vec2 vU; out vec4 vC; out float vL;
        void main() { vec2 q = vec2(gl_VertexID == 0 || gl_VertexID == 2 ? -1.0 : 1.0, gl_VertexID < 2 ? -1.0 : 1.0); vec3 p = aPT.xyz + (uX * q.x + uY * q.y) * aPT.w; vU = q; vC = aK; vL = length(p); gl_ClipDistance[0] = dot(uPlan, vec4(p, 1.0)); gl_Position = uVP * vec4(p, 1.0); }
        """;
    static final String GRAIN_F = """
        #version 150 core
        in vec2 vU; in vec4 vC; in float vL; out vec4 sortieC; uniform bool uFeu; uniform vec2 uBrumeL;
        """ + CIEL + """
        void main() { float r = dot(vU, vU); if (r >= 1.0) discard; float a = vC.a * (1.0 - r) * (1.0 - r) * (1.0 - smoothstep(uBrumeL.x, uBrumeL.y, vL)); vec3 c = uFeu ? vC.rgb * 3.0 : vC.rgb * (uHorizon * 0.7 + uHaut * 0.5 + uSoleilC * 0.12); sortieC = vec4(sortie(c), a); }
        """;
    private Nuances() {}
}
