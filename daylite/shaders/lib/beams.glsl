// The sun in the air near you (AIR_QUALITY 2): where it gets to and where leaves, walls and hills keep it out, so a low sun
// comes through a wood in beams and a window throws a shaft across the room.
//
// It is a small box of the world round the camera, a share of it filled from the sun's shadow map every frame
// (program/beams.csh): 62 x 30 x 62 cells of one block, and the same again of four blocks. The cells are fixed to the world
// and each is the average over its own piece of it, so a beam is as soft as a cell is wide and stands still however you
// move: the few looks a pixel takes along its way need no noise to hide their steps.
//
// cg_sun_img: rgb how much of the sun gets there (tinted by glass), a how much a beam shows there, as the root of its share of
// BEAM_INDOORS (the weak ones outdoors would be two or three steps of the image otherwise): only beside shade, for in the
// open there is nothing to see it against, and strongest under a roof with the eye under one too. The coarse box lies over the fine one along
// y; the first and last row of a box are kept twice, so a blended read runs on over the edge where the cells start anew.

#if !defined LIB_BEAMS
#define LIB_BEAMS

#include "/lib/settings.glsl"

#if AIR_QUALITY >= 2 && defined SHADOW_MAP && defined SUNLIGHT

#include "/lib/common.glsl"
#include "/lib/view.glsl"

const ivec3 beam_cells = ivec3(62, 30, 62);
const ivec3 beam_box = ivec3(64, 32, 64); // with the rows kept twice
const float beam_reach = 116.0; // blocks

const float BEAM = 0.005;        // what a beam shines on outdoors
const float BEAM_INDOORS = 0.14; // and in a room

// Which cell of a box (0 fine, 1 coarse) the camera is in, and where in it (0..1).
void beam_camera(int box, out ivec3 cell, out vec3 part) {
    cell = cameraPositionInt >> (box * 2);
    part = (vec3(cameraPositionInt - (cell << (box * 2))) + cameraPositionFract) / float(1 << (box * 2));
}

ivec3 beam_slot(ivec3 cell) {
    return ivec3(uvec3(cell + beam_cells * 1048576) % uvec3(beam_cells));
}

#if !defined WRITE_BEAMS
uniform sampler3D cg_sun_tex;

vec4 beam_box_at(vec3 scene_pos, int box) {
    ivec3 cam;
    vec3 part;
    beam_camera(box, cam, part);
    vec3 at = scene_pos / float(1 << (box * 2)) + part - 0.5;
    at = clamp(at, vec3(1 - beam_cells / 2), vec3(beam_cells / 2 - 2));
    ivec3 base = ivec3(floor(at));
    vec3 slot = vec3(beam_slot(cam + base) + ivec3(0, box * beam_box.y, 0)) + 1.5 + (at - vec3(base));
    return textureLod(cg_sun_tex, slot / vec3(beam_box.x, beam_box.y * 2, beam_box.z), 0.0);
}

// The sun at a place in the air (scene space): from the fine box, easing over to the coarse one towards its edge.
vec4 beam_at(vec3 scene_pos) {
    vec3 a = abs(scene_pos);
    float x = max(max(a.x, a.z), a.y * 2.0);
    float coarse = smoothstep(16.0, 27.0, x);
    vec4 sun = coarse < 1.0 ? beam_box_at(scene_pos, 0) : vec4(0.0);
    return coarse > 0.0 ? mix(sun, beam_box_at(scene_pos, 1), coarse) : sun;
}
#endif

#endif

#endif
