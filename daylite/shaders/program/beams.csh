// Fills the boxes of the sun in the air (lib/beams.glsl) from the sun's shadow map, an eighth of each a frame: a cell asks the
// map at a place in it that moves on each time, and keeps an average, so it comes to hold the mean over its piece of the
// world. OWN DENOISER: that average runs over the last five or so turns of a cell, two thirds of a second at 60 frames a
// second; where the sun has plainly come or gone (a door, a ship overhead) it follows within a turn or two.
// Cells that a moving camera has just brought in lie in the boxes' outer stretch, which nothing reads yet, and take their
// first look as it is.

#include "/lib/settings.glsl"
#include "/lib/common.glsl"
#include "/lib/view.glsl"
#include "/lib/frame.glsl"
#define READ_SURROUNDINGS
#include "/lib/light.glsl"
#define WRITE_BEAMS
#include "/lib/beams.glsl"

layout(local_size_x = 8, local_size_y = 8, local_size_z = 4) in;
const ivec3 workGroups = ivec3(8, 8, 2);

layout(rgba8) writeonly uniform image3D cg_sun_img;
uniform sampler3D cg_sun_tex;
uniform ivec2 eyeBrightnessSmooth;

void store(ivec3 slot, int box, vec4 value) {
    ivec3 twice = ivec3(-1);
    for (int i = 0; i < 3; i++) {
        twice[i] = slot[i] == 0 ? beam_cells[i] + 1 : slot[i] == beam_cells[i] - 1 ? 0 : -1;
    }
    for (int i = 0; i < 8; i++) {
        ivec3 at = slot + 1;
        for (int k = 0; k < 3; k++) {
            if (((i >> k) & 1) != 0) {
                at[k] = twice[k];
            }
        }
        if (all(greaterThanEqual(at, ivec3(0)))) {
            imageStore(cg_sun_img, at + ivec3(0, box * beam_box.y, 0), value);
        }
        if (all(lessThan(twice, ivec3(0)))) {
            break;
        }
    }
}

// How much of the sun gets to a point in the air, through what colour of glass.
vec3 sun_in_air(vec3 scene_pos) {
    vec2 far = far_sun(scene_pos);
    vec3 plain = (shadowProjection * vec4((shadowModelView * vec4(scene_pos, 1.0)).xyz, 1.0)).xyz;
    float fade = smoothstep(0.75, 0.98, length(plain.xy));
    vec3 c = shadow_warp_clip(plain) * 0.5 + 0.5;
    float solid = texture(shadowtex1HW, c);
    vec3 through = vec3(solid);
    if (solid > 0.0 && texture(shadowtex0HW, c) < 1.0) {
        vec4 tint = texture(shadowcolor0, c.xy);
        through *= tint.a > 0.5 ? srgb_to_linear(tint.rgb) : vec3(0.5, 0.8, 0.9);
    }
    return mix(through * far.y, vec3(far.x), fade);
}

// Whether the sun can get to a place at all. The shadow map can't be asked down in a cave: Minecraft doesn't draw the ground
// over your head into it, and all would count as sunlit. The grid of what lies round you knows the blocks (last frame's:
// this frame's is made after the beams); further off, what lies deep under the ground's heights is dark.
// x that, y whether the place lies under a roof, as well as the grid can tell (without it: yes, near you).
vec2 gets_down(vec3 middle) {
    float down = far_sun(middle + vec3(0.0, 24.0, 0.0)).x;
    float roofed = 1.0;
#if SHADE_QUALITY >= 1
    vec3 at = around_place(middle) + vec3((cameraPositionInt >> 1) - (previousCameraPositionInt >> 1));
    float inside = smoothstep(1.0, 4.0, min3(min(at, vec3(around_cells) - at)));
    if (inside > 0.0) {
        int copy = 1 - (frameCounter & 1);
        float counts = around_part(at, 2, copy).a;
        if (counts > 0.0) {
            float sees = max(around_part(at, 1, copy).a, around_part(at, 0, copy).w) / counts;
            float known = inside * min(counts / around_new, 1.0);
            down = mix(down, smoothstep(0.02, 0.1, sees), known);
            roofed = mix(1.0, 1.0 - smoothstep(0.15, 0.3, around_part(at, 0, copy).w / counts), known);
        }
    }
#endif
    return vec2(down, roofed);
}

vec4 was_at(ivec3 cell, int box) {
    return texelFetch(cg_sun_tex, beam_slot(cell) + 1 + ivec3(0, box * beam_box.y, 0), 0);
}

void main() {
    ivec3 slot = ivec3(gl_GlobalInvocationID.xyz);
    int box = slot.y >> 5;
    slot.y &= 31;
    slot.z += (frameCounter & 7) * 8;
    if (any(greaterThanEqual(slot, beam_cells))) {
        return;
    }
    ivec3 cam;
    vec3 part;
    beam_camera(box, cam, part);
    ivec3 low = cam - beam_cells / 2;
    ivec3 cell = low + beam_slot(slot - low);
    float wide = float(1 << (box * 2));
    // Where in the cell: a sequence that fills it evenly (Roberts' R3), a start of its own for each cell.
    vec3 start = hash33(uvec3(cell + 1048576));
    int turn = (frameCounter >> 3) & 255;
    vec3 sun = vec3(0.0);
    const int asks = 8;
    for (int i = 0; i < asks; i++) {
        vec3 in_cell = fract(start + float(turn * asks + i) * vec3(0.8191725, 0.6710436, 0.5497005));
        sun += sun_in_air((vec3(cell - cam) - part + in_cell) * wide);
    }
    vec3 middle = (vec3(cell - cam) - part + 0.5) * wide;
    float cloud = cloud_shadow(middle);
    vec2 gets = gets_down(middle);
    float down = gets.x;
    sun *= cloud * down / float(asks);
    // How broken the light is: this place's surroundings, 16 blocks across, against what the clouds let through; and for the
    // near box those within three blocks too, which are dark on all sides but two round the shaft from a window, however sunny
    // it is outside. (A cloud's shade alone breaks nothing: it is hundreds of blocks wide and soft.)
    float round_here = 0.0;
    ivec3 coarse = cell >> (box == 0 ? 2 : 0);
    for (int i = 0; i < 6; i++) {
        ivec3 o = ivec3(0);
        o[i >> 1] = (i & 1) * 4 - 2;
        round_here += luminance(was_at(coarse + o, 1).rgb) / 6.0;
    }
    float broken = smoothstep(0.1, 0.8, 1.0 - round_here / max(cloud, 0.1));
    if (box == 0) {
        float close_by = 0.0;
        for (int i = 0; i < 6; i++) {
            ivec3 o = ivec3(0);
            o[i >> 1] = (i & 1) * 6 - 3;
            close_by += luminance(was_at(cell + o, 0).rgb) / 6.0;
        }
        broken = max(broken, smoothstep(0.35, 0.8, 1.0 - close_by / max(cloud, 0.1)));
    }
    // How much a beam shows: in a room you stand in thirty times what it does outdoors, but not in the air you see out there
    // through its window, or the garden behind it would drown in light.
    float hour = mix(0.25, 1.0, g_light_dir.w * (1.0 - smoothstep(0.3, 0.75, g_light_dir.y))) * (1.0 - 0.7 * rainStrength);
    float indoors = gets.y * (1.0 - smoothstep(0.5, 0.9, float(eyeBrightnessSmooth.y) / 240.0))
            * (1.0 - smoothstep(16.0, 40.0, length(middle)));
    vec4 now = vec4(sun, sqrt(broken * mix(BEAM / BEAM_INDOORS * hour, 1.0, indoors)));
    vec3 out_there = abs(vec3(cell - cam)) - vec3(beam_cells / 2 - 6);
    if (max3(out_there) < 0.0) {
        vec4 was = was_at(cell, box);
        // Slowly, so eight asks look like many. But at once where the sun can't get to: a cave you step into through a portal
        // would keep the daylight of the place you came from for seconds, as a brown veil in its darkest corner.
        float follow = mix(1.0, mix(0.2, 0.8, smoothstep(0.4, 0.7, max3(abs(now.rgb - was.rgb)))), down);
        // (What the shares round it say is an average already.) A step is never too small for the image to keep: or two parts in
        // 255 of the sun would stay behind for good.
        vec4 by = now - was;
        now = was + sign(by) * min(abs(by), max(abs(by) * vec4(vec3(follow), max(follow, 0.6)), vec4(1.0 / 255.0)));
    }
    store(slot, box, now);
}
