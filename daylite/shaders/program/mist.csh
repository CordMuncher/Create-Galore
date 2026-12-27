// Where mist can lie (lib/mist.glsl): the land's low ground round the camera, from the ground heights the Create Galore
// Bridge hands over (lib/far_shadow.glsl), an eighth of the map a frame. For each place, over the land within 72 blocks of
// it: where the low ground is (mist runs downhill and gathers there, so a hill's top is far over its valley's floor), how
// much the land rises over it (how much of a valley it is), and how much of it is water. All of that is spread over several
// places, so nothing shows where one ends. Then whether the sun or the moon gets down to the mist there, past the hills and
// the clouds. Places nothing is known of (no Bridge, no Distant Horizons, not read yet) have none.

#include "/lib/settings.glsl"
#include "/lib/common.glsl"
#include "/lib/view.glsl"
#include "/lib/mist.glsl"
#include "/lib/far_shadow.glsl"

layout(local_size_x = 8, local_size_y = 8) in;
const ivec3 workGroups = ivec3(8, 1, 1);

layout(rgba16f) writeonly uniform image2D cg_sky_img;
#if !defined CG_PALETTE_TEX
#define CG_PALETTE_TEX
uniform usampler2D cg_palette_tex;
#endif
uniform float frameTime;

// The ground's height in a 4 x 4 block cell of the Bridge's map (see far_height in program/far_shadow.csh). The sea's is its
// floor there; mist lies on its surface.
float ground_height(ivec2 cell) {
    ivec2 slot = cell & (far_size - 1);
    int i = slot.y * far_size + slot.x;
    uint w = texelFetch(cg_palette_tex, ivec2(i & 4095, 816 + (i >> 12)), 0).r;
    uint place = uint((cell.x >> 9) & 15) | (uint((cell.y >> 9) & 15) << 4u);
    return (w & 0x80000000u) == 0u || ((w >> 16u) & 255u) != place ? far_unknown : float(w & 0xffffu) - 4096.0;
}

void store(ivec2 slot, vec4 value) {
    for (int i = 0; i < 4; i++) {
        ivec2 at = slot + 1;
        if ((i & 1) != 0) {
            at.x = slot.x == 0 ? mist_places + 1 : slot.x == mist_places - 1 ? 0 : -1;
        }
        if ((i & 2) != 0) {
            at.y = slot.y == 0 ? mist_places + 1 : slot.y == mist_places - 1 ? 0 : -1;
        }
        if (at.x >= 0 && at.y >= 0) {
            imageStore(cg_sky_img, mist_origin + at, value);
        }
    }
}

void main() {
    ivec2 slot = ivec2(gl_GlobalInvocationID.xy) + ivec2(0, (frameCounter & 7) * 8);
    if (any(greaterThanEqual(slot, ivec2(mist_places)))) {
        return;
    }
    ivec2 low = (cameraPositionInt.xz >> 5) - mist_places / 2;
    ivec2 place = low + mist_slot(slot - low);
    ivec2 middle = place * 8 + 4; // in the heights' cells
    // The low ground round it: an average that counts the lowest land most (each 7 blocks up counts e times less).
    float sum = 0.0;
    float weight = 0.0;
    float mean = 0.0;
    float water = 0.0;
    float whole = 0.0;
    float zero = 1e4;
    for (int y = -6; y <= 6; y++) {
        for (int x = -6; x <= 6; x++) {
            float near = exp(-float(x * x + y * y) / 11.0);
            whole += near;
            float h = ground_height(middle + ivec2(x, y) * 3);
            if (!far_known(h)) {
                continue;
            }
            water += near * (1.0 - smoothstep(60.5, 62.5, h));
            h = max(h, 62.0);
            zero = zero > 9e3 ? h : zero; // the exponents stay small counted from here
            sum += near * exp(clamp((zero - h) / 7.0, -20.0, 20.0));
            mean += near * h;
            weight += near;
        }
    }
    vec4 result = vec4(63.0, 8.0, 0.0, 1.0);
    if (weight > 0.0) {
        float floor_y = zero - 7.0 * log(sum / weight);
        float relief = max(mean / weight - floor_y, 0.0);
        float valley = smoothstep(4.0, 30.0, relief);
        // More banks the deeper the valley, few on a plain; none where the land isn't known. Over a lake and along a shore it
        // lies in low wisps, also under a cliff: a tall bank there would hide the shore. The open sea has next to none, and by
        // day no water has: what the rain leaves behind stays over the land.
        water /= weight;
        float by_day = g_light_dir.w * smoothstep(0.3, 0.6, g_light_dir.y);
        float cover = 0.41 + 0.41 * valley;
        cover = mix(cover, mix(0.55, 0.1, max(smoothstep(0.7, 1.0, water), by_day)), smoothstep(0.1, 0.6, water));
        float tall = mix(8.0 + 0.4 * min(relief, 40.0), 7.0, smoothstep(0.0, 0.25, water));
        result = vec4(floor_y, tall, cover * smoothstep(0.5, 0.95, weight / whole), 1.0);
    }
    vec3 at = vec3(vec2(middle * 4 - cameraPositionInt.xz) - cameraPositionFract.xz, 0.0).xzy;
    at.y = result.x + 0.6 * result.y - cameraPosition.y;
    result.w = 0.5 * (far_sun(at + vec3(8.0, 0.0, 8.0)).x + far_sun(at - vec3(8.0, 0.0, 8.0)).x) * cloud_shadow(at);
    // The land far off is read in bit by bit, in pieces 64 blocks wide: what a piece changes comes in over two seconds or
    // so. (A step is never too small for the image to keep, or it would stop short.)
    vec4 was = texelFetch(cg_sky_tex, mist_origin + slot + 1, 0);
    if (all(lessThan(abs(was), vec4(4096.0))) && abs(was.x - result.x) < 48.0) {
        vec4 by = result - was;
        float share = clamp(1.0 - exp(-8.0 * frameTime / 0.8), 0.0, 0.5);
        result = was + sign(by) * min(abs(by), max(abs(by) * share, vec4(0.13, 0.07, 0.002, 0.002)));
    }
    store(slot, result);
}
