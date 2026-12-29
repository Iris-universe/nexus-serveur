// NxpEcran — l'image de là-bas en plein écran, ses calques (l'arme, la barre), et nos quelques mots.
#pragma once
#include "CoreMinimal.h"
#include "Widgets/SCompoundWidget.h"
#include "Widgets/SLeafWidget.h"
#include "Styling/SlateBrush.h"
#include "UObject/StrongObjectPtr.h"
class STextBlock; class SImage; class UTexture; struct FNxpCalqueVu { UTexture* Image; FVector4f Cadre, Uv; FLinearColor Couleur; };
class SNxpCalques : public SLeafWidget
{
public:
	SLATE_BEGIN_ARGS(SNxpCalques) {} SLATE_END_ARGS() void Construct(const FArguments&) {} TArray<FNxpCalqueVu> L; mutable TArray<TSharedPtr<FSlateBrush>> Pinceaux;
	virtual FVector2D ComputeDesiredSize(float) const override { return FVector2D(1, 1); }
	virtual int32 OnPaint(const FPaintArgs&, const FGeometry& G, const FSlateRect&, FSlateWindowElementList& Out, int32 Couche, const FWidgetStyle&, bool) const override;
};
class SNxpEcran : public SCompoundWidget
{
public:
	SLATE_BEGIN_ARGS(SNxpEcran) {} SLATE_END_ARGS() void Construct(const FArguments&);
	void Dire(const FString& Bas, const FString& Panneau, UTexture* Vue, bool bMire); TSharedPtr<SNxpCalques> Calques;
private:
	TSharedPtr<SImage> Image, Mire; TSharedPtr<STextBlock> TexteBas, TextePanneau; TSharedPtr<SWidget> Panneau, Pied; FSlateBrush Pinceau; FString VuBas, VuPanneau; UTexture* VuVue = nullptr; TStrongObjectPtr<class UMaterialInstanceDynamic> Mat;
};
