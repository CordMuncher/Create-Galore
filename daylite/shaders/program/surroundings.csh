// Fills the grid of what lies round each place (see lib/surroundings.glsl) from the Bridge's copy of the blocks round you
// (lib/world.glsl).
//
// From the middle of a cell a fixed fan of rays goes out, twelve blocks far, a block at a time. A ray that gets out sees the
// sky, or what the far heights say stands before it further off. A ray that meets a block finds how that block is lit, from
// what the grid held for the place before it a frame ago, times the block's colour. So light goes on from surface to surface,
// one a turn, and a sunlit floor lights its walls and those the ceiling. And a few steps towards the sun say whether it gets
// to the cell.
//
// Every frame all cells take their place in the new copy (the grid moves with you by whole cells), and the groups of 8 x 8
// x 8 cells whose turn it is are worked out anew and eased in: one in view every 8 frames, any other every 32 (SHADE_QUALITY
// 1: 16 and 64). A cell that never had its turn is worked out at once. The fan is the same for every cell and every turn:
// nothing here is noise.

#include "/lib/settings.glsl"
#define READ_SURROUNDINGS
#include "/lib/surroundings.glsl"
#include "/lib/world.glsl"
#include "/lib/blocks.glsl"
#include "/lib/lighting.glsl"
#include "/lib/shadow.glsl"
#include "/lib/sky.glsl"

layout(local_size_x = 8, local_size_y = 8, local_size_z = 8) in;
const ivec3 workGroups = ivec3(6, 3, 6);

layout(rgba16f) uniform image3D cg_around_img;

const float eases = 0.3;        // how much of what is new a turn brings in, so a shade that moves on does so softly
const float eases_new = 0.5;    // and a cell whose light is still going round
#if SHADE_QUALITY >= 2
const int turn_every = 8;       // frames
#else
const int turn_every = 16;
#endif
const int fan = 24;             // rays
const int fan_steps = 12;       // blocks
const int sun_steps = 40;       // blocks

shared uint s_turn;

// What a block of water stops of a ray. Seen from the air it is a thing with a colour that sends light back. To a place in it
// it stops nothing: how the water darkens what lies under it is worked out where that is lit or looked at (lib/under_water.glsl,
// lib/water_pass.glsl), and the bed would lose its light twice.
const float water_stops = 0.12;
float in_water = 0.0;

bool usable(vec4 v) {
    return all(greaterThanEqual(v, vec4(-1e3))) && all(lessThanEqual(v, vec4(1e3)));
}

// The top of the ground in a cell of the far heights (4 x 4 blocks), or below -4000. (The word: program/far_shadow.csh.)
float height_in(ivec2 cell) {
#if defined SUNLIGHT
    int i = (cell.y & 511) * 512 + (cell.x & 511);
    uint w = texelFetch(cg_palette_tex, ivec2(i & 4095, 816 + (i >> 12)), 0).r;
    uint place = uint((cell.x >> 9) & 15) | (uint((cell.y >> 9) & 15) << 4u);
    return (w & 0x80000000u) == 0u || ((w >> 16u) & 255u) != place ? -9999.0 : float(w & 0xffffu) - 4096.0;
#else
    return -9999.0;
#endif
}

// How much of the light going along dir a kind of block stops (0..1): by how wide its boxes stand across it, so a wall of
// stairs or slabs is a wall and a fence hardly there, and by how much of its texture shows.
float stops(uint entry, uint facts, vec3 dir) {
    if ((facts & PAL_NO_COLLISION) != 0u) {
        return (facts & PAL_WATER) != 0u ? in_water : 0.0; // (nothing: grass, torches, signs)
    }
    float shown = float(palette_word(entry, 1u) >> 24u) / 255.0;
    if ((facts & PAL_TRANSLUCENT) != 0u) {
        return 0.08;
    }
    if ((facts & PAL_FULL_CUBE) != 0u) {
        return shown > 0.95 ? 1.0 : shown < 0.4 ? 0.3 * shown : shown; // (glass: mostly a frame that its neighbours don't draw)
    }
    float wide = 0.0;
    int boxes = int(min((palette_word(entry, 3u) >> 24u) & 15u, 3u));
    for (int i = 0; i < boxes; i++) {
        uint b = palette_word(entry, 4u + uint(i));
        vec3 size = vec3((uvec3(b) >> uvec3(15, 20, 25)) & 31u) - vec3((uvec3(b) >> uvec3(0, 5, 10)) & 31u);
        wide += dot(abs(dir), size.yxx * size.zzy) / 256.0;
    }
    return clamp(wide, 0.0, 1.0) * shown;
}

// What a world block stops of the light along dir. entry: its place in the palette (0: air, or nothing known).
float stops_at(ivec3 block, vec3 dir, out uint entry) {
    entry = grid_word(block) & 0xffffu;
    return entry == 0u ? 0.0 : stops(entry, palette_word(entry, 0u), dir);
}

ivec3 block_of(vec3 scene_pos) {
    return cameraPositionInt + ivec3(floor(scene_pos + cameraPositionFract));
}

// How much of the sun's (the moon's) light comes down to a point past the blocks near it and the land further off.
float sun_at(vec3 from) {
#if defined SUNLIGHT || defined WORLD_END
    vec3 l = g_light_dir.xyz;
    float through = 1.0;
    ivec3 last = block_of(from);
    for (int k = 1; k <= sun_steps && through > 0.05; k++) {
        ivec3 block = block_of(from + l * float(k));
        if (block != last) {
            uint entry;
            through *= 1.0 - stops_at(block, l, entry);
            last = block;
        }
    }
    return through > 0.05 ? through * far_sun(from + l * float(sun_steps)).x : 0.0;
#else
    return 0.0;
#endif
}

// The light on a surface looking along n in front of which a ray came to a stand at a point, from last frame's grid.
vec3 light_there(vec3 scene_pos, vec3 n, float turned, float clouds, ivec3 moved, int was) {
    vec3 at = around_place(scene_pos) + vec3(moved);
    if (any(lessThan(at, vec3(0.0))) || any(greaterThan(at, vec3(around_cells)))) {
        at = clamp(at, vec3(0.5), vec3(around_cells) - 0.5);
    }
    float counts = around_part(at, 2, was).a;
    vec4 seen = around_part(at, 0, was) / counts;
    vec4 light = around_part(at, 1, was) / counts;
    if (counts <= 0.0 || !usable(seen) || !usable(light)) {
        return vec3(0.0);
    }
    vec3 sum = sky_light_on(n) * sky_on(seen, n) + 0.25 * light.rgb;
#if defined SUNLIGHT || defined WORLD_END
    sum += g_light_color.rgb * (clamp(light.a, 0.0, 1.0) * clouds * mix(0.3, max(dot(n, g_light_dir.xyz), 0.0), turned));
#endif
    return sum;
}

// The three parts of the grid (cg_around_img) for a cell with this middle, not yet multiplied by what it counts. moved: how
// many cells the grid has moved since last frame's copy, was: which copy that is.
void look_round(vec3 middle, ivec3 moved, int was, out vec4 fresh[3]) {
    // The cell's middle is the corner between eight blocks. The rays start among those of them that are open; from inside a
    // hill or a thick wall, from the nearest open side: a surface near an edge blends that cell in, too.
    vec3 start = vec3(0.0);
    float open = 0.0;
    float counts = around_new;
    float wet = 0.0;
    vec2 sun = vec2(0.0);
    for (int t = 0; t < 7 && open == 0.0; t++) {
        vec3 off = t == 0 ? vec3(0.0) : vec3(t > 4, t < 3, t == 3 || t == 4) * ((t & 1) == 1 ? 1.5 : -1.5);
        for (int i = 0; i < 8; i++) {
            vec3 p = middle + off + vec3(i & 1, (i >> 1) & 1, i >> 2) - 0.5;
            uint entry;
            float room = step(stops_at(block_of(p), vec3(0.577), entry), 0.5);
            start += p * room;
            open += room;
            wet += entry != 0u && (palette_word(entry, 0u) & PAL_WATER) != 0u ? 1.0 : 0.0;
            // Four of the eight, no two of them side by side, look for the sun.
            if (room > 0.0 && ((i ^ (i >> 1) ^ (i >> 2)) & 1) == 0) {
                sun += vec2(sun_at(p), 1.0);
            }
        }
        if (t == 0) {
            counts = max(pow(open / 8.0, 3.0), around_new);
        }
    }
    fresh = vec4[](vec4(0.0), vec4(0.0), vec4(0.0, 0.0, 0.0, around_new));
    if (open > 0.0) {
        start /= open;
        in_water = wet > 0.5 * open ? 0.0 : water_stops;
        float clouds = 1.0;
#if defined SUNLIGHT
        clouds = cloud_shadow(start);
#endif
        vec4 seen = vec4(0.0);
        vec3 sent = vec3(0.0);
        vec3 from = vec3(0.0);
        // What lies beyond the rays' reach, where they don't get out into the sky: grass and earth.
        vec3 land = vec3(0.10, 0.12, 0.05) * (g_sky_up.rgb + g_light_color.rgb * (max(g_light_dir.y, 0.0) * clouds));
        for (int r = 0; r < fan; r++) {
            float y = 1.0 - (2.0 * float(r) + 1.0) / float(fan);
            float a = TAU * GOLDEN * float(r);
            vec3 dir = vec3(sqrt(1.0 - y * y) * vec2(cos(a), sin(a)), y).xzy;
            float through = 1.0;
            vec3 ray = vec3(0.0);
            vec3 before = start;
            ivec3 last = block_of(start);
            for (int k = 1; k <= fan_steps && through > 0.05; k++) {
                vec3 p = start + dir * float(k);
                ivec3 block = block_of(p);
                if (block == last) {
                    continue;
                }
                uint entry;
                float stopped = stops_at(block, dir, entry);
                if (stopped > 0.0) {
                    // The side it came in by: of those it crossed, the one it goes most straight through.
                    vec3 across = abs(dir) * vec3(notEqual(block, last));
                    vec3 n = -sign(dir) * vec3(across.x >= max(across.y, across.z), across.y > across.x && across.y >= across.z,
                                               across.z > max(across.x, across.y));
                    uint c = palette_word(entry, 1u);
                    vec3 paint = srgb_to_linear(vec3(uvec3(c, c >> 8u, c >> 16u) & 255u) / 255.0);
                    ray += paint * light_there(before, n, stopped, clouds, moved, was) * (through * stopped);
                    through *= 1.0 - stopped;
                }
                before = p;
                last = block;
            }
            if (through > 0.05) {
                // What stands further off, by the ground's heights.
                float sky = dir.y > 0.0 ? 1.0 : 0.0;
                for (float d = 16.0; d < 60.0 && sky > 0.0; d *= 1.6) {
                    vec3 p = start + dir * d;
                    float over = height_in(block_of(p).xz >> 2) - (p.y + cameraPosition.y);
                    sky *= 1.0 - smoothstep(-2.0, 2.0, over);
                }
                seen += vec4(dir, 1.0) * (sky * through);
                ray += land * ((1.0 - sky) * through);
            }
            sent += ray;
            from += dir * luminance(ray);
        }
        fresh[0] = seen * (2.0 / float(fan));
        fresh[1] = vec4(sent * (4.0 / float(fan)), sun.x / max(sun.y, 1.0));
        fresh[2] = vec4(from * (4.0 / float(fan)), counts);
    }
}

void main() {
    ivec3 cell = ivec3(gl_GlobalInvocationID);
    ivec3 group = ivec3(gl_WorkGroupID);
    vec3 to_scene = -vec3(cameraPositionInt & 1) - cameraPositionFract;
    int now = frameCounter & 1;
    int was = 1 - now;
    // How far the grid has moved since: where a cell lay in last frame's copy.
    ivec3 moved = (cameraPositionInt >> 1) - (previousCameraPositionInt >> 1);
    if (gl_LocalInvocationIndex == 0u) {
        vec3 middle = vec3(group * 8 + 4 - around_cells / 2) * around_cell - vec3(cameraPositionInt & 1);
        int order = group.x + 6 * (group.y + 3 * group.z);
        // (Where you have just arrived, four times as often until the light has gone round.)
        bool settled = true;
        for (int i = 0; i < 2; i++) {
            ivec3 corner = cell + 7 * i + moved;
            settled = settled && all(greaterThanEqual(corner, ivec3(0))) && all(lessThan(corner, around_cells))
                    && imageLoad(cg_around_img, corner + ivec3(2 * around_cells.x, was * around_cells.y, 0)).w > 0.99 * around_new;
        }
        int every = !settled ? 2 : in_view(middle, 8.0 * around_cell * 0.87, 4.0) ? turn_every : 4 * turn_every;
        s_turn = (order * 5 + frameCounter) % every == 0 ? 1u : 0u;
    }
    barrier();

    ivec3 old_cell = cell + moved;
    vec4 part[3] = vec4[](vec4(0.0), vec4(0.0), vec4(0.0));
    bool had = all(greaterThanEqual(old_cell, ivec3(0))) && all(lessThan(old_cell, around_cells));
    if (had) {
        for (int i = 0; i < around_parts; i++) {
            part[i] = imageLoad(cg_around_img, old_cell + ivec3(i * around_cells.x, was * around_cells.y, 0));
            had = had && usable(part[i]);
        }
        had = had && part[2].w > 0.0;
    }
    if (!grid_live()) {
        part[0] = part[1] = part[2] = vec4(0.0);
    } else if (s_turn != 0u || !had) {
        vec4 fresh[3];
        look_round((vec3(cell - around_cells / 2) + 0.5) * around_cell + to_scene, moved, was, fresh);
        // A new cell counts for next to nothing until the light has gone round; it takes six turns.
        float held = had ? part[2].w : 0.0;
        float counts = fresh[2].w;
        bool settling = held < 0.99 * around_new;
        if (settling) {
            float next = held + around_new / 6.0;
            counts = next < 0.99 * around_new ? next : counts;
        } else {
            counts = mix(held, counts, eases);
        }
        for (int i = 0; i < around_parts; i++) {
            part[i] = (had ? mix(part[i] / held, fresh[i], settling ? eases_new : eases) : fresh[i]) * counts;
        }
        part[2].w = counts;
    }
    for (int i = 0; i < around_parts; i++) {
        imageStore(cg_around_img, cell + ivec3(i * around_cells.x, now * around_cells.y, 0), part[i]);
    }
}
