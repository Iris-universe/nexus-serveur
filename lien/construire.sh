#!/bin/bash
# construire.sh : la liaison pour Linux et Windows, dans lien/dist (le mod l'embarque). Mac : l'action GitHub « lien » (dist-mac), à poser au même endroit.
# Il faut rustup avec les cibles x86_64-unknown-linux-musl et x86_64-pc-windows-gnu, musl-tools et mingw-w64.
set -euo pipefail; cd "$(dirname "$0")"; export CARGO_TARGET_DIR=${CARGO_TARGET_DIR:-$HOME/.cache/cargo-cibles/nexus-lien}; D=dist/nexus-lien; mkdir -p $D
cargo build --release --locked --target x86_64-unknown-linux-musl --target x86_64-pc-windows-gnu
install -m755 "$CARGO_TARGET_DIR/x86_64-unknown-linux-musl/release/nexus-lien" $D/linux-x64; install -m755 "$CARGO_TARGET_DIR/x86_64-pc-windows-gnu/release/nexus-lien.exe" $D/windows-x64.exe; ls -la $D
