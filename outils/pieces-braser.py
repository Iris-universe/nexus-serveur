#!/usr/bin/env python3
"""Le poste à braser (fer, tube d'étain, tapis), les broches de chaque composant, ce qui se brase et ce qu'on en monte ; écrits dans un univers.
  pieces-braser.py DOSSIER_UNIVERS        (après pieces-imprimante.py : les faces imprimées servent de coque)
Formes à l'échelle, sans vrai plan derrière : « idée ». Repère : mm depuis le coin, Y en haut, nord = z 0. Dernier nombre d'une boîte : 1 s'allume, 3 bouge à part.
Une broche : [x, y, z, nom], en mm sur le composant à plat (catalogue.json). 5V, 3V3, GND, SDA et SCL se partagent ; un autre nom prend une patte libre de la puce."""
import hashlib, json, sys
from pathlib import Path
if len(sys.argv) != 2: raise SystemExit(__doc__)
U = Path(sys.argv[1]); ID = json.loads((U / "univers.json").read_text())["id"]; N, M = "nexus:", "minecraft:"
CAT = json.loads((Path(__file__).resolve().parent.parent / "mod/src/main/resources/catalogue.json").read_text())
NUIT, BORD, GRIS, CLAIR, ORANGE, CUIVRE, CYAN, OR = "#1e212c", "#3a3f52", "#8f98b4", "#dfe4f0", "#e07a2c", "#d68e4e", "#40d0e2", "#f0c850"
def b(x, y, z, l, h, p, c, m=0): return [round(v, 1) for v in (x, y, z, x + l, y + h, z + p)] + [c] + ([m] if m else [])

# --- les vraies pattes (au pas de 2,54), en gardant celles qui servent
def rang(n, x, z0, y, noms): return [[round(x, 1), y, round(z0 + 2.54 * i, 1), s] for i, s in noms.items() if i < n]
def ligne(z, x0, y, noms, pas=2.54): return [[round(x0 + pas * i, 1), y, z, s] for i, s in enumerate(noms)]
XIAO = rang(7, 16.7, 3, 1, {0: "5V", 1: "GND", 2: "3V3"}) + rang(7, 1.3, 3, 1, {0: "D0", 1: "D1", 2: "D2", 3: "D3", 4: "SDA", 5: "SCL", 6: "TX"})
BROCHES = {
  "xiao_s3": XIAO, "xiao_c3": XIAO,
  "pico": rang(20, 19.6, 1.5, 1, {0: "5V", 2: "GND", 4: "3V3"}) + rang(20, 1.4, 1.5, 1, {0: "GP0", 1: "GP1", 3: "GP2", 4: "GP3", 5: "SDA", 6: "SCL", 8: "GP6", 9: "GP7"}),
  "esp32": rang(19, 1.3, 4, 1.6, {0: "5V", 5: "GND", 18: "3V3"}) + rang(19, 26.7, 4, 1.6, {4: "D15", 5: "D2", 6: "D4", 9: "D5", 10: "D18", 12: "SDA", 15: "SCL"}),
  "micro": ligne(2, 3.7, 1.6, ["OUT", "GND", "5V"]), "gyro": ligne(1.8, 1.8, 1.6, ["3V3", "GND", "SCL", "SDA"]), "nfc": ligne(2, 15, 1.6, ["GND", "3V3", "SDA", "SCL"]),
  "radio_rx": ligne(12.5, 11, 1.6, ["5V", "DATA", "GND"]), "radio_tx": ligne(17.5, 7, 1.6, ["DATA", "5V", "GND"]), "ir": [[1.2, 1, 1, "OUT"], [3.8, 1, 1, "GND"], [9, 1, .6, "IN"], [11, 1, .6, "GND"], [13, 1, .6, "3V3"]],
  "rp2040_zero": rang(9, 1.3, 1.6, 1, {0: "5V", 1: "GND", 2: "3V3", 3: "GP29", 4: "GP28"}) + rang(9, 16.7, 1.6, 1, {0: "GP0", 1: "GP1", 2: "GP2", 4: "SDA", 5: "SCL"}),
  "nrf52840": XIAO, "xiao_c6": XIAO, "sx1262": rang(7, 1.3, 3, 1.6, {0: "3V3", 1: "GND", 2: "CS", 3: "SCK"}) + rang(7, 16.7, 3, 1.6, {0: "MOSI", 1: "MISO", 2: "BUSY"}), "gps_m10": ligne(1.5, 5.2, 1.6, ["3V3", "GND", "TX", "RX"]), "microsd": ligne(1.5, 2.7, 1.6, ["5V", "GND", "MISO", "MOSI", "SCK", "CS"]),
  "modem_5g": ligne(51, 5, .8, ["3V3", "GND", "D+", "D-"]), "dwm3000": rang(8, 22, 2, .8, {0: "3V3", 1: "GND", 2: "CS", 3: "SCK"}) + rang(8, 8.6, 2, .8, {0: "MOSI", 1: "MISO"}),
  "ecran": ligne(43.5, 9, 1.6, ["GND", "3V3", "SCK", "MOSI", "DC", "CS"], 4), "anneau_led": [[30, 1.6, 65, "5V"], [34, 1.6, 65, "DIN"], [38, 1.6, 65, "GND"]], "led": [[28, 2, 60.6, "5V"], [31, 2, 60.6, "DIN"], [34, 2, 60.6, "GND"]],
  "pogo": [[1.6, 4, 1.5, "5V"], [6.7, 4, 1.5, "DATA"], [11.8, 4, 1.5, "GND"]], "batterie": [[14, 6, 48, "5V"], [20, 6, 48, "GND"]], "nema17": [[15 + 4 * i, 40, 40, s] for i, s in enumerate(("A1", "A2", "B1", "B2"))],
  "led_rgb": [[.8, 2, 2.5, "R"], [2, 2, 2.5, "GND"], [3.1, 2, 2.5, "G"], [4.3, 2, 2.5, "B"]], "bouton": [[.7, 3.5, .7, "IN"], [5.3, 3.5, 5.3, "GND"]], "buzzer": [[3, 8.5, 6, "OUT"], [9, 8.5, 6, "GND"]]}
# --- ce qui se brase : les bions du mod où au moins deux composants se relient, et la forme imprimée qui leur sert de coque
MONTES = {k: v for k, v in CAT["bions"].items() if not v.get("ancien") and sum(n for c, n in v["recette"].items() if c in BROCHES) >= 2 and "nema17" not in v["recette"]}
def carte(k): return sorted(c for c, n in MONTES[k]["recette"].items() if c in BROCHES for _ in range(n))
def coque(k): m = MONTES[k]["mm"]; return "dock-plat" if k == "dock" else ("plaque-64" if m == 64 else "plaque-128") if MONTES[k].get("face") else "coque-bion"

def fer():
    """La station derrière, le support à ressort devant avec le fer dedans, l'éponge à gauche, la paille de laiton à droite."""
    l = [b(0, 0, 42, 96, 46, 54, NUIT), b(2, 46, 44, 92, 2, 50, BORD), b(8, 20, 41.2, 44, 18, .8, "#0b1a22"), b(12, 25, 40.6, 6, 8, .6, CYAN, 1), b(21, 25, 40.6, 6, 8, .6, CYAN, 1), b(30, 25, 40.6, 6, 8, .6, CYAN, 1), b(42, 29, 40.6, 5, 4, .6, ORANGE, 1), b(64, 20, 36, 18, 18, 6, GRIS), b(72, 30, 35.4, 2, 7, .6, ORANGE), b(8, 8, 41.4, 12, 6, .6, CLAIR), b(26, 8, 41.4, 6, 6, .6, ORANGE)]
    l += [b(0, 0, 0, 96, 5, 42, BORD), b(5, 5, 5, 26, 5, 30, OR), b(6, 10, 6, 24, 1.4, 28, "#e2b450"), b(65, 5, 7, 26, 16, 26, GRIS), b(68, 21, 10, 20, 2, 20, "#c79a3a")]
    for i in range(4): x, z = 74 + 5 * (i % 2), 14 + 8 * (i // 2); l.append(b(x, 23, z, 3, 1.6, 4, OR))
    for y in range(12, 62, 7):   # le ressort : des anneaux carrés
        l += [b(40, y, 12, 16, 1.8, 1.8, CLAIR), b(40, y, 26.2, 16, 1.8, 1.8, CLAIR), b(40, y + 2.5, 13.8, 1.8, 1.8, 12.4, CLAIR), b(54.2, y + 2.5, 13.8, 1.8, 1.8, 12.4, CLAIR)]
    l += [b(x, 5, z, 1.6, 58, 1.6, GRIS) for x in (40, 54.4) for z in (12, 26.4)] + [b(38, 62, 10, 20, 3, 4, GRIS), b(38, 62, 26, 20, 3, 4, GRIS), b(38, 62, 14, 4, 3, 12, GRIS), b(54, 62, 14, 4, 3, 12, GRIS)]
    l += [b(47.3, 12, 19.3, 1.4, 5, 1.4, OR, 3), b(46.6, 17, 18.6, 2.8, 5, 2.8, CUIVRE, 3), b(46, 22, 18, 4, 32, 4, "#bec4d2", 3), b(43.6, 54, 15.6, 8.8, 9, 8.8, ORANGE, 3), b(44.3, 63, 16.3, 7.4, 48, 7.4, BORD, 3), b(43.8, 82, 15.8, 8.4, 14, 8.4, NUIT, 3), b(46.4, 111, 18.4, 3.2, 16, 3.2, NUIT, 3)]
    return {"nom": "Fer à souder", "etat": "idee", "mm": [96, 128, 96], "effet": "Pose un tapis et de l'étain à côté, donne-lui du courant. Clic droit.", "machine": {"watts": 60, "fer": {"pointe": [48, 12, 20], "broches": BROCHES, "recettes": list(MONTES)}}, "boites": l}
def etain():
    """Un petit tube d'étain : deux joues et le fil enroulé."""
    l = [b(4, y, 0, 24, 2.5, 32, BORD) for y in (0, 29.5)] + [b(0, y, 4, 32, 2.5, 24, BORD) for y in (0, 29.5)] + [b(6, 2.5, 3, 20, 27, 26, "#c9d2ea"), b(3, 2.5, 6, 26, 27, 20, "#c9d2ea")] + [b(5.5, 5 + 4 * i, 2.5, 21, .8, 27, "#a8b0c4") for i in range(6)] + [b(11, 31, 11, 10, 1, 10, NUIT), b(26, 14, 26, 1, 1, 6, "#e8ecf8")]
    return {"nom": "Tube d'étain", "etat": "idee", "mm": [32, 32, 32], "effet": "15 g de fil à souder : 150 points. À poser à côté du fer.", "prix": 6, "machine": {"etain": 150}, "boites": l}
def tapis():
    L, P = 256, 192; l = [b(0, 0, 0, L, 11, P, "#8a5a3a"), b(0, 11, 0, L, 1, P, "#a06c46"), b(4, 12, 4, L - 8, 3.4, P - 8, "#1d3a5c")]
    for i in range(1, 12): l.append(b(4 + 20.6 * i, 15.4, 8, .8, .3, P - 16, "#2f5680"))
    for i in range(1, 9): l.append(b(8, 15.4, 4 + 20.4 * i, L - 16, .3, .8, "#2f5680"))
    l += [b(8, 15.4, P - 20, L - 16, .6, 1.2, "#6f9fd0")] + [b(14 + 24 * i, 15, P - 17, 18, .8, 9, "#16304c") for i in range(8)] + [b(212, 15, P - 17, 30, .9, 9, ORANGE)]
    return {"nom": "Tapis à souder", "etat": "idee", "mm": [L, 16, P], "effet": "Il ne craint pas le fer. Ce qu'on brase se pose dessus.", "machine": {"plateau": True}, "boites": l}
def boitier():
    l = [b(0, 0, 0, 48, 3, 48, CLAIR, 2)] + [b(*q, CLAIR, 2) for q in ((0, 3, 0, 48, 45, 3), (0, 3, 45, 48, 45, 3), (0, 3, 3, 3, 45, 42), (45, 3, 3, 3, 45, 42))] + [b(*q, GRIS, 2) for q in ((3, 3, 3, 5, 38, 5), (40, 3, 3, 5, 38, 5), (3, 3, 40, 5, 38, 5), (40, 3, 40, 5, 38, 5))]
    return {"nom": "Coque de bion", "etat": "idee", "mm": [48, 48, 48], "effet": "S'imprime. Avec une électronique brasée et un aimant : un bion.", "imprime": {"grammes": 50}, "boites": l}
PIECES = {"fer": (fer, [M + "iron_ingot"] * 3 + [M + "copper_ingot", M + "redstone", N + "coque"]), "etain": (etain, [M + "iron_nugget"] * 4 + [M + "copper_ingot", M + "paper"]), "tapis": (tapis, [M + "clay_ball"] * 3 + [M + "blue_dye", M + "stick", M + "stick"]), "coque-bion": (boitier, None)}

def piece(k): return {"type": "neoforge:components", "items": N + "piece", "components": {N + "piece": k}, "strict": False}
def recette(nom, ing, res):
    r = U / f"data/{ID}/recipe/{nom}.json"; r.parent.mkdir(parents=True, exist_ok=True); r.write_text(json.dumps({"type": M + "crafting_shapeless", "category": "misc", "ingredients": ing, "result": res}, indent=1) + "\n")
for nom, (f, r) in PIECES.items():
    d = f(); t = d["mm"]
    for x in d["boites"]: assert all(0 <= x[i] < x[i + 3] <= t[i] for i in range(3)), (nom, x)
    assert len(d["boites"]) <= 256; F = U / f"pieces/{nom}.json"; relie = {k: v for k, v in (json.loads(F.read_text()) if F.exists() else {}).items() if k in ("ossature", "connecteurs")}  # écrits par pieces-connecteurs.py
    F.write_text(json.dumps({"etiquettes": [], **d, **relie}, ensure_ascii=False) + "\n"); print(f"✓ {nom} : {len(d['boites'])} boîtes")
    if r: recette(nom, [{"item": i} for i in r], {"id": N + "piece", "count": 1, "components": {N + "piece": f"{ID}:{nom}"}})
# électronique brasée + coque (toute faite, ou sortie de l'imprimante) + le reste = le bion
for k, v in MONTES.items():
    e = "nexus:elec-" + hashlib.sha256(",".join(carte(k)).encode()).hexdigest()[:16]; c = coque(k); libre = [i for i, n in v["recette"].items() if i not in BROCHES and i != "coque" for _ in range(n)]
    imprimee = [{"type": "neoforge:compound", "children": [{"item": N + "coque"}, piece(f"{ID}:{c}")]}] if (U / f"pieces/{c}.json").exists() else [{"item": N + "coque"}]
    # le dock imprimé pèse plus que deux coques : il les remplace d'un coup
    imprimee = [piece(f"{ID}:{c}")] if c == "dock-plat" and (U / f"pieces/{c}.json").exists() else imprimee * v["recette"].get("coque", 1)
    recette(f"monter-{k.replace('_', '-')}", [piece(e)] + imprimee + [{"item": N + i} for i in libre], {"id": N + k, "count": 1}); print(f"✓ {k} = {' + '.join(carte(k))}, {c}{''.join(', ' + i for i in libre)}")
u = json.loads((U / "univers.json").read_text())
if "braser@1" not in u["requis"]: u["requis"].append("braser@1"); (U / "univers.json").write_text(json.dumps(u, ensure_ascii=False, indent=1) + "\n")
