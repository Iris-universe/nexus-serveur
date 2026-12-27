// NxpSubsystem — les portes du nexus dans la partie : les poser, les traverser, revenir. Rien n'entre dans la sauvegarde.
#pragma once
#include "CoreMinimal.h"
#include "GameFramework/Actor.h"
#include "Subsystems/WorldSubsystem.h"
#include "NxpSubsystem.generated.h"
struct NxMonde; struct NxVisite;
class FNxpScene; class FNxpEntree; class FNxpEssai; class FNxpHote; class SNxpEcran; class UStaticMeshComponent; class USceneCaptureComponent2D; class UTextureRenderTarget2D; class UMaterialInstanceDynamic;

struct FNxpPorte { FTransform T; FString Entree, Nom; };          // T : le bas du passage, X vers l'intérieur
struct FNxpChoix { FString Entree, Nom; };                        // Entree en « * » : un réglage de notre accueil

UCLASS(NotBlueprintable, Transient) class ANxpPorte : public AActor
{
	GENERATED_BODY()
public:
	ANxpPorte(); void Montrer(UTextureRenderTarget2D* Vue, bool bCourbe);
	UPROPERTY() TObjectPtr<UStaticMeshComponent> Passage; UPROPERTY() TObjectPtr<USceneCaptureComponent2D> Arriere; UPROPERTY() TObjectPtr<UMaterialInstanceDynamic> Mat;
};

UCLASS() class UNxpSubsystem : public UTickableWorldSubsystem
{
	GENERATED_BODY()
public:
	virtual bool ShouldCreateSubsystem(UObject* Outer) const override; virtual void Deinitialize() override; virtual void Tick(float Dt) override; virtual TStatId GetStatId() const override;
	bool Touche(const struct FKeyEvent& E, bool bBas); bool Souris(const FKey& K, bool bBas); void Main(uint8 Quoi); bool Bouge(const FVector2D& D); bool Molette(float D);
	void Poser(const FTransform& T, const FString& Entree, const FString& Nom); void Oter(int32 I);
	bool Dedans() const { return bDedans; } bool AuJeu() const; bool Prete() const { return Scene.IsValid() && bConstruite; }
	TArray<FNxpPorte> Portes; TArray<FNxpChoix> Choix; bool bEssai = false; double Cap = 0, Tangage = 0; FVector Pieds = FVector::ZeroVector; FString Mot; bool bMenu = false; int32 Curseur = 0; NxVisite* Visite = nullptr; int32 Active = -1; TUniquePtr<FNxpScene> Scene; UPROPERTY() TObjectPtr<UTextureRenderTarget2D> Vue; UPROPERTY() TObjectPtr<UTextureRenderTarget2D> VueArriere; TArray<double> Couts; void Revenir(const TCHAR* Pourquoi); void Inviter(FString Code); TSharedPtr<FNxpHote> Hote; void Accueillir(const FTransform& T); void Reglage(const FString& Quoi); bool Tenue(const FKey& K) const { return Bas.Contains(K); }
private:
	void Apres(UWorld* W, ELevelTick, float Dt); void Charger(); void Sauver() const; FString Fichier() const; bool Ouvrir(); void Fermer(); void Lister(); void Dehors(float Dt); void Entrer(const FTransform& Cam); void Interieur(float Dt); void Afficher(); void Menu(const FString& J); bool Projection(FMatrix& P, FIntPoint& T) const;
	UPROPERTY() TArray<TObjectPtr<ANxpPorte>> Acteurs;
	NxMonde* Monde = nullptr; TSharedPtr<FNxpEntree> Entree; TSharedPtr<FNxpEssai> Essai; TSharedPtr<SNxpEcran> Ecran; FDelegateHandle Suite; TSet<FKey> Bas; bool bCharge = false, bDedans = false, bConstruite = false, bTir = false; double AvantX = 0, Reprise = 0, Oeil = 160, MotFin = 0, Ratee = 0; FVector Pion = FVector::ZeroVector; FString Partie, MenuId, MenuTexte; TArray<FString> MenuBoutons; FString Texte;
};
