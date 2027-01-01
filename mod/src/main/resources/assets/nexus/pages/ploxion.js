// N'importe quel ploxion en Three.js comme lieu d'un univers (docs/LIEUX.md). Le même fichier pour tous : ce qui est propre à un ploxion tient dans sa déclaration, des données (manifest.lieu).
// Rien du ploxion n'est copié ni réécrit : on prend la main sur sa caméra au moment où il dessine, et on la lui rend juste après.
window.NEXUS_PAGE = window.NEXUS_PAGE || (() => { "use strict";
const ici = location.pathname.split("/").pop(), lu = () => { const a = (window.jOSApps || {})[ici]; const l = a && a.manifest && a.manifest.lieu; return l ? { nom: a.manifest.name, ...l } : null; };
let D = lu() || window.NEXUS_LIEU || null; const H = () => D && D.haut == "z", G = () => document.getElementById("nexus-coin");
// nexus : y vers le haut ; un monde où z monte se tourne d'un quart
const vers = v => H() ? [v[0], -v[2], v[1]] : v, de = v => H() ? [v[0], v[2], -v[1]] : v;
let toile = null, scene = null, garde = null, image = null, T = null, cherche = false, trop = 0, joue = false, lance = false, vu = 0, fps = 0;
const aire = c => { const r = c && c.isConnected ? c.getBoundingClientRect() : { width: 0, height: 0 }; return r.width * r.height; };
// --- la caméra -----------------------------------------------------------------------------------------------------------------------
const M = ["matrixWorld", "matrixWorldInverse", "projectionMatrix", "projectionMatrixInverse"]; let quand = -1, oeil = null;
const poser = (c, o) => {
    const z = vers(o.dir).map(x => -x), h = vers(o.haut), p = vers(o.pos); let x = [h[1] * z[2] - h[2] * z[1], h[2] * z[0] - h[0] * z[2], h[0] * z[1] - h[1] * z[0]]; const l = Math.hypot(...x) || 1; x = x.map(v => v / l); const y = [z[1] * x[2] - z[2] * x[1], z[2] * x[0] - z[0] * x[2], z[0] * x[1] - z[1] * x[0]], dot = (a, b) => a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
    c.matrixWorld.fromArray([...x, 0, ...y, 0, ...z, 0, ...p, 1]); c.matrixWorldInverse.fromArray([x[0], y[0], z[0], 0, x[1], y[1], z[1], 0, x[2], y[2], z[2], 0, -dot(x, p), -dot(y, p), -dot(z, p), 1]);
    const n = Math.min(c.near, .05 * (D && D.echelle || 1)), f = c.far, t = 1 / Math.tan(o.champ * Math.PI / 360), a = toile.clientWidth / Math.max(1, toile.clientHeight), q = (f + n) / (n - f), w = 2 * f * n / (n - f); c.projectionMatrix.fromArray([t / a, 0, 0, 0, 0, t, 0, 0, 0, 0, q, -1, 0, 0, w, 0]); const P = c.projectionMatrix.elements; if (o.porte) couper(P, o, x, y, z, t / a, t, q, w); c.projectionMatrixInverse.copy(c.projectionMatrix).invert();
};
/** Par une porte, l'œil est derrière l'arrivée, souvent dans un mur : le plan proche devient celui de la porte (Lengyel, « oblique view frustum »). Rien à demander aux matières de la page. */
const couper = (P, o, x, y, z, px, py, q, w) => {
    const [cx, cz, dx, dz] = o.porte; let n = [-dz, 0, dx], d = n[0] * (cx - o.pos[0]) + n[2] * (cz - o.pos[2]); if (d < 0) { n = n.map(v => -v); d = -d; } d -= .06 * (D && D.echelle || 1); if (d < .02) return; n = vers(n);
    const s = [x, y, z].map(v => v[0] * n[0] + v[1] * n[1] + v[2] * n[2]), v = [Math.sign(s[0]) / px, Math.sign(s[1]) / py, -1, (1 + q) / w], e = s[0] * v[0] + s[1] * v[1] + s[2] * v[2] - d * v[3]; if (!(e > 1e-9)) return;
    P[2] = s[0] * 2 / e; P[6] = s[1] * 2 / e; P[10] = s[2] * 2 / e + 1; P[14] = -d * 2 / e;
};
function avant(r, s, c) {
    if (!c || !c.isPerspectiveCamera || Math.abs(c.fov) == 90 && c.aspect == 1 || D && D.toile && !r.domElement.matches(D.toile)) return; if (r.domElement !== toile) { if (image || aire(r.domElement) <= aire(toile)) return; toile = r.domElement; } vu = performance.now(); scene = s; NEXUS_PAGE.camera = c; if (!image) return;
    if (vu - quand > 1) { const e = c.matrixWorld.elements; oeil = image({ pos: de([e[12], e[13], e[14]]), dir: de([-e[8], -e[9], -e[10]]), haut: de([e[4], e[5], e[6]]), champ: c.fov }); quand = vu; if (oeil && !joue) document.dispatchEvent(new CustomEvent("nexus:oeil", { detail: { pos: vers(oeil.pos), dir: vers(oeil.dir) } })); }
    if (oeil) { garde = [c, M.map(m => c[m].toArray())]; poser(c, oeil); }
}
function apres(r, s, c) { if (garde && garde[0] === c) { M.forEach((m, i) => c[m].fromArray(garde[1][i])); garde = null; } quand = performance.now(); }
/** Le Three.js de la page, quel qu'il soit : global, ou le module qu'elle a chargé (le même fichier rend la même instance). */
const trouver = async () => { const l = window.THREE ? [window.THREE] : []; for (const e of performance.getEntriesByType("resource")) if (/three(\.module|\.core)?(\.min)?\.js(\?|$)/.test(e.name) && !/three\.min\.js/.test(e.name)) try { l.push(await import(e.name)); } catch (x) { } for (const t of l) if (t.Scene && !t.Scene.prototype.nexus) { t.Scene.prototype.nexus = true; t.Scene.prototype.onBeforeRender = avant; t.Scene.prototype.onAfterRender = apres; T = t; } };
// --- plein cadre : sa toile seule ; quand on joue, aussi ce qu'il écrit par-dessus ----------------------------------------------------
const cadrer = () => {
    const s = document.createElement("style"); s.textContent = "body *{visibility:hidden!important;pointer-events:none!important}.nx-toile,#nexus-coin{visibility:visible!important}.nx-toile{pointer-events:auto!important}.nx-joue .nx-scene,.nx-joue .nx-scene *{visibility:visible!important;pointer-events:auto!important}.nx-autour{transform:none!important;filter:none!important;backdrop-filter:none!important;-webkit-backdrop-filter:none!important;contain:none!important;perspective:none!important;will-change:auto!important;clip-path:none!important;overflow:visible!important;opacity:1!important;container-type:normal!important;animation:none!important;transition:none!important}.nx-scene{position:fixed!important;inset:0!important;width:100vw!important;height:100vh!important;max-width:none!important;max-height:none!important;margin:0!important;border:0!important;border-radius:0!important;z-index:2147483000!important}.nx-toile{position:absolute!important;inset:0!important;width:100%!important;height:100%!important}#nx-souris{position:fixed;left:0;top:0;width:18px;height:18px;margin:-9px;border:2px solid #fff;border-radius:50%;box-shadow:0 0 4px #000,inset 0 0 4px #000;box-sizing:border-box;z-index:2147483646;pointer-events:none!important}.nx-joue #nx-souris.ici{visibility:visible!important}"; document.head.append(s);
    toile.classList.add("nx-toile"); toile.parentElement.classList.add("nx-scene"); for (let e = toile.parentElement; e && e != document.documentElement; e = e.parentElement) e.classList.add("nx-autour"); souris.id = "nx-souris"; document.body.append(souris); for (const t of [0, 1500, 5000]) setTimeout(balayer, t); dispatchEvent(new Event("resize"));
};
/** Ce que la page garde visible de force, hors de son monde : ses coins, ses boutons. */
const balayer = () => { const s = toile.parentElement; for (const e of document.body.querySelectorAll("*")) if (e != souris && e.id != "nexus-coin" && !s.contains(e) && !e.contains(s) && getComputedStyle(e).visibility != "hidden") e.style.setProperty("display", "none", "important"); };
// --- jouer : ses touches et sa souris à lui ------------------------------------------------------------------------------------------
const souris = document.createElement("div"); let mx = 0, my = 0, verrou = null, tient = 0; const bas = new Set();
Object.defineProperty(document, "pointerLockElement", { configurable: true, get: () => verrou }); const change = e => { verrou = e; document.dispatchEvent(new Event("pointerlockchange")); }; Element.prototype.requestPointerLock = function () { if (joue) change(this); return Promise.resolve(); }; document.exitPointerLock = () => { if (verrou) change(null); };
for (const n of ["setPointerCapture", "releasePointerCapture"]) { const f = Element.prototype[n]; Element.prototype[n] = function (i) { try { return f.call(this, i); } catch (e) { } }; }
const sous = () => { if (verrou) return toile; const e = document.elementFromPoint(mx, my); return e && toile.parentElement.contains(e) ? e : toile; };
const pointe = (t, e, plus) => { const o = { bubbles: true, cancelable: true, composed: true, view: window, clientX: mx, clientY: my, screenX: mx, screenY: my, buttons: tient, pointerId: 1, pointerType: "mouse", isPrimary: true, ...plus }; e.dispatchEvent(new PointerEvent("pointer" + t, o)); e.dispatchEvent(new MouseEvent("mouse" + t, o)); };
const clavier = (b, code, key) => { const a = document.activeElement, e = a && a != document.body && toile.parentElement.closest("[tabindex]") === a ? a : toile.closest("[tabindex]") || toile; e.dispatchEvent(new KeyboardEvent(b ? "keydown" : "keyup", { bubbles: true, cancelable: true, composed: true, view: window, code, key, repeat: b && bas.has(code) })); b ? bas.add(code) : bas.delete(code); };
let P = D && D.plus, pv = 0, pris = false;
return { ploxion: true, get scene() { return scene; }, get T() { return T; }, get D() { return D; },
    get etages() { return [{ nom: D.nom || document.title.split(" — ")[0], taille: D.taille || 0 }]; }, etage: () => 0, aller() { }, zoomer() { }, get jeu() { return !(D && D.jouer === false); },
    /** Rien n'est repris d'un ploxion qui ne s'est pas déclaré lui-même : c'est son auteur qui l'ouvre. */
    pret() { if (!D) { D = lu(); P = D && D.plus; } if (!D) return performance.now() > 6000 ? "Ce ploxion ne s'est pas ouvert au nexus" : false; if (!cherche) { cherche = true; trouver().finally(() => cherche = !!T); } if (!vu && performance.now() > 30000) return "Ce ploxion n'a pas de monde en 3D"; return vu > 0 && toile.isConnected; },
    brancher(f) { cadrer(); image = f; },
    /** true : ses commandes et sa caméra ; false : on s'y promène. */
    jouer(oui) { if (oui == joue) return; joue = oui; document.documentElement.classList.toggle("nx-joue", oui); if (oui) { mx = innerWidth / 2; my = innerHeight / 2; if (pris) P && basculer(false); if (!lance && D.demarrer) { const b = document.querySelector(D.demarrer); if (b) { lance = true; b.click(); } } const f = toile.closest("[tabindex]"); if (f) f.focus({ preventScroll: true }); this.bouge(0, 0); } else { for (const c of [...bas]) clavier(false, c, c); if (tient) this.bouton(0, false); if (verrou) change(null); } },
    touche: (b, code, key) => { if (joue) clavier(b, code, key); },
    bouge(dx, dy) { mx = Math.min(innerWidth - 1, Math.max(0, mx + dx)); my = Math.min(innerHeight - 1, Math.max(0, my + dy)); souris.style.transform = `translate(${mx}px,${my}px)`; souris.classList.toggle("ici", !verrou); if (joue) pointe("move", sous(), { movementX: dx, movementY: dy }); },
    bouton(n, b) { if (!joue) return; const e = sous(), o = { button: n }; tient = b ? tient | 1 << n : tient & ~(1 << n); pointe(b ? "down" : "up", e, o); if (!b) e.dispatchEvent(new MouseEvent(n ? "contextmenu" : "click", { bubbles: true, cancelable: true, view: window, clientX: mx, clientY: my, button: n, detail: 1 })); },
    roule(d) { if (joue) sous().dispatchEvent(new WheelEvent("wheel", { bubbles: true, cancelable: true, clientX: mx, clientY: my, deltaY: d * 100 })); },
    /** Une dimension de plus : la molette, quand on s'y promène. Rend ce qu'il faut en dire. */
    plus(d) { if (!P || joue) return null; if (!pris) basculer(true); else { const n = P.crans || 24; pv = Math.min(1, Math.max(0, pv + d / n)); } mener(); return P.nom + " = " + (P.de + (P.a - P.de) * pv).toLocaleString("fr", { maximumFractionDigits: P.a - P.de > 20 ? 0 : 1 }); }
};
function basculer(oui) { if (oui == pris) return; pris = oui; if (oui) pv = P.debut != null ? P.debut : .5; const b = P.bouton && document.querySelector(P.bouton); if (b) b.click(); }
function mener() { if (P.curseur) { const c = document.querySelector(P.curseur); c.value = +c.min + (c.max - c.min) * pv; for (const t of ["input", "change"]) c.dispatchEvent(new Event(t, { bubbles: true })); } if (P.pointeur) { const r = toile.getBoundingClientRect(), h = P.pointeur == "y"; const q = P.part || 1, u = .5 + (pv - .5) * q; mx = r.left + r.width * (h ? .5 : u); my = r.top + r.height * (h ? 1 - u : .5); pointe("move", toile, {}); } }
})();
