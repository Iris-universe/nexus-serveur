// Un serveur Rust privé devient un univers du nexus. Greffon Carbon : tout se passe sur le serveur, le client des joueurs n'est ni modifié ni même prévenu.
// Il lit la partie et ne la change pas : le cadre de la porte et les corps des visiteurs sont les seules choses qu'il y met, et rien n'en est sauvegardé.
using System;
using System.Collections;
using System.Collections.Generic;
using System.Diagnostics;
using System.Globalization;
using System.IO;
using System.Linq;
using System.Runtime.InteropServices;
using Iris.Nexus;
using Newtonsoft.Json;
using UnityEngine;

namespace Carbon.Plugins {
    [Info("NexusUnivers", "Iris", "0.1.0")]
    [Description("Non officiel. Ouvre ce serveur au multivers du nexus, avec des formes simples.")]
    public unsafe class NexusUnivers : CarbonPlugin {
        // --- réglages ---
        sealed class Reglages {
            public string Nom = "Une île de Rust"; public bool Ouvert = false; public bool SurInvitation = true;
            public float RayonMarche = 100, RayonVie = 180, RayonVue = 600; public float[] Porte;   // x, y, z, angle (degrés) du côté où l'on arrive
        }
        Reglages _r = new Reglages();
        protected override void LoadDefaultConfig() { _r = new Reglages(); SaveConfig(); }
        protected override void LoadConfig() { base.LoadConfig(); try { _r = Config.ReadObject<Reglages>() ?? new Reglages(); } catch (Exception) { _r = new Reglages(); } SaveConfig(); }
        protected override void SaveConfig() { Config.WriteObject(_r, true); }

        [DllImport("libdl.so.2")] static extern IntPtr dlopen(string f, int mode);
        [DllImport("kernel32", CharSet = CharSet.Unicode)] static extern IntPtr LoadLibraryW(string f);
        string Dossier { get { return Path.Combine(Carbon.Core.Defines.GetDataFolder(), "nexus"); } }

        IntPtr _v; Coroutine _travail; string _dit = "", _invitation = ""; bool _pret, _change; float _calme; Vector3 _p; float _angle; readonly Stopwatch _tranche = new Stopwatch();
        readonly List<BaseEntity> _cadre = new List<BaseEntity>(); readonly Dictionary<uint, BasePlayer> _venus = new Dictionary<uint, BasePlayer>(); readonly HashSet<ulong> _notres = new HashSet<ulong>(); readonly Dictionary<string, ulong> _cibles = new Dictionary<string, ulong>();

        void OnServerInitialized() {
            Directory.CreateDirectory(Dossier); bool w = Application.platform == RuntimePlatform.WindowsPlayer || Application.platform == RuntimePlatform.WindowsServer; var f = Path.Combine(Dossier, w ? "nexus_pont.dll" : "libnexus_pont.so");
            // chargée par son chemin entier ; ensuite DllImport la retrouve par son nom
            if (!File.Exists(f) || (w ? LoadLibraryW(f) : dlopen(f, 0x102)) == IntPtr.Zero) { PrintError("il manque " + f + " (ou elle ne va pas avec ce système)"); return; }
            if (!Coeur.Ouvrir(Dossier)) { PrintError(Coeur.Souci); return; } timer.Every(0.05f, Tour); if (_r.Ouvert) Ouvrir();
        }
        void Unload() { Fermer(); Coeur.Fermer(); }

        // --- commandes : console du serveur, RCON, ou un administrateur dans le jeu ---
        [ConsoleCommand("nexus.ouvrir")] void COuvrir(ConsoleSystem.Arg a) { if (!Permis(a)) return; _r.Ouvert = true; SaveConfig(); Ouvrir(); a.ReplyWith("nexus : j'ouvre ; nexus.etat dit la suite"); }
        [ConsoleCommand("nexus.fermer")] void CFermer(ConsoleSystem.Arg a) { if (!Permis(a)) return; _r.Ouvert = false; SaveConfig(); Fermer(); a.ReplyWith("nexus : fermé"); }
        [ConsoleCommand("nexus.etat")] void CEtat(ConsoleSystem.Arg a) { if (Permis(a)) a.ReplyWith(Etat()); }
        [ConsoleCommand("nexus.porte")] void CPorte(ConsoleSystem.Arg a) {
            if (!Permis(a)) return; var l = Enumerable.Range(0, 3).Where(i => a.HasArgs(i + 1)).Select(i => a.GetFloat(i, 0)).ToArray(); var j = a.Player();
            if (l.Length >= 3) _r.Porte = new[] { l[0], Hauteur(new Vector3(l[0], 0, l[1])), l[1], l[2] }; else if (j != null) { var d = Quaternion.Euler(0, j.eyes.rotation.eulerAngles.y, 0); var p = j.transform.position + d * Vector3.forward * 3; _r.Porte = new[] { p.x, Sous(p, j.transform.position.y), p.z, d.eulerAngles.y + 180 }; } else _r.Porte = Chercher();
            SaveConfig(); if (_r.Ouvert) Ouvrir(); a.ReplyWith("nexus : la porte est en " + string.Join(" ", _r.Porte.Select(x => x.ToString("0.0", CultureInfo.InvariantCulture))));
        }
        static bool Permis(ConsoleSystem.Arg a) { return a.Connection == null || a.IsAdmin; }
        string Etat() { if (_v == IntPtr.Zero) return "nexus : fermé " + Coeur.Souci; if (!_pret) return "nexus : je dessine l'île…"; var e = Nx.S(Nx.nx_vivant_etat(_v)); int n = _tours % 1200; return e.TrimEnd('}') + ",\"ms_par_releve\":" + F(n > 0 ? _cout / n : 0) + ",\"pire_ms\":" + F(_pire) + "}"; }

        static float Hauteur(Vector3 p) { return TerrainMeta.HeightMap.GetHeight(p); }
        const int Solide = 1 | 1 << 8 | 1 << 16 | 1 << 21 | 1 << 23;   // Default, Deployed, World, Construction, Terrain
        static float Sous(Vector3 p, float y) { RaycastHit h; return Physics.Raycast(new Vector3(p.x, y + 1.5f, p.z), Vector3.down, out h, 6, Solide, QueryTriggerInteraction.Ignore) ? h.point.y : Hauteur(p); }
        /// Un endroit plat, au sec, dégagé, avec de quoi voir autour.
        float[] Chercher() {
            var m = TerrainMeta.Size.x / 2; float mieux = float.MinValue; float[] r = null; var h = new System.Random(7);
            for (int i = 0; i < 4000; i++) { var p = new Vector3((float)(h.NextDouble() * 2 - 1) * m * 0.8f, 0, (float)(h.NextDouble() * 2 - 1) * m * 0.8f); p.y = Hauteur(p); if (p.y < 2.5f || p.y > 60) continue; float bas = p.y, haut = p.y; for (int k = 0; k < 8; k++) { float y = Hauteur(p + Quaternion.Euler(0, k * 45, 0) * Vector3.forward * 3); bas = Mathf.Min(bas, y); haut = Mathf.Max(haut, y); } if (haut - bas > 0.7f || Physics.CheckSphere(p + Vector3.up * 3, 2.4f, Solide | 1 << 30, QueryTriggerInteraction.Ignore)) continue;
                float s = -(haut - bas) * 6; for (int k = 0; k < 24; k++) { var q = p + Quaternion.Euler(0, k * 15, 0) * Vector3.forward * (15 + k % 4 * 15); q.y = Hauteur(q); if (Physics.CheckSphere(q + Vector3.up * 2, 4, 1 << 16, QueryTriggerInteraction.Ignore)) s += 1; if (Mathf.Abs(q.y - p.y) > 12) s -= 0.7f; if (q.y < 0) s += 0.3f; } if (s > mieux) { mieux = s; r = new[] { p.x, p.y, p.z, k0(p) }; } }
            return r ?? new[] { 0f, Hauteur(Vector3.zero), 0f, 0f };
        }
        /// Elle regarde du côté le plus plat et le plus dégagé.
        static float k0(Vector3 p) { float a = 0, m = float.MaxValue; for (int k = 0; k < 16; k++) { float s = 0; for (int d = 4; d <= 24; d += 4) s += Mathf.Abs(Hauteur(p + Quaternion.Euler(0, k * 22.5f, 0) * Vector3.forward * d) - p.y); for (int j = -1; j <= 1; j++) { RaycastHit h; if (Physics.Raycast(p + Vector3.up * 1.6f, Quaternion.Euler(0, k * 22.5f + j * 18, 0) * Vector3.forward, out h, 60, Solide, QueryTriggerInteraction.Ignore)) s += (60 - h.distance) * 0.4f; } if (s < m) { m = s; a = k * 22.5f; } } return a; }

        // --- ouvrir : dessiner l'île, par tranches de quelques millisecondes ---
        void Ouvrir() { Fermer(); if (Coeur.Monde == IntPtr.Zero) return; if (_r.Porte == null || _r.Porte.Length < 4) { _r.Porte = Chercher(); SaveConfig(); } _p = new Vector3(_r.Porte[0], _r.Porte[1], _r.Porte[2]); _angle = _r.Porte[3]; Cadre(); _travail = ServerMgr.Instance.StartCoroutine(Dessiner()); }
        void Fermer() {
            if (_travail != null && ServerMgr.Instance != null) ServerMgr.Instance.StopCoroutine(_travail); _travail = null; _pret = false; foreach (var c in _venus.Values) Partir(c); _venus.Clear(); foreach (var e in _cadre) if (e != null && !e.IsDestroyed) e.Kill(); _cadre.Clear(); _notres.Clear();
            _suivis.Clear(); _libres.Clear(); _id = 0; _formes.Clear(); _corps.Clear(); _cibles.Clear(); _neufs = 0; if (_v != IntPtr.Zero) { Nx.nx_vivant_fermer(_v); _v = IntPtr.Zero; } _dit = "";
        }
        bool Assez() { if (_tranche.ElapsedMilliseconds < 8) return false; return true; }

        void Cadre() {
            var q = Quaternion.Euler(0, _angle + 90, 0); var e = GameManager.server.CreateEntity("assets/prefabs/building core/wall.frame/wall.frame.prefab", _p - Vector3.up * 0.05f, q) as BuildingBlock; if (e == null) return; e.enableSaving = false; e.grounded = true; e.Spawn(); e.SetGrade(BuildingGrade.Enum.Wood); e.SetHealthToMax(); e.SendNetworkUpdateImmediate(); Garder(e);
            foreach (float x in new[] { -1.75f, 1.75f }) { var p = _p + Quaternion.Euler(0, _angle, 0) * new Vector3(x, 0, 0.5f); p.y = Sous(p, _p.y); var l = GameManager.server.CreateEntity("assets/prefabs/deployable/lantern/lantern.deployed.prefab", p, q); if (l == null) continue; l.enableSaving = false; l.Spawn(); l.SetFlagLocal(BaseEntity.Flags.On, true, false); l.SendNetworkUpdateImmediate(); Garder(l); }
        }
        void Garder(BaseEntity e) { _cadre.Add(e); _notres.Add(e.net.ID.Value); }

        static string T(int rvb) { var c = Dessin.C(rvb); return "[" + F(c.r) + "," + F(c.g) + "," + F(c.b) + "]"; }
        static string F(double x) { return x.ToString("0.####", CultureInfo.InvariantCulture); }
        IEnumerator Dessiner() {
            var debut = Stopwatch.StartNew(); _tranche.Restart(); float heure = TOD_Sky.Instance != null ? TOD_Sky.Instance.Cycle.Hour : 12; bool nuit = heure < 6.3f || heure > 19.2f, dore = !nuit && (heure < 8 || heure > 17.5f);
            string plus = "", id = _r.Nom; var ec = Environment.GetEnvironmentVariable("NEXUS_ECOUTE"); if (!string.IsNullOrEmpty(ec)) plus += ",\"ecoute\":" + Json.Dire(ec); var w = (Environment.GetEnvironmentVariable("NEXUS_VOISIN") ?? "").Split('='); if (w.Length == 3) { id = w[0]; plus += ",\"voisins\":{" + Json.Dire(w[1]) + ":" + Json.Dire(w[2]) + "}"; }   // un banc d'essai seulement
            var ciel = nuit ? new[] { 0x0a1020, 0x1c2738, 0x10141a } : dore ? new[] { 0x4a6c98, 0xe0b080, 0x5a5048 } : new[] { 0x4b82bd, 0xb6cbd8, 0x59605a };
            var o = "{\"nom\":" + Json.Dire(_r.Nom) + ",\"id\":" + Json.Dire(id) + ",\"invitation\":" + (_r.SurInvitation ? "true" : "false") + ",\"seul\":" + (Coeur.Seul ? "true" : "false") + ",\"porte\":[" + F(_p.x) + "," + F(_p.y) + "," + F(-_p.z) + "],\"yaw\":" + F(_angle - 180)
                + ",\"ciel\":{\"haut\":" + T(ciel[0]) + ",\"horizon\":" + T(ciel[1]) + ",\"bas\":" + T(ciel[2]) + "},\"brouillard\":{\"couleur\":" + T(ciel[1]) + ",\"debut\":" + F(_r.RayonVue * 0.35) + ",\"fin\":" + F(_r.RayonVue * 1.6) + "},\"sans_soleil\":true,\"voyageur\":{\"hauteur\":1.8,\"oeil\":1.6,\"largeur\":0.6,\"marche\":3.4,\"course\":5.8,\"gravite\":22,\"saut\":7,\"marche_haute\":0.6}" + plus + "}";
            var v = Nx.nx_vivant_creer(Coeur.Monde, Nx.T(o)); if (v == IntPtr.Zero) { PrintError("l'univers ne s'ouvre pas"); yield break; } _v = v;
            Soleil(nuit, dore);
            var murs = new List<Vector3>(); _murs = murs; _boites.Clear();
            foreach (var x in Terrain()) { if (Assez()) { yield return null; _tranche.Restart(); } } long t1 = debut.ElapsedMilliseconds;
            foreach (var x in Masses()) { if (Assez()) { yield return null; _tranche.Restart(); } } long t2 = debut.ElapsedMilliseconds;
            foreach (var x in Vegetation()) { if (Assez()) { yield return null; _tranche.Restart(); } }
            foreach (var x in Suivre(true)) { if (Assez()) { yield return null; _tranche.Restart(); } }
            Finir(murs);
            Relever(); Nx.nx_vivant_ouvrir(v); _pret = true; _change = false; _travail = null; Puts("dessiné en " + debut.ElapsedMilliseconds + " ms (sol " + t1 + ", masses " + (t2 - t1) + ") : " + murs.Count / 3 + " triangles et " + _boites.Count / 6 + " dalles de murs, " + _arbres + " arbres et pierres, " + _suivis.Count + " choses");
        }
        void Soleil(bool nuit, bool dore) {
            var l = new NxVLumiere { force = nuit ? 0.5f : dore ? 2.4f : 3f, soleil = 1 }; var d = Quaternion.Euler(nuit ? 50 : dore ? 22 : 52, 35, 0) * Vector3.forward; Repere.V(d, l.p); var c = Dessin.C(nuit ? 0x8fa8d8 : dore ? 0xffd0a0 : 0xfff2dc); l.couleur[0] = c.r; l.couleur[1] = c.g; l.couleur[2] = c.b; Nx.nx_vivant_lumiere(_v, &l);
        }
        void Finir(List<Vector3> murs) { fixed (float* q = Plat(murs)) Nx.nx_vivant_murs(_v, q, (uint)(murs.Count / 3)); var bo = _boites.ToArray(); fixed (float* q = bo) Nx.nx_vivant_boites(_v, q, (uint)(bo.Length / 6)); float* z = stackalloc float[3]; Repere.V(_p + Vector3.up, z); Nx.nx_vivant_cible(_v, Nx.T("signe"), z, 3, Nx.T("Faire signe")); }
        static float[] Plat(List<Vector3> l) { var r = new float[Math.Max(l.Count * 3, 1)]; for (int i = 0; i < l.Count; i++) { r[i * 3] = l[i].x; r[i * 3 + 1] = l[i].y; r[i * 3 + 2] = -l[i].z; } return r; }
        List<Vector3> _murs; int _arbres; readonly List<float> _boites = new List<float>();
        void Boite(Vector3 a, Vector3 b) { _boites.Add(a.x); _boites.Add(a.y); _boites.Add(-b.z); _boites.Add(b.x); _boites.Add(b.y); _boites.Add(-a.z); }
        float Loin(Vector3 p) { return Mathf.Max(Mathf.Abs(p.x - _p.x), Mathf.Abs(p.z - _p.z)); }
        void Fixe(int forme, Matrix4x4 m) { if (forme < 0) return; float* f = stackalloc float[12]; Repere.M(m, f); Nx.nx_vivant_fixe(_v, (uint)forme, f); }

        // --- le sol ---
        static readonly int[] Sols = { 0x6b563c, 0xe6ebee, 0xc9b182, 0x77726a, 0x6b7a3a, 0x4f5a2e, 0x86806f, 0x7f786c };   // terre, neige, sable, roche, herbe, forêt, cailloux, gravier : dans l'ordre des masques du jeu
        static Color Teinte(Vector3 p) {
            var c = Color.black; float t = 0.001f; for (int i = 0; i < 8; i++) { float k = TerrainMeta.SplatMap.GetSplat(p, 1 << i); c += Dessin.C(Sols[i]) * k; t += k; } c /= t; if (TerrainMeta.TopologyMap.GetTopology(p, TerrainTopology.ROAD)) c = Color.Lerp(c, Dessin.C(0x4a4844), 0.75f); if (p.y < 0) c *= 0.55f; return c * (0.94f + 0.12f * Mathf.PerlinNoise(p.x * 0.23f + 500, p.z * 0.23f + 500));
        }
        IEnumerable Terrain() {
            const int B = 128; float bord = TerrainMeta.Size.x / 2; int n = Mathf.CeilToInt(_r.RayonVue / B); var o = new Vector3(Mathf.Round(_p.x / B) * B, 0, Mathf.Round(_p.z / B) * B); Dessin eau = new Dessin { Alpha = 0.72f, Rugueux = 0.15f }; eau.T(0x1f4a54);
            for (int i = -n; i < n; i++) for (int k = -n; k < n; k++) {
                var c = o + new Vector3(i * B, 0, k * B); if (Mathf.Max(Mathf.Abs(c.x + B / 2), Mathf.Abs(c.z + B / 2)) > bord + B) continue; var mi = c + new Vector3(B / 2, 0, B / 2); float loin = Loin(mi) - B / 2; float pas = loin < 60 ? 2 : loin < 200 ? 4 : 8; int m = (int)(B / pas) + 1; var p = new Vector3[m * m]; var nn = new Vector3[m * m]; var co = new Color[m * m]; float haut = -100;
                for (int a = 0; a < m; a++) { for (int b = 0; b < m; b++) { int q = a * m + b; var w = c + new Vector3(a * pas, 0, b * pas); w.y = Hauteur(w); haut = Mathf.Max(haut, w.y); co[q] = Teinte(w); nn[q] = TerrainMeta.HeightMap.GetNormal(w); p[q] = w - c; } yield return null; } if (haut < -6) continue;
                var d = new Dessin(); for (int a = 0; a + 1 < m; a++) for (int b = 0; b + 1 < m; b++) { int q = a * m + b; d.Sol(p, nn, co, q, q + 1, q + m + 1); d.Sol(p, nn, co, q, q + m + 1, q + m); }
                // une jupe, pour qu'aucune fente ne se voie entre deux finesses
                for (int a = 0; a + 1 < m; a++) foreach (var s in new[] { new[] { a, a + 1 }, new[] { (m - 1) * m + a, (m - 1) * m + a + 1 }, new[] { a * m, (a + 1) * m }, new[] { a * m + m - 1, (a + 1) * m + m - 1 } }) { var dehors = (p[s[0]] + p[s[1]]) / 2 - new Vector3(B / 2f, 0, B / 2f); dehors.y = 0; var b = Vector3.down * 2; d.Tri(p[s[0]], p[s[1]], p[s[1]] + b, dehors, co[s[0]], co[s[1]], co[s[1]]); d.Tri(p[s[0]], p[s[1]] + b, p[s[0]] + b, dehors, co[s[0]], co[s[1]], co[s[0]]); }
                Fixe(d.Donner(_v), Matrix4x4.Translate(c)); yield return null;
                // rivières et lacs : l'eau plus haute que la mer
                for (float x = 0; x < B; x += 4) { for (float z = 0; z < B; z += 4) { var w = c + new Vector3(x + 2, 0, z + 2); float y = TerrainMeta.WaterMap.GetHeight(w); if (y > 0.3f && y > Hauteur(w) + 0.02f) { w.y = y; eau.Quad(w + new Vector3(-2, 0, -2), w + new Vector3(2, 0, -2), w + new Vector3(2, 0, 2), w + new Vector3(-2, 0, 2), Vector3.up); } } }
                yield return null;
            }
            { float l = _r.RayonVue * 2; eau.Quad(new Vector3(_p.x - l, 0, _p.z - l), new Vector3(_p.x + l, 0, _p.z - l), new Vector3(_p.x + l, 0, _p.z + l), new Vector3(_p.x - l, 0, _p.z + l), Vector3.up); Fixe(eau.Donner(_v), Matrix4x4.identity); }
            // où l'on marche : des dalles droites, d'un mètre près de la porte, de deux plus loin ; les voisines de même hauteur n'en font qu'une
            const float Fin = 44; foreach (var pas in new[] { 1f, 2f }) {
                float R = pas == 1 ? Fin : _r.RayonMarche; int m = (int)(R * 2 / pas); var h = new float[m, m]; float x0 = Mathf.Floor(_p.x / 2) * 2 - R, z0 = Mathf.Floor(_p.z / 2) * 2 - R;
                for (int a = 0; a < m; a++) { for (int b = 0; b < m; b++) { var w = new Vector3(x0 + (a + 0.5f) * pas, 0, z0 + (b + 0.5f) * pas); h[a, b] = pas == 2 && Mathf.Abs(a * pas - R + 1) < Fin && Mathf.Abs(b * pas - R + 1) < Fin ? float.NaN : Mathf.Round(Mathf.Max(Hauteur(w), -1.3f) * 16) / 16; } yield return null; }
                for (int a = 0; a < m; a++) { for (int b = 0; b < m; b++) { float y = h[a, b]; if (float.IsNaN(y)) continue; int l = 1, g = 1; while (b + l < m && h[a, b + l] == y) l++; while (a + g < m) { bool pareil = true; for (int k = 0; k < l && pareil; k++) pareil = h[a + g, b + k] == y; if (!pareil) break; g++; } for (int i = 0; i < g; i++) for (int k = 0; k < l; k++) h[a + i, b + k] = float.NaN; Boite(new Vector3(x0 + a * pas, y - 3, z0 + b * pas), new Vector3(x0 + (a + g) * pas, y, z0 + (b + l) * pas)); } yield return null; }
            }
        }

        // --- roches et lieux abandonnés ---
        const int Monde = 1 | 1 << 16; readonly Collider[] _touches = new Collider[16];
        static int Matiere(Collider c) {
            var n = ((c.sharedMaterial != null ? c.sharedMaterial.name : "") + " " + c.name).ToLowerInvariant(); Func<string[], bool> a = l => l.Any(x => n.Contains(x));
            if (a(new[] { "rock", "cliff", "stone", "boulder", "formation" })) return 0x7a756c; if (a(new[] { "wood", "plank", "log" })) return 0x77593a; if (a(new[] { "rust" })) return 0x7d4e33; if (a(new[] { "metal", "container", "pipe", "tank", "car", "steel" })) return 0x6f7478; if (a(new[] { "asphalt", "road", "tarmac" })) return 0x4a4844; if (a(new[] { "brick" })) return 0x84503f; if (a(new[] { "dirt", "sand", "grass" })) return 0x6b5f42; return 0x8b8a84;
        }
        IEnumerable Masses() {
            const float Pres = 64; var pres = new Relief(1); var loin = new Relief(4); var o = new Vector3(Mathf.Round(_p.x / 32) * 32, 0, Mathf.Round(_p.z / 32) * 32); var pile = new Stack<KeyValuePair<Vector3, float>>(); int R = Mathf.CeilToInt(Mathf.Min(_r.RayonVue, 480) / 32);
            for (int i = -R; i < R; i++) for (int k = -R; k < R; k++) { var c = o + new Vector3(i * 32 + 16, 0, k * 32 + 16); if (Mathf.Abs(c.x) > TerrainMeta.Size.x / 2 || Mathf.Abs(c.z) > TerrainMeta.Size.z / 2) continue; float b = Mathf.Floor((Mathf.Max(Hauteur(c), -8) - 32) / 32) * 32; for (int y = 0; y < 5; y++) pile.Push(new KeyValuePair<Vector3, float>(new Vector3(c.x, b + y * 32 + 16, c.z), 32)); }
            while (pile.Count > 0) {
                yield return null; var x = pile.Pop(); var c = x.Key; float s = x.Value; bool fin = Mathf.Max(Mathf.Abs(c.x - o.x), Mathf.Abs(c.z - o.z)) < Pres; if (c.y + s / 2 < Mathf.Min(Hauteur(c), Hauteur(c + new Vector3(s, 0, s) / 2), Hauteur(c - new Vector3(s, 0, s) / 2)) - s * 0.6f - 1) continue;
                int n = Physics.OverlapBoxNonAlloc(c, Vector3.one * (s / 2 - 0.02f), _touches, Quaternion.identity, Monde, QueryTriggerInteraction.Ignore); if (n == 0) continue; float feuille = fin ? 1 : 4; if (s > feuille) { for (int i = 0; i < 8; i++) pile.Push(new KeyValuePair<Vector3, float>(c + new Vector3((i & 1) - 0.5f, (i >> 1 & 1) - 0.5f, (i >> 2) - 0.5f) * (s / 2), s / 2)); continue; }
                Collider q = null; for (int i = 0; i < n; i++) if (_touches[i].GetComponentInParent<BaseEntity>() == null && !_touches[i].name.ToLowerInvariant().Contains("prevent")) { q = _touches[i]; break; } if (q == null) continue; (fin ? pres : loin).Mettre(Mathf.FloorToInt(c.x / feuille), Mathf.FloorToInt(c.y / feuille), Mathf.FloorToInt(c.z / feuille), Dessin.C(Matiere(q)));
            }
            foreach (var x in pres.Tailler(32)) { Fixe(x.Value.Donner(_v), Matrix4x4.Translate(x.Key)); yield return null; } foreach (var b in pres.Boites()) if (b.max.y > Hauteur(b.center) - 0.3f) Boite(b.min, b.max); foreach (var x in loin.Tailler(48)) { Fixe(x.Value.Donner(_v), Matrix4x4.Translate(x.Key)); yield return null; }
            Puts(pres.Cases + " cases d'un mètre près de la porte, " + loin.Cases + " de quatre mètres au loin");
        }

        // --- arbres, pierres, buissons ---
        readonly Dictionary<string, int> _formes = new Dictionary<string, int>();
        int Forme(string k, Func<Dessin> f) { int r; if (!_formes.TryGetValue(k, out r)) _formes[k] = r = _formes.Count < 330 ? f().Donner(_v) : -1; return r; }
        /// Une plante ou une pierre : sa sorte, et sa hauteur de référence.
        int Plante(BaseEntity e, out float ref_) {
            var n = e.ShortPrefabName.ToLowerInvariant(); int g = (int)(e.net.ID.Value % 3) + 1; ref_ = 10; Func<string, bool> a = n.Contains;
            if (e is TreeEntity) {
                if (a("cactus")) { ref_ = 3; return Forme("cactus", () => new Dessin().T(0x5b7a45).Cone(Vector3.zero, 0.3f, 0.24f, 3, 7).Cone(new Vector3(0.5f, 1.3f, 0), 0.16f, 0.14f, 1.1f, 6).Boite(new Vector3(0.3f, 1.35f, 0), new Vector3(0.5f, 0.22f, 0.22f)).Cone(new Vector3(-0.45f, 0.9f, 0), 0.15f, 0.12f, 0.9f, 6).Boite(new Vector3(-0.28f, 0.98f, 0), new Vector3(0.4f, 0.2f, 0.2f))); }
                if (a("palm")) return Forme("palmier", () => { var d = new Dessin().T(0x8a7355).Cone(Vector3.zero, 0.28f, 0.16f, 9, 6).T(0x6d8a3c); for (int i = 0; i < 9; i++) d.En(new Vector3(0, 9, 0), Quaternion.Euler(24 + i % 3 * 12, i * 40, 0)).Boite(new Vector3(0, 0, 1.6f), new Vector3(0.55f, 0.05f, 3.2f)); return d; });
                if (a("dead") || a("burnt") || a("driftwood")) return Forme("mort" + g, () => { var d = new Dessin().T(0x6e6256).Cone(Vector3.zero, 0.3f, 0.06f, 9, 6); for (int i = 0; i < 6; i++) d.En(new Vector3(0, 3 + i, 0), Quaternion.Euler(55, i * 137 + g * 40, 0)).Cone(Vector3.zero, 0.09f, 0.02f, 2.6f - i * 0.25f, 4); return d; });
                if (a("birch") || a("oak") || a("beech") || a("swamp") || a("jungle") || a("mauritia") || a("trumpet") || a("hura") || a("schizolobium") || a("vine")) { bool bl = a("birch"); return Forme((bl ? "bouleau" : "feuillu") + g, () => { var d = new Dessin().T(bl ? 0xd6d2c4 : 0x5f4a35).Cone(Vector3.zero, 0.3f, 0.12f, 6.5f, 6); int f = bl ? 0x8f9a3e : 0x5c7533; for (int i = 0; i < 5; i++) { float an = i * 2.4f + g, r = i == 0 ? 0 : 1.7f; d.T(Dessin.C(f) * (0.85f + i * 0.07f)).Boule(new Vector3(Mathf.Cos(an) * r, 6.2f + i % 3 * 1.1f, Mathf.Sin(an) * r), new Vector3(2.1f, 1.7f, 2.1f), i * 7 + g, 0.2f); } return d; }); }
                bool neige = a("snow"); return Forme((neige ? "sapinblanc" : "sapin") + g, () => { var d = new Dessin().T(0x57432f).Cone(Vector3.zero, 0.28f, 0.1f, 6, 6); for (int i = 0; i < 5; i++) { float k = 1 - i * 0.17f; d.T(Dessin.C(neige ? 0xb9c8c6 : 0x3d5a33) * (0.8f + i * 0.09f)).Cone(new Vector3(0, 1.7f + i * 1.65f, 0), (2.2f + g * 0.15f) * k, i == 4 ? 0 : 0.5f * k, 2.4f - i * 0.1f, 8); } return d; });
            }
            if (a("ore")) { ref_ = 1.6f; int c = a("sulfur") ? 0xd8c13a : a("metal") ? 0xb0714a : 0x9a958a; return Forme("minerai" + c + g, () => new Dessin().T(0x79746b).Boule(new Vector3(0, 0.6f, 0), new Vector3(1.05f, 0.95f, 1.05f), g * 3, 0.22f).T(c).Boule(new Vector3(0.45f, 0.95f, 0.35f), Vector3.one * 0.38f, g + 5).Boule(new Vector3(-0.5f, 0.75f, 0.4f), Vector3.one * 0.32f, g + 8).Boule(new Vector3(0, 0.9f, -0.6f), Vector3.one * 0.36f, g + 11)); }
            if (e is CollectibleEntity) { ref_ = 1; if (a("mushroom")) return Forme("champignon", () => new Dessin().T(0xd9cdb4).Cone(Vector3.zero, 0.04f, 0.03f, 0.14f, 5).T(0x9a5b3a).Cone(new Vector3(0, 0.12f, 0), 0.12f, 0.02f, 0.08f, 7)); if (a("stone") || a("sulfur") || a("metal")) return Forme("caillou", () => new Dessin().T(0x8d887c).Boule(new Vector3(0, 0.08f, 0), new Vector3(0.2f, 0.14f, 0.18f), 4)); if (a("wood")) return Forme("bois", () => new Dessin().T(0x7a5c3b).Boite(new Vector3(0, 0.08f, 0), new Vector3(0.16f, 0.16f, 0.9f)).Boite(new Vector3(0.18f, 0.08f, 0.05f), new Vector3(0.14f, 0.14f, 0.8f)));
                return Forme("plante", () => { var d = new Dessin().T(0x5f8f3a); for (int i = 0; i < 6; i++) d.En(Vector3.zero, Quaternion.Euler(18, i * 60, 0)).Cone(Vector3.zero, 0.05f, 0.01f, 0.95f, 3); return d; }); }
            if (e is BushEntity || a("bush")) { ref_ = 1.2f; return Forme("buisson" + g, () => new Dessin().T(0x64763a).Boule(new Vector3(0, 0.5f, 0), new Vector3(0.8f, 0.65f, 0.8f), g).Boule(new Vector3(0.5f, 0.35f, 0.3f), Vector3.one * 0.5f, g + 4)); }
            return -1;
        }
        static bool Vegetal(BaseEntity e) { return e is ResourceEntity || e is CollectibleEntity || e is BushEntity; }
        /// Son échelle, d'après sa vraie hauteur.
        static float Taille(BaseEntity e, float ref_) { if (!(e is TreeEntity)) return 1; float h = 0; foreach (var c in e.GetComponentsInChildren<Collider>()) if (!c.isTrigger) h = Mathf.Max(h, c.bounds.max.y - e.transform.position.y); h = Mathf.Max(h, e.bounds.max.y * e.transform.lossyScale.y); return Mathf.Clamp((h > 1 ? h : ref_) / ref_, 0.35f, 2.6f); }
        const float Vif = 50;
        IEnumerable Vegetation() {
            _arbres = 0; foreach (var x in BaseNetworkable.serverEntities.ToArray()) { yield return null; var e = x as BaseEntity; if (e == null || e.IsDestroyed || !Vegetal(e)) continue; float loin = Loin(e.transform.position); if (loin < Vif || loin > (e is TreeEntity ? _r.RayonVue : 150)) continue; float r; int f = Plante(e, out r); if (f < 0) continue; float s = Taille(e, r); Fixe(f, Matrix4x4.TRS(e.transform.position, Quaternion.Euler(0, e.transform.eulerAngles.y, 0), Vector3.one * s)); _arbres++; if (e is TreeEntity && loin < _r.RayonMarche) Tronc(e.transform.position, s); }
        }
        void Tronc(Vector3 p, float s) { float r = 0.27f * s; Boite(p + new Vector3(-r, -0.3f, -r), p + new Vector3(r, 3.4f, r)); }

        // --- ce qui vit, ce qui se construit ---
        sealed class Suivi { public BaseEntity e; public ushort id; public int forme; public Corps corps; public Vector3 avant, e3 = Vector3.one, decale; public float foulee, elan; public bool la, neuf, plat, couche; public Vector3 bas, haut; public ushort[] poteaux; }
        readonly Dictionary<ulong, Suivi> _suivis = new Dictionary<ulong, Suivi>(); readonly Queue<ushort> _libres = new Queue<ushort>(); int _id; float _neufs, _dernier; readonly Dictionary<string, Corps> _corps = new Dictionary<string, Corps>();
        Corps UnCorps(string k, Func<Corps> f) { Corps c; if (!_corps.TryGetValue(k, out c)) _corps[k] = c = f(); return c; }
        Corps Animal(string n) {
            if (n.Contains("chicken")) return UnCorps("poule", () => Corps.Poule(_v)); if (n.Contains("polar")) return UnCorps("ours blanc", () => Corps.Bete(_v, 2.1f, 1.35f, 0.95f, 0.25f, 0xe4e2d8, 0xcfcabb, 0, false)); if (n.Contains("bear")) return UnCorps("ours", () => Corps.Bete(_v, 2, 1.3f, 0.9f, 0.25f, 0x4d3826, 0x3b2b1e, 0, false));
            if (n.Contains("stag")) return UnCorps("cerf", () => Corps.Bete(_v, 1.7f, 1.3f, 0.5f, 0.95f, 0x7c5a3a, 0xb49a78, 3)); if (n.Contains("horse")) return UnCorps("cheval", () => Corps.Bete(_v, 2.1f, 1.55f, 0.55f, 0.9f, 0x6a4529, 0x4b301d)); if (n.Contains("boar")) return UnCorps("sanglier", () => Corps.Bete(_v, 1.3f, 0.85f, 0.45f, 0, 0x4f4034, 0x3b3028)); if (n.Contains("wolf")) return UnCorps("loup", () => Corps.Bete(_v, 1.45f, 0.9f, 0.38f, 0.45f, 0x77746c, 0xa7a296));
            if (n.Contains("tiger")) return UnCorps("tigre", () => Corps.Bete(_v, 1.9f, 1, 0.5f, 0.25f, 0xc27a34, 0xe5d9c0)); if (n.Contains("panther")) return UnCorps("panthère", () => Corps.Bete(_v, 1.7f, 0.9f, 0.42f, 0.25f, 0x26242a, 0x35323a)); if (n.Contains("crocodile")) return UnCorps("crocodile", () => Corps.Bete(_v, 3, 0.5f, 0.7f, 0, 0x4f5a3a, 0x8a8a60)); return UnCorps("bête", () => Corps.Bete(_v, 1.4f, 0.9f, 0.42f, 0.4f, 0x7a6a55, 0x9a8a70));
        }
        /// La vraie place d'une pièce : les limites que le jeu annonce sont rentrées de 10 cm, et celles du toit débordent.
        static Bounds Limites(BuildingBlock b) {
            var n = b.ShortPrefabName; var q = b.bounds; if (n.StartsWith("roof")) { q.SetMinMax(new Vector3(-1.5f, 0.1f, -1.5f), new Vector3(1.5f, 3.2f, 1.5f)); return q; } if (n == "foundation.steps") { q.SetMinMax(new Vector3(0, -1.5f, -1.5f), new Vector3(3, 1.5f, 1.5f)); return q; }
            var m = q.min; var h = q.max; for (int i = 0; i < 3; i += 2) { if (Mathf.Abs(m[i] + 1.4f) < 0.06f) m[i] = -1.5f; if (Mathf.Abs(h[i] - 1.4f) < 0.06f) h[i] = 1.5f; } if (n.StartsWith("foundation")) h.y = 0.1f; q.SetMinMax(m, h); return q;
        }
        static readonly int[] Grades = { 0xa58553, 0x8a6238, 0x8f8b80, 0x86705c, 0x4c5054 };
        int Construction(BuildingBlock b) {
            var n = b.ShortPrefabName; int g = Mathf.Clamp((int)b.grade, 0, 4); var q = Limites(b); return Forme(n + "/" + g, () => {
                var d = new Dessin { Metal = g >= 3 ? 0.5f : 0, Rugueux = g >= 3 ? 0.55f : 0.9f }.T(Grades[g]); var c = q.center; var s = q.size;
                if (n.Contains("triangle") && !n.StartsWith("roof")) { const float H = 2.598f; var z = q.center.z - H / 2; if (Mathf.Abs(z) < 0.35f) z = 0; d.Prisme(new[] { new Vector2(-1.5f, z), new Vector2(1.5f, z), new Vector2(0, z + H) }, q.min.y, q.max.y); return d; }
                bool x = s.x < s.z; Func<float, float, Vector3> co = (l, y) => x ? new Vector3(c.x, y, c.z + l) : new Vector3(c.x + l, y, c.z); Func<float, float, float, Vector3> ta = (l, h, e) => x ? new Vector3(e, h, l) : new Vector3(l, h, e); float L = Mathf.Max(s.x, s.z), ep = Mathf.Clamp(Mathf.Min(s.x, s.z), 0.1f, 0.3f), y0 = q.min.y, y1 = q.max.y, H1 = y1 - y0;
                if (n.StartsWith("wall.doorway")) return d.Boite(co(-L * 0.36f, (y0 + y1) / 2), ta(L * 0.28f, H1, ep)).Boite(co(L * 0.36f, (y0 + y1) / 2), ta(L * 0.28f, H1, ep)).Boite(co(0, y1 - H1 * 0.14f), ta(L * 0.44f, H1 * 0.28f, ep));
                if (n.StartsWith("wall.window")) return d.Boite(co(-L * 0.36f, (y0 + y1) / 2), ta(L * 0.28f, H1, ep)).Boite(co(L * 0.36f, (y0 + y1) / 2), ta(L * 0.28f, H1, ep)).Boite(co(0, y1 - H1 * 0.14f), ta(L * 0.44f, H1 * 0.28f, ep)).Boite(co(0, y0 + H1 * 0.17f), ta(L * 0.44f, H1 * 0.34f, ep));
                if (n.StartsWith("wall.frame")) return d.Boite(co(-L / 2 + 0.08f, (y0 + y1) / 2), ta(0.16f, H1, ep)).Boite(co(L / 2 - 0.08f, (y0 + y1) / 2), ta(0.16f, H1, ep)).Boite(co(0, y1 - 0.08f), ta(L, 0.16f, ep));
                if (n.StartsWith("floor.frame")) { foreach (float u in new[] { -1f, 1f }) d.Boite(c + new Vector3(u * (s.x / 2 - 0.08f), 0, 0), new Vector3(0.16f, s.y, s.z)).Boite(c + new Vector3(0, 0, u * (s.z / 2 - 0.08f)), new Vector3(s.x, s.y, 0.16f)); return d; }
                if (n.StartsWith("wall")) return d.Boite(co(0, (y0 + y1) / 2), ta(L, H1, ep));
                if (n == "roof.triangle") { Vector3 h0 = new Vector3(0, 3.2f, -1.73f), g1 = new Vector3(-1.5f, 0.2f, 0.87f), g2 = new Vector3(1.5f, 0.2f, 0.87f), e0 = Vector3.up * 0.2f; d.Tri(h0, g1, g2, Vector3.up); d.Tri(h0 - e0, g1 - e0, g2 - e0, Vector3.down); d.Quad(h0, g1, g1 - e0, h0 - e0, Vector3.left); d.Quad(h0, g2, g2 - e0, h0 - e0, Vector3.right); d.Quad(g1, g2, g2 - e0, g1 - e0, Vector3.forward); return d; }
                if (n == "ramp") { for (int i = 0; i < 6; i++) d.Boite(new Vector3((i + 0.5f) * 0.5f, i * 0.0675f - 0.65f, 0), new Vector3(0.5f, 1.5f + i * 0.135f, 3)); return d; }
                if (n.StartsWith("roof")) { const float E = 0.2f; Vector3 h1 = new Vector3(-1.5f, 3.2f, -1.5f), h2 = new Vector3(1.5f, 3.2f, -1.5f), b1 = new Vector3(-1.5f, 0.2f, 1.5f), b2 = new Vector3(1.5f, 0.2f, 1.5f), y = Vector3.up * E; d.Quad(h1, h2, b2, b1, new Vector3(0, 1, 1)); d.Quad(h1 - y, h2 - y, b2 - y, b1 - y, new Vector3(0, -1, -1)); d.Quad(h1, h2, h2 - y, h1 - y, Vector3.back); d.Quad(b1, b2, b2 - y, b1 - y, Vector3.forward); d.Quad(h1, b1, b1 - y, h1 - y, Vector3.left); d.Quad(h2, b2, b2 - y, h2 - y, Vector3.right); return d; }
                if (n == "foundation.steps") { for (int i = 0; i < 6; i++) d.Boite(new Vector3((i + 0.5f) * 0.5f, (y0 + (i + 1) * 0.25f) / 2, c.z), new Vector3(0.5f, (i + 1) * 0.25f - y0, s.z)); return d; }
                if (n.Contains("stair") || n.Contains("ramp")) { for (int i = 0; i < 8; i++) { float h = H1 * (i + 1) / 8; d.Boite(new Vector3(c.x, y0 + h / 2, q.min.z + s.z * (i + 0.5f) / 8), new Vector3(s.x, h, s.z / 8)); } return d; }
                return d.Boite(q);
            });
        }
        static int Hache(string s) { int h = 17; foreach (char c in s) h = h * 31 + c; return h & 0x7fffffff; }
        static readonly int[] Meubles = { 0x7b5d3c, 0x6d5136, 0x8a7a62, 0x5f6569, 0x74654e };
        int Meuble(BaseEntity e) {
            var n = e.ShortPrefabName.ToLowerInvariant(); var b = e.bounds; Func<string, bool> a = n.Contains; return Forme(n, () => { var d = new Dessin(); var c = b.center; var s = b.size; float r = Mathf.Min(s.x, s.z) / 2, y = b.min.y;
                if (a("barrel")) return d.T(a("oil") ? 0x8a3524 : 0x3f6076).Cone(new Vector3(c.x, y, c.z), r, r, s.y, 10).T(0x2c3a42).Cone(new Vector3(c.x, y + s.y * 0.32f, c.z), r * 1.05f, r * 1.05f, s.y * 0.05f, 10).Cone(new Vector3(c.x, y + s.y * 0.64f, c.z), r * 1.05f, r * 1.05f, s.y * 0.05f, 10);
                if (a("campfire")) { d.Lueur = Dessin.C(0xff7a20) * 0.12f; d.T(0x6b665e); for (int i = 0; i < 8; i++) d.En(new Vector3(Mathf.Cos(i * 0.785f) * r, 0.05f, Mathf.Sin(i * 0.785f) * r)).Boule(Vector3.zero, Vector3.one * 0.13f, i + 1); d.T(0x5a3f27); for (int i = 0; i < 4; i++) d.En(new Vector3(0, 0.12f, 0), Quaternion.Euler(12, i * 45, 0)).Boite(Vector3.zero, new Vector3(0.09f, 0.09f, r * 1.7f)); return d; }
                if (a("furnace") || a("lantern") || a("bbq") || a("fireplace")) { d.Lueur = Dessin.C(0xff8a30) * 0.25f; return d.T(a("lantern") ? 0xe8c070 : 0x6d655c).Cone(new Vector3(c.x, y, c.z), r * 0.9f, r * (a("furnace") ? 0.4f : 0.7f), s.y, 8); }
                if (a("box") || a("crate") || a("cupboard") || a("storage")) { int k = a("elite") ? 0x4d5b45 : a("tool") || a("normal") ? 0x7f6a48 : 0x7b5d3c; return d.T(k).Boite(c, s * 0.94f).T(Dessin.C(k) * 0.6f).Boite(c, new Vector3(s.x, s.y * 0.1f, s.z)).Boite(c, new Vector3(s.x * 0.1f, s.y * 0.98f, s.z)); }
                if (a("sleepingbag")) return d.T(0x9a6b4a).Boite(c, new Vector3(s.x, Mathf.Min(s.y, 0.12f), s.z)); if (a("door") || a("gate") || a("shutter")) return d.T(a("wood") ? 0x7a5733 : 0x6a625c).Boite(c, s).T(0x2e2a27).Boite(c, new Vector3(s.x * 1.02f, s.y * 0.05f, s.z * 1.02f));
                if (e is BaseVehicle || a("minicopter") || a("scrap")) return d.T(0x8a5a3c).Boite(new Vector3(c.x, y + s.y * 0.35f, c.z), new Vector3(s.x * 0.8f, s.y * 0.35f, s.z * 0.9f)).T(0x59646b).Boite(new Vector3(c.x, y + s.y * 0.66f, c.z), new Vector3(s.x * 0.66f, s.y * 0.34f, s.z * 0.4f)).T(0x222222).Boite(new Vector3(c.x, y + s.y * 0.1f, c.z + s.z * 0.3f), new Vector3(s.x, s.y * 0.2f, s.z * 0.16f)).Boite(new Vector3(c.x, y + s.y * 0.1f, c.z - s.z * 0.3f), new Vector3(s.x, s.y * 0.2f, s.z * 0.16f));
                return d.T(Meubles[Hache(n) % Meubles.Length]).Boite(c, s * 0.96f); });
        }
        /// Ce qu'on montre de cette chose, ou rien.
        Suivi Regarder(BaseEntity e) {
            if (e == null || e.IsDestroyed || e.net == null || e.limitNetworking || e is HeldEntity || e is BaseLock || e is MetalDetectorSource /* un trésor caché le reste */ || _notres.Contains(e.net.ID.Value) && e is BasePlayer) return null; float loin = Loin(e.transform.position); if (loin > _r.RayonVie || Mathf.Abs(e.transform.position.y - _p.y) > 150) return null; var s = new Suivi { e = e }; var j = e as BasePlayer; var n = e.ShortPrefabName;
            if (j != null) { if (j.isInvisible) return null; s.corps = j is NPCPlayer || j.IsNpc ? UnCorps("garde", () => Corps.Humain(_v, 0xc99a78, 0x2f5f8a, 0x27405a)) : UnCorps("joueur", () => Corps.Humain(_v, 0xd2a583, 0x8a4a32, 0x54503f)); }
            else if (e is BaseCorpse) { s.couche = true; s.corps = e is PlayerCorpse ? UnCorps("joueur", () => Corps.Humain(_v, 0xd2a583, 0x8a4a32, 0x54503f)) : Animal(n); }
            else if (e is BaseNpc || e is Rust.Ai.Gen2.BaseNPC2 || n.Contains("horse")) s.corps = Animal(n);
            else if (Vegetal(e)) { if (loin >= Vif) return null; float r; s.forme = Plante(e, out r); s.e3 = Vector3.one * Taille(e, r); s.plat = true; }
            else if (e is BuildingBlock) { if (loin > _r.RayonMarche + 20) return null; s.forme = Construction((BuildingBlock)e); }
            else if (e is DroppedItem) { if (loin > 40) return null; s.forme = Forme("objet", () => new Dessin().T(0xa08a5a).Boite(new Vector3(0, 0.05f, 0), new Vector3(0.22f, 0.1f, 0.22f))); }
            else { var t = e.bounds.size; float v = Mathf.Max(t.x, Mathf.Max(t.y, t.z)); if (v < 0.2f || v > 14 || !(e is BaseCombatEntity) || loin > 120) return null; s.forme = Meuble(e); }
            if (s.corps != null) s.forme = s.corps.Forme; return s.forme < 0 ? null : s;
        }
        ushort Numero() { return _libres.Count > 64 ? _libres.Dequeue() : (ushort)++_id; }
        static bool EstSolide(Suivi s) { return s.corps == null && !s.plat && !(s.e is DroppedItem); }
        /// Les nouvelles choses, la plus proche d'abord. `debut` : ce qui est déjà là a ses vrais murs, posés avec le sol ; ce qui arrive ensuite n'a qu'une boîte.
        IEnumerable Suivre(bool debut) {
            var l = new List<Suivi>(); foreach (var x in BaseNetworkable.serverEntities.ToArray()) { if (debut) yield return null; var e = x as BaseEntity; if (e == null || e.net == null || _suivis.ContainsKey(e.net.ID.Value)) continue; if (Loin(e.transform.position) > _r.RayonVie) continue; var s = Regarder(e); if (s != null) l.Add(s); }
            l.Sort((a, b) => (a.corps != null ? -1000 : Loin(a.e.transform.position)).CompareTo(b.corps != null ? -1000 : Loin(b.e.transform.position)));
            foreach (var s in l) {
                if (_suivis.Count >= 3900) break; s.id = Numero(); _suivis[s.e.net.ID.Value] = s; if (s.plat && debut && s.e is TreeEntity) Tronc(s.e.transform.position, s.e3.x);
                if (EstSolide(s)) { bool nous = _notres.Contains(s.e.net.ID.Value), mobile = s.e is Door || s.e is BaseVehicle; if (debut && !nous && !mobile && Loin(s.e.transform.position) < _r.RayonMarche) Murer(s); else if (!nous) { s.neuf = true; if (!debut && s.e is BuildingBlock) Change(); } } if (debut) yield return null;
            }
        }
        void Murer(Suivi s) { var b = s.e as BuildingBlock; var t = s.e.transform; var d = new Dessin().En(t.position, t.rotation); if (b != null && b.bounds.size.y > 1 && (!b.ShortPrefabName.StartsWith("foundation") || b.ShortPrefabName == "foundation.steps")) { var f = MursDe(b); foreach (var x in f) _murs.Add(d.Ou.MultiplyPoint3x4(x)); return; } var q = b != null ? Limites(b) : s.e.bounds; if (b != null && b.ShortPrefabName.Contains("triangle")) d.Prisme(new[] { new Vector2(-1.5f, 0), new Vector2(1.5f, 0), new Vector2(0, 2.598f) }, q.min.y, q.max.y); else d.Boite(q); _murs.AddRange(d.Triangles); }
        /// Les murs d'une pièce debout, avec leurs trous.
        static List<Vector3> MursDe(BuildingBlock b) {
            var n = b.ShortPrefabName; var q = Limites(b); var d = new Dessin(); var c = q.center; var s = q.size; bool x = s.x < s.z; float L = Mathf.Max(s.x, s.z), y0 = q.min.y, H = s.y; Action<float, float, float, float> m = (l, w, y, h) => d.Boite(x ? new Vector3(c.x, y + h / 2, c.z + l) : new Vector3(c.x + l, y + h / 2, c.z), x ? new Vector3(0.2f, h, w) : new Vector3(w, h, 0.2f));
            if (n.StartsWith("wall.frame")) { } else if (n.StartsWith("wall.doorway")) { m(-L * 0.39f, L * 0.22f, y0, H); m(L * 0.39f, L * 0.22f, y0, H); m(0, L, y0 + H * 0.78f, H * 0.22f); } else if (n.StartsWith("wall")) m(0, L, y0, H); else if (n == "roof.triangle") d.Tri(new Vector3(0, 3.2f, -1.73f), new Vector3(-1.5f, 0.2f, 0.87f), new Vector3(1.5f, 0.2f, 0.87f), Vector3.up); else if (n == "ramp") d.Quad(new Vector3(0, 0, -1.5f), new Vector3(3, 0.8f, -1.5f), new Vector3(3, 0.8f, 1.5f), new Vector3(0, 0, 1.5f), Vector3.up); else if (n.StartsWith("roof")) d.Quad(new Vector3(-1.5f, 3.2f, -1.5f), new Vector3(1.5f, 3.2f, -1.5f), new Vector3(1.5f, 0.2f, 1.5f), new Vector3(-1.5f, 0.2f, 1.5f), Vector3.up); else if (n == "foundation.steps") { for (int i = 0; i < 6; i++) d.Boite(new Vector3((i + 0.5f) * 0.5f, (i + 1) * 0.25f - 0.75f, c.z), new Vector3(0.5f, 1.5f, s.z)); } else if (n.Contains("stair") || n.Contains("ramp")) d.Quad(new Vector3(q.min.x, q.min.y, q.min.z), new Vector3(q.max.x, q.min.y, q.min.z), new Vector3(q.max.x, q.max.y, q.max.z), new Vector3(q.min.x, q.max.y, q.max.z), Vector3.up); else d.Boite(q); return d.Triangles;
        }
        /// Une porte ou un mur de biais : sa boîte droite serait bien trop épaisse. Une rangée de poteaux sans image, trop serrés pour qu'on passe ; rien dans le trou d'une embrasure.
        void Poteaux(Suivi s, NxVChose c, Quaternion q, BuildingBlock b) {
            if (b != null && b.ShortPrefabName.StartsWith("wall.frame")) return; bool perce = b != null && b.ShortPrefabName.StartsWith("wall.doorway"); var o = s.e.bounds; bool x = o.size.x > o.size.z; float L = Mathf.Max(o.size.x, o.size.z), R = Mathf.Max(Mathf.Min(o.size.x, o.size.z) / 2, 0.1f); if (R > 0.6f) R = 0.6f; int n = Mathf.Clamp(Mathf.CeilToInt((L - 2 * R) / 0.45f) + 1, 2, 24);
            if (s.poteaux == null) { s.poteaux = new ushort[n]; for (int i = 0; i < n; i++) s.poteaux[i] = Numero(); }
            for (int i = 0; i < s.poteaux.Length; i++) { float l = Mathf.Lerp(-L / 2 + R, L / 2 - R, i / (n - 1f)); if (perce && Mathf.Abs(l) < L * 0.28f + R) continue; var m = q * (o.center + (x ? new Vector3(l, 0, 0) : new Vector3(0, 0, l))); var k = new NxVChose { id = s.poteaux[i], forme = c.forme, drapeaux = (ushort)(1 | c.drapeaux & 2) }; for (int a = 0; a < 3; a++) { k.p[a] = c.p[a]; k.q[a] = c.q[a]; k.e[a] = 0.001f; } k.q[3] = c.q[3]; k.bas[0] = m.x - R; k.bas[1] = m.y - o.extents.y; k.bas[2] = -m.z - R; k.haut[0] = m.x + R; k.haut[1] = m.y + o.extents.y; k.haut[2] = -m.z + R; _l.Add(k); }
        }
        void Change() { _change = true; _calme = Time.realtimeSinceStartup + 10; }
        void OnEntityBuilt(Planner p, GameObject g) { _neufs = 0; }

        readonly List<NxVChose> _l = new List<NxVChose>(); readonly List<NxVPose> _os = new List<NxVPose>(); readonly List<ulong> _partis = new List<ulong>();
        void Relever() {
            _l.Clear(); _os.Clear(); _partis.Clear(); float ici = Time.realtimeSinceStartup, dt = Mathf.Clamp(ici - _dernier, 0.01f, 0.5f); _dernier = ici;
            if (_pret && ici > _neufs) { _neufs = ici + 1; foreach (var x in Suivre(false)) { } }
            foreach (var x in _suivis) {
                var s = x.Value; var e = s.e; if (e == null || e.IsDestroyed || Loin(e.transform.position) > _r.RayonVie + 15) { _partis.Add(x.Key); if (e == null || e.IsDestroyed) if (s.forme >= 0 && !s.plat && s.corps == null && !(s.e is DroppedItem)) Change(); continue; } if (e.limitNetworking) { s.la = false; continue; }
                var b = e as BuildingBlock; if (b != null) s.forme = Construction(b); if (s.forme < 0) continue; var p = e.transform.position; var q = e.transform.rotation; var j = e as BasePlayer; float tete = 0; bool couche = false;
                if (j != null) { if (j.isInvisible) { s.la = false; continue; } var r = j.eyes.rotation.eulerAngles; q = Quaternion.Euler(0, r.y, 0); tete = Mathf.DeltaAngle(0, r.x) * 0.7f; couche = j.IsSleeping() || j.IsDead() || j.IsWounded(); if (couche) { q *= Quaternion.Euler(-90, 0, 0); p += Vector3.up * 0.14f; } }
                else if (s.couche) { couche = true; q = Quaternion.Euler(0, q.eulerAngles.y, 0) * (e is PlayerCorpse ? Quaternion.Euler(-90, 0, 0) : Quaternion.Euler(0, 0, 90)); p.y = Sous(p, p.y) + 0.14f; } else if (s.plat) q = Quaternion.Euler(0, q.eulerAngles.y, 0); else if (e is Door && ((Door)e).IsOpen()) q *= Quaternion.Euler(0, 95, 0);
                var c = new NxVChose { id = s.id, forme = (uint)s.forme }; Repere.V(p, c.p); Repere.Q(q, c.q); c.e[0] = s.e3.x; c.e[1] = s.e3.y; c.e[2] = s.e3.z; if (!s.la || (s.avant - p).sqrMagnitude > 25) { c.drapeaux |= 2; s.avant = p; } s.la = true;
                if (s.corps != null) { var d = p - s.avant; d.y = 0; float vit = d.magnitude / dt; s.elan = Mathf.MoveTowards(s.elan, couche ? 0 : Mathf.Clamp01(vit / 3), dt * 5); s.foulee += d.magnitude / s.corps.Pas; c.os = (uint)_os.Count; c.n_os = (uint)s.corps.Repos.Length; s.corps.Poser(_os, s.foulee, s.elan, couche ? 0 : tete); }
                if (s.neuf && !(e is Door && ((Door)e).IsOpen())) { var m = Matrix4x4.TRS(Vector3.zero, q, Vector3.one); var o = e.bounds; Vector3 bas = Vector3.one * 1e9f, haut = -bas; for (int k = 0; k < 8; k++) { var y = m.MultiplyPoint3x4(o.center + Vector3.Scale(o.extents, new Vector3((k & 1) * 2 - 1, (k >> 1 & 1) * 2 - 1, (k >> 2) * 2 - 1))); bas = Vector3.Min(bas, y); haut = Vector3.Max(haut, y); }
                    float angle = Mathf.Repeat(q.eulerAngles.y, 90); bool trou = b != null && (b.ShortPrefabName.StartsWith("wall.frame") || b.ShortPrefabName.StartsWith("wall.doorway")); if (trou || haut.y - bas.y >= 0.6f && angle >= 12 && angle <= 78 && !(e is BaseVehicle)) Poteaux(s, c, q, b); else { c.drapeaux |= 1; c.bas[0] = bas.x; c.bas[1] = bas.y; c.bas[2] = -haut.z; c.haut[0] = haut.x; c.haut[1] = haut.y; c.haut[2] = -bas.z; } }
                s.avant = p; _l.Add(c);
            }
            foreach (var k in _partis) { var s = _suivis[k]; _libres.Enqueue(s.id); if (s.poteaux != null) foreach (var i in s.poteaux) _libres.Enqueue(i); _suivis.Remove(k); } var l = _l.ToArray(); var os = _os.ToArray(); fixed (NxVChose* a = l) fixed (NxVPose* z = os) Nx.nx_vivant_choses(_v, a, (uint)l.Length, z, (uint)os.Length);
        }

        // --- vingt fois par seconde ---
        double _cout, _pire; int _tours;
        void Tour() {
            if (_v == IntPtr.Zero || !_pret) return; var t = Stopwatch.StartNew(); Relever(); Gestes(); Corps_(); double ms = t.Elapsed.TotalMilliseconds; _cout += ms; _pire = Math.Max(_pire, ms); if (++_tours % 1200 == 0) { if (_venus.Count > 0) Puts("une minute : " + (_cout / 1200).ToString("0.00", CultureInfo.InvariantCulture) + " ms par relevé, le pire " + _pire.ToString("0.0", CultureInfo.InvariantCulture) + " ms, " + _suivis.Count + " choses"); _cout = _pire = 0; }
            if (_tours % 10 == 0) { var e = Json.Lire(Nx.S(Nx.nx_vivant_etat(_v))); bool o = Json.Vrai(e, "ouvert"); var s = Json.Texte(e, "souci"); _invitation = Json.Texte(e, "invitation"); var d = o ? "« " + Json.Texte(e, "nom") + " » est ouvert" + (_invitation != "" ? " ; invitation : " + _invitation : "") + " ; " + Json.Texte(e, "formes") + " formes" : s; if (d != _dit && d != "") { _dit = d; Puts(d); if (!o && s.StartsWith("trop de murs") && _r.RayonMarche > 30) { _r.RayonMarche *= 0.7f; Puts("je resserre où l'on marche à " + _r.RayonMarche.ToString("0") + " m"); Ouvrir(); return; } } }
            // on a construit ou détruit : ses vrais murs se refont quand plus personne ne regarde
            if (_change && Time.realtimeSinceStartup > _calme && _venus.Count == 0 && Json.Nombre(Json.Lire(Nx.S(Nx.nx_vivant_etat(_v))), "venus") == 0) { Puts("les constructions ont changé : je redessine"); Ouvrir(); }
        }
        void Gestes() {
            while (true) { var p = Nx.nx_vivant_geste(_v); if (p == IntPtr.Zero) return; var g = Json.Lire(Nx.S(p)); uint q = (uint)Json.Nombre(g, "qui"); BasePlayer c; _venus.TryGetValue(q, out c);
                switch (Json.Texte(g, "quoi")) { case "entre": if (c == null) { c = Naitre(q); if (c != null) _venus[q] = c; } Puts("un visiteur entre"); break; case "sort": if (c != null) { _venus.Remove(q); Partir(c); } Puts("un visiteur repart"); break;
                    case "agit": if (c != null && Json.Texte(g, "cible") == "signe") c.SignalBroadcast(BaseEntity.Signal.Gesture, "wave", null); break; } }
        }
        /// Un visiteur : un corps de joueur comme Rust en montre déjà, en toile de jute, sans arme, intouchable. Il n'est pas compté parmi les joueurs.
        BasePlayer Naitre(uint qui) {
            var p = GameManager.server.CreateEntity("assets/prefabs/player/player.prefab", _p, Quaternion.Euler(0, _angle, 0)) as BasePlayer; if (p == null) return null; p.enableSaving = false; ulong n = 4200000 + qui; p.userID = n; p.UserIDString = n.ToString(); p.displayName = "Visiteur"; p.Spawn(); if (p.IsSleeping()) p.EndSleeping(); _notres.Add(p.net.ID.Value);
            foreach (var x in new[] { "burlap.shirt", "burlap.trousers", "burlap.headwrap" }) { var i = ItemManager.CreateByName(x, 1); if (i != null && !i.MoveToContainer(p.inventory.containerWear)) i.Remove(); } p.SendNetworkUpdateImmediate(); return p;
        }
        void Partir(BasePlayer p) { if (p != null && !p.IsDestroyed) { if (p.net != null) _notres.Remove(p.net.ID.Value); p.inventory.Strip(); p.Kill(); } }
        void Corps_() {
            uint n; var l = Nx.nx_vivant_venus(_v, &n); for (uint i = 0; i < n; i++) { BasePlayer p; if (!_venus.TryGetValue(l[i].id, out p) || p == null || p.IsDestroyed) continue; var ou = Repere.V(l[i].p); float a = Repere.Angle(l[i].lacet); var v = Repere.V(l[i].v); v.y = 0;
                p.MovePosition(ou); p.OverrideViewAngles(new Vector3(0, a, 0)); p.ServerRotation = Quaternion.Euler(0, a, 0); p.modelState.onground = l[i].allure != 2; p.modelState.sprinting = v.magnitude > 4.4f; p.SendModelState(false); p.SendNetworkUpdate_Position(); }
        }
        object OnEntityTakeDamage(BaseCombatEntity e, HitInfo i) { return e != null && e.net != null && _notres.Contains(e.net.ID.Value) ? (object)true : null; }
        object CanLootPlayer(BasePlayer cible, BasePlayer qui) { return cible != null && cible.net != null && _notres.Contains(cible.net.ID.Value) ? (object)false : null; }
        object OnNpcTarget(BaseEntity bete, BaseEntity cible) { return cible != null && cible.net != null && _notres.Contains(cible.net.ID.Value) ? (object)true : null; }
        object CanBeTargeted(BaseCombatEntity cible, MonoBehaviour qui) { return cible != null && cible.net != null && _notres.Contains(cible.net.ID.Value) ? (object)false : null; }
    }
}
