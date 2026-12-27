// Wakes (lib/wakes.glsl): one step a frame of the near field's ripples, and of the wide field's waves and foam (each
// invocation works out one cell of each). Each cell's height is pulled towards its neighbours' (the wave equation: the
// near field's ripples run out at 0.8 and 2.2 blocks a second, the wide one's waves at 3, so whatever moves faster
// trails a V of them, narrower the faster it goes, and something slower sends rings ahead of itself), the finest
// ripples smooth out in a while (as water's own stickiness takes them), and all of it dies away over some ten seconds,
// faster near the field's edge so nothing bounces back from it.
//
// What moves through the surface comes from the Create Galore Bridge (1.175.0 and later; an older one gives none):
// cg_wake_count of them in cg_wake0 to cg_wake7, nearest first, each
// - [0]: where (scene space; y the water's surface under it) and how much of it cuts the surface (0..1),
// - [1]: xyz how fast it goes (blocks a second); w a ship's draft (blocks under the surface; 0 for anything else, and
//   from a Bridge before 1.176.0),
// - [2]: its outline at the surface: half its length along its heading, half its width, its heading (x, z),
// - [3]: x how round its ends are (1 a mob or a boat, less a ship's hull); for a ship (Bridge 1.176.0 and later), y
//   and z how far its sides close in towards a pointed end at the front and back of its heading (0 a square end), w
//   how much water its hull pushes aside (blocks).
// The water it pushes aside rises in a band just outside its outline where it arrives and sinks where it leaves (the
// difference between where it is now and a frame ago), so a thing that stays still leaves the water flat, and the
// fields hold still inside its outline (the hull keeps the water out). A floating ship pushes aside exactly its own
// weight in water, so the water its hull pushes aside IS how heavy it is: a ship's waves grow with it, and their width
// with its draft. A skiff draws a thin V, a laden freighter sends rollers out to both sides.
// Foam (the wide field): water breaks white where the bow drives into it and along the sides, and churns behind the
// stern in a track as wide as the hull; more the faster and the heavier the ship. It also comes where the waves
// themselves are too steep to hold, and where something drops into the water. It thins out over about twenty seconds,
// so a ship under way trails a white road over a hundred blocks long at full speed.

#include "/lib/settings.glsl"
#include "/lib/common.glsl"
#include "/lib/view.glsl"
#include "/lib/wakes.glsl"

layout(local_size_x = 8, local_size_y = 8) in;
const ivec3 workGroups = ivec3(64, 64, 1);

uniform float frameTime;
uniform int frameCounter;
uniform float frameTimeCounter;
uniform int cg_wake_count;
uniform mat4 cg_wake0;
uniform mat4 cg_wake1;
uniform mat4 cg_wake2;
uniform mat4 cg_wake3;
uniform mat4 cg_wake4;
uniform mat4 cg_wake5;
uniform mat4 cg_wake6;
uniform mat4 cg_wake7;

const vec2 wake_speeds = vec2(0.8, 2.2); // blocks a second, each of the near field's two
const float cell = 1.0 / float(wake_per_block);
const float wake_damping = 0.25;         // how fast the ripples die away (a second)
const float wake_smoothing = 0.006;      // how fast the finest ones smooth out (blocks squared a second)
const float wide_speed = 3.0;            // blocks a second, the wide field's waves
const float wide_cell = 1.0 / float(wide_per_block);
const float wide_damping = 0.12;
const float wide_smoothing = 0.06;

mat4 mover(int i) {
    return i == 0 ? cg_wake0 : i == 1 ? cg_wake1 : i == 2 ? cg_wake2 : i == 3 ? cg_wake3 :
           i == 4 ? cg_wake4 : i == 5 ? cg_wake5 : i == 6 ? cg_wake6 : cg_wake7;
}

// How far a point (blocks, beside the outline's middle) lies outside a mover's outline (less than 0 inside): a
// rectangle with rounded ends, its sides closing in towards a tip a block across over a ship's pointed end.
float outline_distance(vec2 q, mat4 m) {
    vec2 way = m[2].zw;
    vec2 local = vec2(dot(q, way), dot(q, vec2(-way.y, way.x)));
    vec2 half_size = m[2].xy;
    float taper = local.x > 0.0 ? m[3].y : m[3].z;
    float r = min(half_size.x, half_size.y) * (taper > 0.5 ? 0.1 : m[3].x);
    vec2 d = abs(local) - (half_size - r);
    float dist = length(max(d, 0.0)) + min(max(d.x, d.y), 0.0) - r;
    if (taper > 0.5 && half_size.y > 0.5) {
        float slope = (half_size.y - 0.5) / taper; // half the width lost per block towards the end
        float from_end = max(half_size.x - abs(local.x), 0.0);
        float side = (abs(local.y) - min(half_size.y, 0.5 + slope * from_end)) * inversesqrt(1.0 + slope * slope);
        dist = max(dist, side);
    }
    return dist;
}

// The water a mover pushes aside: all of it inside the outline, fading out over a band outside it.
float pushed(float outside, float band) {
    return 1.0 - smoothstep(0.0, band, outside);
}

// Whether the fields held a cell last frame as well (a cell they only now reach starts flat).
bool reached(ivec2 c, ivec2 lo, ivec2 last_lo) {
    return wake_in_window(c, lo) && wake_in_window(c, last_lo);
}

// A cell's heights in the two fields, last frame's.
vec2 last_heights(ivec2 c, ivec2 lo, ivec2 last_lo, uint from) {
    return reached(c, lo, last_lo) ? wake_sane(unpackHalf2x16(data_load(wake_word(from, c)))) : vec2(0.0);
}

// How fast it moves through the water, across.
float mover_speed(mat4 m) {
    return length(m[1].xz);
}

// How big a wave a ship throws for its weight (the blocks of water its hull pushes aside): 1 for 8 blocks (a skiff), 2
// for 64, 4 for 512, 6 for 1700 and over; a boat's 0.7.
float ship_weight(mat4 m) {
    return m[3].w > 0.0 ? clamp(pow(m[3].w / 8.0, 1.0 / 3.0), 0.6, 6.0) : 0.7;
}

vec2 last_wide(ivec2 c, ivec2 lo, ivec2 last_lo, uint from) {
    return wide_in_window(c, lo) && wide_in_window(c, last_lo)
            ? wake_sane(unpackHalf2x16(data_load(wake_word(from, c)))) : vec2(0.0);
}

// One cell of the wide field. still: everything to be laid flat (nothing has moved for a while).
void wide_step(ivec2 slot, bool still) {
    ivec2 lo = wide_window_lo(cameraPositionInt);
    ivec2 last_lo = wide_window_lo(previousCameraPositionInt);
    ivec2 c = lo + ((slot - lo) & (wide_side - 1));
    uint from = wide_state_base(frameCounter);
    uint to = wide_state_base(frameCounter + 1);
    if (still) {
        data_store(wake_word(to, c), 0u);
        data_store(wake_word(data_wide_foam, c), 0u);
        data_store(wake_word(data_wide_seen, c), wide_pack(vec2(0.0), 0.0));
        return;
    }
    vec2 hv = last_wide(c, lo, last_lo, from);
    float h = hv.x;
    float v = hv.y;
    float xm = wide_in_window(c - ivec2(1, 0), lo) ? last_wide(c - ivec2(1, 0), lo, last_lo, from).x : h;
    float xp = wide_in_window(c + ivec2(1, 0), lo) ? last_wide(c + ivec2(1, 0), lo, last_lo, from).x : h;
    float zm = wide_in_window(c - ivec2(0, 1), lo) ? last_wide(c - ivec2(0, 1), lo, last_lo, from).x : h;
    float zp = wide_in_window(c + ivec2(0, 1), lo) ? last_wide(c + ivec2(0, 1), lo, last_lo, from).x : h;
    vec2 slope = vec2(xp - xm, zp - zm) * (0.5 / wide_cell);
    float foam = wide_in_window(c, last_lo) ? uintBitsToFloat(data_load(wake_word(data_wide_foam, c))) : 0.0;
    foam = foam >= 0.0 && foam <= 1.0 ? foam : 0.0;

    float dt = clamp(frameTime, 0.0, 1.0 / 30.0);
    float lap = (xm + xp + zm + zp - 4.0 * h) / (wide_cell * wide_cell);
    v += wide_speed * wide_speed * lap * dt;
    ivec2 from_lo = c - lo;
    float edge = float(min(min(from_lo.x, from_lo.y), min(wide_side - 1 - from_lo.x, wide_side - 1 - from_lo.y)))
            * wide_cell;
    v *= exp(-(wide_damping + 4.0 * (1.0 - smoothstep(0.0, 12.0, edge))) * dt);
    h = (h + (v + wide_smoothing * lap) * dt) * exp(-0.08 * dt);
    // Thick foam lasts, thin foam is soon gone.
    foam = max(foam * exp(-0.1 * dt) - 0.012 * dt, 0.0);
    // A wave too steep to hold breaks.
    foam = max(foam, 0.75 * smoothstep(0.35, 0.8, length(slope)));

    vec2 here = vec2(c - cameraPositionInt.xz * wide_per_block) * wide_cell + 0.5 * wide_cell - cameraPositionFract.xz;
    float held = 0.0;
    for (int i = 0; i < min(cg_wake_count, 8); i++) {
        mat4 m = mover(i);
        float strength = m[0].w;
        vec2 q = here - m[0].xz;
        float size = min(m[2].x, m[2].y);
        bool vessel = m[3].w > 0.0 || size > 0.65; // a ship or a boat
        float draft = min(m[1].w, 6.0);
        float weight = ship_weight(m);
        float band = vessel ? 1.0 + 0.3 * size + 0.35 * draft : 0.6;
        if (strength <= 0.0 || dot(q, q) > sqr(length(m[2].xy) + band + 2.0 + min(length(m[1].xz) * frameTime, 64.0))) {
            continue;
        }
        float speed = mover_speed(m);
        float now = outline_distance(q, m);
        if (vessel) {
            float before = outline_distance(q + m[1].xz * dt, m);
            // It surges as it goes, so its wake is rows of crests one behind another inside the V, not a single front.
            float surge = 1.0 + 0.9 * sin(TAU * frameTimeCounter * clamp(4.0 / (3.0 + 0.5 * size), 0.5, 1.1));
            float rise = 0.2 * strength * weight * clamp(speed / 5.0, 0.2, 1.6) * surge;
            h += rise * (pushed(now, band) - pushed(before, band)) - m[1].y * dt * 0.4 * strength * pushed(now, band);
            held = max(held, strength * clamp(0.5 - now / wide_cell, 0.0, 1.0));
            // White water: all along the hull, thicker and wider at the bow, and under it, so it lies in the track
            // the hull leaves behind.
            float under_way = smoothstep(0.8, 4.5, speed) * strength;
            float heavy = clamp(0.45 + 0.2 * weight, 0.5, 1.0);
            vec2 way = m[1].xz / max(speed, 1e-3);
            float bow = smoothstep(0.3, 1.0, dot(q, way) / max(m[2].x, 0.5));
            float reach = mix(0.5, 0.8 + 0.4 * weight, bow) * mix(0.6, 1.0, under_way);
            float churn = now < -0.75 ? 0.75 : 1.0; // under the hull a little less than at its sides
            foam = max(foam, under_way * heavy * churn * (1.0 - smoothstep(0.0, reach, now)));
            // After a frame that took long the ship is a good way on: the stretch it went meanwhile gets its foam too,
            // or its track would have a gap there. (At a steady frame rate it goes less than this and it costs nothing.)
            float gone = min(speed * frameTime, 64.0);
            if (gone > 1.5) {
                float past = outline_distance(q + way * clamp(-dot(q, way), 0.0, gone), m);
                foam = max(foam, under_way * heavy * 0.75 * (1.0 - smoothstep(0.0, reach, past)));
            }
        } else {
            // Swimmers and mobs: a little white water at speed.
            foam = max(foam, 0.5 * strength * smoothstep(3.0, 7.0, speed) * (1.0 - smoothstep(0.0, 0.5, now)));
        }
        // Dropping into the water throws up white water around it.
        foam = max(foam, 0.8 * strength * smoothstep(3.0, 9.0, -m[1].y) * (1.0 - smoothstep(0.2, 0.8 + size, now)));
    }
    h *= 1.0 - held;
    v *= 1.0 - held;
    data_store(wake_word(to, c), packHalf2x16(vec2(h, v)));
    data_store(wake_word(data_wide_foam, c), floatBitsToUint(foam));
    data_store(wake_word(data_wide_seen, c), wide_pack(slope, foam));
}

void main() {
    ivec2 slot = ivec2(gl_GlobalInvocationID.xy);
    ivec2 lo = wake_window_lo(cameraPositionInt);
    ivec2 last_lo = wake_window_lo(previousCameraPositionInt);
    ivec2 c = lo + ((slot - lo) & (wake_side - 1)); // the world cell this slot holds this frame
    uint from = wake_state_base(frameCounter, false);
    uint from_rates = wake_state_base(frameCounter, true);
    uint to = wake_state_base(frameCounter + 1, false);
    uint to_rates = wake_state_base(frameCounter + 1, true);

    // At rest: once nothing has moved through the water for long enough for the last of it to die away, both fields
    // are laid flat, and from then on there is nothing to do.
    float idle = wake_idle();
    if (slot == ivec2(0)) {
        data_store(data_wake_idle, floatBitsToUint(cg_wake_count > 0 ? 0.0 : min(idle + frameTime, 1e4)));
    }
    if (idle > wake_rest && cg_wake_count == 0) {
        return;
    }
    bool still = idle > wake_rest - 1.0;
    wide_step(slot, still);
    if (still) {
        data_store(wake_word(to, c), 0u);
        data_store(wake_word(to_rates, c), 0u);
        data_store(wake_word(data_wake_slope, c), 0u);
        return;
    }

    vec2 h = last_heights(c, lo, last_lo, from);
    vec2 v = reached(c, lo, last_lo) ? wake_sane(unpackHalf2x16(data_load(wake_word(from_rates, c)))) : vec2(0.0);
    // At the fields' edge a missing neighbour counts as this cell (the slope there is flat).
    vec2 xm = wake_in_window(c - ivec2(1, 0), lo) ? last_heights(c - ivec2(1, 0), lo, last_lo, from) : h;
    vec2 xp = wake_in_window(c + ivec2(1, 0), lo) ? last_heights(c + ivec2(1, 0), lo, last_lo, from) : h;
    vec2 zm = wake_in_window(c - ivec2(0, 1), lo) ? last_heights(c - ivec2(0, 1), lo, last_lo, from) : h;
    vec2 zp = wake_in_window(c + ivec2(0, 1), lo) ? last_heights(c + ivec2(0, 1), lo, last_lo, from) : h;
    vec2 dx = xp - xm, dz = zp - zm;
    data_store(wake_word(data_wake_slope, c), packHalf2x16(vec2(dx.x + dx.y, dz.x + dz.y) * (0.5 / cell)));

    // Never a longer step than the waves allow (below 30 frames a second they slow down a little).
    float dt = clamp(frameTime, 0.0, 1.0 / 30.0);
    vec2 lap = (xm + xp + zm + zp - 4.0 * h) / (cell * cell);
    v += wake_speeds * wake_speeds * lap * dt;
    // The last 3 blocks before the edge soak the ripples up.
    ivec2 from_lo = c - lo;
    float edge = float(min(min(from_lo.x, from_lo.y), min(wake_side - 1 - from_lo.x, wake_side - 1 - from_lo.y))) * cell;
    float damping = wake_damping + 6.0 * (1.0 - smoothstep(0.0, 3.0, edge));
    v *= exp(-damping * dt);
    h = (h + (v + wake_smoothing * lap) * dt) * exp(-0.12 * dt);

    // What moves through the surface here.
    vec2 here = vec2(c - cameraPositionInt.xz * wake_per_block) * cell + 0.5 * cell - cameraPositionFract.xz;
    float held = 0.0;
    for (int i = 0; i < min(cg_wake_count, 8); i++) {
        mat4 m = mover(i);
        float strength = m[0].w;
        vec2 q = here - m[0].xz;
        float size = min(m[2].x, m[2].y);
        float draft = m[1].w;
        float band = 0.35 + 0.25 * size + 0.3 * min(draft, 4.0);
        if (strength <= 0.0 || dot(q, q) > sqr(max(m[2].x, m[2].y) + band + 1.0)) {
            continue;
        }
        float now = outline_distance(q, m);
        float before = outline_distance(q + m[1].xz * dt, m);
        float speed = mover_speed(m);
        // How high the water it pushes aside rises: more for a faster and a bigger one (a ship's big waves are the wide
        // field's; here are the ripples on them).
        float heavy = m[3].w > 0.0 ? min(ship_weight(m), 2.5) : clamp(sqrt(size / 0.5), 0.8, 2.0);
        // Strokes and kicks: a swimmer's push comes and goes, so its trail is row upon row of ripples.
        float stroke = 1.0 + 0.8 * sin(TAU * frameTimeCounter * 1.5 + float(i));
        float rise = 0.26 * strength * clamp(speed / 4.0, 0.35, 1.3) * heavy * stroke;
        // Going down into the water (or bobbing) lifts the water around it.
        h += rise * (pushed(now, band) - pushed(before, band)) - m[1].y * dt * 0.5 * strength * pushed(now, band);
        held = max(held, strength * clamp(0.5 - now / cell, 0.0, 1.0));
    }
    h *= 1.0 - held;
    v *= 1.0 - held;
    data_store(wake_word(to, c), packHalf2x16(h));
    data_store(wake_word(to_rates, c), packHalf2x16(v));
}
