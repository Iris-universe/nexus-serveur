// Juste assez de JSON pour parler au cœur : des dictionnaires, des listes, des textes, des nombres. Aucun paquet demandé au jeu.
using System.Collections.Generic;
using System.Globalization;
using System.Text;

namespace Iris.Nexus {
    public static class Json {
        public static object Lire(string s) { int i = 0; try { return Valeur(s, ref i, 0); } catch (System.Exception) { return null; } }
        public static object Champ(object o, string k) { var d = o as Dictionary<string, object>; object r; return d != null && d.TryGetValue(k, out r) ? r : null; }
        public static string Texte(object o, string k) { var v = Champ(o, k); return v == null ? "" : v is double ? ((double)v).ToString(CultureInfo.InvariantCulture) : v.ToString(); }
        public static double Nombre(object o, string k, double d = 0) { var v = Champ(o, k); return v is double ? (double)v : d; }
        public static bool Vrai(object o, string k) { var v = Champ(o, k); return v is bool && (bool)v; }
        public static List<object> Liste(object o, string k) { return Champ(o, k) as List<object> ?? new List<object>(); }
        static void Blancs(string s, ref int i) { while (i < s.Length && char.IsWhiteSpace(s[i])) i++; }
        static object Valeur(string s, ref int i, int p) {
            if (p > 32) throw new System.FormatException(); Blancs(s, ref i);
            switch (s[i]) {
                case '{': { var d = new Dictionary<string, object>(); i++; Blancs(s, ref i); while (s[i] != '}') { Blancs(s, ref i); var k = Mot(s, ref i); Blancs(s, ref i); if (s[i++] != ':') throw new System.FormatException(); d[k] = Valeur(s, ref i, p + 1); Blancs(s, ref i); if (s[i] == ',') i++; else if (s[i] != '}') throw new System.FormatException(); } i++; return d; }
                case '[': { var l = new List<object>(); i++; Blancs(s, ref i); while (s[i] != ']') { l.Add(Valeur(s, ref i, p + 1)); Blancs(s, ref i); if (s[i] == ',') i++; else if (s[i] != ']') throw new System.FormatException(); } i++; return l; }
                case '"': return Mot(s, ref i);
                case 't': i += 4; return true; case 'f': i += 5; return false; case 'n': i += 4; return null;
            }
            int a = i; while (i < s.Length && "+-.eE0123456789".IndexOf(s[i]) >= 0) i++; return double.Parse(s.Substring(a, i - a), CultureInfo.InvariantCulture);
        }
        static string Mot(string s, ref int i) {
            if (s[i++] != '"') throw new System.FormatException(); var b = new StringBuilder();
            while (s[i] != '"') { if (s[i] != '\\') { b.Append(s[i++]); continue; } i++; char c = s[i++]; if (c == 'u') { b.Append((char)int.Parse(s.Substring(i, 4), NumberStyles.HexNumber)); i += 4; } else b.Append(c == 'n' ? '\n' : c == 't' ? '\t' : c == 'r' ? '\r' : c == 'b' ? '\b' : c == 'f' ? '\f' : c); } i++; return b.ToString();
        }
        public static string Dire(string s) { var b = new StringBuilder("\""); foreach (var c in s ?? "") { if (c == '"' || c == '\\') b.Append('\\').Append(c); else if (c < 32) b.Append("\\u").Append(((int)c).ToString("x4")); else b.Append(c); } return b.Append('"').ToString(); }
        public static string Dire(double x) { return double.IsNaN(x) || double.IsInfinity(x) ? "0" : x.ToString("R", CultureInfo.InvariantCulture); }
    }
}
