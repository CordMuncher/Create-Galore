// Water as you see it: Minecraft's (program/gbuffers.fsh) and Distant Horizons' (program/dh.fsh) through one door, so the
// far sea is the same water as the near one. Its waves, its own colour, its crests and the road of light on it are
// lib/water_shade.glsl's, which both packs share; the ripples of what moves through it (lib/wakes.glsl) and what a
// propeller does to it (lib/water_wash.glsl) too. What it mirrors and what shows from under it is Daylite's own:
// - Low mirrors the sky and is laid over what is under it by its alpha;
// - from Medium on it draws what is under it itself, bent by its waves, from the scene kept before the air went over it
//   (colortex5);
// - from High on it mirrors what is on the screen as well.

#if !defined LIB_WATER_PASS
#define LIB_WATER_PASS

#include "/lib/settings.glsl"
#include "/lib/light.glsl"
#include "/lib/air.glsl"
#include "/lib/water_shade.glsl"
#include "/lib/wakes.glsl"
#include "/lib/water_wash.glsl"
#include "/lib/sky_mirror.glsl"

struct WaterSpot {
    vec3 scene;     // where (scene space)
    vec3 face;      // the way its face looks, on your side
    vec2 levels;    // Minecraft's block and sky light
    vec3 biome;     // the biome's water colour (sRGB)
    float under;    // how much water lies behind it along the look (blocks)
    bool near;      // Minecraft's own: within reach of the wakes and the shadow map
};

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
    if (!side) {
        float foam;
        float rain = g_water.x * smoothstep(0.8, 0.9, spot.levels.y);
        w = water_waves_seen(spot.scene, to_eye, smoothstep(0.5, 0.95, spot.levels.y), 1.0, rain, footprint, foam);
        if (spot.near) {
#ifdef RAIN_RINGS
            w.slope += rain_rings(water_local(spot.scene), rain * (1.0 - smoothstep(10.0, 35.0, distance_away)), footprint, w.rough);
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
            // Where it runs out over the shore it breaks into a thin white line.
            float edge = spot.under * abs(to_eye.y);
            foam = max(foam, inside ? 0.0 : 0.7 * (1.0 - smoothstep(0.08, 0.5, edge)) * smoothstep(0.3, 0.7, spot.levels.y));
        }
        cover = inside ? vec2(0.0) : foam_cover(water_local(spot.scene), foam, footprint);
    } else if (spot.near && !inside) {
        cover = vec2(0.35, 0.5); // a fall is white water
    }
    WaterSurface surface = water_finish(w, side ? vec3(0.0, 1.0, 0.0) : spot.face, to_eye, inside);
    if (side) {
        surface.n = spot.face;
        surface.cos_v = max(dot(spot.face, to_eye), 0.0);
        surface.fresnel = fresnel_dielectric(surface.cos_v, inside ? 1.0 / water_ior : water_ior);
    }
    n = surface.n;
    float fresnel = surface.fresnel * (1.0 - cover.x); // foam is no mirror

    // The light on it, and how much of the sun gets there.
    vec3 lit_face = side ? normalize(spot.face + vec3(0.0, 1.0, 0.0)) : vec3(0.0, 1.0, 0.0);
    float land = 0.0;
    float clouds = 0.0;
#if defined SUNLIGHT
    land = spot.near ? luminance(sun_through(spot.scene, lit_face, spot.levels.y, 0.0)) : sun_through_far(spot.scene, spot.levels.y);
    clouds = land > 0.0 ? cloud_shadow(spot.scene) : 0.0;
#endif
    vec3 light_here = forward_light(lit_face, spot.scene, spot.levels, 1.0, vec3(land * clouds));

    vec3 r = water_look(to_eye, n);
    vec3 mirrored = light_here * 0.05;
    if (!inside) {
        r.y = abs(r.y);
        float open = spot.near ? vanilla_sky_share(spot.levels.y) : smoothstep(0.1, 0.5, spot.levels.y);
        mirrored = mix(mirrored, reflect_sky(r, spot.scene, surface.soft), open);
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
    return glow * (1.0 - fresnel) + mirrored * fresnel + road;
}

#endif
