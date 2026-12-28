// Un autre univers, dessiné dans Unity. Pas une scène : une suite de dessins (CommandBuffer) dans une image, avec nos propres matrices. Donc aucune caméra, aucune couche, aucun objet
// ajoutés au jeu, et le même code sous le rendu intégré, URP et HDRP. Seuls servent des shaders que tout jeu Unity contient déjà : un greffon ne peut pas en apporter.
// La lumière est donc calculée ici, une fois, et peinte sur les points. Ce qui a une image se dessine en deux temps : sa profondeur, puis son image là où elle est devant.
using System;
using System.Collections.Generic;
using System.Diagnostics;
using UnityEngine;
using UnityEngine.Rendering;

namespace Iris.Nexus {
    public sealed unsafe class Univers {
        public bool La, Rompu, Dedans; public string Souci = "", Nom = ""; public Vector3 Porte; public float Angle; public IntPtr V; public bool Jeu;
        int _lieu = -1; NxInfos _i; bool _gamma;

        // --- ce que le cœur donne, gardé en listes d'Unity ---
        enum Genre { Uni, Image, Troue, Fondu, Ciel }
        sealed class Mat { public Genre g; public Color c; public Vector3 lueur; public bool nu; public float vpm; public int image = -1; public bool suite; public Material m, glisse; }
        sealed class Piece { public Vector3[] p, n; public Vector2[] uv; public Color[] c; public Vector4[] h; public List<int[]> ix = new List<int[]>(); public List<Mat> m = new List<Mat>(); public Bounds b; }
        struct Anime { public int i; public Vector4 h; public Vector3 p, haut, n; public Vector2 uv; public Color c; public Mat m; }
        sealed class Lot { public Mesh g; public List<Mat> m = new List<Mat>(); public Bounds b; public List<Anime> a; public Vector3[] p; public Vector2[] uv; public Color[] c; public HashSet<int> h; }
        readonly Dictionary<uint, Piece[]> _formes = new Dictionary<uint, Piece[]>(); readonly Dictionary<string, Mat> _mats = new Dictionary<string, Mat>(); readonly Dictionary<int, Texture2D> _images = new Dictionary<int, Texture2D>(); readonly Dictionary<int, bool> _suites = new Dictionary<int, bool>();
        readonly List<Lot> _fixes = new List<Lot>(); readonly Dictionary<long, Lot> _mobiles = new Dictionary<long, Lot>(); readonly Dictionary<uint, Lot> _blocs = new Dictionary<uint, Lot>(); readonly Queue<uint> _blocsAFaire = new Queue<uint>(); Mat[] _matsBlocs = new Mat[0];
        readonly Queue<List<NxMobile>> _aFaire = new Queue<List<NxMobile>>(); NxLumiere[] _lampes = new NxLumiere[0]; Mesh _ciel, _pano; Material _panoMat; float[] _h = new float[0], _havant = new float[0]; readonly Dictionary<int, AudioClip> _sons = new Dictionary<int, AudioClip>(); readonly Dictionary<int, Mesh> _figures = new Dictionary<int, Mesh>();

        static Material _uni, _fond, _voile, _libre; static Shader _peint, _peintGlisse; CommandBuffer _cb; MaterialPropertyBlock _bloc;
        public int Dessins, Points;
        static Material _cadre; public static Material Fond { get { return _fond; } } public static Material Cadre { get { if (_cadre == null) { _cadre = new Material(_uni) { hideFlags = HideFlags.HideAndDontSave }; _cadre.SetColor("_Color", QualitySettings.activeColorSpace == ColorSpace.Gamma ? new Color(0.36f, 0.62f, 0.66f) : new Color(0.36f, 0.62f, 0.66f).linear); } return _cadre; } }
        public static Material Peinture(Texture t) { Pret(); return Neuf(_peint, t); }

        /// Faux : ce jeu n'a aucun des shaders dont on a besoin.
        public static bool Pret() {
            if (_uni != null) return _peint != null;
            var s = Shader.Find("Hidden/Internal-Colored"); if (s == null) return false;
            _uni = Neuf(s); _uni.SetInt("_SrcBlend", 1); _uni.SetInt("_DstBlend", 0); _uni.SetInt("_Cull", 0); _uni.SetInt("_ZWrite", 1); _uni.SetInt("_ZTest", 4);
            _fond = new Material(_uni) { hideFlags = HideFlags.HideAndDontSave }; _fond.SetInt("_SrcBlend", 0); _fond.SetInt("_DstBlend", 1);   // rien que la profondeur
            _voile = new Material(_uni) { hideFlags = HideFlags.HideAndDontSave }; _voile.SetInt("_SrcBlend", 5); _voile.SetInt("_DstBlend", 10); _voile.SetInt("_ZWrite", 0);
            _libre = new Material(_uni) { hideFlags = HideFlags.HideAndDontSave }; _libre.SetInt("_ZWrite", 0);
            _peintGlisse = Shader.Find("UI/Default"); _peint = Shader.Find("Sprites/Default") ?? _peintGlisse ?? Shader.Find("Unlit/Transparent"); if (_peintGlisse == null) _peintGlisse = _peint; return _peint != null;
        }
        static Material Neuf(Shader s) { return new Material(s) { hideFlags = HideFlags.HideAndDontSave }; }
        static Material Neuf(Shader s, Texture t) { var m = Neuf(s); m.mainTexture = t; m.SetInt("unity_GUIZTestMode", 4); return m; }
        /// De quoi poser une image dans le monde du jeu, avec ce qu'il a.
        public static Material Affiche(Texture t) {
            Pret(); foreach (var n in new[] { "HDRP/Unlit", "Universal Render Pipeline/Unlit", "Unlit/Texture" }) {
                if (n[0] == 'H' && !Rendu("HDRender") || n[0] == 'U' && n[2] == 'i' && !Rendu("Universal") || n == "Unlit/Texture" && GraphicsSettings.currentRenderPipeline != null) continue; var s = Shader.Find(n); if (s == null || !s.isSupported) continue;
                var m = Neuf(s); foreach (var k in new[] { "_UnlitColorMap", "_BaseColorMap", "_BaseMap", "_MainTex" }) if (m.HasProperty(k)) m.SetTexture(k, t); foreach (var k in new[] { "_Cull", "_CullMode" }) if (m.HasProperty(k)) m.SetInt(k, 0); return m; }
            return Neuf(_peint, t);
        }
        static bool Rendu(string mot) { var r = GraphicsSettings.currentRenderPipeline; return r != null && r.GetType().Name.Contains(mot); }

        public void Ouvrir(string entree) { _gamma = QualitySettings.activeColorSpace == ColorSpace.Gamma; _cb = new CommandBuffer { name = "nexus" }; _bloc = new MaterialPropertyBlock(); V = Nx.nx_visite_ouvrir(Coeur.Monde, Nx.T(entree)); if (V == IntPtr.Zero) { Rompu = true; Souci = "adresse"; } else if (!Pret()) { Rompu = true; Souci = "ce jeu n'a pas les shaders de base d'Unity"; } }
        public void Fermer() { if (V != IntPtr.Zero) { Nx.nx_visite_fermer(V); V = IntPtr.Zero; } Vider(); if (_cb != null) { _cb.Release(); _cb = null; } La = false; }

        static void Jeter(UnityEngine.Object o) { if (o != null) UnityEngine.Object.Destroy(o); }
        void Vider() {
            foreach (var l in _fixes) Jeter(l.g); foreach (var l in _mobiles.Values) Jeter(l.g); foreach (var l in _blocs.Values) Jeter(l.g); foreach (var m in _mats.Values) { Jeter(m.m); Jeter(m.glisse); } foreach (var t in _images.Values) Jeter(t); foreach (var s in _sons.Values) Jeter(s); foreach (var g in _figures.Values) Jeter(g); foreach (var m in _figMats.Values) Jeter(m); Jeter(_ciel); Jeter(_pano); Jeter(_panoMat); _pano = null;
            _fixes.Clear(); _mobiles.Clear(); _blocs.Clear(); _blocsAFaire.Clear(); _mats.Clear(); _images.Clear(); _suites.Clear(); _sons.Clear(); _figures.Clear(); _figMats.Clear(); _formes.Clear(); _aFaire.Clear(); _h = new float[0]; _havant = new float[0];
        }

        /// À chaque image du jeu.
        public void Tour() {
            if (V == IntPtr.Zero || Rompu) return; int e = Nx.nx_visite_tour(V); if (e == 2) { Rompu = true; La = false; Souci = Nx.S(Nx.nx_visite_souci(V)); return; } if (e != 1) return;
            int l = (int)Nx.nx_visite_lieu(V); if (l != _lieu) { _lieu = l; Neuf(); }
            var t = Stopwatch.StartNew(); while (_aFaire.Count > 0 && t.ElapsedMilliseconds < (La ? 4 : 12)) Souder(_aFaire.Dequeue()); if (!La && _aFaire.Count == 0) La = true;
            Horloges(); Blocs(); foreach (var m in _mats.Values) if (m.suite) { var x = Texture((int)Nx.nx_image_en_ce_moment(V, (uint)m.image)); if (x != null) { m.m.mainTexture = x; m.glisse.mainTexture = x; } }
        }

        void Neuf() {
            Vider(); La = false; NxInfos i; Nx.nx_visite_infos(V, &i); _i = i; Jeu = i.jeu != 0; Nom = Nx.S(Nx.nx_visite_nom(V)); Porte = Repere.V(i.porte); Angle = (float)i.yaw;   // l'avant de la porte est du côté d'où l'on entre
            uint n; var q = Nx.nx_lumieres(V, &n); _lampes = new NxLumiere[n]; for (int k = 0; k < n; k++) _lampes[k] = q[k];
            var mb = Nx.nx_morceaux_matieres(V, &n); _matsBlocs = new Mat[n]; for (int k = 0; k < n; k++) _matsBlocs[k] = Matiere(mb[k]);
            Lire(); Cieux(); var cases = new Dictionary<long, List<NxMobile>>(); var f = Nx.nx_fixes(V, &n);
            for (int k = 0; k < n; k++) { long c = (long)Mathf.Floor(f[k].m[3] / 32f) * 73856093L ^ (long)Mathf.Floor(f[k].m[11] / 32f) * 19349663L; List<NxMobile> g; if (!cases.TryGetValue(c, out g)) cases[c] = g = new List<NxMobile>(); g.Add(f[k]); if (g.Count >= 1500) { _aFaire.Enqueue(g); cases.Remove(c); } }
            foreach (var g in cases.Values) _aFaire.Enqueue(g);
        }

        // --- lire ---
        /// `plein` : une matière opaque ne regarde pas la transparence de son image ; beaucoup de jeux y rangent autre chose.
        Texture2D Texture(int i, bool plein = false) {
            if (i < 0) return null; Texture2D t; int ou = plein ? -2 - i : i; if (_images.TryGetValue(ou, out t)) return t; NxImage m; if (Nx.nx_image(V, (uint)i, &m) == 0 || m.rgba == null) return null;
            // l'image du cœur commence par sa ligne du haut, et son v aussi : chargée telle quelle, tout tombe juste
            t = new Texture2D((int)m.l, (int)m.h, TextureFormat.RGBA32, true, false) { hideFlags = HideFlags.HideAndDontSave, filterMode = m.net != 0 ? FilterMode.Point : FilterMode.Trilinear, wrapMode = m.bord != 0 ? TextureWrapMode.Clamp : TextureWrapMode.Repeat, anisoLevel = m.net != 0 ? 1 : 4 };
            var o = new byte[m.l * m.h * 4]; System.Runtime.InteropServices.Marshal.Copy((IntPtr)m.rgba, o, 0, o.Length); var c = new Color32[m.l * m.h]; for (int k = 0; k < c.Length; k++) c[k] = new Color32(o[k * 4], o[k * 4 + 1], o[k * 4 + 2], plein ? (byte)255 : o[k * 4 + 3]); t.SetPixels32(c); t.Apply(true, true); _images[ou] = t; _suites[i] = m.n_suite > 0; return t;
        }
        Mat Matiere(NxMatiere x) {
            var k = string.Join("|", new[] { x.couleur[0], x.couleur[1], x.couleur[2], x.couleur[3], x.lueur[0], x.lueur[1], x.lueur[2], x.seuil, x.v_par_m, x.image, x.fondu, x.nu, x.ciel }); Mat m; if (_mats.TryGetValue(k, out m)) return m;
            m = new Mat { c = new Color(x.couleur[0], x.couleur[1], x.couleur[2], x.couleur[3]), lueur = new Vector3(x.lueur[0], x.lueur[1], x.lueur[2]), nu = x.nu != 0, vpm = x.v_par_m, image = x.image }; var t = Texture(x.image, x.fondu == 0 && x.seuil <= 0 && x.ciel == 0);
            m.g = x.ciel != 0 ? Genre.Ciel : x.fondu != 0 ? Genre.Fondu : t == null ? Genre.Uni : x.seuil > 0 ? Genre.Troue : Genre.Image; if (t != null) { m.suite = _suites[x.image]; m.m = Neuf(_peint, t); m.glisse = Neuf(_peintGlisse, t); } _mats[k] = m; return m;
        }
        Piece Lire(NxMaille m, Func<uint, Mat> mat) {
            var r = new Piece(); if (m.n == 0 || m.ni == 0) return r; int n = (int)m.n; r.p = new Vector3[n]; r.n = new Vector3[n]; r.uv = new Vector2[n]; r.c = new Color[n]; bool h = false;
            for (int i = 0; i < n; i++) { var s = m.sommets + i; r.p[i] = Repere.V(s->p); r.n[i] = Repere.V(s->n); r.uv[i] = new Vector2(s->uv[0], s->uv[1]); r.c[i] = new Color(s->c[0], s->c[1], s->c[2], s->c[3]); h |= s->cases[0] != 0 || s->cases[1] != 0 || s->cases[2] != 0 || s->cases[3] != 0; }
            if (h) { r.h = new Vector4[n]; for (int i = 0; i < n; i++) { var s = m.sommets + i; r.h[i] = new Vector4(s->cases[0], s->cases[1], s->cases[2], s->cases[3]); } }
            for (int k = 0; k < m.np; k++) { var q = m.parts[k]; if (q.n == 0) continue; var ix = new int[q.n / 3 * 3]; for (int i = 0; i < ix.Length; i += 3) { ix[i] = (int)m.indices[q.debut + i]; ix[i + 1] = (int)m.indices[q.debut + i + 2]; ix[i + 2] = (int)m.indices[q.debut + i + 1]; } r.ix.Add(ix); r.m.Add(mat(q.matiere)); }
            r.b = new Bounds(r.p[0], Vector3.zero); foreach (var p in r.p) r.b.Encapsulate(p); return r;
        }
        Piece Forme(uint f, uint morceau) {
            Piece[] l; if (!_formes.TryGetValue(f, out l)) {
                NxForme d; if (Nx.nx_forme(V, f, &d) == 0) return null; var ms = new Mat[d.n_matieres]; for (int i = 0; i < ms.Length; i++) ms[i] = Matiere(d.matieres[i]); l = new Piece[d.morceaux];
                for (uint k = 0; k < l.Length; k++) { NxMaille m; Nx.nx_maille(V, f, k, 0, &m); l[k] = Lire(m, x => ms[x]); } _formes[f] = l; }
            return morceau < l.Length ? l[morceau] : null;
        }

        // --- la lumière, peinte sur les points ---
        static float P(float x) { return Mathf.Pow(Mathf.Max(x, 0f), 2.2f); }
        static float R(float x) { return Mathf.Pow(Mathf.Max(x, 0f), 1f / 2.2f); }
        /// Une quantité de lumière, ou une couleur à montrer telle quelle → le nombre qu'attend un shader sans lumière, dans l'espace du jeu.
        Color Sortie(float r, float g, float b, float a, bool peint) { if (peint && !_gamma) { r = P(r); g = P(g); b = P(b); } else if (!peint && _gamma) { r = R(r); g = R(g); b = R(b); } return new Color(Mathf.Clamp01(r), Mathf.Clamp01(g), Mathf.Clamp01(b), a); }
        Vector3 Jour(Vector3 p, Vector3 n) {
            var i = _i; float h = Mathf.Max(n.y, 0), b = Mathf.Max(-n.y, 0), c = 1 - h - b; var l = new Vector3(i.haut[0], i.haut[1], i.haut[2]) * h + new Vector3(i.bas[0], i.bas[1], i.bas[2]) * b + new Vector3(i.horizon[0], i.horizon[1], i.horizon[2]) * c;
            for (int k = 0; k < _lampes.Length; k++) {
                fixed (NxLumiere* q = &_lampes[k]) {
                    var v = Repere.V(q->p); float f; if (q->soleil != 0) f = q->force / Mathf.PI * 1.3f * Mathf.Max(0, -Vector3.Dot(n, v.normalized)); else { var d = v - p; float x = d.sqrMagnitude; if (x > q->portee * q->portee) continue; x = Mathf.Sqrt(x); float w = 1 - x / q->portee; f = q->force / Mathf.PI * 2f * w * w * Mathf.Max(0.15f, Vector3.Dot(n, d / Mathf.Max(x, 0.01f))) / Mathf.Max(1f, x * 0.5f); }
                    l += new Vector3(q->couleur[0], q->couleur[1], q->couleur[2]) * f; } }
            return new Vector3(1 - Mathf.Exp(-1.4f * l.x), 1 - Mathf.Exp(-1.4f * l.y), 1 - Mathf.Exp(-1.4f * l.z));   // un œil qui s'habitue, comme les autres moteurs
        }
        Color Teinter(Mat m, Color c, Vector3 p, Vector3 n, float lum) {
            c *= m.c; if (!m.nu) { var j = Jour(p, n); return Sortie(c.r * j.x + m.lueur.x, c.g * j.y + m.lueur.y, c.b * j.z + m.lueur.z, c.a, false); }
            // un vieux jeu : sa lumière est déjà dans ses nombres ; sa pénombre dépend de la distance, prise ici à six mètres
            var i = _i; float e = Mathf.Min(lum, 1f); if (i.penombre[0] > 0) e = Mathf.Clamp(1 - i.penombre[0] * (1 - e) + i.penombre[1] / (1 + i.penombre[2] * 6f), 0.04f, 1f); return Sortie(c.r * e, c.g * e, c.b * e, c.a, true);
        }

        // --- souder ce qui ne bouge pas : un dessin par coin de monde et par matière ---
        sealed class Tas { public List<Vector3> p = new List<Vector3>(); public List<Vector2> uv = new List<Vector2>(); public List<Color> c = new List<Color>(); public Dictionary<Mat, List<int>> ix = new Dictionary<Mat, List<int>>(); public List<Anime> a = new List<Anime>(); }
        void Ajouter(Tas t, Piece f, Matrix4x4 m, Color teinte, Vector2 glisse) {
            if (f == null || f.p == null) return; int de = t.p.Count; var mat = new Mat[f.p.Length]; for (int k = 0; k < f.ix.Count; k++) { List<int> l; if (!t.ix.TryGetValue(f.m[k], out l)) t.ix[f.m[k]] = l = new List<int>(); foreach (var i in f.ix[k]) { l.Add(i + de); mat[i] = f.m[k]; } }
            var haut = m.MultiplyVector(Vector3.up); for (int i = 0; i < f.p.Length; i++) {
                var p = m.MultiplyPoint3x4(f.p[i]); var n = m.MultiplyVector(f.n[i]).normalized; var c = f.c[i] * teinte; var uv = f.uv[i] + glisse; t.p.Add(p); t.uv.Add(uv); t.c.Add(mat[i] == null ? Color.clear : Teinter(mat[i], c, p, n, 1f));
                if (f.h != null && f.h[i] != Vector4.zero && mat[i] != null) t.a.Add(new Anime { i = de + i, h = f.h[i], p = p, haut = haut, n = n, uv = uv, c = c, m = mat[i] }); }
        }
        Lot Sceller(Tas t) {
            if (t.p.Count == 0) return null; var l = new Lot { g = new Mesh { indexFormat = IndexFormat.UInt32, hideFlags = HideFlags.HideAndDontSave } }; l.g.SetVertices(t.p); l.g.SetUVs(0, t.uv); l.g.SetColors(t.c); l.g.subMeshCount = t.ix.Count; int k = 0; foreach (var x in t.ix) { l.g.SetTriangles(x.Value, k++, false); l.m.Add(x.Key); }
            l.g.RecalculateBounds(); l.b = l.g.bounds; Points += t.p.Count; if (t.a.Count > 0) { l.a = t.a; l.p = t.p.ToArray(); l.uv = t.uv.ToArray(); l.c = t.c.ToArray(); l.h = new HashSet<int>(); foreach (var a in t.a) for (int i = 0; i < 4; i++) if (a.h[i] > 0.5f) l.h.Add((int)(a.h[i] + 0.5f)); l.b.Expand(new Vector3(0, 80, 0)); l.g.MarkDynamic(); Animer(l); } return l;
        }
        void Souder(List<NxMobile> g) { var t = new Tas(); foreach (var x in g) { var y = x; Ajouter(t, Forme(y.forme, y.morceau), Repere.M(y.m), new Color(y.teinte[0], y.teinte[1], y.teinte[2], 1), new Vector2(y.glisse[0], y.glisse[1])); if (t.p.Count > 400000) { var r = Sceller(t); if (r != null) _fixes.Add(r); t = new Tas(); } } var l = Sceller(t); if (l != null) _fixes.Add(l); }

        /// Les horloges par point : une porte qui monte, une image qui glisse, une lampe qui tremble. Seuls les coins dont une horloge a changé sont refaits.
        void Lire() { uint n; var h = Nx.nx_horloges(V, &n); if (_h.Length != n) _h = new float[n]; for (int i = 0; i < n; i++) _h[i] = h[i]; }
        float H(float a) { int i = (int)(a + 0.5f); return i > 0 && i < _h.Length ? _h[i] : 0f; }
        void Horloges() { var x = _havant; _havant = _h; _h = x; Lire(); if (_havant.Length != _h.Length) { foreach (var l in _fixes) if (l.a != null) Animer(l); return; } foreach (var l in _fixes) if (l.a != null) foreach (var k in l.h) if (k < _h.Length && _h[k] != _havant[k]) { Animer(l); break; } }
        void Animer(Lot l) {
            foreach (var a in l.a) { float monte = H(a.h.x); l.p[a.i] = a.h.w > 0.5f && H(a.h.w) < 0.5f ? new Vector3(a.p.x, -1e5f, a.p.z) : a.p + a.haut * monte; l.uv[a.i] = a.uv + new Vector2(0, (H(a.h.y) - monte) * a.m.vpm); if (a.h.z > 0.5f) l.c[a.i] = Teinter(a.m, a.c, a.p, a.n, H(a.h.z)); }
            l.g.vertices = l.p; l.g.uv = l.uv; l.g.colors = l.c; l.g.bounds = l.b;
        }

        void Blocs() {
            if (_matsBlocs.Length == 0) return; uint n; var q = Nx.nx_morceaux(V, &n); for (int i = 0; i < n; i++) _blocsAFaire.Enqueue(q[i]); var t = Stopwatch.StartNew();
            while (_blocsAFaire.Count > 0 && t.ElapsedMilliseconds < 5) {
                uint id = _blocsAFaire.Dequeue(); Lot l; if (_blocs.TryGetValue(id, out l)) { Jeter(l.g); _blocs.Remove(id); } NxMaille m; double* o = stackalloc double[3]; if (Nx.nx_morceau(V, id, &m, o) == 0) continue;
                var tas = new Tas(); Ajouter(tas, Lire(m, x => _matsBlocs[x]), Matrix4x4.Translate(Repere.V(o)), Color.white, Vector2.zero); l = Sceller(tas); if (l != null) _blocs[id] = l; }
        }

        void Cieux() {
            const int A = 48, B = 32; var i = _i; bool pano = i.ciel_image >= 0; Func<float, float, float, float, Color> s = (r, g, b, a) => { var c = Sortie(r, g, b, a, pano); c.a = a; return c; };
            var p = new List<Vector3>(); var c0 = new List<Color>(); var c1 = new List<Color>(); var uv = new List<Vector2>(); var ix = new List<int>();
            for (int y = 0; y <= B; y++) for (int x = 0; x <= A; x++) {
                float h = (y / (float)B - 0.5f) * Mathf.PI, a = (x / (float)A - 0.5f) * 2 * Mathf.PI; var d = new Vector3(Mathf.Sin(a) * Mathf.Cos(h), Mathf.Sin(h), Mathf.Cos(a) * Mathf.Cos(h)); p.Add(d * 100f); var t = d.y > 0 ? Mathf.Sqrt(d.y) : Mathf.Clamp01(-d.y * 6);
                float* z = d.y > 0 ? i.haut : i.bas; c0.Add(pano ? s(z[0], z[1], z[2], 1) : s(Mathf.Lerp(i.horizon[0], z[0], t), Mathf.Lerp(i.horizon[1], z[1], t), Mathf.Lerp(i.horizon[2], z[2], t), 1));
                float v = pano ? i.ciel_milieu - h / i.ciel_hauteur : 0; uv.Add(new Vector2(a / (2 * Mathf.PI) * i.ciel_tours, Mathf.Clamp(v, 0.004f, 0.996f))); c1.Add(new Color(1, 1, 1, (1 - Mathf.SmoothStep(0, 1, (0.12f - v) / 0.37f)) * (1 - Mathf.SmoothStep(0, 1, (v - 0.98f) / 0.22f))));
                if (x < A && y < B) { int k = y * (A + 1) + x; ix.AddRange(new[] { k, k + A + 1, k + 1, k + 1, k + A + 1, k + A + 2 }); } }
            Func<List<Color>, Mesh> f = c => { var g = new Mesh { hideFlags = HideFlags.HideAndDontSave }; g.SetVertices(p); g.SetUVs(0, uv); g.SetColors(c); g.SetTriangles(ix, 0); return g; }; _ciel = f(c0); if (pano) { var t = Texture(i.ciel_image); if (t != null) { _pano = f(c1); _panoMat = Neuf(_peint, t); } }
        }

        // --- dessiner ---
        readonly Plane[] _plans = new Plane[6]; readonly List<KeyValuePair<float, Action>> _apres = new List<KeyValuePair<float, Action>>(); readonly Dictionary<int, Material> _figMats = new Dictionary<int, Material>();
        void Lots(Lot l, Matrix4x4 m, bool bloc, bool glisse, Vector3 oeil) {
            for (int k = 0; k < l.m.Count; k++) {
                var x = l.m[k]; var b = bloc ? _bloc : null; int kk = k; Dessins++;
                switch (x.g) {
                    case Genre.Uni: _cb.DrawMesh(l.g, m, _uni, k, 0, b); break;
                    case Genre.Ciel: _cb.DrawMesh(l.g, m, _fond, k, 0); break;
                    case Genre.Image: _cb.DrawMesh(l.g, m, _fond, k, 0); _cb.DrawMesh(l.g, m, glisse ? x.glisse : x.m, k, 0, b); break;
                    default: { var c = bloc ? _bloc.GetColor(IdCouleur) : Color.white; var st = bloc ? _bloc.GetVector(IdImage) : new Vector4(1, 1, 0, 0); var mm = x.m == null ? _voile : glisse ? x.glisse : x.m; _apres.Add(new KeyValuePair<float, Action>((m.MultiplyPoint3x4(l.g.bounds.center) - oeil).sqrMagnitude, () => { if (bloc) { _bloc.SetColor(IdCouleur, c); _bloc.SetVector(IdImage, st); } _cb.DrawMesh(l.g, m, mm, kk, 0, bloc ? _bloc : null); })); break; }
                } }
        }
        static readonly int IdCouleur = Shader.PropertyToID("_Color"), IdImage = Shader.PropertyToID("_MainTex_ST");

        /// `vue`, `proj` : comme Camera.worldToCameraMatrix et projectionMatrix. `quoi` : à dessiner en plus parmi le décor (la porte de retour).
        public void Dessiner(RenderTexture cible, Matrix4x4 vue, Matrix4x4 proj, Vector3 oeil, Action<CommandBuffer> quoi) {
            if (!La || _cb == null) return; Dessins = 0; _cb.Clear(); _apres.Clear(); _cb.SetRenderTarget(cible); _cb.ClearRenderTarget(true, true, Color.black); _cb.SetViewProjectionMatrices(vue, proj); GeometryUtility.CalculateFrustumPlanes(proj * vue, _plans);
            var la = Matrix4x4.Translate(oeil); if (_ciel != null) _cb.DrawMesh(_ciel, la, _libre, 0, 0); if (_pano != null) _cb.DrawMesh(_pano, la, _panoMat, 0, 0);
            foreach (var l in _fixes) if (GeometryUtility.TestPlanesAABB(_plans, l.b)) Lots(l, Matrix4x4.identity, false, false, oeil);
            foreach (var l in _blocs.Values) if (GeometryUtility.TestPlanesAABB(_plans, l.b)) Lots(l, Matrix4x4.identity, false, false, oeil);
            uint n; var q = Nx.nx_mobiles(V, &n); int budget = 40;
            for (int i = 0; i < n; i++) {
                var x = q + i; var m = Repere.M(x->m); int tour = Mathf.RoundToInt(Mathf.Atan2(m.m02, m.m22) / (Mathf.PI / 4)) & 7; long k = ((long)x->forme << 12) | (x->morceau << 3) | (uint)tour; Lot l;
                if (!_mobiles.TryGetValue(k, out l)) { if (budget-- <= 0) continue; var f = Forme(x->forme, x->morceau); if (f == null) continue; var t = new Tas(); var r = Matrix4x4.Rotate(Quaternion.Euler(0, tour * 45, 0)); if (f.p != null) { var garde = f.n; f.n = Array.ConvertAll(garde, v => r.MultiplyVector(v)); Ajouter(t, f, Matrix4x4.identity, Color.white, Vector2.zero); f.n = garde; } l = Sceller(t); _mobiles[k] = l; }
                if (l == null) continue; var c = m.MultiplyPoint3x4(l.b.center); float e = Mathf.Max(m.GetColumn(0).magnitude, Mathf.Max(m.GetColumn(1).magnitude, m.GetColumn(2).magnitude)); if (!GeometryUtility.TestPlanesAABB(_plans, new Bounds(c, Vector3.one * (l.b.size.magnitude * e)))) continue;
                bool gl = x->glisse[0] != 0 || x->glisse[1] != 0; _bloc.Clear(); _bloc.SetColor(IdCouleur, new Color(x->teinte[0], x->teinte[1], x->teinte[2], 1)); _bloc.SetVector(IdImage, new Vector4(1, 1, x->glisse[0], x->glisse[1])); Lots(l, m, true, gl, oeil); }
            if (quoi != null) quoi(_cb);
            Figures(oeil); _apres.Sort((a, b) => b.Key.CompareTo(a.Key)); foreach (var a in _apres) a.Value();
            var avant = RenderTexture.active; Graphics.ExecuteCommandBuffer(_cb); RenderTexture.active = avant;
        }

        /// Les figures plates d'un vieux jeu, tournées vers l'œil.
        void Figures(Vector3 oeil) {
            double* o = stackalloc double[3]; Repere.V(oeil, o); uint n; var q = Nx.nx_dresses(V, o, &n); if (n == 0) return; var lots = new Dictionary<int, List<NxDresse>>(); for (int i = 0; i < n; i++) { List<NxDresse> l; if (!lots.TryGetValue((int)q[i].image, out l)) lots[(int)q[i].image] = l = new List<NxDresse>(); l.Add(q[i]); }
            foreach (var g in lots) {
                var t = Texture(g.Key); if (t == null) continue; Material mat; if (!_figMats.TryGetValue(g.Key, out mat)) _figMats[g.Key] = mat = Neuf(_peint, t); var p = new List<Vector3>(); var uv = new List<Vector2>(); var c = new List<Color>(); var ix = new List<int>(); var centre = Vector3.zero;
                foreach (var y in g.Value) { var d = y; var ou = Repere.V(d.ou); centre = ou; var v = ou - oeil; v.y = 0; var dr = Vector3.Cross(Vector3.up, v.normalized); int k = p.Count; for (int j = 0; j < 4; j++) { p.Add(ou + dr * d.cadre[(j & 1) == 0 ? 0 : 2] + Vector3.up * d.cadre[j < 2 ? 1 : 3]); uv.Add(new Vector2(d.uv[(j & 1) == 0 ? 0 : 2], d.uv[j < 2 ? 3 : 1])); float l = (d.drapeaux & 2) != 0 ? d.lum * 0.15f : d.lum; c.Add(Sortie(l, l, l, (d.drapeaux & 2) != 0 ? 0.4f : 1f, true)); } ix.AddRange(new[] { k, k + 2, k + 1, k + 1, k + 2, k + 3 }); }
                Mesh h; if (!_figures.TryGetValue(g.Key, out h)) { _figures[g.Key] = h = new Mesh { hideFlags = HideFlags.HideAndDontSave }; h.MarkDynamic(); } h.Clear(); h.SetVertices(p); h.SetUVs(0, uv); h.SetColors(c); h.SetTriangles(ix, 0); _apres.Add(new KeyValuePair<float, Action>((centre - oeil).sqrMagnitude, () => _cb.DrawMesh(h, Matrix4x4.identity, mat, 0, 0))); }
        }

        /// Ce que l'univers pose sur l'écran. À prendre dans OnGUI.
        public void Calques() {
            if (V == IntPtr.Zero || !La) return; uint n; var q = Nx.nx_calques(V, &n); float H = Screen.height, m = Screen.width / 2f; var avant = GUI.color;
            for (int i = 0; i < n; i++) { var c = q + i; var r = new Rect(m + c->cadre[0] * H, c->cadre[1] * H, (c->cadre[2] - c->cadre[0]) * H, (c->cadre[3] - c->cadre[1]) * H); GUI.color = new Color(c->couleur[0], c->couleur[1], c->couleur[2], c->couleur[3]); var t = Texture(c->image); if (t == null) GUI.DrawTexture(r, Texture2D.whiteTexture); else GUI.DrawTextureWithTexCoords(r, t, new Rect(c->uv[0], c->uv[3], c->uv[2] - c->uv[0], c->uv[1] - c->uv[3])); } GUI.color = avant;
        }

        /// Les bruits, posés autour de l'oreille du jeu comme ils le sont autour de la nôtre là-bas.
        public void Bruits(Vector3 oeil, Quaternion regard, Transform oreille) {
            uint n; var q = Nx.nx_bruits(V, &n); for (int i = 0; i < n; i++) {
                var b = q[i]; AudioClip c; if (!_sons.TryGetValue((int)b.son, out c)) { NxSon s; if (Nx.nx_son(V, b.son, &s) == 0 || s.n == 0) continue; var f = new float[s.n]; for (int k = 0; k < f.Length; k++) f[k] = s.ondes[k] / 32768f; c = AudioClip.Create("nexus", f.Length, 1, (int)s.hz, false); c.SetData(f, 0); _sons[(int)b.son] = c; }
                var o = new GameObject("nexus son") { hideFlags = HideFlags.HideAndDontSave }; var a = o.AddComponent<AudioSource>(); a.clip = c; a.volume = Mathf.Clamp01(b.volume); if (b.dans_la_tete != 0) a.spatialBlend = 0; else { a.spatialBlend = 1; a.rolloffMode = AudioRolloffMode.Linear; a.minDistance = 1; a.maxDistance = Mathf.Max(b.portee, 2); a.dopplerLevel = 0; var d = Quaternion.Inverse(regard) * (Repere.V(b.p) - oeil); o.transform.position = oreille != null ? oreille.position + oreille.rotation * d : d; if (oreille != null) o.transform.SetParent(oreille, true); } a.Play(); UnityEngine.Object.Destroy(o, c.length + 0.2f); }
        }
        public string Mesures() { double* r = stackalloc double[3]; Nx.nx_mesures(V, r); return string.Format("aller-retour {0:0} ms, {1} corrections (pire {2:0.000} m), {3} dessins, {4} points", r[0], r[1], r[2], Dessins, Points); }
    }
}
