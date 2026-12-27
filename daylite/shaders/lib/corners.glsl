// The shade in corners and gaps: worked out at half the size by program/ao.csh, brought up to a full pixel here.
//
// Four neighbouring texels of cg_ao_img look in four different directions, and every pixel takes the plain average of the
// four round it, so whichever four they are, all the looks are in it: no pattern of looks to be seen and none to blur
// away, and nothing changes from frame to frame.

#if !defined LIB_CORNERS
#define LIB_CORNERS

#include "/lib/settings.glsl"
#include "/lib/common.glsl"
#include "/lib/frame.glsl"

#if AO_QUALITY >= 1

// How much of the light round it reaches a pixel dist blocks off (along the view's depth): 1 in the open.
uniform sampler2D cg_ao_tex; // x the open share, y how far off (view depth, blocks)

float corners_at(ivec2 texel, float dist) {
    vec2 size = vec2(textureSize(cg_ao_tex, 0));
    // The corner between the four half-size texels nearest to the pixel's middle.
    vec2 at = floor((vec2(texel) + 0.5) * 0.5 + 0.5);
    at = clamp(at, vec2(1.0), floor((render_size() + 1.0) * 0.5) - 1.0);
    vec4 open = textureGather(cg_ao_tex, at / size, 0);
    vec4 far = textureGather(cg_ao_tex, at / size, 1);
    // Those on another thing, nearer or further, don't count.
    vec4 w = clamp(1.5 - abs(far - dist) * (12.0 / (1.0 + dist * 0.25)), 0.02, 1.0);
    return dot(open, w) / dot(w, vec4(1.0));
}
#endif

#endif
