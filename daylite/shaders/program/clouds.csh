// The maps of the clouds, kept in the sky's tables (cg_sky_img, lib/atmosphere.glsl).
// - The tiles over the view (cloud_ahead in lib/clouds.glsl), every frame: how far the looks of each can go before one of
//   them may meet a cloud, and about how far off the cloud is. A tile is a cone of looks: it stops where the nearest cloud
//   is closer than the cone is wide there. So a few thousand looks cross the clear air for all the pixels.
// - The clouds' shadows on the land (cloud_shadow in lib/sky.glsl reads them) and what water mirrors of the clouds
//   (lib/sky_mirror.glsl), a sixteenth a frame: they move slowly, so a map sixteen frames old is as good as a new one.
// In rows: the tiles (128), the shadows' map (256 / 16), the mirror's (96 / 16), its soft copy (24 / 16).

#include "/lib/settings.glsl"
#include "/lib/clouds.glsl"
#include "/lib/sky_mirror.glsl"

layout(local_size_x = 8, local_size_y = 8) in;
const ivec3 workGroups = ivec3(32, 19, 1);

layout(rgba16f) uniform image2D cg_sky_img;

vec3 tile_dir(vec2 at) {
    vec4 v = gbufferProjectionInverse * vec4(at / vec2(cloud_tiles) * 2.0 - 1.0, 1.0, 1.0);
    return normalize(mat3(gbufferModelViewInverse) * (v.xyz / v.w));
}

vec4 look_ahead(ivec2 tile) {
    vec3 dir = tile_dir(vec2(tile) + 0.5);
    // Out to its furthest corner, and a pixel more: the upscaler's jitter moves the looks about by up to half of one.
    vec2 half_size = 0.5 + vec2(cloud_tiles) / render_size();
    float cone = max(max(distance(dir, tile_dir(vec2(tile) + 0.5 + half_size)), distance(dir, tile_dir(vec2(tile) + 0.5 - half_size))),
                     max(distance(dir, tile_dir(vec2(tile) + 0.5 + half_size * vec2(1.0, -1.0))),
                         distance(dir, tile_dir(vec2(tile) + 0.5 + half_size * vec2(-1.0, 1.0)))));
    float start = cloud_clear(vec3(0.0), dir, cone);
    // About where the cloud is, for the upscaler: where the middle look meets it, else where it comes near.
    float mid = start;
    float ends = 0.0;
    if (start >= 0.0) {
        CloudPlace p = cloud_place_far(dir.xz * start, start);
        for (int i = 0; i < 6; i++) {
            float d = cloud_distance(dir.xz * mid, cameraPosition.y + dir.y * mid, p, false);
            mid += clamp(d, 0.0, 0.1 * start + 20.0);
            ends = d < 3.0 + mid * cone ? 2.0 : 0.0;
        }
        // Kept as a half float: never rounded up past the cloud.
        start = max(start * 0.999 - 0.01, 0.0);
    }
    return vec4(start, cirrus_amount(dir, vec3(0.0)), mid, g_lane + ends);
}

// What gets through the clouds from four heights of the layer up to its top, on the line towards the light. How near the
// line comes to a cloud, or how deep it goes in, is how dark it is: an edge as soft as a broad brush's, some 50 blocks
// wide, that nothing on the land gives away as a map of texels.
vec4 shadow_column(ivec2 cell) {
    vec2 at = cloud_shadow_middle(cell);
    vec2 shift = cloud_shadow_shift();
    CloudPlace p = cloud_place(at + shift * (0.3 * cloud_depth));
    vec4 through = vec4(1.0);
    float nearest = 1e6;
    for (int k = 3; k >= 0; k--) {
        for (int j = 2; j >= 0; j--) {
            float h = cloud_depth * (float(k) + (float(j) + 0.5) / 3.0) / 4.0;
            nearest = min(nearest, cloud_distance(at + shift * h, cloud_bottom() + h, p, true));
        }
        through[k] = 1.0 - (1.0 - mix(0.1, 0.01, p.deck)) * (1.0 - smoothstep(-24.0, 26.0, nearest));
    }
    return through;
}

void main() {
    ivec2 texel = ivec2(gl_GlobalInvocationID.xy);
    cloud_begin();
    g_lane = lane_there();
    if (texel.y < cloud_tiles.y) {
        imageStore(cg_sky_img, cloud_tiles_origin + texel, clouds_here() ? look_ahead(texel) : vec4(-1.0, 0.0, 0.0, 0.0));
        return;
    }
    texel.y = (texel.y - cloud_tiles.y) * 16 + (frameCounter & 15);
    if (texel.y < 256) {
        ivec2 low = cloud_shadow_low();
        ivec2 cell = low + ((texel - low) & (cloud_shadow_cells - 1));
        imageStore(cg_sky_img, cloud_shadow_slot(cell), clouds_here() ? shadow_column(cell) : vec4(1.0));
        return;
    }
    texel.y -= 256;
    if (texel.y < mirror_size.y) {
        vec3 from = vec3(0.0, mirror_sea - cameraPosition.y, 0.0);
        vec3 dir = mirror_dir(texel, mirror_size);
        vec4 seen = vec4(0.0, 0.0, 0.0, 1.0);
        if (clouds_here()) {
            float mid;
            seen = clouds_along(from, dir, 0.0, cloud_far_sky, 0.012, 32, mid);
            vec4 high = cirrus(dir, from, cirrus_amount(dir, from));
            seen.rgb += seen.a * high.rgb;
            seen.a *= high.a;
        }
        imageStore(cg_sky_img, mirror_origin + texel, seen);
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
