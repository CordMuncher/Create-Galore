// Water as you see it: Minecraft's (program/gbuffers.fsh) and Distant Horizons' (program/dh.fsh) through one door, so the
// far sea is the same water as the near one. Its waves, its own colour, its crests and the road of light on it are
// lib/water_shade.glsl's, which both packs share; the ripples of what moves through it (lib/wakes.glsl) and what a
// propeller does to it (lib/water_wash.glsl) too. What it mirrors and what shows from under it is Daylite's own:
// - Every level mirrors the painted sky with its clouds, and the skyline of the land behind the water, each with a single
//   read of a small map (lib/water_maps.glsl). Low is laid over what is under it by its alpha.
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
#include "/lib/water_shade.glsl"
#include "/lib/wakes.glsl"
#include "/lib/water_wash.glsl"
#include "/lib/water_maps.glsl"
#include "/lib/near_lamps.glsl"
#include "/lib/world.glsl"

uniform sampler2D depthtex1;  // the world without what is see-through
uniform sampler2D colortex4;  // and what each thing in it is (lib/buffers.glsl)
#if defined DISTANT_HORIZONS || defined PROGRAM_DH_WATER
uniform sampler2D dhDepthTex1; // Distant Horizons' land without its water
uniform mat4 dhProjection;
uniform mat4 dhProjectionInverse;
#endif
#ifdef WATER_REFRACTION
uniform sampler2D colortex5;
#endif
#if defined COLORED_LIGHT && !defined COLORED_LIGHT_HERE
uniform sampler3D cg_glow_tex; // the coloured light (lib/colored_light.glsl)
#endif

struct WaterSpot {
    vec3 scene;     // where (scene space)
    vec3 face;      // the way its face looks, on your side
    vec2 levels;    // Minecraft's block and sky light
    vec3 biome;     // the biome's water colour (sRGB)
    float under;    // how much water lies behind it along the look (blocks)
    float tall;     // an upright face: how high it is (blocks)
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

// Whether what shows at a pixel, water and glass left out, is an entity: a mob, a boat.
bool entity_at(ivec2 at) {
    return (int(texelFetch(colortex4, at, 0).a * 255.0 + 0.5) & 15) == MAT_ENTITY;
}

// Whether something stands out of the water at a spot (its place on the screen, clip space), as far as the screen can tell:
// what is drawn there is about as far off as the spot itself, not the bed behind it, nor something far before it. (Not a
// mob or a boat: the foam below keeps to the blocks' edges, and by a boat that lies across one it is a white square.)
bool stands_there(vec4 clip) {
    vec2 at = clip.xy / clip.w;
    if (clip.w < 0.1 || max(abs(at.x), abs(at.y)) > 0.995) {
        return false;
    }
    ivec2 texel = ivec2((at * 0.5 + 0.5) * render_size());
    float shown = gbufferProjection[3][2] / (texelFetch(depthtex1, texel, 0).r * 2.0 - 1.0 + gbufferProjection[2][2]);
    return shown < clip.w + 0.25 && shown > clip.w - 0.8 && !entity_at(texel);
}

// The soft pale edge water has where it meets the land, a dock or a post, wider as each wave runs up and thin as it draws
// back. Edges are the blocks', so it is enough to look just past the two sides of its block that a spot is nearest to, and
// past the corner between them (or the foam would break off square where the land turns). In a pond nothing runs up, and it
// has only a trace. Nor does anything run up out of water that doesn't fill its block (a stream spreading over a field): its
// thin end lies on the ground, and a line of foam round it is a white hem.
// Round a floor that only lies on the water (a dock's deck between its posts, a raft) it is a trace too: a wave runs on
// under it. That the block copy tells (what is past its edge a block lower), as from above the floor hides it.
// (Vector keeps a map of the shore for this, out of its copy of the blocks.)
bool water_under(vec3 scene_pos, ivec3 beside) {
    uint w = grid_word(cameraPositionInt + ivec3(floor(cameraPositionFract + scene_pos - vec3(0.0, 0.01, 0.0))) + beside);
    return w != 0u && (palette_word(w & 0xffffu, 0u) & PAL_WATER) != 0u;
}
#if WATER_QUALITY == 0
const float shore_reach = 28.0;
#else
const float shore_reach = 48.0;
#endif
float shore_edge(WaterSpot spot, float distance_away, float room) {
    vec2 f = fract(cameraPositionFract.xz + spot.scene.xz) - 0.5;
    vec2 gap = 0.5 - abs(f); // from here to the block's nearer sides
    float lap = 0.5 + 0.5 * sin(TAU * frameTimeCounter / 6.0 + 0.35 * (spot.scene.x + cameraPosition.x) + 0.21 * (spot.scene.z + cameraPosition.z));
    float wide = 0.2 + 0.28 * lap;
    float full = smoothstep(0.7, 0.86, fract(cameraPositionFract.y + spot.scene.y - 0.01)); // (a full one stands 0.89 high)
    if (min(gap.x, gap.y) >= wide || full <= 0.0) {
        return 0.0;
    }
    // (Level with the block's top, where a floor over the water ends too, and a hand's breadth in.)
    vec4 here = gbufferProjection * (gbufferModelView * vec4(spot.scene + vec3(0.0, 0.11, 0.0), 1.0));
    vec4 past_x = gbufferProjection * vec4(gbufferModelView[0].xyz, 0.0) * ((gap.x + 0.1) * (f.x < 0.0 ? -1.0 : 1.0));
    vec4 past_z = gbufferProjection * vec4(gbufferModelView[2].xyz, 0.0) * ((gap.y + 0.1) * (f.y < 0.0 ? -1.0 : 1.0));
    float off = wide;
    vec4 across = vec4(0.0); // from here past the block's other side
    ivec3 beside = ivec3(0); // the block past the side it is, one lower
    if (gap.x < wide && stands_there(here + past_x)) {
        off = gap.x;
        across = past_x * (-(1.1 - gap.x) / (gap.x + 0.1));
        beside = ivec3(f.x < 0.0 ? -1 : 1, -1, 0);
    }
    if (gap.y < off && stands_there(here + past_z)) {
        off = gap.y;
        across = past_z * (-(1.1 - gap.y) / (gap.y + 0.1));
        beside = ivec3(0, -1, f.y < 0.0 ? -1 : 1);
    }
    if (off < wide && stands_there(here + across)) {
        full *= 0.15; // a ditch: no wave comes up in it
    }
    float corner = length(gap);
    if (corner < off && stands_there(here + past_x + past_z)) {
        off = corner;
        beside = ivec3(f.x < 0.0 ? -1 : 1, -1, f.y < 0.0 ? -1 : 1);
    }
    if (off < wide && water_under(spot.scene, beside)) {
        full *= 0.25;
    }
    return full * (1.0 - off / wide) * (0.5 + 0.25 * lap) * mix(0.5, 1.0, room) * smoothstep(0.3, 0.7, spot.levels.y)
            * (1.0 - smoothstep(0.6 * shore_reach, shore_reach, distance_away));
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

// lib/waves.glsl's water_waves, the same waves worked out with half the arithmetic: it is the dearest part of open water.
// Low leaves out the finest band (it counts as roughness) and the open sea's two longest.
Waves waves_at(vec2 local, float strength, float swell, float rain, float footprint, float gust, float sharp) {
    const float way_len = length(vec2(wind_way));
    vec2 q = vec2(local.x * float(wind_way.x) + local.y * float(wind_way.y), local.y * float(wind_way.x) - local.x * float(wind_way.y));
    float long_ones = swell * swell * swell;
    Waves w;
    w.slope = vec2(0.0);
    w.seen = 0.0;
    w.rough = 0.0;
    w.swell = vec2(0.0);
    w.crest = 0.0;
    w.shape = 0.0;
#if WATER_QUALITY == 0
    const int last = 5;
    w.rough = sqr(wave_steep[6] * strength * gust * mix(1.0, wave_rain[6], rain));
#else
    const int last = wave_bands_all - 1;
#endif
    for (int k = 0; k <= last; k++) {
        bool is_long = k < 3 || k >= 7;
        float steep = wave_steep[k] * strength;
        steep *= k >= 7 ? long_ones : k >= 3 ? gust * (1.0 + (wave_rain[k] - 1.0) * rain) : k == 0 ? swell
                : k == 1 ? 0.35 + 0.65 * swell : 0.7 + 0.3 * swell;
        float t = clamp(footprint * (8.0 * way_len / wave_span[k] / 0.33) - 0.12 / 0.33, 0.0, 1.0);
        float shown = 1.0 - t * t * (3.0 - 2.0 * t);
        float spread = steep * steep;
        w.rough += spread - shown * spread;
        w.seen += k >= 7 ? 0.0 : shown * spread;
        steep *= shown * wave_tex_peak;
        if (steep <= 1e-4) {
            continue;
        }
        vec2 swing = vec2(TAU * fract(frameTimeCounter * (wave_swings[k] / 3600.0)));
        swing = sin(swing + vec2(0.0, 0.5 * PI));
        vec4 v = textureLod(cg_water_waves, wave_uv(q, k), 0.0);
        // (Its bytes are 0..1 for -1..1: the half they are off is taken out of the turned sum at once.)
        float off = swing.x + swing.y;
        vec2 s = 2.0 * (v.xy * swing.y + v.zw * swing.x) - off;
        float up = 2.0 * (v.z * swing.y - v.x * swing.x) - (swing.y - swing.x);
        w.crest += up * steep * (is_long ? 1.0 : 0.35);
        s *= steep * clamp(1.0 + sharp * wave_tex_peak * up, 0.3, 1.8);
        w.slope += (k & 1) == 0 ? s : vec2(s.x, -s.y);
        if (is_long) {
            w.swell += (k & 1) == 0 ? s : vec2(s.x, -s.y);
        }
    }
    // Back to the world's x and z.
    const vec2 along = vec2(wind_way) / way_len;
    w.slope = along * w.slope.x + vec2(-along.y, along.x) * w.slope.y;
    w.swell = along * w.swell.x + vec2(-along.y, along.x) * w.swell.y;
    return w;
}

// The waves there as a look sees them: lib/water_shade.glsl's water_waves_seen, with the gusts, the chop and the swell's
// room from the maps instead of worked out here.
Waves waves_on_water(vec3 scene, vec3 to_eye, float open, float rain, WaterWeather wind, out float footprint, out float caps) {
    float far_off = length(scene);
    float grazing = abs(to_eye.y);
    footprint = far_off * pixel_angle() * pow(max(grazing, 0.01), -0.8);
    float strength = WATER_WAVES * mix(0.3, 1.0, open) * wind.chop;
    vec2 local = water_local(scene);
    float shape = smoothstep(18.0, 64.0, far_off);
#if WATER_QUALITY >= 1
    float relief = shape * (1.0 - smoothstep(80.0, 260.0, far_off)) * smoothstep(0.03, 0.12, grazing);
    if (relief > 0.0 && wind.room > 0.1 && to_eye.y > 0.0) {
        local += to_eye.xz / max(grazing, 0.12) * relief * wave_height(local, strength, wind.room);
    }
#endif
    float gust = mix(clamp(wind.gust, 0.8, 1.05), wind.gust, smoothstep(16.0, 96.0, far_off));
    Waves w = waves_at(local, strength, wind.room, rain, footprint, mix(1.0, gust, open), 0.45 * shape);
    w.shape = shape;
    caps = wave_caps(w.swell, strength * gust, wind.room, footprint, local);
    float flatter = mix(0.5, 1.0, smoothstep(0.0, 0.25, grazing));
    w.slope *= flatter;
    w.rough += w.seen * (1.0 - flatter * flatter);
    return w;
}

// --- The light -------------------------------------------------------------------------------------------------------

// How much of the sun gets to the water past the land: one soft look at the shadow map (a wave throws the edge of a shadow
// about further than four more would smooth it), and past the map the lie of the land (far_land).
float sun_on_water(vec3 scene, vec2 slope, float sky, bool near, float far_land) {
    float beyond = sun_by_sky_light(sky);
#if defined SHADOW_MAP
    if (near) {
        vec3 at = scene + vec3(slope.x, 0.12, slope.y);
        vec3 clip = (shadowProjection * vec4((shadowModelView * vec4(at, 1.0)).xyz, 1.0)).xyz;
        float fade = smoothstep(0.75, 0.98, length(clip.xy));
        if (fade < 1.0) {
            float lit = texture(shadowtex1HW, shadow_warp_clip(clip) * 0.5 + 0.5) * smoothstep(0.05, 0.3, sky);
            beyond = mix(lit, beyond, fade);
        }
    }
#endif
    return beyond * far_land;
}

// The lamps' light on the water as a whole, its foam and what floats in it. With coloured light, theirs: read once, between the
// blocks over the spot, where a wall would ask nine times (lib/colored_light.glsl). Water has no corners to get wrong.
vec3 lamps_over_water(vec3 scene, float level) {
    // (Half of what a floor would take: all of it turns the water round a lit dock to teal.)
    vec3 light = 4.0 * compress_light(0.5 * lamp_by_level(level, vec3(0.0, 1.0, 0.0)));
#if defined COLORED_LIGHT && WATER_QUALITY >= 2
    vec3 p = scene + cameraPositionFract + vec3(0.0, 0.6, 0.0);
    vec3 size = vec3(VOX_X, VOX_Y, VOX_X);
    vec3 room = size * 0.5 - 2.0 - abs(p);
    float trust = smoothstep(0.0, 12.0, min(room.x, min(room.y, room.z)));
    if (trust > 0.0) {
        // (Clamped, so the volume's two sides aren't mixed where its slots wrap round.)
        vec3 slot = clamp(mod(p + vec3(grid_slot(cameraPositionInt)), size), vec3(0.5), size - 0.5);
        vec4 near = textureLod(cg_glow_tex, slot / (size * vec3(2.0, 1.0, 1.0)), 0.0);
        // (A whole block beside it holds no light: only the open ones count.)
        light = mix(light, 3.5 * compress_light(near.rgb * (0.6 / clamp(near.a, 0.25, 1.0))), trust);
    }
#endif
    return light;
}

#if defined COLORED_LIGHT
// The near lamps' paths of light on it (lib/near_lamps.glsl): each one's mirror image, drawn out towards you by the waves,
// worked out from how their slopes are spread (n: the surface's normal with the waves a pixel shows; rough: the variance
// of the rest), so it is there in every frame, where a look off the water would only meet so small a thing now and then.
vec3 lamp_paths(vec3 scene, vec3 to_eye, vec3 n, float rough, float fresnel) {
    vec3 sum = vec3(0.0);
    vec2 slope = n.xz / max(n.y, 0.1);
    float spread = rough + 0.004;
    for (uint left = lamps_this_way(scene); left != 0u; left &= left - 1u) {
        vec3 lamp, light;
        if (!near_lamp(findLSB(left), lamp, light)) {
            break;
        }
        vec3 to = lamp - scene;
        float d2 = dot(to, to);
        // How far aside of the way to the lamp this is, against how far its path can reach: at that it has run out.
        float aside = abs(lamp.x * scene.z - lamp.z * scene.x) / max(length(lamp.xz) * length(scene.xz) * lamp_path_reach(lamp), 1e-3);
        if (to.y <= 0.0 || d2 > 1600.0 || aside > 1.0) {
            continue;
        }
        vec3 h = normalize(to * inversesqrt(d2) + to_eye); // the tilt that mirrors the lamp to you
        vec2 off = h.xz / max(h.y, 1e-3) - slope;
        float share = exp(-dot(off, off) / spread) / (PI * spread);
        float strength = 30.0 / (d2 + 30.0) * share / (4.0 * max(dot(n, to_eye), 0.05) * sqr(sqr(max(h.y, 0.1))));
        // Never brighter than the lamp's own mirror image, and in a deeper, yellower version of its colour: the water's
        // blue is under it, which would else turn amber to pink.
        light *= light / max(max3(light), 1e-4) * vec3(1.0, 1.35, 0.4); // (Vector's, so both shores look alike)
        sum += light * (1.0 - exp(-strength)) * (1.0 - smoothstep(900.0, 1600.0, d2)) * (1.0 - smoothstep(0.7, 1.0, aside));
    }
    // From afar, where water mirrors the most and a whole row of lamps falls into one spot, it stays under their own
    // brightness.
    sum *= 2.0 * fresnel;
    return sum / (1.0 + 1.2 * max3(sum));
}
#endif

// --- What it mirrors -------------------------------------------------------------------------------------------------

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
        return gbufferProjection[3][2] / (d * 2.0 - 1.0 + gbufferProjection[2][2]);
    }
#ifdef DISTANT_HORIZONS
    d = texelFetch(dhDepthTex1, at, 0).r;
    if (d < 1.0) {
        lod = true;
        return dhProjection[3][2] / (d * 2.0 - 1.0 + dhProjection[2][2]);
    }
#endif
    return 1e6;
}
#endif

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

#if defined SUNLIGHT
// The sky and its clouds along a mirrored look. spread: how far (radians) the waves too fine to see scatter it.
vec3 mirrored_sky(vec3 r, vec3 from, float spread) {
    // Followed from its own spot on the water up to the clouds' height, and the map read towards where it gets there: so
    // each stretch of water mirrors the clouds over it, and they hold still on it as you climb or drop.
    float h = cloud_layer() + 30.0 - from.y - cameraPosition.y;
    vec3 d = h > 0.0 ? normalize(vec3(from.x, max(from.y + cameraPosition.y - 63.0, 0.0), from.z) + r * (h / max(r.y, 1e-3))) : r;
    return sky_on_water(d, smoothstep(0.03, 0.25, spread));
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

// The land in the mirror as a painter sets it down. A tone darker and quieter than the land itself, so the water stays one
// thing: a sunlit meadow on a blue sea is a yellow stain. And under a high cliff the water keeps some of the sky over it,
// the higher up the look goes: all of the cliff, true to the last block, would leave it dead. What stands close by (a
// dock, a ship, the trees on the bank) is mirrored whole, in its own colours.
vec3 land_tone(vec3 c, float dist) {
    float far_off = smoothstep(12.0, 48.0, dist);
    return mix(c, mix(vec3(luminance(c)), c, 0.6) * vec3(0.66, 0.74, 0.78), far_off);
}

// Close before you, where each wave is a shape, only the sky is in its back, whatever stands beyond the bay: the long pale
// strokes that makes are what the water lives by, and with the land's dark in them it lies there like blue paint.
float land_kept(vec3 from, vec3 r, float dist) {
    float up = r.y / max(length(r.xz), 1e-3);
    float down_on_it = max(-from.y, 0.0) / max(length(from.xz), 1e-3);
    float lost = max(0.85 * smoothstep(0.22, 0.55, up), 0.95 * smoothstep(0.1, 0.24, down_on_it));
    return 1.0 - lost * smoothstep(12.0, 48.0, dist);
}

// The land in the mirror: what of the look it hides (a) and its colour before the air.
vec4 mirrored_land(vec3 scene, WaterPlace place, vec3 r, float spread, out float far_off) {
    Skyline land = skyline_behind(place, scene, r);
    far_off = land.far_off;
    float up = r.y / max(length(r.xz), 1e-3);
    float soft = 0.012 + 0.25 * spread;
    float cover = smoothstep(-soft, soft, land.rise - up);
    // Right behind the water the map's 4 blocks are too coarse to be a shore.
    cover *= smoothstep(6.0, 20.0, land.far_off) * land_kept(scene, r, land.far_off);
    if (cover <= 0.0) {
        return vec4(0.0);
    }
    // Woods and rock as a painter lays them in from memory: a dark green low down, a paler stone high up, lit from the side
    // you see.
    float y = scene.y + cameraPosition.y + up * far_off;
    vec3 paint = mix(vec3(0.046, 0.074, 0.040), vec3(0.115, 0.112, 0.108), smoothstep(100.0, 190.0, y));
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

// All the water mirrors in the open air. from: scene space; r: the mirrored look; fresnel: how much of a mirror it is there
// (looked at from above it is next to none, and the look along the screen is saved).
vec3 mirrored(vec3 from, WaterPlace place, vec3 r, float spread, float fresnel) {
    vec3 sky_there = mirrored_sky(r, from, spread);
    float far_off;
    vec4 land = mirrored_land(from, place, r, spread, far_off);
    vec3 c = mix(sky_there, mirrored_through_air(land_tone(land.rgb, far_off), sky_there, far_off), land.a);
#if WATER_QUALITY >= 2
    float worth = smoothstep(0.0215, 0.026, fresnel);
    if (worth > 0.0) {
        ScreenLook seen = look_along_screen(from, r, spread, smoothstep(96.0, 128.0, length(from)));
        c = mix(c, sky_there, seen.knows * (1.0 - seen.hit) * worth);
        if (seen.hit > 0.0) {
            vec3 there = mirrored_through_air(land_tone(seen.color, seen.dist), sky_there, seen.dist);
            c = mix(c, mix(sky_there, there, land_kept(from, r, seen.dist)), seen.hit * worth);
        }
    }
#endif
    return c;
}
#else
vec3 mirrored_sky(vec3 r, vec3 from, float spread) {
    return sky(r, false);
}

vec3 mirrored(vec3 from, WaterPlace place, vec3 r, float spread, float fresnel) {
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
    WaterPlace place = water_place(spot.scene);
#if defined SUNLIGHT
    WaterWeather weather = weather_on_water(place);
#else
    const WaterWeather weather = WaterWeather(1.0, 1.0, 1.0, 1.0, 1.0);
#endif
    if (!side) {
        float foam;
        float rain = g_water.x * smoothstep(0.8, 0.9, spot.levels.y);
        w = waves_on_water(spot.scene, to_eye, smoothstep(0.5, 0.95, spot.levels.y), rain, weather, footprint, foam);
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
            if (!inside && distance_away < shore_reach) {
                foam = max(foam, shore_edge(spot, distance_away, weather.room));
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
            // Water falls where it fills its block. The low sides of a stream that spreads over a field are only its thin end:
            // white, they were a hem all round it.
            float falls = smoothstep(0.65, 0.85, spot.tall);
            if (falls > 0.0) {
                vec3 fall = fall_strands(spot.scene, spot.face, distance_away * pixel_angle());
                cover = (inside ? 0.5 : 1.0) * falls * fall.xy;
                surface.form = vec3(mix(1.0, fall.z, falls));
            } else {
                surface.fresnel = min(surface.fresnel, 0.02);
            }
        }
    }
    n = surface.n;
    float fresnel = surface.fresnel * (1.0 - cover.x); // foam is no mirror

    // The light on it, and how much of the sun gets there.
    vec3 lit_face = side ? normalize(spot.face + vec3(0.0, 1.0, 0.0)) : vec3(0.0, 1.0, 0.0);
    float land = 0.0;
    float clouds = 0.0;
#if defined SUNLIGHT
    land = spot.levels.y > 0.05 ? sun_on_water(spot.scene, w.slope, spot.levels.y, spot.near, weather.land) : 0.0;
    clouds = weather.clouds;
#endif
    vec3 light_here = forward_light(lit_face, spot.scene, lamps_over_water(spot.scene, spot.levels.x), spot.levels, 1.0, vec3(land * clouds));

    vec3 shown;
    if (inside) {
        // From under it, past the bright window to the sky, the surface mirrors the deep water below and the bed in it.
        vec3 r = reflect(-to_eye, n);
        r.y = -max(abs(r.y), 0.02);
        vec3 lit_water = water_light_around(float(eyeBrightnessSmooth.y) / 240.0);
        float dist;
        vec3 bed = bed_in_mirror(spot.scene, r, dist);
        shown = water_inside(bed, r, dist, lit_water);
#if WATER_QUALITY >= 2
        ScreenLook seen = look_along_screen(spot.scene, r, surface.soft, 0.0);
        if (seen.hit > 0.0) {
            shown = mix(shown, water_inside(seen.color, r, seen.dist, lit_water), seen.hit);
        }
#endif
    } else {
        vec3 r = water_look(to_eye, n);
        r.y = max(abs(r.y), 0.01);
        shown = light_here * 0.05;
        float open = spot.near ? vanilla_sky_share(spot.levels.y) : smoothstep(0.1, 0.5, spot.levels.y);
        if (open > 0.0) {
            shown = mix(shown, mirrored(spot.scene, place, normalize(r), surface.soft, fresnel), open);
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

#if defined COLORED_LIGHT
#if defined SUNLIGHT
    // By day the light all round leaves nothing of them. (As with lamp_beside, but before sunrise there is still a path.)
    float day = vanilla_sky_share(spot.levels.y) * luminance(g_sky_up.rgb + g_light_color.rgb * land * clouds);
    float dark = mix(1.0 / (1.0 + sqr(day / lamp_pales)), 1.0, g_night);
#else
    const float dark = 1.0;
#endif
    if (!inside && !side && spot.near && dark > 0.02) {
        road += lamp_paths(spot.scene, to_eye, n, surface.spread * surface.spread * 0.25, fresnel) * dark;
    }
#endif

    float lit = smoothstep(0.02, 0.4, luminance(light_here));
    float depth = inside ? 0.0 : max(spot.under, mix(2.0, 1.0, lit));
    vec3 glow = water_body(surface, light_here, water_view_extinction(spot.biome), depth, through) + crests;
    water_foam(cover, surface.form, light_here, glow, through);
    through *= 1.0 - fresnel;
    vec3 own = glow * (1.0 - fresnel) + shown * fresnel + road;
#if WATER_QUALITY == 0
    // Low lays the water over what is under it, which can only hold back all the colours alike, and nothing there knows it is
    // under water. So the light the water took on its way down goes here too, and what a bed of sand would show more of in
    // the green and the blue than in the red is put on by hand.
    through *= exp(-water_extinction * min(spot.under, 64.0) * abs(to_eye.y));
    // (Held back nearly as much as its red should be: more left of that, and gravel in a pond turns mauve.)
    float kept = dot(through, vec3(0.65, 0.25, 0.1));
    own = max(own + light_here * 0.18 * (through - kept), 0.0);
    through = vec3(kept);
#endif
    return own;
}

#endif
