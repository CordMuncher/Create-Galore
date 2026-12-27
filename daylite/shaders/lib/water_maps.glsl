// Small maps for the water, worked out afresh each frame (program/water_maps.csh) at the end of cg_sky_img
// (lib/atmosphere.glsl). They hold what many of its pixels would otherwise each work out for themselves; all together they
// cost less than a fiftieth of a full view of water. Most are discs round the camera or round the zenith, not strips from
// north to north: a place on a disc needs no angle, only a direction, and has no seam.
//
// - The mirrored sky (256 x 256, and a soft copy 64 x 64): the sky and its clouds as they look from sea level under the
//   camera, the zenith in the middle and the horizon round it, finest towards the horizon.
// - The skyline (128 x 128): the land as water mirrors it. For the water round the camera, how high the skyline behind it
//   stands, seen from there, and how far off it is. It comes from the ground's heights far round the camera
//   (lib/far_shadow.glsl), so it knows the lie of the land and nothing finer than 4 blocks. A look mirrored off the water
//   goes on away from you, so one map laid out round the camera answers for every one of them with a single read, where
//   Vector sends a ray through its copy of the world for each. (It is worked out as a strip, 256 round x 64 out.)
// - The weather on the water (twice 128 x 128): the gusts, the calm and the choppy stretches, how much room the swell has (a
//   pond or a river stays calm where the sea rolls), and what the clouds and the far land let through of the sun.
// - The light lines on the bed (caustics; 188 x 188): the waves' own (lib/waves.glsl), two bands of their ripples, on a
//   tile that repeats every 16 blocks of their grid. What is under water reads it once.
//
// The strip and the tile keep a texel more at each side, the same as the one over at the other side, so the hardware can
// blend across.

#if !defined LIB_WATER_MAPS
#define LIB_WATER_MAPS

#include "/lib/common.glsl"
#include "/lib/atmosphere.glsl"

const ivec2 skyline_origin = ivec2(0, 1580);
const ivec2 skyline_size = ivec2(256, 64);  // round (254 and one more at each side), out
const ivec2 lines_origin = ivec2(0, 1646);
const ivec2 lines_size = ivec2(190, 190);   // 188 and one more at each side
// The discs: where each is, and how many texels it is across. The outermost texel each way is spare.
const ivec2 sky_disc_origin = ivec2(0, 1836);
const int sky_disc_size = 256;
const ivec2 wind_disc_origin = ivec2(0, 2092);
const ivec2 land_disc_origin = ivec2(128, 2092);
const ivec2 sun_disc_origin = ivec2(0, 2220);
const ivec2 soft_disc_origin = ivec2(128, 2220);
const int soft_disc_size = 64;
const ivec2 shafts_origin = ivec2(0, 2348); // the sun's shafts under water (lib/under_water.glsl)
const int disc_size = 128;

// How far off the skyline's rows lie: 4 blocks apart at your feet, 45 at the end of it, about 1100 blocks off.
const float skyline_step = 100.0;
const float skyline_grow = 1.04;

float skyline_far(float row) {
    return skyline_step * (pow(skyline_grow, row) - 1.0);
}

float skyline_row(float far_off) {
    return log2(1.0 + far_off / skyline_step) / log2(skyline_grow);
}

#if !defined WRITE_WATER_MAPS

vec4 disc_read(ivec2 origin, int size, vec2 place) {
    return textureLod(cg_sky_tex, (vec2(origin + size / 2) + place * float(size / 2 - 1)) / vec2(sky_atlas_size), 0.0);
}

// The sky and its clouds a look off the water meets, going up along r. soft: 0 a smooth mirror .. 1 rough or far water.
vec3 sky_on_water(vec3 r, float soft) {
    vec2 place = r.xz * ((1.0 - sqrt(clamp(r.y, 0.0, 1.0))) / max(length(r.xz), 1e-4));
    // (Half way soft, both are asked; most water is one or the other.)
    vec3 c = vec3(0.0);
    if (soft < 0.95) {
        c = disc_read(sky_disc_origin, sky_disc_size, place).rgb;
    }
    if (soft > 0.05) {
        vec3 smooth_one = disc_read(soft_disc_origin, soft_disc_size, place).rgb;
        c = soft < 0.95 ? mix(c, smooth_one, soft) : smooth_one;
    }
    return c;
}

// Where a point of the water is on the discs round the camera: which way, and how far out (0..1).
struct WaterPlace {
    vec2 way;
    float far_off;   // blocks
    float out_there; // 0 .. 1 at the disc's edge
};

WaterPlace water_place(vec3 scene) {
    WaterPlace p;
    p.far_off = length(scene.xz);
    p.way = scene.xz / max(p.far_off, 1e-4);
    p.out_there = min(skyline_row(p.far_off) / 64.0, 1.0);
    return p;
}

struct WaterWeather {
    float gust;   // how hard the wind ruffles the small waves (lib/waves.glsl's water_gust)
    float chop;   // how choppy the stretch is (its water_chop)
    float room;   // how much room the swell has: 0 a pond, 1 open water
    float clouds; // what the clouds let through of the sun's (or the moon's) light
    float land;   // and the far land (within the shadow map, only what that doesn't hold)
};

WaterWeather weather_on_water(WaterPlace p) {
    vec2 at = p.way * p.out_there;
    vec4 a = disc_read(wind_disc_origin, disc_size, at);
    WaterWeather w;
    w.gust = a.x;
    w.chop = a.y;
    w.room = a.z;
    w.clouds = a.w;
    w.land = disc_read(sun_disc_origin, disc_size, at).x;
    return w;
}

struct Skyline {
    float rise;    // how high it stands: the slope of a look from the water to it
    float far_off; // how far from the water it is (blocks)
};

// The skyline behind a point of the water (scene space) the way a mirrored look goes on (r).
Skyline skyline_behind(WaterPlace p, vec3 scene, vec3 r) {
    // Which way it lies from you: a wave that throws the look aside shows the land there.
    vec2 there = scene.xz + r.xz * (max(p.far_off, 60.0) / max(length(r.xz), 0.1));
    vec4 t = disc_read(land_disc_origin, disc_size, normalize(there + vec2(1e-4, 0.0)) * p.out_there);
    Skyline s;
    s.far_off = max(t.y, 4.0);
    s.rise = t.x + (t.z - scene.y - cameraPosition.y) / s.far_off;
    return s;
}

#endif

// The light lines on something under water: how much brighter or darker the sun's light through the waves is there (1 on
// average). below: blocks of water over it. In shallow water the ripples draw a fine net; deeper down it opens out and
// goes soft, and past some 14 blocks the light scattered on its way fills it in. Far off its lines are finer than a pixel.
float light_lines(vec3 scene, float below) {
    float shown = smoothstep(0.1, 1.0, below) * exp(-below / 9.0) * (1.0 - smoothstep(20.0, 52.0, length(scene)));
    if (shown < 0.02) {
        return 1.0;
    }
    vec2 local = vec2(cameraPositionInt.xz & 1023) + cameraPositionFract.xz + scene.xz;
    // The waves' own grid (lib/waves.glsl), which the tile repeats 16 steps of. Drawn twice as large, and four times deeper
    // down: a net to look at has cells of a block and more, and the waves' own are half that.
    vec2 q = vec2(local.x - 2.0 * local.y, 2.0 * local.x + local.y) / 16.0;
    q *= below > 5.0 ? 0.25 : 0.5;
    float focus = textureLod(cg_sky_tex, (vec2(lines_origin) + 1.0 + fract(q) * float(lines_size.x - 2)) / vec2(sky_atlas_size), 0.0).r;
    // (Where one net gives way to the other neither shows much.)
    shown *= smoothstep(0.0, 1.2, abs(below - 5.0));
    return max(1.0 + (focus - 1.0) * 1.3 * shown, 0.35);
}

#endif
