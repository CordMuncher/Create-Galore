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

// Draws a green toward one family by its hue, as bright as it was. Biomes and seasons send grass in every green from teal
// (a cold hill, late spring) to nearly mustard (a warm plain in midsummer), and in a clear noon both ends look wrong: so
// each comes most of the way to the grass of this pack, and the hills and the seasons still differ. What is gold is meant
// to be gold (autumn, a savanna) and stays. family: red and blue beside a green of 1.
vec3 toward_family(vec3 green, vec2 family, float share) {
    share *= 1.0 - smoothstep(0.85, 1.05, green.r / max(green.g, 1e-3));
    vec3 drawn = vec3(family.x, 1.0, family.y);
    return mix(green, drawn * (luminance(green) / luminance(drawn)), share);
}

// Grass's colour where it stands. green: as the biome gives it (sRGB); place: gust_place's. A field has slow
// patches of warmer and cooler grass round its own colour, some thirty to sixty blocks across.
vec3 meadow_green(vec3 green, vec2 place) {
    float wide = gust_noise(place / 64.0, ivec2(32), 21);
    float small = gust_noise(place / 16.0 + 0.5, ivec2(128), 22);
    float warm = smoothstep(0.2, 0.8, 0.7 * wide + 0.3 * small);
    vec3 family = mix(vec3(0.95, 0.99, 0.98), vec3(1.05, 1.02, 0.94), warm) * mix(0.96, 1.04, small);
    return toward_family(green, vec2(0.66, 0.62), 0.7) * family;
}

// The same for leaves, where every few blocks are another tree's. A wood's strong green is held back a little: a whole
// wall of it in the sun is where a picture goes neon first.
vec3 leaf_green(vec3 green, vec2 place) {
    float tree = gust_noise(place / 8.0, ivec2(256), 23);
    float wide = gust_noise(place / 64.0, ivec2(32), 21);
    float warm = smoothstep(0.15, 0.85, 0.65 * tree + 0.35 * wide);
    vec3 family = mix(vec3(0.96, 0.98, 1.02), vec3(1.09, 1.02, 0.96), warm);
    return toward_family(green, vec2(0.61, 0.45), 0.6) * family;
}

// Grass the wind lays over shows the pale side of its blades, which mirrors a little of the sky: the light that runs over
// a meadow with a gust is paler, not yellower.
vec3 gust_sheen(float gust) {
    return mix(vec3(0.97), vec3(1.12, 1.13, 1.20), gust);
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

// A stand-in for lib/crown.glsl's crown_at where there is no copy of the blocks, and for Distant Horizons' trees: looks
// about the same on average. The face's own way, turned up towards the light, over soft lumps nine blocks across.
vec4 crown_far(vec3 scene, vec3 face) {
    const float turn = TAU / gust_wrap;
    vec3 at = vec3(gust_place(scene), scene.y + cameraPositionFract.y + float(cameraPositionInt.y));
    vec3 lump = sin(vec3(at.x * (turn * 227.0) + at.z * 0.5, at.z * 0.9 + at.x * (turn * 113.0),
                         at.y * (turn * 241.0) - at.z * 0.4)).xyz;
    return vec4(normalize(face * 0.6 + vec3(0.0, 0.5, 0.0) + lump * 0.4), 0.5 - 0.2 * face.y - 0.2 * lump.y);
}

#endif
