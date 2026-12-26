#!/usr/bin/env python3
"""Paints the high thin clouds (cirrus in lib/clouds.glsl) and writes shaders/textures/cloud_streaks.dat, made the same way
each time (a fixed seed), so the file only changes when this script does.

A sheet 4096 blocks across that repeats seamlessly, 1024 x 1024 R8 (4 blocks a texel, x along a row): dry brush strokes.
Each is a bundle of fine bristles that follow one slow bend together, thick where the brush was set down, hooked there,
and thinning out to nothing along the wind; a few strokes to the sheet, in loose families, with bare sky between.

    python3 shaderpack2/tools/cloud_streaks.py     # needs numpy, a few seconds
"""

from pathlib import Path

import numpy as np

OUT = Path(__file__).resolve().parent.parent / "shaders" / "textures" / "cloud_streaks.dat"
N = 1024
CELL = 4.0  # blocks a texel
SEED = 21


def main():
    rng = np.random.default_rng(SEED)
    sheet = np.zeros((N, N))
    families = []
    while len(families) < 6:
        p = rng.uniform(0, N, 2)
        if all(np.hypot(*((p - q + N / 2) % N - N / 2)) > 330 for q in families):
            families.append(p)
    for family in families:
        turn = rng.normal(0.0, 0.18)  # each family its own way, a little, and one bend for all of it
        family_bend = rng.normal(0.0, 0.45)
        family_hook = rng.uniform(0.4, 1.0) * rng.choice([-1.0, 1.0])
        for _ in range(rng.integers(2, 5)):
            start = family + rng.normal(0.0, 1.0, 2) * (110.0, 70.0)
            length = rng.uniform(220.0, 460.0)
            width = rng.uniform(22.0, 52.0)
            bend = family_bend + rng.normal(0.0, 0.1)
            wave = rng.uniform(0.0, 6.28)
            hook = family_hook * rng.uniform(0.7, 1.3)
            strength = rng.uniform(0.45, 1.0)
            for _ in range(int(width * 2.6)):
                off = rng.normal(0.0, 0.5) * width
                late = rng.uniform(0.0, 0.35) + 0.25 * abs(off) / width
                reach = rng.uniform(0.45, 0.95)
                ink = strength * rng.uniform(0.25, 1.0) * np.exp(-(off / width) ** 2)
                s = np.arange(0.0, 1.45, 0.8 / length)  # along the stroke
                on = np.clip((s - late) / 0.12, 0, 1) * np.clip((late + reach - s) / (0.8 * reach), 0, 1) ** 1.6
                # The way the brush goes: a slow bend, and a hook where it was set down.
                way = turn + bend * (s - 0.3) + 0.12 * np.sin(5.0 * s + wave) + hook * np.exp(-s / 0.16)
                step = 0.8
                x = start[0] + np.cumsum(np.cos(way)) * step - np.sin(way) * off * (0.55 + 0.9 * s)
                y = start[1] + np.cumsum(np.sin(way)) * step + np.cos(way) * off * (0.55 + 0.9 * s)
                keep = on > 0.0
                x, y, on = x[keep], y[keep], on[keep] * ink
                x0, y0 = np.floor(x), np.floor(y)
                fx, fy = x - x0, y - y0
                for dx, dy, w in ((0, 0, (1 - fx) * (1 - fy)), (1, 0, fx * (1 - fy)), (0, 1, (1 - fx) * fy), (1, 1, fx * fy)):
                    np.add.at(sheet, ((y0 + dy).astype(int) % N, (x0 + dx).astype(int) % N), on * w)
    # The bristles stay as fine as the sheet holds them, over a thin soft veil: softer, a stroke reads as a smear.
    k = np.fft.fftfreq(N)[:, None] ** 2 + np.fft.rfftfreq(N)[None, :] ** 2
    f = np.fft.rfft2(sheet)

    def blur(sigma):
        return np.maximum(np.fft.irfft2(f * np.exp(-2.0 * (np.pi * sigma) ** 2 * k), s=(N, N)), 0.0)

    ink = 0.85 * blur(0.7) + 0.3 * blur(7.0)
    ink = 1.0 - np.exp(-ink * 0.8)
    data = np.round(np.clip(ink, 0.0, 1.0) * 255.0).astype(np.uint8)
    OUT.write_bytes(data.tobytes())
    print("wrote %s (%d bytes), %.0f%% of the sheet painted" % (OUT, data.nbytes, 100.0 * np.mean(ink > 0.08)))
    return data


if __name__ == "__main__":
    main()
