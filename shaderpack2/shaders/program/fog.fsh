// The air between you and what you see, over the whole lit scene (translucents included):
// - the air itself (lib/air.glsl): distance, the sun's beams, mist and rain, summed up along looks over the screen by
//   program/air_volume.csh and read here at the pixel's own distance;
// - the lamps' halos (lib/lamp_air.glsl);
// - the Nether's smoke and embers and the End's violet air and mist (lib/realm_air.glsl);
// - water around you (when the camera is under water) and lava.

#include "/lib/settings.glsl"
#include "/lib/gbuffer_read.glsl"
#include "/lib/globals.glsl"
#include "/lib/lighting.glsl"
#include "/lib/water.glsl"
#include "/lib/sky.glsl"
#include "/lib/haze.glsl"
#if defined SUNLIGHT
#define AIR_SUM_READ
#include "/lib/air.glsl"
#endif
#include "/lib/lamp_air.glsl"
#include "/lib/realm_air.glsl"
#include "/lib/eyes.glsl"

uniform sampler2D colortex0;
uniform sampler2D colortex6; // the water's surface (see lib/buffers.glsl)
uniform sampler2D colortex8; // its reflection (program/water_reflect.csh)
uniform sampler2D colortex9; // the light shafts under water (program/water_shafts.csh)
#if defined SUNLIGHT && defined VOLUME_CLOUDS
layout(rgba16f) readonly uniform image2D cg_cloud_img; // see clouds.csh
#include "/lib/clouds.glsl"
#endif
uniform sampler2D depthtex1; // without clouds, water, glass and particles
uniform int isEyeInWater;
uniform ivec2 eyeBrightnessSmooth;
uniform float far;

#ifdef DISTANT_HORIZONS
uniform sampler2D dhDepthTex0;
uniform mat4 dhProjectionInverse;
uniform int dhRenderDistance; // in blocks
#endif

in vec2 v_uv;

/* RENDERTARGETS: 0 */
layout(location = 0) out vec4 out_color;

// The water's reflection at a water pixel (WATER_QUALITY 1 to 3), traced for each pixel in program/water_reflect.csh.
vec3 water_reflection(ivec2 texel) {
    return texelFetch(colortex8, texel, 0).rgb;
}

void main() {
    ivec2 texel = ivec2(gl_FragCoord.xy);
    if (outside_render_area(gl_FragCoord.xy)) {
        out_color = vec4(0.0);
        return;
    }
    vec3 color = texelFetch(colortex0, texel, 0).rgb;
#if DEBUG_VIEW != 0
    out_color = vec4(color, 1.0); // a debug view shows its values as they are
    return;
#endif
    float depth = texelFetch(depthtex0, texel, 0).r;
    vec3 view = pixel_to_view(texel, min(depth, 0.9999999));
    bool sky_pixel = depth >= 1.0;
    float far_end = far; // where the world drawn ends
#ifdef DISTANT_HORIZONS
    if (sky_pixel) {
        float dh_depth = texelFetch(dhDepthTex0, texel, 0).r;
        if (dh_depth < 1.0) {
            vec2 ndc = (vec2(texel) + 0.5 - vec2(cg_dlss_jitter_x, cg_dlss_jitter_y)) / render_size() * 2.0 - 1.0;
            vec4 v = dhProjectionInverse * vec4(ndc, dh_depth * 2.0 - 1.0, 1.0);
            view = v.xyz / v.w;
            sky_pixel = false;
        }
    }
    far_end = max(far, float(dhRenderDistance));
#endif
    vec3 scene = view_to_scene_pos(view);
#if WATER_QUALITY >= 1
    // The water's reflection, over the water the forward pass drew (which leaves it out), before the air.
    vec4 water = texelFetch(colortex6, texel, 0);
    if (water.w > 0.5 && depth < 1.0) {
        color += water.z * water_reflection(texel);
    }
#endif
    float dist = sky_pixel ? 1e4 : length(scene);
    vec3 dir = normalize(scene);
    float solid = sky_pixel ? 0.0 : 1.0;
    if (depth < 1.0 && texelFetch(depthtex1, texel, 0).r >= 1.0) {
        // Minecraft's clouds, or glass or a particle with only the sky behind it: no haze, like the sky. Water is
        // hazed by its own distance whatever lies under it (a floor only Distant Horizons has, or none), as Distant
        // Horizons' water beside it is; so is anything with Distant Horizons' land behind it.
        bool behind = texelFetch(colortex6, texel, 0).w > 0.5;
#ifdef DISTANT_HORIZONS
        behind = behind || texelFetch(dhDepthTex0, texel, 0).r < 1.0;
#endif
        solid = behind ? 1.0 : 0.0;
    }

    // Water or lava around you.
    if (isEyeInWater == 1) {
        color = water_inside(color, dir, min(dist, 96.0), water_light_around(float(eyeBrightnessSmooth.y) / 240.0));
        // The sun's shafts (program/water_shafts.csh), this frame's, from half the size.
        vec2 half_size = vec2((ivec2(render_size()) + 1) / 2);
        vec2 corner = (frameCounter & 1) == 0 ? vec2(0.0, half_size.y) : vec2(half_size.x, 0.0);
        vec2 at = clamp((vec2(texel) + 0.5) * 0.5, vec2(0.5), half_size - 0.5) + corner;
        color += textureLod(colortex9, at / window_size(), 0.0).rgb;
    } else if (isEyeInWater == 2) {
        float f = 1.0 - exp(-dist * 1.2);
        color = mix(color, vec3(1.6, 0.35, 0.05), f);
    }

#if defined SUNLIGHT
    // The clouds in front of what the pixel shows (seen from above them, or round a mountain in them): laid over the
    // land's haze below, and over the water, glass and water's reflection in front of the land, so these never cut
    // holes in them. (The sky's are laid over it in program/deferred_light.fsh, and glass with only the sky behind
    // it keeps those.)
    vec4 clouds_front = vec4(0.0, 0.0, 0.0, 1.0);
#if defined VOLUME_CLOUDS && DEBUG_VIEW == 0
    {
        float bottom = cloud_bottom();
        float surface_y = cameraPosition.y + scene.y;
        float y0 = cameraPosition.y;
        if (solid > 0.0 && clouds_here() && !(y0 < bottom && surface_y < bottom)
                && !(y0 > bottom + cloud_depth && surface_y > bottom + cloud_depth)) {
            clouds_front = clouds_at(texel, dist).light;
        }
    }
#endif
    // The air (lib/air.glsl).
    if (isEyeInWater == 0) {
        vec2 uv = (vec2(texel) + 0.5 - vec2(cg_dlss_jitter_x, cg_dlss_jitter_y)) / render_size();
        if (solid > 0.0) {
            vec4 air = air_seen(uv, dist);
            color = color * haze_through(dir, dist) * air.a + air.rgb;
            // At the edge of what is drawn it is all air.
            float border = smoothstep(far_end * 0.8, far_end, dist);
            if (border > 0.0) {
                color = mix(color, haze_end(dir), border);
            }
        } else {
            vec4 air = air_before_sky(uv);
#if defined VOLUME_CLOUDS && DEBUG_VIEW == 0
            // The shade on the air takes light off the sky, and a cloud in front of that has none of it to lose: it only
            // stands behind the mist (the sum at the last stretch's end).
            if (clouds_here()) {
                air.a = mix(air_sum_at(uv, air_stretches - 1).a, air.a, clouds_at(texel, cloud_far_sky).light.a);
            }
#endif
            color = color * air.a + air.rgb;
        }
    }
    // The clouds carry their own haze.
    color = color * clouds_front.a + clouds_front.rgb;
#else
    // The Nether's and the End's own air (lib/realm_air.glsl).
    if (isEyeInWater == 0) {
        color = realm_air(color, dir, dist, solid, far_end);
    }
#endif

    // The lamps' halos (lib/lamp_air.glsl): at night, indoors and underground in full, faint by day in the open, more
    // in rain.
    {
        float share = 1.0;  // of the halos you see
        float least = 0.05;
#if defined SUNLIGHT
        float open = float(eyeBrightnessSmooth.y) / 240.0;
        share = mix(1.0, 0.12, open * (1.0 - g_night));
        least = mix(0.25, 0.05, share); // (by day the wide faint skirt of a halo is lost in the light anyway)
#endif
        vec3 halos = lamp_halos(dir, dist, least) * LIGHT_FOG * share;
#if defined SUNLIGHT
        halos *= 1.0 + rainStrength;
#endif
        color += halos * (isEyeInWater == 1 ? vec3(0.07, 0.15, 0.18) : vec3(0.18));
    }

    // Blind, or in a Warden's darkness, you see a few blocks far (lib/eyes.glsl): the lamps, the sky and the water go too.
    out_color = vec4(color * eyes_reach(dist), 1.0);
}
