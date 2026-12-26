// Which lamps have a halo in the air this frame (lib/lamp_air.glsl), out of those the block copy holds round you: the
// ones that look brightest from here, by their light over the square of their distance, at most halo_lamps of them. A
// lamp grows into the list from nothing (its halo is weighed by how far it stands above the first one left out, and
// fades towards the edge of the block copy), so none pops in or out as you walk. How much of each you can see comes from four soft looks at
// points round it, so a halo dims as the lamp goes behind a corner and doesn't show through walls.
//
// One small work group, beside the light per block (shadowcomp2_a: Iris runs the two together), so nothing waits for it.

#include "/lib/settings.glsl"
#include "/lib/trace.glsl"
#include "/lib/lights.glsl"
#include "/lib/view.glsl"
#define WRITE_HALOS
#include "/lib/lamp_air.glsl"

layout(local_size_x = 64) in;
const ivec3 workGroups = ivec3(1, 1, 1);

layout(rgba32f) writeonly uniform image2D cg_globals_img;
uniform float frameTimeCounter;

const int found_max = 384;
shared uint s_found;
shared uint s_keys[found_max];
shared float s_scores[found_max];
shared vec3 s_where[found_max];
shared uint s_speaks[found_max]; // 1: for all the lamps that hang together with it
shared float s_looks[found_max]; // how bright what it speaks for looks from here
shared uint s_first_out; // the best score left out, as bits
shared vec4 s_pos[halo_lamps]; // the halo's middle, and how far its lamps stand out from there
shared vec3 s_light[halo_lamps];
shared uint s_seen[halo_lamps];

// The tiles looked through: all of the block copy's, by where they stand round the camera's.
const ivec3 span = ivec3(17, 13, 17);

// A lamp's halo runs out towards the edge of the block copy, past which nothing is known of it but its pixels (they glow
// in the bloom, program/bloom.csh). Counted from the camera, not from the copy's middle: the copy moves on by eight
// blocks at a time, and the halos far off would jump with it. (Eight blocks inside its edge is always in it.)
float halo_fade(vec3 p) {
    return 1.0 - smoothstep(0.65, 1.0, max3(abs(p - cameraPositionFract) / vec3(vox_half - 8)));
}

// How bright a lamp looks from here (lava has its own glow, in the bloom).
float halo_score(Light l) {
    if (!l.valid || l.kind == KIND_LAVA || l.kind == KIND_MAGMA) {
        return 0.0;
    }
    vec3 to = l.pos - cameraPositionFract;
    return max3(l.color) * halo_fade(l.pos) / (dot(to, to) + 9.0);
}

bool together(int a, int b) {
    vec3 between = s_where[a] - s_where[b];
    return dot(between, between) < 4.0;
}

void main() {
    int me = int(gl_LocalInvocationIndex);
    if (me == 0) {
        s_found = 0u;
        s_first_out = 0u;
    }
    if (me < halo_lamps) {
        s_pos[me] = vec4(0.0);
        s_light[me] = vec3(0.0);
        s_seen[me] = 0u;
    }
    for (int i = me; i < found_max; i += 64) {
        s_scores[i] = 0.0;
    }
    barrier();

    // The lamps of the tiles in view.
    ivec3 home = -vox_box_lo() >> 3;
    if (grid_live()) {
        for (int i = me; i < span.x * span.y * span.z; i += 64) {
            ivec3 tile = home + ivec3(i % span.x, (i / span.x) % span.y, i / (span.x * span.y)) - span / 2;
            if (!tile_in_box(tile) || !in_view(vec3(vox_box_lo() + tile * 8) + 4.0, 7.0, 3.0)) {
                continue;
            }
            uint base = own_list_index(tile);
            uint count = min(data_load(base), own_list_max);
            for (uint j = 0u; j < count; j++) {
                uint key = data_load(base + 1u + j);
                float score = halo_score(light_from_key(key));
                if (score > 0.0) {
                    uint at = atomicAdd(s_found, 1u);
                    if (at < uint(found_max)) {
                        s_keys[at] = key;
                        s_scores[at] = score;
                        s_where[at] = light_from_key(key).pos;
                    }
                }
            }
        }
    }
    barrier();
    int found = int(min(s_found, uint(found_max)));

    // Lamps that hang together (four torches round a post) share one halo: the one with the smallest key speaks for all
    // within two blocks of it, whatever the view, so it never changes hands as you walk. In a longer row some have no
    // such neighbour left: they speak for themselves.
    for (int i = me; i < found; i += 64) {
        bool first = true;
        for (int k = 0; k < found; k++) {
            first = first && (s_keys[k] >= s_keys[i] || !together(i, k));
        }
        s_speaks[i] = first ? 1u : 0u;
    }
    barrier();
    for (int i = me; i < found; i += 64) {
        float looks = 0.0;
        bool spoken_for = false;
        for (int k = 0; k < found; k++) {
            if (together(i, k)) {
                looks += s_scores[k];
                spoken_for = spoken_for || s_speaks[k] == 1u;
            }
        }
        s_looks[i] = s_speaks[i] == 1u ? looks : spoken_for ? 0.0 : s_scores[i];
    }
    barrier();

    // Each one's place in the order of brightness.
    for (int i = me; i < found; i += 64) {
        float score = s_looks[i];
        if (score <= 0.0) {
            continue;
        }
        int rank = 0;
        for (int k = 0; k < found && rank <= halo_lamps; k++) {
            rank += s_looks[k] > score || (s_looks[k] == score && s_keys[k] < s_keys[i]) ? 1 : 0;
        }
        if (rank == halo_lamps) {
            atomicMax(s_first_out, floatBitsToUint(score));
        }
        if (rank < halo_lamps) {
            // Its place is the middle of the group's, its light a little more than one of theirs (glowstone hangs in heaps).
            vec3 middle = vec3(0.0);
            vec3 color = vec3(0.0);
            float count = 0.0;
            for (int k = 0; k < found; k++) {
                if (k == i || (s_speaks[i] == 1u && together(i, k))) {
                    Light l = light_from_key(s_keys[k]);
                    middle += l.pos;
                    color += l.color * halo_fade(l.pos) * (burns(l.kind) ? fire_breath(s_keys[k], frameTimeCounter) : 1.0);
                    count += 1.0;
                }
            }
            s_pos[rank] = vec4(middle / count, count > 1.0 ? 0.9 : 0.0);
            s_light[rank] = color / max(sqrt(count), count / 1.6);
            s_seen[rank] = floatBitsToUint(score); // for a moment: the next step takes it out
        }
    }
    barrier();
    if (me < halo_lamps) {
        float out_score = uintBitsToFloat(s_first_out);
        float score = uintBitsToFloat(s_seen[me]);
        s_light[me] *= score > 0.0 ? clamp(2.0 - 2.0 * out_score / score, 0.0, 1.0) : 0.0;
        s_seen[me] = 0u;
    }
    barrier();

    // How much of each can be seen: four looks round it.
    int lamp = me / 4;
    if (max3(s_light[lamp]) > 0.0) {
        vec3 to = s_pos[lamp].xyz - cameraPositionFract;
        vec3 t, b;
        basis(normalize(to), t, b);
        float a = TAU * (float(me % 4) + 0.5) / 4.0;
        to += (t * cos(a) + b * sin(a)) * 0.55;
        float d = length(to) - s_pos[lamp].w; // (up to the near side of the post the lamps hang on)
        float seen = d < 1.0 ? 1.0 : cone_visibility(cameraPositionFract, normalize(to), d, 0.02, 0.45, 0.6, 48);
        atomicAdd(s_seen[lamp], uint(seen * 1000.0));
    }
    barrier();
    if (me < halo_lamps) {
        vec3 light = s_light[me] * float(s_seen[me]) / 4000.0;
        bool live = max3(s_light[me]) > 0.0; // (one that can't be seen keeps its place in the list)
        vec3 to = s_pos[me].xyz - cameraPositionFract;
        imageStore(cg_globals_img, ivec2(GLOBALS_FRAME + 2 * me, 0), vec4(to, live ? halo_core(length(to)) : 0.0));
        imageStore(cg_globals_img, ivec2(GLOBALS_FRAME + 2 * me + 1, 0), vec4(light, 0.0));
    }
}
