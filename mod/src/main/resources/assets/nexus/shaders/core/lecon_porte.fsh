#version 150
// L'autre côté d'une porte, dessiné en entier par la carte graphique : le même calcul que sur le site (wiki/page/scene.js, FOND).
uniform float Heure, Ouvre, Dechire, Genre;
uniform vec3 Haut, Bas, Sol, Lueur, Oeil;
in vec2 vUv;
in vec3 vP;
out vec4 fragColor;
float al(vec2 p){ return fract(sin(dot(p, vec2(127.1, 311.7))) * 43758.5453); }
    float br(vec2 p){ vec2 i = floor(p), f = fract(p); f = f*f*(3.0-2.0*f); return mix(mix(al(i), al(i+vec2(1,0)), f.x), mix(al(i+vec2(0,1)), al(i+vec2(1,1)), f.x), f.y); }
    void main(){
      vec2 u = vUv * 2.0 - 1.0; float bord;
      if (Dechire > 0.5) { float a = u.y, z = br(vec2(a*3.5 + 3.7, 1.0)) * 0.55 + br(vec2(a*11.0 + 3.7, 7.0)) * 0.28, L = (1.0 - pow(abs(a), 1.7)) * Ouvre, m = (br(vec2(a*4.2, 3.7)) - 0.5) * 0.5; bord = (L * (0.26 + z * 0.8) - abs(u.x - m * 0.7)) * 0.9; if (abs(a) > min(1.0, Ouvre * 2.6)) bord = -1.0; }
      else { bord = min(1.0 - abs(u.x), 1.0 - abs(u.y)) * 0.8; }
      if (bord < 0.0) discard;
      vec3 d = normalize(vP - Oeil); vec3 c = mix(Bas, Haut, smoothstep(-0.05, 0.55, d.y));
      if (Genre > 0.5) { vec2 q = d.xy / max(0.15, abs(d.z)) * 70.0; float e = step(0.988, al(floor(q))) * smoothstep(0.5, 0.1, length(fract(q) - 0.5)); c += Lueur * e * (0.6 + 0.4 * sin(Heure * 2.0 + al(floor(q)) * 40.0)); }
      if (Genre > 0.5 && Genre < 1.5) { vec3 o = vec3(5.6, -3.2, 8.0) - vP; float b = dot(o, d), q = b*b - dot(o, o) + 22.0; if (q > 0.0) { vec3 n = normalize(d * (b - sqrt(q)) - o); vec3 g = floor(n * 7.0) / 7.0; c = mix(Sol, vec3(0.36, 0.62, 0.36), step(0.52, br(g.xy * 3.0 + g.z * 5.0))) * (0.35 + 0.75 * max(0.0, dot(n, normalize(vec3(-0.6, 0.7, -0.5))))); } }
      else for (int i = 5; i >= 0; i--) { float z = 1.6 + float(i) * 2.1, t = (z - vP.z) / max(0.02, d.z); if (d.z <= 0.02) break; vec3 p = vP + d * t; float x = floor(p.x * 1.0 + float(i) * 17.0), h = floor(br(vec2(x * 0.33, float(i) * 3.7)) * (2.0 + float(i) * 0.9)) * 0.5 - 1.6 + float(i) * 0.16;
        vec3 k = mix(Sol, Bas, float(i) / 7.0); if (p.y < h) c = k * (0.86 + 0.16 * al(vec2(x, floor(p.y * 2.0)))) + (p.y > h - 0.12 ? Lueur * 0.12 : vec3(0.0)); if (Genre < 0.5 && Sol.r < 0.3) { float hh = 4.4 - floor(br(vec2(x * 0.4 + 9.0, float(i))) * 3.0) * 0.5 ; if (p.y > hh) c = k * 0.72; if (i == 2 && p.y < -1.05) c = Lueur * (0.8 + 0.2 * br(p.xz * 2.0 + Heure)); } }
      float v = 1.0 - smoothstep(0.0, Dechire > 0.5 ? 0.07 : 0.05, bord); c = mix(c, Dechire > 0.5 ? vec3(0.93, 0.98, 1.0) : Lueur, v * 0.95);
      if (Dechire < 0.5) { float s = br(vUv * 5.0 + vec2(Heure * 0.5, -Heure * 0.3)) ; c = mix(mix(Lueur, Bas, s), c, smoothstep(0.0, 1.0, Ouvre * 1.6 - length(u) * 0.6)); }
      fragColor = vec4(c, 1.0); }
