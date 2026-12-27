// Water as you see it: Minecraft's (program/gbuffers.fsh) and Distant Horizons' (program/dh.fsh) through one door, so the
// far sea is the same water as the near one. Its waves, its own colour, its crests and the road of light on it are
// lib/water_shade.glsl's, which both packs share; the ripples of what moves through it (lib/wakes.glsl) and what a
// propeller does to it (lib/water_wash.glsl) too. What it mirrors and what shows from under it is Daylite's own:
// - Every level mirrors the painted sky, the clouds (from their map, program/clouds.csh) and the skyline of the land behind
//   the water (lib/water_maps.glsl), each with a single read. Low is laid over what is under it by its alpha.
// - From Medium on it draws what is under it itself, bent by its waves, from the scene kept before the air went over it
//   (colortex5), and the land in the mirror takes its colours from the screen where it is in view.
// - From High on a look along the screen finds what really stands there: the dock, the ship, the trees on the shore. Where
//   the screen has nothing (its edges, what is behind something else), the skyline carries on, so nothing in the mirror
//   ends in a line.
// Nothing here is noise: a pixel's look is the same in every frame until the waves or you move.

#if !defined LIB_WATER_PASS
#define LIB_WATER_PASS

#include "/lib/settings.glsl"
#include "/lib/light.glsl"
#include "/lib/air.glsl"
#include "/lib/sky_mirror.glsl"
#include "/lib/water_shade.glsl"
#include "/lib/wakes.glsl"
#include "/lib/water_wash.glsl"
#include "/lib/water_maps.glsl"

uniform sampler2D depthtex1;  // the world without what is see-through
#if defined DISTANT_HORIZONS || defined PROGRAM_DH_WATER
uniform sampler2D dhDepthTex1; // Distant Horizons' land without its water
uniform mat4 dhProjection;
uniform mat4 dhProjectionInverse;
#endif
#ifdef WATER_REFRACTION
uniform sampler2D colortex5;
#endif

struct WaterSpot {
    vec3 scene;     // where (scene space)
    vec3 face;      // the way its face looks, on your side
    vec2 levels;    // Minecraft's block and sky light
    vec3 biome;     // the biome's water colour (sRGB)
    float under;    // how much water lies behind it along the look (blocks)
    bool near;      // Minecraft's own: within reach of the wakes and the shadow map
};

// --- The waves -------------------------------------------------------------------------------------------------------

// The ring that spreads from where you went into or out of the water (program/frame.csh).
vec2 splash_ring(vec3 world) {
    vec4 s = g_splash;
    float age = frameTimeCounter - s.w;
    age += age < 0.0 ? 3600.0 : 0.0;
    if (age > 1.75 || abs(world.y - s.y) > 0.6) {
        return vec2(0.0);
    }
    vec2 d = world.xz - s.xz;
    float r = length(d);
    float x = r - 2.0 * age;
    float env = exp(-x * x / (0.15 * 0.15)) * (1.0 - age / 1.75);
    return d / max(r, 1e-3) * cos(TAU * x / 0.2) * env * 0.6;
}

// Falling water, for the upright faces of water: strands that tear and run down. How much of it is white (x) and how full
// of air it is (y), as foam_cover gives it for a level one, and how thick the strand is (z, about 1: for its light).
// (Vector knows where a fall starts and lands and stretches its strands by that; here they fall at one speed.)
vec3 fall_strands(vec3 scene_pos, vec3 face, float footprint) {
    float across = dot(water_local(scene_pos), vec2(abs(face.z), abs(face.x))) + 0.37 * (face.x + 2.0 * face.z);
    float y = float(cameraPositionInt.y & 255) + cameraPositionFract.y + scene_pos.y;
    float down = frameTimeCounter * 1.2 + y / 6.0;
    vec4 wide = textureLod(cg_cloud_noise, vec3(across * 287.0 / 1024.0, 0.17, down * 0.35), 0.0);
    float strand = wide.a;
    float fine = 1.0 - smoothstep(0.08, 0.3, footprint);
    if (fine > 0.0) {
        strand = mix(strand, 0.45 * strand + 0.55 * textureLod(cg_cloud_noise, vec3(across * 922.0 / 1024.0 + 0.3 * wide.r, 0.63, down * 0.65), 0.0).g, fine);
    }
    float hole = clamp((strand - 0.5) * 2.4 + 0.5, 0.0, 1.0);
    const float amount = 0.45;
    return vec3(0.84 * smoothstep(hole * 0.75, hole * 0.75 + 0.5, amount), 0.85, 1.25 - 0.5 * hole);
}

// The waves there as a look sees them: lib/water_shade.glsl's water_waves_seen, with the gusts, the chop and the swell's
// room from the map of the wind instead of worked out here.
Waves waves_on_water(vec3 scene, vec3 to_eye, float open, float rain, out float footprint, out float caps) {
    float far_off = length(scene);
    float grazing = abs(to_eye.y);
    footprint = far_off * pixel_angle() * pow(max(grazing, 0.01), -0.8);
#if defined SUNLIGHT
    vec3 wind = wind_on_water(scene);
#else
    const vec3 wind = vec3(1.0);
#endif
    float strength = WATER_WAVES * mix(0.3, 1.0, open) * wind.y;
    vec2 local = water_local(scene);
    float shape = smoothstep(18.0, 64.0, far_off);
#if WATER_QUALITY >= 1
    float relief = shape * (1.0 - smoothstep(80.0, 260.0, far_off)) * smoothstep(0.03, 0.12, grazing);
    if (relief > 0.0 && wind.z > 0.1 && to_eye.y > 0.0) {
        local += to_eye.xz / max(grazing, 0.12) * relief * wave_height(local, strength, wind.z);
    }
#endif
    float gust = mix(clamp(wind.x, 0.8, 1.05), wind.x, smoothstep(16.0, 96.0, far_off));
    Waves w = water_waves(local, strength, wind.z, rain, footprint, mix(1.0, gust, open), 0.45 * shape);
    w.shape = shape;
    caps = wave_caps(w.swell, strength * gust, wind.z, footprint, local);
    float flatter = mix(0.5, 1.0, smoothstep(0.0, 0.25, grazing));
    w.slope *= flatter;
    w.rough += w.seen * (1.0 - flatter * flatter);
    return w;
}

// --- The light -------------------------------------------------------------------------------------------------------

// How much of the sun gets to the water past the land: one soft look at the shadow map (a wave throws the edge of a shadow
// about further than four more would smooth it), and past the map the lie of the land.
float sun_on_water(vec3 scene, vec2 slope, float sky, bool near) {
    float beyond = sun_by_sky_light(sky);
    vec2 land = far_sun(scene);
#if defined SHADOW_MAP
    if (near) {
        vec3 at = scene + vec3(slope.x, 0.12, slope.y);
        vec3 clip = (shadowProjection * vec4((shadowModelView * vec4(at, 1.0)).xyz, 1.0)).xyz;
        float fade = smoothstep(0.75, 0.98, length(clip.xy));
        if (fade < 1.0) {
            vec3 c = shadow_warp_clip(clip) * 0.5 + 0.5;
            float lit = texture(shadowtex1HW, c) * smoothstep(0.05, 0.3, sky) * land.y;
            return mix(lit, beyond * land.x, fade);
        }
    }
#endif
    return beyond * land.x;
}

// --- What it mirrors -------------------------------------------------------------------------------------------------

// The clouds from their map (lib/sky_mirror.glsl has its layout), blended by the hardware. It wraps round due east: there
// the last column and the first are blended by hand.
vec4 mirror_look(vec2 at, ivec2 origin, ivec2 size) {
    vec2 whole = 1.0 / vec2(sky_atlas_size);
    at.y = clamp(at.y, 0.0, float(size.y) - 1.0) + 0.5;
    vec4 c = textureLod(cg_sky_tex, (vec2(origin) + vec2(clamp(at.x + 0.5, 0.5, float(size.x) - 0.5), at.y)) * whole, 0.0);
    if (at.x < 0.0 || at.x > float(size.x) - 1.0) {
        float f = at.x < 0.0 ? at.x + 1.0 : at.x - float(size.x) + 1.0; // 0 the last column .. 1 the first
        vec4 last = textureLod(cg_sky_tex, (vec2(origin) + vec2(float(size.x) - 0.5, at.y)) * whole, 0.0);
        vec4 first = textureLod(cg_sky_tex, (vec2(origin) + vec2(0.5, at.y)) * whole, 0.0);
        c = mix(last, first, f);
    }
    return c;
}

#if defined SUNLIGHT
// The sky as water mirrors it, and its clouds. spread: how far (radians) the waves too fine to see scatter the look.
vec3 mirrored_sky(vec3 r, vec3 from, float spread) {
    vec3 c = sky_on_water(r);
#if defined VOLUME_CLOUDS
    if (clouds_here()) {
        // Where the look gets to the clouds' height, from the point the map was worked out at.
        vec3 p = vec3(from.x, from.y + cameraPosition.y - mirror_sea, from.z);
        float h = cloud_layer() + mirror_clouds - mirror_sea;
        vec3 d = p.y < h ? normalize(p + r * ((h - p.y) / max(r.y, 1e-3))) : r;
        float soft = smoothstep(0.03, 0.25, spread);
        // (Half way soft, both are asked; most water is one or the other.)
        vec4 clouds = vec4(0.0);
        if (soft < 0.95) {
            clouds = mirror_look(mirror_place(d, mirror_size), mirror_origin, mirror_size);
        }
        if (soft > 0.05) {
            vec4 smooth_clouds = mirror_look(mirror_place(d, mirror_soft_size), mirror_soft_origin, mirror_soft_size);
            clouds = soft < 0.95 ? mix(clouds, smooth_clouds, soft) : smooth_clouds;
        }
        vec3 all_of = c * clouds.a + clouds.rgb;
        // A cloud brighter than the sky round it stands out less in the water (lib/sky_mirror.glsl).
        float over = clamp(luminance(all_of) / max(luminance(c), 1e-5) - 1.0, 0.0, 1.0);
        c = mix(c, all_of, mix(1.0, mirror_cloud_share, over));
    }
#endif
    return c;
}

// A thing in the mirror, dist blocks from the water, under the haze of that way (lib/haze.glsl's, with the sky that is
// mirrored behind it for the air's colour).
vec3 mirrored_through_air(vec3 color, vec3 behind, float dist) {
    if (dist < 24.0) {
        return color;
    }
    float thick = haze_run_level(dist) * haze_thickness();
    return color * exp(-thick * haze_takes) + behind * (1.0 - exp(-thick * haze_gives));
}

#if WATER_QUALITY >= 1
const float mirrored_most = 1.5; // nothing in the mirror is brighter than a lit wall: a lamp's few texels would sparkle

vec3 no_sparkle(vec3 c) {
    return c / max(1.0, max3(c) / mirrored_most);
}

// How far before you the scene is at a pixel (blocks along the middle of the view), 1e6 for the sky. lod: Distant
// Horizons' land.
float scene_ahead(ivec2 at, out bool lod) {
    lod = false;
    float d = texelFetch(depthtex1, at, 0).r;
    if (d < 1.0) {
        return gbufferProjection[3][2] / (d * 2.0 - 1.0 + gbufferProjection[2][2]) * -1.0;
    }
#ifdef DISTANT_HORIZONS
    d = texelFetch(dhDepthTex1, at, 0).r;
    if (d < 1.0) {
        lod = true;
        return dhProjection[3][2] / (d * 2.0 - 1.0 + dhProjection[2][2]) * -1.0;
    }
#endif
    return 1e6;
}
#endif

// The land in the mirror: what of the look it hides (a) and its colour before the air. behind: the sky there.
vec4 mirrored_land(vec3 scene, vec3 r, float spread, vec3 behind, out float far_off) {
    Skyline land = skyline_behind(scene, r);
    far_off = land.far_off;
    float up = r.y / max(length(r.xz), 1e-3);
    float soft = 0.012 + 0.25 * spread;
    float cover = smoothstep(-soft, soft, land.rise - up);
    // Right behind the water the map's 4 blocks are too coarse to be a shore.
    cover *= smoothstep(6.0, 20.0, land.far_off);
    if (cover <= 0.0) {
        return vec4(0.0);
    }
    // Woods and rock as a painter lays them in from memory: a dark green low down, a paler stone high up, lit from the side
    // you see.
    float y = scene.y + cameraPosition.y + up * far_off;
    vec3 paint = mix(vec3(0.050, 0.078, 0.036), vec3(0.115, 0.112, 0.108), smoothstep(100.0, 190.0, y));
    float turned = 0.5 - 0.5 * dot(normalize(r.xz + vec2(1e-5)), normalize(g_light_dir.xz + vec2(1e-5)));
    vec3 color = paint * (g_sky_side.rgb + g_light_color.rgb * (0.12 + 0.5 * turned) * smoothstep(0.0, 0.2, g_light_dir.y));
#if WATER_QUALITY >= 1
    // Its real colours, where it is in view: the look meets the land somewhat before the skyline. What stands there on the
    // screen must be about as far off, else it is something in between.
    vec3 q = scene + r * (0.8 * far_off / max(length(r.xz), 0.1));
    vec4 clip = gbufferProjection * (gbufferModelView * vec4(q, 1.0));
    vec2 ndc = clip.xy / max(clip.w, 1e-3);
    float inside = clip.w > 0.0 ? 1.0 - smoothstep(0.85, 0.98, max(abs(ndc.x), abs(ndc.y))) : 0.0;
    if (inside > 0.0) {
        vec2 at = (ndc * 0.5 + 0.5) * render_size();
        bool lod;
        float ahead = scene_ahead(ivec2(at), lod);
        inside *= smoothstep(0.3, 0.6, ahead / clip.w) * (ahead < 1e5 ? 1.0 : 0.0);
        if (inside > 0.0) {
            color = mix(color, no_sparkle(textureLod(colortex5, at / window_size(), 0.0).rgb), inside);
        }
    }
#endif
    return vec4(color, cover);
}

#if WATER_QUALITY >= 2

#if WATER_QUALITY == 3
const int screen_looks = 28;
#else
const int screen_looks = 16;
#endif

// What you hold is drawn squeezed into the front of the depth buffer: it is no part of the world.
const float hand_reach = 0.5 + 0.5 * MC_HAND_DEPTH;

struct ScreenLook {
    vec3 color;
    float hit;     // 1 found something, less towards the screen's edges
    float knows;   // 1 where the screen can say what is there at all, a thing or the open sky
    float dist;    // blocks from the water to it
};

// What a look mirrored off the water at scene finds along the screen.
//
// A straight look is a straight line on the screen, from where it leaves the water to the point it is heading for, and the
// depth the buffer would hold for it runs evenly along that line, for Minecraft's depth buffer and for Distant Horizons'
// alike. So each step is one read and one comparison, with no matrix. The steps are even on the screen, a little shorter at
// the start: a block is then found or missed by how big it looks, whatever its distance. A step that has gone behind
// something is halved four times; if the look is still well behind it there, it went past behind a post or a railing, and
// goes on: taking all that lies behind a thing for solid would smear it down the water.
ScreenLook look_along_screen(vec3 scene, vec3 r, float spread, float far_water) {
    ScreenLook l;
    l.color = vec3(0.0);
    l.hit = 0.0;
    l.knows = 0.0;
    l.dist = 0.0;
    vec3 from = (gbufferModelView * vec4(scene, 1.0)).xyz;
    vec3 way = mat3(gbufferModelView) * r;
    // Where it is heading: the point it runs towards for ever, or, for one that comes back over your head, where it passes
    // the plane of your eye.
    bool away = way.z < -0.02;
    vec3 to = away ? way : from + way * ((-0.1 - from.z) / max(way.z, 0.02) * 0.9);
    vec4 a = gbufferProjection * vec4(from, 1.0);
    vec4 b = gbufferProjection * vec4(to, away ? 0.0 : 1.0);
    vec3 a3 = a.xyz / a.w;
    vec3 b3 = b.xyz / b.w;
    vec2 size = render_size();
    vec2 jitter = vec2(cg_dlss_jitter_x, cg_dlss_jitter_y);
    vec3 p0 = vec3((a3.xy * 0.5 + 0.5) * size + jitter, a3.z * 0.5 + 0.5);
    vec3 p1 = vec3((b3.xy * 0.5 + 0.5) * size + jitter, b3.z * 0.5 + 0.5);
#ifdef DISTANT_HORIZONS
    vec4 da = dhProjection * vec4(from, 1.0);
    vec4 db = dhProjection * vec4(to, away ? 0.0 : 1.0);
    vec2 dh = vec2(da.z / da.w, db.z / db.w) * 0.5 + 0.5;
#endif
    // Up to the screen's edge.
    vec3 run = p1 - p0;
    vec2 room = mix((size - 1.0 - p0.xy) / max(run.xy, 1e-3), (p0.xy - 1.0) / max(-run.xy, 1e-3), lessThan(run.xy, vec2(0.0)));
    float most = clamp(min(room.x, room.y), 0.0, 1.0);
    int looks = far_water > 0.5 ? screen_looks / 2 : screen_looks;
    float last = 0.0;
    bool was_behind = false;
    bool sky = false;
    for (int i = 1; i <= looks; i++) {
        float x = float(i) / float(looks);
        float t = most * x * (0.55 + 0.45 * x);
        vec3 p = p0 + run * t;
        float d = texelFetch(depthtex1, ivec2(p.xy), 0).r;
        bool lod = false;
        float z = p.z;
#ifdef DISTANT_HORIZONS
        if (d >= 1.0) {
            d = texelFetch(dhDepthTex1, ivec2(p.xy), 0).r;
            z = mix(dh.x, dh.y, t);
            lod = true;
        }
#endif
        sky = d >= 1.0;
        bool behind = d < z && d > hand_reach;
        if (behind && !was_behind) {
            float lo = last;
            float hi = t;
            for (int k = 0; k < 4; k++) {
                float mid = 0.5 * (lo + hi);
                vec3 m = p0 + run * mid;
                float md = texelFetch(depthtex1, ivec2(m.xy), 0).r;
                float mz = m.z;
#ifdef DISTANT_HORIZONS
                if (lod && md >= 1.0) {
                    md = texelFetch(dhDepthTex1, ivec2(m.xy), 0).r;
                    mz = mix(dh.x, dh.y, mid);
                }
#endif
                if (md < mz) {
                    hi = mid;
                } else {
                    lo = mid;
                }
            }
            vec3 h = p0 + run * hi;
            // How far before you the look is there, and what the screen shows.
            float w = away ? a.w / max(1.0 - hi, 1e-4) : 1.0 / mix(1.0 / a.w, 1.0 / b.w, hi);
            bool l2;
            float shown = scene_ahead(ivec2(h.xy), l2);
            if (w - shown < 0.6 + (l2 ? 0.25 : 0.06) * w) {
                vec2 uv = h.xy / size;
                vec2 edge = min(uv, 1.0 - uv);
                l.hit = smoothstep(0.0, 0.07, min(edge.x, edge.y));
                l.knows = l.hit;
                l.dist = max(w - a.w, 0.0) / max(-way.z, 0.05);
                l.dist = min(l.dist, 4000.0);
                // The waves too fine to see draw it out along the look: a few reads over that stretch.
                vec2 stretch = normalize(run.xy + vec2(0.0, 1e-3)) * min(spread * l.dist / max(w, 1.0) / pixel_angle(), 40.0);
#if WATER_QUALITY == 3
                const int reads = 4;
#else
                const int reads = 2;
#endif
                for (int k = 0; k < reads; k++) {
                    vec2 at = clamp(h.xy + stretch * ((float(k) + 0.5) / float(reads) - 0.35), vec2(1.0), size - 1.0);
                    l.color += no_sparkle(textureLod(colortex5, at / window_size(), 0.0).rgb);
                }
                l.color /= float(reads);
                return l;
            }
        }
        was_behind = behind;
        last = t;
    }
    // It ran out: into the sky before the screen's edge (then the sky is what is there), over the edge, or behind something.
    float to_edge = 1.0 - smoothstep(0.8, 1.0, 1.0 / max(min(room.x, room.y), 1.0));
    l.knows = was_behind ? 0.0 : to_edge * (sky ? 1.0 : 0.0);
    l.dist = 1e5;
    return l;
}
#endif

// All the water mirrors in the open air. from: scene space; r: the mirrored look.
vec3 mirrored(vec3 from, vec3 r, float spread) {
    vec3 sky_there = mirrored_sky(r, from, spread);
    float far_off;
    vec4 land = mirrored_land(from, r, spread, sky_there, far_off);
    vec3 c = mix(sky_there, mirrored_through_air(land.rgb, sky_there, far_off), land.a);
#if WATER_QUALITY >= 2
    ScreenLook seen = look_along_screen(from, r, spread, smoothstep(96.0, 128.0, length(from)));
    c = mix(c, sky_there, seen.knows * (1.0 - seen.hit));
    c = mix(c, mirrored_through_air(seen.color, sky_there, seen.dist), seen.hit);
#endif
    return c;
}
#else
vec3 mirrored(vec3 from, vec3 r, float spread) {
    return sky(r, false);
}
#endif

// --- All of it -------------------------------------------------------------------------------------------------------

// What the water gives of its own (its light, its foam, what it mirrors, the road), with through: how much of what lies
// under it still shows. n: its surface's normal.
vec3 shade_water(WaterSpot spot, out vec3 through, out vec3 n) {
    vec3 to_eye = normalize(-spot.scene);
    float distance_away = length(spot.scene);
    bool inside = isEyeInWater == 1;
    bool side = abs(spot.face.y) <= 0.5;
    float footprint = 0.0;
    vec2 cover = vec2(0.0); // foam: how white it is, and how full of air
    Waves w;
    w.slope = vec2(0.0);
    w.seen = 0.0;
    w.rough = 0.0;
    w.swell = vec2(0.0);
    w.crest = 0.0;
    w.shape = 0.0;
    WaterSurface surface;
    if (!side) {
        float foam;
        float rain = g_water.x * smoothstep(0.8, 0.9, spot.levels.y);
        w = waves_on_water(spot.scene, to_eye, smoothstep(0.5, 0.95, spot.levels.y), rain, footprint, foam);
        if (spot.near) {
#ifdef RAIN_RINGS
            if (rain > 0.0) {
                w.slope += rain_rings(water_local(spot.scene), rain * (1.0 - smoothstep(10.0, 35.0, distance_away)), footprint, w.rough);
            }
#endif
            w.slope += splash_ring(spot.scene + cameraPosition);
            if (wake_idle() < wake_rest) {
                vec3 wide = wide_wake(spot.scene);
                w.slope += wake_slope(spot.scene) + wide.xy;
                foam = max(foam, wide.z);
            }
            WaterWash blown = wash_on_water(spot.scene);
            if (blown.press > 0.0) {
                float kept = 1.0 - 0.75 * blown.press;
                w.slope = w.slope * kept + blown.slope * (1.0 - smoothstep(0.15, 0.5, footprint));
                w.seen *= kept * kept;
                w.crest *= kept;
                w.rough += 0.02 * blown.press;
                foam = max(foam, blown.spray);
            }
            // Where it meets the land it has a soft pale edge, wider as each wave runs up and thin as it draws back.
            float edge = spot.under * abs(to_eye.y);
            if (edge < 0.5 && !inside) {
                float lap = 0.5 + 0.5 * sin(TAU * frameTimeCounter / 6.0 + 0.35 * (spot.scene.x + cameraPosition.x) + 0.21 * (spot.scene.z + cameraPosition.z));
                foam = max(foam, (0.18 + 0.3 * lap) * (1.0 - smoothstep(0.04, 0.14 + 0.3 * lap, edge)) * smoothstep(0.3, 0.7, spot.levels.y));
            }
        }
        cover = inside ? vec2(0.0) : foam_cover(water_local(spot.scene), foam, footprint);
        surface = water_finish(w, spot.face, to_eye, inside);
    } else {
        surface = water_finish(w, vec3(0.0, 1.0, 0.0), to_eye, inside);
        surface.n = spot.face;
        surface.cos_v = max(dot(spot.face, to_eye), 0.0);
        surface.fresnel = fresnel_dielectric(surface.cos_v, inside ? 1.0 / water_ior : water_ior);
        if (spot.near) {
            vec3 fall = fall_strands(spot.scene, spot.face, distance_away * pixel_angle());
            cover = inside ? 0.5 * fall.xy : fall.xy;
            surface.form = vec3(fall.z);
        }
    }
    n = surface.n;
    float fresnel = surface.fresnel * (1.0 - cover.x); // foam is no mirror

    // The light on it, and how much of the sun gets there.
    vec3 lit_face = side ? normalize(spot.face + vec3(0.0, 1.0, 0.0)) : vec3(0.0, 1.0, 0.0);
    float land = 0.0;
    float clouds = 0.0;
#if defined SUNLIGHT
    land = spot.levels.y > 0.05 ? sun_on_water(spot.scene, w.slope, spot.levels.y, spot.near) : 0.0;
    clouds = land > 0.0 ? cloud_shadow(spot.scene) : 0.0;
#endif
    vec3 light_here = forward_light(lit_face, spot.scene, spot.levels, 1.0, vec3(land * clouds));

    vec3 shown;
    if (inside) {
        // From under it, past the bright window to the sky, the surface mirrors the deep water below.
        vec3 r = reflect(-to_eye, n);
        shown = water_inside(vec3(0.0), vec3(r.x, -abs(r.y), r.z), 48.0, water_light_around(float(eyeBrightnessSmooth.y) / 240.0));
    } else {
        vec3 r = water_look(to_eye, n);
        r.y = max(abs(r.y), 0.01);
        shown = light_here * 0.05;
        float open = spot.near ? vanilla_sky_share(spot.levels.y) : smoothstep(0.1, 0.5, spot.levels.y);
        if (open > 0.0) {
            shown = mix(shown, mirrored(spot.scene, normalize(r), surface.soft), open);
        }
    }

    vec3 road = vec3(0.0);
    vec3 crests = vec3(0.0);
#if defined SUNLIGHT
    if (!inside && spot.levels.y > 0.05) {
        road = side ? vec3(0.0) : water_road(w, to_eye, road_reach(land, clouds) * smoothstep(0.05, 0.3, spot.levels.y)) * (1.0 - cover.x);
        crests = water_crest_glow(surface, to_eye, g_light_color.rgb * land * clouds);
    }
#endif

    float lit = smoothstep(0.02, 0.4, luminance(light_here));
    float depth = inside ? 0.0 : max(spot.under, mix(2.0, 1.0, lit));
    vec3 glow = water_body(surface, light_here, water_view_extinction(spot.biome), depth, through) + crests;
    water_foam(cover, surface.form, light_here, glow, through);
    through *= 1.0 - fresnel;
    return glow * (1.0 - fresnel) + shown * fresnel + road;
}

#endif
