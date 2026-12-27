// The mist in the low ground (AIR_QUALITY 1 and up): it runs downhill in the night and gathers in the valleys and over the
// water, thickest at sunrise, blue under the moon, with a top you can look down on. It lies in banks, lens-shaped and with
// an edge, where a slow noise that drifts with the wind lifts its top over the low ground.
//
// Vector adds it up along looks through a volume. Here each pixel has its own sum:
// - where the low ground is, how deep a valley it lies in and whether the sun gets down to it is a small map round the
//   camera (program/mist.csh), 62 x 62 places 32 blocks apart, fixed to the world;
// - a look can only meet mist between where it comes down under the highest top it can have and where it ends (or leaves it
//   again). That stretch, most of the time a short one, is cut in a few parts, and each part's mist is summed by formula
//   for the heights it runs through, so the thin layer never falls between two looks;
// - a machine's wash (lib/wash.glsl) blows it away, so a rotor over a misty meadow stands in a clearing of its own making.

#if !defined LIB_MIST
#define LIB_MIST

#include "/lib/settings.glsl"
#include "/lib/common.glsl"
#include "/lib/view.glsl"
#include "/lib/sky.glsl"
#include "/lib/wind.glsl"

// The map: in the free column of cg_sky_img right of the sky view's tables (lib/atmosphere.glsl), its first and last row
// and column kept twice, so a blended read runs on over the edge where the places start anew.
// x the low ground's height, y how high mist can stand over it, z how much of the land it covers (0 where the land isn't
// known), w how much sun gets down to it.
const int mist_places = 62;
const float mist_place = 32.0; // blocks
const ivec2 mist_origin = ivec2(192, 96);

const float MIST_BANK = 0.042; // how thick it is deep in a bank, per block
const float mist_reach = 900.0; // blocks: past that it is one with the haze

uniform float wetness; // rain, slow to come and slower to go (Iris)

ivec2 mist_slot(ivec2 place) {
    return ivec2(uvec2(place + mist_places * 1048576) % uint(mist_places));
}

// How much mist the hour brings (0..1): it gathers through the night, is thickest at sunrise and gone by the middle of the
// morning; a little comes back at sundown. And after rain, while the land is still wet. No two mornings are alike.
float mist_hour() {
    float t = float(worldTime);
    float morning = t < 12000.0 ? 1.0 - smoothstep(600.0, 3600.0, t) : smoothstep(20500.0, 23000.0, t);
    float evening = 0.35 * smoothstep(11300.0, 13200.0, t);
    float day = hash33(uvec3(uint(t < 12000.0 ? worldDay : worldDay + 1), 7u, 11u)).x;
    return max(max(mix(0.6, 1.0, day) * morning, evening), 0.7 * wetness * (1.0 - rainStrength));
}

#if AIR_QUALITY >= 1 && defined SUNLIGHT

#if defined MIST_WASH
#include "/lib/wash.glsl"
#endif

#if AIR_QUALITY >= 2
const int mist_looks = 4;
#else
const int mist_looks = 3;
#endif

vec4 mist_map(vec2 xz) {
    // Whole blocks first, so it stays exact far from the world's origin.
    ivec2 cam = cameraPositionInt.xz >> 5;
    vec2 at = (vec2(cameraPositionInt.xz & 31) + cameraPositionFract.xz + xz) / mist_place - 0.5;
    at = clamp(at, vec2(-29.0), vec2(29.0));
    ivec2 base = ivec2(floor(at));
    vec2 slot = vec2(mist_slot(cam + base)) + 1.5 + (at - vec2(base));
    return textureLod(cg_sky_tex, (vec2(mist_origin) + slot) / vec2(sky_atlas_size), 0.0);
}

float softplus(float x) {
    return x > 20.0 ? x : log(1.0 + exp(x));
}

// How much of a line between two heights a layer takes up that is full under its top and thins out over it.
float under_top(float top, float soft, float y0, float y1) {
    if (abs(y1 - y0) < 0.05) {
        return 1.0 / (1.0 + exp((0.5 * (y0 + y1) - top) / soft));
    }
    return soft * (softplus((top - y0) / soft) - softplus((top - y1) / soft)) / (y1 - y0);
}

struct Mist {
    float hides; // how much of what is behind it is gone (0..1)
    float where; // how far off it is, on the average (blocks)
    float sun;   // how much of the sun is in it (0..1)
};

// The mist along a look up to dist blocks off (dir from the camera, scene space).
Mist mist_along(vec3 dir, float dist) {
    Mist m = Mist(0.0, 0.0, 0.0);
    float hour = mist_hour();
    if (hour <= 0.0 || dist < 6.0) {
        return m;
    }
    float d = min(dist, mist_reach);
    float y0 = cameraPosition.y;
    // The stretch of the look that can have mist in it: under the highest it stands here and there.
    vec4 here = mist_map(vec2(0.0));
    vec4 there = mist_map(dir.xz * d);
    float highest = max(here.x + here.y, there.x + there.y) + 4.0;
    float t0 = 0.0;
    float t1 = d;
    if (dir.y < 0.0) {
        t0 = max((highest - y0) / dir.y, 0.0);
    } else if (y0 < highest) {
        t1 = min(d, (highest - y0) / max(dir.y, 1e-4));
    } else {
        return m;
    }
    if (t0 >= t1) {
        return m;
    }
    vec2 world = vec2(cameraPositionInt.xz & 8191) + cameraPositionFract.xz - cloud_drift();
    // The parts grow away from the eye, as what they cover on the screen shrinks. Where they lie doesn't hang on where the
    // look ends, and the banks are read at their middles: so a bank runs on behind a tree's edge and in front of it.
    float first = max(t0, 10.0);
    float grow = pow(max(mist_reach, first + 1.0) / first, 1.0 / float(mist_looks));
    float a = t0;
    float whole = first;
    float clear = 1.0;
    for (int i = 0; i < mist_looks && a < t1; i++) {
        float bank_at = min(0.5 * (a + whole * grow), t1);
        whole *= grow;
        float b = min(whole, t1);
        float t = 0.5 * (a + b);
        vec2 xz = dir.xz * t;
        vec2 spot = world + dir.xz * bank_at;
        vec4 wide = textureLod(cg_cloud_noise, vec3(spot / 1024.0, 0.21).xzy, 0.0);
        vec4 fine = textureLod(cg_cloud_noise, vec3(spot / 256.0, 0.63).xzy, 0.0);
        // Read a little beside the spot, now here, now there, so a bank's edge wanders and never runs along the map's places.
        vec4 ground = mist_map(xz + (fine.rg - 0.5) * 40.0);
        // Where the noise is high the mist stands well over the low ground, where it is low its top dips under it and the
        // land is clear. A long part sees many banks at once: there they even out, though never all the way, or the mist over
        // a lake would be one band with a straight edge.
        float bank = smoothstep(0.42, 0.64, mix(wide.a, fine.a, 0.3) + ground.z - 0.5);
        bank = mix(bank, min(ground.z, smoothstep(0.25, 0.75, ground.z)), 0.55 * smoothstep(60.0, 200.0, b - a));
        float top = ground.x + ground.y * (1.6 * bank - 0.6);
        float soft = 0.7 + 0.07 * ground.y + 0.002 * t;
        float ya = y0 + dir.y * a;
        float yb = y0 + dir.y * b;
        // (Well below the low ground there are only caves, and the hollows under a cliff: none of it lies in there.)
        float layer = max(under_top(top, soft, ya, yb) - under_top(ground.x - 10.0, 3.0, ya, yb), 0.0);
        float thick = MIST_BANK * hour * bank * layer
                * (0.35 + 0.65 * smoothstep(0.0, 48.0, t)) * (1.0 - smoothstep(0.55, 1.0, t / mist_reach));
#if defined MIST_WASH
        if (thick > 0.0 && t < 160.0) {
            vec3 at = dir * t;
            if ((wash_mask(at) & wash_air) != 0u) {
                thick *= exp(-0.35 * length(wash_at(at)));
            }
        }
#endif
        float part = clear * (1.0 - exp(-thick * (b - a)));
        // The sun's way down to it through the mist over it.
        float under = MIST_BANK * hour * bank * soft * softplus((top - 0.5 * (ya + yb)) / soft) / max(g_light_dir.y, 0.12);
        m.sun += part * ground.w * exp(-0.6 * min(under, 20.0));
        m.where += part * t;
        clear -= part;
        a = b;
    }
    m.hides = 1.0 - clear;
    if (m.hides > 0.0) {
        m.sun /= m.hides;
        m.where /= m.hides;
    }
    return m;
}

#endif

#endif
