#version 150
uniform sampler2D Sampler0; // la planche des blocs
uniform float FogStart;
uniform float FogEnd;
uniform vec4 FogColor;
in vec3 ou;
in vec3 bloc;
in vec2 dedans;
in vec3 couleur;
flat in vec4 image;
flat in float face;
out vec4 fragColor;
vec4 lire(int d) {
    if ((d & 4) != 0) return vec4(1.0);
    vec2 planche = vec2(textureSize(Sampler0, 0)), f = (d & 8) != 0 ? clamp(dedans, 0.0, 0.9999) : fract(dedans), uv = (image.xy + f * image.z) / planche;
    if ((d & 2) != 0) return textureLod(Sampler0, uv, 0.0);
    vec2 k = image.zz / planche; return textureGrad(Sampler0, uv, dFdx(dedans) * k, dFdy(dedans) * k); // la répétition ne doit pas tromper le choix de la finesse
}
void main() {
    vec4 c = lire(int(image.w + 0.5)); float loin = max(length(ou.xz), abs(ou.y));
    fragColor = vec4(mix(c.rgb * couleur, FogColor.rgb, smoothstep(FogStart, FogEnd, loin)), 1.0);
}
