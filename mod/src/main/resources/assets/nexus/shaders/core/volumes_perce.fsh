#version 150
uniform sampler2D Sampler0; // la planche des blocs
uniform float Dessus[14]; // les images posées par-dessus (le bord d'herbe)
uniform float FogStart;
uniform float FogEnd;
uniform vec4 FogColor;
in vec3 ou;
in vec3 bloc;
in vec2 dedans;
in vec3 couleur;
flat in vec3 teinte;
flat in int dessus;
flat in vec4 image;
flat in float face;
out vec4 fragColor;
vec4 lire(int d) {
    if ((d & 4) != 0) return vec4(teinte, 1.0);
    vec2 planche = vec2(textureSize(Sampler0, 0)), f = ((d & 8) != 0 ? clamp(dedans, 0.0, 0.9999) : fract(dedans)) * image.z;
    if ((d & 2) != 0) return textureLod(Sampler0, (image.xy + f) / planche, 0.0) * vec4(teinte, 1.0);
    vec2 k = image.zz / planche, x = dFdx(dedans) * k, y = dFdy(dedans) * k; // la répétition ne doit pas tromper le choix de la finesse
    vec4 c = textureGrad(Sampler0, (image.xy + f) / planche, x, y); if (dessus == 0) return c * vec4(teinte, 1.0);
    vec4 h = textureGrad(Sampler0, (vec2(Dessus[dessus * 2 - 2], Dessus[dessus * 2 - 1]) + f) / planche, x, y); return h.a < 0.5 ? c : vec4(h.rgb * teinte, 1.0);
}
uniform sampler2D Sampler1; // les tronçons déjà affichés en vrai
uniform vec2 Tronc;
uniform vec4 Quarts;
uniform vec2 Fin;
uniform float Eau;
uniform float Fondu;
void main() {
    float f = face, plat = length(ou.xz); vec3 n = f < 0.5 ? vec3(0, -1, 0) : f < 1.5 ? vec3(0, 1, 0) : f < 2.5 ? vec3(0, 0, -1) : f < 3.5 ? vec3(0, 0, 1) : f < 4.5 ? vec3(-1, 0, 0) : vec3(1, 0, 0), b = bloc - n * 0.05;
    if (max(abs(ou.x), abs(ou.z)) < 800.0) { vec4 m = texelFetch(Sampler1, ivec2(floor(b.xz / 16.0) + Tronc) & 127, 0); if ((Eau > 0.5 ? m.g : m.r) > 0.5) discard; }
    // D'une finesse à l'autre, avec le même grain. Les deux surfaces d'un point de l'image ne sont pas à la même distance : si l'une partait pendant que l'autre arrive, certains points n'auraient ni l'une ni
    // l'autre, et le ciel percerait. La grosse arrive donc toute sur la première moitié du passage, la fine part sur la seconde. L'eau, transparente, se verrait deux fois : elle garde l'échange direct.
    float grain = fract(52.9829189 * fract(dot(floor(gl_FragCoord.xy), vec2(0.06711056, 0.00583715)))), vite = Eau > 0.5 ? 1.0 : 2.0;
    float q = b.z < Fin.y ? (b.x < Fin.y ? Quarts.x : Quarts.y) : (b.x < Fin.y ? Quarts.z : Quarts.w);
    if (q > 0.0 && (plat - q) / (q * Fondu) * vite <= grain) discard;
    if ((plat - Fin.x) / (Fin.x * Fondu) * vite - (vite - 1.0) > grain) discard;
    int d = int(image.w + 0.5); vec4 c = lire(d);
    if ((d & 1) != 0 && c.a < ((d & 2) != 0 ? 0.1 : 0.5)) discard;
    float loin = max(plat, abs(ou.y));
    fragColor = vec4(mix(c.rgb * couleur, FogColor.rgb, smoothstep(FogStart, FogEnd, loin)), Eau > 0.5 ? c.a : 1.0);
}
