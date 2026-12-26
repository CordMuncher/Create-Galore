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
// - Rain: silver veils that drift by, some thicker than others.
// - Dust under roofs and deep under leaves: nothing until the sun shines through it.
// - Lamps: the light in the air round them (lib/voxel_sample.glsl), soft and only near them.

#include "/lib/settings.glsl"
#include "/lib/common.glsl"
#include "/lib/view.glsl"
#include "/lib/frame.glsl"
#include "/lib/globals.glsl"
#include "/lib/sky.glsl"
#include "/lib/wind.glsl"
#include "/lib/haze.glsl"
#define AIR_LIGHT_READ
#include "/lib/air.glsl"

layout(local_size_x = 8, local_size_y = 8) in;
const ivec3 workGroups = ivec3(24, 14, 1);

layout(rgba16f) writeonly uniform image2D colorimg13;
uniform sampler2D colortex13; // the ground map (program/air_ground.csh)
uniform float wetness; // rain, slow to come and slower to go (Iris)
uniform int isEyeInWater;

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
    float top;     // the height its top lies at
    float soft;    // over how many blocks it thins out there
    float density; // per block, deep in it
};

Mist mist_at(vec2 xz, float hour) {
    // The ground map, blended between its places; past its edge the open sea's.
    vec2 at = (xz + cameraPositionFract.xz + vec2(cameraPositionInt.xz & 15)) / air_map_cell - 0.5;
    ivec2 cam = cameraPositionInt.xz >> 4;
    ivec2 base = ivec2(floor(at));
    vec2 f = at - vec2(base);
    vec2 slot = vec2((cam + base) & (air_map_side - 1)) + 0.5 + f;
    vec4 ground = textureLod(colortex13, (vec2(air_map_at) + slot) / vec2(air_sum_size), 0.0);
    float edge = 1.0 - smoothstep(48.0, 60.0, max(abs(at.x), abs(at.y)));
    ground = mix(vec4(63.0, 0.0, 0.0, 0.0), ground, edge * step(0.99, ground.z));
    // A valley fills up; flat land and the sea only have a thin sheet.
    float valley = smoothstep(2.0, 24.0, ground.y);
    Mist m;
    float deep = mix(3.0, 6.0 + 0.45 * min(ground.y, 40.0), valley);
    m.top = ground.x + deep;
    m.soft = 1.5 + 0.2 * deep;
    m.density = 0.024 * hour * mix(0.2, 1.0, valley);
    return m;
}

// The layer's average thickness along a line between two heights: full under its top, gone over it, by a smooth step
// whose sum has a formula.
float softplus(float x) {
    return x > 20.0 ? x : log(1.0 + exp(x));
}

float mist_between(Mist m, float y0, float y1) {
    if (abs(y1 - y0) < 0.05) {
        return 1.0 / (1.0 + exp((0.5 * (y0 + y1) - m.top) / m.soft));
    }
    return m.soft * (softplus((m.top - y0) / m.soft) - softplus((m.top - y1) / m.soft)) / (y1 - y0);
}

float forward(float cos_theta, float g) {
    float d = 1.0 + g * g - 2.0 * g * cos_theta;
    return (1.0 - g * g) / (d * sqrt(d));
}

void main() {
    ivec2 look = ivec2(gl_GlobalInvocationID.xy);
    if (any(greaterThanEqual(look, air_looks))) {
        return;
    }
    vec2 ndc = (vec2(look) + 0.5) / vec2(air_looks) * 2.0 - 1.0;
    vec4 v = gbufferProjectionInverse * vec4(ndc, 1.0, 1.0);
    vec3 dir = normalize(mat3(gbufferModelViewInverse) * (v.xyz / v.w));
    float look_wide = 2.0 / (gbufferProjection[1][1] * float(air_looks.y)); // the angle between two looks

    // What the whole look shares.
    float cos_light = dot(dir, g_light_dir.xyz);
    float low_sun = g_light_dir.w * (1.0 - smoothstep(0.08, 0.42, g_light_dir.y));
    vec3 behind = normalize(vec3(dir.x, max(dir.y, 0.0) + 0.05, dir.z));
    vec3 dry_color = sky_look(sky_air_seen(behind), behind);
    float dry_sun = mix(0.35, 0.8, sqr(0.5 + 0.5 * cos_light)) * mix(1.0, 0.25, rainStrength); // the sunlight's part of it
    vec3 gold = g_light_color.rgb * forward(cos_light, 0.7) * 0.05 * low_sun;
    vec3 mist_sky = 0.5 * g_sky_up.rgb + 0.25 * g_sky_side.rgb;
    vec3 mist_sun = g_light_color.rgb * (0.16 + 0.1 * forward(cos_light, 0.55));
    float hour = mist_hour();
    float dry_density = haze_thickness() * (1.0 + 1.2 * low_sun);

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

        // The dry air.
        vec3 dry = (haze_run(t1) - haze_run(t0)) * dry_density * haze_share(y0, y1) * open * haze_gives;
        vec3 dry_light = dry_color * (1.0 - dry_sun + dry_sun * light.rgb) + gold * light.rgb;

        // The mist.
        Mist m = mist_at(p.xz, hour);
        float wide = look_wide * t * 0.4;
        m.soft = sqrt(m.soft * m.soft + wide * wide);
        float mist = mist_between(m, y0, y1) * m.density * open * (0.35 + 0.65 * smoothstep(0.0, 48.0, t))
                * (1.0 - smoothstep(500.0, 1500.0, t));
        // The sun's way through it down to here.
        float under = m.density * m.soft * softplus((m.top - 0.5 * (y0 + y1)) / m.soft) / max(g_light_dir.y, 0.12);
        vec3 mist_light = mist_sky + mist_sun * light.rgb * exp(-0.6 * min(under, 20.0));

        // The dust.
        float dust = 0.012 * (1.0 - smoothstep(0.7, 0.97, light.a)) * (1.0 - smoothstep(32.0, 64.0, t));
        vec3 dust_light = mist_sun * light.rgb;

        float mist_part = 1.0 - exp(-mist * span);
        vec3 dry_part = 1.0 - exp(-dry);
        vec3 from_mist = clear * (mist_light * mist_part + dust_light * dust * span);
        added += dry_clear * (from_mist + clear * dry_light * dry_part);
        sky_added += dry_clear * from_mist;
        shade += dry_clear.g * dry_part.g * dry_sun * (1.0 - luminance(light.rgb));
        clear *= 1.0 - mist_part;
        dry_clear *= 1.0 - dry_part;
        imageStore(colorimg13, air_sum_tile(i) + look, vec4(added, clear));
        t0 = t1;
    }
    imageStore(colorimg13, air_sum_tile(air_stretches) + look, vec4(sky_added, clear * (1.0 - clamp(shade, 0.0, 0.9))));
}
