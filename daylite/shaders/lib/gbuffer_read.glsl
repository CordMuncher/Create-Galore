// Reading the G-buffer back (see lib/buffers.glsl) in the passes after it: a pixel's surface and where it is.

#if !defined LIB_GBUFFER_READ
#define LIB_GBUFFER_READ

#include "/lib/buffers.glsl"
#include "/lib/frame.glsl"
#include "/lib/view.glsl"

uniform sampler2D colortex4;
uniform sampler2D colortex2;
uniform sampler2D depthtex0;
#ifdef DISTANT_HORIZONS
uniform sampler2D dhDepthTex0;
uniform mat4 dhProjectionInverse;
#endif

// Iris squeezes the hand's depth into the middle of the range (MC_HAND_DEPTH of it).
const float hand_depth_limit = 0.5 + 0.5 * MC_HAND_DEPTH;

bool is_hand_depth(float depth) {
    return depth < hand_depth_limit;
}

// A pixel's middle without this frame's jitter, in normalised device coordinates.
vec2 pixel_ndc(ivec2 texel) {
    return (vec2(texel) + 0.5 - vec2(cg_dlss_jitter_x, cg_dlss_jitter_y)) / render_size() * 2.0 - 1.0;
}

// A pixel's place in view space, from its depth (the hand's unsqueezed).
vec3 pixel_to_view(ivec2 texel, float depth) {
    if (is_hand_depth(depth)) {
        depth = (depth - 0.5) / MC_HAND_DEPTH + 0.5;
    }
    vec4 v = gbufferProjectionInverse * vec4(pixel_ndc(texel), depth * 2.0 - 1.0, 1.0);
    return v.xyz / v.w;
}

vec3 view_to_scene_pos(vec3 view) {
    return mat3(gbufferModelViewInverse) * view + gbufferModelViewInverse[3].xyz;
}

// What a pixel shows: 0 the sky, 1 Minecraft's own world, 2 Distant Horizons' land. view: where it is (view space; for
// the sky, far off along the look).
int pixel_shows(ivec2 texel, out vec3 view) {
    float depth = texelFetch(depthtex0, texel, 0).r;
    if (depth < 1.0) {
        view = pixel_to_view(texel, depth);
        return 1;
    }
#ifdef DISTANT_HORIZONS
    float dh_depth = texelFetch(dhDepthTex0, texel, 0).r;
    if (dh_depth < 1.0) {
        vec4 v = dhProjectionInverse * vec4(pixel_ndc(texel), dh_depth * 2.0 - 1.0, 1.0);
        view = v.xyz / v.w;
        return 2;
    }
#endif
    view = pixel_to_view(texel, 0.9999999);
    return 0;
}

Surface surface_at(ivec2 texel) {
    return read_surface(texelFetch(colortex4, texel, 0), texelFetch(colortex2, texel, 0));
}

#endif
