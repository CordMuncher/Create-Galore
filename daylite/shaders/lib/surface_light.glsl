// How the surfaces of the G-buffer shine: how much of what is round them they mirror, and their highlights. The deferred
// pass (program/deferred_light.fsh) and the reflections (program/surface_reflect.csh) share it, so what a surface
// mirrors is taken off what it scatters in the same measure.

#if !defined LIB_SURFACE_LIGHT
#define LIB_SURFACE_LIGHT

#include "/lib/settings.glsl"
#include "/lib/common.glsl"
#include "/lib/buffers.glsl"

// How much of the relief's tilt turns what is mirrored: enough that each texel of a metal takes its own tone, little
// enough that a reflection holds together over them.
const float mirror_relief = 0.25;

// What a surface mirrors when looked at straight on: a twenty-fifth for everything but metal, which mirrors in its own
// colour.
vec3 mirror_color(Surface s) {
    return mix(vec3(0.04), s.albedo, s.metal);
}

// How much of the light round it a surface mirrors towards v (a share a channel): the usual split-sum fit for GGX
// (Karis, "Physically Based Shading on Mobile", 2014). What isn't metal fades out where it is rough or mirrors too
// little to see, so most of the world costs nothing.
vec3 mirror_share(Surface s, vec3 v) {
    float rough = 1.0 - s.smoothness;
    float nv = clamp(dot(normalize(mix(s.face, s.normal, mirror_relief)), v), 0.0, 1.0);
    vec4 r = rough * vec4(-1.0, -0.0275, -0.572, 0.022) + vec4(1.0, 0.0425, 1.04, -0.04);
    float a = min(r.x * r.x, exp2(-9.28 * nv)) * r.x + r.y;
    vec2 fit = vec2(-1.04, 1.04) * a + r.zw;
    // At a slant everything turns to a mirror; metal keeps part of its colour there, so brass never goes white.
    vec3 share = mirror_color(s) * fit.x + fit.y * mix(vec3(1.0), sqrt(s.albedo), s.metal);
    float seen = smoothstep(0.05, 0.09, max3(share)) * smoothstep(0.3, 0.55, s.smoothness);
    // What is polished or wet mirrors about twice as much as it really would: a floor's shine and a puddle should read
    // at a glance, also under a dull sky.
    seen *= 1.0 + 1.3 * smoothstep(0.55, 0.85, s.smoothness);
    return min(share * mix(seen, 1.0, s.metal), vec3(1.0));
}

// The part of its colour a surface keeps as plain paint, next to what it mirrors: light that a polished floor mirrors
// never reaches its paint, so a dark wall shows in it as well as a bright window.
float paint_share(Surface s, vec3 v) {
#ifdef SURFACE_REFLECTIONS
    return 1.0 - mix(max3(mirror_share(s, v)), 0.55, s.metal);
#else
    return 1.0 - 0.25 * s.metal;
#endif
}

// A light's highlight on a surface, for each unit of light reaching it: lib/lighting.glsl's GGX, but a rough surface
// doesn't flare up at a slant, and a strong highlight rolls off instead of going white.
float highlight_of(Surface s, vec3 v, vec3 l) {
    float smooth2 = sqr(s.smoothness);
    float h = ggx_specular(s.normal, v, l, s.smoothness, mix(0.04, 0.9, s.metal), max(smooth2, 0.04));
    float most = mix(0.4, 6.0, smooth2);
    return h * most / (most + h);
}

// Snow's sparkle in the sun: here and there a flake (one to a texel of the world) that happens to lie so that it
// mirrors the sun at you. It holds still while you do, and others light up as you walk. Close by only.
float snow_sparkle(vec3 scene, vec3 face, vec3 v, vec3 l) {
    float near = 1.0 - smoothstep(9.0, 18.0, length(scene));
    if (near <= 0.0) {
        return 0.0;
    }
    vec3 texel = floor((scene - face * 0.01 + cameraPositionFract) * 16.0);
    vec3 chance = hash33(uvec3(ivec3(texel) + (cameraPositionInt & 0xffff) * 16));
    vec3 flake = normalize(face + (chance * 2.0 - 1.0) * 0.8);
    return near * 5.0 * chance.x * smoothstep(0.9965, 0.9985, dot(flake, normalize(v + l)));
}

#endif
