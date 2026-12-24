#version 150
// Un décor à deux kilomètres : posé dans le ciel, toujours derrière le monde. Sa profondeur est à nous, tout au bout de la vraie, juste de quoi se trier lui-même.
in vec3 Position;
in vec2 UV0;
in vec4 Color;
in vec3 Normal;
uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform mat4 Modele;
out vec3 ou;
out vec4 teinte;
out vec3 normale;
flat out float allume;
void main() {
    vec4 p = Modele * vec4(Position, 1.0);
    ou = p.xyz;
    teinte = Color;
    normale = normalize(mat3(Modele) * Normal);
    allume = UV0.x;
    gl_Position = ProjMat * ModelViewMat * p;
    gl_Position.z = gl_Position.w * (1.0 - 5e-5 * (1.0 - clamp(log(max(length(p.xyz), 8.0) / 8.0) / 5.6, 0.0, 1.0)));
}
