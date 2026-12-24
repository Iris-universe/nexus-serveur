#!/usr/bin/env python3
"""La voix du bion buzzer : nombres de 0 à 100 et quelques mots, passés dans un vrai son de buzzer (aigu, grésillant), en .ogg dans les ressources du mod.
  voix-buzzer.py        (Piper, voix française « siwis », CC BY 4.0 ; à relancer seulement pour changer les mots)"""
import json, subprocess, tempfile, wave
from pathlib import Path
R = Path(__file__).resolve().parent.parent / "mod/src/main/resources/assets/nexus"; PY = "/opt/iris-vocal/.venv/bin/python"; V = "/opt/iris-vocal/voix/fr_FR-siwis-medium.onnx"
MOTS = {"bonjour": "Bonjour !", "attention": "Attention !", "ouvert": "Ouvert.", "ferme": "Fermé.", "pret": "Prêt.", "fini": "Terminé.", "quelquun": "Il y a quelqu'un.", "merci": "Merci !", "alerte": "Alerte !", "pause": "Pause."}
DIT = {**{str(i): f"{i}." for i in range(101)}, "cent": "cent", "cents": "cent", "mille": "mille", "moins": "moins", **MOTS}
(R / "sounds/voix").mkdir(parents=True, exist_ok=True)
with tempfile.TemporaryDirectory() as t:
    (Path(t) / "l.txt").write_text("\n".join(DIT.values()) + "\n")
    subprocess.run([PY, "-c", """
import sys, wave
from piper import PiperVoice
v = PiperVoice.load(sys.argv[1])
for i, s in enumerate(open(sys.argv[2]).read().splitlines()):
    with wave.open(f"{sys.argv[3]}/{i}.wav", "wb") as w: v.synthesize_wav(s, w)
""", V, f"{t}/l.txt", t], check=True)
    for i, k in enumerate(DIT):
        # silences coupés, bande d'un piézo, 4 bits
        subprocess.run(["ffmpeg", "-loglevel", "error", "-y", "-i", f"{t}/{i}.wav", "-af", "silenceremove=1:0:-45dB,areverse,silenceremove=1:0:-45dB,areverse,highpass=500,lowpass=4500,acrusher=bits=5:mode=log:mix=.6,acompressor=ratio=6:makeup=4,loudnorm=I=-16:TP=-1.5", "-ac", "1", "-ar", "22050", "-c:a", "libvorbis", "-q:a", "1", R / f"sounds/voix/{k}.ogg"], check=True)
def tours(k): return max(4, round(20 * float(subprocess.run(["ffprobe", "-v", "error", "-show_entries", "format=duration", "-of", "csv=p=0", R / f"sounds/voix/{k}.ogg"], capture_output=True, text=True, check=True).stdout)) + 1)
(R.parent.parent / "voix.json").write_text(json.dumps({k: tours(k) for k in DIT}) + "\n")
f = R / "sounds.json"; o = json.loads(f.read_text()) if f.exists() else {}
o.update({f"voix.{k}": {"sounds": [f"nexus:voix/{k}"]} for k in DIT}); f.write_text(json.dumps(o, indent=0, ensure_ascii=False) + "\n"); print(f"✓ {len(DIT)} sons")
