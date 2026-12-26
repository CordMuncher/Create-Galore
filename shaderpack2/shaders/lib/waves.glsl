// Water's waves, and the caustics they make (its colour is in lib/water_color.glsl).
//
// Waves: a wind sea in seven bands, from a swell with crests about 14 blocks apart down to ripples a fifth of a block
// apart, each band half the size of the one before. Every band is the same baked pattern (textures/water_waves.dat,
// tools/wave_noise.py: a whole band of waves running down the wind and about 45 degrees either side of it, as real
// wind waves do) laid down at its own size, turned over or shifted so no two bands line up, and swung at its own
// rate (0.4 of the speed of real deep-water waves its size), so crests travel, catch each other up and dissolve
// instead of sliding by as a fixed picture. The slopes are those of a real sea in a fresh breeze (each band as steep
// as the next, about 7 degrees in all on open water), so the surface has relief you can see, the sky in it is broken
// by the waves, and the sun lays its road on it. The wind is the clouds' steady wind (lib/wind.glsl). The two
// longest bands only build where there is open water up-wind, so a pond or a river stays rippled but calm while a
// lake or the sea rolls. Each band's grid is laid on the wind's whole-number direction, so the pattern repeats every
// 1024 blocks exactly and its time every hour exactly (frameTimeCounter's own repeat): it never jumps. Where a band
// is finer than a pixel can show (far off, or seen at a grazing angle), it fades out and its slopes become roughness
// instead, which spreads the sun's glint and the mirrored sky and tilts the water you see towards you, the way all
// those unseen waves would.

#if !defined LIB_WAVES
#define LIB_WAVES

#include "/lib/common.glsl"
#include "/lib/frame.glsl"
#include "/lib/view.glsl"
#include "/lib/wind.glsl"
#include "/lib/gust.glsl"
#include "/lib/water_color.glsl"

uniform sampler2D cg_water_waves; // one band of waves: rg its slope now, ba a quarter of a swing later (see above)
uniform sampler3D cg_water_curve; // the band's curvature, for the caustics: at 16 moments of the swing along z

// The bands. span: the pattern's repeat across the wind's whole-number way (1, -2), in blocks times the way's length
// (powers of two, so 1024 blocks hold a whole number of repeats): the pattern is 114, 57, 29, 14, 7.2, 3.6 and 1.8
// blocks across, its strongest waves an eighth of that from crest to crest. steep: the band's slope (root mean
// square) at full strength. swings: how many times it swings in an hour, which sets its waves' speed (about 1.9, 1.3,
// 0.95, 0.65, 0.47, 0.33 and 0.24 blocks a second). shift: where the pattern is laid (so no two bands line up); every
// other band is also turned over across the wind. rain: what rain does to it (its drops roughen the small waves, not
// the swell).
// The last two are the open sea's long swell, crests about 29 and 57 blocks apart: they build only where the swell has
// all the room it wants, and they are what still shows as waves hundreds of blocks away, where the rest are finer
// than a pixel. The caustics leave them out (they bend next to no light).
const int wave_bands = 7;
const int wave_bands_all = 9;
const float wave_span[9] = float[](256.0, 128.0, 64.0, 32.0, 16.0, 8.0, 4.0, 512.0, 1024.0);
const float wave_steep[9] = float[](0.036, 0.046, 0.05, 0.05, 0.046, 0.038, 0.03, 0.045, 0.04);
const float wave_swings[9] = float[](470.0, 665.0, 940.0, 1330.0, 1880.0, 2660.0, 3760.0, 332.0, 235.0);
const vec2 wave_shift[9] = vec2[](vec2(0.0, 0.0), vec2(0.37, 0.61), vec2(0.71, 0.19), vec2(0.13, 0.83),
                                  vec2(0.59, 0.41), vec2(0.89, 0.07), vec2(0.23, 0.67), vec2(0.47, 0.29),
                                  vec2(0.17, 0.53));
const float wave_rain[9] = float[](1.0, 1.0, 1.2, 1.5, 2.0, 2.5, 3.0, 1.0, 1.0);
const float wave_tex_peak = 4.0;     // tools/wave_noise.py's PEAK
const float wave_curve_peak = 176.0; // and its CURVE_PEAK

struct Waves {
    vec2 slope;  // d height / dx, d height / dz
    float seen;  // the shown slopes' spread (their variance)
    float rough; // the slopes' spread finer than a pixel (their variance), from the bands faded out
    vec2 swell;  // the shown slope of the waves long enough to break (crests 3.5 blocks apart and more)
    float crest; // how far up its waves the point is, all shown waves together, the small ones a third (their height
                 // times their wave number, as steep as their slopes: about -0.2 in a trough .. 0.3 on a sharp crest)
    float shape; // how much of that shape the water's own light shows (0 close by .. 1, see water_waves_seen)
};

// The moment of a band's swing (radians).
float wave_swing(int k) {
    return TAU * fract(wave_swings[k] * (frameTimeCounter / 3600.0));
}

// Where a band's pattern is read for a point across the wind's grid (see water_waves).
vec2 wave_uv(vec2 q, int k) {
    return vec2(q.x, (k & 1) == 0 ? q.y : -q.y) / wave_span[k] + wave_shift[k];
}

// How high the long waves stand over the flat water at a point (blocks): the swell and the biggest wind waves, which
// is what the eye reads as the sea's shape. The pattern holds each wave's slope now and a quarter of a swing later,
// and for a wave running along the wind that second one is its height, so one read a band gives it.
float wave_height(vec2 local, float strength, float swell) {
    const vec2 way = vec2(wind_way);
    const float way_len = length(vec2(wind_way));
    vec2 q = vec2(dot(local, way), dot(local, vec2(-way.y, way.x)));
    const int long_bands[3] = int[](0, 7, 8);
    float h = 0.0;
    for (int i = 0; i < 3; i++) {
        int k = long_bands[i];
        vec4 t = textureLod(cg_water_waves, wave_uv(q, k), 0.0) * 2.0 - 1.0;
        float swing = wave_swing(k);
        float room = k == 0 ? swell : swell * swell * swell;
        h += (t.z * cos(swing) - t.x * sin(swing)) * wave_steep[k] * room * wave_span[k];
    }
    // (A crest's wave number is TAU over an eighth of the pattern's size.)
    return h * strength * wave_tex_peak / (TAU * 8.0 * way_len);
}

// The surface's waves at a point. local: the point within 1024 blocks (water_local); strength: how strong the waves
// are here (0 calm .. 1, more with wind and open sky); swell: how much room the long waves have to build (0..1);
// rain: how hard it rains on it (0..1); footprint: how wide the spot one pixel covers there is (blocks); gust: how
// much the wind roughens the small waves there (water_gust; 1 on average); sharp: how much steeper than its troughs a
// wave's crest is (0 even waves).
Waves water_waves(vec2 local, float strength, float swell, float rain, float footprint, float gust, float sharp) {
    const vec2 way = vec2(wind_way);
    const float way_len = length(vec2(wind_way));
    // Along the wind and across it (to the wind's left), in blocks times the way's length.
    vec2 q = vec2(dot(local, way), dot(local, vec2(-way.y, way.x)));
    Waves w;
    w.slope = vec2(0.0);
    w.seen = 0.0;
    w.rough = 0.0;
    w.swell = vec2(0.0);
    w.crest = 0.0;
    w.shape = 0.0;
    for (int k = 0; k < wave_bands_all; k++) {
        float steep = wave_steep[k] * strength * mix(1.0, wave_rain[k], rain);
        if (k >= 7) {
            steep *= swell * swell * swell;
        } else if (k >= 3) {
            steep *= gust;
        } else if (k == 0) {
            steep *= swell;
        } else if (k == 1) {
            steep *= mix(0.35, 1.0, swell);
        } else if (k == 2) {
            steep *= mix(0.7, 1.0, swell);
        }
        // Its strongest waves' length; it shows while a pixel is well under that.
        float crest = wave_span[k] / way_len / 8.0;
        float fade = 1.0 - smoothstep(0.12, 0.45, footprint / crest);
        w.rough += (1.0 - fade) * steep * steep;
        // (The long swell doesn't break up what the surface mirrors: it tilts whole stretches of it.)
        w.seen += k >= 7 ? 0.0 : fade * steep * steep;
        if (fade <= 0.0 || steep <= 0.0) {
            continue;
        }
        float flip = (k & 1) == 0 ? 1.0 : -1.0;
        vec4 t = (textureLod(cg_water_waves, wave_uv(q, k), 0.0) * 2.0 - 1.0) * wave_tex_peak;
        float swing = wave_swing(k);
        float c = cos(swing), d = sin(swing);
        vec2 s = t.xy * c + t.zw * d; // d/du, d/dv, root mean square 1
        // Real waves aren't even: their crests are narrow and steep, their troughs long and flat. The pattern's other
        // half says where on its wave a point is (1 about a crest, -1 a trough), and the slope grows up there.
        float up = t.z * c - t.x * d;
        s *= clamp(1.0 + sharp * up, 0.3, 1.8);
        w.crest += up * steep * fade * (k < 3 || k >= 7 ? 1.0 : 0.35);
        s.y *= flip;
        // Back to the world's x and z.
        vec2 slope = vec2(s.x * way.x - s.y * way.y, s.x * way.y + s.y * way.x) / way_len * (steep * fade);
        w.slope += slope;
        if (k < 3 || k >= 7) {
            w.swell += slope;
        }
    }
    return w;
}

// The waves' slope at a point and how it changes around it (d slope / dx in the first column, d slope / dz in the
// second: the surface's curvature), for the caustics. As water_waves, with the curvature from its own texture
// (tools/wave_noise.py): one read per band more.
struct WaveBend {
    vec2 slope;
    mat2 curve;
};

// The bands that draw the lines on the bed: the ripples and the short waves. The two longest of the seven bend next to
// no light over a few blocks (a wave's focus goes with how sharply it curves, and theirs is under a thirtieth of the
// ripples'), so nothing reads them here.
const int caustic_first = 2;

// How steep a band is for the caustics (0 where a spot of that size can't show it).
float caustic_steep(int k, float strength, float rain, float footprint) {
    float crest = wave_span[k] / length(vec2(wind_way)) / 8.0;
    return wave_steep[k] * strength * mix(1.0, wave_rain[k], rain) * (1.0 - smoothstep(0.12, 0.45, footprint / crest));
}

// Those waves' slope alone (water_waves without what only a surface needs): a read a band.
vec2 caustic_slope(vec2 local, float strength, float rain, float footprint) {
    const vec2 way = vec2(wind_way);
    const vec2 along = way / length(vec2(wind_way));
    vec2 q = vec2(dot(local, way), dot(local, vec2(-way.y, way.x)));
    vec2 slope = vec2(0.0);
    for (int k = caustic_first; k < wave_bands; k++) {
        float steep = caustic_steep(k, strength, rain, footprint);
        if (steep <= 0.0) {
            continue;
        }
        vec4 t = (textureLod(cg_water_waves, wave_uv(q, k), 0.0) * 2.0 - 1.0) * wave_tex_peak;
        float swing = wave_swing(k);
        vec2 s = t.xy * cos(swing) + t.zw * sin(swing);
        slope += vec2(s.x, (k & 1) == 0 ? s.y : -s.y) * steep;
    }
    return along * slope.x + vec2(-along.y, along.x) * slope.y;
}

WaveBend water_waves_bent(vec2 local, float strength, float rain, float footprint) {
    float hour = frameTimeCounter / 3600.0;
    const vec2 way = vec2(wind_way);
    const float way_len = length(vec2(wind_way));
    const vec2 along = way / way_len;
    const vec2 across = vec2(-way.y, way.x) / way_len;
    vec2 q = vec2(dot(local, way), dot(local, vec2(-way.y, way.x)));
    vec2 slope = vec2(0.0);
    vec3 curve = vec3(0.0); // along-along, along-across, across-across
    for (int k = caustic_first; k < wave_bands; k++) {
        float steep = caustic_steep(k, strength, rain, footprint);
        if (steep <= 0.0) {
            continue;
        }
        float flip = (k & 1) == 0 ? 1.0 : -1.0;
        vec2 uv = vec2(q.x, q.y * flip) / wave_span[k] + wave_shift[k];
        float turn = fract(wave_swings[k] * hour);
        vec4 t = (textureLod(cg_water_waves, uv, 0.0) * 2.0 - 1.0) * wave_tex_peak;
        float swing = TAU * turn;
        vec2 s = t.xy * cos(swing) + t.zw * sin(swing);
        slope += vec2(s.x, s.y * flip) * steep;
        // The curvature at this moment of the swing: between the two stored moments either side of it.
        vec3 c = (textureLod(cg_water_curve, vec3(uv, turn + 0.5 / 16.0), 0.0).rgb * 2.0 - 1.0) * wave_curve_peak;
        // Per block: the pattern is span / way_len blocks across.
        curve += vec3(c.x, c.y * flip, c.z) * (steep * way_len / wave_span[k]);
    }
    WaveBend w;
    w.slope = along * slope.x + across * slope.y;
    w.curve = curve.x * outerProduct(along, along) + curve.y * (outerProduct(along, across) + outerProduct(across, along))
            + curve.z * outerProduct(across, across);
    return w;
}

// A point (scene space) within 1024 blocks, for the waves: whole multiples of 1024 taken off the world position, so
// it stays exact far from the world's origin and the pattern (which repeats every 1024) doesn't change.
vec2 water_local(vec3 scene_pos) {
    return vec2(cameraPositionInt.xz & 1023) + cameraPositionFract.xz + scene_pos.xz;
}

// Calm and choppy stretches, hundreds of blocks across: the waves' strength there (0.4 .. 1.5).
float water_chop(vec3 scene_pos) {
    vec2 p = vec2(cameraPositionInt.xz & 8191) + cameraPositionFract.xz + scene_pos.xz;
    float a = textureLod(cg_cloud_noise, vec3(p.x / 2048.0, 0.29, p.y / 2048.0), 0.0).a;
    return mix(0.4, 1.5, smoothstep(0.3, 0.7, a));
}

// How much the wind ruffles the small waves at a place (0.45 .. 2, about 1 on average): the gusts that come down off the
// land and run out over the water (lib/gust.glsl, the ones the grass bends under), and between them slicks, long smooth
// lanes laid out along the wind that hardly move. Where the small waves are finer than a pixel this is what a far sea
// shows: dark ruffled patches on their way somewhere, pale lanes between them. footprint: how wide the spot one pixel
// covers there is (blocks): a gust front narrower than that counts as the average one.
float water_gust(vec3 scene_pos, float footprint) {
    vec2 p = vec2(cameraPositionInt.xz & 8191) + cameraPositionFract.xz + scene_pos.xz;
    const vec2 way = vec2(wind_way);
    // Along the wind and across it; every repeat a whole number of times in 8192.
    vec2 q = vec2(dot(p, way), dot(p, vec2(-way.y, way.x)));
    float move = float(cloud_ticks() % 192000) / 192000.0;
    float lanes = textureLod(cg_cloud_noise, vec3(q.x / 8192.0 - 7.0 * move, 0.47, q.y / 1024.0), 0.0).a;
    float gust = mix(gust_at(gust_place(scene_pos), frameTimeCounter), 0.22, smoothstep(12.0, 45.0, footprint));
    return mix(0.45, 1.0, smoothstep(0.34, 0.6, lanes)) + 1.05 * gust;
}

vec3 wave_normal(Waves w) {
    return normalize(vec3(-w.slope.x, 1.0, -w.slope.y));
}

// The waves too fine to show (rough: their slopes' variance) tilt the water you see towards you: of all their facets,
// those turned towards you show more of themselves, and at a grazing look those turned away hide behind the crests.
// On average (each facet counted by how much of it you see) the slope towards you is rough / tan(elevation) looking
// down from high, about 1.25 times its spread at a grazing look. So far water mirrors the sky higher up (bluer than
// the horizon), reflects less and shows more of its own colour, as a real sea does. The slope to add (d height / dx,
// dz); to_eye: towards your eye.
vec2 facing_tilt(float rough, vec3 to_eye) {
    float across = length(to_eye.xz);
    if (rough <= 0.0 || across < 1e-4) {
        return vec2(0.0);
    }
    float tan_e = abs(to_eye.y) / across;
    return -to_eye.xz / across * (rough / (tan_e + 0.8 * sqrt(rough)));
}

// The look the water mirrors: to_eye off its surface n. The back of a wave throws it down towards the horizon, but much of
// that back is hidden behind its own crest, and what leaves it so low meets the next wave, which sends it on up. So it
// goes down only half of the way: the waves' backs take the tone of the sky a little over the horizon and not its palest
// band, and lie on the sea as brush strokes, not as white rags. (In the evening the low sky is the best of it: nearly all.)
vec3 water_look(vec3 to_eye, vec3 n) {
    vec3 r = reflect(-to_eye, n);
    if (n.y > 0.5 && to_eye.y > 0.0) {
        float held = mix(0.15, 0.55, smoothstep(0.1, 0.4, abs(g_sun_dir.y)));
        r = normalize(vec3(r.x, r.y + held * max(to_eye.y - r.y, 0.0), r.z));
    }
    return r;
}

// Rain on the water: each drop makes a ring that spreads to 0.4 blocks and dies away, about one a second in each
// 0.24-block cell, at random times and places. The slope it adds (scaled by amount), and through rough what it adds
// where its rings are finer than a pixel.
vec2 rain_rings(vec2 local, float amount, float footprint, inout float rough) {
    const float cell = 0.24;
    const float period = 1.0 / 0.9; // seconds between one cell's drops (3240 of them each hour: a whole number)
    const float spread = 0.4;
    const float ripple = 0.07;
    float fade = 1.0 - smoothstep(0.012, 0.035, footprint);
    rough += (1.0 - fade) * amount * 0.06;
    if (fade <= 0.0 || amount <= 0.0) {
        return vec2(0.0);
    }
    vec2 g = local / cell;
    ivec2 base = ivec2(floor(g));
    vec2 slope = vec2(0.0);
    for (int y = -1; y <= 1; y++) {
        for (int x = -1; x <= 1; x++) {
            ivec2 c = base + ivec2(x, y);
            uvec2 cu = uvec2(c + 65536);
            float phase = hash33(uvec3(cu, 90u)).x;
            float clock = frameTimeCounter / period + phase;
            float age = fract(clock);
            uint drop = uint(floor(clock));
            vec3 h = hash33(uvec3(cu, drop * 8u + 91u));
            vec2 centre = (vec2(c) + 0.1 + 0.8 * h.xy) * cell;
            vec2 d = local - centre;
            float r = length(d);
            float x_ring = r - spread * sqrt(age);
            float env = exp(-x_ring * x_ring / (0.035 * 0.035)) * sqr(1.0 - age);
            float s = cos(TAU * x_ring / ripple) * env;
            slope += d / max(r, 1e-3) * s;
        }
    }
    return slope * amount * 0.6 * fade;
}

// How the waves focus the light on what lies below blocks under the surface (caustics): the light through a spot of
// the surface, bent at its wave's slope (Snell's law), is followed down that far, and the patch it lands on compared
// with the patch it left: where the surface's curvature bends the light together it lands on less and is brighter,
// where it spreads it, darker. 1 for flat water and right under the surface. local: the spot on the surface right over
// the point (water_local); light_dir: towards the light; footprint: how fine the pattern may be there (blocks): waves
// smaller than that only blur it, so they don't count.
//
// The light is looked for where it left the surface (a step back along the way it was bent), which is what draws a
// net of thin bright lines instead of a relief of the waves, and the size of the patch comes from the waves' own
// curvature there (water_waves_bent), exact and smooth. The floor gets about as much light as under flat water
// (within a few parts in a hundred, measured over these waves), only gathered into lines.
//
// How far down the bent light is followed (the reach): it grows over the first block down and then holds at the
// depth where the finest waves that count draw their lines sharpest, since past it they would cross and blur into
// a grain. So in shallow water the ripples draw a fine net, meshes a third to half a block across. Deeper down (and
// further from you) the finest ripples no longer count (footprint), and the reach grows with the finest that still
// do, so the longer waves take over with a wider, softer net, as the lines on a deep floor are.
// For the look: the lines' brightest parts roll off softly towards two and a half times the flat water's light (a
// hard cap at four read as white lines pasted on bright sand), and the lines lose their contrast with depth (by e
// every 14 blocks below the surface), as the light scattered on its way down fills in between them.
const float caustic_reach = 3.5;
const float caustic_fine = 0.06;
const float caustic_top = 2.5;

// Where the light through a surface of that slope lands, from the spot it went in at.
vec2 caustic_fall(vec2 slope, vec3 light_dir, float reach) {
    vec3 down = refract(-light_dir, normalize(vec3(-slope.x, 1.0, -slope.y)), 1.0 / water_ior);
    return down.xz * (reach / max(-down.y, 0.2));
}

float caustic_focus(vec2 local, vec3 light_dir, float strength, float rain, float below, float footprint) {
    footprint = max(footprint, caustic_fine);
    // The ripples that draw the lines are on calm water too: the lines follow the waves' strength only part of the way.
    strength = 0.6 * WATER_WAVES + 0.4 * strength;
    float reach = caustic_reach * (1.0 - exp(-below * 1.2)) * pow(footprint / caustic_fine, 0.8);
    vec2 flat_fall = caustic_fall(vec2(0.0), light_dir, reach);
    vec2 over = caustic_fall(caustic_slope(local, strength, rain, footprint), light_dir, reach);
    WaveBend w = water_waves_bent(local - (over - flat_fall), strength, rain, footprint);
    // How the landing spot moves with the slope (Snell's law has no short form for it: two small steps), times how
    // the slope changes with the place.
    const float step = 0.004;
    vec2 fall = caustic_fall(w.slope, light_dir, reach);
    mat2 by_slope = mat2((caustic_fall(w.slope + vec2(step, 0.0), light_dir, reach) - fall) / step,
                         (caustic_fall(w.slope + vec2(0.0, step), light_dir, reach) - fall) / step);
    mat2 spread = mat2(1.0) + by_slope * w.curve;
    float focus = 1.0 / max(abs(determinant(spread)), 1e-4);
    float more = max(focus - 1.0, 0.0);
    focus = min(focus, 1.0) + more / (1.0 + more / (caustic_top - 1.0));
    return 1.0 + (focus - 1.0) * exp(-below / 14.0);
}

#endif
