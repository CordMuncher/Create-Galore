// Works out the grid of what lies round each place (see lib/surroundings.glsl).
// - The sky: from a cell, the far heights are looked at in eight directions, out to some 28 blocks: how high the land,
//   the trees and the roofs stand there says how far down the sky reaches.
// - Sunlit things: the shadow map is looked at in a fixed pattern of places round the cell, up to sunlit_reach blocks off
//   across the light. Each shows the surface the sun hits there, how high it lies and its colour, and what it sends towards
//   the cell follows (reflective shadow maps: Dachsbacher and Stamminger, 2005; here for cells and not for pixels, so
//   there is time for enough looks that no noise is left).
//
// Every frame all cells take their place in the new copy (the grid moves with you by whole cells), and the groups of 8 x 8
// x 8 cells whose turn it is are worked out anew and eased in. Only groups in view take turns, all of them within 8
// frames: Iris draws into the shadow map only what can throw a shadow into the view, so what lies behind you isn't in it,
// and its light is best left as it was. A cell that never had its turn is worked out at once.

#include "/lib/settings.glsl"
#include "/lib/surroundings.glsl"
#include "/lib/shadow.glsl"
#include "/lib/sky.glsl"

layout(local_size_x = 8, local_size_y = 8, local_size_z = 8) in;
const ivec3 workGroups = ivec3(6, 3, 6);

layout(rgba16f) uniform image3D cg_around_img;

const float around_eases = 0.5; // how much of what is new a turn brings in

// Where a cell of the grid has its middle (scene space).
vec3 cell_middle(ivec3 cell) {
    return (vec3(cell - around_cells / 2) + 0.5) * around_cell - vec3(cameraPositionInt & 1) - cameraPositionFract;
}

shared uint s_turn;

#if defined SUNLIGHT
#if !defined CG_PALETTE_TEX
#define CG_PALETTE_TEX
uniform usampler2D cg_palette_tex;
#endif

// The top of the ground in a cell of the far heights (4 x 4 blocks; the word: program/far_shadow.csh), or below -4000.
float height_of(ivec2 cell) {
    int i = (cell.y & 511) * 512 + (cell.x & 511);
    uint w = texelFetch(cg_palette_tex, ivec2(i & 4095, 816 + (i >> 12)), 0).r;
    uint place = uint((cell.x >> 9) & 15) | (uint((cell.y >> 9) & 15) << 4u);
    return (w & 0x80000000u) == 0u || ((w >> 16u) & 255u) != place ? -9999.0 : float(w & 0xffffu) - 4096.0;
}

// The same at a point (xz, scene space) over the camera, blended between the cells round it; -9999 where one isn't known.
float height_at(vec2 xz) {
    vec2 at = (vec2(cameraPositionInt.xz & 3) + cameraPositionFract.xz + xz) / 4.0 - 0.5;
    ivec2 base = ivec2(floor(at));
    vec2 f = at - vec2(base);
    base += cameraPositionInt.xz >> 2;
    vec4 h = vec4(height_of(base), height_of(base + ivec2(1, 0)), height_of(base + ivec2(0, 1)), height_of(base + ivec2(1, 1)));
    if (min(min(h.x, h.y), min(h.z, h.w)) < -4000.0) {
        return -9999.0;
    }
    return mix(mix(h.x, h.y, f.x), mix(h.z, h.w, f.x), f.y) - cameraPosition.y;
}
#endif

// The sky a place sees: xyz and w as cg_around_img's first part.
vec4 sky_seen(vec3 scene_pos) {
    const vec4 all = vec4(0.0, 0.5, 0.0, 1.0);
#if defined SUNLIGHT
    float over = height_at(scene_pos.xz) - scene_pos.y;
    if (over < -4000.0) {
        return all;
    }
    vec4 sum = vec4(0.0);
    for (int i = 0; i < 8; i++) {
        float a = TAU * (float(i) + 0.5) / 8.0;
        vec2 way = vec2(cos(a), sin(a));
        // The steepest line from here over what stands that way. (The heights are the highest of a few columns, so the
        // first block or two over a place may be its own grass.)
        float rise = 0.0;
        float d = 3.0;
        for (int k = 0; k < 5; k++) {
            float up = height_at(scene_pos.xz + way * d) - scene_pos.y - 1.0;
            rise = max(rise, up > -4000.0 ? up / d : 0.0);
            d *= 1.75;
        }
        // The sky over that line, in the first two bands of spherical harmonics.
        float s = rise / sqrt(1.0 + rise * rise);
        float e = atan(rise);
        sum += vec4(way * (0.25 * PI - 0.5 * e - 0.25 * sin(2.0 * e)), 0.5 - 0.5 * s * s, 1.0 - s).xzyw;
    }
    // Under a roof or a crown the sky comes in from the sides alone, flat.
    float roof = smoothstep(1.5, 5.0, over);
    return sum / 8.0 * vec4(1.0, 1.0 - 0.6 * roof, 1.0, 1.0 - 0.6 * roof);
#else
    return all;
#endif
}

#if defined SHADOW_MAP

uniform sampler2D shadowtex1;
uniform sampler2D shadowcolor1;

const int sunlit_looks = 128;
const float sunlit_reach = 12.0; // blocks

// light and from: as cg_around_img's other parts.
void gather_sunlit(vec3 scene_pos, out vec4 light, out vec4 from) {
    // All in the light's own space: x and y across it, z towards it.
    vec3 here = (shadowModelView * vec4(scene_pos, 1.0)).xyz;
    vec3 clip = (shadowProjection * vec4(here, 1.0)).xyz;
    vec2 across = vec2(shadowProjection[0][0], shadowProjection[1][1]);
    vec3 sum = vec3(0.0);
    vec3 way = vec3(0.0);
    float open = 0.0;
    float opens = 0.0;
    for (int i = 0; i < sunlit_looks; i++) {
        // A spiral with as many looks near as far, each standing for the more ground the further out it is.
        float r = sunlit_reach * (float(i) + 0.5) / float(sunlit_looks);
        float a = TAU * GOLDEN * float(i);
        vec2 off = r * vec2(cos(a), sin(a));
        vec3 c = shadow_warp_clip(vec3(clip.xy + off * across, clip.z));
        ivec2 texel = ivec2((c.xy * 0.5 + 0.5) * float(shadowMapResolution));
        float depth = texelFetch(shadowtex1, texel, 0).r;
        // How much nearer the light than the cell what the sun hits there is (blocks).
        float z = ((depth * 2.0 - 1.0) / shadow_depth_scale - shadowProjection[3][2]) / shadowProjection[2][2];
        float over = z - here.z;
        float near = 1.0 - smoothstep(0.35 * sunlit_reach, 0.7 * sunlit_reach, r);
        open += near * (1.0 - smoothstep(1.0, 3.0, over));
        opens += near;
        vec4 surface = texelFetch(shadowcolor1, texel, 0);
        int turn = int(surface.a * 255.0 + 0.5);
        if (turn == 0 || abs(over) > 2.0 * sunlit_reach) {
            continue;
        }
        vec3 to = vec3(off, over);
        float sends = 0.25;
        if (turn != SENDS_ROUND) {
            // The matrix's columns are the world's axes in the light's space. The surface counts as lying half a block
            // deeper than it does, so ground gives a cell right on it as much as one a little over it.
            int axis = (turn - 1) >> 1;
            vec3 n = mat3(shadowModelView)[axis] * ((turn & 1) == 1 ? 1.0 : -1.0);
            to -= n * 0.6;
            sends = max(-dot(n, normalize(to)), 0.0);
            if (sends <= 0.0) {
                continue;
            }
        }
        // What of the sun on this look's share of the ground gets here.
        float ground = TAU * r * sunlit_reach / float(sunlit_looks);
        vec3 sent = srgb_to_linear(surface.rgb) * (sends * ground / (PI * (dot(to, to) + 1.0)));
        // Under water the light has gone down through it, and comes up through it again.
        float surface_depth = texelFetch(shadowtex0, texel, 0).r;
        if (surface_depth < depth) {
            vec4 tint = texelFetch(shadowcolor0, texel, 0);
            float under = (depth - surface_depth) * 2.0 / (shadow_depth_scale * -shadowProjection[2][2]);
            sent *= tint.a < 0.5 ? exp(-1.6 * (water_absorption_for(tint.rgb) + water_scatter) * under) * 0.5
                                 : srgb_to_linear(tint.rgb);
        }
        sum += sent;
        way += normalize(to) * luminance(sent);
    }
    vec3 sun = g_light_color.rgb * cloud_shadow(scene_pos);
    light = vec4(sum * sun, open / max(opens, 1e-3));
    from = vec4(transpose(mat3(shadowModelView)) * way * luminance(sum * sun) / max(luminance(sum), 1e-6), 1.0);
}
#endif

bool usable(vec4 v) {
    return all(greaterThanEqual(v, vec4(-1e3))) && all(lessThanEqual(v, vec4(1e3)));
}

void main() {
    ivec3 cell = ivec3(gl_GlobalInvocationID);
    ivec3 group = ivec3(gl_WorkGroupID);
    if (gl_LocalInvocationIndex == 0u) {
        vec3 middle = (cell_middle(group * 8 + 3) + cell_middle(group * 8 + 4)) * 0.5;
        int order = group.x + 6 * (group.y + 3 * group.z);
        s_turn = in_view(middle + cameraPositionFract, 8.0 * around_cell * 0.87, 2.0) && ((order * 5 + frameCounter) & 7) == 0 ? 1u : 0u;
    }
    barrier();

    int now = (frameCounter & 1) * around_cells.y;
    int was = around_cells.y - now;
    // Where the cell lay in last frame's copy.
    ivec3 old_cell = cell + (cameraPositionInt >> 1) - (previousCameraPositionInt >> 1);
    vec4 part[3] = vec4[](vec4(0.0), vec4(0.0), vec4(0.0));
    bool had = all(greaterThanEqual(old_cell, ivec3(0))) && all(lessThan(old_cell, around_cells));
    if (had) {
        for (int i = 0; i < around_parts; i++) {
            part[i] = imageLoad(cg_around_img, old_cell + ivec3(i * around_cells.x, was, 0));
            had = had && usable(part[i]);
        }
        had = had && part[0].w > 0.0; // (0: never worked out)
    }
    if (s_turn != 0u || !had) {
        float share = had ? around_eases : 1.0;
        vec3 here = cell_middle(cell);
        vec4 seen = sky_seen(here);
        part[0] = mix(part[0], vec4(seen.xyz, max(seen.w, 0.01)), share);
#if defined SHADOW_MAP
        vec4 light, from;
        gather_sunlit(here, light, from);
        part[1] = mix(part[1], light, share);
        part[2] = mix(part[2], from, share);
#endif
    }
    for (int i = 0; i < around_parts; i++) {
        imageStore(cg_around_img, cell + ivec3(i * around_cells.x, now, 0), part[i]);
    }
}
