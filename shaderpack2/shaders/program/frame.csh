// The frame's own values, worked out once by one small work group for every later pass (see lib/globals.glsl): where
// the sun and the moon are, the light the one that lights the world gives, and the sky's light on surfaces facing
// up, sideways and down, from the sky view table (see program/sky.csh). The Nether has no sun and no sky: its
// light comes from its fog's colour, and from the lava below. The End has a still lilac light from above, from where
// Iris puts its shadow light (so it casts shadows through the shadow map), and a violet light from its sky everywhere
// else.
//
// The light on surfaces is set apart from the sky as you see it, and tuned to the look we follow (numbers are linear
// light, at the fixed exposure in lib/post.glsl):
// - the sun's: what gets through the air, times a warm colour that grows as the sun sinks (sun_high at noon, sun_low
//   at the horizon, mixed by the square root of its height's sine), so mid-afternoon is golden and evenings glow;
//   about 1.9, 1.1, 0.55 at noon and 2.7, 0.5, 0.05 a few degrees up;
// - the moon's: cool blue, about a tenth of the sun's (0.11, 0.16, 0.24 at its height, full);
// - the sky's: the air's own, pulled towards grey (sky_saturation, more by day, with a touch of warmth), brighter
//   and warmer as the sun sinks (the air alone dims too fast for the look) and on its own scale at night: about
//   0.28, 0.38, 0.53 facing up at noon, 0.06, 0.11, 0.23 under a full moon;
// - in rain the sun is mostly gone and the sky goes grey; under a closed sky of the Winds & Weather mod's weather
//   (lib/weather.glsl) the sky's light goes grey too.
// So sunlit and shaded parts differ in colour as well as in brightness: warm in the sun, blue in the shade (see
// lib/lighting.glsl for how they mix).

#define WRITE_GLOBALS
#include "/lib/settings.glsl"
#include "/lib/common.glsl"
#include "/lib/globals.glsl"
#include "/lib/view.glsl"
#include "/lib/bad_frame.glsl"
#include "/lib/sky.glsl"
#include "/lib/trace.glsl"
#include "/lib/weather.glsl"

layout(local_size_x = 64) in;
const ivec3 workGroups = ivec3(1, 1, 1);

uniform vec3 sunPosition;
uniform vec3 shadowLightPosition;
uniform float frameTime;
uniform int biome_precipitation; // the biome you are in: 0 none, 1 rain, 2 snow
layout(rgba32f) uniform image2D cg_globals_img;

const vec3 sun_high = vec3(2.9, 2.32, 1.56);
const vec3 sun_low = vec3(10.2, 5.2, 1.95);
const vec3 sun_dawn = vec3(9.2, 6.0, 2.9); // mornings are pale gold: the evening's rose turns their grass pink
// The night on the land (ART.md, the eighth rule): the full moon draws it in cool blue, about one and a half times as
// bright as what the night sky fills its shadows with, so roofs, paths and tree tops stand out and the shade under them
// stays a place you can see into. A lamp's pool is some five to ten times as bright as either.
const vec3 moon_light = vec3(0.115, 0.185, 0.36);
const vec3 night_fill = vec3(0.050, 0.100, 0.265);
const float sky_high = 3.1;
const float sky_low = 4.6;
const float sky_night = 1.8;
const vec3 sky_low_tint = vec3(0.98, 0.98, 1.12);
const float sky_saturation = 0.7;
// The shade by day: further towards grey and a touch warm, halfway between our old blue and the look's warmer one.
const float shade_saturation_day = 0.8;
const vec3 shade_warmth = vec3(1.03, 1.0, 1.05);

// Dusk and dawn: how much of the painted sky's own light (tools/sky_paint.py) lands on the ground under it.
const float dusk_share = 1.5;       // with the sun still up,
const float dusk_share_after = 3.6; // and once it has set and that glow is all there is, as an eye gets used to it

shared vec3 s_up[64];
shared vec3 s_side[64];

void main() {
    uint i = gl_LocalInvocationIndex;
    vec3 sun = normalize(mat3(gbufferModelViewInverse) * sunPosition);
    vec3 moon = -sun;
    float phase = abs(float(moonPhase) - 4.0) / 4.0; // 0 new .. 1 full
    if (i == 0u) {
        g_sun_dir = vec4(sun, sun.y);
        g_moon_dir = vec4(moon, phase);
    }
    memoryBarrierShared();
    barrier();

#ifndef NO_SKY_LIGHT
    // A direction from an 8 x 8 grid over a half sphere, spread by the cosine (so the plain average is the light on
    // a surface facing its middle).
    float a = (float(i % 8u) + 0.5) / 8.0;
    float b = (float(i / 8u) + 0.5) / 8.0;
    float r = sqrt(b);
    vec2 disk = r * vec2(cos(TAU * a), sin(TAU * a));
    float h = sqrt(max(0.0, 1.0 - b));
    s_up[i] = sky_air(vec3(disk.x, h, disk.y));
    // Sideways: the four sides averaged; the half below the horizon sees the ground.
    vec3 side = vec3(0.0);
    for (int k = 0; k < 4; k++) {
        float az = float(k) * 0.5 * PI;
        vec3 n = vec3(cos(az), 0.0, sin(az));
        vec3 t = vec3(0.0, 1.0, 0.0);
        vec3 bt = cross(n, t);
        vec3 dir = n * h + t * disk.x + bt * disk.y;
        side += dir.y >= 0.0 ? sky_air(dir) : vec3(-1.0);
    }
    s_side[i] = side * 0.25;
#endif
    barrier();
    if (i != 0u) {
        return;
    }
    g_cloud_light = vec4(0.0); // only the Overworld has clouds

#if defined WORLD_NETHER
    vec3 haze = srgb_to_linear(fogColor);
    g_light_dir = vec4(0.0, 1.0, 0.0, 0.0);
    g_light_color = vec4(0.0);
    // The light in the Nether's air, on every surface the bounce light finds open (see lib/lighting.glsl): from above
    // and the sides the light in the smoke, ash with a cool cast and a little of its biome's hue (so a teal valley's still
    // shows brown soul sand), the shade the embers stand out from; from below the embers, the lava sea's glow. So
    // floors lie in ash, and ceilings, ledges and the undersides of things have a lit edge.
    vec3 hue = mix(vec3(luminance(haze)), haze, 0.5) / max(luminance(haze), 1e-4);
    vec3 smoke = mix(hue, vec3(1.0, 0.96, 1.12), 0.6) * 0.17 * NIGHT_BRIGHTNESS;
    vec3 embers = mix(hue, vec3(2.6, 0.85, 0.2), 0.65) * 0.24 * NIGHT_BRIGHTNESS;
    g_sky_up = vec4(smoke, 0.0);
    g_sky_side = vec4(mix(smoke, embers, 0.3), 0.0);
    g_sky_down = vec4(embers, 0.0);
    g_horizon = vec4(haze * 0.23, 0.0);
#elif defined WORLD_END
    vec3 end_light = normalize(mat3(gbufferModelViewInverse) * shadowLightPosition);
    g_light_dir = vec4(end_light.y > 0.2 ? end_light : normalize(vec3(0.25, 1.0, 0.4)), 0.0);
    // The End's sun: a pale lilac, strong enough to draw the islands' tops. Its sky: a dark violet on every surface that
    // sees it, less on the sides, and a little of the mist's glow from below. The eye sees it as it sees a night
    // (g_night), so the islands' yellow stone turns pale in the light and violet in the shade.
    g_light_color = vec4(vec3(0.27, 0.215, 0.43), 0.0);
    vec3 end_sky = vec3(0.060, 0.043, 0.145);
    g_sky_up = vec4(end_sky, 0.55);
    g_sky_side = vec4(end_sky * 0.75, 0.0);
    g_sky_down = vec4(end_sky * 0.55, 0.0);
    g_horizon = vec4(vec3(0.085, 0.062, 0.15), 0.0); // the far mist (lib/realm_air.glsl)
#else
    vec3 up = vec3(0.0);
    vec3 side_sky = vec3(0.0);
    float side_ground = 0.0;
    for (int k = 0; k < 64; k++) {
        up += s_up[k];
        if (s_side[k].x >= 0.0) {
            side_sky += s_side[k];
        } else {
            side_ground += 1.0;
        }
    }
    up /= 64.0;

    // The light that casts the shadows: the sun by day, the moon by night, fading out as it nears the horizon (where
    // the shadow map turns over to the other one).
    vec3 light = normalize(mat3(gbufferModelViewInverse) * shadowLightPosition);
    bool by_sun = dot(light, sun) > 0.0;
    float cam_r = camera_radius(cameraPosition.y);
    vec3 through = air_transmittance(cam_r, max(light.y, 0.0));
    float rise = smoothstep(0.0, 0.08, light.y);
    float noon = sqrt(max(sun.y, 0.0));
    float moon_share = NIGHT_BRIGHTNESS * (0.35 + 0.65 * g_moon_dir.w); // a new moon gives a third
    vec3 moon_now = moon_light * moon_share;
    vec3 light_color = through * (by_sun ? mix(sun.x > 0.0 ? sun_dawn : sun_low, sun_high, noon) : moon_now);
    float rain = rainStrength;
    // How far the Winds & Weather mod's weather closes the sky over you (lib/weather.glsl; 0 without its map), eased
    // over ten seconds, and only while you are under the clouds: the sun is the cloud shadows' business, the sky's
    // light goes grey as in rain (but no darker: a dry deck is bright).
    vec4 water_was = imageLoad(cg_globals_img, ivec2(9, 0));
    float closed_target = weather_closed(vec2(0.0))
            * (1.0 - smoothstep(cloud_bottom(), cloud_bottom() + 60.0, cameraPosition.y));
    float closed_step = frameTime / 10.0;
    float closed_was = clamp(water_was.z, 0.0, 1.0);
    float closed = clamp(closed_was + clamp(closed_target - closed_was, -closed_step, closed_step), 0.0, 1.0);
    float grey = max(rain, closed);
    light_color = mix(light_color, vec3(luminance(light_color)), 0.6 * rain) * mix(1.0, 0.08, rain);
    g_light_dir = vec4(light, by_sun ? 1.0 : 0.0);
    g_light_color = vec4(light_color * rise, 0.0);

    // The light up at the clouds (lib/clouds.glsl), in the hour's own colour (tools/sky_paint.py): the sun's until well
    // after it has set for the land, so it lights them from below through dusk; then the moon's.
    bool cloud_by_sun = sun.y > -0.13;
    float cloud_rise = cloud_by_sun ? smoothstep(-0.13, -0.05, sun.y) : smoothstep(0.13, 0.25, moon.y);
    // What the sun has to add to the shade for a side straight in it to come out in its colour.
    vec3 cloud_lit = texelFetch(cg_sky_tex, paint_origin + ivec2(paint_size.x, 0), 0).rgb;
    vec3 cloud_shade = texelFetch(cg_sky_tex, paint_origin + ivec2(paint_size.x, 1), 0).rgb;
    vec3 cloud_sun = max(cloud_lit - cloud_shade, 0.0) * 1.2 * cloud_rise;
    cloud_sun = mix(cloud_sun, vec3(luminance(cloud_sun)), 0.6 * rain) * mix(1.0, 0.08, rain);
    g_cloud_light = vec4(cloud_sun, cloud_by_sun ? 1.0 : 0.0);

    // The sky: day and night swap over while the sun is just under the horizon (the air's own twilight fades out on
    // its own).
    float day = smoothstep(-0.06, 0.0, sun.y);
    vec3 sky_tint = mix(vec3(1.0), mix(sky_low_tint, vec3(1.0), noon), day)
            * mix(sky_night, mix(sky_low, sky_high, noon), day);
    float saturation = mix(sky_saturation, shade_saturation_day, day);
    sky_tint *= mix(vec3(1.0), shade_warmth / luminance(shade_warmth), day);
    vec3 overcast = vec3(0.9, 0.95, 1.1);
    // The night sky's own light on the land, on a scale of its own beside the air's: it comes up as the sun goes down
    // and holds till dawn, wherever the moon stands.
    float night = 1.0 - smoothstep(-0.2, -0.02, sun.y);
    // (Without a moon it is darker by a third, no more: a night is always one you can walk in.)
    vec3 night_sky = night_fill * NIGHT_BRIGHTNESS * (0.65 + 0.35 * g_moon_dir.w) * night;
    // A low moon only grazes the ground, which would make the first and the last hour of a night its darkest: what it
    // can't give then comes from the sky all round.
    night_sky += 0.6 * moon_now * night * (1.0 - smoothstep(0.1, 0.65, moon.y));
    float greyed = mix(0.7, 0.25, night) * grey; // a closed sky by night is still blue
    vec3 up_lit = push_from_grey(up, saturation) * sky_tint + night_sky;
    up_lit = mix(up_lit, luminance(up_lit) * overcast, greyed) * mix(1.0, 0.5, rain);
    vec3 side_lit = push_from_grey(side_sky / 64.0, saturation) * sky_tint + 0.6 * night_sky;
    side_lit = mix(side_lit, luminance(side_lit) * overcast, greyed) * mix(1.0, 0.5, rain);

    // While the sun is near the horizon the sky is painted far brighter than the air alone would be, and the land under
    // it has to glow with it: at least a share of that sky's light, rose from the west and violet from overhead.
    float dusk = (1.0 - smoothstep(0.08, 0.3, sun.y)) * smoothstep(-0.42, -0.12, sun.y) * (1.0 - 0.7 * grey)
            * mix(dusk_share_after, dusk_share, smoothstep(-0.12, 0.06, sun.y));
    if (dusk > 0.0) {
        vec3 low = vec3(0.0);
        vec3 mid = vec3(0.0);
        for (int k = 0; k < 4; k++) {
            vec2 way = vec2(cos(float(k) * 0.5 * PI + 0.4), sin(float(k) * 0.5 * PI + 0.4));
            low += 0.25 * sky_air_seen(normalize(vec3(way.x, 0.25, way.y)));
            mid += 0.25 * sky_air_seen(normalize(vec3(way.x, 1.0, way.y)));
        }
        // The greater of the two by day. Once the sun is down they run together softly: the glow goes as the night's own
        // light comes, and the greater of them alone would leave a dark minute between the two.
        vec3 join = vec3(mix(2.0, 8.0, smoothstep(0.0, 0.1, sun.y)));
        up_lit = pow(pow(max(up_lit, 0.0), join)
                + pow(max(dusk * (0.7 * mid + 0.3 * sky_air_seen(vec3(0.0, 1.0, 0.0))), 0.0), join), 1.0 / join);
        side_lit = pow(pow(max(side_lit, 0.0), join) + pow(max(dusk * 0.6 * (0.6 * low + 0.4 * mid), 0.0), join), 1.0 / join);
    }

    // The ground under the horizon: lit by the sun and the sky, a dull grey-green.
    vec3 ground = vec3(0.12, 0.13, 0.10) * (up_lit + g_light_color.rgb * max(light.y, 0.0));
    g_sky_up = vec4(up_lit, night);
    g_sky_side = vec4(side_lit + ground * side_ground / 64.0, 0.0);
    g_sky_down = vec4(ground, 0.0);
    g_horizon = vec4(0.0); // the Overworld's haze takes the sky behind it (program/fog.fsh)
#endif

    // The water's (lib/water.glsl): the rain on it eases in over 5 seconds and away over 20 (where the biome you are
    // in rains, not snows); and where your feet last went into or out of water, for the ring that spreads from there
    // (the block copy says, so it is last frame's: a frame late at most).
#if !defined SUNLIGHT
    vec4 water_was = imageLoad(cg_globals_img, ivec2(9, 0));
    float closed = 0.0;
#endif
    vec4 splash_was = imageLoad(cg_globals_img, ivec2(10, 0));
#if defined SUNLIGHT
    float rain_target = biome_precipitation == 1 ? rainStrength : 0.0;
#else
    float rain_target = 0.0;
#endif
    float rain_step = frameTime / (rain_target > water_was.x ? 5.0 : 20.0);
    float rain_on = clamp(water_was.x + clamp(rain_target - water_was.x, -rain_step, rain_step), 0.0, 1.0);
    ivec3 feet = ivec3(floor(cameraPositionFract + vec3(0.0, -1.45, 0.0)));
    bool wet = vox_in_box(feet, 0) && (vox_word(feet) & VOX_WATER) != 0u;
    vec4 splash = splash_was;
    if (wet != (water_was.y > 0.5)) {
        // The surface: up from the feet while there is water (or down to it, coming out).
        ivec3 top = feet;
        for (int k = 0; k < 4; k++) {
            ivec3 next = wet ? top + ivec3(0, 1, 0) : top - ivec3(0, 1, 0);
            bool water = vox_in_box(next, 0) && (vox_word(next) & VOX_WATER) != 0u;
            if (wet ? !water : water) {
                top = wet ? top : next;
                break;
            }
            top = next;
        }
        float surface = float(cameraPositionInt.y + top.y) + 0.89;
        splash = vec4(cameraPosition.x, surface, cameraPosition.z, frameTimeCounter);
    }
    // How wet the ground is (lib/surface.glsl): soaked after 25 seconds of rain, dry again two minutes after it.
    float ground_step = frameTime / (rain_target > water_was.w ? 25.0 : 120.0);
    float ground_wet = clamp(water_was.w + clamp(rain_target - water_was.w, -ground_step, ground_step), 0.0, 1.0);
    g_water = vec4(rain_on, wet ? 1.0 : 0.0, closed, ground_wet);
    g_splash = splash;
    g_hand_sun = imageLoad(cg_globals_img, ivec2(11, 0)); // the lighting pass's own: carried on

    // A value that came out infinite or not a number keeps last frame's (lib/bad_frame.glsl); the bad frame record
    // moves on a frame.
    if (i == 0u) {
        uint caught = 0u;
        for (int k = 0; k < GLOBALS_COUNT; k++) {
            vec4 value = g_globals[k];
            if (bad_value(value)) {
                value = imageLoad(cg_globals_img, ivec2(k, 0));
                value = bad_value(value) ? vec4(0.0, 1.0, 0.0, 0.0) : value;
                caught = BAD_GLOBALS;
            }
            imageStore(cg_globals_img, ivec2(k, 0), value);
        }
        uint record = data_load(data_bad_frame);
        caught |= record & 255u;
        uint shown = (record >> 8u) & 255u;
        uint left = record >> 16u;
        if (caught != 0u) {
            shown = (left > 0u ? shown : 0u) | caught;
            left = 120u;
        } else if (left > 0u) {
            left--;
        }
        data_store(data_bad_frame, (left << 16u) | (shown << 8u));
    }
}
