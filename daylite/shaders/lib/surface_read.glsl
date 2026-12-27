// A block's surface out of its own texture (lib/surface.glsl, which both packs share, says what each kind of block is):
// gloss, metal and wetness from SURFACE_DETAIL 1 on, relief and puddles at 2.

#if !defined LIB_SURFACE_READ
#define LIB_SURFACE_READ

#include "/lib/surface.glsl"
#if defined PROGRAM_TERRAIN && defined WET_GROUND
#define RAIN_ON_GROUND
uniform mat4 cg_object_motion; // set while Sable draws a ship (see gbuffers.vsh)
#endif

// color: the texel as drawn (sRGB, tinted). Changes albedo and fills in s.
void read_texture_surface(vec3 color, inout vec3 albedo, inout Surface s) {
#if defined COLORWHEEL
    int block = v_block > 0 && v_block < BLOCK_LIGHT ? v_block : BLOCK_MACHINE;
#else
    int block = v_block;
#endif
    SurfaceKind kind = surface_kind(block);
    float distance_away = length(v_scene_pos);
    TexturePlace place = texture_place(gtexture, v_uv, v_scene_pos);

    // The texel against its texture: lighter or darker than the average by how much.
    vec3 average = texture_average(gtexture, place);
#if defined COLORWHEEL
    vec3 texel = texture(gtexture, v_uv, cg_mip_bias).rgb;
#else
    vec3 texel = color / max(v_color.rgb, vec3(1.0 / 255.0));
#endif
    float stands = 0.0; // -1 deep .. 1 proud
    if (average.r >= 0.0) {
        float usual = texel_light(average);
        stands = clamp((texel_light(texel) - usual) / (usual + 0.12) * 2.0, -1.0, 1.0);
        // Further off the drawing quietens towards the broad colour of the whole texture.
        float calm = 0.6 * smoothstep(14.0, 70.0, distance_away);
        vec3 tint = color / max(texel, vec3(1.0 / 255.0));
        albedo = mix(albedo, clamp(average * tint, 0.0, 1.0), calm);
        s.drawing = luminance(srgb_to_linear(mix(texel, average, calm))) / max(luminance(srgb_to_linear(average)), 1e-3);
    }
    if (block == BLOCK_SNOW) {
        albedo *= 0.88; // so the sun on it has somewhere to go, and its sparkle shows
    } else if (block == BLOCK_SAND) {
        albedo *= vec3(1.0, 0.98, 0.93); // the sun's warmth in it
    }
    s.metal = kind.metal >= 0.0 ? kind.metal : metal_of_color(texel);
    s.smoothness = kind.gloss + kind.worn * stands;
    if (kind.metal < 0.0) {
        s.smoothness = mix(s.smoothness, 0.58 + 0.18 * stands, s.metal);
    }
    float relief = kind.relief;
#if defined RAIN_ON_GROUND
    float wet = g_water.w * rain_reach(v_light.y, s.face);
    if (wet > 0.0) {
        // Soaked, it is darker and deeper in colour, as the water in it swallows light, with a film of water over it.
        float pool = 0.0;
#if SURFACE_DETAIL >= 2
        if (s.face.y > 0.9 && kind.pools > 0.0 && cg_object_motion[3][3] == 0.0) {
            vec2 world = vec2(cameraPositionInt.xz & 0xffff) + (cameraPositionFract.xz + v_scene_pos.xz);
            pool = puddle_at(world, wet, s.ao, -stands, kind.pools);
        }
#endif
        float soaked = wet * kind.soaks;
        albedo = pow(albedo, vec3(1.0 + 0.45 * soaked)) * (1.0 - 0.12 * soaked) * (1.0 - 0.45 * pool);
        float film = wet * step(1e-3, kind.gloss - 0.05) * mix(0.5, 1.0, s.face.y * 0.5 + 0.5);
        film *= block == BLOCK_TURF ? 0.65 : 1.0;
        s.smoothness = mix(max(s.smoothness, mix(s.smoothness, 0.62 + 0.12 * stands, film)), 0.95, pool);
        s.metal *= 1.0 - pool;
        relief *= 1.0 - pool;
    }
#endif
#if SURFACE_DETAIL >= 2
    s.normal = texture_relief(gtexture, place, s.face, relief, distance_away);
#endif
    s.smoothness = clamp(s.smoothness, 0.0, 0.97);
}

#endif
