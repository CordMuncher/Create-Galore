// Leaves and grass: their families of green, and the light through them.
//
// A leaf is thin: what the sun puts in on one side comes out on the other, warmer and yellower than the leaf looks from
// the front. So trees and grass between you and a low sun glow at their edges instead of standing there as dark shapes
// (ART.md, the third rule).

#if !defined LIB_FOLIAGE
#define LIB_FOLIAGE

#include "/lib/settings.glsl"
#include "/lib/common.glsl"
#include "/lib/gust.glsl"

// A field's slow patches of warmer and cooler grass, some thirty to sixty blocks across: what the grass's colour (sRGB,
// as the biome gives it) is multiplied by. place: gust_place's.
vec3 meadow_family(vec2 place) {
    float wide = gust_noise(place / 64.0, ivec2(32), 21);
    float small = gust_noise(place / 16.0 + 0.5, ivec2(128), 22);
    float warm = smoothstep(0.2, 0.8, 0.7 * wide + 0.3 * small);
    return mix(vec3(0.88, 0.99, 1.04), vec3(1.08, 1.03, 0.94), warm) * mix(0.96, 1.04, small);
}

// The same for leaves, where every few blocks are another tree's.
vec3 leaf_family(vec2 place) {
    float tree = gust_noise(place / 8.0, ivec2(256), 23);
    float wide = gust_noise(place / 64.0, ivec2(32), 21);
    float warm = smoothstep(0.15, 0.85, 0.65 * tree + 0.35 * wide);
    return mix(vec3(0.88, 0.98, 1.04), vec3(1.06, 1.03, 0.94), warm);
}

// Grass the wind lays over shows the pale side of its blades, which mirrors a little of the sky: the light that runs over
// a meadow with a gust is paler, not yellower.
vec3 gust_sheen(float gust) {
    return mix(vec3(0.97), vec3(1.14, 1.15, 1.42), gust);
}

// What comes through a leaf towards you, for each unit of sun that reaches it: albedo its colour, v towards you, l
// towards the light. Strongest looking into the light, a little of it from the side.
vec3 leaf_glow(vec3 albedo, vec3 v, vec3 l) {
    float into = clamp(dot(-v, l) * 0.5 + 0.5, 0.0, 1.0);
    float reach = 0.12 + 0.75 * into * into * into * into;
    // Through the leaf's green: deeper in colour, as the blue goes first. The gold of an evening is the sun's own.
    vec3 through = pow(albedo, vec3(0.75)) * vec3(0.92, 1.05, 0.5);
    return through * reach * 0.6;
}

#endif
