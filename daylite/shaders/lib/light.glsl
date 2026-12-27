// The light on a surface, for every program that lights something: the sun or the moon past what stands in its way, the
// sky, the lamps, put together by lib/lighting.glsl, which both packs share, so the two look alike.
//
// What Vector works out by tracing, Daylite takes from what is at hand:
// - how much of the sky a place sees: Minecraft's sky light and corner shading, and the depth buffer's corners;
// - the light the ground sends back up: the sun's own colour on it, by how open the place is;
// - how the light changes its colour on its way into a room: by how far in it is.

#if !defined LIB_LIGHT
#define LIB_LIGHT

#include "/lib/settings.glsl"
#include "/lib/lighting.glsl"
#include "/lib/shadow.glsl"
#include "/lib/sky.glsl"
#include "/lib/colored_light.glsl"

// The sky's light on a surface that looks along n, and what the ground bounces up to it. sky: Minecraft's sky light level.
vec3 ambient_light(vec3 n, float sky) {
    vec3 light = sky_light_on(n) * vanilla_sky_share(sky);
#if defined SUNLIGHT
    // The sun on the ground round here comes back up, warm, onto walls and undersides, the more the steeper it falls.
    float bounced = 0.12 * max(g_light_dir.y, 0.0) * (0.6 - 0.4 * n.y) * sqr(sky);
    light += g_light_color.rgb * vec3(1.0, 0.93, 0.78) * bounced;
#endif
    return light;
}

// Daylight that has come in through a window or a door has been round the room before it gets here: the further in, the
// more of the sky's blue it has left on the way, and on red and brown things the blue of the shade holds back, else they
// turn to mauve.
vec3 indoor_tint(vec3 light, vec3 albedo, float sky) {
#if defined SUNLIGHT
    float inside = (1.0 - smoothstep(0.4, 0.9, sky)) * (1.0 - g_night);
    float red = clamp((albedo.r - max(albedo.g, albedo.b)) / max(albedo.r, 1e-3) * 2.0, 0.0, 1.0);
    return mix(light, luminance(light) * vec3(1.18, 0.99, 0.78), max(0.7 * inside, 0.45 * red * (1.0 - g_night)));
#else
    return light;
#endif
}

// The light on something drawn after the deferred pass (glass, particles, rain). levels: Minecraft's block and sky light;
// reach: how much of the sun gets there.
vec3 forward_light(vec3 n, vec3 scene_pos, vec2 levels, float ao, vec3 reach) {
    LightParts parts;
    parts.block = lamps_on(scene_pos, n, levels.x);
    parts.sky = ambient_light(n, levels.y);
    parts.minimum = minimum_light(levels.y);
    parts.shade = ao;
    parts.glow = 0.0;
#if defined SUNLIGHT || defined WORLD_END
    parts.sun = g_light_color.rgb * sun_facing(n, g_light_dir.xyz) * reach;
#else
    parts.sun = vec3(0.0);
#endif
    return mix_light(parts);
}

vec3 forward_light(vec3 n, vec3 scene_pos, vec2 levels, float ao) {
    vec3 reach = vec3(0.0);
#if defined SUNLIGHT || defined WORLD_END
    if (sun_facing(n, g_light_dir.xyz) > 0.0) {
        reach = sun_through(scene_pos, n, levels.y, 0.0) * cloud_shadow(scene_pos);
    }
#endif
    return forward_light(n, scene_pos, levels, ao, reach);
}

#endif
