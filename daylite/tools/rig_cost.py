#!/usr/bin/env python3
"""What each pass costs in the rig (shaderpack2/tools/rig), from the Bridge's cost log (`rig.py do "meter on"`, or F10
in the game, first). The rig draws in software, so the numbers only compare packs with each other, and the
machine's speed drifts: read them against the upscaler's time, which does the same work in every pack (the last column).

    python3 daylite/tools/rig_cost.py run SCENE[,SCENE] PACK [PACK ...]   go there with each pack in turn, 10 frames each
        --save FILE    and keep the numbers (JSON, for frame_price.py), with how many vertices, pixels and threads each pass
                       got (the rig's order "counts"), which are the same on a real card
        --turns N      go round all of it N times, the packs in turn, and take the middle of the turns
    python3 daylite/tools/rig_cost.py draws "X Y Z YAW PITCH" PACK [PACK ...]   the processor's side there: what each pack asks
                       of the driver, and the game's own time, by part (the game started with COUNT_GL=1; RigDraws.java)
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


def part_of(name):
    """The rows of "draws": the shadow map's parts apart, all full-screen passes together."""
    if name.startswith(("many:", "shadow:", "gbuffers:entities", "gbuffers:block_entities")) or name == "other":
        return name
    if name.startswith(("gbuffers:terrain", "gbuffers:tripwire")):
        return "chunks, far land"
    return "shadow:chunks" if name == "shadow" else "sky and the like" if name.startswith("gbuffers:") else \
        "upscaler" if name in ("fsr", "dlss") else "full-screen passes"


a = sys.argv[1:]
save, turns = option("--save", None), int(option("--turns", "1"))
if len(a) >= 3 and a[0] == "run":
    places = json.loads((RIG / "scenes.json").read_text())
    order = lambda *o: subprocess.run([sys.executable, str(RIG / "rig.py"), "do", *o], check=True, stdout=subprocess.PIPE, text=True).stdout
    order("meter on", "hud off", "cmd gamemode spectator")
    every, counts = {}, {}
    for pack in a[2:] * turns:
        # (Distant Horizons starts its land anew with every pack and takes a while.)
        order("pack " + pack, "view " + places[a[1].split(",")[0]]["view"], "chunks 60", "frames 50")
        for scene in a[1].split(","):
            s = places[scene]
            order(*["cmd " + c for c in s.get("cmds", [])], *(["cmd time set %d" % s["time"]] if "time" in s else []),
                  "view " + s["view"], "frames 3", "chunks 120", "frames 10")  # (or a place far off is timed half built)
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
elif len(a) >= 3 and a[0] == "draws":
    order = lambda *o: subprocess.run([sys.executable, str(RIG / "rig.py"), "do", *o], check=True, stdout=subprocess.PIPE, text=True).stdout
    for pack in a[2:]:
        order("meter on", "hud off", "cmd gamemode spectator", "pack " + pack, "view " + a[1], "frames 3", "chunks 100", "frames 45")
        # (The driver idle: a frame then takes what the processor needs for it, so there is time for many. The first ones settle.)
        told = order("idle on", "frames 60", "draws 120", "idle off")
        rows = {}
        for line in told.splitlines():
            if line.startswith("draws ") and len(line.split()) > 5:
                name, *values = line.split()[1:]
                row = rows.setdefault(part_of(name), [0.0] * len(values))
                row[:] = [x + float(v) for x, v in zip(row, values)]
        print("\n== %-24s%8s%8s%9s%9s%9s%8s%10s%10s" % (pack, "draws", "inside", "programs", "targets", "uploads", "threads", "game ms", "driver ms"))
        all_of = [0.0] * 14
        for name, r in rows.items():
            if name.startswith("many:"):
                print("   %-24s%8.0f" % (name[5:], r[0]))
            else:
                all_of = [x + y for x, y in zip(all_of, r)]
                print("   %-24s" % name + "%8.0f%8.0f%9.0f%9.0f%9.0f%8.0f%10.2f%10.2f" % (*r[:6], r[-2], r[-1]))
        print("   %-24s%62.2f%10.2f" % ("the frame", all_of[-2], all_of[-1]))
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
