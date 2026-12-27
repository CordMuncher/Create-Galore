// How much sun gets to each place in the air, and how open to the sky it is (lib/air.glsl): eight grids round the
// camera, fixed to the world. Each frame an eighth of the cells are worked out again, in the four coarse grids, whose
// cells are 8 blocks wide and more, a sixteenth (and all those a move has just brought in), each from eight points spread evenly in it: always the same eight, so a cell that nothing changes keeps
// its value to the last digit. The rest of the way to a new value goes in a few steps, so a door that opens lets the
// beam in within a fraction of a second.
// This keeps light in the world, as the bounce light does; it filters nothing on the screen.

#include "/lib/settings.glsl"
#include "/lib/common.glsl"
#include "/lib/view.glsl"
#include "/lib/globals.glsl"
#include "/lib/shadow.glsl"
#include "/lib/sky.glsl"
#include "/lib/world.glsl"
#include "/lib/air.glsl"

layout(local_size_x = 8, local_size_y = 8) in;
const ivec3 workGroups = ivec3(8, 8, 512);

layout(rgba8) uniform image2D colorimg12;
uniform sampler2D colortex13; // the ground map (program/air_ground.csh)

// What the shadow map lets through to a point, past glass in its colour; -1 past its reach.
vec4 map_light(vec3 p) {
    vec4 c = shadow_coord(p);
    if (any(lessThan(c.xy, vec2(0.0))) || any(greaterThan(c.xy, vec2(1.0))) || c.z > 1.0) {
        return vec4(0.0, 0.0, 0.0, 1.0);
    }
    float bias = 0.5 * shadow_depth_scale / float(shadowMapResolution);
    vec3 at = vec3(c.xy, c.z - bias);
    float all_of = texture(shadowtex0HW, at);
    vec3 light = vec3(all_of);
    float solid = all_of < 0.99 ? texture(shadowtex1HW, at) : all_of; // (nothing at all in the way, as mostly up here)
    if (solid - all_of > 0.01) {
        vec4 tint = texture(shadowcolor0, c.xy);
        light += (solid - all_of) * (tint.a < 0.5 ? vec3(1.0) : srgb_to_linear(tint.rgb));
    }
    return vec4(light, shadow_edge_fade(c.w));
}

// How open to the sky a block is (Minecraft's sky light, 0..1): from the Bridge's grid, a solid block's from the one
// over it. Well over the land it is open whatever the grid says (the game keeps no light for the empty air up there),
// and where the grid doesn't reach, so is all that lies over the land's low ground (the rest is in some cave). off: how far
// out in the grid it is (0 round the camera .. 1 at its edge). What the grid says gives way slowly from a good way inside
// it, or a wood's shade would end at a wall there. But where it says that no sky gets in at all (closed), and none two
// blocks higher up, that is the inside of a hill or a cave, and holds to the edge: given way as well, a cave filled with
// the open air's mist and sun some twenty blocks from you, wherever you went.
float open_to_sky(ivec3 world_block, float off, out bool closed) {
    closed = false;
    ivec2 place = world_block.xz >> 4;
    vec4 ground = texelFetch(colortex13, air_heights_at + (place & (air_map_side - 1)), 0);
    if (ground.zw != place_mark(place)) {
        ground.xy = vec2(63.0, 56.0); // not known
    }
    float y = float(world_block.y);
    float unknown = y > ground.y - 8.0 ? 1.0 : 0.0;
    if (off >= 0.97 || y > ground.x + 32.0) {
        return unknown;
    }
    uint here = grid_word(world_block);
    if (here == 0u) {
        return unknown;
    }
    uint sky = (here >> 16u) & 15u;
    if (sky == 0u) {
        sky = (grid_word(world_block + ivec3(0, 1, 0)) >> 16u) & 15u;
        closed = sky == 0u && ((grid_word(world_block + ivec3(0, 2, 0)) >> 16u) & 15u) == 0u;
    }
    float near = closed ? 1.0 - smoothstep(0.88, 0.97, off) : 1.0 - smoothstep(0.4, 0.85, off);
    return mix(unknown, float(sky) / 15.0, near);
}

void main() {
    int level = int(gl_WorkGroupID.z) >> 6;
    ivec3 slot = ivec3(gl_GlobalInvocationID.x, int(gl_WorkGroupID.z) & 63, gl_GlobalInvocationID.y);
    ivec3 cam;
    vec3 part;
    air_camera(cameraPositionInt, cameraPositionFract, level, cam, part);
    ivec3 low = cam - air_side / 2;
    ivec3 cell = low + ((slot - low) & (air_side - 1));
    ivec3 cam_was;
    vec3 part_was;
    air_camera(previousCameraPositionInt, previousCameraPositionFract, level, cam_was, part_was);
    ivec3 then = cell - cam_was + air_side / 2;
    bool entered = any(lessThan(then, ivec3(0))) || any(greaterThanEqual(then, ivec3(air_side)));
    uint turn = gl_WorkGroupID.x + gl_WorkGroupID.y * 3u + gl_WorkGroupID.z * 5u + uint(frameCounter);
    if ((turn & (level < 4 ? 7u : 15u)) != 0u && !entered) {
        return;
    }

    float size = air_cell(level);
    vec3 middle = (vec3(cell - cam) + 0.5 - part) * size;
    ivec3 block = level == 0 ? cell >> 1 : (cell << (level - 1)) + (1 << (level - 1)) / 2;
    vec3 off = abs(middle) / (0.5 * vec3(VOX_X, VOX_Y, VOX_X));
    bool closed;
    float open = open_to_sky(block, max3(off), closed);
    vec3 light = vec3(0.0);
    // Most of the big grids lies under the ground or over the clouds. In the ground, where nobody sees the air, one point
    // does for a cell; over the clouds nothing stands in the light.
    float middle_y = cameraPosition.y + middle.y;
    float deep = -64.0;
    if (level < 6) { // (cells no wider than a place of the ground map)
        ivec2 place = (level == 0 ? cell.xz >> 1 : cell.xz << (level - 1)) >> 4;
        vec4 ground = texelFetch(colortex13, air_heights_at + (place & (air_map_side - 1)), 0);
        deep = ground.zw == place_mark(place) ? ground.y - 8.0 : -64.0;
    }
    int points = middle_y + 0.5 * size < deep ? 1 : (level < 5 ? 8 : 4);
    const int even[4] = int[4](0, 3, 5, 6); // every other corner
    // Where no sky gets in, no sun does: else a cell two blocks wide by the wall of a cave holds some of the sun on the
    // hillside outside, and glows. (The wide ones are averages over hill and air, and stay that.)
    if (closed && level < 3) {
        light = vec3(0.0);
    } else if (max3(g_light_color.rgb) > 0.0 && level >= 5 && middle_y - 0.5 * size > cloud_bottom() + cloud_depth) {
        light = vec3(1.0);
    } else if (max3(g_light_color.rgb) > 0.0) {
        bool fine = level < 4;
        vec2 far_here = fine ? far_sun(middle) : vec2(1.0);
        for (int i = 0; i < points; i++) {
            // The corners of a cube half the cell's size, turned a little, so no two points line up with the world.
            int k = points == 4 ? even[i] : i;
            vec3 corner = points == 1 ? vec3(0.0) : vec3(k & 1, (k >> 1) & 1, k >> 2) - 0.5;
            vec3 p = middle + (corner * 0.5 + corner.yzx * vec3(0.17, -0.17, 0.17)) * size;
            vec2 far = fine ? far_here : far_sun(p);
            vec3 through = vec3(far.x);
            if (level < 5) {
                vec4 map = map_light(p);
                through = mix(map.rgb * far.y, through, map.a);
            }
            light += fine ? through : through * cloud_shadow(p);
        }
        light /= float(points);
        if (fine) {
            light *= cloud_shadow(middle);
        }
    }
    vec4 now = vec4(light, open);

    ivec2 at = air_origin(level, slot.y) + slot.xz;
    if (!entered) {
        now = mix(imageLoad(colorimg12, at), now, level < 4 ? 0.4 : 0.64); // (as fast either way)
    }
    imageStore(colorimg12, at, now);
    if (slot.x == 0) {
        imageStore(colorimg12, at + ivec2(air_side, 0), now);
    }
    if (slot.z == 0) {
        imageStore(colorimg12, at + ivec2(0, air_side), now);
    }
    if (slot.x == 0 && slot.z == 0) {
        imageStore(colorimg12, at + ivec2(air_side), now);
    }
}
