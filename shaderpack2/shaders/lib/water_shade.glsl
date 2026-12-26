// The water's surface, as every pass that draws water shades it (Minecraft's in program/gbuffers.fsh, Distant
// Horizons' in program/dh.fsh, the preview in tools/view_tester), so the far sea is the same water as the near one:
// - the waves a look can see there and what the rest does as roughness (lib/waves.glsl);
// - how much the surface reflects (Fresnel, exact for water) and how far it spreads what it reflects;
// - the water's own colour: the light it scatters back from its depth, a clear blue in the sun (the body of a sea or
//   a lake, where no floor shows through);
// - the sun through the crests: with a low sun in front of you, the faces of the waves turned your way glow
//   blue-green with the light that came in through their backs.
// What lies under the water, the sky and the world it mirrors and the sun's glint are each pass's own.

#if !defined LIB_WATER_SHADE
#define LIB_WATER_SHADE

#include "/lib/settings.glsl"
#include "/lib/waves.glsl"
#include "/lib/foam.glsl"
#include "/lib/sky.glsl"

// How far into dusk or dawn the sun is (lib/sky.glsl's twilight; 0 where there is no sun).
float water_dusk() {
#if defined SUNLIGHT
    return twilight();
#else
    return 0.0;
#endif
}

// How much of the sun or the moon the clouds let through to the water at a point (scene space) for its road. A light on
// the horizon is behind some cloud from nearly everywhere, and still you see it and its road from the shore: then the
// clouds hold back only a part.
float road_through_clouds(vec3 scene_pos) {
#if defined SUNLIGHT
    return mix(cloud_shadow(scene_pos), 1.0, 0.6 * water_dusk());
#else
    return 1.0;
#endif
}

struct WaterSurface {
    vec3 n;        // the surface's normal on your side, with the waves you can see
    float spread;  // how far the waves finer than a pixel scatter a reflection (radians): the sun's glint
    float soft;    // how soft what it mirrors is (radians): those and half of the waves you can see, which break
                   // a mirrored cloud or shore into streaks along the look unless it is already soft
    float cos_v;   // the cosine between that normal and the look
    float fresnel; // how much it reflects
    float facing;  // how steeply the waves there face you (their slope towards you, seen and unseen)
    vec3 form;     // the waves' shape in the water's own light: brighter and greener up on a crest, darker in a trough
};

// The waves at a point of a level surface (scene space) as a look sees them. to_eye: towards your eye; open: how open
// to the sky the water is (0 in a cave .. 1, Minecraft's sky light: weaker waves under a roof); swell: how much room
// the long waves have to build (0..1); rain: how hard it rains on it. Flatter at a grazing look, where the waves
// would only break the reflection into noise; what that takes off is still there, finer than the eye follows:
// roughness.
// caps: how much of the surface there is the foam of a breaking wave (lib/foam.glsl).
Waves water_waves_seen(vec3 scene_pos, vec3 to_eye, float open, float swell, float rain, out float footprint,
                       out float caps) {
    // A pixel's spot on the water is as long as it is wide looking straight down, and drawn out along the look at a
    // grazing one: a wave must be longer than most of that to show.
    float grazing = abs(to_eye.y);
    footprint = length(scene_pos) * pixel_angle() * pow(max(grazing, 0.01), -0.8);
    float strength = WATER_WAVES * mix(0.3, 1.0, open) * water_chop(scene_pos);
    vec2 local = water_local(scene_pos);
    // Close by the water is clear and calm, and you look into it: its small even waves are all it needs. The strong
    // shapes (sharp crests, relief, light and dark in the water itself) come in where you no longer see the bed and it
    // would otherwise be one flat colour out to the horizon.
    float shape = smoothstep(18.0, 64.0, length(scene_pos));
    // The surface is drawn flat, but the long waves have height: a look at a crest meets it sooner than the flat
    // water, one into a trough later, so the near sides of the waves show wide and their backs narrow or not at all.
    // Followed in two steps (steep enough looks only; far off no pixel could tell).
    float relief = shape * (1.0 - smoothstep(80.0, 260.0, length(scene_pos))) * smoothstep(0.03, 0.12, grazing);
    if (relief > 0.0 && swell > 0.1 && to_eye.y > 0.0) {
        vec2 lean = to_eye.xz / max(grazing, 0.12) * relief;
        vec2 flat_spot = local;
        for (int i = 0; i < 2; i++) {
            local = flat_spot + lean * wave_height(local, strength, swell);
        }
    }
    // Close by, every stretch keeps its ripples; the gusts' calm patches show from a way off.
    float gust = water_gust(scene_pos, footprint);
    gust = mix(clamp(gust, 0.8, 1.05), gust, smoothstep(16.0, 96.0, length(scene_pos)));
    Waves w = water_waves(local, strength, swell, rain, footprint, mix(1.0, gust, open), 0.45 * shape, wave_bands_all);
    w.shape = shape;
    caps = wave_caps(w.swell, strength * gust, swell, footprint, local);
    float flatter = mix(0.5, 1.0, smoothstep(0.0, 0.25, grazing));
    w.slope *= flatter;
    w.rough += w.seen * (1.0 - flatter * flatter);
    return w;
}

// The surface those waves make. face: the water's own face on your side (up, or down from under it); inside: your eye
// is under water.
WaterSurface water_finish(Waves w, vec3 face, vec3 to_eye, bool inside) {
    WaterSurface s;
    vec2 towards = normalize(to_eye.xz + vec2(1e-5, 0.0));
    s.facing = max(dot(w.slope, towards), 0.0) + 0.5 * sqrt(w.rough);
    if (face.y > 0.0 && !inside) {
        // The unseen waves tilt it only part of the way, so the sea takes the low sky's pale tone at a low angle, and at
        // dusk and dawn the evening's gold and rose, not the deep blue over them.
        w.slope += facing_tilt(w.rough, to_eye) * mix(0.65, 0.3, water_dusk());
    }
    vec3 wave = wave_normal(w);
    s.n = face.y > 0.0 ? wave : -wave;
    // The water's own light, wave by wave: a crest is thin and full of light, clear and greener; a trough is deep and
    // bluer; and the side of a wave towards the sun takes more of it in than the one away from it. Without this the
    // body of the sea is one flat colour however rough it is.
    float lit_side = -dot(w.slope, g_light_dir.xz) / max(g_light_dir.y, 0.3);
    float up = clamp(2.4 * w.crest + 0.7 * lit_side, -0.7, 0.9) * w.shape;
    s.form = exp2(up * vec3(0.85, 0.9, 0.7));
    // A wave's far side is hidden behind its crest: no normal turns away from the look.
    float turned = dot(s.n, to_eye);
    if (turned < 0.02) {
        s.n = normalize(s.n + to_eye * (0.02 - turned));
    }
    s.spread = 2.0 * sqrt(w.rough);
    s.soft = 2.0 * sqrt(w.rough + 0.5 * w.seen);
    s.cos_v = max(dot(s.n, to_eye), 0.0);
    s.fresnel = fresnel_dielectric(s.cos_v, inside ? 1.0 / water_ior : water_ior);
    return s;
}

// Foam on the surface (foam_cover): the white on top scatters the light on it like snow a little less bright, hides that
// much of what lies under it (through) and of the water's own light (and is no mirror: take it off the Fresnel as well);
// the air under it lifts the water to a pale blue-green. Foam rides the waves, so it is brighter up on them (form), and
// it takes the light's colour half way: white by day, rose and gold in the evening.
void water_foam(vec2 foam, vec3 form, vec3 light_here, inout vec3 glow, inout vec3 through) {
    vec3 airy = light_here * vec3(0.1, 0.25, 0.3);
    glow = mix(glow, airy * form, 0.6 * foam.y);
    through *= 1.0 - 0.6 * foam.y;
    vec3 snow = 0.52 * mix(vec3(0.96, 1.0, 1.05) * luminance(light_here), light_here, 0.4);
    // Flat water catches little of a sun near the horizon, but foam stands up into its light.
    snow *= mix(vec3(1.0), vec3(1.9, 1.25, 1.1), water_dusk() * smoothstep(-0.05, 0.03, g_sun_dir.y));
    glow = mix(glow, snow * mix(vec3(1.0), form, 0.35), foam.x);
    through *= 1.0 - foam.x;
}

// The light the water scatters towards you from depth blocks of it along the look, from the light that came in at
// the surface (light_here; dimmed on its way down as well as on its way back): it fades in over the first blocks and
// then holds, the water's own colour. extinction: what a look through it loses per block (water_view_extinction);
// through: what is left of what lies under it.
vec3 water_body(WaterSurface s, vec3 light_here, vec3 extinction, float depth, out vec3 through) {
    through = exp(-extinction * depth);
    float cos_t = sqrt(max(1.0 - (1.0 - s.cos_v * s.cos_v) / (water_ior * water_ior), 0.0));
    vec3 along = extinction * (1.0 + 1.15 * cos_t);
    // The evening's light has little green in it: under a low sun deep water goes from blue-green to a dark violet
    // blue, the colour the gold on it wants beside it.
    vec3 hour = mix(vec3(1.0), vec3(1.5, 0.6, 0.85), water_dusk() * (1.0 - exp(-0.35 * depth)));
    return light_here * s.form * hour * water_view_glow * (1.0 - exp(-along * depth)) / along;
}

#ifndef SUN_ROAD
#define SUN_ROAD 1
#endif
// The road of light the sun or the moon lays on the water, out to the horizon under it. w: the waves there
// (water_waves_seen, before water_finish); reach: how much of its light gets there.
//
// A wave shows you the sun where its slope is just the one between you and it. So every point asks how far its own
// slope is from that one, against how much the waves finer than a pixel spread it: near you the waves are drawn and the
// road breaks up into strokes, each the lit face of a wave; further off fewer of them are, and the strokes run together
// into a band. No point of light is ever smaller than the waves the picture can hold, so nothing in it sparkles.
vec3 water_road(Waves w, vec3 to_eye, float footprint, vec2 local, float reach) {
#if defined SUNLIGHT
    // The sun until its disc has sunk into the sea, then the moon.
    bool by_sun = g_sun_dir.y > -0.05;
    vec3 l = by_sun ? g_sun_dir.xyz : g_moon_dir.xyz;
    float up = by_sun ? smoothstep(-0.05, -0.02, l.y) : smoothstep(0.05, 0.12, l.y);
    // A light right on the horizon would draw a road no wider than itself: it keeps the width it has a hand higher.
    vec3 h = to_eye + vec3(l.x, max(l.y, 0.07), l.z);
    if (reach * up <= 0.0 || h.y <= 0.02) {
        return vec3(0.0);
    }
    vec2 need = -h.xz / h.y;
    // Broader across than a mirror would have it, as a painter lays it.
    vec2 ahead = normalize(l.xz + vec2(1e-5, 0.0));
    vec2 across = vec2(-ahead.y, ahead.x);
    need -= across * dot(need, across) * 0.4;
    if (dot(need, need) > 0.5) {
        return vec3(0.0);
    }
    float all = w.rough + w.seen + 0.002;         // all the waves, drawn or not
    float high = smoothstep(0.25, 0.6, l.y);
    float fine = w.rough + mix(0.15, 0.4, high) * w.seen + 0.002; // round a drawn wave's own slope
    vec2 off = need - w.slope;
    float drawn = w.seen / (w.seen + w.rough + 1e-4);
    float band = exp(-dot(need, need) / all);
#if SUN_ROAD == 0
    // The road as a whole: a soft band.
    float light = 0.6 * band;
    float core = light;
#elif SUN_ROAD == 1
    // Under a low sun a stroke has an edge, as a brush leaves it, and lies in the faint light of the band; a high sun
    // only leaves a soft gleam on the waves' faces (white scraps on a blue sea read as torn paper, not as light).
    drawn *= 1.0 - high;
    float face = exp(-dot(off, off) / fine);
    float stroke = mix(0.6 * face, smoothstep(0.25, 0.6, face), drawn);
    // (Off the road a facet now and then is steep enough to flash. On its own it is a scrap of white: left out.)
    stroke *= smoothstep(0.02, 0.3, band);
    // (And close by, the gleam of a high sun would only veil the bed.)
    stroke *= 1.0 - high * (1.0 - w.shape);
    float light = stroke + 0.12 * band * (1.0 - high);
    float core = stroke;
#else
    // Glitter: points of light on facets too small to draw, each lit for a moment.
    float size = exp2(floor(log2(max(footprint, 0.01) * 1.5)));
    ivec2 at = ivec2(floor(local / size));
    vec3 pick = hash33(uvec3(uvec2(at + 65536), uint(frameTimeCounter * 3.0)));
    vec2 facet = w.slope + sqrt(fine) * 1.2 * (pick.xy + pick.yz - 1.0);
    float light = smoothstep(0.4, 0.9, exp(-dot(need - facet, need - facet) / 0.004));
    float core = light;
#endif
    // Water sends back little of a high sun and nearly all of a low one.
    float strength = 1.0 - exp(-mix(10.0, 1.5, high) * fresnel_dielectric(max(dot(normalize(h), to_eye), 0.0), water_ior));
    vec3 color;
    if (by_sun) {
        // The sun's own colour through the air, without its glare: gold, then red as it sets, the heart of a stroke
        // paler gold.
        vec3 through = air_transmittance(camera_radius(cameraPosition.y), max(l.y, 0.0));
        vec3 heart = mix(vec3(1.0, 0.58, 0.24), vec3(1.0, 0.86, 0.66), smoothstep(-0.02, 0.12, l.y));
        through /= max(max3(through), 1e-3);
        // (High up it is white: a dim yellow on blue water would be mud.)
        through = mix(through, vec3(1.0, 0.97, 0.92), smoothstep(0.1, 0.45, l.y));
        color = 2.4 * mix(through, heart, 0.4 * core);
    } else {
        color = 0.32 * vec3(0.72, 0.86, 1.0) * (0.35 + 0.65 * g_moon_dir.w) * NIGHT_BRIGHTNESS;
    }
    return color * light * strength * up * reach * (1.0 - rainStrength);
#else
    return vec3(0.0);
#endif
}

// The sun through the crests (to add to the water's own light, under the surface's reflection). sun: the sun's light
// on the water there (shadows and all).
vec3 water_crest_glow(WaterSurface s, vec3 to_eye, vec3 sun) {
#if defined SUNLIGHT
    vec3 l = g_light_dir.xyz;
    vec2 flat_sun = normalize(l.xz + vec2(1e-5, 0.0));
    vec2 flat_look = -normalize(to_eye.xz + vec2(1e-5, 0.0));
    // In front of you and low: the light has to come through the wave towards you.
    float ahead = sqr(max(dot(flat_look, flat_sun), 0.0)) * (1.0 - smoothstep(0.25, 0.8, l.y));
    return sun * vec3(0.02, 0.22, 0.2) * ahead * min(s.facing * 4.0, 1.0);
#else
    return vec3(0.0);
#endif
}

#endif
