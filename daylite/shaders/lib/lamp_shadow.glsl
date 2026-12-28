// What stands between a surface and a lamp (LAMP_SHADOWS): one straight walk through the Bridge's copy of the blocks, from
// the surface to the lamp, for each of the lamps the block there knows of (lib/lamp_list.glsl). Whole blocks and the boxes
// of a part block's shape (a fence's rails, a stair, a cogwheel) stop light, glass, plants and leaves let it by. Only
// lib/colored_light.glsl asks, for the surfaces in the G-buffer.
//
// A lamp isn't a point, so the edge of a shadow is soft, and the softer the further what throws it is from the ground.
// The walk stays one ray: how deep it goes into a box, seen along the ray, says how much of the lamp the box hides
// (hidden_by). All of the softness lies inside the shadow, so blocks beside the ray's way never have to be asked. No noise.

#if !defined LIB_LAMP_SHADOW
#define LIB_LAMP_SHADOW

#include "/lib/common.glsl"
#include "/lib/blocks.glsl"
#include "/lib/view.glsl"
#include "/lib/world.glsl"

const int lamp_steps = 32; // blocks a walk may cross

// Whether a block with these facts throws a shadow in lamplight: 0 none, 1 a whole block, 2 by its shape's boxes.
int throws_shadow(uint facts) {
    int id = int(facts & 0xffffu);
    if ((facts & PAL_HAS_SHAPE) == 0u || (facts & (PAL_TRANSLUCENT | PAL_MOSTLY_CLEAR | PAL_NO_COLLISION)) != 0u
            || ((facts >> 16u) & 15u) >= 7u || (id >= BLOCK_LIGHT && id < BLOCK_LIGHT + LIGHT_KINDS)
            || id == BLOCK_LEAVES || is_plant(id)) {
        return 0;
    }
    return (facts & PAL_FULL_CUBE) != 0u ? 1 : 2;
}

void box_of(uint entry, uint i, out vec3 lo, out vec3 hi) {
    uint b = palette_word(entry, 4u + i);
    lo = vec3(uvec3(b, b >> 5u, b >> 10u) & 31u) / 16.0;
    hi = vec3(uvec3(b >> 15u, b >> 20u, b >> 25u) & 31u) / 16.0;
}

uint box_count(uint entry) {
    return min((palette_word(entry, 3u) >> 24u) & 15u, 12u);
}

// Whether a place (from the camera's block) lies in something that throws a shadow.
bool in_the_way(vec3 p) {
    ivec3 cell = ivec3(floor(p));
    uint entry = grid_word(cameraPositionInt + cell) & 0xffffu;
    int throws = entry == 0u ? 0 : throws_shadow(palette_word(entry, 0u));
    if (throws != 2) {
        return throws == 1;
    }
    p -= vec3(cell);
    uint boxes = box_count(entry);
    for (uint i = 0u; i < boxes; i++) {
        vec3 lo, hi;
        box_of(entry, i, lo, hi);
        if (all(greaterThanEqual(p, lo)) && all(lessThanEqual(p, hi))) {
            return true;
        }
    }
    return false;
}

// How much of a lamp a box hides (0..1) from a ray that goes through it, middle: the middle of its way in there. soft: how
// wide the lamp's cone is there. Seen along the ray the outline of a box is made of three pairs of edges, one along each
// axis; the ray is so and so far inside each. An edge with something behind it that hides the lamp as well (the next block
// of a wall, the next slab of a roof) is none.
float hidden_by(vec3 middle, vec3 lo, vec3 hi, vec3 dir, float soft) {
    vec3 off = middle - 0.5 * (lo + hi);
    vec3 size = hi - lo;
    float hidden = 1.0;
    for (int k = 0; k < 3; k++) {
        vec3 out_way = k == 0 ? vec3(0.0, dir.z, -dir.y) : k == 1 ? vec3(-dir.z, 0.0, dir.x) : vec3(dir.y, -dir.x, 0.0);
        float len = length(out_way);
        if (len < 0.05) {
            continue; // the ray runs along these edges
        }
        out_way /= len;
        float half_wide = 0.5 * dot(abs(out_way), size);
        float at = dot(out_way, off);
        // What is thinner than the lamp looks from there never hides all of it.
        for (int side = -1; side <= 1; side += 2) {
            float inside = half_wide - float(side) * at;
            if (inside < soft && !in_the_way(middle + out_way * (float(side) * (inside + 0.02)))) {
                hidden *= smoothstep(0.0, 1.0, inside / soft);
            }
        }
    }
    return hidden;
}

// How much of a lamp is seen from a place (0..1). from, lamp: from the camera's block; its_block: the lamp's own, which
// hides nothing. size: how wide the lamp is.
float lamp_seen(vec3 from, vec3 lamp, ivec3 its_block, float size) {
    vec3 way = lamp - from;
    float far = length(way);
    vec3 dir = way / max(far, 1e-4);
    vec3 inverse = 1.0 / mix(dir, vec3(1e-6), lessThan(abs(dir), vec3(1e-6)));
    ivec3 cell = ivec3(floor(from));
    ivec3 ahead = ivec3(sign(dir));
    vec3 next = mix((vec3(cell) + step(0.0, dir) - from) * inverse, vec3(1e30), lessThan(abs(dir), vec3(1e-6)));
    float seen = 1.0;
    for (int i = 0; i < lamp_steps && cell != its_block; i++) {
        uint entry = grid_word(cameraPositionInt + cell) & 0xffffu;
        uint facts = entry == 0u ? 0u : palette_word(entry, 0u);
        int throws = throws_shadow(facts);
        if (throws != 0) {
            // (A grate or a barred door has holes that its boxes don't know: it hides as much as its texture shows.)
            float shows = (facts & PAL_HOLES) != 0u ? float(palette_word(entry, 1u) >> 24u) / 255.0 : 1.0;
            uint boxes = throws == 1 ? 1u : box_count(entry);
            for (uint k = 0u; k < boxes; k++) {
                vec3 lo = vec3(0.0);
                vec3 hi = vec3(1.0);
                if (throws == 2) {
                    box_of(entry, k, lo, hi);
                }
                lo += vec3(cell);
                hi += vec3(cell);
                vec3 a = (lo - from) * inverse;
                vec3 b = (hi - from) * inverse;
                float t0 = max3(min(a, b));
                float t1 = min3(max(a, b));
                if (t0 < t1 && t0 > 0.0 && t0 < far) { // (from t0 > 0: not what the place itself is in)
                    float at = 0.5 * (t0 + t1);
                    seen *= 1.0 - shows * hidden_by(from + dir * at, lo, hi, dir, max(size * at / far, 0.01));
                }
            }
        }
        if (seen < 0.02 || min3(next) >= far) {
            break;
        }
        if (next.x <= next.y && next.x <= next.z) {
            cell.x += ahead.x;
            next.x += abs(inverse.x);
        } else if (next.y <= next.z) {
            cell.y += ahead.y;
            next.y += abs(inverse.y);
        } else {
            cell.z += ahead.z;
            next.z += abs(inverse.z);
        }
    }
    return seen < 0.02 ? 0.0 : seen;
}

#endif
