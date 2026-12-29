// NxpEssai — des ordres lus dans un fichier (variable NXP_ESSAI), joués dans le moteur sans écran. Sans la variable : rien.
#pragma once
#include "CoreMinimal.h"
#include "HAL/ThreadSafeCounter.h"
class UNxpSubsystem;
class FNxpEssai { public: static TSharedPtr<FNxpEssai> Creer(UNxpSubsystem* S); void Pas(float Dt); static FString Dossier(); private: void Decor(); void Ordre(const TArray<FString>& O); UNxpSubsystem* S = nullptr; TArray<FString> Lignes; int32 I = 0; double Tourne = 0, Vitesse = 0, Attente = 1, Limite = 0; int32 Film = 0, FilmN = 0; double Debut = 0; FString FilmNom, FilmTemps; FDelegateHandle Prise; TSharedPtr<FThreadSafeCounter> EnCours = MakeShared<FThreadSafeCounter>(); };
