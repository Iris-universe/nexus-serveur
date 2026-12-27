// SPDX-License-Identifier: GPL-2.0-or-later
// Ce que QuakeSpasm attend d'un écran, d'un son, d'un clavier et d'un réseau : rien. Le jeu tourne sans, piloté par pont.c.
#include "quakedef.h"
#include <stdarg.h>
#include <time.h>
void CL_EstablishConnection(const char *h) { (void) h; } struct qsocket_s *NET_CheckNewConnections(void) { return NULL; } const char *NET_QSocketGetAddressString(const struct qsocket_s *s) { (void) s; return ""; } double NET_QSocketGetTime(const struct qsocket_s *s) { (void) s; return 0; } const char *Sys_ConsoleInput(void) { return NULL; }
gltexture_t *TexMgr_LoadImage(qmodel_t *o, const char *n, int w, int h, enum srcformat f, byte *d, const char *s, src_offset_t p, unsigned g) { (void) o; (void) n; (void) w; (void) h; (void) f; (void) d; (void) s; (void) p; (void) g; return NULL; } int TexMgr_PadConditional(int s) { return s; } byte *Image_LoadImage(const char *n, int *w, int *h) { (void) n; (void) w; (void) h; return NULL; }
float V_CalcRoll(vec3_t a, vec3_t v) { (void) a; (void) v; return 0; }
// le moteur bavarde sur la sortie des erreurs, jamais sur celle où l'on répond
static void bavarder(const char *f, va_list a) { static int b = -1; if (b < 0) b = getenv("BAVARD") != NULL; if (b) vfprintf(stderr, f, a); }
#define DIRE(n) void n(const char *f, ...) { va_list a; va_start(a, f); bavarder(f, a); va_end(a); }
DIRE(Con_Printf) DIRE(Con_DPrintf) DIRE(Con_DPrintf2) DIRE(Con_Warning) DIRE(Con_DWarning) DIRE(Con_SafePrintf) DIRE(Sys_Printf)
void Sys_Error(const char *f, ...) { va_list a; va_start(a, f); vfprintf(stderr, f, a); va_end(a); fputc('\n', stderr); _exit(3); }
void Sys_Quit(void) { _exit(0); }
double Sys_DoubleTime(void) { struct timespec t; clock_gettime(CLOCK_MONOTONIC, &t); return t.tv_sec + t.tv_nsec / 1e9; }
void Sys_mkdir(const char *p) { (void) p; }
client_state_t cl; client_static_t cls; keydest_t key_dest = key_game; qboolean isDedicated = true, con_initialized, scr_disabled_for_loading; float scr_centertime_off; vec3_t r_origin, vpn, vright, vup; unsigned int d_8to24table[256]; int gl_warpimagesize = 64, net_activeconnections; double net_time; qboolean tcpipAvailable, ipxAvailable; char my_tcpip_address[NET_NAMELEN], my_ipx_address[NET_NAMELEN];
kbutton_t in_mlook;
#define REGLAGE(v, n, d) cvar_t v = {n, d, CVAR_NONE};
REGLAGE(cl_color, "_cl_color", "0") REGLAGE(cl_name, "_cl_name", "joueur") REGLAGE(cl_startdemos, "cl_startdemos", "0") REGLAGE(gl_subdivide_size, "gl_subdivide_size", "128") REGLAGE(hostname, "hostname", "nexus") REGLAGE(r_nolerp_list, "r_nolerp_list", "") REGLAGE(r_noshadow_list, "r_noshadow_list", "") REGLAGE(sys_throttle, "sys_throttle", "0")
// les fichiers : les paquets du jeu, lus seulement
sizebuf_t net_message; static FILE *ouverts[64];
int Sys_FileOpenRead(const char *p, int *h) { *h = -1; int i = 1; while (i < 64 && ouverts[i]) i++; if (i == 64) return -1; FILE *f = fopen(p, "rb"); if (!f) return -1; ouverts[i] = f; *h = i; fseek(f, 0, SEEK_END); int l = ftell(f); fseek(f, 0, SEEK_SET); return l; }
int Sys_FileOpenWrite(const char *p) { (void) p; return -1; } int Sys_FileWrite(int h, const void *d, int n) { (void) h; (void) d; (void) n; return 0; }
void Sys_FileClose(int h) { if (h > 0 && h < 64 && ouverts[h]) { fclose(ouverts[h]); ouverts[h] = NULL; } } void Sys_FileSeek(int h, int p) { fseek(ouverts[h], p, SEEK_SET); } int Sys_FileRead(int h, void *d, int n) { return fread(d, 1, n, ouverts[h]); }
