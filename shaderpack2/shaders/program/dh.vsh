// Distant Horizons past the render distance: its terrain into the G-buffer like Minecraft's own (the deferred pass
// lights it without the shadow map or the traced light, which don't reach that far), its water lit here, and its
// other objects (beacon beams, its clouds). Iris hands its projection over as gl_ProjectionMatrix; its motion
// vectors and DLSS depth come from its depth in the DLSS pass (see dlss.fsh).

#include "/lib/settings.glsl"
#include "/lib/motion.glsl"

out vec4 v_color;
out vec3 v_scene_pos;
out vec3 v_normal; // world space (Distant Horizons' terrain is never turned)
out vec2 v_light;  // block and sky light, 0..1
flat out int v_material; // what it is made of (Iris's DH_BLOCK_ numbers)

void main() {
    vec4 view_pos = gl_ModelViewMatrix * gl_Vertex;
    gl_Position = place_on_screen(gl_ProjectionMatrix * view_pos);
    v_scene_pos = view_to_scene(view_pos.xyz);

    v_normal = dot(gl_Normal, gl_Normal) > 1e-8 ? normalize(gl_Normal) : vec3(0.0, 1.0, 0.0);
    v_material = dhMaterialId;
    // Its colours are the blocks' own on every side: it asks Minecraft how dark a side is, and Iris answers "not at all"
    // for a pack that shades its faces itself (oldLighting = false in shaders.properties).
    v_color = gl_Color;
    // Iris gives its light at the lightmap's texel centres (level / 16 + 1 / 32).
    v_light = clamp((gl_MultiTexCoord1.xy - 1.0 / 32.0) * (16.0 / 15.0), 0.0, 1.0);
}
