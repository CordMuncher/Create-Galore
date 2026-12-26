// The Overworld's clouds: heaped white cumulus standing on flat bases that gather round CLOUD_HEIGHT (Y 230 by
// default, always above the pollution's smog), drawn as real volumes (program/clouds.csh) instead of Minecraft's flat
// blocks, and a high thin layer of streaks far above them. What they are, and how the frame reads them back.
// - Shape: modelled, not grown out of noise. A few hundred clouds, each a cluster of turrets heaped up from round
//   bubbles carrying smaller bubbles, are built once by tools/cloud_field.py and stored (textures/cloud_field.dat) as
//   how far every point of a sky 4096 blocks across is from the nearest of them. So a look crosses clear air in long
//   strides, meets a cloud's surface exactly where it is, and finds the same cloud in the same place every frame:
//   nothing is missed on one frame and found on the next. The finest bubbles and the frayed bases are added while
//   drawing, from the noise volume (textures/cloud_noise.dat).
// - The weather: a slow map, kilometres across, says how much of the sky is cloud from place to place and how high the
//   clouds there grow: small flat fair-weather ones, cumulus, or big towers where the cover is thick. More cover makes
//   the clouds there swell and the next ones grow from small puffs (each has its own turn in the order), and a sky
//   that closes fills in between them with a grey sheet; rain closes it into a deck. With the Winds & Weather mod (and
//   the Bridge's map of it, lib/weather.glsl) how much cloud there is comes from the mod's weather instead; over its
//   storms the deck is deep and dark.
// - Light, in linear light like everything else: the sun's (or the moon's), dimmed by the cloud between a point and
//   the light (five looks towards it) and scattered again and again inside, so a side in the sun is white and the far
//   side falls into blue-grey shade, while thin edges towards the sun shine silver. The sky lights what stands open
//   to it and the folds between bubbles stay dark; the ground lights the bases from below. Through dusk and dawn the
//   low sky's glow. Far off they fade into the air's colour; seen from above in front of the land, the land's own haze
//   stays behind them (program/fog.fsh).
// - The high layer: thin streaks (cirrus) on a flat sheet far above, patchy from day to day, catching the light after
//   the low clouds have lost it.
// - Wind and time: the game's clock moves them (so they don't jump and they stay put when you reload; with the
//   daylight cycle stopped they stop too), at about CLOUD_SPEED blocks a second, the wind's direction wandering over
//   days; the small bubbles slowly turn over and rise as they go.
// - Reach: 5000 blocks, thinning out past 2500.
// They are worked out at half the render size each way and kept over frames (cg_cloud_img): this frame's half and
// last frame's side by side, each with its light (rgb, premultiplied) and what still gets through (a) above, and the
// distances (where the cloud starts, where most of it is, how far the look went) below. Their shadows on the land are
// a map in the sky's tables (cloud_shadow in lib/sky.glsl), and what water mirrors of them another (the sky mirror,
// lib/sky_mirror.glsl).

#if !defined LIB_CLOUDS
#define LIB_CLOUDS

#include "/lib/sky.glsl"
#include "/lib/wind.glsl"
#include "/lib/weather.glsl"

uniform sampler3D cg_cloud_field; // see tools/cloud_field.py

const float cloud_reach = 5000.0;
const float cloud_far_sky = 60000.0; // a look that went out to the sky, in the distances
const float cirrus_above = 900.0;    // the high layer, over where the main layer's bases gather

// The layer's heights (clouds_here, cloud_layer, cloud_bottom, cloud_depth) are in lib/sky.glsl, with the clouds'
// shadow map.

// The stored clouds (tools/cloud_field.py has the same numbers).
const float cloud_field_span = 4096.0;            // blocks before they repeat (a whole number of them in 8192)
const vec2 cloud_field_rows = vec2(192.0, 8.0);   // how tall it is, and how much of that is under the base
const float cloud_field_low = 40.0;               // the bytes: how far inside a cloud they reach,
const float cloud_field_range = 128.0;            // and over how many blocks in all
const float cloud_grow = 48.0;                    // blocks a cloud swells from first to last in the order

const float cloud_extinction = 0.14; // per block in a cloud's heart: half the light is gone in five blocks of it
const float cloud_edge = 8.0;       // blocks from a cloud's surface to where it is that thick
const float cloud_bumps = 9.0;       // how far the small bubbles move the surface out (and in), at most
const float cloud_fine = 3.0;        // and the finest ones, near by

// Where the noise sits: positions are taken within 8192 blocks (every noise repeats evenly into it) so they stay
// exact far from the world's origin.
vec3 cloud_origin() {
    return vec3(cameraPositionInt & 8191) + cameraPositionFract;
}

// How the small bubbles turn over on the clouds: they slip back 128 blocks and rise 128 every 160 minutes of game
// time (one repeat of their noise).
vec3 cloud_churn() {
    float f = float(cloud_ticks() % 192000) / 192000.0;
    return vec3(0.0, -128.0 * f, 128.0 * f);
}

// How far the weather has changed: one repeat of its noise every 16 days.
float cloud_weather_turn() {
    return float(cloud_ticks() % 384000) / 384000.0;
}

struct CloudMap {
    float level; // up to where in their order the clouds are there (0 the first few .. 1 all of them, half the sky)
    float size;  // how tall the clouds are against how they were built
    float base;  // where their bases are here (world Y)
    float deck;  // how far the sky between them is filled in by a closed sheet (0..1)
    float tall;  // how deep that sheet is (blocks)
    float shade; // how far into one of the mod's storms this is (0..1): its cloud is darker towards its base
    vec2 drift;  // how far the wind has carried the clouds (the same everywhere; kept here so it is worked out once)
};

// The weather at a place (noise-space xz, before the wind): two looks at the smooth noise, each for several things
// (its channels don't follow one another). All of it changes over hundreds of blocks.
CloudMap cloud_map(vec2 xz) {
    vec2 drift = cloud_drift();
    vec2 at = xz - drift;
    float turn = cloud_weather_turn();
    vec4 wide = textureLod(cg_cloud_noise, vec3(at.x / 8192.0, 0.37 + turn, at.y / 8192.0), 0.0);
    vec4 mid = textureLod(cg_cloud_noise, vec3((at.x + 1100.0) / 2048.0, 0.71 + turn, at.y / 2048.0), 0.0);
    CloudMap m;
    float weather = wide.a * 0.65 + mid.a * 0.35;
    float cover = (0.1 + 0.62 * smoothstep(0.25, 0.75, weather)) * CLOUD_AMOUNT;
    float grown = smoothstep(0.2, 0.6, wide.r); // how high clouds grow here
    float closed = 0.0; // how far the mod's weather closes the sky here
    float deep = 0.0;   // and how much deeper than it needs to
    float storm = 0.0;
#if defined MOD_WEATHER
    Weather theirs = weather_at(xz - cloud_origin().xz);
    if (theirs.known > 0.0) {
        float c = weather_cover(theirs.amount);
        closed = smoothstep(0.85, 1.0, c) * theirs.known;
        deep = max(c - 1.0, 0.0) * theirs.known;
        // The Cloud Amount option thins or thickens fair and broken skies, never a closed one.
        cover = mix(cover, mix(c * CLOUD_AMOUNT, c, closed), theirs.known);
        storm = closed * smoothstep(0.4, 0.65, theirs.dark) * smoothstep(0.85, 1.05, theirs.heaped);
        // The mod's flat kinds (overcast, drizzle, fog, mist) stay low.
        grown = mix(grown, grown * smoothstep(0.45, 0.9, theirs.heaped), theirs.known);
    }
#endif
    // A little more here and a little less there, over a few hundred blocks.
    cover = clamp(cover + (mid.g - 0.5) * 0.25 * smoothstep(0.0, 0.2, cover) * (1.0 - closed), 0.0, 1.0);
    // The level that fills that share of the sky (tools/cloud_field.py prints how much each one fills).
    float fill = weather_sky(cover);
    m.level = fill <= 0.004 ? -4.0 : 2.15 * sqrt(min(fill, 0.6)) - 0.45;
    m.deck = max(smoothstep(0.55, 0.9, fill), closed);
    m.size = mix(0.5, 1.0, grown) + 0.15 * smoothstep(0.3, 0.6, fill) * grown;
    float base = 16.0 * (mid.r - 0.5) + mix(-4.0, 4.0, grown);
    m.base = cloud_layer() + mix(clamp(base, -8.0, 10.0), -8.0, max(rainStrength, 0.7 * closed));
    m.tall = mix(26.0, 60.0 + 80.0 * deep, closed);
    // Rain closes everything into one deck.
    m.level = mix(m.level, 1.0, rainStrength);
    m.deck = mix(m.deck, 1.0, rainStrength);
    m.tall = mix(max(m.tall, 110.0 * storm), 70.0, rainStrength);
    m.shade = storm;
    m.drift = drift;
    return m;
}

// The weather part of the way from one place to another.
CloudMap cloud_map_between(CloudMap a, CloudMap b, float f) {
    CloudMap m;
    m.level = mix(a.level, b.level, f);
    m.size = mix(a.size, b.size, f);
    m.base = mix(a.base, b.base, f);
    m.deck = mix(a.deck, b.deck, f);
    m.tall = mix(a.tall, b.tall, f);
    m.shade = mix(a.shade, b.shade, f);
    m.drift = a.drift;
    return m;
}

// How far (blocks) a point is from the clouds' surface as they are stored, without the small bubbles: less than 0
// inside. p in noise space, y its height in the world. Never more than it really is by much, so a look can stride
// that far. One read of the stored field, and one more each only where they matter: close over the bases, and in the
// sheet of a closing sky.
float cloud_distance(vec3 p, float y, CloudMap map) {
    vec2 at = p.xz - map.drift;
    float z = y - map.base;
    float up = z / map.size;
    float row = clamp(up, 4.0 - cloud_field_rows.y, cloud_field_rows.x - cloud_field_rows.y - 4.0);
    vec3 q = vec3(at.x / cloud_field_span, (row + cloud_field_rows.y) / cloud_field_rows.x, at.y / cloud_field_span);
    float d = textureLod(cg_cloud_field, q, 0.0).r * cloud_field_range - cloud_field_low - map.level * cloud_grow;
    d = (d + abs(up - row)) * min(map.size, 1.0);
    if (map.deck > 0.0) {
        // The sheet between the clouds: uneven above and below in long swells, heaped into round heads on top and
        // sagging a little underneath, thinning away where the sky opens.
        float half_deep = 0.5 * map.tall;
        float gone = (1.0 - map.deck) * 80.0;
        // At its most uneven it is this near; the swells are only read where that could be nearer than the clouds.
        float sheet = abs(z - half_deep) - 43.0 - half_deep * 1.3 + gone;
        if (sheet < d) {
            vec4 n = textureLod(cg_cloud_noise, vec3(at.x / 1024.0, 0.13, at.y / 1024.0), 0.0);
            float swell = n.a - 0.5;
            float heads = (n.g - 0.45) * 44.0 + (n.b - 0.45) * 22.0;
            float over = z - half_deep - 26.0 * swell;
            sheet = abs(over) - half_deep * (1.0 + 0.6 * swell) - heads * (over > 0.0 ? 1.0 : 0.3)
                    * smoothstep(0.0, 12.0, abs(over)) + gone;
            d = min(d, sheet);
        }
    }
    // The flat base: clouds end where the air they rise in is too warm to hold their water as drops, a little higher
    // and lower from spot to spot, so seen from under it has soft lobes instead of being one smooth lid.
    if (14.0 - z > d) {
        float lobes = textureLod(cg_cloud_noise, vec3(at.x / 256.0, 0.57, at.y / 256.0), 0.0).r;
        d = max(d, 14.0 * lobes - z);
    }
    return d;
}

// How thick the cloud is that far inside its surface (0..1).
float cloud_thick(float d) {
    return clamp(-d / cloud_edge, 0.0, 1.0);
}

// The cloud without its small bubbles (0..1): for the far looks towards the light and the shadows on the land.
float cloud_body(vec3 p, float y, CloudMap map) {
    return cloud_thick(cloud_distance(p, y, map));
}

// How far the small bubbles move the surface at a point (blocks; more is further in). blur is how much this sample
// stands for (blocks): bubbles finer than that would only shimmer, so they give way to their average. Round heads
// facing out with folds between (cell noise: 1 in a bubble's heart), about 30 and 15 blocks across, near by 8 and 4
// as well; towards the base they fray instead, the folds turned outwards.
float cloud_worn(vec3 p, float z, float blur, vec2 drift) {
    float show = 1.0 - smoothstep(12.0, 48.0, blur);
    if (show <= 0.0) {
        return 0.0;
    }
    vec3 q = p + vec3(-drift.x, 0.0, -drift.y) + cloud_churn();
    vec4 n = textureLod(cg_cloud_noise, q / 128.0, 0.0);
    float heads = 0.55 - (0.65 * n.g + 0.35 * n.b);
    float upper = smoothstep(4.0, 30.0, z);
    float worn = cloud_bumps * 2.0 * mix(0.25 * (n.a - 0.5), heads, upper);
    float near = 1.0 - smoothstep(3.0, 9.0, blur);
    if (near > 0.0) {
        // Swirled a little by the bigger noise, so the small ones don't sit in rows.
        vec4 f = textureLod(cg_cloud_noise, (q + (n.rgb - 0.5) * 14.0) / 32.0, 0.0);
        worn += cloud_fine * 2.0 * (0.5 - (f.g * 0.6 + f.b * 0.4)) * near * mix(0.4, 1.0, upper);
    }
    return worn * show;
}

// Henyey-Greenstein, 1 for light scattered the same way in every direction.
float cloud_phase(float cos_theta, float g) {
    float g2 = g * g;
    return (1.0 - g2) / pow(max(1.0 + g2 - 2.0 * g * cos_theta, 1e-4), 1.5);
}

// How much of the sun's (or the moon's) light a point in a cloud sends on towards the eye, with tau of cloud between
// the point and the light (about 1 in the open, side on). Light scattered once sees all of that cloud and goes mostly
// on forwards (a strong lobe round the light, a weaker one back the way it came); light scattered again and again
// sees less of the cloud each time and spreads more evenly, so the shaded side keeps some of the sun, as a real
// cloud's does.
float cloud_key(float tau, float cos_theta) {
    float key = 0.0;
    float share = 1.0;
    float depth = 1.0;
    float lobe = 1.0;
    for (int o = 0; o < 4; o++) {
        float phase = mix(cloud_phase(cos_theta, -0.2 * lobe), cloud_phase(cos_theta, 0.65 * lobe), 0.55);
        key += share * exp(-tau * depth) * phase;
        share *= 0.45;
        depth *= 0.38;
        lobe *= 0.5;
    }
    return key * 0.92;
}

// The light of a point in a cloud towards the eye (linear): the sun's as above; the sky's from above where the point
// stands open to it (open 0..1), less in the folds and deep under; and the ground's from below, less the higher over
// the base (z, blocks).
vec3 cloud_shade(float tau, float cos_theta, float open, float z, vec3 sun, vec3 sky_light, vec3 ground_light) {
    vec3 fill = sky_light * mix(0.2, 0.85, open) + ground_light * exp(-max(z, 0.0) * 0.04);
    return sun * cloud_key(tau, cos_theta) + fill;
}

// The sky's light on the clouds (no sun), from above: what lights the surfaces facing up, and through dusk and dawn
// the glow of the low sky in that direction, orange towards the setting sun and pink across from it.
vec3 cloud_sky_light(vec3 dir) {
    vec3 c = g_sky_up.rgb;
    float dusk = twilight();
    if (dusk > 0.0) {
        vec3 low = normalize(normalize(vec3(dir.x, 0.0, dir.z) + vec3(1e-4, 0.0, 0.0)) + vec3(0.0, 0.08, 0.0));
        vec2 flat_sun = normalize(g_sun_dir.xz + vec2(1e-5, 0.0));
        float toward_sun = dot(normalize(low.xz), flat_sun) * 0.5 + 0.5;
        c += sky_look(sky_air_seen(low), low) * dusk * mix(0.5, 1.3, sqr(toward_sun));
    }
    return c;
}

// The light that reaches a cloud's underside from below: the sunlit (or moonlit) ground's, green-brown, and a share
// of the sky's from round the horizon.
vec3 cloud_ground_light(vec3 sky_light) {
    vec3 l = g_cloud_light.w > 0.5 ? g_sun_dir.xyz : g_moon_dir.xyz;
    return g_cloud_light.rgb * max(l.y, 0.0) * vec3(0.05, 0.055, 0.04) + sky_light * 0.15;
}

// The high layer along a look (only up): its light (rgb, premultiplied) and what gets through it (a). Streaks drawn
// out along the wind and curling a little, patchy from day to day; lit by the sun scattered forwards and by the
// sky, thin enough that it never hides the sky behind it. From a point (scene space): the camera, or what water
// mirrors it at.
vec4 cirrus(vec3 dir, vec3 sun_light, vec3 sky_light, vec3 from) {
    if (dir.y < 0.02 || !clouds_here()) {
        return vec4(0.0, 0.0, 0.0, 1.0);
    }
    float height = cloud_layer() + cirrus_above - cameraPosition.y - from.y;
    if (height <= 0.0) {
        return vec4(0.0, 0.0, 0.0, 1.0);
    }
    float t = height / dir.y;
    vec2 drift = cloud_drift() * 2.0; // faster up there (8192 is still a whole number of every repeat below)
    vec2 at = cloud_origin().xz + from.xz + dir.xz * t - drift;
    // Turned about 27 degrees, by whole numbers of every repeat below when a position wraps at 8192.
    vec2 w = vec2(at.x - 0.5 * at.y, 0.5 * at.x + at.y);
    float turn = cloud_weather_turn();
    float patches = textureLod(cg_cloud_noise, vec3(at / 8192.0, 0.55 + turn).xzy, 0.0).a;
    float amount = smoothstep(0.5, 0.8, patches) * CLOUD_AMOUNT * (1.0 - rainStrength);
    // Fading out towards the horizon, where it gets very far away.
    amount *= smoothstep(0.05, 0.3, dir.y);
    if (amount <= 0.001) {
        return vec4(0.0, 0.0, 0.0, 1.0);
    }
    // Bent by the slow noise, so the streaks curl like combed hair instead of running in ruled lines.
    vec2 bend = textureLod(cg_cloud_noise, vec3(w.x / 2048.0, 0.4 + turn, w.y / 2048.0), 0.0).ar - 0.5;
    vec2 v = w + vec2(0.0, 170.0) * bend.x + vec2(0.0, 26.0) * bend.y;
    float streaks = textureLod(cg_cloud_noise, vec3(v.x / 2048.0, 0.21 + turn, v.y / 512.0), 0.0).a;
    float strands = textureLod(cg_cloud_noise, vec3(v.x / 1024.0, 0.83, v.y / 128.0), 0.0).a;
    float threads = textureLod(cg_cloud_noise, vec3(v.x / 512.0, 0.62, v.y / 32.0), 0.0).a;
    float wisp = smoothstep(0.35, 0.9, streaks) * (0.35 + 0.65 * smoothstep(0.25, 0.8, strands * 0.7 + threads * 0.3));
    float alpha = clamp(wisp * 0.4 * amount, 0.0, 0.3);
    if (alpha <= 0.001) {
        return vec4(0.0, 0.0, 0.0, 1.0);
    }
    float cos_theta = dot(dir, g_cloud_light.w > 0.5 ? g_sun_dir.xyz : g_moon_dir.xyz);
    float phase = mix(cloud_phase(cos_theta, 0.6), 1.0, 0.4);
    vec3 light = sun_light * phase * 0.4 + sky_light * 0.8;
    return vec4(light * alpha, 1.0 - alpha);
}

// --- Reading them back -----------------------------------------------------------------------------------------------
#if !defined CLOUDS_NO_READ_BACK

// Each half of the image (half the window each way), and this frame's.
ivec2 cloud_half() {
    return imageSize(cg_cloud_img) / 2;
}

ivec2 cloud_slot(int frame) {
    return ivec2((frame & 1) * cloud_half().x, 0);
}

// The clouds' half-size frame (whole pixels, never past the image's half).
ivec2 cloud_size() {
    return min(ivec2(ceil(render_size() * 0.5)), cloud_half());
}

struct CloudSample {
    vec4 light;  // rgb the clouds' light, a what gets through them
    float front; // where they start along the look, in blocks
    float mid;   // where most of them are
};

// The clouds in front of a render pixel whose surface is `dist` blocks away (cloud_far_sky for the sky): the four
// half-size pixels round it, each counted only where its look went at least that far (so the sky beside a mountain
// doesn't take the mountain's empty look). A look that ended at about this surface (the four render pixels it stood
// for were on it) holds just the cloud in front of it, so it counts as it is; one that went on far past it (the sky
// beside it) counts only for the part of its cloud that starts before the surface, and none of it where its cloud
// starts behind.
CloudSample clouds_at(ivec2 texel, float dist) {
    CloudSample s;
    s.light = vec4(0.0, 0.0, 0.0, 1.0);
    s.front = cloud_far_sky;
    s.mid = cloud_far_sky;
    ivec2 size = cloud_size();
    vec2 q = (vec2(texel) + 0.5) * 0.5 - 0.5;
    ivec2 base = ivec2(floor(q));
    vec2 f = q - vec2(base);
    ivec2 slot = cloud_slot(frameCounter);
    ivec2 below = ivec2(0, cloud_half().y);
    vec4 light = vec4(0.0);
    vec2 dists = vec2(0.0);
    float total = 0.0;
    bool sky = dist >= cloud_far_sky;
    for (int i = 0; i < 4; i++) {
        ivec2 o = ivec2(i & 1, i >> 1);
        ivec2 at = clamp(base + o, ivec2(0), size - 1);
        vec4 d = imageLoad(cg_cloud_img, slot + below + at);
        float w = (o.x == 1 ? f.x : 1.0 - f.x) * (o.y == 1 ? f.y : 1.0 - f.y) + 1e-4;
        w *= d.b >= dist * 0.9 ? 1.0 : 1e-4;
        float in_front = sky || d.b <= dist * 1.1 ? 1.0 : smoothstep(d.r, d.r + 16.0, dist);
        light += mix(vec4(0.0, 0.0, 0.0, 1.0), imageLoad(cg_cloud_img, slot + at), in_front) * w;
        dists += d.rg * w;
        total += w;
    }
    s.light = light / total;
    dists /= total;
    if (dists.x < dist) {
        s.front = dists.x;
        s.mid = dists.y;
    }
    return s;
}

#endif // CLOUDS_NO_READ_BACK

#endif
