// Lava seen from further off than its texture shows: a crust of darker plates with bright seams between them, in the
// world's own place and drifting slowly, so a lava sea is an ember bed that runs off into the distance instead of one
// flat orange. Close by, Minecraft's own texture is all there is.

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

// albedo: sRGB; glow: 0..1. seconds: the clock the drift goes by.
void lava_crust(vec3 scene_pos, float seconds, inout vec3 albedo, inout float glow) {
    float share = smoothstep(14.0, 48.0, length(scene_pos));
    if (share <= 0.0) {
        return;
    }
    // Counted from a corner of the world's 1024-block squares, after which the plates repeat, so the numbers stay
    // small; and the drift goes once round in the hour after which the clock starts again.
    vec2 at = vec2(cameraPositionInt.xz & 1023) + cameraPositionFract.xz + scene_pos.xz;
    float drift = seconds / 3600.0 * 1024.0;
    float wide = crust_noise((at + vec2(drift, 0.0)) / 32.0, 32, 11u);
    float fine = crust_noise((at + vec2(0.0, drift)) / 8.0, 128, 12u);
    float seam = smoothstep(0.62, 0.97, 1.0 - 1.6 * abs(1.2 * wide + 0.8 * fine - 1.0));
    float heat = mix(0.12 + 0.3 * fine, 1.0, seam);
    albedo = mix(albedo, mix(vec3(0.5, 0.11, 0.03), vec3(1.0, 0.66, 0.24), heat), share);
    // The glow leaves the texture behind as well (0.24 is its average over the texture): else every block's own flecks
    // shine through the plates, and a lava sea is a grid of the same tile.
    glow = mix(glow, 0.24 * (0.4 + 0.7 * heat), share);
}

#endif
