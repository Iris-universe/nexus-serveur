// SPDX-License-Identifier: GPL-2.0-or-later
// pont : le moteur de Quake (QuakeSpasm) sans écran ni son, piloté pas à pas (60 par seconde) par un autre programme.
// Il lit des ordres sur son entrée et rend après chacun tout l'état du jeu (docs/LIBREQUAKE.md décrit les octets).
// Lié au code de QuakeSpasm (GPL-2.0 ou suivante) : ce fichier l'est donc aussi. Rien d'ici ne va dans le mod ni dans nexus-scene.
#include "quakedef.h"
#include <unistd.h>
#ifdef _WIN32
#include <fcntl.h>
#include <io.h>
#endif
void SV_Impact(edict_t *, edict_t *); qboolean SV_RunThink(edict_t *); qboolean SV_CheckWater(edict_t *); void SV_CheckVelocity(edict_t *); void SV_Physics_Toss(edict_t *); void SV_Physics_Pusher(edict_t *); void SV_Physics_None(edict_t *); void SV_Physics_Noclip(edict_t *); void SV_Physics_Step(edict_t *); trace_t SV_PushEntity(edict_t *, vec3_t);
void __real_SV_SpawnServer(const char *);
#include <setjmp.h>
extern jmp_buf host_abortserver;
#define VectorClear(a) ((a)[0] = (a)[1] = (a)[2] = 0)
#define JOUEURS 4
#define SUIVIES 4096
#define PASSE 32

// --- écrire, lire -------------------------------------------------------------------------------------------------------
typedef struct { uint8_t *o; size_t n, cap; } tas; static tas R, B; static int sortie;   // R : la réponse ; B : les bruits et les éclats de ce pas
static uint8_t *place(tas *t, size_t k) { if (t->n + k > t->cap) { t->cap = (t->n + k) * 2; t->o = realloc(t->o, t->cap); } t->n += k; return t->o + t->n - k; }
static void w8(tas *t, int x) { *place(t, 1) = x; } static void w16(tas *t, int x) { uint8_t *p = place(t, 2); p[0] = x; p[1] = x >> 8; } static void w32(tas *t, uint32_t x) { memcpy(place(t, 4), &x, 4); } static void wf(tas *t, float x) { memcpy(place(t, 4), &x, 4); } static void w3(tas *t, const float *v) { for (int i = 0; i < 3; i++) wf(t, v[i]); }
static void ws(tas *t, const char *s) { if (!s) s = ""; size_t l = strlen(s); if (l > 4000) l = 4000; w16(t, l); memcpy(place(t, l), s, l); }
static int octets(void *p, size_t k) { uint8_t *q = p; while (k) { ssize_t r = read(0, q, k); if (r <= 0) return 0; q += r; k -= r; } return 1; }
static int l8(void) { uint8_t x = 0; if (!octets(&x, 1)) _exit(0); return x; } static float lf(void) { float x; if (!octets(&x, 4)) _exit(0); return x; } static void l3(float *v) { for (int i = 0; i < 3; i++) v[i] = lf(); }
static void texte(char *s, size_t cap) { int l = l8(); char t[256]; if (l && !octets(t, l)) _exit(0); t[l] = 0; q_strlcpy(s, t, cap); }

// --- ce que le jeu dit ------------------------------------------------------------------------------------------------------
static int niveau, evenements; static char suite[64]; static tas fixes; static int nFixes, nAmbiances; static tas ambiances;
void nexus_suite(const char *s) { q_strlcpy(suite, s, sizeof suite); }   // le jeu veut un autre niveau : c'est l'autre programme qui dit lequel charger
void nexus_fixe(edict_t *e) { const char *m = PR_GetString(e->v.model); ws(&fixes, m); w8(&fixes, e->v.frame); w8(&fixes, e->v.skin); w3(&fixes, e->v.origin); w3(&fixes, e->v.angles); nFixes++; }
void nexus_ambiance(const float *p, const char *s, float vol, float att) { ws(&ambiances, s); w3(&ambiances, p); wf(&ambiances, vol); wf(&ambiances, att); nAmbiances++; }
static int numero(const char *s) { for (int i = 1; i < MAX_SOUNDS && sv.sound_precache[i]; i++) if (!strcmp(s, sv.sound_precache[i])) return i; return 0; }
void __wrap_SV_StartSound(edict_t *e, int canal, const char *s, int vol, float att) {
	int k = numero(s); if (!k) return; w8(&B, 1); w16(&B, NUM_FOR_EDICT(e)); w8(&B, canal); w16(&B, k); w8(&B, vol); wf(&B, att); for (int i = 0; i < 3; i++) wf(&B, e->v.origin[i] + 0.5f * (e->v.mins[i] + e->v.maxs[i])); evenements++;
}
void __wrap_SV_StartParticle(vec3_t o, vec3_t d, int couleur, int n) { w8(&B, 2); w3(&B, o); w3(&B, d); w8(&B, couleur); w8(&B, n); evenements++; }
static uint8_t *q, *fin; static int g8(void) { return q < fin ? *q++ : 0; } static int g16(void) { int a = g8(); return (int16_t) (a | g8() << 8); } static float gc(void) { return g16() * 0.125f; } static const char *gs(void) { static char t[4096]; size_t n = 0; int c; while (q < fin && (c = g8())) if (n < sizeof t - 1) t[n++] = c; t[n] = 0; return t; }
static void dit(int qui, int genre, const char *s) { w8(&B, 4); w8(&B, qui); w8(&B, genre); ws(&B, s); evenements++; }
/// Les messages que le jeu écrit pour ses joueurs : on n'en garde que ce qui se voit.
static void messages(sizebuf_t *m, int qui) {
	q = m->data; fin = q + m->cursize;
	while (q < fin) { int c = g8(); switch (c) {
		case svc_print: dit(qui, 0, gs()); break; case svc_centerprint: dit(qui, 1, gs()); break; case svc_finale: dit(qui, 2, gs()); break; case svc_stufftext: dit(qui, 3, gs()); break; case svc_intermission: case svc_killedmonster: case svc_foundsecret: case svc_sellscreen: break;
		case svc_cdtrack: g16(); break; case svc_setangle: g8(); g16(); break; case svc_updatefrags: g8(); g16(); break; case svc_lightstyle: { int k = g8(); w8(&B, 5); w8(&B, k); ws(&B, gs()); evenements++; break; }
		case svc_temp_entity: { int t = g8(), e = 0; float a[3], b[3] = {0}; if (t == TE_LIGHTNING1 || t == TE_LIGHTNING2 || t == TE_LIGHTNING3 || t == TE_BEAM) e = (uint16_t) g16(); for (int i = 0; i < 3; i++) a[i] = gc(); if (e) for (int i = 0; i < 3; i++) b[i] = gc(); if (t == TE_EXPLOSION2) g16(); w8(&B, 3); w8(&B, t); w16(&B, e); w3(&B, a); w3(&B, b); evenements++; break; }
		default: q = fin; } }
	SZ_Clear(m);
}

// --- les joueurs ------------------------------------------------------------------------------------------------------------
typedef struct { uint8_t la, boutons, choix, recul, sol; float vise[2], p[3], v[3], bute[3]; } ordre;
static ordre ordres[JOUEURS]; static uint8_t replace_[JOUEURS]; static float elan0[JOUEURS][3];
static float passe[SUIVIES][PASSE][3]; static int tour;
static struct { edict_t *e; float vrai[3], alors[3]; } bouges[512]; static int nBouges;
/// Les cibles reprennent la place qu'elles avaient quand le joueur a regardé son image.
static void reculer(edict_t *moi, int n) {
	nBouges = 0; if (n <= 0) return; if (n > PASSE - 2) n = PASSE - 2; for (int i = 1; i < sv.num_edicts && i < SUIVIES && nBouges < 512; i++) { edict_t *e = EDICT_NUM(i); if (e->free || e == moi || !e->v.takedamage || (e->v.solid != SOLID_BBOX && e->v.solid != SOLID_SLIDEBOX) || (e->v.movetype != MOVETYPE_STEP && e->v.movetype != MOVETYPE_WALK)) continue;
		float *a = passe[i][(tour - n) & (PASSE - 1)], d[3]; VectorSubtract(a, e->v.origin, d); float l = DotProduct(d, d); if (l < 0.01f || l > 300 * 300) continue; bouges[nBouges].e = e; VectorCopy(e->v.origin, bouges[nBouges].vrai); VectorCopy(a, bouges[nBouges].alors); VectorCopy(a, e->v.origin); SV_LinkEdict(e, false); nBouges++; }
}
static void revenir(void) { for (int i = 0; i < nBouges; i++) { edict_t *e = bouges[i].e; if (e->free || !VectorCompare(e->v.origin, bouges[i].alors)) continue; VectorCopy(bouges[i].vrai, e->v.origin); SV_LinkEdict(e, false); } nBouges = 0; }
static int libre(edict_t *e, vec3_t p) { trace_t t = SV_Move(p, e->v.mins, e->v.maxs, p, MOVE_NORMAL, e); return !t.startsolid && !t.allsolid; }
/// Il a déjà marché, ailleurs et avec les mêmes murs : on le met où il est, on touche ce qu'il a touché.
static void marcher(edict_t *e, ordre *o, int i) {
	vec3_t p, b; VectorCopy(o->p, p); int ok = libre(e, p); for (int k = 0; !ok && k < 13; k++) { static const float c[13][3] = {{0,0,.25f},{0,0,1},{.5f,0,0},{-.5f,0,0},{0,.5f,0},{0,-.5f,0},{0,0,2.5f},{0,0,-.5f},{.5f,.5f,.5f},{-.5f,-.5f,.5f},{0,0,4},{0,0,6},{0,0,8}}; VectorAdd(o->p, c[k], p); ok = libre(e, p); }
	if (ok) { VectorCopy(p, e->v.origin); VectorCopy(o->v, e->v.velocity); } else { replace_[i] = 1; VectorClear(e->v.velocity); }
	VectorCopy(e->v.velocity, elan0[i]); int f = (int) e->v.flags & ~FL_ONGROUND; if (o->sol) f |= FL_ONGROUND; e->v.flags = f; SV_CheckWater(e);
	VectorCopy(e->v.origin, b); b[2] -= 2; trace_t t = SV_Move(e->v.origin, e->v.mins, e->v.maxs, b, MOVE_NORMAL, e); e->v.groundentity = 0; if (t.ent && o->sol) { e->v.groundentity = EDICT_TO_PROG(t.ent); if (t.ent != sv.edicts) SV_Impact(e, t.ent); }
	float l = sqrt(DotProduct(o->bute, o->bute)); if (l > 1 && !e->free) { VectorMA(e->v.origin, 4 / l, o->bute, b); t = SV_Move(e->v.origin, e->v.mins, e->v.maxs, b, MOVE_NORMAL, e); if (t.ent && t.ent != sv.edicts) SV_Impact(e, t.ent); }
}
/// À la place de celle du moteur (preparer.sh) : mêmes appels aux règles du jeu, sauf la marche, déjà faite.
void SV_Physics_Client(edict_t *e, int num) {
	int i = num - 1; ordre *o = &ordres[i]; if (!svs.clients[i].active) return; int marche = e->v.movetype == MOVETYPE_WALK && o->la; vec3_t v;
	e->v.button0 = o->boutons & 1; e->v.button2 = (o->boutons & 2) != 0; if (o->choix) e->v.impulse = o->choix; if (!e->v.fixangle && o->la) { e->v.v_angle[0] = o->vise[0]; e->v.v_angle[1] = o->vise[1]; e->v.v_angle[2] = 0; if (e->v.health > 0) { e->v.angles[0] = -o->vise[0] / 3; e->v.angles[1] = o->vise[1]; } }
	float l = VectorLength(e->v.punchangle), k = l > 0 ? q_max(0, l - 10 * host_frametime) / l : 0; VectorScale(e->v.punchangle, k, e->v.punchangle);
	if (marche) { marcher(e, o, i); SV_LinkEdict(e, true); if (e->v.movetype != MOVETYPE_WALK) marche = 0; }
	if (o->recul && (o->boutons & 1 || e->v.weaponframe)) reculer(e, o->recul);
	pr_global_struct->time = sv.time; pr_global_struct->self = EDICT_TO_PROG(e); VectorCopy(e->v.velocity, v); PR_ExecuteProgram(pr_global_struct->PlayerPreThink); if (marche) VectorCopy(v, e->v.velocity);   // le saut et l'eau : la marche les a déjà comptés
	SV_CheckVelocity(e); int la = 1; switch ((int) e->v.movetype) { case MOVETYPE_TOSS: case MOVETYPE_BOUNCE: case MOVETYPE_GIB: SV_Physics_Toss(e); break; default: la = SV_RunThink(e); }
	if (la && !e->free) { if (!marche) SV_LinkEdict(e, true); pr_global_struct->time = sv.time; pr_global_struct->self = EDICT_TO_PROG(e); PR_ExecuteProgram(pr_global_struct->PlayerPostThink); }
	revenir();
}
/// Comme celle du moteur, dans un autre ordre : les portes et les ascenseurs d'abord, puisque les joueurs ont déjà marché avec eux.
void SV_Physics(void) {
	pr_global_struct->self = pr_global_struct->other = EDICT_TO_PROG(sv.edicts); pr_global_struct->time = sv.time; PR_ExecuteProgram(pr_global_struct->StartFrame);
	for (int phase = 0; phase < 2; phase++) for (int i = 0; i < sv.num_edicts; i++) { edict_t *e = EDICT_NUM(i); if (e->free || (e->v.movetype == MOVETYPE_PUSH) != (phase == 0)) continue; if (pr_global_struct->force_retouch) SV_LinkEdict(e, true); if (e->free) continue;
		if (i > 0 && i <= svs.maxclients) SV_Physics_Client(e, i); else switch ((int) e->v.movetype) { case MOVETYPE_PUSH: SV_Physics_Pusher(e); break; case MOVETYPE_NONE: SV_Physics_None(e); break; case MOVETYPE_NOCLIP: SV_Physics_Noclip(e); break; case MOVETYPE_STEP: SV_Physics_Step(e); break; case MOVETYPE_TOSS: case MOVETYPE_GIB: case MOVETYPE_BOUNCE: case MOVETYPE_FLY: case MOVETYPE_FLYMISSILE: SV_Physics_Toss(e); break; default: break; } }
	if (pr_global_struct->force_retouch) pr_global_struct->force_retouch--; sv.time += host_frametime;
}
/// Un joueur prend sa place dans ce niveau, avec ce qu'il portait.
static void placer(int i) {
	client_t *c = &svs.clients[i]; edict_t *e = EDICT_NUM(i + 1); c->edict = e; host_client = c; sv_player = e; e->free = false; memset(&e->v, 0, progs->entityfields * 4); e->v.colormap = i + 1; e->v.team = i + 1; e->v.netname = PR_SetEngineString(c->name);
	for (int k = 0; k < NUM_SPAWN_PARMS; k++) (&pr_global_struct->parm1)[k] = c->spawn_parms[k]; pr_global_struct->time = sv.time; pr_global_struct->self = EDICT_TO_PROG(e); PR_ExecuteProgram(pr_global_struct->ClientConnect); pr_global_struct->self = EDICT_TO_PROG(e); PR_ExecuteProgram(pr_global_struct->PutClientInServer); c->spawned = true; ordres[i].la = 0;
}
static void joindre(int i) {
	client_t *c = &svs.clients[i]; if (c->active) return; memset(c, 0, sizeof *c); q_snprintf(c->name, sizeof c->name, "voyageur %d", i + 1); c->active = true; c->edict = EDICT_NUM(i + 1); c->message.data = c->msgbuf; c->message.maxsize = sizeof c->msgbuf; c->message.allowoverflow = true; PR_ExecuteProgram(pr_global_struct->SetNewParms); for (int k = 0; k < NUM_SPAWN_PARMS; k++) c->spawn_parms[k] = (&pr_global_struct->parm1)[k]; placer(i);
}
static void quitter(int i) { client_t *c = &svs.clients[i]; if (!c->active) return; edict_t *e = c->edict; pr_global_struct->self = EDICT_TO_PROG(e); PR_ExecuteProgram(pr_global_struct->ClientDisconnect); e->v.modelindex = 0; e->v.solid = SOLID_NOT; e->v.takedamage = 0; e->v.movetype = MOVETYPE_NONE; e->v.health = 0; e->v.model = 0; SV_LinkEdict(e, false); c->active = c->spawned = false; }
void __wrap_SV_SpawnServer(const char *s) {
	char n[64]; q_strlcpy(n, s, sizeof n); fixes.n = ambiances.n = 0; nFixes = nAmbiances = 0; suite[0] = 0; for (int i = 0; i < svs.maxclients; i++) if (svs.clients[i].active) SZ_Clear(&svs.clients[i].message); int la[JOUEURS]; for (int i = 0; i < JOUEURS; i++) la[i] = i < svs.maxclients && svs.clients[i].active, svs.clients[i].active = false; __real_SV_SpawnServer(n); niveau++; B.n = 0; evenements = 0; if (!sv.active) return;
	for (int i = 0; i < JOUEURS; i++) if (la[i]) { svs.clients[i].active = true; placer(i); }
}

// --- répondre ------------------------------------------------------------------------------------------------------------------
static void joueur(int i) {
	client_t *c = i < svs.maxclients ? &svs.clients[i] : NULL; if (!c || !c->active) { w8(&R, 0); return; } edict_t *e = c->edict; eval_t *v; w8(&R, 1); w3(&R, e->v.origin); float k[3]; VectorSubtract(e->v.velocity, elan0[i], k); w3(&R, k); w3(&R, e->v.velocity); w8(&R, replace_[i]); wf(&R, e->v.view_ofs[2]); w8(&R, e->v.deadflag); w8(&R, e->v.movetype); w16(&R, (int) e->v.health); w16(&R, (int) e->v.armorvalue); w32(&R, (uint32_t) (int64_t) e->v.items); w32(&R, (uint32_t) (int64_t) e->v.weapon);
	w16(&R, SV_ModelIndex(PR_GetString(e->v.weaponmodel))); w8(&R, e->v.weaponframe); w16(&R, e->v.currentammo); w16(&R, e->v.ammo_shells); w16(&R, e->v.ammo_nails); w16(&R, e->v.ammo_rockets); w16(&R, e->v.ammo_cells); wf(&R, e->v.punchangle[0]); w8(&R, q_min(255, (int) e->v.dmg_take)); w8(&R, q_min(255, (int) e->v.dmg_save)); w8(&R, e->v.waterlevel); w8(&R, -(int) e->v.watertype); w8(&R, e->v.fixangle != 0); w3(&R, e->v.angles); w16(&R, e->v.frags); w8(&R, e->v.view_ofs[0] == 0 && e->v.view_ofs[1] == 0 && e->v.view_ofs[2] == 0 && e->v.movetype == MOVETYPE_NONE);
	v = GetEdictFieldValue(e, "teleport_time"); wf(&R, v ? q_max(0, v->_float - (float) sv.time) : 0); e->v.dmg_take = e->v.dmg_save = 0; e->v.fixangle = 0; VectorCopy(e->v.velocity, elan0[i]);
}
static void repondre(int ok) {
	R.n = 0; for (int i = 0; i < svs.maxclients; i++) if (svs.clients[i].active) messages(&svs.clients[i].message, i); messages(&sv.reliable_datagram, 255); messages(&sv.datagram, 255);
	w8(&R, ok && sv.active); w16(&R, niveau); ws(&R, sv.name); ws(&R, suite); wf(&R, sv.time); w8(&R, current_skill); if (!sv.active) { w8(&R, 0); } else {
	w16(&R, pr_global_struct->total_secrets); w16(&R, pr_global_struct->total_monsters); w16(&R, pr_global_struct->found_secrets); w16(&R, pr_global_struct->killed_monsters); for (int i = 0; i < JOUEURS; i++) { joueur(i); replace_[i] = 0; }
	size_t ou = R.n; int n = 0; w16(&R, 0); for (int i = 1; i < sv.num_edicts; i++) { edict_t *e = EDICT_NUM(i); if (e->free || !e->v.modelindex || (i <= svs.maxclients && !svs.clients[i - 1].active)) continue; const char *m = PR_GetString(e->v.model); if (!m[0]) continue; int s = e->v.solid;
		int plein = s == SOLID_BSP ? 2 : s == SOLID_BBOX || s == SOLID_SLIDEBOX ? 1 : 0, mt = e->v.movetype; w16(&R, i); w16(&R, e->v.modelindex); w8(&R, e->v.frame); w8(&R, e->v.skin); w8(&R, e->v.effects); w8(&R, plein | (((int) e->v.flags & FL_MONSTER) ? 4 : 0) | (mt == MOVETYPE_FLYMISSILE || mt == MOVETYPE_BOUNCE || mt == MOVETYPE_TOSS || mt == MOVETYPE_FLY ? 8 : 0) | (e->v.health > 0 ? 16 : 0)); w3(&R, e->v.origin); w3(&R, e->v.angles); if (plein == 1) { w3(&R, e->v.mins); w3(&R, e->v.maxs); } else if (plein == 2) w3(&R, e->v.velocity); e->v.effects = (int) e->v.effects & ~EF_MUZZLEFLASH; n++; }
	R.o[ou] = n; R.o[ou + 1] = n >> 8; w16(&R, evenements); memcpy(place(&R, B.n), B.o, B.n); }
	static int dit = -1; if (sv.active && dit != niveau) { dit = niveau; w8(&R, 1); int m = 0; while (m + 1 < MAX_MODELS && sv.model_precache[m + 1]) m++; w16(&R, m); for (int i = 1; i <= m; i++) ws(&R, sv.model_precache[i]); int s = 0; while (s + 1 < MAX_SOUNDS && sv.sound_precache[s + 1]) s++; w16(&R, s); for (int i = 1; i <= s; i++) ws(&R, sv.sound_precache[i]); w16(&R, nFixes); memcpy(place(&R, fixes.n), fixes.o, fixes.n); w16(&R, nAmbiances); memcpy(place(&R, ambiances.n), ambiances.o, ambiances.n); for (int i = 0; i < MAX_LIGHTSTYLES; i++) ws(&R, sv.lightstyles[i] ? sv.lightstyles[i] : "m"); } else w8(&R, 0);
	B.n = 0; evenements = 0; uint32_t l = R.n; uint8_t *p = (uint8_t *) &l; for (size_t k = 0; k < 4; ) { ssize_t r = write(sortie, p + k, 4 - k); if (r <= 0) _exit(0); k += r; } for (size_t k = 0; k < R.n; ) { ssize_t r = write(sortie, R.o + k, R.n - k); if (r <= 0) _exit(0); k += r; }
}
static void suivre(void) { tour++; for (int i = 1; i < sv.num_edicts && i < SUIVIES; i++) VectorCopy(EDICT_NUM(i)->v.origin, passe[i][tour & (PASSE - 1)]); }
static int garder(void) { edict_t *e = svs.clients[0].edict; if (svs.maxclients != 1 || !svs.clients[0].active || e->v.health <= 0 || e->v.movetype != MOVETYPE_WALK) return 0; char a[MAX_OSPATH], b[MAX_OSPATH]; q_snprintf(a, sizeof a, "%s/neuf.sav", com_gamedir); q_snprintf(b, sizeof b, "%s/partie.sav", com_gamedir); unlink(a); Cmd_ExecuteString("save neuf", src_command); return access(a, 0) == 0 && (
#ifdef _WIN32
	unlink(b),
#endif
	rename(a, b) == 0); }
static int reprendre(void) { char b[MAX_OSPATH]; q_snprintf(b, sizeof b, "%s/partie.sav", com_gamedir); if (access(b, 0)) return 0; if (!svs.clients[0].active) { client_t *c = &svs.clients[0]; memset(c, 0, sizeof *c); strcpy(c->name, "voyageur"); c->active = false; c->message.data = c->msgbuf; c->message.maxsize = sizeof c->msgbuf; c->message.allowoverflow = true; } Cmd_ExecuteString("load partie", src_command); if (!sv.active) return 0; sv.paused = sv.loadgame = false; client_t *c = &svs.clients[0]; c->active = c->spawned = true; c->edict = EDICT_NUM(1); c->edict->v.netname = PR_SetEngineString(c->name); c->edict->v.fixangle = 1; VectorCopy(c->edict->v.v_angle, c->edict->v.angles); return c->edict->v.health > 0; }

// pont DONNEES DOSSIER JOUEURS : DONNEES contient id1/ ; DOSSIER garde la partie
int main(int argc, char **argv) {
	if (argc < 4) { fprintf(stderr, "pont DONNEES DOSSIER JOUEURS\n"); return 2; } sortie = dup(1); dup2(2, 1);
#ifdef _WIN32
	_setmode(0, _O_BINARY); _setmode(sortie, _O_BINARY);
#endif
	static quakeparms_t p; static char *a[] = {"pont", "-dedicated", NULL, "-basedir", NULL}; a[2] = argv[3]; a[4] = argv[1]; p.basedir = p.userdir = argv[1]; p.argc = 5; p.argv = a; host_parms = &p; COM_InitArgv(5, a); p.argc = com_argc; p.argv = com_argv; p.memsize = 192 << 20; p.membase = malloc(p.memsize); srand(time(NULL) ^ getpid()); if (setjmp(host_abortserver)) return 4; Host_Init(); q_strlcpy(com_gamedir, argv[2], sizeof com_gamedir); Cvar_Set("deathmatch", "0"); repondre(1);
	for (;;) { int c = l8(), ok = 1; if (setjmp(host_abortserver)) { repondre(0); continue; } switch (c) {
		case 1: { host_frametime = lf(); for (int i = 0; i < JOUEURS; i++) { ordre *o = &ordres[i]; o->la = l8(); o->boutons = l8(); o->choix = l8(); o->recul = l8(); o->sol = l8(); o->vise[0] = lf(); o->vise[1] = lf(); l3(o->p); l3(o->v); l3(o->bute); } Cbuf_Execute(); if (sv.active) { SV_Physics(); suivre(); } break; }
		case 2: { int d = l8(), mode = l8(); char m[64]; texte(m, sizeof m); for (int i = 0; i < svs.maxclients; i++) svs.clients[i].active = false; svs.serverflags = 0; Cvar_SetValue("skill", d); Cvar_SetValue("coop", mode == 1); Cvar_SetValue("deathmatch", mode == 2); SV_SpawnServer(m); break; }
		case 3: ok = garder(); break; case 4: ok = reprendre(); break; case 5: { int i = l8(); if (sv.active && i < svs.maxclients) joindre(i); break; } case 6: { int i = l8(); if (sv.active && i < svs.maxclients) quitter(i); break; }
		case 7: { char m[64]; texte(m, sizeof m); if (sv.active) SV_SaveSpawnparms(); SV_SpawnServer(m); break; }
		case 8: { int i = l8(); float x[3], l[2]; l3(x); l[0] = lf(); l[1] = lf(); if (sv.active && i < svs.maxclients && svs.clients[i].active) { edict_t *e = svs.clients[i].edict; vec3_t b; if (e->v.movetype == MOVETYPE_WALK) { VectorCopy(x, b); ok = libre(e, b); for (int k = 1; !ok && k < 24; k++) { b[2] = x[2] + k * 2; ok = libre(e, b); } if (ok) { VectorCopy(b, e->v.origin); VectorClear(e->v.velocity); SV_LinkEdict(e, false); } e->v.v_angle[0] = l[0]; e->v.v_angle[1] = e->v.angles[1] = l[1]; e->v.fixangle = 0; } } break; }
		case 9: { int i = l8(), t = l8(); if (sv.active && i < svs.maxclients && svs.clients[i].active) { edict_t *e = svs.clients[i].edict; if (t & 1) e->v.impulse = 9, ordres[i].choix = 9; if (t & 2) e->v.flags = (int) e->v.flags | FL_GODMODE; } break; }
		default: _exit(5); } repondre(ok); }
}
