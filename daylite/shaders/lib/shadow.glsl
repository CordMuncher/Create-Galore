// The sun's (or the moon's) shadow map (Medium and up): drawn by program/shadow.*, read here.
//
// The map is squeezed towards the middle, so it has the most texels round you, and its depth is squeezed too, so it
// reaches from deep caves to the build limit. shadowtex0 holds the nearest of everything, shadowtex1 only what light
// can't pass (no water or glass), shadowcolor0 the colour of the nearest see-through thing (rgb, sRGB) and in alpha 1,
// or 0.25 for water. Past the map, and at the level without one, the ground's own heights shade the land
// (lib/far_shadow.glsl) and Minecraft's sky light says what lies under a roof.

#if !defined LIB_SHADOW
#define LIB_SHADOW

#include "/lib/settings.glsl"
#include "/lib/common.glsl"
#include "/lib/view.glsl"

// How strongly it is squeezed: at 1024 texels for 64 blocks, 27 texels a block at your feet, 6 halfway out and 2.4 at the
// edge. (Harder, and what is a stone's throw off, most of what one sees, has the edge's.)
const float shadow_warp = 0.7;
const float shadow_depth_scale = 0.25;

vec3 shadow_warp_clip(vec3 clip) {
    float r = length(clip.xy);
    clip.xy /= r * shadow_warp + (1.0 - shadow_warp);
    clip.z *= shadow_depth_scale;
    return clip;
}

// How many map texels one block covers at a distance r (0..1 of the map's half width) from the middle.
float shadow_texels_per_block(float r) {
    float k = r * shadow_warp + (1.0 - shadow_warp);
    return float(shadowMapResolution) * 0.5 / shadowDistance * (1.0 - shadow_warp) / (k * k);
}

#if !defined PROGRAM_SHADOW

#include "/lib/globals.glsl"
#include "/lib/water_color.glsl"
#include "/lib/far_shadow.glsl"

// The sun's light where no map says anything, from Minecraft's sky light alone: open ground lit, a block under the edge of
// a roof or a canopy mostly not.
float sun_by_sky_light(float sky) {
#if defined NO_SKY_LIGHT
    return 1.0;
#else
    return pow(clamp(sky, 0.0, 1.0), 8.0);
#endif
}

#if defined SHADOW_MAP

uniform mat4 shadowModelView;
uniform mat4 shadowProjection;
uniform sampler2DShadow shadowtex0HW;
uniform sampler2DShadow shadowtex1HW;
uniform sampler2D shadowtex0;
uniform sampler2D shadowcolor0;

// Fixed taps, each a 2 x 2 compare by the hardware: no noise, so the edges stand still without an upscaler to rest on.
#if SHADOW_TAPS == 9
const vec2 shadow_disk[9] = vec2[](vec2(0.0), vec2(0.9, 0.2), vec2(0.5, 0.8), vec2(-0.2, 0.9), vec2(-0.8, 0.5),
        vec2(-0.9, -0.2), vec2(-0.5, -0.8), vec2(0.2, -0.9), vec2(0.8, -0.5));
#else
const vec2 shadow_disk[5] = vec2[](vec2(0.0), vec2(0.8, 0.3), vec2(-0.3, 0.8), vec2(-0.8, -0.3), vec2(0.3, -0.8));
#endif

// How much of the light reaches a point (scene space) on a face looking along n, and its colour through glass and water.
// ignore: what stands less than this many blocks before the point doesn't count (leaves and grass, which let light
// through their own clump).
vec3 shadow_map_light(vec3 scene_pos, vec3 n, float ignore, float beyond) {
    vec2 far = far_sun(scene_pos);
    vec3 plain = (shadowProjection * vec4((shadowModelView * vec4(scene_pos, 1.0)).xyz, 1.0)).xyz;
    float r = length(plain.xy);
    float fade = smoothstep(0.75, 0.98, r);
    if (fade >= 1.0) {
        return vec3(beyond * far.x);
    }
    // Out of its own surface: further where the map's texels are bigger and where the face turns from the light.
    float texel = 1.0 / shadow_texels_per_block(r);
    float offset = texel * (1.2 + 1.5 * (1.0 - clamp(dot(n, g_light_dir.xyz), 0.0, 1.0)));
    vec3 at = scene_pos + n * offset;
    vec3 c = shadow_warp_clip((shadowProjection * vec4((shadowModelView * vec4(at, 1.0)).xyz, 1.0)).xyz) * 0.5 + 0.5;
    float per_block = -shadowProjection[2][2] * 0.5 * shadow_depth_scale;
    float one = 1.0 / float(shadowMapResolution);
    float z = c.z - ignore * per_block - one * 0.5 * shadow_depth_scale;
    float wide = 1.5 * one;
    float solid = 0.0;
    for (int i = 0; i < SHADOW_TAPS; i++) {
        solid += texture(shadowtex1HW, vec3(c.xy + shadow_disk[i] * wide, z));
    }
    solid /= float(SHADOW_TAPS);
    vec3 result = vec3(solid);
    if (solid > 0.0) {
        float clear = texture(shadowtex0HW, vec3(c.xy, z));
        if (clear < 1.0) {
            // Through glass its colour, through water what its depth soaks up on the way down.
            vec4 tint = texture(shadowcolor0, c.xy);
            vec3 through = tint.a > 0.5 ? srgb_to_linear(tint.rgb)
                    : exp(-(water_absorption_for(tint.rgb) + water_scatter) * max(c.z - texture(shadowtex0, c.xy).r, 0.0) / per_block);
            result = solid * mix(through, vec3(1.0), clear);
        }
    }
    return mix(result * far.y, vec3(beyond * far.x), fade);
}
#endif

// How much of the sun's (or the moon's) light gets to a point past everything but the clouds. sky: Minecraft's sky light
// there (0..1).
vec3 sun_through(vec3 scene_pos, vec3 n, float sky, float ignore) {
    float beyond = sun_by_sky_light(sky);
#if defined SHADOW_MAP
#if defined SUNLIGHT
    float gate = smoothstep(0.05, 0.3, sky);
#else
    float gate = 1.0;
#endif
    return gate > 0.0 ? gate * shadow_map_light(scene_pos, n, ignore, beyond) : vec3(0.0);
#else
    return vec3(beyond * far_sun(scene_pos).x);
#endif
}

#if !defined SHADOW_MAP
// The same without a shadow map, for what is near. in_crown: how a leaf's crown turns to the light, which shades its own far
// side (1 for the rest); open: how much sky the place sees (lib/surroundings.glsl): where a roof lets Minecraft's sky light in
// all the same, it is through glass, in patches nobody knows the places of, so half of the sun goes everywhere.
vec3 sun_without_map(vec3 scene_pos, float sky, float in_crown, float open) {
    return vec3(sun_by_sky_light(sky) * far_sun(scene_pos).x * in_crown * mix(0.45, 1.0, smoothstep(0.25, 0.5, open)));
}

// And with TRACED_SHADE, from the grid: a soft patch of shade under each tree and beside each house. The grid's cells are
// wider than a wall; Minecraft's sky light keeps the sun out of the rooms behind it.
float sun_by_place(float sun, float sky) {
    return smoothstep(0.12, 0.88, sun) * smoothstep(0.55, 0.9, sky);
}
#endif

// The same for land the map never holds (Distant Horizons').
float sun_through_far(vec3 scene_pos, float sky) {
    return sun_by_sky_light(sky) * far_sun(scene_pos).x;
}

#endif

#endif
