// The soft halo a lamp has in the air round it: the light the air sends towards you on its way past the lamp, worked out
// exactly for each look (no steps, no noise), so it holds as still as the lamp does. It belongs to the world: it shrinks with
// distance, a wall in front cuts it off, and it stands before what is behind it. The lamps are the sixteen of
// lib/near_lamps.glsl, so there are halos where there is coloured light (Ultra); on the levels below it, and further off, a
// lamp's glow is the bloom's (program/bloom.csh).

#if !defined LIB_LAMP_AIR
#define LIB_LAMP_AIR

#include "/lib/settings.glsl"

#if defined COLORED_LIGHT

#include "/lib/common.glsl"
#include "/lib/near_lamps.glsl"

// atan(x) + x / (1 + x^2) for the sine s = x / sqrt(1 + x^2): its series, the last term set so the ends are exact
// (never more than 0.007 off).
float halo_sum(float s) {
    float s2 = s * s;
    return s * (2.0 - s2 * (1.0 / 3.0 + s2 * (0.05 + 0.04587 * s2)));
}

// The light lamps leave in the air along a look (dir, scene space) up to reach blocks. For a lamp h blocks off the look the
// air's glow, falling with the fourth power of the distance outside a bright heart, adds up to a closed form.
// least: how wide, against its distance from the look, a lamp's heart must be to count (0.05: the rest is under a ten
// thousandth of the heart). It is taken off all of the halo, so none ends at an edge.
vec3 lamp_halos(vec3 dir, float reach, float least) {
    vec3 sum = vec3(0.0);
    vec3 lamp;
    for (int i = 0; i < near_lamps && near_lamp_place(i, lamp); i++) {
        float along = dot(lamp, dir);
        vec3 off = lamp - dir * along;
        // The heart is wider further off, so a lamp down the street still has one you can see.
        float heart = 0.8 + 0.018 * length(lamp);
        float inv = inversesqrt(dot(off, off) + heart * heart);
        float thin = heart * inv;
        if (thin <= least) {
            continue;
        }
        vec2 ends = vec2(-along, reach - along) * inv;
        ends *= inversesqrt(1.0 + ends * ends);
        sum += near_lamp_light(i) * ((halo_sum(ends.y) - halo_sum(ends.x)) * (thin * thin * thin - least * least * least) / PI);
    }
    return sum;
}

#endif

#endif
