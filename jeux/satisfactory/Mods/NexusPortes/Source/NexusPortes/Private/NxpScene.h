// NxpScene — un univers reçu, dessiné par Unreal dans un monde À PART : rien de la partie n'y est, rien de lui n'entre dans la partie.
// Toutes les places viennent de la bibliothèque (nexus_pont.h) ; ici on ne fait que dessiner des listes.
#pragma once
#include "CoreMinimal.h"
#include "PreviewScene.h"
#include "UObject/StrongObjectPtr.h"
#include "nexus_pont.h"
class UInstancedStaticMeshComponent; class UMaterialInstanceDynamic; class UMaterialInterface; class USceneCaptureComponent2D; class UStaticMesh; class UStaticMeshComponent; class UTexture2D; class UTextureRenderTarget2D; class UPointLightComponent; class UDirectionalLightComponent;
DECLARE_LOG_CATEGORY_EXTERN(LogNexusPortes, Log, All);

namespace nxp
{
// la scène : mètres, Y en haut, main droite → Unreal : centimètres, Z en haut, main gauche. On échange deux axes.
inline FVector Vers(const double* P) { return FVector(P[0], P[2], P[1]) * 100.0; }
inline FVector Vers(const float* P) { return FVector(P[0], P[2], P[1]) * 100.0; }
inline void Dela(const FVector& V, double* P) { P[0] = V.X / 100; P[1] = V.Z / 100; P[2] = V.Y / 100; }
FTransform Vers12(const float* M);
inline double CapDe(double LacetRad) { return 90.0 + FMath::RadiansToDegrees(LacetRad); }
inline double LacetDe(double Cap) { return FMath::DegreesToRadians(Cap - 90.0); }
UMaterialInterface* Matiere(const TCHAR* Nom);
UStaticMesh* Cube(); UStaticMesh* Carre();       // Carre : 1 × 1, dans le plan YZ, vu de −X
UStaticMesh* Bonhomme();                         // un visiteur, à nous : 1,8 m, les pieds en 0, il regarde vers +X
UTextureRenderTarget2D* Toile(FIntPoint T);
constexpr double LARGE = 200, HAUT = 280, BORD = 18;   // l'ouverture d'une porte, en cm
constexpr int32 TEINTES = 6;                      // données par instance : rouge, vert, bleu, glisse u, v, réserve
}

class FNxpScene
{
public:
	FNxpScene(NxVisite* V, class UGameInstance* G); ~FNxpScene();
	bool Avancer(double Ms);                       // construire un peu ; vrai quand tout est là
	void Image(const FVector& Oeil);               // une fois par image, avant Filmer
	void Filmer(const FTransform& Oeil, const FMatrix& Projection, double Pres, UTextureRenderTarget2D* T);
	void Retour(UTextureRenderTarget2D* T);        // ce qu'on voit de chez nous, dans le cadre
	void Mire(const FTransform& O);                // essais : des carrés de valeurs connues, pour régler les couleurs
	FTransform Porte;                              // le bas du passage, X vers l'intérieur
	NxInfos Infos{}; int32 Dessins = 0; int32 NVrais = 0; double MsConstruire = 0; TMap<int32, UTexture2D*> Textures;
	UTexture2D* Image(int32 I) { return Texture(I); }
	bool EnBlocs() const { return MatsBlocs.Num() > 0; } int32 NBlocs() const { return Blocs.Num(); } int32 Refaits = 0; double PireBloc = 0; int32 Restent() const { return AMailler.Num(); }
	bool Visible(const FVector& Oeil, const FVector& Vers) const;
private:
	// un monde de blocs (docs/MONDES.md) : un maillage par morceau, refait quand il change
	struct FBloc { TStrongObjectPtr<UStaticMesh> Maille; TStrongObjectPtr<UStaticMeshComponent> C; };
	TMap<uint32, FBloc> Blocs; TArray<uint32> AMailler; TArray<UMaterialInterface*> MatsBlocs; int32 Tours = 0; void MaillerBlocs(const FVector& Oeil, double Ms); void Bloc(uint32 Id);
	struct FMorceau { UStaticMesh* Maille = nullptr; UInstancedStaticMeshComponent* Fixe = nullptr; UInstancedStaticMeshComponent* Mobile = nullptr; int32 N = 0; TArray<FTransform> T; TArray<float> D; };
	UTexture2D* Texture(int32 I); UMaterialInstanceDynamic* Mat(const NxMatiere& M, bool bCases); UStaticMesh* Mailler(uint32 I, uint32 K); FMorceau* Morceau(uint32 Forme, uint32 K);
	UInstancedStaticMeshComponent* Lot(UStaticMesh* M, bool bBouge); void Ciel(); void Vrais(); void Cadre(); void Horloges(); void Dresser(const FVector& Oeil);
	template<class T> T* Garder(T* O) { Gardes.Add(TStrongObjectPtr<UObject>(O)); return O; }
	NxVisite* V; TUniquePtr<FPreviewScene> Monde; TArray<TStrongObjectPtr<UObject>> Gardes; TMap<uint64, FMorceau> Morceaux; USceneCaptureComponent2D* Camera = nullptr;
	uint32 AFaire = 0; TArray<uint64> Liste; bool bPret = false, bFixes = false; UTexture2D* TexHorloges = nullptr; TArray<float> VuHorloges;
	TArray<UMaterialInstanceDynamic*> Mats, MatsNus; TMap<int32, UInstancedStaticMeshComponent*> Pages; TMap<UMaterialInstanceDynamic*, int32> Changeantes; TArray<UPointLightComponent*> Lampes; UDirectionalLightComponent* Soleil = nullptr; UMaterialInstanceDynamic* MatRetour = nullptr; UStaticMeshComponent* Voute = nullptr; float VuClair = -1;
};
