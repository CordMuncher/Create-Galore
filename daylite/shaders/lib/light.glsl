// The light on a surface, for every program that lights something: the sun or the moon past what stands in its way, the
// sky, the lamps, put together by lib/lighting.glsl, which both packs share, so the two look alike.
//
// What Vector traces for each pixel, Daylite takes from what is at hand:
// - how much of the sky a place sees and what sunlit ground, walls and leaves send into its shade: a small grid round you
//   (lib/surroundings.glsl), Minecraft's sky light and corner shading, and the depth buffer's corners;
// - how the light changes its colour on its way into a room: by how far in it is.

#if !defined LIB_LIGHT
#define LIB_LIGHT

#include "/lib/settings.glsl"
#include "/lib/lighting.glsl"
#include "/lib/shadow.glsl"
#include "/lib/surroundings.glsl"
#include "/lib/eyes.glsl"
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

// A room under a glass roof: its least share of the light that Minecraft's full sky light there stands for, and how much it
// takes on that colour. Such a room mostly has lamps, too; where their light doesn't go from wall to wall (the levels without
// coloured light), the daylight has to make up for it, or its floor would be dark and blue.
#if defined COLORED_LIGHT
const float glass_room = 0.6;
const float glass_room_warm = 0.0;
#else
const float glass_room = 0.8;
const float glass_room_warm = 0.4;
#endif

// All the light in the shade of a place: the sky, and what the things round it send. open_sky: the sky's light on this
// surface out in the open; sky: Minecraft's sky light level; place: lib/surroundings.glsl.
vec3 light_in_shade(vec3 open_sky, vec3 n, vec3 albedo, float sky, Around place) {
#if defined NO_SKY_LIGHT
    sky = 1.0; // Minecraft says nothing there
#endif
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
        // Never less than a part of what Minecraft's sky light makes of the place, so shade stays one you can see into. Indoors
        // that sinks, there the window is the light, and under a glass roof, where Minecraft calls every corner open.
        float least = share * mix(0.18, 0.58, smoothstep(0.55, 0.9, sky)) * mix(glass_room, 1.0, smoothstep(0.2, 0.6, place.sky));
        // Nor more than twice that: a ship's own blocks aren't in the grid, but Minecraft knows it has a cabin. And neither
        // that nor the light sent round comes through a wall from the daylight outside.
        float most = min(place.sky, 2.0 * share);
        float inside = smoothstep(0.0, 0.5, sky);
        light = open_sky * max(most * open * inside, least) + place.sent * (mix(1.0, 0.5, place.sky) * inside);
        light = mix(beyond, light, place.known);
    }
#if defined SUNLIGHT
    // Daylight that has come in through a window or a door has been round the room: the further in, the more of the sky's
    // blue it has left there. And a brick in blue shade is still a brick: on red and brown things the blue holds back, else
    // they turn to mauve. Greens take all of it, that is what makes a meadow's shade cool.
    float under_glass = smoothstep(0.85, 0.97, sky) * (1.0 - smoothstep(0.25, 0.6, place.sky)) * place.known;
    float indoors = max(0.4 * (1.0 - smoothstep(0.4, 0.9, sky)), glass_room_warm * under_glass);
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
// reach: how much of the sun gets there; lamps: their light on it.
vec3 forward_light(vec3 n, vec3 scene_pos, vec3 lamps, vec2 levels, float ao, vec3 reach) {
    LightParts parts;
    parts.block = lamps;
    parts.sky = ambient_light(scene_pos, n, levels.y);
    parts.minimum = minimum_light(levels.y) + night_vision_light();
    parts.shade = ao;
    parts.glow = 0.0;
#if defined SUNLIGHT || defined WORLD_END
    parts.sun = g_light_color.rgb * sun_facing(n, g_light_dir.xyz) * reach;
#else
    parts.sun = vec3(0.0);
#endif
    return mix_light(parts);
}

vec3 forward_light(vec3 n, vec3 scene_pos, vec2 levels, float ao, bool aboard) {
    vec3 reach = vec3(0.0);
#if defined SUNLIGHT || defined WORLD_END
    if (sun_facing(n, g_light_dir.xyz) > 0.0) {
        reach = sun_through(scene_pos, n, levels.y, 0.0) * cloud_shadow(scene_pos);
    }
#endif
    return forward_light(n, scene_pos, lamps_on(scene_pos, n, n, levels.x, false, aboard), levels, ao, reach);
}

#endif
