"""Puts several pictures on one sheet with a line of text under each. sheet(out, [(picture, caption)], cols, w)"""
from PIL import Image, ImageDraw, ImageFont
def font(n): 
    for f in ('/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf', '/usr/share/fonts/truetype/liberation/LiberationSans-Regular.ttf'):
        try: return ImageFont.truetype(f, n)
        except OSError: pass
    return ImageFont.load_default()
def wrap(d, text, f, w):
    lines = ['']
    for t in text.split(' '):
        n = (lines[-1] + ' ' + t).strip()
        if d.textlength(n, font=f) <= w: lines[-1] = n
        else: lines.append(t)
    return lines
def sheet(out, items, cols=3, w=600, size=20, title=None, bg=(246, 247, 249), fg=(28, 32, 38)):
    f = font(size); d = ImageDraw.Draw(Image.new('RGB', (9, 9))); g = 16; cells = []
    for p, c in items:
        im = Image.open(p).convert('RGB') if isinstance(p, str) else p; im = im.resize((w, round(im.height * w / im.width)), Image.LANCZOS); cells.append((im, [l for t in c.split('\n') for l in wrap(d, t, f, w)]))
    rows = [cells[i:i + cols] for i in range(0, len(cells), cols)]; hs = [max(im.height + 10 + len(t) * round(size * 1.35) for im, t in r) for r in rows]; top = g + (round(size * 2.4) if title else 0)
    I = Image.new('RGB', (g + cols * (w + g), top + sum(h + g for h in hs)), bg); D = ImageDraw.Draw(I)
    if title: D.text((g, g), title, font=font(round(size * 1.5)), fill=fg)
    y = top
    for r, h in zip(rows, hs):
        for i, (im, t) in enumerate(r):
            x = g + i * (w + g); I.paste(im, (x, y))
            for k, l in enumerate(t): D.text((x, y + im.height + 8 + k * round(size * 1.35)), l, font=f, fill=fg)
        y += h + g
    I.save(out); return out
