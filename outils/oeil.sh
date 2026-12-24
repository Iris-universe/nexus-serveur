#!/bin/bash
# oeil.sh "x y z" "tx ty tz" NOM [S] : les yeux à x y z (joueur à l'échelle S), photo. DIM=atelier:orbite : dans cette dimension
S=${4:-0.12}; cd "$(dirname "$0")/.." || exit 1; set -- "$1" "$2" "$3"
outils/vue.sh cmd "attribute Essai minecraft:generic.scale base set $S" "execute in ${DIM:-minecraft:overworld} run tp Essai $(python3 - $S $1 $2 <<'P'
import sys,math;s,x,y,z,a,b,c=map(float,sys.argv[1:]);d=(a-x,b-y,c-z);print(x,round(y-1.62*s,4),z,round(math.degrees(math.atan2(-d[0],d[2])),2),round(-math.degrees(math.atan2(d[1],math.hypot(d[0],d[2]))),2))
P
)" >/dev/null; [ -n "$3" ] && { sleep 1.5; outils/vue.sh photo $3; }
