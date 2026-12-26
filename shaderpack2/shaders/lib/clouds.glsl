// The Overworld's clouds: tall heaps of cumulus over flat bases that gather round CLOUD_HEIGHT (Y 230 by default, always
// above the pollution's smog), few enough to have shapes you remember, with cream heads, lilac-blue undersides and a
// silver edge towards the sun; and thin brush strokes far above them. What they are, and how the frame reads them back.
// Program/clouds.csh draws them.
// - Shape: modelled, not grown out of noise. About ninety clouds, each a tower of bubbles with lower shoulders, are
//   built once by tools/cloud_field.py and stored (textures/cloud_field.dat) as how far every point of a sky 4096
//   blocks across is from the nearest of them. So a look crosses clear air in long strides, meets a cloud's surface
//   exactly where it is, and finds the same cloud in the same place every frame: nothing is missed on one frame and
//   found on the next, so nothing needs smoothing over frames. The bubbles of a few blocks are added while drawing,
//   from the noise volume (textures/cloud_noise.dat), and only near by: far clouds are broad, quiet shapes.
// - The weather: a slow map, kilometres across, says how much of the sky is cloud from place to place and how high the
//   clouds there grow. More cover makes the clouds there swell and the next ones grow from small puffs (each has its
//   own turn in the order). A sky that closes fills in between them with a sheet: from below long rolls, dark where
//   they hang low and lighter in the hollows, with the day coming through where the sheet is thin; from above a sea of
//   heads and valleys with the tallest heaps standing out of it. Rain closes the whole sky. With the Winds & Weather
//   mod (and the Bridge's map of it, lib/weather.glsl) how much cloud there is comes from the mod's weather instead;
//   over its storms the sheet is deep and dark, and its front is a wall you see coming. The map is worked out once a
//   frame (program/sky.csh), so a look only reads it.
// - Light: the hour says what colour a cloud is in the sun and in the shade (tools/sky_paint.py, as light in
//   lib/sky_paint.glsl), the shape says which of the two shows. The sun's (or the moon's) light is dimmed by the cloud
//   between a point and the light and scattered on inside, the first time cream, further in warmer, deep in lilac, so
//   a side in the sun is bright, its turn away from the light is warm, and thin edges towards the sun shine. The shade
//   is lighter where it is open to the sky and laid on unevenly, as with a broad brush. The ground lights the bases a
//   little. Far off the clouds fade into the sky's colour behind them; seen from above in front of the land, the land's
//   own haze stays behind them (program/fog.fsh).
// - What flies through them leaves a lane (lib/cloud_lane.glsl).
// - The high layer: brush strokes (tools/cloud_streaks.py) on a flat sheet far above, here a few and there none, from
//   day to day, catching the light after the low clouds have lost it.
// - Wind and time: the game's clock moves them (so they don't jump and they stay put when you reload; with the
//   daylight cycle stopped they stop too), at about CLOUD_SPEED blocks a second, the wind's direction wandering over
//   days; the small bubbles slowly turn over and rise as they go.
// - Reach: 6000 blocks, thinning out past 4200.
// They are drawn at the render size, every frame from scratch (cg_cloud_img): their light (rgb,
// premultiplied) and what still gets through (a), and over that how far away most of the cloud is, for DLSS and for
// what stands between. Their shadows on the land are a map in the sky's tables (cloud_shadow in lib/sky.glsl), and what
// water mirrors of them another (the sky mirror, lib/sky_mirror.glsl).

#if !defined LIB_CLOUDS
#define LIB_CLOUDS

#include "/lib/sky.glsl"
#include "/lib/wind.glsl"
#include "/lib/weather.glsl"
#include "/lib/cloud_lane.glsl"

uniform sampler3D cg_cloud_field;   // see tools/cloud_field.py
uniform sampler2D cg_cloud_streaks; // see tools/cloud_streaks.py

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
const float cloud_field_bend = 76.0;              // from here on a step of the bytes counts for
const float cloud_field_steep = 16.0;             // this many times as much
const float cloud_grow = 48.0;                    // blocks a cloud swells from first to last in the order

const float cloud_foot = 26.0;       // under this height a cloud goes straight down to its flat base
const float cloud_extinction = 0.55; // per block in a cloud's heart: firm, not a mist
const float cloud_edge = 1.6;        // blocks from a cloud's surface to where it is that thick
const float cloud_dim = 0.26;        // per block, for the light on its way in
const float cloud_bumps = 10.0;      // how far the small heaps on the big ones move the surface, at most
const float cloud_heaps = 4.0;       // the smaller ones on those, near by
const float cloud_fine = 2.0;        // and the finest, nearer still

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
    g_lane = texelFetch(cg_sky_tex, lane_state, 0).z;
}

struct CloudMap {
    float level; // up to where in their order the clouds are there (0 the first few .. 1 all of them)
    float size;  // how tall the clouds are against how they were built
    float base;  // where their bases are here (world Y)
    float deck;  // how far the sky between them is filled in by a closed sheet (0..1)
    float tall;  // how deep that sheet is (blocks)
    float shade; // how far into one of the mod's storms this is (0..1): its cloud is darker towards its base
    float rift;  // how thin the sheet is here (0..1): the day comes through it
};

// The weather at a place (blocks from the camera, x and z), worked out from the noise and the mod's map. For the map
// below; everything else reads that (cloud_map).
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
    // At nothing the last wisps have gone too, but by a slope: a step here cut the clouds off as with a knife where one of
    // the mod's clear regions begins.
    m.level = 1.7 * sqrt(min(fill, 0.6)) - 0.25 - 0.75 * (1.0 - smoothstep(0.0, 0.03, fill));
    m.deck = max(smoothstep(0.55, 0.9, fill), closed);
    m.size = mix(0.72, 1.0, grown);
    float base = 16.0 * (mid.r - 0.5) + mix(-4.0, 4.0, grown);
    m.base = cloud_layer() + mix(clamp(base, -8.0, 10.0), -8.0, max(rainStrength, 0.7 * closed));
    m.tall = mix(26.0, 60.0 + 80.0 * deep, closed);
    m.level = mix(m.level + 0.5 * storm, 1.0, rainStrength);
    m.deck = mix(m.deck, 1.0, rainStrength);
    m.tall = mix(max(m.tall, 110.0 * storm), 70.0, rainStrength);
    m.shade = storm;
    vec4 thin = textureLod(cg_cloud_noise, vec3((at.x + 300.0) / 2048.0, 0.21 + turn, (at.y - 2.0 * at.x) / 2048.0), 0.0);
    m.rift = smoothstep(0.5, 0.75, thin.a * 0.7 + mid.a * 0.3);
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
    m.rift = 0.0;
    if (m.deck > 0.0) {
        vec4 b = textureLod(cg_sky_tex, (at + vec2(side, 0.0)) / vec2(sky_atlas_size), 0.0);
        m.tall = b.x;
        m.shade = b.y;
        m.rift = b.z;
    }
    return m;
}

// Whether there is any of a closed sheet over a place.
bool cloud_sheet_at(vec2 rel) {
    ivec2 at = ivec2(floor((rel - cloud_map_point(ivec2(0))) / cloud_map_cell + 0.5));
    return texelFetch(cg_sky_tex, cloud_map_origin + clamp(at, ivec2(0), ivec2(cloud_map_size.y - 1)), 0).a > 0.0;
}

// How far (blocks) a closed sky's underside hangs below its base: long rolls lying across the wind, with rounded pouches
// on them. From where the noise sits (cloud_distance's at).
float cloud_rolls(vec2 at) {
    vec2 w = vec2(at.x - 2.0 * at.y, 2.0 * at.x + at.y) / 8192.0;
    vec4 n = textureLod(cg_cloud_noise, vec3(w.x * 6.0, 0.83, w.y * 2.0), 0.0);
    return (n.a - 0.5) * 48.0 + (n.g - 0.45) * 14.0;
}

// How far (blocks) a point (rel: from the camera, x and z; y its height in the world) is from the clouds' surface as
// they are stored, without the small bubbles: less than 0 inside. Roughly: without the unevenness of the bases and of a
// closed sheet, for looks that only ask how much cloud there is some way off.
float cloud_distance_like(vec2 rel, float y, CloudMap map, bool roughly) {
    vec2 at = rel + g_cloud_anchor;
    float z = y - map.base;
    float up = max(z / map.size, cloud_foot);
    float row = clamp(up, 4.0 - cloud_field_rows.y, cloud_field_rows.x - cloud_field_rows.y - 4.0);
    vec3 q = vec3(at.x / cloud_field_span, (row + cloud_field_rows.y) / cloud_field_rows.x, at.y / cloud_field_span);
    float d = textureLod(cg_cloud_field, q, 0.0).r * cloud_field_range - cloud_field_low;
    d += max(d - cloud_field_bend, 0.0) * (cloud_field_steep - 1.0) - map.level * cloud_grow;
    d = (d + abs(up - row)) * min(map.size, 1.0);
    // The flat base, a little higher and lower from spot to spot.
    float under = 20.0 - z;
    if (under > d - 14.0) {
        // Where a sheet closes the sky the bases are lost in it.
        under -= roughly || map.deck > 0.5 ? 10.0
                : 20.0 * textureLod(cg_cloud_noise, vec3(at.x / 512.0, 0.57, at.y / 512.0), 0.0).a;
        // Rounded where it meets the sides.
        float f = clamp(0.5 + 0.5 * (under - d) / 14.0, 0.0, 1.0);
        d = mix(d, under, f) + 14.0 * f * (1.0 - f);
    }
    if (map.deck > 0.0) {
        float gone = (1.0 - map.deck) * 80.0;
        float top = z - map.tall;
        float low = -z;
        float sheet = max(top - 60.0, low - 26.0) + gone;
        if (sheet < d + 16.0) {
            sheet = max(top, low);
            if (!roughly && z > 0.5 * map.tall - 10.0) {
                // The top: broad swells with heads on them, their valleys not so deep that the sheet tears.
                vec4 n = textureLod(cg_cloud_noise, vec3(at.x / 2048.0, 0.13, at.y / 2048.0), 0.0);
                float heads = (n.a - 0.5) * 80.0 + (n.g - 0.45) * 75.0 + (n.b - 0.45) * 30.0;
                sheet = max(top - max(heads, -0.5 * map.tall), low - 32.0);
            }
            if (!roughly && z < 42.0) {
                sheet = max(z > 0.5 * map.tall - 10.0 ? sheet : -1e3, low - cloud_rolls(at));
            }
            sheet = sheet * 0.7 + gone;
            // The heaps grow out of it.
            float f = clamp(0.5 + 0.5 * (d - sheet) / 16.0, 0.0, 1.0);
            d = mix(d, sheet, f) - 16.0 * f * (1.0 - f);
        }
    }
    if (g_lane > 0.5) {
        float lane = lane_inside(rel, y - cloud_layer());
        if (lane > d - 12.0) {
            float f = clamp(0.5 + 0.5 * (lane - d) / 12.0, 0.0, 1.0);
            d = mix(d, lane, f) + 12.0 * f * (1.0 - f);
        }
    }
    return d;
}

float cloud_distance(vec2 rel, float y, CloudMap map) {
    return cloud_distance_like(rel, y, map, false);
}

float cloud_thick(float d) {
    return clamp(-d / cloud_edge, 0.0, 1.0);
}

// How little there is to see inside a cloud: 1 at night and under a closed sky, where its parts are all but one tone, 0 by
// day. The looks save there: flat undersides go without the smallest heaps, and more pixels are told from their neighbours.
// (Working out the light fewer times was tried too: it saves nothing and frays every edge between light and shade.)
float cloud_calm() {
    return max(g_night, max(rainStrength, g_water.z));
}

float g_cloud_soft; // the broad part of the noise at the last place cloud_worn looked (0.5 where it didn't look)
float g_cloud_crease; // and whether it is a crease between two heaps (1) or the crown of one (-1)

// How far the small bubbles move the surface in at a point (blocks; less than 0: out).
float cloud_worn(vec2 rel, float y, float z, float blur, float far) {
    float show = (1.0 - smoothstep(12.0, 40.0, blur)) * far;
    g_cloud_soft = 0.5;
    g_cloud_crease = 0.0;
    if (show <= 0.0) {
        return 0.0;
    }
    vec3 q = vec3(rel.x + g_cloud_anchor.x, y, rel.y + g_cloud_anchor.y) + g_cloud_churn;
    vec4 n = textureLod(cg_cloud_noise, q / 256.0, 0.0);
    g_cloud_soft = mix(0.5, n.a, show);
    float heads = 0.55 - (0.6 * n.g + 0.4 * n.b);
    float upper = smoothstep(2.0, 26.0, z);
    float worn = cloud_bumps * 2.0 * mix(0.3 * (n.a - 0.5), heads, upper);
    float crease = 1.2 * heads;
    float near = (1.0 - smoothstep(2.5, 10.0, blur)) * mix(0.25 - 0.25 * cloud_calm(), 1.0, upper);
    if (near > 0.0) {
        // Turned a little against the big ones, and pushed about by them, so no two heaps carry the same.
        vec3 w = q + (n.rgb - 0.5) * 10.0;
        vec4 h = textureLod(cg_cloud_noise, vec3(0.8 * w.x + 0.6 * w.z, w.y, 0.8 * w.z - 0.6 * w.x) / 102.4, 0.0);
        float small = 0.5 - (0.65 * h.g + 0.35 * h.b);
        worn += cloud_heaps * 2.0 * small * near;
        crease += 1.3 * small * near;
        float close = 1.0 - smoothstep(0.8, 4.0, blur);
        if (close > 0.0) {
            vec4 f = textureLod(cg_cloud_noise, (w + (h.rgb - 0.5) * 6.0) / 32.0, 0.0);
            float fine = 0.5 - (f.g * 0.6 + f.b * 0.4);
            worn += cloud_fine * 2.0 * fine * close * near;
            crease += 0.7 * fine * close * near;
        }
    }
    g_cloud_crease = clamp(1.6 * crease, -1.0, 1.0) * show;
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
    float ahead = mix(cloud_phase(cos_theta, -0.05), cloud_phase(cos_theta, 0.65), 0.5);
    float wide = mix(1.0, cloud_phase(cos_theta, 0.32), 0.5);
    return vec3(1.0, 0.97, 0.92) * 0.62 * exp(-tau) * ahead
            + vec3(1.0, 0.86, 0.74) * 0.34 * exp(-tau * 0.36) * wide
            + vec3(0.95, 0.84, 0.92) * 0.13 * exp(-tau * 0.1);
}

// The clouds' shade in the hour's colour (tools/sky_paint.py); in rain and under a closed sheet the grey of the sky.
vec3 cloud_sky_light() {
    vec3 c = texelFetch(cg_sky_tex, paint_origin + ivec2(paint_size.x, 1), 0).rgb;
    return mix(c, overcast_light() * 0.9, max(rainStrength, 0.35 * g_water.z));
}

// The high layer along a look (only up): its light (rgb, premultiplied) and what gets through it (a). Brush strokes
// (textures/cloud_streaks.dat) drawn out along the wind on a sheet far above, here a few, there none, from day to day;
// thin enough that the sky shows through, brighter towards the sun, and still in its light a while after the low
// clouds have lost it. From a point (scene space): the camera, or what water mirrors it at.
vec4 cirrus(vec3 dir, vec3 from) {
    vec4 none = vec4(0.0, 0.0, 0.0, 1.0);
    float height = cloud_layer() + cirrus_above - cameraPosition.y - from.y;
    if (dir.y < 0.06 || height <= 0.0 || !clouds_here()) {
        return none;
    }
    // Faster up there (8192 is still a whole number of every repeat below).
    vec2 at = g_cloud_anchor - cloud_drift() + from.xz + dir.xz * (height / dir.y);
    float patches = textureLod(cg_cloud_noise, vec3(at.x / 8192.0, 0.55 + cloud_weather_turn(), at.y / 8192.0), 0.0).a;
    float amount = smoothstep(0.3, 0.7, patches) * min(CLOUD_AMOUNT, 1.2) * (1.0 - rainStrength);
    // Fading out towards the horizon, where it gets very far away.
    amount *= smoothstep(0.06, 0.3, dir.y);
    if (amount <= 0.0) {
        return none;
    }
    // Turned to run about with the wind, by whole numbers of the sheet's repeat when a position wraps at 8192.
    vec2 w = vec2(at.x - at.y, at.x + at.y) / 8192.0;
    float alpha = textureLod(cg_cloud_streaks, w, 0.0).r * amount * 0.52;
    if (alpha <= 0.002) {
        return none;
    }
    float cos_theta = dot(dir, g_cloud_light.w > 0.5 ? g_sun_dir.xyz : g_moon_dir.xyz);
    vec3 light = g_cloud_light.rgb * (0.62 + 0.12 * cloud_phase(cos_theta, 0.6)) + cloud_sky_light() * 0.8;
    // By day the palest thing in the sky, silver where it is thickest. A thin veil of plain white over the deep blue comes
    // out lilac on the screen, so its thin places hold back their red; from a low sun it takes the hour's own colours.
    float day = smoothstep(0.12, 0.4, g_sun_dir.y);
    light *= mix(vec3(1.0), mix(vec3(0.9, 1.05, 1.12), vec3(1.14), smoothstep(0.05, 0.4, alpha)), day);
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
