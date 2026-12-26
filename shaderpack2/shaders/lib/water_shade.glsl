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
    // The surface is drawn flat, but the long waves have height: a look at a crest meets it sooner than the flat
    // water, one into a trough later, so the near sides of the waves show wide and their backs narrow or not at all.
    // Followed in two steps (steep enough looks only; far off no pixel could tell).
    float relief = (1.0 - smoothstep(80.0, 260.0, length(scene_pos))) * smoothstep(0.03, 0.12, grazing);
    if (relief > 0.0 && swell > 0.1 && to_eye.y > 0.0) {
        vec2 lean = to_eye.xz / max(grazing, 0.12) * relief;
        vec2 flat_spot = local;
        for (int i = 0; i < 2; i++) {
            local = flat_spot + lean * wave_height(local, strength, swell);
        }
    }
    // Close by, every stretch keeps its ripples; the gusts' calm patches show from a way off.
    float gust = water_gust(scene_pos, footprint);
    gust = mix(max(gust, 0.9), gust, smoothstep(16.0, 96.0, length(scene_pos)));
    Waves w = water_waves(local, strength, swell, rain, footprint, mix(1.0, gust, open), wave_bands_all);
    caps = wave_caps(w.swell, strength, swell, footprint, local);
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
        w.slope += facing_tilt(w.rough, to_eye);
    }
    vec3 wave = wave_normal(w);
    s.n = face.y > 0.0 ? wave : -wave;
    // A wave's far side is hidden behind its crest: no normal turns away from the look.
    // The water's own light, wave by wave: a crest is thin and full of light, clear and greener; a trough is deep and
    // bluer; and the side of a wave towards the sun takes more of it in than the one away from it. Without this the
    // body of the sea is one flat colour however rough it is.
    float lit_side = -dot(w.slope, g_light_dir.xz) / max(g_light_dir.y, 0.3);
    float up = clamp(3.0 * w.crest + 0.8 * lit_side, -0.6, 1.2);
    s.form = exp2(up * vec3(0.9, 1.0, 0.72));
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

// Foam on the surface (white 0..1): it scatters the light on it like snow a little less bright, hides that much of what
// lies under it (through) and of the water's own light (and is no mirror: take white off the Fresnel as well). Whiter than the light on it: next to blue water
// the eye takes foam for white.
void water_foam(float white, vec3 light_here, inout vec3 glow, inout vec3 through) {
    glow = mix(glow, 0.6 * mix(vec3(0.96, 1.0, 1.05) * luminance(light_here), light_here, 0.15), white);
    through *= 1.0 - white;
}

// The light the water scatters towards you from depth blocks of it along the look, from the light that came in at
// the surface (light_here; dimmed on its way down as well as on its way back): it fades in over the first blocks and
// then holds, the water's own colour. extinction: what a look through it loses per block (water_view_extinction);
// through: what is left of what lies under it.
vec3 water_body(WaterSurface s, vec3 light_here, vec3 extinction, float depth, out vec3 through) {
    through = exp(-extinction * depth);
    float cos_t = sqrt(max(1.0 - (1.0 - s.cos_v * s.cos_v) / (water_ior * water_ior), 0.0));
    vec3 along = extinction * (1.0 + 1.15 * cos_t);
    return light_here * s.form * water_view_glow * (1.0 - exp(-along * depth)) / along;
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
    vec3 l = g_light_dir.xyz;
    vec3 h = normalize(to_eye + l);
    if (reach <= 0.0 || h.y < 0.2) {
        return vec3(0.0);
    }
    vec2 need = -h.xz / h.y;
    float all = w.rough + w.seen + 0.002;   // all the waves, drawn or not
    float fine = w.rough + 0.15 * w.seen + 0.002; // round a drawn wave's own slope
    vec2 off = need - w.slope;
    float drawn = w.seen / (w.seen + w.rough + 1e-4);
#if SUN_ROAD == 0
    // The road as a whole: a soft band.
    float light = 0.6 * exp(-dot(need, need) / all);
    float core = light;
#elif SUN_ROAD == 1
    // A stroke has an edge, as a brush leaves it, and lies in the faint light of the band.
    float face = exp(-dot(off, off) / fine);
    float stroke = mix(0.6 * face, smoothstep(0.25, 0.6, face), drawn);
    float light = stroke + 0.12 * exp(-dot(need, need) / all);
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
    float strength = 1.0 - exp(-10.0 * fresnel_dielectric(max(dot(h, l), 0.0), water_ior));
    bool by_sun = g_light_dir.w > 0.5;
    vec3 through = air_transmittance(camera_radius(cameraPosition.y), max(l.y, 0.0));
    through /= max(max3(through), 1e-3);
    vec3 color = by_sun ? 2.4 * mix(through, vec3(1.0, 0.86, 0.66), 0.35 * core) * smoothstep(-0.01, 0.03, l.y)
                        : 0.4 * vec3(0.72, 0.86, 1.0) * (0.35 + 0.65 * g_moon_dir.w) * NIGHT_BRIGHTNESS * smoothstep(0.0, 0.08, l.y);
    return color * light * strength * reach * (1.0 - rainStrength);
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
