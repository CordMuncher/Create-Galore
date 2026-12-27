// The blocks round you, as the Create Galore Bridge keeps them for the pack (its WorldGrid and BlockPalette; Vector's
// lib/world.glsl has the whole format). Daylite reads little of it: which block stands somewhere, what it is, and for
// coloured light its light and colours.
// - cg_world_tex, a word per block, in the block's slot (its world position modulo the grid's size): bits 0..15 its entry
//   in the palette, 16..19 its sky light (0..15), 20..27 which place the slot holds, bit 31 filled;
// - cg_palette_tex, 16 words per block state: 0 the pack's number from block.properties (bits 0..15, 0xffff none), the
//   light Minecraft says it gives (16..19) and facts about it (20 and up); 1 its colour as drawn (sRGB, alpha the share of
//   its texture that shows); 2 its glow colour (its brightest texels, sRGB). Air's word 15 holds grid_mark.

#if !defined LIB_WORLD
#define LIB_WORLD

#include "/lib/settings.glsl"
#include "/lib/common.glsl"

uniform usampler3D cg_world_tex;
#if !defined CG_PALETTE_TEX
#define CG_PALETTE_TEX
uniform usampler2D cg_palette_tex;
#endif

const uint grid_mark = 0x43474731u;

#define PAL_WATER (1u << 20u)
#define PAL_TRANSLUCENT (1u << 21u)
#define PAL_MOSTLY_CLEAR (1u << 22u)
#define PAL_NO_COLLISION (1u << 23u)
#define PAL_FULL_CUBE (1u << 24u)

const ivec3 grid_size = ivec3(VOX_X, VOX_Y, VOX_X);

int imod(int a, int n) {
    return (n & (n - 1)) == 0 ? a & (n - 1) : int(uint(a + n * 16777216) % uint(n));
}

ivec3 grid_slot(ivec3 world_block) {
    return ivec3(imod(world_block.x, grid_size.x), imod(world_block.y, grid_size.y), imod(world_block.z, grid_size.z));
}

uint palette_word(uint entry, uint w) {
    return texelFetch(cg_palette_tex, ivec2(int((entry & 255u) * 16u + w), int(entry >> 8u)), 0).r;
}

// Whether the Bridge keeps the grid.
bool grid_live() {
    return palette_word(0u, 15u) == grid_mark;
}

int floor_div(int a, int n) {
    return a >= 0 ? a / n : -((n - 1 - a) / n);
}

// The grid's word for a world block: 0 (nothing known) when its slot is still empty or holds another place.
uint grid_word(ivec3 world_block) {
    uint w = texelFetch(cg_world_tex, grid_slot(world_block), 0).r;
    uint tag = (uint(floor_div(world_block.x, grid_size.x) & 7) << 20u)
             | (uint(floor_div(world_block.z, grid_size.z) & 7) << 23u)
             | (uint(floor_div(world_block.y, grid_size.y) & 3) << 26u);
    return (w & 0x80000000u) != 0u && (w & 0x0ff00000u) == tag ? w : 0u;
}

#endif
