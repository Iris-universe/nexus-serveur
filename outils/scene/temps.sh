#!/bin/bash
# temps.sh ouvrir BIN | essai [pc|debout|couche|autres|tout] | images DOSSIER | fermer : la page d'un univers daté sur le PC d'essai (vraie puce graphique). BIN : nexus-espace-temps compilé ; DONNEES : ses lieux.
set -eu; cd "$(dirname "$0")"; E=$(portable ssh-cmd); H=$(portable hote); D=/home/xb/nexus-banc/temps; N=temps-banc; P=${PORT:-26655}
case ${1:-} in
 ouvrir) portable "mkdir -p $D/node_modules $D/images"; rsync -a -e "$E" "$2" temps.mjs "$H:$D/"; rsync -a -e "$E" "${DONNEES:-/usr/local/lib/nexus-espace-temps/donnees}" "$H:$D/"; rsync -a -e "$E" /usr/local/lib/tiktok/node_modules/playwright /usr/local/lib/tiktok/node_modules/playwright-core "$H:$D/node_modules/"
   portable "test -x $D/node || (curl -sL https://nodejs.org/dist/v22.12.0/node-v22.12.0-linux-x64.tar.xz | tar xJ -C $D --strip-components=2 node-v22.12.0-linux-x64/bin/node); docker rm -f $N $N-hote >/dev/null 2>&1
   docker run -d --name $N-hote --network host -v $D:$D -e HOME=/tmp --entrypoint $D/nexus-espace-temps nexus-banc --donnees $D/donnees --ecoute 127.0.0.1:$P --seul --sans-tic
   docker run -d --name $N --network host --device /dev/dri --group-add 992 --group-add video --shm-size 1g --memory 3g --user 1000 festival-banc chromium --headless=new --no-sandbox --remote-debugging-port=9379 --use-angle=gl-egl --ignore-gpu-blocklist --enable-gpu-rasterization --blink-settings=primaryHoverType=2,availableHoverTypes=2,primaryPointerType=4,availablePointerTypes=4 --mute-audio --user-data-dir=/tmp/c --hide-scrollbars about:blank
   for i in \$(seq 40); do curl -sf http://127.0.0.1:$P/ -o /dev/null && break; sleep 1; done; sleep 5; docker logs $N-hote 2>&1 | tail -4" ;;
 essai) rsync -a -e "$E" temps.mjs "$H:$D/"; portable "docker exec -e BAVARD=${BAVARD:-} -e QUOI=${2:-tout} -e CDP=http://127.0.0.1:9379 $N-hote timeout 100 $D/node $D/temps.mjs http://127.0.0.1:$P/ $D/images" ;;
 images) rsync -a -e "$E" "$H:$D/images/" "$2/" ;;
 fermer) portable "docker rm -f $N $N-hote; rm -rf $D" ;;
 *) sed -n 2p "$0" ;; esac
