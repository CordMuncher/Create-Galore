// The light on a surface, for every program that lights something: the sun or the moon past what stands in its way, the
// sky, the lamps, put together by lib/lighting.glsl, which both packs share, so the two look alike.
//
// What Vector works out by tracing, Daylite takes from what is at hand:
// - how much of the sky a place sees: the land's heights near it (lib/surroundings.glsl), Minecraft's sky light and corner
//   shading, and the depth buffer's corners;
// - the light that sunlit ground, walls and leaves send into the shade: the shadow map, or without one the sun's own colour
//   by how open the place is;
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

// How much more than the grid says gets to a place between walls and a roof, where light goes round more than once (traced
// light does that by itself).
#ifdef TRACED_SHADE
const float shut_in_gains = 1.0;
#else
const float shut_in_gains = 2.5;
#endif

// All the light in the shade of a place: the sky, and what the things round it send. open_sky: the sky's light on this
// surface out in the open; sky: Minecraft's sky light level; place: lib/surroundings.glsl.
vec3 light_in_shade(vec3 open_sky, vec3 n, vec3 albedo, float sky, Around place) {
    float share = vanilla_sky_share(sky);
#if defined SUNLIGHT
    // A wall looks at the lowest of the sky, and out in the open that is mostly hidden, further off than the grid knows.
    float open = mix(0.65, 0.97, abs(n.y));
#else
    const float open = 1.0; // (there the air itself gives the light)
#endif
    vec3 beyond = open_sky * (open * share) + ground_bounce(n, sky); // where the grid doesn't reach
    vec3 light = beyond;
    if (place.known > 0.0) {
        // Never less than a part of what Minecraft's sky light makes of the place, so shade stays one you can see into.
#ifdef TRACED_SHADE
        float least = share * mix(0.34, 0.58, smoothstep(0.2, 0.6, place.sky)); // a room under glass is no yard
#else
        float least = share * mix(0.45, 0.58, smoothstep(0.2, 0.6, place.sky));
#endif
        // And that keeps the daylight outside from showing through a wall.
        float inside = smoothstep(0.0, 0.5, sky);
        light = open_sky * (place.sky < 0.0 ? open * share : max(place.sky * open * inside, least));
#if defined SHADOW_MAP || defined TRACED_SHADE
        light += place.sent * (mix(shut_in_gains, 0.5, abs(place.sky)) * inside);
#else
        light += ground_bounce(n, sky);
#endif
        light = mix(beyond, light, place.known);
    }
#if defined SUNLIGHT
    // Daylight that has come in through a window or a door has been round the room: the further in, the more of the sky's
    // blue it has left there. And a brick in blue shade is still a brick: on red and brown things the blue holds back, else
    // they turn to mauve. Greens take all of it, that is what makes a meadow's shade cool.
#ifdef TRACED_SHADE
    float indoors = 0.4 * (1.0 - smoothstep(0.4, 0.9, sky));
#else
    // (Minecraft calls every corner under a glass roof open; the heights know better.)
    float indoors = max(0.7 * (1.0 - smoothstep(0.4, 0.9, sky)), 0.4 * place.known * (1.0 - smoothstep(0.2, 0.5, abs(place.sky))));
#endif
    float red = clamp((albedo.r - max(albedo.g, albedo.b)) / max(albedo.r, 1e-3) * 2.0, 0.0, 1.0);
    light = mix(light, luminance(light) * been_round, max(indoors, 0.45 * red) * (1.0 - g_night));
#endif
    return light;
}

// The same at a point (scene space) in the air or on something small, which looks along n.
vec3 ambient_light(vec3 scene_pos, vec3 n, float sky) {
    Around place = Around(0.0, 1.0, vec3(0.0), 1.0);
#if defined READ_SURROUNDINGS
    place = around_at(scene_pos, n * 0.5, n);
#endif
    return light_in_shade(sky_light_on(n), n, vec3(0.5), sky, place);
}

// The light on something drawn after the deferred pass (glass, particles, rain). levels: Minecraft's block and sky light;
// reach: how much of the sun gets there.
vec3 forward_light(vec3 n, vec3 scene_pos, vec2 levels, float ao, vec3 reach) {
    LightParts parts;
    parts.block = lamps_on(scene_pos, n, levels.x);
    parts.sky = ambient_light(scene_pos, n, levels.y);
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
