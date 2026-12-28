// Le cœur du nexus (pont/nexus_pont.h) vu de C#. Rien d'Unity ici : ce fichier et Json.cs servent aussi à un autre moteur en C# (Stride, MonoGame…).
// Mètres, Y en haut, main droite : le repère du cœur. Celui d'Unity est réglé dans Repere.cs, nulle part ailleurs.
using System;
using System.Collections.Generic;
using System.Runtime.InteropServices;
using System.Text;

namespace Iris.Nexus {
    [StructLayout(LayoutKind.Sequential)] public unsafe struct NxSommet { public fixed float p[3]; public fixed float n[3]; public fixed float uv[2]; public fixed float c[4]; public fixed float cases[4]; }
    [StructLayout(LayoutKind.Sequential)] public unsafe struct NxMatiere { public fixed float couleur[4]; public fixed float lueur[3]; public float metal, rugueux, seuil, v_par_m; public int image; public byte fondu, double_face, nu, ciel; }
    [StructLayout(LayoutKind.Sequential)] public struct NxPart { public uint debut, n, matiere; }
    [StructLayout(LayoutKind.Sequential)] public unsafe struct NxForme { public uint morceaux, niveaux; public float* seuils; public uint n_matieres; public NxMatiere* matieres; public uint cases; public fixed float centre[3]; public float rayon; }
    [StructLayout(LayoutKind.Sequential)] public unsafe struct NxMaille { public NxSommet* sommets; public uint n; public uint* indices; public uint ni; public NxPart* parts; public uint np; }
    [StructLayout(LayoutKind.Sequential)] public unsafe struct NxImage { public uint l, h; public byte* rgba; public uint net, bord, n_suite; public float periode; }
    [StructLayout(LayoutKind.Sequential)] public unsafe struct NxSon { public uint hz, n; public short* ondes; }
    [StructLayout(LayoutKind.Sequential)] public unsafe struct NxMobile { public uint forme, morceau; public fixed float m[12]; public fixed float teinte[3]; public fixed float glisse[2]; }
    [StructLayout(LayoutKind.Sequential)] public unsafe struct NxDresse { public uint image, drapeaux; public fixed float ou[3]; public float lum; public fixed float cadre[4]; public fixed float uv[4]; }
    [StructLayout(LayoutKind.Sequential)] public unsafe struct NxCalque { public int image; public fixed float cadre[4]; public fixed float uv[4]; public fixed float couleur[4]; }
    [StructLayout(LayoutKind.Sequential)] public unsafe struct NxBruit { public uint son, dans_la_tete; public fixed float p[3]; public float volume, portee; }
    [StructLayout(LayoutKind.Sequential)] public unsafe struct NxLumiere { public fixed float p[3]; public fixed float couleur[3]; public float force, portee; public uint h, soleil; }
    [StructLayout(LayoutKind.Sequential)] public unsafe struct NxInfos { public uint formes, images, sons, jeu; public fixed double porte[3]; public double yaw; public fixed float haut[3]; public fixed float horizon[3]; public fixed float bas[3]; public int ciel_image; public float ciel_tours, ciel_milieu, ciel_hauteur; public fixed float brume[3]; public float brume_debut, brume_fin; public fixed float penombre[3]; public float hauteur, marche, course; }
    [StructLayout(LayoutKind.Sequential)] public unsafe struct NxVMatiere { public fixed float couleur[4]; public fixed float lueur[3]; public float metal, rugueux, seuil; public int image; public byte fondu, double_face, nu, rien; }
    [StructLayout(LayoutKind.Sequential)] public unsafe struct NxVOs { public int parent; public fixed float p[3]; public fixed float q[4]; public fixed float e[3]; public fixed float inverse[12]; }
    [StructLayout(LayoutKind.Sequential)] public unsafe struct NxVForme { public NxSommet* sommets; public uint n; public uint* indices; public uint ni; public NxPart* parts; public uint np; public NxVMatiere* matieres; public uint nm; public NxVOs* os; public uint nos; public ushort* liens; public float* poids; }
    [StructLayout(LayoutKind.Sequential)] public unsafe struct NxVChose { public ushort id, drapeaux; public uint forme; public fixed float p[3]; public fixed float q[4]; public fixed float e[3]; public fixed float bas[3]; public fixed float haut[3]; public uint os, n_os; }
    [StructLayout(LayoutKind.Sequential)] public unsafe struct NxVPose { public fixed float p[3]; public fixed float q[4]; }
    [StructLayout(LayoutKind.Sequential)] public unsafe struct NxVLumiere { public fixed float p[3]; public fixed float couleur[3]; public float force, portee; public uint soleil; }
    [StructLayout(LayoutKind.Sequential)] public unsafe struct NxVVisiteur { public uint id; public fixed float p[3]; public fixed float v[3]; public float lacet; public uint allure, boutons; }

    /// Les fonctions, telles quelles. Toutes se prennent sur le fil du jeu ; aucune n'attend le réseau.
    public static unsafe class Nx {
        const string L = "nexus_pont"; const CallingConvention C = CallingConvention.Cdecl;
        [DllImport(L, CallingConvention = C)] public static extern IntPtr nx_monde_ouvrir(byte[] dossier, byte[] options);
        [DllImport(L, CallingConvention = C)] public static extern void nx_monde_fermer(IntPtr m);
        [DllImport(L, CallingConvention = C)] public static extern IntPtr nx_monde_univers(IntPtr m);
        [DllImport(L, CallingConvention = C)] public static extern void nx_monde_inviter(IntPtr m, byte[] code);
        [DllImport(L, CallingConvention = C)] public static extern IntPtr nx_visite_ouvrir(IntPtr m, byte[] entree);
        [DllImport(L, CallingConvention = C)] public static extern void nx_visite_fermer(IntPtr v);
        [DllImport(L, CallingConvention = C)] public static extern int nx_visite_tour(IntPtr v);
        [DllImport(L, CallingConvention = C)] public static extern IntPtr nx_visite_souci(IntPtr v);
        [DllImport(L, CallingConvention = C)] public static extern IntPtr nx_visite_nom(IntPtr v);
        [DllImport(L, CallingConvention = C)] public static extern uint nx_visite_lieu(IntPtr v);
        [DllImport(L, CallingConvention = C)] public static extern byte nx_visite_infos(IntPtr v, NxInfos* i);
        [DllImport(L, CallingConvention = C)] public static extern byte nx_forme(IntPtr v, uint i, NxForme* f);
        [DllImport(L, CallingConvention = C)] public static extern byte nx_maille(IntPtr v, uint i, uint morceau, uint niveau, NxMaille* m);
        [DllImport(L, CallingConvention = C)] public static extern byte nx_image(IntPtr v, uint i, NxImage* m);
        [DllImport(L, CallingConvention = C)] public static extern uint nx_image_en_ce_moment(IntPtr v, uint i);
        [DllImport(L, CallingConvention = C)] public static extern byte nx_son(IntPtr v, uint i, NxSon* s);
        [DllImport(L, CallingConvention = C)] public static extern NxMatiere* nx_morceaux_matieres(IntPtr v, uint* n);
        [DllImport(L, CallingConvention = C)] public static extern uint* nx_morceaux(IntPtr v, uint* n);
        [DllImport(L, CallingConvention = C)] public static extern byte nx_morceau(IntPtr v, uint id, NxMaille* m, double* origine);
        [DllImport(L, CallingConvention = C)] public static extern NxMobile* nx_fixes(IntPtr v, uint* n);
        [DllImport(L, CallingConvention = C)] public static extern NxMobile* nx_mobiles(IntPtr v, uint* n);
        [DllImport(L, CallingConvention = C)] public static extern NxDresse* nx_dresses(IntPtr v, double* oeil, uint* n);
        [DllImport(L, CallingConvention = C)] public static extern NxCalque* nx_calques(IntPtr v, uint* n);
        [DllImport(L, CallingConvention = C)] public static extern NxBruit* nx_bruits(IntPtr v, uint* n);
        [DllImport(L, CallingConvention = C)] public static extern NxLumiere* nx_lumieres(IntPtr v, uint* n);
        [DllImport(L, CallingConvention = C)] public static extern float* nx_horloges(IntPtr v, uint* n);
        [DllImport(L, CallingConvention = C)] public static extern float nx_clair(IntPtr v);
        [DllImport(L, CallingConvention = C)] public static extern void nx_entrer(IntPtr v, double* p, double* elan, float lacet);
        [DllImport(L, CallingConvention = C)] public static extern void nx_sortir(IntPtr v);
        [DllImport(L, CallingConvention = C)] public static extern void nx_marcher(IntPtr v, float avance, float cote, byte boutons, float lacet);
        [DllImport(L, CallingConvention = C)] public static extern void nx_pieds(IntPtr v, double* r);
        [DllImport(L, CallingConvention = C)] public static extern byte nx_regard(IntPtr v, float* lacet);
        [DllImport(L, CallingConvention = C)] public static extern IntPtr nx_cible(IntPtr v, double* oeil, double* regard, byte agir);
        [DllImport(L, CallingConvention = C)] public static extern IntPtr nx_menu(IntPtr v);
        [DllImport(L, CallingConvention = C)] public static extern void nx_bouton(IntPtr v, byte[] menu, byte[] bouton);
        [DllImport(L, CallingConvention = C)] public static extern void nx_main(IntPtr v, double* regard, byte quoi);
        [DllImport(L, CallingConvention = C)] public static extern void nx_mesures(IntPtr v, double* r);
        [DllImport(L, CallingConvention = C)] public static extern IntPtr nx_vivant_creer(IntPtr m, byte[] options);
        [DllImport(L, CallingConvention = C)] public static extern int nx_vivant_image(IntPtr v, uint l, uint h, byte* rgba);
        [DllImport(L, CallingConvention = C)] public static extern int nx_vivant_forme(IntPtr v, NxVForme* f);
        [DllImport(L, CallingConvention = C)] public static extern byte nx_vivant_fixe(IntPtr v, uint forme, float* m);
        [DllImport(L, CallingConvention = C)] public static extern void nx_vivant_murs(IntPtr v, float* t, uint n);
        [DllImport(L, CallingConvention = C)] public static extern void nx_vivant_boites(IntPtr v, float* b, uint n);
        [DllImport(L, CallingConvention = C)] public static extern void nx_vivant_lumiere(IntPtr v, NxVLumiere* l);
        [DllImport(L, CallingConvention = C)] public static extern int nx_vivant_son(IntPtr v, uint hz, short* ondes, uint n);
        [DllImport(L, CallingConvention = C)] public static extern void nx_vivant_cible(IntPtr v, byte[] id, float* p, float r, byte[] mot);
        [DllImport(L, CallingConvention = C)] public static extern byte nx_vivant_ouvrir(IntPtr v);
        [DllImport(L, CallingConvention = C)] public static extern IntPtr nx_vivant_etat(IntPtr v);
        [DllImport(L, CallingConvention = C)] public static extern void nx_vivant_fermer(IntPtr v);
        [DllImport(L, CallingConvention = C)] public static extern void nx_vivant_choses(IntPtr v, NxVChose* l, uint n, NxVPose* os, uint n_os);
        [DllImport(L, CallingConvention = C)] public static extern void nx_vivant_bruit(IntPtr v, uint son, float* p, float volume, float portee);
        [DllImport(L, CallingConvention = C)] public static extern NxVVisiteur* nx_vivant_venus(IntPtr v, uint* n);
        [DllImport(L, CallingConvention = C)] public static extern IntPtr nx_vivant_geste(IntPtr v);
        [DllImport(L, CallingConvention = C)] public static extern void nx_vivant_placer(IntPtr v, uint qui, float* p, float lacet);
        [DllImport(L, CallingConvention = C)] public static extern void nx_vivant_dire(IntPtr v, uint qui, byte[] json);

        public static byte[] T(string s) { return Encoding.UTF8.GetBytes((s ?? "").Replace("\0", "") + "\0"); }
        public static string S(IntPtr p) { if (p == IntPtr.Zero) return ""; int n = 0; var b = (byte*)p; while (b[n] != 0) n++; var r = new byte[n]; Marshal.Copy(p, r, 0, n); return Encoding.UTF8.GetString(r); }
    }

    /// Notre place dans le multivers : la clé, la liaison, les invitations. Une seule par jeu.
    public static class Coeur {
        static IntPtr _m; static string _dossier = "";
        /// Pour un banc d'essai : rien ne sort de la machine.
        public static bool Seul = Environment.GetEnvironmentVariable("NEXUS_SEUL") == "1";
        public static string Souci = "";
        public static IntPtr Monde { get { return _m; } }
        public static bool Ouvrir(string dossier) {
            if (_m != IntPtr.Zero) return true;
            var d = Environment.GetEnvironmentVariable("NEXUS_DOSSIER"); _dossier = string.IsNullOrEmpty(d) ? dossier : d;
            try { _m = Nx.nx_monde_ouvrir(Nx.T(_dossier), Nx.T("{\"seul\":" + (Seul ? "true" : "false") + "}")); }
            catch (DllNotFoundException e) { Souci = "la bibliothèque nexus_pont manque pour ce système : " + e.Message; } catch (EntryPointNotFoundException e) { Souci = "nexus_pont n'est pas de la même version : " + e.Message; }
            return _m != IntPtr.Zero;
        }
        public static void Fermer() { if (_m != IntPtr.Zero) { Nx.nx_monde_fermer(_m); _m = IntPtr.Zero; } }
        public struct Univers { public string Cle, Nom, Entree; }
        /// Où l'on peut aller en ce moment.
        public static List<Univers> Ouverts() {
            var l = new List<Univers>(); if (_m == IntPtr.Zero) return l; var j = Json.Lire(Nx.S(Nx.nx_monde_univers(_m)));
            foreach (var u in Json.Liste(j, "univers")) l.Add(new Univers { Cle = Json.Texte(u, "cle"), Nom = Json.Texte(u, "nom"), Entree = Json.Texte(u, "entree") }); return l;
        }
        public static string Avis() { return _m == IntPtr.Zero ? Souci : Json.Texte(Json.Lire(Nx.S(Nx.nx_monde_univers(_m))), "avis"); }
        static string _demande = "";
        public static void Inviter(string code) { if (_m != IntPtr.Zero && code != _demande) { _demande = code; Nx.nx_monde_inviter(_m, Nx.T(code)); } }
        /// Un nom, une adresse « scene: » ou une invitation → ce que nx_visite_ouvrir comprend. Vide : pas encore trouvé.
        public static string Chercher(string ou) {
            ou = (ou ?? "").Trim(); if (ou == "" || ou.StartsWith("scene:")) return ou;
            foreach (var u in Ouverts()) if (string.Equals(u.Nom, ou, StringComparison.OrdinalIgnoreCase) || ou.StartsWith("nexus-") && u.Cle.Length > 0 && ou.Substring(6).StartsWith(u.Cle)) return u.Entree;
            if (ou.StartsWith("nexus-")) Inviter(ou); return "";
        }
    }
}
