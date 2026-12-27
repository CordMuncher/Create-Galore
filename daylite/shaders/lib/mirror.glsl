// What shiny surfaces mirror: brass and copper on every level, polished floors, glazed tiles, ice and wet ground from
// SURFACE_DETAIL 1 on, puddles at 2. How much each mirrors is lib/surface_light.glsl's, which both packs share; what it
// sees there is Daylite's own, as Vector looks along every reflection through its copy of the world:
//
// - The broad light round the place, for all of them: the sky where it is open that way, else the light the place itself
//   gets, off things of a middling colour. Two reads, for the few pixels that mirror at all.
// - What is on the screen (screen_look), for the smoothest: all of them with SURFACE_REFLECTIONS, else only what stands as
//   smooth as a puddle. Twenty reads of the depth, and the scene as it was lit last frame, moved to where it is now. What
//   isn't on the screen comes from the broad light, and one eases into the other, so nothing ends at a hard edge.
//
// - The lamps, as highlights (lamp_highlights): the gold a lantern lays over a wet lawn or a polished floor. Only where the
//   coloured light is on, as only that knows where the lamps are.
//
// No random looks: the relief turns each texel its own way, which breaks a reflection up as real metal does, and holds still.

#if !defined LIB_MIRROR
#define LIB_MIRROR

#include "/lib/settings.glsl"
#include "/lib/gbuffer_read.glsl"
#include "/lib/surface_light.glsl"
#include "/lib/sky_mirror.glsl"
#include "/lib/motion.glsl"
#include "/lib/near_lamps.glsl"

// The sky a surface mirrors along r: its air and its clouds. The sun and the moon are the surface's highlight, and the
// stars are too faint to show in anything but water. spread: how far (radians) a rough surface scatters the look.
vec3 mirrored_sky(vec3 r, vec3 scene, float spread) {
    vec3 up = r.y >= 0.0 ? r : normalize(vec3(r.x, 1e-3, r.z));
#if defined SUNLIGHT
    vec3 c = sky_look(sky_air_seen(up), up);
#if defined VOLUME_CLOUDS && SURFACE_DETAIL >= 2
    vec4 clouds = mirror_clouds_at(up, scene, spread);
    c = c * clouds.a + clouds.rgb;
#endif
    return c;
#else
    return sky_light_on(up);
#endif
}

#ifdef SCENE_KEPT
uniform sampler2D colortex5; // the lit scene without the air, as this pass left it last frame

const float look_far = 48.0; // blocks
const int look_steps = 16;

// How far off (blocks, straight ahead) a depth is.
float ahead_of(float ndc_z) {
    return gbufferProjection[3][2] / (ndc_z + gbufferProjection[2][2]);
}

// What the screen shows along dir from a point (both view space). a: how much that is to be believed (0..1). lost: the look
// ends behind something, where nobody knows what it meets: in a room a wall, hardly ever the open sky.
//
// On the screen the look is a straight line, and its depth, as the depth buffer keeps it, runs evenly along it. So the steps
// are even on the screen, shorter near the start, and need no matrix. It has met something where the depth buffer lies
// between the depths two steps had; what lies well before both is a thing the look goes on behind.
vec4 screen_look(vec3 from, vec3 dir, out bool lost) {
    lost = false;
    float reach = look_far;
    if (dir.z > 0.0) {
        reach = min(reach, 0.9 * (-from.z - 0.05) / dir.z); // it stays before the camera
    }
    // A look that comes back at you sees the far side of things, which the screen doesn't have.
    float sure = 1.0 - smoothstep(0.1, 0.5, dir.z);
    if (reach <= 0.1 || sure <= 0.0) {
        return vec4(0.0);
    }
    vec4 a = gbufferProjection * vec4(from, 1.0);
    vec4 b = gbufferProjection * vec4(from + dir * reach, 1.0);
    vec3 p = a.xyz / a.w;
    vec3 way = b.xyz / b.w - p;
    vec2 to_edge = (sign(way.xy) - p.xy) / (abs(way.xy) + 1e-6) * sign(way.xy);
    float whole = min(1.0, min(to_edge.x, to_edge.y));
    vec2 size = render_size();
    vec2 jitter = vec2(cg_dlss_jitter_x, cg_dlss_jitter_y);
    float before = 0.0;
    float t = 0.0;
    float was = ahead_of(p.z);
    bool met = false;
    for (int i = 1; i <= look_steps; i++) {
        float k = float(i) / float(look_steps);
        t = whole * k * sqrt(k);
        vec3 q = p + way * t;
        float depth = texelFetch(depthtex0, ivec2(clamp((q.xy * 0.5 + 0.5) * size + jitter, vec2(0.0), size - 1.0)), 0).r;
        float now = ahead_of(q.z);
        float there = ahead_of(depth * 2.0 - 1.0);
        if (depth < 1.0 && !is_hand_depth(depth) && there < now && there > min(was, now) - 0.3) {
            met = true;
            break;
        }
        lost = depth < 1.0 && there < now;
        was = now;
        before = t;
    }
    if (!met) {
        return vec4(0.0);
    }
    lost = false;
    // To the spot itself, by halves.
    vec3 q = p + way * t;
    for (int i = 0; i < 4; i++) {
        float mid = 0.5 * (before + t);
        vec3 m = p + way * mid;
        float depth = texelFetch(depthtex0, ivec2((m.xy * 0.5 + 0.5) * size + jitter), 0).r;
        if (depth * 2.0 - 1.0 < m.z) {
            t = mid;
            q = m;
        } else {
            before = mid;
        }
    }
    vec4 v = gbufferProjectionInverse * vec4(q, 1.0);
    vec4 clip = previous_clip(view_to_scene(v.xyz / v.w), gbufferPreviousProjection);
    if (clip.w <= 0.0) {
        return vec4(0.0);
    }
    vec2 uv = clip.xy / clip.w * 0.5 + 0.5;
    vec2 edge = min(uv, 1.0 - uv);
    sure *= smoothstep(0.0, 0.08, min(edge.x, edge.y)) * (1.0 - smoothstep(0.7, 1.0, t));
    vec3 seen = texture(colortex5, clamp(uv, 0.5 / size, 1.0 - 0.5 / size) * render_scale()).rgb;
    return vec4(clamp(seen, 0.0, 64.0), sure);
}
#endif

// Whether a surface mirrors anything worth a look.
bool shines(Surface s) {
    return (s.smoothness > 0.3 || s.metal > 0.0) && !mat_thin(s.material) && s.emission <= 0.0;
}

// The lamps, as a shiny surface shows them, for a surface that gets this much of their light in all: each of the near ones
// (lib/near_lamps.glsl) stands for its part of it, in its own colour, and shines off the surface from where it is. (Not the
// ones a block knows, lib/lamp_list.glsl: those are four, and change from block to block, which would cut a glint in two.)
// Off the block's side, not its texture's relief: that would break the glint into single bright texels. And no sharper than
// a lamp is big.
vec3 lamp_highlights(Surface s, vec3 scene, vec3 v, vec3 light) {
#if defined COLORED_LIGHT
    light *= max(smoothstep(0.3, 0.55, s.smoothness), s.metal);
    if (max3(light) < 0.01) {
        return vec3(0.0);
    }
    s.normal = s.face;
    s.smoothness = min(s.smoothness, 0.82);
    vec3 shine = vec3(0.0);
    vec3 all = vec3(0.002);
    // (On a floor a lamp's glint lies towards the lamp, as its path does on the water.)
    for (uint left = s.face.y > 0.9 ? lamps_this_way(scene) : 0xffffu; left != 0u; left &= left - 1u) {
        vec3 lamp, color;
        if (!near_lamp(findLSB(left), lamp, color)) {
            break;
        }
        vec3 to_lamp = lamp - scene;
        float far2 = max(dot(to_lamp, to_lamp), 0.01);
        color /= far2 + light_soft_core;
        shine += color * highlight_of(s, v, to_lamp / sqrt(far2));
        all += color;
    }
    return light * (shine / all);
#else
    return vec3(0.0);
#endif
}

// The light a shiny surface mirrors towards v (unit, to you). around: the light the place itself gets (lamps and sky).
vec3 mirrored_light(Surface s, vec3 scene, vec3 v, vec3 around) {
    // The relief turns the look by a part of its tilt, so what is mirrored still reads; and never into the surface.
    vec3 n = normalize(mix(s.face, s.normal, mirror_relief));
    vec3 r = reflect(-v, n);
    float into = dot(r, s.face);
    if (into < 0.05) {
        r = normalize(r + s.face * (0.05 - into));
    }
    float open = vanilla_sky_share(s.sky) * smoothstep(-0.15, 0.35, r.y);
    vec3 light = around * 0.4;
    if (open > 0.0) {
        light = mix(light, mirrored_sky(r, scene, mix(0.5, 0.03, smoothstep(0.5, 0.9, s.smoothness))), open);
    }
#ifdef SCENE_KEPT
#ifdef SURFACE_REFLECTIONS
    float looked = smoothstep(0.5, 0.85, s.smoothness);
#else
    float looked = smoothstep(0.85, 0.93, s.smoothness);
#endif
    looked *= 1.0 - smoothstep(0.6 * 64.0, 64.0, length(scene));
    if (looked > 0.0) {
        vec3 from = (gbufferModelView * vec4(scene + s.face * 0.04, 1.0)).xyz;
        bool lost;
        vec4 seen = screen_look(from, mat3(gbufferModelView) * r, lost);
        if (lost) {
            seen = vec4(around * 0.4, 0.85);
        }
        light = mix(light, seen.rgb, seen.a * looked);
    }
#endif
    // Metal shows its own colour before the sky's: brass under a blue sky stays gold, not green.
    return mix(light, vec3(luminance(light)), 0.6 * s.metal);
}

#endif
