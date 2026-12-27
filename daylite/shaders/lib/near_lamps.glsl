// The lamps nearest you, at most sixteen, for what a lamp does that a pool of light on a wall doesn't: the path it lays on
// the water, and the halo in the air round it. program/near_lamps.csh keeps the list, on the levels with coloured light
// (COLORED_LIGHT; on the others nothing reads it, and it isn't there).
//
// They stand in the frame's values after the ones of lib/globals.glsl, two texels each, with no gaps:
// - the lamp's place (scene space), and in w 1 (0 ends the list);
// - its light: its colour times how bright it is, times how much of it you can see. A lamp that comes into the list or
//   leaves it, or goes behind a wall, eases in and out over half a second, so nothing that reads this pops.
// Lamps within the same four blocks each way are one, in their middle, a little brighter than one of them.
//
// A path on the water lies towards its lamp, so most of the water has none of most lamps. After the list comes a round of 64
// wedges about you, four to a texel, each with a bit for every lamp whose path can reach into it (lamps_this_way): open
// water asks for one word, and water before a dock for the lamps of that dock.

#if !defined LIB_NEAR_LAMPS
#define LIB_NEAR_LAMPS

#include "/lib/settings.glsl"
#include "/lib/globals.glsl"

const int near_lamps = 16;
#define LAMP_WEDGES (GLOBALS_FRAME + 2 * near_lamps) // to 16 texels on

// The wedge a level direction falls into, 0..63 (the corners of a square stand in for the angle), and back: where on that
// square a wedge's middle is.
int lamp_wedge(vec2 way) {
    float t = way.y / max(abs(way.x) + abs(way.y), 1e-6);
    t = way.x < 0.0 ? 2.0 - t : t < 0.0 ? 4.0 + t : t;
    return int(t * 16.0) & 63;
}

vec2 wedge_middle(int wedge) {
    float t = (float(wedge) + 0.5) / 16.0;
    return normalize(vec2(t < 2.0 ? 1.0 - t : t - 3.0, t < 1.0 ? t : t < 3.0 ? 2.0 - t : t - 4.0));
}

// How far aside of the way to its lamp a path can reach (the sine of the angle at your eye): waves lean by a third at most
// where it counts, and the higher you and the lamp are over the water, the wider that throws it. How high you are over it is
// not known here, so it is taken from the sea.
float lamp_path_reach(vec3 lamp) {
    float above = clamp(abs(cameraPosition.y - 62.0), 4.0, 46.0);
    return 0.35 * (1.0 + (2.0 * above + max(lamp.y, 0.0)) / max(length(lamp.xz), 1.0));
}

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

// The lamps (a bit each) whose paths can reach the water at a place (scene space).
uint lamps_this_way(vec3 scene) {
    int wedge = lamp_wedge(scene.xz);
    return uint(GLOBAL(LAMP_WEDGES + (wedge >> 2))[wedge & 3] + 0.5);
}
#endif

#endif
