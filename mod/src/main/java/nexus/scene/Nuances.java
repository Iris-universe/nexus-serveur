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
    /** La lumière d'une salle, moins vive au loin ; et un ciel peint tout autour. */
    static final String SALLE = """
        uniform float uIci; uniform vec4 uBulle; uniform sampler2D sDeux; uniform bool uNuages; uniform float uHeure; uniform vec4 uVoilage;
        vec3 voiler(vec3 c, float d) { if (uIci > 0.0) return c * uIci; float k = d * uVoilage.w; return mix(uVoilage.rgb, c, exp(-k * k)); }
        vec3 nuages(sampler2D s, vec3 d) { vec2 q = vec2(d.x, -d.z) * (2.95 / length(vec3(d.x, d.y * 3.0, d.z))); vec4 a = texture(s, q + uHeure * 0.0625), b = texture(sDeux, q + uHeure * 0.125); return mix(uVoilage.rgb, mix(a.rgb, b.rgb, b.a), uVoilage.w > 0.0 ? 0.5 : 1.0); }
        uniform vec3 uPenombre; uniform float uClair; uniform vec4 uPano; uniform vec3 uPanoH, uPanoB; uniform bool uPeint;
        float eclaire(float l, float d) { if (uIci > 0.0) return l * uIci; l = min(l + uClair, 1.0); if (uPenombre.x == 0.0) return l; return clamp(1.0 - uPenombre.x * (1.0 - l) + uPenombre.y / (1.0 + uPenombre.z * d), 0.04, 1.0); }
        float grain(vec3 p) { p = fract(floor(p * 5.0) * vec3(0.1031, 0.1030, 0.0973)); p += dot(p, p.yzx + 33.33); return fract((p.x + p.y) * p.z); }
        bool loinDe(vec4 b, vec3 p) { return length(p - b.xyz) > b.w * (0.72 + 0.28 * grain(p - b.xyz + 64.0)); }
        vec3 peint(sampler2D s, vec3 d) { if (uNuages) return nuages(s, d); float h = atan(d.y, length(d.xz)), v = uPano.y - h / uPano.z; vec3 c = textureLod(s, vec2(atan(d.x, -d.z) / 6.2831853 * uPano.x, clamp(v, 0.004, 0.996)), 0.0).rgb; c = mix(c, uPanoH, smoothstep(0.12, -0.25, v)); return mix(c, uPanoB, smoothstep(0.98, 1.2, v)); }
        """;
    static final String FORME_V = """
        #version 150 core
        in vec3 aP; in vec4 aN; in vec4 aC; in vec2 aU; in vec4 aJ; in vec4 aW; in vec4 i0, i1, i2, i3;
        uniform mat4 uVP; uniform vec3 uOeil; uniform vec4 uPlan; uniform bool uSquelette; uniform vec4 uOs[192]; uniform vec2 uGlisse; uniform bool uCases; uniform samplerBuffer sCases; uniform float uVparM; uniform bool uCuit; out vec4 vLa; out vec3 vLu;
        out vec3 vP, vN; out vec4 vC; out vec2 vU; out float vL;
        void main() {
            vec4 p = vec4(aP, 1.0); vec3 n = aN.xyz; vL = 1.0; vLa = vec4(0.0); vLu = aC.xyz; float cache = 0.0, dv = 0.0;
            if (uCases) { ivec4 k = ivec4(int(aJ.x + 0.5) + 256 * int(aJ.y + 0.5), int(aJ.z + 0.5) + 256 * int(aJ.w + 0.5), int(aW.x * 255.0 + 0.5) + 256 * int(aW.y * 255.0 + 0.5), int(aW.z * 255.0 + 0.5) + 256 * int(aW.w * 255.0 + 0.5)); float m = texelFetch(sCases, k.x).r; p.y += m; dv = (texelFetch(sCases, k.y).r - m) * uVparM; if (k.z > 0) vL = texelFetch(sCases, k.z).r; if (k.w > 0 && texelFetch(sCases, k.w).r < 0.5) cache = 1.0; }
            if (uCuit) { ivec4 k = ivec4(int(aJ.x + 0.5) + 256 * int(aJ.y + 0.5), int(aJ.z + 0.5) + 256 * int(aJ.w + 0.5), int(aW.x * 255.0 + 0.5) + 256 * int(aW.y * 255.0 + 0.5), int(aW.z * 255.0 + 0.5) + 256 * int(aW.w * 255.0 + 0.5)); for (int j = 0; j < 4; j++) if (k[j] > 0) vLa[j] = texelFetch(sCases, k[j]).r; }
            if (uSquelette) { vec3 q = vec3(0.0), m = vec3(0.0); for (int k = 0; k < 4; k++) { float w = aW[k]; if (w <= 0.0) continue; int b = int(aJ[k] + 0.5) * 3; q += w * vec3(dot(uOs[b], p), dot(uOs[b + 1], p), dot(uOs[b + 2], p)); m += w * vec3(dot(uOs[b].xyz, n), dot(uOs[b + 1].xyz, n), dot(uOs[b + 2].xyz, n)); } p = vec4(q, 1.0); n = m; }
            vP = vec3(dot(i0, p), dot(i1, p), dot(i2, p)) - uOeil; vN = vec3(dot(i0.xyz, n), dot(i1.xyz, n), dot(i2.xyz, n)); vC = uCuit ? vec4(i3.rgb, 1.0) : vec4(aC.rgb * i3.rgb, aC.a); vU = aU + uGlisse * i3.w + vec2(0.0, dv); gl_ClipDistance[0] = dot(uPlan, vec4(vP, 1.0)); gl_Position = cache > 0.5 ? vec4(2.0, 2.0, 2.0, 1.0) : uVP * vec4(vP, 1.0);
        }
        """;
    static final String FORME_F = """
        #version 150 core
        in vec3 vP, vN; in vec4 vC; in vec2 vU; in float vL; in vec4 vLa; in vec3 vLu; out vec4 sortieC; uniform bool uNu, uFenetre, uDouble, uCuit, uOnde, uEclats;
        uniform vec4 uCouleur; uniform vec2 uMat; uniform vec3 uLueur; uniform bool uImage; uniform float uSeuil; uniform sampler2D sImage; uniform sampler2DShadow sOmbre; uniform int uOmbre; uniform mat4 uSoleilM; uniform float uTexel, uOmbreLoin;
        uniform int uPoints; uniform vec4 uPointP[24]; uniform vec3 uPointC[24]; uniform vec2 uBrumeL;
        """ + CIEL + SALLE + """
        float ombre(vec3 n) {
            if (uOmbre == 0) return 1.0; vec4 q = uSoleilM * vec4(vP + n * 0.05, 1.0); vec3 s = q.xyz * 0.5 + 0.5; if (any(lessThan(s, vec3(0.0))) || any(greaterThan(s, vec3(1.0)))) return 1.0; float r = 0.0; s.z -= 0.0012;
            for (int x = -uOmbre; x <= uOmbre; x++) for (int y = -uOmbre; y <= uOmbre; y++) r += texture(sOmbre, vec3(s.xy + vec2(x, y) * uTexel, s.z)); float k = float(2 * uOmbre + 1); r /= k * k; return mix(r, 1.0, smoothstep(uOmbreLoin * 0.8, uOmbreLoin, length(vP)));
        }
        vec3 lumiere(vec3 base, vec3 n, vec3 v, vec3 l, vec3 c, float me, float ru, vec3 f0) {
            float nl = dot(n, l); if (nl <= 0.0) return vec3(0.0); vec3 h = normalize(l + v); float nh = max(dot(n, h), 0.0), nv = max(dot(n, v), 0.05), a = ru * ru, a2 = a * a, d = nh * nh * (a2 - 1.0) + 1.0; float k = (ru + 1.0) * (ru + 1.0) / 8.0;
            vec3 f = f0 + (1.0 - f0) * pow(1.0 - max(dot(h, v), 0.0), 5.0); vec3 s = f * (a2 / (3.1416 * d * d)) / (4.0 * (nl * (1.0 - k) + k) * (nv * (1.0 - k) + k)); return (base * (1.0 - me) * (1.0 - f) / 3.1416 + min(s, vec3(8.0))) * c * nl;
        }
        void main() {
            if (uBulle.w > 0.0 && loinDe(uBulle, vP)) discard;
            // une face ne se voit que du côté où elle regarde : un mur qu'un plafond a retourné n'existe plus
            if (uNu) { if (!uDouble && dot(vN, vP) > 0.0) discard; if (uFenetre) { sortieC = vec4(uPeint ? peint(sImage, vP) : sortie(ciel(normalize(vP))), 1.0); return; } vec2 uv = uOnde ? vU + 0.125 * sin(vU.yx * 8.0 + uHeure) : vU; vec4 t = uImage ? texture(sImage, uv) : vec4(1.0); if (t.a * uCouleur.a < uSeuil) discard;
                if (uCuit) {
                    vec3 l = vec3(uClair); for (int k = 0; k < 4; k++) if (vLa[k] > 0.0) l += vLa[k] * texture(sDeux, vLu.xy + vec2(float(k) * vLu.z, 0.0)).rgb; vec3 n = normalize(vN); for (int i = 0; i < uPoints; i++) { vec3 e = uPointP[i].xyz - vP; float d = length(e), q = 1.0 - d / uPointP[i].w; if (q > 0.0) l += uPointC[i] * q * (0.35 + 0.65 * max(dot(n, e / max(d, 0.01)), 0.0)); }
                    if (uEclats && t.a < 0.99) l = max(l, vec3(0.5 * clamp((1.0 - t.a) * 4.6, 0.0, 1.0))); sortieC = vec4(voiler(t.rgb * vC.rgb * min(l * 2.0, 2.5), length(vP)), uCouleur.a); return; }
                if (uVoilage.w > 0.0) { sortieC = vec4(voiler(t.rgb * vC.rgb * uCouleur.rgb * eclaire(vL, length(vP)), length(vP)), uCouleur.a); return; } sortieC = vec4(t.rgb * vC.rgb * uCouleur.rgb * eclaire(vL, length(vP)), uCouleur.a); return; }
            vec4 b = vC * uCouleur; if (uImage) { vec4 t = texture(sImage, vU); b *= vec4(pow(t.rgb, vec3(2.2)), t.a); } if (b.a < uSeuil) discard;
            vec3 n = normalize(vN), v = normalize(-vP); if (!gl_FrontFacing) n = -n; float me = uMat.x, ru = uMat.y; vec3 f0 = mix(vec3(0.04), b.rgb, me);
            vec3 c = lumiere(b.rgb, n, v, -uSoleil, uSoleilC * ombre(n), me, ru, f0);
            vec3 am = mix(mix(uBas, uHorizon, 0.55), uHaut * 1.35 + uHorizon * 0.18, n.y * 0.5 + 0.5); c += b.rgb * (1.0 - me) * am * 0.62; vec3 r = reflect(-v, n); vec3 re = mix(ciel(r), am, ru * ru); vec3 fr = f0 + (max(vec3(1.0 - ru), f0) - f0) * pow(1.0 - max(dot(n, v), 0.0), 5.0); c += re * fr * mix(1.0, 0.45, ru);
            for (int i = 0; i < uPoints; i++) { vec3 l = uPointP[i].xyz - vP; float d2 = dot(l, l), po = uPointP[i].w, q = d2 / (po * po); if (q >= 1.0) continue; float at = (1.0 - q) * (1.0 - q) / (d2 + 0.35); c += lumiere(b.rgb, n, v, l / sqrt(d2), uPointC[i] * at, me, ru, f0); }
            c += uLueur * vC.rgb; float loin = length(vP), g = smoothstep(uBrumeL.x, uBrumeL.y, loin); vec3 fond = mix(uBrume, ciel(vec3(-v.x, max(-v.y, 0.0), -v.z)), 0.65); c = mix(c, fond, g * g * 0.3 + g * 0.7);
            if (uIci > 0.0) { sortieC = vec4(sortie(c) * uIci, b.a); return; } sortieC = vec4(sortie(c), b.a);
        }
        """;
    /** Un corps à poses : chaque point à sa place entre deux poses, sous la lumière de l'endroit et les éclairs. */
    static final String CORPS_V = """
        #version 150 core
        in vec2 aU; in vec4 i0, i1, i2; uniform mat4 uVP; uniform vec3 uOeil, uMin, uTaille; uniform vec4 uPlan; uniform usamplerBuffer sPoses; uniform ivec3 uPose; uniform float uK; out vec3 vP, vN; out vec2 vU;
        vec3 normale(uint w) { vec2 q = vec2(float(w & 255u), float(w >> 8)) / 127.5 - 1.0; vec3 n = vec3(q.x, 1.0 - abs(q.x) - abs(q.y), q.y); if (n.y < 0.0) n.xz = (1.0 - abs(n.zx)) * vec2(n.x < 0.0 ? -1.0 : 1.0, n.z < 0.0 ? -1.0 : 1.0); return normalize(n); }
        void main() { uvec4 a = texelFetch(sPoses, uPose.x * uPose.z + gl_VertexID), b = texelFetch(sPoses, uPose.y * uPose.z + gl_VertexID); vec4 p = vec4(uMin + uTaille * mix(vec3(a.xyz), vec3(b.xyz), uK) / 65535.0, 1.0); vec3 n = mix(normale(a.w), normale(b.w), uK); vP = vec3(dot(i0, p), dot(i1, p), dot(i2, p)) - uOeil; vN = vec3(dot(i0.xyz, n), dot(i1.xyz, n), dot(i2.xyz, n)); vU = aU; gl_ClipDistance[0] = dot(uPlan, vec4(vP, 1.0)); gl_Position = uVP * vec4(vP, 1.0); }
        """;
    static final String CORPS_F = """
        #version 150 core
        in vec3 vP, vN; in vec2 vU; out vec4 sortieC; uniform sampler2D sImage; uniform vec3 uLum; uniform float uFondu; uniform int uPoints; uniform vec4 uPointP[24]; uniform vec3 uPointC[24];
        """ + SALLE + """
        void main() { vec4 t = texture(sImage, vU); vec3 n = normalize(vN), l = uLum * (0.72 + 0.5 * max(dot(n, vec3(0.42, 0.8, 0.42)), 0.0)) + uClair; if (uLum.x > 0.99 && uLum.y > 0.99 && uLum.z > 0.99) l = vec3(0.6); for (int i = 0; i < uPoints; i++) { vec3 e = uPointP[i].xyz - vP; float d = length(e), q = 1.0 - d / uPointP[i].w; if (q > 0.0) l += uPointC[i] * q * (0.5 + 0.5 * max(dot(n, e / max(d, 0.01)), 0.0)); }
            if (t.a < 0.99) l = max(l, vec3(0.5 * clamp((1.0 - t.a) * 4.6, 0.0, 1.0))); sortieC = vec4(voiler(t.rgb * min(l * 2.0, 2.5), length(vP)), uFondu); }
        """;
    static final String OMBRE_F = """
        #version 150 core
        in vec3 vP, vN; in vec4 vC; in vec2 vU; in float vL; void main() {}
        """;
    /** Un triangle qui couvre l'écran ; uFond : à quelle profondeur. */
    static final String PLEIN_V = """
        #version 150 core
        uniform mat4 uInverse; out vec3 vD; void main() { vec2 p = vec2(gl_VertexID == 1 ? 3.0 : -1.0, gl_VertexID == 2 ? 3.0 : -1.0); vec4 a = uInverse * vec4(p, 1.0, 1.0), b = uInverse * vec4(p, -1.0, 1.0); vD = a.xyz / a.w - b.xyz / b.w; gl_Position = vec4(p, 1.0, 1.0); }
        """;
    static final String CIEL_F = """
        #version 150 core
        in vec3 vD; out vec4 sortieC; uniform sampler2D sImage;
        """ + CIEL + SALLE + """
        void main() {
            if (uPeint) { sortieC = vec4(peint(sImage, vD), 1.0); return; }
            vec3 d = normalize(vD), c = ciel(d);
            for (int i = 0; i < uAstres; i++) { vec3 a = uAstre[i].xyz; float r = uAstre[i].w, k = dot(d, a); if (k <= 0.0) continue; vec3 e = d / k - a; float q = length(e) / r; if (q >= 1.02) continue; float bord = smoothstep(1.02, 0.98, q); vec3 n = normalize(e / r - a * sqrt(max(0.0, 1.0 - min(q, 1.0) * min(q, 1.0)))); float l = uAstreC[i].w > 0.5 ? smoothstep(-0.15, 0.6, dot(n, -uSoleil)) : 1.0; c = mix(c, c * 0.35 + uAstreC[i].rgb * (0.12 + 0.75 * l), bord * smoothstep(-0.02, 0.22, d.y)); }
            float s = dot(d, -uSoleil); c += uSoleilC * 3.0 * smoothstep(0.99965, 0.99985, s); if (d.y < 0.0) c = mix(c, uBrume, smoothstep(0.0, -0.08, d.y) * 0.6); sortieC = vec4(sortie(c), 1.0);
        }
        """;
    /** Une image venue d'ailleurs (une page web), remise dans la direction où elle a été prise. uDe : du monde vers la caméra qui l'a faite ; uCoin : le bas de l'image, à ne pas montrer. */
    static final String PAGE_F = """
        #version 150 core
        in vec3 vD; out vec4 sortieC; uniform sampler2D sImage; uniform mat3 uDe; uniform vec2 uTan; uniform float uCoin;
        void main() { vec3 d = uDe * vD; if (d.z >= 0.0) { sortieC = vec4(0.0, 0.0, 0.0, 1.0); return; } vec2 q = d.xy / -d.z / uTan * 0.5 + 0.5; vec2 h = max(-q, q - 1.0); float dehors = max(0.0, max(h.x, h.y)); q = 1.0 - abs(1.0 - abs(q)); sortieC = vec4(texture(sImage, vec2(clamp(q.x, 0.001, 0.999), min(1.0 - clamp(q.y, 0.001, 1.0), 1.0 - uCoin))).rgb * exp(-14.0 * dehors), 1.0); }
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
    /** Une image dressée, toujours tournée vers l'œil, droite. d : place et lumière ; r : son morceau de page ; q : gauche, bas, droite, haut, en mètres ; f : 1 = presque invisible. */
    static final String DRESSE_V = """
        #version 150 core
        in vec4 aD, aR, aQ; in float aF; uniform mat4 uVP; uniform vec3 uX; uniform vec4 uPlan; out vec2 vU; out vec3 vP; flat out float vL, vF;
        void main() { vec2 c = vec2(gl_VertexID & 1, gl_VertexID >> 1); vP = aD.xyz + uX * mix(aQ.x, aQ.z, c.x) + vec3(0.0, mix(aQ.y, aQ.w, c.y), 0.0); vU = vec2(mix(aR.x, aR.z, c.x), mix(aR.w, aR.y, c.y)); vL = aD.w; vF = aF; gl_ClipDistance[0] = dot(uPlan, vec4(vP, 1.0)); gl_Position = uVP * vec4(vP, 1.0); }
        """;
    static final String DRESSE_F = """
        #version 150 core
        in vec2 vU; in vec3 vP; flat in float vL, vF; out vec4 sortieC; uniform sampler2D sImage;
        """ + SALLE + """
        void main() { vec4 t = texture(sImage, vU); if (t.a < 0.5) discard; if (vF > 0.5) { if (mod(floor(gl_FragCoord.x * 0.5) + floor(gl_FragCoord.y * 0.5), 2.0) < 0.5) discard; t.rgb *= 0.25; } sortieC = vec4(t.rgb * eclaire(vL, length(vP)), 1.0); }
        """;
    /** Une image posée sur l'écran, ou une couleur unie (uImage faux). */
    static final String CALQUE_V = "#version 150 core\nuniform vec4 uOu, uDe; out vec2 vU; void main() { vec2 c = vec2(gl_VertexID & 1, gl_VertexID >> 1); vU = mix(uDe.xy, uDe.zw, c); gl_Position = vec4(mix(uOu.xy, uOu.zw, c), 0.0, 1.0); }\n", CALQUE_F = "#version 150 core\nin vec2 vU; uniform sampler2D sImage; uniform vec4 uTeinte; uniform bool uImage; out vec4 sortieC; void main() { vec4 t = uImage ? texture(sImage, vU) : vec4(1.0); if (uImage && t.a < 0.5) discard; sortieC = vec4(t.rgb * uTeinte.rgb, uTeinte.a); }\n";
    private Nuances() {}
    /** Un dessin venu d'ailleurs que d'une scène (Copie) : ses sommets, son image, sa teinte, éclairés comme le jeu éclaire ses créatures. */
    static final String COPIE_V = """
        #version 150 core
        in vec3 aP; in vec3 aN; in vec2 aU; in vec4 aC; uniform mat4 uVP; uniform vec3 uDe; uniform vec2 uTour; out vec2 vU; out vec4 vC; out vec3 vP, vN;
        vec3 tourner(vec3 v) { return vec3(v.x * uTour.x - v.z * uTour.y, v.y, v.x * uTour.y + v.z * uTour.x); }
        void main() { vP = tourner(aP) + uDe; vN = tourner(aN); vU = aU; vC = aC; gl_Position = uVP * vec4(vP, 1.0); }
        """;
    static final String COPIE_F = """
        #version 150 core
        in vec2 vU; in vec4 vC; in vec3 vP, vN; out vec4 sortieC; uniform sampler2D sImage; uniform bool uVivant; uniform float uSeuil;
        """ + SALLE + """
        void main() {
            if (uBulle.w > 0.0 && loinDe(uBulle, vP)) discard; vec4 t = texture(sImage, vU) * vC; if (t.a < uSeuil) discard; float l = 1.0;
            if (uVivant) { vec3 n = normalize(vN); l = min(1.0, 0.4 + 0.6 * (max(dot(n, vec3(0.1617, 0.8085, -0.5659)), 0.0) + max(dot(n, vec3(-0.1617, 0.8085, 0.5659)), 0.0))); }
            sortieC = vec4(t.rgb * l * uIci * t.a, t.a);
        }
        """;
    /** Une tache douce sous ce qui se tient là : sans elle, une apparition flotte. */
    static final String TACHE_V = """
        #version 150 core
        uniform mat4 uVP; uniform vec4 uOu; out vec2 vU;
        void main() { vU = vec2(gl_VertexID & 1, gl_VertexID >> 1) * 2.0 - 1.0; gl_Position = uVP * vec4(uOu.xyz + vec3(vU.x, 0.0, vU.y) * uOu.w, 1.0); }
        """;
    static final String TACHE_F = """
        #version 150 core
        in vec2 vU; out vec4 sortieC; void main() { float d = 1.0 - dot(vU, vU); if (d <= 0.0) discard; sortieC = vec4(0.0, 0.0, 0.0, 0.55 * d); }
        """;
    /** L'apparition entière, posée d'un coup sur l'image du jeu à sa vraie profondeur : l'air ondule un peu autour, ses couleurs se décalent, jamais sa lumière ne saute. */
    static final String COUCHE_F = """
        #version 150 core
        in vec2 vU; out vec4 sortieC; uniform sampler2D sImage, sOmbre; uniform float uForce, uHeure, uVague, uCouleurs; uniform vec2 uPoint; uniform vec4 uBrume; uniform mat4 uInverse;
        void main() {
            vec2 o = uVague * vec2(sin(vU.y * 23.0 + uHeure * 0.9) + 0.5 * sin(vU.y * 57.0 - uHeure * 1.3), 0.6 * sin(vU.x * 19.0 + uHeure * 0.7)) * uPoint * 2.5, u = vU + o; vec2 e = vec2(uPoint.x * (1.0 + 1.5 * uVague), 0.0);
            vec4 c = texture(sImage, u), g = texture(sImage, u - e), d = texture(sImage, u + e); vec4 k = vec4(mix(c.r, g.r, 0.6), c.g, mix(c.b, d.b, 0.6), (c.a * 2.0 + g.a + d.a) * 0.25);
            float p = min(texture(sOmbre, u).r, min(texture(sOmbre, u - e).r, texture(sOmbre, u + e).r)); if (k.a < 0.004) discard; k.rgb = mix(vec3(dot(k.rgb, vec3(0.299, 0.587, 0.114))), k.rgb, uCouleurs);
            if (uBrume.w > 0.0) { vec4 q = uInverse * vec4(vec3(vU, p) * 2.0 - 1.0, 1.0); k.rgb = mix(k.rgb, uBrume.rgb * k.a, smoothstep(0.18, 1.0, length(q.xyz / q.w) * uBrume.w)); } gl_FragDepth = p; sortieC = k * uForce;
        }
        """;
}
