// The pack's buffers, and how the G-buffer packs a surface.
//
// colortex0  the scene: light, before exposure and tone mapping (RGBA16F)
// colortex1  the surface's colour (sRGB) and what it is (MAT_)
// colortex2  its normals: the texture's in xy, the face's in zw (octahedral)
// colortex3  Minecraft's block light (x) and sky light (y), the corner shading (z), how much it glows (w)
// colortex4  how smooth (x) and how metallic (y) it is, how much light goes through it (z), and how much lighter or
//            darker the texel is than its texture on average (w, see drawing_code)
// colortex5  the lit scene before anything see-through is drawn, for the water's refraction (RGBA16F); its alpha says
//            where a mob or a boat is (SCENE_ENTITY)
// colortex6  the water's surface, for its reflection: its normal (xy, octahedral), how much it reflects (z), 1 (w)
// colortex7  motion vectors for DLSS: rg render pixels towards last frame, b what drew it, a whether it takes over
// colortex8  the water's reflection (program/water_reflect.csh, written as colorimg8): what each water pixel reflects
//            and how far away (rgb, a)
// colortex9  the light shafts under water (program/water_shafts.csh, written as colorimg9): at half the render size,
//            last frame's and this frame's taking turns in the top right and bottom left quarters
// colortex10 what shiny surfaces mirror (program/surface_reflect.csh, written as colorimg10), ready to add on
// colortex12 how much sunlight gets to each place in the air, and colortex13 the air summed up along each look (both
//            and their formats in lib/air.glsl)
/*
const int colortex0Format = RGBA16F;
const int colortex1Format = RGBA8;
const int colortex2Format = RGBA16;
const int colortex3Format = RGBA8;
const int colortex4Format = RGBA8;
const int colortex5Format = RGBA16F;
const int colortex6Format = RGBA16;
const int colortex7Format = RGBA16F;
const int colortex8Format = RGBA16F;
const int colortex9Format = RGBA16F;
const int colortex10Format = R11F_G11F_B10F;
const bool colortex0Clear = true;
const bool colortex1Clear = true;
const bool colortex2Clear = true;
const bool colortex3Clear = true;
const bool colortex4Clear = true;
const bool colortex5Clear = false;
const bool colortex6Clear = true;
const bool colortex7Clear = true;
const bool colortex8Clear = false;
const bool colortex9Clear = false;
const bool colortex10Clear = false;
const vec4 colortex0ClearColor = vec4(0.0, 0.0, 0.0, 0.0);
const vec4 colortex1ClearColor = vec4(0.0, 0.0, 0.0, 0.0);
const vec4 colortex6ClearColor = vec4(0.0, 0.0, 0.0, 0.0);
const vec4 colortex7ClearColor = vec4(0.0, 0.0, 0.0, 0.0);
const int shadowcolor0Format = RGBA8;
const bool shadowcolor0Clear = true;
const vec4 shadowcolor0ClearColor = vec4(1.0, 1.0, 1.0, 1.0);
const int shadowcolor1Format = R8;
const bool shadowcolor1Clear = true;
const vec4 shadowcolor1ClearColor = vec4(0.0, 0.0, 0.0, 0.0);
*/

#if !defined LIB_BUFFERS
#define LIB_BUFFERS

#include "/lib/common.glsl"

// What a G-buffer pixel is (colortex1's alpha, times 255).
#define MAT_NONE 0     // the sky
#define MAT_BLOCK 1
#define MAT_PLANT 2    // light goes through softly
#define MAT_LEAVES 3
#define MAT_ENTITY 4
#define MAT_HAND 5
#define MAT_LOD 6      // Distant Horizons
#define MAT_SELF_LIT 7 // particles and the like: lit by their own program, colortex0 holds the result
#define MAT_MACHINE 8  // Create's machines through Colorwheel
#define MAT_SNOW 9

#define SURFACE_ABOARD 128 // added to the material in colortex1's alpha for a ship's blocks

// colortex5's alpha where a mob or a boat is (1 on anything else, 0 on the sky): the programs that draw the world can't
// read the G-buffer's first four buffers under Iris, and water asks what lies right under it.
#define SCENE_ENTITY 0.5

struct Surface {
    vec3 albedo;    // linear
    int material;
    bool aboard;    // a ship's block: neither it nor the ship's lamps are in the block copy
    vec3 normal;    // the texture's, world space
    vec3 face;      // the face's
    float block;    // Minecraft's block light, 0..1
    float sky;      // Minecraft's sky light, 0..1
    float ao;       // Minecraft's corner shading
    float emission; // 0..1
    float smoothness;
    float metal;
    float subsurface;
    float drawing;  // the texel's brightness over its texture's average (linear; 1 where that isn't known)
};

// That ratio in the G-buffer: its logarithm, from a sixteenth to sixteen times.
float drawing_code(float ratio) {
    return clamp(log2(max(ratio, 1e-3)) / 8.0 + 0.5, 0.0, 1.0);
}

float drawing_ratio(float code) {
    return exp2((code - 0.5) * 8.0);
}

#endif
