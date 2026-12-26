// How leafy it is round each block of the voxel copy (0..1), for lighting a tree as one round mass (lib/crown.glsl): the
// leaf blocks counted over three blocks each way, the near ones most, so a crown is a soft hill of it, high in its
// heart and falling away outwards. Kept as its square root (a lone leaf block then still shows which way is out) in
// the free fourth channel of the distance field's image (program/sdf.csh writes back the alpha it finds).
//
// One work group per 8 x 8 x 8 tile of the box, and it only works where a block in reach of the tile changed (this frame
// or the last few, program/world.csh's stamps), or when the tile's turn in a slow round comes, which makes good
// whatever those missed. Standing still, that is about fifty tiles a frame.

#include "/lib/settings.glsl"
#include "/lib/voxel.glsl"
#include "/lib/blocks.glsl"
#include "/lib/lights.glsl"

layout(local_size_x = 8, local_size_y = 8, local_size_z = 8) in;
const ivec3 workGroups = ivec3(VOX_GROUPS_X, VOX_GROUPS_Y, VOX_GROUPS_X);

uniform int frameCounter;

layout(r32ui) readonly uniform uimage3D cg_vox_img;
layout(rgba8) uniform image3D cg_sdf_img;

const int round_frames = 64;

shared uint s_work;
shared uint s_any;
shared uint s_a[2744]; // 14 x 14 x 14: the tile and three blocks round it
shared uint s_b[1568]; // 8 x 14 x 14, summed along x
shared uint s_c[896];  // 8 x 8 x 14, along y too

const uint weight[7] = uint[](1u, 2u, 3u, 4u, 3u, 2u, 1u); // 16 in all

void main() {
    ivec3 tile = ivec3(gl_WorkGroupID);
    uint index = gl_LocalInvocationIndex;
    if (index == 0u) {
        ivec3 world_tile = (vox_box_world_lo(cameraPositionInt) >> 3) + tile;
        int turn = int(pcg3d(uvec3(world_tile + 1024)).x % uint(round_frames));
        s_work = (frameCounter + turn) % round_frames == 0 ? 1u : 0u;
        s_any = 0u;
    }
    barrier();
    if (index < 27u) {
        ivec3 t = tile + ivec3(int(index) % 3, (int(index) / 3) % 3, int(index) / 9) - 1;
        if (tile_in_box(t) && frames_since(data_load(changed_stamp_index(t)), frameCounter) <= 1) {
            atomicOr(s_work, 1u);
        }
    }
    barrier();
    if (s_work == 0u) {
        return;
    }

    ivec3 low = vox_box_lo() + tile * 8;
    for (uint i = index; i < 2744u; i += 512u) {
        ivec3 cell = low + ivec3(int(i % 14u), int((i / 14u) % 14u), int(i / 196u)) - 3;
        // By its number: the copy counts leaves with more gaps than leaf as glass and bars (oak's, see world.csh).
        uint entry = vox_in_box(cell, 0) ? imageLoad(cg_vox_img, vox_slot(cell, 0)).r & VOX_ENTRY : 0u;
        uint leaf = entry != 0u && int(palette_word(entry, 0u) & 0xffffu) == BLOCK_LEAVES ? 1u : 0u;
        s_a[i] = leaf;
        if (leaf != 0u) {
            atomicOr(s_any, 1u);
        }
    }
    barrier();
    uint sum = 0u;
    if (s_any != 0u) {
        for (uint i = index; i < 1568u; i += 512u) {
            uint x = i % 8u;
            uint row = (i / 8u) * 14u;
            uint n = 0u;
            for (uint k = 0u; k < 7u; k++) {
                n += weight[k] * s_a[row + x + k];
            }
            s_b[i] = n;
        }
        barrier();
        for (uint i = index; i < 896u; i += 512u) {
            uint x = i % 8u;
            uint y = (i / 8u) % 8u;
            uint z = i / 64u;
            uint n = 0u;
            for (uint k = 0u; k < 7u; k++) {
                n += weight[k] * s_b[x + (y + k) * 8u + z * 112u];
            }
            s_c[i] = n;
        }
        barrier();
        uvec3 at = gl_LocalInvocationID;
        for (uint k = 0u; k < 7u; k++) {
            sum += weight[k] * s_c[at.x + at.y * 8u + (at.z + k) * 64u];
        }
    }
    ivec3 slot = vox_slot(low + ivec3(gl_LocalInvocationID), 0);
    vec4 was = imageLoad(cg_sdf_img, slot);
    float leafy = floor(sqrt(float(sum) / 4096.0) * 255.0 + 0.5) / 255.0;
    if (abs(was.a - leafy) > 0.5 / 255.0) {
        imageStore(cg_sdf_img, slot, vec4(was.rgb, leafy));
    }
}
