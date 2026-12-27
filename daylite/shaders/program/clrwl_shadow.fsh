// Flywheel's material code cuts out what its textures leave open; the rest blocks the light.

#define PROGRAM_SHADOW
#include "/lib/settings.glsl"

uniform sampler2D gtexture;

in vec2 v_uv;

/* RENDERTARGETS: 1 */
layout(location = 0) out vec4 out_color;

void main() {
    vec4 color;
    vec2 light;
    float ao;
    vec4 overlay;
    clrwl_computeFragment(texture(gtexture, v_uv), color, light, ao, overlay);
    out_color = vec4(vec3(0.42), 7.0 / 255.0); // for the bounce light (lib/surroundings_by_land.glsl): brown and grey, all round
}
