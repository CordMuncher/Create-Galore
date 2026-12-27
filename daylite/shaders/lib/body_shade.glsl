// The shade people and animals cast where the shadow map holds none of them: everywhere on Low (which has no map), and past
// entityShadowDistanceMul of its reach on the other levels, which on Medium is all of them but you. The game draws every
// mob a second time for the map, which costs the processor, not the card; this costs the processor nothing. Each body is
// an upright cylinder that the sun's light has to get past, from the Bridge's list of the 16 nearest within 28 blocks, the
// same the grass parts for (lib/wash.glsl). Minecraft's own black discs don't come into it (program/gbuffers.fsh leaves
// them out: the G-buffer can't lay a half-clear thing over the ground).

#if !defined LIB_BODY_SHADE
#define LIB_BODY_SHADE

#include "/lib/settings.glsl"
#include "/lib/view.glsl"
#include "/lib/wash.glsl"

// From how far off (blocks, along the axes) the map holds none.
#if !defined SHADOW_MAP || !defined SHADOW_MOBS
const float bodies_from = 0.0;
#else
const float bodies_from = shadowDistance * entityShadowDistanceMul;
#endif
#if defined SHADOW_MAP
uniform vec3 relativeEyePosition; // from your eyes to the camera: the map always holds you
#endif

// How long a body's shade gets (blocks along the ground). A body is marked in the list's columns up to 1.2 blocks from its
// side, so the look towards the sun asks them in steps of twice that.
const float body_shade_length = 3.6;

// How much of the light a body takes from a spot (0..1). x: of the sun's, y: of what comes from all round, at its feet.
vec2 body_shade(vec3 scene, vec3 face, vec3 l) {
    if (bodies_from >= 27.0 || max3(abs(scene)) > 28.0) {
        return vec2(0.0);
    }
    float flat_l = max(length(l.xz), 1e-3);
    vec3 step_l = vec3(l.x, 0.0, l.z) / flat_l * 2.4;
    uint left = (wash_mask(scene) | wash_mask(scene + step_l)) & wash_bodies;
    if (left == 0u || wash_word(0) != wash_mark) {
        return vec2(0.0);
    }
    ivec3 from = ivec3(wash_word(1), wash_word(2), wash_word(3));
    vec3 camera = vec3(cameraPositionInt - from) + cameraPositionFract;
    vec3 at = camera + scene;
    float rise = max(l.y, 0.05);
    vec2 open = vec2(1.0);
    while (left != 0u) {
        int e = wash_now + findLSB(left) * 8;
        left &= left - 1u;
        if (abs(unpackHalf2x16(wash_word(e + 7)).y - 3.0) > 0.5) {
            continue;
        }
        vec3 body = uintBitsToFloat(uvec3(wash_word(e), wash_word(e + 1), wash_word(e + 2)));
        vec2 size = unpackHalf2x16(wash_word(e + 3)); // its radius, its height
        float counts = unpackHalf2x16(wash_word(e + 4)).x;
        vec3 off = body - camera;
#if defined SHADOW_MAP
        if (distance(off.xz, -relativeEyePosition.xz) < 0.1 && abs(off.y + relativeEyePosition.y + 1.0) < 1.0) {
            continue;
        }
        counts *= bodies_from > 0.0 ? smoothstep(bodies_from - 3.0, bodies_from, max3(abs(off))) : 1.0;
#endif
        counts *= 1.0 - smoothstep(20.0, 27.0, length(off.xz));
        vec3 q = at - body;
        // Where the light's way to the spot comes nearest to the body's middle line, between its feet and its head.
        float t = clamp(-dot(q.xz, l.xz) / (flat_l * flat_l), max(-q.y / rise, 0.0), max((size.y - q.y) / rise, 0.0));
        float past = length(q.xz + l.xz * t);
        float soft = 0.08 + 0.07 * t;
        float shade = (1.0 - smoothstep(1.15 * size.x - soft, 1.15 * size.x + soft, past))
                   * (1.0 - smoothstep(0.6 * body_shade_length, body_shade_length, t * flat_l));
        open.x *= 1.0 - counts * shade;
        // Under the feet, fainter the higher they are over it.
        float under = face.y > 0.5 ? (1.0 - smoothstep(0.0, 1.5, -q.y)) * (1.0 - smoothstep(0.1, 0.4, q.y)) : 0.0;
        open.y *= 1.0 - counts * under * (1.0 - smoothstep(0.5 * size.x, size.x + 0.5, length(q.xz)));
    }
    return 1.0 - open;
}

#endif
