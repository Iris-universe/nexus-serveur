#include "NxpSubsystem.h"
#include "NxpEcran.h"
#include "NxpEssai.h"
#include "NxpHote.h"
#include "NxpScene.h"
#include "Camera/PlayerCameraManager.h"
#include "Components/SceneCaptureComponent2D.h"
#include "Components/StaticMeshComponent.h"
#include "Dom/JsonObject.h"
#include "Engine/Engine.h"
#include "Engine/GameViewportClient.h"
#include "Engine/LocalPlayer.h"
#include "Engine/TextureRenderTarget2D.h"
#include "Engine/World.h"
#include "Framework/Application/IInputProcessor.h"
#include "Framework/Application/SlateApplication.h"
#include "GameFramework/GameStateBase.h"
#include "GameFramework/Pawn.h"
#include "GameFramework/PawnMovementComponent.h"
#include "GameFramework/PlayerController.h"
#include "HAL/FileManager.h"
#include "HAL/PlatformApplicationMisc.h"
#include "Materials/MaterialInstanceDynamic.h"
#include "Misc/FileHelper.h"
#include "Misc/Paths.h"
#include "SceneView.h"
#include "Widgets/SViewport.h"
#include "Serialization/JsonReader.h"
#include "Serialization/JsonSerializer.h"
#include "Serialization/JsonWriter.h"
using namespace nxp;
static constexpr double LOIN = 3000, SEUIL = 12, SORTIE = 16;   // cm : d'où l'on voit une porte ; où l'on passe, où l'on repasse

// ---- la porte ----------------------------------------------------------------------------------------------------------
ANxpPorte::ANxpPorte()
{
	PrimaryActorTick.bCanEverTick = false; SetReplicates(false); USceneComponent* R = CreateDefaultSubobject<USceneComponent>(TEXT("Racine")); SetRootComponent(R); R->SetMobility(EComponentMobility::Movable);
	Passage = CreateDefaultSubobject<UStaticMeshComponent>(TEXT("Passage")); Passage->SetupAttachment(R); Passage->SetCollisionEnabled(ECollisionEnabled::NoCollision); Passage->SetCastShadow(false);
	Arriere = CreateDefaultSubobject<USceneCaptureComponent2D>(TEXT("Arriere")); Arriere->SetupAttachment(R); Arriere->bCaptureEveryFrame = false; Arriere->bCaptureOnMovement = false; Arriere->bAlwaysPersistRenderingState = true; Arriere->CaptureSource = SCS_FinalColorLDR;
}
void ANxpPorte::Montrer(UTextureRenderTarget2D* Vue, bool bCourbe)
{
	if (!Mat)
	{
		Passage->SetStaticMesh(Carre()); Passage->SetRelativeTransform(FTransform(FQuat::Identity, FVector(0, 0, HAUT / 2), FVector(1, LARGE, HAUT))); Mat = UMaterialInstanceDynamic::Create(Matiere(TEXT("M_Porte")), this); Passage->SetMaterial(0, Mat); Arriere->HiddenActors.Add(this);
		const auto Bout = [&](const FVector& C, const FVector& T) { UStaticMeshComponent* M = NewObject<UStaticMeshComponent>(this); M->SetStaticMesh(Cube()); M->SetMaterial(0, Matiere(TEXT("M_Cadre"))); M->SetCollisionEnabled(ECollisionEnabled::NoCollision); M->SetupAttachment(GetRootComponent()); M->SetRelativeTransform(FTransform(FQuat::Identity, C, T)); M->RegisterComponent(); };
		Bout(FVector(0, -LARGE / 2 - BORD / 2, HAUT / 2), FVector(BORD, BORD, HAUT)); Bout(FVector(0, LARGE / 2 + BORD / 2, HAUT / 2), FVector(BORD, BORD, HAUT)); Bout(FVector(0, 0, HAUT + BORD / 2), FVector(BORD, LARGE + 2 * BORD, BORD)); Bout(FVector(0, 0, -1), FVector(BORD, LARGE + 2 * BORD, 4));
	}
	Mat->SetScalarParameterValue(TEXT("Allumee"), Vue ? 1 : 0); Mat->SetScalarParameterValue(TEXT("Courbe"), bCourbe ? 1 : 0); if (Vue) Mat->SetTextureParameterValue(TEXT("Vue"), Vue);
}

// ---- l'entrée : avant le jeu, et rien n'est pris hors de nos quelques cas -----------------------------------------------
class FNxpEntree : public IInputProcessor
{
public:
	TWeakObjectPtr<UNxpSubsystem> S; virtual void Tick(const float, FSlateApplication&, TSharedRef<ICursor>) override {}
	virtual bool HandleKeyDownEvent(FSlateApplication&, const FKeyEvent& E) override { return S.IsValid() && S->Touche(E, true); }
	virtual bool HandleKeyUpEvent(FSlateApplication&, const FKeyEvent& E) override { return S.IsValid() && S->Touche(E, false); }
	virtual bool HandleMouseMoveEvent(FSlateApplication&, const FPointerEvent& E) override { return S.IsValid() && S->Bouge(E.GetCursorDelta()); }
	virtual bool HandleMouseButtonDownEvent(FSlateApplication&, const FPointerEvent& E) override { return S.IsValid() && S->Souris(E.GetEffectingButton(), true); }
	virtual bool HandleMouseButtonDoubleClickEvent(FSlateApplication&, const FPointerEvent& E) override { return S.IsValid() && S->Souris(E.GetEffectingButton(), true); }
	virtual bool HandleMouseButtonUpEvent(FSlateApplication&, const FPointerEvent& E) override { return S.IsValid() && S->Souris(E.GetEffectingButton(), false); }
	virtual bool HandleMouseWheelOrGestureEvent(FSlateApplication&, const FPointerEvent& E, const FPointerEvent*) override { return S.IsValid() && S->Molette(E.GetWheelDelta()); }
	virtual const TCHAR* GetDebugName() const override { return TEXT("NexusPortes"); }
};
// la touche à la place de W, A, S, D sur un clavier américain, quelle que soit la disposition (scan 0x11, 0x1E, 0x1F, 0x20)
#if PLATFORM_WINDOWS
#include "Windows/AllowWindowsPlatformTypes.h"
#include <windows.h>
#include "Windows/HideWindowsPlatformTypes.h"
static FKey Place(const FKeyEvent& E) { static const TPair<UINT, FKey> T[] = { { 0x11, EKeys::W }, { 0x1E, EKeys::A }, { 0x1F, EKeys::S }, { 0x20, EKeys::D } }; if (E.GetKeyCode()) { const FKey K = E.GetKey(); for (auto& Q : T) if (MapVirtualKeyW(Q.Key, MAPVK_VSC_TO_VK) == E.GetKeyCode()) return Q.Value; if (K == EKeys::W || K == EKeys::A || K == EKeys::S || K == EKeys::D) return EKeys::Invalid; } return E.GetKey(); }
#else
static FKey Place(const FKeyEvent& E) { return E.GetKey(); }
#endif

bool UNxpSubsystem::ShouldCreateSubsystem(UObject* Outer) const { const UWorld* W = Cast<UWorld>(Outer); return W && (W->WorldType == EWorldType::Game || W->WorldType == EWorldType::PIE) && !IsRunningDedicatedServer() && !IsRunningCommandlet(); }
TStatId UNxpSubsystem::GetStatId() const { RETURN_QUICK_DECLARE_CYCLE_STAT(UNxpSubsystem, STATGROUP_Tickables); }
bool UNxpSubsystem::AuJeu() const
{
	if (bEssai) return true; const APlayerController* PC = GetWorld() ? GetWorld()->GetFirstPlayerController() : nullptr; if (!PC || PC->bShowMouseCursor || GetWorld()->IsPaused() || !FSlateApplication::IsInitialized()) return false;
	const UGameViewportClient* V = GetWorld()->GetGameViewport(); const TSharedPtr<SWidget> F = FSlateApplication::Get().GetUserFocusedWidget(0); return V && F.IsValid() && F == V->GetGameViewportWidget();
}
void UNxpSubsystem::Deinitialize()
{
	if (bDedans) Revenir(TEXT("la partie se ferme")); FWorldDelegates::OnWorldPostActorTick.Remove(Suite); if (Entree.IsValid() && FSlateApplication::IsInitialized()) FSlateApplication::Get().UnregisterInputPreProcessor(Entree); Entree.Reset();
	if (Ecran.IsValid()) if (UGameViewportClient* V = GetWorld()->GetGameViewport()) V->RemoveViewportWidgetContent(Ecran.ToSharedRef()); Ecran.Reset(); Fermer(); Hote.Reset(); if (Monde) { nx_monde_fermer(Monde); Monde = nullptr; } Super::Deinitialize();
}

// ---- nos portes, dans un fichier à nous : jamais dans la sauvegarde -------------------------------------------------------
FString UNxpSubsystem::Fichier() const { FString N; for (TCHAR C : Partie) N.AppendChar(FChar::IsAlnum(C) && C < 128 ? C : TEXT('-')); const FString E = FNxpEssai::Dossier(); return FPaths::ConvertRelativePathToFull((E.IsEmpty() ? FPaths::ProjectSavedDir() : E) / TEXT("NexusPortes") / FString::Printf(TEXT("%s-%08x.json"), *N.Left(40), FCrc::StrCrc32(*Partie))); }
void UNxpSubsystem::Charger()
{
	const AGameStateBase* G = GetWorld()->GetGameState(); if (!G) return; FString N; if (const FStrProperty* P = FindFProperty<FStrProperty>(G->GetClass(), TEXT("mReplicatedSessionName"))) { N = P->GetPropertyValue_InContainer(G); if (N.IsEmpty()) return; }
	Partie = N.IsEmpty() ? FString(TEXT("essai")) : N; bCharge = true; FString T; if (!FFileHelper::LoadFileToString(T, *Fichier())) return; TArray<TSharedPtr<FJsonValue>> L; if (!FJsonSerializer::Deserialize(TJsonReaderFactory<>::Create(T), L)) { IFileManager::Get().Move(*(Fichier() + TEXT(".illisible")), *Fichier()); return; }
	for (const auto& Q : L) { const TSharedPtr<FJsonObject>* O; if (!Q->TryGetObject(O) || Portes.Num() >= 64) continue; double X = 0, Y = 0, Z = 0, C = 0; FString E, M; (*O)->TryGetNumberField(TEXT("x"), X); (*O)->TryGetNumberField(TEXT("y"), Y); (*O)->TryGetNumberField(TEXT("z"), Z); (*O)->TryGetNumberField(TEXT("cap"), C); (*O)->TryGetStringField(TEXT("entree"), E); (*O)->TryGetStringField(TEXT("nom"), M); if (!E.IsEmpty()) Portes.Add({ FTransform(FRotator(0, C, 0), FVector(X, Y, Z)), E, M }); }
	UE_LOG(LogNexusPortes, Log, TEXT("%d portes dans cette partie"), Portes.Num());
}
void UNxpSubsystem::Sauver() const
{
	FString T; auto W = TJsonWriterFactory<>::Create(&T); W->WriteArrayStart(); for (const FNxpPorte& P : Portes) { const FVector L = P.T.GetLocation(); W->WriteObjectStart(); W->WriteValue(TEXT("x"), L.X); W->WriteValue(TEXT("y"), L.Y); W->WriteValue(TEXT("z"), L.Z); W->WriteValue(TEXT("cap"), P.T.Rotator().Yaw); W->WriteValue(TEXT("entree"), P.Entree); W->WriteValue(TEXT("nom"), P.Nom); W->WriteObjectEnd(); } W->WriteArrayEnd(); W->Close();
	const FString F = Fichier(); if (FFileHelper::SaveStringToFile(T, *(F + TEXT(".neuf")), FFileHelper::EEncodingOptions::ForceUTF8WithoutBOM)) IFileManager::Get().Move(*F, *(F + TEXT(".neuf")), true, true);
}
void UNxpSubsystem::Poser(const FTransform& T, const FString& E, const FString& N) { if (Portes.Num() >= 64) return; Portes.Add({ T, E, N }); Sauver(); }
void UNxpSubsystem::Oter(int32 I) { if (!Portes.IsValidIndex(I)) return; if (I == Active) Fermer(); else if (Active > I) Active--; Portes.RemoveAt(I); if (Acteurs.IsValidIndex(I)) { if (Acteurs[I]) Acteurs[I]->Destroy(); Acteurs.RemoveAt(I); } Sauver(); }

bool UNxpSubsystem::Ouvrir()
{
	if (Monde) return true; const FString Es = FNxpEssai::Dossier(), D = FPaths::ConvertRelativePathToFull((Es.IsEmpty() ? FPaths::ProjectSavedDir() : Es) / TEXT("NexusPortes") / TEXT("liaison")); IFileManager::Get().MakeDirectory(*D, true); const FString O = FPlatformMisc::GetEnvironmentVariable(TEXT("NXP_OPTIONS")); Monde = nx_monde_ouvrir(TCHAR_TO_UTF8(*D), O.IsEmpty() ? "{}" : TCHAR_TO_UTF8(*O)); return Monde != nullptr;
}
void UNxpSubsystem::Inviter(FString T) { T.TrimStartAndEndInline(); if (Ouvrir() && T.Len() < 200) nx_monde_inviter(Monde, TCHAR_TO_UTF8(*T)); }
void UNxpSubsystem::Fermer() { if (Active >= 0 && Acteurs.IsValidIndex(Active) && Acteurs[Active]) Acteurs[Active]->Montrer(nullptr, false); Scene.Reset(); bConstruite = false; if (Visite) { nx_visite_fermer(Visite); Visite = nullptr; } Active = -1; AvantX = 0; }

void UNxpSubsystem::Tick(float Dt)
{
	Super::Tick(Dt); UWorld* W = GetWorld(); if (!W || W->GetMapName().Contains(TEXT("Menu"))) return; APlayerController* PC = W->GetFirstPlayerController(); if (!PC || !PC->GetPawn() || !PC->IsLocalController() || !PC->PlayerCameraManager) return;
	if (!bCharge) { Charger(); if (!bCharge) return; }
	if (!Entree.IsValid() && FSlateApplication::IsInitialized()) { Entree = MakeShared<FNxpEntree>(); Entree->S = this; FSlateApplication::Get().RegisterInputPreProcessor(Entree, 0); Suite = FWorldDelegates::OnWorldPostActorTick.AddUObject(this, &UNxpSubsystem::Apres); }
	if (!Essai.IsValid()) Essai = FNxpEssai::Creer(this); if (Essai.IsValid()) Essai->Pas(Dt);
}
bool UNxpSubsystem::Projection(FMatrix& P, FIntPoint& T) const
{
	const ULocalPlayer* L = GetWorld()->GetFirstLocalPlayerFromController(); if (!L || !L->ViewportClient || !L->ViewportClient->Viewport) return false; FSceneViewProjectionData D; if (!L->GetProjectionData(L->ViewportClient->Viewport, D)) return false;
	P = D.ProjectionMatrix; T = D.GetConstrainedViewRect().Size(); return T.X > 16 && T.Y > 16;
}
static UTextureRenderTarget2D* Ajuster(TObjectPtr<UTextureRenderTarget2D>& R, FIntPoint T) { const double K = FMath::Min(1.0, 2560.0 / T.X); T = FIntPoint(FMath::RoundToInt(T.X * K), FMath::RoundToInt(T.Y * K)); if (!R) R = Toile(T); else if (R->SizeX != T.X || R->SizeY != T.Y) R->ResizeTarget(T.X, T.Y); return R; }

/// Une fois la caméra du jeu à sa place pour cette image.
void UNxpSubsystem::Apres(UWorld* W, ELevelTick, float Dt)
{
	if (W != GetWorld() || !bCharge) return; APlayerController* PC = W->GetFirstPlayerController(); if (!PC || !PC->GetPawn() || !PC->PlayerCameraManager) { if (bDedans) Revenir(TEXT("plus personne")); return; }
	if (Hote) { Hote->Image(Dt); if (!Hote->Avis.IsEmpty()) { Mot = Hote->Avis; MotFin = FPlatformTime::Seconds() + 4; Hote->Avis.Empty(); } }
	if (Portes.IsEmpty() && !bMenu && !Ecran.IsValid()) return; const double T0 = FPlatformTime::Seconds();
	while (Acteurs.Num() < Portes.Num()) { FActorSpawnParameters S; S.SpawnCollisionHandlingOverride = ESpawnActorCollisionHandlingMethod::AlwaysSpawn; S.ObjectFlags |= RF_Transient; ANxpPorte* A = W->SpawnActor<ANxpPorte>(ANxpPorte::StaticClass(), Portes[Acteurs.Num()].T, S); if (!A) return; A->Montrer(nullptr, false); Acteurs.Add(A); }
	if (Visite) { const int32 E = nx_visite_tour(Visite); if (E == 2) { const FString S = UTF8_TO_TCHAR(nx_visite_souci(Visite)); Mot = S.IsEmpty() ? TEXT("la liaison est coupée") : S; MotFin = T0 + 6; UE_LOG(LogNexusPortes, Warning, TEXT("univers rompu : %s"), *Mot); if (bDedans) Revenir(*Mot); Fermer(); Ratee = T0 + 8; } else if (E == 1 && !Scene) { Scene = MakeUnique<FNxpScene>(Visite, W->GetGameInstance()); bConstruite = false; } }
	if (Scene && !bConstruite) bConstruite = Scene->Avancer(bEssai ? 30 : 4);
	if (bDedans) Interieur(Dt); else Dehors(Dt);
	Afficher(); if (Couts.Num() < 100000 && bConstruite) Couts.Add((FPlatformTime::Seconds() - T0) * 1000);
}
void UNxpSubsystem::Dehors(float Dt)
{
	APlayerController* PC = GetWorld()->GetFirstPlayerController(); const FTransform Cam(PC->PlayerCameraManager->GetCameraRotation(), PC->PlayerCameraManager->GetCameraLocation()); int32 Pres = -1; double D = LOIN;
	for (int32 I = 0; I < Portes.Num(); I++) { const double Q = FVector::Dist(Portes[I].T.GetLocation(), Cam.GetLocation()) * (I == Active ? .8 : 1); if (Q < D) { D = Q; Pres = I; } }
	if (Pres != Active) { Fermer(); Active = Pres; }
	if (Active < 0) return; const FNxpPorte& P = Portes[Active];
	if (!Visite) { if (FPlatformTime::Seconds() < Ratee || !Ouvrir()) return; Visite = nx_visite_ouvrir(Monde, TCHAR_TO_UTF8(*P.Entree)); if (!Visite) { Ratee = FPlatformTime::Seconds() + 8; Mot = TEXT("cette adresse n'est pas celle d'un univers"); MotFin = FPlatformTime::Seconds() + 6; } return; }
	if (!bConstruite) return; const FTransform R = Cam.GetRelativeTransform(P.T); const FVector E = R.GetLocation(); const double Avant = AvantX; AvantX = E.X;
	if (Avant < -SEUIL && E.X >= -SEUIL && Avant > -200 && FMath::Abs(E.Y) < LARGE / 2 && E.Z > 0 && E.Z < HAUT && (bEssai || AuJeu())) { Entrer(Cam); if (bDedans) { Interieur(0); return; } }
	const bool bVoir = E.X < 0 && (R.GetRotation().GetForwardVector().X > -.6); if (!bVoir) return;
	FMatrix Pr; FIntPoint T; if (!Projection(Pr, T)) return; UTextureRenderTarget2D* V = Ajuster(Vue, T); const FTransform O = R * Scene->Porte;
	// le plan proche : tout ce qui est devant le passage n'existe pas ; le coin le plus proche du cadre dit où il commence
	double Z = 1e9; for (int32 K = 0; K < 4; K++) Z = FMath::Min(Z, R.InverseTransformPosition(FVector(0, K & 1 ? LARGE / 2 : -LARGE / 2, K & 2 ? HAUT : 0)).X);
	Scene->Image(O.GetLocation()); Scene->Filmer(O, Pr, Z - 2, V); Acteurs[Active]->Montrer(V, Scene->Infos.jeu == 0 || true);
}
void UNxpSubsystem::Entrer(const FTransform& Cam)
{
	APlayerController* PC = GetWorld()->GetFirstPlayerController(); APawn* A = PC->GetPawn(); const FTransform& P = Portes[Active].T; FVector F = A->GetActorLocation(); F.Z = FMath::Max(P.GetLocation().Z, A->GetNavAgentLocation().Z); Oeil = Cam.GetLocation().Z - F.Z;
	const FTransform R = Cam.GetRelativeTransform(P) * Scene->Porte; FVector S = R.GetLocation(); S.Z -= Oeil; const FVector E = Scene->Porte.TransformVector(P.InverseTransformVector(A->GetVelocity())); double p[3], e[3]; Dela(S, p); Dela(E, e); const FRotator Ro = R.Rotator(); Cap = Ro.Yaw; Tangage = Ro.Pitch;
	nx_entrer(Visite, p, e, float(LacetDe(Cap))); bDedans = true; AvantX = 0; bTir = false; MenuTexte.Empty(); Pion = A->GetActorLocation(); PC->FlushPressedKeys(); if (UPawnMovementComponent* M = A->GetMovementComponent()) M->StopMovementImmediately();
	GetWorld()->GetGameViewport()->bDisableWorldRendering = true; UE_LOG(LogNexusPortes, Log, TEXT("entré dans « %s »"), *Portes[Active].Nom);
}
void UNxpSubsystem::Revenir(const TCHAR* Pourquoi)
{
	if (!bDedans) return; bDedans = false; bTir = false; MenuTexte.Empty(); if (Visite) nx_sortir(Visite); if (UGameViewportClient* V = GetWorld()->GetGameViewport()) V->bDisableWorldRendering = false; if (Ecran.IsValid()) Ecran->Calques->L.Reset(); UE_LOG(LogNexusPortes, Log, TEXT("revenu : %s"), Pourquoi);
	APlayerController* PC = GetWorld()->GetFirstPlayerController(); APawn* A = PC ? PC->GetPawn() : nullptr; if (!A || !Portes.IsValidIndex(Active) || !Scene) return; const FTransform& P = Portes[Active].T;
	// par la porte : là où l'on repasse, dans le même sens. Autrement (touche, coupure) : devant la porte, dos à elle.
	FVector L = Scene->Porte.InverseTransformPosition(Pieds); double C = Cap - Scene->Porte.Rotator().Yaw; if (L.X > 20 || L.X < -100 || FMath::Abs(L.Y) > LARGE / 2) { L = FVector(-60, 0, 0); C = 180; } L.X = FMath::Min(L.X, -SORTIE); L.Y = FMath::Clamp(L.Y, -LARGE / 2 + 40, LARGE / 2 - 40);
	const FVector D = P.TransformPosition(FVector(L.X, L.Y, 0)); if (FVector::Dist2D(Pion, A->GetActorLocation()) < 300) A->TeleportTo(FVector(D.X, D.Y, A->GetActorLocation().Z), A->GetActorRotation(), false, true); PC->SetControlRotation(FRotator(Tangage, P.Rotator().Yaw + C, 0)); AvantX = -SORTIE; PC->FlushPressedKeys();
	for (const FKey& K : { EKeys::W, EKeys::A, EKeys::S, EKeys::D, EKeys::LeftShift }) if (Tenue(K)) PC->InputKey(FInputKeyEventArgs::CreateSimulated(K, IE_Pressed, 1.f));
}
void UNxpSubsystem::Interieur(float Dt)
{
	APlayerController* PC = GetWorld()->GetFirstPlayerController(); APawn* A = PC->GetPawn(); if (FVector::Dist2D(Pion, A->GetActorLocation()) > 300) { Revenir(TEXT("notre corps a bougé")); return; }
	float L; if (nx_regard(Visite, &L)) Cap = CapDe(L); const float Av = float(Tenue(EKeys::W) || Tenue(EKeys::Up)) - float(Tenue(EKeys::S) || Tenue(EKeys::Down)), Co = float(Tenue(EKeys::A) || Tenue(EKeys::Left)) - float(Tenue(EKeys::D) || Tenue(EKeys::Right));
	nx_marcher(Visite, Av, Co, uint8((Tenue(EKeys::SpaceBar) ? 1 : 0) | (Tenue(EKeys::LeftShift) ? 2 : 0) | (bTir && Scene->Infos.jeu ? 4 : 0) | (Tenue(EKeys::E) && Scene->Infos.jeu ? 8 : 0)), float(LacetDe(Cap)));
	double Q[4]; nx_pieds(Visite, Q); Pieds = Vers(Q); Oeil = FMath::FInterpTo(Oeil, Q[3] * 100, Dt, 8); FTransform O(FRotator(Tangage, Cap, 0), Pieds + FVector(0, 0, Oeil)); const FVector E = Scene->Porte.InverseTransformPosition(O.GetLocation());
	const double Hier = AvantX; AvantX = E.X;
	if ((E.X < -SORTIE || (Hier > 3 && E.X <= 3)) && E.X > -200 && FMath::Abs(E.Y) < LARGE / 2 && E.Z > 0 && E.Z < HAUT) { Revenir(TEXT("par la porte")); return; }
	const char* M = nx_menu(Visite); if (M) Menu(UTF8_TO_TCHAR(M)); FMatrix Pr; FIntPoint T; if (!Projection(Pr, T)) return; UTextureRenderTarget2D* V = Ajuster(Vue, T); const FVector Re = O.GetRotation().GetForwardVector();
	if (Scene->Visible(O.GetLocation(), Re))
	{
		// chez nous, vu d'ici par la porte
		UTextureRenderTarget2D* B = Ajuster(VueArriere, T / 2); const FTransform R = O.GetRelativeTransform(Scene->Porte), C = R * Portes[Active].T; double Z = 1e9; for (int32 K = 0; K < 4; K++) Z = FMath::Min(Z, R.InverseTransformPosition(FVector(0, K & 1 ? LARGE / 2 : -LARGE / 2, K & 2 ? HAUT : 0)).X);
		USceneCaptureComponent2D* Ca = Acteurs[Active]->Arriere; Ca->SetWorldLocationAndRotation(C.GetLocation(), C.GetRotation()); FMatrix Pb = Pr; Pb.M[3][2] = FMath::Max(1.0, Z - 2); Ca->bUseCustomProjectionMatrix = true; Ca->CustomProjectionMatrix = Pb; Ca->TextureTarget = B; Ca->HiddenActors.SetNum(1); Ca->HiddenActors.Add(A); Ca->CaptureScene(); Scene->Retour(B);
	}
	Scene->Image(O.GetLocation()); Scene->Filmer(O, Pr, 4, V);
}

// ---- les touches -------------------------------------------------------------------------------------------------------
bool UNxpSubsystem::Touche(const FKeyEvent& Ev, bool bBas)
{
	const FKey K = Ev.GetKey(), P = Place(Ev); if (!bBas) { Bas.Remove(P.IsValid() ? P : K); Bas.Remove(K); return bDedans; } if (P.IsValid()) Bas.Add(P); const bool bNeuf = !Ev.IsRepeat();
	if (bDedans)
	{
		if (Ev.IsAltDown() || K == EKeys::LeftAlt || K == EKeys::F11) return false; if (!bNeuf) return true; int32 N = -1; static const FKey Ch[] = { EKeys::One, EKeys::Two, EKeys::Three, EKeys::Four, EKeys::Five, EKeys::Six, EKeys::Seven, EKeys::Eight, EKeys::Nine }; for (int32 I = 0; I < 9; I++) if (K == Ch[I]) N = I;
		if (K == EKeys::Escape) { if (!MenuTexte.IsEmpty()) MenuTexte.Empty(); else Revenir(TEXT("à sa demande")); }
		else if (N >= 0 && !MenuTexte.IsEmpty()) { if (MenuBoutons.IsValidIndex(N)) nx_bouton(Visite, TCHAR_TO_UTF8(*MenuId), TCHAR_TO_UTF8(*MenuBoutons[N])); }
		else if (N >= 0) nx_impulsion(Visite, uint8((N + 1) << 4)); else if (K == EKeys::SpaceBar) nx_impulsion(Visite, 1);
		else if (K == EKeys::E) { if (!MenuTexte.IsEmpty()) MenuTexte.Empty(); else if (Scene->Infos.jeu) nx_impulsion(Visite, 8); else if (Scene->EnBlocs()) Main(0); else Souris(EKeys::LeftMouseButton, true); }
		return true;
	}
	if (!AuJeu()) { bMenu = false; return false; }
	if (K == EKeys::J && bNeuf) { bMenu = !bMenu; if (bMenu) { Ouvrir(); Curseur = 0; Lister(); } return true; }
	if (!bMenu) return false;
	if (K == EKeys::Escape) bMenu = false;
	else if (K == EKeys::Down || K == EKeys::Up) { if (Choix.Num()) Curseur = (Curseur + (K == EKeys::Down ? 1 : Choix.Num() - 1)) % Choix.Num(); }
	else if (K == EKeys::V && Monde) { FString T; FPlatformApplicationMisc::ClipboardPaste(T); Inviter(T); }
	else if (K == EKeys::Delete || K == EKeys::BackSpace) { if (Active >= 0) { Oter(Active); Mot = TEXT("Porte enlevée"); MotFin = FPlatformTime::Seconds() + 3; } bMenu = false; }
	else if (K == EKeys::Enter && Choix.IsValidIndex(Curseur) && Choix[Curseur].Entree.StartsWith(TEXT("*")) && Choix[Curseur].Entree != TEXT("*ici")) Reglage(Choix[Curseur].Entree);
	else if (K == EKeys::Enter && Choix.IsValidIndex(Curseur))
	{
		// devant soi, au sol, face à soi
		APlayerController* PC = GetWorld()->GetFirstPlayerController(); APawn* A = PC->GetPawn(); const FRotator R(0, PC->GetControlRotation().Yaw, 0); const FVector D = A->GetNavAgentLocation() + R.Vector() * 350; FHitResult H; FCollisionQueryParams Q; Q.AddIgnoredActor(A); const bool bSol = GetWorld()->LineTraceSingleByChannel(H, D + FVector(0, 0, 150), D - FVector(0, 0, 400), ECC_Visibility, Q);
		if ((bSol || bEssai) && Choix[Curseur].Entree == TEXT("*ici")) { Accueillir(FTransform(R + FRotator(0, 180, 0), bSol ? H.Location : D)); bMenu = false; } else if (bSol || bEssai) { Poser(FTransform(R, bSol ? H.Location : D), Choix[Curseur].Entree, Choix[Curseur].Nom); bMenu = false; } else { Mot = TEXT("Pas de sol ici pour une porte"); MotFin = FPlatformTime::Seconds() + 3; }
	}
	else return false; return true;
}
void UNxpSubsystem::Main(uint8 Quoi) { double R[3]; const FVector D = FRotator(Tangage, Cap, 0).Vector(); R[0] = D.X; R[1] = D.Z; R[2] = D.Y; nx_main(Visite, R, Quoi); }
bool UNxpSubsystem::Souris(const FKey& K, bool bBas)
{
	if (!bDedans) return false; if (K == EKeys::RightMouseButton && bBas && Scene && Scene->EnBlocs()) Main(2); if (K == EKeys::LeftMouseButton) { bTir = bBas; if (bBas && Scene) { if (Scene->Infos.jeu) nx_impulsion(Visite, 4); else if (Scene->EnBlocs()) Main(1); else { double O[3], R[3]; const FRotator V(Tangage, Cap, 0); Dela(Pieds + FVector(0, 0, Oeil), O); const FVector D = V.Vector(); R[0] = D.X; R[1] = D.Z; R[2] = D.Y; nx_cible(Visite, O, R, true); } } } return true;
}
bool UNxpSubsystem::Bouge(const FVector2D& D) { if (!bDedans) return false; Cap = FRotator::NormalizeAxis(Cap + D.X * .12); Tangage = FMath::Clamp(Tangage - D.Y * .12, -89.0, 89.0); return true; }
bool UNxpSubsystem::Molette(float D) { if (bMenu && Choix.Num()) { Curseur = (Curseur + (D < 0 ? 1 : Choix.Num() - 1)) % Choix.Num(); return true; } return bDedans; }

// ---- ce qu'on écrit à l'écran ---------------------------------------------------------------------------------------------
void UNxpSubsystem::Accueillir(const FTransform& T) { if (Ouvrir() && !Hote) Hote = MakeShared<FNxpHote>(GetWorld(), Monde, T, false, false); }
void UNxpSubsystem::Reglage(const FString& Q)
{
	if (!Hote) return; if (Q == TEXT("*code")) { if (!Hote->Invitation.IsEmpty()) { FPlatformApplicationMisc::ClipboardCopy(*Hote->Invitation); Mot = TEXT("Invitation copiée"); MotFin = FPlatformTime::Seconds() + 3; bMenu = false; } }
	else if (Q == TEXT("*tous")) Hote->Regler(!Hote->bTous, Hote->bMachines); else if (Q == TEXT("*machines")) Hote->Regler(Hote->bTous, !Hote->bMachines); else if (Q == TEXT("*fin")) { Hote.Reset(); Curseur = 0; }
}
void UNxpSubsystem::Lister()
{
	Choix.Reset(); Texte.Empty(); if (!Monde) return;
	if (!Hote) Choix.Add({ TEXT("*ici"), TEXT("Accueillir ici") });
	else
	{
		if (Hote->Ouvert() && !Hote->Invitation.IsEmpty()) Choix.Add({ TEXT("*code"), TEXT("Copier l'invitation") });
		Choix.Add({ TEXT("*tous"), Hote->bTous ? TEXT("Peut venir : tout le monde") : TEXT("Peut venir : avec l'invitation") }); Choix.Add({ TEXT("*machines"), Hote->bMachines ? TEXT("Les visiteurs arrêtent et relancent les machines : oui") : TEXT("Les visiteurs arrêtent et relancent les machines : non") });
		Choix.Add({ TEXT("*fin"), Hote->Ouvert() ? FString::Printf(TEXT("Fermer chez moi  (%d ici)"), Hote->Venus()) : FString(Hote->Souci.IsEmpty() ? TEXT("Fermer chez moi  (ça s'ouvre…)") : TEXT("Fermer chez moi  (pas de liaison)")) });
	} TSharedPtr<FJsonObject> O; const char* J = nx_monde_univers(Monde); if (!J || !FJsonSerializer::Deserialize(TJsonReaderFactory<>::Create(FString(UTF8_TO_TCHAR(J))), O) || !O) return; O->TryGetStringField(TEXT("avis"), Texte); const TArray<TSharedPtr<FJsonValue>>* L;
	if (O->TryGetArrayField(TEXT("univers"), L)) for (const auto& Q : *L)
	{
		const TSharedPtr<FJsonObject>* U; if (!Q->TryGetObject(U)) continue; FString E, N; (*U)->TryGetStringField(TEXT("entree"), E); (*U)->TryGetStringField(TEXT("nom"), N); if (!E.StartsWith(TEXT("scene:"))) continue; TArray<FString> Ps; const TArray<TSharedPtr<FJsonValue>>* P;
		if ((*U)->TryGetArrayField(TEXT("portes"), P)) for (const auto& X : *P) { FString I; const TSharedPtr<FJsonObject>* K; if (X->TryGetObject(K)) (*K)->TryGetStringField(TEXT("id"), I); else X->TryGetString(I); if (!I.IsEmpty() && I != TEXT("sortie") && Ps.Num() < 4) Ps.Add(I); }
		if (Ps.IsEmpty()) Ps.Add(TEXT("")); for (const FString& I : Ps) Choix.Add({ E.Contains(TEXT("|")) || I.IsEmpty() ? E : E + TEXT("|") + I, Ps.Num() > 1 ? N + TEXT(" · ") + I : N });
	}
	Curseur = FMath::Clamp(Curseur, 0, FMath::Max(0, Choix.Num() - 1));
}
void UNxpSubsystem::Menu(const FString& J)
{
	TSharedPtr<FJsonObject> O; if (!FJsonSerializer::Deserialize(TJsonReaderFactory<>::Create(J), O) || !O) return; MenuBoutons.Reset(); MenuTexte.Empty(); O->TryGetStringField(TEXT("titre"), MenuTexte); O->TryGetStringField(TEXT("id"), MenuId); MenuTexte = MenuTexte.Left(40) + TEXT("\n"); const TArray<TSharedPtr<FJsonValue>>* L; int32 N = 0;
	if (O->TryGetArrayField(TEXT("lignes"), L)) for (const auto& Q : *L) { const TSharedPtr<FJsonObject>* X; if (!Q->TryGetObject(X) || ++N > 16) continue; FString T, B; if ((*X)->TryGetStringField(TEXT("bouton"), B)) { (*X)->TryGetStringField(TEXT("nom"), T); MenuBoutons.Add(B); MenuTexte += FString::Printf(TEXT("\n[%d]  %s"), MenuBoutons.Num(), *T.Left(60)); } else if ((*X)->TryGetStringField(TEXT("texte"), T)) MenuTexte += TEXT("\n") + T.Left(60); }
}
void UNxpSubsystem::Afficher()
{
	FString B, P; const double T = FPlatformTime::Seconds();
	if (T < MotFin) B = Mot;
	else if (bDedans) { if (T < Reprise) B = TEXT("Échap : revenir à la porte"); if (!Scene->Infos.jeu && MenuTexte.IsEmpty()) { double O[3], R[3]; Dela(Pieds + FVector(0, 0, Oeil), O); const FVector D = FRotator(Tangage, Cap, 0).Vector(); R[0] = D.X; R[1] = D.Z; R[2] = D.Y; if (const char* C = nx_cible(Visite, O, R, false)) B = FString(TEXT("[E]  ")) + UTF8_TO_TCHAR(C); } P = MenuTexte; }
	else { Reprise = T + 5; if (Active >= 0 && !bConstruite && AvantX == 0) { const double L = FVector::Dist(Portes[Active].T.GetLocation(), GetWorld()->GetFirstPlayerController()->PlayerCameraManager->GetCameraLocation()); if (L < 900) B = FString::Printf(TEXT("%s  %d %%"), *Portes[Active].Nom, Visite ? int32(nx_visite_avancement(Visite) * 100) : 0); } }
	if (bMenu) { Lister(); P = Hote ? TEXT("Chez moi\n") : TEXT(""); bool bVers = false; for (int32 I = 0; I < Choix.Num() && I < 18; I++) { if (!bVers && !Choix[I].Entree.StartsWith(TEXT("*"))) { bVers = true; P += TEXT("\n\nUne porte vers…\n"); } P += (I == Curseur ? TEXT("\n>   ") : TEXT("\n     ")) + Choix[I].Nom; } if (!bVers) P += TEXT("\n\n(aucun autre univers ouvert pour l'instant)"); if (!Texte.IsEmpty()) P += TEXT("\n\n") + Texte; P += TEXT("\n\n↑ ↓ choisir   Entrée   V coller une invitation"); if (Active >= 0) P += TEXT("   Suppr enlever la porte proche"); }
	if (!Ecran.IsValid()) { if (B.IsEmpty() && P.IsEmpty() && !bDedans) return; Ecran = SNew(SNxpEcran); GetWorld()->GetGameViewport()->AddViewportWidgetContent(Ecran.ToSharedRef(), 10000); }
	Ecran->Dire(B, P, bDedans ? Vue.Get() : nullptr, bDedans && !Scene->Infos.jeu); auto& L = Ecran->Calques->L; L.Reset(); if (!bDedans) return; uint32 N; const NxCalque* C = nx_calques(Visite, &N);
	for (uint32 I = 0; I < N; I++) { FNxpCalqueVu Q; Q.Image = nullptr; if (C[I].image >= 0) { Q.Image = Scene->Image(C[I].image); if (!Q.Image) continue; } Q.Cadre = FVector4f(C[I].cadre[0], C[I].cadre[1], C[I].cadre[2], C[I].cadre[3]); Q.Uv = FVector4f(C[I].uv[0], C[I].uv[1], C[I].uv[2], C[I].uv[3]); Q.Couleur = FLinearColor(FMath::Pow(C[I].couleur[0], 2.2f), FMath::Pow(C[I].couleur[1], 2.2f), FMath::Pow(C[I].couleur[2], 2.2f), C[I].couleur[3]); L.Add(Q); }
}
