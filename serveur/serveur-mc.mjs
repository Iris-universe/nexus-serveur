// xb serveur-mc : TON serveur Minecraft du nexus, sur TA machine (Linux, Windows, macOS). Node 18 ou plus, aucune dépendance, jamais root.
//
//   Minecraft ──(port TCP du jeu)── le serveur (Java) ── ce programme ── 127.0.0.1 seulement
//                                                          └ tunnel Cloudflare annoncé au nexus ── le ploxion Minecraft (/px/minecraft)
//
// Lancé par « xb serveur-mc … » (« xb minecraft », sur un xb Rust, ouvre le jeu), ou seul : node serveur-mc.mjs …   (node serveur-mc.mjs aide)
// Tout vit dans un seul dossier (~/xerboxion/minecraft) : l'effacer enlève tout.
// Ce qui est téléchargé vient de chez son auteur et son empreinte est vérifiée : Java (Adoptium), NeoForge, les mods (Modrinth), cloudflared.
// Les commandes passent par l'entrée du serveur : RCON reste éteint. Le ploxion ne peut que lancer, arrêter, et lire.
// Il prouve son compte avec une clé rangée dans les fichiers du boxion (minecraft-cle.txt), relue ici avec le jeton de xb.
import fs from 'node:fs';
import os from 'node:os';
import net from 'node:net';
import path from 'node:path';
import http from 'node:http';
import zlib from 'node:zlib';
import crypto from 'node:crypto';
import readline from 'node:readline';
import { spawn, spawnSync } from 'node:child_process';
import { fileURLToPath } from 'node:url';

// LE réglage : d'où viennent serveur.json, le mod et l'univers (fabriqués par outils/serveur.py). Pour un essai : --source <adresse ou dossier>.
const SOURCE = 'https://github.com/Iris-universe/nexus-serveur/releases/latest/download/';

const WIN = process.platform === 'win32', MAC = process.platform === 'darwin', MOI = fileURLToPath(import.meta.url);
const NOM_CLE = 'minecraft-cle.txt', PSEUDO = /^[A-Za-z0-9_]{2,16}$/, CONTRAT = 'https://aka.ms/MinecraftEULA';
const AVEC_VALEUR = new Set(['source', 'dossier', 'port', 'memoire', 'pseudo']);
const args = { _: [] };
for (let i = 2, av = process.argv; i < av.length; i++) {
  const m = av[i].match(/^--([a-z-]+)(?:=(.*))?$/);
  if (!m) args._.push(av[i]);
  else args[m[1]] = m[2] !== undefined ? m[2] : AVEC_VALEUR.has(m[1]) && av[i + 1] !== undefined && !av[i + 1].startsWith('--') ? av[++i] : true;
}
const XB = process.env.XB_MINECRAFT_HOME || process.env.XERBOXION_HOME || path.join(os.homedir(), 'xerboxion');
const D = path.resolve(typeof args.dossier === 'string' ? args.dossier : process.env.XB_MINECRAFT_DOSSIER || path.join(XB, 'minecraft'));
const S = path.join(D, 'serveur'), CONF = path.join(D, 'conf.json'), VU = path.join(D, 'pont.json'), SAUVES = path.join(D, 'sauvegardes');
const JOURNAL = path.join(D, 'pont.log'), SORTIE = path.join(D, 'demarrage.log');

// ni Java, ni les mods, ni le tunnel ne reçoivent le jeton du compte
const PROPRE = Object.fromEntries(Object.entries(process.env).filter(([k]) => !k.startsWith('XB_')));
const dire = (s = '') => process.stdout.write(s + '\n');
process.stdout.on('error', () => {});   // « … | head » : la lecture s'arrête, pas nous
class Arret extends Error {}
const stop = (s) => { throw new Arret(s); };
const lireJ = (f) => { try { return JSON.parse(fs.readFileSync(f, 'utf8')); } catch { return null; } };
const ecrireJ = (f, v) => { fs.mkdirSync(path.dirname(f), { recursive: true }); fs.writeFileSync(f + '.tmp', JSON.stringify(v, null, 1), { mode: 0o600 }); fs.renameSync(f + '.tmp', f); };
const dodo = (ms) => new Promise((ok) => setTimeout(ok, ms));
const conf = () => lireJ(CONF) || {};
const compte = () => { const j = lireJ(path.join(XB, 'etat', 'xb.json')) || {}; return { jeton: process.env.XB_MINECRAFT_JETON || j.jeton || '', labo: String(process.env.XB_MINECRAFT_LABO || j.url || 'https://labo.j0bot.ch').replace(/\/+$/, '') }; };

// ---------------------------------------------------------------- petites règles, essayées par outils/essai-serveur-mc.mjs
/** La mémoire du jeu, en Mo, selon celle de la machine ; 0 : trop petite. */
export function memoireAuto(totalMo) { return totalMo < 2900 ? 0 : Math.max(2048, Math.min(6144, Math.round(totalMo * 0.45 / 512) * 512)); }
export function memoireLue(s) { const m = String(s).trim().match(/^(\d+(?:[.,]\d+)?)\s*(g|go|m|mo)?$/i); if (!m) return 0; const n = parseFloat(m[1].replace(',', '.')); return Math.round(/^m/i.test(m[2] || '') || (!m[2] && n >= 256) ? n : n * 1024); }
/** Un journal montré sur le web ne dit pas l'adresse Internet des joueurs. */
export function sansAdresse(l) { return String(l).replace(/\/?\b\d{1,3}(?:\.\d{1,3}){3}(?::\d+)?\b/g, '[adresse]').replace(/\/?\[?(?:[0-9a-f]{0,4}:){3,7}[0-9a-f]{0,4}(?:%\w+)?\]?(?::\d+)?/gi, '[adresse]'); }
/** a est plus récente que b */
export function plusRecente(a, b) { const x = String(a).split('.').map(Number), y = String(b).split('.').map(Number); for (let i = 0; i < 3; i++) if ((x[i] || 0) !== (y[i] || 0)) return (x[i] || 0) > (y[i] || 0); return false; }
export function cleEgale(a, b) { const x = Buffer.from(String(a || '')), y = Buffer.from(String(b || '')); return x.length >= 32 && x.length === y.length && crypto.timingSafeEqual(x, y); }
export function origineOk(o, labo) {
  let u; try { u = new URL(o); } catch { return false; }
  let l = ''; try { l = new URL(labo).origin; } catch {}
  return o === l || (u.protocol === 'http:' && (u.hostname === '127.0.0.1' || u.hostname === 'localhost'));
}
/** Ce qu'une ligne du serveur nous apprend. Ancrée au début : un message du chat ne peut pas se faire passer pour elle. */
export function comprendre(l) {
  const m = String(l).match(/^\[[^\]]+\] \[Server thread\/INFO\](?: \[[^\]]*\])?: (.*)$/); if (!m) return null; const t = m[1]; let x;
  if (/^Done \([\d.,]+s\)! For help/.test(t)) return { pret: true };
  if ((x = t.match(/^([A-Za-z0-9_]{2,16}) joined the game$/))) return { entre: x[1] };
  if ((x = t.match(/^([A-Za-z0-9_]{2,16}) left the game$/))) return { sort: x[1] };
  return null;
}
/** Un nom de fichier du manifeste ou de l'univers : jamais hors de son dossier. */
export function cheminSur(p) { return typeof p === 'string' && p.length < 200 && p.split('/').every((x) => /^[A-Za-z0-9_][A-Za-z0-9 ._+()-]*$/.test(x) && !x.endsWith('.')); }
const prive = (ip) => /^(10\.|127\.|169\.254\.|192\.168\.|172\.(1[6-9]|2\d|3[01])\.)/.test(ip), cgnat = (ip) => /^100\.(6[4-9]|[7-9]\d|1[01]\d|12[0-7])\./.test(ip);
/** Les adresses à donner, et ce qu'il faut ouvrir, sans détour. */
export function adresses(port, publique, locales) {
  const lan = locales.find((x) => prive(x) && !/^172\.1[7-9]\.|^169\./.test(x)) || locales.find(prive) || '', p = (ip) => ip + (port === 25565 ? '' : ':' + port), l = [];
  if (lan) l.push(['chez toi (même Wi-Fi)', p(lan)]);
  if (publique) l.push(['par Internet', p(publique)]);
  const direct = !!publique && locales.includes(publique);
  const quoi = direct ? 'Cette machine est directement sur Internet : laisse passer le port TCP ' + port + ' dans son pare-feu (et chez ton hébergeur s\'il en a un).'
    : 'Pour des amis hors de chez toi, il FAUT ouvrir un port : sur la page de ta box, redirige le port TCP ' + port + ' vers ' + (lan || 'cette machine') + '. Personne ne le fait à ta place ; sans ça, seuls ceux de ton Wi-Fi entrent.'
      + ' Le pare-feu de cette machine doit aussi le laisser passer.' + ' Certains fournisseurs partagent une adresse entre clients : alors ça ne marchera pas, demande-leur une adresse IPv4 à toi.';
  return { liste: l, quoi, direct };
}

// ---------------------------------------------------------------- télécharger, vérifier
const source = () => { let s = String(args.source || process.env.XB_MINECRAFT_SOURCE || conf().source || SOURCE); if (!/^[a-z]+:\/\//i.test(s)) return path.resolve(s) + path.sep; if (!/^https:\/\//i.test(s) && !/^http:\/\/(127\.0\.0\.1|localhost)[:/]/i.test(s)) stop('source : https:// ou un dossier de cette machine'); return s.replace(/\/*$/, '/'); };
async function prendre(u) {
  if (!/^https?:\/\//.test(u)) { try { return fs.readFileSync(u); } catch { stop('je ne trouve pas ' + u); } }
  for (let n = 1; ; n++) {
    let r = null, e = '';
    try { r = await fetch(u, { headers: { 'User-Agent': 'xb-minecraft' }, signal: AbortSignal.timeout(300000) }); if (r.ok) return Buffer.from(await r.arrayBuffer()); e = 'réponse ' + r.status; } catch (x) { e = x.cause?.code || x.message; }
    if (n === 3 || (r && r.status < 500 && r.status !== 429)) { const x = new Arret('téléchargement impossible (' + e + ') : ' + u); x.statut = r?.status; throw x; }
    await dodo(n * 2000);
  }
}
async function prendreVers(u, f, algo, empreinte) {
  const ok = (b) => crypto.createHash(algo).update(b).digest('hex') === String(empreinte).toLowerCase();
  if (!/^[0-9a-f]{64,128}$/i.test(empreinte || '')) stop('pas d\'empreinte pour ' + path.basename(f) + ' : je ne l\'installe pas');
  if (fs.existsSync(f) && ok(fs.readFileSync(f))) return false;
  const b = await prendre(u); if (!ok(b)) stop(path.basename(f) + ' : l\'empreinte ne correspond pas, je ne l\'installe pas. Réessaie dans quelques minutes.');
  fs.mkdirSync(path.dirname(f), { recursive: true }); fs.writeFileSync(f + '.part', b); fs.renameSync(f + '.part', f); return true;
}
async function manifeste() {
  const s = source(); let b;
  try { b = await prendre(s + 'serveur.json'); } catch (e) { if (e.statut === 404) stop('la version à télécharger n\'est pas (encore) publique : ' + s); throw e; }
  let m; try { m = JSON.parse(b); } catch { stop('serveur.json illisible à ' + s); }
  if (m.format !== 1) stop('cette version demande un xb plus récent : xb maj');
  if (!/^\d+\.\d+\.\d+$/.test(m.version) || !/^[\d.]+$/.test(m.neoforge?.version || '') || ![m.nexus?.fichier, m.univers?.fichier, ...m.mods.map((x) => x.fichier)].every((f) => cheminSur(f) && !f.includes('/')) || !m.mods.every((x) => /^https:\/\/cdn\.modrinth\.com\//.test(x.url)) || !/^https:\/\/maven\.neoforged\.net\//.test(m.neoforge.url)) stop('serveur.json refusé : une adresse ou un nom inattendu');
  return m;
}
const libre = (d) => { try { const x = fs.statfsSync(d); return x.bavail * x.bsize; } catch { return Infinity; } };
const tar = (a) => { const r = spawnSync(WIN ? path.join(process.env.SystemRoot || 'C:\\Windows', 'System32', 'tar.exe') : 'tar', a, { stdio: ['ignore', 'ignore', 'pipe'], windowsHide: true, maxBuffer: 1 << 26 }); return r.error ? r.error.message : r.status ? String(r.stderr).trim().split('\n').pop() || 'tar : ' + r.status : ''; };

// ---------------------------------------------------------------- Java 21, à nous si la machine n'en a pas
function versionJava(j) { const r = spawnSync(j, ['-version'], { encoding: 'utf8', windowsHide: true, timeout: 20000 }); const m = String((r.stderr || '') + (r.stdout || '')).match(/version "(\d+)/); return m ? +m[1] : 0; }
function javaIci() {
  const exe = WIN ? 'java.exe' : 'java', l = [conf().java], J = path.join(D, 'java');
  const dans = (d) => { try { return fs.readdirSync(d).flatMap((x) => [path.join(d, x, 'bin', exe), path.join(d, x, 'Contents', 'Home', 'bin', exe)]); } catch { return []; } };
  l.push(...dans(J)); if (process.env.JAVA_HOME) l.push(path.join(process.env.JAVA_HOME, 'bin', exe));
  if (MAC) l.push(...dans('/Library/Java/JavaVirtualMachines')); else if (!WIN) l.push(...dans('/usr/lib/jvm').filter((x) => /21/.test(x)));
  for (const j of l) if (j && fs.existsSync(j) && versionJava(j) === 21) return j;
  // sur un Mac sans Java, /usr/bin/java ouvre une fenêtre : on ne l'essaie pas
  return !MAC && versionJava('java') === 21 ? 'java' : '';
}
async function java() {
  const ici = javaIci(); if (ici) return ici;
  const arch = { x64: 'x64', arm64: 'aarch64' }[process.arch]; if (!arch) stop('il faut un processeur 64 bits');
  const so = WIN ? 'windows' : MAC ? 'mac' : fs.existsSync('/etc/alpine-release') ? 'alpine-linux' : 'linux';
  dire('  ▶ Java 21 (Adoptium), seulement pour ce serveur');
  const l = JSON.parse(await prendre(`https://api.adoptium.net/v3/assets/latest/21/hotspot?os=${so}&architecture=${arch}&image_type=jre&vendor=eclipse`)), p = l[0]?.binary?.package;
  if (!p || !/^https:\/\/github\.com\/adoptium\//.test(p.link)) stop('Adoptium n\'a pas de Java 21 pour cette machine : installe Java 21 toi-même, puis relance');
  const J = path.join(D, 'java'), f = path.join(D, 'neuf', WIN ? 'java.zip' : 'java.tar.gz'); await prendreVers(p.link, f, 'sha256', p.checksum);
  fs.rmSync(J, { recursive: true, force: true }); fs.mkdirSync(J, { recursive: true }); const e = tar(['-xf', f, '-C', J]); if (e) stop('Java ne se déballe pas : ' + e); fs.rmSync(f);
  return javaIci() || stop('le Java téléchargé ne démarre pas sur cette machine');
}

// ---------------------------------------------------------------- installer, mettre à jour
function question(q) { return new Promise((ok) => { const r = readline.createInterface({ input: process.stdin, output: process.stdout }); let rep = ''; r.on('close', () => ok(rep)); r.question(q, (x) => { rep = x.trim(); r.close(); }); }); }
async function contrat() {
  if (/^eula=true/m.test((() => { try { return fs.readFileSync(path.join(S, 'eula.txt'), 'utf8'); } catch { return ''; } })())) return;
  if (!args['j-accepte-le-contrat']) {
    dire('Le serveur est un logiciel de Mojang. Pour le lancer, c\'est à toi d\'accepter son contrat :'); dire('  ' + CONTRAT);
    if (!process.stdin.isTTY) stop('lis-le, puis relance dans un terminal, ou ajoute --j-accepte-le-contrat');
    if (!/^(oui|o|yes|y)$/i.test(await question('Tu l\'as lu et tu l\'acceptes ? (oui/non) '))) stop('pas accepté : rien n\'est installé');
  }
  fs.mkdirSync(S, { recursive: true }); fs.writeFileSync(path.join(S, 'eula.txt'), '# Accepté par la personne qui a installé ce serveur, le ' + new Date().toISOString() + '\n# ' + CONTRAT + '\neula=true\n');
}
const portLibre = (p) => new Promise((ok) => { const s = net.createServer(); s.once('error', () => ok(false)); s.listen(p, () => s.close(() => ok(true))); });
const motd = (v) => '\\u00A76Nexus ' + v;
/** Télécharge tout à côté, vérifié : le serveur en place n'est pas touché. */
async function preparer(m, c) {
  const N = path.join(D, 'neuf'); fs.mkdirSync(N, { recursive: true });
  if (libre(D) < 2e9) stop('il faut 2 Go libres sur le disque (il en reste ' + (libre(D) / 1e9).toFixed(1) + ')');
  c.java = await java();
  const nf = path.join(S, 'libraries', 'net', 'neoforged', 'neoforge', m.neoforge.version, (WIN ? 'win' : 'unix') + '_args.txt');
  if (!fs.existsSync(nf) || c.neoforge !== m.neoforge.version) {
    dire('  ▶ Minecraft ' + m.minecraft + ' et NeoForge ' + m.neoforge.version + ' (une à trois minutes)');
    const i = path.join(N, 'neoforge.jar'), log = path.join(D, 'neoforge.log'); await prendreVers(m.neoforge.url, i, 'sha256', m.neoforge.sha256); fs.mkdirSync(S, { recursive: true });
    const o = fs.openSync(log, 'w'), r = await new Promise((ok) => { const p = spawn(c.java, ['-jar', i, '--installServer', S], { cwd: N, stdio: ['ignore', o, o], windowsHide: true, env: PROPRE }); p.on('exit', ok); p.on('error', () => ok(-1)); });
    if (r !== 0 || !fs.existsSync(nf)) stop('NeoForge ne s\'est pas installé : regarde ' + log); fs.rmSync(i, { force: true }); c.neoforge = m.neoforge.version; ecrireJ(CONF, c);
  }
  dire('  ▶ le mod du nexus ' + m.version + ' et ' + m.mods.length + ' mods, empreintes vérifiées');
  const cache = path.join(D, 'mods-verifies'), veut = [...m.mods.map((x) => ({ ...x })), { ...m.nexus, url: source() + m.nexus.fichier }];
  for (const x of veut) await prendreVers(x.url, path.join(cache, x.fichier), 'sha512', x.sha512);
  for (const f of fs.readdirSync(cache)) if (!veut.some((x) => x.fichier === f)) fs.rmSync(path.join(cache, f));
  const mods = path.join(N, 'mods'); fs.rmSync(mods, { recursive: true, force: true }); fs.mkdirSync(mods);
  for (const x of veut) fs.copyFileSync(path.join(cache, x.fichier), path.join(mods, x.fichier));
  // les mods ajoutés par la personne restent
  const aNous = new Set([...(c.mods || []), ...veut.map((x) => x.fichier)]); let v = []; try { v = fs.readdirSync(path.join(S, 'mods')).filter((f) => !aNous.has(f)); } catch {}
  for (const f of v) fs.cpSync(path.join(S, 'mods', f), path.join(mods, f), { recursive: true });
  // l'univers : un seul fichier, { chemin: contenu }, chaque chemin vérifié
  const uf = path.join(N, m.univers.fichier), U = path.join(N, 'univers'); await prendreVers(source() + m.univers.fichier, uf, 'sha512', m.univers.sha512);
  fs.rmSync(U, { recursive: true, force: true });
  for (const [p, b] of Object.entries(JSON.parse(zlib.gunzipSync(fs.readFileSync(uf), { maxOutputLength: 2e8 })))) { if (!cheminSur(p)) stop('univers refusé : ' + p); const f = path.join(U, ...p.split('/')); fs.mkdirSync(path.dirname(f), { recursive: true }); fs.writeFileSync(f, Buffer.from(b, 'base64')); }
  fs.rmSync(uf); return veut.map((x) => x.fichier);
}
/** Échange, serveur arrêté. L'ancien reste à côté (« .avant ») jusqu'à la prochaine fois. */
function echanger() { for (const x of ['mods', 'univers']) { const la = path.join(S, x), av = la + '.avant', n = path.join(D, 'neuf', x); if (!fs.existsSync(n)) continue; fs.rmSync(av, { recursive: true, force: true }); if (fs.existsSync(la)) fs.renameSync(la, av); fs.renameSync(n, la); } }
/** Coupé au milieu d'un échange (courant, Ctrl+C) : on remet l'ancien. */
function reparer() { for (const x of ['mods', 'univers']) { const la = path.join(S, x); if (!fs.existsSync(la) && fs.existsSync(la + '.avant')) fs.renameSync(la + '.avant', la); } }
function sauver() {
  const quoi = ['world', 'config', 'univers', 'server.properties', 'whitelist.json', 'ops.json', 'banned-players.json', 'banned-ips.json', 'nexus', 'voisins.json'].filter((x) => fs.existsSync(path.join(S, x)));
  if (!fs.existsSync(path.join(S, 'world'))) return ''; fs.mkdirSync(SAUVES, { recursive: true, mode: 0o700 });
  const f = path.join(SAUVES, 'monde-' + new Date().toISOString().slice(0, 19).replace(/[-:]/g, '').replace('T', '-') + '.tar.gz'), e = tar(['-czf', f + '.part', '-C', S, ...quoi]);
  if (e || tar(['-tzf', f + '.part'])) { fs.rmSync(f + '.part', { force: true }); stop('la sauvegarde du monde a raté, je ne change rien : ' + (e || 'archive illisible')); }
  fs.renameSync(f + '.part', f); fs.readdirSync(SAUVES).filter((x) => /^monde-.*\.tar\.gz$/.test(x)).sort().reverse().slice(5).forEach((x) => fs.rmSync(path.join(SAUVES, x)));
  return f;
}
async function reglages(c) {
  if (args.memoire !== undefined) { const m = memoireLue(args.memoire); if (m < 1024) stop('--memoire : en Go, par exemple --memoire 4'); if (m > os.totalmem() / 1048576 * 0.9) stop('cette machine n\'a pas autant de mémoire'); c.memoire = m; }
  if (!c.memoire) { c.memoire = memoireAuto(os.totalmem() / 1048576); if (!c.memoire) stop('cette machine a trop peu de mémoire : il en faut 3 Go, 8 pour être à l\'aise (pour essayer quand même : --memoire 1.5)'); }
  if (args.port !== undefined && !(+args.port >= 1024 && +args.port <= 65535)) stop('--port : entre 1024 et 65535');
  if (args.source !== undefined) c.source = source();
}
function proprietes(c) {
  const f = path.join(S, 'server.properties');
  const p = { 'online-mode': true, 'white-list': true, 'enforce-whitelist': true, 'enable-rcon': false, 'enable-query': false, 'server-port': c.port, motd: motd(c.version), 'level-seed': '', difficulty: 'normal', 'max-players': 10, 'view-distance': 8, 'simulation-distance': 6, 'spawn-protection': 0, 'allow-flight': true, 'accepts-transfers': true, 'max-tick-time': 120000, 'sync-chunk-writes': false };
  if (!fs.existsSync(f)) return fs.writeFileSync(f, Object.entries(p).map(([k, v]) => k + '=' + v).join('\n') + '\n', { mode: 0o600 });
  // un fichier déjà là appartient à la personne : le port demandé, et le nom s'il était resté le nôtre
  let t = fs.readFileSync(f, 'utf8'); if (args.port !== undefined) t = /^server-port=/m.test(t) ? t.replace(/^server-port=.*/m, 'server-port=' + c.port) : t + '\nserver-port=' + c.port + '\n';
  t = t.replace(/^motd=(?:\\u00A7|§)6Nexus \d+\.\d+\.\d+\s*$/im, () => 'motd=' + motd(c.version)); fs.writeFileSync(f, t, { mode: 0o600 });
}
const prop = (k) => { try { return (fs.readFileSync(path.join(S, 'server.properties'), 'utf8').match(new RegExp('^' + k.replace(/[.-]/g, '\\$&') + '=(.*)$', 'm')) || [])[1]?.trim(); } catch { return undefined; } };

async function installer(suite) {
  if (process.getuid?.() === 0) stop('pas en root : lance-le avec ton compte normal');
  if (conf().version) { dire('✓ déjà installé (' + conf().version + ') dans ' + D + ' ; mettre à jour : xb serveur-mc maj'); return; }
  const c = conf(); await reglages(c); const m = await manifeste(); fs.mkdirSync(D, { recursive: true, mode: 0o700 }); await contrat(); if (!WIN) fs.chmodSync(D, 0o700);
  dire('◇ ton serveur Minecraft du nexus ' + m.version + ', dans ' + D);
  c.port = +args.port || 25565; if (!args.port) while (!(await portLibre(c.port)) && c.port < 25600) c.port++;
  const fichiers = await preparer(m, c); echanger();
  Object.assign(c, { version: m.version, mods: fichiers, modpack: m.modpack || '' }); proprietes(c); ecrireJ(CONF, c);
  dire('✓ installé : ' + (c.memoire / 1024).toFixed(1) + ' Go de mémoire pour le jeu, port ' + c.port + ', liste blanche et comptes vérifiés');
  let p = args.pseudo; if (!p && process.stdin.isTTY) p = await question('Ton pseudo Minecraft (Java), pour t\'ouvrir la porte et te rendre admin (Entrée : plus tard) : ');
  if (p && p !== true) { try { await inviter(String(p), true); } catch (e) { dire('△ ' + e.message); } } else dire('  personne n\'est encore invité : xb serveur-mc inviter <ton pseudo> --admin');
  if (!suite) dire('  le lancer : xb serveur-mc lancer');
}
async function maj() {
  const c = conf(); if (!c.version) stop('rien à mettre à jour : xb serveur-mc installer'); await reglages(c); const m = await manifeste();
  if (!plusRecente(m.version, c.version)) { ecrireJ(CONF, c); dire(m.version === c.version ? '✓ déjà à jour (' + c.version + ')' : '✓ ta version (' + c.version + ') est plus récente que celle proposée (' + m.version + ') : je n\'y touche pas'); return; }
  dire('◇ ' + c.version + ' → ' + m.version);
  const avant = await pont('GET', '/etat'), tourne = !!avant && ['demarre', 'pret'].includes(avant.serveur);
  if (avant?.joueurs?.length && !args.maintenant) stop(avant.joueurs.join(', ') + ' joue' + (avant.joueurs.length > 1 ? 'nt' : '') + ' : réessaie plus tard, ou xb serveur-mc maj --maintenant');
  const fichiers = await preparer(m, c);
  if (avant) await arreter(true);   // le pont aussi : il repart avec le nouveau programme
  await javaOublie();
  const f = sauver(); dire(f ? '  ✓ monde sauvegardé : ' + f : '  (pas encore de monde à sauvegarder)');
  echanger(); Object.assign(c, { version: m.version, mods: fichiers, modpack: m.modpack || '' }); proprietes(c); ecrireJ(CONF, c);
  dire('✓ mis à jour en ' + m.version + ', ton monde est gardé'); dire('  tes amis prennent le nouveau modpack : ' + (c.modpack || '?'));
  if (tourne) await lancer(); else if (avant) await lancerPont(false);
}

// ---------------------------------------------------------------- inviter
async function uuidDe(nom) {
  const r = await fetch('https://api.mojang.com/users/profiles/minecraft/' + nom, { signal: AbortSignal.timeout(15000) }).catch(() => null);
  if (r?.status === 404 || r?.status === 204) stop('aucun compte Minecraft Java ne s\'appelle ' + nom); const j = r?.ok ? await r.json().catch(() => null) : null;
  if (!/^[0-9a-f]{32}$/.test(j?.id || '')) stop('Mojang ne répond pas : réessaie dans un moment'); return { uuid: j.id.replace(/^(.{8})(.{4})(.{4})(.{4})(.{12})$/, '$1-$2-$3-$4-$5'), name: j.name };
}
async function inviter(nom, admin) {
  if (!PSEUDO.test(nom || '')) stop('xb serveur-mc inviter <pseudo>   (un pseudo Minecraft Java)');
  if (!conf().version) stop('d\'abord : xb serveur-mc installer');
  const e = await pont('GET', '/etat');
  if (e && e.serveur === 'demarre') stop('le serveur démarre : réessaie dans une minute');
  if (e && e.serveur === 'pret') { const r = await pont('POST', '/ordre', { op: 'inviter', nom, admin: !!admin }); if (!r?.ok) stop(r?.erreur || 'le serveur ne répond pas'); }
  else {
    const j = prop('online-mode') === 'false' ? stop('lance d\'abord le serveur') : await uuidDe(nom), W = path.join(S, 'whitelist.json'), O = path.join(S, 'ops.json');
    const poser = (f, x) => { const l = (lireJ(f) || []).filter((y) => y.uuid !== j.uuid); l.push(x); fs.writeFileSync(f, JSON.stringify(l, null, 2)); };
    poser(W, j); if (admin) poser(O, { ...j, level: 4, bypassesPlayerLimit: false }); nom = j.name;
  }
  dire('✓ ' + nom + ' peut entrer' + (admin ? ', et est admin' : ''));
}
async function donner() {
  const c = conf(), port = +prop('server-port') || c.port, loc = Object.values(os.networkInterfaces()).flat().filter((i) => i && i.family === 'IPv4' && !i.internal).map((i) => i.address);
  let pub = ''; try { const j = await (await fetch(compte().labo + '/xb/mon-ip', { headers: { Accept: 'application/json' }, signal: AbortSignal.timeout(6000) })).json(); if (net.isIPv4(j.ip || '')) pub = j.ip; } catch {}
  if (!pub) pub = loc.find((x) => !prive(x) && !cgnat(x)) || '';
  return { port, ...adresses(port, pub, loc) };
}
async function direAdresses() {
  const a = await donner(), c = conf(); dire(''); dire('À donner à tes amis :'); a.liste.forEach(([q, x]) => dire('  ' + q.padEnd(24) + x));
  if (!a.liste.some(([q]) => q === 'par Internet')) dire('  par Internet            je n\'ai pas pu lire ton adresse publique : elle est écrite sur la page de ta box');
  dire('  le modpack              ' + (c.modpack || '?') + '   (à ouvrir avec Prism Launcher ou Modrinth App)'); dire(''); dire('△ ' + a.quoi);
}

// ---------------------------------------------------------------- parler au pont (la commande → le programme qui tient le serveur)
async function pont(methode, chemin, corps, delai = 90000) {
  const v = lireJ(VU); if (!v?.port) return null;
  try { const r = await fetch('http://127.0.0.1:' + v.port + chemin, { method: methode, headers: { 'X-Minecraft': v.cle, ...(corps ? { 'Content-Type': 'application/json' } : {}) }, body: corps ? JSON.stringify(corps) : undefined, signal: AbortSignal.timeout(delai) }); return r.status === 401 ? null : await r.json(); } catch { return null; }
}
/** Un serveur resté seul (le programme qui le tenait a été tué) : on l'arrête proprement, son monde s'enregistre. */
async function javaOublie() {
  const p = conf0Java(); if (!p) return; dire('  un ancien serveur tourne encore sans son programme : je l\'arrête');
  try { process.kill(p, 'SIGTERM'); } catch {} for (let i = 0; i < 120 && conf0Java(); i++) await dodo(500); if (conf0Java()) stop('il ne s\'arrête pas (processus ' + p + ')');
}
function conf0Java() {
  let p = 0; try { p = +fs.readFileSync(path.join(D, 'java.pid'), 'utf8'); } catch {} if (!(p > 1)) return 0; try { process.kill(p, 0); } catch { return 0; }
  // le numéro a pu être repris par un autre programme : seulement un Java lancé dans notre dossier
  let l = ''; if (WIN) l = spawnSync('powershell', ['-NoProfile', '-Command', '(Get-CimInstance Win32_Process -Filter "ProcessId=' + p + '").CommandLine'], { encoding: 'utf8', windowsHide: true }).stdout || ''; else l = spawnSync('ps', ['-o', 'args=', '-p', String(p)], { encoding: 'utf8' }).stdout || '';
  return l.includes('-Dnexus.dossier=' + D) ? p : 0;
}
async function lancerPont(serveur) {
  let e = await pont('GET', '/etat'); if (e) return e;
  const o = fs.openSync(JOURNAL, 'w', 0o600), p = spawn(process.execPath, [MOI, 'tourner', '--dossier', D, ...(serveur ? [] : ['--attendre']), ...(args['sans-nexus'] ? ['--sans-nexus'] : [])], { detached: true, stdio: ['ignore', o, o], windowsHide: true, env: { ...process.env, XB_MINECRAFT_HOME: XB } });
  p.unref(); for (let i = 0; i < 40; i++) { await dodo(250); e = await pont('GET', '/etat'); if (e) return e; } stop('le programme ne démarre pas : regarde ' + JOURNAL);
}
async function lancer() {
  if (process.getuid?.() === 0) stop('pas en root : lance-le avec ton compte normal');
  if (!conf().version) await installer(true); else { const c = conf(); await reglages(c); if (args.port) { c.port = +args.port; proprietes(c); } ecrireJ(CONF, c); }
  await contrat(); let e = await pont('GET', '/etat');
  if (e?.serveur === 'pret') { dire('◉ il tourne déjà'); return etat(); }
  if (!e) { await javaOublie(); const p = +prop('server-port'); if (!(await portLibre(p))) stop('le port ' + p + ' est déjà pris sur cette machine : xb serveur-mc lancer --port ' + (p + 1)); e = await lancerPont(true); }
  else if (e.serveur !== 'demarre') { const r = await pont('POST', '/ordre', { op: 'demarrer' }); if (!r?.ok) stop(r?.erreur || 'le programme ne répond pas'); }
  dire('▶ il démarre (la première fois, il fabrique le monde : une à cinq minutes)');
  for (let i = 0; i < 600; i++) { await dodo(1000); e = await pont('GET', '/etat'); if (!e || e.serveur === 'pret' || e.serveur === 'erreur' || e.serveur === 'arrete') break; }
  if (e?.serveur !== 'pret') stop((e?.erreur || 'il ne répond pas') + ' ; le journal : xb serveur-mc journal, ou ' + SORTIE);
  dire('✓ ton serveur est ouvert'); await direAdresses(); await direPloxion(e);
}
async function direPloxion(e) { const k = compte(); dire(''); if (!k.jeton) dire('  le piloter depuis le web : xb init (ton compte), puis relance'); else if (args['sans-nexus'] || conf().nexus === false) dire('  sans le web (--sans-nexus)'); else dire('  le piloter depuis le web : ' + k.labo + '/px/minecraft' + (e?.cle ? '' : '   (ouvre-le une fois, il se relie en une minute)')); }
async function arreter(tout) {
  const e = await pont('GET', '/etat'); if (!e) { if (conf0Java()) return javaOublie(); dire('◌ il ne tournait pas'); return; }
  if (e.serveur === 'demarre' || e.serveur === 'pret') { dire('■ il enregistre le monde et s\'arrête…'); await pont('POST', '/ordre', { op: 'arreter' }); for (let i = 0; i < 180; i++) { await dodo(500); const x = await pont('GET', '/etat'); if (!x || x.serveur === 'arrete' || x.serveur === 'erreur') break; } if ((await pont('GET', '/etat'))?.serveur === 'arret') stop('il met plus de 90 secondes : regarde xb serveur-mc journal'); }
  if (tout || !e.web) { await pont('POST', '/ordre', { op: 'quitter' }); for (let i = 0; i < 40 && await pont('GET', '/etat', null, 2000); i++) await dodo(250); dire('✓ arrêté'); } else dire('✓ arrêté ; le ploxion peut le relancer (couper ça aussi : xb serveur-mc arreter --tout)');
}
const MOTS = { arrete: '◌ arrêté', demarre: '▶ il démarre', pret: '◉ ouvert', arret: '■ il s\'arrête', erreur: '✗ il ne démarre pas' };
async function etat() {
  const c = conf(); if (!c.version) { dire('◌ pas installé : xb serveur-mc lancer'); return; } const e = await pont('GET', '/etat');
  if (args.json) { dire(JSON.stringify(e || { serveur: 'arrete', version: c.version, joueurs: [] })); return; }
  if (!e && conf0Java()) { dire('△ il tourne encore, mais son programme a été coupé : xb serveur-mc lancer le reprend'); return; }
  dire((MOTS[e?.serveur] || MOTS.arrete) + ' · nexus ' + c.version + (e?.maj ? ' (la ' + e.maj + ' est sortie : xb serveur-mc maj)' : ''));
  if (e?.erreur) dire('  △ ' + e.erreur); if (e?.serveur === 'pret') { dire('  ' + (e.joueurs.length ? e.joueurs.length + ' en jeu : ' + e.joueurs.join(', ') : 'personne en jeu')); await direAdresses(); } if (e) await direPloxion(e);
  if (prop('online-mode') !== 'true') dire('△ online-mode est coupé : n\'importe qui peut prendre le pseudo d\'un invité'); if (prop('white-list') !== 'true') dire('△ la liste blanche est coupée : tout le monde peut entrer');
}
function journal() { const n = Math.min(2000, +args._[1] || 60); for (const f of [path.join(S, 'logs', 'latest.log'), SORTIE]) { try { dire(fs.readFileSync(f, 'utf8').trimEnd().split('\n').slice(-n).join('\n')); return; } catch {} } dire('◌ pas encore de journal'); }
function aide() {
  dire(`xb serveur-mc : ton serveur Minecraft du nexus, sur ta machine
  xb serveur-mc lancer             l'installe la première fois, puis l'ouvre
  xb serveur-mc arreter [--tout]   enregistre le monde et s'arrête (--tout : le lien avec le ploxion aussi)
  xb serveur-mc etat               ouvert ou non, qui joue, l'adresse à donner
  xb serveur-mc inviter <pseudo> [--admin]   liste blanche : sans invitation, personne n'entre
  xb serveur-mc maj                la dernière version ; le monde est sauvegardé avant, et gardé
  xb serveur-mc journal [lignes]
  xb serveur-mc installer          seulement l'installer
  réglages : --memoire 4 (Go) · --port 25565 · --sans-nexus (pas de bouton sur le web)
  tout est dans ${D}`);
}

// ---------------------------------------------------------------- le programme qui tient le serveur
async function cloudflared() {
  const n = 'cloudflared' + (WIN ? '.exe' : ''), dir = path.join(os.homedir(), '.xb', 'bin'), bin = path.join(dir, n); if (fs.existsSync(bin)) return bin;
  if (spawnSync('cloudflared', ['--version'], { windowsHide: true }).status === 0) return 'cloudflared';
  const a = { x64: 'amd64', arm64: 'arm64' }[process.arch], v = WIN ? 'cloudflared-windows-amd64.exe' : MAC ? 'cloudflared-darwin-' + a + '.tgz' : 'cloudflared-linux-' + a;
  const x = JSON.parse(await prendre('https://api.github.com/repos/cloudflare/cloudflared/releases/latest')).assets.find((y) => y.name === v); if (!x || !/^sha256:/.test(x.digest || '')) stop('cloudflared introuvable pour cette machine');
  fs.mkdirSync(dir, { recursive: true }); const f = MAC ? path.join(dir, v) : bin; await prendreVers(x.browser_download_url, f, 'sha256', x.digest.slice(7)); if (MAC) { const e = tar(['-xzf', f, '-C', dir]); fs.rmSync(f); if (e) stop(e); } if (!WIN) fs.chmodSync(bin, 0o755); return bin;
}
async function tourner() {
  if (await pont('GET', '/etat')) return dire('déjà lancé'); reparer();
  const k = compte(), c0 = conf(), web = !!k.jeton && !args['sans-nexus'] && c0.nexus !== false, E = { serveur: 'arrete', joueurs: [], erreur: '', depuis: 0, maj: '', nexus: '' };
  const lignes = []; let n = 0, enfant = null, voulu = false, chutes = 0, attentes = [], cleCompte = '', tunnel = null, fini = false, relance = null; const cleIci = crypto.randomBytes(32).toString('base64url');
  const noter = (t) => dire(new Date().toISOString().slice(0, 19) + ' ' + t);
  const ligne = (x) => { lignes.push({ n: ++n, t: Date.now(), x: x.slice(0, 400) }); if (lignes.length > 400) lignes.shift(); };
  const envoyer = (t) => { if (enfant?.stdin.writable) enfant.stdin.write(t + '\n'); };
  function demarrer() {
    if (enfant) return; clearTimeout(relance); const c = conf(); voulu = true; Object.assign(E, { serveur: 'demarre', joueurs: [], erreur: '', depuis: Date.now() });
    const av = ['-Dnexus.dossier=' + D, '-Xms' + Math.min(1024, c.memoire) + 'M', '-Xmx' + c.memoire + 'M', '-XX:+UseG1GC', '-XX:MaxGCPauseMillis=80', '-XX:+ParallelRefProcEnabled', '-XX:+UseStringDeduplication', ...(fs.existsSync(path.join(S, 'user_jvm_args.txt')) ? ['@user_jvm_args.txt'] : []), '@libraries/net/neoforged/neoforge/' + c.neoforge + '/' + (WIN ? 'win' : 'unix') + '_args.txt', 'nogui'];
    let log = fs.openSync(SORTIE, 'w', 0o600); const p = spawn(c.java, av, { cwd: S, stdio: ['pipe', 'pipe', 'pipe'], windowsHide: true, env: PROPRE }); enfant = p; if (p.pid) fs.writeFileSync(path.join(D, 'java.pid'), String(p.pid)); noter('▶ serveur ' + c.version);
    const fermer = () => { if (log !== null) { fs.closeSync(log); log = null; } };
    const suivre = (flux) => readline.createInterface({ input: flux }).on('line', (l) => {
      if (log !== null) fs.writeSync(log, l + '\n'); ligne(l); attentes.slice().forEach((f) => f(l)); const x = comprendre(l); if (!x) return;
      if (x.pret && E.serveur === 'demarre') { E.serveur = 'pret'; noter('◉ ouvert'); fermer(); setTimeout(() => { if (enfant === p) chutes = 0; }, 600000).unref(); }
      if (x.entre && !E.joueurs.includes(x.entre)) E.joueurs.push(x.entre); if (x.sort) E.joueurs = E.joueurs.filter((y) => y !== x.sort);
    });
    suivre(p.stdout); suivre(p.stderr); p.stdin.on('error', () => {});
    let parti = false; const partir = (code) => {
      if (parti) return; parti = true; fermer(); enfant = null; E.joueurs = []; fs.rmSync(path.join(D, 'java.pid'), { force: true }); noter('■ sorti (' + code + ')'); if (!voulu) { E.serveur = 'arrete'; return; }
      const jamais = E.serveur === 'demarre'; if (jamais || ++chutes > 3) { voulu = false; E.serveur = 'erreur'; E.erreur = jamais ? 'le serveur s\'est arrêté en démarrant' : 'le serveur est tombé plusieurs fois de suite'; } else { E.serveur = 'demarre'; E.erreur = 'il est tombé, il repart'; relance = setTimeout(demarrer, 10000); }
    }; p.on('exit', partir); p.on('error', (e) => partir(e.code));
  }
  function arreterServeur() { voulu = false; clearTimeout(relance); if (!enfant) { E.serveur = 'arrete'; return; } E.serveur = 'arret'; envoyer('stop'); }
  async function quitter() { if (fini) return; fini = true; const p = enfant; arreterServeur(); if (p) { const t = setTimeout(() => p.kill('SIGKILL'), 120000); await new Promise((ok) => p.on('exit', ok)); clearTimeout(t); } tunnel?.kill(); fs.rmSync(VU, { force: true }); noter('fin'); process.exit(0); }
  const commande = (t, oui, non) => new Promise((ok) => { const f = (l) => { if (oui.test(l)) finir({ ok: true }); else if (non.test(l)) finir({ ok: false, erreur: 'aucun compte Minecraft Java ne porte ce pseudo' }); }, finir = (r) => { clearTimeout(d); attentes = attentes.filter((x) => x !== f); ok(r); }, d = setTimeout(() => finir({ ok: false, erreur: 'le serveur n\'a pas répondu' }), 15000); attentes.push(f); envoyer(t); });
  async function ordre(o, ici) {
    if (o.op === 'demarrer') { if (fini || E.serveur === 'arret') return { ok: false, erreur: 'il s\'arrête : attends un instant' }; if (!enfant && !(await portLibre(+prop('server-port')))) return { ok: false, erreur: 'le port ' + prop('server-port') + ' est déjà pris sur cette machine' }; chutes = 0; demarrer(); return { ok: true }; }
    if (o.op === 'arreter') { arreterServeur(); return { ok: true }; }
    if (!ici) return { ok: false, erreur: 'pas depuis le web' };   // tout le reste demande d'être sur la machine
    if (o.op === 'quitter') { setTimeout(quitter, 50); return { ok: true }; }
    if (o.op === 'inviter' && PSEUDO.test(o.nom || '') && E.serveur === 'pret') { const r = await commande('whitelist add ' + o.nom, /\]: (Added .* to the whitelist|Player is already whitelisted)$/, /\]: That player does not exist$/); return r.ok && o.admin ? commande('op ' + o.nom, /\]: (Made .* a server operator|Nothing changed\. The player already is an operator)$/, /\]: That player does not exist$/) : r; }
    return { ok: false, erreur: 'commande inconnue' };
  }
  let adr = null; const lireAdresses = async () => { adr = await donner().catch(() => null); };
  const pourWeb = () => { const c = conf(); return { ok: true, appareil: os.hostname().slice(0, 40), serveur: E.serveur, version: c.version, maj: E.maj, joueurs: E.joueurs, max: +prop('max-players') || 0, erreur: E.erreur, depuis: E.depuis, memoire: c.memoire, port: +prop('server-port'), modpack: c.modpack, adresses: adr?.liste || [], ouvrir: adr?.quoi || '', web, cle: !!cleCompte, sur: prop('online-mode') === 'true' && prop('white-list') === 'true' }; };
  const srv = http.createServer((q, r) => {
    const o = q.headers.origin, rep = (s, j) => { r.writeHead(s, { 'Content-Type': 'application/json; charset=utf-8', 'Cache-Control': 'no-store', 'X-Content-Type-Options': 'nosniff', Vary: 'Origin', ...(o && origineOk(o, k.labo) ? { 'Access-Control-Allow-Origin': o, 'Access-Control-Allow-Headers': 'X-Minecraft, Content-Type', 'Access-Control-Allow-Methods': 'GET, POST', 'Access-Control-Allow-Private-Network': 'true', 'Access-Control-Max-Age': '600' } : {}) }); r.end(j ? JSON.stringify(j) : ''); };
    if (o && !origineOk(o, k.labo)) return rep(403, { ok: false }); if (q.method === 'OPTIONS') return rep(204);
    // la clé d'ici ne passe jamais par le tunnel : Cloudflare ajoute toujours cet en-tête
    const cle = q.headers['x-minecraft'], ici = !q.headers['cf-connecting-ip'] && !q.headers['cf-ray'] && cleEgale(cle, cleIci); if (!ici && !cleEgale(cle, cleCompte)) return rep(401, { ok: false, erreur: 'clé' });
    const u = new URL(q.url, 'http://x');
    if (q.method === 'GET' && u.pathname === '/etat') return rep(200, pourWeb());
    if (q.method === 'GET' && u.pathname === '/journal') { const a = +u.searchParams.get('apres') || 0; return rep(200, { ok: true, lignes: lignes.filter((l) => l.n > a).slice(-200).map((l) => ({ ...l, x: sansAdresse(l.x) })) }); }
    if (q.method !== 'POST' || u.pathname !== '/ordre') return rep(404, { ok: false });
    let b = ''; q.on('data', (x) => { b += x; if (b.length > 2000) q.destroy(); }); q.on('end', async () => { let j; try { j = JSON.parse(b); } catch { return rep(400, { ok: false }); } if (!j || typeof j !== 'object') return rep(400, { ok: false }); rep(200, await ordre(j, ici)); });
  });
  await new Promise((ok, non) => { srv.on('error', non); srv.listen(0, '127.0.0.1', ok); }); const port = srv.address().port; ecrireJ(VU, { pid: process.pid, port, cle: cleIci });
  process.on('SIGTERM', quitter); process.on('SIGINT', quitter); process.on('SIGHUP', () => {});
  if (!args.attendre) demarrer();
  lireAdresses(); setInterval(lireAdresses, 1800000);
  const voirMaj = async () => { try { const m = await manifeste(); E.maj = plusRecente(m.version, conf().version) ? m.version : ''; } catch {} }; voirMaj(); setInterval(voirMaj, 6 * 3600000);
  if (!web) return;
  const api = async (m, ch, corps) => { try { const r = await fetch(k.labo + ch, { method: m, redirect: 'manual', signal: AbortSignal.timeout(15000), headers: { 'X-Xer-Jeton': k.jeton, Accept: 'application/json', ...(corps ? { 'Content-Type': 'application/json' } : {}) }, body: corps ? JSON.stringify(corps) : undefined }); return { s: r.status, t: await r.text() }; } catch { return { s: 0, t: '' }; } }, J = (t) => { try { return JSON.parse(t); } catch { return {}; } };
  const chercher = async () => {
    const l = await api('GET', '/px/boxion/files'); if (l.s !== 200) { if (l.s === 401 || l.s === 403) { cleCompte = ''; noter('△ le compte refuse ce jeton (xb init)'); } return; }
    const x = J(l.t), f = (Array.isArray(x) ? x : x.items || []).filter((y) => y?.name === NOM_CLE).sort((a, b) => String(b.savedAt || '').localeCompare(String(a.savedAt || '')))[0]; if (!f) { cleCompte = ''; return; }
    const r = await api('GET', '/px/boxion/file/' + encodeURIComponent(f.id)); if (r.s === 200 && /^[A-Za-z0-9_-]{43}$/.test(r.t.trim())) { if (!cleCompte) noter('✓ relié au ploxion'); cleCompte = r.t.trim(); }
  };
  await chercher(); setInterval(chercher, 30000);
  // un nom au hasard : ni le pseudo ni le nom de la machine ne finissent dans un registre public
  const c = conf(); if (!c.nom) { c.nom = 'minecraft-' + crypto.randomBytes(5).toString('hex'); ecrireJ(CONF, c); }
  let bin; try { bin = await cloudflared(); } catch (e) { noter('△ pas de lien avec le web : ' + e.message); return; }
  while (!fini) {
    tunnel = spawn(bin, ['tunnel', '--no-autoupdate', '--url', 'http://127.0.0.1:' + port], { stdio: ['ignore', 'pipe', 'pipe'], windowsHide: true, env: PROPRE }); let vu = '';
    const lire = async (b) => { const m = String(b).match(/https:\/\/[a-z0-9-]+\.trycloudflare\.com/); if (!m || m[0] === vu || m[0].includes('//api.')) return; vu = m[0]; for (let i = 0; i < 5; i++) { const r = await api('POST', '/xb/appareil/nexus', { nom: c.nom, tunnel: vu }); if (J(r.t).ok) { E.nexus = J(r.t).adresse; return noter('✓ ' + E.nexus); } noter('△ le nexus refuse (' + r.s + ')'); await dodo(20000); } };
    tunnel.stdout.on('data', lire); tunnel.stderr.on('data', lire); await new Promise((ok) => { tunnel.on('exit', ok); tunnel.on('error', ok); }); await dodo(10000);
  }
}

const CMDS = { installer: () => installer(false), lancer, demarrer: lancer, arreter: () => arreter(!!args.tout), etat, maj, journal, inviter: () => inviter(args._[1], !!args.admin), tourner, aide };
if (process.argv[1] && fs.existsSync(process.argv[1]) && fs.realpathSync(process.argv[1]) === fs.realpathSync(MOI)) {
  const q = String(args._[0] || (args.help ? 'aide' : 'etat')).normalize('NFD').replace(/[\u0300-\u036f]/g, '');
  try { if (args.help) aide(); else if (!Object.hasOwn(CMDS, q)) { aide(); process.exitCode = 1; } else await CMDS[q](); } catch (e) { dire('✗ ' + (e instanceof Arret ? e.message : e.stack)); process.exitCode = 1; }
}
