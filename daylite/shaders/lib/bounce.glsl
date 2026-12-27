// Bounce light, without tracing any: the light that sunlit ground, walls and leaves send back into the shade beside them.
//
// The shadow map is a picture of the world as the sun sees it, so it shows everything the sun shines on and nothing else.
// The shadow pass keeps the colour and the turn of those surfaces (shadowcolor1), and program/bounce.csh gathers from
// them, for each cell of a small grid round you, how much light comes from the sunlit things near it, in what colour and
// from which side. A pixel then only has to blend between the cells round it: two reads. So a lawn lights the wall over
// it and the eaves over that, a patch of sun on a floor warms its room, and a red roof its chimney.
//
// The grid is fixed to the world (cells of 2 blocks, 48 x 24 x 48 of them) and what is worked out for a cell doesn't
// depend on where you look, so the light holds still as you turn and walk. Nothing knows what stands between a sunlit
// place and a shaded one; that light comes from a side is what keeps it out of a house: a wall's inner face looks away
// from the lawn outside. Minecraft's sky light keeps out the rest (light_from_sunlit in lib/light.glsl).
//
// cg_bounce_img: 96 x 48 x 48. Along x the light (rgb, all of it, wherever it comes from; a: how much of what lies round
// the cell is in the sun, 0..1), then its direction (xyz, as long as the light is one-sided, times its brightness; a: 1
// where the cell was ever worked out). Along y this frame's copy and last frame's, taking turns.

#if !defined LIB_BOUNCE
#define LIB_BOUNCE

#include "/lib/settings.glsl"
#include "/lib/common.glsl"
#include "/lib/view.glsl"
#include "/lib/frame.glsl"

const ivec3 bounce_cells = ivec3(48, 24, 48);
const float bounce_cell = 2.0; // blocks

// How a surface the sun shines on is marked in shadowcolor1's alpha: 1 to 6 its face (face_code's order), 7 for leaves
// and plants, which send light out all round; 0 nothing there.
#define SENDS_ROUND 7

#if defined SHADOW_MAP && defined READ_BOUNCE

uniform sampler3D cg_bounce_tex;

// The light that sunlit things send onto a surface at a point (scene space) that looks along n (its relief's normal, its
// face's is face). a: how much of what lies round it is in the sun; known: how far the grid is to be trusted there, 0
// past its edge.
vec4 bounce_at(vec3 scene_pos, vec3 face, vec3 n, out float known) {
    // A block out of the surface, or half of what is read would come from cells inside the wall.
    vec3 at = (scene_pos + face + cameraPositionFract + vec3(cameraPositionInt & 1)) / bounce_cell + vec3(bounce_cells / 2);
    vec3 room = min(at, vec3(bounce_cells) - at);
    known = smoothstep(1.0, 5.0, min3(room));
    if (known <= 0.0) {
        return vec4(0.0);
    }
    at.y += float((frameCounter & 1) * bounce_cells.y);
    vec3 size = vec3(bounce_cells * ivec3(2, 2, 1));
    vec4 light = textureLod(cg_bounce_tex, at / size, 0.0);
    vec4 from = textureLod(cg_bounce_tex, (at + vec3(bounce_cells.x, 0.0, 0.0)) / size, 0.0);
    // From the light's amount and its mean direction to what a surface gets of it: Geomerics' fit for the first two bands
    // of spherical harmonics (Hazel, "Reconstructing Diffuse Lighting from Spherical Harmonic Data", 2017). Light all from
    // one side leaves a surface that looks away from it dark, light from all round lights every side.
    float all = max(luminance(light.rgb), 1e-6);
    float len = length(from.xyz);
    float one_sided = clamp(len / all, 0.0, 1.0);
    float q = 0.5 + 0.5 * dot(n, from.xyz) / max(len, 1e-6);
    float even = (1.0 - one_sided) / (1.0 + one_sided);
    float p = 1.0 + 2.0 * one_sided;
    float gets = 0.25 * (even + (1.0 - even) * (p + 1.0) * pow(clamp(q, 1e-3, 1.0), p));
    return vec4(light.rgb * gets, light.a);
}
#endif

#endif
