#!/usr/bin/env python3
"""What each pass costs in the rig (shaderpack2/tools/rig), from the Bridge's cost log (`rig.py do "meter on"`, or F10
in the game, first). The rig draws in software, so the numbers only compare packs with each other, and the
machine's speed drifts: read them against the upscaler's time, which does the same work in every pack (the last column).

    python3 daylite/tools/rig_cost.py run SCENE[,SCENE] PACK [PACK ...]   go there with each pack in turn, 10 frames each
        --save FILE    and keep the numbers (JSON, for frame_price.py), with how many vertices, pixels and threads each pass
                       got (the rig's order "counts"), which are the same on a real card
        --turns N      go round all of it N times, the packs in turn, and take the middle of the turns
    python3 daylite/tools/rig_cost.py shots DIR [DIR ...]                 the frames just before each picture in DIR"""
import json, os, pathlib, re, statistics, subprocess, sys, time

SLIM = pathlib.Path(os.environ.get("SLIM", "/home/user/cg-slim"))
LOG = SLIM / "logs" / "create-galore-cost.log"
RIG = pathlib.Path(__file__).resolve().parents[2] / "shaderpack2" / "tools" / "rig"


def frames(lines):
    """[(second of the day, {effect: ms})] of the log's frame lines."""
    out = []
    for line in lines:
        m = re.match(r"(\d+):(\d+):([\d.]+) fps .*?GPU busy \d+% \| (.*)", line)
        if m:
            parts = {k.strip(): float(v) for k, v in re.findall(r"([\w ]+?) ([\d.]+)(?: \||$)", m.group(4))}
            out.append((int(m.group(1)) * 3600 + int(m.group(2)) * 60 + float(m.group(3)), parts))
    return out


def middle(some):
    names = {n for _, f in some for n in f}
    return {n: statistics.median([f.get(n, 0.0) for _, f in some]) for n in names}


def show(rows):
    """rows: {name: {effect: ms}}"""
    names = sorted({n for r in rows.values() for n in r} - {"Upscaler"}, key=lambda n: -max(r.get(n, 0) for r in rows.values()))
    print("%-16s" % "" + "".join("%13s" % r[-12:] for r in rows))
    for n in names:
        if max(r.get(n, 0) for r in rows.values()) >= 3:
            print("%-16s" % n + "".join("%13.0f" % r.get(n, 0) for r in rows.values()))
    total = {k: sum(v for n, v in r.items() if n != "Upscaler") for k, r in rows.items()}
    print("%-16s" % "all but upscaler" + "".join("%13.0f" % t for t in total.values()))
    print("%-16s" % "upscaler" + "".join("%13.0f" % r.get("Upscaler", 0) for r in rows.values()))
    share = {k: total[k] / max(r.get("Upscaler", 0), 1) for k, r in rows.items()}
    print("%-16s" % "in upscalers" + "".join("%13.2f" % s for s in share.values()))
    first = next(iter(share.values()))
    print("%-16s" % "of the first" + "".join("%12.0f%%" % (100 * s / first) for s in share.values()))


def option(name, usual):
    if name in a:
        at = a.index(name)
        value = a[at + 1]
        del a[at:at + 2]
        return value
    return usual


a = sys.argv[1:]
save, turns = option("--save", None), int(option("--turns", "1"))
if len(a) >= 3 and a[0] == "run":
    places = json.loads((RIG / "scenes.json").read_text())
    order = lambda *o: subprocess.run([sys.executable, str(RIG / "rig.py"), "do", *o], check=True, stdout=subprocess.PIPE, text=True).stdout
    order("meter on", "hud off", "cmd gamemode spectator")
    every, counts = {}, {}
    for pack in a[2:] * turns:
        order("pack " + pack, "chunks 60")
        for scene in a[1].split(","):
            s = places[scene]
            order(*["cmd " + c for c in s.get("cmds", [])], *(["cmd time set %d" % s["time"]] if "time" in s else []),
                  "view " + s["view"], "frames 12")
            before = LOG.stat().st_size
            order("frames 10")
            time.sleep(1)
            with LOG.open() as f:
                f.seek(before)
                every.setdefault(scene, {}).setdefault(pack, []).append(middle(frames(f.read().splitlines())))
            if save and pack not in counts.get(scene, {}):
                told = [l.split() for l in order("counts 2").splitlines() if l.startswith("count ")]
                counts.setdefault(scene, {})[pack] = {l[1]: [int(v) for v in l[2:]] for l in told}
            if s.get("after"):
                order(*["cmd " + c for c in s["after"]])
            if save:
                pathlib.Path(save).write_text(json.dumps({"times": every, "counts": counts}))
    for scene, rows in every.items():
        print("\n== " + scene)
        show({pack: middle([(0, one) for one in runs]) for pack, runs in rows.items()})
elif len(a) >= 2 and a[0] == "shots":
    every = frames(LOG.read_text().splitlines())
    found = {}
    for d in a[1:]:
        for png in sorted(pathlib.Path(d).glob("*.png")):
            t = time.localtime(png.stat().st_mtime)
            at = t.tm_hour * 3600 + t.tm_min * 60 + t.tm_sec
            near = [f for f in every if at - 60 < f[0] <= at + 0.5][-10:]
            if near:
                found.setdefault(png.stem, {})[pathlib.Path(d).name] = middle(near)
    for scene, rows in found.items():
        print("\n== " + scene)
        show(rows)
else:
    sys.exit(__doc__)
