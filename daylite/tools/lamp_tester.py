#!/usr/bin/env python3
"""Runs the coloured light's own program (program/colored_light.csh) on blocks made up here, without the game, and measures
what pictures don't show: how fast it settles, whether it ever moves on its own, what a step of the camera changes, and what
a crowd of lamps does. Mesa's software renderer is enough (EGL); a minute in all.

    python3 daylite/tools/lamp_tester.py [settle] [walk] [crowd] [leaks]"""
import pathlib, re, sys, time
import numpy as np, moderngl

ROOT = pathlib.Path(__file__).resolve().parent.parent / "shaders"
SX, SY = 96, 64
AIR, STONE, TORCH, SOUL, LANTERN, STAIR = range(6)  # palette entries
FULL, SHAPE = 1 << 24, 1 << 25


def expand(path, seen):
    out = []
    for line in path.read_text().splitlines():
        m = re.match(r'\s*#include\s+"(/[^"]+)"', line)
        out.append(expand(ROOT / m.group(1)[1:], seen) if m else line)
    return "\n".join(out)


class Rig:
    def __init__(self):
        self.gl = moderngl.create_standalone_context(backend="egl", require=430)
        src = expand(ROOT / "program/colored_light.csh", set())
        src = src.replace("//#define COLORED_LIGHT", "#define COLORED_LIGHT")
        src = src.replace("layout(rgba32ui)", "layout(rgba32ui, binding = 0)").replace("layout(rgba16f)", "layout(rgba16f, binding = 1)")
        self.program = self.gl.compute_shader("#version 430\n" + src)
        self.world = self.gl.texture3d((SX, SY, SX), 1, dtype="u4")
        self.palette = self.gl.texture((4096, 883), 1, dtype="u4")
        self.lamps = self.gl.texture3d((SX, SY, SX), 4, np.zeros(SX * SY * SX * 4, "u4").tobytes(), dtype="u4")
        self.glow = self.gl.texture3d((2 * SX, SY, SX), 4, np.zeros(2 * SX * SY * SX * 4, "f2").tobytes(), dtype="f2")
        for t in (self.world, self.palette, self.lamps, self.glow):
            t.filter = (moderngl.NEAREST, moderngl.NEAREST)
        p = np.zeros((883, 4096), "u4")
        def entry(e, facts, color=0, boxes=()):
            row = p[e >> 8, (e & 255) * 16:]
            row[0], row[1], row[2], row[3] = facts, color, color, len(boxes) << 24
            for i, b in enumerate(boxes):
                row[4 + i] = sum(v << (5 * k) for k, v in enumerate(b))
        p[0, 15] = 0x43474731
        entry(STONE, 0xffff | FULL, 0xff808080)
        entry(TORCH, 100 | 14 << 16 | SHAPE)
        entry(SOUL, 102 | 10 << 16 | SHAPE)
        entry(LANTERN, 101 | 15 << 16 | SHAPE)
        entry(STAIR, 0xffff | SHAPE, 0xff406080, [(0, 0, 0, 16, 8, 16), (8, 8, 0, 16, 16, 16)])
        self.palette.write(p.tobytes())
        self.blocks = {}
        self.frame = 0
        self.cam = np.array([0, 0, 0])

    def fill(self, make):
        """make(x, y, z) -> entries, on arrays of world blocks."""
        self.make = make
        self.upload()

    def upload(self):
        low = self.cam - np.array([SX, SY, SX]) // 2
        x, y, z = (np.arange(n) + l for n, l in zip((SX, SY, SX), low))
        X, Y, Z = np.meshgrid(x, y, z, indexing="ij")
        w = self.make(X, Y, Z).astype("u4") | 0x80000000
        w = w | ((X // SX & 7) << 20).astype("u4") | ((Z // SX & 7) << 23).astype("u4") | ((Y // SY & 3) << 26).astype("u4")
        out = np.zeros((SX, SY, SX), "u4")
        out[X % SX, Y % SY, Z % SX] = w
        self.world.write(out.transpose(2, 1, 0).tobytes())

    def step(self, n=1):
        for _ in range(n):
            self.world.use(2)
            self.palette.use(3)
            self.lamps.bind_to_image(0)
            self.glow.bind_to_image(1)
            for name, v in (("cg_world_tex", 2), ("cg_palette_tex", 3), ("frameCounter", self.frame),
                            ("cameraPositionInt", tuple(int(c) for c in self.cam))):
                if name in self.program:
                    self.program[name] = v
            self.program.run(6, 8, 12)
            self.gl.memory_barrier()
            self.frame += 1

    def light(self):
        """The light at every block of the box, [x, y, z, rgb], and the world place of its low corner."""
        g = np.frombuffer(self.glow.read(), "f2").reshape(SX, SY, 2 * SX, 4)[:, :, :SX].transpose(2, 1, 0, 3).astype("f4")
        low = self.cam - np.array([SX, SY, SX]) // 2
        i = [(np.arange(n) + l) % n for n, l in zip((SX, SY, SX), low)]
        return g[np.ix_(*i)][..., :3], low


def ground(lamps):
    def make(x, y, z):
        e = np.where(y < 0, STONE, AIR)
        for (a, b, c), kind in lamps.items():
            e = np.where((x == a) & (y == b) & (z == c), kind, e)
        return e
    return make


def look(c):  # about how bright it comes out on the screen (lib/lighting.glsl)
    n = np.linalg.norm(c, axis=-1)
    top = 4 * c.max(-1) * np.where(n > 1e-6, np.log1p(n) / np.maximum(n, 1e-6), 1)
    return 2.2 * top / (top + 0.5)


def settle():
    r = Rig()
    r.fill(ground({}))
    r.step(6)
    r.fill(ground({(0, 0, 0): TORCH, (6, 0, 0): SOUL}))
    seen = []
    for _ in range(160):
        r.step()
        seen.append(look(r.light()[0]))
    end = seen[-1]
    left = [np.abs(s - end).max() for s in seen]
    print("placed: within 5%% of the end after %d frames, 1%% after %d; the last ten frames move %.5f"
          % (next(i for i, d in enumerate(left) if d < 0.05), next(i for i, d in enumerate(left) if d < 0.01), max(left[-10:-1])))
    g, low = r.light()
    y = -low[1]
    row = g[-low[0]:-low[0] - 22:-1, y, -low[2]]
    print("torch, red, 0 to 14 blocks along the ground:", np.round(row[:15, 0], 3))
    ring = [(5, 0), (4, 3), (3, 4), (0, 5), (-3, 4), (-5, 0)]
    print("all five blocks off:", np.round([g[a - low[0], y, b - low[2], 0] for a, b in ring], 3))
    r.fill(ground({}))
    for i in range(1, 60):
        r.step()
        if look(r.light()[0]).max() < 0.02:
            print("taken: dark after %d frames" % i)
            break


def walk():
    r = Rig()
    rng = np.random.default_rng(4)
    lamps = {(int(a), 0, int(b)): [TORCH, SOUL, LANTERN][k % 3] for k, (a, b) in enumerate(rng.integers(-90, 90, (60, 2)))}
    r.fill(ground(lamps))
    r.step(90)
    before, low = r.light()
    worst = busy = 0
    for i in range(24):  # a block every eight frames: a gallop at 60 frames a second
        r.cam = r.cam + np.array([1, 0, 0])
        r.upload()
        r.step(8)
        now, low2 = r.light()
        a, b = look(before[1:]), look(now[:-1])
        far = np.abs(np.arange(1, SX) - SX // 2 - 0.5)[:, None, None]
        far = np.maximum(far, np.abs(np.arange(SX) - SX // 2)[None, None, :])
        change = np.abs(a - b).max(1)
        trust = np.clip((SX / 2 - 2 - far[:, 0]) / 12, 0, 1)
        trust = trust * trust * (3 - 2 * trust)
        worst = max(worst, (change * trust).max())
        inner = change[far[:, 0] < 30].max()
        before = now
        marks = np.frombuffer(r.glow.read(), "f2").reshape(SX, SY, 2 * SX, 4)[:, :, SX:, 3]
        m = np.where(marks < 0, -marks - 2, (marks - 1).astype(int) >> 6).astype(int) & 15
        busy = max(busy, (m > 0).mean())
        if i % 8 == 7:
            print("walked %d: the largest change in one block's walk %.4f as seen, %.4f within 30 blocks; "
                  "at most %.0f%% of the blocks awake" % (i + 1, worst, inner, 100 * busy))


def crowd():
    rng = np.random.default_rng(1)
    for n in (80, 300):
        r = Rig()
        lamps = {(int(a), int(c), int(b)): [TORCH, SOUL, LANTERN][k % 3] for k, (a, b, c) in enumerate(rng.integers(0, 40, (n, 3)) - (20, 20, 0))
                 if c < 12}
        def make(x, y, z, base=ground(lamps)):
            e = base(x, y, z)
            wall = ((x % 13 == 0) | (z % 11 == 0)) & (y < 4) & (y >= 0) & ((x + z) % 7 > 1)
            return np.where(wall & (e == AIR), STONE, e)
        r.fill(make)
        r.step(150)
        a = look(r.light()[0])
        move = 0
        for _ in range(6):
            r.step()
            b = look(r.light()[0])
            move = max(move, np.abs(a - b).max())
            a = b
        print("%d lamps: after 150 frames the largest change from frame to frame is %.5f" % (len(lamps), move))


def leaks():
    r = Rig()
    def room(x, y, z):
        e = np.where(y < 0, STONE, AIR)
        inside = (abs(x) <= 4) & (abs(z) <= 4) & (y >= 0) & (y <= 3)
        shell = (abs(x) <= 5) & (abs(z) <= 5) & (y >= -1) & (y <= 4) & ~inside
        e = np.where(shell, STONE, e)
        return np.where((x == 0) & (y == 2) & (z == 0), LANTERN, e)
    r.fill(room)
    r.step(100)
    g, low = r.light()
    x, y, z = (np.arange(n) + l for n, l in zip((SX, SY, SX), low))
    X, Y, Z = np.meshgrid(x, y, z, indexing="ij")
    out = (abs(X) > 5) | (abs(Z) > 5) | (Y > 4)
    print("a closed room of whole blocks: outside at most %g, inside at least %.3f" %
          (g[out].max(), g[(abs(X) <= 4) & (abs(Z) <= 4) & (Y >= 0) & (Y <= 3)].max(-1).min()))


t = time.time()
for name in sys.argv[1:] or ["settle", "walk", "crowd", "leaks"]:
    print("== " + name)
    globals()[name]()
print("%.0f s" % (time.time() - t))
