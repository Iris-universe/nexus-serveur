#version 150

#moj_import <fog.glsl>

in vec3 Position; // depuis l'objectif
in vec2 UV0;
in vec4 Color;
in vec3 Normal;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform vec3 Objectif;
uniform int FogShape;

out vec3 point;
out vec2 matiere;
out vec4 teinte;
out vec3 normale;
out float loin;

void main() {
    vec4 vu = ModelViewMat * vec4(Position + Objectif, 1.0);
    gl_Position = ProjMat * vu;
    point = Position;
    matiere = UV0;
    teinte = Color;
    normale = Normal;
    loin = fog_distance(vu.xyz, FogShape);
}
