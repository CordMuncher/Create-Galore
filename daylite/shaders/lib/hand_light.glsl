// The light on what you hold (your arm, the item in it): soft, from all round where you stand, with nothing cast on it.
// It fills a good part of the screen and moves with every step, so an edge of light crossing it, or a highlight, would
// swim and fizz. Every point of it takes the light by the way it faces and nothing else.

#if !defined LIB_HAND_LIGHT
#define LIB_HAND_LIGHT

#include "/lib/light.glsl"

#ifdef HAND_LIGHT
uniform int heldItemId;  // item.properties: a light's number, as in block.properties
uniform int heldItemId2;
uniform int heldBlockLightValue;
uniform int heldBlockLightValue2;

// A held light's glow on the hands (display space, as vanilla_block_light's).
vec3 held_glow(int item, int level) {
    if (level <= 0) {
        return vec3(0.0);
    }
    vec4 kind = held_light(item, float(level));
    vec3 hue = kind.rgb / max(max3(kind.rgb), 1e-3);
    return hue * max3(vanilla_block_light(clamp(kind.a / 15.0, 0.0, 1.0) * 0.8));
}

// And on the world round you: as a lamp at your side, dist blocks off.
vec3 held_light_on(float dist, vec3 n, vec3 to_eye) {
    vec3 sum = vec3(0.0);
    for (int i = 0; i < 2; i++) {
        int level = i == 0 ? heldBlockLightValue : heldBlockLightValue2;
        if (level > 0) {
            vec4 kind = held_light(i == 0 ? heldItemId : heldItemId2, float(level));
            sum += kind.rgb * light_brightness(kind.a) * light_falloff(dist + 0.5, light_reach(kind.a));
        }
    }
    return 4.0 * compress_light(sum * (0.4 + 0.6 * max(dot(n, to_eye), 0.0)));
}
#endif

// n: the way the point faces (world space); levels: Minecraft's block and sky light on it (0..1); glow: its own light.
vec3 hand_light(vec3 n, vec2 levels, float glow) {
    LightParts parts;
    parts.block = lamps_on(n * 0.3, n, n, levels.x, false, true);
#ifdef HAND_LIGHT
    parts.block = max(parts.block, max(held_glow(heldItemId, heldBlockLightValue),
                                       held_glow(heldItemId2, heldBlockLightValue2)));
#endif
    parts.sky = ambient_light(vec3(0.0), n, levels.y);
    parts.minimum = minimum_light(levels.y) + night_vision_light();
    parts.sun = vec3(0.0);
#if defined SUNLIGHT || defined WORLD_END
    parts.sun = g_light_color.rgb * g_hand_sun.rgb * (0.3 + 0.5 * max(dot(n, g_light_dir.xyz), 0.0));
#endif
    parts.shade = side_shade(n);
    parts.glow = glow * 4.0;
    return mix_light(parts);
}

#endif
