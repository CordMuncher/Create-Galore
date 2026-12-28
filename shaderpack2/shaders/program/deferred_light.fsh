// The lighting of everything in the G-buffer (and the sky behind it), into colortex0: the traced block light per
// pixel (or per block where a pixel has none), the bounce light, the sun through the shadow map, the sky, ambient
// occlusion, and the hot texels' own glow, mixed as lib/lighting.glsl says; then the highlights on top. Light that
// the world's programs already added to colortex0 (glowing eyes, the enchantment glint) stays on top. The clouds
// (program/clouds.csh) go over the sky, and over the terrain where they start before it.

#include "/lib/settings.glsl"
#include "/lib/gbuffer_read.glsl"
#include "/lib/foliage.glsl"
#include "/lib/lighting.glsl"
#include "/lib/eyes.glsl"
#include "/lib/surface_light.glsl"
#include "/lib/voxel_sample.glsl"
#include "/lib/shadow.glsl"
#include "/lib/sky.glsl"
#include "/lib/trace.glsl"
#include "/lib/hand_light.glsl"
#include "/lib/far_lights.glsl"
#include "/lib/far_slope.glsl"
#include "/lib/shore.glsl"

uniform sampler2D colortex0; // light added before this pass (see gbuffers.fsh, LIT_GLOW)
#ifdef SURFACE_REFLECTIONS
uniform sampler2D colortex10; // what shiny surfaces mirror (program/surface_reflect.csh)
#endif
#ifdef CAUSTICS
uniform sampler2D colortex9; // the waves' focus under water, a look per 2 x 2 pixels (program/caustics.csh)
#endif

#ifdef VOLUME_CLOUDS
layout(rgba16f) readonly uniform image2D cg_cloud_img; // see clouds.csh
#include "/lib/clouds.glsl"
#endif

#ifdef DISTANT_HORIZONS
uniform sampler2D dhDepthTex0;
uniform mat4 dhProjectionInverse;
#endif

#ifdef PIXEL_LIGHT
layout(rgba16f) readonly uniform image2D cg_plh_img; // see pixel_light_filter.csh
#endif

#if defined SUNLIGHT || defined WORLD_END
layout(rgba32f) uniform image2D cg_globals_img; // only g_hand_sun is written here
uniform float frameTime;
#ifdef SUNLIGHT
uniform ivec2 eyeBrightnessSmooth;
#endif
#endif

in vec2 v_uv;

/* RENDERTARGETS: 0,5 */
layout(location = 0) out vec4 out_color;
// The same lit scene, kept for the water to see through with its refraction (gbuffers_water can't read colortex0 while
// it draws into it).
layout(location = 1) out vec4 out_scene;

// Screen-space ambient occlusion: eight looks into the half sphere over a block's face, up to 0.6 of a block out; a
// surface is shaded by how far they land behind something. Only something near counts: a look that lands behind a
// surface far in front of it (the rim of a hole, seen from the side) says nothing about this point, and counting it made
// a hole's floor darken or not with the angle you looked from. Returns what multiplies the whole lit colour (linear).
// The eight are always the same and lie by the block's own face, not by the screen: no noise, so the shade in a corner
// stays on the corner however fast you move. (Turned at random each frame, it was the one thing in a dark cave that
// moved: a crawling dark fog wherever two blocks met.) Each counts softly, so no steps show between them.
float ssao(vec3 view, vec3 face, ivec2 texel) {
#ifdef SSAO
    const float radius = 0.6;
    // Where that is only a few pixels, it would shimmer: the blocks' own corner shading does there.
    float wide = radius * gbufferProjection[1][1] * 0.5 * render_size().y / max(-view.z, 0.05);
    float show = smoothstep(5.0, 12.0, wide);
    if (show <= 0.0) {
        return 1.0;
    }
    mat3 to_view = mat3(gbufferModelView);
    vec3 t, b;
    basis(face, t, b);
    t = to_view * t;
    b = to_view * b;
    vec3 n = to_view * face;
    float occluded = 0.0;
    for (int i = 0; i < 8; i++) {
        float a = (float(i) + 0.35) * (TAU * GOLDEN * 2.0);
        float r = sqrt((float(i) + 0.5) / 8.0);
        float h = sqrt(1.0 - r * r);
        vec3 dir = t * (cos(a) * r) + b * (sin(a) * r) + n * h;
        vec3 sp = view + dir * radius * mix(0.25, 1.0, fract(0.35 + float(i) * 0.37));
        vec4 clip = gbufferProjection * vec4(sp, 1.0);
        vec2 ndc = clip.xy / clip.w;
        vec2 pixel = (ndc * 0.5 + 0.5) * render_size() + vec2(cg_dlss_jitter_x, cg_dlss_jitter_y);
        if (any(lessThan(pixel, vec2(0.0))) || any(greaterThanEqual(pixel, render_size()))) {
            continue;
        }
        ivec2 at = ivec2(pixel);
        float d = texelFetch(depthtex0, at, 0).r;
        if (is_hand_depth(d)) {
            continue;
        }
        float in_front = pixel_to_view(at, d).z - sp.z;
        occluded += smoothstep(0.0, 0.16, in_front) * (1.0 - smoothstep(radius, radius * 1.5, in_front));
    }
    return 1.0 - show * occluded / 8.0;
#else
    return 1.0;
#endif
}

// The clouds over the sky a render pixel shows (cloud_far_sky away); those in front of a surface are laid over it in
// program/fog.fsh. A surface below the clouds seen from below them (or above them from above) has none in front of
// it.
vec3 with_clouds(vec3 color, ivec2 texel, float dist, float surface_y) {
#ifdef VOLUME_CLOUDS
    float bottom = cloud_bottom();
    float y0 = cameraPosition.y;
    if (!clouds_here() || (y0 < bottom && surface_y < bottom) || (y0 > bottom + cloud_depth && surface_y > bottom + cloud_depth)) {
        return color;
    }
    vec4 c = clouds_at(texel, dist).light;
    return color * c.a + c.rgb;
#else
    return color;
#endif
}

#if defined SUNLIGHT || defined WORLD_END
// How much of the sun reaches you, for the hand (lib/hand_light.glsl): nine looks through the shadow map in and
// around your upper body, past your own shadow, with the water and the clouds over you, eased over a quarter of a
// second. One pixel works it out for the frame.
void find_hand_sun() {
    vec3 l = g_light_dir.xyz;
    vec3 reach = vec3(0.0);
#if defined SUNLIGHT
    float open = float(eyeBrightnessSmooth.y) / 240.0;
    float gate = smoothstep(0.05, 0.3, open);
    float beyond = sun_beyond_map(open);
#else
    float gate = 1.0;
    float beyond = sun_beyond_map(1.0);
#endif
    if (gate > 0.0) {
        vec3 t, b;
        basis(l, t, b);
        float sea;
        g_in_hull = in_hull(vec3(0.0), sea) > 0.5;
        g_water_path = g_in_hull ? 0.0 : water_path(vox_pos(vec3(0.0)), l, 48);
        for (int i = 0; i < 9; i++) {
            // Across the light: the middle, four close by and four further out; the lower ones at chest height.
            float a = TAU * float(i) / 4.0 + (i > 4 ? TAU / 8.0 : 0.0);
            float away = i == 0 ? 0.0 : i > 4 ? 0.45 : 0.22;
            vec3 at = (t * cos(a) + b * sin(a)) * away - vec3(0.0, i > 4 ? 0.4 : 0.1, 0.0);
            reach += shadow_light(at, 2.0, 0.0, beyond, true);
        }
        g_water_path = -1.0;
        g_in_hull = false;
        reach *= gate / 9.0;
#if defined SUNLIGHT
        reach *= cloud_shadow(vec3(0.0));
#endif
    }
    vec3 was = imageLoad(cg_globals_img, ivec2(11, 0)).rgb;
    bool usable = all(greaterThanEqual(was, vec3(0.0))) && all(lessThanEqual(was, vec3(4.0)));
    vec3 now = usable ? mix(reach, was, exp(-frameTime / 0.25)) : reach;
    if (all(greaterThanEqual(now, vec3(0.0))) && all(lessThanEqual(now, vec3(4.0)))) {
        imageStore(cg_globals_img, ivec2(11, 0), vec4(now, 0.0));
    }
}
#endif

// Hot texels burn in a deeper version of their own colour: a torch's pale yellow flame orange, a soul flame cyan.
vec3 burning(vec3 color, float emission) {
    if (emission > 0.0) {
        float top = max(max3(color), 1e-4);
        vec3 deeper = pow(color / top, vec3(1.6)) * top;
        color = mix(color, deeper, smoothstep(0.0, 0.5, emission));
    }
    return color;
}

void main() {
    ivec2 texel = ivec2(gl_FragCoord.xy);
#if defined SUNLIGHT || defined WORLD_END
    if (texel == ivec2(0)) {
        find_hand_sun();
    }
#endif
    if (outside_render_area(gl_FragCoord.xy)) {
        out_color = vec4(0.0); out_scene = out_color;
        return;
    }
    float depth = texelFetch(depthtex0, texel, 0).r;
    vec3 view;
    bool lod = false;
    if (depth >= 1.0) {
#ifdef DISTANT_HORIZONS
        float dh_depth = texelFetch(dhDepthTex0, texel, 0).r;
        if (dh_depth < 1.0) {
            vec2 ndc = (vec2(texel) + 0.5 - vec2(cg_dlss_jitter_x, cg_dlss_jitter_y)) / render_size() * 2.0 - 1.0;
            vec4 v = dhProjectionInverse * vec4(ndc, dh_depth * 2.0 - 1.0, 1.0);
            view = v.xyz / v.w;
            lod = true;
        }
#endif
        if (!lod) {
            vec3 far_view = pixel_to_view(texel, 1.0);
            vec3 dir = normalize(mat3(gbufferModelViewInverse) * far_view);
            vec3 c = sky(dir, true);
#ifdef VOLUME_CLOUDS
            c = with_clouds(c, texel, cloud_far_sky, dir.y > 0.0 ? 1e6 : -1e6);
#endif
            out_color = vec4(c + texelFetch(colortex0, texel, 0).rgb, 1.0); out_scene = out_color;
            return;
        }
    } else {
        view = pixel_to_view(texel, depth);
    }

    Surface s = read_surface(texel);
#if DEBUG_VIEW == 0
    if (s.material == MAT_HAND && !lod) {
        // What you hold: soft light from all round, nothing cast on it (lib/hand_light.glsl).
        vec3 lit = burning(s.albedo * (1.0 - 0.25 * s.metal), s.emission)
                * hand_light(s.normal, vec2(s.block, s.sky), s.emission);
        out_color = vec4(lit + texelFetch(colortex0, texel, 0).rgb, 1.0);
        out_scene = out_color;
        return;
    }
#endif
    vec3 scene = view_to_scene_pos(view);
    vec3 v = normalize(-scene);
    vec3 n = s.normal;
#if defined SUNLIGHT
    if (!lod && (s.material == MAT_BLOCK || s.material == MAT_SNOW)) {
        n = far_slope(scene, n);
    }
#endif
    vec3 p = vox_pos(scene);
    // How far the relief leans away from the face (plants carry their mass's normal instead, see program/gbuffers.fsh).
    bool relief = has_relief(s.material);
    vec3 lean = relief ? s.normal - s.face : vec3(0.0);
    // The light round a block is read a little to the side its relief leans to, so in a room it is the window and the
    // lamp that model a wall's bricks.
    vec3 in_front = p + s.face * 0.5 + lean;
#if defined SUNLIGHT
    if (s.material == MAT_BLOCK && !lod && s.sky > 0.3) {
        shore_wet(scene, s.face, s.albedo, s.smoothness); // the line the waves leave on the sand (lib/shore.glsl)
    }
#endif
    float fade = lod ? 0.0 : box_fade(in_front);

    // Block light: the traced light of this pixel, or of its block (not read where the pixel's own replaces it).
#ifdef PIXEL_LIGHT
    ivec2 now = texel + ivec2((frameCounter & 1) * int(viewWidth), 0);
    vec4 traced = imageLoad(cg_plh_img, now);
    bool own_light = traced.a > 0.5 && !lod;
#else
    bool own_light = false;
#endif
    bool needs_block = !own_light || DEBUG_VIEW != 0;
    vec4 per_block = fade > 0.0 && needs_block ? sample_block_table(cg_blk_tex, in_front) : vec4(0.0);
    vec3 block = per_block.rgb;
    float confidence = per_block.a;
    vec3 highlight = vec3(0.0);
#ifdef PIXEL_LIGHT
    if (own_light) {
        block = traced.rgb;
        confidence = 1.0;
        vec4 shine = imageLoad(cg_plh_img, now + ivec2(0, imageSize(cg_plh_img).y / 3));
        highlight = shine.rgb * 4.0;
        if (relief) {
            // That is the light on the block's flat face: the relief, each pixel's own, is put on here.
            float on = lamp_on_relief(s.normal, s.face, vec2((traced.a - 2.0) * 4.0, shine.a));
            block = compress_light(expand_light(block) * on);
        }
    }
#endif
    vec3 vanilla_block = vanilla_block_light(s.block);
    LightParts parts;
    parts.block = mix(vanilla_block, block * 4.0, fade * confidence);
    if (!lod && s.block > 0.0) {
        // A ship's own lamps aren't in the block copy, so by that alone a boat lies dark under its lantern. Minecraft's
        // level on its blocks knows them, and on who stands there and the machines there too (one that turns in the world
        // has its block in the copy).
        float aboard = s.aboard ? 1.0 : 0.0;
        if (s.material == MAT_ENTITY || (s.material == MAT_MACHINE && (vox_word(ivec3(floor(p - s.face * 0.3))) & VOX_ENTRY) == 0u)) {
            aboard = on_board(scene);
        }
        parts.block = max(parts.block, vanilla_block * (aboard * aboard_share));
    }
    parts.block *= lit_room(length(scene), vec2(s.block, s.sky), g_night);
    if (s.emission > 0.0) {
        parts.block = max(parts.block, vanilla_block); // a lamp is never darker than Minecraft says on its own face
    }

    // Inside a ship's hull it is dry (lib/movers.glsl), whatever the block copy and the shadow map have there. What light
    // the sky and the world send in is taken from just over the sea.
    float sea = 0.0;
    float dry = lod ? 0.0 : in_hull(scene + s.face * 0.3, sea);
    bool aboard = dry > 0.5;
    float lifted = dry * max(sea + 0.6 - scene.y, 0.0);

    // Sky and bounce light.
    vec4 gi = fade > 0.0 ? sample_block_table(cg_gi_tex, in_front + vec3(0.0, lifted, 0.0)) : vec4(0.0);
    if (relief) {
        // And what leans up takes more of the sky than what leans down, in the shade too.
        float turned = luminance(sky_light_on(normalize(s.face + 1.4 * lean))) / max(luminance(sky_light_on(s.face)), 1e-5);
        gi.rgb *= clamp(turned, 0.6, 1.6);
    }
    float sky_level = s.sky;
    // Under water, both come down through the water above (about straight up, a fifth longer as the sky's light
    // comes from all over it), which soaks up red first: deep floors go blue-green and dim, not lit by bounce light
    // that never passed the water. Minecraft's own sky light already drops a step a block in water, without colour:
    // it is taken as it is at the surface instead, here and for the sun (which went dark 13 blocks down before).
    // With the light high, one walk serves both: along the light to the surface, which lies as deep straight up
    // (the floor's sky light can do with that; its sun light below needs the walk itself).
    vec3 l = g_light_dir.xyz;
    float light_water = -2.0; // not walked
    float water_above = 0.0;
    if (!lod) {
        if (l.y > 0.5) {
            light_water = water_path(p + s.face * 0.05, l, 48);
        }
        water_above = light_water >= 0.0 ? light_water * l.y : water_path(p + s.face * 0.05, vec3(0.0, 1.0, 0.0), 48);
        water_above *= 1.0 - dry;
        light_water = aboard ? 0.0 : light_water;
    }
    vec3 through_above = vec3(1.0);
    if (water_above > 0.0) {
        through_above = exp(-water_extinction * water_above * 1.2);
        sky_level = min(sky_level + water_above / 15.0, 1.0);
        gi.rgb *= through_above;
    }
    // (Leaves and grass are thin: whichever way one faces, about half of what lights it is the sky's light through it.)
    bool thin = s.material == MAT_PLANT || s.material == MAT_LEAVES || (lod && s.subsurface > 0.0);
    vec3 sky_here = thin ? mix(sky_light_on(n), g_sky_side.rgb, 0.5) : sky_light_on(n);
    vec3 open_sky = sky_here * vanilla_sky_share(sky_level) * through_above;
#ifdef GI
    // Bounce light, never below two thirds of the open sky's, so shade stays a place you can see into (a mob's never
    // below all of it: it isn't in the voxel copy, so the nook it stands in shouldn't turn it into a silhouette).
    // Indoors the floor sinks: there the window is the light, and the corners have what the floor and walls send them.
    // A room under a glass roof has Minecraft's full sky light in every corner: there the bounce light knows better how
    // little of the sky gets in, and the floor sinks with it, or the room would be lit as flat as a yard.
    float gets_in = smoothstep(0.15, 0.5, luminance(gi.rgb) * GI_STRENGTH / max(luminance(open_sky), 1e-5));
    float gi_floor = s.material == MAT_ENTITY ? 1.0
            : 0.66 * mix(0.3, 1.0, smoothstep(0.55, 0.9, sky_level)) * mix(0.55, 1.0, gets_in);
    float shut_in = s.material == MAT_ENTITY ? 0.0 : (1.0 - gets_in) * fade * gi.a * (1.0 - g_night);
    float glass_room = smoothstep(0.86, 0.95, sky_level) * shut_in;
    parts.sky = mix(open_sky, max(gi.rgb * GI_STRENGTH, gi_floor * open_sky), fade * gi.a);
    // And the patch of sun on its floor should be the brightest thing in a room, so what fills the shade there holds back.
    parts.sky *= 1.0 - 0.35 * shut_in * smoothstep(0.5, 0.75, sky_level);
#else
    float glass_room = 0.0;
    parts.sky = open_sky;
#endif
#if defined SUNLIGHT
    // Daylight that has come in through a window or a door has been round the room before it gets here, off planks, bricks
    // and earth: the further in, the more of the sky's blue it has left there. So the shade is blue out of doors and warm
    // indoors.
    float inside = max(1.0 - smoothstep(0.4, 0.9, sky_level), 0.8 * glass_room) * (1.0 - g_night) * step(water_above, 0.0);
    // And a brick in blue shade is still a brick: on red and brown things the blue holds back, else they turn to mauve.
    // Greens take all of it, that is what makes a meadow's shade cool.
    float red = clamp((s.albedo.r - max(s.albedo.g, s.albedo.b)) / max(s.albedo.r, 1e-3) * 2.0, 0.0, 1.0);
    float warm = max(0.7 * inside, 0.45 * red * (1.0 - g_night));
    parts.sky = mix(parts.sky, luminance(parts.sky) * vec3(1.18, 0.99, 0.78), warm);
#endif
    parts.minimum = minimum_light(s.sky, length(scene)) + night_vision_light();

    // The sun (or the moon).
    vec3 sun = vec3(0.0);
    vec3 sun_reach = vec3(0.0);
#if defined SUNLIGHT || defined WORLD_END
    float facing = sun_facing(n, l);
    if (thin) {
        // Its normal is its mass's (a crown, a meadow: program/gbuffers.vsh), which the light wraps round softly.
        facing = mix(facing, 1.0, 0.15);
    } else if (s.material == MAT_SNOW) {
        facing = mix(facing, sqrt(facing), 0.5); // light goes round in snow: its hollows stay bright
    } else if (s.material == MAT_ENTITY) {
        facing = 0.25 + 0.75 * max(dot(n, l), 0.0); // mobs: the light wraps further, so they never turn flat black
    }
#if defined SUNLIGHT
    float sky_gate = smoothstep(0.05, 0.3, sky_level);
#else
    float sky_gate = 1.0; // the End has no sky light: its light reaches wherever the shadow map lets it
#endif
    if (facing > 0.0 && sky_gate > 0.0 && !lod) {
        // Plants get a little softer edge. Leaves let the light through the outside of their
        // clump, and grass doesn't shade itself.
        float radius = (thin ? 2.0 : 1.5) * SHADOW_SOFTNESS;
        float ignore = s.material == MAT_LEAVES ? 1.0 : s.material == MAT_PLANT ? 0.5 : 0.0;
        // Under water, the light's way down through it comes from the block copy (lib/shadow.glsl).
        g_water_path = light_water > -2.0 ? light_water : water_path(p + s.face * 0.05, l, 48);
#ifdef CAUSTICS
        if (g_water_path > 0.0) {
            // The waves' focus, worked out once per 2 x 2 pixels (program/caustics.csh), blended.
            vec2 half_size = vec2((ivec2(render_size()) + 1) / 2);
            vec2 at = clamp(vec2(texel) * 0.5 + 0.5, vec2(0.5), half_size - 0.5);
            g_caustic = textureLod(colortex9, at / window_size(), 0.0).r;
        }
#endif
        g_in_hull = aboard;
        sun_reach = shadow_light(shadow_offset_point(scene, s.face, l), radius, ignore, sun_beyond_map(sky_level))
                * sky_gate;
        if (max3(sun_reach) > 0.0) { // the clouds only matter where the ground lets the sun through
            sun_reach *= cloud_shadow(scene);
        }
        g_water_path = -1.0;
        g_caustic = -1.0;
        g_in_hull = false;
        sun = g_light_color.rgb * facing * shadow_edge(sun_reach);
    } else if (lod) {
        sun_reach = vec3(sun_beyond_map(s.sky) * far_sun(scene).x * cloud_shadow(scene));
        sun = g_light_color.rgb * facing * sun_reach;
    }
#endif
    parts.sun = sun;

    // Shade: the corners' shading and the face's turn, inside the mix. The screen's ambient occlusion darkens the
    // whole lit colour afterwards (not mobs, which it would outline, and not plants: it draws a line round every leaf that
    // sticks out, and how deep in its crown a leaf sits is known already, program/gbuffers.fsh).
    float ao = mix(1.0, s.ao, AO_STRENGTH);
    float screen_ao = 1.0;
    if (s.material != MAT_ENTITY && !thin && !lod) {
        screen_ao = mix(1.0, ssao(view, s.face, texel), AO_STRENGTH);
    }
    parts.shade = ao * side_shade(n);
    parts.glow = s.emission * 4.0;

    vec3 light = mix_light(parts);
    // Detail lives in the light (ART.md, rule 4): where only the sky and the bounce light reach, a texture's light and
    // dark come closer together, so the shade reads as broad quiet masses and the sunlit side as the drawn one.
    float soft_light = luminance(parts.sky) * pow(parts.shade, 2.2) + 0.004;
    float quiet = soft_light / (luminance(light) + 0.004);
    vec3 paint = s.albedo * pow(s.drawing, -0.35 * clamp(quiet, 0.0, 1.0));
    if (s.material == MAT_LEAVES) {
        // Blossom in the shade: pink under blue light comes out violet, so there its own colour is held back and it stays
        // blossom. In the sun it keeps all of it.
        float pink = smoothstep(0.02, 0.1, paint.b - paint.g) * smoothstep(0.35, 0.9, quiet);
        paint = mix(paint, luminance(paint) * vec3(1.08, 1.0, 0.9), 0.5 * pink);
    }
    vec3 diffuse_color = burning(paint * paint_share(s, v), s.emission);
    vec3 color = lit_color(parts, diffuse_color, night_strength(s.sky, parts.sky), s.block);
#if defined SUNLIGHT
    if (thin) {
        color += g_light_color.rgb * shadow_edge(sun_reach) * leaf_glow(s.albedo, v, l) * s.subsurface;
    }
#endif

    // Highlights: every nearby light's, and the sun's; and what the surface mirrors. Their strength follows how smooth it
    // is: rough blocks (sand, dirt, stone) keep only a faint sheen, so a lamp's reflection doesn't slide over them as
    // you move; polished blocks, metal and wet ground keep theirs, metal in its own colour.
    vec3 tint = mix(vec3(1.0), s.albedo, s.metal);
    float sheen = s.smoothness * mix(0.15, 1.0, smoothstep(0.15, 0.4, s.smoothness));
    vec3 lamps_shine = highlight * tint * sheen * (1.0 + 5.0 * s.metal);
    color += lamps_shine / (1.0 + 0.3 * max3(lamps_shine));
#if defined SUNLIGHT || defined WORLD_END
    if (!lod && max3(sun_reach) > 0.0 && s.smoothness > 0.2) {
        color += g_light_color.rgb * sun_reach * tint * highlight_of(s, v, l);
    }
    if (s.material == MAT_SNOW && max3(sun_reach) > 0.0) {
        color += g_light_color.rgb * sun_reach * snow_sparkle(scene, s.face, v, l);
    }
#endif
#ifdef SURFACE_REFLECTIONS
    if (!lod) {
        color += texelFetch(colortex10, texel, 0).rgb * mix(1.0, ao, 0.5);
    }
#endif
    color *= screen_ao;

#if DEBUG_VIEW == 1
    color = s.albedo;
#elif DEBUG_VIEW == 2
    color = srgb_to_linear(n * 0.5 + 0.5);
#elif DEBUG_VIEW == 3
    color = sun_reach;
#elif DEBUG_VIEW == 4
    color = per_block.rgb * 4.0 * fade;
#elif DEBUG_VIEW == 5
    color = block * 4.0;
#elif DEBUG_VIEW == 6
    color = gi.rgb * fade;
#elif DEBUG_VIEW == 7
    // Lit by the face the ray went in by, so part blocks show their real shape.
    Hit h = trace_ray(vox_pos(vec3(0.0)), -v, 128.0, 128);
    color = h.hit ? vox_color(h.block).rgb * (0.55 + 0.45 * abs(dot(h.normal, vec3(0.3, 0.9, 0.5)))) : vec3(0.0, 0.0, 0.2);
#elif DEBUG_VIEW == 8
    color = vec3(ao * screen_ao);
#elif DEBUG_VIEW == 9
    {
        // In strips from the left: the lit picture (a fifth), then the block light used, the per-block table, the
        // traced per-pixel light (blue where there is none), the bounce light, and flags (red: traced light there;
        // green: the trace starts inside a full block; blue: inside the voxel box).
        float sx = gl_FragCoord.x / render_size().x;
        if (sx < 0.2) {
        } else if (sx < 0.35) {
            color = block * 4.0;
        } else if (sx < 0.5) {
            color = per_block.rgb * 4.0 * fade;
        } else if (sx < 0.65) {
#ifdef PIXEL_LIGHT
            color = traced.a > 0.5 ? traced.rgb * 4.0 : vec3(0.0, 0.0, 1.0);
#endif
        } else if (sx < 0.8) {
            color = gi.rgb * fade;
        } else {
            vec3 dp = vox_pos(scene) + s.face * 0.04;
#ifdef PIXEL_LIGHT
            float valid = traced.a > 0.5 ? 1.0 : 0.0;
#else
            float valid = 0.0;
#endif
            color = vec3(valid * 0.5, start_inside(dp) ? 1.0 : 0.0, float(vox_level(dp) + 1));
        }
    }
#endif
    color += texelFetch(colortex0, texel, 0).rgb;
    // The clouds in front of a surface (seen from above them, or round a mountain in them) come later, over the water
    // and glass in front of it too (program/fog.fsh).
    out_color = vec4(color, 1.0);
    out_scene = vec4(color, s.material == MAT_ENTITY ? SCENE_ENTITY : 1.0);
}
