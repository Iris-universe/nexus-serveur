#version 150
// Ce que ressent le joueur (client/Regard). Chaque quantité va de 0 à 1 ; ce qui bouge est lent, et la luminosité d'un point ne change presque pas : rien ne peut clignoter.
uniform sampler2D Vue, Fond, Passe;
uniform mat4 Inverse;
uniform vec3 Oeil, Son, Couleur;
uniform vec2 Taille;
uniform float Temps, Profond, Traine;
uniform vec4 A; // teinte, saturation, chaleur, arc
uniform vec4 B; // vague, souffle, double, flou
uniform vec4 C; // halo, ciel, plantes, voile
out vec4 sortie;

float clair(vec3 c) { return dot(c, vec3(0.299, 0.587, 0.114)); }
// tourner les couleurs sans toucher à la lumière
vec3 tourner(vec3 c, float a) {
    float y = clair(c), i = dot(c, vec3(0.596, -0.274, -0.322)), q = dot(c, vec3(0.211, -0.523, 0.312)), s = sin(a), o = cos(a); vec2 r = vec2(i * o - q * s, i * s + q * o);
    return vec3(y + 0.956 * r.x + 0.621 * r.y, y - 0.272 * r.x - 0.647 * r.y, y - 1.106 * r.x + 1.703 * r.y);
}
vec3 vue(vec2 u) { return texture(Vue, clamp(u, vec2(0.002), vec2(0.998))).rgb; }
float vert(vec3 c) { return smoothstep(0.015, 0.10, c.g - max(c.r * 0.96, c.b)); }

void main() {
    vec2 u = gl_FragCoord.xy / Taille; float forme = Taille.x / Taille.y, z = Profond > 0.5 ? texture(Fond, u).r : 0.5;
    vec4 p = Inverse * vec4(vec3(u, z) * 2.0 - 1.0, 1.0); vec3 v = p.xyz / p.w; float loin = Profond > 0.5 ? length(v) : 12.0; vec3 dir = normalize(v), w = v + Oeil; bool ciel = Profond > 0.5 && z >= 0.99999;
    vec2 centre = (u - 0.5) * vec2(forme, 1.0), bord = smoothstep(vec2(0.0), vec2(0.06), u) * smoothstep(vec2(0.0), vec2(0.06), 1.0 - u); float tenir = bord.x * bord.y;

    // les surfaces respirent : ancré dans le monde, donc le mur gonfle, pas l'écran
    vec2 d = vec2(0.0);
    if (B.y > 0.0 && !ciel) { float a = sin(w.x * 1.1 + Temps * 0.55) + sin(w.y * 1.3 - Temps * 0.43) + sin(w.z * 1.2 + Temps * 0.37), b = sin(w.x * 0.7 - Temps * 0.31 + w.y) + sin(w.z * 0.9 + Temps * 0.49 - w.y); d += B.y * vec2(a, b) * 0.0045 * clamp(9.0 / max(loin, 1.0), 0.25, 1.4); }
    d += B.x * 0.011 * vec2(sin(u.y * 8.0 + Temps * 0.8), cos(u.x * 7.0 * forme + Temps * 0.65));
    vec3 c = vue(u);
    // les plantes suivent les graves : elles se balancent
    float herbe = ciel ? 0.0 : vert(c) * C.z; if (herbe > 0.0) d += herbe * vec2(sin(w.x + w.z + Temps * 1.1), 0.35 * cos(w.x * 1.7 - Temps * 0.9)) * (0.0015 + 0.0055 * Son.x) * clamp(8.0 / max(loin, 1.0), 0.2, 1.2);
    vec2 q = u + d * tenir; c = vue(q);

    if (A.w > 0.0) { vec2 e = (u - 0.5) * A.w * 0.022; c = vec3(vue(q + e).r, c.g, vue(q - e).b); }
    if (B.w > 0.0 || C.x > 0.0) {
        vec3 f = vec3(0.0); float r = 2.0 + 7.0 * max(B.w, C.x * 0.8); for (int i = 0; i < 8; i++) { float a = 0.7854 * float(i) + 0.3; f += vue(q + vec2(cos(a), sin(a)) * r * (i % 2 == 0 ? 1.0 : 0.55) / Taille); } f /= 8.0;
        c = mix(c, f, B.w * 0.75); c += C.x * 0.30 * f * f * (1.0 - c);
    }
    if (B.z > 0.0) { float a = Temps * 0.23; c = mix(c, vue(q + vec2(cos(a), 0.4 * sin(a * 1.3)) * 0.028 * B.z), 0.42 * min(1.0, B.z * 1.5)); }

    // le ciel : des nappes de couleur et un dessin en étoile, qui s'ouvrent avec la musique
    if (ciel && C.y > 0.0) {
        float h = clamp(dir.y * 1.6 + 0.15, 0.0, 1.0), a = atan(dir.z, dir.x), r = acos(clamp(dir.y, -1.0, 1.0)), n = sin(dir.x * 3.0 + Temps * 0.17 + 1.5 * sin(dir.z * 2.5 - Temps * 0.11)) + sin(dir.z * 4.0 + dir.y * 3.0 - Temps * 0.13);
        float m = sin(a * 8.0 + Temps * 0.12 + 1.2 * sin(r * 6.0 - Temps * 0.3)) * sin(r * 14.0 - Temps * 0.35 + 2.0 * Son.y), l = clair(c); vec3 teinte = 0.5 + 0.5 * cos(6.2832 * (vec3(0.0, 0.33, 0.67) + 0.16 * n + 0.10 * m + Temps * 0.012));
        teinte *= max(l, 0.10) / max(clair(teinte), 0.05); c = mix(c, min(teinte, 1.0), C.y * h * (0.30 + 0.22 * Son.y)); c += C.y * h * (0.03 + 0.05 * Son.x) * m;
    }
    if (herbe > 0.0) c = mix(c, tourner(c, 1.6 * sin(w.x * 0.35 + w.z * 0.3 - Temps * 0.6) * (0.4 + 0.6 * Son.x)), herbe * 0.8);
    if (A.x > 0.0) c = tourner(c, A.x * 2.6 * (0.55 * sin(Temps * 0.19) + 0.45 * sin(loin * 0.13 - Temps * 0.33 + 2.0 * sin(w.x * 0.05 + w.z * 0.06))));
    c = max(mix(vec3(clair(c)), c, A.y), 0.0);
    if (A.z > 0.0) { float l = clair(c); c *= mix(vec3(1.0), vec3(1.10, 1.0, 0.80), A.z); c *= l / max(clair(c), 0.001); c = mix(c, c * c * (3.0 - 2.0 * c), A.z * 0.18); }
    if (C.w > 0.0) { float t = C.w * (0.35 + 0.65 * smoothstep(0.15, 0.85, length(centre))); c = mix(c, Couleur * (0.35 + 0.65 * clair(c)), t * 0.7); }
    c = clamp(c, 0.0, 1.0); if (Traine > 0.0) { vec3 a = texture(Passe, u).rgb; c = mix(c, a, Traine); }
    sortie = vec4(c, 1.0);
}
