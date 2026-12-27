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
#ifdef __cplusplus
}
#endif
