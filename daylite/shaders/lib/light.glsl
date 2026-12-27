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
#include "/lib/surroundings.glsl"
#include "/lib/sky.glsl"
#include "/lib/colored_light.glsl"

// What sunlit ground sends back up where nothing better is known: the sun's light off grass and earth, onto walls and
// undersides, the more the steeper it falls.
vec3 ground_bounce(vec3 n, float sky) {
#if defined SUNLIGHT
    return g_light_color.rgb * vec3(0.85, 0.9, 0.4) * (0.08 * max(g_light_dir.y, 0.0) * (0.6 - 0.4 * n.y) * sqr(sky));
#else
    return vec3(0.0);
#endif
}

// The colour daylight takes on indoors, off planks, bricks and earth.
const vec3 been_round = vec3(1.18, 0.99, 0.78);

// All the light in the shade of a place: the sky, and what the things round it send. open_sky: the sky's light on this
// surface out in the open; sky: Minecraft's sky light level; place: lib/surroundings.glsl.
vec3 light_in_shade(vec3 open_sky, vec3 n, vec3 albedo, float sky, Around place) {
    float share = vanilla_sky_share(sky);
    // (Even the open is no hilltop, there is always something round it.)
    vec3 light = open_sky * (0.9 * share) + ground_bounce(n, sky);
    if (place.known > 0.0) {
        // Minecraft's sky light keeps the daylight outside from showing through a wall; and a little of the open sky goes
        // everywhere it calls open, so shade stays a place you can see into.
        float inside = smoothstep(0.0, 0.5, sky);
        vec3 here = (open_sky * place.sky + place.sent) * inside + open_sky * (0.15 * share);
        light = mix(light, here, place.known);
    }
#if defined SUNLIGHT
    // Daylight that has come in through a window or a door has been round the room: the further in, the more of the sky's
    // blue it has left there. And a brick in blue shade is still a brick: on red and brown things the blue holds back, else
    // they turn to mauve. Greens take all of it, that is what makes a meadow's shade cool.
    float inside = 1.0 - smoothstep(0.4, 0.9, sky);
    float red = clamp((albedo.r - max(albedo.g, albedo.b)) / max(albedo.r, 1e-3) * 2.0, 0.0, 1.0);
    light = mix(light, luminance(light) * been_round, max(0.4 * inside, 0.45 * red) * (1.0 - g_night));
#endif
    return light;
}

// The same where nothing is known of the place.
vec3 ambient_light(vec3 n, float sky) {
    return light_in_shade(sky_light_on(n), n, vec3(0.5), sky, Around(0.0, 1.0, vec3(0.0), 1.0));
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
