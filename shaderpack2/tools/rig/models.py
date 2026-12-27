#!/usr/bin/env python3
"""Two ways of writing the game's own models (mobs, chests, items), corner by corner. The game writes them out itself with
the rig's order "vertices FILE N" (RigModels.java); stop the world first ("cmd tick freeze") when two files are compared.

    python3 shaderpack2/tools/rig/models.py same BEFORE AFTER    every face against its like, element by element
    python3 shaderpack2/tools/rig/models.py motion FILE          whether cg_prev_pos is where that corner was a frame ago,
                                                                 and whether a corner without one stood still

"same" takes the faces of a buffer in any order, since Sodium writes a cube's in another one than the game. Faces that are
only a line on the screen or on the texture are counted apart: their normal or tangent is whatever the writer makes of it."""
import collections, struct, sys
import numpy as np
from scipy.spatial import cKDTree

KINDS = {"Position": ("<f4", 3), "UV0": ("<f4", 2), "mc_midTexCoord": ("<f4", 2), "cg_prev_pos": ("<f4", 4), "Color": ("u1", 4),
         "UV1": ("<i2", 2), "UV2": ("<i2", 2), "Normal": ("i1", 3), "at_tangent": ("i1", 4), "iris_Entity": ("<u2", 3)}


class Buffer:
    def __init__(self, line, data):
        w = line.split(" ")
        self.frame, self.camera, self.size, self.many = int(w[1]), np.array(w[2:5], float), int(w[5]), int(w[6])
        self.at = {k: int(v) for k, v in (e.split("=") for e in w[7:])}
        self.rows = np.frombuffer(data, np.uint8)[:self.size * self.many].reshape(self.many, self.size)

    def get(self, name):
        kind, n = KINDS[name]
        part = self.rows[:, self.at[name]:self.at[name] + n * np.dtype(kind).itemsize]
        return np.ascontiguousarray(part).view(kind).reshape(self.many, n).astype(float)


def read(name):
    out = []
    with open(name, "rb") as f:
        while head := f.read(2):
            line = f.read(struct.unpack(">H", head)[0]).decode()
            out.append(Buffer(line, f.read(struct.unpack(">i", f.read(4))[0])))
    return out


def area(corners):
    """Twice the area of each four-cornered face."""
    a, b = corners[:, 2] - corners[:, 0], corners[:, 3] - corners[:, 1]
    return np.linalg.norm(np.cross(np.pad(a, ((0, 0), (0, 3 - a.shape[1]))), np.pad(b, ((0, 0), (0, 3 - b.shape[1])))), axis=1)


def same(before, after):
    a, b = ([x for x in read(n) if x.frame == 0] for n in (before, after))
    print("%d and %d buffers" % (len(a), len(b)))
    faces, moved, thin, counts = 0, 0, collections.Counter(), collections.defaultdict(lambda: [0, 0, 0.0])
    for x, y in zip(a, b):
        if (x.many, x.at) != (y.many, y.at):
            print("  a buffer of %d corners became one of %d" % (x.many, y.many))
            continue
        if not {"Position", "UV0", "Normal"} <= set(x.at) or x.many % 4 or not x.many:
            continue
        n = x.many // 4
        # Faces that lie on each other are told apart by their place in the row.
        key = lambda z: np.concatenate([np.concatenate([z.get("Position"), z.get("UV0"), z.get("Normal") / 2540], 1).reshape(n, 32),
                                        np.arange(n)[:, None] * 1e-7], 1)
        like = cKDTree(key(y)).query(key(x))[1]
        faces, moved = faces + n, moved + int((like != np.arange(n)).sum())
        corners = x.get("Position").reshape(n, 4, 3)
        line = (area(corners) < 1e-6) | (area(x.get("UV0").reshape(n, 4, 2)) < 1e-9)
        thin["lines"] += int(line.sum())
        for name in KINDS.keys() & x.at.keys():
            off = np.abs(x.get(name).reshape(n, 4, -1) - y.get(name).reshape(n, 4, -1)[like]).max((1, 2))
            row = counts[name]
            row[0] += n
            row[1] += int(((off > (2 if KINDS[name][0] == "i1" else 2e-4)) & ~line).sum())
            row[2] = max(row[2], float(off[~line].max(initial=0)))
    print("%d faces, %d of them in another place in the row, %d without an area" % (faces, moved, thin["lines"]))
    for name, (n, off, most) in sorted(counts.items()):
        print("  %-16s%8d faces%8d differ (by at most %.3g)" % (name, n, off, most))


def motion(name):
    frames = collections.defaultdict(list)
    for x in read(name):
        if "cg_prev_pos" in x.at and "shadow" not in x.at: # the shadow map needs no motion
            frames[x.frame].append(x)
    for f in sorted(frames)[1:]:
        now, before = frames[f], frames[f - 1]
        known = right = moved = left_out = still = missed = 0
        worst = 0.0
        for x, y in zip(now, before):
            said = x.get("cg_prev_pos")
            on = said[:, 3] == 2
            if len(now) != len(before) or x.many != y.many:
                left_out += x.many
                continue
            was = y.get("Position") + y.camera - x.camera
            # One that says nothing gets the camera's motion, which is right if it stood still in the world: how far it went.
            went = np.linalg.norm(was - x.get("Position"), axis=1)[~on]
            still += int((went < 1e-3).sum())
            missed += int((went >= 1e-3).sum())
            worst = max(worst, float(went.max(initial=0)))
            known += int(on.sum())
            right += int((np.linalg.norm(said[on, :3] - was[on], axis=1) < 1e-3).sum())
            moved += int((np.linalg.norm(said[on, :3] - x.get("Position")[on], axis=1) > 1e-3).sum())
        print("frame %d: %d corners say where they were, %d are right, %d of them moved; %d say nothing and stood still, %d "
              "moved, by at most %.4f; the camera by %.3f; %d not compared"
              % (f, known, right, moved, still, missed, worst, np.linalg.norm(now[0].camera - before[0].camera), left_out))


if len(sys.argv) == 4 and sys.argv[1] == "same":
    same(*sys.argv[2:])
elif len(sys.argv) == 3 and sys.argv[1] == "motion":
    motion(sys.argv[2])
else:
    sys.exit(__doc__)
