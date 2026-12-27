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

// What sunlit ground sends back up where nothing better is known: the sun's own colour on it, warm, onto walls and
// undersides, the more the steeper it falls.
vec3 ground_bounce(vec3 n, float sky) {
#if defined SUNLIGHT
    return g_light_color.rgb * vec3(1.0, 0.93, 0.6) * (0.09 * max(g_light_dir.y, 0.0) * (0.6 - 0.4 * n.y) * sqr(sky));
#else
    return vec3(0.0);
#endif
}

// The sky's light on a surface that looks along n, and what the ground bounces up to it. sky: Minecraft's sky light level.
vec3 ambient_light(vec3 n, float sky) {
    return sky_light_on(n) * vanilla_sky_share(sky) + ground_bounce(n, sky);
}

// Daylight that has come in through a window or a door has been round the room before it gets here: the further in, the
// more of the sky's blue it has left on the way. The same for what stands in for the sky under eaves, crowns and cliffs:
// the light off the ground and the walls. Neither blue nor quite the colour of anything.
const vec3 been_round = vec3(1.18, 0.99, 0.78);
const float comes_back = 0.5; // how much of the light that something keeps from a place it sends there itself

// All the light in the shade of a place: the sky, what stands in for the sky where something hides it, and what sunlit
// things nearby send. open_sky: the sky's light on this surface out in the open.
vec3 light_in_shade(vec3 open_sky, vec3 n, vec3 albedo, float sky, Around place) {
    vec3 hidden = mix(luminance(open_sky) * been_round, open_sky, g_night) * comes_back;
    vec3 light = mix(hidden, open_sky, mix(1.0, place.sky, place.known)) * vanilla_sky_share(sky);
#if defined SUNLIGHT
    // And on red and brown things the blue of the shade holds back, else they turn to mauve.
    float inside = (1.0 - smoothstep(0.4, 0.9, sky)) * (1.0 - g_night);
    float red = clamp((albedo.r - max(albedo.g, albedo.b)) / max(albedo.r, 1e-3) * 2.0, 0.0, 1.0);
    light = mix(light, luminance(light) * been_round, max(0.7 * inside, 0.45 * red * (1.0 - g_night)));
#endif
#if defined SHADOW_MAP
    // (Where little sky gets in, what does come in from the sun goes round more than once.)
    vec3 sent = place.sunlit * (1.0 + 0.8 * (1.0 - place.sky));
#if defined SUNLIGHT
    sent *= smoothstep(0.1, 0.6, sky);
#endif
    return light + mix(ground_bounce(n, sky), sent, place.known);
#else
    return light + ground_bounce(n, sky);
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
