#include "NxpHote.h"
#include "NxpEssai.h"
#include "NxpScene.h"
#include "NxpSubsystem.h"
#include "AbstractInstanceManager.h"
#include "Async/Async.h"
#include "Buildables/FGBuildable.h"
#include "Buildables/FGBuildableConveyorBelt.h"
#include "Buildables/FGBuildableConveyorLift.h"
#include "Buildables/FGBuildableFactory.h"
#include "Buildables/FGBuildableGenerator.h"
#include "Buildables/FGBuildableLadder.h"
#include "Buildables/FGBuildableManufacturer.h"
#include "Buildables/FGBuildablePipeBase.h"
#include "Buildables/FGBuildablePoleBase.h"
#include "Buildables/FGBuildablePowerPole.h"
#include "Buildables/FGBuildableRailroadTrack.h"
#include "Buildables/FGBuildableRamp.h"
#include "Buildables/FGBuildableResourceExtractorBase.h"
#include "Buildables/FGBuildableStair.h"
#include "Buildables/FGBuildableStorage.h"
#include "Buildables/FGBuildableWalkway.h"
#include "Buildables/FGBuildableWire.h"
#include "Components/InstancedStaticMeshComponent.h"
#include "FGSplineBuildableInterface.h"
#include "Components/StaticMeshComponent.h"
#include "Dom/JsonObject.h"
#include "Engine/BlueprintGeneratedClass.h"
#include "Engine/SCS_Node.h"
#include "Engine/SimpleConstructionScript.h"
#include "Engine/StaticMesh.h"
#include "Engine/World.h"
#include "FGBuildableSubsystem.h"
#include "FGLightweightBuildableSubsystem.h"
#include "GameFramework/Pawn.h"
#include "GameFramework/PawnMovementComponent.h"
#include "GameFramework/PlayerController.h"
#include "InstanceData.h"
#include "Materials/MaterialInstanceDynamic.h"
#include "Serialization/JsonReader.h"
#include "Serialization/JsonSerializer.h"
using namespace nxp;
enum : uint8 { BLOC, MACHINE, FOUR, FOREUSE, GENE, COFFRE, TAPIS, TUYAU, POTEAU, RAMPE, DETAIL };
static constexpr double RAYON = 6000, HAUTEUR = 4000; static constexpr int32 COTES = 121, CORPS = 6000, VIVANTS = 1500;   // cm ; un point de sol par mètre
TArray<FNxpFaux> FNxpHote::Faux;

// le repère de l'univers : la porte en 0, on y entre vers +Z, X à gauche, Y en haut, mètres
static void Place(const FVector& V, float* P) { P[0] = float(-V.Y / 100); P[1] = float(V.Z / 100); P[2] = float(V.X / 100); }
static FVector Ici(const float* P) { return FVector(P[2], -P[0], P[1]) * 100.0; }

// ---- les vrais modèles, quand c'est ce jeu qui regarde ------------------------------------------------------------------
const FNxpModele& ModeleDe(UClass* C)
{
	static TMap<TWeakObjectPtr<UClass>, TUniquePtr<FNxpModele>> Connus; if (const auto* Q = Connus.Find(C)) return **Q; FNxpModele& R = *Connus.Add(C, MakeUnique<FNxpModele>());
	const auto Voir = [&R](UStaticMesh* M, const FTransform& T, const TArray<TObjectPtr<UMaterialInterface>>& Ma, const TArray<float>& D) { if (!M || R.P.Num() > 60) return; FNxpPiece P; P.M = M; P.T = T; P.D = D; for (const auto& X : Ma) P.Mats.Add(X.Get()); R.P.Add(P); R.B += M->GetBoundingBox().TransformBy(T); };
	const AFGBuildable* O = C->GetDefaultObject<AFGBuildable>(); if (const UAbstractInstanceDataObject* D = O->GetLightweightInstanceData()) for (const FInstanceData& I : D->GetInstanceData()) Voir(I.StaticMesh, I.RelativeTransform, I.OverridenMaterials, I.DefaultPerInstanceCustomData);
	if (R.P.Num()) return R;
	for (UClass* K = C; K; K = K->GetSuperClass()) if (const UBlueprintGeneratedClass* G = Cast<UBlueprintGeneratedClass>(K)) if (USimpleConstructionScript* S = G->SimpleConstructionScript) for (USCS_Node* N : S->GetAllNodes())
	{
		const UStaticMeshComponent* M = N ? Cast<UStaticMeshComponent>(N->GetActualComponentTemplate(Cast<UBlueprintGeneratedClass>(C))) : nullptr; if (!M || !M->GetStaticMesh() || M->bHiddenInGame || !M->GetVisibleFlag()) continue; FTransform T = M->GetRelativeTransform();
		int32 L = 0; for (USCS_Node* P = S->FindParentNode(N); P && L++ < 16; P = S->FindParentNode(P)) if (const USceneComponent* Q = Cast<USceneComponent>(P->GetActualComponentTemplate(Cast<UBlueprintGeneratedClass>(C)))) T = T * Q->GetRelativeTransform(); Voir(M->GetStaticMesh(), T, M->OverrideMaterials, {});
	}
	return R;
}
const FNxpModele* ModeleNomme(const FString& Nom)
{
	if (Nom == TEXT("essai/Cube") && !FNxpEssai::Dossier().IsEmpty()) { static FNxpModele M; if (M.P.IsEmpty()) { FNxpPiece P; P.M = Cube(); P.T = FTransform(FQuat::Identity, FVector(300, 0, 300), FVector(900, 800, 600)); M.P.Add(P); M.B = Cube()->GetBoundingBox().TransformBy(P.T); } return &M; }
	FString N; if (!Nom.Split(TEXT("satisfactory/"), nullptr, &N) || !Nom.StartsWith(TEXT("satisfactory/"))) return nullptr; UClass* C = FindFirstObject<UClass>(*N, EFindFirstObjectOptions::ExactClass | EFindFirstObjectOptions::NativeFirst); if (!C) C = FindFirstObject<UClass>(*N); if (!C || !C->IsChildOf(AFGBuildable::StaticClass()) || C->HasAnyClassFlags(CLASS_Abstract)) return nullptr; const FNxpModele& M = ModeleDe(C); return M.P.Num() ? &M : nullptr;
}

FNxpHote::FNxpHote(UWorld* World, NxMonde* Mo, const FTransform& P, bool bT, bool bM) : Porte(P), bTous(bT), bMachines(bM), W(World), M(Mo)
{
	Sol.SetNumUninitialized(COTES * COTES); FActorSpawnParameters S; S.SpawnCollisionHandlingOverride = ESpawnActorCollisionHandlingMethod::AlwaysSpawn; S.ObjectFlags |= RF_Transient; Cadre = World->SpawnActor<ANxpPorte>(ANxpPorte::StaticClass(), P, S); if (Cadre.IsValid()) { Cadre->Montrer(nullptr, false); Cadre->Passage->SetVisibility(false); }
}
FNxpHote::~FNxpHote() { Clore(true); while (*Fermetures > 0) FPlatformProcess::Sleep(.002f); for (auto& G : Gens) if (G.Value.A.IsValid()) G.Value.A->Destroy(); if (Cadre.IsValid()) Cadre->Destroy(); }
void FNxpHote::Clore(bool bAttendre)
{
	bOuvert = false; if (!A) return; NxAccueil* X = A; A = nullptr; if (bAttendre) { nx_accueil_fermer(X); return; }
	++*Fermetures; Async(EAsyncExecution::ThreadPool, [X, F = Fermetures]() { nx_accueil_fermer(X); --*F; });   // les visiteurs rentrent chez eux ; le jeu n'attend pas
}
void FNxpHote::Regler(bool bT, bool bM) { if (bM != bMachines) { bMachines = bM; if (A) nx_accueil_permettre(A, bM ? "[\"machines\"]" : "[]"); } if (bT != bTous) { bTous = bT; Clore(false); Invitation.Empty(); if (Etape == LA) Etape = PRET; } }

void FNxpHote::Image(float Dt)
{
	if (!W.IsValid()) return; const double T0 = FPlatformTime::Seconds();
	if (Etape == SOL) { if (Sonder()) Etape = PRET; } else if (Etape == PRET) { if (*Fermetures == 0) { Lire(); Ouvrir(); Etape = LA; } } else { Veiller(); }
	Suivre(Dt); MsPire = FMath::Max(MsPire, (FPlatformTime::Seconds() - T0) * 1000);
}

// ---- le sol : un point par mètre, quelques centaines de rayons par image, en ignorant ce qui est construit et ce qui pousse ----
bool FNxpHote::Sonder()
{
	FCollisionQueryParams Q; Q.AddIgnoredActor(Cadre.Get()); for (FConstPlayerControllerIterator I = W->GetPlayerControllerIterator(); I; ++I) if (I->IsValid()) Q.AddIgnoredActor((*I)->GetPawn()); const FVector Haut(0, 0, 1);
	// ce qui ne porte pas le terrain (bâtiments, arbres, bêtes) est ignoré pour de bon : un pas de quelques centimètres ne sortait jamais d'une fondation, et le sol dessous manquait
	for (const auto& X : Passe) if (X.IsValid()) Q.AddIgnoredComponent(X.Get());
	const auto Voir = [&](const FVector& D, const FVector& F, FHitResult& H, ECollisionChannel Canal) { for (int32 K = 0; K < 48; K++) { if (!W->LineTraceSingleByChannel(H, D, F, Canal, Q)) return false; const AActor* O = H.GetActor(); UPrimitiveComponent* C = H.GetComponent(); if (!C) return true; if (!(O && (O->IsA<AFGBuildable>() || O->IsA<APawn>() || O->IsA<AAbstractInstanceManager>())) && !Cast<UInstancedStaticMeshComponent>(C)) return !H.bStartPenetrating; Q.AddIgnoredComponent(C); Passe.Add(C); } return false; };
	// ce qui se voit, sinon ce qui arrête un corps
	const auto Percer = [&](const FVector& D, const FVector& F, FHitResult& H) { return Voir(D, F, H, ECC_Visibility) || Voir(D, F, H, ECC_Pawn); };
	if (Point == 0) { FHitResult H; const FVector D = Porte.TransformPosition(FVector(0, 0, 150)); Plafond = Percer(D, D + Haut * 6000, H) ? FMath::Max(200.0, H.Distance + 100) : 6000; }   // dans une grotte : le sol, pas la roche au-dessus
	for (int32 N = 0; N < 400 && Point < COTES * COTES; N++, Point++) { const double X = (Point % COTES - COTES / 2) * 100.0, Z = (Point / COTES - COTES / 2) * 100.0; const FVector D = Porte.TransformPosition(FVector(Z, -X, 0)); FHitResult H; Sol[Point] = Percer(D + Haut * Plafond, D - Haut * 6000, H) ? float((H.ImpactPoint.Z - Porte.GetLocation().Z) / 100) : NAN; }
	if (Point < COTES * COTES) return false; int32 Trous = 0; float Bas = 1e9f, Haute = -1e9f; for (float H : Sol) if (FMath::IsFinite(H)) { Bas = FMath::Min(Bas, H); Haute = FMath::Max(Haute, H); } else Trous++;
	UE_LOG(LogNexusPortes, Log, TEXT("accueil : sol lu, %d trous sur %d, de %.1f à %.1f m, %.2f m à la porte, %d choses ignorées"), Trous, Sol.Num(), Bas, Haute, Sol[COTES * COTES / 2], Passe.Num()); return true;
}

// ---- ce qui est construit ----------------------------------------------------------------------------------------------
static bool Proche(const FTransform& P, const FVector& V) { const FVector D = P.InverseTransformPosition(V); return FMath::Abs(D.Z) < HAUTEUR && D.SizeSquared2D() < RAYON * RAYON; }
void FNxpHote::Bloc(uint8 Genre, const FTransform& T, const FBox& B, uint16 Id, bool bMarche, uint32 Modele)
{
	static const FLinearColor Teintes[] = { { .55f, .57f, .58f }, { .93f, .5f, .2f }, { .85f, .42f, .18f }, { .9f, .55f, .2f }, { .8f, .5f, .25f }, { .25f, .46f, .6f }, { .33f, .35f, .38f }, { .8f, .8f, .82f }, { .9f, .55f, .25f }, { .52f, .54f, .55f }, { .6f, .6f, .58f } };
	const FVector S = B.GetSize() * T.GetScale3D().GetAbs(); if (!B.IsValid || S.GetMin() < 1 && S.GetMax() < 30 || S.GetMax() > 12000) return; NxCorps C{}; const FVector K = B.GetCenter(); const FVector P = Porte.InverseTransformPosition(T.TransformPosition(FVector(K.X, K.Y, B.Min.Z))); const FQuat R = Porte.InverseTransformRotation(T.GetRotation());
	// une boîte qui engloutit l'entrée laisserait le visiteur enfermé : on la montre, on la traverse
	const FVector E = T.InverseTransformPosition(Porte.TransformPosition(FVector(60, 0, 110))); if (Genre != TAPIS && Genre != TUYAU && B.ExpandBy(FVector(40, 40, 60)).IsInside(E)) Genre = DETAIL; if (Genre == BLOC && S.GetMax() < 40) Genre = DETAIL;
	C.genre = Genre; C.marche = bMarche; C.id = Id; C.modele = Modele; Place(P, C.p); C.q[0] = float(R.Y); C.q[1] = float(-R.Z); C.q[2] = float(-R.X); C.q[3] = float(R.W); C.taille[0] = float(FMath::Max(2.0, S.Y) / 100); C.taille[1] = float(FMath::Max(2.0, S.Z) / 100); C.taille[2] = float(FMath::Max(2.0, S.X) / 100); const FLinearColor& Q = Teintes[FMath::Min<int32>(Genre, 10)]; C.couleur[0] = Q.R; C.couleur[1] = Q.G; C.couleur[2] = Q.B; L.Add(C);
}
/// Le jeu ne dit pas de quel côté une rampe monte : on touche ses quatre bords.
void FNxpHote::Rampe(const FTransform& T, const FBox& B)
{
	const FVector K = B.GetCenter(), E = B.GetExtent() * .85; double Z[4]; FCollisionQueryParams Q; Q.AddIgnoredActor(Cadre.Get()); static const FVector2D D[4] = { { 1, 0 }, { 0, 1 }, { -1, 0 }, { 0, -1 } };
	for (int32 I = 0; I < 4; I++) { FHitResult H; const FVector P(K.X + D[I].X * E.X, K.Y + D[I].Y * E.Y, 0); Z[I] = W->LineTraceSingleByChannel(H, T.TransformPosition(FVector(P.X, P.Y, B.Max.Z + 5)), T.TransformPosition(FVector(P.X, P.Y, B.Min.Z)), ECC_Visibility, Q) ? T.InverseTransformPosition(H.ImpactPoint).Z : B.Min.Z; }
	int32 I = 0; for (int32 J = 1; J < 4; J++) if (Z[J] - Z[(J + 2) % 4] > Z[I] - Z[(I + 2) % 4]) I = J; const double Monte = Z[I] - Z[(I + 2) % 4]; if (Monte < 20) { Bloc(BLOC, T, B); return; }
	const FQuat R(FVector::UpVector, I * UE_DOUBLE_HALF_PI); const FVector S = B.GetSize(); const bool bCroise = I & 1; const FVector H(bCroise ? S.Y / 2 : S.X / 2, bCroise ? S.X / 2 : S.Y / 2, 0); const double Bas = FMath::Max(B.Min.Z, FMath::Min(Z[I], Z[(I + 2) % 4]) - Monte * .1);
	const FTransform N(R, FVector(K.X, K.Y, 0)); if (Bas > B.Min.Z + 5) Bloc(BLOC, T, FBox(B.Min, FVector(B.Max.X, B.Max.Y, Bas))); Bloc(RAMPE, N * T, FBox(FVector(-H.X, -H.Y, Bas), FVector(H.X, H.Y, B.Max.Z)));
}
/// Une courbe : ses points enregistrés, toujours là ; le composant qui la dessine, pas forcément.
void FNxpHote::Fil(const TArray<FSplinePointData>& S, const FTransform& O, uint8 Genre, uint16 Id, bool bMarche)
{
	for (int32 K = 0; K + 1 < S.Num() && K < 40; K++)
	{
		const FSplinePointData &A0 = S[K], &A1 = S[K + 1]; const int32 N = FMath::Clamp(FMath::CeilToInt(FVector::Dist(A0.Location, A1.Location) / 200), 1, 40); FVector P = O.TransformPosition(A0.Location);
		for (int32 I = 1; I <= N; I++)
		{
			const FVector Q = O.TransformPosition(FMath::CubicInterp(A0.Location, A0.LeaveTangent, A1.Location, A1.ArriveTangent, double(I) / N)); const double D = FVector::Dist(P, Q);
			if (D >= 2 && Proche(Porte, P)) { const FTransform T(FRotationMatrix::MakeFromXZ(Q - P, FVector::UpVector).ToQuat(), (P + Q) / 2); if (Genre == TAPIS) Bloc(TAPIS, T, FBox(FVector(-D / 2, -80, -35), FVector(D / 2, 80, 5)), Id, bMarche); else Bloc(TUYAU, T, FBox(FVector(-D / 2, -65, -65), FVector(D / 2, 65, 65))); } P = Q;
		}
	}
}
uint16 FNxpHote::Vivant(AActor* Q, int32 F, float Allure, const FString& Nom) { if (Vivants.Num() >= VIVANTS) return 0; FVivant V; V.A = Q; V.Faux = F; V.Allure = Allure; Vivants.Add(V); const uint16 Id = uint16(Vivants.Num()); if (!Nom.IsEmpty()) Noms.Add(Id, Nom.Left(40)); return Id; }
static FString NomDe(const AFGBuildable* B) { if (const FTextProperty* P = FindFProperty<FTextProperty>(B->GetClass(), TEXT("mDisplayName"))) return P->GetPropertyValue_InContainer(B).ToString(); return FString(); }
static float Marche(const AActor* Q) { if (const AFGBuildableConveyorBase* C = Cast<AFGBuildableConveyorBase>(Q)) return FMath::Clamp(C->GetSpeed() / 100, 0.f, 20.f); const AFGBuildableFactory* F = Cast<AFGBuildableFactory>(Q); return F && F->IsProducing() ? 1.f : 0.f; }

/// C : l'acteur, ou le modèle de sa classe pour ce que le jeu garde sans acteur. T : où il est.
void FNxpHote::Batiment(const AFGBuildable* C, AActor* Ac, const FTransform& T)
{
	if (C->IsA<AFGBuildableWire>()) return; const FString N = C->GetClass()->GetName(); const auto A_ = [&N](const TCHAR* X) { return N.Contains(X); };
	if (const AFGBuildableConveyorBelt* Co = Cast<AFGBuildableConveyorBelt>(C)) { if (Ac) { const float V = Marche(Ac); Fil(Co->GetSplinePointData(), T, TAPIS, Vivant(Ac, -1, V, FString()), V > 0); } return; }
	if (const AFGBuildablePipeBase* Pi = Cast<AFGBuildablePipeBase>(C)) { if (Ac) Fil(Pi->GetSplinePointData(), T, TUYAU, 0, false); return; }
	if (C->IsA<AFGBuildableRailroadTrack>()) return;
	// sa taille : celle de ce qu'il montre ; sinon la place que le jeu lui réserve
	FBox B(ForceInit); const auto Voir = [&B](const UStaticMesh* Me, const FTransform& R) { if (Me) B += Me->GetBoundingBox().TransformBy(R); };
	const FNxpModele& Mo = ModeleDe(C->GetClass()); if (Mo.P.Num()) B = Mo.B; else if (Ac) { TInlineComponentArray<UStaticMeshComponent*> Co(Ac); for (const UStaticMeshComponent* X : Co) if (X->IsRegistered() && X->IsVisible() && !X->IsA<UInstancedStaticMeshComponent>()) Voir(X->GetStaticMesh(), X->GetComponentTransform().GetRelativeTransform(T)); }
	if (!B.IsValid || B.GetSize().GetMax() < 5) B = C->GetCombinedClearanceBox(); if (!B.IsValid) return;
	if (C->IsA<AFGBuildableRamp>() || C->IsA<AFGBuildableStair>() || (C->IsA<AFGBuildableWalkway>() && (A_(TEXT("Ramp")) || A_(TEXT("Stair"))))) { Rampe(T, B); return; }
	if (C->IsA<AFGBuildableWalkway>() || A_(TEXT("Catwalk"))) { B.Max.Z = FMath::Min(B.Max.Z, B.Min.Z + 25); Bloc(BLOC, T, B); return; }   // le plancher ; les rambardes arrêteraient tout
	if (A_(TEXT("Wall")) && (A_(TEXT("Door")) || A_(TEXT("Gate"))))
	{
		// une ouverture au milieu : deux montants et un linteau
		const FVector S = B.GetSize(), K = B.GetCenter(); const int32 X = S.X > S.Y ? 0 : 1; const double L2 = FMath::Min(A_(TEXT("Gate")) ? 350.0 : 110.0, S[X] * .42), H = B.Min.Z + FMath::Min(A_(TEXT("Gate")) ? 700.0 : 300.0, S.Z * .85);
		FBox G = B, D = B, U = B; G.Max[X] = K[X] - L2; D.Min[X] = K[X] + L2; U.Min[X] = K[X] - L2; U.Max[X] = K[X] + L2; U.Min.Z = H; Bloc(BLOC, T, G); Bloc(BLOC, T, D); Bloc(BLOC, T, U); return;
	}
	uint8 G = BLOC; uint16 Id = 0; bool bVa = false; uint32 Rm = 0; if (Mo.P.Num() && !A_(TEXT("SKEL_"))) { const FString X = TEXT("satisfactory/") + N; int32 K = Modeles.Find(X); if (K < 0 && Modeles.Num() < 1000) K = Modeles.Add(X); Rm = uint32(K + 1); }
	if (C->IsA<AFGBuildableLadder>()) G = DETAIL; else if (C->IsA<AFGBuildablePowerPole>() || C->IsA<AFGBuildablePoleBase>()) G = POTEAU; else if (C->IsA<AFGBuildableStorage>()) G = COFFRE; else if (C->IsA<AFGBuildableGenerator>()) G = GENE; else if (C->IsA<AFGBuildableResourceExtractorBase>()) G = FOREUSE; else if (C->IsA<AFGBuildableManufacturer>()) G = A_(TEXT("Smelter")) || A_(TEXT("Foundry")) || A_(TEXT("Blast")) ? FOUR : MACHINE;
	if (Ac && G >= MACHINE && G <= GENE) { bVa = Marche(Ac) > 0; Id = Vivant(Ac, -1, 1, NomDe(C)); } Bloc(G, T, B, Id, bVa, Rm);
}
void FNxpHote::Lire()
{
	const double T0 = FPlatformTime::Seconds(); L.Reset(); Vivants.Reset(); Noms.Reset(); Modeles.Reset(); struct FTrouve { double D; const AFGBuildable* C; AActor* A; FTransform T; }; TArray<FTrouve> V; const FVector O = Porte.GetLocation();
	const auto Prendre = [&](const AFGBuildable* C, AActor* Ac, const FTransform& T) { if (C && Proche(Porte, T.GetLocation())) V.Add({ FVector::DistSquared(T.GetLocation(), O), C, Ac, T }); };
	if (AFGBuildableSubsystem* S = AFGBuildableSubsystem::Get(W.Get())) for (AFGBuildable* B : S->GetAllBuildablesRef()) if (IsValid(B)) Prendre(B, B, B->GetActorTransform());
	if (AFGLightweightBuildableSubsystem* S = AFGLightweightBuildableSubsystem::Get(W.Get())) for (const auto& Q : S->GetAllLightweightBuildableInstances()) if (Q.Key) for (const FRuntimeBuildableInstanceData& I : Q.Value) if (I.IsValid()) Prendre(Q.Key->GetDefaultObject<AFGBuildable>(), nullptr, I.Transform);
	V.Sort([](const FTrouve& X, const FTrouve& Y) { return X.D < Y.D; }); for (const FTrouve& Q : V) { if (L.Num() >= CORPS - 100) break; Batiment(Q.C, Q.A, Q.T); }
	for (int32 I = 0; I < Faux.Num(); I++) { const FNxpFaux& F = Faux[I]; if (F.Genre == RAMPE) Rampe(F.T, F.B); else Bloc(F.Genre, F.T, F.B, (F.Genre >= MACHINE && F.Genre <= GENE) || F.Genre == TAPIS ? Vivant(nullptr, I, 1, F.Nom) : 0, F.bMarche); }
	if (L.Num() > CORPS) L.SetNum(CORPS); UE_LOG(LogNexusPortes, Log, TEXT("accueil : %d constructions, %d volumes, %d qui tournent, lus en %.0f ms"), V.Num(), L.Num(), Vivants.Num(), (FPlatformTime::Seconds() - T0) * 1000);
}
void FNxpHote::Ouvrir()
{
	FString N; for (const auto& Q : Noms) { FString T; for (TCHAR C : Q.Value) if (C >= 32 && C != '"' && C != '\\') T.AppendChar(C); N += FString::Printf(TEXT("%s\"%d\":\"%s\""), N.IsEmpty() ? TEXT("") : TEXT(","), Q.Key, *T); }
	FString Mn; for (const FString& Q : Modeles) Mn += FString::Printf(TEXT("%s\"%s\""), Mn.IsEmpty() ? TEXT("") : TEXT(","), *Q);
	const FString O = FString::Printf(TEXT("{\"id\":\"satisfactory\",\"nom\":\"Une usine de Satisfactory\",\"invitation\":%s,\"gestes\":[%s],\"noms\":{%s},\"modeles\":[%s]}"), bTous ? TEXT("false") : TEXT("true"), bMachines ? TEXT("\"machines\"") : TEXT(""), *N, *Mn);
	A = nx_accueil_ouvrir(M, TCHAR_TO_UTF8(*O), L.GetData(), L.Num(), Sol.GetData(), COTES); Souci.Empty(); if (!A) Souci = TEXT("la porte ne s'ouvre pas"); Depuis = FPlatformTime::Seconds(); SigneOuvert = SigneHier = 0; bSigne = false; Rang = 0; Somme = 0;
}

// ---- pendant qu'on accueille -------------------------------------------------------------------------------------------
/// Une empreinte de ce qui est construit tout près, faite petit à petit.
uint32 FNxpHote::Signer(bool& bFini)
{
	bFini = true; if (AFGBuildableSubsystem* S = AFGBuildableSubsystem::Get(W.Get())) { const auto& B = S->GetAllBuildablesRef(); const int32 F = FMath::Min(Rang + 1500, B.Num()); for (; Rang < F; Rang++) if (IsValid(B[Rang]) && Proche(Porte, B[Rang]->GetActorLocation())) Somme += GetTypeHash(B[Rang]->GetActorLocation()) | 1; bFini = Rang >= B.Num(); } if (!bFini) return 0;
	uint32 R = Somme + Faux.Num() * 7919; if (AFGLightweightBuildableSubsystem* S = AFGLightweightBuildableSubsystem::Get(W.Get())) for (const auto& Q : S->GetAllLightweightBuildableInstances()) R += uint32(Q.Value.Num()) * 2654435761u; Rang = 0; Somme = 0; return R | 1;
}
void FNxpHote::Veiller()
{
	if (!A) return; const double T = FPlatformTime::Seconds();
	if (T > Regard)
	{
		Regard = T + .25; TSharedPtr<FJsonObject> O; const char* J = nx_accueil_etat(A); if (J && FJsonSerializer::Deserialize(TJsonReaderFactory<>::Create(FString(UTF8_TO_TCHAR(J))), O) && O) { O->TryGetBoolField(TEXT("ouvert"), bOuvert); O->TryGetStringField(TEXT("souci"), Souci); Invitation.Empty(); O->TryGetStringField(TEXT("invitation"), Invitation); }
		for (int32 I = 0; I < Vivants.Num(); I++) { FVivant& V = Vivants[I]; const float N = V.Faux >= 0 ? (Faux.IsValidIndex(V.Faux) && Faux[V.Faux].bMarche ? 1.f : 0.f) : V.A.IsValid() ? Marche(V.A.Get()) : 0.f; if (N != V.Vu) { V.Vu = N; nx_accueil_marche(A, uint16(I + 1), N); } }
		if (!Souci.IsEmpty() && !bOuvert && T > Depuis + 15) { Clore(false); Etape = PRET; return; }   // coupé : on réessaie, doucement
	}
	bool bFini; const uint32 S = Signer(bFini); if (bFini) { if (!bSigne) { bSigne = true; SigneOuvert = S; } else if (S != SigneOuvert && S == SigneHier && Gens.IsEmpty() && T > Depuis + 30) { Clore(false); Etape = PRET; } SigneHier = S; }   // l'usine a changé, personne n'est là : on la redit
	while (A) { const char* G = nx_accueil_geste(A); if (!G) break; Geste(UTF8_TO_TCHAR(G)); }
}
void FNxpHote::Geste(const FString& J)
{
	TSharedPtr<FJsonObject> O; if (!FJsonSerializer::Deserialize(TJsonReaderFactory<>::Create(J), O) || !O) return; FString Q; O->TryGetStringField(TEXT("quoi"), Q); Gestes.Add(Q); if (Gestes.Num() > 50) Gestes.RemoveAt(0);
	if (Q == TEXT("cloche")) Avis = TEXT("On sonne à ta porte"); if (Q != TEXT("machine") || !bMachines) return; int32 Id = 0; bool bVa = false; if (!O->TryGetNumberField(TEXT("id"), Id) || !O->TryGetBoolField(TEXT("marche"), bVa) || !Vivants.IsValidIndex(Id - 1)) return;
	FVivant& V = Vivants[Id - 1]; if (V.Faux >= 0) { if (Faux.IsValidIndex(V.Faux)) Faux[V.Faux].bMarche = bVa; } else if (AFGBuildableFactory* F = Cast<AFGBuildableFactory>(V.A.Get())) if (F->HasAuthority()) F->SetIsProductionPaused(!bVa);   // le même bouton que l'hôte : rien d'autre dans la partie
}
void FNxpHote::Suivre(float Dt)
{
	uint32 N = 0; const NxVenu* V = A ? nx_accueil_venus(A, &N) : nullptr; TSet<uint32> La;
	if (A) if (const APlayerController* PC = W->GetFirstPlayerController()) if (const APawn* P = PC->GetPawn()) { float Q[3]; FVector Pi = P->GetNavAgentLocation(); if (!FNxpEssai::Dossier().IsEmpty()) Pi.Z = P->GetActorLocation().Z - 162; /* au banc, le pion est une caméra */ Place(Porte.InverseTransformPosition(Pi), Q); const UPawnMovementComponent* Mo = P->GetMovementComponent(); nx_accueil_hote(A, Q, FMath::DegreesToRadians(float(PC->GetControlRotation().Yaw - Porte.Rotator().Yaw)), Mo && Mo->IsFalling() ? 2 : P->GetVelocity().SizeSquared2D() > 2500 ? 1 : 0, true); }
	for (uint32 I = 0; I < N; I++)
	{
		La.Add(V[I].id); const FVector P = Porte.TransformPosition(Ici(V[I].p)); const double C = Porte.Rotator().Yaw + FMath::RadiansToDegrees(V[I].lacet); FVu* G = Gens.Find(V[I].id);
		if (!G)
		{
			FActorSpawnParameters S; S.SpawnCollisionHandlingOverride = ESpawnActorCollisionHandlingMethod::AlwaysSpawn; S.ObjectFlags |= RF_Transient; AActor* X = W->SpawnActor<AActor>(S); if (!X) continue; X->SetReplicates(false); UStaticMeshComponent* Me = NewObject<UStaticMeshComponent>(X); Me->SetMobility(EComponentMobility::Movable); X->SetRootComponent(Me); Me->SetStaticMesh(Bonhomme()); Me->SetCollisionEnabled(ECollisionEnabled::NoCollision); Me->RegisterComponent(); G = &Gens.Add(V[I].id, { X, P, C });
		}
		const float K = FMath::Min(1.f, Dt * 12); G->P = FVector::Dist(G->P, P) > 500 ? P : FMath::Lerp(G->P, P, double(K)); G->C += FMath::FindDeltaAngleDegrees(G->C, C) * K; if (G->A.IsValid()) { const double B = V[I].allure == 1 ? FMath::Abs(FMath::Sin(FPlatformTime::Seconds() * 9)) * 4 : 0; G->A->SetActorLocationAndRotation(G->P + FVector(0, 0, B), FRotator(0, G->C, 0)); }
	}
	for (auto I = Gens.CreateIterator(); I; ++I) if (!La.Contains(I.Key())) { if (I.Value().A.IsValid()) I.Value().A->Destroy(); I.RemoveCurrent(); }
}
