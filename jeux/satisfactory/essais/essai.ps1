# essai.ps1 -Nom X : joue X.txt dans le moteur, sans écran ni son ; photos → X.tgz
param([string]$Nom, [string]$Projet = "SML", [string]$Nxp = "nxp")
$B="C:\IrisBuild"; $S="$B\$Projet\Saved"; $env:NXP_ESSAI="$B\$Nxp\$Nom.txt"; $env:TIC_NID_ESSAI="1"; $env:TIC_NIDS="$B\nids-vide"; $env:TIC_VEILLE="non"; $E="$S\nxp-essais\$Nom"
Remove-Item $E -Recurse -Force -ErrorAction SilentlyContinue; New-Item -ItemType Directory -Force "$E\photos",$env:TIC_NIDS | Out-Null
if(Test-Path "$B\$Nxp\$Nom-invitations.txt"){ New-Item -ItemType Directory -Force "$E\NexusPortes" | Out-Null; Move-Item "$B\$Nxp\$Nom-invitations.txt" "$E\NexusPortes\invitations.txt" -Force }
$p=Start-Process -PassThru "$B\UE-CSS\Engine\Binaries\Win64\UnrealEditor-Cmd.exe" -ArgumentList "$B\$Projet\FactoryGame.uproject",'/Engine/Maps/Entry?game=/Script/Engine.GameModeBase','-game','-NoDDCCleanup','-RenderOffscreen','-ResX=1280','-ResY=720','-ForceRes','-windowed','-nosound','-unattended','-nosplash',"-abslog=$B\$Nxp\$Nom.log" -WindowStyle Hidden
try { $p.PriorityClass="BelowNormal" } catch {}
$fini=$p.WaitForExit(240000); if(!$fini){ Stop-Process -Id $p.Id -Force }; "fini seul : $fini"
Select-String "$B\$Nxp\$Nom.log" -Pattern "LogNexusPortes|LogTemp: Error|Fatal|Assertion|Unhandled|Ensure condition|NexusPortes.*(rror|arning)" | Select -First 60 -Expand Line | % { $_ -replace '^\[[^\]]*\]\[[^\]]*\]','' }
tar -czf "$B\$Nxp\$Nom.tgz" -C $E . 2>$null
