// What lies round a place by the land's heights and the shadow map (lib/surroundings.glsl has the grid this is for,
// program/surroundings.csh fills it).
// - The sky: the far heights are looked at in eight directions, out to some 28 blocks: how high the land, the trees and the
//   roofs stand there says how far down the sky reaches.
// - Sunlit things, where there is a shadow map: it is a picture of the world as the sun sees it, so it shows everything the
//   sun shines on and nothing else, and the shadow pass keeps the colour and the turn of those surfaces (shadowcolor1). It is
//   looked at in a fixed pattern of places round the cell, up to sunlit_reach blocks off across the light. What each surface
//   there sends towards the cell follows (reflective shadow maps: Dachsbacher and Stamminger, 2005; here for cells and not for
//   pixels, so there is time for enough looks that no noise is left). Nothing knows what stands between the two: that light
//   comes from a side is what keeps it out of a house (a wall's inner face looks away from the lawn outside), and
//   Minecraft's sky light keeps out the rest (lib/light.glsl).

// The top of the ground at a point (xz, scene space), over the camera, blended between the cells round it; -9999 where one
// isn't known.
float land_at(vec2 xz) {
    vec2 at = (vec2(cameraPositionInt.xz & 3) + cameraPositionFract.xz + xz) / 4.0 - 0.5;
    ivec2 base = ivec2(floor(at));
    vec2 f = at - vec2(base);
    base += cameraPositionInt.xz >> 2;
    vec4 h = vec4(height_in(base), height_in(base + ivec2(1, 0)), height_in(base + ivec2(0, 1)), height_in(base + ivec2(1, 1)));
    if (min(min(h.x, h.y), min(h.z, h.w)) < -4000.0) {
        return -9999.0;
    }
    return mix(mix(h.x, h.y, f.x), mix(h.z, h.w, f.x), f.y) - cameraPosition.y;
}

// The sky a place sees: xyz and w as cg_around_img's first part.
vec4 sky_seen(vec3 scene_pos) {
    const vec4 unknown = vec4(0.0, 0.0, 0.0, -1.0); // (without Distant Horizons the Bridge has no heights)
#if defined SUNLIGHT
    float over = land_at(scene_pos.xz) - scene_pos.y;
    if (over < -4000.0) {
        return unknown;
    }
    vec4 sum = vec4(0.0);
    for (int i = 0; i < 8; i++) {
        float a = TAU * (float(i) + 0.5) / 8.0;
        vec2 way = vec2(cos(a), sin(a));
        // The steepest line from here over what stands that way. (The heights are the highest of a few columns, so the
        // first block or two over a place may be its own grass.)
        float rise = 0.0;
        float d = 3.0;
        for (int k = 0; k < 5; k++) {
            float up = land_at(scene_pos.xz + way * d) - scene_pos.y - 1.0;
            rise = max(rise, up > -4000.0 ? up / d : 0.0);
            d *= 1.75;
        }
        // The sky over that line, in the first two bands of spherical harmonics.
        float s = rise / sqrt(1.0 + rise * rise);
        float e = atan(rise);
        sum += vec4(way * (0.25 * PI - 0.5 * e - 0.25 * sin(2.0 * e)), 0.5 - 0.5 * s * s, 1.0 - s).xzyw;
    }
    // Under a roof or a crown the sky comes in from the sides alone, flat.
    float roof = smoothstep(1.5, 5.0, over);
    return sum / 8.0 * vec4(1.0, 1.0 - 0.6 * roof, 1.0, 1.0 - 0.6 * roof);
#else
    return unknown;
#endif
}

#if defined SHADOW_MAP

uniform sampler2D shadowtex1;
uniform sampler2D shadowcolor1;

const int sunlit_looks = 128;
const float sunlit_reach = 12.0; // blocks

// light and from: as cg_around_img's other parts.
void gather_sunlit(vec3 scene_pos, out vec4 light, out vec4 from) {
    // All in the light's own space: x and y across it, z towards it.
    vec3 here = (shadowModelView * vec4(scene_pos, 1.0)).xyz;
    vec3 clip = (shadowProjection * vec4(here, 1.0)).xyz;
    vec2 across = vec2(shadowProjection[0][0], shadowProjection[1][1]);
    vec3 sum = vec3(0.0);
    vec3 way = vec3(0.0);
    for (int i = 0; i < sunlit_looks; i++) {
        // A spiral with as many looks near as far, each standing for the more ground the further out it is.
        float r = sunlit_reach * (float(i) + 0.5) / float(sunlit_looks);
        float a = TAU * GOLDEN * float(i);
        vec2 off = r * vec2(cos(a), sin(a));
        vec3 c = shadow_warp_clip(vec3(clip.xy + off * across, clip.z));
        ivec2 texel = ivec2((c.xy * 0.5 + 0.5) * float(shadowMapResolution));
        float depth = texelFetch(shadowtex1, texel, 0).r;
        // How much nearer the light than the cell what the sun hits there is (blocks).
        float z = ((depth * 2.0 - 1.0) / shadow_depth_scale - shadowProjection[3][2]) / shadowProjection[2][2];
        float over = z - here.z;
        vec4 surface = texelFetch(shadowcolor1, texel, 0);
        int turn = int(surface.a * 255.0 + 0.5);
        if (turn == 0 || abs(over) > 2.0 * sunlit_reach) {
            continue;
        }
        vec3 to = vec3(off, over);
        float sends = 0.15; // (a leaf sends light all round, and more of it into its own crown than out)
        if (turn != SENDS_ROUND) {
            // The matrix's columns are the world's axes in the light's space. The surface counts as lying half a block
            // deeper than it does, so ground gives a cell right on it as much as one a little over it.
            int axis = (turn - 1) >> 1;
            vec3 n = mat3(shadowModelView)[axis] * ((turn & 1) == 1 ? 1.0 : -1.0);
            to -= n * 0.6;
            sends = max(-dot(n, normalize(to)), 0.0);
            if (sends <= 0.0) {
                continue;
            }
        }
        // What of the sun on this look's share of the ground gets here.
        float ground = TAU * r * sunlit_reach / float(sunlit_looks);
        vec3 sent = srgb_to_linear(surface.rgb) * (sends * ground / (PI * (dot(to, to) + 1.0)));
        // Under water the light has gone down through it, and comes up through it again.
        float surface_depth = texelFetch(shadowtex0, texel, 0).r;
        if (surface_depth < depth) {
            vec4 tint = texelFetch(shadowcolor0, texel, 0);
            float under = (depth - surface_depth) * 2.0 / (shadow_depth_scale * -shadowProjection[2][2]);
            sent *= tint.a < 0.5 ? exp(-1.6 * (water_absorption_for(tint.rgb) + water_scatter) * under) * 0.5
                                 : srgb_to_linear(tint.rgb);
        }
        sum += sent;
        way += normalize(to) * luminance(sent);
    }
    vec3 sun = g_light_color.rgb * cloud_shadow(scene_pos);
    light = vec4(sum * sun, 1.0);
    from = vec4(transpose(mat3(shadowModelView)) * way * luminance(sum * sun) / max(luminance(sum), 1e-6), 1.0);
}
#endif

// The parts of the grid (cg_around_img) for a cell with this middle.
void look_round(vec3 middle, ivec3 moved, int was, out vec4 fresh[3]) {
    vec4 seen = sky_seen(middle);
    fresh = vec4[](seen.w < 0.0 ? seen : vec4(seen.xyz, max(seen.w, 0.01)), vec4(0.0), vec4(0.0));
#if defined SHADOW_MAP
    gather_sunlit(middle, fresh[1], fresh[2]);
#endif
}
