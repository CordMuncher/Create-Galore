// What lies round a place, for the light in its shade: how much of the sky it sees and from which side, and what the ground,
// the walls and the leaves near it send its way. Vector traces both; here a small grid round you knows them
// (program/surroundings.csh), and a pixel only blends between the cells round it: one read on Low, three from Medium up.
//
// The grid is fixed to the world (48 x 24 x 48 cells of 2 blocks) and what is worked out for a cell doesn't depend on
// where you look, so the light holds still as you turn and walk. A cell is wider than a wall, so a little of the light
// outside reaches a wall's inner side; Minecraft's sky light, which knows every block, keeps that out (lib/light.glsl).
//
// cg_around_img: along x its parts, each 48 cells wide:
//   0 the sky: xyz the way it is seen in, w how much of it is (the open: 0, 0.5, 0 and 1; 0: not worked
//     out yet; below 0: no heights to tell);
//   1 what the things round here send, rgb, all of it, wherever it comes from; a (TRACED_SHADE) how much of the sun gets here;
//   2 where that comes from: xyz, as long as the light is bright and one-sided.
// Along y this frame's copy and last frame's, taking turns. Without a shadow map only the first part is there.

#if !defined LIB_SURROUNDINGS
#define LIB_SURROUNDINGS

#include "/lib/settings.glsl"
#include "/lib/common.glsl"
#include "/lib/view.glsl"
#include "/lib/frame.glsl"

const ivec3 around_cells = ivec3(48, 24, 48);
const float around_cell = 2.0; // blocks
#if defined SHADOW_MAP || defined TRACED_SHADE
const int around_parts = 3;
#else
const int around_parts = 1;
#endif

// How a surface the sun shines on is marked in shadowcolor1's alpha: 1 to 6 its face (face_code's order), 7 for leaves
// and plants, which send light out all round; 0 nothing there.
#define SENDS_ROUND 7

struct Around {
    float known; // how far the grid is to be trusted here, 0 past its edge
    float sky;   // how much of the sky's light this surface gets, of what it would in the open (0..1), -1: not known
    vec3 sent;   // what the things round it send onto it
    float sun;   // with TRACED_SHADE, how much of the sun gets here, as well as cells of 2 blocks can say
};

#if defined READ_SURROUNDINGS

uniform sampler3D cg_around_tex;

// Where a point (scene space) lies in the grid, in cells.
vec3 around_place(vec3 scene_pos) {
    return (scene_pos + cameraPositionFract + vec3(cameraPositionInt & 1)) / around_cell + vec3(around_cells / 2);
}

// One of the grid's parts at a place in it (cells), blended between the cells round it, in this frame's copy or last frame's.
vec4 around_part(vec3 place, int part, int copy) {
    place.y = clamp(place.y, 0.5, float(around_cells.y) - 0.5) + float(copy * around_cells.y);
    place.x = clamp(place.x, 0.5, float(around_cells.x) - 0.5) + float(part * around_cells.x);
    return textureLod(cg_around_tex, place / vec3(around_cells * ivec3(around_parts, 2, 1)), 0.0);
}

// How much of the open sky's light a surface looking along n gets under the sky that part 0 describes.
float sky_on(vec4 seen, vec3 n) {
    // The first two bands of spherical harmonics give the light on a surface exactly enough for something as broad as the
    // sky; against the same in the open, as sky_light_on has the rest. (What looks down gets the ground's light, by how
    // open the place is.)
    vec3 up = vec3(n.x, max(n.y, 0.0), n.z);
    return clamp((0.25 * seen.w + 0.5 * dot(up, seen.xyz)) / (0.25 + 0.25 * up.y), 0.0, 1.0);
}

// At a point (scene space) of a surface with this face, whose relief looks along n.
Around around_at(vec3 scene_pos, vec3 face, vec3 n) {
    Around a = Around(0.0, 1.0, vec3(0.0), 1.0);
#if defined WORLD_NETHER && !defined TRACED_SHADE
    return a; // no sky over it, no heights and no sun: nothing to know
#endif
    // A block out of the surface, or half of what is read would come from cells inside the wall.
    vec3 at = around_place(scene_pos + face);
    a.known = smoothstep(1.0, 6.0, min3(min(at, vec3(around_cells) - at)));
    if (a.known <= 0.0) {
        return a;
    }
    int copy = frameCounter & 1;
    vec4 seen = around_part(at, 0, copy);
    if (seen.w == 0.0) {
        a.known = 0.0;
        return a;
    }
    a.sky = seen.w < 0.0 ? -1.0 : sky_on(seen, n);
#if defined SHADOW_MAP || defined TRACED_SHADE
    vec4 light = around_part(at, 1, copy);
    vec3 from = around_part(at, 2, copy).xyz;
    // The same bands, but light that comes all from one side must leave a surface that looks away from it dark: Hazel,
    // "Reconstructing Diffuse Lighting from Spherical Harmonic Data", 2017.
    float len = length(from);
    float one_sided = clamp(len / max(luminance(light.rgb), 1e-6), 0.0, 1.0);
    float q = 0.5 + 0.5 * dot(n, from) / max(len, 1e-6);
    float even = (1.0 - one_sided) / (1.0 + one_sided);
    float p = 1.0 + 2.0 * one_sided;
    a.sent = light.rgb * (0.25 * (even + (1.0 - even) * (p + 1.0) * pow(clamp(q, 1e-3, 1.0), p)));
    a.sun = light.a;
#endif
    return a;
}
#endif

#endif
