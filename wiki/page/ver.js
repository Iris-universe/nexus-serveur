/* Un trou de ver à prendre en main. La même forme et le même calcul que dans le jeu (mod : scene/Metrique, scene/Bouche) : chaque point de l'image suit son rayon de lumière dans l'espace courbé. */
(() => {
  // --- la forme : dr/dl = 1 − (1 − d/L)ⁿ jusqu'à L, puis plat ; en rayons de gorge
  const A = .005, L = 1, N = 6, M = L / (N + 1), B = 256, X = 128, Y = 96, FIN = 9;
  const plus = d => { if (d <= 0) return 0; const u = d / L; return u >= 1 ? d - M : u < 1e-3 ? L * N * u * u / 2 * (1 - (N - 1) * u / 3 * (1 - (N - 2) * u / 4)) : d - M * (1 - (1 - u) ** (N + 1)); };
  const rayon = l => 1 + plus(Math.abs(l) - A), pente = l => { const d = Math.abs(l) - A; return d <= 0 ? 0 : d >= L ? 1 : 1 - (1 - d / L) ** N; }, courbure = l => { const d = Math.abs(l) - A; return d < 0 || d >= L ? 0 : N / L * (1 - d / L) ** (N - 1); };
  const distance = r => { if (r <= 1) return A; const h = r - 1; if (h + M >= L) return A + h + M; let d = h < M * 1e-4 ? Math.sqrt(2 * h / courbure(A)) : h + M; for (let i = 0; i < 60; i++) { const e = (plus(d) - h) / Math.max(pente(A + d), 1e-9); d = Math.max(d - e, d / 4); if (Math.abs(e) < 1e-14 * d) break; } return A + d; };
  const Q = 48, DX = [], DP = []; for (let i = -Q; i <= Q; i++) { const h = 3.3 / Q, t = i * h, s = Math.PI / 2 * Math.sinh(t), c = Math.cosh(s); DX.push(s < 0 ? 1 / (1 + Math.exp(-2 * s)) : 1 - 1 / (1 + Math.exp(2 * s))); DP.push(h * Math.PI / 4 * Math.cosh(t) / (c * c)); }
  /* l'angle que balaie un rayon, de l0 à l'infini */
  const balaye = (l0, b) => {
    if (b <= 0) return 0; if (l0 - A >= L) return Math.asin(Math.min(1, b / rayon(l0))); let q = 0, d0 = l0 - A; if (d0 < 0) { q = -d0 * b / Math.sqrt(Math.max(1e-300, (1 - b) * (1 + b))); d0 = 0; }
    const dt = b > 1 ? distance(b) - A : 0, p = b > 1 ? pente(A + dt) : 0, c = b > 1 ? courbure(A + dt) : 0, R = L - d0;
    for (let i = 0; i <= 2 * Q; i++) { const e = R * DX[i], d = d0 + e, r = 1 + plus(d); let f; if (b <= 1) f = (1 - b) + plus(d); else { let g = (d0 - dt) + e; if (d0 - dt < 1e-9) g = e; f = g < 1e-4 * Math.max(dt, 1e-6) ? p * g + c * g * g / 2 : r - b; } q += DP[i] * R * b / (r * Math.sqrt(Math.max(1e-300, f * (r + b)))); }
    return q + Math.asin(Math.min(1, b / (1 + plus(L))));
  };
  const moitie = b => balaye(b < 1 ? 0 : distance(b), b), total = (l, psi) => { const b = rayon(l) * Math.sin(psi); return psi > Math.PI / 2 ? balaye(l, b) : 2 * moitie(b) - balaye(l, b); };
  const anneau = () => { const t = new Float32Array(2 * B); for (let i = 0; i < B; i++) { const k = Math.exp(-FIN * i / (B - 1)), b = 1 - k, d = b <= 1e-9 ? 1e9 : 1 / b; t[i] = b <= 0 ? 0 : moitie(b); t[B + i] = d > 1e3 ? 0 : moitie(d) - Math.PI / 2; } return t; };
  const oeil = () => { const t = new Float32Array(X * Y); for (let j = 0; j < Y; j++) { const v = j / (Y - 1), l = v >= 1 ? 1e6 : A + v / (1 - v), r = rayon(l); for (let i = 0; i < X; i++) { const w = i / (X - 1), y = (1 - (1 - w) * (1 - w)) * Math.PI / 2, b = Math.min(r * Math.sin(y), r * (1 - 1e-7)); t[j * X + i] = v >= 1 || !i ? 0 : balaye(l, b) - Math.asin(b / r); } } return t; };
  // --- les chiffres, pour une gorge de ρ mètres (les mêmes que outils/trou-de-ver/chiffres.py)
  const G = 6.6743e-11, C = 299792458, somme = (f, n = 4000) => { let s = 0; for (let i = 0; i <= n; i++) s += f(i / n) * (i === 0 || i === n ? 1 : i % 2 ? 4 : 2); return s / (3 * n); };
  const K = somme(d => (1 - pente(A + d) ** 2) - 2 * rayon(A + d) * courbure(A + d)) * C * C / G + A * C * C / G, masse = rho => K * rho, vitesse = rho => Math.sqrt(9.80665 * rho * rho / (.5 * N / L)), air = rho => 241.2 * 4 * Math.PI * rho * rho;
  if (typeof module !== 'undefined') { module.exports = { total, rayon, masse, vitesse, air }; return; }

  const c = document.querySelector('canvas.ver'); if (!c) return; const cadre = c.closest('.ver-cadre'), $ = q => cadre.querySelector(q), base = document.body.dataset.base;
  const fr = (x, n = 2) => { if (x >= 1e15) { const e = Math.floor(Math.log10(x)); return `${(x / 10 ** e).toFixed(1).replace('.', ',')} × 10<sup>${e}</sup>`; } return new Intl.NumberFormat('fr-FR', { maximumSignificantDigits: n }).format(x); };
  const taille = $('[name=taille]'), chiffres = () => { const rho = 10 ** taille.value, m = -masse(rho), J = m / 1.89813e27, T = m / 5.9722e24, S = m / 1.98841e30, v = vitesse(rho); $('.gorge').innerHTML = rho < 1 ? fr(rho * 100) + ' cm' : rho < 1000 ? fr(rho) + ' m' : fr(rho / 1000) + ' km';
    $('.masse').innerHTML = S >= 1 ? fr(S) + ' Soleil' + (S >= 2 ? 's' : '') : J >= .5 ? fr(J) + ' Jupiter' : fr(T) + ' Terre' + (T >= 2 ? 's' : ''); $('.allure').innerHTML = v < 1 ? fr(v * 100) + ' cm/s' : v < 1000 ? fr(v * 3.6) + ' km/h' : fr(v / 1000) + ' km/s'; const a = air(rho); $('.souffle').innerHTML = a < 1000 ? fr(a) + ' kg/s' : fr(a / 1000) + ' t/s'; };
  taille.oninput = chiffres; chiffres();

  const g = c.getContext('webgl2', { antialias: false, alpha: false, powerPreference: 'low-power' }); if (!g) { cadre.classList.add('sans'); return; }
  const V = `#version 300 es
  void main() { vec2 q = vec2(gl_VertexID == 1 ? 3.0 : -1.0, gl_VertexID == 2 ? 3.0 : -1.0); gl_Position = vec4(q, 0.0, 1.0); }`, F = `#version 300 es
  precision highp float; precision highp int; precision highp sampler2D; precision highp samplerCube; uniform sampler2D sAnneau, sOeil; uniform samplerCube sIci, sLa; uniform mat3 uVue, uM; uniform vec3 uN; uniform vec2 uT; uniform float uR, uV, uF; out vec4 o; const float PI = 3.14159265359;
  float lire(sampler2D s, float x, int y, int n) { x = clamp(x, 0.0, float(n) - 1.0001); int i = int(x); return mix(texelFetch(s, ivec2(i, y), 0).r, texelFetch(s, ivec2(i + 1, y), 0).r, x - float(i)); }
  float balaye(float psi, out bool dedans) {
    float b = uR * sin(psi), y = psi > PI * 0.5 ? PI - psi : psi, w = (1.0 - sqrt(max(0.0, 1.0 - y * 2.0 / PI))) * ${X - 1}.0, q = clamp(uV * ${Y - 1}.0, 0.0, ${Y - 1}.0 - 0.001); int j = int(q);
    float a = y + mix(lire(sOeil, w, j, ${X}), lire(sOeil, w, j + 1, ${X}), q - float(j)); dedans = false; if (psi > PI * 0.5) return a;
    dedans = b < 1.0; float u = -log(max(1e-7, dedans ? 1.0 - b : 1.0 - 1.0 / b)) / ${FIN}.0 * ${B - 1}.0; return 2.0 * (lire(sAnneau, u, dedans ? 0 : 1, ${B}) + (dedans ? 0.0 : PI * 0.5)) - a; }
  void main() { vec2 p = (gl_FragCoord.xy * 2.0 - uT) / uT.y * uF; vec3 d = normalize(uVue * vec3(p, 1.0)); float co = -dot(d, uN); vec3 t = d + uN * co; float si = length(t); t = si > 1e-6 ? t / si : normalize(cross(uN, vec3(0.3, 1.0, 0.2))); bool dedans; float f = balaye(atan(si, co), dedans);
    vec3 u = cos(f) * uN + sin(f) * t; float fin = length(fwidth(u)), n = clamp(log2(max(1e-6, fin) * 512.0 / 1.5708), 0.0, 9.0); o = vec4(dedans ? textureLod(sLa, uM * u, n).rgb : textureLod(sIci, u, n).rgb, 1.0); }`;
  const nuance = (t, s) => { const x = g.createShader(t); g.shaderSource(x, s); g.compileShader(x); return x; }, pr = g.createProgram(); g.attachShader(pr, nuance(g.VERTEX_SHADER, V)); g.attachShader(pr, nuance(g.FRAGMENT_SHADER, F)); g.linkProgram(pr); if (!g.getProgramParameter(pr, g.LINK_STATUS)) { console.error(g.getProgramInfoLog(pr)); cadre.classList.add('sans'); return; }
  g.useProgram(pr); g.bindVertexArray(g.createVertexArray()); const u = n => g.getUniformLocation(pr, n);
  const table = (i, d, w, h) => { g.activeTexture(g.TEXTURE0 + i); g.bindTexture(g.TEXTURE_2D, g.createTexture()); g.texImage2D(g.TEXTURE_2D, 0, g.R32F, w, h, 0, g.RED, g.FLOAT, d); for (const k of [g.TEXTURE_MIN_FILTER, g.TEXTURE_MAG_FILTER]) g.texParameteri(g.TEXTURE_2D, k, g.NEAREST); };
  const cube = async (i, nom) => { const im = new Image(); im.src = base + nom; await im.decode(); const t = document.createElement('canvas'); t.width = t.height = 512; const x = t.getContext('2d', { willReadFrequently: true }); const l = []; for (let f = 0; f < 6; f++) { x.drawImage(im, 512 * f, 0, 512, 512, 0, 0, 512, 512); l.push(x.getImageData(0, 0, 512, 512)); }
    const tx = g.createTexture(); g.activeTexture(g.TEXTURE0 + i); g.bindTexture(g.TEXTURE_CUBE_MAP, tx); g.pixelStorei(g.UNPACK_FLIP_Y_WEBGL, true); l.forEach((d, f) => g.texImage2D(g.TEXTURE_CUBE_MAP_POSITIVE_X + f, 0, g.RGBA, g.RGBA, g.UNSIGNED_BYTE, d)); g.pixelStorei(g.UNPACK_FLIP_Y_WEBGL, false); g.generateMipmap(g.TEXTURE_CUBE_MAP); g.texParameteri(g.TEXTURE_CUBE_MAP, g.TEXTURE_MIN_FILTER, g.LINEAR_MIPMAP_LINEAR); return tx; };
  // --- où l'on est : l, la distance à la gorge, négative de l'autre côté ; la bouche est vue depuis tour et haut ; tete : on regarde devant (0) ou derrière soi (π)
  let l = 2.6, but = 2.6, tour = 0, haut = .12, tete = 0, vers = 0, libre = false, t0 = 0, cubes, vu = false, prevu = 0; const place = $('[name=place]');
  const bouge = () => { libre = true; veille(); }, LOIN = 7, va = x => { but = Math.max(-LOIN, Math.min(LOIN, x)); place.value = -but; bouge(); };
  place.min = -LOIN; place.max = LOIN; place.value = -but; place.oninput = () => va(-place.value); $('.retour').onclick = () => { vers = vers ? 0 : Math.PI; bouge(); };
  const doigts = new Map(); let ecart = 0; c.onpointerdown = e => { c.setPointerCapture(e.pointerId); doigts.set(e.pointerId, [e.clientX, e.clientY]); ecart = 0; }; c.onpointerup = c.onpointercancel = e => { doigts.delete(e.pointerId); ecart = 0; };
  c.onpointermove = e => { const a = doigts.get(e.pointerId); if (!a) return; if (doigts.size === 1) { const s = 3.2 / c.clientHeight * (tete > 1.5 ? -1 : 1); tour += (e.clientX - a[0]) * s; haut = Math.max(-1.35, Math.min(1.35, haut + (e.clientY - a[1]) * s * (l < 0 ? -1 : 1))); bouge(); } doigts.set(e.pointerId, [e.clientX, e.clientY]); if (doigts.size === 2) { const [p, q] = [...doigts.values()], d = Math.hypot(p[0] - q[0], p[1] - q[1]); if (ecart) va(but - (d - ecart) * .02); ecart = d; } };
  c.addEventListener('wheel', e => { if (!libre && !doigts.size && !c.matches(':focus')) return; e.preventDefault(); va(but + Math.sign(e.deltaY) * .18); }, { passive: false }); c.onclick = () => { c.focus({ preventScroll: true }); bouge(); };
  c.onkeydown = e => { const k = { ArrowUp: () => va(but - .2), ArrowDown: () => va(but + .2), ArrowLeft: () => { tour += .12; bouge(); }, ArrowRight: () => { tour -= .12; bouge(); } }[e.key]; if (k) { e.preventDefault(); k(); } };
  const refl = v => [v[0], v[1], -v[2]];
  function image(t) {
    prevu = 0; const dt = Math.min(.05, (t - t0) / 1000 || 0); t0 = t; if (!vu || !cubes) return; if (!libre) { tour += dt * .22; } const k = 1 - Math.exp(-dt * 6); l += (but - l) * k; tete += (vers - tete) * k;
    const r = Math.min(1.5, devicePixelRatio || 1), W = Math.round(c.clientWidth * r), H = Math.round(c.clientHeight * r); if (c.width !== W || c.height !== H) { c.width = W; c.height = H; }
    // de ce côté-ci : n va du milieu de la bouche à l'œil ; on regarde vers elle. Passé la gorge, tout se retourne dans la glace : on avance toujours droit devant
    const ch = Math.cos(haut), n = [Math.sin(tour) * ch, Math.sin(haut), Math.cos(tour) * ch], e = [Math.cos(tour), 0, -Math.sin(tour)], h = [e[1] * n[2] - e[2] * n[1], e[2] * n[0] - e[0] * n[2], e[0] * n[1] - e[1] * n[0]].map(x => -x), la = l < 0;
    let D = n.map(x => -x), E = e, HA = h; const ct = Math.cos(tete), st = Math.sin(tete); [D, E] = [D.map((x, i) => x * ct + E[i] * st), E.map((x, i) => x * ct - D[i] * st)]; let nn = n; if (la) { const tourne = v => { const s = v[0] * n[0] + v[1] * n[1] + v[2] * n[2]; return refl(v.map((x, i) => x - 2 * s * n[i])); }; D = tourne(D); E = tourne(E); HA = tourne(HA); nn = refl(n); }
    const al = Math.max(Math.abs(l), A), d = al - A; g.viewport(0, 0, W, H); g.uniformMatrix3fv(u('uVue'), false, [...E, ...HA, ...D]); g.uniformMatrix3fv(u('uM'), false, [1, 0, 0, 0, 1, 0, 0, 0, -1]); g.uniform3fv(u('uN'), nn); g.uniform2f(u('uT'), W, H); g.uniform1f(u('uR'), rayon(al)); g.uniform1f(u('uV'), d / (1 + d)); g.uniform1f(u('uF'), W < H ? .9 : .7); g.uniform1i(u('sAnneau'), 0); g.uniform1i(u('sOeil'), 1); g.uniform1i(u('sIci'), la ? 3 : 2); g.uniform1i(u('sLa'), la ? 2 : 3); g.drawArrays(g.TRIANGLES, 0, 3);
    cadre.dataset.cote = la ? 'la' : 'ici'; if (!libre && !matchMedia('(prefers-reduced-motion: reduce)').matches || Math.abs(but - l) > 1e-3 || Math.abs(vers - tete) > 1e-3) veille();
  }
  const veille = () => { if (!prevu) prevu = requestAnimationFrame(image); };
  let pret = false; new IntersectionObserver(async x => { vu = x[0].isIntersecting; if (vu && !pret) { pret = true; table(0, anneau(), B, 2); table(1, oeil(), X, Y); try { cubes = await Promise.all([cube(2, 'ver-ici.webp'), cube(3, 'ver-la.webp')]); } catch { cadre.classList.add('sans'); return; } } veille(); }, { rootMargin: '200px' }).observe(c); addEventListener('resize', veille);
  cadre.ver = { poser: (a, b, d, e) => { libre = true; l = but = a; tour = b; haut = d; tete = vers = e; veille(); } };
})();
