#version 150
// Une forme d'une scène (client/LeconScene) : cuite une fois, posée par « Modele ».
in vec3 Position;
in vec2 UV0;
in vec4 Color;
in vec3 Normal;
uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform mat4 Modele;
out vec2 uv;
out vec4 teinte;
out vec3 normale;
void main() {
    uv = UV0;
    teinte = Color;
    normale = mat3(Modele) * Normal;
    gl_Position = ProjMat * ModelViewMat * Modele * vec4(Position, 1.0);
}
