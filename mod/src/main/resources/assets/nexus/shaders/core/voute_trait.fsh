#version 150
in vec2 quoi;
in vec4 teinte;
in float haut;
uniform vec4 ColorModulator;
uniform float Temps;
out vec4 fragColor;
void main() {
    float f = 1.0;
    if (quoi.y > 1.5) { float p = fract(quoi.x - Temps * 0.05); f = 0.42 + 2.6 * smoothstep(0.86, 0.985, p) * (1.0 - smoothstep(0.985, 1.0, p)); }
    else if (quoi.y > 0.5) f = 0.72 + 0.28 * sin(Temps * (0.8 + fract(quoi.x * 7.31) * 1.7) + quoi.x * 40.0);
    // rien sous l'horizon : il se fond dans la brume
    float a = teinte.a * ColorModulator.a * f * smoothstep(0.0, 0.16, haut);
    if (a < 0.003) discard;
    fragColor = vec4(teinte.rgb * ColorModulator.rgb, min(a, 1.0));
}
