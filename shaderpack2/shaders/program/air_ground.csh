// Where mist can lie (lib/air.glsl): the land's low ground round the camera, from the heights the Create Galore Bridge
// hands over. Two steps, an eighth of each map a frame: first each place's own ground, 16 x 16 blocks of it (its mean
// and its lowest); then, over the 9 x 9 places round it, where the low ground there lies (mist runs downhill and
// gathers there, so a hill's top is far over its valley's floor), how much the land rises over it (how much of a
// valley it is), how much of it is water, and the low ground right there, for the wisps over a meadow. All of it is
// spread over several places, so nothing shows where one ends. Kept in colortex13 above the air's sum, fixed to the
// world, each place in its slot (its number modulo 128). Places nothing is known of (no Bridge, no Distant Horizons,
// not read yet) say so, and what lies next to them says it partly.

#include "/lib/settings.glsl"
#include "/lib/common.glsl"
#include "/lib/view.glsl"
#include "/lib/air.glsl"
#include "/lib/far_shadow.glsl"

layout(local_size_x = 8, local_size_y = 8) in;
const ivec3 workGroups = ivec3(16, 16, 1);

layout(rgba16f) uniform image2D colorimg13;
#if !defined CG_PALETTE_TEX
#define CG_PALETTE_TEX
uniform usampler2D cg_palette_tex;
#endif
uniform int frameCounter;
uniform float frameTime;

// The ground's height in a 4 x 4 block cell of the Bridge's map (see far_height in program/far_shadow.csh).
float ground_height(ivec2 cell) {
    ivec2 slot = cell & (far_size - 1);
    int i = slot.y * far_size + slot.x;
    uint w = texelFetch(cg_palette_tex, ivec2(i & 4095, 816 + (i >> 12)), 0).r;
    uint place = uint((cell.x >> 9) & 15) | (uint((cell.y >> 9) & 15) << 4u);
    return (w & 0x80000000u) == 0u || ((w >> 16u) & 255u) != place ? far_unknown : float(w & 0xffffu) - 4096.0;
}

// The map's low corner (places) for a camera block.
ivec2 map_low(ivec3 cam) {
    return (cam.xz >> 4) - air_map_side / 2;
}

void store_map(ivec2 slot, vec4 value) {
    imageStore(colorimg13, air_map_at + slot, value);
    // The first row and column again at the end, for reads that blend across the edge.
    if (slot.x == 0) {
        imageStore(colorimg13, air_map_at + ivec2(air_map_side, slot.y), value);
    }
    if (slot.y == 0) {
        imageStore(colorimg13, air_map_at + ivec2(slot.x, air_map_side), value);
    }
    if (slot == ivec2(0)) {
        imageStore(colorimg13, air_map_at + ivec2(air_map_side), value);
    }
}

void main() {
    ivec2 slot = ivec2(gl_GlobalInvocationID.xy);
    ivec2 low = map_low(cameraPositionInt);
    ivec2 place = low + ((slot - low) & (air_map_side - 1));
    ivec2 then = place - map_low(previousCameraPositionInt);
    bool entered = any(lessThan(then, ivec2(0))) || any(greaterThanEqual(then, ivec2(air_map_side)));
    int turn = int(gl_WorkGroupID.x + gl_WorkGroupID.y * 3u + uint(frameCounter)) & 7;
    if (turn == 0 || entered) {
        float mean = 0.0;
        float lowest = 1e4;
        float known = 0.0;
        for (int i = 0; i < 16; i++) {
            float h = ground_height(place * 4 + ivec2(i & 3, i >> 2));
            if (far_known(h)) {
                mean += h;
                lowest = min(lowest, h);
                known += 1.0;
            }
        }
        imageStore(colorimg13, air_heights_at + slot,
                   known > 0.0 ? vec4(mean / known, lowest, place_mark(place)) : vec4(0.0, 0.0, -1.0, -1.0));
    }
    if (turn != 4 && !entered) {
        return;
    }
    // The low ground round it: an average that counts the lowest places most (each 7 blocks up counts e times less),
    // and the nearer ones more.
    float sum = 0.0;
    float weight = 0.0;
    float mean = 0.0;
    float mean_weight = 0.0;
    vec2 here = vec2(0.0);
    vec2 wet = vec2(0.0);
    vec4 own = imageLoad(colorimg13, air_heights_at + slot);
    float zero = own.z < 0.0 ? 63.0 : own.y; // the exponents stay small counted from here
    float all_near = 0.0;
    for (int y = -4; y <= 4; y++) {
        for (int x = -4; x <= 4; x++) {
            ivec2 there = place + ivec2(x, y);
            float close = exp(-float(x * x + y * y) / 3.0);
            all_near += close;
            vec4 h = imageLoad(colorimg13, air_heights_at + (there & (air_map_side - 1)));
            if (h.zw != place_mark(there)) {
                continue;
            }
            float near = exp(-float(x * x + y * y) / 6.0);
            sum += near * exp(clamp((zero - h.y) / 7.0, -20.0, 20.0));
            weight += near;
            mean += near * h.x;
            mean_weight += near;
            wet += vec2((1.0 - smoothstep(62.5, 65.0, h.y)) * (1.0 - smoothstep(3.0, 8.0, h.x - h.y)), 1.0) * close;
            here += vec2(h.y + min(0.4 * (h.x - h.y), 3.0), 1.0) * exp(-float(x * x + y * y) / 0.7);
        }
    }
    vec4 result = vec4(63.0, 0.0, 0.0, 63.0);
    if (weight > 0.0) {
        float floor_y = zero - 7.0 * log(sum / weight);
        // How well the land round here is known: 0 where it isn't, all of it two places inside what is, so mist never ends
        // at a wall there.
        float known = smoothstep(0.5, 0.95, wet.y / all_near);
        result = vec4(floor_y, max(mean / mean_weight - floor_y, 0.0), known * (1.0 + wet.x / max(wet.y, 1e-6)),
                here.y > 1e-3 ? here.x / here.y : floor_y);
    }
    if (!entered) {
        // The land far off is read in bit by bit, in pieces 64 blocks wide: what a piece changes comes in over two seconds
        // or so. (A step is never too small for the image to keep, or it would stop short.)
        vec4 was = imageLoad(colorimg13, air_map_at + slot);
        if (all(lessThan(abs(was), vec4(4096.0)))) {
            if (was.z <= 0.0) {
                was.xyw = result.xyw; // nothing shows here yet: only how much of it does has to grow
            } else if (weight <= 0.0) {
                result.xyw = was.xyw;
            }
            vec4 by = result - was;
            float share = clamp(1.0 - exp(-8.0 * frameTime / 0.8), 0.0, 0.5);
            result = was + sign(by) * min(abs(by), max(abs(by) * share, vec4(0.07, 0.07, 0.002, 0.07)));
        }
    }
    store_map(slot, result);
    // The highest any mist can stand within three places (program/air_volume.csh leaves out all that is over it): a bank
    // rises at most 8 blocks and two fifths of the relief over the low ground, a wisp 3.5 over its own.
    float top = result.z > 0.0 ? max(result.x + 8.0 + 0.4 * min(result.y, 40.0), result.w + 3.5) : -1000.0;
    for (int y = -3; y <= 3; y++) {
        for (int x = -3; x <= 3; x++) {
            vec4 m = imageLoad(colorimg13, air_map_at + ((slot + ivec2(x, y)) & (air_map_side - 1)));
            if (m.z > 0.0 && all(lessThan(abs(m), vec4(4096.0)))) {
                top = max(top, max(m.x + 8.0 + 0.4 * min(m.y, 40.0), m.w + 3.5));
            }
        }
    }
    imageStore(colorimg13, air_tops_at + slot, vec4(top + 2.0)); // (and a little for what still eases in)
}
