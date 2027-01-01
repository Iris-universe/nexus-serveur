/* Le menu, la recherche instantanée et les filtres. Le site se lit sans lui. */
(() => {
  const B = document.body.dataset, $ = (s, r = document) => r.querySelector(s), plat = t => t.normalize('NFD').replace(/[\u0300-\u036f]/g, '').replace(/œ/g, 'oe').replace(/’/g, "'").toLowerCase();
  const nav = $('.nav'), bm = $('[data-menu]'), menu = o => { nav.classList.toggle('ouvert', o); bm.setAttribute('aria-expanded', o); }; bm.onclick = () => menu(!nav.classList.contains('ouvert')); addEventListener('keydown', e => e.key === 'Escape' && menu(false)); $('main').addEventListener('pointerdown', () => menu(false));
  // chercher : tout l'index tient dans un petit fichier, pris au premier besoin
  let index, d, l, champ, choix = 0; const echappe = t => t.replace(/[&<>"]/g, c => `&#${c.charCodeAt()};`), charger = () => index ||= fetch(B.base + 'd/recherche.json?' + B.v).then(r => r.json()).then(x => x.map(p => ({ ...p, a: plat(p.n), b: plat(p.x + ' ' + p.g) })));
  function note(p, mots) { let s = 0; for (const m of mots) { const i = p.a.indexOf(m); if (i === 0) s += 100 - p.a.length * .2; else if (i > 0) s += /[\s'(-]/.test(p.a[i - 1]) ? 70 : m.length > 2 ? 35 : 0; else { const j = p.b.search(new RegExp('(^|[^a-z0-9])' + m.replace(/[^a-z0-9]/g, '\\$&'))); if (j < 0) return 0; s += 14; } if (i > 0 && s === 0) return 0; } return s; }
  function surligne(p, mots) { if (p.a.length !== p.n.length) return echappe(p.n); const o = new Uint8Array(p.n.length); for (const m of mots) { const i = p.a.indexOf(m); if (i >= 0) o.fill(1, i, i + m.length); } let h = '', dans = 0; [...p.n].forEach((c, i) => { if (o[i] !== dans) { h += o[i] ? '<mark>' : '</mark>'; dans = o[i]; } h += echappe(c); }); return h + (dans ? '</mark>' : ''); }
  async function chercher() {
    const mots = plat(champ.value).split(/\s+/).filter(Boolean), t = await charger(), r = mots.length ? t.map(p => [note(p, mots), p]).filter(x => x[0] > 0).sort((a, b) => b[0] - a[0]).slice(0, 40) : t.filter(p => p.g === 'Guide').map(p => [1, p]); choix = 0;
    l.innerHTML = r.map(([, p], i) => `<li role="option" id="t${i}" aria-selected="${!i}"><a href="${B.base}${p.u}" tabindex="-1"><img src="${B.base}i/${p.i}.webp" width="40" height="40" alt=""><span>${surligne(p, mots)}</span><small>${echappe(p.g)}</small></a></li>`).join(''); $('.rien', d).hidden = r.length > 0; champ.setAttribute('aria-activedescendant', r.length ? 't0' : ''); l.scrollTop = 0;
  }
  function ouvrir() {
    if (!d) { d = document.createElement('dialog'); d.className = 'trouve'; d.innerHTML = `<form method="dialog"><svg viewBox="0 0 20 20"><circle cx="8.5" cy="8.5" r="5.5"/><path d="m13 13 5 5"/></svg><input type="search" autocomplete="off" autocapitalize="off" spellcheck="false" enterkeyhint="go" role="combobox" aria-expanded="true" aria-controls="trouve-l" aria-label="Chercher" placeholder="bion, portail, écran…"><button value="non" type="button">Fermer</button></form><ul id="trouve-l" role="listbox"></ul><p class="rien" hidden>Rien trouvé. Essaie un mot plus court.</p>`; document.body.append(d); l = $('ul', d); champ = $('input', d); $('button', d).onclick = () => d.close();
      champ.oninput = chercher; d.addEventListener('click', e => { if (e.target === d) d.close(); }); $('form', d).onsubmit = e => { e.preventDefault(); const a = $('[aria-selected=true] a', l); if (a) location.href = a.href; };
      champ.onkeydown = e => { const k = { ArrowDown: 1, ArrowUp: -1 }[e.key]; if (!k || !l.children.length) return; e.preventDefault(); l.children[choix].setAttribute('aria-selected', false); choix = (choix + k + l.children.length) % l.children.length; const x = l.children[choix]; x.setAttribute('aria-selected', true); x.scrollIntoView({ block: 'nearest' }); champ.setAttribute('aria-activedescendant', x.id); }; }
    if (!d.open) d.showModal(); champ.select(); champ.focus(); chercher();
  }
  $('[data-cherche]').onclick = ouvrir; $('[data-cherche]').addEventListener('pointerenter', charger, { once: true }); addEventListener('keydown', e => { if ((e.key === '/' && !/INPUT|TEXTAREA/.test(document.activeElement.tagName)) || (e.key === 'k' && (e.ctrlKey || e.metaKey))) { e.preventDefault(); ouvrir(); } });
  // toutes les pièces : filtrer
  const f = $('[data-filtre]'); if (f) charger().then(t => {
    const par = {}; t.forEach(p => par[p.i] = p); const c = [...document.querySelectorAll('[data-rayon] .case')].map(e => ({ e, p: par[e.getAttribute('href').split('/').at(-2)], t: e.dataset.etat })), cases = [...document.querySelectorAll('[data-etat-filtre]')];
    const passe = () => { const mots = plat(f.value).split(/\s+/).filter(Boolean), non = new Set(cases.filter(x => !x.checked).map(x => x.dataset.etatFiltre)); let n = 0; c.forEach(x => { const v = !(x.t && non.has(x.t)) && (!mots.length || !x.p || note(x.p, mots) > 0); x.e.hidden = !v; n += v; }); document.querySelectorAll('[data-rayon]').forEach(s => s.hidden = !s.querySelector('.case:not([hidden])')); $('.vide').hidden = n > 0; };
    f.oninput = passe; cases.forEach(x => x.onchange = passe); passe();
  });
  // les films : seulement à l'écran, et jamais si on a demandé du calme
  const calme = matchMedia('(prefers-reduced-motion: reduce)').matches, io = new IntersectionObserver(l => l.forEach(({ target: v, isIntersecting: i }) => i ? v.play().catch(() => {}) : v.pause()), { threshold: .35 }); if (!calme) document.querySelectorAll('video').forEach(v => io.observe(v));
})();
