// The air your machines push about: propellers, rotors and hulls, and who walks through the grass, from the Bridge (none
// yet: nothing blows and nobody parts it).

#if !defined LIB_WASH
#define LIB_WASH

#include "/lib/common.glsl"

// The push of the air at a place, in blocks a second (scene space, from the camera). It adds to the wind.
vec3 wash_at(vec3 scene_pos) {
    return vec3(0.0);
}

// The same a frame ago, for motion vectors.
vec3 wash_before(vec3 scene_pos) {
    return vec3(0.0);
}

// People and animals parting the grass: x and z which way it is pushed (0..1), y how far it is trodden down (0..1).
vec3 crowd_at(vec3 scene_pos) {
    return vec3(0.0);
}

vec3 crowd_before(vec3 scene_pos) {
    return vec3(0.0);
}

#endif
