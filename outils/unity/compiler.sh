#!/bin/bash
# compiler.sh : la bibliothèque du nexus pour Unity (nexus_pont.dll, libnexus_pont.so : le même cœur que Godot et Satisfactory) sur le PC d'essai, puis le greffon BepInEx ici. Aucun éditeur Unity, aucun compte.
#   compiler.sh          tout → dist/nexus-unity.zip (paquet pour son projet), dist/nexus-greffon.zip (jeux à mods)
#   compiler.sh cs       seulement le C# (dix secondes)
set -eo pipefail; cd "$(dirname "$0")/../.."; U=$PWD/outils/unity; P=$U/com.iris.nexus; B=$P/Plugins/x86_64; R=~/.cache/nexus-unity-ref; mkdir -p $B dist $R
if [ "$1" != cs ]; then
  E=$(portable ssh-cmd); H=$(portable hote); D=nexus-banc/rust-$(basename "$PWD"); portable "mkdir -p $D/src $D/cible $D/registre; docker image inspect nexus-rust >/dev/null"
  rsync -a --delete --exclude target -e "$E" scene lien pont "$H:$D/src/"
  dans() { portable "docker run --rm -u \$(id -u):\$(id -g) -e HOME=/tmp -e CARGO_HOME=/r -e CARGO_INCREMENTAL=0 -e CARGO_PROFILE_VITE_STRIP=symbols -e CARGO_TARGET_DIR=/cible/$1 -v ~/$D/registre:/r -v ~/$D/cible:/cible -v ~/$D/src:/src -w /src/pont nexus-rust cargo ${*:2} 2>&1 | grep -v 'Compiling\|Downloaded\|Downloading' | tail -30; exit \${PIPESTATUS[0]}"; }
  dans linux rustc --lib --crate-type cdylib --profile vite -- -C link-arg=-Wl,-soname,libnexus_pont.so & a=$!; dans dll rustc --lib --crate-type cdylib --profile vite --target x86_64-pc-windows-gnu -- -C link-arg=-static & b=$!; wait $a; wait $b; dans linux build --profile vite --examples
  mkdir -p $U/essai/bin; rsync -a -e "$E" "$H:$D/cible/linux/vite/libnexus_pont.so" "$H:$D/cible/dll/x86_64-pc-windows-gnu/vite/nexus_pont.dll" $B/; rsync -a -e "$E" "$H:$D/cible/linux/vite/examples/"{visite,vivant} $U/essai/bin/
fi
# les références : seulement des signatures, jamais livrées
[ -d $R/unity ] || { curl -sfL -o $R/u.zip https://nuget.bepinex.dev/v3/package/unityengine.modules/2019.4.40/unityengine.modules.2019.4.40.nupkg; python3 -m zipfile -e $R/u.zip $R/unity; }
[ -d $R/bepinex ] || { gh release download v5.4.23.6 -R BepInEx/BepInEx -p 'BepInEx_linux_x64*' -O $R/b.zip --clobber; python3 -m zipfile -e $R/b.zip $R/bepinex; }
for p in greffon essai; do dotnet build $U/$p -c Release -v q --nologo -p:Ref=$R 2>&1 | grep -E "error|warn.*(CS0[0-9]+)|Err" | sort -u | head -40 || true; done
G=$(mktemp -d); mkdir -p $G/BepInEx/plugins/Nexus; cp $U/greffon/bin/Release/NexusPortes.dll $B/* $G/BepInEx/plugins/Nexus/; cp docs/UNITY.md $G/BepInEx/plugins/Nexus/LISEZ-MOI.md 2>/dev/null || true; rm -f dist/nexus-greffon.zip dist/nexus-unity.zip; (cd $G; python3 -m zipfile -c $OLDPWD/dist/nexus-greffon.zip BepInEx); rm -rf $G; (cd $U; python3 -m zipfile -c ../../dist/nexus-unity.zip com.iris.nexus); ls -la dist/*.zip $U/*/bin/Release/*.dll
