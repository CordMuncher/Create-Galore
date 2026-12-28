// The one pass over the whole frame: every surface in the G-buffer lit (lib/light.glsl), the sky and its clouds behind
// them, and the air over it all (lib/air.glsl), into colortex0. What is see-through comes after it and lights itself.

#include "/lib/settings.glsl"
#define READ_COLORED_LIGHT
#define LAMPS_CAST
#define READ_SURROUNDINGS
#include "/lib/gbuffer_read.glsl"
#include "/lib/light.glsl"
#include "/lib/hand_light.glsl"
#include "/lib/foliage.glsl"
#include "/lib/corners.glsl"
#include "/lib/mirror.glsl"
#include "/lib/body_shade.glsl"
#include "/lib/far_lights.glsl"
#include "/lib/far_slope.glsl"
#include "/lib/air.glsl"
#include "/lib/bad_frame.glsl"

uniform sampler2D colortex0; // light added before this pass (glowing eyes, the enchantment glint)
#ifdef VOLUME_CLOUDS
#include "/lib/clouds.glsl"
#endif
#if defined SUNLIGHT || defined WORLD_END
layout(rgba32f) uniform image2D cg_globals_img; // only g_hand_sun is written here
uniform float frameTime;
#endif

#ifdef SCENE_KEPT
/* RENDERTARGETS: 0,5 */
layout(location = 0) out vec4 out_color;
layout(location = 1) out vec4 out_scene; // before the air, for the water to look into (lib/water_pass.glsl)
#else
/* RENDERTARGETS: 0 */
layout(location = 0) out vec4 out_color;
#endif

#if defined SUNLIGHT || defined WORLD_END
// How much of the sun reaches you, for the hand (lib/hand_light.glsl), eased over a quarter of a second. One pixel works
// it out for the frame.
void find_hand_sun() {
    float open = float(eyeBrightnessSmooth.y) / 240.0;
    vec3 reach = vec3(0.0);
    vec3 t, b;
    basis(g_light_dir.xyz, t, b);
    for (int i = 0; i < 4; i++) {
        float a = TAU * (float(i) + 0.5) / 4.0;
        // Past your own body.
        reach += 0.25 * sun_through((t * cos(a) + b * sin(a)) * 0.45, vec3(0.0, 1.0, 0.0), open, 2.0);
    }
    reach *= cloud_shadow(vec3(0.0));
    vec3 was = imageLoad(cg_globals_img, ivec2(11, 0)).rgb;
    bool usable = all(greaterThanEqual(was, vec3(0.0))) && all(lessThanEqual(was, vec3(4.0)));
    vec3 now = usable ? mix(reach, was, exp(-frameTime / 0.25)) : reach;
    if (all(greaterThanEqual(now, vec3(0.0))) && all(lessThanEqual(now, vec3(4.0)))) {
        imageStore(cg_globals_img, ivec2(11, 0), vec4(now, 0.0));
    }
}
#endif

// Hot texels burn in a deeper version of their own colour: a torch's pale yellow flame orange, a soul flame cyan.
vec3 burning(vec3 color, float emission) {
    if (emission > 0.0) {
        float top = max(max3(color), 1e-4);
        color = mix(color, pow(color / top, vec3(1.6)) * top, smoothstep(0.0, 0.5, emission));
    }
    return color;
}

vec3 light_surface(Surface s, vec3 scene, bool lod, ivec2 texel) {
    float dist = length(scene);
    vec3 v = -scene / max(dist, 1e-3);
    vec3 n = s.normal;
    bool thin = mat_thin(s.material);
#if defined SUNLIGHT
    if (!lod && (s.material == MAT_BLOCK || s.material == MAT_SNOW)) {
        n = far_slope(scene, n);
    }
#endif
    LightParts parts;
    bool aboard = s.aboard || s.material == MAT_ENTITY || s.material == MAT_MACHINE; // (what may stand on a ship)
    parts.block = lamps_on(scene, s.face, n, s.block, true, aboard) * lit_room(dist, vec2(s.block, s.sky), g_night);
#ifdef HAND_LIGHT
    parts.block = max(parts.block, held_light_on(dist, n, v));
#endif
    vec3 water_over_it = sky_down_to(scene, s.sky);
    vec3 open_sky = sky_light_on(n);
    if (thin) {
        open_sky = mix(open_sky, g_sky_side.rgb, 0.5); // half of what lights a leaf comes through it
    }
    Around place = Around(0.0, 1.0, vec3(0.0), 1.0);
    if (!lod) {
        // (A crown's leaves point every way: all read what lies round the same spot, or each would have a light of its own.)
        place = around_at(scene, s.material == MAT_LEAVES ? vec3(0.0) : s.face, n);
        if (thin) {
            place.sent *= 0.5; // a crown is mostly lit by its own leaves, and those before this one stand in the way
        } else if (s.material == MAT_ENTITY) {
            place.sky = max(place.sky, 0.8); // the nook a mob stands in doesn't turn it into a silhouette
        }
    }
    parts.sky = light_in_shade(open_sky, n, s.albedo, s.sky, place) * water_over_it;
    parts.minimum = minimum_light(s.sky, dist) + night_vision_light();
    parts.sun = vec3(0.0);
    vec3 reach = vec3(0.0);
#if defined SUNLIGHT || defined WORLD_END
    vec3 l = g_light_dir.xyz;
    float facing = sun_facing(n, l);
    if (thin) {
        facing = mix(facing, 1.0, 0.15); // its normal is its mass's, which the light wraps round softly
    } else if (s.material == MAT_SNOW) {
        facing = mix(facing, sqrt(facing), 0.5); // light goes round in snow: its hollows stay bright
    } else if (s.material == MAT_ENTITY) {
        facing = 0.25 + 0.75 * max(dot(n, l), 0.0);
    }
    if (facing > 0.0) {
#if defined SHADOW_MAP
        reach = lod ? vec3(sun_through_far(scene, s.sky))
                    : sun_through(scene, s.face, s.sky, s.material == MAT_LEAVES ? 1.0 : s.material == MAT_PLANT ? 0.5 : 0.0);
#else
        reach = vec3(lod ? sun_through_far(scene, s.sky) : mix(sun_through_far(scene, s.sky), sun_by_place(place.sun, s.sky), place.known));
        if (s.material == MAT_LEAVES) {
            // A crown shades most of its own inside: cells of 2 blocks see too much of the sun there. Further off, where no
            // grid knows better, its far side.
            reach *= mix(smoothstep(-0.2, 0.7, dot(n, l)), smoothstep(0.4, 1.0, place.sun), place.known);
        }
#endif
        reach *= cloud_shadow(scene);
#if !defined SHADOW_MAP
        reach *= water_over_it; // (the shadow map knows the water the sun comes through)
#endif
        parts.sun = g_light_color.rgb * facing * shadow_edge(reach);
    }
#endif
    float ao = mix(1.0, s.ao, AO_STRENGTH);
    float corners = 1.0;
    if (!lod && s.material != MAT_ENTITY) {
        // (A cylinder is a fuller shape than a mob with its legs: a little gets past.)
        vec2 bodies = body_shade(scene, s.face, g_light_dir.xyz);
        reach *= 1.0 - 0.9 * bodies.x;
        parts.sun *= 1.0 - 0.9 * bodies.x;
        ao *= 1.0 - 0.35 * bodies.y;
    }
#if AO_QUALITY >= 1
    if (!lod && !thin && s.material != MAT_ENTITY) {
        corners = mix(1.0, corners_at(texel, -(gbufferModelView * vec4(scene, 1.0)).z), AO_STRENGTH);
    }
#endif
    parts.shade = ao * side_shade(n);
    parts.glow = s.emission * 4.0;

#if DEBUG_VIEW == 1
    return s.albedo;
#elif DEBUG_VIEW == 2
    return srgb_to_linear(n * 0.5 + 0.5);
#elif DEBUG_VIEW == 3
    return reach;
#elif DEBUG_VIEW == 4
    return parts.block;
#elif DEBUG_VIEW == 5
    return vec3(ao * corners);
#elif DEBUG_VIEW == 6
    return parts.sky;
#elif DEBUG_VIEW == 7
    return vec3(s.block, s.sky, s.emission);
#elif DEBUG_VIEW == 8
    return place.sent;
#elif DEBUG_VIEW == 9
    return vec3(place.sky, place.sun, place.known);
#endif

    // Detail lives in the light (ART.md, rule 4): where only the sky's light reaches, a texture's light and dark come
    // closer together, so the shade reads as broad quiet masses and the sunlit side as the drawn one.
    float soft_light = luminance(parts.sky) * pow(parts.shade, 2.2) + 0.004;
    float quiet = soft_light / (luminance(mix_light(parts)) + 0.004);
    vec3 paint = s.albedo * pow(s.drawing, -0.35 * clamp(quiet, 0.0, 1.0));
    if (s.material == MAT_LEAVES) {
        // Blossom in the shade: pink under blue light comes out violet, so there its own colour holds back and it stays
        // blossom. In the sun it keeps all of it.
        float pink = smoothstep(0.02, 0.1, paint.b - paint.g) * smoothstep(0.35, 0.9, quiet);
        paint = mix(paint, luminance(paint) * vec3(1.08, 1.0, 0.9), 0.5 * pink);
    }
    // What a shiny surface mirrors is taken off its paint in the same measure (lib/mirror.glsl).
    vec3 share = shines(s) ? mirror_share(s, v) : vec3(0.0);
    paint *= 1.0 - mix(max3(share), 0.55, s.metal);
    vec3 color = lit_color(parts, burning(paint, s.emission), night_strength(s.sky, parts.sky), s.block);
    if (max3(share) > 0.0) {
        color += share * mirrored_light(s, scene, v, parts.sky * parts.shade + lamp_light(parts.block));
    }
#if defined COLORED_LIGHT
    if (shines(s)) {
        // (Also where you look steeply down and the floor mirrors too little to show anything fainter than a lamp.)
        color += mix(vec3(1.0), s.albedo, s.metal) * lamp_highlights(s, scene, v, lamp_light(parts.block));
    }
#endif
#if defined SUNLIGHT
    if (thin) {
        color += g_light_color.rgb * shadow_edge(reach) * leaf_glow(s.albedo, v, l) * s.subsurface;
    }
#endif
#if defined SUNLIGHT || defined WORLD_END
    if (!lod && s.smoothness > 0.2 && max3(reach) > 0.0) {
        color += g_light_color.rgb * reach * mix(vec3(1.0), s.albedo, s.metal) * highlight_of(s, v, l);
    }
    if (s.material == MAT_SNOW && max3(reach) > 0.0) {
        color += g_light_color.rgb * reach * snow_sparkle(scene, s.face, v, l);
    }
#endif
    return color * corners;
}

void main() {
    ivec2 texel = ivec2(gl_FragCoord.xy);
#if defined SUNLIGHT || defined WORLD_END
    if (texel == ivec2(0)) {
        find_hand_sun();
    }
#endif
    out_color = vec4(0.0, 0.0, 0.0, 1.0);
#ifdef SCENE_KEPT
    out_scene = out_color;
#endif
    if (outside_render_area(gl_FragCoord.xy)) {
        return;
    }
    vec3 view;
    int shows = pixel_shows(texel, view);
    vec3 added = texelFetch(colortex0, texel, 0).rgb;
    vec3 scene = view_to_scene_pos(view);
    float dist = shows == 0 ? 1e4 : length(scene);
    vec3 dir = normalize(shows == 0 ? mat3(gbufferModelViewInverse) * view : scene);
    vec3 color;
    vec4 clouds = vec4(0.0, 0.0, 0.0, 1.0);
#if defined VOLUME_CLOUDS && DEBUG_VIEW == 0
    // The clouds over the sky, and those before the land where you look from among them or over them.
    bool cloudy = shows == 0 || cameraPosition.y > cloud_bottom() || cameraPosition.y + scene.y > cloud_bottom();
    if (cloudy) {
        clouds = clouds_seen(texel, dir, shows == 0 ? cloud_far_sky : dist);
    }
#endif
    if (shows == 0) {
        color = (clouds.a > 0.0 ? sky(dir, true) : vec3(0.0)) + added;
    } else {
        Surface s = surface_at(texel);
        if (s.material == MAT_HAND && DEBUG_VIEW == 0) {
            color = burning(s.albedo * (1.0 - 0.25 * s.metal), s.emission) * hand_light(s.normal, vec2(s.block, s.sky), s.emission) + added;
            out_color.rgb = color;
#ifdef SCENE_KEPT
            out_scene.rgb = color;
#endif
            return;
        }
        color = light_surface(s, scene, shows == 2, texel) + added;
        // One pixel whose light can't be worked out stays one: kept in colortex5, next frame's mirrors and the water would
        // pass it on.
        if (bad_value(color)) {
            color = vec3(0.0);
            note_bad(BAD_BEFORE_DLSS);
        }
    }
#if DEBUG_VIEW != 0
    out_color.rgb = color;
    return;
#endif
#ifdef SCENE_KEPT
    out_scene.rgb = color;
#endif
#if defined VOLUME_CLOUDS && DEBUG_VIEW == 0
    if (cloudy) {
        color = (shows == 0 ? color : air_over(color, dir, dist, 1.0)) * clouds.a + clouds.rgb * (shows == 0 ? 1.0 : eyes_reach(dist));
        out_color.rgb = shows == 0 ? air_over(color, dir, dist, 0.0) : color;
        return;
    }
#endif
    out_color.rgb = air_over(color, dir, dist, shows == 0 ? 0.0 : 1.0);
}
