// The air between you and what you see, laid over each thing as it is lit, so no pass of its own goes over the frame
// again: the dry haze of distance (lib/haze.glsl), the Nether's smoke and the End's mist (lib/realm_air.glsl), water and
// lava round you. Mist in the low ground (AIR_QUALITY 1) and the sun's beams (2) belong here as well.

#if !defined LIB_AIR
#define LIB_AIR

#include "/lib/settings.glsl"
#include "/lib/sky.glsl"
#include "/lib/haze.glsl"
#include "/lib/realm_air.glsl"
#include "/lib/water.glsl"

uniform int isEyeInWater;
uniform ivec2 eyeBrightnessSmooth;
uniform float far; // Minecraft's render distance in blocks
#ifdef DISTANT_HORIZONS
uniform int dhRenderDistance;
#endif

// Where the world drawn ends.
float far_end() {
#ifdef DISTANT_HORIZONS
    return max(far, float(dhRenderDistance));
#else
    return far;
#endif
}

// A colour seen dist blocks off along dir (from the camera, scene space). solid: 0 for the sky.
vec3 air_over(vec3 color, vec3 dir, float dist, float solid) {
    if (isEyeInWater == 1) {
        return water_inside(color, dir, min(dist, 96.0), water_light_around(float(eyeBrightnessSmooth.y) / 240.0));
    }
    if (isEyeInWater == 2) {
        return mix(color, vec3(1.6, 0.35, 0.05), 1.0 - exp(-dist * 1.2));
    }
#if defined SUNLIGHT
    return solid > 0.0 ? haze_over(color, dir, dist, solid, far_end()) : color;
#else
    return realm_air(color, dir, dist, solid, far_end());
#endif
}

#endif
