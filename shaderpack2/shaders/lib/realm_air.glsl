// The air of the Nether and of the End (program/fog.fsh), each in three planes as the Overworld's distance is (ART.md,
// the second rule): what is near keeps its own colours, the middle sinks into dark air, and behind it far glowing air
// comes up, so whatever stands in between is a dark shape with a lit edge and you can see how deep the place is.
//
// - The Nether: smoke near by, in its biome's colour and as thick as the biome's fog says; far off, embers: the glow of
//   the lava sea low down, orange, and the biome's own glow higher up. Thicker and darker under the ceiling.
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
    // The biome's hue at brightness 1, held back to a cast: its fog colour is nearly pure red in most of the Nether, and
    // air of that colour swallows every other one. The smoke is ash first.
    vec3 hue = mix(vec3(1.0), nether_haze() / max(luminance(nether_haze()), 1e-5), 0.4);
    vec3 smoke = mix(vec3(1.0, 0.97, 1.02), hue, 0.6) * 0.0145 * NIGHT_BRIGHTNESS;
    vec3 glow = (hue * vec3(1.0, 0.95, 0.75) * 0.04 + vec3(1.0, 0.26, 0.04) * 0.6 * over_lava) * NIGHT_BRIGHTNESS;
    float gone = max(1.0 - exp(-thick), smoothstep(far_end * 0.75, far_end, dist));
    // The far glow builds up behind the smoke, so the middle distance stays the darkest.
    vec3 air = mix(smoke, glow, gone * gone);
    vec3 kept = min(exp(-thick * vec3(0.8, 1.0, 1.2)), vec3(1.0 - smoothstep(far_end * 0.75, far_end, dist)));
    return color * kept + air * gone;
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
