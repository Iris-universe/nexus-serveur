/* Le moteur 3D du site : lit les formes tirées du mod, les pose, les fait tourner. Une unité = un mètre = un bloc. */
(() => {
  const K = 1 / 1024, base = document.body.dataset.base, V = document.body.dataset.v, T = THREE, cache = {}, tex = {};
  T.ColorManagement.enabled = false;   // les couleurs du mod telles quelles
  const calme = matchMedia('(prefers-reduced-motion: reduce)').matches;
  const lire = u => cache[u] ||= fetch(base + u + '?' + V).then(r => { if (!r.ok) throw Error(u + ' ' + r.status); return r.json(); });
  const demi = Math.PI / 2, X = new T.Vector3(1, 0, 0), Y = new T.Vector3(0, 1, 0), Z = new T.Vector3(0, 0, 1), q = (a, d) => new T.Quaternion().setFromAxisAngle(a, d);
  // Rot.java : bas, haut, nord, sud, ouest, est ; puis un quart de tour autour du côté regardé
  const ROT = [q(X, -demi), q(X, demi), q(X, 0), q(Y, 2 * demi), q(Y, demi), q(Y, -demi)].flatMap(b => [0, 1, 2, 3].map(t => b.clone().multiply(q(Z, t * demi))));
  const MAT = {
    plein: new T.MeshLambertMaterial({ vertexColors: true }), vif: new T.MeshBasicMaterial({ vertexColors: true }),
    image(t, vif) { const k = t + (vif ? '+' : ''); return tex[k] ||= (() => { const i = new T.TextureLoader().load(base + 't/' + t + '.png', () => moteur.reveil()); i.magFilter = T.NearestFilter; i.minFilter = T.LinearMipmapLinearFilter; i.anisotropy = 4; return new (vif ? T.MeshBasicMaterial : T.MeshLambertMaterial)({ map: i, alphaTest: .5, side: T.DoubleSide }); })(); }
  };
  function boites(l, eteint) {   // des boîtes colorées → une seule géométrie
    const P = [], N = [], C = [], c = new T.Color();
    for (const b of l) {
      c.set(b[6]); if (eteint) c.multiplyScalar(.34);
      for (let a = 0; a < 3; a++) for (const s of [0, 1]) {
        const u = (a + 1) % 3, w = (a + 2) % 3, pt = (i, j) => { const p = [0, 0, 0]; p[a] = b[a + 3 * s]; p[u] = b[u + 3 * i]; p[w] = b[w + 3 * j]; return p; };
        const f = s ? [pt(0, 0), pt(1, 0), pt(1, 1), pt(0, 0), pt(1, 1), pt(0, 1)] : [pt(0, 0), pt(1, 1), pt(1, 0), pt(0, 0), pt(0, 1), pt(1, 1)];
        for (const p of f) { P.push(p[0] * K, p[1] * K, p[2] * K); const n = [0, 0, 0]; n[a] = s ? 1 : -1; N.push(...n); C.push(c.r, c.g, c.b); }
      }
    }
    const g = new T.BufferGeometry(); g.setAttribute('position', new T.Float32BufferAttribute(P, 3)); g.setAttribute('normal', new T.Float32BufferAttribute(N, 3)); g.setAttribute('color', new T.Float32BufferAttribute(C, 3)); return g;
  }
  function maille(m) {
    const g = new T.BufferGeometry(), p = new Float32Array(m.p.length), c = new T.Color(m.c); for (let i = 0; i < p.length; i++) p[i] = m.p[i] / 10 * K;
    g.setAttribute('position', new T.BufferAttribute(p, 3)); if (m.u) g.setAttribute('uv', new T.Float32BufferAttribute(m.u, 2)); g.computeVertexNormals();
    if (!m.t) { const l = new Float32Array(p.length); for (let i = 0; i < l.length; i += 3) { l[i] = c.r; l[i + 1] = c.g; l[i + 2] = c.b; } g.setAttribute('color', new T.BufferAttribute(l, 3)); }
    return new T.Mesh(g, m.t ? MAT.image(m.t, m.e) : MAT.plein);
  }
  /** Une forme → un modèle qu'on peut copier. Ses parties : fixes, voyants (éteint, allumé), ce qui tourne. */
  const PAS_ROND = /patte|chenille|antenne-deployable|panneau-depliant|tete$|fraise$/;
  function modele(f, id = '') {
    const g = new T.Group(), par = { 0: [], 1: [], 3: [] }; for (const b of f.b) (par[b[7] === 1 ? 1 : b[7] === 3 && !PAS_ROND.test(id) ? 3 : 0]).push(b);
    if (par[0].length) g.add(new T.Mesh(boites(par[0]), MAT.plein));
    if (par[1].length) { const e = new T.Mesh(boites(par[1], true), MAT.plein), v = new T.Mesh(boites(par[1]), MAT.vif); e.name = 'eteint'; v.name = 'vif'; v.visible = false; g.add(e, v); }
    if (par[3].length) {   // l'axe est le côté le plus mince
      const m = new T.Mesh(boites(par[3]), MAT.plein); m.geometry.computeBoundingBox(); const b = m.geometry.boundingBox, c = b.getCenter(new T.Vector3()), s = b.getSize(new T.Vector3()); m.geometry.translate(-c.x, -c.y, -c.z); m.position.copy(c); m.name = 'tourne'; m.userData.axe = s.x <= s.y && s.x <= s.z ? 'x' : s.y <= s.z ? 'y' : 'z'; g.add(m);
    }
    if (f.m) { const n = new T.Group(); f.m.forEach(m => n.add(maille(m))); if (f.on) n.name = 'eteint'; g.add(n); }
    if (f.on) { const n = new T.Group(); f.on.forEach(m => { const x = maille(m); if (m.t) x.material = MAT.image(m.t, true); n.add(x); }); n.name = 'vif'; n.visible = false; g.add(n); }
    return g;
  }
  const allumer = (o, oui) => o.traverse(x => { if (x.name === 'vif') x.visible = oui; else if (x.name === 'eteint') x.visible = !oui; });
  const tourner = (o, a) => o.traverse(x => { if (x.name === 'tourne') x.rotation[x.userData.axe] = a; });
  function lumieres(s) { s.add(new T.HemisphereLight(0xf2f6ff, 0x4a5568, .82 * Math.PI)); const d = new T.DirectionalLight(0xfff4e2, .72 * Math.PI); d.position.set(-2.4, 4, -3); s.add(d); const e = new T.DirectionalLight(0xa9d8ff, .2 * Math.PI); e.position.set(3, 1.5, 2); s.add(e); }
  /** Le tapis de coupe sous chaque modèle : une grille qui dit la vraie taille. */
  function tapis(demi, pas, y, cx = 0, cz = 0) {
    const n = Math.ceil(demi / pas), p = [], c = [], a = new T.Color('#2f7f86'), b = new T.Color('#1f5b63');
    for (let i = -n; i <= n; i++) { const k = i % 5 ? b : a, d = n * pas, v = i * pas; p.push(cx + v, y, cz - d, cx + v, y, cz + d, cx - d, y, cz + v, cx + d, y, cz + v); for (let j = 0; j < 4; j++) c.push(k.r, k.g, k.b); }
    const g = new T.BufferGeometry(); g.setAttribute('position', new T.Float32BufferAttribute(p, 3)); g.setAttribute('color', new T.Float32BufferAttribute(c, 3)); return new T.LineSegments(g, new T.LineBasicMaterial({ vertexColors: true, transparent: true, opacity: .8 }));
  }
  /** Une vue : sa toile, sa caméra qui tourne au doigt, et des images seulement quand quelque chose bouge et se voit. */
  const vues = new Set();
  class Vue {
    constructor(boite, { zoom = true } = {}) {
      this.boite = boite; this.r = new T.WebGLRenderer({ antialias: true, alpha: true, powerPreference: 'low-power', stencil: true }); this.r.outputColorSpace = T.LinearSRGBColorSpace; this.toile = this.r.domElement; this.toile.className = 'toile'; this.toile.tabIndex = 0; this.toile.setAttribute('role', 'img'); boite.append(this.toile);
      this.s = new T.Scene(); this.cam = new T.PerspectiveCamera(32, 1, .01, 200); this.c = new T.Vector3(); this.loin = 1; this.tour = -35; this.haut = 24; this.dt = 0; this.dh = 0; this.dz = 1; this.besoin = true; this.vue = false; lumieres(this.s);
      const P = new Map(); let ecart = 0; const t = this.toile;
      t.addEventListener('pointerdown', e => { P.set(e.pointerId, [e.clientX, e.clientY]); t.setPointerCapture(e.pointerId); this.pris = true; this.boite.classList.add('pris'); });
      t.addEventListener('pointermove', e => {
        const a = P.get(e.pointerId); if (!a) return; const d = [e.clientX - a[0], e.clientY - a[1]]; P.set(e.pointerId, [e.clientX, e.clientY]);
        if (P.size === 1) { this.dt += d[0] * .5; if (e.pointerType === 'mouse' || this.tout) this.dh = Math.max(-70, Math.min(70, this.dh + d[1] * .4)); }
        else if (zoom) { const [u, v] = [...P.values()], k = Math.hypot(u[0] - v[0], u[1] - v[1]); if (ecart) this.dz = Math.max(.35, Math.min(2.5, this.dz * ecart / k)); ecart = k; } this.besoin = true;
      });
      const lache = e => { P.delete(e.pointerId); ecart = 0; }; t.addEventListener('pointerup', lache); t.addEventListener('pointercancel', lache);
      if (zoom) t.addEventListener('wheel', e => { if (!this.pris) return; e.preventDefault(); this.dz = Math.max(.35, Math.min(2.5, this.dz * Math.exp(e.deltaY * .001))); this.besoin = true; }, { passive: false });
      t.addEventListener('blur', () => this.pris = false);
      t.addEventListener('keydown', e => { const k = { ArrowLeft: [-8, 0], ArrowRight: [8, 0], ArrowUp: [0, 6], ArrowDown: [0, -6] }[e.key]; if (!k) return; e.preventDefault(); this.dt += k[0]; this.dh += k[1]; this.pris = true; this.besoin = true; });
      this.ro = new ResizeObserver(() => this.taille()); this.ro.observe(boite); this.io = new IntersectionObserver(l => { this.vue = l.at(-1).isIntersecting; this.besoin = true; if (this.vue) moteur.reveil(); /* la boucle a pu s'éteindre avant ce signal */ }, { rootMargin: '80px' }); this.io.observe(boite); this.taille(); vues.add(this); moteur.reveil();
    }
    taille() { const w = this.boite.clientWidth, h = this.boite.clientHeight; if (!w || !h) return; this.r.setPixelRatio(Math.min(devicePixelRatio || 1, 2)); this.r.setSize(w, h, false); this.cam.aspect = w / h; this.cam.updateProjectionMatrix(); this.besoin = true; }
    placer() {
      const e = Math.max(1, 1.25 / this.cam.aspect), h = Math.max(-80, Math.min(86, this.haut + this.dh)) * Math.PI / 180, t = (this.tour + this.dt) * Math.PI / 180, l = this.loin * this.dz * e;
      this.cam.near = l / 60; this.cam.far = l * 40; this.cam.updateProjectionMatrix(); this.cam.position.set(this.c.x + l * Math.sin(t) * Math.cos(h), this.c.y + l * Math.sin(h), this.c.z - l * Math.cos(t) * Math.cos(h)); this.cam.lookAt(this.c);
    }
    pas(dt) { const b = this.avance ? this.avance(dt) : false; if (!b && !this.besoin) return; this.besoin = false; this.placer(); this.avantDessin && this.avantDessin(); this.r.render(this.s, this.cam); this.n = (this.n || 0) + 1; if (this.n === 2) this.boite.classList.add('pret'); else if (this.n < 2) this.besoin = true; }
    fermer() { vues.delete(this); this.ro.disconnect(); this.io.disconnect(); this.s.traverse(o => o.geometry && o.geometry.dispose()); this.r.dispose(); this.r.forceContextLoss(); this.toile.remove(); }
    cadrer(g, marge = 1.12) { const b = new T.Box3().setFromObject(g), s = b.getBoundingSphere(new T.Sphere()); this.c.copy(s.center); this.loin = s.radius * marge / Math.sin(16 * Math.PI / 180); return b; }
  }
  let avant = 0, file = 0; const boucle = t => { const dt = Math.max(0, Math.min(.05, (t - avant) / 1000)); avant = t; let v = 0; for (const x of vues) if (x.vue) { v++; x.pas(dt); } file = v && !document.hidden ? requestAnimationFrame(boucle) : 0; };
  const moteur = window.Nexus3D = { T, K, ROT, MAT, lire, modele, allumer, tourner, tapis, Vue, vues, calme, base, reveil() { for (const x of vues) x.besoin = true; if (!file) { avant = performance.now(); file = requestAnimationFrame(boucle); } } };
  document.addEventListener('visibilitychange', () => moteur.reveil()); addEventListener('scroll', () => { if (!file) moteur.reveil(); }, { passive: true });
  // ---- une pièce ou une machine sur son tapis
  async function poser(boite) {
    const { vue: genre, nom } = boite.dataset, d = await lire(`d/${genre}/${nom}.json`), v = new Vue(boite); let a = 0, libre = !calme; const g = new T.Group(), sens = []; boite.v = v;
    if (genre === 'p') { const m = modele(d.f, nom); m.quaternion.copy(ROT[8]); g.add(m); }
    else { const M = {}; for (const p of d.poses) { const m = (M[p.f] ||= modele(d.formes[p.f], p.f)).clone(); m.position.fromArray(p.o).multiplyScalar(K); m.quaternion.copy(ROT[p.r]); if (p.t) m.traverse(x => { if (x.name === 'vif') x.material = new T.MeshBasicMaterial({ color: p.t }); }); g.add(m); sens.push(m); } }
    allumer(g, true); v.s.add(g); const b = v.cadrer(g), t = b.getSize(new T.Vector3()), max = Math.max(t.x, t.z), mm = max > 3 ? 512 : max > .8 ? 128 : max > .2 ? 32 : max > .06 ? 10 : 5, pas = mm * K, c = v.c.clone();
    v.s.add(tapis(Math.max(max * 1.1, pas * 6), pas, b.min.y - max * .002, c.x, c.z)); const regle = boite.querySelector('.regle'); if (regle) { regle.hidden = false; regle.textContent = `un carreau : ${mm} mm`; }
    v.toile.setAttribute('aria-label', boite.querySelector('.affiche')?.alt || '');
    if ('eclate' in boite.dataset && sens.length > 1) {
      const o = sens.map(m => m.position.clone()), r = document.createElement('label'); r.className = 'eclate'; r.innerHTML = '<span>Démonter</span><input type="range" min="0" max="1" step="0.01" value="0">'; boite.after(r);
      r.lastChild.oninput = e => { const k = +e.target.value; sens.forEach((m, i) => m.position.copy(o[i]).add(o[i].clone().sub(c).multiplyScalar(k * 1.6))); v.loin = v.l0 * (1 + k * .9); v.besoin = true; }; v.l0 = v.loin;
    }
    v.avance = dt => { if (v.pris) libre = false; if (libre) v.tour += dt * 14; a += dt * 3; tourner(g, a); return !calme; };
  }
  const guet = new IntersectionObserver(l => l.forEach(e => { if (e.isIntersecting && !e.target.v && !e.target.enCours) { const b = e.target; b.enCours = true; menage(b); poser(b).catch(x => { console.warn(x); b.classList.add('rate'); }).finally(() => b.enCours = false); } }), { rootMargin: '120px' });
  /** Un téléphone n'aime pas plus de quelques toiles 3D : la plus lointaine rend sa place et redevient une image. */
  function menage(sauf) { const l = [...vues].filter(v => v.boite !== sauf && !v.garde); if (l.length < 3) return; const y = v => Math.abs(v.boite.getBoundingClientRect().top - innerHeight / 2); const v = l.sort((a, b) => y(b) - y(a))[0]; const b = v.boite; b.quitte ? b.quitte() : v.fermer(); b.v = null; b.classList.remove('pret'); b.parentElement?.querySelector(':scope > .eclate')?.remove(); }
  moteur.menage = menage; document.querySelectorAll('[data-vue]').forEach(b => guet.observe(b));
})();
