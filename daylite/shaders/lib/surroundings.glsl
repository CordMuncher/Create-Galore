// What lies round a place, for the light in its shade: how much of the sky it sees and from which side, what the ground,
// the walls and the leaves near it send its way, and whether the sun gets there. Vector traces all three finely; here a
// small grid round you knows them (program/surroundings.csh, from the Bridge's copy of the blocks), and a pixel only blends
// between the cells round it: three reads. On Low, which has no shadow map, it gives the soft shade of trees and houses too.
//
// The grid is fixed to the world (48 x 24 x 48 cells of 2 blocks) and what is worked out for a cell doesn't depend on
// where you look, so the light holds still as you turn and walk. A cell is wider than a wall, so at the foot of one a
// little of the light outside would come in: cells that are partly wall count for less than open ones beside them, and
// Minecraft's sky light, which knows every block, keeps out what is left (lib/light.glsl). Past the grid's edge, and with
// SHADE_QUALITY 0, Minecraft's sky light is all there is.
//
// cg_around_img: along x its parts, each 48 cells wide:
//   0 the sky: xyz the way it is seen in, w how much of it is (the open: 0, 0.5, 0 and 1);
//   1 what the things round here send, rgb, all of it, wherever it comes from; a how much of the sun (or the moon) gets here;
//   2 where that comes from: xyz, as long as the light is bright and one-sided; a how much the cell counts, which everything
//     above is multiplied by: 0 nothing worked out yet, below around_new a new cell whose light is still going round, up to
//     1 all of it open.
// Along y this frame's copy and last frame's, taking turns.

#if !defined LIB_SURROUNDINGS
#define LIB_SURROUNDINGS

#include "/lib/settings.glsl"
#include "/lib/common.glsl"
#include "/lib/view.glsl"
#include "/lib/frame.glsl"

const ivec3 around_cells = ivec3(48, 24, 48);
const float around_cell = 2.0; // blocks
const int around_parts = 3;
const float around_new = 1.0 / 64.0;

struct Around {
    float known; // how far the grid is to be trusted here, 0 past its edge
    float sky;   // how much of the sky's light this surface gets, of what it would in the open (0..1)
    vec3 sent;   // what the things round it send onto it
    float sun;   // how much of the sun gets here, as well as cells of 2 blocks can say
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
#if SHADE_QUALITY >= 1
    // A block out of the surface, or half of what is read would come from cells inside the wall.
    vec3 at = around_place(scene_pos + face);
    a.known = smoothstep(1.0, 6.0, min3(min(at, vec3(around_cells) - at)));
    if (a.known <= 0.0) {
        return a;
    }
    int copy = frameCounter & 1;
    vec4 from = around_part(at, 2, copy);
    if (from.a <= 0.0) {
        a.known = 0.0; // the Bridge doesn't keep its copy of the blocks
        return a;
    }
    a.known *= min(from.a / around_new, 1.0); // (comes in softly when you enter a world)
    a.sky = sky_on(around_part(at, 0, copy) / from.a, n);
    vec4 light = around_part(at, 1, copy) / from.a;
    from.xyz /= from.a;
    // The same bands, but light that comes all from one side must leave a surface that looks away from it dark: Hazel,
    // "Reconstructing Diffuse Lighting from Spherical Harmonic Data", 2017.
    float len = length(from.xyz);
    float one_sided = clamp(len / max(luminance(light.rgb), 1e-6), 0.0, 1.0);
    float q = 0.5 + 0.5 * dot(n, from.xyz) / max(len, 1e-6);
    float even = (1.0 - one_sided) / (1.0 + one_sided);
    float p = 1.0 + 2.0 * one_sided;
    a.sent = light.rgb * (0.25 * (even + (1.0 - even) * (p + 1.0) * pow(clamp(q, 1e-3, 1.0), p)));
    a.sun = light.a;
#endif
    return a;
}
#endif

#endif
