// What shiny blocks and machines mirror (SURFACE_REFLECTIONS): brass and copper, polished floors, glazed tiles, ice, and
// whatever the rain has wetted. For each pixel that mirrors enough to see (metal always, the rest at a slant), one look
// along its reflection. A smooth surface's look is traced through the block copy (lib/reflect.glsl), with the textures
// and the light of what it meets, so it is the same from wherever you look. A rougher one mirrors only the broad
// light round it: the sky where it is open that way, else the light two blocks along the look off the per-block tables.
// No random looks and nothing to clean up: the relief turns each texel its own way, which breaks a reflection up as
// real metal does, and holds still.
//
// Written into colortex10, already weighted by how much the surface mirrors; program/deferred_light.fsh adds it on.

#include "/lib/settings.glsl"
#define CLOUDS_NO_READ_BACK
#include "/lib/gbuffer_read.glsl"
#include "/lib/reflect.glsl"
#include "/lib/surface_light.glsl"
#include "/lib/movers.glsl"

layout(local_size_x = 8, local_size_y = 8) in;
const vec2 workGroupsRender = vec2(1.0, 1.0);

layout(r11f_g11f_b10f) writeonly uniform image2D colorimg10;

const float see_far = 64.0; // blocks: past this a reflection is only the broad light

// The broad light a rough surface mirrors along r, from p (in the block copy) with Minecraft's sky light there.
vec3 light_around(vec3 p, vec3 scene, vec3 r, float sky_light) {
    vec3 ahead = p + r * 2.0;
    float known = box_fade(ahead);
    vec4 lamps = known > 0.0 ? sample_block_table(cg_blk_tex, ahead) : vec4(0.0);
    vec3 around = sky_light_on(r) * vanilla_sky_share(sky_light);
#ifdef GI
    if (known > 0.0) {
        vec4 bounce = sample_block_table(cg_gi_tex, ahead);
        around = mix(around, bounce.rgb * GI_STRENGTH, known * bounce.a);
    }
#endif
    around += pow(lamps.rgb * 4.0 * known * lamps.a, vec3(1.1));
    around *= 0.4; // off things of a middling colour
    float open = vanilla_sky_share(sky_light) * smoothstep(-0.15, 0.35, r.y);
    return open > 0.0 ? mix(around, reflect_sky(r, scene, 0.5), open) : around;
}

vec3 mirrored(ivec2 texel) {
    float depth = texelFetch(depthtex0, texel, 0).r;
    if (depth >= 1.0) {
        return vec3(0.0);
    }
    // Rough blocks mirror nothing (mirror_share): most of the world leaves here.
    vec2 smooth_metal = texelFetch(colortex4, texel, 0).xy;
    if (smooth_metal.x <= 0.3 && smooth_metal.y <= 0.0) {
        return vec3(0.0);
    }
    Surface s = read_surface(texel);
    if (s.material == MAT_HAND || s.material == MAT_PLANT || s.material == MAT_LEAVES || s.emission > 0.0) {
        return vec3(0.0);
    }
    vec3 scene = view_to_scene_pos(pixel_to_view(texel, depth));
    float away = length(scene);
    vec3 v = -scene / away;
    vec3 share = mirror_share(s, v);
    if (max3(share) <= 0.0) {
        return vec3(0.0);
    }
    // The relief turns the look by a part of its tilt, so what is mirrored still reads; and never into the surface.
    vec3 n = normalize(mix(s.face, s.normal, mirror_relief));
    vec3 r = reflect(-v, n);
    float into = dot(r, s.face);
    if (into < 0.05) {
        r = normalize(r + s.face * (0.05 - into));
    }
    vec3 from = scene + s.face * 0.04;
    float traced = smoothstep(0.5, 0.9, s.smoothness) * (1.0 - smoothstep(0.6 * see_far, see_far, away));
    // A look that ends on the ship it comes from sees the broad light in there, taken from over the sea.
    float sea;
    float aboard = ends_aboard(from, r, sea);
    traced *= 1.0 - aboard;
    vec3 light = vec3(0.0);
    if (traced < 1.0) {
        vec3 around = from;
        around.y += aboard * max(sea + 0.6 - (from.y + 2.0 * r.y), 0.0);
        light = light_around(vox_pos(around), from, r, s.sky) * (1.0 - traced);
    }
    if (traced > 0.0) {
        float rough = sqr(1.0 - s.smoothness);
        float dist;
        float pixel = 2.0 * away / (gbufferProjection[1][1] * render_size().y);
        vec3 seen = reflect_world(from, r, pixel, 0.03 + rough, 40.0, 56, dist);
        if (dist >= 40.0) {
            seen *= smoothstep(0.0, 0.4, s.sky); // a long dark hall doesn't end in sky
        }
        light += seen * traced;
    }
    // Metal shows its own colour before the sky's: brass under a blue sky stays gold, not green.
    light = mix(light, vec3(luminance(light)), 0.6 * s.metal);
    return light * share;
}

void main() {
    ivec2 texel = ivec2(gl_GlobalInvocationID.xy);
    if (any(greaterThanEqual(texel, ivec2(render_size())))) {
        return;
    }
    imageStore(colorimg10, texel, vec4(clamp(mirrored(texel), 0.0, 64.0), 1.0));
}
