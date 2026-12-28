// The shade in corners, from the depth buffer, at half the size (see lib/corners.glsl for how it is brought up): from a
// point just over the surface, looks over the half sphere up to two thirds of a block out; a surface is shaded by how many
// of them end behind something. Only what stands just in front of a look counts, so an edge far before a wall throws
// nothing on it. AO_QUALITY 1 takes five looks a texel, 2 ten; with the four directions of neighbouring texels that makes
// 20 or 40 for each pixel.

#include "/lib/settings.glsl"
#include "/lib/gbuffer_read.glsl"

layout(local_size_x = 8, local_size_y = 8) in;
const vec2 workGroupsRender = vec2(0.5, 0.5);

layout(rg16f) writeonly uniform image2D cg_ao_img;

#if AO_QUALITY >= 2
const int looks = 10;
#else
const int looks = 5;
#endif
const float radius = 0.65;

void main() {
    ivec2 half_texel = ivec2(gl_GlobalInvocationID.xy);
    ivec2 texel = half_texel * 2;
    if (outside_render_area(vec2(texel) + 0.5)) {
        return;
    }
    float depth = texelFetch(depthtex0, texel, 0).r;
    vec3 view = pixel_to_view(texel, depth);
    int what = int(texelFetch(colortex4, texel, 0).a * 255.0 + 0.5);
    int material = what & 15;
    if (depth >= 1.0 || is_hand_depth(depth) || mat_thin(material) || material == MAT_ENTITY) {
        // No corners in a crown or a meadow (they would draw a line round every leaf), nor on mobs: far off, so no
        // neighbour takes this for its own.
        imageStore(cg_ao_img, half_texel, vec4(1.0, 1e4, 0.0, 0.0));
        return;
    }
    vec3 n = mat3(gbufferModelView) * face_of((what >> 4) & 7, decode_normal(unpack_two(texelFetch(colortex2, texel, 0).x)));
    vec3 t, b;
    basis(n, t, b);
    // The four directions, one for each texel of a 2 x 2 block.
    float turn = float((half_texel.x & 1) + 2 * (half_texel.y & 1)) * 0.25;
    float shut = 0.0;
    vec2 size = render_size();
    vec2 shift = vec2(cg_dlss_jitter_x, cg_dlss_jitter_y);
    // Far off, half a block is less than a few pixels: there the looks reach a little further, so they still leave the
    // texel they start from.
    float reach = max(radius, -view.z * 6.0 / (gbufferProjection[1][1] * size.y));
    for (int i = 0; i < looks; i++) {
        float place = (float(i) + turn) / float(looks); // 0 straight up from the surface .. 1 along it
        float a = TAU * GOLDEN * (float(i) * 4.0 + turn * 4.0);
        float r = sqrt(place * 0.96 + 0.02);
        vec3 dir = t * (cos(a) * r) + b * (sin(a) * r) + n * sqrt(1.0 - r * r);
        vec3 at = view + n * 0.02 + dir * reach * mix(0.3, 1.0, fract(place * float(looks) * GOLDEN + turn));
        vec4 clip = gbufferProjection * vec4(at, 1.0);
        ivec2 q = ivec2(floor((clip.xy / clip.w * 0.5 + 0.5) * size + shift));
        if (any(lessThan(q, ivec2(0))) || any(greaterThanEqual(q, ivec2(size)))) {
            continue;
        }
        float d = texelFetch(depthtex0, q, 0).r;
        float before = is_hand_depth(d) ? 0.0 : pixel_to_view(q, d).z - at.z;
        shut += before > 0.02 ? 1.0 - smoothstep(reach, reach * 1.5, before) : 0.0;
    }
    // (Never below 0: with every look shut, a card that multiplies and subtracts in one step comes out a hair under it, and
    // a power of that is not a number. It turned the pixels round it black, and white where a machine's metal mirrored them.)
    imageStore(cg_ao_img, half_texel, vec4(pow(max(1.0 - shut / float(looks), 0.0), 0.88), -view.z, 0.0, 0.0));
}
