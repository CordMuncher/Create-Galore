// Coloured block light traced per pixel (the sharp layer): crisp contact shadows from a torch behind a fence post,
// stained glass tinting a wall, and a highlight from every nearby light on smooth surfaces. One light sample per
// PIXEL_LIGHT_SCALE x PIXEL_LIGHT_SCALE pixels, each frame at a different pixel of its square (so over a few frames
// every pixel gets one); program/pixel_light_filter.csh blends them back up.
//
// Each sample takes the lights of the 8-block tile of the world its surface is in (the records program/voxel_light.csh
// keeps, those that lit something there first, then the strongest), never a list that depends on what the screen
// shows: the same spot gets the same lights from wherever you look at it. Which of them its block can see at all, and
// which nothing stands in front of from anywhere in it, was worked out with the records (sight_index in
// lib/lights.glsl): the first are never looked at, the second need no trace. What is left, the edges of shadows and
// what lies behind fences and machines, gets a cone trace through the voxel copy (the light's size over its distance:
// near lights give soft shadows, far ones sharp), up to PIXEL_LIGHT_TRACES of them. Every light gets a walk to a random
// point on it for the colour of any glass on the way, and a GGX highlight. The held light (HAND_LIGHT) is always looked
// at. A light too faint to matter beside what the sample already has, or beside the daylight on it, isn't looked at:
// those let go add up to at most light_let_go of the sample's light, and the strongest come first in the records anyway.

#include "/lib/settings.glsl"
#include "/lib/trace.glsl"
#include "/lib/lights.glsl"
#include "/lib/gbuffer_read.glsl"
#include "/lib/lighting.glsl"
#include "/lib/voxel_sample.glsl"

layout(local_size_x = 16, local_size_y = 16) in;
// One thread per sample: the window's size over the scale (Iris divides by the work group's size itself).
#if PIXEL_LIGHT_SCALE == 2
const vec2 workGroupsRender = vec2(0.5, 0.5);
#elif PIXEL_LIGHT_SCALE == 4
const vec2 workGroupsRender = vec2(0.25, 0.25);
#else
const vec2 workGroupsRender = vec2(0.33334, 0.33334);
#endif

uniform int heldBlockLightValue;
uniform int heldBlockLightValue2;
uniform int heldItemId;  // item.properties: a light's number, as in block.properties
uniform int heldItemId2;

// Diffuse (compressed; a: which pixel of the square + 1) in the left half, highlights (compressed; a: which way the light
// comes from, pack_lamp_slope) in the right.
layout(rgba16f) writeonly uniform image2D cg_pl_img;

const float light_let_go = 0.015;
const float light_let_go_sky = 0.004; // of the open sky's light on it: a few hundredths of a step on the screen

// The light that a point p gets from a light at to, of colour (at a block) and reach, through a cone of radius at
// the light, traced up to own blocks short of the light, or not at all where the view is known to be clear; adds its
// highlight to spec and which way it comes from to slope. Not looked at where the most it could give, with what was let go before (dropped), stays within
// let_go.
// (face_code and lean_code: the face's normal and the surface's own, with its relief, packed, and jitter: a random point on the light, packed too: the trace leaves few
// registers for what has to live through it.)
vec3 light_from(vec3 p, uint face_code, uint lean_code, float smoothness, bool thin, vec3 to, vec3 color, float reach, float radius,
                float own, bool clear, inout vec3 spec, inout vec2 slope, inout int traces, uint jitter,
                float let_go, inout float dropped) {
    vec3 to_light = to - p;
    float d = length(to_light);
    if (d >= reach || d < 1e-3) {
        return vec3(0.0);
    }
    vec3 dir = to_light / d;
    vec3 face = decode_normal(unpackUnorm2x16(face_code));
    float facing = dot(face, dir);
    if (thin) {
        facing = abs(facing) * 0.8; // plants and leaves let light through
    }
    if (facing <= 0.0) {
        return vec3(0.0);
    }
    vec3 c = color * light_falloff(d, reach);
    float most = max3(c) * facing;
    if (most < 1e-4) {
        return vec3(0.0);
    }
    if (dropped + most <= let_go) {
        dropped += most;
        return vec3(0.0);
    }
    if (!clear) {
        traces++;
        float visible = cone_visibility(p, dir, d, 0.0, radius, own, 64);
        if (visible <= 0.0) {
            return vec3(0.0);
        }
        c *= visible;
    }
    vec3 aim = to + unpackSnorm4x8(jitter).xyz * radius - p;
    float aim_d = length(aim);
    c *= see_through_tint(p, aim / max(aim_d, 1e-4), aim_d);
#ifdef LIGHT_SPECULAR
    vec3 v = normalize(vox_pos(vec3(0.0)) - p);
    spec += c * ggx_specular(decode_normal(unpackUnorm2x16(lean_code)), v, dir, smoothness, 0.04);
#endif
    vec3 t, b;
    face_ways(face, t, b);
    slope += luminance(c) * vec2(dot(dir, t), dot(dir, b));
    return c * facing;
}

void main() {
    ivec2 sample_texel = ivec2(gl_GlobalInvocationID.xy);
    const int scale = PIXEL_LIGHT_SCALE;
    ivec2 spec_texel = sample_texel + ivec2(imageSize(cg_pl_img).x / 2, 0);

    // This sample's pixel: a different one of its square each frame (7 shares no factor with any square's size).
    uint turn = (uint(frameCounter) * 7u + pcg3d(uvec3(uvec2(sample_texel), 5u)).x % 64u) % uint(scale * scale);
    ivec2 pixel = sample_texel * scale + ivec2(int(turn) % scale, int(turn) / scale);
    bool has_surface = !outside_render_area(vec2(pixel) + 0.5);
    float depth = has_surface ? texelFetch(depthtex0, pixel, 0).r : 1.0;
    if (!has_surface || depth >= 1.0) {
        imageStore(cg_pl_img, sample_texel, vec4(0.0));
        imageStore(cg_pl_img, spec_texel, vec4(0.0));
        return;
    }

    Surface s = read_surface(pixel);
    if (s.material == MAT_HAND) {
        // What you hold takes soft light only (lib/hand_light.glsl): nothing is traced for it.
        imageStore(cg_pl_img, sample_texel, vec4(0.0));
        imageStore(cg_pl_img, spec_texel, vec4(0.0));
        return;
    }
    vec3 view = pixel_to_view(pixel, depth);
    vec3 scene = view_to_scene_pos(view);
    vec3 p = vox_pos(scene) + s.face * 0.04;

    if (start_inside(p)) {
        // A surface the copy doesn't hold (a mob) pressed into a full block: no ray gets out, so the light
        // of the block in front stands in.
        vec3 block_light = sample_block_table(cg_blk_tex, p + s.face * 0.5).rgb;
        imageStore(cg_pl_img, sample_texel, vec4(block_light, float(turn) + 1.0));
        imageStore(cg_pl_img, spec_texel, vec4(0.0, 0.0, 0.0, pack_lamp_slope(vec2(0.0))));
        return;
    }

    bool thin = s.material == MAT_PLANT || s.material == MAT_LEAVES;
    int traces = 0;
    vec3 diffuse = vec3(0.0);
    vec3 spec = vec3(0.0);
    uint jitter = pcg3d(uvec3(uvec2(pixel), uint(frameCounter) * 3u + 2u)).x;
    vec4 normals = texelFetch(colortex2, pixel, 0);
    // (Highlights too: a joint between two stones that catches a lamp would spark over all its neighbours.)
    uint lean_code = packUnorm2x16(has_relief(s.material) ? normals.zw : normals.xy);
    uint face_code = lean_code;
    vec2 slope = vec2(0.0);
    float dropped = 0.0;
    float day_let_go = light_let_go_sky * max3(g_sky_up.rgb) * s.sky * s.sky;

    // The lights of this tile that this block sees, and those it sees whole (a bit each, in the records' order).
    ivec3 tile;
    uint records = 0u;
    uint sights = 0u;
    uvec2 may = uvec2(0u);
    if (block_tile_of(p, tile)) {
        records = record_index(tile);
        sights = sight_index(vox_slot(ivec3(floor(p)), 0));
        may = uvec2(data_load(sights), data_load(sights + 1u));
    }
    // One loop with one call for the held lights (first) and the tile's: the program holds the trace once.
    int hand = 0;
    while (traces < PIXEL_LIGHT_TRACES) {
        Light l;
        float radius = 0.12;
        float own = 0.0;
        bool clear = false;
        float let_go = 0.0;
        if (hand < 2) {
            // Each hand's light, in its own colour (item.properties), from where that hand holds it.
            int h = hand++;
            int held = h == 0 ? heldBlockLightValue : heldBlockLightValue2;
#ifndef HAND_LIGHT
            held = 0;
#endif
            if (held <= 0) {
                continue;
            }
            vec3 hand_view = vec3(h == 0 ? 0.25 : -0.25, -0.25, -0.35);
            vec4 kind = held_light(h == 0 ? heldItemId : heldItemId2, float(held));
            l.pos = vox_pos(mat3(gbufferModelViewInverse) * hand_view + gbufferModelViewInverse[3].xyz);
            l.color = kind.rgb * light_brightness(kind.a);
            l.reach = light_reach(kind.a);
            own = 0.5; // the last half block is the hand's own (it can sit inside a block beside you)
        } else {
            uint w = may.x != 0u ? 0u : 1u;
            if (may[w] == 0u) {
                break;
            }
            uint b = uint(findLSB(may[w]));
            may[w] &= may[w] - 1u;
            clear = ((data_load(sights + 2u + w) >> b) & 1u) != 0u;
            uint record = records + 1u + 3u * (w * 32u + b);
            l = load_record(record, radius);
            if (burns(l.kind)) {
                l.color *= fire_breath(data_load(record), frameTimeCounter);
            }
            let_go = light_let_go * max3(diffuse) + day_let_go;
        }
        diffuse += light_from(p, face_code, lean_code, s.smoothness, thin, l.pos, l.color, l.reach, radius, own, clear, spec,
                              slope, traces, jitter, let_go, dropped);
    }
    imageStore(cg_pl_img, sample_texel, vec4(compress_light(diffuse), float(turn) + 1.0));
    imageStore(cg_pl_img, spec_texel, vec4(compress_light(spec), pack_lamp_slope(slope / max(luminance(diffuse), 1e-5))));
}
