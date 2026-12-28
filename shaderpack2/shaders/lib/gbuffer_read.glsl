// Reading the G-buffer back (see lib/buffers.glsl) in the passes after it: a pixel's surface and where it is.

#if !defined LIB_GBUFFER_READ
#define LIB_GBUFFER_READ

#include "/lib/buffers.glsl"
#include "/lib/frame.glsl"
#include "/lib/view.glsl"

uniform sampler2D colortex1;
uniform sampler2D colortex2;
uniform sampler2D colortex3;
uniform sampler2D colortex4;
uniform sampler2D depthtex0;

// Iris squeezes the hand's depth into the middle of the range (MC_HAND_DEPTH of it).
const float hand_depth_limit = 0.5 + 0.5 * MC_HAND_DEPTH;

bool is_hand_depth(float depth) {
    return depth < hand_depth_limit;
}

// A pixel's place in view space, from its depth (the hand's unsqueezed), without this frame's jitter.
vec3 pixel_to_view(ivec2 texel, float depth) {
    if (is_hand_depth(depth)) {
        depth = (depth - 0.5) / MC_HAND_DEPTH + 0.5;
    }
    vec2 ndc = (vec2(texel) + 0.5 - vec2(cg_dlss_jitter_x, cg_dlss_jitter_y)) / render_size() * 2.0 - 1.0;
    vec4 v = gbufferProjectionInverse * vec4(ndc, depth * 2.0 - 1.0, 1.0);
    return v.xyz / v.w;
}

vec3 view_to_scene_pos(vec3 view) {
    return mat3(gbufferModelViewInverse) * view + gbufferModelViewInverse[3].xyz;
}

Surface read_surface(ivec2 texel) {
    Surface s;
    vec4 a = texelFetch(colortex1, texel, 0);
    vec4 n = texelFetch(colortex2, texel, 0);
    vec4 l = texelFetch(colortex3, texel, 0);
    vec4 m = texelFetch(colortex4, texel, 0);
    s.albedo = srgb_to_linear(a.rgb);
    int what = int(a.a * 255.0 + 0.5);
    s.material = what & (SURFACE_ABOARD - 1);
    s.aboard = what >= SURFACE_ABOARD;
    s.normal = decode_normal(n.xy);
    s.face = decode_normal(n.zw);
    s.block = l.x;
    s.sky = l.y;
    s.ao = l.z;
    s.emission = l.w;
    s.smoothness = m.x;
    s.metal = m.y;
    s.subsurface = m.z;
    s.drawing = drawing_ratio(m.w);
    return s;
}

// --- Where the lamps' light comes from, over a face -------------------------------------------------------------------
//
// The light per pixel (program/pixel_light.csh) is worked out for the block's flat face, and blended over neighbouring
// pixels as such: the relief of a texture tilts every texel its own way, and texels blended with each other would take
// turns from frame to frame. With it goes which way the light comes from (a slope along the face's two ways: how much more
// a surface gets that leans that way), and the deferred pass puts each pixel's own relief on at the end.

const float lamp_slope_most = 4.0;

bool has_relief(int material) {
    return material == MAT_BLOCK || material == MAT_MACHINE || material == MAT_SNOW;
}

// The two ways along a face: the same for every pixel of it, whatever rounding its normal has gone through.
void face_ways(vec3 face, out vec3 t, out vec3 b) {
    t = abs(face.y) > 0.7 ? vec3(1.0, 0.0, 0.0) : normalize(vec3(face.z, 0.0, -face.x));
    b = cross(face, t);
}

// The slope in one number a half float holds exactly (45 steps each way), for one sample.
float pack_lamp_slope(vec2 slope) {
    vec2 x = clamp(slope, -lamp_slope_most, lamp_slope_most);
    x = x / (1.0 + abs(x)) * (1.0 + lamp_slope_most) / lamp_slope_most;
    vec2 q = floor(clamp(x * 0.5 + 0.5, 0.0, 1.0) * 44.0 + 0.5);
    return q.x + 45.0 * q.y;
}

vec2 unpack_lamp_slope(float code) {
    vec2 q = vec2(mod(code, 45.0), floor(code / 45.0));
    vec2 x = (q / 44.0 * 2.0 - 1.0) * lamp_slope_most / (1.0 + lamp_slope_most);
    return x / (1.0 - abs(x));
}

// How much of the face's lamplight a surface on it gets that leans to n.
float lamp_on_relief(vec3 n, vec3 face, vec2 slope) {
    vec3 t, b;
    face_ways(face, t, b);
    return clamp(dot(n, face) + slope.x * dot(n, t) + slope.y * dot(n, b), 0.1, 2.5);
}

#endif
