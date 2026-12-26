// Foam on the water: the white water a ship's hull throws and leaves behind it (lib/wakes.glsl says how much of it is
// where), and the caps of an open sea's waves where they break.
// Both are drawn by how much of the surface is foam at a point (0..1): thick foam is a white sheet, and as it thins
// it breaks up into the lace real foam leaves, white threads round dark holes, before the last of it is gone.

#if !defined LIB_FOAM
#define LIB_FOAM

#include "/lib/waves.glsl"

// The foam at a point where that much of the surface is foam (0..1): x how white it is on top; y how full of air the water
// is under and round it, which turns it a pale blue-green and is what makes a wake a soft track and not torn paper laid
// on the sea. local: the point within 1024 blocks (water_local); footprint: how wide the spot one pixel covers there
// is (blocks): where the lace is finer than that, its average.
vec2 foam_cover(vec2 local, float amount, float footprint) {
    if (amount <= 0.004) {
        return vec2(0.0);
    }
    // Thicker here and thinner there over a few blocks, as it was churned up (every repeat below a whole number of
    // times in 1024, and none of them a whole number of times in another, so no pattern of theirs shows).
    float clock = frameTimeCounter / 3600.0;
    vec4 wide = textureLod(cg_cloud_noise, vec3(local.x * 67.0 / 1024.0, clock * 40.0, local.y * 67.0 / 1024.0), 0.0);
    amount = clamp(amount * mix(0.55, 1.2, wide.a), 0.0, 1.0);
    float flat_white = amount * amount * (3.0 - 2.0 * amount) * 0.7;
    float air = smoothstep(0.0, 0.8, amount);
    float show = 1.0 - smoothstep(0.4, 1.3, footprint);
    if (show <= 0.0) {
        return vec2(flat_white, air);
    }
    // Two sizes of holes, about 0.8 and 0.3 blocks across, the small ones swirled by the big ones, slowly working (the
    // noise volume's third way is time). Turned so their rows don't follow the blocks.
    vec2 turned = vec2(local.x + local.y * 0.5, local.y - local.x * 0.5) + (wide.rg - 0.5) * 1.5;
    vec4 a = textureLod(cg_cloud_noise, vec3(turned.x * 302.0 / 1024.0, clock * 90.0, turned.y * 302.0 / 1024.0), 0.0);
    // (Too small for the pixel, the small ones count as what they are on average.)
    float small = 0.5;
    float fine = 1.0 - smoothstep(0.1, 0.4, footprint);
    if (fine > 0.0) {
        vec2 inner = turned + (a.ra - 0.5) * 0.7;
        small = mix(small, textureLod(cg_cloud_noise, vec3(inner.x * 822.0 / 1024.0, 0.3 + clock * 180.0, inner.y * 822.0 / 1024.0), 0.0).g, fine);
    }
    // Each spot has its own amount of foam it takes to turn it white: little on the threads between the holes, nearly
    // all of it in their middles. So as much of the water is white as there is foam, and the edges are soft ones, laid
    // on with a wet brush, not torn paper.
    float hole = clamp((0.6 * a.g + 0.4 * small - 0.5) * 2.0 + 0.5, 0.0, 1.0);
    float lace = smoothstep(hole * 0.75, hole * 0.75 + 0.6, amount);
    return vec2(mix(flat_white, lace * mix(0.7, 0.95, amount), show), air);
}

// How much of the surface is a breaking wave's cap (0..1). A wave breaks where it is steep on the side the wind drives
// it: few do in a fair breeze, more over the choppy stretches, none on calm water. slope: the waves long enough to
// break (Waves.swell); strength: how strong the waves are there and the gust on
// them; swell: how much room they have had to build.
float wave_caps(vec2 slope, float strength, float swell, float footprint, vec2 local) {
    if (strength * swell < 1.0) {
        return 0.0;
    }
    const vec2 way = vec2(wind_way) / length(vec2(wind_way));
    // Far off only the longest waves still show, less steep than all of them together: what they show counts for more
    // there, so the share of the sea that is white stays about the same.
    float far_off = mix(1.0, 2.0, smoothstep(0.3, 4.0, footprint));
    float steep = -dot(slope, way) * far_off;
    float cap = 0.8 * smoothstep(0.26, 0.5, steep);
    if (cap <= 0.0) {
        return 0.0;
    }
    // Along its crest a cap comes and goes.
    float broken = textureLod(cg_cloud_noise, vec3(local.x / 32.0, 0.5, local.y / 32.0), 0.0).a;
    return cap * smoothstep(0.35, 0.65, broken) * smoothstep(1.0, 1.7, strength * swell);
}

#endif
