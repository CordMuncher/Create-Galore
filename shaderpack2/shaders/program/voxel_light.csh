// Coloured block light per block (the softer of the two block light layers): one value per cell of the voxel box,
// for water and glass, the light in the air, the bounce light, and any pixel the traced light on the screen can't
// serve (see program/pixel_light.csh).
//
// One work group per 8 x 8 x 8 tile of blocks. It gathers its candidate lights (see lib/lights.glsl): those inside
// the tiles up to two away, and those that lit it and its six neighbours last time. It weighs each at its nearest
// point of the tile, sorts them, and keeps the 128 strongest. Then each cell, for each light in reach that its surface
// faces: one cone trace through the distance field for how much of the light gets there, and a walk to the first
// see-through block for its colour. A cell in the open has no surface, so it takes light from every side (the light in
// the air). The sum is log-compressed (see compress_light). Last, the tile keeps its list for next time and writes
// its strongest lights as records for the per-pixel light (program/pixel_light.csh), those that lit something here
// first.
//
// Tiles in view (and a little around it) update: near you (or where you are heading) every frame, further away less
// often, down to every 10th frame. Tiles the box has just reached update at once. A tile's light depends only on the
// blocks and lights round it, never on the camera, so an update only works it out again where something changed: a
// block in the tiles up to three away since its last time (program/world.csh stamps each tile's last change), or in the
// last changed_settle frames (the distance field takes a few frames to follow a change, program/sdf.csh). Every tile
// is worked out again now and then whatever happened (every sweep_frames to twice that), for anything further off:
// a lava lake's or a beacon's light, which reaches beyond three tiles.

#include "/lib/settings.glsl"
#include "/lib/trace.glsl"
#include "/lib/lights.glsl"
#include "/lib/view.glsl"

layout(local_size_x = 8, local_size_y = 8, local_size_z = 8) in;
const ivec3 workGroups = ivec3(VOX_GROUPS_X, VOX_GROUPS_Y, VOX_GROUPS_X);

uniform int frameCounter;

layout(rgba16f) writeonly uniform image3D cg_blk_img;

const int candidates_max = 512;
const int set_size = 1024;
const int traces_max = 32;

shared uint s_update;
shared uint s_set[set_size];
shared uint s_count;
shared uint s_key[candidates_max];
shared float s_score[candidates_max];
shared uint s_order[candidates_max];
shared uint s_list_count;
shared vec3 s_pos[tile_list_max];
shared vec3 s_color[tile_list_max];
shared float s_reach[tile_list_max];
shared float s_radius[tile_list_max];
shared float s_level[tile_list_max];
shared uint s_group[tile_list_max];
shared int s_kind[tile_list_max];
shared uint s_contribution[tile_list_max];
shared uint s_seen[tile_list_max]; // some cell beside a surface may see it; then its record's number, 64 for none

const int own_reach_tiles = 2; // the tiles whose own lights are candidates: up to this many away on each axis
const int changed_reach_tiles = 3; // the tiles whose changes this one's light follows
const int changed_settle = 32; // frames a tile keeps being worked out after a change near it
const int sweep_frames = 256;

shared uint s_dirty;
shared int s_traced_ago;

// What a whole cell sees of a light (a ball of this radius): 0 nothing, 2 all of it from everywhere in the cell, 1
// anything between or not known. Everything between the two lies in the hull of the cell's cube and the ball's, whose
// cut at any depth is a rectangle, so it goes block layer by block layer along the way's longest axis and looks at the
// blocks each rectangle touches: none that stops light in any of them is a clear view, and one layer of nothing but
// full blocks a wall. Both hold for every ray, so no thin shadow is missed and no light let through.
uint cell_sight(ivec3 cell, vec3 light, float radius) {
    vec3 a_lo = vec3(cell);
    vec3 b_lo = light - radius;
    vec3 b_hi = light + radius;
    vec3 way = light - (a_lo + 0.5);
    vec3 far = abs(way);
    int k = far.x >= far.y && far.x >= far.z ? 0 : far.y >= far.z ? 1 : 2;
    int u = (k + 1) % 3;
    int v = (k + 2) % 3;
    int ahead = way[k] >= 0.0 ? 1 : -1;
    // How far the near and the far side of the cut move along the axis from the cell to the light.
    float go_back = float(ahead) * (ahead > 0 ? b_lo[k] - a_lo[k] : b_hi[k] - a_lo[k] - 1.0);
    float go_front = float(ahead) * (ahead > 0 ? b_hi[k] - a_lo[k] - 1.0 : b_lo[k] - a_lo[k]);
    int layers = max(int(ceil(go_front)), 0);
    bool clear = true;
    for (int i = 0; i <= layers; i++) {
        // The part of the way (0 at the cell, 1 at the light) whose cut reaches into this layer.
        float s0 = go_front > 1e-3 ? clamp((float(i) - 1.0) / go_front, 0.0, 1.0) : 0.0;
        float s1 = go_back > 1e-3 ? clamp((float(i) + 1.0) / go_back, 0.0, 1.0) : 1.0;
        vec2 from = vec2(a_lo[u], a_lo[v]);
        vec2 lo_way = vec2(b_lo[u], b_lo[v]) - from;
        vec2 hi_way = vec2(b_hi[u], b_hi[v]) - from - 1.0;
        ivec2 lo = ivec2(floor(from + min(lo_way * s0, lo_way * s1) + 1e-3));
        ivec2 hi = ivec2(floor(from + 1.0 + max(hi_way * s0, hi_way * s1) - 1e-3));
        ivec3 at = cell;
        at[k] += i * ahead;
        // Nothing near the middle of the cut: one look at the distance field for the lot.
        ivec2 middle = (lo + hi) >> 1;
        at[u] = middle.x;
        at[v] = middle.y;
        if (!vox_in_box(at, 0)) {
            break; // past the box's edge nothing stops light (cone_visibility)
        }
        ivec2 out_by = max(hi - middle, middle - lo);
        if (int(sdf_at(at, 0)) > max(out_by.x, out_by.y)) {
            continue;
        }
        bool wall = true;
        for (int q = lo.y; q <= hi.y; q++) {
            for (int p = lo.x; p <= hi.x; p++) {
                at[u] = p;
                at[v] = q;
                uint word = vox_in_box(at, 0) ? vox_word(at) : 0u;
                wall = wall && vox_full(word) && at != cell;
                clear = clear && (word & VOX_SOLID) == 0u;
            }
        }
        if (wall) {
            return 0u;
        }
    }
    return clear ? 2u : 1u;
}

void add_candidate(uint key) {
    uint h = pcg3d(uvec3(key, 3u, 5u)).x & uint(set_size - 1);
    for (int i = 0; i < 16; i++) {
        uint was = atomicCompSwap(s_set[h], 0u, key + 1u);
        if (was == 0u) {
            uint at = atomicAdd(s_count, 1u);
            if (at < uint(candidates_max)) {
                s_key[at] = key;
            }
            return;
        }
        if (was == key + 1u) {
            return;
        }
        h = (h + 1u) & uint(set_size - 1);
    }
}

// Sorts the first n of s_order by s_score, highest first (bitonic, all threads; n a power of two, the same for all of
// them). Past the candidates every score is -1, so sorting only the smallest power of two that holds them all puts
// them in the same order as sorting the whole table would, at a fraction of the steps: a tile with a few lights near
// it sorts 4 or 8, not 512.
void sort_candidates(uint index, uint n) {
    for (uint size = 2u; size <= n; size <<= 1u) {
        for (uint stride = size >> 1u; stride > 0u; stride >>= 1u) {
            uint other = index ^ stride;
            if (other > index && other < n) {
                bool descending = (index & size) == 0u;
                uint a = s_order[index];
                uint b = s_order[other];
                if ((s_score[a] < s_score[b]) == descending) {
                    s_order[index] = b;
                    s_order[other] = a;
                }
            }
            barrier();
        }
    }
}

void main() {
    ivec3 tile = ivec3(gl_WorkGroupID);
    ivec3 tile_min = vox_box_lo() + tile * 8;
    ivec3 cell = tile_min + ivec3(gl_LocalInvocationID);
    uint index = gl_LocalInvocationIndex;
    vec3 lo = vec3(tile_min);
    vec3 hi = lo + 8.0;
    vec3 centre = lo + 4.0;

    if (index == 0u) {
        float distance_away = vox_tile_distance(centre);
        int interval = clamp(int(distance_away / 8.0), 1, 10);
        uint offset = pcg3d(uvec3((vox_box_world_lo(cameraPositionInt) >> 3) + tile + 1024)).x;
        bool due = (uint(frameCounter) + offset) % uint(interval) == 0u;
        s_update = due && in_view(centre, 7.0, 10.0) ? 1u : 0u;
        s_count = 0u;
        s_list_count = 0u;
        int ago = frames_since(data_load(traced_stamp_index(tile)), frameCounter);
        s_traced_ago = ago;
        bool sweep = ago >= sweep_frames + int(offset % uint(sweep_frames));
        bool fresh = frameCounter < changed_settle; // the pack was just loaded (Iris counts from 0 then)
        s_dirty = sweep || fresh ? 1u : 0u;
    }
    barrier();
    if (!vox_was_in_box(cell, 0)) {
        atomicOr(s_update, 1u);
        atomicOr(s_dirty, 1u);
    }
    barrier();
    if (s_update == 0u) {
        return;
    }

    // Whether anything near changed since this tile's last time, or only just now.
    const int changed_span = 2 * changed_reach_tiles + 1;
    if (index < uint(changed_span * changed_span * changed_span)) {
        ivec3 t = tile + ivec3(int(index) % changed_span, (int(index) / changed_span) % changed_span,
                               int(index) / (changed_span * changed_span)) - changed_reach_tiles;
        if (tile_in_box(t)) {
            int ago = frames_since(data_load(changed_stamp_index(t)), frameCounter);
            if (ago < changed_settle || ago < s_traced_ago) {
                atomicOr(s_dirty, 1u);
            }
        }
    }
    barrier();
    if (s_dirty == 0u) {
        return;
    }

    for (uint i = index; i < uint(set_size); i += 512u) {
        s_set[i] = 0u;
    }
    barrier();

    // Candidates: the lights inside the tiles around (one tile per thread), then the lists of the tile and its six
    // neighbours.
    const int span = 2 * own_reach_tiles + 1;
    if (index < uint(span * span * span)) {
        ivec3 t = tile + ivec3(int(index) % span, (int(index) / span) % span, int(index) / (span * span)) - own_reach_tiles;
        if (tile_in_box(t)) {
            uint base = own_list_index(t);
            uint count = min(data_load(base), own_list_max);
            for (uint j = 0u; j < count; j++) {
                add_candidate(data_load(base + 1u + j));
            }
        }
    }
    for (int n = 0; n < 7; n++) {
        ivec3 t = tile + (n == 0 ? ivec3(0) : ivec3(n == 1 ? 1 : n == 2 ? -1 : 0, n == 3 ? 1 : n == 4 ? -1 : 0, n == 5 ? 1 : n == 6 ? -1 : 0));
        if (!tile_in_box(t)) {
            continue;
        }
        uint base = block_tile_index(t);
        uint count = min(data_load(base), tile_list_max);
        for (uint j = index; j < count; j += 512u) {
            add_candidate(data_load(base + 1u + j));
        }
    }
    barrier();

    // Each weighed at its nearest point of the tile, then sorted.
    uint candidates = min(s_count, uint(candidates_max));
    float score = -1.0;
    if (index < candidates) {
        Light l = light_from_key(s_key[index]);
        score = l.valid ? light_score(l, lo, hi) : 0.0;
    }
    s_score[index] = score;
    s_order[index] = index;
    barrier();
    uint sorted = 2u;
    while (sorted < candidates) {
        sorted <<= 1u;
    }
    sort_candidates(index, sorted);

    if (index < tile_list_max) {
        uint k = s_order[index];
        if (s_score[k] > 0.0) {
            Light l = light_from_key(s_key[k]);
            s_pos[index] = l.pos;
            s_color[index] = l.color;
            s_reach[index] = l.reach;
            s_level[index] = l.level;
            s_group[index] = l.group;
            s_kind[index] = l.kind;
            // Its soft shadows' cone: half a block (three quarters for a patch of lava), less where the light's block
            // sits in a tight spot (its shadows are then sharper). Measured from the block's middle, not the light's
            // place in it, so a light that moves in its block (a portal's) keeps the width of every shadow it casts.
            // And never wider than the room the light itself has (measured exactly at its place, part blocks
            // included): a lantern on a wall post is as wide as the gap over the post's top, so the post, right
            // under it, shades the ground round it softly, and the trace can go all the way to the light without
            // the light's own neighbours dimming every ray it sends (see cone_visibility).
            float space = max(free_space(floor(l.pos) + 0.5, 0), 0.05);
            float radius = (l.group > 1u ? 0.75 : 0.5) * min(1.0, space) * 0.6;
            if (l.kind != 25) { // a nether portal's light drifts about its block: its cone stays as it is
                radius = min(radius, 0.9 * max(near_room(l.pos, 0.49), 0.02));
            }
            s_radius[index] = radius;
            s_contribution[index] = 0u;
            s_seen[index] = 0u;
            atomicMax(s_list_count, index + 1u);
        }
    }
    barrier();

    // What this cell sees of each light, for the light per pixel (a bit each, in the list's order).
    uint may_see[4] = uint[](0u, 0u, 0u, 0u);
    uint sees_all[4] = uint[](0u, 0u, 0u, 0u);
    uint word = vox_word(cell);
    uint lights = s_list_count;
    bool beside = sdf_at(cell, 0) <= 1u; // where surfaces are; in the open only what moves is ever lit
    for (uint j = 0u; j < lights && !vox_full(word); j++) {
        vec3 nearest = clamp(s_pos[j], vec3(cell), vec3(cell + 1));
        if (distance(nearest, s_pos[j]) >= s_reach[j]) {
            continue;
        }
        uint sight = beside ? cell_sight(cell, s_pos[j], s_radius[j]) : 1u;
        if (sight > 0u) {
            may_see[j >> 5u] |= 1u << (j & 31u);
            // (Not a light squeezed against something: its own neighbour dims it, see cone_visibility.)
            sees_all[j >> 5u] |= (s_radius[j] > 0.05 ? sight >> 1u : 0u) << (j & 31u);
            if (beside) {
                atomicOr(s_seen[j], 1u);
            }
        }
    }
    // This cell's light.
    ivec3 slot = vox_slot(cell, 0);
    if ((word & VOX_SOLID) != 0u && (word & VOX_PART) == 0u) {
        imageStore(cg_blk_img, slot, vec4(0.0)); // a full block or leaves: nothing inside
    } else {
        vec3 normal = vox_normal(cell);
        vec3 p = cell_light_point(cell, word, normal);
        vec3 sum = vec3(0.0);
        int traces = 0;
        for (uint j = 0u; j < lights && traces < traces_max; j++) {
            vec3 to_light = s_pos[j] - p;
            float d = length(to_light);
            if (d >= s_reach[j]) {
                continue;
            }
            vec3 dir = to_light / max(d, 1e-4);
            float facing = dot(normal, normal) > 0.5 ? dot(normal, dir) : 1.0;
            if (facing <= 0.0) {
                continue;
            }
            vec3 c = s_color[j] * light_falloff(d, s_reach[j]) * facing;
            if (max3(c) < 1e-4) {
                continue;
            }
            traces++;
            float visible = cone_visibility(p, dir, d, 0.1, min(0.25, s_radius[j]), 0.0, 48);
            if (visible <= 0.0) {
                continue;
            }
            c *= visible * see_through_tint(p, dir, d);
            sum += c;
            atomicMax(s_contribution[j], floatBitsToUint(max3(c)));
        }
        imageStore(cg_blk_img, slot, vec4(compress_light(sum), 1.0));
    }
    barrier();

    // The lights that lit something here, for next time; and the records, those first, then the ones that may still show
    // on a surface here though no cell's own look at them got through. What none of the tile sees is left out.
    if (index == 0u) {
        data_store(traced_stamp_index(tile), uint(frameCounter));
        uint base = block_tile_index(tile);
        uint records = record_index(tile);
        uint n = 0u;
        uint r = 0u;
        for (int round = 0; round < 2; round++) {
            for (uint j = 0u; j < s_list_count; j++) {
                bool lit = uintBitsToFloat(s_contribution[j]) > 2e-4;
                if (lit != (round == 0)) {
                    continue;
                }
                uint key = s_key[s_order[j]];
                if (lit) {
                    data_store(base + 1u + n, key);
                    n++;
                }
                uint number = record_max;
                if (r < record_max && (lit || s_seen[j] != 0u)) {
                    Light l;
                    l.pos = s_pos[j];
                    l.color = s_color[j];
                    l.level = s_level[j];
                    l.group = s_group[j];
                    l.kind = s_kind[j];
                    store_record(records + 1u + 3u * r, key, l, s_radius[j]);
                    number = r;
                    r++;
                }
                s_seen[j] = number;
            }
        }
        data_store(base, n);
        data_store(records, r);
    }
    barrier();

    // The cell's sights, in the records' order.
    uvec2 may = uvec2(0u);
    uvec2 all_of = uvec2(0u);
    for (uint w = 0u; w < 4u; w++) {
        for (uint bits = may_see[w]; bits != 0u; bits &= bits - 1u) {
            uint b = uint(findLSB(bits));
            uint number = s_seen[w * 32u + b];
            if (number < record_max) {
                may[number >> 5u] |= 1u << (number & 31u);
                all_of[number >> 5u] |= ((sees_all[w] >> b) & 1u) << (number & 31u);
            }
        }
    }
    uint sights = sight_index(slot);
    data_store(sights, may.x);
    data_store(sights + 1u, may.y);
    data_store(sights + 2u, all_of.x);
    data_store(sights + 3u, all_of.y);
}
