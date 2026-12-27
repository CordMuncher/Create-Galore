// The water's small maps, all of them whole every frame (lib/water_maps.glsl).

#include "/lib/settings.glsl"
#include "/lib/common.glsl"
#include "/lib/view.glsl"
#include "/lib/globals.glsl"
#include "/lib/frame.glsl"
#include "/lib/world.glsl"
#include "/lib/far_shadow.glsl"
#include "/lib/sky.glsl"
#include "/lib/waves.glsl"
#define WRITE_WATER_MAPS
#include "/lib/water_maps.glsl"

layout(rgba16f) uniform image2D cg_sky_img;

#if defined WATER_SKYLINE || defined WATER_DISCS
// The ground's height at a cell of the Bridge's far heights, as program/far_shadow.csh reads it (water isn't ground: where
// there is water it is the bed's).
float ground_at(vec2 blocks) {
    ivec2 cell = ivec2(floor((vec2(cameraPositionInt.xz) + cameraPositionFract.xz + blocks) / far_cell));
    ivec2 slot = cell & (far_size - 1);
    int i = slot.y * far_size + slot.x;
    uint w = texelFetch(cg_palette_tex, ivec2(i & 4095, 816 + (i >> 12)), 0).r;
    uint place = uint((cell.x >> 9) & 15) | (uint((cell.y >> 9) & 15) << 4u);
    return (w & 0x80000000u) == 0u || ((w >> 16u) & 255u) != place ? far_unknown : float(w & 0xffffu) - 4096.0;
}

// The level of the water over a bed that high: the sea's, or that of a lake higher up, a little over its bed.
float level_over(float bed) {
    return bed > 62.0 && bed < 1e4 ? bed + 1.0 : 63.0;
}
#endif

#if defined WATER_SKYLINE

// A direction round you at a time, one thread for each step out.
layout(local_size_x = 64) in;
const ivec3 workGroups = ivec3(256, 1, 1);

const int looks = 4;               // at the ground between one step and the next
const float skyline_none = -1.0;   // nothing stands there
shared float s_high[64];           // the highest ground of the step
shared float s_low[64];            // the lowest: the bed, where there is water

void main() {
    int i = int(gl_LocalInvocationID.x);
    ivec2 texel = ivec2(int(gl_WorkGroupID.x), i);
    float a = (float(texel.x) - 0.5) / float(skyline_size.x - 2) * TAU;
    vec2 way = vec2(cos(a), sin(a));
    float near = skyline_far(float(i));
    float next = skyline_far(float(i + 1));
    float high = far_unknown;
    float low = 1e5;
    for (int k = 0; k < looks; k++) {
        float h = ground_at(way * mix(near, next, (float(k) + 0.5) / float(looks)));
        if (far_known(h)) {
            high = max(high, h);
            low = min(low, h);
        }
    }
    s_high[i] = high;
    s_low[i] = low;
    barrier();
    memoryBarrierShared();
    float level = level_over(low);
    float rise = 0.0;
    float far_off = 1000.0;
    float under = level; // the land up to there: what stands far over all of it hangs in the sky
    for (int k = i + 1; k < 64; k++) {
        float h = s_high[k];
        if (h <= under - 40.0 || h > under + 90.0) {
            continue;
        }
        under = max(under, h);
        float d = 0.5 * (skyline_far(float(k)) + skyline_far(float(k + 1))) - near;
        float up = (h - level) / d;
        if (up > rise) {
            rise = up;
            far_off = d;
        }
    }
    vec4 now = vec4(rise, far_off, level, 0.0);
    // Eased over a few frames, so a hill the map's grid catches or misses as you move doesn't blink.
    vec4 was = imageLoad(cg_sky_img, skyline_origin + texel);
    bool usable = all(greaterThanEqual(was, vec4(-100.0))) && all(lessThanEqual(was, vec4(2000.0)));
    imageStore(cg_sky_img, skyline_origin + texel, usable ? mix(was, now, 0.25) : now);
}

#endif

#if defined WATER_LINES

layout(local_size_x = 10, local_size_y = 10) in;
const ivec3 workGroups = ivec3(19, 19, 1);

const int lines_first = 4;     // the bands that draw them: ripples 0.9, 0.45 and 0.22 blocks from crest to crest
const float lines_span = 16.0; // after which all three repeat (the waves' grid)
const float lines_deep = 3.5;  // how far down the light is followed: where these waves draw their lines sharpest

// Those waves' slope at a point of their grid, along the wind and across it.
vec2 lines_slope(vec2 q) {
    vec2 slope = vec2(0.0);
    for (int k = lines_first; k < wave_bands; k++) {
        vec4 t = (textureLod(cg_water_waves, wave_uv(q, k), 0.0) * 2.0 - 1.0) * wave_tex_peak;
        float swing = wave_swing(k);
        vec2 s = t.xy * cos(swing) + t.zw * sin(swing);
        slope += vec2(s.x, (k & 1) == 0 ? s.y : -s.y) * wave_steep[k];
    }
    return slope * min(WATER_WAVES, 1.2);
}

// And how it changes from place to place: along-along, along-across, across-across (per block).
vec3 lines_curve(vec2 q) {
    vec3 curve = vec3(0.0);
    for (int k = lines_first; k < wave_bands; k++) {
        float turn = fract(wave_swings[k] * (frameTimeCounter / 3600.0));
        vec3 c = (textureLod(cg_water_curve, vec3(wave_uv(q, k), turn + 0.5 / 16.0), 0.0).rgb * 2.0 - 1.0) * wave_curve_peak;
        curve += vec3(c.x, (k & 1) == 0 ? c.y : -c.y, c.z) * (wave_steep[k] * length(vec2(wind_way)) / wave_span[k]);
    }
    return curve * min(WATER_WAVES, 1.2);
}

// As caustic_focus (lib/waves.glsl), for one depth: the light through a spot of the surface, followed down, against how
// wide the spot it lands on is.
void main() {
    ivec2 texel = ivec2(gl_GlobalInvocationID.xy);
    const float way_len = length(vec2(wind_way));
    const vec2 along = vec2(wind_way) / way_len;
    vec3 l = vec3(dot(g_light_dir.xz, along), max(g_light_dir.y, 0.25), dot(g_light_dir.xz, vec2(-along.y, along.x)));
    l = normalize(l);
    vec2 q = (vec2(texel) - 0.5) / float(lines_size.x - 2) * lines_span;
    vec2 still = caustic_fall(vec2(0.0), l, lines_deep);
    vec2 over = caustic_fall(lines_slope(q), l, lines_deep);
    q -= (over - still) * way_len;
    vec2 slope = lines_slope(q);
    vec3 c = lines_curve(q);
    const float step = 0.004;
    vec2 fall = caustic_fall(slope, l, lines_deep);
    mat2 by_slope = mat2((caustic_fall(slope + vec2(step, 0.0), l, lines_deep) - fall) / step,
                         (caustic_fall(slope + vec2(0.0, step), l, lines_deep) - fall) / step);
    mat2 spread = mat2(1.0) + by_slope * mat2(c.x, c.y, c.y, c.z);
    float focus = 1.0 / max(abs(determinant(spread)), 1e-4);
    float more = max(focus - 1.0, 0.0);
    focus = min(focus, 1.0) + more / (1.0 + more / (caustic_top - 1.0));
    imageStore(cg_sky_img, lines_origin + texel, vec4(focus, 0.0, 0.0, 1.0));
}

#endif

#if defined WATER_DISCS

layout(local_size_x = 8, local_size_y = 8) in;
const ivec3 workGroups = ivec3(32, 16, 1);

void main() {
    ivec2 texel = ivec2(gl_GlobalInvocationID.xy);
    bool of_sky = texel.x < disc_size;
    vec2 v = (vec2(texel & (disc_size - 1)) + 0.5 - float(disc_size / 2)) / disc_radius;
    float out_there = length(v);
    vec2 way = v / max(out_there, 1e-4);
    out_there = min(out_there, 1.0);
    vec4 result;
    if (of_sky) {
        // The painted sky in today's weather, and by night the moon's glow. No stars and no disc: broken up by the waves
        // they would only sparkle, and the road of light has the disc's.
        float up = sqr(1.0 - out_there);
        vec3 dir = vec3(way.x * sqrt(1.0 - up * up), up, way.y * sqrt(1.0 - up * up));
        vec3 c = sky_look(sky_air_seen(dir), dir);
        if (g_night > 0.0) {
            c += moon_glow(dir, air_transmittance(camera_radius(cameraPosition.y), up)) * (1.0 - rainStrength);
        }
        result = vec4(c, 1.0);
    } else {
        float far_off = skyline_far(out_there * 64.0);
        vec3 scene = vec3(way.x * far_off, 0.0, way.y * far_off);
        // A gust narrower than the map can hold counts as the average one.
        float gust = water_gust(scene, (far_off + skyline_step) * (skyline_grow - 1.0));
        float level = level_over(ground_at(scene.xz));
        // The swell builds over 3 to 18 blocks of open water up-wind, as Vector has it, asked a little to each side too.
        vec2 up_wind = -normalize(vec2(wind_way));
        float room = 0.0;
        for (int k = 0; k < 12; k++) {
            float off = float(k % 4 + 1) * 4.5 - 1.5;
            vec2 aside = vec2(-up_wind.y, up_wind.x) * (float(k / 4) - 1.0) * 0.5;
            float h = ground_at(scene.xz + (up_wind + aside) * off);
            room += !far_known(h) || h < level ? 1.0 / 12.0 : 0.0;
        }
        result = vec4(gust, water_chop(scene), smoothstep(0.35, 1.0, room), 1.0);
    }
    imageStore(cg_sky_img, sky_disc_origin + texel, result);
}

#endif
