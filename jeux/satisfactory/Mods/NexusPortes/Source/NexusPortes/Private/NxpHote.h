// NxpHote — accueillir : ce qu'il y a autour de notre porte devient un univers où l'on peut venir.
// On ne lit que des places, des tailles et des genres ; les formes que le visiteur voit sont dans pont/src/accueil.rs. Rien du jeu ne part, rien n'est écrit dans la partie.
#pragma once
#include "CoreMinimal.h"
#include "GameFramework/Actor.h"
#include "nexus_pont.h"
class ANxpPorte; class UStaticMeshComponent;

/// Un bâtiment tel que CE jeu l'a déjà en mémoire. « satisfactory/Classe » seulement : jamais un chemin, rien n'est chargé ni lu sur le disque.
struct FNxpPiece { TWeakObjectPtr<class UStaticMesh> M; FTransform T; TArray<TWeakObjectPtr<class UMaterialInterface>> Mats; TArray<float> D; }; struct FNxpModele { TArray<FNxpPiece> P; FBox B = FBox(ForceInit); };
const FNxpModele& ModeleDe(UClass* C); const FNxpModele* ModeleNomme(const FString& Nom);

struct FNxpFaux { uint8 Genre; FTransform T; FBox B; bool bMarche; FString Nom; };   // le banc d'essai n'a pas les bâtiments du jeu

class FNxpHote
{
public:
	FNxpHote(UWorld* W, NxMonde* M, const FTransform& Porte, bool bTous, bool bMachines); ~FNxpHote();
	void Image(float Dt); void Regler(bool bNouveauTous, bool bNouveauMachines);
	bool Ouvert() const { return bOuvert; } int32 Venus() const { return Gens.Num(); }
	TSet<TWeakObjectPtr<class UPrimitiveComponent>> Passe; FTransform Porte; bool bTous, bMachines; FString Invitation, Souci, Avis; int32 Corps() const { return L.Num(); }
	static TArray<FNxpFaux> Faux; TArray<FString> Gestes; double MsPire = 0;
private:
	struct FVivant { TWeakObjectPtr<AActor> A; int32 Faux = -1; float Vu = -1, Allure = 1; }; struct FVu { TWeakObjectPtr<AActor> A; FVector P; double C; };
	void Lire(); bool Sonder(); void Ouvrir(); void Veiller(); void Suivre(float Dt); void Geste(const FString& J); uint32 Signer(bool& bFini);
	TArray<FString> Modeles; void Batiment(const class AFGBuildable* C, AActor* A, const FTransform& T); void Bloc(uint8 Genre, const FTransform& T, const FBox& B, uint16 Id = 0, bool bMarche = false, uint32 Modele = 0); void Rampe(const FTransform& T, const FBox& B); void Fil(const TArray<struct FSplinePointData>& S, const FTransform& O, uint8 Genre, uint16 Id, bool bMarche); uint16 Vivant(AActor* A, int32 F, float Allure, const FString& Nom);
	TWeakObjectPtr<UWorld> W; NxMonde* M; NxAccueil* A = nullptr; TSharedPtr<TAtomic<int32>, ESPMode::ThreadSafe> Fermetures = MakeShared<TAtomic<int32>, ESPMode::ThreadSafe>(0);
	enum { SOL, PRET, LA } Etape = SOL; int32 Point = 0, Rang = 0; TArray<float> Sol; TArray<NxCorps> L; TArray<FVivant> Vivants; TMap<uint16, FString> Noms; TMap<uint32, FVu> Gens; TWeakObjectPtr<ANxpPorte> Cadre;
	bool bOuvert = false; double Plafond = 6000, Regard = 0, Depuis = 0; uint32 Somme = 0, SigneOuvert = 0, SigneHier = 0; bool bSigne = false;
	void Clore(bool bAttendre);
};
