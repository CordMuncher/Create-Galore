// The Overworld's clouds: the same heaps of cumulus as Vector's (textures/cloud_field.dat, shaderpack2/tools/
// cloud_field.py: how far every point of a sky 4096 blocks across is from the nearest cloud), looked at far more cheaply:
// - a look strides through clear air by that distance and stops at the first cloud's surface, which it takes for solid;
//   Vector goes on into it and adds up what is inside;
// - the light on it comes from the same stored distances: a point with more cloud between it and the sun lies in the
//   shade, asked at one or two places on the way instead of all along it;
// - what the weather does (how much cloud, how tall) is asked once for each look, where it crosses the layer.
// Their colours are the hour's own (lib/sky_paint.glsl), as in Vector. program/clouds.csh keeps their shadows on the land
// and what water mirrors of them, a share of each map every frame.

#if !defined LIB_CLOUDS
#define LIB_CLOUDS

#include "/lib/settings.glsl"
#include "/lib/sky.glsl"
#include "/lib/wind.glsl"
#include "/lib/weather.glsl"

uniform sampler3D cg_cloud_field;

const float cloud_reach = 6000.0;
const float cloud_far_sky = 60000.0; // a look that went out to the sky
const float cloud_span = 4096.0;     // the field's numbers, as shaderpack2/tools/cloud_field.py has them
const float cloud_grow = 48.0;
const float cloud_foot = 26.0;

#if CLOUD_QUALITY == 0
const int cloud_looks = 14;
#elif CLOUD_QUALITY == 1
const int cloud_looks = 20;
#elif CLOUD_QUALITY == 2
const int cloud_looks = 28;
#else
const int cloud_looks = 40;
#endif

vec2 g_cloud_anchor;

void cloud_begin() {
    g_cloud_anchor = vec2(cameraPositionInt.xz & 8191) + cameraPositionFract.xz - cloud_drift();
}

struct CloudPlace {
    float level; // up to where in their order the clouds are there
    float size;  // how tall they are against how they are stored
    float base;  // where their bases are (world Y)
    float deck;  // how far a closed sheet fills the sky between them (0..1)
    float tall;  // how deep that sheet is
};

// The weather at a place (blocks from the camera, x and z), as Vector's cloud_weather.
CloudPlace cloud_place(vec2 rel) {
    vec2 at = rel + g_cloud_anchor;
    float turn = float(cloud_ticks() % 384000) / 384000.0;
    vec4 wide = textureLod(cg_cloud_noise, vec3(at.x / 8192.0, 0.37 + turn, at.y / 8192.0), 0.0);
    vec4 mid = textureLod(cg_cloud_noise, vec3((at.x + 1100.0) / 2048.0, 0.71 + turn, at.y / 2048.0), 0.0);
    float cover = (0.1 + 0.62 * smoothstep(0.25, 0.75, wide.a * 0.65 + mid.a * 0.35)) * CLOUD_AMOUNT;
    float grown = smoothstep(0.2, 0.6, wide.r);
    float closed = 0.0;
#if defined MOD_WEATHER
    Weather theirs = weather_at(rel);
    if (theirs.known > 0.0) {
        float c = weather_cover(theirs.amount);
        closed = smoothstep(0.85, 1.0, c) * theirs.known;
        cover = mix(cover, mix(c * CLOUD_AMOUNT, c, closed), theirs.known);
    }
#endif
    cover = clamp(cover + (mid.g - 0.5) * 0.25 * smoothstep(0.0, 0.2, cover) * (1.0 - closed), 0.0, 1.0);
    float fill = weather_sky(cover);
    CloudPlace p;
    p.level = mix(1.7 * sqrt(min(fill, 0.6)) - 0.25 - 0.75 * (1.0 - smoothstep(0.0, 0.03, fill)), 1.0, rainStrength);
    p.deck = mix(max(smoothstep(0.55, 0.9, fill), closed), 1.0, rainStrength);
    p.size = mix(0.72, 1.0, grown);
    p.base = cloud_layer() + mix(clamp(16.0 * (mid.r - 0.5) + mix(-4.0, 4.0, grown), -8.0, 10.0), -8.0, max(rainStrength, 0.7 * closed));
    p.tall = mix(26.0, 70.0, max(closed, rainStrength));
    return p;
}

// How far (blocks) a point is from the clouds' surface: less than 0 inside.
float cloud_distance(vec2 rel, float y, CloudPlace p) {
    vec2 at = rel + g_cloud_anchor;
    float z = y - p.base;
    float up = max(z / p.size, cloud_foot);
    float row = clamp(up, -4.0, 308.0);
    float d = textureLod(cg_cloud_field, vec3(at.x / cloud_span, (row + 8.0) / 320.0, at.y / cloud_span), 0.0).r * 128.0 - 40.0;
    d += max(d - 76.0, 0.0) * 15.0 - p.level * cloud_grow;
    d = (d + abs(up - row)) * p.size;
    d = max(d, 10.0 - z);
    if (p.deck > 0.0) {
        float sheet = max(z - p.tall, -z) + (1.0 - p.deck) * 80.0;
        d = min(d, sheet);
    }
    return d;
}

// The clouds along a look from a point (from: scene space), up to most blocks off: their light (rgb, premultiplied) and what gets
// through them (a); mid: how far off they are.
vec4 clouds_along(vec3 dir, vec3 from, float most, int looks, out float mid) {
    mid = cloud_far_sky;
    vec4 none = vec4(0.0, 0.0, 0.0, 1.0);
    if (!clouds_here()) {
        return none;
    }
    float y0 = cameraPosition.y + from.y;
    float low = cloud_layer() - 10.0;
    float high = cloud_layer() + 300.0;
    float t0 = 0.0;
    float t1 = min(most, cloud_reach);
    if (abs(dir.y) > 1e-4) {
        float a = (low - y0) / dir.y;
        float b = (high - y0) / dir.y;
        t0 = max(t0, min(a, b));
        t1 = min(t1, max(a, b));
    } else if (y0 < low || y0 > high) {
        return none;
    }
    if (t0 >= t1) {
        return none;
    }
    CloudPlace place = cloud_place(from.xz + dir.xz * min(t0 + 60.0, t1));
    float t = t0;
    float cover = 0.0;
    float nearest = 1e6;
    float hit = -1.0;
    float width = pixel_angle() * 1.5;
    for (int i = 0; i < looks && t < t1; i++) {
        vec3 p = from + dir * t;
        float d = cloud_distance(p.xz, p.y + cameraPosition.y, place);
        float wide = 1.0 + t * width;
        nearest = min(nearest, d / wide);
        if (d < 0.5) {
            hit = t;
            cover = 1.0;
            break;
        }
        if (hit < 0.0 && d < wide) {
            hit = t;
        }
        t += max(d * 0.9, wide);
    }
    cover = max(cover, 1.0 - clamp(nearest, 0.0, 1.0));
    if (cover <= 0.0) {
        return none;
    }
    t = hit < 0.0 ? t : hit;
    mid = t;
    vec3 p = from + dir * t;
    float y = p.y + cameraPosition.y;
    // The light: the hour's colour for a side in the sun and for one in the shade, and between the two by how much cloud
    // lies towards the light.
    vec3 l = g_cloud_light.w > 0.5 ? g_sun_dir.xyz : g_moon_dir.xyz;
    float open = clamp(cloud_distance(p.xz + l.xz * 14.0, y + l.y * 14.0, place) / 14.0 * 0.5 + 0.5, 0.0, 1.0);
#if CLOUD_QUALITY >= 1
    float further = clamp(cloud_distance(p.xz + l.xz * 48.0, y + l.y * 48.0, place) / 48.0 * 0.5 + 0.7, 0.0, 1.0);
    open *= further;
#endif
    vec3 shade = texelFetch(cg_sky_tex, paint_origin + ivec2(paint_size.x, 1), 0).rgb;
    shade = mix(shade, overcast_light() * 0.9, max(rainStrength, 0.35 * g_water.z));
    float up = clamp((y - place.base) / 90.0, 0.0, 1.0);
    vec3 color = shade * mix(0.82, 1.08, up) + g_cloud_light.rgb * open;
    // Far off they fade into the sky behind them.
    float gone = 1.0 - exp(-max(t - 300.0, 0.0) / 2600.0);
    color = mix(color, sky_look(sky_air_seen(dir), dir), gone);
    cover *= 1.0 - smoothstep(4200.0, 6000.0, t);
    return vec4(color * cover, 1.0 - cover);
}

#endif
