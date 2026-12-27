// Distant Horizons past the render distance: its terrain into the G-buffer like Minecraft's own (the deferred pass
// lights it without the shadow map or the traced light, which don't reach that far), its water lit here, and its
// other objects (beacon beams, its clouds). Iris hands its projection over as gl_ProjectionMatrix; its motion
// vectors and DLSS depth come from its depth in the DLSS pass (see dlss.fsh).

// (Not where the processor draws, as in the rig, whose renderer Iris knows no name for: there it takes a slower way.)
#if (defined PROGRAM_DH_TERRAIN || defined PROGRAM_DH_WATER) && defined MC_GL_ARB_cull_distance && !defined MC_GL_RENDERER_OTHER
#extension GL_ARB_cull_distance : enable
#define SKIP_NEAR
#endif

#include "/lib/settings.glsl"
#include "/lib/motion.glsl"

out vec4 v_color;
out vec3 v_scene_pos;
out vec3 v_normal; // world space (Distant Horizons' terrain is never turned)
out vec2 v_light;  // block and sky light, 0..1
flat out int v_material; // what it is made of (Iris's DH_BLOCK_ numbers)

#ifdef SKIP_NEAR
// Distant Horizons draws its land and water under Minecraft's own chunks too (half of all the triangles in a frame), and
// dh.fsh throws that away pixel by pixel. A triangle with all its corners inside that round is all inside it, so the card
// can drop it whole.
uniform float far; // the render distance in blocks
out float gl_CullDistance[1];
#endif

void main() {
    vec4 view_pos = gl_ModelViewMatrix * gl_Vertex;
    gl_Position = place_on_screen(gl_ProjectionMatrix * view_pos);
    v_scene_pos = view_to_scene(view_pos.xyz);

#ifdef SKIP_NEAR
#ifdef PROGRAM_DH_WATER
    gl_CullDistance[0] = length(v_scene_pos.xz) - (far - 16.0) / 1.5; // (dh_water_takes measures up to so much further)
#else
    gl_CullDistance[0] = length(v_scene_pos.xz) - (far - 16.0);
#endif
#endif

    v_normal = dot(gl_Normal, gl_Normal) > 1e-8 ? normalize(gl_Normal) : vec3(0.0, 1.0, 0.0);
    v_material = dhMaterialId;
    // Its colours are the blocks' own on every side: it asks Minecraft how dark a side is, and Iris answers "not at all"
    // for a pack that shades its faces itself (oldLighting = false in shaders.properties).
    v_color = gl_Color;
    // Iris gives its light at the lightmap's texel centres (level / 16 + 1 / 32).
    v_light = clamp((gl_MultiTexCoord1.xy - 1.0 / 32.0) * (16.0 / 15.0), 0.0, 1.0);
}
