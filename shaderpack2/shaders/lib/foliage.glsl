// Leaves and grass in the light (the deferred pass).
//
// A leaf is thin: what the sun puts in on one side comes out on the other, warmer and yellower than the leaf looks from
// the front. So trees and grass between you and a low sun glow at their edges instead of standing there as dark shapes
// (ART.md, the third rule).

#if !defined LIB_FOLIAGE
#define LIB_FOLIAGE

#include "/lib/settings.glsl"
#include "/lib/common.glsl"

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
