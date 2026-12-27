// The tone curve and the grade (lib/post.glsl) as a table: every pixel of the window goes through them, and worked out each
// time they are most of the final pass. They depend on nothing but the colour that comes in (and the pack's own options),
// so program/grade.csh works them out once when the pack loads, for 64 steps of each of red, green and blue, and the final
// pass blends between the eight nearest. The steps follow the eye, close together in the dark. Against the real thing the
// picture is off by a tenth of one of the screen's 255 steps on average, by one and a half at worst.

#if !defined LIB_GRADE_TABLE
#define LIB_GRADE_TABLE

const float grade_steps = 64.0;
const float grade_top = 16.0;  // the brightest value in it: far past where the curve is white
const float grade_dark = 60.0; // how much closer the steps lie in the dark
const float grade_span = 9.9083924; // log2(1 + grade_top * grade_dark)

// A value (exposed light) as a place in the table, 0..1, and back.
vec3 grade_place(vec3 x) {
    return log2(1.0 + x * grade_dark) / grade_span;
}

vec3 grade_value(vec3 place) {
    return (exp2(place * grade_span) - 1.0) / grade_dark;
}

#if !defined WRITE_GRADE
uniform sampler3D cg_grade_tex;

// Exposed light (linear) as the screen shows it (sRGB).
vec3 graded(vec3 x) {
    x = max(x, 0.0);
    x *= min(1.0, grade_top / max(max(x.r, max(x.g, x.b)), 1e-5));
    return texture(cg_grade_tex, (grade_place(x) * (grade_steps - 1.0) + 0.5) / grade_steps).rgb;
}
#endif

#endif
