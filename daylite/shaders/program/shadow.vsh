// The shadow pass, drawn from the sun (or the moon): the shadow map (see lib/shadow.glsl). Iris hands this pass the
// shadow camera's matrices as gl_ModelViewMatrix and gl_ProjectionMatrix.

#define PROGRAM_SHADOW
#include "/lib/settings.glsl"
#include "/lib/shadow.glsl"
#include "/lib/view.glsl"
#include "/lib/frame.glsl"
#include "/lib/buffers.glsl"
#include "/lib/blocks.glsl"
#include "/lib/surroundings.glsl"

uniform mat4 shadowModelViewInverse;

#if defined PROGRAM_SHADOW_TERRAIN
in vec4 mc_Entity;   // the block's number in block.properties
in vec4 at_midBlock; // xyz towards the block's middle (in 1/64 blocks)
in vec2 mc_midTexCoord;
uniform sampler2D gtexture;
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
flat out vec4 vs_sunlit; // what the light in the shade has to know of the surface (lib/surroundings_by_land.glsl): its colour (sRGB), and in
                         // alpha which way it looks

void main() {
    vec4 view = gl_ModelViewMatrix * gl_Vertex;
    vs_scene = (shadowModelViewInverse * view).xyz;
#if defined PLANTS_SWAY
    // The plant's shadow sways with the plant (lib/plants.glsl).
    int number = int(mc_Entity.x + 0.5);
    if (plant_moves(number)) {
        vec3 to_middle = at_midBlock.xyz / 64.0;
        // A ship's blocks don't stand on the world's grid.
        vec3 off_grid = abs(fract(vs_scene + to_middle + cameraPositionFract) - 0.5);
        vec3 foot = plant_foot(number, vs_scene, to_middle);
        vec3 moved = plant_offset(number, vs_scene, to_middle, mat3(shadowModelViewInverse) * (gl_NormalMatrix * gl_Normal),
                                  clamp(gl_MultiTexCoord1.y / 240.0, 0.0, 1.0), max3(off_grid) > 0.004,
                                  shadow_sway_reach, frameTimeCounter, wash_at(foot), crowd_at(foot));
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

    // The surface's middle colour (its texture's smallest copy), worked out here, so drawing the map reads no more
    // textures than its holes need.
#if defined TRACED_SHADE
    vs_sunlit = vec4(0.0); // nobody asks
#elif defined PROGRAM_SHADOW_TERRAIN && !defined PROGRAM_SHADOW_WATER
    bool round = vs_block == BLOCK_LEAVES || is_plant(vs_block);
    vec3 paint = textureLod(gtexture, mc_midTexCoord, 4.0).rgb * gl_Color.rgb;
    int turn = round ? SENDS_ROUND : face_code(normalize(mat3(shadowModelViewInverse) * (gl_NormalMatrix * gl_Normal)));
    vs_sunlit = vec4(paint, float(turn == 0 ? SENDS_ROUND : turn) / 255.0);
#else
    vs_sunlit = vec4(vec3(0.5), float(SENDS_ROUND) / 255.0); // mobs and the like: nobody can tell
#endif

#ifdef PROGRAM_SHADOW_SOLID
    // Iris draws these with both sides, but of a whole block the light only ever meets the sides that look at it: the
    // others are taken out before they cost anything.
    if ((gl_NormalMatrix * gl_Normal).z < -0.01) {
        gl_Position = vec4(0.0, 0.0, 2.0, 1.0);
    }
#endif
}
