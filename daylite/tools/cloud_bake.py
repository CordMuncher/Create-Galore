#!/usr/bin/env python3
"""Works out ahead of time what Vector works out for its clouds at every pixel: how light falls on them, and the small
heaps on the big ones. Both are baked from what the packs share (textures/cloud_field.dat, the clouds as stored
distances, shaderpack2/tools/cloud_field.py; textures/cloud_noise.dat, their noise), so run this again after either
changes. The same input gives the same files.

textures/cloud_light.dat, 256 x 20 x 256 RGBA8 (x, up, z; 16 blocks a texel, over the same box as cloud_field.dat): how
open each point is to light. The weather makes a cloud swell and shrink, but a point that can be seen always lies on the
surface of the cloud as large as it is then, so each point is judged as if the clouds just reached up to it.
    R G B  From which side light gets there. The sun and the moon go round in one plane (sunPathRotation), so that is a
           stretch of one circle: R G the way to its middle (R along +x, G along the plane's own up), B the cosine of half
           its length. Light from a direction l of the plane arrives where dot(RG, l) > B, whatever the hour. (Horizon
           mapping, Max 1988, for a heap instead of a height field.) -1..1 as 0..1.
    A      How much of the open sky it sees, against flat ground.

textures/cloud_heads.dat, 128 x 128 x 128 RGBA8 (2 blocks a texel, repeats): the heaps of 8 to 60 blocks that sit on the
stored clouds, three sizes in one read, after the same noise as Vector's (cloud_worn).
    R      how far they carve the surface in (blocks: -14..14 as 0..1; less than half: out)
    G B    how steeply that changes along +x and along the plane's up (-2..2 as 0..1): their own light and shade, without a
           second look
    A      the broad smooth part of the noise, for tones laid on unevenly

    python3 daylite/tools/cloud_bake.py [light] [heads]     # both by default; needs numpy, about a minute
"""
import sys
from pathlib import Path

import numpy as np

TEXTURES = Path(__file__).resolve().parent.parent / "shaders" / "textures"
TILT = np.radians(-20.0)                                # sunPathRotation as the pack ships it (lib/settings.glsl)
UP = np.array([0.0, np.cos(TILT), np.sin(TILT)])        # the plane's own up: where the sun stands at noon
EAST = np.array([1.0, 0.0, 0.0])

# cloud_field.dat, in the numbers of shaderpack2/tools/cloud_field.py.
N, ROWS, CELL, FLOOR = 512, 40, 8.0, 8.0
LOW, RANGE, BEND, STEEP = 40.0, 128.0, 76.0, 16.0
FOOT = 26.0   # cloud_foot in lib/clouds.glsl: under it a cloud goes straight down,
BASE = 10.0   # to its flat base here

HEADS_REACH = 14.0
HEADS_STEEP = 2.0


def to_bytes(a):
    return np.round(np.clip(a, 0.0, 1.0) * 255.0).astype(np.uint8)


# --- Light -----------------------------------------------------------------------------------------------------------

class Clouds:
    def __init__(self):
        f = np.fromfile(TEXTURES / "cloud_field.dat", np.uint8).reshape(N, ROWS, N).astype(np.float32)
        f = f / 255.0 * RANGE - LOW
        self.field = f + np.maximum(f - BEND, 0.0) * (STEEP - 1.0)  # [z, up, x], blocks

    def layer(self, height):
        """The stored distances at one height over the base."""
        at = np.clip((height + FLOOR) / CELL - 0.5, 0.0, ROWS - 1.001)
        k = int(at)
        return self.field[:, k] * (1.0 - at + k) + self.field[:, k + 1] * (at - k)

    def shifted(self, height, dx, dz):
        """The same, seen from every point of the coarser grid, dx and dz blocks on."""
        a = self.layer(min(max(height, FOOT), 308.0))
        for axis, by in ((0, dz), (1, dx)):
            cells = by / CELL + 0.5  # the coarse grid's points sit between two of the fine one's
            k = int(np.floor(cells))
            w = cells - k
            a = np.roll(a, -k, axis) * (1.0 - w) + np.roll(a, -k - 1, axis) * w
        return a[::2, ::2]

    def between(self, own, height, way, steps, soft):
        """How many blocks of cloud a look meets from each point of a layer of the grid (own: that layer's distances,
        height: its height) in a direction."""
        thick = np.zeros_like(own)
        last = 0.0
        for i, s in enumerate(steps):
            on = steps[i + 1] if i + 1 < len(steps) else 1.4 * s
            step = 0.5 * (s + on) - last
            last = 0.5 * (s + on)
            h = height + way[1] * s
            d = self.shifted(h, way[0] * s, way[2] * s) - own + max(h - 308.0, 0.0)
            d = np.maximum(d, BASE - h)
            thick += np.clip(-d / (2.0 + soft * s), 0.0, 1.0) * step
        return thick


def light():
    clouds = Clouds()
    out = np.zeros((N // 2, ROWS // 2, N // 2, 4), np.float32)
    turns = 36
    for j in range(ROWS // 2):
        height = 16.0 * (j + 0.5) - FLOOR
        # A point near the base counts as lying a little in under the cloud, so the base sees what is below and beside it.
        # (How far in it really is only the shader knows: cloud_color in lib/clouds.glsl.)
        own = clouds.shifted(height, 0.0, 0.0) + 0.3 * max(34.0 - height, 0.0)
        # The circle of the sun and the moon.
        total = np.zeros_like(own)
        east = np.zeros_like(own)
        up = np.zeros_like(own)
        for k in range(turns):
            a = 2.0 * np.pi * (k + 0.5) / turns
            way = EAST * np.cos(a) + UP * np.sin(a)
            seen = np.exp(-0.1 * clouds.between(own, max(height, BASE), way, (8.0, 16.0, 28.0, 44.0, 66.0, 96.0, 140.0), 0.3))
            total += seen / turns
            east += seen * np.cos(a) / turns
            up += seen * np.sin(a) / turns
        half = np.pi * np.clip(total, 0.0, 1.0)
        length = np.hypot(east, up)
        # Where light comes in from two sides that have nothing to do with each other the middle means little.
        sure = np.clip(length / np.maximum(np.sin(half) / np.pi, 0.05), 0.0, 1.0)
        out[:, j, :, 0] = east / np.maximum(length, 1e-4) * sure
        out[:, j, :, 1] = up / np.maximum(length, 1e-4) * sure
        out[:, j, :, 2] = np.cos(half)
        # The open sky.
        sky = np.zeros_like(own)
        weights = 0.0
        for lift, count, weight in ((90.0, 1, 1.0), (50.0, 6, 0.5), (18.0, 6, 0.2)):
            for k in range(count):
                a = 2.0 * np.pi * (k + 0.25) / count
                e = np.radians(lift)
                way = np.array([np.cos(e) * np.cos(a), np.sin(e), np.cos(e) * np.sin(a)])
                sky += weight * np.exp(-0.05 * clouds.between(own, max(height, BASE), way, (12.0, 28.0, 55.0, 95.0), 0.35))
                weights += weight
        out[:, j, :, 3] = sky / weights
        print("light: height %3d of 312" % height, flush=True)
    out[..., :3] = out[..., :3] * 0.5 + 0.5
    (TEXTURES / "cloud_light.dat").write_bytes(to_bytes(out).tobytes())


# --- Heads -----------------------------------------------------------------------------------------------------------

M = 128
SPAN = 256.0


def smooth_read(volume, size):
    """A repeating volume at size points a side, between its texels by cubic curves (straight lines would show in the
    slopes)."""
    for axis in range(3):
        n = volume.shape[axis]
        at = (np.arange(size) + 0.5) / size * n - 0.5
        k = np.floor(at).astype(int)
        w = (at - k).reshape([-1 if i == axis else 1 for i in range(3)])
        a, b, c, d = (np.take(volume, (k + o) % n, axis) for o in (-1, 0, 1, 2))
        volume = b + 0.5 * w * (c - a + w * (2 * a - 5 * b + 4 * c - d + w * (3 * (b - c) + d - a)))
    return volume


def bubbles(freq, seed, at):
    """1 at the middle of a bubble, falling to 0 a bubble's width off (as cells in shaderpack2/tools/cloud_noise.py)."""
    rng = np.random.default_rng(seed)
    points = rng.random((freq, freq, freq, 3)).astype(np.float32)
    q = at * freq
    base = np.floor(q).astype(np.int32)
    best = np.full(q.shape[:-1], 10.0, np.float32)
    for o in np.ndindex(3, 3, 3):
        c = base + np.array(o, np.int32) - 1
        w = c % freq
        best = np.minimum(best, np.sum((c + points[w[..., 0], w[..., 1], w[..., 2]] - q) ** 2, -1))
    d = np.clip(np.sqrt(best), 0.0, 1.0)
    return 1.0 - d * d * (3.0 - 2.0 * d)


def heads():
    noise = np.fromfile(TEXTURES / "cloud_noise.dat", np.uint8).reshape(64, 64, 64, 4).astype(np.float32) / 255.0
    broad = [smooth_read(noise[..., c], M) for c in range(4)]  # [z, y, x]
    axis = ((np.arange(M) + 0.5) / M).astype(np.float32)
    at = np.stack(np.meshgrid(axis, axis, axis, indexing="ij"), -1)  # (z, y, x)
    # The small ones are pushed about by the big ones, so no two heaps carry the same.
    pushed = at + (np.stack([broad[2], broad[1], broad[0]], -1) - 0.5) * (10.0 / SPAN)
    small = 0.65 * bubbles(10, 61, pushed) + 0.35 * bubbles(18, 62, pushed)
    carved = 20.0 * (0.55 - (0.6 * broad[1] + 0.4 * broad[2])) + 9.0 * (0.42 - small)
    print("heads: %.1f .. %.1f blocks, the middle half %.1f .. %.1f" % (carved.min(), carved.max(), *np.percentile(carved, (25, 75))))
    cell = SPAN / M

    def slope(axis):
        return (np.roll(carved, -1, axis) - np.roll(carved, 1, axis)) / (2.0 * cell)

    along_up = UP[1] * slope(1) + UP[2] * slope(0)
    out = np.stack([carved / (2.0 * HEADS_REACH) + 0.5, slope(2) / (2.0 * HEADS_STEEP) + 0.5,
                    along_up / (2.0 * HEADS_STEEP) + 0.5, broad[3]], -1)
    print("heads: slopes up to %.2f, %.1f%% past what is stored" % (np.abs(slope(2)).max(), 100 * np.mean(np.abs(along_up) > HEADS_STEEP)))
    (TEXTURES / "cloud_heads.dat").write_bytes(to_bytes(out).tobytes())


if __name__ == "__main__":
    parts = sys.argv[1:] or ["light", "heads"]
    if "heads" in parts:
        heads()
    if "light" in parts:
        light()
