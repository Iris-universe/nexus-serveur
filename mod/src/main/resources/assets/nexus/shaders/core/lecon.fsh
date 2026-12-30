#version 150
uniform sampler2D Sampler0; // les images des blocs
uniform vec4 ColorModulator;
uniform float Eclat;
in vec2 uv;
in vec4 teinte; // alpha sous 0,6 : la forme brille d'elle-même
in vec3 normale;
out vec4 fragColor;
void main() {
    vec4 t = texture(Sampler0, uv);
    if (t.a < 0.4) discard;
    vec3 c = t.rgb * teinte.rgb * ColorModulator.rgb;
    if (teinte.a > 0.6) {
        // les mêmes lumières que sur le site : le ciel, un soleil de côté, un reflet froid en face. Elles ne dépendent ni de l'heure ni d'un shader
        vec3 n = normalize(gl_FrontFacing ? normale : -normale);
        vec3 l = mix(vec3(0.290, 0.333, 0.408), vec3(0.949, 0.965, 1.0), n.y * 0.5 + 0.5) * 0.82
            + vec3(1.0, 0.957, 0.886) * 0.72 * max(0.0, dot(n, normalize(vec3(-2.4, 4.0, -3.0))))
            + vec3(0.663, 0.847, 1.0) * 0.20 * max(0.0, dot(n, normalize(vec3(3.0, 1.5, 2.0))));
        c *= l;
    }
    fragColor = vec4(mix(c, vec3(1.0), Eclat), 1.0);
}
