// The pack's options (Iris lists them on its screens from shaders.properties) and what follows from them. An option is
// here because somebody would want it: a matter of taste, or a speed the presets (Performance, Balanced, Beauty) set.
// What is simply right is a plain number, and the switches no screen lists are there to try a frame without a part.

#if !defined LIB_SETTINGS
#define LIB_SETTINGS

// The render resolution, DLSS, FSR and frame generation are set on the Create Galore Bridge's Upscaling & Display
// screen, not here (see create_galore_dlss.properties): the pack sizes everything from taau_render_scale.

// --- Sun shadows -----------------------------------------------------------------------------------------------------

// The map reaches 96 blocks and no further by default: past it the ground's own heights shade the land
// (lib/far_shadow.glsl), the world is drawn a second time over little more than half the ground that 128 blocks take,
// and what it draws is a third sharper.
const int shadowMapResolution = 2048; // [1024 2048 3072 4096]
const float shadowDistance = 96.0; // [64.0 96.0 128.0 192.0]
const float shadowDistanceRenderMul = 1.0;
// Mobs only to a third of it, 34 blocks: every one is drawn a second time by the processor, which is what holds a busy
// base back, and a cow's shadow further off is a few pixels.
const float entityShadowDistanceMul = 0.35; // [0.2 0.25 0.35 0.5 0.75 1.0]
const float sunPathRotation = -20.0; // [-40.0 -30.0 -20.0 -10.0 0.0 10.0 20.0 30.0 40.0]
const bool shadowHardwareFiltering = true;
#define SHADOW_SOFTNESS 1.0 // [0.0 0.5 1.0 1.5 2.0 3.0]
#define SHADOW_ENTITIES
#define SHADOW_BLOCK_ENTITIES
#define SHADOW_MACHINES // Create's machines and contraptions (see colorwheel.properties)
// What casts shadows is up to shaders.properties and colorwheel.properties; Iris lists a switch in the menus only when
// some #ifdef or #ifndef names it, hence these.
#ifdef SHADOW_ENTITIES
#endif
#ifdef SHADOW_BLOCK_ENTITIES
#endif
#ifdef SHADOW_MACHINES
#endif

// --- The voxel copy of the world -------------------------------------------------------------------------------------

// The box of blocks around you that the block light and the bounce light see, one cell per block (the Create Galore
// Bridge keeps it, see lib/world.glsl): 0 is 96 x 64 x 96 blocks, 1 is 128 x 96 x 128.
#define VOXEL_BOX 1 // [0 1]

// The sizes, and the work groups of 8 x 8 x 8 cells the passes over the box take, as plain numbers (Iris reads
// workGroups without working anything out).
#if VOXEL_BOX == 0
#define VOX_X 96
#define VOX_Y 64
#define VOX_GROUPS_X 12
#define VOX_GROUPS_Y 8
#else
#define VOX_X 128
#define VOX_Y 96
#define VOX_GROUPS_X 16
#define VOX_GROUPS_Y 12
#endif
const ivec3 vox_size = ivec3(VOX_X, VOX_Y, VOX_X);
const ivec3 vox_tiles = vox_size / 8;

// --- Block light -----------------------------------------------------------------------------------------------------

// How far the strongest light (level 31) reaches, in blocks; a torch (level 20) reaches about two thirds as far.
#define BLOCK_LIGHT_REACH 30.0
#define BLOCK_LIGHT_STRENGTH 1.0 // [0.5 0.75 1.0 1.25 1.5 2.0]
#define LIGHT_SATURATION 1.0 // [0.5 0.75 1.0 1.25 1.5]
#define PIXEL_LIGHT
// One traced light sample per this many pixels each way (it takes turns over the pixels it stands for).
#define PIXEL_LIGHT_SCALE 3 // [2 3 4]
#define PIXEL_LIGHT_TRACES 32
#define HAND_LIGHT
#define LIGHT_SPECULAR

// --- Bounce light and occlusion --------------------------------------------------------------------------------------

#define GI
#define GI_RAYS 7 // [3 7 13]
#define GI_STRENGTH 1.0 // [0.5 0.75 1.0 1.25 1.5 2.0]
#define SSAO
#define AO_STRENGTH 1.0 // [0.0 0.5 0.75 1.0 1.25 1.5]

// --- Surfaces --------------------------------------------------------------------------------------------------------

// How deep the relief read off the textures is (lib/surface.glsl); 0 for flat blocks.
#define RELIEF_STRENGTH 1.0 // [0.0 0.5 0.75 1.0 1.25 1.5 2.0]
// Rain wets the ground: it darkens and shines, and puddles stand in its hollows.
#define WET_GROUND
#ifdef WET_GROUND
#endif
// The sky and the world mirrored in polished floors, metal and wet ground (program/surface_reflect.csh).
#define SURFACE_REFLECTIONS
#ifdef SURFACE_REFLECTIONS
#endif

// --- Look ------------------------------------------------------------------------------------------------------------

// The exposure is fixed: the image never brightens in a cave or dims in the sun by itself. The light levels carry
// day, night and caves. This shifts it, in stops.
#define EXPOSURE 0.0 // [-2.0 -1.5 -1.0 -0.5 0.0 0.5 1.0 1.5 2.0]
#define BLOOM_STRENGTH 1.0 // [0.0 0.5 0.75 1.0 1.25 1.5 2.0]
#define LIGHT_FOG 1.0 // [0.0 0.5 0.75 1.0 1.5 2.0]
#define SATURATION 1.0 // [0.8 0.9 1.0 1.1 1.2 1.3]
#define NIGHT_BRIGHTNESS 1.0 // [0.5 0.75 1.0 1.5 2.0]
#define CAVE_BRIGHTNESS 1.0 // [0.0 0.5 1.0 1.5 2.0 3.0]
// --- Sky -------------------------------------------------------------------------------------------------------------

// Heaped clouds drawn as a volume, lit by the sun and the sky (lib/clouds.glsl). Off: Minecraft's own clouds, lit by
// the pack (the game's Clouds setting turns those off).
#define REAL_CLOUDS
// Where their bases gather (Y): they spread from 15 under it to 20 over it, every choice above Pollution of the Realms'
// smog (Y 189-192).
#define CLOUD_HEIGHT 230 // [215 230 250 280 320]
// How much of the sky they cover on a fair day (rain closes it up).
#define CLOUD_AMOUNT 1.0 // [0.5 0.75 1.0 1.25 1.5]
// How finely each look steps through the clouds: more keeps their edges and the far ones crisper.
#define CLOUD_STEPS 24 // [16 24 32 48]
// How fast the wind carries the clouds, in blocks a second (0: they stay still).
#define CLOUD_SPEED 1.0 // [0.0 0.5 1.0 1.5 2.0]
// Clouds' shadows drifting over the land.
#define CLOUD_SHADOWS
// With the Winds & Weather mod, the clouds follow its weather regions (lib/weather.glsl): fair where it is fair, a
// closed sky over its fronts and storms. Off, or without the mod: the pack's own weather.
#define MOD_WEATHER
#ifdef MOD_WEATHER
#endif
// How big the moon looks, against Minecraft's own moon.
#define MOON_SIZE 2.0 // [1.0 1.5 2.0 2.5 3.0]

// How fast Minecraft's smoothed sky light at the camera (eyeBrightnessSmooth: under a roof or out in the open)
// follows you, in seconds to halfway.
const float eyeBrightnessHalflife = 5.0;

// --- Water -----------------------------------------------------------------------------------------------------------

// What water reflects (program/water_reflect.csh), one look per pixel: 0 the sky only; 1 what is on screen, then the
// sky; 2 the world itself, traced through the block copy with its blocks' textures (the same from wherever you look,
// and what is off screen too); 3 the same, reaching further.
#define WATER_QUALITY 2 // [0 1 2 3]
// How strong the waves are (1 as tuned; 0 still water).
#define WATER_WAVES 1.0 // [0.0 0.25 0.5 0.75 1.0 1.25 1.5 2.0]
// What lies under the water is bent by its waves (read from a copy of the lit scene, program/deferred_light.fsh).
#define WATER_REFRACTION
// Raindrops make rings on open water where it rains.
#define RAIN_RINGS
// The waves focus the sunlight into bright moving lines on what lies under the water (program/shadow.fsh).
#define CAUSTICS
// How bright the sun's shafts in the water around you are (program/water_shafts.csh); 0 for none.
#define SHAFT_STRENGTH 3.0 // [0.0 1.0 2.0 3.0 4.0 6.0]

// --- Debug -----------------------------------------------------------------------------------------------------------

// 0 off. 1 albedo, 2 normals, 3 sun shadow, 4 block light (per block), 5 block light (per pixel), 6 bounce light,
// 7 the voxel copy (what a ray from the camera hits first), 8 ambient occlusion, 9 the light layers side by side (see
// deferred_light.fsh), 10 the water's own (see shade_water in gbuffers.fsh).
#define DEBUG_VIEW 0 // [0 1 2 3 4 5 6 7 8 9 10]
// A small square at the middle of the left edge for about two seconds whenever a pass caught a value that is
// infinite or not a number (see lib/bad_frame.glsl): its colour says where.
#define BAD_FRAME_MARK
// DLSS and FSR get the surface behind a particle (its depth and motion) instead of the particle's own (see
// program/dlss.fsh): off to compare, for the rising torch smoke that looked like a piece of glass.
#define PARTICLES_SHOW_BACKGROUND

// --- What follows ----------------------------------------------------------------------------------------------------

#if defined WORLD_NETHER || defined WORLD_END
#define NO_SKY_LIGHT
#endif
#if !defined NO_SKY_LIGHT
#define SUNLIGHT
#endif
// Iris takes a bare #define as an on/off option only where some file tests it with #ifdef or #ifndef.
#ifdef REAL_CLOUDS
#if defined SUNLIGHT
#define VOLUME_CLOUDS
#endif
#endif

#endif
