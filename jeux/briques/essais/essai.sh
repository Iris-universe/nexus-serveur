#!/bin/bash
# essai.sh [SECONDES] : l'hôte ouvert ici, deux visiteurs qui se promènent en même temps, puis le compte des briques gardées. Il faut le profil « vite » déjà compilé.
cd "$(dirname "$0")/.."; T=${CARGO_TARGET_DIR:-target}/vite; D=$(mktemp -d); S=${1:-34}; P=${PORT:-26590}
GARDE=3 $T/nexus-briques --hote "$PWD/hote.js" --garde $D/g.json --ecoute 127.0.0.1:$P >$D/hote 2>&1 & H=$!; for _ in $(seq 100); do grep -q "briques : 127" $D/hote && break; sleep .1; done
timeout 80 $T/examples/tour 127.0.0.1:$P $((S - 4)) b >$D/b 2>&1 & B=$!; timeout 80 $T/examples/tour 127.0.0.1:$P $S a; r=$?; wait $B || r=1; echo "— l'autre —"; cat $D/b; kill $H; wait $H; echo "— l'hôte —"; tail -n +6 $D/hote
node -e 'const {Univers} = require("./univers.js"), u = Univers.importer(require("fs").readFileSync(process.argv[1], "utf8")); console.log("gardé : " + u.compte() + " briques sur " + u.total + ", " + u.poche.reduce((a, b) => a + b) + " en poche"); process.exit(u.compte() === u.total ? 0 : 1)' $D/g.json || r=1; rm -r "$D"; exit $r
