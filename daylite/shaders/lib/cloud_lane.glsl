// The lane you leave in the clouds: fly a craft through one and it is pushed aside round you, so the crew can see their deck
// and there is a tunnel behind you that closes over most of a minute. As Vector's, kept smaller.
// - What is known: only where the camera has been (the Bridge lists the craft that go by low, not what flies up there). So
//   it is your own way that opens, at more than a brisk run, in the clouds' heights; standing still it closes again.
// - The trail (program/sky.csh, once a frame) is a ring of points along that way, each a place in the clouds, so the lane
//   drifts off with them: where (in two parts, as these are half floats), how high, when, how wide it was opened, and
//   whether it goes on from the point before.
// - A map of the lane seen from above, 64 x 64 texels of 8 blocks round the camera, says how far each place is from the
//   nearest stretch of it (x), how high that runs (y, over the layer), how far it goes up and down there (z) and how wide
//   it still is (w). cloud_distance (lib/clouds.glsl) takes the lane out of the clouds with one look at it, so the light, the
//   small heaps, the mirror in the water and the shadow on the land all see it.
// - While there is no lane nothing is worked out and nothing is read: each tile over the view says so (cloud_ahead).

#if !defined LIB_CLOUD_LANE
#define LIB_CLOUD_LANE

const int lane_points = 48;
const float lane_gap = 14.0;   // blocks between the points
const float lane_wide = 20.0;  // the lane's radius when it is new
const float lane_lasts = 50.0; // seconds till it has closed
const int lane_cell = 8;       // blocks a texel of the map
const int lane_side = 64;      // texels a side

// In the sky's tables beside the painted sky, over the two texels the clouds' colours have there.
const ivec2 lane_map_origin = paint_origin + ivec2(192, 2);
const ivec2 lane_first_point = lane_map_origin + ivec2(0, 65); // the points' first halves, the second a row up
// x the newest point, y how wide you open it now, z whether there is a lane (1: and its map is drawn), w whether it runs on.
const ivec2 lane_state = lane_map_origin + ivec2(0, 67);

float g_lane;   // 1 where there is a lane to ask for: set before the clouds' distance is
float g_by_lane; // how far inside the lane the last place asked about lay (blocks; less than 0 outside)

float lane_there() {
    return step(0.75, texelFetch(cg_sky_tex, lane_state, 0).z);
}

// The map's low corner (texels of a grid fixed to the world).
ivec2 lane_low() {
    return ivec2(floor((vec2(cameraPositionInt.xz) + cameraPositionFract.xz) / float(lane_cell))) - lane_side / 2;
}

// How far (blocks) a place (from the camera, x and z; y over the layer) is inside the lane: less than 0 outside.
float lane_inside(vec2 rel, float y) {
    vec2 at = (rel + vec2(cameraPositionInt.xz - lane_low() * lane_cell) + cameraPositionFract.xz) / float(lane_cell);
    if (any(lessThan(at, vec2(1.0))) || any(greaterThan(at, vec2(float(lane_side) - 1.0)))) {
        return -1e3;
    }
    vec4 l = textureLod(cg_sky_tex, (at + vec2(lane_map_origin)) / vec2(sky_atlas_size), 0.0);
    return l.w - length(vec2(l.x, max(abs(y - l.y) - l.z, 0.0)));
}

#endif
