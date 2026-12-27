// A block's surface out of its own texture (lib/surface.glsl, which both packs share, says what each kind of block is):
// gloss, metal, wetness and a plain relief close by from SURFACE_DETAIL 1 on, the full relief and puddles at 2. At 0 only metal shines, by its colour alone:
// no read of the texture but the one that drew it.

#if !defined LIB_SURFACE_READ
#define LIB_SURFACE_READ

#include "/lib/surface.glsl"
#if SURFACE_DETAIL >= 1
#include "/lib/globals.glsl"
#if defined PROGRAM_TERRAIN && defined WET_GROUND
#define RAIN_ON_GROUND
uniform mat4 cg_object_motion; // set while Sable draws a ship (see gbuffers.vsh)
#if SURFACE_DETAIL >= 2 && defined RAIN_RINGS
#include "/lib/waves.glsl"
#endif
#endif
#endif

#if SURFACE_DETAIL == 1
// lib/surface.glsl's relief for half its reads: from the texel to the next one across and the next one down, instead of
// from both sides. Its slopes sit half a texel off, which nobody sees; it is gone by 22 blocks, before the texels get
// smaller than a pixel.
vec3 near_relief(sampler2D atlas, TexturePlace t, vec3 n, float here, float strength, float distance_away) {
    strength *= (1.0 - smoothstep(0.7, 1.6, t.area)) * (1.0 - smoothstep(12.0, 22.0, distance_away));
    if (strength <= 0.01) {
        return n;
    }
    vec2 next = vec2(texel_light(texture_beside(atlas, t, vec2(1.0, 0.0), 0.0)), texel_light(texture_beside(atlas, t, vec2(0.0, 1.0), 0.0)));
    vec2 tilt = 1.4 * (next - here) / (0.33 * (here + next.x + next.y) + 0.12) * strength * RELIEF_STRENGTH;
    tilt /= sqrt(1.0 + dot(tilt, tilt) * 2.5);
    return normalize(n - t.along * tilt.x - t.down * tilt.y);
}
#endif

// color: the texel as drawn (sRGB, tinted). Changes albedo and fills in s.
void read_texture_surface(vec3 color, inout vec3 albedo, inout Surface s) {
#if defined COLORWHEEL
    int block = v_block > 0 && v_block < BLOCK_LIGHT ? v_block : BLOCK_MACHINE;
#else
    int block = v_block;
#endif
    if (block == BLOCK_SNOW) {
        albedo *= 0.88; // so the sun on it has somewhere to go, and its sparkle shows
    } else if (block == BLOCK_SAND) {
        albedo *= vec3(1.0, 0.98, 0.93); // the sun's warmth in it
    }
#if SURFACE_DETAIL < 1
    if (block == BLOCK_METAL || block == BLOCK_MACHINE) {
        // Its light texels are the smooth ones, here against a middling grey instead of the texture's own average.
        vec3 texel = color / max(v_color.rgb, vec3(1.0 / 255.0));
        s.metal = block == BLOCK_METAL ? 1.0 : metal_of_color(texel);
        s.smoothness = mix(s.smoothness, 0.5 + 0.18 * texel_light(texel), s.metal);
    }
#else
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
        vec3 tint = albedo / max(texel, vec3(1.0 / 255.0));
        albedo = mix(albedo, clamp(average * tint, 0.0, 1.0), calm);
        s.drawing = luminance(srgb_to_linear(mix(texel, average, calm))) / max(luminance(srgb_to_linear(average)), 1e-3);
    }
#if SURFACE_DETAIL >= 2
    if (block == BLOCK_ICE) {
        // Depth: a second look at the same drawing, a quarter of a block down in the ice, softer, darker and bluer.
        vec3 look = v_scene_pos / max(distance_away, 1e-3);
        float down = max(-dot(look, s.face), 0.15);
        vec2 aside = vec2(dot(look, place.along), dot(look, place.down)) / down * 4.0;
        albedo = mix(albedo, texture_beside(gtexture, place, aside, 1.5) * vec3(0.62, 0.78, 0.94), 0.45 - 0.25 * stands);
    }
#endif
    s.metal = kind.metal >= 0.0 ? kind.metal : metal_of_color(texel);
    s.smoothness = kind.gloss + kind.worn * stands;
    if (kind.metal < 0.0) {
        s.smoothness = mix(s.smoothness, 0.58 + 0.18 * stands, s.metal);
    }
    float relief = kind.relief;
#if SURFACE_DETAIL >= 2
    vec2 world = vec2(cameraPositionInt.xz & 0xffff) + (cameraPositionFract.xz + v_scene_pos.xz);
    vec2 lean = vec2(0.0); // how far standing water, or soft ground, tilts from flat (along x and z)
    if ((block == BLOCK_SNOW || block == BLOCK_SAND) && s.face.y > 0.9) {
        lean = 0.22 * (1.0 - smoothstep(40.0, 110.0, distance_away)) * soft_ground_slope(world);
    }
#endif
#if defined RAIN_ON_GROUND
    float wet = g_water.w * rain_reach(v_light.y, s.face);
    if (wet > 0.0) {
        // Soaked, it is darker and deeper in colour, as the water in it swallows light, with a film of water over it.
        float pool = 0.0;
#if SURFACE_DETAIL >= 2
        if (s.face.y > 0.9 && kind.pools > 0.0 && cg_object_motion[3][3] == 0.0) {
            pool = puddle_at(world, wet, s.ao, -stands, kind.pools);
#ifdef RAIN_RINGS
            if (pool > 0.0 && g_water.x > 0.0) {
                float rough = 0.0;
                lean += 0.6 * pool * rain_rings(water_local(v_scene_pos), g_water.x * (1.0 - smoothstep(10.0, 28.0, distance_away)),
                                                place.wide / 16.0, rough);
            }
#endif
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
    if (dot(lean, lean) > 0.0) {
        s.normal = normalize(s.normal - vec3(lean.x, 0.0, lean.y));
    }
#else
    s.normal = near_relief(gtexture, place, s.face, texel_light(texel), relief, distance_away);
#endif
    s.smoothness = clamp(s.smoothness, 0.0, 0.97);
#endif
}

#endif
