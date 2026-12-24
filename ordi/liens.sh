#!/bin/bash
# Les noms de busybox : /bin/ls, /usr/bin/awk… lus dans ses sources une fois compilées.
sed -nE 's/^IF_[A-Z0-9_]+\(APPLET[A-Z_]*\((.*)$/\1/p' "$1/include/applets.h" > /dev/null
cd "$1" && make -s busybox.links >/dev/null 2>&1; cat busybox.links
