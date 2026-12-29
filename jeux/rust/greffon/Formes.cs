// Nos formes : tout ce qu'un visiteur voit de Rust est dessiné ici, avec des boîtes, des cônes et des pierres à facettes. Rien du jeu n'est lu : ni maille, ni image, ni son.
using System;
using System.Collections.Generic;
using System.Linq;
using UnityEngine;

namespace Iris.Nexus {
    /// Une forme qu'on dessine face par face, dans le repère d'Unity. Couleurs en sRGB (0xRRGGBB), rangées en linéaire.
    public sealed unsafe class Dessin {
        public readonly List<NxSommet> Points = new List<NxSommet>(); readonly List<ushort> _os = new List<ushort>(); readonly List<Vector3> _tri = new List<Vector3>();
        public Matrix4x4 Ou = Matrix4x4.identity; public ushort Os; public float Rugueux = 0.9f, Metal; public Color Lueur = Color.black; public Color Teinte = Color.white; public float Alpha = 1;
        readonly List<Vector3> _repos = new List<Vector3>();
        /// Des triangles à leur place, pour les murs.
        public List<Vector3> Triangles { get { return _tri; } }

        public static Color C(int rvb) { return new Color((rvb >> 16 & 255) / 255f, (rvb >> 8 & 255) / 255f, (rvb & 255) / 255f).linear; }
        public Dessin T(int rvb) { Teinte = C(rvb); return this; }
        public Dessin T(Color lineaire) { Teinte = lineaire; return this; }
        public Dessin En(Vector3 p, Quaternion q) { Ou = Matrix4x4.TRS(p, q, Vector3.one); return this; }
        public Dessin En(Vector3 p) { return En(p, Quaternion.identity); }
        /// Un os, là où il est au repos. Ce qui suit lui est accroché.
        public Dessin Articule(Vector3 p) { _repos.Add(p); Os = (ushort)(_repos.Count - 1); return this; }

        void Point(Vector3 p, Vector3 n, Color c) { var s = new NxSommet(); Repere.V(p, s.p); Repere.V(n, s.n); s.c[0] = c.r; s.c[1] = c.g; s.c[2] = c.b; s.c[3] = 1; Points.Add(s); _os.Add(Os); }
        /// Trois coins, dans n'importe quel ordre : `dehors` dit de quel côté on la voit.
        public void Tri(Vector3 a, Vector3 b, Vector3 c, Vector3 dehors, Color ca, Color cb, Color cc) {
            a = Ou.MultiplyPoint3x4(a); b = Ou.MultiplyPoint3x4(b); c = Ou.MultiplyPoint3x4(c); dehors = Ou.MultiplyVector(dehors);
            var n = Vector3.Cross(b - a, c - a); if (n.sqrMagnitude < 1e-12f) return; if (Vector3.Dot(n, dehors) < 0) { var x = b; b = c; c = x; var y = cb; cb = cc; cc = y; n = -n; } n.Normalize();
            _tri.Add(a); _tri.Add(b); _tri.Add(c); Point(a, n, ca); Point(c, n, cc); Point(b, n, cb);   // le cœur veut les faces dans l'autre sens
        }
        public void Tri(Vector3 a, Vector3 b, Vector3 c, Vector3 dehors) { Tri(a, b, c, dehors, Teinte, Teinte, Teinte); }
        /// Trois coins d'un sol, chacun avec sa pente et sa couleur : l'ombre y est douce.
        public void Sol(Vector3[] p, Vector3[] n, Color[] c, int a, int b, int d) { if (Vector3.Cross(p[b] - p[a], p[d] - p[a]).y < 0) { int x = b; b = d; d = x; } _tri.Add(p[a]); _tri.Add(p[b]); _tri.Add(p[d]); Point(p[a], n[a], c[a]); Point(p[d], n[d], c[d]); Point(p[b], n[b], c[b]); }
        public void Quad(Vector3 a, Vector3 b, Vector3 c, Vector3 d, Vector3 dehors) { Tri(a, b, c, dehors); Tri(a, c, d, dehors); }

        static readonly Vector3[] Cotes = { Vector3.right, Vector3.left, Vector3.up, Vector3.down, Vector3.forward, Vector3.back };
        public Dessin Boite(Vector3 milieu, Vector3 taille) {
            var h = taille / 2; foreach (var n in Cotes) { var u = new Vector3(n.y, n.z, n.x); var v = Vector3.Cross(n, u); Func<float, float, Vector3> q = (i, j) => milieu + Vector3.Scale(n + u * i + v * j, h); Quad(q(-1, -1), q(1, -1), q(1, 1), q(-1, 1), n); } return this;
        }
        public Dessin Boite(Bounds b) { return Boite(b.center, b.size); }
        /// Un prisme : un contour vu d'en haut, d'un bas à un haut. Le contour est convexe.
        public Dessin Prisme(Vector2[] c, float bas, float haut) {
            var m = Vector2.zero; foreach (var p in c) m += p / c.Length; Func<Vector2, float, Vector3> q = (p, y) => new Vector3(p.x, y, p.y);
            for (int i = 0; i < c.Length; i++) { var a = c[i]; var b = c[(i + 1) % c.Length]; Quad(q(a, bas), q(b, bas), q(b, haut), q(a, haut), q((a + b) / 2 - m, 0)); Tri(q(m, haut), q(a, haut), q(b, haut), Vector3.up); Tri(q(m, bas), q(a, bas), q(b, bas), Vector3.down); } return this;
        }
        /// Un tronc de cône debout ; r2 = 0 : pointu.
        public Dessin Cone(Vector3 pied, float r1, float r2, float h, int n = 7) {
            for (int i = 0; i < n; i++) { float a = i * Mathf.PI * 2 / n, b = (i + 1) * Mathf.PI * 2 / n; var u = new Vector3(Mathf.Cos(a), 0, Mathf.Sin(a)); var v = new Vector3(Mathf.Cos(b), 0, Mathf.Sin(b)); var y = Vector3.up * h; var d = (u + v) * 0.5f + Vector3.up * (r1 - r2) / Mathf.Max(h, 0.01f);
                Quad(pied + u * r1, pied + v * r1, pied + v * r2 + y, pied + u * r2 + y, d); if (r2 > 0.001f) Tri(pied + y, pied + u * r2 + y, pied + v * r2 + y, Vector3.up); Tri(pied, pied + u * r1, pied + v * r1, Vector3.down); } return this;
        }
        static readonly Vector3[] Ico; static readonly int[] IcoF = { 0,11,5, 0,5,1, 0,1,7, 0,7,10, 0,10,11, 1,5,9, 5,11,4, 11,10,2, 10,7,6, 7,1,8, 3,9,4, 3,4,2, 3,2,6, 3,6,8, 3,8,9, 4,9,5, 2,4,11, 6,2,10, 8,6,7, 9,8,1 };
        static Dessin() { float t = 1.618f; Ico = new[] { new Vector3(-1, t, 0), new Vector3(1, t, 0), new Vector3(-1, -t, 0), new Vector3(1, -t, 0), new Vector3(0, -1, t), new Vector3(0, 1, t), new Vector3(0, -1, -t), new Vector3(0, 1, -t), new Vector3(t, 0, -1), new Vector3(t, 0, 1), new Vector3(-t, 0, -1), new Vector3(-t, 0, 1) }; for (int i = 0; i < 12; i++) Ico[i].Normalize(); }
        /// Une boule à vingt faces, cabossée d'après `graine` (0 : lisse).
        public Dessin Boule(Vector3 m, Vector3 r, int graine = 0, float bosse = 0.25f) {
            var p = new Vector3[12]; for (int i = 0; i < 12; i++) { float k = graine == 0 ? 1 : 1 + bosse * (Mathf.Repeat(Mathf.Sin(i * 12.9898f + graine * 78.233f) * 43758.547f, 1) * 2 - 1); p[i] = m + Vector3.Scale(Ico[i], r) * k; }
            for (int i = 0; i < IcoF.Length; i += 3) Tri(p[IcoF[i]], p[IcoF[i + 1]], p[IcoF[i + 2]], (Ico[IcoF[i]] + Ico[IcoF[i + 1]] + Ico[IcoF[i + 2]])); return this;
        }

        /// Donner la forme au cœur ; son numéro, ou −1.
        public int Donner(IntPtr v) {
            if (Points.Count == 0) return -1; var s = Points.ToArray(); var ix = new uint[s.Length]; for (int i = 0; i < ix.Length; i++) ix[i] = (uint)i;
            var part = new NxPart { debut = 0, n = (uint)ix.Length, matiere = 0 }; var m = new NxVMatiere { rugueux = Rugueux, metal = Metal, image = -1 }; for (int i = 0; i < 4; i++) m.couleur[i] = 1; if (Alpha < 1) { m.couleur[3] = Alpha; m.fondu = 1; m.double_face = 1; } m.lueur[0] = Lueur.r; m.lueur[1] = Lueur.g; m.lueur[2] = Lueur.b;
            var os = new NxVOs[_repos.Count]; for (int i = 0; i < os.Length; i++) { var o = new NxVOs { parent = -1 }; Repere.V(_repos[i], o.p); o.q[3] = 1; o.e[0] = o.e[1] = o.e[2] = 1; Repere.M(Matrix4x4.Translate(-_repos[i]), o.inverse); os[i] = o; }
            var liens = new ushort[s.Length * 4]; var poids = new float[s.Length * 4]; for (int i = 0; i < s.Length; i++) { liens[i * 4] = _os[i]; poids[i * 4] = 1; }
            fixed (NxSommet* ps = s) fixed (uint* pi = ix) fixed (NxVOs* po = os) fixed (ushort* pl = liens) fixed (float* pp = poids) {
                var f = new NxVForme { sommets = ps, n = (uint)s.Length, indices = pi, ni = (uint)ix.Length, parts = &part, np = 1, matieres = &m, nm = 1 }; if (os.Length > 0) { f.os = po; f.nos = (uint)os.Length; f.liens = pl; f.poids = pp; } return Nx.nx_vivant_forme(v, &f);
            }
        }
    }

    /// Un corps qui marche : ses os au repos, et comment ils se balancent.
    public sealed class Corps {
        public int Forme; public Vector3[] Repos; public int Jambes; public float Pas;   // Jambes : le rang de la première ; Pas : la longueur d'une foulée
        public static Corps Humain(IntPtr v, int peau, int haut, int bas) {
            var d = new Dessin(); Vector3 h = new Vector3(0, 0.92f, 0), t = new Vector3(0, 1.5f, 0), bg = new Vector3(-0.24f, 1.42f, 0), bd = new Vector3(0.24f, 1.42f, 0), jg = new Vector3(-0.11f, 0.92f, 0), jd = new Vector3(0.11f, 0.92f, 0);
            d.Articule(h).T(haut).Boite(new Vector3(0, 1.2f, 0), new Vector3(0.4f, 0.58f, 0.24f)).T(bas).Boite(new Vector3(0, 0.93f, 0), new Vector3(0.36f, 0.1f, 0.23f)); d.Articule(t).T(peau).Boite(new Vector3(0, 1.54f, 0), new Vector3(0.1f, 0.1f, 0.1f)).Boule(new Vector3(0, 1.68f, 0.01f), new Vector3(0.12f, 0.15f, 0.14f)).T(0x3a2c20).Boule(new Vector3(0, 1.74f, -0.02f), new Vector3(0.13f, 0.11f, 0.14f));
            d.Articule(bg).T(haut).Boite(new Vector3(-0.26f, 1.27f, 0), new Vector3(0.11f, 0.34f, 0.13f)).T(peau).Boite(new Vector3(-0.26f, 0.96f, 0), new Vector3(0.09f, 0.3f, 0.1f)); d.Articule(bd).T(haut).Boite(new Vector3(0.26f, 1.27f, 0), new Vector3(0.11f, 0.34f, 0.13f)).T(peau).Boite(new Vector3(0.26f, 0.96f, 0), new Vector3(0.09f, 0.3f, 0.1f));
            foreach (var j in new[] { jg, jd }) d.Articule(j).T(bas).Boite(new Vector3(j.x, 0.52f, 0), new Vector3(0.16f, 0.8f, 0.18f)).T(0x2b2622).Boite(new Vector3(j.x, 0.06f, 0.04f), new Vector3(0.15f, 0.12f, 0.28f));
            return new Corps { Forme = d.Donner(v), Repos = new[] { h, t, bg, bd, jg, jd }, Jambes = 4, Pas = 1.5f };
        }
        /// Quatre pattes : longueur, hauteur au dos, largeur, port de tête, et ce qui le distingue.
        public static Corps Bete(IntPtr v, float l, float h, float w, float tete, int poil, int ventre, int bois = 0, bool queue = true) {
            var d = new Dessin(); float p = h * 0.52f, e = h - p; Vector3 dos = new Vector3(0, p + e / 2, 0), cou = new Vector3(0, h - e * 0.25f, l * 0.36f);
            d.Articule(dos).T(poil).Boite(new Vector3(0, p + e * 0.58f, 0), new Vector3(w, e * 0.84f, l * 0.78f)).T(ventre).Boite(new Vector3(0, p + e * 0.12f, 0), new Vector3(w * 0.84f, e * 0.24f, l * 0.7f)); if (queue) { d.En(new Vector3(0, h - e * 0.3f, -l * 0.38f), Quaternion.Euler(35, 0, 0)).T(poil).Boite(new Vector3(0, 0, -l * 0.12f), new Vector3(w * 0.2f, w * 0.2f, l * 0.26f)); d.En(Vector3.zero); }
            float th = Mathf.Lerp(h * 0.8f, h * 1.35f, tete), tl = l * 0.2f; var o = new Vector3(0, th, l * 0.5f); d.Articule(cou).T(poil).En((cou + o) / 2, Quaternion.LookRotation(o - cou)).Boite(Vector3.zero, new Vector3(w * 0.42f, e * 0.42f, (o - cou).magnitude + 0.1f)).En(o).Boite(new Vector3(0, 0, tl * 0.3f), new Vector3(w * 0.52f, w * 0.5f, tl)).T(ventre).Boite(new Vector3(0, -w * 0.08f, tl * 0.95f), new Vector3(w * 0.3f, w * 0.28f, tl * 0.6f)).T(poil).Boite(new Vector3(-w * 0.2f, w * 0.32f, 0), new Vector3(w * 0.1f, w * 0.2f, w * 0.06f)).Boite(new Vector3(w * 0.2f, w * 0.32f, 0), new Vector3(w * 0.1f, w * 0.2f, w * 0.06f)).T(0x111111).Boite(new Vector3(0, w * 0.08f, tl * 0.81f), new Vector3(w * 0.4f, w * 0.06f, 0.02f));
            for (int b = 0; b < bois; b++) foreach (float x in new[] { -1f, 1f }) d.T(0xcbb58d).En(o + new Vector3(x * w * 0.18f, w * 0.25f, 0), Quaternion.Euler(-20 + b * 32, 0, -x * (28 + b * 14))).Cone(Vector3.zero, 0.03f, 0.008f, 0.5f - b * 0.1f, 4); d.En(Vector3.zero);
            var r = new List<Vector3> { dos, cou }; foreach (float z in new[] { l * 0.3f, -l * 0.3f }) foreach (float x in new[] { -w * 0.32f, w * 0.32f }) { var j = new Vector3(x, p + e * 0.2f, z); r.Add(j); d.Articule(j).T(poil).Boite(new Vector3(x, p * 0.72f, z), new Vector3(w * 0.26f, p * 0.75f, w * 0.32f)).T(ventre).Boite(new Vector3(x, p * 0.2f, z), new Vector3(w * 0.18f, p * 0.4f, w * 0.2f)); }
            return new Corps { Forme = d.Donner(v), Repos = r.ToArray(), Jambes = 2, Pas = h * 1.6f };
        }
        public static Corps Poule(IntPtr v) {
            var d = new Dessin(); Vector3 c = new Vector3(0, 0.25f, 0), t = new Vector3(0, 0.34f, 0.1f), a = new Vector3(-0.05f, 0.18f, 0), b = new Vector3(0.05f, 0.18f, 0);
            d.Articule(c).T(0xe9dfcf).Boule(new Vector3(0, 0.27f, 0), new Vector3(0.11f, 0.12f, 0.17f)).T(0x6b4a2e).En(new Vector3(0, 0.34f, -0.15f), Quaternion.Euler(-40, 0, 0)).Boite(Vector3.zero, new Vector3(0.05f, 0.03f, 0.16f)).En(Vector3.zero); d.Articule(t).T(0xe9dfcf).Boule(new Vector3(0, 0.44f, 0.15f), new Vector3(0.05f, 0.08f, 0.06f)).T(0xc0281e).Boite(new Vector3(0, 0.52f, 0.15f), new Vector3(0.015f, 0.05f, 0.08f)).T(0xe0a030).Boite(new Vector3(0, 0.44f, 0.22f), new Vector3(0.025f, 0.02f, 0.05f));
            foreach (var j in new[] { a, b }) d.Articule(j).T(0xe0a030).Boite(new Vector3(j.x, 0.08f, 0), new Vector3(0.015f, 0.16f, 0.015f)).Boite(new Vector3(j.x, 0.01f, 0.03f), new Vector3(0.05f, 0.015f, 0.08f)); return new Corps { Forme = d.Donner(v), Repos = new[] { c, t, a, b }, Jambes = 2, Pas = 0.35f };
        }
        /// Les os, à cet endroit de la foulée. `elan` : 0 arrêté, 1 à fond. `tete` : l'angle dont elle se lève.
        public void Poser(List<NxVPose> l, float foulee, float elan, float tete) { for (int i = 0; i < Repos.Length; i++) l.Add(Os(i, foulee, elan, tete)); }
        unsafe NxVPose Os(int i, float foulee, float elan, float tete) {
            float a = 0, s = Mathf.Sin(foulee * Mathf.PI * 2) * 38 * elan; int n = Repos.Length - Jambes; if (i >= Jambes) { int k = i - Jambes; a = (n == 4 ? k == 0 || k == 3 : k == 0) ? s : -s; } else if (Jambes == 4 && i >= 2) a = i == 2 ? -s : s; else if (i == 1) a = tete;
            var o = new NxVPose(); var p = Repos[i]; if (i < 2) p.y += Mathf.Abs(Mathf.Cos(foulee * Mathf.PI * 2)) * 0.03f * elan * Pas; Repere.V(p, o.p); Repere.Q(Quaternion.Euler(a, 0, 0), o.q); return o;
        }
    }

    /// Les masses du décor (roches, bâtiments abandonnés) : on demande au monde « y a-t-il quelque chose ici ? », case par case, et on taille notre propre pierre autour de la réponse.
    public sealed class Relief {
        readonly Dictionary<long, Color> _c = new Dictionary<long, Color>(); public readonly float Case; public int Cases { get { return _c.Count; } }
        public Relief(float cote) { Case = cote; }
        static long K(int x, int y, int z) { return ((long)(x + 100000) << 42) | ((long)(y + 100000) << 21) | (long)(uint)(z + 100000); }
        public void Mettre(int x, int y, int z, Color c) { _c[K(x, y, z)] = c; }
        public bool Plein(int x, int y, int z) { return _c.ContainsKey(K(x, y, z)); }
        static readonly int[,] V = { { 1, 0, 0 }, { -1, 0, 0 }, { 0, 1, 0 }, { 0, -1, 0 }, { 0, 0, 1 }, { 0, 0, -1 } };
        /// Le coin commun à huit cases, tiré vers le milieu de ce qui est plein : les marches deviennent des pentes.
        Vector3 Coin(int x, int y, int z) {
            var s = Vector3.zero; int n = 0; Func<int, int, int, bool> p = (i, j, k) => Plein(x - 1 + i, y - 1 + j, z - 1 + k);
            for (int a = 0; a < 2; a++) for (int b = 0; b < 2; b++) { if (p(0, a, b) != p(1, a, b)) { s += new Vector3(0, a - 0.5f, b - 0.5f); n++; } if (p(a, 0, b) != p(a, 1, b)) { s += new Vector3(a - 0.5f, 0, b - 0.5f); n++; } if (p(a, b, 0) != p(a, b, 1)) { s += new Vector3(a - 0.5f, b - 0.5f, 0); n++; } }
            return (new Vector3(x, y, z) + (n > 0 ? s / n : Vector3.zero)) * Case;
        }
        /// Les mêmes masses en boîtes droites, pour les murs : des piles de cases, puis des rangées de piles pareilles.
        public List<Bounds> Boites() {
            var r = new List<Bounds>(); var piles = new Dictionary<Vector3Int, int>(); foreach (var c in _c.Keys) { int x = (int)(c >> 42) - 100000, y = (int)(c >> 21 & 0x1fffff) - 100000, z = (int)(c & 0x1fffff) - 100000; if (Plein(x, y - 1, z)) continue; int h = 1; while (Plein(x, y + h, z)) h++; piles[new Vector3Int(x, y, z)] = h; }
            foreach (var p in piles.Keys.ToList()) { int h; if (!piles.TryGetValue(p, out h) || h <= 0) continue; int g; if (piles.TryGetValue(p + Vector3Int.left, out g) && g == h) continue; int l = 1; while (piles.TryGetValue(p + Vector3Int.right * l, out g) && g == h) { piles[p + Vector3Int.right * l] = -1; l++; } var b = new Bounds(); b.SetMinMax(new Vector3(p.x, p.y, p.z) * Case, new Vector3(p.x + l, p.y + h, p.z + 1) * Case); r.Add(b); } return r;
        }
        /// Par morceaux : les cases dont le quotient par `cote` est le même vont ensemble.
        public IEnumerable<KeyValuePair<Vector3, Dessin>> Tailler(int cote) {
            var lots = new Dictionary<Vector3Int, List<KeyValuePair<Vector3Int, Color>>>(); foreach (var c in _c) { var q = new Vector3Int((int)(c.Key >> 42) - 100000, (int)(c.Key >> 21 & 0x1fffff) - 100000, (int)(c.Key & 0x1fffff) - 100000); var k = new Vector3Int(Mathf.FloorToInt((float)q.x / cote), 0, Mathf.FloorToInt((float)q.z / cote)); List<KeyValuePair<Vector3Int, Color>> l; if (!lots.TryGetValue(k, out l)) lots[k] = l = new List<KeyValuePair<Vector3Int, Color>>(); l.Add(new KeyValuePair<Vector3Int, Color>(q, c.Value)); }
            foreach (var lot in lots) { var o = new Vector3(lot.Key.x * cote, 0, lot.Key.z * cote) * Case; var d = new Dessin(); foreach (var x in lot.Value) { var q = x.Key; for (int f = 0; f < 6; f++) { int i = V[f, 0], j = V[f, 1], k = V[f, 2]; if (Plein(q.x + i, q.y + j, q.z + k)) continue;
                        var n = new Vector3Int(i, j, k); var u = new Vector3Int(Math.Abs(j), Math.Abs(k), Math.Abs(i)); var w = new Vector3Int(Math.Abs(k), Math.Abs(i), Math.Abs(j)); var b = q + new Vector3Int(Math.Max(i, 0), Math.Max(j, 0), Math.Max(k, 0)); Func<Vector3Int, Vector3> co = p => Coin(p.x, p.y, p.z) - o;
                        d.T(x.Value * (0.93f + 0.14f * Mathf.Repeat(Mathf.Sin(q.x * 12.9f + q.y * 4.1f + q.z * 78.2f) * 437.5f, 1))); d.Quad(co(b), co(b + u), co(b + u + w), co(b + w), n); } }
                if (d.Points.Count > 0) yield return new KeyValuePair<Vector3, Dessin>(o, d); }
        }
    }
}
