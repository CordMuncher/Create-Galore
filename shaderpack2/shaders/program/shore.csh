// The shore map (lib/shore.glsl): for each column of blocks round the camera, where its water surface is and how far
// that spot is from the land, or from falling water; for a column of land, how far the water is. Each frame works out
// one column of every 4 x 4, so the whole map is new every sixteen frames, a quarter of a second at 60 a second:
// blocks don't move faster than that. All of it is read off the block copy (lib/voxel.glsl).

#include "/lib/settings.glsl"
#include "/lib/common.glsl"
#include "/lib/voxel.glsl"
#include "/lib/trace.glsl"
#include "/lib/shore.glsl"

layout(local_size_x = 8, local_size_y = 8) in;
const ivec3 workGroups = ivec3(4, 4, 1);

const int look = int(shore_reach); // blocks each way
const int roof = 4;                // how much solid may stand over a surface (a jetty, a bridge): more is a hillside, and
                                   // what lies under it is a cave's water, which has no shore to draw

uint word_at(ivec3 cell) {
    return vox_in_box(cell, 0) ? vox_word(cell) : 0u;
}

// The highest open water in a column: its Y as a cell from the camera's block, or -1000.
int surface_in(ivec2 column, int lo, int hi) {
    int solid = 0;
    bool open = true; // whether the cell above is air
    for (int y = hi; y >= lo; y--) {
        uint w = word_at(ivec3(column.x, y, column.y));
        if ((w & VOX_WATER) != 0u) {
            if (open) {
                return y;
            }
        } else if ((w & VOX_SOLID) != 0u) {
            open = false;
            if (++solid > roof) {
                return -1000;
            }
        } else {
            open = true;
        }
    }
    return -1000;
}

// Whether the water of a cell stands as high as still water does. What runs over the ground from a spring or a bucket, or
// down a farm's ditch, is a sheet that thins out to nothing: no wave comes in on that, or it would run up a bank a block
// over the water. (Its level is its palette box, as in water_level; next to each other they are nearly all the same.)
uint full_entry = VOX_ENTRY;
bool full_last = false;

bool stands_full(uint w) {
    uint entry = w & VOX_ENTRY;
    if (entry != full_entry) {
        full_entry = entry;
        vec3 lo;
        vec3 hi;
        palette_box(entry, 0u, lo, hi);
        full_last = hi.y > 0.8 || int(palette_word(entry, 0u) & 0xffffu) != BLOCK_WATER;
    }
    return full_last;
}

// How far a cell's middle is from another cell's box (blocks; 0.5 for a neighbour).
float to_box(ivec2 o) {
    return length(max(abs(vec2(o)) - 0.5, 0.0));
}

void main() {
    int turn = (frameCounter * 7) & 15; // the sixteen in an order that jumps about, so no edge of new cells runs across
    ivec2 lo = vox_box_lo().xz + (vox_size.xz - shore_cells) / 2;
    ivec2 column = lo + ivec2(gl_GlobalInvocationID.xy) * 4 + ivec2(turn & 3, turn >> 2);
    ivec2 world = column + cameraPositionInt.xz;
    uint tag = shore_tag(world) << 28u;
    uint index = shore_word_index(world);
    if (!grid_live()) {
        data_store(index, tag | shore_none);
        return;
    }
    int y_lo = vox_box_lo().y;
    int y_hi = y_lo + vox_size.y - 1;
    int y = surface_in(column, y_lo, y_hi);
    float dist = 6.0;
    float fall = 6.3;
    float open = 0.0; // how open the water is: all there is when half the square round it is still water, none on a thin sheet
    float land = 0.0; // and how much land is in the square: all there is from a sixth of it
    float room = 1.0; // how much of 3 to 18 blocks up-wind is open water
    if (y != -1000) {
        // Water: the nearest solid block at its own height, and the nearest column of water that stands higher (a fall).
        int wet = 0;
        int dry = 0;
        for (int z = -look; z <= look; z++) {
            for (int x = -look; x <= look; x++) {
                ivec2 o = ivec2(x, z);
                uint w = word_at(ivec3(column.x + x, y, column.y + z));
                wet += (w & VOX_WATER) != 0u && stands_full(w) ? 1 : 0;
                if ((w & VOX_WATER) == 0u) {
                    if ((w & VOX_SOLID) != 0u) {
                        dist = min(dist, to_box(o));
                        dry++;
                    }
                } else if ((word_at(ivec3(column.x + x, y + 1, column.y + z)) & VOX_WATER) != 0u) {
                    fall = min(fall, to_box(o));
                }
            }
        }
        // (The column under a fall itself has its surface up where the fall begins: it is the ones round it that see it.)
        dist = max(dist, 0.0);
        const float all = float((2 * look + 1) * (2 * look + 1));
        open = float(wet) / all * 2.0;
        land = float(dry) / all * 6.0;
        // The swell needs open water up-wind, so a pond or a river stays calm while a lake or the sea rolls. (Past the
        // copy's edge counts as open.)
        vec2 up_wind = -normalize(vec2(wind_way));
        const float reach[4] = float[](3.0, 7.0, 12.0, 18.0);
        room = 0.0;
        for (int k = 0; k < 4; k++) {
            ivec3 c = ivec3(column.x, y, column.y) + ivec3(round(vec3(up_wind.x, 0.0, up_wind.y) * reach[k]));
            room += !vox_in_box(c, 0) || (vox_word(c) & VOX_WATER) != 0u ? 0.25 : 0.0;
        }
        if (!stands_full(word_at(ivec3(column.x, y, column.y)))) {
            open = 0.0;
            room = 0.0;
        }
    } else {
        // Land: the nearest water among the columns' own words (at most a map's age old) that has solid ground here at its
        // own height. Only that makes it land: after a jump a column whose blocks haven't come yet has no water either, and
        // taken for land it lay on an open lake as a disc of foam until its next turn.
        float best = 6.0;
        int best_y = -1000;
        for (int z = -look; z <= look; z++) {
            for (int x = -look; x <= look; x++) {
                uint w = data_load(shore_word_index(world + ivec2(x, z)));
                if ((w & 512u) != 0u && (w & 511u) != shore_none && (w >> 28u) == shore_tag(world + ivec2(x, z))) {
                    float d = to_box(ivec2(x, z));
                    int level = int(w & 511u) - 64 - cameraPositionInt.y;
                    if (d < best && (word_at(ivec3(column.x, level, column.y)) & VOX_SOLID) != 0u) {
                        best = d;
                        best_y = level;
                        open = float((w >> 24u) & 3u) / 3.0;
                        land = float((w >> 26u) & 3u) / 3.0;
                    }
                }
            }
        }
        y = best_y;
        dist = -best;
    }
    if (y == -1000) {
        data_store(index, tag | shore_none);
        return;
    }
    data_store(index, tag | shore_pack(y + cameraPositionInt.y, dist >= 0.0, dist, fall, room, open, land));
}
