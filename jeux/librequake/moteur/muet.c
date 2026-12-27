// SPDX-License-Identifier: GPL-2.0-or-later
// Les fonctions d'écran, de son, de clavier et de réseau que QuakeSpasm appelle sans rien en attendre. Pas d'en-têtes exprès : elles acceptent tout.
#define RIEN(f) void f() {}
#define ZERO(f) int f() { return 0; }
RIEN(BGM_Init) RIEN(BGM_Shutdown) RIEN(BGM_Update) RIEN(CDAudio_Shutdown) RIEN(CDAudio_Update) RIEN(CL_ClearSignons) RIEN(CL_DecayLights) RIEN(CL_Disconnect) RIEN(CL_Disconnect_f) RIEN(CL_Init) RIEN(CL_NextDemo) RIEN(CL_RunParticles) RIEN(CL_SendCmd) RIEN(CL_StopPlayback)
RIEN(Chase_Init) RIEN(Con_Init) RIEN(D_FlushCaches) RIEN(Draw_Init) RIEN(GLMesh_DeleteVertexBuffers) RIEN(GL_GenerateMipmap) RIEN(GL_SubdivideSurface) RIEN(History_Shutdown) RIEN(IN_Activate) RIEN(IN_Commands) RIEN(IN_Init) RIEN(IN_Shutdown) RIEN(IN_UpdateInputMode)
RIEN(Key_Init) RIEN(Key_UpdateForDest) RIEN(Key_WriteBindings) RIEN(M_Init) RIEN(M_Menu_Quit_f) RIEN(NET_Close) RIEN(NET_Init) RIEN(NET_Poll) RIEN(NET_Shutdown) RIEN(R_Init) RIEN(SCR_BeginLoadingPlaque) RIEN(SCR_EndLoadingPlaque) RIEN(SCR_Init) RIEN(SCR_UpdateScreen)
RIEN(VID_Lock) RIEN(TexMgr_NewGame) RIEN(Draw_NewGame) RIEN(R_NewGame) RIEN(S_Init) RIEN(S_Shutdown) RIEN(S_Update) RIEN(Sbar_Init) RIEN(Sky_ClearAll) RIEN(Sky_LoadTexture) RIEN(Sky_LoadTextureQ64) RIEN(TexMgr_FreeTexturesForOwner) RIEN(TexMgr_Init) RIEN(VID_Init) RIEN(VID_Shutdown) RIEN(V_Init) RIEN(LOG_Init) RIEN(LOG_Close) RIEN(Sys_SendKeyEvents) RIEN(GL_MakeAliasModelDisplayLists)
ZERO(CDAudio_Init) ZERO(CL_ReadFromServer) ZERO(NET_CanSendMessage) ZERO(NET_GetMessage) ZERO(NET_SendMessage) ZERO(NET_SendUnreliableMessage) ZERO(NET_SendToAll) ZERO(Sys_FileType)
