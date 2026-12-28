// Every world program's fragment stage (see gbuffers_kind.glsl for what each one draws and how it is lit).

#include "/program/gbuffers_kind.glsl"
#include "/lib/motion.glsl"
#include "/lib/buffers.glsl"
#include "/lib/blocks.glsl"

#ifdef PROGRAM_TERRAIN_SOLID
// Nothing here is cut out, so the depth is written before the colour is worked out, and what lies behind never gets here.
layout(early_fragment_tests) in;
#endif

uniform sampler2D gtexture;
uniform vec4 entityColor; // the hurt and creeper flash: rgb its colour, a how much of it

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
#if defined PROGRAM_TERRAIN || defined PROGRAM_WATER
flat in float v_aboard; // 1 for a ship's blocks
#endif
#if defined PROGRAM_WATER
in float v_tall; // an upright face of water: how high it is (blocks)
#endif
#if defined PROGRAM_TERRAIN
in vec4 v_plant; // plants and leaves: the way they are lit from, and how deep in the plant this is (see gbuffers.vsh)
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
#if defined PROGRAM_TERRAIN_SOLID && SURFACE_DETAIL < 1
    // Further off the drawing quietens towards the texture's broad colour, here by reading it a little softer.
    vec4 c = texture(gtexture, v_uv, cg_mip_bias + 1.2 * smoothstep(14.0, 70.0, length(v_scene_pos))) * v_color;
#elif defined TEXTURED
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

vec2 motion_out() {
#if defined OWN_MOTION
    return motion_vector(v_clip_now, v_clip_prev);
#elif defined PROGRAM_PARTICLES || defined PROGRAM_WEATHER
    return vec2(MOTION_BEHIND, 0.0);
#else
    return vec2(MOTION_STILL, 0.0);
#endif
}

#if defined LIT_GBUFFER

#include "/lib/far_lights.glsl"
#include "/lib/lava_crust.glsl"
#if defined PROGRAM_TERRAIN || defined COLORWHEEL
#define TEXTURE_SURFACE
#include "/lib/surface_read.glsl"
#endif

/* RENDERTARGETS: 4,2,7 */
layout(location = 0) out vec4 out_albedo;
layout(location = 1) out vec4 out_surface;
layout(location = 2) out vec2 out_motion;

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

#if defined PROGRAM_ENTITIES && !defined SHADOW_MAP
// Minecraft's own black disc under a mob, which it draws where a pack has no shadow map: half-clear, which the G-buffer
// can't keep, so it would lie there solid. lib/body_shade.glsl shades the ground instead. Known by its looks: pure
// black, flat on the ground, at full brightness.
bool is_mob_disc(vec4 color) {
    return color.a < 0.99 && max3(color.rgb) <= 0.0 && v_normal.y > 0.99 && min(v_light.x, v_light.y) > 0.99;
}
#endif

void main() {
    if (outside_render_area(gl_FragCoord.xy)) {
        discard;
    }
    vec4 color = base_color();
    bool end_portal = false;
#if defined PROGRAM_BLOCK
    end_portal = blockEntityId == BLOCK_LIGHT + KIND_END_PORTAL;
#endif
#if !defined PROGRAM_TERRAIN_SOLID
    if (color.a < 0.1 && !end_portal) {
        discard;
    }
#endif
#if defined PROGRAM_BLOCK
    // Moving blocks one sees through (smog on its way up from a fire): Iris draws them here with the solid ones, and this
    // pass keeps one surface a pixel. So only as many pixels as the block is dense show it, others every frame, and the
    // upscaler makes a veil of them. (Of six ways to pick them this one left the least grain, standing and walking. Not the
    // water in tanks and basins, which comes here as well: it would turn grainy.)
    if (v_moving_block > 0.5 && color.a < 0.95 && !end_portal
            && ign(floor(gl_FragCoord.xy) + 5.588238 * float(frameCounter & 63)) > color.a) {
        discard;
    }
#endif
#if defined PROGRAM_ENTITIES && !defined SHADOW_MAP
    if (is_mob_disc(color)) {
        discard;
    }
#endif

    Surface s;
    s.material = MAT_BLOCK;
    s.smoothness = 0.1;
    s.metal = 0.0;
    s.subsurface = 0.0;
    s.drawing = 1.0;
#if defined PROGRAM_TERRAIN
    s.aboard = v_aboard > 0.5;
#else
    s.aboard = false;
#endif
#if defined HAND
    s.material = MAT_HAND;
#elif defined COLORWHEEL
    s.material = MAT_MACHINE;
#elif defined ENTITY_FORMAT
    s.material = MAT_ENTITY;
#endif
    s.face = normalize(v_normal);
    if (!gl_FrontFacing) {
        s.face = -s.face;
    }
    s.normal = s.face;
    s.ao = clamp(v_ao, 0.0, 1.0);
    vec2 levels = light_levels();
    s.block = levels.x;
    s.sky = levels.y;
    vec3 albedo = color.rgb;

#if defined PROGRAM_TERRAIN
    bool leaves = v_block == BLOCK_LEAVES;
    if (leaves || is_plant(v_block)) {
        // Lit as the mass it is part of, and its texture quietens down towards its middle colour in the plant's own shade
        // and far off, where a crown is a shape and not a heap of twigs. subsurface: how much of the sun behind it comes
        // through (none at a grass's root or deep in a crown).
        s.material = leaves ? MAT_LEAVES : MAT_PLANT;
        s.normal = normalize(v_plant.xyz);
        float deep = clamp(v_plant.w, 0.0, 1.0);
        s.subsurface = sqr(1.0 - deep);
        float pink = 0.0;
        if (leaves) {
            vec3 middle = textureLod(gtexture, v_uv, 4.0).rgb * v_color.rgb;
            albedo = mix(albedo, middle, 0.25 + 0.35 * deep + 0.3 * smoothstep(16.0, 96.0, length(v_scene_pos)));
            s.ao *= mix(1.0, 0.55, deep);
            pink = smoothstep(0.0, 0.08, middle.b - middle.g);
        } else {
            deep *= deep;
            s.ao *= mix(1.0, 0.6, deep);
        }
        // What light gets in there came through or off other leaves and out of the sky: cooler, never just darker.
        albedo *= mix(vec3(1.0), vec3(0.84, 0.92, 0.98), deep * (1.0 - pink));
    } else if (v_block == BLOCK_SNOW) {
        s.material = MAT_SNOW;
    }
#endif
    float glow = glow_of(srgb_to_linear(albedo), v_block, v_emission * 15.0);
#if defined PROGRAM_TERRAIN
    far_lamp_look(v_block, length(v_scene_pos), albedo, glow);
    if (v_block == BLOCK_LIGHT + KIND_LAVA) {
        // Lava goes from deep orange to gold with its texture close by, and with its crust further off.
        float heat = mix(0.2, 1.0, smoothstep(0.15, 0.34, luminance(srgb_to_linear(albedo))));
        albedo = lava_color(s.face.y > 0.5 ? lava_crust(v_scene_pos, frameTimeCounter, heat) : heat);
        glow = lava_glow;
    }
#endif
#if defined PROGRAM_BLOCK
    if (end_portal) {
        vec4 space = end_portal_look(normalize(v_scene_pos), s.face);
        albedo = space.rgb;
        glow = space.a;
    }
#endif
    if (v_block >= BLOCK_LIGHT && v_block < BLOCK_LIGHT + LIGHT_KINDS) {
        // Minecraft gives a lantern's iron and a torch's stick the full light of the flame inside, though it shines away
        // from them: they would glow like the flame. What does glow keeps all of it.
        s.block *= mix(0.5, 1.0, min(glow * 4.0, 1.0));
    }
    s.emission = clamp(glow, 0.0, 1.0);
#if defined TEXTURE_SURFACE
    if (!mat_thin(s.material) && glow <= 0.0) {
        read_texture_surface(color.rgb, albedo, s);
    }
#endif
    write_surface(albedo, s, out_albedo, out_surface);
    out_motion = motion_out();
}

#elif defined LIT_FORWARD

#define READ_SURROUNDINGS
#include "/lib/light.glsl"
#if !defined PROGRAM_WATER && !defined PROGRAM_CLRWL_TRANSLUCENT
#define AIR_NEAR // small and close by: only the haze goes over it
#else
#define AIR_BRIEF // water and glass: half the looks for the sun's beams
#endif
#include "/lib/air.glsl"
#ifdef PROGRAM_HAND_WATER
#include "/lib/hand_light.glsl"
#endif
#if defined PROGRAM_WATER || defined PROGRAM_HAND_WATER
#include "/lib/water_pass.glsl"
#if defined VOLUME_CLOUDS && defined PROGRAM_WATER
#include "/lib/clouds.glsl"
#else
#define clouds_over(color, texel, dir, dist) (color)
#endif
#elif defined PROGRAM_PARTICLES && defined VOLUME_CLOUDS
#include "/lib/clouds.glsl"
#endif

/* RENDERTARGETS: 0,7 */
layout(location = 0) out vec4 out_color; // premultiplied by its alpha (see the blend modes in shaders.properties)
layout(location = 1) out vec2 out_motion;

#if defined PROGRAM_WATER || defined PROGRAM_HAND_WATER
// How far behind the water what lies under it at a pixel is (blocks along the look).
float water_behind(ivec2 at, vec3 here, float fallback) {
    float depth = texelFetch(depthtex1, at, 0).r;
    vec2 ndc = (vec2(at) + 0.5 - vec2(cg_dlss_jitter_x, cg_dlss_jitter_y)) / render_size() * 2.0 - 1.0;
    if (depth < 1.0) {
        vec4 v = gbufferProjectionInverse * vec4(ndc, depth * 2.0 - 1.0, 1.0);
        return distance(v.xyz / v.w, here);
    }
#ifdef DISTANT_HORIZONS
    float dh_depth = texelFetch(dhDepthTex1, at, 0).r;
    if (dh_depth < 1.0) {
        vec4 v = dhProjectionInverse * vec4(ndc, dh_depth * 2.0 - 1.0, 1.0);
        return distance(v.xyz / v.w, here);
    }
#endif
    return fallback;
}

// How much of the water is there over what lies under it at a pixel (0 none, 1 all of it). Minecraft keeps the water out of
// a boat with a mask over the boat's inside, but Iris holds that back under every pack: the boat's floor lies 0.15 to 0.2
// blocks under the surface, and water stood in every boat. So where an entity lies as shallow as that, there is no water
// over it. (A swimming animal's back comes out a little sooner for it.)
float water_kept(ivec2 at, float under, float down) {
    float deep = under * abs(down);
    return deep < 0.36 && entity_at(at) ? smoothstep(0.26, 0.36, deep) : 1.0;
}

vec4 water_color() {
    WaterSpot spot;
    spot.scene = v_scene_pos;
    spot.face = normalize(v_normal);
    if (dot(spot.face, v_scene_pos) > 0.0) {
        spot.face = -spot.face;
    }
    spot.levels = light_levels();
    spot.biome = v_color.rgb;
    spot.near = true;
#if defined PROGRAM_WATER
    spot.tall = v_tall;
#else
    spot.tall = 1.0;
#endif
    ivec2 at = ivec2(gl_FragCoord.xy);
    vec3 here = (gbufferModelView * vec4(v_scene_pos, 1.0)).xyz;
    spot.under = water_behind(at, here, 64.0);
    vec3 through, n;
    vec3 dir = normalize(v_scene_pos);
    float kept_water = isEyeInWater == 1 || spot.face.y < 0.5 ? 1.0 : water_kept(at, spot.under, dir.y);
    if (kept_water <= 0.0) {
        discard;
    }
    float dist = length(v_scene_pos);
    vec3 own = shade_water(spot, through, n);
#ifdef WATER_REFRACTION
    vec2 from = gl_FragCoord.xy;
    // What lies under it, bent by the waves' tilt: further the deeper it lies, never onto something before the water.
    if (abs(spot.face.y) > 0.5) {
        vec3 tilt = mat3(gbufferModelView) * (n - spot.face);
        vec2 shift = -tilt.xy * min(spot.under, 8.0) / max(dist, 1.0) * 0.08 * render_size().y;
        vec2 bent = clamp(gl_FragCoord.xy + shift, vec2(0.5), render_size() - 0.5);
        if (texelFetch(depthtex1, ivec2(bent), 0).r > gl_FragCoord.z) {
            from = bent;
        }
    }
    vec3 under = textureLod(colortex5, from / window_size(), 0.0).rgb;
    return vec4(clouds_over(air_over(own + under * through, dir, dist, 1.0), ivec2(gl_FragCoord.xy), dir, dist), 1.0) * kept_water;
#else
    float kept = dot(through, vec3(0.3, 0.4, 0.3));
    vec3 shown = own / max(1.0 - kept, 1e-3);
    return vec4(clouds_over(air_over(shown, dir, dist, 1.0), at, dir, dist), 1.0) * ((1.0 - kept) * kept_water);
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
#if defined PROGRAM_WATER || defined PROGRAM_HAND_WATER
    if (v_block == BLOCK_WATER) {
#if defined DISTANT_HORIZONS && defined PROGRAM_WATER
        // Over the last 16 blocks before the render distance, Distant Horizons' water takes over pixel by pixel.
        if (dh_water_takes(v_scene_pos, gl_FragCoord.xy, far)) {
            discard;
        }
#endif
        out_color = water_color();
        out_motion = motion_out();
        return;
    }
#endif
    vec3 albedo = srgb_to_linear(color.rgb);
    vec3 n = normalize(v_normal);
#if defined PROGRAM_PARTICLES || defined PROGRAM_WEATHER || defined PROGRAM_TEXTURED || defined PROGRAM_TEXTURED_LIT
    n = vec3(0.0, 1.0, 0.0); // flat sprites: lit as from above
#endif
#ifdef PROGRAM_HAND_WATER
    vec3 light = hand_light(n, light_levels(), 0.0);
#else
#if defined PROGRAM_WATER
    bool aboard = v_aboard > 0.5;
#else
    const bool aboard = false;
#endif
    vec3 light = forward_light(n, v_scene_pos, light_levels(), 1.0, aboard);
#endif
#if defined PROGRAM_WEATHER
    // Minecraft's rain is painted ink blue. A drop has no colour, it shows the light round it: silver threads, thinner
    // than the texture has them (snow is white already and stays as it is).
    float ink = smoothstep(0.1, 0.4, color.b - color.r);
    albedo = mix(albedo, vec3(0.62, 0.68, 0.74), ink);
    color.a *= mix(1.0, 0.5, ink);
#endif
#if defined PROGRAM_PARTICLES
    // Its splashes and drops of water are the same ink (a soul flame's blue has as much green in it, a portal's violet more
    // red than green).
    float ink = smoothstep(0.12, 0.35, color.b - color.r) * smoothstep(0.08, 0.25, color.b - color.g)
            * smoothstep(-0.02, 0.06, color.g - color.r);
    albedo = mix(albedo, vec3(0.62, 0.68, 0.74), ink);
    color.a *= mix(1.0, 0.7, ink);
    // Flames, lava drips, sparks, portal and glow particles come at full brightness: they glow.
    if (light_levels().x > 0.99) {
        light = max(light, vec3(4.0));
        // So far over white the grade takes the colour out of anything pale: a rocket's blue exhaust came out as a white
        // wall. Its colour is deepened first, by as much as it has.
        albedo *= albedo / max(max(albedo.r, max(albedo.g, albedo.b)), 1e-3);
    }
#endif
    vec3 dir = normalize(v_scene_pos);
    float dist = length(v_scene_pos);
#if defined PROGRAM_PARTICLES && defined VOLUME_CLOUDS
    color.a *= clouds_leave(ivec2(gl_FragCoord.xy), dir, dist);
#endif
    vec3 shown = air_over(albedo * light, dir, dist, 1.0);
    out_color = vec4(shown * color.a, color.a);
#if defined PROGRAM_WATER
    // Stained glass and ice mirror the sky, the more the flatter you look along them.
    vec3 pane = dot(n, dir) > 0.0 ? -n : n;
    float mirrors = fresnel_dielectric(max(-dot(pane, dir), 0.0), 1.5);
    vec3 r = reflect(dir, pane);
    float open = vanilla_sky_share(light_levels().y) * smoothstep(-0.1, 0.15, r.y);
    vec3 seen = light * 0.15;
    if (open > 0.0) {
        seen = mix(seen, mirrored_sky(r, v_scene_pos, 0.05), open);
    }
    out_color = vec4(mix(out_color.rgb, seen, mirrors), mix(color.a, 1.0, mirrors));
    out_color.rgb = clouds_over(out_color.rgb / out_color.a, ivec2(gl_FragCoord.xy), dir, dist) * out_color.a;
#endif
    out_motion = motion_out();
}

#elif defined LIT_LINES

/* RENDERTARGETS: 0,4 */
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

/* RENDERTARGETS: 4 */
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
