#!/usr/bin/env python3
"""The sky's paint box: what colour the sky, the clouds' sunlight and the clouds' shade are at each hour, written down as
they should look on the finished screen (sRGB, as in ART.md), and turned into the light the shaders have to put out so
that the bloom, the exposure, the tone curve and the grade (lib/post.glsl) bring it there. Writes shaders/lib/sky_paint.glsl. Run
it again after a change to the colours here or to lib/post.glsl's exposure (read from there), curve or grade (copied
below: finished).

    python3 shaderpack2/tools/sky_paint.py     # needs numpy, ten seconds"""

import re
from pathlib import Path

import numpy as np

SHADERS = Path(__file__).resolve().parent.parent / "shaders"
OUT = SHADERS / "lib" / "sky_paint.glsl"

# How high the sun is (degrees) at each hour, highest first.
HOURS = [("noon", 50.0), ("afternoon", 28.0), ("gold", 13.0), ("sunset", 0.0), ("dusk", -5.0), ("blue hour", -9.5),
         ("night", -18.0)]
# How high over the horizon (degrees) the sky's colours stand.
HEIGHTS = [0.0, 6.0, 16.0, 38.0, 90.0]
# The sky on the sun's side and across from it, from the horizon up. The evening's.
SKY = {
    "noon": ([(222, 224, 214), (184, 209, 222), (124, 170, 220), (66, 118, 200), (46, 96, 182)],
             [(208, 219, 219), (164, 199, 226), (104, 155, 216), (56, 107, 192), (46, 96, 182)]),
    "afternoon": ([(234, 220, 194), (208, 212, 208), (152, 186, 214), (80, 130, 200), (44, 91, 174)],
                  [(200, 210, 218), (162, 193, 221), (108, 155, 210), (60, 109, 189), (44, 91, 174)]),
    "gold": ([(255, 196, 108), (255, 202, 128), (240, 202, 158), (138, 152, 184), (58, 90, 158)],
             [(198, 184, 202), (190, 186, 212), (144, 164, 208), (82, 116, 184), (52, 86, 158)]),
    "sunset": ([(255, 152, 74), (255, 178, 110), (238, 160, 142), (150, 126, 174), (64, 80, 144)],
               [(124, 122, 166), (194, 146, 174), (158, 140, 186), (94, 106, 168), (60, 76, 140)]),
    "dusk": ([(240, 118, 68), (230, 132, 106), (166, 104, 138), (82, 78, 134), (38, 50, 104)],
             [(62, 72, 120), (92, 84, 136), (82, 80, 138), (52, 62, 118), (36, 48, 100)]),
    "blue hour": ([(160, 112, 114), (116, 92, 124), (64, 70, 122), (36, 52, 104), (22, 34, 78)],
                  [(36, 52, 92), (36, 52, 96), (31, 46, 94), (25, 40, 86), (20, 32, 74)]),
    "night": ([(36, 52, 86), (30, 45, 80), (24, 37, 71), (17, 28, 59), (13, 21, 47)],
              [(36, 52, 86), (30, 45, 80), (24, 37, 71), (17, 28, 59), (13, 21, 47)]),
}
# The morning's, where it isn't the same: washed air, so gold by the sun and a clear cool blue away from it. The third
# row is the rose between the two, a narrow band.
BAND = 0.4  # where it lies, 0 across from the sun and 1 on its side
MORNING_SKY = {
    "afternoon": ([(240, 226, 192), (212, 217, 206), (152, 190, 217), (78, 133, 204), (43, 95, 181)],
                  [(192, 213, 226), (152, 192, 226), (100, 154, 216), (56, 110, 195), (43, 95, 181)],
                  [(224, 217, 212), (186, 203, 216), (124, 170, 215), (67, 121, 199), (43, 95, 181)]),
    "gold": ([(255, 214, 128), (255, 216, 142), (236, 212, 168), (124, 160, 200), (48, 94, 172)],
             [(170, 196, 222), (146, 183, 222), (108, 154, 212), (62, 112, 190), (46, 90, 170)],
             [(246, 196, 178), (232, 192, 188), (172, 176, 204), (88, 134, 196), (47, 92, 171)]),
    "sunset": ([(255, 178, 88), (255, 196, 116), (242, 190, 150), (142, 148, 184), (58, 88, 156)],
               [(118, 142, 186), (146, 162, 200), (128, 154, 202), (82, 114, 180), (54, 84, 152)],
               [(238, 158, 138), (232, 162, 152), (184, 158, 182), (104, 124, 180), (56, 86, 154)]),
    "dusk": ([(242, 142, 78), (228, 154, 118), (152, 130, 154), (74, 90, 144), (34, 54, 110)],
             [(56, 78, 128), (72, 92, 144), (66, 88, 144), (46, 68, 126), (32, 50, 104)],
             [(172, 112, 122), (150, 114, 138), (100, 102, 146), (58, 78, 134), (33, 52, 107)]),
    "blue hour": ([(152, 124, 124), (106, 104, 132), (58, 76, 126), (32, 54, 106), (20, 35, 80)],
                  [(36, 54, 94), (36, 54, 98), (31, 48, 96), (24, 41, 87), (19, 33, 75)],
                  [(86, 80, 108), (68, 74, 112), (44, 60, 110), (28, 47, 96), (20, 34, 78)]),
}
# The clouds: a side straight in the sun, and the shade. At night the moon's, full.
LIT = {"noon": (255, 250, 238), "afternoon": (255, 245, 226), "gold": (255, 224, 164), "sunset": (255, 176, 118),
       "dusk": (222, 112, 104), "blue hour": (96, 92, 140), "night": (112, 130, 172)}
SHADE = {"noon": (144, 160, 208), "afternoon": (142, 155, 204), "gold": (146, 144, 190), "sunset": (120, 102, 152),
         "dusk": (70, 66, 112), "blue hour": (34, 44, 84), "night": (28, 39, 68)}
MORNING_LIT = {"afternoon": (255, 246, 226), "gold": (255, 236, 196), "sunset": (255, 198, 144), "dusk": (218, 130, 112)}
MORNING_SHADE = {"afternoon": (138, 157, 206), "gold": (134, 150, 198), "sunset": (110, 114, 164), "dusk": (62, 72, 120)}


def srgb_to_linear(c):
    c = np.asarray(c, float)
    return np.where(c <= 0.04045, c / 12.92, ((c + 0.055) / 1.055) ** 2.4)


def smoothstep(a, b, x):
    t = np.clip((x - a) / (b - a), 0.0, 1.0)
    return t * t * (3.0 - 2.0 * t)


LUMA = np.array([0.2126, 0.7152, 0.0722])
M1 = np.array([[0.4122214708, 0.5363325363, 0.0514459929], [0.2119034982, 0.6806995451, 0.1073969566],
               [0.0883024619, 0.2817188376, 0.6299787005]])
M2 = np.array([[0.2104542553, 0.7936177850, -0.0040720468], [1.9779984951, -2.4285922050, 0.4505937099],
               [0.0259040371, 0.7827717662, -0.8086757660]])


EXPOSURE = float(re.search(r"const float base_exposure = ([0-9.]+);",
                           (SHADERS / "lib" / "post.glsl").read_text()).group(1))


BLOOM = 0.08  # its share, as in program/final.fsh


def tone_channel(x):
    m, l, c = 0.20, 0.32, 1.22
    l0 = (1.0 - m) * l
    s0 = m + l0
    c2 = 1.0 / (1.0 - s0)
    toe = m * (np.maximum(x, 0.0) / m) ** c
    shoulder = 1.0 - (1.0 - s0) * np.exp(-c2 * (x - s0))
    w0 = 1.0 - smoothstep(0.0, m, x)
    w2 = (x >= s0).astype(float)
    return toe * w0 + x * (1.0 - w0 - w2) + shoulder * w2


def finished(x, around):
    """lib/post.glsl's exposure, tone_curve and grade, after program/final.fsh's bloom, which lays a little of the light
    around over everything."""
    x = np.maximum(x, 0.0)
    x = (x + BLOOM * (around * np.array([1.08, 1.0, 0.9]) - x)) * EXPOSURE
    x = x * 0.94 + 0.06 * (x @ LUMA)
    y = tone_channel(x)
    l = x @ LUMA
    same = x * (tone_channel(np.array([l]))[0] / max(l, 1e-5))
    same = same / max(1.0, same.max())
    c = np.clip(y * 0.65 + same * 0.35, 0.0, 1.0)
    lab = M2 @ np.cbrt(np.maximum(M1 @ c, 0.0))
    L = lab[0]
    chroma = np.hypot(lab[1], lab[2])
    hue = np.arctan2(lab[2], lab[1])
    green = np.exp(-((hue - 2.35) / 0.42) ** 2) * smoothstep(0.02, 0.07, chroma)
    hue += green * (0.1 + (-0.24 - 0.1) * smoothstep(0.3, 0.78, L))
    chroma *= 0.86 + (1.2 - 0.86) * smoothstep(0.12, 0.45, L) * (1.0 - smoothstep(0.75, 0.98, L))
    knee = 0.16 + (0.115 - 0.16) * green
    if chroma > knee:
        chroma = knee + (chroma - knee) / (1.0 + (chroma - knee) * (4.0 + 14.0 * green))
    ab = chroma * np.array([np.cos(hue), np.sin(hue)])
    ab += np.array([0.002, -0.014]) * (1.0 - smoothstep(0.05, 0.42, L)) * smoothstep(0.0, 0.08, L)
    ab += np.array([0.002, 0.012]) * smoothstep(0.72, 0.97, L)
    lms = np.linalg.inv(M2) @ np.array([L, *ab])
    return np.linalg.inv(M1) @ lms ** 3


def light_for(srgb, around=np.zeros(3)):
    """The light that ends up as that colour: Gauss-Newton on the cube roots, held to what the curve can reach."""
    want = np.cbrt(np.minimum(srgb_to_linear(np.array(srgb) / 255.0), 0.955))
    x = np.maximum(srgb_to_linear(np.array(srgb) / 255.0), 1e-4)
    best, best_error = x, 1e9
    for _ in range(80):
        r = np.cbrt(np.maximum(finished(x, around), 0.0)) - want
        if (r @ r) < best_error:
            best, best_error = x, r @ r
        J = np.empty((3, 3))
        for k in range(3):
            y = x.copy()
            y[k] *= 1.001
            J[:, k] = (np.cbrt(np.maximum(finished(y, around), 0.0)) - want - r) / 0.001  # per e-fold
        step = np.linalg.solve(J.T @ J + 1e-4 * np.eye(3), J.T @ r)
        x = np.clip(x * np.exp(-np.clip(step, -0.4, 0.4)), 1e-5, 2.6)
    return best, np.sqrt(best_error)


def hour_colours(hour, morning):
    """An hour's sky (the sun's side, across from it, and the band between the two or None), its clouds' lit side and
    their shade."""
    sky = SKY[hour]
    lit, shade = LIT[hour], SHADE[hour]
    if morning:
        sky, lit, shade = MORNING_SKY.get(hour, sky), MORNING_LIT.get(hour, lit), MORNING_SHADE.get(hour, shade)
    return sky[0], sky[1], sky[2] if len(sky) > 2 else None, lit, shade


def main():
    near, away, band, lit, shade = [], [], [], [], []
    for morning in (False, True):
        for hour, _ in HOURS:
            sky = hour_colours(hour, morning)
            # What the bloom lays over it: the middle of that hour's sky, most of which is in it.
            around = np.mean([light_for(c)[0] for side in sky[:2] for c in side[1:4]], axis=0)

            def light(c):
                v, error = light_for(c, around)
                if error > 0.02:
                    print("%s%s %s: off by %.3f" % (hour, " (morning)" if morning else "", c, error))
                return v

            n, a = [light(c) for c in sky[0]], [light(c) for c in sky[1]]
            near += n
            away += a
            # The band is kept as what it adds to an even mix of the two sides where it lies.
            band += [light(c) - (BAND * u + (1.0 - BAND) * v) for c, u, v in zip(sky[2], n, a)] if sky[2] else [np.zeros(3)] * len(n)
            lit.append(light(sky[3]))
            shade.append(light(sky[4]))

    out = ["// The sky's colours by the hour, as light. Written by tools/sky_paint.py from the colours they should have on the",
           "// finished screen: change them there. Every table has the evening's hours first, then the morning's.", "",
           "#if !defined LIB_SKY_PAINT", "#define LIB_SKY_PAINT", ""]
    out.append("const int paint_hours = %d;" % len(HOURS))
    out.append("const int paint_heights = %d;" % len(HEIGHTS))
    out.append("// The sine of the sun's height at each hour: %s." % ", ".join("%s %g" % h for h in HOURS))
    out.append("const float paint_sun[paint_hours] = float[](%s);" % ", ".join("%.5f" % np.sin(np.radians(d)) for _, d in HOURS))
    out.append("// How high in the sky each colour stands (the square root of the share of the way up).")
    out.append("const float paint_height[paint_heights] = float[](%s);" % ", ".join("%.4f" % np.sqrt(h / 90.0) for h in HEIGHTS))
    out.append("// Where between the far side (0) and the sun's (1) the morning's rose band lies.")
    out.append("const float paint_band_at = %.2f;" % BAND)

    def table(name, comment, lights):
        out.append("// " + comment)
        lights = ["vec3(%s)" % ", ".join("%.4f" % (x + 0.0) for x in np.round(v, 4)) for v in lights]
        lines = [", ".join(lights[i:i + 3]) for i in range(0, len(lights), 3)]
        out.append("const vec3 %s[%d] = vec3[](\n    %s);" % (name, len(lights), ",\n    ".join(lines)))

    table("paint_near", "The sky on the sun's side, hour by hour, from the horizon up.", near)
    table("paint_away", "Across from it.", away)
    table("paint_band", "And what the band between the two adds to an even mix of them.", band)
    table("paint_lit", "The clouds' lit side.", lit)
    table("paint_shade", "And their shade.", shade)
    out += ["", "#endif", ""]
    OUT.write_text("\n".join(out))
    print("wrote %s" % OUT)


if __name__ == "__main__":
    main()
