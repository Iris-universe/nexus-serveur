#!/bin/bash
# jouer.sh MOD BLOC : sur le banc déjà lancé, le joueur pose le bloc, l'ouvre, le casse en survie et ramasse. Répond posé/ouvert/cassé/ramassé.
cd "$(dirname "$0")"; M=$1; B=$2; c() { ./banc.sh cmd "$@" | grep -v '^$'; }; t() { ./banc.sh touche "$@"; }
c "gamemode creative Essai" "clear Essai" "kill @e[type=item]" "fill -2 -60 -22 2 -57 -15 air" "tp Essai 0.5 -60 -19.5 0 45" "item replace entity Essai weapon.mainhand with $B" >/dev/null; sleep 1.5
t mousemove 640 361; t click 3; sleep 1.2; P=$(c "execute if block 0 -60 -18 $B"); c "clear Essai" "gamemode survival Essai" > /dev/null; sleep 0.8; t click 3; sleep 1.5; O=$(c "uni menus"); ./banc.sh photo $M-A-ecran; case "$O" in InventoryMenu*) ;; *) t key Escape; sleep 0.6 ;; esac
c "item replace entity Essai weapon.mainhand with netherite_pickaxe[enchantments={levels:{efficiency:5}}]" "effect give Essai haste 60 3" >/dev/null; sleep 0.8; t mousedown 1; sleep 7; t mouseup 1; sleep 0.5; K=$(c "execute if block 0 -60 -18 air"); c "tp Essai 0.5 -60 -17.5" >/dev/null; sleep 1.5; R=$(c "clear Essai $B 0"); echo "JEU $M $B | posé: $P | menu: $O | cassé: $K | ramassé: $R"
