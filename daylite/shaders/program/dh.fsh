// Distant Horizons' terrain, water and other objects (see dh.vsh).
//
// It draws against a depth buffer of its own: its terrain before Minecraft's chunks, which then cover it, and its water
// after them, which nothing covers. So it only draws past the chunks Minecraft has, and its water only past Minecraft's
// (taking over from it pixel by pixel over the last 16 blocks before the render distance) and never over anything of
// Minecraft's in front of it (the near shore).

#include "/lib/settings.glsl"
#include "/lib/motion.glsl"
#include "/lib/buffers.glsl"

in vec4 v_color;
in vec3 v_scene_pos;
in vec3 v_normal;
in vec2 v_light;
flat in int v_material;

#if defined PROGRAM_DH_WATER

#include "/lib/water_pass.glsl"
#if defined VOLUME_CLOUDS
#include "/lib/clouds.glsl"
#else
#define clouds_over(color, texel, dir, dist) (color)
#endif

uniform sampler2D depthtex0;
uniform sampler2D dhDepthTex1; // its terrain without its water
uniform mat4 dhProjectionInverse;
#ifdef WATER_REFRACTION
uniform sampler2D colortex5;
#endif

/* RENDERTARGETS: 0 */
layout(location = 0) out vec4 out_color; // premultiplied by its alpha, as Minecraft's water (see gbuffers.fsh)

vec3 scene_at(mat4 projection_inverse, float depth) {
    vec2 ndc = (gl_FragCoord.xy - vec2(cg_dlss_jitter_x, cg_dlss_jitter_y)) / render_size() * 2.0 - 1.0;
    vec4 v = projection_inverse * vec4(ndc, depth * 2.0 - 1.0, 1.0);
    return view_to_scene(v.xyz / v.w);
}

void main() {
    if (outside_render_area(gl_FragCoord.xy) || !dh_water_takes(v_scene_pos, gl_FragCoord.xy, far)) {
        discard;
    }
    float dist = length(v_scene_pos);
    ivec2 at = ivec2(gl_FragCoord.xy);
    float near_depth = texelFetch(depthtex0, at, 0).r;
    float under = 64.0;
    if (near_depth < 1.0) {
        float shore = length(scene_at(gbufferProjectionInverse, near_depth));
        if (shore < dist - 0.5) {
            discard;
        }
        under = shore - dist;
    } else {
        float dh_depth = texelFetch(dhDepthTex1, at, 0).r;
        under = dh_depth < 1.0 ? distance(scene_at(dhProjectionInverse, dh_depth), v_scene_pos) : 64.0;
    }
    WaterSpot spot;
    spot.scene = v_scene_pos;
    spot.face = normalize(v_normal);
    if (dot(spot.face, v_scene_pos) > 0.0) {
        spot.face = -spot.face;
    }
    spot.levels = v_light;
    spot.biome = v_color.rgb;
    spot.under = under;
    spot.near = false;
    vec3 through, n;
    vec3 dir = v_scene_pos / dist;
    vec3 own = shade_water(spot, through, n);
#ifdef WATER_REFRACTION
    out_color = vec4(clouds_over(air_over(own + texelFetch(colortex5, at, 0).rgb * through, dir, dist, 1.0), at, dir, dist), 1.0);
#else
    float kept = dot(through, vec3(0.3, 0.4, 0.3));
    out_color = vec4(clouds_over(air_over(own / max(1.0 - kept, 1e-3), dir, dist, 1.0), at, dir, dist) * (1.0 - kept), 1.0 - kept);
#endif
}

#else

#include "/lib/foliage.glsl"
#include "/lib/far_lights.glsl"
#include "/lib/lava_crust.glsl"
#include "/lib/far_slope.glsl"
#include "/lib/globals.glsl"

uniform float far; // the render distance in blocks

/* RENDERTARGETS: 1,2 */
layout(location = 0) out vec4 out_albedo;
layout(location = 1) out vec4 out_surface;

void main() {
    if (outside_render_area(gl_FragCoord.xy)) {
        discard;
    }
#ifdef PROGRAM_DH_TERRAIN
    // A chunk inside the render distance, where Minecraft's own chunks are (they are loaded in a cylinder).
    if (length(v_scene_pos.xz) < far - 16.0) {
        discard;
    }
#endif
    // Lava and lit blocks glow; its beacon beams too.
    float glow = v_material == DH_BLOCK_ILLUMINATED ? 1.0 : v_material == DH_BLOCK_LAVA ? lava_glow : 0.0;
    vec3 color = v_color.rgb;
    Surface s;
    s.material = MAT_LOD;
    s.face = normalize(v_normal);
    s.normal = s.face;
    s.block = v_light.x;
    s.sky = v_light.y;
    s.ao = 1.0;
    s.smoothness = 0.1;
    s.metal = 0.0;
    s.subsurface = 0.0;
    s.drawing = 1.0;
#ifdef PROGRAM_DH_TERRAIN
    // The meadows' and woods' patches of colour go on where Minecraft's own chunks end (program/gbuffers.vsh).
    if (v_material == DH_BLOCK_GRASS) {
        // The sides of its grass blocks are the brown of earth, and so far out a side is a line a pixel thin: they take a
        // green as light as their brown instead.
        if (v_normal.y < 0.5) {
            vec3 green = vec3(0.74, 1.0, 0.6);
            color = mix(color, green * (luminance(color) / luminance(green)), 0.75);
        }
        color = meadow_green(color, gust_place(v_scene_pos));
    } else if (v_material == DH_BLOCK_LEAVES) {
        // Lit as the mass it is part of, with the sun through it, as the crowns in Minecraft's own chunks are.
        vec4 crown = crown_far(v_scene_pos, s.face);
        color = leaf_green(color, gust_place(v_scene_pos)) * mix(vec3(1.0), vec3(0.84, 0.92, 0.98), crown.w);
        s.material = MAT_LOD_LEAVES;
        s.normal = crown.xyz;
        s.ao = mix(1.0, 0.55, crown.w);
        s.subsurface = sqr(1.0 - crown.w);
    }
    // The lights of home (lib/far_lights.glsl).
    if (v_material == DH_BLOCK_LAVA) {
        color = lava_color(v_normal.y > 0.5 ? lava_crust(v_scene_pos, frameTimeCounter, 0.6) : 0.6);
    } else if (v_material == DH_BLOCK_ILLUMINATED) {
        glow = smoothstep(0.55, 0.9, s.block);
        color = mix(color, linear_to_srgb(light_color_from_texture(srgb_to_linear(color)) * vec3(1.0, 0.72, 0.42)), glow);
    } else if (v_material == DH_BLOCK_WOOD || v_material == DH_BLOCK_METAL) {
        float window = far_windows(v_scene_pos, s.face, s.block, s.sky) * g_night;
        color = mix(color, vec3(1.0, 0.76, 0.45), window);
        glow = 0.42 * window;
    } else {
        s.block *= 0.8; // lamplight on far rock and earth stays a hint: what should shine out of the dark is a home
    }
    // Hillsides as slopes, not as stairs (lib/far_slope.glsl).
    if (v_material != DH_BLOCK_LEAVES && v_material != DH_BLOCK_WOOD && v_material != DH_BLOCK_METAL && glow <= 0.0) {
        s.normal = far_slope(v_scene_pos, s.face);
    }
#endif
#ifdef PROGRAM_DH_GENERIC
    // Its clouds come in Minecraft's cloud colour with no light of their own: white under the open sky.
    if (v_material == DH_BLOCK_UNKNOWN) {
        s.block = 0.0;
        s.sky = 1.0;
    }
#endif
    s.emission = clamp(glow, 0.0, 1.0);
    write_surface(color, s, out_albedo, out_surface);
}

#endif
