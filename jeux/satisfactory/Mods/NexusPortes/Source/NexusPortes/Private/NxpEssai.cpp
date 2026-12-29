#include "NxpEssai.h"
#include "NxpHote.h"
#include "NxpScene.h"
#include "NxpSubsystem.h"
#include "Components/BoxComponent.h"
#include "Components/DirectionalLightComponent.h"
#include "Components/SkyLightComponent.h"
#include "Components/StaticMeshComponent.h"
#include "Engine/DirectionalLight.h"
#include "Engine/TextureCube.h"
#include "Engine/World.h"
#include "Framework/Application/SlateApplication.h"
#include "GameFramework/Pawn.h"
#include "GameFramework/PlayerController.h"
#include "Materials/MaterialInstanceDynamic.h"
#include "Misc/FileHelper.h"
#include "Misc/Paths.h"
#include "Kismet/KismetRenderingLibrary.h"
#include "Async/Async.h"
#include "Engine/GameViewportClient.h"
#include "ImageUtils.h"
#include "UnrealClient.h"

TSharedPtr<FNxpEssai> FNxpEssai::Creer(UNxpSubsystem* S)
{
	static const FString F = FPlatformMisc::GetEnvironmentVariable(TEXT("NXP_ESSAI")); if (F.IsEmpty()) return nullptr;
	TSharedPtr<FNxpEssai> E = MakeShared<FNxpEssai>(); E->S = S; if (!FFileHelper::LoadFileToStringArray(E->Lignes, *F)) return nullptr; S->bEssai = true; E->Decor(); UE_LOG(LogNexusPortes, Log, TEXT("essai : %d ordres"), E->Lignes.Num()); return E;
}
FString FNxpEssai::Dossier() { static const FString F = FPlatformMisc::GetEnvironmentVariable(TEXT("NXP_ESSAI")); return F.IsEmpty() ? FString() : FPaths::ConvertRelativePathToFull(FPaths::ProjectSavedDir() / TEXT("nxp-essais") / FPaths::GetBaseFilename(F)); }
void FNxpEssai::Decor()
{
	// une cour à nous : un sol, quatre blocs de couleur pour se repérer
	UWorld* W = S->GetWorld(); const auto Bloc = [&](const FVector& C, const FVector& T, const FLinearColor& Q) {
		AActor* A = W->SpawnActor<AActor>(); UBoxComponent* B = NewObject<UBoxComponent>(A); A->SetRootComponent(B); B->SetBoxExtent(T / 2); B->SetCollisionEnabled(ECollisionEnabled::QueryOnly); B->SetCollisionResponseToAllChannels(ECR_Block); B->RegisterComponent(); A->SetActorLocation(C);
		UStaticMeshComponent* M = NewObject<UStaticMeshComponent>(A); M->SetStaticMesh(nxp::Cube()); M->SetupAttachment(B); M->SetRelativeScale3D(T); UMaterialInstanceDynamic* G = UMaterialInstanceDynamic::Create(nxp::Matiere(TEXT("M_S_Plein")), A); G->SetVectorParameterValue(TEXT("Couleur"), Q); M->SetMaterial(0, G); M->SetCollisionEnabled(ECollisionEnabled::NoCollision); M->RegisterComponent(); };
	Bloc(FVector(0, 0, -10), FVector(6000, 6000, 20), FLinearColor(.25f, .27f, .22f)); Bloc(FVector(900, 700, 150), FVector(300, 300, 300), FLinearColor(.6f, .15f, .1f)); Bloc(FVector(900, -700, 100), FVector(200, 400, 200), FLinearColor(.1f, .3f, .6f)); Bloc(FVector(-900, 500, 200), FVector(200, 200, 400), FLinearColor(.6f, .5f, .1f)); Bloc(FVector(-900, -500, 75), FVector(400, 200, 150), FLinearColor(.2f, .5f, .2f));
	{ AActor* A = W->SpawnActor<AActor>(); UStaticMeshComponent* M = NewObject<UStaticMeshComponent>(A); A->SetRootComponent(M); M->SetStaticMesh(nxp::Cube()); UMaterialInstanceDynamic* G = UMaterialInstanceDynamic::Create(nxp::Matiere(TEXT("M_Ciel")), A); G->SetVectorParameterValue(TEXT("Haut"), FLinearColor(.06f, .16f, .42f)); G->SetVectorParameterValue(TEXT("Horizon"), FLinearColor(.45f, .6f, .75f)); G->SetVectorParameterValue(TEXT("Bas"), FLinearColor(.2f, .22f, .2f)); M->SetMaterial(0, G); M->SetCastShadow(false); M->SetCollisionEnabled(ECollisionEnabled::NoCollision); M->RegisterComponent(); M->SetWorldScale3D(FVector(400000)); }
	ADirectionalLight* L = W->SpawnActor<ADirectionalLight>(FVector::ZeroVector, FRotator(-50, 35, 0)); L->GetLightComponent()->SetMobility(EComponentMobility::Movable); L->GetLightComponent()->SetIntensity(3.f);
	AActor* Ci = W->SpawnActor<AActor>(); USkyLightComponent* K = NewObject<USkyLightComponent>(Ci); Ci->SetRootComponent(K); K->SetMobility(EComponentMobility::Movable); K->SourceType = SLS_SpecifiedCubemap; K->Cubemap = LoadObject<UTextureCube>(nullptr, TEXT("/Engine/EngineResources/GrayLightTextureCube.GrayLightTextureCube")); K->SetIntensity(1.f); K->RegisterComponent(); W->Exec(W, TEXT("DisableAllScreenMessages"));
}
void FNxpEssai::Pas(float Dt)
{
	if (Film > 0)
	{
		// chaque image part se ranger sur un autre fil : le jeu ne l'attend pas
		if (!Prise.IsValid()) Prise = UGameViewportClient::OnScreenshotCaptured().AddLambda([this](int32 L, int32 H, const TArray<FColor>& C) {
			const FString F = Dossier() / TEXT("photos") / FilmNom / FString::Printf(TEXT("%04d.png"), FilmN++); FilmTemps += FString::Printf(TEXT("%.4f\n"), FPlatformTime::Seconds() - Debut); EnCours->Increment();
			Async(EAsyncExecution::ThreadPool, [F, L, H, Px = TArray<FColor>(C), K = EnCours]() mutable { for (FColor& Q : Px) Q.A = 255; TArray64<uint8> P; FImageUtils::PNGCompressImageArray(L, H, Px, P); FFileHelper::SaveArrayToFile(P, *F); K->Decrement(); }); });
		FScreenshotRequest::RequestScreenshot(TEXT("film"), true, false);
		if (--Film == 0) FFileHelper::SaveStringToFile(FilmTemps, *(Dossier() / TEXT("photos") / FilmNom / TEXT("temps.txt")));
	}
	else if (Prise.IsValid() && EnCours->GetValue() == 0) { UGameViewportClient::OnScreenshotCaptured().Remove(Prise); Prise.Reset(); }
	if (Tourne > 0) { const double Q = FMath::Min(double(Dt), Tourne); Tourne -= Q; if (S->Dedans()) S->Cap += Vitesse * Q; else if (APlayerController* P = S->GetWorld()->GetFirstPlayerController()) P->SetControlRotation(P->GetControlRotation() + FRotator(0, Vitesse * Q, 0)); }
	// le pion du moteur ne connaît pas nos touches : on le fait marcher pour lui
	if (!S->Dedans() && S->Tenue(EKeys::W)) if (APlayerController* PC = S->GetWorld()->GetFirstPlayerController()) PC->GetPawn()->AddMovementInput(FRotator(0, PC->GetControlRotation().Yaw, 0).Vector(), .4f);
	if ((Attente -= Dt) > 0 || I >= Lignes.Num()) return; const FString L = Lignes[I++].TrimStartAndEnd(); if (L.IsEmpty() || L.StartsWith(TEXT("#"))) return; TArray<FString> O; L.ParseIntoArrayWS(O); Attente = .1; Ordre(O);
}
void FNxpEssai::Ordre(const TArray<FString>& O)
{
	const auto N = [&](int32 K) { return O.IsValidIndex(K) ? FCString::Atod(*O[K]) : 0.0; }; const FString& C = O[0]; FSlateApplication& A = FSlateApplication::Get(); APlayerController* PC = S->GetWorld()->GetFirstPlayerController(); const FModifierKeysState Mo;
	const auto Cle = [&](const FString& T, bool bBas) { const FKeyEvent E(FKey(*T), Mo, 0, false, 0, 0); if (bBas) A.ProcessKeyDownEvent(E); else A.ProcessKeyUpEvent(E); };
	const auto Dit = [&](bool b, const FString& T) { UE_LOG(LogNexusPortes, Log, TEXT("ESSAI %s : %s"), b ? TEXT("OK") : TEXT("RATÉ"), *T); };
	if (C == TEXT("attendre")) Attente = N(1);
	else if (C == TEXT("camera")) { PC->GetPawn()->SetActorLocation(FVector(N(1), N(2), N(3))); PC->SetControlRotation(FRotator(N(5), N(4), 0)); }
	else if (C == TEXT("poser")) S->Poser(FTransform(FRotator(0, N(4), 0), FVector(N(1), N(2), N(3))), O[5], O.IsValidIndex(6) ? O[6] : TEXT("essai"));
	else if (C == TEXT("inviter")) S->Inviter(O[1]);
	else if (C == TEXT("jusqua")) { if (Limite == 0) Limite = FPlatformTime::Seconds() + 8; const bool b = S->Dedans() == (N(1) != 0); if (b || FPlatformTime::Seconds() > Limite) { Dit(b, b ? TEXT("passé") : TEXT("pas passé")); Limite = 0; Attente = 0; } else { I--; Attente = 0; } }
	else if (C == TEXT("choix")) { if (Limite == 0) Limite = FPlatformTime::Seconds() + 30; const int32 K = S->Choix.IndexOfByPredicate([&](const FNxpChoix& Q) { return Q.Nom.Contains(O[1]); }); if (K >= 0) { S->Curseur = K; Dit(true, TEXT("au menu : ") + S->Choix[K].Nom); Limite = 0; } else if (FPlatformTime::Seconds() > Limite) { Dit(false, FString::Printf(TEXT("pas au menu (%d univers)"), S->Choix.Num())); Limite = 0; } else { I--; Attente = .1; } }
	else if (C == TEXT("prete")) { if (Limite == 0) Limite = FPlatformTime::Seconds() + (O.IsValidIndex(1) ? N(1) : 30); if (S->Prete()) { Dit(true, FString::Printf(TEXT("scène prête, %d dessins, %.0f ms de construction"), S->Scene->Dessins, S->Scene->MsConstruire)); Limite = 0; } else if (FPlatformTime::Seconds() > Limite) { Dit(false, TEXT("scène pas prête : ") + S->Mot); Limite = 0; } else { I--; Attente = .05; } }
	else if (C == TEXT("touche")) { Cle(O[1], true); Cle(O[1], false); }
	else if (C == TEXT("tenir")) Cle(O[1], true); else if (C == TEXT("lacher")) Cle(O[1], false);
	else if (C == TEXT("regard")) { if (S->Dedans()) { S->Cap = N(1); S->Tangage = N(2); } else PC->SetControlRotation(FRotator(N(2), N(1), 0)); }
	else if (C == TEXT("souris")) S->Bouge(FVector2D(N(1), N(2)));
	else if (C == TEXT("bouton")) S->Souris(EKeys::LeftMouseButton, N(1) != 0);
	else if (C == TEXT("main")) S->Main(uint8(N(1)));
	else if (C == TEXT("photo")) { FScreenshotRequest::RequestScreenshot(Dossier() / TEXT("photos") / O[1] + TEXT(".png"), true, false); Attente = .5; }
	else if (C == TEXT("mire")) { if (S->Prete()) S->Scene->Mire(FTransform(FRotator(S->Tangage, S->Cap, 0), S->Pieds + FVector(0, 0, 162))); }
	else if (C == TEXT("toile")) { if (S->VueArriere) UKismetRenderingLibrary::ExportRenderTarget(S->GetWorld(), S->VueArriere, Dossier() / TEXT("photos"), O[1] + TEXT(".png")); }
	else if (C == TEXT("tourner")) { Tourne = N(2); Vitesse = N(1) / N(2); }
	else if (C == TEXT("vers")) { const FVector D = FVector(N(1), N(2), N(3)) - S->Pieds - FVector(0, 0, 162); S->Cap = D.Rotation().Yaw; S->Tangage = D.Rotation().Pitch; }
	else if (C == TEXT("film")) { FilmNom = O[1]; Film = int32(N(2)); FilmN = 0; FilmTemps.Empty(); Debut = FPlatformTime::Seconds(); Attente = 0; }
	else if (C == TEXT("dedans")) Dit(S->Dedans() == (N(1) != 0), FString::Printf(TEXT("dedans=%d, pieds %s, cap %.0f"), S->Dedans(), *S->Pieds.ToCompactString(), S->Cap));
	else if (C == TEXT("ou")) Dit(true, FString::Printf(TEXT("pion %s, regard %.0f"), *PC->GetPawn()->GetActorLocation().ToCompactString(), PC->GetControlRotation().Yaw));
	else if (C == TEXT("cout")) { double T = 0; S->Couts.Sort(); for (double X : S->Couts) T += X; const int32 K = S->Couts.Num(); Dit(K > 0, FString::Printf(TEXT("%d images, notre travail : %.2f ms en moyenne, 99e %.2f"), K, K ? T / K : 0, K ? S->Couts[K * 99 / 100] : 0)); S->Couts.Reset(); }
	else if (C == TEXT("portes")) Dit(S->Portes.Num() == int32(N(1)), FString::Printf(TEXT("%d portes"), S->Portes.Num()));
	else if (C == TEXT("console")) { FString T; for (int32 K = 1; K < O.Num(); K++) T += O[K] + TEXT(" "); S->GetWorld()->Exec(S->GetWorld(), *T); }
	else if (C == TEXT("usine"))   // une usine inventée : ce que le vrai jeu donnerait à lire
	{
		auto& F = FNxpHote::Faux; F.Reset(); const auto P = [&](uint8 G, double X, double Y, double Z, double A_, const FVector& T, const TCHAR* Nom = TEXT("")) { F.Add({ G, FTransform(FRotator(0, A_, 0), FVector(X + 1000, Y, Z)), FBox(FVector(-T.X / 2, -T.Y / 2, 0), FVector(T.X / 2, T.Y / 2, T.Z)), true, Nom }); UWorld* W = S->GetWorld(); AActor* Q = W->SpawnActor<AActor>(); UStaticMeshComponent* M = NewObject<UStaticMeshComponent>(Q); Q->SetRootComponent(M); M->SetStaticMesh(nxp::Cube()); UMaterialInstanceDynamic* I = UMaterialInstanceDynamic::Create(nxp::Matiere(TEXT("M_S_Plein")), Q); I->SetVectorParameterValue(TEXT("Couleur"), G == 0 ? FLinearColor(.25f, .27f, .28f) : G == 6 ? FLinearColor(.06f, .07f, .08f) : FLinearColor(.8f, .22f, .03f)); M->SetMaterial(0, I); M->SetCollisionEnabled(ECollisionEnabled::NoCollision); M->RegisterComponent(); Q->SetActorTransform(FTransform(FRotator(0, A_, 0), FVector(X + 1000, Y, Z + T.Z / 2), T)); };
		for (int32 X = 0; X < 3; X++) for (int32 Y = -2; Y < 3; Y++) P(0, 400 + X * 800, Y * 800, -80, 0, FVector(800, 800, 100));
		for (int32 K = 0; K < 2; K++) { const double X = 900 + K * 900; P(3, X, -1500, 20, 0, FVector(600, 600, 900), TEXT("Foreuse")); P(6, X, -1000, 60, 90, FVector(400, 160, 40)); P(2, X, -500, 20, 0, FVector(500, 600, 700), TEXT("Fonderie")); P(6, X, 0, 60, 90, FVector(400, 160, 40)); P(1, X, 600, 20, 0, FVector(700, 800, 600), TEXT("Constructeur")); P(6, X, 1150, 60, 90, FVector(300, 160, 40)); P(5, X, 1500, 20, 0, FVector(500, 400, 400)); } P(0, 200, 1700, 20, 0, FVector(20, 800, 400));
	}
	else if (C == TEXT("accueillir")) S->Accueillir(FTransform(FRotator(0, N(4), 0), FVector(N(1), N(2), N(3))));
	else if (C == TEXT("ouvert")) { if (Limite == 0) Limite = FPlatformTime::Seconds() + 30; if (S->Hote && S->Hote->Ouvert()) { Dit(true, FString::Printf(TEXT("ouvert, %d volumes, pire image %.1f ms"), S->Hote->Corps(), S->Hote->MsPire)); S->Hote->MsPire = 0; FFileHelper::SaveStringToFile(S->Hote->Invitation, *(Dossier() / TEXT("invitation.txt"))); Limite = 0; } else if (FPlatformTime::Seconds() > Limite) { Dit(false, S->Hote ? TEXT("pas ouvert : ") + S->Hote->Souci : TEXT("pas d'accueil")); Limite = 0; } else { I--; Attente = .1; } }
	else if (C == TEXT("visiteurs")) { if (Limite == 0) Limite = FPlatformTime::Seconds() + (O.IsValidIndex(2) ? N(2) : 60); const int32 K = S->Hote ? S->Hote->Venus() : 0; const bool b = K == int32(N(1)); if (b || FPlatformTime::Seconds() > Limite) { Dit(b, FString::Printf(TEXT("%d visiteur(s), pire image %.1f ms"), K, S->Hote ? S->Hote->MsPire : 0)); Limite = 0; } else { I--; Attente = .1; } }
	else if (C == TEXT("geste")) { if (Limite == 0) Limite = FPlatformTime::Seconds() + 40; const bool b = S->Hote && S->Hote->Gestes.Contains(O[1]); if (b || FPlatformTime::Seconds() > Limite) { Dit(b, TEXT("geste reçu : ") + O[1]); Limite = 0; } else { I--; Attente = .1; } }
	else if (C == TEXT("fin")) { if (Prise.IsValid()) { if (Film > 0) FFileHelper::SaveStringToFile(FilmTemps, *(Dossier() / TEXT("photos") / FilmNom / TEXT("temps.txt"))); I--; Attente = .2; Film = 0; return; } Dit(true, TEXT("fini")); FPlatformMisc::RequestExit(false); }
}
