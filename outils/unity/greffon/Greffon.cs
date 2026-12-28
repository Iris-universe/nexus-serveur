// Le même code, dans un jeu Unity déjà sorti qui accepte les mods. F8 pose une porte devant soi, F8 encore la range. Rien du jeu n'est modifié sur le disque, rien de sa partie n'est touché.
using System;
using System.IO;
using System.Runtime.InteropServices;
using BepInEx;
using BepInEx.Configuration;
using UnityEngine;

namespace Iris.Nexus {
    [BepInPlugin("iris.nexus.portes", "Nexus Portes", "0.1.0")]
    public sealed class Greffon : BaseUnityPlugin {
        [DllImport("kernel32", CharSet = CharSet.Unicode)] static extern IntPtr LoadLibraryW(string f); [DllImport("libdl.so.2")] static extern IntPtr dlopen(string f, int m);
        public static ConfigEntry<KeyCode> Touche; public static ConfigEntry<bool> VraisModeles; public static ConfigEntry<string> MeneA; public static NexusPorte Porte;
        void Awake() {
            Touche = Config.Bind("Porte", "Touche", KeyCode.F8, "Pose la porte devant soi, ou la range."); MeneA = Config.Bind("Porte", "MeneA", "", "Un code d'invitation ou le nom d'un univers. Vide : on choisit devant la porte.");
            VraisModeles = Config.Bind("Accueil", "VraisModeles", false, "Montre aux visiteurs les vrais modèles, images et sons de ce jeu. À n'allumer que si sa licence le permet (jeu libre, ou à soi). Éteint : des formes simples à nous.");
            var d = Path.GetDirectoryName(Info.Location); if (Environment.OSVersion.Platform == PlatformID.Win32NT) LoadLibraryW(Path.Combine(d, "nexus_pont.dll")); else try { dlopen(Path.Combine(d, "libnexus_pont.so"), 0x102); } catch (Exception e) { Logger.LogWarning(e.Message); }
            var o = new GameObject("Nexus") { hideFlags = HideFlags.HideAndDontSave }; DontDestroyOnLoad(o); o.AddComponent<Clavier>(); Logger.LogInfo("prêt : " + Touche.Value + " pose une porte");   // rien d'autre ici : BepInEx nous réveille parfois avant que la carte graphique soit prête
        }
        /// À part : certains jeux détruisent l'objet de BepInEx au premier changement de scène.
        sealed class Clavier : MonoBehaviour {
            bool _menu; void Update() { if (Touches.Frappee(Touche.Value)) { if (Porte != null && !Porte.Dehors) { Destroy(Porte.gameObject); Porte = null; _menu = false; } else if (Porte == null) { Poser(MeneA.Value); _menu = Porte != null; } } }
            void OnGUI() { if (!_menu || Porte == null || Porte.Dehors) return; GUILayout.BeginArea(new Rect(12, 12, 340, 90)); if (!Porte.Accueille) { GUILayout.Label("Porte posée. " + Touche.Value + " : la ranger. E devant elle : choisir où elle mène."); if (GUILayout.Button("Ouvrir ma partie, sur invitation")) { Porte.ouvert = Qui.SurInvitation; Porte.Ouvrir(); } } else { GUILayout.Label(Porte.Invitation == "" ? "Ta partie s'ouvre…" : "Ta partie est ouverte."); if (Porte.Invitation != "" && GUILayout.Button("Copier l'invitation")) GUIUtility.systemCopyBuffer = Porte.Invitation; } GUILayout.EndArea(); }
        }
        /// Trois mètres devant, les pieds au sol, tournée vers nous.
        public static NexusPorte Poser(string mene) {
            var c = Camera.main; if (c == null) foreach (var x in Camera.allCameras) if (x.targetTexture == null) c = x; if (c == null) return null; var f = c.transform.forward; f.y = 0; f = f.sqrMagnitude < 0.01f ? Vector3.forward : f.normalized; var p = c.transform.position + f * 3; RaycastHit h; if (Physics.Raycast(p + Vector3.up * 0.5f, Vector3.down, out h, 30, -1, QueryTriggerInteraction.Ignore)) p = h.point; else p -= Vector3.up * 1.6f; return Poser(mene, p, Quaternion.LookRotation(-f).eulerAngles.y);
        }
        public static NexusPorte Poser(string mene, Vector3 p, float angle) { var o = new GameObject("Porte du nexus"); o.SetActive(false); o.transform.SetPositionAndRotation(p, Quaternion.Euler(0, angle, 0)); Porte = o.AddComponent<NexusPorte>(); Porte.meneA = mene; Porte.vraisModeles = VraisModeles.Value; o.SetActive(true); return Porte; }
    }
}
