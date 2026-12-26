// The clouds (lib/clouds.glsl), one look for every render pixel.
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
    float step_len = dy * length(vec3(shift, 1.0));
    CloudMap map = cloud_map(rel + shift * (0.3 * cloud_depth));
    vec4 tau = vec4(0.0); // each quarter's own
    for (int q = 0; q < 4; q++) {
        float sum = 0.0;
        for (int i = 0; i < looks; i++) {
            float up = (float(q * looks + i) + 0.5) * dy;
            sum += clamp(-cloud_distance(rel + shift * up, bottom + up, map) / 20.0, 0.0, 1.0);
        }
        tau[q] = sum * 0.1 * step_len;
    }
    vec4 above = vec4(tau.x + tau.y + tau.z + tau.w, tau.y + tau.z + tau.w, tau.z + tau.w, tau.w);
    through = max(exp(-above), vec4(mix(0.05, 0.01, map.deck)));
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

    vec4 lit = g_cloud_light;
    vec3 l = lit.w > 0.5 ? g_sun_dir.xyz : g_moon_dir.xyz;
    float cos_theta = dot(dir, l);
    vec3 sky_light = cloud_sky_light();
    vec3 ground_light = lit.rgb * max(l.y, 0.0) * vec3(0.07, 0.07, 0.05);
    vec3 level = normalize(vec3(dir.x, max(dir.y, 0.02), dir.z));
    vec3 sky_seen = sky_look(sky_air_seen(level), level);

    float through = 1.0;
    vec3 light = vec3(0.0);
    float mid_sum = 0.0;
    float weight_sum = 0.0;
    float t = t0;
    CloudMap map = cloud_map(from.xz + dir.xz * t);
    float map_next = t + 60.0;
    float before = 0.0;   // the distance the last look through clear air found, and how far back it was
    float hop = 0.0;
    float dt = 0.0;       // the step inside a cloud
    vec3 sample_light = vec3(0.0);
    int count = 0;
    for (int i = 0; i < 90 && t < t1 && through > 0.03; i++) {
        if (t >= map_next) {
            map = cloud_map(from.xz + dir.xz * t);
            map.level -= 0.3 * smoothstep(1500.0, 5000.0, t);
            map_next = t + 60.0;
        }
        vec2 rel = from.xz + dir.xz * t;
        float y = y0 + dir.y * t;
        float z = y - map.base;
        float cover = t * pixel; // what the pixel covers there (blocks)
        float d = cloud_distance(rel, y, map);
        float reach = (cloud_bumps + cloud_fine) * (1.0 - smoothstep(12.0, 40.0, cover * 2.0));
        if (d > reach) {
            before = d;
            hop = max(d - 0.7 * reach, max(2.0, cover));
            t += hop;
            dt = 0.0;
            continue;
        }
        d += cloud_worn(rel, y, z, cover * 2.0);
        if (d > 0.0) {
            before = d;
            hop = max(d * 0.65, max(1.5, cover));
            t += hop;
            dt = 0.0;
            continue;
        }
        if (dt == 0.0) {
            // In: back to where the surface was crossed, between the last look and this one.
            float back = hop > 0.0 ? hop * clamp(-d / max(before - d, 1e-3), 0.0, 1.0) : 0.0;
            t -= back;
            dt = 2.0 + 0.5 * cover;
            hop = 0.0;
            count = 0;
            // The first stretch, looked at in its middle.
            t += 0.5 * dt;
            before = 0.0;
            hop = 0.0;
            d = -min(-d, 0.5 * dt);
        }
        rel = from.xz + dir.xz * t;
        y = y0 + dir.y * t;
        float density = cloud_thick(d) * (1.0 - smoothstep(0.7 * cloud_reach, cloud_reach, t * flat_len));
        if ((count & 1) == 0) {
            // Towards the light.
            float d1 = cloud_distance(rel + l.xz * 9.0, y + l.y * 9.0, map)
                    + cloud_worn(rel + l.xz * 9.0, y + l.y * 9.0, z + l.y * 9.0, max(cover * 2.0, 3.0));
            float d2 = cloud_distance(rel + l.xz * 26.0, y + l.y * 26.0, map);
            float d3 = cloud_distance(rel + l.xz * 60.0, y + l.y * 60.0, map);
            float d4 = cloud_distance(rel + l.xz * 130.0, y + l.y * 130.0, map);
            float tau = cloud_extinction * (density * 4.0 + cloud_thick(d1) * 13.0 + clamp(-d2 / 12.0, 0.0, 1.0) * 24.0
                    + clamp(-d3 / 25.0, 0.0, 1.0) * 50.0 + clamp(-d4 / 40.0, 0.0, 1.0) * 90.0);
            float over = cloud_distance(rel, y + 34.0, map);
            float open = clamp(0.5 + 0.5 * over / 34.0, 0.0, 1.0);
            vec3 from_below = ground_light * (1.0 - 0.75 * map.deck) * exp(-max(z, 0.0) * 0.02);
            sample_light = lit.rgb * cloud_key(tau, cos_theta) * 0.88 + sky_light * mix(0.72, 1.12, open) + from_below;
            sample_light *= 1.0 - 0.55 * map.shade * (1.0 - smoothstep(25.0, 90.0, z));
            float haze = (1.0 - exp(-t * flat_len / 2600.0)) * (1.0 - 0.5 * map.deck);
            sample_light = mix(sample_light, sky_seen, haze);
        }
        count++;
        float step_through = exp(-density * cloud_extinction * dt);
        float taken = through * (1.0 - step_through);
        light += sample_light * taken;
        mid_sum += t * taken;
        weight_sum += taken;
        through *= step_through;
        float next = dt * 1.45;
        t += 0.5 * (dt + next);
        dt = next;
    }
    if (through < 0.03) {
        light /= 1.0 - through;
        through = 0.0;
    }
    m.light = vec4(light, through);
    if (weight_sum > 1e-4) {
        m.mid = mid_sum / weight_sum;
    }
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
                vec4 high = cirrus(d, g_cloud_light.rgb, cloud_sky_light(), from);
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
            vec4 high = cirrus(dir, g_cloud_light.rgb, cloud_sky_light(), vec3(0.0));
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
