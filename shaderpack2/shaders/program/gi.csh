// The bounce light, per block: one value per cell of the voxel box, kept from frame to frame (cg_gi_img, with how
// many rays it holds alongside). What makes a red floor tint the walls, a lit room spill light through its
// door, a lava lake light its cave's ceiling, and deep rooms darker than the sky light alone would say.
//
// Each frame, for each cell in view (and a little around it):
// - solid cells hold nothing;
// - cells in the open (more than a block from anything, not see-through) take the average of their six neighbours,
//   which carries the bounce light into the air without tracing;
// - part blocks (a slab, a path) hold the light of the open part of their block, like any cell by a surface;
// - cells by a surface send GI_RAYS rays over the surface's half of the sphere, up to 30 blocks through the distance
//   field. A ray that hits takes what lights the spot it hit (the block light there, its own bounce light, the sun
//   through the real shadow map) times that block's colour; and some sky, the more the further it got. A ray that
//   gets away brings the sky. The sky is scaled by Minecraft's sky light in and around the cell.
// The new rays join the old ones, which fade by about 1% each time, so the light settles over a second or two and holds
// several bounces (each hit reads the bounce light already there).
//
// Once a tile's light has settled it hardly moves, so it isn't worked out every frame for ever: a tile is busy for
// settle_turns turns after something changed near it (a block in the tiles up to three away: program/world.csh's
// stamps), the box reached it or the time of day jumped, and takes one turn in calm_interval after that, which is enough to follow the sun and
// the weather. As a calm tile's rays fade by the turn and not by the frame, it holds as many of them as a busy one: the
// light is as smooth, and it stands steadier. Looking away and back leaves it calm. Tiles more than far_tiles blocks
// from you (and from where you are heading) take half the turns either way, and most of the box is that far. A tile in
// the open, with (nearly) the full sky over every spot of it, takes half as many again and settles sooner: out there the sky and the sun
// are nearly all of the light, and what bounces is a small, smooth share of it.
//
// OWN DENOISER (a world-space store that gathers rays over frames): a light cache rather than a screen filter, so it
// can likely stay under Ray Reconstruction (see the README's "Own denoisers and Ray Reconstruction").

#include "/lib/settings.glsl"
#include "/lib/trace.glsl"
#include "/lib/lights.glsl"
#include "/lib/view.glsl"
#include "/lib/globals.glsl"
#include "/lib/lighting.glsl"
#include "/lib/shadow.glsl"

layout(local_size_x = 8, local_size_y = 8, local_size_z = 8) in;
const ivec3 workGroups = ivec3(VOX_GROUPS_X, VOX_GROUPS_Y, VOX_GROUPS_X);

uniform ivec2 eyeBrightnessSmooth;

layout(rgba16f) readonly uniform image3D cg_blk_img;
layout(rgba16f) uniform image3D cg_gi_img; // the light, then (the second half along x) how many rays it holds

const ivec3 gi_count_offset = ivec3(VOX_X, 0, 0);

shared uint s_active;
shared uint s_turns; // the busy turns this tile has left
shared uint s_stamp;
shared uint s_roofed; // something hides the sky from some of the tile
shared uint s_changed;
shared uint s_fresh; // the box just reached some of it
shared uint s_trace_count;
shared uint s_trace[512];

const float gi_reach = 30.0;
const float gi_memory = 700.0; // rays a cell holds at most
const float far_tiles = 24.0;
const uint settle_turns = 200u;
const float unsettled_memory = 250.0; // of that, what a tile keeps when something near it changes: gone sooner
const float jumped_memory = 14.0; // and when the time of day jumps: next to nothing of it holds
const uint settle_turns_open = 64u;
const float gi_memory_open = 350.0;
const uint open_tile = 0x80000000u; // the mark of a tile in the open, with its turns
const int calm_interval = 4;
const int changed_reach_tiles = 3;
const uint no_turn_yet = 0xffffffffu;
const int long_ago = 1200; // frames out of view after which a tile starts over busy: the sun has moved on

// The sky's light from a direction, on the scale of the light on a surface.
vec3 sky_from(vec3 dir) {
    return dir.y >= 0.0 ? mix(g_sky_side.rgb, g_sky_up.rgb, dir.y) : mix(g_sky_side.rgb, g_sky_down.rgb, -dir.y);
}

// The sun (or moon) on a spot: one hardware look-up in the shadow map.
float sun_reaches(vec3 vox_point, vec3 normal) {
#if defined SUNLIGHT || defined WORLD_END
    vec3 scene_pos = vox_point - cameraPositionFract + normal * 0.05;
    vec4 c = shadow_coord(scene_pos);
    if (any(lessThan(c.xy, vec2(0.0))) || any(greaterThan(c.xy, vec2(1.0)))) {
        return 1.0;
    }
    return texture(shadowtex1HW, vec3(c.xy, c.z - 0.0005));
#else
    return 0.0;
#endif
}

vec3 load_light(ivec3 cell) {
    if (!vox_in_box(cell, 0)) {
        return vec3(0.0);
    }
    // About as bright as the lamps' light looks on the surface there (lib/lighting.glsl), so what it sends on belongs to it:
    // a lantern-lit floor lights the beams over it.
    return 0.75 * lamp_light(4.0 * imageLoad(cg_blk_img, vox_slot(cell, 0)).rgb);
}

vec4 load_gi(ivec3 cell) {
    if (!vox_in_box(cell, 0)) {
        return vec4(0.0);
    }
    return imageLoad(cg_gi_img, vox_slot(cell, 0));
}

vec3 trace_cell(ivec3 cell, ivec3 slot) {
    vec3 normal = vox_normal(cell);
    bool has_normal = dot(normal, normal) > 0.5;
    vec3 p = cell_light_point(cell, vox_word(cell), normal);

    // The sky light in the block and around it (the most of them), nudged up as you yourself see more of it.
    float sky_light = vox_sky(vox_word(cell));
    for (int i = 0; i < 6; i++) {
        ivec3 o = ivec3(i == 0 ? 1 : i == 1 ? -1 : 0, i == 2 ? 1 : i == 3 ? -1 : 0, i == 4 ? 1 : i == 5 ? -1 : 0);
        if (vox_in_box(cell + o, 0)) {
            sky_light = max(sky_light, vox_sky(vox_word(cell + o)));
        }
    }
#if defined NO_SKY_LIGHT
    float sky = 1.0; // the Nether's and the End's air light is everywhere; what the rays find shades it
#else
    float sky = sky_light;
    sky = mix(sky, 1.0, 0.4 * float(eyeBrightnessSmooth.y) / 240.0);
#endif

    vec3 sum = vec3(0.0);
    for (int r = 0; r < GI_RAYS; r++) {
        vec3 u = hash33(uvec3(slot) + uvec3(uint(r) * 97u, uint(frameCounter) * 131u, uint(r) * 7u + uint(frameCounter) * 3u));
        vec3 dir;
        if (has_normal) {
            dir = cosine_direction(normal, u.xy);
        } else {
            float z = u.x * 2.0 - 1.0;
            float a = TAU * u.y;
            dir = vec3(sqrt(1.0 - z * z) * vec2(cos(a), sin(a)), z);
        }
        Hit h = trace_ray(p, dir, gi_reach, 70);
        vec3 from_sky = sky_from(dir) * sky;
        if (h.hit) {
            vec3 hit_normal = h.normal;
            ivec3 block = h.block;
            ivec3 front = ivec3(floor(h.pos + hit_normal * 0.5));
            vec4 color = vox_color(block);
            vec4 gi_there = load_gi(front);
            vec3 lit = load_light(front) + gi_there.rgb * (gi_there.a > 0.0 ? 1.0 : 0.0);
            float sun_facing = dot(hit_normal, g_light_dir.xyz);
            if (sun_facing > 0.0) {
                lit += g_light_color.rgb * sun_facing * sun_reaches(h.pos, hit_normal);
            }
            sum += color.rgb * lit + from_sky * sqr(h.t / gi_reach);
        } else {
            sum += from_sky;
        }
    }
    return sum / float(GI_RAYS);
}

void main() {
    ivec3 tile = ivec3(gl_WorkGroupID);
    ivec3 tile_min = vox_box_lo() + tile * 8;
    ivec3 cell = tile_min + ivec3(gl_LocalInvocationID);
    uint index = gl_LocalInvocationIndex;
    ivec3 slot = vox_slot(cell, 0);
    ivec3 world_tile = (vox_box_world_lo(cameraPositionInt) >> 3) + tile;

    if (index == 0u) {
        s_active = in_view(vec3(tile_min) + 4.0, 7.0, 10.0) ? 1u : 0u;
        s_trace_count = 0u;
        s_changed = 0u;
        s_fresh = vox_was_in_box(tile_min, 0) ? 0u : 1u; // (the box moves by whole tiles)
        s_roofed = 0u;
        // The frame it last took a turn, the busy turns it had left then, and whether it lies in the open.
        s_stamp = data_load(gi_turn_index(tile));
        s_turns = min((s_stamp & ~open_tile) >> 20u, settle_turns);
        bool is_open = s_stamp != no_turn_yet && (s_stamp & open_tile) != 0u;
        bool is_far = vox_tile_distance(vec3(tile_min) + 4.0) >= far_tiles;
        int interval = (s_turns > 0u ? 1 : calm_interval) * (is_far ? 2 : 1) * (is_open ? 2 : 1);
        int offset = int(pcg3d(uvec3(world_tile + 1024)).x & 1023u);
        // (Iris counts frames modulo 720720, which 16 divides.)
        if ((frameCounter + offset) % interval != 0) {
            s_active = 0u;
        }
    }
    barrier();
    if (s_fresh != 0u) {
        imageStore(cg_gi_img, slot + gi_count_offset, vec4(0.0));
        imageStore(cg_gi_img, slot, vec4(0.0));
        if (index == 0u) {
            data_store(gi_turn_index(tile), no_turn_yet);
        }
        barrier();
        if (index == 0u) {
            s_turns = settle_turns;
            s_stamp = no_turn_yet;
        }
        barrier();
    }
    if (s_active == 0u) {
        return;
    }

    // Whether anything near changed since its last turn.
    int turn_ago = frames_since(s_stamp & 0xfffffu, frameCounter);
    const int changed_span = 2 * changed_reach_tiles + 1;
    if (index < uint(changed_span * changed_span * changed_span)) {
        ivec3 t = tile + ivec3(int(index) % changed_span, (int(index) / changed_span) % changed_span,
                               int(index) / (changed_span * changed_span)) - changed_reach_tiles;
        if (tile_in_box(t) && frames_since(data_load(changed_stamp_index(t)), frameCounter) <= turn_ago) {
            atomicOr(s_changed, 1u);
        }
    }
    barrier();
    bool another_time = turn_ago > long_ago || frames_since(data_load(data_time_jumped_frame), frameCounter) <= turn_ago;
    bool changed = s_changed != 0u || another_time;

    uint word = vox_word(cell);
    // (What water dims lies in the open all the same.)
    if ((word & (VOX_SOLID | VOX_WATER)) == 0u && vox_sky(word) < 0.85) {
        atomicOr(s_roofed, 1u);
    }
    barrier();
    bool in_open = s_roofed == 0u;
    float full = in_open ? gi_memory_open : gi_memory;
    float memory = another_time ? jumped_memory : changed && s_turns == 0u ? min(unsettled_memory, full) : full;
    if (index == 0u) {
        uint left = changed ? settle_turns : s_turns;
        left = in_open ? min(left, settle_turns_open) : left;
        data_store(gi_turn_index(tile), uint(frameCounter) | (max(left, 1u) - 1u) << 20u | (in_open ? open_tile : 0u));
    }

    if ((word & VOX_SOLID) != 0u && (word & VOX_PART) == 0u) {
        // A full block or leaves: nothing inside.
        imageStore(cg_gi_img, slot, vec4(0.0));
        imageStore(cg_gi_img, slot + gi_count_offset, vec4(0.0));
    } else if (sdf_at(cell, 0) >= 2u && (word & vox_see_bit(0)) == 0u) {
        // In the open: the average of the neighbours.
        vec4 sum = vec4(0.0);
        for (int i = 0; i < 6; i++) {
            ivec3 o = ivec3(i == 0 ? 1 : i == 1 ? -1 : 0, i == 2 ? 1 : i == 3 ? -1 : 0, i == 4 ? 1 : i == 5 ? -1 : 0);
            vec4 g = load_gi(cell + o);
            sum += vec4(g.rgb * g.a, g.a);
        }
        if (sum.a > 0.0) {
            imageStore(cg_gi_img, slot, vec4(sum.rgb / sum.a, 1.0));
        }
    } else {
        s_trace[atomicAdd(s_trace_count, 1u)] = index;
    }
    barrier();

    // The cells by a surface, packed together so the tracing threads run side by side.
    if (index < s_trace_count) {
        uint i = s_trace[index];
        ivec3 c = tile_min + ivec3(int(i % 8u), int((i / 8u) % 8u), int(i / 64u));
        ivec3 s = vox_slot(c, 0);
        vec3 fresh_light = trace_cell(c, s);
        vec4 old = imageLoad(cg_gi_img, s);
        float count = old.a > 0.0 ? imageLoad(cg_gi_img, s + gi_count_offset).r * 0.99 : 0.0;
        count = min(count, memory);
        vec3 average = (old.rgb * count + fresh_light * float(GI_RAYS)) / (count + float(GI_RAYS));
        imageStore(cg_gi_img, s, vec4(average, 1.0));
        imageStore(cg_gi_img, s + gi_count_offset, vec4(min(count + float(GI_RAYS), full)));
    }
}
