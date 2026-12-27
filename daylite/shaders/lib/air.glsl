// The air between you and what you see, laid over each thing as it is lit, so no pass of its own goes over the frame
// again. Every kind of air is a sum that can be written down:
// - the dry haze of distance (lib/haze.glsl), and at sundown and sunrise the gold that floats in it on the sun's side:
//   on every level;
// - mist in the low ground (lib/mist.glsl), curtains of rain, and the Create: Smog mod's smog: AIR_QUALITY 1;
// - the sun's beams, from a few looks at a small box of the world (lib/beams.glsl): AIR_QUALITY 2;
// - the Nether's smoke and the End's mist (lib/realm_air.glsl), water, lava and powder snow round you.
//
// Lamps have a halo in the air with the coloured light (lib/lamp_air.glsl), and all flames a glow from the bloom
// (program/bloom.csh). What is close by and small (particles, the rain's drops) defines
// AIR_NEAR and has only the haze: there is next to nothing else between you and it.

#if !defined LIB_AIR
#define LIB_AIR

#include "/lib/settings.glsl"
#include "/lib/sky.glsl"
#include "/lib/haze.glsl"
#include "/lib/realm_air.glsl"
#include "/lib/under_water.glsl"
#include "/lib/far_shadow.glsl"

#if defined SUNLIGHT && AIR_QUALITY >= 1 && !defined AIR_NEAR
#define AIR_WEATHER
#define MIST_WASH
#include "/lib/mist.glsl"
#endif
#if !defined AIR_NEAR
#include "/lib/beams.glsl"
#include "/lib/lamp_air.glsl"
#endif

uniform float far; // Minecraft's render distance in blocks
#ifdef DISTANT_HORIZONS
uniform int dhRenderDistance;
#endif
#if defined AIR_WEATHER
uniform float cg_smog; // how thick the Create: Smog mod's smog is round you, 0..1 (the Create Galore Bridge; 0 without it)
#endif

// Where the world drawn ends.
float far_end() {
#ifdef DISTANT_HORIZONS
    return max(far, float(dhRenderDistance));
#else
    return far;
#endif
}

#if defined SUNLIGHT

const float GOLD = 0.0026;       // what floats in the evening air, per block
const float BEAM = 0.005;        // what a beam shines on outdoors
const float BEAM_INDOORS = 0.14; // and in a room
const float SMOG = 0.022;

// How much light air sends on that goes on nearly straight, for the cosine to where it came from.
float forward_light_share(float cos_theta, float g) {
    float d = 1.0 + g * g - 2.0 * g * cos_theta;
    return (1.0 - g * g) / (d * sqrt(d));
}

// The sun's light in the air, painted: a low sun's is gold towards the sun and a plain cream away from it. Taken as it is, a
// dawn's red sun and violet sky would mix to pink.
vec3 sun_in_mist(float cos_light, float low_sun) {
    vec3 tone = mix(vec3(1.04, 1.0, 0.88), vec3(1.28, 0.98, 0.52), smoothstep(0.0, 0.95, cos_light));
    return mix(g_light_color.rgb, luminance(g_light_color.rgb) * tone, 0.9 * low_sun);
}

// How many blocks of the evening's floating gold a look goes through: little close by, most of it at 240 blocks, a sum of
// 144 that stops where the air is too far off to show it.
float gold_run(float dist) {
    return 144.0 * (1.0 - exp(-pow(dist / 115.0, 1.25)));
}

// The Overworld's air. solid: 0 for the sky, which has the dry air in it already.
vec3 open_air(vec3 color, vec3 dir, float dist, float solid, float far_end) {
    float d = min(dist, far_end);
    float density = haze_thickness();
    float eye_sky = float(eyeBrightnessSmooth.y) / 240.0;
    vec3 air = vec3(0.0);
    if (solid > 0.0) {
        air = haze_end(dir);
        float thick = haze_run(dir, d) * density * haze_share(cameraPosition.y, cameraPosition.y + dir.y * d);
        color = color * exp(-thick * haze_takes) + air * (1.0 - exp(-thick * haze_gives));
        color = mix(color, air, smoothstep(far_end * 0.8, far_end, dist));
    }

    float cos_light = dot(dir, g_light_dir.xyz);
    float low_sun = g_light_dir.w * (1.0 - smoothstep(0.08, 0.42, g_light_dir.y));

#if defined AIR_WEATHER
    // Mist and rain are the sky's: none of it down in a cave, which lies as low as any mist.
    float outside = smoothstep(0.0, 0.2, eye_sky);
    // Mist, a slab of it where most of it lies: what is behind it goes, and the dry air before it stays.
    Mist mist = mist_along(dir, outside > 0.0 ? dist : 0.0);
    mist.hides *= outside;
    if (mist.hides > 0.002) {
        air = solid > 0.0 ? air : haze_end(dir);
        vec3 sky_part = 0.5 * g_sky_up.rgb + 0.25 * g_sky_side.rgb;
        sky_part = mix(sky_part, luminance(sky_part) * vec3(0.74, 1.02, 1.5), 0.75);
        vec3 sun_part = sun_in_mist(cos_light, low_sun) * (0.16 + 0.1 * forward_light_share(cos_light, 0.55));
        vec3 lit = sky_part + sun_part * mist.sun;
        float before = haze_run(dir, mist.where) * density
                * haze_share(cameraPosition.y, cameraPosition.y + dir.y * mist.where);
        lit = lit * exp(-before * haze_takes) + air * (1.0 - exp(-before * haze_gives));
        color = mix(color, lit, mist.hides);
    }
    float roof = max(200.0 - cameraPosition.y, 0.0) / max(dir.y, 0.02); // where a look leaves the air under the clouds
    if (rainStrength * outside > 0.0) {
        // Curtains of rain, a hundred blocks and more wide, that the wind drives along: a near one and a far one, which slide
        // past each other as you go.
        vec2 world = vec2(cameraPositionInt.xz & 1023) + cameraPositionFract.xz
                - float(cloud_ticks() % 2560) * 0.4 * vec2(1.0, -2.0); // (whole turns of the noise's 1024 blocks)
        float veil = 0.0;
        for (int i = 0; i < 2; i++) {
            float r = i == 0 ? 70.0 : 190.0;
            float n = textureLod(cg_cloud_noise, vec3((world + dir.xz * r) / 1024.0, 0.44).xzy, 0.0).a;
            veil += (i == 0 ? 0.05 : 0.35) * smoothstep(0.42, 0.75, n) * smoothstep(0.5 * r, 1.5 * r, min(dist, roof));
        }
        veil *= exp(-3.0 * max(dir.y, 0.0));
        // And the spray it throws up over the ground, a block or so deep, seen along it.
        float spray = solid * eye_sky * 0.002 * min(1.2 / (abs(dir.y) + 0.04), 0.5 * dist) * smoothstep(-0.12, 0.0, -dir.y);
        vec3 silver = luminance(g_sky_up.rgb) * vec3(0.9, 1.0, 1.16) * (0.85 + 0.45 * smoothstep(-0.1, 0.4, dir.y));
        color = mix(color, silver, 1.0 - exp(-rainStrength * outside * (veil + spray)));
    }
    if (cg_smog > 0.0) {
        // Soot takes most of the light that falls into it.
        vec3 murk = luminance(g_sky_up.rgb + 0.3 * g_light_color.rgb) * vec3(0.235, 0.205, 0.13);
        color = mix(color, murk, 1.0 - exp(-SMOG * cg_smog * max(min(dist, roof) - 12.0, 0.0)));
    }
#endif

    // What only shows with the sun in it: the evening's gold, near you and over the horizon more than over the land below; and
    // beams.
    float gold = GOLD * low_sun * (1.0 - rainStrength) * (1.0 - g_water.z) * smoothstep(0.2, 0.8, eye_sky)
            * (1.0 - 0.9 * smoothstep(0.03, 0.2, -dir.y)) * exp(-max(dir.y, 0.0) * 1.5);
    vec3 gold_light = sun_in_mist(cos_light, low_sun) * (0.03 + 0.07 * forward_light_share(cos_light, 0.65));
#if AIR_QUALITY >= 2 && defined SHADOW_MAP && !defined AIR_NEAR
    float beam_hour = mix(0.25, 1.0, g_light_dir.w * (1.0 - smoothstep(0.3, 0.75, g_light_dir.y))) * (1.0 - 0.7 * rainStrength);
    float indoors = 1.0 - smoothstep(0.5, 0.9, eye_sky);
    vec3 beam_light = sun_in_mist(cos_light, low_sun) * (0.09 + 0.09 * forward_light_share(cos_light, 0.55));
#if defined AIR_BRIEF
    const int looks = 4; // (over water the ripples hide how coarse that is, and a pixel of it is dear already)
#else
    const int looks = 8;
#endif
    float reach = min(dist, beam_reach);
    float grow = pow(max(reach, 2.0) / 1.5, 1.0 / float(looks));
    float a = 0.0;
    float b = 1.5;
    float lit = 0.0;
    vec3 sum = vec3(0.0);
    for (int i = 0; i < looks; i++) {
        b *= grow;
        float t = 0.5 * (a + b);
        vec4 sun = beam_at(dir * t);
        float share = gold * smoothstep(4.0, 48.0, t);
        float beam = sun.a * mix(BEAM * beam_hour, BEAM_INDOORS, indoors * (1.0 - smoothstep(16.0, 40.0, t)))
                * (1.0 - smoothstep(32.0, beam_reach, t));
        sum += (gold_light * share + beam_light * beam) * sun.rgb * (b - a);
        lit += sun.g * (b * b - a * a);
        a = b;
    }
    // By day a good part of the haze's own light is the sun's: in the shade under a cliff it is darker, and the shade behind
    // it keeps its depth. (Weighed by the distance, as most of the haze lies in the far part.)
    float shade = 0.4 * g_light_dir.w * smoothstep(0.3, 0.75, g_light_dir.y) * (1.0 - lit / (reach * reach));
    color -= solid * shade * air * (1.0 - exp(-haze_run(dir, reach) * density * haze_gives));
    // Past the box, the rest of the gold, by the hills' shade alone.
    sum += gold > 0.0 ? gold_light * gold * max(gold_run(dist) - gold_run(beam_reach), 0.0) * far_sun(dir * min(dist, 150.0)).x : vec3(0.0);
    color += sum * mix(1.0, 0.5, 1.0 - solid);
#else
    if (gold > 0.0) {
        // (The sky has a glow of its own round a low sun: half of it is enough there.)
        color += gold_light * (gold * gold_run(dist) * far_sun(dir * min(dist, 60.0)).x * mix(0.5, 1.0, solid));
    }
#endif
    return color;
}

#endif

// All of it but the lamps' halos.
vec3 air_alone(vec3 color, vec3 dir, float dist, float solid) {
    if (isEyeInWater == 1) {
        return through_water(color, dir, dist);
    }
    if (isEyeInWater == 2) {
        return mix(color, vec3(1.6, 0.35, 0.05), 1.0 - exp(-dist * 1.2));
    }
    if (isEyeInWater == 3) { // in powder snow: white with the day's light in it, a little cold
        vec3 snow = (0.6 * luminance(g_sky_up.rgb) * float(eyeBrightnessSmooth.y) / 240.0 + 0.015) * vec3(0.93, 1.0, 1.12);
        return mix(color, snow, 1.0 - exp(-dist * 1.5));
    }
#if defined SUNLIGHT
    return open_air(color, dir, dist, solid, far_end());
#else
    return realm_air(color, dir, dist, solid, far_end());
#endif
}

// A colour seen dist blocks off along dir (from the camera, scene space). solid: 0 for the sky.
vec3 air_over(vec3 color, vec3 dir, float dist, float solid) {
    color = air_alone(color, dir, dist, solid);
#if defined COLORED_LIGHT && !defined AIR_NEAR
    // At night, indoors and underground in full, faint by day in the open, more in rain.
    float share = 1.0;
    float least = 0.05;
#if defined SUNLIGHT
    share = mix(1.0, 0.12, float(eyeBrightnessSmooth.y) / 240.0 * (1.0 - g_night));
    least = mix(0.25, 0.05, share); // (by day the wide faint skirt of a halo is lost in the light anyway)
    share *= 1.0 + rainStrength;
#endif
    share = isEyeInWater >= 2 ? 0.0 : share; // (none in lava or powder snow)
    color += lamp_halos(dir, dist, least) * (isEyeInWater == 1 ? vec3(0.05, 0.1, 0.12) : vec3(0.12)) * (LIGHT_FOG * share);
#endif
    return color;
}

#endif
