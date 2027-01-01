"""Les textes écrits à la main : un petit Markdown (titres, listes, tableaux, gras, code, liens) et quelques gestes à nous :
  [[bion-micro]] ou [[bion-micro|un micro]]   une pièce, avec son image        {{touche P}}   une touche
  seuls sur leur ligne : {{scene petite-mine}} · {{machine usine}} · {{image nom | légende}} · {{film nom | légende}} · {{famille energie}} · {{note texte}} · {{attention texte}} · {{ver légende}} (un trou de ver à manier)"""
import html, re, unicodedata
def ancre(t): return re.sub(r"[^a-z0-9]+", "-", unicodedata.normalize("NFD", t.lower()).encode("ascii", "ignore").decode()).strip("-")
class Texte:
    def __init__(s, site): s.site = site
    def ligne(s, t):
        codes = []
        def garde(x): codes.append(x); return f"\0{len(codes) - 1}\0"
        t = re.sub(r"`([^`]+)`", lambda m: garde(f"<code>{html.escape(m[1])}</code>"), t); t = html.escape(t, quote=False)
        t = re.sub(r"\{\{touche ([^}]+)\}\}", lambda m: garde(f"<kbd>{m[1]}</kbd>"), t)
        t = re.sub(r"\[\[([\w-]+)(?:\|([^\]]+))?\]\]", lambda m: garde(s.site.puce(m[1], m[2])), t)
        t = re.sub(r"\[([^\]]+)\]\(([^)\s]+)\)", lambda m: garde(f'<a href="{html.escape(s.site.url(m[2]))}"{" rel=noopener" if "://" in m[2] else ""}>{m[1]}</a>'), t)
        t = re.sub(r"\*\*(.+?)\*\*", r"<strong>\1</strong>", t)
        for _ in range(2): t = re.sub(r"\0(\d+)\0", lambda m: codes[int(m[1])], t)
        return t
    def page(s, md):
        out, titres, l, i = [], [], md.strip().split("\n"), 0
        while i < len(l):
            x = l[i].rstrip()
            if not x: i += 1; continue
            if m := re.fullmatch(r"(#{2,3}) (.+)", x): a = ancre(m[2]); titres.append((len(m[1]), a, m[2])); out.append(f'<h{len(m[1])} id="{a}">{s.ligne(m[2])}</h{len(m[1])}>'); i += 1
            elif m := re.fullmatch(r"\{\{(scene|machine|image|film|famille|note|attention|ver)\s+(.+)\}\}", x): out.append(s.site.insere(m[1], m[2], s)); i += 1
            elif x.startswith("|"):
                r = []
                while i < len(l) and l[i].startswith("|"): r.append([c.strip() for c in l[i].strip().strip("|").split("|")]); i += 1
                out.append('<div class="defile"><table><thead><tr>' + "".join(f"<th>{s.ligne(c)}</th>" for c in r[0]) + "</tr></thead><tbody>" + "".join("<tr>" + "".join(f"<td>{s.ligne(c)}</td>" for c in q) + "</tr>" for q in r[2:]) + "</tbody></table></div>")
            elif re.match(r"(- |\d+\. )", x):
                o = "ol" if x[0].isdigit() else "ul"; r = []
                while i < len(l) and re.match(r"(- |\d+\. )", l[i]): r.append("<li>" + s.ligne(re.sub(r"^(- |\d+\. )", "", l[i])) + "</li>"); i += 1
                out.append(f"<{o}>{''.join(r)}</{o}>")
            else:
                r = []
                while i < len(l) and l[i].strip() and not re.match(r"(#|\{\{(scene|machine|image|film|famille|note|attention|ver)|\||- |\d+\. )", l[i]): r.append(l[i].strip()); i += 1
                out.append("<p>" + s.ligne(" ".join(r)) + "</p>")
        return "\n".join(out), titres
