// The air between you and what you see, over the whole lit scene (translucents included):
// - the air itself (lib/air.glsl): distance, the sun's beams, mist, rain, and the light of lamps in it, summed up along
//   looks over the screen by program/air_volume.csh and read here at the pixel's own distance;
// - in the Nether, its biome's haze (colour and thickness, see lib/sky.glsl), thicker under the ceiling and lit
//   orange from below by the lava sea; in the End, a violet haze low round the islands;
// - water around you (when the camera is under water) and lava.

#include "/lib/settings.glsl"
#include "/lib/gbuffer_read.glsl"
#include "/lib/globals.glsl"
#include "/lib/water.glsl"
#include "/lib/sky.glsl"
#include "/lib/haze.glsl"
#define AIR_SUM_READ
#include "/lib/air.glsl"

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
    vec2 uv = (vec2(texel) + 0.5 - vec2(cg_dlss_jitter_x, cg_dlss_jitter_y)) / render_size();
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
        color = water_inside(color, min(dist, 96.0), water_light_around(float(eyeBrightnessSmooth.y) / 240.0));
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
    // The air (lib/air.glsl): its distance, beams and mist, and the lamps' light in it.
    if (isEyeInWater == 0) {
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
            color = color * air.a + air.rgb;
        }
    }
    // The clouds carry their own haze.
    color = color * clouds_front.a + clouds_front.rgb;
#elif defined WORLD_NETHER
    // The haze: its biome's colour and thickness (lib/sky.glsl), thicker under the ceiling (from about 30 blocks
    // below it), and lit from below by the lava sea, orange where the view runs low over it. At the edge of what's
    // drawn it is all haze.
    if (isEyeInWater == 0) {
        float d = min(dist, far_end);
        float y0 = cameraPosition.y;
        float y1 = y0 + dir.y * d;
        float under_ceiling = layer_average(clamp(y0, 0.0, 135.0), clamp(y1, 0.0, 135.0), 127.0, 12.0);
        float over_lava = layer_average(max(y0, 31.0), max(y1, 31.0), 31.0, -18.0);
        float haze = 1.0 - exp(-d * (nether_thickness() + 0.04 * under_ceiling));
        haze = max(haze, smoothstep(far_end * 0.75, far_end, dist));
        vec3 haze_color = nether_haze() + vec3(1.0, 0.32, 0.06) * 0.05 * over_lava * NIGHT_BRIGHTNESS;
        const vec3 to_display = vec3(1.0 / 2.2);
        vec3 shown = mix(pow(max(color, 0.0), to_display), pow(haze_color, to_display), haze);
        color = pow(shown, vec3(2.2));
    }
#elif defined WORLD_END
    // The End's haze: violet, a low sea of it round the islands (thick below about 55, thin by 85), a little
    // everywhere far off, and the sky's colour at the edge of what's drawn.
    if (isEyeInWater == 0) {
        float d = min(dist, far_end);
        float y0 = cameraPosition.y;
        float y1 = y0 + dir.y * d;
        float low = layer_average(clamp(y0, 0.0, 256.0), clamp(y1, 0.0, 256.0), 55.0, -12.0);
        float haze = 1.0 - exp(-d * (0.0015 + 0.012 * min(low, 4.0)));
        haze = max(haze, smoothstep(far_end * 0.75, far_end, dist)) * solid;
        const vec3 to_display = vec3(1.0 / 2.2);
        vec3 shown = mix(pow(max(color, 0.0), to_display), pow(g_horizon.rgb, to_display), haze);
        color = pow(shown, vec3(2.2));
    }
#endif

    // The lamps' light in the air of the Nether and the End, and in water anywhere (lib/air.glsl).
#if defined SUNLIGHT
    bool only_lamps = isEyeInWater == 1;
#else
    bool only_lamps = isEyeInWater != 2;
#endif
    if (only_lamps) {
        color += air_seen(uv, dist).rgb * (isEyeInWater == 1 ? vec3(0.4, 0.8, 1.0) : vec3(1.0));
    }

    out_color = vec4(color, 1.0);
}
