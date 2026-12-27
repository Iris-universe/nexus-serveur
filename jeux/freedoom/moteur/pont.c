// SPDX-License-Identifier: GPL-2.0-or-later
// pont : le moteur de Doom sans écran ni son, piloté pas à pas (35 par seconde) par un autre programme.
// Il lit des ordres sur son entrée et rend après chacun tout l'état du jeu (docs/JEU.md décrit les octets).
// Lié au code de doomgeneric (GPL-2.0) : ce fichier l'est donc aussi. Rien d'ici ne va dans le mod ni dans nexus-scene.
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <stdint.h>
#include <stddef.h>
#include <unistd.h>
#ifdef _WIN32
#include <fcntl.h>
#include <io.h>
#endif
#include "doomdef.h"
#include "doomstat.h"
#include "d_mode.h"
#include "d_ticcmd.h"
#include "dstrings.h"
#include "g_game.h"
#include "hu_stuff.h"
#include "i_system.h"
#include "m_argv.h"
#include "m_fixed.h"
#include "m_menu.h"
#include "p_local.h"
#include "p_saveg.h"
#include "p_setup.h"
#include "p_spec.h"
#include "p_tick.h"
#include "r_local.h"
#include "r_state.h"
#include "s_sound.h"
#include "sounds.h"
#include "st_stuff.h"
#include "tables.h"
#include "v_video.h"
#include "w_file.h"
#include "w_wad.h"
#include "z_zone.h"

extern byte consistancy[MAXPLAYERS][BACKUPTICS];
extern char *savegamedir;
extern int st_faceindex;            // preparer.sh enlève son « static »
extern char *sprnames[];
extern void **textures; extern int numflats, firstflat;
void G_DoSaveGame(void); void G_DoLoadGame(void); void G_PlayerReborn(int); void G_InitNew(skill_t, int, int);
extern char savename[]; extern gameaction_t gameaction;

// --- ce que doomgeneric attend d'un écran : rien --------------------------------------------------------------------
void DG_Init(void) {} void DG_DrawFrame(void) {} void DG_SleepMs(uint32_t m) { (void) m; } uint32_t DG_GetTicksMs(void) { return 0; }
int DG_GetKey(int *p, unsigned char *k) { (void) p; (void) k; return 0; } void DG_SetWindowTitle(const char *t) { (void) t; }

// --- écrire, lire -------------------------------------------------------------------------------------------------------
static uint8_t *o; static size_t n, cap; static int sortie;
static void place(size_t k) { if (n + k > cap) { cap = (n + k) * 2; o = realloc(o, cap); } }
static void w8(int x) { place(1); o[n++] = x; }
static void w16(int x) { place(2); o[n++] = x; o[n++] = x >> 8; }
static void w32(int32_t x) { place(4); memcpy(o + n, &x, 4); n += 4; }
static void nom(const char *s) { place(8); memset(o + n, 0, 8); for (int i = 0; i < 8 && s[i]; i++) o[n + i] = s[i]; n += 8; }
static void texte(const char *s) { int l = s ? strlen(s) : 0; if (l > 120) l = 120; w8(l); place(l); if (l) memcpy(o + n, s, l); n += l; }
static void partir(void) { uint32_t l = n; if (write(sortie, &l, 4) != 4) exit(0); for (size_t f = 0; f < n;) { ssize_t k = write(sortie, o + f, n - f); if (k <= 0) exit(0); f += k; } n = 0; }
static void lire(void *p, size_t k) { if (fread(p, 1, k, stdin) != k) exit(0); }
static int r8(void) { uint8_t x; lire(&x, 1); return x; } static int32_t r32(void) { int32_t x; lire(&x, 4); return x; }

// --- les quatre joueurs -----------------------------------------------------------------------------------------------------
typedef struct { boolean la; int boutons, arme, avance, cote, recul; angle_t angle; fixed_t x, y, z; } ordre_t;
static ordre_t ordres[MAXPLAYERS]; static fixed_t elan[MAXPLAYERS][2]; static boolean teleporte[MAXPLAYERS]; static ticcmd_t cmds[MAXPLAYERS];
static char messages[MAXPLAYERS][128];

// --- les bruits -----------------------------------------------------------------------------------------------------------
typedef struct { int son, qui; boolean ou; fixed_t x, y, z; } bruit_t; static bruit_t bruits[128]; static int nbruits;
void __wrap_S_StartSound(void *origine, int son) {
    if (nbruits == 128 || son <= 0) return; bruit_t *b = &bruits[nbruits++]; b->son = son; b->qui = 0; b->ou = origine != NULL; if (!origine) return;
    mobj_t *m = origine; b->x = m->x; b->y = m->y; b->z = 0;
    // une origine est une chose, ou le milieu d'un secteur (degenmobj_t : seulement une place)
    if ((sector_t *) origine >= sectors && (sector_t *) origine < sectors + numsectors) b->z = ((sector_t *) ((char *) origine - offsetof(sector_t, soundorg)))->floorheight;
    else { b->z = m->z; b->qui = m->nexus_id; }
}

// --- revenir en arrière le temps d'un tir --------------------------------------------------------------------------------------
// Le joueur tire sur ce qu'il voit, donc sur le passé : pendant son tour, ce qui vit reprend la place qu'il avait à ce moment-là.
#define PASSE 32
typedef struct { mobj_t *m; int id; fixed_t x, y, z; } trace_t; static trace_t *traces[PASSE]; static int ntraces[PASSE], ctraces[PASSE], tour;
static boolean vivant(mobj_t *m) { return (m->flags & MF_SHOOTABLE) && !m->player; }
static void retenir(void) {
    int k = tour++ % PASSE; ntraces[k] = 0; for (thinker_t *t = thinkercap.next; t != &thinkercap; t = t->next) { if (t->function.acp1 != (actionf_p1) P_MobjThinker) continue; mobj_t *m = (mobj_t *) t; if (!vivant(m)) continue;
        if (ntraces[k] == ctraces[k]) { ctraces[k] = ctraces[k] * 2 + 64; traces[k] = realloc(traces[k], ctraces[k] * sizeof(trace_t)); } traces[k][ntraces[k]++] = (trace_t){m, m->nexus_id, m->x, m->y, m->z}; }
}
static void poser(mobj_t *m, fixed_t x, fixed_t y, fixed_t z) { P_UnsetThingPosition(m); m->x = x; m->y = y; m->z = z; P_SetThingPosition(m); }
void __real_P_PlayerThink(player_t *);
void __wrap_P_PlayerThink(player_t *p) {
    int i = p - players; ordre_t *a = &ordres[i]; if (!p->mo) return; static trace_t ici[4096]; int nici = 0;
    if (a->la && p->playerstate != PST_DEAD) p->mo->angle = a->angle;
    int r = a->recul; if (r > tour - 1) r = tour - 1; if (r > PASSE - 1) r = PASSE - 1;
    if (r > 0 && p->attackdown) { int k = (tour - 1 - r) % PASSE; for (int j = 0; j < ntraces[k] && nici < 4096; j++) { trace_t *q = &traces[k][j]; mobj_t *m = q->m; if (m->nexus_id != q->id || !vivant(m) || (m->x == q->x && m->y == q->y && m->z == q->z)) continue; ici[nici++] = (trace_t){m, m->nexus_id, m->x, m->y, m->z}; poser(m, q->x, q->y, q->z); } }
    __real_P_PlayerThink(p);
    for (int j = 0; j < nici; j++) if (ici[j].m->nexus_id == ici[j].id) poser(ici[j].m, ici[j].x, ici[j].y, ici[j].z);
    // la marche est décidée au-dehors : le moteur la refait avec ses propres règles (murs, monstres, objets, déclencheurs)
    if (!a->la || p->playerstate != PST_LIVE) return; mobj_t *m = p->mo; fixed_t dx = a->x - m->x, dy = a->y - m->y; if (a->z > m->z) m->z = a->z;
    for (int g = 0; g < 8 && (abs(dx) > 15 * FRACUNIT || abs(dy) > 15 * FRACUNIT); g++) { fixed_t s = abs(dx) > abs(dy) ? abs(dx) : abs(dy); fixed_t k = FixedDiv(14 * FRACUNIT, s); if (!P_TryMove(m, m->x + FixedMul(dx, k), m->y + FixedMul(dy, k))) break; dx = a->x - m->x; dy = a->y - m->y; }
    m->momx = dx; m->momy = dy; m->momz = a->z - m->z;
}
void __real_P_DamageMobj(mobj_t *, mobj_t *, mobj_t *, int);
void __wrap_P_DamageMobj(mobj_t *t, mobj_t *i, mobj_t *s, int d) {
    player_t *p = t->player; fixed_t x = t->momx, y = t->momy; __real_P_DamageMobj(t, i, s, d);
    if (p && p->mo == t && p->playerstate == PST_LIVE) { int k = p - players; elan[k][0] += t->momx - x; elan[k][1] += t->momy - y; t->momx = x; t->momy = y; }
}
boolean __real_P_TeleportMove(mobj_t *, fixed_t, fixed_t);
boolean __wrap_P_TeleportMove(mobj_t *t, fixed_t x, fixed_t y) { boolean r = __real_P_TeleportMove(t, x, y); if (r && t->player) teleporte[t->player - players] = true; return r; }

// Aucun mur entre ces deux places ?
static boolean passe(intercept_t *q) { line_t *l = q->d.line; return (l->flags & ML_TWOSIDED) && !(l->flags & ML_BLOCKING); }
static boolean degage(fixed_t x, fixed_t y, fixed_t u, fixed_t v) { return (x == u && y == v) || P_PathTraverse(x, y, u, v, PT_ADDLINES, passe); }

// --- dire tout l'état ------------------------------------------------------------------------------------------------------
static int niveau, *textures0, numero;
static const char *texture_nom(int t) { return (const char *) textures[t]; }
static void neuf(void) { niveau++; tour = 0; textures0 = realloc(textures0, numsides * 3 * sizeof(int)); for (int i = 0; i < numsides; i++) { textures0[i * 3] = sides[i].toptexture; textures0[i * 3 + 1] = sides[i].midtexture; textures0[i * 3 + 2] = sides[i].bottomtexture; } }
static void joueur(int i) {
    player_t *p = &players[i]; w8(playeringame[i] && p->mo != NULL); if (!playeringame[i] || !p->mo) return; mobj_t *m = p->mo;
    w16(m->nexus_id); w32(m->x); w32(m->y); w32(m->z); w32(m->angle); w32(m->momx); w32(m->momy); w32(elan[i][0]); w32(elan[i][1]); elan[i][0] = elan[i][1] = 0; w32(p->viewheight); w8(teleporte[i]); teleporte[i] = false;
    w8(p->playerstate); w16(p->health); w16(p->armorpoints); w8(p->readyweapon); w8(weaponinfo[p->readyweapon].ammo); int k = 0; for (int j = 0; j < NUMWEAPONS; j++) k |= (p->weaponowned[j] != 0) << j; w16(k); k = 0; for (int j = 0; j < NUMCARDS; j++) k |= (p->cards[j] != 0) << j; w8(k);
    for (int j = 0; j < NUMAMMO; j++) { w16(p->ammo[j]); w16(p->maxammo[j]); } w16(p->killcount); w16(p->itemcount); w16(p->secretcount); w8(p->damagecount > 255 ? 255 : p->damagecount); w8(p->bonuscount > 255 ? 255 : p->bonuscount); w8(p->extralight); w8(p->fixedcolormap);
    k = 0; for (int j = 0; j < NUMPOWERS; j++) k |= (p->powers[j] != 0 && (p->powers[j] > 4 * 32 || (p->powers[j] & 8) || j == pw_strength || j == pw_allmap)) << j; w8(k); w16(p->powers[pw_strength] > 32000 ? 32000 : p->powers[pw_strength]); w8(i == consoleplayer ? st_faceindex : 255);
    for (int j = 0; j < NUMPSPRITES; j++) { pspdef_t *q = &p->psprites[j]; if (!q->state) { w16(0xFFFF); continue; } w16(q->state->sprite); w16(q->state->frame & 0xFFFF); w32(q->sx); w32(q->sy); }
    texte(messages[i]); messages[i][0] = 0;
}
static void numeroter(void) { for (thinker_t *t = thinkercap.next; t != &thinkercap; t = t->next) if (t->function.acp1 == (actionf_p1) P_MobjThinker && !((mobj_t *) t)->nexus_id) { numero = numero % 60000 + 1; ((mobj_t *) t)->nexus_id = numero; } }
static void etat(void) {
    numeroter();
    w8(gamestate); w8(gameepisode); w8(gamemap); w8(gameskill); w16(niveau); w32(leveltime); w16(totalkills); w16(totalitems); w16(totalsecret); w8(netgame);
    for (int i = 0; i < MAXPLAYERS; i++) joueur(i);
    w16(numsectors); for (int i = 0; i < numsectors; i++) { sector_t *s = &sectors[i]; w32(s->floorheight); w32(s->ceilingheight); w16(s->lightlevel); w16(s->floorpic); }
    size_t ou = n; int k = 0; w16(0); for (int i = 0; i < numsides; i++) { int t[3] = {sides[i].toptexture, sides[i].midtexture, sides[i].bottomtexture}; for (int j = 0; j < 3; j++) if (t[j] != textures0[i * 3 + j]) { w16(i); w8(j); nom(texture_nom(t[j])); k++; } } o[ou] = k; o[ou + 1] = k >> 8;
    ou = n; k = 0; w16(0); if (gamestate == GS_LEVEL) for (thinker_t *t = thinkercap.next; t != &thinkercap && k < 4000; t = t->next) { if (t->function.acp1 != (actionf_p1) P_MobjThinker) continue; mobj_t *m = (mobj_t *) t; if (m->flags & MF_NOSECTOR) continue;
        // drapeaux : 1 solide, 2 presque invisible, 4 lueur propre, 8 projectile, 16 vivant ; les couleurs d'un autre joueur au-dessus
        w16(m->nexus_id); w16(m->sprite); w8(m->frame & 0x7FFF); w8((m->flags & MF_SOLID ? 1 : 0) | (m->flags & MF_SHADOW ? 2 : 0) | (m->frame & FF_FULLBRIGHT ? 4 : 0) | (m->flags & MF_MISSILE ? 8 : 0) | (m->flags & MF_COUNTKILL && m->health > 0 ? 16 : 0) | ((m->flags & MF_TRANSLATION) >> MF_TRANSSHIFT) << 6); w32(m->x); w32(m->y); w32(m->z); w32(m->angle); w16(m->subsector->sector - sectors); w16(m->radius >> FRACBITS); w16(m->height >> FRACBITS); k++; } o[ou] = k; o[ou + 1] = k >> 8;
    w8(nbruits); for (int i = 0; i < nbruits; i++) { bruit_t *b = &bruits[i]; w8(b->son); w8(b->ou); w16(b->qui); w32(b->x); w32(b->y); w32(b->z); } nbruits = 0;
}

// --- avancer d'un trente-cinquième de seconde -------------------------------------------------------------------------------------
static int niveau_vu = -1; static int cle(void) { return gameepisode * 100 + gamemap; } static int temps_vu;
static void avancer(void) {
    for (int i = 0; i < MAXPLAYERS; i++) { ticcmd_t *c = &cmds[i]; ordre_t *a = &ordres[i]; memset(c, 0, sizeof *c); c->consistancy = consistancy[i][gametic % BACKUPTICS]; if (!a->la) continue; c->forwardmove = a->avance; c->sidemove = a->cote; c->buttons = a->boutons & (BT_ATTACK | BT_USE); if (a->arme) c->buttons |= BT_CHANGE | (a->arme - 1) << BT_WEAPONSHIFT; }
    retenir(); G_Ticker(); gametic++;
    for (int i = 0; i < MAXPLAYERS; i++) if (playeringame[i] && players[i].message) { strncpy(messages[i], players[i].message, 127); players[i].message = NULL; }
    if (gamestate == GS_LEVEL && (cle() != niveau_vu || leveltime <= temps_vu)) { niveau_vu = cle(); neuf(); } if (gamestate == GS_LEVEL) temps_vu = leveltime;
}
static void commencer(int difficulte, int episode, int carte, int ensemble) { memset(playeringame, 0, sizeof playeringame); memset(ordres, 0, sizeof ordres); playeringame[0] = true; netgame = ensemble; deathmatch = false; consoleplayer = displayplayer = 0; G_InitNew(difficulte, episode, carte); niveau_vu = cle(); temps_vu = 0; neuf(); nbruits = 0; }

int main(int argc, char **argv) {
    if (argc < 3) { fprintf(stderr, "pont WAD DOSSIER_DE_LA_PARTIE\n"); return 2; }
#ifdef _WIN32
    _setmode(0, _O_BINARY); _setmode(1, _O_BINARY);
#endif
    sortie = dup(1); dup2(2, 1); setvbuf(stdin, NULL, _IOFBF, 1 << 16); myargc = 1; myargv = argv; // ce que le moteur imprime va au journal
    Z_Init(); V_Init(); if (!W_AddFile(argv[1])) I_Error("WAD illisible"); W_GenerateHashTable();
    gamemission = doom; gamemode = retail; gameversion = exe_ultimate; if (W_CheckNumForName("MAP01") >= 0) { gamemission = doom2; gamemode = commercial; gameversion = exe_doom_1_9; }
    savegamedir = malloc(strlen(argv[2]) + 2); sprintf(savegamedir, "%s/", argv[2]); vanilla_savegame_limit = 0; I_VideoBuffer = calloc(SCREENWIDTH, SCREENHEIGHT); netcmds = cmds; ticdup = 1; nomonsters = respawnparm = fastparm = false; menuactive = false;
    M_Init(); R_Init(); R_ExecuteSetViewSize(); P_Init(); S_Init(0, 0); HU_Init(); ST_Init(); P_InitThinkers();
    // d'abord, les noms : l'autre programme n'a besoin d'aucune table du moteur
    int k = 0; while (sprnames[k]) k++; w16(k); for (int i = 0; i < k; i++) { place(4); memcpy(o + n, sprnames[i], 4); n += 4; } w16(NUMSFX); for (int i = 0; i < NUMSFX; i++) nom(S_sfx[i].name ? S_sfx[i].name : ""); w16(numflats); for (int i = 0; i < numflats; i++) nom(lumpinfo[firstflat + i].name); partir();
    for (;;) {
        int q = r8(), rep = 1;
        switch (q) {
            case 1: for (int i = 0; i < MAXPLAYERS; i++) { ordre_t *a = &ordres[i]; a->la = r8(); a->boutons = r8(); a->arme = r8(); a->avance = (int8_t) r8(); a->cote = (int8_t) r8(); a->recul = r8(); a->angle = r32(); a->x = r32(); a->y = r32(); a->z = r32(); } avancer(); break;
            case 2: { int d = r8(), e = r8(), c = r8(), t = r8(); commencer(d, e, c, t); break; }
            case 3: G_SaveGame(0, "nexus"); gameaction = ga_nothing; if (gamestate == GS_LEVEL) G_DoSaveGame(); else rep = 0; break;
            case 4: { char f[4096]; snprintf(f, sizeof f, "%s%s0.dsg", savegamedir, SAVEGAMENAME); if (access(f, R_OK)) { rep = 0; break; } netgame = false; memset(ordres, 0, sizeof ordres); strncpy(savename, f, 255); G_DoLoadGame(); niveau_vu = cle(); temps_vu = leveltime - 1; neuf(); nbruits = 0; break; }
            case 5: { int i = r8() & 3; if (!playeringame[i] || !players[i].mo) { playeringame[i] = true; players[i].playerstate = PST_REBORN; P_SpawnPlayer(&playerstarts[i]); } break; }
            case 6: { int i = r8() & 3; ordres[i].la = false; if (netgame && playeringame[i] && players[i].mo) { mobj_t *m = players[i].mo; m->player = NULL; players[i].mo = NULL; playeringame[i] = false; for (thinker_t *t = thinkercap.next; t != &thinkercap; t = t->next) if (t->function.acp1 == (actionf_p1) P_MobjThinker) { mobj_t *x = (mobj_t *) t; if (x->target == m) x->target = NULL; if (x->tracer == m) x->tracer = NULL; } for (int j = 0; j < numsectors; j++) if (sectors[j].soundtarget == m) sectors[j].soundtarget = NULL; P_RemoveMobj(m); } break; }
            case 7: if (gamestate == GS_INTERMISSION) G_WorldDone(); else if (gamestate == GS_FINALE) commencer(gameskill, 1, 1, netgame); break;
            case 8: { int i = r8() & 3; fixed_t x = r32(), y = r32(); angle_t a = r32(); fixed_t bx = r32(), by = r32(); rep = 0; if (playeringame[i] && players[i].mo) { // quelqu'un s'y tient déjà ? juste à côté : arriver sur un autre le tuerait
                static const int cote[9][2] = {{0, 0}, {40, 0}, {-40, 0}, {0, 40}, {0, -40}, {40, 40}, {-40, 40}, {40, -40}, {-40, -40}}; for (int k = 0; k < 18 && !rep; k++) { if (k == 9) { x = bx; y = by; } fixed_t u = x + cote[k % 9][0] * FRACUNIT, v = y + cote[k % 9][1] * FRACUNIT; if (!P_CheckPosition(players[i].mo, u, v) || !degage(bx, by, u, v)) continue; if (abs(tmfloorz - R_PointInSubsector(bx, by)->sector->floorheight) > 24 * FRACUNIT) continue; rep = P_TeleportMove(players[i].mo, u, v); } } if (rep) { mobj_t *m = players[i].mo; m->z = m->floorz; m->angle = a; m->momx = m->momy = m->momz = 0; ordres[i].x = m->x; ordres[i].y = m->y; ordres[i].z = m->z; } teleporte[i] = false; break; }
            // pour les essais seulement : donner tout, ou ne rien craindre
            case 9: { int i = r8() & 3, t = r8(); player_t *p = &players[i]; if (t & 1) { for (int j = 0; j < NUMWEAPONS; j++) p->weaponowned[j] = true; for (int j = 0; j < NUMAMMO; j++) p->ammo[j] = p->maxammo[j]; for (int j = 0; j < NUMCARDS; j++) p->cards[j] = true; } if (t & 2) p->cheats |= CF_GODMODE; if (t & 4) G_ExitLevel(); break; }
            default: return 0;
        }
        w8(rep); etat(); partir();
    }
}
