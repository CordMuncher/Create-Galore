// The sun in the air near you (AIR_QUALITY 2): where it gets to and where leaves, walls and hills keep it out, so a low sun
// comes through a wood in beams and a window throws a shaft across the room.
//
// It is a small box of the world round the camera, a share of it filled from the sun's shadow map every frame
// (program/beams.csh): 62 x 30 x 62 cells of one block, and the same again of four blocks. The cells are fixed to the world
// and each is the average over its own piece of it, so a beam is as soft as a cell is wide and stands still however you
// move: the few looks a pixel takes along its way need no noise to hide their steps.
//
// cg_sun_img: rgb how much of the sun gets there (tinted by glass), a how broken the light is round there: a beam shows only
// beside shade. In the open there is nothing to see it against. The coarse box lies over the fine one along y; the first and
// last row of a box are kept twice, so a blended read runs on over the edge where the cells start anew.

#if !defined LIB_BEAMS
#define LIB_BEAMS

#include "/lib/settings.glsl"

#if AIR_QUALITY >= 2 && defined SHADOW_MAP && defined SUNLIGHT

#include "/lib/common.glsl"
#include "/lib/view.glsl"

const ivec3 beam_cells = ivec3(62, 30, 62);
const ivec3 beam_box = ivec3(64, 32, 64); // with the rows kept twice
const float beam_reach = 116.0; // blocks

// Which cell of a box (0 fine, 1 coarse) the camera is in, and where in it (0..1).
void beam_camera(int box, out ivec3 cell, out vec3 part) {
    cell = cameraPositionInt >> (box * 2);
    part = (vec3(cameraPositionInt - (cell << (box * 2))) + cameraPositionFract) / float(1 << (box * 2));
}

ivec3 beam_slot(ivec3 cell) {
    return ivec3(uvec3(cell + beam_cells * 1048576) % uvec3(beam_cells));
}

#if !defined WRITE_BEAMS
uniform sampler3D cg_sun_tex;

vec4 beam_box_at(vec3 scene_pos, int box) {
    ivec3 cam;
    vec3 part;
    beam_camera(box, cam, part);
    vec3 at = scene_pos / float(1 << (box * 2)) + part - 0.5;
    at = clamp(at, vec3(1 - beam_cells / 2), vec3(beam_cells / 2 - 2));
    ivec3 base = ivec3(floor(at));
    vec3 slot = vec3(beam_slot(cam + base) + ivec3(0, box * beam_box.y, 0)) + 1.5 + (at - vec3(base));
    return textureLod(cg_sun_tex, slot / vec3(beam_box.x, beam_box.y * 2, beam_box.z), 0.0);
}

// The sun at a place in the air (scene space): from the fine box, easing over to the coarse one towards its edge.
vec4 beam_at(vec3 scene_pos) {
    vec3 a = abs(scene_pos);
    float x = max(max(a.x, a.z), a.y * 2.0);
    float coarse = smoothstep(16.0, 27.0, x);
    vec4 sun = coarse < 1.0 ? beam_box_at(scene_pos, 0) : vec4(0.0);
    return coarse > 0.0 ? mix(sun, beam_box_at(scene_pos, 1), coarse) : sun;
}

// The shafts the waves' lenses throw into the water round you, up to dist blocks along a look: how much of the sun comes
// down them, as it dims on its way to you. Each look asks which bright patch of the surface the light at that place came
// through. The further apart the looks fall on that pattern, the more it gives way to its average: the shafts are clear by
// your side and towards the sun, run together further off, and never show the looks' steps.
vec3 water_shafts(vec3 dir, float dist, vec3 dims) {
    const int looks = 8;
    const float reach = 30.0;
    float most = min(dist, reach);
    vec3 l = g_light_dir.xyz;
    l = vec3(l.xz * 0.75, sqrt(1.0 - 0.5625 * dot(l.xz, l.xz))).xzy; // bent at the surface
    vec2 lean = l.xz / l.y;
    vec2 eye = vec2(cameraPositionInt.xz & 1023) + cameraPositionFract.xz - lean * (cameraPosition.y - 62.0);
    vec2 across = dir.xz - lean * dir.y; // how fast a look runs over the pattern
    float clock = frameTimeCounter / 3600.0;
    vec3 sum = vec3(0.0);
    float a = 0.0;
    for (int i = 1; i <= looks; i++) {
        float b = most * pow(float(i) / float(looks), 1.6);
        float t = 0.5 * (a + b);
        vec2 at = eye + across * t;
        float n = textureLod(cg_cloud_noise, vec3(at.x / 16.0, 0.15 + clock * 90.0, at.y / 16.0), 0.0).a
                + textureLod(cg_cloud_noise, vec3(at.y / 32.0, 0.65 - clock * 60.0, at.x / 32.0), 0.0).a;
        float bright = mix(0.25, smoothstep(0.95, 1.5, n), exp(-0.12 * sqr(length(across) * (b - a))));
        sum += beam_at(dir * t).rgb * exp(-dims * t) * (bright * (b - a));
        a = b;
    }
    return sum;
}
#endif

#endif

#endif
