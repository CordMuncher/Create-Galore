// The lamps nearest you, at most sixteen, for what a lamp does that a pool of light on a wall doesn't: the path it lays on
// the water, and the halo in the air round it. program/near_lamps.csh keeps the list, on the levels with coloured light
// (COLORED_LIGHT; without it the Bridge's copy of the blocks is too small to look for lamps in, and the list isn't there).
//
// They stand in the frame's values after the ones of lib/globals.glsl, two texels each, with no gaps:
// - the lamp's place (scene space), and in w 1 (0 ends the list);
// - its light: its colour times how bright it is, times how much of it you can see. A lamp that comes into the list or
//   leaves it, or goes behind a wall, eases in and out over half a second, so nothing that reads this pops.
// Lamps within the same four blocks each way are one, in their middle, a little brighter than one of them.

#if !defined LIB_NEAR_LAMPS
#define LIB_NEAR_LAMPS

#include "/lib/settings.glsl"
#include "/lib/globals.glsl"

const int near_lamps = 16;

#if defined COLORED_LIGHT && !defined WRITE_GLOBALS && !defined WRITE_NEAR_LAMPS
// Where lamp i of the list is, and its light: false once past its end.
bool near_lamp_place(int i, out vec3 scene) {
    vec4 place = GLOBAL(GLOBALS_FRAME + 2 * i);
    scene = place.xyz;
    return place.w > 0.0;
}

vec3 near_lamp_light(int i) {
    return GLOBAL(GLOBALS_FRAME + 2 * i + 1).rgb;
}

bool near_lamp(int i, out vec3 scene, out vec3 light) {
    if (!near_lamp_place(i, scene)) {
        return false;
    }
    light = near_lamp_light(i);
    return true;
}
#endif

#endif
