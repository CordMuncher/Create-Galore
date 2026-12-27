// What each world program draws, from the PROGRAM_ define its gbuffers_* file sets, and how the pack lights it. Shared by
// gbuffers.vsh and gbuffers.fsh.

#if !defined PROGRAM_KIND
#define PROGRAM_KIND

#include "/lib/settings.glsl"

// Iris's entity vertex format (mobs, block entities, held items): the Bridge's cg_prev_pos and the hurt flash.
#if defined PROGRAM_ENTITIES || defined PROGRAM_BLOCK || defined PROGRAM_SPIDEREYES
#define ENTITY_FORMAT
#elif defined PROGRAM_HAND || defined PROGRAM_HAND_WATER
#define ENTITY_FORMAT
#endif

#if defined PROGRAM_HAND || defined PROGRAM_HAND_WATER
#define HAND
#endif

#if !defined PROGRAM_BASIC && !defined PROGRAM_SKYBASIC && !defined PROGRAM_LIGHTNING
#define TEXTURED
#endif

// Things that move by themselves work out their own motion for DLSS; what stands still leaves it to the camera's
// (program/dlss.fsh), and what only adds light leaves the motion under it alone.
#if defined PROGRAM_TERRAIN || defined PROGRAM_WATER || (defined ENTITY_FORMAT && !defined PROGRAM_SPIDEREYES) || defined COLORWHEEL
#define OWN_MOTION
#endif

// - LIT_GBUFFER: a surface for the lighting pass (terrain, mobs, block entities, the hand, Create's machines).
// - LIT_FORWARD: drawn after it, over the lit scene, and lit by its own program (water and glass, particles, rain).
// - LIT_GLOW: only adds light (glowing eyes, the enchantment glint, lightning, beacon beams).
// - LIT_SKY: Minecraft's sky, which the lighting pass draws instead.
// - LIT_LINES: thin untextured things (the block outline, leads), laid over the surface's colour in the G-buffer and over
//   the lit scene; whichever comes too early is drawn over.
// - LIT_CRACKS: the block breaking cracks, over the surface's colour.
#if defined PROGRAM_SKYBASIC || defined PROGRAM_SKYTEXTURED
#define LIT_SKY
#elif defined PROGRAM_BASIC
#define LIT_LINES
#elif defined PROGRAM_WATER || defined PROGRAM_HAND_WATER || defined PROGRAM_WEATHER || defined PROGRAM_CLOUDS
#define LIT_FORWARD
#elif defined PROGRAM_PARTICLES || defined PROGRAM_TEXTURED || defined PROGRAM_TEXTURED_LIT
#define LIT_FORWARD
#elif defined PROGRAM_CLRWL_TRANSLUCENT
#define LIT_FORWARD
#elif defined PROGRAM_SPIDEREYES || defined PROGRAM_ARMOR_GLINT || defined PROGRAM_LIGHTNING || defined PROGRAM_BEACONBEAM
#define LIT_GLOW
#elif defined PROGRAM_CLRWL_GLINT || defined PROGRAM_CLRWL_ADDITIVE || defined PROGRAM_CLRWL_LIGHTNING
#define LIT_GLOW
#elif defined PROGRAM_DAMAGEDBLOCK || defined PROGRAM_CLRWL_DAMAGEDBLOCK
#define LIT_CRACKS
#else
#define LIT_GBUFFER
#endif

// The Bridge rewrites this exact line, in both stages, with what it knows of the vanilla shader a draw replaces.
const int cg_key_flags = 0;

#endif
