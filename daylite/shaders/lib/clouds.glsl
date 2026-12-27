// The Overworld's clouds: the same heaps of cumulus as Vector's, in the same places, for a fraction of the looks. Both
// packs read them from a stored sky 4096 blocks across that holds how far every point is from the nearest cloud
// (textures/cloud_field.dat, shaderpack2/tools/cloud_field.py). What Vector then works out at every pixel, Daylite has
// ready:
// - Where to look. First a map of 256 x 128 tiles over the view says how far each can see before it may meet a cloud
//   (cloud_ahead, program/clouds.csh; Fuetterling's cone marching). A pixel of open sky reads its tile and is done, one with
//   a cloud in it starts right before the cloud, so most need four or five looks.
// - The light. How much of the sun's circle and of the open sky each point sees is baked for every point
//   (textures/cloud_light.dat, tools/cloud_bake.py): one read gives big soft shadows for any hour, where Vector asks the
//   clouds four times on the way to the sun.
// - The small heaps. Three sizes of them in one read, together with how steep they are (textures/cloud_heads.dat), so
//   what shapes the outline also gives each heap its light and its shaded side.
// A look sinks into a cloud's skin by a block or two and is coloured once, where it stopped: at the distance clouds are,
// Vector's go from clear to solid in a pixel or two as well. All of it is exact and the same every frame: no noise, nothing
// to settle, and the upscaler gets how the clouds move (program/dlss.fsh).
// Colours are the hour's own (lib/sky_paint.glsl), as in Vector. What the weather does is a map (cloud_place, made by
// program/sky.csh). A closed sky is a sheet with long rolls underneath and heads on top. Program/clouds.csh also keeps the
// clouds' shadows on the land and what water mirrors of them. What flies through them leaves a lane (lib/cloud_lane.glsl).

#if !defined LIB_CLOUDS
#define LIB_CLOUDS

#include "/lib/settings.glsl"
#include "/lib/sky.glsl"
#include "/lib/wind.glsl"
#include "/lib/weather.glsl"
#include "/lib/eyes.glsl"
#include "/lib/cloud_lane.glsl"

uniform sampler3D cg_cloud_field;
uniform sampler3D cg_cloud_light;
uniform sampler3D cg_cloud_heads;
uniform sampler2D cg_cloud_streaks; // shaderpack2/tools/cloud_streaks.py

const float cloud_reach = 6000.0;
const float cloud_far_sky = 60000.0; // a look that went out to the sky
const float cirrus_above = 900.0;    // the high streaks, over where the main layer's bases gather

// The stored clouds (shaderpack2/tools/cloud_field.py and tools/cloud_bake.py have the same numbers).
const float cloud_span = 4096.0;  // blocks before they repeat
const float cloud_grow = 48.0;    // blocks a cloud swells from first to last in the order they come in
const float cloud_foot = 26.0;    // under this height a cloud goes straight down
const float cloud_base = 10.0;    // to its flat base here
const float heads_span = 256.0;   // blocks before the small heaps repeat
const float heads_reach = 14.0;   // how far they carve the surface in or push it out, at most
const float heads_steep = 2.0;    // and how steeply

// How many looks a pixel may take from where its tile leaves it (most need four or five, only looks along a surface go on for
// long), and how carefully they go: 1 never further than is sure to be free.
#if CLOUD_QUALITY == 0
const int cloud_looks = 24;
const float cloud_care = 0.75;
#elif CLOUD_QUALITY == 1
const int cloud_looks = 32;
const float cloud_care = 0.8;
#elif CLOUD_QUALITY == 2
const int cloud_looks = 40;
const float cloud_care = 0.88;
#else
const int cloud_looks = 48;
const float cloud_care = 0.92;
#endif

// Where the stored clouds sit for a place (blocks from the camera, x and z): positions are taken within 8192 blocks
// (everything repeats evenly into it), so they stay exact far from the world's origin, less how far the wind has carried
// the clouds. Worked out once per invocation.
vec2 g_cloud_anchor;
vec3 g_cloud_churn; // the small heaps rise and turn over slowly

float cloud_weather_turn() {
    return float(cloud_ticks() % 384000) / 384000.0;
}

void cloud_begin() {
    g_cloud_anchor = vec2(cameraPositionInt.xz & 8191) + cameraPositionFract.xz - cloud_drift();
    float f = float(cloud_ticks() % 192000) / 192000.0;
    g_cloud_churn = vec3(0.0, -512.0 * f, 256.0 * f);
    g_lane = 0.0;
    g_by_lane = -1e3;
}

// --- The weather -------------------------------------------------------------------------------------------------------

struct CloudPlace {
    float level; // up to where in their order the clouds are there (0 the first few .. 1 all of them)
    float size;  // how tall they are against how they are stored
    float base;  // where their bases are (world Y)
    float deck;  // how far a closed sheet fills the sky between them (0..1)
    float tall;  // how deep that sheet is (blocks)
    float shade; // how far into one of the mod's storms this is (0..1)
    float rift;  // how thin the sheet is here (0..1): the day comes through it
};

// The weather at a place (blocks from the camera, x and z), as Vector's cloud_weather: for the map (program/sky.csh).
CloudPlace cloud_weather(vec2 rel) {
    vec2 at = rel + g_cloud_anchor;
    float turn = cloud_weather_turn();
    vec4 wide = textureLod(cg_cloud_noise, vec3(at.x / 8192.0, 0.37 + turn, at.y / 8192.0), 0.0);
    vec4 mid = textureLod(cg_cloud_noise, vec3((at.x + 1100.0) / 2048.0, 0.71 + turn, at.y / 2048.0), 0.0);
    vec4 thin = textureLod(cg_cloud_noise, vec3((at.x + 300.0) / 2048.0, 0.21 + turn, (at.y - 2.0 * at.x) / 2048.0), 0.0);
    float cover = (0.1 + 0.62 * smoothstep(0.25, 0.75, wide.a * 0.65 + mid.a * 0.35)) * CLOUD_AMOUNT;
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
    CloudPlace p;
    p.level = 1.7 * sqrt(min(fill, 0.6)) - 0.25 - 0.75 * (1.0 - smoothstep(0.0, 0.03, fill));
    p.level = mix(p.level + 0.5 * storm, 1.0, rainStrength);
    p.deck = mix(max(smoothstep(0.55, 0.9, fill), closed), 1.0, rainStrength);
    p.size = mix(0.72, 1.0, grown);
    p.base = cloud_layer() + mix(clamp(16.0 * (mid.r - 0.5) + mix(-4.0, 4.0, grown), -8.0, 10.0), -8.0, max(rainStrength, 0.7 * closed));
    p.tall = mix(max(mix(26.0, 60.0 + 80.0 * deep, closed), 110.0 * storm), 70.0, rainStrength);
    p.shade = storm;
    p.rift = smoothstep(0.5, 0.75, thin.a * 0.7 + mid.a * 0.3);
    return p;
}

// The weather's map, made once a frame for the whole sky: a point every 80 blocks on a grid fixed to the world, 128 x
// 128 of them round the camera, in two halves side by side.
const float cloud_map_cell = 80.0;

// A point's place (blocks from the camera).
vec2 cloud_map_point(ivec2 texel) {
    ivec2 low = ivec2(floor((vec2(cameraPositionInt.xz) + cameraPositionFract.xz) / cloud_map_cell)) - cloud_map_size.y / 2;
    return vec2((low + texel) * int(cloud_map_cell) - cameraPositionInt.xz) - cameraPositionFract.xz;
}

CloudPlace cloud_place(vec2 rel) {
    float side = float(cloud_map_size.y);
    vec2 at = (rel - cloud_map_point(ivec2(0))) / cloud_map_cell + 0.5;
    at = clamp(at, vec2(0.5), vec2(side - 0.5)) + vec2(cloud_map_origin);
    vec4 a = textureLod(cg_sky_tex, at / vec2(sky_atlas_size), 0.0);
    CloudPlace p = CloudPlace(a.x, a.y, a.z, a.w, 26.0, 0.0, 0.0);
    if (p.deck > 0.0) {
        vec4 b = textureLod(cg_sky_tex, (at + vec2(side, 0.0)) / vec2(sky_atlas_size), 0.0);
        p.tall = b.x;
        p.shade = b.y;
        p.rift = b.z;
    }
    return p;
}

// The weather for a stretch t blocks along a look: far off the smallest clouds are gone.
CloudPlace cloud_place_far(vec2 rel, float t) {
    CloudPlace p = cloud_place(rel);
    p.level -= 0.3 * smoothstep(1500.0, 5000.0, t);
    return p;
}

// --- The shape ---------------------------------------------------------------------------------------------------------

// How far (blocks) a closed sky's underside hangs below its base: long rolls lying across the wind, with rounded pouches
// on them.
const float rolls_reach = 34.0;
float cloud_rolls(vec2 at) {
    vec2 w = vec2(at.x - 2.0 * at.y, 2.0 * at.x + at.y) / 8192.0;
    vec4 n = textureLod(cg_cloud_noise, vec3(w.x * 6.0, 0.83, w.y * 2.0), 0.0);
    return (n.a - 0.5) * 48.0 + (n.g - 0.45) * 14.0;
}

// Its top: broad swells with heads on them.
float cloud_swells(vec2 at) {
    vec4 n = textureLod(cg_cloud_noise, vec3(at.x / 2048.0, 0.13, at.y / 2048.0), 0.0);
    return (n.a - 0.5) * 80.0 + (n.g - 0.45) * 75.0 + (n.b - 0.45) * 30.0;
}

float g_cloud_within; // how far in from the clouds' sides the last place asked about lay (blocks): how thick a base is there

// How far (blocks) a point (rel: from the camera, x and z; y its height in the world) is from the clouds' surface, the
// small heaps left out: less than 0 inside. roughly: a closed sheet's unevenness only as far as it can reach.
float cloud_distance(vec2 rel, float y, CloudPlace p, bool roughly) {
    vec2 at = rel + g_cloud_anchor;
    float z = y - p.base;
    float d = 1e3;
    g_cloud_within = 0.0;
    // (Under a closed sheet its underside is all there is.)
    if (p.deck < 0.99 || z > 30.0) {
        float up = max(z / p.size, cloud_foot);
        float row = clamp(up, -4.0, 308.0);
        d = textureLod(cg_cloud_field, vec3(at.x / cloud_span, (row + 8.0) / 320.0, at.y / cloud_span), 0.0).r * 128.0 - 40.0;
        d += max(d - 76.0, 0.0) * 15.0 - p.level * cloud_grow;
        d = (d + abs(up - row)) * p.size;
        g_cloud_within = max(-d, 0.0);
        // The flat base, rounded where it meets the sides.
        float under = cloud_base - z;
        float f = clamp(0.5 + 0.5 * (under - d) / 14.0, 0.0, 1.0);
        d = mix(d, under, f) + 14.0 * f * (1.0 - f);
    }
    if (p.deck > 0.0) {
        float gone = (1.0 - p.deck) * 80.0;
        float top = z - p.tall;
        float low = -z;
        float sheet = max(top - 60.0, low - rolls_reach) + gone;
        if (!roughly && sheet < min(d, 8.0)) {
            sheet = max(top, low);
            if (z > 0.5 * p.tall - 10.0) {
                sheet = max(top - max(cloud_swells(at), -0.5 * p.tall), low - 32.0);
            } else {
                sheet = low - cloud_rolls(at);
            }
            sheet = sheet * 0.7 + gone;
        }
        // The heaps grow out of it.
        float f = clamp(0.5 + 0.5 * (d - sheet) / 16.0, 0.0, 1.0);
        d = mix(d, sheet, f) - 16.0 * f * (1.0 - f);
    }
    if (g_lane > 0.5) {
        // What you flew through is out of it.
        g_by_lane = lane_inside(rel, y - cloud_layer());
        float f = clamp(0.5 + 0.5 * (g_by_lane - d) / 12.0, 0.0, 1.0);
        d = mix(d, g_by_lane, f) + 12.0 * f * (1.0 - f);
    }
    return d;
}

// The small heaps at a point: x how far they carve the surface in (blocks), y z how steeply that changes along the light's
// circle, w the broad smooth part of their noise. close: how fully a second, finer lot of them shows (0..1), which only what
// is near needs.
vec4 cloud_heads(vec2 rel, float y, float close) {
    vec3 q = vec3(rel.x + g_cloud_anchor.x, y, rel.y + g_cloud_anchor.y) + g_cloud_churn;
    vec4 n = textureLod(cg_cloud_heads, q / heads_span, 0.0);
    vec3 h = vec3((n.r * 2.0 - 1.0) * heads_reach, (n.gb * 2.0 - 1.0) * heads_steep);
    if (close > 0.0) {
        vec4 f = textureLod(cg_cloud_heads, q / (heads_span * 0.3125) + 0.37, 0.0);
        h += vec3((f.r * 2.0 - 1.0) * heads_reach * 0.3125, (f.gb * 2.0 - 1.0) * heads_steep) * close;
    }
    return vec4(h, n.a);
}

// How far they and the unevenness of the flat base move the surface in, z blocks over the base. Far off the clouds are broad
// quiet shapes: blur says how much of them a pixel covers (blocks). deck: a closed sheet's rolls are long and calm.
float heads_carve(vec4 heads, float z, float blur, float deck) {
    return mix(((heads.w - 0.5) * 20.0 + 0.15 * heads.x) * (1.0 - 0.6 * deck), heads.x, smoothstep(2.0, 26.0, z)) * (1.0 - smoothstep(4.0, 12.0, blur));
}

// --- The light ---------------------------------------------------------------------------------------------------------

// Henyey-Greenstein, 1 for light scattered the same way in every direction.
float cloud_phase(float cos_theta, float g) {
    float g2 = g * g;
    return (1.0 - g2) / pow(max(1.0 + g2 - 2.0 * g * cos_theta, 1e-4), 1.5);
}

// How much of the sun's (or the moon's) light a cloud sends on towards the eye, with tau of cloud before the light: cream
// first, warmer further in, lilac deep down. As Vector's.
vec3 cloud_key(float tau, float cos_theta) {
    float ahead = mix(cloud_phase(cos_theta, -0.05), cloud_phase(cos_theta, 0.65), 0.5);
    float wide = mix(1.0, cloud_phase(cos_theta, 0.32), 0.5);
    return vec3(1.0, 0.97, 0.92) * 0.62 * exp(-tau) * ahead
            + vec3(1.0, 0.86, 0.74) * 0.34 * exp(-tau * 0.36) * wide
            + vec3(0.95, 0.84, 0.92) * 0.13 * exp(-tau * 0.1);
}

vec3 cloud_light_dir() {
    return g_cloud_light.w > 0.5 ? g_sun_dir.xyz : g_moon_dir.xyz;
}

// The clouds' shade in the hour's colour (tools/sky_paint.py); in rain and under a closed sheet the grey of the sky.
vec3 cloud_sky_light() {
    vec3 c = texelFetch(cg_sky_tex, paint_origin + ivec2(paint_size.x, 1), 0).rgb;
    return mix(c, overcast_light() * 0.9, max(rainStrength, 0.35 * g_water.z));
}

// The light a point on the clouds' surface sends to the eye, t blocks along a look. blur: how much of the cloud a pixel covers
// (blocks); thick: how much cloud lies behind it along the look (0 next to none .. 1); within: how thick a base is there
// (blocks).
vec3 cloud_color(vec3 dir, vec2 rel, float y, float t, vec4 heads, float blur, float thick, float within, CloudPlace p) {
    vec2 at = rel + g_cloud_anchor;
    float z = y - p.base;
    vec3 l = cloud_light_dir();
    float tilt = radians(sunPathRotation);
    vec2 way = vec2(l.x, l.y * cos(tilt) + l.z * sin(tilt));
    vec4 baked = textureLod(cg_cloud_light, vec3(at.x / cloud_span, (clamp(z / p.size, -4.0, 304.0) + 8.0) / 320.0, at.y / cloud_span), 0.0);
    // How well the light gets there: past the big forms (baked), and onto this side of the small heap.
    float side = dot(baked.rg * 2.0 - 1.0, way);
    float past = side - (baked.b * 2.0 - 1.0);
    // Light has no way up through a base but where it is thin, near the cloud's edge; and from below it, at dusk.
    float under_base = (1.0 - smoothstep(14.0, 34.0, z)) * (1.0 - p.deck);
    past = mix(past, max(mix(-0.8, past, exp(-within / 14.0)), -1.0 * way.y), under_base);
    heads.xyz *= 1.0 - smoothstep(3.0, 9.0, blur);
    heads.yz *= mix(0.3, 1.0, smoothstep(4.0, 40.0, z));
    float turned = dot(heads.yz, way);
    // Seen against the light, the side between is dark almost up to the edge.
    float cos_theta = dot(dir, l);
    float lit = smoothstep(-0.2, 0.25, past - 0.25 * smoothstep(0.3, 1.0, cos_theta) + mix(0.3, 0.12, p.deck) * turned);
    float facing = smoothstep(-0.4, 1.0, side + 0.9 * turned);
    float tau = 6.0 * (1.0 - lit) + 0.9 * (1.0 - facing)
            // What a small heap turns away from the light lies in its own shade, in full sun too.
            + 2.1 * smoothstep(-0.1, 0.9, 0.05 * heads.x - turned);
#if CLOUD_QUALITY >= 2
    // High and Ultra also look a few steps towards the light: heap by heap, what stands right before it.
    if (blur < 4.0 && lit > 0.0 && p.deck < 1.0) {
        const float ahead = 11.0;
        vec2 there = rel + l.xz * ahead;
        float up = y + l.y * ahead;
        float d = cloud_distance(there, up, p, true) + heads_carve(cloud_heads(there, up, 0.0), up - p.base, blur, p.deck);
        tau += 3.2 * (1.0 - smoothstep(-8.0, 5.0, d)) * (1.0 - smoothstep(2.0, 4.0, blur)) * (1.0 - p.deck);
    }
#endif
    // Inside a cloud it is the darker the deeper in. (On its base, within only says how thick it is there.)
    float deep = max(within - 6.0, 0.0) * (1.0 - under_base);
    tau += 0.14 * deep;
    // The silver edge: seen towards the light, an outline is thin enough for it to come through. It runs along the light's side
    // (and a base, which a low sun gets under), here and there broken by a heap that turns away; all the way round only where
    // the light stands right behind.
    float sunward = mix(mix(side, 0.3, under_base), 0.4, smoothstep(0.88, 0.98, cos_theta)) + 0.55 * max(turned, -0.5);
    float rim = (1.0 - smoothstep(0.0, 0.62, thick)) * smoothstep(0.0, 0.8, cos_theta) * smoothstep(-0.7, 0.0, past)
            * smoothstep(-0.3, 0.3, sunward);
    tau *= 1.0 - 0.85 * rim;
    facing = max(facing, 0.8 * rim);
    // Shade is never one flat tone: it goes a little lighter and darker, as if laid on with a broad brush, and the creases
    // between the heaps are deeper and their crowns lighter, in the sun and out of it.
    float crease = clamp(heads.x / 7.0, -1.0, 1.0);
    float brushed = (1.0 + 0.75 * (heads.w - 0.5)) * (1.0 - 0.3 * crease);
    float open = clamp(baked.a + 0.5 * heads.z, 0.0, 1.0) * exp(-deep / 60.0);
    // In the lower half of a closed sheet the sun and the open sky have no way in.
    float buried = smoothstep(0.86, 0.98, p.deck) * (1.0 - smoothstep(0.4, 0.7, z / p.tall));
    tau = mix(tau, 12.0, buried);
    open = mix(open, 0.2, buried);
    // Seen from above, a closed sheet's valleys lie in the shade of what stands round them.
    float crest = mix(1.0, smoothstep(-38.0, 26.0, z - p.tall) * 0.68 + 0.38, p.deck);
    vec3 shade = cloud_sky_light();
    vec3 sun = g_cloud_light.rgb;
    vec3 c = sun * cloud_key(tau, cos_theta) * mix(0.42, 1.0, facing) * (1.0 - 0.35 * max(crease, 0.0)) * crest
            + shade * (mix(0.62, 1.18, open) * brushed)
            + sun * max(l.y, 0.0) * vec3(0.055, 0.055, 0.045) * (1.0 - 0.75 * p.deck) * exp(-max(z, 0.0) * 0.02);
    if (p.deck > 0.0) {
        // Under a closed sky what hangs low is dark, the hollows between are lighter, and where the sheet is thin the day
        // comes through. A storm's is a dark slate.
        float under = (1.0 - smoothstep(25.0, 90.0, z)) * p.deck;
        float lift = smoothstep(-24.0, 24.0, z);
        vec3 dark = mix(vec3(1.0), vec3(0.26, 0.3, 0.37), p.shade);
        vec3 day = (shade * 0.45 + sun * 0.06) * p.rift * (1.0 - 0.65 * p.shade);
        c = mix(c, c * mix(0.62, 1.25, lift) * dark + day * lift, under);
    }
    // Far off they fade into the sky behind them.
    vec3 level = normalize(vec3(dir.x, max(dir.y, 0.02), dir.z));
    float far_off = t * length(dir.xz);
    float haze = 1.0 - exp(-far_off / mix(2600.0, 1100.0, rainStrength)) * (1.0 - smoothstep(0.45, 0.8, far_off / cloud_reach));
    return mix(c, sky_look(sky_air_seen(level), level), haze);
}

// --- The looks ---------------------------------------------------------------------------------------------------------

// Where a look from the height y0 (world Y) goes into the clouds' layer and out of it, as far as they reach (blocks along
// it; out before in where it never does).
vec2 cloud_ends(float y0, vec3 dir) {
    float bottom = cloud_bottom();
    float top = bottom + cloud_depth;
    vec2 ends = vec2(0.0, 1e9);
    if (abs(dir.y) > 1e-5) {
        float a = (bottom - y0) / dir.y;
        float b = (top - y0) / dir.y;
        ends = vec2(max(min(a, b), 0.0), max(a, b));
    } else if (y0 < bottom || y0 > top) {
        return vec2(0.0, -1.0);
    }
    return vec2(ends.x, min(ends.y, cloud_reach / max(length(dir.xz), 1e-4)));
}

// How far a whole bundle of looks goes before one of them may meet a cloud: cone, how wide it gets per block. Less than 0:
// none of them ever does.
float cloud_clear(vec3 from, vec3 dir, float cone) {
    float y0 = cameraPosition.y + from.y;
    vec2 ends = cloud_ends(y0, dir + vec3(0.0, abs(dir.y) < 1e-4 ? 1e-4 : 0.0, 0.0));
    float slack = cone * 1.5;
    vec2 up = cloud_ends(y0, vec3(dir.x, dir.y + slack, dir.z));
    vec2 down = cloud_ends(y0, vec3(dir.x, dir.y - slack, dir.z));
    float t = min(ends.y > ends.x ? ends.x : 1e9, min(up.y > up.x ? up.x : 1e9, down.y > down.x ? down.x : 1e9));
    float t1 = max(ends.y > ends.x ? ends.y : -1.0, max(up.y > up.x ? up.y : -1.0, down.y > down.x ? down.y : -1.0));
    for (int i = 0; i < 64 && t < t1; i++) {
        vec2 rel = from.xz + dir.xz * t;
        CloudPlace p = cloud_place_far(rel, t);
        float wide = t * cone;
        float d = cloud_distance(rel, y0 + dir.y * t, p, true) - heads_reach - wide;
        if (d < 1.0) {
            return t;
        }
        // (Where the weather closes the sky further on, the stored clouds don't know of it.)
        t += clamp(d * 0.95, 4.0, 200.0);
    }
    return t < t1 ? t : -1.0;
}

// How much a cloud's skin takes from a look between two places on it (t0 and t1 along it, d0 and d1 blocks from the surface),
// the distance changing evenly between them. The skin goes from clear to dense over 2 x soft blocks; through is what gets
// through so far, stopped sums up where the rest ended.
float cloud_skin_sum(float d, float soft) {
    float e = max(soft - d, 0.0);
    return e < 2.0 * soft ? e * e / (4.0 * soft) : -d;
}

void cloud_skin(float t0, float d0, float t1, float d1, float soft, float dense, inout float through, inout float stopped) {
    float fall = d0 - d1;
    float mean = abs(fall) < 0.02 ? clamp(0.5 - 0.25 * (d0 + d1) / soft, 0.0, 1.0)
            : (cloud_skin_sum(d1, soft) - cloud_skin_sum(d0, soft)) / fall;
    float left = through * exp(-dense * mean * (t1 - t0));
    float enters = d0 > soft && fall > 0.0 ? mix(t0, t1, clamp((d0 - soft) / fall, 0.0, 1.0)) : t0;
    stopped += (through - left) * (enters + min(0.5 * (t1 - enters), soft + 1.0 / dense));
    through = left;
}

// The clouds along a look from a point (from: scene space), from start blocks on, up to most blocks off: their light (rgb,
// premultiplied) and what gets through them (a). pixel: the angle the look stands for. mid: how far off they are.
//
// Close by a cloud's skin is soft: a look sinks in a block or two, more where it only grazes it, and is coloured once, where
// on average it stopped. Between two looks the distance is taken to change evenly, so the skin is summed exactly and never
// has to be stepped through. Further off than a pixel is fine it is solid, and an outline is as soft as a pixel.
vec4 clouds_along(vec3 from, vec3 dir, float start, float most, float pixel, int looks, out float mid) {
    vec4 seen = vec4(0.0, 0.0, 0.0, 1.0);
    mid = cloud_far_sky;
    float y0 = cameraPosition.y + from.y;
    vec2 ends = cloud_ends(y0, dir);
    float t = max(start, ends.x);
    float t1 = min(ends.y, most);
    if (t >= t1) {
        return seen;
    }
    CloudPlace p = cloud_place_far(from.xz + dir.xz * t, t);
    float asked = t;
    float t_was = t;
    float d_was = 1e3;
    bool rough_was = true;
    float t_in = 0.0;      // where it was well inside, before it went back for a second look
    float d_in = 0.0;
    bool back = false;
    float through = 1.0;   // what gets through the piece of cloud the look is in
    float stopped = 0.0;   // and where the rest was stopped (summed)
    float edge = 0.0;      // how much of the pixel that piece covers, should the look only pass it by
    float nearest = 1e3;
    float nearest_at = t;
    float within = 0.0;
    bool in_lane = false;
    for (int i = 0; i < looks; i++) {
        vec2 rel = from.xz + dir.xz * t;
        if (abs(t - asked) > 100.0) {
            p = cloud_place_far(rel, t);
            asked = t;
        }
        float y = y0 + dir.y * t;
        float wide = t * pixel;
        // Less strict the longer it takes, which only looks along a surface do.
        float late = float(i) / float(looks);
        float broad = cloud_distance(rel, y, p, false) + 0.6 * wide - 2.0 * late * late * late;
        float d = broad; // with the small heaps
        in_lane = in_lane || g_by_lane > 0.0;
        bool rough = broad >= heads_reach;
        if (!rough) {
#if CLOUD_QUALITY >= 2
            vec4 heads = cloud_heads(rel, y, 1.0 - smoothstep(0.3, 1.0, wide));
#else
            vec4 heads = cloud_heads(rel, y, 0.0);
#endif
            // (They swell a cloud's skin and leave nothing hanging in the air beside it.)
            d += heads_carve(heads, y - p.base, wide, p.deck) * (1.0 - smoothstep(4.0, heads_reach, broad));
        }
        float soft = 0.9 + 0.3 * wide;
        float dense = 0.55 + 6.0 * wide * wide;
        if (d_in == 0.0 && d < -1.5 - wide && d_was > soft && i > 0 && i < looks - 1) {
            // Well past the surface: back to about where it went in, for a second look.
            t_in = t;
            d_in = d;
            t = mix(t_was, t, d_was / (d_was - d));
            continue;
        }
        if (!back && d > d_was && d_was > 0.0 && t - t_was > 0.9 * (d_was + d) && d_was < 10.0 + 3.0 * wide && i > 0
                && i < looks - 1) {
            // It went further than was sure to be free, and is on its way out already: there may have been an edge between.
            back = true;
            t = mix(t_was, t, d_was / (d_was + d));
            continue;
        }
        back = false;
        if (i > 0) {
            cloud_skin(t_was, d_was, t, d, soft, dense, through, stopped);
        }
        if (d_in < 0.0) {
            cloud_skin(t, d, t_in, d_in, soft, dense, through, stopped);
            t = t_in;
            d = d_in;
            d_in = 0.0;
        }
        if (d < nearest) {
            nearest = d;
            nearest_at = t;
            within = g_cloud_within;
            edge = clamp(1.0 - (d - 0.3 - 0.4 * wide) / (1.1 * wide + 0.3), 0.0, 1.0) * smoothstep(0.1, 0.4, wide);
        }
        float closer = i == 0 ? 1.0 : (d_was - (rough_was ? broad : d)) / max(t - t_was, 1e-3);
        t_was = t;
        d_was = d;
        rough_was = rough;
        // Coming closer it goes as far as the last two places say the surface is, on its way out from beside a cloud a
        // little further than is sure. Up to the gentle underside of a closed sheet it can trust them more.
        float care = p.deck > 0.99 && y < p.base ? clamp(0.7 * dir.y + 0.15, 0.2, cloud_care) : cloud_care;
        t += max(d * (closer > 0.0 ? 1.0 / max(closer, care) : 1.2), (0.6 * wide + 0.5) * (1.0 + 0.1 * float(i) + 0.015 * float(i * i)));

        bool done = through < 0.04 || edge >= 1.0 || i == looks - 1 || t >= t1;
        float cover = through < 0.04 ? 1.0 : max(1.0 - through, edge);
        if (done && most > ends.y && (y0 < p.base ? dir.y > 0.0 : dir.y < 0.0 && y0 > p.base + p.tall)) {
            // No look finds its way through a closed sheet but by the lane: it ends about where the sheet is.
            float shut = in_lane ? 0.0 : smoothstep(0.8, 1.0, p.deck);
            float sheet = (y0 < p.base ? p.base - y0 : p.base + p.tall - y0) / dir.y;
            nearest_at = cover < 0.5 ? min(max(t_was, sheet), ends.y) : nearest_at;
            cover = max(cover, shut);
        }
        if (cover > 0.02 && (done || (closer < 0.0 && d > soft + 1.5 * wide))) {
            // Through this piece, or no further: its light.
            float at = through < 0.9 ? stopped / (1.0 - through) : nearest_at;
            rel = from.xz + dir.xz * at;
            y = y0 + dir.y * at;
            // How much cloud lies behind its skin along the look: towards the light, little of it lets the light through.
            float thick = 1.0;
            if (dot(dir, cloud_light_dir()) > 0.0) {
                const float behind = 18.0;
                thick = clamp(-cloud_distance(rel + dir.xz * behind, y + dir.y * behind, p, true) / behind, 0.0, 1.0);
            }
            vec4 heads = cloud_heads(rel, y, 1.0 - smoothstep(0.6, 2.0, at * pixel));
            vec3 c = cloud_color(dir, rel, y, at, heads, at * pixel, thick, within, p);
            cover *= 1.0 - smoothstep(0.7 * cloud_reach, cloud_reach, at * length(dir.xz));
            mid = seen.a >= 1.0 ? at : mid;
            seen.rgb += seen.a * cover * c;
            seen.a *= 1.0 - cover;
            through = 1.0;
            stopped = 0.0;
            edge = 0.0;
            nearest = 1e3;
        }
        if (done) {
            break;
        }
    }
    return seen;
}

// The high streaks along a look (only up): their light (rgb, premultiplied) and what gets through them (a). Brush strokes on
// a flat sheet far above, here a few and there none (cirrus_amount), thin enough that the sky shows through, still in the
// sun a while after the low clouds have lost it. As Vector's.
float cirrus_amount(vec3 dir, vec3 from) {
    float height = cloud_layer() + cirrus_above - cameraPosition.y - from.y;
    if (dir.y < 0.05 || height <= 0.0) {
        return 0.0;
    }
    vec2 at = g_cloud_anchor - cloud_drift() + from.xz + dir.xz * (height / dir.y);
    float patches = textureLod(cg_cloud_noise, vec3(at.x / 8192.0, 0.55 + cloud_weather_turn(), at.y / 8192.0), 0.0).a;
    return smoothstep(0.3, 0.7, patches) * min(CLOUD_AMOUNT, 1.2) * (1.0 - rainStrength) * smoothstep(0.06, 0.3, dir.y);
}

vec4 cirrus(vec3 dir, vec3 from, float amount) {
    const vec4 none = vec4(0.0, 0.0, 0.0, 1.0);
    if (amount <= 0.0) {
        return none;
    }
    float height = cloud_layer() + cirrus_above - cameraPosition.y - from.y;
    vec2 at = g_cloud_anchor - cloud_drift() + from.xz + dir.xz * (height / max(dir.y, 0.03));
    vec2 w = vec2(at.x - at.y, at.x + at.y) / 8192.0;
    float alpha = textureLod(cg_cloud_streaks, w, 0.0).r * amount * 0.52;
    if (alpha <= 0.002) {
        return none;
    }
    vec3 light = g_cloud_light.rgb * (0.62 + 0.12 * cloud_phase(dot(dir, cloud_light_dir()), 0.6)) + cloud_sky_light() * 0.8;
    // A thin veil of plain white over deep blue comes out lilac on the screen, so by day its thin places hold back their red.
    float day = smoothstep(0.12, 0.4, g_sun_dir.y);
    light *= mix(vec3(1.0), mix(vec3(0.9, 1.05, 1.12), vec3(1.14), smoothstep(0.05, 0.4, alpha)), day);
    return vec4(light * alpha, 1.0 - alpha);
}

// --- What a pixel sees -------------------------------------------------------------------------------------------------

// The tiles: 256 x 128 of them over the view, in the sky's tables. x how far a tile's looks go before they may meet a cloud
// (blocks; less than 0: never), y how much of the high streaks there is, z about how far off the cloud is, w 1 while there is
// a lane through the clouds (lib/cloud_lane.glsl), and 2 more where the tile's middle look does end in a cloud.
const ivec2 cloud_tiles = ivec2(256, 128);
const ivec2 cloud_tiles_origin = ivec2(0, 1452);

vec4 cloud_ahead(ivec2 texel) {
    ivec2 tile = ivec2((vec2(texel) + 0.5) / render_size() * vec2(cloud_tiles));
    return texelFetch(cg_sky_tex, cloud_tiles_origin + clamp(tile, ivec2(0), cloud_tiles - 1), 0);
}

// The clouds a render pixel sees along dir before what is most blocks off (cloud_far_sky: the sky): their light (rgb,
// premultiplied) and what gets through them (a).
vec4 clouds_seen(ivec2 texel, vec3 dir, float most) {
    vec4 seen = vec4(0.0, 0.0, 0.0, 1.0);
    if (!clouds_here()) {
        return seen;
    }
    vec4 ahead = cloud_ahead(texel);
    bool heaps = ahead.x >= 0.0 && ahead.x < most;
    bool high = ahead.y > 0.0 && most >= cloud_far_sky;
    if (!heaps && !high) {
        return seen;
    }
    cloud_begin();
    g_lane = mod(ahead.w, 2.0);
    if (heaps) {
        float mid;
        // From inside a lane they start right at its wall and go along it, out to the sky behind.
        int looks = cloud_looks + (g_lane > 0.5 ? 28 : 0);
        seen = clouds_along(vec3(0.0), dir, ahead.x, most, pixel_angle(), looks, mid);
    }
    if (high && seen.a > 0.0) {
        vec4 c = cirrus(dir, vec3(0.0), ahead.y);
        seen.rgb += seen.a * c.rgb;
        seen.a *= c.a;
    }
    return seen;
}

// What a pixel shows dist blocks off along dir, with the clouds before it. Only one who looks from among the clouds or over
// them has any there, or one who looks up at a peak that stands in them.
vec3 clouds_over(vec3 color, ivec2 texel, vec3 dir, float dist) {
    if (max(cameraPosition.y, cameraPosition.y + dir.y * dist) <= cloud_bottom()) {
        return color;
    }
    vec4 clouds = clouds_seen(texel, dir, dist);
    return color * clouds.a + clouds.rgb * eyes_reach(dist);
}

// How much of a puff of smoke or a spark dist blocks off along dir the clouds before it leave to be seen. These are too many,
// too small and too soft for looks of their own: the tile's one says it, and only up there it is even asked.
float clouds_leave(ivec2 texel, vec3 dir, float dist) {
    if (max(cameraPosition.y, cameraPosition.y + dir.y * dist) <= cloud_bottom() || !clouds_here()) {
        return 1.0;
    }
    vec4 ahead = cloud_ahead(texel);
    return ahead.w > 1.5 ? 1.0 - smoothstep(ahead.z, ahead.z + 8.0, dist) : 1.0;
}

#endif
