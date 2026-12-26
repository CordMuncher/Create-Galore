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
    uint open = 0u; // how open the water is (0..3: three when half the square round it is water), and how much land is
                    // in the square (four times 0..3: three from a sixth of it)
    if (y != -1000) {
        // Water: the nearest solid block at its own height, and the nearest column of water that stands higher (a fall).
        int wet = 0;
        int dry = 0;
        for (int z = -look; z <= look; z++) {
            for (int x = -look; x <= look; x++) {
                ivec2 o = ivec2(x, z);
                uint w = word_at(ivec3(column.x + x, y, column.y + z));
                wet += (w & VOX_WATER) != 0u ? 1 : 0;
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
        open = uint(clamp(float(wet) / all * 2.0, 0.0, 1.0) * 3.0 + 0.5)
                | (uint(clamp(float(dry) / all * 6.0, 0.0, 1.0) * 3.0 + 0.5) << 2u);
    } else {
        // Land: the nearest water among the columns' own words (at most a map's age old).
        float best = 6.0;
        int best_y = -1000;
        for (int z = -look; z <= look; z++) {
            for (int x = -look; x <= look; x++) {
                uint w = data_load(shore_word_index(world + ivec2(x, z)));
                if ((w & 512u) != 0u && (w & 511u) != shore_none && (w >> 28u) == shore_tag(world + ivec2(x, z))) {
                    float d = to_box(ivec2(x, z));
                    if (d < best) {
                        best = d;
                        best_y = int(w & 511u) - 64 - cameraPositionInt.y;
                        open = (w >> 24u) & 15u;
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
    uint at = uint(clamp(y + cameraPositionInt.y + 64, 0, 510));
    uint d = uint(clamp((dist + 6.0) / 12.0, 0.0, 1.0) * 255.0 + 0.5);
    uint f = uint(clamp(fall * 10.0, 0.0, 63.0) + 0.5);
    data_store(index, at | (dist >= 0.0 ? 512u : 0u) | (d << 10u) | (min(f, 63u) << 18u) | (open << 24u) | tag);
}
