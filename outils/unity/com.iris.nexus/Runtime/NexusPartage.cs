using UnityEngine;

namespace Iris.Nexus {
    /// Facultatif, sur un objet : ce que les visiteurs en voient et en font. Vaut aussi pour ses enfants.
    [AddComponentMenu("Nexus/Partage")]
    public sealed class NexusPartage : MonoBehaviour {
        [Tooltip("Jamais montré aux visiteurs.")] public bool prive;
        [Tooltip("Il bouge, même si rien ne l'annonce.")] public bool bouge;
        [Tooltip("Un visiteur peut s'en servir.")] public bool onPeutSenServir;
        public string mot = "Utiliser"; public float portee = 0.8f;
        [Tooltip("Un visiteur s'en est servi.")] public EvenementVisiteur servi = new EvenementVisiteur();
    }
}
