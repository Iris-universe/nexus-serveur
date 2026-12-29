#include "NxpScene.h"
#include "NxpHote.h"
#include "HAL/IConsoleManager.h"
#include "Components/DirectionalLightComponent.h"
#include "Components/InstancedStaticMeshComponent.h"
#include "Components/PointLightComponent.h"
#include "Components/SceneCaptureComponent2D.h"
#include "Components/SkyLightComponent.h"
#include "Components/StaticMeshComponent.h"
#include "Engine/GameInstance.h"
#include "Engine/StaticMesh.h"
#include "Engine/Texture2D.h"
#include "Engine/TextureCube.h"
#include "Engine/TextureRenderTarget2D.h"
#include "Materials/MaterialInstanceDynamic.h"
#include "StaticMeshAttributes.h"
#include "StaticMeshResources.h"
#include "TextureResource.h"
DEFINE_LOG_CATEGORY(LogNexusPortes);

namespace nxp
{
FTransform Vers12(const float* M)
{
	// colonnes de la scène (x, y, z) → axes d'Unreal (x, z, y), des deux côtés
	const int32 S[3] = { 0, 2, 1 }; FMatrix R = FMatrix::Identity;
	for (int32 C = 0; C < 3; C++) for (int32 L = 0; L < 3; L++) R.M[C][L] = M[S[L] * 4 + S[C]];
	for (int32 L = 0; L < 3; L++) R.M[3][L] = M[S[L] * 4 + 3] * 100.0;
	return FTransform(R);
}
static TMap<FString, TStrongObjectPtr<UObject>> Communs;
UMaterialInterface* Matiere(const TCHAR* Nom)
{
	if (const auto* G = Communs.Find(Nom)) return Cast<UMaterialInterface>(G->Get());
	UMaterialInterface* M = LoadObject<UMaterialInterface>(nullptr, *FString::Printf(TEXT("/NexusPortes/%s.%s"), Nom, Nom)); if (!M) UE_LOG(LogNexusPortes, Error, TEXT("matière %s absente"), Nom);
	Communs.Add(Nom, TStrongObjectPtr<UObject>(M)); return M;
}
struct FCoin { FVector3f P, N; FVector2f U; FVector4f C; float K[4]; };
static UStaticMesh* Batir(const TArray<TArray<FCoin>>& Sommets, const TArray<TArray<uint32>>& Indices, const TArray<TArray<NxPart>>& Parts, const TArray<UMaterialInterface*>& Mats, const float* Seuils, bool bCases)
{
	TArray<FMeshDescription> D; D.SetNum(Sommets.Num()); TArray<const FMeshDescription*> L;
	for (int32 I = 0; I < D.Num(); I++)
	{
		FStaticMeshAttributes A(D[I]); A.Register(); const TArray<FCoin>& S = Sommets[I]; const TArray<uint32>& X = Indices[I];
		auto Pos = A.GetVertexPositions(); auto Nor = A.GetVertexInstanceNormals(), Tan = A.GetVertexInstanceTangents(); auto Sig = A.GetVertexInstanceBinormalSigns(); auto Cou = A.GetVertexInstanceColors(); auto Uv = A.GetVertexInstanceUVs(); if (bCases) Uv.SetNumChannels(5);
		D[I].ReserveNewVertices(S.Num()); D[I].ReserveNewVertexInstances(S.Num()); D[I].ReserveNewTriangles(X.Num() / 3); TArray<FPolygonGroupID> G; for (int32 K = 0; K < Mats.Num(); K++) { const FPolygonGroupID Id = D[I].CreatePolygonGroup(); A.GetPolygonGroupMaterialSlotNames()[Id] = *FString::Printf(TEXT("M%d"), K); G.Add(Id); }
		TArray<FVertexInstanceID> V; V.Reserve(S.Num());
		for (const FCoin& C : S)
		{
			const FVertexID Q = D[I].CreateVertex(); Pos[Q] = C.P; const FVertexInstanceID W = D[I].CreateVertexInstance(Q); V.Add(W); Nor[W] = C.N; Tan[W] = FVector3f::CrossProduct(C.N, FMath::Abs(C.N.Z) < .9f ? FVector3f::UpVector : FVector3f::ForwardVector).GetSafeNormal(); Sig[W] = 1.f; Cou[W] = C.C; Uv.Set(W, 0, C.U);
			if (bCases) for (int32 K = 0; K < 4; K++) { const int32 N = int32(C.K[K]); Uv.Set(W, 1 + K, FVector2f(float(N & 255), float(N >> 8))); }   // un numéro d'horloge en deux octets : exact même en demi-précision
		}
		for (const NxPart& P : Parts[I]) for (uint32 T = P.debut; T + 2 < P.debut + P.n; T += 3) if (X[T] != X[T + 1] && X[T + 1] != X[T + 2] && X[T] != X[T + 2]) { const FVertexInstanceID Tr[3] = { V[X[T]], V[X[T + 1]], V[X[T + 2]] }; D[I].CreateTriangle(G[P.matiere], Tr); }
		L.Add(&D[I]);
	}
	UStaticMesh* M = NewObject<UStaticMesh>(GetTransientPackage(), NAME_None, RF_Transient); M->bSupportRayTracing = false; M->bAllowCPUAccess = false; M->NeverStream = true; for (int32 K = 0; K < Mats.Num(); K++) M->GetStaticMaterials().Add(FStaticMaterial(Mats[K], *FString::Printf(TEXT("M%d"), K)));
	UStaticMesh::FBuildMeshDescriptionsParams P; P.bFastBuild = true; P.bCommitMeshDescription = false; P.bMarkPackageDirty = false; P.PerLODOverrides.SetNum(L.Num()); for (auto& Q : P.PerLODOverrides) Q.bUseFullPrecisionUVs = true;
	if (!M->BuildFromMeshDescriptions(L, P)) return nullptr;
	if (FStaticMeshRenderData* R = M->GetRenderData()) for (int32 K = 0; K < L.Num(); K++) R->ScreenSize[K] = K == 0 ? 1.f : FMath::Sqrt(FMath::Max(0.f, Seuils[K - 1])) * .8f;   // la norme donne une part de l'écran en surface, Unreal veut une taille
	return M;
}
static FCoin Coin(const FVector3f& P, const FVector3f& N, float U, float V) { return FCoin{ P, N, FVector2f(U, V), FVector4f(1, 1, 1, 1), {} }; }
UStaticMesh* Cube()
{
	if (const auto* G = Communs.Find(TEXT("#cube"))) return Cast<UStaticMesh>(G->Get());
	TArray<FCoin> S; TArray<uint32> X;
	for (int32 F = 0; F < 6; F++) { const int32 A = F / 2, B = (A + 1) % 3, C = (A + 2) % 3; const float Q = F & 1 ? .5f : -.5f; FVector3f N(0, 0, 0); N[A] = Q * 2; const uint32 O = S.Num(); for (int32 K = 0; K < 4; K++) { FVector3f P; P[A] = Q; P[B] = K == 1 || K == 2 ? .5f : -.5f; P[C] = K >= 2 ? .5f : -.5f; S.Add(Coin(P, N, P[B], P[C])); } if (F & 1) X.Append({ O, O + 2, O + 1, O, O + 3, O + 2 }); else X.Append({ O, O + 1, O + 2, O, O + 2, O + 3 }); }
	const float Z = 0; UStaticMesh* M = Batir({ S }, { X }, { { NxPart{ 0, uint32(X.Num()), 0 } } }, { Matiere(TEXT("M_S_Plein")) }, &Z, false); Communs.Add(TEXT("#cube"), TStrongObjectPtr<UObject>(M)); return M;
}
UStaticMesh* Carre()
{
	if (const auto* G = Communs.Find(TEXT("#carre"))) return Cast<UStaticMesh>(G->Get());
	const FVector3f N(-1, 0, 0); TArray<FCoin> S = { Coin({ 0, -.5f, .5f }, N, 0, 0), Coin({ 0, .5f, .5f }, N, 1, 0), Coin({ 0, .5f, -.5f }, N, 1, 1), Coin({ 0, -.5f, -.5f }, N, 0, 1) };
	const float Z = 0; UStaticMesh* M = Batir({ S }, { { 0, 2, 1, 0, 3, 2 } }, { { NxPart{ 0, 6, 0 } } }, { Matiere(TEXT("M_Porte")) }, &Z, false); Communs.Add(TEXT("#carre"), TStrongObjectPtr<UObject>(M)); return M;
}
UStaticMesh* Bonhomme()
{
	if (const auto* G = Communs.Find(TEXT("#bonhomme"))) return Cast<UStaticMesh>(G->Get());
	TArray<FCoin> S; TArray<uint32> X; constexpr int32 N = 14; const auto Tri = [&](uint32 A, uint32 B, uint32 C) { const FVector3f K = FVector3f::CrossProduct(S[B].P - S[A].P, S[C].P - S[A].P); if (FVector3f::DotProduct(K, S[A].N + S[B].N + S[C].N) > 0) X.Append({ A, C, B }); else X.Append({ A, B, C }); };
	const auto Tour = [&](const FVector3f& O, const TArray<FVector2f>& P, const FVector4f& T) { const uint32 D = S.Num(); for (int32 I = 0; I < P.Num(); I++) { const FVector2f V = P[FMath::Min(I + 1, P.Num() - 1)] - P[FMath::Max(I - 1, 0)]; for (int32 K = 0; K <= N; K++) { const float A = K * UE_TWO_PI / N, C = FMath::Cos(A), Z = FMath::Sin(A); FCoin Q = Coin(O + FVector3f(P[I].X * C, P[I].X * Z, P[I].Y), FVector3f(V.Y * C, V.Y * Z, -V.X).GetSafeNormal(), 0, 0); Q.C = T; S.Add(Q); } } for (int32 I = 0; I + 1 < P.Num(); I++) for (int32 K = 0; K < N; K++) { const uint32 A = D + I * (N + 1) + K; Tri(A, A + 1, A + N + 2); Tri(A, A + N + 2, A + N + 1); } };
	const auto Boule = [&](const FVector3f& O, float R, const FVector4f& T) { TArray<FVector2f> P; for (int32 I = 0; I <= 8; I++) { const float A = I * UE_PI / 8; P.Add({ R * FMath::Sin(A), -R * FMath::Cos(A) }); } Tour(O, P, T); };
	Tour(FVector3f::ZeroVector, { { 0, 0 }, { 20, 2 }, { 27, 70 }, { 24, 130 }, { 0, 142 } }, FVector4f(.78f, .26f, .03f, 1)); Boule({ 0, 0, 160 }, 20, FVector4f(.82f, .85f, .86f, 1)); Boule({ 7, 0, 162 }, 15.5f, FVector4f(.024f, .042f, .061f, 1)); Tour({ -26, 0, 75 }, { { 0, 0 }, { 13, 2 }, { 13, 48 }, { 0, 50 } }, FVector4f(.033f, .04f, .047f, 1));
	const float Z = 0; UStaticMesh* M = Batir({ S }, { X }, { { NxPart{ 0, uint32(X.Num()), 0 } } }, { Matiere(TEXT("M_S_Plein")) }, &Z, false); Communs.Add(TEXT("#bonhomme"), TStrongObjectPtr<UObject>(M)); return M;
}
UTextureRenderTarget2D* Toile(FIntPoint T) { UTextureRenderTarget2D* R = NewObject<UTextureRenderTarget2D>(GetTransientPackage(), NAME_None, RF_Transient); R->ClearColor = FLinearColor::Black; R->TargetGamma = 2.2f; /* écrite encodée, lue telle quelle, décodée par nos matières : une seule courbe, et assez de nuances dans le noir */ R->InitCustomFormat(FMath::Max(16, T.X), FMath::Max(16, T.Y), PF_B8G8R8A8, true); R->UpdateResourceImmediate(true); return R; }
} // namespace nxp
using namespace nxp;

FNxpScene::FNxpScene(NxVisite* InV, UGameInstance* G) : V(InV)
{
	Monde = MakeUnique<FPreviewScene>(FPreviewScene::ConstructionValues().SetEditor(false).SetTransactional(false).SetCreatePhysicsScene(false).SetCreateDefaultLighting(false).SetForceMipsResident(false));
	nx_visite_infos(V, &Infos); Porte = FTransform(FRotator(0, 90.0 + Infos.yaw, 0), Vers(Infos.porte));
	Camera = NewObject<USceneCaptureComponent2D>(GetTransientPackage(), NAME_None, RF_Transient); Camera->bCaptureEveryFrame = false; Camera->bCaptureOnMovement = false; Camera->bAlwaysPersistRenderingState = true; Camera->CaptureSource = SCS_FinalColorLDR; Camera->PrimitiveRenderMode = ESceneCapturePrimitiveRenderMode::PRM_LegacySceneCapture;
	FEngineShowFlags& F = Camera->ShowFlags; F.SetEyeAdaptation(false); F.SetMotionBlur(false); F.SetLumenGlobalIllumination(false); F.SetLumenReflections(false); F.SetFog(false); F.SetAtmosphere(false); F.SetVolumetricFog(false); F.SetCloud(false); F.SetBloom(Infos.jeu == 0); F.SetTemporalAA(false); F.SetAntiAliasing(true); F.SetDepthOfField(false); F.SetLensFlares(false); F.SetGrain(false); F.SetVignette(false);
	FPostProcessSettings& P = Camera->PostProcessSettings; Camera->PostProcessBlendWeight = 1; const float Courbe = Infos.jeu ? 0.f : 1.f;
	P.bOverride_ToneCurveAmount = true; P.ToneCurveAmount = Courbe; P.bOverride_ExpandGamut = true; P.ExpandGamut = Courbe; P.bOverride_BlueCorrection = true; P.BlueCorrection = Courbe * .6f; P.bOverride_AutoExposureMethod = true; P.AutoExposureMethod = AEM_Manual; P.bOverride_AutoExposureApplyPhysicalCameraExposure = true; P.AutoExposureApplyPhysicalCameraExposure = false; P.bOverride_AutoExposureBias = true; P.AutoExposureBias = 0;
	Monde->AddComponent(Camera, FTransform::Identity);
	for (uint32 I = 0; I < Infos.formes; I++) { NxForme Fo; if (nx_forme(V, I, &Fo)) for (uint32 K = 0; K < Fo.morceaux; K++) Liste.Add(uint64(I) << 32 | K); }
	TexHorloges = Garder(UTexture2D::CreateTransient(256, 256, PF_R32_FLOAT)); TexHorloges->SRGB = false; TexHorloges->Filter = TF_Nearest; TexHorloges->AddressX = TA_Clamp; TexHorloges->AddressY = TA_Clamp; TexHorloges->NeverStream = true; { void* B = TexHorloges->GetPlatformData()->Mips[0].BulkData.Lock(LOCK_READ_WRITE); FMemory::Memzero(B, 256 * 256 * 4); TexHorloges->GetPlatformData()->Mips[0].BulkData.Unlock(); } TexHorloges->UpdateResource();
}
FNxpScene::~FNxpScene() { FlushRenderingCommands(); Monde.Reset(); Gardes.Empty(); }

UTexture2D* FNxpScene::Texture(int32 I)
{
	if (I < 0) return nullptr; if (UTexture2D** T = Textures.Find(I)) return *T;
	NxImage M; if (!nx_image(V, I, &M)) return nullptr;
	UTexture2D* T = Garder(UTexture2D::CreateTransient(M.l, M.h, PF_R8G8B8A8)); T->SRGB = true; T->NeverStream = true; T->Filter = M.net ? TF_Nearest : TF_Trilinear; T->AddressX = TA_Wrap; T->AddressY = M.bord ? TA_Clamp : TA_Wrap; T->LODGroup = TEXTUREGROUP_World;
	FTexturePlatformData* P = T->GetPlatformData(); TArray<uint8> Avant(M.rgba, int32(M.l * M.h * 4)); int32 L = M.l, H = M.h;
	{ void* B = P->Mips[0].BulkData.Lock(LOCK_READ_WRITE); FMemory::Memcpy(B, Avant.GetData(), Avant.Num()); P->Mips[0].BulkData.Unlock(); }
	// les réductions, faites ici : moyenne de quatre points, en lumière approchée
	while (!M.net && (L > 1 || H > 1))
	{
		const int32 L2 = FMath::Max(1, L / 2), H2 = FMath::Max(1, H / 2); TArray<uint8> N; N.SetNumUninitialized(L2 * H2 * 4);
		for (int32 Y = 0; Y < H2; Y++) for (int32 X = 0; X < L2; X++) for (int32 C = 0; C < 4; C++) { int32 S = 0, Q = 0; for (int32 K = 0; K < 4; K++) { const int32 A = Avant[(FMath::Min(Y * 2 + (K >> 1), H - 1) * L + FMath::Min(X * 2 + (K & 1), L - 1)) * 4 + C]; S += A; Q += A * A; } N[(Y * L2 + X) * 4 + C] = C == 3 ? uint8((S + 2) / 4) : uint8(FMath::RoundToInt(FMath::Sqrt(Q / 4.f))); }
		FTexture2DMipMap* Mi = new FTexture2DMipMap(L2, H2, 1); P->Mips.Add(Mi); Mi->BulkData.Lock(LOCK_READ_WRITE); FMemory::Memcpy(Mi->BulkData.Realloc(N.Num()), N.GetData(), N.Num()); Mi->BulkData.Unlock(); Avant = MoveTemp(N); L = L2; H = H2;
	}
	T->UpdateResource(); Textures.Add(I, T); return T;
}
UMaterialInstanceDynamic* FNxpScene::Mat(const NxMatiere& M, bool bCases)
{
	const FString Suite = M.fondu ? TEXT("Fondu") : FString(M.seuil > 0 ? TEXT("Troue") : TEXT("Plein")) + (M.double_face ? TEXT("2") : TEXT(""));
	const FString Nom = bCases || M.nu ? FString(bCases ? TEXT("M_C_") : TEXT("M_N_")) + (M.ciel && bCases ? FString(TEXT("Ciel")) : Suite) : M.fondu ? TEXT("M_S_Fondu") : M.seuil > 0 ? TEXT("M_S_Troue") : M.double_face ? TEXT("M_S_Double") : TEXT("M_S_Plein");
	UMaterialInstanceDynamic* I = Garder(UMaterialInstanceDynamic::Create(Matiere(*Nom), GetTransientPackage())); const auto Ve = [&](const TCHAR* N, const float* X, float A) { I->SetVectorParameterValue(N, FLinearColor(X[0], X[1], X[2], A)); };
	Ve(TEXT("Couleur"), M.couleur, M.couleur[3]); Ve(TEXT("Lueur"), M.lueur, 1); I->SetScalarParameterValue(TEXT("Metal"), M.metal); I->SetScalarParameterValue(TEXT("Rugueux"), M.rugueux); I->SetScalarParameterValue(TEXT("Seuil"), M.seuil); I->SetScalarParameterValue(TEXT("VParM"), M.v_par_m);
	const int32 Im = M.ciel ? Infos.ciel_image : M.image; if (UTexture2D* T = Texture(Im)) { I->SetTextureParameterValue(TEXT("Image"), T); if (nx_image_en_ce_moment(V, Im) != uint32(Im) || [&] { NxImage Q; return nx_image(V, Im, &Q) && Q.n_suite > 0; }()) Changeantes.Add(I, Im); }
	if (bCases) I->SetTextureParameterValue(TEXT("Horloges"), TexHorloges); I->SetVectorParameterValue(TEXT("Pano"), FLinearColor(Infos.ciel_tours, Infos.ciel_milieu, Infos.ciel_hauteur, Infos.ciel_image >= 0 ? 1 : 0)); Ve(TEXT("Haut"), Infos.haut, 1); Ve(TEXT("Horizon"), Infos.horizon, 1); Ve(TEXT("Bas"), Infos.bas, 1); Ve(TEXT("Penombre"), Infos.penombre, 0);
	if (bCases || M.nu) MatsNus.Add(I); return I;
}
UStaticMesh* FNxpScene::Mailler(uint32 I, uint32 K)
{
	NxForme F; if (!nx_forme(V, I, &F)) return nullptr; TArray<TArray<FCoin>> S; TArray<TArray<uint32>> X; TArray<TArray<NxPart>> P; TArray<UMaterialInterface*> M; for (uint32 J = 0; J < F.n_matieres; J++) M.Add(nullptr);
	for (uint32 N = 0; N < F.niveaux; N++)
	{
		NxMaille Q; if (!nx_maille(V, I, K, N, &Q) || Q.ni == 0) break; TArray<FCoin>& A = S.AddDefaulted_GetRef(); A.SetNumUninitialized(Q.n);
		for (uint32 J = 0; J < Q.n; J++) { const NxSommet& O = Q.sommets[J]; A[J] = FCoin{ FVector3f(O.p[0], O.p[2], O.p[1]) * 100.f, FVector3f(O.n[0], O.n[2], O.n[1]), FVector2f(O.uv[0], O.uv[1]), FVector4f(O.c[0], O.c[1], O.c[2], O.c[3]), { O.cases[0], O.cases[1], O.cases[2], O.cases[3] } }; }
		X.Add(TArray<uint32>(Q.indices, int32(Q.ni))); P.Add(TArray<NxPart>(Q.parts, int32(Q.np))); for (const NxPart& J : P.Last()) if (!M[J.matiere]) M[J.matiere] = Mat(F.matieres[J.matiere], F.cases != 0);
	}
	if (S.IsEmpty()) return nullptr; for (UMaterialInterface*& J : M) if (!J) J = Matiere(TEXT("M_S_Plein")); UStaticMesh* R = Batir(S, X, P, M, F.seuils, F.cases != 0);
	if (R && F.cases) { R->SetPositiveBoundsExtension(FVector(0, 0, 1500)); R->SetNegativeBoundsExtension(FVector(0, 0, 1500)); R->CalculateExtendedBounds(); } return R ? Garder(R) : nullptr;
}
UInstancedStaticMeshComponent* FNxpScene::Lot(UStaticMesh* M, bool bBouge)
{
	UInstancedStaticMeshComponent* C = NewObject<UInstancedStaticMeshComponent>(GetTransientPackage(), NAME_None, RF_Transient); C->SetMobility(EComponentMobility::Movable); C->SetCollisionEnabled(ECollisionEnabled::NoCollision); C->SetCanEverAffectNavigation(false); C->NumCustomDataFloats = TEINTES; C->SetStaticMesh(M); C->SetCastShadow(Infos.jeu == 0); Monde->AddComponent(C, FTransform::Identity); return C;
}
FNxpScene::FMorceau* FNxpScene::Morceau(uint32 F, uint32 K) { return Morceaux.Find(uint64(F) << 32 | K); }
static void Donnees(const NxMobile& M, TArray<float>& D) { D.Append({ M.teinte[0], M.teinte[1], M.teinte[2], M.glisse[0], M.glisse[1], 0.f }); }

/// Les morceaux qui ont changé, du plus près au plus loin, sans dépasser Ms : le reste attend l'image suivante.
void FNxpScene::MaillerBlocs(const FVector& Oeil, double Ms)
{
	uint32 N; if (MatsBlocs.IsEmpty()) { const NxMatiere* L = nx_morceaux_matieres(V, &N); if (!N) return; TArray<NxMatiere> C(L, int32(N)); for (const NxMatiere& M : C) MatsBlocs.Add(Mat(M, false)); }
	const uint32* L = nx_morceaux(V, &N); for (uint32 I = 0; I < N; I++) AMailler.AddUnique(L[I]); if (AMailler.IsEmpty()) return;
	const double T0 = FPlatformTime::Seconds(); TArray<TPair<double, uint32>> O; O.Reserve(AMailler.Num()); for (uint32 Id : AMailler) { NxMaille M; double P[3]; O.Add({ nx_morceau(V, Id, &M, P) ? FVector::DistSquared(Vers(P) + FVector(800), Oeil) : -1.0, Id }); } O.Sort([](const auto& A, const auto& B) { return A.Key < B.Key; });
	int32 Faits = 0; for (; Faits < O.Num(); Faits++) { const double T = FPlatformTime::Seconds(); if (Faits && (T - T0) * 1000 > Ms) break; Bloc(O[Faits].Value); PireBloc = FMath::Max(PireBloc, (FPlatformTime::Seconds() - T) * 1000); }
	AMailler.Reset(); for (int32 I = Faits; I < O.Num(); I++) AMailler.Add(O[I].Value);
}
void FNxpScene::Bloc(uint32 Id)
{
	NxMaille Q; double P[3]; FBloc* B = Blocs.Find(Id); if (!nx_morceau(V, Id, &Q, P) || Q.ni == 0) { if (B) { Monde->RemoveComponent(B->C.Get()); Blocs.Remove(Id); } return; }
	// seulement les matières de ce morceau : chacune est un dessin
	TArray<int32> Rang; Rang.Init(-1, MatsBlocs.Num()); TArray<UMaterialInterface*> M; TArray<NxPart> Pa(Q.parts, int32(Q.np)); for (NxPart& J : Pa) { const int32 K = FMath::Min(int32(J.matiere), MatsBlocs.Num() - 1); if (Rang[K] < 0) Rang[K] = M.Add(MatsBlocs[K]); J.matiere = uint32(Rang[K]); }
	TArray<FCoin> S; S.SetNumUninitialized(Q.n); for (uint32 J = 0; J < Q.n; J++) { const NxSommet& O = Q.sommets[J]; S[J] = FCoin{ FVector3f(O.p[0], O.p[2], O.p[1]) * 100.f, FVector3f(O.n[0], O.n[2], O.n[1]), FVector2f(O.uv[0], O.uv[1]), FVector4f(O.c[0], O.c[1], O.c[2], O.c[3]), {} }; }
	const float Z = 0; UStaticMesh* R = Batir({ MoveTemp(S) }, { TArray<uint32>(Q.indices, int32(Q.ni)) }, { Pa }, M, &Z, false); if (!R) return; Refaits++;
	if (!B) { B = &Blocs.Add(Id); UStaticMeshComponent* C = NewObject<UStaticMeshComponent>(GetTransientPackage(), NAME_None, RF_Transient); C->SetMobility(EComponentMobility::Movable); C->SetCollisionEnabled(ECollisionEnabled::NoCollision); C->SetCanEverAffectNavigation(false); C->SetStaticMesh(R); B->C.Reset(C); B->Maille.Reset(R); Monde->AddComponent(C, FTransform(Vers(P))); }
	else { B->C->SetStaticMesh(R); B->Maille.Reset(R); }
}

bool FNxpScene::Avancer(double Ms)
{
	if (bPret) return true; const double T0 = FPlatformTime::Seconds();
	while (AFaire < uint32(Liste.Num())) { const uint64 Q = Liste[AFaire++]; if (UStaticMesh* M = Mailler(uint32(Q >> 32), uint32(Q))) Morceaux.Add(Q).Maille = M; if ((FPlatformTime::Seconds() - T0) * 1000 > Ms) { MsConstruire += (FPlatformTime::Seconds() - T0) * 1000; return false; } }
	if (!bFixes)
	{
		bFixes = true; Vrais(); uint32 N; const NxMobile* L = nx_fixes(V, &N); TMap<uint64, TPair<TArray<FTransform>, TArray<float>>> P; for (uint32 I = 0; I < N; I++) { auto& Q = P.FindOrAdd(uint64(L[I].forme) << 32 | L[I].morceau); Q.Key.Add(Vers12(L[I].m)); Donnees(L[I], Q.Value); }
		for (auto& Q : P) if (FMorceau* M = Morceaux.Find(Q.Key)) { M->Fixe = Lot(M->Maille, false); M->Fixe->AddInstances(Q.Value.Key, false); for (int32 I = 0; I < Q.Value.Key.Num(); I++) M->Fixe->SetCustomData(I, MakeArrayView(&Q.Value.Value[I * TEINTES], TEINTES)); M->Fixe->MarkRenderStateDirty(); Dessins++; }
		Ciel(); Cadre(); MsConstruire += (FPlatformTime::Seconds() - T0) * 1000; return false;
	}
	// un monde de blocs : ce qui se voit de la porte d'abord ; le reste arrive pendant qu'on regarde
	MaillerBlocs(Porte.GetLocation() + FVector(0, 0, 160), Ms); if (MatsBlocs.Num() && (Blocs.Num() < 60 || AMailler.Num() > 40) && Tours++ < 1200) return false;
	bPret = true; UE_LOG(LogNexusPortes, Log, TEXT("scène construite : %d morceaux, %d images, %.0f ms de travail"), Morceaux.Num(), Textures.Num(), MsConstruire); return true;
}
/// Ce que l'univers nomme et que ce jeu-ci a déjà en mémoire, à la même taille : son vrai modèle, à la place de la forme fournie. Sinon rien ne change.
void FNxpScene::Vrais()
{
	static TAutoConsoleVariable<int32> Oui(TEXT("nexus.VraisModeles"), 1, TEXT("Dans un univers venu de ce jeu : 1 ses vrais modèles, 0 les formes simplifiées")); uint32 N; const NxRessource* L = nx_ressources(V, &N); if (!N || !Oui.GetValueOnGameThread()) return;
	TMap<FString, TArray<uint32>> P; for (uint32 I = 0; I < N; I++) P.FindOrAdd(UTF8_TO_TCHAR(L[I].nom)).Add(I);
	for (const auto& Q : P)
	{
		const FNxpModele* M = ModeleNomme(Q.Key); if (!M) continue; const FVector S = M->B.GetSize(), T = FVector(L[Q.Value[0]].taille[2], L[Q.Value[0]].taille[0], L[Q.Value[0]].taille[1]) * 100; if (!S.Equals(T, FMath::Max(12.0, S.GetMax() * .03))) { UE_LOG(LogNexusPortes, Log, TEXT("« %s » n'a pas la même taille ici (%s, %s) : forme fournie"), *Q.Key, *S.ToCompactString(), *T.ToCompactString()); continue; }
		const FVector C = M->B.GetCenter(); const FTransform Base = FTransform(FVector(-C.X, -C.Y, -M->B.Min.Z)) * FTransform(FRotator(0, 90, 0)); int32 Mis = 0;   // le X de l'hôte est l'avant de la scène
		for (const FNxpPiece& X : M->P)
		{
			UStaticMesh* Me = X.M.Get(); if (!Me) continue; UInstancedStaticMeshComponent* K = Lot(Me, false); Garder(Me); K->SetNumCustomDataFloats(X.D.Num()); for (int32 J = 0; J < X.Mats.Num(); J++) if (X.Mats[J].IsValid()) K->SetMaterial(J, X.Mats[J].Get());
			TArray<FTransform> Ou; for (uint32 I : Q.Value) Ou.Add(X.T * Base * Vers12(L[I].m)); K->AddInstances(Ou, false); if (X.D.Num()) for (int32 J = 0; J < Ou.Num(); J++) K->SetCustomData(J, X.D); K->MarkRenderStateDirty(); Dessins++; Mis++;
		}
		if (Mis) { nx_avoir(V, TCHAR_TO_UTF8(*Q.Key)); NVrais += Q.Value.Num(); }
	}
	UE_LOG(LogNexusPortes, Log, TEXT("vrais modèles : %d sur %d nommés"), NVrais, N);
}
void FNxpScene::Ciel()
{
	// la voûte : une très grande boîte vue de dedans ; sa couleur se calcule d'après la direction
	UMaterialInstanceDynamic* I = Garder(UMaterialInstanceDynamic::Create(Matiere(TEXT("M_Ciel")), GetTransientPackage())); if (UTexture2D* T = Texture(Infos.ciel_image)) I->SetTextureParameterValue(TEXT("Image"), T); const auto Ve = [&](const TCHAR* N, const float* X) { I->SetVectorParameterValue(N, FLinearColor(X[0], X[1], X[2], 1)); }; Ve(TEXT("Haut"), Infos.haut); Ve(TEXT("Horizon"), Infos.horizon); Ve(TEXT("Bas"), Infos.bas); I->SetVectorParameterValue(TEXT("Pano"), FLinearColor(Infos.ciel_tours, Infos.ciel_milieu, Infos.ciel_hauteur, Infos.ciel_image >= 0 ? 1 : 0));
	Voute = NewObject<UStaticMeshComponent>(GetTransientPackage(), NAME_None, RF_Transient); Voute->SetStaticMesh(Cube()); Voute->SetMaterial(0, I); Voute->SetCastShadow(false); Voute->SetCollisionEnabled(ECollisionEnabled::NoCollision); Monde->AddComponent(Voute, FTransform(FQuat::Identity, FVector::ZeroVector, FVector(400000)));
	if (Infos.jeu) return;
	uint32 N; const NxLumiere* L = nx_lumieres(V, &N);
	for (uint32 K = 0; K < N; K++)
	{
		if (L[K].soleil) { if (Soleil) { Lampes.Add(nullptr); continue; } Soleil = NewObject<UDirectionalLightComponent>(GetTransientPackage(), NAME_None, RF_Transient); Soleil->SetMobility(EComponentMobility::Movable); Soleil->SetIntensity(L[K].force * PI); Soleil->SetLightColor(FLinearColor(L[K].couleur[0], L[K].couleur[1], L[K].couleur[2]), false); Soleil->DynamicShadowDistanceMovableLight = 6000; Soleil->DynamicShadowCascades = 3; Monde->AddComponent(Soleil, FTransform(Vers(L[K].p).Rotation())); Lampes.Add(nullptr); continue; }
		UPointLightComponent* P = NewObject<UPointLightComponent>(GetTransientPackage(), NAME_None, RF_Transient); P->SetMobility(EComponentMobility::Movable); P->IntensityUnits = ELightUnits::Candelas; P->SetIntensity(L[K].force * PI); P->SetAttenuationRadius(L[K].portee * 100); P->SetCastShadows(false); P->SetLightColor(FLinearColor(L[K].couleur[0], L[K].couleur[1], L[K].couleur[2]), false); P->SetSourceRadius(4); Monde->AddComponent(P, FTransform(Vers(L[K].p))); Lampes.Add(P);
	}
	// la lumière du ciel, sans capture : une couleur unie vue de partout
	USkyLightComponent* K = NewObject<USkyLightComponent>(GetTransientPackage(), NAME_None, RF_Transient); K->SetMobility(EComponentMobility::Movable); K->SourceType = SLS_SpecifiedCubemap; K->Cubemap = LoadObject<UTextureCube>(nullptr, TEXT("/Engine/EngineResources/GrayLightTextureCube.GrayLightTextureCube")); K->bLowerHemisphereIsBlack = false; K->SetIntensity(1.7f); K->SetLightColor(FLinearColor(FMath::Min(1.f, Infos.horizon[0] * .6f + Infos.haut[0] * .6f), FMath::Min(1.f, Infos.horizon[1] * .6f + Infos.haut[1] * .6f), FMath::Min(1.f, Infos.horizon[2] * .6f + Infos.haut[2] * .6f))); Monde->AddComponent(K, FTransform::Identity); K->SetCaptureIsDirty();
}
void FNxpScene::Cadre()
{
	// la même porte des deux côtés
	const auto Bout = [&](const FVector& C, const FVector& T) { UStaticMeshComponent* M = NewObject<UStaticMeshComponent>(GetTransientPackage(), NAME_None, RF_Transient); M->SetStaticMesh(Cube()); M->SetMaterial(0, Matiere(TEXT("M_Cadre"))); M->SetCollisionEnabled(ECollisionEnabled::NoCollision); Monde->AddComponent(M, FTransform(FQuat::Identity, C, T) * Porte); };
	Bout(FVector(0, -LARGE / 2 - BORD / 2, HAUT / 2), FVector(BORD, BORD, HAUT)); Bout(FVector(0, LARGE / 2 + BORD / 2, HAUT / 2), FVector(BORD, BORD, HAUT)); Bout(FVector(0, 0, HAUT + BORD / 2), FVector(BORD, LARGE + 2 * BORD, BORD)); Bout(FVector(0, 0, -1), FVector(BORD, LARGE + 2 * BORD, 4));
	// vue de l'intérieur : on regarde vers dehors, donc la face qui regarde +X
	MatRetour = Garder(UMaterialInstanceDynamic::Create(Matiere(TEXT("M_Porte")), GetTransientPackage())); MatRetour->SetScalarParameterValue(TEXT("Courbe"), Infos.jeu ? 0 : 1); MatRetour->SetScalarParameterValue(TEXT("Adapte"), 0);   // ici l'exposition ne bouge pas
	 UStaticMeshComponent* M = NewObject<UStaticMeshComponent>(GetTransientPackage(), NAME_None, RF_Transient); M->SetStaticMesh(Carre()); M->SetMaterial(0, MatRetour); M->SetCastShadow(false); M->SetCollisionEnabled(ECollisionEnabled::NoCollision); Monde->AddComponent(M, FTransform(FRotator(0, 180, 0), FVector(0, 0, HAUT / 2), FVector(1, LARGE, HAUT)) * Porte);
}
void FNxpScene::Retour(UTextureRenderTarget2D* T) { if (MatRetour) { MatRetour->SetTextureParameterValue(TEXT("Vue"), T); MatRetour->SetScalarParameterValue(TEXT("Allumee"), T ? 1 : 0); } }
void FNxpScene::Horloges()
{
	uint32 N; const float* H = nx_horloges(V, &N); if (!H || !MatsNus.Num()) return; N = FMath::Min(N, 65536u); if (VuHorloges.Num() == int32(N) && !FMemory::Memcmp(VuHorloges.GetData(), H, N * 4)) return; VuHorloges = TArray<float>(H, int32(N));
	const uint32 L = (N + 255) / 256; float* D = static_cast<float*>(FMemory::MallocZeroed(L * 1024)); FMemory::Memcpy(D, H, N * 4); FUpdateTextureRegion2D* R = new FUpdateTextureRegion2D(0, 0, 0, 0, 256, L); TexHorloges->UpdateTextureRegions(0, 1, R, 1024, 4, reinterpret_cast<uint8*>(D), [](uint8* B, const FUpdateTextureRegion2D* Q) { FMemory::Free(B); delete Q; });
}
void FNxpScene::Dresser(const FVector& Oeil)
{
	double O[3]; Dela(Oeil, O); uint32 N; const NxDresse* L = nx_dresses(V, O, &N); for (auto& P : Pages) if (P.Value) P.Value->ClearInstances(); TMap<int32, TPair<TArray<FTransform>, TArray<float>>> Lots;
	for (uint32 I = 0; I < N; I++)
	{
		const NxDresse& D = L[I]; const FVector Ou = Vers(D.ou); FVector A = Ou - Oeil; A.Z = 0; const FRotator R(0, A.Rotation().Yaw, 0); const FVector Droite = R.RotateVector(FVector::RightVector); auto& Q = Lots.FindOrAdd(int32(D.image));
		Q.Key.Add(FTransform(R, Ou + Droite * (D.cadre[0] + D.cadre[2]) * 50 + FVector(0, 0, (D.cadre[1] + D.cadre[3]) * 50), FVector(1, (D.cadre[2] - D.cadre[0]) * 100, (D.cadre[3] - D.cadre[1]) * 100))); Q.Value.Append({ D.uv[0], D.uv[1], D.uv[2], D.uv[3], D.lum, D.drapeaux & 2 ? 1.f : 0.f });
	}
	for (auto& Q : Lots)
	{
		UInstancedStaticMeshComponent*& C = Pages.FindOrAdd(Q.Key); if (!C) { UMaterialInstanceDynamic* M = Garder(UMaterialInstanceDynamic::Create(Matiere(TEXT("M_Figure")), GetTransientPackage())); if (UTexture2D* T = Texture(Q.Key)) M->SetTextureParameterValue(TEXT("Image"), T); M->SetVectorParameterValue(TEXT("Penombre"), FLinearColor(Infos.penombre[0], Infos.penombre[1], Infos.penombre[2], 0)); MatsNus.Add(M); C = Lot(Carre(), true); C->SetMaterial(0, M); C->SetCastShadow(false); }
		C->AddInstances(Q.Value.Key, false); for (int32 I = 0; I < Q.Value.Key.Num(); I++) C->SetCustomData(I, MakeArrayView(&Q.Value.Value[I * TEINTES], TEINTES)); C->MarkRenderStateDirty();
	}
}
void FNxpScene::Image(const FVector& Oeil)
{
	uint32 N; const NxMobile* L = nx_mobiles(V, &N); for (auto& M : Morceaux) { M.Value.T.Reset(); M.Value.D.Reset(); }
	for (uint32 I = 0; I < N; I++) if (FMorceau* M = Morceau(L[I].forme, L[I].morceau)) { M->T.Add(Vers12(L[I].m)); Donnees(L[I], M->D); }
	for (auto& Q : Morceaux)
	{
		FMorceau& M = Q.Value; if (!M.T.Num() && !M.N) continue; if (!M.Mobile) M.Mobile = Lot(M.Maille, true);
		if (M.T.Num() != M.N) { M.Mobile->ClearInstances(); M.Mobile->AddInstances(M.T, false); M.N = M.T.Num(); } else M.Mobile->BatchUpdateInstancesTransforms(0, M.T, false, false, true);
		for (int32 I = 0; I < M.N; I++) M.Mobile->SetCustomData(I, MakeArrayView(&M.D[I * TEINTES], TEINTES)); M.Mobile->MarkRenderInstancesDirty();
	}
	MaillerBlocs(Oeil, 4); Horloges(); Dresser(Oeil); for (auto& C : Changeantes) if (UTexture2D* T = Texture(int32(nx_image_en_ce_moment(V, C.Value)))) C.Key->SetTextureParameterValue(TEXT("Image"), T);
	if (const float C = nx_clair(V); C != VuClair) { VuClair = C; for (UMaterialInstanceDynamic* M : MatsNus) M->SetScalarParameterValue(TEXT("Clair"), C); }
	if (Lampes.Num()) { const NxLumiere* Lu = nx_lumieres(V, &N); for (uint32 I = 0; I < N && I < uint32(Lampes.Num()); I++) if (Lampes[I] && Lu[I].h) Lampes[I]->SetIntensity(Lu[I].force * PI); }
}
void FNxpScene::Mire(const FTransform& O)
{
	const float L[] = { .005f, .01f, .02f, .05f, .1f, .18f, .3f, .5f, .8f, 1.f, 2.f, 4.f };
	for (int32 I = 0; I < 12; I++)
	{
		UMaterialInstanceDynamic* M = Garder(UMaterialInstanceDynamic::Create(Matiere(TEXT("M_Porte")), GetTransientPackage())); M->SetScalarParameterValue(TEXT("Allumee"), 1); M->SetScalarParameterValue(TEXT("Courbe"), 0); M->SetScalarParameterValue(TEXT("Adapte"), 0); M->SetScalarParameterValue(TEXT("Force"), L[I]);
		UStaticMeshComponent* C = NewObject<UStaticMeshComponent>(GetTransientPackage(), NAME_None, RF_Transient); C->SetStaticMesh(Carre()); C->SetMaterial(0, M); C->SetCastShadow(false); Monde->AddComponent(C, FTransform(FQuat::Identity, FVector(20, (I - 5.5) * 3, 3), FVector(1, 3, 3)) * O);
	}
}
bool FNxpScene::Visible(const FVector& Oeil, const FVector& Vers) const { const FVector P = Porte.InverseTransformPosition(Oeil); const FVector D = Porte.InverseTransformVector(Vers); return P.X > 0 && P.X < 4000 && (D.X < .5 || P.X < 300); }
void FNxpScene::Filmer(const FTransform& O, const FMatrix& Projection, double Pres, UTextureRenderTarget2D* T)
{
	if (Voute) Voute->SetWorldLocation(O.GetLocation()); Camera->SetWorldLocationAndRotation(O.GetLocation(), O.GetRotation()); FMatrix P = Projection; P.M[3][2] = FMath::Max(1.0, Pres); Camera->bUseCustomProjectionMatrix = true; Camera->CustomProjectionMatrix = P; Camera->TextureTarget = T; Camera->CaptureScene();
}
