// The lamps a block knows of (program/colored_light.csh): up to four, the ones that light it most, a word each in
// cg_lamps_img. A word holds
// - bits 0..17: where the lamp is, from this block, +32 on each axis (6 bits each; never 0);
// - bits 18..25: how much of the lamp's light finds its way here (0..255);
// - bits 26..28: the coloured glass it came through last (glass_tint; 0 none);
// - bits 29..31: what sort of lamp it is (lamp_sort), to tell a soul torch from the torch beside it.

#if !defined LIB_LAMP_LIST
#define LIB_LAMP_LIST

#include "/lib/settings.glsl"
#include "/lib/common.glsl"
#include "/lib/blocks.glsl"
#include "/lib/world.glsl"

#define SORT_WARM 0u
#define SORT_WEAK 1u
#define SORT_BLUE 2u
#define SORT_GREEN 3u
#define SORT_PURPLE 4u
#define SORT_RED 5u
#define SORT_WHITE 6u
#define SORT_LAVA 7u

ivec3 lamp_offset(uint word) {
    return ivec3(uvec3(word, word >> 6u, word >> 12u) & 63u) - 32;
}

uint lamp_word(ivec3 offset, uint share, uint tint, uint kind) {
    uvec3 o = uvec3(offset + 32);
    return o.x | (o.y << 6u) | (o.z << 12u) | (share << 18u) | (tint << 26u) | (kind << 29u);
}

uint lamp_share(uint word) {
    return (word >> 18u) & 255u;
}

// The share as light is laid down by it. Going from block to block smears it: under a beam or beside a corner a good part
// is missing where the lamp is in full view, and a little gets far behind a wall. So much of it counts as more, and little
// of it as less.
float share_seen(uint share) {
    return smoothstep(0.0, 1.0, float(share) / 255.0);
}

uint lamp_tint(uint word) {
    return (word >> 26u) & 7u;
}

uint lamp_sort_of(uint word) {
    return word >> 29u;
}

// A block's own light, from its palette words: colour (a kind's own, else its texture's) and level (0..31; 0 for a block
// that gives none).
vec4 lamp_of(uint entry, uint facts) {
    int kind = int(facts & 0xffffu) - BLOCK_LIGHT;
    bool listed = kind >= 0 && kind < LIGHT_KINDS;
    float level = float((facts >> 16u) & 15u);
    if (entry == 0u || (!listed && level <= 0.0)) {
        return vec4(0.0);
    }
    vec4 lamp = listed ? light_kind(kind) : vec4(-1.0, 0.0, 0.0, 0.0);
    if (lamp.r < 0.0) {
        uint c = palette_word(entry, 2u);
        lamp.rgb = light_color_from_texture(srgb_to_linear(vec3(uvec3(c, c >> 8u, c >> 16u) & 255u) / 255.0));
    }
    lamp.a = lamp.a > 0.0 ? lamp.a : unlisted_light_level(level);
    return lamp;
}

uint lamp_sort(vec4 lamp, uint facts) {
    if (int(facts & 0xffffu) == BLOCK_LIGHT + KIND_LAVA) {
        return SORT_LAVA;
    }
    if (lamp.a < 13.0) {
        return SORT_WEAK;
    }
    vec3 c = lamp.rgb / max(max3(lamp.rgb), 1e-4);
    if (min3(c) > 0.7) {
        return SORT_WHITE;
    }
    return c.r >= c.g && c.r >= c.b ? (c.b > 0.6 ? SORT_PURPLE : c.g < 0.25 ? SORT_RED : SORT_WARM)
         : c.g > c.b ? SORT_GREEN : c.r > c.g ? SORT_PURPLE : SORT_BLUE;
}

// About how strong a sort of lamp is, to weigh lamps against each other without looking each of them up.
float sort_strength(uint kind) {
    return kind == SORT_WEAK ? 0.25 : kind == SORT_RED ? 0.6 : kind == SORT_LAVA ? 1.4 : 1.0;
}

// The colours of glass, as few as fit: a pane takes the nearest (0: clear). What passes is less than all of it, or a
// lamp behind red glass would light a room as brightly as one in it.
const vec3 glass_colors[8] = vec3[](vec3(1.0), vec3(1.0, 0.12, 0.08), vec3(1.0, 0.5, 0.1), vec3(0.45, 1.0, 0.2),
        vec3(0.12, 0.8, 1.0), vec3(0.14, 0.25, 1.0), vec3(0.8, 0.2, 1.0), vec3(0.3));

uint glass_tint(uint entry) {
    uint w = palette_word(entry, 1u);
    vec3 c = srgb_to_linear(vec3(uvec3(w, w >> 8u, w >> 16u) & 255u) / 255.0);
    float top = max3(c);
    if (top - min3(c) < 0.35 * top) {
        return top < 0.12 ? 7u : 0u;
    }
    c /= top;
    uint best = 1u;
    float least = 1e9;
    for (uint i = 1u; i < 7u; i++) {
        vec3 off = c - glass_colors[i];
        float d = dot(off, off);
        if (d < least) {
            least = d;
            best = i;
        }
    }
    return best;
}

// About the colour of a sort of lamp, to tell which of a place's lamps a surface shows without looking each of them up.
const vec3 sort_hues[8] = vec3[](vec3(1.0, 0.5, 0.2), vec3(0.9, 0.85, 0.9), vec3(0.04, 0.72, 1.0), vec3(0.6, 1.0, 0.3),
        vec3(0.8, 0.25, 1.0), vec3(1.0, 0.05, 0.05), vec3(1.0, 0.85, 0.7), vec3(1.0, 0.5, 0.16));

vec3 lamp_hue(uint word) {
    return sort_hues[lamp_sort_of(word)] * glass_colors[lamp_tint(word)];
}

// The light of a place's lamps together. sum: all of it; strongest: the same, each lamp weighed by its own strength twice.
// Lamps of different colours add up to white, and in a white room that is all there would be. So the strongest at a place
// gives it its colour, as a painter would have it, and they mix where they are alike. How bright it is stays the same.
// And the eye, which takes amber for white where all the light is amber, sees it as the orange it is beside other
// colours: a warm lamp's hue is deepened by as much as the lamps here differ in theirs, and not at all among its like.
vec3 lamps_together(vec3 sum, vec3 strongest) {
    float bright = max3(sum);
    vec3 hue = strongest / max(max3(strongest), 1e-12);
    vec3 off = abs(sum / max(bright, 1e-12) - hue);
    float warm = clamp(2.0 * (min(hue.r, 2.0 * hue.g) - hue.b), 0.0, 1.0);
    hue = pow(max(hue, 1e-4), vec3(1.0 + warm * min(5.0 * max(max3(off) - 0.08, 0.0), 1.1)));
    return hue * bright;
}

#endif
