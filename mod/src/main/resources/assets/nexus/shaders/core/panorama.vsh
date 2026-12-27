#version 150
// Le paysage lointain. Sa profondeur est celle d'un point deux fois plus loin : il se trie lui-même et passe derrière les vrais blocs, sans jamais être coupé au fond.
in vec3 Position;
in vec4 Color;
uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform vec3 ChunkOffset;
out vec3 ou;
out vec3 bloc;
flat out vec4 teinte;
void main() {
    ou = Position + ChunkOffset;
    bloc = Position;
    teinte = Color;
    gl_Position = ProjMat * ModelViewMat * vec4(ou, 1.0);
    gl_Position.z = gl_Position.w - 0.05;
}
