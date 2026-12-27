// The air as a thing with light in it (ART.md, the second rule): how far off something is, the sun's beams through
// leaves, windows and gaps in the clouds, the mist that lies in a valley in the morning, the veils of rain.
//
// It is worked out in three steps, none of which has any noise from frame to frame:
// - The ground (program/air_ground.csh): where mist can lie. A map of the land's low ground, 128 x 128 places 16 blocks
//   apart round the camera, from the ground heights the Create Galore Bridge hands over (lib/far_shadow.glsl).
// - The light (program/air_light.csh): how much sun gets to each place in the air, and how open to the sky it is. Eight
//   grids round the camera, one inside the other, 64 cells each way, the finest with cells of half a block (the 16
//   blocks round you), each next one twice as coarse (the coarsest reaches 2048 blocks). Fixed to the world: a cell is the average over its
//   own piece of the world, so a beam stands still however you move and turn, and is as soft as the cells are wide.
// - The sum (program/air_volume.csh): along 160 x 90 looks spread over the screen, 56 stretches each from the eye to
//   4096 blocks, what the air adds and what the mist hides up to there. Each stretch reads the grid whose cells are
//   about as wide as itself, so nothing falls between two looks and nothing crawls.
// Then every pixel reads the sum at its own direction and distance (air_seen), whatever it shows: land, Distant
// Horizons' land, water, a particle. So there is no seam anywhere, and the sky takes the shade of clouds too.
//
// colortex12  the light grids (written as colorimg12): rgb how much of the sun gets there, tinted by glass, a how
//             open to the sky it is
// colortex13  the sum: a tile of 160 x 90 per stretch, rgb what the air adds, a what gets through the mist; the tile
//             after them is for the sky behind it all; above the tiles the ground map
/*
const int colortex12Format = RGBA8;
const int colortex13Format = RGBA16F;
const bool colortex12Clear = false;
const bool colortex13Clear = false;
*/

#if !defined LIB_AIR
#define LIB_AIR

#include "/lib/settings.glsl"
#include "/lib/common.glsl"
#include "/lib/view.glsl"

// --- The light grids -------------------------------------------------------------------------------------------------

const int air_levels = 8;
const int air_side = 64;                     // cells across a grid, each way
const int air_tile = air_side + 1;           // a layer of it in the image, its first row and column again at its end
const ivec2 air_grid_size = ivec2(2080, 1040);

// The width of a grid's cells (blocks).
float air_cell(int level) {
    return 0.5 * float(1 << level);
}

// The cell a camera is in, and where in it (0..1): in whole half blocks first, so it stays exact far from the world's
// origin.
void air_camera(ivec3 cam_int, vec3 cam_fract, int level, out ivec3 cell, out vec3 part) {
    vec3 twice = cam_fract * 2.0;
    ivec3 halves = cam_int * 2 + ivec3(floor(twice));
    cell = halves >> level;
    part = (vec3(halves - (cell << level)) + fract(twice)) / float(1 << level);
}

// Where a cell is kept: its place in the world modulo the grid's size, layer by layer (y).
ivec2 air_origin(int level, int layer) {
    return ivec2(level & 3, level >> 2) * (air_tile * 8) + ivec2(layer & 7, layer >> 3) * air_tile;
}

#if defined AIR_LIGHT_READ
uniform sampler2D colortex12;

vec4 air_light_level(vec3 scene_pos, int level) {
    ivec3 cam;
    vec3 part;
    air_camera(cameraPositionInt, cameraPositionFract, level, cam, part);
    vec3 c = clamp(scene_pos / air_cell(level) + part - 0.5, vec3(-32.0), vec3(30.99));
    ivec3 base = ivec3(floor(c));
    vec3 f = c - vec3(base);
    ivec3 slot = (cam + base) & (air_side - 1);
    vec2 at = vec2(slot.xz) + 0.5 + f.xz;
    vec4 low = textureLod(colortex12, (vec2(air_origin(level, slot.y)) + at) / vec2(air_grid_size), 0.0);
    vec4 high = textureLod(colortex12, (vec2(air_origin(level, (slot.y + 1) & (air_side - 1))) + at) / vec2(air_grid_size), 0.0);
    return mix(low, high, f.y);
}

// The light at a point (scene space), averaged over about width blocks: from the finest grid that reaches there and
// whose cells are that wide, easing from one grid to the next.
vec4 air_light(vec3 scene_pos, float width) {
    float reach = max3(abs(scene_pos));
    float x = clamp(max(log2(max(reach, 1e-3) / 14.5) + 1.0, log2(max(width, 1e-3)) + 0.5), 0.0, float(air_levels - 1));
    int level = int(x);
    float next = smoothstep(0.7, 1.0, x - float(level));
    vec4 light = air_light_level(scene_pos, level);
    if (next > 0.0 && level < air_levels - 1) {
        light = mix(light, air_light_level(scene_pos, level + 1), next);
    }
    return light;
}
#endif

// --- The ground map --------------------------------------------------------------------------------------------------

const int air_map_side = 128;   // places across it
const float air_map_cell = 16.0; // blocks
const ivec2 air_heights_at = ivec2(0, 972);  // in colortex13: each place's own mean and lowest height
const ivec2 air_map_at = ivec2(136, 972);    // and the map: where mist lies
const ivec2 air_tops_at = ivec2(272, 972);   // and how high it can stand round each place, whatever its noise does

// Which place a slot's heights are of (its number divided by 128, small enough to keep exactly). Never 0: that is what an
// image holds that nothing was written to yet.
vec2 place_mark(ivec2 place) {
    return vec2(((place >> 7) & 1023) + 1);
}

// --- The sum ---------------------------------------------------------------------------------------------------------

const ivec2 air_looks = ivec2(160, 90);
const int air_stretches = 56;
const ivec2 air_sum_size = ivec2(1536, 1104);
const float air_first = 4.0;              // the stretches grow from half a block ...
const float air_grow = 0.1238004;         // ... by an eighth each, to 4096 blocks

// Where a stretch starts (blocks from the eye).
float air_start(float stretch) {
    return air_first * (exp(stretch * air_grow) - 1.0);
}

ivec2 air_sum_tile(int stretch) {
    return ivec2(stretch & 7, stretch >> 3) * air_looks;
}

#if defined AIR_SUM_READ
uniform sampler2D colortex13;

vec4 air_sum_at(vec2 uv, int stretch) {
    vec2 at = clamp(uv * vec2(air_looks), vec2(0.5), vec2(air_looks) - 0.5);
    return textureLod(colortex13, (vec2(air_sum_tile(stretch)) + at) / vec2(air_sum_size), 0.0);
}

// The air up to dist blocks off, at a place on the screen (0..1, without the upscaler's jitter): rgb what it adds, a
// what gets through its mist.
vec4 air_seen(vec2 uv, float dist) {
    float k = log(dist / air_first + 1.0) / air_grow;
    int i = clamp(int(k), 0, air_stretches - 1);
    float t0 = air_start(float(i));
    float t1 = air_start(float(i + 1));
    vec4 before = i == 0 ? vec4(0.0, 0.0, 0.0, 1.0) : air_sum_at(uv, i - 1);
    return mix(before, air_sum_at(uv, i), clamp((dist - t0) / (t1 - t0), 0.0, 1.0));
}

// The air in front of the sky, whose own colour is dry sunlit air all the way: rgb what mist, rain and gold add to it, a
// what is left of it (through the mist, and with the shade of clouds and hills on the air).
vec4 air_before_sky(vec2 uv) {
    return air_sum_at(uv, air_stretches);
}
#endif

#endif
