// The lane you leave in the clouds: fly a craft through one and it is pushed aside round you, so the crew can see their
// deck and there is a tunnel behind you that closes over most of a minute.
// - What is known: only where the camera has been (the Bridge lists what crosses the water, not what flies). So it is
//   your own way that opens, at more than a brisk run, in the clouds' heights; standing still it closes again.
// - The trail (program/sky.csh, once a frame) is a ring of points along that way, each a place in the clouds, so the
//   lane drifts off with them: where (in two parts, as these are half floats), how high, when, how wide it was opened,
//   and whether it goes on from the point before.
// - A map of the lane seen from above, 6 blocks a texel round the camera, says how far each place is from the nearest
//   stretch of it (x), how high that runs (y, over the layer), how far it goes up and down there (z) and how wide it
//   still is (w). cloud_distance (lib/clouds.glsl) takes the lane out of the clouds with one look at it, so the light,
//   the small bubbles and the shadow on the land all see it.

#if !defined LIB_CLOUD_LANE
#define LIB_CLOUD_LANE

const int lane_points = 48;
const float lane_gap = 14.0;   // blocks between the points
const float lane_wide = 20.0;  // the lane's radius when it is new
const float lane_lasts = 50.0; // seconds till it has closed
const float lane_cell = 6.0;   // blocks a texel of the map
const ivec2 lane_map_size = ivec2(128, 128);
const ivec2 lane_first_point = lane_origin + ivec2(lane_map_size.x, 0); // the points' first halves, the second a row up
const ivec2 lane_state = lane_first_point + ivec2(0, 2); // x the newest point, y how wide you open it now, z anything there, w it runs on

float g_lane; // 1 while there is a lane anywhere (cloud_begin)

ivec2 lane_low() {
    return ivec2(floor((vec2(cameraPositionInt.xz) + cameraPositionFract.xz) / lane_cell)) - lane_map_size / 2;
}

// How far (blocks) a place (from the camera, x and z; y over the layer) is inside the lane: less than 0 outside.
float lane_inside(vec2 rel, float y) {
    vec2 at = rel + (vec2(cameraPositionInt.xz - lane_low() * int(lane_cell)) + cameraPositionFract.xz);
    at = at / lane_cell;
    if (any(lessThan(at, vec2(1.0))) || any(greaterThan(at, vec2(lane_map_size) - 1.0))) {
        return -1e3;
    }
    vec4 l = textureLod(cg_sky_tex, (at + vec2(lane_origin)) / vec2(sky_atlas_size), 0.0);
    return l.w - length(vec2(l.x, max(abs(y - l.y) - l.z, 0.0)));
}

#endif
