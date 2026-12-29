// Un essai qui se joue tout seul dans un vrai jeu (lancer.sh). ESSAI = des ordres séparés par « ; » :
//   attends S · scene · sol x y z (rayon) · porte x y z ANGLE [MENE] | porte devant [MENE] · ouvre [vrais] · mene OU · montre · camera x y z X Y Z | non · passe [PAR] · marche AVANCE DROITE S [BOUTONS] · tourne ANGLE TANGAGE · agis · photo NOM · film oui|non · note · integre (passe au rendu intégré) · charge N · revient · rentre · fin
using System;
using System.Collections;
using System.Collections.Generic;
using System.Globalization;
using System.IO;
using BepInEx;
using UnityEngine;
using UnityEngine.Rendering;
using UnityEngine.SceneManagement;

namespace Iris.Nexus {
    [BepInPlugin("iris.nexus.essai", "Nexus Essai", "0.1.0"), BepInDependency("iris.nexus.portes")]
    public sealed class Essai : BaseUnityPlugin { void Awake() { if (string.IsNullOrEmpty(Environment.GetEnvironmentVariable("ESSAI"))) return; var o = new GameObject("Essai") { hideFlags = HideFlags.HideAndDontSave }; DontDestroyOnLoad(o); o.AddComponent<Joue>(); Application.logMessageReceived += (m, p, t) => { if (t == LogType.Exception || m.StartsWith("nexus")) Console.WriteLine("[essai] " + t + " " + m + (t == LogType.Exception ? "\n" + p : "")); }; } }
    [DefaultExecutionOrder(-1000)] sealed class Joue : MonoBehaviour {
        string _s; NexusPorte P { get { return Greffon.Porte; } } bool _film; int _n; float _t; Vector3 _oeil, _vers; bool _tient; readonly List<string> _temps = new List<string>(); int _images; float _depuis;
        static float F(string[] a, int i, float d = 0) { float x; return i < a.Length && float.TryParse(a[i], NumberStyles.Float, CultureInfo.InvariantCulture, out x) ? x : d; }
        static void Dit(object o) { Console.WriteLine("[essai] " + Time.realtimeSinceStartup.ToString("0.0") + " " + o); }
        void Start() { _s = Environment.GetEnvironmentVariable("SORTIE") ?? "/tmp"; Directory.CreateDirectory(_s + "/film"); Application.runInBackground = true; QualitySettings.vSyncCount = 0; Application.targetFrameRate = -1; StartCoroutine(Jouer()); }
        void Tenir(Camera c) { if (_tient && c != null && c.targetTexture == null && (P == null || !P.Dehors)) c.transform.SetPositionAndRotation(_oeil, Quaternion.LookRotation(_vers - _oeil)); }
        void OnEnable() { Camera.onPreCull += Tenir; RenderPipelineManager.beginCameraRendering += (x, c) => Tenir(c); }
        void LateUpdate() { Tenir(Camera.main); _images++; if (!_film) return; _t += Time.unscaledDeltaTime; if (_t < 1f / 30) return; _t %= 1f / 30; StartCoroutine(Prendre(_s + "/film/" + (_n++).ToString("00000") + ".jpg")); _temps.Add(Time.realtimeSinceStartup.ToString(CultureInfo.InvariantCulture)); }
        IEnumerator Prendre(string f) { yield return new WaitForEndOfFrame(); var t = new Texture2D(Screen.width, Screen.height, TextureFormat.RGB24, false); t.ReadPixels(new Rect(0, 0, Screen.width, Screen.height), 0, 0); var b = f.EndsWith("jpg") ? t.EncodeToJPG(88) : t.EncodeToPNG(); Destroy(t); File.WriteAllBytes(f, b); }
        IEnumerator Jouer() {
            foreach (var o in Environment.GetEnvironmentVariable("ESSAI").Split(';')) {
                var a = o.Trim().Split(new[] { ' ' }, StringSplitOptions.RemoveEmptyEntries); if (a.Length == 0) continue; Dit(o.Trim()); if (P != null) P.piloter = true;
                switch (a[0]) {
                    case "attends": yield return new WaitForSecondsRealtime(F(a, 1, 1)); break;
                    case "scene": Scene(); break;
                    case "sol": { RaycastHit h; Dit(Physics.Raycast(new Vector3(F(a, 1), F(a, 2, 100), F(a, 3)), Vector3.down, out h, 500, -1, QueryTriggerInteraction.Ignore) ? h.point.ToString("0.00") + " " + h.collider.name : "rien"); break; }
                    case "porte": if (a.Length > 1 && a[1] == "devant") Greffon.Poser(string.Join(" ", a, 2, a.Length - 2)); else { float y = F(a, 2); RaycastHit h; if (Physics.Raycast(new Vector3(F(a, 1), y + 1, F(a, 3)), Vector3.down, out h, 50, -1, QueryTriggerInteraction.Ignore)) y = h.point.y; Greffon.Poser(a.Length > 5 ? string.Join(" ", a, 5, a.Length - 5) : "", new Vector3(F(a, 1), y, F(a, 3)), F(a, 4)); } if (P == null) Dit("RATÉ : pas de porte"); else { P.piloter = true; Dit("porte en " + P.transform.position.ToString("0.00") + " angle " + P.transform.eulerAngles.y); } break;
                    case "ouvre": P.vraisModeles = a.Length > 1 && a[1] == "vrais"; P.ouvert = Environment.GetEnvironmentVariable("INVITE") == "1" ? Qui.SurInvitation : Qui.ToutLeMonde; P.Ouvrir(); { float t = Time.realtimeSinceStartup; string s = ""; P.ouverte.AddListener(x => s = "ouvert " + x); P.souci.AddListener(x => s = "RATÉ " + x); while (s == "" && Time.realtimeSinceStartup - t < 60) yield return null; Dit((s == "" ? "RATÉ : toujours fermé" : s) + " en " + (Time.realtimeSinceStartup - t).ToString("0.0") + " s"); if (P.partage != null) Dit("mobiles " + P.partage.Combien); } P.visiteurEntre.AddListener(x => Dit("signal entre " + (x.GetComponent<NexusVisiteur>().qui + "      ").Substring(0, 6))); P.visiteurSort.AddListener(x => Dit("signal sort")); P.visiteurTombe.AddListener(x => Dit("signal tombe")); break;
                    case "mene": P.FermerUnivers(); P.meneA = string.Join(" ", a, 1, a.Length - 1); break;
                    case "montre": { float t = Time.realtimeSinceStartup; while (P != null && (P.univers == null || !P.univers.La) && Time.realtimeSinceStartup - t < 40) yield return null; Dit(P.univers != null && P.univers.La ? "la porte montre l'autre côté en " + (Time.realtimeSinceStartup - t).ToString("0.0") + " s" : "RATÉ : la porte reste vide " + Coeur.Avis()); break; }
                    case "camera": _tient = a[1] != "non"; if (_tient) { _oeil = new Vector3(F(a, 1), F(a, 2), F(a, 3)); _vers = new Vector3(F(a, 4), F(a, 5), F(a, 6)); } break;
                    case "face": { var q = Matrix4x4.TRS(P.transform.position, P.transform.rotation, Vector3.one); _oeil = q.MultiplyPoint3x4(new Vector3(F(a, 1), F(a, 2, 1.6f), F(a, 3, 4))); _vers = q.MultiplyPoint3x4(new Vector3(0, 1.3f, 0)); _tient = true; break; }   // face X HAUT DISTANCE : devant la porte
                    case "passe": { float s = F(a, 1, 1), t = 0; var q = Matrix4x4.TRS(P.transform.position, P.transform.rotation, Vector3.one); bool corps = a.Length > 2 && a[2] == "corps"; if (!corps) { P.joueur = null; _tient = true; } while (t < 2.2f && !P.Dehors) { t += Time.unscaledDeltaTime; float z = (2f - t * 1.2f) * s; if (corps) P.joueur.position = q.MultiplyPoint3x4(new Vector3(0, 0.05f, z)); else { _oeil = q.MultiplyPoint3x4(new Vector3(0.1f, 1.6f, z)); _vers = _oeil + q.MultiplyVector(new Vector3(0, 0, -s)); } yield return null; } _tient = false; Dit(P.Dehors ? "passé" : "RATÉ : pas passé"); break; }
                    case "marche": P.pilote = new Vector2(F(a, 1), F(a, 2)); P.piloteBoutons = (int)F(a, 4); yield return new WaitForSecondsRealtime(F(a, 3, 1)); P.pilote = Vector2.zero; P.piloteBoutons = 0; break;
                    case "tourne": { float de = P.angle, dt = P.tangage, t = 0, s = F(a, 3, 0.8f); while (t < s) { t += Time.unscaledDeltaTime; float k = Mathf.SmoothStep(0, 1, t / s); P.angle = de + F(a, 1) * k; P.tangage = Mathf.Lerp(dt, F(a, 2), k); yield return null; } break; }
                    case "autour": foreach (var r in FindObjectsOfType<Renderer>()) { var b = r.bounds; b.Expand(1); if (!b.Contains(P.transform.position + P.transform.forward * F(a, 1, 3))) continue; var f = r.GetComponent<MeshFilter>(); Dit("là : " + r.name + " " + r.GetType().Name + " " + r.enabled + " " + (r.sharedMaterial != null ? r.sharedMaterial.shader.name + " file " + r.sharedMaterial.renderQueue : "") + " taille " + r.bounds.size.ToString("0.0") + " à " + r.bounds.center.ToString("0.0") + " " + (f != null && f.sharedMesh != null ? f.sharedMesh.name + " " + f.sharedMesh.vertexCount : "") + " calque " + r.gameObject.layer + " ombre " + r.shadowCastingMode); } break;
                    case "boutons": foreach (var b in FindObjectsOfType<MonoBehaviour>()) if (b.GetType().Name == "Button") Dit("bouton " + b.name + " dans " + (b.transform.parent != null ? b.transform.parent.name : "")); break;
                    case "joueur": { var j = FindObjectOfType<CharacterController>(); Dit(j == null ? "pas de joueur" : "joueur " + j.name + " " + j.transform.position.ToString("0.0") + " ; la porte suit " + (P != null && P.joueur != null ? P.joueur.name : "la caméra") + " ; actif " + j.enabled); break; }
                    case "cache": foreach (var r in FindObjectsOfType<Renderer>()) if (P == null || !r.transform.IsChildOf(P.transform)) r.enabled = false; break;
                    case "appelle": foreach (var y in AppDomain.CurrentDomain.GetAssemblies()) { if (!y.GetName().Name.StartsWith("Assembly-CSharp") && !y.GetName().Name.StartsWith(a[1])) continue; var t = Array.Find(y.GetTypes(), z => z.Name == a[1]); if (t == null) continue; foreach (var m in t.GetMethods((System.Reflection.BindingFlags)60)) if (m.Name == a[2]) { var u = m.IsStatic ? null : FindObjectOfType(t); try { m.Invoke(u, Array.ConvertAll(m.GetParameters(), z => z.HasDefaultValue ? z.DefaultValue : z.ParameterType.IsValueType ? Activator.CreateInstance(z.ParameterType) : null)); Dit("appelé " + m); } catch (Exception e) { Dit("RATÉ " + (e.InnerException ?? e).Message); } break; } } break;   // appelle TYPE METHODE : un bouton de menu, sans souris
                    case "agis": P.Agir(); break;
                    case "photo": yield return Prendre(_s + "/" + a[1] + ".png"); break;
                    case "film": _film = a[1] == "oui"; break;
                    case "note": { _images = 0; float t = Time.realtimeSinceStartup; yield return new WaitForSecondsRealtime(1.5f); Dit((_images / (Time.realtimeSinceStartup - t)).ToString("0") + " images/s ; dehors=" + (P != null && P.Dehors) + " ; " + (P != null && P.univers != null && P.univers.La ? P.univers.Mesures() : "") + (P != null && P.partage != null ? " ; mobiles " + P.partage.Combien : "")); break; }
                    case "integre": GraphicsSettings.renderPipelineAsset = null; QualitySettings.renderPipeline = null; yield return null; if (P != null) { P.enabled = false; yield return null; P.enabled = true; yield return null; } Dit("rendu : " + (GraphicsSettings.currentRenderPipeline == null ? "intégré" : "SRP")); break;
                    case "charge": SceneManager.LoadScene((int)F(a, 1)); yield return null; break;
                    case "clic": foreach (var b in Resources.FindObjectsOfTypeAll<MonoBehaviour>()) if (b.name == a[1] && b.GetType().Name == "Button") { var e = b.GetType().GetProperty("onClick").GetValue(b, null); e.GetType().GetMethod("Invoke", Type.EmptyTypes).Invoke(e, null); Dit("cliqué " + b.name); } break;
                    case "efface": foreach (var c in Resources.FindObjectsOfTypeAll<Canvas>()) if (c.gameObject.scene.IsValid()) c.enabled = false; break;
                    case "temps": Time.timeScale = F(a, 1, 1); break;
                    case "rentre": P.Revenir(1); break;
                    case "revient": Dit(P.Dehors ? "RATÉ : encore dehors" : "revenu"); break;
                    case "ferme": P.Fermer(); break;
                    case "fin": goto fin;
                } }
            fin: File.WriteAllText(_s + "/film.txt", string.Join("\n", _temps.ToArray())); Dit("FINI"); yield return new WaitForSecondsRealtime(0.5f); Application.Quit();
        }
        static void Scene() {
            var c = Camera.main; Dit("Unity " + Application.unityVersion + " ; scène " + SceneManager.GetActiveScene().name + " (" + SceneManager.GetActiveScene().buildIndex + "/" + SceneManager.sceneCountInBuildSettings + ") ; rendu " + (GraphicsSettings.currentRenderPipeline == null ? "intégré" : GraphicsSettings.currentRenderPipeline.GetType().Name) + " ; " + QualitySettings.activeColorSpace + " ; " + SystemInfo.graphicsDeviceName + " " + SystemInfo.graphicsDeviceType);
            foreach (var x in Camera.allCameras) Dit("caméra " + x.name + " " + x.transform.position.ToString("0.0") + " → " + x.transform.forward.ToString("0.00") + (x == c ? " principale" : "") + " masque " + x.cullingMask + " fov " + x.fieldOfView); int st = 0, sk = 0, li = 0; var r = FindObjectsOfType<Renderer>(); foreach (var x in r) { if (x.isPartOfStaticBatch) st++; if (x is SkinnedMeshRenderer) sk++; var f = x.GetComponent<MeshFilter>(); if (f != null && f.sharedMesh != null && f.sharedMesh.isReadable) li++; }
            Dit(r.Length + " rendus, " + st + " soudés, " + sk + " à squelette, " + li + " lisibles, " + FindObjectsOfType<Collider>().Length + " collisions, " + FindObjectsOfType<CharacterController>().Length + " personnages, " + FindObjectsOfType<Rigidbody>().Length + " corps"); foreach (var x in FindObjectsOfType<CharacterController>()) Dit("personnage " + x.name + " " + x.transform.position.ToString("0.0")); foreach (var s in new[] { "Hidden/Internal-Colored", "Sprites/Default", "UI/Default", "Universal Render Pipeline/Unlit", "Universal Render Pipeline/Lit", "Standard", "Unlit/Texture" }) Dit("shader " + s + " : " + (Shader.Find(s) != null)); foreach (var x in SceneManager.GetActiveScene().GetRootGameObjects()) Console.Write(x.name + (x.activeSelf ? "" : "(éteint)") + ", "); Console.WriteLine();
        }
    }
}
