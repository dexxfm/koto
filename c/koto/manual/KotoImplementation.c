// miniaudio's implementation, with the Ogg Vorbis decoder it takes from outside: stb_vorbis, which its own repository
// carries. miniaudio uses what is declared before its implementation; the decoder's own comes after, as its short names
// would get into miniaudio's.
#define STB_VORBIS_HEADER_ONLY
#include "extras/stb_vorbis.c"

#define MINIAUDIO_IMPLEMENTATION
#include "miniaudio.h"

#undef STB_VORBIS_HEADER_ONLY
#include "extras/stb_vorbis.c"
