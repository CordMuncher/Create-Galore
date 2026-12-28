// The light on what you hold (your arm, the item in it): soft, from all round where you stand, with nothing cast on
// it. It fills a good part of the screen, moves with every step and swing and turns under the light as you look
// around, so anything worked out pixel by pixel on it (traced lamp light, the shadow map's edges) swims, flickers and
// fizzes, and frame generation smears what is left. So every point of it takes the same light, that of the air at your
// eyes, by the way it faces and nothing else:
// - the block light and the bounce light of the per-block tables round your eyes, and the open sky's by Minecraft's
//   own level, which change smoothly as you walk;
// - a held light's own glow, the same on all of it;
// - the sun's, wrapped softly round it, by how much of the sun reaches you (g_hand_sun: a few looks round your head,
//   eased over a quarter of a second, worked out once a frame in program/deferred_light.fsh). So it is bright in the
//   sun and dims as you step into the shade, all of it together, without an edge crossing it.
// No highlights: they would slide over it with every sway.

#if !defined LIB_HAND_LIGHT
#define LIB_HAND_LIGHT

#include "/lib/lighting.glsl"
#include "/lib/eyes.glsl"
#include "/lib/voxel_sample.glsl"
#include "/lib/movers.glsl"

#ifdef HAND_LIGHT
uniform int heldItemId;  // item.properties: a light's number, as in block.properties
uniform int heldItemId2;
uniform int heldBlockLightValue;
uniform int heldBlockLightValue2;

// A held light's glow on the hands (display space, as vanilla_block_light's).
vec3 held_glow(int item, int level) {
    if (level <= 0) {
        return vec3(0.0);
    }
    vec4 kind = held_light(item, float(level));
    vec3 hue = kind.rgb / max(max3(kind.rgb), 1e-3);
    return hue * max3(vanilla_block_light(clamp(kind.a / 15.0, 0.0, 1.0) * 0.8));
}
#endif

// n: the way the point faces (world space); levels: Minecraft's block and sky light on it (0..1); glow: its own light.
vec3 hand_light(vec3 n, vec2 levels, float glow) {
    // The tables half at your eyes, half a little way out to where the point faces.
    vec3 at = vox_pos(vec3(0.0));
    vec3 out_there = at + n * 0.9;
    float fade = box_fade(at);
    vec4 block = vec4(0.0);
    vec4 gi = vec4(0.0);
    if (fade > 0.0) {
        vec4 a = sample_block_table(cg_blk_tex, at);
        vec4 b = sample_block_table(cg_blk_tex, out_there);
        block = vec4((a.rgb * a.a + b.rgb * b.a) / max(a.a + b.a, 1e-3), clamp(a.a + b.a, 0.0, 1.0));
        a = sample_block_table(cg_gi_tex, at);
        b = sample_block_table(cg_gi_tex, out_there);
        gi = vec4((a.rgb * a.a + b.rgb * b.a) / max(a.a + b.a, 1e-3), clamp(a.a + b.a, 0.0, 1.0));
    }
    LightParts parts;
    parts.block = mix(vanilla_block_light(levels.x), block.rgb * 4.0, fade * block.a);
    if (levels.x > 0.0) {
        // A ship's own lamps, held back further: in a dim cabin a whole arm all in one warm tone sticks out.
        parts.block = max(parts.block, vanilla_block_light(levels.x) * (0.6 * aboard_share * on_board(vec3(0.0))));
    }
#ifdef HAND_LIGHT
    parts.block = max(parts.block, max(held_glow(heldItemId, heldBlockLightValue),
                                       held_glow(heldItemId2, heldBlockLightValue2)));
#endif
    if (glow > 0.0) {
        parts.block = max(parts.block, vanilla_block_light(levels.x));
    }
    vec3 open_sky = sky_light_on(n) * vanilla_sky_share(levels.y);
#ifdef GI
    parts.sky = mix(open_sky, max(gi.rgb * GI_STRENGTH, open_sky), fade * gi.a);
#else
    parts.sky = open_sky;
#endif
    parts.minimum = minimum_light(levels.y) + night_vision_light();
    parts.sun = vec3(0.0);
#if defined SUNLIGHT || defined WORLD_END
    parts.sun = g_light_color.rgb * g_hand_sun.rgb * (0.3 + 0.5 * max(dot(n, g_light_dir.xyz), 0.0));
#endif
    parts.shade = side_shade(n);
    parts.glow = glow * 4.0;
    return mix_light(parts);
}

#endif
