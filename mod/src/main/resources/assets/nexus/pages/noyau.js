// Une page 3D du web vue par une porte du nexus (docs/PAGES.md). Ce noyau est le même pour tous les sites ; ce qui est propre à un site est dans ID.js, ou dans la page elle-même (window.NEXUS_PAGE).
// Le jeu dit où est l'œil (NX.o), la page dessine, et chaque image porte dans son coin le numéro de l'œil qui l'a faite : le jeu la remet à la bonne place même si elle arrive en retard.
(() => { "use strict"; if (window.NX) return;
const DIRE = (t, o) => console.log("nexus:" + JSON.stringify({ t, ...o })), doux = x => { x = Math.min(1, Math.max(0, x)); return x * x * (3 - 2 * x); };
const norme = v => { const l = Math.hypot(...v) || 1; return v.map(x => x / l); }, mel = (a, b, k) => a.map((x, i) => x + (b[i] - x) * k);
let S = null, joue = false, oeil = null, k = 0, veut = null, posee = -1, calme = 0, t0 = performance.now(), avant = t0, mort = false, accroc = t0, branchee = t0, dite = false;
const c = document.createElement("canvas"); c.width = 32; c.height = 1; c.id = "nexus-coin"; c.style.cssText = "position:fixed;left:0;bottom:0;width:128px;height:4px;z-index:2147483647;image-rendering:pixelated;pointer-events:none;display:block!important"; const g = c.getContext("2d", { alpha: false }), px = g.createImageData(32, 1); px.data.fill(255);
const coin = (n, k, voyage, e) => { let b = 0; const met = (v, l) => { for (let i = l - 1; i >= 0; i--) { const x = v >> i & 1 ? 255 : 0; px.data[b * 4] = px.data[b * 4 + 1] = px.data[b * 4 + 2] = x; b++; } }; met(0xB2, 8); met(n & 4095, 12); met(Math.round(k * 63), 6); met(voyage ? 1 : 0, 1); met(e & 31, 5); g.putImageData(px, 0, 0); };
const fin = m => { if (!mort) { mort = true; DIRE("non", { mot: m }); } };
/** Juste avant que la page dessine. siens : sa propre caméra {pos, dir, haut, champ}. Rend celle qu'elle doit prendre, ou null : la sienne. */
const image = siens => {
    const t = performance.now(), dt = Math.min(.1, (t - avant) / 1000); if (t - avant > 120) accroc = t; avant = t; if (mort) return null;
    // elle finit de se préparer par à-coups : la porte s'ouvre quand ses images se suivent bien
    if (!dite && (t - accroc > 1500 || t - branchee > 12000)) { dite = true; posee = -1; DIRE("pret", { etages: S.etages, jeu: !!S.jeu, plus: !!(S.D && S.D.plus) }); }
    const z = S.etage(), n = S.etages.length, r = ((Math.round(z) % n) + n) % n, ici = Math.abs(z - Math.round(z)) < .004; calme = ici ? calme + dt : 0; const pose = calme > .12;
    if (dite && pose && posee != r) { posee = r; DIRE("etage", { n: r }); } if (!pose) posee = -1;
    // la page mène pendant un zoom ; à l'arrivée, elle rend la main dès que le jeu dit où est l'œil à cet étage-là
    const libre = pose && !joue && oeil && oeil.e == r; k = Math.min(1, Math.max(0, k + (libre ? dt / .7 : -dt / .35))); const q = doux(k); coin(oeil ? oeil.n : 0, q, !pose, r); if (!oeil || q <= 0) return null; if (q >= 1 || !siens) return oeil;
    return { pos: mel(siens.pos, oeil.pos, q), dir: norme(mel(norme(siens.dir), oeil.dir, q)), haut: norme(mel(norme(siens.haut), oeil.haut, q)), champ: siens.champ + (oeil.champ - siens.champ) * q };
};
window.NX = {
    /** n : le numéro de cet œil ; e : l'étage où le jeu nous croit ; x… : mètres ; champ : degrés, de bas en haut ; vite : déjà en place (une porte, sans fondu) ; porte : [x, z, dx, dz], un point de son plan et sa largeur : ce qui est entre elle et l'œil n'est pas à voir. */
    o(n, e, x, y, z, dx, dy, dz, hx, hy, hz, champ, vite, porte) { oeil = { porte, n, e, pos: [x, y, z], dir: [dx, dy, dz], haut: [hx, hy, hz], champ }; if (vite && posee == e) k = 1; },
    zoomer(d) { if (S && !mort) S.zoomer(d); }, aller(n) { if (S && !mort) S.aller(n); },
    /** Un lieu où l'on joue (ploxion.js) : sa caméra, ses touches et sa souris, le temps de la partie. */
    jouer(oui) { if (!S || mort || !S.jouer) return; joue = oui; S.jouer(oui); }, touche(b, c, t) { if (joue) S.touche(b, c, t); }, bouge(x, y) { if (joue) S.bouge(x, y); }, bouton(n, b) { if (joue) S.bouton(n, b); }, roule(d) { if (joue) S.roule(d); },
    plus(d) { const m = S && !mort && S.plus && S.plus(d); if (m) DIRE("plus", { mot: m }); },
    etat: () => ({ joue,  k, posee, mort, z: S && S.etage() })
};
const chercher = () => { if (mort) return; S = S || window.NEXUS_PAGE || null; let p = false; try { p = S ? S.pret() : performance.now() - t0 > 8000 ? "La page a changé" : false; } catch (e) { p = "La page a changé"; } if (typeof p == "string") return fin(p); if (!p) { if (performance.now() - t0 > 45000) return fin("La page ne démarre pas"); return void setTimeout(chercher, 100); }
    try { document.body.append(c); branchee = accroc = avant = performance.now(); S.brancher(image); if (S.depart != null) S.aller(S.depart); } catch (e) { fin("La page a changé"); } };
addEventListener("webglcontextlost", () => fin("La carte graphique a lâché la page"), true); chercher();
})();
