#!/usr/bin/env python3
"""La partie filmée par partie-contrats.py, en accéléré, avec le contrat en cours, le temps de jeu et les crédits.
  film-partie.py partie.mkv partie.log sortie.mp4 [vitesse=15] [décalage=0 : secondes de film avant la minute 0]"""
import re, subprocess, sys
from pathlib import Path
film, log, sortie = sys.argv[1:4]; v = float(sys.argv[4]) if len(sys.argv) > 4 else 15; avant = float(sys.argv[5]) if len(sys.argv) > 5 else 0
NOMS = {"nuit": "La veilleuse", "presence": "Quelqu'un vient", "gardien": "Le portier", "porte": "Après vous", "givre": "Alerte au gel", "courant": "Sa propre lumière", "ranger": "Rien ne traîne", "veilleur": "Le veilleur de nuit", "mine": "Pendant que tu dors", "invention": "De ta main", "portail": "Rallumer le passage"}
l = [(float(t) * 60 + avant, q, int(c)) for t, q, c in re.findall(r"^ *([\d.]+) min  (.*?)   \[(\d+) cr", Path(log).read_text(), re.M)]
duree = float(subprocess.run(["ffprobe", "-v", "error", "-show_entries", "format=duration", "-of", "csv=p=0", film], capture_output=True, text=True).stdout); f, titre, faits = [], "Premier colis, un peu de bois", 0
ecrit = lambda t: t.replace("\\", "").replace("'", "’").replace(":", "\\:").replace("%", "\\%").replace(",", "\\,")
for i, (t, q, c) in enumerate([(0, "", 500)] + l):
    fin = l[i][0] if i < len(l) else duree
    if m := re.match(r"« (\w+) » pris", q): titre = NOMS.get(m[1], m[1])
    if "» livré" in q: faits += 1
    for txt, x in ((f"{titre}", "40"), (f"{int(t // 60)} min   {c} crédits   {faits}/11", "w-tw-40")):
        f.append(f"drawtext=text='{ecrit(txt)}':x={x}:y=34:fontsize=34:fontcolor=white:box=1:boxcolor=0x080A14@0.75:boxborderw=12:enable='between(t,{t / v:.2f},{fin / v:.2f})'")
Path("/tmp/film-partie.txt").write_text(f"setpts=PTS/{v},fps=30,scale=1280:-2," + ",".join(f))
sys.exit(subprocess.run(["nice", "-n", "15", "ffmpeg", "-loglevel", "error", "-y", "-i", film, "-filter_script:v", "/tmp/film-partie.txt", "-an", "-c:v", "libx264", "-threads", "2", "-preset", "medium", "-crf", "25", "-pix_fmt", "yuv420p", "-movflags", "+faststart", sortie]).returncode)
