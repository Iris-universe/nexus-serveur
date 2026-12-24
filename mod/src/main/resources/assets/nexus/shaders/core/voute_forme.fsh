#version 150
#moj_import <nexus:voute.glsl>
in vec3 ou;
in vec4 teinte;
in vec3 normale;
flat in float allume;
uniform float Nuit;
uniform float Brume;
out vec4 fragColor;
void main() {
    float loin = length(ou);
    vec3 d = ou / loin, n = normalize(normale), f = fond(d);
    vec3 ciel = mix(Horizon, Haut, 0.5 + 0.5 * n.y);
    vec3 soleil = mix(vec3(1.0, 0.93, 0.82), Lueur.rgb * 1.25, Lueur.a) * (1.0 - Nuit) * max(dot(n, Soleil), 0.0);
    vec3 c = teinte.rgb * (ciel * 0.75 + soleil * 0.85 + vec3(0.17, 0.26, 0.34) * Nuit * (0.6 + 0.4 * n.y));
    float b = 1.0 - exp(-loin / Brume);
    b = max(b, 1.0 - smoothstep(0.0, 0.13, d.y));
    if (Brume < 0.0) { b = 0.0; c = teinte.rgb * (0.05 + 1.05 * max(dot(n, Soleil), 0.0)); } // pas d'air : ni brume, ni ciel qui éclaire
    c = mix(c, f, b);
    if (allume > 0.5) c = mix(c, teinte.rgb, (0.25 + 0.75 * Nuit) * (1.0 - 0.75 * b) * smoothstep(0.0, 0.10, d.y));
    fragColor = vec4(c + grain(gl_FragCoord.xy), 1.0);
}
