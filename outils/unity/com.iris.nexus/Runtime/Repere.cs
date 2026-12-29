// Du repère du cœur (main droite) à celui d'Unity (main gauche) : Z change de signe, et les faces tournent dans l'autre sens. Seul endroit où c'est dit.
using UnityEngine;

namespace Iris.Nexus {
    public static unsafe class Repere {
        public static Vector3 V(float* p) { return new Vector3(p[0], p[1], -p[2]); }
        public static Vector3 V(double* p) { return new Vector3((float)p[0], (float)p[1], -(float)p[2]); }
        public static void V(Vector3 v, float* p) { p[0] = v.x; p[1] = v.y; p[2] = -v.z; }
        public static void V(Vector3 v, double* p) { p[0] = v.x; p[1] = v.y; p[2] = -v.z; }
        public static void Q(Quaternion q, float* p) { p[0] = -q.x; p[1] = -q.y; p[2] = q.z; p[3] = q.w; }
        /// Trois lignes de quatre.
        public static Matrix4x4 M(float* m) { var r = Matrix4x4.identity; r.m00 = m[0]; r.m01 = m[1]; r.m02 = -m[2]; r.m03 = m[3]; r.m10 = m[4]; r.m11 = m[5]; r.m12 = -m[6]; r.m13 = m[7]; r.m20 = -m[8]; r.m21 = -m[9]; r.m22 = m[10]; r.m23 = -m[11]; return r; }
        public static void M(Matrix4x4 r, float* m) { m[0] = r.m00; m[1] = r.m01; m[2] = -r.m02; m[3] = r.m03; m[4] = r.m10; m[5] = r.m11; m[6] = -r.m12; m[7] = r.m13; m[8] = -r.m20; m[9] = -r.m21; m[10] = r.m22; m[11] = -r.m23; }
        /// Le lacet du cœur (radians) ↔ l'angle Y d'Unity (degrés).
        public static float Angle(float lacet) { return lacet * Mathf.Rad2Deg + 180f; }
        public static float Lacet(float angle) { return (angle - 180f) * Mathf.Deg2Rad; }
    }
}
