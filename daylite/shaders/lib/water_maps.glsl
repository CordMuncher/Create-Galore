// Four small maps for the water, worked out afresh each frame (program/water_maps.csh) at the end of cg_sky_img
// (lib/atmosphere.glsl). They hold what many of its pixels would otherwise each work out for themselves; all together they
// cost less than a hundredth of a full view of water.
//
// - The skyline (256 x 64): the land as water mirrors it. Round the camera and out from it, how high the skyline behind a
//   point of the water stands, seen from that point, and how far off it is. It comes from the ground's heights far round
//   the camera (lib/far_shadow.glsl), so it knows the lie of the land and nothing finer than 4 blocks. A look mirrored off
//   the water goes on away from you, so one map laid out round the camera answers for every one of them with a single
//   read, where Vector sends a ray through its copy of the world for each.
// - The light lines on the bed (caustics; 188 x 188): the waves' own (lib/waves.glsl), the finest three bands of them, on a
//   tile that repeats every 16 blocks of their grid. What is under water reads it once or twice.
// - The sky as water mirrors it (128 x 128), without its clouds: a disc with the zenith in the middle and the horizon
//   round it, finest towards the horizon.
// - The weather on the water (128 x 128), a disc round the camera: the gusts, the calm and the choppy stretches, and how
//   much room the swell has (a pond or a river stays calm where the sea rolls).
//
// The first two keep a texel more at each side, the same as the one over at the other side, so the hardware can blend
// across.

#if !defined LIB_WATER_MAPS
#define LIB_WATER_MAPS

#include "/lib/common.glsl"
#include "/lib/atmosphere.glsl"

const ivec2 skyline_origin = ivec2(0, 1580);
const ivec2 skyline_size = ivec2(256, 64);  // round (254 and one more at each side), out
const ivec2 lines_origin = ivec2(0, 1646);
const ivec2 lines_size = ivec2(190, 190);   // 188 and one more at each side
const ivec2 sky_disc_origin = ivec2(0, 1836);
const ivec2 wind_disc_origin = ivec2(128, 1836);
const int disc_size = 128;
const float disc_radius = 63.0;             // texels from the middle to the rim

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

struct Skyline {
    float rise;    // how high it stands: the slope of a look from the water to it
    float far_off; // how far from the water it is (blocks)
};

// The skyline behind a point of the water (scene space) the way a mirrored look goes on (r).
Skyline skyline_behind(vec3 scene, vec3 r) {
    float far_off = length(scene.xz);
    // Which way it lies from you: a wave that throws the look aside shows the land there.
    vec2 there = scene.xz + r.xz * (max(far_off, 60.0) / max(length(r.xz), 0.1));
    float round_it = atan(there.y, there.x) / TAU;
    vec2 at = vec2((round_it - floor(round_it)) * float(skyline_size.x - 2) + 1.0,
                   clamp(skyline_row(far_off), 0.0, float(skyline_size.y - 1)) + 0.5);
    vec4 t = textureLod(cg_sky_tex, (at + vec2(skyline_origin)) / vec2(sky_atlas_size), 0.0);
    Skyline s;
    s.far_off = max(t.y, 4.0);
    s.rise = t.x + (t.z - scene.y - cameraPosition.y) / s.far_off;
    return s;
}

vec4 disc_read(ivec2 origin, vec2 way, float out_there) {
    vec2 at = vec2(origin + disc_size / 2) + way * (min(out_there, 1.0) * disc_radius);
    return textureLod(cg_sky_tex, at / vec2(sky_atlas_size), 0.0);
}

// The sky a look off the water meets, without its clouds.
vec3 sky_on_water(vec3 r) {
    float len = max(length(r.xz), 1e-4);
    return disc_read(sky_disc_origin, r.xz / len, 1.0 - sqrt(clamp(r.y, 0.0, 1.0))).rgb;
}

// What the wind does at a point of the water: how hard it ruffles the small waves (x, lib/waves.glsl's water_gust), how
// choppy that stretch is (y, its water_chop) and how much room the swell has (z: 0 a pond, 1 open water up-wind of it).
vec3 wind_on_water(vec3 scene) {
    float far_off = length(scene.xz);
    return disc_read(wind_disc_origin, scene.xz / max(far_off, 1e-4), skyline_row(far_off) / 64.0).xyz;
}

#endif

#endif
