#!/bin/bash
# planche.sh SORTIE.jpg IMAGE… : quatre images par planche au plus, pour relire un essai
o=$1; shift; i=(); for f in "$@"; do i+=(-i "$f"); done; n=$#; f=""; for ((k=0;k<n;k++)); do f+="[$k]scale=800:450[v$k];"; done; l="0_0|800_0|0_450|800_450"; s=""; for ((k=0;k<n;k++)); do s+="[v$k]"; done
ffmpeg -loglevel error -y "${i[@]}" -filter_complex "$f${s}xstack=inputs=$n:layout=$(echo "$l" | cut -d'|' -f1-$n)" -q:v 3 "$o"
