// The pack's tables of words, in one image (cg_data_img: 4096 words a row, 3686 rows), each 8-block tile's in its tile
// slot (the tile's place in the world modulo the box's tiles, see lib/lights.glsl), enough for the biggest box:
// - rows 0..127: the light hash (lib/voxel.glsl), 65536 slots of eight words;
// - rows 128..647: each tile's light list (lib/lights.glsl), 129 words each;
// - rows 648..779: the lights inside each tile (program/world.csh), 33 words each;
// - rows 780..1551: each tile's lights as records the per-pixel light reads (program/voxel_light.csh), 193 words each;
// - rows 1552..1871: the wakes' ripples (lib/wakes.glsl), two copies of their state and then their slope;
// - rows 1872..1879: each tile's frame stamps (lib/lights.glsl): the frame its blocks last changed (program/world.csh),
//   then the frame its block light was last worked out (program/voxel_light.csh);
// - rows 1880..1887: the distance field's frame stamps (program/sdf.csh): the frame each tile's distances last changed,
//   then the frame they were last worked out; from the second quarter on, the bounce light's turns (program/gi.csh);
// - row 1888: which place the box was at last frame, when it last moved and when it last jumped, and the time of day
//   and when that last jumped (program/clear.csh);
//   from word 64 on, which tiles hold something see-through (program/world.csh), a bit each, a word per row along x;
// - rows 1889..2144: the wide wakes and their foam (lib/wakes.glsl), two copies of their state, the foam, then what the
//   water reads; row 2145, its first word: how long nothing has moved through the water;
// - rows 2146..3681: what each cell of the box sees of its tile's lights (lib/lights.glsl), four words a cell;
// - rows 3682..3685: the shore map (lib/shore.glsl), a word for each column of blocks;
// - the last word of the tiles' light list rows, past the biggest box's lists: the bad frame record (see
//   lib/bad_frame.glsl).
//
// An image rather than storage buffers: Iris gives storage buffers only binding points 0 to 8, which Flywheel's
// indirect renderer (Create's machines through Colorwheel) also binds every frame, while Iris binds the pack's only
// once.

#if !defined LIB_DATA
#define LIB_DATA

layout(r32ui) uniform uimage2D cg_data_img;

const uint data_hash_base = 0u;
const uint data_tile_lists_base = 128u * 4096u;
const uint data_tile_lists_size = 520u * 4096u;
const uint data_own_lists_base = 648u * 4096u;
const uint data_records_base = 780u * 4096u;
const uint data_bad_frame = data_tile_lists_base + data_tile_lists_size - 1u;
const uint data_stamps_base = 1872u * 4096u;
const uint data_stamps_tiles = 16384u; // the biggest box's tiles
const uint data_sdf_stamps_base = 1880u * 4096u;
const uint data_gi_turns_base = data_sdf_stamps_base + data_stamps_tiles / 2u;
const uint data_box_base = 1888u * 4096u;
const uint data_box_moved_frame = data_box_base + 3u;  // after the box's low corner, in tiles
const uint data_box_jumped_frame = data_box_base + 4u;
const uint data_time_last = data_box_base + 5u;
const uint data_time_jumped_frame = data_box_base + 6u;
const uint data_see_base = data_box_base + 64u;
const uint data_sight_base = 2146u * 4096u;

// How many frames ago a frame stamp was taken, this frame being frame (Iris counts frames modulo 720720); a stamp
// that can't be one (fresh image memory) counts as that long ago.
int frames_since(uint stamp, int frame) {
    return stamp >= 720720u ? 720720 : (frame - int(stamp) + 720720) % 720720;
}

ivec2 data_texel(uint i) {
    return ivec2(int(i & 4095u), int(i >> 12u));
}

uint data_load(uint i) {
    return imageLoad(cg_data_img, data_texel(i)).r;
}

void data_store(uint i, uint v) {
    imageStore(cg_data_img, data_texel(i), uvec4(v));
}

uint data_add(uint i, uint v) {
    return imageAtomicAdd(cg_data_img, data_texel(i), v);
}

uint data_or(uint i, uint v) {
    return imageAtomicOr(cg_data_img, data_texel(i), v);
}

uint data_and(uint i, uint v) {
    return imageAtomicAnd(cg_data_img, data_texel(i), v);
}

uint data_max(uint i, uint v) {
    return imageAtomicMax(cg_data_img, data_texel(i), v);
}

uint data_swap_if(uint i, uint compare, uint v) {
    return imageAtomicCompSwap(cg_data_img, data_texel(i), compare, v);
}

#endif
