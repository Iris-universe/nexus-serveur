// hote.js — tient les trois lois pour src/main.rs : le même univers.js que le jeu, sans joueur à lui. Une ligne JSON par message, dans les deux sens.
// reçu : entre {q, cle} · sort {q} · place {l: [[q, x, y, z, haut]]} · casser {q, c} · poser {q, c} · jet {q, p, v}
// dit  : tout {l: [x, y, z, brique…], total, porte} · m {l: [x, y, z, brique ou -1…]} · vol {l: [[n°, couleur, x, y, z]…]} · poche {q, n} · compte {n, total, dehors}
"use strict";
const { Univers, COEUR } = require("./univers.js"), fs = require("fs"), F = process.argv[2], GARDE = +(process.env.GARDE || 600) * 1000;
const dire = o => process.stdout.write(JSON.stringify(o) + "\n"); let W;
try { W = Univers.importer(fs.readFileSync(F, "utf8")); } catch (e) { if (F && fs.existsSync(F)) { fs.renameSync(F, F + ".illisible"); console.error("sauvegarde illisible, mise de côté : " + e.message); } W = new Univers(); }
W.j.p = [900, 900, 900]; W.j.v = [0, 0, 0]; // l'hôte ne joue pas
W.poche.forEach((n, c) => { while (n-- > 0) W.rendre(c); }); W.poche.fill(0); // ce que des visiteurs avaient en poche quand on s'est arrêté
const cles = new Map(), attente = new Map(), numero = new WeakMap(); let suivant = 1, change = [], sale = false, vides = 0;
W.ecoute = (x, y, z) => { const b = W.lire(x, y, z); change.push(x, y, z, b === undefined ? -1 : b); sale = true; };
const porte = W.placer(0, [2]) || { p: [0, 7.5, 0], up: 2, n: 4 }; W.portails = [{ ...porte, i: 0 }];
{ const l = []; for (const [k, b] of W.m) l.push(k % 1024 - 512, Math.floor(k / 1024) % 1024 - 512, Math.floor(k / 1048576) - 512, b); dire({ t: "tout", l, total: W.total, porte }); }
const poche = q => { const v = W.visiteurs.get(q); if (v) dire({ t: "poche", q, n: v.poche }); };
const garder = () => { if (!F || !sale) return; sale = false; const vraie = W.poche; W.poche = vraie.slice(); for (const v of W.visiteurs.values()) v.poche.forEach((n, c) => { W.poche[c] += n; }); const s = W.exporter(); W.poche = vraie; try { fs.writeFileSync(F + ".neuf", s); fs.renameSync(F + ".neuf", F); } catch (e) { console.error("pas pu garder : " + e.message); } };
const G = {
  // sa poche l'attend, s'il revient vite : il est parti avec, elle reste comptée
  entre({ q, cle }) { const a = cle && attente.get(cle); let p; if (a) { clearTimeout(a.t); attente.delete(cle); p = W.sac(a.q); W.visiteurs.delete(a.q); } W.arrive(q, p); cles.set(q, cle); poche(q); },
  sort({ q }) { const v = W.visiteurs.get(q), cle = cles.get(q); if (!v) return; cles.delete(q); sale = true; v.p = null; if (!cle || !v.poche.some(Boolean)) return W.part(q); const a = "a" + q + ":" + Date.now(); W.visiteurs.delete(q); W.visiteurs.set(a, v); attente.set(cle, { q: a, t: setTimeout(() => { attente.delete(cle); W.part(a); }, GARDE) }); },
  place({ l }) { for (const [q, x, y, z, up] of l) { const v = W.visiteurs.get(q); if (v) { v.p = [x, y, z]; v.up = up; } } },
  casser({ q, c }) { const b = W.lire(...c); if (b === undefined || (b & 31) === COEUR || !W.visiteurs.has(q)) return; W.casser(c, q); poche(q); }, // un cœur tient bon : sans lui, plus de sol pour les autres
  poser({ q, c }) { if (W.visiteurs.has(q)) { W.poser(c, W.plusNombreuse(q), q); poche(q); } },
  jet({ q, p, v }) { if (W.visiteurs.has(q)) { W.jeter(q, p, v); poche(q); } },
};
let reste = ""; process.stdin.setEncoding("utf8"); process.stdin.on("data", d => { const l = (reste + d).split("\n"); reste = l.pop(); for (const x of l) if (x) { try { const o = JSON.parse(x); if (Object.hasOwn(G, o.t)) G[o.t](o); } catch (e) { console.error(e); } } });
const fin = () => { garder(); process.exit(0); }; process.stdin.on("end", fin); process.on("SIGTERM", fin); process.on("SIGINT", () => {});
let avant = Date.now(), n = 0; const sacs = new Map();
setInterval(() => {
  const t = Date.now(); let dt = Math.min(.25, (t - avant) / 1000); avant = t; for (; dt > 0; dt -= 1 / 60) W.briques(Math.min(dt, 1 / 60)); n++;
  if (change.length) { dire({ t: "m", l: change }); change = []; }
  if (W.vol.length || vides < 3) { vides = W.vol.length ? 0 : vides + 1; dire({ t: "vol", l: W.vol.map(b => { if (!numero.has(b)) { numero.set(b, suivant); suivant = suivant % 60000 + 1; } return [numero.get(b), b.c, ...b.p.map(v => Math.round(v * 1000) / 1000)]; }) }); }
  for (const [q, v] of W.visiteurs) { const s = v.poche.join(); if (sacs.get(q) !== s) { sacs.set(q, s); poche(q); } } if (n % 200 === 0) for (const q of sacs.keys()) if (!W.visiteurs.has(q)) sacs.delete(q);
  if (n % 20 === 0) { const c = W.compte(); dire({ t: "compte", n: c, total: W.total, dehors: W.dehors.length }); if (c !== W.total) console.error("IL MANQUE DES BRIQUES : " + c); } if (n % 1200 === 0) garder();
}, 50);
