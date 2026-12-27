// Wakes: the ripples that spread from what moves through the water's surface near you (you, other players, mobs,
// boats, Sable's ships; the Create Galore Bridge lists them, see program/wakes.csh), and the foam they leave. Two
// fields round you, both fixed to the world: each cell keeps its place in the world as you move (the slots wrap
// around), so a wake stays where it was made. Both live in cg_data_img's rows past the light tables (lib/data.glsl).
// - The near one, 64 blocks across, 8 cells a block: the fine ripples of anything that moves. Two height fields whose
//   ripples run at two speeds (real water's longer waves outrun its shorter ones), so what moves leaves a V behind it
//   however fast it goes. Two copies (last frame's is read, this frame's written) of each cell's heights (blocks, a
//   field in each half of a word) and then of how fast they rise (blocks a second), then the slope of the surface both
//   give there, which the water's forward pass reads.
// - The wide one, 256 blocks across, 2 cells a block: the big waves boats and ships throw, and all the foam. Two
//   copies of each cell's height and how fast it rises (the halves of one word), then its foam (0..1), then what the
//   water reads: the slope there and the foam in one word.
// With nothing moving through the water for a while both fields lie flat, and neither is worked out nor read.

#if !defined LIB_WAKES
#define LIB_WAKES

#include "/lib/view.glsl"
#include "/lib/data.glsl"

const int wake_side = 512;          // cells a side (a power of two: the slots wrap with a mask)
const int wake_per_block = 8;
const int wake_reach = 32;          // blocks from your block to the field's edge
const uint data_wake_base = 1552u * 4096u;
const uint data_wake_cells = 512u * 512u;
const uint data_wake_slope = data_wake_base + 4u * data_wake_cells;

const int wide_side = 512;          // the wide field's cells a side
const int wide_per_block = 2;
const int wide_reach = 128;         // blocks from your block to its edge
const uint data_wide_base = 1889u * 4096u;
const uint data_wide_foam = data_wide_base + 2u * data_wake_cells;
const uint data_wide_seen = data_wide_base + 3u * data_wake_cells;
const uint data_wake_idle = 2145u * 4096u; // seconds since anything last moved through the water (a float's bits)
const float wake_rest = 45.0;       // after that many both fields are flat (the last second of it clears them)

// How long nothing has moved through the water; 0 where the word can't be that (fresh image memory).
float wake_idle() {
    float t = uintBitsToFloat(data_load(data_wake_idle));
    return t >= 0.0 && t <= 1e4 ? t : 0.0;
}

// Where a copy of the heights (rates false) or of how fast they rise (rates true) starts.
uint wake_state_base(int copy, bool rates) {
    return data_wake_base + (uint(copy & 1) * 2u + (rates ? 1u : 0u)) * data_wake_cells;
}

// The field's low corner (cells, world) for a camera block.
ivec2 wake_window_lo(ivec3 camera_block) {
    return (camera_block.xz - wake_reach) * wake_per_block;
}

bool wake_in_window(ivec2 cell, ivec2 lo) {
    ivec2 c = cell - lo;
    return all(greaterThanEqual(c, ivec2(0))) && all(lessThan(c, ivec2(wake_side)));
}

uint wake_word(uint base, ivec2 cell) {
    ivec2 slot = cell & (wake_side - 1);
    return base + uint(slot.y * wake_side + slot.x);
}

// A pair of halves as read back, or nothing where it isn't a number (nothing clears the image when the pack loads, so
// the fields can start on whatever was in that memory) or has run away.
vec2 wake_sane(vec2 x) {
    return mix(vec2(0.0), x, lessThan(abs(x), vec2(16.0)));
}

ivec2 wide_window_lo(ivec3 camera_block) {
    return (camera_block.xz - wide_reach) * wide_per_block;
}

bool wide_in_window(ivec2 cell, ivec2 lo) {
    ivec2 c = cell - lo;
    return all(greaterThanEqual(c, ivec2(0))) && all(lessThan(c, ivec2(wide_side)));
}

uint wide_state_base(int copy) {
    return data_wide_base + uint(copy & 1) * data_wake_cells;
}

// What the water reads of a wide cell: its slope (up to 2 either way, 11 bits each) and its foam (0..1, 10 bits).
uint wide_pack(vec2 slope, float foam) {
    uvec2 q = uvec2(clamp(slope / 4.0 + 0.5, 0.0, 1.0) * 2046.0 + 0.5);
    return q.x | q.y << 11 | uint(clamp(foam, 0.0, 1.0) * 1023.0 + 0.5) << 22;
}

vec3 wide_unpack(uint w) {
    if (w == 0u) {
        return vec3(0.0); // never written (flat water is not 0)
    }
    return vec3((vec2(w & 2047u, (w >> 11) & 2047u) / 2046.0 - 0.5) * 4.0, float(w >> 22) / 1023.0);
}

// The wide field at a point (scene space): the slope of its waves (xy) and how much of the surface is foam (z),
// blended between the four nearest cells, fading out over the last blocks before its edge.
vec3 wide_wake(vec3 scene_pos) {
    vec2 at = (cameraPositionFract.xz + scene_pos.xz) * float(wide_per_block) - 0.5;
    ivec2 corner = cameraPositionInt.xz * wide_per_block + ivec2(floor(at));
    vec2 f = fract(at);
    ivec2 lo = wide_window_lo(cameraPositionInt);
    if (!wide_in_window(corner, lo) || !wide_in_window(corner + 1, lo)) {
        return vec3(0.0);
    }
    vec3 a = wide_unpack(data_load(wake_word(data_wide_seen, corner)));
    vec3 b = wide_unpack(data_load(wake_word(data_wide_seen, corner + ivec2(1, 0))));
    vec3 c = wide_unpack(data_load(wake_word(data_wide_seen, corner + ivec2(0, 1))));
    vec3 d = wide_unpack(data_load(wake_word(data_wide_seen, corner + ivec2(1, 1))));
    // Eased between the cells, so the foam's edges are round, not diamonds.
    f = f * f * (3.0 - 2.0 * f);
    vec2 out_there = abs(scene_pos.xz) / float(wide_reach);
    return mix(mix(a, b, f.x), mix(c, d, f.x), f.y) * (1.0 - smoothstep(0.85, 0.98, max(out_there.x, out_there.y)));
}

// The slope of the water's surface the near field gives at a point (scene space): blended between the four nearest
// cells.
vec2 wake_slope(vec3 scene_pos) {
    vec2 at = (cameraPositionFract.xz + scene_pos.xz) * float(wake_per_block) - 0.5;
    ivec2 corner = cameraPositionInt.xz * wake_per_block + ivec2(floor(at));
    vec2 f = fract(at);
    ivec2 lo = wake_window_lo(cameraPositionInt);
    if (!wake_in_window(corner, lo) || !wake_in_window(corner + 1, lo)) {
        return vec2(0.0);
    }
    vec2 a = unpackHalf2x16(data_load(wake_word(data_wake_slope, corner)));
    vec2 b = unpackHalf2x16(data_load(wake_word(data_wake_slope, corner + ivec2(1, 0))));
    vec2 c = unpackHalf2x16(data_load(wake_word(data_wake_slope, corner + ivec2(0, 1))));
    vec2 d = unpackHalf2x16(data_load(wake_word(data_wake_slope, corner + ivec2(1, 1))));
    vec2 slope = wake_sane(mix(mix(a, b, f.x), mix(c, d, f.x), f.y));
    // Never steeper than water stands (right at a fast hull the field can be).
    return slope / max(length(slope) / 0.65, 1.0);
}

#endif
