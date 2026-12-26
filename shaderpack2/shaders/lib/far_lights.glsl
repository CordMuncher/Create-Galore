// The lights of home: lamps and lit windows you can find your way back by, from the next hill or from an airship. What
// lights a place up close (lamps traced through the block copy) ends some fifty blocks off, so past that a few small
// things keep it alive, all of them tied to the blocks themselves and never to the screen:
// - a lamp too small for a pixel is drawn as big as one and a half and shines all over (far_lamp_swell,
//   far_lamp_look), as the stars are, so it neither flickers nor goes out;
// - a lamplit room seen through its windows from afar shows brighter than it is (lit_room), the way a window does
//   at night, so a house is a row of amber squares;
// - on Distant Horizons' land, which keeps each place's light but neither windows nor rooms, wooden and metal walls
//   with lamplight on them get their windows drawn in (far_windows), and its lamps shine by how bright they are.

#if !defined LIB_FAR_LIGHTS
#define LIB_FAR_LIGHTS

#include "/lib/settings.glsl"
#include "/lib/common.glsl"
#include "/lib/blocks.glsl"
#include "/lib/view.glsl"
#include "/lib/frame.glsl"

// How many blocks a render pixel covers at a distance.
float blocks_per_pixel(float dist) {
    return dist * 2.0 / (gbufferProjection[1][1] * render_size().y);
}

// The small lamps: torches, lanterns, candles, end rods and the like (not whole blocks of light, nor fire).
bool small_lamp(int block) {
    int kind = block - BLOCK_LIGHT;
    return (kind >= 0 && kind <= 3) || kind == 8 || kind == 12 || kind == 20;
}

// How far a corner of a small lamp moves away from its block's middle (scene space, to add to its place), so that the
// lamp stays about a pixel and a half wide. to_middle: from the corner to the middle, in blocks.
vec3 far_lamp_swell(vec3 scene_pos, vec3 to_middle, int block) {
    if (!small_lamp(block)) {
        return vec3(0.0);
    }
    const float width = 0.3; // blocks: how wide such a lamp is
    float grow = clamp(1.6 * blocks_per_pixel(length(scene_pos)) / width, 1.0, 4.0) - 1.0;
    return -to_middle * grow;
}

// A small lamp's own look far off: its flame's colour all over. albedo: sRGB; glow: how much it glows (0..1).
void far_lamp_look(int block, float dist, inout vec3 albedo, inout float glow) {
    if (!small_lamp(block)) {
        return;
    }
    float far_off = smoothstep(0.03, 0.12, blocks_per_pixel(dist));
    vec4 kind = light_kind(block - BLOCK_LIGHT);
    vec3 flame = kind.r < 0.0 ? vec3(1.0, 0.6, 0.3) : kind.rgb;
    albedo = mix(albedo, linear_to_srgb(mix(flame, vec3(1.0), 0.15)), far_off);
    glow = mix(glow, 0.75, far_off);
}

// How much brighter a lamplit place under a roof shows from dist blocks off at night. levels: Minecraft's block and sky
// light on it (0..1); night: 0 by day .. 1.
float lit_room(float dist, vec2 levels, float night) {
    float inside = (1.0 - smoothstep(0.25, 0.75, levels.y)) * smoothstep(0.25, 0.6, levels.x);
    return 1.0 + 2.2 * smoothstep(36.0, 130.0, dist) * inside * (0.3 + 0.7 * night);
}

// Windows on a wall of Distant Horizons' land: returns how much of the pixel is a lit window (0..1). One place for a
// window in each stretch of wall 5 blocks wide and 4 high, lit in about half of them, 1.4 by 1.6 blocks; far off never
// under a pixel and a half, and further still the wall's average.
float far_windows(vec3 scene_pos, vec3 n, float block_light, float sky_light) {
    if (abs(n.y) > 0.5 || block_light < 0.4 || sky_light < 0.2) {
        return 0.0;
    }
    vec3 at = vec3(cameraPositionInt & 0xfffff) + (scene_pos + cameraPositionFract) - n * 0.25;
    bool along_x = abs(n.z) > 0.5;
    vec2 wall = vec2(along_x ? at.x : at.z, at.y) / vec2(5.0, 4.0);
    ivec2 cell = ivec2(floor(wall));
    int row = int(floor((along_x ? at.z : at.x) / 4.0));
    vec3 h = hash33(uvec3(uvec2(cell + 4096), uint(row + 4096) * 2u + (along_x ? 1u : 0u)));
    float pixel = blocks_per_pixel(length(scene_pos));
    vec2 half_size = max(vec2(0.7, 0.8), vec2(0.75 * pixel));
    vec2 off = abs((wall - vec2(cell) - 0.5) * vec2(5.0, 4.0) - (h.yz - 0.5) * vec2(1.6, 0.8));
    vec2 cover = clamp((half_size - off) / max(pixel, 0.05) + 0.5, 0.0, 1.0);
    float lit = smoothstep(0.4, 0.7, block_light);
    float window = h.x < 0.55 ? cover.x * cover.y : 0.0;
    return lit * mix(window, 0.12, smoothstep(1.6, 3.0, pixel));
}

#endif
