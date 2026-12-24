/* bureau : le bureau des ordinateurs du jeu. Un seul programme, qui dessine droit dans /dev/fb0 : fenêtres, terminal, fichiers, éditeur, navigateur.
 * Les touches arrivent par le terminal (tty, déjà dans la bonne langue), la souris par /dev/input. Le navigateur et le bion passent par la prise /dev/hvc0 (voir bion).
 * Essai hors du jeu : BUREAU_FB=image.raw BUREAU_L=640 BUREAU_H=400 bureau < touches
 * GPL-2.0 : la fonte vient du noyau Linux (lib/fonts/font_8x16.c). */
#define _GNU_SOURCE
#include <ctype.h>
#include <dirent.h>
#include <errno.h>
#include <fcntl.h>
#include <linux/fb.h>
#include <linux/input.h>
#include <linux/kd.h>
#include <linux/vt.h>
#include <poll.h>
#include <pty.h>
#include <signal.h>
#include <stdarg.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/ioctl.h>
#include <sys/mman.h>
#include <sys/stat.h>
#include <sys/wait.h>
#include <termios.h>
#include <time.h>
#include <unistd.h>
#include "fonte.h"

typedef uint16_t pt; typedef struct { int x, y, l, h; } Boite;
#define C(r, g, b) ((pt)(((r) >> 3) << 11 | ((g) >> 2) << 5 | ((b) >> 3)))
#define MIN(a, b) ((a) < (b) ? (a) : (b))
#define MAX(a, b) ((a) > (b) ? (a) : (b))
enum { NUIT = C(20, 20, 32), PANNEAU = C(32, 32, 48), BORD = C(70, 70, 100), TEXTE = C(232, 232, 240), GRIS = C(150, 150, 170), VIOLET = C(150, 110, 240), CYAN = C(90, 210, 230), BLANC = 0xFFFF, CHOIX = C(66, 56, 110), ROUGE = C(230, 90, 90) };
static const pt PALETTE[16] = { C(18, 18, 26), C(222, 80, 90), C(110, 205, 120), C(225, 180, 90), C(100, 130, 235), C(190, 110, 230), C(90, 205, 220), C(205, 205, 215), C(100, 100, 120), C(255, 120, 120), C(150, 240, 150), C(255, 225, 130), C(140, 170, 255), C(225, 155, 255), C(140, 240, 250), 0xFFFF };

/* --- dessiner ------------------------------------------------------------------------------------------------------------- */
static const char *moi = "/root"; static pt *ecran, *fond; static int L, H, pas; static Boite clip, sale; static int cache;
static Boite inter(Boite a, Boite b) { int x = MAX(a.x, b.x), y = MAX(a.y, b.y); return (Boite){ x, y, MIN(a.x + a.l, b.x + b.l) - x, MIN(a.y + a.h, b.y + b.h) - y }; }
static void salir(int x, int y, int l, int h) { Boite b = inter((Boite){ x, y, l, h }, (Boite){ 0, 0, L, H }); if (b.l <= 0 || b.h <= 0) return; if (!sale.l) { sale = b; return; } int x2 = MAX(sale.x + sale.l, b.x + b.l), y2 = MAX(sale.y + sale.h, b.y + b.h); sale.x = MIN(sale.x, b.x); sale.y = MIN(sale.y, b.y); sale.l = x2 - sale.x; sale.h = y2 - sale.y; }
static void plein(int x, int y, int l, int h, pt c) { Boite b = inter((Boite){ x, y, l, h }, clip); if (b.l <= 0) return; for (int j = 0; j < b.h; j++) { pt *p = fond + (b.y + j) * L + b.x; for (int i = 0; i < b.l; i++) p[i] = c; } }
static void cadre(int x, int y, int l, int h, pt c) { plein(x, y, l, 1, c); plein(x, y + h - 1, l, 1, c); plein(x, y, 1, h, c); plein(x + l - 1, y, 1, h, c); }
static void lettre(int x, int y, unsigned char g, pt c, int gras) {
    if (x >= clip.x + clip.l || x + 8 <= clip.x || y >= clip.y + clip.h || y + 16 <= clip.y || g == ' ') return; const unsigned char *f = fonte + g * 16;
    for (int j = 0; j < 16; j++) { int v = f[j], w = y + j; if (!v || w < clip.y || w >= clip.y + clip.h) continue; if (gras) v |= v >> 1; pt *p = fond + w * L; for (int i = 0; i < 8; i++) if (v & 128 >> i && x + i >= clip.x && x + i < clip.x + clip.l) p[x + i] = c; }
}
/* La fonte a l'ordre des vieux PC (CP437) : les lettres accentuées et les cadres d'Unicode y sont, ailleurs. */
static const uint16_t CP[128] = { 0xC7,0xFC,0xE9,0xE2,0xE4,0xE0,0xE5,0xE7,0xEA,0xEB,0xE8,0xEF,0xEE,0xEC,0xC4,0xC5,0xC9,0xE6,0xC6,0xF4,0xF6,0xF2,0xFB,0xF9,0xFF,0xD6,0xDC,0xA2,0xA3,0xA5,0x20A7,0x192,0xE1,0xED,0xF3,0xFA,0xF1,0xD1,0xAA,0xBA,0xBF,0x2310,0xAC,0xBD,0xBC,0xA1,0xAB,0xBB,0x2591,0x2592,0x2593,0x2502,0x2524,0x2561,0x2562,0x2556,0x2555,0x2563,0x2551,0x2557,0x255D,0x255C,0x255B,0x2510,0x2514,0x2534,0x252C,0x251C,0x2500,0x253C,0x255E,0x255F,0x255A,0x2554,0x2569,0x2566,0x2560,0x2550,0x256C,0x2567,0x2568,0x2564,0x2565,0x2559,0x2558,0x2552,0x2553,0x256B,0x256A,0x2518,0x250C,0x2588,0x2584,0x258C,0x2590,0x2580,0x3B1,0xDF,0x393,0x3C0,0x3A3,0x3C3,0xB5,0x3C4,0x3A6,0x398,0x3A9,0x3B4,0x221E,0x3C6,0x3B5,0x2229,0x2261,0xB1,0x2265,0x2264,0x2320,0x2321,0xF7,0x2248,0xB0,0x2219,0xB7,0x221A,0x207F,0xB2,0x25A0,0xA0 };
static unsigned char glyphe(uint32_t u) { if (u < 127) return u < 32 ? ' ' : u; for (int i = 0; i < 128; i++) if (CP[i] == u) return 128 + i; switch (u) { case 0x2019: case 0x2018: return '\''; case 0x201C: case 0x201D: return '"'; case 0x2013: case 0x2014: return 196; case 0x2022: return 7; case 0x2026: return 250; case 0x2190: return 27; case 0x2191: return 24; case 0x2192: return 26; case 0x2193: return 25; case 0xC0: case 0xC1: case 0xC2: return 'A'; case 0xC8: case 0xCA: case 0xCB: return 'E'; case 0xD4: return 'O'; case 0xD9: case 0xDB: return 'U'; case 0xCE: case 0xCF: return 'I'; } return 254; }
/* Une lettre UTF-8 ; un octet faux compte pour une lettre. */
static uint32_t lire8(const char **s, const char *fin) { const unsigned char *p = (const unsigned char *)*s; int n = *p < 0xC2 ? 0 : *p < 0xE0 ? 1 : *p < 0xF0 ? 2 : *p < 0xF5 ? 3 : 0; if (!n) { (*s)++; return *p < 128 ? *p : 0xFFFD; } if ((const char *)p + n >= fin + 0 && (const char *)p + n > fin - 1) { (*s)++; return 0xFFFD; } uint32_t u = *p & (0x3F >> n); for (int i = 1; i <= n; i++) { if ((p[i] & 0xC0) != 0x80) { (*s)++; return 0xFFFD; } u = u << 6 | (p[i] & 0x3F); } *s += n + 1; return u; }
static int ecrire(int x, int y, const char *s, pt c, int gras, int max) { const char *f = s + strlen(s); int n = 0; while (s < f && n < max) { lettre(x, y, glyphe(lire8(&s, f)), c, gras); x += 8; n++; } return n * 8; }
static int large(const char *s) { const char *f = s + strlen(s); int n = 0; while (s < f) { lire8(&s, f); n++; } return n * 8; }

/* --- les fenêtres ---------------------------------------------------------------------------------------------------------- */
enum { TERMINAL, FICHIERS, EDITEUR, WEB, AVIS }; enum { TITRE = 20, BARRE = 24, OUTILS = 24, NF = 12 };
typedef struct { unsigned char g, a; } Case;
typedef struct Fen { int sorte; Boite b, avant; int grande; char titre[80];
    int pty, pid, cl, rg, cx, cy, sx, sy, haut, bas, attr, inv, etat, np, p[8], prive, montre; uint32_t u; int un; Case *cases;   /* terminal */
    char chemin[512]; struct Fic { char nom[128]; int dossier, taille; } *l; int n, sel, defile; char saisie[256]; int quoi; long clic;   /* fichiers, navigateur */
    char *t; int nt, ct, cur, col0, change; } Fen;
static Fen *fens[NF]; static int nf; static int sx, sy, bouton; static Fen *tenue; static int tx, ty; static volatile int cachee, arret; static long mil(void) { struct timespec t; clock_gettime(CLOCK_MONOTONIC, &t); return t.tv_sec * 1000L + t.tv_nsec / 1000000; }
static Fen *devant(void) { return nf ? fens[nf - 1] : 0; }
static void salirf(Fen *f) { if (f) salir(f->b.x - 1, f->b.y - 1, f->b.l + 6, f->b.h + 6); }
static void monter(Fen *f) { salirf(devant()); for (int i = 0; i < nf; i++) if (fens[i] == f) { memmove(fens + i, fens + i + 1, (nf - i - 1) * sizeof *fens); fens[nf - 1] = f; } salirf(f); salir(0, H - BARRE, L, BARRE); }
static Fen *neuve(int sorte, const char *titre, int l, int h) {
    if (nf == NF) return 0; Fen *f = calloc(1, sizeof *f); if (!f) return 0; f->sorte = sorte; f->pty = -1; f->sel = -1; snprintf(f->titre, sizeof f->titre, "%s", titre); l = MIN(l, L - 8); h = MIN(h, H - BARRE - 8);
    int k = nf % 5; f->b = (Boite){ MIN(100 + k * 22, L - l - 4), MIN(6 + k * 18, H - BARRE - h - 4), l, h }; if (f->b.x < 0) f->b.x = 0; salirf(devant()); fens[nf++] = f; salirf(f); salir(0, H - BARRE, L, BARRE); return f;
}
static void fermer(Fen *f) { salirf(f); for (int i = 0; i < nf; i++) if (fens[i] == f) { memmove(fens + i, fens + i + 1, (nf - i - 1) * sizeof *fens); nf--; } if (f->pty >= 0) { close(f->pty); kill(f->pid, SIGHUP); } if (tenue == f) tenue = 0; free(f->cases); free(f->l); free(f->t); free(f); salirf(devant()); salir(0, H - BARRE, L, BARRE); }
static void avis(const char *titre, const char *t) { int l = 26, n = 1, c = 0; for (const char *p = t; *p; p++) if (*p == '\n') n++, c = 0; else if ((*p & 0xC0) != 0x80 && ++c > l) l = c; Fen *f = neuve(AVIS, titre, l * 8 + 32, n * 16 + TITRE + 28); if (f) f->t = strdup(t); }

/* --- le terminal ------------------------------------------------------------------------------------------------------------- */
static void effacer(Fen *f, int de, int a) { for (int i = MAX(de, 0); i < MIN(a, f->cl * f->rg); i++) f->cases[i] = (Case){ ' ', f->attr & 0xF0 }; }
static void defiler(Fen *f, int haut, int n) { int b = f->bas; n = MIN(n, b - haut); if (n > 0) { memmove(f->cases + haut * f->cl, f->cases + (haut + n) * f->cl, (b - haut - n) * f->cl * sizeof(Case)); effacer(f, (b - n) * f->cl, b * f->cl); } else if ((n = MIN(-n, b - haut)) > 0) { memmove(f->cases + (haut + n) * f->cl, f->cases + haut * f->cl, (b - haut - n) * f->cl * sizeof(Case)); effacer(f, haut * f->cl, (haut + n) * f->cl); } }
static void ligne(Fen *f) { if (f->cy == f->bas - 1) defiler(f, f->haut, 1); else if (f->cy < f->rg - 1) f->cy++; }
static void mesurer(Fen *f) {
    int cl = (f->b.l - 8) / 8, rg = (f->b.h - TITRE - 6) / 16; if (cl == f->cl && rg == f->rg) return; Case *n = malloc(cl * rg * sizeof(Case)); for (int i = 0; i < cl * rg; i++) n[i] = (Case){ ' ', 7 }; int d = MAX(0, f->cy - rg + 1);
    if (f->cases) for (int y = 0; y < MIN(rg, f->rg - d); y++) memcpy(n + y * cl, f->cases + (y + d) * f->cl, MIN(cl, f->cl) * sizeof(Case)); free(f->cases); f->cases = n; f->cl = cl; f->rg = rg; f->cy -= d; f->cx = MIN(f->cx, cl - 1); f->haut = 0; f->bas = rg; struct winsize w = { rg, cl, 0, 0 }; ioctl(f->pty, TIOCSWINSZ, &w);
}
static void couleur(Fen *f) {
    for (int i = 0; i < MAX(f->np, 1); i++) { int v = i < f->np ? f->p[i] : 0, fg = f->attr & 15, bg = f->attr >> 4;
        if (v == 0) fg = 7, bg = 0, f->inv = 0; else if (v == 1) fg |= 8; else if (v == 22) fg &= 7; else if (v == 7) f->inv = 1; else if (v == 27) f->inv = 0; else if (v >= 30 && v < 38) fg = (fg & 8) | (v - 30); else if (v == 39) fg = 7; else if (v >= 40 && v < 48) bg = v - 40; else if (v == 49) bg = 0; else if (v >= 90 && v < 98) fg = v - 82; else if (v >= 100 && v < 108) bg = v - 92; else if ((v == 38 || v == 48) && i + 2 < f->np && f->p[i + 1] == 5) { int c = f->p[i + 2]; if (c > 15) c = c > 243 ? 7 : c > 231 ? 8 : ((c - 16) / 36 > 2) | ((c - 16) / 6 % 6 > 2) << 1 | ((c - 16) % 6 > 2) << 2 | 8; if (v == 38) fg = c; else bg = c; i += 2; }
        f->attr = fg | bg << 4; }
}
static void suite(Fen *f, unsigned char c) {
    int a = f->np && f->p[0] > 0 ? f->p[0] : 1, z = f->np ? f->p[0] : 0, ici = f->cy * f->cl + f->cx, deb = f->cy * f->cl, tot = f->cl * f->rg; Case *q = f->cases;
    switch (c) {
        case 'A': f->cy = MAX(f->cy - a, f->cy >= f->haut ? f->haut : 0); break; case 'B': case 'e': f->cy = MIN(f->cy + a, f->rg - 1); break; case 'C': case 'a': f->cx = MIN(f->cx + a, f->cl - 1); break; case 'D': f->cx = MAX(MIN(f->cx, f->cl - 1) - a, 0); break;
        case 'E': f->cx = 0; f->cy = MIN(f->cy + a, f->rg - 1); break; case 'F': f->cx = 0; f->cy = MAX(f->cy - a, 0); break; case 'G': case '`': f->cx = MIN(a, f->cl) - 1; break; case 'd': f->cy = MIN(a, f->rg) - 1; break;
        case 'H': case 'f': f->cy = MIN(a, f->rg) - 1; f->cx = MIN(f->np > 1 && f->p[1] > 0 ? f->p[1] : 1, f->cl) - 1; break;
        case 'J': if (z == 0) effacer(f, ici, tot); else if (z == 1) effacer(f, 0, ici + 1); else effacer(f, 0, tot); break; case 'K': if (z == 0) effacer(f, ici, deb + f->cl); else if (z == 1) effacer(f, deb, ici + 1); else effacer(f, deb, deb + f->cl); break;
        case 'L': if (f->cy >= f->haut && f->cy < f->bas) defiler(f, f->cy, -a); break; case 'M': if (f->cy >= f->haut && f->cy < f->bas) defiler(f, f->cy, a); break; case 'S': defiler(f, f->haut, a); break; case 'T': defiler(f, f->haut, -a); break;
        case 'P': if (f->cx < f->cl) { a = MIN(a, f->cl - f->cx); memmove(q + ici, q + ici + a, (f->cl - f->cx - a) * sizeof *q); effacer(f, deb + f->cl - a, deb + f->cl); } break; case '@': if (f->cx < f->cl) { a = MIN(a, f->cl - f->cx); memmove(q + ici + a, q + ici, (f->cl - f->cx - a) * sizeof *q); effacer(f, ici, ici + a); } break; case 'X': effacer(f, ici, MIN(ici + a, deb + f->cl)); break;
        case 'm': couleur(f); break; case 'r': { int h = a - 1, b = f->np > 1 && f->p[1] > 0 ? MIN(f->p[1], f->rg) : f->rg; if (h < b - 1) { f->haut = h; f->bas = b; f->cx = f->cy = 0; } break; }
        case 's': f->sx = f->cx; f->sy = f->cy; break; case 'u': f->cx = MIN(f->sx, f->cl - 1); f->cy = MIN(f->sy, f->rg - 1); break; case 'n': if (z == 6) dprintf(f->pty, "\033[%d;%dR", f->cy + 1, MIN(f->cx, f->cl - 1) + 1); break;
        case 'h': case 'l': if (f->prive && z == 25) f->montre = c == 'l'; break;   /* montre : curseur caché */
    }
}
static void recevoir(Fen *f, const unsigned char *s, int n) {
    int y0 = f->cy, y1 = f->cy; Case *av = 0; (void)av;
    for (int i = 0; i < n; i++) { unsigned char c = s[i];
        if (f->etat == 1) { f->etat = 0; switch (c) { case '[': f->etat = 2; f->np = 0; f->prive = 0; memset(f->p, 0, sizeof f->p); break; case ']': f->etat = 3; break; case '(': case ')': case '%': case '#': f->etat = 4; break; case '7': f->sx = f->cx; f->sy = f->cy; break; case '8': f->cx = MIN(f->sx, f->cl - 1); f->cy = MIN(f->sy, f->rg - 1); break; case 'M': if (f->cy == f->haut) defiler(f, f->haut, -1); else if (f->cy) f->cy--; break; case 'D': ligne(f); break; case 'E': f->cx = 0; ligne(f); break; case 'c': f->attr = 7; f->inv = f->cx = f->cy = f->haut = f->montre = 0; f->bas = f->rg; effacer(f, 0, f->cl * f->rg); break; } }
        else if (f->etat == 2) { if (isdigit(c)) { if (!f->np) f->np = 1; int *p = &f->p[f->np - 1]; *p = MIN(*p * 10 + c - '0', 9999); } else if (c == ';') { if (!f->np) f->np = 1; if (f->np < 8) f->np++; } else if (c == '?' || c == '>' || c == '[') f->prive = 1; else if (c >= 0x40) { f->etat = 0; suite(f, c); } }
        else if (f->etat == 3) { if (c == 7) f->etat = 0; else if (c == 27) f->etat = 4; } else if (f->etat == 4) f->etat = 0;
        else if (c == 27) f->etat = 1; else if (c == '\n' || c == 11 || c == 12) ligne(f); else if (c == '\r') f->cx = 0; else if (c == '\b') f->cx = MAX(0, MIN(f->cx, f->cl - 1) - 1); else if (c == '\t') f->cx = MIN((f->cx / 8 + 1) * 8, f->cl - 1);
        else if (c >= 32) { uint32_t u = c; if (c >= 0x80) { if (c >= 0xC0) { f->un = c < 0xE0 ? 1 : c < 0xF0 ? 2 : 3; f->u = c & (0x3F >> f->un); continue; } if (!f->un) continue; f->u = f->u << 6 | (c & 63); if (--f->un) continue; u = f->u; } if (f->cx >= f->cl) { f->cx = 0; ligne(f); } int a = f->inv ? (f->attr & 7) << 4 | f->attr >> 4 : f->attr; f->cases[f->cy * f->cl + f->cx++] = (Case){ glyphe(u), a }; }
        y0 = MIN(y0, f->cy); y1 = MAX(y1, f->cy); }
    (void)y0; (void)y1; salir(f->b.x, f->b.y, f->b.l, f->b.h);
}
static void peindret(Fen *f) {
    int x = f->b.x + 4, y = f->b.y + TITRE + 2; plein(f->b.x + 1, f->b.y + TITRE, f->b.l - 2, f->b.h - TITRE - 1, PALETTE[0]);
    for (int j = 0; j < f->rg; j++) { if (y + j * 16 >= clip.y + clip.h || y + j * 16 + 16 <= clip.y) continue; Case *q = f->cases + j * f->cl; for (int i = 0; i < f->cl; i++) { if (q[i].a >> 4) plein(x + i * 8, y + j * 16, 8, 16, PALETTE[q[i].a >> 4]); lettre(x + i * 8, y + j * 16, q[i].g, PALETTE[q[i].a & 15], 0); } }
    if (!f->montre) { int i = MIN(f->cx, f->cl - 1); if (f == devant()) { plein(x + i * 8, y + f->cy * 16, 8, 16, CYAN); Case k = f->cases[f->cy * f->cl + i]; lettre(x + i * 8, y + f->cy * 16, k.g, PALETTE[0], 0); } else cadre(x + i * 8, y + f->cy * 16, 8, 16, GRIS); }
}
/* arg0 null : un shell. Sinon ce programme, et la fenêtre reste ouverte après lui. */
static Fen *terminal(const char *titre, const char *dossier, const char *prog, const char *fic) {
    Fen *f = neuve(TERMINAL, titre, MIN(80 * 8 + 8, L - 110), MIN(24 * 16 + TITRE + 6, H - BARRE - 16)); if (!f) return 0; f->attr = 7; f->pid = forkpty(&f->pty, 0, 0, 0);
    if (!f->pid) { signal(SIGCHLD, SIG_DFL); if (dossier && chdir(dossier)) {} setenv("SHLVL", "1", 1); setenv("BUREAU", "1", 1); if (!prog) execl("/bin/sh", "-sh", (char *)0); else execl("/bin/sh", "sh", "-c", "$0 \"$1\"; echo; echo \"Fini. Entrée pour fermer.\"; read x", prog, fic, (char *)0); _exit(1); }
    fcntl(f->pty, F_SETFL, O_NONBLOCK); fcntl(f->pty, F_SETFD, FD_CLOEXEC); mesurer(f); return f;
}

/* --- l'éditeur ----------------------------------------------------------------------------------------------------------------- */
static int texte(const char *p) { int f = open(p, O_RDONLY); char b[512]; int n = f < 0 ? 0 : read(f, b, sizeof b); if (f >= 0) close(f); return n < 0 || !memchr(b, 0, n); }
static void titrer(Fen *f) { char *b = strrchr(f->chemin, '/'); snprintf(f->titre, sizeof f->titre, "%.60s%s", b ? b + 1 : f->chemin, f->change ? " *" : ""); }
static Fen *editer(const char *chemin) {
    for (int i = 0; i < nf; i++) if (fens[i]->sorte == EDITEUR && !strcmp(fens[i]->chemin, chemin)) { monter(fens[i]); return fens[i]; } struct stat s; int d = open(chemin, O_RDONLY); if (d >= 0 && !fstat(d, &s) && s.st_size > 1 << 20) { close(d); avis("Éditeur", "Ce fichier est trop gros."); return 0; }
    Fen *f = neuve(EDITEUR, "", MIN(560, L - 110), MIN(400, H - BARRE - 16)); if (!f) { if (d >= 0) close(d); return 0; } snprintf(f->chemin, sizeof f->chemin, "%s", chemin); f->ct = 4096; if (d >= 0) f->ct += s.st_size; f->t = malloc(f->ct); if (d >= 0) { int n; while (f->nt < f->ct - 1 && (n = read(d, f->t + f->nt, f->ct - 1 - f->nt)) > 0) f->nt += n; close(d); } titrer(f); return f;
}
static int debut(Fen *f, int p) { while (p > 0 && f->t[p - 1] != '\n') p--; return p; } static int fin(Fen *f, int p) { while (p < f->nt && f->t[p] != '\n') p++; return p; }
static int colonne(Fen *f, int p) { int n = 0; for (int i = debut(f, p); i < p; i++) if ((f->t[i] & 0xC0) != 0x80) n += f->t[i] == '\t' ? 4 : 1; return n; }
static int acolonne(Fen *f, int d, int c) { int n = 0; while (d < f->nt && f->t[d] != '\n' && n < c) { n += f->t[d] == '\t' ? 4 : 1; d++; while (d < f->nt && (f->t[d] & 0xC0) == 0x80) d++; } return d; }
static int rang(Fen *f, int p) { int n = 0; for (int i = 0; i < p; i++) n += f->t[i] == '\n'; return n; }
static void inserer(Fen *f, const char *s, int n) { if (f->nt + n + 1 > 1 << 20) return; if (f->nt + n + 1 > f->ct) { char *t = realloc(f->t, f->ct * 2 + n); if (!t) return; f->t = t; f->ct = f->ct * 2 + n; } memmove(f->t + f->cur + n, f->t + f->cur, f->nt - f->cur); memcpy(f->t + f->cur, s, n); f->nt += n; f->cur += n; f->change = 1; }
static void oter(Fen *f, int a, int b) { memmove(f->t + a, f->t + b, f->nt - b); f->nt -= b - a; f->cur = a; f->change = 1; }
static int enregistrer(Fen *f) { char p[600]; snprintf(p, sizeof p, "%s~", f->chemin); int d = open(p, O_WRONLY | O_CREAT | O_TRUNC, 0644), n = 0; struct stat s; if (d >= 0) { if (!stat(f->chemin, &s)) fchmod(d, s.st_mode & 0777); for (int k; n < f->nt && (k = write(d, f->t + n, f->nt - n)) > 0; ) n += k; fsync(d); close(d); } if (d < 0 || n < f->nt || rename(p, f->chemin)) { unlink(p); avis("Éditeur", "Pas enregistré : le disque est plein\nou protégé."); return 0; } f->change = 0; titrer(f); salirf(f); for (int i = 0; i < nf; i++) if (fens[i]->sorte == FICHIERS) fens[i]->quoi |= 256; return 1; }
static int finit(const char *s, const char *q) { int n = strlen(s), k = strlen(q); return n >= k && !strcmp(s + n - k, q); }
static const char *lanceur(const char *p) { return finit(p, ".lua") ? "lua" : finit(p, ".py") ? "python" : finit(p, ".sh") ? "sh" : finit(p, ".bion") ? "bion ecrire" : 0; }
static void lancer(const char *chemin, const char *prog) { char d[512]; snprintf(d, sizeof d, "%s", chemin); char *b = strrchr(d, '/'); if (b) *b = 0; terminal(prog, *d ? d : "/", prog, chemin); }
static int rangs(Fen *f) { return (f->b.h - TITRE - OUTILS - 4) / 16; }
static void suivre(Fen *f) { int r = rang(f, f->cur), n = rangs(f), c = colonne(f, f->cur), m = (f->b.l - 48) / 8; if (r < f->defile) f->defile = r; if (r >= f->defile + n) f->defile = r - n + 1; if (c < f->col0) f->col0 = c; if (c >= f->col0 + m) f->col0 = c - m + 1; salirf(f); }
static void peindree(Fen *f) {
    int y = f->b.y + TITRE + OUTILS + 2, x = f->b.x + 40, m = (f->b.l - 48) / 8, n = rangs(f), p = 0; for (int i = 0; i < f->defile && p < f->nt; i++) p = fin(f, p) + 1;
    for (int j = 0; j < n && p <= f->nt; j++, y += 16) { char num[16]; snprintf(num, sizeof num, "%3d", f->defile + j + 1); ecrire(f->b.x + 6, y, num, BORD, 0, 4); int e = fin(f, p), c = -f->col0; const char *s = f->t + p, *z = f->t + e; if (f->cur >= p && f->cur <= e && f == devant()) plein(x + (colonne(f, f->cur) - f->col0) * 8, y, 2, 16, CYAN);
        int com = 0; while (s < z && c < m) { if ((*s == '#' || (*s == '-' && s + 1 < z && s[1] == '-'))) com = 1; if (*s == '\t') { c += 4; s++; continue; } unsigned char g = glyphe(lire8(&s, z)); if (c >= 0) lettre(x + c * 8, y, g, com ? GRIS : g >= '0' && g <= '9' ? CYAN : TEXTE, 0); c++; } p = e + 1; }
}

/* --- les fichiers -------------------------------------------------------------------------------------------------------------------- */
static int ordre(const void *a, const void *b) { const struct Fic *x = a, *y = b; return x->dossier != y->dossier ? y->dossier - x->dossier : strcasecmp(x->nom, y->nom); }
static void relire(Fen *f) {
    free(f->l); f->l = 0; f->n = 0; f->quoi &= 255; DIR *d = opendir(f->chemin); int c = 0; if (d) { for (struct dirent *e; (e = readdir(d)) && f->n < 2000; ) { if (e->d_name[0] == '.' || finit(e->d_name, "~") || strlen(e->d_name) > 127) continue; if (f->n == c) { struct Fic *l = realloc(f->l, (c = c * 2 + 32) * sizeof *l); if (!l) break; f->l = l; } struct Fic *q = &f->l[f->n++]; snprintf(q->nom, sizeof q->nom, "%s", e->d_name); char p[700]; snprintf(p, sizeof p, "%s/%s", f->chemin, e->d_name); struct stat s = { 0 }; stat(p, &s); q->dossier = S_ISDIR(s.st_mode); q->taille = s.st_size; } closedir(d); if (f->n) qsort(f->l, f->n, sizeof *f->l, ordre); }
    if (f->sel >= f->n) f->sel = -1; snprintf(f->titre, sizeof f->titre, "Fichiers  %.60s", f->chemin); salirf(f);
}
static Fen *fichiers(const char *p) { Fen *f = neuve(FICHIERS, "", MIN(480, L - 110), 280); if (f) { snprintf(f->chemin, sizeof f->chemin, "%s", p); relire(f); } return f; }
static void joindre(Fen *f, const char *nom, char *p, int n) { snprintf(p, n, "%s/%s", strcmp(f->chemin, "/") ? f->chemin : "", nom); }
static void ouvrir(Fen *f) {
    if (f->sel < 0) return; struct Fic *q = &f->l[f->sel]; char p[700]; joindre(f, q->nom, p, sizeof p); if (q->dossier) { snprintf(f->chemin, sizeof f->chemin, "%s", p); f->sel = -1; f->defile = 0; relire(f); return; }
    if (texte(p)) editer(p); else if (!access(p, X_OK)) lancer(p, p); else avis("Fichiers", "Ce n'est pas du texte.");
}
static void peindref(Fen *f) {
    int y = f->b.y + TITRE + OUTILS + 2, n = rangs(f); for (int i = f->defile; i < f->n && i < f->defile + n; i++, y += 16) { struct Fic *q = &f->l[i]; if (i == f->sel) plein(f->b.x + 2, y, f->b.l - 4, 16, CHOIX);
        if (q->dossier) { plein(f->b.x + 9, y + 3, 6, 3, C(225, 180, 90)); plein(f->b.x + 9, y + 5, 13, 8, C(225, 180, 90)); } else { plein(f->b.x + 11, y + 2, 9, 12, C(205, 205, 215)); plein(f->b.x + 13, y + 5, 5, 1, GRIS); plein(f->b.x + 13, y + 8, 5, 1, GRIS); } ecrire(f->b.x + 28, y, q->nom, TEXTE, 0, (f->b.l - 120) / 8);
        if (!q->dossier) { char t[24]; if (q->taille < 10000) snprintf(t, sizeof t, "%d o", q->taille); else snprintf(t, sizeof t, "%d Ko", q->taille >> 10); ecrire(f->b.x + f->b.l - 10 - large(t), y, t, GRIS, 0, 12); } }
    if (!f->n) ecrire(f->b.x + 28, y, "vide", GRIS, 0, 10);
}

/* --- boutons des fenêtres -------------------------------------------------------------------------------------------------------------- */
static const char *boutons(Fen *f, int i) {
    if (f->sorte == FICHIERS) { if (f->quoi & 255) return 0; static const char *b[] = { "\u2191", "Ouvrir", "Fichier +", "Dossier +", "Renommer", "Jeter" }; return i < (f->sel < 0 ? 4 : 6) ? b[i] : 0; }
    if (f->sorte == EDITEUR) { const char *l = lanceur(f->chemin); return i == 0 ? "Enregistrer" : i == 1 && l ? finit(f->chemin, ".bion") ? "Envoyer au bion" : "Lancer" : 0; } return 0;
}
static int bouton_en(Fen *f, int x, int y) { if (y < TITRE || y >= TITRE + OUTILS) return -1; int k = 6; const char *t; for (int i = 0; (t = boutons(f, i)); i++) { int l = large(t) + 12; if (x >= k && x < k + l) return i; k += l + 4; } return -1; }
static void bion(void) { char ch[200]; snprintf(ch, sizeof ch, "%s/bions", moi); mkdir(ch, 0755); FILE *p = popen("bion lire 2>&1", "r"); char t[8192]; int n = p ? fread(t, 1, sizeof t - 1, p) : 0; t[n] = 0; int c = p ? pclose(p) : 1; if (c || !n) { avis("Bion", n ? t : "Aucun bion branché.\nRelie-le à la tour par un câble USB-C."); return; } char nom[64] = "bion"; sscanf(t, "# %40[^\n]", nom); for (char *q = nom; *q; q++) if (*q == '/' || *q == ' ' || *q == ':') *q = '-'; snprintf(ch, sizeof ch, "%s/bions/%s.bion", moi, nom); int d = open(ch, O_WRONLY | O_CREAT | O_TRUNC, 0644); if (d >= 0) { if (write(d, t, n) < 0) {} close(d); } for (int i = 0; i < nf; i++) if (fens[i]->sorte == EDITEUR && !strcmp(fens[i]->chemin, ch)) { fermer(fens[i]); break; } editer(ch); }
static void naviguer(Fen *f) {
    char u[400], t[300]; if (!*f->saisie) return; snprintf(u, sizeof u, "%s%.250s", strstr(f->saisie, "://") ? "" : strchr(f->saisie, '.') && !strchr(f->saisie, ' ') ? "https://" : "https://duckduckgo.com/?q=", f->saisie); for (char *q = u; *q; q++) if (*q == ' ') *q = '+';
    setenv("ADRESSE", u, 1); FILE *p = popen("bion web \"$ADRESSE\" 2>&1", "r"); int n = p ? fread(t, 1, sizeof t - 1, p) : 0; t[n] = 0; if (p) pclose(p); char *d = strstr(t, ", "); if (!d) d = strstr(t, " : "); if (d && n > 44) { memmove(d + 1, d + (d[1] == ':' ? 3 : 2), strlen(d + (d[1] == ':' ? 3 : 2)) + 1); *d = '\n'; } while (n > 0 && t[strlen(t) - 1] == '\n') t[strlen(t) - 1] = 0; if (*t) avis("Navigateur", t);
}
static void valider(Fen *f) {
    char p[800]; if (f->sorte == WEB) { naviguer(f); return; } int q = f->quoi & 255; f->quoi = 0; salirf(f); if (!*f->saisie || strchr(f->saisie, '/')) return; joindre(f, f->saisie, p, sizeof p);
    if (q == 2) { if (!access(p, F_OK)) return; int d = open(p, O_WRONLY | O_CREAT | O_EXCL, 0644); if (d < 0) { avis("Fichiers", "Impossible ici."); return; } close(d); relire(f); editer(p); return; } if (q == 3 && mkdir(p, 0755)) avis("Fichiers", "Impossible ici."); if (q == 4 && f->sel >= 0) { char o[800]; joindre(f, f->l[f->sel].nom, o, sizeof o); if (!access(p, F_OK) || rename(o, p)) avis("Fichiers", "Ce nom est déjà pris."); } relire(f);
}
static void presser(Fen *f, int i) {
    if (f->sorte == EDITEUR) { if (enregistrer(f) && i == 1) lancer(f->chemin, lanceur(f->chemin)); return; }
    switch (i) { case 0: { char *b = strrchr(f->chemin, '/'); if (b) b[b == f->chemin] = 0; f->sel = -1; f->defile = 0; relire(f); break; } case 1: ouvrir(f); break; case 2: case 3: f->quoi = i; *f->saisie = 0; salirf(f); break; case 4: f->quoi = 4; snprintf(f->saisie, sizeof f->saisie, "%s", f->l[f->sel].nom); salirf(f); break;
        case 5: { char o[800], v[1000]; joindre(f, f->l[f->sel].nom, o, sizeof o); char co[300]; int nc = snprintf(co, sizeof co, "%s/Corbeille", moi); mkdir(co, 0755); if (!strncmp(o, co, nc) && o[nc] == '/') { pid_t p = fork(); if (!p) { execlp("rm", "rm", "-rf", "--", o, (char *)0); _exit(1); } waitpid(p, 0, 0); } else { snprintf(v, sizeof v, "%s/%s", co, f->l[f->sel].nom); if (!access(v, F_OK)) snprintf(v, sizeof v, "%s/%ld-%s", co, (long)time(0), f->l[f->sel].nom); if (rename(o, v)) avis("Fichiers", "Impossible à jeter : il est sur un autre\ndisque, ou le système s'en sert."); } f->sel = -1; relire(f); break; } }
}

/* --- tout peindre ------------------------------------------------------------------------------------------------------------------------- */
static const char *APPLIS[] = { "Terminal", "Fichiers", "Éditeur", "Navigateur", "Bion" }; enum { NA = 5, IC = 66 };
static void icone(int i, int x, int y) {
    plein(x, y, 34, 34, PANNEAU); cadre(x, y, 34, 34, i == 4 ? VIOLET : BORD);
    switch (i) { case 0: ecrire(x + 6, y + 9, ">_", PALETTE[10], 1, 2); break; case 1: plein(x + 7, y + 9, 9, 4, C(225, 180, 90)); plein(x + 7, y + 12, 20, 14, C(225, 180, 90)); break; case 2: plein(x + 9, y + 6, 16, 22, C(215, 215, 225)); for (int k = 0; k < 4; k++) plein(x + 12, y + 10 + k * 4, k == 3 ? 6 : 10, 1, GRIS); break;
        case 3: cadre(x + 7, y + 7, 20, 20, CYAN); plein(x + 16, y + 7, 2, 20, CYAN); plein(x + 7, y + 16, 20, 2, CYAN); cadre(x + 11, y + 7, 12, 20, CYAN); break; case 4: plein(x + 9, y + 9, 16, 16, VIOLET); plein(x + 14, y + 14, 6, 6, BLANC); for (int k = 0; k < 3; k++) { plein(x + 11 + k * 5, y + 5, 2, 4, GRIS); plein(x + 11 + k * 5, y + 25, 2, 4, GRIS); } break; }
}
static void peindre(void) {
    if (!sale.l || cachee) { return; } clip = sale; sale.l = 0;
    for (int y = clip.y; y < clip.y + clip.h; y++) { pt c = C(24 + y * 26 / H, 20 + y * 14 / H, 48 + y * 44 / H); pt *p = fond + y * L; for (int x = clip.x; x < clip.x + clip.l; x++) p[x] = c; }
    for (int i = 0; i < NA; i++) { icone(i, 28, 10 + i * IC); ecrire(45 - large(APPLIS[i]) / 2, 46 + i * IC, APPLIS[i], TEXTE, 0, 12); }
    for (int i = 0; i < nf; i++) { Fen *f = fens[i]; Boite b = f->b; int actif = i == nf - 1; plein(b.x + 4, b.y + 4, b.l, b.h, C(12, 10, 20)); plein(b.x, b.y, b.l, b.h, NUIT); plein(b.x, b.y, b.l, TITRE, actif ? C(74, 58, 130) : PANNEAU); cadre(b.x, b.y, b.l, b.h, actif ? VIOLET : BORD); ecrire(b.x + 8, b.y + 2, f->titre, actif ? BLANC : GRIS, 0, (b.l - 60) / 8); ecrire(b.x + b.l - 16, b.y + 2, "x", actif ? BLANC : GRIS, 1, 1); if (f->sorte != AVIS) cadre(b.x + b.l - 36, b.y + 6, 10, 8, actif ? BLANC : GRIS);
        if (f->sorte == FICHIERS || f->sorte == EDITEUR) { plein(b.x + 1, b.y + TITRE, b.l - 2, OUTILS, PANNEAU); int k = b.x + 6; const char *t; for (int j = 0; (t = boutons(f, j)); j++) { int l = large(t) + 12; plein(k, b.y + TITRE + 3, l, 18, BORD); ecrire(k + 6, b.y + TITRE + 4, t, BLANC, 0, 20); k += l + 4; } }
        if (f->sorte == FICHIERS && f->quoi & 255) { ecrire(b.x + 8, b.y + TITRE + 4, "Nom :", GRIS, 0, 5); int l = ecrire(b.x + 56, b.y + TITRE + 4, f->saisie, BLANC, 0, 48); plein(b.x + 56 + l, b.y + TITRE + 4, 2, 16, CYAN); }
        switch (f->sorte) { case TERMINAL: peindret(f); break; case FICHIERS: peindref(f); break; case EDITEUR: peindree(f); break;
            case WEB: { plein(b.x + 12, b.y + 34, b.l - 24, 22, C(12, 12, 20)); cadre(b.x + 12, b.y + 34, b.l - 24, 22, CYAN); const char *s = f->saisie; int d = MAX(0, large(s) / 8 - (b.l - 48) / 8); while (d-- > 0) lire8(&s, s + strlen(s)); int l = ecrire(b.x + 18, b.y + 37, s, BLANC, 0, 90); plein(b.x + 18 + l, b.y + 37, 2, 16, CYAN); ecrire(b.x + 12, b.y + 66, "Une adresse ou des mots, puis Entrée.", TEXTE, 0, 60); ecrire(b.x + 12, b.y + 90, "La page s'ouvre dans ton jeu, chez toi :", GRIS, 0, 60); ecrire(b.x + 12, b.y + 106, "ce Linux-ci n'a pas Internet.", GRIS, 0, 60); break; }
            case AVIS: { char *s = f->t; int y = b.y + TITRE + 12; while (s) { char *z = strchr(s, '\n'); char t[128]; snprintf(t, sizeof t, "%.*s", z ? (int)(z - s) : 120, s); ecrire(b.x + 16, y, t, TEXTE, 0, 100); y += 16; s = z ? z + 1 : 0; } break; } } }
    plein(0, H - BARRE, L, BARRE, PANNEAU); plein(0, H - BARRE, L, 1, BORD); int x = 6, l = MIN(130, (L - 150) / MAX(nf, 1)); for (int i = 0; i < NF; i++) for (int j = 0; j < nf; j++) if (fens[j]->clic / 1 >= 0 && j == i) { Fen *f = fens[j]; plein(x, H - BARRE + 4, l - 4, BARRE - 7, j == nf - 1 ? CHOIX : NUIT); ecrire(x + 6, H - BARRE + 4, f->titre, TEXTE, 0, (l - 14) / 8); x += l; }
    char h[16]; time_t t = time(0); strftime(h, sizeof h, "%H:%M", localtime(&t)); ecrire(L - 50, H - BARRE + 4, h, TEXTE, 0, 6); cadre(L - 74, H - BARRE + 6, 13, 13, ROUGE); plein(L - 68, H - BARRE + 4, 1, 8, ROUGE);
    if (!cache) { static const char *F[] = { "X", "XX", "XoX", "XooX", "XoooX", "XooooX", "XoooooX", "XooooooX", "XoooooooX", "XooooXXXX", "XoXooX", "XX XooX", "X  XooX", "    XX" }; for (int j = 0; j < 14; j++) for (int i = 0; F[j][i]; i++) if (F[j][i] != ' ') plein(sx + i, sy + j, 1, 1, F[j][i] == 'X' ? 0 : BLANC); }
    for (int y = clip.y; y < clip.y + clip.h; y++) memcpy(ecran + y * pas + clip.x, fond + y * L + clip.x, clip.l * 2);
}

/* --- la souris, les touches ------------------------------------------------------------------------------------------------------------------- */
static void agrandir(Fen *f) { salirf(f); if (f->grande) f->b = f->avant; else { f->avant = f->b; f->b = (Boite){ 0, 0, L, H - BARRE }; } f->grande = !f->grande; if (f->sorte == TERMINAL) mesurer(f); salirf(f); }
static void appli(int i) { switch (i) { case 0: terminal("Terminal", moi, 0, 0); break; case 1: fichiers(moi); break; case 2: { char p[300]; for (int k = 1; k < 1000; k++) { snprintf(p, sizeof p, "%s/texte%d.txt", moi, k); if (access(p, F_OK)) break; } editer(p); break; } case 3: { Fen *f = neuve(WEB, "Navigateur", 400, 134); if (f) *f->saisie = 0; break; } case 4: bion(); break; } }
static void appuyer(void) {
    if (sy >= H - BARRE) { if (sx > L - 80 && sx < L - 56) { sync(); arret = 2; return; } int l = MIN(130, (L - 150) / MAX(nf, 1)), i = (sx - 6) / l; if (sx >= 6 && i < nf) monter(fens[i]); return; }
    for (int i = nf - 1; i >= 0; i--) { Fen *f = fens[i]; int x = sx - f->b.x, y = sy - f->b.y; if (x < 0 || y < 0 || x >= f->b.l || y >= f->b.h) continue; if (i < nf - 1) monter(f); long t = mil();
        if (y < TITRE) { if (x >= f->b.l - 22) { if (f->sorte == EDITEUR && f->change && f->nt) enregistrer(f); fermer(f); } else if (x >= f->b.l - 42 && f->sorte != AVIS) agrandir(f); else if (t - f->clic < 400 && f->sorte != AVIS) agrandir(f); else if (!f->grande) { tenue = f; tx = x; ty = y; } f->clic = t; return; }
        if (f->sorte == AVIS) { fermer(f); return; } int b = bouton_en(f, x, y); if (b >= 0) { presser(f, b); return; } y -= TITRE + OUTILS + 2; if (y < 0) return;
        if (f->sorte == FICHIERS) { int k = f->defile + y / 16; if (k >= f->n) k = -1; if (k >= 0 && k == f->sel && t - f->clic < 600) ouvrir(f); else { f->sel = k; f->clic = t; salirf(f); } }
        else if (f->sorte == EDITEUR) { int p = 0; for (int r = f->defile + y / 16; r > 0 && fin(f, p) < f->nt; r--) p = fin(f, p) + 1; f->cur = acolonne(f, p, MAX(0, (x - 36) / 8) + f->col0); suivre(f); } return; }
    if (sx < 90) { int i = (sy - 4) / IC; if (i >= 0 && i < NA) appli(i); }
}
static void bougeot(void) { if (tenue) { salirf(tenue); tenue->b.x = MAX(20 - tenue->b.l, MIN(sx - tx, L - 30)); tenue->b.y = MAX(0, MIN(sy - ty, H - BARRE - TITRE)); salirf(tenue); } }
static void rouler(int n) { Fen *f = devant(); if (!f) return; if (f->sorte == FICHIERS || f->sorte == EDITEUR) { int tot = f->sorte == FICHIERS ? f->n : rang(f, f->nt) + 1; f->defile = MAX(0, MIN(f->defile - n * 3, tot - rangs(f) + 1)); salirf(f); } else if (f->sorte == TERMINAL) for (int i = 0; i < abs(n) * 3; i++) if (write(f->pty, n > 0 ? "\033[A" : "\033[B", 3) < 0) break; }
/* Une touche : une lettre UTF-8, un code de contrôle ou une suite ESC. */
static void touche(const char *s, int n) {
    Fen *f = devant(); if (n >= 4 && !memcmp(s, "\033[24~", MIN(n, 5))) { if (nf > 1) monter(fens[0]); return; } if (!f) return; if (f->sorte == TERMINAL) { if (write(f->pty, s, n) < 0) {} return; } if (f->sorte == AVIS) { if (*s == '\r' || *s == '\n' || (*s == 27 && n == 1)) fermer(f); return; }
    char k = n > 2 && s[0] == 27 ? s[n - 1] == '~' ? s[2] : s[2] : 0; int lettre = !k && ((unsigned char)*s >= 32 && *s != 127);
    if (f->sorte == WEB || f->quoi & 255) { int m = strlen(f->saisie); if (*s == '\r' || *s == '\n') { valider(f); return; } if (*s == 27 && n == 1) { f->quoi = 0; if (f->sorte == WEB) { fermer(f); return; } } else if (*s == 127 || *s == 8) { while (m > 0 && (f->saisie[m - 1] & 0xC0) == 0x80) m--; if (m > 0) m--; f->saisie[m] = 0; } else if (lettre && m + n < 200) { memcpy(f->saisie + m, s, n); f->saisie[m + n] = 0; } salirf(f); return; }
    if (f->sorte == FICHIERS) { if (k == 'A' || k == 'B') { f->sel = MAX(0, MIN(f->sel + (k == 'A' ? -1 : 1), f->n - 1)); if (!f->n) f->sel = -1; if (f->sel < f->defile) f->defile = MAX(0, f->sel); if (f->sel >= f->defile + rangs(f)) f->defile = f->sel - rangs(f) + 1; salirf(f); } else if (*s == '\r' || *s == '\n') ouvrir(f); else if (*s == 127) presser(f, 0); return; }
    int c = f->cur, d = debut(f, c), av = f->change; if (*s == 19) { enregistrer(f); return; } if (*s == 18) { if (lanceur(f->chemin)) presser(f, 1); return; }
    if (k) switch (k) { case 'A': if (d) f->cur = acolonne(f, debut(f, d - 1), colonne(f, c)); break; case 'B': { int e = fin(f, c); if (e < f->nt) f->cur = acolonne(f, e + 1, colonne(f, c)); break; } case 'C': if (c < f->nt) { f->cur++; while (f->cur < f->nt && (f->t[f->cur] & 0xC0) == 0x80) f->cur++; } break; case 'D': if (c) { f->cur--; while (f->cur && (f->t[f->cur] & 0xC0) == 0x80) f->cur--; } break; case 'H': case '1': f->cur = d; break; case 'F': case '4': f->cur = fin(f, c); break; case '3': if (c < f->nt) { int e = c + 1; while (e < f->nt && (f->t[e] & 0xC0) == 0x80) e++; oter(f, c, e); } break; case '5': case '6': for (int i = 0; i < rangs(f) - 1; i++) { d = debut(f, f->cur); if (k == '5') { if (d) f->cur = debut(f, d - 1); } else { int e = fin(f, f->cur); if (e < f->nt) f->cur = e + 1; } } break; }
    else if (*s == '\r' || *s == '\n') { char t[80] = "\n"; int i = 0; while (i < 60 && d + i < c && f->t[d + i] == ' ') t[++i] = ' '; inserer(f, t, i + 1); } else if (*s == 127 || *s == 8) { if (c) { int e = c - 1; while (e && (f->t[e] & 0xC0) == 0x80) e--; oter(f, e, c); } } else if (*s == '\t') inserer(f, "  ", 2); else if (lettre) inserer(f, s, n); if (av != f->change) titrer(f); suivre(f);
}
static void touches(const unsigned char *s, int n) { for (int i = 0; i < n; ) { int k = 1; if (s[i] == 27 && i + 1 < n && s[i + 1] == '[') { k = 2; if (i + 2 < n && s[i + 2] == '[') k = 3; while (i + k < n && s[i + k] < 0x40) k++; k++; } else if (s[i] == 27 && i + 1 < n) k = 2; else if (s[i] >= 0xC0) k = s[i] < 0xE0 ? 2 : s[i] < 0xF0 ? 3 : 4; k = MIN(k, n - i); touche((const char *)s + i, k); i += k; } }

/* --- départ ------------------------------------------------------------------------------------------------------------------------------------- */
static int tty = 0; static struct termios vieux;
static void partir(int s) { (void)s; cachee = 1; ioctl(tty, VT_RELDISP, 1); } static void revenir(int s) { (void)s; ioctl(tty, VT_RELDISP, VT_ACKACQ); cachee = 2; }
static void finir(int s) { (void)s; arret = 1; }
int main(void) {
    char *e = getenv("BUREAU_FB"); int fb = open(e ? e : "/dev/fb0", O_RDWR | (e ? O_CREAT : 0), 0644); if (fb < 0) { fprintf(stderr, "bureau : pas d'écran\n"); return 1; } long taille;
    if (e) { L = atoi(getenv("BUREAU_L")); H = atoi(getenv("BUREAU_H")); pas = L; taille = L * H * 2; if (ftruncate(fb, taille)) return 1; } else { struct fb_var_screeninfo v; struct fb_fix_screeninfo x; if (ioctl(fb, FBIOGET_VSCREENINFO, &v) || ioctl(fb, FBIOGET_FSCREENINFO, &x) || v.bits_per_pixel != 16) return 1; L = v.xres; H = v.yres; pas = x.line_length / 2; taille = (long)x.line_length * H; }
    ecran = mmap(0, taille, PROT_READ | PROT_WRITE, MAP_SHARED, fb, 0); fond = malloc(L * H * 2); if (ecran == MAP_FAILED || !fond) return 1; sx = L / 2; sy = H / 2; fcntl(fb, F_SETFD, FD_CLOEXEC);
    if (getenv("HOME")) moi = getenv("HOME"); int souris[4], ns = 0; if (getenv("BUREAU_SOURIS")) souris[ns++] = open(getenv("BUREAU_SOURIS"), O_RDWR | O_NONBLOCK); for (int i = 0; i < 8 && ns < 4 && !e; i++) { char p[32]; snprintf(p, sizeof p, "/dev/input/event%d", i); int d = open(p, O_RDONLY | O_NONBLOCK | O_CLOEXEC); if (d < 0) continue; unsigned long b = 0; ioctl(d, EVIOCGBIT(0, sizeof b), &b); if (b & 1 << EV_ABS) souris[ns++] = d; else close(d); } cache = !ns && !e;
    if (!e) { struct termios t; tcgetattr(tty, &vieux); t = vieux; cfmakeraw(&t); tcsetattr(tty, TCSANOW, &t); ioctl(tty, KDSETMODE, KD_GRAPHICS); signal(SIGUSR1, partir); signal(SIGUSR2, revenir); struct vt_mode m = { .mode = VT_PROCESS, .relsig = SIGUSR1, .acqsig = SIGUSR2 }; ioctl(tty, VT_SETMODE, &m); }
    signal(SIGTERM, finir); signal(SIGHUP, finir); signal(SIGPIPE, SIG_IGN); salir(0, 0, L, H); terminal("Terminal", moi, 0, 0); time_t minute = 0; int fini = 0;
    while (!arret) {
        if (cachee == 2) { cachee = 0; salir(0, 0, L, H); } time_t t = time(0) / 60; if (t != minute) { minute = t; salir(L - 60, H - BARRE, 60, BARRE); } for (int i = 0; i < nf; i++) if (fens[i]->sorte == FICHIERS && fens[i]->quoi & 256) relire(fens[i]); peindre(); if (fini) break;
        struct pollfd p[NF + 8]; Fen *q[NF + 8]; int n = 0; p[n++] = (struct pollfd){ tty, POLLIN, 0 }; for (int i = 0; i < ns; i++) p[n++] = (struct pollfd){ souris[i], POLLIN, 0 }; int n0 = n; for (int i = 0; i < nf; i++) if (fens[i]->pty >= 0) { q[n] = fens[i]; p[n++] = (struct pollfd){ fens[i]->pty, POLLIN, 0 }; }
        if (poll(p, n, 20000) < 0) { if (errno == EINTR) continue; break; }
        for (int i = n0; i < n; i++) if (p[i].revents) { unsigned char b[4096]; int k = 0, tot = 0; while (tot < 32768 && (k = read(q[i]->pty, b, sizeof b)) > 0) { recevoir(q[i], b, k); tot += k; } if (k == 0 || (k < 0 && errno != EAGAIN && errno != EINTR)) { waitpid(q[i]->pid, 0, WNOHANG); fermer(q[i]); } }
        for (int i = 1; i <= ns; i++) if (p[i].revents) { struct input_event v[64]; int k, ax = sx, ay = sy; while ((k = read(souris[i - 1], v, sizeof v)) > 0) for (int j = 0; j < k / (int)sizeof *v; j++) { if (v[j].type == EV_ABS) { if (v[j].code == ABS_X) sx = v[j].value * (L - 1) / 32767; else if (v[j].code == ABS_Y) sy = v[j].value * (H - 1) / 32767; } else if (v[j].type == EV_REL && v[j].code == REL_WHEEL) rouler(v[j].value); else if (v[j].type == EV_KEY && v[j].code == BTN_LEFT && !cachee) { salir(ax, ay, 12, 16); if ((bouton = v[j].value)) appuyer(); else tenue = 0; } } if (sx != ax || sy != ay) { salir(ax, ay, 12, 16); salir(sx, sy, 12, 16); bougeot(); } }
        if (p[0].revents) { unsigned char b[512]; int k = read(tty, b, sizeof b); if (k > 0) touches(b, k); else if (e) { static long f0; if (!f0) f0 = mil(); if (mil() - f0 > 1500) fini = 1; usleep(20000); } else break; }
        while (waitpid(-1, 0, WNOHANG) > 0) {}
    }
    while (nf) { if (fens[0]->sorte == EDITEUR && fens[0]->change && fens[0]->nt) enregistrer(fens[0]); fermer(fens[0]); }
    if (!e) { struct vt_mode m = { .mode = VT_AUTO }; ioctl(tty, VT_SETMODE, &m); ioctl(tty, KDSETMODE, KD_TEXT); tcsetattr(tty, TCSANOW, &vieux); if (arret == 2) execlp("poweroff", "poweroff", (char *)0); } return 0;
}
