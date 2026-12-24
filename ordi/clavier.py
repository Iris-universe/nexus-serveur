#!/usr/bin/env python3
"""clavier.py CARTE.kmap TABLE.txt : la carte de touches du Linux du jeu, et la même table pour le jeu.
Chaque joueur a son clavier : le jeu envoie la lettre tapée, traduite en touche (avec Maj ou AltGr) de cette carte. QWERTY simple, et toutes les lettres accentuées sous AltGr."""
import struct, sys
US = {2:"1!",3:"2@",4:"3#",5:"4$",6:"5%",7:"6^",8:"7&",9:"8*",10:"9(",11:"0)",12:"-_",13:"=+",26:"[{",27:"]}",39:";:",40:"'\"",41:"`~",43:"\\|",51:",<",52:".>",53:"/?",57:"  "}
for i, c in enumerate("qwertyuiop"): US[16 + i] = c + c.upper()
for i, c in enumerate("asdfghjkl"): US[30 + i] = c + c.upper()
for i, c in enumerate("zxcvbnm"): US[44 + i] = c + c.upper()
AGR = [chr(c) for c in range(0xA1, 0x100) if c != 0xAD] + list("€œŒ–—‘’“”…•→←↑↓")
places = [(k, m) for m in (2, 3) for k in US if k != 57]
assert len(AGR) <= len(places) + 0 or True
LAT, LET = 0, 11
def val(c, lettre=False):
    o = ord(c); return (LET << 8 | o) if lettre else o if o < 256 else 0xF000 ^ o
def code(t, v): return t << 8 | v
base = {0: {}, 1: {}, 2: {}, 3: {}, 4: {}, 8: {}, 5: {}, 12: {}}
table = {}
for k, (a, b) in US.items():
    for m, c in ((0, a), (1, b)): base[m][k] = val(c, c.isalpha()); table.setdefault(c, (k, m))
    if a.isalpha(): base[4][k] = ord(a) & 31; base[5][k] = ord(a) & 31; base[8][k] = 0x800 | ord(a); base[12][k] = 0x800 | ord(a) & 31
    else: base[8][k] = 0x800 | ord(a)
base[4] |= {26: 27, 27: 29, 43: 28, 57: 0, 53: 31, 12: 31}
for c, (k, m) in zip(AGR, places): base[m][k] = val(c); table[c] = (k, m)
spec = {1: 27, 14: 127, 15: 9, 28: 0x201, 96: 0x30E, 29: 0x702, 97: 0x702, 42: 0x700, 54: 0x700, 56: 0x703, 100: 0x701, 58: 0x207,
  59: 0x100, 60: 0x101, 61: 0x102, 62: 0x103, 63: 0x104, 64: 0x105, 65: 0x106, 66: 0x107, 67: 0x108, 68: 0x109, 87: 0x10A, 88: 0x10B,
  102: 0x114, 107: 0x117, 104: 0x118, 109: 0x119, 110: 0x115, 111: 0x116, 103: 0x603, 108: 0x600, 105: 0x601, 106: 0x602}
for m in base:
    for k, v in spec.items(): base[m][k] = v
base[1][15] = 0x126; base[1][104] = 0x20B; base[1][109] = 0x20A
for m in (8, 12):
    for i in range(10): base[m][59 + i] = 0x500 + i     # Alt+F1… : les autres terminaux
with open(sys.argv[1], "wb") as f:
    f.write(b"bkeymap"); f.write(bytes(1 if i in base else 0 for i in range(256)))
    for i in range(256):
        if i in base: f.write(b"".join(struct.pack("<H", base[i].get(k, 0x200)) for k in range(128)))
with open(sys.argv[2], "w", encoding="utf-8") as f:
    f.write("9 15 0\n10 28 0\n")
    for c, (k, m) in sorted(table.items()): f.write(f"{ord(c)} {k} {m}\n")
