#!/usr/bin/env python3
"""Models the clouds (lib/clouds.glsl) and bakes them into shaders/textures/cloud_field.dat, made the same way each
time (a fixed seed), so the file only changes when this script does.

The sky is a cloudscape 4096 blocks across that repeats seamlessly, laid out like a painter would: a few big heaps, a
few dozen middling ones gathered round them, some scraps, and clear sky between. A heap is one tall tower of bubbles
with lower shoulders beside it, more of them on one side than on the other, and low bubbles round its foot. Every
bubble carries smaller ones all over, so a heap has big forms that carry middling forms, and nothing finer: the bubbles
of a few blocks are added while drawing, from the noise volume, and only near by.

What is stored is not the clouds themselves but how far each point is from them (blocks), so a look through the sky
can cross clear air in long strides, finds a cloud's surface exactly, and sees the same cloud in every frame. Each
cloud also has a rank: the distance to it has GROW * rank added, and the weather says up to which value a point is
cloud. So with little cover only the lowest ranked clouds are there; as it rises they swell and the next ones grow
from small puffs, smoothly.

cloud_field.dat, 512 x 40 x 512 R8 (x, up, z; 8 blocks a texel): (value + LOW) / (LOW + HIGH), 0..1. Near a cloud that
is half a block a step; further than BEND from it, where only the length of a stride hangs on it, STEEP times
coarser. Texel row j is 8 * (j + 0.5) - FLOOR blocks over the base. The rest of the pack knows these numbers as
cloud_field_span, cloud_field_rows, cloud_field_low, cloud_field_range, cloud_field_bend, cloud_field_steep and
cloud_grow (lib/clouds.glsl) and as the texture's size (shaders.properties).

    python3 shaderpack2/tools/cloud_field.py [FILE]     # needs numpy, a few seconds
"""

import sys
from pathlib import Path

import numpy as np

OUT = Path(__file__).resolve().parent.parent / "shaders" / "textures" / "cloud_field.dat"
SPAN = 4096.0           # blocks before it repeats
CELL = 8.0              # blocks a texel
N = int(SPAN / CELL)
ROWS = 40
FLOOR = 8.0             # blocks under the base where the lowest row's texels start
LOW, HIGH = 40.0, 88.0  # what the bytes reach, inside and outside
BEND, STEEP = 76.0, 16.0  # past BEND blocks a byte counts for STEEP times as many, so it reaches 268 blocks out
GROW = 48.0             # blocks a cloud swells from first to last in the order
TALLEST = 290.0         # blocks over the base
LEAN = np.array([0.10, -0.20])  # how far the towers lean for each block up: with the wind (cloud_drift in lib/wind.glsl)
SEED = 7
GOLDEN = 2.399963       # the golden angle: spreads points evenly round a circle


def round_points(rng, count, lowest):
    """Directions spread evenly over a ball, from straight up down to a height of `lowest` (-1 all of it)."""
    k = np.arange(count)
    up = 1.0 - (k + 0.5) / count * (1.0 - lowest)
    turn = k * GOLDEN + rng.uniform(0.0, 6.28)
    out = np.sqrt(np.clip(1.0 - up * up, 0.0, 1.0))
    return np.stack([np.cos(turn) * out, up, np.sin(turn) * out], -1)


def sprout(rng, parents, count, size, lowest, smallest, push):
    """The bubbles that sit on bigger ones (x, height, z, radius): `count` on each, `size` times as big, their middles
    `push` of the parent's radius from its own."""
    out = [np.zeros((0, 4))]
    for x, y, z, radius in parents:
        if radius * size[1] < smallest:
            continue
        way = round_points(rng, count, lowest) + rng.normal(0.0, 0.12, (count, 3))
        way /= np.linalg.norm(way, axis=1, keepdims=True)
        r = np.maximum(radius * rng.uniform(*size, count), smallest)
        q = radius * rng.uniform(*push, count)
        out.append(np.stack([x + way[:, 0] * q, y + way[:, 1] * q, z + way[:, 2] * q, r], -1))
    return np.concatenate(out)


def in_sight(small, big):
    """Those of the small bubbles that aren't swallowed by a big one."""
    if len(small) == 0:
        return small
    d = np.linalg.norm(small[:, None, :3] - big[None, :, :3], axis=2) - big[None, :, 3]
    return small[d.min(1) > -1.15 * small[:, 3]]


def tower(rng, x, z, radius, height, lean, head):
    """A column of bubbles, drawn in a little over its foot and full again at its head (`head` times as wide as its
    foot), as a rising column of cloud is, instead of tapering like a cone."""
    out = []
    y = radius * rng.uniform(0.15, 0.4)
    r = radius
    while True:
        out.append((x, y, z, r))
        if y + r >= height * 0.97 or len(out) > 12:
            return out
        rise = r * rng.uniform(0.55, 0.8)
        y += rise
        up = np.clip(y / max(height, 1.0), 0.0, 1.0)
        waist = 1.0 - 0.30 * np.sin(np.pi * min(up * 1.35, 1.0))
        r = radius * waist * (1.0 + (head - 1.0) * up) * rng.uniform(0.86, 1.1)
        if y + r > height:
            y = max(height - r, out[-1][1] + 0.25 * r)
        x += lean[0] * rise + rng.uniform(-0.2, 0.2) * r
        z += lean[1] * rise + rng.uniform(-0.2, 0.2) * r


def heap(rng, width, height, lean):
    """One heaped cloud's bubbles, its middle at 0 and its base at height 0, and how many of them (the first) are the
    big ones the others sit on."""
    turn = rng.normal(0.6, 0.7)
    along = np.array([np.cos(turn), np.sin(turn)])  # clouds are longer than they are wide
    across = np.array([-along[1], along[0]])
    middle = rng.uniform(-0.35, 0.35) * width
    big = tower(rng, *(along * middle), min(width * rng.uniform(0.33, 0.42), height * 0.42), height, lean,
                rng.uniform(0.85, 1.2))
    # The shoulders: lower the further out, two on the heavy side for each one on the other.
    count = int(np.clip(round(width / 38.0), 1, 6))
    side = rng.choice([-1, 1])
    for i in range(count):
        far = side * 0.5
        if count > 1:
            far = side * (1 if i % 3 else -1) * (0.38 + 0.24 * (i - i // 3) + rng.uniform(-0.08, 0.08))
        at = along * (middle + far * width) + across * rng.uniform(-0.34, 0.34) * width
        tall = height * np.clip(1.02 - 0.62 * abs(far), 0.22, 1.0) * rng.uniform(0.55, 0.95)
        big += tower(rng, *at, min(width * rng.uniform(0.2, 0.3), max(tall * 0.55, 16.0)), tall, lean,
                     rng.uniform(0.8, 1.1))
    # Low bubbles round the foot.
    for i in range(int(np.clip(width / 20.0, 3, 9))):
        a = i * GOLDEN + rng.uniform(-0.3, 0.3)
        out = rng.uniform(0.45, 0.95)
        at = along * (middle * 0.6 + np.cos(a) * width * out) + across * np.sin(a) * width * 0.55 * out
        r = width * rng.uniform(0.12, 0.22)
        big.append((at[0], r * rng.uniform(0.1, 0.5), at[1], r))
    big = np.array(big)
    middling = in_sight(sprout(rng, big, 14, (0.30, 0.56), -0.4, 12.0, (0.78, 0.95)), big)
    both = np.concatenate([big, middling])
    small = sprout(rng, middling[middling[:, 3] > 20.0], 9, (0.36, 0.56), -0.4, 10.0, (0.82, 0.98))
    return np.concatenate([both, in_sight(small, both)]), len(big)


def scrap(rng, width):
    """A small flat cloud: a row of bubbles, the biggest in the middle."""
    count = rng.integers(3, 7)
    turn = rng.normal(0.6, 0.5)
    big = []
    for i in range(count):
        s = (i - (count - 1) / 2) / count * 2.0 * width
        r = width * rng.uniform(0.3, 0.55) * (1.0 - 0.5 * abs(s) / width)
        big.append((np.cos(turn) * s + rng.normal(0.0, width * 0.12), r * 0.6,
                    np.sin(turn) * s + rng.normal(0.0, width * 0.12), r))
    big = np.array(big)
    return np.concatenate([big, sprout(rng, big, 6, (0.4, 0.6), -0.2, 8.0, (0.8, 0.98))]), len(big)


def wrapped(d):
    return d - SPAN * np.round(d / SPAN)


def layout(rng):
    """Where the clouds stand: (place, width, height), a height of 0 for a scrap."""
    out = []

    def place(width, gap, near):
        for _ in range(400):
            if near is None:
                p = rng.uniform(0.0, SPAN, 2)
            else:
                q, w = near[rng.integers(len(near))]
                a = rng.uniform(0.0, 6.28)
                p = (q + np.array([np.cos(a), np.sin(a)]) * (w + width) * rng.uniform(1.05, 1.9)) % SPAN
            if all(np.hypot(*wrapped(p - q)) > gap * (width + w) for q, w, _ in out):
                return p
        return None

    big = []
    for width in np.sort(rng.uniform(130.0, 215.0, 17))[::-1]:
        p = place(width, 1.25, None)
        if p is not None:
            out.append((p, width, min(width * rng.uniform(0.95, 1.55), TALLEST)))
            big.append((p, width))
    for width in np.sort(rng.uniform(48.0, 105.0, 34))[::-1]:
        p = place(width, 1.02, big if rng.random() < 0.75 else None)
        if p is not None:
            out.append((p, width, width * rng.uniform(0.6, 1.2)))
    for width in rng.uniform(18.0, 40.0, 40):
        p = place(width, 1.0, big if rng.random() < 0.8 else None)
        if p is not None:
            out.append((p, width, 0.0))
    return out


def cloud_distance(bubbles, big, at):
    """How far the points of the grid round a cloud are from its bubbles, and which columns those are. Far off, only
    the big ones (the first `big`) are measured, with something in hand for what sits on them."""
    far = BEND + (HIGH - BEND) * STEEP
    reach = np.max(np.hypot(bubbles[:, 0], bubbles[:, 2]) + bubbles[:, 3]) + far
    half = min(int(np.ceil(reach / CELL)) + 1, N // 2 - 1)
    middle = np.floor(at / CELL).astype(int)
    columns = [np.arange(c - half, c + half + 1) for c in middle]
    gx, gz = [((c + 0.5) * CELL - p).astype(np.float32) for c, p in zip(columns, at)]
    d = np.full((len(gz), ROWS, len(gx)), 1e4, np.float32)
    for x, y, z, r in bubbles.astype(np.float32):
        # A small bubble is only looked at close by; what that leaves out is mended at the end (spread).
        box = r + (HIGH if r > 24.0 else 36.0)
        x0, x1 = np.searchsorted(gx, [x - box, x + box])
        z0, z1 = np.searchsorted(gz, [z - box, z + box])
        y0, y1 = np.searchsorted(HEIGHTS, [y - box, y + box])
        q = np.sqrt((gz[z0:z1, None, None] - z) ** 2 + (HEIGHTS[None, y0:y1, None] - y) ** 2
                    + (gx[None, None, x0:x1] - x) ** 2) - r
        part = d[z0:z1, y0:y1, x0:x1]
        np.minimum(part, q, out=part)
    wide = np.full_like(d, far)
    for x, y, z, r in bubbles[:big].astype(np.float32):
        flat = (gz[:, None, None] - z) ** 2 + (gx[None, None, :] - x) ** 2
        np.minimum(wide, np.sqrt(flat + (HEIGHTS[None, :, None] - y) ** 2) - r, out=wide)
    np.minimum(d, np.maximum(wide - 0.5 * bubbles[:big, 3].max(), BEND), out=d)
    return d, columns


HEIGHTS = ((np.arange(ROWS) + 0.5) * CELL - FLOOR).astype(np.float32)


def spread(field):
    """No point is further from a cloud than a neighbour is, plus the step between them."""
    for _ in range(3):
        for axis in (0, 2):
            for way in (1, -1):
                field = np.minimum(field, np.roll(field, way, axis) + CELL)
        field[:, 1:] = np.minimum(field[:, 1:], field[:, :-1] + CELL)
        field[:, :-1] = np.minimum(field[:, :-1], field[:, 1:] + CELL)
    return field


def main():
    rng = np.random.default_rng(SEED)
    clouds = layout(rng)
    # The order they come in: the big ones first, then what stands round them, the scraps last.
    first = np.array([0.58 if height == 0.0 else 0.0 if width > 120.0 else 0.16 for _, width, height in clouds])
    rank = np.clip(first + rng.uniform(0.0, 0.55, len(clouds)), 0.0, 1.0)
    field = np.full((N, ROWS, N), BEND + (HIGH - BEND) * STEEP + GROW, np.float32)
    count = 0
    for (at, width, height), order in zip(clouds, rank):
        lean = LEAN * rng.uniform(0.4, 1.4)
        bubbles, big = heap(rng, width, height, lean) if height > 0.0 else scrap(rng, width)
        count += len(bubbles)
        d, (xs, zs) = cloud_distance(bubbles, big, at)
        part = np.ix_(zs % N, np.arange(ROWS), xs % N)
        field[part] = np.minimum(field[part], d + GROW * order)
    field = spread(field)
    out = Path(sys.argv[1]) if len(sys.argv) > 1 else OUT
    shown = np.where(field > BEND, BEND + (field - BEND) / STEEP, field)
    out.write_bytes(np.clip((shown + LOW) / (LOW + HIGH) * 255.0 + 0.5, 0, 255).astype(np.uint8).tobytes())
    print("%d clouds, %d bubbles" % (len(clouds), count))
    # How much of the sky is cloud for each level the weather can ask for (CloudMap.level).
    over = field[:, HEIGHTS > 0.0].min(1)
    print("level: share of the sky  " + "  ".join("%.1f: %.2f" % (v, np.mean(over < v * GROW))
                                                 for v in np.arange(-0.4, 1.61, 0.2)))


if __name__ == "__main__":
    main()
