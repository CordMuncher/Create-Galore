// Spreads the lamps' coloured light one step a frame (see lib/colored_light.glsl): a block that gives light holds its
// colour; every block with room for light takes the average of the six round it and passes nearly all of it on; a whole
// block holds none and lets none through. Left alone this settles into round pools that thin out with distance, each
// lamp's mixing with the next one's, and goes on settling as blocks change.

#include "/lib/settings.glsl"
#include "/lib/world.glsl"
#include "/lib/blocks.glsl"
#include "/lib/view.glsl"

layout(local_size_x = 8, local_size_y = 8, local_size_z = 8) in;
const ivec3 workGroups = ivec3(12, 8, 12);

layout(rgba16f) uniform image3D cg_glow_img;
uniform int frameCounter;

const float passes_on = 0.985; // of the light, a step

vec4 was_at(ivec3 block, int side) {
    ivec3 from_camera = abs(block - cameraPositionInt);
    if (any(greaterThanEqual(from_camera, grid_size / 2))) {
        return vec4(0.0);
    }
    vec4 v = imageLoad(cg_glow_img, grid_slot(block) + ivec3(side, 0, 0));
    return v.r >= 0.0 && v.r < 1e4 ? v : vec4(0.0); // (fresh memory)
}

void main() {
    // The block this thread stands for: the one place in the box round the camera with this slot.
    ivec3 low = cameraPositionInt - grid_size / 2;
    ivec3 slot = ivec3(gl_GlobalInvocationID);
    ivec3 d = slot - grid_slot(low);
    ivec3 block = low + ivec3(imod(d.x, grid_size.x), imod(d.y, grid_size.y), imod(d.z, grid_size.z));
    int now = (frameCounter & 1) * grid_size.x;
    int was = grid_size.x - now;
    uint word = grid_word(block);
    uint entry = word & 0xffffu;
    uint facts = entry == 0u ? 0u : palette_word(entry, 0u);
    float level = float((facts >> 16u) & 15u);
    bool shut = (facts & PAL_FULL_CUBE) != 0u && (facts & (PAL_TRANSLUCENT | PAL_MOSTLY_CLEAR)) == 0u;
    vec4 light = vec4(0.0, 0.0, 0.0, shut ? 0.0 : 1.0);
    if (!shut) {
        for (int i = 0; i < 6; i++) {
            ivec3 o = ivec3(0);
            o[i >> 1] = (i & 1) * 2 - 1;
            light.rgb += was_at(block + o, was).rgb;
        }
        light.rgb *= passes_on / 6.0;
    }
    int kind = int(facts & 0xffffu) - BLOCK_LIGHT;
    bool listed = kind >= 0 && kind < LIGHT_KINDS;
    if (listed || level > 0.0) {
        vec4 lamp = listed ? light_kind(kind) : vec4(-1.0, 0.0, 0.0, 0.0);
        if (lamp.r < 0.0) {
            uint c = palette_word(entry, 2u);
            lamp.rgb = light_color_from_texture(srgb_to_linear(vec3(uvec3(c, c >> 8u, c >> 16u) & 255u) / 255.0));
        }
        lamp.a = lamp.a > 0.0 ? lamp.a : unlisted_light_level(level);
        light = vec4(max(light.rgb, lamp.rgb * light_brightness(lamp.a) * 1.4), 1.0);
    }
    imageStore(cg_glow_img, slot + ivec3(now, 0, 0), light);
}
