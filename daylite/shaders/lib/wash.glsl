// The air your machines push about, and who stands in the grass: propellers and rotors, rocket thrusters, fans, craft and
// trains that go by low and fast, and you, other players and animals, from the Create Galore Bridge (its AirWash; an older
// Bridge gives none, and then nothing blows and nobody parts the grass).
//
// - wash_at: the push of the air in blocks a second. It adds to the wind (lib/gust.glsl). A propeller blows a jet that
//   widens and slows as it goes; where it meets the ground (or the water) it turns and runs out flat on all sides, in
//   rings that travel outwards. A craft drags air along with it, shoves it aside at its nose and trails some behind.
// - crowd_at: how people and animals part the plants. x and z: which way, as long as 1 right at a body and 0 a good
//   block from it; y: how far it is trodden down, 0..1.
// - wash_before and crowd_before: the same place (given in this frame's scene space) a frame ago, for motion vectors.
//
// The list is two rows of cg_palette_tex after the weather's (the pack declares the image 883 rows tall for them):
// - wash_row + 1: a word for each column of 4 x 4 blocks round the camera, 64 x 64 of them, in the slot of its own number
//   modulo 64: a bit for each entry that reaches it (0..15 air, 16..31 bodies). Most of the world reads one 0 there and
//   is done.
// - wash_row: word 0 a mark, 1..3 the block the entries' places count from; from word 16 on the 32 entries as they are
//   now, 8 words each, then the same 32 as they were last frame. Words 0..2 of an entry are its place (blocks, as float
//   bits), the rest pairs of halves, by the kind in word 7's second half:
//   1, a jet: the way it blows (3 numbers), its radius | its speed, how far it gets before it hits something | how far it
//      reaches, how far its rings have turned (radians) | how much of what it hits is ground, the kind;
//   2, a craft: its heading (x, z) | half its length, half its width | half its height, - | its speed (x, z) | -, the kind;
//   4, a ship's screw, in the water: as a jet, but how deep under the surface it turns instead of the ground,
//      and how far its stream has run (blocks, 0..8) instead of the rings
//      (lib/water_wash.glsl shows it; the air doesn't feel it);
//   3, a body (its place is its feet): its radius, its height | how far it counts (0..1), - | its speed (x, z) | - | -, the
//      kind.
// The Bridge's AirWash marks the columns by the same reaches as below: a change here needs one there.
//
// Vector's file but for one line: how a plant turns over under somebody's feet (wash_body).

#if !defined LIB_WASH
#define LIB_WASH

#include "/lib/common.glsl"
#include "/lib/view.glsl"

#if !defined CG_PALETTE_TEX
#define CG_PALETTE_TEX
uniform usampler2D cg_palette_tex;
#endif

const int wash_row = 881;            // in cg_palette_tex
const uint wash_mark = 0x43475731u;
const int wash_now = 16;             // where the entries start: this frame's, and last frame's
const int wash_last = 16 + 32 * 8;
const uint wash_air = 0x0000ffffu;   // the entries that push air, and the bodies
const uint wash_bodies = 0xffff0000u;
const float jet_widens = 0.2;        // blocks to each side for every block along

uint wash_word(int i) {
    return texelFetch(cg_palette_tex, ivec2(i, wash_row), 0).r;
}

// Which entries reach a place.
uint wash_mask(vec3 scene_pos) {
    if (max(abs(scene_pos.x), abs(scene_pos.z)) > 120.0) {
        return 0u; // past the columns' window
    }
    ivec2 column = ((cameraPositionInt.xz + ivec2(floor(cameraPositionFract.xz + scene_pos.xz))) >> 2) & 63;
    return texelFetch(cg_palette_tex, ivec2(column.y * 64 + column.x, wash_row + 1), 0).r;
}

// The columns end 124 blocks out: what the air does is gone by then, so nothing is cut off there.
float wash_near(vec3 scene_pos) {
    return 1.0 - smoothstep(92.0, 118.0, max(abs(scene_pos.x), abs(scene_pos.z)));
}

// A propeller's jet at q (blocks from the propeller's middle).
vec3 wash_jet(vec3 q, int e) {
    vec2 w3 = unpackHalf2x16(wash_word(e + 3));
    vec2 w4 = unpackHalf2x16(wash_word(e + 4));
    vec2 w5 = unpackHalf2x16(wash_word(e + 5));
    vec2 w6 = unpackHalf2x16(wash_word(e + 6));
    float ground = unpackHalf2x16(wash_word(e + 7)).x;
    vec3 way = vec3(w3, w4.x);
    float radius = w4.y;
    float speed = w5.x;
    float hit = w5.y;
    float reach = w6.x;

    // Through the open air: as wide as the propeller at first, then wider and as much slower (the push it carries
    // stays the same), turning a little the way the blades do.
    float along = dot(q, way);
    vec3 side = q - along * way;
    float wide = radius + jet_widens * max(along, 0.0);
    float in_jet = sqr(max(1.0 - dot(side, side) / sqr(1.9 * wide), 0.0));
    // Behind the propeller the air is only drawn in, and past what the jet hits there is none of it.
    float length_wise = along > 0.0
            ? (1.0 - smoothstep(0.5, 1.0, along / reach)) * (1.0 - smoothstep(hit - 0.5, hit + 1.0, along))
            : 0.4 * sqr(max(1.0 + along / (1.5 * radius), 0.0));
    vec3 push = (way + (0.25 * cross(way, side) + jet_widens * sign(along) * side) / wide)
            * (speed * radius / wide * in_jet * length_wise);

    // Where it meets the ground: out along it from the spot it hits, fastest a jet's width from the middle, in a layer
    // that gets thicker as it goes; a slanting jet mostly on in its own direction.
    float into = max(-way.y, 0.0) * ground * (1.0 - smoothstep(0.5, 1.0, hit / reach));
    if (into > 0.0) {
        float at_ground = radius + jet_widens * hit;
        vec3 from_spot = q - way * hit;
        float far = length(from_spot.xz);
        float ring_reach = min(5.0 * at_ground + 3.0, 26.0);
        float layer = 1.5 + 0.35 * at_ground + 0.1 * far;
        float low = max(1.0 - sqr(from_spot.y / (1.6 * layer)), 0.0);
        float x = far / at_ground;
        float out_flow = speed * radius / at_ground * into * 2.0 * x / (1.0 + x * x)
                * (1.0 - smoothstep(0.4, 1.0, far / ring_reach)) * low;
        vec2 dir = from_spot.xz / max(far, 1e-3);
        out_flow *= max(1.0 + dot(dir, way.xz), 0.0);
        // Rings run outwards through it, as the blades' beat comes down.
        float ring = 0.5 + 0.5 * sin(TAU * far / (1.6 * at_ground + 2.0) - w6.y);
        out_flow *= 1.0 - 0.45 * smoothstep(0.3, 1.0, x) * (1.0 - ring);
        // Close to the ground the air can't go on down.
        push.y *= clamp(from_spot.y / at_ground, 0.0, 1.0);
        push.xz += (dir + 0.2 * vec2(-dir.y, dir.x)) * out_flow;
    }
    return push;
}

// The air a craft or a train drags along, at q (blocks from its middle).
vec3 wash_craft(vec3 q, int e) {
    vec2 heading = unpackHalf2x16(wash_word(e + 3));
    vec2 half_size = unpackHalf2x16(wash_word(e + 4));
    float half_height = unpackHalf2x16(wash_word(e + 5)).x;
    vec2 speed = unpackHalf2x16(wash_word(e + 6));
    float fast = length(speed);
    vec2 across = vec2(-heading.y, heading.x);
    vec3 local = vec3(dot(q.xz, heading), q.y, dot(q.xz, across));
    vec3 past = max(abs(local) - vec3(half_size.x, half_height, half_size.y), 0.0);
    vec2 past_flat = heading * (past.x * sign(local.x)) + across * (past.z * sign(local.z));
    // What it trails: the distance behind it counts for less, the faster it goes.
    vec2 dir = speed / max(fast, 1e-3);
    float behind = max(-dot(past_flat, dir), 0.0);
    float trail = min(0.8 * fast, 20.0);
    float band = 3.0 + 0.5 * min(min(half_size.x, half_size.y), 8.0) + 0.08 * min(fast, 30.0);
    past_flat += dir * behind * (1.0 - band / (band + trail));
    float d2 = dot(past_flat, past_flat) + sqr(past.y);
    if (d2 <= 0.0) {
        return vec3(0.0); // on deck
    }
    float near = sqr(max(1.0 - d2 / sqr(band), 0.0));
    // Along with it, and out of its way at the nose and beside it.
    vec2 aside = past_flat / sqrt(d2);
    vec2 push = (0.55 * dir + 0.5 * aside * (1.0 - smoothstep(0.0, band, behind))) * (fast * near);
    return vec3(push.x, 0.0, push.y);
}

// Which way and how far a body parts the plants at q (blocks from its feet).
vec3 wash_body(vec3 q, int e) {
    vec2 size = unpackHalf2x16(wash_word(e + 3));
    float counts = unpackHalf2x16(wash_word(e + 4)).x;
    vec2 speed = unpackHalf2x16(wash_word(e + 5));
    float high = smoothstep(-1.2, -0.4, q.y) * (1.0 - smoothstep(0.0, 0.6, q.y - size.y));
    float d = length(q.xz);
    // Walking draws the plants along a little, so they lean out of the way and on. One that is walked over turns from
    // lying ahead to lying behind across the whole body, trodden down meanwhile: at the very middle it would snap over
    // between two frames.
    float part = counts * high * (1.0 - smoothstep(size.x + 0.1, size.x + 1.2, d));
    vec2 dir = q.xz / max(d, size.x + 0.2) + 0.12 * speed / max(0.12 * length(speed), 1.0);
    dir /= max(length(dir), 1.0);
    return vec3(dir.x * part, counts * high * (1.0 - smoothstep(0.5 * size.x, size.x + 0.35, d)), dir.y * part);
}

// All of one sort (wash_air or wash_bodies) at a place, from the entries at first (wash_now or wash_last).
vec3 wash_sum(vec3 scene_pos, uint sort, int first) {
    uint left = wash_mask(scene_pos) & sort;
    if (left == 0u || wash_word(0) != wash_mark) {
        return vec3(0.0);
    }
    ivec3 from = ivec3(wash_word(1), wash_word(2), wash_word(3));
    vec3 at = vec3(cameraPositionInt - from) + cameraPositionFract + scene_pos;
    vec3 sum = vec3(0.0);
    while (left != 0u) {
        int e = first + findLSB(left) * 8;
        left &= left - 1u;
        float kind = unpackHalf2x16(wash_word(e + 7)).y;
        if (kind < 0.5 || kind > 3.5) {
            continue; // an empty place, or a screw under water
        }
        vec3 q = at - uintBitsToFloat(uvec3(wash_word(e), wash_word(e + 1), wash_word(e + 2)));
        sum += kind < 1.5 ? wash_jet(q, e) : kind < 2.5 ? wash_craft(q, e) : wash_body(q, e);
    }
    return sum * wash_near(scene_pos);
}

vec3 wash_at(vec3 scene_pos) {
    return wash_sum(scene_pos, wash_air, wash_now);
}

vec3 wash_before(vec3 scene_pos) {
    return wash_sum(scene_pos, wash_air, wash_last);
}

vec3 crowd_at(vec3 scene_pos) {
    vec3 c = wash_sum(scene_pos, wash_bodies, wash_now);
    return vec3(c.xz / max(length(c.xz), 1.0), min(c.y, 1.0)).xzy;
}

vec3 crowd_before(vec3 scene_pos) {
    vec3 c = wash_sum(scene_pos, wash_bodies, wash_last);
    return vec3(c.xz / max(length(c.xz), 1.0), min(c.y, 1.0)).xzy;
}

#endif
