#!/usr/bin/env python3
"""Keeps the files Daylite shares with Vector (shaderpack2/) the same as Vector's.

The two packs draw the same picture (shaderpack2/ART.md) and answer to the same machines, so what decides the look and
the reactions (the painted sky's colours, the light's colours, the grade, the gusts, what a propeller does to
water) is one set of files, Vector's, copied here as it is. What costs Vector its time (the traced light, the clouds, the
air, the reflections) is Daylite's own and not in this list. Some shared files include a library that Daylite has under
the same name but wrote anew: settings, buffers, data, world and trace.

    python3 daylite/shared.py            # copies them over
    python3 daylite/shared.py --check    # only says whether they are the same

To change a shared file for Daylite alone, take it off the list first and say in its head comment how it differs."""
import filecmp, shutil, sys
from pathlib import Path

HERE = Path(__file__).resolve().parent
VECTOR = HERE.parent / "shaderpack2" / "shaders"
OURS = HERE / "shaders"

SHARED = """
block.properties item.properties entity.properties dimension.properties create_galore_dlss.properties

lib/common.glsl lib/view.glsl lib/frame.glsl lib/motion.glsl lib/blocks.glsl lib/globals.glsl lib/lighting.glsl
lib/post.glsl lib/bad_frame.glsl lib/eyes.glsl
lib/gust.glsl lib/wind.glsl lib/foliage.glsl lib/plants.glsl lib/wash.glsl
lib/sky.glsl lib/sky_mirror.glsl lib/sky_paint.glsl lib/weather.glsl lib/haze.glsl lib/realm_air.glsl
lib/waves.glsl lib/water_shade.glsl lib/water_color.glsl lib/water.glsl lib/foam.glsl lib/wakes.glsl lib/movers.glsl lib/water_wash.glsl
lib/far_shadow.glsl lib/far_slope.glsl lib/far_lights.glsl lib/lava_crust.glsl lib/surface.glsl lib/surface_light.glsl

program/fullscreen.vsh program/frame.csh program/wakes.csh program/far_shadow.csh

textures/moon.png textures/moon.png.mcmeta
textures/water_waves.dat textures/water_waves.dat.mcmeta textures/water_curve.dat textures/water_curve.dat.mcmeta
textures/cloud_noise.dat textures/cloud_noise.dat.mcmeta textures/cloud_field.dat textures/cloud_field.dat.mcmeta
textures/cloud_streaks.dat
""".split()


def main():
    check = "--check" in sys.argv[1:]
    differs = [f for f in SHARED if not (OURS / f).is_file() or not filecmp.cmp(VECTOR / f, OURS / f, shallow=False)]
    if check:
        for f in differs:
            print("%s isn't the same as Vector's" % f, file=sys.stderr)
        sys.exit(1 if differs else 0)
    for f in differs:
        (OURS / f).parent.mkdir(parents=True, exist_ok=True)
        shutil.copyfile(VECTOR / f, OURS / f)
    print("copied %d files" % len(differs) if differs else "the shared files are the same")


if __name__ == "__main__":
    main()
