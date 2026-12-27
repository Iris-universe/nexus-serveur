// Ni écran ni son : seulement les types que les en-têtes du moteur attendent.
#ifndef FAUX_SDL
#define FAUX_SDL
#include <stdint.h>
typedef uint8_t Uint8; typedef uint16_t Uint16; typedef uint32_t Uint32; typedef int32_t Sint32; typedef int16_t Sint16;
#define SDL_LIL_ENDIAN 1234
#define SDL_BIG_ENDIAN 4321
#define SDL_BYTEORDER SDL_LIL_ENDIAN
#define SDL_VERSION_ATLEAST(a,b,c) 1
#endif
