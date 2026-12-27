// One wind for everything that moves in it (ART.md, the seventh rule): the gusts that run over the grass, up through the
// leaves and out onto the water are the same gusts, so you can follow one with your eyes.
//
// A gust is a wide front that travels the steady wind's way (lib/wind.glsl's wind_way) at gust_speed, sharp where it
// arrives and dying out slowly behind itself. It is worked out from the place and the clock alone, so any stage of any
// program gets the same answer, now and for last frame's motion vectors (ask again with seconds - frameTime).
//
// It never jumps: every pattern below repeats a whole number of times in gust_wrap blocks both ways and is carried a
// whole number of those repeats in an hour (frameTimeCounter's own repeat), so the seams of both fall on themselves.

#if !defined LIB_GUST
#define LIB_GUST

#include "/lib/common.glsl"

#if !defined RAIN_STRENGTH
#define RAIN_STRENGTH
uniform float rainStrength; // 0 dry .. 1 raining (Minecraft eases it in and out)
#endif
uniform float thunderStrength;

const float gust_wrap = 2048.0;                    // blocks after which the whole wind repeats
const vec2 gust_way = vec2(0.4472136, -0.8944272); // wind_way (1, -2), made one long
const vec2 gust_across = vec2(0.8944272, 0.4472136);
const float gust_speed = 8.905;                    // blocks a second along gust_way: 7 (1, -2) gust_wraps an hour

// A place (scene space) for the calls below: its world x and z with whole gust_wraps taken off, exact far from the
// world's middle.
#if defined LIB_VIEW
vec2 gust_place(vec3 scene_pos) {
    return vec2(cameraPositionInt.xz & 2047) + cameraPositionFract.xz + scene_pos.xz;
}
#endif

// How hard it blows for the weather: 1 on a fair day, up to 1.7 in a thunderstorm.
float wind_force() {
    return 1.0 + 0.4 * rainStrength + 0.3 * thunderStrength;
}

float gust_corner(ivec2 c, int seed) {
    uint h = uint(c.x) * 0x9E3779B1u ^ uint(c.y + 64 * seed) * 0x85EBCA77u;
    h = (h ^ (h >> 15u)) * 0x2C1B3C6Du;
    h ^= h >> 13u;
    return float(h & 0xffffu) / 65535.0;
}

// Soft hills and hollows, 0..1, one to a step or two of p; they repeat every period steps (powers of two).
float gust_noise(vec2 p, ivec2 period, int seed) {
    vec2 low = floor(p);
    vec2 f = p - low;
    f = f * f * f * (f * (f * 6.0 - 15.0) + 10.0);
    ivec2 a = ivec2(low) & (period - 1);
    ivec2 b = (a + 1) & (period - 1);
    return mix(mix(gust_corner(a, seed), gust_corner(ivec2(b.x, a.y), seed), f.x),
               mix(gust_corner(ivec2(a.x, b.y), seed), gust_corner(b, seed), f.x), f.y);
}

// A place as the wind sees it: x along its way and y across it, in blocks times the way's length (whole numbers of
// steps, so the wrap holds), carried by laps (1, -2) gust_wraps an hour.
vec2 gust_frame(vec2 at, float seconds, float laps) {
    float gone = fract(seconds / 3600.0 * laps) * gust_wrap;
    vec2 p = at - vec2(gone, -2.0 * gone);
    p -= floor(p / gust_wrap) * gust_wrap;
    return vec2(p.x - 2.0 * p.y, 2.0 * p.x + p.y);
}

// Which of the twelve fronts in a wrap this is.
int imod_front(float front) {
    return int(front - 12.0 * floor(front / 12.0));
}

// How hard a gust blows at a place on the ground: 0 a lull, 1 the middle of a strong front. at: world x and z, plain or
// from gust_place; seconds: the clock (frameTimeCounter).
//
// The fronts come one behind the other, about 76 blocks apart, so one every eight or nine seconds. Each is an arc across
// the wind with strong and weak stretches of its own (some stretches never come at all): the air rises within a second
// or so where it arrives, and sinks over the next five.
float gust_at(vec2 at, float seconds) {
    vec2 q = gust_frame(at, seconds, 7.0);
    // The arcs bend, and as what bends them travels slower than they do, they change on their way.
    float bend = 0.85 * gust_noise(gust_frame(at, seconds, 5.0) / 512.0, ivec2(4), 1)
               + 0.22 * gust_noise(q / 128.0, ivec2(16), 2);
    float s = q.x * (12.0 / gust_wrap) + bend;
    float front = floor(s);
    float behind = 1.0 - (s - front); // 0 where it arrives .. 1 where the next one does
    float along_arc = gust_noise(vec2(q.y / 256.0, 0.0), ivec2(8, 1), 3 + imod_front(front));
    float strong = smoothstep(0.1, 0.65, along_arc);
    float blown = strong * smoothstep(0.0, 0.16, behind) * sqr(1.0 - behind) * 1.45;
    // Weather leaves no lulls.
    float storm = clamp(0.7 * rainStrength + 0.3 * thunderStrength, 0.0, 1.0);
    return clamp(mix(blown, 0.35 + 0.65 * blown, storm), 0.0, 1.0);
}

#endif
