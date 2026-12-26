// Foam on the water: the white water a ship's hull throws and leaves behind it (lib/wakes.glsl says how much of it is
// where), and the caps of an open sea's waves where they break.
// Both are drawn by how much of the surface is foam at a point (0..1): thick foam is a white sheet, and as it thins
// it breaks up into the lace real foam leaves, white threads round dark holes, before the last of it is gone.

#if !defined LIB_FOAM
#define LIB_FOAM

#include "/lib/waves.glsl"

// How white the surface is at a point where that much of it is foam (0..1). local: the point within 1024 blocks
// (water_local); footprint: how wide the spot one pixel covers there is (blocks): where the lace is finer than that,
// its average.
float foam_white(vec2 local, float amount, float footprint) {
    if (amount <= 0.004) {
        return 0.0;
    }
    float flat_white = amount * amount * (3.0 - 2.0 * amount) * 0.85;
    float show = 1.0 - smoothstep(0.15, 0.6, footprint);
    if (show <= 0.0) {
        return flat_white;
    }
    // Two sizes of holes, half a block and an eighth across, slowly working (the noise volume's third way is time).
    float clock = frameTimeCounter / 3600.0;
    vec4 a = textureLod(cg_cloud_noise, vec3(local.x / 4.0, clock * 90.0, local.y / 4.0), 0.0);
    vec4 b = textureLod(cg_cloud_noise, vec3((local.x + a.a) / 1.0, 0.3 + clock * 180.0, (local.y + a.r) / 1.0), 0.0);
    float threads = 1.0 - (0.6 * a.g + 0.4 * b.g); // 1 between the holes, 0 in their middles
    float lace = smoothstep(1.0 - amount * 1.05, 1.22 - amount * 0.95, threads);
    return mix(flat_white, lace * mix(0.7, 0.95, amount), show);
}

// How much of the surface is a breaking wave's cap (0..1). A wave breaks where it is steep on the side the wind drives
// it: few do in a fair breeze, more over the choppy stretches, none on calm water. slope: the waves long enough to
// break (Waves.swell); strength: how strong the waves are there; swell: how much room they have had to build.
float wave_caps(vec2 slope, float strength, float swell, float footprint, vec2 local) {
    if (strength * swell < 0.7) {
        return 0.0;
    }
    const vec2 way = vec2(wind_way) / length(vec2(wind_way));
    // Far off only the longest waves still show, less steep than all of them together: what they show counts for more
    // there, so the share of the sea that is white stays about the same.
    float far_off = mix(1.0, 2.0, smoothstep(0.3, 4.0, footprint));
    float steep = -dot(slope, way) * far_off;
    float cap = smoothstep(0.2, 0.36, steep);
    if (cap <= 0.0) {
        return 0.0;
    }
    // Along its crest a cap comes and goes.
    float broken = textureLod(cg_cloud_noise, vec3(local.x / 32.0, 0.5, local.y / 32.0), 0.0).a;
    return cap * smoothstep(0.35, 0.65, broken) * smoothstep(0.7, 1.1, strength * swell);
}

#endif
