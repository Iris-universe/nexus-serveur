// GameObject → Nexus → Porte : posée au sol, au milieu de ce que l'on regarde, tournée vers nous.
using UnityEditor;
using UnityEngine;

namespace Iris.Nexus {
    static class Menu {
        [MenuItem("GameObject/Nexus/Porte", false, 10)]
        static void Porte(MenuCommand m) {
            var o = new GameObject("Porte du nexus"); o.AddComponent<NexusPorte>(); GameObjectUtility.SetParentAndAlign(o, m.context as GameObject);
            var v = SceneView.lastActiveSceneView; if (m.context == null && v != null) {
                RaycastHit t; var c = v.camera.transform; var p = v.pivot; if (Physics.Raycast(c.position, c.forward, out t, 500f)) p = t.point; if (Physics.Raycast(p + Vector3.up * 2f, Vector3.down, out t, 50f)) p = t.point;
                var d = c.position - p; d.y = 0; o.transform.position = p; if (d.sqrMagnitude > 0.01f) o.transform.rotation = Quaternion.LookRotation(d);
            }
            Undo.RegisterCreatedObjectUndo(o, "Porte du nexus"); Selection.activeGameObject = o;
        }
    }
}
