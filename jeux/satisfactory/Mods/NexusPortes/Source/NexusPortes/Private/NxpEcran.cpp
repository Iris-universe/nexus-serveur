#include "NxpEcran.h"
#include "NxpScene.h"
#include "Engine/Texture.h"
#include "Materials/MaterialInstanceDynamic.h"
#include "Rendering/DrawElements.h"
#include "Styling/CoreStyle.h"
#include "Widgets/Images/SImage.h"
#include "Widgets/Layout/SBorder.h"
#include "Widgets/Layout/SBox.h"
#include "Widgets/SOverlay.h"
#include "Widgets/Text/STextBlock.h"

int32 SNxpCalques::OnPaint(const FPaintArgs&, const FGeometry& G, const FSlateRect&, FSlateWindowElementList& Out, int32 Couche, const FWidgetStyle&, bool) const
{
	const FVector2f T(G.GetLocalSize()); while (Pinceaux.Num() < L.Num()) Pinceaux.Add(MakeShared<FSlateBrush>());
	for (int32 I = 0; I < L.Num(); I++)
	{
		const FNxpCalqueVu& C = L[I]; FSlateBrush& B = *Pinceaux[I]; B.DrawAs = ESlateBrushDrawType::Image; B.TintColor = FLinearColor::White;
		if (!C.Image) { if (C.Couleur.A <= 0) continue; FSlateDrawElement::MakeBox(Out, Couche + I, G.ToPaintGeometry(), FCoreStyle::Get().GetBrush("WhiteBrush"), ESlateDrawEffect::None, C.Couleur); continue; }
		if (B.GetResourceObject() != C.Image) B.SetResourceObject(C.Image); B.SetUVRegion(FBox2f(FVector2f(C.Uv.X, C.Uv.Y), FVector2f(C.Uv.Z, C.Uv.W)));
		const FVector2f A(T.X / 2 + C.Cadre.X * T.Y, C.Cadre.Y * T.Y), Z((C.Cadre.Z - C.Cadre.X) * T.Y, (C.Cadre.W - C.Cadre.Y) * T.Y); B.ImageSize = FVector2D(Z); FSlateDrawElement::MakeBox(Out, Couche + I, G.ToPaintGeometry(Z, FSlateLayoutTransform(A)), &B, ESlateDrawEffect::None, C.Couleur);
	}
	return Couche + L.Num();
}
void SNxpEcran::Construct(const FArguments&)
{
	SetVisibility(EVisibility::HitTestInvisible); const FSlateBrush* Blanc = FCoreStyle::Get().GetBrush("WhiteBrush"); const FLinearColor Fond(.01f, .012f, .016f, .85f);
	ChildSlot[SNew(SOverlay)
		+ SOverlay::Slot()[SAssignNew(Image, SImage).Image(&Pinceau).Visibility(EVisibility::Collapsed)]
		+ SOverlay::Slot()[SAssignNew(Calques, SNxpCalques)]
		+ SOverlay::Slot().HAlign(HAlign_Center).VAlign(VAlign_Center)[SNew(SBox).WidthOverride(5).HeightOverride(5)[SAssignNew(Mire, SImage).Image(Blanc).ColorAndOpacity(FLinearColor(1, 1, 1, .7f)).Visibility(EVisibility::Collapsed)]]
		+ SOverlay::Slot().HAlign(HAlign_Center).VAlign(VAlign_Top).Padding(0, 60, 0, 0)[SAssignNew(Pied, SBorder).BorderImage(Blanc).BorderBackgroundColor(Fond).Padding(FMargin(16, 8)).Visibility(EVisibility::Collapsed)[SAssignNew(TexteBas, STextBlock).Font(FCoreStyle::GetDefaultFontStyle("Regular", 16)).ColorAndOpacity(FLinearColor(.85f, .9f, .92f))]]
		+ SOverlay::Slot().HAlign(HAlign_Center).VAlign(VAlign_Center)[SAssignNew(Panneau, SBorder).BorderImage(Blanc).BorderBackgroundColor(Fond).Padding(FMargin(28, 20)).Visibility(EVisibility::Collapsed)[SAssignNew(TextePanneau, STextBlock).Font(FCoreStyle::GetDefaultFontStyle("Regular", 18)).LineHeightPercentage(1.3f).ColorAndOpacity(FLinearColor(.85f, .9f, .92f))]]];
}
void SNxpEcran::Dire(const FString& Bas, const FString& P, UTexture* Vue, bool bMire)
{
	if (Bas != VuBas) { VuBas = Bas; TexteBas->SetText(FText::FromString(Bas)); Pied->SetVisibility(Bas.IsEmpty() ? EVisibility::Collapsed : EVisibility::HitTestInvisible); }
	if (P != VuPanneau) { VuPanneau = P; TextePanneau->SetText(FText::FromString(P)); Panneau->SetVisibility(P.IsEmpty() ? EVisibility::Collapsed : EVisibility::HitTestInvisible); }
	if (Vue != VuVue) { VuVue = Vue; if (Vue) { if (!Mat) Mat = TStrongObjectPtr<UMaterialInstanceDynamic>(UMaterialInstanceDynamic::Create(nxp::Matiere(TEXT("M_Ecran")), GetTransientPackage())); Mat->SetTextureParameterValue(TEXT("Vue"), Vue); Pinceau.SetResourceObject(Mat.Get()); } Pinceau.DrawAs = ESlateBrushDrawType::Image; Image->SetVisibility(Vue ? EVisibility::HitTestInvisible : EVisibility::Collapsed); }
	Mire->SetVisibility(bMire ? EVisibility::HitTestInvisible : EVisibility::Collapsed);
}
