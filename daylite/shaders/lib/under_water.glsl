// The water about you while your eye is in it: what a look through it loses and gains, the light that comes down to what
// lies there, and the sun's shafts.
//
// The shafts are a small map of their own (program/shafts.csh), a disc with the sun in its middle that holds every way you
// could look: how much light the water sends you from there, with the shade of whatever floats over you cut out of it. So a
// pixel reads them once, however far it sees, and they stand still while you turn your head.

#if !defined LIB_UNDER_WATER
#define LIB_UNDER_WATER

#include "/lib/settings.glsl"
#include "/lib/common.glsl"
#include "/lib/globals.glsl"
#include "/lib/water_color.glsl"
#include "/lib/water.glsl"
#include "/lib/water_maps.glsl"
#include "/lib/far_shadow.glsl"

uniform int isEyeInWater;
uniform ivec2 eyeBrightnessSmooth;
#if !defined CG_PALETTE_TEX
#define CG_PALETTE_TEX
uniform usampler2D cg_palette_tex;
#endif

const float shafts_reach = 40.0; // blocks

// What the light loses a block on its way down (the sky's comes in from all sides, a fifth further than straight down).
const vec3 water_down = water_extinction * 1.2;

// The top of the ground in a cell of the Bridge's far heights (lib/far_shadow.glsl has how they lie in the texture). Water
// is no part of it: under a lake it is the bed's. far_unknown where nobody has been.
float bed_top(ivec2 cell) {
    ivec2 slot = cell & (far_size - 1);
    int i = slot.y * far_size + slot.x;
    uint w = texelFetch(cg_palette_tex, ivec2(i & 4095, 816 + (i >> 12)), 0).r;
    return (w & 0x80000000u) == 0u ? far_unknown : float(w & 0xffffu) - 4096.0;
}

// Whether nothing but water and air is over your eye.
bool open_above_eye() {
    float top = bed_top(ivec2(floor(vec2(cameraPositionInt.xz) / far_cell)));
    return far_known(top) && top < cameraPosition.y;
}

// How far under a place the bed is (blocks, 1 to 40), smooth from cell to cell.
float bed_below(vec3 scene) {
    vec2 at = (vec2(cameraPositionInt.xz) + cameraPositionFract.xz + scene.xz) / far_cell - 0.5;
    ivec2 cell = ivec2(floor(at));
    vec2 f = at - vec2(cell);
    float level = scene.y + cameraPosition.y;
    vec4 h = vec4(bed_top(cell), bed_top(cell + ivec2(1, 0)), bed_top(cell + ivec2(0, 1)), bed_top(cell + ivec2(1, 1)));
    // (What stands up out of the water there, a dock or an island, counts as a bank just under it.)
    vec4 deep = clamp(level - h, 1.0, 40.0);
    return mix(mix(deep.x, deep.y, f.x), mix(deep.z, deep.w, f.x), f.y);
}

// Blocks of water over a place, for whoever is in the same water: Minecraft's sky light loses a step a block on its way
// down, so what is left of it at your eye tells how far up the surface is. Where none is left, the sea's own level does.
float water_over(vec3 scene) {
    float level = float(eyeBrightnessSmooth.y) / 240.0;
    float over_eye = 15.0 * (1.0 - level) - 0.6;
    if (level < 0.1) {
        float down = open_above_eye() ? max(over_eye, 63.0 - cameraPosition.y) : over_eye;
        over_eye = mix(down, over_eye, smoothstep(0.0, 0.1, level));
    }
    return max(over_eye - scene.y, 0.0);
}

// The sky's light on something under water: how much of it gets there (1 in the air), with Minecraft's own sky light
// (sky, 0..1) put back to what it is at the surface. That one only gets darker on its way down, a step a block, so shade on
// the bed went grey and brown where it should be a deep blue.
vec3 sky_down_to(vec3 scene, inout float sky) {
    if (isEyeInWater != 1) {
        return vec3(1.0);
    }
    float over = water_over(scene);
    if (over > 14.4 && eyeBrightnessSmooth.y < 16 && !open_above_eye()) {
        return vec3(1.0); // a flooded cave
    }
    sky = min(sky + over / 15.0, 1.0);
    return exp(-water_down * over);
}

#if defined SUNLIGHT && defined SUN_SHADOWS
// Across the look to the sun: the disc's two axes.
mat2x3 shafts_axes() {
    vec3 a = normalize(cross(g_light_dir.xyz, vec3(0.0, 0.0, 1.0)));
    return mat2x3(a, cross(g_light_dir.xyz, a));
}
#endif

// The bed as the water's surface mirrors it to an eye under it, where the screen doesn't show it: from is on the surface, r
// the way down. A plain floor of sand and weed at the depth the ground's heights give, in the sun: what matters is how the
// waves turn the look, down to the near bright floor here, out into the dark there.
vec3 bed_in_mirror(vec3 from, vec3 r, out float dist) {
    float deep = bed_below(from);
    deep = bed_below(from + r * (0.7 * deep / max(-r.y, 0.15)));
    dist = min(deep / max(-r.y, 0.02), 64.0);
    vec3 light = g_light_color.rgb * max(g_light_dir.y, 0.0) + g_sky_up.rgb;
    return light * exp(-water_down * deep) * vec3(0.115, 0.14, 0.09);
}

#if !defined WRITE_SHAFTS
// A colour seen dist blocks off through the water about you.
vec3 through_water(vec3 color, vec3 dir, float dist) {
    color = water_inside(color, dir, min(dist, 96.0), water_light_around(float(eyeBrightnessSmooth.y) / 240.0));
#if defined SUNLIGHT && defined SUN_SHADOWS
    vec2 side = dir * shafts_axes();
    float far_from_sun = sqrt(acos(clamp(dot(dir, g_light_dir.xyz), -1.0, 1.0)) / PI);
    vec3 shafts = disc_read(shafts_origin, disc_size, side * (far_from_sun / max(length(side), 1e-4))).rgb;
    color += shafts * (1.0 - exp(-0.1 * dist));
#endif
    return color;
}
#endif

#endif
