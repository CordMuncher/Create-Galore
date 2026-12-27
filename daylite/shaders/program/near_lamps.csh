// Finds the lamps nearest you (lib/near_lamps.glsl has what comes of it), in two steps:
// - LAMPS_FIND: the box round the camera is cut into cells of 4 x 4 x 4 blocks, each with a word in cg_data_img. A
//   sixteenth of the cells a frame look through their blocks and note the lamp they hold, or the middle of the lamps, and
//   whether it stands open to your eye: else the lamps of a cave under your feet would crowd out those across the bay.
// - LAMPS_CHOOSE: one group goes over all the words, takes the sixteen that count for the most from where you stand, and
//   gives each a slot it keeps for as long as it is among them; its light eases in and out with it.

#include "/lib/settings.glsl"
#include "/lib/common.glsl"
#include "/lib/view.glsl"
#include "/lib/frame.glsl"
#include "/lib/world.glsl"
#include "/lib/blocks.glsl"
#define WRITE_NEAR_LAMPS
#include "/lib/near_lamps.glsl"
#include "/lib/data.glsl"

// A cell's word: bits 0..15 the palette entry of its brightest lamp (0: none), 16..24 where the lamps' middle is in the
// cell (3 bits each way, half blocks), 25..26 how many there are (1 to 4 or more), 27..29 which of two neighbouring boxes
// the cell stands in, each way (its slot is its place modulo the box), 30 whether you could see it when it was last noted.
const int cell_side = 4;
const ivec3 cells = grid_size / cell_side;
const uint slots_at = data_near_lamps + 8192u + 2048u; // the list's own words, after the cells' (at most 9216)

uint cell_word_at(ivec3 slot) {
    return data_near_lamps + uint(slot.x + cells.x * (slot.y + cells.y * slot.z));
}

uint cell_tag(ivec3 cell) {
    return uint(floor_div(cell.x, cells.x) & 1) << 27u | uint(floor_div(cell.y, cells.y) & 1) << 28u
         | uint(floor_div(cell.z, cells.z) & 1) << 29u;
}

// The cell of the box round the camera that a slot stands for.
ivec3 cell_of(ivec3 slot) {
    ivec3 low = ivec3(floor_div(cameraPositionInt.x, cell_side), floor_div(cameraPositionInt.y, cell_side),
                      floor_div(cameraPositionInt.z, cell_side)) - cells / 2;
    ivec3 d = slot - ivec3(imod(low.x, cells.x), imod(low.y, cells.y), imod(low.z, cells.z));
    return low + ivec3(imod(d.x, cells.x), imod(d.y, cells.y), imod(d.z, cells.z));
}

// A palette entry's light (its colour times its brightness), or 0 where it is no lamp: lava, glowing plants and ore are
// none, they glow without a flame.
vec3 lamp_of(uint entry) {
    uint facts = palette_word(entry, 0u);
    float level = float((facts >> 16u) & 15u);
    int kind = int(facts & 0xffffu) - BLOCK_LIGHT;
    vec4 lamp = vec4(-1.0, 0.0, 0.0, 0.0);
    if (kind >= 0 && kind < LIGHT_KINDS) {
        lamp = light_kind(kind);
        if (kind == KIND_LAVA || kind == KIND_MAGMA || kind == KIND_END_PORTAL || kind == 14 || (kind >= 27 && kind <= 30)) {
            return vec3(0.0);
        }
    } else if (level < 10.0) {
        return vec3(0.0);
    }
    if (lamp.r < 0.0) {
        uint c = palette_word(entry, 2u);
        lamp.rgb = light_color_from_texture(srgb_to_linear(vec3(uvec3(c, c >> 8u, c >> 16u) & 255u) / 255.0));
    }
    return lamp.rgb * light_brightness(lamp.a > 0.0 ? lamp.a : unlisted_light_level(level));
}

const uint lamp_in_view = 1u << 30u;

// Where a cell's lamps have their middle (from the camera).
vec3 lamp_place(uint word, ivec3 cell) {
    return vec3(cell * cell_side - cameraPositionInt) + vec3(uvec3(word >> 16u, word >> 19u, word >> 22u) & 7u) * 0.5 - cameraPositionFract;
}

// Whether a lamp stands open to your eye: along the look to it in steps of half a block, whole blocks are in the way.
bool sees(vec3 to) {
    float far_off = length(to);
    int steps = int((far_off - 0.9) * 2.0);
    vec3 step_by = to / max(far_off, 1e-3) * 0.5;
    vec3 p = cameraPositionFract;
    ivec3 was = ivec3(-1000);
    for (int i = 0; i < steps; i++) {
        p += step_by;
        ivec3 block = ivec3(floor(p));
        if (block == was) {
            continue;
        }
        was = block;
        uint entry = grid_word(cameraPositionInt + block) & 0xffffu;
        if (entry != 0u) {
            uint facts = palette_word(entry, 0u);
            if ((facts & PAL_FULL_CUBE) != 0u && (facts & (PAL_TRANSLUCENT | PAL_MOSTLY_CLEAR)) == 0u) {
                return false;
            }
        }
    }
    return true;
}

// A look at one of four spots at and round a lamp (0..3).
bool sees_spot(vec3 lamp, int spot) {
    vec2 off = vec2(float(spot & 1), float(spot >> 1)) - 0.5;
    vec3 side = normalize(vec3(lamp.z, 0.0, -lamp.x) + vec3(1e-4, 0.0, 0.0));
    return sees(lamp + side * off.x + vec3(0.0, off.y * 0.8, 0.0));
}

#if defined LAMPS_FIND

layout(local_size_x = 8, local_size_y = 8) in;
const ivec3 workGroups = ivec3(9, 1, 1); // 576 cells, a sixteenth of 24 x 16 x 24

void main() {
#ifdef COLORED_LIGHT
    int i = (int(gl_WorkGroupID.x) * 64 + int(gl_LocalInvocationIndex)) * 16 + (frameCounter & 15);
    if (i >= cells.x * cells.y * cells.z) {
        return;
    }
    ivec3 slot = ivec3(i % cells.x, (i / cells.x) % cells.y, i / (cells.x * cells.y));
    ivec3 cell = cell_of(slot);
    uint best = 0u;
    float most = 0.0;
    vec3 middle = vec3(0.0);
    int count = 0;
    uint last = 0u;
    float last_light = 0.0;
    for (int k = 0; k < cell_side * cell_side * cell_side; k++) {
        ivec3 at = ivec3(k & 3, (k >> 2) & 3, k >> 4);
        uint entry = grid_word(cell * cell_side + at) & 0xffffu;
        if (entry == 0u) {
            continue;
        }
        // (Most neighbours are the same block.)
        last_light = entry == last ? last_light : max3(lamp_of(entry));
        last = entry;
        if (last_light > 0.0) {
            middle += vec3(at) + 0.5;
            count++;
            if (last_light > most) {
                most = last_light;
                best = entry;
            }
        }
    }
    uint word = 0u;
    if (count > 0) {
        uvec3 p = uvec3(clamp(middle / float(count) * 2.0, 0.0, 7.0) + 0.5 * step(1.5, float(count)));
        word = best | p.x << 16u | p.y << 19u | p.z << 22u | uint(min(count, 4) - 1) << 25u | cell_tag(cell);
        vec3 lamp = lamp_place(word, cell);
        for (int spot = 0; spot < 4; spot++) {
            if (sees_spot(lamp, spot)) {
                word |= lamp_in_view;
                break;
            }
        }
    }
    data_store(cell_word_at(slot), word);
#endif
}

#endif

#if defined LAMPS_CHOOSE

layout(local_size_x = 64) in;
const ivec3 workGroups = ivec3(1, 1, 1);

layout(rgba32f) writeonly uniform image2D cg_globals_img;
uniform float frameTime;

const int each_keeps = 3;
const int most_found = 64 * each_keeps;
const float in_and_out = 0.5; // seconds a lamp takes to come up or go

shared uint s_found[most_found];   // the cell's index + 1
shared float s_score[most_found];
shared uint s_slot[near_lamps];    // the list as it was: a cell's index + 1 (14 bits), and from bit 16 how far it is lit
shared uint s_chosen[near_lamps];  // by rank
shared uint s_seen[near_lamps];
shared uint s_first[near_lamps];   // where each comes in the finished list
shared vec4 s_lamp[near_lamps];    // the finished list: where each is, and 1 (0 past its end)
shared float s_wedge[64];          // which of them can lay a path into each wedge round you

ivec3 slot_of(int i) {
    return ivec3(i % cells.x, (i / cells.x) % cells.y, i / (cells.x * cells.y));
}

// The lamps of a cell: where their middle is (from the camera), and their light.
bool lamp_in(int i, out vec3 scene, out vec3 light, out bool in_view) {
    ivec3 slot = slot_of(i);
    uint word = data_load(cell_word_at(slot));
    ivec3 cell = cell_of(slot);
    if ((word & 0xffffu) == 0u || (word & (7u << 27u)) != cell_tag(cell)) {
        return false;
    }
    in_view = (word & lamp_in_view) != 0u;
    scene = lamp_place(word, cell);
    light = lamp_of(word & 0xffffu) * sqrt(float((word >> 25u) & 3u) * 0.5 + 1.0);
    return true;
}

void main() {
#ifdef COLORED_LIGHT
    int me = int(gl_LocalInvocationID.x);
    if (me < near_lamps) {
        uint w = data_load(slots_at + uint(me));
        // (Fresh memory can hold anything.)
        s_slot[me] = (w & 0xffffu) <= uint(cells.x * cells.y * cells.z) && (w >> 16u) <= 255u ? w : 0u;
        s_chosen[me] = 0u;
        s_seen[me] = 0u;
    }
    barrier();

    // Each thread goes over its share of the cells and keeps the three that count for the most.
    uint found[each_keeps] = uint[](0u, 0u, 0u);
    float score[each_keeps] = float[](0.0, 0.0, 0.0);
    for (int k = 0; k < cells.x * cells.y * cells.z / 64; k++) {
        // (Mixed, or a whole row of lamps along a road or a dock would fall to the same thread.)
        int i = k * 64 + ((me + k * 29) & 63);
        vec3 scene, light;
        bool in_view;
        if (!lamp_in(i, scene, light, in_view)) {
            continue;
        }
        float far_off = length(scene);
        float s = max3(light) * (1.0 - smoothstep(38.0, 46.0, far_off)) / (far_off * far_off + 20.0);
        s *= in_view ? 1.0 : 0.02;
        // What is behind you shows neither its path on the water nor its halo.
        s *= dot(scene, vec3(gbufferModelView[0].z, gbufferModelView[1].z, gbufferModelView[2].z)) > 3.0 ? 0.05 : 1.0;
        // One that is in the list stays until another is clearly nearer.
        for (int m = 0; m < near_lamps; m++) {
            s *= (s_slot[m] & 0xffffu) == uint(i + 1) ? 1.3 : 1.0;
        }
        for (int at = 0; at < each_keeps; at++) {
            if (s > score[at]) {
                float s2 = score[at];
                uint f2 = found[at];
                score[at] = s;
                found[at] = uint(i + 1);
                for (int m = at + 1; m < each_keeps; m++) {
                    float s3 = score[m];
                    uint f3 = found[m];
                    score[m] = s2;
                    found[m] = f2;
                    s2 = s3;
                    f2 = f3;
                }
                break;
            }
        }
    }
    for (int k = 0; k < each_keeps; k++) {
        s_found[me * each_keeps + k] = found[k];
        s_score[me * each_keeps + k] = score[k];
    }
    barrier();
    for (int k = me * each_keeps; k < (me + 1) * each_keeps; k++) {
        if (s_score[k] <= 0.0) {
            continue;
        }
        int rank = 0;
        for (int m = 0; m < most_found && rank < near_lamps; m++) {
            rank += s_score[m] > s_score[k] || (s_score[m] == s_score[k] && s_found[m] < s_found[k]) ? 1 : 0;
        }
        if (rank < near_lamps) {
            s_chosen[rank] = s_found[k];
        }
    }
    barrier();

    // One thread gives the new ones the slots that stand empty.
    if (me == 0) {
        for (int c = 0; c < near_lamps; c++) {
            bool listed = s_chosen[c] == 0u;
            int empty = -1;
            for (int k = 0; k < near_lamps; k++) {
                listed = listed || (s_slot[k] & 0xffffu) == s_chosen[c];
                empty = (s_slot[k] & 0xffffu) == 0u ? k : empty;
            }
            if (!listed && empty >= 0) {
                s_slot[empty] = s_chosen[c];
            }
        }
    }
    barrier();

    // How much of each can be seen: four looks, at and round it.
    int lamp = me >> 2;
    vec3 scene, light;
    bool in_view;
    bool there = (s_slot[lamp] & 0xffffu) != 0u && lamp_in(int(s_slot[lamp] & 0xffffu) - 1, scene, light, in_view);
    if (there && sees_spot(scene, me & 3)) {
        atomicAdd(s_seen[lamp], 1u);
    }
    barrier();
    if (me < near_lamps) {
        uint cell = s_slot[me] & 0xffffu;
        there = cell != 0u && lamp_in(int(cell) - 1, scene, light, in_view);
        bool chosen = false;
        for (int c = 0; c < near_lamps; c++) {
            chosen = chosen || (cell != 0u && s_chosen[c] == cell);
        }
        float lit = float(s_slot[me] >> 16u) / 255.0;
        float goal = chosen && there ? float(s_seen[me]) / 4.0 : 0.0;
        float most = max(frameTime / in_and_out, 1.0 / 255.0);
        lit += clamp(goal - lit, -most, most);
        // Its slot is free again once it has gone out (or its block is gone from under it).
        bool kept = there && (chosen || lit > 0.002);
        data_store(slots_at + uint(me), kept ? cell | uint(lit * 255.0 + 0.5) << 16u : 0u);
        s_slot[me] = kept ? floatBitsToUint(lit) : 0u;
        s_first[me] = kept && lit > 0.002 ? 1u : 0u;
    }
    barrier();

    // The list with its gaps closed, so whoever reads it can stop at its end.
    if (me < near_lamps) {
        s_lamp[me] = vec4(0.0);
    }
    barrier();
    if (me < near_lamps) {
        int place = 0;
        int all = 0;
        for (int k = 0; k < near_lamps; k++) {
            place += k < me ? int(s_first[k]) : 0;
            all += int(s_first[k]);
        }
        if (s_first[me] == 1u) {
            float lit = uintBitsToFloat(s_slot[me]);
            s_lamp[place] = vec4(scene, 1.0);
            imageStore(cg_globals_img, ivec2(GLOBALS_FRAME + 2 * place, 0), vec4(scene, 1.0));
            imageStore(cg_globals_img, ivec2(GLOBALS_FRAME + 2 * place + 1, 0), vec4(light * lit * lit * (3.0 - 2.0 * lit), lit));
        }
        if (me >= all) {
            imageStore(cg_globals_img, ivec2(GLOBALS_FRAME + 2 * me, 0), vec4(0.0));
        }
    }
    barrier();

    // A wedge a thread: which lamps' paths can reach into it.
    vec2 way = wedge_middle(me);
    uint paths = 0u;
    for (int k = 0; k < near_lamps && s_lamp[k].w > 0.0; k++) {
        vec3 to = s_lamp[k].xyz;
        float widest = asin(min(lamp_path_reach(to), 1.0)) + 0.07; // (half a wedge more)
        bool reaches = widest > 1.55 || dot(way, to.xz) > cos(widest) * length(to.xz);
        paths |= reaches ? 1u << uint(k) : 0u;
    }
    s_wedge[me] = float(paths);
    barrier();
    if (me < 16) {
        imageStore(cg_globals_img, ivec2(LAMP_WEDGES + me, 0), vec4(s_wedge[4 * me], s_wedge[4 * me + 1], s_wedge[4 * me + 2], s_wedge[4 * me + 3]));
    }
#endif
}

#endif
