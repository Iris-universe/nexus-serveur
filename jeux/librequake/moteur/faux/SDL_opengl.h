#ifndef FAUX_GL
#define FAUX_GL
#include <stddef.h>
#ifndef APIENTRY
#define APIENTRY
#endif
#define GLAPIENTRY
#define APIENTRYP *
typedef unsigned GLenum, GLuint, GLbitfield; typedef int GLint, GLsizei; typedef float GLfloat, GLclampf; typedef double GLdouble; typedef unsigned char GLubyte, GLboolean; typedef signed char GLbyte; typedef short GLshort; typedef unsigned short GLushort; typedef char GLchar; typedef void GLvoid; typedef ptrdiff_t GLsizeiptr, GLintptr; typedef GLsizeiptr GLsizeiptrARB; typedef GLintptr GLintptrARB; typedef char GLcharARB;
typedef void (*PFNGLACTIVETEXTUREARBPROC)();
typedef void (*PFNGLATTACHSHADERPROC)();
typedef void (*PFNGLBINDBUFFERARBPROC)();
typedef void (*PFNGLBUFFERDATAARBPROC)();
typedef void (*PFNGLBUFFERSUBDATAARBPROC)();
typedef void (*PFNGLCLIENTACTIVETEXTUREARBPROC)();
typedef void (*PFNGLCOMPILESHADERPROC)();
typedef void (*PFNGLCREATEPROGRAMPROC)();
typedef void (*PFNGLCREATESHADERPROC)();
typedef void (*PFNGLDELETEBUFFERSARBPROC)();
typedef void (*PFNGLDELETEPROGRAMPROC)();
typedef void (*PFNGLDELETESHADERPROC)();
typedef void (*PFNGLDISABLEVERTEXATTRIBARRAYPROC)();
typedef void (*PFNGLENABLEVERTEXATTRIBARRAYPROC)();
typedef void (*PFNGLGENBUFFERSARBPROC)();
typedef void (*PFNGLGETATTRIBLOCATIONPROC)();
typedef void (*PFNGLGETPROGRAMINFOLOGPROC)();
typedef void (*PFNGLGETPROGRAMIVPROC)();
typedef void (*PFNGLGETSHADERINFOLOGPROC)();
typedef void (*PFNGLGETSHADERIVPROC)();
typedef void (*PFNGLGETUNIFORMLOCATIONPROC)();
typedef void (*PFNGLLINKPROGRAMPROC)();
typedef void (*PFNGLMULTITEXCOORD2FARBPROC)();
typedef void (*PFNGLSHADERSOURCEPROC)();
typedef void (*PFNGLUNIFORM1FPROC)();
typedef void (*PFNGLUNIFORM1IPROC)();
typedef void (*PFNGLUNIFORM3FPROC)();
typedef void (*PFNGLUNIFORM4FPROC)();
typedef void (*PFNGLUSEPROGRAMPROC)();
typedef void (*PFNGLVERTEXATTRIBPOINTERPROC)();
#define GL_TEXTURE0_ARB 0
#define GL_TEXTURE1_ARB 1
#define GL_TEXTURE2_ARB 2
#endif
