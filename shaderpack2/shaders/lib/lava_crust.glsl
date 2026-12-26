// Lava seen from further off than its texture shows: a crust of dark plates with glowing cracks between them, melted
// through in wide stretches, in the world's own place. So a lava sea is an ember bed that runs off into the distance
// instead of one flat orange. The heat wanders under the plates, whose cracks open and close over it; the plates
// themselves lie still, because a moving line without a motion vector of its own leaves a trail of itself in DLSS.
// Close by, Minecraft's own texture is all there is.

#if !defined LIB_LAVA_CRUST
#define LIB_LAVA_CRUST

#include "/lib/common.glsl"
#include "/lib/view.glsl"

// Smooth noise over the level world (0..1), a value a corner, the same again every period steps (a power of two).
float crust_noise(vec2 p, int period, uint seed) {
    ivec2 cell = ivec2(floor(p));
    vec2 f = p - vec2(cell);
    f = f * f * (3.0 - 2.0 * f);
    vec4 h;
    for (int i = 0; i < 4; i++) {
        h[i] = hash33(uvec3((cell + ivec2(i & 1, i >> 1)) & (period - 1), seed)).x;
    }
    return mix(mix(h.x, h.y, f.x), mix(h.z, h.w, f.x), f.y);
}

// Lava's colour by how hot it is: a dark crust, then a deep orange, then gold, all of them at one strength (lava_glow)
// that stays under what the picture can show. Any brighter and the tone curve would turn the hottest thing in sight
// into the palest, a pink cream.
const float lava_glow = 0.285;

vec3 lava_color(float heat) { // sRGB
    vec3 dark = mix(vec3(0.35, 0.19, 0.12), vec3(0.89, 0.5, 0.15), smoothstep(0.0, 0.5, heat));
    return mix(dark, vec3(1.0, 0.72, 0.36), smoothstep(0.5, 1.0, heat));
}

// The crust's plates over the level world, 192 of them in 1024 blocks (5 blocks each). x: how far in from the nearest
// crack (0 on it .. about 1 in the middle of a plate), y: a number of the plate's own (0..1).
vec2 crust_plates(vec2 p) {
    ivec2 cell = ivec2(floor(p));
    vec2 f = p - vec2(cell);
    float nearest = 9.0;
    float second = 9.0;
    float own = 0.0;
    for (int i = 0; i < 9; i++) {
        ivec2 o = ivec2(i % 3, i / 3) - 1;
        vec3 h = hash33(uvec3((cell + o + 192) % 192, 13u));
        float d = length(vec2(o) + 0.15 + 0.7 * h.xy - f);
        if (d < nearest) {
            second = nearest;
            nearest = d;
            own = h.z;
        } else {
            second = min(second, d);
        }
    }
    return vec2(second - nearest, own);
}

// How hot it is at a place. near: close by, from its texture. seconds: the clock the heat wanders by.
float lava_crust(vec3 scene_pos, float seconds, float near) {
    float dist = length(scene_pos);
    float share = smoothstep(14.0, 48.0, dist);
    if (share <= 0.0) {
        return near;
    }
    // Counted from a corner of the world's 1024-block squares, after which the plates repeat, so the numbers stay small.
    vec2 at = vec2(cameraPositionInt.xz & 1023) + cameraPositionFract.xz + scene_pos.xz;
    // Far off, where a pixel covers a good part of a plate of a flat sea, the plates run together, or they would sparkle,
    // and only the wide hot and cool stretches stay (0.0016: about a pixel's angle).
    float covers = 0.0016 * dist * dist / max(abs(scene_pos.y), 1.0);
    float blur = smoothstep(0.35, 1.8, covers);
    // The wide stretches lie askew to the blocks, or their outlines would run along them. They go once round in the hour
    // after which the clock starts again, a block in 4 seconds.
    vec2 askew = vec2(at.x + 2.0 * at.y, 2.0 * at.x - at.y) / 64.0;
    float wide = crust_noise(askew + vec2(seconds / 3600.0 * 32.0, 0.0), 32, 11u);
    float fine = mix(crust_noise(at / 4.0, 256, 12u), 0.5, blur);
    float melted = smoothstep(0.5, 0.88, wide + 0.3 * (fine - 0.5));
    float heat = 0.1 + 0.25 * wide + 0.4 * melted;
    if (blur < 1.0) {
        // Dark plates with cracks between them that glow, wide open in some places and nearly shut in others. The noise
        // bends the plates' edges, or they would look cut (by less than what would fold the pattern over itself).
        vec2 plate = crust_plates(mod(at + 2.2 * vec2(fine, -fine), 1024.0) * (192.0 / 1024.0));
        float gape = smoothstep(0.3, 0.75, 0.5 * fine + 0.6 * wide);
        float crack = exp(-plate.x / (0.04 + 0.1 * gape)) * (0.1 + 0.9 * gape);
        float crust = 0.02 + 0.3 * plate.y * smoothstep(0.2, 0.7, wide) + 0.12 * fine;
        heat = mix(min(crust + 0.3 * melted + 0.75 * crack, 1.0), heat, blur);
    }
    return mix(near, heat, share);
}

#endif
