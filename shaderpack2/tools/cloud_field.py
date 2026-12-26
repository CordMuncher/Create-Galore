#!/usr/bin/env python3
"""Models the clouds (lib/clouds.glsl) and bakes them into shaders/textures/cloud_field.dat, made the same way each
time (a fixed seed), so the file only changes when this script does.

The sky is a cloudscape 4096 blocks across that repeats seamlessly: a few hundred cumulus, each built the way a real
one heaps up. A cloud is a cluster of turrets standing on one flat base, the tallest near its middle; each turret is
a stack of round bubbles, and each bubble carries smaller bubbles on its upper side (the finest ones, a few blocks
across, are added while drawing, from the noise volume). Clouds come in groups with clear sky between.

What is stored is not the clouds themselves but how far each point is from them (blocks), so a look through the sky
can cross clear air in long strides, finds a cloud's surface exactly, and sees the same cloud in every frame. Each
cloud also has a rank: the distance to it has GROW * rank added, and the weather says up to which value a point is
cloud. So with little cover only the lowest ranked clouds are there; as it rises they swell and the next ones grow
from small puffs, smoothly.

cloud_field.dat, 512 x 24 x 512 R8 (x, up, z; 8 blocks a texel): (value + LOW) / (LOW + HIGH), 0..1. Texel row j is
8 * (j + 0.5) - FLOOR blocks over the base.

    python3 shaderpack2/tools/cloud_field.py     # needs numpy, a minute or two
"""

from pathlib import Path

import numpy as np

OUT = Path(__file__).resolve().parent.parent / "shaders" / "textures" / "cloud_field.dat"
SPAN = 4096.0           # blocks before it repeats
CELL = 8.0              # blocks a texel
N = int(SPAN / CELL)
ROWS = 24
FLOOR = 8.0             # blocks under the base where the lowest row's texels start
LOW, HIGH = 40.0, 88.0  # what the bytes reach, inside and outside (lib/clouds.glsl cloud_field_low, cloud_field_high)
GROW = 48.0             # blocks (lib/clouds.glsl cloud_grow)
SEED = 83


def bubbles_of(rng, width):
    """One cloud's bubbles (x, height, z, radius), its middle at 0 and its base at height 0."""
    out = []
    # Its footprint: turrets round a line, so clouds are longer than they are wide, each its own way.
    along = rng.uniform(0.0, np.pi)
    axis = np.array([np.cos(along), np.sin(along)])
    side = np.array([-axis[1], axis[0]])
    stretch = rng.uniform(1.0, 1.7)
    height = min(width * rng.uniform(0.65, 1.15), 150.0)  # the tallest turret's top
    turrets = int(np.clip(4 + (width / 22.0) ** 1.3, 4, 34))
    for k in range(turrets):
        r = np.sqrt((k + 0.4) / turrets)
        a = k * 2.39996 + rng.uniform(-0.5, 0.5)
        at = axis * (r * np.cos(a) * width * stretch) + side * (r * np.sin(a) * width * 0.75)
        # Tall in the middle, low at the rim, and no two alike.
        top = height * (1.0 - 0.8 * r ** 1.4) * rng.uniform(0.6, 1.05)
        radius = np.clip(width * rng.uniform(0.24, 0.4) * (1.0 - 0.45 * r), 12.0, 46.0)
        top = max(top, radius * 0.7)
        # A stack of bubbles from the base up, narrowing, each a little off the one under it.
        y = radius * 0.25
        x, z = at
        while True:
            out.append((x, y, z, radius))
            children = 7 if radius > 20.0 else 4
            for c in range(children):
                ca = c * 2.39996 + rng.uniform(0.0, 6.28)
                up = rng.uniform(0.0, 0.95)
                flat = np.sqrt(1.0 - up * up)
                cr = radius * rng.uniform(0.32, 0.52)
                d = radius * rng.uniform(0.78, 0.95)
                out.append((x + np.cos(ca) * flat * d, y + up * d, z + np.sin(ca) * flat * d, max(cr, 8.0)))
            if y + radius >= top:
                break
            y += radius * rng.uniform(0.65, 0.9)
            x += rng.uniform(-0.3, 0.3) * radius
            z += rng.uniform(-0.3, 0.3) * radius
            radius = max(radius * rng.uniform(0.78, 0.95), 11.0)
    return np.array(out)


def wrapped(d):
    return d - SPAN * np.round(d / SPAN)


def main():
    rng = np.random.default_rng(SEED)
    # Where the groups are (smooth waves that repeat), so clouds gather with clear sky between.
    waves = []
    for _ in range(14):
        k = rng.integers(-4, 5, size=2)
        if np.any(k):
            waves.append((k, rng.uniform(0, 6.28), 1.0 / (1.0 + np.hypot(*k))))

    def crowd(p):
        return sum(w * np.sin(2 * np.pi * (p @ k) / SPAN + ph) for k, ph, w in waves) / 1.6

    # The clouds, the widest first, none in another's place.
    clouds = []
    for width in np.sort(np.clip(rng.lognormal(np.log(46.0), 0.55, size=420), 20.0, 150.0))[::-1]:
        for _ in range(60):
            p = rng.uniform(0.0, SPAN, size=2)
            if rng.random() > 1.0 / (1.0 + np.exp(-3.0 * crowd(p))):
                continue
            if all(np.hypot(*wrapped(p - q)) > 0.95 * (width + w) for q, w, _ in clouds):
                clouds.append((p, width, None))
                break
    # The ranks, evenly spread: where clouds crowd they come first, and big ones a little before small ones.
    score = np.array([crowd(p) * 0.6 + 0.004 * w + rng.normal() * 0.45 for p, w, _ in clouds])
    rank = np.empty(len(clouds))
    rank[np.argsort(-score)] = (np.arange(len(clouds)) + 0.5) / len(clouds)
    print("%d clouds" % len(clouds))

    field = np.full((N, ROWS, N), HIGH + GROW, np.float32)  # z, up, x
    ys = (np.arange(ROWS) + 0.5) * CELL - FLOOR
    total = 0
    for (p, width, _), rk in zip(clouds, rank):
        bubbles = bubbles_of(rng, width)
        total += len(bubbles)
        reach = np.max(np.hypot(bubbles[:, 0], bubbles[:, 2]) + bubbles[:, 3]) + HIGH
        n = int(np.ceil(reach / CELL)) + 1
        c = np.floor(p / CELL).astype(int)
        ix = np.arange(c[0] - n, c[0] + n + 1)
        iz = np.arange(c[1] - n, c[1] + n + 1)
        gx = ((ix + 0.5) * CELL - p[0]).astype(np.float32)
        gz = ((iz + 0.5) * CELL - p[1]).astype(np.float32)
        d = np.full((len(iz), ROWS, len(ix)), 1e6, np.float32)
        for x, y, z, r in bubbles.astype(np.float32):
            # Only the part of the cloud's box this bubble can be nearest in.
            m = r + HIGH
            x0, x1 = np.searchsorted(gx, [x - m, x + m])
            z0, z1 = np.searchsorted(gz, [z - m, z + m])
            q = np.sqrt((gz[z0:z1, None, None] - z) ** 2 + (ys[None, :, None].astype(np.float32) - y) ** 2
                        + (gx[None, None, x0:x1] - x) ** 2) - r
            part = d[z0:z1, :, x0:x1]
            # A soft union, a couple of blocks: the folds between bubbles are creases, not cuts.
            h = np.clip(0.5 + 0.5 * (part - q) / 4.0, 0.0, 1.0)
            d[z0:z1, :, x0:x1] = np.where(part > 1e5, q, part + (q - part) * h - 4.0 * h * (1.0 - h))
        sel = np.ix_(iz % N, np.arange(ROWS), ix % N)
        field[sel] = np.minimum(field[sel], d + GROW * rk)
    print("%d bubbles" % total)

    # How much of the sky is cloud (seen straight up) as the level rises: what cloud_level in lib/clouds.glsl undoes.
    above = field[:, ys > 0, :].min(axis=1)
    for level in np.arange(-0.3, 1.61, 0.1):
        print("level %5.2f fills %.3f" % (level, np.mean(above < level * GROW)))

    data = np.clip((field + LOW) / (LOW + HIGH) * 255.0 + 0.5, 0, 255).astype(np.uint8)
    OUT.write_bytes(data.tobytes())
    print("wrote %s (%d bytes)" % (OUT, data.nbytes))


if __name__ == "__main__":
    main()
