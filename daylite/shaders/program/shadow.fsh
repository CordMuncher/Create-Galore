// The shadow pass's fragments (see shadow.vsh): the shadow map's depth; for what light can't pass, its colour and turn, for
// the bounce light (shadowcolor1, lib/surroundings_by_land.glsl); for what it can, the colour it takes on (shadowcolor0). Each writes one
// of the two only.

#define PROGRAM_SHADOW
#include "/lib/settings.glsl"
#include "/lib/blocks.glsl"

uniform sampler2D gtexture;

in vec2 vs_uv;
in vec4 vs_color;
in vec3 vs_scene;
flat in int vs_block;
flat in vec4 vs_sunlit;

#ifdef PROGRAM_SHADOW_WATER
/* RENDERTARGETS: 0 */
#else
/* RENDERTARGETS: 1 */
#endif
layout(location = 0) out vec4 out_color;

void main() {
#ifdef PROGRAM_SHADOW_SOLID
    out_color = vs_sunlit; // nothing to cut out: no look at the texture
#else
    vec4 texel = texture(gtexture, vs_uv);
    float alpha = texel.a;
#ifdef PROGRAM_SHADOW_TERRAIN
    // Leaves far off cast from a blurrier copy of their texture, so their shadows don't flicker as you move.
    if (vs_block == BLOCK_LEAVES && dot(vs_scene, vs_scene) > 24.0 * 24.0) {
        alpha = textureLod(gtexture, vs_uv, 2.0).a * 1.4;
    }
#endif
    if (alpha < 0.1) {
        discard;
    }
#ifdef PROGRAM_SHADOW_WATER
    // Water: its biome's water colour, with 0.25 in alpha. Glass and the like: light takes on their colour, as strongly as
    // they are opaque.
    out_color = vs_block == BLOCK_WATER ? vec4(vs_color.rgb, 0.25)
            : vec4(mix(vec3(1.0), texel.rgb * vs_color.rgb, clamp(alpha * 1.2, 0.0, 1.0)), 1.0);
#else
    out_color = vs_sunlit;
#endif
#endif
}
