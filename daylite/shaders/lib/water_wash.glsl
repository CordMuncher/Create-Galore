// What a propeller's jet does to the water it blows on (the entries of lib/wash.glsl): under it the wind waves are
// pressed flat and the surface goes dull with ripples too fine to see, rings run out from the spot it hits, and a strong
// one tears a ring of spray loose where it turns outwards. And what a ship's screw does from below: a white, churned
// stream behind it, wider and fainter the further it goes and the deeper the screw turns.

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
    w.spray = max(w.spray, smoothstep(8.0, 18.0, flow) * (1.0 - smoothstep(1.1, 2.6, x)) * smoothstep(0.35, 0.7, torn + 0.1 * sin(ring)));
}

// A screw under water, the same way: deep is how far under the surface it turns.
void screw_on_water(vec3 q, vec3 way, float radius, float speed, float deep, float reach, float run, inout WaterWash w) {
    float along = dot(q, way);
    vec3 side = q - along * way;
    float wide = radius + 0.18 * max(along, 0.0) + 0.3;
    float strong = smoothstep(1.0, 12.0, speed) * smoothstep(-radius, radius, along) * (1.0 - smoothstep(0.25, 1.0, along / reach))
            * sqr(max(1.0 - dot(side.xz, side.xz) / sqr(1.7 * wide), 0.0)) * (1.0 - smoothstep(0.5, 2.5, deep - radius));
    if (strong <= 0.0) {
        return;
    }
    // Boils that come up and go astern: run is how far the stream has, in 8 blocks (the noise repeats there).
    vec4 boil = textureLod(cg_cloud_noise, vec3(along - run, frameTimeCounter * 2.0, dot(q.xz, vec2(-way.z, way.x))) / 8.0, 0.0);
    w.slope += (boil.ra - 0.5) * 0.5 * strong;
    w.press = max(w.press, 0.7 * strong);
    w.spray = max(w.spray, (1.0 - smoothstep(0.25, 0.75, boil.a - 0.45 * strong + 0.15)) * smoothstep(0.05, 0.6, strong) * 0.85);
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
        if (kind < 0.5 || kind > 1.5 && kind < 3.5) {
            continue;
        }
        vec3 q = at - uintBitsToFloat(uvec3(wash_word(e), wash_word(e + 1), wash_word(e + 2)));
        vec2 w4 = unpackHalf2x16(wash_word(e + 4));
        vec2 w5 = unpackHalf2x16(wash_word(e + 5));
        vec3 way = vec3(unpackHalf2x16(wash_word(e + 3)), w4.x);
        vec2 w6 = unpackHalf2x16(wash_word(e + 6));
        if (kind < 1.5) {
            jet_on_water(q, way, w4.y, w5.x, w5.y, w6.x, w);
        } else {
            screw_on_water(q, way, w4.y, w5.x, unpackHalf2x16(wash_word(e + 7)).x, w6.x, w6.y, w);
        }
    }
    float near = wash_near(scene_pos);
    w.slope *= near;
    w.press *= near;
    w.spray *= near;
    return w;
}

#endif
