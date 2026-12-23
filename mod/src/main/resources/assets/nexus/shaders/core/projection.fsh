#version 150

#moj_import <fog.glsl>

uniform sampler2D Sampler0; // la matière de la surface
uniform sampler2D Sampler1; // l'image
uniform sampler2D Sampler2; // ce qui passe devant : profondeur, sur deux octets

uniform float FogStart;
uniform float FogEnd;
uniform vec3 AxeU;   // la droite de l'image, divisée par la demi-largeur à un bloc
uniform vec3 AxeV;
uniform vec3 AxeD;
uniform vec3 Depuis; // de l'objectif qui compose l'image à celui-ci
uniform vec3 ImageU;
uniform vec3 ImageV;
uniform vec3 ImageD;
uniform vec4 Cadre;  // milieu et demi-taille de l'image
uniform vec4 Lampe;  // lux à un bloc, portée, lueur du noir, ombres ou non

in vec3 point;
in vec2 matiere;
in vec4 teinte;
in vec3 normale;
in float loin;

out vec4 fragColor;

float passe(ivec2 c, float z) {
    vec4 o = texelFetch(Sampler2, clamp(c, ivec2(0), textureSize(Sampler2, 0) - 1), 0);
    return (o.r * 65280.0 + o.g * 255.0) / 65535.0 * Lampe.y + 0.04 < z ? 0.0 : 1.0;
}

void main() {
    float z = dot(point, AxeD);
    if (z <= 0.0) discard;
    vec2 st = vec2(dot(point, AxeU), dot(point, AxeV)) / z;
    vec2 bord = clamp((1.0 - abs(st)) / max(fwidth(st), vec2(1e-5)) + 0.5, 0.0, 1.0);
    float force = bord.x * bord.y;
    if (force <= 0.0) discard;
    if (Lampe.w > 0.0) {
        vec2 c = (st * vec2(0.5, -0.5) + 0.5) * vec2(textureSize(Sampler2, 0)) - 0.5;
        ivec2 i = ivec2(floor(c));
        vec2 f = c - vec2(i);
        force *= mix(mix(passe(i, z), passe(i + ivec2(1, 0), z), f.x), mix(passe(i + ivec2(0, 1), z), passe(i + ivec2(1, 1), z), f.x), f.y);
    }
    vec3 q = point + Depuis;
    float w = dot(q, ImageD);
    vec2 uv = (vec2(dot(q, ImageU), dot(q, ImageV)) / max(w, 1e-4) - Cadre.xy) / Cadre.zw * vec2(0.5, -0.5) + 0.5;
    vec4 image = w > 0.0 && uv.x > 0.0 && uv.x < 1.0 && uv.y > 0.0 && uv.y < 1.0 ? textureLod(Sampler1, uv, 0.0) : vec4(0.0);
    vec3 lueur = mix(vec3(Lampe.z), image.rgb, image.a);
    // la même lumière s'étale plus loin et de biais ; l'éclairage du lieu la noie
    float lux = Lampe.x / (z * z) * abs(dot(normalize(normale), point)) / z;
    float ambiance = 0.3 * exp(teinte.a * 11.0);
    force *= sqrt(lux / (lux + ambiance)) * smoothstep(Lampe.y, Lampe.y * 0.85, length(point)) * linear_fog_fade(loin, FogStart, FogEnd);
    fragColor = vec4(lueur * texture(Sampler0, matiere).rgb * teinte.rgb * force * 1.7, 1.0);
}
