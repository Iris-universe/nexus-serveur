#!/bin/bash
# venir.sh [SECONDES] — essais/accueil.txt attend quelqu'un : ce visiteur-là part d'ici, par internet, avec l'invitation que l'essai a écrite.
set -euo pipefail
F='C:\IrisBuild\SML\Saved\nxp-essais\accueil\invitation.txt'; I=; for _ in $(seq 60); do I=$(pc "Get-Content $F -ErrorAction SilentlyContinue" | tr -d '\r\n ﻿' || true); [ -n "$I" ] && break; sleep 1; done; [ -n "$I" ] || { echo "RATÉ : pas d'invitation"; exit 1; }
E=${CARGO_TARGET_DIR:-$HOME/.cache/cargo-cibles/nexus-pont}/vite/examples
DOSSIER=/tmp/pont-venir VISER=${VISER:-"1.9,1.1,0.8"} timeout 60 "$E/visite" "lien:$(sed 's/^nexus-\([0-9a-f]*\)-\([0-9a-f]*\)$/\1\/\2/' <<< "$I")" "" "${1:-12}"
