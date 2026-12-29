// Notre partie, telle qu'elle est en ce moment, donnée au cœur : le décor une fois, puis à chaque relevé la place de ce qui bouge. On lit la scène, on ne lui demande rien.
// Deux façons : les vrais modèles (son propre projet, ou un jeu qui le permet), ou seulement des formes à nous — des boîtes et un sol relevé —, sans une maille, une image ni un son du jeu.
using System;
using System.Collections;
using System.Collections.Generic;
using System.Diagnostics;
using System.Reflection;
using System.Runtime.InteropServices;
using UnityEngine;
using UnityEngine.Rendering;

namespace Iris.Nexus {
    public sealed unsafe class Partage {
        readonly IntPtr _v; readonly NexusPorte _porte; readonly bool _vrais; readonly Vector3 _ici; readonly Dictionary<string, int> _laisse = new Dictionary<string, int>();
        public Partage(IntPtr v, NexusPorte p) { _v = v; _porte = p; _vrais = p.vraisModeles; _ici = p.transform.position; }
        void Laisse(string quoi) { int n; _laisse.TryGetValue(quoi, out n); _laisse[quoi] = n + 1; }
        public string Laisse() { if (_laisse.Count == 0) return ""; var l = new List<string>(); foreach (var x in _laisse) l.Add(x.Value + " " + x.Key); return " ; laissé : " + string.Join(", ", l.ToArray()); }

        // --- lire une maille, même quand le jeu ne la garde que sur la carte graphique ---
        sealed class Maille { public Vector3[] p, n; public Vector2[] uv; public Color[] c; public int[][] ix; public BoneWeight[] w; }
        readonly Dictionary<Mesh, Maille> _mailles = new Dictionary<Mesh, Maille>();
        Maille Lire(Mesh m) {
            Maille r; if (_mailles.TryGetValue(m, out r)) return r; try { r = m.isReadable ? Simple(m) : Carte(m); } catch (Exception e) { UnityEngine.Debug.LogWarning("nexus : maille « " + m.name + " » illisible : " + e.Message); r = null; } if (r == null) Laisse("mailles illisibles"); else if (r.n == null || r.n.Length != r.p.Length) r.n = Normales(r); return _mailles[m] = r;
        }
        static Maille Simple(Mesh m) { var r = new Maille { p = m.vertices, n = m.normals, uv = m.uv, c = m.colors, ix = new int[m.subMeshCount][], w = m.boneWeights }; for (int i = 0; i < r.ix.Length; i++) r.ix[i] = m.GetTopology(i) == MeshTopology.Triangles ? m.GetTriangles(i) : new int[0]; if (r.uv.Length == 0) r.uv = null; if (r.c.Length == 0) r.c = null; if (r.w.Length == 0) r.w = null; return r; }
        static Vector3[] Normales(Maille m) { var n = new Vector3[m.p.Length]; foreach (var ix in m.ix) for (int i = 0; i + 2 < ix.Length; i += 3) { var x = Vector3.Cross(m.p[ix[i + 1]] - m.p[ix[i]], m.p[ix[i + 2]] - m.p[ix[i]]); n[ix[i]] += x; n[ix[i + 1]] += x; n[ix[i + 2]] += x; } for (int i = 0; i < n.Length; i++) n[i] = n[i].sqrMagnitude > 0 ? n[i].normalized : Vector3.up; return n; }
        static byte[] Octets(object tampon) { var t = tampon.GetType(); int n = (int)t.GetProperty("count").GetValue(tampon, null) * (int)t.GetProperty("stride").GetValue(tampon, null); var b = new byte[n]; t.GetMethod("GetData", new[] { typeof(Array) }).Invoke(tampon, new object[] { b }); ((IDisposable)tampon).Dispose(); return b; }
        /// GetVertexBuffer n'existe que depuis Unity 2021.2 : demandé par son nom, pour que le même fichier serve partout.
        static Maille Carte(Mesh m) {
            var gv = typeof(Mesh).GetMethod("GetVertexBuffer", new[] { typeof(int) }); var gi = typeof(Mesh).GetMethod("GetIndexBuffer", Type.EmptyTypes); if (gv == null || gi == null) return null;
            var r = new Maille { ix = new int[m.subMeshCount][] }; int n = m.vertexCount; var flux = new byte[4][]; var ou = new int[4]; var at = m.GetVertexAttributes(); var pos = new int[at.Length]; for (int i = 0; i < at.Length; i++) { pos[i] = ou[at[i].stream]; ou[at[i].stream] += Taille(at[i].format) * at[i].dimension; }
            Func<int, int, int, float> f = (i, k, d) => { var a = at[i]; if (flux[a.stream] == null) flux[a.stream] = Octets(gv.Invoke(m, new object[] { a.stream })); int q = flux[a.stream].Length / n * k + pos[i] + d * Taille(a.format); return Nombre(flux[a.stream], q, a.format); };
            for (int i = 0; i < at.Length; i++) { int d = at[i].dimension; int j = i; switch (at[i].attribute) {
                case VertexAttribute.Position: r.p = new Vector3[n]; for (int k = 0; k < n; k++) r.p[k] = new Vector3(f(j, k, 0), f(j, k, 1), f(j, k, 2)); break;
                case VertexAttribute.Normal: if (d < 3) break; r.n = new Vector3[n]; for (int k = 0; k < n; k++) r.n[k] = new Vector3(f(j, k, 0), f(j, k, 1), f(j, k, 2)).normalized; break;
                case VertexAttribute.TexCoord0: r.uv = new Vector2[n]; for (int k = 0; k < n; k++) r.uv[k] = new Vector2(f(j, k, 0), f(j, k, 1)); break;
                case VertexAttribute.Color: if (d < 3) break; r.c = new Color[n]; for (int k = 0; k < n; k++) r.c[k] = new Color(f(j, k, 0), f(j, k, 1), f(j, k, 2), d > 3 ? f(j, k, 3) : 1); break; } }
            var b = Octets(gi.Invoke(m, null)); bool court = m.indexFormat == IndexFormat.UInt16; for (int s = 0; s < r.ix.Length; s++) { if (m.GetTopology(s) != MeshTopology.Triangles) { r.ix[s] = new int[0]; continue; } int de = (int)m.GetIndexStart(s), c = (int)m.GetIndexCount(s), bv = (int)m.GetBaseVertex(s); var x = r.ix[s] = new int[c]; for (int k = 0; k < c; k++) x[k] = bv + (court ? BitConverter.ToUInt16(b, (de + k) * 2) : BitConverter.ToInt32(b, (de + k) * 4)); }
            return r.p == null ? null : r;
        }
        static int Taille(VertexAttributeFormat f) { switch (f) { case VertexAttributeFormat.Float32: case VertexAttributeFormat.UInt32: case VertexAttributeFormat.SInt32: return 4; case VertexAttributeFormat.Float16: case VertexAttributeFormat.UNorm16: case VertexAttributeFormat.SNorm16: case VertexAttributeFormat.UInt16: case VertexAttributeFormat.SInt16: return 2; default: return 1; } }
        static float Nombre(byte[] b, int i, VertexAttributeFormat f) { switch (f) { case VertexAttributeFormat.Float32: return BitConverter.ToSingle(b, i); case VertexAttributeFormat.Float16: return Mathf.HalfToFloat(BitConverter.ToUInt16(b, i)); case VertexAttributeFormat.UNorm8: return b[i] / 255f; case VertexAttributeFormat.SNorm8: return Mathf.Max((sbyte)b[i] / 127f, -1); case VertexAttributeFormat.UNorm16: return BitConverter.ToUInt16(b, i) / 65535f; case VertexAttributeFormat.SNorm16: return Mathf.Max(BitConverter.ToInt16(b, i) / 32767f, -1); case VertexAttributeFormat.UInt8: return b[i]; case VertexAttributeFormat.UInt16: return BitConverter.ToUInt16(b, i); case VertexAttributeFormat.UInt32: case VertexAttributeFormat.SInt32: return BitConverter.ToInt32(b, i); default: return 0; } }

        // --- les matières ---
        readonly Dictionary<KeyValuePair<Texture, bool>, int> _images = new Dictionary<KeyValuePair<Texture, bool>, int>();
        static Color32[] Pixels(Texture t, int w, int h) { var r = RenderTexture.GetTemporary(w, h, 0, RenderTextureFormat.ARGB32, RenderTextureReadWrite.sRGB); var a = RenderTexture.active; Graphics.Blit(t, r); RenderTexture.active = r; var x = new Texture2D(w, h, TextureFormat.RGBA32, false); x.ReadPixels(new Rect(0, 0, w, h), 0, 0, false); RenderTexture.active = a; RenderTexture.ReleaseTemporary(r); var p = x.GetPixels32(); UnityEngine.Object.Destroy(x); return p; }
        int Image(Texture t, bool plein) {
            if (t == null || t.dimension != TextureDimension.Tex2D) return -1; int i; var cle = new KeyValuePair<Texture, bool>(t, plein); if (_images.TryGetValue(cle, out i)) return i; float k = Mathf.Min(1f, 512f / Mathf.Max(t.width, t.height)); int w = Mathf.Max(1, (int)(t.width * k)), h = Mathf.Max(1, (int)(t.height * k));
            var p = Pixels(t, w, h); if (plein) for (int j = 0; j < p.Length; j++) p[j].a = 255; fixed (Color32* q = p) i = Nx.nx_vivant_image(_v, (uint)w, (uint)h, (byte*)q); if (i < 0) Laisse("images de trop"); return _images[cle] = i;
        }
        sealed class Mat { public NxVMatiere m; public Vector4 st = new Vector4(1, 1, 0, 0); public bool points; public Color moyenne; }
        readonly Dictionary<Material, Mat> _mats = new Dictionary<Material, Mat>(); static readonly Mat Gris = new Mat { moyenne = new Color(0.5f, 0.5f, 0.5f), m = Blanc(new Color(0.5f, 0.5f, 0.5f, 1)) };
        static NxVMatiere Blanc(Color c) { var m = new NxVMatiere { rugueux = 0.8f, image = -1 }; m.couleur[0] = c.r; m.couleur[1] = c.g; m.couleur[2] = c.b; m.couleur[3] = c.a; return m; }
        static T Un<T>(Material m, Func<string, T> f, T d, params string[] noms) { foreach (var n in noms) if (m.HasProperty(n)) return f(n); return d; }
        Mat Matiere(Material m) {
            if (m == null) return Gris; Mat r; if (_mats.TryGetValue(m, out r)) return r; r = new Mat(); var s = m.shader != null ? m.shader.name : ""; bool connu = s == "Standard" || s.StartsWith("Standard ") || s.StartsWith("Universal Render Pipeline/") || s.StartsWith("HDRP/") || s.StartsWith("Legacy Shaders/") || s.StartsWith("Mobile/") || s.StartsWith("Autodesk"); string[] cn = { "_BaseColor", "_Color", "_MainColor", "_Tint", "_TintColor" }, tn = { "_BaseMap", "_MainTex", "_BaseColorMap", "_BaseTexture", "_Albedo", "_MainTexture" };
            var c = Un(m, m.GetColor, Color.white, cn); if (!connu && !Array.Exists(cn, m.HasProperty)) Teinte(m, ref c); var t = Un(m, m.GetTexture, null, tn); if (t == null) foreach (var n in m.GetTexturePropertyNames()) { var x = n.ToLowerInvariant(); if (Array.Exists(PasImages, y => x.Contains(y)) || x.StartsWith("unity_")) continue; if ((t = m.GetTexture(n)) != null) break; }
            foreach (var n in tn) if (m.HasProperty(n)) { var a = m.GetTextureScale(n); var b = m.GetTextureOffset(n); r.st = new Vector4(a.x, a.y, b.x, b.y); break; }
            bool fondu = m.renderQueue >= 3000, troue = !fondu && (m.IsKeywordEnabled("_ALPHATEST_ON") || m.renderQueue >= 2450); r.points = !connu; r.m = Blanc(new Color(c.linear.r, c.linear.g, c.linear.b, fondu ? Mathf.Clamp(c.a, 0.05f, 1) : 1)); r.m.fondu = (byte)(fondu ? 1 : 0); r.m.double_face = (byte)(Un(m, m.GetFloat, 2f, "_Cull", "_CullMode") == 0 ? 1 : 0); r.m.metal = connu ? Mathf.Clamp01(Un(m, m.GetFloat, 0f, "_Metallic")) : 0; r.m.rugueux = 1 - Mathf.Clamp01(Un(m, m.GetFloat, 0.3f, "_Smoothness", "_Glossiness")); r.m.seuil = troue ? Un(m, m.GetFloat, 0.5f, "_Cutoff", "_AlphaCutoff") : 0; r.m.nu = (byte)(s.Contains("Unlit") ? 1 : 0);
            if (m.IsKeywordEnabled("_EMISSION") || m.HasProperty("_EmissiveColor")) { var e = Un(m, m.GetColor, Color.black, "_EmissionColor", "_EmissiveColor").linear; r.m.lueur[0] = Mathf.Clamp(e.r, 0, 4); r.m.lueur[1] = Mathf.Clamp(e.g, 0, 4); r.m.lueur[2] = Mathf.Clamp(e.b, 0, 4); }
            var g = c.linear; if (t != null && !_vrais && t.dimension == TextureDimension.Tex2D) { var p = Pixels(t, 8, 8); float x = 0, y = 0, z = 0, w = 0.001f; foreach (var q in p) { float a = q.a / 255f + 0.001f; var l = ((Color)q).linear; x += l.r * a; y += l.g * a; z += l.b * a; w += a; } g = new Color(g.r * x / w, g.g * y / w, g.b * z / w); } r.moyenne = g; if (_vrais) r.m.image = Image(t, !fondu && !troue); if (!connu && s != "") Laisse2(s, m); return _mats[m] = r;
        }
        readonly HashSet<string> _shaders = new HashSet<string>(); void Laisse2(string s, Material m) { if (_vrais && _shaders.Add(s)) { Laisse("shaders (couleur et image seulement)"); if (m != null && Environment.GetEnvironmentVariable("NEXUS_MURS") != null) { var d = "nexus shader " + s; for (int i = 0; i < m.shader.GetPropertyCount(); i++) { var t = m.shader.GetPropertyType(i); var n = m.shader.GetPropertyName(i); if (t == ShaderPropertyType.Color) d += " " + n + "=" + m.GetColor(n); else if (t == ShaderPropertyType.Texture && m.GetTexture(n) != null) d += " " + n + ":" + m.GetTexture(n).name; } UnityEngine.Debug.Log(d); } } }
        /// Un shader à lui : sa première couleur qui a l'air d'en être une.
        static bool Teinte(Material m, ref Color c) {
            var s = m.shader; for (int i = 0; s != null && i < s.GetPropertyCount(); i++) { if (s.GetPropertyType(i) != ShaderPropertyType.Color || (s.GetPropertyFlags(i) & ShaderPropertyFlags.HideInInspector) != 0) continue; var n = s.GetPropertyName(i).ToLowerInvariant(); if (Array.Exists(Autres, x => n.Contains(x))) continue; c = m.GetColor(s.GetPropertyName(i)); return true; } return false;
        }
        static readonly string[] PasImages = { "norm", "bump", "mask", "metal", "occl", "noise", "splat", "control", "weight", "flow", "ramp", "lut", "height", "rough", "smooth", "distort", "dissolve", "emis", "spec" };
        static readonly string[] Autres = { "emis", "spec", "outline", "shadow", "rim", "fresnel", "light", "sss", "wind", "fog", "foam", "highlight" };

        // --- donner une forme ---
        sealed class Tas { public List<NxSommet> p = new List<NxSommet>(); public Dictionary<Mat, List<uint>> ix = new Dictionary<Mat, List<uint>>(); }
        static void Point(Tas t, Vector3 p, Vector3 n, Vector2 uv, Color c) { var s = new NxSommet(); Repere.V(p, s.p); Repere.V(n, s.n); s.uv[0] = uv.x; s.uv[1] = uv.y; s.c[0] = c.r; s.c[1] = c.g; s.c[2] = c.b; s.c[3] = 1; t.p.Add(s); }
        static List<uint> Liste(Tas t, Mat m) { List<uint> l; if (!t.ix.TryGetValue(m, out l)) t.ix[m] = l = new List<uint>(); return l; }
        /// Les faces d'une maille ; `premiere` : celles qu'un décor soudé par Unity garde pour cet objet.
        void Ajouter(Tas t, Maille m, Material[] mats, Matrix4x4 x, int premiere, Mat force = null) {
            bool miroir = x.determinant < 0; for (int s = 0; s < m.ix.Length; s++) { int k = s - premiere; if (k < 0 || premiere > 0 && k >= mats.Length) continue; var mat = force ?? Matiere(mats.Length == 0 ? null : mats[Mathf.Min(k, mats.Length - 1)]); var l = Liste(t, mat); var vus = new Dictionary<int, uint>(); var ix = m.ix[s];
                for (int i = 0; i + 2 < ix.Length; i += 3) for (int j = 0; j < 3; j++) { int a = ix[i + (miroir ? j : 2 - j)]; uint q; if (!vus.TryGetValue(a, out q)) { vus[a] = q = (uint)t.p.Count; var uv = m.uv != null ? m.uv[a] : Vector2.zero; Point(t, x.MultiplyPoint3x4(m.p[a]), x.MultiplyVector(m.n[a]).normalized, new Vector2(uv.x * mat.st.x + mat.st.z, uv.y * mat.st.y + mat.st.w), mat.points && m.c != null ? m.c[a] : Color.white); } l.Add(q); } }
        }
        // --- un grand sol dont le shader calcule la couleur ---
        const int Vue = 32, Rang = 8;
        /// Ses matières ne disent pas sa couleur, et il est assez grand pour qu'on ne voie que lui.
        bool Peignable(Renderer r) { var b = r.bounds; if (b.size.x < 8 || b.size.z < 8 || b.size.y > Mathf.Max(b.size.x, b.size.z)) return false; bool sien = false; foreach (var m in r.sharedMaterials) if (m != null) { if (m.renderQueue >= 2450) return false; sien |= Matiere(m).points; } return sien; }
        /// Vu d'en haut, seul, avec son vrai shader, puis débarrassé de sa lumière. Carré par carré et de près : beaucoup de jeux mettent leur propre brume dans leurs shaders.
        void Peindre(Tas t, int de, Renderer r) {
            var carres = new Dictionary<long, List<int>>(); for (int i = de; i < t.p.Count; i++) { var s = t.p[i]; long k = (long)Mathf.Floor(s.p[0] / 14) * 100000 + (long)Mathf.Floor(-s.p[2] / 14); List<int> l; if (!carres.TryGetValue(k, out l)) carres[k] = l = new List<int>(); l.Add(i); }
            int calque = r.gameObject.layer; bool brume = RenderSettings.fog; var o = new GameObject("nexus dessus") { hideFlags = HideFlags.HideAndDontSave }; var rt = RenderTexture.GetTemporary(Vue, Vue, 24, RenderTextureFormat.ARGB32, RenderTextureReadWrite.sRGB); var tout = RenderTexture.GetTemporary(Vue * Rang, Vue * Rang, 0, RenderTextureFormat.ARGB32, RenderTextureReadWrite.sRGB); tout.filterMode = FilterMode.Point; tout.Create(); var e = Eclaire();
            try {
                r.gameObject.layer = 31; RenderSettings.fog = false; var c = o.AddComponent<Camera>(); c.enabled = false; c.cullingMask = 1 << 31; c.clearFlags = CameraClearFlags.SolidColor; c.backgroundColor = new Color(0, 0, 0, 0); c.allowHDR = false; c.allowMSAA = false; c.useOcclusionCulling = false; c.aspect = 1; c.fieldOfView = 78; c.nearClipPlane = 0.1f; c.farClipPlane = 200; c.targetTexture = rt;
                // toutes les vues d'abord, une seule lecture ensuite : relire la carte fait attendre
                var lots = new List<List<int>>(carres.Values); for (int de0 = 0; de0 < lots.Count; de0 += Rang * Rang) {
                    int nl = Mathf.Min(Rang * Rang, lots.Count - de0); var vues = new Matrix4x4[nl]; for (int a = 0; a < nl; a++) {
                        var l = lots[de0 + a]; float y = 0; Vector3 bas = Vector3.one * 1e9f, haut = -bas; foreach (var i in l) { var s = t.p[i]; var v = new Vector3(s.p[0], s.p[1], -s.p[2]); bas = Vector3.Min(bas, v); haut = Vector3.Max(haut, v); y += v.y / l.Count; }
                        o.transform.SetPositionAndRotation(new Vector3((bas.x + haut.x) / 2, y + 10, (bas.z + haut.z) / 2), Quaternion.LookRotation(Vector3.down, Vector3.forward)); c.Render(); vues[a] = c.projectionMatrix * c.worldToCameraMatrix; Graphics.CopyTexture(rt, 0, 0, 0, 0, Vue, Vue, tout, 0, 0, a % Rang * Vue, a / Rang * Vue); }
                    var p = Pixels(tout, Vue * Rang, Vue * Rang); for (int a = 0; a < nl; a++) {
                        int px = a % Rang * Vue, py = a / Rang * Vue; Func<int, int, Color32> lire = (x, z) => p[(py + z) * Vue * Rang + px + x]; Color moyen = Color.black; int n = 0; for (int z = 0; z < Vue; z++) for (int x = 0; x < Vue; x++) { var q = lire(x, z); if (q.r + q.g + q.b > 0) { moyen += ((Color)q).linear; n++; } } if (n == 0) { moyen = new Color(0.3f, 0.3f, 0.3f) * e; n = 1; } moyen /= n;
                        foreach (var i in lots[de0 + a]) { var s = t.p[i]; var w = vues[a].MultiplyPoint(new Vector3(s.p[0], s.p[1], -s.p[2])) * 0.88f; /* un peu en dedans : le bord d'une dalle donne dans le vide */ var x = lire(Mathf.Clamp((int)((w.x + 1) / 2 * Vue), 0, Vue - 1), Mathf.Clamp((int)((w.y + 1) / 2 * Vue), 0, Vue - 1)); var q = x.r + x.g + x.b > 0 ? ((Color)x).linear : moyen; s.c[0] = Mathf.Clamp01(q.r / e.r); s.c[1] = Mathf.Clamp01(q.g / e.g); s.c[2] = Mathf.Clamp01(q.b / e.b); t.p[i] = s; } }
                } c.targetTexture = null;
            } catch (Exception) { } finally { r.gameObject.layer = calque; RenderSettings.fog = brume; RenderTexture.ReleaseTemporary(rt); RenderTexture.ReleaseTemporary(tout); UnityEngine.Object.Destroy(o); }
        }
        /// Ce qu'un sol tout blanc recevrait ici.
        static Color Eclaire() {
            var d = new[] { Vector3.up }; var c = new Color[1]; RenderSettings.ambientProbe.Evaluate(d, c); var l = c[0] * RenderSettings.ambientIntensity; foreach (var x in UnityEngine.Object.FindObjectsOfType<Light>()) if (x.enabled && x.type == LightType.Directional) l += x.color.linear * (x.intensity * Mathf.Max(0, -x.transform.forward.y)); return new Color(Mathf.Max(l.r, 0.25f), Mathf.Max(l.g, 0.25f), Mathf.Max(l.b, 0.25f));
        }
        static readonly Mat Peint = new Mat { m = Blanc(Color.white) }; static readonly Vector3[] Cotes = { Vector3.right, Vector3.left, Vector3.up, Vector3.down, Vector3.forward, Vector3.back };
        static void Boite(Tas t, Matrix4x4 x, Bounds b, Color c) { var l = Liste(t, Peint); foreach (var n in Cotes) { var u = new Vector3(n.y, n.z, n.x); var v = Vector3.Cross(n, u); uint k = (uint)t.p.Count; for (int j = 0; j < 4; j++) Point(t, x.MultiplyPoint3x4(b.center + Vector3.Scale(b.extents, n + u * ((j & 1) * 2 - 1) + v * ((j & 2) - 1))), x.MultiplyVector(n).normalized, Vector2.zero, c); l.AddRange(new[] { k, k + 2, k + 1, k + 1, k + 2, k + 3 }); } }
        int Forme(Tas t, NxVOs[] os = null, ushort[] liens = null, float[] poids = null) {
            if (t.p.Count == 0) return -1; var ix = new List<uint>(); var parts = new List<NxPart>(); var mats = new List<NxVMatiere>(); foreach (var m in t.ix) { if (m.Value.Count == 0) continue; parts.Add(new NxPart { debut = (uint)ix.Count, n = (uint)m.Value.Count, matiere = (uint)mats.Count }); mats.Add(m.Key.m); ix.AddRange(m.Value); } if (ix.Count == 0) return -1;
            var a = t.p.ToArray(); var b = ix.ToArray(); var c = parts.ToArray(); var d = mats.ToArray(); fixed (NxSommet* pa = a) fixed (uint* pb = b) fixed (NxPart* pc = c) fixed (NxVMatiere* pd = d) fixed (NxVOs* po = os) fixed (ushort* pl = liens) fixed (float* pw = poids) {
                var f = new NxVForme { sommets = pa, n = (uint)a.Length, indices = pb, ni = (uint)b.Length, parts = pc, np = (uint)c.Length, matieres = pd, nm = (uint)d.Length, os = po, nos = os == null ? 0u : (uint)os.Length, liens = pl, poids = pw }; int r = Nx.nx_vivant_forme(_v, &f); if (r < 0) Laisse("formes refusées (trop lourdes, ou plus de 500)"); return r; }
        }

        // --- que partager, qu'est-ce qui bouge ---
        HashSet<Renderer> _loin;
        bool Exclu(Component c) {
            if (c.GetComponentInParent<NexusPorte>() != null || c.GetComponentInParent<NexusVisiteur>() != null || c.gameObject.layer == 5 || c.GetComponentInParent<Camera>() != null) return true; var k = c.GetComponentInParent<NexusPartage>(); if (k != null && k.prive || !_porte.toutPartager && k == null) return true; return false;
        }
        static readonly Dictionary<Transform, int> _combien = new Dictionary<Transform, int>();
        /// Un corps physique, un squelette, une animation, ou du code à lui. Un script posé sur tout un niveau ne le rend pas mobile. Dans le doute, il bouge.
        static bool Bouge(Renderer r) {
            if (r.isPartOfStaticBatch) return false; if (r is SkinnedMeshRenderer) return true; var k = r.GetComponentInParent<NexusPartage>(); if (k != null && k.bouge) return true; var rb = r.GetComponentInParent<Rigidbody>(); if (rb != null) return true; if (r.GetComponentInParent<CharacterController>() != null) return true;
            for (var t = r.transform; t != null; t = t.parent) { if (t.GetComponent<Animator>() == null && t.GetComponent<Animation>() == null && !AuCode(t)) continue; int n; if (!_combien.TryGetValue(t, out n)) _combien[t] = n = t.GetComponentsInChildren<Renderer>().Length; if (n <= 40) return true; } return false;
        }
        static bool AuCode(Transform t) { foreach (var m in t.GetComponents<MonoBehaviour>()) if (m != null && m.enabled) { var n = m.GetType().Namespace ?? ""; if (!n.StartsWith("UnityEngine") && !n.StartsWith("Unity.") && !n.StartsWith("TMPro") && !n.StartsWith("Iris.Nexus")) return true; } return false; }
        static Mesh Forme(Renderer r) { var s = r as SkinnedMeshRenderer; if (s != null) return s.sharedMesh; var f = r.GetComponent<MeshFilter>(); return f != null ? f.sharedMesh : null; }
        List<Renderer> Tout() {
            _loin = new HashSet<Renderer>(); foreach (var g in UnityEngine.Object.FindObjectsOfType<LODGroup>()) { var l = g.GetLODs(); for (int i = 1; i < l.Length; i++) foreach (var r in l[i].renderers) if (r != null) _loin.Add(r); if (l.Length > 0) foreach (var r in l[0].renderers) if (r != null) _loin.Remove(r); }
            var o = new List<Renderer>(); foreach (var r in UnityEngine.Object.FindObjectsOfType<Renderer>()) { if (!r.enabled || r.forceRenderingOff || _loin.Contains(r) || r.shadowCastingMode == ShadowCastingMode.ShadowsOnly || Exclu(r)) continue; if (!(r is MeshRenderer) && !(r is SkinnedMeshRenderer)) { Laisse(r.GetType().Name == "ParticleSystemRenderer" ? "particules" : "images et textes plats"); continue; } if (Forme(r) != null && (r.bounds.ClosestPoint(_ici) - _ici).magnitude < _porte.rayon) o.Add(r); }
            o.Sort((a, b) => (a.bounds.center - _ici).sqrMagnitude.CompareTo((b.bounds.center - _ici).sqrMagnitude)); return o;
        }

        struct Pose { public Renderer r; public Matrix4x4 m; public bool dit; } readonly List<Pose> _poses = new List<Pose>(); int _regarde;
        /// Tout ce qui est là, un peu à chaque image pour ne pas figer le jeu.
        public IEnumerator Preparer() {
            var t0 = Stopwatch.StartNew(); _combien.Clear(); var tout = Tout(); var fixes = new List<Renderer>(); var mobiles = new List<Renderer>(); var avant = new Dictionary<Renderer, Matrix4x4>(); foreach (var r in tout) if (Bouge(r)) mobiles.Add(r); else { fixes.Add(r); avant[r] = r.localToWorldMatrix; }
            // ce qu'on croit posé, regardé une seconde : si ça a bougé, ça bouge
            yield return new WaitForSecondsRealtime(1f); for (int i = fixes.Count - 1; i >= 0; i--) { var r = fixes[i]; if (r == null) fixes.RemoveAt(i); else if (!r.isPartOfStaticBatch && r.localToWorldMatrix != avant[r]) { fixes.RemoveAt(i); mobiles.Add(r); } }
            Murs(new HashSet<Renderer>(mobiles)); Lampes(); if (_vrais) Sons(); yield return null; var t = Stopwatch.StartNew();
            if (_vrais) {
                var fois = new Dictionary<string, int>(); Func<Renderer, string> cle = r => { var k = Forme(r).GetInstanceID().ToString(); foreach (var m in r.sharedMaterials) k += "," + (m == null ? 0 : m.GetInstanceID()); return k; }; Func<Renderer, bool> egal = r => { var e = r.transform.lossyScale; return !r.isPartOfStaticBatch && e.x > 0 && Mathf.Abs(e.x - e.y) < 0.001f * e.x && Mathf.Abs(e.x - e.z) < 0.001f * e.x; };
                foreach (var r in fixes) if (egal(r)) { int n; fois.TryGetValue(cle(r), out n); fois[cle(r)] = n + 1; }
                var une = new Dictionary<string, int>(); var coins = new Dictionary<string, List<Renderer>>(); int points = 0;
                foreach (var r in fixes) {
                    if (r == null) continue; var m = Lire(Forme(r)); if (m == null) continue; int n; if (egal(r) && fois.TryGetValue(cle(r), out n) && n >= 3) { int f; if (!une.TryGetValue(cle(r), out f)) { var g = new Tas(); Ajouter(g, m, r.sharedMaterials, Matrix4x4.identity, 0); une[cle(r)] = f = Forme(g); } if (f >= 0) Poser(f, r.localToWorldMatrix); }
                    else { points += m.p.Length; if (points > 3000000) { Laisse("objets lointains (trop de points)"); continue; } var c = r.bounds.center; var k = Mathf.Floor(c.x / 40) + "," + Mathf.Floor(c.z / 40); List<Renderer> l; if (!coins.TryGetValue(k, out l)) coins[k] = l = new List<Renderer>(); l.Add(r); }
                    if (!r.isPartOfStaticBatch) _poses.Add(new Pose { r = r, m = r.localToWorldMatrix }); if (t.ElapsedMilliseconds > 8) { yield return null; t = Stopwatch.StartNew(); } }
                foreach (var l in coins.Values) { var g = new Tas(); int nm = 0; foreach (var r in l) { if (r == null) continue; if (g.p.Count > 200000 || g.ix.Count > 24) { Poser(Forme(g), Matrix4x4.identity); g = new Tas(); } var mr = r as MeshRenderer; bool b = r.isPartOfStaticBatch; bool peint = Peignable(r); int de = g.p.Count; Ajouter(g, Lire(Forme(r)), r.sharedMaterials, b ? Matrix4x4.identity : r.localToWorldMatrix, b && mr != null ? mr.subMeshStartIndex : 0, peint ? Peint : null); if (peint) Peindre(g, de, r); nm++; if (t.ElapsedMilliseconds > 8) { yield return null; t = Stopwatch.StartNew(); } } Poser(Forme(g), Matrix4x4.identity); }
                foreach (var x in Terrain.activeTerrains) if (!Exclu(x)) { Poser(Forme(Sol(x)), Matrix4x4.identity); yield return null; }
            } else {
                var g = new Tas(); foreach (var r in fixes) { if (r == null) continue; var b = r.bounds; if (Mathf.Max(b.size.x, b.size.z) > 12f) continue; var m = r.sharedMaterials; bool lot = r.isPartOfStaticBatch; Boite(g, lot ? Matrix4x4.identity : r.localToWorldMatrix, lot ? b : Forme(r).bounds, Matiere(m.Length > 0 ? m[0] : null).moyenne); if (g.p.Count > 60000) { Poser(Forme(g), Matrix4x4.identity); g = new Tas(); yield return null; } } Poser(Forme(g), Matrix4x4.identity);
                var s = new Tas(); foreach (var x in Releve(s)) yield return null; Poser(Forme(s), Matrix4x4.identity); }
            foreach (var r in mobiles) { if (r != null) Naitre(r); if (t.ElapsedMilliseconds > 8) { yield return null; t = Stopwatch.StartNew(); } }
            UnityEngine.Debug.Log(string.Format("nexus : partie lue en {0:0.0} s : {1} posés, {2} qui bougent{3}", t0.Elapsed.TotalSeconds, fixes.Count, _choses.Count, _vrais ? "" : ", en formes simples")); _mailles.Clear();
        }
        void Poser(int f, Matrix4x4 m) { if (f < 0) return; float* p = stackalloc float[12]; Repere.M(m, p); Nx.nx_vivant_fixe(_v, (uint)f, p); }
        Tas Sol(Terrain x) {
            var d = x.terrainData; var t = new Tas(); int n = Mathf.Min(129, d.heightmapResolution); var c = Color.gray; if (d.terrainLayers.Length > 0 && d.terrainLayers[0] != null && d.terrainLayers[0].diffuseTexture != null) { var p = Pixels(d.terrainLayers[0].diffuseTexture, 1, 1)[0]; c = ((Color)p).linear; } var l = Liste(t, Peint); var o = x.transform.position;
            for (int z = 0; z < n; z++) for (int y = 0; y < n; y++) { float u = y / (n - 1f), v = z / (n - 1f); Point(t, o + new Vector3(u * d.size.x, d.GetInterpolatedHeight(u, v), v * d.size.z), d.GetInterpolatedNormal(u, v), Vector2.zero, c); if (y > 0 && z > 0) { uint k = (uint)(z * n + y), a = k - 1, b = k - (uint)n, e = b - 1; l.AddRange(new[] { e, b, a, a, b, k }); } } return t;
        }
        /// Le sol, relevé comme avec un mètre : un rayon par mètre vers le bas, une dalle à la hauteur trouvée, un mur là où ça monte. Rien du modèle n'est repris.
        IEnumerable Releve(Tas t) {
            const int R = 40; var h = new float[2 * R + 1, 2 * R + 1]; var c = new Color[2 * R + 1, 2 * R + 1]; var l = Liste(t, Peint);
            for (int i = 0; i <= 2 * R; i++) { for (int j = 0; j <= 2 * R; j++) { RaycastHit x; h[i, j] = float.NaN; if (!Physics.Raycast(_ici + new Vector3(i - R, 6, j - R), Vector3.down, out x, 60, -1, QueryTriggerInteraction.Ignore) || x.rigidbody != null || Exclu(x.collider)) continue; h[i, j] = x.point.y; var r = x.collider.GetComponentInChildren<Renderer>(); var m = r != null ? r.sharedMaterials : new Material[0]; c[i, j] = m.Length > 0 ? Matiere(m[0]).moyenne : new Color(0.3f, 0.33f, 0.3f); } if (i % 16 == 0) yield return null; }
            Action<Vector3, Vector3, Vector3, Vector3, Vector3, Color> q = (a, b, d, e, n, k) => { uint z = (uint)t.p.Count; Point(t, a, n, Vector2.zero, k); Point(t, b, n, Vector2.zero, k); Point(t, d, n, Vector2.zero, k); Point(t, e, n, Vector2.zero, k); bool s = Vector3.Dot(Vector3.Cross(b - a, d - a), n) > 0; l.AddRange(s ? new[] { z, z + 2, z + 1, z + 1, z + 2, z + 3 } : new[] { z, z + 1, z + 2, z + 1, z + 3, z + 2 }); };
            for (int i = 0; i <= 2 * R; i++) for (int j = 0; j <= 2 * R; j++) { float y = h[i, j]; if (float.IsNaN(y)) continue; var o = new Vector3(_ici.x + i - R, y, _ici.z + j - R); float a = 0.5f; q(o + new Vector3(-a, 0, -a), o + new Vector3(a, 0, -a), o + new Vector3(-a, 0, a), o + new Vector3(a, 0, a), Vector3.up, c[i, j]);
                    foreach (var d in new[] { new Vector2Int(1, 0), new Vector2Int(-1, 0), new Vector2Int(0, 1), new Vector2Int(0, -1) }) { int u = i + d.x, v = j + d.y; float b = u < 0 || v < 0 || u > 2 * R || v > 2 * R || float.IsNaN(h[u, v]) ? y - 0.3f : h[u, v]; if (b >= y - 0.02f) continue; var n = new Vector3(d.x, 0, d.y); var w = new Vector3(d.y, 0, d.x); var bas = new Vector3(0, b - y, 0); q(o + (n - w) * a, o + (n + w) * a, o + (n - w) * a + bas, o + (n + w) * a + bas, n, c[i, j] * 0.8f); } }
        }

        // --- les murs : les collisions du jeu, pas ses images ---
        void Murs(HashSet<Renderer> mobiles) {
            var t = new List<float>(); var noms = new List<KeyValuePair<int, Collider>>(); var joueur = _porte.joueur; foreach (var c in UnityEngine.Object.FindObjectsOfType<Collider>()) {
                if (!c.enabled || c.isTrigger || c is CharacterController || Exclu(c) || joueur != null && c.transform.IsChildOf(joueur) || (c.bounds.ClosestPoint(_ici) - _ici).magnitude > _porte.RayonMurs) continue; if (c.attachedRigidbody != null) continue; var r = c.GetComponent<Renderer>(); if (r != null && mobiles.Contains(r)) continue; if (Physics.GetIgnoreLayerCollision(joueur != null ? joueur.gameObject.layer : 0, c.gameObject.layer)) continue; noms.Add(new KeyValuePair<int, Collider>(t.Count, c));
                var m = c.transform.localToWorldMatrix; var b = c as BoxCollider; var x = c as MeshCollider; var y = c as TerrainCollider; if (b != null) Cube(t, m, new Bounds(b.center, b.size)); else if (x != null && x.sharedMesh != null) { var l = Lire(x.sharedMesh); if (l == null) { Cube(t, Matrix4x4.identity, c.bounds); continue; } foreach (var ix in l.ix) for (int i = 0; i + 2 < ix.Length; i += 3) Tri(t, m.MultiplyPoint3x4(l.p[ix[i]]), m.MultiplyPoint3x4(l.p[ix[i + 2]]), m.MultiplyPoint3x4(l.p[ix[i + 1]])); }
                else if (y != null && y.terrainData != null) { var d = y.terrainData; int n = Mathf.Min(129, d.heightmapResolution); var o = c.transform.position; Func<int, int, Vector3> f = (i, j) => o + new Vector3(i / (n - 1f) * d.size.x, d.GetInterpolatedHeight(i / (n - 1f), j / (n - 1f)), j / (n - 1f) * d.size.z); for (int j = 1; j < n; j++) for (int i = 1; i < n; i++) { Tri(t, f(i - 1, j - 1), f(i, j - 1), f(i - 1, j)); Tri(t, f(i - 1, j), f(i, j - 1), f(i, j)); } }
                else Cube(t, Matrix4x4.identity, c.bounds); }
            var note = Environment.GetEnvironmentVariable("NEXUS_MURS"); if (!string.IsNullOrEmpty(note)) { Peser(t, noms); var oc = new byte[t.Count * 4]; Buffer.BlockCopy(t.ToArray(), 0, oc, 0, oc.Length); System.IO.File.WriteAllBytes(note + _porte.RayonMurs.ToString("0"), oc); }
            var a = t.ToArray(); if (a.Length > 0) fixed (float* p = a) Nx.nx_vivant_murs(_v, p, (uint)(a.Length / 9));
        }
        /// NEXUS_MURS=chemin : les triangles des murs y sont écrits, et le journal dit ce qui pèse le plus parmi les murs, en mètres carrés.
        static void Peser(List<float> t, List<KeyValuePair<int, Collider>> noms) {
            var l = new List<KeyValuePair<float, string>>(); float tout = 0; for (int i = 0; i < noms.Count; i++) { int z = i + 1 < noms.Count ? noms[i + 1].Key : t.Count; float s = 0; for (int k = noms[i].Key; k + 8 < z; k += 9) { var a = new Vector3(t[k], t[k + 1], t[k + 2]); s += Vector3.Cross(new Vector3(t[k + 3], t[k + 4], t[k + 5]) - a, new Vector3(t[k + 6], t[k + 7], t[k + 8]) - a).magnitude / 2; } tout += s; var c = noms[i].Value; l.Add(new KeyValuePair<float, string>(s, c.name + " " + c.GetType().Name + " " + (z - noms[i].Key) / 9 + " faces, " + c.bounds.size)); }
            l.Sort((a, b) => b.Key.CompareTo(a.Key)); var m = "nexus murs : " + noms.Count + " objets, " + t.Count / 9 + " faces, " + tout.ToString("0") + " m²"; for (int i = 0; i < l.Count && i < 8; i++) m += " | " + l[i].Key.ToString("0") + " m² " + l[i].Value; UnityEngine.Debug.Log(m);
        }
        /// Un triangle, coupé au carré où les murs comptent : une mer en pente de deux kilomètres remplirait tout à elle seule.
        void Tri(List<float> t, Vector3 a, Vector3 b, Vector3 c) {
            float x = _porte.RayonMurs; var l = new List<Vector3> { a, b, c }; if (Loin(a, x) || Loin(b, x) || Loin(c, x)) for (int k = 0; k < 4 && l.Count > 2; k++) { int i = (k & 1) * 2; float s = k < 2 ? 1 : -1, m = _ici[i] * s + x; var r = new List<Vector3>(); for (int j = 0; j < l.Count; j++) { var p = l[j]; var q = l[(j + 1) % l.Count]; float d = m - p[i] * s, e = m - q[i] * s; if (d >= 0) r.Add(p); if (d >= 0 != e >= 0) r.Add(Vector3.Lerp(p, q, d / (d - e))); } l = r; }
            for (int k = 2; k < l.Count; k++) foreach (var p in new[] { l[0], l[k - 1], l[k] }) { t.Add(p.x); t.Add(p.y); t.Add(-p.z); }
        }
        bool Loin(Vector3 p, float x) { return Mathf.Abs(p.x - _ici.x) > x || Mathf.Abs(p.z - _ici.z) > x; }
        void Cube(List<float> t, Matrix4x4 m, Bounds b) { foreach (var n in Cotes) { var u = new Vector3(n.y, n.z, n.x); var v = Vector3.Cross(n, u); var q = new Vector3[4]; for (int j = 0; j < 4; j++) q[j] = m.MultiplyPoint3x4(b.center + Vector3.Scale(b.extents, n + u * ((j & 1) * 2 - 1) + v * ((j & 2) - 1))); Tri(t, q[0], q[2], q[1]); Tri(t, q[1], q[2], q[3]); } }

        void Lampes() {
            foreach (var l in UnityEngine.Object.FindObjectsOfType<Light>()) { if (!l.enabled || Exclu(l) || l.type != LightType.Directional && l.type != LightType.Point && l.type != LightType.Spot) continue; bool s = l.type == LightType.Directional; var x = new NxVLumiere { soleil = s ? 1u : 0u, portee = s ? 0 : l.range }; Repere.V(s ? l.transform.forward : l.transform.position, x.p); var c = l.color.linear; x.couleur[0] = c.r; x.couleur[1] = c.g; x.couleur[2] = c.b; float f = l.intensity > 20 ? 1.2f : l.intensity; /* HDRP compte en lux */ x.force = s ? f * Mathf.PI / 1.3f : f * Mathf.PI / 2; Nx.nx_vivant_lumiere(_v, &x); }
        }
        /// Haut, horizon, bas : le fond de la caméra du jeu, regardé dans trois directions sans rien dessiner d'autre.
        public static Color[] Ciel(Camera c) {
            var r = new[] { new Color(0.12f, 0.3f, 0.62f), new Color(0.55f, 0.68f, 0.82f), new Color(0.2f, 0.2f, 0.2f) }; if (c == null) return r; // un fond uni, mais une voûte à lui (pas celle qu'Unity laisse par défaut) : c'est elle qu'il montre
            var voute = RenderSettings.skybox; bool sienne = voute != null && voute.shader != null && voute.shader.name != "Skybox/Procedural"; if (c.clearFlags == CameraClearFlags.SolidColor && !sienne) { var b = c.backgroundColor.linear; return new[] { b, b, b }; }
            try { var o = new GameObject("nexus ciel") { hideFlags = HideFlags.HideAndDontSave }; var k = o.AddComponent<Camera>(); k.CopyFrom(c); k.enabled = false; k.cullingMask = 0; if (sienne) k.clearFlags = CameraClearFlags.Skybox; k.fieldOfView = 50; k.ResetProjectionMatrix(); var t = RenderTexture.GetTemporary(16, 16, 24, RenderTextureFormat.ARGB32, RenderTextureReadWrite.sRGB); k.targetTexture = t; var d = new[] { Vector3.up, Vector3.forward, Vector3.down }; for (int i = 0; i < 3; i++) { o.transform.rotation = Quaternion.LookRotation(d[i], i == 1 ? Vector3.up : Vector3.forward); k.Render(); var p = Pixels(t, 4, 4); var s = Color.black; foreach (var x in p) s += ((Color)x).linear / 16f; r[i] = s; } k.targetTexture = null; RenderTexture.ReleaseTemporary(t); UnityEngine.Object.Destroy(o); } catch (Exception) { } return r;
        }

        // --- ce qui bouge ---
        sealed class Chose { public Renderer r; public SkinnedMeshRenderer s; public ushort id; public int forme = -1; public Mesh maille; public int[] os; public Collider c; public Vector3 avant; public bool la; public Bounds b; }
        readonly Dictionary<Renderer, Chose> _choses = new Dictionary<Renderer, Chose>(); readonly Queue<ushort> _libres = new Queue<ushort>(); int _id; readonly Dictionary<string, int> _formes = new Dictionary<string, int>(); float _neufs; int _tour;
        public int Combien { get { return _choses.Count; } }
        void Naitre(Renderer r) {
            if (_choses.ContainsKey(r) || Forme(r) == null || _id > 60000) return; var c = new Chose { r = r, s = r as SkinnedMeshRenderer, id = _libres.Count > 64 ? _libres.Dequeue() : (ushort)++_id }; _choses[r] = c; Former(c); var rb = r.GetComponentInParent<Rigidbody>(); foreach (var x in r.GetComponentsInParent<Collider>()) if (x.enabled && !x.isTrigger && !(x is CharacterController)) { c.c = x; break; }
            if (c.c == null && rb != null) { var x = rb.GetComponentInChildren<Collider>(); if (x != null && !x.isTrigger) c.c = x; } if (c.c != null) foreach (var a in _choses.Values) if (a != c && a.c == c.c) { c.c = null; break; } var j = _porte.joueur; if (j != null && r.transform.IsChildOf(j)) c.c = null;
        }
        void Former(Chose c) {
            c.maille = Forme(c.r); var mats = c.r.sharedMaterials; var k = c.maille.GetInstanceID() + (c.s != null ? "s" : ""); foreach (var m in mats) k += "," + (m == null ? 0 : m.GetInstanceID()); if (c.s != null) k += "|" + c.s.bones.Length;
            if (!_vrais) { var col = Matiere(mats.Length > 0 ? mats[0] : null).moyenne; var b = c.s != null ? c.s.localBounds : c.maille.bounds; k = "b" + b + col; if (!_formes.TryGetValue(k, out c.forme)) { var g = new Tas(); Boite(g, Matrix4x4.identity, b, col); _formes[k] = c.forme = Forme(g); } return; }
            if (c.s != null) c.os = Squelette(c.s); if (_formes.TryGetValue(k, out c.forme)) return; var l = Lire(c.maille); if (l == null) { _formes[k] = c.forme = -1; return; } var t = new Tas(); Ajouter(t, l, mats, Matrix4x4.identity, 0);
            if (c.s == null || c.os.Length == 0 || l.w == null) { _formes[k] = c.forme = Forme(t); return; }
            // les points ont été rangés dans l'ordre où les faces les prennent : les poids suivent le même chemin
            var liens = new List<ushort>(); var poids = new List<float>(); var rang = new Dictionary<int, int>(); for (int i = 0; i < c.os.Length; i++) rang[c.os[i]] = i; var bones = c.s.bones; Func<int, ushort> os = i => { int q; if (i < 0 || i >= bones.Length) return 0; if (rang.TryGetValue(i, out q)) return (ushort)q; for (var p = bones[i] != null ? bones[i].parent : null; p != null; p = p.parent) { int w = Array.IndexOf(bones, p); if (w >= 0 && rang.TryGetValue(w, out q)) return (ushort)q; } return 0; };
            foreach (var ix in l.ix) { var vus = new HashSet<int>(); for (int i = 0; i + 2 < ix.Length; i += 3) for (int j = 2; j >= 0; j--) if (vus.Add(ix[i + j])) { var w = l.w[ix[i + j]]; liens.Add(os(w.boneIndex0)); liens.Add(os(w.boneIndex1)); liens.Add(os(w.boneIndex2)); liens.Add(os(w.boneIndex3)); poids.Add(w.weight0); poids.Add(w.weight1); poids.Add(w.weight2); poids.Add(w.weight3); } }
            var o = new NxVOs[c.os.Length]; var bp = c.maille.bindposes; var inv = Matrix4x4.TRS(c.s.transform.position, c.s.transform.rotation, Vector3.one).inverse; for (int i = 0; i < o.Length; i++) { var b = bones[c.os[i]]; fixed (NxVOs* x = &o[i]) { x->parent = -1; Repere.V(inv.MultiplyPoint3x4(b.position), x->p); Repere.Q(Quaternion.Inverse(c.s.transform.rotation) * b.rotation, x->q); var e = b.lossyScale; x->e[0] = e.x; x->e[1] = e.y; x->e[2] = e.z; Repere.M(bp[c.os[i]], x->inverse); } }
            _formes[k] = c.forme = Forme(t, o, liens.ToArray(), poids.ToArray());
        }
        /// Soixante-quatre os au plus : ceux qui portent le plus de points. Les doigts suivent la main.
        int[] Squelette(SkinnedMeshRenderer s) {
            var b = s.bones; int n = Mathf.Min(b.Length, s.sharedMesh.bindposes.Length); var l = new List<int>(); for (int i = 0; i < n; i++) if (b[i] != null) l.Add(i); if (l.Count <= 64) return l.ToArray();
            var p = new float[n]; var m = Lire(s.sharedMesh); if (m == null || m.w == null) return new int[0]; foreach (var w in m.w) { p[w.boneIndex0] += w.weight0; p[w.boneIndex1] += w.weight1; p[w.boneIndex2] += w.weight2; p[w.boneIndex3] += w.weight3; } l.Sort((x, y) => p[y].CompareTo(p[x])); return l.GetRange(0, 64).ToArray();
        }

        readonly List<NxVChose> _l = new List<NxVChose>(); readonly List<NxVPose> _os = new List<NxVPose>(); readonly List<Renderer> _partis = new List<Renderer>();
        /// Tout ce qui bouge, là où c'est. Le cœur ne fait partir que ce qui a changé.
        public void Relever() {
            _l.Clear(); _os.Clear(); _partis.Clear(); _tour++;
            if (Time.unscaledTime > _neufs) { _neufs = Time.unscaledTime + 1.5f; foreach (var r in UnityEngine.Object.FindObjectsOfType<Renderer>()) if (r.enabled && (r is MeshRenderer || r is SkinnedMeshRenderer) && !_choses.ContainsKey(r) && !_vus.Contains(r)) { if (_tour == 1) { _vus.Add(r); continue; } if (_loin.Contains(r) || r.isPartOfStaticBatch || Exclu(r)) { _vus.Add(r); continue; } if (Forme(r) != null) Naitre(r); } }   // né en cours de partie
            foreach (var x in _choses) {
                var c = x.Value; var r = c.r; if (r == null) { _partis.Add(x.Key); continue; } if (!r.enabled || r.forceRenderingOff || !r.gameObject.activeInHierarchy) { c.la = false; continue; } if (Forme(r) != c.maille) { if (Forme(r) == null) continue; Former(c); } if (c.forme < 0) continue;
                var t = r.transform; var p = t.position; var e = c.s != null && _vrais && c.os.Length > 0 ? Vector3.one : t.lossyScale; if (Mathf.Abs(e.x * e.y * e.z) < 1e-9f) continue; var o = new NxVChose { id = c.id, forme = (uint)c.forme }; Repere.V(p, o.p); Repere.Q(t.rotation, o.q); o.e[0] = e.x; o.e[1] = e.y; o.e[2] = e.z;
                if (c.c != null && c.c.enabled && c.c.gameObject.activeInHierarchy) { var b = c.c.bounds; o.drapeaux = 1; o.bas[0] = b.min.x - p.x; o.bas[1] = b.min.y - p.y; o.bas[2] = p.z - b.max.z; o.haut[0] = b.max.x - p.x; o.haut[1] = b.max.y - p.y; o.haut[2] = p.z - b.min.z; }
                if (!c.la || (c.avant - p).sqrMagnitude > 9) o.drapeaux |= 2; c.la = true; c.avant = p;
                if (c.os != null && c.os.Length > 0) { o.os = (uint)_os.Count; o.n_os = (uint)c.os.Length; var q = Quaternion.Inverse(t.rotation); var bones = c.s.bones; foreach (var i in c.os) { var y = new NxVPose(); var b = bones[i]; if (b != null) { Repere.V(q * (b.position - p), y.p); Repere.Q(q * b.rotation, y.q); } else y.q[3] = 1; _os.Add(y); } } _l.Add(o); }
            foreach (var r in _partis) { _libres.Enqueue(_choses[r].id); _choses.Remove(r); }
            var l = _l.ToArray(); var os = _os.ToArray(); fixed (NxVChose* a = l) fixed (NxVPose* b = os) Nx.nx_vivant_choses(_v, a, (uint)l.Length, b, (uint)os.Length); Ecouter();
            // un décor cru immobile, qui bouge ou s'en va : le dire, on ne peut plus le reprendre aux visiteurs
            for (int k = 0; k < 20 && _poses.Count > 0; k++) { _regarde = (_regarde + 1) % _poses.Count; var x = _poses[_regarde]; if (x.dit || x.r != null && x.r.localToWorldMatrix == x.m) continue; x.dit = true; _poses[_regarde] = x; Laisse("décor qui a bougé"); if (x.r != null) UnityEngine.Debug.LogWarning("nexus : « " + x.r.name + " » bouge, mais il a été partagé comme un décor. Ajoute-lui « Nexus Partage », Bouge."); }
        }
        readonly HashSet<Renderer> _vus = new HashSet<Renderer>();

        // --- les bruits ---
        sealed class Voix { public AudioSource a; public int k; public float ou = -1; } readonly List<Voix> _voix = new List<Voix>(); readonly Dictionary<AudioClip, int> _ondes = new Dictionary<AudioClip, int>();
        void Sons() { foreach (var a in UnityEngine.Object.FindObjectsOfType<AudioSource>()) { if (a.clip == null || Exclu(a) && a.GetComponentInParent<Camera>() == null) continue; int k; if (!_ondes.TryGetValue(a.clip, out k)) _ondes[a.clip] = k = Onde(a.clip); if (k >= 0) _voix.Add(new Voix { a = a, k = k }); } }
        int Onde(AudioClip c) {
            int n = Mathf.Min(c.samples, c.frequency * 10), v = c.channels; var f = new float[n * v]; if (c.loadType != AudioClipLoadType.DecompressOnLoad || n == 0 || !c.GetData(f, 0)) { Laisse("sons"); return -1; } int pas = c.frequency > 32000 ? 2 : 1; var o = new short[n / pas]; for (int i = 0; i < o.Length; i++) { float x = 0; for (int j = 0; j < v; j++) x += f[i * pas * v + j]; o[i] = (short)(Mathf.Clamp(x / v, -1, 1) * 32767); } fixed (short* p = o) return Nx.nx_vivant_son(_v, (uint)(c.frequency / pas), p, (uint)o.Length);
        }
        void Ecouter() { foreach (var x in _voix) { if (x.a == null) continue; float t = x.a.isPlaying ? x.a.time : -1; if (t >= 0 && (x.ou < 0 || t < x.ou - 0.05f)) { float* p = stackalloc float[3]; Repere.V(x.a.transform.position, p); Nx.nx_vivant_bruit(_v, (uint)x.k, x.a.spatialBlend < 0.2f ? null : p, Mathf.Clamp01(x.a.volume), Mathf.Clamp(x.a.maxDistance, 2, 100)); } x.ou = t; } }
    }
}
