// What a surface is made of, read off the game's own textures: its relief, its gloss, how it takes the rain, and how
// its drawing quietens with distance (ART.md, rules 4 and 6). For the world's programs that fill the G-buffer
// (program/gbuffers.fsh); the light on it all is program/deferred_light.fsh's.
//
// The textures come without material maps, so everything here is worked out from two things:
// - what block it is (the groups of block.properties: wood, metal, ground, cloth, ...), for what the eye can't tell;
// - the texel itself against its texture's average (the mip level where the whole 16 x 16 texture is one texel): what
//   is lighter than the rest stands out and is worn smooth, what is darker lies deep and is rough. That is how
//   Minecraft's artists draw: grout, seams and cracks dark, edges light.
// Create's machines mix wood and metal in one texture, so there the texel's own colour says which it is.
//
// One answer per texel, tied to the texture and never to the screen, read from the mip level the pixel asks for, so it
// is as steady as the texture's own colours are.

#if !defined LIB_SURFACE
#define LIB_SURFACE

#include "/lib/settings.glsl"
#include "/lib/common.glsl"
#include "/lib/blocks.glsl"

// How a group of blocks takes light. The numbers are smoothness (0..1, as the highlights take it).
struct SurfaceKind {
    float relief;  // how deep its texture's light and dark are taken to be
    float gloss;  // how smooth it is
    float worn;    // how much smoother its light texels are than its dark ones
    float metal;   // 1 metal, 0 not, -1 the texel's colour says
    float soaks;   // how far rain darkens it (0: water runs off)
    float pools;   // how readily puddles stand on it
};

SurfaceKind surface_kind(int block) {
    switch (block) {
        case BLOCK_METAL: return SurfaceKind(0.6, 0.58, 0.18, 1.0, 0.0, 0.3);
        case BLOCK_MACHINE: return SurfaceKind(0.7, 0.32, 0.2, -1.0, 0.25, 0.3);
        case BLOCK_POLISHED: return SurfaceKind(0.3, 0.8, 0.12, 0.0, 0.2, 0.9);
        case BLOCK_WOOD: return SurfaceKind(0.65, 0.36, 0.3, 0.0, 0.5, 0.6);
        case BLOCK_CERAMIC: return SurfaceKind(0.5, 0.5, 0.2, 0.0, 0.3, 0.6);
        case BLOCK_GLAZED: return SurfaceKind(0.0, 0.88, 0.0, 0.0, 0.0, 0.6);
        case BLOCK_CLOTH: return SurfaceKind(0.5, 0.05, 0.0, 0.0, 0.6, 0.0);
        case BLOCK_ICE: return SurfaceKind(0.2, 0.9, 0.05, 0.0, 0.0, 0.0);
        case BLOCK_SNOW: return SurfaceKind(0.15, 0.3, 0.0, 0.0, 0.0, 0.0);
        case BLOCK_SAND: return SurfaceKind(0.5, 0.15, 0.0, 0.0, 0.8, 0.3);
        case BLOCK_GROUND: return SurfaceKind(0.5, 0.1, 0.05, 0.0, 0.8, 0.8);
        case BLOCK_TURF: return SurfaceKind(0.5, 0.1, 0.05, 0.0, 0.8, 0.62);
        case BLOCK_FLAT: return SurfaceKind(0.0, 0.25, 0.0, 0.0, 0.3, 0.3);
        default: return SurfaceKind(0.8, 0.2, 0.15, 0.0, 0.6, 0.9); // stone, bricks, ores and whatever else there is
    }
}

// Whether a texel of a machine is metal (0..1), from its colour (sRGB): greys are iron, zinc and andesite alloy; warm
// tones are metal where they are bright (brass, copper) or red-brown (their dark rims), and wood where they are a duller
// yellow-brown.
float metal_of_color(vec3 c) {
    float top = max3(c);
    float gap = top - min3(c);
    float strong = gap / max(top, 0.05);
    float hue = (c.g - c.b) / max(gap, 0.02); // for warm tones: 0 red, 0.35 copper, 0.55 wood and brass, 1 yellow
    float grey = 1.0 - smoothstep(0.16, 0.28, strong);
    float warm = step(c.b, c.g) * step(c.g, c.r);
    float bright = smoothstep(0.52, 0.66, top);
    float rim = (1.0 - smoothstep(0.42, 0.5, hue)) * smoothstep(0.32, 0.42, top);
    return max(grey * smoothstep(0.08, 0.2, top), warm * max(bright, rim));
}

// --- The texture round a texel ---------------------------------------------------------------------------------------

// How light a texel looks (0..1), its height in the relief.
float texel_light(vec3 c) {
    return dot(c, vec3(0.3, 0.55, 0.15));
}

// Where a pixel is in its texture: the texture's 16 x 16 cell in the atlas (its low corner, in texels: Minecraft lays
// textures out in steps of 16 texels, and a bigger one, or a sheet of connected textures, is a few cells side by
// side), its place in the cell, and the way the texture's two axes run over the surface.
struct TexturePlace {
    vec2 size;  // the atlas, in texels
    vec2 cell;
    vec2 at;    // 0..16 in the cell
    vec3 along; // the way u grows, in the world (unit)
    vec3 down;  // and v
    float wide; // how many texels a pixel covers, the longer way
    float area; // and on average over both ways
};

TexturePlace texture_place(sampler2D atlas, vec2 uv, vec3 pos) {
    TexturePlace t;
    t.size = vec2(textureSize(atlas, 0));
    vec2 texel = uv * t.size;
    t.cell = floor(texel / 16.0) * 16.0;
    t.at = texel - t.cell;
    vec3 px = dFdx(pos);
    vec3 py = dFdy(pos);
    vec2 ux = dFdx(texel);
    vec2 uy = dFdy(texel);
    float turn = ux.x * uy.y - ux.y * uy.x;
    float way = turn < 0.0 ? -1.0 : 1.0;
    vec3 a = (px * uy.y - py * ux.y) * way;
    vec3 b = (py * ux.x - px * uy.x) * way;
    t.along = a / max(length(a), 1e-12);
    t.down = b / max(length(b), 1e-12);
    t.wide = max(length(ux), length(uy));
    t.area = sqrt(abs(turn));
    return t;
}

// The texture a step away from the pixel's own texel, wrapped round its cell (a block's texture goes on on the next).
vec3 texture_beside(sampler2D atlas, TexturePlace t, vec2 step_, float lod) {
    vec2 at = mod(t.at + step_, 16.0);
    return textureLod(atlas, (t.cell + at) / t.size, lod).rgb;
}

// The average colour of the pixel's texture (sRGB): its cell is one texel at mip level 4. Negative where there is none
// to be had: cut-out textures (their clear texels are in it), and with the game's Mipmap Levels set under 4.
vec3 texture_average(sampler2D atlas, TexturePlace t) {
    if (textureQueryLevels(atlas) < 5) {
        return vec3(-1.0);
    }
    vec4 c = texelFetch(atlas, ivec2(t.cell) >> 4, 4);
    return c.a > 0.9 ? c.rgb : vec3(-1.0);
}

// The relief: n tilted towards where the texture falls away from the pixel's texel, a level tilt per texel, so light
// from the side rakes over it. The steps are as wide as the texels the pixel sees (lod), whose light and dark have
// evened out by as much, so the relief sinks by itself with distance; it is gone by about 40 blocks.
vec3 texture_relief(sampler2D atlas, TexturePlace t, vec3 n, float strength, float distance_away) {
    strength *= (1.0 - smoothstep(0.7, 1.6, t.area)) * (1.0 - smoothstep(24.0, 40.0, distance_away));
    if (strength <= 0.01) {
        return n;
    }
    float lod = clamp(log2(max(t.wide, 1.0)), 0.0, 3.0);
    float reach = exp2(floor(lod + 0.5));
    float left = texel_light(texture_beside(atlas, t, vec2(-reach, 0.0), lod));
    float right = texel_light(texture_beside(atlas, t, vec2(reach, 0.0), lod));
    float up = texel_light(texture_beside(atlas, t, vec2(0.0, -reach), lod));
    float below = texel_light(texture_beside(atlas, t, vec2(0.0, reach), lod));
    // Against how light it is there: a dark brick's grout is as deep as a pale one's.
    vec2 rise = vec2(right - left, below - up) / (0.25 * (left + right + up + below) + 0.12);
    vec2 tilt = rise * strength * RELIEF_STRENGTH;
    tilt /= sqrt(1.0 + dot(tilt, tilt) * 2.5); // never steeper than about 30 degrees
    return normalize(n - t.along * tilt.x - t.down * tilt.y);
}

// --- Rain on the ground ----------------------------------------------------------------------------------------------

// Smooth noise over the ground (0..1).
float ground_noise(vec2 p) {
    ivec2 i = ivec2(floor(p));
    vec2 f = p - vec2(i);
    f = f * f * (3.0 - 2.0 * f);
    uvec2 u = uvec2(i + 1048576);
    float a = hash33(uvec3(u, 17u)).x;
    float b = hash33(uvec3(u + uvec2(1u, 0u), 17u)).x;
    float c = hash33(uvec3(u + uvec2(0u, 1u), 17u)).x;
    float d = hash33(uvec3(u + uvec2(1u, 1u), 17u)).x;
    return mix(mix(a, b, f.x), mix(c, d, f.x), f.y);
}

// How soft ground lies in low waves a few blocks long, so a snowfield or a beach isn't one flat tone: which way, and how
// far, a flat face tilts there (its slope along x and z).
vec2 soft_ground_slope(vec2 world) {
    vec2 p = world / 3.1;
    const float d = 0.15;
    float here = ground_noise(p);
    return vec2(ground_noise(p + vec2(d, 0.0)) - here, ground_noise(p + vec2(0.0, d)) - here) / d;
}

// How much rain reaches a face (0..1): Minecraft's sky light is full only right under the sky, so it stops at the drip
// line of a roof and under a tree. Walls get a part of it, undersides none.
float rain_reach(float sky, vec3 face) {
    float open = smoothstep(0.945, 0.99, sky);
    return open * mix(0.45, 1.0, smoothstep(0.3, 0.8, face.y)) * smoothstep(-0.3, 0.0, face.y);
}

// How much of a puddle stands at a place (0..1): in hollows a few blocks across that the ground doesn't show otherwise,
// at the foot of walls and steps (corner, the corners' shading) and in the texture's own deep spots first (low, how far
// the texel lies under the average). They grow as the ground gets wetter.
float puddle_at(vec2 world, float wet, float corner, float low, float pools) {
    float hollow = 0.62 * ground_noise(world / 5.3) + 0.38 * ground_noise(world / 1.9 + 31.7);
    hollow += 0.35 * (1.0 - corner) + 0.12 * low;
    float edge = mix(1.05, 0.52, wet * pools);
    return smoothstep(edge, edge + 0.07, hollow);
}

#endif
