#!/usr/bin/env python3
"""What a branch adds to a frame, before anybody runs it: every program that got longer or shorter against another branch, on
each level, in milliseconds on an RTX 4080 SUPER at 1440p with DLSS Quality (frame_price.py says what that rests on; an RTX
3070 laptop at 1080p takes about 1.6 times as long, a GTX 1650 at 1080p with FSR Performance about 3.8 times).

    python3 daylite/tools/price_branch.py BRANCH [--base BRANCH] [--levels low,ultra] [part of a program's name ...]

Full-screen passes are priced for the whole picture, computes by the threads they start (their work groups, or what the
rig counted for the pass), the world's for a picture that shows nothing else. Programs with several ways through them are priced by each way as well (gpu_stats.py
--ways). A loop counts as eight turns, whatever it takes, and a branch as half of itself: a pass that mostly returns early
costs less than this says."""
import argparse, collections, pathlib, re, subprocess, tempfile
import gpu_stats
from frame_price import CARDS, ms

WINDOW, RENDER = CARDS["RTX 4080 SUPER, 1440p, DLSS Quality"][:2]
WINDOW_SIZE, RENDER_SIZE = (2560, 1440), (1707, 960)


def shaders_of(branch, tmp):
    folder = pathlib.Path(tmp) / re.sub(r"\W", "_", branch)
    folder.mkdir()
    pack = subprocess.run(["git", "-C", str(gpu_stats.PACK), "archive", branch, "shaders"], capture_output=True, check=True).stdout
    subprocess.run(["tar", "x", "-C", str(folder)], input=pack, check=True)
    return folder / "shaders"


def threads(root, name, options):
    """How many threads a compute pass starts a frame, or None."""
    text = subprocess.run(["cpp", "-P", "-undef", "-w"], input=re.sub(r"^#(version|extension).*", "", gpu_stats.files_of(root, name, options)[0][1], flags=re.M),
                          capture_output=True, text=True).stdout
    local = {k: int(v) for k, v in re.findall(r"local_size_([xyz])\s*=\s*(\d+)", text)}
    if m := re.search(r"workGroups\s*=\s*ivec3\(\s*(\d+)\s*,\s*(\d+)\s*,\s*(\d+)\s*\)", text):
        n = 1
        for axis, groups in zip("xyz", m.groups()):
            n *= local.get(axis, 1) * int(groups)
        return n
    if m := re.search(r"workGroupsRender\s*=\s*vec2\(\s*([\d.]+)\s*,\s*([\d.]+)\s*\)", text):
        return WINDOW * float(m.group(1)) * float(m.group(2))
    return None


def main():
    a = argparse.ArgumentParser()
    a.add_argument("branch")
    a.add_argument("names", nargs="*")
    a.add_argument("--base", default="ae4ea7f1")
    a.add_argument("--levels", default="low,medium,high,ultra")
    a = a.parse_args()
    levels = a.levels.split(",")
    with tempfile.TemporaryDirectory(prefix="daylite_branch_") as tmp:
        roots = [shaders_of(b, tmp) for b in (a.base, a.branch)]
        found = [gpu_stats.measure_all(r, a.names, levels, {}) for r in roots]
        ways = [gpu_stats.measure_ways(r, levels, {}) for r in roots]
        options = [gpu_stats.levels_of(r) for r in roots]
        print("%-26s%s" % ("ms, before > after", "".join("%16s" % l for l in levels)))
        passes = dict.fromkeys(levels, 0.0)
        for name in sorted(set(found[0]) | set(found[1])):
            rows = collections.defaultdict(list)
            for level in levels:
                for stage in ("frag", "comp"):
                    pair = []
                    for i in (0, 1):
                        stat = found[i].get(name, {}).get(level, {}).get(stage)
                        runs = 0
                        if stat:
                            runs = threads(roots[i], name, options[i][level]) if stage == "comp" else WINDOW if name == "final" else RENDER
                        pair.append(ms(runs or 0, stat) if stat else 0.0)
                    if any(pair):
                        rows[stage].append((level, pair))
            if name.split("/")[-1].startswith("setup"):
                continue  # once, when the pack loads
            for stage, cells in rows.items():
                if any(abs(p[1] - p[0]) > 0.0005 for _, p in cells):
                    row = dict(cells)
                    print("%-26s%s" % (name, "".join("%16s" % ("%.3f > %.3f" % tuple(row[l]) if l in row else "") for l in levels)))
                if not re.match(r"(world1/|world-1/)?(gbuffers|dh|shadow)_?", name):
                    for level, pair in cells:
                        passes[level] += pair[1] - pair[0]
        print("%-26s%s" % ("full-screen and computes", "".join("%16s" % ("%+.3f" % passes[l]) for l in levels)))
        for name in ways[1]:
            for way in next(iter(ways[1][name].values())):
                cells = []
                for l in levels:
                    pair = [w.get(name, {}).get(l, {}).get(way, {}) for w in ways]
                    stage = "frag" if "frag" in pair[1] else "comp"
                    cells.append(tuple(p.get(stage, 0) for p in pair))
                if any(x != y for x, y in cells):
                    print("%-26s%s" % (name[-14:] + ", " + way, "".join("%16s" % ("%d > %d" % c) for c in cells)))
        print("(the last ones in cycles a pixel: 1000 cycles over the whole picture are %.2f ms)" % ms(RENDER, {"wave": 64, "Inverse Throughput": 1000}))


if __name__ == "__main__":
    main()
