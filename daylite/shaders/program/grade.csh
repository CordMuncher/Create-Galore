// The tone curve and the grade, worked out once for lib/grade_table.glsl.

#define WRITE_GRADE
#include "/lib/settings.glsl"
#include "/lib/post.glsl"
#include "/lib/grade_table.glsl"

layout(local_size_x = 4, local_size_y = 4, local_size_z = 4) in;
const ivec3 workGroups = ivec3(16, 16, 16);

layout(rgba16f) writeonly uniform image3D cg_grade_img;

void main() {
    ivec3 texel = ivec3(gl_GlobalInvocationID);
    vec3 x = grade_value(vec3(texel) / (grade_steps - 1.0));
    imageStore(cg_grade_img, texel, vec4(linear_to_srgb(grade(tone_curve(x))), 1.0));
}
