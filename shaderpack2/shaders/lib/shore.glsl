// The shore: how far each spot on the water, and on the land beside it, is from where the two meet, and how far from
// where water falls in. program/shore.csh works it out from the block copy, a cell for each column of blocks in the 128 x
// 128 round the camera, a sixteenth of them a frame; here is how it is read, and what the shore looks like with it:
// - foam in lines that come in slowly, a few blocks apart, and thin out; and a thin sheet that runs up to the land,
//   stops and draws back (shore_foam);
// - the wet line it leaves on the sand and the stone (shore_wet, for program/deferred_light.fsh);
// - the white water round the foot of a fall, and the rings that run out from it (fall_foam).
// Everything here hangs on the place and the clock, so it holds still under a moving camera.

#if !defined LIB_SHORE
#define LIB_SHORE

#include "/lib/settings.glsl"
#include "/lib/common.glsl"
#include "/lib/frame.glsl"
#include "/lib/view.glsl"
#include "/lib/data.glsl"
#include "/lib/wind.glsl"

const uint data_shore_base = 3682u * 4096u;
const int shore_cells = 128;      // columns each way (they wrap round the world, like the block copy's)
const float shore_reach = 5.0;    // how far out a shore is felt (blocks)
const float shore_fade_from = 40.0; // blocks from the camera: past this it fades, gone at the window's edge
const float shore_fade_to = 58.0;

// A cell's word: bits 0..8 the block its water surface is in (Y + 64; 511 none near), 9 whether the column is water there,
// 10..17 how far it is to the shore (from 0 at -6 blocks on land to 255 at 6 blocks out on the water), 18..23 how far
// to a fall (tenths of a block; 63 none near), 24..31 which of the world's columns that share the cell it is.
const uint shore_none = 511u;

uint shore_word_index(ivec2 column) {
    ivec2 c = column & (shore_cells - 1);
    return data_shore_base + uint(c.y * shore_cells + c.x);
}

uint shore_tag(ivec2 column) {
    ivec2 t = (column >> 7) & 15;
    return uint(t.x | (t.y << 4));
}

struct Shore {
    float dist;  // blocks from the shore: over 0 on the water, under 0 on the land, 0 where they meet
    float fall;  // blocks to the nearest falling water (6 and more: none)
    float level; // the world Y of the water's block
    float share; // how much of it to draw (0 far off, or with no shore near)
};

// The shore round a point: world_xz its place as whole blocks and the rest, level the block the water's surface is in
// there (Y; -1000: whichever is nearest).
Shore shore_at(ivec2 block, vec2 within, int level, float distance_away) {
    Shore s;
    s.dist = 6.0;
    s.fall = 6.3;
    s.level = -1000.0;
    s.share = 1.0 - smoothstep(shore_fade_from, shore_fade_to, distance_away);
    if (s.share <= 0.0) {
        return s;
    }
    // The four cells whose middles are round the point, blended; one that knows nothing of this water counts as open.
    vec2 p = within - 0.5;
    ivec2 base = block + ivec2(floor(p));
    vec2 f = fract(p);
    vec2 sum = vec2(0.0);
    for (int i = 0; i < 4; i++) {
        ivec2 o = ivec2(i & 1, i >> 1);
        uint w = data_load(shore_word_index(base + o));
        int y = int(w & 511u);
        vec2 v = vec2(6.0, 6.3);
        if (y != 511 && (w >> 24u) == shore_tag(base + o)) {
            if (level == -1000) {
                level = y - 64;
            }
            if (y - 64 == level) {
                v = vec2(float((w >> 10u) & 255u) / 255.0 * 12.0 - 6.0, float((w >> 18u) & 63u) * 0.1);
            }
        }
        sum += v * ((o.x == 1 ? f.x : 1.0 - f.x) * (o.y == 1 ? f.y : 1.0 - f.y));
    }
    s.dist = sum.x;
    s.fall = sum.y;
    s.level = float(level);
    return s;
}

// The waves that come in. Every six seconds one reaches the land, a little sooner here and later there along the shore,
// so it runs in as tongues and never as one front: a line of foam that comes in at a slow walk and thins out behind,
// then, where it arrives, a thin sheet that runs up quickly and draws back slowly.
const float lap_seconds = 6.0;   // (3600 is a whole number of these: the clock can start again unseen)
const float lap_length = 2.6;    // blocks between one line and the next
const float lap_run = 0.55;      // how far up the land the sheet runs (blocks)

// When the waves arrive at a place (in waves). local: the point within 1024 blocks.
float lap_time(vec2 local) {
    vec4 wide = textureLod(cg_cloud_noise, vec3(local.x * 22.0 / 1024.0, 0.13, local.y * 22.0 / 1024.0), 0.0);
    return frameTimeCounter / lap_seconds + 2.2 * wide.r + 0.8 * wide.g;
}

// How far up it the sheet is (0 drawn back .. 1 as far as it goes).
float lap_up(float time) {
    float t = fract(time);
    return smoothstep(0.0, 0.28, t) * (1.0 - smoothstep(0.28, 0.95, t));
}

// How much of the water is foam from the shore's waves (0..1). s: shore_at; still: how sheltered the water is (0 the
// open sea .. 1 a pond, which only has a faint edge).
float shore_foam(vec2 local, Shore s, float still) {
    if (s.share <= 0.0 || s.dist > 5.4) {
        return 0.0;
    }
    float time = lap_time(local);
    float d = max(s.dist, 0.0);
    // The lines on their way in: a sharp front towards the land, thinning out behind it; stronger the nearer.
    float phase = time + d / lap_length;
    float behind = fract(phase);
    float line = smoothstep(0.0, 0.05, behind) * 1.35 * exp(-behind * 4.5);
    float along = textureLod(cg_cloud_noise, vec3(local.x * 61.0 / 1024.0, 0.37 * fract(floor(phase) * 0.618), local.y * 61.0 / 1024.0), 0.0).a;
    line *= smoothstep(4.8, 1.0, d) * smoothstep(0.22, 0.5, along);
    // The edge itself, white while the sheet is on its way up and thin as it draws back.
    float up = lap_up(time);
    float edge = smoothstep(0.22 + 0.6 * up, 0.0, d) * (0.6 + 0.5 * up);
    return min(max(line * (1.0 - 0.5 * still), edge * (1.0 - 0.4 * still)), 1.0) * s.share;
}

// The white water at the foot of a fall: churned right under it, thinner in rings that run out from it.
float fall_foam(vec2 local, Shore s) {
    if (s.share <= 0.0 || s.fall > 5.5) {
        return 0.0;
    }
    float d = s.fall;
    float churn = textureLod(cg_cloud_noise, vec3(local.x * 97.0 / 1024.0, frameTimeCounter * 60.0 / 3600.0, local.y * 97.0 / 1024.0), 0.0).a;
    float pool = smoothstep(1.9 + 1.2 * churn, 0.3, d);
    float ring = 0.5 + 0.5 * cos(TAU * (d / 1.1 - frameTimeCounter * 0.8 + 0.8 * churn));
    return max(pool, 0.45 * ring * ring * smoothstep(5.0, 1.5, d)) * s.share;
}

// The wet line: the land beside the water is dark and shiny as high as the last waves reached, with the sheet's own
// foam where its edge is now. For the lit land, before its light: position scene space, face its own face.
void shore_wet(vec3 scene_pos, vec3 face, inout vec3 albedo, inout float smoothness) {
    float away = length(scene_pos);
    if (away > shore_fade_to || face.y < -0.5) {
        return;
    }
    vec3 p = scene_pos + cameraPositionFract - face * 0.02;
    ivec3 cell = ivec3(floor(p));
    ivec2 column = cameraPositionInt.xz + cell.xz;
    uint w = data_load(shore_word_index(column));
    int y = int(w & 511u) - 64;
    float over = float(cameraPositionInt.y) + p.y + face.y * 0.02 - (float(y) + 8.0 / 9.0); // blocks over the water
    if ((w & 511u) == shore_none || (w >> 24u) != shore_tag(column) || over < -0.05 || over > 1.2) {
        return;
    }
    Shore s = shore_at(column, p.xz - vec2(cell.xz), y, away);
    float d = max(-s.dist, 0.0);
    vec2 local = vec2(cameraPositionInt.xz & 1023) + cameraPositionFract.xz + scene_pos.xz;
    float time = lap_time(local);
    float up = lap_up(time);
    // Up a wall it climbs a little; on ground no higher than the water it runs in.
    float climb = d + max(over - 0.15, 0.0) * 2.2;
    float ragged = 0.12 * textureLod(cg_cloud_noise, vec3(local.x * 171.0 / 1024.0, 0.71, local.y * 171.0 / 1024.0), 0.0).a;
    float wet = smoothstep(lap_run + 0.25, lap_run - 0.1, climb + ragged) * s.share;
    float sheet = lap_run * up - climb - ragged; // over 0 where the sheet covers it
    albedo *= mix(vec3(1.0), vec3(0.52, 0.55, 0.6), wet);
    smoothness = max(smoothness, wet * mix(0.55, 0.85, smoothstep(0.0, 0.1, sheet)));
    float rim = smoothstep(-0.015, 0.02, sheet) * smoothstep(0.2, 0.03, sheet) * up;
    albedo = mix(albedo, vec3(0.85, 0.9, 0.92), 0.8 * rim * s.share);
}

#endif
