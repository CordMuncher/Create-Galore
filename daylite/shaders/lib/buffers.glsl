// The pack's buffers, and how the G-buffer packs a surface: 16 bytes a pixel in three buffers (Vector's take 28 in five),
// as writing and reading them is most of what a weak card does in a frame.
//
// colortex0  the scene: light, before exposure and tone mapping (RGBA16F)
// colortex2  x: the way it is lit from (its texture's normal, or its mass's), octahedral, 8 bits each; y: Minecraft's
//            block light and sky light; z: the corner shading, and its glow or how its texel stands out (see below);
//            w: how smooth it is, and how metallic, or for leaves and plants how much light goes through
// colortex4  the surface's colour (sRGB), and in alpha what it is (MAT_, 4 bits) and which way its face looks (3 bits),
//            and whether it is part of a ship (1 bit)
//            (4 and not 1, because Iris lets the programs that draw the world read colortex4 and up only, and water asks
//            what lies under it)
// colortex5  the lit scene before anything see-through and before the air, for what water shows of what is under it
// colortex7  motion vectors for DLSS: render pixels towards last frame, or one of the MOTION_ marks
/*
const int colortex0Format = RGBA16F;
const int colortex2Format = RGBA16;
const int colortex4Format = RGBA8;
const int colortex5Format = R11F_G11F_B10F;
const int colortex7Format = RG16F;
const bool colortex0Clear = true;
const bool colortex2Clear = false;
const bool colortex4Clear = true;
const bool colortex5Clear = false;
const bool colortex7Clear = true;
const vec4 colortex0ClearColor = vec4(0.0, 0.0, 0.0, 0.0);
const vec4 colortex4ClearColor = vec4(0.0, 0.0, 0.0, 0.0);
const vec4 colortex7ClearColor = vec4(30000.0, 0.0, 0.0, 0.0);
const int shadowcolor0Format = RGBA8;
const bool shadowcolor0Clear = true;
const vec4 shadowcolor0ClearColor = vec4(1.0, 1.0, 1.0, 1.0);
*/

#if !defined LIB_BUFFERS
#define LIB_BUFFERS

#include "/lib/common.glsl"

// What a G-buffer pixel is.
#define MAT_NONE 0     // the sky
#define MAT_BLOCK 1
#define MAT_PLANT 2    // light goes through softly
#define MAT_LEAVES 3
#define MAT_ENTITY 4
#define MAT_HAND 5
#define MAT_LOD 6      // Distant Horizons
#define MAT_LOD_LEAVES 7
#define MAT_MACHINE 8  // Create's machines through Colorwheel
#define MAT_SNOW 9

// What stands in colortex7 where a surface has no motion of its own to give.
#define MOTION_STILL 30000.0    // it stands still in the world: the camera's motion takes its depth (program/dlss.fsh)
#define MOTION_BEHIND 20000.0   // a particle: DLSS gets the surface behind it

struct Surface {
    vec3 albedo;    // linear
    int material;
    vec3 normal;    // the texture's (or, on plants, the way the plant is lit from), world space
    vec3 face;      // the face's (the same as normal where the face lies slanted)
    float block;    // Minecraft's block light, 0..1
    float sky;      // Minecraft's sky light, 0..1
    float ao;       // Minecraft's corner shading
    float emission; // 0..1
    float smoothness;
    float metal;
    float subsurface; // plants and leaves: how much light comes through
    float drawing;  // the texel's brightness over its texture's average (linear; 1 where that isn't known)
    bool aboard;    // part of a ship: neither it nor its lamps are in the Bridge's copy of the blocks
};

bool mat_thin(int material) {
    return material == MAT_PLANT || material == MAT_LEAVES || material == MAT_LOD_LEAVES;
}

// Two values of 8 bits in one of 16.
float pack_two(float a, float b) {
    return (floor(clamp(a, 0.0, 1.0) * 255.0 + 0.5) * 256.0 + floor(clamp(b, 0.0, 1.0) * 255.0 + 0.5)) / 65535.0;
}

vec2 unpack_two(float v) {
    float x = floor(v * 65535.0 + 0.5);
    float a = floor(x / 256.0);
    return vec2(a, x - a * 256.0) / 255.0;
}

// Which way a face looks: 0 slanted, 1 to 6 along the world's axes.
int face_code(vec3 n) {
    vec3 a = abs(n);
    if (max3(a) < 0.999) {
        return 0;
    }
    return a.x > 0.9 ? (n.x > 0.0 ? 1 : 2) : a.y > 0.9 ? (n.y > 0.0 ? 3 : 4) : (n.z > 0.0 ? 5 : 6);
}

vec3 face_of(int code, vec3 slanted) {
    switch (code) {
        case 1: return vec3(1.0, 0.0, 0.0);
        case 2: return vec3(-1.0, 0.0, 0.0);
        case 3: return vec3(0.0, 1.0, 0.0);
        case 4: return vec3(0.0, -1.0, 0.0);
        case 5: return vec3(0.0, 0.0, 1.0);
        case 6: return vec3(0.0, 0.0, -1.0);
        default: return slanted;
    }
}

// Nothing that glows needs to say how its texel stands out, so the two share 8 bits: the lower half the drawing (its
// logarithm, from an eighth to eight times), the upper half the glow.
float glow_code(float emission, float drawing) {
    float code = emission > 0.0 ? 128.0 + clamp(emission, 0.0, 1.0) * 127.0
                                : clamp(log2(max(drawing, 1e-3)) / 6.0 + 0.5, 0.0, 1.0) * 126.0;
    return floor(code + 0.5) / 255.0;
}

void read_glow_code(float code, out float emission, out float drawing) {
    float c = floor(code * 255.0 + 0.5);
    emission = max(c - 128.0, 0.0) / 127.0;
    drawing = c >= 128.0 ? 1.0 : exp2((c / 126.0 - 0.5) * 6.0);
}

// A surface into the two buffers. albedo: sRGB.
void write_surface(vec3 albedo, Surface s, out vec4 a, out vec4 b) {
    a = vec4(albedo, float(s.material | (face_code(s.face) << 4) | (s.aboard ? 128 : 0)) / 255.0);
    vec2 n = encode_normal(s.normal);
    b = vec4(pack_two(n.x, n.y), pack_two(s.block, s.sky), pack_two(s.ao, glow_code(s.emission, s.drawing)),
             pack_two(s.smoothness, mat_thin(s.material) ? s.subsurface : s.metal));
}

Surface read_surface(vec4 a, vec4 b) {
    Surface s;
    int what = int(a.a * 255.0 + 0.5);
    s.albedo = srgb_to_linear(a.rgb);
    s.material = what & 15;
    s.normal = decode_normal(unpack_two(b.x));
    s.face = face_of((what >> 4) & 7, s.normal);
    s.aboard = what >= 128;
    vec2 light = unpack_two(b.y);
    s.block = light.x;
    s.sky = light.y;
    vec2 c = unpack_two(b.z);
    s.ao = c.x;
    read_glow_code(c.y, s.emission, s.drawing);
    vec2 m = unpack_two(b.w);
    s.smoothness = m.x;
    bool thin = mat_thin(s.material);
    s.metal = thin ? 0.0 : m.y;
    s.subsurface = thin ? m.y : 0.0;
    return s;
}

#endif
