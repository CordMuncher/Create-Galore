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
#include "/lib/movers.glsl"

const uint data_shore_base = 3682u * 4096u;
const int shore_cells = 128;      // columns each way (they wrap round the world, like the block copy's)
const float shore_reach = 5.0;    // how far out a shore is felt (blocks)
const float shore_fade_from = 40.0; // blocks from the camera: past this it fades, gone at the window's edge
const float shore_fade_to = 58.0;

// A cell's word: bits 0..8 the block its water surface is in (Y + 64; 511 none near), 9 whether the column is water there,
// 10..16 how far it is to the shore (from 0 at -6 blocks on land to 127 at 6 blocks out on the water), 17..20 how far
// to a fall (0.42 blocks a step; 15 none near), 21..23 how much room the swell has to build there (0 .. 7), 24..25 how
// open the water is (0 a ditch .. 3 a lake or the sea), 26..27 how much land there is to it (0 a post .. 3 a beach),
// 28..31 which of the world's columns that share the cell it is.
const uint shore_none = 511u;

uint shore_pack(int level, bool water, float dist, float fall, float room, float open, float land) {
    return uint(clamp(level + 64, 0, 510)) | (water ? 512u : 0u)
            | (uint(clamp((dist + 6.0) / 12.0, 0.0, 1.0) * 127.0 + 0.5) << 10u)
            | (uint(clamp(fall / 6.3, 0.0, 1.0) * 15.0 + 0.5) << 17u)
            | (uint(clamp(room, 0.0, 1.0) * 7.0 + 0.5) << 21u)
            | (uint(clamp(open, 0.0, 1.0) * 3.0 + 0.5) << 24u)
            | (uint(clamp(land, 0.0, 1.0) * 3.0 + 0.5) << 26u);
}

uint shore_word_index(ivec2 column) {
    ivec2 c = column & (shore_cells - 1);
    return data_shore_base + uint(c.y * shore_cells + c.x);
}

uint shore_tag(ivec2 column) {
    ivec2 t = (column >> 7) & 3;
    return uint(t.x | (t.y << 2));
}

struct Shore {
    float dist;  // blocks from the shore: over 0 on the water, under 0 on the land, 0 where they meet
    float fall;  // blocks to the nearest falling water (6 and more: none)
    float share; // how much of it to draw (0 far off)
    float room;  // how much room the swell has to build (0..1): open water up-wind
    float open;  // how open the water is (0 a ditch, a well, a farm's channel .. 1 a lake, a wide river, the sea)
    float land;  // how much of a shore it is (0 a post or a lone rock .. 1 a beach, a bank)
};

// The shore round a point: block and within its place as whole blocks and the rest, level the block the water's surface
// is in there (Y). on_land: the point is on the land, not on the water.
Shore shore_at(ivec2 block, vec2 within, int level, float distance_away, bool on_land) {
    Shore s;
    s.share = 1.0 - smoothstep(shore_fade_from, shore_fade_to, distance_away);
    // Past the map every water is the open sea (over its last blocks, so nothing starts on a line).
    float known = 1.0 - smoothstep(shore_fade_to - 8.0, shore_fade_to + 4.0, distance_away);
    if (known <= 0.0) {
        s.dist = 6.0;
        s.fall = 6.3;
        s.room = 1.0;
        s.open = 1.0;
        s.land = 0.0;
        return s;
    }
    // The four cells whose middles are round the point, blended; one that knows nothing of this water (past the map, too
    // far from it, or with other water on it) counts as the open sea seen from the water, and as dry land seen from the
    // land: taken for sea there too, it drew a second shore a few blocks inland, and one round every puddle and stream
    // that ran over the ground near a lake.
    vec2 p = within - 0.5;
    ivec2 base = block + ivec2(floor(p));
    vec2 f = fract(p);
    // (All four are read before any is used: the card fetches them together.)
    uvec4 w = uvec4(data_load(shore_word_index(base)), data_load(shore_word_index(base + ivec2(1, 0))),
                    data_load(shore_word_index(base + ivec2(0, 1))), data_load(shore_word_index(base + ivec2(1, 1))));
    uvec4 tag = uvec4(shore_tag(base), shore_tag(base + ivec2(1, 0)), shore_tag(base + ivec2(0, 1)),
                      shore_tag(base + ivec2(1, 1)));
    vec4 share = vec4((1.0 - f.x) * (1.0 - f.y), f.x * (1.0 - f.y), (1.0 - f.x) * f.y, f.x * f.y);
    vec4 known_here = share * vec4(equal(w & 511u, uvec4(level + 64))) * vec4(equal(w >> 28u, tag));
    float sea = 1.0 - dot(known_here, vec4(1.0));
    float dist = (on_land ? -6.0 : 6.0) * sea + dot(known_here, vec4((w >> 10u) & 127u)) / 127.0 * 12.0 - 6.0 * (1.0 - sea);
    float fall = 6.3 * sea + dot(known_here, vec4((w >> 17u) & 15u)) * 0.42;
    vec3 more = vec3(sea + dot(known_here, vec4((w >> 21u) & 7u)) / 7.0, dot(known_here, vec4((w >> 24u) & 3u)) / 3.0,
                     dot(known_here, vec4((w >> 26u) & 3u)) / 3.0);
    s.dist = dist;
    s.fall = fall;
    s.room = mix(1.0, more.x, known);
    // Waves need room: they come in only where the water is some four or five blocks wide.
    s.open = smoothstep(0.25, 0.75, more.y);
    s.land = smoothstep(0.2, 0.8, more.z);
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
    if (s.share * s.open <= 0.0 || s.dist > 5.4) {
        return 0.0;
    }
    float time = lap_time(local);
    float d = max(s.dist, 0.0);
    // The lines on their way in: a sharp front towards the land, thinning out behind it; stronger the nearer.
    float phase = time + d / lap_length;
    float behind = fract(phase);
    float line = smoothstep(0.0, 0.05, behind) * 0.8 * exp(-behind * 4.5);
    float along = textureLod(cg_cloud_noise, vec3(local.x * 61.0 / 1024.0, 0.37 * fract(floor(phase) * 0.618), local.y * 61.0 / 1024.0), 0.0).a;
    line *= (1.0 - smoothstep(1.0, 4.8, d)) * smoothstep(0.22, 0.5, along);
    // The edge itself, white while the sheet is on its way up and thin as it draws back.
    float up = lap_up(time);
    float edge = (1.0 - smoothstep(0.0, 0.15 + 0.4 * up, d)) * (0.4 + 0.4 * up);
    // (Round a post or a lone rock there is only a soft edge.)
    return min(max(line * (1.0 - 0.5 * still) * s.land, edge * (1.0 - 0.4 * still) * mix(0.5, 1.0, s.land)), 1.0) * s.share * s.open;
}

// The white water at the foot of a fall: churned right under it, thinner in rings that run out from it.
float fall_foam(vec2 local, Shore s) {
    if (s.share <= 0.0 || s.fall > 5.5) {
        return 0.0;
    }
    float d = s.fall;
    float churn = textureLod(cg_cloud_noise, vec3(local.x * 97.0 / 1024.0, frameTimeCounter * 60.0 / 3600.0, local.y * 97.0 / 1024.0), 0.0).a;
    float pool = 1.0 - smoothstep(0.3, 1.9 + 1.2 * churn, d);
    float ring = 0.5 + 0.5 * cos(TAU * (d / 1.1 - frameTimeCounter * 0.8 + 0.8 * churn));
    return max(pool, 0.45 * ring * ring * (1.0 - smoothstep(1.5, 5.0, d))) * s.share;
}

// Falling water, for the upright faces of water (falls, the steps of a stream): how much of it is white (x) and how full
// of air it is (y), as lib/foam.glsl's foam_cover gives it for a level one, and how thick the strand there is (z, about
// 1: for its light). It leaves the edge above as clear glass, tears into strands as it speeds up, each drawn out longer
// the faster it falls, and is white where it lands. face: the water's face; footprint: how wide a pixel is there.
vec3 fall_cover(vec3 scene_pos, vec3 face, float footprint) {
    vec3 p = scene_pos + cameraPositionFract - face * 0.05;
    ivec3 cell = ivec3(floor(p));
    float y = float(cameraPositionInt.y) + p.y;
    // Where it starts and where it lands, from the shore map's columns behind and before the face; without them, as if
    // it had come down some way.
    float drop = 3.0;
    float foot = 6.0;
    if (length(scene_pos) < shore_fade_to) {
        ivec2 column = cameraPositionInt.xz + cell.xz;
        uint own = data_load(shore_word_index(column));
        if ((own & 511u) != shore_none && (own & 512u) != 0u && (own >> 28u) == shore_tag(column)) {
            drop = max(float(int(own & 511u) - 64) + 0.9 - y, 0.0);
        }
        column += ivec2(round(face.xz * 0.9));
        uint next = data_load(shore_word_index(column));
        if ((next & 511u) != shore_none && (next >> 28u) == shore_tag(column)) {
            float over = y - (float(int(next & 511u) - 64) + 0.9);
            foot = over > -0.5 ? over : foot;
        }
    }
    // Water that left the edge t seconds ago is this far down: so the pattern is laid out over the time it has been
    // falling, not over the height, and stretches by itself.
    float falling = frameTimeCounter - sqrt((drop + 0.12) / 5.0);
    float across = dot(p.xz + vec2(cameraPositionInt.xz & 1023), vec2(abs(face.z), abs(face.x))) + 0.37 * (face.x + 2.0 * face.z);
    vec4 wide = textureLod(cg_cloud_noise, vec3(across * 287.0 / 1024.0, 0.17, falling * 0.35), 0.0);
    float strand = wide.a;
    float fine = 1.0 - smoothstep(0.08, 0.3, footprint);
    if (fine > 0.0) {
        strand = mix(strand, 0.45 * strand + 0.55 * textureLod(cg_cloud_noise, vec3(across * 922.0 / 1024.0 + 0.3 * wide.r, 0.63, falling * 0.65), 0.0).g, fine);
    }
    float hole = clamp((strand - 0.5) * 2.4 + 0.5, 0.0, 1.0);
    float amount = mix(0.12, 0.72, smoothstep(0.1, 5.0, drop));
    amount = max(amount, 0.95 * (1.0 - smoothstep(0.0, 1.6, foot)) * smoothstep(0.3, 1.5, drop));
    float white = smoothstep(hole * 0.75, hole * 0.75 + 0.5, amount);
    return vec3(white * mix(0.75, 0.95, amount), smoothstep(0.0, 0.6, amount), 1.25 - 0.5 * hole);
}

// Water that runs downhill (a stream's tilted surface): its ripples are drawn out along the way it runs and run with it.
// Returns the slope they add; foam: how much of it is white. downhill: the surface's own tilt (its normal's x and z).
vec2 stream_ripples(vec2 local, vec2 downhill, float footprint, out float foam) {
    float steep = length(downhill);
    foam = 0.0;
    if (steep < 0.03) {
        return vec2(0.0);
    }
    vec2 way = downhill / steep;
    vec2 side = vec2(-way.y, way.x);
    vec2 q = vec2(dot(local, way), dot(local, side));
    float fine = 1.0 - smoothstep(0.1, 0.4, footprint);
    vec4 a = textureLod(cg_cloud_noise, vec3(q.x * 0.22 - frameTimeCounter * 0.4, 0.41, q.y * 0.7), 0.0);
    vec4 b = textureLod(cg_cloud_noise, vec3(q.x * 0.5 - frameTimeCounter * 0.65, 0.87, q.y * 1.3 + 0.2 * a.r), 0.0);
    float fast = smoothstep(0.03, 0.5, steep);
    foam = mix(0.1, 0.75, fast) * smoothstep(0.5, 0.75, 0.5 * a.a + 0.5 * b.a + 0.1 * fast);
    vec2 n = 0.6 * (a.rg - 0.5) + 0.6 * (b.rg - 0.5);
    return (way * n.x + side * n.y * 1.6) * 0.5 * fine;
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
    if ((w & 511u) == shore_none || (w >> 28u) != shore_tag(column) || over < -0.05
            || over > 0.4) {
        return;
    }
    Shore s = shore_at(column, p.xz - vec2(cell.xz), y, away, true);
    s.share *= s.open * s.land;
    if (s.share > 0.0) {
        float sea;
        s.share *= 1.0 - in_hull(scene_pos + face * 0.3, sea); // no wave gets into a ship's cabin
    }
    if (s.share <= 0.0) {
        return;
    }
    float d = max(-s.dist, 0.0);
    vec2 local = vec2(cameraPositionInt.xz & 1023) + cameraPositionFract.xz + scene_pos.xz;
    float time = lap_time(local);
    float up = lap_up(time);
    // Up a wall it climbs a little; on ground no higher than the water it runs in.
    float climb = d + max(over - 0.15, 0.0) * 2.2;
    float ragged = 0.12 * textureLod(cg_cloud_noise, vec3(local.x * 171.0 / 1024.0, 0.71, local.y * 171.0 / 1024.0), 0.0).a;
    float wet = (1.0 - smoothstep(lap_run - 0.1, lap_run + 0.25, climb + ragged)) * s.share;
    float sheet = lap_run * up - climb - ragged; // over 0 where the sheet covers it
    albedo *= mix(vec3(1.0), vec3(0.6, 0.63, 0.68), wet);
    smoothness = max(smoothness, wet * mix(0.55, 0.85, smoothstep(0.0, 0.1, sheet)));
    float rim = smoothstep(-0.015, 0.02, sheet) * (1.0 - smoothstep(0.03, 0.2, sheet)) * up;
    albedo = mix(albedo, vec3(0.85, 0.9, 0.92), 0.5 * rim * s.share);
}

#endif
