// The air along 192 x 108 looks, 64 stretches each (lib/air.glsl): what it adds in front of whatever lies at the end of
// a stretch, and what its mist hides of it. Each stretch is summed exactly for air that is even along it, and each
// kind of air is averaged over the heights the stretch runs through by formula, so a thin layer of mist can't fall
// between two stretches.
//
// What the air is made of (ART.md):
// - Dry air, everywhere, thickest at sea level: the sky's colour behind it, blue first. Part of it is sunlight, so where
//   a hill, a tree or a cloud keeps the sun off it stays dark, and the rest reads as beams. A low sun lights it gold.
// - Mist: a layer over the land's low ground with a top you can look down on, from late at night until the sun has
//   burned it off, thin in the evening, and after rain. Cream where the sun gets in, lilac-blue where it doesn't.
// - Gold: what floats in the air on a dry evening or morning, near you, seen only where the low sun shines through it.
// - Dust under roofs and deep under leaves: nothing until the sun shines through it, at any hour.
// - Rain: silver veils that drift by, some thicker than others.
// - Smog (the Create: Smog mod's, when the Bridge says how much): a brown haze under the clouds.
// - Lamps: the light in the air round them (program/voxel_light.csh), soft and only near them. The Nether and the End have
//   only this; their own haze is in program/fog.fsh.

#include "/lib/settings.glsl"
#include "/lib/common.glsl"
#include "/lib/view.glsl"
#include "/lib/frame.glsl"
#include "/lib/globals.glsl"
#include "/lib/voxel_sample.glsl"
#if defined SUNLIGHT
#include "/lib/sky.glsl"
#include "/lib/wind.glsl"
#include "/lib/haze.glsl"
#define AIR_LIGHT_READ
#endif
#include "/lib/air.glsl"

layout(local_size_x = 8, local_size_y = 8) in;
const ivec3 workGroups = ivec3(24, 14, 1);

layout(rgba16f) writeonly uniform image2D colorimg13;
uniform ivec2 eyeBrightnessSmooth;
uniform int isEyeInWater;

// The light of lamps in the air at a point (scene space): the per-block light, which in the open takes light from every
// side and so is the light in the air itself. Strong light counts for far more than weak, so it gathers round the lamps;
// it starts a few steps from your eyes (your own torch doesn't fog your view) and is gone before the voxel box ends.
vec3 lamps_in_air(vec3 scene_pos, float t) {
    vec3 p = vox_pos(scene_pos);
    vec3 r = abs(p - vox_box_middle()) / vec3(vox_half);
    float there = (1.0 - smoothstep(0.6, 0.95, max(r.x, r.z))) * (1.0 - smoothstep(0.5, 0.9, r.y)) * smoothstep(2.0, 14.0, t);
    if (there <= 0.0) {
        return vec3(0.0);
    }
    vec4 light = sample_block_table(cg_blk_tex, p);
    vec3 c = light.rgb * light.a;
    float top = max3(c);
    return top > 0.0 ? c * top * there : vec3(0.0);
}

// How strong it shows: faint by day out in the open, full at night, under a roof and underground.
float lamps_strength() {
#if defined SUNLIGHT
    float open = float(eyeBrightnessSmooth.y) / 240.0;
    return LIGHT_FOG * mix(1.0, 0.15, open * smoothstep(-0.05, 0.15, g_sun_dir.w));
#elif defined WORLD_NETHER
    return LIGHT_FOG * 2.0;
#else
    return LIGHT_FOG;
#endif
}
const float LAMP_GLOW = 0.05; // per block of air, against the light on a surface there

// The lamps' light alone, along one look: the Nether's and the End's air, and water anywhere.
void only_lamps(ivec2 look, vec3 dir) {
    float lamps = LAMP_GLOW * lamps_strength();
    vec3 added = vec3(0.0);
    float t0 = 0.0;
    for (int i = 0; i < air_stretches; i++) {
        float t1 = air_start(float(i + 1));
        float t = 0.5 * (t0 + t1);
        if (t < float(vox_half.x)) {
            added += lamps_in_air(dir * t, t) * lamps * (t1 - t0);
        }
        imageStore(colorimg13, air_sum_tile(i) + look, vec4(added, 1.0));
        t0 = t1;
    }
    imageStore(colorimg13, air_sum_tile(air_stretches) + look, vec4(added, 1.0));
}

#if defined SUNLIGHT
uniform sampler2D colortex13; // the ground map (program/air_ground.csh)
uniform float wetness; // rain, slow to come and slower to go (Iris)
uniform float cg_smog; // how thick the Create: Smog mod's smog is round you, 0..1 (the Create Galore Bridge; 0 without it)

const float MIST_VALLEY = 0.03; // per block, a valley's mist at its thickest
const float MIST_SHEET = 0.03;  // and the thin sheet's over open ground
const float GOLD = 0.0022;      // what floats in the evening air
const float DUST = 0.012;       // and under a roof
const float RAIN_VEIL = 0.004;  // the veils of rain, on top of the haze it brings
const float SMOG = 0.03;

// --- Where and when mist lies ----------------------------------------------------------------------------------------

// How much mist the hour brings (0..1): it gathers through the night, is thickest at sunrise and gone by the middle of
// the morning; a little comes back at sundown. And after rain, while the land is still wet.
float mist_hour() {
    float t = float(worldTime);
    float morning = t < 12000.0 ? 1.0 - smoothstep(600.0, 3600.0, t) : smoothstep(20500.0, 23000.0, t);
    float evening = 0.35 * smoothstep(11300.0, 13200.0, t);
    // No two mornings alike: from a thin one to a thick one.
    float day = hash33(uvec3(uint(t < 12000.0 ? worldDay : worldDay + 1), 7u, 11u)).x;
    float dry = max(mix(0.6, 1.0, day) * morning, evening);
    return max(dry, 0.7 * wetness * (1.0 - rainStrength));
}

struct Mist {
    float top;     // the height the valley's mist reaches
    float soft;    // over how many blocks it thins out there
    float density; // per block, deep in it
    float sheet;   // the same of the thin sheet over the ground: its top
    float sheet_density;
};

// How far the wind has carried the mist, in turns of its noise (whole turns whenever the clock starts over).
vec2 mist_drift(float blocks) {
    return cloud_drift() / blocks;
}

// The mist round a place (blocks from the camera, x and z), as a stretch span blocks long sees it.
Mist mist_at(vec2 xz, float hour, float span) {
    // The ground map, blended between its places; past its edge the open sea's.
    vec2 at = (xz + cameraPositionFract.xz + vec2(cameraPositionInt.xz & 15)) / air_map_cell - 0.5;
    ivec2 cam = cameraPositionInt.xz >> 4;
    ivec2 base = ivec2(floor(at));
    vec2 f = at - vec2(base);
    vec2 slot = vec2((cam + base) & (air_map_side - 1)) + 0.5 + f;
    vec4 ground = textureLod(colortex13, (vec2(air_map_at) + slot) / vec2(air_sum_size), 0.0);
    float edge = 1.0 - smoothstep(48.0, 60.0, max(abs(at.x), abs(at.y)));
    ground = mix(vec4(63.0, 0.0, 0.0, 63.0), ground, edge * step(0.99, ground.z));
    // Uneven: swells some 200 blocks wide in how high it stands, patches of 60 in how thick it lies. Where a stretch is
    // too long to see them they even out.
    vec2 world = vec2(cameraPositionInt.xz & 8191) + cameraPositionFract.xz + xz;
    vec4 wide = textureLod(cg_cloud_noise, vec3(world / 1024.0 - mist_drift(1024.0), 0.21).xzy, 0.0);
    vec4 fine = textureLod(cg_cloud_noise, vec3(world / 256.0 - mist_drift(256.0), 0.63).xzy, 0.0);
    float swell = (wide.a - 0.5) * 2.0 * (1.0 - smoothstep(60.0, 160.0, span));
    float patches = mix(0.5, smoothstep(0.35, 0.65, fine.a), 1.0 - smoothstep(16.0, 48.0, span));
    // A valley fills up; flat land and the sea only have the sheet.
    float valley = smoothstep(3.0, 24.0, ground.y);
    float deep = 5.0 + 0.45 * min(ground.y, 40.0);
    Mist m;
    m.top = ground.x + deep * (1.0 + 0.5 * swell);
    m.soft = 1.0 + 0.16 * deep;
    m.density = MIST_VALLEY * hour * valley * (0.75 + 0.5 * patches);
    m.sheet = ground.w + 2.0 + 2.0 * patches;
    m.sheet_density = MIST_SHEET * hour * patches;
    return m;
}

// The layer's average thickness along a line between two heights: full under its top, gone over it, by a smooth step
// whose sum has a formula.
float softplus(float x) {
    return x > 20.0 ? x : log(1.0 + exp(x));
}

float layer_between(float top, float soft, float y0, float y1) {
    if (abs(y1 - y0) < 0.05) {
        return 1.0 / (1.0 + exp((0.5 * (y0 + y1) - top) / soft));
    }
    return soft * (softplus((top - y0) / soft) - softplus((top - y1) / soft)) / (y1 - y0);
}

// How thick the rain falls at a place (blocks from the camera): bands a hundred blocks and more wide that the wind drives
// along at 8 blocks a second, so nearer and farther ones slide past each other. About 1 on average.
float rain_veil(vec2 xz, float span) {
    vec2 world = vec2(cameraPositionInt.xz & 1023) + cameraPositionFract.xz + xz;
    float blown = float(cloud_ticks() % 2560) * 0.4; // whole turns of the noise's 1024 blocks
    vec4 n = textureLod(cg_cloud_noise, vec3((world - blown * vec2(1.0, -2.0)) / 1024.0, 0.44).xzy, 0.0);
    return mix(1.0, 2.6 * smoothstep(0.35, 0.75, n.a), 1.0 - smoothstep(100.0, 250.0, span));
}

float forward(float cos_theta, float g) {
    float d = 1.0 + g * g - 2.0 * g * cos_theta;
    return (1.0 - g * g) / (d * sqrt(d));
}

#endif

void main() {
    ivec2 look = ivec2(gl_GlobalInvocationID.xy);
    if (any(greaterThanEqual(look, air_looks))) {
        return;
    }
    vec2 ndc = (vec2(look) + 0.5) / vec2(air_looks) * 2.0 - 1.0;
    vec4 v = gbufferProjectionInverse * vec4(ndc, 1.0, 1.0);
    vec3 dir = normalize(mat3(gbufferModelViewInverse) * (v.xyz / v.w));
#if !defined SUNLIGHT
    only_lamps(look, dir);
#else
    if (isEyeInWater != 0) {
        only_lamps(look, dir);
        return;
    }
    float look_wide = 2.0 / (gbufferProjection[1][1] * float(air_looks.y)); // the angle between two looks

    // What the whole look shares.
    float cos_light = dot(dir, g_light_dir.xyz);
    float low_sun = g_light_dir.w * (1.0 - smoothstep(0.08, 0.42, g_light_dir.y));
    vec3 behind = normalize(vec3(dir.x, max(dir.y, 0.0) + 0.05, dir.z));
    vec3 dry_color = sky_look(sky_air_seen(behind), behind);
    float dry_sun = mix(0.35, 0.8, sqr(0.5 + 0.5 * cos_light)) * mix(1.0, 0.25, rainStrength); // the sunlight's part of it
    vec3 gold_light = g_light_color.rgb * (0.03 + 0.07 * forward(cos_light, 0.65));
    float gold = GOLD * low_sun * (1.0 - rainStrength) * (1.0 - g_water.z);
    vec3 mist_sky = 0.5 * g_sky_up.rgb + 0.25 * g_sky_side.rgb;
    vec3 mist_sun = g_light_color.rgb * (0.16 + 0.1 * forward(cos_light, 0.55));
    float hour = mist_hour();
    float dry_density = haze_thickness() * (1.0 + 0.6 * low_sun);
    vec3 rain_light = luminance(g_sky_up.rgb) * vec3(1.35, 1.45, 1.6) * (0.75 + 0.5 * smoothstep(-0.1, 0.4, dir.y));
    vec3 smog_light = (g_sky_up.rgb + 0.35 * g_light_color.rgb) * vec3(0.42, 0.34, 0.25);

    float lamps = LAMP_GLOW * lamps_strength();
    vec3 added = vec3(0.0);
    float clear = 1.0;       // what gets through the mist
    vec3 dry_clear = vec3(1.0); // and through the dry air
    vec3 sky_added = vec3(0.0);
    float shade = 0.0;       // how much of the dry air's light is missing, for the sky

    float t0 = 0.0;
    for (int i = 0; i < air_stretches; i++) {
        float t1 = air_start(float(i + 1));
        float span = t1 - t0;
        float t = 0.5 * (t0 + t1);
        vec3 p = dir * t;
        float y0 = cameraPosition.y + dir.y * t0;
        float y1 = cameraPosition.y + dir.y * t1;
        vec4 light = air_light(p, max(span * 0.5, look_wide * t));
        float open = smoothstep(0.1, 0.7, light.a);
        float outside = smoothstep(0.6, 1.0, light.a);

        // The dry air.
        vec3 dry = (haze_run(t1) - haze_run(t0)) * dry_density * haze_share(y0, y1) * open * haze_gives;
        vec3 dry_light = dry_color * (1.0 - dry_sun + dry_sun * light.rgb);

        // The mist.
        Mist m = mist_at(p.xz, hour, span);
        float wide = look_wide * t * 0.4;
        m.soft = sqrt(m.soft * m.soft + wide * wide);
        float sheet_soft = sqrt(1.4 + wide * wide);
        float mist = (layer_between(m.top, m.soft, y0, y1) * m.density
                + layer_between(m.sheet, sheet_soft, y0, y1) * m.sheet_density) * outside * (0.35 + 0.65 * smoothstep(0.0, 48.0, t))
                * (1.0 - smoothstep(500.0, 1500.0, t));
        // The sun's way through it down to here.
        float under = m.density * m.soft * softplus((m.top - 0.5 * (y0 + y1)) / m.soft) / max(g_light_dir.y, 0.12);
        vec3 mist_light = mist_sky + mist_sun * light.rgb * exp(-0.6 * min(under, 20.0));

        // The rain's veils and the smog, both only under the clouds.
        float under_clouds = 1.0 - smoothstep(150.0, 215.0, 0.5 * (y0 + y1));
        float rain = rainStrength > 0.0 ? RAIN_VEIL * rainStrength * rain_veil(p.xz, span) * outside * under_clouds : 0.0;
        float smog = SMOG * cg_smog * open * under_clouds * smoothstep(0.0, 24.0, t);

        // What only shows with the sun in it.
        float floating = gold * outside * smoothstep(4.0, 48.0, t) * (1.0 - smoothstep(100.0, 240.0, t))
                * (1.0 - smoothstep(30.0, 90.0, 0.5 * (y0 + y1) - m.sheet));
        float dust = DUST * (1.0 - smoothstep(0.7, 0.97, light.a)) * (1.0 - smoothstep(32.0, 64.0, t));

        float all = mist + rain + smog;
        float all_part = 1.0 - exp(-all * span);
        vec3 all_light = (mist_light * mist + rain_light * rain + smog_light * smog) / max(all, 1e-6);
        vec3 dry_part = 1.0 - exp(-dry);
        vec3 seen = all_light * all_part + (gold_light * floating + mist_sun * dust) * light.rgb * span;
        if (t < float(vox_half.x)) {
            seen += lamps_in_air(p, t) * lamps * span;
        }
        added += dry_clear * clear * (seen + dry_light * dry_part);
        sky_added += dry_clear * clear * seen;
        shade += dry_clear.g * dry_part.g * dry_sun * (1.0 - luminance(light.rgb));
        clear *= 1.0 - all_part;
        dry_clear *= 1.0 - dry_part;
        imageStore(colorimg13, air_sum_tile(i) + look, vec4(added, clear));
        t0 = t1;
    }
    imageStore(colorimg13, air_sum_tile(air_stretches) + look, vec4(sky_added, clear * (1.0 - clamp(shade, 0.0, 0.9))));
#endif
}
