// What moves through the water's surface near you, as the Create Galore Bridge lists it (what each number says is in
// program/wakes.csh): the wakes start from it, and the light asks it whether a place under the sea's level is dry for
// lying inside a ship's hull.

#if !defined LIB_MOVERS
#define LIB_MOVERS

uniform int cg_wake_count;
uniform mat4 cg_wake0;
uniform mat4 cg_wake1;
uniform mat4 cg_wake2;
uniform mat4 cg_wake3;
uniform mat4 cg_wake4;
uniform mat4 cg_wake5;
uniform mat4 cg_wake6;
uniform mat4 cg_wake7;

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

// How surely a point (scene space, a little off the face it is asked for) lies inside a ship: 0 no .. 1 yes, and where the
// sea's surface is round that ship (surface, scene space). A ship's blocks aren't in the copy of the world, which has the
// sea going right through its hold, so floors and walls in there were lit as if they lay in the water. Inside is what lies
// within its outline, over its keel and no higher than the sea round it; the outer side of the hull, a little off it, is
// out in the water. (A submarine all the way under isn't in the list: it stays as it was.)
float in_hull(vec3 q, out float surface) {
    float inside = 0.0;
    surface = 0.0;
    for (int i = 0; i < min(cg_wake_count, 8); i++) {
        mat4 m = mover(i);
        vec3 from_middle = q - m[0].xyz;
        if (m[3].w > 0.0 && from_middle.y > -m[1].w && from_middle.y < 1.0) {
            float here = 1.0 - smoothstep(-0.25, 0.1, outline_distance(from_middle.xz, m));
            if (here > inside) {
                inside = here;
                surface = m[0].y;
            }
        }
    }
    return inside;
}

// How much of Minecraft's block light counts aboard: a level says how far off a lamp is but not on which side, and a
// surface seldom faces it square on.
const float aboard_share = 0.7;

// How surely a point (scene space) is aboard one of these ships, under its deck or up to a few blocks over it: 0 no .. 1.
// The block copy knows neither the ship nor its lamps, so there Minecraft's own light has to say what those give.
float on_board(vec3 q) {
    float on = 0.0;
    for (int i = 0; i < min(cg_wake_count, 8); i++) {
        mat4 m = mover(i);
        vec3 from_middle = q - m[0].xyz;
        if (m[3].w > 0.0 && from_middle.y > -m[1].w - 0.5) {
            on = max(on, (1.0 - smoothstep(0.0, 0.5, outline_distance(from_middle.xz, m))) * (1.0 - smoothstep(6.0, 8.0, from_middle.y)));
        }
    }
    return on;
}

// How surely a look from a point aboard a ship (scene space) along r ends on that ship's own deck or floor: 0 no .. 1
// yes, and where the sea's surface is round it (surface, scene space). The copy of the world holds no ship, so a cabin's
// polished wall mirrored the sea bed straight through the floor. The list doesn't say how high a ship's sides are: most
// stand a block or two over the water.
float ends_aboard(vec3 q, vec3 r, out float surface) {
    const float sides = 1.75;
    float stopped = 0.0;
    surface = 0.0;
    if (r.y > -0.02) {
        return 0.0;
    }
    for (int i = 0; i < min(cg_wake_count, 8); i++) {
        mat4 m = mover(i);
        vec3 from_middle = q - m[0].xyz;
        if (m[3].w > 0.0 && from_middle.y > -m[1].w && outline_distance(from_middle.xz, m) < 0.1) {
            vec2 there = from_middle.xz + r.xz * (max(from_middle.y - sides, 0.0) / -r.y);
            float here = 1.0 - smoothstep(-0.25, 0.1, outline_distance(there, m));
            if (here > stopped) {
                stopped = here;
                surface = m[0].y;
            }
        }
    }
    return stopped;
}

#endif
