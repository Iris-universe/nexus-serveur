#!/bin/bash
# embarquer.sh — compile pont/ pour Windows (bibliothèque statique, CRT dynamique comme Unreal) et la pose dans le mod. Les .lib : jamais dans git.
set -euo pipefail
R=$(cd "$(dirname "$0")/../../.." && pwd); D=$R/jeux/satisfactory/Mods/NexusPortes/Source/ThirdParty/NexusPont
export PATH=$HOME/.cargo/bin:$PATH CARGO_TARGET_DIR=${CARGO_TARGET_DIR:-$HOME/.cache/cargo-cibles/nexus-pont-win}
cd "$R/pont"; nice -n 15 cargo xwin build --release --target x86_64-pc-windows-msvc
mkdir -p "$D"; cp "$CARGO_TARGET_DIR/x86_64-pc-windows-msvc/release/nexus_pont.lib" nexus_pont.h "$D/"
for v in $(cargo tree --target x86_64-pc-windows-msvc --prefix none | sed -n 's/^windows_x86_64_msvc v\([0-9.]*\).*/\1/p' | sort -u); do cp ~/.cargo/registry/src/*/windows_x86_64_msvc-"$v"/lib/windows.*.lib "$D/"; done
ls -l "$D"
