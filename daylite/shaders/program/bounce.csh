// Gathers the bounce light's grid (see lib/bounce.glsl). For a cell, the shadow map is looked at in a fixed pattern of
// places round it, up to bounce_reach blocks off across the light: each shows the surface the sun hits there, how high
// it lies and its colour, and what it sends towards the cell follows (reflective shadow maps: Dachsbacher and Stamminger,
// 2005; here for cells and not for pixels, so there is time for enough looks that no noise is left).
//
// Every frame all cells take their place in the new copy (the grid moves with you by whole cells), and the groups of 8 x 8
// x 8 cells whose turn it is are worked out anew and eased in. Only groups in view take turns, all of them within 8
// frames: Iris draws into the shadow map only what can throw a shadow into the view, so what lies behind you isn't in it,
// and its light is best left as it was. A cell that never had its turn is worked out at once.

#include "/lib/settings.glsl"
#include "/lib/bounce.glsl"
#include "/lib/shadow.glsl"
#include "/lib/sky.glsl"

layout(local_size_x = 8, local_size_y = 8, local_size_z = 8) in;
const ivec3 workGroups = ivec3(6, 3, 6);

layout(rgba16f) uniform image3D cg_bounce_img;
uniform sampler2D shadowtex1;
uniform sampler2D shadowcolor1;

const int bounce_looks = 128;
const float bounce_reach = 12.0; // blocks
const float bounce_eases = 0.5;  // how much of the new light a turn brings in

// Where a cell of the grid has its middle (scene space).
vec3 cell_middle(ivec3 cell) {
    return (vec3(cell - bounce_cells / 2) + 0.5) * bounce_cell - vec3(cameraPositionInt & 1) - cameraPositionFract;
}

shared uint s_turn;

// light and from: as cg_bounce_img keeps them.
void gather(vec3 scene_pos, out vec4 light, out vec4 from) {
    // All in the light's own space: x and y across it, z towards it.
    vec3 here = (shadowModelView * vec4(scene_pos, 1.0)).xyz;
    vec3 clip = (shadowProjection * vec4(here, 1.0)).xyz;
    vec2 across = vec2(shadowProjection[0][0], shadowProjection[1][1]);
    vec3 sum = vec3(0.0);
    vec3 way = vec3(0.0);
    float open = 0.0;
    float opens = 0.0;
    for (int i = 0; i < bounce_looks; i++) {
        // A spiral with as many looks near as far, each standing for the more ground the further out it is.
        float r = bounce_reach * (float(i) + 0.5) / float(bounce_looks);
        float a = TAU * GOLDEN * float(i);
        vec2 off = r * vec2(cos(a), sin(a));
        vec3 c = shadow_warp_clip(vec3(clip.xy + off * across, clip.z));
        ivec2 texel = ivec2((c.xy * 0.5 + 0.5) * float(shadowMapResolution));
        float depth = texelFetch(shadowtex1, texel, 0).r;
        // How much nearer the light than the cell what the sun hits there is (blocks).
        float z = ((depth * 2.0 - 1.0) / shadow_depth_scale - shadowProjection[3][2]) / shadowProjection[2][2];
        float over = z - here.z;
        float near = 1.0 - smoothstep(0.35 * bounce_reach, 0.7 * bounce_reach, r);
        open += near * (1.0 - smoothstep(1.0, 3.0, over));
        opens += near;
        vec4 surface = texelFetch(shadowcolor1, texel, 0);
        int turn = int(surface.a * 255.0 + 0.5);
        if (turn == 0 || abs(over) > 2.0 * bounce_reach) {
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
        float ground = TAU * r * bounce_reach / float(bounce_looks);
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

bool usable(vec4 v) {
    return all(greaterThanEqual(v, vec4(-1e3))) && all(lessThanEqual(v, vec4(1e3)));
}

void main() {
    ivec3 cell = ivec3(gl_GlobalInvocationID);
    ivec3 group = ivec3(gl_WorkGroupID);
    if (gl_LocalInvocationIndex == 0u) {
        vec3 middle = (cell_middle(group * 8 + 3) + cell_middle(group * 8 + 4)) * 0.5;
        int order = group.x + 6 * (group.y + 3 * group.z);
        s_turn = in_view(middle + cameraPositionFract, 8.0 * bounce_cell * 0.87, 2.0) && ((order * 5 + frameCounter) & 7) == 0 ? 1u : 0u;
    }
    barrier();

    int now = (frameCounter & 1) * bounce_cells.y;
    int was = bounce_cells.y - now;
    // Where the cell lay in last frame's copy.
    ivec3 old_cell = cell + (cameraPositionInt >> 1) - (previousCameraPositionInt >> 1);
    vec4 light = vec4(0.0);
    vec4 from = vec4(0.0);
    if (all(greaterThanEqual(old_cell, ivec3(0))) && all(lessThan(old_cell, bounce_cells))) {
        light = imageLoad(cg_bounce_img, old_cell + ivec3(0, was, 0));
        from = imageLoad(cg_bounce_img, old_cell + ivec3(bounce_cells.x, was, 0));
        if (!usable(light) || !usable(from) || from.a != 1.0) { // (never worked out, or fresh memory)
            light = vec4(0.0);
            from = vec4(0.0);
        }
    }
    if (s_turn != 0u || from.a == 0.0) {
        vec4 new_light, new_from;
        gather(cell_middle(cell), new_light, new_from);
        float share = from.a == 0.0 ? 1.0 : bounce_eases;
        light = mix(light, new_light, share);
        from = vec4(mix(from.xyz, new_from.xyz, share), 1.0);
    }
    imageStore(cg_bounce_img, cell + ivec3(0, now, 0), light);
    imageStore(cg_bounce_img, cell + ivec3(bounce_cells.x, now, 0), from);
}
