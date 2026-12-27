// Spreads the lamps' coloured light from block to block, a step a frame (what it looks like and who reads it:
// lib/colored_light.glsl).
//
// Every block knows up to four lamps (lib/lamp_list.glsl) and how much of each one's light finds its way there: all of
// it at the lamp, and from there on what the blocks on the lamp's side of this one have, each weighed by how much of the
// way lies along it. In the open that is all of it, however far, so a lamp's pool is as round and as bright as its
// distance says (light_falloff). A whole block passes nothing, so what is behind a wall gets only what comes round its
// edges, softer the further on; part of it goes by the ways towards the lamp alike, however little of the way lies along
// them (round_corners), for light to go on round a corner. Fences and leaves let it all by; a slab, a stair or a shut
// door stops what would go through the side it fills (closed_sides), so a roof of stairs is tight. There is no ray in
// it.
//
// So the light at a place is right as soon as word of a lamp has got there, a block a frame, and nothing adds up from
// frame to frame that could drift. A lamp that is taken away is missing at its place, which every block that knows of it
// looks up.
//
// On top comes what the walls send back (cg_glow_img's second half): the lamps' light on them, in their own colours,
// spread from neighbour to neighbour over a few blocks. It softens the dark sides and fills corners.
//
// Where nothing changes nothing is worked out: a block that is placed, taken or opened, or a lamp the box has just
// reached, wakes the blocks round it, and the waking goes on from neighbour to neighbour for wake_frames, then all of it
// sleeps with the light it has. (Any other block the box reaches wakes hardly more than itself, so walking stays cheap.)
// It saves most of the cost, and among dozens of lamps in a few rooms, where four places are too few and the blocks
// can't agree for good which four count, the light still comes to rest.
//
// Half the blocks are worked out each frame, black and white squares of a chessboard in turn. All six neighbours of one
// are of the other colour, so the pass reads nothing that it writes, and one copy is enough.

#include "/lib/settings.glsl"
#include "/lib/world.glsl"
#include "/lib/lamp_list.glsl"
#include "/lib/view.glsl"

layout(local_size_x = 8, local_size_y = 8, local_size_z = 8) in;
const ivec3 workGroups = ivec3(6, 8, 12);

layout(rgba32ui) uniform uimage3D cg_lamps_img;
layout(rgba16f) uniform image3D cg_glow_img;
uniform int frameCounter;

const float round_corners = 0.25; // how much of a lamp's share is spread evenly over the ways towards it
const float wall_gives = 0.7;     // how much of the light on a wall comes back
const float spreads_on = 0.93;    // how much of the walls' light goes on, a block
const vec3 part_block = vec3(0.25, 0.18, 0.12); // the colour of a slab or a door as a wall
const uint least_share = 2u;      // of 255: less isn't kept

const int awake = 15;             // a waking block's number, going down to 0 in wake_frames
const int awake_new = 5;          // of a block the box has just reached
const int wake_frames = 128;

// What the second half's a holds beside the light: -1 nothing known here; a whole block -(2 + mark); else 1 + closed
// sides + 64 mark, where mark is how awake it is (0..15) + 16 where the block's place is an odd number of boxes from the
// world's middle, so a slot that has been given to another place is noticed.
bool state_known(float a) {
    return a != -1.0 && a != 0.0;
}

bool state_whole(float a) {
    return a < -1.5;
}

int state_mark(float a) {
    return a < -1.5 ? int(-a) - 2 : a > 0.5 ? (int(a) - 1) >> 6 : 0;
}

uint state_closed(float a) {
    return a > 0.5 ? uint(int(a) - 1) & 63u : 0u;
}

const ivec3 sides[6] = ivec3[](ivec3(1, 0, 0), ivec3(-1, 0, 0), ivec3(0, 1, 0), ivec3(0, -1, 0), ivec3(0, 0, 1), ivec3(0, 0, -1));

uvec4 known[6];  // the neighbours' lamps
bool open[6];    // light gets from the neighbour to here
bool there[6];   // the neighbour is in the box and filled

// Two lamps of a sort side by side count as one, and so do the blocks of a lava lake up to three apart: else the
// nearest of them would take all four places.
bool same_lamp(uint a, uint b) {
    if (lamp_sort_of(a) != lamp_sort_of(b)) {
        return false;
    }
    ivec3 o = abs(lamp_offset(a) - lamp_offset(b));
    return max(o.x, max(o.y, o.z)) <= (lamp_sort_of(a) == SORT_LAVA ? 3 : 1);
}

// Neighbour i's word for a lamp (a word as this block would write it), or 0.
uint word_there(int i, uint lamp) {
    for (int k = 0; k < 4; k++) {
        uint w = known[i][k];
        if (w == 0u) {
            return 0u;
        }
        if (same_lamp(w, lamp)) {
            return w;
        }
    }
    return 0u;
}

// How much of a lamp's light gets here (0..1), and the glass it came through.
float share_here(uint lamp, out uint tint) {
    vec3 to_lamp = vec3(lamp_offset(lamp));
    vec3 along = abs(to_lamp) / max(abs(to_lamp.x) + abs(to_lamp.y) + abs(to_lamp.z), 1.0);
    vec2 straight = vec2(0.0);
    vec2 round_about = vec2(0.0);
    float most = 0.0;
    tint = 0u;
    for (int i = 0; i < 6; i++) {
        if (!there[i]) {
            continue;
        }
        int axis = i >> 1;
        bool towards = (to_lamp[axis] > 0.0) == ((i & 1) == 0);
        float weight = towards ? along[axis] : 0.0;
        if (!open[i]) {
            straight.y += weight;
            continue;
        }
        uint w = word_there(i, lamp);
        if (w == 0u && known[i].w != 0u) {
            continue; // it knows four others that matter more there: no word is no answer
        }
        float share = float(lamp_share(w)) / 255.0;
        straight += weight * vec2(share, 1.0);
        if (towards && weight > 0.0) {
            round_about += vec2(share, 1.0);
        }
        float counts = share * (weight + 0.05);
        if (counts > most) {
            most = counts;
            tint = lamp_tint(w);
        }
    }
    float a = straight.y > 0.0 ? straight.x / straight.y : 0.0;
    float b = round_about.y > 0.0 ? round_about.x / round_about.y : 0.0;
    return mix(a, b, round_corners);
}

// What a neighbour's mark comes to here: a fresh one goes on from block to block, an old one runs out within a few.
int passed_on(int mark, int tick) {
    int m = mark & 15;
    return max(m > 8 ? m - tick : m - 1, 0);
}

void main() {
    // The block this thread stands for: the one place in the box round the camera with this slot.
    ivec3 low = cameraPositionInt - grid_size / 2;
    ivec3 slot = ivec3(gl_GlobalInvocationID);
    slot.x = slot.x * 2 + ((slot.y + slot.z + frameCounter) & 1);
    ivec3 d = slot - grid_slot(low);
    ivec3 block = low + ivec3(imod(d.x, grid_size.x), imod(d.y, grid_size.y), imod(d.z, grid_size.z));
    ivec3 half_x = ivec3(grid_size.x, 0, 0);
    uint word = grid_word(block);
    if (word == 0u) { // nothing known here (or no Bridge): Minecraft's own light stands in
        imageStore(cg_lamps_img, slot, uvec4(0u));
        imageStore(cg_glow_img, slot, vec4(0.0));
        imageStore(cg_glow_img, slot + half_x, vec4(0.0, 0.0, 0.0, -1.0));
        return;
    }
    vec4 was = imageLoad(cg_glow_img, slot + half_x);
    uvec4 had = imageLoad(cg_lamps_img, slot);
    ivec3 boxes = ivec3(floor_div(block.x, grid_size.x), floor_div(block.y, grid_size.y), floor_div(block.z, grid_size.z));
    int place = ((boxes.x + boxes.y + boxes.z) & 1) << 4;
    uint entry = word & 0xffffu;
    uint facts = entry == 0u ? 0u : palette_word(entry, 0u);
    bool shut = (facts & PAL_FULL_CUBE) != 0u && (facts & (PAL_TRANSLUCENT | PAL_MOSTLY_CLEAR)) == 0u;
    vec4 own = lamp_of(entry, facts);
    uint closed = shut ? 0u : closed_sides(entry, facts);
    uvec4 lamps = uvec4(0u);
    int count = 0;
    vec3 direct = vec3(0.0);
    vec3 strongest = vec3(0.0); // the same, each lamp weighed by its own strength
    if (own.a > 0.0) {
        lamps.x = lamp_word(ivec3(0), 255u, 0u, lamp_sort(own, facts));
        direct = own.rgb * light_brightness(own.a);
        strongest = direct * sqr(max3(direct));
        count = 1;
    }
    const uint names = 0xe003ffffu; // of a lamp's word: where it stands and its sort
    // Whether something changed here since last time, else how awake the block was.
    bool mine = state_known(was.a) && (state_mark(was.a) & 16) == place;
    had = mine ? had : uvec4(0u);
    bool lamp_was = lamp_offset(had.x) == ivec3(0) && had.x != 0u;
    bool same = mine && state_whole(was.a) == shut && state_closed(was.a) == closed
            && (own.a > 0.0 ? lamp_was && ((had.x ^ lamps.x) & names) == 0u : !lamp_was);
    int tick = (frameCounter + (slot.x & 1)) % (wake_frames / 16) < 2 ? 1 : 0;
    int wakes = same ? max((state_mark(was.a) & 15) - tick, 0) : mine || own.a > 0.0 ? awake : awake_new;
    if (shut) {
        // A whole block holds no light of others; its colour stands in its place, for its neighbours.
        uint c = palette_word(entry, 1u);
        vec3 wall = srgb_to_linear(vec3(uvec3(c, c >> 8u, c >> 16u) & 255u) / 255.0);
        imageStore(cg_lamps_img, slot, lamps);
        imageStore(cg_glow_img, slot, vec4(0.0));
        imageStore(cg_glow_img, slot + half_x, vec4(wall, float(-2 - wakes - place)));
        return;
    }

    vec4 next_to[6];
    for (int i = 0; i < 6; i++) {
        ivec3 at = block + sides[i];
        ivec3 from_low = at - low;
        there[i] = all(greaterThanEqual(from_low, ivec3(0))) && all(lessThan(from_low, grid_size));
        next_to[i] = there[i] ? imageLoad(cg_glow_img, grid_slot(at) + half_x) : vec4(0.0);
        there[i] = state_known(next_to[i].a);
        wakes = max(wakes, passed_on(state_mark(next_to[i].a), tick));
    }
    if (wakes == 0) {
        if (state_mark(was.a) != place) {
            imageStore(cg_glow_img, slot + half_x, vec4(was.rgb, float(1 + int(closed) + place * 64)));
        }
        return;
    }
    vec3 around = vec3(0.0);
    vec3 walls = vec3(0.0);
    bool any_lamp = false;
    for (int i = 0; i < 6; i++) {
        known[i] = uvec4(0u);
        open[i] = false;
        if (!there[i]) {
            continue;
        }
        if (((closed >> uint(i)) & 1u) != 0u || ((state_closed(next_to[i].a) >> uint(i ^ 1)) & 1u) != 0u) {
            walls += part_block;
            continue;
        }
        known[i] = imageLoad(cg_lamps_img, grid_slot(block + sides[i]));
        bool whole = state_whole(next_to[i].a);
        // (A lamp that fills its block passes its own light and no other's: its list holds nothing else.)
        open[i] = !whole || known[i].x != 0u;
        any_lamp = any_lamp || known[i].x != 0u;
        if (whole) {
            walls += clamp(next_to[i].rgb, 0.0, 1.0);
        } else {
            around += clamp(next_to[i].rgb, 0.0, 64.0);
        }
    }
    bool glass = (facts & PAL_TRANSLUCENT) != 0u && (facts & PAL_WATER) == 0u;
    uint pane = glass && any_lamp ? glass_tint(entry) : 0u;

    if (any_lamp) {
        // The neighbours' words, as from here, weighed.
        uint word_of[24];
        float weight_of[24];
        for (int i = 0; i < 24; i++) {
            uint w = known[i >> 2][i & 3];
            ivec3 o = lamp_offset(w) + sides[i >> 2];
            float far = length(vec3(o));
            bool fits = w != 0u && all(lessThan(abs(o), ivec3(32))) && far < 26.0;
            uint sort = lamp_sort_of(w);
            word_of[i] = fits ? lamp_word(o, lamp_share(w), 0u, sort) : 0u;
            weight_of[i] = fits ? sort_strength(sort) * light_falloff(far, 30.0) * float(lamp_share(w)) : 0.0;
        }
        // What was chosen last time stays unless another matters twice as much, else two that matter alike would take turns.
        for (int i = 0; i < 24; i++) {
            bvec4 kept = equal((had ^ word_of[i]) & names, uvec4(0u));
            weight_of[i] *= any(kept) ? 2.0 : 1.0;
        }
        for (int tries = 0; tries < 8 && count < 4; tries++) {
            int best = -1;
            float most = 0.0;
            for (int i = 0; i < 24; i++) {
                if (weight_of[i] > most) {
                    most = weight_of[i];
                    best = i;
                }
            }
            if (best < 0) {
                break;
            }
            uint lamp = word_of[best];
            for (int i = 0; i < 24; i++) {
                if (weight_of[i] > 0.0 && same_lamp(word_of[i], lamp)) {
                    weight_of[i] = 0.0;
                }
            }
            bool have = false;
            for (int k = 0; k < count; k++) {
                have = have || same_lamp(lamps[k], lamp);
            }
            if (have) {
                continue;
            }
            // Whether it still stands there.
            ivec3 offset = lamp_offset(lamp);
            uint lamp_entry = grid_word(block + offset) & 0xffffu;
            uint lamp_facts = lamp_entry == 0u ? 0u : palette_word(lamp_entry, 0u);
            vec4 light = lamp_of(lamp_entry, lamp_facts);
            if (light.a <= 0.0 || lamp_sort(light, lamp_facts) != lamp_sort_of(lamp)) {
                continue;
            }
            float far = length(vec3(offset));
            float reach = light_reach(light.a);
            uint tint;
            uint share = uint(share_here(lamp, tint) * 255.0 + 0.5);
            // Up most of the way, down half way at a time, for the same reason: neighbours that take turns come to rest. What
            // is missing adds up from block to block, so a lamp that is placed glows up in half a second.
            uint before = 0u;
            for (int k = 0; k < 4; k++) {
                before = ((had[k] ^ lamp) & names) == 0u ? lamp_share(had[k]) : before;
            }
            share = share > before ? (share * 7u + before + 7u) / 8u : (share + before) / 2u;
            if (far >= reach || share < least_share) {
                continue;
            }
            tint = pane != 0u ? pane : tint;
            lamps[count] = lamp_word(offset, share, tint, lamp_sort_of(lamp));
            count++;
            vec3 gives = light.rgb * glass_colors[tint] * light_brightness(light.a) * light_falloff(far, reach) * share_seen(share);
            direct += gives;
            strongest += gives * sqr(max3(gives));
        }
    }
    // Lamps of different colours add up to white, and in a white room that is all there would be. So the strongest at a place
    // gives it its colour, as a painter would have it, and they mix where they are alike. How bright it is stays the same.
    // And the eye, which takes amber for white where all the light is amber, sees it as the orange it is beside other
    // colours: a warm lamp's hue is deepened by as much as the lamps here differ in theirs, and not at all among its like.
    float bright = max3(direct);
    vec3 hue = strongest / max(max3(strongest), 1e-12);
    vec3 off = abs(direct / max(bright, 1e-12) - hue);
    float warm = clamp(2.0 * (min(hue.r, 2.0 * hue.g) - hue.b), 0.0, 1.0);
    hue = pow(max(hue, 1e-4), vec3(1.0 + warm * min(5.0 * max(max3(off) - 0.08, 0.0), 1.1)));
    direct = hue * bright;
    vec3 back = (around * spreads_on + walls * direct * wall_gives) / 6.0;
    back *= pane != 0u ? glass_colors[pane] : vec3(1.0);
    imageStore(cg_lamps_img, slot, lamps);
    float from_walls = max3(back) / max(max3(direct + back), 1e-5);
    imageStore(cg_glow_img, slot, vec4(direct + back, 1.0 + from_walls));
    imageStore(cg_glow_img, slot + half_x, vec4(back, float(1 + int(closed) + (wakes + place) * 64)));
}
