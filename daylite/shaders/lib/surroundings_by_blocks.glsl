// What lies round a place by the Bridge's copy of the blocks round you (TRACED_SHADE; lib/surroundings.glsl has the grid
// this is for, program/surroundings.csh fills it).
//
// From the middle of a cell a fixed fan of rays goes out, twelve blocks far, a block at a time. A ray that gets out sees the
// sky, or what the far heights say stands before it further off. A ray that meets a block finds how that block is lit, from
// what the grid held for the place before it a frame ago, times the block's colour. So light goes on from surface to surface,
// one a turn, and a sunlit floor lights its walls and those the ceiling. And a few steps towards the sun say whether it gets
// to the cell. The fan is the same for every cell and every turn: nothing here is noise.

#include "/lib/world.glsl"
#include "/lib/blocks.glsl"

const int fan = 24;       // rays
const int fan_steps = 12; // blocks
const int sun_steps = 40; // blocks

// How much of the light going along dir a kind of block stops (0..1): by how wide its boxes stand across it, so a wall of
// stairs or slabs is a wall and a fence hardly there, and by how much of its texture shows.
float stops(uint entry, uint facts, vec3 dir) {
    if ((facts & PAL_WATER) != 0u) {
        return 0.12;
    }
    if ((facts & PAL_NO_COLLISION) != 0u) {
        return 0.0; // grass, torches, signs
    }
    float shown = float(palette_word(entry, 1u) >> 24u) / 255.0;
    if ((facts & PAL_TRANSLUCENT) != 0u) {
        return 0.15;
    }
    if ((facts & PAL_FULL_CUBE) != 0u) {
        return shown > 0.95 ? 1.0 : shown;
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
    vec4 seen = around_part(at, 0, was);
    vec4 light = around_part(at, 1, was);
    if (!usable(seen) || !usable(light)) {
        return vec3(0.0);
    }
    vec3 sum = sky_light_on(n) * sky_on(seen, n) + 0.25 * light.rgb;
#if defined SUNLIGHT || defined WORLD_END
    sum += g_light_color.rgb * (clamp(light.a, 0.0, 1.0) * clouds * mix(0.3, max(dot(n, g_light_dir.xyz), 0.0), turned));
#endif
    return sum;
}

// The three parts of the grid (cg_around_img) for a cell with this middle. moved: how many cells the grid has moved since
// last frame's copy, was: which copy that is.
void look_round(vec3 middle, ivec3 moved, int was, out vec4 fresh[3]) {
    // The cell's middle is the corner between eight blocks. The rays start among those of them that are open; from inside a
    // hill or a thick wall, from the nearest open side: a surface near an edge blends that cell in, too.
    vec3 start = vec3(0.0);
    float open = 0.0;
    vec2 sun = vec2(0.0);
    for (int t = 0; t < 7 && open == 0.0; t++) {
        vec3 off = t == 0 ? vec3(0.0) : vec3(t > 4, t < 3, t == 3 || t == 4) * ((t & 1) == 1 ? 1.5 : -1.5);
        for (int i = 0; i < 8; i++) {
            vec3 p = middle + off + vec3(i & 1, (i >> 1) & 1, i >> 2) - 0.5;
            uint entry;
            float room = step(stops_at(block_of(p), vec3(0.577), entry), 0.5);
            start += p * room;
            open += room;
            // Four of the eight, no two of them side by side, look for the sun.
            if (room > 0.0 && ((i ^ (i >> 1) ^ (i >> 2)) & 1) == 0) {
                sun += vec2(sun_at(p), 1.0);
            }
        }
    }
    fresh = vec4[](vec4(0.0, 0.0, 0.0, 0.01), vec4(0.0), vec4(0.0));
    if (open > 0.0) {
        start /= open;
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
        fresh[0] = vec4(seen.xyz, max(seen.w, 0.005 * float(fan))) * (2.0 / float(fan));
        fresh[1] = vec4(sent * (4.0 / float(fan)), sun.x / max(sun.y, 1.0));
        fresh[2] = vec4(from * (4.0 / float(fan)), 0.0);
    }
}
