// The shadow pass, drawn from the sun (or the moon): the shadow map (see lib/shadow.glsl). Iris hands this pass the
// shadow camera's matrices as gl_ModelViewMatrix and gl_ProjectionMatrix.

#define PROGRAM_SHADOW
#include "/lib/settings.glsl"
#include "/lib/shadow.glsl"
#include "/lib/view.glsl"
#include "/lib/frame.glsl"
#include "/lib/blocks.glsl"

uniform mat4 shadowModelViewInverse;

#if defined PROGRAM_SHADOW_TERRAIN
in vec4 mc_Entity;   // the block's number in block.properties
in vec4 at_midBlock; // xyz towards the block's middle (in 1/64 blocks)
#if !defined PROGRAM_SHADOW_WATER
#define PLANTS_SWAY
#include "/lib/plants.glsl"
uniform mat4 shadowModelView;

// How far off plants' shadows still sway (blocks): past that the map's texels are as wide as the sway, and a shadow
// would hop from one to the next instead of moving.
const float shadow_sway_reach = 44.0;
const float plant_shadow_reach = 44.0;
#endif
#endif

out vec2 vs_uv;
out vec4 vs_color;    // the vertex colour: the biome's tint (Sodium puts the corner shading in alpha)
out vec3 vs_scene;    // scene space
flat out int vs_block;

void main() {
    vec4 view = gl_ModelViewMatrix * gl_Vertex;
    vs_scene = (shadowModelViewInverse * view).xyz;
#if defined PLANTS_SWAY
    // The plant's shadow sways with the plant (lib/plants.glsl).
    int number = int(mc_Entity.x + 0.5);
    if (plant_moves(number)) {
        vec3 to_middle = at_midBlock.xyz / 64.0;
        vec3 foot = plant_foot(number, vs_scene, to_middle);
        bool pushed = wash_mask(foot) != 0u; // by your machines or somebody's feet: most of the world isn't
        vec3 moved = vec3(0.0);
        // Past where they still sway only what is pushed moves.
        if (pushed || dot(vs_scene, vs_scene) < shadow_sway_reach * shadow_sway_reach) {
            // A ship's blocks don't stand on the world's grid.
            vec3 off_grid = abs(fract(vs_scene + to_middle + cameraPositionFract) - 0.5);
            bool aboard = max3(off_grid) > 0.004;
            float sky = clamp(gl_MultiTexCoord1.y / 240.0, 0.0, 1.0);
            if (number == BLOCK_LEAVES) {
                sky = leaf_sky(vs_scene, sky, aboard);
            }
            moved = plant_offset(number, vs_scene, to_middle, mat3(shadowModelViewInverse) * (gl_NormalMatrix * gl_Normal),
                                 sky, aboard,
                                 shadow_sway_reach, frameTimeCounter,
                                 gust_at(plant_gust_place(number, vs_scene, to_middle), frameTimeCounter),
                                 pushed ? wash_at(foot) : vec3(0.0), pushed ? crowd_at(foot) : vec3(0.0));
        }
        if (is_plant(number)) {
            // Further out grass and flowers shrink into their foot: their shadows are too small to see there, and cost.
            moved = mix(moved, foot - vs_scene, smoothstep(plant_shadow_reach - 14.0, plant_shadow_reach, length(vs_scene)));
        }
        vs_scene += moved;
        view.xyz += mat3(shadowModelView) * moved;
    }
#endif
    vec4 clip = gl_ProjectionMatrix * view;
    clip.xyz = shadow_warp_clip(clip.xyz);
    gl_Position = clip;

    vs_uv = (gl_TextureMatrix[0] * gl_MultiTexCoord0).xy;
    vs_color = gl_Color;
#ifdef PROGRAM_SHADOW_TERRAIN
    vs_block = int(mc_Entity.x + 0.5);
#else
    vs_block = 0;
#endif

#ifdef PROGRAM_SHADOW_SOLID
    // Iris draws these with both sides, but of a whole block the light only ever meets the sides that look at it: the
    // others are taken out before they cost anything.
    if ((gl_NormalMatrix * gl_Normal).z < -0.01) {
        gl_Position = vec4(0.0, 0.0, 2.0, 1.0);
    }
#endif
}
