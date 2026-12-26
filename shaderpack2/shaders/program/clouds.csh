// The clouds (lib/clouds.glsl), one look for every render pixel, every frame, from scratch: no turns taken between
// pixels, no noise in where a look starts, and nothing kept from the last frame, so nothing crawls, trails or has to
// settle. That is affordable because the clouds are stored as distances: a look strides through clear air as far as
// the nearest cloud is away, lands on its surface, and goes on in steps that grow with the depth.
// - Inside a cloud the thickness between two steps is taken as a straight line, and the surface as where the distance
//   goes through 0, so the picture doesn't show where the steps fell.
// - The light is worked out at each step that shows: what is near towards the light every time, what is further off
//   and how open it is to the sky every 14 blocks (light_far).
// - A look that skims a long way along a cloud lengthens its stride (CLOUD_STEPS), so it always gets to its end. Where
//   a stride comes down deep under a surface it goes back to the surface first: a cloud is whole from every look.
// Then, a share each frame: the clouds' shadow map, and the sky as water mirrors it (lib/sky_mirror.glsl).
#include "/lib/settings.glsl"
#include "/lib/gbuffer_read.glsl"

layout(local_size_x = 8, local_size_y = 8) in;
const vec2 workGroupsRender = vec2(1.0, 1.0);

layout(rgba16f) uniform image2D cg_cloud_img;
layout(rgba16f) writeonly uniform image2D cg_sky_img; // the clouds' shadow map and the sky mirror go in it

#include "/lib/clouds.glsl"
#include "/lib/sky_mirror.glsl"

#ifdef DISTANT_HORIZONS
uniform sampler2D dhDepthTex0;
uniform mat4 dhProjectionInverse;
#endif

shared float s_mid[64];

// One texel of the clouds' shadow map (cloud_shadow in lib/sky.glsl): what gets through the clouds along the line
// towards the light from the floor of the layer under the texel's middle, from four heights on it to the top.
void shadow_texel(ivec2 cell) {
    vec4 through = vec4(1.0);
#ifdef CLOUD_SHADOWS
    vec2 shift = cloud_shadow_shift();
    float bottom = cloud_bottom();
    vec2 rel = cloud_shadow_middle(cell);
    const int looks = 4;
    const float dy = cloud_depth / 4.0 / float(looks);
    CloudMap map = cloud_map(rel + shift * (0.3 * cloud_depth));
    // How near the line comes to a cloud, or how deep it goes in, is how dark it is: an edge as soft as a broad brush's,
    // some 50 blocks wide, that nothing on the land gives away as a map of texels.
    float nearest = 1e6;
    for (int q = 3; q >= 0; q--) {
        for (int i = looks - 1; i >= 0; i--) {
            float up = (float(q * looks + i) + 0.5) * dy;
            nearest = min(nearest, cloud_distance_like(rel + shift * up, bottom + up, map, true));
        }
        through[q] = 1.0 - (1.0 - mix(0.1, 0.01, map.deck)) * smoothstep(26.0, -24.0, nearest);
    }
#endif
    imageStore(cg_sky_img, cloud_shadow_slot(cell), through);
}

// How far the look through a render pixel goes before a surface stops it (cloud_far_sky for the sky and the hand).
float surface_distance(ivec2 texel) {
    float depth = texelFetch(depthtex0, texel, 0).r;
    if (depth >= 1.0) {
#ifdef DISTANT_HORIZONS
        float dh_depth = texelFetch(dhDepthTex0, texel, 0).r;
        if (dh_depth < 1.0) {
            vec2 ndc = (vec2(texel) + 0.5 - vec2(cg_dlss_jitter_x, cg_dlss_jitter_y)) / render_size() * 2.0 - 1.0;
            vec4 v = dhProjectionInverse * vec4(ndc, dh_depth * 2.0 - 1.0, 1.0);
            return length(v.xyz / v.w);
        }
#endif
        return cloud_far_sky;
    }
    return is_hand_depth(depth) ? cloud_far_sky : length(pixel_to_view(texel, depth));
}

struct March {
    vec4 light; // rgb the light, a what gets through
    float mid;  // where most of it is
};

// What the light at a point in a cloud needs to know of its look.
struct Look {
    vec3 from;
    vec3 dir;
    float y0;
    float pixel;     // the angle it stands for (radians)
    vec3 l;          // towards the light
    vec3 sun;        // its light, as this look sees a lit side
    float cos_theta; // between the look and the light
    vec3 shade;      // the hour's shade
    vec3 below;      // what comes back up from the ground
    vec3 air;        // the sky's colour behind it
};

// Whether a place is in the lower half of a closed sheet, where the sun and the open sky have no way in.
bool cloud_buried(float z, CloudMap map) {
    return map.deck > 0.95 && z < 0.45 * map.tall;
}

// What of a place's light changes slowly: how much cloud there is towards the light from 40 blocks on (x), and how
// open it is to the sky (y).
vec2 light_far(Look k, float t, CloudMap map) {
    vec2 rel = k.from.xz + k.dir.xz * t;
    float y = k.y0 + k.dir.y * t;
    if (cloud_buried(y - map.base, map)) {
        return vec2(140.0, 0.2);
    }
    float d3 = cloud_distance_like(rel + k.l.xz * 60.0, y + k.l.y * 60.0, map, true);
    float d4 = cloud_distance_like(rel + k.l.xz * 130.0, y + k.l.y * 130.0, map, true);
    float over = cloud_distance_like(rel, y + 34.0, map, true);
    return vec2(clamp(-d3 / 25.0, 0.0, 1.0) * 50.0 + clamp(-d4 / 40.0, 0.0, 1.0) * 90.0, clamp(0.5 + 0.5 * over / 34.0, 0.0, 1.0));
}

// The light a cloud sends to the eye from t blocks along a look, d from its surface.
vec3 light_at(Look k, float t, float d, CloudMap map, vec2 far) {
    vec2 rel = k.from.xz + k.dir.xz * t;
    float y = k.y0 + k.dir.y * t;
    float z = y - map.base;
    vec3 l = k.l;
    float quiet = 1.0 - smoothstep(700.0, 3000.0, t);
    // Near by the heaps of a few blocks have a lit side and a shaded one of their own; further off they are too small to
    // see and only the big shapes do.
    float near = 1.0 - smoothstep(400.0, 1600.0, t);
    float arm = mix(9.0, 4.0, near);
    float blur = max(2.0 * t * k.pixel, mix(7.0, 0.6, near));
    float d1 = d;
    float d2 = d;
    float worn = cloud_worn(rel, y, z, blur, quiet);
    float brushed = 1.0 + 0.75 * (g_cloud_soft - 0.5);
    float crease = g_cloud_crease;
    float open = far.y; // how much of the sky it sees
    if (!cloud_buried(z, map)) {
        d2 = cloud_distance(rel + l.xz * 26.0, y + l.y * 26.0, map);
        // What the small heaps on it add, from the noise alone: the stored distances come in steps of half a block,
        // which would show as rings over so short a way.
        float field = d - worn;
        d1 = field + (d2 - field) * arm / 26.0 + cloud_worn(rel + l.xz * arm, y + l.y * arm, z + l.y * arm, blur, quiet);
        if (near > 0.0) {
            float up = cloud_worn(rel, y + 5.0, z + 5.0, blur, quiet);
            open += near * clamp(0.6 * (up - worn) / 5.0, -0.45, 0.45);
        }
    }
    float tau = cloud_dim * (clamp(-d1 / 3.0, 0.0, 1.0) * 18.0 + clamp(-d2 / 12.0, 0.0, 1.0) * 24.0 + far.x);
    // Shade is never one flat tone: it goes a little lighter and darker, as if laid on with a broad brush (brushed), and
    // the creases between the heaps are deeper and their crowns lighter, in the sun and out of it.
    brushed *= 1.0 - 0.3 * crease;
    // Seen from above, a closed sheet has valleys: they lie in the shade of what stands round them.
    float crest = mix(1.0, smoothstep(-38.0, 26.0, z - map.tall) * 0.68 + 0.38, map.deck);
    float facing = smoothstep(-0.2, 1.25, mix(0.55, 0.7, near) * (d1 - d) / arm + mix(0.45, 0.3, near) * (d2 - d) / 26.0) * (1.0 - 0.35 * max(crease, 0.0));
    vec3 c = k.sun * cloud_key(tau, k.cos_theta) * mix(0.42, 1.0, facing) * crest + k.shade * (mix(0.62, 1.18, open) * brushed)
            + k.below * (1.0 - 0.75 * map.deck) * exp(-max(z, 0.0) * 0.02);
    if (map.deck > 0.0) {
        // Under a closed sky: what hangs low is dark, the hollows between are lighter, and where the sheet is thin the
        // day comes through.
        float under = (1.0 - smoothstep(25.0, 90.0, z)) * map.deck;
        float lift = smoothstep(-24.0, 24.0, z);
        // A storm's is a dark slate.
        vec3 dark = mix(vec3(1.0), vec3(0.26, 0.3, 0.37), map.shade);
        vec3 day = (k.shade * 0.45 + k.sun * 0.06) * map.rift * (1.0 - 0.65 * map.shade);
        c = mix(c, (c * mix(0.62, 1.25, lift) * dark + day * lift), under);
    }
    float far_off = t * length(k.dir.xz);
    float haze = 1.0 - exp(-far_off / 2600.0) * (1.0 - smoothstep(0.45, 0.8, far_off / cloud_reach));
    return mix(c, k.air, haze);
}

March march(vec3 from, vec3 dir, float limit, float pixel) {
    March m;
    m.light = vec4(0.0, 0.0, 0.0, 1.0);
    m.mid = 4000.0;
    if (!clouds_here()) {
        return m;
    }
    float y0 = cameraPosition.y + from.y;
    float bottom = cloud_bottom();
    float top = bottom + cloud_depth;
    float t0 = 0.0;
    float t1 = 1e9;
    if (abs(dir.y) > 1e-5) {
        float ta = (bottom - y0) / dir.y;
        float tb = (top - y0) / dir.y;
        t0 = max(min(ta, tb), 0.0);
        t1 = max(ta, tb);
    } else if (y0 < bottom || y0 > top) {
        return m;
    }
    float flat_len = length(dir.xz);
    t1 = min(t1, cloud_reach / max(flat_len, 1e-4));
    m.mid = t1 > t0 ? min(0.5 * (t0 + t1), 4000.0) : m.mid;
    t1 = min(t1, limit);
    if (t1 <= t0) {
        return m;
    }

    Look k;
    k.from = from;
    k.dir = dir;
    k.y0 = y0;
    k.pixel = pixel;
    k.l = g_cloud_light.w > 0.5 ? g_sun_dir.xyz : g_moon_dir.xyz;
    k.sun = g_cloud_light.rgb;
    k.cos_theta = dot(dir, k.l);
    k.shade = cloud_sky_light();
    k.below = g_cloud_light.rgb * max(k.l.y, 0.0) * vec3(0.055, 0.055, 0.045);
    vec3 level = normalize(vec3(dir.x, max(dir.y, 0.02), dir.z));
    k.air = sky_look(sky_air_seen(level), level);

    float through = 1.0;
    vec3 light = vec3(0.0);
    float covered = 0.0; // how much of what is behind they hide
    float mid_sum = 0.0;
    float t = t0;
    // The last look taken: where, how far from the surface, how thick the cloud there.
    float t_was = t;
    float d_was = 0.0;
    float thick_was = 0.0;
    bool inside = false;
    vec2 far = vec2(0.0);   // the slow part of the light, and where it was looked up
    float far_at = -1e6;
    vec3 seen = vec3(0.0);  // the light last worked out
    int skims = 0;          // for how many steps it has been skimming along a cloud
    bool back = false;      // whether it went back for a closer look at a surface
    for (int i = 0; i < 128 && t < t1 && through > 0.03; i++) {
        vec2 rel = from.xz + dir.xz * t;
        CloudMap map = cloud_map(rel);
        map.level -= 0.3 * smoothstep(1500.0, 5000.0, t);
        float y = y0 + dir.y * t;
        float cover = t * pixel; // what the pixel covers there (blocks)
        float fine = 84.0 / float(CLOUD_STEPS) + 0.5 * cover; // the shortest stride inside
        float d = cloud_distance(rel, y, map);
        // Far off the clouds are broad, quiet shapes.
        float quiet = 1.0 - smoothstep(700.0, 3000.0, t);
        float reach = (cloud_bumps + cloud_heaps + cloud_fine) * quiet * (1.0 - smoothstep(12.0, 40.0, cover * 2.0));
        if (d < reach && d > -cloud_edge - reach) {
            d += cloud_worn(rel, y, y - map.base, cover * 2.0, quiet);
        }
        float free = d >= reach ? d - 0.7 * reach : d; // how far it can go without missing a heap
        float a = t_was;
        float b = t;
        float thick = 0.0;
        if (d > 0.0) {
            if (!inside) {
                t_was = t;
                d_was = d;
                // The stored clouds know nothing of a closed sheet that starts further on.
                if (free > 60.0 && (cloud_sheet_at(rel + dir.xz * free) || cloud_sheet_at(rel + dir.xz * 0.5 * free))) {
                    free = 60.0;
                }
                // Where a sheet thins out it can be nearer than it looks.
                float sure = map.deck > 0.0 && map.deck < 1.0 ? 0.6 : free > 12.0 ? 1.0 : 0.7;
                // A look that skims along a cloud for long lengthens its stride, so it gets to its end.
                skims = free > 40.0 ? 0 : skims + 1;
                back = back && free < 12.0;
                t += back ? max(free * sure, 0.9 * fine)
                        : max(free * sure, max(2.5, 0.006 * t)) * (1.0 + 0.06 * float(max(skims - CLOUD_STEPS / 2, 0)));
                continue;
            }
            // Out the far side: up to where the surface was crossed.
            b = a + (t - a) * d_was / (d_was - d);
            inside = false;
        } else {
            if (!inside) {
                // In: from where the surface was crossed.
                a = d_was > 0.0 ? a + (t - a) * d_was / (d_was - d) : t;
                // A long stride may have come down well under the surface: back to about there, for a closer look. Two
                // pixels side by side would find it at different depths otherwise, and the cloud break up into dots. (Close
                // by always once, or the light on its walls shows where the strides fell.)
                if (t - a > (t < 600.0 && !back ? 0.8 : fine)) {
                    t = a;
                    skims = 0;
                    back = true;
                    continue;
                }
                inside = true;
                thick_was = 0.0;
            }
            thick = cloud_thick(d);
        }
        if (b > a) {
            float middle = 0.5 * (a + b);
            float taken = through * (1.0 - exp(-0.5 * (thick_was + thick) * cloud_extinction * (b - a)));
            // The light, wherever enough of the cloud shows to tell.
            if (taken > 0.015 || far_at < 0.0) {
                if (abs(middle - far_at) > 14.0) {
                    far = light_far(k, middle, map);
                    far_at = middle;
                }
                // Just inside where the stretch begins, so what shows is the surface, whatever the stretch's length.
                float in_by = min(1.5, 0.5 * (b - a));
                seen = light_at(k, a + in_by, mix(min(d_was, 0.0), min(d, 0.0), in_by / (b - a)), map, far);
            }
            // Fading out at the end of their reach as a whole, not getting thinner: a look still ends at their surface.
            float shown = taken * (1.0 - smoothstep(0.7 * cloud_reach, cloud_reach, middle * flat_len));
            light += seen * shown;
            mid_sum += middle * shown;
            covered += shown;
            through -= taken;
        }
        t_was = t;
        d_was = d;
        thick_was = thick;
        t += clamp(abs(d) * 0.8, fine, 24.0);
    }
    if (covered > 1e-4) {
        m.mid = mid_sum / covered;
    }
    if (through < 0.03) {
        // What was left of it is taken as more of the same.
        light /= 1.0 - through;
        covered /= 1.0 - through;
    }
    m.light = vec4(light, 1.0 - covered);
    return m;
}

void main() {
    ivec2 p = ivec2(gl_GlobalInvocationID.xy);
    cloud_begin();
#ifdef CLOUD_SHADOWS
    if (clouds_here()) {
        ivec2 low = cloud_shadow_low();
        ivec2 last_low = cloud_shadow_low(previousCameraPositionInt, previousCameraPositionFract);
        bool jumped = any(greaterThan(abs(low - last_low), ivec2(4))) || frameCounter < 4;
        uint count = jumped ? 65536u : 16384u;
        ivec2 turn = ivec2(frameCounter & 1, (frameCounter >> 1) & 1);
        uint invocations = gl_NumWorkGroups.x * gl_NumWorkGroups.y * 64u;
        uint index = (gl_WorkGroupID.y * gl_NumWorkGroups.x + gl_WorkGroupID.x) * 64u + gl_LocalInvocationIndex;
        for (uint k = index; k < count; k += invocations) {
            ivec2 at = jumped ? ivec2(k & 255u, k >> 8u) : ivec2(k & 127u, k >> 7u) * 2;
            ivec2 cell = low + at;
            if (!jumped) {
                cell += (turn - cell) & 1;
            }
            shadow_texel(cell);
        }
    }
#endif

#ifdef VOLUME_CLOUDS
    {
        bool jumped = distance(vec3(cameraPositionInt - previousCameraPositionInt), vec3(0.0)) > 64.0
                || frameCounter < 16;
        uint invocations = gl_NumWorkGroups.x * gl_NumWorkGroups.y * 64u;
        uint index = (gl_WorkGroupID.y * gl_NumWorkGroups.x + gl_WorkGroupID.x) * 64u + gl_LocalInvocationIndex;
        uint all_texels = uint(mirror_size.x * mirror_size.y);
        for (uint k = index; k < (jumped ? all_texels : all_texels / 8u); k += invocations) {
            uint cell = jumped ? k : k * 8u + uint(frameCounter & 7);
            ivec2 texel = ivec2(cell % uint(mirror_size.x), cell / uint(mirror_size.x));
            vec3 d = mirror_dir(texel, mirror_size);
            vec3 from = vec3(0.0, mirror_sea - cameraPosition.y, 0.0);
            vec4 fresh = vec4(0.0, 0.0, 0.0, 1.0);
            if (clouds_here()) {
                fresh = march(from, d, cloud_far_sky, 0.012).light;
                vec4 high = cirrus(d, from);
                fresh.rgb += fresh.a * high.rgb;
                fresh.a *= high.a;
            }
            imageStore(cg_sky_img, mirror_origin + texel, fresh);
        }
        uint soft_texels = uint(mirror_soft_size.x * mirror_soft_size.y);
        for (uint k = index; k < soft_texels / 4u; k += invocations) {
            uint cell = k * 4u + uint(frameCounter & 3);
            ivec2 texel = ivec2(cell % uint(mirror_soft_size.x), cell / uint(mirror_soft_size.x));
            vec4 sum = vec4(0.0);
            for (int j = 0; j < 16; j++) {
                vec4 v = texelFetch(cg_sky_tex, mirror_origin + texel * 4 + ivec2(j & 3, j >> 2), 0);
                sum += v.a >= 0.0 && v.a <= 1.0 ? v : vec4(0.0, 0.0, 0.0, 1.0);
            }
            imageStore(cg_sky_img, mirror_soft_origin + texel, sum / 16.0);
        }
    }
#endif

    March m;
    m.light = vec4(0.0, 0.0, 0.0, 1.0);
    m.mid = 4000.0;
    bool inside = all(lessThan(vec2(p) + 0.5, render_size()));
    if (inside) {
        float limit = surface_distance(p);
        vec3 dir = normalize(mat3(gbufferModelViewInverse) * pixel_to_view(p, 1.0));
        m = march(vec3(0.0), dir, limit, pixel_angle());
        if (limit >= cloud_far_sky && m.light.a > 0.0) {
            vec4 high = cirrus(dir, vec3(0.0));
            m.light.rgb += m.light.a * high.rgb;
            m.light.a *= high.a;
        }
        imageStore(cg_cloud_img, p, m.light);
    }
    s_mid[gl_LocalInvocationIndex] = m.mid;
    barrier();
    if (inside && ((p.x | p.y) & 1) == 0) {
        uint i = gl_LocalInvocationIndex;
        imageStore(cg_cloud_img, ivec2(0, int(viewHeight)) + p / 2, vec4(s_mid[i], s_mid[i + 1u], s_mid[i + 8u], s_mid[i + 9u]));
    }
}
