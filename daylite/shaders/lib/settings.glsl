// Daylite's options (Iris lists them on its screens from shaders.properties) and what follows from them. The four levels
// (Low, Medium, High, Ultra: the profiles in shaders.properties) each set the options of the first part; the rest is a
// matter of taste. As the file stands it is Medium. Every option of the first part has to work with any value of the others.
//
// The files shared with Vector (daylite/shared.py) read the names they know from here, so those keep Vector's names.

#if !defined LIB_SETTINGS
#define LIB_SETTINGS

// The render resolution, DLSS, FSR and frame generation are set on the Create Galore Bridge's Upscaling & Display
// screen, not here (see create_galore_dlss.properties): the pack sizes everything from taau_render_scale.

// --- What the levels set ---------------------------------------------------------------------------------------------

// The sun's shadows from a shadow map. Off (Low), the ground's own heights shade the land (lib/far_shadow.glsl), and
// near by Minecraft's sky light says what lies under a roof or a tree: the world is never drawn a second time.
#define SUN_SHADOWS
#ifdef SUN_SHADOWS
#endif
const int shadowMapResolution = 1024; // [1024 1536 2048 3072]
const float shadowDistance = 64.0; // [48.0 64.0 80.0 96.0 128.0]
#define SHADOW_TAPS 5 // [5 9]
// What casts shadows besides the blocks. The game draws each of these a second time for the map, every frame, and that costs
// the processor rather than the card. People and animals the map leaves out cast a plainer shade (lib/body_shade.glsl).
//#define SHADOW_MOBS // people, animals and items (you always do)
#ifdef SHADOW_MOBS
#endif
const float entityShadowDistanceMul = 0.3; // [0.2 0.3 0.4 0.5 0.75 1.0] how far off they do, as a part of shadowDistance
#define SHADOW_MACHINES // Create's machines and contraptions (see colorwheel.properties)
#ifdef SHADOW_MACHINES
#endif

// The light in the shade near you, from a small grid that knows what lies round each place (lib/surroundings.glsl): 0 none,
// Minecraft's sky light alone, 1 the grid, 2 the same, which follows changes twice as fast.
#define SHADE_QUALITY 2 // [0 1 2]

// How finely corners darken: 0 Minecraft's own smooth lighting, 1 the depth buffer at half the size, 2 finer.
#define AO_QUALITY 1 // [0 1 2]

// The clouds: the same shapes and light on every level. 0 to 3 is how surely a look finds their outline; from 2 on the heaps
// close by are finer and each lies in the shade of the next.
#define CLOUD_QUALITY 1 // [0 1 2 3]

// The water: 0 it mirrors the sky and is laid over what is under it; 1 it bends what is under it; 2 it mirrors what is
// on the screen too; 3 the same, finer and further.
#define WATER_QUALITY 1 // [0 1 2 3]

// What the blocks are made of: 0 their colours, and the shine of metal; 1 gloss and wetness; 2 relief and puddles as well.
#define SURFACE_DETAIL 1 // [0 1 2]
// Every shiny surface mirrors what is on the screen (without it only puddles and the like do; the rest mirror the sky).
//#define SURFACE_REFLECTIONS
#ifdef SURFACE_REFLECTIONS
#endif

// The air: 0 the haze of distance; 1 mist in the low ground too; 2 the sun's beams in it.
#define AIR_QUALITY 1 // [0 1 2]

// Lamps give coloured light that spreads round them and through each other (lib/colored_light.glsl). It runs round
// corners softly and knows walls, but no shapes: a fence casts nothing. Off, Minecraft's own light in a lamp's amber.
//#define COLORED_LIGHT
#ifdef COLORED_LIGHT
#endif

// The nearest lamps throw shadows, of whole blocks and of their shapes (lib/lamp_shadow.glsl). Needs COLORED_LIGHT.
//#define LAMP_SHADOWS
#ifdef LAMP_SHADOWS
#endif

// How far off plants still bend (blocks).
#define SWAY_REACH 96.0 // [48.0 96.0 160.0]

// --- Light -----------------------------------------------------------------------------------------------------------

const float sunPathRotation = -20.0; // [-40.0 -30.0 -20.0 -10.0 0.0 10.0 20.0 30.0 40.0]
const float shadowDistanceRenderMul = 1.0;
const bool shadowHardwareFiltering = true;
#define BLOCK_LIGHT_REACH 30.0
#define BLOCK_LIGHT_STRENGTH 1.0 // [0.5 0.75 1.0 1.25 1.5 2.0]
#define LIGHT_SATURATION 1.0 // [0.5 0.75 1.0 1.25 1.5]
#define HAND_LIGHT
#ifdef HAND_LIGHT
#endif
#define AO_STRENGTH 1.0 // [0.0 0.5 0.75 1.0 1.25 1.5]

// --- Look ------------------------------------------------------------------------------------------------------------

#define EXPOSURE 0.0 // [-2.0 -1.5 -1.0 -0.5 0.0 0.5 1.0 1.5 2.0]
#define BLOOM_STRENGTH 1.0 // [0.0 0.5 0.75 1.0 1.25 1.5 2.0]
#define LIGHT_FOG 1.0 // [0.0 0.5 0.75 1.0 1.5 2.0]
#define SATURATION 1.0 // [0.8 0.9 1.0 1.1 1.2 1.3]
#define NIGHT_BRIGHTNESS 1.0 // [0.5 0.75 1.0 1.5 2.0]
#define CAVE_BRIGHTNESS 1.0 // [0.0 0.5 1.0 1.5 2.0 3.0]
#define RELIEF_STRENGTH 1.0 // [0.0 0.5 0.75 1.0 1.25 1.5 2.0]
#define WET_GROUND
#ifdef WET_GROUND
#endif

// --- Sky -------------------------------------------------------------------------------------------------------------

#define REAL_CLOUDS
#define CLOUD_HEIGHT 230 // [215 230 250 280 320]
#define CLOUD_AMOUNT 1.0 // [0.5 0.75 1.0 1.25 1.5]
#define CLOUD_SPEED 1.0 // [0.0 0.5 1.0 1.5 2.0]
#define CLOUD_SHADOWS
#define MOD_WEATHER
#ifdef MOD_WEATHER
#endif
#define MOON_SIZE 2.0 // [1.0 1.5 2.0 2.5 3.0]
const float eyeBrightnessHalflife = 5.0;

// --- Water -----------------------------------------------------------------------------------------------------------

#define WATER_WAVES 1.0 // [0.0 0.25 0.5 0.75 1.0 1.25 1.5 2.0]
// The sun's shafts under water; without a shadow map there are none, and the water's own light makes up for them
// (lib/water.glsl).
#ifdef SUN_SHADOWS
#define SHAFT_STRENGTH 3.0
#else
#define SHAFT_STRENGTH 0.0
#endif
#define RAIN_RINGS

// --- Debug -----------------------------------------------------------------------------------------------------------

// 0 off, 1 albedo, 2 normals, 3 how much sun gets there, 4 the lamps' light, 5 shade in the corners, 6 the sky's light,
// 7 Minecraft's own light levels, 8 the bounce light, 9 how much of what lies round a place is in the sun.
#define DEBUG_VIEW 0 // [0 1 2 3 4 5 6 7 8 9]
#define BAD_FRAME_MARK

// --- What follows ----------------------------------------------------------------------------------------------------

#if defined WORLD_NETHER || defined WORLD_END
#define NO_SKY_LIGHT
#endif
#if !defined NO_SKY_LIGHT
#define SUNLIGHT
#endif
#ifdef REAL_CLOUDS
#if defined SUNLIGHT
#define VOLUME_CLOUDS
#endif
#endif
// Where there is a sun (or the End's light) and its shadow map is drawn.
#ifdef SUN_SHADOWS
#if !defined WORLD_NETHER
#define SHADOW_MAP
#endif
#endif
#if WATER_QUALITY >= 1
#define WATER_REFRACTION
#endif
// The lit scene is kept in colortex5: for what lies under the water, and for what shiny things mirror (lib/mirror.glsl).
#if defined WATER_REFRACTION || SURFACE_DETAIL >= 2
#define SCENE_KEPT
#endif
#ifdef SURFACE_REFLECTIONS
#if !defined SCENE_KEPT
#define SCENE_KEPT
#endif
#endif

// The Bridge's copy of the blocks round you (lib/world.glsl), only as big as something here needs it: for coloured light and
// the shade 96 x 64 x 96 blocks; else 16 each way, which the plants and your feet in water read. The Bridge fills its other
// maps (the air your machines push, the far heights, the weather) only for a pack that has one at all.
#if defined COLORED_LIGHT || SHADE_QUALITY >= 1
#define VOX_X 96
#define VOX_Y 64
#else
#define VOX_X 16
#define VOX_Y 16
#endif

#endif
