// nexus_pont.h — le nexus dans un autre jeu (pont/src/lib.rs). Tout se prend sur le fil du jeu ; rien n'attend le réseau.
// Mètres, secondes, Y vers le haut, main droite. lacet : radians, 0 = vers +Z, en tournant vers −X. Les textes sont en UTF-8 et ne durent que jusqu'à l'appel suivant.
#pragma once
#include <stdint.h>
#ifdef __cplusplus
extern "C" {
#endif
typedef struct NxMonde NxMonde; typedef struct NxVisite NxVisite; typedef struct NxAccueil NxAccueil;
typedef struct { float p[3], n[3], uv[2], c[4], cases[4]; } NxSommet;                 // cases : horloges (monte, ancre de l'image, lumière, visible), 0 = aucune
typedef struct { float couleur[4], lueur[3], metal, rugueux, seuil, v_par_m; int32_t image; uint8_t fondu, double_face, nu, ciel; } NxMatiere;
typedef struct { uint32_t debut, n, matiere; } NxPart;
typedef struct { uint32_t morceaux, niveaux; const float* seuils; uint32_t n_matieres; const NxMatiere* matieres; uint32_t cases; float centre[3], rayon; } NxForme;
typedef struct { const NxSommet* sommets; uint32_t n; const uint32_t* indices; uint32_t ni; const NxPart* parts; uint32_t np; } NxMaille;
typedef struct { uint32_t l, h; const uint8_t* rgba; uint32_t net, bord, n_suite; float periode; } NxImage;
typedef struct { uint32_t hz, n; const int16_t* ondes; } NxSon;
typedef struct { uint32_t forme, morceau; float m[12], teinte[3], glisse[2]; } NxMobile;  // m : trois lignes de quatre
typedef struct { uint32_t image, drapeaux; float ou[3], lum, cadre[4], uv[4]; } NxDresse; // cadre : gauche, bas, droite, haut (m)
typedef struct { int32_t image; float cadre[4], uv[4], couleur[4]; } NxCalque;            // en parts de la hauteur de l'écran, x = 0 au milieu
typedef struct { uint32_t son, dans_la_tete; float p[3], volume, portee; } NxBruit;
typedef struct { float p[3], couleur[3], force, portee; uint32_t h, soleil; } NxLumiere;  // soleil : p est sa direction
typedef struct { uint32_t formes, images, sons, jeu; double porte[3], yaw /* le sens où l'on entre, degrés */; float haut[3], horizon[3], bas[3]; int32_t ciel_image; float ciel_tours, ciel_milieu, ciel_hauteur, brume[3], brume_debut, brume_fin, penombre[3], hauteur, marche, course; } NxInfos;

typedef struct { char nom[136]; float m[12], taille[3]; } NxRessource;                   // une chose nommée dans un jeu : le milieu de sa base en m, sa taille

NxMonde* nx_monde_ouvrir(const char* dossier, const char* options_json); void nx_monde_fermer(NxMonde*);
const char* nx_monde_univers(NxMonde*); void nx_monde_inviter(NxMonde*, const char* code);

NxVisite* nx_visite_ouvrir(NxMonde*, const char* entree); void nx_visite_fermer(NxVisite*);
int32_t nx_visite_tour(NxVisite*);                                                        // 0 arrive, 1 là, 2 rompue
const char* nx_visite_souci(NxVisite*); const char* nx_visite_nom(NxVisite*); float nx_visite_avancement(NxVisite*); uint32_t nx_visite_lieu(NxVisite*);
bool nx_visite_infos(NxVisite*, NxInfos*); bool nx_forme(NxVisite*, uint32_t i, NxForme*); bool nx_maille(NxVisite*, uint32_t i, uint32_t morceau, uint32_t niveau, NxMaille*);
bool nx_image(NxVisite*, uint32_t i, NxImage*); uint32_t nx_image_en_ce_moment(NxVisite*, uint32_t i); bool nx_son(NxVisite*, uint32_t i, NxSon*);
// un monde de blocs (docs/MONDES.md) : n = 0, ce n'en est pas un. nx_morceaux : ceux qui ont changé depuis l'appel d'avant ; nx_morceau : faux, il n'y a plus rien là ; ses places partent de origine (m). Bon jusqu'au nx_visite_tour suivant.
const NxMatiere* nx_morceaux_matieres(NxVisite*, uint32_t* n); const uint32_t* nx_morceaux(NxVisite*, uint32_t* n); bool nx_morceau(NxVisite*, uint32_t id, NxMaille*, double origine[3]);
const NxRessource* nx_ressources(NxVisite*, uint32_t* n); void nx_avoir(NxVisite*, const char* nom); // qui l'a pour de vrai le dit AVANT nx_fixes : la forme fournie se cache
const NxMobile* nx_fixes(NxVisite*, uint32_t* n); const NxMobile* nx_mobiles(NxVisite*, uint32_t* n); const NxDresse* nx_dresses(NxVisite*, const double oeil[3], uint32_t* n);
const NxCalque* nx_calques(NxVisite*, uint32_t* n); const NxBruit* nx_bruits(NxVisite*, uint32_t* n); const NxLumiere* nx_lumieres(NxVisite*, uint32_t* n); const float* nx_horloges(NxVisite*, uint32_t* n); float nx_clair(NxVisite*);
void nx_entrer(NxVisite*, const double p[3], const double elan[3], float lacet); void nx_sortir(NxVisite*);
void nx_marcher(NxVisite*, float avance, float cote, uint8_t boutons, float lacet); void nx_impulsion(NxVisite*, uint8_t boutons);
void nx_pieds(NxVisite*, double r[4]); bool nx_regard(NxVisite*, float* lacet);
const char* nx_cible(NxVisite*, const double oeil[3], const double regard[3], bool agir); const char* nx_menu(NxVisite*); void nx_bouton(NxVisite*, const char* menu, const char* bouton);
void nx_main(NxVisite*, const double regard[3], uint8_t quoi); // dans un monde de blocs : 0 ouvrir, 1 casser, 2 poser ; l'univers dit ce qui est permis
const float (*nx_autres(NxVisite*, uint32_t* n))[5]; void nx_mesures(NxVisite*, double r[3]);

// ---- accueillir : notre partie devient un univers (accueil.rs) ----
typedef struct { uint8_t genre; uint8_t marche; uint16_t id; float p[3], q[4], taille[3], couleur[3]; uint32_t modele; } NxCorps; // une chose de chez nous : p, le milieu de sa base ; taille x, y (haut), z (m) ; id ≠ 0 : elle a son horloge ; modele : rang à partir de 1 dans « modeles », 0 = aucun
// genre : 0 bloc, 1 machine, 2 four, 3 foreuse, 4 générateur, 5 coffre, 6 tapis (va vers son +Z), 7 tuyau, 8 poteau, 9 rampe (monte vers son +Z), 10 détail qu'on traverse
typedef struct { uint32_t id; float p[3], lacet; uint32_t allure; } NxVenu;
NxAccueil* nx_accueil_ouvrir(NxMonde*, const char* options_json, const NxCorps* l, uint32_t n, const float* sol, uint32_t cotes); // {nom, id, invitation, nouveau_code, gestes:["machines"], noms:{id:nom}, modeles:[« satisfactory/Classe »…], seul} ; repère : notre porte en 0, on y entre vers +Z ; sol : cotes × cotes hauteurs, un point par mètre, rangées par z puis x, NaN = rien
void nx_accueil_fermer(NxAccueil*); const char* nx_accueil_etat(NxAccueil*);
void nx_accueil_hote(NxAccueil*, const float p[3], float lacet, uint32_t allure, bool la); void nx_accueil_marche(NxAccueil*, uint16_t id, float allure);
const NxVenu* nx_accueil_venus(NxAccueil*, uint32_t* n); const char* nx_accueil_geste(NxAccueil*); void nx_accueil_permettre(NxAccueil*, const char* gestes_json);
// ---- héberger en direct : un jeu en marche (vivant.rs) ; docs/MOTEURS.md dit ce que la couche d'un moteur doit fournir ----
// L'ordre : créer ; images, formes, fixes, murs, lumières, sons, cibles ; ouvrir ; puis à chaque image nx_vivant_choses, et lire venus et gestes. Repère du moteur, en mètres : le décalage vers la porte se fait ici.
typedef struct NxVivant NxVivant;
typedef struct { float couleur[4], lueur[3], metal, rugueux, seuil; int32_t image; uint8_t fondu, double_face, nu, rien; } NxVMatiere;   // couleurs linéaires ; image : nx_vivant_image, −1 aucune
typedef struct { int32_t parent; float p[3], q[4], e[3], inverse[12]; } NxVOs;                                                        // au repos, par rapport à son parent (−1 : aucun)
typedef struct { const NxSommet* sommets; uint32_t n; const uint32_t* indices; uint32_t ni; const NxPart* parts; uint32_t np; const NxVMatiere* matieres; uint32_t nm; const NxVOs* os; uint32_t nos; const uint16_t* liens; const float* poids; } NxVForme; // faces : sens anti-horaire vu de devant ; liens, poids : quatre par point
typedef struct { uint16_t id, drapeaux; uint32_t forme; float p[3], q[4], e[3], bas[3], haut[3]; uint32_t os, n_os; } NxVChose;        // drapeaux : 1 solide (bas, haut : sa boîte autour de p, axes du monde), 2 déplacée d'un coup
typedef struct { float p[3], q[4]; } NxVPose;
typedef struct { float p[3], couleur[3], force, portee; uint32_t soleil; } NxVLumiere;                                                 // soleil : p est sa direction
typedef struct { uint32_t id; float p[3], v[3], lacet; uint32_t allure /* 0 arrêt, 1 marche, 2 en l'air */, boutons /* 1 saut, 2 course, 4 agir */; } NxVVisiteur;
NxVivant* nx_vivant_creer(NxMonde*, const char* options_json); // {nom, id, invitation, nouveau_code, seul, porte:[x,y,z], yaw (le côté où l'on se tient), ciel:{haut, horizon, bas, image: rang de nx_vivant_image, un tour complet, tours, milieu, hauteur}, brouillard, voyageur:{marche, course, saut, gravite, hauteur, largeur, oeil, marche_haute}}
int32_t nx_vivant_image(NxVivant*, uint32_t l, uint32_t h, const uint8_t* rgba); int32_t nx_vivant_forme(NxVivant*, const NxVForme*); // aussi pendant la partie ; −1 : refusée
bool nx_vivant_fixe(NxVivant*, uint32_t forme, const float m[12]); void nx_vivant_murs(NxVivant*, const float* triangles, uint32_t n); void nx_vivant_boites(NxVivant*, const float* boites /* six nombres : coin bas, coin haut */, uint32_t n); void nx_vivant_lumiere(NxVivant*, const NxVLumiere*);
int32_t nx_vivant_son(NxVivant*, uint32_t hz, const int16_t* ondes, uint32_t n); void nx_vivant_cible(NxVivant*, const char* id, const float p[3], float r, const char* mot);
bool nx_vivant_ouvrir(NxVivant*); const char* nx_vivant_etat(NxVivant*); void nx_vivant_fermer(NxVivant*); // {ouvert, invitation, nom, cle, port, souci, venus, formes, images, choses}
void nx_vivant_choses(NxVivant*, const NxVChose*, uint32_t n, const NxVPose* os, uint32_t n_os); void nx_vivant_bruit(NxVivant*, uint32_t son, const float p[3], float volume, float portee);
const NxVVisiteur* nx_vivant_venus(NxVivant*, uint32_t* n); const char* nx_vivant_geste(NxVivant*); // {quoi: regarde | entre | sort | agit | menu | tombe, qui, …}, nul : plus rien
void nx_vivant_placer(NxVivant*, uint32_t qui, const float p[3], float lacet); void nx_vivant_dire(NxVivant*, uint32_t qui, const char* json);
#ifdef __cplusplus
}
#endif
