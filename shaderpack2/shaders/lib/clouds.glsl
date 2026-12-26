// The Overworld's clouds: heaped white cumulus standing on flat bases that gather round CLOUD_HEIGHT (Y 230 by
// default, always above the pollution's smog), drawn as real volumes (program/clouds.csh) instead of Minecraft's flat
// blocks, and a high thin layer of streaks far above them. What they are, and how the frame reads them back.
// - Shape: modelled, not grown out of noise. A few hundred clouds, each a cluster of turrets heaped up from round
//   bubbles carrying smaller bubbles, are built once by tools/cloud_field.py and stored (textures/cloud_field.dat) as
//   how far every point of a sky 4096 blocks across is from the nearest of them. So a look crosses clear air in long
//   strides, meets a cloud's surface exactly where it is, and finds the same cloud in the same place every frame:
//   nothing is missed on one frame and found on the next. The finest bubbles and the frayed bases are added while
//   drawing, from the noise volume (textures/cloud_noise.dat).
// - The weather: a slow map, kilometres across, says how much of the sky is cloud from place to place and how high the
//   clouds there grow: small flat fair-weather ones, cumulus, or big towers where the cover is thick. More cover makes
//   the clouds there swell and the next ones grow from small puffs (each has its own turn in the order), and a sky
//   that closes fills in between them with a grey sheet; rain closes it into a deck. With the Winds & Weather mod (and
//   the Bridge's map of it, lib/weather.glsl) how much cloud there is comes from the mod's weather instead; over its
//   storms the deck is deep and dark.
// - Light, in linear light like everything else: the sun's (or the moon's), dimmed by the cloud between a point and
//   the light (five looks towards it) and scattered again and again inside, so a side in the sun is white and the far
//   side falls into blue-grey shade, while thin edges towards the sun shine silver. The sky lights what stands open
//   to it and the folds between bubbles stay dark; the ground lights the bases from below. Through dusk and dawn the
//   low sky's glow. Far off they fade into the air's colour; seen from above in front of the land, the land's own haze
//   stays behind them (program/fog.fsh).
// - The high layer: thin streaks (cirrus) on a flat sheet far above, patchy from day to day, catching the light after
//   the low clouds have lost it.
// - Wind and time: the game's clock moves them (so they don't jump and they stay put when you reload; with the
//   daylight cycle stopped they stop too), at about CLOUD_SPEED blocks a second, the wind's direction wandering over
//   days; the small bubbles slowly turn over and rise as they go.
// - Reach: 5000 blocks, thinning out past 2500.
// They are worked out at half the render size each way and kept over frames (cg_cloud_img): this frame's half and
// last frame's side by side, each with its light (rgb, premultiplied) and what still gets through (a) above, and the
// distances (where the cloud starts, where most of it is, how far the look went) below. Their shadows on the land are
// a map in the sky's tables (cloud_shadow in lib/sky.glsl), and what water mirrors of them another (the sky mirror,
// lib/sky_mirror.glsl).

#if !defined LIB_CLOUDS
#define LIB_CLOUDS

#include "/lib/sky.glsl"
#include "/lib/wind.glsl"
#include "/lib/weather.glsl"

uniform sampler3D cg_cloud_field; // see tools/cloud_field.py

const float cloud_reach = 6000.0;
const float cloud_far_sky = 60000.0; // a look that went out to the sky, in the distances
const float cirrus_above = 900.0;    // the high layer, over where the main layer's bases gather

// The layer's heights (clouds_here, cloud_layer, cloud_bottom, cloud_depth) are in lib/sky.glsl, with the clouds'
// shadow map.

// The stored clouds (tools/cloud_field.py has the same numbers).
const float cloud_field_span = 4096.0;            // blocks before they repeat (a whole number of them in 8192)
const vec2 cloud_field_rows = vec2(320.0, 8.0);   // how tall it is, and how much of that is under the base
const float cloud_field_low = 40.0;               // the bytes: how far inside a cloud they reach,
const float cloud_field_range = 128.0;            // and over how many blocks in all
const float cloud_grow = 48.0;                    // blocks a cloud swells from first to last in the order

const float cloud_extinction = 0.17; // per block in a cloud's heart
const float cloud_edge = 5.0;        // blocks from a cloud's surface to where it is that thick
const float cloud_bumps = 7.0;       // how far the small bubbles move the surface, at most
const float cloud_fine = 1.5;        // and the finest ones, near by

// Where the noise and the stored clouds sit for a place (blocks from the camera, x and z): positions are taken within
// 8192 blocks (everything repeats evenly into it), so they stay exact far from the world's origin, less how far the
// wind has carried the clouds. Worked out once per invocation (cloud_begin).
vec2 g_cloud_anchor;
vec3 g_cloud_churn;

// How far the weather has changed: one repeat of its noise every 16 days.
float cloud_weather_turn() {
    return float(cloud_ticks() % 384000) / 384000.0;
}

void cloud_begin() {
    g_cloud_anchor = vec2(cameraPositionInt.xz & 8191) + cameraPositionFract.xz - cloud_drift();
    float f = float(cloud_ticks() % 192000) / 192000.0;
    g_cloud_churn = vec3(0.0, -128.0 * f, 128.0 * f);
}

struct CloudMap {
    float level; // up to where in their order the clouds are there (0 the first few .. 1 all of them)
    float size;  // how tall the clouds are against how they were built
    float base;  // where their bases are here (world Y)
    float deck;  // how far the sky between them is filled in by a closed sheet (0..1)
    float tall;  // how deep that sheet is (blocks)
    float shade; // how far into one of the mod's storms this is (0..1): its cloud is darker towards its base
};

// The weather at a place (blocks from the camera, x and z).
CloudMap cloud_weather(vec2 rel) {
    vec2 at = rel + g_cloud_anchor;
    float turn = cloud_weather_turn();
    vec4 wide = textureLod(cg_cloud_noise, vec3(at.x / 8192.0, 0.37 + turn, at.y / 8192.0), 0.0);
    vec4 mid = textureLod(cg_cloud_noise, vec3((at.x + 1100.0) / 2048.0, 0.71 + turn, at.y / 2048.0), 0.0);
    CloudMap m;
    float weather = wide.a * 0.65 + mid.a * 0.35;
    float cover = (0.1 + 0.62 * smoothstep(0.25, 0.75, weather)) * CLOUD_AMOUNT;
    float grown = smoothstep(0.2, 0.6, wide.r); // how high clouds grow here
    float closed = 0.0; // how far the mod's weather closes the sky here
    float deep = 0.0;   // and how much deeper than it needs to
    float storm = 0.0;
#if defined MOD_WEATHER
    Weather theirs = weather_at(rel);
    if (theirs.known > 0.0) {
        float c = weather_cover(theirs.amount);
        closed = smoothstep(0.85, 1.0, c) * theirs.known;
        deep = max(c - 1.0, 0.0) * theirs.known;
        cover = mix(cover, mix(c * CLOUD_AMOUNT, c, closed), theirs.known);
        storm = closed * smoothstep(0.4, 0.65, theirs.dark) * smoothstep(0.85, 1.05, theirs.heaped);
        grown = mix(grown, grown * smoothstep(0.45, 0.9, theirs.heaped), theirs.known);
    }
#endif
    cover = clamp(cover + (mid.g - 0.5) * 0.25 * smoothstep(0.0, 0.2, cover) * (1.0 - closed), 0.0, 1.0);
    float fill = weather_sky(cover);
    m.level = fill <= 0.004 ? -4.0 : 1.7 * sqrt(min(fill, 0.6)) - 0.25;
    m.deck = max(smoothstep(0.55, 0.9, fill), closed);
    m.size = mix(0.72, 1.0, grown);
    float base = 16.0 * (mid.r - 0.5) + mix(-4.0, 4.0, grown);
    m.base = cloud_layer() + mix(clamp(base, -8.0, 10.0), -8.0, max(rainStrength, 0.7 * closed));
    m.tall = mix(26.0, 60.0 + 80.0 * deep, closed);
    m.level = mix(m.level, 1.0, rainStrength);
    m.deck = mix(m.deck, 1.0, rainStrength);
    m.tall = mix(max(m.tall, 110.0 * storm), 70.0, rainStrength);
    m.shade = storm;
    return m;
}

// The weather's map: worked out once a frame for the whole sky (program/sky.csh), a point every 80 blocks on a grid
// fixed to the world, 128 x 128 of them round the camera, in two halves side by side.
const float cloud_map_cell = 80.0;

ivec2 cloud_map_low() {
    return ivec2(floor((vec2(cameraPositionInt.xz) + cameraPositionFract.xz) / cloud_map_cell)) - cloud_map_size.x / 4;
}

// A point's place (blocks from the camera).
vec2 cloud_map_point(ivec2 texel) {
    ivec2 cell = cloud_map_low() + texel;
    return vec2(cell * int(cloud_map_cell) - cameraPositionInt.xz) - cameraPositionFract.xz;
}

CloudMap cloud_map(vec2 rel) {
    float side = float(cloud_map_size.y);
    vec2 at = (rel - cloud_map_point(ivec2(0))) / cloud_map_cell + 0.5;
    at = clamp(at, vec2(0.5), vec2(side - 0.5)) + vec2(cloud_map_origin);
    vec4 a = textureLod(cg_sky_tex, at / vec2(sky_atlas_size), 0.0);
    CloudMap m;
    m.level = a.x;
    m.size = a.y;
    m.base = a.z;
    m.deck = a.w;
    m.tall = 26.0;
    m.shade = 0.0;
    if (m.deck > 0.0) {
        vec4 b = textureLod(cg_sky_tex, (at + vec2(side, 0.0)) / vec2(sky_atlas_size), 0.0);
        m.tall = b.x;
        m.shade = b.y;
    }
    return m;
}

// How far (blocks) a point (rel: from the camera, x and z; y its height in the world) is from the clouds' surface as
// they are stored, without the small bubbles: less than 0 inside.
float cloud_distance(vec2 rel, float y, CloudMap map) {
    vec2 at = rel + g_cloud_anchor;
    float z = y - map.base;
    float up = z / map.size;
    float row = clamp(up, 4.0 - cloud_field_rows.y, cloud_field_rows.x - cloud_field_rows.y - 4.0);
    vec3 q = vec3(at.x / cloud_field_span, (row + cloud_field_rows.y) / cloud_field_rows.x, at.y / cloud_field_span);
    float d = textureLod(cg_cloud_field, q, 0.0).r * cloud_field_range - cloud_field_low - map.level * cloud_grow;
    d = (d + abs(up - row)) * min(map.size, 1.0);
    if (map.deck > 0.0) {
        float half_deep = 0.5 * map.tall;
        float gone = (1.0 - map.deck) * 80.0;
        float sheet = abs(z - half_deep) - 43.0 - half_deep * 1.3 + gone;
        if (sheet < d) {
            vec4 n = textureLod(cg_cloud_noise, vec3(at.x / 1024.0, 0.13, at.y / 1024.0), 0.0);
            float swell = n.a - 0.5;
            float heads = (n.g - 0.45) * 44.0 + (n.b - 0.45) * 22.0;
            float over = z - half_deep - 26.0 * swell;
            sheet = abs(over) - half_deep * (1.0 + 0.6 * swell) - heads * (over > 0.0 ? 1.0 : 0.3)
                    * smoothstep(0.0, 12.0, abs(over)) + gone;
            d = min(d, sheet);
        }
    }
    // The flat base, a little higher and lower from spot to spot.
    if (14.0 - z > d) {
        float lobes = textureLod(cg_cloud_noise, vec3(at.x / 256.0, 0.57, at.y / 256.0), 0.0).r;
        d = max(d, 14.0 * lobes - z);
    }
    return d;
}

float cloud_thick(float d) {
    return clamp(-d / cloud_edge, 0.0, 1.0);
}

float cloud_body(vec2 rel, float y, CloudMap map) {
    return cloud_thick(cloud_distance(rel, y, map));
}

// How far the small bubbles move the surface in at a point (blocks; less than 0: out).
float cloud_worn(vec2 rel, float y, float z, float blur) {
    float show = 1.0 - smoothstep(12.0, 40.0, blur);
    if (show <= 0.0) {
        return 0.0;
    }
    vec3 q = vec3(rel.x + g_cloud_anchor.x, y, rel.y + g_cloud_anchor.y) + g_cloud_churn;
    vec4 n = textureLod(cg_cloud_noise, q / 128.0, 0.0);
    float heads = 0.55 - (0.6 * n.g + 0.4 * n.b);
    float upper = smoothstep(2.0, 26.0, z);
    float worn = cloud_bumps * 2.0 * mix(0.3 * (n.a - 0.5), heads, upper);
    float near = 1.0 - smoothstep(2.0, 7.0, blur);
    if (near > 0.0) {
        vec4 f = textureLod(cg_cloud_noise, (q + (n.rgb - 0.5) * 14.0) / 32.0, 0.0);
        worn += cloud_fine * 2.0 * (0.5 - (f.g * 0.6 + f.b * 0.4)) * near * mix(0.4, 1.0, upper);
    }
    return worn * show;
}

// Henyey-Greenstein, 1 for light scattered the same way in every direction.
float cloud_phase(float cos_theta, float g) {
    float g2 = g * g;
    return (1.0 - g2) / pow(max(1.0 + g2 - 2.0 * g * cos_theta, 1e-4), 1.5);
}

// How much of the sun's (or the moon's) light a point in a cloud sends on towards the eye, with tau of cloud between
// the point and the light.
vec3 cloud_key(float tau, float cos_theta) {
    float ahead = mix(cloud_phase(cos_theta, -0.2), cloud_phase(cos_theta, 0.65), 0.5);
    float wide = mix(cloud_phase(cos_theta, -0.1), cloud_phase(cos_theta, 0.32), 0.5);
    return vec3(1.0, 0.97, 0.92) * 0.62 * exp(-tau) * ahead
            + vec3(1.0, 0.86, 0.74) * 0.34 * exp(-tau * 0.36) * wide
            + vec3(0.95, 0.84, 0.92) * 0.13 * exp(-tau * 0.1);
}

// The clouds' shade in the hour's colour (tools/sky_paint.py); in rain and under a closed deck the grey of the sky.
vec3 cloud_sky_light() {
    vec3 c = texelFetch(cg_sky_tex, paint_origin + ivec2(paint_size.x, 1), 0).rgb;
    return mix(c, g_sky_up.rgb * 0.9, max(rainStrength, 0.6 * g_water.z));
}

// The high layer along a look (only up): its light (rgb, premultiplied) and what gets through it (a). Streaks drawn
// out along the wind and curling a little, patchy from day to day; lit by the sun scattered forwards and by the
// sky, thin enough that it never hides the sky behind it. From a point (scene space): the camera, or what water
// mirrors it at.
vec4 cirrus(vec3 dir, vec3 sun_light, vec3 sky_light, vec3 from) {
    if (dir.y < 0.02 || !clouds_here()) {
        return vec4(0.0, 0.0, 0.0, 1.0);
    }
    float height = cloud_layer() + cirrus_above - cameraPosition.y - from.y;
    if (height <= 0.0) {
        return vec4(0.0, 0.0, 0.0, 1.0);
    }
    float t = height / dir.y;
    // Faster up there (8192 is still a whole number of every repeat below).
    vec2 at = g_cloud_anchor - cloud_drift() + from.xz + dir.xz * t;
    // Turned about 27 degrees, by whole numbers of every repeat below when a position wraps at 8192.
    vec2 w = vec2(at.x - 0.5 * at.y, 0.5 * at.x + at.y);
    float turn = cloud_weather_turn();
    float patches = textureLod(cg_cloud_noise, vec3(at / 8192.0, 0.55 + turn).xzy, 0.0).a;
    float amount = smoothstep(0.5, 0.8, patches) * CLOUD_AMOUNT * (1.0 - rainStrength);
    // Fading out towards the horizon, where it gets very far away.
    amount *= smoothstep(0.05, 0.3, dir.y);
    if (amount <= 0.001) {
        return vec4(0.0, 0.0, 0.0, 1.0);
    }
    // Bent by the slow noise, so the streaks curl like combed hair instead of running in ruled lines.
    vec2 bend = textureLod(cg_cloud_noise, vec3(w.x / 2048.0, 0.4 + turn, w.y / 2048.0), 0.0).ar - 0.5;
    vec2 v = w + vec2(0.0, 170.0) * bend.x + vec2(0.0, 26.0) * bend.y;
    float streaks = textureLod(cg_cloud_noise, vec3(v.x / 2048.0, 0.21 + turn, v.y / 512.0), 0.0).a;
    float strands = textureLod(cg_cloud_noise, vec3(v.x / 1024.0, 0.83, v.y / 128.0), 0.0).a;
    float threads = textureLod(cg_cloud_noise, vec3(v.x / 512.0, 0.62, v.y / 32.0), 0.0).a;
    float wisp = smoothstep(0.35, 0.9, streaks) * (0.35 + 0.65 * smoothstep(0.25, 0.8, strands * 0.7 + threads * 0.3));
    float alpha = clamp(wisp * 0.4 * amount, 0.0, 0.3);
    if (alpha <= 0.001) {
        return vec4(0.0, 0.0, 0.0, 1.0);
    }
    float cos_theta = dot(dir, g_cloud_light.w > 0.5 ? g_sun_dir.xyz : g_moon_dir.xyz);
    float phase = mix(cloud_phase(cos_theta, 0.6), 1.0, 0.4);
    vec3 light = sun_light * phase * 0.4 + sky_light * 0.8;
    return vec4(light * alpha, 1.0 - alpha);
}

// --- Reading them back -----------------------------------------------------------------------------------------------
#if !defined CLOUDS_NO_READ_BACK

struct CloudSample {
    vec4 light; // rgb the clouds' light, a what gets through them
    float mid;  // where most of them are along the look (blocks)
};

// Where a render pixel's distance is kept: four pixels' in one texel, over the light.
float cloud_mid_at(ivec2 texel) {
    ivec2 high = ivec2(0, int(viewHeight));
    return imageLoad(cg_cloud_img, high + texel / 2)[(texel.x & 1) + 2 * (texel.y & 1)];
}

// The clouds in front of a render pixel whose surface is `dist` blocks away (cloud_far_sky for the sky).
CloudSample clouds_at(ivec2 texel, float dist) {
    CloudSample s;
    s.light = imageLoad(cg_cloud_img, texel);
    s.mid = cloud_mid_at(texel);
    // Behind a window or a particle close by.
    float in_front = smoothstep(0.3, 0.7, dist / max(s.mid, 1.0));
    s.light = mix(vec4(0.0, 0.0, 0.0, 1.0), s.light, in_front);
    return s;
}

#endif // CLOUDS_NO_READ_BACK

#endif
