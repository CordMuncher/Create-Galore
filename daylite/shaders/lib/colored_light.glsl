// Coloured light from the lamps (Ultra, or COLORED_LIGHT at any level): it spreads from block to block like a warm mist
// and thins out as it goes (program/colored_light.csh), through the Bridge's copy of the blocks round you. Whole blocks
// stop it, so it stays in its room and comes round a corner softly; anything with holes or gaps lets it by, so a fence
// casts nothing. It is no traced light: nothing here follows a ray.
//
// cg_glow_img holds two copies side by side along x (last frame's is read, this frame's written), fixed to the world: a
// block keeps its slot (its place modulo the grid) as you move.

#if !defined LIB_COLORED_LIGHT
#define LIB_COLORED_LIGHT

#include "/lib/settings.glsl"
#include "/lib/common.glsl"
#include "/lib/blocks.glsl"
#include "/lib/view.glsl"
#include "/lib/frame.glsl"
#include "/lib/lighting.glsl"

#ifdef COLORED_LIGHT
#if defined READ_COLORED_LIGHT

#include "/lib/world.glsl"

uniform sampler3D cg_glow_tex;

// The light in the air at a place (scene space), and in a how far the copy is to be trusted there (0 past its edge).
vec4 colored_light_at(vec3 scene_pos) {
    vec3 p = scene_pos + cameraPositionFract;
    vec3 room = vec3(grid_size) * 0.5 - 3.0 - abs(p);
    float fade = clamp(min(room.x, min(room.y, room.z)) / 8.0, 0.0, 1.0);
    if (fade <= 0.0) {
        return vec4(0.0);
    }
    p -= 0.5;
    ivec3 base = ivec3(floor(p));
    vec3 f = p - vec3(base);
    int side = (frameCounter & 1) * grid_size.x;
    vec3 sum = vec3(0.0);
    float total = 0.0;
    for (int i = 0; i < 8; i++) {
        ivec3 o = ivec3(i & 1, (i >> 1) & 1, i >> 2);
        vec4 v = texelFetch(cg_glow_tex, grid_slot(cameraPositionInt + base + o) + ivec3(side, 0, 0), 0);
        vec3 w = mix(1.0 - f, f, vec3(o));
        float share = w.x * w.y * w.z * v.a; // a whole block holds no light and mustn't darken its neighbours
        sum += v.rgb * share;
        total += share;
    }
    return total > 0.01 ? vec4(sum / total, fade) : vec4(0.0);
}
#endif
#endif

// The lamps' light on a surface, on the scale lib/lighting.glsl takes it (LightParts.block). level: Minecraft's block
// light there (0..1).
vec3 lamps_on(vec3 scene_pos, vec3 n, float level) {
    vec3 light = vanilla_block_light(level);
#ifdef COLORED_LIGHT
#if defined READ_COLORED_LIGHT
    vec4 colored = colored_light_at(scene_pos + n * 0.6);
    light = mix(light, 4.0 * compress_light(colored.rgb), colored.a);
#endif
#endif
    return light;
}

#endif
