// node outils/essai-serveur-mc.mjs : les règles de serveur/serveur-mc.mjs, sans réseau (moins d'une seconde)
import assert from 'node:assert/strict';
import { memoireAuto, memoireLue, sansAdresse, plusRecente, cleEgale, origineOk, comprendre, cheminSur, adresses } from '../serveur/serveur-mc.mjs';
assert.deepEqual([2000, 3900, 8000, 16000, 64000].map(memoireAuto), [0, 2048, 3584, 6144, 6144]);
assert.deepEqual(['4', '1.5', '1,5g', '2048', '3000M', 'x'].map(memoireLue), [4096, 1536, 1536, 2048, 3000, 0]);
assert.equal(sansAdresse('jeb_[/203.0.113.9:51234] logged in'), 'jeb_[[adresse]] logged in');
assert.ok(!/2001|db8/.test(sansAdresse('jeb_[/[2001:db8:0:0:0:0:0:1]:51234] logged in'))); assert.ok(!/2001|db8/.test(sansAdresse('x 2001:db8::1 y')));
assert.equal(sansAdresse('[12:34:56] [Server thread/INFO] ok'), '[12:34:56] [Server thread/INFO] ok');
assert.ok(plusRecente('0.70.0', '0.69.9') && plusRecente('1.0.0', '0.99.0') && !plusRecente('0.70.0', '0.70.0') && !plusRecente('0.9.0', '0.10.0'));
assert.ok(!cleEgale('', '') && !cleEgale(undefined, undefined) && cleEgale('a'.repeat(43), 'a'.repeat(43)) && !cleEgale('a'.repeat(43), 'b'.repeat(43)));
assert.ok(origineOk('https://labo.j0bot.ch', 'https://labo.j0bot.ch') && origineOk('http://localhost:8000', '') && !origineOk('https://exemple.org', 'https://labo.j0bot.ch') && !origineOk('null', '') && !origineOk('https://127.0.0.1.exemple.org', ''));
const L = '[12:00:00] [Server thread/INFO] [minecraft/MinecraftServer]: ';
assert.deepEqual(comprendre(L + 'jeb_ joined the game'), { entre: 'jeb_' }); assert.deepEqual(comprendre(L + 'jeb_ left the game'), { sort: 'jeb_' });
assert.deepEqual(comprendre('[12:00:00] [Server thread/INFO] [minecraft/DedicatedServer]: Done (12.345s)! For help, type "help"'), { pret: true });
assert.equal(comprendre(L + '<jeb_> Notch joined the game'), null); assert.equal(comprendre(L + '[jeb_] Notch joined the game'), null);
assert.ok(cheminSur('data/atelier/x.json') && !['../x', '/etc/x', 'a/../b', 'a\\b', '.x', 'a//b', 'C:/x', ''].some(cheminSur));
assert.match(adresses(25565, '203.0.113.9', ['192.168.1.20']).quoi, /redirige le port TCP 25565 vers 192\.168\.1\.20/); assert.ok(adresses(25565, '203.0.113.9', ['203.0.113.9']).direct);
console.log('✓ les règles tiennent');
