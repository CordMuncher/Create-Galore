// The shade in corners, from the depth buffer: AO_QUALITY 1 four looks a pixel, 2 eight, half a block and a bit out. Only
// what stands just in front of a look counts, so an edge far before a wall throws nothing on it. A small blur evens the
// pattern of looks out (they stand still from frame to frame; an upscaler has nothing to clean up).

#include "/lib/settings.glsl"
#include "/lib/gbuffer_read.glsl"

layout(local_size_x = 8, local_size_y = 8) in;
const vec2 workGroupsRender = vec2(1.0, 1.0);

layout(r8) writeonly uniform image2D cg_ao_img;

#if AO_QUALITY >= 2
const int looks = 8;
#else
const int looks = 4;
#endif

void main() {
    ivec2 texel = ivec2(gl_GlobalInvocationID.xy);
    if (outside_render_area(vec2(texel) + 0.5)) {
        return;
    }
    float depth = texelFetch(depthtex0, texel, 0).r;
    Surface s = surface_at(texel);
    if (depth >= 1.0 || is_hand_depth(depth) || mat_thin(s.material) || s.material == MAT_ENTITY) {
        imageStore(cg_ao_img, texel, vec4(1.0));
        return;
    }
    vec3 view = pixel_to_view(texel, depth);
    vec3 n = mat3(gbufferModelView) * s.face;
    vec3 t, b;
    basis(n, t, b);
    float noise = ign(vec2(texel) + 5.588238 * float(frameCounter & 63) * step(0.5, cg_dlss_active));
    const float radius = 0.6;
    float shut = 0.0;
    for (int i = 0; i < looks; i++) {
        float a = (float(i) + noise) * (TAU * GOLDEN * 2.0);
        float r = sqrt((float(i) + 0.5) / float(looks));
        vec3 dir = t * (cos(a) * r) + b * (sin(a) * r) + n * sqrt(1.0 - r * r);
        vec3 at = view + dir * radius * mix(0.25, 1.0, fract(noise + float(i) * 0.37));
        vec4 clip = gbufferProjection * vec4(at, 1.0);
        ivec2 q = ivec2((clip.xy / clip.w * 0.5 + 0.5) * render_size() + vec2(cg_dlss_jitter_x, cg_dlss_jitter_y));
        if (any(lessThan(q, ivec2(0))) || any(greaterThanEqual(q, ivec2(render_size())))) {
            continue;
        }
        float d = texelFetch(depthtex0, q, 0).r;
        float before = is_hand_depth(d) ? 0.0 : pixel_to_view(q, d).z - at.z;
        shut += before > 0.02 ? 1.0 - smoothstep(radius, radius * 1.5, before) : 0.0;
    }
    imageStore(cg_ao_img, texel, vec4(pow(1.0 - shut / float(looks), 0.88)));
}
