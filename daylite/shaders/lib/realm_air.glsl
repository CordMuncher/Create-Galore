// The air of the Nether and of the End (program/fog.fsh), each in three planes as the Overworld's distance is (ART.md,
// the second rule): what is near keeps its own colours, the middle sinks into dark air, and behind it far glowing air
// comes up, so whatever stands in between is a dark shape with a lit edge and you can see how deep the place is.
//
// - The Nether: dark brown smoke near by, as thick as the biome's fog says; far off a burnt orange glow, and embers low
//   over the lava sea. Biomes that aren't red have smoke of their own hue. Thicker and darker under the ceiling. Lava
//   and fire shine through all of it.
// - The End: dark violet air, and a pale lilac mist lying low round the islands and far out, in front of which the far
//   islands stand as shapes.

#if !defined LIB_REALM_AIR
#define LIB_REALM_AIR

#include "/lib/settings.glsl"
#include "/lib/common.glsl"
#include "/lib/haze.glsl"

#if defined WORLD_NETHER

// A colour seen dist blocks off along dir, with the Nether's air over it. far_end: where the world drawn ends.
vec3 realm_air(vec3 color, vec3 dir, float dist, float solid, float far_end) {
    float d = min(dist, far_end);
    float y0 = cameraPosition.y;
    float y1 = y0 + dir.y * d;
    float under_ceiling = layer_average(clamp(y0, 0.0, 135.0), clamp(y1, 0.0, 135.0), 127.0, 12.0);
    float over_lava = min(layer_average(max(y0, 31.0), max(y1, 31.0), 31.0, -24.0), 1.0);
    // Past the blocks close by it thickens faster than by the block, so the far plane is there however far the world
    // is drawn (Distant Horizons).
    float thick = d * (0.95 * nether_thickness() + 0.03 * under_ceiling) + sqr(d / 170.0);
    // Ash brown near by, burnt orange far off, embers over the lava. Most of the Nether's fog colours are a nearly pure
    // red, and air of that colour swallows every other one: only a biome of another hue (a teal valley, a violet
    // forest) puts its own into the smoke.
    vec3 smoke = nether_hue(vec3(0.034, 0.0235, 0.0225)) * NIGHT_BRIGHTNESS;
    vec3 glow = mix(nether_hue(vec3(0.112, 0.062, 0.044)), vec3(0.30, 0.145, 0.08), over_lava) * NIGHT_BRIGHTNESS;
    float end = smoothstep(far_end * 0.75, far_end, dist);
    float gone = max(1.0 - exp(-thick), end);
    // The far glow builds up behind the smoke, so the middle distance stays the darkest.
    vec3 air = mix(smoke, glow, gone * gone);
    // Just over the lava sea its light stands in the smoke itself: pillars and shores glow at their feet and go dark
    // further up.
    float low = exp(-max(y1 - 31.0, 0.0) / 10.0);
    air = mix(air, vec3(0.21, 0.08, 0.03) * NIGHT_BRIGHTNESS, 0.85 * low);
    // What glows shines through: fire is bright enough to light the smoke before it from behind, so lava stays orange and
    // gold however far off it is, instead of taking the air's colour. (Bright, or far redder than any rock here.)
    float shines = max(smoothstep(0.04, 0.18, color.r - 2.0 * color.b), smoothstep(0.4, 1.2, max3(color)));
    vec3 kept = min(exp(-thick * vec3(0.9, 1.0, 1.1) * mix(1.0, 0.12, shines)), vec3(1.0 - end));
    return color * kept + air * max(gone * (1.0 - 0.85 * shines), end);
}

#elif defined WORLD_END

vec3 realm_air(vec3 color, vec3 dir, float dist, float solid, float far_end) {
    float d = min(dist, far_end);
    float y0 = cameraPosition.y;
    float y1 = y0 + dir.y * d;
    float low = layer_average(clamp(y0, 0.0, 256.0), clamp(y1, 0.0, 256.0), 50.0, -11.0);
    float thick = d * (0.0018 + 0.015 * min(low, 4.0));
    float edge = smoothstep(far_end * 0.75, far_end, dist);
    float gone = max(1.0 - exp(-thick), edge) * solid;
    vec3 near_air = vec3(0.016, 0.010, 0.034);
    vec3 air = mix(near_air, g_horizon.rgb, gone);
    // At the edge of what is drawn it is the sky's own colour behind it.
    return color * (1.0 - gone) + air * gone;
}

#endif

#endif
