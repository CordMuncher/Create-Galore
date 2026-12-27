// The sun's shafts in the water about you, for every way you could look (lib/under_water.glsl has the disc). Each texel
// follows its look out through the water and asks the shadow map how much of the sun comes down to a few points of it.
// Nothing at all while your eye is out of the water.

#include "/lib/settings.glsl"
#include "/lib/common.glsl"
#include "/lib/view.glsl"
#include "/lib/globals.glsl"
#include "/lib/frame.glsl"
#include "/lib/sky.glsl"
#include "/lib/shadow.glsl"
#define WRITE_SHAFTS
#include "/lib/under_water.glsl"

layout(local_size_x = 8, local_size_y = 8) in;
const ivec3 workGroups = ivec3(16, 16, 1);

layout(rgba16f) uniform image2D cg_sky_img;

#if defined SUNLIGHT && defined SHADOW_MAP
const int looks = 8;
const float evenly = 0.09; // the looks lie closer together where more of what you see is: a share of the light each

// How much of the sun gets to a point in the water, in the waves' light lines; nothing to one in the air.
vec3 sun_down_to(vec3 scene) {
    vec3 clip = (shadowProjection * vec4((shadowModelView * vec4(scene, 1.0)).xyz, 1.0)).xyz;
    if (length(clip.xy) > 0.97) {
        return exp(-water_extinction * water_over(scene) / max(g_light_dir.y, 0.2));
    }
    vec3 c = shadow_warp_clip(clip) * 0.5 + 0.5;
    float solid = texture(shadowtex1HW, c);
    if (solid <= 0.0) {
        return vec3(0.0);
    }
    float per_block = -shadowProjection[2][2] * 0.5 * shadow_depth_scale;
    float below = (c.z - texture(shadowtex0, c.xy).r) / per_block;
    return below <= 0.02 ? vec3(0.0) : solid * exp(-water_extinction * below) * light_lines(scene, below);
}
#endif

void main() {
#if defined SUNLIGHT && defined SHADOW_MAP
    if (isEyeInWater != 1) {
        return;
    }
    ivec2 texel = ivec2(gl_GlobalInvocationID.xy);
    vec2 v = (vec2(texel) + 0.5 - float(disc_size / 2)) / float(disc_size / 2 - 1);
    float angle = PI * sqr(min(length(v), 1.0));
    vec3 dir = g_light_dir.xyz * cos(angle) + shafts_axes() * normalize(v + vec2(1e-6, 0.0)) * sin(angle);
    const float all_of = 1.0 - exp(-evenly * shafts_reach);
    float start = fract(ign(vec2(texel)) + GOLDEN * float(frameCounter & 255));
    vec3 sum = vec3(0.0);
    for (int i = 0; i < looks; i++) {
        float t = -log(1.0 - all_of * (float(i) + start) / float(looks)) / evenly;
        sum += sun_down_to(dir * t) * exp((evenly - water_extinction_inside) * t);
    }
    // Water throws most of the light on forwards, so the shafts stand round the sun.
    const float g = 0.7;
    float narrow = 1.0 + g * g - 2.0 * g * cos(angle);
    float phase = mix(1.0, (1.0 - g * g) / (narrow * sqrt(narrow)), 0.7) / (4.0 * PI);
    vec3 now = sum * (all_of / (evenly * float(looks))) * water_scatter_inside * phase * g_light_color.rgb * cloud_shadow(vec3(0.0)) * SHAFT_STRENGTH;
    // OWN DENOISER: each frame's few looks are eased into the ones before. The disc is laid out round the sun, not on the
    // screen, so nothing drags as you turn; as you swim, the shafts drift by far slower than this settles.
    vec4 was = imageLoad(cg_sky_img, shafts_origin + texel);
    bool usable = all(greaterThanEqual(was, vec4(0.0))) && all(lessThanEqual(was, vec4(1000.0)));
    imageStore(cg_sky_img, shafts_origin + texel, vec4(usable ? mix(was.rgb, now, 0.1) : now, 1.0));
#endif
}
