// Le clavier et la souris, par l'ancien Input d'Unity ou par son InputSystem : un jeu n'a parfois que l'un des deux. Rien à régler, aucun paquet demandé.
using System;
using System.Collections.Generic;
using System.Reflection;
using UnityEngine;

namespace Iris.Nexus {
    public static class Touches {
        static int _ancien = -1; static Type _clavier, _sourisT; static readonly Dictionary<string, PropertyInfo> _p = new Dictionary<string, PropertyInfo>();
        static bool Ancien { get { if (_ancien < 0) { try { Input.GetKey(KeyCode.W); _ancien = 1; } catch (Exception) { _ancien = 0; } _clavier = Type.GetType("UnityEngine.InputSystem.Keyboard, Unity.InputSystem"); _sourisT = Type.GetType("UnityEngine.InputSystem.Mouse, Unity.InputSystem"); if (_clavier == null && _ancien == 0) Debug.LogWarning("nexus : aucun clavier lisible dans ce jeu"); } return _ancien == 1; } }
        static object Lire(object o, Type t, string n) { if (t == null) return null; PropertyInfo p; var k = t.Name + n; if (!_p.TryGetValue(k, out p)) _p[k] = p = t.GetProperty(n, BindingFlags.Public | BindingFlags.Instance | BindingFlags.Static | BindingFlags.FlattenHierarchy); return p == null ? null : p.GetValue(o, null); }
        static bool Nouveau(Type t, string touche, string quoi) { var c = Lire(null, t, "current"); if (c == null) return false; var b = Lire(c, t, touche); return b != null && (bool)Lire(b, b.GetType(), quoi); }
        static string Nom(KeyCode k) { switch (k) { case KeyCode.UpArrow: return "upArrowKey"; case KeyCode.DownArrow: return "downArrowKey"; case KeyCode.LeftArrow: return "leftArrowKey"; case KeyCode.RightArrow: return "rightArrowKey"; case KeyCode.LeftShift: return "leftShiftKey"; default: { var s = k.ToString(); return char.ToLowerInvariant(s[0]) + s.Substring(1) + "Key"; } } }
        public static bool Tenue(KeyCode k) { return Ancien ? Input.GetKey(k) : Nouveau(_clavier, Nom(k), "isPressed"); }
        public static bool Frappee(KeyCode k) { return Ancien ? Input.GetKeyDown(k) : Nouveau(_clavier, Nom(k), "wasPressedThisFrame"); }
        public static bool Clic(int b, bool frappe) { return Ancien ? (frappe ? Input.GetMouseButtonDown(b) : Input.GetMouseButton(b)) : Nouveau(_sourisT, b == 0 ? "leftButton" : "rightButton", frappe ? "wasPressedThisFrame" : "isPressed"); }
        /// En degrés.
        public static Vector2 Souris() {
            if (Ancien) { try { return new Vector2(Input.GetAxisRaw("Mouse X"), Input.GetAxisRaw("Mouse Y")) * 2f; } catch (Exception) { return Vector2.zero; } }
            var c = Lire(null, _sourisT, "current"); if (c == null) return Vector2.zero; var d = Lire(c, _sourisT, "delta"); var m = d.GetType().GetMethod("ReadValue", Type.EmptyTypes); return m == null ? Vector2.zero : (Vector2)m.Invoke(d, null) * 0.1f;
        }
        public static Vector2 Marche() { return new Vector2((Tenue(KeyCode.W) || Tenue(KeyCode.UpArrow) ? 1 : 0) - (Tenue(KeyCode.S) || Tenue(KeyCode.DownArrow) ? 1 : 0), (Tenue(KeyCode.D) || Tenue(KeyCode.RightArrow) ? 1 : 0) - (Tenue(KeyCode.A) || Tenue(KeyCode.LeftArrow) ? 1 : 0)); }
    }
}
