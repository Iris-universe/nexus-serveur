#!/usr/bin/env python3
"""Les pattes de chaque composant sur un circuit imprimé → mod/src/main/resources/empreintes.json (en mm depuis le milieu du composant, vu du dessus).
Les mêmes que celles du fer (BROCHES dans pieces-braser.py), remises au pas exact de 2,54 mm ; les petits composants viennent des vraies empreintes KiCad.
  empreintes.py"""
import ast, json, re
from pathlib import Path
R = Path(__file__).resolve().parent.parent; CAT = json.loads((R / "mod/src/main/resources/catalogue.json").read_text())["composants"]
# la table du fer, sans lancer le script qui la contient
src = (R / "outils/pieces-braser.py").read_text(); d = {}
arbre = ast.parse(src); exec(compile(ast.Module([n for n in arbre.body if isinstance(n, ast.FunctionDef) and n.name in ("rang", "ligne") or isinstance(n, ast.Assign) and getattr(n.targets[0], "id", "") in ("XIAO", "BROCHES")], []), "broches", "exec"), d)
KICAD = {"xiao_s3": ["*XIAO*S3*"], "xiao_c3": ["*XIAO*C3*"], "pico": ["*Pico*"], "esp32": ["*ESP32*Dev*"], "ws2812": ["*WS2812B*5.0x5.0*"], "condo": ["*C_0603*", "*C_0805*"], "barrette_m": ["*PH254-1x3P*"], "barrette_f": ["*FH254-1x3P*"]}
SANS = {"nema17"}   # un moteur ne se pose pas sur un circuit
def n(v): v = round(v, 2); return int(v) if v == int(v) else v
def pas(v, d): k = round((v - d) / 2.54); return d + 2.54 * k if abs(v - d - 2.54 * k) < .08 else v
o = {}
for k, l in d["BROCHES"].items():
    if k in SANS: continue
    m = CAT[k]["mm"]; pts = [(pas(p[0], l[0][0]), pas(p[2], l[0][2])) for p in l]; ecart = min((((a[0] - b[0]) ** 2 + (a[1] - b[1]) ** 2) ** .5 for i, a in enumerate(pts) for b in pts[:i]), default=2.54)
    t = min(1.7, round(ecart - .35, 2)); trou = 1 if t == 1.7 else round(max(.45, t * .6), 2)
    o[k] = [[n(x - m[0] / 2), n(z - m[2] / 2), t, t, trou, int(i > 0), p[3]] for i, ((x, z), p) in enumerate(zip(pts, l))]
o["ws2812"] = [[-2.45, -1.65, 1.5, .9, 0, 0, "5V"], [-2.45, 1.65, 1.5, .9, 0, 0, "DOUT"], [2.45, 1.65, 1.5, .9, 0, 0, "GND"], [2.45, -1.65, 1.5, .9, 0, 0, "DIN"]]
o["condo"] = [[-.77, 0, .9, .95, 0, 0, "1"], [.77, 0, .9, .95, 0, 0, "2"]]
o["barrette_m"] = [[-2.54, 0, 1.7, 1.7, 1, 0, "5V"], [0, 0, 1.7, 1.7, 1, 1, "DATA"], [2.54, 0, 1.7, 1.7, 1, 1, "GND"]]
o["barrette_f"] = [[-2.54, 0, 1.7, 1.7, 1, 0, "GND"], [0, 0, 1.7, 1.7, 1, 1, "DATA"], [2.54, 0, 1.7, 1.7, 1, 1, "5V"]]
# ce qui se pose à la main sur une carte (le tapis) : « pas » = 2,54 ; + et - d'une LED, A et K d'une diode, 2 = le curseur
def rang(noms, x, z, ecart=2.54): return [[n(x + ecart * i), z, 1.7, 1.7, 1, int(i > 0), s] for i, s in enumerate(noms)]
o["resistance"] = rang("12", -5.08, 0, 10.16); o["led_5"] = rang("+-", -1.27, 0); o["diode"] = rang("AK", -5.08, 0, 10.16); o["transistor"] = rang("CBE", -2.54, 0); o["potentiometre"] = rang("123", -5.08, -8, 5.08); o["barrette"] = rang("123456", -6.35, 0)
o["connecteur"] = rang(["5V", "DATA", "GND"], -5.08, 0, 5.08)
f = R / "mod/src/main/resources/empreintes.json"
f.write_text("{\n" + ",\n".join(f' "{k}": {json.dumps({"kicad": KICAD.get(k, []), "pattes": v}, ensure_ascii=False)}' for k, v in o.items()) + "\n}\n"); print(f"✓ {f.relative_to(R)} : {len(o)} composants, {sum(map(len, o.values()))} pattes")
