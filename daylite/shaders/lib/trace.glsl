// What program/frame.csh, which both packs share, asks about the blocks at your feet (Vector's file of this name traces
// light; nothing here does): whether there is water, from the Bridge's grid (lib/world.glsl).

#if !defined LIB_TRACE
#define LIB_TRACE

#include "/lib/view.glsl"
#include "/lib/world.glsl"

#define VOX_WATER 1u

// block: from the camera's block.
bool vox_in_box(ivec3 block, int margin) {
    return all(lessThan(abs(block), ivec3(8 - margin)));
}

uint vox_word(ivec3 block) {
    uint w = grid_word(cameraPositionInt + block);
    return w != 0u && (palette_word(w & 0xffffu, 0u) & PAL_WATER) != 0u ? VOX_WATER : 0u;
}

#endif
