// The soft halo a lamp has in the air round it: the light the air sends towards you on its way past the lamp, worked
// out exactly for each look (no steps, no noise), so it holds as still as the lamp does. It belongs to the world: it
// shrinks with distance, a wall in front cuts it off, and it stands before what is behind it.
//
// program/lamps.csh picks the lamps that count from where you stand (at most halo_lamps) and leaves them in the
// frame's values after the ones of lib/globals.glsl, two texels each:
// - the lamp's place (scene space) and how wide its halo's bright heart is (blocks; 0 ends the list);
// - its light in the air: its colour times how much of the lamp you can see.
// Lamps further off than halo_far glow through the bloom alone (program/bloom.csh).

#if !defined LIB_LAMP_AIR
#define LIB_LAMP_AIR

#include "/lib/globals.glsl"

const int halo_lamps = 16;
const float halo_far = 44.0;

// How wide the bright heart of a halo is (blocks), for a lamp dist blocks off: wider further off, so a lamp down the
// street still has one you can see.
float halo_core(float dist) {
    return 0.8 + 0.03 * dist;
}

#if !defined WRITE_HALOS && !defined WRITE_GLOBALS
// The light lamps leave in the air along a look (dir, scene space) up to reach blocks. For a lamp h blocks off the look
// the air's glow, falling with the fourth power of the distance outside the heart, adds up to a closed form.
vec3 lamp_halos(vec3 dir, float reach) {
    vec3 sum = vec3(0.0);
    for (int i = 0; i < halo_lamps; i++) {
        vec4 lamp = GLOBAL(GLOBALS_FRAME + 2 * i);
        if (lamp.w <= 0.0) {
            break;
        }
        float along = dot(lamp.xyz, dir);
        vec3 off = lamp.xyz - dir * along;
        float inv = inversesqrt(dot(off, off) + lamp.w * lamp.w);
        float x0 = -along * inv;
        float x1 = (reach - along) * inv;
        float lit = atan(x1) - atan(x0) + x1 / (1.0 + x1 * x1) - x0 / (1.0 + x0 * x0);
        float thin = lamp.w * inv;
        sum += GLOBAL(GLOBALS_FRAME + 2 * i + 1).rgb * (lit * thin * thin * thin / PI);
    }
    return sum;
}
#endif

#endif
