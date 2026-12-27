// The shade under people and animals where no shadow map draws one (Low, and the Nether): a soft round spot at their feet,
// from the Bridge's list of who stands near you, the same one the grass parts for (lib/wash.glsl). Minecraft's own black
// discs don't come into it (program/gbuffers.fsh leaves them out: the G-buffer can't lay a half-clear thing over the ground).

#if !defined LIB_BODY_SHADE
#define LIB_BODY_SHADE

#include "/lib/wash.glsl"

// How much of the light a body takes from a spot (0..1). face: the way the ground looks there.
float body_shade(vec3 scene, vec3 face) {
    if (face.y < 0.5 || max3(abs(scene)) > 28.0) {
        return 0.0;
    }
    uint left = wash_mask(scene) & wash_bodies;
    if (left == 0u || wash_word(0) != wash_mark) {
        return 0.0;
    }
    ivec3 from = ivec3(wash_word(1), wash_word(2), wash_word(3));
    vec3 at = vec3(cameraPositionInt - from) + cameraPositionFract + scene;
    float open = 1.0;
    while (left != 0u) {
        int e = wash_now + findLSB(left) * 8;
        left &= left - 1u;
        if (abs(unpackHalf2x16(wash_word(e + 7)).y - 3.0) > 0.5) {
            continue;
        }
        vec3 q = at - uintBitsToFloat(uvec3(wash_word(e), wash_word(e + 1), wash_word(e + 2)));
        float radius = unpackHalf2x16(wash_word(e + 3)).x;
        float counts = unpackHalf2x16(wash_word(e + 4)).x;
        // Under the feet, fainter the higher they are over it.
        float under = (1.0 - smoothstep(0.0, 2.5, -q.y)) * (1.0 - smoothstep(0.1, 0.4, q.y));
        open *= 1.0 - counts * under * (1.0 - smoothstep(0.5 * radius, radius + 0.5, length(q.xz)));
    }
    return (1.0 - open) * (1.0 - smoothstep(18.0, 26.0, length(scene)));
}

#endif
