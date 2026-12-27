// Coloured light from the lamps (Ultra, or COLORED_LIGHT at any level). It spreads from block to block through the
// Bridge's copy of the blocks round you (program/colored_light.csh says how): round pools that mix where they meet, a soft
// edge behind a wall, a glow round a corner. Whole blocks stop it; a fence casts nothing.
//
// cg_glow_img holds it fixed to the world: a block keeps its slot (its place modulo the grid) as you move. Its first
// half along x is the light there, linear, about 1 beside a lantern (a: 0 in a whole block or where nothing is known, else
// 1 + the share of it that comes from the walls); the second half what the walls send back, for the next step only.
//
// Everywhere else, and on the other levels, Minecraft's own block light stands in, in a torch's amber and with the same
// falloff, so the two meet in the same brightness.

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
#define COLORED_LIGHT_HERE
#endif
#endif

#if defined COLORED_LIGHT_HERE
#include "/lib/world.glsl"
#include "/lib/lamp_list.glsl"

uniform sampler3D cg_glow_tex;
uniform usampler3D cg_lamps_tex;

// How far the volume is to be trusted at a place (blocks from the camera's block): it goes over into Minecraft's light
// towards its edge.
float colored_light_trust(vec3 p) {
    vec3 room = vec3(grid_size) * 0.5 - 2.0 - abs(p);
    return smoothstep(0.0, 12.0, min(room.x, min(room.y, room.z)));
}

// The light at a place (scene space) between the eight blocks round it, in a how far it is to be trusted;
// from_walls: how much of it the walls send back (0..1).
vec4 colored_light_at(vec3 scene_pos, out float from_walls) {
    from_walls = 0.0;
    vec3 p = scene_pos + cameraPositionFract;
    float trust = colored_light_trust(p);
    if (trust <= 0.0) {
        return vec4(0.0);
    }
    p -= 0.5;
    ivec3 base = ivec3(floor(p));
    vec3 f = p - vec3(base);
    vec4 v[8];
    for (int i = 0; i < 8; i++) {
        v[i] = texelFetch(cg_glow_tex, grid_slot(cameraPositionInt + base + ivec3(i & 1, (i >> 1) & 1, i >> 2)), 0);
    }
    // The block the place is nearest to counts, and those that light can get to from it without passing a corner: two
    // rooms that touch at an edge don't light each other.
    int home = (f.x > 0.5 ? 1 : 0) | (f.y > 0.5 ? 2 : 0) | (f.z > 0.5 ? 4 : 0);
    float open[8];
    open[home] = min(v[home].a, 1.0);
    float x = min(v[home ^ 1].a, 1.0);
    float y = min(v[home ^ 2].a, 1.0);
    float z = min(v[home ^ 4].a, 1.0);
    open[home ^ 1] = x;
    open[home ^ 2] = y;
    open[home ^ 4] = z;
    open[home ^ 3] = min(v[home ^ 3].a, 1.0) * max(x, y);
    open[home ^ 5] = min(v[home ^ 5].a, 1.0) * max(x, z);
    open[home ^ 6] = min(v[home ^ 6].a, 1.0) * max(y, z);
    open[home ^ 7] = min(v[home ^ 7].a, 1.0) * max(open[home ^ 3], max(open[home ^ 5], open[home ^ 6]));
    vec3 sum = vec3(0.0);
    float total = 0.0;
    for (int i = 0; i < 8; i++) {
        vec3 w = mix(1.0 - f, f, vec3(i & 1, (i >> 1) & 1, i >> 2));
        float share = w.x * w.y * w.z * open[i];
        sum += v[i].rgb * share;
        from_walls += (v[i].a - 1.0) * share;
        total += share;
    }
    if (total < 0.01) {
        return vec4(0.0);
    }
    from_walls /= total;
    return vec4(sum / total, trust);
}

// How a surface at a place lies to the lamps that light it (their words in the block there, each weighed by what it
// gives): 1 facing them, 0 with its back to them, about a half where no lamp's own light gets. in_front: a place in the
// block before the surface. What faces away as a whole gets no light on its relief either: a post under its lantern stays
// dark. For each of the light's colours, so a pillar between a blue lamp and a red one has a blue side and a red one.
// A block knows no more than four lamps, and from one to the next the weakest may give way to a fifth. So that no edge shows
// there, each of four counts only by what it gives more than the weakest, and what is left out lights every side by half.
vec3 facing_lamps(vec3 scene_pos, vec3 in_front, vec3 face, vec3 n) {
    vec3 p = scene_pos + cameraPositionFract;
    vec3 block = floor(in_front + cameraPositionFract);
    uvec4 lamps = texelFetch(cg_lamps_tex, grid_slot(cameraPositionInt + ivec3(block)), 0);
    float solid = dot(face, n) > 0.5 ? 0.0 : 2.0; // (a plant's normal is its mass's and has no such side)
    vec4 gives = vec4(0.0);
    vec4 sides = vec4(0.0);
    for (int k = 0; k < 4 && lamps[k] != 0u; k++) {
        vec3 to_lamp = vec3(lamp_offset(lamps[k])) + block + 0.5 - p;
        float far2 = max(dot(to_lamp, to_lamp), 0.01);
        gives[k] = sort_strength(lamp_sort_of(lamps[k])) * share_seen(lamp_share(lamps[k])) / (far2 + light_soft_core);
        float side = min(dot(n, to_lamp), 1.5 * dot(face, to_lamp) + solid * sqrt(far2)) / sqrt(far2);
        sides[k] = clamp((side + 0.1) / 1.1, 0.0, 1.0);
    }
    float left_out = 0.9 * min(min(gives.x, gives.y), min(gives.z, gives.w));
    gives -= left_out;
    vec3 faced = vec3(1e-3 + left_out);
    vec3 all = vec3(2e-3 + 2.0 * left_out);
    for (int k = 0; k < 4 && lamps[k] != 0u; k++) {
        vec3 color = lamp_hue(lamps[k]) * gives[k];
        faced += color * sides[k];
        all += color;
    }
    return faced / all;
}
#endif

// How bright the coloured light is laid down: 4 would be Vector's for a lamp in full view. A little less, for the walls'
// share of it is in here too, and shapes cast no shade in it.
const float lamps_level = 3.5;

// Minecraft's own block light (0..1) as a lamp would give it. It counts its way along the blocks' sides, never across, so a
// lamp it puts nine blocks off is six or seven away in most directions: with its own count, rooms are dark in their corners
// and pools of light outside too small.
// Nor does it say where the lamp is, but most hang or stand over the floor and under the ceiling, so what looks up gets
// more of it than what looks down.
vec3 lamp_by_level(float level, vec3 n) {
    vec4 torch = light_kind(0);
    float far = (1.0 - level) * 15.0 * 0.72 + 0.4;
    return torch.rgb * light_brightness(torch.a) * light_falloff(far, light_reach(torch.a)) * smoothstep(0.0, 0.2, level)
            * (n.y >= 0.0 ? 1.0 + 0.2 * n.y : 1.0 + 0.45 * n.y);
}

// The lamps' light on a surface, on the scale lib/lighting.glsl takes it (LightParts.block). face: the way its block's
// side looks, n: with its relief; level: Minecraft's block light there (0..1).
vec3 lamps_on(vec3 scene_pos, vec3 face, vec3 n, float level) {
    vec3 light = 4.0 * compress_light(lamp_by_level(level, n));
#if defined COLORED_LIGHT_HERE
    vec3 at = scene_pos + face * 0.6;
    float from_walls;
    vec4 colored = colored_light_at(at, from_walls);
    if (colored.a > 0.0) {
        // What comes from the lamps themselves falls by the way the surface faces them, what has been round the room
        // everywhere alike.
        vec3 relief = mix(facing_lamps(scene_pos, at, face, n), vec3(0.85), from_walls);
        light = mix(light, lamps_level * compress_light(colored.rgb * relief), colored.a);
    }
#endif
    return light;
}

vec3 lamps_on(vec3 scene_pos, vec3 n, float level) {
    return lamps_on(scene_pos, n, n, level);
}

// The lamps' light in the air at a place (scene space): linear, in their own colours, about 1 beside a lantern, 0 where
// there is no volume (every level but Ultra) and softly towards its edge. One filtered read.
vec3 lamps_in_air(vec3 scene_pos) {
#if defined COLORED_LIGHT_HERE
    vec3 p = scene_pos + cameraPositionFract;
    float trust = colored_light_trust(p);
    if (trust <= 0.0) {
        return vec3(0.0);
    }
    vec3 size = vec3(grid_size);
    vec3 slot = mod(p + vec3(grid_slot(cameraPositionInt)), size);
    // (Where the slots wrap round, the two sides aren't mixed.)
    slot = clamp(slot, vec3(0.5), size - 0.5);
    return textureLod(cg_glow_tex, slot / (size * vec3(2.0, 1.0, 1.0)), 0.0).rgb * trust;
#else
    return vec3(0.0);
#endif
}

#endif
