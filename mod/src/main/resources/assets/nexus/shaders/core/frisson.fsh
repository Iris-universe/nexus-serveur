#version 150
// La brume qui se referme autour d'un seul joueur (client/Frissons). Elle prend tout, ciel compris ; elle coule, ancrée dans le monde.
uniform sampler2D Fond;
uniform mat4 Inverse;
uniform vec3 Oeil;
uniform vec2 Taille;
uniform float Temps;
uniform vec4 Brume; // couleur, un sur la distance où l'on ne voit plus rien
out vec4 sortie;
float h(vec3 p) { p = fract(p * 0.3183099 + 0.1); p *= 17.0; return fract(p.x * p.y * p.z * (p.x + p.y + p.z)); }
float bruit(vec3 x) { vec3 i = floor(x), f = fract(x); f = f * f * (3.0 - 2.0 * f); return mix(mix(mix(h(i), h(i + vec3(1, 0, 0)), f.x), mix(h(i + vec3(0, 1, 0)), h(i + vec3(1, 1, 0)), f.x), f.y), mix(mix(h(i + vec3(0, 0, 1)), h(i + vec3(1, 0, 1)), f.x), mix(h(i + vec3(0, 1, 1)), h(i + vec3(1, 1, 1)), f.x), f.y), f.z); }
void main() {
    vec2 u = gl_FragCoord.xy / Taille; float z = texture(Fond, u).r; vec4 p = Inverse * vec4(vec3(u, z) * 2.0 - 1.0, 1.0); vec3 v = p.xyz / p.w; float loin = z >= 0.99999 ? 1e4 : length(v); vec3 dir = normalize(v);
    // un voile à mi-distance : on voit la brume elle-même passer
    vec3 w = Oeil + dir * min(loin, 0.55 / Brume.w); float n = 0.65 * bruit(w * 0.22 + vec3(Temps * 0.11, -Temps * 0.02, Temps * 0.07)) + 0.35 * bruit(w * 0.6 - vec3(Temps * 0.13, 0.0, Temps * 0.05));
    float f = smoothstep(0.18, 1.0, loin * Brume.w * (0.72 + 0.56 * n)); f = max(f * smoothstep(0.0, 0.012, Brume.w) , loin > 9e3 ? smoothstep(0.0, 0.02, Brume.w) : 0.0);
    float bande = fract(52.9829189 * fract(dot(gl_FragCoord.xy, vec2(0.06711056, 0.00583715)))) - 0.5; // pas de marches dans un dégradé sombre
    sortie = vec4(Brume.rgb * (0.80 + 0.40 * n) * (1.0 - 0.12 * dir.y) + bande / 255.0, f);
}
