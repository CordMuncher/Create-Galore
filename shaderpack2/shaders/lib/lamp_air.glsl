// The soft halo a lamp has in the air round it: the light the air sends towards you on its way past the lamp, worked
// out exactly for each look (no steps, no noise), so it holds as still as the lamp does. It belongs to the world: it
// shrinks with distance, a wall in front cuts it off, and it stands before what is behind it.
//
// program/lamps.csh picks the lamps that count from where you stand (at most halo_lamps) and leaves them in the
// frame's values after the ones of lib/globals.glsl, two texels each:
// - the lamp's place (scene space) and how wide its halo's bright heart is (blocks; 0 ends the list);
// - its light in the air: its colour times how much of the lamp you can see.
// Lamps past the edge of the block copy glow through the bloom alone (program/bloom.csh).

#if !defined LIB_LAMP_AIR
#define LIB_LAMP_AIR

#include "/lib/globals.glsl"

const int halo_lamps = 16;

// How wide the bright heart of a halo is (blocks), for a lamp dist blocks off: wider further off, so a lamp down the
// street still has one you can see.
float halo_core(float dist) {
    return 0.8 + 0.018 * dist;
}

#if !defined WRITE_HALOS && !defined WRITE_GLOBALS
// atan(x) + x / (1 + x^2) for the sine s = x / sqrt(1 + x^2): its series, the last term set so the ends are exact
// (never more than 0.007 off).
float halo_sum(float s) {
    float s2 = s * s;
    return s * (2.0 - s2 * (1.0 / 3.0 + s2 * (0.05 + 0.04587 * s2)));
}

// The light lamps leave in the air along a look (dir, scene space) up to reach blocks. For a lamp h blocks off the look
// the air's glow, falling with the fourth power of the distance outside the heart, adds up to a closed form.
// least: how wide, against its distance from the look, a lamp's heart must be to count (0.05: the rest is under a ten
// thousandth of the heart). It is taken off all of the halo, so none ends at an edge.
vec3 lamp_halos(vec3 dir, float reach, float least) {
    vec3 sum = vec3(0.0);
    for (int i = 0; i < halo_lamps; i++) {
        vec4 lamp = GLOBAL(GLOBALS_FRAME + 2 * i);
        if (lamp.w <= 0.0) {
            break;
        }
        float along = dot(lamp.xyz, dir);
        vec3 off = lamp.xyz - dir * along;
        float inv = inversesqrt(dot(off, off) + lamp.w * lamp.w);
        float thin = lamp.w * inv;
        if (thin <= least) {
            continue;
        }
        vec2 ends = vec2(-along, reach - along) * inv;
        float lit = halo_sum(ends.y * inversesqrt(1.0 + ends.y * ends.y)) - halo_sum(ends.x * inversesqrt(1.0 + ends.x * ends.x));
        sum += GLOBAL(GLOBALS_FRAME + 2 * i + 1).rgb * (lit * (thin * thin * thin - least * least * least) / PI);
    }
    return sum;
}

// The same lamps' paths of light on water: each one's reflection, drawn out towards you by the waves, worked out from
// how the waves' slopes are spread (n: the surface's normal with the waves a pixel shows; rough: the slope variance of
// the rest) instead of by chance rays, which would only find so small a thing now and then and sparkle. fresnel: how
// much the surface mirrors there. scene: the point on the water; to_eye: from it towards your eye.
vec3 lamp_paths(vec3 scene, vec3 to_eye, vec3 n, float rough, float fresnel) {
    vec3 sum = vec3(0.0);
    vec2 slope = n.xz / max(n.y, 0.1);
    float spread = rough + 0.004;
    for (int i = 0; i < halo_lamps; i++) {
        vec4 lamp = GLOBAL(GLOBALS_FRAME + 2 * i);
        if (lamp.w <= 0.0) {
            break;
        }
        vec3 to = lamp.xyz - scene;
        float d2 = dot(to, to);
        if (to.y <= 0.0) {
            continue;
        }
        vec3 h = normalize(to * inversesqrt(d2) + to_eye); // the tilt that mirrors the lamp to you
        vec2 off = h.xz / max(h.y, 1e-3) - slope;
        float share = exp(-dot(off, off) / spread) / (PI * spread);
        float light = 30.0 / (d2 + 30.0) * share / (4.0 * max(dot(n, to_eye), 0.05) * sqr(sqr(max(h.y, 0.1))));
        // Never brighter than the lamp's own mirror image. In a deeper, yellower version of its colour: the water's
        // blue is under it, which would else turn amber to pink.
        vec3 color = GLOBAL(GLOBALS_FRAME + 2 * i + 1).rgb;
        color *= color / max(max3(color), 1e-4) * vec3(1.0, 1.35, 0.4);
        sum += color * (1.0 - exp(-light));
    }
    // From afar, where water mirrors the most and a whole row of lamps falls into one spot, it stays under their own
    // brightness.
    sum *= 2.0 * fresnel;
    return sum / (1.0 + 1.2 * max3(sum));
}
#endif

#endif
