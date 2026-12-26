// The air your machines push about: propellers, rotors and hulls, from the Bridge (none yet: nothing blows).

#if !defined LIB_WASH
#define LIB_WASH

#include "/lib/common.glsl"

// The push of the air at a place, in blocks a second (scene space, from the camera). It adds to the wind.
vec3 wash_at(vec3 scene_pos) {
    return vec3(0.0);
}

#endif
