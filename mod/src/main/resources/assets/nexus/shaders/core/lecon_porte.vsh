#version 150
in vec3 Position;
in vec2 UV0;
uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
out vec2 vUv;
out vec3 vP;
void main() {
    vUv = UV0;
    vP = Position;
    gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);
}
