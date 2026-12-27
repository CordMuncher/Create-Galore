// After the DLSS point: the frame at the window's size, the exposure and the tone curve.
//
// The exposure is fixed (no eye adaptation: the image never brightens in a cave or dims in the sun by itself; the
// light levels carry day, night and caves), shifted by the EXPOSURE option. The curve is a film's: a soft toe, a
// straight middle, a long shoulder. The grade is the painter's (ART.md): greens part into warm and cool by their light,
// the darkest tones lean to indigo and the brightest to cream, and strong colours are held back before they shout.

#if !defined LIB_POST
#define LIB_POST

#include "/lib/settings.glsl"
#include "/lib/common.glsl"
#include "/lib/frame.glsl"

uniform sampler2D colortex0;

const float base_exposure = 1.2;

float exposure_scale() {
    return exp2(EXPOSURE) * base_exposure;
}

// Whether colortex0 holds the frame at the window's size (DLSS or FSR brought it up, or it was drawn full size),
// rather than in the lower left corner at the render size.
bool frame_full_size() {
    return cg_dlss_active > 0.5 || all(greaterThanEqual(render_scale(), vec2(1.0)));
}

// The frame at a point of the window (0..1), blended between texels.
vec3 frame_at(vec2 uv) {
    vec2 scale = frame_full_size() ? vec2(1.0) : render_scale();
    vec2 size = window_size() * scale;
    vec2 p = clamp(uv * size, vec2(0.5), size - 0.5);
    return texture(colortex0, p / window_size()).rgb;
}

// --- The picture's colours (ART.md: light is warm, shade is coloured, nothing is neon) -------------------------------

// Linear light to and from OKLab (Bjorn Ottosson's space): L how light a colour looks (0..1), a and b its colour, so
// the grade can turn a hue or hold back a strong colour without changing how light it looks.
vec3 linear_to_oklab(vec3 c) {
    vec3 lms = vec3(dot(c, vec3(0.4122214708, 0.5363325363, 0.0514459929)),
                    dot(c, vec3(0.2119034982, 0.6806995451, 0.1073969566)),
                    dot(c, vec3(0.0883024619, 0.2817188376, 0.6299787005)));
    lms = pow(max(lms, 0.0), vec3(1.0 / 3.0));
    return vec3(dot(lms, vec3(0.2104542553, 0.7936177850, -0.0040720468)),
                dot(lms, vec3(1.9779984951, -2.4285922050, 0.4505937099)),
                dot(lms, vec3(0.0259040371, 0.7827717662, -0.8086757660)));
}

vec3 oklab_to_linear(vec3 lab) {
    vec3 lms = vec3(lab.x + 0.3963377774 * lab.y + 0.2158037573 * lab.z,
                    lab.x - 0.1055613458 * lab.y - 0.0638541728 * lab.z,
                    lab.x - 0.0894841775 * lab.y - 1.2914855480 * lab.z);
    lms = lms * lms * lms;
    return vec3(dot(lms, vec3(4.0767416621, -3.3077115913, 0.2309699292)),
                dot(lms, vec3(-1.2684380046, 2.6097574011, -0.3413193965)),
                dot(lms, vec3(-0.0041960863, -0.7034186147, 1.7076147010)));
}

// The tone curve, per value: a soft toe (shade keeps its drawing instead of sinking to black), a straight middle and
// a long shoulder that never quite burns out (after Hajime Uchimura's curve).
vec3 tone_channel(vec3 x) {
    const float m = 0.20; // where the straight part starts
    const float a = 1.0;  // its slope
    const float l = 0.32; // how long it is
    const float c = 1.22; // the toe's strength
    const float l0 = (1.0 - m) * l / a;
    const float s0 = m + l0;
    const float s1 = m + a * l0;
    const float c2 = a / (1.0 - s1);
    vec3 toe = m * pow(max(x, 0.0) / m, vec3(c));
    vec3 straight = m + a * (x - m);
    vec3 shoulder = 1.0 - (1.0 - s1) * exp(-c2 * (x - s0));
    vec3 w0 = 1.0 - smoothstep(0.0, m, x);
    vec3 w2 = step(s0, x);
    return toe * w0 + straight * (1.0 - w0 - w2) + shoulder * w2;
}

vec3 tone_curve(vec3 x) {
    x = max(x, 0.0);
    // A little of each colour in the others first, so a strong light goes towards a pale version of itself instead of
    // sticking at one pure channel.
    const float mix_in = 0.06;
    x = mix(x, vec3(luminance(x)), mix_in);
    vec3 y = tone_channel(x);
    // Half of the curve on the brightness alone, so sunlit colours keep their hue.
    float l = luminance(x);
    vec3 same_hue = x * (luminance(tone_channel(vec3(l))) / max(l, 1e-5));
    same_hue /= max(1.0, max3(same_hue));
    return mix(y, same_hue, 0.35);
}

// The grade, on the finished picture (linear, 0..1).
vec3 grade(vec3 c) {
    vec3 lab = linear_to_oklab(clamp(c, 0.0, 1.0));
    float L = lab.x;
    float chroma = length(lab.yz);
    float hue = atan(lab.z, lab.y); // red 0.5, yellow 1.9, green 2.5, blue -1.6
    // Greens part by light: towards yellow in the sun, towards blue-green in the shade.
    float green = exp(-sqr((hue - 2.35) / 0.42)) * smoothstep(0.02, 0.07, chroma);
    hue += green * mix(0.1, -0.24, smoothstep(0.3, 0.78, L));
    // Colour lives in the middle: a little more there, less in the brightest and the darkest.
    chroma *= mix(0.86, 1.2, smoothstep(0.12, 0.45, L) * (1.0 - smoothstep(0.75, 0.98, L)));
    // Past this strength it only creeps up (nothing goes neon; lamps and flowers still sing). Greens stop sooner: there
    // is so much of them that a strong one shouts over everything else.
    float knee = mix(0.16, 0.115, green);
    chroma = chroma > knee ? knee + (chroma - knee) / (1.0 + (chroma - knee) * (4.0 + 14.0 * green)) : chroma;
    chroma *= SATURATION;
    vec2 ab = chroma * vec2(cos(hue), sin(hue));
    // The darkest tones lean to indigo, the brightest to cream.
    ab += vec2(0.002, -0.014) * (1.0 - smoothstep(0.05, 0.42, L)) * smoothstep(0.0, 0.08, L);
    ab += vec2(0.002, 0.012) * smoothstep(0.72, 0.97, L);
    return clamp(oklab_to_linear(vec3(L, ab)), 0.0, 1.0);
}

#endif
