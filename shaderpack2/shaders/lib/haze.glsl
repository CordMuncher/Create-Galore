// The Overworld's dry air: thickest at sea level, in the colour of the sky behind it, the blue first. So the distance
// goes in planes, as it does in a painted landscape: the shade of a hill turns blue while its sunlit side still keeps
// its colour, then the hill turns into a pale shape, then into the sky. program/air_volume.csh adds its light up along
// each look, with the beams and the mist in it (lib/air.glsl); what it takes from the colour behind it is worked out
// per pixel (haze_through, program/fog.fsh).

#if !defined LIB_HAZE
#define LIB_HAZE

#include "/lib/settings.glsl"
#include "/lib/common.glsl"

// The average of e^((y - base) / scale) along a straight line from height y0 to y1: how much of the way a layer that
// thickens (scale > 0) or thins (scale < 0) upwards takes up.
float layer_average(float y0, float y1, float base, float scale) {
    float a = (y0 - base) / scale;
    float b = (y1 - base) / scale;
    if (abs(b - a) < 1e-3) {
        return exp(a);
    }
    return (exp(b) - exp(a)) / (b - a);
}

#if defined SUNLIGHT

#include "/lib/sky.glsl"

// The haze's thickness along a look between heights y0 and y1, against its thickness at sea level: the same up to
// Y 63, thinning out above it (by e every 130 blocks). So a look down from high up goes through the thin air up there
// as well as the thick air at the bottom.
float haze_share(float y0, float y1) {
    float lo = min(y0, y1);
    float hi = max(y0, y1);
    if (hi <= 63.0) {
        return 1.0;
    }
    if (lo >= 63.0) {
        return layer_average(lo, hi, 63.0, -130.0);
    }
    float below = (63.0 - lo) / (hi - lo);
    return below + (1.0 - below) * layer_average(63.0, hi, 63.0, -130.0);
}

// How thick the dry air is at sea level (per block): far thicker in rain, which closes the distance in, and a little
// thicker under a dry closed sky of the mod's weather (g_water.z, lib/weather.glsl).
const float HAZE_DOWN = 0.6;
const vec3 haze_takes = vec3(0.7, 0.8, 0.95); // how fast the air takes a colour's light
const vec3 haze_gives = vec3(0.62, 0.95, 1.45); // and how fast its own comes in

float haze_thickness() {
    return 0.0018 * (1.0 + max(4.0 * rainStrength, 1.5 * g_water.z));
}

// How much air there is up to dist blocks off along dir, in blocks of it: none at your feet, all of it from 96 blocks on,
// so what is near stays crisp and the air starts behind it (the first of the three planes). Looking down from a height more
// than half of the first 400 blocks' is left out: the land below you keeps its darks and lies under the air, not in it.
float haze_run_level(float dist) {
    float x = min(dist / 96.0, 1.0);
    return 96.0 * x * x * x * (1.0 - 0.5 * x) + max(dist - 96.0, 0.0);
}

float haze_run(vec3 dir, float dist) {
    return haze_run_level(dist) - HAZE_DOWN * smoothstep(0.03, 0.2, -dir.y) * haze_run_level(min(dist, 400.0));
}

// What is left of a colour's light through the dry air up to dist blocks off along dir (scene space, from the camera).
vec3 haze_through(vec3 dir, float dist) {
    return exp(-haze_run(dir, dist) * haze_thickness() * haze_share(cameraPosition.y, cameraPosition.y + dir.y * dist)
            * haze_takes);
}

// The air right at the end of what is drawn, all of it: the colour of the sky right behind (its horizon in that direction,
// or the sky itself above it).
vec3 haze_end(vec3 dir) {
    vec3 behind = normalize(vec3(dir.x, max(dir.y, 0.0) + 0.05, dir.z));
    return sky_look(sky_air_seen(behind), behind);
}

// A colour seen dist blocks off along dir with the dry air over it, in the open and with no beams in it: what
// lib/air.glsl gives the whole frame, for a program that has no air to read (tools/view_tester). At the edge of what is
// drawn (far_end) it is all air. solid: 0 for the sky itself, which already is that colour.
vec3 haze_over(vec3 color, vec3 dir, float dist, float solid, float far_end) {
    float d = min(dist, far_end);
    float thick = haze_run(dir, d) * haze_thickness() * haze_share(cameraPosition.y, cameraPosition.y + dir.y * d) * solid;
    float border = smoothstep(far_end * 0.8, far_end, dist) * solid;
    if (thick + border <= 0.0) {
        return color;
    }
    vec3 air = haze_end(dir);
    vec3 seen = color * exp(-thick * haze_takes) + air * (1.0 - exp(-thick * haze_gives));
    return mix(seen, air, border);
}

#endif

#endif
