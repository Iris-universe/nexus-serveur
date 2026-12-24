// Le fond du ciel dans une direction : le même calcul pour le dôme, pour la brume des formes lointaines, et en Java pour le brouillard (Voute.fond).
uniform vec3 Haut;
uniform vec3 Horizon;
uniform vec3 Bas;
uniform vec4 Lueur;
uniform vec3 Soleil;

vec3 fond(vec3 d) {
    float e = d.y;
    vec3 c = e >= 0.0 ? mix(Horizon, Haut, 1.0 - pow(1.0 - min(e, 1.0), 2.4)) : mix(Horizon, Bas, smoothstep(0.12, 0.75, -e));
    float a = dot(d.xz, Soleil.xz) / max(1e-4, length(d.xz) * length(Soleil.xz));
    float g = Lueur.a * pow(max(a * 0.5 + 0.5, 0.0), 4.0) * exp(-max(e, 0.0) * 4.5);
    c = mix(c, Lueur.rgb, g);
    return c + Lueur.rgb * 0.22 * pow(max(dot(d, Soleil), 0.0), 60.0) * (1.0 - 0.6 * Lueur.a);
}
// Un grain invisible, pour que les dégradés sombres ne fassent pas de marches.
float grain(vec2 p) { return (fract(52.9829189 * fract(dot(p, vec2(0.06711056, 0.00583715)))) - 0.5) / 255.0; }
