# La boîte d'une application : un écran virtuel, un gestionnaire de fenêtres, l'application. Rien d'autre, et aucun réseau (logiciel.sh).
FROM debian:trixie-slim
RUN apt-get update && apt-get install -y --no-install-recommends xvfb openbox mtpaint mousepad fonts-dejavu-core dbus-x11 hsetroot adwaita-icon-theme librsvg2-common && rm -rf /var/lib/apt/lists/*
# une application remplit l'écran, sans bord ; ses boîtes de dialogue gardent le leur
RUN sed -i 's|<applications>|<applications><application type="normal"><decor>no</decor><maximized>yes</maximized></application><application title="*Toolbar*"><decor>yes</decor><maximized>no</maximized><layer>above</layer><position force="yes"><x>-6</x><y>-40</y></position></application>|' /etc/xdg/openbox/rc.xml && grep -q 'type="normal"' /etc/xdg/openbox/rc.xml
COPY depart/ /depart/
