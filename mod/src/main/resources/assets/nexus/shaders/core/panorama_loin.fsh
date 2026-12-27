#version 150
uniform sampler2D Sampler2; // la lumière du jeu
uniform float FogStart;
uniform float FogEnd;
uniform vec4 FogColor;
in vec3 ou;
in vec3 bloc;
flat in vec4 teinte;
out vec4 fragColor;
float hasard(vec3 p) { p = fract(p * vec3(0.1031, 0.1030, 0.0973)); p += dot(p, p.yxz + 33.33); return fract((p.x + p.y) * p.z); }
void main() {
    float loin = max(length(ou.xz), abs(ou.y));
    int a = int(teinte.a * 255.0 + 0.5), f = a & 7; float g = 0.0;
    // le grain des blocs, parti avant de scintiller
    if (loin < 420.0) { vec3 n = f == 0 ? vec3(0, 1, 0) : f == 1 ? vec3(-1, 0, 0) : f == 2 ? vec3(1, 0, 0) : f == 3 ? vec3(0, 0, -1) : vec3(0, 0, 1); g = (hasard(floor(bloc - n * 0.05)) - 0.5) * float(a & 248) / 255.0 * (1.0 - smoothstep(120.0, 420.0, loin)); }
    vec3 c = teinte.rgb * (1.0 + g * 0.7) * texelFetch(Sampler2, ivec2(0, 15), 0).rgb;
    fragColor = vec4(mix(c, FogColor.rgb, smoothstep(FogStart, FogEnd, loin)), 1.0);
}
