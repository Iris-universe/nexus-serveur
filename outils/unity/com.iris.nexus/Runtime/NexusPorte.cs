// Une porte vers les autres univers. Posée dans un projet ou par le greffon dans un jeu à mods, elle fait deux choses, chacune facultative :
//  — « ouvert » : la partie en cours devient un univers ; ceux qui viennent (d'un vrai Minecraft, d'un autre jeu) arrivent par ici et voient tout bouger ;
//  — « meneA » : le joueur qui la passe est dans un autre univers, et revient par la même.
// Son avant (flèche bleue) est le côté où l'on se tient. Ses pieds sont au sol.
using System;
using System.Collections;
using System.Collections.Generic;
using UnityEngine;
using UnityEngine.Events;
using UnityEngine.Rendering;

namespace Iris.Nexus {
    public enum Qui { Personne, SurInvitation, ToutLeMonde }
    [Serializable] public class EvenementTexte : UnityEvent<string> { }
    [Serializable] public class EvenementVisiteur : UnityEvent<GameObject> { }
    [Serializable] public class EvenementAgit : UnityEvent<GameObject, GameObject> { }

    [AddComponentMenu("Nexus/Porte"), DisallowMultipleComponent, DefaultExecutionOrder(30000)]
    public sealed unsafe class NexusPorte : MonoBehaviour {
        [Tooltip("Le nom de ton univers. Vide : celui du projet.")] public string nom = "";
        [Tooltip("Qui peut venir dans ta partie.")] public Qui ouvert = Qui.Personne;
        [Tooltip("Un code d'invitation, ou le nom d'un univers ouvert. Vide : le joueur choisit devant la porte (E).")] public string meneA = "";
        public Vector2 taille = new Vector2(2f, 2.6f);
        [Tooltip("Ton joueur. Vide : trouvé tout seul.")] public Transform joueur;
        [Header("Ce que voient les visiteurs")]
        [Tooltip("Décoché : seulement des formes simples à nous, jamais les modèles, images et sons du jeu. Obligatoire dans un jeu qui n'est pas à toi.")] public bool vraisModeles = true;
        [Tooltip("Décoché : seulement ce qui porte « Nexus Partage ».")] public bool toutPartager = true;
        [Tooltip("Jusqu'où, en mètres autour de la porte.")] public float rayon = 200f;
        [Header("Visiteurs")]
        public float hauteur = 1.8f; public float vitesse = 4.6f; [Tooltip("Jusqu'où il saute, en mètres.")] public float saut = 1.25f;
        [Header("Événements")]
        [Tooltip("Le code d'invitation, vide si tout le monde peut venir.")] public EvenementTexte ouverte = new EvenementTexte(); public EvenementTexte souci = new EvenementTexte(); public EvenementVisiteur visiteurEntre = new EvenementVisiteur(), visiteurSort = new EvenementVisiteur(), visiteurTombe = new EvenementVisiteur(); [Tooltip("Le visiteur, et l'objet dont il s'est servi (« Nexus Partage », On peut s'en servir).")] public EvenementAgit visiteurAgit = new EvenementAgit(); public EvenementTexte parti = new EvenementTexte(); public UnityEvent revenu = new UnityEvent();

        public Univers univers; public bool Dehors { get; private set; } public string Invitation { get; private set; }
        /// Pour un essai sans clavier.
        [NonSerialized] public bool piloter; [NonSerialized] public Vector2 pilote; [NonSerialized] public int piloteBoutons; [NonSerialized] public float angle, tangage;
        public static readonly List<NexusPorte> Toutes = new List<NexusPorte>();
        /// Un menu à nous est ouvert : la souris est libre.
        public bool Menu { get { return _choix || _menu != null; } }

        public Partage partage; float _murs; IntPtr _vivant; readonly Dictionary<uint, GameObject> _visiteurs = new Dictionary<uint, GameObject>(); string _dit = ""; bool _pret; float _dite; readonly Dictionary<string, GameObject> _cibles = new Dictionary<string, GameObject>();
        GameObject _cadre, _vueO; Mesh _vueM; Material _vueMat; RenderTexture _rt, _rtRetour; string _entree = ""; float _essai; readonly Dictionary<string, float> _rates = new Dictionary<string, float>(); Vector3 _avant; bool _aAvant; Camera _cam, _camRetour; float _presAvant = -1; int _masque; Vector3 _ecart, _pieds; bool _aPieds; Mesh _retourM; Material _retourMat; static Mesh _bloc;
        readonly List<Behaviour> _arretes = new List<Behaviour>(); Rigidbody _rb; bool _rbK; CursorLockMode _souris; bool _sourisVue; bool _choix; string _colle = ""; object _menu; string _mot = ""; Vector2 _liste;

        // --- vie ---
        void OnEnable() {
            Toutes.Add(this); Invitation = ""; Cadre(); if (!Coeur.Ouvrir(Application.persistentDataPath + "/nexus")) { Dire(Coeur.Souci); return; }
            Camera.onPreCull += AvantCamera; RenderPipelineManager.beginCameraRendering += AvantCameraSrp; if (ouvert != Qui.Personne) Ouvrir();
        }
        void OnDisable() { Camera.onPreCull -= AvantCamera; RenderPipelineManager.beginCameraRendering -= AvantCameraSrp; Toutes.Remove(this); if (Dehors) Revenir(1); FermerUnivers(); Fermer(); Rendre(); foreach (var o in new UnityEngine.Object[] { _cadre, _vueO, _vueM, _vueMat, _rt, _rtRetour, _retourM, _retourMat, _plein }) if (o != null) Destroy(o); _cadre = _vueO = null; _rt = _rtRetour = null; _vueM = _retourM = null; _vueMat = _retourMat = _plein = null; }
        void Dire(string s) { Debug.LogWarning("nexus : " + s); souci.Invoke(s); }

        // --- accueillir ---
        public bool Accueille { get { return _vivant != IntPtr.Zero; } }
        /// Jusqu'où les murs comptent : resserré tout seul si le jeu en a trop.
        public float RayonMurs { get { return _murs > 0 ? _murs : rayon; } }
        public void Ouvrir() { if (_murs <= 0) _murs = rayon; if (_vivant == IntPtr.Zero && Coeur.Monde != IntPtr.Zero) StartCoroutine(OuvrirDoucement()); }
        public void Fermer() { if (_vivant != IntPtr.Zero) { Nx.nx_vivant_fermer(_vivant); _vivant = IntPtr.Zero; } foreach (var v in _visiteurs.Values) if (v != null) { visiteurSort.Invoke(v); Destroy(v); } _visiteurs.Clear(); _pret = false; _dit = ""; Invitation = ""; }
        IEnumerator OuvrirDoucement() {
            yield return null; yield return null; var n = nom != "" ? nom : Application.productName; var p = transform.position; var d = Json.Dire(n); Func<double, string> f = Json.Dire; float h = hauteur;
            var c = Partage.Ciel(Principale()); if (Environment.GetEnvironmentVariable("NEXUS_MURS") != null) { var k = Principale(); Debug.Log("nexus ciel " + k.name + " " + k.clearFlags + " fond " + k.backgroundColor + " brume " + RenderSettings.fog + " " + RenderSettings.fogColor + " voute " + (RenderSettings.skybox != null ? RenderSettings.skybox.shader.name : "non") + " lu " + c[0] + c[1] + c[2] + " loin " + k.farClipPlane); } Func<Color, string> t = x => "[" + f(x.r) + "," + f(x.g) + "," + f(x.b) + "]"; string plus = "";
            // seulement pour un banc d'essai : une adresse fixe, un nom, un serveur voisin réglé à la main
            var e = Environment.GetEnvironmentVariable("NEXUS_ECOUTE"); if (!string.IsNullOrEmpty(e)) plus += ",\"ecoute\":" + Json.Dire(e); var id = n; var w = (Environment.GetEnvironmentVariable("NEXUS_VOISIN") ?? "").Split('='); if (w.Length == 3) { id = w[0]; plus += ",\"voisins\":{" + Json.Dire(w[1]) + ":" + Json.Dire(w[2]) + "}"; }
            if (RenderSettings.fog) plus += ",\"brouillard\":{\"couleur\":" + t(RenderSettings.fogColor.linear) + ",\"debut\":" + f(RenderSettings.fogMode == FogMode.Linear ? RenderSettings.fogStartDistance : 0) + ",\"fin\":" + f(RenderSettings.fogMode == FogMode.Linear ? RenderSettings.fogEndDistance : Mathf.Min(2.5f / Mathf.Max(RenderSettings.fogDensity, 0.001f), 2000)) + "}";
            var o = "{\"nom\":" + d + ",\"id\":" + Json.Dire(id) + ",\"invitation\":" + (ouvert == Qui.SurInvitation ? "true" : "false") + ",\"seul\":" + (Coeur.Seul ? "true" : "false") + ",\"porte\":[" + f(p.x) + "," + f(p.y) + "," + f(-p.z) + "],\"yaw\":" + f(transform.eulerAngles.y - 180)
                + ",\"ciel\":{\"haut\":" + t(c[0]) + ",\"horizon\":" + t(c[1]) + ",\"bas\":" + t(c[2]) + "},\"sans_soleil\":true,\"voyageur\":{\"hauteur\":" + f(h) + ",\"oeil\":" + f(h * 0.9) + ",\"largeur\":" + f(h / 3) + ",\"marche\":" + f(vitesse) + ",\"course\":" + f(vitesse * 1.6) + ",\"gravite\":18,\"saut\":" + f(Math.Sqrt(36 * saut)) + ",\"marche_haute\":" + f(h * 0.3) + "}" + plus + "}";
            var v = Nx.nx_vivant_creer(Coeur.Monde, Nx.T(o)); if (v == IntPtr.Zero) { Dire("l'univers ne s'ouvre pas"); yield break; } _vivant = v;
            partage = new Partage(v, this); Cibles();
            yield return partage.Preparer(); if (_vivant != v) yield break; partage.Relever(); Nx.nx_vivant_ouvrir(v); _pret = true;
        }
        void Cibles() { _cibles.Clear(); float* q = stackalloc float[3]; foreach (var k in FindObjectsOfType<NexusPartage>()) if (k.onPeutSenServir) { var cle = (k.name.Length > 24 ? k.name.Substring(0, 24) : k.name) + "#" + _cibles.Count; _cibles[cle] = k.gameObject; Repere.V(k.transform.position, q); Nx.nx_vivant_cible(_vivant, Nx.T(cle), q, k.portee, Nx.T(k.mot)); } }

        void Accueillir() {
            if (_vivant == IntPtr.Zero || !_pret) return; if (Time.unscaledTime - _dite >= 0.016f) { _dite = Time.unscaledTime; partage.Relever(); }   // soixante fois par seconde suffisent
            if (Time.frameCount % 15 == 0) { var e = Json.Lire(Nx.S(Nx.nx_vivant_etat(_vivant))); var s = Json.Texte(e, "souci"); bool o = Json.Vrai(e, "ouvert"); var d = o ? "ouvert" + Json.Texte(e, "invitation") : s; if (d != _dit) { _dit = d; if (o) { Invitation = Json.Texte(e, "invitation"); Debug.Log("nexus : « " + Json.Texte(e, "nom") + " » est ouvert" + (Invitation != "" ? " ; invitation : " + Invitation : "") + " ; " + Json.Texte(e, "formes") + " formes, " + Json.Texte(e, "choses") + " choses qui bougent" + partage.Laisse()); ouverte.Invoke(Invitation); } if (s.StartsWith("trop de murs") && _murs > 25) { _murs /= 2; Fermer(); Debug.Log("nexus : trop de murs ; seulement ceux à moins de " + _murs + " m"); Ouvrir(); return; } if (s != "") Dire(s); } }
            while (true) {
                var p = Nx.nx_vivant_geste(_vivant); if (p == IntPtr.Zero) break; var g = Json.Lire(Nx.S(p)); uint q = (uint)Json.Nombre(g, "qui"); GameObject c; _visiteurs.TryGetValue(q, out c);
                switch (Json.Texte(g, "quoi")) {
                    case "entre": if (c == null) { c = Corps(Json.Texte(g, "visiteur")); _visiteurs[q] = c; } visiteurEntre.Invoke(c); break;
                    case "sort": if (c != null) { _visiteurs.Remove(q); visiteurSort.Invoke(c); Destroy(c); } break;
                    case "agit": { GameObject o; if (c != null && _cibles.TryGetValue(Json.Texte(g, "cible"), out o)) { visiteurAgit.Invoke(c, o); var k = o != null ? o.GetComponent<NexusPartage>() : null; if (k != null) k.servi.Invoke(c); } break; }
                    case "tombe": if (c != null) visiteurTombe.Invoke(c); break;
                } }
            uint n; var l = Nx.nx_vivant_venus(_vivant, &n); for (int i = 0; i < n; i++) { GameObject c; if (!_visiteurs.TryGetValue(l[i].id, out c) || c == null) continue; var t = c.transform; var ou = Repere.V(l[i].p); t.position = (t.position - ou).sqrMagnitude > 9 ? ou : Vector3.Lerp(t.position, ou, 0.35f); t.rotation = Quaternion.Slerp(t.rotation, Quaternion.Euler(0, Repere.Angle(l[i].lacet), 0), 0.35f); }
        }
        /// Le corps d'un visiteur chez nous : que les zones du jeu reconnaissent, mais qui n'est pas son joueur.
        GameObject Corps(string qui) {
            var o = new GameObject("Visiteur du nexus"); o.AddComponent<NexusVisiteur>().qui = qui; var c = o.AddComponent<CapsuleCollider>(); c.height = hauteur; c.radius = hauteur / 6; c.center = Vector3.up * hauteur / 2; var r = o.AddComponent<Rigidbody>(); r.isKinematic = true; r.useGravity = false; if (joueur != null) foreach (var j in joueur.GetComponentsInChildren<Collider>()) if (j.enabled) Physics.IgnoreCollision(c, j);
            Solide(PrimitiveType.Capsule, o.transform, new Vector3(0, hauteur / 2, 0), new Vector3(hauteur / 3, hauteur / 2, hauteur / 3), new Color(0.29f, 0.75f, 0.78f)); Solide(PrimitiveType.Cube, o.transform, new Vector3(0, hauteur * 0.86f, hauteur / 8), new Vector3(hauteur / 5, hauteur / 12, hauteur / 10), new Color(0.05f, 0.08f, 0.12f)); return o;
        }
        static GameObject Solide(PrimitiveType g, Transform p, Vector3 ou, Vector3 t, Color c) { var o = GameObject.CreatePrimitive(g); var x = o.GetComponent<Collider>(); if (x != null) { x.enabled = false; Destroy(x); } o.transform.SetParent(p, false); o.transform.localPosition = ou; o.transform.localScale = t; o.GetComponent<Renderer>().sharedMaterial = Plein(c); return o; }
        static readonly Dictionary<Color, Material> _pleins = new Dictionary<Color, Material>();
        static Material Plein(Color c) {
            Material m; if (_pleins.TryGetValue(c, out m) && m != null) return m; var r = GraphicsSettings.currentRenderPipeline; var s = r == null ? Shader.Find("Standard") ?? Shader.Find("Legacy Shaders/Diffuse") : Shader.Find(r.GetType().Name.Contains("HD") ? "HDRP/Lit" : "Universal Render Pipeline/Lit") ?? Shader.Find("Universal Render Pipeline/Simple Lit") ?? Shader.Find("Universal Render Pipeline/Unlit");
            if (s != null && s.isSupported) { m = new Material(s); foreach (var k in new[] { "_BaseColor", "_Color" }) if (m.HasProperty(k)) m.SetColor(k, c); } else { var t = new Texture2D(1, 1); t.SetPixel(0, 0, c); t.Apply(); m = Univers.Affiche(t); } return _pleins[c] = m;
        }
        uint? Numero(GameObject c) { foreach (var x in _visiteurs) if (x.Value == c) return x.Key; return null; }
        /// Tes règles déplacent un visiteur.
        public void Deplacer(GameObject corps, Vector3 ou, float? angleY = null) { var q = Numero(corps); if (q == null || _vivant == IntPtr.Zero) return; float* p = stackalloc float[3]; Repere.V(ou, p); Nx.nx_vivant_placer(_vivant, q.Value, p, angleY.HasValue ? Repere.Lacet(angleY.Value) : float.NaN); }
        /// Un message pour lui, ou pour tous si `corps` est nul : docs/PROTOCOLE.md, « menu », « voile », « calques ».
        public void Envoyer(GameObject corps, string json) { if (_vivant == IntPtr.Zero) return; if (corps == null) Nx.nx_vivant_dire(_vivant, 0, Nx.T(json)); else { var q = Numero(corps); if (q != null) Nx.nx_vivant_dire(_vivant, q.Value, Nx.T(json)); } }

        // --- la porte ---
        static Mesh Bloc() { if (_bloc == null) { var o = GameObject.CreatePrimitive(PrimitiveType.Cube); _bloc = o.GetComponent<MeshFilter>().sharedMesh; o.SetActive(false); Destroy(o); } return _bloc; }
        Vector4[] Barres() { float x = taille.x / 2 + 0.08f, h = taille.y; return new[] { new Vector4(-x, h / 2, 0.16f, h + 0.32f), new Vector4(x, h / 2, 0.16f, h + 0.32f), new Vector4(0, h + 0.08f, taille.x, 0.16f) }; }
        void Cadre() { _cadre = new GameObject("cadre"); _cadre.transform.SetParent(transform, false); foreach (var b in Barres()) Solide(PrimitiveType.Cube, _cadre.transform, new Vector3(b.x, b.y, 0), new Vector3(b.z, b.w, 0.24f), new Color(0.36f, 0.72f, 0.76f)); }
        Matrix4x4 Ici { get { return Matrix4x4.TRS(transform.position, Quaternion.Euler(0, transform.eulerAngles.y, 0), Vector3.one); } }
        Matrix4x4 LaBas { get { return Matrix4x4.TRS(univers.Porte, Quaternion.Euler(0, univers.Angle, 0), Vector3.one); } }

        public Camera Principale() { if (_cam != null && _cam.isActiveAndEnabled && _cam.targetTexture == null) return _cam; _cam = Camera.main; if (_cam != null && _cam.targetTexture == null) return _cam; _cam = null; foreach (var c in Camera.allCameras) if (c.targetTexture == null && c.cullingMask != 0 && (_cam == null || c.fieldOfView > 1 && c.depth < _cam.depth)) _cam = c; return _cam; }
        Transform Trouver(Camera c) {
            if (joueur != null) return joueur; if (c == null) return null; var cc = c.GetComponentInParent<CharacterController>(); if (cc != null) return joueur = cc.transform; var rb = c.GetComponentInParent<Rigidbody>(); if (rb != null) return joueur = rb.transform;
            float d = 15; foreach (var x in FindObjectsOfType<CharacterController>()) { var y = Vector3.Distance(x.transform.position, c.transform.position); if (y < d) { d = y; joueur = x.transform; } } if (joueur == null) { try { var o = GameObject.FindWithTag("Player"); if (o != null && o.GetComponentInChildren<Rigidbody>() != null) joueur = o.GetComponentInChildren<Rigidbody>().transform; } catch (UnityException) { } } return joueur;
        }
        float _cherche;
        /// Première personne : c'est l'œil qui passe. Sinon, le corps.
        bool Oeil(Camera c) { return joueur == null || c.transform.IsChildOf(joueur) || Vector3.Distance(c.transform.position, joueur.position) < 2.2f && Mathf.Abs(c.transform.position.x - joueur.position.x) + Mathf.Abs(c.transform.position.z - joueur.position.z) < 0.6f; }

        /// La part de la porte qu'on voit, dans son repère : la caméra d'en face vise exactement ce rectangle. Son plan proche est la porte elle-même, donc rien de ce qui est derrière ne passe devant, et l'image a toujours la finesse de l'écran.
        bool Fenetre(Matrix4x4 porte, Matrix4x4 vp, Vector3 oeil, out Rect r) {
            var l = new List<Vector3> { new Vector3(-taille.x / 2, 0, 0), new Vector3(taille.x / 2, 0, 0), new Vector3(taille.x / 2, taille.y, 0), new Vector3(-taille.x / 2, taille.y, 0) }; var pl = GeometryUtility.CalculateFrustumPlanes(vp * porte); r = new Rect();
            for (int k = 0; k < 4; k++) { var s = new List<Vector3>(); for (int i = 0; i < l.Count; i++) { var a = l[i]; var b = l[(i + 1) % l.Count]; float x = pl[k].GetDistanceToPoint(a), y = pl[k].GetDistanceToPoint(b); if (x >= 0) s.Add(a); if (x >= 0 != y >= 0) s.Add(Vector3.Lerp(a, b, x / (x - y))); } l = s; if (l.Count < 3) return false; }
            Vector2 min = l[0], max = l[0]; foreach (var p in l) { min = Vector2.Min(min, p); max = Vector2.Max(max, p); } if (max.x - min.x < 0.001f || max.y - min.y < 0.001f) return false; r = Rect.MinMaxRect(min.x, min.y, max.x, max.y); return true;
        }
        /// L'œil, dans le repère d'une porte → où il est de l'autre côté, son sens, son image.
        static void Viser(Matrix4x4 vers, Vector3 o, Rect r, out Vector3 ou, out Quaternion sens, out Matrix4x4 proj) {
            float s = o.z >= 0 ? -1 : 1; ou = vers.MultiplyPoint3x4(o); sens = vers.rotation * Quaternion.LookRotation(new Vector3(0, 0, s)); float g = s > 0 ? r.xMin - o.x : o.x - r.xMax, d = s > 0 ? r.xMax - o.x : o.x - r.xMin, b = r.yMin - o.y, h = r.yMax - o.y, z = Mathf.Max(Mathf.Abs(o.z), 0.001f), pres = Mathf.Max(z, 0.04f), k = pres / z; proj = Matrix4x4.Frustum(g * k, d * k, b * k, h * k, pres, 1500);
        }
        static Matrix4x4 Vue(Vector3 p, Quaternion q) { return Matrix4x4.Scale(new Vector3(1, 1, -1)) * Matrix4x4.TRS(p, q, Vector3.one).inverse; }
        static void Vitre(ref Mesh m, Rect r, bool face) {
            if (m == null) { m = new Mesh { hideFlags = HideFlags.HideAndDontSave }; m.MarkDynamic(); } float g = face ? 1 : 0; m.vertices = new[] { new Vector3(r.xMin, r.yMin, 0), new Vector3(r.xMax, r.yMin, 0), new Vector3(r.xMin, r.yMax, 0), new Vector3(r.xMax, r.yMax, 0) }; m.uv = new[] { new Vector2(g, 0), new Vector2(1 - g, 0), new Vector2(g, 1), new Vector2(1 - g, 1) }; m.colors = new[] { Color.white, Color.white, Color.white, Color.white }; m.normals = new[] { Vector3.forward, Vector3.forward, Vector3.forward, Vector3.forward }; if (m.triangles.Length == 0) m.triangles = new[] { 0, 2, 1, 1, 2, 3, 0, 1, 2, 1, 3, 2 }; /* des deux côtés : le shader de base d'Unity n'en dessine qu'un */ m.RecalculateBounds();
        }
        static bool Image(ref RenderTexture t) { int w = Mathf.Max(Screen.width, 16), h = Mathf.Max(Screen.height, 16); if (t != null && t.width == w && t.height == h) return false; if (t != null) { t.Release(); Destroy(t); } t = new RenderTexture(w, h, 24, RenderTextureFormat.Default, RenderTextureReadWrite.Default) { hideFlags = HideFlags.HideAndDontSave, antiAliasing = 4, useMipMap = false }; t.Create(); return true; }

        void AvantCameraSrp(ScriptableRenderContext x, Camera c) { AvantCamera(c); }
        void AvantCamera(Camera c) {
            if (Dehors || c != Principale()) return; var ici = Ici; var o = ici.inverse.MultiplyPoint3x4(c.transform.position); _loin = o.magnitude; if (univers == null || !univers.La) return;
            // ici, et pas dans LateUpdate : le jeu a fini de placer sa caméra. L'image où l'œil passe est donc déjà celle de l'autre côté.
            Passe(c); if (Dehors) { Voyager(false); return; } bool pres = o.magnitude < 3.5f;
            if (pres && c.nearClipPlane > 0.05f) { _presAvant = c.nearClipPlane; c.nearClipPlane = 0.05f; } else if (!pres) Rendre();
            Rect r; bool vu = o.magnitude < 80 && Fenetre(ici, c.projectionMatrix * c.worldToCameraMatrix, o, out r); if (_vueO != null) _vueO.SetActive(vu); if (!vu) return; Fenetre(ici, c.projectionMatrix * c.worldToCameraMatrix, o, out r);
            bool neuf = Image(ref _rt); if (_vueO == null) { _vueO = new GameObject("vue"); _vueO.transform.SetParent(_cadre.transform, false); Vitre(ref _vueM, r, true); _vueO.AddComponent<MeshFilter>().sharedMesh = _vueM; var mr = _vueO.AddComponent<MeshRenderer>(); mr.shadowCastingMode = ShadowCastingMode.Off; mr.receiveShadows = false; neuf = true; }
            if (neuf) { if (_vueMat != null) Destroy(_vueMat); _vueMat = Univers.Affiche(_rt); _vueO.GetComponent<MeshRenderer>().sharedMaterial = _vueMat; }
            Vector3 ou; Quaternion q; Matrix4x4 p; Viser(LaBas, o, r, out ou, out q, out p); univers.Dessiner(_rt, Vue(ou, q), p, ou, null); Vitre(ref _vueM, r, o.z >= 0);
        }
        void Rendre() { if (_presAvant > 0 && _cam != null) _cam.nearClipPlane = _presAvant; _presAvant = -1; }

        void Joindre(string e) { FermerUnivers(); _entree = e; univers = new Univers(); univers.Ouvrir(e); }
        public void FermerUnivers() { if (univers != null) univers.Fermer(); univers = null; _entree = ""; if (_vueO != null) _vueO.SetActive(false); }

        void Update() {
            if (Coeur.Monde == IntPtr.Zero) return; Accueillir(); if (univers != null) { bool la = univers.La; univers.Tour(); if (!la && univers.La) Debug.Log("nexus : la porte montre « " + univers.Nom + " »"); if (univers.Rompu) { var s = univers.Souci; _rates[_entree] = Time.unscaledTime; if (Dehors) Revenir(1); FermerUnivers(); Dire(s); } }
            var c = Principale(); if (c == null) return; if (!Dehors) { if (joueur == null && Time.unscaledTime > _cherche) { _cherche = Time.unscaledTime + 1; Trouver(c); } 
                if (univers == null && _loin < 60 && Time.unscaledTime > _essai) { _essai = Time.unscaledTime + 1; var e = Coeur.Chercher(meneA); float t; if (e != "" && (!_rates.TryGetValue(e, out t) || Time.unscaledTime - t > 10)) Joindre(e); }
                var p = joueur != null ? joueur.position : c.transform.position; var pres = new Vector2(p.x - transform.position.x, p.z - transform.position.z).magnitude < 3; if (!pres && _choix && !libre) Choisir(false); if (pres && meneA == "" && !_choix && Touches.Frappee(KeyCode.E)) Choisir(true); if (_choix && Touches.Frappee(KeyCode.Escape)) Choisir(false); }
        }
        /// Le greffon ouvre le choix de loin.
        [NonSerialized] public bool libre;
        public void Choisir(bool oui) { if (_choix == oui) return; _choix = oui; libre = false; if (oui) { _souris = Cursor.lockState; _sourisVue = Cursor.visible; Bloquer(true); } else { Bloquer(false); Cursor.lockState = _souris; Cursor.visible = _sourisVue; } }

        void LateUpdate() {
            if (Menu) { Cursor.lockState = CursorLockMode.None; Cursor.visible = true; } if (univers == null || !univers.La) return; if (Dehors) Voyager(true);
        }
        float _loin = 1e9f;
        void Passe(Camera c) {
            bool oeil = Oeil(c); var p = Ici.inverse.MultiplyPoint3x4(oeil ? c.transform.position : joueur.position); var a = _avant; bool avait = _aAvant; _avant = p; _aAvant = true; if (!avait || (a - p).sqrMagnitude > 9) return; float s = oeil ? 0.07f : 0, q = Mathf.Sign(a.z);
            if (Mathf.Abs(a.z) <= s || p.z * q > s) return; if (Mathf.Abs(p.x) < taille.x / 2 && p.y > (oeil ? 0.1f : -0.7f) && p.y < taille.y + (oeil ? 0 : -0.2f)) Partir(q);
        }
        /// Le joueur part. Son corps reste à la porte et ne reçoit plus rien du clavier ; le jeu continue. `par` : 1 s'il la prend de face, −1 par derrière.
        public void Partir(float par) {
            if (univers == null || !univers.La || Dehors) return; if (_choix) Choisir(false); var c = Principale(); var m = LaBas * Ici.inverse; var o = m.MultiplyPoint3x4(c.transform.position); var f = m.MultiplyVector(c.transform.forward); angle = Mathf.Atan2(f.x, f.z) * Mathf.Rad2Deg; tangage = Mathf.Clamp(-Mathf.Asin(Mathf.Clamp(f.y, -1, 1)) * Mathf.Rad2Deg, -85, 85);
            var corps = joueur != null ? m.MultiplyPoint3x4(joueur.position) : o; var l = LaBas.inverse.MultiplyPoint3x4(Oeil(c) ? o : corps); l.z = -0.06f * par; l.y = 0; l.x = Mathf.Clamp(l.x, -taille.x / 2 + 0.3f, taille.x / 2 - 0.3f); var ou = LaBas.MultiplyPoint3x4(l); if (Vector3.Dot(Quaternion.Euler(0, angle, 0) * Vector3.forward, LaBas.MultiplyVector(new Vector3(0, 0, -par))) < 0.2f) angle = univers.Angle + (par > 0 ? 180 : 0);
            double* p = stackalloc double[3]; double* e = stackalloc double[3]; Repere.V(ou, p); e[0] = e[1] = e[2] = 0; Nx.nx_entrer(univers.V, p, e, Repere.Lacet(angle)); Dehors = true; univers.Dedans = true; double* r = stackalloc double[4]; Nx.nx_pieds(univers.V, r); _ecart = Oeil(c) ? o - (Repere.V(r) + Vector3.up * (float)r[3]) : Vector3.zero; if (_ecart.magnitude > 1.5f) _ecart = Vector3.zero; _aPieds = false;
            Rendre(); _souris = Cursor.lockState; _sourisVue = Cursor.visible; Bloquer(true); _masque = c.cullingMask; c.cullingMask = 0; if (_vueO != null) _vueO.SetActive(false); Image(ref _rt); parti.Invoke(univers.Nom);
        }
        /// `par` : le côté de la porte où il ressort.
        public void Revenir(float par) {
            if (!Dehors) return; Dehors = false; _aAvant = false; if (univers != null) { univers.Dedans = false; if (univers.V != IntPtr.Zero) Nx.nx_sortir(univers.V); } if (_cam != null) _cam.cullingMask = _masque; _menu = null; Bloquer(false); Cursor.lockState = _souris; Cursor.visible = _sourisVue; if (_camRetour != null) Destroy(_camRetour.gameObject);
            if (joueur != null) { var cc = joueur.GetComponent<CharacterController>(); bool on = cc != null && cc.enabled; if (on) cc.enabled = false; var p = Ici.MultiplyPoint3x4(new Vector3(0, 0, 0.7f * par)); float pied = 0; var col = joueur.GetComponent<Collider>(); if (col != null) pied = Mathf.Max(0, joueur.position.y - col.bounds.min.y); joueur.position = p + Vector3.up * (pied + 0.05f); if (_rb != null) _rb.position = joueur.position; Physics.SyncTransforms(); if (on) cc.enabled = true; } revenu.Invoke();
        }
        static readonly HashSet<string> Garder = new HashSet<string> { "NetworkIdentity", "NetworkObject", "NetworkTransform", "ClientNetworkTransform", "PhotonView", "PhotonTransformView", "UniversalAdditionalCameraData", "HDAdditionalCameraData", "PostProcessLayer", "AudioListener", "EventSystem" };
        /// Ce qui fait bouger le joueur et sa caméra se tait, puis reprend.
        void Bloquer(bool oui) {
            if (!oui) { foreach (var b in _arretes) if (b != null) b.enabled = true; _arretes.Clear(); if (_rb != null) _rb.isKinematic = _rbK; _rb = null; return; }
            if (_arretes.Count > 0) return; var l = new HashSet<MonoBehaviour>(); var c = Principale(); if (joueur != null) foreach (var x in joueur.GetComponentsInChildren<MonoBehaviour>()) l.Add(x); if (c != null) { foreach (var x in c.GetComponentsInParent<MonoBehaviour>()) l.Add(x); foreach (var x in c.GetComponents<MonoBehaviour>()) l.Add(x); }
            foreach (var x in l) { if (x == null || !x.enabled || x is NexusPorte || x is NexusPartage || Garder.Contains(x.GetType().Name) || x.GetComponentInParent<NexusPorte>() != null) continue; x.enabled = false; _arretes.Add(x); } if (joueur != null) { _rb = joueur.GetComponent<Rigidbody>(); if (_rb != null) { _rbK = _rb.isKinematic; _rb.isKinematic = true; } }
        }

        /// `retour` faux : pendant le dessin de la caméra du jeu, où l'on ne peut pas en lancer une autre.
        void Voyager(bool retour) {
            var c = Principale(); var v = univers.V; var a = piloter ? pilote : Vector2.zero; int b = piloter ? piloteBoutons : 0; if (!piloter && !Menu) { Cursor.lockState = CursorLockMode.Locked; Cursor.visible = false; a = Touches.Marche(); var s = Touches.Souris(); angle += s.x; tangage = Mathf.Clamp(tangage - s.y, -85, 85); b = (Touches.Tenue(KeyCode.Space) ? 1 : 0) | (Touches.Tenue(KeyCode.LeftShift) ? 2 : 0) | (Touches.Clic(0, false) ? 4 : 0) | (Touches.Tenue(KeyCode.E) ? 8 : 0); if (Touches.Frappee(KeyCode.Escape)) { Revenir(1); return; } }
            float lac; if (Nx.nx_regard(v, &lac) != 0) angle = Repere.Angle(lac); Nx.nx_marcher(v, Mathf.Clamp(a.x, -1, 1), Mathf.Clamp(-a.y, -1, 1), (byte)b, Repere.Lacet(angle)); double* r = stackalloc double[4]; Nx.nx_pieds(v, r); var pieds = Repere.V(r); _ecart *= Mathf.Exp(-Time.unscaledDeltaTime * 8); var oeil = pieds + Vector3.up * (float)r[3] + _ecart; var sens = Quaternion.Euler(tangage, angle, 0);
            var l = LaBas.inverse.MultiplyPoint3x4(pieds); if (_aPieds && _pieds.z < 0 != l.z < 0 && Mathf.Abs(l.x) < taille.x / 2 && Mathf.Abs(l.y) < taille.y) { Revenir(l.z >= 0 ? 1 : -1); return; } _pieds = l; _aPieds = true;
            Image(ref _rt); float fov = c != null && !c.orthographic ? Mathf.Clamp(c.fieldOfView, 50, 90) : 70; var vue = Vue(oeil, sens); var proj = Matrix4x4.Perspective(fov, _rt.width / (float)_rt.height, 0.04f, 1500); var porte = LaBas; var o = porte.inverse.MultiplyPoint3x4(oeil); Rect f; bool vu = retour && o.magnitude < 80 && Fenetre(porte, proj * vue, o, out f); if (vu) { Fenetre(porte, proj * vue, o, out f); Retour(c, o, f); }
            univers.Dessiner(_rt, vue, proj, oeil, k => { foreach (var x in Barres()) k.DrawMesh(Bloc(), porte * Matrix4x4.TRS(new Vector3(x.x, x.y, 0), Quaternion.identity, new Vector3(x.z, x.w, 0.24f)), Univers.Cadre, 0, 0); if (vu && _retourM != null) { k.DrawMesh(_retourM, porte, Univers.Fond, 0, 0); k.DrawMesh(_retourM, porte, _retourMat, 0, 0); } });
            var ear = FindEar(); univers.Bruits(oeil, sens, ear); double* oe = stackalloc double[3]; double* re = stackalloc double[3]; Repere.V(oeil, oe); Repere.V(sens * Vector3.forward, re); bool agir = !piloter && !Menu && Touches.Frappee(KeyCode.E) || _agir; _agir = false; _mot = Nx.S(Nx.nx_cible(v, oe, re, (byte)(agir ? 1 : 0))); if (agir) Nx.nx_main(v, re, 0); if (!piloter && !Menu) for (int i = 0; i < 2; i++) if (Touches.Clic(i, true)) Nx.nx_main(v, re, (byte)(i + 1));
            var me = Nx.S(Nx.nx_menu(v)); if (me != "") _menu = Json.Lire(me);
        }
        bool _agir; public void Agir() { _agir = true; } AudioListener _oreille; Transform FindEar() { if (_oreille == null || !_oreille.isActiveAndEnabled) _oreille = FindObjectOfType<AudioListener>(); return _oreille != null ? _oreille.transform : null; }

        /// Notre jeu, vu par la porte de retour.
        void Retour(Camera c, Vector3 o, Rect f) {
            if (c == null) return; bool neuf = Image(ref _rtRetour); if (_retourMat == null || neuf) { if (_retourMat != null) Destroy(_retourMat); _retourMat = Univers.Peinture(_rtRetour); }
            if (_camRetour == null) { var g = new GameObject("nexus retour") { hideFlags = HideFlags.HideAndDontSave }; _camRetour = g.AddComponent<Camera>(); _camRetour.CopyFrom(c); _camRetour.enabled = false; _camRetour.rect = new Rect(0, 0, 1, 1); } _camRetour.targetTexture = _rtRetour; _camRetour.cullingMask = _masque; Vector3 ou; Quaternion q; Matrix4x4 p; Viser(Ici, o, f, out ou, out q, out p); _camRetour.transform.SetPositionAndRotation(ou, q); _camRetour.nearClipPlane = 0.05f; _camRetour.farClipPlane = 1500; _camRetour.projectionMatrix = p; _camRetour.Render(); Vitre(ref _retourM, f, o.z >= 0);
        }

        // --- à l'écran ---
        /// Ce que l'écran fait d'une image peinte par l'interface : certains rendus (URP avec Vulkan) la convertissent une deuxième fois, et tout pâlit. Mesuré une fois, sur un gris.
        int _palit; Material _plein;
        void Ecran() {
            var r = new Rect(0, 0, Screen.width, Screen.height);
            if (_palit == 0) { _palit = 1; if (QualitySettings.activeColorSpace == ColorSpace.Linear) {
                var g = RenderTexture.GetTemporary(8, 8, 0, RenderTextureFormat.ARGB32, RenderTextureReadWrite.sRGB); var a = RenderTexture.active; RenderTexture.active = g; GL.Clear(true, true, new Color(0.2f, 0.2f, 0.2f, 1)); var x = new Texture2D(1, 1, TextureFormat.RGB24, false); x.ReadPixels(new Rect(4, 4, 1, 1), 0, 0); int d = x.GetPixels32()[0].r; RenderTexture.active = a;
                var m = GUI.matrix; GUI.matrix = Matrix4x4.identity; GUI.DrawTexture(new Rect(0, 0, 32, 32), g, ScaleMode.StretchToFill, false); GUI.matrix = m; x.ReadPixels(new Rect(16, a != null ? a.height - 16 : Screen.height - 16, 1, 1), 0, 0); int v = x.GetPixels32()[0].r; Destroy(x); RenderTexture.ReleaseTemporary(g);
                if (v > d + 25) _palit = 2; if (Environment.GetEnvironmentVariable("NEXUS_MURS") != null) Debug.Log("nexus écran : gris " + v + " (" + d + " attendu)"); } }
            if (_palit == 2) { if (_plein == null || _plein.mainTexture != _rt) { if (_plein != null) Destroy(_plein); _plein = Univers.Affiche(_rt); } Graphics.DrawTexture(r, _rt, new Rect(0, 0, 1, 1), 0, 0, 0, 0, Color.white, _plein); }
            else GUI.DrawTexture(r, _rt, ScaleMode.StretchToFill, false);
        }
        void OnGUI() {
            if (Dehors && univers != null) { GUI.depth = -900; if (Event.current.type == EventType.Repaint && _rt != null) { Ecran(); univers.Calques(); } if (_mot != "") Mot(_mot + "  [E]", Screen.height * 0.8f); }
            if (_menu != null) MenuUnivers(); else if (_choix) MenuChoix(); else if (!Dehors && meneA == "" && ouvert == Qui.Personne && _cam != null && Vector3.Distance(_cam.transform.position, transform.position) < 3.5f) Mot("Choisir où mène cette porte  [E]", Screen.height * 0.8f);
        }
        static GUIStyle _g; static float Ech { get { return Mathf.Max(1, Screen.height / 720f); } }
        static void Mot(string s, float y) { if (_g == null) _g = new GUIStyle(GUI.skin.label) { alignment = TextAnchor.MiddleCenter }; _g.fontSize = (int)(18 * Ech); var r = new Rect(0, y, Screen.width, 40 * Ech); var c = GUI.color; GUI.color = new Color(0, 0, 0, 0.8f); GUI.Label(new Rect(r.x + 2, r.y + 2, r.width, r.height), s, _g); GUI.color = c; GUI.Label(r, s, _g); }
        Rect Panneau(string titre, float h) { var m = GUI.matrix; float e = Ech; GUI.matrix = Matrix4x4.Scale(new Vector3(e, e, 1)); var r = new Rect(Screen.width / e / 2 - 210, Screen.height / e / 2 - h / 2, 420, h); GUI.color = new Color(0.04f, 0.09f, 0.11f, 0.95f); GUI.DrawTexture(r, Texture2D.whiteTexture); GUI.color = Color.white; GUI.Label(new Rect(r.x + 16, r.y + 10, 388, 24), titre); return new Rect(r.x + 16, r.y + 38, 388, h - 48); }
        void MenuChoix() {
            GUI.depth = -1000; var m = GUI.matrix; var r = Panneau("Où mène cette porte ?", 330); GUILayout.BeginArea(r); _liste = GUILayout.BeginScrollView(_liste, GUILayout.Height(170)); var l = Coeur.Ouverts(); if (l.Count == 0) GUILayout.Label("Aucun univers ouvert en ce moment."); foreach (var u in l) if (GUILayout.Button(u.Nom)) { FermerUnivers(); meneA = u.Nom; Choisir(false); } GUILayout.EndScrollView();
            GUILayout.Label("Ou coller une invitation (nexus-…)"); GUILayout.BeginHorizontal(); _colle = GUILayout.TextField(_colle, 400); if (GUILayout.Button("Coller", GUILayout.Width(60))) _colle = GUIUtility.systemCopyBuffer; if (GUILayout.Button("Aller", GUILayout.Width(60)) && _colle.Trim() != "") { FermerUnivers(); meneA = _colle.Trim(); Choisir(false); } GUILayout.EndHorizontal(); var a = Coeur.Avis(); if (a != "") GUILayout.Label(a);
            if (Invitation != "") { GUILayout.BeginHorizontal(); GUILayout.Label("Ta partie est ouverte."); if (GUILayout.Button("Copier l'invitation")) GUIUtility.systemCopyBuffer = Invitation; GUILayout.EndHorizontal(); } if (GUILayout.Button("Fermer")) Choisir(false); GUILayout.EndArea(); GUI.matrix = m;
        }
        void MenuUnivers() {
            GUI.depth = -1000; var m = GUI.matrix; var j = _menu; var r = Panneau(Json.Texte(j, "titre"), 330); GUILayout.BeginArea(r); _liste = GUILayout.BeginScrollView(_liste, GUILayout.Height(250)); foreach (var x in Json.Liste(j, "lignes")) { var b = Json.Texte(x, "bouton"); var t = Json.Texte(x, "texte"); if (b != "") { if (GUILayout.Button(t != "" ? t : b)) { Nx.nx_bouton(univers.V, Nx.T(Json.Texte(j, "id")), Nx.T(b)); _menu = null; } } else GUILayout.Label(t != "" ? t : x as string ?? ""); } GUILayout.EndScrollView(); if (GUILayout.Button("Fermer")) _menu = null; GUILayout.EndArea(); GUI.matrix = m;
        }
#if UNITY_EDITOR
        void OnDrawGizmos() { Gizmos.matrix = Ici; Gizmos.color = new Color(0.36f, 0.72f, 0.76f); Gizmos.DrawWireCube(new Vector3(0, taille.y / 2, 0), new Vector3(taille.x, taille.y, 0.1f)); Gizmos.color = Color.blue; Gizmos.DrawLine(Vector3.zero, Vector3.forward); }
#endif
    }

    /// Sur un visiteur, dans ta scène : tes zones le reconnaissent par ce composant. `qui` : le même à chaque visite.
    public sealed class NexusVisiteur : MonoBehaviour { public string qui; }
}
