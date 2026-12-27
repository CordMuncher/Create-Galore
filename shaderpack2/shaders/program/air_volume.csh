// The air along 160 x 90 looks, 56 stretches each (lib/air.glsl): what it adds in front of whatever lies at the end of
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
// - Beams: dust and pollen shine where the light is broken, a lit piece of air with shade round it: under leaves, past
//   an eave, through a window. In the open there is nothing to see them against, so there is none, and at noon outdoors
//   hardly any.
// - Rain: silver veils that drift by, some thicker than others.
// - Smog (the Create: Smog mod's, when the Bridge says how much): a brown haze under the clouds.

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
const ivec3 workGroups = ivec3(20, 12, 1);

layout(rgba16f) writeonly uniform image2D colorimg13;
uniform sampler2D colortex13; // the ground map (program/air_ground.csh)
uniform float wetness; // rain, slow to come and slower to go (Iris)
uniform float cg_smog; // how thick the Create: Smog mod's smog is round you, 0..1 (the Create Galore Bridge; 0 without it)

const float MIST_BANK = 0.042;  // per block, deep in a bank of mist
const float MIST_WISP = 0.025;  // and in a wisp over open ground
const float GOLD = 0.0022;      // what floats in the evening air
const float BEAM = 0.01;        // what a beam shines on outdoors
const float BEAM_INDOORS = 0.07; // and in a room
const float RAIN_VEIL = 0.004;  // the veils of rain, on top of the haze it brings
const float SMOG = 0.022;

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
    vec2 world = vec2(cameraPositionInt.xz & 8191) + cameraPositionFract.xz + xz;
    vec4 wide = textureLod(cg_cloud_noise, vec3(world / 1024.0 - mist_drift(1024.0), 0.21).xzy, 0.0);
    vec4 fine = textureLod(cg_cloud_noise, vec3(world / 256.0 - mist_drift(256.0), 0.63).xzy, 0.0);
    // The ground map, blended between its places and read a little beside the spot, now here, now there, so a bank's edge
    // wanders and never runs along the map's own places; past its edge the open sea's.
    vec2 at = (xz + cameraPositionFract.xz + vec2(cameraPositionInt.xz & 15)) / air_map_cell - 0.5
            + (fine.rg - 0.5) * 3.0;
    ivec2 cam = cameraPositionInt.xz >> 4;
    ivec2 base = ivec2(floor(at));
    vec2 f = at - vec2(base);
    vec2 slot = vec2((cam + base) & (air_map_side - 1)) + 0.5 + f;
    vec4 ground = textureLod(colortex13, (vec2(air_map_at) + slot) / vec2(air_sum_size), 0.0);
    float edge = 1.0 - smoothstep(48.0, 60.0, max(abs(xz.x), abs(xz.y)) / air_map_cell);
    float known = mix(1.0, smoothstep(0.0, 1.0, ground.z), edge); // no mist where the land isn't known
    ground = mix(vec4(63.0, 0.0, 1.5, 63.0), ground, edge);
    // Mist lies in banks, lens-shaped and with a top and an edge you can see: where the noise is high the mist stands well
    // over the low ground, where it is low its top dips under it and the land is clear. More of them the deeper the
    // valley and over water, few on a plain. Too far off to tell them apart they even out.
    float valley = smoothstep(4.0, 30.0, ground.y);
    float water = clamp(ground.z - 1.0, 0.0, 1.0);
    float cover = 0.41 + 0.41 * max(valley, 0.8 * water);
    float n = mix(wide.a, fine.a, 0.3) + cover - 0.5;
    float bank = mix(smoothstep(0.42, 0.64, n), cover, smoothstep(40.0, 110.0, span));
    float deep = 8.0 + 0.4 * min(ground.y, 40.0);
    Mist m;
    m.top = ground.x + deep * (1.6 * bank - 0.6);
    m.soft = 0.7 + 0.07 * deep;
    m.density = MIST_BANK * hour * bank * known;
    float wisp = smoothstep(0.5, 0.7, fine.a) * (1.0 - smoothstep(16.0, 48.0, span));
    m.sheet = ground.w + 1.0 + 2.5 * wisp;
    m.sheet_density = MIST_WISP * hour * wisp * known;
    return m;
}

// The highest any mist can stand round a place (program/air_ground.csh), past the map's edge over the open sea.
float mist_top(vec2 xz) {
    if (max(abs(xz.x), abs(xz.y)) > 46.0 * air_map_cell) {
        return 1000.0;
    }
    ivec2 place = (cameraPositionInt.xz + ivec2(floor(xz + cameraPositionFract.xz))) >> 4;
    return texelFetch(colortex13, air_tops_at + (place & (air_map_side - 1)), 0).x;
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
    // The air is painted with three colours: a low sun's light is gold towards the sun and a plain cream away from it, and
    // where only the sky gets in it is a clear blue. Taken as they are, a dawn's red sun and violet sky would mix to pink.
    const vec3 gold_tone = vec3(1.28, 0.98, 0.52);
    const vec3 cream_tone = vec3(1.04, 1.0, 0.88);
    const vec3 blue_tone = vec3(0.74, 1.02, 1.5);
    vec3 sun_tone = luminance(g_light_color.rgb) * mix(cream_tone, gold_tone, smoothstep(0.0, 0.95, cos_light));
    sun_tone = mix(g_light_color.rgb, sun_tone, 0.9 * low_sun);
    vec3 gold_light = sun_tone * (0.03 + 0.07 * forward(cos_light, 0.65));
    float gold = GOLD * low_sun * (1.0 - rainStrength) * (1.0 - g_water.z);
    vec3 mist_sky = 0.5 * g_sky_up.rgb + 0.25 * g_sky_side.rgb;
    mist_sky = mix(mist_sky, luminance(mist_sky) * blue_tone, 0.75);
    vec3 mist_sun = sun_tone * (0.16 + 0.1 * forward(cos_light, 0.55));
    float hour = mist_hour();
    bool looks_low = hour > 0.0 || gold > 0.0; // whether anything needs the land's low ground: most of the day nothing does
    float dry_density = haze_thickness();
    vec3 beam_light = sun_tone * (0.09 + 0.09 * forward(cos_light, 0.55));
    float beam_hour = mix(0.25, 1.0, g_light_dir.w * (1.0 - smoothstep(0.3, 0.75, g_light_dir.y))) * (1.0 - 0.7 * rainStrength);
    const vec3 silver = vec3(0.9, 1.0, 1.16);
    vec3 rain_light = luminance(g_sky_up.rgb) * silver * (0.85 + 0.45 * smoothstep(-0.1, 0.4, dir.y));
    dry_color = mix(dry_color, luminance(dry_color) * silver, 0.75 * rainStrength);
    vec3 smog_light = luminance(g_sky_up.rgb + 0.3 * g_light_color.rgb) * vec3(0.235, 0.205, 0.13); // soot takes most of it

    vec3 added = vec3(0.0);
    float clear = 1.0;       // what gets through the mist
    vec3 dry_clear = vec3(1.0); // and through the dry air
    // For the sky, whose own colour holds the dry air's light already:
    vec3 sky_added = vec3(0.0); // what mist, rain, smog and gold add
    vec3 dry_seen = vec3(0.0);  // the dry air's light in front of the mist
    vec3 dry_alone = vec3(0.0); // and all of it, if there were no mist
    float shaded = 0.0;         // how much of that light the shade of clouds and hills takes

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
        if (light.a <= 0.1 && t > 40.0) { // in the ground, or deep in a cave: nothing in the air there shows
            imageStore(colorimg13, air_sum_tile(i) + look, vec4(added, clear));
            t0 = t1;
            continue;
        }

        // The dry air.
        vec3 dry = (haze_run(dir, t1) - haze_run(dir, t0)) * dry_density * haze_share(y0, y1) * open * haze_gives;
        vec3 dry_light = dry_color * (1.0 - dry_sun + dry_sun * light.rgb);

        // The mist, and how high over the land's low ground this is, for what floats in the evening air: only where
        // either can be, which is far from everywhere.
        Mist m = Mist(0.0, 1.0, 0.0, -1000.0, 0.0);
        float wide = look_wide * t * 0.4;
        if (looks_low && outside > 0.0 && t < 1500.0) {
            float over = min(y0, y1) - mist_top(p.xz);
            if ((hour > 0.0 && over < 8.0 * (2.5 + wide)) || (gold > 0.0 && t < 240.0 && over < 90.0)) {
                m = mist_at(p.xz, hour, span);
            }
        }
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
        float rain = rainStrength * under_clouds * outside > 0.0 ? RAIN_VEIL * rainStrength * rain_veil(p.xz, span) * outside * under_clouds : 0.0;
        float smog = SMOG * cg_smog * open * under_clouds * smoothstep(0.0, 24.0, t);

        // What only shows with the sun in it.
        float floating = gold * outside * smoothstep(4.0, 48.0, t) * (1.0 - smoothstep(100.0, 240.0, t))
                * (1.0 - smoothstep(30.0, 90.0, 0.5 * (y0 + y1) - m.sheet))
                * (1.0 - 0.9 * smoothstep(0.03, 0.2, -dir.y)); // (and hardly any over the land below you)
        // A beam is light with shade round it: this place against the 16 blocks about it.
        float beam = 0.0;
        if (t < 128.0 && max3(light.rgb) > 0.0) {
            // (In a room or a cave with a way out: where no sky gets in, sunlight can only be some that a cell in the wall
            // holds of the outside, and drew patches of fog on a cave's walls and corners that came and went as you moved.)
            float covered = (1.0 - smoothstep(0.5, 0.9, light.a)) * smoothstep(0.04, 0.25, light.a) * (1.0 - smoothstep(16.0, 40.0, t));
            float broken = smoothstep(0.1, 0.8, 1.0 - luminance(air_light(p, 8.0).rgb));
            // (Indoors too: open air the Bridge has no light for counts as covered, and would glow all over.)
            beam = broken * mix(BEAM * beam_hour, BEAM_INDOORS, covered) * smoothstep(0.0, 0.15, light.a) * (1.0 - smoothstep(32.0, 128.0, t));
        }

        float all = mist + rain + smog;
        float all_part = 1.0 - exp(-all * span);
        vec3 all_light = (mist_light * mist + rain_light * rain + smog_light * smog) / max(all, 1e-6);
        vec3 dry_part = 1.0 - exp(-dry);
        vec3 seen = all_light * all_part;
        vec3 lit = (gold_light * floating + beam_light * beam) * light.rgb * span;
        added += dry_clear * clear * (seen + lit + dry_light * dry_part);
        // The sky has a glow of its own round a low sun: half the gold is enough there.
        sky_added += dry_clear * clear * (seen + 0.5 * lit);
        dry_seen += dry_clear * clear * dry_light * dry_part;
        dry_alone += dry_clear * dry_light * dry_part;
        shaded += luminance(dry_clear * dry_part * (dry_color - dry_light));
        clear *= 1.0 - all_part;
        dry_clear *= 1.0 - dry_part;
        imageStore(colorimg13, air_sum_tile(i) + look, vec4(added, clear));
        t0 = t1;
    }
    // The mist hides the sky with the dry air's light in it; what of that light lies before the mist comes back. And the
    // shade on the air darkens the sky, all colours alike and never by more than half: taken off colour by colour, the blue
    // would go first and leave a closed deck red.
    vec3 sky = sky_added + max(dry_seen - clear * dry_alone, 0.0);
    clear *= 1.0 - 0.5 * clamp(shaded / max(luminance(dry_color), 1e-6), 0.0, 1.0);
    imageStore(colorimg13, air_sum_tile(air_stretches) + look, vec4(sky, clear));
}
