// univers.js — les règles du monde, sans dessin (navigateur et node). Une case = une brique 1×1.
// Trois lois : 1) aucune brique ne naît ni ne disparaît  2) la gravité vient des cœurs  3) voler = jeter des briques.
(function (g) {
"use strict";
const COEUR = 31, G = 10, SOL = 13, LARGE = .35, HAUT = .8;
const COULEURS = ["#4b9f4a", "#237841", "#9b6a3f", "#d9bb7b", "#f4f4f4", "#9fc3e9", "#0a63b8", "#c91a09", "#f58a1f", "#f2cd37", "#6c6e68", "#1b1b22", "#e4adc8", "#36c5d6"];
const AXES = [[1, 0, 0], [-1, 0, 0], [0, 1, 0], [0, -1, 0], [0, 0, 1], [0, 0, -1]];
const cle = (x, y, z) => (x + 512) + (y + 512) * 1024 + (z + 512) * 1048576;
const pos = k => [k % 1024 - 512, Math.floor(k / 1024) % 1024 - 512, Math.floor(k / 1048576) - 512];
const alea = s => () => { s = s + 0x6D2B79F5 | 0; let t = Math.imul(s ^ s >>> 15, 1 | s); t = t + Math.imul(t ^ t >>> 7, 61 | t) ^ t; return ((t ^ t >>> 14) >>> 0) / 4294967296; };
const cheb = (a, b) => Math.max(Math.abs(a[0] - b[0]), Math.abs(a[1] - b[1]), Math.abs(a[2] - b[2]));
function axe(d) { const m = d.map(Math.abs), i = m[0] >= m[1] && m[0] >= m[2] ? 0 : m[1] >= m[2] ? 1 : 2; return i * 2 + (d[i] < 0 ? 1 : 0); }

class Univers {
  constructor(graine = 241) {
    this.graine = graine; this.m = new Map(); this.coeurs = []; this.vol = []; this.poche = new Array(32).fill(0);
    this.portails = []; this.dehors = []; this.visiteurs = new Map(); // voir « portails » plus bas
    this.ecoute = () => {}; this.bruit = () => {}; this.rnd = alea(graine);
    this.naitre();
    this.base = new Map(this.m); this.total = this.m.size;
    const c = this.planetes[0];
    this.j = { p: [c.c[0] + 1, c.c[1] + c.R + 5, c.c[2] + 5], v: [0, 0, 0], up: 2, sol: false, recharge: 0 };
  }
  // ---- cases
  lire(x, y, z) { return this.m.get(cle(x, y, z)); }
  mettre(x, y, z, c, u) { const k = cle(x, y, z); this.m.set(k, c | u << 5); if (c === COEUR) this.coeurs.push([x, y, z]); this.ecoute(x, y, z); }
  oter(x, y, z) {
    const k = cle(x, y, z), b = this.m.get(k); if (b === undefined) return -1;
    this.m.delete(k); const c = b & 31;
    if (c === COEUR) this.coeurs = this.coeurs.filter(h => h[0] !== x || h[1] !== y || h[2] !== z);
    this.ecoute(x, y, z); return c;
  }
  compte() { const n = p => p.reduce((a, b) => a + b, 0); let v = 0; for (const x of this.visiteurs.values()) v += n(x.poche); return this.m.size + this.vol.length + this.dehors.length + n(this.poche) + v; }
  sac(qui) { return qui === undefined ? this.poche : this.visiteurs.get(qui).poche; }
  // ---- gravité
  coeur(p) { let r = null, d = 1e9; for (const h of this.coeurs) { const e = cheb(p, h); if (e < d) { d = e; r = h; } } return r && { h: r, d }; }
  champ(p, up) {
    const n = this.coeur(p); if (!n) return [0, 0, 0];
    if (n.d <= SOL) { const a = AXES[up === undefined ? axe([p[0] - n.h[0], p[1] - n.h[1], p[2] - n.h[2]]) : up]; return [-a[0] * G, -a[1] * G, -a[2] * G]; }
    const d = [n.h[0] - p[0], n.h[1] - p[1], n.h[2] - p[2]], l = Math.hypot(...d), f = G * SOL * SOL / (l * l * l); return d.map(v => v * f);
  }
  tourner() { // le « haut » : l'axe dominant depuis le cœur le plus proche, avec une marge pour ne pas trembler sur une arête
    const j = this.j, n = this.coeur(j.p); if (!n) return;
    const d = j.p.map((v, i) => v - n.h[i]), u = axe(d); if (u === j.up) return;
    const a = AXES[j.up], ici = d[0] * a[0] + d[1] * a[1] + d[2] * a[2];
    if (Math.abs(d[u >> 1]) < ici + .6) return;
    const vieux = j.up; j.up = u; const b = AXES[u];
    for (let i = 0; i <= 12; i++) { const q = j.p.map((v, k) => v + b[k] * i * .15); if (!this.touche(q)) { j.p = q; return; } }
    j.up = vieux;
  }
  // ---- le joueur
  demi() { const d = [LARGE, LARGE, LARGE]; d[this.j.up >> 1] = HAUT; return d; }
  touche(p) {
    const d = this.demi(), a = p.map((v, i) => Math.round(v - d[i] + 1e-6)), b = p.map((v, i) => Math.round(v + d[i] - 1e-6));
    for (let x = a[0]; x <= b[0]; x++) for (let y = a[1]; y <= b[1]; y++) for (let z = a[2]; z <= b[2]; z++) if (this.m.has(cle(x, y, z))) return true;
    return false;
  }
  gene(x, y, z) { // un corps est là, ou l'ouverture d'un portail
    const c = [x, y, z], dans = (p, d) => c.every((v, i) => Math.abs(v - p[i]) < d[i] + .5 - 1e-6); if (dans(this.j.p, this.demi())) return true;
    for (const v of this.visiteurs.values()) if (v.p) { const d = [.3, .3, .3]; d[v.up >> 1] = .9; if (dans(v.p, d)) return true; }
    return this.portails.some(q => { const [a, h, n] = this.devant(q, c); return Math.abs(a) < 1.9 && h > 0 && h < 3 && Math.abs(n) < 1.1; });
  }
  // o : marche [x,y,z] (monde, norme ≤ 1), saut (vrai tant qu'on appuie), regard [x,y,z]
  pas(dt, o) {
    const j = this.j; this.tourner();
    const u = AXES[j.up], g = this.champ(j.p, j.up), n = this.coeur(j.p), pres = n && n.d <= SOL, dot = (a, b) => a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
    const mu = dot(o.marche, u), mar = o.marche.map((v, i) => v - u[i] * mu);
    for (let i = 0; i < 3; i++) j.v[i] += g[i] * dt;
    if (pres) { const k = 1 - Math.exp(-(j.sol ? 14 : 3) * dt), vu = dot(j.v, u); for (let i = 0; i < 3; i++) { const h = j.v[i] - u[i] * vu; j.v[i] += (mar[i] * 5.2 - h) * k; } }
    else for (let i = 0; i < 3; i++) j.v[i] += mar[i] * 1.5 * dt; // dans le vide, on nage à peine
    const saute = f => { const vu = dot(j.v, u); for (let i = 0; i < 3; i++) j.v[i] += u[i] * (f - vu); j.sol = false; j.air = 0; };
    j.recharge -= dt; j.air = (j.air || 0) + dt;
    if (o.saut && j.sol) { saute(5.6); j.recharge = .28; }
    else if (o.saut && j.recharge <= 0) { // loi 3
      const c = this.plusNombreuse(); j.recharge = .1;
      if (c >= 0) {
        let d = pres ? u.map((v, i) => v + mar[i] * .55) : o.regard.slice(); const l = Math.hypot(...d) || 1; d = d.map(v => v / l);
        for (let i = 0; i < 3; i++) j.v[i] += d[i] * 1.6;
        this.poche[c]--; this.vol.push({ c, p: j.p.map((v, i) => v - d[i] * .9), v: d.map((v, i) => j.v[i] - v * 14 + (this.rnd() - .5) * 3), t: 0 }); this.bruit("jet");
      }
    }
    const s = Math.hypot(...j.v); if (s > 30) j.v = j.v.map(v => v * 30 / s);
    const pasN = Math.max(1, Math.ceil(Math.hypot(...j.v) * dt / .3)); let mur = false; const etaitSol = j.sol; j.sol = false;
    for (let q = 0; q < pasN; q++) for (let i = 0; i < 3; i++) {
      const e = j.p.slice(); e[i] += j.v[i] * dt / pasN;
      if (!this.touche(e)) { j.p = e; continue; }
      const versBas = i === j.up >> 1 && j.v[i] * u[i] <= 0;
      if (versBas) { const f = -j.v[i] * u[i], d = HAUT; const c = Math.round(e[i] - u[i] * d); j.p[i] = c + u[i] * (.5 + d + 1e-3); if (this.touche(j.p)) j.p[i] = e[i] - j.v[i] * dt / pasN; j.sol = true; j.v[i] = 0; if (f > 12) { this.cratere(f); j.choc = 1; } }
      else { if (i !== j.up >> 1) mur = true; j.v[i] = 0; }
    }
    if (mur && etaitSol && j.sol && Math.hypot(...mar) > .3) { const e = j.p.map((v, i) => v + u[i] * 1.05 + mar[i] * .4); if (!this.touche(e)) saute(5.2); } // on monte une brique tout seul
    this.briques(dt);
  }
  plusNombreuse(qui) { const s = this.sac(qui); let r = -1, n = 0; for (let c = 0; c < 31; c++) if (s[c] > n) { n = s[c]; r = c; } return r; }
  cratere(f) {
    const u = AXES[this.j.up], o = this.j.p.map((v, i) => v - u[i] * 1.3), r = Math.min(2.6, 1.2 + (f - 12) * .12), c = o.map(Math.round);
    for (let x = -3; x <= 3; x++) for (let y = -3; y <= 3; y++) for (let z = -3; z <= 3; z++) {
      const q = [c[0] + x, c[1] + y, c[2] + z], d = q.map((v, i) => v - o[i]), b = this.lire(...q);
      if (b === undefined || (b & 31) === COEUR || Math.hypot(...d) > r) continue;
      const k = this.oter(...q); this.vol.push({ c: k, p: q, v: d.map((v, i) => v * 2.5 + u[i] * (5 + this.rnd() * 5) + (this.rnd() - .5) * 3), t: 0, libre: .25 });
    }
    this.bruit("choc");
  }
  // ---- portails : un trou de 3 × 3 vers un autre univers. Ce n'est pas une brique : il ne compte pas, et on n'en pose pas dedans.
  // Une brique qui sort n'est pas perdue : elle est « dehors », comptée, et le même portail la rend.
  devant(q, p) { const d = p.map((v, i) => v - q.p[i]), f = a => d[0] * a[0] + d[1] * a[1] + d[2] * a[2], u = AXES[q.up], n = AXES[q.n]; return [f([u[1] * n[2] - u[2] * n[1], u[2] * n[0] - u[0] * n[2], u[0] * n[1] - u[1] * n[0]]), f(u), f(n)]; }
  placer(i, faces) { // où tient un portail sur cette planète : de l'air devant et derrière, du sol plat dessous
    const pl = this.planetes[i], h = pl.c; let r = null, m = -1e9; if (this.lire(...h) === undefined || (this.lire(...h) & 31) !== COEUR) return null;
    const pris = (...c) => this.m.has(cle(...c));
    for (const u of faces || [2, 0, 4, 1, 5, 3]) { const U = AXES[u], x = (u >> 1) + 1, X = AXES[x % 3 * 2], Z = AXES[(x + 1) % 3 * 2], en = (a, b, k) => h.map((v, w) => v + X[w] * a + Z[w] * b + U[w] * k);
      const haut = new Map(), H = (a, b) => { const q = a * 99 + b; if (!haut.has(q)) { let k = 24; while (k > 0 && !pris(...en(a, b, k))) k--; haut.set(q, k); } return haut.get(q); }, B = pl.R;
      for (let a = -B; a <= B; a++) for (let b = -B; b <= B; b++) { const k = H(a, b); if (!k) continue; for (const [n, da, db] of [[0, 1, 0], [1, -1, 0], [2, 0, 1], [3, 0, -1]]) { let plat = 0, bon = true;
        for (let l = -1; l <= 1 && bon; l++) for (let f = -1; f <= 3; f++) { const t = H(a + da * f + db * l, b + db * f + da * l); if (t > k) { bon = false; break; } if (t === k) plat++; } if (!bon || plat < 11) continue;
        const loin = Math.hypot(a + da * 3, b + db * 3), s = plat * 2 - loin - (faces ? 0 : 6 * [2, 0, 4, 1, 5, 3].indexOf(u)); if (s > m) { m = s; r = { i, p: en(a, b, k + .5), up: u, n: axe(da ? X.map(v => v * da) : Z.map(v => v * db)) }; } } }
    }
    return r;
  }
  tient(q) { for (const a of [-1, 0, 1]) for (const k of [.5, 1.5, 2.5]) { const u = AXES[q.up], n = AXES[q.n], x = [u[1] * n[2] - u[2] * n[1], u[2] * n[0] - u[0] * n[2], u[0] * n[1] - u[1] * n[0]]; if (this.m.has(cle(...q.p.map((v, i) => Math.round(v + x[i] * a + u[i] * k))))) return false; } return true; }
  ouvrir(l) { // l : [{ i: planète, vers }] ; ceux qui ne tiennent plus changent de place
    const avant = this.portails; this.portails = []; for (const o of l) { const q = avant.find(q => q.i === o.i && this.tient(q)) || this.placer(o.i); if (q) this.portails.push({ ...q, vers: o.vers }); } return this.portails;
  }
  passe(a, b, dir) { // par quel portail va-t-on de a à b ? On n'entre que par devant.
    for (const q of this.portails) { const x = this.devant(q, a), y = this.devant(q, b); if (x[2] > 0 === y[2] > 0 || dir && x[2] < 0) continue; const t = x[2] / (x[2] - y[2]), l = x[0] + (y[0] - x[0]) * t, h = x[1] + (y[1] - x[1]) * t; if (Math.abs(l) < 1.5 && h > 0 && h < 3) return q; } return null;
  }
  revenir(dt) { for (let i = this.dehors.length - 1; i >= 0; i--) { const b = this.dehors[i]; if ((b.t -= dt) > 0) continue; this.dehors.splice(i, 1); this.rendre(b.c, this.portails.find(q => q.i === b.i)); } }
  rendre(c, q) { // elle revient, lancée vers nous ; plus de portail : elle tombe du ciel
    const r = () => this.rnd() - .5, u = q ? AXES[q.up] : AXES[2], n = q && AXES[q.n], p = q ? q.p.map((v, i) => v + u[i] * (1.5 + r()) + n[i] * .3) : [r() * 12, 22 + r() * 4, r() * 12]; this.vol.push({ c, p, v: q ? u.map((v, i) => n[i] * (5 + r() * 2) + v * 2.5 + r()) : [r(), 0, r()], t: 0, libre: .15 }); this.bruit("prend"); }
  // ---- les visiteurs, chez l'hôte (hote.js) : chacun sa poche
  arrive(qui, poche) { this.visiteurs.set(qui, { p: null, up: 2, poche: poche || new Array(32).fill(0) }); }
  part(qui) { const v = this.visiteurs.get(qui); if (!v) return; v.poche.forEach((n, c) => { while (n-- > 0) this.rendre(c); }); this.visiteurs.delete(qui); }
  jeter(qui, p, v) { const c = this.plusNombreuse(qui); if (c < 0) return false; this.sac(qui)[c]--; this.vol.push({ c, p, v, t: 0 }); return true; }
  // ---- les briques qui volent
  briques(dt) {
    if (this.dehors.length) this.revenir(dt);
    for (let i = this.vol.length - 1; i >= 0; i--) {
      const b = this.vol[i];
      if (b.but) { if (!this.trajet(b, dt)) continue; const c = this.vide(b.but, b.but); if (c) { this.vol.splice(i, 1); this.mettre(...c, b.c, this.sens(c)); if (this.rnd() < .04) this.bruit("clic"); } continue; }
      b.t += dt; const g = b.c === COEUR ? [0, 0, 0] : this.champ(b.p), l = Math.hypot(...b.p), fr = b.c === COEUR ? 1.2 : b.t > 5 ? .3 : 0;
      for (let k = 0; k < 3; k++) { b.v[k] += (g[k] - (l > 95 ? b.p[k] / l * 12 : 0) - b.v[k] * fr) * dt; }
      const s = Math.hypot(...b.v); if (s > 40) b.v = b.v.map(v => v * 40 / s);
      if (b.t > .8 && b.c !== COEUR && Math.hypot(...b.p.map((v, k) => v - this.j.p[k])) < 1.3) { this.poche[b.c]++; this.vol.splice(i, 1); this.bruit("prend"); continue; }
      if (b.t > .8 && b.c !== COEUR) { let pris = false; for (const v of this.visiteurs.values()) if (v.p && Math.hypot(...b.p.map((x, k) => x - v.p[k])) < 1.4) { v.poche[b.c]++; pris = true; break; } if (pris) { this.vol.splice(i, 1); continue; } }
      const n = Math.max(1, Math.ceil(s * dt / .4)); let pose = b.c === COEUR ? b.t > 1.2 : b.t > 3 && s < .3;
      let par = null;
      for (let q = 0; q < n && !pose; q++) {
        const e = b.p.map((v, k) => v + b.v[k] * dt / n);
        if (b.c !== COEUR && (par = this.passe(b.p, e, true))) break;
        if (!(b.libre > b.t) && this.m.has(cle(...e.map(Math.round)))) pose = true; else b.p = e;
      }
      if (par) { this.vol.splice(i, 1); const d = { c: b.c, i: par.i, t: 18 + this.rnd() * 8, p: b.p.slice(), v: b.v.slice() }; this.dehors.push(d); this.bruit("jet"); continue; }
      if (pose) { const c = this.vide(b.p.map(Math.round), b.p); if (c) { this.vol.splice(i, 1); this.mettre(...c, b.c, this.sens(c)); this.bruit("clic"); } }
    }
  }
  sens(c) { const n = this.coeur(c); return n ? axe(c.map((v, i) => v - n.h[i])) : 2; }
  vide(c, p) { // la case libre la plus proche (jamais dans le joueur)
    for (let r = 0; r < 12; r++) { let m = null, dm = 1e9;
      for (let x = -r; x <= r; x++) for (let y = -r; y <= r; y++) for (let z = -r; z <= r; z++) {
        if (Math.max(Math.abs(x), Math.abs(y), Math.abs(z)) !== r) continue; const q = [c[0] + x, c[1] + y, c[2] + z];
        if (this.m.has(cle(...q)) || this.gene(...q)) continue; const d = Math.hypot(...q.map((v, i) => v - p[i])); if (d < dm) { dm = d; m = q; } }
      if (m) return m; }
    return null;
  }
  // ---- gestes
  viser(o, d, max) { // première brique sur un rayon : {c, avant}
    const c = o.map(Math.round), s = d.map(Math.sign), dt = d.map(v => v ? Math.abs(1 / v) : 1e9), t = d.map((v, i) => v ? ((c[i] + s[i] * .5) - o[i]) / v : 1e9); let avant = null, l = 0;
    while (l <= max) { if (this.m.has(cle(...c))) return { c: c.slice(), avant, l }; avant = c.slice(); const i = t[0] < t[1] ? (t[0] < t[2] ? 0 : 2) : (t[1] < t[2] ? 1 : 2); l = t[i]; t[i] += dt[i]; c[i] += s[i]; }
    return null;
  }
  casser(c, qui) { const k = this.oter(...c); if (k < 0) return k; this.sac(qui)[k]++; this.bruit(k === COEUR ? "coeur" : "casse"); return k; }
  poser(c, k, qui) { const s = this.sac(qui); if (!c || !s[k] || this.m.has(cle(...c)) || this.gene(...c)) return false; s[k]--; this.mettre(...c, k, this.sens(c)); this.bruit("clic"); return true; }
  lancerCoeur(d) { if (!this.poche[COEUR]) return false; this.poche[COEUR]--; this.vol.push({ c: COEUR, p: this.j.p.map((v, i) => v + d[i]), v: d.map((v, i) => v * 12 + this.j.v[i] * .5), t: 0 }); this.bruit("coeur"); return true; }
  etoile() { for (const h of this.coeurs) { const p = this.coeurs.filter(k => cheb(h, k) <= 3); if (p.length >= 3) return h; } return null; }
  // ---- une planète devient un objet : ses briques à elle, pas une de plus
  planete(h) { // tout ce qui tient à ce cœur, et son anneau
    const l = []; for (const [k, b] of this.m) { if ((b & 31) === COEUR) continue; const p = pos(k), d = cheb(p, h); if (d > 26 || d > 14 && Math.min(...p.map((v, i) => Math.abs(v - h[i]))) > 2) continue; const n = this.coeur(p); if (n.h[0] === h[0] && n.h[1] === h[1] && n.h[2] === h[2]) l.push({ k, c: b & 31, u: b >> 5, p, d }); }
    return l;
  }
  choisirPlanete(regard) { // celle qu'il regarde, jamais celle où il se tient, plutôt au-dessus de l'horizon
    const ici = this.coeur(this.j.p), u = AXES[this.j.up]; let r = null, m = -9;
    for (const h of this.coeurs) { if (ici && ici.d <= SOL + 3 && ici.h === h) continue; const d = h.map((v, i) => v - this.j.p[i]), l = Math.hypot(...d), n = (a, b) => (a[0] * b[0] + a[1] * b[1] + a[2] * b[2]) / l, s = n(d, regard) + Math.min(0, n(d, u)) * 1.5; if (l < SOL + 13 || this.planete(h).length < 200) continue; if (s > m) { m = s; r = h; } }
    return r;
  }
  refaire(h, cases) { // cases : [[x, y, z, groupe?]] autour du cœur
    // il se présente de face au joueur, la tête en haut de son écran
    this.portails = this.portails.filter(q => cheb(this.planetes[q.i].c, h) !== 0); // il se rouvrira où il y a la place
    const S = this.planete(h), e = this.j.p.map((v, i) => v - h[i]), l = Math.hypot(...e) || 1, u = AXES[this.j.up], n = (a, b) => a[0] * b[0] + a[1] * b[1] + a[2] * b[2], ud = n(u, e) / l;
    const face = AXES[axe(e)], ecran = u.map((v, i) => v - ud * e[i] / l), tete = AXES.filter(a => !n(a, face)).reduce((a, b) => n(b, ecran) > n(a, ecran) + 1e-6 ? b : a), droite = [0, 1, 2].map(i => tete[(i + 1) % 3] * face[(i + 2) % 3] - tete[(i + 2) % 3] * face[(i + 1) % 3]);
    const vers = (x, y, z) => [0, 1, 2].map(i => h[i] + x * droite[i] + y * tete[i] + z * face[i]);
    const pris = new Set(S.map(b => b.k)), libre = (k, p) => (!this.m.has(k) || pris.has(k)) && cheb(p, h) <= 26 && this.coeur(p).h.every((v, i) => v === h[i]), vus = new Set([cle(...h)]), B = []; let large = 0;
    for (const c of cases) { const [x, y, z, g] = c, p = vers(x, y, z), k = cle(...p); if (B.length >= S.length || vus.has(k) || !libre(k, p)) continue; vus.add(k); B.push({ p, g, y }); if (Math.abs(y) < 2) large = Math.max(large, Math.hypot(x, z)); }
    for (const b of B) b.f = AXES.reduce((n, a) => n + (vus.has(cle(b.p[0] + a[0], b.p[1] + a[1], b.p[2] + a[2])) ? 0 : 1), 0);
    const reste = S.length - B.length, anneau = []; // ce qui dépasse tourne autour
    if (reste) { const r0 = Math.max(9, Math.ceil(large) + 3), e = reste > 1200 ? 2 : reste > 400 ? 1 : 0; let l = [];
      for (let w = 1; l.length < reste && w < 40; w++) { l = []; const H = r0 + w > 26 ? 12 : e; for (let y = -H; y <= H; y++) for (let x = -r0 - w; x <= r0 + w; x++) for (let z = -r0 - w; z <= r0 + w; z++) { const d = Math.hypot(x, z); if (d < r0 || d >= r0 + w) continue; const p = vers(x, y, z), k = cle(...p); if (!vus.has(k) && libre(k, p)) l.push([Math.atan2(z, x), p]); } }
      l.sort((a, b) => a[0] - b[0]); for (let i = 0; i < reste; i++) anneau.push({ p: l.length ? l[Math.floor(i * l.length / reste)][1] : h, f: 6, a: 1 }); }
    // les couleurs restent celles de la planète : la surface va en surface, par étages
    const C = new Array(32).fill(0); for (const b of S) C[b.c]++; const L = COULEURS.map(c => { const n = parseInt(c.slice(1), 16); return (n >> 16) * .3 + (n >> 8 & 255) * .6 + (n & 255) * .1; }), voulue = new Map();
    for (const [g, v] of [["k", -1], ["c", 1], ["o", 0]]) { const n = B.filter(b => b.g === g && b.f).length; if (!n) continue; let m = -1, s = -1e9; for (let c = 0; c < 31; c++) if (C[c] >= n) { const w = v ? v * L[c] : C[c]; if (w > s) { s = w; m = c; } } if (m >= 0) { voulue.set(g, m); C[m] -= n; } }
    const tas = new Map(), vieux = []; for (const [g, c] of voulue) { const n = B.filter(b => b.g === g && b.f).length; tas.set(g, { c, n, l: [] }); }
    S.sort((a, b) => b.d - a.d || a.c - b.c || b.p[1] - a.p[1]); for (const b of S) { const t = [...tas.values()].find(t => t.c === b.c && t.l.length < t.n); if (t) t.l.push(b); else vieux.push(b); }
    const suite = []; for (const b of B) { const t = b.f && tas.get(b.g); if (t) b.s = t.l.pop(); else suite.push(b); }
    suite.sort((a, b) => (b.f > 0) - (a.f > 0) || b.y - a.y); suite.push(...anneau); suite.forEach((b, i) => { b.s = vieux[i]; });
    let y0 = 1e9, y1 = -1e9; for (const b of B) { y0 = Math.min(y0, b.y); y1 = Math.max(y1, b.y); }
    for (const b of S) this.oter(...b.p);
    for (const b of [...B, ...anneau]) { const a = this.rnd() * 6.2832, z = this.rnd() * 2 - 1, w = Math.sqrt(1 - z * z), R = 15 + this.rnd() * 4; // de → nuage qui tourne → but, étage par étage
      this.vol.push({ c: b.s.c, u: b.s.u, p: b.s.p.slice(), v: [0, 0, 0], t: -this.rnd() * .5, de: b.s.p, coeur: h.slice(), nuage: [a, z * R, w * R], but: b.p, quand: 1.3 + (b.a ? 3.2 : (b.y - y0) / (y1 - y0 || 1) * 3) + this.rnd() * .3 }); }
    this.bruit("coeur"); return { briques: B.length, anneau: reste };
  }
  trajet(b, dt) { // vrai quand elle est arrivée
    b.t += dt; if (b.t <= 0) return false; const lisse = x => x * x * (3 - 2 * x), a = b.nuage[0] + b.t * .7, N = [b.coeur[0] + Math.cos(a) * b.nuage[2], b.coeur[1] + b.nuage[1], b.coeur[2] + Math.sin(a) * b.nuage[2]], x = lisse(Math.min(1, b.t / 1.1)), y = lisse(Math.max(0, Math.min(1, (b.t - b.quand) / .8)));
    b.p = b.p.map((v, i) => (b.de[i] + (N[i] - b.de[i]) * x) * (1 - y) + b.but[i] * y); return y >= 1;
  }
  // ---- naissance
  naitre() {
    const P = (nom, c, R, f) => ({ nom, c, R, f }), r = this.rnd;
    this.planetes = [
      P("pré", [0, 0, 0], 7, (h, d) => h === d ? 0 : h > d - 2 ? 2 : 10), P("dune", [36, 6, 8], 6, (h, d) => h > d - 3 ? 3 : 8),
      P("glace", [-10, 34, -14], 6, (h, d) => h === d ? 4 : h > d - 3 ? 5 : 6), P("braise", [8, -12, 38], 6, (h, d) => h > d - 1 ? 11 : h > d - 3 ? 7 : 8),
      P("bonbon", [-34, -8, 10], 5, () => [12, 9, 13, 7, 4, 0][r() * 6 | 0]), P("cubion", [22, 26, -34], 4, () => 11)];
    for (const q of this.planetes) {
      const [X, Y, Z] = q.c, R = q.R, s = r() * 99, bosse = (a, b, u) => { const e = Math.min(R - Math.abs(a), R - Math.abs(b), 3) / 3; const v = Math.sin(a * .7 + s + u * 2.1) * Math.cos(b * .6 - s + u) + Math.sin((a + b) * .35 + u); return Math.max(0, Math.round((v + .5) * e * 1.3)); };
      for (let x = -R; x <= R; x++) for (let y = -R; y <= R; y++) for (let z = -R; z <= R; z++) {
        if (!x && !y && !z) { this.mettre(X, Y, Z, COEUR, 2); continue; }
        const h = Math.max(Math.abs(x), Math.abs(y), Math.abs(z)); let c = q.f(h, R);
        if (q.nom === "cubion" && h === R && [x, y, z].filter(v => Math.abs(v) === R).length > 1) c = 13;
        this.mettre(X + x, Y + y, Z + z, c, axe([x, y, z]));
      }
      const sur = (u, a, b, h, c) => { const n = AXES[u], i = u >> 1, t = [0, 0, 0]; t[(i + 1) % 3] = a; t[(i + 2) % 3] = b; const k = [0, 1, 2].map(w => q.c[w] + t[w] + n[w] * (R + h)); if (this.lire(...k) === undefined) this.mettre(...k, c, u); };
      for (let u = 0; u < 6; u++) {
        const H = (a, b) => q.nom === "cubion" ? 0 : bosse(a, b, u);
        const maison = q.nom === "pré" && u === 2;
        for (let a = -R; a <= R; a++) for (let b = -R; b <= R; b++) { const h = maison && Math.abs(a) < 7 && Math.abs(b) < 7 ? 0 : H(a, b); for (let k = 1; k <= h; k++) sur(u, a, b, k, k === h ? q.f(R, R) : q.f(R - 1, R)); }
        const arbre = (a, b, t, f) => { const h = maison ? 0 : H(a, b); for (let k = 1; k <= t; k++) sur(u, a, b, h + k, 2); for (let x = -1; x <= 1; x++) for (let y = -1; y <= 1; y++) for (let k = 0; k < 2; k++) if (Math.abs(x) + Math.abs(y) + k < 3) sur(u, a + x, b + y, h + t + k, f); sur(u, a, b, h + t + 2, f); };
        if (maison) {
          for (let a = -5; a <= -1; a++) for (let b = -5; b <= -1; b++) for (let k = 1; k <= 3; k++) { const mur = a === -5 || a === -1 || b === -5 || b === -1; if (mur && !(a === -1 && b === -3 && k < 3) && !(b === -1 && a === -3 && k === 2)) sur(u, a, b, k, (a + b + k) % 2 ? 4 : 9); }
          for (let k = 0; k < 3; k++) for (let a = -5 + k; a <= -1 - k; a++) for (let b = -5 + k; b <= -1 - k; b++) sur(u, a, b, 4 + k, 7);
          arbre(5, -4, 3, 1); arbre(-4, 4, 4, 1);
        } else if (q.nom === "pré") for (let i = 0; i < 3; i++) arbre((r() * 9 | 0) - 4, (r() * 9 | 0) - 4, 3 + (r() * 2 | 0), i ? 1 : 0);
        else if (q.nom === "dune" && u % 2 === 0) for (let k = 0; k < 4; k++) for (let a = -3 + k; a <= 3 - k; a++) for (let b = -3 + k; b <= 3 - k; b++) sur(u, a, b, 1 + k, k === 3 ? 9 : 3);
        else if (q.nom === "glace") for (let i = 0; i < 4; i++) { const a = (r() * 9 | 0) - 4, b = (r() * 9 | 0) - 4, t = 2 + (r() * 4 | 0), h = H(a, b); for (let k = 1; k <= t; k++) sur(u, a, b, h + k, 5); }
        else if (q.nom === "braise") for (let i = 0; i < 9; i++) { const a = (r() * 11 | 0) - 5, b = (r() * 11 | 0) - 5; sur(u, a, b, H(a, b) + 1, i % 2 ? 8 : 7); }
        else if (q.nom === "bonbon") { arbre(0, 0, 3, 12); sur(u, 3, 3, H(3, 3) + 1, 9); }
      }
    }
  }
  // ---- garder : seulement ce qui a changé
  exporter() {
    const d = []; for (const [k, b] of this.m) if (this.base.get(k) !== b) d.push(k, b); for (const k of this.base.keys()) if (!this.m.has(k)) d.push(k, -1);
    return JSON.stringify({ v: 1, g: this.graine, d, poche: this.poche, vol: this.vol, dehors: this.dehors, j: this.j });
  }
  static importer(t) {
    const s = JSON.parse(t), U = new Univers(s.g); if (s.v !== 1) throw Error("version");
    for (let i = 0; i < s.d.length; i += 2) if (s.d[i + 1] < 0) U.m.delete(s.d[i]); else U.m.set(s.d[i], s.d[i + 1]);
    U.poche = s.poche; U.vol = s.vol; U.dehors = s.dehors || []; U.j = s.j; U.coeurs = []; for (const [k, b] of U.m) if ((b & 31) === COEUR) U.coeurs.push(pos(k));
    if (U.compte() !== U.total) throw Error("il manque des briques"); return U;
  }
}
const M = { Univers, COEUR, COULEURS, AXES, cle, pos, axe, cheb, SOL };
if (typeof module !== "undefined") module.exports = M; else g.U = M;
})(typeof self !== "undefined" ? self : this);
