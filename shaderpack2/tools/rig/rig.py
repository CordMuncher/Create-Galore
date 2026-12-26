#!/usr/bin/env python3
"""Gives the slim client orders through the rig's control mod (control-mod/, built into the client by its build.sh):
no typed keys, and a picture waits for frames, not for seconds.

    rig.py start [WORLD]                    # starts the game (launch.sh) and waits until it is in the world
    rig.py do "cmd time set 6000" "view 10 80 10 90 5" "chunks 200" "frames 12" "shot /tmp/a.png"
    rig.py scenes OUT_DIR [NAME ...]        # the scenes of scenes.json, all or some, a picture each
    rig.py reload                           # sync.sh's copy of the pack, loaded again

What an order can be is in control-mod/.../RigControl.java. SLIM is the client's folder. A scene in scenes.json:
{"view": "x y z yaw pitch", "time": 6000, "cmds": [...], "settle": frames} (settle: 14 by default).

The season is held at midsummer, whose greens are the biomes' own: every `time set` moves Serene Seasons' calendar on, and
a world that has slipped into spring has teal grass, which is no light to judge colours by. An order that names a season
("cmd season set late_spring") keeps it for that call."""
import json, os, pathlib, subprocess, sys, time, uuid

HERE = pathlib.Path(__file__).resolve().parent
SLIM = pathlib.Path(os.environ.get('SLIM', '/home/user/cg-slim'))
CTL = SLIM / 'rigctl'
WORLD_DIR = os.environ.get('SCENES', str(HERE / 'scenes.json'))


def alive():
    return subprocess.run(['pgrep', '-f', 'java.*neoforge.*--gameDir|java.*bootstraplauncher'], capture_output=True).returncode == 0


def do(orders, timeout=1500, quiet=False):
    token = uuid.uuid4().hex[:8]
    if any(o.startswith('cmd time set') for o in orders) and not any(o.startswith('cmd season') for o in orders):
        orders = [x for o in orders for x in ([o, 'cmd season set mid_summer'] if o.startswith('cmd time set') else [o])]
    out = CTL / 'out.txt'
    at = out.stat().st_size if out.exists() else 0
    tmp = CTL / 'in.tmp'
    while (CTL / 'in.txt').exists():
        time.sleep(0.1)
    tmp.write_text('\n'.join(list(orders) + ['done ' + token]) + '\n')
    tmp.rename(CTL / 'in.txt')
    end = time.time() + timeout
    while time.time() < end:
        text = out.read_text()[at:] if out.exists() else ''
        if 'done ' + token in text:
            text = text.replace('done %s\n' % token, '')
            if text.strip() and not quiet:
                print(text.strip())
            return text
        if not alive():
            sys.exit('the game is gone: see %s/logs/latest.log and crash-reports' % SLIM)
        time.sleep(0.2)
    sys.exit('no answer in %d s' % timeout)


def start(world):
    if alive():
        sys.exit('a game is already running (stop.sh)')
    CTL.mkdir(exist_ok=True)
    for f in ('in.txt', 'out.txt'):
        (CTL / f).unlink(missing_ok=True)
    subprocess.run([str(HERE / 'launch.sh'), world], check=True)
    while not (CTL / 'out.txt').exists():
        time.sleep(0.5)
        if not alive():
            time.sleep(3)
            if not alive():
                sys.exit('the game did not start: see %s/logs/rig.log' % SLIM)
    do(['frames 1'])


def scenes(out_dir, names):
    all_scenes = json.loads(pathlib.Path(WORLD_DIR).read_text())
    out_dir = pathlib.Path(out_dir).resolve()
    out_dir.mkdir(parents=True, exist_ok=True)
    for name, s in all_scenes.items():
        if names and name not in names:
            continue
        t = time.time()
        orders = ['hud off', 'cmd gamemode spectator', 'cmd season set mid_summer'] + ['cmd ' + c for c in s.get('cmds', [])]
        if 'time' in s:
            orders.append('cmd time set %d' % s['time'])
        if 'fov' in s:
            orders.append('fov %d' % s['fov'])
        orders += ['view ' + s['view'], 'frames 3', 'chunks 400', 'frames %d' % s.get('settle', 14)]
        orders += ['shot %s/%s.png' % (out_dir, name)]
        orders += ['cmd ' + c for c in s.get('after', [])]
        if 'fov' in s:
            orders.append('fov 70')
        do(orders, quiet=True)
        print('%s %.0f s' % (name, time.time() - t), flush=True)


def main():
    a = sys.argv[1:]
    if not a:
        sys.exit(__doc__)
    if a[0] == 'start':
        start(a[1] if len(a) > 1 else 'vision')
    elif a[0] == 'do':
        do(a[1:])
    elif a[0] == 'scenes':
        scenes(a[1], a[2:])
    elif a[0] == 'reload':
        do(['reload', 'frames 2'])
    else:
        sys.exit(__doc__)


main()
