#!/bin/bash
# construire.sh : le greffon en un fichier (dist/NexusUnivers.cszip) ; Carbon le compile lui-même au démarrage du serveur.
set -e; cd "$(dirname "$0")/../.."; mkdir -p dist; rm -f dist/NexusUnivers.cszip; C=outils/unity/com.iris.nexus/Runtime
python3 -I - dist/NexusUnivers.cszip jeux/rust/greffon/{NexusUnivers,Formes}.cs $C/{Coeur,Json,Repere}.cs <<'P'
import os, sys, zipfile
with zipfile.ZipFile(sys.argv[1], "w", zipfile.ZIP_DEFLATED) as z:
    for f in sys.argv[2:]: z.write(f, os.path.basename(f))
P
ls -l dist/NexusUnivers.cszip
