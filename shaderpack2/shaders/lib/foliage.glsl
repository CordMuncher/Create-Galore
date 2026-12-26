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
    return mix(vec3(0.93, 0.98, 0.94), vec3(1.18, 1.04, 0.74), warm) * mix(0.95, 1.05, small);
}

// The same for leaves, where every few blocks are another tree's.
vec3 leaf_family(vec2 place) {
    float tree = gust_noise(place / 8.0, ivec2(256), 23);
    float wide = gust_noise(place / 64.0, ivec2(32), 21);
    float warm = smoothstep(0.15, 0.85, 0.65 * tree + 0.35 * wide);
    return mix(vec3(0.88, 0.98, 1.0), vec3(1.10, 1.03, 0.80), warm);
}

// Grass the wind lays over shows the pale side of its blades: the light that runs over a meadow with a gust.
vec3 gust_sheen(float gust) {
    return mix(vec3(0.98), vec3(1.26, 1.24, 1.18), gust);
}

// What comes through a leaf towards you, for each unit of sun that reaches it: albedo its colour, v towards you, l
// towards the light. Strongest looking into the light, a little of it from the side.
vec3 leaf_glow(vec3 albedo, vec3 v, vec3 l) {
    float into = clamp(dot(-v, l) * 0.5 + 0.5, 0.0, 1.0);
    float reach = 0.12 + 0.75 * into * into * into * into;
    // Twice through the leaf's green: deeper in colour, and yellower, as the blue goes first.
    vec3 through = pow(albedo, vec3(0.75)) * vec3(1.1, 1.05, 0.45);
    return through * reach * 0.6;
}

#endif
