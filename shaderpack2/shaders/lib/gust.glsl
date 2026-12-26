// One wind for everything that moves in it (ART.md, the seventh rule): the gusts that run over the grass, up through the
// leaves and out onto the water are the same gusts, so you can follow one with your eyes.
//
// A gust is a wide front that travels the steady wind's way (lib/wind.glsl's wind_way) and dies out behind itself. It
// is worked out from the place and the clock alone, so any stage of any program gets the same answer, now and for last
// frame's motion vectors (ask again with seconds - frameTime).

#if !defined LIB_GUST
#define LIB_GUST

#include "/lib/common.glsl"

const vec2 gust_way = vec2(0.4472136, -0.8944272); // wind_way (1, -2), made one long

// How hard a gust blows at a place on the ground: 0 a lull, 1 the middle of a strong front. at: world x and z; seconds: the
// clock. A first version: it doesn't repeat evenly yet, so far from the world's middle it needs a wrap without a seam.
float gust_at(vec2 at, float seconds) {
    float along = dot(at, gust_way);
    float across = dot(at, vec2(-gust_way.y, gust_way.x));
    // The fronts bend: a ruler-straight one would read as a wave machine.
    float bend = 9.0 * sin(across * 0.031) + 5.0 * sin(across * 0.083 + 1.7) + 3.0 * sin(along * 0.05 + across * 0.02);
    float s = along + bend - seconds * 9.0;
    float a = 0.5 + 0.5 * sin(s * 0.052);
    float b = 0.5 + 0.5 * sin(s * 0.131 + 0.9 + 1.3 * sin(across * 0.017));
    float patchy = 0.5 + 0.5 * sin(across * 0.039 + seconds * 0.07 + 2.0 * sin(along * 0.011 - seconds * 0.05));
    return a * a * (0.35 + 0.65 * b) * (0.4 + 0.6 * patchy);
}

#endif
