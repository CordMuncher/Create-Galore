// The maps of the clouds, kept in the sky's tables (cg_sky_img, lib/atmosphere.glsl) and brought up to date a sixteenth
// at a time: their shadows on the land (cloud_shadow in lib/sky.glsl reads it) and what water mirrors of them
// (lib/sky_mirror.glsl). They move slowly, so a map sixteen frames old is as good as a new one.
// In rows: the shadows' map (256), the mirror's (96), its soft copy (24).

#include "/lib/settings.glsl"
#include "/lib/clouds.glsl"
#include "/lib/sky_mirror.glsl"

layout(local_size_x = 8, local_size_y = 1) in;
const ivec3 workGroups = ivec3(32, 24, 1);

layout(rgba16f) uniform image2D cg_sky_img;

// What gets through the clouds from four heights of the layer up to its top.
vec4 shadow_column(ivec2 cell) {
    vec2 at = cloud_shadow_middle(cell);
    vec2 shift = cloud_shadow_shift();
    CloudPlace place = cloud_place(at + shift * 60.0);
    vec4 through = vec4(1.0);
    float sum = 0.0;
    for (int k = 3; k >= 0; k--) {
        for (int j = 1; j >= 0; j--) {
            float h = cloud_depth * (float(k) + 0.25 + 0.5 * float(j)) / 4.0;
            float d = cloud_distance(at + shift * h, cloud_bottom() + h, place);
            sum += clamp(-d / 24.0 + 0.35, 0.0, 1.0);
        }
        through[k] = exp(-2.4 * sum);
    }
    return through;
}

void main() {
    ivec2 texel = ivec2(gl_GlobalInvocationID.xy);
    texel.y = texel.y * 16 + (frameCounter & 15);
    cloud_begin();
    if (texel.y < 256) {
        ivec2 low = cloud_shadow_low();
        ivec2 cell = low + ((texel - low) & (cloud_shadow_cells - 1));
        imageStore(cg_sky_img, cloud_shadow_slot(cell), clouds_here() ? shadow_column(cell) : vec4(1.0));
        return;
    }
    texel.y -= 256;
    vec3 from = vec3(0.0, mirror_sea - cameraPosition.y, 0.0);
    float mid;
    if (texel.y < mirror_size.y) {
        imageStore(cg_sky_img, mirror_origin + texel, clouds_along(mirror_dir(texel, mirror_size), from, 1e5, 24, mid));
        return;
    }
    texel.y -= mirror_size.y;
    if (texel.y < mirror_soft_size.y && texel.x < mirror_soft_size.x) {
        vec4 sum = vec4(0.0);
        for (int i = 0; i < 16; i++) {
            sum += texelFetch(cg_sky_tex, mirror_origin + texel * 4 + ivec2(i & 3, i >> 2), 0);
        }
        imageStore(cg_sky_img, mirror_soft_origin + texel, sum / 16.0);
    }
}
