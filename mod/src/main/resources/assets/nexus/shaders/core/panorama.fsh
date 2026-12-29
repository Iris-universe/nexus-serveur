#version 150
uniform sampler2D Sampler0; // les tronçons déjà affichés en vrai (rouge), ou en vrai terrain lointain (bleu)
uniform sampler2D Sampler2; // la lumière du jeu
uniform vec2 Tronc;
uniform float FogStart;
uniform float FogEnd;
uniform vec4 FogColor;
in vec3 ou;
in vec3 bloc;
flat in vec4 teinte;
out vec4 fragColor;
float hasard(vec3 p) { p = fract(p * vec3(0.1031, 0.1030, 0.0973)); p += dot(p, p.yxz + 33.33); return fract((p.x + p.y) * p.z); }
void main() {
    int a = int(teinte.a * 255.0 + 0.5), f = a & 7;
    vec3 n = f == 0 ? vec3(0, 1, 0) : f == 1 ? vec3(-1, 0, 0) : f == 2 ? vec3(1, 0, 0) : f == 3 ? vec3(0, 0, -1) : vec3(0, 0, 1), b = bloc - n * 0.05;
    float plat = length(ou.xz);
    if (max(abs(ou.x), abs(ou.z)) < 1000.0) { vec4 m = texelFetch(Sampler0, ivec2(floor(b.xz / 16.0) + Tronc) & 127, 0); if (max(m.r, m.b) > 0.5) discard; }
    float loin = max(plat, abs(ou.y));
    // le grain des blocs : net au raccord, parti avant de scintiller
    float g = (hasard(floor(b)) - 0.5) * float(a & 248) / 255.0 * (1.0 - smoothstep(120.0, 420.0, loin));
    vec3 c = teinte.rgb * (1.0 + g * 0.7) * texelFetch(Sampler2, ivec2(0, 15), 0).rgb;
    fragColor = vec4(mix(c, FogColor.rgb, smoothstep(FogStart, FogEnd, loin)), 1.0);
}
