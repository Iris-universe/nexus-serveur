#!/usr/bin/env python3
"""Les deux vues d'une partie de a-deux.py côte à côte, en accéléré : qui fait quoi, le temps de jeu, les crédits de chacun.
  film-deux.py Essai.mkv Ami.mkv partie.log sortie.mp4 [vitesse=15] [NOM_1 NOM_2]"""
import re, subprocess, sys
from pathlib import Path
a, b, log, sortie = sys.argv[1:5]; v = float(sys.argv[5]) if len(sys.argv) > 5 else 15; noms = (sys.argv[6:] + ["Joueur 1", "Joueur 2"][len(sys.argv[6:]):])[:2]
sys.argv = sys.argv[:1]; src = (Path(__file__).parent / "film-partie.py").read_text(); NOMS = eval(re.search(r"^NOMS = (\{.*\})$", src, re.M)[1])
t = Path(log).read_text(); ecrit = lambda s: s.replace("\\", "").replace("'", "’").replace(":", "\\:").replace("%", "\\%").replace(",", "\\,")
d = float(subprocess.run(["ffprobe", "-v", "error", "-show_entries", "format=duration", "-of", "csv=p=0", a], capture_output=True, text=True).stdout)
def bandeau(qui, x):
    l = [(float(m) * 60, q, int(c)) for m, q, c in re.findall(rf"^{qui} +([\d.]+) min  (.*?)   \[(\d+) cr", t, re.M)]; f, titre = [], "Premier colis"
    for i, (s, q, c) in enumerate([(0, "", 500)] + l):
        if m := re.match(r"« (\w+) » pris", q): titre = NOMS.get(m[1], m[1])
        if m := re.match(r"« (\w+) » livré", q): titre = NOMS.get(m[1], m[1]) + " \u2713"
        fin = l[i][0] if i < len(l) else d
        if fin > s: f.append(f"drawtext=text='{ecrit(titre)}   {c} crédits':x={x}:y=16:fontsize=24:fontcolor=white:box=1:boxcolor=0x080A14@0.75:boxborderw=8:enable='between(t,{s / v:.2f},{fin / v:.2f})'")
    return f
W = 960; f = bandeau("Essai", 16) + bandeau("Ami", W + 20) + [f"drawtext=text='{ecrit(n)}':x={x}:y=h-40:fontsize=22:fontcolor=0xFF9A3D:box=1:boxcolor=0x080A14@0.75:boxborderw=7" for n, x in zip(noms, (16, W + 20))]
p = Path("/tmp/film-deux.txt"); p.write_text(f"[0]setpts=PTS/{v},fps=30,scale={W}:-2[a];[1]setpts=PTS/{v},fps=30,scale={W}:-2,pad=iw+4:ih:4:0:0x080A14[b];[a][b]hstack," + ",".join(f) + ",scale=trunc(iw/2)*2:trunc(ih/2)*2")
sys.exit(subprocess.run(["nice", "-n", "15", "ffmpeg", "-loglevel", "error", "-y", "-i", a, "-i", b, "-filter_complex_script", str(p), "-an", "-c:v", "libx264", "-threads", "2", "-preset", "medium", "-crf", "25", "-pix_fmt", "yuv420p", "-movflags", "+faststart", sortie]).returncode)
