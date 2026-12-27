// The bloom: five ever smaller blurred copies of the frame (BLOOM_DOWN 1..5, each from the one before), then back
// up (BLOOM_UP 4..1), each adding the smaller one, softly spread, to its own. All in one image (cg_bloom_img, the way
// down in its left half, the way up in its right), level k stacked above level k - 1 (see lib/bloom.glsl). The first copy
// has a quarter of the frame's width: four blended looks see all of the 4 x 4 pixels under one of its texels, so nothing is
// missed, and a copy of half the width, four times the work, would only add a rim two pixels wide.
//
// The first copy also takes in the bloom fog: far things count more in it the darker and murkier it is (none by
// day out in the open; dusk, night, caves, under water, rain), so far lights and far surfaces turn into a soft glow
// while the frame itself stays as it was. It starts slowly (a twentieth at 32 blocks, a quarter at 64, three
// quarters at 128), so what is near stays clear. Bright pixels are weighed down in the first copy, so a single
// sparkling pixel doesn't flicker into a blob, while big bright patches (lava, fire, glowstone) bloom more,
// twice as much again in the Nether, where lava and fire light the world.
//
// And it is the glow of the lamps: every flame counts for more than its light, near by for a halo a few blocks wide, far
// off, where it is a few pixels, for a small round light.

#include "/lib/settings.glsl"
#include "/lib/bloom.glsl"
#include "/lib/globals.glsl"
#if defined BLOOM_DOWN && BLOOM_DOWN == 1
#include "/lib/bad_frame.glsl"
#include "/lib/buffers.glsl"
#endif

layout(local_size_x = 8, local_size_y = 8) in;

#if defined BLOOM_DOWN
#define BLOOM_LEVEL BLOOM_DOWN
#else
#define BLOOM_LEVEL BLOOM_UP
#endif
const int level = BLOOM_LEVEL;
// A thread per texel of the level (Iris divides by the work group's size itself).
#if BLOOM_LEVEL == 1
const vec2 workGroupsRender = vec2(0.25, 0.25);
#elif BLOOM_LEVEL == 2
const vec2 workGroupsRender = vec2(0.125, 0.125);
#elif BLOOM_LEVEL == 3
const vec2 workGroupsRender = vec2(0.0625, 0.0625);
#elif BLOOM_LEVEL == 4
const vec2 workGroupsRender = vec2(0.03125, 0.03125);
#else
const vec2 workGroupsRender = vec2(0.015625, 0.015625);
#endif

layout(rgba16f) writeonly uniform image2D cg_bloom_img;

#if defined BLOOM_DOWN
#if BLOOM_DOWN == 1
uniform sampler2D depthtex0;
uniform sampler2D colortex1;
uniform sampler2D colortex2; // how much a surface glows (lib/buffers.glsl)
uniform float near;
uniform float far;
uniform float rainStrength;
uniform int isEyeInWater;
uniform ivec2 eyeBrightnessSmooth;
#endif
#endif

#if defined BLOOM_DOWN && BLOOM_DOWN == 1
// How far off the point at a window position (0..1) is, from the depth buffer (render size).
float distance_at(vec2 uv) {
    ivec2 texel = ivec2(uv * render_size());
    float d = texelFetch(depthtex0, clamp(texel, ivec2(0), ivec2(render_size()) - 1), 0).r;
    if (d >= 1.0) {
        return far;
    }
    return 2.0 * near * far / (far + near - (2.0 * d - 1.0) * (far - near));
}

// How much more a flame blooms than its light: near by, and far off at night.
const float near_glow = 5.0;
const float far_glow = 100.0;

// How much a lamp's flame at a window position adds to the bloom: how much the surface glows by itself (a wall or a
// lantern's metal gets as bright in a crowd of lamps, and every small change in the light on it would be a flash) and how
// far off it is. Blended between the pixels, without the upscaler's jitter: its picture stands still while the buffers
// here shift under it, and a lamp before the sky would come and go with them.
float flame_glow(vec2 uv, float near_share) {
    vec2 at = uv * render_size() + vec2(cg_dlss_jitter_x, cg_dlss_jitter_y) - 0.5;
    ivec2 low = ivec2(floor(at));
    vec2 f = at - vec2(low);
    float sum = 0.0;
    for (int i = 0; i < 4; i++) {
        ivec2 o = ivec2(i & 1, i >> 1);
        ivec2 q = clamp(low + o, ivec2(0), ivec2(render_size()) - 1);
        float glow = 0.0; // (the sky has none, Distant Horizons' lamps do)
        float drawing;
        if (texelFetch(colortex1, q, 0).a > 0.0) {
            read_glow_code(unpack_two(texelFetch(colortex2, q, 0).z).y, glow, drawing);
            glow = smoothstep(0.1, 0.4, glow);
        }
        if (glow > 0.0) {
            vec2 w = mix(1.0 - f, f, vec2(o));
            float far_off = smoothstep(30.0, 80.0, distance_at((vec2(q) + 0.5) / render_size()));
            sum += w.x * w.y * glow * mix(near_glow * near_share, far_glow * g_night, far_off);
        }
    }
    return sum;
}

// How strong the bloom fog is: 0 by day in the open, 1.5 as the sun sets rising to 3 at night, more in rain and
// caves, most under water.
float murk() {
    float open = float(eyeBrightnessSmooth.y) / 240.0;
    float night = 1.5 * (1.0 - smoothstep(0.0, 0.04, g_sun_dir.w)) + 1.5 * (1.0 - smoothstep(-0.37, 0.0, g_sun_dir.w));
#if defined NO_SKY_LIGHT
    night = 3.0;
    open = 1.0;
#endif
    if (isEyeInWater == 1) {
        return 8.0;
    }
    return (night + 4.0 * rainStrength * rainStrength) * open + 6.0 * (1.0 - open);
}

// How much of the bloom fog a point that far off takes (0..1).
float fog_share(float d) {
    return sqr(sqr(1.0 - exp(-d / 50.0)));
}

// How much more a bright patch blooms: measured on the 4 x 4 average, so a lone hot pixel hardly counts. Lava's
// average is about 5, glowstone's 7, sunlit snow under 3 (none).
#if defined WORLD_NETHER
const float hot_bloom = 2.0;
#else
const float hot_bloom = 1.0;
#endif
// How bright the sky can be in the bloom: the sun's disc blooms as a tight glow instead of searing a wide patch.
const float sky_bloom_cap = 4.0;
#endif

void main() {
    ivec2 texel = ivec2(gl_GlobalInvocationID.xy);
    ivec2 size = bloom_size(level);
    if (any(greaterThanEqual(texel, size))) {
        return;
    }
    vec2 uv = (vec2(texel) + 0.5) / vec2(size); // in this level's rectangle

#if defined BLOOM_DOWN
    // Four blended looks one texel of the bigger level apart on the diagonals: a 4 x 4 box.
    vec2 step_uv = 1.0 / vec2(bloom_size(level - 1));
    vec3 sum = vec3(0.0);
    float weight = 0.0;
#if BLOOM_DOWN == 1
    float fogginess = murk();
    vec3 lamps_glow = vec3(0.0);
    // By day out in the open a lamp's glow is lost in the light.
    float near_share = 1.0 - smoothstep(0.0, 0.9, float(eyeBrightnessSmooth.y) / 240.0 * (1.0 - g_night));
    bool glowing = near_share > 0.0 || g_night > 0.0;
#endif
    for (int i = 0; i < 4; i++) {
        vec2 o = vec2((i & 1) == 0 ? -1.0 : 1.0, (i & 2) == 0 ? -1.0 : 1.0);
        vec2 at = uv + o * step_uv;
#if BLOOM_DOWN == 1
        vec3 c = frame_at(at);
        if (bad_value(c)) {
            c = vec3(0.0); // one such pixel would spread over the whole bloom
            note_bad(BAD_AFTER_DLSS);
        }
        float distance = distance_at(at + vec2(cg_dlss_jitter_x, cg_dlss_jitter_y) / render_size());
        float lum = luminance(c);
        float boost = 1.0 + fogginess * fog_share(distance);
        c *= boost;
        if (distance >= far) {
            c *= min(1.0, sky_bloom_cap / max(luminance(c), 1e-4)); // the sun: its glow, not a glare
        }
        float w = 1.0 / (1.0 + luminance(c) * 0.25);
        // The flames' own glow, counted beside the weights above, which would take a far lamp for a lone sparkle (it is
        // steady: never under a pixel and a half, lib/far_lights.glsl).
        if (glowing && lum > 0.6) {
            // (A flame's: amber, or a soul flame's blue. A white lamp's light is wide enough by itself.)
            float flame = smoothstep(0.2, 0.6, 1.0 - min(c.r, c.b) / max(max(c.r, c.b), 1e-4));
            lamps_glow += c / luminance(c) * flame * smoothstep(0.6, 1.2, lum) * flame_glow(at, near_share);
        }
#else
        vec3 c = bloom_down_at(level - 1, at);
        float w = 1.0;
#endif
        sum += c * w;
        weight += w;
    }
    vec3 average = sum / weight;
#if BLOOM_DOWN == 1
    average *= 1.0 + hot_bloom * smoothstep(2.5, 8.0, luminance(average));
    average += 0.25 * lamps_glow;
#elif BLOOM_DOWN == 2
    // What is still this bright over 8 x 8 pixels is no far lamp: a lake of lava gets no more than its own glow.
    average *= min(1.0, 12.0 / max(luminance(average), 1e-4));
#endif
    imageStore(cg_bloom_img, bloom_texel(level, texel), vec4(average, 1.0));
#else
    // This level plus the smaller one, spread over a tent of 3 x 3 of its texels.
    vec2 step_uv = 1.0 / vec2(bloom_size(level + 1));
    vec3 smaller = vec3(0.0);
    for (int y = -1; y <= 1; y++) {
        for (int x = -1; x <= 1; x++) {
            float w = (x == 0 ? 2.0 : 1.0) * (y == 0 ? 2.0 : 1.0) / 16.0;
            vec2 at = uv + vec2(x, y) * step_uv;
            smaller += w * (level + 1 == bloom_levels ? bloom_down_at(level + 1, at) : bloom_up_at(level + 1, at));
        }
    }
    vec3 own = bloom_down_at(level, uv);
    float share = level == 1 ? 2.0 : 1.0; // (bloom_sum in lib/bloom.glsl)
    imageStore(cg_bloom_img, bloom_texel(level, texel) + ivec2(imageSize(cg_bloom_img).x / 2, 0), vec4(share * own + smaller, 1.0));
#endif
}
