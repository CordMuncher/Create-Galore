// Every world program's fragment stage (see gbuffers_kind.glsl for what each one draws and how it is lit):
// - LIT_GBUFFER: the surface into the G-buffer for the deferred pass (see lib/buffers.glsl);
// - LIT_FORWARD: lit here, over the lit scene (water, glass, particles, rain, clouds);
// - LIT_GLOW: added light (glowing eyes, the enchantment glint, lightning, beacon beams);
// - LIT_SKY: Minecraft's sky, which the deferred pass draws itself, the moon too (lib/sky.glsl);
// - LIT_CRACKS: the block breaking cracks, laid over the surface's colour in the G-buffer;
// - LIT_LINES: the block outline, leads and debug lines, over the surface's colour and over the lit scene.

#include "/program/gbuffers_kind.glsl"
#include "/lib/motion.glsl"
#include "/lib/buffers.glsl"
#include "/lib/blocks.glsl"
#include "/lib/far_lights.glsl"
#include "/lib/lava_crust.glsl"

#ifdef PROGRAM_TERRAIN_SOLID
// Nothing here is cut out, so the depth is written before the colour is worked out, and what lies behind never gets
// here. (What falls outside the drawn corner is thrown out below all the same; the depth it leaves there is never read.)
layout(early_fragment_tests) in;
#endif

uniform sampler2D gtexture;
uniform vec4 entityColor; // the hurt and creeper flash: rgb its colour, a how much of it
uniform int isEyeInWater;

in vec2 v_uv;
in vec4 v_color;
in vec4 v_clip_now;
in vec4 v_clip_prev;
in vec3 v_normal;
in vec3 v_scene_pos;
in vec2 v_light;
in float v_ao;
flat in int v_block;
flat in float v_emission;
#if defined PROGRAM_TERRAIN
in vec4 v_plant; // plants and leaves: the way they are lit from, and how deep in the plant this is (see gbuffers.vsh)
flat in float v_aboard;
#endif

#ifdef COLORWHEEL
vec2 g_clrwl_light = vec2(0.0); // Flywheel's block and sky light at this fragment, 0..1

// Flywheel's own material code gives the colour (and discards what the material cuts out), with the hurt flash and
// the light at the lightmap's texel centres (level / 16 + 1 / 32).
vec4 base_color() {
    vec4 color;
    vec2 light;
    float ao;
    vec4 overlay;
    clrwl_computeFragment(texture(gtexture, v_uv, cg_mip_bias), color, light, ao, overlay);
    g_clrwl_light = clamp((light - 1.0 / 32.0) * (16.0 / 15.0), 0.0, 1.0);
#if !defined LIT_GLOW && !defined LIT_CRACKS
    color.rgb = mix(color.rgb, overlay.rgb, overlay.a);
#if defined CLRWL_OLD_LIGHTING && !defined _CLRWL_IS_FALLBACK
    // Flywheel shades the faces as Minecraft does; the sun and the sky do it here.
    color.rgb /= max(_clrwl_diffuseFactor(), 0.05);
#endif
#endif
    return color;
}

vec2 light_levels() {
    return g_clrwl_light;
}
#else
vec2 light_levels() {
    return v_light;
}

vec4 base_color() {
#ifdef TEXTURED
    vec4 c = texture(gtexture, v_uv, cg_mip_bias) * v_color;
#else
    vec4 c = v_color;
#endif
#ifdef ENTITY_FORMAT
    c.rgb = mix(c.rgb, entityColor.rgb, entityColor.a);
#endif
    return c;
}
#endif

vec4 motion_out() {
#if defined NO_MOTION_CLAIM
    return vec4(0.0);
#elif defined OWN_MOTION
#ifdef HAND
    return vec4(motion_vector(v_clip_now, v_clip_prev), MOTION_HAND, 1.0);
#else
    return vec4(motion_vector(v_clip_now, v_clip_prev), MOTION_WORLD, 1.0);
#endif
#elif defined PROGRAM_PARTICLES
    return vec4(0.0, 0.0, MOTION_PARTICLE, 1.0);
#else
    return vec4(0.0, 0.0, MOTION_NONE, 1.0);
#endif
}

#if defined LIT_GBUFFER

/* RENDERTARGETS: 1,2,3,4,7 */
layout(location = 0) out vec4 out_albedo;
layout(location = 1) out vec4 out_normal;
layout(location = 2) out vec4 out_light;
layout(location = 3) out vec4 out_material;
layout(location = 4) out vec4 out_motion;

// Blocks and machines: their relief, gloss and wetness come off their textures.
#if defined PROGRAM_TERRAIN || defined COLORWHEEL
#define TEXTURE_SURFACE
#include "/lib/globals.glsl"
#include "/lib/surface.glsl"
#if defined PROGRAM_TERRAIN && defined WET_GROUND
#define RAIN_ON_GROUND
#include "/lib/waves.glsl"
uniform mat4 cg_object_motion; // set while Sable draws a ship (see gbuffers.vsh)
#endif
#endif

#if defined PROGRAM_BLOCK
uniform int blockEntityId; // block.properties' number of the block entity being drawn
flat in float v_moving_block;

// The end portal and gateway: a window onto deep space, five layers of stars at different depths drifting slowly
// past each other (as Minecraft's own does), in the portal's pale teal and green. rgb its colour (sRGB, as albedo),
// a how much of it glows. Looked at across the face, so it has depth as you move.
vec4 end_portal_look(vec3 dir, vec3 n) {
    vec3 t = normalize(abs(n.y) > 0.9 ? cross(n, vec3(1.0, 0.0, 0.0)) : cross(n, vec3(0.0, 1.0, 0.0)));
    vec3 b = cross(n, t);
    vec2 across = vec2(dot(dir, t), dot(dir, b)) / max(abs(dot(dir, n)), 0.15);
    vec3 c = vec3(0.03, 0.07, 0.08);
    float glow = 0.2;
    for (int k = 0; k < 5; k++) {
        float depth = 1.0 + float(k) * 0.8;
        float a = float(k) * 1.7;
        vec2 uv = mat2(cos(a), sin(a), -sin(a), cos(a)) * across * (3.0 * depth)
                + vec2(0.0, frameTimeCounter * 0.03 * (1.0 + float(k)));
        ivec2 cell = ivec2(floor(uv));
        vec3 h = hash33(uvec3(uvec2(cell + 32768), uint(k) + 3u));
        if (h.x > 0.82) {
            vec2 f = fract(uv) - (0.2 + 0.6 * h.yz);
            float star = (1.0 - smoothstep(0.0, 0.16, length(f))) / depth;
            vec3 tint = h.y < 0.35 ? vec3(0.45, 1.0, 0.85) : h.y < 0.6 ? vec3(0.6, 1.0, 0.55)
                      : h.y < 0.8 ? vec3(0.4, 0.65, 1.0) : vec3(0.9, 1.0, 1.0);
            c += tint * star;
            glow = max(glow, star);
        }
    }
    return vec4(min(c, 1.0), glow);
}
#endif

#if defined TEXTURE_SURFACE
// A block's surface out of its texture (lib/surface.glsl). color: the texel as drawn (sRGB, tinted); face: the way the
// face looks. Changes albedo and n and gives the rest.
void read_texture_surface(vec3 color, vec3 face, inout vec3 albedo, inout vec3 n, out float smoothness, out float metal,
                          out float drawing) {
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
    vec3 texel = texture(gtexture, v_uv, cg_mip_bias).rgb;
    float stands = 0.0; // -1 deep .. 1 proud
    drawing = 1.0;
    if (average.r >= 0.0) {
        float light = texel_light(texel);
        float usual = texel_light(average);
        stands = clamp((light - usual) / (usual + 0.12) * 2.0, -1.0, 1.0);
        // Further off the drawing quietens towards the broad colour of the whole texture.
        float calm = 0.6 * smoothstep(14.0, 70.0, distance_away);
        vec3 tint = color / max(texel, vec3(1.0 / 255.0));
        albedo = mix(albedo, clamp(average * tint, 0.0, 1.0), calm);
        drawing = luminance(srgb_to_linear(mix(texel, average, calm))) / max(luminance(srgb_to_linear(average)), 1e-3);
    }

    if (block == BLOCK_ICE) {
        // Depth: a second look at the same drawing, a quarter of a block down in the ice, softer, darker and bluer.
        vec3 look = v_scene_pos / max(distance_away, 1e-3);
        float down = max(-dot(look, face), 0.15);
        vec2 aside = vec2(dot(look, place.along), dot(look, place.down)) / down * 4.0;
        vec3 inside = texture_beside(gtexture, place, aside, 1.5) * vec3(0.62, 0.78, 0.94);
        albedo = mix(albedo, inside, 0.45 - 0.25 * stands);
    } else if (block == BLOCK_SNOW) {
        albedo *= 0.88; // so the sun on it has somewhere to go, and its sparkle shows
    } else if (block == BLOCK_SAND) {
        albedo *= vec3(1.0, 0.98, 0.93); // the sun's warmth in it
    }

    metal = kind.metal >= 0.0 ? kind.metal : metal_of_color(texel);
    smoothness = kind.gloss + kind.worn * stands;
    if (kind.metal < 0.0) {
        smoothness = mix(smoothness, 0.58 + 0.18 * stands, metal);
    }
    float relief = kind.relief;

#if defined RAIN_ON_GROUND
    float wet = g_water.w * rain_reach(v_light.y, face);
    if (wet > 0.0) {
        float pool = 0.0;
        if (face.y > 0.9 && kind.pools > 0.0 && cg_object_motion[3][3] == 0.0) {
            vec2 world = vec2(cameraPositionInt.xz & 0xffff) + (cameraPositionFract.xz + v_scene_pos.xz);
            pool = puddle_at(world, wet, clamp(v_ao, 0.0, 1.0), -stands, kind.pools);
        }
        // Soaked, it is darker and deeper in colour, as the water in it swallows light.
        float soaked = wet * kind.soaks;
        albedo = pow(albedo, vec3(1.0 + 0.45 * soaked)) * (1.0 - 0.12 * soaked) * (1.0 - 0.45 * pool);
        // A film of water over it, smooth where it stands.
        float film = wet * step(1e-3, kind.gloss - 0.05) * mix(0.5, 1.0, face.y * 0.5 + 0.5);
        film *= block == BLOCK_TURF ? 0.65 : 1.0; // blades break it up: wet grass is no grey sheet
        smoothness = max(smoothness, mix(smoothness, 0.62 + 0.12 * stands, film));
        smoothness = mix(smoothness, 0.95, pool);
        metal *= 1.0 - pool;
        relief *= 1.0 - pool;
        n = texture_relief(gtexture, place, face, relief, distance_away);
#ifdef RAIN_RINGS
        if (pool > 0.0 && g_water.x > 0.0) {
            float rough = 0.0;
            vec2 ring = rain_rings(water_local(v_scene_pos), g_water.x * (1.0 - smoothstep(10.0, 28.0, distance_away)),
                                   place.wide / 16.0, rough);
            n = normalize(n - 0.6 * pool * vec3(ring.x, 0.0, ring.y));
        }
#endif
    } else
#endif
    n = texture_relief(gtexture, place, face, relief, distance_away);
    if ((block == BLOCK_SNOW || block == BLOCK_SAND) && face.y > 0.9) {
        vec2 world = vec2(cameraPositionInt.xz & 0xffff) + (cameraPositionFract.xz + v_scene_pos.xz);
        vec2 slope = 0.22 * (1.0 - smoothstep(40.0, 110.0, distance_away)) * soft_ground_slope(world);
        n = normalize(n - vec3(slope.x, 0.0, slope.y));
    }
    smoothness = clamp(smoothness, 0.0, 0.97);
}
#endif

void main() {
    if (outside_render_area(gl_FragCoord.xy)) {
        discard;
    }
    vec4 color = base_color();
#if defined PROGRAM_BLOCK
    bool end_portal = blockEntityId == BLOCK_LIGHT + KIND_END_PORTAL;
    if (end_portal) {
        color.a = 1.0;
    }
#endif
#if !defined PROGRAM_TERRAIN_SOLID
    if (color.a < 0.1) {
        discard;
    }
#endif
#if defined PROGRAM_BLOCK
    // Moving blocks one sees through (smog on its way up from a fire): Iris draws them here with the solid ones, and this
    // pass keeps one surface a pixel. So only as many pixels as the block is dense show it, others every frame, and the
    // upscaler makes a veil of them. (Not the water in tanks and basins, which comes here as well: it would turn grainy.)
    if (v_moving_block > 0.5 && color.a < 0.95 && !end_portal
            && ign(floor(gl_FragCoord.xy) + 5.588238 * float(frameCounter & 63)) > color.a) {
        discard;
    }
#endif

    int material = MAT_BLOCK;
    float smoothness = 0.1;
    float metal = 0.0;
    float subsurface = 0.0;
#if defined PROGRAM_TERRAIN
    bool plant = is_plant(v_block);
    bool leaves = v_block == BLOCK_LEAVES;
    if (plant || leaves) {
        // subsurface: how much of the sun behind it comes through (none at a grass's root or deep in a crown).
        material = leaves ? MAT_LEAVES : MAT_PLANT;
        subsurface = sqr(1.0 - clamp(v_plant.w, 0.0, 1.0));
    } else if (v_block == BLOCK_SNOW) {
        material = MAT_SNOW;
    }
#elif defined HAND
    material = MAT_HAND;
#elif defined COLORWHEEL
    material = MAT_MACHINE;
#elif defined ENTITY_FORMAT
    material = MAT_ENTITY;
#endif

    vec3 n = normalize(v_normal);
    if (!gl_FrontFacing) {
        n = -n;
    }
    vec3 albedo = color.rgb;
    vec3 lit_from = n;
    float shade = clamp(v_ao, 0.0, 1.0);
#if defined PROGRAM_TERRAIN
    if (plant || leaves) {
        // Lit as the mass it is part of, and its texture quietens down towards its middle colour in the plant's own
        // shade and far off, where a crown is a shape and not a heap of twigs.
        lit_from = normalize(v_plant.xyz);
        float deep = clamp(v_plant.w, 0.0, 1.0);
        float away = smoothstep(16.0, 96.0, length(v_scene_pos));
        float pink = 0.0;
        if (leaves) {
            vec3 middle = textureLod(gtexture, v_uv, 4.0).rgb * v_color.rgb;
            albedo = mix(albedo, middle, 0.25 + 0.35 * deep + 0.3 * away);
            shade *= mix(1.0, 0.55, deep);
            pink = smoothstep(0.0, 0.08, middle.b - middle.g);
        } else {
            deep *= deep;
            shade *= mix(1.0, 0.6, deep);
        }
        // What light gets in there came through or off other leaves and out of the sky: cooler, never just darker
        // (blossom is pale enough to show that by itself).
        albedo *= mix(vec3(1.0), vec3(0.84, 0.92, 0.98), deep * (1.0 - pink));
    }
#endif
    float glow = glow_of(srgb_to_linear(albedo), v_block, v_emission * 15.0);
#if defined PROGRAM_TERRAIN
    far_lamp_look(v_block, length(v_scene_pos), albedo, glow);
    if (v_block == BLOCK_LIGHT + KIND_LAVA) {
        // Lava goes from deep orange to gold with its texture close by, and with its crust further off.
        float heat = mix(0.2, 1.0, smoothstep(0.15, 0.34, luminance(srgb_to_linear(albedo))));
        albedo = lava_color(n.y > 0.5 ? lava_crust(v_scene_pos, frameTimeCounter, heat) : heat);
        glow = lava_glow;
    }
#endif
#if defined PROGRAM_BLOCK
    if (end_portal) {
        vec4 space = end_portal_look(normalize(v_scene_pos), n);
        albedo = space.rgb;
        glow = space.a;
    }
#endif

    vec3 face = n;
    float drawing = 1.0;
#if defined TEXTURE_SURFACE
    if (material != MAT_PLANT && material != MAT_LEAVES && glow <= 0.0) {
        read_texture_surface(color.rgb, face, albedo, n, smoothness, metal, drawing);
        lit_from = n;
    }
#endif

#if defined PROGRAM_TERRAIN
    material += v_aboard > 0.5 ? SURFACE_ABOARD : 0;
#endif
    out_albedo = vec4(albedo, float(material) / 255.0);
    out_normal = vec4(encode_normal(lit_from), encode_normal(face));
    out_light = vec4(light_levels(), shade, glow);
    out_material = vec4(smoothness, metal, subsurface, drawing_code(drawing));
    out_motion = motion_out();
}

#elif defined LIT_FORWARD

#include "/lib/forward.glsl"
#include "/lib/water.glsl"
#include "/lib/wakes.glsl"
#include "/lib/sky.glsl"

uniform sampler2D depthtex1;
#if defined DISTANT_HORIZONS && defined PROGRAM_WATER
uniform sampler2D dhDepthTex1; // Distant Horizons' terrain, drawn before Minecraft's chunks
uniform mat4 dhProjectionInverse;
uniform float far; // the render distance in blocks
#endif

#if defined PROGRAM_WATER
/* RENDERTARGETS: 0,7,6 */
layout(location = 0) out vec4 out_color; // premultiplied by its alpha (see the blend modes in shaders.properties)
layout(location = 1) out vec4 out_motion;
// The water's surface for its reflection (program/water_reflect.csh, added in program/fog.fsh): its normal
// (octahedral), how much it reflects, and 1 less 0.49 per half a radian the waves too fine to see spread it (so over
// a half: water); all 0 for anything else drawn here (glass in front of water keeps it out).
layout(location = 2) out vec4 out_water;
#else
/* RENDERTARGETS: 0,7 */
layout(location = 0) out vec4 out_color; // premultiplied by its alpha (see the blend modes in shaders.properties)
layout(location = 1) out vec4 out_motion;
#endif

vec3 view_of(vec2 frag, float depth) {
    vec2 ndc = (frag / render_size()) * 2.0 - 1.0;
    vec4 v = gbufferProjectionInverse * vec4(ndc, depth * 2.0 - 1.0, 1.0);
    return v.xyz / v.w;
}

// How far behind a point (view space) what lies under the water at a pixel is, from Minecraft's depth there
// (depth) or, past its chunks, from Distant Horizons': near the edge of the chunks a look into a lake reaches its
// floor out where only Distant Horizons has it. fallback where there is nothing (the sky).
float distance_under(vec2 at, float depth, vec3 here, float fallback) {
    if (depth < 1.0) {
        return distance(view_of(at, depth), here);
    }
#if defined DISTANT_HORIZONS && defined PROGRAM_WATER
    float dh_depth = texelFetch(dhDepthTex1, ivec2(at), 0).r;
    if (dh_depth < 1.0) {
        vec2 ndc = (at / render_size()) * 2.0 - 1.0;
        vec4 v = dhProjectionInverse * vec4(ndc, dh_depth * 2.0 - 1.0, 1.0);
        return distance(v.xyz / v.w, here);
    }
#endif
    return fallback;
}

#if defined PROGRAM_WATER || defined PROGRAM_HAND_WATER
#if defined PROGRAM_WATER
uniform sampler2D colortex5; // the lit scene under the water (program/deferred_light.fsh), and where a mob or a boat is
#endif
#ifdef WATER_REFRACTION
#if defined PROGRAM_WATER
// The water draws what lies under it itself, bent by its waves, from the lit scene's copy: its alpha is 1. (An #ifdef of
// its own, so Iris sees the option.)
#define WATER_SEES_UNDER
#endif
#endif
#include "/lib/sky_mirror.glsl"
#include "/lib/water_shade.glsl"
#include "/lib/lamp_air.glsl"
#if defined PROGRAM_WATER
#include "/lib/trace.glsl"
#include "/lib/shore.glsl"
#include "/lib/water_wash.glsl"
#endif

// The ring that spreads from where you went into or out of the water (program/frame.csh): out at 2 blocks a second
// to 3.5 blocks, a crest 0.2 blocks across, dying away as it goes.
vec2 splash_ring(vec3 world) {
    vec4 s = g_splash;
    float age = frameTimeCounter - s.w;
    age += age < 0.0 ? 3600.0 : 0.0;
    if (age > 1.75 || abs(world.y - s.y) > 0.6) {
        return vec2(0.0);
    }
    vec2 d = world.xz - s.xz;
    float r = length(d);
    float x = r - 2.0 * age;
    float env = exp(-x * x / (0.15 * 0.15)) * (1.0 - age / 1.75);
    return d / max(r, 1e-3) * cos(TAU * x / 0.2) * env * 0.6;
}

#if defined PROGRAM_WATER
// How much of the water there is at this pixel (0 none .. 1 all of it). Minecraft keeps the water out of a rowing boat
// with a mask over its inside, but Iris holds back every program that isn't the pack's, and the boat's floor lies 0.15 to
// 0.2 blocks under the surface: a film of water stood in every boat. So where a boat lies as shallow as that, there is no
// water over it. (Nor over the back of an animal that swims at the surface.)
float water_kept() {
    ivec2 at = ivec2(gl_FragCoord.xy);
    if (isEyeInWater == 1 || abs(v_normal.y) <= 0.5 || abs(texelFetch(colortex5, at, 0).a - SCENE_ENTITY) > 0.1) {
        return 1.0;
    }
    vec3 here = (gbufferModelView * vec4(v_scene_pos, 1.0)).xyz;
    float under = distance_under(gl_FragCoord.xy, texelFetch(depthtex1, at, 0).r, here, 64.0);
    return smoothstep(0.26, 0.36, under * abs(normalize(v_scene_pos).y));
}
#endif

// The water's surface (lib/water_shade.glsl): what lies under it (dimmed and tinted by the water between, bent by the
// waves), the light the water scatters back towards you on the way, the sun through the crests and the sun's glint;
// its reflection comes later, over the whole scene (traced through the block copy in program/water_reflect.csh,
// added in program/fog.fsh). reflected: how much it reflects (Fresnel, exact for water); n: its normal on your side;
// soft: how soft what it mirrors is (radians).
vec4 shade_water(vec4 base, out float reflected, out vec3 n, out float soft) {
    vec3 to_eye = normalize(-v_scene_pos);
    float distance_away = length(v_scene_pos);
    vec3 world = v_scene_pos + cameraPosition;
    vec2 levels = light_levels();
    bool inside = isEyeInWater == 1;
    vec3 face = normalize(v_normal);
    if (dot(face, to_eye) < 0.0) {
        face = -face;
    }
    WaterSurface surface;
    Waves waves; // as they are drawn, for the sun's road on them
    float footprint = 0.0;
    float white = 0.0;      // how much of it is white
    vec2 cover = vec2(0.0); // and how full of air it is (foam_cover, fall_cover)
    bool side = abs(face.y) <= 0.5;
    if (!side) {
        float open = smoothstep(0.5, 0.95, levels.y);
        float rain = g_water.x * smoothstep(0.8, 0.9, levels.y);
        float foam;
        float room = 1.0;
#if defined PROGRAM_WATER && defined SUNLIGHT
        // How near the shore is, and how much room the swell has here (lib/shore.glsl).
        vec3 spot = vox_pos(v_scene_pos) - vec3(0.0, 0.05, 0.0);
        ivec3 cell = ivec3(floor(spot));
        Shore shore = shore_at(cameraPositionInt.xz + cell.xz, spot.xz - vec2(cell.xz), cameraPositionInt.y + cell.y,
                               distance_away, false);
        room = shore.room;
#endif
        Waves w = water_waves_seen(v_scene_pos, to_eye, open, room, rain, footprint, foam);
#ifdef RAIN_RINGS
        w.slope += rain_rings(water_local(v_scene_pos), rain * (1.0 - smoothstep(10.0, 35.0, distance_away)),
                              footprint, w.rough);
#endif
        w.slope += splash_ring(world);
        // The wakes of what moves through the water (lib/wakes.glsl).
        if (wake_idle() < wake_rest) {
            vec3 wide = wide_wake(v_scene_pos);
            w.slope += wake_slope(v_scene_pos) + wide.xy;
            foam = max(foam, wide.z);
        }
#if defined PROGRAM_WATER && defined SUNLIGHT
        // The shore's waves, and the white water under a fall (lib/shore.glsl).
        if (!inside) {
            vec2 local = water_local(v_scene_pos);
            foam = max(foam, max(shore_foam(local, shore, 1.0 - room * open), fall_foam(local, shore)));
            float rapids;
            w.slope += stream_ripples(local, face.xz, footprint, rapids);
            foam = max(foam, rapids);
            // And what a propeller over it does (lib/water_wash.glsl).
            WaterWash blown = wash_on_water(v_scene_pos);
            if (blown.press > 0.0) {
                float kept = 1.0 - 0.75 * blown.press;
                w.slope = w.slope * kept + blown.slope * (1.0 - smoothstep(0.15, 0.5, footprint));
                w.seen *= kept * kept;
                w.crest *= kept;
                w.rough += 0.02 * blown.press;
                foam = max(foam, blown.spray);
            }
        }
#endif
        // Foam (lib/foam.glsl); from under the water it is only in the way of the light, and left out.
        cover = inside ? vec2(0.0) : foam_cover(water_local(v_scene_pos), foam, footprint);
        white = cover.x;
        waves = w;
        surface = water_finish(w, face, to_eye, inside);
        surface.fresnel *= 1.0 - white; // foam is no mirror
    } else {
        // The side of a water block (a fall, a stream's edge): flat.
        Waves none;
        none.slope = vec2(0.0);
        none.seen = 0.0;
        none.rough = 0.0;
        none.swell = vec2(0.0);
        none.crest = 0.0;
        none.shape = 0.0;
        waves = none;
        surface = water_finish(none, vec3(0.0, 1.0, 0.0), to_eye, inside);
        surface.n = face;
        surface.cos_v = max(dot(face, to_eye), 0.0);
        surface.fresnel = fresnel_dielectric(surface.cos_v, inside ? 1.0 / water_ior : water_ior);
        // A side in the open air is falling water, in white strands (lib/shore.glsl). A side behind a pane (the sea
        // through a window, a tank) is clear.
#if defined PROGRAM_WATER && defined SUNLIGHT
        ivec3 beside = ivec3(floor(vox_pos(v_scene_pos) + face * 0.05));
        bool pane = grid_live() && vox_in_box(beside, 0) && (vox_word(beside) & VOX_ENTRY) != 0u;
        if (!pane) {
            vec3 fall = fall_cover(v_scene_pos, face, distance_away * pixel_angle());
            // The low edge of a sheet that runs out over the ground doesn't fall: it is clear.
            ivec3 own = beside - ivec3(round(face));
            float falls = grid_live() && vox_in_box(own, 0) ? smoothstep(0.55, 0.85, water_level(own)) : 1.0;
            cover = fall.xy * falls * (inside ? 0.5 : 1.0);
            surface.form = vec3(mix(1.0, fall.z, falls));
        }
#else
        cover = vec2(0.4, 0.6);
#endif
        white = cover.x;
        surface.fresnel *= 1.0 - white; // broken water is no mirror
    }
    n = surface.n;
    soft = surface.soft;
    float spread = surface.spread;
    float cos_v = surface.cos_v;
    float fresnel = surface.fresnel;
    // The light the water takes in from above (its own surface never shades it, a03).
    // A fall takes it from before it as well.
    vec3 lit_face = side ? normalize(face + vec3(0.0, 1.0, 0.0)) : vec3(0.0, 1.0, 0.0);
    // How much of the sun or the moon gets there, looked up once for its light, its road and the crests: what the land
    // lets through, and the clouds.
    float land = 0.0;
    float clouds = 0.0;
#if defined SUNLIGHT || defined WORLD_END
    land = forward_sky_gate(levels.y);
    if (land > 0.0) {
        land *= shadow_solid(shadow_offset_point(v_scene_pos, lit_face, g_light_dir.xyz), 1.0, sun_beyond_map(levels.y));
        clouds = cloud_shadow(v_scene_pos);
    }
#endif
    vec3 light_here = forward_light(lit_face, v_scene_pos, levels, 1.0, vec3(land * clouds));

#if WATER_QUALITY >= 1 && defined PROGRAM_WATER
    reflected = fresnel;
    vec3 own_reflection = vec3(0.0);
#else
    // The sky and its clouds where the sky can be seen (Minecraft's sky light says), a dim copy of the water's own
    // light below ground.
    reflected = 0.0;
    vec3 r = water_look(to_eye, n);
    r.y = inside ? -abs(r.y) : abs(r.y);
    vec3 own_reflection = (inside ? light_here * 0.05
                                  : mix(light_here * 0.05, reflect_sky(r, v_scene_pos, soft),
                                        vanilla_sky_share(levels.y))) * fresnel;
#endif

    // The road of light on it (on a fall the sun's disc, mirrored and spread by the waves too fine to see). And the sun
    // through the crests.
    vec3 sun_glint = vec3(0.0);
    vec3 crests = vec3(0.0);
#ifdef SUNLIGHT
    if (!inside && levels.y > 0.05) {
        sun_glint = side ? sun_seen(reflect(-to_eye, n), spread) * fresnel * land * clouds * g_light_dir.w
                         : water_road(waves, to_eye, road_reach(land, clouds) * forward_sky_gate(levels.y)) * (1.0 - white);
        crests = water_crest_glow(surface, to_eye, g_light_color.rgb * land * clouds);
    }
#endif

    // The lamps' paths on it (lib/lamp_air.glsl).
    if (!inside && !side) {
        sun_glint += lamp_paths(v_scene_pos, to_eye, n, spread * spread * 0.25, fresnel);
    }

    // What lies under it, and how much water is between.
    vec3 here = (gbufferModelView * vec4(v_scene_pos, 1.0)).xyz;
    vec2 at = gl_FragCoord.xy;
    float depth_under = texelFetch(depthtex1, ivec2(at), 0).r;
#ifdef WATER_SEES_UNDER
    if (abs(face.y) > 0.5) {
        // Bent by the waves' tilt: further the deeper it lies (up to 8 blocks), less far off; never onto something
        // in front of the water.
        float behind = distance_under(at, depth_under, here, 8.0);
        vec3 tilt = mat3(gbufferModelView) * (n - face);
        vec2 shift = -tilt.xy * min(behind, 8.0) / max(distance_away, 1.0) * 0.1 * render_size().y;
        vec2 q = clamp(at + shift, vec2(0.5), render_size() - 0.5);
        float d = texelFetch(depthtex1, ivec2(q), 0).r;
        if (d > gl_FragCoord.z) {
            at = q;
            depth_under = d;
        }
    }
#endif
    float thickness = distance_under(at, depth_under, here, 64.0);
#if defined PROGRAM_WATER
    if (side && !inside && grid_live()) {
        // Behind a side there may be one block of water (a fall standing free), a whole sea (through a window), or a
        // fall, then air, then the sea: the block copy says how much water the look crosses on its way to what
        // stands behind, where it knows. What stands far behind a thin fall doesn't make it a deep one.
        float wet = water_crossed(vox_pos(v_scene_pos) - face * 0.05, -to_eye, thickness, 48);
        if (wet > 0.0) {
            thickness = min(thickness, wet);
        }
    }
#endif
    vec3 extinction = water_view_extinction(v_color.rgb);
    // At least a block or two of it (more in the dark), so even a shallow edge reads as water; none when you are in
    // it (program/fog.fsh has that water).
    float lit = smoothstep(0.02, 0.4, luminance(light_here));
    float depth = inside ? 0.0 : max(thickness, mix(2.0, 1.0, lit));
    vec3 through;
    vec3 glow = water_body(surface, light_here, extinction, depth, through) + crests;
    water_foam(cover, surface.form, light_here, glow, through);

#if DEBUG_VIEW == 10
    // The water's own: red your feet are in water, green eighths of the seconds since you last went in or out (to
    // 8).
    float since = frameTimeCounter - g_splash.w;
    return vec4(g_water.y, clamp(since / 8.0, 0.0, 1.0), 0.0, 1.0);
#endif
#ifdef WATER_SEES_UNDER
    vec3 under = textureLod(colortex5, at / window_size(), 0.0).rgb;
    return vec4((under * through + glow) * (1.0 - fresnel) + own_reflection + sun_glint, 1.0);
#else
    float kept = dot(through, vec3(0.3, 0.4, 0.3));
    vec3 emitted = glow * (1.0 - fresnel) + own_reflection + sun_glint;
    return vec4(emitted, 1.0 - kept * (1.0 - fresnel));
#endif
}
#endif

void main() {
    if (outside_render_area(gl_FragCoord.xy)) {
        discard;
    }
    vec4 color = base_color();
#ifdef PROGRAM_CLOUDS
    color.a *= 0.85;
#endif
    if (color.a < 0.004) {
        discard;
    }
    vec3 albedo = srgb_to_linear(color.rgb);

#if defined PROGRAM_WATER || defined PROGRAM_HAND_WATER
    if (v_block == BLOCK_WATER) {
#if defined DISTANT_HORIZONS && defined PROGRAM_WATER
        // Over the last 16 blocks before the render distance, Distant Horizons' water takes over pixel by pixel
        // (program/dh.fsh draws these).
        if (dh_water_takes(v_scene_pos, gl_FragCoord.xy, far)) {
            discard;
        }
#endif
#if defined PROGRAM_WATER
        float kept_water = water_kept();
        if (kept_water <= 0.0) {
            discard;
        }
#endif
        float reflected;
        vec3 wave;
        float soft;
        out_color = shade_water(color, reflected, wave, soft);
#if defined PROGRAM_WATER
        out_color *= kept_water;
        reflected *= kept_water;
#endif
        out_motion = motion_out();
#if defined PROGRAM_WATER
        out_water = vec4(encode_normal(wave), reflected, 1.0 - 0.49 * clamp(soft / 0.5, 0.0, 1.0));
#endif
        return;
    }
#endif
#if defined PROGRAM_WATER
    out_water = vec4(0.0);
#endif

    vec3 n = normalize(v_normal);
#if defined PROGRAM_PARTICLES || defined PROGRAM_WEATHER || defined PROGRAM_TEXTURED || defined PROGRAM_TEXTURED_LIT
    n = vec3(0.0, 1.0, 0.0); // flat sprites: lit as from above
    float shadow_radius = 0.0;
#elif defined PROGRAM_CLOUDS
    float shadow_radius = 0.0;
#else
    float shadow_radius = 1.0;
#endif
    vec3 light = forward_light(n, v_scene_pos, light_levels(), 1.0, shadow_radius);
#if defined PROGRAM_WEATHER
    // Minecraft's rain is painted ink blue. A drop has no colour, it shows the light round it: silver threads, thinner
    // than the texture has them (snow is white already and stays as it is).
    float ink = smoothstep(0.1, 0.4, color.b - color.r);
    albedo = mix(albedo, vec3(0.62, 0.68, 0.74), ink);
    color.a *= mix(1.0, 0.5, ink);
#endif
#if defined PROGRAM_PARTICLES
    // Its splashes and drops of water are the same ink: they show the light round them too (a soul flame's blue has as
    // much green in it, a portal's violet more red than green).
    float ink = smoothstep(0.12, 0.35, color.b - color.r) * smoothstep(0.08, 0.25, color.b - color.g)
            * smoothstep(-0.02, 0.06, color.g - color.r);
    albedo = mix(albedo, vec3(0.62, 0.68, 0.74), ink);
    color.a *= mix(1.0, 0.7, ink);
    // Flames, lava drips, sparks, portal and glow particles come from Minecraft at full brightness: they glow (about
    // as a hot texel does, so they bloom), instead of taking the dim light around them.
    if (light_levels().x > 0.99) {
        light = max(light, vec3(4.6));
        // So far over white the grade takes the colour out of anything pale: a rocket's blue exhaust came out as a white
        // wall. Its colour is deepened first, by as much as it has.
        albedo *= albedo / max(max3(albedo), 1e-3);
    }
#endif
#if defined PROGRAM_CLOUDS && defined SUNLIGHT
    light = cloud_light(normalize(v_scene_pos));
#elif defined PROGRAM_CLOUDS
    light = g_light_color.rgb * 0.35 + g_sky_up.rgb * 1.2;
#endif
    out_color = vec4(albedo * light * color.a, color.a);
#if defined PROGRAM_WATER && defined SURFACE_REFLECTIONS
    // Stained glass and ice mirror the sky, the more the flatter you look along them (what stands round them they
    // don't: that would take a trace for each pane).
    vec3 to_eye = normalize(-v_scene_pos);
    vec3 pane = dot(n, to_eye) < 0.0 ? -n : n;
    float mirrors = fresnel_dielectric(max(dot(pane, to_eye), 0.0), 1.5);
    vec3 r = reflect(-to_eye, pane);
    float open = vanilla_sky_share(light_levels().y) * smoothstep(-0.1, 0.15, r.y);
    vec3 seen = light * 0.15;
    if (open > 0.0) {
        seen = mix(seen, reflect_sky(r, v_scene_pos, 0.05), open);
    }
    out_color = vec4(mix(out_color.rgb, seen, mirrors), mix(color.a, 1.0, mirrors));
#endif
    out_motion = motion_out();
}

#elif defined LIT_LINES

/* RENDERTARGETS: 0,1 */
layout(location = 0) out vec4 out_color;  // over the lit scene, premultiplied (see shaders.properties)
layout(location = 1) out vec4 out_albedo; // over the G-buffer's colour, premultiplied; its alpha (the material) stays

void main() {
    if (outside_render_area(gl_FragCoord.xy)) {
        discard;
    }
    vec4 color = base_color();
    if (color.a < 0.004) {
        discard;
    }
    out_color = vec4(srgb_to_linear(color.rgb) * color.a, color.a);
    out_albedo = vec4(color.rgb * color.a, color.a);
}

#elif defined LIT_GLOW

/* RENDERTARGETS: 0 */
layout(location = 0) out vec4 out_color;

void main() {
    if (outside_render_area(gl_FragCoord.xy)) {
        discard;
    }
    vec4 color = base_color();
    vec3 c = srgb_to_linear(color.rgb) * color.a;
#if defined PROGRAM_ARMOR_GLINT || defined PROGRAM_CLRWL_GLINT
    c *= 0.6;
#else
    c *= 3.0;
#endif
    out_color = vec4(c, 0.0);
}

#elif defined LIT_SKY

/* RENDERTARGETS: 0 */
layout(location = 0) out vec4 out_color;

void main() {
    discard;
}

#elif defined LIT_CRACKS

/* RENDERTARGETS: 1 */
layout(location = 0) out vec4 out_color;

void main() {
    if (outside_render_area(gl_FragCoord.xy)) {
        discard;
    }
    vec4 color = base_color();
    if (color.a < 0.1) {
        discard;
    }
    // Multiplied into the surface's colour twice over (see shaders.properties), so mid grey leaves it as it is.
    out_color = vec4(color.rgb, 1.0);
}

#endif
