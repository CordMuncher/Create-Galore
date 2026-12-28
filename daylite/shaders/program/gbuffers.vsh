// Every world program's vertex stage: the clip position now and last frame for motion vectors, the frame's place on
// the screen (see frame.glsl), and the surface for the G-buffer or the forward lighting. Colorwheel's programs
// (Create's machines and contraptions through Flywheel, COLORWHEEL) come through here too: Colorwheel turns
// gl_Vertex, gl_Normal, gl_Color and gl_MultiTexCoord0 into Flywheel's vertex, and gl_ModelViewMatrix into its view.

#include "/program/gbuffers_kind.glsl"
#include "/lib/motion.glsl"
#include "/lib/blocks.glsl"
#if defined PROGRAM_TERRAIN
#include "/lib/plants.glsl"
#include "/lib/foliage.glsl"
#endif
#include "/lib/far_lights.glsl"
#if defined PROGRAM_TERRAIN && defined WET_GROUND && SURFACE_DETAIL < 1
#define WET_BY_VERTEX
#include "/lib/globals.glsl"
#endif

out vec2 v_uv;
out vec4 v_color;      // Minecraft's vertex colour: the biome tint, and for entities the hurt flash's base
out vec4 v_clip_now;
out vec4 v_clip_prev;
out vec3 v_normal;     // world space
out vec3 v_scene_pos;
out vec2 v_light;      // block and sky light, 0..1
out float v_ao;        // the corner shading Sodium hands over (separateAo), 1 in the open
flat out int v_block;  // the block's number in block.properties (terrain and water), else 0
flat out float v_emission; // the light the block gives, 0..1
#if defined PROGRAM_TERRAIN || defined PROGRAM_WATER
flat out float v_aboard; // 1 for a ship's blocks
#endif
#if defined PROGRAM_TERRAIN
out vec4 v_plant;      // plants and leaves: xyz the way they are lit from (their normal as a mass), w how deep in the
                       // plant this is (0 a tip .. 1 the root, or a crown's heart)
uniform float frameTime;
#endif

#if defined PROGRAM_TERRAIN || defined PROGRAM_WATER
in vec4 mc_Entity;
in vec4 at_midBlock; // xyz towards the block's middle (in 1/64 blocks), w the light it gives (0..15)
#endif
#if defined PROGRAM_WATER
in vec4 mc_midTexCoord; // the middle of the face on the texture sheet
uniform sampler2D gtexture;
out float v_tall;       // an upright face of water: how high it is (blocks)
#endif

#ifdef ENTITY_FORMAT
// Where the Create Galore Bridge had this vertex last frame, in Iris's entity format: w 2 in the vertex's own space,
// w 3 the same for the hand (which moves with the camera), else not known. Keep this line exactly as it is: the
// Bridge finds it to keep Veil's programs (levitite) working.
layout(location = 9) in vec4 cg_prev_pos;
#endif

#if defined PROGRAM_BLOCK
in vec4 mc_Entity;             // only blocks on the move have it (see main)
flat out float v_moving_block; // 1 for a whole block on the move (falling, pushed, rising smog), which Iris draws here too
#endif

#ifdef COLORWHEEL
in vec4 mc_Entity;          // the block a contraption's vertex belongs to (Colorwheel hands it over)
uniform int blockEntityId;  // and a machine's own, for its moving parts
// Where Flywheel had this vertex last frame (w 1), in Flywheel's world space: the Create Galore Bridge's Colorwheel
// hook works it out and sets it before this main runs; w stays 0 without the Bridge.
vec4 cg_flw_prev_pos = vec4(0.0);
#endif

#if defined OWN_MOTION && !defined HAND && !defined COLORWHEEL
// Set by the Bridge while Sable draws a ship: takes a vertex from where it is now (relative to the camera) to where
// the ship had it last frame. All 0 for everything else.
uniform mat4 cg_object_motion;
#if defined PROGRAM_BLOCK
// The same for every ship on the move, by its number. What a machine draws in the blocks' own vertex format (wheels,
// levers, most of Create's models) and the letters of signs has no room for last frame's place, so the Bridge writes
// SHIP_TAG and the ship's number where such a vertex has a second block number, or a letter the item it is part of. A
// Bridge that doesn't know this leaves both far below SHIP_TAG.
#define SHIP_TAG 22000
#define SHIP_SLOTS 32
uniform mat4 cg_ship_motion[SHIP_SLOTS];
uniform int currentRenderedItemId;
#endif
#endif

#if defined PROGRAM_TERRAIN || defined PROGRAM_WATER
// Whether this is a ship's block: Sable draws those with the ship's own place and turn in the matrix, all others come with
// the camera's alone. (cg_object_motion doesn't say it: it is 0 for a ship that lies still.)
bool of_a_ship() {
    mat4 off = gl_ModelViewMatrix - gbufferModelView;
    vec4 most = max(max(abs(off[0]), abs(off[1])), max(abs(off[2]), abs(off[3])));
    return max(max3(most.xyz), most.w) > 1e-3;
}
#endif

#ifdef OWN_MOTION
// Last frame's clip position of this vertex, unjittered. scene_was: where it was if only the wind moved it (a plant).
vec4 previous_clip_position(vec3 scene_pos, vec3 scene_was, vec4 clip) {
#if defined COLORWHEEL
    // A spinning shaft or a contraption on the move: last frame's position as Flywheel had it.
    bool moved = cg_flw_prev_pos.w > 0.0 && cg_flw_prev_pos.xyz != gl_Vertex.xyz;
    vec3 scene_prev = moved ? view_to_scene((gl_ModelViewMatrix * vec4(cg_flw_prev_pos.xyz, 1.0)).xyz) : scene_pos;
    return previous_clip(scene_prev, gbufferPreviousProjection);
#else
#ifdef HAND
    vec4 clip_prev = clip; // the hand moves with the camera
#else
    vec3 scene_prev = cg_object_motion[3][3] != 0.0 ? (cg_object_motion * vec4(scene_was, 1.0)).xyz : scene_was;
#if defined PROGRAM_BLOCK
    int ship = max(int(floor(mc_Entity.y + 0.5)), currentRenderedItemId) - SHIP_TAG;
    if (ship > 0 && ship < SHIP_SLOTS && cg_ship_motion[ship][3][3] != 0.0) {
        scene_prev = (cg_ship_motion[ship] * vec4(scene_was, 1.0)).xyz;
    }
#endif
#endif
#ifdef ENTITY_FORMAT
    bool drawn_moving = (cg_prev_pos.w == 2.0 || cg_prev_pos.w == 3.0) && cg_prev_pos.xyz != gl_Vertex.xyz;
    if (drawn_moving && cg_prev_pos.w == 3.0) {
        // Its own motion on the screen, through this frame's matrices.
        return gl_ProjectionMatrix * (gl_ModelViewMatrix * vec4(cg_prev_pos.xyz, 1.0));
    }
#ifndef HAND
    if (drawn_moving) {
        scene_prev = view_to_scene((gl_ModelViewMatrix * vec4(cg_prev_pos.xyz, 1.0)).xyz);
    }
#endif
#endif
#ifdef HAND
    return clip_prev;
#else
    return previous_clip(scene_prev, gbufferPreviousProjection);
#endif
#endif
}
#endif

#if defined PROGRAM_TERRAIN
// The wind on this vertex (lib/plants.glsl): moves it, and says where it was last frame. Returns which way and how far
// its plant leans at the vertex, for the light on it. gust: gust_pair's now and a frame ago, at plant_gust_place.
vec3 sway(int number, inout vec4 view_pos, inout vec3 scene_pos, out vec3 scene_was, vec2 gust) {
    vec3 rest = scene_pos;
    scene_was = rest;
    if (dot(rest, rest) > SWAY_REACH * SWAY_REACH) {
        return vec3(0.0);
    }
    vec3 to_middle = at_midBlock.xyz / 64.0;
    vec3 normal = mat3(gbufferModelViewInverse) * (gl_NormalMatrix * gl_Normal);
    float sky = clamp(gl_MultiTexCoord1.y / 240.0, 0.0, 1.0);
    bool aboard = of_a_ship();
    if (number == BLOCK_LEAVES) {
        sky = leaf_sky(rest, sky, aboard);
    }
    vec3 foot = plant_foot(number, rest, to_middle);
    float before = frameTimeCounter - frameTime;
    // Your machines' air and who stands here, now and a frame ago: one look says that there is neither, as nearly always.
    vec3 wash = vec3(0.0), crowd = vec3(0.0), wash_was = vec3(0.0), crowd_was = vec3(0.0);
    uint reached = wash_mask(foot);
    if ((reached & wash_air) != 0u) {
        wash = wash_at(foot);
        wash_was = wash_before(foot);
    }
    if ((reached & wash_bodies) != 0u) {
        crowd = crowd_at(foot);
        crowd_was = crowd_before(foot);
    }
    vec3 now = plant_offset(number, rest, to_middle, normal, sky, aboard, SWAY_REACH, frameTimeCounter, gust.x, wash, crowd);
    vec3 was = plant_offset(number, rest, to_middle, normal, sky, aboard, SWAY_REACH, before, gust.y, wash_was, crowd_was);
    scene_pos = rest + now;
    scene_was = rest + was;
    view_pos.xyz += mat3(gbufferModelView) * now;
    return now;
}

// The same, and how a plant is lit: as part of a mass, not as the flat cards it is made of.
void sway_and_shade(int number, inout vec4 view_pos, inout vec3 scene_pos, out vec3 scene_was) {
    vec3 rest = scene_pos;
    vec3 to_middle = at_midBlock.xyz / 64.0;
    vec3 face = mat3(gbufferModelViewInverse) * (gl_NormalMatrix * gl_Normal);
    if (number == BLOCK_LEAVES) {
        // First to where the corner sticks out to, then the wind there: a leaf's face lies over its neighbours' and
        // through them, and moved by the wind of anywhere else it would slide through them back and forth.
        vec3 block = rest + to_middle + cameraPositionFract;
        ivec3 cell = ivec3(floor(block)) + cameraPositionInt;
        cell.xz &= 2047;
        // (A ship's leaves would turn with every block it moves, so there they all lie alike.)
        vec3 dice = of_a_ship() ? vec3(0.5) : hash33(uvec3(cell + 512));
        vec3 ruffle = leaf_ruffle(to_middle, face, dice, length(rest));
        scene_pos += ruffle;
        view_pos.xyz += mat3(gbufferModelView) * ruffle;
    }
    scene_was = scene_pos;
    // (Turf doesn't move but shows the gust that runs over it, corner by corner.)
    vec2 gust = gust_pair(number == BLOCK_TURF ? gust_place(rest) : plant_gust_place(number, scene_pos, to_middle),
                          frameTimeCounter, frameTimeCounter - frameTime);
    vec3 lean = plant_moves(number) ? sway(number, view_pos, scene_pos, scene_was, gust) : vec3(0.0);
    vec2 place = gust_place(rest + to_middle);
    bool tinted = min(v_color.r, min(v_color.g, v_color.b)) < 0.99; // the biome's colour is on it: not dirt, not petals
    float open = plant_open(clamp(gl_MultiTexCoord1.y / 240.0, 0.0, 1.0));
    if (number == BLOCK_LEAVES) {
        v_plant = crown_far(rest, face); // (Vector asks its block copy how deep in the crown this is)
        if (tinted) {
            // Leaves turn over in a gust too and show their pale backs, so it can be followed on through a wood.
            v_color.rgb = leaf_green(v_color.rgb, gust_place(rest)) * gust_sheen(0.7 * gust.x * open);
        }
        return;
    }
    // Turf and what grows on it take one way through here, as the card works on neighbouring corners together and a branch
    // that only some of them take costs all of them.
    bool turf = number == BLOCK_TURF;
    bool rooted = number >= BLOCK_GRASS && number <= BLOCK_TALL_UPPER;
    if (tinted && (turf || rooted)) {
        v_color.rgb = meadow_green(v_color.rgb, turf ? gust_place(rest) : place) * gust_sheen(gust.x * open);
    }
    if (turf) {
        return;
    }
    if (rooted) {
        bool tall = number >= BLOCK_TALL_LOWER;
        float height = clamp(0.5 - to_middle.y + (number == BLOCK_TALL_UPPER ? 1.0 : 0.0), 0.0, 2.0) / (tall ? 2.0 : 1.0);
        // A blade that leans shows its upper side, which looks back up the wind.
        v_plant = vec4(normalize(vec3(0.0, 1.0, 0.0) - vec3(lean.x, 0.0, lean.z) * 0.9), 1.0 - height);
    } else {
        v_plant = vec4(0.0, 1.0, 0.0, 0.3);
    }
}
#endif

void main() {
    vec4 view_pos = gl_ModelViewMatrix * gl_Vertex;
#if defined PROGRAM_TERRAIN
    view_pos.xyz += mat3(gbufferModelView) * far_lamp_swell(view_to_scene(view_pos.xyz), at_midBlock.xyz / 64.0,
                                                            int(mc_Entity.x + 0.5));
#endif
    vec3 scene_pos = view_to_scene(view_pos.xyz);
    vec3 scene_was = scene_pos;
    v_color = gl_Color;
#if defined PROGRAM_TERRAIN
    int number = int(mc_Entity.x + 0.5);
    v_plant = vec4(0.0, 1.0, 0.0, 0.0);
    if (number == BLOCK_LEAVES || number == BLOCK_TURF || is_plant(number)) {
        sway_and_shade(number, view_pos, scene_pos, scene_was);
    } else if (plant_moves(number)) {
        // Vines, water plants, lanterns on their hooks.
        sway(number, view_pos, scene_pos, scene_was,
             gust_pair(plant_gust_place(number, scene_pos, at_midBlock.xyz / 64.0), frameTimeCounter, frameTimeCounter - frameTime));
    }
#endif
    vec4 clip = gl_ProjectionMatrix * view_pos;

    v_clip_now = clip;
#ifdef OWN_MOTION
    v_clip_prev = previous_clip_position(scene_pos, scene_was, clip);
#else
    v_clip_prev = clip;
#endif
    gl_Position = place_on_screen(clip);

#if defined COLORWHEEL
    v_uv = gl_MultiTexCoord0.xy;
#elif defined TEXTURED
    v_uv = (gl_TextureMatrix[0] * gl_MultiTexCoord0).xy;
#else
    v_uv = vec2(0.0);
#endif

    v_ao = 1.0;
#if defined PROGRAM_TERRAIN || defined PROGRAM_WATER
    // Sodium hands the smooth lighting's corners over in the alpha (separateAo).
    v_ao = gl_Color.a;
    v_color.a = 1.0;
#endif

#ifdef COLORWHEEL
    // Flywheel's normal is in world space already; its light comes with the fragment (see gbuffers.fsh).
    vec3 normal = gl_Normal;
    v_light = vec2(0.0);
#else
    vec3 normal = mat3(gbufferModelViewInverse) * (gl_NormalMatrix * gl_Normal);
    // Block and sky light as Minecraft packs them (0..240).
    v_light = clamp(gl_MultiTexCoord1.xy / 240.0, 0.0, 1.0);
#endif
    v_normal = dot(normal, normal) > 1e-8 ? normalize(normal) : vec3(0.0, 1.0, 0.0);
    v_scene_pos = scene_pos;

    v_block = 0;
    v_emission = 0.0;
#if defined PROGRAM_BLOCK
    // Such a block comes with its number in block.properties, as in a chunk; the water in Create's tanks and basins has -1
    // there. Chests and the like have no such number at all, but the Bridge's place (never w 1, which a vertex without it
    // reads): asked first, as a driver may hand them anything for mc_Entity.
    v_moving_block = cg_prev_pos.w == 1.0 && mc_Entity.x > 0.0 ? 1.0 : 0.0;
#endif
#if defined PROGRAM_TERRAIN || defined PROGRAM_WATER
    v_block = int(mc_Entity.x + 0.5);
    v_emission = clamp(at_midBlock.w / 15.0, 0.0, 1.0);
    v_aboard = of_a_ship() ? 1.0 : 0.0;
#if defined PROGRAM_WATER
    // Minecraft cuts it out of the flowing water's picture as high as the face is, 16 texels to the block.
    v_tall = abs(gl_MultiTexCoord0.y - mc_midTexCoord.y) * float(textureSize(gtexture, 0).y) / 8.0;
#endif
#if defined WET_BY_VERTEX
    // Low: rain darkens the ground by its vertices, about as much as lib/surface_read.glsl does texel by texel. Under a
    // roof Minecraft's sky light is less than full, which keeps it dry there.
    bool sheds = v_block == BLOCK_METAL || v_block == BLOCK_GLAZED || v_block == BLOCK_ICE || v_block == BLOCK_SNOW;
    if (!sheds && v_block != BLOCK_LEAVES && !is_plant(v_block)) {
        v_color.rgb *= 1.0 - 0.28 * g_water.w * smoothstep(0.945, 0.99, v_light.y) * smoothstep(-0.3, 0.8, v_normal.y);
    }
#endif
#elif defined COLORWHEEL
    v_block = int(mc_Entity.x + 0.5);
    v_block = v_block > 0 ? v_block : max(blockEntityId, 0);
#endif
}
