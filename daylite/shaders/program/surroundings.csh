// Fills the grid of what lies round each place (see lib/surroundings.glsl): by the land's heights and the shadow map
// (lib/surroundings_by_land.glsl), or with TRACED_SHADE by the Bridge's copy of the blocks (lib/surroundings_by_blocks.glsl).
//
// Every frame all cells take their place in the new copy (the grid moves with you by whole cells), and the groups of 8 x 8
// x 8 cells whose turn it is are worked out anew and eased in: one in view every 8 frames. A cell that never had its turn is
// worked out at once. Everything is looked at in the same way for every cell and every turn: nothing here is noise.

#include "/lib/settings.glsl"
#define READ_SURROUNDINGS
#include "/lib/surroundings.glsl"
#include "/lib/lighting.glsl"
#include "/lib/shadow.glsl"
#include "/lib/sky.glsl"
#if !defined CG_PALETTE_TEX
#define CG_PALETTE_TEX
uniform usampler2D cg_palette_tex;
#endif

layout(local_size_x = 8, local_size_y = 8, local_size_z = 8) in;
const ivec3 workGroups = ivec3(6, 3, 6);

layout(rgba16f) uniform image3D cg_around_img;

const float around_eases = 0.5; // how much of what is new a turn brings in

shared uint s_turn;

bool usable(vec4 v) {
    return all(greaterThanEqual(v, vec4(-1e3))) && all(lessThanEqual(v, vec4(1e3)));
}

// The top of the ground in a cell of the far heights (4 x 4 blocks), or below -4000. (The word: program/far_shadow.csh.)
float height_in(ivec2 cell) {
#if defined SUNLIGHT
    int i = (cell.y & 511) * 512 + (cell.x & 511);
    uint w = texelFetch(cg_palette_tex, ivec2(i & 4095, 816 + (i >> 12)), 0).r;
    uint place = uint((cell.x >> 9) & 15) | (uint((cell.y >> 9) & 15) << 4u);
    return (w & 0x80000000u) == 0u || ((w >> 16u) & 255u) != place ? -9999.0 : float(w & 0xffffu) - 4096.0;
#else
    return -9999.0;
#endif
}

#ifdef TRACED_SHADE
#include "/lib/surroundings_by_blocks.glsl"
#else
#include "/lib/surroundings_by_land.glsl"
#endif

void main() {
    ivec3 cell = ivec3(gl_GlobalInvocationID);
    ivec3 group = ivec3(gl_WorkGroupID);
    vec3 to_scene = -vec3(cameraPositionInt & 1) - cameraPositionFract;
    int now = frameCounter & 1;
    int was = 1 - now;
    // How far the grid has moved since: where a cell lay in last frame's copy.
    ivec3 moved = (cameraPositionInt >> 1) - (previousCameraPositionInt >> 1);
    if (gl_LocalInvocationIndex == 0u) {
        vec3 middle = vec3(group * 8 + 4 - around_cells / 2) * around_cell - vec3(cameraPositionInt & 1);
        int order = group.x + 6 * (group.y + 3 * group.z);
        // (Where you have just arrived, four times as often until the light has gone round.)
        ivec3 old = min(cell + moved, around_cells - 1);
        bool settled = around_parts < 3 || all(greaterThanEqual(old, ivec3(0)))
                && imageLoad(cg_around_img, old + ivec3((around_parts - 1) * around_cells.x, was * around_cells.y, 0)).w > 0.9;
        bool seen = in_view(middle, 8.0 * around_cell * 0.87, 4.0);
#ifdef TRACED_SHADE
        int every = !settled ? 2 : seen ? 8 : 32;
#else
        // Iris draws into the shadow map only what can throw a shadow into the view, so what lies behind you isn't in it, and
        // its light is best left as it was.
#if defined SHADOW_MAP
        int every = !seen ? 1 << 20 : !settled ? 2 : 8;
#else
        int every = seen ? 8 : 32;
#endif
#endif
        s_turn = (order * 5 + frameCounter) % every == 0 ? 1u : 0u;
    }
    barrier();

    ivec3 old_cell = cell + moved;
    vec4 part[3] = vec4[](vec4(0.0), vec4(0.0), vec4(0.0));
    bool had = all(greaterThanEqual(old_cell, ivec3(0))) && all(lessThan(old_cell, around_cells));
    if (had) {
        for (int i = 0; i < around_parts; i++) {
            part[i] = imageLoad(cg_around_img, old_cell + ivec3(i * around_cells.x, was * around_cells.y, 0));
            had = had && usable(part[i]);
        }
        had = had && part[0].w != 0.0;
    }
#ifdef TRACED_SHADE
    bool known = grid_live();
#else
    const bool known = true;
#endif
    if (!known) {
        part[0] = part[1] = part[2] = vec4(0.0);
    } else if (s_turn != 0u || !had) {
        vec4 fresh[3];
        look_round((vec3(cell - around_cells / 2) + 0.5) * around_cell + to_scene, moved, was, fresh);
        float turns = had ? min(part[2].w + 0.17, 1.0) : 0.0; // (part 2's a: how often it has had its turn)
        for (int i = 0; i < around_parts; i++) {
            bool turned = i == 0 && sign(part[i].w) != sign(fresh[i].w); // the heights have just come in
            part[i] = mix(part[i], fresh[i], had && !turned ? around_eases : 1.0);
        }
        part[2].w = turns;
    }
    for (int i = 0; i < around_parts; i++) {
        imageStore(cg_around_img, cell + ivec3(i * around_cells.x, now * around_cells.y, 0), part[i]);
    }
}
