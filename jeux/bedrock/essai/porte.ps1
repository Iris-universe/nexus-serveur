# L'essai de la porte du nexus dans le vrai Minecraft Bedrock : serveur Bedrock officiel, univers, proxy et dessin, tous sur ce PC. Rien n'est mis dans Minecraft.
# -Prepare : crée le monde ; -Robot : tout vérifier sans jeu, sans rien montrer.
param([switch]$Prepare, [switch]$Robot)
$d = $PSScriptRoot; Set-Location $d; $j = "$d\journal"; New-Item -ItemType Directory -Force $j, "$d\images" | Out-Null
[Console]::OutputEncoding = [Text.Encoding]::UTF8
function Lance($nom, $ligne, $ou = $d) {
    Remove-Item "$j\$nom.log" -ea 0 # celui d'avant ferait croire que tout est déjà prêt
    $i = New-Object Diagnostics.ProcessStartInfo "cmd.exe", "/d /s /c `"$ligne > `"$j\$nom.log`" 2>&1`""
    $i.WorkingDirectory = $ou; $i.UseShellExecute = $false; $i.CreateNoWindow = $true; $i.RedirectStandardInput = $true; [Diagnostics.Process]::Start($i)
}
function Lis($nom) { try { $f = [IO.File]::Open("$j\$nom.log", 'Open', 'Read', 'ReadWrite'); $r = New-Object IO.StreamReader $f; $r.ReadToEnd(); $r.Close() } catch { "" } }
function Attends($nom, $mot, $s = 40) { for ($k = 0; $k -lt $s * 4; $k++) { if ((Lis $nom) -match $mot) { return $true }; Start-Sleep -Milliseconds 250 }; $false }
$p = @()
$menage = "Get-Process bedrock_server,usine,irisproxy,nexus-bedrock,robot -ea 0 | ? { `$_.Path -like '$d\*' } | Stop-Process -Force"
Invoke-Expression $menage # un essai précédent mal fermé
if (-not $Prepare) { $null = Start-Process powershell -WindowStyle Hidden -PassThru -ArgumentList "-NoProfile -Command `"Wait-Process $PID -ea 0; $menage`"" } # la croix de la fenêtre arrête tout aussi
try {
    $b = Lance "serveur" "bedrock_server.exe" "$d\serveur"; $p += $b
    if (-not (Attends "serveur" "Server started")) { "Le serveur ne démarre pas."; Lis "serveur"; return }
    if ($Prepare) { foreach ($c in "setworldspawn 0 -60 0", "gamerule doDaylightCycle false", "gamerule doWeatherCycle false", "gamerule doMobSpawning false", "time set noon", "gamerule spawnRadius 0") { $b.StandardInput.WriteLine($c); Start-Sleep -Milliseconds 300 }; $b.StandardInput.WriteLine("stop"); $null = $b.WaitForExit(15000); Lis "serveur"; return }
    $p += Lance "univers" "usine.exe --ecoute 127.0.0.1:26500"
    $p += Lance "proxy" "irisproxy.exe -offline -remote 127.0.0.1:19693 -listen 127.0.0.1:19170 -data `"$d\donnees`""
    if ($Robot) { $p += Lance "porte" "nexus-bedrock.exe --journal --dossier `"$d\donnees`" --essai `"$d\images`"" }
    if (-not (Attends "proxy" '"listening"' 20)) { "Le proxy ne démarre pas."; Lis "proxy"; return }
    if ($Robot) {
        $env:SANDBOX = $d; $env:BDS = "1"; Set-Content "$d\console.txt" ""; $lues = 1 # ce que le robot demande à la console du serveur
        $r = Lance "robot" "robot.exe 127.0.0.1:19170 `"scene:127.0.0.1:26500|`""; $p += $r; $u = New-Object Net.Sockets.UdpClient; $t = $null; $w = [Diagnostics.Stopwatch]::StartNew()
        while (-not $r.HasExited -and $w.Elapsed.TotalSeconds -lt 75) { $c = @(Get-Content "$d\console.txt"); for (; $lues -lt $c.Count; $lues++) { $b.StandardInput.WriteLine($c[$lues]) }
            $n = ([regex]::Matches((Lis "proxy"), "passe la porte")).Count; if ($n -ne $vu) { $vu = $n; $t = $w.Elapsed.TotalSeconds }
            if ($t) { $a = if ($w.Elapsed.TotalSeconds - $t -lt 2) { 1 } else { -1 }; $o = [Text.Encoding]::ASCII.GetBytes("{`"t`":`"touches`",`"avance`":$a}"); $null = $u.Send($o, $o.Length, "127.0.0.1", 26790) }; Start-Sleep -Milliseconds 100 }
        Lis "robot"; "--- porte"; (Lis "porte") -split "`n" | select -Last 4; "--- proxy"; (Lis "proxy") -split "`n" | select -Last 6; return
    }
    Write-Host @"

  C'est prêt. Dans Minecraft, avec ton COMPTE D'ESSAI :

   1. Options > Vidéo : balancement de la caméra coupé, plein écran fenêtré
   2. Jouer > Serveurs > Ajouter : adresse  localhost   port  19170
   3. Dans le chat :  .porte
   4. Fais le tour de la porte, passe-la, puis RETOURNE-TOI : on y voit Minecraft.
      Reviens par la porte, et recommence par l'autre face (F8 : retour forcé)

  Pendant que Minecraft est devant ET relié à ce serveur, des images de sa fenêtre
  sont gardées sur ce PC (dossier images), pour que Claude voie le calage.
  Entrée, ou la croix de cette fenêtre : tout s'arrête.

"@
    Add-Type -AssemblyName System.Drawing
    Add-Type 'using System;using System.Text;using System.Runtime.InteropServices;public class F{public struct R{public int a,b,c,d;}public struct P{public int x,y;}[DllImport("user32.dll")]public static extern IntPtr GetForegroundWindow();[DllImport("user32.dll",CharSet=CharSet.Unicode)]static extern int GetWindowText(IntPtr w,StringBuilder s,int n);[DllImport("user32.dll")]public static extern bool GetClientRect(IntPtr w,out R r);[DllImport("user32.dll")]public static extern bool ClientToScreen(IntPtr w,ref P p);[DllImport("user32.dll")]public static extern bool SetProcessDPIAware();public static string T(IntPtr w){var s=new StringBuilder(200);GetWindowText(w,s,200);return s.ToString();}}'
    $null = [F]::SetProcessDPIAware(); $n = 0; $jpg = [Drawing.Imaging.ImageCodecInfo]::GetImageEncoders() | ? MimeType -eq "image/jpeg"; $q = New-Object Drawing.Imaging.EncoderParameters 1; $q.Param[0] = New-Object Drawing.Imaging.EncoderParameter ([Drawing.Imaging.Encoder]::Quality), 70L
    $dit = ""; $relie = $false; $tour = 0; $titre = ""
    while ($true) {
        while ([Console]::KeyAvailable) { if ([Console]::ReadKey($true).Key -eq "Enter") { return } }
        if ($tour++ % 8 -eq 0) { $c = ([regex]::Matches((Lis "serveur"), "Player connected").Count) - ([regex]::Matches((Lis "serveur"), "Player disconnected").Count); $relie = $c -gt 0; $e = if ($relie) { "relié" } else { "en attente du jeu" }; if ($e -ne $dit) { $dit = $e; Write-Host "  $e" }
            $g = Get-Process Minecraft.Windows -ea 0 | ? { $_.MainWindowTitle } | select -First 1
            if ($g -and $g.MainWindowTitle -ne $titre) { $titre = $g.MainWindowTitle; Get-Process nexus-bedrock -ea 0 | ? { $_.Path -like "$d\*" } | Stop-Process -Force; $p += Lance "porte" "nexus-bedrock.exe --journal --dossier `"$d\donnees`" --fenetre `"$titre`""; Write-Host "  jeu trouvé : $titre" } }
        $w = [F]::GetForegroundWindow()
        if ($relie -and $n -lt 900 -and $titre -and [F]::T($w) -eq $titre) {
            $r = New-Object F+R; $o = New-Object F+P; $null = [F]::GetClientRect($w, [ref]$r); $null = [F]::ClientToScreen($w, [ref]$o)
            if ($r.c -gt 100 -and $r.d -gt 100) { try { $m = New-Object Drawing.Bitmap $r.c, $r.d; $z = [Drawing.Graphics]::FromImage($m); $z.CopyFromScreen($o.x, $o.y, 0, 0, $m.Size); $m.Save("$d\images\jeu-$(Get-Date -f HHmmss-fff).jpg", $jpg, $q); $n++ } catch { } finally { if ($z) { $z.Dispose() }; if ($m) { $m.Dispose() } } }
        }
        Start-Sleep -Milliseconds 250
    }
} finally { foreach ($x in $p) { if (-not $x.HasExited) { $null = taskkill /T /F /PID $x.Id 2>&1 } } }
