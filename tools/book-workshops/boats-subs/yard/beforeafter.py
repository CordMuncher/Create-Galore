"""Pictures of two builds from the same side at the same distance, today's beside the new one."""
from fleet import *
from sheet import sheet
sys.path.insert(0, '/root/lab/tools'); import mcr, numpy as np
O = '/mnt/project-files/book-workshops/boats-subs/before-after'; L = '/root/lab/out'
load = lambda n: json.load(open(f'{L}/{n}.txt.nbt.json'))
W, H = 900, 620
def dist(m, az, el):
    w = mcr.world_of(m); a = mcr.view(w, az, el, W, H); b = mcr.view(w, az, el, W, H, dist=1); return 1 + float(np.linalg.norm(a[:3] - b[:3]))
def pair(out, title, items, views, water=None, w=620):
    """items: [(model, caption, draft)]; every picture of one view is taken from one distance."""
    pics = []
    for i, (az, el) in enumerate(views):
        d = max(dist(m, az, el) for m, *_ in items)
        for j, (m, c, dr) in enumerate(items):
            p = f'/tmp/ba_{i}_{j}.png'; mcr.render(m, p, water=dr, views=((az, el),), W=W, H=H, dist=d); pics.append((p, c if i == len(views) - 1 else ''))
    sheet(f'{O}/{out}', pics, len(items), w, 19, title)
def cut(m):
    """The model without its near half: everything right of its middle column goes."""
    b = m['blocks'] if isinstance(m, dict) and 'blocks' in m else m
    return m
def turned(m):
    """The same model with its bow the other way (for a build whose bow points south)."""
    w = mcr.world_of(m); X = max(c[0] for c in w); Z = max(c[2] for c in w); sw = {'north': 'south', 'south': 'north', 'east': 'west', 'west': 'east'}
    def st(n):
        n = re.sub(r'\b(facing|shape)=(north|south|east|west)\b', lambda q: f'{q[1]}={sw[q[2]]}', n)
        if '[' in n:
            h, t = n[:-1].split('['); kv = dict(p.split('=') for p in t.split(','))
            if {'north', 'south'} <= set(kv): kv['north'], kv['south'] = kv['south'], kv['north']
            if {'east', 'west'} <= set(kv): kv['east'], kv['west'] = kv['west'], kv['east']
            n = h + '[' + ','.join(f'{a}={b}' for a, b in kv.items()) + ']'
        return n
    return {(X - x, y, Z - z): st(n) for (x, y, z), n in w.items()}
def half(m, x=None):
    """The model with everything right of its middle column taken away."""
    w = mcr.world_of(m); c = sorted({q[0] for q in w}); x = (c[0] + c[-1]) // 2 if x is None else x; return {q: n for q, n in w.items() if q[0] <= x}
if __name__ == '__main__':
    what = sys.argv[1:]
    if 'boat' in what:
        pair('1-motor-boat.png', 'Request: "Build me a small motor boat for two people with a little cabin."',
             [(load('bench_a'), "TODAY: the Book's current model (Opus 5.5 medium) with all its current tools.\n7 x 5 x 15, mass 98. In game: 12.8 blocks/s, turns 46°/s, dry.", 1.1),
              (turned(load('bench_b')), 'TODAY\'S TOOLS, NEXT MODEL: Opus 5.6 medium.\n7 x 6 x 15, mass 74. In game: 15.2 blocks/s, turns 70 to 82°/s, dry.', 1.0),
              (load('cabin_cruiser'), 'NEW: cabin cruiser preset.\n7 x 5 x 17, mass 105. In game: 14.5 blocks/s, turns 62°/s, dry.', 1.07)], ((40, 16), (215, 24)), w=560)
    if 'sub' in what:
        old = turned(load('sub0l')); new = load('explorer')
        pair('2-submarine.png', 'Request: "Build me a submarine."',
             [(old, "TODAY: the Book's laid-out submarine, the same box whatever the request.\n9 x 6 x 17, mass 466. In game (after setting its link frequencies by hand): 5.6 blocks/s, 7° nose down at speed, turns 28°/s. First dive: starts down after 2 min 15 s, at 15 blocks after 3 min.", None),
              (new, 'NEW: explorer preset.\n9 x 12 x 21, mass 522. In game: 5.1 blocks/s, 1° nose down at speed under water (9° at the surface), turns 27°/s, twice the dry room. First dive: starts down after 30 s, at 15 blocks after 50 s.', None)], ((40, 14), (215, 22)))
        pair('3-submarine-inside.png', 'The same two, cut open down the middle',
             [(half(old), 'TODAY: engine room and helm in one row, 165 dry cells.', None), (half(new), 'NEW: glass nose and helm, cabin with bed and galley, engine room behind a door, tanks overhead, 327 dry cells.', None)], ((90, 6),))
    if 'subs' in what:
        old = turned(load('sub0l'))
        pair('4-submarine-styles.png', 'Asked for a submarine with a character (a Nautilus, a U-boat, a whale), today\'s layout is still the box',
             [(old, "TODAY: one layout, 9 x 6 x 17.", None), (load('nautilus'), 'NEW: Nautilus, 11 x 11 x 31.\nIn game: 4.3 blocks/s, turns 17°/s, dry.', None), (load('u_boat'), 'NEW: U-boat, 9 x 13 x 30.\nIn game: 4.6 blocks/s, turns 9°/s by rudder, dry.', None), (load('whale'), 'NEW: whale, 17 x 10 x 27.\nIn game: 4.4 blocks/s, turns 20°/s, dry.', None)], ((40, 14),), w=480)
