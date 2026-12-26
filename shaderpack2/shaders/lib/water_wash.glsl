// What a propeller's jet does to the water it blows on (the entries of lib/wash.glsl): under it the wind waves are
// pressed flat and the surface goes dull with ripples too fine to see, rings run out from the spot it hits, and a strong
// one tears a ring of spray loose where it turns outwards.

#if !defined LIB_WATER_WASH
#define LIB_WATER_WASH

#include "/lib/wash.glsl"
#include "/lib/wind.glsl"

struct WaterWash {
    vec2 slope;  // the rings' own slope (d height / dx, dz)
    float press; // how flat the wind's waves are pressed, and how dull the water is (0..1)
    float spray; // how much of it is white (0..1)
};

// One jet: q the spot on the water from the propeller's middle; the rest as lib/wash.glsl's wash_jet has it.
void jet_on_water(vec3 q, vec3 way, float radius, float speed, float hit, float reach, inout WaterWash w) {
    float into = max(-way.y, 0.0) * (1.0 - smoothstep(0.5, 1.0, hit / reach));
    vec3 from_spot = q - way * hit;
    if (into <= 0.0 || abs(from_spot.y) > 2.0) {
        return;
    }
    float wide = radius + jet_widens * hit;
    float far = length(from_spot.xz);
    float ring_reach = min(5.0 * wide + 3.0, 26.0);
    float edge = 1.0 - smoothstep(0.35, 1.0, far / ring_reach);
    if (edge <= 0.0) {
        return;
    }
    // How fast the air runs out over the water here (blocks a second).
    float x = far / wide;
    float flow = speed * radius / wide * into * 2.0 * x / (1.0 + x * x) * edge;
    vec2 dir = from_spot.xz / max(far, 1e-3);
    // The rings: a step apart, never quite round, strong here and torn off there, as the air comes down in puffs.
    vec2 local = from_spot.xz;
    vec4 puffs = textureLod(cg_cloud_noise, vec3(local * 0.045, frameTimeCounter * 150.0 / 3600.0).xzy, 0.0);
    float bent = far + 2.0 * puffs.a;
    float spacing = 0.8 + 0.1 * wide;
    float ring = TAU * (bent / spacing - frameTimeCounter * 2.5);
    float blown = smoothstep(0.5, 9.0, flow);
    w.slope += dir * cos(ring) * 0.3 * blown * edge * smoothstep(0.25, 0.7, puffs.r);
    w.press = max(w.press, blown);
    float torn = textureLod(cg_cloud_noise, vec3(local * 0.09, frameTimeCounter * 900.0 / 3600.0).xzy, 0.0).a;
    w.spray = max(w.spray, smoothstep(8.0, 18.0, flow) * smoothstep(2.6, 1.1, x) * smoothstep(0.35, 0.7, torn + 0.1 * sin(ring)));
}

WaterWash wash_on_water(vec3 scene_pos) {
    WaterWash w;
    w.slope = vec2(0.0);
    w.press = 0.0;
    w.spray = 0.0;
    uint left = wash_mask(scene_pos) & wash_air;
    if (left == 0u || wash_word(0) != wash_mark) {
        return w;
    }
    ivec3 from = ivec3(wash_word(1), wash_word(2), wash_word(3));
    vec3 at = vec3(cameraPositionInt - from) + cameraPositionFract + scene_pos;
    while (left != 0u) {
        int e = wash_now + findLSB(left) * 8;
        left &= left - 1u;
        float kind = unpackHalf2x16(wash_word(e + 7)).y;
        if (kind < 0.5 || kind > 1.5) {
            continue;
        }
        vec3 q = at - uintBitsToFloat(uvec3(wash_word(e), wash_word(e + 1), wash_word(e + 2)));
        vec2 w4 = unpackHalf2x16(wash_word(e + 4));
        vec2 w5 = unpackHalf2x16(wash_word(e + 5));
        jet_on_water(q, vec3(unpackHalf2x16(wash_word(e + 3)), w4.x), w4.y, w5.x, w5.y,
                     unpackHalf2x16(wash_word(e + 6)).x, w);
    }
    return w;
}

#endif
