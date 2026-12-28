// How plants move in the wind (lib/gust.glsl), for the vertex stages: program/gbuffers.vsh asks for now and for last
// frame (their motion vectors), program/shadow.vsh for now (their shadows).
//
// - Grass, flowers and crops bend over from the root, the whole plant as one, both halves of a tall one too: everything
//   is worked out for the middle of the plant's foot, so all its corners agree.
// - Leaves move with the crown they are in: a wide slow lean and roll of whole limbs, and a small stir of the boughs over
//   it. It is worked out from each corner's place alone, so blocks that touch stay joined, and it changes so little from
//   one side of a block to the other that the faces, which lie slantwise over each other (leaf_ruffle), stay as they lie.
// - Vines lift off their wall, water plants wave in the current, a hanging lantern swings from its hook.
// - What is sheltered is still: the sky light says how much wind gets there, so nothing moves in a cave or a house.
// Slow and wide, never a shiver: the wind arrives with the gusts and the rest of the time things barely breathe.
//
// What the gust does at a plant costs as much as all the rest of the vertex, and it is wanted for now, for a frame ago and
// for the sheen on it: the caller asks once for both times (gust_pair, at plant_gust_place) and hands the answer round.

#if !defined LIB_PLANTS
#define LIB_PLANTS

#include "/lib/common.glsl"
#include "/lib/blocks.glsl"
#include "/lib/view.glsl"
#include "/lib/gust.glsl"
#include "/lib/wash.glsl"
#include "/lib/world.glsl"

// A clock that goes round a whole number of times in an hour (frameTimeCounter's own repeat), as an angle.
float plant_swing(float seconds, float rounds_an_hour, float start) {
    return TAU * fract(seconds * (rounds_an_hour / 3600.0) + start);
}

// How much of the wind gets to a place, from Minecraft's sky light there (0..1): none under a roof or deep in a wood.
float plant_open(float sky) {
    return smoothstep(0.3, 0.72, sky);
}

// The sky light (0..1) that says how much wind gets to a corner of a leaf block. The corner's own won't do: smooth lighting
// takes it from the blocks in front of each face, so under a crown's edge the faces that meet in a corner have different
// ones, and swaying by different amounts they come apart and go through each other. So it is taken from the eight blocks
// round the place (the Bridge's block grid), blended in between: whichever face or block asks, a place has one answer.
// Past the grid, and on ships (whose blocks aren't in it), all there is to know is whether any sky gets there at all.
float leaf_sky(vec3 scene, float own, bool aboard) {
    float some = smoothstep(0.0, 0.1, own);
    // (The grid moves with you in steps of 8 blocks: it always reaches this far.)
    vec3 past = abs(scene) - vec3(VOX_X / 2 - 10, VOX_Y / 2 - 10, VOX_X / 2 - 10);
    float near = 1.0 - smoothstep(-8.0, 0.0, max3(past));
    if (aboard || near <= 0.0) {
        return some;
    }
    vec3 at = scene + cameraPositionFract - 0.5;
    ivec3 low = ivec3(floor(at));
    vec3 f = at - vec3(low);
    float sky = 0.0;
    for (int i = 0; i < 8; i++) {
        ivec3 o = ivec3(i & 1, (i >> 1) & 1, (i >> 2) & 1);
        uint word = grid_word(cameraPositionInt + low + o);
        if (word == 0u) {
            return some;
        }
        vec3 w = mix(1.0 - f, f, vec3(o));
        sky += float((word >> 16u) & 15u) / 15.0 * (w.x * w.y * w.z);
    }
    return mix(some, sky, near);
}

// Two random numbers for the plant standing in a column of blocks.
vec2 plant_dice(ivec2 column) {
    uint h = uint(column.x & 2047) * 0x9E3779B1u ^ uint(column.y & 2047) * 0x85EBCA77u;
    h = (h ^ (h >> 15u)) * 0x2C1B3C6Du;
    h ^= h >> 13u;
    return vec2(float(h & 0xffffu), float(h >> 16u)) / 65535.0;
}

// The air your machines push (lib/wash.glsl), as a lean: a working propeller lays grass nearly flat.
vec2 wash_lean(vec3 wash) {
    float speed = length(wash);
    return wash.xz * (1.25 / (speed + 8.0));
}

// gust_noise at two places a hair apart (one frame's travel): the four corners' numbers once, both blends from them. (A
// second place just over the line in the next square goes on along the first one's hill, which is flat there.)
vec2 gust_noise_pair(vec2 p, vec2 p2, ivec2 period, int seed) {
    vec2 low = floor(p);
    vec4 f = vec4(p - low, p2 - low);
    f.zw -= vec2(period) * floor(f.zw / vec2(period) + 0.5); // where the pattern repeats between the two
    f = f * f * f * (f * (f * 6.0 - 15.0) + 10.0);
    ivec2 a = ivec2(low) & (period - 1);
    ivec2 b = (a + 1) & (period - 1);
    float aa = gust_corner(a, seed);
    float ba = gust_corner(ivec2(b.x, a.y), seed);
    float ab = gust_corner(ivec2(a.x, b.y), seed);
    float bb = gust_corner(b, seed);
    return mix(mix(vec2(aa), vec2(ba), f.xz), mix(vec2(ab), vec2(bb), f.xz), f.yw);
}

// gust_at at one place for two clocks a frame apart: x at seconds, y at before.
vec2 gust_pair(vec2 at, float seconds, float before) {
    vec2 q = gust_frame(at, seconds, 7.0);
    vec2 q2 = gust_frame(at, before, 7.0);
    vec2 bend = 0.85 * gust_noise_pair(gust_frame(at, seconds, 5.0) / 512.0, gust_frame(at, before, 5.0) / 512.0, ivec2(4), 1)
              + 0.22 * gust_noise_pair(q / 128.0, q2 / 128.0, ivec2(16), 2);
    vec2 s = vec2(q.x, q2.x) * (12.0 / gust_wrap) + bend;
    float front = floor(s.x);
    // The earlier clock's front is the same one, or it arrived in between and hasn't blown yet: then 1 and over, or
    // under 0, both of which blow nothing. (Whole wraps between the two are twelve fronts.)
    vec2 behind = vec2(1.0) - (s - front);
    behind.y -= 12.0 * floor(behind.y / 12.0 + 0.5);
    behind = clamp(behind, 0.0, 1.0);
    // The strong and weak stretches lie along the front and travel with it, so they are the same for both.
    float along_arc = gust_noise(vec2(q.y / 256.0, 0.0), ivec2(8, 1), 3 + imod_front(front));
    float strong = smoothstep(0.1, 0.65, along_arc);
    vec2 blown = strong * smoothstep(0.0, 0.16, behind) * (1.0 - behind) * (1.0 - behind) * 1.45;
    float storm = clamp(0.7 * rainStrength + 0.3 * thunderStrength, 0.0, 1.0);
    return clamp(mix(blown, 0.35 + 0.65 * blown, storm), 0.0, 1.0);
}

// How far a rooted plant leans (radians at its tip, towards x and z). foot: its place (gust_place); soft: how easily
// it bends (1 grass); g: the gust there.
vec2 plant_lean(vec2 foot, vec2 dice, float soft, float open, float seconds, float g) {
    // Waves that run through the standing grass inside a gust, with it: fourteen blocks from crest to crest, so one
    // passes in a second and a half, and never quite straight.
    vec2 q = gust_frame(foot, seconds, 7.0);
    float wave = sin(TAU * (fract(q.x / 32.0) + 0.12 * dice.x) + 0.9 * sin(TAU * fract(q.y / 128.0)));
    // Each plant's own slow sway across it, once in two or three seconds: all there is in a lull.
    float own = sin(plant_swing(seconds, 1150.0 + floor(dice.y * 500.0), dice.x));
    float lean = 0.05 + g * (0.50 + 0.15 * wave);
    vec2 v = gust_way * lean + (gust_across + gust_way * 0.5) * (own * (0.045 + 0.05 * g));
    float force = wind_force();
    return v * (force * soft * open);
}

// Where that lean takes a corner of the plant height blocks over its foot, for a plant tall blocks high: a stalk that
// bends more and more towards its tip and keeps its length.
vec3 plant_bend(vec2 lean, float height, float tall) {
    float angle = length(lean);
    if (angle < 1e-4 || height <= 0.0) {
        return vec3(0.0);
    }
    vec2 way = lean / angle;
    angle = angle / sqrt(1.0 + sqr(angle / 1.45)); // never past lying down
    float up = height / tall;
    float side = height * sqrt(up) * sin(angle);
    float drop = height * (cos(angle * sqrt(up)) - 1.0);
    return vec3(way.x * side, drop, way.y * side);
}

// Leaves: at is the corner's place in the world (gust_place, and its height).
vec3 leaf_sway(vec3 at, float open, float seconds, float g) {
    g *= wind_force();
    const float turn = TAU / gust_wrap;
    // Limbs: rolls some seventeen blocks across, a breath of four or five seconds.
    float a = at.x * (turn * 92.0) + at.z * (turn * 68.0) + at.y * 0.15 - plant_swing(seconds, 830.0, 0.0);
    float b = at.x * (turn * -62.0) + at.z * (turn * 104.0) + at.y * 0.11 - plant_swing(seconds, 710.0, 0.3);
    // Boughs: ten blocks across, once in a second and a half. (No shorter: in waves of three blocks each face bent its
    // own way, and where two cross at a flat angle the line between them ran to and fro over the leaves like wax.)
    float c = at.x * (turn * 169.0) + at.z * (turn * 104.0) + at.y * 0.3 - plant_swing(seconds, 2310.0, 0.0);
    float d = at.x * (turn * -114.0) + at.z * (turn * 184.0) + at.y * 0.33 - plant_swing(seconds, 2730.0, 0.6);
    vec3 limb = vec3(sin(a), 0.45 * sin(a + b), sin(b)) * (0.028 + 0.055 * g);
    vec3 bough = vec3(sin(c), 0.6 * sin(c + d), sin(d)) * (0.008 + 0.022 * g);
    return (vec3(gust_way.x, -0.15, gust_way.y) * (0.16 * g) + limb + bough) * open;
}

// Leaves that stick out: each face of a leaf block grows a quarter past the block and tilts a little its own way, so a
// crown's outline is frayed with leaves instead of cut along the blocks. No corner is added for it. dice: the block's.
vec3 leaf_ruffle(vec3 to_middle, vec3 normal, vec3 dice, float away) {
    float show = 1.0 - smoothstep(110.0, 170.0, away);
    if (show <= 0.0) {
        return vec3(0.0);
    }
    vec3 along = -to_middle - normal * dot(-to_middle, normal); // from the face's middle to this corner
    vec3 spin = fract(dice + dot(normal, vec3(0.37, 0.61, 0.83))) * 2.0 - 1.0;
    float tilt = dot(along, spin - normal * dot(spin, normal));
    return (along * 0.28 + normal * (0.45 * tilt + 0.06 * spin.x)) * show;
}

// Where the wind moves a corner of a block. number: the block's (block.properties); scene: the corner (scene space);
// to_middle: from it to its block's middle (at_midBlock / 64); normal: its face's; sky: the sky light there (0..1), for
// leaves leaf_sky's;
// aboard: it is part of a ship, whose blocks don't stand on the world's grid; far: from how far off (blocks) it stands still;
// seconds: the clock; gust: the gust then, at plant_gust_place; wash and crowd: lib/wash.glsl's at the foot of the plant
// (plant_foot).
bool plant_moves(int number) {
    return number == BLOCK_LEAVES || (number >= BLOCK_GRASS && number <= BLOCK_CANE)
            || number == BLOCK_LIGHT + KIND_HANGING_LANTERN || number == BLOCK_LIGHT + KIND_HANGING_SOUL_LANTERN;
}

// How many blocks of its own kind a stalk's block stands on (up to 3), from the Bridge's block grid; -1 where that
// doesn't reach.
int stalk_under(vec3 middle) {
    ivec3 block = cameraPositionInt + ivec3(floor(middle + cameraPositionFract));
    if (grid_word(block) == 0u) {
        return -1;
    }
    for (int k = 0; k < 3; k++) {
        uint entry = grid_word(block - ivec3(0, k + 1, 0)) & 0xffffu;
        if (entry == 0u || int(palette_word(entry, 0u) & 0xffffu) != BLOCK_CANE) {
            return k;
        }
    }
    return 3;
}

// Where to ask what pushes the plant (lib/wash.glsl): the middle of its foot, scene space (a tall plant's upper half stands
// on its lower one's); for leaves the corner itself, as they are moved corner by corner.
vec3 plant_foot(int number, vec3 scene, vec3 to_middle) {
    if (number == BLOCK_LEAVES) {
        return scene;
    }
    return scene + to_middle - vec3(0.0, number == BLOCK_TALL_UPPER ? 1.5 : 0.5, 0.0);
}

// Where to ask for the gust that moves a block's corner: leaves and vines are moved corner by corner, all else as one.
vec2 plant_gust_place(int number, vec3 scene, vec3 to_middle) {
    return gust_place(number == BLOCK_LEAVES || number == BLOCK_VINE ? scene : scene + to_middle);
}

vec3 plant_offset(int number, vec3 scene, vec3 to_middle, vec3 normal, float sky, bool aboard, float far, float seconds,
                  float gust, vec3 wash, vec3 crowd) {
    float away = length(scene);
    float open = plant_open(sky) * (1.0 - smoothstep(0.6 * far, far, away));
    vec3 middle = scene + to_middle;
    vec2 foot = gust_place(middle);
    vec2 dice = aboard ? vec2(0.5) : plant_dice(ivec2(floor(foot)));

    if (number == BLOCK_LEAVES) {
        if (open <= 0.0) {
            return vec3(0.0);
        }
        vec3 at = vec3(gust_place(scene), float(cameraPositionInt.y) + cameraPositionFract.y + scene.y).xzy;
        vec3 v = leaf_sway(at, open, seconds, gust);
        v.xz += wash_lean(wash) * 0.2;
        return v;
    }
    if (number <= BLOCK_TALL_UPPER) {
        bool tall = number >= BLOCK_TALL_LOWER;
        float soft = number == BLOCK_FLOWER ? 0.55 : tall ? 0.8 : 1.0;
        float height = 0.5 - to_middle.y + (number == BLOCK_TALL_UPPER ? 1.0 : 0.0);
        vec2 lean = open > 0.0 ? plant_lean(foot, dice, soft, open, seconds, gust) : vec2(0.0);
        lean += wash_lean(wash) * mix(1.0, soft, 0.5) + crowd.xz * 1.1;
        vec3 v = plant_bend(lean, height, tall ? 2.0 : 1.0);
        v.y -= max(height + v.y, 0.0) * 0.8 * crowd.y;
        return v;
    }
    if (number == BLOCK_CANE) {
        int under = aboard ? -1 : stalk_under(middle);
        if (under < 0 || open <= 0.0) {
            return vec3(0.0);
        }
        return plant_bend(plant_lean(foot, dice, 0.5, open, seconds, gust) + wash_lean(wash) * 0.7 + crowd.xz * 0.3,
                          0.5 - to_middle.y + float(under), 3.0);
    }
    if (number == BLOCK_VINE) {
        // Off the wall it hangs on, towards its block's middle, never into it.
        vec3 out_of = normal * dot(to_middle, normal);
        float depth = length(out_of);
        if (open <= 0.0 || depth < 0.2) {
            return vec3(0.0);
        }
        vec2 at = gust_place(scene);
        float g = gust * wind_force();
        float y = float(cameraPositionInt.y) + cameraPositionFract.y + scene.y;
        float wave = sin((at.x + at.y) * (TAU / gust_wrap * 283.0) + y * 0.9 + plant_swing(seconds, 1900.0, 0.0));
        return out_of / depth * ((0.02 + 0.10 * g) * (0.55 + 0.45 * wave) * open);
    }
    if (number == BLOCK_WATER_PLANT) {
        // The current: slow, the same everywhere, and it takes a stalk's blocks one after the other.
        float y = float(cameraPositionInt.y) + cameraPositionFract.y + scene.y;
        float still = 1.0 - smoothstep(0.6 * far, far, away);
        float a = plant_swing(seconds, 640.0, 0.0) - y * 0.75 + foot.x * (TAU / gust_wrap * 71.0);
        float b = plant_swing(seconds, 490.0, 0.4) - y * 0.6 + foot.y * (TAU / gust_wrap * 83.0);
        return vec3(sin(a), 0.0, sin(b)) * (0.075 * still);
    }
    // A hanging lantern: a pendulum on its hook.
    vec3 arm = vec3(-to_middle.x, -to_middle.y - 0.5, -to_middle.z);
    vec2 lean = gust_way * (0.30 * gust * wind_force())
            + vec2(sin(plant_swing(seconds, 1500.0, dice.x)), sin(plant_swing(seconds, 1610.0, dice.y)))
              * (0.03 + 0.07 * gust);
    lean = lean * open + wash_lean(wash) * 0.7;
    vec3 turn = vec3(-lean.y, 0.0, lean.x);
    return cross(turn, arm) - arm * (0.5 * dot(turn, turn));
}

#endif
