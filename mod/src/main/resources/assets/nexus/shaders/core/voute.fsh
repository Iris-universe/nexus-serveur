#version 150
#moj_import <nexus:voute.glsl>
in vec3 ou;
out vec4 fragColor;
void main() { fragColor = vec4(fond(normalize(ou)) + grain(gl_FragCoord.xy), 1.0); }
