// The air's tables (see lib/atmosphere.glsl): SKY_TRANSMITTANCE and SKY_MULTIPLE once, when the pack loads (setup,
// setup1: they only depend on the air), and SKY_VIEW a share at the start of each frame (begin), from where the sun is, with the
// sky as it is seen, painted from the hours' colours (lib/sky_paint.glsl). Vector's file, less the lane through its
// clouds and with the work spread over frames.

#include "/lib/atmosphere.glsl"

#if !defined SKY_TRANSMITTANCE
// The transmittance table the first stage made, for the stages after it.
#define CG_SKY_TEX
uniform sampler2D cg_sky_tex;

vec3 transmittance(float r, float mu) {
    return texture(cg_sky_tex, sky_atlas_uv(trans_uv(r, mu), trans_size, trans_origin)).rgb;
}
#endif

#if defined SKY_TRANSMITTANCE

layout(local_size_x = 8, local_size_y = 8) in;
const ivec3 workGroups = ivec3(32, 8, 1);

layout(rgba16f) writeonly uniform image2D cg_sky_img;

void main() {
    ivec2 texel = ivec2(gl_GlobalInvocationID.xy);
    float r, mu;
    trans_r_mu((vec2(texel) + 0.5) / vec2(trans_size), r, mu);
    float d = ray_sphere_far(r, mu, atmo_top);
    const int steps = 40;
    vec3 depth = vec3(0.0);
    float dt = d / float(steps);
    for (int i = 0; i < steps; i++) {
        float t = (float(i) + 0.5) * dt;
        float ri = sqrt(r * r + t * t + 2.0 * r * mu * t);
        depth += medium_at(ri).extinction * dt;
    }
    imageStore(cg_sky_img, texel + trans_origin, vec4(exp(-depth), 1.0));
}

#elif defined SKY_MULTIPLE

// Each work group is one texel; its 64 threads each take one direction around the point.
layout(local_size_x = 64) in;
const ivec3 workGroups = ivec3(32, 32, 1);

layout(rgba16f) writeonly uniform image2D cg_sky_img;

shared vec3 s_light[64];
shared vec3 s_fraction[64];

void main() {
    ivec2 texel = ivec2(gl_WorkGroupID.xy);
    vec2 uv = (vec2(texel) + 0.5) / vec2(ms_size);
    uv = (uv * vec2(ms_size) - 0.5) / vec2(ms_size - 1);
    float mu_s = uv.x * 2.0 - 1.0;
    float r = atmo_bottom + clamp(uv.y, 0.0, 1.0) * (atmo_top - atmo_bottom);
    r = clamp(r, atmo_bottom + 0.01, atmo_top - 0.01);
    vec3 sun = vec3(0.0, mu_s, sqrt(max(0.0, 1.0 - mu_s * mu_s)));

    // A direction from an 8 x 8 grid over the sphere.
    uint i = gl_LocalInvocationID.x;
    float a = (float(i % 8u) + 0.5) / 8.0;
    float b = (float(i / 8u) + 0.5) / 8.0;
    float cos_t = 1.0 - 2.0 * b;
    float sin_t = sqrt(max(0.0, 1.0 - cos_t * cos_t));
    vec3 dir = vec3(sin_t * cos(TAU * a), cos_t, sin_t * sin(TAU * a));

    float mu = dir.y;
    float t_ground = ray_sphere_near(r, mu, atmo_bottom);
    float t_end = t_ground >= 0.0 ? t_ground : ray_sphere_far(r, mu, atmo_top);
    const int steps = 20;
    float dt = t_end / float(steps);
    vec3 throughput = vec3(1.0);
    vec3 light = vec3(0.0);
    vec3 fraction = vec3(0.0);
    for (int s = 0; s < steps; s++) {
        float t = (float(s) + 0.5) * dt;
        vec3 p = vec3(0.0, r, 0.0) + dir * t;
        float ri = length(p);
        Medium m = medium_at(ri);
        vec3 scattering = m.scattering_r + m.scattering_m;
        vec3 step_t = exp(-m.extinction * dt);
        vec3 integral = (1.0 - step_t) / max(m.extinction, 1e-7);
        float mu_si = dot(p / ri, sun);
        vec3 sun_t = ray_sphere_near(ri, mu_si, atmo_bottom) >= 0.0 ? vec3(0.0) : transmittance(ri, mu_si);
        // An even phase for every bounce after the first.
        light += throughput * scattering * sun_t * integral / (4.0 * PI);
        fraction += throughput * scattering * integral / (4.0 * PI);
        throughput *= step_t;
    }
    if (t_ground >= 0.0) {
        vec3 p = vec3(0.0, r, 0.0) + dir * t_ground;
        vec3 up = normalize(p);
        float mu_si = dot(up, sun);
        light += throughput * transmittance(atmo_bottom, mu_si) * max(mu_si, 0.0) * ground_albedo / PI;
    }
    // Integrated over the sphere: each direction's share is 4 pi / 64.
    s_light[i] = light * (4.0 * PI / 64.0);
    s_fraction[i] = fraction * (4.0 * PI / 64.0);
    barrier();
    for (uint stride = 32u; stride > 0u; stride >>= 1u) {
        if (i < stride) {
            s_light[i] += s_light[i + stride];
            s_fraction[i] += s_fraction[i + stride];
        }
        barrier();
    }
    if (i == 0u) {
        vec3 psi = s_light[0] / max(1.0 - s_fraction[0], 0.01);
        imageStore(cg_sky_img, texel + ms_origin, vec4(psi, 1.0));
    }
}

#elif defined SKY_VIEW

// In rows: the sun's sky (0..107) and the moon's (108..215), an eighth of them a frame (only the light on surfaces comes
// from them, and the sun is slow), then the painted sky (108), a quarter a frame, then the weather's map for the clouds
// (128, lib/clouds.glsl), every frame.
layout(local_size_x = 8, local_size_y = 1) in;
const ivec3 workGroups = ivec3(25, 182, 1);

uniform vec3 sunPosition;
layout(rgba16f) writeonly uniform image2D cg_sky_img;

#include "/lib/sky.glsl"
#include "/lib/clouds.glsl"
#include "/lib/sky_paint.glsl"

// Where the sun is among the hours: the hour before (whole) and how far to the next.
float paint_hour(float sun_y) {
    for (int i = 1; i < paint_hours; i++) {
        if (sun_y > paint_sun[i]) {
            return float(i - 1) + clamp((paint_sun[i - 1] - sun_y) / (paint_sun[i - 1] - paint_sun[i]), 0.0, 1.0);
        }
    }
    return float(paint_hours - 1);
}

vec3 paint_stop(int hour, int height, float near_sun) {
    int k = hour * paint_heights + clamp(height, 0, paint_heights - 1);
    float band = exp(-sqr((near_sun - paint_band_at) / 0.17));
    return max(mix(paint_away[k], paint_near[k], near_sun) + band * paint_band[k], vec3(0.0));
}

// The sky painted for one hour at a height (0 the horizon .. 1 overhead, as paint_height), on the sun's side or not:
// a smooth curve through the hour's colours (on their square roots, so it never dips under black).
vec3 paint_hour_sky(int hour, float up, float near_sun) {
    int k = 0;
    while (k < paint_heights - 2 && up > paint_height[k + 1]) {
        k++;
    }
    float f = clamp((up - paint_height[k]) / (paint_height[k + 1] - paint_height[k]), 0.0, 1.0);
    vec3 a = sqrt(paint_stop(hour, k - 1, near_sun));
    vec3 b = sqrt(paint_stop(hour, k, near_sun));
    vec3 c = sqrt(paint_stop(hour, k + 1, near_sun));
    vec3 d = sqrt(paint_stop(hour, k + 2, near_sun));
    vec3 v = b + 0.5 * f * (c - a + f * (2.0 * a - 5.0 * b + 4.0 * c - d + f * (3.0 * (b - c) + d - a)));
    v = clamp(v, min(b, c) * 0.92, max(b, c) * 1.08);
    return v * v;
}

// A texel of the sky as it is seen (sky_air_seen in lib/sky.glsl has the same layout), and beside its first two rows
// what the hour makes of a cloud in the sun and in the shade.
void paint(ivec2 texel, vec3 sun) {
    float at = paint_hour(sun.y);
    int hour = int(at);
    int next = min(hour + 1, paint_hours - 1);
    float f = at - float(hour);
    // Mornings have colours of their own. (At noon and in the night, where one takes over from the other, they are the
    // same.)
    if (sun.x > 0.0) {
        hour += paint_hours;
        next += paint_hours;
    }
    float phase = abs(float(moonPhase) - 4.0) / 4.0;
    // A new moon's night is darker.
    float night = 1.0 - smoothstep(-0.3, -0.1, sun.y);
    float scale = mix(1.0, NIGHT_BRIGHTNESS * (0.6 + 0.4 * phase), night);
    if (texel.x == paint_size.x) {
        vec3 c = texel.y == 0 ? mix(paint_lit[hour], paint_lit[next], f) : mix(paint_shade[hour], paint_shade[next], f);
        imageStore(cg_sky_img, paint_origin + texel, vec4(c * scale, 1.0));
        return;
    }
    if (texel.x > paint_size.x) {
        return;
    }
    vec2 uv = vec2(texel) / vec2(paint_size - 1);
    float around = uv.x * PI;
    float elevation = uv.y * uv.y * 0.5 * PI;
    float near_sun = pow(0.5 + 0.5 * cos(around), mix(2.0, 1.2, uv.y));
    vec3 c = mix(paint_hour_sky(hour, uv.y, near_sun), paint_hour_sky(next, uv.y, near_sun), f);
    // The air round the sun is brighter, in its own colour.
    float cos_sun = cos(elevation) * cos(around) * sqrt(max(1.0 - sun.y * sun.y, 0.0)) + sin(elevation) * sun.y;
    float angle = acos(clamp(cos_sun, -1.0, 1.0));
    vec3 lit = mix(paint_lit[hour], paint_lit[next], f);
    c += lit * (0.22 * exp(-angle / 0.16) + 0.09 * exp(-angle / 0.5)) * smoothstep(-0.2, -0.02, sun.y);
    imageStore(cg_sky_img, paint_origin + texel, vec4(c * scale, 1.0));
}

void main() {
    ivec2 texel = ivec2(gl_GlobalInvocationID.xy);
    if (texel.y >= 54) {
#if defined VOLUME_CLOUDS
        if (texel.x < cloud_map_size.y) {
            texel.y -= 54;
            cloud_begin();
            CloudPlace p = cloud_weather(cloud_map_point(texel));
            imageStore(cg_sky_img, cloud_map_origin + texel, vec4(p.level, p.size, p.base, p.deck));
            imageStore(cg_sky_img, cloud_map_origin + texel + ivec2(cloud_map_size.y, 0), vec4(p.tall, p.shade, p.rift, 0.0));
        }
#endif
        return;
    }
    if (texel.y >= 27) {
        paint(ivec2(texel.x, (texel.y - 27) * 4 + (frameCounter & 3)), normalize(mat3(gbufferModelViewInverse) * sunPosition));
        if (texel.y == 27 && texel.x == paint_size.x) {
            // The hour's colours of a cloud, every frame.
            paint(paint_size * ivec2(1, 0), normalize(mat3(gbufferModelViewInverse) * sunPosition));
            paint(paint_size * ivec2(1, 0) + ivec2(0, 1), normalize(mat3(gbufferModelViewInverse) * sunPosition));
        }
        return;
    }
    texel.y = texel.y * 8 + (frameCounter & 7);
    if (texel.x >= skyview_size.x) {
        return;
    }
    bool moon = texel.y >= skyview_size.y;
    ivec2 local = ivec2(texel.x, texel.y - (moon ? skyview_size.y : 0));
    vec3 sun = normalize(mat3(gbufferModelViewInverse) * sunPosition);
    vec3 light_dir = moon ? -sun : sun;
    vec3 dir = skyview_dir((vec2(local) + 0.5) / vec2(skyview_size), light_dir);

    float r = camera_radius(cameraPosition.y);
    float mu = dir.y;
    float t_ground = ray_sphere_near(r, mu, atmo_bottom);
    float t_end = t_ground >= 0.0 ? t_ground : ray_sphere_far(r, mu, atmo_top);
    t_end = min(t_end, 400.0);
    float cos_theta = dot(dir, light_dir);
    float phase_r = rayleigh_phase(cos_theta);
    float phase_m = mie_phase(cos_theta, mie_g);

    const int steps = 32;
    vec3 throughput = vec3(1.0);
    vec3 light = vec3(0.0);
    float t_prev = 0.0;
    for (int s = 0; s < steps; s++) {
        // Steps grow away from the camera, where the air thins out.
        float f = (float(s) + 0.5) / float(steps);
        float t = t_end * f * f;
        float t_next = t_end * sqr((float(s) + 1.0) / float(steps));
        float dt = t_next - t_prev;
        t_prev = t_next;
        vec3 p = vec3(0.0, r, 0.0) + dir * t;
        float ri = length(p);
        Medium m = medium_at(ri);
        float mu_si = dot(p / ri, light_dir);
        vec3 sun_t = ray_sphere_near(ri, mu_si, atmo_bottom) >= 0.0 ? vec3(0.0) : transmittance(ri, mu_si);
        vec3 psi = texture(cg_sky_tex, sky_atlas_uv(ms_uv(ri, mu_si), ms_size, ms_origin)).rgb;
        vec3 scattered = sun_t * (m.scattering_r * phase_r + m.scattering_m * phase_m)
                + psi * (m.scattering_r + m.scattering_m);
        vec3 step_t = exp(-m.extinction * dt);
        light += throughput * scattered * (1.0 - step_t) / max(m.extinction, 1e-7);
        throughput *= step_t;
    }
    imageStore(cg_sky_img, texel + skyview_origin, vec4(light, 1.0));
}

#endif
