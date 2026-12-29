// Les seuls programmes que la carte graphique reçoit : les nôtres (décision de docs/SCENE.md). Même lumière que le mod Java (Nuances.java), sans les ombres.
cbuffer Image : register(b0) {
    float4 vp[4]; float4 plan; float4 haut, horizon, bas, brume; float4 soleil, soleilC; float4 brumeL; // brumeL : début, fin, nombre de lampes, -
    float4 lampeP[8], lampeC[8]; float4 inverse[4];
};
cbuffer Matiere : register(b1) { float4 couleur; float4 lueur; float4 mat; }; // mat : métal, rugueux, seuil, image ?
Texture2D sImage : register(t0); SamplerState sFin : register(s0);

float4 voir(float3 p) { float4 q = float4(p, 1); return float4(dot(vp[0], q), dot(vp[1], q), dot(vp[2], q), dot(vp[3], q)); }
float3 ciel(float3 d) { float h = d.y; float3 c = h > 0 ? lerp(horizon.rgb, haut.rgb, 1 - pow(1 - saturate(h), 3)) : lerp(horizon.rgb, bas.rgb, 1 - pow(1 - min(-h * 1.6, 1), 3)); float s = max(dot(d, -soleil.xyz), 0); return c + soleilC.rgb * (0.10 * pow(s, 6) + 0.16 * pow(s, 60)); }
float3 sortie(float3 c) { c = max(c, 0); c = c * (2.51 * c + 0.03) / (c * (2.43 * c + 0.59) + 0.14); return pow(saturate(c), 1 / 2.2); }

struct E { float3 p : P; float3 n : N; float2 uv : U; float4 c : C; float4 i0 : I0; float4 i1 : I1; float4 i2 : I2; float4 teinte : T; float4 glisse : G; };
struct S { float4 pos : SV_Position; float3 p : P; float3 n : N; float2 uv : U; float4 c : C; float coupe : SV_ClipDistance0; };
S forme_v(E e) { S s; float4 q = float4(e.p, 1); s.p = float3(dot(e.i0, q), dot(e.i1, q), dot(e.i2, q)); s.n = float3(dot(e.i0.xyz, e.n), dot(e.i1.xyz, e.n), dot(e.i2.xyz, e.n)); s.uv = e.uv + e.glisse.xy; s.c = float4(e.c.rgb * e.teinte.rgb, e.c.a); s.pos = voir(s.p); s.coupe = dot(plan, float4(s.p, 1)); return s; }
float3 lumiere(float3 base, float3 n, float3 v, float3 l, float3 c, float me, float ru, float3 f0) {
    float nl = dot(n, l); if (nl <= 0) return 0; float3 h = normalize(l + v); float nh = saturate(dot(n, h)), nv = max(dot(n, v), 0.05), a = ru * ru, a2 = a * a, d = nh * nh * (a2 - 1) + 1, k = (ru + 1) * (ru + 1) / 8;
    float3 f = f0 + (1 - f0) * pow(1 - saturate(dot(h, v)), 5); float3 s = f * (a2 / (3.1416 * d * d)) / (4 * (nl * (1 - k) + k) * (nv * (1 - k) + k)); return (base * (1 - me) * (1 - f) / 3.1416 + min(s, 8)) * c * nl;
}
float4 forme_f(S s, bool devant : SV_IsFrontFace) : SV_Target {
    float4 b = s.c * couleur; if (mat.w > 0) { float4 t = sImage.Sample(sFin, s.uv); b *= float4(pow(abs(t.rgb), 2.2), t.a); } if (b.a < mat.z) discard;
    float3 n = normalize(s.n), v = normalize(-s.p); if (!devant) n = -n; float me = mat.x, ru = max(mat.y, 0.05); float3 f0 = lerp(0.04, b.rgb, me);
    float3 c = lumiere(b.rgb, n, v, -soleil.xyz, soleilC.rgb, me, ru, f0);
    float3 am = lerp(lerp(bas.rgb, horizon.rgb, 0.55), haut.rgb * 1.35 + horizon.rgb * 0.18, n.y * 0.5 + 0.5); c += b.rgb * (1 - me) * am * 0.62; float3 r = reflect(-v, n); float3 re = lerp(ciel(r), am, ru * ru); float3 fr = f0 + (max(1 - ru, f0) - f0) * pow(1 - saturate(dot(n, v)), 5); c += re * fr * lerp(1, 0.45, ru);
    for (int i = 0; i < (int)brumeL.z; i++) { float3 l = lampeP[i].xyz - s.p; float d2 = dot(l, l), po = lampeP[i].w, q = d2 / (po * po); if (q >= 1) continue; c += lumiere(b.rgb, n, v, l / sqrt(d2), lampeC[i].rgb * ((1 - q) * (1 - q) / (d2 + 0.35)), me, ru, f0); }
    c += lueur.rgb * s.c.rgb; float loin = length(s.p), g = smoothstep(brumeL.x, brumeL.y, loin); float3 fond = lerp(brume.rgb, ciel(float3(-v.x, max(-v.y, 0), -v.z)), 0.65); c = lerp(c, fond, g * g * 0.3 + g * 0.7);
    return float4(sortie(c), lueur.w > 0 ? b.a : 1); // plein : rien du jeu ne passe au travers
}
struct F { float4 pos : SV_Position; float2 q : Q; };
F plein_v(uint i : SV_VertexID) { F f; f.q = float2(i == 1 ? 3 : -1, i == 2 ? 3 : -1); f.pos = float4(f.q, 0, 1); return f; }
float4 ciel_f(F f) : SV_Target { float3 d = normalize(inverse[0].xyz * f.q.x + inverse[1].xyz * f.q.y + inverse[2].xyz); float3 c = ciel(d); c += soleilC.rgb * 3 * smoothstep(0.99965, 0.99985, dot(d, -soleil.xyz)); if (d.y < 0) c = lerp(c, brume.rgb, smoothstep(0, -0.08, d.y) * 0.6); return float4(sortie(c), 1); }
// Une couleur unie : le trou de la porte, les murs qui le cachent, le voile du retour.
struct B { float4 pos : SV_Position; float4 c : C; };
B bloc_v(float3 p : P, float4 c : C) { B b; b.pos = voir(p); b.c = c; return b; }
float4 bloc_f(B b) : SV_Target { return b.c; }
// Minecraft vu par la porte : l'image de sa fenêtre, prise d'une caméra posée presque au même endroit que l'œil. Pour le peu qui les sépare (retard, mur contourné), on fait comme si le monde était un sol plat à la hauteur de la porte, et loin derrière un fond.
cbuffer Jeu : register(b2) { float4 jx, jy, jw, jg; }; // d'un point compté depuis l'œil vers l'image ; jg : hauteur du sol sous l'œil, distance du fond, une demi-case d'image
Texture2D sJeu : register(t0);
struct J { float4 pos : SV_Position; float3 p : P; };
J jeu_v(float3 p : P, float4 c : C) { J j; j.pos = voir(p); j.p = p; return j; }
float4 dejeu(float3 d) { d = normalize(d); float t = jg.y; if (d.y < -1e-4) t = min(t, jg.x / d.y); float4 p = float4(d * t, 1); float2 u = float2(dot(jx, p), -dot(jy, p)) / max(dot(jw, p), 1e-3) * 0.5 + 0.5; return float4(sJeu.SampleLevel(sFin, clamp(u, jg.zw, 1 - jg.zw), 0).rgb, 1); }
float4 jeu_f(J j) : SV_Target { return dejeu(j.p); }
float4 jeuplein_f(F f) : SV_Target { return dejeu(inverse[0].xyz * f.q.x + inverse[1].xyz * f.q.y + inverse[2].xyz); }
// L'image finie, posée dans celle du jeu.
Texture2D sTout : register(t0);
float4 poser_f(F f) : SV_Target { return sTout.Load(int3(f.pos.xy, 0)); }
