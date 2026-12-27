// The water's small maps, all of them whole every frame (lib/water_maps.glsl).

#include "/lib/settings.glsl"
#include "/lib/common.glsl"
#include "/lib/view.glsl"
#include "/lib/globals.glsl"
#include "/lib/frame.glsl"
#include "/lib/world.glsl"
#include "/lib/far_shadow.glsl"
#include "/lib/sky_mirror.glsl"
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

const int lines_first = 4;     // the two bands that draw them: ripples 0.9 and 0.45 blocks from crest to crest
const int lines_last = 5;
const float lines_weight[2] = float[](1.0, 0.6);
const float lines_span = 16.0; // after which both repeat (the waves' grid)
const float lines_deep = 4.0;  // how far down the light is followed: where these waves draw a net with few crossings

// Those waves' slope at a point of their grid, along the wind and across it.
vec2 lines_slope(vec2 q) {
    vec2 slope = vec2(0.0);
    for (int k = lines_first; k <= lines_last; k++) {
        vec4 t = (textureLod(cg_water_waves, wave_uv(q, k), 0.0) * 2.0 - 1.0) * wave_tex_peak;
        float swing = wave_swing(k);
        vec2 s = t.xy * cos(swing) + t.zw * sin(swing);
        slope += vec2(s.x, (k & 1) == 0 ? s.y : -s.y) * (wave_steep[k] * lines_weight[k - lines_first]);
    }
    return slope * min(WATER_WAVES, 1.2);
}

// And how it changes from place to place: along-along, along-across, across-across (per block).
vec3 lines_curve(vec2 q) {
    vec3 curve = vec3(0.0);
    for (int k = lines_first; k <= lines_last; k++) {
        float turn = fract(wave_swings[k] * (frameTimeCounter / 3600.0));
        vec3 c = (textureLod(cg_water_curve, vec3(wave_uv(q, k), turn + 0.5 / 16.0), 0.0).rgb * 2.0 - 1.0) * wave_curve_peak;
        curve += vec3(c.x, (k & 1) == 0 ? c.y : -c.y, c.z) * (wave_steep[k] * lines_weight[k - lines_first] * length(vec2(wind_way)) / wave_span[k]);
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
    focus *= 1.07; // (what the bright lines' roll-off took)
    imageStore(cg_sky_img, lines_origin + texel, vec4(focus, 0.0, 0.0, 1.0));
}

#endif

#if defined WATER_DISCS

#include "/lib/shadow.glsl"

layout(local_size_x = 8, local_size_y = 8) in;
const ivec3 workGroups = ivec3(32, 40, 1);

// The mirrored sky up a direction: painted in today's weather, by night with the moon's glow, and the clouds on it. No
// stars and no disc: broken up by the waves they would only sparkle, and the road of light has the disc's.
vec3 mirrored(vec3 dir, bool soft) {
    vec3 c = sky_look(sky_air_seen(dir), dir);
    if (g_night > 0.0) {
        c += moon_glow(dir, air_transmittance(camera_radius(cameraPosition.y), dir.y)) * (1.0 - rainStrength);
    }
#if defined VOLUME_CLOUDS
    if (clouds_here()) {
        vec4 clouds = soft ? mirror_read(mirror_place(dir, mirror_soft_size), mirror_soft_origin, mirror_soft_size)
                           : mirror_read(mirror_place(dir, mirror_size), mirror_origin, mirror_size);
        vec3 all_of = c * clouds.a + clouds.rgb;
        // A cloud brighter than the sky round it stands out less in the water (lib/sky_mirror.glsl).
        float over = clamp(luminance(all_of) / max(luminance(c), 1e-5) - 1.0, 0.0, 1.0);
        c = mix(c, all_of, mix(1.0, mirror_cloud_share, over));
    }
#endif
    return c;
}

// The direction up at a disc's texel: the height goes with the square of how far in from the rim it is.
vec3 disc_dir(ivec2 texel, int size) {
    vec2 v = (vec2(texel) + 0.5 - float(size / 2)) / float(size / 2 - 1);
    float out_there = min(length(v), 1.0);
    float up = sqr(1.0 - out_there);
    vec2 way = length(v) > 1e-4 ? normalize(v) : vec2(1.0, 0.0);
    return vec3(way.x * sqrt(1.0 - up * up), up, way.y * sqrt(1.0 - up * up));
}

// How much room the swell has: it builds where the water is open for some 20 blocks, up-wind above all. (By how much of that
// ground is water, so a dock or a hull out on it takes next to nothing.)
float swell_room(vec2 at, float level) {
    vec2 up_wind = -normalize(vec2(wind_way));
    float room = 0.0;
    for (int k = 0; k < 15; k++) {
        float turn = float(k) * 2.39996;
        vec2 off = vec2(cos(turn), sin(turn)) * 18.0 * sqrt((float(k) + 0.5) / 15.0) + up_wind * 6.0;
        float h = ground_at(at + off);
        room += !far_known(h) || h < level ? 1.0 / 15.0 : 0.0;
    }
    return smoothstep(0.3, 0.8, room);
}

void main() {
    ivec2 texel = ivec2(gl_GlobalInvocationID.xy);
    if (texel.y < 64) {
        // A quarter of the sky's rows a frame: it changes slowly.
        texel.y = texel.y * 4 + (frameCounter & 3);
        imageStore(cg_sky_img, sky_disc_origin + texel, vec4(mirrored(disc_dir(texel, sky_disc_size), false), 1.0));
        return;
    }
    texel.y -= 64;
    if (texel.y >= disc_size) {
        // Under the wind and the land: what the sun does, and the soft sky beside it.
        texel.y -= disc_size;
        if (texel.x >= soft_disc_origin.x) {
            texel.x -= soft_disc_origin.x;
            if (all(lessThan(texel, ivec2(soft_disc_size)))) {
                imageStore(cg_sky_img, soft_disc_origin + texel, vec4(mirrored(disc_dir(texel, soft_disc_size), true), 1.0));
            }
        } else if (texel.y < 128) {
            vec2 v = (vec2(texel) + 0.5 - float(disc_size / 2)) / float(disc_size / 2 - 1);
            vec2 at = normalize(v + vec2(1e-6, 0.0)) * skyline_far(min(length(v), 1.0) * 64.0);
            vec3 scene = vec3(at.x, level_over(ground_at(at)) - cameraPosition.y, at.y);
            vec2 land = far_sun(scene);
#if defined SHADOW_MAP
            float in_map = length((shadowProjection * vec4((shadowModelView * vec4(scene, 1.0)).xyz, 1.0)).xy);
            land.x = mix(land.y, land.x, smoothstep(0.75, 0.98, in_map));
#endif
            imageStore(cg_sky_img, sun_disc_origin + texel, vec4(land.x, 0.0, 0.0, 1.0));
        }
        return;
    }
    vec2 v = (vec2(texel & (disc_size - 1)) + 0.5 - float(disc_size / 2)) / float(disc_size / 2 - 1);
    float out_there = min(length(v), 1.0);
    vec2 way = normalize(v + vec2(1e-6, 0.0));
    float row = out_there * 64.0;
    if (texel.x >= disc_size) {
        // The skyline's strip (as the last frame left it), laid out as a disc.
        float round_it = atan(way.y, way.x) / TAU;
        vec2 at = vec2((round_it - floor(round_it)) * float(skyline_size.x - 2) + 1.0, clamp(row, 0.0, float(skyline_size.y - 1)) + 0.5);
        imageStore(cg_sky_img, wind_disc_origin + texel, textureLod(cg_sky_tex, (at + vec2(skyline_origin)) / vec2(sky_atlas_size), 0.0));
        return;
    }
    float far_off = skyline_far(row);
    vec3 scene = vec3(way.x * far_off, 0.0, way.y * far_off);
    float level = level_over(ground_at(scene.xz));
    scene.y = level - cameraPosition.y;
    // A gust narrower than the map can hold counts as the average one.
    float gust = water_gust(scene, (far_off + skyline_step) * (skyline_grow - 1.0));
    imageStore(cg_sky_img, wind_disc_origin + texel, vec4(gust, water_chop(scene), swell_room(scene.xz, level), cloud_shadow(scene)));
}

#endif
