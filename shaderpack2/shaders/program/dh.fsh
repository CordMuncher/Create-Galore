// Distant Horizons' terrain, water and other objects (see dh.vsh).
//
// It draws against a depth buffer of its own: its terrain before Minecraft's chunks, which then cover it, and its
// water after them, which nothing covers. So it only draws past the chunks Minecraft has (else its coarse copy shows
// through cave mouths and dug holes), and its water only past Minecraft's (taking over from it pixel by pixel over the
// last 16 blocks before the render distance) and never over anything of Minecraft's in front of it (the near shore).

#include "/lib/settings.glsl"
#include "/lib/motion.glsl"
#include "/lib/buffers.glsl"
#include "/lib/foliage.glsl"

uniform float far; // the render distance in blocks

in vec4 v_color;
in vec3 v_scene_pos;
in vec3 v_normal;
in vec2 v_light;
flat in int v_material;

#if defined PROGRAM_DH_WATER

#include "/lib/forward.glsl"
#include "/lib/water.glsl"
#include "/lib/water_shade.glsl"
#if defined SUNLIGHT
#include "/lib/sky_mirror.glsl"
#endif

uniform sampler2D depthtex0;
uniform sampler2D depthtex1;   // Minecraft's terrain without its water
uniform sampler2D dhDepthTex1; // its terrain without its water
uniform mat4 dhProjectionInverse;
uniform int isEyeInWater;
#ifdef WATER_REFRACTION
// It draws what lies under it itself, as Minecraft's water does (program/gbuffers.fsh), from the lit scene's copy
// (written by program/deferred_light.fsh): its alpha is 1.
#define DH_WATER_SEES_UNDER
uniform sampler2D colortex5;
#endif

// Where Minecraft's depth at this pixel puts its surface (scene space).
vec3 near_scene_at(float depth) {
    vec2 ndc = gl_FragCoord.xy / render_size() * 2.0 - 1.0;
    vec4 v = gbufferProjectionInverse * vec4(ndc, depth * 2.0 - 1.0, 1.0);
    return view_to_scene(v.xyz / v.w);
}

/* RENDERTARGETS: 0 */
layout(location = 0) out vec4 out_color; // premultiplied by its alpha, as Minecraft's water (see gbuffers.fsh)

void main() {
    if (outside_render_area(gl_FragCoord.xy) || !dh_water_takes(v_scene_pos, gl_FragCoord.xy, far)) {
        discard;
    }
    float distance_away = length(v_scene_pos);
    float near_depth = texelFetch(depthtex0, ivec2(gl_FragCoord.xy), 0).r;
    if (near_depth < 1.0 && length(near_scene_at(near_depth)) < distance_away - 0.5) {
        discard;
    }
    // The same water as near by (lib/water_shade.glsl, see shade_water in gbuffers.fsh): the waves a pixel can still
    // show this far off (the rest as roughness that spreads the sun's glint into a path), the sky mirrored, the sun
    // without the shadow map.
    vec3 to_eye = normalize(-v_scene_pos);
    bool inside = isEyeInWater == 1;
    vec3 face = normalize(v_normal);
    if (dot(face, to_eye) < 0.0) {
        face = -face;
    }
    Waves w;
    w.slope = vec2(0.0);
    w.seen = 0.0;
    w.rough = 0.0;
    w.swell = vec2(0.0);
    w.crest = 0.0;
    w.shape = 0.0;
    bool level = abs(face.y) > 0.5;
    float footprint = 0.0;
    vec3 road = vec3(0.0); // the sun's or the moon's light on the waves
    vec2 white = vec2(0.0); // the caps of the waves that break (foam_cover)
    if (level) {
        float caps;
        w = water_waves_seen(v_scene_pos, to_eye, smoothstep(0.5, 0.95, v_light.y), 1.0,
                             g_water.x * smoothstep(0.8, 0.9, v_light.y), footprint, caps);
        white = inside ? vec2(0.0) : foam_cover(water_local(v_scene_pos), caps, footprint);
    }
    WaterSurface surface = water_finish(w, level ? face : vec3(0.0, 1.0, 0.0), to_eye, inside);
    if (!level) {
        surface.n = face;
        surface.cos_v = max(dot(face, to_eye), 0.0);
        surface.fresnel = fresnel_dielectric(surface.cos_v, inside ? 1.0 / water_ior : water_ior);
    }
    vec3 n = surface.n;
    float cos_v = surface.cos_v;
    float fresnel = surface.fresnel * (1.0 - white.x); // foam is no mirror
    // How much of the sun or the moon gets there past the clouds and Minecraft's sky light (looked up once).
    float gate = forward_sky_gate(v_light.y);
    float clouds = cloud_shadow(v_scene_pos);
    vec3 light_here = forward_light(vec3(0.0, 1.0, 0.0), v_scene_pos, v_light, 1.0, vec3(gate * clouds));
    vec3 r = water_look(to_eye, n);
    vec3 crests = vec3(0.0);
#if defined SUNLIGHT
    r.y = inside ? -abs(r.y) : abs(r.y);
    // The sky mirrored wherever it is open to the sky, as the near water's traced reflection sees it there (a dim copy
    // of its own light only where Distant Horizons says the sky is mostly hidden).
    float open_sky = smoothstep(0.1, 0.5, v_light.y);
    vec3 reflected = inside ? light_here * 0.05
                            : mix(light_here * 0.05, reflect_sky(r, v_scene_pos, surface.soft), open_sky);
    if (!inside) {
        road = level ? water_road(w, to_eye, gate * road_reach(1.0, clouds)) * (1.0 - white.x) : vec3(0.0);
        crests = water_crest_glow(surface, to_eye, g_light_color.rgb * gate * clouds);
    }
#else
    vec3 reflected = light_here * 0.05;
#endif

    // What lies under it, as for the near water: Minecraft's floor where it has one behind the water (in the hand-over
    // stretch), else Distant Horizons', else 64 blocks of water.
    float thickness = 64.0;
    float near_under = texelFetch(depthtex1, ivec2(gl_FragCoord.xy), 0).r;
    vec3 near_floor = near_scene_at(near_under);
    float under = texelFetch(dhDepthTex1, ivec2(gl_FragCoord.xy), 0).r;
    if (near_under < 1.0 && length(near_floor) > distance_away) {
        thickness = distance(near_floor, v_scene_pos);
    } else if (under < 1.0) {
        vec2 ndc = (gl_FragCoord.xy - vec2(cg_dlss_jitter_x, cg_dlss_jitter_y)) / render_size() * 2.0 - 1.0;
        vec4 v = dhProjectionInverse * vec4(ndc, under * 2.0 - 1.0, 1.0);
        vec3 under_scene = view_to_scene(v.xyz / v.w);
        thickness = distance(under_scene, v_scene_pos);
    }
    vec3 extinction = water_view_extinction(v_color.rgb);
    float lit = smoothstep(0.02, 0.4, luminance(light_here));
    float depth = inside ? 0.0 : max(thickness, mix(2.0, 1.0, lit));
    vec3 through;
    vec3 glow = water_body(surface, light_here, extinction, depth, through) + crests;
    water_foam(white, surface.form, light_here, glow, through);
#ifdef DH_WATER_SEES_UNDER
    // Tinted by the water between, as the near water's floor is (not greyed by a single blend).
    vec3 under_light = textureLod(colortex5, gl_FragCoord.xy / window_size(), 0.0).rgb;
    out_color = vec4((under_light * through + glow) * (1.0 - fresnel) + reflected * fresnel + road, 1.0);
#else
    float kept = dot(through, vec3(0.3, 0.4, 0.3));
    out_color = vec4(glow * (1.0 - fresnel) + reflected * fresnel + road, 1.0 - kept * (1.0 - fresnel));
#endif
}

#else

#include "/lib/far_lights.glsl"
#include "/lib/lava_crust.glsl"
#include "/lib/far_slope.glsl"
#include "/lib/globals.glsl"

/* RENDERTARGETS: 1,2,3,4 */
layout(location = 0) out vec4 out_albedo;
layout(location = 1) out vec4 out_normal;
layout(location = 2) out vec4 out_light;
layout(location = 3) out vec4 out_material;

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
    vec2 light = v_light;
    vec3 color = v_color.rgb;
    vec4 crown = vec4(0.0); // leaves: which way they are lit from, and how deep in their crown they are
#ifdef PROGRAM_DH_TERRAIN
    // The meadows' and woods' patches of colour go on where Minecraft's own chunks end (program/gbuffers.vsh).
    if (v_material == DH_BLOCK_GRASS) {
        // The sides of its grass blocks are the brown of earth, and so far out a side is a line a pixel thin: every step
        // of a hill would be drawn in brown on green. They take a green as light as their brown instead.
        if (v_normal.y < 0.5) {
            vec3 green = vec3(0.74, 1.0, 0.6);
            color = mix(color, green * (luminance(color) / luminance(green)), 0.75);
        }
        color = meadow_green(color, gust_place(v_scene_pos));
    } else if (v_material == DH_BLOCK_LEAVES) {
        // Lit as the mass it is part of, with the sun through it, as the crowns in Minecraft's own chunks are
        // (program/gbuffers.fsh): else a wood turns dark and flat where they end.
        crown = crown_far(v_scene_pos, normalize(v_normal));
        color = leaf_green(color, gust_place(v_scene_pos)) * mix(vec3(1.0), vec3(0.84, 0.92, 0.98), crown.w);
    }
    // The lights of home (lib/far_lights.glsl): its lamps shine by how bright they are (it calls every block that gives
    // any light a lamp), in a warmer version of their colour, and lamplit walls show windows.
    if (v_material == DH_BLOCK_LAVA) {
        // The same lava as in Minecraft's own chunks (program/gbuffers.fsh).
        color = lava_color(v_normal.y > 0.5 ? lava_crust(v_scene_pos, frameTimeCounter, 0.6) : 0.6);
    } else if (v_material == DH_BLOCK_ILLUMINATED) {
        glow = smoothstep(0.55, 0.9, light.x);
        color = mix(color, linear_to_srgb(light_color_from_texture(srgb_to_linear(color)) * vec3(1.0, 0.72, 0.42)), glow);
    } else if (v_material == DH_BLOCK_WOOD || v_material == DH_BLOCK_METAL) {
        float window = far_windows(v_scene_pos, normalize(v_normal), light.x, light.y) * g_night;
        color = mix(color, vec3(1.0, 0.76, 0.45), window);
        glow = 0.42 * window;
    } else {
        light.x *= 0.8; // lamplight on far rock and earth stays a hint: what should shine out of the dark is a home
    }
#endif
#ifdef PROGRAM_DH_GENERIC
    // Its clouds come in Minecraft's cloud colour with no light of their own: white under the open sky.
    if (v_material == DH_BLOCK_UNKNOWN) {
        light = vec2(0.0, 1.0);
    }
#endif
    out_albedo = vec4(color, float(MAT_LOD) / 255.0);
    vec2 e = encode_normal(v_normal);
    out_normal = vec4(e, e);
#ifdef PROGRAM_DH_TERRAIN
    // Hillsides as slopes, not as stairs (lib/far_slope.glsl).
    if (v_material == DH_BLOCK_LEAVES) {
        out_normal.xy = encode_normal(crown.xyz);
    } else if (v_material != DH_BLOCK_WOOD && v_material != DH_BLOCK_METAL && glow <= 0.0) {
        out_normal.xy = encode_normal(far_slope(v_scene_pos, normalize(v_normal)));
    }
#endif
    // The third number of the material tells the deferred pass how much sun comes through: more than 0 only for leaves.
    bool leaves = dot(crown.xyz, crown.xyz) > 0.0;
    out_light = vec4(light, leaves ? mix(1.0, 0.55, crown.w) : 1.0, glow);
    out_material = vec4(v_material == DH_BLOCK_WATER ? 0.9 : 0.1, 0.0, leaves ? max(sqr(1.0 - crown.w), 0.01) : 0.0, drawing_code(1.0));
}

#endif
