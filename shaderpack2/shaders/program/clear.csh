// Empties the light hash at the start of each frame, before program/world.csh fills it again (see lib/voxel.glsl).
// And notes when the voxel box moves, for the distance field (program/sdf.csh), and when the time of day jumps (a night
// slept through), for the bounce light (program/gi.csh): both only work out what changed.

#include "/lib/settings.glsl"
#include "/lib/voxel.glsl"

layout(local_size_x = 256) in;
const ivec3 workGroups = ivec3(1536, 1, 1); // the six words in use of each of the 65536 slots

uniform int frameCounter;
uniform int worldTime;

void main() {
    uint i = gl_GlobalInvocationID.x;
    data_store(data_hash_base + (i >> 16u) + (i & 65535u) * 8u, 0u);
    if (i == 0u) {
        ivec3 now = vox_box_world_lo(cameraPositionInt) >> 3;
        ivec3 before = vox_box_world_lo(previousCameraPositionInt) >> 3;
        ivec3 had = ivec3(uvec3(data_load(data_box_base), data_load(data_box_base + 1u), data_load(data_box_base + 2u)));
        if (now != had) {
            data_store(data_box_base, uint(now.x));
            data_store(data_box_base + 1u, uint(now.y));
            data_store(data_box_base + 2u, uint(now.z));
            data_store(data_box_moved_frame, uint(frameCounter));
        }
        // Not where the last frame's camera had it (another dimension), or the pack was just loaded (Iris counts from
        // 0 then, and the images hold whatever their memory held).
        if (before != had || frameCounter <= 1) {
            data_store(data_box_jumped_frame, uint(frameCounter));
        }
        int jump = abs(worldTime - int(data_load(data_time_last)));
        if (min(jump, 24000 - jump) > 200) { // ten seconds of the day at once
            data_store(data_time_jumped_frame, uint(frameCounter));
        }
        data_store(data_time_last, uint(worldTime));
    }
}
