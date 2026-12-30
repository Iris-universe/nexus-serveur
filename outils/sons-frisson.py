#!/usr/bin/env python3
"""Le battement de cœur des frissons (docs/FRISSONS.md), calculé : rien d'enregistré. → mod/src/main/resources/assets/nexus/sounds/frisson/coeur.ogg"""
import json, subprocess
from pathlib import Path
import numpy as np
R = 32000; A = Path(__file__).resolve().parent.parent / "mod/src/main/resources/assets/nexus"; t = np.arange(int(R * .62)) / R
def coup(d, f, a, k): u = np.clip(t - d, 0, None); return a * (t >= d) * np.sin(2 * np.pi * (f * u + 26 * (1 - np.exp(-u * 30)) / 30)) * np.exp(-u * k) * np.minimum(1, u * 260)
b = np.random.default_rng(3).standard_normal(len(t)); b = np.convolve(b, np.ones(90) / 90, "same") * (np.exp(-((t - .02) / .03) ** 2) + .7 * np.exp(-((t - .27) / .03) ** 2))
x = coup(.004, 46, 1, 15) + coup(.25, 58, .68, 19) + 1.2 * b; x = np.tanh(1.5 * x); x[-400:] *= np.linspace(1, 0, 400); x *= .85 / abs(x).max()
p = A / "sounds/frisson/coeur.ogg"; p.parent.mkdir(parents=True, exist_ok=True); subprocess.run(["ffmpeg", "-loglevel", "error", "-y", "-f", "f32le", "-ar", str(R), "-ac", "1", "-i", "-", "-c:a", "libvorbis", "-q:a", "4", "-fflags", "+bitexact", "-flags:a", "+bitexact", str(p)], input=x.astype("<f4").tobytes(), check=True)
f = A / "sounds.json"; s = json.loads(f.read_text()); s["frisson.coeur"] = {"sounds": ["nexus:frisson/coeur"]}; f.write_text(json.dumps(s, indent=0, ensure_ascii=False) + "\n"); print("coeur")
