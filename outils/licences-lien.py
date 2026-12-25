#!/usr/bin/env python3
"""licences-lien.py   les licences des bibliothèques compilées dans nexus-lien → mod/src/main/resources/LICENCES-nexus-lien.txt (livré avec le mod).
Lit lien/Cargo.lock et les sources déjà téléchargées par cargo. À relancer quand Cargo.lock change."""
import collections, glob, os, re, sys
from pathlib import Path
ICI = Path(__file__).resolve().parent.parent; textes = collections.OrderedDict(); manque = []
for n, v in re.findall(r'name = "(.*?)"\nversion = "(.*?)"', (ICI / "lien/Cargo.lock").read_text()):
    if n == "nexus-lien": continue
    g = glob.glob(os.path.expanduser(f"~/.cargo/registry/src/*/{n}-{v}"))
    if not g: manque.append(n); continue
    m = re.search(r'^license = "(.*?)"', Path(g[0], "Cargo.toml").read_text(), re.M); fs = [f for f in sorted(Path(g[0]).iterdir()) if f.is_file() and re.match(r"(?i)(licen[cs]e|copying|notice|copyright|unlicense)", f.name)]
    textes.setdefault("\n\n".join(re.sub(r"[ \t]+\n", "\n", f.read_text(errors="replace")).strip() for f in fs), []).append(f"{n} {v} ({m[1] if m else '?'})")
s = "nexus-lien (MIT) contient ces bibliothèques libres. Chacune garde sa licence.\n"
for t, l in textes.items(): s += "\n" + "=" * 100 + "\n" + ", ".join(l) + "\n" + "-" * 100 + "\n" + (t or "Pas de fichier de licence dans le paquet : la licence est celle entre parenthèses, texte sur https://spdx.org/licenses/") + "\n"
(ICI / "mod/src/main/resources/LICENCES-nexus-lien.txt").write_text(s); print(sum(map(len, textes.values())), "bibliothèques,", len(s) // 1024, "Ko", "· manque " + ", ".join(manque) if manque else "")
