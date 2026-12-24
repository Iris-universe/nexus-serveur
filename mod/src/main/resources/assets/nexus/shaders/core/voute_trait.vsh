#version 150
// Étoiles, traits, astres : UV0.x est une phase (ou la place le long d'un trait), UV0.y ce que c'est : 0 fixe, 1 scintille, 2 parcouru d'impulsions.
in vec3 Position;
in vec2 UV0;
in vec4 Color;
uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
out vec2 quoi;
out vec4 teinte;
out float haut;
uniform mat4 Tourne;
void main() { gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0); quoi = UV0; teinte = Color; haut = (Tourne * vec4(Position, 0.0)).y / 100.0; }
