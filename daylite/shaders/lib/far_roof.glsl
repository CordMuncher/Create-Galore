// Roofs past the grid of what lies round you (lib/surroundings.glsl), from the far heights that lib/far_slope.glsl reads.

#if !defined LIB_FAR_ROOF
#define LIB_FAR_ROOF

#include "/lib/far_slope.glsl"

// How much of the sky a place past the surroundings' grid sees (scene space), against what Minecraft's sky light says there:
// less where the land's top stands well over it, as in the hollow under an overhang or on a wood's floor. Minecraft lets
// the sky in sideways for fifteen blocks, and Distant Horizons doesn't know of roofs at all, so both would be pale blue.
float far_roof(vec3 scene_pos, vec3 face) {
#if defined SUNLIGHT
    vec3 p = scene_pos + face * 6.0; // out of the wall, or a cliff would be its own roof
    vec2 at = (vec2(cameraPositionInt.xz & 3) + cameraPositionFract.xz + p.xz) / 4.0 - 0.5;
    ivec2 base = ivec2(floor(at));
    vec2 f = at - vec2(base);
    base += cameraPositionInt.xz >> 2;
    float over = 0.0;
    for (int i = 0; i < 4; i++) {
        ivec2 o = ivec2(i & 1, i >> 1);
        vec2 k = mix(1.0 - f, f, vec2(o));
        over += k.x * k.y * smoothstep(5.0, 16.0, slope_cell(base + o) - (scene_pos.y + cameraPosition.y));
    }
    return mix(1.0, 0.6, over);
#else
    return 1.0;
#endif
}

#endif
