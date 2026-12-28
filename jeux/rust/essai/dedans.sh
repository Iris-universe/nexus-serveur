#!/bin/bash
# dans le conteneur : le serveur Rust officiel avec Carbon, petite carte, joignable seulement depuis la machine
cd /w/serveur; [ "$CARBON" = non ] || source carbon/tools/environment.sh
export LD_LIBRARY_PATH=$PWD:$PWD/RustDedicated_Data/Plugins/x86_64:$LD_LIBRARY_PATH
exec ./RustDedicated -batchmode -nographics -logfile /dev/stdout +server.ip 127.0.0.1 +server.port 28015 +server.queryport 28017 +rcon.ip 127.0.0.1 +rcon.port 28016 +rcon.password essai +rcon.web 1 +app.port -1 +server.identity essai +server.level "Procedural Map" +server.worldsize ${TAILLE:-1000} +server.seed ${GRAINE:-1337} +server.maxplayers 4 +server.hostname "Essai prive" +server.saveinterval 3600 "$@"
