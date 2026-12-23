#!/usr/bin/env python3
"""Un vrai circuit KiCad → les données du nexus (pistes, pastilles, trous, composants), en mm depuis le coin haut gauche, vu du dessus.
  pcb.py CARTE.kicad_pcb SORTIE.json [--vernis "#rrvvbb"] MOTIF=composant…      (MOTIF : nom d'empreinte KiCad, avec *)
Il faut KiCad (pcbnew) ; python3 du système. Les pastilles d'une empreinte sans composant restent nues : on y soude des fils.
Un plan de cuivre qui couvre plus de la moitié de la carte devient « plein » ; les autres zones deviennent des bandes de 0,6 mm."""
import fnmatch, json, math, sys
a = sys.argv[1:]; vernis = "#1c5c46"
if "--vernis" in a: i = a.index("--vernis"); vernis = a[i + 1]; del a[i:i + 2]
if len(a) < 2: raise SystemExit(__doc__)
import pcbnew
carte = pcbnew.LoadBoard(a[0]); noms = [m.split("=", 1) for m in a[2:]]; mm = pcbnew.ToMM; HAUT = pcbnew.F_Cu
def compo(fp): return next((c for m, c in noms if fnmatch.fnmatch(fp.GetFPIDAsString(), m)), None)
bord = pcbnew.SHAPE_POLY_SET(); assert carte.GetBoardPolygonOutlines(bord), "contour ouvert"; o = bord.Outline(0); pts = [(mm(o.CPoint(i).x), mm(o.CPoint(i).y)) for i in range(o.PointCount())]
x0, x1, z0, z1 = min(p[0] for p in pts), max(p[0] for p in pts), min(p[1] for p in pts), max(p[1] for p in pts); L, P = (max(1, math.ceil(v - .15)) for v in (x1 - x0, z1 - z0)); dx, dz = (L - (x1 - x0)) / 2 - x0, (P - (z1 - z0)) / 2 - z0
def n(v): v = round(v, 2); return int(v) if v == int(v) else v
def ou(p): return min(max(n(mm(p.x) + dx), 0), L), min(max(n(mm(p.y) + dz), 0), P)
def face(l): return 0 if l == HAUT else 1
pistes, vias, trous, pastilles, composants, plans, aplats = [], [], [], [], [], [False, False], []
for t in carte.GetTracks():
    if t.GetClass() == "PCB_VIA": vias.append([*ou(t.GetPosition()), n(mm(t.GetWidth(HAUT))), n(mm(t.GetDrillValue()))])
    else: pistes.append([*ou(t.GetStart()), *ou(t.GetEnd()), n(mm(t.GetWidth())), face(t.GetLayer())])
for fp in sorted(carte.GetFootprints(), key=lambda f: (f.GetReference()[:1], len(f.GetReference()), f.GetReference())):
    c = compo(fp); pads = list(fp.Pads()); k = -1
    if c: k = len(composants); xs, zs = [mm(p.GetPosition().x) + dx for p in pads], [mm(p.GetPosition().y) + dz for p in pads]; composants.append([c, n((min(xs) + max(xs)) / 2), n((min(zs) + max(zs)) / 2), round(fp.GetOrientationDegrees() / 90) % 4 * 90, int(fp.IsFlipped())])
    for p in pads:
        d = mm(p.GetDrillSize().x); s = p.GetSize(HAUT); l, q = mm(s.x), mm(s.y)
        if p.GetAttribute() == pcbnew.PAD_ATTRIB_NPTH: trous.append([*ou(p.GetPosition()), n(d)]); continue
        if round(p.GetOrientationDegrees() / 90) % 2: l, q = q, l
        pastilles.append([*ou(p.GetPosition()), n(l), n(q), 2 if d else face(p.GetLayer()), n(d), int(p.GetShape(HAUT) == pcbnew.PAD_SHAPE_CIRCLE), k])
for z in carte.Zones():
    if z.GetIsRuleArea(): continue
    for lay in z.GetLayerSet().Seq():
        poly = z.GetFilledPolysList(lay)
        if z.GetFilledArea() / 1e12 > L * P / 2 and len(list(z.GetLayerSet().Seq())) == 1: plans[face(lay)] = True; continue
        for i in range(math.ceil(P / .6)):
            y = .3 + .6 * i; deb = None
            for j in range(math.ceil(L / .15) + 1):
                x = .15 * j; dans = poly.Contains(pcbnew.VECTOR2I(pcbnew.FromMM(x - dx), pcbnew.FromMM(y - dz)))
                if dans and deb is None: deb = x
                if not dans and deb is not None:
                    if x - deb >= .3: aplats.append([n(deb), n(y - .3), n(min(x, L)), n(min(y + .3, P)), face(lay)])
                    deb = None
rect = all(min(abs(p[0] - x0), abs(p[0] - x1)) < .06 or min(abs(p[1] - z0), abs(p[1] - z1)) < .06 for p in pts) and abs(bord.Outline(0).Area()) / 1e12 > .97 * (x1 - x0) * (z1 - z0)
r = {"mm": [L, P], "vernis": vernis, "plans": plans, "pistes": pistes, "pastilles": pastilles, "vias": vias, "trous": trous, "composants": composants}
if aplats: r["aplats"] = aplats
if not rect: r["contour"] = [[n(p[0] + dx), n(p[1] + dz)] for i, p in enumerate(pts) if i % math.ceil(len(pts) / 90) == 0]
open(a[1], "w").write(json.dumps(r, separators=(",", ":")) + "\n")
print(f"✓ {a[1]} : {L} × {P} mm, {len(pistes)} pistes, {len(pastilles)} pastilles, {len(vias)} vias, {len(trous)} trous, {len(composants)} composants, {len(aplats)} bandes, {'rectangle' if rect else str(len(r['contour'])) + ' points de contour'}, {len(json.dumps(r, separators=(',', ':')))} octets")
