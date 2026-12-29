// Banc d'essai seulement, jamais livré : de quoi voir quelque chose sur une île vide. Une maison, des bêtes, un faux joueur qui se promène.
using System.Collections.Generic;
using UnityEngine;

namespace Carbon.Plugins {
    [Info("EssaiNexus", "Iris", "0.1.0")]
    public class EssaiNexus : CarbonPlugin {
        readonly List<BaseEntity> _l = new List<BaseEntity>(); BasePlayer _j; Vector3 _o; float _t;
        const string C = "assets/prefabs/building core/";
        void Unload() { foreach (var e in _l) if (e != null && !e.IsDestroyed) e.Kill(); }
        object OnEntityTakeDamage(BaseCombatEntity e, HitInfo i) { return _l.Contains(e) ? (object)true : null; }   // le décor d'essai ne s'entretue pas
        T Creer<T>(string f, Vector3 p, Quaternion q) where T : BaseEntity { var e = GameManager.server.CreateEntity(f, p, q) as T; if (e == null) { Puts("inconnu : " + f); return null; } e.enableSaving = false; var s = e as StabilityEntity; if (s != null) s.grounded = true; e.Spawn(); _l.Add(e); return e; }
        void Bloc(string n, Vector3 p, Quaternion q, BuildingGrade.Enum g) { var b = Creer<BuildingBlock>(C + n + "/" + n + ".prefab", p, q); if (b == null) return; b.SetGrade(g); b.SetHealthToMax(); b.SendNetworkUpdateImmediate(); }
        static float H(Vector3 p) { return TerrainMeta.HeightMap.GetHeight(p); }

        [ConsoleCommand("essai.maison")] void Maison(ConsoleSystem.Arg a) {
            var o = new Vector3(a.GetFloat(0), 0, a.GetFloat(1)); var r = Quaternion.Euler(0, a.GetFloat(2), 0); float y = -999; for (int i = -1; i < 4; i++) for (int k = -1; k < 3; k++) y = Mathf.Max(y, H(o + r * new Vector3(i * 3, 0, k * 3))); o.y = y + 0.1f; var P = BuildingGrade.Enum.Stone; var B = BuildingGrade.Enum.Wood; System.Func<float, float, float, Vector3> q = (x, h, z) => o + r * new Vector3(x, h, z);
            for (int i = 0; i < 3; i++) for (int k = 0; k < 2; k++) { Bloc("foundation", q(i * 3, 0, k * 3), r, P); Bloc(i == 2 ? "roof" : "floor", q(i * 3, 3, k * 3), r, i == 2 ? BuildingGrade.Enum.Metal : B); }
            // un mur fait face à son X : l'angle le tourne vers le bord de sa case
            for (int i = 0; i < 3; i++) { Bloc(i == 1 ? "wall.doorway" : "wall.window", q(i * 3, 0, -1.5f), r * Quaternion.Euler(0, 90, 0), P); Bloc("wall", q(i * 3, 0, 4.5f), r * Quaternion.Euler(0, -90, 0), P); } for (int k = 0; k < 2; k++) { Bloc("wall", q(-1.5f, 0, k * 3), r * Quaternion.Euler(0, 180, 0), P); Bloc("wall.window", q(7.5f, 0, k * 3), r, P); } var dit = ""; for (int i = 0; i < 4; i++) { Bloc("foundation.steps", q(3, -1.4f - i * 1.5f, -4.5f - i * 3), r * Quaternion.Euler(0, -90, 0), P); var pied = q(3, -1.4f - i * 1.5f, -4.5f - i * 3); dit += " " + (pied.y - H(pied)).ToString("0.00"); if (pied.y < H(pied)) break; }
            Creer<Door>("assets/prefabs/building/door.hinged/door.hinged.wood.prefab", q(3, 0, -1.5f), r * Quaternion.Euler(0, 90, 0)); Creer<BaseEntity>("assets/prefabs/deployable/large wood storage/box.wooden.large.prefab", q(0, 0.05f, 3.4f), r); Creer<BaseEntity>("assets/prefabs/deployable/furnace/furnace.prefab", q(6, 0.05f, 3), r); Creer<BaseEntity>("assets/prefabs/deployable/campfire/campfire.prefab", new Vector3(q(8, 0, -6).x, H(q(8, 0, -6)), q(8, 0, -6).z), r); a.ReplyWith("maison posée, pied de chaque volée au-dessus du sol :" + dit);
        }
        [ConsoleCommand("essai.bloc")] void UnBloc(ConsoleSystem.Arg a) { var p = new Vector3(a.GetFloat(1), a.GetFloat(2), a.GetFloat(3)); Bloc(a.GetString(0), p, Quaternion.Euler(0, a.GetFloat(4), 0), BuildingGrade.Enum.Wood); a.ReplyWith("posé"); }
        [ConsoleCommand("essai.battant")] void Battant(ConsoleSystem.Arg a) { foreach (var e in _l) { var d = e as Door; if (d == null || d.IsDestroyed) continue; d.SetOpen(!d.IsOpen()); a.ReplyWith(d.IsOpen() ? "ouverte" : "fermée"); } }
        [ConsoleCommand("essai.betes")] void Betes(ConsoleSystem.Arg a) {
            var o = new Vector3(a.GetFloat(0), 0, a.GetFloat(1)); int i = 0; foreach (var f in new[] { "bear/bear", "stag/stag", "boar/boar", "chicken/chicken", "wolf/wolf2", "stag/stag", "chicken/chicken" }) { var p = o + Quaternion.Euler(0, i * 51, 0) * Vector3.forward * (4 + i % 3 * 3); p.y = H(p); Creer<BaseEntity>("assets/rust.ai/agents/" + f + ".prefab", p, Quaternion.Euler(0, i * 80, 0)); i++; } a.ReplyWith("bêtes posées");
        }
        [ConsoleCommand("essai.joueur")] void Joueur(ConsoleSystem.Arg a) {
            _o = new Vector3(a.GetFloat(0), 0, a.GetFloat(1)); _j = Creer<BasePlayer>("assets/prefabs/player/player.prefab", _o + Vector3.up * H(_o), Quaternion.identity); if (_j.IsSleeping()) _j.EndSleeping(); timer.Every(0.05f, () => { if (_j == null || _j.IsDestroyed) return; _t += 0.05f; var p = _o + new Vector3(Mathf.Cos(_t * 0.6f), 0, Mathf.Sin(_t * 0.6f)) * 4; p.y = H(p); _j.MovePosition(p); _j.OverrideViewAngles(new Vector3(0, -_t * 0.6f * Mathf.Rad2Deg, 0)); }); a.ReplyWith("joueur posé");
        }
        [ConsoleCommand("essai.mesure")] void Mesure(ConsoleSystem.Arg a) { var l = new SortedDictionary<string, string>(); foreach (var x in BaseNetworkable.serverEntities) { var e = x as BaseEntity; if (e == null) continue; int n = 0; string v; if (l.TryGetValue(e.ShortPrefabName, out v)) n = int.Parse(v.Split(' ')[0]); l[e.ShortPrefabName] = (n + 1) + " " + e.GetType().Name + " " + e.bounds.min.ToString("0.00") + e.bounds.max.ToString("0.00"); } var s = ""; foreach (var x in l) s += x.Key + " : " + x.Value + "\n"; a.ReplyWith(s); }
        [ConsoleCommand("essai.autour")] void Autour(ConsoleSystem.Arg a) { var o = new Vector3(a.GetFloat(0), 0, a.GetFloat(1)); var s = ""; foreach (var x in BaseNetworkable.serverEntities) { var e = x as BaseEntity; if (e == null) continue; var d = e.transform.position - o; d.y = 0; if (d.magnitude < a.GetFloat(2, 15)) s += d.x.ToString("0.0") + " " + d.z.ToString("0.0") + " y " + e.transform.position.y.ToString("0.0") + " " + e.PrefabName + " " + e.GetType().Name + " " + e.bounds.size + "\n"; } a.ReplyWith(s); }
        /// La forme d'une pièce vue d'en haut : ses hauteurs tous les 0,75 m, x en colonnes, z en lignes.
        [ConsoleCommand("essai.profil")] void Profil(ConsoleSystem.Arg a) {
            var s = ""; foreach (var n in a.GetString(0).Split(',')) { var o = new Vector3(0, 400, 0); var b = GameManager.server.CreateEntity(C + n + "/" + n + ".prefab", o, Quaternion.identity) as BuildingBlock; if (b == null) { s += n + " inconnu\n"; continue; } b.enableSaving = false; b.grounded = true; b.Spawn(); b.SetGrade(BuildingGrade.Enum.Stone); Physics.SyncTransforms(); s += n + " " + b.bounds.min + b.bounds.max + "\n";
                for (float z = -3; z <= 3.01f; z += 0.75f) { s += "  z " + z.ToString("0.00") + " :"; for (float x = -3; x <= 3.01f; x += 0.75f) { RaycastHit h; s += Physics.Raycast(o + new Vector3(x + 0.01f, 8, z + 0.01f), Vector3.down, out h, 14, 1 << 21) ? " " + (h.point.y - o.y).ToString("0.0") : "  . "; } s += "\n"; } b.Kill(); } a.ReplyWith(s);
        }
        [ConsoleCommand("essai.qui")] void Qui(ConsoleSystem.Arg a) { var s = "comptés " + BasePlayer.activePlayerList.Count + ", bots " + BasePlayer.bots.Count + "\n"; foreach (var x in BaseNetworkable.serverEntities) { var p = x as BasePlayer; if (p != null && !p.IsNpc) s += p.displayName + " " + p.GetType().Name + " " + p.transform.position + " vie " + p.health + " habits " + p.inventory.containerWear.itemList.Count + " sol " + p.modelState.onground + "\n"; } a.ReplyWith(s); }
        [ConsoleCommand("essai.taper")] void Taper(ConsoleSystem.Arg a) { foreach (var x in BaseNetworkable.serverEntities) { var p = x as BasePlayer; if (p != null && p.displayName == "Visiteur") { p.Hurt(50); a.ReplyWith(p.displayName + " : " + p.health); return; } } }
    }
}
