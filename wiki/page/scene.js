/* Le lecteur de scènes : rejoue un fichier assets/nexus/lecons/*.json (format dans docs/LECONS.md). L'image ne dépend que de l'heure : on avance, on recule, on saute. */
(() => {
  const N = Nexus3D, { T, K, ROT } = N, COTE = { bas: [0, -1, 0], haut: [0, 1, 0], nord: [0, 0, -1], sud: [0, 0, 1], ouest: [-1, 0, 0], est: [1, 0, 0] };
  const doux = x => (x = Math.max(0, Math.min(1, x)), x * x * (3 - 2 * x)), sort = x => (x = Math.max(0, Math.min(1, x)), 1 - (1 - x) ** 3), part = (t, a, d) => d > 0 ? Math.max(0, Math.min(1, (t - a) / d)) : t >= a ? 1 : 0;
  /* L'autre côté d'une porte : dessiné par la carte graphique, avec sa profondeur. On voit bien « à travers ». */
  const MONDES = { nether: { h: '#5a1410', b: '#e8642a', s: '#2a0c0c', l: '#ffb04a', g: 0 }, orbite: { h: '#04060e', b: '#0e1c3c', s: '#2b5fa8', l: '#d8ecff', g: 1 }, neant: { h: '#0a0614', b: '#3a1a6a', s: '#0c0818', l: '#b48aff', g: 2 }, plaine: { h: '#5aa7e8', b: '#d6ecf2', s: '#5a9a3c', l: '#fff6d0', g: 0 } };
  const FOND = `precision highp float; uniform float uT, uO, uDech, uGraine; uniform vec3 uH, uB, uS, uL, uOeil; varying vec3 vC; uniform vec2 uTaille; uniform float uGenre; varying vec2 vUv; varying vec3 vP;
    float al(vec2 p){ return fract(sin(dot(p, vec2(127.1, 311.7))) * 43758.5453); }
    float br(vec2 p){ vec2 i = floor(p), f = fract(p); f = f*f*(3.-2.*f); return mix(mix(al(i), al(i+vec2(1,0)), f.x), mix(al(i+vec2(0,1)), al(i+vec2(1,1)), f.x), f.y); }
    void main(){
      if (uDech > 1.5) { vec2 w = (vUv * 2.0 - 1.0) / max(0.001, uO); float p = length(w); if (p >= 1.0) discard;
        vec3 av = normalize(vC - uOeil), dr = normalize(cross(av, vec3(0.0, 1.0, 0.0))), ht = cross(dr, av), cote = p < 0.0001 ? dr : (dr * w.x + ht * w.y) / p; float ga = 1.0, gb = sqrt(max(0.000001, 1.0 - p * p)); for (int i = 0; i < 5; i++) { float m = (ga + gb) * 0.5; gb = sqrt(ga * gb); ga = m; }
        float tour = 3.14159265 * p / ga; vec3 d = av * cos(tour) + cote * sin(tour), c = mix(uB, uH, smoothstep(-0.05, 0.55, d.y)); float az = atan(d.x, d.z), plat = max(0.02, length(d.xz));
        if (uGenre > 0.5) { vec2 q = vec2(az, asin(clamp(d.y, -1.0, 1.0))) * 45.0; c += uL * step(0.985, al(floor(q))) * smoothstep(0.5, 0.1, length(fract(q) - 0.5)); }
        if (uGenre > 0.5 && uGenre < 1.5) { vec3 o = vec3(5.6, -3.2, 8.0); float b = dot(o, d), q = b*b - dot(o, o) + 22.0; if (q > 0.0 && b > 0.0) { vec3 n = normalize(d * (b - sqrt(q)) - o), g = floor(n * 7.0) / 7.0; c = mix(uS, vec3(0.36, 0.62, 0.36), step(0.52, br(g.xy * 3.0 + g.z * 5.0))) * (0.35 + 0.75 * max(0.0, dot(n, normalize(vec3(-0.6, 0.7, -0.5))))); } }
        else for (int i = 5; i >= 0; i--) { float z = 2.4 + float(i) * 2.1, x = floor(az * z + float(i) * 17.0), y = d.y / plat * z, h = floor(br(vec2(x * 0.33, float(i) * 3.7)) * (2.0 + float(i) * 0.9)) * 0.5 - 1.6 + float(i) * 0.16; vec3 k = mix(uS, uB, float(i) / 7.0);
          if (y < h) c = k * (0.86 + 0.16 * al(vec2(x, floor(y * 2.0)))) + (y > h - 0.12 ? uL * 0.12 : vec3(0.0)); if (uGenre < 0.5 && uS.r < 0.3) { if (y > 4.4 - floor(br(vec2(x * 0.4 + 9.0, float(i))) * 3.0) * 0.5) c = k * 0.72; if (i == 0 && y < -1.35) c = uL * (0.8 + 0.2 * br(d.xz / max(0.05, -d.y) * 6.0 + uT)); } }
        c = mix(c, vec3(0.93, 0.98, 1.0), max(smoothstep(0.96, 1.0, p) * 0.55, 1.0 - smoothstep(0.03, 0.3, uO))); gl_FragColor = vec4(c, 1.0); return; }
      vec2 u = vUv * 2. - 1.; float bord;
      if (uDech > .5) { float a = u.y, z = br(vec2(a*3.5 + uGraine, 1.)) * .55 + br(vec2(a*11. + uGraine, 7.)) * .28, L = (1. - pow(abs(a), 1.7)) * uO, m = (br(vec2(a*4.2, uGraine)) - .5) * .5; bord = (L * (.26 + z * .8) - abs(u.x - m * .7)) * .9; if (abs(a) > min(1., uO * 2.6)) bord = -1.; }
      else { bord = min(1. - abs(u.x), 1. - abs(u.y)) * .8; }
      if (bord < 0.) discard;
      vec3 d = normalize(vP - uOeil); vec3 c = mix(uB, uH, smoothstep(-.05, .55, d.y));
      if (uGenre > .5) { vec2 q = d.xy / max(.15, abs(d.z)) * 70.; float e = step(.988, al(floor(q))) * smoothstep(.5, .1, length(fract(q) - .5)); c += uL * e * (.6 + .4 * sin(uT * 2. + al(floor(q)) * 40.)); }
      if (uGenre > .5 && uGenre < 1.5) { vec3 o = vec3(5.6, -3.2, 8.) - vP; float b = dot(o, d), q = b*b - dot(o, o) + 22.; if (q > 0.) { vec3 n = normalize(d * (b - sqrt(q)) - o); vec3 g = floor(n * 7.) / 7.; c = mix(uS, vec3(.36, .62, .36), step(.52, br(g.xy * 3. + g.z * 5.))) * (.35 + .75 * max(0., dot(n, normalize(vec3(-.6, .7, -.5))))); } }
      else for (int i = 5; i >= 0; i--) { float z = 1.6 + float(i) * 2.1, t = (z - vP.z) / max(.02, d.z); if (d.z <= .02) break; vec3 p = vP + d * t; float x = floor(p.x * 1.0 + float(i) * 17.), h = floor(br(vec2(x * .33, float(i) * 3.7)) * (2. + float(i) * .9)) * .5 - 1.6 + float(i) * .16;
        vec3 k = mix(uS, uB, float(i) / 7.); if (p.y < h) c = k * (.86 + .16 * al(vec2(x, floor(p.y * 2.)))) + (p.y > h - .12 ? uL * .12 : vec3(0.)); if (uGenre < .5 && uS.r < .3) { float hh = 4.4 - floor(br(vec2(x * .4 + 9., float(i))) * 3.) * .5 ; if (p.y > hh) c = k * .72; if (i == 2 && p.y < -1.05) c = uL * (.8 + .2 * br(p.xz * 2. + uT)); } }
      float v = 1. - smoothstep(0., uDech > .5 ? .07 : .05, bord); c = mix(c, uDech > .5 ? vec3(.93, .98, 1.) : uL, v * .95);
      if (uDech < .5) { float s = br(vUv * 5. + vec2(uT * .5, -uT * .3)) ; c = mix(mix(uL, uB, s), c, smoothstep(0., 1., uO * 1.6 - length(u) * .6)); }
      gl_FragColor = vec4(c, 1.); }`;
  const portail = (monde, dechire, boule) => { const m = MONDES[monde] || MONDES.plaine, c = x => new T.Color(x); const x = new T.Mesh(new T.PlaneGeometry(1, 1), new T.ShaderMaterial({ side: T.DoubleSide, uniforms: { uT: { value: 0 }, uO: { value: 0 }, uDech: { value: boule ? 2 : dechire ? 1 : 0 }, uGraine: { value: 3.7 }, uH: { value: c(m.h) }, uB: { value: c(m.b) }, uS: { value: c(m.s) }, uL: { value: c(m.l) }, uGenre: { value: m.g }, uTaille: { value: new T.Vector2(1, 1) }, uOeil: { value: new T.Vector3() } }, vertexShader: 'uniform vec3 uOeil; uniform float uDech; varying vec2 vUv; varying vec3 vP, vC; void main(){ vUv = uv; vP = (modelMatrix * vec4(position, 1.)).xyz; vC = modelMatrix[3].xyz; if (uDech > 1.5) { vec3 a = normalize(vC - uOeil), d = normalize(cross(a, vec3(0., 1., 0.))); vP = vC + (d * position.x + cross(d, a) * position.y) * length(modelMatrix[0].xyz); } gl_Position = projectionMatrix * viewMatrix * vec4(vP, 1.); }', fragmentShader: FOND })); return x; };
  N.portail = portail;
  let halo; const aura = () => { if (!halo) { const c = document.createElement('canvas'); c.width = c.height = 64; const x = c.getContext('2d'), g = x.createRadialGradient(32, 32, 0, 32, 32, 32); g.addColorStop(0, 'rgba(255,255,255,.75)'); g.addColorStop(.35, 'rgba(255,255,255,.22)'); g.addColorStop(1, 'rgba(255,255,255,0)'); x.fillStyle = g; x.fillRect(0, 0, 64, 64); halo = new T.CanvasTexture(c); } return halo; };
  const L = k => k * 1, el = (n, c, p) => { const e = document.createElement(n); if (c) e.className = c; p && p.append(e); return e; }, langue = document.documentElement.lang || 'fr', dit = t => (typeof t === 'string' ? t : t[langue] || t.fr).replace(/\{[^{}|]*\|([^{}]*)\}/g, '$1');   // {key.nexus.quart|R} : le jeu dit la touche du joueur, ici celle d'origine
  const SOURIS = b => `<svg viewBox="0 0 24 32" aria-hidden="true"><rect x="2" y="2" width="20" height="28" rx="10"/><path class="b" d="${b === 'droit' ? 'M12 2h0a10 10 0 0 1 10 10v3H12z' : 'M12 2h0A10 10 0 0 0 2 12v3h10z'}"/><path d="M12 2v13M2 15h20"/></svg>`;

  /* Ce que montre un mur de matrices ou un écran : dessiné à la taille de ses points. */
  function peindre(x, w, h, g, t) {
    x.fillStyle = '#05060a'; x.fillRect(0, 0, w, h);
    if (g.montre === 'arc') { for (let i = -h; i < w; i += 2) { x.fillStyle = `hsl(${(i / w * 300 + t * 70) % 360} 95% 56%)`; x.beginPath(); x.moveTo(i, h); x.lineTo(i + 3, h); x.lineTo(i + h * .5 + 3, 0); x.lineTo(i + h * .5, 0); x.fill(); } }
    else if (g.montre === 'son') { const n = Math.round(w / 6); for (let i = 0; i < n; i++) { const k = .5 + .45 * Math.sin(t * 5 + i * .7) * Math.sin(t * 2.3 + i * .21); x.fillStyle = `hsl(${180 - k * 170} 90% 55%)`; x.fillRect(i * w / n + 1, h * (1 - k), w / n - 2, h * k); } }
    else { const m = g.montre === 'heure' ? '12:00' : dit(g.mot || 'NEXUS'); let p = h * .8; const f = () => x.font = `800 ${p}px ui-sans-serif, system-ui, sans-serif`; f(); p *= Math.min(1, w * .9 / x.measureText(m).width); f(); x.textAlign = 'center'; x.textBaseline = 'middle'; x.fillStyle = g.montre === 'heure' ? '#7df0ff' : '#ffb14a'; x.fillText(m, w / 2, h * .54); }
  }
  class Lecteur {
    constructor(boite, d) {
      this.b = boite; this.d = d.scene; this.q = 0; this.joue = !N.calme; boite.classList.add('prete'); boite.replaceChildren(); this.cadre = el('div', 'tapis', boite); this.calque = el('div', 'calque', this.cadre); this.v = new N.Vue(this.cadre); this.v.garde = false; this.v.toile.setAttribute('aria-label', dit(this.d.titre)); boite.v = this.v; this.cadre.quitte = () => this.fermer();
      const M = {}, mod = f => (M[f] ||= N.modele(d.formes[f], f)).clone(); this.obj = {}; this.gestes = []; this.debuts = []; let t = 0;
      for (const e of this.d.etapes) { this.debuts.push(t); for (const g of e.gestes) this.gestes.push({ ...g, t: t + g.quand }); t += e.dure; } this.fin = t;
      for (const g of this.gestes) {
        if (g.fait === 'pose') { const G = new T.Group(), P = g.poses.map(p => { const m = mod(p.f), h = new T.Group(); h.position.fromArray(p.o).multiplyScalar(K); m.quaternion.copy(ROT[p.r]); m.scale.setScalar(g.taille || 1); h.add(m); if (p.ecran) { const [x0, y0, x1, y1] = p.ecran, z = new T.Box3().setFromObject(N.modele(d.formes[p.f], p.f)).min.z, e = new T.Mesh(new T.PlaneGeometry((x1 - x0) * K, (y1 - y0) * K), new T.MeshBasicMaterial()); e.position.set((x0 + x1) / 2 * K, (y0 + y1) / 2 * K, z - .0006); e.rotation.y = Math.PI; e.visible = false; m.add(e); m.userData.ecran = e; } if (p.t) m.traverse(x => { if (x.name === 'vif') x.material = new T.MeshBasicMaterial({ color: p.t }); }); G.add(h); return { h, m, o: h.position.clone(), q: m.quaternion.clone() }; }); this.v.s.add(G); const bo = new T.Box3().setFromObject(G); this.obj[g.nom] = { G, P, g, bo, c: bo.getCenter(new T.Vector3()), s: bo.getSize(new T.Vector3()) }; }
        if (g.fait === 'passage') { const m = portail(g.monde, g.dechire, g.boule); m.position.fromArray(g.ou); m.scale.set(g.taille[0] * (g.dechire ? 1.35 : 1), g.taille[1], 1); this.v.s.add(m); this.obj[g.nom] = { porte: m, g, c: m.position.clone(), s: new T.Vector3(g.taille[0], g.taille[1], .1) }; }
        if (g.fait === 'jette') { g.m = mod(g.f); g.m.scale.setScalar(g.petit ? 1.0 : 1.7); this.v.s.add(g.m); }
        if (g.fait === 'eclats') { g.m = new T.Group(); const mt = new T.MeshBasicMaterial({ color: g.couleur }); for (let i = 0; i < 16; i++) { const x = new T.Mesh(new T.BoxGeometry(1, 1, 1), mt); g.m.add(x); } this.v.s.add(g.m); }
        if (g.fait === 'courant') { g.c = new T.CatmullRomCurve3(g.par.map(p => new T.Vector3(...p)), false, 'catmullrom', 0); g.m = new T.Group(); if (g.plein) { const l = g.c.getLength(), f = (r, o) => g.m.add(new T.Mesh(new T.TubeGeometry(g.c, 24, r, 8), new T.MeshBasicMaterial({ color: g.couleur || '#7df0ff', transparent: true, opacity: o, depthWrite: false, blending: T.AdditiveBlending }))); f(l * .006, 1); f(l * .02, .22); this.v.s.add(g.m); continue; } const mt = new T.SpriteMaterial({ map: aura(), color: g.couleur || '#7df0ff', transparent: true, depthWrite: false, depthTest: false, blending: T.AdditiveBlending }); for (let i = 0; i < 7; i++) g.m.add(new T.Sprite(mt)); this.v.s.add(g.m); }
        if (['clic', 'touche', 'mot'].includes(g.fait)) { g.e = el('div', 'signe ' + g.fait, this.calque); g.e.innerHTML = g.fait === 'clic' ? SOURIS(g.bouton) + (g.avec ? `<img src="${N.base}i/${g.avec.startsWith('minecraft:') ? 'mc-' + g.avec.slice(10) : g.avec.split(':')[1].replace(/_/g, '-')}.webp" alt="">` : '') : g.fait === 'touche' ? `<kbd>${g.texte}</kbd>` : ''; if (g.fait === 'mot') g.e.textContent = dit(g.texte); }
        if (g.fait === 'fleche') { g.m = new T.Group(); const mt = new T.MeshBasicMaterial({ color: '#f0803c', depthTest: false, transparent: true }), a = new T.Vector3(...g.de), b = new T.Vector3(...g.a), l = a.distanceTo(b), c = new T.Mesh(new T.ConeGeometry(l * .13, l * .3, 12), mt), t2 = new T.Mesh(new T.CylinderGeometry(l * .045, l * .045, l * .72, 8), mt); c.position.y = l * .85; t2.position.y = l * .36; g.m.add(c, t2); g.m.position.copy(a); g.m.quaternion.setFromUnitVectors(new T.Vector3(0, 1, 0), b.sub(a).normalize()); g.m.renderOrder = 9; this.v.s.add(g.m); }
        if (g.fait === 'entoure') { g.m = new T.LineSegments(new T.EdgesGeometry(new T.BoxGeometry(1, 1, 1)), new T.LineBasicMaterial({ color: g.couleur || '#f0803c', transparent: true, depthTest: false })); this.v.s.add(g.m); }
      }
      const S = this.d.sol, w = S.a[0] - S.de[0], p = S.a[1] - S.de[1], cx = (S.a[0] + S.de[0]) / 2, cz = (S.a[1] + S.de[1]) / 2, sol = new T.Mesh(new T.PlaneGeometry(w, p), new T.MeshBasicMaterial({ color: '#174a52' })); sol.rotation.x = -Math.PI / 2; sol.position.set(cx, -.004, cz); this.v.s.add(sol);
      const pas = this.d.vue.loin < 1.5 ? .125 : 1, l = [], c = [], a = new T.Color('#2f8a90'), b2 = new T.Color('#1f6169'); for (let i = 0; i <= Math.round(w / pas); i++) { const x = S.de[0] + i * pas, k = Number.isInteger(x) ? a : b2; l.push(x, -.002, S.de[1], x, -.002, S.a[1]); c.push(k.r, k.g, k.b, k.r, k.g, k.b); } for (let i = 0; i <= Math.round(p / pas); i++) { const z = S.de[1] + i * pas, k = Number.isInteger(z) ? a : b2; l.push(S.de[0], -.002, z, S.a[0], -.002, z); c.push(k.r, k.g, k.b, k.r, k.g, k.b); }
      const G = new T.BufferGeometry(); G.setAttribute('position', new T.Float32BufferAttribute(l, 3)); G.setAttribute('color', new T.Float32BufferAttribute(c, 3)); this.v.s.add(new T.LineSegments(G, new T.LineBasicMaterial({ vertexColors: true })));
      this.halos = {}; this.controles(); this.v.avance = dt => this.avancer(dt); this.v.avantDessin = () => this.signes(); this.mettre(0);
    }
    controles() {
      const b = el('div', 'commandes', this.b), bt = (c, n, s, f) => { const x = el('button', c, b); x.type = 'button'; x.title = n; x.setAttribute('aria-label', n); x.innerHTML = s; x.onclick = f; return x; }, I = d => `<svg viewBox="0 0 24 24" aria-hidden="true"><path d="${d}"/></svg>`;
      this.dire = el('p', 'dire', this.b); this.dire.setAttribute('aria-live', 'polite'); this.dire.style.setProperty('--n', Math.max(...this.d.etapes.map(e => dit(e.texte).length)));
      const av = bt('', 'Étape précédente', I('M17 5v14L8 12zM6 5h2v14H6z'), () => { const i = this.etape(this.q - .6); this.aller(i); }); this.jeu = bt('jeu', 'Pause', '', () => this.lire(!this.joue)); bt('', 'Étape suivante', I('M7 5v14l9-7zM16 5h2v14h-2z'), () => this.aller(Math.min(this.debuts.length - 1, this.etape(this.q) + 1)));
      const f = el('div', 'frise', b); this.d.etapes.forEach((e, i) => { const x = el('button', '', f); x.type = 'button'; x.style.flexGrow = e.dure; x.setAttribute('aria-label', `Étape ${i + 1}`); x.innerHTML = '<i></i>'; x.onclick = v => { const r = x.getBoundingClientRect(); this.q = this.debuts[i] + (v.detail ? Math.max(0, Math.min(.98, (v.clientX - r.left) / r.width)) : 0) * e.dure; this.v.dt = this.v.dh = 0; this.v.dz = 1; this.mettre(this.q); this.v.besoin = true; N.reveil(); }; }); this.frise = [...f.querySelectorAll('i')]; b.after(this.dire); this.cadre.after(b); this.b.insertBefore(this.dire, b); this.lire(this.joue);
    }
    lire(oui) { if (oui && this.q >= this.fin - .01) this.q = 0; this.joue = oui; this.jeu.innerHTML = `<svg viewBox="0 0 24 24" aria-hidden="true"><path d="${oui ? 'M7 5h4v14H7zM13 5h4v14h-4z' : 'M8 5v14l11-7z'}"/></svg>`; this.jeu.setAttribute('aria-label', oui ? 'Pause' : 'Lire'); this.v.besoin = true; N.reveil(); }
    etape(t) { let i = 0; while (i + 1 < this.debuts.length && this.debuts[i + 1] <= t + 1e-6) i++; return i; }
    aller(i) { this.q = this.debuts[Math.max(0, i)]; this.v.dt = this.v.dh = 0; this.v.dz = 1; this.mettre(this.q); this.v.besoin = true; N.reveil(); }
    avancer(dt) { if (!this.joue || document.hidden) return false; this.q += dt; if (this.q >= this.fin) { this.q = this.fin; this.lire(false); } this.mettre(this.q); return true; }
    /** Toute la scène à l'heure t, sans rien garder d'avant. */
    mettre(t) {
      const i = this.etape(t); if (i !== this.i) { this.i = i; this.dire.textContent = dit(this.d.etapes[i].texte); } this.frise.forEach((f, j) => f.style.transform = `scaleX(${part(t, this.debuts[j], this.d.etapes[j].dure)})`);
      const cam = { vers: [...this.d.vue.vers], loin: this.d.vue.loin, tour: this.d.vue.tour, haut: this.d.vue.haut }, E = {};
      for (const [n, o] of Object.entries(this.obj)) E[n] = { d: new T.Vector3(), rot: [], on: 0, vif: -1, dehors: null, anime: 0, lueur: null, ferme: 0 };
      for (const g of this.gestes) {
        if (t < g.t && !g.m && !g.e) continue; const k = part(t, g.t, g.en ?? .5), l = g.noms || (g.nom ? [g.nom] : []);
        if (g.fait === 'vue' && t >= g.t) { const e = doux(part(t, g.t, g.en || 1)); for (const c of ['loin', 'tour', 'haut']) if (c in g) cam[c] += (g[c] - cam[c]) * e; if (g.vers) cam.vers = cam.vers.map((v, j) => v + (g.vers[j] - v) * e); }
        else if (g.fait === 'bouge') l.forEach(n => E[n].d.add(new T.Vector3(...g.de).multiplyScalar(doux(k)))); else if (g.fait === 'tourne') l.forEach(n => E[n].rot.push([g, doux(k), E[n].d.clone()]));
        else if (g.fait === 'allume') l.forEach(n => { E[n].vif = g.un_par_un ? Math.floor((t - g.t) / g.un_par_un) : 1e9; E[n].lueur = g.lueur || E[n].lueur; E[n].tl = g.t; if (g.montre) E[n].montre = g; }); else if (g.fait === 'eteint') l.forEach(n => { E[n].vif = -1; E[n].lueur = E[n].montre = null; });
        else if (g.fait === 'anime') l.forEach(n => E[n].anime += Math.min(t - g.t, g.dure)); else if (g.fait === 'retire') l.forEach(n => E[n].dehors = [g, k]); else if (g.fait === 'ferme') l.forEach(n => E[n].ferme = k);
        else if (g.fait === 'jette') { const u = part(t, g.t, g.dure); g.m.visible = t >= g.t && u < 1; if (g.m.visible) { const P = g.par, n = P.length - 1, lg = P.slice(1).map((p, j) => Math.hypot(...p.map((v, q) => v - P[j][q]))), tot = lg.reduce((a, b) => a + b); let r = u * tot, j = 0; while (j < n - 1 && r > lg[j]) r -= lg[j++]; const f = Math.min(1, r / lg[j]); g.m.position.set(...P[j].map((v, q) => v + (P[j + 1][q] - v) * f)); g.m.rotation.y = t * (g.petit ? .6 : 2.4); } }
        else if (g.fait === 'eclats') { const u = part(t, g.t, g.dure); g.m.visible = t >= g.t && u < 1; if (g.m.visible) g.m.children.forEach((c, j) => { const f = (u * 2.2 + j * .13) % 1, a = j * 2.4, s = .03 * (1 - f); c.position.set(g.ou[0] + Math.cos(a) * f * .32, g.ou[1] + (Math.sin(a * 1.7) * .25 + .3) * f - f * f * .3, g.ou[2] - f * .12 * (j % 3)); c.scale.setScalar(s); c.rotation.set(a, f * 5, 0); }); }
        else if (g.fait === 'courant') { const u = part(t, g.t, g.dure); g.m.visible = t >= g.t && u < 1; if (g.m.visible && !g.plein) { const z = cam.loin * .05; g.m.children.forEach((c, j) => { const f = u * 1.5 - j * .07; c.visible = f > 0 && f < 1; if (c.visible) c.position.copy(g.c.getPointAt(f)); c.scale.setScalar(z * (1 - j * .08)); }); } }
        else if (g.fait === 'fleche') { const u = part(t, g.t, g.dure); g.m.visible = t >= g.t && u < 1; g.m.scale.setScalar(sort(u * 6) * (1 + .05 * Math.sin(t * 7))); g.m.children.forEach(c => c.material.opacity = Math.min(1, (1 - u) * 6)); }
        else if (g.fait === 'entoure') { const u = part(t, g.t, g.dure), o = this.obj[g.sur]; g.m.visible = t >= g.t && u < 1; g.u = u; g.o = o; }
        else if (g.e) { const u = part(t, g.t, g.dure || 1.1); g.vu = t >= g.t && u < 1; g.e.style.opacity = g.vu ? Math.min(1, u * 8, (1 - u) * 6) : 0; g.e.classList.toggle('appuie', g.vu && u > .3 && u < .6); }
      }
      for (const [n, o] of Object.entries(this.obj)) {
        const e = E[n], g = o.g, dt = t - g.t;
        if (o.porte) { const u = o.porte.material.uniforms, k = sort(part(t, g.t, g.en || 1)) * (1 - doux(e.ferme)); o.porte.visible = dt >= 0 && k > .001; u.uO.value = g.dechire ? k : k; u.uT.value = t; if (!g.dechire && !g.boule) o.porte.scale.set(g.taille[0], g.taille[1], 1); continue; }
        o.G.visible = dt >= 0 && !(e.dehors && e.dehors[1] >= 1); if (!o.G.visible) { o.lum && (o.lum.visible = false); continue; }
        const dir = new T.Vector3(...COTE[g.depuis || 'haut']), d0 = (g.loin ?? Math.max(.09, Math.min(.9, Math.max(o.s.x, o.s.y, o.s.z) * .9))), en = g.en ?? .55, out = new T.Vector3(); if (e.dehors) { const h = e.dehors[0]; out.set(...COTE[h.vers]).multiplyScalar((h.loin ?? .5) * part(t, h.t, h.en ?? .5) ** 2); }
        o.P.forEach((p, j) => { const k = part(dt, (g.un_par_un || 0) * j, en); p.h.visible = dt >= (g.un_par_un || 0) * j; p.h.position.copy(p.o).addScaledVector(dir, d0 * (1 - sort(k))).add(out); p.m.quaternion.copy(p.q); p.h.quaternion.identity();
          for (const [r, a, dec] of e.rot) { const ax = new T.Vector3(+(r.axe === 'x'), +(r.axe === 'y'), +(r.axe === 'z')), q = new T.Quaternion().setFromAxisAngle(ax, r.deg * Math.PI / 180 * a), pv = r.pivot ? new T.Vector3(...r.pivot) : o.c.clone(); p.h.position.sub(pv).applyQuaternion(q).add(pv); p.h.quaternion.premultiply(q); }
          p.h.position.add(e.d); N.allumer(p.m, j <= e.vif && e.vif >= 0); if (e.anime) N.tourner(p.m, e.anime * 6); });
        if (e.lueur && !o.lum) { o.lum = new T.Sprite(new T.SpriteMaterial({ map: aura(), transparent: true, depthWrite: false, depthTest: false, blending: T.AdditiveBlending })); this.v.s.add(o.lum); }
        if (o.lum) { o.lum.visible = !!e.lueur; if (e.lueur) { o.lum.material.color.set(e.lueur); o.lum.material.opacity = .42 * doux(part(t, e.tl, .4)); o.lum.position.copy(o.P[0].h.position); if (o.P.length > 1) o.lum.position.copy(o.c); o.lum.scale.setScalar(Math.max(o.s.x, o.s.y) * 2.6); } }
      }
      this.afficher(E, t);
      for (const g of this.gestes) if (g.fait === 'entoure' && g.m.visible) { const p = g.o.P[0].h.position.clone().sub(g.o.P[0].o).add(g.o.c); g.m.position.copy(p); g.m.scale.copy(g.o.s).multiplyScalar(1.05 + .04 * Math.sin(t * 6)); g.m.material.opacity = Math.min(1, g.u * 8, (1 - g.u) * 5); }
      this.v.c.set(...cam.vers); const lh = this.cadre.clientWidth / (this.cadre.clientHeight || 1) || 1.6; this.v.loin = cam.loin * (cam.loin < 2 ? 1 : 1.12) * Math.max(1, Math.min(1.4, 1.5 / lh));   // un cadre étroit (téléphone) recule d'autant : rien ne sort sur les côtés
      this.v.tour = cam.tour; this.v.haut = cam.haut;
    }
    /** Les matrices allumées qui montrent la même chose ne font qu'une image, comme dans le jeu. */
    afficher(E, t) {
      const l = []; let g = null; for (const [n, o] of Object.entries(this.obj)) (o.P || []).forEach((p, j) => { const e = p.m.userData.ecran; if (!e) return; e.visible = !!E[n].montre && j <= E[n].vif && o.G.visible; if (e.visible) { g = E[n].montre; l.push([p, e]); } }); if (!l.length) return;
      const cle = l.map(([, e]) => e.id).join(); if (cle !== this.mur) {
        this.mur = cle; const c = l.map(([p, e]) => { const q = p.q, v = p.o.clone().add(e.position.clone().applyQuaternion(q)); return [v.dot(new T.Vector3(-1, 0, 0).applyQuaternion(q)), v.dot(new T.Vector3(0, 1, 0).applyQuaternion(q)), e.geometry.parameters.width / 2, e.geometry.parameters.height / 2]; });
        const x0 = Math.min(...c.map(a => a[0] - a[2])), x1 = Math.max(...c.map(a => a[0] + a[2])), y0 = Math.min(...c.map(a => a[1] - a[3])), y1 = Math.max(...c.map(a => a[1] + a[3])), pas = c[0][2] / 32;
        this.toileMur?.dispose(); const k = document.createElement('canvas'); k.width = Math.min(512, Math.round((x1 - x0) / pas)); k.height = Math.min(512, Math.round((y1 - y0) / pas)); this.peau = k.getContext('2d'); this.toileMur = new T.CanvasTexture(k); this.toileMur.magFilter = T.NearestFilter; this.toileMur.generateMipmaps = false; this.toileMur.minFilter = T.LinearFilter;
        l.forEach(([, e], i) => { const [x, y, w, h] = c[i], u = (x - w - x0) / (x1 - x0), v = (x + w - x0) / (x1 - x0), b = (y - h - y0) / (y1 - y0), a = (y + h - y0) / (y1 - y0); e.geometry.setAttribute('uv', new T.Float32BufferAttribute([u, a, v, a, u, b, v, b], 2)); e.material.map = this.toileMur; e.material.needsUpdate = true; });
      }
      peindre(this.peau, this.peau.canvas.width, this.peau.canvas.height, g, t); this.toileMur.needsUpdate = true;
    }
    signes() {   // les signes à plat suivent leur objet
      this.cadre.querySelector('.toile'); const w = this.cadre.clientWidth, h = this.cadre.clientHeight, p = new T.Vector3(); this.v.cam.updateMatrixWorld();
      for (const o of Object.values(this.obj)) if (o.porte) o.porte.material.uniforms.uOeil.value.copy(this.v.cam.position);
      for (const g of this.gestes) { if (!g.e || !g.vu) continue; if (g.ou) p.fromArray(g.ou); else { const o = this.obj[g.sur]; p.copy(o.P[0].h.position).sub(o.P[0].o).add(o.c); if (g.fait !== 'clic') p.y += o.s.y / 2; } p.project(this.v.cam); g.e.style.transform = `translate(${((p.x + 1) / 2 * w).toFixed(1)}px,${((1 - p.y) / 2 * h).toFixed(1)}px)`; }
    }
    fermer() { this.v.fermer(); this.b.v = null; this.b.classList.remove('prete'); this.b.replaceChildren(); attente(this.b); }
  }
  N.Lecteur = Lecteur;
  const attente = b => { const p = el('p', 'scene-attente', b); p.textContent = 'La scène arrive…'; };
  const guet = new IntersectionObserver(l => l.forEach(async e => { const b = e.target; if (!e.isIntersecting || b.v || b.enCours) return; b.enCours = true; try { const d = await N.lire(`d/s/${b.dataset.scene}.json`); N.menage(b); b.lecteur = new Lecteur(b, structuredClone(d)); } catch (x) { console.warn(x); b.classList.add('ratee'); } b.enCours = false; }), { rootMargin: '60px' });
  document.querySelectorAll('[data-scene]').forEach(b => guet.observe(b));
})();
