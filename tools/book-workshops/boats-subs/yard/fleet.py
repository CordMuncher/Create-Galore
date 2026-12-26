"""Builds every finished design with the Book's build_model, keeps its schematic, model call and report, and draws it.
python3 fleet.py NAME...   (no name: list them)"""
import importlib, shutil, os
from yard import *
from nbtio import parked
OUT = '/mnt/project-files/book-workshops/boats-subs'
FLEET = dict(cruiser=('launch', 1.2), launch=('launch', 1.2), trawler=('trawler', 2.4), narrowboat=('narrowboat', 2.05), longship=('longship', 2.24), sloop=('sloop', 2.6), brigantine=('brig', 3.15), steamer=('steamer', 3.1),
             explorer=('explorer', None), nautilus=('nautilus', None), uboat=('uboat', None), whale=('whale', None))
SUBS = ('explorer', 'nautilus', 'uboat', 'whale')
def make(n, **k):
    s = getattr(importlib.import_module(FLEET[n][0]), n)(**k); return s[0] if isinstance(s, tuple) else s
def cutaway(s, x=0):
    """The drawing with everything to starboard of x taken away, to look inside."""
    w = {c: b for c, b in s.b.items() if c[0] <= x}; c = Ship(s.name); c.b = w; return c
if __name__ == '__main__':
    for n in sys.argv[1:]:
        s = make(n); f, t = book(s); r = report(t)
        for d in ('schematics', 'renders'): os.makedirs(f'{OUT}/{d}', exist_ok=True)
        parked(f'/root/lab/out/{f}.txt.nbt', f'{OUT}/schematics/{n}.nbt'); shutil.copyfile(f'/root/lab/out/{f}.json', f'{OUT}/schematics/{n}.model.json')
        open(f'{OUT}/schematics/{n}.check.txt', 'w').write(r)
        w = FLEET[n][1]
        picture(f, f'{OUT}/renders/{n}.png', water=w, views=((40, 14), (215, 22)))
        if n in SUBS: picture(cutaway(s), f'{OUT}/renders/{n}-inside.png', water=None, views=((90, 8),))
        print(n, s.size()[3:], len(s.b), [l[:150] for l in r.split('\n') if 'PROBLEM' in l][:2])
