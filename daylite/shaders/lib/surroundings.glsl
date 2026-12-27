// What lies round a place, for the light in its shade: how much of the sky it sees and from which side, and what the
// sunlit ground, walls and leaves near it send its way. Vector traces both; here a small grid round you knows them
// (program/surroundings.csh), and a pixel only blends between the cells round it: a read or three.
//
// - The sky, on every level: from the Bridge's far heights (lib/far_shadow.glsl), so a place knows the hill beside it, the
//   crown over it and the roof over that, also where Minecraft's sky light, which only falls straight down and creeps
//   round corners, calls it open (a yard, a room under glass, a glade).
// - Sunlit things, with a shadow map: the map is a picture of the world as the sun sees it, so it shows everything the sun
//   shines on and nothing else. The shadow pass keeps the colour and the turn of those surfaces (shadowcolor1), and the grid
//   gathers from them. So a lawn lights the wall over it and the eaves over that, and a patch of sun on a floor warms
//   its room.
//
// The grid is fixed to the world (48 x 24 x 48 cells of 2 blocks) and what is worked out for a cell doesn't depend on
// where you look, so the light holds still as you turn and walk. Nothing knows what stands between a sunlit place and a
// shaded one: that light comes from a side is what keeps it out of a house (a wall's inner face looks away from the lawn
// outside), and Minecraft's sky light keeps out the rest (lib/light.glsl).
//
// cg_around_img: along x its parts, each 48 cells wide:
//   0 the sky: xyz the way it is seen in, w how much of it is (both for lit_by below; the open: 0, 0.5, 0 and 1);
//   1 what sunlit things send, rgb, all of it, wherever it comes from; a how much of what lies round is in the sun;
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
#if defined SHADOW_MAP
const int around_parts = 3;
#else
const int around_parts = 1;
#endif

// How a surface the sun shines on is marked in shadowcolor1's alpha: 1 to 6 its face (face_code's order), 7 for leaves
// and plants, which send light out all round; 0 nothing there.
#define SENDS_ROUND 7

struct Around {
    float known;  // how far the grid is to be trusted here, 0 past its edge
    float sky;    // how much of the sky's light this surface gets, of what it would in the open (0..1)
    vec3 sunlit;  // what sunlit things send onto it
    float in_sun; // how much of what lies round it is in the sun (0..1)
};

#if defined READ_SURROUNDINGS

uniform sampler3D cg_around_tex;

// At a point (scene space) of a surface with this face, whose relief looks along n.
Around around_at(vec3 scene_pos, vec3 face, vec3 n) {
    Around a = Around(0.0, 1.0, vec3(0.0), 1.0);
    // A block out of the surface, or half of what is read would come from cells inside the wall.
    vec3 at = (scene_pos + face + cameraPositionFract + vec3(cameraPositionInt & 1)) / around_cell + vec3(around_cells / 2);
    vec3 room = min(at, vec3(around_cells) - at);
    a.known = smoothstep(1.0, 6.0, min3(room));
    if (a.known <= 0.0) {
        return a;
    }
    at.y += float((frameCounter & 1) * around_cells.y);
    vec3 size = vec3(around_cells * ivec3(around_parts, 2, 1));
    // The first two bands of spherical harmonics give the light on a surface exactly enough for something as broad as the
    // sky; against the same in the open, as sky_light_on has the rest. (What looks down gets the ground's light, by how
    // open the place is.)
    vec4 seen = textureLod(cg_around_tex, at / size, 0.0);
    vec3 up = vec3(n.x, max(n.y, 0.0), n.z);
    a.sky = clamp((0.25 * seen.w + 0.5 * dot(up, seen.xyz)) / (0.25 + 0.25 * up.y), 0.0, 1.0);
#if defined SHADOW_MAP
    vec4 light = textureLod(cg_around_tex, (at + vec3(around_cells.x, 0.0, 0.0)) / size, 0.0);
    vec3 from = textureLod(cg_around_tex, (at + vec3(2 * around_cells.x, 0.0, 0.0)) / size, 0.0).xyz;
    // The same bands, but light that comes all from one side must leave a surface that looks away from it dark: Hazel,
    // "Reconstructing Diffuse Lighting from Spherical Harmonic Data", 2017.
    float all = max(luminance(light.rgb), 1e-6);
    float len = length(from);
    float one_sided = clamp(len / all, 0.0, 1.0);
    float q = 0.5 + 0.5 * dot(n, from) / max(len, 1e-6);
    float even = (1.0 - one_sided) / (1.0 + one_sided);
    float p = 1.0 + 2.0 * one_sided;
    a.sunlit = light.rgb * (0.25 * (even + (1.0 - even) * (p + 1.0) * pow(clamp(q, 1e-3, 1.0), p)));
    a.in_sun = light.a;
#endif
    return a;
}
#endif

#endif
