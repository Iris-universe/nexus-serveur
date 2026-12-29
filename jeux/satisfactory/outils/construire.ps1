# construire.ps1 -Etape editeur|paquet : compile NexusPortes sur DYSNO, en priorité basse
param([string]$Etape = "editeur")
$ErrorActionPreference = "Continue"; $B = "C:\IrisBuild"; $UE = "$B\UE-CSS"; $P = "$B\SML\FactoryGame.uproject"; (Get-Process -Id $PID).PriorityClass = "BelowNormal"
if ($Etape -eq "editeur") { & "$UE\Engine\Build\BatchFiles\Build.bat" FactoryEditor Win64 Development "-project=$P" -WaitMutex *> "$B\nxp\editeur.log"; "editeur: $LASTEXITCODE"; if ($LASTEXITCODE) { Get-Content "$B\nxp\editeur.log" | Select-String "error" | Select -First 40; exit 2 } }
if ($Etape -eq "paquet") { & "$UE\Engine\Build\BatchFiles\RunUAT.bat" "-ScriptsForProject=$P" PackagePlugin "-Project=$P" -dlcname=NexusPortes -merge -build -clientconfig=Shipping -platform=Win64 -nocompileeditor -installed *> "$B\nxp\paquet.log"; "paquet: $LASTEXITCODE"; if ($LASTEXITCODE) { Get-Content "$B\nxp\paquet.log" | Select-String "error" | Select -First 30; exit 3 } }
