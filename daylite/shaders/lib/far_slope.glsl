// Far land painted as slopes. A hillside in the distance is a staircase of blocks, each step's front lit by the sun or
// not, and too small for a pixel: a lace of gold and blue dots that crawls as you fly. From six chunks on, and all of it
// from thirteen, the light sees the slope the steps make up, from the far heights (lib/far_shadow.glsl): broad quiet
// planes of light and shade, and nothing in them smaller than a pixel. Cliffs keep their light, since there the slope is
// the cliff. Where no height is known, beyond the heights' window or before they have come, the steps' fronts only lean
// far back, which leaves little of the lace.
// Trees and houses keep their own faces (their heights stand out of the land's).

#if !defined LIB_FAR_SLOPE
#define LIB_FAR_SLOPE

#include "/lib/settings.glsl"
#include "/lib/common.glsl"
#include "/lib/view.glsl"

#if !defined CG_PALETTE_TEX
#define CG_PALETTE_TEX
uniform usampler2D cg_palette_tex;
#endif

const float far_slope_from = 96.0;  // blocks from the eye: from here ...
const float far_slope_full = 208.0; // ... to here the slope takes over

// The far heights' cell: its ground's top, or below -4000 where nothing is known (the word: program/far_shadow.csh).
float slope_cell(ivec2 cell) {
    int i = (cell.y & 511) * 512 + (cell.x & 511);
    uint w = texelFetch(cg_palette_tex, ivec2(i & 4095, 816 + (i >> 12)), 0).r;
    uint place = uint((cell.x >> 9) & 15) | (uint((cell.y >> 9) & 15) << 4u);
    return (w & 0x80000000u) == 0u || ((w >> 16u) & 255u) != place ? -9999.0 : float(w & 0xffffu) - 4096.0;
}

// The way the land leans at a place (scene space, y up) in place of the face's own normal n.
vec3 far_slope(vec3 scene_pos, vec3 n) {
#if defined SUNLIGHT
    float w = smoothstep(far_slope_from, far_slope_full, length(scene_pos));
    if (w <= 0.0) {
        return n;
    }
    vec3 leant = n.y < -0.5 ? n : normalize(mix(n, vec3(0.0, 1.0, 0.0), 0.9 * w));
    vec2 at = (vec2(cameraPositionInt.xz & 3) + cameraPositionFract.xz + scene_pos.xz) / 4.0 - 0.5;
    ivec2 base = ivec2(floor(at));
    vec2 f = at - vec2(base);
    base += cameraPositionInt.xz >> 2;
    // The heights end some 1000 blocks off (their window: lib/far_shadow.glsl): the slope gives way to the leant steps
    // over its last 128 blocks, or the hills would change their light on a line there, and the line would jump as you fly.
    vec2 inside = vec2(base - (((cameraPositionInt.xz >> 2) - 256 >> 4) << 4)) + f;
    inside = min(inside, 511.0 - inside);
    float known = smoothstep(2.0, 32.0, min(inside.x, inside.y));
    if (known <= 0.0) {
        return leant;
    }
    // The plane that lies closest to the heights of the 4 x 4 cells round it, the nearer ones counting more and the
    // furthest not at all, so it turns smoothly from place to place.
    float count = 0.0;
    float height = 0.0;
    vec2 middle = vec2(0.0);
    vec2 spread = vec2(0.0);
    vec2 rise = vec2(0.0);
    for (int i = 0; i < 16; i++) {
        ivec2 o = ivec2(i & 3, i >> 2) - 1;
        float h = slope_cell(base + o);
        if (h < -4000.0) {
            return leant;
        }
        vec2 d = vec2(o) - f;
        vec2 k = max(1.0 - d * d * 0.25, 0.0);
        float c = k.x * k.x * k.y * k.y;
        count += c;
        height += c * h;
        middle += c * d;
        spread += c * d * d;
        rise += c * d * h;
    }
    height /= count;
    middle /= count;
    vec2 lean = (rise / count - middle * height) / max(spread / count - middle * middle, 1e-3);
    // Only what lies on that plane is the land: not the ground under a wood (the heights are the crowns'), nor a ship
    // or a tower over it.
    float off = abs(height - dot(lean, middle) - (scene_pos.y + cameraPosition.y));
    w *= 1.0 - smoothstep(3.0, 7.0, off - length(lean));
    return normalize(mix(leant, normalize(mix(n, normalize(vec3(-lean.x, 4.0, -lean.y)), 0.97 * w)), known));
#else
    return n;
#endif
}

#endif
